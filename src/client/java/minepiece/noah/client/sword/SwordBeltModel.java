package minepiece.noah.client.sword;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

/**
 * Ceinture des épéistes (GÉNÉRÉ par tools/blender/make_sword_gear.py : ne pas modifier à la main).
 * Repère du torse (px, y vers le bas, avant vers -z) ; texture textures/entity/sword/sword_belt.png (64 x 16
 * unités, 4 pixels par unité). La plaque « frog » sur la hanche gauche porte les anneaux d'où partent les attaches des fourreaux.
 */
public final class SwordBeltModel {
	private SwordBeltModel() {}

	public static LayerDefinition createLayer() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		root.addOrReplaceChild("belt", CubeListBuilder.create()
				.texOffs(30, 0).addBox(-4.5F, 10.25F, -2.5F, 9.0F, 1.75F, 0.25F)
				.texOffs(0, 7).addBox(-4.5F, 10.25F, 2.25F, 9.0F, 1.75F, 0.25F)
				.texOffs(0, 0).addBox(-4.5F, 10.25F, -2.25F, 0.25F, 1.75F, 4.5F)
				.texOffs(10, 0).addBox(4.25F, 10.25F, -2.25F, 0.25F, 1.75F, 4.5F)
				.texOffs(25, 0).addBox(-1.0F, 10.0F, -2.75F, 2.0F, 2.25F, 0.25F)
				.texOffs(20, 0).addBox(4.5F, 10.0F, -1.25F, 0.25F, 3.5F, 2.0F)
				.texOffs(19, 7).addBox(4.5F, 13.25F, -1.0F, 0.5F, 0.5F, 0.5F)
				.texOffs(21, 7).addBox(4.5F, 13.25F, -0.5F, 0.5F, 0.5F, 0.5F)
				.texOffs(23, 7).addBox(4.5F, 13.25F, 0.0F, 0.5F, 0.5F, 0.5F), PartPose.offset(0.0F, 0.0F, 0.0F));
		return LayerDefinition.create(mesh, 64, 16);
	}

	public static ModelPart belt(ModelPart root) {
		return root.getChild("belt");
	}
}
