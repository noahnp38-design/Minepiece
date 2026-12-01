package minepiece.noah.client.bomu;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.ability.bomu.BomuPose;
import minepiece.noah.ability.bomu.BomuTimes;
import minepiece.noah.client.haki.buso.BusoVisual;
import minepiece.noah.haki.BusoTimeline;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;

/**
 * Animations du joueur pour le Bomu Bomu no Mi (vue à la 3e personne), calculées sur chaque client à partir de la pose
 * synchronisée (BomuPose) et des durées partagées (BomuTimes) :
 *  - W Nose Fancy Cannon : la main droite monte au nez (tête un peu en arrière), puis pichenette sèche vers la visée ;
 *  - X Breeze Breath Bomb : grande inspiration (buste cambré, tête levée, bras tirés en arrière), puis souffle penché en
 *    avant, bras rejetés derrière ;
 *  - C Bomu Kick : appel accroupi, course penchée (grandes foulées), puis coup de pied haut de la jambe droite, buste
 *    rejeté en arrière, bras écartés pour l'équilibre ;
 *  - V Kibaku : bras grands ouverts, jambes écartées, tête renversée, le corps tremble de plus en plus ; à l'explosion,
 *    bras levés en croix.
 * Le corps entier se penche / tremble (setupRotations, voir AvatarRendererMixin) ; les fissures incandescentes de la partie
 * qui explose sont dessinées par BomuLayer (glowMask / glow).
 */
public final class BomuAnim {
	public static final int R_ARM = 1, L_ARM = 2, R_LEG = 4, L_LEG = 8, HEAD = 16, BODY = 32, ALL = 63;

	/** Pose courante : pose, ticks écoulés, durée annoncée, Haki de l'Armement (0..1), graine (tremblement). */
	public record View(int pose, float t, int dur, float haki, int seed) {
		/** Parties qui brillent (fissures incandescentes). */
		public int glowMask() {
			return switch (pose) {
				case BomuPose.NOSE -> R_ARM;
				case BomuPose.BREATH -> HEAD | BODY;
				case BomuPose.KICK_DASH, BomuPose.KICK_STRIKE -> R_LEG;
				case BomuPose.KIBAKU_CHARGE, BomuPose.KIBAKU_BLAST -> ALL;
				default -> 0;
			};
		}

		/** Intensité des fissures (0..1). */
		public float glow() {
			return switch (pose) {
				case BomuPose.NOSE -> sm(t / 5.0F) * (1.0F - sm((t - BomuTimes.NOSE_FLICK - 1) / 5.0F)) * 0.9F;
				case BomuPose.BREATH -> sm((t - BomuTimes.BREATH_BLOW + 3) / 4.0F) * (1.0F - sm((t - BomuTimes.BREATH_BLOW - 6) / 6.0F)) * 0.55F;
				case BomuPose.KICK_DASH -> 0.35F + 0.65F * sm(t / BomuTimes.KICK_WIND);
				case BomuPose.KICK_STRIKE -> 1.0F - sm((t - 2.0F) / 9.0F);
				case BomuPose.KIBAKU_CHARGE -> {
					float p = progress();
					yield Mth.clamp((float) Math.pow(p, 1.15) * (0.82F + 0.18F * Mth.sin(t * (0.5F + 1.8F * p))) + 0.08F, 0.0F, 1.0F);
				}
				case BomuPose.KIBAKU_BLAST -> 1.0F - sm(t / 9.0F);
				default -> 0.0F;
			};
		}

		/** Avancement de la charge du Kibaku (0..1). */
		public float progress() {
			return dur <= 0 ? 1.0F : Mth.clamp(t / dur, 0.0F, 1.0F);
		}
	}

	public static final RenderStateDataKey<View> KEY = RenderStateDataKey.create(() -> "minepiece bomu pose");

	private BomuAnim() {}

	/** Haki de l'Armement du joueur (0..1), lu sur son état synchronisé (même courbe que la glace du Hie). */
	public static float haki(Entity e, float partial) {
		float c = BusoVisual.coverage(e, partial);
		return sm((c - 4.0F) / (BusoTimeline.FULL - BusoTimeline.SETTLE - 4.0F));
	}

	public static View view(Entity entity, float partial) {
		int pose = BomuPose.pose(entity);
		if (pose == BomuPose.NONE) {
			return null;
		}
		return new View(pose, BomuPose.elapsed(entity, partial), BomuPose.duration(entity), haki(entity, partial), entity.getId());
	}

	public static View extract(Avatar entity, AvatarRenderState state, float partial) {
		View v = view(entity, partial);
		if (v != null && v.pose() == BomuPose.KICK_DASH && v.t() < BomuTimes.KICK_WIND) {
			state.isCrouching = true;   // appel : le joueur se ramasse avant la ruée
		}
		return v;
	}

	static float sm(float k) {
		k = Mth.clamp(k, 0.0F, 1.0F);
		return k * k * (3.0F - 2.0F * k);
	}

