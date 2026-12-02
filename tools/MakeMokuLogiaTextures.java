/*
 * Moku Moku no Mi, effet Logia : textures de la fumée qui remplace la partie du corps traversée par un coup.
 *
 *   java tools/MakeMokuLogiaTextures.java        (depuis la racine du projet)
 *
 * Produit dans textures/fx/moku/ :
 *   - logia_puff.png   4 bouffées douces (atlas 2 x 2 de 128 px) : lobes arrondis, blanc côté lumière (en haut à gauche),
 *                      ombre gris bleuté, bords très doux qui s'effilochent ;
 *   - logia_wisp.png   voile de fumée qui se répète (128 px, raccord sur les deux axes) : nuages blancs et gris étirés en
 *                      filaments, transparence variable (paroi du trou, bord qui se défait, voile au milieu) ;
 * Tout est calculé ici (aucune ressource externe).
 */
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import javax.imageio.ImageIO;

public class MakeMokuLogiaTextures {
	static final Path OUT = Path.of(System.getProperty("user.dir")).resolve("src/client/resources/assets/minepiece/textures/fx/moku");

	public static void main(String[] args) throws Exception {
		Files.createDirectories(OUT);
		puffs();
		wisp();
		System.out.println("Textures Logia du Moku générées dans " + OUT);
	}

	// ------------------------------------------------------------------ bruit périodique

	static double hash(int x, int y, int seed) {
		int n = x * 374761393 + y * 668265263 + seed * 1442695041;
		n = (n ^ (n >>> 13)) * 1274126177;
		n ^= n >>> 16;
		return (n & 0x7FFFFFFF) / (double) 0x7FFFFFFF;
	}

	static double fade(double t) {
		return t * t * t * (t * (t * 6 - 15) + 10);
	}

