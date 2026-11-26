/*
 * Gura Gura no Mi : génère les textures d'effets et les six logos de techniques.
 *
 *   java tools/MakeGuraTextures.java        (depuis la racine du projet)
 *
 * Produit :
 *   - src/client/resources/assets/minepiece/textures/fx/gura/*.png   effets (sphère, halo, anneau, fissure, éclat, eau, écume, roche...)
 *   - src/client/resources/assets/minepiece/textures/gui/fruit/gura_0.png .. gura_5.png   logos 64 x 64
 *
 * Toutes les textures sont dessinées ici (aucune ressource externe) : on peut les retoucher à la main ensuite, le mod
 * ne lit que les PNG.
 */
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import javax.imageio.ImageIO;

public class MakeGuraTextures {
	static final Path ROOT = Path.of(System.getProperty("user.dir"));
	static final Path FX = ROOT.resolve("src/client/resources/assets/minepiece/textures/fx/gura");
	static final Path GUI = ROOT.resolve("src/client/resources/assets/minepiece/textures/gui/fruit");

	public static void main(String[] args) throws Exception {
		Files.createDirectories(FX);
		Files.createDirectories(GUI);
		if (args.length > 0 && args[0].equals("crack")) {   // java tools/MakeGuraTextures.java crack : seulement les fissures
			groundCrack();
			return;
		}
		glow();
		halo();
		ring();
		sphere();
		shard();
		water();
		foam();
		rock();
		groundCrack();
		// Les 4 logos (gura_0 à gura_3 : W, X, C, V) sont des dessins fournis : tools/gura_logos, convertis par MakeIcon.java.
		// Ils ne sont plus générés ici (les fonctions icon... restent pour mémoire).
		// for (int i = 0; i < 4; i++) icon(i);
		System.out.println("Textures Gura Gura générées.");
	}

	// ------------------------------------------------------------------ effets

	static int argb(double a, int r, int g, int b) {
		int al = (int) Math.round(Math.max(0, Math.min(1, a)) * 255);
		return al << 24 | r << 16 | g << 8 | b;
	}

	static void save(BufferedImage img, Path dir, String name) throws Exception {
		ImageIO.write(img, "png", dir.resolve(name).toFile());
	}

