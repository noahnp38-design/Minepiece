/*
 * Yami Yami no Mi : génère les textures, icônes et modèles 3D des effets de ténèbres.
 *
 *   java tools/MakeYamiTextures.java        (depuis la racine du projet)
 *
 * Produit :
 *   - textures/item/yami_yami_no_mi.png        le fruit (16 x 16) : violet sombre à spirales, tige recourbée
 *   - textures/gui/fruit/yami_0..3.png         icônes des techniques (Kurouzu, Black Hole, Liberation, Black World)
 *   - textures/particle/yami_*.png             particules (masse de ténèbres, aspiration, éclat violet) 16 x 16
 *   - particles/yami_*.json                    listes d'images des particules
 *   - textures/item/fx/yami_pool.png (+mcmeta) disque de ténèbres animé du Black Hole (8 images)
 *   - textures/item/fx/yami_orb.png (+mcmeta)  singularité du Black World (4 images)
 *   - models/item/fx/yami_*.json + items/fx/yami_*.json   modèles 3D (disque plat, sphère de cubes)
 *
 * Tout est dessiné / construit ici (aucune ressource externe). Les ténèbres de Barbe Noire : noir d'encre, reflets et
 * liserés violets, volutes en spirale.
 */
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Random;
import javax.imageio.ImageIO;

public class MakeYamiTextures {
	static final Path ASSETS = Path.of(System.getProperty("user.dir")).resolve("src/client/resources/assets/minepiece");
	static final Path ITEM_TEX = ASSETS.resolve("textures/item");
	static final Path GUI = ASSETS.resolve("textures/gui/fruit");
	static final Path PARTICLE_TEX = ASSETS.resolve("textures/particle");
	static final Path PARTICLES = ASSETS.resolve("particles");
	static final Path FX_TEX = ASSETS.resolve("textures/item/fx");
	static final Path MODELS = ASSETS.resolve("models/item/fx");
	static final Path ITEMS = ASSETS.resolve("items/fx");

	// palette
	static final double[] INK = {0.035, 0.02, 0.06};
	static final double[] DEEP = {0.11, 0.05, 0.19};
	static final double[] PURPLE = {0.36, 0.17, 0.58};
	static final double[] VIOLET = {0.6, 0.36, 0.95};
	static final double[] GLOW = {0.84, 0.7, 1.0};

	public static void main(String[] args) throws Exception {
		for (Path p : new Path[] {ITEM_TEX, GUI, PARTICLE_TEX, PARTICLES, FX_TEX, MODELS, ITEMS}) {
			Files.createDirectories(p);
		}
		fruit();
		icons();
		particles();
		fxTextures();
		models();
		System.out.println("Textures et modèles Yami Yami générés.");
	}

	// ------------------------------------------------------------------ outils

	static int argb(double a, double r, double g, double b) {
		return clamp255(a) << 24 | clamp255(r) << 16 | clamp255(g) << 8 | clamp255(b);
	}

	static int argb(double a, double[] c) {
		return argb(a, c[0], c[1], c[2]);
	}

	static int clamp255(double v) {
		return (int) Math.round(Math.max(0, Math.min(1, v)) * 255);
	}

	static double[] mix(double[] a, double[] b, double t) {
		t = Math.max(0, Math.min(1, t));
		return new double[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
	}

	static double smooth(double e0, double e1, double x) {
		double t = Math.max(0, Math.min(1, (x - e0) / (e1 - e0)));
		return t * t * (3 - 2 * t);
	}

	static void save(BufferedImage img, Path file) throws Exception {
		ImageIO.write(img, "png", file.toFile());
	}

	static void write(Path file, String text) throws Exception {
		Files.writeString(file, text);
	}

	/** Bruit de valeur lissé, périodique (période p), dans [0, 1]. */
	static double vnoise(double x, double y, int p, long seed) {
		int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y);
		double fx = x - x0, fy = y - y0;
		double sx = fx * fx * (3 - 2 * fx), sy = fy * fy * (3 - 2 * fy);
		double a = hash(x0, y0, p, seed), b = hash(x0 + 1, y0, p, seed);
		double c = hash(x0, y0 + 1, p, seed), d = hash(x0 + 1, y0 + 1, p, seed);
		return (a + (b - a) * sx) + ((c + (d - c) * sx) - (a + (b - a) * sx)) * sy;
	}

