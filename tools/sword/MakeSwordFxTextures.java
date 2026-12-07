import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;

/**
 * Textures des effets des techniques d'épéiste (client/sword/tech : SwordFx et ses rendus), toutes dessinées ici.
 * Blanches, l'intensité est dans l'alpha (rendu RenderTypes.eyes : la couleur vient des sommets, jamais de fond noir) :
 *  - slash.png   128 x 128 : 4 images de 128 x 32 (u le long du croissant, v en travers : bord extérieur vif en v = 0,
 *                lueur qui s'éteint vers v = 1), traînées de vent qui glissent d'une image à l'autre ;
 *  - blade.png   128 x 128 : même chose, cœur plus net (lames d'air en 3D) ;
 *  - trail.png   64 x 64   : 4 images de 64 x 16 (v = 0 garde, transparent ; v = 1 pointe, vive), traînée des vraies lames ;
 *  - streak.png  64 x 16   : trait doux effilé (étincelles, lignes d'air comprimé, lignes de vitesse) ;
 *  - ring.png    128 x 128 : anneau d'onde de choc strié ;
 *  - dust.png    128 x 128 : 4 bouffées de poussière (2 x 2) ;
 *  - flame.png   128 x 128 : 4 langues de feu (2 x 2) ;
 *  - glow.png    32 x 32   : point lumineux doux ;
 *  - speedlines.png 256 x 256 : lignes de vitesse rayonnantes (image d'impact sur l'écran), centre vide ;
 *  - spirit_*.png 128 x 128 : silhouettes spectrales (lion, tigre, dragon, taureau, crabe, rhinocéros, faucon, oni,
 *                renard, ours démon), contour vif, remplissage pâle, détails (yeux, crocs, rayures) vifs, halo flou.
 *
 *   java tools/sword/MakeSwordFxTextures.java   (depuis la racine du projet)
 * Aperçu sur fond sombre : tools/sword/out/fx_preview.png
 */
public class MakeSwordFxTextures {
	static final File OUT = new File("src/client/resources/assets/minepiece/textures/fx/sword");
	static final Map<String, BufferedImage> ALL = new LinkedHashMap<>();

	public static void main(String[] args) throws Exception {
		OUT.mkdirs();
		save("slash", bands(128, 32, 0.10, 0.55, 1.6, 11));
		save("blade", bands(128, 32, 0.06, 0.75, 1.2, 23));
		save("trail", trail());
		save("streak", streak());
		save("ring", ring());
		save("dust", dust());
		save("flame", flame());
		save("glow", glow());
		save("speedlines", speedlines());
		save("spirit_lion", spirit(MakeSwordFxTextures::lion));
		save("spirit_tiger", spirit(MakeSwordFxTextures::tiger));
		save("spirit_dragon", spirit(MakeSwordFxTextures::dragon));
		save("spirit_bull", spirit(MakeSwordFxTextures::bull));
		save("spirit_crab", spirit(MakeSwordFxTextures::crab));
		save("spirit_rhino", spirit(MakeSwordFxTextures::rhino));
		save("spirit_hawk", spirit(MakeSwordFxTextures::hawk));
		save("spirit_oni", spirit(MakeSwordFxTextures::oni));
		save("spirit_fox", spirit(MakeSwordFxTextures::fox));
		save("spirit_bear", spirit(MakeSwordFxTextures::bear));
		preview();
	}

	// ------------------------------------------------------------------ outils

	static void save(String name, BufferedImage img) throws Exception {
		ImageIO.write(img, "png", new File(OUT, name + ".png"));
		ALL.put(name, img);
	}

	static int white(double a) {
		int al = (int) Math.round(Math.max(0, Math.min(1, a)) * 255);
		return al << 24 | 0xFFFFFF;
	}

	static double sm(double e0, double e1, double x) {
		double t = Math.max(0, Math.min(1, (x - e0) / (e1 - e0)));
		return t * t * (3 - 2 * t);
	}

