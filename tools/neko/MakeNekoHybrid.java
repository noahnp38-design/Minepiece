import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Random;

import javax.imageio.ImageIO;

/**
 * Neko Neko no Mi, modèle Léopard : forme HYBRIDE refaite en cubes, dans le style d'un modèle Blockbench (aucun Blender).
 *
 * Tout est décrit ici : os (groupes Blockbench, pivots vérifiés), cubes (pose droite de référence), pose de prédateur
 * (rotations des groupes), texture pixel art 256 x 256 peinte texel par texel (2 texels par pixel de modèle partout :
 * densité constante), puis écriture du .bbmodel (ouvrable et modifiable dans Blockbench) et des aperçus de validation.
 *
 * Repère Blockbench : unités = pixels de modèle (16 = 1 bloc), Y vers le haut, le personnage regarde -Z (nord), sa
 * DROITE est en +X. Les mesures des membres sont écrites pour le côté droit (+X) et recopiées en miroir (s = -1).
 *
 * Compiler et lancer depuis la racine du projet :
 *   javac -encoding UTF-8 -d build/tools-neko tools/phoenix/Bb.java tools/phoenix/Render.java tools/neko/MakeNekoHybrid.java
 *   java -cp build/tools-neko MakeNekoHybrid
 * Sorties : tools/neko/models/neko_hybrid.bbmodel, tools/neko/models/neko_hybrid.png, tools/neko/apercus/*.png
 */
public class MakeNekoHybrid {
	static final int TEX = 256;
	static final double PPU = 2.0;   // texels par pixel de modèle

	enum Mat { FUR, CLOTH, BELT, METAL, NOSE, TOOTH, CLAW, EAR, CARD }

	enum Part { HEAD, MUZZLE, JAW, NECK, TORSO, SHOULDER, ARM, FOREARM, HAND, FINGER, THIGH, SHIN, FOOT, TOE, TAIL, PELVIS }

	static final class Meta {
		final Mat mat;
		final Part part;
		final int side;       // +1 droite (+X), -1 gauche, 0 centre
		final Bb.Group group;
		String tag = "";
		int seg = -1;          // queue : numéro du segment
		double segZ0, segLen;  // queue : début et longueur (pose de référence)
		// touffes (plaques) : base, direction de la pointe, axe de la largeur (repère local du cube)
		double[] cardBase, cardTip, cardAcross;
		double cardLen, cardWidth;

		Meta(Mat mat, Part part, int side, Bb.Group group) {
			this.mat = mat;
			this.part = part;
			this.side = side;
			this.group = group;
		}
	}

	static final IdentityHashMap<Bb.Cube, Meta> META = new IdentityHashMap<>();
	static final IdentityHashMap<Bb.Group, Bb.Group> PARENT = new IdentityHashMap<>();
	static final List<Bb.Cube> ORDER = new ArrayList<>();
	static Bb.Group HEAD;

	// ================================================================== palette (du plus sombre au plus clair)

	static final int[] GOLD = {0x4A2A12, 0x7A4519, 0xA9631F, 0xCF842B, 0xE3A443, 0xF0C46B};
	static final int[] SAND = {0x76552E, 0xA67C45, 0xCCA262, 0xE2BE7E, 0xEFD49C, 0xF8E7BE};
	static final int[] CREAM = {0xA08259, 0xC8A877, 0xE3C99A, 0xF2E0BA, 0xFAEFD6, 0xFFF9EA};
	static final int[] DARK = {0x110A06, 0x1C120B, 0x2B1B10, 0x40291A};
	static final int[] ROS = {0x7A3D11, 0x965016, 0xAE5C1A, 0xC26B1F};
	static final int[] CLOTH = {0x1A120E, 0x281C16, 0x37271F, 0x483429, 0x5C4434, 0x735742};
	static final int[] LEATHER = {0x22150D, 0x372214, 0x4F321D, 0x6A4428, 0x845734};
	static final int[] METAL = {0x3E3A30, 0x5E5847, 0x857C61, 0xAEA27E, 0xD2C59C};
	static final int[] PAD = {0x241918, 0x382824, 0x4E3832, 0x6A4C43};
	static final int[] NOSE = {0x0E0A09, 0x1A1312, 0x2A201E, 0x46383A};
	static final int[] TOOTH = {0xB8AA88, 0xD6CBB0, 0xEDE6D3, 0xFFFCF2};
	static final int[] CLAW = {0x0B0A0C, 0x17151A, 0x26232B, 0x3C3843, 0x57525F};
	static final int[] MOUTH = {0x2E0A0B, 0x4A1314, 0x6A1F20, 0x8A2E2E};
	static final int[] EYE = {0x8A5A06, 0xC88E0E, 0xF2C21A, 0xFFE15A, 0xFFF4B0};
	static final int[] EARIN = {0xB08A7A, 0xCDA898, 0xE4C8B8, 0xF4E4D8};

	// ================================================================== construction

	static Bb.Group grp(Bb.Group parent, String name, double x, double y, double z, double rx, double ry, double rz) {
		Bb.Group g = parent.group(name, x, y, z).rot(rx, ry, rz);
		PARENT.put(g, parent);
		return g;
	}

	/** Groupe d'un membre : coordonnées écrites pour le côté droit (+X), recopiées en miroir pour s = -1. */
	static Bb.Group sg(Bb.Group parent, String name, int s, double x, double y, double z, double rx, double ry, double rz) {
		return grp(parent, (s > 0 ? "right_" : "left_") + name, s * x, y, z, rx, s * ry, s * rz);
	}

	static Bb.Cube cube(Bb.Group g, String name, double x1, double y1, double z1, double x2, double y2, double z2, Mat mat, Part part, int side) {
		Bb.Cube c = new Bb.Cube(name, new double[] {Math.min(x1, x2), Math.min(y1, y2), Math.min(z1, z2)},
				new double[] {Math.max(x1, x2), Math.max(y1, y2), Math.max(z1, z2)});
		c.origin = g.origin.clone();
		g.add(c);
		META.put(c, new Meta(mat, part, side, g));
		ORDER.add(c);
		return c;
	}

	static Bb.Cube sc(Bb.Group g, String name, int s, double xa, double y1, double z1, double xb, double y2, double z2, Mat mat, Part part) {
		return cube(g, (s > 0 ? "right_" : "left_") + name, s * xa, y1, z1, s * xb, y2, z2, mat, part, s);
	}

	static Bb.Cube rot(Bb.Cube c, int s, double rx, double ry, double rz, double ox, double oy, double oz) {
		return c.rot(rx, s * ry, s * rz, new double[] {s * ox, oy, oz});
	}

	static Bb.Cube tag(Bb.Cube c, String t) {
		META.get(c).tag = t;
		return c;
	}

