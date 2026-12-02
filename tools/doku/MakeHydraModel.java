import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import javax.imageio.ImageIO;

/**
 * Doku Doku no Mi : modèle Blockbench de la tête d'hydre (et des segments de son cou), texture pixel-art peinte par le
 * code (violette, et rouge pour le Venom Demon), animations, aperçus. Le .bbmodel s'ouvre et se retouche dans Blockbench ;
 * le jeu le lit tel quel (client/doku/HydraModel, via BbModel).
 *
 * Os : « head » (crâne, museau, arcades, yeux, cornes, crête, piquants, crocs du haut, coulures) dont « jaw » (mâchoire
 * articulée, crocs du bas, coulures sous le menton) ; « neck_seg » (segment de cou avec son piquant dorsal) et
 * « neck_drip » (coulure de cou), décalés de +40 en Z pour la lisibilité dans Blockbench (le jeu les replace).
 * Avant = -Z, Y vers le haut, origine = point d'attache du cou à l'arrière du crâne. Animations : idle (boucle),
 * roar (gueule grande ouverte, tête dressée), bite (claquement).
 *
 * Compiler et lancer depuis la racine du projet :
 *   javac -d build/tools-doku tools/phoenix/Bb.java tools/phoenix/Render.java tools/doku/MakeHydraModel.java
 *   java -cp build/tools-doku MakeHydraModel
 */
public class MakeHydraModel {
	static int TEX = 256;
	static final double SEG_Z = 40;

	enum Mat { GOO, BELLY, HORN, TOOTH, EYE, MOUTH, DRIP, SCALE, TONGUE, WING, CLOUD, POOL }

	record Pal(int outline, int dark, int mid, int light, int hi, int bellyDark, int bellyMid, int hornDark, int hornLight, int tooth,
			int toothDark, int mouth, int mouthLight, int eye, int eyeEdge) {}

	static final Pal VIOLET = new Pal(0x12042A, 0x2E0F66, 0x5426A8, 0x7E4AD6, 0xC4A2FF, 0x1E0848, 0x3A1680, 0x1A0838, 0x8C68D8, 0xEADDFF,
			0x9A84C8, 0x10031C, 0x5A1C6A, 0xFFFFFF, 0xC8B4FF);
	static final Pal RED = new Pal(0x200206, 0x4E0812, 0x921426, 0xC8303E, 0xFF9A9A, 0x34040C, 0x6A0C1A, 0x2A0408, 0xD86A6A, 0xFFE4DA,
			0xC89A90, 0x160204, 0x6A1018, 0xFFF6E0, 0xFFC0A8);

	record Job(int x, int y, int w, int h, Mat m, int face, int seed) {}

	static final List<Job> JOBS = new ArrayList<>();
	static int ux, uy, rowH, seedN;

	/** Repart d'une texture vide (autre modèle généré par le même outil : MakeDemonModel). */
	static void reset(int tex) {
		TEX = tex;
		JOBS.clear();
		ux = uy = rowH = seedN = 0;
	}

	public static void main(String[] args) throws Exception {
		Bb.Model m = build();
		BufferedImage violet = paint(VIOLET), red = paint(RED);
		m.textures.add(new Bb.Tex("doku_hydra", violet));
		String bb = Bb.toBbmodel(m);
		File assets = new File("src/client/resources/assets/minepiece");
		new File(assets, "doku").mkdirs();
		new File(assets, "textures/entity/doku").mkdirs();
		new File("tools/doku/models").mkdirs();
		new File("tools/doku/previews").mkdirs();
		Files.writeString(new File(assets, "doku/doku_hydra.bbmodel").toPath(), bb, StandardCharsets.UTF_8);
		Files.writeString(new File("tools/doku/models/doku_hydra.bbmodel").toPath(), bb, StandardCharsets.UTF_8);
		ImageIO.write(violet, "png", new File(assets, "textures/entity/doku/doku_hydra.png"));
		ImageIO.write(red, "png", new File(assets, "textures/entity/doku/doku_hydra_red.png"));
		previews(m, violet, red);
		System.out.println("hydre : " + m.cubeCount() + " cubes, " + m.anims.size() + " animations, texture " + TEX + "x" + TEX);
	}

	// ================================================================== modèle

