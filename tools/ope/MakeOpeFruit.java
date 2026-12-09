import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;

/**
 * Icône 64x64 de l'Ope Ope no Mi d'après l'image du fruit envoyée par le joueur (07/12/2026) : coeur rouge framboise
 * couvert de spirales en relief, tige verte épaisse enroulée en spirale à gauche avec une queue vers la droite.
 * Remplace l'icône tirée de MakeOpeArt (tools/fruits/ope_ope_source.png).
 *   java tools/ope/MakeOpeFruit.java src/client/resources/assets/minepiece/textures/item/ope_ope_no_mi.png
 *   java tools/AddOutline.java src/client/resources/assets/minepiece/textures/item/ope_ope_no_mi.png
 * (écrit aussi un aperçu x8 à côté, suffixe _x8 : à supprimer)
 */
public class MakeOpeFruit {
	static final int S = 64;
	// boîte du coeur dans l'image
	static final double X0 = 5.5, X1 = 58.5, Y0 = 13.5, Y1 = 62.2;

	static boolean heart(double px, double py) {
		double x = (px - (X0 + X1) / 2.0) / ((X1 - X0) / 2.0) * 1.139;
		double y = 1.236 - (py - Y0) / (Y1 - Y0) * 2.236;
		double a = x * x + y * y - 1.0;
		return a * a * a - x * x * y * y * y <= 0.0;
	}

	static int rgb(double r, double g, double b) {
		int R = (int) Math.round(Math.max(0, Math.min(255, r)));
		int G = (int) Math.round(Math.max(0, Math.min(255, g)));
		int B = (int) Math.round(Math.max(0, Math.min(255, b)));
		return 0xFF000000 | (R << 16) | (G << 8) | B;
	}

