/*
 * Moku Moku no Mi : génère les textures et les modèles 3D des effets de fumée.
 *
 *   java tools/MakeMokuTextures.java        (depuis la racine du projet)
 *
 * Produit :
 *   - textures/particle/moku_*.png            particules (fumée épaisse, bouffée, traînée, volute, aspiration) 16 x 16
 *   - particles/moku_*.json                   listes d'images des particules
 *   - textures/item/fx/moku_smoke.png         fumée vivante (4 images animées) des modèles 3D
 *   - textures/item/fx/moku_ring.png          onde de fumée (anneau)
 *   - textures/item/fx/moku_snake.png         tête des serpents de fumée (yeux, gueule)
 *   - models/item/fx/moku_*.json + items/fx/moku_*.json   modèles 3D (bouffées, poing, tête de serpent, anneau)
 *
 * Tout est dessiné / construit ici (aucune ressource externe). Les particules imitent la fumée de Smoker dans l'anime :
 * lobes arrondis, blanc côté lumière, ombre gris bleuté en aplat.
 */
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import javax.imageio.ImageIO;

public class MakeMokuTextures {
	static final Path ASSETS = Path.of(System.getProperty("user.dir")).resolve("src/client/resources/assets/minepiece");
	static final Path PARTICLE_TEX = ASSETS.resolve("textures/particle");
	static final Path PARTICLES = ASSETS.resolve("particles");
	static final Path FX_TEX = ASSETS.resolve("textures/item/fx");
	static final Path MODELS = ASSETS.resolve("models/item/fx");
	static final Path ITEMS = ASSETS.resolve("items/fx");

	public static void main(String[] args) throws Exception {
		for (Path p : new Path[] {PARTICLE_TEX, PARTICLES, FX_TEX, MODELS, ITEMS}) {
			Files.createDirectories(p);
		}
		particles();
		fxTextures();
		models();
		System.out.println("Textures et modèles Moku Moku générés.");
	}

	// ------------------------------------------------------------------ outils

	static int argb(double a, double r, double g, double b) {
		return clamp255(a) << 24 | clamp255(r) << 16 | clamp255(g) << 8 | clamp255(b);
	}

