package minepiece.noah.client.render;

import java.util.function.Supplier;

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
 * Géométrie des PNJ d'East Blue (NpcEntity) : skin Minecraft 64 x 64 standard (SkinMesh) + accessoires 3D
 * (&lt;nom&gt;_extras.png, 128 x 128). Les UV sont repris à l'identique par tools/MakeNpcSkins.java.
 * Les armes sont tenues dans la main droite : en repère du bras droit, le poing est vers y = 9,5 et l'arme part
 * vers l'avant (-z).
 */
public final class NpcModels {
	/** Échelle de Baggy (aussi utilisée par BuggyEntity pour régler la portée de ses membres volants). */
	public static final float BUGGY_SCALE = minepiece.noah.boss.buggy.BuggyEntity.SCALE;

	/** Comment le personnage se bat (voir NpcRenderer.Model). */
	public enum Style { CHOP, THRUST, SLASH, PUNCH, NONE }

	/**
	 * Apparence d'un PNJ : nom (textures et couches), échelle du rendu, rayon de l'ombre, style de combat,
	 * amplitude des pas, bras droit porté en avant (tient l'arme), bouclier au bras gauche.
	 */
	public record Look(String name, float scale, float shadow, Style style, float legAmp, float hold, boolean shield,
			Supplier<LayerDefinition> extras) {
		public ModelLayerLocation main() {
			return new ModelLayerLocation(MinePiece.id(this.name), "main");
		}

		public ModelLayerLocation extrasLayer() {
			return new ModelLayerLocation(MinePiece.id(this.name), "extras");
		}
	}

	public static final Look ALVIDA = new Look("alvida", 1.15F, 0.7F, Style.CHOP, 0.7F, 0.35F, false, NpcModels::alvida);
	public static final Look ARLONG = new Look("arlong", 1.3F, 0.7F, Style.PUNCH, 0.9F, 0.0F, false, NpcModels::arlong);
	public static final Look KRIEG = new Look("krieg", 1.3F, 0.9F, Style.PUNCH, 0.7F, 0.0F, false, NpcModels::krieg);
	public static final Look SMOKER = new Look("smoker", 1.12F, 0.6F, Style.PUNCH, 0.9F, 0.0F, false, NpcModels::smoker);
	public static final Look TASHIGI = new Look("tashigi", 0.95F, 0.5F, Style.SLASH, 0.9F, 0.35F, false, NpcModels::tashigi);
	public static final Look MAKINO = new Look("makino", 0.95F, 0.5F, Style.NONE, 0.35F, 0.0F, false, NpcModels::makino);
	public static final Look BUGGY = new Look("buggy", BUGGY_SCALE, 0.55F, Style.THRUST, 0.8F, 0.3F, false, NpcModels::buggy);
	public static final Look[] ALL = {ALVIDA, ARLONG, KRIEG, SMOKER, TASHIGI, MAKINO, BUGGY};

	private NpcModels() {}

	public static void register() {
		for (Look l : ALL) {
			ModelLayerRegistry.registerModelLayer(l.main(), () -> LayerDefinition.create(SkinMesh.create(), 64, 64));
			ModelLayerRegistry.registerModelLayer(l.extrasLayer(), l.extras()::get);
		}
	}

	private static LayerDefinition done(MeshDefinition mesh) {
		return LayerDefinition.create(mesh, SkinMesh.EXTRAS_SIZE, SkinMesh.EXTRAS_SIZE);
	}

