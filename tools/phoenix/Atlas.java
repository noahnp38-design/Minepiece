import java.awt.image.BufferedImage;
import java.nio.file.Path;

/**
 * Atlas 256 x 256 commun aux modèles du phénix (hybride, complet, Blue Bird, plumes de la Tempête) :
 * textures/entity/phoenix/phoenix_atlas.png. Les plumes sont peintes à 2 texels par pixel de modèle, le plumage et les
 * serres à 1 texel par pixel (style Minecraft). Les régions sont des constantes réutilisées par les modèles.
 */
public final class Atlas implements Pal {
	public static final int W = 256, H = 256;

	// ---- plumes (pointe vers le bas de la région)
	public static final int[][] PRIMARY = {{0, 0}, {8, 0}, {16, 0}, {24, 0}};          // 8 x 48
	public static final int[][] SECONDARY = {{32, 0}, {40, 0}, {48, 0}, {56, 0}};      // 8 x 32
	public static final int[][] COVERT = {{64, 0}, {70, 0}, {76, 0}, {82, 0}, {88, 0}, {94, 0}};   // 6 x 16
	public static final int[][] TAIL = {{100, 0}, {110, 0}, {120, 0}};                  // 10 x 64
	public static final int[] STREAMER = {130, 0};                                       // 8 x 64
	public static final int[][] CREST = {{138, 0}, {144, 0}, {150, 0}};                  // 6 x 24 (or)
	public static final int[][] GOLD_FEATHER = {{156, 0}, {164, 0}};                     // 8 x 32 (or)
	public static final int[] BIRD_WING = {172, 0};                                      // 8 x 24 (Blue Bird)
	public static final int[][] SMALL = {{180, 0}, {186, 0}, {192, 0}};                  // 6 x 12 (plumes d'épaule / de dos)
	public static final int[][] STORM = {{198, 0}, {206, 0}, {214, 0}};                  // 8 x 32 (plumes de la Tempête)

	// ---- surfaces (1 texel / pixel)
	public static final int[] PLUMAGE = {0, 64};      // 32 x 32
	public static final int[] BELLY = {32, 64};       // 32 x 32
	public static final int[] BACK = {64, 64};        // 32 x 32
	public static final int[] NECK = {96, 64};        // 16 x 32
	public static final int[] HEAD_SIDE = {112, 64};  // 16 x 16 (oeil)
	public static final int[] HEAD_TOP = {128, 64};   // 16 x 16
	public static final int[] HEAD_FRONT = {144, 64}; // 16 x 16
	public static final int[] BEAK = {160, 64};       // 16 x 16
	public static final int[] TALON_SCALE = {176, 64};// 16 x 16
	public static final int[] TALON_SMOOTH = {192, 64};// 16 x 16
	public static final int[] CLAW = {208, 64};       // 8 x 8
	public static final int[] TOE = {216, 64};        // 16 x 8
	public static final int[] EYE = {232, 64};        // 8 x 8 (oeil émissif)
	public static final int[] WING_EDGE = {0, 96};    // 32 x 16 (bord d'attaque de l'aile)
	public static final int[] SHOULDER = {32, 96};    // 32 x 16
	public static final int[] CUFF = {64, 96};        // 32 x 8 (manchette de plumes des chevilles)
	public static final int[] BIRD_BODY = {96, 96};   // 16 x 16 (Blue Bird)
	public static final int[] BIRD_HEAD = {112, 96};  // 16 x 16
	public static final int[] GOLD_PLATE = {128, 96}; // 16 x 16
	/** Masses de flammes des ailes hybrides (48 x 64) : plumage de feu en haut, langues de flamme qui se recourbent en bas. */
	public static final int[][] WING_FLAME = {{0, 112}, {48, 112}, {96, 112}};
	/** Huppe de flammes (16 x 32, bleu et or). */
	public static final int[] CREST_FLAME = {144, 112};
	/** Crête de flammes du bord d attaque des ailes (32 x 16 : base en haut, langues vers le bas ; posée à l envers, elle flambe vers le haut). */
	public static final int[][] EDGE_FLAME = {{160, 112}, {192, 112}};