	static int clamp255(double v) {
		return (int) Math.round(Math.max(0, Math.min(1, v)) * 255);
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

	/** Bruit fractal périodique sur une image de taille "size" (période = size). */
	static double fbm(double x, double y, int size, long seed, int octaves) {
		double sum = 0, amp = 0.5, norm = 0;
		int cells = 4;
		for (int o = 0; o < octaves; o++) {
			double f = cells / (double) size;
			sum += amp * vnoise(x * f, y * f, cells, seed + o * 31);
			norm += amp;
			amp *= 0.5;
			cells *= 2;
		}
		return sum / norm;
	}

	// ------------------------------------------------------------------ particules (fumée de dessin animé)

	static void particles() throws Exception {
		for (int i = 0; i < 6; i++) {
			save(anime(32, 1100 + i, 5 + i % 2, 0.0), PARTICLE_TEX.resolve("moku_smoke_" + i + ".png"));
			save(anime(32, 1500 + i, 7 + i % 2, 0.0), PARTICLE_TEX.resolve("moku_billow_" + i + ".png"));
		}
		for (int i = 0; i < 4; i++) {
			save(anime(32, 2100 + i, 6, 0.35), PARTICLE_TEX.resolve("moku_puff_" + i + ".png"));
			save(anime(16, 3100 + i, 3, 0.0), PARTICLE_TEX.resolve("moku_trail_" + i + ".png"));
			save(wisp(16, 4000 + i, i), PARTICLE_TEX.resolve("moku_wisp_" + i + ".png"));
		}
		for (int i = 0; i < 2; i++) {
			save(dot(16, i == 0 ? 3.2 : 2.2), PARTICLE_TEX.resolve("moku_charge_" + i + ".png"));
		}
		particleJson("moku_smoke", 6);
		particleJson("moku_billow", 6);
		particleJson("moku_puff", 4);
		particleJson("moku_trail", 4);
		particleJson("moku_wisp", 4);
		particleJson("moku_charge", 2);
	}

	/**
	 * Fumée de dessin animé (fumée de Smoker) : un gros lobe central et des lobes arrondis autour, comme un petit
	 * cumulus ; ombrage en aplats (cel shading) : blanc côté lumière (en haut à gauche), croissant d'ombre gris bleuté de
	 * l'autre côté de chaque lobe, bord un peu plus sombre ; bord lissé, rien ne touche le bord de l'image.
	 * outline : force du liseré (bouffées d'impact plus dessinées).
	 */
	static BufferedImage anime(int size, long seed, int lobes, double outline) {
		Random r = new Random(seed);
		double c = size / 2.0;
		double margin = size * 0.46;
		List<double[]> ls = new ArrayList<>();
		double r0 = size * (0.24 + r.nextDouble() * 0.04);
		ls.add(new double[] {c + (r.nextDouble() - 0.5) * size * 0.05, c + size * 0.03, r0});
		double start = r.nextDouble() * Math.PI * 2;
		for (int i = 0; i < lobes; i++) {
			double ang = start + i * Math.PI * 2 / lobes + (r.nextDouble() - 0.5) * 0.7;
			double rad = size * (0.13 + r.nextDouble() * 0.09);
			double dist = Math.min(r0 * (0.55 + r.nextDouble() * 0.45), margin - rad);
			// les lobes du bas sont plus plats (base de nuage), ceux du haut bombent
			double dy = Math.sin(ang) * dist * (Math.sin(ang) > 0 ? 0.7 : 1.0);
			ls.add(new double[] {c + Math.cos(ang) * dist, c + dy, rad});
		}
		double lx = -0.6, ly = -0.8;   // vers la lumière (haut gauche)
		BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < size; y++) {
			for (int x = 0; x < size; x++) {
				double px = x + 0.5, py = y + 0.5;
				double sd = Double.MAX_VALUE;
				boolean lit = false;
				for (double[] l : ls) {
					double d = Math.hypot(px - l[0], py - l[1]);
					sd = Math.min(sd, d - l[2]);
					double wob = (fbm(px * 2, py * 2, size * 2, seed + 3, 2) - 0.5) * 0.18 * l[2];
					double cx = l[0] + lx * 0.38 * l[2], cy = l[1] + ly * 0.38 * l[2];
					if (Math.hypot(px - cx, py - cy) < l[2] * 0.84 + wob) {
						lit = true;
					}
				}
				double a = Math.max(0, Math.min(1, -sd / 1.1 + 0.45));
				if (a <= 0.02) {
					continue;
				}
				double rr, gg, bb;
				if (lit) {
					rr = 1.0; gg = 1.0; bb = 1.0;
				} else {
					rr = 0.76; gg = 0.79; bb = 0.87;
				}
				// liseré : un peu plus sombre au bord de la silhouette
				double edge = Math.max(0, Math.min(1, (sd + 1.6) / 1.6));
				double dark = 1.0 - edge * (0.07 + outline * 0.25);
				img.setRGB(x, y, argb(a, rr * dark, gg * dark, bb * dark));
			}
		}
		return img;
	}

	static void particleJson(String name, int n) throws Exception {
		StringBuilder sb = new StringBuilder("{\n \"textures\": [\n");
		for (int i = 0; i < n; i++) {
			sb.append("  \"minepiece:").append(name).append('_').append(i).append('"').append(i + 1 < n ? ",\n" : "\n");
		}
		sb.append(" ]\n}\n");
		write(PARTICLES.resolve(name + ".json"), sb.toString());
	}