	// ------------------------------------------------------------------ Alvida
	/**
	 * Manteau bleu doublé de rouge en cape, chapeau de cowboy blanc (bord relevé sur les côtés, ruban, rose rouge,
	 * plume), boucles noires, gros ventre en chemise rayée, foulard rouge, massue de fer à pointes.
	 */
	static LayerDefinition alvida() {
		MeshDefinition mesh = SkinMesh.skeleton();
		SkinMesh.coat(mesh, new SkinMesh.Coat(18, 12, 10, 9, 12, 5, 0.3F));
		PartDefinition root = mesh.getRoot();
		PartDefinition head = root.getChild("head");
		PartDefinition hat = head.addOrReplaceChild("hat", CubeListBuilder.create()
				.texOffs(0, 60).addBox(-7.0F, -9.6F, -6.0F, 14.0F, 1.0F, 12.0F)
				.texOffs(56, 60).addBox(-8.0F, -11.6F, -5.0F, 1.0F, 2.0F, 10.0F)
				.texOffs(56, 60).addBox(7.0F, -11.6F, -5.0F, 1.0F, 2.0F, 10.0F)
				.texOffs(80, 60).addBox(-4.0F, -13.6F, -4.0F, 8.0F, 4.0F, 8.0F)
				.texOffs(0, 74).addBox(-4.0F, -10.6F, -4.0F, 8.0F, 1.0F, 8.0F, new CubeDeformation(0.15F))
				.texOffs(34, 74).addBox(2.2F, -12.6F, -5.2F, 3.0F, 3.0F, 2.0F), PartPose.ZERO);
		hat.addOrReplaceChild("feather", CubeListBuilder.create()
				.texOffs(46, 74).addBox(-0.5F, -5.0F, -1.5F, 1.0F, 5.0F, 3.0F),
				PartPose.offsetAndRotation(4.2F, -12.5F, -1.5F, -0.5F, 0.0F, 0.3F));
		head.addOrReplaceChild("curls", CubeListBuilder.create()
				.texOffs(56, 74).addBox(-5.4F, -6.0F, -1.0F, 2.0F, 6.0F, 2.0F)
				.texOffs(56, 74).addBox(3.4F, -6.0F, -1.0F, 2.0F, 6.0F, 2.0F)
				.texOffs(66, 74).addBox(-4.0F, -7.0F, 4.2F, 8.0F, 6.0F, 2.0F), PartPose.ZERO);
		PartDefinition body = root.getChild("body");
		body.addOrReplaceChild("belly", CubeListBuilder.create()
				.texOffs(0, 86).addBox(-4.5F, -8.5F, -4.6F, 9.0F, 7.0F, 3.0F), PartPose.ZERO);
		body.addOrReplaceChild("scarf", CubeListBuilder.create()
				.texOffs(26, 86).addBox(-2.0F, -12.0F, -2.9F, 4.0F, 2.0F, 1.0F)
				.texOffs(38, 86).addBox(-1.9F, -10.2F, -3.0F, 2.0F, 3.0F, 1.0F)
				.texOffs(38, 86).addBox(0.1F, -10.4F, -2.95F, 2.0F, 3.0F, 1.0F), PartPose.ZERO);
		// massue : manche, boule de fer et ses pointes
		CubeListBuilder mace = CubeListBuilder.create()
				.texOffs(0, 100).addBox(-2.0F, 8.5F, -11.0F, 2.0F, 2.0F, 10.0F, new CubeDeformation(-0.3F))
				.texOffs(26, 100).addBox(-3.0F, 7.5F, -15.0F, 4.0F, 4.0F, 4.0F);
		float[][] spikes = {{-1.5F, 6.5F, -13.5F}, {-1.5F, 11.5F, -13.5F}, {-4.0F, 9.0F, -13.5F}, {1.0F, 9.0F, -13.5F},
				{-1.5F, 9.0F, -16.0F}, {-3.5F, 7.0F, -15.5F}, {0.5F, 7.0F, -15.5F}, {-3.5F, 11.0F, -15.5F}, {0.5F, 11.0F, -15.5F}};
		for (float[] p : spikes) mace.texOffs(44, 100).addBox(p[0], p[1], p[2], 1.0F, 1.0F, 1.0F, new CubeDeformation(-0.1F));
		root.getChild("right_arm").addOrReplaceChild("weapon", mace, PartPose.ZERO);
		return done(mesh);
	}

	// ------------------------------------------------------------------ Arlong
	/** Nez en scie (lame plate comme un poisson-scie) : colonnes (demi-unités) de la base à la pointe, largeur et épaisseur. */
	public static final int[] ARLONG_NOSE_W = {4, 4, 3, 3, 3, 2, 2, 1, 1}, ARLONG_NOSE_T = {3, 3, 2, 2, 2, 2, 1, 1, 1};
	/** Aileron sur le haut de la tête : hauteur des colonnes (demi-unités), de l'avant vers l'arrière. */
	public static final int[] ARLONG_FIN_H = {4, 6, 8, 9, 10, 8};

