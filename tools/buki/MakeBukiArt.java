import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;

/**
 * Buki Buki no Mi : textures d'effets (fx/buki : glow, smoke, flash, ring) et logos ronds PROVISOIRES du HUD
 * (gui/fruit/buki_0..3 : Revolver Arm, Gatling Girl, Espada Girl, Missile Girl), dessinés en 256 px puis réduits à 64 px.
 *
 *   java tools/buki/MakeBukiArt.java
 *
 * Pour remplacer un logo par celui du joueur : java tools/CutRoundLogo.java <image> src/client/resources/assets/minepiece/textures/gui/fruit/buki_N.png 64
 */
public class MakeBukiArt {
	static final String ASSETS = "src/client/resources/assets/minepiece/textures/";

	public static void main(String[] a) throws Exception {
		new File(ASSETS + "fx/buki").mkdirs();
		ImageIO.write(glow(64), "png", new File(ASSETS + "fx/buki/glow.png"));
		ImageIO.write(smoke(128), "png", new File(ASSETS + "fx/buki/smoke.png"));
		ImageIO.write(flash(128), "png", new File(ASSETS + "fx/buki/flash.png"));
		ImageIO.write(ring(128), "png", new File(ASSETS + "fx/buki/ring.png"));
		for (int i = 0; i < 4; i++) {
			BufferedImage big = logo(i, 256);
			ImageIO.write(down(big, 64), "png", new File(ASSETS + "gui/fruit/buki_" + i + ".png"));
			new File("tools/buki/logos").mkdirs();
			ImageIO.write(big, "png", new File("tools/buki/logos/buki_" + i + "_256.png"));
		}
		System.out.println("Textures et logos du Buki Buki no Mi écrits.");
	}

	// ------------------------------------------------------------------ effets

