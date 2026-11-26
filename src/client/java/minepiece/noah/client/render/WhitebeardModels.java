package minepiece.noah.client.render;

import minepiece.noah.MinePiece;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

/**
 * Barbe Blanche : skin Minecraft 64 x 64 standard (SkinMesh) + les pointes de sa moustache en croissant (UV dans la
 * zone libre 0..8 x 0..8 du skin) ; accessoires 3D (whitebeard_extras.png, 128 x 128) : immense manteau blanc doublé
 * de rouge porté en cape (articulée) avec un très grand col, épaulettes dorées, nœud et pans du bandana, large
 * ceinture noire avec son long pan, musculature en relief (pectoraux balafrés, deltoïdes, biceps).
 * Textures : tools/MakeSkins.java.
 */
public final class WhitebeardModels {
	public static final ModelLayerLocation WHITEBEARD = new ModelLayerLocation(MinePiece.id("whitebeard"), "main");
	public static final ModelLayerLocation WHITEBEARD_EXTRAS = new ModelLayerLocation(MinePiece.id("whitebeard"), "extras");
	public static final SkinMesh.Coat COAT = new SkinMesh.Coat(20, 13, 10, 10, 14, 7, 0.25F);

	private WhitebeardModels() {}

	public static void register() {
		ModelLayerRegistry.registerModelLayer(WHITEBEARD, WhitebeardModels::create);
		ModelLayerRegistry.registerModelLayer(WHITEBEARD_EXTRAS, WhitebeardModels::createExtras);
	}

	public static LayerDefinition create() {
		MeshDefinition mesh = SkinMesh.create();
		PartDefinition head = mesh.getRoot().getChild("head");
		// branches horizontales (3 x 1 x 1) puis pointes relevées (1 x 3 x 1), de chaque côté de la bouche
		head.addOrReplaceChild("mustache", CubeListBuilder.create()
				.texOffs(0, 0).addBox(-7.0F, -3.0F, -4.9F, 3.0F, 1.0F, 1.0F)
				.texOffs(0, 2).addBox(4.0F, -3.0F, -4.9F, 3.0F, 1.0F, 1.0F)
				.texOffs(0, 4).addBox(-7.5F, -6.0F, -4.9F, 1.0F, 3.0F, 1.0F)
				.texOffs(4, 4).addBox(6.5F, -6.0F, -4.9F, 1.0F, 3.0F, 1.0F), PartPose.ZERO);
		return LayerDefinition.create(mesh, 64, 64);
	}

	public static LayerDefinition createExtras() {
		MeshDefinition mesh = SkinMesh.skeleton();
		SkinMesh.coat(mesh, COAT);
		SkinMesh.muscles(mesh, 60, 60, 48, 60);
		PartDefinition root = mesh.getRoot();
		// nœud et pans du bandana derrière la tête
		root.getChild("head").addOrReplaceChild("bandana_knot", CubeListBuilder.create()
				.texOffs(0, 60).addBox(-1.5F, -6.8F, 4.4F, 3.0F, 2.0F, 1.0F)
				.texOffs(8, 60).addBox(-1.6F, -4.8F, 4.6F, 1.0F, 6.0F, 1.0F)
				.texOffs(12, 60).addBox(0.7F, -4.8F, 4.5F, 1.0F, 5.0F, 1.0F), PartPose.ZERO);
		PartDefinition body = root.getChild("body");
		// large ceinture noire nouée et son long pan devant
		body.addOrReplaceChild("belt", CubeListBuilder.create()
				.texOffs(16, 60).addBox(-4.0F, -5.0F, -2.0F, 8.0F, 3.0F, 4.0F, new CubeDeformation(0.55F)), PartPose.ZERO);
		body.addOrReplaceChild("sash_tail", CubeListBuilder.create()
				.texOffs(40, 60).addBox(-1.0F, 0.0F, -0.5F, 2.0F, 10.0F, 1.0F),
				PartPose.offsetAndRotation(0.8F, -3.6F, -2.9F, 0.0F, 0.0F, -0.06F));
		return LayerDefinition.create(mesh, SkinMesh.EXTRAS_SIZE, SkinMesh.EXTRAS_SIZE);
	}
}
