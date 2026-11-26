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
		col.submitCustomGeometry(ps, FlameMesh.type(FlameMesh.FLAME), (pose, vc) -> {
			if (finger > 0.01F) {
				// flamme au bout de l'index, qui jaillit plus fort à chaque tir
				float len = (0.22F + 0.35F * pulse) * finger * scale;
				FlameMesh.tongue(vc, pose, new Vector3f(hand).add(0, 0.06F, -0.05F), along, len, 0.16F * scale * (1 + pulse), time * 3.0F, seed, 0.15F,
						FlameMesh.argb(1.0F, 0xFFFFFF), 4);
			}
			if (fist > 0.01F) {
				// poing embrasé : langues tout autour, de plus en plus grandes
				for (int i = 0; i < 7; i++) {
					float a = i * 0.8976F + time * 0.2F;
					Vector3f d = new Vector3f((float) Math.cos(a) * 0.8F, 0.6F, (float) Math.sin(a) * 0.8F).normalize();
					FlameMesh.tongue(vc, pose, hand, d, 0.45F * fist * scale, 0.28F * fist * scale, time * 3.0F, seed + i, 0.2F,
							FlameMesh.argb(1.0F, 0xFFFFFF), 4);
				}
			}
			if (arms > 0.01F) {
				// les bras s'embrasent sur toute leur longueur
				for (int i = 0; i < 4; i++) {
					Vector3f p = new Vector3f(x, 0.1F + i * 0.17F, 0.0F);
					FlameMesh.tongue(vc, pose, p, new Vector3f(0.3F * (i % 2 == 0 ? 1 : -1), -0.2F, -1.0F).normalize(), 0.42F * arms * scale,
							0.24F * arms * scale, time * 3.0F, seed + i * 5, 0.25F, FlameMesh.argb(0.95F, 0xFFFFFF), 4);
				}
			}
			if (hands > 0.01F) {
				FlameMesh.tongue(vc, pose, hand, along, 0.3F * hands * scale, 0.22F * hands * scale, time * 3.0F, seed, 0.2F,
						FlameMesh.argb(1.0F, 0xFFFFFF), 4);
				FlameMesh.tongue(vc, pose, hand, up, 0.25F * hands * scale, 0.18F * hands * scale, time * 3.0F, seed + 7, 0.25F,
						FlameMesh.argb(0.9F, 0xFFFFFF), 4);
			}
		});
		float glow = Math.max(Math.max(finger * (0.4F + 0.6F * pulse), fist), Math.max(arms, hands));
		col.submitCustomGeometry(ps, FlameMesh.type(FlameMesh.GLOW), (pose, vc) ->
				FlameMesh.glow(vc, pose, hand, (0.25F + 0.35F * glow) * scale, FlameMesh.argb(0.55F + 0.4F * pulse, 0xFFC060), cam, time * 0.1F));
		if (fist > 0.3F) {
			col.submitCustomGeometry(ps, FlameMesh.type(FlameMesh.CORE), (pose, vc) ->
					FlameMesh.shell(vc, pose, hand, 0.16F * fist * scale, FlameMesh.argb(0.9F, 0xFFFFFF), 8, 6, time * 2.0F, 0.03F, 0.1F));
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
