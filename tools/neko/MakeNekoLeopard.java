import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;

import javax.imageio.ImageIO;

/**
 * Neko Neko no Mi, modèle Léopard : forme LÉOPARD (grand félin à quatre pattes), en cubes, même style que l'hybride validé
 * (aucun Blender). Référence : forme bête de Rob Lucci (wiki One Piece) : léopard massif doré à rosettes noires en C,
 * poitrine, ventre, menton et pattes blancs, griffes noires ; il garde son pantalon (ici le même short déchiré et la même
 * ceinture que la forme hybride) sur l'arrière-train ; longue queue tachetée.
 *
 * Réutilise tout le générateur de l'hybride (MakeNekoHybrid : cubes, palette, rosettes, ombrage, rangement de la texture,
 * rendu des aperçus) ; ici : le squelette du quadrupède, la pose, et la peinture propre au léopard. La tête est celle de
 * l'hybride (validée), déplacée devant le cou : ses détails (yeux, larmiers, gueule) sont peints dans son repère d'origine.
 *
 * Repère Blockbench : 16 = 1 bloc, Y vers le haut, le léopard regarde -Z, sa DROITE est en +X. Pose de référence (celle
 * de la peinture) : corps horizontal, pattes droites ; la pose de prédateur est faite par les rotations des groupes.
 *
 *   javac -encoding UTF-8 -d build/tools-neko tools/phoenix/Bb.java tools/phoenix/Render.java tools/neko/MakeNekoHybrid.java tools/neko/NekoAnims.java tools/neko/MakeNekoLeopard.java
 *   java -Djava.awt.headless=true -cp build/tools-neko MakeNekoLeopard        ("vite" : sans aperçus)
 * Sorties : tools/neko/models/neko_leopard.bbmodel + .png, tools/neko/apercus/leopard/*.png
 */
public class MakeNekoLeopard extends MakeNekoHybrid {
	/** Décalage de la tête de l'hybride (repère de peinture d'origine -> place sur le léopard). */
	static final double OY = -24, OZ = -22;

	// ================================================================== construction

	static Bb.Cube hc(Bb.Group g, String name, double x1, double y1, double z1, double x2, double y2, double z2, Mat mat, Part part, int side) {
		return cube(g, name, x1, y1 + OY, z1 + OZ, x2, y2 + OY, z2 + OZ, mat, part, side);
	}

	static Bb.Cube hsc(Bb.Group g, String name, int s, double xa, double y1, double z1, double xb, double y2, double z2, Mat mat, Part part) {
		return sc(g, name, s, xa, y1 + OY, z1 + OZ, xb, y2 + OY, z2 + OZ, mat, part);
	}

	static Bb.Cube hrot(Bb.Cube c, int s, double rx, double ry, double rz, double ox, double oy, double oz) {
		return rot(c, s, rx, ry, rz, ox, oy + OY, oz + OZ);
	}

	/** Pose de prédateur (rotations des groupes) : pattes avant et arrière, cou, tête, queue. */
	static final double FRONT_PAW = -10, HIND_TOES = -5;