	static Bb.Model build() {
		Bb.Model m = new Bb.Model("neko_hybrid", TEX, TEX);
		Mat F = Mat.FUR;
		Bb.Group root = grp(m.root, "root", 0, 0, 0, 0, 0, 0);

		// ---------------------------------------------------------------- bassin (short déchiré + ceinture)
		Bb.Group pelvis = grp(root, "pelvis", 0, 24, 0.5, -8, 0, 0);
		cube(pelvis, "shorts_hips", -6.25, 21, -3.5, 6.25, 26.5, 4.5, Mat.CLOTH, Part.PELVIS, 0);
		cube(pelvis, "shorts_seat", -5.5, 20, 3, 5.5, 25, 5.5, Mat.CLOTH, Part.PELVIS, 0);
		cube(pelvis, "shorts_crotch", -2.25, 19.5, -3, 2.25, 21.5, 3, Mat.CLOTH, Part.PELVIS, 0);
		cube(pelvis, "belt", -6.75, 25.5, -4, 6.75, 27, 5, Mat.BELT, Part.PELVIS, 0);
		cube(pelvis, "buckle", -1.25, 25.25, -4.5, 1.25, 27.25, -4, Mat.METAL, Part.PELVIS, 0);

		// ---------------------------------------------------------------- ventre (taille fine)
		Bb.Group torso = grp(pelvis, "torso", 0, 27, 0.5, -6, 0, 0);
		cube(torso, "abdomen", -5.5, 26.5, -3, 5.5, 33, 4, F, Part.TORSO, 0);
		for (int s = 1; s >= -1; s -= 2) {
			sc(torso, "oblique", s, 5, 27, -2.5, 6.5, 32.5, 3, F, Part.TORSO);
			sc(torso, "lower_back", s, 0.5, 27.5, 4, 4.5, 32.5, 5, F, Part.TORSO);
			for (int r = 0; r < 3; r++) {
				double y0 = 27.5 + r * 1.75;
				sc(torso, "abs" + (r + 1), s, 0.25, y0, -3.5, r == 2 ? 2.75 : 2.25, y0 + 1.5, -3, F, Part.TORSO);
			}
		}

		// ---------------------------------------------------------------- poitrine en V
		Bb.Group chest = grp(torso, "chest", 0, 32.5, 0.5, -10, 0, 0);
		cube(chest, "ribcage", -7.5, 32.5, -4, 7.5, 42.5, 5, F, Part.TORSO, 0);
		cube(chest, "back_upper", -7, 35.5, 4.75, 7, 42.5, 6.25, F, Part.TORSO, 0);
		cube(chest, "trap_center", -4.25, 42, -1.5, 4.25, 44.5, 5.5, F, Part.TORSO, 0);
		for (int s = 1; s >= -1; s -= 2) {
			rot(sc(chest, "lat", s, 7, 33.5, -2.25, 10, 41.5, 4.75, F, Part.TORSO), s, 0, 0, -10, 7.5, 33.5, 1.25);
			rot(sc(chest, "pec", s, 0.25, 36.5, -6, 7.75, 41.5, -4, F, Part.TORSO), s, 0, -8, 0, 0.25, 39, -5);
			rot(sc(chest, "pec_low", s, 0.5, 35.5, -5.5, 7, 36.5, -4, F, Part.TORSO), s, 0, -8, 0, 0.25, 39, -5);
			for (int k = 0; k < 2; k++) {
				sc(chest, "serratus" + (k + 1), s, 7, 33.75 + 1.5 * k, -3.5, 8, 34.75 + 1.5 * k, -1, F, Part.TORSO);
			}
			rot(sc(chest, "trap", s, 3, 41, -1.5, 9.5, 44, 5.5, F, Part.TORSO), s, 0, 0, -16, 3, 44, 2);
		}

		// ---------------------------------------------------------------- cou et tête de léopard
		Bb.Group neck = grp(chest, "neck", 0, 42, -0.5, 10, 0, 0);
		cube(neck, "neck", -3.5, 40.5, -4.5, 3.5, 45.5, 1.5, F, Part.NECK, 0);

		// Tête de léopard : crâne large, collerette de joues, museau en relief avec le nez noir sur le dessus, babines,
		// crocs, mâchoire articulée, arcades sourcilières en colère, oreilles arrondies en marches.
		Bb.Group head = grp(neck, "head", 0, 44.5, -3, 12, 0, 0);
		HEAD = head;
		tag(cube(head, "skull", -5, 45, -10, 5, 52, -2, F, Part.HEAD, 0), "skull");
		cube(head, "skull_top", -4, 52, -9, 4, 53, -3, F, Part.HEAD, 0);
		cube(head, "occiput", -4, 45.5, -2, 4, 51, -1, F, Part.HEAD, 0);
		tag(cube(head, "muzzle", -2.5, 43.5, -13.5, 2.5, 46.5, -10, F, Part.MUZZLE, 0), "muzzle");
		tag(cube(head, "bridge", -1.5, 46.5, -12, 1.5, 48, -9.5, F, Part.HEAD, 0), "bridge nospot");
		cube(head, "nose", -1, 45.5, -14, 1, 47, -13, Mat.NOSE, Part.HEAD, 0);
		for (int s = 1; s >= -1; s -= 2) {
			tag(rot(sc(head, "ruff", s, 5, 43.5, -8, 7, 48.5, -3, F, Part.HEAD), s, 0, 12, 0, 5, 46, -8), "ruff");
			tag(rot(sc(head, "ruff_low", s, 4.5, 42, -7.5, 6, 44, -3.5, F, Part.HEAD), s, 0, 12, 18, 4.5, 44, -7.5), "ruff");
			tag(sc(head, "lip", s, 1.5, 43, -13, 3, 44, -10.5, F, Part.MUZZLE), "lip");
			tag(rot(sc(head, "brow", s, 0.5, 49.5, -11, 4.5, 50.5, -9.5, F, Part.HEAD), s, 0, 0, 12, 0.5, 50, -10.25), "brow");
			sc(head, "fang", s, 1.25, 42.5, -13.5, 1.75, 44, -13, Mat.TOOTH, Part.HEAD);
			tag(rot(sc(head, "tuft_a", s, 6.5, 42.5, -6.5, 7.5, 45.5, -4, F, Part.HEAD), s, 0, 12, 28, 6.5, 45.5, -5), "tuft");
			tag(rot(sc(head, "tuft_b", s, 5.5, 41.5, -6.5, 6.5, 43.5, -4.5, F, Part.HEAD), s, 0, 12, 42, 5.5, 43.5, -5.5), "tuft");
			Bb.Group ear = sg(head, "ear", s, 3.5, 52, -6.5, 8, -22, -12);
			tag(sc(ear, "ear_base", s, 2, 51.5, -7.25, 5, 54, -5.75, Mat.EAR, Part.HEAD), "ear_base");
			tag(sc(ear, "ear_mid", s, 2.5, 54, -7, 4.5, 55, -5.75, Mat.EAR, Part.HEAD), "ear_mid");
			tag(sc(ear, "ear_tip", s, 3, 55, -7, 4, 55.5, -6, Mat.EAR, Part.HEAD), "ear_tip");
		}
		Bb.Group jaw = grp(head, "jaw", 0, 44, -5.5, -3, 0, 0);
		cube(jaw, "jaw", -2, 42, -13, 2, 43.5, -9, F, Part.JAW, 0);
		cube(jaw, "jaw_back", -3, 42.5, -10, 3, 44.5, -6.5, F, Part.JAW, 0);
		cube(jaw, "chin", -1.5, 41.5, -12.5, 1.5, 42, -10, F, Part.JAW, 0);
		for (int s = 1; s >= -1; s -= 2) {
			sc(jaw, "fang_low", s, 0.75, 43.25, -12.75, 1.25, 44.25, -12.25, Mat.TOOTH, Part.JAW);
		}

		// ---------------------------------------------------------------- bras
		for (int s = 1; s >= -1; s -= 2) {
			Bb.Group sh = sg(chest, "shoulder", s, 7.5, 41, 0.5, 0, 6, 0);
			sc(sh, "deltoid", s, 8.5, 35.5, -3.5, 14, 42, 4, F, Part.SHOULDER);
			sc(sh, "delt_cap", s, 9, 42, -2.75, 13.5, 43.5, 3.25, F, Part.SHOULDER);
			sc(sh, "delt_front", s, 9.5, 36.5, -4.5, 13.5, 41, -3.5, F, Part.SHOULDER);
			sc(sh, "delt_rear", s, 9.5, 36.5, 4, 13.5, 40.5, 4.5, F, Part.SHOULDER);
			sc(sh, "delt_low", s, 9.5, 34.5, -2.5, 13, 35.5, 3, F, Part.SHOULDER);

			Bb.Group ua = sg(sh, "upper_arm", s, 11.25, 39, 0.5, 20, 0, 6);
			sc(ua, "humerus", s, 8.75, 29, -2.25, 13.75, 37.5, 3.25, F, Part.ARM);
			sc(ua, "bicep", s, 9.25, 30.5, -3.25, 13.25, 35.5, -2.25, F, Part.ARM);
			sc(ua, "tricep", s, 9, 30, 3, 13.5, 36.5, 4.5, F, Part.ARM);

			Bb.Group fa = sg(ua, "forearm", s, 11.25, 29.5, 0.5, 14, 0, 0);
			sc(fa, "forearm_up", s, 8, 23.5, -2.75, 14.5, 30, 3.75, F, Part.FOREARM);
			sc(fa, "forearm_low", s, 8.75, 19.5, -2.25, 13.75, 23.5, 3.25, F, Part.FOREARM);
			sc(fa, "forearm_out", s, 14.5, 24, -2, 15, 29, 3, F, Part.FOREARM);
			tag(rot(sc(fa, "elbow_tuft", s, 10.5, 26.5, 3.75, 12, 29.5, 5.25, F, Part.FOREARM), s, 35, 0, 0, 11.25, 29.5, 3.75), "tuft nospot");

			// Main : paume large tournée vers l'arrière, 4 doigts en 2 phalanges, pouce, griffes noires courbes en 2 cubes
			Bb.Group hand = sg(fa, "hand", s, 11.25, 19.75, 0.5, -4, 30, 0);
			sc(hand, "palm", s, 9.25, 14.5, -2.5, 13.25, 20, 3.5, F, Part.HAND);
			sc(hand, "hand_back", s, 13.25, 15, -2, 13.75, 19.5, 3, F, Part.HAND);
			double[] zc = {-1.85, -0.3, 1.25, 2.8};
			double[] lp = {2.5, 3.0, 2.5, 2.0}, ld = {2.0, 2.0, 2.0, 1.5};
			for (int k = 0; k < 4; k++) {
				// jointures : une bosse par doigt au bas du dos de la main
				sc(hand, "knuckle" + (k + 1), s, 12, 14, zc[k] - 0.6, 13.5, 15, zc[k] + 0.6, F, Part.HAND);
			}
			for (int k = 0; k < 4; k++) {
				String fn = "finger" + (k + 1);
				Bb.Group f1 = sg(hand, fn, s, 11.25, 14.75, zc[k], 0, 0, -20);
				double h1 = lp[k] + 0.5;
				sc(f1, fn + "_base", s, 10.5, 15 - h1, zc[k] - 0.75, 12, 15, zc[k] + 0.75, F, Part.FINGER);
				double py = 15 - h1 + 0.25;
				Bb.Group f2 = sg(f1, fn + "_tip", s, 11.25, py, zc[k], 0, 0, -30);
				double bot = py - ld[k];
				sc(f2, fn + "_end", s, 10.75, bot, zc[k] - 0.5, 11.75, py + 0.5, zc[k] + 0.5, F, Part.FINGER);
				double cy = bot + 0.25;
				rot(sc(f2, fn + "_claw", s, 10.75, cy - 1.5, zc[k] - 0.25, 11.75, cy, zc[k] + 0.25, Mat.CLAW, Part.FINGER), s, 0, 0, -15, 11.25, cy, zc[k]);
				rot(sc(f2, fn + "_claw_tip", s, 10.5, cy - 2.5, zc[k] - 0.25, 11, cy - 1.5, zc[k] + 0.25, Mat.CLAW, Part.FINGER), s, 0, 0, -35, 11.25, cy, zc[k]);
			}
			Bb.Group th = sg(hand, "thumb", s, 10, 18.5, -2.5, 20, 0, -15);
			sc(th, "thumb_base", s, 9.25, 15.5, -3.75, 10.75, 18.5, -2.25, F, Part.FINGER);
			Bb.Group th2 = sg(th, "thumb_tip", s, 10, 15.75, -3, 0, 0, -20);
			sc(th2, "thumb_end", s, 9.5, 13.5, -3.5, 10.5, 16, -2.5, F, Part.FINGER);
			rot(sc(th2, "thumb_claw", s, 9.5, 12, -3.25, 10.5, 13.5, -2.75, Mat.CLAW, Part.FINGER), s, 0, 0, -15, 10, 13.75, -3);
		}

		// ---------------------------------------------------------------- jambes digitigrades
		for (int s = 1; s >= -1; s -= 2) {
			Bb.Group th = sg(pelvis, "thigh", s, 4.25, 23.5, 0.5, 28, -8, 5);
			tag(sc(th, "shorts_leg", s, 0.25, 16.75, -4.5, 8.75, 24.25, 5, Mat.CLOTH, Part.THIGH), "shorts_leg");
			sc(th, "thigh", s, 1, 14.5, -3.5, 8, 19.5, 4, F, Part.THIGH);
			sc(th, "thigh_front", s, 1.5, 14.75, -4, 7.5, 17.75, -3.5, F, Part.THIGH);

			Bb.Group sn = sg(th, "shin", s, 4.5, 14.75, 0.5, -50, 0, 0);
			sc(sn, "knee", s, 2.5, 12.5, -3.5, 6.5, 15.5, -2.5, F, Part.SHIN);
			sc(sn, "shin", s, 2.25, 8.5, -2.25, 6.75, 15, 2.25, F, Part.SHIN);
			sc(sn, "calf", s, 2.5, 10.5, 2.25, 6.5, 15, 3.75, F, Part.SHIN);

			Bb.Group ft = sg(sn, "foot", s, 4.5, 8.75, 1, 55, 0, 0);
			sc(ft, "metatarsal", s, 2.75, 2, -1, 6.25, 9, 2.5, F, Part.FOOT);
			sc(ft, "heel", s, 3, 6.75, 2.5, 6, 9.25, 3.5, F, Part.FOOT);

			Bb.Group to = sg(ft, "toes", s, 4.5, 2.25, -0.5, -25, 0, 0);
			tag(sc(to, "paw", s, 2, 0, -4.5, 7, 2.5, 0.5, F, Part.TOE), "paw");
			double[][] xs = {{2, 3}, {3.25, 4.25}, {4.75, 5.75}, {6, 7}};
			double[] zf = {-6.5, -7, -7, -6.5};
			for (int k = 0; k < 4; k++) {
				sc(to, "toe" + (k + 1), s, xs[k][0], 0, zf[k], xs[k][1], 2, -4.5, F, Part.TOE);
				double xc = (xs[k][0] + xs[k][1]) / 2;
				rot(sc(to, "toe" + (k + 1) + "_claw", s, xc - 0.25, 0.25, zf[k] - 0.75, xc + 0.25, 1.25, zf[k] + 0.25, Mat.CLAW, Part.TOE), s, -25, 0, 0, xc, 1.25, zf[k]);
			}
		}

		// ---------------------------------------------------------------- queue (10 segments, ~1,7 bloc)
		double[] tt = {3.5, 3.5, 3, 3, 3, 2.5, 2.5, 2, 2, 2};
		double[] tl = {3, 3, 3, 3, 2.5, 2.5, 2.5, 2.5, 2.5, 2.5};
		double[] trx = {38, 14, 8, 2, -6, -10, -14, -16, -16, -14};
		double[] tryy = {4, 4, 3, 2, 0, -2, -3, -4, -4, -4};
		Bb.Group prev = pelvis;
		double z0 = 4.75, ty = 23.75;
		for (int i = 0; i < 10; i++) {
			String n = String.format(Locale.ROOT, "tail_%02d", i + 1);
			Bb.Group tg = grp(prev, n, 0, ty, z0, trx[i], tryy[i], 0);
			double h = tt[i] / 2;
			Bb.Cube c = cube(tg, n, -h, ty - h, z0 - 0.5, h, ty + h, z0 + tl[i], F, Part.TAIL, 0);
			Meta mt = META.get(c);
			mt.seg = i;
			mt.segZ0 = z0;
			mt.segLen = tl[i];
			prev = tg;
			z0 += tl[i];
		}
		return m;
	}