	static double hash(int x, int y, int p, long seed) {
		x = Math.floorMod(x, p);
		y = Math.floorMod(y, p);
		long h = seed * 0x9E3779B97F4A7C15L + x * 0xC2B2AE3D27D4EB4FL + y * 0x165667B19E3779F9L;
		h ^= h >>> 29;
		h *= 0xBF58476D1CE4E5B9L;
		h ^= h >>> 32;
		return (h & 0xFFFFFF) / (double) 0xFFFFFF;
	}

	static double fbm(double x, double y, int p, long seed) {
		return vnoise(x, y, p, seed) * 0.6 + vnoise(x * 2, y * 2, p * 2, seed + 7) * 0.3 + vnoise(x * 4, y * 4, p * 4, seed + 13) * 0.1;
	}

	static void px(BufferedImage img, int x, int y, int c) {
		if (x >= 0 && y >= 0 && x < img.getWidth() && y < img.getHeight()) {
			img.setRGB(x, y, c);
		}
	}

	// ------------------------------------------------------------------ fruit

	/**
	 * Le fruit (64 x 64), d'après le logo fourni : une baie ronde violet vif faite de lobes en goutte (pointe vers le
	 * haut à droite), chacun marqué d'une spirale sombre et d'un reflet, cernés de violet très foncé ; trois feuilles
	 * vertes au sommet (une à gauche, une petite au centre, une longue qui se recourbe vers la droite).
	 */
	static void fruit() throws Exception {
		int n = 64;
		int[] img = new int[n * n];
		double[] base = {0.6, 0.12, 0.76}, light = {0.76, 0.3, 0.9}, hi = {0.96, 0.75, 1.0}, shade = {0.4, 0.05, 0.56};
		double[] line = {0.2, 0.02, 0.29};
		// feuilles (derrière les lobes du haut)
		leaf(img, n, 31, 21, 6, 15, 14, 21, 5.5);      // gauche
		leaf(img, n, 31, 17, 27, 2, 24, 9, 4.0);       // centre
		leaf(img, n, 32, 18, 59, 25, 49, 3, 5.5);      // longue, vers la droite
		stem(img, n);
		// lobes, du fond (haut) vers l'avant (bas)
		double cx = 32, cy = 40, R = 23.0;
		double[][] lobes = {
				{27, 23, 6.5}, {40, 22, 6.5}, {51, 27, 5},
				{14, 32, 6.5}, {26, 31, 7.5}, {39, 32, 7.5}, {51, 35, 6.5},
				{10, 41, 5.5}, {21, 41, 7.5}, {34, 41, 8}, {47, 43, 7.5}, {56, 44, 4.5},
				{15, 51, 7}, {28, 51, 8}, {41, 52, 8}, {53, 51, 5.5},
				{22, 58, 6.5}, {35, 59, 6.5}, {47, 58, 6}};
		// spirale « @ » (1 = trait sombre), posée sur la partie visible de chaque lobe
		int[][] spiral = {
				{0, 1, 1, 1, 0},
				{1, 0, 0, 0, 1},
				{1, 0, 1, 0, 1},
				{1, 0, 1, 1, 0},
				{0, 1, 0, 0, 0}};
		int[][] spiralSmall = {
				{1, 1, 1},
				{1, 0, 1},
				{1, 1, 0}};
		// propriétaire de chaque pixel (indice du lobe visible, -1 : rien ou contour) : la spirale et le reflet sont posés
		// ensuite sur la partie VISIBLE de chaque lobe
		int[] owner = new int[n * n];
		java.util.Arrays.fill(owner, -1);
		for (int li = 0; li < lobes.length; li++) {
			double[] l = lobes[li];
			double lx = l[0], ly = l[1], lr = l[2];
			double tip = Math.toRadians(-55);   // pointe de la goutte : vers le haut à droite
			for (int y = 0; y < n; y++) {
				for (int x = 0; x < n; x++) {
					double px = x + 0.5, py = y + 0.5;
					// la baie reste ronde
					if (Math.hypot(px - cx, py - cy) > R) {
						continue;
					}
					double dx = px - lx, dy = py - ly, d = Math.hypot(dx, dy);
					double a = Math.atan2(dy, dx);
					double bulge = Math.pow(Math.max(0, Math.cos(a - tip)), 10) * 0.75;
					double edge = lr * (1 + bulge);
					if (d > edge) {
						continue;
					}
					int idx = y * n + x;
					if (d > edge - 1.15) {
						img[idx] = argb(1, line);
						owner[idx] = -1;
						continue;
					}
					owner[idx] = li;
					// volume : clair en haut à gauche, sombre en bas à droite
					double lit = 0.5 - (dx * 0.55 + dy * 0.85) / (lr * 2.0);
					double[] c = lit > 0.55 ? mix(base, light, (lit - 0.55) * 2.2) : mix(shade, base, Math.min(1, lit * 1.8 + 0.1));
					img[idx] = argb(1, c);
				}
			}
		}
		for (int li = 0; li < lobes.length; li++) {
			double sumX = 0, sumY = 0;
			int count = 0;
			for (int y = 0; y < n; y++) {
				for (int x = 0; x < n; x++) {
					if (owner[y * n + x] == li) {
						sumX += x;
						sumY += y;
						count++;
					}
				}
			}
			if (count < 8) {
				continue;
			}
			double mx = sumX / count, my = sumY / count;
			int[][] sp = count >= 40 ? spiral : spiralSmall;
			int sx = (int) Math.round(mx + 0.4 - sp.length / 2.0), sy = (int) Math.round(my + 0.2 - sp.length / 2.0);
			for (int yy = 0; yy < sp.length; yy++) {
				for (int xx = 0; xx < sp.length; xx++) {
					int x = sx + xx, y = sy + yy;
					if (sp[yy][xx] == 1 && x >= 0 && y >= 0 && x < n && y < n && owner[y * n + x] == li) {
						img[y * n + x] = argb(1, line);
					}
				}
			}
			// reflet : petit trait clair en haut à gauche de la partie visible
			int hx = (int) Math.round(mx - sp.length / 2.0 - 1.5), hy = (int) Math.round(my - sp.length / 2.0 - 1.0);
			int[][] glint = {{0, 1}, {1, 0}, {2, 0}, {0, 2}};
			for (int[] g : glint) {
				int x = hx + g[0], y = hy + g[1];
				if (x >= 0 && y >= 0 && x < n && y < n && owner[y * n + x] == li) {
					img[y * n + x] = argb(1, g[1] == 2 ? mix(hi, light, 0.5) : hi);
				}
			}
		}
		// contour extérieur sombre
		int[] out = img.clone();
		int outline = argb(1, 0.13, 0.01, 0.18);
		for (int y = 0; y < n; y++) {
			for (int x = 0; x < n; x++) {
				if ((img[y * n + x] >>> 24) != 0) {
					continue;
				}
				boolean near = false;
				for (int[] o : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
					int xx = x + o[0], yy = y + o[1];
					if (xx >= 0 && yy >= 0 && xx < n && yy < n && (img[yy * n + xx] >>> 24) != 0) {
						near = true;
					}
				}
				if (near) {
					out[y * n + x] = outline;
				}
			}
		}
		BufferedImage bi = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		bi.setRGB(0, 0, n, n, out, 0, n);
		save(bi, ITEM_TEX.resolve("yami_yami_no_mi.png"));
	}

