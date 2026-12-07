package minepiece.noah.client.blackleg;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.MinePiece;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

/**
 * Couche de rendu de la Jambe Noire :
 * <ul>
 *   <li>corps du style (garde, déplacements, techniques) : le joueur déformé par le squelette fait dans Blender, avec son
 *       skin (le modèle vanilla est caché, BlackLegPlayerModelMixin) ;</li>
 *   <li>Diable Jambe : la jambe droite incandescente (texture-masque diable_leg_heat.png, pleinement lumineuse :
 *       rouge sombre à la cuisse, orange puis jaune et blanc chaud vers le pied), sur le corps du style ou sur la jambe
 *       vanilla si le joueur tient un objet.</li>
 * </ul>
 */
@SuppressWarnings({"rawtypes", "unchecked"})
public class BlackLegLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	public static final Identifier HEAT = MinePiece.id("textures/fx/blackleg/diable_leg_heat.png");
	private static final int FULL_BRIGHT = 0xF000F0;

	public BlackLegLayer(AvatarRenderer renderer) {
		super(renderer);
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
		BlackLegClient.View v = state.getData(BlackLegClient.KEY);
		if (v == null || state.isInvisible) {
			return;
		}
		// skin durci du Haki de l'Armement (sur les jambes quand le style est affiché), sinon le skin du joueur
		Identifier buso = state.getData(minepiece.noah.client.haki.HakiRenderData.BUSO_SKIN);
		Identifier skin = buso != null ? buso : state.skin.body().texturePath();
		int overlay = LivingEntityRenderer.getOverlayCoords(state, 0.0F);
		if (v.pose() != null) {
			int inner = BlackLegBody.ALL & ~BlackLegBody.OUTER;
			BlackLegBody.submit(poseStack, collector, RenderTypes.entityTranslucent(skin), v.pose(), v.slim(), inner, light, overlay, -1,
					v.lookYaw(), v.lookPitch());
			int outer = BlackLegBody.OUTER
					| (state.showHat ? BlackLegBody.HEAD : 0) | (state.showJacket ? BlackLegBody.TORSO : 0)
					| (state.showRightSleeve ? BlackLegBody.ARM_R : 0) | (state.showLeftSleeve ? BlackLegBody.ARM_L : 0)
					| (state.showRightPants ? BlackLegBody.LEG_R : 0) | (state.showLeftPants ? BlackLegBody.LEG_L : 0);
			BlackLegBody.submit(poseStack, collector, RenderTypes.entityTranslucent(skin), v.pose(), v.slim(), outer, light, overlay, -1,
					v.lookYaw(), v.lookPitch());
		}
		if (v.heat() > 0.01F) {
			// incandescence : l'intensité passe par l'alpha (le rendu « eyes » n'est pas additif en 26.3)
			float flicker = 0.92F + 0.08F * (float) Math.sin(state.ageInTicks * 0.9F) * (float) Math.sin(state.ageInTicks * 0.37F + 1.3F);
			int a = Math.min(255, (int) (v.heat() * flicker * 255.0F));
			int color = a << 24 | 0xFFFFFF;
			if (v.pose() != null) {
				BlackLegBody.submit(poseStack, collector.order(2), RenderTypes.eyes(HEAT), v.pose(), v.slim(),
						BlackLegBody.LEG_R | BlackLegBody.INNER | BlackLegBody.OUTER, FULL_BRIGHT, OverlayTexture.NO_OVERLAY, color, 0.0F, 0.0F);
			} else {
				collector.order(2).submitModelPart(this.getParentModel().rightLeg, poseStack, RenderTypes.eyes(HEAT), FULL_BRIGHT,
						OverlayTexture.NO_OVERLAY, null, color);
			}
		}
	}
}