	/** Bruit de valeur périodique (période "per" sur les deux axes). */
	static double vnoise(double x, double y, int per, int seed) {
		int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y);
		double fx = fade(x - x0), fy = fade(y - y0);
		int ax = Math.floorMod(x0, per), bx = Math.floorMod(x0 + 1, per), ay = Math.floorMod(y0, per), by = Math.floorMod(y0 + 1, per);
		double a = hash(ax, ay, seed), b = hash(bx, ay, seed), c = hash(ax, by, seed), d = hash(bx, by, seed);
		return lerp(fy, lerp(fx, a, b), lerp(fx, c, d));
	}

	/** Somme d'octaves (0..1), périodique sur [0, base). */
	static double fbm(double x, double y, int base, int oct, int seed) {
		double s = 0, amp = 0.5, tot = 0;
		int per = base;
		for (int o = 0; o < oct; o++) {
			s += amp * vnoise(x * per, y * per, per, seed + o * 17);
			tot += amp;
			amp *= 0.5;
			per *= 2;
		}
		return s / tot;
	}

	static double lerp(double t, double a, double b) {
		return a + (b - a) * t;
	}

	static double smooth(double e0, double e1, double x) {
		double t = Math.max(0, Math.min(1, (x - e0) / (e1 - e0)));
		return t * t * (3 - 2 * t);
	}

	static int argb(double a, double r, double g, double b) {
		return c255(a) << 24 | c255(r) << 16 | c255(g) << 8 | c255(b);
	}

	static int c255(double v) {
		return (int) Math.round(Math.max(0, Math.min(1, v)) * 255);
	}

	// couleurs de la fumée de Smoker : blanc légèrement froid, ombre gris bleuté
	static final double[] LIT = {0.985, 0.988, 0.995};
	static final double[] MID = {0.86, 0.875, 0.9};
	static final double[] SHADE = {0.64, 0.67, 0.73};

	static double[] shade(double k) {
		// k = 0 ombre, 1 lumière
		double[] o = new double[3];
		for (int i = 0; i < 3; i++) {
			o[i] = k < 0.5 ? lerp(k * 2, SHADE[i], MID[i]) : lerp((k - 0.5) * 2, MID[i], LIT[i]);
		}
		return o;
	}

	// ------------------------------------------------------------------ bouffées

	static void puffs() throws Exception {
		int S = 128;
		BufferedImage img = new BufferedImage(S * 2, S * 2, BufferedImage.TYPE_INT_ARGB);
		for (int v = 0; v < 4; v++) {
			Random rnd = new Random(9137L + v * 7919L);
			int n = 6 + rnd.nextInt(3);
			double[][] lobes = new double[n][3];
			for (int i = 0; i < n; i++) {
				double a = (i + rnd.nextDouble() * 0.6) / n * Math.PI * 2, d = i == 0 ? 0 : 0.11 + rnd.nextDouble() * 0.1;
				lobes[i][0] = Math.cos(a) * d;
				lobes[i][1] = Math.sin(a) * d * 0.85 + (i == 0 ? 0.03 : 0);
				lobes[i][2] = i == 0 ? 0.34 : 0.19 + rnd.nextDouble() * 0.09;
			}
			int ox = (v % 2) * S, oy = (v / 2) * S;
			double lx = -0.48, ly = -0.58, lz = 0.66;   // lumière en haut à gauche, vers l'avant
			for (int y = 0; y < S; y++) {
				for (int x = 0; x < S; x++) {
					double px = (x + 0.5) / S - 0.5, py = (y + 0.5) / S - 0.5;
					// bord déformé par le bruit : la bouffée s'effiloche
					double wx = px + (fbm((x + 0.5) / S, (y + 0.5) / S, 4, 4, 31 + v) - 0.5) * 0.1;
					double wy = py + (fbm((x + 0.5) / S, (y + 0.5) / S, 4, 4, 77 + v) - 0.5) * 0.1;
					// chaque lobe est une petite sphère : celui qui est devant donne la normale (cumulus bosselé)
					double cover = 0, wsum = 0, lsum = 0;
					for (int i = 0; i < n; i++) {
						double[] l = lobes[i];
						double dx = (wx - l[0]) / l[2], dy = (wy - l[1]) / l[2];
						double rr = dx * dx + dy * dy;
						double q = 1 - Math.sqrt(rr);
						if (q <= 0) {
							continue;
						}
						cover = Math.max(cover, q);
						double h = Math.sqrt(Math.max(0, 1 - rr));
						double nl = dx * lx + dy * ly + h * lz;
						double wgt = Math.exp(8 * (h * l[2] + (i == 0 ? 0 : 0.04)));
						wsum += wgt;
						lsum += wgt * nl;
					}
					double fine = fbm((x + 0.5) / S, (y + 0.5) / S, 8, 3, 113 + v);
					// ombrage doux (pas de croissants sombres entre les lobes) : fumée, pas chou-fleur
					double lit = wsum > 0 ? 0.62 + 0.36 * (lsum / wsum) : 0.6;
					lit -= 0.2 * smooth(-0.1, 0.42, py);   // le bas de la bouffée est dans l'ombre
					lit += (fine - 0.5) * 0.08;
					double[] c = shade(Math.max(0, Math.min(1, lit)));
					double a = smooth(0.0, 0.5, cover) * (0.78 + 0.22 * fine);
					// bord du carré toujours transparent
					double ex = Math.min(Math.min(x, S - 1 - x), Math.min(y, S - 1 - y)) / 6.0;
					a *= Math.min(1, ex);
					img.setRGB(ox + x, oy + y, argb(a, c[0], c[1], c[2]));
				}
			}
		}
		ImageIO.write(img, "png", OUT.resolve("logia_puff.png").toFile());
	}

	// ------------------------------------------------------------------ voile de fumée qui se répète

	static void wisp() throws Exception {
		int S = 128;
		BufferedImage img = new BufferedImage(S, S, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < S; y++) {
			for (int x = 0; x < S; x++) {
				double u = (x + 0.5) / S, v = (y + 0.5) / S;
				// filaments : bruit étiré le long de u, déformé par un second bruit (volutes)
				double warp = fbm(u, v, 3, 3, 5) - 0.5;
				double f1 = fbm(u + warp * 0.35, v * 1.0 + warp * 0.25, 4, 5, 11);
				double f2 = fbm(u * 1.0 - warp * 0.2, v + warp * 0.4, 2, 4, 23);
				double dens = smooth(0.32, 0.78, f1 * 0.65 + f2 * 0.45);
				double lit = 0.45 + 0.6 * (fbm(u, v, 4, 3, 41) - 0.5) + 0.45 * dens;
				double[] c = shade(Math.max(0, Math.min(1, lit)));
				double a = 0.25 + 0.75 * dens;
				img.setRGB(x, y, argb(a, c[0], c[1], c[2]));
			}
		}
		ImageIO.write(img, "png", OUT.resolve("logia_wisp.png").toFile());
	}

}
