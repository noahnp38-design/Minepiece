import java.awt.image.BufferedImage;
import java.nio.file.Path;

/**
 * Texture du PHÉNIX COMPLET (256 x 256) : textures/entity/phoenix/phoenix_full_atlas.png, séparée de l'atlas commun (la
 * forme hybride, le Blue Bird et les plumes de la Tempête n'en dépendent pas). Tout l'oiseau est du feu : surfaces de
 * flammes cyan avec un cœur doré au poitrail, tête aux grands yeux cerclés (comme Marco), bec fin couleur crème, huppe de
 * flammes dorées, ailes en trois zones (base dense à éclats d'or, couches centrales étirées cyan / or entrelacées,
 * extrémités en langues de feu divisées en plusieurs pointes), traînées de queue cyan à cœur doré, serres dorées.
 * Les animations des flammes viennent de la surcouche phoenix_full_fire_0..7.png et des langues procédurales du jeu.
 */
public final class FullAtlas implements Pal {
	public static final int W = 256, H = 256;

	// ---- corps et tête
	public static final int[] BODY = {0, 0};          // 32 x 32 : poitrail / ventre (cœur doré au centre)
	public static final int[] BACK = {32, 0};         // 32 x 32 : dos, croupion
	public static final int[] NECK = {64, 0};         // 16 x 32
	public static final int[] THIGH = {80, 0};        // 16 x 16 : cuisses de feu
	public static final int[] HEAD_SIDE = {96, 0};    // 16 x 16 (sans œil : l'œil est une plaque à part)
	public static final int[] HEAD_TOP = {112, 0};    // 16 x 16
	public static final int[] HEAD_FRONT = {128, 0};  // 16 x 16
	public static final int[] BEAK = {144, 0};        // 16 x 16
	public static final int[] EYE = {160, 0};         // 8 x 8 : grand œil cerclé
	public static final int[] CLAW = {168, 0};        // 8 x 8
	public static final int[] TALON_SCALE = {176, 0}; // 16 x 16
	public static final int[] TALON_SMOOTH = {192, 0};// 16 x 16
	public static final int[] TOE = {208, 0};         // 16 x 8
	public static final int[] CUFF = {224, 0};        // 32 x 8
	public static final int[] WING_EDGE = {80, 16};   // 32 x 16 : os des ailes (feu qui coule)
	public static final int[][] RUFF = {{112, 16}, {120, 16}, {128, 16}};   // 8 x 16 : petites flammes du cou
	public static final int[][] SMALL = {{136, 16}, {144, 16}, {152, 16}};  // 8 x 16 : flammes du dos et des cuisses
	public static final int[][] CREST = {{0, 32}, {16, 32}, {32, 32}};       // 16 x 32 : huppe (or au centre, bord bleu)
	public static final int[] CHEST_GOLD = {48, 32};  // 16 x 32 : flamme dorée du poitrail

	// ---- ailes (trois zones)
	/** Zone 1 : base dense, plumage de feu à éclats d'or (64 x 64). */
	public static final int[][] WING_BASE = {{0, 64}, {64, 64}};
	/** Zone 2 : couches de flammes étirées dans le sens de l'aile (16 x 64) ; 2 et 3 à cœur doré. */
	public static final int[][] WING_MID = {{128, 64}, {144, 64}, {160, 64}, {176, 64}};
	/** Zone 3 : extrémités, langues de feu divisées en plusieurs pointes qui s'enroulent (16 x 64). */
	public static final int[][] WING_TIP = {{192, 64}, {208, 64}, {224, 64}, {240, 64}};

	// ---- queue : traînées en trois segments (racine, milieu, pointe fourchue) ; cyan et à cœur doré
	public static final int[][] TAIL = {{0, 128}, {16, 128}, {32, 128}};       // 16 x 64
	public static final int[][] TAIL_GOLD = {{48, 128}, {64, 128}, {80, 128}}; // 16 x 64

	/** Zones de feu animées par la surcouche (x, y, w, h). Le bec, les yeux et les serres n'en font pas partie. */
	public static final int[][] FIRE_REGIONS = {
			{0, 0, 96, 32}, {96, 0, 48, 16}, {80, 16, 80, 16}, {0, 32, 64, 32}, {0, 64, 256, 64}, {0, 128, 96, 64}};

	private static BufferedImage cache;

	private FullAtlas() {}

	public static BufferedImage get() {
		if (cache == null) cache = paint();
		return cache;
	}

	public static void write(Path assets) throws Exception {
		MakePhoenix.png(get(), assets.resolve("textures/entity/phoenix/phoenix_full_atlas.png"));
		MakePhoenix.png(MakePhoenix.up(get(), 3, 0xFF20242C), MakePhoenix.TOOLS.resolve("previews/full_atlas_x3.png"));
		for (int k = 0; k < Atlas.FIRE_FRAMES; k++) {
			MakePhoenix.png(fire(k), assets.resolve("textures/entity/phoenix/phoenix_full_fire_" + k + ".png"));
		}
	}

