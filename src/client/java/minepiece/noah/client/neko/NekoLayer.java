package minepiece.noah.client.neko;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import org.joml.Matrix4f;

/**
 * Neko Neko no Mi : la forme hybride ou léopard (modèle Blockbench, animé par NekoView) remplace le corps du joueur, marqué
 * invisible pour le rendu de base (corps, armure, objets en main, cape). Le modèle garde sa taille (hybride 3 blocs,
 * léopard 2 blocs de haut) quelle que soit l'échelle du joueur (l'attribut SCALE change la hitbox, pas le dessin) :
 * 1 pixel Blockbench = 1/16 de bloc.
 */
@SuppressWarnings({"rawtypes", "unchecked"})
public class NekoLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	public NekoLayer(AvatarRenderer renderer) {
		super(renderer);
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
		NekoView v = state.getData(NekoView.KEY);
		if (v == null || v.realInvisible || v.pose == null) {
			return;
		}
		NekoModel model = v.model;
		if (model == null || model.isEmpty()) {
			return;
		}
		// repère de la couche : déjà mis à l'échelle (attribut SCALE) et réduit de 0,9375 par le rendu du joueur ; on annule
		// les deux. Blockbench (pixels, Y vers le haut, pieds en 0) -> modèle du joueur (Y vers le bas, sol en 1,501).
		float k = 1.0F / (0.9375F * Math.max(0.05F, state.scale)) / 16.0F;
		Matrix4f root = new Matrix4f().translate(0.0F, 1.501F, 0.0F).scale(-k, -k, k);
		if (v.yawFix != 0.0F) {
			root.rotateY(v.yawFix * net.minecraft.util.Mth.DEG_TO_RAD);   // technique : le modèle fait face à la direction visée
		}
		Matrix4f[] mats = model.matrices(v.pose, root);
		int overlay = LivingEntityRenderer.getOverlayCoords(state, 0.0F);
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(v.texture),
				(pose, vc) -> model.emit(vc, pose, mats, 0xFFFFFFFF, light, overlay));
	}
}
