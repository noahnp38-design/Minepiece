import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;

import javax.imageio.ImageIO;

/**
 * Effets du Haki des Rois (touche L maintenue) :
 * - particle/haki_flame_0..5 : langue de flamme sombre de l'aura (cœur presque noir, corps cramoisi, liseré rouge vif),
 *   de plus en plus effilochée d'image en image ;
 * - gui/haki/king_vignette_0..3 : voile d'écran du lanceur (bords noirs et cramoisis, éclairs rouges qui crépitent
 *   depuis les bords, centre transparent) ;
 * - item/fx/haki_crack : fissures du sol sous le lanceur (traits noirs, cœur incandescent rouge, lueur au centre) ;
 * - item/fx/haki_ring_king : onde de choc d'ouverture (front rouge déchiqueté, traîne sombre vers l'intérieur) ;
 * - particle/haki_streak_0..11 : tronçons des éclairs du Roi (cœur noir bordé de rouge vif, ou cœur clair) ;
 * - entity/haki/king_arcs_0..5 : arcs fins sur les bras et les jambes.
 * Usage : java tools/MakeKingFx.java
 */
public class MakeKingFx {
	static final String ROOT = "src/client/resources/assets/minepiece/textures/";

	public static void main(String[] args) throws Exception {
		flames();
		vignettes();
		crack();
		ring();
		streaks();
		arcs();
		System.out.println("Effets du Haki des Rois générés.");
	}

	// ------------------------------------------------------------------ éclair du Roi

	/** Largeur du trait de chaque image de particle/haki_streak (fraction du côté de l'image) : même table dans HakiStreakParticle. */
	static final double[] STREAK_WIDTHS = {0.05, 0.08, 0.12, 0.18, 0.26, 0.38};

	/**
	 * particle/haki_streak_0..11 (128 x 128) : un TRONÇON d'éclair du Roi, trait horizontal qui traverse toute l'image (les
	 * tronçons se raccordent bout à bout ; la particule est orientée le long de l'éclair, face à la caméra). 6 largeurs
	 * (STREAK_WIDTHS) en 2 familles :
	 * - 0..5 : cœur NOIR, liseré blanc rosé, bord rouge vif, lueur rouge autour (éclairs noirs bordés de rouge de l'anime) ;
	 * - 6..11 : cœur blanc rosé, bord rouge vif, lueur (étincelles et brindilles).
	 */
	static void streaks() throws Exception {
		int n = 128;
		for (int fam = 0; fam < 2; fam++) {
			for (int i = 0; i < STREAK_WIDTHS.length; i++) {
				BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
				double h0 = STREAK_WIDTHS[i] * n / 2.0;          // demi-largeur du trait (pixels)
				double glow = Math.max(5.0, h0 * 1.25);          // largeur de la lueur de chaque côté
				for (int x = 0; x < n; x++) {
					// bord irrégulier ; le trait serpente un peu, sauf aux deux bouts (raccord avec les tronçons voisins)
					double h = h0 * (0.86 + 0.28 * noise(x * 0.15, i * 3.1 + fam * 7.0, 40));
					double c = (n - 1) / 2.0 + (noise(x * 0.10, 7.7 + i, 60 + fam) - 0.5) * h0 * 0.7 * Math.sin(Math.PI * x / (n - 1.0));
					for (int y = 0; y < n; y++) {
						double d = Math.abs(y - c);
						if (d <= h) {
							double k = d / h;
							int rgb;
							if (fam == 0) {
								rgb = k < 0.44 ? 0x0C0006 : k < 0.66 ? 0xFFD6DE : k < 0.90 ? 0xFF243A : 0xE2122C;
							} else {
								rgb = k < 0.50 ? 0xFFE8EC : k < 0.88 ? 0xFF2A40 : 0xE2122C;
							}
							img.setRGB(x, y, 0xFF000000 | rgb);
						} else if (d <= h + glow) {
							double a = 0.62 * Math.pow(1.0 - (d - h) / glow, 1.6);
							if (a >= 0.1) {
								img.setRGB(x, y, argb(a, 255, 44, 66));
							}
						}
					}
				}
				ImageIO.write(img, "png", new File(ROOT + "particle/haki_streak_" + (fam * STREAK_WIDTHS.length + i) + ".png"));
			}
		}
	}

	static int argb(double a, int r, int g, int b) {
		int ai = (int) Math.round(Math.max(0, Math.min(1, a)) * 255);
		return (ai << 24) | (r << 16) | (g << 8) | b;
	}