	static Bb.Model build() {
		Bb.Model m = new Bb.Model("doku_hydra", TEX, TEX);
		Bb.Group head = m.root.group("head", 0, 0, 0);
		// crâne, nuque, bajoues
		head.add(box("skull", -7, -3, -14, 7, 6, 0, Mat.GOO));
		head.add(box("nape", -6, -4, 0, 6, 5, 5, Mat.GOO));
		head.add(box("jowl_l", -8.6, -3.6, -12.5, -6.6, 2.4, -2, Mat.GOO));
		head.add(box("jowl_r", 6.6, -3.6, -12.5, 8.6, 2.4, -2, Mat.GOO));
		// écailles du crâne
		double[][] sk = {{-4.6, -12.5}, {-1.25, -12.5}, {2.1, -12.5}, {-3, -8.5}, {0.4, -8.5}, {-4.6, -4.5}, {-1.25, -4.5}, {2.1, -4.5}, {-3, -0.8},
				{0.4, -0.8}};
		for (int i = 0; i < sk.length; i++) {
			head.add(box("scale_" + i, sk[i][0], 6, sk[i][1], sk[i][0] + 2.5, 6.6, sk[i][1] + 2.8, Mat.SCALE));
		}
		// museau effilé (base large, bout plus étroit), arête écaillée, narines, babines sombres
		head.add(box("snout", -5.5, -2, -22, 5.5, 3.5, -14, Mat.GOO));
		head.add(box("snout_tip", -4.5, -2, -30, 4.5, 2.5, -22, Mat.GOO));
		head.add(box("ridge", -2.5, 3.5, -24, 2.5, 4.5, -14, Mat.GOO));
		for (int i = 0; i < 3; i++) {
			head.add(box("rscale_" + i, -1.6, 4.5, -23 + i * 3, 1.6, 5, -20.6 + i * 3, Mat.SCALE));
		}
		head.add(box("nostril_l", -3.2, 2.3, -29.2, -2, 2.8, -28, Mat.MOUTH));
		head.add(box("nostril_r", 2, 2.3, -29.2, 3.2, 2.8, -28, Mat.MOUTH));
		for (int sd = -1; sd <= 1; sd += 2) {
			String s = sd < 0 ? "l" : "r";
			head.add(box("lip_" + s, 5.5 * sd - (sd < 0 ? 0.6 : -0.6) - 0.5, -2.8, -22, 5.5 * sd - (sd < 0 ? 0.6 : -0.6) + 0.5, -1.6, -14, Mat.BELLY));
			head.add(box("lip_tip_" + s, 4.5 * sd - (sd < 0 ? 0.5 : -0.5) - 0.5, -2.8, -30, 4.5 * sd - (sd < 0 ? 0.5 : -0.5) + 0.5, -1.6, -22, Mat.BELLY));
		}
		// corne de nez
		Bb.Group nh = head.group("nose_horn", 0, 4.5, -26).rot(22, 0, 0);
		nh.add(box("nose_horn_1", -1, 4.5, -27, 1, 7.5, -25, Mat.HORN));
		Bb.Group nh2 = nh.group("nose_horn_2", 0, 7.5, -26).rot(20, 0, 0);
		nh2.add(box("nose_horn_2c", -0.5, 7.5, -26.5, 0.5, 10, -25.5, Mat.HORN));
		// arcades obliques (regard furieux) hérissées de piquants, grands yeux blancs luisants dessous
		head.add(box("brow_l", -8, 4.5, -15, -1.2, 7.5, -7).rot(0, 0, -18, new double[] {-4.6, 6, -11}));
		head.add(box("brow_r", 1.2, 4.5, -15, 8, 7.5, -7).rot(0, 0, 18, new double[] {4.6, 6, -11}));
		for (int sd = -1; sd <= 1; sd += 2) {
			String s = sd < 0 ? "l" : "r";
			for (int i = 0; i < 2; i++) {
				double x = (6.5 - i * 2.4) * sd, z = -12 + i * 2.5;
				head.add(box("bspike_" + s + i, x - 0.6, 7, z, x + 0.6, 10 - i * 0.6, z + 1.2, Mat.HORN).rot(35, 0, -12 * sd, new double[] {x, 7, z + 0.6}));
			}
		}
		head.add(box("eye_l", -7.8, 0.8, -15, -2.6, 4.6, -10, Mat.EYE));
		head.add(box("eye_r", 2.6, 0.8, -15, 7.8, 4.6, -10, Mat.EYE));
		// grandes cornes en quatre morceaux, recourbées vers l'arrière, et petites cornes de joue
		for (int sd = -1; sd <= 1; sd += 2) {
			String s = sd < 0 ? "l" : "r";
			double x = 5 * sd;
			Bb.Group h1 = head.group("horn_" + s, x, 6, -5).rot(42, 0, -20 * sd);
			h1.add(box("horn_" + s + "_1", x - 2, 6, -7, x + 2, 14, -3, Mat.HORN));
			Bb.Group h2 = h1.group("horn_" + s + "_2", x, 14, -5).rot(26, 0, 4 * sd);
			h2.add(box("horn_" + s + "_2c", x - 1.5, 14, -6.5, x + 1.5, 20, -3.5, Mat.HORN));
			Bb.Group h3 = h2.group("horn_" + s + "_3", x, 20, -5).rot(28, 0, 4 * sd);
			h3.add(box("horn_" + s + "_3c", x - 1, 20, -6, x + 1, 25, -4, Mat.HORN));
			Bb.Group h4 = h3.group("horn_" + s + "_4", x, 25, -5).rot(30, 0, 0);
			h4.add(box("horn_" + s + "_4c", x - 0.5, 25, -5.5, x + 0.5, 29, -4.5, Mat.HORN));
			Bb.Group sh = head.group("shorn_" + s, x * 1.45, 1, -3).rot(70, 0, -25 * sd);
			sh.add(box("shorn_" + s + "_1", x * 1.45 - 1, 1, -4, x * 1.45 + 1, 6, -2, Mat.HORN));
			// piquants de joues, vers l'arrière
			head.add(box("cheek_" + s, x * 1.6 - 1, -1.5, -4, x * 1.6 + 1, 0.5, 3, Mat.HORN).rot(0, 22 * sd, 0, new double[] {x * 1.6, -0.5, -4}));
			head.add(box("cheek2_" + s, x * 1.5 - 0.75, -3.5, -1, x * 1.5 + 0.75, -2, 5, Mat.HORN).rot(10, 18 * sd, 0, new double[] {x * 1.5, -2.7, -1}));
		}
		// crête de piquants, inclinée vers l'arrière
		for (int i = 0; i < 4; i++) {
			double z = -11 + i * 4;
			head.add(box("spike_" + i, -1.1, 6, z, 1.1, 10.5 - i * 0.6, z + 2.2, Mat.HORN).rot(32, 0, 0, new double[] {0, 6, z + 1.1}));
		}
		// crocs du haut (longs et courts en alternance) et deux grands crochets
		for (int sd = -1; sd <= 1; sd += 2) {
			String s = sd < 0 ? "l" : "r";
			for (int i = 0; i < 6; i++) {
				double z = -28.5 + i * 2.5, x = (i < 3 ? 3.5 : 4.6) * sd, len = i % 2 == 0 ? 3.4 : 2.3;
				head.add(box("tooth_" + s + i, x - 0.5, -2 - len, z, x + 0.5, -2, z + 1, Mat.TOOTH));
			}
			head.add(box("fang_" + s, 2 * sd - 0.7, -7.5, -30, 2 * sd + 0.7, -2, -28.6, Mat.TOOTH));
		}
		head.add(box("palate", -4, -2.4, -29.5, 4, -2, -14, Mat.MOUTH));
		// coulures sous le museau, les bajoues et les arcades
		double[][] up = {{-4.2, -26, 3, -2}, {4.2, -21.5, 4, -2}, {-5, -17, 3.5, -2}, {5, -15, 2.5, -2}, {-7.6, -9, 3, -3.6}, {7.6, -6, 4, -3.6},
				{-7.2, -13.5, 2.2, 0.8}, {7.2, -13.5, 2.6, 0.8}};
		for (int i = 0; i < up.length; i++) {
			Bb.Group d = head.group("drip_u" + i, up[i][0], up[i][3], up[i][1]);
			dripCubes(d, "drip_u" + i, up[i][0], up[i][3], up[i][1], up[i][2], 1.4);
		}
		// mâchoire inférieure articulée, langue fourchue (elle s'agite), crocs du bas, barbe de coulures
		Bb.Group jaw = head.group("jaw", 0, -2, -1);
		jaw.add(box("jaw_main", -5, -5, -27, 5, -2, -1, Mat.BELLY));
		jaw.add(box("jaw_tip", -4, -5.5, -29.5, 4, -2, -27, Mat.BELLY));
		jaw.add(box("chin", -3.5, -6.5, -27, 3.5, -5, -11, Mat.BELLY));
		jaw.add(box("mouth_floor", -4, -2.2, -28.5, 4, -1.8, -3, Mat.MOUTH));
		Bb.Group tongue = jaw.group("tongue", 0, -1.8, -6);
		tongue.add(box("tongue_main", -1, -2, -27, 1, -1.3, -6, Mat.TONGUE));
		tongue.add(box("tongue_fork_l", -1.7, -2, -31, -0.5, -1.4, -27, Mat.TONGUE).rot(0, -14, 0, new double[] {-1, -1.7, -27}));
		tongue.add(box("tongue_fork_r", 0.5, -2, -31, 1.7, -1.4, -27, Mat.TONGUE).rot(0, 14, 0, new double[] {1, -1.7, -27}));
		for (int sd = -1; sd <= 1; sd += 2) {
			String s = sd < 0 ? "l" : "r";
			for (int i = 0; i < 5; i++) {
				double z = -27.5 + i * 2.6, x = (i < 2 ? 3 : 4) * sd, len = i % 2 == 0 ? 2.4 : 1.6;
				jaw.add(box("ltooth_" + s + i, x - 0.5, -2, z, x + 0.5, -2 + len, z + 1, Mat.TOOTH));
			}
		}
		double[][] low = {{-2, -24, 6}, {2, -21, 8}, {-1, -16, 5}, {3, -12, 7}, {-3, -9, 5}, {0.5, -5, 6.5}};
		for (int i = 0; i < low.length; i++) {
			Bb.Group d = jaw.group("drip_j" + i, low[i][0], -6.5, low[i][1]);
			dripCubes(d, "drip_j" + i, low[i][0], -6.5, low[i][1], low[i][2], 2.0);
		}
		// segment de cou (instancié par le jeu) : bloc de poison, écailles de ventre, grand piquant dorsal et piquants
		// latéraux inclinés vers l'arrière (vers le corps : +Z) ; coulure de cou
		Bb.Group seg = m.root.group("neck_seg", 0, 0, SEG_Z);
		seg.add(box("seg", -6, -6, SEG_Z - 4, 6, 6, SEG_Z + 4, Mat.GOO));
		seg.add(box("seg_belly", -4.5, -6.7, SEG_Z - 3.5, 4.5, -6, SEG_Z + 3.5, Mat.SCALE));
		seg.add(box("seg_top", -3.5, 6, SEG_Z - 3, 3.5, 6.6, SEG_Z + 3, Mat.SCALE));
		seg.add(box("seg_spike", -1.4, 6, SEG_Z - 2.5, 1.4, 12, SEG_Z + 0.3, Mat.HORN).rot(34, 0, 0, new double[] {0, 6, SEG_Z - 1.1}));
		seg.add(box("seg_side_l", -8.5, 1, SEG_Z - 1, -6, 2.2, SEG_Z + 1.2, Mat.HORN).rot(0, 28, 0, new double[] {-6, 1.6, SEG_Z}));
		seg.add(box("seg_side_r", 6, 1, SEG_Z - 1, 8.5, 2.2, SEG_Z + 1.2, Mat.HORN).rot(0, -28, 0, new double[] {6, 1.6, SEG_Z}));
		Bb.Group nd = m.root.group("neck_drip", 0, -6, SEG_Z + 14);
		dripCubes(nd, "neck_drip", 0, -6, SEG_Z + 14, 7, 2.2);
		anims(m);
		return m;
	}

