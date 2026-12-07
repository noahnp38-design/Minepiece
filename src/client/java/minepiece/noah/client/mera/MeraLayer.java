package minepiece.noah.client.mera;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Flammes attachées au corps du lanceur (3e personne, et vue des autres joueurs) : flamme au bout de l'index (Higan,
 * flash orange à chaque tir), poing embrasé qui grossit (Hiken), bras embrasés (Hibashira), mains enflammées (Entei).
 * Elles suivent exactement le bras animé (repère du bras du modèle). En 1re personne, submitFirstPerson dessine les
 * mêmes flammes sur le bras affiché, réduites pour ne pas masquer la vue.
 */
@SuppressWarnings({"rawtypes", "unchecked"})
public class MeraLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	/** Bout de la main dans le repère du bras (unités de modèle / 16). */
	private static final float HAND_Y = 11.5F / 16.0F;

	public MeraLayer(AvatarRenderer renderer) {
		super(renderer);
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
		MeraAnim.View v = state.getData(MeraAnim.KEY);
		if (v == null || state.isInvisible) {
			return;
		}
		boolean rightMain = state.mainArm != HumanoidArm.LEFT;
		ModelPart main = rightMain ? this.getParentModel().rightArm : this.getParentModel().leftArm;
		ModelPart off = rightMain ? this.getParentModel().leftArm : this.getParentModel().rightArm;
		Quaternionf cam = Minecraft.getInstance().gameRenderer.mainCamera().rotation();
		float time = state.ageInTicks;
		armFlames(poseStack, collector, main, rightMain, v, true, time, cam, 1.0F);
		armFlames(poseStack, collector, off, !rightMain, v, false, time, cam, 1.0F);
	}

	/**
	 * Flammes d'un bras. Repère du bras : +Y le long du bras vers la main, l'avant du modèle vers -Z.
	 * @param scale réduction (1re personne)
	 */
	private static void armFlames(PoseStack ps, SubmitNodeCollector col, ModelPart arm, boolean rightArm, MeraAnim.View v, boolean primary,
			float time, Quaternionf cam, float scale) {
		float finger = v.finger();   // Higan : les deux mains tirent
		float pulse = primary ? v.pulse() : v.pulse2();
		float fist = primary ? v.fist() : 0.0F;
		float arms = v.arms();
		float hands = v.hands();
		if (finger <= 0.01F && fist <= 0.01F && arms <= 0.01F && hands <= 0.01F) {
			return;
		}
		float x = (rightArm ? -1.0F : 1.0F) / 16.0F;
		ps.pushPose();
		arm.translateAndRotate(ps);
		Vector3f hand = new Vector3f(x, HAND_Y, 0.0F);
		Vector3f along = new Vector3f(0, 1, 0);
		Vector3f up = new Vector3f(0, -1, 0);   // vers l'épaule : le feu remonte le long du bras levé
		int seed = rightArm ? 3 : 11;
		int fr = 0;   // graine fixe : les mèches 3D s'animent avec time
		int white = MeraToon.argb(1.0F, 0xFFFFFF);
		// flammes toon (mêmes aplats que les attaques) : deux plans croisés le long de chaque axe
		col.submitCustomGeometry(ps, net.minecraft.client.renderer.rendertype.RenderTypes.entityTranslucentEmissive(MeraToon.FLAME_FLIP), (pose, vc) -> {
			// le haut du monde dans le repère du bras : les mèches se courbent vers le ciel
			Vector3f liftL = new org.joml.Matrix3f(pose.normal()).transpose().transform(new Vector3f(0, 1, 0)).normalize();
			if (finger > 0.01F) {
				// flamme au bout de l'index, qui jaillit plus fort à chaque tir
				float len = (0.3F + 0.45F * pulse) * finger * scale;
				MeraToon.crossFlame(vc, pose, new Vector3f(hand).add(0, 0.02F, -0.05F), along, len, len * 0.62F, white, fr + seed, time, liftL);
			}
			if (fist > 0.01F) {
				// Hiken : TOUT le bras s'embrase, de l'épaule au poing ; les flammes montent vers le ciel (sens du monde, quelle
				// que soit la pose du bras : la verticale est ramenée dans le repère du bras)
				float k = Math.min(1.0F, fist);
				org.joml.Matrix3f inv = new org.joml.Matrix3f(pose.normal()).transpose();
				Vector3f upL = inv.transform(new Vector3f(0, 1, 0)).normalize();
				for (int ring = 0; ring < 6; ring++) {
					float y = -0.08F + ring * 0.135F;   // de l'épaule (haut du bras) jusqu'au poignet
					for (int s = 0; s < 4; s++) {
						float a = s * 1.5708F + ring * 0.7F + time * 0.12F;
						Vector3f out = new Vector3f((float) Math.cos(a), 0.0F, (float) Math.sin(a));
						Vector3f p = new Vector3f(x + out.x * 0.13F, y, out.z * 0.13F);
						Vector3f axis = new Vector3f(out).mul(0.55F).add(new Vector3f(upL).mul(0.95F)).normalize();
						float len = (0.34F + 0.1F * (float) Math.sin(time * 0.7F + ring * 1.3F + s)) * k * scale * (0.75F + 0.35F * ring / 5.0F);
						MeraToon.crossFlame(vc, pose, p, axis, len, len * 0.62F, white, fr + seed + ring * 4 + s, time, liftL);
					}
				}
				// poing : grandes flammes tout autour
				for (int i = 0; i < 6; i++) {
					float a = i * 1.0472F + time * 0.15F;
					Vector3f d = new Vector3f((float) Math.cos(a) * 0.7F, -0.5F, (float) Math.sin(a) * 0.7F).normalize();
					float len = 0.5F * fist * scale;
					MeraToon.crossFlame(vc, pose, new Vector3f(hand).add(new Vector3f(d).mul(0.05F)), d, len, len * 0.65F, white, fr + seed + i * 3, time, liftL);
				}
				MeraToon.crossFlame(vc, pose, hand, along, 0.35F * fist * scale, 0.3F * fist * scale, white, fr + seed + 20, time, liftL);
			}
			if (arms > 0.01F) {
				// les bras s'embrasent sur toute leur longueur
				for (int i = 0; i < 4; i++) {
					Vector3f p = new Vector3f(x, 0.12F + i * 0.17F, 0.0F);
					Vector3f d = new Vector3f(0.35F * (i % 2 == 0 ? 1 : -1), -0.25F, -1.0F).normalize();
					float len = 0.5F * arms * scale;
					MeraToon.crossFlame(vc, pose, p, d, len, len * 0.62F, MeraToon.argb(0.95F, 0xFFFFFF), fr + seed + i * 5, time, liftL);
				}
			}
			if (hands > 0.01F) {
				MeraToon.crossFlame(vc, pose, hand, along, 0.4F * hands * scale, 0.26F * hands * scale, white, fr + seed, time, liftL);
				MeraToon.crossFlame(vc, pose, hand, up, 0.32F * hands * scale, 0.22F * hands * scale, MeraToon.argb(0.95F, 0xFFFFFF), fr + seed + 7, time, liftL);
			}
		});
		if (fist > 0.25F) {
			// le bras DEVIENT feu : manchon de feu (maillage de Blender + texture de feu qui défile vers l'épaule) qui
			// recouvre tout le bras, plus une boule de feu au poing
			float k = Math.min(1.0F, fist);
			float sx = 0.158F * (0.85F + 0.15F * k), sy = 0.43F * (0.9F + 0.1F * k);
			float r = 0.15F * fist * Math.max(scale, 0.8F);
			Vector3f sleeve = new Vector3f(x, 0.27F, 0.0F);
			MeraMesh ball = MeraMesh.get("sun");
			col.submitCustomGeometry(ps, net.minecraft.client.renderer.rendertype.RenderTypes.entityTranslucentEmissive(MeraMesh.FIRE_SCROLL), (pose, vc) -> {
				ball.drawFire(vc, pose, sleeve, null, sx * 1.05F, sy * 1.02F, sx * 1.05F, time * 0.01F, time * 0.06F, 1.0F, 1.0F,
						MeraToon.argb(0.95F, 0xFFFFFF), MeraToon.argb(0.25F, 0xFFC080));
				ball.drawFire(vc, pose, hand, null, r, r, r, time * 0.02F, time * 0.08F, 1.0F, 1.0F, MeraToon.argb(1.0F, 0xFFFFFF),
						MeraToon.argb(0.3F, 0xFFC080));
			});
		}
		ps.popPose();
	}

	/**
	 * 1re personne : appelé à la fin du rendu d'une main (AvatarRenderer.renderRightHand / renderLeftHand), dans le repère
	 * de la vue. Les flammes suivent le bras affiché ; réduites pour ne pas cacher la vue.
	 */
	public static void submitFirstPerson(PoseStack poseStack, SubmitNodeCollector collector, ModelPart arm, boolean rightArm) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return;
		}
		float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		MeraAnim.View v = MeraAnim.of(mc.player, partial);
		if (v == null) {
			return;
		}
		boolean primary = (mc.player.getMainArm() == HumanoidArm.RIGHT) == rightArm;
		armFlames(poseStack, collector, arm, rightArm, v, primary, mc.player.tickCount + partial, new Quaternionf(), 0.6F);
	}
}
