import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import javax.imageio.ImageIO;

/**
 * Gamma Knife (Ope Ope no Mi) : veines vertes qui gagnent le corps de la cible, en 8 étapes (veins_0 : quelques veines
 * autour du point planté dans la poitrine ; veins_7 : tout le corps). Disposition d'un skin 64 x 64 (joueur, zombie,
 * husk...) : chaque face est remplie depuis le côté qui la relie au cœur (épaules pour les bras, taille pour les jambes,
 * cou pour la tête), donc les veines « montent » du cœur vers les membres. Sur un autre modèle (vache, araignée...) la
 * texture n'est qu'un motif de veines, mais il grandit pareil.
 * Pixels : vert vif opaque au cœur des veines (des traits fins, la peau reste visible entre eux), halo vert très léger autour (calque « eyes » en jeu : l'alpha = l'éclat).
 *   java tools/ope/MakeOpeVeins.java src/client/resources/assets/minepiece/textures/entity/ope
 */
public class MakeOpeVeins {
	static final int S = 64, FRAMES = 8;
	/** Moment (0 à 1) où chaque pixel s'allume ; > 1 : jamais. */
	static final double[][] when = new double[S][S];
	static final double[][] glow = new double[S][S];

	/** Une face du skin : rectangle, côté d'où partent les veines (0 haut, 1 bas, 2 gauche, 3 droite, 4 point), délai. */
	record Face(int x, int y, int w, int h, int from, double delay, double px, double py) {}

	public static void main(String[] args) throws Exception {
		File out = new File(args[0]);
		out.mkdirs();
		for (double[] r : when) java.util.Arrays.fill(r, 9.0);
		List<Face> faces = new ArrayList<>();
		// corps : devant (le cœur), côtés, dos
		faces.add(new Face(20, 20, 8, 12, 4, 0.00, 22.5, 23.5));
		faces.add(new Face(16, 20, 4, 12, 3, 0.12, 0, 0));
		faces.add(new Face(28, 20, 4, 12, 2, 0.12, 0, 0));
		faces.add(new Face(32, 20, 8, 12, 4, 0.22, 36, 24));
		// tête : devant, côtés, dessous, dos (depuis le cou)
		faces.add(new Face(8, 8, 8, 8, 1, 0.38, 0, 0));
		faces.add(new Face(0, 8, 8, 8, 1, 0.45, 0, 0));
		faces.add(new Face(16, 8, 8, 8, 1, 0.45, 0, 0));
		faces.add(new Face(24, 8, 8, 8, 1, 0.52, 0, 0));
		// bras droit (44..55, 20..31) et gauche (36..47, 52..63) : depuis l'épaule
		for (int[] a : new int[][] {{40, 20}, {32, 52}}) {
			for (int k = 0; k < 4; k++) faces.add(new Face(a[0] + k * 4, a[1], 4, 12, 0, 0.18 + 0.05 * (k % 2), 0, 0));
			faces.add(new Face(a[0] + 4, a[1] - 4, 4, 4, 1, 0.16, 0, 0));
		}
		// jambes droite (0..15, 20..31) et gauche (16..31, 52..63) : depuis la taille
		for (int[] a : new int[][] {{0, 20}, {16, 52}}) {
			for (int k = 0; k < 4; k++) faces.add(new Face(a[0] + k * 4, a[1], 4, 12, 0, 0.30 + 0.05 * (k % 2), 0, 0));
		}
		// couches extérieures (veste, manches, pantalon ; PAS le chapeau : chez le husk et le zombie c'est une coque qui flotte
		// autour de la tête, les veines y dessinaient un casque vert) : mêmes veines, un peu plus tard
		List<Face> outer = new ArrayList<>();
		for (Face f : faces) {
			int[] o = outerOf(f.x, f.y);
			if (o != null && f.y >= 16) outer.add(new Face(o[0], o[1], f.w, f.h, f.from, f.delay + 0.08, f.px + o[0] - f.x, f.py + o[1] - f.y));
		}
		faces.addAll(outer);

		Random rng = new Random(0x0BE0BE);
		for (Face f : faces) {
			grow(f, rng);
		}
		// moments égalisés (rang / nombre) : chaque étape allume à peu près autant de veines, la dernière couvre tout
		List<Double> all = new ArrayList<>();
		for (int y = 0; y < S; y++) for (int x = 0; x < S; x++) if (when[y][x] < 9) all.add(when[y][x]);
		java.util.Collections.sort(all);
		for (int y = 0; y < S; y++) for (int x = 0; x < S; x++) {
			if (when[y][x] < 9) when[y][x] = rank(all, when[y][x]);
			if (glow[y][x] > 0) glow[y][x] = Math.min(0.97, rank(all, glow[y][x]) + 0.03);
		}

		for (int k = 0; k < FRAMES; k++) {
			double t = (k + 1) / (double) FRAMES;
			BufferedImage img = new BufferedImage(S, S, BufferedImage.TYPE_INT_ARGB);
			for (int y = 0; y < S; y++) {
				for (int x = 0; x < S; x++) {
					double w = when[y][x];
					if (w <= t) {
						// vient de s'allumer : plus clair (le front de la vague), puis vert franc
						double fresh = Math.max(0.0, 1.0 - (t - w) / 0.18);
						int r = (int) (90 + 140 * fresh), g = 255, b = (int) (130 + 100 * fresh);
						img.setRGB(x, y, (255 << 24) | (r << 16) | (g << 8) | b);
					} else if (glow[y][x] > 0 && glow[y][x] <= t) {
						img.setRGB(x, y, (46 << 24) | (40 << 16) | (230 << 8) | 110);
					}
				}
			}
			ImageIO.write(img, "png", new File(out, "veins_" + k + ".png"));
		}
		// aperçu (les 8 étapes côte à côte, x4, fond sombre)
		BufferedImage prev = new BufferedImage(S * 4 * 4, S * 4 * 2, BufferedImage.TYPE_INT_RGB);
		for (int k = 0; k < FRAMES; k++) {
			BufferedImage img = ImageIO.read(new File(out, "veins_" + k + ".png"));
			int ox = (k % 4) * S * 4, oy = (k / 4) * S * 4;
			for (int y = 0; y < S * 4; y++) {
				for (int x = 0; x < S * 4; x++) {
					int p = img.getRGB(x / 4, y / 4);
					int a = p >>> 24;
					int base = ((x / 4 + y / 4) % 2 == 0) ? 0x2A2A30 : 0x24242A;
					prev.setRGB(ox + x, oy + y, a == 0 ? base : blend(base, p & 0xFFFFFF, a / 255.0));
				}
			}
		}
		if (args.length > 1) {
			ImageIO.write(prev, "png", new File(args[1]));
		}
	}

