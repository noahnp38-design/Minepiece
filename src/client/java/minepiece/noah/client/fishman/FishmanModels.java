package minepiece.noah.client.fishman;

import java.util.ArrayList;
import java.util.List;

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
 * Géométrie de l'Homme-Poisson requin. Coordonnées du modèle du joueur (y vers le bas, avant = -z, dos = +z) ; les parties
 * racines portent les noms du modèle du joueur (head, body, right_arm...) : leur pose est recopiée à chaque image,
 * donc tout suit les animations vanilla (marche, course, attaque, nage, accroupi) et celles du mod.
 *
 * Texture : textures/entity/fishman/shark.png, déclarée 64 x 64 mais peinte en 256 x 256 (4 pixels par unité).
 * UV et formules des colonnes d'ailerons : IDENTIQUES à tools/MakeFishman.java (qui peint la texture).
 *
 * - head : AUCUN cube (le visage et la tête restent ceux du skin du joueur) ; 4 branchies de chaque côté : un plan de relief
 *   translucide (bord avant éclairé, lèvre arrière ombrée) + une fente sombre par branchie, qui s élargit sous l eau ;
 * - body : aileron dorsal falciforme (10 colonnes de 0,5, plus fin vers la pointe) entre les omoplates ;
 * - bras : couche raciale de l'avant-bras et de la main (gonflée de 0,1 : par-dessus la couche de base du skin, sous les
 *   manches de la seconde couche) + petite nageoire à l'arrière de l'avant-bras ; variantes bras larges / fins.
 */
public final class FishmanModels {
	public static final int TEX_W = 64;
	public static final int TEX_H = 64;

	public static final ModelLayerLocation SHARK_WIDE = new ModelLayerLocation(MinePiece.id("fishman_shark"), "wide");
	public static final ModelLayerLocation SHARK_SLIM = new ModelLayerLocation(MinePiece.id("fishman_shark"), "slim");

	/** Centre (z) de chaque fente de branchie, de l oreille vers la nuque — identique à MakeFishman.GILLS. */
	static final float[] GILL_Z = {0.0F, 1.0F, 2.0F, 3.0F};
	/** Zone des branchies sur le côté de la tête (y) — identique à MakeFishman.GILL_TOP / GILL_H. */
	static final float GILL_TOP = -3.875F;
	static final float GILL_H = 3.25F;
	/** Distance des branchies au centre de la tête : juste au-dessus de la couche « chapeau » du skin (4,5). */
	static final float GILL_X = 4.52F;
	/** Gonflement de la couche raciale des bras : au-dessus de la peau (0), sous les manches du skin (0,25). */
	static final float ARM_INFLATE = 0.1F;
	/** Orientation des nageoires d'avant-bras : vers l'arrière, écartées du corps. */
	static final float ARM_FIN_YAW = 0.45F;

	private FishmanModels() {}

	public static void register() {
		ModelLayerRegistry.registerModelLayer(SHARK_WIDE, () -> shark(false));
		ModelLayerRegistry.registerModelLayer(SHARK_SLIM, () -> shark(true));
	}

	static float q(double v) {
		return Math.round(v * 4.0) / 4.0F;
	}

	/** Colonnes de l'aileron dorsal {i, z0, z1, haut, bas, épaisseur} (coordonnées du torse). Voir MakeFishman.dorsal(). */
	static List<float[]> dorsal() {
		List<float[]> l = new ArrayList<>();
		for (int i = 0; i < 10; i++) {
			float z0 = i == 0 ? 1.5F : 2.0F + 0.5F * i;
			float z1 = 2.5F + 0.5F * i;
			double t = (z1 - 2.0) / 5.0 - 0.05;
			float lead = q(1.0 + 5.4 * Math.pow(t, 1.5));
			float trail = q(7.0 - 0.1 * t - 4.0 * t * (1.0 - t) * Math.sin(Math.PI * t));
			if (trail - lead < 0.5F) {
				trail = lead + 0.5F;
			}
			float th = t < 0.55 ? 1.0F : t < 0.8 ? 0.75F : 0.5F;
			l.add(new float[] {i, z0, z1, lead, trail, th});
		}
		return l;
	}

	/** Colonnes de la nageoire d'avant-bras {i, z0, z1, haut, bas} (coordonnées du bras). Voir MakeFishman.armFin(). */
	static List<float[]> armFin() {
		List<float[]> l = new ArrayList<>();
		for (int i = 0; i < 5; i++) {
			float z0 = i == 0 ? 1.5F : 1.75F + 0.5F * i;
			float z1 = 2.25F + 0.5F * i;
			double t = (z1 - 2.0) / 2.25 - 0.05;
			float hi = q(8.5 - 4.4 * Math.pow(t, 1.25));
			float lo = q(4.25 - 0.9 * t + 1.6 * t * (1.0 - t) * Math.sin(Math.PI * t));
			if (hi - lo < 0.5F) {
				hi = lo + 0.5F;
			}
			l.add(new float[] {i, z0, z1, lo, hi});
		}
		return l;
	}

