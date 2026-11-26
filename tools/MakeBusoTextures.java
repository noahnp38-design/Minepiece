import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;

import javax.imageio.ImageIO;

/**
 * Textures du Haki de l'Armement de base (refonte) :
 *  - entity/haki/buso_palette.png : dégradé 16 x 1 de la peau durcie (#101015 -> #211A2B -> #36323D -> reflets #504059) ;
 *  - entity/haki/buso_satin.png   : carte de nuances 16 x 16 (128 = neutre) lue par BusoSkin :
 *      colonnes 0..15 = tour de l'avant-bras droit (face extérieure 0-3, avant 4-7, intérieure 8-11, arrière 12-15),
 *      lignes 0..11 = hauteur depuis le poing (0 = bout du poing), lignes 12..15 / colonnes 0..3 = dessous du poing.
 *      Contient le reflet satiné (arête avant-extérieure), les jointures, le pli du poignet et un grain très fin ;
 *  - particle/buso_flash_0..2, buso_wave_0..3, buso_shard_0..3, buso_ring_0..3 : effets d'impact sobres.
 * Usage : java tools/MakeBusoTextures.java   (depuis la racine du projet)
 */
public class MakeBusoTextures {
	static final String ROOT = "src/client/resources/assets/minepiece/textures/";

	public static void main(String[] args) throws Exception {
		palette();
		satin();
		for (int i = 0; i < 3; i++) {
			flash(i);
		}
		for (int i = 0; i < 4; i++) {
			wave(i);
			shard(i);
			ring(i);
		}
		System.out.println("Textures du Busoshoku générées.");
	}

	static int argb(int a, int r, int g, int b) {
		return (clamp(a) << 24) | (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
	}

	static int clamp(int v) {
		return Math.max(0, Math.min(255, v));
	}

	static void save(BufferedImage img, String path) throws Exception {
		File f = new File(ROOT + path);
		f.getParentFile().mkdirs();
		ImageIO.write(img, "png", f);
	}

	// ------------------------------------------------------------------ palette

	static void palette() throws Exception {
		int[][] stops = {{0, 0x10, 0x10, 0x15}, {7, 0x21, 0x1A, 0x2B}, {12, 0x36, 0x32, 0x3D}, {15, 0x50, 0x40, 0x59}};
		BufferedImage img = new BufferedImage(16, 1, BufferedImage.TYPE_INT_ARGB);
		for (int x = 0; x < 16; x++) {
			int s = 0;
			while (s + 1 < stops.length && stops[s + 1][0] < x) {
				s++;
			}
			int[] a = stops[s];
			int[] b = stops[Math.min(stops.length - 1, s + 1)];
			double k = b[0] == a[0] ? 0 : (x - a[0]) / (double) (b[0] - a[0]);
			k = Math.max(0, Math.min(1, k));
			img.setRGB(x, 0, argb(255, (int) Math.round(a[1] + (b[1] - a[1]) * k), (int) Math.round(a[2] + (b[2] - a[2]) * k),
					(int) Math.round(a[3] + (b[3] - a[3]) * k)));
		}
		save(img, "entity/haki/buso_palette.png");
	}

	// ------------------------------------------------------------------ carte de nuances

	static double hash(int x, int y, int s) {
		long h = x * 374761393L + y * 668265263L + s * 2246822519L;
		h = (h ^ (h >>> 13)) * 1274126177L;
		return ((h ^ (h >>> 16)) & 0xFFFF) / 65535.0;
	}

	static double smoothNoise(double x, double y, int s) {
		int xi = (int) Math.floor(x), yi = (int) Math.floor(y);
		double fx = x - xi, fy = y - yi;
		fx = fx * fx * (3 - 2 * fx);
		fy = fy * fy * (3 - 2 * fy);
		double a = hash(Math.floorMod(xi, 16), yi, s), b = hash(Math.floorMod(xi + 1, 16), yi, s);
		double c = hash(Math.floorMod(xi, 16), yi + 1, s), d = hash(Math.floorMod(xi + 1, 16), yi + 1, s);
		return (a + (b - a) * fx) + ((c + (d - c) * fx) - (a + (b - a) * fx)) * fy;
	}

	static double bell(double x, double c, double w) {
		double d = (x - c) / w;
		return Math.exp(-d * d);
	}

	static void satin() throws Exception {
		BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 16; y++) {
			for (int x = 0; x < 16; x++) {
				double v = 0;
				if (y < 12) {
					int hb = y;
					// grain : nuances douces (pas de bruit criard)
					v += (smoothNoise(x / 2.5, hb / 2.0, 3) - 0.5) * 22;
					v += (hash(x, hb, 9) - 0.5) * 9;
					// reflet satiné : bande verticale douce sur l'arête avant-extérieure de l'avant-bras, plus faible au poing
					double along = bell(hb, 4.5, 2.6);
					v += 44 * along * (x == 3 ? 1.0 : x == 4 ? 0.75 : x == 2 ? 0.35 : x == 5 ? 0.25 : 0.0);
					// contre-reflet discret sur l'arête arrière-extérieure
					v += 16 * along * (x == 0 ? 1.0 : x == 15 ? 0.6 : 0.0);
					// jointures (face avant, bout du poing)
					if (x >= 4 && x <= 7 && hb <= 1) {
						v += (hb == 0 ? 22 : 12) * ((x & 1) == 0 ? 1.0 : 0.6);
					}
					// pli du poignet, léger creux
					if (hb == 3) {
						v -= 16;
					}
					// face intérieure un peu plus sombre (dans l'ombre du corps)
					if (x >= 8 && x <= 11) {
						v -= 10;
					}
					// creux du coude (face arrière, en haut)
					if (x >= 12 && hb >= 7) {
						v -= 8;
					}
				} else if (x < 4) {
					// dessous du poing : sombre, un peu de relief au centre
					v = -14 + bell(x, 1.5, 1.4) * bell(y - 12, 1.5, 1.4) * 14 + (hash(x, y, 5) - 0.5) * 8;
				}
				int g = clamp((int) Math.round(128 + v));
				img.setRGB(x, y, argb(255, g, g, g));
			}
		}
		save(img, "entity/haki/buso_satin.png");
	}