	/** Bruit de valeur lissé (périodique en x sur px pixels si px > 0). */
	static double noise(double x, double y, int seed, int px) {
		int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y);
		double fx = x - x0, fy = y - y0;
		fx = fx * fx * (3 - 2 * fx);
		fy = fy * fy * (3 - 2 * fy);
		double a = hash(x0, y0, seed, px), b = hash(x0 + 1, y0, seed, px), c = hash(x0, y0 + 1, seed, px), d = hash(x0 + 1, y0 + 1, seed, px);
		return (a + (b - a) * fx) * (1 - fy) + (c + (d - c) * fx) * fy;
	}

	static double hash(int x, int y, int seed, int px) {
		if (px > 0) x = Math.floorMod(x, px);
		long h = x * 374761393L + y * 668265263L + seed * 982451653L;
		h = (h ^ (h >>> 13)) * 1274126177L;
		h ^= h >>> 16;
		return (h & 0xFFFF) / 65535.0;
	}

	static double fbm(double x, double y, int seed, int px) {
		return 0.55 * noise(x, y, seed, px) + 0.3 * noise(x * 2, y * 2, seed + 1, px * 2) + 0.15 * noise(x * 4, y * 4, seed + 2, px * 4);
	}

	// ------------------------------------------------------------------ croissants, lames, traînées

	/**
	 * 4 images empilées de w x h : bord vif en v = 0 (largeur core), corps qui s'éteint (puissance fall, intensité body),
	 * stries de vent le long de u qui avancent d'une image à l'autre.
	 */
	static BufferedImage bands(int w, int h, double core, double body, double fall, int seed) {
		BufferedImage img = new BufferedImage(w, h * 4, BufferedImage.TYPE_INT_ARGB);
		for (int f = 0; f < 4; f++) {
			for (int y = 0; y < h; y++) {
				double v = y / (double) (h - 1);
				for (int x = 0; x < w; x++) {
					double u = x / (double) w;
					// stries : bruit très étiré le long de u, décalé à chaque image (périodique : 4 images = 1 tour)
					double s = fbm(u * 6 - f * 1.5, v * 7, seed, 6);
					double streak = 0.45 + 0.75 * sm(0.35, 0.8, s);
					double edge = Math.exp(-Math.pow(v / core, 2));
					double glow = Math.pow(1 - v, fall) * body * streak;
					double ends = sm(0.0, 0.08, u) * sm(1.0, 0.92, u);
					img.setRGB(x, f * h + y, white((edge + glow) * (0.6 + 0.4 * ends)));
				}
			}
		}
		return img;
	}

	static BufferedImage trail() {
		int w = 64, h = 16;
		BufferedImage img = new BufferedImage(w, h * 4, BufferedImage.TYPE_INT_ARGB);
		for (int f = 0; f < 4; f++) {
			for (int y = 0; y < h; y++) {
				double v = y / (double) (h - 1);
				for (int x = 0; x < w; x++) {
					double u = x / (double) w;
					double s = fbm(u * 4 - f, v * 5, 31, 4);
					double streak = 0.55 + 0.6 * sm(0.3, 0.8, s);
					double body = Math.pow(v, 1.7) * 0.7 * streak;
					double tip = Math.exp(-Math.pow((1 - v) / 0.09, 2));
					img.setRGB(x, f * h + y, white(body + tip));
				}
			}
		}
		return img;
	}

	static BufferedImage streak() {
		int w = 64, h = 16;
		BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < h; y++) {
			double v = (y + 0.5) / h;
			for (int x = 0; x < w; x++) {
				double u = (x + 0.5) / w;
				double across = Math.exp(-Math.pow((v - 0.5) / 0.2, 2));
				double along = Math.pow(Math.sin(Math.PI * u), 0.6) * (0.4 + 0.6 * u);   // plus vif à la tête (u = 1)
				img.setRGB(x, y, white(across * along));
			}
		}
		return img;
	}

	static BufferedImage ring() {
		int n = 128;
		BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < n; y++) {
			for (int x = 0; x < n; x++) {
				double dx = (x + 0.5) / n * 2 - 1, dy = (y + 0.5) / n * 2 - 1;
				double r = Math.sqrt(dx * dx + dy * dy);
				double ang = Math.atan2(dy, dx) / (2 * Math.PI) + 0.5;
				double s = fbm(ang * 24, r * 3, 41, 24);
				double band = Math.exp(-Math.pow((r - 0.86) / 0.07, 2));
				double inner = r < 0.86 ? 0.28 * Math.pow(r / 0.86, 5) : 0;
				double a = (band + inner) * (0.55 + 0.7 * sm(0.3, 0.75, s));
				if (r > 0.99) a = 0;
				img.setRGB(x, y, white(a));
			}
		}
		return img;
	}

	static BufferedImage dust() {
		int n = 128, c = 64;
		BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		for (int k = 0; k < 4; k++) {
			int ox = (k % 2) * c, oy = (k / 2) * c;
			Random r = new Random(500 + k);
			double[][] blobs = new double[7][3];
			for (double[] b : blobs) {
				b[0] = 0.5 + (r.nextDouble() - 0.5) * 0.4;
				b[1] = 0.5 + (r.nextDouble() - 0.5) * 0.4;
				b[2] = 0.14 + r.nextDouble() * 0.12;
			}
			for (int y = 0; y < c; y++) {
				for (int x = 0; x < c; x++) {
					double u = (x + 0.5) / c, v = (y + 0.5) / c;
					double a = 0;
					for (double[] b : blobs) a += Math.exp(-(Math.pow(u - b[0], 2) + Math.pow(v - b[1], 2)) / (b[2] * b[2]));
					a = Math.min(1, a * 0.55) * (0.6 + 0.5 * fbm(u * 6, v * 6, 77 + k, 0));
					double edge = Math.sqrt(Math.pow(u - 0.5, 2) + Math.pow(v - 0.5, 2));
					a *= sm(0.5, 0.36, edge);
					img.setRGB(ox + x, oy + y, white(a));
				}
			}
		}
		return img;
	}

	static BufferedImage flame() {
		int n = 128, c = 64;
		BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		for (int k = 0; k < 4; k++) {
			int ox = (k % 2) * c, oy = (k / 2) * c;
			for (int y = 0; y < c; y++) {
				for (int x = 0; x < c; x++) {
					double u = (x + 0.5) / c, v = (y + 0.5) / c;   // v = 0 en haut (pointe), 1 en bas (base)
					double sway = (fbm(v * 3 + k * 1.7, k * 3.1, 91, 0) - 0.5) * 0.35 * (1 - v);
					double half = 0.36 * Math.pow(v, 0.65) * (0.85 + 0.3 * fbm(v * 5, k, 92, 0));
					double d = Math.abs(u - 0.5 - sway) / Math.max(1e-3, half);
					double body = sm(1.0, 0.55, d) * sm(0.02, 0.25, v) * sm(1.0, 0.82, v);
					double licks = 0.65 + 0.5 * fbm(u * 5, v * 4 - k * 0.8, 93 + k, 0);
					img.setRGB(ox + x, oy + y, white(body * licks));
				}
			}
		}
		return img;
	}

	static BufferedImage glow() {
		int n = 32;
		BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < n; y++) {
			for (int x = 0; x < n; x++) {
				double dx = (x + 0.5) / n * 2 - 1, dy = (y + 0.5) / n * 2 - 1;
				double r = Math.sqrt(dx * dx + dy * dy);
				img.setRGB(x, y, white(r >= 1 ? 0 : Math.pow(1 - r, 2.2)));
			}
		}
		return img;
	}

	static BufferedImage speedlines() {
		int n = 256;
		BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		Random r = new Random(1234);
		int lines = 110;
		double[] ang = new double[lines], width = new double[lines], start = new double[lines];
		for (int i = 0; i < lines; i++) {
			ang[i] = r.nextDouble() * Math.PI * 2;
			width[i] = 0.004 + r.nextDouble() * 0.012;
			start[i] = 0.45 + r.nextDouble() * 0.35;
		}
		for (int y = 0; y < n; y++) {
			for (int x = 0; x < n; x++) {
				double dx = (x + 0.5) / n * 2 - 1, dy = (y + 0.5) / n * 2 - 1;
				double rad = Math.sqrt(dx * dx + dy * dy);
				double a = Math.atan2(dy, dx);
				double sum = 0;
				for (int i = 0; i < lines; i++) {
					double d = Math.abs(Math.atan2(Math.sin(a - ang[i]), Math.cos(a - ang[i])));
					// trait effilé : s'élargit vers le bord de l'écran
					double w = width[i] * (0.4 + rad);
					sum += Math.exp(-Math.pow(d / w, 2)) * sm(start[i], start[i] + 0.25, rad);
				}
				img.setRGB(x, y, white(Math.min(1, sum)));
			}
		}
		return img;
	}

	// ------------------------------------------------------------------ esprits

	interface Drawing {
		/** Remplit fill (formes pâles), lines (contours et détails vifs), dans un repère 256 x 256. */
		void draw(Graphics2D fill, Graphics2D lines);
	}

	static BufferedImage spirit(Drawing d) {
		int n = 256;
		BufferedImage fill = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB), lines = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		Graphics2D gf = fill.createGraphics(), gl = lines.createGraphics();
		for (Graphics2D g : new Graphics2D[] {gf, gl}) {
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
			g.setColor(Color.WHITE);
			g.setStroke(new BasicStroke(5.5F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		}
		d.draw(gf, gl);
		gf.dispose();
		gl.dispose();
		// halo : contours flous
		float[] la = alpha(lines), fa = alpha(fill);
		float[] halo = blur(blur(blur(la, n, 6), n, 6), n, 6);
		BufferedImage big = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		for (int i = 0; i < n * n; i++) {
			double a = Math.max(la[i], Math.max(fa[i] * 0.38, Math.min(1, halo[i] * 1.6) * 0.55));
			big.setRGB(i % n, i / n, white(a));
		}
		return down(big, 2);
	}

	static float[] alpha(BufferedImage img) {
		int n = img.getWidth();
		float[] a = new float[n * n];
		for (int i = 0; i < a.length; i++) a[i] = (img.getRGB(i % n, i / n) >>> 24) / 255.0F;
		return a;
	}

	static float[] blur(float[] a, int n, int r) {
		float[] t = new float[a.length], o = new float[a.length];
		for (int y = 0; y < n; y++) {
			for (int x = 0; x < n; x++) {
				float s = 0;
				for (int k = -r; k <= r; k++) s += a[y * n + Math.max(0, Math.min(n - 1, x + k))];
				t[y * n + x] = s / (2 * r + 1);
			}
		}
		for (int y = 0; y < n; y++) {
			for (int x = 0; x < n; x++) {
				float s = 0;
				for (int k = -r; k <= r; k++) s += t[Math.max(0, Math.min(n - 1, y + k)) * n + x];
				o[y * n + x] = s / (2 * r + 1);
			}
		}
		return o;
	}

	static BufferedImage down(BufferedImage big, int k) {
		int n = big.getWidth() / k;
		BufferedImage o = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < n; y++) {
			for (int x = 0; x < n; x++) {
				double s = 0;
				for (int j = 0; j < k; j++) for (int i = 0; i < k; i++) s += (big.getRGB(x * k + i, y * k + j) >>> 24) / 255.0;
				o.setRGB(x, y, white(s / (k * k)));
			}
		}
		return o;
	}

	static Path2D poly(double... p) {
		Path2D.Double path = new Path2D.Double();
		path.moveTo(p[0], p[1]);
		for (int i = 2; i < p.length; i += 2) path.lineTo(p[i], p[i + 1]);
		path.closePath();
		return path;
	}

	/** Courbe ouverte (Catmull-Rom) passant par les points. */
	static Path2D curve(double... p) {
		Path2D.Double path = new Path2D.Double();
		int n = p.length / 2;
		path.moveTo(p[0], p[1]);
		for (int i = 0; i < n - 1; i++) {
			double x0 = p[Math.max(0, i - 1) * 2], y0 = p[Math.max(0, i - 1) * 2 + 1];
			double x1 = p[i * 2], y1 = p[i * 2 + 1], x2 = p[(i + 1) * 2], y2 = p[(i + 1) * 2 + 1];
			double x3 = p[Math.min(n - 1, i + 2) * 2], y3 = p[Math.min(n - 1, i + 2) * 2 + 1];
			path.curveTo(x1 + (x2 - x0) / 6, y1 + (y2 - y0) / 6, x2 - (x3 - x1) / 6, y2 - (y3 - y1) / 6, x2, y2);
		}
		return path;
	}

	/** Courbe fermée lissée (Catmull-Rom) passant par les points. */
	static Path2D blob(double... p) {
		Path2D.Double path = new Path2D.Double();
		int n = p.length / 2;
		path.moveTo(p[0], p[1]);
		for (int i = 0; i < n; i++) {
			int a = (i - 1 + n) % n, b = i, c = (i + 1) % n, d = (i + 2) % n;
			double x0 = p[a * 2], y0 = p[a * 2 + 1], x1 = p[b * 2], y1 = p[b * 2 + 1], x2 = p[c * 2], y2 = p[c * 2 + 1], x3 = p[d * 2], y3 = p[d * 2 + 1];
			path.curveTo(x1 + (x2 - x0) / 6, y1 + (y2 - y0) / 6, x2 - (x3 - x1) / 6, y2 - (y3 - y1) / 6, x2, y2);
		}
		path.closePath();
		return path;
	}

	/** Symétrique par rapport à x = 128 (points donnés pour la moitié gauche, de haut en bas). */
	static double[] mirror(double... left) {
		int n = left.length / 2;
		double[] out = new double[n * 4];
		for (int i = 0; i < n; i++) {
			out[i * 2] = left[i * 2];
			out[i * 2 + 1] = left[i * 2 + 1];
			out[(2 * n - 1 - i) * 2] = 256 - left[i * 2];
			out[(2 * n - 1 - i) * 2 + 1] = left[i * 2 + 1];
		}
		return out;
	}

	static void shape(Graphics2D fill, Graphics2D lines, Shape s) {
		fill.fill(s);
		lines.draw(s);
	}

	static void both(Graphics2D lines, double w, Shape... shapes) {
		lines.setStroke(new BasicStroke((float) w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		for (Shape s : shapes) lines.draw(s);
		lines.setStroke(new BasicStroke(5.5F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
	}

	static Shape mirrorShape(Shape s) {
		java.awt.geom.AffineTransform t = new java.awt.geom.AffineTransform(-1, 0, 0, 1, 256, 0);
		return t.createTransformedShape(s);
	}

	static void pair(Graphics2D g, boolean fill, Shape s) {
		if (fill) {
			g.fill(s);
			g.fill(mirrorShape(s));
		} else {
			g.draw(s);
			g.draw(mirrorShape(s));
		}
	}

	/** Lion de face : crinière en étoile, face, oreilles, yeux furieux, museau, crocs. */
	static void lion(Graphics2D f, Graphics2D l) {
		Path2D mane = new Path2D.Double();
		int spikes = 22;
		Random r = new Random(7);
		for (int i = 0; i <= spikes * 2; i++) {
			double a = -Math.PI / 2 + i * Math.PI / spikes;
			double out = i % 2 == 0 ? 120 - r.nextDouble() * 10 + (Math.sin(a) > 0.3 ? 4 : 0) : 90;
			double x = 128 + Math.cos(a) * out * 0.98, y = 132 + Math.sin(a) * out;
			if (i == 0) mane.moveTo(x, y);
			else mane.lineTo(x, y);
		}
		mane.closePath();
		shape(f, l, mane);
		Shape face = blob(mirror(128, 66, 96, 72, 74, 96, 70, 132, 82, 166, 104, 196, 128, 214));
		f.setColor(new Color(255, 255, 255, 200));
		shape(f, l, face);
		pair(f, true, new Ellipse2D.Double(70, 66, 30, 28));
		pair(l, false, new Ellipse2D.Double(70, 66, 30, 28));
		both(l, 8, curve(90, 122, 106, 126, 120, 134));
		both(l, 8, curve(166, 122, 150, 126, 136, 134));
		l.fill(new Ellipse2D.Double(103, 124, 9, 9));
		l.fill(new Ellipse2D.Double(144, 124, 9, 9));
		l.fill(poly(110, 158, 146, 158, 128, 176));
		both(l, 5, curve(128, 176, 128, 186), curve(128, 186, 116, 194, 104, 192), curve(128, 186, 140, 194, 152, 192));
		l.fill(poly(112, 192, 120, 193, 116, 208));
		l.fill(poly(144, 192, 136, 193, 140, 208));
		both(l, 4, curve(84, 148, 100, 154), curve(80, 160, 98, 164), curve(172, 148, 156, 154), curve(176, 160, 158, 164));
	}

	/** Tigre de face : oreilles, collerette, rayures, yeux en amande, gueule ouverte et crocs. */
	static void tiger(Graphics2D f, Graphics2D l) {
		Shape head = blob(mirror(128, 52, 98, 56, 76, 70, 60, 96, 44, 122, 30, 150, 52, 160, 44, 176, 70, 186, 92, 206, 128, 220));
		shape(f, l, head);
		Shape ear = blob(62, 78, 58, 44, 72, 30, 94, 54);
		pair(f, true, ear);
		pair(l, false, ear);
		pair(l, true, poly(68, 64, 70, 44, 84, 56));
		// rayures du front et des joues
		l.fill(poly(128, 60, 120, 82, 128, 96, 136, 82));
		pair(l, true, poly(104, 64, 98, 84, 110, 100, 108, 82));
		pair(l, true, poly(46, 128, 84, 134, 50, 140));
		pair(l, true, poly(52, 152, 88, 152, 58, 162));
		pair(l, true, poly(64, 104, 92, 116, 66, 114));
		// yeux, museau, gueule
		pair(l, true, poly(88, 120, 116, 128, 98, 134));
		l.fill(poly(112, 152, 144, 152, 128, 168));
		both(l, 5, curve(128, 168, 128, 178));
		Shape mouth = blob(mirror(128, 178, 108, 180, 98, 196, 128, 206));
		f.fill(mouth);
		l.draw(mouth);
		pair(l, true, poly(102, 182, 110, 182, 108, 200));
		pair(l, true, poly(112, 204, 118, 204, 116, 192));
	}

	/** Dragon de profil (tourné vers la droite) : cornes, crinière, gueule ouverte, crocs, moustaches. */
	static void dragon(Graphics2D f, Graphics2D l) {
		Shape upper = blob(52, 104, 84, 82, 124, 84, 168, 100, 222, 112, 236, 124, 222, 134, 168, 136, 120, 140, 72, 148);
		Shape lower = blob(84, 150, 130, 150, 178, 160, 222, 178, 214, 192, 170, 190, 120, 182, 84, 176);
		shape(f, l, upper);
		shape(f, l, lower);
		Shape mane = poly(60, 92, 28, 70, 46, 102, 14, 104, 42, 124, 12, 140, 46, 146, 24, 170, 60, 160, 50, 190, 84, 170, 72, 148);
		shape(f, l, mane);
		both(l, 9, curve(112, 86, 88, 56, 60, 34, 26, 26), curve(134, 92, 120, 62, 100, 40, 76, 30));
		both(l, 4, curve(226, 118, 240, 140, 236, 170, 246, 198), curve(214, 116, 226, 90, 248, 76));
		l.fill(poly(126, 98, 158, 104, 134, 112));
		for (int i = 0; i < 6; i++) {
			double x = 150 + i * 12;
			l.fill(poly(x, 134 + i * 0.4, x + 7, 134 + i * 0.4, x + 3, 146 + i * 0.6));
			l.fill(poly(x - 4, 158 + i * 3, x + 4, 160 + i * 3, x - 2, 148 + i * 3));
		}
		l.fill(new Ellipse2D.Double(214, 110, 8, 6));
		both(l, 3.5, curve(140, 120, 180, 122, 210, 124), curve(100, 112, 112, 128, 104, 140));
	}

	/** Taureau de face : grandes cornes, tête longue, naseaux, anneau. */
	static void bull(Graphics2D f, Graphics2D l) {
		Shape horn = blob(96, 86, 60, 86, 26, 70, 12, 30, 24, 40, 40, 66, 70, 70, 100, 70);
		pair(f, true, horn);
		pair(l, false, horn);
		Shape head = blob(mirror(128, 62, 96, 66, 78, 84, 80, 120, 92, 160, 92, 196, 128, 214));
		shape(f, l, head);
		Shape ear = blob(80, 96, 40, 104, 36, 116, 80, 112);
		pair(f, true, ear);
		pair(l, false, ear);
		pair(l, true, poly(92, 116, 118, 128, 98, 132));
		Shape muzzle = blob(mirror(128, 174, 100, 176, 94, 198, 128, 218));
		f.fill(muzzle);
		l.draw(muzzle);
		pair(l, true, new Ellipse2D.Double(104, 190, 12, 16));
		both(l, 5, new Ellipse2D.Double(116, 204, 24, 24));
		both(l, 4, curve(128, 80, 128, 150));
	}

	/** Crabe de face : carapace, deux grosses pinces levées, pattes, yeux sur pédoncules. */
	static void crab(Graphics2D f, Graphics2D l) {
		Shape body = blob(mirror(128, 118, 84, 122, 52, 140, 48, 164, 76, 186, 128, 194));
		shape(f, l, body);
		Shape arm = blob(78, 136, 56, 118, 44, 100, 54, 94, 70, 110, 90, 128);
		pair(f, true, arm);
		pair(l, false, arm);
		Shape claw = blob(52, 104, 26, 92, 12, 56, 26, 22, 40, 40, 34, 66, 54, 70, 66, 50, 74, 74, 70, 96);
		pair(f, true, claw);
		pair(l, false, claw);
		for (int i = 0; i < 3; i++) {
			double y = 160 + i * 12;
			Shape leg = curve(64, y, 38, y + 10 + i * 2, 22, y + 32 + i * 6);
			l.setStroke(new BasicStroke(7, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			pair(l, false, leg);
		}
		l.setStroke(new BasicStroke(5.5F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		pair(l, false, curve(112, 122, 108, 100, 104, 92));
		pair(l, true, new Ellipse2D.Double(96, 80, 16, 16));
		both(l, 4, curve(92, 156, 128, 164, 164, 156));
	}

	/** Rhinocéros de profil (tourné vers la droite) : grande corne, petite corne, oreille, plis. */
	static void rhino(Graphics2D f, Graphics2D l) {
		Shape head = blob(30, 120, 54, 86, 100, 74, 150, 92, 196, 128, 228, 150, 222, 172, 196, 194, 140, 206, 80, 210, 36, 190);
		shape(f, l, head);
		Shape horn = blob(186, 132, 214, 52, 222, 54, 220, 128, 228, 148);
		shape(f, l, horn);
		Shape horn2 = blob(150, 104, 160, 72, 166, 74, 170, 112);
		shape(f, l, horn2);
		Shape ear = blob(64, 88, 70, 46, 82, 44, 92, 84);
		shape(f, l, ear);
		pair(l, false, new Path2D.Double());
		l.fill(poly(136, 124, 158, 130, 140, 136));
		both(l, 4, curve(100, 120, 110, 150, 100, 186), curve(80, 130, 88, 160, 80, 190), curve(196, 172, 206, 182));
		l.fill(new Ellipse2D.Double(206, 158, 8, 6));
	}

	/** Faucon de face, ailes déployées en éventail de plumes, bec crochu, queue. */
	static void hawk(Graphics2D f, Graphics2D l) {
		Shape wing = poly(116, 112, 84, 92, 50, 70, 8, 58, 30, 80, 4, 86, 30, 104, 8, 116, 36, 128, 18, 144, 48, 148, 36, 164, 70, 160, 98, 146, 118, 138);
		pair(f, true, wing);
		pair(l, false, wing);
		Shape body = blob(mirror(128, 92, 112, 104, 106, 140, 112, 180, 128, 190));
		shape(f, l, body);
		Shape tail = poly(110, 178, 146, 178, 164, 224, 146, 216, 128, 230, 110, 216, 92, 224);
		shape(f, l, tail);
		Shape head = new Ellipse2D.Double(108, 66, 40, 40);
		shape(f, l, head);
		l.fill(poly(122, 92, 134, 92, 128, 110));
		pair(l, true, poly(112, 80, 124, 84, 114, 88));
		both(l, 3.5, curve(70, 100, 60, 116), curve(52, 92, 40, 110), curve(186, 100, 196, 116), curve(204, 92, 216, 110));
	}

	/** Masque d'oni : cornes, sourcils épais, yeux ronds, gueule large, défenses, mèches. */
	static void oni(Graphics2D f, Graphics2D l) {
		Shape face = blob(mirror(128, 62, 84, 66, 58, 92, 52, 134, 62, 176, 92, 206, 128, 216));
		shape(f, l, face);
		Shape horn = blob(86, 74, 70, 40, 62, 8, 82, 30, 100, 66);
		pair(f, true, horn);
		pair(l, false, horn);
		Shape hair = poly(58, 92, 26, 80, 46, 108, 18, 118, 50, 130, 26, 150, 58, 150);
		pair(f, true, hair);
		pair(l, false, hair);
		pair(l, true, poly(70, 96, 114, 112, 112, 122, 72, 108));
		pair(l, true, new Ellipse2D.Double(84, 118, 26, 22));
		l.fill(poly(118, 138, 138, 138, 144, 160, 112, 160));
		Shape mouth = blob(mirror(128, 170, 92, 172, 82, 186, 100, 200, 128, 204));
		f.fill(mouth);
		l.draw(mouth);
		pair(l, true, poly(92, 196, 102, 196, 94, 162));
		for (int i = 0; i < 4; i++) {
			double x = 108 + i * 13;
			l.fill(poly(x, 172, x + 8, 172, x + 4, 180));
		}
	}

	/** Renard (feu follet) : grandes oreilles pointues, joues ébouriffées, museau fin, yeux étirés, flammes au-dessus. */
	static void fox(Graphics2D f, Graphics2D l) {
		Shape ear = poly(62, 116, 58, 18, 116, 84);
		pair(f, true, ear);
		pair(l, false, ear);
		pair(l, true, poly(70, 98, 66, 44, 100, 84));
		Shape head = blob(mirror(128, 82, 98, 86, 72, 104, 52, 130, 74, 150, 100, 180, 128, 214));
		shape(f, l, head);
		Shape ruff = poly(56, 124, 22, 132, 48, 144, 24, 160, 58, 158, 40, 176, 76, 160);
		pair(f, true, ruff);
		pair(l, false, ruff);
		pair(l, true, poly(84, 128, 120, 138, 92, 142));
		l.fill(poly(116, 198, 140, 198, 128, 214));
		both(l, 4, curve(128, 152, 116, 190), curve(128, 152, 140, 190));
		// feu follet : petites flammes qui flottent de chaque côté
		Shape wisp = blob(22, 64, 18, 40, 28, 14, 34, 38, 40, 62, 30, 72);
		pair(f, true, wisp);
		pair(l, false, wisp);
	}

	/** Ours démon (Nigiri Maguma) de face : oreilles rondes, petites cornes, sourcils froncés, gros museau, gueule et crocs. */
	static void bear(Graphics2D f, Graphics2D l) {
		Shape ear = new Ellipse2D.Double(36, 34, 62, 58);
		pair(f, true, ear);
		pair(l, false, ear);
		pair(l, false, new Ellipse2D.Double(52, 50, 30, 28));
		Shape horn = blob(104, 60, 98, 34, 104, 10, 114, 34, 116, 58);
		pair(f, true, horn);
		pair(l, false, horn);
		Shape head = blob(mirror(128, 52, 92, 56, 62, 80, 46, 120, 52, 162, 76, 196, 104, 212, 128, 216));
		shape(f, l, head);
		pair(l, true, poly(70, 104, 114, 122, 112, 130, 74, 114));
		pair(l, true, new Ellipse2D.Double(90, 124, 16, 12));
		Shape muzzle = blob(mirror(128, 142, 102, 146, 88, 168, 98, 194, 128, 202));
		f.setColor(new Color(255, 255, 255, 200));
		f.fill(muzzle);
		l.draw(muzzle);
		l.fill(new Ellipse2D.Double(110, 146, 36, 22));
		both(l, 5, curve(128, 168, 128, 176), curve(128, 176, 114, 184, 102, 182), curve(128, 176, 142, 184, 154, 182));
		l.fill(poly(104, 182, 113, 184, 108, 200));
		l.fill(poly(152, 182, 143, 184, 148, 200));
		both(l, 4, curve(60, 150, 76, 160), curve(56, 164, 74, 170), curve(196, 150, 180, 160), curve(200, 164, 182, 170));
	}

	// ------------------------------------------------------------------ aperçu

	static void preview() throws Exception {
		int cell = 136, cols = 5;
		int rows = (ALL.size() + cols - 1) / cols;
		BufferedImage p = new BufferedImage(cols * cell, rows * cell, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = p.createGraphics();
		g.setColor(new Color(0x1A1E2A));
		g.fillRect(0, 0, p.getWidth(), p.getHeight());
		int i = 0;
		for (Map.Entry<String, BufferedImage> e : ALL.entrySet()) {
			BufferedImage img = e.getValue();
			int x0 = (i % cols) * cell + 4, y0 = (i / cols) * cell + 4;
			double s = 128.0 / Math.max(img.getWidth(), img.getHeight());
			int w = (int) (img.getWidth() * s), h = (int) (img.getHeight() * s);
			g.drawImage(img, x0, y0, w, h, null);
			g.setColor(new Color(0xAAB4C8));
			g.drawString(e.getKey(), x0, y0 + cell - 8);
			i++;
		}
		new File("tools/sword/out").mkdirs();
		ImageIO.write(p, "png", new File("tools/sword/out/fx_preview.png"));
	}
}
