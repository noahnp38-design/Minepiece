/**
 * Motifs « anime » du phénix de Marco, peints avec Cel (formes nettes, 3 à 4 tons, trait fin) :
 *  - flammes bleues du phénix complet (cyan vif, cœur blanc bleuté, trait bleu) et taches de flamme jaune-orangé ;
 *  - plumes cyan pâle de la forme hybride (comme à Wano : plumes cernées d'un trait cyan, écailles de couvertures) ;
 *  - serres cyan à griffes blanches.
 * Toutes les coordonnées sont en unités UV de la région (origine en haut à gauche de la région).
 */
public final class Toon {
	private Toon() {}

	// flammes du phénix complet
	public static final int F_DEEP = 0x1466BE, F_SHADE = 0x2595DA, F_MID = 0x45CDF0, F_LIGHT = 0x8BEDF9, F_PALE = 0xCDFCFF, F_WHITE = 0xF4FFFF;
	// or / orangé (taches de flamme, huppe, chaînes)
	public static final int G_OUT = 0xC8500E, G_MID = 0xFFA21E, G_LIGHT = 0xFFD54A, G_PALE = 0xFFF4BC;
	// plumes de la forme hybride
	public static final int H_LINE = 0x249FCC, H_SHADE = 0x58D2EE, H_BASE = 0x8EEEF8, H_LIGHT = 0xC4FBFF, H_WHITE = 0xEEFFFF;
	// serres
	public static final int T_LINE = 0x1C7FAE, T_SHADE = 0x45BADA, T_BASE = 0x7DE2F2, T_LIGHT = 0xBAF7FF;
	public static final int CLAW_W = 0xF7F5EC, CLAW_S = 0xCFC9B8, CLAW_D = 0x8F897A;

	static final int[] FLAME = {F_DEEP, F_SHADE, F_MID, F_LIGHT, F_PALE, F_WHITE};
	static final int[] GOLD = {G_OUT, G_MID, G_LIGHT, G_PALE, 0xFFFFF0};

	// ------------------------------------------------------------------ flammes

	/**
	 * Langue de flamme en couches (corps cerné, reflet décalé vers l'enroulement, cœur pâle) : racine (bu, bv), axe
	 * (du, dv), longueur len, demi-largeur hw, enroulement curl. gold : flamme jaune-orangé.
	 */
	public static void flame(Cel c, int[] r, double w, double h, double bu, double bv, double du, double dv, double len, double hw,
			double curl, int seed, boolean gold) {
		double n = Math.hypot(du, dv), ax = du / n, ay = dv / n, nx = -ay, ny = ax;
		int line = gold ? G_OUT : F_SHADE, body = gold ? G_MID : F_MID, light = gold ? G_LIGHT : F_LIGHT, core = gold ? G_PALE : F_PALE;
		Cel.Field outer = Cel.tongue(bu, bv, ax, ay, len, hw, curl, 0.5, seed);
		c.fill(r, w, h, outer, body, 0.55, line, false);
		double side = curl >= 0 ? 1 : -1;
		Cel.Field hi = Cel.inter(Cel.shrink(outer, 0.75),
				Cel.tongue(bu + nx * hw * 0.22 * side + ax * len * 0.04, bv + ny * hw * 0.22 * side + ay * len * 0.04, ax, ay, len * 0.84, hw * 0.56,
						curl * 1.1, 0.5, seed + 1));
		c.fill(r, w, h, hi, light);
		Cel.Field cr = Cel.inter(Cel.shrink(outer, 1.0),
				Cel.tongue(bu + nx * hw * 0.3 * side + ax * len * 0.1, bv + ny * hw * 0.3 * side + ay * len * 0.1, ax, ay, len * 0.56, hw * 0.24,
						curl * 1.2, 0.4, seed + 2));
		c.fill(r, w, h, cr, core);
	}

	/** Langue verticale, pointe vers le bas de la région. */
	public static void flameDown(Cel c, int[] r, double w, double h, double bu, double bv, double len, double hw, double curl, int seed, boolean gold) {
		flame(c, r, w, h, bu, bv, 0, 1, len, hw, curl, seed, gold);
	}

