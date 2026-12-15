package minepiece.noah.client.gomu.gear5;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.MinePiece;
import minepiece.noah.ability.gomu.gear5.Gear5;
import minepiece.noah.ability.gomu.gear5.Gear5State;
import minepiece.noah.ability.gomu.gear5.Gear5Timeline;
import minepiece.noah.client.gura.GuraMesh;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * Apparence du Gear 5, sur la vraie peau du joueur (jamais remplacée) : une fine couche d'énergie blanche (cheveux et
 * vêtements blanchis, reflets, veines lumineuses : textures/fx/gear5/energy.png, aux coordonnées d'une peau 64 x 64),
 * une lueur bleutée émise par la peau elle-même (ombres bleutées, légère luminescence) qui bat avec les tambours.
 * Visible par tous, et sur les bras à la 1re personne.
 */
public class Gear5Layer extends RenderLayer<AvatarRenderState, PlayerModel> {
	static final Identifier ENERGY = MinePiece.id("textures/fx/gear5/energy.png");

	public Gear5Layer(RenderLayerParent<AvatarRenderState, PlayerModel> renderer) {
		super(renderer);
	}

	/** Battement (0..1) : toutes les 2 s, comme les tambours de la libération. */
	static float beat(double time) {
		float t = (float) (time % 40.0);
		return (float) Math.exp(-t / 5.0F);
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
		Gear5Body.View v = state.getData(Gear5Body.KEY);
		if (v == null || v.energy() <= 0.01F || state.isInvisible) {
			return;
		}
		float e = v.energy();
		float b = beat(v.time());
		Identifier skin = state.skin.body().texturePath();
		// lueur de la peau : ombres bleutées, la peau reste lisible
		collector.order(2).submitModel(this.getParentModel(), state, poseStack, RenderTypes.entityTranslucentEmissive(skin), light,
				OverlayTexture.NO_OVERLAY, GuraMesh.argb(e * (0.16F + 0.1F * b), Gear5Stage.BLUE), null, state.outlineColor);
		// couche d'énergie blanche
		collector.order(3).submitModel(this.getParentModel(), state, poseStack, RenderTypes.entityTranslucentEmissive(ENERGY), light,
				OverlayTexture.NO_OVERLAY, GuraMesh.argb(Mth.clamp(e * (0.85F + 0.15F * b), 0.0F, 1.0F), 0xFFFFFF), null, state.outlineColor);
	}

	/** Bras vu à la 1re personne. */
	public static void submitFirstPerson(PoseStack poseStack, SubmitNodeCollector collector, ModelPart arm) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) {
			return;
		}
		Gear5State s = Gear5Stage.stateOf(mc.player);
		double now = mc.level.getGameTime() + mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		float e = Gear5Body.energy(s, now);
		if (e <= 0.01F || Gear5.state(mc.player) != s && !Gear5Timeline.transformed(s.phase())) {
			return;
		}
		float b = beat(now);
		int light = 0xF000F0;
		Identifier skin = mc.player.getSkin().body().texturePath();
		collector.order(2).submitModelPart(arm, poseStack, RenderTypes.entityTranslucentEmissive(skin), light, OverlayTexture.NO_OVERLAY, null,
				GuraMesh.argb(e * (0.14F + 0.1F * b), Gear5Stage.BLUE));
		collector.order(3).submitModelPart(arm, poseStack, RenderTypes.entityTranslucentEmissive(ENERGY), light, OverlayTexture.NO_OVERLAY, null,
				GuraMesh.argb(e * 0.8F, 0xFFFFFF));
	}
}
