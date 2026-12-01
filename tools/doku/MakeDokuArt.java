import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.MultipleGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.GeneralPath;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;

import javax.imageio.ImageIO;

/**
 * Doku Doku no Mi : textures dessinées par le code.
 *  - effets : textures/fx/doku/{white, glow, smoke, drop, bubble}.png (teintées en jeu) ;
 *  - logos du HUD : textures/gui/fruit/doku_0..3.png (violet) et doku_red_0..2.png (Venom Demon), médaillons à anneau doré ;
 *  - fruit provisoire : tools/fruits/doku_doku_provisoire.png (à passer dans MakeFruitIcon si le dessin de l'utilisateur manque).
 * Usage (depuis la racine du projet) : java tools/doku/MakeDokuArt.java
 */
public class MakeDokuArt {
	static final File FX = new File("src/client/resources/assets/minepiece/textures/fx/doku");
	static final File GUI = new File("src/client/resources/assets/minepiece/textures/gui/fruit");
	static final File BIG = new File("tools/doku/logos");

	record Pal(Color bgIn, Color bgOut, Color dark, Color mid, Color light, Color rim, Color glow, Color eye) {}

	static final Pal VIOLET = new Pal(new Color(0x3E1260), new Color(0x10041C), new Color(0x2A0848), new Color(0x7A26C2), new Color(0xE9C8FF),
			new Color(0x7DFF3C), new Color(0xA8FF5A), new Color(0xD6FF3A));
	static final Pal RED = new Pal(new Color(0x56101A), new Color(0x170206), new Color(0x3A0408), new Color(0xC0142A), new Color(0xFFD2C8),
			new Color(0xFF8A2E), new Color(0xFF5A36), new Color(0xFFE24A));

	public static void main(String[] a) throws Exception {
		FX.mkdirs();
		GUI.mkdirs();
		BIG.mkdirs();
		fxTextures();
		for (int i = 0; i < 4; i++) {
			BufferedImage big = logo(i, i == 3 ? RED : VIOLET);
			ImageIO.write(big, "png", new File(BIG, "doku_" + i + ".png"));
			ImageIO.write(shrink(big, 64), "png", new File(GUI, "doku_" + i + ".png"));
		}
		for (int i = 0; i < 3; i++) {
			BufferedImage big = logo(i, RED);
			ImageIO.write(big, "png", new File(BIG, "doku_red_" + i + ".png"));
			ImageIO.write(shrink(big, 64), "png", new File(GUI, "doku_red_" + i + ".png"));
		}
		ImageIO.write(fruit(), "png", new File("tools/fruits/doku_doku_provisoire.png"));
		System.out.println("textures Doku écrites");
	}

	// ================================================================== effets

	static void fxTextures() throws Exception {
		BufferedImage white = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) white.setRGB(x, y, 0xFFFFFFFF);
		ImageIO.write(white, "png", new File(FX, "white.png"));

