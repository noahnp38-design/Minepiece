package minepiece.noah.client.render;

import minepiece.noah.MinePiece;
import minepiece.noah.entity.MorganEntity;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * Rendu du boss Capitaine Morgan : skin Minecraft 64 x 64 (géométrie SkinMesh, texture générée par tools/MakeSkins.java) et animations :
 * marche lourde, respiration, tête qui suit la cible, main-hache portée sur l'épaule en marchant et au repos (bras levé
 * devant, coude plié, avant-bras posé sur l'épaule, lame vers le haut), coup de hache (bras levé depuis l'épaule puis
 * abattu, il revient la poser) et frappe sismique (hache levée très haut, buste cambré, puis abattue au sol en se
 * penchant).
 */
public class MorganRenderer extends MobRenderer<MorganEntity, MorganRenderer.State, MorganRenderer.Model> {
	private static final Identifier TEXTURE = MinePiece.id("textures/entity/morgan.png");

	public MorganRenderer(EntityRendererProvider.Context context) {
		super(context, new Model(context.bakeLayer(MorganModels.MORGAN)), 0.6F);
		this.addLayer(new SkinExtrasLayer<>(this, new Model(context.bakeLayer(MorganModels.MORGAN_EXTRAS)), MinePiece.id("textures/entity/morgan_extras.png")));
	}

