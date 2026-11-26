package minepiece.noah.client.render;

import minepiece.noah.MinePiece;
import minepiece.noah.entity.WhitebeardEntity;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * Rendu de Barbe Blanche : skin Minecraft 64 x 64 (géométrie WhitebeardModels / SkinMesh, texture générée par tools/MakeSkins.java) avec les pointes de sa moustache ; marche, respiration, tête qui suit, grand coup de bisento (BisentoLayer).
 */
public class WhitebeardRenderer extends MobRenderer<WhitebeardEntity, WhitebeardRenderer.State, WhitebeardRenderer.Model> {
	private static final Identifier TEXTURE = MinePiece.id("textures/entity/whitebeard.png");

	public WhitebeardRenderer(EntityRendererProvider.Context context) {
		super(context, new Model(context.bakeLayer(WhitebeardModels.WHITEBEARD)), 1.0F);
		this.addLayer(new BisentoLayer(this));
		this.addLayer(new SkinExtrasLayer<>(this, new Model(context.bakeLayer(WhitebeardModels.WHITEBEARD_EXTRAS)), MinePiece.id("textures/entity/whitebeard_extras.png")));
	}

	/** Géant : 1,75 x la taille d'un joueur (3,5 blocs), comme sa boîte de collision. */
	@Override
	protected void scale(State state, com.mojang.blaze3d.vertex.PoseStack poseStack) {
		poseStack.scale(1.75F, 1.75F, 1.75F);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(WhitebeardEntity entity, State state, float partialTick) {
		super.extractRenderState(entity, state, partialTick);
		state.attack = entity.getSwingAnimation(partialTick);
	}

	@Override
	public Identifier getTextureLocation(State state) {
		return TEXTURE;
	}

	public static class State extends LivingEntityRenderState {
		public float attack;
	}

	public static class Model extends SkinMesh.Model<State> {
		public Model(ModelPart root) {
			super(root);
		}

		@Override
		public void setupAnim(State s) {
			super.setupAnim(s); // remet la pose de repos
			this.lookAndWalk(s, 0.6F, 0.9F, 0.6F);

			// Respiration ; bras droit en avant (il tient son arme)
			float breath = Mth.sin(s.ageInTicks * 0.07F);
			this.rightArm.xRot = this.rightArm.xRot * 0.5F - 0.4F;
			this.rightArm.zRot = 0.25F + breath * 0.02F;
			this.leftArm.zRot = -0.08F - breath * 0.02F;
			float twist = Mth.sin(s.walkAnimationPos * 0.6F) * 0.05F * Math.min(1.0F, s.walkAnimationSpeed);
			float lean = 0.02F + breath * 0.01F;

			// Grand coup : bras levé derrière la tête puis abattu en diagonale, le buste accompagne
			if (s.attack > 0.0F) {
				float a = s.attack;
				float up = a < 0.35F ? a / 0.35F : 1.0F - (a - 0.35F) / 0.65F;
				float cut = Mth.sin(Mth.clamp((a - 0.3F) / 0.4F, 0.0F, 1.0F) * Mth.PI);
				this.rightArm.xRot = -2.6F * up - 0.6F * cut;
				this.rightArm.yRot = 0.5F * cut;
				this.rightArm.zRot = 0.2F * up;
				this.leftArm.xRot = -0.3F * up;
				twist += 0.35F * cut;
				lean += -0.1F * up + 0.2F * cut;
			}
			this.swingCape(s, 0.0F);
			this.twist(twist);
			this.lean(lean, 0.0F);
		}
	}
}