	/** Coulure en goutte : morceau large en haut, puis plus fin, goutte renflée au bout (pend de (x, y, z) sur len pixels). */
	static void dripCubes(Bb.Group g, String name, double x, double y, double z, double len, double w) {
		double a = len * 0.45, b = len * 0.8;
		g.add(box(name + "_a", x - w / 2, y - a, z - w / 2, x + w / 2, y + 0.2, z + w / 2, Mat.DRIP));
		double w2 = Math.max(0.6, w * 0.5);
		g.add(box(name + "_b", x - w2 / 2, y - b, z - w2 / 2, x + w2 / 2, y - a + 0.1, z + w2 / 2, Mat.DRIP));
		double w3 = Math.max(0.8, w * 0.7);
		g.add(box(name + "_c", x - w3 / 2, y - len, z - w3 / 2, x + w3 / 2, y - b + 0.1, z + w3 / 2, Mat.DRIP));
	}

	static void anims(Bb.Model m) {
		// idle : sifflement, la langue fourchue jaillit deux fois, la tête se tord un peu, les coulures s'étirent
		Bb.Anim idle = m.anim("idle", 3.0, "loop");
		idle.key("jaw", "rotation", 0, -2, 0, 0).key("jaw", "rotation", 0.5, -10, 0, 0).key("jaw", "rotation", 0.9, -4, 0, 0)
				.key("jaw", "rotation", 1.6, -12, 0, 0).key("jaw", "rotation", 2.2, -3, 0, 0).key("jaw", "rotation", 3.0, -2, 0, 0);
		idle.key("tongue", "position", 0, 0, 0, 0, "linear").key("tongue", "position", 0.45, 0, 0, 0, "linear")
				.key("tongue", "position", 0.6, 0, 0, -6, "linear").key("tongue", "position", 0.75, 0, 0, -1, "linear")
				.key("tongue", "position", 0.9, 0, 0, -6, "linear").key("tongue", "position", 1.1, 0, 0, 0, "linear")
				.key("tongue", "position", 3.0, 0, 0, 0, "linear");
		idle.key("tongue", "rotation", 0, 0, 0, 0).key("tongue", "rotation", 0.6, 0, 8, 0).key("tongue", "rotation", 0.9, 0, -8, 0)
				.key("tongue", "rotation", 1.2, 0, 0, 0).key("tongue", "rotation", 3.0, 0, 0, 0);
		idle.key("head", "rotation", 0, 0, 0, 0).key("head", "rotation", 0.8, 4, 6, 5).key("head", "rotation", 1.6, -2, -4, -3)
				.key("head", "rotation", 2.3, 3, -7, 4).key("head", "rotation", 3.0, 0, 0, 0);
		String[] drips = {"drip_u0", "drip_u1", "drip_u2", "drip_u3", "drip_u4", "drip_u5", "drip_u6", "drip_u7", "drip_j0", "drip_j1", "drip_j2",
				"drip_j3", "drip_j4", "drip_j5", "neck_drip"};
		for (int i = 0; i < drips.length; i++) {
			double o = (i * 0.41) % 2.6;
			idle.key(drips[i], "scale", 0, 1, 1, 1).key(drips[i], "scale", Math.max(0.05, o), 1, 1, 1)
					.key(drips[i], "scale", Math.min(2.95, o + 0.5), 1.4, 1.4, 1.4).key(drips[i], "scale", 3.0, 1, 1, 1);
		}
		// roar : la tête recule, se dresse, la gueule s'ouvre en grand, la langue sort, tout tremble, puis elle se rabat
		Bb.Anim roar = m.anim("roar", 1.4, "once");
		roar.key("head", "rotation", 0, 0, 0, 0).key("head", "rotation", 0.2, 24, 0, 0).key("head", "rotation", 0.35, 20, 4, 3)
				.key("head", "rotation", 0.5, 24, -4, -3).key("head", "rotation", 0.65, 20, 4, 3).key("head", "rotation", 0.8, 24, -4, -3)
				.key("head", "rotation", 1.0, 10, 0, 0).key("head", "rotation", 1.15, -8, 0, 0).key("head", "rotation", 1.4, 0, 0, 0);
		roar.key("jaw", "rotation", 0, -4, 0, 0).key("jaw", "rotation", 0.18, -55, 0, 0).key("jaw", "rotation", 0.9, -50, 0, 0)
				.key("jaw", "rotation", 1.15, -8, 0, 0).key("jaw", "rotation", 1.4, -2, 0, 0);
		roar.key("tongue", "position", 0, 0, 0, 0).key("tongue", "position", 0.25, 0, -1.5, -7).key("tongue", "position", 0.9, 0, -1, -6)
				.key("tongue", "position", 1.2, 0, 0, 0);
		roar.key("tongue", "rotation", 0, 0, 0, 0).key("tongue", "rotation", 0.3, -20, 10, 0).key("tongue", "rotation", 0.5, -15, -10, 0)
				.key("tongue", "rotation", 0.7, -20, 10, 0).key("tongue", "rotation", 1.2, 0, 0, 0);
		// bite : gueule déjà grande ouverte, s'ouvre encore, claque, puis la tête secoue sa proie
		Bb.Anim bite = m.anim("bite", 0.9, "once");
		bite.key("jaw", "rotation", 0, -46, 0, 0, "linear").key("jaw", "rotation", 0.22, -58, 0, 0, "linear")
				.key("jaw", "rotation", 0.3, 0, 0, 0, "linear").key("jaw", "rotation", 0.9, -3, 0, 0, "linear");
		bite.key("head", "rotation", 0, 0, 0, 0, "linear").key("head", "rotation", 0.22, 10, 0, 0, "linear")
				.key("head", "rotation", 0.3, -10, 0, 0, "linear").key("head", "rotation", 0.42, -6, 14, 18, "linear")
				.key("head", "rotation", 0.55, -6, -14, -18, "linear").key("head", "rotation", 0.68, -6, 12, 15, "linear")
				.key("head", "rotation", 0.8, -4, -8, -10, "linear").key("head", "rotation", 0.9, 0, 0, 0, "linear");
	}