	private static LayerDefinition shark(boolean slim) {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();

		// ---------------- tête : le visage reste celui du skin ; seulement des branchies sur les côtés
		// (juste au-dessus de la couche « chapeau » du skin, à 4,5 : visibles même sur des cheveux ou une capuche)
		PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.ZERO);
		head.addOrReplaceChild("gills_r", CubeListBuilder.create().texOffs(32, 0)
				.addBox(0.0F, GILL_TOP, -0.5F, 0.0F, GILL_H, 4.0F), PartPose.offset(-GILL_X, 0.0F, 0.0F));
		head.addOrReplaceChild("gills_l", CubeListBuilder.create().texOffs(40, 0)
				.addBox(0.0F, GILL_TOP, -0.5F, 0.0F, GILL_H, 4.0F), PartPose.offset(GILL_X, 0.0F, 0.0F));
		for (int i = 0; i < GILL_Z.length; i++) {
			// fente : pivot en son centre, elle s élargit sous l eau (la branchie respire)
			head.addOrReplaceChild("slit_r" + i, CubeListBuilder.create().texOffs(48, 0)
					.addBox(0.0F, -1.5F, -0.25F, 0.0F, 3.0F, 0.5F), PartPose.offset(-GILL_X - 0.01F, -2.25F, GILL_Z[i]));
			head.addOrReplaceChild("slit_l" + i, CubeListBuilder.create().texOffs(50, 0)
					.addBox(0.0F, -1.5F, -0.25F, 0.0F, 3.0F, 0.5F), PartPose.offset(GILL_X + 0.01F, -2.25F, GILL_Z[i]));
		}

		// ---------------- torse : aileron dorsal (pivot en haut de sa racine, pour l'onduler sous l'eau)
		PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create(), PartPose.ZERO);
		CubeListBuilder fin = CubeListBuilder.create();
		for (float[] c : dorsal()) {
			float th = c[5];
			fin.texOffs(4 * (int) c[0], 32).addBox(-th / 2.0F, c[3] - 1.0F, c[1] - 2.0F, th, c[4] - c[3], c[2] - c[1]);
		}
		body.addOrReplaceChild("dorsal", fin, PartPose.offset(0.0F, 1.0F, 2.0F));

		// ---------------- bras : couche raciale + nageoire
		CubeDeformation g = new CubeDeformation(ARM_INFLATE);
		float w = slim ? 3.0F : 4.0F;
		PartDefinition rightArm = root.addOrReplaceChild("right_arm",
				CubeListBuilder.create().texOffs(slim ? 32 : 0, 16).addBox(slim ? -2.0F : -3.0F, -2.0F, -2.0F, w, 12.0F, 4.0F, g),
				PartPose.offset(-5.0F, slim ? 2.5F : 2.0F, 0.0F));
		PartDefinition leftArm = root.addOrReplaceChild("left_arm",
				CubeListBuilder.create().texOffs(slim ? 48 : 16, 16).addBox(-1.0F, -2.0F, -2.0F, w, 12.0F, 4.0F, g),
				PartPose.offset(5.0F, slim ? 2.5F : 2.0F, 0.0F));
		float outerR = slim ? -2.0F : -3.0F;
		float outerL = slim ? 2.0F : 3.0F;
		rightArm.addOrReplaceChild("fin", armFinCubes(),
				PartPose.offsetAndRotation(outerR + 0.5F, 0.0F, 2.0F, 0.0F, -ARM_FIN_YAW, 0.0F));
		leftArm.addOrReplaceChild("fin", armFinCubes(),
				PartPose.offsetAndRotation(outerL - 0.5F, 0.0F, 2.0F, 0.0F, ARM_FIN_YAW, 0.0F));

		root.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, 12.0F, 0.0F));
		root.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, 12.0F, 0.0F));
		return LayerDefinition.create(mesh, TEX_W, TEX_H);
	}

	private static CubeListBuilder armFinCubes() {
		CubeListBuilder b = CubeListBuilder.create();
		for (float[] c : armFin()) {
			b.texOffs(3 * (int) c[0], 40).addBox(-0.25F, c[3], c[1] - 2.0F, 0.5F, c[4] - c[3], c[2] - c[1]);
		}
		return b;
	}
}
