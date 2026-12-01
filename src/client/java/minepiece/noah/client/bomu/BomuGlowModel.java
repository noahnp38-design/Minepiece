package minepiece.noah.client.bomu;

import minepiece.noah.MinePiece;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/**
 * Coque du corps du joueur pour les fissures incandescentes du Bomu Bomu no Mi : mêmes cubes et mêmes coordonnées de
 * texture que le modèle du joueur (peau 64x64), légèrement gonflés pour passer par-dessus la peau et la seconde couche.
 * Les parties portent les noms du modèle du joueur : leur pose est copiée à chaque image (ArmorRenderer). Variantes : bras
 * larges / fins (peaux « slim »). setupAnim(masque) : parties visibles (BomuAnim.R_ARM, L_ARM, R_LEG, L_LEG, HEAD, BODY).
 */
public class BomuGlowModel extends Model<Integer> {
	public static final ModelLayerLocation WIDE = new ModelLayerLocation(MinePiece.id("bomu_glow_wide"), "main");
	public static final ModelLayerLocation SLIM = new ModelLayerLocation(MinePiece.id("bomu_glow_slim"), "main");

	private final ModelPart head;
	private final ModelPart body;
	private final ModelPart rightArm;
	private final ModelPart leftArm;
	private final ModelPart rightLeg;
	private final ModelPart leftLeg;

	public BomuGlowModel(ModelPart root) {
		super(root, RenderTypes::entityTranslucentEmissive);
		this.head = root.getChild("head");
		this.body = root.getChild("body");
		this.rightArm = root.getChild("right_arm");
		this.leftArm = root.getChild("left_arm");
		this.rightLeg = root.getChild("right_leg");
		this.leftLeg = root.getChild("left_leg");
	}

	public static void register() {
		ModelLayerRegistry.registerModelLayer(WIDE, () -> create(false));
		ModelLayerRegistry.registerModelLayer(SLIM, () -> create(true));
	}

	private static LayerDefinition create(boolean slim) {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		CubeDeformation d = new CubeDeformation(0.34F);
		root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 0).addBox(-4.0F, -8.0F, -4.0F, 8.0F, 8.0F, 8.0F,
				new CubeDeformation(0.58F)), PartPose.ZERO);
		root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(16, 16).addBox(-4.0F, 0.0F, -2.0F, 8.0F, 12.0F, 4.0F,
				new CubeDeformation(0.32F)), PartPose.ZERO);
		if (slim) {
			root.addOrReplaceChild("right_arm", CubeListBuilder.create().texOffs(40, 16).addBox(-2.0F, -2.0F, -2.0F, 3.0F, 12.0F, 4.0F, d),
					PartPose.offset(-5.0F, 2.5F, 0.0F));
			root.addOrReplaceChild("left_arm", CubeListBuilder.create().texOffs(32, 48).addBox(-1.0F, -2.0F, -2.0F, 3.0F, 12.0F, 4.0F, d),
					PartPose.offset(5.0F, 2.5F, 0.0F));
		} else {
			root.addOrReplaceChild("right_arm", CubeListBuilder.create().texOffs(40, 16).addBox(-3.0F, -2.0F, -2.0F, 4.0F, 12.0F, 4.0F, d),
					PartPose.offset(-5.0F, 2.0F, 0.0F));
			root.addOrReplaceChild("left_arm", CubeListBuilder.create().texOffs(32, 48).addBox(-1.0F, -2.0F, -2.0F, 4.0F, 12.0F, 4.0F, d),
					PartPose.offset(5.0F, 2.0F, 0.0F));
		}
		root.addOrReplaceChild("right_leg", CubeListBuilder.create().texOffs(0, 16).addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F, d),
				PartPose.offset(-1.9F, 12.0F, 0.0F));
		root.addOrReplaceChild("left_leg", CubeListBuilder.create().texOffs(16, 48).addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F, d),
				PartPose.offset(1.9F, 12.0F, 0.0F));
		return LayerDefinition.create(mesh, 64, 64);
	}

	@Override
	public void setupAnim(Integer mask) {
		int m = mask == null ? 0 : mask;
		this.rightArm.visible = (m & BomuAnim.R_ARM) != 0;
		this.leftArm.visible = (m & BomuAnim.L_ARM) != 0;
		this.rightLeg.visible = (m & BomuAnim.R_LEG) != 0;
		this.leftLeg.visible = (m & BomuAnim.L_LEG) != 0;
		this.head.visible = (m & BomuAnim.HEAD) != 0;
		this.body.visible = (m & BomuAnim.BODY) != 0;
	}
}
