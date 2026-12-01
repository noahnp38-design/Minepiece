package minepiece.noah.client.bomu;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.MinePiece;
import net.fabricmc.fabric.api.client.rendering.v1.ArmorRenderer;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.PlayerModelType;

/**
 * Bomu Bomu no Mi : fissures incandescentes sur la partie du corps qui va exploser (la main au nez, la jambe du coup de
 * pied, la bouche et le torse pendant le souffle, tout le corps pendant la charge du Kibaku). Orange vif ; rouge sang avec
 * le Haki de l'Armement. Pleine luminosité, intensité par l'opacité (BomuAnim.View.glow).
 */
@SuppressWarnings({"rawtypes", "unchecked"})
public class BomuLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	private static final int FULL_BRIGHT = 0xF000F0;
	private static final Identifier CRACKS = MinePiece.id("textures/entity/bomu/cracks.png");
	private static final Identifier CRACKS_HAKI = MinePiece.id("textures/entity/bomu/cracks_haki.png");

	private final BomuGlowModel wide;
	private final BomuGlowModel slim;

	public BomuLayer(AvatarRenderer renderer, EntityRendererProvider.Context context) {
		super(renderer);
		this.wide = new BomuGlowModel(context.bakeLayer(BomuGlowModel.WIDE));
		this.slim = new BomuGlowModel(context.bakeLayer(BomuGlowModel.SLIM));
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
		if (state.isInvisible) {
			return;
		}
		BomuAnim.View v = state.getData(BomuAnim.KEY);
		if (v == null) {
			return;
		}
		int mask = v.glowMask();
		float glow = v.glow();
		if (mask == 0 || glow <= 0.02F) {
			return;
		}
		boolean isSlim = state.skin != null && state.skin.model() == PlayerModelType.SLIM;
		int a = Mth.clamp((int) (glow * 255.0F), 0, 255);
		int tint = a << 24 | 0xFFFFFF;
		ArmorRenderer.submitTransformCopyingModel(this.getParentModel(), state, isSlim ? slim : wide, mask, true, collector.order(2),
				poseStack, RenderTypes.entityTranslucentEmissive(v.haki() > 0.5F ? CRACKS_HAKI : CRACKS), FULL_BRIGHT,
				OverlayTexture.NO_OVERLAY, tint, null, state.outlineColor);
	}
}
