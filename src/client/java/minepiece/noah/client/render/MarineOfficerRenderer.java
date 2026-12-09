package minepiece.noah.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.MinePiece;
import minepiece.noah.entity.MarineOfficerEntity;
import minepiece.noah.entity.ModEntities;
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
 * Rendu des officiers de la Marine (lieutenant, commandant, capitaine) : modèle de joueur (skin 64 x 64 + seconde couche,
 * bras larges), skin selon le grade et la tenue (textures/entity/marine_officer/&lt;grade&gt;_&lt;tenue&gt;.png), épée du grade
 * tenue en main (couche vanilla des objets tenus).
 * Accessoires 3D (une couche à part, même animation que le corps, texture marine_officer/manteau.png 128 x 128) : le
 * manteau « Justice » (正義) porté comme une cape sur les épaules, d'après le wiki One Piece (pan haut, pan bas, rabats
 * d'épaule, col) qui se soulève quand l'officier marche ; la visière de la casquette MARINE du lieutenant ; les
 * épaulettes dorées du capitaine. Même géométrie de cape que SkinMesh.coat (Morgan), ramenée au repère du corps vanilla
 * (pivot au cou et non aux hanches). Textures : tools/MakeMarineOfficers.java.
 */
public class MarineOfficerRenderer extends HumanoidMobRenderer<MarineOfficerEntity, MarineOfficerRenderer.State, HumanoidModel<MarineOfficerRenderer.State>> {
	private static final Identifier COAT_TEXTURE = MinePiece.id("textures/entity/marine_officer/manteau.png");
	/** Manteau Justice : largeur 18, pan haut 12, pan bas 9 (jusqu'aux mollets), rabats 8, col 12 x 3. */
	public static final SkinMesh.Coat COAT = new SkinMesh.Coat(18, 12, 9, 8, 12, 3, 0.25F);

	private final MarineOfficerEntity.Rank rank;
	private final Identifier[] textures;