	static double rank(List<Double> all, double v) {
		int i = java.util.Collections.binarySearch(all, v);
		if (i < 0) i = -i - 1;
		return 0.97 * i / Math.max(1, all.size());
	}

	static int blend(int a, int b, double t) {
		int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
		int g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
		int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
		return (r << 16) | (g << 8) | bl;
	}

	/** Couche extérieure correspondant à une face de la couche de base (disposition 64 x 64). */
	static int[] outerOf(int x, int y) {
		if (y >= 0 && y < 16 && x < 32) return new int[] {x + 32, y};          // tête -> chapeau
		if (y >= 16 && y < 32) return new int[] {x, y + 16};                  // corps, bras droit, jambe droite
		if (y >= 48 && x >= 32 && x < 48) return new int[] {x + 16, y};       // bras gauche -> manche
		if (y >= 48 && x >= 16 && x < 32) return new int[] {x - 16, y};       // jambe gauche -> pantalon
		return null;
	}

	/** Remplit une face de veines ramifiées qui partent de son côté « cœur ». */
	static void grow(Face f, Random rng) {
		List<double[]> seeds = new ArrayList<>();   // x, y, dx, dy
		int n = Math.max(1, (f.w + f.h) / 9);
		for (int i = 0; i < n; i++) {
			double u = (i + 0.5 + (rng.nextDouble() - 0.5) * 0.6) / n;
			switch (f.from) {
				case 0 -> seeds.add(new double[] {f.x + u * f.w, f.y, 0, 1});
				case 1 -> seeds.add(new double[] {f.x + u * f.w, f.y + f.h - 0.01, 0, -1});
				case 2 -> seeds.add(new double[] {f.x, f.y + u * f.h, 1, 0});
				case 3 -> seeds.add(new double[] {f.x + f.w - 0.01, f.y + u * f.h, -1, 0});
				default -> {
					double a = Math.PI * 2.0 * i / n + rng.nextDouble() * 0.5;
					seeds.add(new double[] {f.px, f.py, Math.cos(a), Math.sin(a)});
				}
			}
		}
		double span = Math.max(f.w, f.h);
		for (double[] s : seeds) {
			walk(f, rng, s[0], s[1], s[2], s[3], 0.0, span * (0.8 + rng.nextDouble() * 0.5), 0);
		}
	}

	static void walk(Face f, Random rng, double x, double y, double dx, double dy, double dist, double len, int depth) {
		double step = 0.5;
		for (double d = 0; d < len; d += step) {
			int ix = (int) Math.floor(x), iy = (int) Math.floor(y);
			if (ix < f.x || iy < f.y || ix >= f.x + f.w || iy >= f.y + f.h) {
				return;
			}
			double t = f.delay + (dist + d) / 26.0;
			if (t < when[iy][ix]) {
				when[iy][ix] = t;
			}
			for (int[] o : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
				int gx = ix + o[0], gy = iy + o[1];
				if (gx >= f.x && gy >= f.y && gx < f.x + f.w && gy < f.y + f.h && (glow[gy][gx] == 0 || glow[gy][gx] > t + 0.04)) {
					glow[gy][gx] = t + 0.04;
				}
			}
			// sinue un peu, et se ramifie de temps en temps
			double a = Math.atan2(dy, dx) + (rng.nextDouble() - 0.5) * 0.7;
			dx = Math.cos(a);
			dy = Math.sin(a);
			x += dx * step;
			y += dy * step;
			if (depth < 2 && rng.nextDouble() < 0.035) {
				double b = a + (rng.nextBoolean() ? 1 : -1) * (0.6 + rng.nextDouble() * 0.6);
				walk(f, rng, x, y, Math.cos(b), Math.sin(b), dist + d, (len - d) * 0.6, depth + 1);
			}
		}
	}
}