	/** Cube avec une zone de texture par face (1 pixel de texture par pixel de modèle), peinte selon la matière. */
	static Bb.Cube box(String name, double x1, double y1, double z1, double x2, double y2, double z2, Mat mat) {
		Bb.Cube c = new Bb.Cube(name, new double[] {x1, y1, z1}, new double[] {x2, y2, z2});
		double sx = x2 - x1, sy = y2 - y1, sz = z2 - z1;
		double[][] dims = {{sx, sy}, {sz, sy}, {sx, sy}, {sz, sy}, {sx, sz}, {sx, sz}};
		for (int f = 0; f < 6; f++) {
			int w = Math.max(1, (int) Math.ceil(dims[f][0] - 1e-6)), h = Math.max(1, (int) Math.ceil(dims[f][1] - 1e-6));
			int[] r = alloc(w, h);
			c.face(f, r[0], r[1], r[0] + w, r[1] + h, 0);
			JOBS.add(new Job(r[0], r[1], w, h, mat, f, seedN++));
		}
		return c;
	}

	static Bb.Cube box(String name, double x1, double y1, double z1, double x2, double y2, double z2) {
		return box(name, x1, y1, z1, x2, y2, z2, Mat.GOO);
	}

	/** Rangement des zones de texture en étagères (1 pixel de marge). */
	static int[] alloc(int w, int h) {
		if (ux + w + 1 > TEX) {
			ux = 0;
			uy += rowH + 1;
			rowH = 0;
		}
		if (uy + h > TEX) throw new IllegalStateException("texture pleine");
		int[] r = {ux, uy};
		ux += w + 1;
		rowH = Math.max(rowH, h);
		return r;
	}

