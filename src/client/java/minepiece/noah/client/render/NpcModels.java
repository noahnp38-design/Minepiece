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
	 * amplitude des pas, bras droit porté en avant (tient l'arme), bouclier au bras gauche, bras fins (skin « slim »,
	 * 3 pixels), écart supplémentaire des bras (corpulence).
	 */
	public record Look(String name, float scale, float shadow, Style style, float legAmp, float hold, boolean shield,
			Supplier<LayerDefinition> extras, boolean slim, float spread) {
		public Look(String name, float scale, float shadow, Style style, float legAmp, float hold, boolean shield,
				Supplier<LayerDefinition> extras) {
			this(name, scale, shadow, style, legAmp, hold, shield, extras, false, 0.0F);
		}

		public ModelLayerLocation main() {
			return new ModelLayerLocation(MinePiece.id(this.name), "main");
		}

		public ModelLayerLocation extrasLayer() {
			return new ModelLayerLocation(MinePiece.id(this.name), "extras");
		}
	}

	public static final Look ALVIDA = new Look("alvida", 1.2F, 0.85F, Style.CHOP, 0.55F, 0.35F, false, NpcModels::alvida, false, 1.6F);
	public static final Look ARLONG = new Look("arlong", 1.3F, 0.7F, Style.PUNCH, 0.9F, 0.0F, false, NpcModels::arlong);
	public static final Look KRIEG = new Look("krieg", 1.3F, 0.9F, Style.PUNCH, 0.7F, 0.0F, false, NpcModels::krieg);
	public static final Look SMOKER = new Look("smoker", 1.12F, 0.6F, Style.PUNCH, 0.9F, 0.0F, false, NpcModels::smoker);
	public static final Look TASHIGI = new Look("tashigi", 0.95F, 0.5F, Style.SLASH, 0.9F, 0.35F, false, NpcModels::tashigi, true, 0.0F);
	public static final Look MAKINO = new Look("makino", 0.95F, 0.5F, Style.NONE, 0.35F, 0.0F, false, NpcModels::makino);
	public static final Look BUGGY = new Look("buggy", BUGGY_SCALE, 0.6F, Style.THRUST, 0.8F, 0.15F, false, NpcModels::buggy);
	public static final Look[] ALL = {ALVIDA, ARLONG, KRIEG, SMOKER, TASHIGI, MAKINO, BUGGY};

	private NpcModels() {}

	public static void register() {
		for (Look l : ALL) {
			ModelLayerRegistry.registerModelLayer(l.main(), () -> LayerDefinition.create(l.slim() ? SkinMesh.createSlim() : SkinMesh.create(), 64, 64));
			ModelLayerRegistry.registerModelLayer(l.extrasLayer(), l.extras()::get);
		}
	}

	private static LayerDefinition done(MeshDefinition mesh) {
		return LayerDefinition.create(mesh, SkinMesh.EXTRAS_SIZE, SkinMesh.EXTRAS_SIZE);
	}

	// ------------------------------------------------------------------ Alvida
	/**
	 * Alvida « à la massue de fer », avant le fruit Sube Sube : très forte corpulence (buste élargi, poitrine, gros
	 * ventre en deux bourrelets qui débordent sur la ceinture, hanches larges, cuisses et bras épais, épaules écartées
	 * par Look.spread), double menton, joues rebondies, grosses lèvres rouges, boucles noires en volume.
	 * Chapeau blanc à bord relevé (ruban rouge, rose, plume), manteau bleu doublé de rouge à galons dorés porté en cape,
	 * chemise rayée rouge et blanc, foulard rouge, ceinture noire à boucle dorée, pantalon rose bouffant, souliers
	 * rouges, grosse massue de fer cloutée.
	 * UV (128 x 128) : cape v &lt; 60 (SkinMesh.coat), le reste repris à l'identique par tools/MakeNpcSkins.java.
	 */
	static LayerDefinition alvida() {
		MeshDefinition mesh = SkinMesh.skeleton();
		SkinMesh.coat(mesh, new SkinMesh.Coat(20, 13, 10, 9, 12, 5, 0.3F));
		PartDefinition root = mesh.getRoot();
		PartDefinition head = root.getChild("head");
		// chapeau : bord, côtés relevés, calotte, ruban, rose et plume
		PartDefinition hat = head.addOrReplaceChild("hat", CubeListBuilder.create()
				.texOffs(0, 100).addBox(-7.0F, -9.6F, -6.0F, 14.0F, 1.0F, 12.0F)
				.texOffs(52, 100).addBox(-8.0F, -11.6F, -5.0F, 1.0F, 2.0F, 10.0F)
				.texOffs(52, 100).addBox(7.0F, -11.6F, -5.0F, 1.0F, 2.0F, 10.0F)
				.texOffs(74, 100).addBox(-4.0F, -13.6F, -4.0F, 8.0F, 4.0F, 8.0F)
				.texOffs(74, 88).addBox(-4.0F, -10.6F, -4.0F, 8.0F, 1.0F, 8.0F, new CubeDeformation(0.15F))
				.texOffs(106, 88).addBox(2.2F, -12.6F, -5.2F, 3.0F, 3.0F, 2.0F), PartPose.ZERO);
		hat.addOrReplaceChild("feather", CubeListBuilder.create()
				.texOffs(116, 88).addBox(-0.5F, -5.0F, -1.5F, 1.0F, 5.0F, 3.0F),
				PartPose.offsetAndRotation(4.2F, -12.5F, -1.5F, -0.5F, 0.0F, 0.3F));
		// boucles noires : masse derrière la tête, touffes sur les côtés, deux anglaises qui tombent sur les joues
		head.addOrReplaceChild("curls", CubeListBuilder.create()
				.texOffs(30, 88).addBox(-4.5F, -8.0F, 3.6F, 9.0F, 8.0F, 2.0F)
				.texOffs(52, 88).addBox(-5.8F, -7.5F, -2.5F, 2.0F, 7.0F, 5.0F)
				.mirror().texOffs(52, 88).addBox(3.8F, -7.5F, -2.5F, 2.0F, 7.0F, 5.0F).mirror(false)
				.texOffs(66, 88).addBox(-6.0F, -1.5F, -1.5F, 2.0F, 4.0F, 2.0F)
				.mirror().texOffs(66, 88).addBox(4.0F, -1.5F, -1.5F, 2.0F, 4.0F, 2.0F), PartPose.ZERO);
		// visage : double menton sous la mâchoire, grosses lèvres rouges en relief
		head.addOrReplaceChild("chin", CubeListBuilder.create()
				.texOffs(0, 88).addBox(-3.0F, -0.3F, -4.3F, 6.0F, 2.0F, 1.0F)
				.texOffs(20, 88).addBox(-2.0F, -2.0F, -4.45F, 4.0F, 1.0F, 1.0F), PartPose.ZERO);
		PartDefinition body = root.getChild("body");
		// buste élargi (chemise rayée), poitrine, ventre en deux bourrelets, ceinture et sa boucle, hanches
		body.addOrReplaceChild("girth", CubeListBuilder.create()
				.texOffs(0, 60).addBox(-5.5F, -11.0F, -4.0F, 11.0F, 10.0F, 6.0F)
				.texOffs(34, 60).addBox(-5.0F, -11.5F, -4.6F, 10.0F, 3.0F, 1.0F)
				.texOffs(34, 64).addBox(-4.5F, -8.0F, -5.0F, 9.0F, 6.0F, 1.0F)
				.texOffs(56, 60).addBox(-3.5F, -6.5F, -5.7F, 7.0F, 4.0F, 1.0F)
				.texOffs(72, 60).addBox(-5.5F, -2.5F, -4.0F, 11.0F, 2.0F, 6.0F, new CubeDeformation(0.25F))
				.texOffs(106, 60).addBox(-1.0F, -1.9F, -4.7F, 2.0F, 2.0F, 1.0F)
				.texOffs(0, 76).addBox(-5.5F, -1.0F, -3.6F, 11.0F, 3.0F, 6.0F), PartPose.ZERO);
		body.addOrReplaceChild("scarf", CubeListBuilder.create()
				.texOffs(34, 72).addBox(-2.0F, -12.2F, -4.9F, 4.0F, 2.0F, 1.0F)
				.texOffs(44, 72).addBox(-1.9F, -10.4F, -5.0F, 2.0F, 3.0F, 1.0F)
				.texOffs(44, 72).addBox(0.1F, -10.6F, -4.95F, 2.0F, 3.0F, 1.0F), PartPose.ZERO);
		// bras épais : manche bouffante bleue, revers doré, avant-bras dodu
		CubeDeformation puff = new CubeDeformation(0.9F);
		root.getChild("right_arm").addOrReplaceChild("fat", CubeListBuilder.create()
				.texOffs(68, 76).addBox(-3.0F, -2.0F, -2.0F, 4.0F, 7.0F, 4.0F, puff)
				.texOffs(84, 76).addBox(-3.0F, 4.7F, -2.0F, 4.0F, 1.0F, 4.0F, new CubeDeformation(1.0F))
				.texOffs(100, 76).addBox(-3.0F, 5.5F, -2.0F, 4.0F, 4.0F, 4.0F, new CubeDeformation(0.45F)), PartPose.ZERO);
		root.getChild("left_arm").addOrReplaceChild("fat", CubeListBuilder.create().mirror()
				.texOffs(68, 76).addBox(-1.0F, -2.0F, -2.0F, 4.0F, 7.0F, 4.0F, puff)
				.texOffs(84, 76).addBox(-1.0F, 4.7F, -2.0F, 4.0F, 1.0F, 4.0F, new CubeDeformation(1.0F))
				.texOffs(100, 76).addBox(-1.0F, 5.5F, -2.0F, 4.0F, 4.0F, 4.0F, new CubeDeformation(0.45F)), PartPose.ZERO);
		// cuisses en pantalon bouffant, souliers rouges
		for (String leg : new String[] {"right_leg", "left_leg"}) {
			CubeListBuilder b = CubeListBuilder.create();
			if (leg.startsWith("left")) b.mirror();
			root.getChild(leg).addOrReplaceChild("fat", b
					.texOffs(34, 76).addBox(-2.0F, 0.0F, -2.0F, 4.0F, 7.0F, 4.0F, new CubeDeformation(0.9F))
					.texOffs(50, 76).addBox(-2.0F, 10.0F, -2.8F, 4.0F, 2.0F, 5.0F, new CubeDeformation(0.3F)), PartPose.ZERO);
		}
		// massue : poignée gainée de cuir, long manche, grosse boule de fer cloutée
		CubeListBuilder mace = CubeListBuilder.create()
				.texOffs(0, 114).addBox(-2.0F, 8.5F, -13.0F, 2.0F, 2.0F, 12.0F, new CubeDeformation(-0.2F))
				.texOffs(56, 114).addBox(-2.0F, 8.5F, -4.0F, 2.0F, 2.0F, 3.0F, new CubeDeformation(0.05F))
				.texOffs(28, 114).addBox(-3.5F, 7.0F, -19.0F, 5.0F, 5.0F, 6.0F);
		for (float z : new float[] {-17.5F, -14.5F}) {
			for (float[] p : new float[][] {{-1.5F, 6.0F}, {-1.5F, 12.0F}, {-4.5F, 9.0F}, {1.5F, 9.0F}}) {
				mace.texOffs(50, 114).addBox(p[0], p[1], z, 1.0F, 1.0F, 1.0F, new CubeDeformation(-0.05F));
			}
		}
		mace.texOffs(50, 114).addBox(-1.5F, 9.0F, -20.0F, 1.0F, 1.0F, 1.0F, new CubeDeformation(-0.05F));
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
	/**
	 * Tashigi à Loguetown (bras fins, skin « slim ») : carré bleu nuit en volume (frange droite, mèches qui tombent
	 * jusqu'à la mâchoire, arrière bombé), lunettes à fine monture (demi-échelle, branches sur les tempes), veste bleu
	 * marine ouverte (revers, col, manches retroussées), ceinture à boucle dorée, baskets ; katana Shigure (poignée
	 * tressée, tsuba dorée, lame courbe à hamon en deux segments) et son fourreau vert à la hanche gauche.
	 * UV (128 x 128) repris à l'identique par tools/MakeNpcSkins.java.
	 */
	static LayerDefinition tashigi() {
		MeshDefinition mesh = SkinMesh.skeleton();
		PartDefinition root = mesh.getRoot();
		PartDefinition head = root.getChild("head");
		head.addOrReplaceChild("glasses", CubeListBuilder.create()
				.texOffs(0, 60).addBox(-9.0F, 0.0F, 0.0F, 18.0F, 4.0F, 1.0F),
				PartPose.offset(0.0F, -5.8F, -4.7F).withScale(0.5F));
		head.addOrReplaceChild("temples", CubeListBuilder.create()
				.texOffs(40, 60).addBox(-4.5F, -5.4F, -4.3F, 9.0F, 1.0F, 8.0F, new CubeDeformation(0.15F, -0.38F, 0.0F)), PartPose.ZERO);
		head.addOrReplaceChild("bob", CubeListBuilder.create()
				.texOffs(0, 66).addBox(-4.5F, -8.6F, -4.8F, 9.0F, 3.0F, 1.0F)
				.texOffs(0, 72).addBox(-5.3F, -7.8F, -4.4F, 1.0F, 7.0F, 7.0F)
				.mirror().texOffs(0, 72).addBox(4.3F, -7.8F, -4.4F, 1.0F, 7.0F, 7.0F).mirror(false)
				.texOffs(16, 72).addBox(-5.0F, -8.4F, 3.7F, 10.0F, 8.0F, 2.0F), PartPose.ZERO);
		PartDefinition body = root.getChild("body");
		CubeDeformation thin = new CubeDeformation(0.0F, 0.0F, -0.25F);
		body.addOrReplaceChild("lapel_right", CubeListBuilder.create()
				.texOffs(40, 72).addBox(-1.0F, 0.0F, -0.5F, 2.0F, 6.0F, 1.0F, thin),
				PartPose.offsetAndRotation(-2.0F, -12.0F, -2.45F, 0.0F, 0.0F, 0.3F));
		body.addOrReplaceChild("lapel_left", CubeListBuilder.create().mirror()
				.texOffs(40, 72).addBox(-1.0F, 0.0F, -0.5F, 2.0F, 6.0F, 1.0F, thin),
				PartPose.offsetAndRotation(2.0F, -12.0F, -2.45F, 0.0F, 0.0F, -0.3F));
		body.addOrReplaceChild("collar", CubeListBuilder.create()
				.texOffs(48, 72).addBox(-4.5F, -2.0F, -0.5F, 9.0F, 2.0F, 1.0F),
				PartPose.offsetAndRotation(0.0F, -11.6F, 2.2F, -0.3F, 0.0F, 0.0F));
		body.addOrReplaceChild("belt", CubeListBuilder.create()
				.texOffs(48, 76).addBox(-4.0F, -3.0F, -2.0F, 8.0F, 1.0F, 4.0F, new CubeDeformation(0.3F))
				.texOffs(72, 76).addBox(-1.0F, -3.0F, -2.6F, 2.0F, 1.0F, 1.0F, new CubeDeformation(0.1F)), PartPose.ZERO);
		root.getChild("right_arm").addOrReplaceChild("cuff", CubeListBuilder.create()
				.texOffs(80, 72).addBox(-2.0F, 6.5F, -2.0F, 3.0F, 1.0F, 4.0F, new CubeDeformation(0.35F)), PartPose.ZERO);
		root.getChild("left_arm").addOrReplaceChild("cuff", CubeListBuilder.create().mirror()
				.texOffs(80, 72).addBox(-1.0F, 6.5F, -2.0F, 3.0F, 1.0F, 4.0F, new CubeDeformation(0.35F)), PartPose.ZERO);
		for (String leg : new String[] {"right_leg", "left_leg"}) {
			CubeListBuilder b = CubeListBuilder.create();
			if (leg.startsWith("left")) b.mirror();
			root.getChild(leg).addOrReplaceChild("shoe", b
					.texOffs(80, 78).addBox(-2.0F, 10.0F, -3.0F, 4.0F, 2.0F, 5.0F, new CubeDeformation(0.2F)), PartPose.ZERO);
		}
		// Shigure : poignée (fusée tressée, kashira), tsuba, lame droite puis pointe relevée (courbure)
		PartDefinition right = root.getChild("right_arm");
		CubeDeformation blade = new CubeDeformation(-0.1F, -0.2F, 0.0F);
		right.addOrReplaceChild("weapon", CubeListBuilder.create()
				.texOffs(0, 88).addBox(-1.5F, 8.5F, -4.0F, 2.0F, 2.0F, 7.0F, new CubeDeformation(-0.3F))
				.texOffs(20, 88).addBox(-2.5F, 7.5F, -5.0F, 4.0F, 4.0F, 1.0F)
				.texOffs(0, 100).addBox(-1.0F, 8.5F, -21.0F, 1.0F, 2.0F, 16.0F, blade), PartPose.ZERO);
		right.addOrReplaceChild("blade_tip", CubeListBuilder.create()
				.texOffs(36, 100).addBox(-0.5F, -1.0F, -5.0F, 1.0F, 2.0F, 5.0F, blade),
				PartPose.offsetAndRotation(-0.5F, 9.5F, -20.8F, -0.16F, 0.0F, 0.0F));
		body.addOrReplaceChild("sheath", CubeListBuilder.create()
				.texOffs(50, 88).addBox(-1.0F, -1.0F, -8.0F, 2.0F, 2.0F, 17.0F, new CubeDeformation(-0.25F))
				.texOffs(90, 88).addBox(-1.0F, -1.0F, -8.6F, 2.0F, 2.0F, 1.0F, new CubeDeformation(-0.1F)),
				PartPose.offsetAndRotation(4.8F, -3.0F, 0.2F, -0.4F, 0.0F, 0.0F));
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
	 * Sa cape, à lui seul : longue cape orange doublée de bleu marine (pan haut, pan bas et ourlet, qui ondulent comme
	 * les autres capes), pans latéraux jusqu'aux chevilles bordés d'un gros boa de fourrure blanche sur le bord avant,
	 * boa autour du cou et sur les épaules, épaulettes vertes à franges jaunes. Grand chapeau (calotte, pan avant relevé
	 * à son pavillon, pan arrière, côtés), bandeau rayé, deux mèches bleues qui pendent du chapeau, gros nez rond
	 * (demi-échelle), foulard violet noué, ceinture nouée sur la hanche gauche, revers des gants, quatre couteaux à
	 * garde dorée entre les doigts de chaque main (demi-échelle, en éventail, lames vers le bas et l'avant).
	 * Tout est accroché aux membres : ces pièces suivent les morceaux du corps quand il se sépare (Bara Bara).
	 */
	static LayerDefinition buggy() {
		MeshDefinition mesh = SkinMesh.skeleton();
		PartDefinition root = mesh.getRoot();
		PartDefinition body = root.getChild("body");
		// ---- cape (mêmes noms de parties que SkinMesh.coat : elle ondule avec la marche)
		PartDefinition cape = body.addOrReplaceChild("cape", CubeListBuilder.create()
				.texOffs(0, 0).addBox(-9.0F, 0.0F, 0.0F, 18.0F, 12.0F, 1.0F), SkinMesh.CAPE_POSE);
		cape.addOrReplaceChild("cape_lower", CubeListBuilder.create()
				.texOffs(0, 14).addBox(-9.0F, 0.0F, 0.0F, 18.0F, 11.0F, 1.0F)
				.texOffs(0, 27).addBox(-9.0F, 10.0F, -0.5F, 18.0F, 1.0F, 2.0F, new CubeDeformation(0.15F)),
				PartPose.offset(0.0F, 12.0F, 0.0F));
		PartDefinition wingR = cape.addOrReplaceChild("wing_right", CubeListBuilder.create()
				.texOffs(40, 0).addBox(-1.0F, 0.0F, -5.0F, 1.0F, 22.0F, 5.0F), PartPose.offset(-9.0F, 0.0F, 0.6F));
		PartDefinition wingL = cape.addOrReplaceChild("wing_left", CubeListBuilder.create()
				.texOffs(54, 0).addBox(0.0F, 0.0F, -5.0F, 1.0F, 22.0F, 5.0F), PartPose.offset(9.0F, 0.0F, 0.6F));
		wingR.addOrReplaceChild("fur", CubeListBuilder.create()
				.texOffs(68, 0).addBox(-1.5F, -0.5F, -6.0F, 2.0F, 22.0F, 2.0F, new CubeDeformation(0.15F)), PartPose.ZERO);
		wingL.addOrReplaceChild("fur", CubeListBuilder.create()
				.texOffs(78, 0).addBox(-0.5F, -0.5F, -6.0F, 2.0F, 22.0F, 2.0F, new CubeDeformation(0.15F)), PartPose.ZERO);
		// ---- boa autour du cou et sur les épaules, épaulettes
		body.addOrReplaceChild("boa", CubeListBuilder.create()
				.texOffs(88, 0).addBox(-6.0F, -14.0F, 1.5F, 12.0F, 3.0F, 3.0F, new CubeDeformation(0.2F))
				.texOffs(88, 8).addBox(-7.5F, -14.0F, -3.0F, 3.0F, 3.0F, 6.0F, new CubeDeformation(0.2F))
				.texOffs(88, 8).mirror().addBox(4.5F, -14.0F, -3.0F, 3.0F, 3.0F, 6.0F, new CubeDeformation(0.2F)), PartPose.ZERO);
		// épaulettes posées sur le boa, franges qui retombent sur l'extérieur de la cape
		body.addOrReplaceChild("epaulettes", CubeListBuilder.create()
				.texOffs(88, 18).addBox(-11.5F, -14.9F, -3.0F, 6.0F, 1.0F, 6.0F)
				.texOffs(92, 58).addBox(-11.5F, -13.9F, -3.0F, 6.0F, 3.0F, 6.0F, new CubeDeformation(0.15F))
				.texOffs(88, 18).mirror().addBox(5.5F, -14.9F, -3.0F, 6.0F, 1.0F, 6.0F)
				.texOffs(92, 58).mirror().addBox(5.5F, -13.9F, -3.0F, 6.0F, 3.0F, 6.0F, new CubeDeformation(0.15F)), PartPose.ZERO);
		// ---- chapeau, bandeau, mèches, nez
		PartDefinition head = root.getChild("head");
		PartDefinition hat = head.addOrReplaceChild("hat", CubeListBuilder.create()
				.texOffs(0, 32).addBox(-4.0F, -12.0F, -4.0F, 8.0F, 4.0F, 8.0F, new CubeDeformation(0.4F))
				.texOffs(98, 32).addBox(-7.0F, -11.0F, -4.5F, 1.0F, 3.0F, 9.0F)
				.texOffs(98, 32).mirror().addBox(6.0F, -11.0F, -4.5F, 1.0F, 3.0F, 9.0F), PartPose.ZERO);
		hat.addOrReplaceChild("hat_front", CubeListBuilder.create()
				.texOffs(34, 32).addBox(-7.0F, -8.0F, -0.5F, 14.0F, 8.0F, 1.0F),
				PartPose.offsetAndRotation(0.0F, -8.0F, -4.8F, -0.22F, 0.0F, 0.0F));
		hat.addOrReplaceChild("hat_back", CubeListBuilder.create()
				.texOffs(66, 32).addBox(-7.0F, -6.0F, -0.5F, 14.0F, 6.0F, 1.0F),
				PartPose.offsetAndRotation(0.0F, -8.0F, 4.8F, 0.26F, 0.0F, 0.0F));
		head.addOrReplaceChild("band", CubeListBuilder.create()
				.texOffs(0, 46).addBox(-4.0F, -8.0F, -4.0F, 8.0F, 2.0F, 8.0F, new CubeDeformation(0.25F)), PartPose.ZERO);
		head.addOrReplaceChild("tassel_right", CubeListBuilder.create()
				.texOffs(34, 46).addBox(-1.0F, 0.0F, -1.0F, 2.0F, 10.0F, 2.0F),
				PartPose.offsetAndRotation(-5.6F, -8.0F, 1.6F, 0.1F, 0.0F, 0.12F));
		head.addOrReplaceChild("tassel_left", CubeListBuilder.create()
				.texOffs(34, 46).mirror().addBox(-1.0F, 0.0F, -1.0F, 2.0F, 10.0F, 2.0F),
				PartPose.offsetAndRotation(5.6F, -8.0F, 1.6F, 0.1F, 0.0F, -0.12F));
		head.addOrReplaceChild("nose", CubeListBuilder.create()
				.texOffs(44, 46).addBox(-3.0F, -2.0F, -4.0F, 6.0F, 4.0F, 4.0F)
				.texOffs(66, 46).addBox(-2.0F, -3.0F, -4.0F, 4.0F, 6.0F, 4.0F)
				.texOffs(84, 46).addBox(-2.0F, -2.0F, -5.0F, 4.0F, 4.0F, 2.0F),
				PartPose.offset(0.0F, -3.4F, -4.0F).withScale(0.5F));
		// ---- foulard violet noué au cou, ceinture nouée sur la hanche gauche
		body.addOrReplaceChild("scarf", CubeListBuilder.create()
				.texOffs(98, 46).addBox(-1.5F, -12.2F, -3.0F, 3.0F, 2.0F, 1.0F), PartPose.ZERO);
		body.addOrReplaceChild("scarf_right", CubeListBuilder.create()
				.texOffs(108, 46).addBox(-1.0F, 0.0F, -0.5F, 2.0F, 6.0F, 1.0F),
				PartPose.offsetAndRotation(-0.7F, -10.4F, -2.7F, -0.06F, 0.0F, 0.1F));
		body.addOrReplaceChild("scarf_left", CubeListBuilder.create()
				.texOffs(108, 46).addBox(-1.0F, 0.0F, -0.5F, 2.0F, 5.0F, 1.0F),
				PartPose.offsetAndRotation(0.9F, -10.4F, -2.8F, -0.08F, 0.0F, -0.14F));
		body.addOrReplaceChild("sash", CubeListBuilder.create()
				.texOffs(0, 58).addBox(-4.0F, -3.6F, -2.0F, 8.0F, 3.0F, 4.0F, new CubeDeformation(0.45F))
				.texOffs(26, 58).addBox(2.0F, -3.4F, -3.1F, 2.0F, 2.0F, 1.0F, new CubeDeformation(0.15F)), PartPose.ZERO);
		body.addOrReplaceChild("sash_tail", CubeListBuilder.create()
				.texOffs(34, 58).addBox(-1.0F, 0.0F, -0.5F, 2.0F, 8.0F, 1.0F),
				PartPose.offsetAndRotation(3.0F, -1.6F, -2.9F, -0.05F, 0.0F, -0.1F));
		// ---- gants (revers) et couteaux : quatre par main, garde dorée, lame vers le bas et un peu vers l'avant
		for (boolean right : new boolean[] {true, false}) {
			PartDefinition arm = root.getChild(right ? "right_arm" : "left_arm");
			float ax = right ? -1.0F : 1.0F;
			arm.addOrReplaceChild("cuff", CubeListBuilder.create()
					.texOffs(44, 58).addBox(ax - 2.0F, 5.6F, -2.0F, 4.0F, 2.0F, 4.0F, new CubeDeformation(0.4F)), PartPose.ZERO);
			PartDefinition hand = arm.addOrReplaceChild("weapon", CubeListBuilder.create(),
					PartPose.offset(ax, 9.6F, -0.6F).withScale(0.5F));
			for (int i = 0; i < 4; i++) {
				float k = i - 1.5F;
				hand.addOrReplaceChild("knife" + i, CubeListBuilder.create()
						.texOffs(82, 58).addBox(-1.0F, -3.0F, -1.0F, 2.0F, 3.0F, 2.0F)
						.texOffs(70, 58).addBox(-1.5F, 0.0F, -1.0F, 3.0F, 1.0F, 2.0F)
						.texOffs(62, 58).addBox(-1.0F, 1.0F, -0.5F, 2.0F, 14.0F, 1.0F),
						PartPose.offsetAndRotation(k * 1.9F, 0.0F, 0.0F, -0.45F, 0.0F, k * 0.14F));
			}
		}
		return done(mesh);
	}
}
