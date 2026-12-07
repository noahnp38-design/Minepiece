import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.MultipleGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;

/**
 * Magu Magu no Mi : icônes des techniques (gui/fruit/magu_0..3, 64 x 64) et texture du fruit (item/magu_magu_no_mi,
 * 64 x 64), dessinées entièrement ici (aucune image copiée).
 *  Icônes : médaillon rond à anneau doré (comme les autres fruits), fond volcanique, silhouette Minecraft anonyme ;
 *   0 Dai Funka (poing de magma géant lancé), 1 Inugami Guren (tête de chien de magma, gueule ouverte), 2 Meigo (main
 *   de magma griffue qui frappe), 3 Ryusei Kazan (poings de magma qui tombent du ciel).
 *  Fruit : le fruit du Magu Magu no Mi n'a jamais été montré dans l'œuvre (le wiki n'en a aucune image) : fruit du démon
 *   original, lobes de roche volcanique à spirales de magma, lave visible entre les lobes, tige d'obsidienne enroulée.
 *
 *   java tools/magu/MakeMaguIcons.java src/client/resources/assets/minepiece/textures [aperçu.png]
 */
public class MakeMaguIcons {
	static final int BIG = 256, OUT = 64;
	static final Color CRUST = new Color(0x17100D), DARK = new Color(0x650C08), RED = new Color(0xD52208), ORANGE = new Color(0xFF6500),
			GOLD = new Color(0xFFBC21), HOT = new Color(0xFFF2A0);
	static Random rng;