	static void set(int[] img, int n, int x, int y, int c) {
		if (x >= 0 && y >= 0 && x < n && y < n && (img[y * n + x] >>> 24) != 0) {
			img[y * n + x] = c;
		}
	}

	/** Feuille le long d'une courbe de Bézier (x0,y0) -> (x1,y1), point de contrôle (qx,qy) : clair dessus, nervure. */
	static void leaf(int[] img, int n, double x0, double y0, double x1, double y1, double qx, double qy, double width) {
		double[] dark = {0.12, 0.33, 0.05}, base = {0.27, 0.6, 0.12}, light = {0.55, 0.85, 0.25}, vein = {0.18, 0.45, 0.08};
		int steps = 160;
		for (int y = 0; y < n; y++) {
			for (int x = 0; x < n; x++) {
				double px = x + 0.5, py = y + 0.5;
				double best = 1e9, side = 0, bt = 0;
				for (int i = 0; i <= steps; i++) {
					double t = i / (double) steps, u = 1 - t;
					double bx = u * u * x0 + 2 * u * t * qx + t * t * x1, by = u * u * y0 + 2 * u * t * qy + t * t * y1;
					double d = Math.hypot(px - bx, py - by);
					if (d < best) {
						best = d;
						bt = t;
						double tx = 2 * u * (qx - x0) + 2 * t * (x1 - qx), ty = 2 * u * (qy - y0) + 2 * t * (y1 - qy);
						side = (px - bx) * -ty + (py - by) * tx;   // signe : côté de la courbe
					}
				}
				double w = width * Math.pow(Math.sin(Math.PI * Math.min(1, bt * 1.08 + 0.04)), 0.8);
				if (best > w) {
					continue;
				}
				double[] c;
				if (best > w - 1.0) {
					c = new double[] {0.07, 0.17, 0.03};
				} else if (best < 0.6 && bt > 0.12 && bt < 0.85) {
					c = vein;
				} else {
					c = side < 0 ? mix(base, light, 1 - best / w) : mix(dark, base, 0.4 + 0.6 * (1 - best / w));
				}
				img[y * n + x] = argb(1, c);
			}
		}
	}

