package minepiece.noah.client.buki;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.ability.buki.BukiAbilities;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.world.entity.player.PlayerModelType;
import org.joml.Matrix4f;

/**
 * Buki Buki no Mi : armes accrochées au vrai membre animé (3e personne et autres joueurs) : l'avant-bras droit devient le
 * revolver (W), le bas de la jambe droite la Gatling (X). L'arme sort du coude / du genou en grandissant, d'abord masse
 * blanche enroulée de rubans (Buki-morphose, BukiMorph), puis elle se solidifie. À la 1re personne, BukiFx dessine l'arme
 * à l'écran.
 */
@SuppressWarnings({"rawtypes", "unchecked"})
public class BukiLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	public BukiLayer(AvatarRenderer renderer) {
		super(renderer);
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
		BukiFx.View v = state.getData(BukiFx.KEY);
		if (v == null || state.isInvisible || (v.form() <= 0.01F && v.ribbon() <= 0.01F)) {
			return;
		}
		int act = v.action();
		if (act != BukiAbilities.ACT_REVOLVER && act != BukiAbilities.ACT_GATLING && act != BukiAbilities.ACT_GATLING_STOP) {
			return;
		}
		boolean arm = act == BukiAbilities.ACT_REVOLVER;
		ModelPart part = arm ? this.getParentModel().rightArm : this.getParentModel().rightLeg;
		poseStack.pushPose();
		part.translateAndRotate(poseStack);
		if (part.yScale > 0.01F) {
			poseStack.scale(1.0F, 1.0F / part.yScale, 1.0F);   // l'arme n'est pas écrasée avec le membre raccourci
		}
		if (arm) {
			boolean slim = state.skin != null && state.skin.model() == PlayerModelType.SLIM;
			poseStack.translate((slim ? -0.5F : -1.0F) / 16.0F, 0.0F, 0.0F);   // axe du bras droit
		}
		Matrix4f mr = new Matrix4f(poseStack.last().pose());   // rubans : sur toute la longueur, même quand l'arme est petite
		// l'arme sort du coude / du genou en grandissant
		float f = v.form();
		float pivot = arm ? 0.27F : 0.3F;
		poseStack.translate(0.0F, pivot, 0.0F);
		poseStack.scale(0.3F + 0.7F * f, f, 0.3F + 0.7F * f);
		poseStack.translate(0.0F, -pivot, 0.0F);
		Matrix4f m = new Matrix4f(poseStack.last().pose());
		float spin = v.spin(), white = v.white(), haki = v.haki();
		boolean king = v.king();
		if (f > 0.01F) collector.submitCustomGeometry(poseStack, RenderTypes.entityCutoutCull(BukiMesh.WHITE), (pose, vc) -> {
			if (arm) {
				BukiModels.REVOLVER.emit(vc, m, 0.012F, 0xFFFFFF, light, null, white, haki, king);
			} else {
				BukiModels.GATLING_BODY.emit(vc, m, 0.012F, 0xFFFFFF, light, null, white, haki, king);
				BukiModels.GATLING_BARRELS.emit(vc, new Matrix4f(m).rotateY(spin), 0.012F, 0xFFFFFF, light, null, white, haki, king);
			}
		});
		if (v.ribbon() > 0.01F) {
			// Buki-morphose : rubans blancs en spirale autour du membre qui se transforme, et lueur douce
			float time = v.t() + (arm ? 0.0F : 3.0F);
			float y1 = arm ? 1.25F : 1.45F;
			float k = v.ribbon();
			collector.submitCustomGeometry(poseStack, RenderTypes.eyes(BukiMesh.WHITE), (pose, vc) ->
					BukiMorph.ribbons(vc, mr, pivot - 0.05F, y1, 0.27F, 0.1F, k, time, 3));
			collector.submitCustomGeometry(poseStack, RenderTypes.eyes(BukiFx.GLOW), (pose, vc) ->
					BukiMorph.glow(vc, mr, (pivot + y1) * 0.5F, 0.9F, k));
		}
		poseStack.popPose();
	}
}
