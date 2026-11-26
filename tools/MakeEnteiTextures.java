import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Textures du soleil du Dai Enkai : Entei (Mera Mera no Mi), rendu côté client par client/mera/EnteiSun :
 *  - enkai_plasma.png : surface du soleil (raccordable dans les deux sens) : feu turbulent blanc-jaune, orange, avec des
 *    filaments rouge sombre qui tourbillonnent (comme le soleil d'Ace vu de loin) ;
 *  - enkai_face.png   : disque face caméra, cœur blanc incandescent qui se fond en jaune puis en transparence ;
 *  - enkai_rim.png    : couronne face caméra : bord jaune vif puis flammes orange-rouge irrégulières qui dépassent ;
 *  - enkai_ground.png : spirale de feu au sol (anneaux de flammes jaune-orange séparés de bandes rouges) autour du lanceur.
 *
 *   java tools/MakeEnteiTextures.java
 */
public class MakeEnteiTextures {
	static final Path OUT = Path.of("src/client/resources/assets/minepiece/textures/fx/mera");

	public static void main(String[] a) throws Exception {
		Files.createDirectories(OUT);
		plasma();
		face();
		rim();
		ground();
		System.out.println("Textures du Dai Enkai générées dans " + OUT);
	}

	// ------------------------------------------------------------------ bruit périodique

	static int hash(int x, int y, int seed) {
		int h = x * 374761393 + y * 668265263 + seed * 2147483647;
		h = (h ^ (h >>> 13)) * 1274126177;
		return h ^ (h >>> 16);
	}

	static double rnd(int x, int y, int seed) {
		return (hash(x, y, seed) & 0xFFFFFF) / (double) 0xFFFFFF;
	}

	static double fade(double t) {
		return t * t * t * (t * (t * 6 - 15) + 10);
	}

	/** Bruit de valeurs périodique (période p cellules) aux coordonnées x, y exprimées en cellules. */
	static double vnoise(double x, double y, int p, int seed) {
		int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y);
		double fx = fade(x - x0), fy = fade(y - y0);
		int ax = Math.floorMod(x0, p), bx = Math.floorMod(x0 + 1, p), ay = Math.floorMod(y0, p), by = Math.floorMod(y0 + 1, p);
		double v00 = rnd(ax, ay, seed), v10 = rnd(bx, ay, seed), v01 = rnd(ax, by, seed), v11 = rnd(bx, by, seed);
		return lerp(fy, lerp(fx, v00, v10), lerp(fx, v01, v11));
	}

	/** fBm périodique sur [0,1)² (u, v), période de base p. */
	static double fbm(double u, double v, int p, int oct, int seed) {
		double s = 0, amp = 0.5, norm = 0;
		for (int o = 0; o < oct; o++) {
			int per = p << o;
			s += amp * vnoise(u * per, v * per, per, seed + o * 17);
			norm += amp;
			amp *= 0.5;
		}
		return s / norm;
	}

	static double lerp(double t, double a, double b) {
		return a + (b - a) * t;
	}

	static double smooth(double e0, double e1, double x) {
		double t = Math.max(0, Math.min(1, (x - e0) / (e1 - e0)));
		return t * t * (3 - 2 * t);
	}

	/** Dégradé de couleurs (valeurs croissantes) : stops[i] = {pos, rgb}. */
	static int ramp(double x, double[][] stops) {
		if (x <= stops[0][0]) return (int) stops[0][1];
		for (int i = 0; i + 1 < stops.length; i++) {
			if (x <= stops[i + 1][0]) {
				double t = (x - stops[i][0]) / (stops[i + 1][0] - stops[i][0]);
				return mix((int) stops[i][1], (int) stops[i + 1][1], t);
			}
		}
		return (int) stops[stops.length - 1][1];
	}

	static int mix(int c0, int c1, double t) {
		int r = (int) Math.round(lerp(t, c0 >> 16 & 255, c1 >> 16 & 255));
		int g = (int) Math.round(lerp(t, c0 >> 8 & 255, c1 >> 8 & 255));
		int b = (int) Math.round(lerp(t, c0 & 255, c1 & 255));
		return r << 16 | g << 8 | b;
	}

	static int argb(double a, int rgb) {
		int al = (int) Math.round(Math.max(0, Math.min(1, a)) * 255);
		return al << 24 | (rgb & 0xFFFFFF);
	}

	static void save(BufferedImage img, String name) throws Exception {
		ImageIO.write(img, "png", OUT.resolve(name).toFile());
	}

	// ------------------------------------------------------------------ textures

	static final double[][] FIRE = {
			{0.00, 0x6E0E0A}, {0.22, 0x9C1A10}, {0.34, 0xD8401A}, {0.46, 0xFF7A1C}, {0.58, 0xFFB22E}, {0.70, 0xFFDC5A}, {0.82, 0xFFF2B0},
			{1.00, 0xFFFDF0}};

	/** Surface : feu turbulent à déformation de domaine (tourbillons), filaments rouges, plages blanc-jaune. */
	static void plasma() throws Exception {
		int N = 512;
		BufferedImage img = new BufferedImage(N, N, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
			double u = x / (double) N, v = y / (double) N;
			// déformation du domaine : les motifs s'enroulent (deux passes)
			double wx = fbm(u, v, 3, 4, 11), wy = fbm(u, v, 3, 4, 23);
			double u2 = u + 0.22 * (wx - 0.5), v2 = v + 0.22 * (wy - 0.5);
			double qx = fbm(u2, v2, 4, 4, 31), qy = fbm(u2, v2, 4, 4, 47);
			double n = fbm(u + 0.35 * (qx - 0.5), v + 0.35 * (qy - 0.5), 4, 5, 59);
			// filaments sombres : creux étroits du bruit (|n - 0.5| petit)
			double fil = 1.0 - smooth(0.0, 0.09, Math.abs(fbm(u2, v2, 5, 4, 71) - 0.5));
			// surtout jaune-orange lumineux (le soleil d.Ace est éclatant), tourbillons orange-rouge discrets
			double val = 0.58 + 0.7 * (n - 0.5);
			val -= 0.16 * fil;
			img.setRGB(x, y, argb(1.0, ramp(val, FIRE)));
		}
		save(img, "enkai_plasma.png");
	}

	/** Disque face caméra : cœur blanc incandescent, se fond en jaune, transparent au bord. */
	static void face() throws Exception {
		int N = 128;
		BufferedImage img = new BufferedImage(N, N, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
			double dx = (x + 0.5) / N * 2 - 1, dy = (y + 0.5) / N * 2 - 1;
			double r = Math.sqrt(dx * dx + dy * dy);
			double a = 1.0 - smooth(0.25, 1.0, r);
			a = Math.pow(a, 1.3) * 0.97;
			int col = mix(0xFFFDF2, 0xFFE27A, smooth(0.15, 0.85, r));
			img.setRGB(x, y, argb(Math.max(a, 1 / 255.0), col));
		}
		save(img, "enkai_face.png");
	}

	/** Couronne : bord lumineux puis flammes irrégulières qui dépassent (angle raccordé), transparente au centre. */
	static void rim() throws Exception {
		int N = 512;
		BufferedImage img = new BufferedImage(N, N, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
			double dx = (x + 0.5) / N * 2 - 1, dy = (y + 0.5) / N * 2 - 1;
			double r = Math.sqrt(dx * dx + dy * dy) / 0.98;       // 1 = bord de l'image
			double ang = (Math.atan2(dy, dx) / (2 * Math.PI) + 1.0) % 1.0;
			// hauteur des flammes autour du bord (bruit périodique en angle, deux échelles)
			double f = 0.5 * fbm(ang, 0.25, 7, 3, 101) + 0.5 * fbm(ang, 0.75, 19, 2, 131);
			f = smooth(0.3, 0.78, f);
			double edge = 0.74;                                  // bord du soleil (rayon 0,74 de l'image)
			double top = edge + 0.05 + 0.2 * f;   // sommet des flammes
			// détail : stries le long des flammes
			double streak = fbm(ang, r * 1.5, 31, 3, 151);
			double k = (r - edge) / (top - edge);                // 0 au bord, 1 au sommet
			double a;
			int col;
			if (r < edge) {
				// intérieur : transparent, sauf un liseré lumineux juste avant le bord (limbe)
				double limb = smooth(edge - 0.16, edge, r);
				a = 0.85 * limb * limb;
				col = mix(0xFFE680, 0xFFB238, limb);
			} else {
				double t = Math.max(0, Math.min(1, k));
				a = (1.0 - smooth(0.35, 1.0, k + 0.25 * (streak - 0.5))) * (k < 1.15 ? 1 : 0);
				col = ramp(1.0 - t * 0.9 + 0.12 * (streak - 0.5), FIRE);
			}
			img.setRGB(x, y, argb(Math.max(0, Math.min(1, a)), col));
		}
		// pixels invisibles : garder une couleur de feu (pas de noir aux bords des flammes)
		fixTransparent(img, 0xFF8A2A);
		save(img, "enkai_rim.png");
	}

	/** Spirale de feu au sol : anneaux de flammes jaune-orange séparés de bandes rouges, bord irrégulier. */
	static void ground() throws Exception {
		int N = 512;
		BufferedImage img = new BufferedImage(N, N, BufferedImage.TYPE_INT_ARGB);
		double turns = 6.0;
		for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
			double dx = (x + 0.5) / N * 2 - 1, dy = (y + 0.5) / N * 2 - 1;
			double r = Math.sqrt(dx * dx + dy * dy);
			double ang = (Math.atan2(dy, dx) / (2 * Math.PI) + 1.0) % 1.0;
			double wob = fbm(ang, r * 0.5, 12, 3, 201) - 0.5 + 0.6 * (fbm(ang, r, 30, 3, 207) - 0.5);
			double s = r * turns - ang + 0.35 * wob;               // spirale d'Archimède déformée
			double band = s - Math.floor(s);
			double flame = fbm(ang, r, 40, 3, 211);
			// bande lumineuse (flammes) : centre jaune-blanc, bords orange ; entre deux : rouge sombre plus transparent
			double bright = 1.0 - smooth(0.22, 0.62 + 0.3 * (flame - 0.5), Math.abs(band - 0.4) * 1.6);
			int col = ramp(0.4 + 0.36 * bright + 0.25 * (flame - 0.5), FIRE);
			col = mix(0xC8361A, col, Math.min(1, bright * 1.6));
			double a = 0.55 + 0.45 * bright;
			// bord extérieur irrégulier, centre un peu dégagé (le lanceur)
			double outer = 0.86 + 0.1 * (fbm(ang, 0.5, 14, 3, 221) - 0.5);
			a *= 1.0 - smooth(outer - 0.08, outer + 0.04, r);
			a *= smooth(0.03, 0.12, r);
			img.setRGB(x, y, argb(a, col));
		}
		fixTransparent(img, 0xD8401A);
		save(img, "enkai_ground.png");
	}

	/** Pixels presque transparents : alpha minimal non nul et couleur gardée (le jeu assombrit les pixels à alpha 0). */
	static void fixTransparent(BufferedImage img, int rgb) {
		for (int y = 0; y < img.getHeight(); y++) for (int x = 0; x < img.getWidth(); x++) {
			int c = img.getRGB(x, y);
			if ((c >>> 24) < 2) img.setRGB(x, y, 2 << 24 | (c & 0xFFFFFF) | ((c & 0xFFFFFF) == 0 ? rgb : 0));
		}
	}
}