	/**
	 * Tache de flamme jaune-orangé (comme sur les ailes de Marco) posée SUR une forme existante : petite flamme pointue
	 * cernée d'orange, cœur jaune pâle. (u, v) : racine ; (du, dv) : direction de la pointe.
	 */
	public static void goldPatch(Cel c, int[] r, double w, double h, double u, double v, double du, double dv, double len, double hw, int seed) {
		double n = Math.hypot(du, dv), ax = du / n, ay = dv / n, nx = -ay, ny = ax;
		double curl = Cel.hash(seed, 3, 7) > 0.5 ? 1 : -1;
		// flamme classique : un corps arrondi à la racine, une grande pointe qui ondule et une seconde pointe plus courte
		// qui s'en écarte (deux langues), le tout tourné vers (du, dv)
		Cel.Field outer = Cel.tongue(u - ax * len * 0.05, v - ay * len * 0.05, ax, ay, len, hw, curl * 0.7, 0.8, seed);
		Cel.Field bulb = Cel.ellipse(u + ax * len * 0.18, v + ay * len * 0.18, hw * 0.95, len * 0.2);
		double sb = len * 0.16;
		Cel.Field side = Cel.tongue(u + ax * sb - nx * hw * 0.45 * curl, v + ay * sb - ny * hw * 0.45 * curl,
				ax - nx * 0.32 * curl, ay - ny * 0.32 * curl, len * 0.62, hw * 0.55, -curl, 0.5, seed + 5);
		Cel.Field shape = Cel.union(outer, bulb, side);
		c.fill(r, w, h, shape, G_MID, 0.5, G_OUT, true);
		c.fill(r, w, h, Cel.inter(Cel.shrink(shape, 0.7), Cel.tongue(u, v, ax, ay, len * 0.8, hw * 0.5, curl, 0.6, seed + 1)), G_LIGHT, 0, 0, true);
		c.fill(r, w, h, Cel.inter(Cel.shrink(shape, 1.0), Cel.tongue(u, v, ax, ay, len * 0.45, hw * 0.22, curl, 0.4, seed + 2)), G_PALE, 0, 0, true);
	}

	/**
	 * Surface de feu (corps, cou, tête) : fond cyan, rangées de langues imbriquées qui coulent dans la direction (du, dv)
	 * (ombres puis reflets), quelques filaments pâles. Région entièrement opaque.
	 */
	public static void flameSurface(Cel c, int[] r, double w, double h, int seed, double du, double dv, double size) {
		c.flat(r, w, h, F_MID);
		double n = Math.hypot(du, dv), ax = du / n, ay = dv / n;
		size *= 1.45;
		double step = size * 1.25;
		int cols = (int) Math.ceil(w / step) + 2, rows = (int) Math.ceil(h / step) + 2;
		for (int pass = 0; pass < 2; pass++)
			for (int j = -1; j < rows; j++)
				for (int i = -1; i < cols; i++) {
					double hh = Cel.hash(i, j, seed + pass * 31);
					if (pass == 0 && hh > 0.55) continue;      // ombres éparses : de grands aplats restent calmes
					double u = (i + (j % 2 == 0 ? 0 : 0.5)) * step + (hh - 0.5) * step * 0.4 + (pass == 0 ? step * 0.35 : 0);
					double v = j * step + (Cel.hash(i, j, seed + 5) - 0.5) * step * 0.3;
					double len = size * (1.7 + 0.6 * hh), hw = size * (pass == 0 ? 0.26 : 0.36 + 0.1 * Cel.hash(i, j, seed + 9));
					double curl = Cel.hash(i, j, seed + 13) > 0.5 ? 0.8 : -0.8;
					// recule la racine à contre-courant (la langue part de « derrière » le point)
					double bu = u - ax * len * 0.5, bv = v - ay * len * 0.5;
					Cel.Field t = Cel.tongue(bu, bv, ax, ay, len, hw, curl, 0.4, seed + i * 7 + j * 13);
					if (pass == 0) {
						c.fill(r, w, h, t, F_SHADE);
					} else {
						c.fill(r, w, h, t, F_LIGHT);
						c.fill(r, w, h, Cel.inter(Cel.shrink(t, size * 0.12),
								Cel.tongue(bu + ax * len * 0.15, bv + ay * len * 0.15, ax, ay, len * 0.62, hw * 0.4, curl, 0.3, seed + 3)), F_PALE);
					}
				}
	}

