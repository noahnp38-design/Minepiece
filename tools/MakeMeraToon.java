import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Atlas « toon » du Mera Mera no Mi (refonte visuelle, style animé comme les autres fruits) : aplats de couleur nets,
 * bords francs, aucun flou photo. Tout est dessiné ici, pixel par pixel (sur-échantillonnage 4 x 4 pour des bords lisses) :
 *  - 8 images de flamme animée (cœur blanc-jaune, jaune, orange, rouge, liseré rouge sombre ; langues secondaires) ;
 *  - 4 bouffées « cel » en niveaux de gris (teintées par la couleur des sommets : feu jaune, orange, rouge, fumée) ;
 *  - étincelle (traînée), anneau d'onde de choc découpé, étoile d'éclat, trace brûlée au sol, spirale de l'Entei ;
 *  - rampes d'ombrage (une couleur par bande : u = luminosité) pour les volumes 3D (poing, soleil) et leur contour.
 * Positions dans l'atlas : voir client/mera/MeraToon (constantes en fractions de la taille).
 *
 *   java tools/MakeMeraToon.java src/client/resources/assets/minepiece/textures/fx/mera/toon.png
 */
public class MakeMeraToon {
	static final int N = 2048;
	static final int SS = 4;
	static final int[] px = new int[N * N];

	interface Shader {
		/** Couleur ARGB au point (u, v) de la case (0..1), alpha 0 = vide. */
		int at(double u, double v);
	}

	public static void main(String[] a) throws Exception {
		File out = new File(a.length > 0 ? a[0] : "toon.png");
		for (int f = 0; f < 8; f++) {
			final int ff = f;
			cell(f * 256, 0, 256, 512, (u, v) -> flame(u, v, ff));
		}
		for (int i = 0; i < 4; i++) {
			final int ii = i;
			cell(i * 512, 512, 512, 512, (u, v) -> puffSoft(u, v, ii));
		}
		cell(0, 1024, 512, 128, MakeMeraToon::spark);
		cell(512, 1024, 1024, 128, MakeMeraToon::ringSoft);
		rampsSoft(1536, 1024, 512, 256);
		cell(0, 1280, 512, 512, MakeMeraToon::scorchSoft);
		cell(512, 1280, 768, 768, MakeMeraToon::spiralSoft);
		cell(1280, 1280, 512, 512, MakeMeraToon::starSoft);
		// flammes sombres et nerveuses (Entei) : 8 images de 128 x 256, 4 en bas à gauche, 4 en bas à droite de l.étoile
		for (int f = 0; f < 8; f++) {
			final int ff = f;
			int x = f < 4 ? f * 128 : 1280 + (f - 4) * 128;
			cell(x, 1792, 128, 256, (u, v) -> flameDark(u, v, ff));
		}
		// fissures rougeoyantes au sol (tornade, Entei)
		cell(1792, 1280, 256, 256, MakeMeraToon::cracks);
		BufferedImage img = new BufferedImage(N, N, BufferedImage.TYPE_INT_ARGB);
		img.setRGB(0, 0, N, N, px, 0, N);
		ImageIO.write(img, "png", out);
		System.out.println("atlas toon du Mera écrit : " + out);
	}

	// ------------------------------------------------------------------ peinture