	// ---- forme hybride : ailes de FEU (comme Marco), régions propres à l hybride (le phénix complet garde ses plumes)
	/** Primaires de feu (8 x 48) : langue de flamme effilée qui s enroule à la pointe. */
	public static final int[][] H_PRIMARY = {{0, 176}, {8, 176}, {16, 176}, {24, 176}};
	/** Secondaires de feu (8 x 32). */
	public static final int[][] H_SECONDARY = {{32, 176}, {40, 176}, {48, 176}, {56, 176}};
	/** Couvertures de feu (6 x 16). */
	public static final int[][] H_COVERT = {{64, 176}, {70, 176}, {76, 176}, {82, 176}, {88, 176}, {94, 176}};
	/** Petites flammes d épaule, de dos et de chevilles (6 x 12). */
	public static final int[][] H_SMALL = {{100, 176}, {106, 176}, {112, 176}};
	/** Bord d attaque de l aile (os) : feu qui coule le long du bras (32 x 16). */
	public static final int[] H_EDGE = {118, 176};
	/**
	 * Zones de l atlas couvertes par la surcouche de feu animée (phoenix_fire_0..7.png) : {x, y, w, h}. Ce sont toutes les
	 * surfaces de feu de la forme hybride ; le reste des images est transparent.
	 */
	public static final int[][] FIRE_REGIONS = {
			{0, 176, 32, 48}, {32, 176, 32, 32}, {64, 176, 36, 16}, {100, 176, 18, 12}, {118, 176, 32, 16},
			{0, 112, 144, 64}, {160, 112, 64, 16}, {32, 96, 32, 16}};
	/** Nombre d images de la surcouche de feu (boucle parfaite : le motif défile d une période entière). */
	public static final int FIRE_FRAMES = 8;

	private static BufferedImage cache;

	private Atlas() {}

	public static BufferedImage get() {
		if (cache == null) cache = paint();
		return cache;
	}

	public static void write(Path assets) throws Exception {
		MakePhoenix.png(get(), assets.resolve("textures/entity/phoenix/phoenix_atlas.png"));
		MakePhoenix.png(MakePhoenix.up(get(), 3, 0xFF20242C), MakePhoenix.TOOLS.resolve("previews/atlas_x3.png"));
		for (int k = 0; k < FIRE_FRAMES; k++) {
			MakePhoenix.png(fire(k), assets.resolve("textures/entity/phoenix/phoenix_fire_" + k + ".png"));
		}
	}

	/**
	 * Image k de la surcouche de feu animée : sur chaque pixel de feu de l atlas (mêmes UV que le modèle, donc exactement
	 * la même silhouette), des filaments de flamme blanc bleuté qui coulent de la racine vers la pointe des flammes, plus
	 * une lueur de fond. Le motif est périodique (32 texels) et avance de 32 / FIRE_FRAMES texels par image : la boucle
	 * est parfaite. Les éclats dorés ne sont pas recouverts.
	 */
	static BufferedImage fire(int k) {
		BufferedImage base = get();
		BufferedImage im = Paint.img(W, H);
		double shift = 32.0 / FIRE_FRAMES * k;
		for (int[] r : FIRE_REGIONS) {
			for (int y = r[1]; y < r[1] + r[3]; y++)
				for (int x = r[0]; x < r[0] + r[2]; x++) {
					int c0 = base.getRGB(x, y);
					if ((c0 >>> 24) == 0) continue;
					int cr = (c0 >> 16) & 255, cb = c0 & 255;
					if (cr > cb + 40) continue;                       // éclat doré : laissé tel quel
					int lx = x - r[0], ly = y - r[1];
					double ph = (ly - shift) / 32.0 * 2.0 * Math.PI;
					double xo = 0.9 * Math.sin(lx * 0.37 + r[0] * 0.1) + 0.6 * Math.sin(lx * 1.13 + r[1]);
					double f = 0.5 + 0.5 * Math.sin(ph + 2.2 * xo);
					double g = 0.5 + 0.5 * Math.sin(2.0 * ph + lx * 0.8 + 1.4 * Math.sin(lx * 0.29));
					double h = 0.62 * f + 0.38 * g;
					int a, c;
					if (h > 0.64) {
						double e = (h - 0.64) / 0.36;
						a = (int) (70 + 160 * e);
						c = Paint.lerp(PALE, WHITE_BLUE, e);
					} else {
						a = (int) (34 * h);
						c = CYAN;
					}
					Paint.pxa(im, x, y, Math.min(255, a) << 24 | c);
				}
		}
		return im;
	}

	static void px(BufferedImage im, int x, int y, int c) { Paint.px(im, x, y, c); }