	/**
	 * Plume de flamme (aile du phénix complet, traînée de queue) : grande langue sur toute la largeur, pointe enroulée ;
	 * split : la pointe se divise en langues secondaires ; gold : taches jaune-orangé.
	 */
	public static void flameFeather(Cel c, int[] r, double w, double h, int seed, double curl, int split, int gold) {
		c.clear(r, w, h);
		// langues secondaires : la flamme se divise, elles s'en échappent sur les côtés et s'enroulent vers l'extérieur
		for (int k = 0; k < split; k++) {
			double side = (k % 2 == 0 ? 1 : -1) * (curl >= 0 ? 1 : -1);
			double bv = h * (0.28 + 0.14 * k);
			flame(c, r, w, h, w / 2 + side * w * 0.06, bv, side * 0.3, 1, h * (0.62 - 0.1 * k), w * (0.23 - 0.02 * k), side, seed + 40 + k, false);
		}
		flame(c, r, w, h, w / 2, -w * 0.2, 0, 1, h + w * 0.2 - 0.6, w * (split > 0 ? 0.36 : 0.48), curl * 0.7, seed, false);
		for (int g = 0; g < gold; g++) {
			double v = h * (0.16 + 0.22 * g + 0.06 * Cel.hash(g, 1, seed));
			double u = w * (0.36 + 0.28 * Cel.hash(g, 2, seed));
			goldPatch(c, r, w, h, u, v, (Cel.hash(g, 4, seed) - 0.5) * 0.5, 1, h * 0.13 + 2, w * 0.15 + 0.6, seed + 70 + g);
		}
	}

	/**
	 * Masse de feu dense (base d'une aile du phénix complet) : bord d'attaque plein en haut, puis rangées de langues
	 * imbriquées qui coulent vers le bas, la dernière rangée libre (bord de fuite découpé), taches d'or.
	 */
	public static void flameMass(Cel c, int[] r, double w, double h, int seed, int gold) {
		c.clear(r, w, h);
		int rows = 4;
		double rowH = h / (rows + 0.6);
		for (int row = rows - 1; row >= 0; row--) {
			int n = 5 - (row == rows - 1 ? 0 : 1);
			double cw = w / n;
			for (int k = -1; k <= n; k++) {
				double hh = Cel.hash(k, row, seed);
				double u = (k + 0.5 + (row % 2) * 0.5) * cw + (hh - 0.5) * cw * 0.3;
				double len = rowH * (row == rows - 1 ? 2.1 : 1.9) * (0.85 + 0.3 * Cel.hash(k, row + 9, seed));
				flame(c, r, w, h, u, row * rowH, (hh - 0.5) * 0.3, 1, len, cw * 0.56, hh > 0.5 ? 1 : -1, seed + k * 11 + row * 37, false);
			}
		}
		c.fill(r, w, h, Cel.rect(0, 0, w, rowH * 0.45), F_LIGHT, 0, 0, false);
		for (int g = 0; g < gold; g++) {
			double u = w * (0.14 + 0.72 * Cel.hash(g, 5, seed)), v = h * (0.12 + 0.5 * Cel.hash(g, 6, seed));
			goldPatch(c, r, w, h, u, v, (Cel.hash(g, 7, seed) - 0.5) * 0.6, 1, h * 0.16 + 2, w * 0.05 + 1.2, seed + 90 + g);
		}
	}

	// ------------------------------------------------------------------ plumes (forme hybride)