	static BufferedImage glow(int n) {
		BufferedImage im = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
			double dx = (x + 0.5) / n * 2 - 1, dy = (y + 0.5) / n * 2 - 1;
			double r = Math.sqrt(dx * dx + dy * dy);
			double v = Math.max(0, 1 - r);
			v = v * v * (0.55 + 0.45 * Math.exp(-r * r * 18));
			im.setRGB(x, y, argb(v, 255, 255, 255));
		}
		return im;
	}

	static BufferedImage smoke(int n) {
		BufferedImage im = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		Random rnd = new Random(7);
		double[][] blobs = new double[14][3];
		for (double[] b : blobs) {
			double ang = rnd.nextDouble() * Math.PI * 2, d = rnd.nextDouble() * 0.38;
			b[0] = Math.cos(ang) * d;
			b[1] = Math.sin(ang) * d;
			b[2] = 0.22 + rnd.nextDouble() * 0.22;
		}
		for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
			double px = (x + 0.5) / n * 2 - 1, py = (y + 0.5) / n * 2 - 1;
			double v = 0;
			for (double[] b : blobs) {
				double dx = px - b[0], dy = py - b[1];
				v += Math.exp(-(dx * dx + dy * dy) / (b[2] * b[2]));
			}
			double r = Math.sqrt(px * px + py * py);
			v = Math.min(1, v * 0.5) * Math.max(0, 1 - r * r);
			double shade = 0.78 + 0.22 * (1 - py) * 0.5;
			int c = (int) (255 * shade);
			im.setRGB(x, y, argb(Math.min(1, v * 1.2), c, c, c));
		}
		return im;
	}

	static BufferedImage flash(int n) {
		BufferedImage im = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
			double px = (x + 0.5) / n * 2 - 1, py = (y + 0.5) / n * 2 - 1;
			double r = Math.sqrt(px * px + py * py), ang = Math.atan2(py, px);
			double spikes = Math.pow(Math.abs(Math.cos(ang * 4)), 18) * Math.max(0, 1 - r) * 1.2
					+ Math.pow(Math.abs(Math.cos(ang * 4 + Math.PI / 4)), 30) * Math.max(0, 1 - r * 1.4) * 0.8;
			double core = Math.exp(-r * r * 22) + 0.45 * Math.max(0, 1 - r * 1.8);
			double v = Math.min(1, core + spikes);
			im.setRGB(x, y, argb(v, 255, 255, 255));
		}
		return im;
	}

	static BufferedImage ring(int n) {
		BufferedImage im = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
			double px = (x + 0.5) / n * 2 - 1, py = (y + 0.5) / n * 2 - 1;
			double r = Math.sqrt(px * px + py * py);
			double v = Math.exp(-Math.pow((r - 0.86) / 0.06, 2)) + 0.25 * Math.exp(-Math.pow((r - 0.7) / 0.12, 2));
			v *= r < 1 ? 1 : 0;
			im.setRGB(x, y, argb(Math.min(1, v), 255, 255, 255));
		}
		return im;
	}

	static int argb(double a, int r, int g, int b) {
		int al = (int) Math.round(Math.max(0, Math.min(1, a)) * 255);
		return al << 24 | r << 16 | g << 8 | b;
	}

	// ------------------------------------------------------------------ logos

	static BufferedImage logo(int kind, int n) {
		BufferedImage im = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = im.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		double c = n / 2.0, R = n / 2.0 - 2;
		Shape disc = new Ellipse2D.Double(c - R, c - R, 2 * R, 2 * R);
		Color[] bg = switch (kind) {
			case 0 -> new Color[] {new Color(0x4A5A7A), new Color(0x101622)};
			case 1 -> new Color[] {new Color(0x5E6A3A), new Color(0x161A0C)};
			case 2 -> new Color[] {new Color(0x6A7C98), new Color(0x141A28)};
			default -> new Color[] {new Color(0xE0662A), new Color(0x2A0A08)};
		};
		g.setPaint(new RadialGradientPaint(new Point2D.Double(c, c * 0.85), (float) R, new float[] {0f, 1f}, bg));
		g.fill(disc);
		Shape old = g.getClip();
		g.setClip(disc);
		switch (kind) {
			case 0 -> revolverLogo(g, n);
			case 1 -> gatlingLogo(g, n);
			case 2 -> espadaLogo(g, n);
			default -> missileLogo(g, n);
		}
		g.setClip(old);
		// anneau doré
		g.setStroke(new BasicStroke(n * 0.055f));
		g.setPaint(new GradientPaint(0, 0, new Color(0xF4D47A), n, n, new Color(0x8A6420)));
		g.draw(new Ellipse2D.Double(c - R + n * 0.027, c - R + n * 0.027, 2 * R - n * 0.054, 2 * R - n * 0.054));
		g.setStroke(new BasicStroke(n * 0.012f));
		g.setColor(new Color(0x2A1C08));
		g.draw(new Ellipse2D.Double(c - R + 1, c - R + 1, 2 * R - 2, 2 * R - 2));
		g.draw(new Ellipse2D.Double(c - R + n * 0.055, c - R + n * 0.055, 2 * R - n * 0.11, 2 * R - n * 0.11));
		g.dispose();
		return im;
	}

	static void ink(Graphics2D g, Shape s, Color fill, int n) {
		g.setColor(fill);
		g.fill(s);
		g.setStroke(new BasicStroke(n * 0.018f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(new Color(0x0C0C12));
		g.draw(s);
	}

	static void star(Graphics2D g, double x, double y, double r, Color c, int n) {
		Path2D p = new Path2D.Double();
		for (int i = 0; i < 16; i++) {
			double ang = i * Math.PI / 8, rr = i % 2 == 0 ? r : r * 0.42;
			if (i == 0) p.moveTo(x + Math.cos(ang) * rr, y + Math.sin(ang) * rr);
			else p.lineTo(x + Math.cos(ang) * rr, y + Math.sin(ang) * rr);
		}
		p.closePath();
		g.setColor(c);
		g.fill(p);
		g.setColor(new Color(255, 255, 230));
		g.fill(new Ellipse2D.Double(x - r * 0.3, y - r * 0.3, r * 0.6, r * 0.6));
	}

	static void revolverLogo(Graphics2D g, int n) {
		AffineTransform at = g.getTransform();
		g.rotate(-Math.PI / 5, n / 2.0, n / 2.0);
		double y = n * 0.5;
		// manche bordeaux à volant blanc (robe de Baby 5), puis l'avant-bras devenu revolver
		ink(g, new RoundRectangle2D.Double(n * 0.0, y - n * 0.1, n * 0.26, n * 0.2, n * 0.06, n * 0.06), new Color(0x6C1A32), n);
		ink(g, new RoundRectangle2D.Double(n * 0.22, y - n * 0.12, n * 0.07, n * 0.24, n * 0.04, n * 0.04), new Color(0xF4F1EA), n);
		ink(g, new Rectangle2D.Double(n * 0.28, y - n * 0.1, n * 0.08, n * 0.2), new Color(0x3E4552), n);
		ink(g, new Ellipse2D.Double(n * 0.33, y - n * 0.13, n * 0.17, n * 0.26), new Color(0x5A6272), n);
		g.setColor(new Color(0x252932));
		for (int i = -1; i <= 1; i++) g.fill(new Rectangle2D.Double(n * 0.36, y + i * n * 0.06 - n * 0.012, n * 0.11, n * 0.024));
		ink(g, new Rectangle2D.Double(n * 0.49, y - n * 0.05, n * 0.33, n * 0.1), new Color(0x4A5262), n);
		g.setColor(new Color(0x8C96A6));
		g.fill(new Rectangle2D.Double(n * 0.5, y - n * 0.04, n * 0.31, n * 0.025));
		ink(g, new Rectangle2D.Double(n * 0.76, y - n * 0.085, n * 0.025, n * 0.04), new Color(0x252932), n);
		star(g, n * 0.88, y, n * 0.13, new Color(0xFFB040), n);
		g.setTransform(at);
	}

	static void gatlingLogo(Graphics2D g, int n) {
		AffineTransform at = g.getTransform();
		g.rotate(-Math.PI / 6, n / 2.0, n / 2.0);
		double y = n * 0.52;
		ink(g, new RoundRectangle2D.Double(n * 0.08, y - n * 0.17, n * 0.3, n * 0.34, n * 0.08, n * 0.08), new Color(0x5F6C3B), n);
		g.setColor(new Color(0x394124));
		g.fill(new Rectangle2D.Double(n * 0.16, y - n * 0.17, n * 0.04, n * 0.34));
		g.fill(new Rectangle2D.Double(n * 0.28, y - n * 0.17, n * 0.04, n * 0.34));
		for (int i = 0; i < 4; i++) {
			double yy = y - n * 0.135 + i * n * 0.09;
			ink(g, new Rectangle2D.Double(n * 0.37, yy - n * 0.028, n * 0.42, n * 0.056), new Color(0x4A5141), n);
			g.setColor(new Color(0x8A9478));
			g.fill(new Rectangle2D.Double(n * 0.38, yy - n * 0.022, n * 0.4, n * 0.014));
		}
		ink(g, new Rectangle2D.Double(n * 0.55, y - n * 0.17, n * 0.04, n * 0.34), new Color(0x394124), n);
		for (int i = 0; i < 4; i++) {
			double yy = y - n * 0.135 + i * n * 0.09;
			star(g, n * 0.83, yy, n * 0.06, new Color(0xFFB040), n);
		}
		g.setColor(new Color(0xD0A443));
		for (int i = 0; i < 3; i++) g.fill(new RoundRectangle2D.Double(n * (0.16 + i * 0.07), y + n * 0.2, n * 0.035, n * 0.08, n * 0.02, n * 0.02));
		g.setTransform(at);
	}

	static void espadaLogo(Graphics2D g, int n) {
		// lame courbe blanche au dos noir ondulé, ceinture de cuir à la base
		Path2D blade = new Path2D.Double();
		blade.moveTo(n * 0.42, n * 0.9);
		blade.curveTo(n * 0.3, n * 0.62, n * 0.3, n * 0.3, n * 0.62, n * 0.06);
		blade.curveTo(n * 0.5, n * 0.3, n * 0.56, n * 0.62, n * 0.62, n * 0.9);
		blade.closePath();
		ink(g, blade, new Color(0xF3F4F7), n);
		Path2D dark = new Path2D.Double();
		dark.moveTo(n * 0.62, n * 0.9);
		dark.curveTo(n * 0.56, n * 0.62, n * 0.5, n * 0.3, n * 0.62, n * 0.06);
		for (int i = 0; i <= 10; i++) {
			double t = i / 10.0;
			double x = n * (0.6 - 0.12 * Math.sin(t * Math.PI) + 0.03 * Math.sin(t * 22)), yy = n * (0.1 + 0.8 * t);
			dark.lineTo(x - n * 0.035, yy);
		}
		dark.closePath();
		g.setColor(new Color(0x1A1B26));
		Shape clip = g.getClip();
		g.clip(blade);
		g.fill(dark);
		g.setColor(new Color(0xC6CCD6));
		for (int i = 0; i < 4; i++) g.fill(new Rectangle2D.Double(n * 0.2, n * (0.2 + i * 0.17), n * 0.4, n * 0.04));
		g.setClip(clip);
		g.setStroke(new BasicStroke(n * 0.018f));
		g.setColor(new Color(0x0C0C12));
		g.draw(blade);
		ink(g, new RoundRectangle2D.Double(n * 0.33, n * 0.72, n * 0.34, n * 0.08, n * 0.03, n * 0.03), new Color(0x7A4A24), n);
		ink(g, new Ellipse2D.Double(n * 0.45, n * 0.725, n * 0.1, n * 0.07), new Color(0x8E3ED0), n);
		g.setColor(new Color(0xE2BC50));
		g.fill(new Ellipse2D.Double(n * 0.37, n * 0.745, n * 0.03, n * 0.03));
		g.fill(new Ellipse2D.Double(n * 0.6, n * 0.745, n * 0.03, n * 0.03));
		ink(g, new Arc2D.Double(n * 0.28, n * 0.76, n * 0.44, n * 0.2, 0, 180, Arc2D.CHORD), new Color(0x6C1A32), n);
	}

	static void missileLogo(Graphics2D g, int n) {
		star(g, n * 0.3, n * 0.72, n * 0.26, new Color(0xFFD060), n);
		AffineTransform at = g.getTransform();
		g.rotate(-Math.PI / 4, n / 2.0, n / 2.0);
		double y = n * 0.5;
		ink(g, new Rectangle2D.Double(n * 0.22, y - n * 0.12, n * 0.4, n * 0.24), new Color(0x2B2E37), n);
		Path2D nose = new Path2D.Double();
		nose.moveTo(n * 0.62, y - n * 0.12);
		nose.curveTo(n * 0.78, y - n * 0.12, n * 0.86, y - n * 0.04, n * 0.9, y);
		nose.curveTo(n * 0.86, y + n * 0.04, n * 0.78, y + n * 0.12, n * 0.62, y + n * 0.12);
		nose.closePath();
		ink(g, nose, new Color(0x15161C), n);
		g.setColor(new Color(0x9AA0AE));
		g.fill(new Ellipse2D.Double(n * 0.7, y - n * 0.09, n * 0.08, n * 0.03));
		ink(g, new Rectangle2D.Double(n * 0.42, y - n * 0.125, n * 0.08, n * 0.25), new Color(0x6C1A32), n);
		g.setColor(new Color(0xF4F1EA));
		g.fill(new Rectangle2D.Double(n * 0.5, y - n * 0.125, n * 0.015, n * 0.25));
		Path2D fin1 = new Path2D.Double();
		fin1.moveTo(n * 0.22, y - n * 0.12);
		fin1.lineTo(n * 0.1, y - n * 0.28);
		fin1.lineTo(n * 0.36, y - n * 0.12);
		fin1.closePath();
		ink(g, fin1, new Color(0xA0182A), n);
		Path2D fin2 = new Path2D.Double();
		fin2.moveTo(n * 0.22, y + n * 0.12);
		fin2.lineTo(n * 0.1, y + n * 0.28);
		fin2.lineTo(n * 0.36, y + n * 0.12);
		fin2.closePath();
		ink(g, fin2, new Color(0xA0182A), n);
		g.setTransform(at);
	}

	static BufferedImage down(BufferedImage src, int n) {
		int f = src.getWidth() / n;
		BufferedImage out = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
			double a = 0, r = 0, g = 0, b = 0;
			for (int j = 0; j < f; j++) for (int i = 0; i < f; i++) {
				int p = src.getRGB(x * f + i, y * f + j);
				double al = (p >>> 24) / 255.0;
				a += al;
				r += (p >> 16 & 255) * al;
				g += (p >> 8 & 255) * al;
				b += (p & 255) * al;
			}
			if (a <= 0) continue;
			out.setRGB(x, y, argb(a / (f * f), (int) Math.round(r / a), (int) Math.round(g / a), (int) Math.round(b / a)));
		}
		return out;
	}
}
