import java.awt.image.BufferedImage;

/** Outils de peinture pixel art (palettes du phénix, plumes, flammes, dégradés, bruit déterministe). */
public final class Paint implements Pal {

	private Paint() {}

	public static BufferedImage img(int w, int h) {
		return new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
	}

	public static void px(BufferedImage im, int x, int y, int rgb) {
		if (x >= 0 && y >= 0 && x < im.getWidth() && y < im.getHeight()) im.setRGB(x, y, 0xFF000000 | rgb);
	}

	public static void pxa(BufferedImage im, int x, int y, int argb) {
		if (x >= 0 && y >= 0 && x < im.getWidth() && y < im.getHeight()) im.setRGB(x, y, argb);
	}

	public static void clear(BufferedImage im, int x, int y) {
		if (x >= 0 && y >= 0 && x < im.getWidth() && y < im.getHeight()) im.setRGB(x, y, 0);
	}

	/** Couleur d'une rampe pour t dans 0..1 (paliers nets : pixel art, pas de dégradé lissé). */
	public static int ramp(int[] r, double t) {
		t = Math.max(0, Math.min(0.9999, t));
		return r[(int) (t * r.length)];
	}

	/** Couleur interpolée d une rampe (dégradé doux, pour les grandes surfaces de plumage). */
	public static int rampSmooth(int[] r, double t) {
		t = Math.max(0, Math.min(1, t)) * (r.length - 1);
		int i = Math.min(r.length - 2, (int) t);
		return lerp(r[i], r[i + 1], t - i);
	}

	public static int lerp(int a, int b, double t) {
		t = Math.max(0, Math.min(1, t));
		int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
		int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
		return (int) (ar + (br - ar) * t) << 16 | (int) (ag + (bg - ag) * t) << 8 | (int) (ab + (bb - ab) * t);
	}

	public static double hash(int x, int y, int seed) {
		int n = x * 374761393 + y * 668265263 + seed * 1442695041;
		n = (n ^ (n >>> 13)) * 1274126177;
		n ^= n >>> 16;
		return (n & 0x7FFFFFFF) / (double) 0x7FFFFFFF;
	}