	static double clamp(double v) {
		return Math.max(0, Math.min(1, v));
	}

	static double smooth(double a, double b, double x) {
		double t = clamp((x - a) / (b - a));
		return t * t * (3 - 2 * t);
	}

	/** Bruit de valeur lissé, périodique sur "period" cellules. */
	static double noise(double x, double y, int seed) {
		int xi = (int) Math.floor(x), yi = (int) Math.floor(y);
		double fx = x - xi, fy = y - yi;
		fx = fx * fx * (3 - 2 * fx);
		fy = fy * fy * (3 - 2 * fy);
		double a = hash(xi, yi, seed), b = hash(xi + 1, yi, seed), c = hash(xi, yi + 1, seed), d = hash(xi + 1, yi + 1, seed);
		return a + (b - a) * fx + (c - a) * fy + (a - b - c + d) * fx * fy;
	}

	static double hash(int x, int y, int seed) {
		int h = x * 374761393 + y * 668265263 + seed * 1274126177;
		h = (h ^ (h >>> 13)) * 1274126177;
		h ^= h >>> 16;
		return (h & 0xFFFF) / 65535.0;
	}

	// ------------------------------------------------------------------ flammes de l'aura

	static void flames() throws Exception {
		int n = 32;
		for (int f = 0; f < 6; f++) {
			BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
			double age = f / 5.0;
			for (int y = 0; y < n; y++) {
				for (int x = 0; x < n; x++) {
					double v = (n - 1 - y) / (double) (n - 1);              // 0 en bas, 1 en haut
					double u = (x - (n - 1) / 2.0) / (n / 2.0);             // -1..1
					// la flamme ondule, de plus en plus vers la pointe
					double uu = u - 0.22 * Math.sin(v * 5.2 + f * 1.1) * v - 0.10 * Math.sin(v * 11.0 - f * 1.7) * v;
					// demi-largeur : ventre au premier tiers, pointe effilée ; elle s'amincit en vieillissant
					double belly = Math.pow(Math.sin(Math.PI * Math.pow(clamp(v * 1.02 + 0.03), 0.62)), 1.25);
					double hw = (0.56 - 0.20 * age) * belly;
					if (hw <= 0.02) {
						continue;
					}
					double d = Math.abs(uu) / hw;
					if (d >= 1.0) {
						continue;
					}
					// effilochage : des trous apparaissent avec l'âge, d'abord vers la pointe
					double hole = noise(x * 0.36, y * 0.30 + f * 2.3, 11 + f);
					if (hole < age * (0.30 + 0.55 * v) - 0.04) {
						continue;
					}
					double a;
					int r, g, b;
					if (d > 0.74) {            // liseré rouge vif
						a = 0.92 * (1.0 - smooth(0.74, 1.0, d) * 0.45);
						r = 255;
						g = 38 + (int) (40 * hole);
						b = 52;
					} else if (d > 0.42) {     // corps cramoisi
						a = 0.74;
						double k = (d - 0.42) / 0.32;
						r = (int) (96 + 96 * k);
						g = (int) (6 + 12 * k);
						b = (int) (20 + 16 * k);
					} else {                   // cœur presque noir, translucide : le corps du joueur reste visible à travers
						a = 0.58;
						r = 26 + (int) (22 * hole);
						g = 3;
						b = 10;
					}
					a *= 1.0 - 0.35 * age;
					a *= smooth(0.0, 0.10, v);   // le pied de la flamme se fond
					img.setRGB(x, y, argb(a, r, g, b));
				}
			}
			ImageIO.write(img, "png", new File(ROOT + "particle/haki_flame_" + f + ".png"));
		}
	}

	// ------------------------------------------------------------------ voile d'écran

