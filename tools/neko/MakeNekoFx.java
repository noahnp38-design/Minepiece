import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;

/**
 * Neko Neko no Mi, modèle Léopard (Rob Lucci) : textures des techniques, dessinées entièrement ici (aucune image copiée).
 *  - textures/fx/neko/atlas.png (512 x 256) : effets translucides (blanc / cyan pâle, intensité dans l'alpha, fond
 *    transparent) rendus par client/neko/NekoBatch : DISC, SPARK, RING, SPOT, STREAK, CLAW, BIRD (oiseau du Rankyaku
 *    « Gaichō », vu de dessus, bec vers le haut), WAVE (croissant d'air).
 *  - textures/gui/fruit/neko_0..3.png (64 x 64) : médaillons à anneau doré comme les autres fruits :
 *    0 Tobu Shigan « Bachi » (balles d'air tirées du doigt), 1 Rankyaku « Gaichō » (oiseau d'air), 2 Shigan « Madara »
 *    (rosettes d'impacts, comme un pelage tacheté), 3 Rokuōgan (deux poings joints et l'onde de choc).
 *
 *   java -cp build/tools-neko MakeNekoFx src/client/resources/assets/minepiece/textures [aperçu.png]
 */
public class MakeNekoFx {
	static final int BIG = 256, OUT = 64;
	static final int AW = 512, AH = 256;
	static final Color FUR = new Color(0xE0A63A), FUR_DARK = new Color(0x9A5E1C), SPOT_C = new Color(0x2A1C12), AIR = new Color(0xF4FDFF),
			GLOW = new Color(0x9FE6FF);
	static Random rng;