	public MarineOfficerRenderer(EntityRendererProvider.Context context, MarineOfficerEntity.Rank rank) {
		super(context, new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER)), 0.5F);
		this.rank = rank;
		this.textures = new Identifier[rank.variants];
		for (int i = 0; i < rank.variants; i++) {
			this.textures[i] = MinePiece.id("textures/entity/marine_officer/" + rank.id + "_" + i + ".png");
		}
		this.addLayer(new CoatLayer(this, new CoatModel(context.bakeLayer(layer(rank)))));
	}

	static ModelLayerLocation layer(MarineOfficerEntity.Rank rank) {
		return new ModelLayerLocation(MinePiece.id("marine_officer"), rank.id);
	}

	/** Appelé à l'initialisation du client : couches d'accessoires et rendus des trois grades. */
	public static void register() {
		for (MarineOfficerEntity.Rank rank : MarineOfficerEntity.Rank.values()) {
			ModelLayerRegistry.registerModelLayer(layer(rank), () -> accessories(rank));
			EntityRenderers.register(ModEntities.officerType(rank), ctx -> new MarineOfficerRenderer(ctx, rank));
		}
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(MarineOfficerEntity entity, State state, float partialTick) {
		super.extractRenderState(entity, state, partialTick);
		state.variant = Mth.clamp(entity.variant(), 0, this.textures.length - 1);
		state.cap = cap(this.rank, state.variant);
	}

	/** Casquette MARINE : tous les lieutenants, et le capitaine en uniforme blanc (tenue 2). */
	static boolean cap(MarineOfficerEntity.Rank rank, int variant) {
		return rank == MarineOfficerEntity.Rank.LIEUTENANT || rank == MarineOfficerEntity.Rank.CAPTAIN && variant == 2;
	}

	@Override
	public Identifier getTextureLocation(State state) {
		return this.textures[state.variant];
	}

	public static class State extends HumanoidRenderState {
		public int variant;
		public boolean cap;
	}

	// ------------------------------------------------------------------ accessoires 3D

	/** Le modèle des accessoires : humanoïde vide (mêmes membres que le skin), plus la cape qui ondule. */
	static class CoatModel extends HumanoidModel<State> {
		private final ModelPart cape, capeLower, wingRight, wingLeft, cap;

		CoatModel(ModelPart root) {
			super(root);
			this.cape = this.body.getChild("cape");
			this.capeLower = this.cape.getChild("cape_lower");
			this.wingRight = this.cape.getChild("wing_right");
			this.wingLeft = this.cape.getChild("wing_left");
			this.cap = this.head.getChild("cap");
		}

		@Override
		public void setupAnim(State s) {
			super.setupAnim(s);
			this.cap.visible = s.cap;
			// comme SkinMesh.Model.swingCape : le pan haut se soulève un peu avec la vitesse, le pan bas davantage et avec
			// un temps de retard, les rabats s'écartent ; la cape reste pendante quand le buste se penche (accroupi)
			float amp = Math.min(1.0F, s.walkAnimationSpeed);
			float t = s.ageInTicks;
			float step = Math.abs(Mth.sin(s.walkAnimationPos * 0.6F)) * amp;
			float capeSwing = 0.05F + amp * 0.35F + step * 0.06F + Mth.sin(t * 0.08F) * 0.02F;
			float lowerSwing = 0.04F + amp * 0.4F + Math.abs(Mth.sin(s.walkAnimationPos * 0.6F - 0.8F)) * 0.12F * amp
					+ Mth.sin(t * 0.11F + 1.3F) * 0.035F;
			float splay = 0.04F + amp * 0.12F + Mth.sin(t * 0.07F) * 0.015F;
			this.cape.xRot = Math.max(0.03F, capeSwing - this.body.xRot);
			this.capeLower.xRot = Math.max(-0.05F, lowerSwing);
			this.wingRight.yRot = splay;
			this.wingRight.zRot = splay * 0.5F;
			this.wingLeft.yRot = -splay;
			this.wingLeft.zRot = -splay * 0.5F;
		}
	}

	static class CoatLayer extends RenderLayer<State, HumanoidModel<State>> {
		private final CoatModel coat;

		CoatLayer(RenderLayerParent<State, HumanoidModel<State>> parent, CoatModel coat) {
			super(parent);
			this.coat = coat;
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, State state, float yRot, float xRot) {
			if (state.isInvisible) {
				return;
			}
			renderColoredCutoutModel(this.coat, COAT_TEXTURE, poseStack, collector, light, state, -1, 1);
		}
	}

	/*
	 * UV de manteau.png (128 x 128), repris par tools/MakeMarineOfficers.java : cape comme SkinMesh.coat (pan haut (0, 0),
	 * pan bas (0, 24), ourlet (0, 40), rabats (0, 44) et (12, 44), col (24, 44), (56, 44), (68, 44), épaulette : plaque
	 * (80, 44), franges (80, 51)) ; casquette : calotte (0, 64) 9 x 3 x 9, visière (40, 64) 9 x 1 x 3.
	 */
	static LayerDefinition accessories(MarineOfficerEntity.Rank rank) {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.ZERO);
		head.addOrReplaceChild("hat", CubeListBuilder.create(), PartPose.ZERO);
		PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create(), PartPose.ZERO);
		PartDefinition rightArm = root.addOrReplaceChild("right_arm", CubeListBuilder.create(), PartPose.offset(-5.0F, 2.0F, 0.0F));
		PartDefinition leftArm = root.addOrReplaceChild("left_arm", CubeListBuilder.create(), PartPose.offset(5.0F, 2.0F, 0.0F));
		root.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, 12.0F, 0.0F));
		root.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, 12.0F, 0.0F));

		// ---- manteau Justice : mêmes cubes que SkinMesh.coat, accroché en haut du dos (le corps vanilla pivote au cou)
		SkinMesh.Coat c = COAT;
		float hw = c.w() / 2.0F;
		PartDefinition cape = body.addOrReplaceChild("cape", CubeListBuilder.create()
				.texOffs(0, 0).addBox(-hw, 0.0F, 0.0F, c.w(), c.upper(), 1.0F), PartPose.offset(0.0F, 0.0F, 2.6F));
		cape.addOrReplaceChild("cape_lower", CubeListBuilder.create()
				.texOffs(0, 24).addBox(-hw, 0.0F, 0.0F, c.w(), c.lower(), 1.0F)
				.texOffs(0, 40).addBox(-hw, c.lower() - 1.0F, -0.5F, c.w(), 1.0F, 2.0F, new CubeDeformation(0.15F)),
				PartPose.offset(0.0F, c.upper(), 0.0F));
		cape.addOrReplaceChild("wing_right", CubeListBuilder.create()
				.texOffs(0, 44).addBox(-1.0F, 0.0F, -4.0F, 1.0F, c.wing(), 4.0F), PartPose.offset(-hw, 0.0F, 0.6F));
		cape.addOrReplaceChild("wing_left", CubeListBuilder.create()
				.texOffs(12, 44).addBox(0.0F, 0.0F, -4.0F, 1.0F, c.wing(), 4.0F), PartPose.offset(hw, 0.0F, 0.6F));
		float cw = c.collarW() / 2.0F;
		PartDefinition collar = body.addOrReplaceChild("collar", CubeListBuilder.create()
				.texOffs(24, 44).addBox(-cw, -c.collarH(), 0.0F, c.collarW(), c.collarH(), 1.0F),
				PartPose.offsetAndRotation(0.0F, 0.4F, 2.5F, -c.collarTilt(), 0.0F, 0.0F));
		collar.addOrReplaceChild("collar_right", CubeListBuilder.create()
				.texOffs(56, 44).addBox(-4.0F, -c.collarH(), 0.0F, 4.0F, c.collarH(), 1.0F),
				PartPose.offsetAndRotation(-cw, 0.0F, 0.0F, 0.0F, -0.95F, 0.12F));
		collar.addOrReplaceChild("collar_left", CubeListBuilder.create()
				.texOffs(68, 44).addBox(0.0F, -c.collarH(), 0.0F, 4.0F, c.collarH(), 1.0F),
				PartPose.offsetAndRotation(cw, 0.0F, 0.0F, 0.0F, 0.95F, -0.12F));

		// casquette MARINE (montrée selon le grade et la tenue, voir cap()) : calotte blanche, devant vert d'eau marqué
		// « MARINE » en bleu, visière bleu marine inclinée
		PartDefinition cap = head.addOrReplaceChild("cap", CubeListBuilder.create()
				.texOffs(0, 64).addBox(-4.5F, -8.8F, -4.5F, 9.0F, 3.0F, 9.0F, new CubeDeformation(0.12F)), PartPose.ZERO);
		cap.addOrReplaceChild("visor", CubeListBuilder.create()
				.texOffs(40, 64).addBox(-4.5F, -0.5F, -3.0F, 9.0F, 1.0F, 3.0F, new CubeDeformation(0.0F, -0.3F, 0.0F)),
				PartPose.offsetAndRotation(0.0F, -6.1F, -4.55F, 0.18F, 0.0F, 0.0F));
		// épaulettes dorées à franges du capitaine
		if (rank == MarineOfficerEntity.Rank.CAPTAIN) {
			rightArm.addOrReplaceChild("epaulette", CubeListBuilder.create()
					.texOffs(80, 44).addBox(-3.5F, -2.8F, -2.5F, 5.0F, 1.0F, 5.0F)
					.texOffs(80, 51).addBox(-3.5F, -1.8F, -2.5F, 5.0F, 2.0F, 5.0F, new CubeDeformation(0.1F)), PartPose.ZERO);
			leftArm.addOrReplaceChild("epaulette", CubeListBuilder.create()
					.texOffs(80, 44).addBox(-1.5F, -2.8F, -2.5F, 5.0F, 1.0F, 5.0F)
					.texOffs(80, 51).addBox(-1.5F, -1.8F, -2.5F, 5.0F, 2.0F, 5.0F, new CubeDeformation(0.1F)), PartPose.ZERO);
		}
		return LayerDefinition.create(mesh, SkinMesh.EXTRAS_SIZE, SkinMesh.EXTRAS_SIZE);
	}
}