	static void px(BufferedImage im, int x, int y, int c) { Paint.px(im, x, y, c); }

	private static BufferedImage paint() {
		BufferedImage im = Paint.img(W, H);
		fireBody(im, BODY, 32, 32, 2001, true);
		fireBody(im, BACK, 32, 32, 2003, false);
		fireBody(im, NECK, 16, 32, 2005, false);
		fireBody(im, THIGH, 16, 16, 2007, false);
		headSide(im);
		fireBody(im, HEAD_TOP, 16, 16, 2011, false);
		headFront(im);
		beak(im);
		eye(im);
		copy(im, Atlas.CLAW, CLAW, 8, 8);
		copy(im, Atlas.TALON_SCALE, TALON_SCALE, 16, 16);
		copy(im, Atlas.TALON_SMOOTH, TALON_SMOOTH, 16, 16);
		copy(im, Atlas.TOE, TOE, 16, 8);
		copy(im, Atlas.CUFF, CUFF, 32, 8);
		Atlas.fireSurface(im, WING_EDGE, 32, 16, 2013);
		for (int i = 0; i < 3; i++) Atlas.flameFeather(im, RUFF[i][0], RUFF[i][1], 8, 16, 2021 + i, i % 2 == 0 ? 1 : -1, false, 0.64);
		for (int i = 0; i < 3; i++) Atlas.flameFeather(im, SMALL[i][0], SMALL[i][1], 8, 16, 2031 + i, i % 2 == 0 ? -1 : 1, i == 1, 0.62);
		for (int i = 0; i < 3; i++) goldFlame(im, CREST[i][0], CREST[i][1], 16, 32, 2041 + i, i == 1 ? 1 : -1);
		goldFlame(im, CHEST_GOLD[0], CHEST_GOLD[1], 16, 32, 2051, 1);
		for (int i = 0; i < 2; i++) wingBase(im, WING_BASE[i][0], WING_BASE[i][1], 2061 + i * 7);
		for (int i = 0; i < 4; i++) wingLayer(im, WING_MID[i][0], WING_MID[i][1], 2081 + i, i % 2 == 0 ? 1 : -1, i >= 2);
		for (int i = 0; i < 4; i++) wingTip(im, WING_TIP[i][0], WING_TIP[i][1], 2101 + i, i % 2 == 0 ? 1 : -1);
		for (int i = 0; i < 3; i++) tailSeg(im, TAIL[i][0], TAIL[i][1], i, 2121 + i, false);
		for (int i = 0; i < 3; i++) tailSeg(im, TAIL_GOLD[i][0], TAIL_GOLD[i][1], i, 2131 + i, true);
		return im;
	}

