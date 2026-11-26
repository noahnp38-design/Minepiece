import java.awt.image.BufferedImage;



/**
 * Tori Tori no Mi, modèle Phénix : fruit ovale allongé façon « ananas fantastique ». Rangées d'écailles-plumes en spirale
 * (vraies boîtes inclinées qui se chevauchent), petites pointes recourbées, cœur bleu profond dans les creux. Au sommet,
 * une grande couronne dorée en plumes / flammes : plume centrale en 3 segments courbés, deux grandes plumes supérieures,
 * pointes latérales, branches courbes symétriques, base avec motif cœur / goutte.
 * Coordonnées du modèle d'objet Minecraft (0..16, centre x = z = 8). Texture 64 x 64 (2 texels par pixel de modèle).
 */
public final class Fruit implements Pal {
	static void px(BufferedImage im, int x, int y, int c) { Paint.px(im, x, y, c); }
	static int ramp(int[] r, double t) { return Paint.ramp(r, t); }
	public static final int TW = 64, TH = 64;
	// régions de texture (texels)
	static final int[][] SCALE = {{0, 0}, {8, 0}, {16, 0}, {24, 0}};   // 8x8 chacune
	static final int[] SCALE_SIDE = {32, 0};                         // 4x8
	static final int[] CORE = {0, 8};                                // 16x16
	static final int[] SPIKE = {36, 0};                              // 4x8
	static final int[] PLUME = {40, 0};                              // 8x16
	static final int[] PLUME_B = {48, 0};                            // 8x16
	static final int[] GOLD_BASE = {56, 0};                          // 8x8
	static final int[] HEART = {56, 8};                              // 8x8
	static final int[] GOLD_SIDE = {16, 8};                          // 4x8 (tranches dorées)

	private Fruit() {}

	public static BufferedImage texture() {
		BufferedImage im = Paint.img(TW, TH);
		// écailles : reflet blanc bleuté en haut, cyan, dégradé jusqu'au bleu profond du creux en bas, une strie de spirale
		int[][] tops = {{PALE, CYAN, CYAN, TURQ, LAGOON, AZURE, ROYAL, DEEP},
				{CYAN, TURQ, TURQ, LAGOON, LAGOON, AZURE, ROYAL, DEEP},
				{TURQ, LAGOON, LAGOON, AZURE, AZURE, ROYAL, DEEP, ABYSS},
				{CYAN, CYAN, TURQ, TURQ, LAGOON, AZURE, ROYAL, DEEP}};
		for (int s = 0; s < 4; s++) {
			int x0 = SCALE[s][0], y0 = SCALE[s][1];
			for (int j = 0; j < 8; j++)
				for (int i = 0; i < 8; i++) {
					int c = tops[s][j];
					// bord arrondi de l'écaille : coins du bas plus sombres
					double dx = Math.abs(i - 3.5) / 3.5;
					if (j >= 5 && dx > 0.7) c = tops[s][Math.min(7, j + 1)];
					// strie de spirale diagonale
					if ((i + j * 2 + s) % 7 == 0 && j > 0 && j < 7) c = Paint.lerp(c, DEEP, 0.45);
					// éclat lumineux
					if (j == 1 && i == 2 && s != 2) c = WHITE_BLUE;
					px(im, x0 + i, y0 + j, c);
				}
			// liseré clair en haut, ombre en bas
			for (int i = 2; i < 6; i++) px(im, x0 + i, y0, s == 2 ? TURQ : s == 0 ? WHITE_BLUE : PALE);
		}
		for (int j = 0; j < 8; j++) for (int i = 0; i < 4; i++) px(im, SCALE_SIDE[0] + i, SCALE_SIDE[1] + j, ramp(BLUE_RAMP, 0.25 + 0.05 * i + (7 - j) * 0.03));
		// cœur du fruit : bleu profond avec spirales
		for (int j = 0; j < 16; j++)
			for (int i = 0; i < 16; i++) {
				double sw = Math.sin((i + j) * 0.8) + Math.cos((i - j) * 0.55);
				int c = sw > 0.9 ? ROYAL : sw > -0.4 ? DEEP : ABYSS;
				if (Paint.hash(i, j, 3) > 0.93) c = AZURE;
				px(im, CORE[0] + i, CORE[1] + j, c);
			}
		// pointe recourbée : pâle à l'extrémité
		for (int j = 0; j < 8; j++) for (int i = 0; i < 4; i++) px(im, SPIKE[0] + i, SPIKE[1] + j, j < 2 ? WHITE_BLUE : j < 4 ? PALE : j < 6 ? CYAN : TURQ);
		// plumes dorées de la couronne (pointe en haut) : creux orange foncé au centre, arêtes crème, reflet blanc
		for (int p = 0; p < 2; p++) {
			int x0 = p == 0 ? PLUME[0] : PLUME_B[0], y0 = PLUME[1];
			for (int j = 0; j < 16; j++)
				for (int i = 0; i < 8; i++) {
					double v = j / 15.0;                // 0 = pointe (haut), 1 = base
					double dx = Math.abs(i - 3.5);
					int c;
					if (dx < 0.6) c = p == 0 ? DARK_ORANGE : EMBER;          // creux (nervure)
					else if (dx < 1.6) c = v < 0.3 ? YELLOW : ORANGE;
					else if (dx < 2.6) c = v < 0.5 ? CREAM : GOLD;
					else c = v < 0.25 ? WHITE_GOLD : YELLOW;                 // arête
					if ((i + j) % 5 == 0 && dx > 0.6 && dx < 2.6) c = Paint.lerp(c, DARK_ORANGE, 0.5);
					if (j < 2 && dx < 1.6) c = WHITE_GOLD;                   // reflet de pointe
					px(im, x0 + i, y0 + j, c);
				}
		}
		for (int j = 0; j < 8; j++)
			for (int i = 0; i < 8; i++) {
				int c = (i + j) % 3 == 0 ? ORANGE : j < 2 ? CREAM : GOLD;
				if (i == 0 || i == 7) c = DARK_ORANGE;
				px(im, GOLD_BASE[0] + i, GOLD_BASE[1] + j, c);
			}
		for (int j = 0; j < 8; j++) for (int i = 0; i < 4; i++) px(im, GOLD_SIDE[0] + i, GOLD_SIDE[1] + j, i == 0 ? DARK_ORANGE : i == 3 ? YELLOW : ORANGE);
		// motif coeur / goutte doré : contour crème, intérieur orange foncé, reflet
		String[] heart = {
				"cGGGGGGc",
				"GYCYYCYG",
				"GOOYYOOG",
				"GOOOOOOG",
				"cGOOOOGc",
				".cGOOGc.",
				"..cGGc..",
				"...cc..."};
		for (int j = 0; j < 8; j++)
			for (int i = 0; i < 8; i++) {
				char ch = heart[j].charAt(i);
				int c = switch (ch) {
					case 'G' -> GOLD;
					case 'Y' -> CREAM;
					case 'C' -> WHITE_GOLD;
					case 'O' -> DARK_ORANGE;
					case 'c' -> ORANGE;
					default -> YELLOW;
				};
				px(im, HEART[0] + i, HEART[1] + j, c);
			}
		return im;
	}