	static void vignettes() throws Exception {
		int n = 256;
		for (int f = 0; f < 4; f++) {
			double[][] ar = new double[n][n];   // alpha
			int[][] col = new int[n][n];
			for (int y = 0; y < n; y++) {
				for (int x = 0; x < n; x++) {
					double dx = (x - 127.5) / 127.5, dy = (y - 127.5) / 127.5;
					double rr = Math.sqrt(dx * dx + dy * dy);
					// bord irrégulier (volutes sombres)
					double wob = (noise(x * 0.035, y * 0.035, 5) - 0.5) * 0.22 + (noise(x * 0.09, y * 0.09, 9 + f) - 0.5) * 0.08;
					double e = smooth(0.62, 1.30, rr + wob);
					double a = Math.pow(e, 1.05) * 0.94;
					// cramoisi au bord intérieur du voile, noir vers l'extérieur
					double k = smooth(0.12, 0.85, e);
					int r = (int) (176 - 164 * k);
					int g = (int) (6 - 6 * k);
					int b = (int) (30 - 24 * k);
					ar[y][x] = a;
					col[y][x] = (r << 16) | (g << 8) | b;
				}
			}
			// éclairs rouges qui partent des bords vers le centre
			Random rnd = new Random(4200 + f * 97);
			int bolts = 9;
			for (int i = 0; i < bolts; i++) {
				double ang = (i + rnd.nextDouble() * 0.8) / bolts * Math.PI * 2 + f * 0.37;
				// départ juste hors du cadre, dans la direction "ang" ; l'éclair ne mord que sur le bord de l'écran
				double edge = 127.5 / Math.max(Math.abs(Math.cos(ang)), Math.abs(Math.sin(ang)));
				double sx = 127.5 + Math.cos(ang) * (edge + 5), sy = 127.5 + Math.sin(ang) * (edge + 5);
				double len = 20 + rnd.nextDouble() * 22;
				strike(ar, col, rnd, sx, sy, ang + Math.PI, len, 1.5, n);
			}
			BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
			for (int y = 0; y < n; y++) {
				for (int x = 0; x < n; x++) {
					int c = col[y][x];
					img.setRGB(x, y, argb(ar[y][x], (c >> 16) & 255, (c >> 8) & 255, c & 255));
				}
			}
			ImageIO.write(img, "png", new File(ROOT + "gui/haki/king_vignette_" + f + ".png"));
		}
	}

	/** Éclair en marche aléatoire (cœur clair, gaine rouge), qui s'amincit et se ramifie. */
	static void strike(double[][] ar, int[][] col, Random rnd, double x, double y, double ang, double len, double width, int n) {
		double step = 3.0;
		int steps = (int) (len / step);
		double dir = ang;
		for (int s = 0; s < steps; s++) {
			double t = s / (double) steps;
			if (s % 3 == 0) {
				dir = ang + (rnd.nextDouble() - 0.5) * 1.5;
			}
			double nx = x + Math.cos(dir) * step, ny = y + Math.sin(dir) * step;
			double w = width * (1.0 - t * 0.75);
			for (int k = 0; k <= 6; k++) {
				double px = x + (nx - x) * k / 6.0, py = y + (ny - y) * k / 6.0;
				stamp(ar, col, px, py, w, 1.0 - t * 0.55, n);
			}
			if (width > 1.2 && rnd.nextDouble() < 0.16) {
				strike(ar, col, rnd, nx, ny, dir + (rnd.nextBoolean() ? 0.8 : -0.8), len * (1 - t) * 0.5, width * 0.55, n);
			}
			x = nx;
			y = ny;
		}
	}

	static void stamp(double[][] ar, int[][] col, double px, double py, double w, double strength, int n) {
		int r = (int) Math.ceil(w + 2.5);
		for (int yy = (int) py - r; yy <= (int) py + r; yy++) {
			for (int xx = (int) px - r; xx <= (int) px + r; xx++) {
				if (xx < 0 || yy < 0 || xx >= n || yy >= n) {
					continue;
				}
				double d = Math.hypot(xx - px, yy - py);
				if (d < w * 0.40) {            // cœur rouge clair
					ar[yy][xx] = Math.max(ar[yy][xx], 0.90 * strength);
					col[yy][xx] = (255 << 16) | (104 << 8) | 110;
				} else if (d < w) {            // gaine rouge
					double a = 0.82 * strength;
					if (a > ar[yy][xx] || ((col[yy][xx] >> 8) & 255) < 100) {
						if (((col[yy][xx] >> 8) & 255) < 100) {
							col[yy][xx] = (214 << 16) | (18 << 8) | 38;
						}
						ar[yy][xx] = Math.max(ar[yy][xx], a);
					}
				} else if (d < w + 2.5) {      // lueur
					double a = 0.26 * strength * (1.0 - (d - w) / 2.5);
					if (((col[yy][xx] >> 8) & 255) < 20 && ((col[yy][xx] >> 16) & 255) < 200) {
						int cr = (col[yy][xx] >> 16) & 255;
						col[yy][xx] = (Math.min(255, cr + (int) (150 * a)) << 16) | (col[yy][xx] & 0xFFFF);
					}
					ar[yy][xx] = Math.max(ar[yy][xx], Math.min(1.0, ar[yy][xx] + a * 0.5));
				}
			}
		}
	}

