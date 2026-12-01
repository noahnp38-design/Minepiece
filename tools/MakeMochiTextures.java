import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.DoubleBinaryOperator;

/**
 * Textures du Mochi Mochi no Mi (Charlotte Katakuri) :
 *  - textures/fx/mochi/mochi.png   surface du mochi (raccordable) : blanc crème, nuances roses, plis de pâte, poudre d'amidon ;
 *  - textures/fx/mochi/gloss.png   passe de brillance (raccordable) : blanc, opacité satinée en fines traînées ;
 *  - textures/fx/mochi/crack.png   fissures au sol (découpées) : écrasement de Buzz Cut ;
 *  - textures/fx/mochi/wave.png    onde de choc (anneau translucide) ;
 *  - textures/gui/fruit/mochi_0..3.png  logos des techniques (64 x 64) : médaillon pourpre et or, symbole en mochi
 *    (poing géant, rivière et bras qui saisit, masse hérissée qui tourne, anneau d'où jaillit un poing).
 * La texture de l'objet (le fruit) n'est PAS générée ici (dessin de l'utilisateur : tools/MakeFruitIcon.java).
 *
 *   java tools/MakeMochiTextures.java
 */
public class MakeMochiTextures {
	static final Path ASSETS = Path.of("src/client/resources/assets/minepiece/textures");

	public static void main(String[] a) throws Exception {
		Files.createDirectories(ASSETS.resolve("fx/mochi"));
		surface();
		gloss();
		crack();
		wave();
		// les icônes du HUD (gui/fruit/mochi_0..3) sont les logos de l'utilisateur, détourés par tools/CutMochiLogos.java :
		// elles ne sont plus générées ici (icons() est gardé pour mémoire)
		System.out.println("Textures du Mochi Mochi no Mi écrites dans " + ASSETS);
	}

	// ------------------------------------------------------------------ outils

	static int hash(int x, int y, int s) {
		int h = x * 374761393 + y * 668265263 + s * 1274126177;
		h = (h ^ (h >>> 13)) * 1274126177;
		return h ^ (h >>> 16);
	}

	static double rnd(int x, int y, int s) {
		return (hash(x, y, s) & 0xFFFFFF) / (double) 0xFFFFFF;
	}