	/**
	 * Bouffée de fumée : union de "lumps" boules douces, bord rongé par le bruit ; blanche, ombrée en bas à droite
	 * (lumière en haut à gauche) ; outline = liseré gris clair (bouffées d'impact, style dessin animé).
	 */
	static BufferedImage blob(int size, long seed, int lumps, double rMin, double rMax, double opacity, boolean outline) {
		Random r = new Random(seed);
		double c = (size - 1) / 2.0;
		double[][] ls = new double[lumps][3];
		for (int i = 0; i < lumps; i++) {
			double ang = r.nextDouble() * Math.PI * 2;
			double dist = i == 0 ? 0 : (size * 0.12 + r.nextDouble() * size * 0.14);
			ls[i][0] = c + Math.cos(ang) * dist;
			ls[i][1] = c + Math.sin(ang) * dist;
			ls[i][2] = (i == 0 ? rMax : rMin + r.nextDouble() * (rMax - rMin)) * (size / 16.0) * 0.82;
		}
		double[][] field = new double[size][size];
		for (int y = 0; y < size; y++) {
			for (int x = 0; x < size; x++) {
				double f = -1;
				for (double[] l : ls) {
					double d = Math.hypot(x - l[0], y - l[1]) / l[2];
					f = Math.max(f, 1.0 - d);
				}
				// le bruit ne ronge que le bord des boules (aucun pixel isolé autour)
				f = f <= 0 ? 0 : f + (fbm(x, y, size, seed, 3) - 0.5) * 0.3;
				// masque radial : rien ne touche le bord de l'image (sinon on voit le carré de la particule)
				double edge = (size * 0.47 - Math.hypot(x - c, y - c)) / (size * 0.12);
				field[y][x] = f * Math.max(0.0, Math.min(1.0, edge));
			}
		}
		BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < size; y++) {
			for (int x = 0; x < size; x++) {
				double f = field[y][x];
				if (f <= 0.02) {
					continue;
				}
				double a = Math.min(1.0, f * 3.2) * opacity;
				// volume : clair en haut à gauche, gris doux en bas à droite, petits creux de bruit
				double light = 1.0 - 0.22 * ((x + y) / (double) (2 * size)) - 0.12 * (1.0 - Math.min(1.0, f * 2.0));
				light -= (fbm(x + 7, y + 3, size, seed + 9, 2) - 0.5) * 0.12;
				boolean edge = outline && f < 0.16;
				double g = edge ? 0.74 : Math.max(0.78, Math.min(1.0, light));
				img.setRGB(x, y, argb(edge ? Math.min(1, a * 1.2) : a, g, g, g * 1.01));
			}
		}
		return img;
	}

	/** Volute : trait courbe (morceau de spirale) qui s'amincit aux extrémités ; chaque image s'enroule un peu plus. */
	static BufferedImage wisp(int size, long seed, int frame) {
		BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
		double c = (size - 1) / 2.0;
		double[][] acc = new double[size][size];
		double turn = 2.4 + frame * 0.55;
		for (int s = 0; s <= 80; s++) {
			double t = s / 80.0;
			double ang = t * turn + frame * 0.6;
			double rad = (1.5 + t * 5.6) * (size / 16.0);
			double px = c + Math.cos(ang) * rad, py = c + Math.sin(ang) * rad;
			double w = (0.6 + 1.1 * Math.sin(t * Math.PI)) * (size / 16.0);
			for (int y = 0; y < size; y++) {
				for (int x = 0; x < size; x++) {
					double d = Math.hypot(x - px, y - py);
					if (d < w + 0.8) {
						acc[y][x] = Math.max(acc[y][x], Math.min(1.0, (w + 0.8 - d) / 1.2) * (0.35 + 0.65 * Math.sin(t * Math.PI)));
					}
				}
			}
		}
		for (int y = 0; y < size; y++) {
			for (int x = 0; x < size; x++) {
				if (acc[y][x] > 0.03) {
					double g = 0.9 + 0.1 * acc[y][x];
					img.setRGB(x, y, argb(acc[y][x] * 0.95, g, g, g));
				}
			}
		}
		return img;
	}

	/** Point lumineux doux (fumée aspirée). */
	static BufferedImage dot(int size, double radius) {
		BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
		double c = (size - 1) / 2.0;
		for (int y = 0; y < size; y++) {
			for (int x = 0; x < size; x++) {
				double d = Math.hypot(x - c, y - c) / radius;
				if (d < 1.0) {
					img.setRGB(x, y, argb(Math.pow(1.0 - d, 0.7), 1, 1, 1));
				}
			}
		}
		return img;
	}

	// ------------------------------------------------------------------ textures des modèles 3D (64 x 64)

	static void fxTextures() throws Exception {
		// fumée vivante : 4 images, le bruit "bouillonne" (décalé d'une image à l'autre), interpolé par le jeu
		BufferedImage smoke = new BufferedImage(64, 256, BufferedImage.TYPE_INT_ARGB);
		for (int f = 0; f < 4; f++) {
			BufferedImage frame = cloudy(64, 7000, f * 0.25);
			smoke.getGraphics().drawImage(frame, 0, f * 64, null);
		}
		save(smoke, FX_TEX.resolve("moku_smoke.png"));
		write(FX_TEX.resolve("moku_smoke.png.mcmeta"), "{\"animation\": {\"frametime\": 4, \"interpolate\": true}}\n");
		save(ring(64), FX_TEX.resolve("moku_ring.png"));
		save(snake(64), FX_TEX.resolve("moku_snake.png"));
	}

	/** Fumée blanche opaque à volutes grises douces ; "phase" fait glisser le bruit en boucle (animation). */
	static BufferedImage cloudy(int size, long seed, double phase) {
		BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
		double ox = Math.cos(phase * Math.PI * 2) * size * 0.25, oy = Math.sin(phase * Math.PI * 2) * size * 0.25;
		for (int y = 0; y < size; y++) {
			for (int x = 0; x < size; x++) {
				double n = fbm(x + ox, y + oy, size, seed, 4);
				double swirl = fbm(x * 1.0 + n * 18, y * 1.0 - n * 12, size, seed + 5, 3);
				// volutes grises bien marquées : les faces des modèles ont du relief (sinon blanc uni et plat)
				double g = 0.72 + 0.28 * Math.pow(swirl, 0.9);
				g = Math.min(1.0, g + (n > 0.62 ? (n - 0.62) * 0.4 : 0));
				img.setRGB(x, y, argb(1, g, g, Math.min(1, g * 1.015)));
			}
		}
		return img;
	}

	/** Anneau de fumée (onde de choc) : profil radial doux, bord rongé par le bruit ; le centre est vide. */
	static BufferedImage ring(int size) {
		BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
		double c = (size - 1) / 2.0;
		for (int y = 0; y < size; y++) {
			for (int x = 0; x < size; x++) {
				double d = Math.hypot(x - c, y - c) / c;
				double n = fbm(x, y, size, 9100, 3);
				double prof = Math.exp(-Math.pow((d - 0.78) / (0.11 + 0.05 * n), 2));
				double a = prof * (0.55 + 0.6 * n);
				if (a > 0.04) {
					double g = 0.86 + 0.14 * n;
					img.setRGB(x, y, argb(Math.min(1, a), g, g, g));
				}
			}
		}
		return img;
	}

	/**
	 * Tête de serpent : fumée blanche partout ; zone des yeux (u 0..4, v 12..16) : un œil sombre allongé à chaque
	 * extrémité ; zone de la gueule (u 4..8, v 12..16) : intérieur gris sombre.
	 */
	static BufferedImage snake(int size) {
		BufferedImage img = cloudy(size, 9300, 0.0);
		for (int y = 48; y < 64; y++) {
			for (int x = 0; x < 16; x++) {
				for (int e = 0; e < 2; e++) {
					double ex = e == 0 ? 4.0 : 11.0, ey = 55.5;
					double d = Math.hypot((x - ex) / 2.6, (y - ey) / 1.3);
					if (d < 1.0) {
						img.setRGB(x, y, argb(1, 0.18, 0.2, 0.24));
					} else if (d < 1.5) {
						img.setRGB(x, y, argb(1, 0.6, 0.62, 0.66));
					}
				}
			}
			for (int x = 16; x < 32; x++) {
				double g = 0.22 + 0.08 * fbm(x, y, size, 9400, 2);
				img.setRGB(x, y, argb(1, g, g * 0.95, g));
			}
		}
		return img;
	}

	// ------------------------------------------------------------------ modèles 3D

	/** Un cube du modèle (unités : 16 = 1 bloc), avec rotation optionnelle autour d'un axe. */
	record Box(String name, double[] from, double[] to, String axis, double angle, String[] faceUv) {}

	static void models() throws Exception {
		for (int i = 0; i < 3; i++) {
			model("moku_puff_" + (char) ('a' + i), "moku_smoke", puff(5000 + i * 17));
		}
		model("moku_fist", "moku_smoke", fist());
		model("moku_snake_head", "moku_snake", snakeHead());
		write(MODELS.resolve("moku_ring.json"), "{\"textures\":{\"0\":\"minepiece:item/fx/moku_ring\",\"particle\":\"minepiece:item/fx/moku_ring\"},"
				+ "\"elements\":[{\"name\":\"ring\",\"from\":[-16.0,8.0,-16.0],\"to\":[32.0,8.0,32.0],\"faces\":{"
				+ "\"up\":{\"uv\":[0,0,16,16],\"texture\":\"#0\"},\"down\":{\"uv\":[0,16,16,0],\"texture\":\"#0\"}}}]}\n");
		item("moku_ring");
	}

	static void item(String name) throws Exception {
		write(ITEMS.resolve(name + ".json"), "{\n \"model\": {\n  \"type\": \"minecraft:model\",\n  \"model\": \"minepiece:item/fx/" + name + "\"\n }\n}\n");
	}

	static void model(String name, String texture, List<Box> boxes) throws Exception {
		StringBuilder sb = new StringBuilder();
		sb.append("{\"textures\":{\"0\":\"minepiece:item/fx/").append(texture).append("\",\"particle\":\"minepiece:item/fx/")
				.append(texture).append("\"},\"elements\":[");
		String[] faces = {"north", "south", "east", "west", "up", "down"};
		for (int i = 0; i < boxes.size(); i++) {
			Box b = boxes.get(i);
			sb.append(i > 0 ? "," : "").append("{\"name\":\"").append(b.name()).append("\",\"from\":").append(vec(b.from()))
					.append(",\"to\":").append(vec(b.to()));
			if (b.axis() != null) {
				double[] o = {(b.from()[0] + b.to()[0]) / 2, (b.from()[1] + b.to()[1]) / 2, (b.from()[2] + b.to()[2]) / 2};
				sb.append(",\"rotation\":{\"angle\":").append(fmt(b.angle())).append(",\"axis\":\"").append(b.axis())
						.append("\",\"origin\":").append(vec(o)).append('}');
			}
			sb.append(",\"faces\":{");
			for (int f = 0; f < 6; f++) {
				sb.append(f > 0 ? "," : "").append('"').append(faces[f]).append("\":{\"uv\":").append(b.faceUv()[f]).append(",\"texture\":\"#0\"}");
			}
			sb.append("}}");
		}
		sb.append("]}\n");
		write(MODELS.resolve(name + ".json"), sb.toString());
		item(name);
	}

	static String vec(double[] v) {
		return "[" + fmt(v[0]) + "," + fmt(v[1]) + "," + fmt(v[2]) + "]";
	}

	static String fmt(double v) {
		return String.format(Locale.ROOT, "%.3f", v);
	}

	/** Six faces prises au hasard dans la zone de fumée (u, v 0..12). */
	static String[] smokeUv(Random r) {
		String[] uv = new String[6];
		for (int f = 0; f < 6; f++) {
			double u = r.nextInt(7), v = r.nextInt(7);
			uv[f] = "[" + fmt(u) + "," + fmt(v) + "," + fmt(u + 5) + "," + fmt(v + 5) + "]";
		}
		return uv;
	}

	static Box box(Random r, String name, double x0, double y0, double z0, double x1, double y1, double z1, String axis, double angle) {
		return new Box(name, new double[] {x0, y0, z0}, new double[] {x1, y1, z1}, axis, angle, smokeUv(r));
	}

	/** Bouffée de fumée : cube central + 4 à 5 boules décalées et tournées, centrée sur (8, 8, 8). */
	static List<Box> puff(long seed) {
		Random r = new Random(seed);
		List<Box> out = new ArrayList<>();
		out.add(box(r, "coeur", 3, 3, 3, 13, 13, 13, "y", 22.5 * (r.nextInt(3) - 1)));
		int n = 4 + r.nextInt(2);
		for (int i = 0; i < n; i++) {
			double s = 5 + r.nextDouble() * 3;
			double ax = 8 + (r.nextDouble() - 0.5) * 9, ay = 8 + (r.nextDouble() - 0.5) * 8, az = 8 + (r.nextDouble() - 0.5) * 9;
			String axis = r.nextBoolean() ? "y" : (r.nextBoolean() ? "x" : "z");
			out.add(box(r, "boule_" + i, ax - s / 2, ay - s / 2, az - s / 2, ax + s / 2, ay + s / 2, az + s / 2, axis, -40 + r.nextDouble() * 80));
		}
		return out;
	}

	/** Poing de fumée (articulations vers +Z) : avant-bras en volutes, paume, quatre doigts repliés, pouce. */
	static List<Box> fist() {
		Random r = new Random(5300);
		List<Box> out = new ArrayList<>();
		out.add(box(r, "poignet", 4.5, 4.5, -4, 11.5, 11.5, 4, "z", 22.5));
		out.add(box(r, "volute_a", 3, 6, -6, 9, 12, 0, "y", 30));
		out.add(box(r, "volute_b", 8, 3, -5, 13, 9, 1, "x", -25));
		out.add(box(r, "paume", 3, 3.5, 3, 13, 12.5, 11, null, 0));
		for (int i = 0; i < 4; i++) {
			double x0 = 3.1 + i * 2.5;
			out.add(box(r, "doigt_" + i, x0, 8.2, 10.4, x0 + 2.4, 12.2, 13.6, null, 0));
			out.add(box(r, "phalange_" + i, x0 + 0.1, 4.2, 10.8, x0 + 2.3, 8.4, 13.2, null, 0));
		}
		out.add(box(r, "pouce", 12.4, 4.4, 6.5, 15.2, 7.4, 11.6, "y", -22.5));
		return out;
	}

	/** Tête de serpent de fumée (gueule vers +Z) : crâne, museau, mâchoire ouverte, arcades, collerette de fumée. */
	static List<Box> snakeHead() {
		Random r = new Random(5400);
		List<Box> out = new ArrayList<>();
		String eyes = "[0.000,12.000,4.000,16.000]";
		String mouth = "[4.000,12.000,8.000,16.000]";
		String[] skullUv = smokeUv(r);
		skullUv[2] = eyes;   // east
		skullUv[3] = eyes;   // west
		out.add(new Box("crane", new double[] {3, 6, 2}, new double[] {13, 12.5, 13}, null, 0, skullUv));
		out.add(box(r, "museau", 4.2, 6.6, 13, 11.8, 11.2, 18.5, null, 0));
		String[] jawUv = smokeUv(r);
		jawUv[4] = mouth;    // up : intérieur de la gueule
		out.add(new Box("machoire", new double[] {4.4, 3.4, 4}, new double[] {11.6, 6.2, 17}, "x", 22.5, jawUv));
		String[] palateUv = smokeUv(r);
		palateUv[5] = mouth; // down : palais
		out.add(new Box("palais", new double[] {4.6, 6.2, 12}, new double[] {11.4, 6.8, 18}, null, 0, palateUv));
		out.add(box(r, "arcade_g", 3.2, 11.8, 9, 6.2, 13.6, 13, null, 0));
		out.add(box(r, "arcade_d", 9.8, 11.8, 9, 12.8, 13.6, 13, null, 0));
		out.add(box(r, "collerette_a", 2, 4, -3, 14, 13.5, 3.5, "z", 22.5));
		out.add(box(r, "collerette_b", 4, 2.5, -5, 12, 9, 1, "x", -22.5));
		return out;
	}
}
