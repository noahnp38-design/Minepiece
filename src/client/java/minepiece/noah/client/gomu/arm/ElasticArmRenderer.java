package minepiece.noah.client.gomu.arm;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.ability.gomu.GomuAbilities;
import minepiece.noah.ability.gomu.GomuConfig;
import minepiece.noah.client.gomu.GomuDebug;
import minepiece.noah.client.gomu.GomuFx;
import minepiece.noah.client.gomu.anim.GomuMoves;
import minepiece.noah.client.gomu.anim.Skeleton;
import minepiece.noah.client.haki.buso.BusoSkin;
import minepiece.noah.client.haki.buso.BusoVisual;
import minepiece.noah.haki.BusoTimeline;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Dessin des bras élastiques de tous les joueurs proches, dans le monde (un seul passage, pas d'entité par bras).
 *  - 3e personne (et les autres joueurs) : chaque bras part de l'épaule du squelette animé (anim/Skeleton), transformée
 *    exactement comme le modèle du joueur (orientation, inclinaison, accroupissement, échelle, position interpolée) : le
 *    bras reste collé au corps qui tourne, se penche et fléchit les jambes ; le bras du modèle remplacé est caché par
 *    GomuPose (et seulement lui).
 *  - 1re personne : les bras partent des coins bas de l'écran (repère de la caméra) et rejoignent les VRAIS points d'impact
 *    dans le monde ; la main normale concernée est cachée par FirstPersonGomuMixin.
 * Les deux vues lisent la même chorégraphie (anim/GomuMoves) : mêmes instants, mêmes impacts ; seul le repère change.
 * Le Haki du Red Hawk noircit l'avant-bras et le poing (texture BusoSkin sur la partie basse du bras seulement), les
 * flammes sont accrochées au bras et traînent derrière lui (jamais une boule de feu séparée).
 */
public final class ElasticArmRenderer {
	private static final float PX = (float) ElasticArmMesh.PX;
	/** Langue de flamme (tracée pointe vers le haut) et lueur. */
	private static final Identifier FLAME = minepiece.noah.MinePiece.id("textures/fx/gomu/flame.png");
	private static final Identifier GLOW = minepiece.noah.MinePiece.id("textures/fx/gomu/glow.png");
	private static final int CORE = 0xFFF2B0, FIRE = 0xFF8A26, EMBER = 0xE0301A;

	private ElasticArmRenderer() {}

	// ================================================================== repère de la vue

	/** Où partent les bras et comment se lisent les points du repère du torse (pixels depuis l'épaule). */
	public interface Space {
		boolean fp();

		Vec3 shoulder(boolean right);

		Vec3 point(boolean right, float x, float y, float z);

		/** Point dans le repère du CORPS (bassin non tourné ; 1re personne : la caméra), pixels depuis l'épaule. */
		default Vec3 pointBody(boolean right, float x, float y, float z) {
			return point(right, x, y, z);
		}

		Vec3 dir(float x, float y, float z);

		/** Un pixel du skin, en blocs. */
		double px();

		Vec3 side();

		Vec3 capDown();

		Vec3 capFront();

		Vec3 lightFacing();
	}

	/** 3e personne : squelette animé, transformé comme le modèle du joueur. */
	public static Space thirdPerson(Skeleton sk, Matrix4f m, Vec3 pos, float scale) {
		return new Space() {
			@Override
			public boolean fp() {
				return false;
			}

			@Override
			public Vec3 shoulder(boolean right) {
				return Skeleton.world(m, pos, (right ? sk.rightArm : sk.leftArm).pivot);
			}

			@Override
			public Vec3 point(boolean right, float x, float y, float z) {
				Vector3f pv = new Vector3f((right ? sk.rightArm : sk.leftArm).pivot).add(sk.torsoDir(x, y, z));
				return Skeleton.world(m, pos, pv);
			}

			@Override
			public Vec3 pointBody(boolean right, float x, float y, float z) {
				return Skeleton.world(m, pos, new Vector3f((right ? sk.rightArm : sk.leftArm).pivot).add(x, y, z));
			}

			@Override
			public Vec3 dir(float x, float y, float z) {
				return Skeleton.worldDir(m, sk.torsoDir(x, y, z));
			}

			@Override
			public double px() {
				return PX * scale;
			}

			@Override
			public Vec3 side() {
				return dir(-1, 0, 0);
			}

			@Override
			public Vec3 capDown() {
				return dir(0, 1, 0);
			}

			@Override
			public Vec3 capFront() {
				return dir(0, 0, -1);
			}

			@Override
			public Vec3 lightFacing() {
				return null;
			}
		};
	}

	/**
	 * 1re personne : repère de la caméra (avec son éventuel tremblement : les bras restent collés à l'écran) ; épaules aux
	 * coins bas de l'écran, un peu reculées ou avancées avec la rotation du torse.
	 */
	public static Space firstPerson(Vec3 eye, Quaternionf orientation, float twist) {
		Vector3f f3 = orientation.transform(new Vector3f(0, 0, -1)), u3 = orientation.transform(new Vector3f(0, 1, 0)),
				r3 = orientation.transform(new Vector3f(1, 0, 0));
		Vec3 f = new Vec3(f3.x, f3.y, f3.z), u = new Vec3(u3.x, u3.y, u3.z), r = new Vec3(r3.x, r3.y, r3.z);
		float tw = Mth.clamp(twist, -1.2F, 1.2F) * 0.14F;
		Vec3 oR = eye.add(r.scale(0.30)).add(u.scale(-0.58)).add(f.scale(0.20 - tw));
		Vec3 oL = eye.add(r.scale(-0.30)).add(u.scale(-0.58)).add(f.scale(0.20 + tw));
		return new Space() {
			@Override
			public boolean fp() {
				return true;
			}

			@Override
			public Vec3 shoulder(boolean right) {
				return right ? oR : oL;
			}

			@Override
			public Vec3 point(boolean right, float x, float y, float z) {
				Vec3 p = shoulder(right).add(dir(x, y, z).scale(PX * Math.sqrt(x * x + y * y + z * z)));
				if (z <= 3) {
					return p;
				}
				// main armée derrière l'épaule : elle passerait derrière la caméra ; elle reste visible dans le coin bas de
				// l'écran (comme la main vanilla), d'autant plus bas et à l'écart que le bras est tiré loin
				double k = Mth.clamp((z - 3) / 40.0, 0, 1);
				double s = right ? 1 : -1;
				Vec3 corner = eye.add(f.scale(0.44 - 0.10 * k)).add(r.scale(s * (0.30 + 0.08 * k) + Mth.clamp(-x * PX * 0.15, -0.05, 0.05)))
						.add(u.scale(-0.26 - 0.05 * k + Mth.clamp(-y * PX * 0.15, -0.05, 0.05)));
				return p.lerp(corner, Mth.clamp((z - 3) / 6.0, 0, 1));
			}

			@Override
			public Vec3 dir(float x, float y, float z) {
				Vec3 d = r.scale(-x).add(u.scale(-y)).add(f.scale(-z));
				return d.lengthSqr() < 1.0E-9 ? u.scale(-1) : d.normalize();
			}

			@Override
			public double px() {
				return PX;
			}

			@Override
			public Vec3 side() {
				return r;
			}

			@Override
			public Vec3 capDown() {
				return u.scale(-1);
			}

			@Override
			public Vec3 capFront() {
				return f;
			}

			@Override
			public Vec3 lightFacing() {
				return f.scale(-1);
			}
		};
	}

	// ================================================================== commande -> bras

	/** Bras élastiques d'une image (bras principaux d'abord, puis les images rémanentes). */
	public static List<ElasticArm> arms(Space sp, GomuMoves.Frame f, double time) {
		List<ElasticArm> out = new ArrayList<>(4 + f.ghosts.size());
		for (GomuMoves.Hand h : new GomuMoves.Hand[] {f.right, f.left}) {
			if (h.elastic) {
				out.add(resolve(sp, h, time));
			}
		}
		for (GomuMoves.Hand h : f.ghosts) {
			out.add(resolve(sp, h, time));
		}
		return out;
	}

	/**
	 * Une commande de bras -> un bras dans le monde : main (repère du torse et/ou point du monde), coude par cinématique
	 * inverse tant que le bras est à sa longueur naturelle, puis au milieu du bras (courbé de bend) quand il s'étire ;
	 * poignet et orientation de la main (poing dans l'axe de l'avant-bras ; paume tournée vers la cible, doigts vers le haut).
	 */
	public static ElasticArm resolve(Space sp, GomuMoves.Hand h, double time) {
		GomuConfig c = GomuConfig.get();
		ElasticArm a = new ElasticArm(h.right);
		double px = sp.px();
		float side = h.right ? 1 : -1;
		Vec3 S = sp.shoulder(h.right);
		Vec3 local = sp.point(h.right, h.lx, h.ly, h.lz);
		if (h.bodyFrame > 0) {
			local = local.lerp(sp.pointBody(h.right, h.lx, h.ly, h.lz), Math.min(1, h.bodyFrame));
		}
		Vec3 C = h.world == null || h.toWorld <= 0 ? local : local.lerp(h.world, Mth.clamp(h.toWorld, 0, 1));
		Vec3 d = C.subtract(S);
		double dist = d.length();
		Vec3 dn = dist < 1.0E-6 ? sp.capDown() : d.scale(1.0 / dist);
		double natural = (ElasticArmMesh.UPPER + ElasticArmMesh.FOREARM + 2) * px;
		// coude : articulé (cinématique inverse, vers l'arrière et l'extérieur) ou bras de caoutchouc
		Vec3 pole = sp.dir(-side * (0.35F + h.elbowOut), 0.25F, 1.0F);
		Vec3 eIk = ik(S, C, ElasticArmMesh.UPPER * px, (ElasticArmMesh.FOREARM + 2) * px, pole);
		double stretch = Ease(Mth.clamp((dist - natural) / Math.max(0.05, 6 * px), 0, 1));
		Vec3 bendDir = ElasticArmMesh.perp(sp.dir(h.bx, h.by, h.bz), dn);
		double bend = h.bend * px * c.curvature;
		if (h.shake > 0) {
			// tremblement sous tension : le milieu du bras vibre, la main reste en place
			bend += h.shake * px * (Math.sin(time * 4.7 + side) + 0.5 * Math.sin(time * 9.3)) * 0.8;
		}
		Vec3 mid = S.lerp(C, 0.46).add(bendDir.scale(bend));
		a.elbow = eIk.lerp(mid, stretch);
		a.elbowSharp = (float) (1 - stretch);
		a.shoulder = S;
		a.hand = C;
		a.shape = h.shape;
		a.side = sp.side();
		a.handScale = (float) c.fistScale * (float) (px / PX);
		a.squash = h.squash;
		double handLen = 2 * px * a.handScale;
		if (h.shape == ElasticArm.FIST) {
			a.handAxis = ElasticArmMesh.norm(C.subtract(a.elbow), dn);
			a.wrist = C.subtract(a.handAxis.scale(handLen));
		} else {
			Vec3 facing = ElasticArmMesh.norm(h.palmFacing, h.world != null ? h.world.subtract(S) : dn);
			a.palmNormal = facing;
			a.handAxis = ElasticArmMesh.perp(sp.dir(h.upX, h.upY, h.upZ), facing);
			a.wrist = C.subtract(a.handAxis.scale(handLen * 1.1)).subtract(facing.scale(0.6 * px));
		}
		a.waveAmp = h.waveAmp;
		a.waveCount = h.waveCount;
		a.wavePhase = h.wavePhase;
		a.alpha = h.alpha;
		a.haki = h.haki;
		a.fire = h.fire;
		a.glow = h.glow;
		a.width = (float) c.armWidth * (sp.fp() ? 0.85F : 1.0F) * (float) (px / PX);
		a.thin = (float) Mth.clamp(c.armThinning * Mth.clamp((dist - 1.5) / 10.0, 0, 1), 0, 0.6);
		a.shoulderCap = !sp.fp();
		a.capDown = sp.capDown();
		a.capFront = sp.capFront();
		a.lightFacing = sp.lightFacing();
		return a;
	}

	private static double Ease(double x) {
		return x * x * (3 - 2 * x);
	}

	/** Coude d'un bras à deux segments (a, b) de s vers c, du côté du pôle. */
	static Vec3 ik(Vec3 s, Vec3 c, double a, double b, Vec3 pole) {
		Vec3 d = c.subtract(s);
		double dist = d.length();
		Vec3 dir = dist < 1.0E-6 ? new Vec3(0, -1, 0) : d.scale(1.0 / dist);
		dist = Mth.clamp(dist, Math.abs(a - b) + 1.0E-3, a + b - 1.0E-4);
		double cosA = Mth.clamp((a * a + dist * dist - b * b) / (2 * a * dist), -1, 1);
		double sinA = Math.sqrt(1 - cosA * cosA);
		Vec3 n = ElasticArmMesh.perp(pole, dir);
		return s.add(dir.scale(a * cosA)).add(n.scale(a * sinA));
	}

	// ================================================================== rendu

	public static void render(LevelRenderContext ctx, Map<Integer, ElasticArmState> states, java.util.function.IntUnaryOperator gearTint, double now) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null || states.isEmpty()) {
			return;
		}
		var ls = ctx.levelState();
		float partial = ls.worldPartialTicks;
		Vec3 cam = ls.cameraRenderState.pos;
		boolean fpCam = mc.options.getCameraType().isFirstPerson();
		Map<Long, Integer> lightCache = new HashMap<>();
		ElasticArmMesh.Light light = pos -> lightCache.computeIfAbsent(BlockPos.asLong(Mth.floor(pos.x), Mth.floor(pos.y), Mth.floor(pos.z)),
				k -> {
					BlockPos bp = BlockPos.of(k);
					return level.getBrightness(LightLayer.BLOCK, bp) << 4 | level.getBrightness(LightLayer.SKY, bp) << 20;
				});
		for (Player p : level.players()) {
			ElasticArmState s = states.get(p.getId());
			if (s == null || p.isInvisible() || !(p instanceof AbstractClientPlayer cp)) {
				continue;
			}
			float t = (float) (now - s.start);
			boolean fp = fpCam && p == mc.getCameraEntity();
			if (fp && t < GomuFx.VANILLA_DROP) {
				continue;   // la main normale descend d'abord hors de l'écran (FirstPersonGomuMixin)
			}
			GomuFx.Posed posed = GomuFx.posed(p, partial);
			if (posed == null || posed.frame() == null) {
				continue;
			}
			Space sp = fp ? firstPerson(ls.cameraRenderState.pos, ls.cameraRenderState.orientation, posed.frame().body.twist + posed.frame().body.pelvisYaw)
					: thirdPerson(posed.skel(), posed.model(), posed.pos(), p.getScale());
			List<ElasticArm> arms = arms(sp, posed.frame(), now);
			if (fp) {
				// 1re personne : un côté où la main normale est dessinée (elle remonte) n'a plus de bras élastique
				arms.removeIf(a -> GomuFx.firstPersonDrop(p, a.right, partial) >= 0);
			}
			velocities(sp, s, p, t, arms, now);
			if (GomuDebug.enabled()) {
				GomuDebug.record(p, s, arms, now);
			}
			if (arms.isEmpty()) {
				continue;
			}
			boolean slim = cp.getSkin().model() == PlayerModelType.SLIM;
			boolean sleeveR = cp.isModelPartShown(PlayerModelPart.RIGHT_SLEEVE), sleeveL = cp.isModelPartShown(PlayerModelPart.LEFT_SLEEVE);
			Identifier base = cp.getSkin().body().texturePath();
			Identifier skin = BusoVisual.texture(cp, cp.getSkin(), partial);
			if (skin == null) {
				skin = base;
			}
			float ownHaki = BusoVisual.coverage(cp, partial);
			int armTint = gearTint.applyAsInt(s.gear);
			for (ElasticArm a : arms) {
				boolean solid = a.alpha >= 0.999F;
				boolean sleeve = solid && (a.right ? sleeveR : sleeveL);
				Identifier lower = a.haki > 0.25F ? BusoSkin.texture(base, slim, !a.right, Math.max(a.haki, ownHaki)) : skin;
				if (lower == null) {
					lower = skin;
				}
				var rtUpper = solid ? RenderTypes.entityCutout(skin) : RenderTypes.entityTranslucent(skin);
				if (lower.equals(skin)) {
					ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), rtUpper,
							(pose, vc) -> ElasticArmMesh.emit(pose, vc, cam, a, slim, sleeve, light, armTint, ElasticArmMesh.ALL));
				} else {
					var rtLower = solid ? RenderTypes.entityCutout(lower) : RenderTypes.entityTranslucent(lower);
					// Haki : avant-bras et poing durcis (peau noire du Haki), le haut du bras garde la peau du joueur
					int hakiTint = mixTint(armTint, a.haki);
					ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), rtUpper,
							(pose, vc) -> ElasticArmMesh.emit(pose, vc, cam, a, slim, sleeve, light, armTint, ElasticArmMesh.UPPER_PART));
					ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), rtLower,
							(pose, vc) -> ElasticArmMesh.emit(pose, vc, cam, a, slim, sleeve, light, hakiTint, ElasticArmMesh.LOWER_PART));
				}
			}
			for (ElasticArm a : arms) {
				if (a.alpha >= 0.999F && a.haki > BusoTimeline.FOCUS + 2) {
					hakiGloss(ctx, cam, a, now, fp);
				}
				if (a.alpha >= 0.999F && a.fire > 0.02F) {
					flames(ctx, cam, a, now, fp);
				}
			}
		}
	}

	/** Vitesse des mains en feu (blocs par tick) : la même chorégraphie un demi-tick plus tôt. */
	private static void velocities(Space sp, ElasticArmState s, Player p, float t, List<ElasticArm> arms, double now) {
		boolean any = false;
		for (ElasticArm a : arms) {
			any |= a.fire > 0.02F;
		}
		if (!any) {
			return;
		}
		GomuMoves.Frame prev = GomuMoves.frame(s, p, t - 0.5F);
		for (ElasticArm a : arms) {
			if (a.fire > 0.02F && a.alpha >= 0.999F) {
				GomuMoves.Hand h = a.right ? prev.right : prev.left;
				if (h.elastic) {
					a.velocity = a.hand.subtract(resolve(sp, h, now - 0.5).hand).scale(2.0);
				}
			}
		}
	}

	/** Le Haki ne prend pas la teinte rosée du Gear Second (l'armement est noir). */
	private static int mixTint(int tint, float haki) {
		float k = Mth.clamp((haki - BusoTimeline.FOCUS) / BusoTimeline.SPREAD, 0, 1);
		return ElasticArmMesh.lerpRgb(tint & 0xFFFFFF, 0xFFFFFF, k);
	}

	// ================================================================== Haki : reflet

	/** Reflet brillant qui court sur l'avant-bras et le poing durcis (une petite lueur qui glisse vers le poing). */
	private static void hakiGloss(LevelRenderContext ctx, Vec3 cam, ElasticArm a, double now, boolean fp) {
		float k = Mth.clamp((a.haki - BusoTimeline.FOCUS) / BusoTimeline.SPREAD, 0, 1);
		double u = (now * 0.09 + (a.right ? 0 : 0.5)) % 1.0;
		Vec3 tip = a.wrist.add(a.handAxis.scale(4 * PX));
		Vec3 at = a.elbow.lerp(tip, u);
		Vec3 out = ElasticArmMesh.perp(cam.subtract(at), a.strikeDir()).scale(2.2 * PX);
		Vec3 c = at.add(out);
		float alpha = 0.55F * k * Mth.sin(Mth.PI * (float) u);
		if (alpha < 0.02F || (fp && c.distanceTo(cam) < 0.3)) {
			return;
		}
		ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), RenderTypes.eyes(GLOW), (pose, vc) -> {
			billboard(pose, vc, cam, c, 0.09F, argb(alpha, 0xD8CCFF));
			billboard(pose, vc, cam, c, 0.03F, argb(alpha, 0xFFFFFF));
		});
	}

	// ================================================================== Red Hawk : flammes accrochées au bras

	/**
	 * Flammes du Red Hawk : langues de feu accrochées à l'avant-bras et au poing (pas une boule séparée), qui traînent
	 * derrière le bras selon sa vitesse et montent quand il ralentit ; cœur jaune-blanc près de la peau, orange, pointes
	 * rouges ; le poing noir reste visible au milieu (les flammes partent de sa surface).
	 */
	private static void flames(LevelRenderContext ctx, Vec3 cam, ElasticArm a, double now, boolean fp) {
		Vec3 axis = a.strikeDir();
		Vec3 v = a.velocity == null ? Vec3.ZERO : a.velocity;
		double speed = v.length();
		Vec3 back = speed > 0.05 ? v.scale(-1 / speed) : new Vec3(0, 1, 0);
		Vec3 trail = back.scale(Math.min(1, speed / 1.5)).add(0, 0.55 + 0.45 * (1 - Math.min(1, speed / 1.5)), 0).normalize();
		Vec3 tip = a.wrist.add(axis.scale(4 * PX * a.handScale));
		float fire = Mth.clamp(a.fire, 0, 1);
		float lenK = (float) (1 + Math.min(1.6, speed * 0.35));
		ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), RenderTypes.eyes(FLAME), (pose, vc) -> {
			int n = fp ? 9 : 16;
			for (int i = 0; i < n; i++) {
				float u = i / (float) (n - 1);
				// du milieu de l'avant-bras au bout du poing ; plus dense sur le poing
				float along = 0.35F + 0.65F * (float) Math.pow(u, 0.7);
				Vec3 base = a.elbow.lerp(tip, along);
				double ang = i * 2.39996 + now * 0.31;
				Vec3 r1 = ElasticArmMesh.perp(a.side == null ? new Vec3(1, 0, 0) : a.side, axis);
				Vec3 r2 = r1.cross(axis);
				Vec3 radial = r1.scale(Math.cos(ang)).add(r2.scale(Math.sin(ang)));
				base = base.add(radial.scale(2.3 * PX * a.handScale));
				float flick = 0.7F + 0.3F * Mth.sin((float) (now * 1.9 + i * 1.7)) + 0.15F * Mth.sin((float) (now * 4.3 + i * 0.9));
				float len = (0.22F + 0.3F * along) * fire * lenK * flick * (fp ? 0.6F : 1.0F);
				Vec3 dir = trail.add(radial.scale(0.35)).add(0, 0.12 * Math.sin(now * 2.1 + i), 0).normalize();
				int color = i % 3 == 0 ? CORE : i % 3 == 1 ? FIRE : EMBER;
				float alpha = fire * (0.65F + 0.35F * flick);
				if (fp && base.distanceTo(cam) < 0.5) {
					continue;
				}
				tongue(pose, vc, cam, base, dir, len, len * 0.42F, argb(alpha, color));
			}
			// lueur chaude autour du poing
			billboard(pose, vc, cam, a.hand, (fp ? 0.25F : 0.42F) * fire, argb(0.5F * fire, FIRE));
		});
	}

	/** Langue de flamme : quadrilatère d'axe dir (pointe au bout), tourné vers la caméra. */
	private static void tongue(PoseStack.Pose pose, VertexConsumer vc, Vec3 cam, Vec3 base, Vec3 dir, float len, float width, int color) {
		Vec3 tipP = base.add(dir.scale(len));
		Vec3 mid = base.add(tipP).scale(0.5).subtract(cam);
		Vec3 side = dir.cross(mid);
		if (side.lengthSqr() < 1.0E-8) {
			return;
		}
		side = side.normalize().scale(width * 0.5);
		Vec3 b0 = base.subtract(side).subtract(dir.scale(len * 0.15)), b1 = base.add(side).subtract(dir.scale(len * 0.15));
		Vec3 t0 = tipP.subtract(side), t1 = tipP.add(side);
		v(pose, vc, cam, b0, color, 0, 1);
		v(pose, vc, cam, b1, color, 1, 1);
		v(pose, vc, cam, t1, color, 1, 0);
		v(pose, vc, cam, t0, color, 0, 0);
	}

	/** Carré tourné vers la caméra (demi-taille size). */
	static void billboard(PoseStack.Pose pose, VertexConsumer vc, Vec3 cam, Vec3 c, float size, int color) {
		Vec3 to = cam.subtract(c);
		if (to.lengthSqr() < 1.0E-6) {
			return;
		}
		to = to.normalize();
		Vec3 r = ElasticArmMesh.perp(new Vec3(0, 1, 0).cross(to), to).scale(size);
		Vec3 u = to.cross(r).normalize().scale(size);
		v(pose, vc, cam, c.subtract(r).subtract(u), color, 0, 1);
		v(pose, vc, cam, c.add(r).subtract(u), color, 1, 1);
		v(pose, vc, cam, c.add(r).add(u), color, 1, 0);
		v(pose, vc, cam, c.subtract(r).add(u), color, 0, 0);
	}

	static void v(PoseStack.Pose pose, VertexConsumer vc, Vec3 cam, Vec3 p, int color, float u, float vv) {
		vc.addVertex(pose, (float) (p.x - cam.x), (float) (p.y - cam.y), (float) (p.z - cam.z)).setColor(color).setUv(u, vv)
				.setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(pose, 0, 1, 0);
	}

	static int argb(float a, int rgb) {
		return Mth.clamp((int) (a * 255), 0, 255) << 24 | (rgb & 0xFFFFFF);
	}

	// ================================================================== orientation du corps

	/** Orientation du corps pendant une technique : face au regard, ou face au point d'accroche du Rocket. */
	public static float bodyYaw(Player p, ElasticArmState s, float partial) {
		if (s != null && s.action == GomuAbilities.ACT_ROCKET) {
			Vec3 d = s.target.subtract(p.getPosition(partial));
			if (d.x * d.x + d.z * d.z > 0.04) {
				return (float) Math.toDegrees(Math.atan2(-d.x, d.z));
			}
		}
		return Mth.rotLerp(partial, p.yHeadRotO, p.getYHeadRot());
	}

	/** Un vecteur unitaire perpendiculaire à n (de préférence horizontal). */
	public static Vec3 perpOf(Vec3 n) {
		Vec3 r = n.cross(new Vec3(0, 1, 0));
		if (r.lengthSqr() < 1.0E-6) {
			r = n.cross(new Vec3(1, 0, 0));
		}
		return r.normalize();
	}

	/** v normalisé, ou fallback (normalisé) si v est presque nul. */
	public static Vec3 norm(Vec3 v, Vec3 fallback) {
		return ElasticArmMesh.norm(v, fallback);
	}
}