	/** Champ d'une plume : racine pleine largeur en haut, flancs presque droits, bout arrondi terminé par une petite pointe. */
	static Cel.Field featherShape(double w, double h, double skew) {
		double hw = w * 0.47, cu = w / 2;
		return (u, v) -> {
			double s = v / h;
			if (s < 0 || s > 1) return -1;
			double prof = s < 0.72 ? 1.0 - 0.12 * s : Math.sqrt(Math.max(0, 1 - Math.pow((s - 0.72) / 0.3, 2))) * 0.91;
			double cx = cu + skew * hw * Math.pow(s, 2);
			double d = hw * prof - Math.abs(u - cx);
			// petite pointe de flamme au bout
			double tip = Cel.tongue(cx + skew * 0.5, h * 0.86, skew * 0.4, 1, h * 0.14, hw * 0.32, skew, 0, 1).at(u, v);
			return Math.max(Math.min(d, h - v), tip);
		};
	}

	/**
	 * Plume cyan pâle de la forme hybride (pointe vers le bas) : trait cyan, vexille externe plus sombre, rachis, barbes
	 * obliques, reflet ; gold : tache de flamme jaune-orangé.
	 */
	public static void feather(Cel c, int[] r, double w, double h, int seed, double skew, int gold) {
		c.clear(r, w, h);
		Cel.Field f = featherShape(w, h, skew);
		c.fill(r, w, h, f, H_BASE, 0.5, H_LINE, false);
		double cu = w / 2;
		// vexille externe (gauche) plus sombre
		c.fill(r, w, h, Cel.inter(Cel.shrink(f, 0.5), (u, v) -> cu + skew * w * 0.47 * Math.pow(v / h, 2) - 0.35 - u), H_SHADE);
		// reflet allongé sur la vexille interne (style anime : un aplat clair, pas de barbes dessinées)
		c.fill(r, w, h, Cel.inter(Cel.shrink(f, 0.9), Cel.ellipse(cu + w * 0.2, h * 0.36, w * 0.14, h * 0.3)), H_LIGHT);
		// une encoche de barbe sur chaque vexille, aux deux tiers (casse la plume comme dans l'anime)
		for (int sd = -1; sd <= 1; sd += 2) {
			final int side = sd;
			final double v0 = h * (sd < 0 ? 0.62 : 0.7);
			c.fill(r, w, h, Cel.inter(Cel.shrink(f, 0.1), (u, v) -> {
				double x = (u - cu) * side;
				if (x < w * 0.22) return -1;
				return 0.26 - Math.abs(v - (v0 + (x - w * 0.22) * 1.1));
			}), H_LINE, 0, 0, true);
		}
		// rachis
		c.fill(r, w, h, Cel.inter(Cel.shrink(f, 0.6), (u, v) -> {
			double cx = cu + skew * w * 0.47 * Math.pow(v / h, 2);
			return Math.min(0.3 - Math.abs(u - cx), h * 0.8 - v);
		}), H_LINE);
		for (int g = 0; g < gold; g++) {
			double v = h * (0.18 + 0.3 * g + 0.08 * Cel.hash(g, 1, seed)), u = w * (0.34 + 0.32 * Cel.hash(g, 2, seed));
			goldPatch(c, r, w, h, u, v + Math.min(h * 0.22, 9) + 1, (Cel.hash(g, 3, seed) - 0.5) * 0.4, -1, Math.min(h * 0.22, 9) + 1, w * 0.17 + 0.4, seed + 50 + g);
		}
	}