	static Bb.Model build() {
		Bb.Model m = new Bb.Model("neko_leopard", TEX, TEX);
		Mat F = Mat.FUR;
		Bb.Group root = grp(m.root, "root", 0, 0, 0, 0, 0, 0);

		// ---------------------------------------------------------------- corps (milieu : ventre et taille)
		Bb.Group body = grp(root, "body", 0, 18, 0, 0, 0, 0);
		// taille fine : le ventre remonte vers les hanches (silhouette de félin)
		cube(body, "belly", -5, 14, -6, 5, 22.5, 7, F, Part.TORSO, 0);
		cube(body, "belly_front", -5.5, 12, -6, 5.5, 22.5, -0.5, F, Part.TORSO, 0);
		cube(body, "back_mid", -4.5, 22.5, -6, 4.5, 23.5, 6, F, Part.TORSO, 0);
		for (int s = 1; s >= -1; s -= 2) {
			sc(body, "flank", s, 5, 15, -5, 6, 21.5, 3.5, F, Part.TORSO);
		}

		// ---------------------------------------------------------------- avant du corps : cage thoracique profonde, garrot
		Bb.Group chest = grp(body, "chest", 0, 18.5, -5, 0, 0, 0);
		cube(chest, "ribcage", -6, 11, -18, 6, 24, -5, F, Part.TORSO, 0);
		cube(chest, "brisket", -4.5, 11.5, -19.5, 4.5, 21, -18, F, Part.TORSO, 0);
		cube(chest, "keel", -4, 10, -17, 4, 11, -8, F, Part.TORSO, 0);
		cube(chest, "withers", -4, 24, -16, 4, 25.5, -8, F, Part.TORSO, 0);
		for (int s = 1; s >= -1; s -= 2) {
			sc(chest, "lat", s, 6, 13, -15, 7, 22, -6, F, Part.TORSO);
		}

		// ---------------------------------------------------------------- cou épais et tête (celle de l'hybride)
		Bb.Group neck = grp(chest, "neck", 0, 20, -16.5, 3, 0, 0);
		cube(neck, "neck", -4.5, 15, -25, 4.5, 24.5, -15, F, Part.NECK, 0);
		cube(neck, "throat", -3.5, 14, -24, 3.5, 15, -16, F, Part.NECK, 0);
		cube(neck, "nape", -3.5, 24.5, -23, 3.5, 25.5, -16, F, Part.NECK, 0);

		Bb.Group head = grp(neck, "head", 0, 44.5 + OY, -3 + OZ, -7, 0, 0);
		HEAD = head;
		tag(hc(head, "skull", -5, 45, -10, 5, 52, -2, F, Part.HEAD, 0), "skull");
		hc(head, "skull_top", -4, 52, -9, 4, 53, -3, F, Part.HEAD, 0);
		hc(head, "occiput", -4, 45.5, -2, 4, 51, -1, F, Part.HEAD, 0);
		tag(hc(head, "muzzle", -2.5, 43.5, -13.5, 2.5, 46.5, -10, F, Part.MUZZLE, 0), "muzzle");
		tag(hc(head, "bridge", -1.5, 46.5, -12, 1.5, 48, -9.5, F, Part.HEAD, 0), "bridge nospot");
		hc(head, "nose", -1, 45.5, -14, 1, 47, -13, Mat.NOSE, Part.HEAD, 0);
		for (int s = 1; s >= -1; s -= 2) {
			tag(hrot(hsc(head, "ruff", s, 5, 43.5, -8, 7, 48.5, -3, F, Part.HEAD), s, 0, 12, 0, 5, 46, -8), "ruff");
			tag(hrot(hsc(head, "ruff_low", s, 4.5, 42, -7.5, 6, 44, -3.5, F, Part.HEAD), s, 0, 12, 18, 4.5, 44, -7.5), "ruff");
			tag(hsc(head, "lip", s, 1.5, 43, -13, 3, 44, -10.5, F, Part.MUZZLE), "lip");
			tag(hrot(hsc(head, "brow", s, 0.5, 49.5, -11, 4.5, 50.5, -9.5, F, Part.HEAD), s, 0, 0, 12, 0.5, 50, -10.25), "brow");
			hsc(head, "fang", s, 1.25, 42.5, -13.5, 1.75, 44, -13, Mat.TOOTH, Part.HEAD);
			tag(hrot(hsc(head, "tuft_a", s, 6.5, 42.5, -6.5, 7.5, 45.5, -4, F, Part.HEAD), s, 0, 12, 28, 6.5, 45.5, -5), "tuft");
			tag(hrot(hsc(head, "tuft_b", s, 5.5, 41.5, -6.5, 6.5, 43.5, -4.5, F, Part.HEAD), s, 0, 12, 42, 5.5, 43.5, -5.5), "tuft");
			Bb.Group ear = sg(head, "ear", s, 3.5, 52 + OY, -6.5 + OZ, 8, -22, -12);
			tag(hsc(ear, "ear_base", s, 2, 51.5, -7.25, 5, 54, -5.75, Mat.EAR, Part.HEAD), "ear_base");
			tag(hsc(ear, "ear_mid", s, 2.5, 54, -7, 4.5, 55, -5.75, Mat.EAR, Part.HEAD), "ear_mid");
			tag(hsc(ear, "ear_tip", s, 3, 55, -7, 4, 55.5, -6, Mat.EAR, Part.HEAD), "ear_tip");
		}
		Bb.Group jaw = grp(head, "jaw", 0, 44 + OY, -5.5 + OZ, -2, 0, 0);
		hc(jaw, "jaw", -2, 42, -13, 2, 43.5, -9, F, Part.JAW, 0);
		hc(jaw, "jaw_back", -3, 42.5, -10, 3, 44.5, -6.5, F, Part.JAW, 0);
		hc(jaw, "chin", -1.5, 41.5, -12.5, 1.5, 42, -10, F, Part.JAW, 0);
		for (int s = 1; s >= -1; s -= 2) {
			hsc(jaw, "fang_low", s, 0.75, 43.25, -12.75, 1.25, 44.25, -12.25, Mat.TOOTH, Part.JAW);
		}

		// ---------------------------------------------------------------- pattes avant : omoplate, bras, avant-bras, patte blanche
		for (int s = 1; s >= -1; s -= 2) {
			Bb.Group sh = sg(chest, "shoulder", s, 6.5, 22, -12, 12, 0, 0);
			sc(sh, "scapula", s, 4.5, 14, -16, 8.5, 24, -8.5, F, Part.SHOULDER);
			sc(sh, "scapula_top", s, 5, 24, -14.5, 7.5, 25, -10, F, Part.SHOULDER);
			sc(sh, "delt", s, 5, 15, -17, 8, 21, -16, F, Part.SHOULDER);

			Bb.Group ua = sg(sh, "upper_arm", s, 6.75, 16.5, -12.5, -32, 0, 0);
			sc(ua, "humerus", s, 4.75, 9, -15.5, 8.75, 17, -9.5, F, Part.ARM);
			sc(ua, "tricep", s, 5.25, 10.5, -9.5, 8.25, 16, -8, F, Part.ARM);

			Bb.Group fa = sg(ua, "forearm", s, 6.75, 10, -12.5, 25, 0, 0);
			sc(fa, "forearm", s, 4.75, 3.5, -14.75, 8.75, 10.5, -10.25, F, Part.FOREARM);
			sc(fa, "forearm_mus", s, 4.5, 6.5, -15.25, 9, 10.5, -9.75, F, Part.FOREARM);

			// grosse patte ronde, 4 doigts, griffes noires
			Bb.Group paw = sg(fa, "front_paw", s, 6.75, 3.75, -12.5, FRONT_PAW, 0, 0);
			sc(paw, "wrist", s, 5, 2.25, -14.25, 8.5, 4.25, -10.75, F, Part.HAND);
			tag(sc(paw, "paw", s, 4.5, 0, -16.5, 9.5, 2.5, -10.5, F, Part.HAND), "paw");
			double[] tx = {4.5, 5.75, 7, 8.25};
			double[] tz = {-17.75, -18.5, -18.5, -17.75};
			for (int k = 0; k < 4; k++) {
				sc(paw, "toe" + (k + 1), s, tx[k], 0, tz[k], tx[k] + 1, 2, -16.5, F, Part.FINGER);
				double xc = tx[k] + 0.5;
				rot(sc(paw, "toe" + (k + 1) + "_claw", s, xc - 0.25, 0.25, tz[k] - 0.75, xc + 0.25, 1.25, tz[k] + 0.25, Mat.CLAW, Part.FINGER), s, -25, 0, 0, xc, 1.25, tz[k]);
			}
		}

		// ---------------------------------------------------------------- arrière : short déchiré et ceinture (comme l'hybride)
		Bb.Group pelvis = grp(body, "pelvis", 0, 19, 6, 0, 0, 0);
		tag(cube(pelvis, "shorts_hips", -6, 14, 6, 6, 21.5, 18.5, Mat.CLOTH, Part.PELVIS, 0), "shorts_hips");
		tag(cube(pelvis, "shorts_top", -5, 21.5, 6.5, 5, 23.5, 18, Mat.CLOTH, Part.PELVIS, 0), "shorts_hips");   // croupe arrondie
		tag(cube(pelvis, "shorts_rump", -5, 14.5, 18.5, 5, 22.5, 19.5, Mat.CLOTH, Part.PELVIS, 0), "shorts_hips");
		cube(pelvis, "belt", -6.5, 13.5, 5.5, 6.5, 24, 7, Mat.BELT, Part.PELVIS, 0);
		cube(pelvis, "buckle", -1.25, 13, 5.25, 1.25, 13.5, 7.25, Mat.METAL, Part.PELVIS, 0);

		// ---------------------------------------------------------------- pattes arrière : cuisse (short), jarret, pied blanc
		// (pose de référence droite et plus longue que l'avant : une fois fléchie, la hanche arrive à la hauteur du garrot)
		for (int s = 1; s >= -1; s -= 2) {
			Bb.Group th = sg(pelvis, "thigh", s, 5.5, 20.5, 12, 22, 0, 0);
			tag(sc(th, "shorts_leg", s, 2.25, 10, 6.75, 9.5, 21.5, 17.75, Mat.CLOTH, Part.THIGH), "shorts_leg");
			sc(th, "thigh", s, 3, 8.5, 7.5, 9, 22, 17, F, Part.THIGH);

			Bb.Group sn = sg(th, "shin", s, 6, 9.5, 12, -58, 0, 0);
			sc(sn, "shin", s, 4.25, 2.5, 10, 7.75, 10, 14, F, Part.SHIN);
			sc(sn, "calf", s, 4.5, 5, 14, 7.5, 10, 15.5, F, Part.SHIN);

			Bb.Group ft = sg(sn, "hind_foot", s, 6, 3, 12, 41, 0, 0);
			sc(ft, "metatarsal", s, 4.5, -0.5, 10.5, 7.5, 3.5, 13.5, F, Part.FOOT);
			sc(ft, "hock", s, 4.75, 1.5, 13.5, 7.25, 3.5, 14.5, F, Part.FOOT);

			Bb.Group to = sg(ft, "hind_toes", s, 6, 0, 11.5, HIND_TOES, 0, 0);
			tag(sc(to, "paw", s, 3.5, -1.25, 8.5, 8.5, 1.25, 13.5, F, Part.TOE), "paw");
			double[] tx = {3.5, 4.75, 6, 7.25};
			double[] tz = {7.25, 6.5, 6.5, 7.25};
			for (int k = 0; k < 4; k++) {
				sc(to, "toe" + (k + 1), s, tx[k], -1.25, tz[k], tx[k] + 1, 0.75, 8.5, F, Part.TOE);
				double xc = tx[k] + 0.5;
				rot(sc(to, "toe" + (k + 1) + "_claw", s, xc - 0.25, -1, tz[k] - 0.75, xc + 0.25, 0, tz[k] + 0.25, Mat.CLAW, Part.TOE), s, -25, 0, 0, xc, 0, tz[k]);
			}
		}

		// ---------------------------------------------------------------- longue queue (12 segments, ~2,2 blocs), bout relevé
		double[] tt = {3.5, 3.5, 3, 3, 3, 3, 2.5, 2.5, 2.5, 2, 2, 2};
		double[] tl = {3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 2.5, 2.5};
		double[] trx = {22, 8, 4, 2, 0, -4, -8, -12, -14, -14, -14, -12};
		double[] tryy = {3, 3, 2, 2, 1, 0, -1, -2, -3, -3, -3, -3};
		Bb.Group prev = pelvis;
		double z0 = 18.75, ty = 21;
		for (int i = 0; i < tt.length; i++) {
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

	// ================================================================== peinture du léopard

	static boolean isHead(Meta mt) {
		return mt.part == Part.HEAD || mt.part == Part.MUZZLE || mt.part == Part.JAW;
	}

	/** Position dans le repère de peinture de la tête de l'hybride (pour les détails du visage). */
	static double[] hs(Meta mt, double[] p) {
		return isHead(mt) ? new double[] {p[0], p[1] - OY, p[2] - OZ} : p;
	}

	static int patTypeL(Meta mt) {
		if (mt.mat != Mat.FUR || mt.tag.contains("nospot")) return 0;
		return switch (mt.part) {
			case TORSO, NECK, SHOULDER, ARM, THIGH, FOREARM, SHIN -> 1;
			case TAIL -> mt.seg <= 7 ? 1 : 0;
			case HEAD -> 2;
			case FOOT -> 3;
			default -> 0;   // pattes blanches (comme Lucci), museau, mâchoire
		};
	}

	/** Part de pelage clair : 0 = doré, 1 = blanc crème (poitrine, ventre, menton, intérieur des membres, pattes). */
	static double ventralL(Meta mt, double[] p, double[] hp, double[] n) {
		if (isHead(mt)) return ventral(mt, hp, n);
		boolean front = n[2] < -0.5, back = n[2] > 0.5, up = n[1] > 0.5, down = n[1] < -0.5;
		boolean inner = mt.side != 0 && n[0] * mt.side < -0.5;
		boolean outer = mt.side != 0 && n[0] * mt.side > 0.5;
		return switch (mt.part) {
			case TORSO -> {
				if (down) yield 1;
				if (up) yield 0;
				if (front) yield p[1] < 21.5 ? 1 : 0.25;                     // plastron blanc
				double y0 = p[2] < -8 ? 15.5 : 14.5;                         // bande blanche le long du ventre
				yield 1 - sm(y0 - 1.2, y0 + 1.2, p[1]);
			}
			case NECK -> down ? 1 : up ? 0 : front ? 1 : 1 - sm(17, 20.5, p[1]);
			case SHOULDER -> down ? 0.6 : inner ? 0.5 : front && p[1] < 19 ? 0.45 : 0;
			case ARM -> inner ? 0.85 : front ? 0.45 : back ? 0.2 : 0;
			case FOREARM -> p[1] < 4.75 ? 1 : inner ? 0.85 : front ? 0.5 : back ? 0.3 : 0;
			case HAND, FINGER, TOE -> up ? 0.9 : 1;                          // « gants » blancs
			case THIGH -> inner ? 0.8 : front ? 0.3 : 0;
			case SHIN -> inner ? 0.8 : back ? 0.4 : front ? 0.25 : 0;
			case FOOT -> p[1] < 1 ? 1 : back || inner ? 0.8 : outer ? 0.15 : 0.3;
			case TAIL -> down ? 1 : up ? 0 : (p[1] < 21 ? 0.45 : 0);
			default -> 0;
		};
	}

	static int furL(Bb.Cube c, Meta mt, int f, double[] p, double[] n, int i, int j, int w, int h) {
		double[] hp = hs(mt, p);
		double vw = ventralL(mt, p, hp, n);
		double jit = (h3((long) Math.floor(p[0] * 2), (long) Math.floor(p[1] * 2), (long) Math.floor(p[2] * 2), 11) - 0.5) * 0.34;
		double k = vw + jit;
		int[] rmp = k > 0.62 ? CREAM : k > 0.3 ? SAND : GOLD;
		double base = rmp == CREAM ? 3.3 : 3.0;
		// dos plus foncé (garrot, colonne, dessus de la queue), comme un vrai léopard
		if ((mt.part == Part.TORSO || mt.part == Part.NECK || mt.part == Part.TAIL) && n[1] > 0.6) base -= 0.45;
		if (mt.part == Part.HEAD && n[1] > 0.6) base -= 0.25;
		double v = value(c, f, p, n, i, j, w, h, base);
		if (mt.part == Part.TORSO && n[1] > 0.6 && Math.abs(p[0]) < 0.3) v -= 0.6;   // ligne du dos
		int col = ramp(rmp, v);

		int pat = patTypeL(mt) == 0 ? 0 : pattern(mt, p, k);
		if (mt.part == Part.HEAD && mt.tag.contains("skull") && f == 0 && hp[1] > 46.9 && hp[1] < 50.6) pat = 0;
		if (pat == 1) col = DARK[clamp((int) Math.round(v * 0.5), 0, 2)];
		else if (pat == 2) col = rmp == GOLD ? ROS[clamp((int) Math.round(v - 0.8), 0, 3)] : ramp(GOLD, v - 0.3);

		// anneaux noirs vers le bout de la queue, bout noir
		if (mt.part == Part.TAIL && mt.seg >= 8) {
			double u = (p[2] - mt.segZ0) / mt.segLen;
			if (mt.seg == 11) {
				col = u < 0.12 && n[1] < 0.5 ? ramp(DARK, 1.2 + v * 0.3) : DARK[clamp((int) Math.round(v * 0.45), 0, 3)];
			} else if (u > 0.28 && u < 0.72 + 0.08 * (vnoise(p[0] * 3, p[1] * 3, 0, 5) - 0.5) && n[1] > -0.5) {
				col = DARK[clamp((int) Math.round(v * 0.5), 0, 2)];
			}
		}
		col = featuresL(c, mt, f, p, hp, n, i, j, w, h, v, col);
		return 0xFF000000 | col;
	}

	/** Visage : détails de l'hybride (dans son repère) ; pattes : coussinets sombres dessous. */
	static int featuresL(Bb.Cube c, Meta mt, int f, double[] p, double[] hp, double[] n, int i, int j, int w, int h, double v, int col) {
		if (isHead(mt)) return features(c, mt, f, hp, n, i, j, w, h, v, col);
		if (n[1] < -0.5) {
			if (mt.tag.contains("paw")) {
				double cx = (c.from[0] + c.to[0]) / 2, cz = c.from[2] + (c.to[2] - c.from[2]) * 0.55;
				double dx = (p[0] - cx) / 1.7, dz = (p[2] - cz) / 1.5;
				if (dx * dx + dz * dz < 1) return PAD[1];
				return ramp(CREAM, 2.2);
			}
			// doigts : coussinet au bout seulement
			if (mt.part == Part.FINGER || mt.part == Part.TOE) return j >= h / 2 ? PAD[2] : ramp(CREAM, 2.2);
		}
		// doigts séparés par un trait sombre sur le dessus de la patte
		if ((mt.part == Part.FINGER || mt.part == Part.TOE) && !mt.tag.contains("paw") && Math.abs(n[0]) > 0.5) return ramp(CREAM, 1.6 + v * 0.2);
		return col;
	}

	static int clothL(Bb.Cube c, Meta mt, int f, double[] pl, double[] p, double[] n, int i, int j, int w, int h) {
		boolean leg = mt.tag.contains("shorts_leg");
		double hc = Math.abs(n[2]) > 0.5 ? p[0] : p[2];
		if (leg) {
			if (n[1] < -0.5) return 0;   // bas ouvert
			if (Math.abs(n[1]) < 0.5) {
				// ourlet déchiré au-dessus du genou
				double ly = pl[1] - c.from[1];
				long col = (long) Math.floor(hc * 2 + (n[0] + n[2]) * 7);
				double cut = 0.25 + 1.1 * (0.5 + 0.35 * Math.sin(hc * 3.1 + mt.side) + 0.3 * (hash(col * 977 + 13) - 0.5));
				if (ly < cut) return 0;
				if (ly < cut + 0.5 && hash(col * 31 + j) > 0.35) return 0xFF000000 | CLOTH[4];
				// accrocs : flanc extérieur de la cuisse droite, arrière de la cuisse gauche
				boolean outer = n[0] * mt.side > 0.5;
				if ((outer && mt.side > 0) || (mt.side < 0 && n[2] > 0.5)) {
					double ex = outer ? (pl[2] - 12.5) / 1.1 : (pl[0] + 5.75) / 1.1, ey = (pl[1] - 15.5) / 0.75;
					double e = ex * ex + ey * ey;
					if (e < 1) return 0;
					if (e < 1.9 && hash((long) i * 131 + j * 7L + mt.side) > 0.3) return 0xFF000000 | CLOTH[4];
				}
			}
		}
		double v = value(c, f, p, n, i, j, w, h, 2.5);
		if (Math.abs(n[1]) < 0.5) v += Math.sin(hc * 1.9 + 3 * vnoise(p[0] * 0.5, p[1] * 0.5, p[2] * 0.5, 9)) * 0.55;
		else v += Math.sin(p[2] * 1.4 + 3 * vnoise(p[0] * 0.5, 0, p[2] * 0.5, 9)) * 0.4;   // plis en travers du dos
		// coutures : milieu des flancs, milieu du dos (arrière du short)
		if (Math.abs(n[0]) > 0.5 && Math.abs(n[1]) < 0.5) {
			double mid = leg ? (c.from[2] + c.to[2]) / 2 : 12.5;
			double d = Math.abs(pl[2] - mid);
			if (!leg) d = Math.abs(pl[1] - 18);
			if (d < 0.26) return 0xFF000000 | CLOTH[0];
			if (d < 0.76 && (leg ? (j & 1) : (i & 1)) == 0) return 0xFF000000 | CLOTH[4];
		}
		if (!leg && n[1] > 0.5 && Math.abs(p[0]) < 0.26) return 0xFF000000 | CLOTH[0];
		return 0xFF000000 | ramp(CLOTH, v);
	}

	static int paintL(Bb.Cube c, int f, double[] pl, double[] p, double[] n, int i, int j, int w, int h) {
		Meta mt = META.get(c);
		return switch (mt.mat) {
			case FUR -> furL(c, mt, f, p, n, i, j, w, h);
			case CLOTH -> clothL(c, mt, f, pl, p, n, i, j, w, h);
			default -> 0xFF000000 | paintRaw(c, mt, f, pl, p, n, i, j, w, h);
		};
	}

	/** Même rangement et même densité que l'hybride (2 texels par pixel de modèle), peinture du léopard. */
	static BufferedImage textureL(Bb.Model m) {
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
		IdentityHashMap<Bb.Group, List<Texel>> cand = new IdentityHashMap<>();
		IdentityHashMap<Bb.Group, Integer> types = new IdentityHashMap<>();
		IdentityHashMap<Bb.Group, Boolean> small = new IdentityHashMap<>();
		for (FaceRef fr : faces) {
			Meta mt = META.get(fr.c());
			int type = patTypeL(mt);
			if (type == 0) continue;
			double[][] r = rotMat(fr.c());
			double[] n = dirWorld(r, NORMALS[fr.f()]);
			double[][] k = Render.faceCorners(fr.f(), fr.c().from, fr.c().to);
			double[] tu = Render.norm(dirWorld(r, Render.sub(k[1], k[0]))), tv = Render.norm(dirWorld(r, Render.sub(k[3], k[0])));
			List<Texel> l = cand.computeIfAbsent(mt.group, g -> new ArrayList<>());
			types.merge(mt.group, type, Math::min);
			small.put(mt.group, mt.part == Part.TAIL || mt.part == Part.FOREARM || mt.part == Part.SHIN || mt.part == Part.NECK);
			for (int j = 0; j < fr.h(); j++)
				for (int i = 0; i < fr.w(); i++) {
					double[] p = toWorld(fr.c(), r, facePoint(fr.c(), fr.f(), (i + 0.5) / fr.w(), (j + 0.5) / fr.h()));
					double[] hp = hs(mt, p);
					if (mt.tag.contains("skull") && fr.f() == 0 && hp[1] > 46.4 && hp[1] < 51) continue;
					l.add(new Texel(p, n, tu, tv));
				}
		}
		for (Bb.Group g : cand.keySet()) placeCenters(g, cand.get(g), types.get(g), small.get(g));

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
					img.setRGB(x + i, y + j, paintL(fr.c(), fr.f(), pl, p, n, i, j, fr.w(), fr.h()));
				}
			used += fr.w() * fr.h();
			x += fr.w();
			rowH = Math.max(rowH, fr.h());
		}
		System.out.printf(Locale.ROOT, "texture : %d faces, %d cachées supprimées, %.0f %% de la texture, hauteur utilisée %d px%n",
				faces.size(), culled, 100.0 * used / (TEX * TEX), y + rowH);
		return img;
	}

