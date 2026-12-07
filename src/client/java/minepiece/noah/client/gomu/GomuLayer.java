package minepiece.noah.client.gomu;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.MinePiece;
import minepiece.noah.ability.gomu.GomuAbilities;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.client.renderer.rendertype.RenderType;
import minepiece.noah.client.gomu.gear2.Gear2LimbsModel;
import minepiece.noah.client.gomu.gear2.Gear2Flush;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

/**
 * Peau du joueur au Gomu Gomu no Mi, redessinée par-dessus selon le Gear :
 *  - Gear Second : pendant le passage, bras et jambes ARTICULÉS (gear2/Gear2LimbsModel, vraie peau du joueur, manches et
 *    pantalon) à la place des membres vanilla ; peau échauffée (gear2/Gear2Flush : seules les zones de peau rosies, les
 *    vêtements et les détails restent) dont l'opacité suit la chaleur (montée pendant le passage, léger battement, baisse
 *    progressive à la désactivation) — jamais tout rouge ;
 *  - Gear Fourth (Boundman) : bras et jambes rouge sombre presque noirs aux reflets rouges (Haki de l'Armement), motifs
 *    de flammes sur le torse (texture-masque textures/fx/gomu/boundman.png, transparente ailleurs : la peau reste visible).
 * Visible par tous, et sur les bras vus à la 1re personne (submitFirstPerson).
 */
@SuppressWarnings({"rawtypes", "unchecked"})
public class GomuLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	static final Identifier BOUNDMAN = MinePiece.id("textures/fx/gomu/boundman.png");

	public GomuLayer(AvatarRenderer renderer) {
		super(renderer);
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
		GomuFx.View v = state.getData(GomuFx.KEY);
		if (v == null || state.isInvisible) {
			return;
		}
		Identifier skin = state.skin.body().texturePath();
		boolean slim = state.skin.model() == PlayerModelType.SLIM;
		// corps animé (technique, passage en Gear Second) : membres articulés à la place des membres du modèle
		boolean passing = v.skel() != null;
		if (passing) {
			collector.submitModel(Gear2LimbsModel.get(slim), state, poseStack, RenderTypes.entityTranslucent(skin), light, OverlayTexture.NO_OVERLAY, -1, null,
					state.outlineColor);
		}
		if (v.heat() > 0.004F) {
			Gear2Flush.Entry f = Gear2Flush.get(skin);
			int color = Math.min(255, (int) (v.heat() * f.maxAlpha() * 255.0F)) << 24 | f.color();
			RenderType rt = RenderTypes.entityTranslucent(f.id());
			collector.order(2).submitModel(this.getParentModel(), state, poseStack, rt, light, OverlayTexture.NO_OVERLAY, color, null, state.outlineColor);
			if (passing) {
				collector.order(2).submitModel(Gear2LimbsModel.get(slim), state, poseStack, rt, light, OverlayTexture.NO_OVERLAY, color, null, state.outlineColor);
			}
		} else if (v.gear() == GomuAbilities.FOURTH) {
			float k = GomuFx.sm(v.gearT() / 8.0F);
			int a = Math.min(255, (int) (k * 255.0F));
			collector.order(2).submitModel(this.getParentModel(), state, poseStack, RenderTypes.entityTranslucent(BOUNDMAN), light,
					OverlayTexture.NO_OVERLAY, a << 24 | 0xFFFFFF, null, state.outlineColor);
		}
	}

	/** 1re personne : le bras affiché prend la peau du Gear (appelé à la fin du rendu d'une main). */
	public static void submitFirstPerson(PoseStack poseStack, SubmitNodeCollector collector, ModelPart arm) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return;
		}
		float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		int light = mc.getEntityRenderDispatcher().getPackedLightCoords(mc.player, partial);
		float heat = GomuFx.secondHeat(mc.player, partial);
		if (heat > 0.004F) {
			Gear2Flush.Entry f = Gear2Flush.get(mc.player.getSkin().body().texturePath());
			int color = Math.min(255, (int) (heat * f.maxAlpha() * 255.0F)) << 24 | f.color();
			collector.order(2).submitModelPart(arm, poseStack, RenderTypes.entityTranslucent(f.id()), light, OverlayTexture.NO_OVERLAY, null, color);
		} else if (GomuFx.gear(mc.player) == GomuAbilities.FOURTH) {
			float k = GomuFx.sm(GomuFx.gearTime(mc.player, partial) / 8.0F);
			int a = Math.min(255, (int) (k * 255.0F));
			collector.order(2).submitModelPart(arm, poseStack, RenderTypes.entityTranslucent(BOUNDMAN), light, OverlayTexture.NO_OVERLAY, null,
					a << 24 | 0xFFFFFF);
		}
	}
}