	static double[] mix(double[] a, double[] b, double t) {
		return new double[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
	}

	static double hash(int i) {
		long h = i * 0x9E3779B97F4A7C15L + 0x1234567L;
		h ^= h >>> 31;
		h *= 0xBF58476D1CE4E5B9L;
		h ^= h >>> 29;
		return (h >>> 11) * 0x1.0p-53;
	}

	public static void main(String[] args) throws Exception {
		String out = args[0];
		BufferedImage img = new BufferedImage(S, S, BufferedImage.TYPE_INT_ARGB);

		// ---- masque du coeur (sur-échantillonné, couverture > 1/2)
		boolean[][] m = new boolean[S][S];
		for (int y = 0; y < S; y++) {
			for (int x = 0; x < S; x++) {
				int n = 0;
				for (int sy = 0; sy < 4; sy++) {
					for (int sx = 0; sx < 4; sx++) {
						if (heart(x + (sx + 0.5) / 4.0, y + (sy + 0.5) / 4.0)) {
							n++;
						}
					}
				}
				m[y][x] = n >= 8;
			}
		}
		// distance au bord (chanfrein)
		double[][] d = new double[S][S];
		for (int y = 0; y < S; y++) {
			for (int x = 0; x < S; x++) {
				d[y][x] = m[y][x] ? 999 : 0;
			}
		}
		for (int it = 0; it < 2; it++) {
			for (int y = 0; y < S; y++) {
				for (int x = 0; x < S; x++) {
					relax(d, x, y, -1, 0, 1);
					relax(d, x, y, 0, -1, 1);
					relax(d, x, y, -1, -1, 1.414);
					relax(d, x, y, 1, -1, 1.414);
				}
			}
			for (int y = S - 1; y >= 0; y--) {
				for (int x = S - 1; x >= 0; x--) {
					relax(d, x, y, 1, 0, 1);
					relax(d, x, y, 0, 1, 1);
					relax(d, x, y, 1, 1, 1.414);
					relax(d, x, y, -1, 1, 1.414);
				}
			}
		}

		// ---- centres des spirales : grille en quinconce légèrement décalée, gardée dans le coeur
		List<double[]> c = new ArrayList<>();
		double sp = 10.2;
		int k = 0;
		for (int row = 0; row < 9; row++) {
			double cy = 16.5 + row * sp * 0.87;
			for (int col = -1; col < 8; col++) {
				double cx = 4.0 + col * sp + (row % 2) * sp * 0.5;
				k++;
				double jx = (hash(k * 3) - 0.5) * 2.2, jy = (hash(k * 3 + 1) - 0.5) * 2.2;
				double px = cx + jx, py = cy + jy;
				int ix = (int) px, iy = (int) py;
				if (ix < 0 || iy < 0 || ix >= S || iy >= S || !m[iy][ix] || d[iy][ix] < 2.5) {
					continue;
				}
				c.add(new double[] {px, py, hash(k * 3 + 2) * Math.PI * 2.0});
			}
		}

		double[] base = {226, 42, 88};
		double[] light = {246, 104, 140};
		double[] shine = {252, 176, 198};
		double[] dark = {170, 18, 60};
		double[] deep = {120, 8, 42};

		for (int y = 0; y < S; y++) {
			for (int x = 0; x < S; x++) {
				if (!m[y][x]) {
					continue;
				}
				double px = x + 0.5, py = y + 0.5;
				// cellule : centre le plus proche et le second (frontière = creux entre deux spirales)
				int best = -1;
				double b1 = 1e9, b2 = 1e9;
				for (int i = 0; i < c.size(); i++) {
					double dx = px - c.get(i)[0], dy = py - c.get(i)[1];
					double dd = Math.sqrt(dx * dx + dy * dy);
					if (dd < b1) {
						b2 = b1;
						b1 = dd;
						best = i;
					} else if (dd < b2) {
						b2 = dd;
					}
				}
				double[] cc = c.get(best);
				double dx = px - cc[0], dy = py - cc[1];
				double R = Math.max(2.0, (b1 + b2) / 2.0);    // rayon local de la cellule
				double edge = b2 - b1;                        // 0 sur la frontière
				// bosse : éclairée en haut à gauche
				double nx = dx / R, ny = dy / R;
				double lit = -(nx * 0.62 + ny * 0.78);        // > 0 : face vers la lumière
				double[] col = mix(base, lit > 0 ? light : dark, Math.min(1.0, Math.abs(lit)) * 0.7);
				// spirale gravée : phase le long de r - theta
				double r = b1;
				double th = Math.atan2(dy, dx) + cc[2];
				double turns = 3.3;
				double ph = r / turns - th / (Math.PI * 2.0);
				ph -= Math.floor(ph);
				if (r > 0.7 && r < R * 0.86) {
					if (ph < 0.3) {
						col = mix(col, deep, 0.8);
					} else if (ph < 0.52) {
						col = mix(col, light, 0.5);
					}
				}
				// creux entre spirales
				if (edge < 1.05) {
					col = mix(col, deep, 0.75);
				} else if (edge < 2.0) {
					col = mix(col, dark, 0.3);
				}
				// volume du coeur entier : clair en haut à gauche, sombre en bas à droite et au bord
				double gx = (px - 32) / 27.0, gy = (py - 38) / 25.0;
				double g = -(gx * 0.6 + gy * 0.8);
				if (g > 0) {
					col = mix(col, light, Math.min(0.35, g * 0.3));
				} else {
					col = mix(col, deep, Math.min(0.45, -g * 0.35));
				}
				double e = d[y][x];
				if (e <= 1.0) {
					col = mix(col, deep, 0.7);
				} else if (e <= 2.0) {
					col = mix(col, dark, 0.35);
				}
				// reflets sur les lobes du haut
				double s1 = Math.hypot(px - 19, py - 22), s2 = Math.hypot(px - 40, py - 26);
				if ((s1 < 1.6 || s2 < 1.1) && ph >= 0.3) {
					col = mix(col, shine, 0.65);
				}
				img.setRGB(x, y, rgb(col[0], col[1], col[2]));
			}
		}

		// ---- tige : courbe épaisse (spirale à gauche, queue à droite)
		List<double[]> pts = new ArrayList<>();   // x, y, rayon
		// spirale : du bas-droite, par la gauche et le haut, vers le centre
		double scx = 17.6, scy = 8.0;
		int n = 90;
		for (int i = 0; i <= n; i++) {
			double t = i / (double) n;
			double a = Math.toRadians(80) + t * Math.PI * 2.0 * 1.4;
			double rr = 7.0 - t * 4.9;
			pts.add(0, new double[] {scx + Math.cos(a) * rr, scy + Math.sin(a) * rr, 1.85 - t * 0.5});
		}
		// du départ de la spirale à la jonction, puis la queue
		double[][] tail = {{20.0, 15.0, 1.85}, {24.0, 14.6, 1.9}, {28.0, 13.6, 1.9}, {32.0, 12.4, 1.9}, {36.0, 10.9, 1.85},
				{40.0, 9.4, 1.75}, {44.0, 8.0, 1.6}, {47.5, 7.4, 1.45}, {50.4, 7.9, 1.3}, {52.2, 9.4, 1.15}, {52.8, 11.0, 1.0}};
		for (double[] q : tail) {
			pts.add(q);
		}
		List<double[]> stem = new ArrayList<>();
		stem.add(new double[] {31.6, 12.6, 1.9});
		stem.add(new double[] {31.8, 16.0, 1.95});
		stem.add(new double[] {32.0, 19.5, 2.0});
		stem.add(new double[] {32.0, 22.5, 2.0});

		double[] gBase = {108, 176, 44};
		double[] gLight = {170, 222, 84};
		double[] gDark = {52, 110, 22};
		double[] gDeep = {30, 72, 14};
		for (int pass = 0; pass < 2; pass++) {
			List<double[]> curve = pass == 0 ? stem : pts;
			for (int y = 0; y < 26; y++) {
				for (int x = 0; x < S; x++) {
					double px = x + 0.5, py = y + 0.5;
					double bd = 1e9, side = 0, rad = 1;
					for (int i = 0; i + 1 < curve.size(); i++) {
						double[] a = curve.get(i), b = curve.get(i + 1);
						double vx = b[0] - a[0], vy = b[1] - a[1];
						double l2 = vx * vx + vy * vy;
						double t = l2 < 1e-9 ? 0 : Math.max(0, Math.min(1, ((px - a[0]) * vx + (py - a[1]) * vy) / l2));
						double qx = a[0] + vx * t, qy = a[1] + vy * t;
						double dd = Math.hypot(px - qx, py - qy);
						if (dd < bd) {
							bd = dd;
							rad = a[2] + (b[2] - a[2]) * t;
							double l = Math.sqrt(l2);
							// normale (gauche de la direction) : sert à éclairer le côté haut / gauche
							double nx = -vy / l, ny = vx / l;
							double s = ((px - qx) * nx + (py - qy) * ny);
							double up = -(nx * 0.6 + ny * 0.8);
							side = s * (up >= 0 ? 1 : -1) / Math.max(0.5, rad);
						}
					}
					if (bd > rad) {
						continue;
					}
					double[] col = gBase;
					if (bd > rad - 0.75) {
						col = side > 0 ? mix(gBase, gLight, 0.35) : gDeep;
					} else if (side > 0.25) {
						col = gLight;
					} else if (side < -0.3) {
						col = gDark;
					}
					if (((x * 7 + y * 13) % 5) == 0 && col == gBase) {
						col = mix(gBase, gLight, 0.3);   // grain pixelisé de la tige
					}
					img.setRGB(x, y, rgb(col[0], col[1], col[2]));
				}
			}
		}
		ImageIO.write(img, "png", new File(out));

		// aperçu x8 sur fond gris
		BufferedImage big = new BufferedImage(S * 8, S * 8, BufferedImage.TYPE_INT_RGB);
		for (int y = 0; y < S * 8; y++) {
			for (int x = 0; x < S * 8; x++) {
				int p = img.getRGB(x / 8, y / 8);
				big.setRGB(x, y, (p >>> 24) == 0 ? 0x8A8A8A : p & 0xFFFFFF);
			}
		}
		ImageIO.write(big, "png", new File(out.replace(".png", "_x8.png")));
	}

	static void relax(double[][] d, int x, int y, int ox, int oy, double w) {
		int nx = x + ox, ny = y + oy;
		double v = (nx < 0 || ny < 0 || nx >= S || ny >= S) ? 0 : d[ny][nx];
		if (v + w < d[y][x]) {
			d[y][x] = v + w;
		}
	}
}
