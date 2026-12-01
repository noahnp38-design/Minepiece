package minepiece.noah.client.supa;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.ability.supa.SupaPose;
import minepiece.noah.ability.supa.SupaTimes;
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
 * Animations du joueur pour le Supa Supa no Mi, fidèles à Daz Bones (Mr. 1), calculées sur chaque client à partir de la
 * pose synchronisée (SupaPose) et des durées partagées (SupaTimes) :
 *  - W Spider : jambes écartées, avant-bras croisés à l'horizontale devant la poitrine, immobile ; corps d'acier ;
 *  - X Sparkling Daisy : mains ramenées aux hanches, ruée bras tendus poignets joints, puis les bras s'ouvrent en grand ;
 *  - C Atomic Spar : bras croisés en X devant le visage, puis taille en X vers le bas ;
 *  - V Spiral Hollow : rafale de coups de poing, avant-bras couverts de lames circulaires qui tournent.
 * Les lames, les doigts-lames, les scies et la peau d'acier sont dessinés par SupaLayer.
 */
public final class SupaAnim {
	/** Pose courante : pose, ticks écoulés, durée annoncée, Haki de l'Armement (0..1). */
	public record View(int pose, float t, int dur, float haki) {
		/** Grandes lames le long des avant-bras (0..1). */
		public float blades() {
			return switch (pose) {
				case SupaPose.DAISY_WIND -> sm(t / SupaTimes.BLADE_GROW);
				case SupaPose.DAISY_LUNGE, SupaPose.SPAR_CROSS -> 1.0F;
				case SupaPose.DAISY_RELEASE -> 1.0F - sm((t - (SupaTimes.DAISY_RELEASE - 3)) / 3.0F);
				case SupaPose.SPAR_SLASH -> 1.0F - sm((t - (SupaTimes.SPAR_SLASH - 3)) / 3.0F);
				default -> 0.0F;
			};
		}

		/** Doigts changés en lames (griffes, 0..1). */
		public float claws() {
			return pose == SupaPose.SPAR_CROSS ? sm(t / SupaTimes.BLADE_GROW) : blades();
		}

		/** Lames circulaires qui tournent autour des avant-bras (Spiral Hollow, 0..1). */
		public float saws() {
			return pose == SupaPose.SPIRAL ? sm(t / SupaTimes.BLADE_GROW) * (1.0F - sm((t - SupaTimes.SPIRAL - 1.0F) / 4.0F)) : 0.0F;
		}

		/** Peau d'acier (Spider, 0..1). */
		public float steel() {
			return pose == SupaPose.SPIDER ? sm(t / 4.0F) * (1.0F - sm((t - (SupaTimes.SPIDER - 5)) / 5.0F)) : 0.0F;
		}

		/** Angle des scies (radians). */
		public float spin() {
			return t * 1.9F;
		}
	}

	public static final RenderStateDataKey<View> KEY = RenderStateDataKey.create(() -> "minepiece supa pose");

	private SupaAnim() {}

	/** Haki de l'Armement du joueur (0..1), lu sur son état synchronisé (même courbe que le Bomu). */
	public static float haki(Entity e, float partial) {
		float c = BusoVisual.coverage(e, partial);
		return sm((c - 4.0F) / (BusoTimeline.FULL - BusoTimeline.SETTLE - 4.0F));
	}

	public static View view(Entity entity, float partial) {
		int pose = SupaPose.pose(entity);
		if (pose == SupaPose.NONE) {
			return null;
		}
		return new View(pose, SupaPose.elapsed(entity, partial), SupaPose.duration(entity), haki(entity, partial));
	}

	public static View extract(Avatar entity, AvatarRenderState state, float partial) {
		View v = view(entity, partial);
		if (v != null && v.pose() == SupaPose.DAISY_WIND) {
			state.isCrouching = true;   // élan : le joueur se ramasse avant la ruée
		}
		return v;
	}

	static float sm(float k) {
		k = Mth.clamp(k, 0.0F, 1.0F);
		return k * k * (3.0F - 2.0F * k);
	}