	static void faces(Bb.Cube c, int[] front, int fw, int fh, int[] side, int sw, int sh) {
		c.face(0, front[0], front[1], front[0] + fw, front[1] + fh, 0);                       // nord = face visible
		c.face(2, side[0], side[1], side[0] + sw, side[1] + sh, 0);
		c.face(1, side[0], side[1], side[0] + Math.min(sw, 2), side[1] + sh, 0);
		c.face(3, side[0], side[1], side[0] + Math.min(sw, 2), side[1] + sh, 0);
		c.face(4, front[0], front[1], front[0] + fw, front[1] + 1, 0);
		c.face(5, side[0], side[1] + sh - 1, side[0] + sw, side[1] + sh, 0);
	}

	static void all(Bb.Cube c, int[] r, int w, int h) {
		for (int f = 0; f < 6; f++) c.face(f, r[0], r[1], r[0] + w, r[1] + h, 0);
	}

	public static Bb.Model build() {
		Bb.Model m = new Bb.Model("tori_tori_phoenix_fruit", TW, TH);
		m.textures.add(new Bb.Tex("tori_phoenix_fruit.png", texture()));
		Bb.Group fruit = m.root.group("fruit", 8, 0, 8);
		Bb.Group core = fruit.group("core", 8, 6.5, 8);
		Bb.Group scales = fruit.group("scales", 8, 6.5, 8);
		Bb.Group spikes = fruit.group("spikes", 8, 6.5, 8);
		Bb.Group crown = fruit.group("crown", 8, 12, 8);

		final double cy = 6.6, ry = 5.9, rx = 4.3;
		// ---- cœur : prismes octogonaux empilés
		for (double y = 0.9; y < 12.3; y += 1.4) {
			double ym = y + 0.7;
			double r = rx * Math.sqrt(Math.max(0, 1 - Math.pow((ym - cy) / ry, 2))) - 0.55;
			if (r < 0.6) continue;
			for (int k = 0; k < 2; k++) {
				Bb.Cube c = new Bb.Cube("core_" + (int) (y * 10) + "_" + k, new double[] {8 - r, y, 8 - r}, new double[] {8 + r, y + 1.45, 8 + r});
				c.rot(0, k * 45, 0, new double[] {8, ym, 8});
				all(c, CORE, 16, 16);
				core.add(c);
			}
		}
		// ---- écailles-plumes en spirale (7 rangées), chevauchement en tuiles, bas de chaque écaille soulevé
		int rows = 8;
		int idx = 0;
		for (int k = 0; k < rows; k++) {
			double y = 1.35 + k * 1.42;
			double r = rx * Math.sqrt(Math.max(0, 1 - Math.pow((y - cy) / ry, 2)));
			int n = r < 2.4 ? 5 : r < 3.4 ? 7 : 8;
			double slope = Math.toDegrees(Math.atan2((y - cy) / (ry * ry), r / (rx * rx)));
			for (int j = 0; j < n; j++) {
				double th = 2 * Math.PI * j / n + k * 0.52;
				double w = 2 * Math.PI * r / n * 1.22;
				double h = 2.35 + (r > 3.4 ? 0.35 : 0);
				double d = 0.8;
				double px = 8 + Math.sin(th) * (r - 0.25), pz = 8 - Math.cos(th) * (r - 0.25);
				Bb.Cube c = new Bb.Cube("scale_" + k + "_" + j, new double[] {px - w / 2, y - h / 2, pz - d}, new double[] {px + w / 2, y + h / 2, pz});
				// orientation : face nord vers l'extérieur (rotation Y = -theta), inclinaison suivant la surface, bas soulevé
				c.rot(slope - 17, -Math.toDegrees(th), (j % 2 == 0 ? 4 : -4), new double[] {px, y, pz});
				int s = (k * 3 + j) % 4;
				if (k == rows - 1) s = 2;
				faces(c, SCALE[s], 8, 8, SCALE_SIDE, 4, 8);
				scales.add(c);
				idx++;
				// petite pointe recourbée au bas d'une écaille sur deux
				if ((j + k) % 2 == 0 && k > 0 && k < rows - 1) {
					double sx = 8 + Math.sin(th) * (r + 0.35), sz = 8 - Math.cos(th) * (r + 0.35);
					double sy = y - h / 2 + 0.2;
					Bb.Cube sp = new Bb.Cube("spike_" + k + "_" + j, new double[] {sx - 0.35, sy, sz - 1.5}, new double[] {sx + 0.35, sy + 0.7, sz});
					sp.rot(-38, -Math.toDegrees(th), 0, new double[] {sx, sy, sz});
					all(sp, SPIKE, 4, 8);
					spikes.add(sp);
				}
			}
		}

		// ---- couronne dorée
		// collerette de base (calice) : 7 pétales dorés inclinés vers l'extérieur
		for (int j = 0; j < 7; j++) {
			double th = 2 * Math.PI * j / 7 + 0.2;
			double px = 8 + Math.sin(th) * 1.35, pz = 8 - Math.cos(th) * 1.35;
			Bb.Cube c = new Bb.Cube("calyx_" + j, new double[] {px - 0.9, 11.6, pz - 0.6}, new double[] {px + 0.9, 13.6, pz});
			c.rot(-32, -Math.toDegrees(th), 0, new double[] {px, 11.6, pz});
			faces(c, PLUME_B, 8, 16, GOLD_SIDE, 4, 8);
			crown.add(c);
		}
		Bb.Cube collar = new Bb.Cube("crown_base", new double[] {6.6, 11.8, 6.6}, new double[] {9.4, 13.4, 9.4});
		all(collar, GOLD_BASE, 8, 8);
		crown.add(collar);
		// motif coeur / goutte à l'avant de la base
		Bb.Cube heart = new Bb.Cube("crown_heart", new double[] {6.9, 11.3, 5.9}, new double[] {9.1, 13.5, 6.5});
		heart.rot(-12, 0, 0, new double[] {8, 12, 6.2});
		heart.face(0, HEART[0], HEART[1], HEART[0] + 8, HEART[1] + 8, 0);
		heart.face(2, GOLD_BASE[0], GOLD_BASE[1], GOLD_BASE[0] + 8, GOLD_BASE[1] + 8, 0);
		for (int f : new int[] {1, 3, 4, 5}) heart.face(f, GOLD_SIDE[0], GOLD_SIDE[1], GOLD_SIDE[0] + 2, GOLD_SIDE[1] + 8, 0);
		crown.add(heart);

		// grande plume centrale : 3 segments qui se courbent vers l'arrière
		plume(crown, "plume_center", 8, 13.2, 8, new double[] {2.8, 2.5, 1.9, 1.1}, new double[] {2.8, 2.7, 2.6, 2.3}, 0.8, new double[] {-2, -10, -22, -36}, 0, 0, PLUME);
		// deux grandes plumes supérieures, écartées
		for (int s = -1; s <= 1; s += 2) {
			plume(crown, s < 0 ? "plume_upper_r" : "plume_upper_l", 8 + s * 0.8, 12.9, 8.2, new double[] {2.4, 2.1, 1.5, 0.9}, new double[] {2.6, 2.5, 2.3, 2.0}, 0.75,
					new double[] {-6, -14, -24, -36}, s * 30, 0, PLUME);
			// pointes latérales fines
			plume(crown, s < 0 ? "spike_side_r" : "spike_side_l", 8 + s * 1.1, 12.6, 8, new double[] {1.2, 0.8, 0.5}, new double[] {2.6, 2.3, 2.0}, 0.6,
					new double[] {-4, -8, -14}, s * 56, 0, PLUME_B);
			// branches courbes symétriques (partent presque à l'horizontale puis remontent)
			branch(crown, s < 0 ? "branch_r" : "branch_l", s);
		}
		// petite plume arrière
		plume(crown, "plume_back", 8, 12.8, 9.0, new double[] {1.8, 1.3, 0.8}, new double[] {2.4, 2.2, 2.0}, 0.6, new double[] {30, 44, 58}, 0, 0, PLUME_B);
		return m;
	}