	// ------------------------------------------------------------------ particules

	/** Petit flash blanc (3 images : de l'éclat au point qui s'éteint). */
	static void flash(int frame) throws Exception {
		int n = 16;
		BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		double c = (n - 1) / 2.0;
		double core = new double[] {3.4, 2.6, 1.6}[frame];
		double rays = new double[] {7.5, 5.0, 2.5}[frame];
		for (int y = 0; y < n; y++) {
			for (int x = 0; x < n; x++) {
				double dx = x - c, dy = y - c;
				double r = Math.sqrt(dx * dx + dy * dy);
				double a = Math.exp(-(r * r) / (core * core));
				// 4 rayons fins (croix légèrement inclinée), très courts
				double ax = Math.abs(dx * 0.92 + dy * 0.38), ay = Math.abs(-dx * 0.38 + dy * 0.92);
				double ray = Math.max(Math.exp(-ay * ay / 0.5) * Math.max(0, 1 - ax / rays), Math.exp(-ax * ax / 0.5) * Math.max(0, 1 - ay / rays));
				a = Math.min(1, a + ray * 0.8);
				int w = 255 - (int) (r * 3);
				img.setRGB(x, y, argb((int) (a * 255), w, w, Math.min(255, w + 4)));
			}
		}
		save(img, "particle/buso_flash_" + frame + ".png");
	}

	/** Onde de choc : anneau d'air blanc-gris, de plus en plus fin et transparent. */
	static void wave(int frame) throws Exception {
		int n = 32;
		BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		double c = (n - 1) / 2.0;
		double radius = 12.5;
		double width = new double[] {2.6, 2.0, 1.5, 1.1}[frame];
		double alpha = new double[] {0.85, 0.65, 0.45, 0.25}[frame];
		for (int y = 0; y < n; y++) {
			for (int x = 0; x < n; x++) {
				double r = Math.hypot(x - c, y - c);
				double d = (r - radius) / width;
				double a = Math.exp(-d * d) * alpha;
				// bord intérieur légèrement plus clair, extérieur grisé (air comprimé)
				int g = r < radius ? 250 : 215;
				img.setRGB(x, y, argb((int) (a * 255), g, g, g + 3));
			}
		}
		save(img, "particle/buso_wave_" + frame + ".png");
	}

	/** Éclat sombre (4 formes) aux couleurs de la peau durcie, une arête claire discrète. */
	static void shard(int variant) throws Exception {
		int n = 8;
		BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		Random rnd = new Random(77 + variant * 13);
		double ang = rnd.nextDouble() * Math.PI;
		double len = 2.6 + rnd.nextDouble() * 1.0, wid = 1.0 + rnd.nextDouble() * 0.7;
		for (int y = 0; y < n; y++) {
			for (int x = 0; x < n; x++) {
				double dx = x - 3.5, dy = y - 3.5;
				double u = dx * Math.cos(ang) + dy * Math.sin(ang);
				double v = -dx * Math.sin(ang) + dy * Math.cos(ang);
				double f = Math.abs(u) / len + Math.abs(v) / wid;   // losange irrégulier
				if (f > 1.0) {
					continue;
				}
				boolean edge = v < -wid * 0.35 && f > 0.45;
				int[] col = edge ? new int[] {0x50, 0x40, 0x59} : f < 0.5 ? new int[] {0x10, 0x10, 0x15} : new int[] {0x21, 0x1A, 0x2B};
				img.setRGB(x, y, argb(255, col[0], col[1], col[2]));
			}
		}
		save(img, "particle/buso_shard_" + variant + ".png");
	}

	/** Anneau de pression du coup critique : double anneau d'air, intérieur clair, frange sombre, qui s'estompe. */
	static void ring(int frame) throws Exception {
		int n = 32;
		BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		double c = (n - 1) / 2.0;
		double alpha = new double[] {0.9, 0.7, 0.5, 0.28}[frame];
		for (int y = 0; y < n; y++) {
			for (int x = 0; x < n; x++) {
				double r = Math.hypot(x - c, y - c);
				double inner = Math.exp(-Math.pow((r - 12.8) / 1.2, 2));
				double fringe = Math.exp(-Math.pow((r - 14.4) / 1.0, 2));
				double ghost = Math.exp(-Math.pow((r - 9.5) / 1.6, 2)) * 0.35;
				double a = Math.min(1, inner + fringe * 0.7 + ghost) * alpha;
				double k = (inner + ghost) / (inner + ghost + fringe * 0.7 + 1e-6);
				int g = (int) (0x36 + (238 - 0x36) * k);
				img.setRGB(x, y, argb((int) (a * 255), g, (int) (g * 0.97), Math.min(255, g + 6)));
			}
		}
		save(img, "particle/buso_ring_" + frame + ".png");
	}
}
