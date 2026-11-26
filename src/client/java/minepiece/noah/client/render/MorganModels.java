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
 * Capitaine Morgan « Main-Hache » : skin Minecraft 64 x 64 standard (SkinMesh) + accessoires 3D (morgan_extras.png,
 * 128 x 128) : manteau de la Marine porté en cape (articulée) avec son grand col évasé doublé de bordeaux, épaulettes,
 * prothèse de mâchoire en métal comme dans l'anime (fine plaque crénelée, bouche
 * gravée, charnières et boulons vers les oreilles), main-hache (manchon riveté, collet, lame en croissant modelée colonne par colonne),
 * écharpe violette nouée au cou, bras musclés. Textures : tools/MakeSkins.java.
 */
public final class MorganModels {
	public static final ModelLayerLocation MORGAN = new ModelLayerLocation(MinePiece.id("morgan"), "main");
	public static final ModelLayerLocation MORGAN_EXTRAS = new ModelLayerLocation(MinePiece.id("morgan"), "extras");
	public static final SkinMesh.Coat COAT = new SkinMesh.Coat(18, 12, 10, 9, 14, 7, 0.35F);
	/** Lame : pour chaque colonne (de l'arrière du bras vers le tranchant) le haut et la hauteur (repère du bras). */
	public static final int[][] BLADE = {{5, 6}, {4, 8}, {3, 10}, {2, 12}, {1, 14}, {0, 16}, {0, 16}, {1, 14}};

	private MorganModels() {}

	public static void register() {
		ModelLayerRegistry.registerModelLayer(MORGAN, MorganModels::create);
		ModelLayerRegistry.registerModelLayer(MORGAN_EXTRAS, MorganModels::createExtras);
	}

	public static LayerDefinition create() {
		return LayerDefinition.create(SkinMesh.create(), 64, 64);
	}

	public static LayerDefinition createExtras() {
		MeshDefinition mesh = SkinMesh.skeleton();
		SkinMesh.coat(mesh, COAT);
		SkinMesh.muscles(mesh, 40, 92, -1, -1);
		PartDefinition root = mesh.getRoot();
		// prothèse de mâchoire en métal (comme dans l'anime) : une fine plaque plaquée sur le bas du visage, bord
		// supérieur crénelé, bouche gravée ; charnières et boulons sur les côtés, vers les oreilles. La pièce est
		// réduite de moitié (cubes en demi-unités) pour avoir deux fois plus de pixels sur cette petite surface.
		root.getChild("head").addOrReplaceChild("jaw", CubeListBuilder.create()
				.texOffs(0, 60).addBox(-8.5F, 0.0F, -1.0F, 17.0F, 9.0F, 1.0F)
				.texOffs(40, 60).addBox(-9.6F, -1.0F, -0.6F, 1.0F, 10.0F, 2.0F)
				.texOffs(40, 60).addBox(8.6F, -1.0F, -0.6F, 1.0F, 10.0F, 2.0F)
				.texOffs(48, 60).addBox(-10.0F, -0.2F, -0.2F, 2.0F, 2.0F, 2.0F)
				.texOffs(48, 60).addBox(8.0F, -0.2F, -0.2F, 2.0F, 2.0F, 2.0F),
				PartPose.offset(0.0F, -3.4F, -4.02F).withScale(0.5F));
		// main-hache : manchon riveté, collet, lame (colonnes de hauteur croissante jusqu'au tranchant)
		PartDefinition arm = root.getChild("right_arm");
		CubeListBuilder axe = CubeListBuilder.create()
				.texOffs(0, 72).addBox(-3.5F, 5.0F, -2.5F, 5.0F, 6.0F, 5.0F)
				.texOffs(24, 72).addBox(-2.0F, 6.0F, 2.5F, 2.0F, 4.0F, 4.0F, new CubeDeformation(-0.25F, 0.0F, 0.0F));
		for (int i = 0; i < BLADE.length; i++) {
			axe.texOffs(40 + 4 * i, 72).addBox(-1.5F, BLADE[i][0], 6.5F + i, 1.0F, BLADE[i][1], 1.0F);
		}
		arm.addOrReplaceChild("axe", axe, PartPose.ZERO);
		// écharpe violette autour du cou et ses deux pans
		PartDefinition body = root.getChild("body");
		body.addOrReplaceChild("scarf", CubeListBuilder.create()
				.texOffs(0, 92).addBox(-4.5F, -12.6F, -2.5F, 9.0F, 2.0F, 5.0F, new CubeDeformation(0.1F)), PartPose.ZERO);
		body.addOrReplaceChild("scarf_right", CubeListBuilder.create()
				.texOffs(30, 92).addBox(-1.0F, 0.0F, -0.5F, 2.0F, 9.0F, 1.0F),
				PartPose.offsetAndRotation(-2.3F, -11.2F, -2.7F, 0.0F, 0.0F, 0.08F));
		body.addOrReplaceChild("scarf_left", CubeListBuilder.create()
				.texOffs(30, 92).addBox(-1.0F, 0.0F, -0.5F, 2.0F, 9.0F, 1.0F),
				PartPose.offsetAndRotation(2.3F, -11.2F, -2.7F, 0.0F, 0.0F, -0.08F));
		return LayerDefinition.create(mesh, SkinMesh.EXTRAS_SIZE, SkinMesh.EXTRAS_SIZE);
	}
}