	static float out(float k) {
		k = Mth.clamp(k, 0.0F, 1.0F);
		return 1.0F - (1.0F - k) * (1.0F - k);
	}

	/** Sortie avec léger dépassement (geste sec). */
	static float back(float k) {
		k = Mth.clamp(k, 0.0F, 1.0F);
		float c1 = 1.9F, c3 = c1 + 1.0F;
		return 1.0F + c3 * (k - 1) * (k - 1) * (k - 1) + c1 * (k - 1) * (k - 1);
	}

	private static void set(ModelPart p, float x, float y, float z, float w) {
		p.xRot = Mth.lerp(w, p.xRot, x);
		p.yRot = Mth.lerp(w, p.yRot, y);
		p.zRot = Mth.lerp(w, p.zRot, z);
	}

	/** Poids de la pose : entrée en `in` ticks, sortie de `end - fade` à `end`. */
	private static float weight(float t, float in, float end, float fade) {
		return sm(t / in) * (1.0F - sm((t - (end - fade)) / fade));
	}

	/** Pose du modèle du joueur (appelée après l'animation vanilla). */
	public static void pose(HumanoidModel<?> m, View v) {
		if (v == null || v.t() < 0) {
			return;
		}
		float t = v.t();
		switch (v.pose()) {
			case BomuPose.NOSE -> nose(m, t);
			case BomuPose.BREATH -> breath(m, t);
			case BomuPose.KICK_DASH -> dash(m, t);
			case BomuPose.KICK_STRIKE -> strike(m, t);
			case BomuPose.KIBAKU_CHARGE -> charge(m, t, v.progress(), v.seed());
			case BomuPose.KIBAKU_BLAST -> blast(m, t);
			default -> {}
		}
	}

	private static void nose(HumanoidModel<?> m, float t) {
		float w = weight(t, 3.0F, BomuTimes.NOSE_END, 6.0F);
		if (t < BomuTimes.NOSE_FLICK) {
			// la main monte jusqu'au nez (bras plié vers le visage), la tête recule un peu
			float k = sm(t / 4.0F);
			set(m.rightArm, -2.05F + m.head.xRot * 0.4F, -0.62F + m.head.yRot, 0.0F, k * w);
			set(m.leftArm, -0.25F, 0.0F, -0.12F, k * w);
			m.head.xRot -= 0.18F * k;
			m.body.yRot -= 0.12F * k;
		} else {
			// pichenette : le bras part sec vers la visée, avec un petit dépassement
			float k = back((t - BomuTimes.NOSE_FLICK) / 2.5F);
			float aimX = m.head.xRot - 1.5708F, aimY = m.head.yRot + 0.08F;
			set(m.rightArm, Mth.lerp(k, -2.05F, aimX), Mth.lerp(k, -0.62F, aimY), 0.0F, w);
			set(m.leftArm, 0.35F, 0.0F, -0.2F, w);
			m.body.yRot += Mth.lerp(Mth.clamp(k, 0, 1), -0.12F, 0.28F) * w;
			m.rightLeg.xRot += -0.18F * w;
			m.leftLeg.xRot += 0.22F * w;
		}
	}

	private static void breath(HumanoidModel<?> m, float t) {
		float w = weight(t, 3.0F, BomuTimes.BREATH_END, 5.0F);
		float blow = sm((t - BomuTimes.BREATH_BLOW + 1.0F) / 2.5F);
		// inspiration : tête levée, bras tirés en arrière et écartés
		float inX = 0.55F, inZ = 0.5F;
		// souffle : bras rejetés loin derrière, tête dans l'axe du souffle
		float bX = 0.95F, bZ = 0.28F;
		set(m.rightArm, Mth.lerp(blow, inX, bX), 0.0F, Mth.lerp(blow, inZ, bZ), w);
		set(m.leftArm, Mth.lerp(blow, inX, bX), 0.0F, -Mth.lerp(blow, inZ, bZ), w);
		m.head.xRot = Mth.lerp(w, m.head.xRot, Mth.lerp(blow, -0.55F, m.head.xRot * 0.5F + 0.05F));
		m.rightLeg.xRot += 0.32F * blow * w;
		m.leftLeg.xRot += -0.3F * blow * w;
	}

	private static void dash(HumanoidModel<?> m, float t) {
		if (t < BomuTimes.KICK_WIND) {
			// appel accroupi (voir extract) : bras en garde devant
			float k = sm(t / 2.0F);
			set(m.rightArm, -0.55F, -0.2F, 0.1F, k);
			set(m.leftArm, -0.45F, 0.2F, -0.1F, k);
			return;
		}
		// course : grandes foulées rapides, bras opposés aux jambes
		float s = (t - BomuTimes.KICK_WIND) * 1.7F;
		float k = sm((t - BomuTimes.KICK_WIND) / 1.5F);
		float sw = Mth.sin(s);
		set(m.rightLeg, sw * 1.15F, 0.0F, 0.0F, k);
		set(m.leftLeg, -sw * 1.15F, 0.0F, 0.0F, k);
		set(m.rightArm, -sw * 1.2F + 0.2F, 0.0F, 0.15F, k);
		set(m.leftArm, sw * 1.2F + 0.2F, 0.0F, -0.15F, k);
	}