	/** Plaque de fourrure : base, direction de la pointe (longueur), direction de la largeur (largeur), repère local. */
	static void card(Bb.Cube c, double bx, double by, double bz, double tx, double ty, double tz, double len, double ax, double ay, double az, double wid) {
		Meta mt = META.get(c);
		mt.cardBase = new double[] {bx, by, bz};
		mt.cardTip = new double[] {tx, ty, tz};
		mt.cardAcross = new double[] {ax, ay, az};
		mt.cardLen = len;
		mt.cardWidth = wid;
	}

	// ================================================================== géométrie des cubes

	static double[][] rotMat(Bb.Cube c) {
		double[] m = Render.rzyx(c.rot[0], c.rot[1], c.rot[2]);
		return new double[][] {{m[0], m[1], m[2]}, {m[4], m[5], m[6]}, {m[8], m[9], m[10]}};
	}

	static double[] toWorld(Bb.Cube c, double[][] r, double[] p) {
		double x = p[0] - c.origin[0], y = p[1] - c.origin[1], z = p[2] - c.origin[2];
		return new double[] {r[0][0] * x + r[0][1] * y + r[0][2] * z + c.origin[0], r[1][0] * x + r[1][1] * y + r[1][2] * z + c.origin[1],
				r[2][0] * x + r[2][1] * y + r[2][2] * z + c.origin[2]};
	}

	static double[] dirWorld(double[][] r, double[] d) {
		return new double[] {r[0][0] * d[0] + r[0][1] * d[1] + r[0][2] * d[2], r[1][0] * d[0] + r[1][1] * d[1] + r[1][2] * d[2],
				r[2][0] * d[0] + r[2][1] * d[1] + r[2][2] * d[2]};
	}

	static double[] toLocal(Bb.Cube c, double[][] r, double[] p) {
		double x = p[0] - c.origin[0], y = p[1] - c.origin[1], z = p[2] - c.origin[2];
		return new double[] {r[0][0] * x + r[1][0] * y + r[2][0] * z + c.origin[0], r[0][1] * x + r[1][1] * y + r[2][1] * z + c.origin[1],
				r[0][2] * x + r[1][2] * y + r[2][2] * z + c.origin[2]};
	}

	/** Distance signée d'un point du monde (pose de référence) à un cube (négative dedans). */
	static double sd(Bb.Cube c, double[] p) {
		double[] q = toLocal(c, rotMat(c), p);
		double dx = Math.max(c.from[0] - q[0], q[0] - c.to[0]);
		double dy = Math.max(c.from[1] - q[1], q[1] - c.to[1]);
		double dz = Math.max(c.from[2] - q[2], q[2] - c.to[2]);
		double ox = Math.max(dx, 0), oy = Math.max(dy, 0), oz = Math.max(dz, 0);
		return Math.sqrt(ox * ox + oy * oy + oz * oz) + Math.min(Math.max(dx, Math.max(dy, dz)), 0);
	}