		int n = 64;
		BufferedImage glow = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
			double dx = (x + 0.5) / n * 2 - 1, dy = (y + 0.5) / n * 2 - 1, r2 = dx * dx + dy * dy;
			double al = Math.exp(-r2 * 4.2) * Math.max(0, 1 - r2);
			glow.setRGB(x, y, argb(al, 1, 1, 1));
		}
		ImageIO.write(glow, "png", new File(FX, "glow.png"));

		// fumée : bouffée irrégulière (plusieurs boules douces + bruit), plus claire en haut
		n = 128;
		Random rnd = new Random(7);
		double[][] blobs = new double[9][];
		for (int i = 0; i < blobs.length; i++) {
			double ang = rnd.nextDouble() * Math.PI * 2, d = rnd.nextDouble() * 0.38;
			blobs[i] = new double[] {Math.cos(ang) * d, Math.sin(ang) * d, 0.28 + rnd.nextDouble() * 0.22};
		}
		BufferedImage smoke = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
			double dx = (x + 0.5) / n * 2 - 1, dy = (y + 0.5) / n * 2 - 1;
			double dens = 0;
			for (double[] b : blobs) {
				double ex = dx - b[0], ey = dy - b[1];
				dens += Math.exp(-(ex * ex + ey * ey) / (b[2] * b[2]) * 1.6);
			}
			dens *= 0.75 + 0.25 * noise(dx * 5, dy * 5, 3) + 0.12 * noise(dx * 11, dy * 11, 9);
			double edge = Math.max(0, 1 - Math.sqrt(dx * dx + dy * dy));
			double al = clamp(dens * 0.75) * Math.min(1, edge * 2.2);
			double shade = 0.72 + 0.28 * clamp(0.5 - dy * 0.6 - dx * 0.2);
			smoke.setRGB(x, y, argb(al, shade, shade, shade));
		}
		ImageIO.write(smoke, "png", new File(FX, "smoke.png"));

		// goutte : boule pleine, bord plus sombre, reflet en haut à gauche
		n = 64;
		BufferedImage drop = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
			double dx = (x + 0.5) / n * 2 - 1, dy = (y + 0.5) / n * 2 - 1, r = Math.sqrt(dx * dx + dy * dy);
			double al = clamp((0.86 - r) / 0.12);
			double sh = 0.58 + 0.42 * clamp(1 - r * r) ;
			double hx = dx + 0.3, hy = dy + 0.34, hl = Math.exp(-(hx * hx + hy * hy) * 22);
			sh = Math.min(1, sh + hl * 0.9);
			drop.setRGB(x, y, argb(al, sh, sh, sh));
		}
		ImageIO.write(drop, "png", new File(FX, "drop.png"));

		// bulle : fine pellicule, anneau plus marqué, reflet
		BufferedImage bubble = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
			double dx = (x + 0.5) / n * 2 - 1, dy = (y + 0.5) / n * 2 - 1, r = Math.sqrt(dx * dx + dy * dy);
			double ring = Math.exp(-Math.pow((r - 0.8) / 0.08, 2));
			double film = r < 0.8 ? 0.28 : 0;
			double hx = dx + 0.32, hy = dy + 0.34, hl = Math.exp(-(hx * hx + hy * hy) * 30);
			double al = clamp(Math.max(ring, film) + hl);
			double sh = Math.min(1, 0.8 + hl);
			bubble.setRGB(x, y, argb(r > 0.95 ? 0 : al, sh, sh, sh));
		}
		ImageIO.write(bubble, "png", new File(FX, "bubble.png"));
	}

	// ================================================================== logos

	static BufferedImage logo(int i, Pal p) {
		int S = 512;
		BufferedImage im = new BufferedImage(S, S, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = gfx(im);
		double c = S / 2.0, R = S * 0.47;
		// fond
		g.setPaint(new RadialGradientPaint(new Point2D.Double(c, c * 0.9), (float) R, new float[] {0, 1}, new Color[] {p.bgIn(), p.bgOut()}));
		Ellipse2D disc = new Ellipse2D.Double(c - R, c - R, 2 * R, 2 * R);
		g.fill(disc);
		g.setClip(new Ellipse2D.Double(c - R * 0.86, c - R * 0.86, R * 1.72, R * 1.72));
		// halo toxique au centre
		g.setPaint(new RadialGradientPaint(new Point2D.Double(c, c), (float) (R * 0.8), new float[] {0, 1},
				new Color[] {alpha(p.glow(), 70), alpha(p.glow(), 0)}));
		g.fill(disc);
		switch (i) {
			case 0 -> chloro(g, S, p);
			case 1 -> breath(g, S, p);
			case 2 -> hydra(g, S, p);
			default -> demon(g, S, p);
		}
		g.setClip(null);
		ring(g, c, R);
		g.dispose();
		return im;
	}

	static void ring(Graphics2D g, double c, double R) {
		double w = R * 0.15;
		Area ring = new Area(new Ellipse2D.Double(c - R, c - R, 2 * R, 2 * R));
		ring.subtract(new Area(new Ellipse2D.Double(c - R + w, c - R + w, 2 * (R - w), 2 * (R - w))));
		g.setPaint(new GradientPaint((float) (c - R), (float) (c - R), new Color(0xFFF0B0), (float) (c + R), (float) (c + R), new Color(0x8A5410)));
		g.fill(ring);
		g.setPaint(new RadialGradientPaint(new Point2D.Double(c, c), (float) R, new float[] {0.82f, 0.9f, 1f},
				new Color[] {new Color(255, 230, 150, 0), new Color(255, 236, 170, 110), new Color(90, 50, 10, 160)}));
		g.fill(ring);
		g.setStroke(new BasicStroke((float) (R * 0.025)));
		g.setColor(new Color(0x2A1404));
		g.draw(new Ellipse2D.Double(c - R + w, c - R + w, 2 * (R - w), 2 * (R - w)));
		g.draw(new Ellipse2D.Double(c - R, c - R, 2 * R, 2 * R));
		// petites gemmes violettes sur l'anneau
		for (int k = 0; k < 4; k++) {
			double a = Math.PI / 4 + k * Math.PI / 2, rr = R - w / 2;
			double x = c + Math.cos(a) * rr, y = c + Math.sin(a) * rr, s = w * 0.36;
			g.setPaint(new RadialGradientPaint(new Point2D.Double(x - s * 0.3, y - s * 0.3), (float) s, new float[] {0, 1},
					new Color[] {new Color(0xF0C8FF), new Color(0x5A1890)}));
			g.fill(new Ellipse2D.Double(x - s, y - s, 2 * s, 2 * s));
		}
	}

	/** Boule de poison brillante (reflet, liseré lumineux) en (x, y), rayon r. */
	static void ball(Graphics2D g, double x, double y, double r, Pal p) {
		g.setPaint(new RadialGradientPaint(new Point2D.Double(x - r * 0.35, y - r * 0.4), (float) (r * 1.5), new float[] {0, 0.45f, 1},
				new Color[] {p.light(), p.mid(), p.dark()}));
		g.fill(new Ellipse2D.Double(x - r, y - r, 2 * r, 2 * r));
		g.setPaint(new RadialGradientPaint(new Point2D.Double(x, y), (float) r, new float[] {0.75f, 1}, new Color[] {alpha(p.rim(), 0), alpha(p.rim(), 170)}));
		g.fill(new Ellipse2D.Double(x - r, y - r, 2 * r, 2 * r));
		g.setColor(new Color(255, 255, 255, 220));
		g.fill(new Ellipse2D.Double(x - r * 0.55, y - r * 0.62, r * 0.34, r * 0.22));
		g.setStroke(new BasicStroke((float) (r * 0.07)));
		g.setColor(new Color(0x14041E));
		g.draw(new Ellipse2D.Double(x - r, y - r, 2 * r, 2 * r));
	}

	/** Goutte qui pend (pointe en haut) en (x, y) de rayon r. */
	static void drip(Graphics2D g, double x, double y, double r, Pal p) {
		Path2D d = new Path2D.Double();
		d.moveTo(x, y - r * 2.4);
		d.curveTo(x + r * 0.2, y - r * 1.2, x + r, y - r * 0.6, x + r, y);
		d.curveTo(x + r, y + r * 0.6, x + r * 0.55, y + r, x, y + r);
		d.curveTo(x - r * 0.55, y + r, x - r, y + r * 0.6, x - r, y);
		d.curveTo(x - r, y - r * 0.6, x - r * 0.2, y - r * 1.2, x, y - r * 2.4);
		g.setPaint(new RadialGradientPaint(new Point2D.Double(x - r * 0.3, y - r * 0.2), (float) (r * 1.6), new float[] {0, 1},
				new Color[] {p.light(), p.mid()}));
		g.fill(d);
		g.setStroke(new BasicStroke((float) (r * 0.18)));
		g.setColor(new Color(0x14041E));
		g.draw(d);
	}

	static void chloro(Graphics2D g, int S, Pal p) {
		// flaque en bas
		g.setPaint(new RadialGradientPaint(new Point2D.Double(S * 0.5, S * 0.76), (float) (S * 0.3), new float[] {0, 1},
				new Color[] {p.mid(), p.dark()}));
		g.fill(new Ellipse2D.Double(S * 0.2, S * 0.69, S * 0.6, S * 0.14));
		// deux petites boules lancées (traînées), une grosse qui arrive en bas à droite
		g.setStroke(new BasicStroke(S * 0.025f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		double[][] small = {{0.3, 0.3, 0.075}, {0.47, 0.22, 0.06}};
		for (double[] b : small) {
			for (int k = 1; k <= 3; k++) {
				g.setColor(alpha(p.rim(), 150 - k * 40));
				g.draw(new java.awt.geom.Line2D.Double(S * (b[0] - 0.05 * k), S * (b[1] - 0.04 * k), S * (b[0] - 0.05 * k - 0.04), S * (b[1] - 0.04 * k - 0.03)));
			}
		}
		for (int k = 1; k <= 3; k++) {
			g.setColor(alpha(p.mid(), 200 - k * 50));
			double r = S * (0.15 - 0.03 * k);
			g.fill(new Ellipse2D.Double(S * (0.6 - 0.07 * k) - r, S * (0.55 - 0.06 * k) - r, 2 * r, 2 * r));
		}
		drip(g, S * 0.5, S * 0.7, S * 0.03, p);
		drip(g, S * 0.7, S * 0.72, S * 0.026, p);
		ball(g, S * 0.3, S * 0.3, S * 0.075, p);
		ball(g, S * 0.47, S * 0.22, S * 0.06, p);
		ball(g, S * 0.6, S * 0.55, S * 0.17, p);
		// éclaboussures
		g.setColor(p.rim());
		for (int k = 0; k < 6; k++) {
			double a = Math.PI * (1.1 + k * 0.16), x = S * 0.5 + Math.cos(a) * S * 0.27, y = S * 0.74 + Math.sin(a) * S * 0.1;
			g.fill(new Ellipse2D.Double(x - 5, y - 5, 10, 10));
		}
	}

	static void puff(Graphics2D g, double x, double y, double r, Color in, Color out, int a) {
		g.setPaint(new RadialGradientPaint(new Point2D.Double(x - r * 0.25, y - r * 0.3), (float) (r * 1.2), new float[] {0, 1},
				new Color[] {alpha(in, a), alpha(out, a)}));
		g.fill(new Ellipse2D.Double(x - r, y - r, 2 * r, 2 * r));
	}

	static void breath(Graphics2D g, int S, Pal p) {
		// torrent de gaz qui part de la gauche en haut et roule vers le bas à droite
		Color green = mix(p.rim(), p.dark(), 0.35);
		for (int k = 0; k < 16; k++) {
			double t = k / 15.0;
			double x = S * (0.2 + 0.58 * t), y = S * (0.28 + 0.3 * t * t + 0.08 * Math.sin(t * 6));
			double r = S * (0.05 + 0.13 * t);
			puff(g, x, y, r, k % 3 == 0 ? green : p.mid(), p.dark(), 235);
		}
		for (int k = 0; k < 5; k++) {
			double t = k / 4.0;
			puff(g, S * (0.32 + 0.4 * t), S * (0.7 + 0.04 * Math.sin(k)), S * 0.12, p.mid(), p.dark(), 220);
		}
		// spirale de gaz
		g.setStroke(new BasicStroke(S * 0.018f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(alpha(p.light(), 200));
		g.draw(spiral(S * 0.58, S * 0.55, S * 0.12, 2.2));
		g.setColor(alpha(p.rim(), 210));
		g.draw(spiral(S * 0.36, S * 0.38, S * 0.07, 1.8));
		// gouttes
		drip(g, S * 0.5, S * 0.82, S * 0.022, p);
		drip(g, S * 0.68, S * 0.8, S * 0.018, p);
	}

	static Shape spiral(double x, double y, double r, double turns) {
		Path2D s = new Path2D.Double();
		int n = 80;
		for (int i = 0; i <= n; i++) {
			double t = i / (double) n, a = t * turns * Math.PI * 2, rr = r * (1 - t * 0.85);
			double px = x + Math.cos(a) * rr, py = y + Math.sin(a) * rr;
			if (i == 0) s.moveTo(px, py);
			else s.lineTo(px, py);
		}
		return s;
	}

	static void hydra(Graphics2D g, int S, Pal p) {
		double[][] heads = {{0.25, 0.42, -0.45}, {0.5, 0.3, 0.0}, {0.75, 0.42, 0.45}};
		for (int k = 0; k < 3; k++) {
			double hx = S * heads[k][0], hy = S * heads[k][1], tilt = heads[k][2];
			// cou
			Path2D neck = new Path2D.Double();
			neck.moveTo(S * 0.5, S * 0.92);
			neck.curveTo(S * 0.5, S * 0.7, hx - Math.sin(tilt) * S * 0.2, hy + S * 0.28, hx, hy + S * 0.05);
			g.setStroke(new BasicStroke(S * 0.12f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.setColor(new Color(0x14041E));
			g.draw(neck);
			g.setStroke(new BasicStroke(S * 0.095f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.setPaint(new GradientPaint((float) (hx - S * 0.1), 0, p.mid(), (float) (hx + S * 0.1), 0, p.dark()));
			g.draw(neck);
		}
		for (int k = 0; k < 3; k++) {
			dragonHead(g, S * heads[k][0], S * heads[k][1], S * (k == 1 ? 0.12 : 0.105), heads[k][2], p);
		}
	}

	/** Tête de dragon vue de face / 3/4 : crâne, cornes, gueule ouverte à crocs, yeux luisants. */
	static void dragonHead(Graphics2D g, double x, double y, double r, double tilt, Pal p) {
		Graphics2D h = (Graphics2D) g.create();
		h.translate(x, y);
		h.rotate(tilt * 0.5);
		// cornes
		for (int sd = -1; sd <= 1; sd += 2) {
			Path2D horn = new Path2D.Double();
			horn.moveTo(sd * r * 0.45, -r * 0.6);
			horn.curveTo(sd * r * 0.9, -r * 1.3, sd * r * 1.4, -r * 1.5, sd * r * 1.55, -r * 2.0);
			horn.curveTo(sd * r * 1.1, -r * 1.55, sd * r * 0.75, -r * 1.25, sd * r * 0.15, -r * 0.75);
			horn.closePath();
			h.setColor(mix(p.dark(), Color.BLACK, 0.4));
			h.fill(horn);
			h.setStroke(new BasicStroke((float) (r * 0.1)));
			h.setColor(new Color(0x14041E));
			h.draw(horn);
		}
		// crâne
		Path2D skull = new Path2D.Double();
		skull.moveTo(-r, -r * 0.3);
		skull.curveTo(-r, -r * 1.1, r, -r * 1.1, r, -r * 0.3);
		skull.lineTo(r * 0.7, r * 0.6);
		skull.lineTo(-r * 0.7, r * 0.6);
		skull.closePath();
		h.setPaint(new RadialGradientPaint(new Point2D.Double(-r * 0.3, -r * 0.6), (float) (r * 1.8), new float[] {0, 0.5f, 1},
				new Color[] {p.light(), p.mid(), p.dark()}));
		h.fill(skull);
		// gueule ouverte
		Path2D maw = new Path2D.Double();
		maw.moveTo(-r * 0.62, r * 0.35);
		maw.lineTo(r * 0.62, r * 0.35);
		maw.lineTo(r * 0.4, r * 1.35);
		maw.lineTo(-r * 0.4, r * 1.35);
		maw.closePath();
		h.setColor(new Color(0x12020E));
		h.fill(maw);
		h.setColor(alpha(p.glow(), 150));
		h.fill(new Ellipse2D.Double(-r * 0.3, r * 0.6, r * 0.6, r * 0.5));
		// crocs
		h.setColor(new Color(0xFFF4E4));
		for (int k = -2; k <= 2; k++) {
			Path2D t = new Path2D.Double();
			double tx = k * r * 0.22;
			t.moveTo(tx - r * 0.08, r * 0.35);
			t.lineTo(tx + r * 0.08, r * 0.35);
			t.lineTo(tx, r * (Math.abs(k) == 1 ? 0.85 : 0.6));
			t.closePath();
			h.fill(t);
			Path2D b = new Path2D.Double();
			b.moveTo(tx * 0.7 - r * 0.07, r * 1.35);
			b.lineTo(tx * 0.7 + r * 0.07, r * 1.35);
			b.lineTo(tx * 0.7, r * 1.05);
			b.closePath();
			h.fill(b);
		}
		// mâchoire
		Path2D jaw = new Path2D.Double();
		jaw.moveTo(-r * 0.55, r * 1.3);
		jaw.lineTo(r * 0.55, r * 1.3);
		jaw.lineTo(r * 0.3, r * 1.7);
		jaw.lineTo(-r * 0.3, r * 1.7);
		jaw.closePath();
		h.setPaint(new GradientPaint(0, (float) (r * 1.3), p.mid(), 0, (float) (r * 1.7), p.dark()));
		h.fill(jaw);
		h.setStroke(new BasicStroke((float) (r * 0.12)));
		h.setColor(new Color(0x14041E));
		h.draw(skull);
		h.draw(jaw);
		// yeux luisants (arcade en V)
		for (int sd = -1; sd <= 1; sd += 2) {
			Path2D eye = new Path2D.Double();
			eye.moveTo(sd * r * 0.2, -r * 0.2);
			eye.lineTo(sd * r * 0.72, -r * 0.42);
			eye.lineTo(sd * r * 0.62, -r * 0.08);
			eye.closePath();
			h.setColor(alpha(p.eye(), 120));
			h.fill(new Ellipse2D.Double(sd * r * 0.46 - r * 0.4, -r * 0.62, r * 0.8, r * 0.7));
			h.setColor(p.eye());
			h.fill(eye);
		}
		h.dispose();
	}

	static void demon(Graphics2D g, int S, Pal p) {
		double c = S / 2.0, r = S * 0.2;
		Graphics2D h = (Graphics2D) g.create();
		h.translate(c, c + S * 0.04);
		// fumée derrière
		for (int k = 0; k < 9; k++) {
			double a = Math.PI * (1.05 + k * 0.11);
			puff(h, Math.cos(a) * r * 1.7, Math.sin(a) * r * 1.2 - r * 0.2, r * 0.45, p.mid(), p.dark(), 150);
		}
		// cornes
		for (int sd = -1; sd <= 1; sd += 2) {
			Path2D horn = new Path2D.Double();
			horn.moveTo(sd * r * 0.55, -r * 0.65);
			horn.curveTo(sd * r * 1.15, -r * 1.0, sd * r * 1.55, -r * 1.25, sd * r * 1.35, -r * 2.05);
			horn.curveTo(sd * r * 1.2, -r * 1.4, sd * r * 0.85, -r * 1.15, sd * r * 0.25, -r * 0.95);
			horn.closePath();
			h.setPaint(new GradientPaint(0, (float) (-r * 2), new Color(0x2A0608), 0, (float) (-r * 0.6), new Color(0x6A1018)));
			h.fill(horn);
			h.setStroke(new BasicStroke((float) (r * 0.08)));
			h.setColor(new Color(0x120204));
			h.draw(horn);
		}
		// tête
		Path2D head = new Path2D.Double();
		head.moveTo(-r, -r * 0.3);
		head.curveTo(-r * 1.05, -r * 1.25, r * 1.05, -r * 1.25, r, -r * 0.3);
		head.curveTo(r * 1.05, r * 0.6, r * 0.55, r * 1.15, 0, r * 1.2);
		head.curveTo(-r * 0.55, r * 1.15, -r * 1.05, r * 0.6, -r, -r * 0.3);
		h.setPaint(new RadialGradientPaint(new Point2D.Double(-r * 0.35, -r * 0.6), (float) (r * 2.0), new float[] {0, 0.45f, 1},
				new Color[] {mix(p.light(), p.mid(), 0.45), p.mid(), p.dark()}));
		h.fill(head);
		h.setStroke(new BasicStroke((float) (r * 0.09)));
		h.setColor(new Color(0x120204));
		h.draw(head);
		// arcade furieuse et yeux
		for (int sd = -1; sd <= 1; sd += 2) {
			Path2D brow = new Path2D.Double();
			brow.moveTo(sd * r * 0.08, -r * 0.2);
			brow.lineTo(sd * r * 0.85, -r * 0.62);
			brow.lineTo(sd * r * 0.85, -r * 0.42);
			brow.lineTo(sd * r * 0.12, -r * 0.05);
			brow.closePath();
			h.setColor(p.dark());
			h.fill(brow);
			Path2D eye = new Path2D.Double();
			eye.moveTo(sd * r * 0.18, -r * 0.05);
			eye.lineTo(sd * r * 0.75, -r * 0.35);
			eye.lineTo(sd * r * 0.68, -r * 0.02);
			eye.closePath();
			h.setColor(alpha(p.eye(), 110));
			h.fill(new Ellipse2D.Double(sd * r * 0.45 - r * 0.42, -r * 0.5, r * 0.84, r * 0.6));
			h.setColor(p.eye());
			h.fill(eye);
		}
		// gueule pleine de crocs
		Path2D mouth = new Path2D.Double();
		mouth.moveTo(-r * 0.72, r * 0.3);
		mouth.curveTo(-r * 0.3, r * 0.55, r * 0.3, r * 0.55, r * 0.72, r * 0.3);
		mouth.curveTo(r * 0.5, r * 1.0, -r * 0.5, r * 1.0, -r * 0.72, r * 0.3);
		h.setColor(new Color(0x100002));
		h.fill(mouth);
		h.setColor(alpha(p.glow(), 170));
		h.fill(new Ellipse2D.Double(-r * 0.3, r * 0.55, r * 0.6, r * 0.25));
		h.setColor(new Color(0xFFF2E2));
		for (int k = -3; k <= 3; k++) {
			double tx = k * r * 0.19;
			double top = r * 0.3 + Math.abs(k) * -r * 0.0 + r * 0.17 * (1 - Math.abs(k) / 3.5);
			Path2D t = new Path2D.Double();
			t.moveTo(tx - r * 0.07, top - r * 0.03);
			t.lineTo(tx + r * 0.07, top - r * 0.03);
			t.lineTo(tx, top + r * (Math.abs(k) == 2 ? 0.32 : 0.2));
			t.closePath();
			h.fill(t);
			Path2D b = new Path2D.Double();
			double bot = r * 0.86 - r * 0.2 * Math.abs(k) / 3.0;
			b.moveTo(tx * 0.85 - r * 0.06, bot + r * 0.03);
			b.lineTo(tx * 0.85 + r * 0.06, bot + r * 0.03);
			b.lineTo(tx * 0.85, bot - r * 0.18);
			b.closePath();
			h.fill(b);
		}
		// coulures sous le menton
		for (int k = -1; k <= 1; k++) {
			drip(h, k * r * 0.45, r * (1.45 + Math.abs(k) * -0.15), r * 0.1, p);
		}
		h.dispose();
	}

	// ================================================================== fruit provisoire

	/** Fruit provisoire (d'après le dessin de l'utilisateur) : coupe violette à spirales, couronne de pétales roses, dôme vert, tige rose. */
	static BufferedImage fruit() {
		int S = 512;
		BufferedImage im = new BufferedImage(S, S, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = gfx(im);
		Color out = new Color(0x120414);
		BasicStroke line = new BasicStroke(9f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
		// tige rose recourbée
		Path2D stem = new Path2D.Double();
		stem.moveTo(250, 380);
		stem.curveTo(255, 420, 262, 440, 250, 465);
		stem.curveTo(240, 480, 300, 480, 315, 462);
		g.setStroke(new BasicStroke(34f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(out);
		g.draw(stem);
		g.setStroke(new BasicStroke(22f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(new Color(0xD0287A));
		g.draw(stem);
		g.setStroke(new BasicStroke(10f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(spiral(322, 452, 16, 1.3));
		// coupe violette
		Path2D bowl = new Path2D.Double();
		bowl.moveTo(70, 205);
		bowl.curveTo(60, 330, 160, 395, 256, 395);
		bowl.curveTo(352, 395, 452, 330, 442, 205);
		bowl.closePath();
		g.setPaint(new RadialGradientPaint(new Point2D.Double(210, 250), 260, new float[] {0, 0.6f, 1},
				new Color[] {new Color(0xB45CF0), new Color(0x8A2ED0), new Color(0x4A107A)}));
		g.fill(bowl);
		Shape clip = g.getClip();
		g.setClip(bowl);
		g.setStroke(new BasicStroke(6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		int[][] sw = {{120, 255}, {200, 290}, {300, 285}, {390, 250}, {160, 345}, {255, 350}, {350, 335}, {105, 315}, {415, 310}};
		for (int[] s : sw) {
			g.setColor(new Color(0x5A1490));
			g.draw(spiral(s[0], s[1], 30, 1.6));
			g.setColor(new Color(255, 255, 255, 120));
			g.fill(new Ellipse2D.Double(s[0] - 22, s[1] - 26, 14, 8));
		}
		g.setClip(clip);
		g.setStroke(line);
		g.setColor(out);
		g.draw(bowl);
		// couronne de pétales roses
		for (int k = 0; k < 9; k++) {
			double x = 85 + k * 42.5, top = 150 + Math.abs(k - 4) * 6;
			Path2D pet = new Path2D.Double();
			pet.moveTo(x - 30, 250);
			pet.curveTo(x - 30, 200, x - 8, top + 20, x, top);
			pet.curveTo(x + 8, top + 20, x + 30, 200, x + 30, 250);
			pet.curveTo(x + 18, 268, x - 18, 268, x - 30, 250);
			g.setPaint(new GradientPaint((float) x, (float) top, new Color(0xF060A8), (float) x, 260f, new Color(0xA8105E)));
			g.fill(pet);
			g.setColor(new Color(255, 255, 255, 170));
			g.fill(new Ellipse2D.Double(x - 14, 215, 8, 18));
			g.setStroke(new BasicStroke(6f));
			g.setColor(out);
			g.draw(pet);
		}
		// dôme vert à spirales
		Path2D dome = new Path2D.Double();
		dome.moveTo(120, 200);
		dome.curveTo(120, 60, 392, 60, 392, 200);
		dome.curveTo(330, 175, 182, 175, 120, 200);
		g.setPaint(new RadialGradientPaint(new Point2D.Double(230, 110), 200, new float[] {0, 0.6f, 1},
				new Color[] {new Color(0xC8FF60), new Color(0x78D020), new Color(0x2E7A10)}));
		g.fill(dome);
		g.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(new Color(0x1E5208));
		int[][] dsw = {{190, 140}, {256, 118}, {322, 140}, {225, 175}, {290, 172}, {256, 78}};
		for (int[] s : dsw) {
			g.draw(spiral(s[0], s[1], 18, 1.6));
		}
		g.setStroke(line);
		g.setColor(out);
		g.draw(dome);
		g.dispose();
		return im;
	}

	// ================================================================== outils

	static Graphics2D gfx(BufferedImage im) {
		Graphics2D g = im.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		g.setComposite(AlphaComposite.SrcOver);
		return g;
	}

	/** Réduction par moyennes successives (bords doux, transparence comprise). */
	static BufferedImage shrink(BufferedImage src, int size) {
		BufferedImage cur = src;
		while (cur.getWidth() / 2 >= size) {
			int w = cur.getWidth() / 2;
			BufferedImage half = new BufferedImage(w, w, BufferedImage.TYPE_INT_ARGB);
			for (int y = 0; y < w; y++) for (int x = 0; x < w; x++) {
				double A = 0, R = 0, G = 0, B = 0;
				for (int k = 0; k < 4; k++) {
					int c = cur.getRGB(x * 2 + (k & 1), y * 2 + (k >> 1));
					double a = (c >>> 24) / 255.0;
					A += a;
					R += (c >> 16 & 255) * a;
					G += (c >> 8 & 255) * a;
					B += (c & 255) * a;
				}
				if (A > 0) {
					half.setRGB(x, y, (int) Math.round(A / 4 * 255) << 24 | (int) Math.round(R / A) << 16 | (int) Math.round(G / A) << 8 | (int) Math.round(B / A));
				}
			}
			cur = half;
		}
		return cur;
	}

	static int argb(double a, double r, double g, double b) {
		return (int) Math.round(clamp(a) * 255) << 24 | (int) Math.round(clamp(r) * 255) << 16 | (int) Math.round(clamp(g) * 255) << 8
				| (int) Math.round(clamp(b) * 255);
	}

	static double clamp(double v) {
		return Math.max(0, Math.min(1, v));
	}

	static Color alpha(Color c, int a) {
		return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, Math.min(255, a)));
	}

	static Color mix(Color a, Color b, double t) {
		return new Color((int) (a.getRed() + (b.getRed() - a.getRed()) * t), (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * t),
				(int) (a.getBlue() + (b.getBlue() - a.getBlue()) * t));
	}

	/** Bruit de valeur lissé (0..1). */
	static double noise(double x, double y, int seed) {
		int xi = (int) Math.floor(x), yi = (int) Math.floor(y);
		double fx = x - xi, fy = y - yi;
		fx = fx * fx * (3 - 2 * fx);
		fy = fy * fy * (3 - 2 * fy);
		double a = hash(xi, yi, seed), b = hash(xi + 1, yi, seed), c = hash(xi, yi + 1, seed), d = hash(xi + 1, yi + 1, seed);
		return a + (b - a) * fx + (c - a) * fy + (a - b - c + d) * fx * fy;
	}

	static double hash(int x, int y, int s) {
		long h = x * 374761393L + y * 668265263L + s * 1442695040888963407L;
		h = (h ^ (h >>> 13)) * 1274126177L;
		return ((h ^ (h >>> 16)) & 0xFFFF) / 65535.0;
	}
}
