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
 * Gol D. Roger : skin Minecraft 64 x 64 standard (SkinMesh) + accessoires 3D (roger_extras.png, 128 x 128) :
 * long manteau rouge à doublure bordeaux porté en cape (articulée), haut col évasé, épaulettes dorées à franges,
 * chapeau de capitaine rouge (bord galonné d'or, rabat relevé, panache de plumes blanches), moustache noire relevée,
 * revers de la chemise rose ouverte, nœud et pan de l'écharpe jaune.
 * Textures : tools/MakeSkins.java (les UV y sont repris à l'identique).
 */
public final class RogerModels {
	public static final ModelLayerLocation ROGER = new ModelLayerLocation(MinePiece.id("roger"), "main");
	public static final ModelLayerLocation ROGER_EXTRAS = new ModelLayerLocation(MinePiece.id("roger"), "extras");
	public static final SkinMesh.Coat COAT = new SkinMesh.Coat(18, 12, 11, 9, 12, 5, 0.3F);

	private RogerModels() {}

	public static void register() {
		ModelLayerRegistry.registerModelLayer(ROGER, RogerModels::create);
		ModelLayerRegistry.registerModelLayer(ROGER_EXTRAS, RogerModels::createExtras);
	}

	public static LayerDefinition create() {
		return LayerDefinition.create(SkinMesh.create(), 64, 64);
	}

	public static LayerDefinition createExtras() {
		MeshDefinition mesh = SkinMesh.skeleton();
		SkinMesh.coat(mesh, COAT);
		PartDefinition root = mesh.getRoot();
		PartDefinition head = root.getChild("head");
		// chapeau : large bord, calotte, rabat relevé devant (penché en arrière), panache de plumes sur le côté gauche
		PartDefinition hat = head.addOrReplaceChild("hat", CubeListBuilder.create()
				.texOffs(0, 60).addBox(-7.0F, -9.6F, -6.5F, 14.0F, 1.0F, 13.0F)
				.texOffs(56, 60).addBox(-4.5F, -12.6F, -4.5F, 9.0F, 3.0F, 9.0F), PartPose.ZERO);
		hat.addOrReplaceChild("hat_fold", CubeListBuilder.create()
				.texOffs(56, 74).addBox(-6.0F, -4.0F, 0.0F, 12.0F, 4.0F, 1.0F),
				PartPose.offsetAndRotation(0.0F, -9.0F, -6.4F, -0.3F, 0.0F, 0.0F));
		PartDefinition plume = hat.addOrReplaceChild("plume", CubeListBuilder.create()
				.texOffs(92, 60).addBox(-0.5F, -6.0F, -2.0F, 1.0F, 6.0F, 4.0F),
				PartPose.offsetAndRotation(4.2F, -11.5F, -1.0F, -0.55F, 0.0F, 0.25F));
		plume.addOrReplaceChild("plume_2", CubeListBuilder.create()
				.texOffs(104, 60).addBox(-0.5F, -5.0F, -1.5F, 1.0F, 5.0F, 3.0F),
				PartPose.offsetAndRotation(0.0F, -5.5F, 0.5F, -0.6F, 0.0F, 0.0F));
		plume.addOrReplaceChild("plume_3", CubeListBuilder.create()
				.texOffs(114, 60).addBox(-0.5F, -4.0F, -1.0F, 1.0F, 4.0F, 2.0F),
				PartPose.offsetAndRotation(0.4F, -1.0F, 1.8F, -1.2F, 0.0F, 0.2F));
		// moustache : branches noires épaisses relevées aux extrémités
		head.addOrReplaceChild("mustache", CubeListBuilder.create()
				.texOffs(0, 76).addBox(-5.5F, -3.5F, -4.9F, 2.0F, 1.0F, 1.0F)
				.texOffs(0, 76).addBox(3.5F, -3.5F, -4.9F, 2.0F, 1.0F, 1.0F)
				.texOffs(8, 76).addBox(-6.3F, -5.3F, -4.9F, 1.0F, 2.0F, 1.0F)
				.texOffs(8, 76).addBox(5.3F, -5.3F, -4.9F, 1.0F, 2.0F, 1.0F), PartPose.ZERO);
		PartDefinition body = root.getChild("body");
		// revers de la chemise ouverte, écartés sur la poitrine
		body.addOrReplaceChild("lapel_right", CubeListBuilder.create()
				.texOffs(16, 76).addBox(-2.0F, 0.0F, -0.6F, 2.0F, 5.0F, 1.0F),
				PartPose.offsetAndRotation(-1.4F, -12.0F, -2.2F, 0.0F, 0.0F, 0.35F));
		body.addOrReplaceChild("lapel_left", CubeListBuilder.create()
				.texOffs(16, 76).addBox(0.0F, 0.0F, -0.6F, 2.0F, 5.0F, 1.0F),
				PartPose.offsetAndRotation(1.4F, -12.0F, -2.2F, 0.0F, 0.0F, -0.35F));
		// nœud de l'écharpe sur la hanche et son pan qui pend
		body.addOrReplaceChild("sash_knot", CubeListBuilder.create()
				.texOffs(24, 76).addBox(0.5F, -5.0F, -2.9F, 3.0F, 2.0F, 1.0F, new CubeDeformation(0.1F))
				.texOffs(34, 76).addBox(1.3F, -3.2F, -2.7F, 2.0F, 7.0F, 1.0F), PartPose.ZERO);
		return LayerDefinition.create(mesh, SkinMesh.EXTRAS_SIZE, SkinMesh.EXTRAS_SIZE);
	}
}
