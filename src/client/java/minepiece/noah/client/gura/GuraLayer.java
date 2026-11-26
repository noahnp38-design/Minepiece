package minepiece.noah.client.gura;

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

/**
 * Gura Gura no Mi, 3e personne : sphères de vibrations accrochées aux vrais poings du modèle (elles suivent parfaitement
 * les bras animés, pour tous les joueurs). La 1re personne passe par submitFirstPerson (appelé depuis le rendu de la main).
 */
@SuppressWarnings({"rawtypes", "unchecked"})
public class GuraLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	/** Position du poing dans le repère du bras (unités de modèle / 16) : bout de la main. */
	private static final float FIST_Y = 11.0F / 16.0F;

	public GuraLayer(AvatarRenderer renderer) {
		super(renderer);
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
		GuraAnim.View v = state.getData(GuraAnim.KEY);
		if (v == null || state.isInvisible) return;
		boolean rightMain = state.mainArm != HumanoidArm.LEFT;
		float right = rightMain ? v.rightR() : v.leftR();
		float left = rightMain ? v.leftR() : v.rightR();
		Quaternionf cam = Minecraft.getInstance().gameRenderer.mainCamera().rotation();
		float time = state.ageInTicks;
		if (right > 0.01F) fist(poseStack, collector, this.getParentModel().rightArm, -1.0F, right, v.energy(), time, cam);
		if (left > 0.01F) fist(poseStack, collector, this.getParentModel().leftArm, 1.0F, left, v.energy(), time, cam);
	}

	private static void fist(PoseStack poseStack, SubmitNodeCollector collector, ModelPart arm, float x, float r, float energy,
			float time, Quaternionf cam) {
		poseStack.pushPose();
		arm.translateAndRotate(poseStack);
		poseStack.translate(x / 16.0F, FIST_Y, 0.0F);
		GuraMesh.vibrationSphere(poseStack, collector, r, energy, time, cam);
		poseStack.popPose();
	}

	/**
	 * 1re personne : appelé à la fin du rendu d'une main (AvatarRenderer.renderRightHand / renderLeftHand), dans le repère
	 * de la vue ; la sphère suit exactement le bras affiché (pose vanilla ou animation du Gura Gura).
	 */
	public static void submitFirstPerson(PoseStack poseStack, SubmitNodeCollector collector, ModelPart arm, boolean rightArm) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		GuraAnim.View v = GuraAnim.of(mc.player, partial);
		if (v == null) return;
		boolean primary = (mc.player.getMainArm() == HumanoidArm.RIGHT) == rightArm;
		float r = primary ? v.rightR() : v.leftR();
		if (r <= 0.01F) return;
		poseStack.pushPose();
		arm.translateAndRotate(poseStack);
		poseStack.translate((rightArm ? -1.0F : 1.0F) / 16.0F, FIST_Y, 0.0F);
		// en 1re personne la sphère paraît plus grosse (près de la caméra) : on la réduit un peu
		GuraMesh.vibrationSphere(poseStack, collector, r * 0.48F, v.energy(), mc.player.tickCount + partial, new Quaternionf());
		poseStack.popPose();
	}
}