	/**
	 * Arlong, sans arme (il se bat au poing) : long nez de requin en scie (lame plate et large, dents sur les deux bords,
	 * pointée droit devant, un peu relevée ; arête qui remonte sur le front), bonnet marron à bandeau de fourrure,
	 * aileron qui sort de l'arrière de la crinière, grande crinière noire en mèches, sourire de requin collé au visage,
	 * chemise hawaïenne ample (col, pans, dos, manches), ceinture violette nouée et son pan, bracelet d'or, chevillères
	 * à franges de paille, semelles de sandales, musculature.
	 * Le nez, l'aileron et le sourire sont à demi-échelle (deux fois plus de pixels).
	 */
	static LayerDefinition arlong() {
		MeshDefinition mesh = SkinMesh.skeleton();
		SkinMesh.muscles(mesh, 20, 96, -1, -1);
		PartDefinition root = mesh.getRoot();
		PartDefinition head = root.getChild("head");
		// nez : lame plate qui s'affine vers la pointe, dents de scie sur les bords gauche et droit
		CubeListBuilder nose = CubeListBuilder.create();
		for (int i = 0; i < ARLONG_NOSE_W.length; i++) {
			float w = ARLONG_NOSE_W[i], t = ARLONG_NOSE_T[i];
			nose.texOffs(0, 60).addBox(-w / 2.0F, -t / 2.0F, -2.0F * (i + 1), w, t, 2.0F);
			if (i >= 1 && i <= 7) {
				nose.texOffs(0, 66).addBox(-w / 2.0F - 1.0F, -0.5F, -2.0F * (i + 1), 1.0F, 1.0F, 1.0F);
				nose.texOffs(0, 66).addBox(w / 2.0F, -0.5F, -2.0F * (i + 1), 1.0F, 1.0F, 1.0F);
			}
		}
		head.addOrReplaceChild("nose", nose, PartPose.offsetAndRotation(0.0F, -4.3F, -4.0F, -0.06F, 0.0F, 0.0F).withScale(0.5F));
		head.addOrReplaceChild("nose_ridge", CubeListBuilder.create()
				.texOffs(6, 66).addBox(-0.5F, -7.5F, -4.85F, 1.0F, 3.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, -0.25F)), PartPose.ZERO);
		// sourire de requin : plaque fine à dents triangulaires
		head.addOrReplaceChild("grin", CubeListBuilder.create()
				.texOffs(0, 74).addBox(-8.0F, 0.0F, -1.0F, 16.0F, 5.0F, 1.0F),
				PartPose.offset(0.0F, -3.0F, -4.02F).withScale(0.5F));
		// bonnet et bandeau de fourrure
		head.addOrReplaceChild("cap", CubeListBuilder.create()
				.texOffs(30, 60).addBox(-4.0F, -9.0F, -4.0F, 8.0F, 2.0F, 8.0F, new CubeDeformation(0.6F))
				.texOffs(64, 60).addBox(-4.0F, -7.0F, -4.0F, 8.0F, 1.0F, 8.0F, new CubeDeformation(0.85F, 0.6F, 0.85F)), PartPose.ZERO);
		// aileron : colonnes de plus en plus hautes vers l'arrière, pointe rabattue
		CubeListBuilder fin = CubeListBuilder.create();
		for (int i = 0; i < ARLONG_FIN_H.length; i++) {
			fin.texOffs(20, 60).addBox(-1.0F, -ARLONG_FIN_H[i], 2.0F * i, 2.0F, ARLONG_FIN_H[i], 2.0F);
		}
		head.addOrReplaceChild("fin", fin, PartPose.offsetAndRotation(0.0F, -6.5F, 3.4F, -0.75F, 0.0F, 0.0F).withScale(0.5F));
		// crinière : masse derrière la tête, touffes derrière les oreilles, mèches en pointes vers le bas et l'arrière
		PartDefinition mane = head.addOrReplaceChild("mane", CubeListBuilder.create()
				.texOffs(36, 72).addBox(-5.0F, -7.0F, 3.4F, 10.0F, 9.0F, 3.0F)
				.texOffs(74, 72).addBox(-5.6F, -6.5F, 0.0F, 2.0F, 7.0F, 4.0F)
				.texOffs(74, 72).addBox(3.6F, -6.5F, 0.0F, 2.0F, 7.0F, 4.0F), PartPose.ZERO);
		float[] xs = {-4.5F, -2.2F, 0.0F, 2.2F, 4.5F}, zr = {0.5F, 0.2F, 0.0F, -0.2F, -0.5F};
		for (int i = 0; i < 5; i++) {
			mane.addOrReplaceChild("lock" + i, CubeListBuilder.create().texOffs(64, 72).addBox(-1.0F, 0.0F, -1.0F, 2.0F, 6.0F, 2.0F),
					PartPose.offsetAndRotation(xs[i], 1.0F, 4.8F, 0.45F, 0.0F, zr[i]));
		}
		for (int i = 0; i < 3; i++) {
			mane.addOrReplaceChild("spike" + i, CubeListBuilder.create().texOffs(64, 72).addBox(-1.0F, 0.0F, -1.0F, 2.0F, 6.0F, 2.0F),
					PartPose.offsetAndRotation(-3.0F + 3.0F * i, -6.0F, 5.4F, 1.9F, 0.0F, (1 - i) * 0.35F));
		}
		PartDefinition body = root.getChild("body");
		// pectoraux (le gauche porte le tatouage des Arlong Pirates)
		CubeDeformation flat = new CubeDeformation(0.0F, 0.0F, -0.3F);
		body.addOrReplaceChild("pecs", CubeListBuilder.create()
				.texOffs(46, 96).addBox(-4.0F, -11.6F, -2.95F, 4.0F, 3.0F, 1.0F, flat)
				.texOffs(58, 96).addBox(0.0F, -11.6F, -2.95F, 4.0F, 3.0F, 1.0F, flat), PartPose.ZERO);
		// chemise ouverte : col rabattu, pans avant écartés, dos ample
		CubeDeformation thin = new CubeDeformation(0.0F, 0.0F, -0.25F);
		body.addOrReplaceChild("shirt_right", CubeListBuilder.create()
				.texOffs(96, 72).addBox(-1.5F, 0.0F, -0.5F, 3.0F, 9.0F, 1.0F, thin),
				PartPose.offsetAndRotation(-2.9F, -12.0F, -2.55F, -0.04F, 0.25F, 0.0F));
		body.addOrReplaceChild("shirt_left", CubeListBuilder.create().mirror()
				.texOffs(96, 72).addBox(-1.5F, 0.0F, -0.5F, 3.0F, 9.0F, 1.0F, thin),
				PartPose.offsetAndRotation(2.9F, -12.0F, -2.55F, -0.04F, -0.25F, 0.0F));
		body.addOrReplaceChild("collar_right", CubeListBuilder.create()
				.texOffs(88, 72).addBox(-3.0F, 0.0F, -0.5F, 3.0F, 5.0F, 1.0F, thin),
				PartPose.offsetAndRotation(-1.4F, -12.2F, -2.85F, 0.0F, 0.15F, 0.45F));
		body.addOrReplaceChild("collar_left", CubeListBuilder.create().mirror()
				.texOffs(88, 72).addBox(0.0F, 0.0F, -0.5F, 3.0F, 5.0F, 1.0F, thin),
				PartPose.offsetAndRotation(1.4F, -12.2F, -2.85F, 0.0F, -0.15F, -0.45F));
		body.addOrReplaceChild("shirt_back", CubeListBuilder.create()
				.texOffs(106, 72).addBox(-4.5F, 0.0F, -0.5F, 9.0F, 10.0F, 1.0F, thin),
				PartPose.offsetAndRotation(0.0F, -12.0F, 2.45F, 0.1F, 0.0F, 0.0F));
		// ceinture violette nouée sur la hanche gauche, long pan qui pend
		body.addOrReplaceChild("sash", CubeListBuilder.create()
				.texOffs(22, 84).addBox(-4.0F, -3.5F, -2.0F, 8.0F, 2.0F, 4.0F, new CubeDeformation(0.45F))
				.texOffs(48, 84).addBox(2.0F, -3.9F, -3.0F, 2.0F, 2.0F, 1.0F, new CubeDeformation(0.1F)), PartPose.ZERO);
		body.addOrReplaceChild("sash_tail", CubeListBuilder.create()
				.texOffs(56, 84).addBox(-1.0F, 0.0F, -0.5F, 2.0F, 10.0F, 1.0F),
				PartPose.offsetAndRotation(3.0F, -2.2F, -2.9F, -0.05F, 0.0F, -0.08F));
		// manches courtes amples ; bracelet d'or au poignet gauche
		PartDefinition right = root.getChild("right_arm"), left = root.getChild("left_arm");
		CubeDeformation loose = new CubeDeformation(0.2F);
		right.addOrReplaceChild("sleeve", CubeListBuilder.create()
				.texOffs(0, 84).addBox(-3.5F, -2.5F, -2.5F, 5.0F, 5.0F, 5.0F, loose), PartPose.ZERO);
		left.addOrReplaceChild("sleeve", CubeListBuilder.create().mirror()
				.texOffs(0, 84).addBox(-1.5F, -2.5F, -2.5F, 5.0F, 5.0F, 5.0F, loose), PartPose.ZERO);
		left.addOrReplaceChild("bracelet", CubeListBuilder.create()
				.texOffs(64, 84).addBox(-1.0F, 7.5F, -2.0F, 4.0F, 1.0F, 4.0F, new CubeDeformation(0.35F)), PartPose.ZERO);
		// chevillères dorées à franges de paille, semelles de sandales
		for (String leg : new String[] {"right_leg", "left_leg"}) {
			root.getChild(leg).addOrReplaceChild("anklet", CubeListBuilder.create()
					.texOffs(82, 84).addBox(-2.0F, 9.0F, -2.0F, 4.0F, 1.0F, 4.0F, new CubeDeformation(0.3F))
					.texOffs(100, 84).addBox(-2.0F, 10.0F, -2.0F, 4.0F, 2.0F, 4.0F, new CubeDeformation(0.55F, 0.0F, 0.55F))
					.texOffs(0, 96).addBox(-2.0F, 11.0F, -2.8F, 4.0F, 1.0F, 5.0F, new CubeDeformation(0.25F, 0.0F, 0.0F)), PartPose.ZERO);
		}
		return done(mesh);
	}

	// ------------------------------------------------------------------ Don Krieg
	/**
	 * Cape violette bordée de fourrure blanche, armure dorée (épaulières, plastron, tassette, gantelets),
	 * sans arme ni bouclier : il se bat aux poings.
	 */
	static LayerDefinition krieg() {
		MeshDefinition mesh = SkinMesh.skeleton();
		SkinMesh.coat(mesh, new SkinMesh.Coat(20, 12, 10, 10, 14, 7, 0.3F));
		PartDefinition root = mesh.getRoot();
		PartDefinition right = root.getChild("right_arm"), left = root.getChild("left_arm");
		right.addOrReplaceChild("armor", CubeListBuilder.create()
				.texOffs(0, 60).addBox(-4.5F, -3.6F, -3.5F, 7.0F, 5.0F, 7.0F)
				.texOffs(90, 60).addBox(-3.5F, 5.0F, -2.5F, 5.0F, 5.0F, 5.0F), PartPose.ZERO);
		left.addOrReplaceChild("armor", CubeListBuilder.create().mirror()
				.texOffs(0, 60).addBox(-2.5F, -3.6F, -3.5F, 7.0F, 5.0F, 7.0F)
				.texOffs(90, 60).addBox(-1.5F, 5.0F, -2.5F, 5.0F, 5.0F, 5.0F), PartPose.ZERO);
		root.getChild("body").addOrReplaceChild("armor", CubeListBuilder.create()
				.texOffs(30, 60).addBox(-4.5F, -12.3F, -2.6F, 9.0F, 9.0F, 4.0F, new CubeDeformation(0.3F))
				.texOffs(60, 60).addBox(-4.5F, -4.5F, -2.6F, 9.0F, 3.0F, 4.0F, new CubeDeformation(0.45F)), PartPose.ZERO);
		return done(mesh);
	}

	// ------------------------------------------------------------------ Smoker
	/** Col de fourrure, étuis à cigares sur la poitrine, deux cigares collés au coin de la bouche, torse musclé (sans arme : il se bat aux poings). */
	static LayerDefinition smoker() {
		MeshDefinition mesh = SkinMesh.skeleton();
		SkinMesh.muscles(mesh, 0, 100, 26, 100);
		PartDefinition root = mesh.getRoot();
		root.getChild("body").addOrReplaceChild("jacket", CubeListBuilder.create()
				.texOffs(0, 60).addBox(-5.0F, -13.0F, -3.0F, 10.0F, 3.0F, 6.0F, new CubeDeformation(0.2F))
				.texOffs(34, 60).addBox(-4.3F, -10.0F, -3.1F, 3.0F, 4.0F, 1.0F)
				.texOffs(34, 60).addBox(1.3F, -10.0F, -3.1F, 3.0F, 4.0F, 1.0F), PartPose.ZERO);
		root.getChild("head").addOrReplaceChild("cigars", CubeListBuilder.create()
				.texOffs(44, 60).addBox(-2.0F, -2.0F, -7.0F, 1.0F, 1.0F, 3.0F)
				.texOffs(44, 60).addBox(-1.0F, -2.0F, -7.0F, 1.0F, 1.0F, 3.0F), PartPose.ZERO);
		return done(mesh);
	}

	// ------------------------------------------------------------------ Tashigi
	/** Lunettes, katana Shigure (manche, tsuba, lame) et son fourreau à la hanche gauche. */
	static LayerDefinition tashigi() {
		MeshDefinition mesh = SkinMesh.skeleton();
		PartDefinition root = mesh.getRoot();
		root.getChild("head").addOrReplaceChild("glasses", CubeListBuilder.create()
				.texOffs(0, 60).addBox(-4.5F, -4.05F, -4.75F, 9.0F, 2.0F, 9.0F, new CubeDeformation(0.12F, 0.0F, 0.0F)), PartPose.ZERO);
		root.getChild("right_arm").addOrReplaceChild("weapon", CubeListBuilder.create()
				.texOffs(0, 72).addBox(-2.0F, 8.5F, -3.0F, 2.0F, 2.0F, 6.0F, new CubeDeformation(-0.4F))
				.texOffs(16, 72).addBox(-2.5F, 8.0F, -4.0F, 3.0F, 3.0F, 1.0F)
				.texOffs(0, 84).addBox(-1.5F, 8.5F, -22.0F, 1.0F, 2.0F, 18.0F, new CubeDeformation(-0.2F, -0.3F, 0.0F)), PartPose.ZERO);
		root.getChild("body").addOrReplaceChild("sheath", CubeListBuilder.create()
				.texOffs(40, 72).addBox(-1.0F, -1.0F, -6.0F, 2.0F, 2.0F, 16.0F, new CubeDeformation(-0.3F)),
				PartPose.offsetAndRotation(4.7F, -3.0F, 0.0F, -0.35F, 0.0F, 0.0F));
		return done(mesh);
	}

	// ------------------------------------------------------------------ Makino
	/** Foulard à pois noué derrière la tête, queue de cheval, manches bouffantes, longue jupe évasée, tablier. */
	static LayerDefinition makino() {
		MeshDefinition mesh = SkinMesh.skeleton();
		PartDefinition root = mesh.getRoot();
		PartDefinition head = root.getChild("head");
		head.addOrReplaceChild("kerchief", CubeListBuilder.create()
				.texOffs(0, 60).addBox(-4.5F, -8.9F, -3.6F, 9.0F, 3.0F, 8.0F, new CubeDeformation(0.12F))
				.texOffs(36, 60).addBox(-1.5F, -6.0F, 4.3F, 3.0F, 2.0F, 1.0F)
				.texOffs(46, 60).addBox(-1.6F, -4.2F, 4.5F, 1.0F, 3.0F, 1.0F)
				.texOffs(46, 60).addBox(0.6F, -4.2F, 4.5F, 1.0F, 3.0F, 1.0F), PartPose.ZERO);
		head.addOrReplaceChild("ponytail", CubeListBuilder.create()
				.texOffs(52, 60).addBox(-1.0F, 0.0F, 0.0F, 2.0F, 7.0F, 2.0F),
				PartPose.offsetAndRotation(0.0F, -3.5F, 4.3F, 0.25F, 0.0F, 0.0F));
		CubeDeformation puff = new CubeDeformation(0.6F);
		root.getChild("right_arm").addOrReplaceChild("puff", CubeListBuilder.create()
				.texOffs(0, 72).addBox(-3.0F, -2.0F, -2.0F, 4.0F, 4.0F, 4.0F, puff), PartPose.ZERO);
		root.getChild("left_arm").addOrReplaceChild("puff", CubeListBuilder.create()
				.texOffs(0, 72).addBox(-1.0F, -2.0F, -2.0F, 4.0F, 4.0F, 4.0F, puff), PartPose.ZERO);
		PartDefinition body = root.getChild("body");
		body.addOrReplaceChild("skirt_front", CubeListBuilder.create()
				.texOffs(0, 84).addBox(-4.5F, 0.0F, -0.5F, 9.0F, 11.0F, 1.0F),
				PartPose.offsetAndRotation(0.0F, -1.0F, -2.5F, -0.18F, 0.0F, 0.0F));
		body.addOrReplaceChild("skirt_back", CubeListBuilder.create()
				.texOffs(22, 84).addBox(-4.5F, 0.0F, -0.5F, 9.0F, 11.0F, 1.0F),
				PartPose.offsetAndRotation(0.0F, -1.0F, 2.5F, 0.18F, 0.0F, 0.0F));
		body.addOrReplaceChild("skirt_right", CubeListBuilder.create()
				.texOffs(44, 84).addBox(-0.5F, 0.0F, -2.5F, 1.0F, 11.0F, 5.0F),
				PartPose.offsetAndRotation(-4.5F, -1.0F, 0.0F, 0.0F, 0.0F, 0.15F));
		body.addOrReplaceChild("skirt_left", CubeListBuilder.create()
				.texOffs(58, 84).addBox(-0.5F, 0.0F, -2.5F, 1.0F, 11.0F, 5.0F),
				PartPose.offsetAndRotation(4.5F, -1.0F, 0.0F, 0.0F, 0.0F, -0.15F));
		body.addOrReplaceChild("apron", CubeListBuilder.create()
				.texOffs(72, 84).addBox(-3.0F, 0.0F, -0.5F, 6.0F, 10.0F, 1.0F),
				PartPose.offsetAndRotation(0.0F, -2.0F, -3.1F, -0.18F, 0.0F, 0.0F));
		return done(mesh);
	}

	// ------------------------------------------------------------------ Baggy le Clown
	/**
	 * Chapeau de capitaine (calotte, pan avant relevé à son pavillon, pan arrière, côtés), longs cheveux bleus derrière
	 * et sur les côtés, gros nez rond (demi-échelle), cape à col de fourrure et épaulettes, ceinture nouée sur la
	 * hanche gauche, trois couteaux entre les doigts de la main droite (demi-échelle, en éventail).
	 * Toutes ces pièces sont accrochées aux membres : elles suivent les morceaux du corps quand il se sépare (Bara Bara).
	 */
	static LayerDefinition buggy() {
		MeshDefinition mesh = SkinMesh.skeleton();
		SkinMesh.coat(mesh, new SkinMesh.Coat(16, 12, 9, 8, 12, 4, 0.35F));
		PartDefinition root = mesh.getRoot();
		PartDefinition head = root.getChild("head");
		PartDefinition hat = head.addOrReplaceChild("hat", CubeListBuilder.create()
				.texOffs(0, 60).addBox(-4.0F, -12.0F, -4.0F, 8.0F, 4.0F, 8.0F, new CubeDeformation(0.4F))
				.texOffs(0, 74).addBox(-6.0F, -11.0F, -4.5F, 1.0F, 3.0F, 9.0F)
				.texOffs(0, 74).mirror().addBox(5.0F, -11.0F, -4.5F, 1.0F, 3.0F, 9.0F), PartPose.ZERO);
		hat.addOrReplaceChild("hat_front", CubeListBuilder.create()
				.texOffs(34, 60).addBox(-6.0F, -7.0F, -0.5F, 12.0F, 7.0F, 1.0F),
				PartPose.offsetAndRotation(0.0F, -8.2F, -4.8F, -0.26F, 0.0F, 0.0F));
		hat.addOrReplaceChild("hat_back", CubeListBuilder.create()
				.texOffs(62, 60).addBox(-6.0F, -6.0F, -0.5F, 12.0F, 6.0F, 1.0F),
				PartPose.offsetAndRotation(0.0F, -8.2F, 4.8F, 0.26F, 0.0F, 0.0F));
		head.addOrReplaceChild("hair", CubeListBuilder.create()
				.texOffs(90, 60).addBox(-4.5F, -6.0F, 4.0F, 9.0F, 9.0F, 1.0F)
				.texOffs(110, 60).addBox(-5.0F, -6.0F, -1.0F, 1.0F, 8.0F, 4.0F)
				.texOffs(110, 60).mirror().addBox(4.0F, -6.0F, -1.0F, 1.0F, 8.0F, 4.0F), PartPose.ZERO);
		head.addOrReplaceChild("nose", CubeListBuilder.create()
				.texOffs(22, 74).addBox(-3.0F, -2.0F, -4.0F, 6.0F, 4.0F, 4.0F)
				.texOffs(44, 74).addBox(-2.0F, -3.0F, -4.0F, 4.0F, 6.0F, 4.0F)
				.texOffs(62, 74).addBox(-2.0F, -2.0F, -5.0F, 4.0F, 4.0F, 2.0F),
				PartPose.offset(0.0F, -3.3F, -4.0F).withScale(0.5F));
		PartDefinition body = root.getChild("body");
		body.addOrReplaceChild("sash", CubeListBuilder.create()
				.texOffs(76, 74).addBox(-4.0F, -3.0F, -2.0F, 8.0F, 2.0F, 4.0F, new CubeDeformation(0.4F))
				.texOffs(110, 74).addBox(2.0F, -3.4F, -3.0F, 2.0F, 2.0F, 1.0F, new CubeDeformation(0.1F)), PartPose.ZERO);
		body.addOrReplaceChild("sash_tail", CubeListBuilder.create()
				.texOffs(102, 74).addBox(-1.0F, 0.0F, -0.5F, 2.0F, 6.0F, 1.0F),
				PartPose.offsetAndRotation(3.0F, -1.8F, -2.8F, -0.05F, 0.0F, -0.1F));
		// couteaux : manche dans le poing, garde, lame vers l'avant ; trois, en éventail
		PartDefinition knives = root.getChild("right_arm").addOrReplaceChild("weapon", CubeListBuilder.create(),
				PartPose.offset(-1.0F, 9.6F, -0.5F).withScale(0.5F));
		float[] fan = {-0.32F, 0.0F, 0.32F};
		for (int i = 0; i < 3; i++) {
			knives.addOrReplaceChild("knife" + i, CubeListBuilder.create()
					.texOffs(24, 88).addBox(-1.0F, -1.0F, -2.0F, 2.0F, 2.0F, 4.0F)
					.texOffs(38, 88).addBox(-1.5F, -1.5F, -3.0F, 3.0F, 3.0F, 1.0F)
					.texOffs(0, 88).addBox(-0.5F, -1.0F, -13.0F, 1.0F, 2.0F, 10.0F),
					PartPose.offsetAndRotation((i - 1) * 1.6F, 0.0F, 0.0F, 0.0F, fan[i], 0.0F));
		}
		return done(mesh);
	}
}