	public static void main(String[] a) throws Exception {
		File tex = new File(a[0]);
		BufferedImage[] outs = new BufferedImage[5];
		for (int i = 0; i < 4; i++) {
			rng = new Random(0x3A60 + i * 77);
			BufferedImage big = new BufferedImage(BIG, BIG, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = big.createGraphics();
			hints(g);
			Shape disc = new Ellipse2D.Double(BIG / 2.0 - 112, BIG / 2.0 - 112, 224, 224);
			g.setClip(disc);
			background(g, i);
			switch (i) {
				case 0 -> daiFunka(g);
				case 1 -> inugami(g);
				case 2 -> meigo(g);
				default -> ryusei(g);
			}
			g.setClip(null);
			ring(g);
			g.dispose();
			outs[i] = down(big, true);
			ImageIO.write(outs[i], "png", new File(tex, "gui/fruit/magu_" + i + ".png"));
		}
		rng = new Random(0xF4017);
		BufferedImage fruit = new BufferedImage(BIG, BIG, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = fruit.createGraphics();
		hints(g);
		fruit(g);
		g.dispose();
		outs[4] = down(fruit, false);
		ImageIO.write(outs[4], "png", new File(tex, "item/magu_magu_no_mi.png"));
		if (a.length > 1) {
			// aperçu agrandi (pixels nets) pour vérification
			BufferedImage prev = new BufferedImage(5 * 264, 256, BufferedImage.TYPE_INT_ARGB);
			Graphics2D p = prev.createGraphics();
			p.setColor(new Color(90, 90, 90));
			p.fillRect(0, 0, prev.getWidth(), 256);
			p.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
			for (int i = 0; i < 5; i++) p.drawImage(outs[i], i * 264, 0, 256, 256, null);
			p.dispose();
			ImageIO.write(prev, "png", new File(a[1]));
		}
		System.out.println("icônes magu_0..3 et fruit magu_magu_no_mi écrits");
	}

	static void hints(Graphics2D g) {
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
	}

	// ------------------------------------------------------------------ médaillon

	/** Fond volcanique : lueur orange en bas, ciel noir de cendres, fumée, braises, sol fissuré. */
	static void background(Graphics2D g, int i) {
		// ciel de cendres presque noir, lueur rouge sombre au ras du sol
		g.setPaint(new RadialGradientPaint(new Point2D.Float(BIG * 0.5f, BIG * 1.05f), BIG * 0.95f, new float[] {0f, 0.3f, 0.62f, 1f},
				new Color[] {new Color(0xB8400C), new Color(0x5A1208), new Color(0x240806), new Color(0x0C0605)}));
		g.fillRect(0, 0, BIG, BIG);
		// fumée noire en volutes
		for (int k = 0; k < 16; k++) {
			double x = rng.nextDouble() * BIG, y = rng.nextDouble() * BIG * 0.6, r = 20 + rng.nextDouble() * 30;
			g.setColor(new Color(0x08, 0x05, 0x04, 70 + rng.nextInt(70)));
			g.fill(new Ellipse2D.Double(x - r, y - r * 0.7, 2 * r, 1.4 * r));
		}
		// sol de roche volcanique fissurée
		Path2D ground = new Path2D.Double();
		ground.moveTo(0, BIG);
		double gy = BIG * 0.82;
		ground.lineTo(0, gy);
		for (int x = 0; x <= BIG; x += 16) ground.lineTo(x, gy + Math.sin(x * 0.05 + i) * 5 + rng.nextDouble() * 4);
		ground.lineTo(BIG, BIG);
		ground.closePath();
		g.setPaint(new GradientPaint(0, (float) gy, new Color(0x241410), 0, BIG, new Color(0x0C0605)));
		g.fill(ground);
		Shape clip = g.getClip();
		g.setClip(intersect(clip, ground));
		for (int k = 0; k < 6; k++) {
			double x = rng.nextDouble() * BIG, y = gy + 8 + rng.nextDouble() * 28;
			crack(g, x, y, (rng.nextDouble() - 0.5) * 0.8, 30 + rng.nextDouble() * 30, 4.0f);
		}
		g.setClip(clip);
		embers(g, 12);
	}

	static Shape intersect(Shape a, Shape b) {
		Area r = new Area(a);
		r.intersect(new Area(b));
		return r;
	}

	static void embers(Graphics2D g, int n) {
		for (int k = 0; k < n; k++) {
			double x = rng.nextDouble() * BIG, y = rng.nextDouble() * BIG * 0.9, r = 2 + rng.nextDouble() * 3.5;
			g.setColor(new Color(0xFF, 0x65, 0x00, 120));
			g.fill(new Ellipse2D.Double(x - r * 1.8, y - r * 1.8, r * 3.6, r * 3.6));
			g.setColor(rng.nextBoolean() ? GOLD : HOT);
			g.fill(new Ellipse2D.Double(x - r * 0.7, y - r * 0.7, r * 1.4, r * 1.4));
		}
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
		// reflets
		g.setColor(new Color(255, 250, 220, 200));
		g.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(new java.awt.geom.Arc2D.Double(c - 118, c - 118, 236, 236, 110, 50, java.awt.geom.Arc2D.OPEN));
		g.draw(new java.awt.geom.Arc2D.Double(c - 118, c - 118, 236, 236, 300, 18, java.awt.geom.Arc2D.OPEN));
	}

	// ------------------------------------------------------------------ magma

	/** Fissure lumineuse : tracé brisé, halo orange, cœur jaune. */
	static void crack(Graphics2D g, double x, double y, double ang, double len, float w) {
		Path2D p = new Path2D.Double();
		p.moveTo(x, y);
		double cx = x, cy = y;
		int seg = 4 + rng.nextInt(3);
		for (int s = 0; s < seg; s++) {
			ang += (rng.nextDouble() - 0.5) * 1.1;
			cx += Math.cos(ang) * len / seg;
			cy += Math.sin(ang) * len / seg;
			p.lineTo(cx, cy);
		}
		g.setStroke(new BasicStroke(w * 2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(new Color(0xFF, 0x65, 0x00, 110));
		g.draw(p);
		g.setStroke(new BasicStroke(w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(ORANGE);
		g.draw(p);
		g.setStroke(new BasicStroke(w * 0.45f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(GOLD);
		g.draw(p);
	}

	/** Lueur douce (flou) autour d'une forme : masque teinté, flou en boîte trois fois, composé par-dessus. */
	static void glow(Graphics2D g, Shape s, int radius, Color c, float strength) {
		BufferedImage m = new BufferedImage(BIG, BIG, BufferedImage.TYPE_INT_ARGB);
		Graphics2D mg = m.createGraphics();
		hints(mg);
		mg.setColor(c);
		mg.fill(s);
		mg.setStroke(new BasicStroke(radius * 0.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		mg.draw(s);
		mg.dispose();
		int[] px = m.getRGB(0, 0, BIG, BIG, null, 0, BIG);
		float[][] ch = new float[4][BIG * BIG];
		for (int i = 0; i < px.length; i++) {
			float a = (px[i] >>> 24) / 255f;
			ch[0][i] = a;
			ch[1][i] = (px[i] >> 16 & 255) * a;
			ch[2][i] = (px[i] >> 8 & 255) * a;
			ch[3][i] = (px[i] & 255) * a;
		}
		int r = Math.max(1, radius / 3);
		for (int pass = 0; pass < 3; pass++) {
			for (float[] k : ch) {
				boxBlur(k, r, true);
				boxBlur(k, r, false);
			}
		}
		for (int i = 0; i < px.length; i++) {
			float a = Math.min(1f, ch[0][i] * strength);
			if (a <= 0.004f) {
				px[i] = 0;
				continue;
			}
			float inv = ch[0][i] > 1e-4f ? 1f / ch[0][i] : 0;
			int R = Math.min(255, Math.round(ch[1][i] * inv)), G = Math.min(255, Math.round(ch[2][i] * inv)), B = Math.min(255, Math.round(ch[3][i] * inv));
			px[i] = Math.round(a * 255) << 24 | R << 16 | G << 8 | B;
		}
		m.setRGB(0, 0, BIG, BIG, px, 0, BIG);
		g.drawImage(m, 0, 0, null);
	}

	static void boxBlur(float[] a, int r, boolean horizontal) {
		float[] out = new float[a.length];
		for (int line = 0; line < BIG; line++) {
			float sum = 0;
			for (int i = -r; i <= r; i++) sum += a[idx(line, Math.max(0, Math.min(BIG - 1, i)), horizontal)];
			for (int i = 0; i < BIG; i++) {
				out[idx(line, i, horizontal)] = sum / (2 * r + 1);
				int add = Math.min(BIG - 1, i + r + 1), rem = Math.max(0, i - r);
				sum += a[idx(line, add, horizontal)] - a[idx(line, rem, horizontal)];
			}
		}
		System.arraycopy(out, 0, a, 0, a.length);
	}

	static int idx(int line, int i, boolean horizontal) {
		return horizontal ? line * BIG + i : i * BIG + line;
	}

	/**
	 * Matière de magma : halo, croûte sombre (plaques), fissures incandescentes, cœur chaud vers (hx, hy), contour noir,
	 * reflet sur le haut.
	 */
	static void magma(Graphics2D g, Shape s, double hx, double hy, int cracks, float glowR) {
		Shape clip = g.getClip();
		Rectangle2D b = s.getBounds2D();
		double size = Math.max(b.getWidth(), b.getHeight());
		// halo de chaleur autour de la masse (flou)
		glow(g, s, 16, new Color(0xFF5A00), 0.9f);
		// lave : cœur jaune presque blanc, orange, rouge vers les bords
		g.setPaint(new RadialGradientPaint(new Point2D.Double(hx, hy), (float) (size * 0.55 * glowR), new float[] {0f, 0.2f, 0.5f, 1f},
				new Color[] {HOT, GOLD, ORANGE, RED}));
		g.fill(s);
		g.setClip(intersect(clip, s));
		// croûte : plaques sombres en grille irrégulière, la lave brille dans les joints ; le cœur reste à nu
		double cell = 36;
		for (double y = b.getY() - cell; y < b.getMaxY() + cell; y += cell * 0.86) {
			for (double x = b.getX() - cell; x < b.getMaxX() + cell; x += cell) {
				double px = x + (rng.nextDouble() - 0.5) * cell * 0.4 + ((int) ((y - b.getY()) / (cell * 0.86)) % 2) * cell * 0.5;
				double py = y + (rng.nextDouble() - 0.5) * cell * 0.4;
				double d = Math.hypot(px - hx, py - hy) / size;
				double shrink = Math.max(0, Math.min(1, (d - 0.06 * glowR) / 0.14));
				if (shrink < 0.2) continue;
				double r = cell * 0.5 * (0.6 + 0.4 * shrink);
				Path2D pl = new Path2D.Double();
				int n = 6;
				double a0 = rng.nextDouble();
				for (int j = 0; j < n; j++) {
					double aa = a0 + j * Math.PI * 2 / n, rr = r * (0.9 + rng.nextDouble() * 0.2);
					if (j == 0) pl.moveTo(px + Math.cos(aa) * rr, py + Math.sin(aa) * rr);
					else pl.lineTo(px + Math.cos(aa) * rr, py + Math.sin(aa) * rr);
				}
				pl.closePath();
				double lit = Math.max(0, Math.min(1, 0.75 - (px - b.getX()) / b.getWidth() * 0.5 - (py - b.getY()) / b.getHeight() * 0.6));
				g.setColor(blend(new Color(0x1A0A07), new Color(0x5C2A1C), (float) lit));
				g.fill(pl);
				// arête claire en haut à gauche de la plaque
				g.setColor(blend(new Color(0x3A1A12), new Color(0x8A4A34), (float) lit));
				g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
				g.draw(new Line(px - r * 0.7, py - r * 0.35, px - r * 0.1, py - r * 0.8));
			}
		}
		for (int k = 0; k < cracks; k++) {
			double x = b.getX() + rng.nextDouble() * b.getWidth(), y = b.getY() + rng.nextDouble() * b.getHeight();
			crack(g, x, y, rng.nextDouble() * Math.PI * 2, 22 + rng.nextDouble() * 26, 5.5f);
		}
		g.setClip(clip);
		g.setColor(new Color(0x080403));
		g.setStroke(new BasicStroke(6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(s);
	}

	static final class Line extends java.awt.geom.Line2D.Double {
		Line(double a, double b, double c, double d) {
			super(a, b, c, d);
		}
	}

	/** Gouttes de magma qui pendent / tombent. */
	static void drip(Graphics2D g, double x, double y, double len, double w) {
		Path2D d = new Path2D.Double();
		d.moveTo(x - w, y);
		d.curveTo(x - w, y + len * 0.6, x - w * 0.3, y + len * 0.7, x, y + len);
		d.curveTo(x + w * 0.3, y + len * 0.7, x + w, y + len * 0.6, x + w, y);
		d.closePath();
		g.setColor(new Color(0x0E0806));
		g.setStroke(new BasicStroke(3f));
		g.draw(d);
		g.setPaint(new GradientPaint((float) x, (float) y, ORANGE, (float) x, (float) (y + len), GOLD));
		g.fill(d);
	}

	// ------------------------------------------------------------------ silhouette

	/**
	 * Silhouette Minecraft anonyme (sombre, bordée de lumière orange). (x, y) : pieds, h : hauteur (pixels), bras droit et
	 * gauche (angles depuis le bas, radians, sens horaire = vers l'avant à droite), jambes écartées.
	 */
	static Area figure(double x, double y, double h, double armR, double armL, double legs, double lean) {
		double u = h / 32.0;   // un pixel du modèle
		Area a = new Area();
		AffineTransform base = new AffineTransform();
		base.translate(x, y);
		base.rotate(lean);
		Area body = new Area(new Rectangle2D.Double(-4 * u, -24 * u, 8 * u, 12 * u));
		Area head = new Area(new Rectangle2D.Double(-4 * u, -32 * u, 8 * u, 8 * u));
		a.add(body);
		a.add(head);
		a.add(limb(-2 * u, -12 * u, 4 * u, 12 * u, -legs));
		a.add(limb(2 * u, -12 * u, 4 * u, 12 * u, legs));
		a.add(limb(-6 * u, -24 * u, 4 * u, 12 * u, armL));
		a.add(limb(6 * u, -24 * u, 4 * u, 12 * u, armR));
		a.transform(base);
		return a;
	}

	/** Membre de largeur w, longueur l, pivot (px, py) en haut au centre, tourné de ang. */
	static Area limb(double px, double py, double w, double l, double ang) {
		Area r = new Area(new Rectangle2D.Double(px - w / 2, py, w, l));
		r.transform(AffineTransform.getRotateInstance(ang, px, py));
		return r;
	}

	/** Point au bout d'un membre de la silhouette (même repère que figure). */
	static Point2D.Double hand(double x, double y, double h, double ang, boolean right, double lean) {
		double u = h / 32.0;
		double px = (right ? 6 : -6) * u, py = -24 * u;
		double ex = px - Math.sin(ang) * 11 * u, ey = py + Math.cos(ang) * 11 * u;
		double c = Math.cos(lean), s = Math.sin(lean);
		return new Point2D.Double(x + ex * c - ey * s, y + ex * s + ey * c);
	}

	static void drawFigure(Graphics2D g, Area f) {
		glow(g, f, 10, new Color(0xFF7A20), 0.85f);
		g.setColor(new Color(0x120C0A));
		g.fill(f);
		g.setColor(new Color(0x2A1E1A));
		g.setStroke(new BasicStroke(1.5f));
		g.draw(f);
	}

	// ------------------------------------------------------------------ 0 Dai Funka

	static void daiFunka(Graphics2D g) {
		double fx = 52, fy = 214, fh = 96;
		double armR = -1.9;
		Area fig = figure(fx, fy, fh, armR, 0.55, 0.5, 0.18);
		Point2D.Double h = hand(fx, fy, fh, armR, true, 0.18);
		// poing géant vu de profil, qui part vers le haut-droite
		AffineTransform t = new AffineTransform();
		t.translate(150, 104);
		t.rotate(-0.38);
		// traits de vitesse derrière le poing
		g.setStroke(new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		for (int k = 0; k < 5; k++) {
			Point2D.Double a = new Point2D.Double(), b = new Point2D.Double();
			double o = -40 + k * 20;
			t.transform(new Point2D.Double(-62, o), a);
			t.transform(new Point2D.Double(-120 - rng.nextDouble() * 40, o), b);
			g.setColor(new Color(0xFF, 0xD0, 0x60, 120));
			g.draw(new Line(a.x, a.y, b.x, b.y));
		}
		// avant-bras de magma qui part de la main de la silhouette
		Path2D arm = new Path2D.Double();
		Point2D.Double w0 = new Point2D.Double(), w1 = new Point2D.Double();
		t.transform(new Point2D.Double(-46, -26), w0);
		t.transform(new Point2D.Double(-46, 30), w1);
		arm.moveTo(h.x - 8, h.y + 6);
		arm.lineTo(h.x + 6, h.y - 8);
		arm.lineTo(w0.x, w0.y);
		arm.lineTo(w1.x, w1.y);
		arm.closePath();
		Area armA = new Area(arm);
		// paume massive
		Area fist = new Area(new RoundRectangle2D.Double(-58, -54, 100, 104, 40, 40));
		// quatre doigts repliés : grosses phalanges à l'avant
		Area fingers = new Area();
		for (int k = 0; k < 4; k++) fingers.add(new Area(new RoundRectangle2D.Double(22, -56 + k * 26, 44, 27, 20, 20)));
		fist.add(fingers);
		// pouce replié devant les doigts, en bas
		Area thumb = new Area(new RoundRectangle2D.Double(-10, 30, 60, 28, 24, 24));
		fist.add(thumb);
		fist.transform(t);
		fingers.transform(t);
		thumb.transform(t);
		drawFigure(g, fig);
		magma(g, armA, h.x + 20, h.y - 20, 3, 1.0f);
		Point2D.Double core = new Point2D.Double();
		t.transform(new Point2D.Double(0, -6), core);
		magma(g, fist, core.x, core.y, 6, 1.0f);
		// rainures incandescentes entre les doigts et autour du pouce
		Shape clip = g.getClip();
		g.setClip(intersect(clip, fist));
		g.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		for (int k = 1; k < 4; k++) {
			Point2D.Double a = new Point2D.Double(), b = new Point2D.Double();
			t.transform(new Point2D.Double(18, -56 + k * 26), a);
			t.transform(new Point2D.Double(70, -56 + k * 26), b);
			g.setColor(new Color(0x080403));
			g.draw(new Line(a.x, a.y, b.x, b.y));
			g.setColor(GOLD);
			g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.draw(new Line(a.x, a.y, b.x, b.y));
			g.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		}
		g.setColor(new Color(0x080403));
		g.draw(thumb);
		g.setColor(ORANGE);
		g.setStroke(new BasicStroke(2.2f));
		g.draw(thumb);
		g.setClip(clip);
		// gouttes qui tombent du poing
		Point2D.Double d1 = new Point2D.Double(), d2 = new Point2D.Double();
		t.transform(new Point2D.Double(-34, 50), d1);
		t.transform(new Point2D.Double(14, 58), d2);
		drip(g, d1.x, d1.y - 4, 24, 6);
		drip(g, d2.x, d2.y - 4, 16, 5);
	}

	// ------------------------------------------------------------------ 1 Inugami Guren

	static void inugami(Graphics2D g) {
		double fx = 52, fy = 204, fh = 74;
		double armR = -1.75;
		Area fig = figure(fx, fy, fh, armR, 0.35, 0.4, 0.1);
		Point2D.Double h = hand(fx, fy, fh, armR, true, 0.1);
		drawFigure(g, fig);
		AffineTransform t = new AffineTransform();
		t.translate(150, 112);
		t.rotate(-0.18);
		// cou de magma qui sort du bras
		Path2D neck = new Path2D.Double();
		neck.moveTo(-40, -30);
		neck.curveTo(-70, -10, -80, 40, -96, 62);
		neck.lineTo(-74, 76);
		neck.curveTo(-60, 46, -40, 30, -20, 28);
		neck.closePath();
		Area na = new Area(neck);
		na.transform(t);
		Path2D link = new Path2D.Double();
		Point2D.Double n0 = new Point2D.Double();
		t.transform(new Point2D.Double(-86, 70), n0);
		link.moveTo(h.x - 6, h.y + 6);
		link.lineTo(h.x + 6, h.y - 6);
		link.lineTo(n0.x + 12, n0.y - 6);
		link.lineTo(n0.x - 8, n0.y + 10);
		link.closePath();
		na.add(new Area(link));
		magma(g, na, h.x + 20, h.y - 10, 4, 1.3f);
		// crâne, oreille couchée, crinière hérissée
		Area head = new Area(new Ellipse2D.Double(-46, -46, 86, 76));
		Path2D ear = new Path2D.Double();
		ear.moveTo(-30, -36);
		ear.lineTo(-62, -78);
		ear.lineTo(-6, -44);
		ear.closePath();
		head.add(new Area(ear));
		for (int k = 0; k < 4; k++) {
			Path2D sp = new Path2D.Double();
			double a0 = 2.4 + k * 0.32;
			sp.moveTo(Math.cos(a0) * 36, Math.sin(a0) * 32);
			sp.lineTo(Math.cos(a0 + 0.12) * 64, Math.sin(a0 + 0.12) * 56);
			sp.lineTo(Math.cos(a0 + 0.28) * 36, Math.sin(a0 + 0.28) * 32);
			sp.closePath();
			head.add(new Area(sp));
		}
		// mâchoire supérieure (museau) et inférieure, gueule grande ouverte
		Path2D up = new Path2D.Double();
		up.moveTo(10, -36);
		up.lineTo(84, -18);
		up.lineTo(88, -4);
		up.lineTo(20, 2);
		up.closePath();
		head.add(new Area(up));
		Path2D lo = new Path2D.Double();
		lo.moveTo(4, 14);
		lo.lineTo(70, 42);
		lo.lineTo(64, 54);
		lo.lineTo(-10, 30);
		lo.closePath();
		head.add(new Area(lo));
		head.transform(t);
		// intérieur de la gueule : brasier
		Path2D mouth = new Path2D.Double();
		mouth.moveTo(16, 0);
		mouth.lineTo(86, -4);
		mouth.lineTo(68, 40);
		mouth.lineTo(6, 16);
		mouth.closePath();
		Area ma = new Area(mouth);
		ma.transform(t);
		Rectangle2D hb = head.getBounds2D();
		magma(g, head, hb.getCenterX() + 10, hb.getCenterY() + 6, 10, 0.75f);
		Point2D.Double mc = new Point2D.Double();
		t.transform(new Point2D.Double(40, 14), mc);
		g.setPaint(new RadialGradientPaint(mc, 46, new float[] {0, 0.5f, 1}, new Color[] {HOT, GOLD, ORANGE}));
		g.fill(ma);
		// crocs
		g.setColor(new Color(0xFFF6D8));
		for (int k = 0; k < 4; k++) {
			Path2D f = new Path2D.Double();
			double x = 30 + k * 15;
			f.moveTo(x, -4 + k * 0.5);
			f.lineTo(x + 7, -4 + k * 0.5);
			f.lineTo(x + 3, 12);
			f.closePath();
			Path2D f2 = new Path2D.Double();
			double x2 = 22 + k * 13;
			f2.moveTo(x2, 20 + k * 5);
			f2.lineTo(x2 + 7, 23 + k * 5);
			f2.lineTo(x2 + 5, 8 + k * 5);
			f2.closePath();
			Area fa = new Area(f);
			fa.add(new Area(f2));
			fa.transform(t);
			g.fill(fa);
			g.setColor(new Color(0x0E0806));
			g.setStroke(new BasicStroke(1.6f));
			g.draw(fa);
			g.setColor(new Color(0xFFF6D8));
		}
		// œil furieux
		Path2D eye = new Path2D.Double();
		eye.moveTo(2, -24);
		eye.lineTo(26, -20);
		eye.lineTo(4, -14);
		eye.closePath();
		Area ea = new Area(eye);
		ea.transform(t);
		g.setColor(new Color(0xFF, 0xF2, 0xA0, 120));
		g.setStroke(new BasicStroke(8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(ea);
		g.setColor(HOT);
		g.fill(ea);
		// arcade sourcilière
		Path2D brow = new Path2D.Double();
		brow.moveTo(-6, -30);
		brow.lineTo(34, -26);
		brow.lineTo(30, -20);
		brow.lineTo(-4, -22);
		brow.closePath();
		Area ba = new Area(brow);
		ba.transform(t);
		g.setColor(new Color(0x1A0E0A));
		g.fill(ba);
		Point2D.Double d = new Point2D.Double();
		t.transform(new Point2D.Double(36, 50), d);
		drip(g, d.x, d.y, 18, 4.5);
	}

	// ------------------------------------------------------------------ 2 Meigo

	static void meigo(Graphics2D g) {
		Point2D.Double imp = new Point2D.Double(206, 104);
		double fx = 50, fy = 214, fh = 96;
		double armR = -1.7;
		Area fig = figure(fx, fy, fh, armR, 0.7, 0.6, 0.34);
		Point2D.Double h = hand(fx, fy, fh, armR, true, 0.34);
		// éclat bref de l'impact, derrière la main
		g.setPaint(new RadialGradientPaint(imp, 56, new float[] {0, 0.3f, 1}, new Color[] {new Color(0xFF, 0xF2, 0xA0, 255),
				new Color(0xFF, 0xA0, 0x20, 180), new Color(0xFF, 0x65, 0, 0)}));
		g.fill(new Ellipse2D.Double(imp.x - 56, imp.y - 56, 112, 112));
		g.setStroke(new BasicStroke(4.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		for (int k = 0; k < 2; k++) {
			g.setColor(new Color(0xFF, 0xB0, 0x30, 220 - k * 70));
			double r = 46 + k * 18;
			g.draw(new java.awt.geom.Arc2D.Double(imp.x - r * 0.45, imp.y - r, r * 0.9, 2 * r, -65, 130, java.awt.geom.Arc2D.OPEN));
		}
		// avant-bras massif et anguleux, main ouverte en griffes qui frappe vers la droite
		AffineTransform t = new AffineTransform();
		t.translate(h.x, h.y);
		t.rotate(-0.12);
		Path2D arm = new Path2D.Double();
		arm.moveTo(-12, -18);
		arm.lineTo(30, -30);
		arm.lineTo(70, -26);
		arm.lineTo(74, 26);
		arm.lineTo(30, 26);
		arm.lineTo(-12, 16);
		arm.closePath();
		Area a = new Area(arm);
		a.add(new Area(new RoundRectangle2D.Double(64, -34, 46, 64, 16, 16)));
		Area claws = new Area();
		for (int k = 0; k < 4; k++) {
			double y = -32 + k * 16;
			Path2D f = new Path2D.Double();
			f.moveTo(100, y);
			f.lineTo(130, y - 2);
			f.lineTo(132, y + 13);
			f.lineTo(100, y + 14);
			f.closePath();
			a.add(new Area(f));
			Path2D c = new Path2D.Double();
			c.moveTo(128, y - 2);
			c.lineTo(156, y + 7);
			c.lineTo(130, y + 13);
			c.closePath();
			claws.add(new Area(c));
		}
		Path2D thumb = new Path2D.Double();
		thumb.moveTo(80, 26);
		thumb.lineTo(120, 40);
		thumb.lineTo(110, 52);
		thumb.lineTo(74, 38);
		thumb.closePath();
		a.add(new Area(thumb));
		for (int k = 0; k < 3; k++) {
			Path2D sp = new Path2D.Double();
			double x = 6 + k * 22;
			sp.moveTo(x, -20 - k * 3);
			sp.lineTo(x + 9, -40 - k * 3);
			sp.lineTo(x + 18, -22 - k * 3);
			sp.closePath();
			a.add(new Area(sp));
		}
		a.transform(t);
		claws.transform(t);
		drawFigure(g, fig);
		Point2D.Double core = new Point2D.Double();
		t.transform(new Point2D.Double(100, -4), core);
		// très chaud : fissures très lumineuses
		magma(g, a, core.x, core.y, 14, 1.35f);
		g.setColor(new Color(0x080403));
		g.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(claws);
		g.setPaint(new GradientPaint((float) core.x, (float) core.y, GOLD, (float) imp.x, (float) imp.y, HOT));
		g.fill(claws);
		// projections de magma vers l'avant
		for (int k = 0; k < 8; k++) {
			double ang = -0.9 + rng.nextDouble() * 1.8, d = 34 + rng.nextDouble() * 22;
			double x = imp.x + Math.cos(ang) * d, y = imp.y + Math.sin(ang) * d;
			g.setColor(ORANGE);
			g.setStroke(new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.draw(new Line(x, y, x - Math.cos(ang) * 12, y - Math.sin(ang) * 12));
			g.setColor(GOLD);
			g.fill(new Ellipse2D.Double(x - 3.5, y - 3.5, 7, 7));
		}
	}

	// ------------------------------------------------------------------ 3 Ryusei Kazan

	static void ryusei(Graphics2D g) {
		// poings de magma qui tombent du ciel en diagonale, longues traînées de feu
		double[][] m = {{86, 62, 1.0}, {160, 40, 0.8}, {206, 104, 0.85}, {130, 120, 1.1}, {54, 140, 0.75}};
		for (double[] q : m) {
			double x = q[0], y = q[1], s = q[2];
			Path2D tr = new Path2D.Double();
			tr.moveTo(x - 14 * s, y - 2 * s);
			tr.curveTo(x - 40 * s, y - 40 * s, x - 60 * s, y - 70 * s, x - 70 * s, y - 92 * s);
			tr.curveTo(x - 40 * s, y - 70 * s, x - 10 * s, y - 40 * s, x + 6 * s, y - 16 * s);
			tr.closePath();
			g.setPaint(new GradientPaint((float) x, (float) y, new Color(0xFF, 0xC0, 0x30, 255), (float) (x - 66 * s), (float) (y - 88 * s),
					new Color(0xD5, 0x22, 0x08, 0)));
			g.fill(tr);
			AffineTransform t = new AffineTransform();
			t.translate(x, y);
			t.rotate(0.95);
			t.scale(s, s);
			Area f = new Area(new RoundRectangle2D.Double(-22, -20, 38, 40, 18, 18));
			for (int k = 0; k < 4; k++) f.add(new Area(new RoundRectangle2D.Double(8, -20 + k * 10, 18, 11, 9, 9)));
			f.transform(t);
			Point2D.Double c = new Point2D.Double();
			t.transform(new Point2D.Double(10, 0), c);
			magma(g, f, c.x, c.y, 2, 1.1f);
		}
		// impacts : gerbes de lave au sol
		for (double x : new double[] {48, 196}) {
			double y = BIG * 0.85;
			Path2D e = new Path2D.Double();
			e.moveTo(x - 24, y + 4);
			for (int k = 0; k <= 6; k++) {
				double xx = x - 24 + k * 48 / 6.0, yy = y - (k % 2 == 1 ? 18 + rng.nextDouble() * 14 : 2);
				e.lineTo(xx, yy);
			}
			e.lineTo(x + 24, y + 4);
			e.closePath();
			g.setPaint(new GradientPaint((float) x, (float) (y - 30), GOLD, (float) x, (float) y, ORANGE));
			g.fill(e);
		}
		// la silhouette, jambes écartées, frappe vers le ciel (bras droit levé, bras gauche ramené)
		Area fig = figure(128, 232, 72, -3.0, 1.2, 0.55, 0);
		drawFigure(g, fig);
		Point2D.Double hr = hand(128, 232, 72, -3.0, true, 0);
		g.setColor(new Color(0xFF, 0x80, 0x10, 170));
		g.fill(new Ellipse2D.Double(hr.x - 10, hr.y - 10, 20, 20));
		g.setColor(GOLD);
		g.fill(new Ellipse2D.Double(hr.x - 5, hr.y - 5, 10, 10));
	}

	// ------------------------------------------------------------------ fruit

	/**
	 * Fruit du démon, d'après le modèle du joueur : boule de lobes de roche volcanique facettés (rouge brun, éclairés en haut
	 * à gauche), lave jaune-orange qui brille entre les lobes, une volute jaune en crochet sur chaque lobe, trois coulures
	 * en bas, contour bosselé brun sombre ; tige de bois brune en T, vrille enroulée à gauche, branche relevée à droite.
	 */
	static void fruit(Graphics2D g) {
		double cx = 128, cy = 146, r = 86;
		// silhouette bosselée (les lobes du bord dépassent)
		Path2D outline = new Path2D.Double();
		int seg = 96;
		for (int i = 0; i <= seg; i++) {
			double a = i * Math.PI * 2 / seg;
			double rr = r * (1.0 + 0.045 * Math.cos(a * 9 + 0.7) + 0.02 * Math.cos(a * 5 + 2.1));
			double x = cx + Math.cos(a) * rr, y = cy + Math.sin(a) * rr * 0.97;
			if (i == 0) outline.moveTo(x, y);
			else outline.lineTo(x, y);
		}
		outline.closePath();
		g.setColor(new Color(0x3A1008));
		g.setStroke(new BasicStroke(9f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(outline);
		// lave entre les lobes : jaune au centre, orange, rouge au bord
		g.setPaint(new RadialGradientPaint(new Point2D.Double(cx - 10, cy - 14), (float) r * 1.1f, new float[] {0, 0.45f, 0.8f, 1},
				new Color[] {GOLD, new Color(0xFF9A18), ORANGE, RED}));
		g.fill(outline);
		g.setClip(outline);
		// lobes facettés : rangées décalées, de l'arrière (haut) vers l'avant (bas)
		double lr = 50;
		for (int row = -3; row <= 3; row++) {
			double y = cy + row * lr * 0.84;
			for (int col = -3; col <= 3; col++) {
				double x = cx + col * lr + ((row & 1) != 0 ? lr * 0.5 : 0);
				double dx = (x - cx) / r, dy = (y - cy) / r;
				double d2 = dx * dx + dy * dy;
				if (d2 > 1.25) continue;
				double k = Math.sqrt(Math.max(0.08, 1 - Math.min(1, d2)));
				x += (rng.nextDouble() - 0.5) * 5;
				y += (rng.nextDouble() - 0.5) * 5;
				double rx = lr * 0.6 * (0.66 + 0.34 * k), ry = lr * 0.56 * (0.66 + 0.34 * k);
				facetLobe(g, x, y, rx, ry, k, dx, dy);
			}
		}
		// volume : ombre en bas à droite
		g.setPaint(new RadialGradientPaint(new Point2D.Double(cx - 28, cy - 30), (float) r * 1.3f, new float[] {0, 0.6f, 1},
				new Color[] {new Color(255, 220, 170, 0), new Color(0, 0, 0, 0), new Color(20, 0, 0, 130)}));
		g.fill(outline);
		g.setClip(null);
		// trois coulures de lave
		drip(g, cx - 58, cy + 56, 20, 5.5);
		drip(g, cx + 2, cy + r * 0.9, 20, 6.5);
		drip(g, cx + 60, cy + 54, 18, 5);
		// tige de bois en T : tronc, vrille enroulée à gauche, branche relevée à droite
		double top = cy - r * 0.92;
		Path2D trunk = new Path2D.Double();
		trunk.moveTo(cx + 2, top + 8);
		trunk.curveTo(cx + 3, top - 14, cx - 2, top - 28, cx - 4, top - 40);
		Path2D left = new Path2D.Double();
		left.moveTo(cx - 4, top - 40);
		left.curveTo(cx - 16, top - 50, cx - 36, top - 58, cx - 48, top - 50);
		left.curveTo(cx - 58, top - 42, cx - 50, top - 28, cx - 40, top - 32);
		left.curveTo(cx - 32, top - 37, cx - 37, top - 45, cx - 43, top - 42);
		Path2D right = new Path2D.Double();
		right.moveTo(cx - 4, top - 40);
		right.curveTo(cx + 20, top - 46, cx + 44, top - 44, cx + 60, top - 42);
		right.curveTo(cx + 72, top - 41, cx + 76, top - 50, cx + 74, top - 60);
		Path2D[] parts = {trunk, left, right};
		float[] widths = {15f, 10f, 11f};
		for (int i = 0; i < 3; i++) {
			g.setStroke(new BasicStroke(widths[i] + 6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.setColor(new Color(0x3A220F));
			g.draw(parts[i]);
		}
		for (int i = 0; i < 3; i++) {
			g.setStroke(new BasicStroke(widths[i], BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.setColor(new Color(0x8A5630));
			g.draw(parts[i]);
		}
		for (int i = 0; i < 3; i++) {
			g.setStroke(new BasicStroke(widths[i] * 0.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.setColor(new Color(0xB57A4A));
			g.draw(new AffineTransform(1, 0, 0, 1, -widths[i] * 0.18, -widths[i] * 0.2).createTransformedShape(parts[i]));
		}
	}

	/** Lobe de roche facetté : octogone irrégulier, facette claire en haut à gauche, volute de lave en crochet. */
	static void facetLobe(Graphics2D g, double x, double y, double rx, double ry, double k, double dx, double dy) {
		Path2D p = new Path2D.Double();
		double[] jit = new double[8];
		for (int i = 0; i < 8; i++) jit[i] = 0.9 + rng.nextDouble() * 0.16;
		for (int i = 0; i < 8; i++) {
			double a = Math.PI / 8 + i * Math.PI / 4;
			double px = x + Math.cos(a) * rx * jit[i], py = y + Math.sin(a) * ry * jit[i];
			if (i == 0) p.moveTo(px, py);
			else p.lineTo(px, py);
		}
		p.closePath();
		// bord incandescent (la lave lèche le lobe), contour sombre
		g.setColor(new Color(0xFF, 0xB0, 0x20, 190));
		g.setStroke(new BasicStroke(6.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(p);
		float light = (float) Math.max(0.0, Math.min(1.0, 0.6 - dx * 0.35 - dy * 0.45));
		Color base = blend(new Color(0x6A1E14), new Color(0xA8341C), light);
		g.setColor(base);
		g.fill(p);
		g.setColor(new Color(0x2A0A06));
		g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(p);
		// facette claire (haut gauche) et facette sombre (bas droite)
		Path2D hi = new Path2D.Double();
		hi.moveTo(x - rx * 0.78, y - ry * 0.05);
		hi.lineTo(x - rx * 0.55, y - ry * 0.68);
		hi.lineTo(x + rx * 0.05, y - ry * 0.82);
		hi.lineTo(x + rx * 0.1, y - ry * 0.3);
		hi.lineTo(x - rx * 0.35, y - ry * 0.05);
		hi.closePath();
		g.setColor(blend(new Color(0x9A3A22), new Color(0xD8582E), light));
		g.fill(hi);
		Path2D lo = new Path2D.Double();
		lo.moveTo(x + rx * 0.8, y + ry * 0.05);
		lo.lineTo(x + rx * 0.5, y + ry * 0.75);
		lo.lineTo(x - rx * 0.2, y + ry * 0.85);
		lo.lineTo(x + rx * 0.15, y + ry * 0.35);
		lo.closePath();
		g.setColor(blend(new Color(0x40141A), new Color(0x5E1E1C), light));
		g.fill(lo);
		// volute en crochet : arc large qui s'enroule vers l'intérieur
		Path2D s = new Path2D.Double();
		int n = 24;
		double a0 = Math.PI * (0.85 + rng.nextDouble() * 0.3);
		for (int i = 0; i <= n; i++) {
			double t = i / (double) n;
			double a = a0 + t * Math.PI * 1.5, rr = 0.68 - 0.42 * t;
			double px = x + rx * 0.08 + Math.cos(a) * rx * rr, py = y + ry * 0.05 + Math.sin(a) * ry * rr;
			if (i == 0) s.moveTo(px, py);
			else s.lineTo(px, py);
		}
		float w = (float) (6.4 * (0.55 + 0.45 * k));
		g.setStroke(new BasicStroke(w * 1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(new Color(0xE0, 0x40, 0x08, 210));
		g.draw(s);
		g.setStroke(new BasicStroke(w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(GOLD);
		g.draw(s);
		g.setStroke(new BasicStroke(w * 0.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(new Color(0xFFF2A0));
		g.draw(s);
	}

	static Color blend(Color a, Color b, float k) {
		return new Color(Math.round(a.getRed() + (b.getRed() - a.getRed()) * k), Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * k),
				Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * k));
	}

	// ------------------------------------------------------------------ réduction

	/** 256 -> 64 par moyenne 4 x 4 (alpha prémultiplié), couleurs ramenées sur une grille (aspect pixel art). */
	static BufferedImage down(BufferedImage big, boolean disc) {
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
				if (!disc && A < 110) continue;
				if (!disc) A = 255;   // objet : contour net
				int R = q(r / al), G = q(gg / al), B = q(b / al);
				out.setRGB(x, y, A << 24 | R << 16 | G << 8 | B);
			}
		}
		return out;
	}

	static int q(double v) {
		int i = (int) Math.round(v / 6.0) * 6;
		return Math.max(0, Math.min(255, i));
	}
}