	// ================================================================== texture

	static BufferedImage paint(Pal p) {
		BufferedImage im = new BufferedImage(TEX, TEX, BufferedImage.TYPE_INT_ARGB);
		for (Job j : JOBS) {
			Random r = new Random(j.seed() * 7919L + 13);
			switch (j.m()) {
				case GOO -> goo(im, j, p, r, false);
				case BELLY -> goo(im, j, p, r, true);
				case DRIP -> drip(im, j, p);
				case HORN -> horn(im, j, p);
				case TOOTH -> tooth(im, j, p);
				case EYE -> eye(im, j, p);
				case MOUTH -> mouth(im, j, p, r);
				case SCALE -> scale(im, j, p);
				case TONGUE -> tongue(im, j, p);
				case WING -> wing(im, j, p, r);
				case CLOUD -> cloud(im, j, p, r);
				case POOL -> pool(im, j, p, r);
			}
		}
		return im;
	}

	static void px(BufferedImage im, int x, int y, int rgb) {
		if (x >= 0 && y >= 0 && x < im.getWidth() && y < im.getHeight()) im.setRGB(x, y, 0xFF000000 | rgb);
	}

	static int mix(int a, int b, double t) {
		t = Math.max(0, Math.min(1, t));
		int ar = a >> 16 & 255, ag = a >> 8 & 255, ab = a & 255, br = b >> 16 & 255, bg = b >> 8 & 255, bb = b & 255;
		return (int) Math.round(ar + (br - ar) * t) << 16 | (int) Math.round(ag + (bg - ag) * t) << 8 | (int) Math.round(ab + (bb - ab) * t);
	}