	static final double[][] NORMALS = {{0, 0, -1}, {1, 0, 0}, {0, 0, 1}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}};

	/** Point d'une face (s le long de u, t le long de v), repère local, mêmes coins que le moteur (Render.faceCorners). */
	static double[] facePoint(Bb.Cube c, int f, double s, double t) {
		double[][] k = Render.faceCorners(f, c.from, c.to);
		return new double[] {k[0][0] + s * (k[1][0] - k[0][0]) + t * (k[3][0] - k[0][0]), k[0][1] + s * (k[1][1] - k[0][1]) + t * (k[3][1] - k[0][1]),
				k[0][2] + s * (k[1][2] - k[0][2]) + t * (k[3][2] - k[0][2])};
	}

	static int[] faceSize(Bb.Cube c, int f) {
		double[][] k = Render.faceCorners(f, c.from, c.to);
		double w = dist(k[0], k[1]), h = dist(k[0], k[3]);
		return new int[] {(int) Math.round(w * PPU), (int) Math.round(h * PPU)};
	}

	static double dist(double[] a, double[] b) {
		double x = a[0] - b[0], y = a[1] - b[1], z = a[2] - b[2];
		return Math.sqrt(x * x + y * y + z * z);
	}

	static boolean opaqueOccluder(Bb.Cube c) {
		Meta m = META.get(c);
		return m.mat != Mat.CARD && !m.tag.contains("shorts_leg");
	}

	/** Face entièrement cachée dans un autre cube du MÊME os (ne bouge jamais par rapport à lui) : supprimée. */
	static boolean hidden(Bb.Cube c, int f) {
		Meta mt = META.get(c);
		double[][] r = rotMat(c);
		double[] n = dirWorld(r, NORMALS[f]);
		for (double s : new double[] {0.08, 0.5, 0.92}) {
			for (double t : new double[] {0.08, 0.5, 0.92}) {
				double[] p = toWorld(c, r, facePoint(c, f, s, t));
				for (int k = 0; k < 3; k++) p[k] += n[k] * 0.05;
				boolean in = false;
				for (Object o : mt.group.children) {
					if (o instanceof Bb.Cube oc && oc != c && opaqueOccluder(oc) && sd(oc, p) < -0.01) {
						in = true;
						break;
					}
				}
				if (!in) return false;
			}
		}
		return true;
	}

	// ================================================================== bruit

	static double hash(long x) {
		x ^= x >>> 33;
		x *= 0xff51afd7ed558ccdL;
		x ^= x >>> 33;
		x *= 0xc4ceb9fe1a85ec53L;
		x ^= x >>> 33;
		return (x >>> 11) * 0x1.0p-53;
	}

	static double h3(long a, long b, long c, long seed) {
		return hash(a * 73856093L ^ b * 19349663L ^ c * 83492791L ^ seed * 2654435761L);
	}

	static double vnoise(double x, double y, double z, long seed) {
		long xi = (long) Math.floor(x), yi = (long) Math.floor(y), zi = (long) Math.floor(z);
		double fx = x - xi, fy = y - yi, fz = z - zi;
		fx = fx * fx * (3 - 2 * fx);
		fy = fy * fy * (3 - 2 * fy);
		fz = fz * fz * (3 - 2 * fz);
		double r = 0;
		for (int dz = 0; dz < 2; dz++)
			for (int dy = 0; dy < 2; dy++)
				for (int dx = 0; dx < 2; dx++) {
					double w = (dx == 0 ? 1 - fx : fx) * (dy == 0 ? 1 - fy : fy) * (dz == 0 ? 1 - fz : fz);
					r += w * h3(xi + dx, yi + dy, zi + dz, seed);
				}
		return r;
	}

	static double sm(double a, double b, double x) {
		double t = Math.max(0, Math.min(1, (x - a) / (b - a)));
		return t * t * (3 - 2 * t);
	}

	static int clamp(int v, int lo, int hi) {
		return Math.max(lo, Math.min(hi, v));
	}

	static final double[] BAYER = {-0.375, 0.125, 0.375, -0.125};

	// ================================================================== motifs (rosettes et taches)

	static final class Center {
		final int type;          // 1 rosette, 2 petite tache, 3 tache
		final double[] p;
		final List<double[][]> caps = new ArrayList<>();   // capsules {a, b, {rayon}}
		double rr, rb;           // rosette : rayon de l'anneau, épaisseur des taches

		Center(int type, double[] p) {
			this.type = type;
			this.p = p;
		}
	}

	static final class Texel {
		final double[] p, n, tu, tv;
		Texel(double[] p, double[] n, double[] tu, double[] tv) {
			this.p = p;
			this.n = n;
			this.tu = tu;
			this.tv = tv;
		}
	}

	/** Centres de motifs par os. */
	static final IdentityHashMap<Bb.Group, List<Center>> CENTERS = new IdentityHashMap<>();

	static int patType(Meta mt) {
		if (mt.mat != Mat.FUR || mt.tag.contains("nospot")) return 0;
		return switch (mt.part) {
			case TORSO, NECK, SHOULDER, ARM, THIGH, FOREARM, SHIN -> 1;
			case TAIL -> mt.seg <= 5 ? 1 : 0;
			case HEAD -> 2;
			case HAND, FOOT -> 3;
			case TOE -> mt.tag.contains("paw") ? 3 : 0;
			default -> 0;
		};
	}

	static void placeCenters(Bb.Group g, List<Texel> cand, int type, boolean tail) {
		Random rng = new Random(g.name.hashCode() * 31L + type);
		Collections.shuffle(cand, rng);
		double minD = switch (type) {
			case 1 -> tail ? 2.4 : 2.8;
			case 2 -> 1.5;
			default -> 1.9;
		};
		List<Center> out = CENTERS.computeIfAbsent(g, k -> new ArrayList<>());
		for (Texel t : cand) {
			boolean ok = true;
			for (Center c : out) {
				if (dist(c.p, t.p) < minD) {
					ok = false;
					break;
				}
			}
			if (!ok) continue;
			// centre posé sur un coin de texel : taches nettes de 2 x 2 pixels au moins (pas de croix)
			double[] cp = {t.p[0] + 0.25 * (t.tu[0] + t.tv[0]), t.p[1] + 0.25 * (t.tu[1] + t.tv[1]), t.p[2] + 0.25 * (t.tu[2] + t.tv[2])};
			Center c = new Center(type, cp);
			if (type == 1) {
				double sc = tail ? 0.78 : 1.0;
				c.rr = (0.85 + 0.25 * rng.nextDouble()) * sc;
				c.rb = 0.36 + 0.1 * rng.nextDouble();
				int nb = 3 + rng.nextInt(3);
				double a0 = rng.nextDouble() * Math.PI * 2;
				double stretch = 1 + 0.3 * rng.nextDouble();
				double sa = rng.nextDouble() * Math.PI;
				for (int k = 0; k < nb; k++) {
					double sector = Math.PI * 2 / nb;
					double a = a0 + k * sector + (rng.nextDouble() - 0.5) * 0.3;
					double span = sector * (0.5 + 0.28 * rng.nextDouble());
					double[][] pts = new double[3][];
					for (int q = 0; q < 3; q++) {
						double aa = a + span * (q / 2.0 - 0.5);
						double ex = Math.cos(aa), ey = Math.sin(aa);
						// ellipse étirée dans une direction au hasard
						double px = ex * Math.cos(sa) + ey * Math.sin(sa), py = -ex * Math.sin(sa) + ey * Math.cos(sa);
						px *= stretch;
						ex = px * Math.cos(sa) - py * Math.sin(sa);
						ey = px * Math.sin(sa) + py * Math.cos(sa);
						pts[q] = new double[] {cp[0] + c.rr * (ex * t.tu[0] + ey * t.tv[0]), cp[1] + c.rr * (ex * t.tu[1] + ey * t.tv[1]),
								cp[2] + c.rr * (ex * t.tu[2] + ey * t.tv[2])};
					}
					c.caps.add(new double[][] {pts[0], pts[1], {c.rb}});
					c.caps.add(new double[][] {pts[1], pts[2], {c.rb}});
				}
			} else {
				double r = type == 2 ? 0.42 + 0.16 * rng.nextDouble() : 0.5 + 0.22 * rng.nextDouble();
				double len = rng.nextDouble() * (type == 2 ? 0.6 : 0.8);
				double a = rng.nextDouble() * Math.PI * 2;
				double ex = Math.cos(a) * len / 2, ey = Math.sin(a) * len / 2;
				double[] a1 = {cp[0] - ex * t.tu[0] - ey * t.tv[0], cp[1] - ex * t.tu[1] - ey * t.tv[1], cp[2] - ex * t.tu[2] - ey * t.tv[2]};
				double[] b1 = {cp[0] + ex * t.tu[0] + ey * t.tv[0], cp[1] + ex * t.tu[1] + ey * t.tv[1], cp[2] + ex * t.tu[2] + ey * t.tv[2]};
				c.caps.add(new double[][] {a1, b1, {r}});
				if (rng.nextDouble() < 0.3) {
					// tache double (deux taches soudées)
					double b = a + 1.2 + rng.nextDouble();
					double[] c2 = {b1[0] + 0.45 * (Math.cos(b) * t.tu[0] + Math.sin(b) * t.tv[0]), b1[1] + 0.45 * (Math.cos(b) * t.tu[1] + Math.sin(b) * t.tv[1]),
							b1[2] + 0.45 * (Math.cos(b) * t.tu[2] + Math.sin(b) * t.tv[2])};
					c.caps.add(new double[][] {b1, c2, {r * 0.8}});
				}
			}
			out.add(c);
		}
	}

	static double segDist(double[] p, double[] a, double[] b) {
		double abx = b[0] - a[0], aby = b[1] - a[1], abz = b[2] - a[2];
		double apx = p[0] - a[0], apy = p[1] - a[1], apz = p[2] - a[2];
		double l2 = abx * abx + aby * aby + abz * abz;
		double t = l2 < 1e-12 ? 0 : Math.max(0, Math.min(1, (apx * abx + apy * aby + apz * abz) / l2));
		double x = apx - t * abx, y = apy - t * aby, z = apz - t * abz;
		return Math.sqrt(x * x + y * y + z * z);
	}

	/** 0 rien, 1 noir (tache, anneau), 2 coeur de rosette (orangé plus sombre). */
	static int pattern(Meta mt, double[] p, double vw) {
		List<Center> cs = CENTERS.get(mt.group);
		if (cs == null) return 0;
		boolean inside = false;
		for (Center c : cs) {
			double d = dist(p, c.p);
			if (d > 2.4) continue;
			if (c.type == 1) {
				if (vw > 0.62) {
					if (d < 0.5) return 1;
					continue;
				}
				for (double[][] cap : c.caps) if (segDist(p, cap[0], cap[1]) < cap[2][0]) return 1;
				if (d < c.rr - c.rb * 0.55) inside = true;
			} else {
				if (vw > (c.type == 2 ? 0.55 : 0.62)) continue;   // joues, menton, paumes et dessous des pieds blancs : pas de taches
				for (double[][] cap : c.caps) if (segDist(p, cap[0], cap[1]) < cap[2][0]) return 1;
			}
		}
		return inside ? 2 : 0;
	}

	// ================================================================== peinture

	static final IdentityHashMap<Bb.Cube, List<Bb.Cube>> NEAR = new IdentityHashMap<>();

	static List<Bb.Cube> near(Bb.Cube c) {
		return NEAR.computeIfAbsent(c, k -> {
			Meta mt = META.get(c);
			List<Bb.Cube> out = new ArrayList<>();
			for (Bb.Cube o : ORDER) {
				if (o == c || META.get(o).mat == Mat.CARD) continue;
				Bb.Group g = META.get(o).group;
				if (g == mt.group || PARENT.get(g) == mt.group || PARENT.get(mt.group) == g) out.add(o);
			}
			return out;
		});
	}

	/** Ombre de contact (creux entre deux volumes) : 0..1. */
	static double occlusion(Bb.Cube self, double[] p, double[] n) {
		double[] q = {p[0] + n[0] * 0.3, p[1] + n[1] * 0.3, p[2] + n[2] * 0.3};
		double o = 0;
		for (Bb.Cube c : near(self)) {
			double d = sd(c, q);
			if (d < 1.1) o += (1.1 - Math.max(d, 0)) / 1.1 * 0.55;
		}
		return Math.min(1, o);
	}

	/** Part de pelage clair (ventre, poitrine, intérieur des membres, museau) : 0 = doré, 1 = crème. */
	static double ventral(Meta mt, double[] p, double[] n) {
		double ax = Math.abs(p[0]);
		boolean front = n[2] < -0.5, back = n[2] > 0.5, up = n[1] > 0.5, down = n[1] < -0.5;
		boolean inner = mt.side != 0 && n[0] * mt.side < -0.5;
		return switch (mt.part) {
			case TORSO -> {
				if (front) {
					double hw = p[1] < 33 ? 3.3 : p[1] < 36.5 ? 4.3 : 6.1;
					yield 1 - sm(hw - 0.9, hw + 0.9, ax);
				}
				if (down) yield ax < 6 ? 0.85 : 0.3;
				if (!back && !up && p[2] < -1.5 && p[1] < 38) yield 0.4;
				yield 0;
			}
			case NECK -> front || down ? 1 : back ? 0 : 0.35 * (1 - sm(-2, 1, p[2]));
			case MUZZLE -> up ? 0.5 : 1;
			case JAW -> 1;
			case HEAD -> {
				if (mt.tag.contains("skull")) {
					if (front) yield p[1] < 47.1 ? 1 : 0;        // joues blanches de part et d'autre du museau
					if (!up && !back) yield p[1] < 46.6 ? 0.9 : 0;
					yield 0;
				}
				if (mt.tag.contains("ruff")) yield p[1] < 45.5 || down ? 0.95 : (back ? 0.2 : 0.1);
				if (mt.tag.contains("bridge")) yield up ? 0 : 0.25;
				if (mt.tag.contains("tuft")) yield p[1] < 44 ? 0.95 : 0.45;
				yield 0;
			}
			case ARM, FOREARM -> inner ? 0.9 : front ? 0.35 : 0;
			case SHOULDER -> front ? 0.15 : 0;
			case HAND -> inner ? 0.8 : 0;
			case FINGER -> inner || down ? 0.85 : 0;
			case THIGH -> inner ? 0.85 : 0;
			case SHIN -> inner ? 0.8 : front ? 0.4 : 0;
			case FOOT -> inner ? 0.6 : front ? 0.3 : 0;
			case TOE -> down ? 1 : (p[1] < 1 && !up) ? 0.5 : 0;
			case TAIL -> down ? 1 : up ? 0 : (p[1] < 23.75 ? 0.45 : 0);
			default -> 0;
		};
	}

	/** Valeur de base (indice de rampe, 0..5) : orientation, dégradé, biseau, ombre de contact, poils, tramage. */
	static double value(Bb.Cube c, int f, double[] p, double[] n, int i, int j, int w, int h, double base) {
		double v = base;
		boolean side = Math.abs(n[1]) < 0.7;
		if (n[1] >= 0.7) v += 0.5;
		else if (n[1] <= -0.7) v -= 0.9;
		if (side) {
			double tt = (j + 0.5) / h, amp = Math.min(1, h / PPU / 4.0) * 0.45;
			v += amp - 2 * amp * tt;
		}
		if (w >= 3 && h >= 3) {
			if (side) {
				if (j == 0) v += 0.7;
				else if (j == h - 1) v -= 0.5;
				if (i == 0 || i == w - 1) v -= 0.25;
			} else if (n[1] > 0.7 && (i == 0 || j == 0 || i == w - 1 || j == h - 1)) {
				v += 0.3;
			}
		}
		v -= 1.7 * occlusion(c, p, n);
		v += (vnoise(p[0] * 1.7, p[1] * 0.6, p[2] * 1.7, 7) - 0.5) * 0.6;
		v += BAYER[(i & 1) + 2 * (j & 1)] * 0.4;
		return v;
	}

	static int ramp(int[] r, double v) {
		return r[clamp((int) Math.round(v), 0, r.length - 1)];
	}

	/** Couleur d'un texel. -1 = transparent. */
	static int paint(Bb.Cube c, int f, double[] pl, double[] p, double[] n, int i, int j, int w, int h) {
		Meta mt = META.get(c);
		if (mt.mat == Mat.FUR || mt.mat == Mat.CARD || mt.mat == Mat.CLOTH) return paintRaw(c, mt, f, pl, p, n, i, j, w, h);
		return 0xFF000000 | paintRaw(c, mt, f, pl, p, n, i, j, w, h);
	}

	static int paintRaw(Bb.Cube c, Meta mt, int f, double[] pl, double[] p, double[] n, int i, int j, int w, int h) {
		return switch (mt.mat) {
			case FUR -> fur(c, mt, f, p, n, i, j, w, h);
			case CARD -> card(c, mt, pl, p, n, i, j, w, h);
			case CLOTH -> cloth(c, mt, f, pl, p, n, i, j, w, h);
			case BELT -> {
				double v = value(c, f, p, n, i, j, w, h, 2.0);
				if (Math.abs(n[1]) < 0.7 && (j == 1 || j == h - 2) && ((i + (int) Math.floor(p[1])) & 1) == 0) v += 1.3;
				if (h3((long) Math.floor(p[0] * 2), (long) Math.floor(p[1] * 2), (long) Math.floor(p[2] * 2), 3) > 0.93) v += 1;
				yield ramp(LEATHER, v);
			}
			case METAL -> {
				if (f == 0) {
					boolean border = i == 0 || j == 0 || i == w - 1 || j == h - 1;
					if (!border) yield i == w / 2 ? METAL[2] : LEATHER[1];
					yield ramp(METAL, j == 0 ? 4 : 3);
				}
				yield ramp(METAL, value(c, f, p, n, i, j, w, h, 1.8));
			}
			case NOSE -> nose(c, f, p, n, i, j, w, h);
			case TOOTH -> TOOTH[clamp(n[1] > 0.5 ? 1 : (j >= h - 1 ? 3 : j == 0 ? 1 : 2), 0, 3)];
			case CLAW -> {
				double v = 1.2 + (n[1] > 0.5 ? 1 : 0) + (j == 0 && h > 1 ? 1 : 0) - (j == h - 1 && h > 1 ? 0.6 : 0);
				if (Math.abs(n[0]) > 0.5) v -= 0.3;
				yield ramp(CLAW, v);
			}
			case EAR -> ear(c, mt, f, p, n, i, j, w, h);
		};
	}

	static int fur(Bb.Cube c, Meta mt, int f, double[] p, double[] n, int i, int j, int w, int h) {
		double vw = ventral(mt, p, n);
		double jit = (h3((long) Math.floor(p[0] * 2), (long) Math.floor(p[1] * 2), (long) Math.floor(p[2] * 2), 11) - 0.5) * 0.34;
		double k = vw + jit;
		int[] rmp = k > 0.62 ? CREAM : k > 0.3 ? SAND : GOLD;
		double base = rmp == CREAM ? 3.3 : 3.0;
		if ((mt.part == Part.TORSO || mt.part == Part.NECK || mt.part == Part.TAIL) && n[2] > 0.6) base -= 0.35;
		if (mt.part == Part.HEAD && n[1] > 0.6) base -= 0.25;
		double v = value(c, f, p, n, i, j, w, h, base);
		// sillon de la colonne vertébrale
		if (mt.part == Part.TORSO && n[2] > 0.6 && Math.abs(p[0]) < 0.3) v -= 0.9;
		int col = ramp(rmp, v);

		int pat = patType(mt) == 0 ? 0 : pattern(mt, p, k);
		if (mt.part == Part.HEAD && mt.tag.contains("skull") && f == 0 && p[1] > 46.9 && p[1] < 50.6) pat = 0;
		if (pat == 1) col = DARK[clamp((int) Math.round(v * 0.5), 0, 2)];
		else if (pat == 2) col = rmp == GOLD ? ROS[clamp((int) Math.round(v - 0.8), 0, 3)] : ramp(GOLD, v - 0.3);

		// anneaux et bout noir de la queue
		if (mt.part == Part.TAIL && mt.seg >= 6) {
			double u = (p[2] - mt.segZ0) / mt.segLen;
			if (mt.seg == 9) {
				col = u < 0.12 && n[1] < 0.5 ? ramp(DARK, 1.2 + v * 0.3) : DARK[clamp((int) Math.round(v * 0.45), 0, 3)];
			} else if (u > 0.28 && u < 0.72 + 0.08 * (vnoise(p[0] * 3, p[1] * 3, 0, 5) - 0.5) && n[1] > -0.5) {
				col = DARK[clamp((int) Math.round(v * 0.5), 0, 2)];
			}
		}
		col = features(c, mt, f, p, n, i, j, w, h, v, col);
		return 0xFF000000 | col;
	}

	/** Détails peints : yeux, larmiers, babines, moustaches, coussinets. */
	static int features(Bb.Cube c, Meta mt, int f, double[] p, double[] n, int i, int j, int w, int h, double v, int col) {
		double ax = Math.abs(p[0]);
		if (mt.part == Part.HEAD || mt.part == Part.MUZZLE) {
			// larmiers : trait noir du coin intérieur de l'oeil jusqu'au coin de la gueule
			double[][] tear = {{1.75, 48.25, -10.05}, {2.3, 46.6, -10.05}, {2.55, 46.4, -10.3}, {2.55, 44.3, -12.9}};
			double[] q = {ax, p[1], p[2]};
			if (segDist(q, tear[0], tear[1]) < 0.28) return DARK[1];
		}
		if (mt.part == Part.HEAD && mt.tag.contains("skull") && f == 0) {
			// yeux jaunes en amande, pupille verticale, paupière lourde (regard menaçant sous l'arcade)
			int k = (int) Math.round((ax - 1.75) / 0.5);
			int r = (int) Math.round((49.75 - p[1]) / 0.5);
			String[] eye = {
					".......",
					"...KKKK",
					".KKPyyK",
					"KYYPYWK",
					".KYPYYK",
					"..KKKK.",
					"..ccc..",
			};
			if (r >= 0 && r < eye.length && k >= 0 && k < 7) {
				switch (eye[r].charAt(k)) {
					case 'K', 'P': return DARK[0];
					case 'y': return EYE[1];
					case 'Y': return EYE[r == 4 ? 3 : 2];
					case 'W': return EYE[4];
					case 'c': return CREAM[4];
					default: break;
				}
			}
		}
		if (mt.part == Part.MUZZLE && !mt.tag.contains("lip")) {
			boolean frontF = n[2] < -0.5, sideF = Math.abs(n[0]) > 0.5;
			if (n[1] < -0.5) return ramp(MOUTH, 1.5);
			if (frontF) {
				int cc = (int) Math.round((2.25 - p[0]) / 0.5), r = (int) Math.round((46.25 - p[1]) / 0.5);
				String[] mouth = {
						"wwwwwwwwww",
						"wwwwwwwwww",
						"wwwwKKwwww",
						"wwwKwwKwww",
						"wwKwwwwKww",
						"KKwwwwwwKK",
				};
				if (r >= 0 && r < mouth.length && cc >= 0 && cc < 10) {
					char e = mouth[r].charAt(cc);
					if (e == 'K') return DARK[1];
					if (e == 'd') return DARK[3];
				}
			}
			if (sideF) {
				if (j == h - 1 && p[2] < -11.5) return DARK[1];
				double[][] dots = {{-12.75, 45.25}, {-11.75, 45.25}, {-10.75, 45.25}};
				for (double[] d : dots) if (Math.abs(p[2] - d[0]) < 0.2 && Math.abs(p[1] - d[1]) < 0.2) return DARK[3];
			}
		}
		if (mt.part == Part.MUZZLE && mt.tag.contains("lip")) {
			if (n[1] < -0.5) return DARK[2];
			if (Math.abs(n[1]) < 0.5 && j == h - 1) return DARK[1];
		}
		if (mt.part == Part.JAW && c.name.equals("jaw")) {
			if (n[1] > 0.5) return ramp(MOUTH, 2 + (i + j) % 2 * 0.4);
			if (n[2] < -0.5 && j == 0) return DARK[1];
		}
		if (mt.part == Part.HAND && c.name.endsWith("palm") && n[0] * mt.side < -0.5) {
			// coussinet principal à trois lobes (deux encoches en bas), bord haut éclairci, bord bas assombri
			double dy = (p[1] - 16.5) / 1.4, dz = (p[2] - 0.6) / 2.1;
			boolean notch = p[1] < 15.75 && (Math.abs(p[2] + 0.05) < 0.3 || Math.abs(p[2] - 1.35) < 0.3);
			if (dy * dy + dz * dz < 1 && !notch) {
				if (dy > 0.55) return PAD[2];
				return p[1] < 15.6 ? PAD[0] : PAD[1];
			}
			double ty = (p[1] - 18.75) / 0.75, tz = (p[2] + 1.6) / 0.75;
			if (ty * ty + tz * tz < 1) return PAD[1];
		}
		if (mt.part == Part.FINGER && c.name.endsWith("_end") && n[0] * mt.side < -0.5 && j >= h / 2) return PAD[clamp(1 + (j == h - 1 ? -1 : 0), 0, 3)];
		if (mt.part == Part.TOE && n[1] < -0.5) {
			if (c.name.endsWith("paw")) {
				double dx = (p[0] - mt.side * 4.5) / 1.6, dz = (p[2] + 2.2) / 1.6;
				if (dx * dx + dz * dz < 1) return PAD[1];
				return ramp(CREAM, 2.2);
			}
			return PAD[2];
		}
		return col;
	}

	static int nose(Bb.Cube c, int f, double[] p, double[] n, int i, int j, int w, int h) {
		double ax = Math.abs(p[0]);
		if (n[1] > 0.5) return NOSE[j == h - 1 ? 3 : 2];
		if (f == 0) {
			if (j == h - 1 && ax > 0.45 && ax < 1.05) return NOSE[0];   // narines
			if (j == 0) return NOSE[2];
			if (ax < 0.3 && j == h - 1) return NOSE[2];
			return NOSE[1];
		}
		return NOSE[1];
	}

	static int ear(Bb.Cube c, Meta mt, int f, double[] p, double[] n, int i, int j, int w, int h) {
		boolean base = mt.tag.contains("ear_base");
		if (f == 0) {
			boolean rim = i == 0 || i == w - 1 || (j == 0 && !base);
			if (rim) return GOLD[2];
			if (base && j >= h - 2) return GOLD[3];
			double cx = Math.abs((i + 0.5) / w - 0.5) * 2;
			return EARIN[clamp((int) Math.round(2.6 - cx * 1.6 + (j == 0 ? 0.6 : 0)), 0, 3)];
		}
		if (f == 2) {
			if (base && i >= w / 2 - 1 && i <= w / 2 && j >= 1 && j <= 3) return CREAM[4];   // tache blanche (ocelle)
			return DARK[base && j >= h - 1 ? 2 : 1];
		}
		if (n[1] > 0.5) return mt.tag.contains("ear_tip") ? DARK[1] : GOLD[1];
		if (n[1] < -0.5) return GOLD[1];
		return j < 1 && !base ? DARK[2] : GOLD[2];
	}

	static int card(Bb.Cube c, Meta mt, double[] pl, double[] p, double[] n, int i, int j, int w, int h) {
		double[] b = mt.cardBase;
		double dx = pl[0] - b[0], dy = pl[1] - b[1], dz = pl[2] - b[2];
		double along = (dx * mt.cardTip[0] + dy * mt.cardTip[1] + dz * mt.cardTip[2]) / mt.cardLen;
		double across = (dx * mt.cardAcross[0] + dy * mt.cardAcross[1] + dz * mt.cardAcross[2]) / mt.cardWidth;
		int spikes = mt.part == Part.HEAD ? 3 : 2;
		double tri = 1 - Math.abs(((across * spikes) % 1 + 1) % 1 - 0.5) * 2;
		double lim = 0.38 + 0.62 * tri + (h3(i, j, c.name.hashCode(), 2) - 0.5) * 0.12;
		if (along > lim || across < 0 || across > 1) return 0;
		int[] rmp = mt.part == Part.HEAD ? (along > 0.45 ? CREAM : SAND) : (along > 0.55 ? SAND : GOLD);
		double v = 3.1 + along * 0.8 - (i % 3 == 0 ? 0.6 : 0) + BAYER[(i & 1) + 2 * (j & 1)] * 0.5;
		return 0xFF000000 | ramp(rmp, v);
	}

	static int cloth(Bb.Cube c, Meta mt, int f, double[] pl, double[] p, double[] n, int i, int j, int w, int h) {
		boolean leg = mt.tag.contains("shorts_leg");
		double hc = Math.abs(n[2]) > 0.5 ? p[0] : p[2];
		if (leg) {
			if (n[1] < -0.5) return 0;   // bas ouvert
			if (Math.abs(n[1]) < 0.5) {
				// ourlet déchiré
				double ly = pl[1] - c.from[1];
				long col = (long) Math.floor(hc * 2 + (n[0] + n[2]) * 7);
				double cut = 0.25 + 1.1 * (0.5 + 0.35 * Math.sin(hc * 3.1 + mt.side) + 0.3 * (hash(col * 977 + 13) - 0.5));
				if (ly < cut) return 0;
				if (ly < cut + 0.5 && hash(col * 31 + j) > 0.35) return 0xFF000000 | CLOTH[4];
				// accroc : un trou au flanc extérieur et un devant à gauche
				boolean outer = n[0] * mt.side > 0.5;
				if (outer || (mt.side < 0 && n[2] < -0.5)) {
					double cy = 19.25, cz = outer ? 1.25 : 0;
					double ex = outer ? (pl[2] - cz) / 1.0 : (pl[0] + 4.5) / 1.1, ey = (pl[1] - cy) / 0.7;
					double e = ex * ex + ey * ey;
					if (e < 1) return 0;
					if (e < 1.9 && hash((long) i * 131 + j * 7 + (long) mt.side) > 0.3) return 0xFF000000 | CLOTH[4];
				}
			}
		}
		double v = value(c, f, p, n, i, j, w, h, 2.5);
		if (Math.abs(n[1]) < 0.5) v += Math.sin(hc * 1.9 + 3 * vnoise(p[0] * 0.5, p[1] * 0.5, p[2] * 0.5, 9)) * 0.55;
		// couture sur les flancs
		if (Math.abs(n[0]) > 0.5 && Math.abs(n[1]) < 0.5) {
			double mid = (c.from[2] + c.to[2]) / 2;
			double d = Math.abs(pl[2] - mid);
			if (d < 0.26) return 0xFF000000 | CLOTH[0];
			if (d < 0.76 && (j & 1) == 0) return 0xFF000000 | CLOTH[4];
		}
		return 0xFF000000 | ramp(CLOTH, v);
	}

	// ================================================================== texture : rangement et peinture

	record FaceRef(Bb.Cube c, int f, int w, int h) {}

	static BufferedImage texture(Bb.Model m) {
		List<FaceRef> faces = new ArrayList<>();
		int culled = 0;
		for (Bb.Cube c : ORDER) {
			for (int f = 0; f < 6; f++) {
				int[] sz = faceSize(c, f);
				if (sz[0] == 0 || sz[1] == 0) continue;
				if (opaqueOccluder(c) && hidden(c, f)) {
					culled++;
					continue;
				}
				faces.add(new FaceRef(c, f, sz[0], sz[1]));
			}
		}
		// centres des motifs, os par os (texels candidats = faces visibles)
		IdentityHashMap<Bb.Group, List<Texel>> cand = new IdentityHashMap<>();
		IdentityHashMap<Bb.Group, Integer> types = new IdentityHashMap<>();
		IdentityHashMap<Bb.Group, Boolean> tails = new IdentityHashMap<>();
		for (FaceRef fr : faces) {
			Meta mt = META.get(fr.c());
			int type = patType(mt);
			if (type == 0) continue;
			double[][] r = rotMat(fr.c());
			double[] n = dirWorld(r, NORMALS[fr.f()]);
			double[][] k = Render.faceCorners(fr.f(), fr.c().from, fr.c().to);
			double[] tu = Render.norm(dirWorld(r, Render.sub(k[1], k[0]))), tv = Render.norm(dirWorld(r, Render.sub(k[3], k[0])));
			List<Texel> l = cand.computeIfAbsent(mt.group, g -> new ArrayList<>());
			types.merge(mt.group, type, Math::min);
			tails.put(mt.group, mt.part == Part.TAIL || mt.part == Part.FOREARM || mt.part == Part.SHIN);
			for (int j = 0; j < fr.h(); j++)
				for (int i = 0; i < fr.w(); i++) {
					double[] p = toWorld(fr.c(), r, facePoint(fr.c(), fr.f(), (i + 0.5) / fr.w(), (j + 0.5) / fr.h()));
					if (mt.tag.contains("skull") && fr.f() == 0 && p[1] > 46.4 && p[1] < 51) continue;
					l.add(new Texel(p, n, tu, tv));
				}
		}
		for (Bb.Group g : cand.keySet()) placeCenters(g, cand.get(g), types.get(g), tails.get(g));

		// rangement en étagères (les plus hautes d'abord)
		faces.sort(Comparator.comparingInt((FaceRef fr) -> -fr.h()).thenComparingInt(fr -> -fr.w()));
		int x = 0, y = 0, rowH = 0, used = 0;
		BufferedImage img = new BufferedImage(TEX, TEX, BufferedImage.TYPE_INT_ARGB);
		for (FaceRef fr : faces) {
			if (x + fr.w() > TEX) {
				x = 0;
				y += rowH;
				rowH = 0;
			}
			if (y + fr.h() > TEX) throw new IllegalStateException("texture pleine (" + faces.size() + " faces)");
			fr.c().face(fr.f(), x, y, x + fr.w(), y + fr.h(), 0);
			double[][] r = rotMat(fr.c());
			double[] n = dirWorld(r, NORMALS[fr.f()]);
			for (int j = 0; j < fr.h(); j++)
				for (int i = 0; i < fr.w(); i++) {
					double[] pl = facePoint(fr.c(), fr.f(), (i + 0.5) / fr.w(), (j + 0.5) / fr.h());
					double[] p = toWorld(fr.c(), r, pl);
					img.setRGB(x + i, y + j, paint(fr.c(), fr.f(), pl, p, n, i, j, fr.w(), fr.h()));
				}
			used += fr.w() * fr.h();
			x += fr.w();
			rowH = Math.max(rowH, fr.h());
		}
		System.out.printf(Locale.ROOT, "texture : %d faces, %d cachées supprimées, %.0f %% de la texture, hauteur utilisée %d px%n",
				faces.size(), culled, 100.0 * used / (TEX * TEX), y + rowH);
		return img;
	}

	// ================================================================== aperçus (rendu logiciel, éclairage des entités de Minecraft)

	static final class Cam {
		double[] eye, target;
		boolean ortho;
		double scale = 16;   // ortho : pixels d'image par pixel de modèle
		double fov = 30;
	}

	record Tri3(double[][] p, double[][] uv, BufferedImage tex, double texW, double texH, double[] n, int flat) {}

	static List<Tri3> sceneTris(Bb.Model m, boolean steve, boolean floor) {
		List<Tri3> out = new ArrayList<>();
		for (Render.Quad q : Render.quads(m, null)) {
			double[] n0 = Render.normal(q.p()), n = {-n0[0], -n0[1], -n0[2]};   // Render.normal pointe vers l'intérieur
			out.add(new Tri3(new double[][] {q.p()[0], q.p()[1], q.p()[2]}, new double[][] {q.uv()[0], q.uv()[1], q.uv()[2]}, q.tex(), q.texW(), q.texH(), n, 0));
			out.add(new Tri3(new double[][] {q.p()[0], q.p()[2], q.p()[3]}, new double[][] {q.uv()[0], q.uv()[2], q.uv()[3]}, q.tex(), q.texW(), q.texH(), n, 0));
		}
		if (steve) {
			// joueur de taille normale (1,8 bloc) pour l'échelle
			double sx = -30;
			double[][] boxes = {{sx - 4, 24, -4, sx + 4, 32, 4}, {sx - 4, 12, -2, sx + 4, 24, 2}, {sx - 8, 12, -2, sx - 4, 24, 2},
					{sx + 4, 12, -2, sx + 8, 24, 2}, {sx - 4, 0, -2, sx, 12, 2}, {sx, 0, -2, sx + 4, 12, 2}};
			for (double[] b : boxes) boxTris(out, b, 0x8C929E);
		}
		if (floor) {
			for (int gx = -4; gx < 4; gx++)
				for (int gz = -4; gz < 4; gz++) {
					int col = ((gx + gz) & 1) == 0 ? 0x4A505C : 0x434853;
					double x1 = gx * 16, z1 = gz * 16;
					double[][] p = {{x1, -0.02, z1}, {x1 + 16, -0.02, z1}, {x1 + 16, -0.02, z1 + 16}, {x1, -0.02, z1 + 16}};
					double[] n = {0, 1, 0};
					out.add(new Tri3(new double[][] {p[0], p[2], p[1]}, null, null, 1, 1, n, col));
					out.add(new Tri3(new double[][] {p[0], p[3], p[2]}, null, null, 1, 1, n, col));
				}
		}
		return out;
	}

	static void boxTris(List<Tri3> out, double[] b, int col) {
		for (int f = 0; f < 6; f++) {
			double[][] k = Render.faceCorners(f, new double[] {b[0], b[1], b[2]}, new double[] {b[3], b[4], b[5]});
			double[] n = NORMALS[f];
			out.add(new Tri3(new double[][] {k[0], k[1], k[2]}, null, null, 1, 1, n, col));
			out.add(new Tri3(new double[][] {k[0], k[2], k[3]}, null, null, 1, 1, n, col));
		}
	}

	static final double[] L0 = Render.norm(new double[] {0.2, 1, -0.7}), L1 = Render.norm(new double[] {-0.2, 1, 0.7});

	static BufferedImage render(List<Tri3> tris, Cam cam, int W, int H, int ss) {
		int w = W * ss, h = H * ss;
		int[] px = new int[w * h];
		double[] zb = new double[w * h];
		java.util.Arrays.fill(zb, Double.POSITIVE_INFINITY);
		for (int y = 0; y < h; y++) {
			double t = (double) y / h;
			int r = (int) (0x3C + (0x22 - 0x3C) * t), g = (int) (0x41 + (0x25 - 0x41) * t), b = (int) (0x4E + (0x2C - 0x4E) * t);
			int c = 0xFF000000 | r << 16 | g << 8 | b;
			for (int x = 0; x < w; x++) px[y * w + x] = c;
		}
		double[] fwd = Render.norm(Render.sub(cam.target, cam.eye));
		double[] right = Render.norm(cross(fwd, new double[] {0, 1, 0}));
		double[] up = cross(right, fwd);
		double focal = (h / 2.0) / Math.tan(Math.toRadians(cam.fov / 2));
		for (Tri3 t : tris) {
			// faces arrière éliminées (comme le rendu du jeu)
			double[] toEye = cam.ortho ? new double[] {-fwd[0], -fwd[1], -fwd[2]} : Render.sub(cam.eye, t.p()[0]);
			if (Render.dot(t.n(), toEye) <= 0) continue;
			double[][] s = new double[3][];
			boolean bad = false;
			for (int k = 0; k < 3; k++) {
				double[] d = Render.sub(t.p()[k], cam.ortho ? cam.target : cam.eye);
				double xc = Render.dot(d, right), yc = Render.dot(d, up), zc = Render.dot(d, fwd);
				if (cam.ortho) {
					s[k] = new double[] {w / 2.0 + xc * cam.scale * ss, h / 2.0 - yc * cam.scale * ss, zc + 1000, 1};
				} else {
					if (zc < 0.5) {
						bad = true;
						break;
					}
					s[k] = new double[] {w / 2.0 + focal * xc / zc, h / 2.0 - focal * yc / zc, zc, 1 / zc};
				}
			}
			if (bad) continue;
			double light = Math.min(1, 0.4 + 0.6 * (Math.max(0, Render.dot(t.n(), L0)) + Math.max(0, Render.dot(t.n(), L1))));
			raster(px, zb, w, h, s, t, light);
		}
		BufferedImage big = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		big.setRGB(0, 0, w, h, px, 0, w);
		return ss == 1 ? big : Render.down(big, ss);
	}

	static double[] cross(double[] a, double[] b) {
		return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
	}

	static void raster(int[] px, double[] zb, int w, int h, double[][] s, Tri3 t, double light) {
		double minX = Math.max(0, Math.floor(Math.min(s[0][0], Math.min(s[1][0], s[2][0]))));
		double maxX = Math.min(w - 1, Math.ceil(Math.max(s[0][0], Math.max(s[1][0], s[2][0]))));
		double minY = Math.max(0, Math.floor(Math.min(s[0][1], Math.min(s[1][1], s[2][1]))));
		double maxY = Math.min(h - 1, Math.ceil(Math.max(s[0][1], Math.max(s[1][1], s[2][1]))));
		double area = (s[1][0] - s[0][0]) * (s[2][1] - s[0][1]) - (s[1][1] - s[0][1]) * (s[2][0] - s[0][0]);
		if (Math.abs(area) < 1e-9) return;
		for (int y = (int) minY; y <= maxY; y++) {
			for (int x = (int) minX; x <= maxX; x++) {
				double qx = x + 0.5, qy = y + 0.5;
				double w0 = ((s[1][0] - qx) * (s[2][1] - qy) - (s[1][1] - qy) * (s[2][0] - qx)) / area;
				double w1 = ((s[2][0] - qx) * (s[0][1] - qy) - (s[2][1] - qy) * (s[0][0] - qx)) / area;
				double w2 = 1 - w0 - w1;
				if (w0 < -1e-7 || w1 < -1e-7 || w2 < -1e-7) continue;
				// interpolation correcte en perspective
				double iz = w0 * s[0][3] + w1 * s[1][3] + w2 * s[2][3];
				double z = (w0 * s[0][2] * s[0][3] + w1 * s[1][2] * s[1][3] + w2 * s[2][2] * s[2][3]) / iz;
				int idx = y * w + x;
				if (z >= zb[idx]) continue;
				int argb;
				if (t.tex() == null) {
					argb = 0xFF000000 | t.flat();
				} else {
					double u = (w0 * t.uv()[0][0] * s[0][3] + w1 * t.uv()[1][0] * s[1][3] + w2 * t.uv()[2][0] * s[2][3]) / iz;
					double v = (w0 * t.uv()[0][1] * s[0][3] + w1 * t.uv()[1][1] * s[1][3] + w2 * t.uv()[2][1] * s[2][3]) / iz;
					int tx = clamp((int) Math.floor(u * t.tex().getWidth() / t.texW()), 0, t.tex().getWidth() - 1);
					int ty = clamp((int) Math.floor(v * t.tex().getHeight() / t.texH()), 0, t.tex().getHeight() - 1);
					argb = t.tex().getRGB(tx, ty);
					if ((argb >>> 24) < 26) continue;
				}
				zb[idx] = z;
				int r = (int) Math.min(255, ((argb >> 16) & 255) * light);
				int g = (int) Math.min(255, ((argb >> 8) & 255) * light);
				int b = (int) Math.min(255, (argb & 255) * light);
				px[idx] = 0xFF000000 | r << 16 | g << 8 | b;
			}
		}
	}

	/** Point d'un os (pose de référence) une fois la pose appliquée. */
	static double[] posed(Bb.Model m, String group, double x, double y, double z) {
		return Render.apply(groupMat(m.root, Render.ident(), group), x, y, z);
	}

	static double[] groupMat(Bb.Group g, double[] parent, String name) {
		double[] o = g.origin;
		double[] mat = Render.mul(parent, Render.mul(Render.tr(o[0], o[1], o[2]), Render.mul(Render.rzyx(g.rot[0], g.rot[1], g.rot[2]), Render.tr(-o[0], -o[1], -o[2]))));
		if (g.name.equals(name)) return mat;
		for (Object c : g.children) {
			if (c instanceof Bb.Group cg) {
				double[] r = groupMat(cg, mat, name);
				if (r != null) return r;
			}
		}
		return null;
	}

	static void label(BufferedImage img, String title, String sub) {
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setFont(new Font("Segoe UI", Font.BOLD, 26));
		g.setColor(new Color(0xF2E6C8));
		g.drawString(title, 22, 40);
		if (sub != null) {
			g.setFont(new Font("Segoe UI", Font.PLAIN, 17));
			g.setColor(new Color(0xB8BCC6));
			g.drawString(sub, 22, 66);
		}
		g.dispose();
	}

	/** Règle de hauteur (blocs) sur les vues orthogonales. */
	static void ruler(BufferedImage img, Cam cam, double top) {
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		int H = img.getHeight(), W = img.getWidth();
		g.setFont(new Font("Segoe UI", Font.PLAIN, 15));
		for (int b = 0; b <= 3; b++) {
			int y = (int) Math.round(H / 2.0 - (b * 16 - cam.target[1]) * cam.scale);
			g.setColor(new Color(255, 255, 255, b == 0 ? 90 : 45));
			g.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[] {6f, 6f}, 0f));
			g.drawLine(0, y, W, y);
			g.setColor(new Color(0xB8BCC6));
			g.drawString(b == 0 ? "sol" : b + (b == 1 ? " bloc" : " blocs"), W - 70, y - 5);
		}
		int yt = (int) Math.round(H / 2.0 - (top - cam.target[1]) * cam.scale);
		g.setColor(new Color(0xF0C46B));
		g.setStroke(new BasicStroke(1.5f));
		g.drawLine(W - 160, yt, W - 20, yt);
		g.drawString(String.format(Locale.FRANCE, "%.2f blocs", top / 16), W - 160, yt - 6);
		g.dispose();
	}

	static BufferedImage texturePreview(BufferedImage tex) {
		int k = 3, pad = 40;
		BufferedImage out = new BufferedImage(TEX * k + pad * 2, TEX * k + pad * 2 + 40, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = out.createGraphics();
		g.setColor(new Color(0x2B2F38));
		g.fillRect(0, 0, out.getWidth(), out.getHeight());
		for (int y = 0; y < TEX; y++)
			for (int x = 0; x < TEX; x++) {
				int c = tex.getRGB(x, y);
				int bg = (((x / 4) + (y / 4)) & 1) == 0 ? 0xFF3A3F4A : 0xFF333741;
				int col = (c >>> 24) < 26 ? bg : c;
				g.setColor(new Color(col, true));
				g.fillRect(pad + x * k, pad + 40 + y * k, k, k);
			}
		g.dispose();
		label(out, "Texture 256 x 256 (2 texels par pixel de modèle)", null);
		return out;
	}

	static BufferedImage sheet(List<BufferedImage> imgs, int cols, double scale) {
		int cw = 0, ch = 0;
		for (BufferedImage i : imgs) {
			cw = Math.max(cw, (int) (i.getWidth() * scale));
			ch = Math.max(ch, (int) (i.getHeight() * scale));
		}
		int rows = (imgs.size() + cols - 1) / cols;
		BufferedImage out = new BufferedImage(cw * cols, ch * rows, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = out.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g.setColor(new Color(0x1E2026));
		g.fillRect(0, 0, out.getWidth(), out.getHeight());
		for (int i = 0; i < imgs.size(); i++) {
			BufferedImage im = imgs.get(i);
			g.drawImage(im, (i % cols) * cw, (i / cols) * ch, (int) (im.getWidth() * scale), (int) (im.getHeight() * scale), null);
		}
		g.dispose();
		return out;
	}

	// ================================================================== principal

	public static void main(String[] args) throws Exception {
		Bb.Model m = build();
		BufferedImage tex = texture(m);
		m.textures.add(new Bb.Tex("neko_hybrid", tex));
		// taille raccourcie (la texture est déjà peinte : les UV ne bougent pas), puis pieds posés au sol dans la pose
		shift(m.find("torso"), -1.25);
		shift(m.find("neck"), -1.5);   // tête enfoncée dans les trapèzes : silhouette massive, 3 blocs au plus
		double low = 1e9;
		for (Render.Quad q : Render.quads(m, null)) for (double[] p : q.p()) low = Math.min(low, p[1]);
		shift(m.root, -low);

		File models = new File("tools/neko/models"), prev = new File("tools/neko/apercus");
		models.mkdirs();
		prev.mkdirs();
		NekoAnims.add(m);   // animations Blockbench (idle, walk, sprint, jump, fall, landing, transformation, retour)
		Files.writeString(new File(models, "neko_hybrid.bbmodel").toPath(), Bb.toBbmodel(m), StandardCharsets.UTF_8);
		ImageIO.write(tex, "png", new File(models, "neko_hybrid.png"));

		// encombrement dans la pose
		double minY = 1e9, maxY = -1e9, minX = 1e9, maxX = -1e9, minZ = 1e9, maxZ = -1e9;
		for (Render.Quad q : Render.quads(m, null))
			for (double[] p : q.p()) {
				minY = Math.min(minY, p[1]);
				maxY = Math.max(maxY, p[1]);
				minX = Math.min(minX, p[0]);
				maxX = Math.max(maxX, p[0]);
				minZ = Math.min(minZ, p[2]);
				maxZ = Math.max(maxZ, p[2]);
			}
		int groups = countGroups(m.root) - 1;
		System.out.printf(Locale.ROOT, "%d cubes, %d os ; pose : y %.2f..%.2f (%.2f blocs), largeur %.1f, profondeur %.1f%n", m.cubeCount(), groups, minY, maxY,
				(maxY - minY) / 16, maxX - minX, maxZ - minZ);
		if (args.length > 0 && args[0].equals("vite")) return;
		if (args.length > 0 && args[0].equals("anims")) {
			NekoAnims.previews(m, prev);
			System.out.println("aperçus animés écrits dans " + prev.getPath());
			return;
		}

		List<Tri3> body = sceneTris(m, true, false), bodyNoSteve = sceneTris(m, false, false), withFloor = sceneTris(m, false, true);
		List<BufferedImage> all = new ArrayList<>();
		int W = 1000, H = 1200, SS = 3;
		String info = String.format(Locale.FRANCE, "%d cubes, %d os ; gris : joueur normal (1,8 bloc)", m.cubeCount(), groups);

		Cam front = ortho(new double[] {-9, 28, 0}, new double[] {0, 0, -1});
		BufferedImage a = render(body, front, W, H, SS);
		ruler(a, front, maxY);
		label(a, "Vue de face", info);
		save(a, prev, "1_face");
		all.add(a);

		Cam side = ortho(new double[] {0, 28, 4}, new double[] {1, 0, 0});
		BufferedImage b = render(bodyNoSteve, side, W, H, SS);
		ruler(b, side, maxY);
		label(b, "Vue de profil", "penché en avant, jambes fléchies, queue d'environ 1,7 bloc");
		save(b, prev, "2_profil");
		all.add(b);

		Cam back = ortho(new double[] {-9, 28, 0}, new double[] {0, 0, 1});
		BufferedImage c = render(body, back, W, H, SS);
		ruler(c, back, maxY);
		label(c, "Vue arrière", null);
		save(c, prev, "3_dos");
		all.add(c);

		BufferedImage d = render(withFloor, persp(new double[] {0, 25, 2}, 35, 10, 118), W, H, SS);
		label(d, "Vue de trois quarts", null);
		save(d, prev, "4_trois_quarts");
		all.add(d);
		save(sheet(all, 4, 0.5), prev, "0_planche");

		// gros plans : tête (trois quarts, face, profil) et main droite (dos, face)
		double[] hc = posedRel(m, "head", 0, 3.5, -4);
		BufferedImage v1 = render(bodyNoSteve, persp(hc, 30, 4, 33), 800, 800, SS);
		BufferedImage v2 = render(bodyNoSteve, persp(hc, 0, 3, 33), 800, 800, SS);
		BufferedImage v3 = render(bodyNoSteve, persp(hc, 90, 2, 33), 800, 800, SS);
		BufferedImage faces = sheet(List.of(v1, v2, v3), 3, 1.0);
		label(faces, "Gros plan du visage", "yeux jaunes à pupille verticale, nez noir, crocs, mâchoire articulée, oreilles en cubes, touffes de joues");
		save(faces, prev, "5_visage");

		// main droite isolée (avant-bras + main) : pose de repos (dos, paume), main ouverte, poing fermé
		double[] rh = posedRel(m, "right_hand", 0, -3.5, 0.5);
		Render.Pose rest = new Render.Pose(), open = new Render.Pose(), fist = new Render.Pose();
		for (int k = 1; k <= 4; k++) {
			open.rot("right_finger" + k, 0, 0, 22).rot("right_finger" + k + "_tip", 0, 0, 30);
			fist.rot("right_finger" + k, 0, 0, -55).rot("right_finger" + k + "_tip", 0, 0, -50);
		}
		open.rot("right_thumb", -10, 0, 18).rot("right_thumb_tip", 0, 0, 20);
		fist.rot("right_thumb", 0, 0, -25).rot("right_thumb_tip", 0, 0, -30);
		BufferedImage h1 = render(subTris(m, rest, "right_forearm"), persp(rh, 62, 10, 36), 700, 700, SS);
		BufferedImage h2 = render(subTris(m, rest, "right_forearm"), persp(rh, -118, 8, 36), 700, 700, SS);
		BufferedImage h3 = render(subTris(m, open, "right_forearm"), persp(rh, -75, 6, 36), 700, 700, SS);
		BufferedImage h4 = render(subTris(m, fist, "right_forearm"), persp(rh, -75, 6, 36), 700, 700, SS);
		caption(h1, "Dos de la main");
		caption(h2, "Paume (repos)");
		caption(h3, "Main ouverte");
		caption(h4, "Poing fermé");
		BufferedImage hands = sheet(List.of(h1, h2, h3, h4), 4, 1.0);
		label(hands, "Gros plan des mains", "paume large et coussinets, 4 doigts en 2 phalanges, pouce, griffes noires courbes ; articulations testées ouvert / fermé");
		save(hands, prev, "6_mains");

		save(texturePreview(tex), prev, "7_texture");
		NekoAnims.previews(m, prev);
		System.out.println("aperçus écrits dans " + prev.getPath());
	}

	static Cam ortho(double[] target, double[] from) {
		Cam c = new Cam();
		c.ortho = true;
		c.scale = 17;
		c.target = target;
		c.eye = new double[] {target[0] + from[0] * 200, target[1] + from[1] * 200, target[2] + from[2] * 200};
		return c;
	}

	/** Caméra en perspective : lacet (0 = de face, 90 = côté droit du personnage), tangage, distance. */
	static Cam persp(double[] target, double yawDeg, double pitchDeg, double dist) {
		Cam c = new Cam();
		c.fov = 30;
		c.target = target;
		double y = Math.toRadians(yawDeg), p = Math.toRadians(pitchDeg);
		c.eye = new double[] {target[0] + Math.sin(y) * Math.cos(p) * dist, target[1] + Math.sin(p) * dist, target[2] - Math.cos(y) * Math.cos(p) * dist};
		return c;
	}

	static double[] posedRel(Bb.Model m, String group, double dx, double dy, double dz) {
		double[] o = m.find(group).origin;
		return posed(m, group, o[0] + dx, o[1] + dy, o[2] + dz);
	}

	static void shift(Bb.Group g, double dy) {
		if (g.origin != null) g.origin[1] += dy;
		for (Object o : g.children) {
			if (o instanceof Bb.Group c) {
				shift(c, dy);
			} else if (o instanceof Bb.Cube c) {
				c.from[1] += dy;
				c.to[1] += dy;
				c.origin[1] += dy;
			}
		}
	}

	/** Sol en damier (aperçus animés). */
	static void floorTris(List<Tri3> out) {
		for (int gx = -4; gx < 4; gx++)
			for (int gz = -4; gz < 4; gz++) {
				int col = ((gx + gz) & 1) == 0 ? 0x4A505C : 0x434853;
				double x1 = gx * 16, z1 = gz * 16;
				double[][] p = {{x1, -0.02, z1}, {x1 + 16, -0.02, z1}, {x1 + 16, -0.02, z1 + 16}, {x1, -0.02, z1 + 16}};
				double[] n = {0, 1, 0};
				out.add(new Tri3(new double[][] {p[0], p[2], p[1]}, null, null, 1, 1, n, col));
				out.add(new Tri3(new double[][] {p[0], p[3], p[2]}, null, null, 1, 1, n, col));
			}
	}

	/** Triangles du seul sous-arbre « only » (tout le modèle si null), même calcul que Render.quads, avec la pose donnée. */
	static List<Tri3> subTris(Bb.Model m, Render.Pose pose, String only) {
		List<Tri3> out = new ArrayList<>();
		subWalk(m, m.root, Render.ident(), pose, only, false, out);
		return out;
	}

	static void subWalk(Bb.Model m, Bb.Group g, double[] parent, Render.Pose pose, String only, boolean in, List<Tri3> out) {
		in |= only == null || g.name.equals(only);
		double[] p = pose == null ? null : pose.bones.get(g.name);
		double rx = g.rot[0], ry = g.rot[1], rz = g.rot[2];
		if (p != null) { rx += p[0]; ry += p[1]; rz += p[2]; }
		double[] o = g.origin;
		double[] mat = Render.mul(parent, Render.mul(Render.tr(o[0], o[1], o[2]), Render.mul(Render.rzyx(rx, ry, rz), Render.tr(-o[0], -o[1], -o[2]))));
		for (Object ch : g.children) {
			if (ch instanceof Bb.Group c) {
				subWalk(m, c, mat, pose, only, in, out);
			} else if (in && ch instanceof Bb.Cube c) {
				double[] co = c.origin;
				double[] cm = Render.mul(mat, Render.mul(Render.tr(co[0], co[1], co[2]), Render.mul(Render.rzyx(c.rot[0], c.rot[1], c.rot[2]), Render.tr(-co[0], -co[1], -co[2]))));
				for (int f = 0; f < 6; f++) {
					Bb.Face fc = c.faces[f];
					if (fc == null) continue;
					double[][] cs = Render.faceCorners(f, c.from, c.to);
					double[][] pts = new double[4][];
					for (int i = 0; i < 4; i++) pts[i] = Render.apply(cm, cs[i][0], cs[i][1], cs[i][2]);
					double[][] uv = {{fc.u1, fc.v1}, {fc.u2, fc.v1}, {fc.u2, fc.v2}, {fc.u1, fc.v2}};
					Bb.Tex t = m.textures.get(fc.tex);
					double[] n0 = Render.normal(pts), n = {-n0[0], -n0[1], -n0[2]};
					out.add(new Tri3(new double[][] {pts[0], pts[1], pts[2]}, new double[][] {uv[0], uv[1], uv[2]}, t.img, m.texW, m.texH, n, 0));
					out.add(new Tri3(new double[][] {pts[0], pts[2], pts[3]}, new double[][] {uv[0], uv[2], uv[3]}, t.img, m.texW, m.texH, n, 0));
				}
			}
		}
	}

	static void caption(BufferedImage img, String text) {
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setFont(new Font("Segoe UI", Font.BOLD, 22));
		g.setColor(new Color(0xF2E6C8));
		g.drawString(text, 22, img.getHeight() - 24);
		g.dispose();
	}

	static int countGroups(Bb.Group g) {
		int n = 1;
		for (Object o : g.children) if (o instanceof Bb.Group c) n += countGroups(c);
		return n;
	}

	static void save(BufferedImage img, File dir, String name) throws Exception {
		ImageIO.write(img, "png", new File(dir, name + ".png"));
	}
}