	/** Ruban lumineux (fissures dans l'air) : u le long du ruban, v en travers ; cœur blanc, bords bleutés qui s'estompent. */
	static void glow() throws Exception {
		int W = 16, H = 32;
		BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
			double v = Math.abs((y + 0.5) / H - 0.5) * 2;           // 0 au centre, 1 au bord
			double core = Math.exp(-v * v * 40);
			double soft = Math.pow(1 - v, 2.2);
			double a = Math.min(1, core + soft * 0.45);
			int r = (int) (190 + 65 * core), g = (int) (215 + 40 * core), b = 255;
			img.setRGB(x, y, argb(a, r, g, b));
		}
		save(img, FX, "glow.png");
	}

	/** Halo face caméra : contour blanc lumineux de la sphère de vibrations, centre presque transparent. */
	static void halo() throws Exception {
		int N = 128;
		BufferedImage img = new BufferedImage(N, N, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
			double dx = (x + 0.5) / N * 2 - 1, dy = (y + 0.5) / N * 2 - 1;
			double d = Math.sqrt(dx * dx + dy * dy);
			if (d > 1) continue;
			double rim = Math.exp(-Math.pow((d - 0.86) / 0.05, 2));
			double inner = Math.exp(-Math.pow((d - 0.62) / 0.035, 2)) * 0.35 + Math.exp(-Math.pow((d - 0.38) / 0.03, 2)) * 0.2;
			double fill = 0.06 + 0.12 * Math.pow(d, 3);
			double a = Math.min(1, rim + inner + fill) * (d > 0.95 ? (1 - d) / 0.05 : 1);
			img.setRGB(x, y, argb(a, (int) (205 + 50 * rim), (int) (228 + 27 * rim), 255));
		}
		save(img, FX, "halo.png");
	}

	/** Anneau d'onde de choc : u autour, v du bord intérieur (0) au bord extérieur (1). Front blanc, sillage translucide ondulé. */
	static void ring() throws Exception {
		int W = 64, H = 64;
		BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
			double v = (y + 0.5) / H;
			double u = (x + 0.5) / W;
			double front = Math.exp(-Math.pow((v - 0.86) / 0.06, 2));
			double ripple = (0.5 + 0.5 * Math.sin(v * 38 + Math.sin(u * Math.PI * 8) * 0.8)) * Math.pow(v, 1.5) * 0.28;
			double edge = v > 0.95 ? (1 - v) / 0.05 : 1;
			double a = Math.min(1, front + ripple) * edge * Math.min(1, v * 3);
			img.setRGB(x, y, argb(a, (int) (200 + 55 * front), (int) (225 + 30 * front), 255));
		}
		save(img, FX, "ring.png");
	}

	/** Coque de la sphère : bandes d'ondes circulaires presque transparentes (u autour, v d'un pôle à l'autre). */
	static void sphere() throws Exception {
		int W = 64, H = 64;
		BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
			double u = (x + 0.5) / W, v = (y + 0.5) / H;
			double band = Math.pow(0.5 + 0.5 * Math.sin(v * Math.PI * 10 + Math.sin(u * Math.PI * 6) * 1.2), 8);
			double band2 = Math.pow(0.5 + 0.5 * Math.sin(u * Math.PI * 8 + v * 9), 12) * 0.5;
			double a = 0.05 + band * 0.55 + band2 * 0.35;
			img.setRGB(x, y, argb(a, 215, 235, 255));
		}
		save(img, FX, "sphere.png");
	}

	/** Éclat de "verre" translucide (fragments d'air brisé). */
	static void shard() throws Exception {
		int N = 16;
		BufferedImage img = new BufferedImage(N, N, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
			double ex = Math.min(x, N - 1 - x), ey = Math.min(y, N - 1 - y);
			double e = Math.min(ex, ey);
			double a = e < 1 ? 0.9 : 0.28 + 0.1 * ((x * 7 + y * 3) % 5) / 5.0;
			int c = e < 1 ? 255 : 225;
			img.setRGB(x, y, argb(a, c - 20, c, 255));
		}
		save(img, FX, "shard.png");
	}

	/** Eau de la vague : couches bleues (v : 0 = crête, 1 = base), traînées horizontales, tuile en u. */
	static void water() throws Exception {
		int W = 64, H = 64;
		Random rnd = new Random(7);
		double[] streak = new double[W * H];
		for (int i = 0; i < 90; i++) {
			int sx = rnd.nextInt(W), sy = rnd.nextInt(H), len = 6 + rnd.nextInt(18);
			for (int k = 0; k < len; k++) streak[sy * W + (sx + k) % W] += 0.35;
		}
		BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
			double v = (y + 0.5) / H;
			double layer = 0.5 + 0.5 * Math.sin(v * 22 + Math.sin((x + 0.5) / W * Math.PI * 4) * 1.5);
			int r = (int) (18 + 40 * (1 - v) + 30 * layer);
			int g = (int) (82 + 70 * (1 - v) + 35 * layer);
			int b = (int) (160 + 60 * (1 - v) + 25 * layer);
			double s = Math.min(1, streak[y * W + x]);
			r = (int) (r + (230 - r) * s * 0.6);
			g = (int) (g + (245 - g) * s * 0.6);
			b = (int) (b + (255 - b) * s * 0.6);
			img.setRGB(x, y, argb(0.72 + 0.2 * v, Math.min(255, r), Math.min(255, g), Math.min(255, b)));
		}
		save(img, FX, "water.png");
	}

	/** Écume de la crête : blanc bouillonnant, transparent par endroits (tuile en u). */
	static void foam() throws Exception {
		int W = 64, H = 32;
		Random rnd = new Random(11);
		BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
		double[] f = new double[W * H];
		for (int i = 0; i < 140; i++) {
			double cx = rnd.nextDouble() * W, cy = rnd.nextDouble() * H, r = 1.5 + rnd.nextDouble() * 4;
			for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
				double dx = Math.min(Math.abs(x - cx), W - Math.abs(x - cx)), dy = y - cy;
				double d = Math.sqrt(dx * dx + dy * dy);
				if (d < r) f[y * W + x] += (1 - d / r) * 0.8;
			}
		}
		for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
			double v = (y + 0.5) / H;
			double a = Math.min(1, f[y * W + x]) * (1 - Math.pow(v, 3)) + 0.15 * (1 - v);
			int c = (int) (225 + 30 * Math.min(1, f[y * W + x]));
			img.setRGB(x, y, argb(a, c, Math.min(255, c + 5), 255));
		}
		save(img, FX, "foam.png");
	}

	/** Roche grise granuleuse (teintée par la couleur du bloc d'origine). */
	static void rock() throws Exception {
		int N = 16;
		Random rnd = new Random(3);
		BufferedImage img = new BufferedImage(N, N, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
			int c = 150 + rnd.nextInt(60);
			if (rnd.nextInt(9) == 0) c -= 50;
			if (x == 0 || y == 0) c += 25;
			if (x == N - 1 || y == N - 1) c -= 35;
			c = Math.max(60, Math.min(255, c));
			img.setRGB(x, y, argb(1, c, c, c));
		}
		save(img, FX, "rock.png");
	}

	/** Fissure du terrain : trait blanc lumineux seul, sans bord sombre autour (v en travers). */
	static void groundCrack() throws Exception {
		int W = 16, H = 32;
		BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
			double v = Math.abs((y + 0.5) / H - 0.5) * 2;
			// alpha minimal (invisible) : un pixel tout à fait transparent est assombri par le jeu (mipmaps) et grise le trait
			double a = Math.max(3 / 255.0, Math.exp(-v * v * 35));
			img.setRGB(x, y, argb(a, 240, 246, 255));
		}
		save(img, FX, "ground_crack.png");
	}

	// ------------------------------------------------------------------ logos 64 x 64

	static final Color GOLD = new Color(0xE8C25A), GOLD_D = new Color(0x8A6418);
	static final Color WHITE = new Color(0xFFFFFF), PALE = new Color(0xDDEEFF), ICE = new Color(0x9CCBFF), DEEP = new Color(0x0D1F46);

	static void icon(int i) throws Exception {
		int N = 64;
		BufferedImage img = new BufferedImage(N, N, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		// fond : dégradé bleu nuit -> bleu glacier, comme les autres logos (fond coloré + cadre doré)
		g.setPaint(new RadialGradientPaint(new Point2D.Double(32, 30), 40, new float[] {0f, 1f},
				new Color[] {new Color(0x2F5FA8), DEEP}));
		g.fillRect(0, 0, N, N);
		Shape clip = new Rectangle(3, 3, 58, 58);
		g.setClip(clip);
		switch (i) {
			case 0 -> iconAirPunch(g);      // W : poing + fissure dans l'air
			case 1 -> iconGrab(g);          // X : saisie, impact au sol
			case 2 -> iconRing(g);          // C : onde sismique circulaire
			default -> iconUltimate(g);     // V : pose ultime + tsunami
		}
		g.setClip(null);
		frame(g, N);
		g.dispose();
		save(img, GUI, "gura_" + i + ".png");
	}

	static void frame(Graphics2D g, int N) {
		g.setStroke(new BasicStroke(3f));
		g.setColor(GOLD_D);
		g.drawRect(1, 1, N - 3, N - 3);
		g.setStroke(new BasicStroke(1.5f));
		g.setColor(GOLD);
		g.drawRect(2, 2, N - 5, N - 5);
		g.setColor(new Color(255, 240, 190, 160));
		g.drawLine(3, 3, N - 4, 3);
		g.drawLine(3, 3, 3, N - 4);
	}

	/** Poing (vu de face, phalanges) : coordonnées centrées sur (cx, cy), taille s. */
	static void fist(Graphics2D g, double cx, double cy, double s, Color skin, Color shade) {
		g.setColor(shade);
		g.fill(new RoundRectangle2D.Double(cx - s * 0.55, cy - s * 0.35, s * 1.1, s * 0.95, s * 0.35, s * 0.35));
		g.setColor(skin);
		g.fill(new RoundRectangle2D.Double(cx - s * 0.52, cy - s * 0.38, s * 1.04, s * 0.88, s * 0.32, s * 0.32));
		g.setColor(shade);
		g.setStroke(new BasicStroke((float) (s * 0.05)));
		for (int k = 1; k < 4; k++) {
			double x = cx - s * 0.52 + k * s * 0.26;
			g.draw(new Line2D.Double(x, cy - s * 0.36, x, cy - s * 0.02));
		}
		g.draw(new Line2D.Double(cx - s * 0.5, cy + s * 0.02, cx + s * 0.5, cy + s * 0.02));
		// pouce
		g.setColor(skin);
		g.fill(new RoundRectangle2D.Double(cx - s * 0.45, cy + s * 0.05, s * 0.6, s * 0.25, s * 0.2, s * 0.2));
		g.setColor(shade);
		g.draw(new RoundRectangle2D.Double(cx - s * 0.45, cy + s * 0.05, s * 0.6, s * 0.25, s * 0.2, s * 0.2));
	}

	static void glowCircle(Graphics2D g, double cx, double cy, double r, float width, int alpha) {
		for (int k = 3; k >= 0; k--) {
			g.setStroke(new BasicStroke(width + k * 2.2f));
			g.setColor(new Color(200, 230, 255, k == 0 ? alpha : alpha / (3 + k * 2)));
			g.draw(new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2));
		}
	}

	static void crackLines(Graphics2D g, double cx, double cy, double len, int branches, long seed, float w) {
		Random rnd = new Random(seed);
		for (int b = 0; b < branches; b++) {
			double ang = b * Math.PI * 2 / branches + rnd.nextDouble() * 0.5;
			double x = cx, y = cy;
			Path2D p = new Path2D.Double();
			p.moveTo(x, y);
			double l = len * (0.6 + rnd.nextDouble() * 0.5);
			int seg = 4;
			for (int s = 0; s < seg; s++) {
				ang += (rnd.nextDouble() - 0.5) * 0.7;
				x += Math.cos(ang) * l / seg;
				y += Math.sin(ang) * l / seg;
				p.lineTo(x, y);
				if (s == 1 && rnd.nextBoolean()) {
					double a2 = ang + (rnd.nextBoolean() ? 0.8 : -0.8);
					Path2D q = new Path2D.Double();
					q.moveTo(x, y);
					q.lineTo(x + Math.cos(a2) * l * 0.35, y + Math.sin(a2) * l * 0.35);
					strokeGlow(g, q, w * 0.75f);
				}
			}
			strokeGlow(g, p, w);
		}
	}

	static void strokeGlow(Graphics2D g, Shape s, float w) {
		g.setStroke(new BasicStroke(w + 3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(new Color(150, 200, 255, 90));
		g.draw(s);
		g.setStroke(new BasicStroke(w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(WHITE);
		g.draw(s);
	}

	static final Color SKIN = new Color(0xE9B98E), SKIN_D = new Color(0x8C5A3A);

	/** W Shima Yurashi : un poing de face frappe l'air, qui se brise comme une vitre en grande fracture circulaire. */
	static void iconAirPunch(Graphics2D g) {
		// halo de pression
		g.setPaint(new RadialGradientPaint(new Point2D.Double(40, 30), 26, new float[] {0f, 1f},
				new Color[] {new Color(255, 255, 255, 110), new Color(200, 230, 255, 0)}));
		g.fill(new Ellipse2D.Double(14, 4, 52, 52));
		// toile de fissures et anneaux concentriques autour du point d'impact
		crackLines(g, 40, 30, 28, 10, 21, 1.5f);
		g.setStroke(new BasicStroke(1f));
		g.setColor(new Color(230, 245, 255, 210));
		for (int r = 6; r <= 20; r += 7) g.draw(new Arc2D.Double(40 - r, 30 - r, r * 2, r * 2, 0, 360, Arc2D.OPEN));
		// éclats de verre
		g.setColor(new Color(200, 230, 255, 180));
		int[][] sh = {{56, 10, 61, 7, 60, 14}, {58, 44, 62, 48, 56, 50}, {30, 8, 34, 4, 36, 10}, {24, 50, 28, 54, 22, 56}};
		for (int[] s : sh) g.fillPolygon(new int[] {s[0], s[2], s[4]}, new int[] {s[1], s[3], s[5]}, 3);
		// bras et poing qui arrivent de la gauche
		g.setColor(new Color(0xD9D9E6));
		g.fill(new Rectangle(0, 30, 16, 12));
		fist(g, 24, 34, 22, SKIN, SKIN_D);
		glowCircle(g, 24, 34, 14, 1.4f, 220);
		// lignes de vitesse
		g.setColor(new Color(255, 255, 255, 160));
		for (int y : new int[] {26, 44, 48}) g.drawLine(2, y, 10, y);
	}

	/** V Kaishin : silhouette bras grands ouverts, deux immenses fissures près des poings, tsunamis derrière. */
	static void iconUltimate(Graphics2D g) {
		// deux vagues colossales en arrière-plan
		wave(g, -6, false);
		wave(g, 70, true);
		g.setColor(new Color(0x0A2A5E));
		g.fill(new Rectangle(0, 54, 64, 10));
		// fissures géantes de chaque côté, près des poings
		crackLines(g, 12, 24, 14, 8, 31, 1.4f);
		crackLines(g, 52, 24, 14, 8, 37, 1.4f);
		// silhouette de Barbe Blanche : posture dominante, bras écartés
		g.setColor(new Color(0x0B1224));
		g.fill(new Ellipse2D.Double(28, 12, 8, 8));                                    // tête
		g.fill(new Polygon(new int[] {22, 26, 30, 34, 38, 42}, new int[] {13, 15, 14, 14, 15, 13}, 6)); // moustache en croissant
		g.fill(new RoundRectangle2D.Double(26, 20, 12, 16, 4, 4));                     // torse
		g.setStroke(new BasicStroke(3.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(new Line2D.Double(27, 22, 15, 24));                                    // bras gauche
		g.draw(new Line2D.Double(37, 22, 49, 24));                                    // bras droit
		g.draw(new Line2D.Double(29, 36, 26, 50));
		g.draw(new Line2D.Double(35, 36, 38, 50));
		// manteau sur les épaules
		g.setColor(new Color(0xE8E8F0));
		g.setStroke(new BasicStroke(1.2f));
		g.draw(new Line2D.Double(26, 21, 24, 40));
		g.draw(new Line2D.Double(38, 21, 40, 40));
		// sphères aux poings
		for (int sx : new int[] {13, 51}) {
			g.setPaint(new RadialGradientPaint(new Point2D.Double(sx, 24), 5, new float[] {0f, 1f},
					new Color[] {new Color(255, 255, 255, 250), new Color(200, 230, 255, 0)}));
			g.fill(new Ellipse2D.Double(sx - 5, 19, 10, 10));
		}
	}

	/** X Kabutowari : une main énorme plaque une tête dans le sol qui se fissure sous une bulle de vibration. */
	static void iconGrab(Graphics2D g) {
		// sol
		g.setColor(new Color(0x6B4A2E));
		g.fill(new Rectangle(0, 44, 64, 20));
		g.setColor(new Color(0x8A6440));
		g.fill(new Rectangle(0, 44, 64, 3));
		// fissures sombres à lueur blanche autour de l'impact
		Random rnd = new Random(4);
		for (int b = 0; b < 7; b++) {
			double x = 32, y = 46, dir = (b - 3) * 0.5;
			Path2D p = new Path2D.Double();
			p.moveTo(x, y);
			for (int s = 0; s < 4; s++) {
				x += Math.sin(dir) * 6 + (rnd.nextDouble() - 0.5) * 3;
				y += Math.cos(dir) * 3 + rnd.nextDouble();
				p.lineTo(x, y);
			}
			g.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.setColor(new Color(0x1A120A));
			g.draw(p);
			g.setStroke(new BasicStroke(0.8f));
			g.setColor(new Color(235, 245, 255));
			g.draw(p);
		}
		// bulle de vibration écrasée sur l'impact
		g.setPaint(new RadialGradientPaint(new Point2D.Double(32, 40), 20, new float[] {0f, 0.7f, 1f},
				new Color[] {new Color(255, 255, 255, 140), new Color(200, 230, 255, 60), new Color(200, 230, 255, 0)}));
		g.fill(new Ellipse2D.Double(12, 22, 40, 36));
		for (int k = 0; k < 2; k++) {
			g.setStroke(new BasicStroke(1.6f - k * 0.5f));
			g.setColor(new Color(230, 245, 255, 220 - k * 90));
			double r = 12 + k * 9;
			g.draw(new Arc2D.Double(32 - r * 1.5, 45 - r * 0.5, r * 3, r, 0, 180, Arc2D.OPEN));
		}
		// tête de l'ennemi enfoncée dans le sol
		g.setColor(new Color(0x3C6E3A));
		g.fill(new Rectangle(25, 33, 14, 12));
		g.setColor(new Color(0x234A22));
		g.drawRect(25, 33, 14, 12);
		g.setColor(new Color(0x101010));
		g.fill(new Rectangle(28, 38, 3, 2));
		g.fill(new Rectangle(34, 38, 3, 2));
		// main géante qui saisit la tête par le dessus (paume, doigts écartés)
		g.setColor(SKIN_D);
		g.fill(new RoundRectangle2D.Double(20, 18, 24, 15, 8, 8));
		g.setColor(SKIN);
		g.fill(new RoundRectangle2D.Double(21, 17, 22, 14, 8, 8));
		for (int f = 0; f < 4; f++) {
			double fx = 22 + f * 5.5;
			g.setColor(SKIN_D);
			g.fill(new RoundRectangle2D.Double(fx - 0.5, 27, 5, 13, 4, 4));
			g.setColor(SKIN);
			g.fill(new RoundRectangle2D.Double(fx, 27, 4, 12, 4, 4));
		}
		g.setColor(SKIN);
		g.fill(new RoundRectangle2D.Double(41, 22, 10, 5, 4, 4));            // pouce
		// avant-bras qui descend du haut
		g.setColor(new Color(0xD9D9E6));
		g.fill(new Rectangle(26, 0, 13, 18));
		g.setColor(new Color(0x9A9AAE));
		g.drawLine(26, 0, 26, 17);
		// lignes de vitesse
		g.setColor(new Color(255, 255, 255, 170));
		g.setStroke(new BasicStroke(1f));
		for (int x : new int[] {18, 46, 50, 14}) g.drawLine(x, 4, x, 14);
	}

	/** Onde sismique frontale : un poing frappe, l'onde file droit devant en déchirant le sol et en soulevant des gravats. */
	static void iconFrontal(Graphics2D g) {
		// sol en perspective
		Path2D ground = new Path2D.Double();
		ground.moveTo(0, 64); ground.lineTo(0, 40); ground.lineTo(64, 30); ground.lineTo(64, 64); ground.closePath();
		g.setColor(new Color(0x6B4A2E));
		g.fill(ground);
		// fissure droit devant qui s'élargit vers le spectateur
		Path2D crack = new Path2D.Double();
		crack.moveTo(16, 60); crack.lineTo(24, 52); crack.lineTo(30, 49); crack.lineTo(38, 42); crack.lineTo(46, 39); crack.lineTo(58, 33);
		g.setStroke(new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(new Color(0x1A120A));
		g.draw(crack);
		g.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(new Color(235, 245, 255));
		g.draw(crack);
		// onde (anneaux) qui file
		for (int k = 0; k < 3; k++) {
			double cx = 36 + k * 8, cy = 30 - k * 2, r = 9 - k * 2;
			g.setStroke(new BasicStroke(1.8f - k * 0.4f));
			g.setColor(new Color(230, 245, 255, 230 - k * 60));
			g.draw(new Ellipse2D.Double(cx - r * 0.5, cy - r, r, r * 2));
		}
		// gravats soulevés
		g.setColor(new Color(0x7D5A3A));
		int[][] rocks = {{40, 26, 5}, {50, 20, 4}, {30, 34, 4}, {56, 26, 3}, {46, 30, 3}};
		for (int[] r : rocks) {
			g.fill(new Rectangle(r[0], r[1], r[2], r[2]));
			g.setColor(new Color(0x5A3E26));
			g.drawRect(r[0], r[1], r[2], r[2]);
			g.setColor(new Color(0x7D5A3A));
		}
		// fissure dans l'air au point de frappe
		crackLines(g, 22, 26, 10, 6, 8, 1.1f);
		// poing qui frappe
		fist(g, 14, 26, 18, SKIN, SKIN_D);
		glowCircle(g, 14, 26, 11, 1.3f, 210);
	}

	static void iconPunch(Graphics2D g) {
		g.setPaint(new RadialGradientPaint(new Point2D.Double(32, 32), 24, new float[] {0f, 0.75f, 1f},
				new Color[] {new Color(255, 255, 255, 120), new Color(200, 230, 255, 60), new Color(200, 230, 255, 0)}));
		g.fill(new Ellipse2D.Double(8, 8, 48, 48));
		fist(g, 32, 32, 24, SKIN, SKIN_D);
		glowCircle(g, 32, 32, 21, 1.6f, 230);
		g.setStroke(new BasicStroke(1.2f));
		g.setColor(new Color(220, 240, 255, 170));
		g.draw(new Ellipse2D.Double(6, 20, 52, 24));
		g.draw(new Ellipse2D.Double(20, 6, 24, 52));
		glowCircle(g, 32, 32, 27, 1.0f, 120);
	}

	static void iconAirCrack(Graphics2D g) {
		crackLines(g, 38, 30, 30, 9, 5, 1.6f);
		// toile d'araignée : arcs entre les branches
		g.setStroke(new BasicStroke(1f));
		g.setColor(new Color(230, 245, 255, 200));
		for (int r = 7; r <= 19; r += 6) g.draw(new Arc2D.Double(38 - r, 30 - r, r * 2, r * 2, 20, 290, Arc2D.OPEN));
		// éclats
		g.setColor(new Color(200, 230, 255, 170));
		int[][] sh = {{50, 12, 55, 9, 54, 16}, {52, 44, 58, 47, 53, 50}, {24, 10, 27, 6, 29, 12}, {56, 28, 61, 26, 60, 32}};
		for (int[] s : sh) g.fillPolygon(new int[] {s[0], s[2], s[4]}, new int[] {s[1], s[3], s[5]}, 3);
		fist(g, 18, 36, 20, SKIN, SKIN_D);
		glowCircle(g, 18, 36, 14, 1.4f, 210);
	}

	static void iconQuake(Graphics2D g) {
		// ciel sombre, sol fissuré
		g.setColor(new Color(0x6B4A2E));
		g.fill(new Rectangle(0, 38, 64, 26));
		g.setColor(new Color(0x8A6440));
		g.fill(new Rectangle(0, 38, 64, 4));
		// onde de choc en arcs
		for (int k = 0; k < 3; k++) {
			g.setStroke(new BasicStroke(2.2f - k * 0.5f));
			g.setColor(new Color(225, 242, 255, 230 - k * 60));
			double r = 10 + k * 9;
			g.draw(new Arc2D.Double(32 - r * 1.4, 39 - r * 0.6, r * 2.8, r * 1.2, 0, 180, Arc2D.OPEN));
		}
		// fissures sombres avec lueur blanche
		Random rnd = new Random(9);
		for (int b = 0; b < 6; b++) {
			double x = 32, y = 41;
			double dir = (b - 2.5) * 0.55;
			Path2D p = new Path2D.Double();
			p.moveTo(x, y);
			for (int s = 0; s < 5; s++) {
				x += Math.sin(dir) * 6 + (rnd.nextDouble() - 0.5) * 3;
				y += Math.cos(dir) * 3.2 + rnd.nextDouble();
				p.lineTo(x, y);
			}
			g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.setColor(new Color(0x1A120A));
			g.draw(p);
			g.setStroke(new BasicStroke(0.9f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.setColor(new Color(235, 245, 255));
			g.draw(p);
		}
		// blocs soulevés
		g.setColor(new Color(0x7D5A3A));
		g.fill(new Rectangle(12, 30, 6, 6));
		g.fill(new Rectangle(46, 28, 7, 7));
		g.setColor(new Color(0x5A3E26));
		g.drawRect(12, 30, 6, 6);
		g.drawRect(46, 28, 7, 7);
		// impact
		g.setPaint(new RadialGradientPaint(new Point2D.Double(32, 40), 10, new float[] {0f, 1f},
				new Color[] {new Color(255, 255, 255, 230), new Color(255, 255, 255, 0)}));
		g.fill(new Ellipse2D.Double(22, 30, 20, 20));
	}

	static void iconRing(Graphics2D g) {
		for (int k = 4; k >= 1; k--) {
			double rx = 6 + k * 6.2, ry = rx * 0.42;
			g.setStroke(new BasicStroke(1.2f + k * 0.25f));
			g.setColor(new Color(220, 240, 255, 250 - k * 35));
			g.draw(new Ellipse2D.Double(32 - rx, 44 - ry, rx * 2, ry * 2));
		}
		glowCircle(g, 32, 32, 26, 1.2f, 150);
		// silhouette au centre, bras écartés
		g.setColor(new Color(0x111A2E));
		g.fill(new Ellipse2D.Double(28.5, 17, 7, 7));
		g.fill(new RoundRectangle2D.Double(27.5, 24, 9, 12, 3, 3));
		g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(new Line2D.Double(28, 26, 19, 31));
		g.draw(new Line2D.Double(36, 26, 45, 31));
		g.draw(new Line2D.Double(30, 36, 28, 45));
		g.draw(new Line2D.Double(34, 36, 36, 45));
		// sphères aux poings
		for (int sx : new int[] {18, 46}) {
			g.setPaint(new RadialGradientPaint(new Point2D.Double(sx, 31), 5, new float[] {0f, 1f},
					new Color[] {new Color(255, 255, 255, 240), new Color(200, 230, 255, 0)}));
			g.fill(new Ellipse2D.Double(sx - 5, 26, 10, 10));
		}
	}

	static void wave(Graphics2D g, double baseX, boolean mirror) {
		double m = mirror ? -1 : 1;
		Path2D w = new Path2D.Double();
		w.moveTo(baseX, 62);
		w.curveTo(baseX + m * 2, 40, baseX + m * 6, 18, baseX + m * 20, 12);
		w.curveTo(baseX + m * 28, 10, baseX + m * 32, 16, baseX + m * 28, 22);
		w.curveTo(baseX + m * 22, 18, baseX + m * 16, 24, baseX + m * 18, 34);
		w.curveTo(baseX + m * 20, 46, baseX + m * 26, 56, baseX + m * 30, 62);
		w.closePath();
		g.setPaint(new GradientPaint(0, 10, new Color(0x5AA8F0), 0, 62, new Color(0x0F3E8C)));
		g.fill(w);
		g.setStroke(new BasicStroke(1.2f));
		g.setColor(new Color(0x082A66));
		g.draw(w);
		// couches intérieures
		g.setColor(new Color(150, 210, 255, 140));
		g.setStroke(new BasicStroke(1.3f));
		Path2D l = new Path2D.Double();
		l.moveTo(baseX + m * 6, 58);
		l.curveTo(baseX + m * 6, 40, baseX + m * 10, 24, baseX + m * 20, 18);
		g.draw(l);
		// crête écumeuse
		g.setColor(WHITE);
		g.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		Path2D c = new Path2D.Double();
		c.moveTo(baseX + m * 12, 15);
		c.curveTo(baseX + m * 18, 10, baseX + m * 28, 9, baseX + m * 29, 19);
		g.draw(c);
		g.fill(new Ellipse2D.Double(baseX + m * 29 - 2, 17, 4, 4));
		g.fill(new Ellipse2D.Double(baseX + m * 24 - 1.5, 22, 3, 3));
	}

	static void iconTsunami(Graphics2D g) {
		wave(g, 2, false);
		wave(g, 62, true);
		g.setColor(new Color(0x0A2A5E));
		g.fill(new Rectangle(0, 56, 64, 8));
		g.setColor(new Color(220, 240, 255, 200));
		for (int x = 4; x < 64; x += 7) g.fill(new Ellipse2D.Double(x, 55 + (x % 3), 3, 2));
	}

	static void iconCataclysm(Graphics2D g) {
		g.setPaint(new GradientPaint(0, 0, new Color(0x1C2E5A), 0, 50, new Color(0x5E7FB8)));
		g.fillRect(0, 0, 64, 64);
		// mer
		g.setColor(new Color(0x173E7A));
		g.fillRect(0, 48, 64, 16);
		// île
		Path2D isl = new Path2D.Double();
		isl.moveTo(10, 52);
		isl.curveTo(16, 40, 24, 38, 30, 41);
		isl.curveTo(36, 36, 46, 38, 54, 52);
		isl.closePath();
		g.setColor(new Color(0x3C4A2A));
		g.fill(isl);
		g.setColor(new Color(0x24301A));
		g.draw(isl);
		// immense fracture blanche dans le ciel
		Path2D crack = new Path2D.Double();
		crack.moveTo(4, 8);
		crack.lineTo(16, 16);
		crack.lineTo(22, 12);
		crack.lineTo(32, 24);
		crack.lineTo(40, 18);
		crack.lineTo(50, 28);
		crack.lineTo(60, 22);
		g.setStroke(new BasicStroke(6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(new Color(170, 210, 255, 90));
		g.draw(crack);
		strokeGlow(g, crack, 2.4f);
		Path2D b1 = new Path2D.Double();
		b1.moveTo(22, 12); b1.lineTo(24, 4);
		Path2D b2 = new Path2D.Double();
		b2.moveTo(32, 24); b2.lineTo(30, 33);
		Path2D b3 = new Path2D.Double();
		b3.moveTo(40, 18); b3.lineTo(46, 9);
		Path2D b4 = new Path2D.Double();
		b4.moveTo(50, 28); b4.lineTo(52, 36);
		for (Path2D b : new Path2D[] {b1, b2, b3, b4}) strokeGlow(g, b, 1.2f);
		// anneaux sismiques autour de l'île
		g.setStroke(new BasicStroke(1f));
		g.setColor(new Color(230, 245, 255, 170));
		g.draw(new Ellipse2D.Double(4, 44, 56, 12));
		g.setColor(new Color(230, 245, 255, 90));
		g.draw(new Ellipse2D.Double(-4, 42, 72, 16));
	}
}