	/** Bord d'un pixel plus sombre (lisibilité des cubes, style pixel-art). */
	static void border(BufferedImage im, Job j, int c, double k) {
		if (j.w() < 3 || j.h() < 3) return;
		for (int x = 0; x < j.w(); x++) {
			px(im, j.x() + x, j.y(), mix(im.getRGB(j.x() + x, j.y()) & 0xFFFFFF, c, k));
			px(im, j.x() + x, j.y() + j.h() - 1, mix(im.getRGB(j.x() + x, j.y() + j.h() - 1) & 0xFFFFFF, c, k));
		}
		for (int y = 1; y < j.h() - 1; y++) {
			px(im, j.x(), j.y() + y, mix(im.getRGB(j.x(), j.y() + y) & 0xFFFFFF, c, k));
			px(im, j.x() + j.w() - 1, j.y() + y, mix(im.getRGB(j.x() + j.w() - 1, j.y() + y) & 0xFFFFFF, c, k));
		}
	}

	/**
	 * Poison : dessus clair (reflets, bulles), côtés en dégradé du clair vers le sombre avec des coulures claires qui
	 * débordent du dessus, dessous sombre ; ventre (belly) plus sombre.
	 */
	static void goo(BufferedImage im, Job j, Pal p, Random r, boolean belly) {
		int w = j.w(), h = j.h(), f = j.face();
		int[] dripLen = new int[w];
		for (int x = 0; x < w; x++) {
			dripLen[x] = r.nextDouble() < 0.42 ? 1 + r.nextInt(Math.max(1, (int) (h * 0.7))) : 0;
		}
		for (int y = 0; y < h; y++) {
			double t = h <= 1 ? 0.5 : y / (double) (h - 1);
			for (int x = 0; x < w; x++) {
				int c;
				if (f == 4) {
					c = belly ? mix(p.bellyMid(), p.mid(), 0.5) : mix(p.mid(), p.light(), 0.45 + 0.3 * r.nextDouble());
				} else if (f == 5) {
					c = belly ? p.bellyDark() : mix(p.dark(), p.bellyDark(), 0.5);
				} else {
					c = belly ? mix(p.bellyMid(), p.bellyDark(), t) : t < 0.5 ? mix(p.light(), p.mid(), t * 2) : mix(p.mid(), p.dark(), (t - 0.5) * 2);
					// coulure claire qui descend du bord supérieur, goutte arrondie au bout
					if (y < dripLen[x]) {
						c = mix(belly ? p.mid() : p.light(), p.hi(), y == 0 ? 0.25 : 0);
					} else if (y == dripLen[x] && dripLen[x] > 0) {
						c = mix(p.mid(), p.outline(), 0.35);
					}
				}
				px(im, j.x() + x, j.y() + y, c);
			}
		}
		// bulles (anneau sombre, reflet blanc)
		int bubbles = (w * h) / 40;
		for (int i = 0; i < bubbles; i++) {
			int bx = j.x() + 1 + r.nextInt(Math.max(1, w - 2)), by = j.y() + 1 + r.nextInt(Math.max(1, h - 2));
			int base = im.getRGB(bx, by) & 0xFFFFFF;
			px(im, bx, by, mix(base, p.hi(), 0.6));
			if (w >= 6 && h >= 6) {
				px(im, bx + 1, by, mix(base, p.dark(), 0.35));
				px(im, bx, by + 1, mix(base, p.dark(), 0.35));
			}
		}
		// reflets nets sur le dessus
		if (f == 4 && !belly) {
			for (int i = 0; i < Math.max(1, w * h / 60); i++) {
				int hx = j.x() + r.nextInt(w), hy = j.y() + r.nextInt(h);
				px(im, hx, hy, p.hi());
			}
		}
		border(im, j, p.outline(), 0.55);
	}

