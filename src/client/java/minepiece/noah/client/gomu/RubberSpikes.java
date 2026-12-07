package minepiece.noah.client.gomu;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;

/**
 * Gomu Gomu no Mi : pics de caoutchouc. Comme Luffy criblé de balles (son dos hérissé de cônes pointus), chaque balle
 * qui touche un joueur Gomu pousse la peau devant elle : un cône sort de l'autre côté du corps (dans le dos pour un tir
 * de face), pousse en un tick et demi, reste tendu un instant (la balle logée au bout), puis claque et rentre quand la
 * balle repart. Plusieurs balles = plusieurs pics en même temps.
 * Les pics sont attachés au corps (repère du corps : ils suivent le joueur qui bouge ou tourne), sortent de la peau
 * déformée par GomuPose.rubber, prennent la couleur du skin là où ils sortent (la chemise dans le dos) et la lumière du
 * monde. Pas dessinés pour soi-même en 1re personne.
 */
public final class RubberSpikes {
	private RubberSpikes() {}

	/** Un pixel du modèle du joueur, en blocs (modèle dessiné à 15/16). */
	private static final double PX = 0.9375 / 16.0;
	/** Demi-largeur, demi-épaisseur du torse, bas des jambes et haut du torse (blocs, taille normale). */
	private static final double HALF_W = 4 * PX, HALF_D = 2 * PX, LOW = 0.05, LEGS = 12 * PX, TOP = 24 * PX;
	/** Longueur et rayon (à la base) d'un pic tendu, en blocs. */
	private static final double LENGTH = 0.62, RADIUS = 0.085;
	/** Durée de vie d'un pic (ticks). */
	private static final float LIFE = 6.0F;
	private static final int SIDES = 10;
	/** Profil du cône (part de la longueur -> part du rayon) : base large, pointe effilée, comme du caoutchouc tiré. */
	private static final float[] RING_AT = {0.0F, 0.18F, 0.42F, 0.68F, 0.88F};

	/** Face du corps par où sort le pic. */
	private enum Face { BACK, FRONT, LEFT, RIGHT, TOP, BOTTOM }

	private static final class Spike {
		final double start;
		/** Base et direction dans le repère du corps : x vers la gauche du joueur, y vers le haut, z vers l'avant. */
		final Vec3 base, dir;
		final Face face;
		final float length;

		Spike(double start, Vec3 base, Vec3 dir, Face face, float length) {
			this.start = start;
			this.base = base;
			this.dir = dir;
			this.face = face;
			this.length = length;
		}
	}

	private static final Map<Integer, List<Spike>> SPIKES = new HashMap<>();

	public static void clear() {
		SPIKES.clear();
	}