	public static void main(String[] a) throws Exception {
		File tex = new File(a[0]);
		BufferedImage atlas = atlas();
		new File(tex, "fx/neko").mkdirs();
		ImageIO.write(atlas, "png", new File(tex, "fx/neko/atlas.png"));
		BufferedImage[] outs = new BufferedImage[4];
		BufferedImage[] bigs = new BufferedImage[4];
		for (int i = 0; i < 4; i++) {
			rng = new Random(0x1EC0 + i * 31);
			BufferedImage big = new BufferedImage(BIG, BIG, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = big.createGraphics();
			hints(g);
			Shape disc = new Ellipse2D.Double(BIG / 2.0 - 112, BIG / 2.0 - 112, 224, 224);
			g.setClip(disc);
			background(g, i);
			switch (i) {
				case 0 -> bachi(g);
				case 1 -> gaicho(g);
				case 2 -> madara(g);
				default -> rokuogan(g);
			}
			g.setClip(null);
			ring(g);
			g.dispose();
			bigs[i] = big;
			outs[i] = down(big);
			ImageIO.write(outs[i], "png", new File(tex, "gui/fruit/neko_" + i + ".png"));
		}
		if (a.length > 1) {
			// aperçu : l'atlas sur damier sombre, puis les icônes en grand (pixels nets) et à leur taille du HUD
			BufferedImage prev = new BufferedImage(1040, 560, BufferedImage.TYPE_INT_ARGB);
			Graphics2D p = prev.createGraphics();
			p.setColor(new Color(40, 44, 52));
			p.fillRect(0, 0, prev.getWidth(), prev.getHeight());
			for (int y = 0; y < AH; y += 16) for (int x = 0; x < AW; x += 16) {
				p.setColor(((x + y) / 16) % 2 == 0 ? new Color(30, 34, 40) : new Color(58, 64, 74));
				p.fillRect(8 + x, 8 + y, 16, 16);
			}
			p.drawImage(atlas, 8, 8, null);
			p.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
			for (int i = 0; i < 4; i++) {
				p.drawImage(bigs[i], 530 + (i % 2) * 256, 8 + (i / 2) * 256, 248, 248, null);
				p.drawImage(outs[i], 8 + i * 140, 290, 128, 128, null);
				p.drawImage(outs[i], 8 + i * 140, 430, 18, 18, null);
			}
			p.dispose();
			ImageIO.write(prev, "png", new File(a[1]));
		}
		System.out.println("atlas fx/neko/atlas.png et icônes neko_0..3 écrits");
	}

	static void hints(Graphics2D g) {
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
	}

	// ================================================================== atlas

	/** Couleur d'un texel : du cyan pâle (bords) au blanc (cœur) ; alpha = intensité. */
	static int texel(double alpha, double core) {
		alpha = Math.max(0, Math.min(1, alpha));
		core = Math.max(0, Math.min(1, core));
		int r = q(GLOW.getRed() + (255 - GLOW.getRed()) * core), gg = q(GLOW.getGreen() + (255 - GLOW.getGreen()) * core),
				b = q(GLOW.getBlue() + (255 - GLOW.getBlue()) * core);
		return q(alpha * 255) << 24 | r << 16 | gg << 8 | b;
	}

	interface Field {
		/** Retourne {alpha, cœur} en (x, y) normalisés 0..1 de la zone. */
		double[] at(double x, double y);
	}

	static void region(BufferedImage img, int x0, int y0, int x1, int y1, Field f) {
		int ss = 3;   // sur-échantillonnage
		for (int y = y0; y < y1; y++) {
			for (int x = x0; x < x1; x++) {
				double al = 0, co = 0;
				for (int j = 0; j < ss; j++) for (int i = 0; i < ss; i++) {
					double u = (x - x0 + (i + 0.5) / ss) / (x1 - x0), v = (y - y0 + (j + 0.5) / ss) / (y1 - y0);
					double[] r = f.at(u, v);
					al += r[0];
					co += r[1] * r[0];
				}
				al /= ss * ss;
				co = al > 1e-6 ? co / (ss * ss) / al : 1;
				// bord de zone toujours transparent (le filtrage ne doit rien prendre au voisin)
				if (x == x0 || y == y0 || x == x1 - 1 || y == y1 - 1) al = 0;
				img.setRGB(x, y, texel(al, co));
			}
		}
	}

	static double sstep(double a, double b, double x) {
		double t = Math.max(0, Math.min(1, (x - a) / (b - a)));
		return t * t * (3 - 2 * t);
	}

	static BufferedImage atlas() {
		BufferedImage img = new BufferedImage(AW, AH, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < AH; y++) for (int x = 0; x < AW; x++) img.setRGB(x, y, texel(0, 1));
		// DISC : lueur ronde douce
		region(img, 0, 0, 64, 64, (u, v) -> {
			double r = Math.hypot(u - 0.5, v - 0.5) * 2;
			double al = Math.pow(Math.max(0, 1 - r), 2.2);
			return new double[] {al, 1 - r * 1.3};
		});
		// SPARK : étoile à quatre branches
		region(img, 64, 0, 128, 64, (u, v) -> {
			double x = (u - 0.5) * 2, y = (v - 0.5) * 2, r = Math.hypot(x, y);
			double arm = Math.exp(-Math.abs(x) * 14) * Math.exp(-y * y * 2.5) + Math.exp(-Math.abs(y) * 14) * Math.exp(-x * x * 2.5);
			double al = Math.min(1, arm + Math.pow(Math.max(0, 1 - r * 2.2), 2)) * sstep(1, 0.75, r);
			return new double[] {al, 1 - r};
		});
		// RING : anneau fin d'onde de choc, lueur intérieure légère
		region(img, 128, 0, 192, 64, (u, v) -> {
			double r = Math.hypot(u - 0.5, v - 0.5) * 2;
			double band = Math.exp(-Math.pow((r - 0.82) / 0.07, 2));
			double inner = 0.22 * sstep(0.2, 0.8, r) * sstep(0.95, 0.8, r);
			return new double[] {Math.min(1, band + inner) * sstep(1.0, 0.94, r), band};
		});
		// SPOT : impact du Shigan, rosette irrégulière (tache de léopard en creux) et petites fissures
		region(img, 192, 0, 256, 64, (u, v) -> {
			double x = (u - 0.5) * 2, y = (v - 0.5) * 2, r = Math.hypot(x, y), th = Math.atan2(y, x);
			double rr = 0.52 + 0.09 * Math.sin(3 * th + 0.7) + 0.05 * Math.sin(7 * th + 2.1);
			double band = Math.exp(-Math.pow((r - rr) / 0.11, 2));
			double crack = 0;
			for (int k = 0; k < 5; k++) {
				double ang = k * 1.31 + 0.4, d = Math.abs(Math.sin(th - ang)) * r;
				if (Math.cos(th - ang) > 0 && r > rr) crack = Math.max(crack, Math.exp(-d * d / 0.0012) * sstep(0.98, rr, r));
			}
			double core = 0.5 * Math.exp(-r * r / 0.03);
			return new double[] {Math.min(1, band + crack * 0.8 + core) * sstep(1, 0.92, r), band};
		});
		// STREAK : trait (u le long, v en travers), fin aux deux bouts
		region(img, 256, 0, 512, 32, (u, v) -> {
			double across = Math.exp(-Math.pow((v - 0.5) / 0.17, 2));
			double along = Math.pow(Math.sin(Math.PI * u), 0.6);
			return new double[] {across * along, Math.exp(-Math.pow((v - 0.5) / 0.08, 2))};
		});
		// CLAW : trois griffures parallèles, effilées
		region(img, 256, 32, 512, 96, (u, v) -> {
			double al = 0, co = 0;
			for (int i = 0; i < 3; i++) {
				double yc = 0.22 + 0.28 * i + 0.22 * (u - 0.5) * (u - 0.5) - 0.06 * (u - 0.5);
				double w = 0.075 * Math.pow(Math.sin(Math.PI * Math.max(0, Math.min(1, (u - 0.04) / 0.92))), 0.8) + 1e-4;
				double d = (v - yc) / w;
				double s = Math.exp(-d * d * 1.6);
				al = Math.max(al, s);
				co = Math.max(co, Math.exp(-d * d * 6));
			}
			return new double[] {al, co};
		});
		// BIRD : oiseau d'air du Gaichō (vu de dessus, bec en haut), contour lumineux, ventre translucide
		drawInto(img, 0, 64, 256, 192, MakeNekoFx::birdAtlas);
		// WAVE : croissant d'air (bord avant brillant, traîne qui s'efface)
		region(img, 256, 96, 416, 256, (u, v) -> {
			double x = (u - 0.5) * 2, y = (v - 0.5) * 2;
			double r1 = Math.hypot(x, y + 0.55), r2 = Math.hypot(x, y + 0.95);
			double outer = sstep(1.42, 1.32, r1);
			double cut = sstep(1.30, 1.42, r2);
			double edge = Math.exp(-Math.pow((r1 - 1.34) / 0.05, 2));
			double side = sstep(1.0, 0.55, Math.abs(x));
			double al = Math.min(1, outer * cut * 0.55 + edge) * side * sstep(-1, -0.9, y);
			return new double[] {al, edge};
		});
		// DUST : nuage d'air (bouffée floue) pour les impacts
		region(img, 416, 96, 512, 192, (u, v) -> {
			double x = (u - 0.5) * 2, y = (v - 0.5) * 2, r = Math.hypot(x, y), th = Math.atan2(y, x);
			double rr = 0.72 + 0.12 * Math.sin(5 * th) + 0.06 * Math.sin(11 * th + 1);
			double al = 0.75 * sstep(rr, rr * 0.45, r);
			return new double[] {al, 0.6};
		});
		return img;
	}

	interface Painter {
		void paint(Graphics2D g, int w, int h);
	}

	/** Dessin Java2D (blanc + alpha) recopié dans une zone de l'atlas, couleur recalculée comme les autres zones. */
	static void drawInto(BufferedImage atlas, int x0, int y0, int w, int h, Painter p) {
		BufferedImage tmp = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = tmp.createGraphics();
		hints(g);
		p.paint(g, w, h);
		g.dispose();
		for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
			int c = tmp.getRGB(x, y);
			double al = (c >>> 24) / 255.0, core = (c >> 16 & 255) / 255.0;   // rouge = « cœur » (blanc) ; le reste = lueur
			if (x == 0 || y == 0 || x == w - 1 || y == h - 1) al = 0;
			atlas.setRGB(x0 + x, y0 + y, texel(al, core));
		}
	}