	private static BufferedImage paint() {
		BufferedImage im = Paint.img(W, H);
		for (int i = 0; i < 4; i++) Paint.feather(im, PRIMARY[i][0], 0, 8, 48, BLUE_RAMP, 0.42, 2 + i % 2, 11 + i, GOLD_RAMP);
		for (int i = 0; i < 4; i++) Paint.feather(im, SECONDARY[i][0], 0, 8, 32, BLUE_RAMP, 0.38, 1 + i % 2, 31 + i, GOLD_RAMP);
		for (int i = 0; i < 6; i++) Paint.feather(im, COVERT[i][0], 0, 6, 16, BLUE_RAMP, 0.18, i % 3 == 0 ? 1 : 0, 51 + i, GOLD_RAMP);
		for (int i = 0; i < 3; i++) Paint.feather(im, TAIL[i][0], 0, 10, 64, BLUE_RAMP, 0.32, 3, 71 + i, GOLD_RAMP);
		streamer(im);
		for (int i = 0; i < 3; i++) Paint.feather(im, CREST[i][0], 0, 6, 24, GOLD_RAMP, 0.45, 0, 91 + i, GOLD_RAMP);
		for (int i = 0; i < 2; i++) Paint.feather(im, GOLD_FEATHER[i][0], 0, 8, 32, GOLD_RAMP, 0.4, 0, 97 + i, GOLD_RAMP);
		Paint.feather(im, BIRD_WING[0], 0, 8, 24, BLUE_RAMP, 0.3, 1, 101, GOLD_RAMP);
		for (int i = 0; i < 3; i++) Paint.feather(im, SMALL[i][0], 0, 6, 12, BLUE_RAMP, 0.4, i == 1 ? 1 : 0, 111 + i, GOLD_RAMP);
		for (int i = 0; i < 3; i++) Paint.feather(im, STORM[i][0], 0, 8, 32, i == 2 ? GOLD_RAMP : BLUE_RAMP, 0.38, i == 1 ? 2 : 0, 121 + i, GOLD_RAMP);

		plumage(im, PLUMAGE, 32, 32, 0.0, 1);
		plumage(im, BELLY, 32, 32, 0.22, 2);
		plumage(im, BACK, 32, 32, -0.12, 3);
		plumage(im, NECK, 16, 32, 0.1, 4);
		plumage(im, HEAD_TOP, 16, 16, 0.12, 5);
		plumage(im, HEAD_FRONT, 16, 16, 0.18, 6);
		headSide(im);
		beak(im);
		talonScale(im);
		talonSmooth(im);
		claw(im);
		toe(im);
		eye(im);
		wingEdge(im);
		fireSurface(im, SHOULDER, 32, 16, 7);
		cuff(im);
		plumage(im, BIRD_BODY, 16, 16, 0.25, 8);
		birdHead(im);
		goldPlate(im);
		for (int i = 0; i < 3; i++) fireMass(im, WING_FLAME[i][0], WING_FLAME[i][1], 48, 64, 300 + i * 17, i == 2 ? 5 : 4, i == 2 ? 0.42 : 0.48);
		flameMass(im, CREST_FLAME[0], CREST_FLAME[1], 16, 32, 777, 2, 0.35);
		for (int i = 0; i < 2; i++) fireCrest(im, EDGE_FLAME[i][0], EDGE_FLAME[i][1], 32, 16, 811 + i * 13);
		// ailes de feu de la forme hybride
		for (int i = 0; i < 4; i++) flameFeather(im, H_PRIMARY[i][0], H_PRIMARY[i][1], 8, 48, 1401 + i, i % 2 == 0 ? 1 : -1, i % 2 == 0, 0.6);
		for (int i = 0; i < 4; i++) flameFeather(im, H_SECONDARY[i][0], H_SECONDARY[i][1], 8, 32, 1431 + i, i % 2 == 0 ? -1 : 1, i == 1, 0.6);
		for (int i = 0; i < 6; i++) flameFeather(im, H_COVERT[i][0], H_COVERT[i][1], 6, 16, 1461 + i, i % 2 == 0 ? 1 : -1, false, 0.66);
		for (int i = 0; i < 3; i++) flameFeather(im, H_SMALL[i][0], H_SMALL[i][1], 6, 12, 1491 + i, i % 2 == 0 ? 1 : -1, i == 1, 0.66);
		fireSurface(im, H_EDGE, 32, 16, 1511);
		return im;
	}

	// ------------------------------------------------------------------ feu de la forme hybride

	/**
	 * Langue de flamme peinte dans la région (rx, ry, rw, rh) : racine en (bx, by) (coordonnées de la région), longueur len
	 * vers le bas, demi-largeur max hw0 ; elle ondule et s enroule vers dir à la pointe. Contour azur (lisible sans être
	 * un trait noir), corps cyan, cœur et pointe blanc bleuté, filaments clairs le long du feu.
	 */
	static void lick(BufferedImage im, int rx, int ry, int rw, int rh, double bx, double by, double len, double hw0, double dir,
			int seed, double light) {
		lick(im, rx, ry, rw, rh, bx, by, len, hw0, dir, seed, light, BLUE_RAMP);
	}