	/** Bruit de valeurs périodique (période p). */
	static double vnoise(double x, double y, int p, int s) {
		int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y);
		double fx = x - x0, fy = y - y0;
		fx = fx * fx * (3 - 2 * fx);
		fy = fy * fy * (3 - 2 * fy);
		double a = rnd(Math.floorMod(x0, p), Math.floorMod(y0, p), s), b = rnd(Math.floorMod(x0 + 1, p), Math.floorMod(y0, p), s);
		double c = rnd(Math.floorMod(x0, p), Math.floorMod(y0 + 1, p), s), d = rnd(Math.floorMod(x0 + 1, p), Math.floorMod(y0 + 1, p), s);
		return (a + (b - a) * fx) * (1 - fy) + (c + (d - c) * fx) * fy;
	}

	/** Bruit fractal périodique (u, v dans 0..1). */
	static double fbm(double u, double v, int base, int oct, int s) {
		double sum = 0, amp = 1, norm = 0;
		int p = base;
		for (int o = 0; o < oct; o++) {
			sum += amp * vnoise(u * p, v * p, p, s + o * 17);
			norm += amp;
			amp *= 0.5;
			p *= 2;
		}
		return sum / norm;
	}

	static int rgb(double r, double g, double b) {
		return 0xFF000000 | cl(r) << 16 | cl(g) << 8 | cl(b);
	}

	static int argb(double a, double r, double g, double b) {
		return cl(a * 255) << 24 | cl(r) << 16 | cl(g) << 8 | cl(b);
	}

	static int cl(double v) {
		return (int) Math.max(0, Math.min(255, Math.round(v)));
	}

	static double smooth(double e0, double e1, double x) {
		double t = Math.max(0, Math.min(1, (x - e0) / (e1 - e0)));
		return t * t * (3 - 2 * t);
	}

	static void save(BufferedImage img, Path p) throws Exception {
		Files.createDirectories(p.getParent());
		ImageIO.write(img, "png", p.toFile());
	}

	// ------------------------------------------------------------------ surface du mochi

	/**
	 * Pâte blanc crème : ondulations douces, nuances roses par taches (comme une pâte de riz à peine teintée), plis de pâte
	 * étirée (fines lignes plus claires et plus sombres qui ondulent), grains de poudre d'amidon. Aucune ombre peinte :
	 * le relief vient du maillage éclairé ; la teinte finale (crème ou Haki) vient de la couleur des sommets.
	 */
	static void surface() throws Exception {
		int N = 128;
		BufferedImage img = new BufferedImage(N, N, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
			double u = x / (double) N, v = y / (double) N;
			double n = fbm(u, v, 4, 4, 3);
			double k = 0.955 + 0.06 * (n - 0.5);
			// nuances roses : grandes taches douces
			double pink = smooth(0.52, 0.78, fbm(u + 0.31, v, 3, 3, 21)) * 0.55;
			// plis de pâte : lignes ondulées dans le sens de l'étirement (u), très discrètes
			double fold = Math.sin((v * 6 + 0.35 * Math.sin(u * Math.PI * 4 + v * 9)) * Math.PI * 2);
			double crease = Math.pow(Math.max(0, fold), 14) * 0.018 - Math.pow(Math.max(0, -fold), 22) * 0.012;
			double dust = rnd(x, y, 11) > 0.992 ? 0.03 + 0.03 * rnd(x, y, 12) : 0.0;   // poudre d'amidon
			double r = 251 * (k + crease) + 255 * dust;
			double g = (243 - 20 * pink) * (k + crease) + 255 * dust;
			double b = (236 - 14 * pink) * (k + crease) + 255 * dust;
			img.setRGB(x, y, rgb(r, g, b));
		}
		save(img, ASSETS.resolve("fx/mochi/mochi.png"));
	}

	/**
	 * Brillance : blanc partout, l'OPACITÉ porte le grain satiné (fines traînées dans le sens u, comme un tissu satiné
	 * ou une pâte lissée), pour que les reflets ne soient jamais des taches uniformes.
	 */
	static void gloss() throws Exception {
		int N = 64;
		BufferedImage img = new BufferedImage(N, N, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
			double u = x / (double) N, v = y / (double) N;
			double streak = vnoise(u * 2, v * 32, 2 == 2 ? 2 : 2, 5) * 0.5 + vnoise(u * 4, v * 16, 4, 6) * 0.5;
			double fine = rnd(x, y, 9) * 0.08;
			double a = 0.62 + 0.38 * streak - fine;
			img.setRGB(x, y, argb(a, 255, 255, 255));
		}
		save(img, ASSETS.resolve("fx/mochi/gloss.png"));
	}

	/** Fissures en étoile autour du centre : lignes brisées sombres, plus épaisses au centre, alpha 0 ailleurs. */
	static void crack() throws Exception {
		int N = 128;
		double[][] d = new double[N][N];
		for (double[] row : d) java.util.Arrays.fill(row, 1e9);
		java.util.Random r = new java.util.Random(7);
		int arms = 11;
		for (int i = 0; i < arms; i++) {
			double ang = i * Math.PI * 2 / arms + r.nextGaussian() * 0.18;
			double x = 0.5, y = 0.5;
			double len = 0.30 + r.nextDouble() * 0.17;
			int steps = 9;
			for (int s = 0; s < steps; s++) {
				double a2 = ang + r.nextGaussian() * 0.35;
				double nx = x + Math.cos(a2) * len / steps, ny = y + Math.sin(a2) * len / steps;
				double w = 0.016 * (1 - s / (double) steps) + 0.004;
				seg(d, x, y, nx, ny, w);
				// branches
				if (s > 1 && r.nextDouble() < 0.35) {
					double ba = a2 + (r.nextBoolean() ? 1 : -1) * (0.5 + r.nextDouble() * 0.4);
					double bl = len / steps * (1.2 + r.nextDouble());
					seg(d, nx, ny, nx + Math.cos(ba) * bl, ny + Math.sin(ba) * bl, w * 0.6);
				}
				x = nx;
				y = ny;
			}
		}
		BufferedImage img = new BufferedImage(N, N, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
			double dist = d[y][x];
			double rr = Math.hypot((x + 0.5) / N - 0.5, (y + 0.5) / N - 0.5);
			boolean in = dist < 0 && rr < 0.49;
			// bord de la fissure un peu plus clair (poussière soulevée), coeur très sombre
			if (in) {
				double core = smooth(0, -0.006, dist);
				img.setRGB(x, y, rgb(70 - 45 * core, 60 - 40 * core, 52 - 36 * core));
			} else {
				img.setRGB(x, y, argb(0.01, 60, 50, 44));
			}
		}
		save(img, ASSETS.resolve("fx/mochi/crack.png"));
	}

	static void seg(double[][] d, double ax, double ay, double bx, double by, double w) {
		int N = d.length;
		for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
			double px = (x + 0.5) / N, py = (y + 0.5) / N;
			double vx = bx - ax, vy = by - ay;
			double t = Math.max(0, Math.min(1, ((px - ax) * vx + (py - ay) * vy) / (vx * vx + vy * vy + 1e-12)));
			double dist = Math.hypot(px - ax - vx * t, py - ay - vy * t) - w;
			d[y][x] = Math.min(d[y][x], dist);
		}
	}

	/** Onde de choc : bande blanche douce (v de l'intérieur à l'extérieur), plus vive vers l'avant de l'onde. */
	static void wave() throws Exception {
		int W = 64, H = 32;
		BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
			double v = (y + 0.5) / H;
			double band = Math.exp(-Math.pow((v - 0.72) / 0.13, 2)) + 0.35 * Math.exp(-Math.pow((v - 0.45) / 0.2, 2));
			double grain = 0.85 + 0.15 * vnoise(x / (double) W * 8, v * 3, 8, 4);
			double a = Math.min(1, band * grain) * smooth(0.0, 0.15, v) * smooth(1.0, 0.9, v);
			img.setRGB(x, y, argb(Math.max(0.01, a), 255, 255, 255));
		}
		save(img, ASSETS.resolve("fx/mochi/wave.png"));
	}

	// ------------------------------------------------------------------ logos des techniques

	static final int S = 256;   // dessin en 256 x 256, réduit en 64 x 64 (bords lissés)

	interface Sdf extends DoubleBinaryOperator {}

	static double circle(double x, double y, double cx, double cy, double r) {
		return Math.hypot(x - cx, y - cy) - r;
	}

	static double capsule(double x, double y, double ax, double ay, double bx, double by, double r) {
		double px = x - ax, py = y - ay, vx = bx - ax, vy = by - ay;
		double t = Math.max(0, Math.min(1, (px * vx + py * vy) / (vx * vx + vy * vy)));
		return Math.hypot(px - vx * t, py - vy * t) - r;
	}

	/** Capsule dont le rayon passe de ra (en a) à rb (en b) : pique, cône. */
	static double cone(double x, double y, double ax, double ay, double bx, double by, double ra, double rb) {
		double px = x - ax, py = y - ay, vx = bx - ax, vy = by - ay;
		double t = Math.max(0, Math.min(1, (px * vx + py * vy) / (vx * vx + vy * vy)));
		return Math.hypot(px - vx * t, py - vy * t) - (ra + (rb - ra) * t);
	}

	static double smin(double a, double b, double k) {
		double h = Math.max(0, Math.min(1, 0.5 + 0.5 * (b - a) / k));
		return b + (a - b) * h - k * h * (1 - h);
	}

	/**
	 * Bras de mochi (de a à b) terminé par un poing : bloc arrondi de taille s, quatre jointures bombées à l'avant
	 * séparées par des plis, pouce replié sur le côté.
	 */
	static double fist(double x, double y, double ax, double ay, double bx, double by, double s, double armR) {
		double dx = bx - ax, dy = by - ay, l = Math.hypot(dx, dy);
		double fx = dx / l, fy = dy / l;          // vers l'avant
		double sx = -fy, sy = fx;                 // en travers
		double arm = capsule(x, y, ax, ay, bx - fx * s * 0.3, by - fy * s * 0.3, armR);
		double px = x - bx, py = y - by;
		double u = px * fx + py * fy, v = px * sx + py * sy;
		double hu = s * 0.45, hv = s * 0.55, rr = s * 0.25;
		double qu = Math.abs(u) - hu + rr, qv = Math.abs(v) - hv + rr;
		double box = Math.hypot(Math.max(qu, 0), Math.max(qv, 0)) + Math.min(Math.max(qu, qv), 0) - rr;
		double knuckles = 1e9;
		for (int k = 0; k < 4; k++) {
			knuckles = Math.min(knuckles, Math.hypot(u - hu * 0.85, v - (-0.75 + k * 0.5) * hv * 0.95) - s * 0.2);
		}
		double thumb = capsule(u, v, -hu * 0.2, hv * 0.95, hu * 0.5, hv * 0.9, s * 0.16);
		double d = smin(smin(box, knuckles, s * 0.08), thumb, s * 0.06);
		if (u > 0) {
			double crease = Math.abs(Math.sin((v / (hv * 0.95) + 0.75) * Math.PI * 1.0));
			d += Math.max(0, 0.18 - crease) * s * 0.12 * Math.min(1, u / hu * 2);
		}
		return smin(arm, d, s * 0.15);
	}

	static double ring(double x, double y, double cx, double cy, double r, double w) {
		return Math.abs(Math.hypot(x - cx, y - cy) - r) - w;
	}

	static void icons() throws Exception {
		// 0 : Poing de Mochi — un poing géant au bout d'un bras de mochi, arcs de l'onde de choc
		icon(0, (x, y) -> {
			double f = fist(x, y, 0.08, 0.92, 0.56, 0.44, 0.36, 0.11);
			double arc1 = Math.max(ring(x, y, 0.56, 0.44, 0.34, 0.014), -(x + y - 1.18));
			double arc2 = Math.max(ring(x, y, 0.56, 0.44, 0.41, 0.011), -(x + y - 1.28));
			return Math.min(f, Math.min(arc1, arc2));
		});
		// 1 : Rivière de Mochi — une rivière ondulée et un bras qui en sort, main ouverte en griffe
		icon(1, (x, y) -> {
			double river = Math.max((0.70 + 0.05 * Math.sin(x * 13) + 0.025 * Math.sin(x * 31 + 1)) - y, y - 0.86 - 0.03 * Math.sin(x * 9));
			double arm = capsule(x, y, 0.50, 0.74, 0.55, 0.36, 0.07);
			double palm = circle(x, y, 0.55, 0.32, 0.09);
			double hand = palm;
			for (int k = 0; k < 4; k++) {
				double a = -2.35 + k * 0.42;
				double tx = 0.55 + Math.cos(a) * 0.19, ty = 0.32 + Math.sin(a) * 0.19;
				hand = smin(hand, cone(x, y, 0.55 + Math.cos(a) * 0.06, 0.32 + Math.sin(a) * 0.06, tx, ty, 0.04, 0.022), 0.02);
			}
			hand = smin(hand, cone(x, y, 0.60, 0.36, 0.74, 0.30, 0.04, 0.025), 0.02);   // pouce
			double spike1 = cone(x, y, 0.22, 0.74, 0.25, 0.56, 0.05, 0.008);
			double spike2 = cone(x, y, 0.80, 0.75, 0.78, 0.60, 0.045, 0.008);
			return Math.min(smin(river, smin(arm, hand, 0.04), 0.05), Math.min(spike1, spike2));
		});
		// 3 : Buzz Cut Mochi (touche V) — bras de mochi terminé par une masse hérissée, arcs de rotation
		icon(3, (x, y) -> {
			double arm = capsule(x, y, 0.12, 0.90, 0.52, 0.48, 0.075);
			double mass = circle(x, y, 0.62, 0.38, 0.19);
			double spikes = 1e9;
			for (int k = 0; k < 9; k++) {
				double a = k * Math.PI * 2 / 9 + 0.3;
				spikes = Math.min(spikes, cone(x, y, 0.62 + Math.cos(a) * 0.15, 0.38 + Math.sin(a) * 0.15,
						0.62 + Math.cos(a) * 0.30, 0.38 + Math.sin(a) * 0.30, 0.05, 0.004));
			}
			double swirl = Math.max(ring(x, y, 0.50, 0.50, 0.40, 0.016), -(y - x + 0.05));
			return Math.min(smin(smin(arm, mass, 0.06), spikes, 0.02), swirl);
		});
		// 2 : Fusillade de Mochi (touche C) — un anneau de mochi d'où jaillit un poing, deux petits anneaux derrière
		icon(2, (x, y) -> {
			double big = ring(x, y, 0.36, 0.60, 0.17, 0.055);
			double f = fist(x, y, 0.20, 0.76, 0.66, 0.36, 0.27, 0.085);
			double r1 = ring(x, y, 0.20, 0.26, 0.09, 0.03);
			double r2 = ring(x, y, 0.80, 0.80, 0.08, 0.028);
			return Math.min(Math.min(big, f), Math.min(r1, r2));
		});
	}

	/** Médaillon pourpre et or, symbole en mochi (forme f, négative à l'intérieur, coordonnées 0..1) avec relief. */
	static void icon(int n, Sdf f) throws Exception {
		BufferedImage big = new BufferedImage(S, S, BufferedImage.TYPE_INT_ARGB);
		double e = 1.0 / S;
		for (int py = 0; py < S; py++) for (int px = 0; px < S; px++) {
			double x = (px + 0.5) / S, y = (py + 0.5) / S;
			double r = Math.hypot(x - 0.5, y - 0.5);
			if (r > 0.49) continue;
			double g = 1 - r / 0.49;
			int col = rgb(46 + 40 * g, 18 + 14 * g, 52 + 40 * g);
			if (r > 0.44) {
				double gold = 0.75 + 0.25 * Math.cos((x - y) * 6);
				col = rgb(214 * gold, 168 * gold, 72 * gold);
			}
			double d = f.applyAsDouble(x, y);
			if (d < 0.012 && r < 0.44) {
				if (d >= 0) {
					col = rgb(64, 34, 40);   // contour
				} else {
					double w = 0.07;
					double h0 = dome(-d, w);
					double hx = dome(-f.applyAsDouble(x + e * 2, y), w) - dome(-f.applyAsDouble(x - e * 2, y), w);
					double hy = dome(-f.applyAsDouble(x, y + e * 2), w) - dome(-f.applyAsDouble(x, y - e * 2), w);
					double nx = -hx * 40, ny = -hy * 40, nz = 1;
					double l = Math.sqrt(nx * nx + ny * ny + nz * nz);
					nx /= l; ny /= l; nz /= l;
					double lam = Math.max(0, nx * -0.5 + ny * -0.6 + nz * 0.62);
					double spec = Math.pow(Math.max(0, nx * -0.35 + ny * -0.45 + nz * 0.82), 24) * 0.35;
					double k = 0.58 + 0.45 * lam + 0.03 * h0;
					double pinkish = 0.5 + 0.5 * (1 - lam);
					col = rgb(252 * k + 255 * spec, (243 - 10 * pinkish) * k + 255 * spec, (232 - 6 * pinkish) * k + 255 * spec);
				}
			}
			big.setRGB(px, py, col);
		}
		int s = S / 64;
		BufferedImage img = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) {
			double A = 0, R = 0, G = 0, B = 0;
			for (int j = 0; j < s; j++) for (int i = 0; i < s; i++) {
				int c = big.getRGB(x * s + i, y * s + j);
				double al = (c >>> 24) / 255.0;
				A += al;
				R += (c >> 16 & 255) * al;
				G += (c >> 8 & 255) * al;
				B += (c & 255) * al;
			}
			img.setRGB(x, y, A < 1e-6 ? 0 : argb(A / (s * s), R / A, G / A, B / A));
		}
		save(img, ASSETS.resolve("gui/fruit/mochi_" + n + ".png"));
	}

	static double dome(double depth, double w) {
		double t = Math.min(1, Math.max(0, depth / w));
		return Math.sqrt(1 - (1 - t) * (1 - t));
	}
}
