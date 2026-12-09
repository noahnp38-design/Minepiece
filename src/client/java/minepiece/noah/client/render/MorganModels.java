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
 * Capitaine Morgan « Main-Hache » d'après sa tenue de combat dans l'anime : skin Minecraft 64 x 64 standard (SkinMesh)
 * + accessoires 3D (morgan_extras.png, 128 x 128), sans manteau ni cape : visage et brosse de cheveux à double
 * résolution (rides, sourcils froncés ; frange dentelée, mèches en pointe), prothèse de mâchoire en métal crénelée (bouche en mouette gravée, « MÖWE », charnières, et de chaque côté
 * une attache qui remonte le long de la joue jusqu'à un boulon vissé devant l'oreille),
 * main-hache (manchon noir riveté, manche en bois qui dépasse, lame noire puis acier strié, tranchant festonné) au bout
 * d'un bras droit articulé au coude (il la porte sur l'épaule), bouts des bottes, bras musclés. Textures : tools/MakeSkins.java.
 */
public final class MorganModels {
	public static final ModelLayerLocation MORGAN = new ModelLayerLocation(MinePiece.id("morgan"), "main");
	public static final ModelLayerLocation MORGAN_EXTRAS = new ModelLayerLocation(MinePiece.id("morgan"), "extras");
	/** Lame : pour chaque colonne (de l'arrière du bras vers le tranchant) le haut et la hauteur (repère du bras). */
	public static final int[][] BLADE = {{5, 6}, {4, 8}, {3, 10}, {2, 12}, {1, 14}, {0, 16}, {0, 16}, {1, 14}};

	private MorganModels() {}

	public static void register() {
		ModelLayerRegistry.registerModelLayer(MORGAN, MorganModels::create);
		ModelLayerRegistry.registerModelLayer(MORGAN_EXTRAS, MorganModels::createExtras);
	}

	public static LayerDefinition create() {
		// bras droit coupé au coude (bras + avant-bras de 6 pixels, mêmes UV que le bras du skin) pour porter la hache
		// sur l'épaule
		MeshDefinition mesh = SkinMesh.create();
		CubeDeformation outer = new CubeDeformation(0.25F);
		PartDefinition arm = mesh.getRoot().addOrReplaceChild("right_arm", CubeListBuilder.create()
				.texOffs(40, 16).addBox(-3.0F, -2.0F, -2.0F, 4.0F, 6.0F, 4.0F)
				.texOffs(40, 32).addBox(-3.0F, -2.0F, -2.0F, 4.0F, 6.0F, 4.0F, outer), PartPose.offset(-5.0F, 2.0F, 0.0F));
		arm.addOrReplaceChild("forearm", CubeListBuilder.create()
				.texOffs(40, 22).addBox(-3.0F, 0.0F, -2.0F, 4.0F, 6.0F, 4.0F)
				.texOffs(40, 38).addBox(-3.0F, 0.0F, -2.0F, 4.0F, 6.0F, 4.0F, outer), PartPose.offset(0.0F, 4.0F, 0.0F));
		return LayerDefinition.create(mesh, 64, 64);
	}

