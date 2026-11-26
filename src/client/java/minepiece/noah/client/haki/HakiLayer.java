package minepiece.noah.client.haki;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.MinePiece;
import net.fabricmc.fabric.api.client.rendering.v1.ArmorRenderer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.PlayerModelType;

/**
 * Rendu du Haki sur le joueur (visible par tous, en 3e personne ; la 1re personne passe par submitFirstPerson) :
 * - imprégnation des Rois : coque d'arcs noirs et rouges animée (6 images, pleine luminosité) autour des membres ;
 * - Observation : yeux rouges brièvement à l'activation, en continu pendant la Vision du futur.
 * Le Haki de l'Armement n'a PAS de couche : il est dessiné directement dans le skin du joueur (voir buso/BusoSkin et
 * AvatarRendererMixin.getTextureLocation).
 */
@SuppressWarnings({"rawtypes", "unchecked"})
public class HakiLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	private static final int FULL_BRIGHT = 0xF000F0;
	private static final Identifier[] ARCS = new Identifier[6];
	private static final Identifier EYES_TEX = MinePiece.id("textures/entity/haki/eyes.png");

	static {
		for (int i = 0; i < ARCS.length; i++) {
			ARCS[i] = MinePiece.id("textures/entity/haki/king_arcs_" + i + ".png");
		}
	}

	private static HakiArmModel firstArcs;

	private final HakiArmModel arcsWide;
	private final HakiArmModel arcsSlim;
	private final HakiArmModel eyes;

	public HakiLayer(AvatarRenderer renderer, EntityRendererProvider.Context context) {
		super(renderer);
		this.arcsWide = new HakiArmModel(context.bakeLayer(HakiArmModel.ARCS_WIDE));
		this.arcsSlim = new HakiArmModel(context.bakeLayer(HakiArmModel.ARCS_SLIM));
		this.eyes = new HakiArmModel(context.bakeLayer(HakiArmModel.EYES));
		if (firstArcs == null) {
			firstArcs = new HakiArmModel(context.bakeLayer(HakiArmModel.ARCS_WIDE));
		}
	}

	/** Image des arcs noirs et rouges (-1 si l'imprégnation n'est pas active). */
	public static int kingFrame(Entity e) {
		Integer f = e.getAttached(minepiece.noah.data.ModAttachments.HAKI_FLAGS);
		return f != null && (f & (8 | 16)) != 0 ? (int) ((e.level().getGameTime() / 2 + e.getId()) % ARCS.length) : -1;
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
		if (state.isInvisible) {
			return;
		}
		boolean slim = state.skin != null && state.skin.model() == PlayerModelType.SLIM;
		Integer frame = state.getData(HakiRenderData.KING_FRAME);
		if (frame != null && frame >= 0) {
			ArmorRenderer.submitTransformCopyingModel(this.getParentModel(), state, slim ? arcsSlim : arcsWide, 3, true,
					collector.order(3), poseStack, RenderTypes.entityTranslucent(ARCS[frame]), FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
					state.outlineColor);
		}
		if (Boolean.TRUE.equals(state.getData(HakiRenderData.EYES))) {
			ArmorRenderer.submitTransformCopyingModel(this.getParentModel(), state, eyes, 4, true,
					collector.order(3), poseStack, RenderTypes.entityTranslucent(EYES_TEX), FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
					state.outlineColor);
		}
	}

	/** Vue à la 1re personne : les arcs des Rois sont dessinés sur le bras affiché à l'écran (même pose). */
	public static void submitFirstPerson(PoseStack poseStack, SubmitNodeCollector collector, int light, ModelPart arm, boolean right,
			Entity player, boolean slim, float partial) {
		if (firstArcs == null) {
			return;
		}
		int frame = kingFrame(player);
		if (frame >= 0) {
			firstArcs.setupAnim(1);
			ModelPart part = right ? firstArcs.rightArm() : firstArcs.leftArm();
			part.loadPose(arm.storePose());
			collector.order(2).submitModelPart(part, poseStack, RenderTypes.entityTranslucent(ARCS[frame]), FULL_BRIGHT, OverlayTexture.NO_OVERLAY, null);
		}
	}
}
