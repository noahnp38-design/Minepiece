package minepiece.noah.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.MinePiece;
import minepiece.noah.entity.NpcEntity;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * Rendu commun des PNJ d'East Blue (Alvida, Arlong, Don Krieg, Smoker, Tashigi, Makino, Baggy) : skin Minecraft 64 x 64,
 * accessoires 3D (SkinExtrasLayer, géométrie NpcModels), échelle propre à chaque personnage.
 * Animations : marche, respiration, regard, cape qui flotte, arme portée devant et attaque selon le style
 * (CHOP : arme levée derrière la tête puis abattue ; THRUST : bras tiré en arrière puis coup d'estoc ;
 * SLASH : grand revers horizontal ; PUNCH : bras armé puis coup de poing ; NONE : mains calmes, pas d'attaque).
 * Baggy (Bara Bara no Mi) : ses membres se détachent comme ceux du joueur (BaraAnim, à l'échelle du PNJ) ; les
 * accessoires sont accrochés aux membres et les suivent.
 */
public class NpcRenderer extends MobRenderer<NpcEntity, NpcRenderer.State, NpcRenderer.Model> {
	private final NpcModels.Look look;
	private final Identifier texture;

	public NpcRenderer(EntityRendererProvider.Context context, NpcModels.Look look) {
		super(context, new Model(context.bakeLayer(look.main()), look), look.shadow());
		this.look = look;
		this.texture = MinePiece.id("textures/entity/" + look.name() + ".png");
		this.addLayer(new SkinExtrasLayer<>(this, new Model(context.bakeLayer(look.extrasLayer()), look),
				MinePiece.id("textures/entity/" + look.name() + "_extras.png")));
	}

	@Override
	protected void scale(State state, PoseStack poseStack) {
		float s = this.look.scale();
		poseStack.scale(s, s, s);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(NpcEntity entity, State state, float partialTick) {
		super.extractRenderState(entity, state, partialTick);
		state.attack = entity.getSwingAnimation(partialTick);
		// Bara Bara no Mi (Baggy) : technique en cours, mêmes animations que pour le joueur, à l'échelle du PNJ
		minepiece.noah.ability.bara.BaraState bara = entity.getAttached(minepiece.noah.data.ModAttachments.BARA);
		state.bara = bara == null ? null
				: minepiece.noah.client.bara.BaraAnim.view(entity, bara, partialTick, state.bodyRot, 16.0F / this.look.scale());
	}

	@Override
	public Identifier getTextureLocation(State state) {
		return this.texture;
	}

	public static class State extends LivingEntityRenderState {
		public float attack;
		/** Corps morcelé (Bara Bara no Mi), ou null. */
		public minepiece.noah.client.bara.BaraAnim.View bara;
	}

	public static class Model extends SkinMesh.Model<State> {
		private final NpcModels.Look look;

		public Model(ModelPart root, NpcModels.Look look) {
			super(root);
			this.look = look;
		}

		@Override
		public void setupAnim(State s) {
			super.setupAnim(s); // remet la pose de repos
			// corpulence : épaules plus écartées (le buste élargi en 3D ne mange pas les bras)
			this.rightArm.x -= this.look.spread();
			this.leftArm.x += this.look.spread();
			NpcModels.Style style = this.look.style();
			this.lookAndWalk(s, 0.6F, this.look.legAmp(), style == NpcModels.Style.NONE ? 0.35F : 0.5F);
			float breath = Mth.sin(s.ageInTicks * 0.07F);
			float amp = Math.min(1.0F, s.walkAnimationSpeed);
			float twist = Mth.sin(s.walkAnimationPos * 0.6F) * 0.05F * amp;
			float lean = 0.02F + breath * 0.01F;

			// bras droit porté en avant : l'arme pointe devant lui
			if (this.look.hold() > 0.0F) {
				this.rightArm.xRot = this.rightArm.xRot * 0.4F - this.look.hold();
				this.rightArm.zRot = 0.08F + breath * 0.02F;
			} else {
				this.rightArm.zRot = 0.05F + breath * 0.015F;
			}
			this.leftArm.zRot = -0.06F - breath * 0.02F;
			// bouclier : avant-bras gauche levé devant le corps
			if (this.look.shield()) {
				this.leftArm.xRot = this.leftArm.xRot * 0.3F - 0.55F;
				this.leftArm.yRot = 0.35F;
			}

			if (s.attack > 0.0F) {
				float a = s.attack;
				switch (style) {
					case CHOP -> {
						float up = a < 0.35F ? a / 0.35F : 1.0F - (a - 0.35F) / 0.65F;
						float cut = Mth.sin(Mth.clamp((a - 0.3F) / 0.4F, 0.0F, 1.0F) * Mth.PI);
						this.rightArm.xRot = -2.6F * up - 0.6F * cut;
						this.rightArm.yRot = 0.4F * cut;
						this.rightArm.zRot = 0.2F * up;
						if (!this.look.shield()) this.leftArm.xRot = -0.3F * up;
						twist += 0.35F * cut;
						lean += -0.1F * up + 0.2F * cut;
					}
					case THRUST -> {
						float back = a < 0.4F ? a / 0.4F : Math.max(0.0F, 1.0F - (a - 0.4F) / 0.15F);
						float thrust = a < 0.4F ? 0.0F : Mth.sin(Mth.clamp((a - 0.4F) / 0.6F, 0.0F, 1.0F) * Mth.PI);
						this.rightArm.xRot = -0.3F + 0.5F * back - 1.3F * thrust;
						this.rightArm.yRot = 0.15F * thrust;
						twist += -0.4F * back + 0.45F * thrust;
						lean += -0.08F * back + 0.25F * thrust;
					}
					case SLASH -> {
						float wind = a < 0.3F ? a / 0.3F : 1.0F;
						float sweep = Mth.clamp((a - 0.3F) / 0.35F, 0.0F, 1.0F);
						float rest = Mth.clamp((a - 0.65F) / 0.35F, 0.0F, 1.0F);
						float yaw = Mth.lerp(sweep, 1.1F * wind, -1.1F);
						this.rightArm.xRot = Mth.lerp(rest, -1.45F, -this.look.hold());
						this.rightArm.yRot = yaw * (1.0F - rest);
						twist += yaw * 0.4F * (1.0F - rest);
						lean += 0.12F * sweep * (1.0F - rest);
					}
					case PUNCH -> {
						// bras armé en arrière, coup de poing droit, l'autre poing en garde
						float back = a < 0.3F ? a / 0.3F : Math.max(0.0F, 1.0F - (a - 0.3F) / 0.12F);
						float hit = a < 0.3F ? 0.0F : Mth.sin(Mth.clamp((a - 0.3F) / 0.7F, 0.0F, 1.0F) * Mth.PI);
						this.rightArm.xRot = 0.6F * back - 1.55F * hit;
						this.rightArm.yRot = -0.25F * back + 0.1F * hit;
						this.rightArm.zRot = 0.05F;
						this.leftArm.xRot = -0.9F * Math.max(back, hit);
						this.leftArm.yRot = -0.3F * Math.max(back, hit);
						twist += -0.45F * back + 0.5F * hit;
						lean += 0.06F * back + 0.18F * hit;
					}
					case NONE -> {}
				}
			}
			this.swingCape(s, 0.0F);
			this.twist(twist);
			this.lean(lean, 0.0F);
			// membres détachés (Bara Bara no Mi) : en dernier, c'est cette pose qui décide
			if (s.bara != null) {
				minepiece.noah.client.bara.BaraPose.apply(new ModelPart[] {this.head, this.body, this.rightArm, this.leftArm, this.rightLeg,
						this.leftLeg}, minepiece.noah.client.bara.BaraAnim.compute(s.bara));
			}
		}
	}
}