	public static LayerDefinition createExtras() {
		// squelette seul : les pièces de cape restent vides (SkinMesh.Model les attend), Morgan n'a plus de manteau
		MeshDefinition mesh = SkinMesh.skeleton();
		SkinMesh.muscles(mesh, 40, 92, -1, -1);
		PartDefinition root = mesh.getRoot();
		PartDefinition head = root.getChild("head");
		// visage à double résolution : une plaque sans épaisseur (16 x 9 demi-pixels) juste devant la face de la tête,
		// du front jusqu'aux dents (le bas disparaît derrière la mâchoire, les dents restent visibles entre les créneaux)
		head.addOrReplaceChild("face", CubeListBuilder.create()
				.texOffs(0, 0).addBox(-8.0F, 0.0F, 0.0F, 16.0F, 9.0F, 0.0F),
				PartPose.offset(0.0F, -7.0F, -4.06F).withScale(0.5F));
		// cheveux en brosse à double résolution : une calotte un peu plus large que le crâne (dessus plat, frange et
		// côtés au bord dentelé, stries de mèches), hérissée de petites mèches en pointe (cubes tournés à 45°) le long
		// des bords et sur le dessus, pour la silhouette en épis de l'anime
		PartDefinition hair = head.addOrReplaceChild("hair", CubeListBuilder.create()
				.texOffs(44, 0).addBox(-8.5F, 0.0F, -8.5F, 17.0F, 5.0F, 17.0F),
				PartPose.offset(0.0F, -8.75F, 0.0F).withScale(0.5F));
		float q = (float) Math.PI / 4.0F;
		int n = 0;
		for (float x : new float[] {-6.0F, -3.0F, 0.0F, 3.0F, 6.0F}) spike(hair, n++, x, 0.2F, -7.3F, 0.0F, 0.0F, q);
		for (float x : new float[] {-6.0F, -2.0F, 2.0F, 6.0F}) spike(hair, n++, x, 0.2F, 7.3F, 0.0F, 0.0F, q);
		for (float z : new float[] {-5.5F, -1.5F, 2.5F, 6.0F}) {
			spike(hair, n++, -7.3F, 0.2F, z, q, 0.0F, 0.0F);
			spike(hair, n++, 7.3F, 0.2F, z, q, 0.0F, 0.0F);
		}
		for (float[] p : new float[][] {{-3.5F, -3.0F}, {3.0F, -2.0F}, {-1.0F, 2.5F}, {4.0F, 4.0F}, {-4.5F, 5.0F}}) {
			spike(hair, n++, p[0], 0.4F, p[1], q, q, 0.0F);
		}
		// prothèse de mâchoire en métal (comme dans l'anime) : une fine plaque plaquée sur le bas du visage, bord
		// supérieur crénelé, bouche gravée ; charnières et boulons sur les côtés, vers les oreilles. La pièce est
		// réduite de moitié (cubes en demi-unités) pour avoir deux fois plus de pixels sur cette petite surface.
		PartDefinition jaw = head.addOrReplaceChild("jaw", CubeListBuilder.create()
				.texOffs(0, 60).addBox(-8.5F, 0.0F, -1.0F, 17.0F, 9.0F, 1.0F)
				.texOffs(40, 60).addBox(-9.6F, -1.0F, -0.6F, 1.0F, 10.0F, 2.0F)
				.texOffs(40, 60).addBox(8.6F, -1.0F, -0.6F, 1.0F, 10.0F, 2.0F)
				.texOffs(48, 60).addBox(-10.0F, -0.2F, -0.2F, 2.0F, 2.0F, 2.0F)
				.texOffs(48, 60).addBox(8.0F, -0.2F, -0.2F, 2.0F, 2.0F, 2.0F),
				PartPose.offset(0.0F, -3.4F, -4.02F).withScale(0.5F));
		// attaches de la prothèse (comme dans l'anime) : de chaque côté, une barre d'acier part du flanc de la mâchoire,
		// remonte en biais le long de la joue et se visse devant l'oreille par un gros boulon rond
		for (int side = -1; side <= 1; side += 2) {
			boolean right = side < 0;
			PartDefinition bracket = jaw.addOrReplaceChild(right ? "bracket_right" : "bracket_left", CubeListBuilder.create()
					.texOffs(0, 12).addBox(right ? -1.0F : 0.0F, -6.0F, -1.0F, 1.0F, 6.0F, 2.0F),
					PartPose.offsetAndRotation(side * 8.1F, 4.0F, 0.8F, -0.56F, 0.0F, 0.0F));
			bracket.addOrReplaceChild("pivot", CubeListBuilder.create()
					.texOffs(8, 12).addBox(right ? -1.8F : -0.2F, -1.5F, -1.5F, 2.0F, 3.0F, 3.0F),
					PartPose.offset(0.0F, -5.5F, 0.0F));
		}
		// main-hache au bout de l'avant-bras (articulé au coude, comme le skin), centrée sur son axe pour pouvoir tourner
		// autour : manchon riveté, manche en bois qui dépasse en pointe, collet, lame (colonnes de hauteur croissante
		// jusqu'au tranchant)
		PartDefinition forearm = root.getChild("right_arm").addOrReplaceChild("forearm", CubeListBuilder.create(),
				PartPose.offset(0.0F, 4.0F, 0.0F));
		CubeListBuilder axe = CubeListBuilder.create()
				.texOffs(0, 72).addBox(-2.5F, 1.0F, -2.5F, 5.0F, 6.0F, 5.0F)
				.texOffs(0, 24).addBox(-1.5F, 7.0F, -1.5F, 3.0F, 4.0F, 3.0F)
				.texOffs(16, 24).addBox(-1.0F, 11.0F, -1.0F, 2.0F, 2.0F, 2.0F)
				.texOffs(24, 72).addBox(-1.0F, 2.0F, 2.5F, 2.0F, 4.0F, 4.0F, new CubeDeformation(-0.25F, 0.0F, 0.0F));
		for (int i = 0; i < BLADE.length; i++) {
			axe.texOffs(40 + 4 * i, 72).addBox(-0.5F, BLADE[i][0] - 4.0F, 6.5F + i, 1.0F, BLADE[i][1], 1.0F);
		}
		forearm.addOrReplaceChild("axe", axe, PartPose.offset(-1.0F, 0.0F, 0.0F));
		// bouts des bottes : une coque qui dépasse devant chaque pied (bottes massives comme dans l'anime)
		for (String leg : new String[] {"right_leg", "left_leg"}) {
			root.getChild(leg).addOrReplaceChild("toe", CubeListBuilder.create()
					.texOffs(32, 24).addBox(-2.0F, 10.0F, -3.0F, 4.0F, 2.0F, 1.0F, new CubeDeformation(0.05F)), PartPose.ZERO);
		}
		return LayerDefinition.create(mesh, SkinMesh.EXTRAS_SIZE, SkinMesh.EXTRAS_SIZE);
	}

	/** Une mèche en pointe (cube d'un pixel tourné à 45°) à moitié enfoncée dans la calotte. */
	private static void spike(PartDefinition hair, int i, float x, float y, float z, float xRot, float yRot, float zRot) {
		hair.addOrReplaceChild("spike_" + i, CubeListBuilder.create().texOffs(112, 0).addBox(-1.0F, -1.0F, -1.0F, 2.0F, 2.0F, 2.0F),
				PartPose.offsetAndRotation(x, y, z, xRot, yRot, zRot));
	}
}