	/**
	 * Plume en segments articulés : chaque segment est une boîte plate (texture de plume dorée), tournée à partir du
	 * haut du segment précédent (la courbure s'accumule). zRot : écartement latéral (degrés), yRot : orientation.
	 */
	static void plume(Bb.Group parent, String name, double x, double y, double z, double[] widths, double[] lens, double thick,
			double[] tilts, double zRot, double yRot, int[] tex) {
		Bb.Group g = parent.group(name, x, y, z).rot(0, yRot, zRot);
		Bb.Group cur = g;
		double base = y;
		for (int i = 0; i < widths.length; i++) {
			Bb.Group seg = cur.group(name + "_" + i, x, base, z).rot(i == 0 ? tilts[0] : tilts[i] - tilts[i - 1], 0, 0);
			double w = widths[i], l = lens[i];
			Bb.Cube c = new Bb.Cube(name + "_c" + i, new double[] {x - w / 2, base, z - thick / 2}, new double[] {x + w / 2, base + l + 0.25, z + thick / 2});
			int nseg = widths.length;
			int v0 = (int) Math.round(16.0 * (1.0 - (i + 1.0) / nseg));
			int vh = (int) Math.round(16.0 * (1.0 - i / (double) nseg)) - v0;
			c.face(0, tex[0], tex[1] + v0 + vh, tex[0] + 8, tex[1] + v0, 0);   // pointe de la texture vers le haut
			c.face(2, tex[0] + 8, tex[1] + v0 + vh, tex[0], tex[1] + v0, 0);
			c.face(1, GOLD_SIDE[0], GOLD_SIDE[1], GOLD_SIDE[0] + 2, GOLD_SIDE[1] + 8, 0);
			c.face(3, GOLD_SIDE[0] + 2, GOLD_SIDE[1], GOLD_SIDE[0] + 4, GOLD_SIDE[1] + 8, 0);
			c.face(4, tex[0] + 2, tex[1], tex[0] + 6, tex[1] + 1, 0);
			c.face(5, GOLD_SIDE[0], GOLD_SIDE[1], GOLD_SIDE[0] + 4, GOLD_SIDE[1] + 1, 0);
			seg.add(c);
			cur = seg;
			base += l;
		}
	}

	/** Branche courbe : deux segments, le premier presque horizontal vers l'extérieur, le second qui remonte. */
	static void branch(Bb.Group crown, String name, int s) {
		plume(crown, name + "_low", 8 + s * 1.0, 12.4, 7.6, new double[] {1.5, 1.2, 0.9, 0.6}, new double[] {2.0, 1.9, 1.8, 1.6}, 0.65,
				new double[] {-6, -6, -8, -10}, s * 84, 0, PLUME_B);
		Bb.Group g = find(crown, name + "_low");
		// courbure : les segments suivants remontent (rotation z opposée accumulée)
		Bb.Group s1 = find(g, name + "_low_1"), s2 = find(g, name + "_low_2");
		s1.rot[2] = -s * 26;
		s2.rot[2] = -s * 28;
		find(g, name + "_low_3").rot[2] = -s * 30;
	}

	static Bb.Group find(Bb.Group g, String n) {
		if (g.name.equals(n)) return g;
		for (Object o : g.children) if (o instanceof Bb.Group c) { Bb.Group r = find(c, n); if (r != null) return r; }
		return null;
	}
}
