package minepiece.noah.client.mink;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.MinePiece;
import minepiece.noah.client.render.GiraffeRenderData;
import net.fabricmc.fabric.api.client.rendering.v1.ArmorRenderer;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

/**
 * Rendu des Minks (3e personne, appelé par RaceLayer) : oreilles de lapin sur la tête du skin et queue en pompon.
 * Le skin du joueur n'est pas modifié. Rien à la 1re personne (ni la tête ni le dos ne sont visibles).
 */
public final class MinkRenderer {
	private static final Identifier TEXTURE = MinePiece.id("textures/entity/mink/rabbit.png");

	private final MinkModel model;

	public MinkRenderer(EntityRendererProvider.Context context) {
		this.model = new MinkModel(context.bakeLayer(MinkModels.RABBIT));
	}

	public static void register() {
		MinkModels.register();
	}

	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, PlayerModel parent) {
		if (state.isInvisible) {
			return;
		}
		// tête de girafe hybride (Ushi Ushi no Mi) : la tête du joueur est remplacée, pas d'oreilles flottantes
		GiraffeRenderData.View g = state.getData(GiraffeRenderData.VIEW);
		boolean giraffeHead = g != null && g.active() && !g.realInvisible() && g.wHybrid() > 0.4F;
		ArmorRenderer.submitTransformCopyingModel(parent, state, model,
				new MinkModel.State(state.ageInTicks, state.walkAnimationPos, state.walkAnimationSpeed, state.isCrouching, !giraffeHead),
				true, collector.order(1), poseStack, RenderTypes.entityCutout(TEXTURE), light,
				LivingEntityRenderer.getOverlayCoords(state, 0.0F), state.outlineColor);
	}
}