	/** Silhouette de l'oiseau du Gaichō, centrée dans w x h (bec vers y = 0, ailes déployées). */
	static Path2D bird(double cx, double cy, double sx, double sy) {
		Path2D p = new Path2D.Double();
		double[][] pts = {
				{0, -1.0},            // bec
				{0.07, -0.80}, {0.10, -0.62},     // tête
				{0.16, -0.48},        // épaule droite
				{0.45, -0.52}, {0.72, -0.48}, {0.98, -0.30},   // bord d'attaque de l'aile droite
				{0.86, -0.20}, {0.92, -0.10}, {0.76, -0.06}, {0.80, 0.04}, {0.60, 0.02}, {0.60, 0.12}, {0.40, 0.06},   // rémiges
				{0.20, 0.10},         // aisselle
				{0.14, 0.40}, {0.30, 0.86}, {0.12, 0.70}, {0.0, 0.92}, {-0.12, 0.70}, {-0.30, 0.86}, {-0.14, 0.40},   // queue fourchue
				{-0.20, 0.10}, {-0.40, 0.06}, {-0.60, 0.12}, {-0.60, 0.02}, {-0.80, 0.04}, {-0.76, -0.06}, {-0.92, -0.10},
				{-0.86, -0.20}, {-0.98, -0.30}, {-0.72, -0.48}, {-0.45, -0.52}, {-0.16, -0.48}, {-0.10, -0.62}, {-0.07, -0.80}};
		for (int i = 0; i < pts.length; i++) {
			double x = cx + pts[i][0] * sx, y = cy + pts[i][1] * sy;
			if (i == 0) p.moveTo(x, y);
			else p.lineTo(x, y);
		}
		p.closePath();
		return p;
	}

