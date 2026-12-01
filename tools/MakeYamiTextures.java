/*
 * Yami Yami no Mi : génère les textures, icônes et modèles 3D des effets de ténèbres.
 *
 *   java tools/MakeYamiTextures.java        (depuis la racine du projet)
 *
 * Produit :
 *   - textures/item/yami_yami_no_mi.png        le fruit : le logo tools/yami/logo_yami_yami_no_mi.png, recadré et réduit
 *   - (icônes du HUD : ce sont maintenant les logos de l'utilisateur, voir tools/CutYamiLogos.java ; plus générées ici)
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
	// ténèbres de l'animé : noir d'encre, grain gris en pointillé sur les bords (pas de violet)
	static final double[] BLACK = {0.03, 0.03, 0.035};
	static final double[] SHADE = {0.09, 0.09, 0.1};
	static final double[] GRAIN = {0.24, 0.24, 0.27};
	static final double[] GRAIN_LIGHT = {0.4, 0.4, 0.44};

	public static void main(String[] args) throws Exception {
		for (Path p : new Path[] {ITEM_TEX, GUI, PARTICLE_TEX, PARTICLES, FX_TEX, MODELS, ITEMS}) {
			Files.createDirectories(p);
		}
		fruit();
		// icons(); : les icônes du HUD viennent des logos de l'utilisateur (tools/CutYamiLogos.java)
		particles();
		fxTextures();
		vortexTextures();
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

	/** Taille de la texture du fruit (puissance de deux). */
	static final int FRUIT_SIZE = 128;

	/**
	 * Le fruit : le logo fourni (tools/yami/logo_yami_yami_no_mi.png, fond déjà transparent) n'est PAS redessiné : il est
	 * seulement recadré sur sa partie visible, centré dans un carré et réduit en FRUIT_SIZE x FRUIT_SIZE (moyenne des
	 * pixels, puis alpha net : les objets de Minecraft n'ont pas de transparence partielle).
	 */
	static void fruit() throws Exception {
		BufferedImage logo = ImageIO.read(Path.of(System.getProperty("user.dir")).resolve("tools/yami/logo_yami_yami_no_mi.png").toFile());
		int minX = logo.getWidth(), minY = logo.getHeight(), maxX = -1, maxY = -1;
		for (int y = 0; y < logo.getHeight(); y++) {
			for (int x = 0; x < logo.getWidth(); x++) {
				if ((logo.getRGB(x, y) >>> 24) > 16) {
					minX = Math.min(minX, x);
					minY = Math.min(minY, y);
					maxX = Math.max(maxX, x);
					maxY = Math.max(maxY, y);
				}
			}
		}
		int side = Math.max(maxX - minX + 1, maxY - minY + 1);
		int ox = minX - (side - (maxX - minX + 1)) / 2, oy = minY - (side - (maxY - minY + 1)) / 2;
		BufferedImage out = new BufferedImage(FRUIT_SIZE, FRUIT_SIZE, BufferedImage.TYPE_INT_ARGB);
		double cell = side / (double) FRUIT_SIZE;
		for (int y = 0; y < FRUIT_SIZE; y++) {
			for (int x = 0; x < FRUIT_SIZE; x++) {
				// moyenne de la zone source (couleurs pondérées par l'alpha)
				double a = 0, r = 0, g = 0, b = 0;
				int n = 0;
				for (int sy = (int) Math.floor(oy + y * cell); sy < (int) Math.floor(oy + (y + 1) * cell); sy++) {
					for (int sx = (int) Math.floor(ox + x * cell); sx < (int) Math.floor(ox + (x + 1) * cell); sx++) {
						n++;
						if (sx < 0 || sy < 0 || sx >= logo.getWidth() || sy >= logo.getHeight()) {
							continue;
						}
						int c = logo.getRGB(sx, sy);
						double ca = (c >>> 24) / 255.0;
						a += ca;
						r += ((c >> 16) & 255) * ca;
						g += ((c >> 8) & 255) * ca;
						b += (c & 255) * ca;
					}
				}
				if (n == 0 || a / n < 0.5) {
					continue;
				}
				out.setRGB(x, y, 0xFF000000 | (int) Math.round(r / a) << 16 | (int) Math.round(g / a) << 8 | (int) Math.round(b / a));
			}
		}
		save(out, ITEM_TEX.resolve("yami_yami_no_mi.png"));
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
		save(l, GUI.resolve("yami_3.png"));   // Liberation est sur V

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
		save(w, GUI.resolve("yami_2.png"));   // C (Tornade des Ténèbres)
	}

	// ------------------------------------------------------------------ particules

	/** Pointillé déterministe (grain de trame) : vrai pour une proportion "density" des pixels. */
	static boolean dot(int x, int y, long seed, double density) {
		return hash(x * 7 + 3, y * 13 + 5, 1 << 20, seed) < density;
	}

	/**
	 * Particules dans le style des ténèbres de Barbe Noire (animé) : formes noires déchiquetées, contour irrégulier,
	 * halo de grain gris en pointillé tout autour (32 x 32).
	 *  - yami_dark_0..5  : masses de ténèbres déchirées ;
	 *  - yami_flame_0..7 : flamme noire qui naît, s'étire en langue déchiquetée puis se disloque (images jouées dans
	 *                      l'ordre pendant la vie de la particule) ;
	 *  - yami_charge_0..1 : filet de ténèbres aspiré ;
	 *  - yami_spark_0..2 : grains gris qui s'éparpillent.
	 */
	static void particles() throws Exception {
		int n = 32;
		for (int i = 0; i < 6; i++) {
			BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
			long seed = 101 + i * 17;
			for (int y = 0; y < n; y++) {
				for (int x = 0; x < n; x++) {
					double dx = (x + 0.5 - 16) / 16.0, dy = (y + 0.5 - 16) / 16.0;
					double r = Math.sqrt(dx * dx + dy * dy), ang = Math.atan2(dy, dx);
					// bord déchiré : pointes aiguës + bruit
					double tears = (fbm(ang * 2.5 + 10, i * 3.0, 16, seed + 11) - 0.5) * 0.45;   // déchirures irrégulières
					double edge = 0.6 + tears + (fbm(x / 5.0, y / 5.0, 8, seed) - 0.5) * 0.25;
					if (r <= edge) {
						double[] c = fbm(x / 4.0, y / 4.0, 8, seed + 3) > 0.62 ? SHADE : BLACK;
						if (r > edge - 0.08 && dot(x, y, seed, 0.35)) {
							c = GRAIN;
						}
						px(img, x, y, argb(1, c));
					} else if (r <= edge + 0.22 && dot(x, y, seed + 9, 0.42 * (1 - (r - edge) / 0.22))) {
						px(img, x, y, argb(1, dot(x, y, seed + 2, 0.3) ? GRAIN_LIGHT : GRAIN));
					}
				}
			}
			save(img, PARTICLE_TEX.resolve("yami_dark_" + i + ".png"));
		}
		// flamme noire : 8 images (naissance -> langue de feu déchiquetée -> dislocation)
		for (int f = 0; f < 8; f++) {
			BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
			double life = f / 7.0;
			double height = 0.55 + 0.45 * Math.min(1.0, life * 3.0);          // la flamme s'étire
			double widthK = 0.9 - 0.4 * life;                                  // puis s'amincit
			double holes = Math.max(0.0, life - 0.55) * 1.6;                   // et se disloque
			long seed = 400 + f * 31;
			for (int y = 0; y < n; y++) {
				for (int x = 0; x < n; x++) {
					double u = (x + 0.5 - 16) / 16.0;          // -1..1
					double v = (31.5 - y) / 32.0;              // 0 (bas) .. 1 (haut)
					if (v > height) {
						continue;
					}
					double hv = v / height;                    // 0..1 le long de la flamme
					// profil : base arrondie, pointe effilée ; elle ondule en montant
					double sway = Math.sin(hv * 4.2 + f * 0.9) * 0.18 * hv;
					double prof = Math.sin(Math.PI * Math.min(1.0, hv * 1.25 + 0.08)) * (1.0 - hv * 0.65) * 0.62 * widthK;
					double jag = (fbm(x / 3.5, y / 5.0 + f * 1.3, 10, seed) - 0.5) * 0.28;
					double du = Math.abs(u - sway);
					if (du <= prof + jag && fbm(x / 3.0 + f, y / 3.0, 11, seed + 5) > holes) {
						double[] c = BLACK;
						if (du > prof + jag - 0.1 && dot(x, y, seed, 0.4)) {
							c = GRAIN;
						}
						px(img, x, y, argb(1, c));
					} else if (du <= prof + jag + 0.18 && dot(x, y, seed + 7, 0.3 + holes * 0.2)) {
						px(img, x, y, argb(1, dot(x, y, seed + 1, 0.3) ? GRAIN_LIGHT : GRAIN));
					}
				}
			}
			save(img, PARTICLE_TEX.resolve("yami_flame_" + f + ".png"));
		}
		// filet aspiré : virgule noire allongée, grain sur les bords
		for (int i = 0; i < 2; i++) {
			BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
			for (int y = 0; y < n; y++) {
				for (int x = 0; x < n; x++) {
					double dx = (x + 0.5 - 16) / 16.0, dy = (y + 0.5 - 16) / 16.0;
					double e = Math.sqrt(dx * dx / (0.55 + i * 0.1) + dy * dy / 0.12);
					if (e < 0.75) {
						px(img, x, y, argb(1, e > 0.6 && dot(x, y, 61 + i, 0.4) ? GRAIN : BLACK));
					} else if (e < 1.0 && dot(x, y, 77 + i, 0.3)) {
						px(img, x, y, argb(1, GRAIN));
					}
				}
			}
			save(img, PARTICLE_TEX.resolve("yami_charge_" + i + ".png"));
		}
		// grains gris (trame qui s'éparpille)
		for (int i = 0; i < 3; i++) {
			BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
			Random rnd = new Random(900 + i);
			for (int k = 0; k < 14 - i * 3; k++) {
				double a = rnd.nextDouble() * Math.PI * 2, d = Math.sqrt(rnd.nextDouble()) * 12;
				int x = (int) (16 + Math.cos(a) * d), y = (int) (16 + Math.sin(a) * d);
				double[] c = rnd.nextDouble() < 0.35 ? GRAIN_LIGHT : rnd.nextDouble() < 0.5 ? GRAIN : BLACK;
				px(img, x, y, argb(1, c));
				if (rnd.nextDouble() < 0.4) {
					px(img, x + 1, y, argb(1, c));
				}
			}
			save(img, PARTICLE_TEX.resolve("yami_spark_" + i + ".png"));
		}
		smoke();
		list("yami_dark", 6);
		list("yami_smoke", 6);
		list("yami_flame", 8);
		list("yami_charge", 2);
		list("yami_spark", 3);
	}

	/**
	 * Fumée noire de l'aura (32 x 32, 6 variantes), comme la colonne de ténèbres qui s'élève derrière Barbe Noire dans
	 * l'animé : nuage en lobes arrondis, noir-gris, chaque lobe éclairé en haut à gauche, creux plus sombres entre les
	 * lobes, bord net légèrement adouci.
	 */
	static void smoke() throws Exception {
		int n = 32;
		double[] base = {0.085, 0.085, 0.095}, light = {0.17, 0.17, 0.19}, lighter = {0.25, 0.25, 0.28}, crease = {0.035, 0.035, 0.04};
		for (int v = 0; v < 6; v++) {
			Random rnd = new Random(1200 + v * 7);
			int lobes = 5 + rnd.nextInt(3);
			double[][] c = new double[lobes][3];
			for (int i = 0; i < lobes; i++) {
				double a = rnd.nextDouble() * Math.PI * 2, d = i == 0 ? 0 : 4 + rnd.nextDouble() * 5;
				c[i][0] = 16 + Math.cos(a) * d;
				c[i][1] = 17 + Math.sin(a) * d * 0.8;
				c[i][2] = i == 0 ? 8.5 : 4.5 + rnd.nextDouble() * 3.0;
			}
			BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
			for (int y = 0; y < n; y++) {
				for (int x = 0; x < n; x++) {
					double px = x + 0.5, py = y + 0.5;
					int best = -1, second = -1;
					double bv = -1e9, sv = -1e9;
					for (int i = 0; i < lobes; i++) {
						double val = c[i][2] - Math.hypot(px - c[i][0], py - c[i][1]);
						if (val > bv) {
							sv = bv;
							second = best;
							bv = val;
							best = i;
						} else if (val > sv) {
							sv = val;
							second = i;
						}
					}
					if (bv < 0) {
						continue;
					}
					double dx = (px - c[best][0]) / c[best][2], dy = (py - c[best][1]) / c[best][2];
					double lit = -(dx * 0.6 + dy * 0.8);                 // éclairé en haut à gauche
					double[] col = lit > 0.2 ? mix(light, lighter, smooth(0.45, 0.85, lit)) : mix(base, light, smooth(-0.2, 0.2, lit));
					if (second >= 0 && sv > -0.8 && Math.abs(bv - sv) < 0.55) {
						col = mix(crease, base, 0.35);                    // creux entre deux lobes
					}
					double a = bv < 0.8 ? 0.55 + 0.45 * bv / 0.8 : 1.0;  // bord légèrement adouci
					px(img, x, y, argb(a, col));
				}
			}
			save(img, PARTICLE_TEX.resolve("yami_smoke_" + v + ".png"));
		}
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
		// disque du Black Hole et flaque de ténèbres sous les pieds (aura) : encre noire, style de l'animé
		inkPool("yami_pool", 1.0, 0.25, 21);
		inkPool("yami_puddle", 0.45, 0.6, 37);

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

	/**
	 * Flaque de ténèbres vue de dessus (128 x 128, 8 images animées) : encre noire au bord déchiré, coulures qui
	 * s'étirent et se rétractent, grain gris en pointillé sur le bord, éclaboussures autour ; spirale gris très sombre qui
	 * tourne vers le centre (forte pour le Black Hole, discrète pour la flaque de l'aura).
	 * @param spiral force de la spirale (0..1)  @param splash quantité de coulures et d'éclaboussures (0..1)
	 */
	static void inkPool(String name, double spiral, double splash, long seed) throws Exception {
		int n = 128, frames = 8;
		Random rnd = new Random(seed);
		int tendrils = 9 + (int) (splash * 8);
		double[] tAng = new double[tendrils], tLen = new double[tendrils], tPh = new double[tendrils];
		for (int i = 0; i < tendrils; i++) {
			tAng[i] = rnd.nextDouble() * Math.PI * 2;
			tLen[i] = 0.06 + rnd.nextDouble() * 0.16 * (0.5 + splash);
			tPh[i] = rnd.nextDouble() * Math.PI * 2;
		}
		int drops = (int) (splash * 26);
		double[][] dr = new double[drops][3];
		for (int i = 0; i < drops; i++) {
			double a = rnd.nextDouble() * Math.PI * 2, d = 0.84 + rnd.nextDouble() * 0.13;
			dr[i] = new double[] {Math.cos(a) * d, Math.sin(a) * d, 0.012 + rnd.nextDouble() * 0.03};
		}
		BufferedImage img = new BufferedImage(n, n * frames, BufferedImage.TYPE_INT_ARGB);
		for (int f = 0; f < frames; f++) {
			double ph = f / (double) frames * Math.PI * 2.0;
			for (int y = 0; y < n; y++) {
				for (int x = 0; x < n; x++) {
					double dx = (x + 0.5 - n / 2.0) / (n / 2.0), dy = (y + 0.5 - n / 2.0) / (n / 2.0);
					double r = Math.sqrt(dx * dx + dy * dy), ang = Math.atan2(dy, dx);
					// bord déchiré : bruit qui ondule + coulures qui s'étirent et se rétractent
					double edge = 0.74 + (fbm(Math.cos(ang) * 2 + 5 + Math.sin(ph) * 0.3, Math.sin(ang) * 2 + 5 + Math.cos(ph) * 0.3, 16, seed) - 0.5) * 0.16;
					for (int i = 0; i < tendrils; i++) {
						double da = Math.atan2(Math.sin(ang - tAng[i]), Math.cos(ang - tAng[i]));
						edge += tLen[i] * (0.65 + 0.35 * Math.sin(ph + tPh[i])) * Math.exp(-da * da / 0.004);
					}
					boolean in = r <= edge;
					boolean drop = false;
					if (!in) {
						for (double[] d : dr) {
							if (Math.hypot(dx - d[0], dy - d[1]) < d[2]) {
								drop = true;
								break;
							}
						}
					}
					int sx = x + f * 5, sy = y + f * 3;
					if (!in && !drop) {
						// grain qui déborde un peu du bord
						if (r <= edge + 0.04 && dot(sx, sy, seed, 0.35)) {
							img.setRGB(x, y + f * n, argb(1, GRAIN));
						}
						continue;
					}
					double[] c = BLACK;
					if (in) {
						double arm = Math.sin((ang + ph / 3.0) * 3 + Math.log(r + 0.05) * 5.0);
						double armT = smooth(0.6, 1.0, arm) * smooth(0.05, 0.3, r) * spiral;
						if (armT > 0.25) {
							c = dot(sx, sy, seed + 4, 0.18 * armT) ? GRAIN : SHADE;
						}
						double toEdge = edge - r;
						if (toEdge < 0.06 && dot(sx, sy, seed + 1, 0.55 * (1.0 - toEdge / 0.06))) {
							c = dot(sx, sy, seed + 2, 0.3) ? GRAIN_LIGHT : GRAIN;
						}
					}
					img.setRGB(x, y + f * n, argb(1, c));
				}
			}
		}
		save(img, FX_TEX.resolve(name + ".png"));
		write(FX_TEX.resolve(name + ".png.mcmeta"), "{\"animation\": {\"frametime\": 3, \"interpolate\": true}}\n");
	}

	// ------------------------------------------------------------------ tourbillon du Kurouzu

	/**
	 * Disques du tourbillon (128 x 128, 4 images animées) d'après le manga : lames noires épaisses, recourbées en
	 * spirale, au bord irrégulier comme un trait d'encre, qui se rejoignent au centre ; bords en grain gris pointillé
	 * comme les ténèbres de l'animé, pointes qui s'effilent en grain. Les vides entre les lames sont transparents.
	 *  - yami_vortex      : 7 lames, grande courbure (disques du milieu et de l'extérieur) ;
	 *  - yami_vortex_core : 5 lames très enroulées, plus de grain (disque au creux de la paume).
	 */
	static void vortexTextures() throws Exception {
		vortex("yami_vortex", 7, 2.3, 0.86, 0.35, 11);
		vortex("yami_vortex_core", 5, 3.6, 0.9, 0.7, 29);
	}

	static void vortex(String name, int blades, double curl, double width, double glow, long seed) throws Exception {
		int n = 128, frames = 4;
		BufferedImage img = new BufferedImage(n, n * frames, BufferedImage.TYPE_INT_ARGB);
		for (int f = 0; f < frames; f++) {
			double ph = f / (double) frames;
			for (int y = 0; y < n; y++) {
				for (int x = 0; x < n; x++) {
					double dx = (x + 0.5 - n / 2.0) / (n / 2.0), dy = (y + 0.5 - n / 2.0) / (n / 2.0);
					double r = Math.sqrt(dx * dx + dy * dy);
					if (r > 1.0) {
						continue;
					}
					double th = Math.atan2(dy, dx);
					// angle "déroulé" : les lames se recourbent en s'éloignant du centre
					double spiral = th - curl * Math.pow(r, 0.85);
					double sector = 2 * Math.PI / blades;
					double local = ((spiral % sector) + sector) % sector - sector / 2.0;   // -sector/2 .. sector/2
					// bord irrégulier (encre) qui ondule d'une image à l'autre
					double rough = (fbm(th * 2.0 + ph * 4.0, r * 6.0 + ph * 3.0, 16, seed) - 0.5) * 0.35;
					double taper = Math.pow(Math.max(0.0, 1.0 - Math.pow(r, 1.6)), 0.55);
					double half = sector / 2.0 * width * taper * (1.0 + rough);
					// lame en croissant : plus épaisse du côté arrière (local < 0)
					double lo = -half * 1.15, hi = half * 0.75;
					boolean core = r < 0.17 + rough * 0.05;
					boolean inBlade = local >= lo && local <= hi;
					if (!core && !inBlade) {
						continue;
					}
					double[] c = BLACK;
					double a = 1.0;
					int sx = x + f * 3, sy = y + f * 5;   // le grain bouge d'une image à l'autre
					if (!core) {
						// bords : grain gris en pointillé (trame de l'animé) ; reflet sombre à l'intérieur de la lame
						double toEdge = (hi - local) * r * (n / 2.0);
						double toBack = (local - lo) * r * (n / 2.0);
						if (toEdge < 2.5 && dot(sx, sy, seed, 0.55 * (1.0 - toEdge / 2.5) + 0.1)) {
							c = dot(sx, sy, seed + 4, 0.3) ? GRAIN_LIGHT : GRAIN;
						} else if (toBack < 1.5 && dot(sx, sy, seed + 8, 0.35)) {
							c = GRAIN;
						} else if (fbm(x / 6.0, y / 6.0, 21, seed + 2) > 0.66) {
							c = SHADE;
						}
						// pointes : s'effilent en grain
						if (r > 0.82) {
							a = dot(sx, sy, seed + 6, 1.0 - (r - 0.82) / 0.18) ? 1.0 : 0.0;
						}
					} else if (r > 0.13 && dot(sx, sy, seed + 3, glow * 0.5)) {
						c = GRAIN;
					}
					if (a <= 0.0) {
						continue;
					}
					img.setRGB(x, y + f * n, argb(a, c));
				}
			}
		}
		save(img, FX_TEX.resolve(name + ".png"));
		write(FX_TEX.resolve(name + ".png.mcmeta"), "{\"animation\": {\"frametime\": 2, \"interpolate\": true}}\n");
	}

	// ------------------------------------------------------------------ modèles 3D

	static void models() throws Exception {
		// disque plat de 3 blocs de diamètre, centré (même principe que l'anneau du Moku Moku no Mi)
		write(MODELS.resolve("yami_pool.json"),
				"{\"textures\":{\"0\":\"minepiece:item/fx/yami_pool\",\"particle\":\"minepiece:item/fx/yami_pool\"},"
						+ "\"elements\":[{\"name\":\"disque\",\"from\":[-16.0,8.0,-16.0],\"to\":[32.0,8.0,32.0],"
						+ "\"faces\":{\"up\":{\"uv\":[0,0,16,16],\"texture\":\"#0\"},\"down\":{\"uv\":[0,16,16,0],\"texture\":\"#0\"}}}]}");
				write(MODELS.resolve("yami_puddle.json"),
				"{\"textures\":{\"0\":\"minepiece:item/fx/yami_puddle\",\"particle\":\"minepiece:item/fx/yami_puddle\"},"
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
		// disques du tourbillon : plan vertical de 2 blocs, face à l'axe +Z (dirigé vers la cible par la rotation de l'entité)
		for (String m : new String[] {"yami_vortex", "yami_vortex_core"}) {
			write(MODELS.resolve(m + ".json"),
					"{\"textures\":{\"0\":\"minepiece:item/fx/" + m + "\",\"particle\":\"minepiece:item/fx/" + m + "\"},"
							+ "\"elements\":[{\"name\":\"disque\",\"from\":[-8.0,-8.0,8.0],\"to\":[24.0,24.0,8.0],"
							+ "\"faces\":{\"north\":{\"uv\":[16,0,0,16],\"texture\":\"#0\"},\"south\":{\"uv\":[0,0,16,16],\"texture\":\"#0\"}}}]}");
		}
		for (String m : new String[] {"yami_pool", "yami_puddle", "yami_orb", "yami_vortex", "yami_vortex_core"}) {
			write(ITEMS.resolve(m + ".json"), "{\n \"model\": {\n  \"type\": \"minecraft:model\",\n  \"model\": \"minepiece:item/fx/" + m + "\"\n }\n}\n");
		}
		// objet du fruit
		Path items = ASSETS.resolve("items");
		Path itemModels = ASSETS.resolve("models/item");
		write(items.resolve("yami_yami_no_mi.json"), "{\n \"model\": {\n  \"type\": \"minecraft:model\",\n  \"model\": \"minepiece:item/yami_yami_no_mi\"\n }\n}\n");
		write(itemModels.resolve("yami_yami_no_mi.json"), "{\n\t\"parent\": \"minecraft:item/generated\",\n\t\"textures\": {\n\t\t\"layer0\": \"minepiece:item/yami_yami_no_mi\"\n\t}\n}\n");
	}
}