	// ================================================================== pose : les quatre pattes au sol

	static double minY(Bb.Model m, String only) {
		double lo = 1e9;
		for (Tri3 t : subTris(m, null, only)) for (double[] p : t.p()) lo = Math.min(lo, p[1]);
		return lo;
	}

	/** Incline le corps pour que pattes avant et arrière touchent le sol ensemble ; les pattes restent à plat. */
	static double level(Bb.Model m) {
		Bb.Group body = m.find("body");
		double theta = 0;
		for (int it = 0; it < 4; it++) {
			double lo = -8, hi = 8;
			for (int k = 0; k < 40; k++) {
				double mid = (lo + hi) / 2;
				body.rot[0] = mid;
				double d = minY(m, "right_front_paw") - minY(m, "right_hind_toes");
				if (d > 0) hi = mid;
				else lo = mid;
			}
			theta = (lo + hi) / 2;
			body.rot[0] = theta;
			for (int s = 1; s >= -1; s -= 2) {
				String side = s > 0 ? "right_" : "left_";
				m.find(side + "front_paw").rot[0] = FRONT_PAW - theta;
				m.find(side + "hind_toes").rot[0] = HIND_TOES - theta;
			}
		}
		return theta;
	}

	// ================================================================== principal

	public static void main(String[] args) throws Exception {
		Bb.Model m = build();
		BufferedImage tex = textureL(m);
		m.textures.add(new Bb.Tex("neko_leopard", tex));
		double theta = level(m);
		double low = 1e9;
		for (Render.Quad q : Render.quads(m, null)) for (double[] p : q.p()) low = Math.min(low, p[1]);
		shift(m.root, -low);
		LeopardAnims.add(m);   // animations Blockbench (repos, allures, saut, virage, coup de patte, transformations)

		File models = new File("tools/neko/models"), prev = new File("tools/neko/apercus/leopard");
		models.mkdirs();
		prev.mkdirs();
		Files.writeString(new File(models, "neko_leopard.bbmodel").toPath(), Bb.toBbmodel(m), StandardCharsets.UTF_8);
		ImageIO.write(tex, "png", new File(models, "neko_leopard.png"));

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
		double withers = -1e9;
		for (Tri3 t : subTris(m, null, "right_shoulder")) for (double[] p : t.p()) withers = Math.max(withers, p[1]);
		System.out.printf(Locale.ROOT, "%d cubes, %d os ; corps incliné de %.2f° ; hauteur %.2f blocs (garrot %.2f), largeur %.2f, longueur %.2f blocs (z %.1f..%.1f)%n",
				m.cubeCount(), groups, theta, (maxY - minY) / 16, withers / 16, (maxX - minX) / 16, (maxZ - minZ) / 16, minZ, maxZ);
		System.out.printf(Locale.ROOT, "pattes : avant %.2f, arrière %.2f (sol = 0)%n", minY(m, "right_front_paw"), minY(m, "right_hind_toes"));
		if (args.length > 0 && args[0].equals("vite")) return;
		if (args.length > 0 && args[0].equals("attaques")) {
			Bb.Model hyb = LeopardAnims.hybrid();
			NekoAttackAnims.previews(m, hyb, prev);
			System.out.println("aperçus des techniques écrits dans " + prev.getPath());
			return;
		}
		if (args.length > 0 && args[0].equals("anims")) {
			LeopardAnims.previews(m, LeopardAnims.hybrid(), prev);
			System.out.println("aperçus animés écrits dans " + prev.getPath());
			return;
		}
		LeopardPreviews.write(m, tex, prev, maxY);
		System.out.println("aperçus écrits dans " + prev.getPath());
	}
}