	/** Petite tige au centre, d'où partent les feuilles. */
	static void stem(int[] img, int n) {
		int c = argb(1, 0.2, 0.45, 0.08), o = argb(1, 0.07, 0.17, 0.03);
		for (int y = 14; y <= 21; y++) {
			img[y * n + 30] = o;
			img[y * n + 31] = c;
			img[y * n + 32] = c;
			img[y * n + 33] = o;
		}
	}

	// ------------------------------------------------------------------ icônes des techniques

	static void icons() throws Exception {
		// 0 : Kurouzu — vortex en spirale aspiré vers une main (point lumineux)
		BufferedImage k = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 16; y++) {
			for (int x = 0; x < 16; x++) {
				double dx = x + 0.5 - 8, dy = y + 0.5 - 8, r = Math.sqrt(dx * dx + dy * dy);
				if (r > 7.6) {
					continue;
				}
				double ang = Math.atan2(dy, dx);
				double arm = Math.sin(ang * 2 - r * 0.95);
				double t = smooth(0.25, 0.9, arm) * smooth(7.6, 5.5, r);
				if (t > 0.05) {
					double[] c = mix(PURPLE, VIOLET, smooth(6, 1, r));
					px(k, x, y, argb(0.35 + 0.65 * t, c));
				} else if (r < 6.5) {
					px(k, x, y, argb(0.85, INK));
				}
			}
		}
		for (int y = 6; y <= 9; y++) {
			for (int x = 6; x <= 9; x++) {
				double d = Math.hypot(x + 0.5 - 8, y + 0.5 - 8);
				px(k, x, y, argb(1, d < 1.2 ? GLOW : INK));
			}
		}
		save(k, GUI.resolve("yami_0.png"));