	// ------------------------------------------------------------------ fissures du sol

	static void crack() throws Exception {
		int n = 128;
		double[][] core = new double[n][n];    // trait de la fissure (0..1)
		Random rnd = new Random(77);
		int main = 11;
		for (int i = 0; i < main; i++) {
			double ang = (i + (rnd.nextDouble() - 0.5) * 0.7) / main * Math.PI * 2;
			crackLine(core, rnd, 64 + Math.cos(ang) * 3, 64 + Math.sin(ang) * 3, ang, 34 + rnd.nextDouble() * 24, 2.3, n);
		}
		BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < n; y++) {
			for (int x = 0; x < n; x++) {
				double r = Math.hypot(x - 63.5, y - 63.5) / 64.0;
				// distance au trait le plus proche (dans un petit voisinage) pour la lueur
				double glow = 0;
				for (int yy = -3; yy <= 3; yy++) {
					for (int xx = -3; xx <= 3; xx++) {
						int px = x + xx, py = y + yy;
						if (px < 0 || py < 0 || px >= n || py >= n || core[py][px] <= 0) {
							continue;
						}
						glow = Math.max(glow, core[py][px] * (1.0 - Math.hypot(xx, yy) / 4.2));
					}
				}
				double c = core[y][x];
				double fade = 1.0 - smooth(0.55, 1.0, r);
				double a;
				int rr, gg, bb;
				if (c > 0.66) {                // cœur incandescent
					a = 1.0;
					rr = 255;
					gg = 28 + (int) (70 * (1 - smooth(0.0, 0.35, r)));
					bb = 52;
				} else if (c > 0) {            // lèvres noires de la fissure
					a = 0.95;
					rr = 14;
					gg = 0;
					bb = 4;
				} else {
					// sol brûlé + lueur rouge près des fissures et au centre
					double scorch = (1.0 - smooth(0.0, 0.42, r)) * 0.55;
					double heat = Math.max(glow * 0.8, (1.0 - smooth(0.0, 0.30, r)) * 0.5);
					a = Math.max(scorch, heat * 0.85);
					rr = (int) (20 + 215 * clamp(heat * 1.3));
					gg = (int) (10 * heat);
					bb = (int) (6 + 30 * heat);
				}
				img.setRGB(x, y, argb(a * fade, rr, gg, bb));
			}
		}
		ImageIO.write(img, "png", new File(ROOT + "item/fx/haki_crack.png"));
	}

	static void crackLine(double[][] core, Random rnd, double x, double y, double ang, double len, double width, int n) {
		double dir = ang;
		int steps = (int) (len / 2.0);
		for (int s = 0; s < steps; s++) {
			double t = s / (double) steps;
			if (s % 2 == 0) {
				dir = ang + (rnd.nextDouble() - 0.5) * 1.3;
			}
			double nx = x + Math.cos(dir) * 2.0, ny = y + Math.sin(dir) * 2.0;
			double w = Math.max(0.6, width * (1.0 - t * 0.8));
			for (int k = 0; k <= 4; k++) {
				double px = x + (nx - x) * k / 4.0, py = y + (ny - y) * k / 4.0;
				int r = (int) Math.ceil(w);
				for (int yy = (int) py - r; yy <= (int) py + r; yy++) {
					for (int xx = (int) px - r; xx <= (int) px + r; xx++) {
						if (xx < 0 || yy < 0 || xx >= n || yy >= n) {
							continue;
						}
						double d = Math.hypot(xx - px, yy - py);
						if (d <= w) {
							// centre du trait = 1 (incandescent), bord = lèvre noire
							core[yy][xx] = Math.max(core[yy][xx], d < w * 0.42 && w > 1.0 ? 1.0 : 0.5);
						}
					}
				}
			}
			if (width > 1.1 && rnd.nextDouble() < 0.20) {
				crackLine(core, rnd, nx, ny, dir + (rnd.nextBoolean() ? 0.9 : -0.9), len * (1 - t) * 0.55, width * 0.6, n);
			}
			x = nx;
			y = ny;
		}
	}

	// ------------------------------------------------------------------ onde de choc

	static void ring() throws Exception {
		int n = 128;
		BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < n; y++) {
			for (int x = 0; x < n; x++) {
				double dx = x - 63.5, dy = y - 63.5;
				double r = Math.hypot(dx, dy) / 64.0;                 // 0 au centre, 1 au bord
				double ang = Math.atan2(dy, dx);
				// front déchiqueté : le rayon du front varie avec l'angle (dents d'éclair)
				double tooth = (noise((ang + Math.PI) * 9.0, 0.5, 21) - 0.5) * 0.085 + (noise((ang + Math.PI) * 23.0, 3.5, 22) - 0.5) * 0.04;
				double front = 0.86 + tooth;
				double d = r - front;                                  // > 0 : devant le front
				double a;
				int rr, gg, bb;
				if (d > 0.035) {
					continue;
				} else if (d > 0.0) {            // lueur devant le front
					a = 0.55 * (1.0 - d / 0.035);
					rr = 255;
					gg = 60;
					bb = 80;
				} else if (d > -0.035) {         // front rouge vif
					a = 1.0;
					rr = 255;
					gg = (int) (40 + 140 * (1.0 + d / 0.035) * 0.6);
					bb = 60;
				} else if (d > -0.085) {         // liseré noir derrière le front
					a = 0.92;
					rr = 18;
					gg = 0;
					bb = 6;
				} else {                        // traîne sombre et cramoisie qui se dissipe vers l'intérieur
					double k = clamp((-d - 0.085) / 0.42);
					double streak = noise((ang + Math.PI) * 14.0, r * 9.0, 31);
					a = (1.0 - k) * (0.30 + 0.45 * streak) * (1.0 - k * 0.4);
					rr = (int) (70 + 80 * streak * (1 - k));
					gg = 2;
					bb = (int) (14 + 16 * streak);
				}
				img.setRGB(x, y, argb(a, rr, gg, bb));
			}
		}
		ImageIO.write(img, "png", new File(ROOT + "item/fx/haki_ring_king.png"));
	}

	// ------------------------------------------------------------------ arcs sur les membres

	/**
	 * entity/haki/king_arcs_0..5 (256 x 256, même découpage que le skin 64 x 64 du joueur, 4 fois plus fin) : arcs noirs
	 * et rouges très fins qui courent le long des bras et des jambes (coque HakiArmModel), différents à chaque image.
	 */
	static void arcs() throws Exception {
		int[][] limbs = {{40, 16}, {32, 48}, {0, 16}, {16, 48}};   // bras droit, bras gauche, jambe droite, jambe gauche
		for (int f = 0; f < 6; f++) {
			BufferedImage img = new BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB);
			Random rnd = new Random(900 + f * 53);
			for (int[] limb : limbs) {
				// bande des 4 faces latérales : 16 x 12 pixels de skin à partir de (u, v + 4)
				int x0 = limb[0] * 4, y0 = (limb[1] + 4) * 4, w = 64, h = 48;
				int count = 6 + rnd.nextInt(3);
				for (int i = 0; i < count; i++) {
					arc(img, rnd, x0, y0, w, h, rnd.nextInt(w), rnd.nextInt(h - 14), 16 + rnd.nextInt(30), true);
				}
			}
			ImageIO.write(img, "png", new File(ROOT + "entity/haki/king_arcs_" + f + ".png"));
		}
	}

	/** Un arc qui descend le long du membre en zigzag (il fait le tour du membre : x boucle dans la bande). */
	static void arc(BufferedImage img, Random rnd, int x0, int y0, int w, int h, double x, double y, int len, boolean fork) {
		double dx = 0;
		for (int s = 0; s < len && y < h; s++) {
			if (s % 3 == 0) {
				dx = (rnd.nextDouble() - 0.5) * 3.2;
			}
			x += dx;
			y += 1;
			int cx = Math.floorMod((int) Math.round(x), w), cy = (int) y;
			for (int k = -1; k <= 1; k++) {
				int px = x0 + Math.floorMod(cx + k, w), py = y0 + cy;
				if (py < y0 || py >= y0 + h) {
					continue;
				}
				int cur = img.getRGB(px, py);
				if (k == 0) {
					img.setRGB(px, py, 0xFF12020A);           // cœur noir
				} else if ((cur >>> 24) == 0) {
					img.setRGB(px, py, rnd.nextInt(6) == 0 ? 0xFFFF8090 : 0xFFF21E32);   // gaine rouge, éclats rosés
				}
			}
			if (fork && s > 4 && rnd.nextInt(14) == 0) {
				arc(img, rnd, x0, y0, w, h, x, y, 6 + rnd.nextInt(10), false);
			}
		}
	}
}