	private static void strike(HumanoidModel<?> m, float t) {
		float w = weight(t, 1.5F, BomuTimes.KICK_STRIKE, 5.0F);
		float k = back(t / 2.2F);
		// coup de pied haut de la jambe droite, l'autre jambe en appui, bras écartés pour l'équilibre
		set(m.rightLeg, Mth.lerp(Mth.clamp(k, 0, 1.2F), 0.4F, -1.8F), 0.0F, 0.08F, w);
		set(m.leftLeg, 0.28F, 0.0F, -0.06F, w);
		set(m.rightArm, 0.55F, 0.0F, 0.75F, w);
		set(m.leftArm, -0.35F, 0.0F, -1.05F, w);
		m.head.xRot = Mth.lerp(w, m.head.xRot, m.head.xRot * 0.5F + 0.25F);
	}

	private static void charge(HumanoidModel<?> m, float t, float p, int seed) {
		float w = sm(t / 6.0F);
		float shake = (0.02F + 0.1F * p * p);
		float j1 = Mth.sin(t * 2.9F + seed) * shake, j2 = Mth.sin(t * 3.7F + seed * 0.7F) * shake;
		// bras grands ouverts qui montent peu à peu, jambes écartées, tête renversée
		set(m.rightArm, -0.25F - 0.35F * p + j1, 0.0F, 1.25F + 0.25F * p + j2, w);
		set(m.leftArm, -0.25F - 0.35F * p - j2, 0.0F, -1.25F - 0.25F * p + j1, w);
		set(m.rightLeg, 0.05F, 0.0F, 0.28F, w);
		set(m.leftLeg, -0.05F, 0.0F, -0.28F, w);
		m.head.xRot = Mth.lerp(w, m.head.xRot, -0.25F - 0.4F * p + j1);
		m.head.yRot += j2 * 0.5F;
	}

	private static void blast(HumanoidModel<?> m, float t) {
		float w = weight(t, 1.0F, BomuTimes.KIBAKU_BLAST, 7.0F);
		// bras levés en croix, tête renversée
		set(m.rightArm, -0.4F, 0.0F, 2.1F, w);
		set(m.leftArm, -0.4F, 0.0F, -2.1F, w);
		set(m.rightLeg, 0.0F, 0.0F, 0.32F, w);
		set(m.leftLeg, 0.0F, 0.0F, -0.32F, w);
		m.head.xRot = Mth.lerp(w, m.head.xRot, -0.7F);
	}

	/** Le corps entier : penché (degrés, autour des hanches) et tremblement (blocs), appliqué dans setupRotations. */
	public static void body(View v, PoseStack ps) {
		if (v == null || v.t() < 0) {
			return;
		}
		float t = v.t();
		float lean = switch (v.pose()) {
			case BomuPose.BREATH -> {
				float w = weight(t, 3.0F, BomuTimes.BREATH_END, 5.0F);
				float blow = sm((t - BomuTimes.BREATH_BLOW + 1.0F) / 2.5F);
				yield Mth.lerp(blow, -13.0F, 17.0F) * w;
			}
			case BomuPose.KICK_DASH -> t < BomuTimes.KICK_WIND ? 0.0F : 22.0F * sm((t - BomuTimes.KICK_WIND) / 2.0F);
			case BomuPose.KICK_STRIKE -> -24.0F * weight(t, 1.5F, BomuTimes.KICK_STRIKE, 5.0F);
			case BomuPose.NOSE -> t < BomuTimes.NOSE_FLICK ? -4.0F * sm(t / 4.0F)
					: 7.0F * weight(t - BomuTimes.NOSE_FLICK, 1.0F, BomuTimes.NOSE_END - BomuTimes.NOSE_FLICK, 6.0F);
			case BomuPose.KIBAKU_CHARGE -> -6.0F * v.progress();
			case BomuPose.KIBAKU_BLAST -> -12.0F * weight(t, 1.0F, BomuTimes.KIBAKU_BLAST, 7.0F);
			default -> 0.0F;
		};
		if (v.pose() == BomuPose.KIBAKU_CHARGE) {
			float p = v.progress();
			float a = 0.006F + 0.045F * p * p;
			ps.translate(Mth.sin(t * 5.3F + v.seed()) * a, Math.abs(Mth.sin(t * 4.1F)) * a * 0.5F, Mth.cos(t * 6.1F + v.seed()) * a);
		}
		if (lean != 0.0F) {
			ps.translate(0.0F, 0.9F, 0.0F);
			ps.rotateDegrees(com.mojang.math.Axis.XP, -lean);
			ps.translate(0.0F, -0.9F, 0.0F);
		}
	}
}