		// 1 : Black Hole — disque noir au sol (ellipse), liseré violet, volutes qui montent
		BufferedImage h = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 16; y++) {
			for (int x = 0; x < 16; x++) {
				double dx = (x + 0.5 - 8) / 7.4, dy = (y + 0.5 - 11) / 3.4, r = Math.sqrt(dx * dx + dy * dy);
				if (r <= 1.0) {
					double[] c = r > 0.82 ? mix(PURPLE, VIOLET, (r - 0.82) / 0.18) : mix(INK, DEEP, Math.max(0, r - 0.4));
					px(h, x, y, argb(1, c));
				}
			}
		}
		int[][] wisps = {{4, 7}, {4, 6}, {5, 5}, {5, 4}, {8, 6}, {8, 5}, {7, 4}, {7, 3}, {8, 2}, {11, 7}, {11, 6}, {12, 5}, {11, 4}};
		for (int[] w : wisps) {
			px(h, w[0], w[1], argb(0.9, w[1] < 4 ? VIOLET : DEEP));
		}
		px(h, 8, 11, argb(1, GLOW));
		save(h, GUI.resolve("yami_1.png"));

		// 2 : Liberation — brèche de ténèbres qui crache des débris (blocs)
		BufferedImage l = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 16; y++) {
			for (int x = 0; x < 16; x++) {
				double dx = (x + 0.5 - 4) / 3.3, dy = (y + 0.5 - 8) / 6.0, r = Math.sqrt(dx * dx + dy * dy);
				if (r <= 1.0) {
					px(l, x, y, argb(1, r > 0.75 ? mix(PURPLE, VIOLET, (r - 0.75) * 4) : INK));
				}
			}
		}
		int[][] blocks = {{9, 3, 0}, {12, 6, 1}, {10, 9, 2}, {13, 11, 0}, {8, 12, 1}};
		double[][] blockCol = {{0.5, 0.5, 0.52}, {0.55, 0.4, 0.25}, {0.38, 0.36, 0.4}};
		for (int[] b : blocks) {
			double[] c = blockCol[b[2]];
			for (int yy = 0; yy < 2; yy++) {
				for (int xx = 0; xx < 2; xx++) {
					px(l, b[0] + xx, b[1] + yy, argb(1, xx + yy == 0 ? mix(c, new double[] {1, 1, 1}, 0.3) : c));
				}
			}
			px(l, b[0] - 1, b[1] + 1, argb(0.7, DEEP));   // traînée
		}
		save(l, GUI.resolve("yami_2.png"));

		// 3 : Black World — singularité noire, halo violet et rayons
		BufferedImage w = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 16; y++) {
			for (int x = 0; x < 16; x++) {
				double dx = x + 0.5 - 8, dy = y + 0.5 - 8, r = Math.sqrt(dx * dx + dy * dy);
				double ang = Math.atan2(dy, dx);
				double ray = Math.pow(Math.max(0, Math.cos(ang * 4)), 6) * smooth(7.8, 4.0, r);
				if (r < 3.6) {
					px(w, x, y, argb(1, r > 2.9 ? VIOLET : INK));
				} else if (r < 5.2) {
					px(w, x, y, argb(0.75 * smooth(5.2, 3.6, r) + 0.15, PURPLE));
				} else if (ray > 0.15) {
					px(w, x, y, argb(0.4 + 0.6 * ray, mix(PURPLE, GLOW, ray)));
				}
			}
		}
		px(w, 7, 7, argb(1, GLOW));
		save(w, GUI.resolve("yami_3.png"));
	}

	// ------------------------------------------------------------------ particules

	static void particles() throws Exception {
		// masse de ténèbres : 6 formes lobées, cœur noir, liseré violet diffus
		for (int i = 0; i < 6; i++) {
			BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
			long seed = 101 + i * 17;
			for (int y = 0; y < 16; y++) {
				for (int x = 0; x < 16; x++) {
					double dx = x + 0.5 - 8, dy = y + 0.5 - 8;
					double ang = Math.atan2(dy, dx);
					double edge = 5.9 + 0.55 * Math.sin(ang * (4 + i % 3) + i) + (fbm(x / 4.0, y / 4.0, 4, seed) - 0.5) * 1.6;
					double r = Math.sqrt(dx * dx + dy * dy);
					if (r > edge) {
						continue;
					}
					double rim = smooth(edge - 2.2, edge, r);
					double n = fbm(x / 3.0, y / 3.0, 6, seed + 3);
					double[] c = mix(INK, DEEP, n * 0.6);
					c = mix(c, PURPLE, rim * 0.75);
					double a = 1.0 - smooth(edge - 1.0, edge, r) * 0.85;
					px(img, x, y, argb(a, c));
				}
			}
			save(img, PARTICLE_TEX.resolve("yami_dark_" + i + ".png"));
		}
		// aspiration : petit noyau noir, halo violet
		for (int i = 0; i < 2; i++) {
			BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
			for (int y = 0; y < 16; y++) {
				for (int x = 0; x < 16; x++) {
					double r = Math.hypot(x + 0.5 - 8, y + 0.5 - 8);
					if (r < 3.5 + i) {
						px(img, x, y, argb(1, INK));
					} else if (r < 6.5 + i) {
						px(img, x, y, argb(0.85 * smooth(6.5 + i, 3.5 + i, r), PURPLE));
					}
				}
			}
			save(img, PARTICLE_TEX.resolve("yami_charge_" + i + ".png"));
		}
		// éclat : étoile violette lumineuse à 4 branches
		for (int i = 0; i < 3; i++) {
			BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
			double len = 6.5 - i;
			for (int y = 0; y < 16; y++) {
				for (int x = 0; x < 16; x++) {
					double dx = Math.abs(x + 0.5 - 8), dy = Math.abs(y + 0.5 - 8);
					double cross = Math.max(smooth(1.6, 0.0, dx) * smooth(len, 0, dy), smooth(1.6, 0.0, dy) * smooth(len, 0, dx));
					double core = smooth(3.0, 0.0, Math.hypot(dx, dy));
					double t = Math.max(cross, core);
					if (t > 0.04) {
						px(img, x, y, argb(t, mix(VIOLET, GLOW, core)));
					}
				}
			}
			save(img, PARTICLE_TEX.resolve("yami_spark_" + i + ".png"));
		}
		list("yami_dark", 6);
		list("yami_charge", 2);
		list("yami_spark", 3);
	}

	static void list(String name, int n) throws Exception {
		StringBuilder b = new StringBuilder("{\n \"textures\": [\n");
		for (int i = 0; i < n; i++) {
			b.append("  \"minepiece:").append(name).append('_').append(i).append('"').append(i < n - 1 ? ",\n" : "\n");
		}
		b.append(" ]\n}\n");
		write(PARTICLES.resolve(name + ".json"), b.toString());
	}

	// ------------------------------------------------------------------ textures des modèles 3D

	static void fxTextures() throws Exception {
		// disque de ténèbres (vu de dessus) : 8 images, bras de spirale violets qui tournent vers le centre
		int size = 64, frames = 8;
		BufferedImage pool = new BufferedImage(size, size * frames, BufferedImage.TYPE_INT_ARGB);
		for (int f = 0; f < frames; f++) {
			double phase = f / (double) frames * Math.PI * 2.0 / 3.0;   // 3 bras : 1/3 de tour par cycle = boucle parfaite
			for (int y = 0; y < size; y++) {
				for (int x = 0; x < size; x++) {
					double dx = (x + 0.5 - 32) / 32.0, dy = (y + 0.5 - 32) / 32.0;
					double r = Math.sqrt(dx * dx + dy * dy);
					double ang = Math.atan2(dy, dx);
					double wob = 0.035 * Math.sin(ang * 7 + f * 0.785) + 0.02 * Math.sin(ang * 13 - f * 0.785 * 2);
					double edge = 0.95 + wob;
					if (r > edge) {
						continue;
					}
					double arm = Math.sin((ang - phase) * 3 + Math.log(r + 0.05) * 5.0);
					double armT = smooth(0.55, 1.0, arm) * smooth(0.05, 0.35, r) * (1 - smooth(edge - 0.2, edge, r) * 0.5);
					double[] c = mix(INK, DEEP, smooth(0.2, 0.9, r) * 0.6);
					c = mix(c, PURPLE, armT * 0.8);
					double rim = smooth(edge - 0.12, edge - 0.02, r);
					c = mix(c, VIOLET, rim * 0.85);
					double a = 1.0 - smooth(edge - 0.03, edge, r) * 0.7;
					pool.setRGB(x, y + f * size, argb(a, c));
				}
			}
		}
		save(pool, FX_TEX.resolve("yami_pool.png"));
		write(FX_TEX.resolve("yami_pool.png.mcmeta"), "{\"animation\": {\"frametime\": 3, \"interpolate\": true}}\n");

		// singularité : 4 images, noir avec veines violettes qui palpitent
		int s = 16, of = 4;
		BufferedImage orb = new BufferedImage(s, s * of, BufferedImage.TYPE_INT_ARGB);
		for (int f = 0; f < of; f++) {
			for (int y = 0; y < s; y++) {
				for (int x = 0; x < s; x++) {
					double n = fbm(x / 4.0 + f * 0.25, y / 4.0, 4, 77);
					double vein = smooth(0.08, 0.0, Math.abs(n - 0.5)) * (0.6 + 0.4 * Math.sin(f * Math.PI / 2 + n * 6));
					double[] c = mix(INK, DEEP, n * 0.5);
					c = mix(c, VIOLET, vein * 0.8);
					orb.setRGB(x, y + f * s, argb(1, c));
				}
			}
		}
		save(orb, FX_TEX.resolve("yami_orb.png"));
		write(FX_TEX.resolve("yami_orb.png.mcmeta"), "{\"animation\": {\"frametime\": 5, \"interpolate\": true}}\n");
	}

	// ------------------------------------------------------------------ modèles 3D

	static void models() throws Exception {
		// disque plat de 3 blocs de diamètre, centré (même principe que l'anneau du Moku Moku no Mi)
		write(MODELS.resolve("yami_pool.json"),
				"{\"textures\":{\"0\":\"minepiece:item/fx/yami_pool\",\"particle\":\"minepiece:item/fx/yami_pool\"},"
						+ "\"elements\":[{\"name\":\"disque\",\"from\":[-16.0,8.0,-16.0],\"to\":[32.0,8.0,32.0],"
						+ "\"faces\":{\"up\":{\"uv\":[0,0,16,16],\"texture\":\"#0\"},\"down\":{\"uv\":[0,16,16,0],\"texture\":\"#0\"}}}]}");
		// sphère approchée : cube central + cubes tournés de 45° sur chaque axe
		StringBuilder b = new StringBuilder("{\"textures\":{\"0\":\"minepiece:item/fx/yami_orb\",\"particle\":\"minepiece:item/fx/yami_orb\"},\"elements\":[");
		String[][] rots = {{"y", "0"}, {"y", "45"}, {"x", "45"}, {"z", "45"}, {"x", "-22.5"}, {"z", "22.5"}};
		Random r = new Random(5);
		for (int i = 0; i < rots.length; i++) {
			double h = 4.6 - (i >= 4 ? 0.4 : 0);
			if (i > 0) {
				b.append(',');
			}
			b.append(String.format(Locale.ROOT,
					"{\"name\":\"boule_%d\",\"from\":[%.3f,%.3f,%.3f],\"to\":[%.3f,%.3f,%.3f],\"rotation\":{\"angle\":%s,\"axis\":\"%s\",\"origin\":[8,8,8]},\"faces\":{",
					i, 8 - h, 8 - h, 8 - h, 8 + h, 8 + h, 8 + h, rots[i][1].equals("0") ? "0" : rots[i][1], rots[i][0]));
			String[] faces = {"north", "south", "east", "west", "up", "down"};
			for (int k = 0; k < faces.length; k++) {
				int u = r.nextInt(8), v = r.nextInt(8);
				b.append(String.format(Locale.ROOT, "%s\"%s\":{\"uv\":[%d,%d,%d,%d],\"texture\":\"#0\"}", k > 0 ? "," : "", faces[k], u, v, u + 8, v + 8));
			}
			b.append("}}");
		}
		b.append("]}");
		write(MODELS.resolve("yami_orb.json"), b.toString());
		for (String m : new String[] {"yami_pool", "yami_orb"}) {
			write(ITEMS.resolve(m + ".json"), "{\n \"model\": {\n  \"type\": \"minecraft:model\",\n  \"model\": \"minepiece:item/fx/" + m + "\"\n }\n}\n");
		}
		// objet du fruit
		Path items = ASSETS.resolve("items");
		Path itemModels = ASSETS.resolve("models/item");
		write(items.resolve("yami_yami_no_mi.json"), "{\n \"model\": {\n  \"type\": \"minecraft:model\",\n  \"model\": \"minepiece:item/yami_yami_no_mi\"\n }\n}\n");
		write(itemModels.resolve("yami_yami_no_mi.json"), "{\n\t\"parent\": \"minecraft:item/generated\",\n\t\"textures\": {\n\t\t\"layer0\": \"minepiece:item/yami_yami_no_mi\"\n\t}\n}\n");
	}
}
