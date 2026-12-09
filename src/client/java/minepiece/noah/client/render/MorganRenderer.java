package minepiece.noah.client.render;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import minepiece.noah.MinePiece;
import minepiece.noah.entity.MorganEntity;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * Rendu du boss Capitaine Morgan : skin Minecraft 64 x 64 (géométrie SkinMesh, texture générée par tools/MakeSkins.java) et animations :
 * marche lourde, respiration, tête qui suit la cible, main-hache portée sur l'épaule en marchant et au repos (coude
 * levé devant, avant-bras posé en travers de l'épaule, lame couchée en arrière), coup de hache (levée depuis l'épaule
 * puis abattue, il revient la poser), frappe sismique (hache levée très haut, buste cambré, puis abattue au sol en se
 * penchant), ruée (ramassé, bras-hache tendu sur le côté, lame vers l'avant, puis dérapage) et sonné (bras ballant,
 * tête qui dodeline). Pendant la ruée, images rémanentes translucides laissées derrière lui (voir {@link MorganFx}).
 */
public class MorganRenderer extends MobRenderer<MorganEntity, MorganRenderer.State, MorganRenderer.Model> {
	private static final Identifier TEXTURE = MinePiece.id("textures/entity/morgan.png");
	private static final Identifier EXTRAS = MinePiece.id("textures/entity/morgan_extras.png");
	private static final float SCALE = 1.1F;
	private final Model extrasModel;

	public MorganRenderer(EntityRendererProvider.Context context) {
		super(context, new Model(context.bakeLayer(MorganModels.MORGAN)), 0.6F);
		this.extrasModel = new Model(context.bakeLayer(MorganModels.MORGAN_EXTRAS));
		this.addLayer(new SkinExtrasLayer<>(this, this.extrasModel, EXTRAS));
	}

	/** Un peu plus grand qu'un joueur, comme sa boîte de collision (2 blocs de haut). */
	@Override
	protected void scale(State state, PoseStack poseStack) {
		poseStack.scale(SCALE, SCALE, SCALE);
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
		state.ghosts.clear();
		float now = entity.tickCount + partialTick;
		for (MorganEntity.Ghost g : entity.ghosts) {
			float age = now - g.born();
			if (age < 0 || age > MorganFx.GHOST_LIFE) continue;
			State p = new State();
			p.action = MorganEntity.ACTION_CHARGE;
			p.actionTime = g.actionTime();
			p.walkAnimationPos = g.walkPos();
			p.walkAnimationSpeed = g.walkSpeed();
			p.yRot = g.headYaw();
			p.xRot = g.headPitch();
			p.ageInTicks = g.born();
			float k = age / MorganFx.GHOST_LIFE;
			state.ghosts.add(new GhostDraw(g.x() - state.x, g.y() - state.y, g.z() - state.z, g.bodyRot(), 0.42F * (1.0F - k) * (1.0F - k), p));
		}
	}

	/** Images rémanentes : même modèle, translucides et bleutées, aux positions laissées derrière lui. */
	@Override
	public void submit(State s, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		super.submit(s, poseStack, collector, camera);
		for (GhostDraw g : s.ghosts) {
			poseStack.pushPose();
			poseStack.translate(g.dx(), g.dy(), g.dz());
			poseStack.rotateDegrees(Axis.YP, 180.0F - g.bodyRot());
			poseStack.scale(-1.0F, -1.0F, 1.0F);
			poseStack.scale(SCALE, SCALE, SCALE);
			poseStack.translate(0.0F, -1.501F, 0.0F);
			int a = Math.max(0, Math.min(255, (int) (g.alpha() * 255)));
			int color = (a << 24) | 0xB4C6E6;
			collector.submitModel(this.model, g.pose(), poseStack, RenderTypes.entityTranslucent(TEXTURE), s.lightCoords, OverlayTexture.NO_OVERLAY, color);
			collector.submitModel(this.extrasModel, g.pose(), poseStack, RenderTypes.entityTranslucent(EXTRAS), s.lightCoords, OverlayTexture.NO_OVERLAY, color);
			poseStack.popPose();
		}
	}

	@Override
	public Identifier getTextureLocation(State state) {
		return TEXTURE;
	}

	public static class State extends LivingEntityRenderState {
		public int action;
		public float actionTime;
		public final List<GhostDraw> ghosts = new ArrayList<>();
	}

	/** Une image rémanente à dessiner : décalage depuis Morgan, orientation, transparence et pose figée. */
	public record GhostDraw(double dx, double dy, double dz, float bodyRot, float alpha, State pose) {}

