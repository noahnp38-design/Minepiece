package minepiece.noah.client.mink;

import minepiece.noah.MinePiece;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

/**
 * Attributs de lapin des Minks, en blocs « à la Minecraft ». Coordonnées du modèle du joueur (y vers le bas, avant = -z) ;
 * les parties racines portent les noms du modèle du joueur : leur pose est recopiée à chaque image (les oreilles suivent
 * la tête, la queue suit le torse, dans toutes les animations).
 *
 * - oreilles : 3 segments de plus en plus fins (base 2,5 x 4, milieu 2 x 3,5, pointe 1,25 x 1,5 : 9 de haut, un peu
 *   plus que la tête), plantées sur le dessus de la tête (la base s'enfonce dans la couche « chapeau » du skin),
 *   légèrement écartées ; l'oreille gauche se plie à mi-hauteur, comme une vraie oreille de lapin ;
 * - queue : pompon d'environ 4,5 de diamètre au bas du dos (noyau + 3 croix qui arrondissent la boule).
 *
 * Texture : textures/entity/mink/rabbit.png (64 x 64 déclarés, peinte en 256 x 256 par tools/MakeMink.java : UV et
 * tailles IDENTIQUES).
 */
public final class MinkModels {
	public static final ModelLayerLocation RABBIT = new ModelLayerLocation(MinePiece.id("mink_rabbit"), "main");

	/** Inclinaison des oreilles vers l'extérieur, et pli de l'oreille gauche à mi-hauteur. */
	static final float EAR_SPREAD = 0.18F;
	static final float EAR_FOLD_X = -0.2F;
	static final float EAR_FOLD_Z = 0.45F;

	private MinkModels() {}

	public static void register() {
		ModelLayerRegistry.registerModelLayer(RABBIT, MinkModels::rabbit);
	}

	private static LayerDefinition rabbit() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();

		PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.ZERO);
		ear(head, "ear_r", -2.25F, -EAR_SPREAD, 0.0F, 0.0F);
		ear(head, "ear_l", 2.25F, EAR_SPREAD, EAR_FOLD_X, EAR_FOLD_Z);

		PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create(), PartPose.ZERO);
		body.addOrReplaceChild("tail", CubeListBuilder.create()
				.texOffs(0, 8).addBox(-1.75F, -1.75F, 0.0F, 3.5F, 3.5F, 3.5F)
				.texOffs(16, 8).addBox(-2.25F, -1.25F, 0.5F, 4.5F, 2.5F, 2.5F)
				.texOffs(32, 8).addBox(-1.25F, -2.25F, 0.5F, 2.5F, 4.5F, 2.5F)
				.texOffs(0, 16).addBox(-1.25F, -1.25F, -0.375F, 2.5F, 2.5F, 4.25F),
				PartPose.offset(0.0F, 10.5F, 1.75F));

		root.addOrReplaceChild("right_arm", CubeListBuilder.create(), PartPose.offset(-5.0F, 2.0F, 0.0F));
		root.addOrReplaceChild("left_arm", CubeListBuilder.create(), PartPose.offset(5.0F, 2.0F, 0.0F));
		root.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, 12.0F, 0.0F));
		root.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, 12.0F, 0.0F));
		return LayerDefinition.create(mesh, 64, 64);
	}

	/** Oreille plantée en (x, -8) sur la tête ; spread : inclinaison vers l'extérieur ; fold : pli du segment du milieu. */
	private static void ear(PartDefinition head, String name, float x, float spread, float foldX, float foldZ) {
		PartDefinition base = head.addOrReplaceChild(name,
				CubeListBuilder.create().texOffs(0, 0).addBox(-1.25F, -4.0F, -0.5F, 2.5F, 4.0F, 1.0F),
				PartPose.offsetAndRotation(x, -7.75F, 0.25F, -0.08F, 0.0F, spread));
		PartDefinition mid = base.addOrReplaceChild(name + "_mid",
				CubeListBuilder.create().texOffs(8, 0).addBox(-1.0F, -3.5F, -0.5F, 2.0F, 3.5F, 1.0F),
				PartPose.offsetAndRotation(0.0F, -4.0F, 0.0F, -0.05F + foldX, 0.0F, foldZ));
		mid.addOrReplaceChild(name + "_tip",
				CubeListBuilder.create().texOffs(16, 0).addBox(-0.625F, -1.5F, -0.5F, 1.25F, 1.5F, 1.0F),
				PartPose.offset(0.0F, -3.5F, 0.0F));
	}
}