	public static void fill(BufferedImage im, int x, int y, int w, int h, int rgb) {
		for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) px(im, x + i, y + j, rgb);
	}

	/** Contour d'un pixel (couleur c) autour des pixels opaques d'une zone, à l'intérieur de la zone. */
	public static void innerOutline(BufferedImage im, int x0, int y0, int w, int h, int c) {
		boolean[][] solid = new boolean[w][h];
		for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) solid[i][j] = (im.getRGB(x0 + i, y0 + j) >>> 24) > 0;
		for (int j = 0; j < h; j++)
			for (int i = 0; i < w; i++) {
				if (!solid[i][j]) continue;
				boolean edge = i == 0 || j == 0 || i == w - 1 || j == h - 1 || !solid[i - 1][j] || !solid[i + 1][j] || !solid[i][j - 1] || !solid[i][j + 1];
				if (edge) px(im, x0 + i, y0 + j, c);
			}
	}

	/**
	 * Plume de phénix (pointe vers le BAS de la zone : v croissant = vers l'extrémité). Base épaisse et sombre, nervure
	 * claire au centre, barbes en dégradé bleu, taches d'or, extrémité qui se déchire en 2-3 langues de flamme pâles.
	 *
	 * @param ramp   rampe de couleurs (BLUE_RAMP ou GOLD_RAMP)
	 * @param flames fraction de la longueur occupée par les langues de flamme (0..0.5)
	 * @param gold   nombre de taches d'or
	 */
	public static void feather(BufferedImage im, int x0, int y0, int w, int h, int[] ramp, double flames, int gold, int seed, int[] spotRamp) {
		double cx = (w - 1) / 2.0;
		int n = ramp.length;
		double flameStart = 1.0 - flames;
		// 1. silhouette : base arrondie, vane large, effilement progressif ; la vane extérieure (gauche) est plus étroite
		boolean[][] in = new boolean[w][h];
		for (int j = 0; j < h; j++) {
			double v = j / (double) (h - 1);
			double prof = (v < 0.1 ? 0.45 + 5.5 * v : 1.0) * (1.0 - 0.55 * smooth(0.35, 1.0, v));
			for (int i = 0; i < w; i++) {
				double dx = i - cx;
				double half = (w / 2.0) * prof * (dx < 0 ? 0.86 : 1.0);
				if (Math.abs(dx) > half + 0.15) continue;
				if (v > flameStart) {
					// langues de flamme : l'extrémité se déchire en tongues de hauteurs différentes
					double f = (v - flameStart) / Math.max(0.01, flames);
					int tongues = w >= 7 ? 3 : 2;
					double ph = (i + 0.5) / w * tongues;
					double k = Math.abs(Math.sin(ph * Math.PI));
					double reach = 0.25 + 0.75 * Math.pow(k, 0.8) * (0.75 + 0.25 * hash(i, tongues, seed));
					if (f > reach) continue;
				}
				in[i][j] = true;
			}
		}
		// 2. couleurs
		for (int j = 0; j < h; j++) {
			double v = j / (double) (h - 1);
			for (int i = 0; i < w; i++) {
				if (!in[i][j]) continue;
				double dx = i - cx, ad = Math.abs(dx);
				boolean edge = i == 0 || i == w - 1 || !in[i - 1][j] || !in[i + 1][j] || j == 0;
				int c;
				if (v > flameStart) {
					double f = (v - flameStart) / Math.max(0.01, flames);
					boolean tip = j == h - 1 || !in[i][Math.min(h - 1, j + 1)];
					c = tip ? ramp[n - 1] : ramp(ramp, 0.66 + 0.3 * f + (edge ? -0.08 : 0.06));
				} else {
					// base plus sombre, éclaircissement vers la pointe, barbes obliques, bord sombre, nervure claire
					double t = 0.30 + 0.42 * v - 0.10 * (ad / (w / 2.0));
					int barb = (int) Math.floor(j - ad * 1.4 + seed);
					if (Math.floorMod(barb, 4) == 0) t -= 0.11;
					if (Math.floorMod(barb, 4) == 2) t += 0.04;
					if (v < 0.08) t -= 0.12;
					c = ramp(ramp, t);
					if (edge) c = ramp(ramp, Math.max(0.05, t - 0.22));
					if (ad < 0.55 && w > 4 && v < flameStart - 0.02) c = ramp(ramp, 0.55 + 0.38 * v);   // nervure
				}
				px(im, x0 + i, y0 + j, c);
			}
		}
		// 3. stries dorées en forme de petites flammes (taches de Marco)
		for (int g = 0; g < gold; g++) {
			double gv = 0.28 + 0.42 * hash(g, 1, seed);
			int gy = y0 + (int) ((h - 1) * Math.min(gv, flameStart - 0.08));
			int side = hash(g, 2, seed) > 0.5 ? 1 : -1;
			int gx = x0 + (int) Math.round(cx + side * Math.max(1, w * 0.22));
			int len = Math.max(2, (int) (h * 0.07)) + (int) (hash(g, 3, seed) * 2);
			for (int k = 0; k < len; k++) {
				int yy = gy + k;
				int xx = gx + (k > len / 2 ? side : 0);
				if (!inside(im, xx, yy) || (im.getRGB(xx, yy) >>> 24) == 0) continue;
				px(im, xx, yy, k == 0 ? spotRamp[spotRamp.length - 2] : k < len - 1 ? spotRamp[4] : spotRamp[2]);
				if (k > 0 && k < len - 1 && inside(im, xx - side, yy) && (im.getRGB(xx - side, yy) >>> 24) != 0) px(im, xx - side, yy, spotRamp[3]);
			}
		}
	}

	static boolean inside(BufferedImage im, int x, int y) {
		return x >= 0 && y >= 0 && x < im.getWidth() && y < im.getHeight();
	}

	public static double smooth(double a, double b, double x) {
		double t = Math.max(0, Math.min(1, (x - a) / (b - a)));
		return t * t * (3 - 2 * t);
	}

	/** Langue de flamme verticale (base en BAS, pointe en haut) : cœur blanc, bords colorés, transparente ailleurs. */
	public static void flameSprite(BufferedImage im, int x0, int y0, int w, int h, int[] ramp, int seed, boolean soft) {
		for (int j = 0; j < h; j++) {
			double v = 1.0 - j / (double) (h - 1);   // 0 en bas, 1 en haut
			double sway = Math.sin(v * 5.0 + seed) * w * 0.12 * v;
			double half = w * 0.5 * (v < 0.25 ? 0.7 + v * 1.2 : 1.0) * Math.pow(1 - v, 0.7);
			for (int i = 0; i < w; i++) {
				double dx = i + 0.5 - w / 2.0 - sway;
				double r = Math.abs(dx) / Math.max(0.01, half);
				if (r > 1) continue;
				double t = 1 - r * 0.85 - v * 0.35;
				int c = ramp(ramp, Math.max(0, t));
				int a = soft ? (int) (255 * Math.min(1, (1 - r) * 1.6) * Math.min(1, (1 - v) * 3)) : 255;
				pxa(im, x0 + i, y0 + j, a << 24 | c);
			}
		}
	}
}