	static void drip(BufferedImage im, Job j, Pal p) {
		for (int y = 0; y < j.h(); y++) {
			double t = j.h() <= 1 ? 0.5 : y / (double) (j.h() - 1);
			for (int x = 0; x < j.w(); x++) {
				int c = j.face() == 4 ? p.light() : j.face() == 5 ? p.light() : mix(p.light(), p.mid(), t * 0.8);
				if (x == 0 && j.w() > 1) c = mix(c, p.hi(), 0.5);
				px(im, j.x() + x, j.y() + y, c);
			}
		}
	}

	static void horn(BufferedImage im, Job j, Pal p) {
		for (int y = 0; y < j.h(); y++) {
			double t = j.h() <= 1 ? 0.5 : y / (double) (j.h() - 1);   // 0 = haut (pointe)
			for (int x = 0; x < j.w(); x++) {
				int c = j.face() == 4 ? p.hornLight() : j.face() == 5 ? p.hornDark() : mix(p.hornLight(), p.hornDark(), t * 0.9);
				if (j.h() >= 4 && y % 3 == 2) c = mix(c, p.outline(), 0.35);   // anneaux de corne
				px(im, j.x() + x, j.y() + y, c);
			}
		}
		border(im, j, p.outline(), 0.4);
	}

	static void tooth(BufferedImage im, Job j, Pal p) {
		for (int y = 0; y < j.h(); y++) {
			double t = j.h() <= 1 ? 0.5 : y / (double) (j.h() - 1);
			for (int x = 0; x < j.w(); x++) {
				px(im, j.x() + x, j.y() + y, j.face() >= 4 ? p.tooth() : mix(p.toothDark(), p.tooth(), 0.35 + 0.65 * t));
			}
		}
	}

	static void eye(BufferedImage im, Job j, Pal p) {
		for (int y = 0; y < j.h(); y++) {
			for (int x = 0; x < j.w(); x++) {
				boolean edge = x == 0 || y == 0 || x == j.w() - 1 || y == j.h() - 1;
				px(im, j.x() + x, j.y() + y, edge && j.w() >= 3 && j.h() >= 3 ? p.eyeEdge() : p.eye());
			}
		}
	}

	static void mouth(BufferedImage im, Job j, Pal p, Random r) {
		for (int y = 0; y < j.h(); y++) {
			for (int x = 0; x < j.w(); x++) {
				int c = p.mouth();
				if (r.nextDouble() < 0.12) c = mix(p.mouth(), p.mouthLight(), 0.6);
				px(im, j.x() + x, j.y() + y, c);
			}
		}
		// filets de bave clairs
		if (j.w() > 4) {
			for (int k = 0; k < j.w() / 4; k++) {
				int x = j.x() + 1 + r.nextInt(j.w() - 2);
				for (int y = 0; y < j.h(); y += 2) px(im, x, j.y() + y, p.mid());
			}
		}
	}

	/** Écaille : plaque claire au bord sombre, reflet en haut à gauche. */
	static void scale(BufferedImage im, Job j, Pal p) {
		for (int y = 0; y < j.h(); y++) {
			for (int x = 0; x < j.w(); x++) {
				boolean edge = x == 0 || y == 0 || x == j.w() - 1 || y == j.h() - 1;
				int c = j.face() == 4 ? mix(p.mid(), p.light(), 0.7) : mix(p.mid(), p.dark(), 0.3);
				if (edge && j.w() >= 2 && j.h() >= 2) c = mix(c, p.outline(), 0.55);
				if (x == 1 && y == 1 && j.w() > 2 && j.h() > 2) c = p.hi();
				px(im, j.x() + x, j.y() + y, c);
			}
		}
	}