	static void cell(int x0, int y0, int w, int h, Shader s) {
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				double ar = 0, rr = 0, gg = 0, bb = 0;
				for (int sy = 0; sy < SS; sy++) {
					for (int sx = 0; sx < SS; sx++) {
						double u = (x + (sx + 0.5) / SS) / w, v = (y + (sy + 0.5) / SS) / h;
						int c = s.at(u, v);
						double al = (c >>> 24) / 255.0;
						ar += al;
						rr += (c >> 16 & 255) * al;
						gg += (c >> 8 & 255) * al;
						bb += (c & 255) * al;
					}
				}
				int n = SS * SS;
				int argb = 0;
				if (ar > 1e-6) {
					argb = (int) Math.round(ar / n * 255) << 24 | (int) Math.round(rr / ar) << 16 | (int) Math.round(gg / ar) << 8 | (int) Math.round(bb / ar);
				}
				px[(y0 + y) * N + x0 + x] = argb;
			}
		}
	}

	static int c(int rgb) {
		return 0xFF000000 | rgb;
	}

	static double clamp(double x, double lo, double hi) {
		return Math.max(lo, Math.min(hi, x));
	}

	// ------------------------------------------------------------------ flamme (base en bas, pointe en haut)

	/** Demi-largeur du corps de la flamme à la hauteur y (0 = base, 1 = pointe). */
	static double width(double y, double phase) {
		if (y < 0 || y > 1) return -1;
		double w;
		double b = 0.2;
		if (y < b) {
			double k = (b - y) / b;
			w = Math.sqrt(Math.max(0, 1 - k * k));
		} else {
			double k = (y - b) / (1 - b);
			w = Math.pow(1 - k, 1.05) * (1 + 0.18 * Math.sin(k * Math.PI));
		}
		return 0.86 * w * (1 + 0.07 * Math.sin(y * 13 + phase * 2));
	}

	static double center(double y, double phase) {
		return 0.17 * Math.sin(y * 4.2 + phase) * Math.pow(Math.max(0, y), 1.3);
	}

	/** Langue secondaire (goutte de la base (bx, by) à la pointe (tx, ty)), de demi-largeur r à la base. */
	static boolean tongue(double x, double y, double bx, double by, double tx, double ty, double r) {
		double dx = tx - bx, dy = ty - by;
		double len2 = dx * dx + dy * dy;
		double s = ((x - bx) * dx + (y - by) * dy) / len2;
		if (s < -0.25 || s > 1) return false;
		double px = bx + dx * s, py = by + dy * s;
		double d = Math.hypot(x - px, y - py);
		double w = s < 0 ? r * Math.sqrt(Math.max(0, 1 - (s / 0.25) * (s / 0.25))) : r * Math.pow(1 - s, 0.9);
		return d < w;
	}

	/** Le point est-il dans la flamme réduite (bande intérieure) : largeur x sw, hauteur x sh, depuis la base. */
	static boolean inFlame(double x, double y, double phase, double sw, double sh, boolean sides, double grow) {
		double yy = (y + grow) / (sh + grow * 2);
		double w = width(yy, phase);
		if (w > 0 && Math.abs(x - center(y, phase)) < w * sw + grow) return true;
		if (!sides) return false;
		double p = phase;
		double g = grow;
		// deux langues secondaires qui s'arrachent du corps (elles bougent d'une image à l'autre)
		if (tongue(x, y, -0.32, 0.36 + 0.04 * Math.sin(p), -0.62 - 0.08 * Math.sin(p * 1.3), 0.72 + 0.08 * Math.cos(p), 0.2 * sw + g)) return true;
		if (tongue(x, y, 0.3, 0.46 + 0.04 * Math.cos(p), 0.58 + 0.08 * Math.cos(p * 0.7), 0.84 + 0.07 * Math.sin(p * 1.6), 0.17 * sw + g)) return true;
		// petite flammèche détachée au-dessus
		double fy = 0.9 + 0.05 * Math.sin(p * 2), fx = 0.22 * Math.sin(p + 1);
		return sides && sw > 0.95 && tongue(x, y, fx, fy - 0.02, fx + 0.04 * Math.sin(p), Math.min(0.995, fy + 0.09), 0.035 + g);
	}

	static int flame(double u, double v, int frame) {
		double phase = frame * Math.PI * 2 / 8;
		double x = (u - 0.5) * 2.0 / 0.98;
		double y = (1.0 - v) * 1.04 - 0.02;   // base en bas de la case
		if (inFlame(x, y, phase, 0.32, 0.44, false, 0)) return c(0xFFFBE6);
		if (inFlame(x, y, phase, 0.56, 0.68, false, 0)) return c(0xFFDC4A);
		if (inFlame(x, y, phase, 0.8, 0.87, true, -0.045)) return c(0xFF9C2A);
		if (inFlame(x, y, phase, 1.0, 1.0, true, -0.022)) return c(0xF2541E);
		if (inFlame(x, y, phase, 1.0, 1.0, true, 0.0)) return c(0xC8340F);
		return 0;
	}

	// ------------------------------------------------------------------ flamme sombre et nerveuse (Entei)

	static double widthDark(double y, double p) {
		if (y < 0 || y > 1) return -1;
		double b = 0.16;
		double w;
		if (y < b) {
			double k = (b - y) / b;
			w = Math.sqrt(Math.max(0, 1 - k * k));
		} else {
			double k = (y - b) / (1 - b);
			w = Math.pow(1 - k, 1.35) * (1 + 0.25 * Math.sin(k * Math.PI));
		}
		// bords en dents de scie : une flamme qui claque
		double saw = (y * 7 + p * 0.5) % 1.0;
		return 0.8 * w * (1 + 0.16 * (saw - 0.5));
	}

	static double centerDark(double y, double p) {
		return 0.22 * Math.sin(y * 5 + p) * Math.pow(Math.max(0, y), 1.2);
	}

	static boolean inDark(double x, double y, double p, double sw, double sh, boolean sides, double g) {
		double yy = (y + g) / (sh + g * 2);
		double w = widthDark(yy, p);
		if (w > 0 && Math.abs(x - centerDark(y, p)) < w * sw + g) return true;
		if (!sides) return false;
		if (tongue(x, y, -0.28, 0.3 + 0.05 * Math.sin(p), -0.7 - 0.1 * Math.sin(p * 1.3), 0.66 + 0.1 * Math.cos(p), 0.17 * sw + g)) return true;
		if (tongue(x, y, 0.26, 0.38 + 0.04 * Math.cos(p), 0.72 + 0.08 * Math.cos(p * 0.7), 0.78 + 0.08 * Math.sin(p * 1.6), 0.15 * sw + g)) return true;
		return tongue(x, y, -0.1, 0.6, -0.38 + 0.08 * Math.sin(p * 2), 0.97, 0.09 * sw + g);
	}

	static int flameDark(double u, double v, int frame) {
		double p = frame * Math.PI * 2 / 8 + 0.7;
		double x = (u - 0.5) * 2.0 / 0.98;
		double y = (1.0 - v) * 1.04 - 0.02;
		if (inDark(x, y, p, 0.26, 0.32, false, 0)) return c(0xFFF0B0);
		if (inDark(x, y, p, 0.46, 0.52, false, 0)) return c(0xFFC23A);
		if (inDark(x, y, p, 0.72, 0.78, true, -0.05)) return c(0xFF7418);
		if (inDark(x, y, p, 1.0, 1.0, true, -0.03)) return c(0xD8300C);
		if (inDark(x, y, p, 1.0, 1.0, true, 0.0)) return c(0x3A0704);
		return 0;
	}

	/** Fissures rougeoyantes douces (transparent ailleurs) : fines veines de lave au cœur clair, halo flou autour. */
	static int cracks(double u, double v) {
		double x = (u - 0.5) * 2, y = (v - 0.5) * 2;
		double r = Math.hypot(x, y), a = Math.atan2(y, x);
		if (r > 0.97 || r < 0.08) return 0;
		double radial = Math.abs(Math.sin(a * 7 + Math.sin(r * 11) * 0.7 + Math.sin(a * 3) * 0.4)) * r / 7.0;
		double ring1 = Math.abs(r - 0.45 - 0.03 * Math.sin(a * 9));
		double ring2 = Math.abs(r - 0.76 - 0.04 * Math.sin(a * 13 + 1));
		boolean ringOk = Math.sin(a * 5 + 1) > -0.2;
		double d = Math.min(radial, Math.min(ringOk ? ring1 : 9, ringOk ? ring2 : 9));
		double w = 0.006 + 0.006 * (1 - r);
		double core = Math.exp(-(d / w) * (d / w));
		double halo = Math.exp(-(d / (w * 4)) * (d / (w * 4))) * 0.45;
		double al = clamp(core + halo, 0, 1) * smooth(0.97, 0.8, r) * smooth(0.08, 0.2, r);
		if (al <= 0.004) return 0;
		int col = lerpC(0xFFD070, 0xD8401A, smooth(0.2, 1.0, 1 - core));
		return argbD(al, col);
	}

	// ------------------------------------------------------------------ bouffée cel (gris : teintée par les sommets)

	static final double[][][] PUFFS = {
			{{0.5, 0.55, 0.3}, {0.3, 0.6, 0.2}, {0.7, 0.6, 0.21}, {0.42, 0.35, 0.2}, {0.62, 0.36, 0.18}, {0.5, 0.75, 0.17}},
			{{0.5, 0.5, 0.33}, {0.26, 0.48, 0.17}, {0.74, 0.52, 0.18}, {0.52, 0.27, 0.19}, {0.36, 0.72, 0.16}, {0.68, 0.74, 0.14}},
			{{0.48, 0.52, 0.28}, {0.7, 0.42, 0.22}, {0.3, 0.38, 0.19}, {0.62, 0.72, 0.2}, {0.3, 0.68, 0.17}},
			{{0.52, 0.5, 0.3}, {0.3, 0.56, 0.22}, {0.72, 0.62, 0.19}, {0.56, 0.28, 0.2}, {0.4, 0.76, 0.15}, {0.78, 0.36, 0.13}},
	};

	static int puff(double u, double v, int variant) {
		double best = -1, nx = 0, ny = 0, nz = 0, edge = 1e9;
		for (double[] b : PUFFS[variant]) {
			double dx = (u - b[0]) / b[2], dy = (v - b[1]) / b[2];
			double d2 = dx * dx + dy * dy;
			double inside = 1 - Math.sqrt(d2);
			if (d2 < 1) {
				double h = Math.sqrt(1 - d2) * b[2];
				if (h > best) {
					best = h;
					nx = dx;
					ny = dy;
					nz = Math.sqrt(1 - d2);
				}
			}
			edge = Math.min(edge, -inside * b[2]);
		}
		if (best < 0) return 0;
		// lumière en haut à gauche (v vers le bas dans l'image)
		double lx = -0.45, ly = -0.6, lz = 0.66;
		double l = nx * lx + ny * ly + nz * lz;
		double dist = 1e9;
		for (double[] b : PUFFS[variant]) {
			double d = Math.hypot(u - b[0], v - b[1]) - b[2];
			dist = Math.min(dist, d);
		}
		if (dist > -0.018) return c(0x8C8C8C);   // contour
		if (l > 0.72) return c(0xFFFFFF);
		if (l > 0.3) return c(0xE6E6E6);
		return c(0xBDBDBD);
	}

	// ------------------------------------------------------------------ étincelle, anneau, étoile

	static int spark(double u, double v) {
		double h = 0.5 * Math.pow(Math.min(u / 0.82, 1), 0.6) * (u > 0.82 ? (1 - u) / 0.18 : 1);
		double d = Math.abs(v - 0.5);
		if (d > h) return 0;
		return d < h * 0.45 ? c(0xFFFFFF) : c(0xFFE07A);
	}

	static int ring(double u, double v) {
		double seg = (u * 6) % 1.0;
		if (seg > 0.93) return 0;
		double jag = 0.07 * Math.abs(Math.sin(u * Math.PI * 30)) + 0.04 * Math.sin(u * Math.PI * 12);
		double inner = 0.3 + 0.08 * Math.sin(seg * Math.PI);
		double outer = 0.86 - jag;
		if (v < inner || v > outer) return 0;
		double k = (v - inner) / (outer - inner);
		if (k < 0.35) return c(0xFFFFFF);
		if (k < 0.75) return c(0xFFE68A);
		return c(0xFFA238);
	}

	static int star(double u, double v) {
		double x = u - 0.5, y = v - 0.5;
		double r = Math.hypot(x, y) * 2, a = Math.atan2(y, x);
		double spikes = 0.42 + 0.5 * Math.pow(Math.abs(Math.cos(a * 4)), 6) + 0.12 * Math.pow(Math.abs(Math.cos(a * 4 + Math.PI / 4)), 8);
		if (r > spikes) return 0;
		double k = r / spikes;
		if (k < 0.42) return c(0xFFFFFF);
		if (k < 0.7) return c(0xFFE47A);
		if (k < 0.9) return c(0xFF9A2A);
		return c(0xD8401A);
	}

	// ------------------------------------------------------------------ trace brûlée, spirale

	static double noise(double x, double y) {
		return Math.sin(x * 12.9898 + y * 78.233) * 0.5 + Math.sin(x * 4.1 - y * 6.3) * 0.3 + Math.sin(x * 23.7 + y * 17.1) * 0.2;
	}

	static int scorch(double u, double v) {
		double x = (u - 0.5) * 2, y = (v - 0.5) * 2;
		double r = Math.hypot(x, y), a = Math.atan2(y, x);
		double edge = 0.82 + 0.08 * Math.sin(a * 7) + 0.05 * Math.sin(a * 13 + 1) + 0.04 * Math.sin(a * 23);
		if (r > edge) return 0;
		double k = r / edge;
		// fissures rougeoyantes : rayons ondulés
		double crack = Math.abs(Math.sin(a * 5 + Math.sin(r * 9) * 0.6));
		if (crack < 0.06 && k > 0.2 && k < 0.85) return c(0xFF7A1A);
		if (crack < 0.11 && k > 0.2 && k < 0.85) return c(0xB8340E);
		if (k < 0.55) return 0xEE140E0C;
		if (k < 0.85) return 0xCC2A1E18;
		return 0x88352820;
	}

	static int spiral(double u, double v) {
		double x = (u - 0.5) * 2, y = (v - 0.5) * 2;
		double r = Math.hypot(x, y), a = Math.atan2(y, x);
		if (r > 1 || r < 0.06) return 0;
		// 3 bras : le motif tourne en s'éloignant du centre
		double t = ((a / (Math.PI * 2)) * 3 + r * 2.4) % 1.0;
		if (t < 0) t += 1;
		double band = Math.abs(t - 0.5) * 2;   // 0 au milieu du bras
		double width = 0.55 * (1 - r * 0.35);
		if (band > width) return 0;
		double k = band / width;
		double fade = r > 0.86 ? (1 - r) / 0.14 : 1;
		int alpha = (int) (255 * clamp(fade, 0, 1));
		int rgb = k < 0.35 ? 0xFFF2B0 : k < 0.65 ? 0xFFC23A : k < 0.88 ? 0xFF7A1E : 0xC0300E;
		return alpha << 24 | rgb;
	}

	// ------------------------------------------------------------------ versions douces (semi-réaliste)

	static double smooth(double e0, double e1, double x) {
		double t = clamp((x - e0) / (e1 - e0), 0, 1);
		return t * t * (3 - 2 * t);
	}

	static int argbD(double a, int rgb) {
		return (int) Math.round(clamp(a, 0, 1) * 255) << 24 | rgb;
	}

	static int lerpC(int a, int b, double t) {
		t = clamp(t, 0, 1);
		int r = (int) Math.round((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t);
		int g = (int) Math.round((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t);
		int bl = (int) Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
		return r << 16 | g << 8 | bl;
	}

	/** Bouffée douce (fumée, boule de feu) : bords flous, ombrage continu ; grise (teintée par les sommets). */
	static int puffSoft(double u, double v, int variant) {
		double field = -1, hgt = 0;
		for (double[] b : PUFFS[variant]) {
			double dx = (u - b[0]) / (b[2] * 1.1), dy = (v - b[1]) / (b[2] * 1.1);
			double d2 = dx * dx + dy * dy;
			field = Math.max(field, 1 - Math.sqrt(d2));
			if (d2 < 1) hgt = Math.max(hgt, Math.sqrt(1 - d2));
		}
		double grain = 0.025 * Math.sin(u * 19 + v * 7 + variant) + 0.02 * Math.sin(u * 9 - v * 15 + variant * 2);
		double a = smooth(0.0, 0.4, field + grain);
		if (a <= 0.003) return 0;
		double shade = clamp(0.58 + 0.26 * hgt + 0.22 * (0.55 - v) + 0.08 * (0.5 - u) + grain, 0.45, 1.0);
		int g = (int) Math.round(shade * 255);
		return argbD(a, g << 16 | g << 8 | g);
	}

	/** Éclat doux : cœur blanc, halo jaune, quelques rayons fins qui s'estompent. */
	static int starSoft(double u, double v) {
		double x = u - 0.5, y = v - 0.5;
		double r = Math.hypot(x, y) * 2, a = Math.atan2(y, x);
		double core = Math.exp(-r * r * 18);
		double halo = Math.exp(-r * 3.2) * 0.75;
		double rays = Math.pow(Math.abs(Math.cos(a * 4)), 40) * Math.exp(-r * 2.2) + 0.6 * Math.pow(Math.abs(Math.cos(a * 4 + 0.39)), 60) * Math.exp(-r * 3.0);
		double al = clamp(core + halo + rays, 0, 1) * smooth(1.0, 0.85, r);
		if (al <= 0.003) return 0;
		int col = lerpC(0xFFFFFF, 0xFFC45A, smooth(0.05, 0.7, r));
		return argbD(al, col);
	}

	/** Onde de choc douce : bande lumineuse floue (blanc au cœur, orange au bord), sans découpes. */
	static int ringSoft(double u, double v) {
		double flick = 0.06 * Math.sin(u * Math.PI * 22) + 0.04 * Math.sin(u * Math.PI * 9 + 1);
		double k = (v - 0.55 - flick) / 0.3;
		double al = Math.exp(-k * k * 2.2) * (0.85 + 0.15 * Math.sin(u * Math.PI * 14));
		if (al <= 0.003) return 0;
		int col = lerpC(0xFFFFFF, 0xFFA040, smooth(0.0, 1.4, Math.abs(k)));
		return argbD(al, col);
	}

	/** Trace brûlée douce : terre noircie aux bords flous, quelques braises qui rougeoient. */
	static int scorchSoft(double u, double v) {
		double x = (u - 0.5) * 2, y = (v - 0.5) * 2;
		double r = Math.hypot(x, y), a = Math.atan2(y, x);
		double edge = 0.78 + 0.08 * Math.sin(a * 7) + 0.05 * Math.sin(a * 13 + 1) + 0.04 * Math.sin(a * 23);
		double n = 0.06 * Math.sin(x * 7 + y * 3) + 0.05 * Math.sin(x * 4 - y * 9 + 1) + 0.03 * Math.sin(x * 13 + y * 11);
		double al = smooth(edge + 0.12, edge - 0.3, r + n) * 0.92;
		if (al <= 0.003) return 0;
		double ember = Math.max(0, Math.sin(x * 17 + Math.sin(y * 5) * 3) * Math.sin(y * 15 + Math.sin(x * 4) * 3));
		if (ember > 0.985 && r < edge - 0.2) {
			return argbD(al, lerpC(0xFF7A1A, 0xFFC050, (ember - 0.985) / 0.015));
		}
		return argbD(al, lerpC(0x140E0C, 0x3A2A20, smooth(0.2, 1.0, r / edge) + n));
	}

	/** Spirale de feu douce (Entei) : trois bras aux bords flous, jaune au cœur du bras, rouge au bord. */
	static int spiralSoft(double u, double v) {
		double x = (u - 0.5) * 2, y = (v - 0.5) * 2;
		double r = Math.hypot(x, y), a = Math.atan2(y, x);
		if (r > 1 || r < 0.04) return 0;
		double t = ((a / (Math.PI * 2)) * 3 + r * 2.4) % 1.0;
		if (t < 0) t += 1;
		double band = Math.abs(t - 0.5) * 2;
		double width = 0.6 * (1 - r * 0.35);
		double k = band / width;
		double al = Math.exp(-k * k * 2.5) * smooth(1.0, 0.8, r) * smooth(0.04, 0.15, r);
		if (al <= 0.003) return 0;
		int col = lerpC(lerpC(0xFFF0B0, 0xFFA030, smooth(0.0, 0.6, k)), 0xD8401A, smooth(0.6, 1.2, k));
		return argbD(al, col);
	}

	/** Rampes à dégradé continu (ombrage doux des volumes) : couleurs interpolées entre les arrêts. */
	static void rampsSoft(int x0, int y0, int w, int h) {
		int rows = 8, rh = h / rows;
		for (int r = 0; r < RAMPS.length; r++) {
			for (int y = 0; y < rh; y++) {
				for (int x = 0; x < w; x++) {
					double u = (x + 0.5) / w;
					int[] cs = RAMPS[r];
					double[] at = RAMP_AT[r];
					int col = cs[0];
					for (int i = 1; i < cs.length; i++) {
						if (u >= at[i - 1]) {
							col = lerpC(cs[i - 1], cs[i], smooth(at[i - 1], at[i], u));
						}
					}
					px[(y0 + r * rh + y) * N + x0 + x] = c(col);
				}
			}
		}
	}

	// ------------------------------------------------------------------ rampes d'ombrage (une ligne par rampe)

	static final int[][] RAMPS = {
			// 0 : feu (bord sombre -> cœur blanc)
			{0x9A1E0A, 0xE43C1A, 0xFF8620, 0xFFCE3C, 0xFFF7DA},
			// 1 : contour
			{0xC2400F},
			// 2 : soleil
			{0xE0481A, 0xFF8E26, 0xFFC844, 0xFFEA8A, 0xFFFDF0},
			// 3 : blanc (géométrie teintée par les sommets)
			{0xFFFFFF},
			// 4 : soleil, contour
			{0xD0501A},
			// 5 : roche (débris)
			{0x2E2219, 0x4E3A2A, 0x6E563E, 0x8E7458},
			// 6 : soleil sombre (Entei : bord pourpre, plasma rouge, cœur blanc aveuglant)
			{0x6A0A04, 0xB81E0A, 0xEE4A16, 0xFF8A24, 0xFFC85A, 0xFFF6DC},
			// 7 : contour très sombre
			{0x8A1A08},
	};
	static final double[][] RAMP_AT = {
			{0.0, 0.16, 0.38, 0.62, 0.84},
			{0.0},
			{0.0, 0.22, 0.5, 0.74, 0.9},
			{0.0},
			{0.0},
			{0.0, 0.3, 0.6, 0.85},
			{0.0, 0.14, 0.32, 0.52, 0.74, 0.92},
			{0.0},
	};

	static void ramps(int x0, int y0, int w, int h) {
		int rows = 8, rh = h / rows;
		for (int r = 0; r < RAMPS.length; r++) {
			for (int y = 0; y < rh; y++) {
				for (int x = 0; x < w; x++) {
					double u = (x + 0.5) / w;
					int idx = 0;
					for (int i = 0; i < RAMP_AT[r].length; i++) {
						if (u >= RAMP_AT[r][i]) idx = i;
					}
					px[(y0 + r * rh + y) * N + x0 + x] = c(RAMPS[r][idx]);
				}
			}
		}
	}
}
