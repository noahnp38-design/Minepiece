package minepiece.noah.client.supa;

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
 * Coque d'acier du corps du joueur pour Spider (Supa Supa no Mi) : mêmes cubes et mêmes coordonnées de texture que le
 * modèle du joueur, légèrement gonflés pour recouvrir la peau et la seconde couche. Les parties portent les noms du modèle
 * du joueur : leur pose est copiée à chaque image (ArmorRenderer). Variantes : bras larges / fins.
 */
public class SupaSteelModel extends Model<Float> {
	public static final ModelLayerLocation WIDE = new ModelLayerLocation(MinePiece.id("supa_steel_wide"), "main");
	public static final ModelLayerLocation SLIM = new ModelLayerLocation(MinePiece.id("supa_steel_slim"), "main");

	public SupaSteelModel(ModelPart root) {
		super(root, RenderTypes::entityTranslucent);
	}

	public static void register() {
		ModelLayerRegistry.registerModelLayer(WIDE, () -> create(false));
		ModelLayerRegistry.registerModelLayer(SLIM, () -> create(true));
	}

	private static LayerDefinition create(boolean slim) {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		CubeDeformation d = new CubeDeformation(0.3F);
		root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 0).addBox(-4.0F, -8.0F, -4.0F, 8.0F, 8.0F, 8.0F,
				new CubeDeformation(0.55F)), PartPose.ZERO);
		root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(16, 16).addBox(-4.0F, 0.0F, -2.0F, 8.0F, 12.0F, 4.0F,
				new CubeDeformation(0.3F)), PartPose.ZERO);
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

	/** Rien à faire : la pose est copiée du modèle du joueur (ne pas remettre la pose par défaut, sinon les bras ne suivent plus). */
	@Override
	public void setupAnim(Float steel) {
	}
}