	/** Axes du corps (monde) : gauche, avant. */
	private static Vec3[] axes(Entity e, float partial) {
		float yaw = (e instanceof net.minecraft.world.entity.LivingEntity le ? Mth.rotLerp(partial, le.yBodyRotO, le.yBodyRot) : e.getYRot())
				* Mth.DEG_TO_RAD;
		return new Vec3[] {new Vec3(Mth.cos(yaw), 0, Mth.sin(yaw)), new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw))};
	}

	/** Une balle a touché e au point at (monde), en allant dans la direction in : un pic sort de l'autre côté. */
	static void add(Entity e, Vec3 at, Vec3 in, double now) {
		float scale = e instanceof net.minecraft.world.entity.LivingEntity le ? le.getScale() : 1.0F;
		Vec3[] ax = axes(e, 1.0F);
		Vec3 o = at.subtract(e.position()).scale(1.0 / scale);
		Vec3 d = in.lengthSqr() < 1.0E-6 ? new Vec3(0, 0, -1) : new Vec3(in.dot(ax[0]), in.y, in.dot(ax[1])).normalize();
		// point d'entrée ramené dans le corps, puis sortie du rayon à travers la boîte du corps (sans la tête)
		Vec3 s = new Vec3(Mth.clamp(o.dot(ax[0]), -HALF_W, HALF_W), Mth.clamp(o.y, LOW, TOP), Mth.clamp(o.dot(ax[1]), -HALF_D, HALF_D));
		double tx = d.x > 1.0E-4 ? (HALF_W - s.x) / d.x : d.x < -1.0E-4 ? (-HALF_W - s.x) / d.x : Double.MAX_VALUE;
		double ty = d.y > 1.0E-4 ? (TOP - s.y) / d.y : d.y < -1.0E-4 ? (LOW - s.y) / d.y : Double.MAX_VALUE;
		double tz = d.z > 1.0E-4 ? (HALF_D - s.z) / d.z : d.z < -1.0E-4 ? (-HALF_D - s.z) / d.z : Double.MAX_VALUE;
		double t = Math.max(0, Math.min(tx, Math.min(ty, tz)));
		Face face = t == tz ? (d.z > 0 ? Face.FRONT : Face.BACK) : t == tx ? (d.x > 0 ? Face.LEFT : Face.RIGHT) : (d.y > 0 ? Face.TOP : Face.BOTTOM);
		Vec3 exit = s.add(d.scale(t));
		// le pic part un peu plus droit hors de la peau que la balle, légèrement écarté au hasard (comme sur l'image)
		Vec3 normal = switch (face) {
			case BACK -> new Vec3(0, 0, -1);
			case FRONT -> new Vec3(0, 0, 1);
			case LEFT -> new Vec3(1, 0, 0);
			case RIGHT -> new Vec3(-1, 0, 0);
			case TOP -> new Vec3(0, 1, 0);
			case BOTTOM -> new Vec3(0, -1, 0);
		};
		RandomSource r = RandomSource.create();
		Vec3 dir = d.add(normal.scale(0.6)).add(r.triangle(0, 0.25), r.triangle(0, 0.2) + 0.08, r.triangle(0, 0.25)).normalize();
		float length = (float) (LENGTH * (0.8 + 0.4 * r.nextDouble()));
		List<Spike> list = SPIKES.computeIfAbsent(e.getId(), k -> new ArrayList<>());
		list.add(new Spike(now, exit, dir, face, length));
		if (list.size() > 12) {
			list.remove(0);
		}
	}

	/** Longueur du pic (part de sa longueur tendue) à cet âge (ticks). */
	private static float extent(float age) {
		if (age < 1.5F) {
			return Mth.sin(age / 1.5F * Mth.HALF_PI);
		}
		if (age < 3.5F) {
			return 1.0F + 0.05F * Mth.sin((age - 1.5F) * 7.0F);   // tendu, il vibre
		}
		// claque : rentre en un tick et demi, avec un petit rebond
		float k = (age - 3.5F) / 1.5F;
		return k < 1.0F ? Mth.cos(k * Mth.HALF_PI) : 0.12F * Mth.sin((age - 5.0F) / (LIFE - 5.0F) * Mth.PI);
	}

	public static void render(LevelRenderContext ctx, double now) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null || SPIKES.isEmpty()) {
			return;
		}
		var ls = ctx.levelState();
		float partial = ls.worldPartialTicks;
		Vec3 cam = ls.cameraRenderState.pos;
		for (Iterator<Map.Entry<Integer, List<Spike>>> it = SPIKES.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<Integer, List<Spike>> en = it.next();
			en.getValue().removeIf(sp -> now - sp.start > LIFE || now < sp.start - 1);
			Entity e = level.getEntity(en.getKey());
			if (en.getValue().isEmpty() || e == null || !e.isAlive()) {
				it.remove();
				continue;
			}
			if (e.isInvisible() || !(e instanceof AbstractClientPlayer cp)
					|| (e == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson())) {
				continue;
			}
			float scale = cp.getScale();
			Vec3 pos = e.getPosition(partial);
			Vec3[] ax = axes(e, partial);
			// le torse déformé par le coup (GomuPose.rubber) : la face de sortie a reculé ou avancé d'autant
			float[] rb = GomuFx.rubber(e, partial);
			double bulgeL = 0, signL = 0;
			if (rb != null) {
				float d = rb[0], front = rb[1] * rb[1];
				float stretch = 1.0F + (d > 0 ? 1.4F : 0.4F) * d * front;
				bulgeL = (4.0F * (stretch - 1.0F) + 1.8F * d) * PX;
				signL = rb[1];   // venu de devant (-1) : la face arrière recule (vers -avant)
			}
			final double bulge = bulgeL, bulgeSign = signL;
			Identifier skin = cp.getSkin().body().texturePath();
			List<Spike> spikes = List.copyOf(en.getValue());
			ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), RenderTypes.entityCutout(skin), (pose, vc) -> {
				for (Spike sp : spikes) {
					float ext = extent((float) (now - sp.start));
					if (ext <= 0.01F) {
						continue;
					}
					double shift = 0;
					if (sp.face == Face.BACK && bulgeSign < 0 || sp.face == Face.FRONT && bulgeSign > 0) {
						shift = bulge * Math.abs(bulgeSign);
					}
					Vec3 baseL = sp.base.add(0, 0, sp.face == Face.BACK ? -shift : shift);
					Vec3 base = world(pos, ax, baseL, scale);
					Vec3 dir = ax[0].scale(sp.dir.x).add(0, sp.dir.y, 0).add(ax[1].scale(sp.dir.z)).normalize();
					// la base commence un peu sous la peau (raccord caché), plus large quand le pic est court
					double len = sp.length * ext * scale;
					double radius = (RADIUS + 0.03 * (1.0 - Math.min(1.0, ext))) * scale;
					Vec3 b0 = base.subtract(dir.scale(0.05 * scale));
					emit(pose, vc, cam, b0, dir, len + 0.05 * scale, radius, uv(sp), light(level, base));
				}
			});
		}
	}

	private static Vec3 world(Vec3 pos, Vec3[] ax, Vec3 local, float scale) {
		return pos.add(ax[0].scale(local.x * scale)).add(0, local.y * scale, 0).add(ax[1].scale(local.z * scale));
	}

	private static int light(ClientLevel level, Vec3 p) {
		BlockPos bp = BlockPos.containing(p);
		return level.getBrightness(LightLayer.BLOCK, bp) << 4 | level.getBrightness(LightLayer.SKY, bp) << 20;
	}

	/** Pixel du skin (64x64) là où le pic sort : {u, v} en pixels. Torse : dos, devant ou flancs. */
	private static float[] uv(Spike sp) {
		double x = sp.base.x, y = sp.base.y, z = sp.base.z;
		double v = 20 + Mth.clamp((TOP - y) / (TOP - LEGS), 0.04, 0.96) * 12;
		double u = switch (sp.face) {
			case BACK -> 32 + (HALF_W - x) / (2 * HALF_W) * 8;
			case LEFT -> 28 + (HALF_D - z) / (2 * HALF_D) * 4;
			case RIGHT -> 16 + (z + HALF_D) / (2 * HALF_D) * 4;
			default -> 20 + (x + HALF_W) / (2 * HALF_W) * 8;
		};
		return new float[] {(float) Mth.clamp(u, 16.5, 39.5), (float) v};
	}

	/** Cône lissé : anneaux de plus en plus petits le long de dir, pointe au bout. */
	private static void emit(PoseStack.Pose pose, VertexConsumer vc, Vec3 cam, Vec3 base, Vec3 dir, double len, double radius,
			float[] uv, int light) {
		Vec3 a = minepiece.noah.client.gomu.arm.ElasticArmRenderer.perpOf(dir);
		Vec3 b = dir.cross(a).normalize();
		Vec3 tip = base.add(dir.scale(len));
		int n = RING_AT.length;
		Vec3[][] ring = new Vec3[n][SIDES + 1];
		Vec3[][] nor = new Vec3[n][SIDES + 1];
		for (int i = 0; i < n; i++) {
			double s = RING_AT[i];
			double r = radius * Math.pow(1.0 - s, 1.35);
			// pente du profil : la normale penche vers la pointe
			double slope = radius * 1.35 * Math.pow(1.0 - s, 0.35) / len;
			Vec3 c = base.add(dir.scale(len * s));
			for (int k = 0; k <= SIDES; k++) {
				double ang = k * Mth.TWO_PI / SIDES;
				Vec3 radial = a.scale(Math.cos(ang)).add(b.scale(Math.sin(ang)));
				ring[i][k] = c.add(radial.scale(r));
				// penchée vers le ciel : le pic reste éclairé comme le dos d'où il sort, même tourné vers le sol
				nor[i][k] = radial.add(dir.scale(slope)).normalize().add(0, 0.45, 0).normalize();
			}
		}
		// petite zone du skin autour du point de sortie (la couleur de la chemise à cet endroit)
		float u0 = (uv[0] - 0.45F) / 64.0F, u1 = (uv[0] + 0.45F) / 64.0F, v0 = (uv[1] - 0.45F) / 64.0F, v1 = (uv[1] + 0.45F) / 64.0F;
		int color = 0xFFFFFFFF;
		for (int i = 0; i < n; i++) {
			boolean last = i == n - 1;
			float va = Mth.lerp(RING_AT[i], v0, v1), vb = last ? v1 : Mth.lerp(RING_AT[i + 1], v0, v1);
			for (int k = 0; k < SIDES; k++) {
				float ua = Mth.lerp(k / (float) SIDES, u0, u1), ub = Mth.lerp((k + 1) / (float) SIDES, u0, u1);
				Vec3 p0 = ring[i][k], p1 = ring[i][k + 1];
				Vec3 p2 = last ? tip : ring[i + 1][k + 1], p3 = last ? tip : ring[i + 1][k];
				Vec3 n2 = last ? dir : nor[i + 1][k + 1], n3 = last ? dir : nor[i + 1][k];
				vertex(pose, vc, cam, p0, color, ua, va, light, nor[i][k]);
				vertex(pose, vc, cam, p1, color, ub, va, light, nor[i][k + 1]);
				vertex(pose, vc, cam, p2, color, ub, vb, light, n2);
				vertex(pose, vc, cam, p3, color, ua, vb, light, n3);
			}
		}
	}

	private static void vertex(PoseStack.Pose pose, VertexConsumer vc, Vec3 cam, Vec3 p, int color, float u, float v, int light, Vec3 n) {
		vc.addVertex(pose, (float) (p.x - cam.x), (float) (p.y - cam.y), (float) (p.z - cam.z)).setColor(color).setUv(u, v)
				.setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, (float) n.x, (float) n.y, (float) n.z);
	}
}