	/** Idem avec une autre rampe de couleurs (GOLD_RAMP : flamme dorée). */
	static void lick(BufferedImage im, int rx, int ry, int rw, int rh, double bx, double by, double len, double hw0, double dir,
			int seed, double light, int[] ramp) {
		int L = (int) Math.ceil(len);
		boolean[][] mask = new boolean[rw][rh];
		double[][] uu = new double[rw][rh], ss = new double[rw][rh];
		for (int j = 0; j <= L; j++) {
			int y = (int) Math.floor(by + j);
			if (y < 0 || y >= rh) continue;
			double s = Math.min(1.0, j / len);
			double cx = bx + dir * hw0 * (1.15 * Math.pow(s, 2.2)) + 0.3 * hw0 * Math.sin(s * Math.PI * 2.0 + seed);
			double hw = hw0 * (s < 0.2 ? 0.78 + 1.1 * s : 1.0) * Math.pow(Math.max(0.0, 1.0 - s), 0.72)
					+ 0.32 * Math.sin(s * 13.0 + seed * 1.7) * (1.0 - s);
			if (hw < 0.35) continue;
			for (int i = 0; i < rw; i++) {
				double d = Math.abs(i + 0.5 - cx);
				if (d <= hw) {
					mask[i][y] = true;
					uu[i][y] = 1.0 - d / Math.max(0.6, hw);
					ss[i][y] = s;
				}
			}
		}
		for (int y = 0; y < rh; y++)
			for (int i = 0; i < rw; i++) {
				if (!mask[i][y]) continue;
				boolean edge = i == 0 || i == rw - 1 || !mask[i - 1][y] || !mask[i + 1][y] || y + 1 < rh && !mask[i][y + 1];
				double s = ss[i][y], u = uu[i][y];
				double fil = Math.sin((i - bx) * 1.7 - s * 7.0 + seed);
				double t = light + 0.2 * u + 0.08 * s + (fil > 0.82 ? 0.08 : 0.0);
				int c = Paint.rampSmooth(ramp, t);
				if (u > 0.55 && s > 0.45) c = Paint.lerp(c, ramp[ramp.length - 1], (u - 0.55) * 1.6 * Math.min(1.0, (s - 0.45) * 3.0));
				if (edge) c = Paint.rampSmooth(ramp, light - 0.15 + 0.08 * s);
				px(im, rx + i, ry + y, c);
			}
	}