	static void birdAtlas(Graphics2D g, int w, int h) {
		Path2D b = bird(w / 2.0, h / 2.0 + 4, w * 0.47, h * 0.47);
		// lueur extérieure (traits larges, cyan), ventre lumineux (bien visible sur l'herbe), contour blanc épais
		for (int k = 7; k >= 1; k--) {
			g.setColor(new Color(0, 200, 255, 26));
			g.setStroke(new BasicStroke(k * 3.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.draw(b);
		}
		g.setPaint(new RadialGradientPaint(new Point2D.Double(w / 2.0, h * 0.42), w * 0.5f, new float[] {0, 0.45f, 1},
				new Color[] {new Color(255, 255, 255, 230), new Color(150, 255, 255, 190), new Color(60, 255, 255, 150)}));
		g.fill(b);
		// plumes : lignes de vent dans les ailes, axe du corps
		g.setStroke(new BasicStroke(3.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		for (int s = -1; s <= 1; s += 2) {
			for (int k = 0; k < 3; k++) {
				Path2D l = new Path2D.Double();
				double y = h / 2.0 + 4 - h * 0.47 * (0.40 - 0.13 * k);
				l.moveTo(w / 2.0 + s * w * 0.47 * 0.16, y);
				l.quadTo(w / 2.0 + s * w * 0.47 * 0.45, y - 4 + 4 * k, w / 2.0 + s * w * 0.47 * (0.82 - 0.14 * k), y + 10 + 6 * k);
				g.setColor(new Color(255, 255, 255, 235));
				g.draw(l);
			}
		}
		Path2D spine = new Path2D.Double();
		spine.moveTo(w / 2.0, h / 2.0 + 4 - h * 0.47 * 0.85);
		spine.lineTo(w / 2.0, h / 2.0 + 4 + h * 0.47 * 0.55);
		g.draw(spine);
		g.setColor(new Color(255, 255, 255, 255));
		g.setStroke(new BasicStroke(8.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(b);
	}

	// ================================================================== icônes

	static void background(Graphics2D g, int i) {
		Color[][] pal = {
				{new Color(0x3C5A66), new Color(0x1A2830), new Color(0x0A1014)},    // Bachi : gris bleu
				{new Color(0x2E6AA0), new Color(0x133050), new Color(0x060E1C)},    // Gaichō : ciel nocturne
				{new Color(0x8A3A1C), new Color(0x401608), new Color(0x140604)},    // Madara : fauve sombre
				{new Color(0x5A2A7A), new Color(0x260E3A), new Color(0x0A0412)}};   // Rokuōgan : violet profond
		g.setPaint(new RadialGradientPaint(new Point2D.Float(BIG * 0.5f, BIG * 0.45f), BIG * 0.6f, new float[] {0, 0.55f, 1}, pal[i]));
		g.fillRect(0, 0, BIG, BIG);
		// taches de léopard discrètes dans le fond (le fruit de Lucci)
		for (int k = 0; k < 14; k++) {
			double x = rng.nextDouble() * BIG, y = rng.nextDouble() * BIG, r = 9 + rng.nextDouble() * 9;
			rosette(g, x, y, r, new Color(0, 0, 0, 55));
		}
	}

	/** Rosette de léopard : anneau brisé en 3 ou 4 morceaux. */
	static void rosette(Graphics2D g, double x, double y, double r, Color c) {
		g.setColor(c);
		int n = 3 + rng.nextInt(2);
		double a0 = rng.nextDouble() * 360;
		for (int k = 0; k < n; k++) {
			double s = a0 + k * 360.0 / n, e = 360.0 / n * (0.55 + 0.2 * rng.nextDouble());
			g.setStroke(new BasicStroke((float) (r * 0.42), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.draw(new Arc2D.Double(x - r, y - r * 0.85, 2 * r, 1.7 * r, s, e, Arc2D.OPEN));
		}
	}

	static void glowStroke(Graphics2D g, Shape s, float w, Color core) {
		for (int k = 6; k >= 1; k--) {
			g.setColor(new Color(GLOW.getRed(), GLOW.getGreen(), GLOW.getBlue(), 22));
			g.setStroke(new BasicStroke(w + k * 4, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.draw(s);
		}
		g.setColor(core);
		g.setStroke(new BasicStroke(w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(s);
	}

	static void glowDot(Graphics2D g, double x, double y, double r) {
		g.setPaint(new RadialGradientPaint(new Point2D.Double(x, y), (float) (r * 2.4), new float[] {0, 0.35f, 1},
				new Color[] {new Color(255, 255, 255, 255), new Color(200, 245, 255, 170), new Color(160, 230, 255, 0)}));
		g.fill(new Ellipse2D.Double(x - r * 2.4, y - r * 2.4, r * 4.8, r * 4.8));
		g.setColor(Color.WHITE);
		g.fill(new Ellipse2D.Double(x - r, y - r, 2 * r, 2 * r));
	}

	/** Doigt de léopard tendu (pelage fauve tacheté, griffe claire), de (x0, y0) vers (x1, y1). */
	static void finger(Graphics2D g, double x0, double y0, double x1, double y1, double w) {
		double dx = x1 - x0, dy = y1 - y0, len = Math.hypot(dx, dy), ang = Math.atan2(dy, dx);
		AffineTransform old = g.getTransform();
		g.translate(x0, y0);
		g.rotate(ang);
		RoundRectangle2D body = new RoundRectangle2D.Double(-w, -w / 2, len + w, w, w, w);
		g.setPaint(new GradientPaint(0, (float) (-w / 2), FUR.brighter(), 0, (float) (w / 2), FUR_DARK));
		g.fill(body);
		g.setColor(new Color(0x1A1008));
		g.setStroke(new BasicStroke(3f));
		g.draw(body);
		// plis des phalanges
		g.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		for (double t : new double[] {0.35, 0.68}) g.draw(new Arc2D.Double(len * t - 4, -w / 2 + 3, 8, w - 6, 70, 40, Arc2D.OPEN));
		// taches
		Shape clip = g.getClip();
		g.clip(body);
		for (int k = 0; k < 4; k++) {
			g.setColor(SPOT_C);
			g.fill(new Ellipse2D.Double(len * (0.1 + 0.22 * k) - 4, -w / 2 + (k % 2 == 0 ? 2 : w - 9), 8, 6));
		}
		g.setClip(clip);
		// griffe
		Path2D claw = new Path2D.Double();
		claw.moveTo(len - 2, -w * 0.32);
		claw.quadTo(len + w * 0.9, -w * 0.25, len + w * 1.05, w * 0.05);
		claw.quadTo(len + w * 0.6, w * 0.1, len - 2, w * 0.2);
		claw.closePath();
		g.setColor(new Color(0xF2EBDA));
		g.fill(claw);
		g.setColor(new Color(0x1A1008));
		g.setStroke(new BasicStroke(2f));
		g.draw(claw);
		g.setTransform(old);
	}

	/** 0 Tobu Shigan « Bachi » : le doigt pique l'air, trois balles d'air partent en diagonale avec leurs anneaux. */
	static void bachi(Graphics2D g) {
		double ax = -0.72, ay = -0.69;   // direction de tir (vers le haut à droite)
		double fx = 104, fy = 160;       // bout du doigt
		// trajectoire : traits de vitesse
		for (int k = 0; k < 5; k++) {
			double off = (k - 2) * 9;
			double sx = fx + 18 - ay * off * -1, sy = fy - 18 + ax * off * -1;
			Path2D l = new Path2D.Double();
			l.moveTo(sx, sy);
			l.lineTo(sx - ax * (70 + 20 * (k % 2)) * -1, sy - ay * (70 + 20 * (k % 2)) * -1);
			glowStroke(g, l, 2.0f, new Color(230, 250, 255, 200));
		}
		// anneaux d'air près du doigt (ellipses perpendiculaires au tir)
		for (int k = 0; k < 3; k++) {
			double cx = fx + 22 + k * 22, cy = fy - 21 - k * 21, rx = 10 + 7 * k, ry = 26 + 10 * k;
			AffineTransform old = g.getTransform();
			g.translate(cx, cy);
			g.rotate(Math.toRadians(-45));
			glowStroke(g, new Ellipse2D.Double(-rx / 2.6, -ry, rx * 2 / 2.6, ry * 2), 2.4f, new Color(255, 255, 255, 230 - 50 * k));
			g.setTransform(old);
		}
		// balles d'air
		glowDot(g, 176, 88, 11);
		glowDot(g, 206, 58, 8);
		glowDot(g, 146, 118, 7);
		finger(g, 34, 230, fx, fy, 30);
	}

	/** 1 Rankyaku « Gaichō » : un grand oiseau d'air ailes déployées file vers le haut. */
	static void gaicho(Graphics2D g) {
		// traits de vitesse derrière l'oiseau
		for (int k = 0; k < 9; k++) {
			double x = 48 + k * 20 + rng.nextDouble() * 6, y0 = 160 + rng.nextDouble() * 20, len = 40 + rng.nextDouble() * 50;
			Path2D l = new Path2D.Double();
			l.moveTo(x, y0);
			l.lineTo(x, y0 + len);
			glowStroke(g, l, 1.8f, new Color(220, 245, 255, 170));
		}
		Path2D b = bird(BIG / 2.0, BIG / 2.0 + 6, 104, 110);
		for (int k = 8; k >= 1; k--) {
			g.setColor(new Color(GLOW.getRed(), GLOW.getGreen(), GLOW.getBlue(), 18));
			g.setStroke(new BasicStroke(k * 4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.draw(b);
		}
		g.setPaint(new RadialGradientPaint(new Point2D.Double(BIG / 2.0, BIG * 0.42), 120f, new float[] {0, 0.6f, 1},
				new Color[] {new Color(235, 252, 255, 235), new Color(170, 230, 255, 190), new Color(110, 200, 255, 150)}));
		g.fill(b);
		g.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(new Color(60, 150, 210, 170));
		for (int s = -1; s <= 1; s += 2) {
			for (int k = 0; k < 3; k++) {
				Path2D l = new Path2D.Double();
				double y = BIG / 2.0 + 6 - 110 * (0.40 - 0.13 * k);
				l.moveTo(BIG / 2.0 + s * 104 * 0.16, y);
				l.quadTo(BIG / 2.0 + s * 104 * 0.45, y - 4 + 4 * k, BIG / 2.0 + s * 104 * (0.82 - 0.14 * k), y + 12 + 7 * k);
				g.draw(l);
			}
		}
		g.setColor(Color.WHITE);
		g.setStroke(new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(b);
	}

	/** Impact du Shigan : anneau irrégulier lumineux autour d'un trou sombre, petites fissures. */
	static void impact(Graphics2D g, double x, double y, double r) {
		g.setColor(new Color(10, 4, 2, 230));
		g.fill(new Ellipse2D.Double(x - r * 0.55, y - r * 0.5, r * 1.1, r * 1.0));
		Path2D ring = new Path2D.Double();
		double ph = rng.nextDouble() * 6;
		for (int k = 0; k <= 36; k++) {
			double th = k * Math.PI * 2 / 36, rr = r * (0.85 + 0.12 * Math.sin(3 * th + ph) + 0.06 * Math.sin(7 * th));
			if (k == 0) ring.moveTo(x + Math.cos(th) * rr, y + Math.sin(th) * rr * 0.92);
			else ring.lineTo(x + Math.cos(th) * rr, y + Math.sin(th) * rr * 0.92);
		}
		ring.closePath();
		glowStroke(g, ring, (float) (r * 0.28), new Color(255, 255, 255, 240));
		g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(new Color(230, 250, 255, 200));
		for (int k = 0; k < 4; k++) {
			double th = ph + k * 1.6, r0 = r * 1.05, r1 = r * (1.5 + rng.nextDouble() * 0.5);
			Path2D c = new Path2D.Double();
			c.moveTo(x + Math.cos(th) * r0, y + Math.sin(th) * r0);
			c.lineTo(x + Math.cos(th + 0.15) * (r0 + r1) / 2, y + Math.sin(th + 0.15) * (r0 + r1) / 2);
			c.lineTo(x + Math.cos(th - 0.05) * r1, y + Math.sin(th - 0.05) * r1);
			g.draw(c);
		}
	}

	/** 2 Shigan « Madara » : une rafale de coups de doigt laisse des impacts disposés comme les taches d'un léopard. */
	static void madara(Graphics2D g) {
		double[][] spots = {{128, 120, 22}, {84, 90, 15}, {172, 86, 16}, {78, 150, 14}, {178, 152, 15}, {126, 62, 13}, {128, 180, 14},
				{50, 120, 10}, {206, 118, 10}, {100, 206, 9}, {160, 210, 9}};
		for (double[] s : spots) impact(g, s[0], s[1], s[2]);
		// deux doigts qui frappent (de bas en haut, en avant)
		finger(g, 24, 250, 62, 200, 22);
		finger(g, 232, 250, 196, 200, 22);
	}

	/** Poing de léopard vu de face (pelage tacheté, phalanges, griffes repliées). */
	static void fist(Graphics2D g, double x, double y, double w, double h, boolean left) {
		RoundRectangle2D f = new RoundRectangle2D.Double(x, y, w, h, 22, 22);
		g.setPaint(new GradientPaint((float) x, (float) y, FUR.brighter(), (float) x, (float) (y + h), FUR_DARK));
		g.fill(f);
		Shape clip = g.getClip();
		g.clip(f);
		for (int k = 0; k < 5; k++) rosette(g, x + 8 + rng.nextDouble() * (w - 16), y + h * 0.45 + rng.nextDouble() * (h * 0.5), 5 + rng.nextDouble() * 3,
				new Color(0x2A1C12));
		g.setClip(clip);
		g.setColor(new Color(0x1A1008));
		g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(f);
		// quatre phalanges repliées en haut, griffes claires
		for (int k = 0; k < 4; k++) {
			double kx = x + 4 + k * (w - 8) / 4.0;
			RoundRectangle2D kn = new RoundRectangle2D.Double(kx, y + 4, (w - 8) / 4.0, h * 0.38, 10, 10);
			g.setColor(FUR);
			g.fill(kn);
			g.setColor(new Color(0x1A1008));
			g.draw(kn);
			g.setColor(new Color(0xF2EBDA));
			g.fill(new Ellipse2D.Double(kx + (w - 8) / 8.0 - 3, y + h * 0.38 - 2, 6, 7));
		}
		// pouce replié
		double tx = left ? x + w - 14 : x - 6;
		RoundRectangle2D th = new RoundRectangle2D.Double(tx, y + h * 0.42, 20, h * 0.32, 10, 10);
		g.setColor(FUR_DARK);
		g.fill(th);
		g.setColor(new Color(0x1A1008));
		g.draw(th);
	}

	/** 3 Rokuōgan : deux poings joints, l'onde de choc part droit devant (anneaux et éclair). */
	static void rokuogan(Graphics2D g) {
		double cx = BIG / 2.0, cy = 104;
		for (int k = 3; k >= 0; k--) {
			double rx = 36 + k * 26, ry = 22 + k * 16;
			glowStroke(g, new Ellipse2D.Double(cx - rx, cy - ry, 2 * rx, 2 * ry), 3.0f - 0.4f * k, new Color(255, 255, 255, 240 - 45 * k));
		}
		// éclair au contact
		g.setPaint(new RadialGradientPaint(new Point2D.Double(cx, cy), 60f, new float[] {0, 0.3f, 1},
				new Color[] {new Color(255, 255, 255, 255), new Color(210, 245, 255, 200), new Color(150, 220, 255, 0)}));
		g.fill(new Ellipse2D.Double(cx - 60, cy - 60, 120, 120));
		// rayons
		g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		for (int k = 0; k < 14; k++) {
			double th = k * Math.PI * 2 / 14 + 0.1, r0 = 34, r1 = 70 + rng.nextDouble() * 50;
			Path2D l = new Path2D.Double();
			l.moveTo(cx + Math.cos(th) * r0, cy + Math.sin(th) * r0 * 0.7);
			l.lineTo(cx + Math.cos(th) * r1, cy + Math.sin(th) * r1 * 0.7);
			glowStroke(g, l, 1.6f, new Color(240, 252, 255, 200));
		}
		fist(g, cx - 64, cy + 20, 60, 70, true);
		fist(g, cx + 4, cy + 20, 60, 70, false);
		// bras
		g.setPaint(new GradientPaint((float) cx, (float) (cy + 90), FUR_DARK, (float) cx, BIG, new Color(0x5A3410)));
		g.fill(new RoundRectangle2D.Double(cx - 58, cy + 84, 48, 80, 18, 18));
		g.fill(new RoundRectangle2D.Double(cx + 10, cy + 84, 48, 80, 18, 18));
		fist(g, cx - 64, cy + 20, 60, 70, true);
		fist(g, cx + 4, cy + 20, 60, 70, false);
	}

	/** Anneau doré (comme les autres fruits) : liseré sombre, bande dorée en dégradé, reflet clair. */
	static void ring(Graphics2D g) {
		double c = BIG / 2.0;
		Area band = new Area(new Ellipse2D.Double(c - 124, c - 124, 248, 248));
		band.subtract(new Area(new Ellipse2D.Double(c - 111, c - 111, 222, 222)));
		g.setColor(new Color(0x3A2200));
		g.fill(band);
		Area gold = new Area(new Ellipse2D.Double(c - 121.5, c - 121.5, 243, 243));
		gold.subtract(new Area(new Ellipse2D.Double(c - 113.5, c - 113.5, 227, 227)));
		g.setPaint(new GradientPaint(30, 20, new Color(0xFFF0A0), 220, 236, new Color(0xA86A06)));
		g.fill(gold);
		Area mid = new Area(new Ellipse2D.Double(c - 119, c - 119, 238, 238));
		mid.subtract(new Area(new Ellipse2D.Double(c - 116, c - 116, 232, 232)));
		g.setPaint(new GradientPaint(40, 30, new Color(0xFFD84A), 210, 226, new Color(0xD08A10)));
		g.fill(mid);
		g.setColor(new Color(255, 250, 220, 200));
		g.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(new Arc2D.Double(c - 118, c - 118, 236, 236, 110, 50, Arc2D.OPEN));
		g.draw(new Arc2D.Double(c - 118, c - 118, 236, 236, 300, 18, Arc2D.OPEN));
	}

	/** Réduction 256 -> 64 (moyenne pondérée par l'alpha). */
	static BufferedImage down(BufferedImage big) {
		BufferedImage out = new BufferedImage(OUT, OUT, BufferedImage.TYPE_INT_ARGB);
		int f = BIG / OUT;
		for (int y = 0; y < OUT; y++) {
			for (int x = 0; x < OUT; x++) {
				double r = 0, gg = 0, b = 0, al = 0;
				for (int j = 0; j < f; j++) {
					for (int i = 0; i < f; i++) {
						int c = big.getRGB(x * f + i, y * f + j);
						double a = (c >>> 24) / 255.0;
						r += (c >> 16 & 255) * a;
						gg += (c >> 8 & 255) * a;
						b += (c & 255) * a;
						al += a;
					}
				}
				if (al <= 0.02) continue;
				int A = (int) Math.round(al / (f * f) * 255);
				out.setRGB(x, y, A << 24 | q(r / al) << 16 | q(gg / al) << 8 | q(b / al));
			}
		}
		return out;
	}

	static int q(double v) {
		return (int) Math.max(0, Math.min(255, Math.round(v)));
	}
}