	static void copy(BufferedImage im, int[] from, int[] to, int w, int h) {
		BufferedImage a = Atlas.get();
		for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) Paint.pxa(im, to[0] + i, to[1] + j, a.getRGB(from[0] + i, from[1] + j));
	}

	static void clear(BufferedImage im, int x0, int y0, int w, int h) {
		for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) Paint.clear(im, x0 + i, y0 + j);
	}

	/**
	 * Surface de feu du corps : courants de flamme lumineux qui coulent, rangées de petites langues imbriquées (le corps
	 * est fait de flammes, pas de plumes) ; goldCore : cœur de flammes dorées au centre (poitrail de Marco).
	 */
	static void fireBody(BufferedImage im, int[] r, int w, int h, int seed, boolean goldCore) {
		for (int j = 0; j < h; j++)
			for (int i = 0; i < w; i++) {
				double flow = Math.sin(i * 0.5 + 1.8 * Math.sin(j * 0.35 + seed) + seed);
				double t = 0.74 - 0.08 * j / h + 0.06 * flow + (flow > 0.88 ? 0.07 : 0.0);
				px(im, r[0] + i, r[1] + j, Paint.rampSmooth(BLUE_RAMP, t));
			}
		int rows = Math.max(1, h / 9);
		for (int row = 0; row < rows; row++) {
			int n = Math.max(2, w / 7);
			for (int k = 0; k < n; k++) {
				double x = (k + 0.5 + (row % 2) * 0.5) * w / (double) n;
				Atlas.lick(im, r[0], r[1], w, h, x, row * 9 + 1, 9, 2.6, k % 2 == 0 ? 1 : -1, seed + k * 3 + row * 11, 0.66);
			}
		}
		if (goldCore) {
			Atlas.lick(im, r[0], r[1], w, h, w / 2.0, 2, h - 4, w * 0.2, 1, seed + 50, 0.42, GOLD_RAMP);
			Atlas.lick(im, r[0], r[1], w, h, w / 2.0 - 4, h * 0.35, h * 0.55, w * 0.09, -1, seed + 51, 0.45, GOLD_RAMP);
			Atlas.lick(im, r[0], r[1], w, h, w / 2.0 + 4, h * 0.3, h * 0.6, w * 0.09, 1, seed + 52, 0.45, GOLD_RAMP);
		}
	}

	/** Flamme dorée bordée de bleu (huppe, poitrail) : langue cyan large, langue dorée plus étroite par-dessus. */
	static void goldFlame(BufferedImage im, int x0, int y0, int w, int h, int seed, double dir) {
		clear(im, x0, y0, w, h);
		Atlas.lick(im, x0, y0, w, h, w / 2.0, 0, h - 0.5, w * 0.48, dir * 0.7, seed, 0.6);
		Atlas.lick(im, x0, y0, w, h, w / 2.0, 1, h * 0.82, w * 0.3, dir * 0.8, seed + 1, 0.45, GOLD_RAMP);
	}

	/** Zone 1 de l'aile : masse de feu dense (rangées de langues imbriquées), éclats et langues d'or, bord de fuite enroulé. */
	static void wingBase(BufferedImage im, int x0, int y0, int seed) {
		Atlas.fireMass(im, x0, y0, 64, 64, seed, 5, 0.55);
		for (int k = 0; k < 3; k++) {
			double x = 10 + k * 22 + 6 * Paint.hash(k, 1, seed);
			Atlas.lick(im, x0, y0, 64, 64, x, 6 + 10 * Paint.hash(k, 2, seed), 24 + 10 * Paint.hash(k, 3, seed), 3.4,
					k % 2 == 0 ? 1 : -1, seed + 300 + k, 0.45, GOLD_RAMP);
		}
	}

	/**
	 * Zone 2 : couche de flamme étirée dans le sens de l'aile, qui ondule ; deux langues secondaires s'en détachent sur
	 * les côtés ; gold : cœur doré entrelacé.
	 */
	static void wingLayer(BufferedImage im, int x0, int y0, int seed, double dir, boolean gold) {
		clear(im, x0, y0, 16, 64);
		Atlas.lick(im, x0, y0, 16, 64, 8, 0, 63.5, 7.6, dir * 0.6, seed, 0.6);
		Atlas.lick(im, x0, y0, 16, 64, 4, 18, 30, 3.0, -dir, seed + 7, 0.64);
		Atlas.lick(im, x0, y0, 16, 64, 12, 30, 26, 2.6, dir, seed + 9, 0.64);
		if (gold) Atlas.lick(im, x0, y0, 16, 64, 8, 4, 46, 3.2, dir * 0.8, seed + 11, 0.45, GOLD_RAMP);
		else Atlas.wisp(im, x0 + 5, y0 + 20, seed);
	}

	/** Zone 3 : extrémité = langue de feu principale + deux pointes secondaires qui s'en séparent et s'enroulent. */
	static void wingTip(BufferedImage im, int x0, int y0, int seed, double dir) {
		clear(im, x0, y0, 16, 64);
		Atlas.lick(im, x0, y0, 16, 64, 8, 0, 63.5, 6.8, dir * 0.75, seed, 0.62);
		Atlas.lick(im, x0, y0, 16, 64, 5, 22, 34, 3.2, -dir, seed + 3, 0.6);
		Atlas.lick(im, x0, y0, 16, 64, 11, 34, 28, 2.6, dir, seed + 5, 0.62);
		Atlas.lick(im, x0, y0, 16, 64, 8, 46, 17, 1.8, -dir, seed + 6, 0.66);
	}

	/** Segment de traînée de queue (0 racine large, 1 milieu, 2 pointe fourchue) ; gold : cœur doré. */
	static void tailSeg(BufferedImage im, int x0, int y0, int seg, int seed, boolean gold) {
		clear(im, x0, y0, 16, 64);
		if (seg < 2) {
			// ruban de feu continu (raccord avec le segment suivant : pleine largeur en haut et en bas)
			for (int j = 0; j < 64; j++) {
				double hw = 7.6 - seg * 1.2 - j / 64.0 * 1.2 + 0.5 * Math.sin(j * 0.3 + seed);
				for (int i = 0; i < 16; i++) {
					double d = Math.abs(i + 0.5 - 8 - 0.8 * Math.sin(j * 0.12 + seed));
					if (d > hw) continue;
					double u = 1 - d / hw;
					boolean edge = d > hw - 1.0;
					double flow = Math.sin(i * 0.9 - j * 0.25 + seed);
					double t = edge ? 0.48 : 0.6 + 0.2 * u + (flow > 0.8 ? 0.08 : 0);
					px(im, x0 + i, y0 + j, Paint.rampSmooth(BLUE_RAMP, t));
				}
			}
			Atlas.lick(im, x0, y0, 16, 64, 3 + seg, 20, 24, 2.2, -1, seed + 3, 0.64);
			Atlas.lick(im, x0, y0, 16, 64, 13 - seg, 36, 22, 2.0, 1, seed + 4, 0.64);
		} else {
			Atlas.lick(im, x0, y0, 16, 64, 8, 0, 63.5, 5.8, 0.6, seed, 0.62);
			Atlas.lick(im, x0, y0, 16, 64, 5, 26, 30, 2.6, -1, seed + 3, 0.62);
			Atlas.lick(im, x0, y0, 16, 64, 11, 32, 26, 2.2, 1, seed + 5, 0.64);
		}
		if (gold) {
			if (seg < 2) {
				for (int j = 0; j < 64; j++) {
					double hw = 2.2 + 0.7 * Math.sin(j * 0.2 + seed);
					for (int i = 0; i < 16; i++) {
						double d = Math.abs(i + 0.5 - 8 - 0.8 * Math.sin(j * 0.12 + seed));
						if (d > hw) continue;
						px(im, x0 + i, y0 + j, Paint.rampSmooth(GOLD_RAMP, 0.55 + 0.3 * (1 - d / hw)));
					}
				}
			} else {
				Atlas.lick(im, x0, y0, 16, 64, 8, 0, 48, 2.6, 0.6, seed + 9, 0.45, GOLD_RAMP);
			}
		}
	}

	static void headSide(BufferedImage im) {
		fireBody(im, HEAD_SIDE, 16, 16, 2009, false);
		// trait doré qui file de l'œil vers l'arrière de la tête (le bec est à gauche de la région)
		for (int i = 6; i < 16; i++) px(im, HEAD_SIDE[0] + i, HEAD_SIDE[1] + 5 - (i > 11 ? 1 : 0), i % 3 == 0 ? CREAM : GOLD);
	}

	static void headFront(BufferedImage im) {
		fireBody(im, HEAD_FRONT, 16, 16, 2015, false);
	}

	/** Bec fin couleur crème (jaune pâle comme dans l'anime), arête plus claire, commissure sombre en bas. */
	static void beak(BufferedImage im) {
		int x0 = BEAK[0], y0 = BEAK[1];
		for (int j = 0; j < 16; j++)
			for (int i = 0; i < 16; i++) {
				double t = 0.62 + 0.3 * (1 - j / 15.0) + 0.04 * Math.sin(i * 0.9);
				int c = Paint.rampSmooth(GOLD_RAMP, t);
				if (j < 3) c = Paint.lerp(c, WHITE_GOLD, 0.6);
				if (j == 15) c = ORANGE;
				px(im, x0 + i, y0 + j, c);
			}
	}

	/** Grand œil de Marco : cercle sombre (comme ses lunettes), blanc bleuté, paupière mi-close, pupille sombre. */
	static void eye(BufferedImage im) {
		String[] e = {
				".RRRRRR.",
				"RLLLLLLR",
				"RWWWWWWR",
				"RWWKKWWR",
				"RWWKKWWR",
				"RWWWWWWR",
				".RWWWWR.",
				"..RRRR.."};
		for (int j = 0; j < 8; j++)
			for (int i = 0; i < 8; i++) {
				int c = switch (e[j].charAt(i)) {
					case 'R' -> DEEP;
					case 'L' -> ROYAL;
					case 'W' -> PALE;
					case 'K' -> ABYSS;
					default -> CYAN;
				};
				px(im, EYE[0] + i, EYE[1] + j, c);
			}
	}

	/** Surcouche de feu animée du phénix complet (même principe que Atlas.fire ; les flammes dorées coulent aussi). */
	static BufferedImage fire(int k) {
		BufferedImage base = get();
		BufferedImage im = Paint.img(W, H);
		double shift = 32.0 / Atlas.FIRE_FRAMES * k;
		for (int[] r : FIRE_REGIONS) {
			for (int y = r[1]; y < r[1] + r[3]; y++)
				for (int x = r[0]; x < r[0] + r[2]; x++) {
					int c0 = base.getRGB(x, y);
					if ((c0 >>> 24) == 0) continue;
					boolean gold = ((c0 >> 16) & 255) > (c0 & 255) + 40;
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
						c = gold ? Paint.lerp(CREAM, WHITE_GOLD, e) : Paint.lerp(PALE, WHITE_BLUE, e);
					} else {
						a = (int) (34 * h);
						c = gold ? YELLOW : CYAN;
					}
					Paint.pxa(im, x, y, Math.min(255, a) << 24 | c);
				}
		}
		return im;
	}
}
