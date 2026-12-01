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
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Icônes des techniques du Suke Suke no Mi (barre des techniques, gui/fruit/suke_0..3), dessinées entièrement ici (aucune
 * image copiée) : médaillon bleu nuit à liseré turquoise ; motif blanc -> turquoise qui s'efface (transparence), doublé
 * d'un reflet fantôme décalé.
 *  0 Disparition (silhouette qui s'efface), 1 Coup fantôme (poing et traits de vitesse), 2 Lame transparente (croissant
 *  tranchant), 3 Massacre invisible (trois entailles croisées).
 *
 *   java tools/MakeSukeIcons.java src/client/resources/assets/minepiece/textures/gui/fruit
 */
public class MakeSukeIcons {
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
				case 0 -> silhouette();
				case 1 -> fist();
				case 2 -> crescent(0.5, 0.52, 0.32, -105);
				default -> claws();
			};
			g.setClip(new Ellipse2D.Float(BIG * 0.06f, BIG * 0.06f, BIG * 0.88f, BIG * 0.88f));
			if (i == 1) {
				speedLines(g);
			}
			ghost(g, glyph, i == 0);
			glyph(g, glyph, i == 0);
			g.dispose();
			ImageIO.write(down(big), "png", new File(dir, "suke_" + i + ".png"));
		}
		System.out.println("icônes suke_0..3 écrites dans " + dir);
	}

	/** Médaillon : disque bleu nuit (dégradé radial), anneau turquoise, contour sombre. */
	static void badge(Graphics2D g) {
		float c = BIG / 2f, r = BIG * 0.47f;
		g.setPaint(new RadialGradientPaint(new Point2D.Float(c, c * 0.8f), r * 1.15f, new float[] {0f, 0.55f, 1f},
				new Color[] {new Color(0x2C7F9A), new Color(0x163E66), new Color(0x08142E)}, MultipleGradientPaint.CycleMethod.NO_CYCLE));
		g.fill(new Ellipse2D.Float(c - r, c - r, 2 * r, 2 * r));
		g.setPaint(new GradientPaint(0, c - r, new Color(255, 255, 255, 60), 0, c, new Color(255, 255, 255, 0)));
		g.fill(new Ellipse2D.Float(c - r * 0.8f, c - r * 0.95f, r * 1.6f, r * 1.0f));
		g.setStroke(new BasicStroke(BIG * 0.03f));
		g.setColor(new Color(0x40E0D0));
		g.draw(new Ellipse2D.Float(c - r + BIG * 0.02f, c - r + BIG * 0.02f, 2 * r - BIG * 0.04f, 2 * r - BIG * 0.04f));
		g.setStroke(new BasicStroke(BIG * 0.025f));
		g.setColor(new Color(0x04101F));
		g.draw(new Ellipse2D.Float(c - r, c - r, 2 * r, 2 * r));
	}

	/** Reflet fantôme : copie translucide du motif, décalée vers le bas à gauche. */
	static void ghost(Graphics2D g, Shape s, boolean fade) {
		Shape o = AffineTransform.getTranslateInstance(-BIG * 0.045, BIG * 0.035).createTransformedShape(s);
		g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, fade ? 0.22f : 0.3f));
		g.setColor(new Color(0x9FF7EE));
		g.fill(o);
		g.setComposite(AlphaComposite.SrcOver);
	}

	/** Motif : contour sombre, remplissage blanc -> turquoise ; fade = s'efface vers la droite (Disparition). */
	static void glyph(Graphics2D g, Shape s, boolean fade) {
		BufferedImage layer = new BufferedImage(BIG, BIG, BufferedImage.TYPE_INT_ARGB);
		Graphics2D l = layer.createGraphics();
		l.setRenderingHints(g.getRenderingHints());
		l.setStroke(new BasicStroke(BIG * 0.03f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		l.setColor(new Color(0x05223A));
		l.draw(s);
		l.setPaint(new GradientPaint(0, BIG * 0.15f, new Color(0xFFFFFF), 0, BIG * 0.85f, new Color(0x5FE6D8)));
		l.fill(s);
		l.setStroke(new BasicStroke(BIG * 0.008f));
		l.setColor(new Color(255, 255, 255, 170));
		l.draw(s);
		if (fade) {
			// la moitié droite disparaît : opaque à gauche -> presque transparente à droite
			l.setComposite(AlphaComposite.DstIn);
			l.setPaint(new GradientPaint(BIG * 0.36f, 0, new Color(0, 0, 0, 255), BIG * 0.66f, 0, new Color(0, 0, 0, 18)));
			l.fillRect(0, 0, BIG, BIG);
		}
		l.dispose();
		g.drawImage(layer, 0, 0, null);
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

	/** Silhouette humaine (tête, épaules, buste). */
	static Shape silhouette() {
		Area a = new Area(new Ellipse2D.Double(0.405 * BIG, 0.17 * BIG, 0.19 * BIG, 0.2 * BIG));
		a.add(new Area(new RoundRectangle2D.Double(0.28 * BIG, 0.4 * BIG, 0.44 * BIG, 0.5 * BIG, 0.2 * BIG, 0.2 * BIG)));
		a.add(new Area(poly(0.45, 0.35, 0.55, 0.35, 0.56, 0.42, 0.44, 0.42)));
		return a;
	}

	/** Poing fermé vu de côté, tourné vers la droite. */
	static Shape fist() {
		Area a = new Area(new RoundRectangle2D.Double(0.36 * BIG, 0.33 * BIG, 0.33 * BIG, 0.32 * BIG, 0.13 * BIG, 0.13 * BIG));
		// phalanges (bosses à l'avant)
		for (int k = 0; k < 3; k++) {
			a.add(new Area(new Ellipse2D.Double(0.6 * BIG, (0.33 + k * 0.095) * BIG, 0.12 * BIG, 0.11 * BIG)));
		}
		// pouce replié
		a.add(new Area(new RoundRectangle2D.Double(0.42 * BIG, 0.55 * BIG, 0.22 * BIG, 0.1 * BIG, 0.09 * BIG, 0.09 * BIG)));
		// avant-bras
		a.add(new Area(new RoundRectangle2D.Double(0.2 * BIG, 0.4 * BIG, 0.22 * BIG, 0.19 * BIG, 0.06 * BIG, 0.06 * BIG)));
		Area gaps = new Area();
		for (int k = 1; k < 3; k++) {
			gaps.add(new Area(new RoundRectangle2D.Double(0.58 * BIG, (0.327 + k * 0.095) * BIG, 0.14 * BIG, 0.012 * BIG, 0.01 * BIG, 0.01 * BIG)));
		}
		a.subtract(gaps);
		a.transform(AffineTransform.getTranslateInstance(0.04 * BIG, 0.01 * BIG));
		return a;
	}

	/** Traits de vitesse derrière le poing. */
	static void speedLines(Graphics2D g) {
		g.setStroke(new BasicStroke(BIG * 0.026f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		double[][] l = {{0.1, 0.38, 0.24}, {0.06, 0.5, 0.22}, {0.11, 0.62, 0.26}};
		for (double[] s : l) {
			g.setPaint(new GradientPaint((float) (s[0] * BIG), 0, new Color(64, 224, 208, 0), (float) (s[2] * BIG), 0,
					new Color(159, 247, 238, 220)));
			g.drawLine((int) (s[0] * BIG), (int) (s[1] * BIG), (int) (s[2] * BIG), (int) (s[1] * BIG));
		}
	}

	/** Croissant tranchant (lame), centré en (cx, cy), rayon r, tourné de deg. */
	static Area crescent(double cx, double cy, double r, double deg) {
		Area a = new Area(new Ellipse2D.Double((cx - r) * BIG, (cy - r) * BIG, 2 * r * BIG, 2 * r * BIG));
		double o = r * 0.5;
		a.subtract(new Area(new Ellipse2D.Double((cx - r + o) * BIG, (cy - r - o * 0.35) * BIG, 2 * r * BIG, 2 * r * BIG)));
		a.transform(AffineTransform.getRotateInstance(Math.toRadians(deg), cx * BIG, cy * BIG));
		return a;
	}

	/** Trois entailles parallèles en diagonale (coups rapides). */
	static Shape claws() {
		Area a = new Area();
		for (int k = -1; k <= 1; k++) {
			Path2D p = new Path2D.Double();
			double dx = k * 0.13;
			p.moveTo((0.28 + dx) * BIG, 0.2 * BIG);
			p.quadTo((0.5 + dx) * BIG, 0.42 * BIG, (0.72 + dx) * BIG, 0.8 * BIG);
			p.quadTo((0.46 + dx) * BIG, 0.5 * BIG, (0.28 + dx) * BIG, 0.2 * BIG);
			p.closePath();
			Area s = new Area(new BasicStroke(BIG * 0.03f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND).createStrokedShape(p));
			s.add(new Area(p));
			a.add(s);
		}
		return a;
	}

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