	public static class Model extends SkinMesh.Model<State> {
		/**
		 * Hache portée sur l'épaule (comme dans l'anime) : coude levé devant, à hauteur du menton, avant-bras posé en
		 * travers de l'épaule et qui redescend derrière (le manche dépasse dans le dos) ; la lame se couche en arrière,
		 * un peu écartée de la tête.
		 */
		private static final float CARRY_X = -2.75F, CARRY_Z = -0.3F, CARRY_ELBOW = -2.6F, CARRY_TURN = -0.5F;
		/** Ruée : bras-hache tendu sur le côté, à l'horizontale, lame tournée vers l'avant. */
		private static final float LARIAT_X = -0.3F, LARIAT_Z = 1.35F, LARIAT_ELBOW = -0.15F, LARIAT_TURN = -Mth.PI;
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
			float drop = 0.0F;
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
			} else if (s.action == MorganEntity.ACTION_CHARGE) {
				// 0 -> 14 : il se ramasse, bras-hache tendu sur le côté ; puis il fonce, penché en avant
				float k = t / (MorganEntity.CHARGE_RUN - 2);
				this.rightArm.xRot = ease(this.rightArm.xRot, LARIAT_X, k);
				this.rightArm.zRot = ease(this.rightArm.zRot, LARIAT_Z, k);
				elbow = ease(elbow, LARIAT_ELBOW, k);
				axeTurn = ease(CARRY_TURN, LARIAT_TURN, k);
				float l = ease(0.0F, 0.38F, k);
				lean += l;
				drop = ease(0.0F, 1.2F, k);
				this.head.xRot -= l * 0.8F;
				if (t < MorganEntity.CHARGE_RUN) {
					this.leftArm.xRot = ease(this.leftArm.xRot, 0.6F, k);
				} else {
					// course : le bras gauche pompe, les jambes suivent la vitesse réelle
					this.leftArm.xRot = Mth.cos(s.ageInTicks * 0.9F) * 1.1F;
				}
			} else if (s.action == MorganEntity.ACTION_CHARGE_END) {
				// il dérape (pose tenue), puis repose la hache sur l'épaule
				float k = (t - 4.0F) / (MorganEntity.CHARGE_END_LENGTH - 4.0F);
				this.rightArm.xRot = ease(LARIAT_X, this.rightArm.xRot, k);
				this.rightArm.zRot = ease(LARIAT_Z, this.rightArm.zRot, k);
				elbow = ease(LARIAT_ELBOW, elbow, k);
				axeTurn = ease(LARIAT_TURN, CARRY_TURN, k);
				float l = ease(0.38F, 0.0F, k);
				lean += l;
				drop = ease(1.2F, 0.0F, k);
				this.head.xRot -= l * 0.8F;
			} else if (s.action == MorganEntity.ACTION_DAZED) {
				// sonné : le bras-hache retombe, la tête dodeline ; il se reprend à la fin
				float in = t / 6.0F;
				float out = (t - (MorganEntity.DAZED_LENGTH - 12)) / 12.0F;
				float wob = 1.0F - Mth.clamp(out, 0.0F, 1.0F);
				this.rightArm.xRot = ease(ease(LARIAT_X, 0.15F, in), this.rightArm.xRot, out);
				this.rightArm.zRot = ease(ease(LARIAT_Z, 0.25F, in), this.rightArm.zRot, out);
				elbow = ease(ease(LARIAT_ELBOW, -0.35F, in), elbow, out);
				axeTurn = ease(ease(LARIAT_TURN, -Mth.HALF_PI, in), CARRY_TURN, out);
				this.head.zRot = Mth.sin(t * 0.45F) * 0.3F * wob;
				this.head.yRot += Mth.sin(t * 0.3F) * 0.35F * wob;
				this.head.xRot += 0.25F * wob;
				lean += (0.12F + Mth.sin(t * 0.35F) * 0.06F) * wob;
				this.leftArm.xRot = ease(0.1F, this.leftArm.xRot, out);
				this.leftArm.zRot = ease(-0.25F, this.leftArm.zRot, out);
				this.twist(Mth.sin(t * 0.3F) * 0.15F * wob);
			}

			if (this.forearm != null) this.forearm.xRot = elbow;
			if (this.axe != null) this.axe.yRot = axeTurn;
			// Le buste pivote aux hanches : la tête et les épaules suivent son inclinaison.
			this.lean(lean, drop);
		}
	}
}