	/** Membrane d'aile : sombre, veines claires en éventail, bord inférieur qui dégouline (coulures claires). */
	static void wing(BufferedImage im, Job j, Pal p, Random r) {
		int w = j.w(), h = j.h();
		for (int y = 0; y < h; y++) {
			double t = h <= 1 ? 0.5 : y / (double) (h - 1);
			for (int x = 0; x < w; x++) {
				int c = mix(p.mid(), p.dark(), 0.35 + 0.5 * t);
				// veines : rayons qui partent du coin haut-droit (l'épaule)
				double ang = Math.atan2(y + 1, w - x);
				if (Math.abs(Math.sin(ang * 9)) < 0.12) c = mix(c, p.light(), 0.55);
				px(im, j.x() + x, j.y() + y, c);
			}
		}
		for (int x = 0; x < w; x++) {
			int len = r.nextDouble() < 0.5 ? 1 + r.nextInt(Math.max(1, h / 4)) : 0;
			for (int y = h - 1; y >= h - len && y >= 0; y--) px(im, j.x() + x, j.y() + y, mix(p.light(), p.hi(), 0.2));
		}
		border(im, j, p.outline(), 0.6);
	}

	/** Nuage de venin : bouffées claires et sombres en pixel-art. */
	static void cloud(BufferedImage im, Job j, Pal p, Random r) {
		for (int y = 0; y < j.h(); y++) {
			double t = j.h() <= 1 ? 0.5 : y / (double) (j.h() - 1);
			for (int x = 0; x < j.w(); x++) {
				int c = mix(mix(p.light(), p.hi(), 0.3), p.mid(), t * 0.8);
				if (r.nextDouble() < 0.18) c = mix(c, p.hi(), 0.4);
				if (r.nextDouble() < 0.1) c = mix(c, p.dark(), 0.4);
				px(im, j.x() + x, j.y() + y, c);
			}
		}
	}

	/** Nappe de venin au sol : sombre et luisante (reflets, bulles). */
	static void pool(BufferedImage im, Job j, Pal p, Random r) {
		for (int y = 0; y < j.h(); y++) {
			for (int x = 0; x < j.w(); x++) {
				int c = mix(p.dark(), p.mid(), 0.35 + 0.3 * r.nextDouble());
				if (r.nextDouble() < 0.05) c = p.hi();
				else if (r.nextDouble() < 0.08) c = mix(p.light(), p.mid(), 0.4);
				px(im, j.x() + x, j.y() + y, c);
			}
		}
		border(im, j, p.outline(), 0.35);
	}

	/** Langue fourchue : rose-violet (rouge sang en Venom Demon), plus sombre au milieu. */
	static void tongue(BufferedImage im, Job j, Pal p) {
		int base = mix(p.mouthLight(), 0xE070C0, 0.45);
		for (int y = 0; y < j.h(); y++) {
			for (int x = 0; x < j.w(); x++) {
				int c = j.face() == 4 ? mix(base, p.hi(), 0.25) : base;
				if (j.w() >= 3 && x == j.w() / 2) c = mix(c, p.mouth(), 0.4);
				px(im, j.x() + x, j.y() + y, c);
			}
		}
	}

	// ================================================================== aperçus

	static void previews(Bb.Model m, BufferedImage violet, BufferedImage red) throws Exception {
		Render.Pose closed = new Render.Pose();
		closed.get("neck_seg")[6] = 0.0001;
		closed.get("neck_drip")[6] = 0.0001;
		Render.Pose open = new Render.Pose();
		open.get("neck_seg")[6] = 0.0001;
		open.get("neck_drip")[6] = 0.0001;
		open.rot("jaw", -42, 0, 0);
		double[][] views = {{200, 12}, {150, 18}, {90, 8}, {235, 30}};
		String[] names = {"face", "trois_quarts", "profil", "dessus"};
		for (int i = 0; i < views.length; i++) {
			Render.View v = new Render.View();
			v.yaw = views[i][0];
			v.pitch = views[i][1];
			v.scale = 12;
			v.cz = -12;
			v.cy = 2;
			v.bg = 0xFF8CB4E8;
			v.emissive = false;
			ImageIO.write(Render.render(Render.quads(m, i == 1 ? open : closed), 640, 480, v), "png", new File("tools/doku/previews/hydre_" + names[i] + ".png"));
		}
		// version rouge (Venom Demon), gueule ouverte
		Bb.Tex keep = m.textures.get(0);
		m.textures.set(0, new Bb.Tex("doku_hydra_red", red));
		Render.View v = new Render.View();
		v.yaw = 150;
		v.pitch = 18;
		v.scale = 12;
		v.cz = -12;
		v.cy = 2;
		v.bg = 0xFF8CB4E8;
		v.emissive = false;
		ImageIO.write(Render.render(Render.quads(m, open), 640, 480, v), "png", new File("tools/doku/previews/hydre_rouge.png"));
		m.textures.set(0, keep);
		// texture agrandie
		BufferedImage big = new BufferedImage(TEX * 3, TEX * 3, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < TEX * 3; y++) for (int x = 0; x < TEX * 3; x++) big.setRGB(x, y, violet.getRGB(x / 3, y / 3));
		ImageIO.write(big, "png", new File("tools/doku/previews/hydre_texture.png"));
	}
}
