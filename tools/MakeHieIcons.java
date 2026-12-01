import javax.imageio.ImageIO;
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
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Icônes des techniques du Hie Hie no Mi (barre des techniques, gui/fruit/hie_0..3), dessinées entièrement ici (aucune image
 * copiée) : médaillon bleu nuit à liseré de givre, motif de glace blanc-cyan cerné de bleu foncé.
 *  0 Ice Block : Partisan (trois lances de glace en éventail), 1 Ice Time (main d'où part le gel), 2 Pheasant Beak (faisan
 *  de glace ailes levées, longue queue), 3 Ice Age (pics de glace qui jaillissent du sol devant une onde).
 *
 *   java tools/MakeHieIcons.java src/client/resources/assets/minepiece/textures/gui/fruit
 */
public class MakeHieIcons {
	static final int BIG = 512, OUT = 64;

	public static void main(String[] a) throws Exception {
		File dir = new File(a[0]);
		for (int i = 0; i < 4; i++) {
			BufferedImage big = new BufferedImage(BIG, BIG, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = big.createGraphics();
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
			badge(g);
			Shape glyph = switch (i) {
				case 0 -> partisan();
				case 1 -> hand();
				case 2 -> pheasant();
				default -> iceAge();
			};
			AffineTransform fit = new AffineTransform();
			fit.translate(BIG * 0.5, BIG * 0.5);
			fit.scale(i == 3 ? 0.8 : 0.84, i == 3 ? 0.8 : 0.84);
			fit.translate(-BIG * 0.5, -BIG * 0.5);
			g.setClip(new Ellipse2D.Float(BIG * 0.06f, BIG * 0.06f, BIG * 0.88f, BIG * 0.88f));
			glyph(g, fit.createTransformedShape(glyph));
			if (i == 1) {
				frost(g);
			}
			g.dispose();
			ImageIO.write(down(big), "png", new File(dir, "hie_" + i + ".png"));
		}
		System.out.println("icônes hie_0..3 écrites dans " + dir);
	}

	/** Médaillon : disque bleu (dégradé radial), anneau de givre, contour sombre. */
	static void badge(Graphics2D g) {
		float c = BIG / 2f, r = BIG * 0.47f;
		g.setPaint(new RadialGradientPaint(new Point2D.Float(c, c * 0.8f), r * 1.15f, new float[] {0f, 0.55f, 1f},
				new Color[] {new Color(0x3C8FE0), new Color(0x1A4F9C), new Color(0x0A1F4E)}, MultipleGradientPaint.CycleMethod.NO_CYCLE));
		g.fill(new Ellipse2D.Float(c - r, c - r, 2 * r, 2 * r));
		// reflet doux en haut
		g.setPaint(new GradientPaint(0, c - r, new Color(255, 255, 255, 70), 0, c, new Color(255, 255, 255, 0)));
		g.fill(new Ellipse2D.Float(c - r * 0.8f, c - r * 0.95f, r * 1.6f, r * 1.0f));
		// anneau de givre puis contour
		g.setStroke(new BasicStroke(BIG * 0.03f));
		g.setColor(new Color(0x9FE8FF));
		g.draw(new Ellipse2D.Float(c - r + BIG * 0.02f, c - r + BIG * 0.02f, 2 * r - BIG * 0.04f, 2 * r - BIG * 0.04f));
		g.setStroke(new BasicStroke(BIG * 0.025f));
		g.setColor(new Color(0x061430));
		g.draw(new Ellipse2D.Float(c - r, c - r, 2 * r, 2 * r));
	}

	/** Motif : contour sombre épais, remplissage blanc -> cyan, petit reflet. */
	static void glyph(Graphics2D g, Shape s) {
		g.setStroke(new BasicStroke(BIG * 0.032f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(new Color(0x07224D));
		g.draw(s);
		g.setPaint(new GradientPaint(0, BIG * 0.15f, new Color(0xFFFFFF), 0, BIG * 0.85f, new Color(0x7FD6FF)));
		g.fill(s);
		g.setStroke(new BasicStroke(BIG * 0.008f));
		g.setColor(new Color(255, 255, 255, 170));
		g.draw(s);
	}

	static Path2D poly(double... xy) {
		Path2D p = new Path2D.Double();
		p.moveTo(xy[0] * BIG, xy[1] * BIG);
		for (int i = 2; i < xy.length; i += 2) {
			p.lineTo(xy[i] * BIG, xy[i + 1] * BIG);
		}
		p.closePath();
		return p;
	}

	/** Une lance de partisan verticale (pointe en haut), centrée en 0,5. */
	static Area spear() {
		Area a = new Area(poly(0.5, 0.12, 0.575, 0.27, 0.5, 0.36, 0.425, 0.27));           // fer en losange
		a.add(new Area(poly(0.47, 0.33, 0.39, 0.29, 0.41, 0.36, 0.47, 0.37)));             // aileron gauche
		a.add(new Area(poly(0.53, 0.33, 0.61, 0.29, 0.59, 0.36, 0.53, 0.37)));             // aileron droit
		a.add(new Area(new RoundRectangle2D.Double(0.48 * BIG, 0.34 * BIG, 0.04 * BIG, 0.46 * BIG, 0.02 * BIG, 0.02 * BIG)));   // hampe
		a.add(new Area(poly(0.48, 0.8, 0.52, 0.8, 0.5, 0.87)));                             // pointe du bout
		return a;
	}

	static Shape partisan() {
		Area all = new Area();
		double[] ang = {-32, 0, 32};
		double[] dx = {-0.07, 0.0, 0.07};
		for (int i = 0; i < 3; i++) {
			AffineTransform t = new AffineTransform();
			t.translate(dx[i] * BIG, 0.02 * BIG);
			t.rotate(Math.toRadians(ang[i]), 0.5 * BIG, 0.62 * BIG);
			Area s = spear();
			s.transform(t);
			all.add(s);
		}
		AffineTransform t = AffineTransform.getRotateInstance(Math.toRadians(20), 0.5 * BIG, 0.5 * BIG);
		all.transform(t);
		return all;
	}

	static Shape hand() {
		Area h = new Area(new RoundRectangle2D.Double(0.33 * BIG, 0.47 * BIG, 0.3 * BIG, 0.27 * BIG, 0.12 * BIG, 0.12 * BIG));   // paume
		// quatre doigts écartés (un vrai espace entre chacun : ils restent lisibles une fois réduits)
		double[][] fingers = {{0.318, 0.27, -12}, {0.405, 0.2, -4}, {0.49, 0.2, 4}, {0.575, 0.26, 12}};
		for (double[] f : fingers) {
			Area fa = new Area(new RoundRectangle2D.Double(f[0] * BIG, f[1] * BIG, 0.062 * BIG, (0.53 - f[1]) * BIG, 0.062 * BIG, 0.062 * BIG));
			fa.transform(AffineTransform.getRotateInstance(Math.toRadians(f[2]), (f[0] + 0.031) * BIG, 0.53 * BIG));
			h.add(fa);
		}
		// pouce
		Area thumb = new Area(new RoundRectangle2D.Double(0.24 * BIG, 0.47 * BIG, 0.075 * BIG, 0.2 * BIG, 0.07 * BIG, 0.07 * BIG));
		thumb.transform(AffineTransform.getRotateInstance(Math.toRadians(-38), 0.3 * BIG, 0.62 * BIG));
		h.add(thumb);
		h.add(new Area(new RoundRectangle2D.Double(0.38 * BIG, 0.7 * BIG, 0.2 * BIG, 0.14 * BIG, 0.05 * BIG, 0.05 * BIG)));   // poignet
		h.transform(AffineTransform.getTranslateInstance(-0.03 * BIG, 0));
		return h;
	}

	/** Le gel part de la main : cristaux qui poussent sur son côté droit. */
	static void frost(Graphics2D g) {
		double[][] c = {{0.66, 0.36, 0.11, 25}, {0.72, 0.52, 0.13, 70}, {0.66, 0.66, 0.1, 115}, {0.76, 0.42, 0.07, 45}, {0.74, 0.64, 0.07, 95}};
		for (double[] k : c) {
			Path2D p = poly(0, -1, 0.32, 0, 0, 1, -0.32, 0);
			AffineTransform t = new AffineTransform();
			t.translate(k[0] * BIG, k[1] * BIG);
			t.rotate(Math.toRadians(k[3]));
			t.scale(k[2] * BIG / 2.0, k[2] * BIG / 2.0);
			t.scale(1.0 / BIG, 1.0 / BIG);
			Shape s = t.createTransformedShape(p);
			glyph(g, s);
		}
	}

	static Shape pheasant() {
		// faisan vu de face, en plein vol vers le haut : ailes déployées en V, longue queue en éventail vers le bas
		Area b = new Area(new Ellipse2D.Double(0.44 * BIG, 0.36 * BIG, 0.12 * BIG, 0.26 * BIG));   // corps
		b.add(new Area(new Ellipse2D.Double(0.455 * BIG, 0.24 * BIG, 0.09 * BIG, 0.1 * BIG)));     // tête
		b.add(new Area(poly(0.48, 0.25, 0.5, 0.13, 0.52, 0.25)));                                  // bec
		for (int side = -1; side <= 1; side += 2) {
			// aile : bord d'attaque qui monte, rémiges en dents de scie vers le bas
			double[] w = {0.0, 0.42, 0.16, 0.3, 0.33, 0.16, 0.42, 0.1, 0.38, 0.2, 0.43, 0.22, 0.36, 0.3, 0.4, 0.33, 0.31, 0.38, 0.33, 0.42,
					0.22, 0.44, 0.2, 0.49, 0.0, 0.5};
			double[] p = new double[w.length];
			for (int i = 0; i < w.length; i += 2) {
				p[i] = 0.5 + side * (0.035 + w[i] * 0.8);
				p[i + 1] = w[i + 1];
			}
			b.add(new Area(poly(p)));
		}
		// queue : trois longues plumes en éventail
		b.add(new Area(poly(0.47, 0.58, 0.5, 0.92, 0.53, 0.58)));
		b.add(new Area(poly(0.46, 0.57, 0.36, 0.86, 0.5, 0.6)));
		b.add(new Area(poly(0.54, 0.57, 0.64, 0.86, 0.5, 0.6)));
		return b;
	}

	static Shape iceAge() {
		Area a = new Area();
		// sol
		a.add(new Area(new RoundRectangle2D.Double(0.14 * BIG, 0.7 * BIG, 0.72 * BIG, 0.08 * BIG, 0.04 * BIG, 0.04 * BIG)));
		// pics qui jaillissent, inclinés vers l'extérieur
		double[][] sp = {{0.5, 0.18, 0.09, 0}, {0.36, 0.33, 0.07, -16}, {0.64, 0.33, 0.07, 16}, {0.24, 0.48, 0.055, -28}, {0.76, 0.48, 0.055, 28},
				{0.43, 0.46, 0.05, -6}, {0.57, 0.46, 0.05, 6}};
		for (double[] s : sp) {
			Path2D p = poly(0.5, s[1], 0.5 + s[2], 0.72, 0.5 - s[2], 0.72);
			Area k = new Area(p);
			k.transform(AffineTransform.getTranslateInstance((s[0] - 0.5) * BIG, 0));
			k.transform(AffineTransform.getRotateInstance(Math.toRadians(s[3]), s[0] * BIG, 0.72 * BIG));
			a.add(k);
		}
		return a;
	}

	/** Réduction 512 -> 64 : moyenne des pixels pondérée par la transparence (bords lisses). */
	static BufferedImage down(BufferedImage src) {
		BufferedImage out = new BufferedImage(OUT, OUT, BufferedImage.TYPE_INT_ARGB);
		int k = BIG / OUT;
		for (int y = 0; y < OUT; y++) for (int x = 0; x < OUT; x++) {
			double A = 0, R = 0, G = 0, B = 0;
			for (int sy = 0; sy < k; sy++) for (int sx = 0; sx < k; sx++) {
				int c = src.getRGB(x * k + sx, y * k + sy);
				double al = (c >>> 24) / 255.0;
				A += al;
				R += (c >> 16 & 255) * al;
				G += (c >> 8 & 255) * al;
				B += (c & 255) * al;
			}
			if (A <= 0) continue;
			int al = (int) Math.round(A / (k * k) * 255);
			out.setRGB(x, y, al << 24 | (int) Math.round(R / A) << 16 | (int) Math.round(G / A) << 8 | (int) Math.round(B / A));
		}
		return out;
	}
}