	/** Un peu plus grand qu'un joueur, comme sa boîte de collision (2 blocs de haut). */
	@Override
	protected void scale(State state, com.mojang.blaze3d.vertex.PoseStack poseStack) {
		poseStack.scale(1.1F, 1.1F, 1.1F);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(MorganEntity entity, State state, float partialTick) {
		super.extractRenderState(entity, state, partialTick);
		state.action = entity.actionType(partialTick);
		state.actionTime = entity.actionTime(partialTick);
	}

	@Override
	public Identifier getTextureLocation(State state) {
		return TEXTURE;
	}

	public static class State extends LivingEntityRenderState {
		public int action;
		public float actionTime;
	}

	public static class Model extends SkinMesh.Model<State> {
		/**
		 * Hache portée sur l'épaule (comme dans l'anime) : bras levé devant et un peu écarté, coude plié à fond,
		 * l'avant-bras repose sur l'épaule et le manche dépasse derrière ; la lame se dresse à côté de la tête, à peine
		 * penchée vers l'extérieur.
		 */
		private static final float CARRY_X = -1.9F, CARRY_Z = -0.25F, CARRY_ELBOW = -2.6F, CARRY_TURN = -0.15F;
		/** Avant-bras droit (articulé au coude) et main-hache (modèle des accessoires seulement, tourne autour de l'avant-bras). */
		private final ModelPart forearm;
		private final ModelPart axe;

		public Model(ModelPart root) {
			super(root);
			this.forearm = this.rightArm.hasChild("forearm") ? this.rightArm.getChild("forearm") : null;
			this.axe = this.forearm != null && this.forearm.hasChild("axe") ? this.forearm.getChild("axe") : null;
		}

		/** Interpolation douce entre a et b selon t (0..1). */
		private static float ease(float a, float b, float t) {
			t = Mth.clamp(t, 0.0F, 1.0F);
			t = t * t * (3.0F - 2.0F * t);
			return a + (b - a) * t;
		}

		@Override
		public void setupAnim(State s) {
			super.setupAnim(s); // remet la pose de repos

			// Tête
			this.head.yRot = s.yRot * Mth.DEG_TO_RAD;
			this.head.xRot = s.xRot * Mth.DEG_TO_RAD;

			// Marche lourde (grands pas lents) et balancement des bras
			float pos = s.walkAnimationPos * 0.55F;
			float amp = Math.min(1.0F, s.walkAnimationSpeed);
			this.rightLeg.xRot = Mth.cos(pos) * 1.0F * amp;
			this.leftLeg.xRot = Mth.cos(pos + Mth.PI) * 1.0F * amp;
			// la hache reste sur l'épaule : elle tressaute juste à chaque pas
			float step = Mth.sin(pos * 2.0F) * amp;
			this.rightArm.xRot = CARRY_X + step * 0.05F;
			this.leftArm.xRot = Mth.cos(pos) * 0.65F * amp;
			this.body.yRot = Mth.sin(pos) * 0.06F * amp;

			// Respiration et posture menaçante (bras écartés)
			float breath = Mth.sin(s.ageInTicks * 0.08F);
			float lean = 0.04F + breath * 0.015F;
			this.rightArm.zRot = CARRY_Z - breath * 0.02F;
			this.leftArm.zRot = -0.12F - breath * 0.03F;
			float elbow = CARRY_ELBOW + step * 0.04F;

			float t = s.actionTime;
			float axeTurn = CARRY_TURN;
			if (s.action == MorganEntity.ACTION_SWING) {
				// 0 -> 8 : hache levée de l'épaule au-dessus de la tête (le coude se déplie) ; 8 -> 11 : abattue devant ;
				// 11 -> 18 : il la repose sur l'épaule
				float hit = MorganEntity.SWING_HIT;
				float x, z, e, k;
				if (t < hit - 2) {
					k = t / (hit - 2);
					x = ease(this.rightArm.xRot, -2.7F, k);
					z = ease(this.rightArm.zRot, 0.05F, k);
					e = ease(elbow, 0.0F, k);
				} else if (t < hit + 1) {
					x = ease(-2.7F, -0.7F, (t - (hit - 2)) / 3.0F);
					z = 0.05F;
					e = 0.0F;
				} else {
					k = (t - hit - 1) / (MorganEntity.SWING_LENGTH - hit - 1);
					x = ease(-0.7F, CARRY_X, k);
					z = ease(0.05F, CARRY_Z, k);
					e = ease(0.0F, CARRY_ELBOW, k);
				}
				axeTurn = t < hit ? ease(CARRY_TURN, 0.0F, t / (hit - 3))
						: ease(0.0F, CARRY_TURN, (t - hit - 2) / (MorganEntity.SWING_LENGTH - hit - 2));
				this.rightArm.xRot = x;
				this.rightArm.zRot = z;
				elbow = e;
				float l = t < hit ? -0.12F * t / hit : ease(0.22F, 0.0F, (t - hit) / 8.0F);
				lean += l;
				this.head.xRot -= l * 0.5F;
				this.leftArm.xRot = -0.4F;
			} else if (s.action == MorganEntity.ACTION_SLAM) {
				// 0 -> 16 : hache levée très haut, buste cambré ; 16 -> 20 : abattue au sol ; 20 -> 34 : reste baissé puis se relève
				float hit = MorganEntity.SLAM_HIT;
				axeTurn = t < hit ? ease(CARRY_TURN, 0.0F, t / (hit - 6))
						: ease(0.0F, CARRY_TURN, (t - hit - 6) / (MorganEntity.SLAM_LENGTH - hit - 6));
				float x, z, e, l, left;
				if (t < hit - 4) {
					float k = t / (hit - 4);
					x = ease(CARRY_X, -3.1F, k);
					z = ease(CARRY_Z, 0.0F, k);
					e = ease(CARRY_ELBOW, 0.0F, Math.min(1.0F, k * 1.5F));
					l = ease(0.0F, -0.25F, k);
					left = ease(0.0F, -3.1F, k);
				} else if (t < hit) {
					float k = (t - (hit - 4)) / 4.0F;
					x = ease(-3.1F, -1.0F, k);
					z = 0.0F;
					e = 0.0F;
					l = ease(-0.25F, 0.4F, k);
					left = x;
				} else {
					float k = (t - hit - 4) / (MorganEntity.SLAM_LENGTH - hit - 4);
					x = ease(-1.0F, CARRY_X, k);
					z = ease(0.0F, CARRY_Z, k);
					e = ease(0.0F, CARRY_ELBOW, k);
					l = ease(0.4F, 0.0F, k);
					left = ease(-1.0F, 0.0F, k);
				}
				lean += l;
				this.rightArm.xRot = x;
				this.rightArm.zRot = z;
				elbow = e;
				this.leftArm.xRot = left * 0.7F;
				this.leftArm.zRot = -0.25F;
				this.head.xRot -= l * 0.4F;
				// Les jambes se fléchissent un peu à l'impact
				float bend = Math.max(0.0F, l) * 0.6F;
				this.rightLeg.xRot -= bend;
				this.leftLeg.xRot -= bend;
			}

			if (this.forearm != null) this.forearm.xRot = elbow;
			if (this.axe != null) this.axe.yRot = axeTurn;
			// Le buste pivote aux hanches : la tête et les épaules suivent son inclinaison.
			this.lean(lean, 0.0F);
		}
	}
}
