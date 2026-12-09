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
import org.joml.Vector3f;

/**
 * Rendu du boss Capitaine Morgan : skin Minecraft 64 x 64 (géométrie SkinMesh, texture générée par tools/MakeSkins.java)
 * sur un squelette articulé (coudes, genoux, buste qui penche, tourne et roule aux hanches). Les poses viennent de
 * {@link MorganPose} : marche lourde hache sur l'épaule, repos, coup de hache avec fente, frappe sismique un genou à
 * terre, ruée (coups de pied au sol, course, dérapage), sonné, rugissement. Pendant la ruée, images rémanentes
 * translucides laissées derrière lui (voir {@link MorganFx}).
 */
public class MorganRenderer extends MobRenderer<MorganEntity, MorganRenderer.State, MorganRenderer.Model> {
	private static final Identifier TEXTURE = MinePiece.id("textures/entity/morgan.png");
	private static final Identifier EXTRAS = MinePiece.id("textures/entity/morgan_extras.png");
	private static final float SCALE = MorganPose.SCALE;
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
		state.action = entity.lastAction();
		state.actionTime = entity.actionTime(partialTick);
		state.runPhase = MorganPose.runPhase(state.action, state.actionTime, entity.previousActionTime());
		state.ghosts.clear();
		float now = entity.tickCount + partialTick;
		for (MorganEntity.Ghost g : entity.ghosts) {
			float age = now - g.born();
			if (age < 0 || age > MorganFx.GHOST_LIFE) continue;
			State p = new State();
			p.action = MorganEntity.ACTION_CHARGE;
			p.actionTime = g.actionTime();
			p.runPhase = MorganPose.runPhase(p.action, p.actionTime, 0);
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
		/** Dernière action lancée (même terminée : sa pose se fond dans la pose normale) et ticks depuis son début. */
		public int action;
		public float actionTime;
		/** Phase des foulées de la ruée. */
		public float runPhase;
		public final List<GhostDraw> ghosts = new ArrayList<>();
	}

	/** Une image rémanente à dessiner : décalage depuis Morgan, orientation, transparence et pose figée. */
	public record GhostDraw(double dx, double dy, double dz, float bodyRot, float alpha, State pose) {}

	public static class Model extends SkinMesh.Model<State> {
		/** Avant-bras (articulés aux coudes), tibias (articulés aux genoux) et main-hache (modèle des accessoires seulement). */
		private final ModelPart forearm, leftForearm, rightShin, leftShin, axe;
		private final MorganPose pose = new MorganPose();

		public Model(ModelPart root) {
			super(root);
			this.forearm = child(this.rightArm, "forearm");
			this.leftForearm = child(this.leftArm, "forearm");
			this.rightShin = child(this.rightLeg, "shin");
			this.leftShin = child(this.leftLeg, "shin");
			this.axe = child(this.forearm, "axe");
		}

		private static ModelPart child(ModelPart parent, String name) {
			return parent != null && parent.hasChild(name) ? parent.getChild(name) : null;
		}

		private static void place(ModelPart part, Vector3f pos, float xRot, float yRot, float zRot) {
			part.x = pos.x;
			part.y = pos.y;
			part.z = pos.z;
			part.xRot = xRot;
			part.yRot = yRot;
			part.zRot = zRot;
		}

		@Override
		public void setupAnim(State s) {
			super.setupAnim(s); // remet la pose de repos
			float yaw = s.yRot * Mth.DEG_TO_RAD, pitch = s.xRot * Mth.DEG_TO_RAD;
			MorganPose p = this.pose.compute(s.action, s.actionTime, s.runPhase, s.walkAnimationPos, s.walkAnimationSpeed, s.ageInTicks)
					.solve(yaw, pitch);
			float[] v = p.v;
			place(this.body, p.hips, v[MorganPose.LEAN], v[MorganPose.TWIST], v[MorganPose.ROLL]);
			place(this.head, p.headPos, pitch * v[MorganPose.LOOK] + v[MorganPose.HEAD_X], yaw * v[MorganPose.LOOK] + v[MorganPose.HEAD_Y],
					v[MorganPose.HEAD_Z]);
			place(this.rightArm, p.rArmPos, p.rArmRot.x, p.rArmRot.y, p.rArmRot.z);
			place(this.leftArm, p.lArmPos, p.lArmRot.x, p.lArmRot.y, p.lArmRot.z);
			place(this.rightLeg, p.rLegPos, v[MorganPose.R_LEG_X], v[MorganPose.R_LEG_Y], v[MorganPose.R_LEG_Z]);
			place(this.leftLeg, p.lLegPos, v[MorganPose.L_LEG_X], v[MorganPose.L_LEG_Y], v[MorganPose.L_LEG_Z]);
			if (this.forearm != null) this.forearm.xRot = v[MorganPose.R_ELBOW];
			if (this.leftForearm != null) this.leftForearm.xRot = v[MorganPose.L_ELBOW];
			if (this.rightShin != null) this.rightShin.xRot = v[MorganPose.R_KNEE];
			if (this.leftShin != null) this.leftShin.xRot = v[MorganPose.L_KNEE];
			if (this.axe != null) this.axe.yRot = v[MorganPose.AXE];
		}
	}
}
