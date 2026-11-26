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
 * Capitaine Kuro : skin Minecraft 64 x 64 standard (SkinMesh) + accessoires 3D (kuro_extras.png, 128 x 128) : manteau
 * de capitaine noir doublé de rouge et bordé d'or porté en cape (articulée), col évasé, épaulettes dorées, lunettes
 * rondes en relief, mèches plaquées qui rebiquent derrière la tête, et les « griffes de chat » : cinq longues lames
 * recourbées en éventail au bout de chaque main. Textures : tools/MakeSkins.java.
 */
public final class KuroModels {
	public static final ModelLayerLocation KURO = new ModelLayerLocation(MinePiece.id("kuro"), "main");
	public static final ModelLayerLocation KURO_EXTRAS = new ModelLayerLocation(MinePiece.id("kuro"), "extras");
	public static final SkinMesh.Coat COAT = new SkinMesh.Coat(18, 12, 11, 8, 12, 6, 0.3F);

	private KuroModels() {}

	public static void register() {
		ModelLayerRegistry.registerModelLayer(KURO, KuroModels::create);
		ModelLayerRegistry.registerModelLayer(KURO_EXTRAS, KuroModels::createExtras);
	}

	/** Le skin : les griffes y sont des parties vides (elles sont dans les accessoires), animées pareil. */
	public static LayerDefinition create() {
		MeshDefinition mesh = SkinMesh.create();
		PartDefinition root = mesh.getRoot();
		root.getChild("right_arm").addOrReplaceChild("right_claws", CubeListBuilder.create(), clawPose(-1.0F));
		root.getChild("left_arm").addOrReplaceChild("left_claws", CubeListBuilder.create(), clawPose(1.0F));
		return LayerDefinition.create(mesh, 64, 64);
	}

	public static LayerDefinition createExtras() {
		MeshDefinition mesh = SkinMesh.skeleton();
		SkinMesh.coat(mesh, COAT);
		PartDefinition root = mesh.getRoot();
		claws(root.getChild("right_arm"), "right_claws", -1.0F);
		claws(root.getChild("left_arm"), "left_claws", 1.0F);
		PartDefinition head = root.getChild("head");
		// lunettes rondes : monture devant les yeux (verres transparents) et branches sur les côtés
		head.addOrReplaceChild("glasses", CubeListBuilder.create()
				.texOffs(0, 60).addBox(-4.5F, -4.05F, -4.75F, 9.0F, 2.0F, 9.0F, new CubeDeformation(0.12F, 0.0F, 0.0F)), PartPose.ZERO);
		// mèches plaquées en arrière qui rebiquent sur la nuque
		head.addOrReplaceChild("hair_back", CubeListBuilder.create()
				.texOffs(48, 60).addBox(-4.0F, -1.0F, 0.0F, 8.0F, 2.0F, 3.0F),
				PartPose.offsetAndRotation(0.0F, -5.5F, 3.6F, 0.35F, 0.0F, 0.0F));
		return LayerDefinition.create(mesh, SkinMesh.EXTRAS_SIZE, SkinMesh.EXTRAS_SIZE);
	}

	private static PartPose clawPose(float x) {
		return PartPose.offsetAndRotation(x, 9.5F, -0.5F, -0.3F, 0.0F, 0.0F);
	}

	/** Cinq lames (7 de long puis une pointe de 5 recourbée vers l'avant), affinées à 0,5 et écartées en éventail. */
	private static void claws(PartDefinition arm, String name, float x) {
		PartDefinition group = arm.addOrReplaceChild(name, CubeListBuilder.create(), clawPose(x));
		CubeDeformation thin = new CubeDeformation(-0.25F, 0.0F, -0.25F);
		CubeDeformation thinner = new CubeDeformation(-0.3F, 0.0F, -0.3F);
		for (int i = 0; i < 5; i++) {
			PartDefinition claw = group.addOrReplaceChild("claw" + i, CubeListBuilder.create()
					.texOffs(40, 60).addBox(-0.5F, 0.0F, -0.5F, 1.0F, 7.0F, 1.0F, thin),
					PartPose.offsetAndRotation((i - 2) * 0.8F, -1.0F, -1.0F, 0.0F, 0.0F, (i - 2) * 0.07F));
			claw.addOrReplaceChild("tip", CubeListBuilder.create()
					.texOffs(44, 60).addBox(-0.5F, 0.0F, -0.5F, 1.0F, 5.0F, 1.0F, thinner),
					PartPose.offsetAndRotation(0.0F, 6.8F, 0.0F, -0.4F, 0.0F, 0.0F));
		}
	}
}