	/** Sortie avec léger dépassement (geste sec). */
	static float back(float k) {
		k = Mth.clamp(k, 0.0F, 1.0F);
		float c1 = 1.7F, c3 = c1 + 1.0F;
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
			case SupaPose.SPIDER -> {
				// garde : avant-bras croisés à l'horizontale devant la poitrine, jambes écartées, immobile
				float w = weight(t, 3.0F, SupaTimes.SPIDER, 5.0F);
				set(m.rightArm, -1.5F, -0.9F, 0.0F, w);
				set(m.leftArm, -1.3F, 0.9F, 0.0F, w);
				set(m.rightLeg, -0.05F, 0.0F, 0.32F, w);
				set(m.leftLeg, -0.05F, 0.0F, -0.32F, w);
				m.head.xRot = Mth.lerp(w, m.head.xRot, 0.15F);
			}
			case SupaPose.DAISY_WIND -> {
				float w = sm(t / 2.0F);
				set(m.rightArm, 0.75F, 0.0F, 0.28F, w);
				set(m.leftArm, 0.75F, 0.0F, -0.28F, w);
			}
			case SupaPose.DAISY_LUNGE -> {
				// bras tendus devant, poignets joints
				float w = sm(t / 1.5F);
				float aim = -1.57F + m.head.xRot * 0.5F;
				set(m.rightArm, aim, -0.24F, 0.0F, w);
				set(m.leftArm, aim, 0.24F, 0.0F, w);
				float run = t * 2.2F;
				m.rightLeg.xRot = Mth.cos(run) * 1.1F;
				m.leftLeg.xRot = -Mth.cos(run) * 1.1F;
			}
			case SupaPose.DAISY_RELEASE -> {
				// les bras s'ouvrent en grand : les coupes partent en éventail
				float w = weight(t, 0.5F, SupaTimes.DAISY_RELEASE, 4.0F);
				float k = back(t / 3.0F);
				set(m.rightArm, Mth.lerp(k, -1.57F, -1.45F), Mth.lerp(k, -0.24F, 1.3F), 0.0F, w);
				set(m.leftArm, Mth.lerp(k, -1.57F, -1.45F), Mth.lerp(k, 0.24F, -1.3F), 0.0F, w);
			}
			case SupaPose.SPAR_CROSS -> {
				// bras croisés en X devant le visage, doigts-lames vers le haut
				float w = sm(t / 3.0F);
				set(m.rightArm, -2.25F, -0.62F, 0.0F, w);
				set(m.leftArm, -2.25F, 0.62F, 0.0F, w);
				m.head.xRot = Mth.lerp(w, m.head.xRot, 0.1F);
			}
			case SupaPose.SPAR_SLASH -> {
				// taille en X vers le bas : les bras s'abattent en s'écartant
				float w = weight(t, 0.5F, SupaTimes.SPAR_SLASH, 4.0F);
				float k = back(t / 2.5F);
				set(m.rightArm, Mth.lerp(k, -2.25F, -0.35F), Mth.lerp(k, -0.62F, 0.45F), Mth.lerp(k, 0.0F, 0.55F), w);
				set(m.leftArm, Mth.lerp(k, -2.25F, -0.35F), Mth.lerp(k, 0.62F, -0.45F), Mth.lerp(k, 0.0F, -0.55F), w);
			}
			case SupaPose.SPIRAL -> {
				// rafale de coups de poing, les scies tournent sur les avant-bras
				float w = weight(t, 2.0F, SupaTimes.SPIRAL + SupaTimes.SPIRAL_END, 4.0F);
				float ph = t * 1.7F;
				float er = 0.5F + 0.5F * Mth.sin(ph), el = 0.5F - 0.5F * Mth.sin(ph);
				float aim = m.head.xRot * 0.5F;
				set(m.rightArm, Mth.lerp(er, -0.9F, -1.6F) + aim, -0.14F, 0.0F, w);
				set(m.leftArm, Mth.lerp(el, -0.9F, -1.6F) + aim, 0.14F, 0.0F, w);
				m.body.yRot += Mth.sin(ph) * 0.18F * w;
				float run = t * 1.6F;
				m.rightLeg.xRot = Mth.lerp(w, m.rightLeg.xRot, Mth.cos(run) * 0.8F);
				m.leftLeg.xRot = Mth.lerp(w, m.leftLeg.xRot, -Mth.cos(run) * 0.8F);
			}
			default -> {}
		}
	}

	/** Le corps entier se penche (autour des hanches), appliqué dans setupRotations. */
	public static void body(View v, PoseStack ps) {
		if (v == null || v.t() < 0) {
			return;
		}
		float t = v.t();
		float lean = switch (v.pose()) {
			case SupaPose.DAISY_LUNGE -> 28.0F * sm(t / 1.5F);
			case SupaPose.DAISY_RELEASE -> 28.0F * (1.0F - sm(t / 6.0F));
			case SupaPose.SPAR_CROSS -> -6.0F * sm(t / 4.0F);
			case SupaPose.SPAR_SLASH -> Mth.lerp(back(t / 2.5F), -6.0F, 16.0F) * weight(t, 0.5F, SupaTimes.SPAR_SLASH, 5.0F);
			case SupaPose.SPIRAL -> 12.0F * weight(t, 2.0F, SupaTimes.SPIRAL + SupaTimes.SPIRAL_END, 4.0F);
			default -> 0.0F;
		};
		if (lean != 0.0F) {
			ps.translate(0.0F, 0.9F, 0.0F);
			ps.rotateDegrees(com.mojang.math.Axis.XP, -lean);
			ps.translate(0.0F, -0.9F, 0.0F);
		}
	}
}