	/**
	 * Couvertures en écailles (membrane de l'aile hybride) : rangées décalées de petites plumes arrondies cernées, plus
	 * claires en haut ; la dernière rangée découpe le bas en festons ; taches de flamme dorées.
	 */
	public static void scales(Cel c, int[] r, double w, double h, int seed, double cw, double ch, int gold) {
		c.clear(r, w, h);
		double dy = ch * 0.45;
		int rows = (int) Math.floor((h - ch) / dy);
		// de bas en haut : chaque rangée recouvre la racine de la suivante (le feston de chaque écaille reste visible)
		for (int row = rows; row >= 0; row--) {
			double top = row * dy;
			int n = (int) Math.ceil(w / cw) + 1;
			for (int k = -1; k <= n; k++) {
				double u = (k + (row % 2) * 0.5) * cw;
				final double cu = u, ct = top;
				Cel.Field e = Cel.ellipse(cu, ct, cw * 0.64, ch);
				Cel.Field s = (uu, vv) -> vv < ct - 0.01 ? -1 : e.at(uu, vv) + (vv < ct + 0.5 ? 1.0 : 0.0);
				double t = (double) row / Math.max(1, rows);
				int base = Paint.lerp(H_LIGHT, H_BASE, Math.min(1, t * 1.3));
				c.fill(r, w, h, s, base, 0.45, H_LINE, false);
				c.fill(r, w, h, Cel.inter(Cel.shrink(s, 0.6), Cel.ellipse(cu - cw * 0.12, top + ch * 0.38, cw * 0.18, ch * 0.24)), H_WHITE);
			}
		}
		for (int g = 0; g < gold; g++) {
			double u = w * (0.12 + 0.76 * Cel.hash(g, 1, seed)), v = h * (0.1 + 0.45 * Cel.hash(g, 2, seed));
			goldPatch(c, r, w, h, u, v + h * 0.22 + 2, (Cel.hash(g, 3, seed) - 0.5) * 0.8, -1, h * 0.22 + 2, w * 0.05 + 1.0, seed + 30 + g);
		}
	}

	// ------------------------------------------------------------------ serres

	/** Écailles du tarse : rangées de demi-anneaux cyan cernés. */
	public static void talonScale(Cel c, int[] r, double w, double h) {
		c.flat(r, w, h, T_BASE);
		for (int row = 0; row < (int) (h / 3) + 1; row++) {
			double top = row * 3;
			for (int k = -1; k < (int) (w / 4) + 2; k++) {
				double cu = (k + (row % 2) * 0.5) * 4;
				Cel.Field s = Cel.inter(Cel.ellipse(cu, top + 1.2, 2.2, 1.8), Cel.rect(cu - 3, top - 1, cu + 3, top + 3.2));
				c.fill(r, w, h, s, T_BASE, 0.45, T_LINE, false);
				c.fill(r, w, h, Cel.inter(Cel.shrink(s, 0.5), Cel.ellipse(cu - 0.4, top + 0.6, 1.0, 0.6)), T_LIGHT);
			}
		}
	}

	public static void talonSmooth(Cel c, int[] r, double w, double h) {
		c.gradient(r, w, h, Cel.all(), new int[] {T_LIGHT, T_BASE, T_SHADE}, 0, 1, 0, 0);
		for (int k = 1; k < (int) (h / 4); k++) c.fill(r, w, h, Cel.rect(0, k * 4, w, k * 4 + 0.4), T_LINE);
	}

	/** Doigt : phalanges cyan séparées par des anneaux plus sombres. */
	public static void toe(Cel c, int[] r, double w, double h) {
		c.gradient(r, w, h, Cel.all(), new int[] {T_LIGHT, T_BASE, T_SHADE}, 0, 1, 0, 0);
		for (int k = 1; k < (int) (w / 3) + 1; k++) c.fill(r, w, h, Cel.rect(k * 3 - 0.3, 0, k * 3 + 0.3, h), T_LINE);
	}

	public static void claw(Cel c, int[] r, double w, double h) {
		c.gradient(r, w, h, Cel.all(), new int[] {0xFFFFFF, CLAW_W, CLAW_S, CLAW_D}, 0, 1, 0, 0);
	}

	/** Manchette de petites plumes pâles au-dessus du tarse (festons en bas). */
	public static void cuff(Cel c, int[] r, double w, double h) {
		c.clear(r, w, h);
		for (int row = 0; row < 2; row++)
			for (int k = -1; k < (int) (w / 3) + 2; k++) {
				double cu = (k + row * 0.5) * 3, top = row * 2.6;
				Cel.Field s = (u, v) -> {
					double x = (u - cu) / 1.7;
					if (v < top) return -1;
					return Math.min(1.7 - Math.abs(u - cu), top + 4.2 * Math.sqrt(Math.max(0, 1 - x * x)) - v);
				};
				c.fill(r, w, h, s, row == 0 ? H_LIGHT : H_BASE, 0.4, H_LINE, false);
			}
	}
}
