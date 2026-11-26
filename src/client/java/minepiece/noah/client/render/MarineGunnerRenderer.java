package minepiece.noah.client.render;

import minepiece.noah.MinePiece;
import minepiece.noah.entity.MarineGunnerEntity;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * Rendu du Marine tireur : même peau que le Marine de base. Le bras droit se lève et se tend vers la cible quand il vise,
 * et donne un petit coup de recul vers le haut à chaque tir. Le pistolet est tenu dans l'axe du bras (canon vers le sol
 * bras baissé, vers la cible bras tendu) : voir le « display » de models/item/pistolet_silex_marine.json.
 */
public class MarineGunnerRenderer extends HumanoidMobRenderer<MarineGunnerEntity, MarineGunnerRenderer.State, MarineGunnerRenderer.Model> {
	private static final Identifier TEXTURE = MinePiece.id("textures/entity/marine.png");

	public MarineGunnerRenderer(EntityRendererProvider.Context context) {
		super(context, new Model(context.bakeLayer(ModelLayers.PLAYER)), 0.5F);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(MarineGunnerEntity entity, State state, float partialTick) {
		super.extractRenderState(entity, state, partialTick);
		state.aim = entity.aimProgress(partialTick);
		state.recoil = entity.recoil(partialTick);
	}

	@Override
	public Identifier getTextureLocation(State state) {
		return TEXTURE;
	}

	public static class State extends HumanoidRenderState {
		public float aim;
		public float recoil;
	}

	public static class Model extends HumanoidModel<State> {
		public Model(ModelPart root) {
			super(root);
		}

		@Override
		public void setupAnim(State state) {
			super.setupAnim(state);
			if (state.aim <= 0.0F) {
				return;
			}
			// Bras tendu à l'horizontale, dans la direction du regard (tête), légèrement rentré vers le centre.
			float pitch = state.xRot * Mth.DEG_TO_RAD;
			float yaw = state.yRot * Mth.DEG_TO_RAD;
			float targetX = -Mth.HALF_PI + pitch - state.recoil * 0.45F;
			float targetY = yaw - 0.08F;
			this.rightArm.xRot = Mth.lerp(state.aim, this.rightArm.xRot, targetX);
			this.rightArm.yRot = Mth.lerp(state.aim, this.rightArm.yRot, targetY);
			this.rightArm.zRot = Mth.lerp(state.aim, this.rightArm.zRot, 0.0F);
			// Le corps accompagne un peu le recul (épaule qui encaisse).
			this.body.yRot += state.recoil * 0.06F * state.aim;
		}
	}
}