	/** Plume de FEU (forme hybride) : une seule grande langue de flamme effilée, racine pleine largeur, pointe enroulée. */
	static void flameFeather(BufferedImage im, int x0, int y0, int w, int h, int seed, double dir, boolean gold, double light) {
		for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) Paint.clear(im, x0 + i, y0 + j);
		for (int j = 0; j < 2; j++)
			for (int i = 0; i < w; i++) px(im, x0 + i, y0 + j, Paint.rampSmooth(BLUE_RAMP, light + 0.04 - 0.03 * j));
		lick(im, x0, y0, w, h, w / 2.0, 0.0, h - 0.5, w * 0.5, dir * 0.55, seed, light);
		if (gold) wisp(im, x0 + w / 2 - 2, y0 + (int) (h * 0.32), seed);
	}

	/** Petite flamme dorée (éclats jaune-orangé des ailes de Marco), 5 x 7. */
	static void wisp(BufferedImage im, int x, int y, int seed) {
		String[] wisp = {"..c..", ".cY..", ".YY..", "..YO.", ".YYO.", "OYYO.", ".OO.."};
		boolean flip = Paint.hash(seed, 9, 3) > 0.5;
		for (int dy = 0; dy < wisp.length; dy++)
			for (int dx = 0; dx < 5; dx++) {
				char ch = wisp[dy].charAt(flip ? 4 - dx : dx);
				if (ch == '.') continue;
				if ((im.getRGB(x + dx, y + dy) >>> 24) == 0) continue;
				px(im, x + dx, y + dy, ch == 'Y' ? YELLOW : ch == 'O' ? ORANGE : CREAM);
			}
	}

	/**
	 * Masse de feu d une aile hybride : haut en feu qui coule (dégradé, courants), recouvert de rangées de langues de flamme
	 * imbriquées (l aile est faite de flammes empilées, comme dans l anime), puis grandes langues qui s enroulent en bas,
	 * éclats dorés. Transparent ailleurs.
	 */
	static void fireMass(BufferedImage im, int x0, int y0, int w, int h, int seed, int tongues, double massEnd) {
		for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) Paint.clear(im, x0 + i, y0 + j);
		int massH = (int) Math.round(h * massEnd);
		for (int j = 0; j < massH; j++)
			for (int i = 0; i < w; i++) {
				double v = j / (double) massH;
				double t = 0.74 - 0.14 * v + 0.06 * Math.sin(i * 0.45 + j * 0.22 + 2.0 * Math.sin(j * 0.15 + seed));
				px(im, x0 + i, y0 + j, Paint.rampSmooth(BLUE_RAMP, t));
			}
		// rangées de langues imbriquées (de haut en bas : chaque rangée recouvre la précédente)
		int rows = Math.max(2, massH / 13);
		for (int r = 0; r < rows; r++) {
			double y = 1 + r * (massH - 6) / (double) rows;
			int n = Math.max(2, w / 15);
			for (int k = 0; k <= n; k++) {
				double x = (k + (r % 2) * 0.5) * w / (double) n + (Paint.hash(k, r, seed) - 0.5) * 3.0;
				double len = 15 + 7 * Paint.hash(k, r + 7, seed);
				lick(im, x0, y0, w, h, x, y, len, 6.0 + 1.5 * Paint.hash(k, r + 3, seed), Paint.hash(k, r + 5, seed) > 0.5 ? 1 : -1,
						seed + k * 7 + r * 13, 0.64 - 0.03 * r);
			}
		}
		// grandes langues du bord de fuite, qui s enroulent
		double cw = w / (double) tongues;
		for (int k = 0; k < tongues; k++) {
			double x = (k + 0.5) * cw + (Paint.hash(k, 1, seed) - 0.5) * cw * 0.3;
			double len = (h - massH) * (0.75 + 0.3 * Paint.hash(k, 3, seed)) + 8;
			lick(im, x0, y0, w, h, x, massH - 8, Math.min(len, h - massH + 7.5), cw * 0.46, k % 2 == 0 ? 1 : -1, seed + 100 + k, 0.6);
		}
		for (int k = 0; k < tongues - 1; k++) {
			double x = (k + 1) * cw;
			lick(im, x0, y0, w, h, x, massH - 6, (h - massH) * (0.35 + 0.2 * Paint.hash(k, 4, seed)) + 6, cw * 0.26,
					k % 2 == 0 ? -1 : 1, seed + 200 + k, 0.64);
		}
		int flecks = Math.max(2, w * massH / 360);
		for (int g = 0; g < flecks; g++) {
			int gx = 1 + (int) ((w - 6) * Paint.hash(g, 7, seed));
			int gy = 2 + (int) ((massH - 6) * Paint.hash(g, 8, seed));
			wisp(im, x0 + gx, y0 + gy, seed + g);
		}
	}

	/** Crête de feu du bord d attaque (posée à l envers : flambe vers le haut) : bande de base et langues qui s enroulent. */
	static void fireCrest(BufferedImage im, int x0, int y0, int w, int h, int seed) {
		for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) Paint.clear(im, x0 + i, y0 + j);
		for (int j = 0; j < 3; j++)
			for (int i = 0; i < w; i++) px(im, x0 + i, y0 + j, Paint.rampSmooth(BLUE_RAMP, 0.7 - 0.04 * j + 0.04 * Math.sin(i * 0.7 + seed)));
		int n = 6;
		for (int k = 0; k < n; k++) {
			double x = (k + 0.5) * w / (double) n + (Paint.hash(k, 2, seed) - 0.5) * 2.0;
			lick(im, x0, y0, w, h, x, 1, 10 + 5 * Paint.hash(k, 6, seed), 2.6, k % 2 == 0 ? 1 : -1, seed + k * 5, 0.62);
		}
	}

	/** Surface de feu (os de l aile, épaulière) : courants de flamme qui coulent dans la longueur, reflets, langues courtes. */
	static void fireSurface(BufferedImage im, int[] r, int w, int h, int seed) {
		for (int j = 0; j < h; j++)
			for (int i = 0; i < w; i++) {
				double flow = Math.sin(i * 0.55 + 1.6 * Math.sin(j * 0.45 + seed) + seed);
				double t = 0.7 - 0.012 * j + 0.07 * flow + (flow > 0.85 ? 0.08 : 0.0);
				px(im, r[0] + i, r[1] + j, Paint.rampSmooth(BLUE_RAMP, t));
			}
		for (int k = 0; k < w / 6; k++) {
			lick(im, r[0], r[1], w, h, 3 + k * 6 + Paint.hash(k, 1, seed) * 2, 4 + 6 * Paint.hash(k, 2, seed), 7, 2.0, k % 2 == 0 ? 1 : -1,
					seed + k, 0.64);
		}
	}

	/**
	 * Masse de flammes (aile de feu de Marco) : en haut un plumage de feu (arcs de plumes cyan, reflets), qui se libère
	 * vers le bas en `tongues` langues de flamme souples, de longueurs différentes, qui s'effilent et se recourbent ; liseré
	 * sombre pour la lisibilité, cœurs clairs, pointes blanc bleuté, taches de flamme dorées. Transparent ailleurs.
	 */
	static void flameMass(BufferedImage im, int x0, int y0, int w, int h, int seed, int tongues, double massEnd) {
		int massH = (int) Math.round(h * massEnd);
		// 1. plumage de feu (haut) : arcs de plumes en écailles, plus clair en haut, bord inférieur ondulé
		int[] bottom = new int[w];
		for (int i = 0; i < w; i++) bottom[i] = massH - 2 + (int) Math.round(3.0 * Math.sin(i * 0.45 + seed) + 1.5 * Math.sin(i * 1.1));
		for (int i = 0; i < w; i++)
			for (int j = 0; j < bottom[i]; j++) {
				double v = j / (double) massH;
				double t = 0.72 - 0.17 * v;
				int row = j / 6;
				int arc = (int) Math.round(2.5 * Math.sin((i + row * 3.0) * Math.PI / 6.0));
				if (Math.floorMod(j + arc, 6) == 0) t -= 0.13;
				if (Math.floorMod(j + arc, 6) == 1) t += 0.07;
				px(im, x0 + i, y0 + j, Paint.rampSmooth(BLUE_RAMP, t));
			}
		// 2. langues de flamme dessinées une par une (contour sombre : chaque langue se détache), les grandes d'abord
		double cw = w / (double) tongues;
		java.util.List<double[]> list = new java.util.ArrayList<>();
		for (int k = 0; k < tongues; k++)
			list.add(new double[] {(k + 0.5) * cw + (Paint.hash(k, 1, seed) - 0.5) * cw * 0.25, (h - massH) * (0.62 + 0.38 * Paint.hash(k, 3, seed)), cw * 0.42, k});
		for (int k = 0; k < tongues - 1; k++)
			list.add(new double[] {(k + 1) * cw, (h - massH) * (0.3 + 0.2 * Paint.hash(k, 4, seed)), cw * 0.24, 100 + k});
		for (double[] t : list) {
			double cx0 = t[0], len = t[1], W = t[2];
			int id = (int) t[3];
			double dir = Paint.hash(id, 5, seed) > 0.5 ? 1 : -1;
			int top = Math.max(0, massH - 6);
			int L = (int) Math.ceil(len) + 3;
			boolean[][] mine = new boolean[w][L + 2];
			double[][] cc = new double[w][L + 2];
			for (int j = 0; j < L; j++) {
				double s = j / (double) L;
				// axe : léger contre-balancement puis crochet vers le côté (la pointe s'enroule)
				double cx = cx0 + dir * (-0.35 * W * Math.sin(Math.PI * s) + 1.9 * W * Math.pow(s, 2.0));
				double hw = W * Math.pow(1.0 - s, 0.55) * (1.0 + 0.25 * Math.sin(Math.PI * s)) * (s > 0.85 ? (1.0 - s) / 0.15 * 0.9 + 0.1 : 1.0);
				for (int i = 0; i < w; i++) {
					double d = Math.abs(i + 0.5 - cx);
					if (d <= hw) {
						mine[i][j] = true;
						cc[i][j] = 1.0 - d / Math.max(0.6, hw);
					}
				}
			}
			for (int j = 0; j < L; j++)
				for (int i = 0; i < w; i++) {
					if (!mine[i][j] || top + j >= h) continue;
					boolean edge = i == 0 || i == w - 1 || !mine[i - 1][j] || !mine[i + 1][j] || !mine[i][j + 1];
					if (j < 3 && !edge) {
						// raccord avec le plumage : pas de contour en haut
					}
					double s = j / (double) L;
					double tt = 0.55 + 0.33 * cc[i][j] + 0.1 * s;
					int c = Paint.rampSmooth(BLUE_RAMP, tt);
					if (cc[i][j] > 0.7 && s > 0.55) c = Paint.lerp(c, WHITE_BLUE, 0.6);
					if (edge && j >= 2) c = Paint.rampSmooth(BLUE_RAMP, s > 0.8 ? 0.45 : 0.3);
					px(im, x0 + i, y0 + top + j, c);
				}
		}
		// 3. petites flammes dorées (éclats jaune-orangé des ailes de Marco)
		int flecks = Math.max(2, w * massH / 280);
		String[] wisp = {"..c..", ".cY..", ".YY..", "..YO.", ".YYO.", "OYYO.", ".OO.."};
		for (int g = 0; g < flecks; g++) {
			int gx = 1 + (int) ((w - 6) * Paint.hash(g, 7, seed));
			int gy = 1 + (int) ((massH - 8) * Paint.hash(g, 8, seed));
			boolean flip = Paint.hash(g, 9, seed) > 0.5;
			for (int dy = 0; dy < wisp.length; dy++)
				for (int dx = 0; dx < 5; dx++) {
					char ch = wisp[dy].charAt(flip ? 4 - dx : dx);
					if (ch == '.') continue;
					px(im, x0 + gx + dx, y0 + gy + dy, ch == 'Y' ? YELLOW : ch == 'O' ? ORANGE : CREAM);
				}
		}
	}

	/** Plumage en écailles : rangées de petites plumes arrondies (bord sombre, centre clair, reflet), décalées. */
	static void plumage(BufferedImage im, int[] r, int w, int h, double light, int seed) {
		for (int j = 0; j < h; j++)
			for (int i = 0; i < w; i++) {
				int row = j / 4;
				int off = (row % 2) * 2;
				int cx = ((i + off) % 4);
				int cy = j % 4;
				// chaque petite plume : 4x4, arrondie vers le bas
				double t = 0.52 + light + 0.035 * (2 - Math.abs(cx - 1.5)) - 0.07 * cy / 3.0 + 0.02 * (Paint.hash(i, j, seed) - 0.5);
				if (cy == 3 && (cx == 0 || cx == 3)) t -= 0.13;    // creux entre les plumes
				if (cy == 0 && cx >= 1 && cx <= 2) t += 0.06;    // reflet
				int c = Paint.rampSmooth(BLUE_RAMP, t);
				if (Paint.hash(i / 4, j / 4, seed + 9) > 0.93 && cy == 1 && cx == 1) c = YELLOW;   // taches d or éparses
				px(im, r[0] + i, r[1] + j, c);
			}
	}

	static void headSide(BufferedImage im) {
		plumage(im, HEAD_SIDE, 16, 16, 0.14, 12);
		int x0 = HEAD_SIDE[0], y0 = HEAD_SIDE[1];
		// masque sombre autour de l'oeil (en direction du bec : côté gauche de la région) + oeil doré à pupille sombre
		for (int j = 5; j < 11; j++) for (int i = 2; i < 10; i++) px(im, x0 + i, y0 + j, (i + j) % 2 == 0 ? DEEP : ROYAL);
		String[] eye = {
				".WWWW.",
				"WCYYCW",
				"WYKKYW",
				"WYKKOW",
				".WOOW.",
				"......"};
		for (int j = 0; j < 6; j++)
			for (int i = 0; i < 6; i++) {
				char ch = eye[j].charAt(i);
				int c = switch (ch) {
					case 'W' -> WHITE_BLUE;
					case 'C' -> WHITE_GOLD;
					case 'Y' -> YELLOW;
					case 'K' -> ABYSS;
					case 'O' -> ORANGE;
					default -> -1;
				};
				if (c >= 0) px(im, x0 + 3 + i, y0 + 5 + j, c);
			}
		// trait de sourcil doré qui file vers l'arrière
		for (int i = 3; i < 15; i++) px(im, x0 + i, y0 + 4 - (i > 10 ? 1 : 0), i % 3 == 0 ? CREAM : GOLD);
	}

	static void beak(BufferedImage im) {
		int x0 = BEAK[0], y0 = BEAK[1];
		for (int j = 0; j < 16; j++)
			for (int i = 0; i < 16; i++) {
				double t = 0.35 + 0.5 * (1 - j / 15.0) + 0.06 * Math.sin(i * 0.9);
				int c = Paint.ramp(GOLD_RAMP, t);
				if (j == 15) c = DARK_ORANGE;
				if (i % 8 == 0) c = ORANGE;
				px(im, x0 + i, y0 + j, c);
			}
	}

	static void talonScale(BufferedImage im) {
		int x0 = TALON_SCALE[0], y0 = TALON_SCALE[1];
		for (int j = 0; j < 16; j++)
			for (int i = 0; i < 16; i++) {
				int row = j / 3, off = (row % 2) * 2;
				int cx = (i + off) % 4, cy = j % 3;
				double t = 0.55 - 0.18 * cy + 0.1 * (cx == 1 || cx == 2 ? 1 : 0);
				int c = Paint.ramp(TALON_RAMP, t);
				if (cy == 2) c = TALON_DARK;
				if (cy == 0 && cx == 1) c = TALON_LIGHT;
				px(im, x0 + i, y0 + j, c);
			}
	}

	static void talonSmooth(BufferedImage im) {
		int x0 = TALON_SMOOTH[0], y0 = TALON_SMOOTH[1];
		for (int j = 0; j < 16; j++)
			for (int i = 0; i < 16; i++) {
				int c = j % 4 == 3 ? TALON : (i + j) % 7 == 0 ? TALON_LIGHT : TALON_MID;
				px(im, x0 + i, y0 + j, c);
			}
	}

	static void claw(BufferedImage im) {
		for (int j = 0; j < 8; j++)
			for (int i = 0; i < 8; i++) px(im, CLAW[0] + i, CLAW[1] + j, j < 2 ? WHITE_GOLD : j < 5 ? Pal.CLAW : CLAW_DARK);
	}

	static void toe(BufferedImage im) {
		for (int j = 0; j < 8; j++)
			for (int i = 0; i < 16; i++) {
				int c = i % 3 == 2 ? TALON_DARK : j < 2 ? TALON_LIGHT : j < 5 ? TALON_MID : TALON;
				px(im, TOE[0] + i, TOE[1] + j, c);
			}
	}

	static void eye(BufferedImage im) {
		String[] e = {
				"..WWWW..",
				".WCYYCW.",
				"WYYKKYYW",
				"WYKKKKYW",
				"WYKKKKOW",
				"WOYKKOOW",
				".WOOOOW.",
				"..WWWW.."};
		for (int j = 0; j < 8; j++)
			for (int i = 0; i < 8; i++) {
				int c = switch (e[j].charAt(i)) {
					case 'W' -> PALE;
					case 'C' -> WHITE_GOLD;
					case 'Y' -> YELLOW;
					case 'K' -> ABYSS;
					case 'O' -> ORANGE;
					default -> DEEP;
				};
				px(im, EYE[0] + i, EYE[1] + j, c);
			}
	}

	static void wingEdge(BufferedImage im) {
		int x0 = WING_EDGE[0], y0 = WING_EDGE[1];
		for (int j = 0; j < 16; j++)
			for (int i = 0; i < 32; i++) {
				int cx = (i + (j / 3 % 2) * 2) % 4, cy = j % 3;
				double t = 0.6 - 0.25 * j / 15.0 + (cy == 0 ? 0.12 : 0) - (cx == 0 ? 0.1 : 0);
				int c = Paint.ramp(BLUE_RAMP, t);
				if (j < 2) c = Paint.rampSmooth(BLUE_RAMP, 0.74 + 0.04 * Math.sin(i * 0.9));   // bord d attaque : plumage clair, sans rayure
				px(im, x0 + i, y0 + j, c);
			}
	}

	static void cuff(BufferedImage im) {
		int x0 = CUFF[0], y0 = CUFF[1];
		for (int j = 0; j < 8; j++)
			for (int i = 0; i < 32; i++) {
				int cx = i % 3;
				double t = 0.75 - 0.08 * j + (cx == 1 ? 0.1 : -0.05);
				int c = Paint.ramp(BLUE_RAMP, t);
				if (j == 7 && cx != 1) c = 0;
				if (c == 0) Paint.clear(im, x0 + i, y0 + j);
				else px(im, x0 + i, y0 + j, c);
			}
	}

	static void birdHead(BufferedImage im) {
		plumage(im, BIRD_HEAD, 16, 16, 0.3, 14);
		for (int j = 5; j < 9; j++) for (int i = 3; i < 7; i++) px(im, BIRD_HEAD[0] + i, BIRD_HEAD[1] + j, j == 6 && i == 4 ? WHITE_GOLD : YELLOW);
	}

	static void goldPlate(BufferedImage im) {
		for (int j = 0; j < 16; j++)
			for (int i = 0; i < 16; i++) px(im, GOLD_PLATE[0] + i, GOLD_PLATE[1] + j, Paint.ramp(GOLD_RAMP, 0.35 + 0.45 * Math.abs(Math.sin((i + j) * 0.4))));
	}

	/** Longue plume de traîne : bleue, extrémité dorée en flamme. */
	static void streamer(BufferedImage im) {
		Paint.feather(im, STREAMER[0], 0, 8, 64, BLUE_RAMP, 0.0, 2, 81, GOLD_RAMP);
		// dernier tiers : or puis flamme
		for (int j = 40; j < 64; j++)
			for (int i = 0; i < 8; i++) {
				int a = im.getRGB(STREAMER[0] + i, j);
				if ((a >>> 24) == 0) continue;
				double f = (j - 40) / 24.0;
				double half = 4 * (1 - f * 0.8);
				if (Math.abs(i - 3.5) > half) { Paint.clear(im, STREAMER[0] + i, j); continue; }
				px(im, STREAMER[0] + i, j, Paint.ramp(GOLD_RAMP, 0.3 + 0.7 * f + 0.1 * Math.sin(i + j)));
			}
	}
}
