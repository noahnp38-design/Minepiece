package minepiece.noah.client.yami;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.MinePiece;
import minepiece.noah.ability.yami.BlackSun;
import minepiece.noah.ability.yami.YamiDarkPayload;
import minepiece.noah.client.gura.GuraMesh;
import minepiece.noah.particle.ModParticles;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Soleil Noir (V du Yami Yami no Mi), côté client : la sphère 3D, sa charge, son vol et son explosion.
 *  - Sphère : maillage déformé (contour irrégulier, protubérances qui gonflent et se résorbent), en plusieurs couches :
 *    noyau d'un noir absolu parcouru de courants violets et de fissures d'énergie, courants de ténèbres qui tournent dans
 *    l'autre sens, volutes extérieures qui remontent ; halo sombre qui « boit » la lumière autour ; couronne d'éclipse
 *    (deux couches qui tournent en sens contraires) de plus en plus visible ; rubans noirs qui s'enroulent ; anneaux
 *    gravitationnels à partir de 45 % ; débris du sol qui tournent autour. Taille et centre : BlackSun (comme le serveur).
 *  - Charge : jauge YamiReserveHud/YamiSunHud ; pulsation à 100 % ; ténèbres et poussière qui montent du sol, fumée à
 *    l'épaule ; en 1re personne, la sphère est présentée au-dessus et devant la vue (on la voit grandir).
 *  - Vol : même trajectoire que le serveur, traînée de ténèbres ; impact : compression, explosion (dôme, anneaux d'onde,
 *    rubans projetés, éclair de couronne), dissipation (fumées, noyau qui s'effondre).
 */
public final class YamiSunClient {
	/**
	 * Atlas du Soleil Noir (tools/MakeYamiDarkTextures.java) : moitié haute = surface (noir, courants, fissures), moitié basse =
	 * fumée de ténèbres. Une seule texture = un seul lot de rendu trié de l'arrière vers l'avant : le noyau opaque n'est jamais
	 * masqué par la profondeur des couches de fumée translucides dessinées par-dessus.
	 */
	private static final Identifier SUN = MinePiece.id("textures/fx/yami/sun.png");
	private static final int SURFACE = 0;
	private static final int SMOKE = 1;

	/** v dans la bande (0 surface, 1 fumée) : f 0..1 -> [0,5 x bande + marge, ...]. */
	private static float band(int band, float f) {
		return band * 0.5F + 0.006F + Mth.clamp(f, 0.0F, 1.0F) * 0.488F;
	}
	private static final Identifier CORONA = MinePiece.id("textures/fx/yami/corona.png");
	private static final Identifier SHOCK = MinePiece.id("textures/fx/yami/shock.png");
	private static final int FULL = GuraMesh.FULL_BRIGHT;
	private static final Random RND = new Random();

	private static final Map<Integer, Charge> CHARGES = new HashMap<>();
	private static final Map<Integer, Shot> SHOTS = new HashMap<>();

	private YamiSunClient() {}

	private static final class Charge {
		final int owner;
		final float start;
		final float chargeTicks;
		final double[] diam;
		float fullAt = -1.0F;
		float ended = -1.0F;
		float endedK;

		Charge(int owner, float start, float chargeTicks, double[] diam) {
			this.owner = owner;
			this.start = start;
			this.chargeTicks = chargeTicks;
			this.diam = diam;
		}

		float k(float t) {
			return Mth.clamp((t - start) / chargeTicks, 0.0F, 1.0F);
		}
	}

	private static final class Shot {
		final int owner;
		Vec3 base;
		Vec3 vel;
		float baseT;
		int delay;
		float radius;
		float k;
		float blast;
		float impactT = -1.0F;
		Vec3 impactPos;
		final List<Vec3> trail = new ArrayList<>();
		boolean gone;
		float goneT;

		Shot(int owner) {
			this.owner = owner;
		}
	}

	private static float now() {
		ClientLevel level = Minecraft.getInstance().level;
		return level == null ? 0.0F : (float) level.getGameTime();
	}

	public static void clear() {
		CHARGES.clear();
		SHOTS.clear();
	}

	/** Charge du joueur local (0..1), -1 s'il ne charge pas ; fullFlash : ticks depuis les 100 % (-1 sinon). */
	public static float localCharge(float partial) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return -1.0F;
		}
		Charge c = CHARGES.get(mc.player.getId());
		return c == null || c.ended >= 0 ? -1.0F : c.k(now() + partial);
	}

	public static float localFullFor(float partial) {
		Minecraft mc = Minecraft.getInstance();
		Charge c = mc.player == null ? null : CHARGES.get(mc.player.getId());
		return c == null || c.fullAt < 0 ? -1.0F : now() + partial - c.fullAt;
	}

	// ------------------------------------------------------------------ réseau

	static void receive(YamiDarkPayload p) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			return;
		}
		float t = now();
		int[] i = p.i();
		float[] f = p.f();
		switch (p.op()) {
			case YamiDarkPayload.SUN_CHARGE -> {
				double[] d = {f[1], f[2], f[3], f[4], f[5]};
				Charge c = new Charge(p.owner(), t - i[0], f[0], d);
				if (i[1] == 1) {
					c.fullAt = t;
				}
				CHARGES.put(p.owner(), c);
			}
			case YamiDarkPayload.SUN_FULL -> {
				Charge c = CHARGES.get(p.owner());
				if (c != null) {
					c.fullAt = t;
				}
			}
			case YamiDarkPayload.SUN_END -> {
				Charge c = CHARGES.get(p.owner());
				if (c != null && c.ended < 0) {
					c.endedK = c.k(t);
					c.ended = t;
				}
			}
			case YamiDarkPayload.SUN_THROW, YamiDarkPayload.SUN_POS, YamiDarkPayload.SUN_IMPACT -> {
				Shot s = SHOTS.computeIfAbsent(i[0], k -> new Shot(p.owner()));
				s.base = new Vec3(f[0], f[1], f[2]);
				s.vel = new Vec3(f[3], f[4], f[5]);
				s.radius = f[6];
				s.k = f[7];
				s.blast = f[8];
				s.baseT = t;
				s.delay = p.op() == YamiDarkPayload.SUN_THROW ? i[1] : 0;
				if (p.op() == YamiDarkPayload.SUN_THROW) {
					// la charge devient le projectile
					CHARGES.remove(p.owner());
				}
				if (p.op() == YamiDarkPayload.SUN_IMPACT && s.impactT < 0) {
					s.impactT = t;
					s.impactPos = s.base;
				}
			}
			case YamiDarkPayload.SUN_GONE -> {
				Shot s = SHOTS.get(i[0]);
				if (s != null && !s.gone) {
					s.gone = true;
					s.goneT = t;
				}
			}
			default -> {
			}
		}
	}

	// ------------------------------------------------------------------ positions

	/** Centre de la sphère en charge (position interpolée du lanceur, comme le serveur). */
	private static Vec3 chargeCenter(ClientLevel level, Charge c, float t, float partial) {
		Entity e = level.getEntity(c.owner);
		if (!(e instanceof LivingEntity le)) {
			return null;
		}
		float k = c.ended >= 0 ? c.endedK : c.k(t);
		double r = BlackSun.diameter(c.diam, k) * 0.5;
		Vec3 p = e.getPosition(partial);
		float yaw = Mth.rotLerp(partial, le.yBodyRotO, le.yBodyRot);
		return BlackSun.center(p.x, p.y, p.z, yaw, r, Math.sin((t - c.start) * 0.12) * 0.08 * k);
	}

	/**
	 * Paume levée du lanceur : en 3e personne, au-dessus de l'épaule droite (comme BlackSun.hand) ; en 1re personne, la main
	 * visible en haut à droite de l'écran (bras levé de YamiAnim). Null si le lanceur n'est pas chargé dans le monde.
	 */
	private static Vec3 handPos(ClientLevel level, Charge c, float partial) {
		Entity e = level.getEntity(c.owner);
		if (!(e instanceof LivingEntity le)) {
			return null;
		}
		if (firstPerson(c.owner)) {
			Minecraft mc = Minecraft.getInstance();
			Vec3 cam = mc.gameRenderer.mainCamera().position();
			Vec3 f = mc.player.getViewVector(partial).normalize();
			Vec3 right = f.cross(new Vec3(0, 1, 0));
			right = right.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : right.normalize();
			Vec3 up = right.cross(f).normalize();
			// même direction que le poing à l'écran, mais plus loin : le fil ne paraît pas énorme près de la caméra
			return cam.add(right.scale(0.43 * 2.6)).add(up.scale(0.2 * 2.6)).add(f.scale(0.85 * 2.6));
		}
		Vec3 p = e.getPosition(partial);
		return BlackSun.hand(p.x, p.y, p.z, Mth.rotLerp(partial, le.yBodyRotO, le.yBodyRot));
	}

	/**
	 * Fil de ténèbres qui relie la paume au Soleil Noir pendant la charge : un cordon noir central et deux filets de fumée
	 * noire qui s'enroulent autour, ondulent, s'épaississent vers la sphère (les ténèbres y montent).
	 */
	private static void drawThread(LevelRenderContext ctx, Vec3 hand, Vec3 center, float r, float k, float t, Vec3 cam, boolean fp) {
		Vec3 toHand = hand.subtract(center);
		if (toHand.lengthSqr() < 1.0E-4) {
			return;
		}
		// 1re personne : accroché sous la sphère, il traverse l'écran au-dessus de la main levée (sinon caché par le poing)
		Vec3 attach = fp ? center.add(0, -r * 0.95, 0) : center.add(toHand.normalize().scale(r * 0.92));
		Vec3 axis = attach.subtract(hand);
		double len = axis.length();
		if (len < 0.05) {
			return;
		}
		Vec3 dir = axis.scale(1.0 / len);
		Vec3 e1raw = dir.cross(new Vec3(0, 1, 0));
		Vec3 e1 = e1raw.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : e1raw.normalize();
		Vec3 e2 = dir.cross(e1).normalize();
		int segs = 22;
		ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), RenderTypes.entityTranslucent(SUN), (pose, vc) -> {
			for (int strand = 0; strand < 3; strand++) {
				boolean core = strand == 0;
				Vector3f prev = null, prevSide = null;
				float prevS = 0.0F;
				for (int i = 0; i <= segs; i++) {
					float sp = (float) i / segs;
					float env = Mth.sin(sp * Mth.PI);
					// le cordon ondule ; les filets s'enroulent autour en spirale qui monte vers la sphère
					float wave = (float) (0.05 + 0.08 * k) * env * Mth.sin(sp * 9.0F - t * 0.35F);
					float amp = core ? 0.0F : (float) (0.07 + 0.1 * k) * (0.35F + env);
					float ph = sp * Mth.TWO_PI * 2.2F - t * 0.25F + strand * Mth.PI;
					Vec3 p = hand.add(axis.scale(sp)).add(e1.scale(wave + amp * Mth.cos(ph))).add(e2.scale(amp * Mth.sin(ph)));
					Vector3f v = new Vector3f((float) (p.x - cam.x), (float) (p.y - cam.y), (float) (p.z - cam.z));
					// largeur : fin à la main, épais vers la sphère
					float w = (core ? 0.035F + 0.06F * sp : 0.05F + 0.13F * sp) * (0.8F + 0.6F * k) + (core ? 0.0F : 0.03F * Mth.sin(sp * 14 - t * 0.4F));
					Vector3f tangent = new Vector3f((float) dir.x, (float) dir.y, (float) dir.z);
					Vector3f side = new Vector3f(tangent).cross(new Vector3f(v).normalize());
					if (side.lengthSquared() < 1.0E-6) {
						side.set((float) e1.x, (float) e1.y, (float) e1.z);
					}
					side.normalize().mul(w);
					if (prev != null) {
						int band = core ? SURFACE : SMOKE;
						int col = core ? GuraMesh.argb(0.95F, 0x241C2C) : GuraMesh.argb(0.85F, 0x0E0A12);
						float u0 = prevS * 3.0F - t * 0.03F, u1 = sp * 3.0F - t * 0.03F;
						Vector3f n = new Vector3f(v).normalize().negate();
						v(vc, pose, new Vector3f(prev).sub(prevSide), col, u0, band(band, 0.2F), n);
						v(vc, pose, new Vector3f(prev).add(prevSide), col, u0, band(band, 0.8F), n);
						v(vc, pose, new Vector3f(v).add(side), col, u1, band(band, 0.8F), n);
						v(vc, pose, new Vector3f(v).sub(side), col, u1, band(band, 0.2F), n);
					}
					prev = v;
					prevSide = side;
					prevS = sp;
				}
			}
		});
	}

	/** 1re personne : la sphère du joueur local est présentée au-dessus et devant la vue, pour la voir grandir. */
	private static boolean firstPerson(int owner) {
		Minecraft mc = Minecraft.getInstance();
		return mc.player != null && mc.player.getId() == owner && mc.options.getCameraType().isFirstPerson();
	}

	private static Vec3 firstPersonCenter(float r, float partial) {
		Minecraft mc = Minecraft.getInstance();
		Vec3 cam = mc.gameRenderer.mainCamera().position();
		Vec3 look = mc.player.getViewVector(partial);
		Vec3 flat = new Vec3(look.x, 0, look.z);
		flat = flat.lengthSqr() < 1.0E-4 ? new Vec3(0, 0, 1) : flat.normalize();
		// au-dessus et devant : la sphère occupe le haut de l'écran, au-dessus de la main levée
		Vec3 dir = flat.add(0, 0.62, 0).normalize();
		return cam.add(dir.scale(2.2 + r * 1.9));
	}

	private static Vec3 shotPos(ClientLevel level, Shot s, float t, float partial) {
		if (s.impactT >= 0) {
			return s.impactPos;
		}
		float a = t - s.baseT;
		if (a < s.delay) {
			// encore dans la main du lanceur
			Entity e = level.getEntity(s.owner);
			if (e instanceof LivingEntity le) {
				Vec3 p = e.getPosition(partial);
				return BlackSun.center(p.x, p.y, p.z, Mth.rotLerp(partial, le.yBodyRotO, le.yBodyRot), s.radius, 0);
			}
			return s.base;
		}
		return s.base.add(s.vel.scale(a - s.delay));
	}

	// ------------------------------------------------------------------ tick : particules, traînée

	static void tick() {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			clear();
			return;
		}
		float t = now();
		CHARGES.values().removeIf(c -> c.ended >= 0 && t - c.ended > 14);
		SHOTS.values().removeIf(s -> s.impactT >= 0 && t - s.impactT > 70 || s.gone && t - s.goneT > 10 || s.impactT < 0 && t - s.baseT > 400);
		for (Charge c : CHARGES.values()) {
			if (c.ended >= 0) {
				continue;
			}
			Entity e = level.getEntity(c.owner);
			if (e == null) {
				continue;
			}
			float k = c.k(t);
			Vec3 feet = e.position();
			// petites ténèbres qui montent du sol, de plus en plus nombreuses (pas de grosses fumées : vue dégagée)
			int n = 1 + (int) (2 * k);
			for (int q = 0; q < n; q++) {
				if (RND.nextInt(2) != 0) {
					continue;
				}
				double a = RND.nextDouble() * Math.PI * 2, d = 2.0 + RND.nextDouble() * (2.0 + 4.0 * k);
				double x = feet.x + Math.cos(a) * d, z = feet.z + Math.sin(a) * d;
				level.addParticle(ModParticles.YAMI_DARK, x, feet.y + 0.1, z, -Math.cos(a) * 0.02, 0.05 + 0.1 * k, -Math.sin(a) * 0.02);
			}
			if (k > 0.15 && RND.nextDouble() < k) {
				BlockState ground = level.getBlockState(BlockPos.containing(feet.x, feet.y - 0.5, feet.z));
				if (!ground.isAir()) {
					double a = RND.nextDouble() * Math.PI * 2, d = 1.0 + RND.nextDouble() * 4.0;
					level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, ground), feet.x + Math.cos(a) * d, feet.y + 0.1,
							feet.z + Math.sin(a) * d, 0, 0.25 + 0.2 * k, 0);
				}
			}
			// des ténèbres remontent le long du fil, de la paume vers la sphère
			if (RND.nextInt(3) == 0 && !firstPerson(c.owner)) {
				Vec3 hand = handPos(level, c, 0.0F);
				Vec3 sun = chargeCenter(level, c, t, 0.0F);
				if (hand != null && sun != null) {
					double f = RND.nextDouble() * 0.7;
					Vec3 p = hand.lerp(sun, f * 0.6);
					Vec3 vel = sun.subtract(hand).normalize().scale(0.08);
					level.addParticle(ModParticles.YAMI_DARK, p.x, p.y, p.z, vel.x, vel.y, vel.z);
				}
			}
			// fumées noires à l'épaule qui porte le Soleil
			if (k > 0.2 && (int) t % 2 == 0 && !firstPerson(c.owner) && e instanceof LivingEntity le) {
				float yaw = le.yBodyRot * Mth.DEG_TO_RAD;
				level.addParticle(ModParticles.YAMI_DARK, feet.x - Mth.cos(yaw) * 0.4, feet.y + 1.45, feet.z - Mth.sin(yaw) * 0.4,
						0, 0.03, 0);
			}
		}
		for (Shot s : SHOTS.values()) {
			if (s.gone) {
				continue;
			}
			Vec3 p = shotPos(level, s, t, 0.0F);
			if (s.impactT < 0) {
				s.trail.add(0, p);
				while (s.trail.size() > 14) {
					s.trail.remove(s.trail.size() - 1);
				}
				if (t - s.baseT > s.delay && RND.nextInt(2) == 0) {
					level.addParticle(ModParticles.YAMI_SMOKE, p.x + RND.nextGaussian() * s.radius * 0.6, p.y + RND.nextGaussian() * s.radius * 0.6,
							p.z + RND.nextGaussian() * s.radius * 0.6, 0, 0, 0);
				}
			} else {
				float a = t - s.impactT;
				if (a == BlackSun.COMPRESS) {
					// l'explosion : gerbe de ténèbres et débris du sol
					for (int q = 0; q < 40 + (int) (60 * s.k); q++) {
						Vec3 d = new Vec3(RND.nextGaussian(), RND.nextGaussian() * 0.6 + 0.3, RND.nextGaussian()).normalize();
						level.addParticle(q % 3 == 0 ? ModParticles.YAMI_FLAME : ModParticles.YAMI_DARK, p.x, p.y, p.z, d.x * 0.6, d.y * 0.6, d.z * 0.6);
					}
					BlockState ground = level.getBlockState(BlockPos.containing(p.x, p.y - s.radius - 0.5, p.z));
					if (!ground.isAir()) {
						for (int q = 0; q < 30; q++) {
							level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, ground), p.x + RND.nextGaussian() * s.blast * 0.4,
									p.y - s.radius, p.z + RND.nextGaussian() * s.blast * 0.4, 0, 0.5, 0);
						}
					}
				} else if (a > BlackSun.COMPRESS && a < 50 && RND.nextInt(2) == 0) {
					// dissipation : fumées noires qui se dispersent
					Vec3 d = new Vec3(RND.nextGaussian(), RND.nextGaussian() * 0.5, RND.nextGaussian()).normalize();
					double r = s.blast * (0.3 + 0.6 * RND.nextDouble());
					level.addParticle(ModParticles.YAMI_SMOKE, p.x + d.x * r, p.y + d.y * r, p.z + d.z * r, d.x * 0.03, 0.02, d.z * 0.03);
				}
			}
		}
	}

	// ------------------------------------------------------------------ rendu

	static void render(LevelRenderContext ctx) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null || CHARGES.isEmpty() && SHOTS.isEmpty()) {
			return;
		}
		var ls = ctx.levelState();
		float partial = ls.worldPartialTicks;
		float t = (float) ls.gameTime + partial;
		Vec3 cam = ls.cameraRenderState.pos;
		Quaternionf camRot = mc.gameRenderer.mainCamera().rotation();
		for (Charge c : CHARGES.values()) {
			float k = c.ended >= 0 ? c.endedK : c.k(t);
			float fade = c.ended >= 0 ? 1.0F - sm((t - c.ended) / 12.0F) : 1.0F;
			if (fade <= 0.01F) {
				continue;
			}
			float r = (float) (BlackSun.diameter(c.diam, k) * 0.5);
			Vec3 center = firstPerson(c.owner) ? firstPersonCenter(r, partial) : chargeCenter(level, c, t, partial);
			if (center == null) {
				continue;
			}
			float pulse = c.fullAt >= 0 ? (float) Math.exp(-(t - c.fullAt) / 6.0F) : 0.0F;
			// dissipation (charge interrompue) : la sphère s'effondre sur elle-même
			float rr = r * (0.4F + 0.6F * fade);
			Vec3 hand = handPos(level, c, partial);
			if (hand != null && c.ended < 0) {
				drawThread(ctx, hand, center, rr, k, t, cam, firstPerson(c.owner));
			}
			drawSun(ctx, level, center, rr, k, t, fade, pulse, cam, camRot, c.owner);
		}
		for (Shot s : SHOTS.values()) {
			if (s.gone) {
				float g = 1.0F - sm((t - s.goneT) / 10.0F);
				if (g > 0.01F) {
					drawSun(ctx, level, shotPos(level, s, t, partial), s.radius * g, s.k, t, g, 0.0F, cam, camRot, -1);
				}
				continue;
			}
			Vec3 p = shotPos(level, s, t, partial);
			if (s.impactT < 0) {
				drawTrail(ctx, s, p, cam, camRot, t);
				drawSun(ctx, level, p, s.radius, s.k, t, 1.0F, 0.0F, cam, camRot, -1);
			} else {
				drawImpact(ctx, level, s, t - s.impactT, cam, camRot, t);
			}
		}
	}

	private static float sm(float k) {
		k = Mth.clamp(k, 0.0F, 1.0F);
		return k * k * (3.0F - 2.0F * k);
	}

	private static float out(float k) {
		k = Mth.clamp(k, 0.0F, 1.0F);
		return 1.0F - (1.0F - k) * (1.0F - k);
	}

	private static void v(VertexConsumer vc, PoseStack.Pose pose, Vector3f p, int color, float u, float w, Vector3f n) {
		vc.addVertex(pose, p.x, p.y, p.z).setColor(color).setUv(u, w).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL)
				.setNormal(pose, n.x, n.y, n.z);
	}

	/** Point de la sphère déformée : protubérances qui gonflent et se résorbent, contour légèrement irrégulier. */
	private static Vector3f sphere(float th, float ph, float r, float amp, float t, float seed) {
		float st = Mth.sin(th);
		Vector3f d = new Vector3f(st * Mth.cos(ph), Mth.cos(th), st * Mth.sin(ph));
		float disp = 1.0F + amp * (0.6F * Mth.sin(3 * th + t * 0.15F + ph * 2 + seed) * Mth.sin(2 * ph - t * 0.11F)
				+ 0.4F * Mth.sin(5 * ph + 4 * th + t * 0.3F + seed * 2));
		return d.mul(r * disp);
	}

	/** Une couche de sphère texturée (u autour, v du pôle nord au pôle sud), défilement (du, dv) dans le temps. */
	private static void sphereLayer(LevelRenderContext ctx, int tex, Vector3f c, float r, float amp, float t, float du, float dv,
			int color, int lod, float seed) {
		int segs = lod, rings = Math.max(6, lod / 2);
		ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), RenderTypes.entityTranslucent(SUN), (pose, vc) -> {
			for (int i = 0; i < rings; i++) {
				float th0 = Mth.PI * i / rings, th1 = Mth.PI * (i + 1) / rings;
				for (int j = 0; j < segs; j++) {
					float ph0 = Mth.TWO_PI * j / segs, ph1 = Mth.TWO_PI * (j + 1) / segs;
					Vector3f a = sphere(th0, ph0, r, amp, t, seed), b = sphere(th0, ph1, r, amp, t, seed);
					Vector3f cc = sphere(th1, ph1, r, amp, t, seed), d = sphere(th1, ph0, r, amp, t, seed);
					// la texture tourne (du) et se tord en montant (dv : décalage qui varie avec la hauteur, sans sortir de la bande)
					float sh0 = (float) i / rings * dv * 60.0F * Mth.sin(t * 0.02F), sh1 = (float) (i + 1) / rings * dv * 60.0F * Mth.sin(t * 0.02F);
					float u0 = (float) j / segs * 2 + t * du, u1 = (float) (j + 1) / segs * 2 + t * du;
					float v0 = band(tex, (float) i / rings), v1 = band(tex, (float) (i + 1) / rings);
					float a0 = u0 + sh0, a1 = u1 + sh0, b0 = u0 + sh1, b1 = u1 + sh1;
					v(vc, pose, new Vector3f(a).add(c), color, a0, v0, new Vector3f(a).normalize());
					v(vc, pose, new Vector3f(b).add(c), color, a1, v0, new Vector3f(b).normalize());
					v(vc, pose, new Vector3f(cc).add(c), color, b1, v1, new Vector3f(cc).normalize());
					v(vc, pose, new Vector3f(d).add(c), color, b0, v1, new Vector3f(d).normalize());
				}
			}
		});
	}

	/** Anneau face à la caméra (couronne d'éclipse) : u autour, v de r0 (0) à r1 (1). */
	private static void billboardRing(LevelRenderContext ctx, Identifier tex, Vector3f c, float r0, float r1, float spin, int color,
			Quaternionf camRot, int segs, float wobble, float t) {
		billboardRing(ctx, tex, c, r0, r1, spin, color, camRot, segs, wobble, t, 0.0F, 1.0F);
	}

	private static void billboardRing(LevelRenderContext ctx, Identifier tex, Vector3f c, float r0, float r1, float spin, int color,
			Quaternionf camRot, int segs, float wobble, float t, float va, float vb) {
		Vector3f right = new Vector3f(1, 0, 0).rotate(camRot), up = new Vector3f(0, 1, 0).rotate(camRot);
		Vector3f n = new Vector3f(right).cross(up).normalize();
		ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), RenderTypes.entityTranslucent(tex), (pose, vc) -> {
			for (int j = 0; j < segs; j++) {
				float a0 = Mth.TWO_PI * j / segs + spin, a1 = Mth.TWO_PI * (j + 1) / segs + spin;
				float w0 = 1.0F + wobble * Mth.sin(a0 * 7 + t * 0.2F), w1 = 1.0F + wobble * Mth.sin(a1 * 7 + t * 0.2F);
				Vector3f d0 = new Vector3f(right).mul(Mth.cos(a0)).add(new Vector3f(up).mul(Mth.sin(a0)));
				Vector3f d1 = new Vector3f(right).mul(Mth.cos(a1)).add(new Vector3f(up).mul(Mth.sin(a1)));
				float u0 = (float) j / segs * 4, u1 = (float) (j + 1) / segs * 4;
				v(vc, pose, new Vector3f(d0).mul(r0).add(c), color, u0, va, n);
				v(vc, pose, new Vector3f(d1).mul(r0).add(c), color, u1, va, n);
				v(vc, pose, new Vector3f(d1).mul(r1 * w1).add(c), color, u1, vb, n);
				v(vc, pose, new Vector3f(d0).mul(r1 * w0).add(c), color, u0, vb, n);
			}
		});
	}

	/** Anneau dans un plan (axe donné) : rubans qui s'enroulent, anneaux gravitationnels, ondes de choc. */
	private static void planeRing(LevelRenderContext ctx, Identifier tex, Vector3f c, Vector3f axis, float r0, float r1, float spin, int color,
			int segs) {
		planeRing(ctx, tex, c, axis, r0, r1, spin, color, segs, 0.0F, 1.0F);
	}

	private static void planeRing(LevelRenderContext ctx, Identifier tex, Vector3f c, Vector3f axis, float r0, float r1, float spin, int color,
			int segs, float va, float vb) {
		Vector3f a = new Vector3f(), b = new Vector3f();
		Vector3f ax = new Vector3f(axis).normalize();
		Vector3f ref = Math.abs(ax.y) < 0.9F ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0);
		ax.cross(ref, a).normalize();
		ax.cross(a, b).normalize();
		ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), RenderTypes.entityTranslucent(tex), (pose, vc) -> {
			for (int j = 0; j < segs; j++) {
				float a0 = Mth.TWO_PI * j / segs + spin, a1 = Mth.TWO_PI * (j + 1) / segs + spin;
				Vector3f d0 = new Vector3f(a).mul(Mth.cos(a0)).add(new Vector3f(b).mul(Mth.sin(a0)));
				Vector3f d1 = new Vector3f(a).mul(Mth.cos(a1)).add(new Vector3f(b).mul(Mth.sin(a1)));
				float u0 = (float) j / segs * 6, u1 = (float) (j + 1) / segs * 6;
				v(vc, pose, new Vector3f(d0).mul(r0).add(c), color, u0, va, ax);
				v(vc, pose, new Vector3f(d1).mul(r0).add(c), color, u1, va, ax);
				v(vc, pose, new Vector3f(d1).mul(r1).add(c), color, u1, vb, ax);
				v(vc, pose, new Vector3f(d0).mul(r1).add(c), color, u0, vb, ax);
			}
		});
	}

	/** Disque sombre face à la caméra (halo qui boit la lumière autour de la sphère). */
	private static void darkHalo(LevelRenderContext ctx, Vector3f c, float r, float a, Quaternionf camRot) {
		billboardRing(ctx, GuraMesh.GLOW, c, 0.0F, r, 0.0F, GuraMesh.argb(a, 0x05010A), camRot, 24, 0.0F, 0.0F);
	}

	/**
	 * Le Soleil Noir : couches de la sphère, couronne, rubans, anneaux gravitationnels, débris en orbite.
	 * owner : id du lanceur (débris du sol sous lui), -1 pour un projectile.
	 */
	private static void drawSun(LevelRenderContext ctx, ClientLevel level, Vec3 at, float r, float k, float t, float alpha, float pulse,
			Vec3 cam, Quaternionf camRot, int owner) {
		if (r <= 0.02F) {
			return;
		}
		Vector3f c = new Vector3f((float) (at.x - cam.x), (float) (at.y - cam.y), (float) (at.z - cam.z));
		float dist = c.length();
		int lod = dist < 24 ? 32 : dist < 64 ? 22 : 14;
		float boost = 1.0F + 0.25F * pulse;
		// halo sombre (la lumière disparaît autour du Soleil Noir)
		darkHalo(ctx, c, r * (1.4F + 0.25F * k) * boost, 0.45F * alpha, camRot);
		// noyau : un noir profond, presque un trou dans le ciel ; les courants ne font que l'onduler (à peine visibles)
		sphereLayer(ctx, SURFACE, c, r * 0.96F, 0.035F, t, 0.0035F, 0.0F, GuraMesh.argb(alpha, 0x3A3046), lod, 0.0F);
		// courants de ténèbres qui tournent dans l'autre sens et remontent (noirs)
		sphereLayer(ctx, SMOKE, c, r * 1.02F, 0.06F, t, -0.009F, -0.006F, GuraMesh.argb(0.9F * alpha, 0x1A141E), lod, 1.7F);
		// volutes extérieures : protubérances de fumée noire qui apparaissent et se résorbent
		sphereLayer(ctx, SMOKE, c, r * 1.1F * boost, 0.14F, t, 0.014F, -0.011F, GuraMesh.argb((0.45F + 0.3F * k) * alpha, 0x0C0810),
				Math.max(12, lod - 8), 3.1F);
		// seulement un fin contour violet (éclipse), qui s'avive à la charge maximale
		float cor = (0.45F + 0.55F * k) * alpha;
		billboardRing(ctx, CORONA, c, r * 0.985F, r * (1.12F + 0.1F * k + 0.35F * pulse), t * 0.006F, GuraMesh.argb(cor, 0x9A5CFF), camRot,
				48, 0.05F, t);
		billboardRing(ctx, CORONA, c, r * 0.99F, r * (1.06F + 0.05F * k + 0.2F * pulse), -t * 0.011F + 1.3F, GuraMesh.argb(0.6F * cor, 0x6A3AB8),
				camRot, 48, 0.08F, t + 40);
		// rubans noirs qui s'enroulent autour
		if (k > 0.12F) {
			float rib = Math.min(1.0F, (k - 0.12F) * 2.5F) * alpha;
			for (int q = 0; q < 3; q++) {
				float ang = t * (0.013F + 0.006F * q) + q * 2.1F;
				Vector3f axis = new Vector3f(Mth.sin(ang), 1.6F + q * 0.5F, Mth.cos(ang * 1.3F + q));
				planeRing(ctx, SUN, c, axis, r * (1.16F + 0.06F * q), r * (1.3F + 0.08F * q), t * (0.05F + 0.02F * q), GuraMesh.argb(0.85F * rib, 0x0C0614),
						36, band(SMOKE, 0.0F), band(SMOKE, 1.0F));
			}
		}
		// anneaux gravitationnels (à partir de 45 %) : ils s'élargissent et s'effacent en boucle
		if (k > 0.45F) {
			float g = Math.min(1.0F, (k - 0.45F) / 0.3F) * alpha;
			for (int q = 0; q < 2; q++) {
				float ph = ((t / 34.0F) + q * 0.5F) % 1.0F;
				float rr = r * (1.4F + 1.8F * ph);
				planeRing(ctx, SHOCK, new Vector3f(c).add(0, -r * 0.15F, 0), new Vector3f(0, 1, 0), rr, rr + r * 0.12F, 0.0F,
						GuraMesh.argb(0.4F * g * (1.0F - ph), 0x5A2EB0), 40);
			}
		}
		// débris du sol qui tournent autour du Soleil Noir
		if (owner >= 0 && k > 0.2F && dist > 2.0F) {
			Entity e = level.getEntity(owner);
			BlockState ground = e == null ? Blocks.STONE.defaultBlockState() : level.getBlockState(BlockPos.containing(e.getX(), e.getY() - 0.5, e.getZ()));
			if (ground.isAir()) {
				ground = Blocks.STONE.defaultBlockState();
			}
			BlockState g = ground;
			int count = 4 + (int) (14 * k);
			ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), GuraMesh.blockType(), (pose, vc) -> {
				Random rr = new Random(owner * 31L);
				for (int q = 0; q < count; q++) {
					float orbit = r * (1.5F + 0.9F * rr.nextFloat());
					float a = rr.nextFloat() * Mth.TWO_PI + t * (0.04F + 0.04F * rr.nextFloat());
					float tilt = (rr.nextFloat() - 0.5F) * 1.2F;
					Vector3f p = new Vector3f(Mth.cos(a) * orbit, Mth.sin(a * 1.7F) * orbit * 0.25F + tilt * r * 0.4F, Mth.sin(a) * orbit).add(c);
					Vector3f ax = new Vector3f(rr.nextFloat() - 0.5F, rr.nextFloat() - 0.5F, rr.nextFloat() - 0.5F).normalize();
					GuraMesh.blockCube(vc, pose, p, 0.12F + 0.12F * rr.nextFloat(), new Quaternionf().rotateAxis(t * 0.2F + q, ax), GuraMesh.sprite(g),
							0xFFFFFFFF, FULL);
				}
			});
		}
	}

	/** Traînée de ténèbres derrière le projectile. */
	private static void drawTrail(LevelRenderContext ctx, Shot s, Vec3 head, Vec3 cam, Quaternionf camRot, float t) {
		for (int q = 1; q < s.trail.size(); q++) {
			Vec3 p = s.trail.get(q);
			float f = 1.0F - q / (float) s.trail.size();
			Vector3f c = new Vector3f((float) (p.x - cam.x), (float) (p.y - cam.y), (float) (p.z - cam.z));
			billboardRing(ctx, SUN, c, 0.0F, s.radius * (0.35F + 0.75F * f), t * 0.05F + q, GuraMesh.argb(0.75F * f, 0x100818), camRot, 16,
					0.2F, t + q * 7, band(SMOKE, 0.0F), band(SMOKE, 1.0F));
		}
	}

	/** Impact : compression, explosion gravitationnelle, dissipation (le noyau s'effondre). */
	private static void drawImpact(LevelRenderContext ctx, ClientLevel level, Shot s, float a, Vec3 cam, Quaternionf camRot, float t) {
		Vec3 at = s.impactPos;
		Vector3f c = new Vector3f((float) (at.x - cam.x), (float) (at.y - cam.y), (float) (at.z - cam.z));
		float comp = BlackSun.COMPRESS;
		if (a < comp) {
			// compression : les ténèbres se replient vers le centre, la couronne s'embrase
			float e = sm(a / comp);
			drawSun(ctx, level, at, s.radius * (1.0F - 0.45F * e), s.k, t, 1.0F, e, cam, camRot, -1);
			billboardRing(ctx, CORONA, c, s.radius * 0.6F, s.radius * (2.4F - 1.0F * e), t * 0.05F, GuraMesh.argb(0.8F, 0xFFFFFF), camRot, 48, 0.2F, t);
			return;
		}
		float x = a - comp;
		// noyau qui s'effondre
		float core = s.radius * 0.55F * (1.0F - sm(x / 26.0F));
		if (core > 0.03F) {
			sphereLayer(ctx, SURFACE, c, core, 0.08F, t, 0.02F, 0.0F, GuraMesh.argb(1.0F, 0xFFFFFF), 24, 0.0F);
		}
		float e = Math.min(1.0F, x / 30.0F);
		if (e < 1.0F) {
			float fade = 1.0F - e;
			float hold = (float) Math.pow(fade, 0.6);
			float rad = Mth.lerp(out(Math.min(1.0F, x / 12.0F)), s.radius, s.blast);
			// boule de ténèbres pleine qui jaillit (noir absolu, courants violets), puis s'effiloche
			sphereLayer(ctx, SURFACE, c, rad * 0.72F, 0.16F, t, 0.03F, 0.01F, GuraMesh.argb(0.95F * hold * (1.0F - sm((x - 8) / 16.0F)), 0xFFFFFF), 30, 2.0F);
			// dôme de fumée noire qui s'étend et reste un instant suspendu
			sphereLayer(ctx, SMOKE, c, rad, 0.14F, t, 0.02F, -0.02F, GuraMesh.argb(0.95F * hold, 0xFFFFFF), 30, 5.0F);
			sphereLayer(ctx, SMOKE, c, rad * 1.12F, 0.2F, t, -0.015F, -0.03F, GuraMesh.argb(0.6F * hold, 0xFFFFFF), 24, 7.0F);
			// éclair de couronne
			billboardRing(ctx, CORONA, c, rad * 0.8F, rad * (1.5F + 0.4F * e), t * 0.02F, GuraMesh.argb(fade * fade, 0xB98CFF), camRot, 48, 0.15F, t);
			// anneaux d'onde de choc (plusieurs plans)
			Vector3f[] axes = {new Vector3f(0, 1, 0), new Vector3f(0.5F, 1, 0.2F), new Vector3f(-0.3F, 1, 0.6F)};
			for (int q = 0; q < axes.length; q++) {
				float eq = Math.min(1.0F, Math.max(0.0F, (x - q * 3.0F) / 22.0F));
				if (eq <= 0.0F || eq >= 1.0F) {
					continue;
				}
				float rr = s.blast * 1.3F * out(eq);
				planeRing(ctx, SHOCK, c, axes[q], rr, rr + 0.6F + s.blast * 0.12F, 0.0F, GuraMesh.argb(0.9F * (1.0F - eq), 0xA060FF), 56);
			}
			// rubans noirs projetés autour du point d'impact
			Random r = new Random((long) (s.impactT * 13));
			Vector3f right = new Vector3f(1, 0, 0).rotate(camRot), up = new Vector3f(0, 1, 0).rotate(camRot);
			ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), RenderTypes.entityTranslucent(SUN), (pose, vc) -> {
				Vector3f n = new Vector3f(right).cross(up);
				for (int q = 0; q < 14; q++) {
					Vector3f d = new Vector3f((float) r.nextGaussian(), (float) Math.abs(r.nextGaussian()) * 0.8F, (float) r.nextGaussian()).normalize();
					float len = s.blast * (0.6F + 0.6F * r.nextFloat()) * out(e);
					Vector3f side = new Vector3f(d).cross(new Vector3f(c).normalize()).normalize().mul(0.35F + s.radius * 0.18F);
					Vector3f p0 = new Vector3f(d).mul(s.radius * 0.5F).add(c), p1 = new Vector3f(d).mul(s.radius * 0.5F + len).add(c);
					int col = GuraMesh.argb(0.9F * fade, 0x0A0510), col1 = GuraMesh.argb(0.0F, 0x0A0510);
					float va = band(SMOKE, 0.0F), vb = band(SMOKE, 1.0F);
					v(vc, pose, new Vector3f(p0).sub(side), col, 0, va, n);
					v(vc, pose, new Vector3f(p0).add(side), col, 1, va, n);
					v(vc, pose, new Vector3f(p1).add(side), col1, 1, vb, n);
					v(vc, pose, new Vector3f(p1).sub(side), col1, 0, vb, n);
				}
			});
		}
		// dissipation : les ténèbres restent un instant suspendues, puis s'effacent
		if (x >= 30 && x < 60) {
			// dernières fumées noires suspendues qui s'effacent
			float d = 1.0F - sm((x - 30) / 30.0F);
			sphereLayer(ctx, SMOKE, c, s.blast * (1.0F + 0.15F * sm((x - 30) / 30.0F)), 0.25F, t, 0.01F, -0.01F, GuraMesh.argb(0.35F * d, 0xFFFFFF), 20, 9.0F);
		}
	}

	/** Le joueur charge-t-il un Soleil Noir (pour l'animation : tension selon la charge) ? */
	public static float chargeOf(Player p, float partial) {
		Charge c = CHARGES.get(p.getId());
		return c == null ? -1.0F : c.k(now() + partial);
	}

}
