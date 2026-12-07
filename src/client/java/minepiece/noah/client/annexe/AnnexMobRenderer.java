package minepiece.noah.client.annexe;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.MinePiece;
import minepiece.noah.annexe.AnnexMob;
import minepiece.noah.annexe.Annexes;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * Rendu des gardiens des structures secondaires (pirates, capitaine, chasseurs de primes) : modèle de joueur (skin
 * 64 x 64 + seconde couche), skin selon le type et la variante (textures/entity/annexe/&lt;id&gt;_&lt;variante&gt;.png), capitaine
 * un peu plus grand. Les tireurs lèvent le bras vers la cible et encaissent le recul comme le Marine tireur.
 * Chapeaux en 3D (couche à part, même animation que le corps) : tricorne du capitaine, chapeau à large bord des chasseurs.
 */
public class AnnexMobRenderer extends HumanoidMobRenderer<AnnexMob, AnnexMobRenderer.State, AnnexMobRenderer.Model> {
	private static final Identifier HATS = MinePiece.id("textures/entity/annexe/chapeaux.png");
	static final ModelLayerLocation TRICORNE = new ModelLayerLocation(MinePiece.id("annexe_hat"), "tricorne");
	static final ModelLayerLocation BRIM = new ModelLayerLocation(MinePiece.id("annexe_hat"), "large_bord");

	private final AnnexMob.Kind kind;
	private final Identifier[] textures;

	public AnnexMobRenderer(EntityRendererProvider.Context context, AnnexMob.Kind kind) {
		super(context, new Model(context.bakeLayer(ModelLayers.PLAYER)), 0.5F * kind.scale);
		this.kind = kind;
		this.textures = new Identifier[kind.variants];
		for (int i = 0; i < kind.variants; i++) {
			this.textures[i] = MinePiece.id("textures/entity/annexe/" + kind.id + "_" + i + ".png");
		}
		if (kind == AnnexMob.Kind.CAPTAIN) {
			this.addLayer(new HatLayer(this, new Model(context.bakeLayer(TRICORNE))));
		} else if (kind.hunter()) {
			this.addLayer(new HatLayer(this, new Model(context.bakeLayer(BRIM))));
		}
	}

	/** Appelé à l'initialisation du client : chapeaux et rendus des cinq gardiens. */
	public static void register() {
		ModelLayerRegistry.registerModelLayer(TRICORNE, AnnexMobRenderer::tricorne);
		ModelLayerRegistry.registerModelLayer(BRIM, AnnexMobRenderer::brim);
		for (AnnexMob.Kind k : AnnexMob.Kind.values()) {
			EntityRenderers.register(Annexes.type(k), ctx -> new AnnexMobRenderer(ctx, k));
		}
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(AnnexMob entity, State state, float partialTick) {
		super.extractRenderState(entity, state, partialTick);
		state.aim = entity.aimProgress(partialTick);
		state.recoil = entity.recoil(partialTick);
		state.variant = Mth.clamp(entity.variant(), 0, this.textures.length - 1);
	}

	@Override
	protected void scale(State state, PoseStack poseStack) {
		if (this.kind.scale != 1.0F) {
			poseStack.scale(this.kind.scale, this.kind.scale, this.kind.scale);
		}
	}

	@Override
	public Identifier getTextureLocation(State state) {
		return this.textures[state.variant];
	}

	public static class State extends HumanoidRenderState {
		public float aim;
		public float recoil;
		public int variant;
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
			float pitch = state.xRot * Mth.DEG_TO_RAD;
			float yaw = state.yRot * Mth.DEG_TO_RAD;
			float targetX = -Mth.HALF_PI + pitch - state.recoil * 0.45F;
			float targetY = yaw - 0.08F;
			this.rightArm.xRot = Mth.lerp(state.aim, this.rightArm.xRot, targetX);
			this.rightArm.yRot = Mth.lerp(state.aim, this.rightArm.yRot, targetY);
			this.rightArm.zRot = Mth.lerp(state.aim, this.rightArm.zRot, 0.0F);
			this.body.yRot += state.recoil * 0.06F * state.aim;
		}
	}

	/** Chapeau : un second modèle humanoïde vide sauf la tête, animé par le même état. */
	static class HatLayer extends RenderLayer<State, Model> {
		private final Model hat;

		HatLayer(RenderLayerParent<State, Model> parent, Model hat) {
			super(parent);
			this.hat = hat;
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, State state, float yRot, float xRot) {
			if (state.isInvisible) {
				return;
			}
			renderColoredCutoutModel(this.hat, HATS, poseStack, collector, light, state, -1, 1);
		}
	}

	// ------------------------------------------------------------------ chapeaux (UV : tools/MakeAnnexeSkins.java, 128 x 64)

	private static MeshDefinition emptyHumanoid() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.ZERO);
		head.addOrReplaceChild("hat", CubeListBuilder.create(), PartPose.ZERO);
		root.addOrReplaceChild("body", CubeListBuilder.create(), PartPose.ZERO);
		root.addOrReplaceChild("right_arm", CubeListBuilder.create(), PartPose.offset(-5.0F, 2.0F, 0.0F));
		root.addOrReplaceChild("left_arm", CubeListBuilder.create(), PartPose.offset(5.0F, 2.0F, 0.0F));
		root.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, 12.0F, 0.0F));
		root.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, 12.0F, 0.0F));
		return mesh;
	}

	/** Tricorne : calotte, bord plat, bords relevés à gauche, à droite et derrière (galon doré). */
	static LayerDefinition tricorne() {
		MeshDefinition mesh = emptyHumanoid();
		PartDefinition head = mesh.getRoot().getChild("head");
		head.addOrReplaceChild("tricorne", CubeListBuilder.create()
				.texOffs(0, 0).addBox(-4.5F, -11.5F, -4.5F, 9.0F, 3.0F, 9.0F)
				.texOffs(0, 12).addBox(-6.0F, -9.0F, -6.0F, 12.0F, 1.0F, 12.0F)
				.texOffs(0, 26).addBox(-7.0F, -11.0F, -6.0F, 1.0F, 2.0F, 12.0F)
				.mirror().texOffs(0, 26).addBox(6.0F, -11.0F, -6.0F, 1.0F, 2.0F, 12.0F).mirror(false)
				.texOffs(28, 26).addBox(-7.0F, -11.0F, 6.0F, 14.0F, 2.0F, 1.0F), PartPose.ZERO);
		return LayerDefinition.create(mesh, 128, 64);
	}

	/** Chapeau à large bord de chasseur : bord, calotte, ruban, rebords relevés sur les côtés. */
	static LayerDefinition brim() {
		MeshDefinition mesh = emptyHumanoid();
		PartDefinition head = mesh.getRoot().getChild("head");
		head.addOrReplaceChild("large_bord", CubeListBuilder.create()
				.texOffs(64, 0).addBox(-8.0F, -9.0F, -8.0F, 16.0F, 1.0F, 16.0F)
				.texOffs(64, 18).addBox(-4.5F, -12.5F, -4.5F, 9.0F, 4.0F, 9.0F)
				.texOffs(64, 32).addBox(-4.5F, -9.9F, -4.5F, 9.0F, 1.0F, 9.0F, new CubeDeformation(0.12F))
				.texOffs(64, 43).addBox(-8.0F, -10.0F, -8.0F, 1.0F, 1.0F, 16.0F)
				.mirror().texOffs(64, 43).addBox(7.0F, -10.0F, -8.0F, 1.0F, 1.0F, 16.0F).mirror(false), PartPose.ZERO);
		return LayerDefinition.create(mesh, 128, 64);
	}
}
