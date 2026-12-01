import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.MultipleGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;
import javax.imageio.ImageIO;

/**
 * Textures du Bara Bara no Mi (Baggy le Clown) :
 *  - textures/fx/bara/trail.png  : traînée (blanc ; opaque au centre v = 0,5, bords doux) ;
 *  - textures/fx/bara/swirl.png  : spirale de coupure (rouge, orange, jaune) posée sur chaque coupure du corps ;
 *  - textures/fx/bara/ring.png   : anneau doux (ondes de choc, cercle au sol) ;
 *  - textures/fx/bara/star.png   : éclat d'impact à quatre branches ;
 *  - textures/fx/bara/flat.png   : blanc uni (confettis, teintés au rendu) ;
 *  - textures/gui/fruit/bara_0..3.png : logos des quatre techniques (64 x 64, médaillon rouge et or) :
 *    W Poing fusée, X Bara Bara Festival, C Corps morcelé, V Tornade Bara Bara.
 * Lancer depuis la racine du projet : java tools/MakeBaraTextures.java
 */
public class MakeBaraTextures {
	static final String ASSETS = "src/client/resources/assets/minepiece/textures/";

	static final Color SKIN = new Color(0xF2C29A), SKIN_DARK = new Color(0xC98E66), SKIN_LIGHT = new Color(0xFFDDBE);
	static final Color RED = new Color(0xD8301E), ORANGE = new Color(0xFF8A2A), YELLOW = new Color(0xFFD23A);
	static final Color OUTLINE = new Color(0x2A0E0A);
	static final Color BLUE = new Color(0x3C7BD8), STRIPE = new Color(0xF4EEE6);

	public static void main(String[] args) throws Exception {
		new File(ASSETS + "fx/bara").mkdirs();
		ImageIO.write(trail(), "png", new File(ASSETS + "fx/bara/trail.png"));
		ImageIO.write(swirl(), "png", new File(ASSETS + "fx/bara/swirl.png"));
		ImageIO.write(ring(), "png", new File(ASSETS + "fx/bara/ring.png"));
		ImageIO.write(star(), "png", new File(ASSETS + "fx/bara/star.png"));
		ImageIO.write(flat(), "png", new File(ASSETS + "fx/bara/flat.png"));
		ImageIO.write(arena(), "png", new File(ASSETS + "fx/bara/arena.png"));
		ImageIO.write(wind(), "png", new File(ASSETS + "fx/bara/wind.png"));
		for (int i = 0; i < 4; i++) {
			ImageIO.write(icon(i), "png", new File(ASSETS + "gui/fruit/bara_" + i + ".png"));
		}
		// anciennes icônes 5 et 6 (page 2) : le fruit n'a plus que quatre techniques
		for (int i = 4; i < 6; i++) {
			new File(ASSETS + "gui/fruit/bara_" + i + ".png").delete();
		}
		System.out.println("ok");
	}

	// ------------------------------------------------------------------ effets

	static BufferedImage trail() {
		BufferedImage img = new BufferedImage(16, 32, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 32; y++) {
			float v = (y + 0.5F) / 32.0F;
			double d = Math.abs(v - 0.5) * 2.0;
			double a = Math.pow(Math.max(0, 1.0 - d), 1.6);
			double core = Math.max(0, 1.0 - d * 3.0);
			int c = mix(0xFFFFFF, 0xFFFFFF, 0);
			for (int x = 0; x < 16; x++) {
				img.setRGB(x, y, (int) (Math.min(1.0, a * 0.85 + core * 0.4) * 255) << 24 | c);
			}
		}
		return img;
	}

	/** Spirale à trois bras, du jaune (centre) au rouge (bout), halo orangé. */
	static BufferedImage swirl() {
		int n = 64;
		BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		aa(g);
		// halo
		g.setPaint(new RadialGradientPaint(new Point2D.Double(32, 32), 31, new float[] {0.0F, 0.55F, 1.0F},
				new Color[] {new Color(255, 170, 70, 150), new Color(240, 80, 30, 60), new Color(200, 40, 20, 0)}));
		g.fill(new Ellipse2D.Double(1, 1, 62, 62));
		for (int arm = 0; arm < 3; arm++) {
			double a0 = arm * Math.PI * 2 / 3;
			for (int k = 0; k < 120; k++) {
				double s = k / 119.0;
				double ang = a0 + s * Math.PI * 1.55;
				double r = 3.0 + s * 24.0;
				double w = 6.5 * (1.0 - s * 0.75);
				Color c = s < 0.35 ? lerp(YELLOW, ORANGE, s / 0.35) : lerp(ORANGE, RED, (s - 0.35) / 0.65);
				g.setColor(c);
				g.fill(new Ellipse2D.Double(32 + Math.cos(ang) * r - w / 2, 32 + Math.sin(ang) * r - w / 2, w, w));
			}
		}
		g.setColor(new Color(0xFFF4D0));
		g.fill(new Ellipse2D.Double(28, 28, 8, 8));
		g.dispose();
		return img;
	}

	static BufferedImage ring() {
		int n = 64;
		BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < n; y++) {
			for (int x = 0; x < n; x++) {
				double dx = (x + 0.5) / n * 2 - 1, dy = (y + 0.5) / n * 2 - 1;
				double r = Math.sqrt(dx * dx + dy * dy);
				double a = Math.exp(-Math.pow((r - 0.84) / 0.07, 2)) + 0.25 * Math.exp(-Math.pow((r - 0.70) / 0.14, 2));
				if (r > 0.99) a = 0;
				img.setRGB(x, y, (int) (Math.min(1.0, a) * 255) << 24 | 0xFFFFFF);
			}
		}
		return img;
	}

	static BufferedImage star() {
		int n = 64;
		BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < n; y++) {
			for (int x = 0; x < n; x++) {
				double dx = (x + 0.5) / n * 2 - 1, dy = (y + 0.5) / n * 2 - 1;
				double r = Math.sqrt(dx * dx + dy * dy);
				double ang = Math.atan2(dy, dx);
				double spikes = Math.pow(Math.abs(Math.cos(ang * 2)), 18) * Math.max(0, 1 - r) * 1.4
						+ Math.pow(Math.abs(Math.cos(ang * 2 + Math.PI / 4)), 30) * Math.max(0, 0.7 - r) * 1.2;
				double core = Math.exp(-r * r / 0.03);
				double glow = Math.max(0, 1 - r) * 0.25;
				double a = Math.min(1.0, spikes + core + glow);
				img.setRGB(x, y, (int) (a * 255) << 24 | 0xFFFFFF);
			}
		}
		return img;
	}

	/** Bord de piste de cirque (vu de dessus) : bande à segments rouges et crème, liserés dorés, léger halo intérieur. */
	static BufferedImage arena() {
		int n = 256;
		BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < n; y++) {
			for (int x = 0; x < n; x++) {
				double dx = (x + 0.5) / n * 2 - 1, dy = (y + 0.5) / n * 2 - 1;
				double r = Math.sqrt(dx * dx + dy * dy);
				double ang = Math.atan2(dy, dx);
				int seg = (int) Math.floor((ang + Math.PI) / (Math.PI * 2) * 24);
				double a = 0;
				int c = 0xFFFFFF;
				if (r > 0.875 && r < 0.955) {
					c = seg % 2 == 0 ? 0xE0301E : 0xFFF1DC;
					a = 0.95;
				} else if ((r >= 0.855 && r <= 0.875) || (r >= 0.955 && r <= 0.975)) {
					c = 0xFFC83A;
					a = 1.0;
				} else if (r < 0.855) {
					a = 0.22 * Math.pow(Math.max(0, (r - 0.55) / 0.3), 2);
					c = 0xFF8A2A;
				}
				// bords adoucis
				if (r > 0.975) a = Math.max(0, 1 - (r - 0.975) / 0.012) * 1.0;
				if (r > 0.975) c = 0xFFC83A;
				img.setRGB(x, y, (int) (Math.max(0, Math.min(1, a)) * 255) << 24 | c);
			}
		}
		return img;
	}

	/** Anneau de vent : arcs blancs de longueurs inégales, bords doux (tourne dans l'entonnoir de la Tornade). */
	static BufferedImage wind() {
		int n = 128;
		BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		double[][] arcs = {{0.0, 1.9}, {2.3, 3.4}, {3.8, 5.6}, {5.9, 6.1}};
		for (int y = 0; y < n; y++) {
			for (int x = 0; x < n; x++) {
				double dx = (x + 0.5) / n * 2 - 1, dy = (y + 0.5) / n * 2 - 1;
				double r = Math.sqrt(dx * dx + dy * dy);
				double ang = Math.atan2(dy, dx) + Math.PI;
				double along = 0;
				for (double[] arc : arcs) {
					if (ang >= arc[0] && ang <= arc[1]) {
						double u = (ang - arc[0]) / (arc[1] - arc[0]);
						along = Math.max(along, Math.pow(Math.sin(u * Math.PI), 0.6) * (0.4 + 0.6 * u));
					}
				}
				double band = Math.exp(-Math.pow((r - 0.86) / 0.06, 2)) + 0.4 * Math.exp(-Math.pow((r - 0.72) / 0.05, 2));
				double a = Math.min(1.0, band * along);
				if (r > 0.99) a = 0;
				img.setRGB(x, y, (int) (a * 255) << 24 | 0xFFFFFF);
			}
		}
		return img;
	}

	static BufferedImage flat() {
		BufferedImage img = new BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 4; y++) {
			for (int x = 0; x < 4; x++) {
				img.setRGB(x, y, 0xFFFFFFFF);
			}
		}
		return img;
	}

	// ------------------------------------------------------------------ logos

	static BufferedImage icon(int i) {
		int n = 256;   // dessin en 256, réduit en 64 (bords lisses)
		BufferedImage big = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = big.createGraphics();
		aa(g);
		g.scale(4, 4);
		medallion(g, i);
		Shape clip = new Ellipse2D.Double(6, 6, 52, 52);
		g.setClip(clip);
		switch (i) {
			case 0 -> rocket(g);
			case 1 -> festival(g);
			case 2 -> scatter(g);
			default -> tornado(g);
		}
		g.setClip(null);
		frame(g);
		g.dispose();
		BufferedImage out = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
		Graphics2D o = out.createGraphics();
		o.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
		o.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		o.drawImage(big.getScaledInstance(64, 64, java.awt.Image.SCALE_AREA_AVERAGING), 0, 0, null);
		o.dispose();
		return out;
	}

	/** Fond du médaillon : rouge cirque au centre, bordeaux au bord, rayons de chapiteau. */
	static void medallion(Graphics2D g, int i) {
		Color[] centers = {new Color(0xE2552C), new Color(0xD8402A), new Color(0xC23A2E), new Color(0xD24A28)};
		g.setPaint(new RadialGradientPaint(new Point2D.Double(32, 28), 30, new float[] {0.0F, 0.6F, 1.0F},
				new Color[] {centers[i], new Color(0x8E1C16), new Color(0x3E0A0A)}));
		g.fill(new Ellipse2D.Double(4, 4, 56, 56));
		// rayons du chapiteau (très discrets)
		g.setClip(new Ellipse2D.Double(5, 5, 54, 54));
		g.setComposite(AlphaComposite.SrcOver.derive(0.10F));
		g.setColor(new Color(0xFFE8C0));
		for (int k = 0; k < 12; k += 2) {
			Path2D p = new Path2D.Double();
			double a0 = k * Math.PI / 6, a1 = (k + 1) * Math.PI / 6;
			p.moveTo(32, 32);
			p.lineTo(32 + Math.cos(a0) * 40, 32 + Math.sin(a0) * 40);
			p.lineTo(32 + Math.cos(a1) * 40, 32 + Math.sin(a1) * 40);
			p.closePath();
			g.fill(p);
		}
		g.setComposite(AlphaComposite.SrcOver);
		g.setClip(null);
	}

	/** Cerclage doré, liseré sombre. */
	static void frame(Graphics2D g) {
		g.setStroke(new BasicStroke(4.2F));
		g.setPaint(new java.awt.LinearGradientPaint(new Point2D.Double(10, 6), new Point2D.Double(54, 58), new float[] {0.0F, 0.5F, 1.0F},
				new Color[] {new Color(0xFFE79A), new Color(0xD99A2E), new Color(0x9A5A14)}, MultipleGradientPaint.CycleMethod.NO_CYCLE));
		g.draw(new Ellipse2D.Double(5, 5, 54, 54));
		g.setStroke(new BasicStroke(0.9F));
		g.setColor(new Color(0x4A2208));
		g.draw(new Ellipse2D.Double(2.9, 2.9, 58.2, 58.2));
		g.draw(new Ellipse2D.Double(7.2, 7.2, 49.6, 49.6));
	}

	/** Membre en bloc (vue de trois quarts) centré en (cx, cy), tourné de deg degrés : face, côté sombre, contour. */
	static void block(Graphics2D g, double cx, double cy, double w, double h, double deg, Color c, Color stripe) {
		AffineTransform old = g.getTransform();
		g.translate(cx, cy);
		g.rotate(Math.toRadians(deg));
		RoundRectangle2D r = new RoundRectangle2D.Double(-w / 2, -h / 2, w, h, 1.6, 1.6);
		g.setColor(c);
		g.fill(r);
		if (stripe != null) {
			g.setColor(stripe);
			for (double y = -h / 2 + 1.5; y < h / 2 - 1; y += 4.0) {
				g.fill(new java.awt.geom.Rectangle2D.Double(-w / 2, y, w, 1.8));
			}
		}
		g.setColor(new Color(0, 0, 0, 55));
		g.fill(new java.awt.geom.Rectangle2D.Double(w / 2 - w * 0.3, -h / 2, w * 0.3, h));
		g.setColor(new Color(255, 255, 255, 60));
		g.fill(new java.awt.geom.Rectangle2D.Double(-w / 2, -h / 2, w * 0.22, h));
		g.setStroke(new BasicStroke(1.2F));
		g.setColor(OUTLINE);
		g.draw(r);
		g.setTransform(old);
	}

	/** Petite spirale de coupure (rouge, orange, jaune). */
	static void cut(Graphics2D g, double cx, double cy, double r, double phase) {
		for (int arm = 0; arm < 3; arm++) {
			double a0 = phase + arm * Math.PI * 2 / 3;
			for (int k = 0; k < 30; k++) {
				double s = k / 29.0;
				double ang = a0 + s * Math.PI * 1.4;
				double rr = r * (0.12 + s * 0.88);
				double w = r * 0.42 * (1.0 - s * 0.6);
				g.setColor(s < 0.4 ? lerp(YELLOW, ORANGE, s / 0.4) : lerp(ORANGE, RED, (s - 0.4) / 0.6));
				g.fill(new Ellipse2D.Double(cx + Math.cos(ang) * rr - w / 2, cy + Math.sin(ang) * rr - w / 2, w, w));
			}
		}
	}

	/** Traits de vitesse blancs. */
	static void speed(Graphics2D g, double x0, double y0, double x1, double y1, float w, int alpha) {
		g.setStroke(new BasicStroke(w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(new Color(255, 246, 228, alpha));
		g.draw(new Line2D.Double(x0, y0, x1, y1));
	}

	/** Poing (vu de face, fermé) : bloc de peau, jointures, pouce. */
	static void fist(Graphics2D g, double cx, double cy, double s, double deg) {
		AffineTransform old = g.getTransform();
		g.translate(cx, cy);
		g.rotate(Math.toRadians(deg));
		g.scale(s, s);
		RoundRectangle2D palm = new RoundRectangle2D.Double(-6, -5.5, 12, 11, 4, 4);
		g.setColor(SKIN);
		g.fill(palm);
		g.setColor(SKIN_DARK);
		g.setStroke(new BasicStroke(0.9F));
		for (int k = 1; k < 4; k++) {
			g.draw(new Line2D.Double(-6 + k * 3, -5.2, -6 + k * 3, -1.0));
		}
		g.setColor(SKIN_LIGHT);
		g.fill(new RoundRectangle2D.Double(-5.4, -4.8, 10.8, 2.2, 2, 2));
		// pouce replié
		RoundRectangle2D thumb = new RoundRectangle2D.Double(-6.5, 0.5, 8.5, 3.6, 3, 3);
		g.setColor(SKIN_DARK);
		g.fill(thumb);
		g.setStroke(new BasicStroke(1.0F));
		g.setColor(OUTLINE);
		g.draw(palm);
		g.draw(thumb);
		g.setTransform(old);
	}

	/** Tête de bloc : peau, cheveux bleus, gros nez rouge (clin d'œil au clown). */
	static void head(Graphics2D g, double cx, double cy, double s, double deg) {
		AffineTransform old = g.getTransform();
		g.translate(cx, cy);
		g.rotate(Math.toRadians(deg));
		g.scale(s, s);
		RoundRectangle2D h = new RoundRectangle2D.Double(-6, -6, 12, 12, 2, 2);
		g.setColor(SKIN);
		g.fill(h);
		g.setColor(BLUE);
		g.fill(new RoundRectangle2D.Double(-6, -6, 12, 4.2, 2, 2));
		g.fill(new java.awt.geom.Rectangle2D.Double(-6, -6, 2.2, 7));
		g.fill(new java.awt.geom.Rectangle2D.Double(3.8, -6, 2.2, 7));
		g.setColor(Color.WHITE);
		g.fill(new java.awt.geom.Rectangle2D.Double(-3.6, -0.8, 2.6, 2.0));
		g.fill(new java.awt.geom.Rectangle2D.Double(1.0, -0.8, 2.6, 2.0));
		g.setColor(new Color(0x1A1A2A));
		g.fill(new java.awt.geom.Rectangle2D.Double(-2.4, -0.6, 1.3, 1.8));
		g.fill(new java.awt.geom.Rectangle2D.Double(2.2, -0.6, 1.3, 1.8));
		g.setColor(new Color(0xE01818));
		g.fill(new Ellipse2D.Double(-1.9, 0.8, 3.8, 3.8));
		g.setColor(new Color(255, 255, 255, 170));
		g.fill(new Ellipse2D.Double(-1.1, 1.3, 1.3, 1.1));
		g.setColor(new Color(0x7A1010));
		g.setStroke(new BasicStroke(0.8F));
		g.draw(new Arc2D.Double(-3.6, 1.8, 7.2, 3.4, 200, 140, Arc2D.OPEN));
		g.setStroke(new BasicStroke(1.0F));
		g.setColor(OUTLINE);
		g.draw(h);
		g.setTransform(old);
	}

	/** Botte (jambe courte) : pantalon rayé, botte sombre. */
	static void boot(Graphics2D g, double cx, double cy, double s, double deg) {
		AffineTransform old = g.getTransform();
		g.translate(cx, cy);
		g.rotate(Math.toRadians(deg));
		g.scale(s, s);
		block(g, 0, -2.5, 5.5, 8, 0, new Color(0x2E4E9E), new Color(0x6A8AD8));
		RoundRectangle2D b = new RoundRectangle2D.Double(-3.2, 1.5, 8.5, 4.2, 2, 2);
		g.setColor(new Color(0x4A2A16));
		g.fill(b);
		g.setStroke(new BasicStroke(1.0F));
		g.setColor(OUTLINE);
		g.draw(b);
		g.setTransform(old);
	}

	static void confetti(Graphics2D g, long seed, int n, double cx, double cy, double rMin, double rMax) {
		Random r = new Random(seed);
		Color[] cols = {YELLOW, new Color(0x4FA8FF), new Color(0xFFFFFF), new Color(0x5AD86A), new Color(0xFF5AA8)};
		for (int i = 0; i < n; i++) {
			double a = r.nextDouble() * Math.PI * 2, d = rMin + r.nextDouble() * (rMax - rMin);
			AffineTransform old = g.getTransform();
			g.translate(cx + Math.cos(a) * d, cy + Math.sin(a) * d);
			g.rotate(r.nextDouble() * Math.PI);
			g.setColor(cols[i % cols.length]);
			g.fill(new java.awt.geom.Rectangle2D.Double(-1.2, -0.6, 2.4, 1.2));
			g.setTransform(old);
		}
	}

	/** W : poing fusée — l'avant-bras rayé file vers le haut à droite, coupure à l'épaule, traînée et éclat d'impact. */
	static void rocket(Graphics2D g) {
		// traînée rouge-orangée
		for (int k = 0; k < 14; k++) {
			double s = k / 13.0;
			double x = 14 + s * 22, y = 50 - s * 22;
			double w = 4 + s * 9;
			g.setColor(new Color(lerp(RED, ORANGE, s).getRGB() & 0xFFFFFF | (int) (60 + s * 120) << 24, true));
			g.fill(new Ellipse2D.Double(x - w / 2, y - w / 2, w, w));
		}
		speed(g, 9, 40, 25, 24, 1.6F, 200);
		speed(g, 16, 52, 30, 38, 1.4F, 170);
		speed(g, 6, 30, 16, 20, 1.2F, 140);
		// éclat d'impact (jaune, liseré orange)
		Path2D st = new Path2D.Double();
		for (int k = 0; k < 16; k++) {
			double a = k * Math.PI / 8 + 0.2, r = k % 2 == 0 ? 10.5 : 4.4;
			double x = 44 + Math.cos(a) * r, y = 20 + Math.sin(a) * r;
			if (k == 0) st.moveTo(x, y); else st.lineTo(x, y);
		}
		st.closePath();
		g.setColor(YELLOW);
		g.fill(st);
		g.setStroke(new BasicStroke(1.1F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(ORANGE);
		g.draw(st);
		g.setColor(new Color(0xFFF6D8));
		g.fill(new Ellipse2D.Double(41.5, 17.5, 5, 5));
		// avant-bras rayé + poing
		block(g, 31, 33, 7.5, 15, 45, new Color(0xD8301E), STRIPE);
		cut(g, 25.5, 38.5, 4.2, 0.4);
		fist(g, 38.5, 25.5, 1.08, 45);
	}

	/** X : Bara Bara Festival — tête, poings et bottes en ronde autour d'une spirale, arcs de mouvement, confettis. */
	static void festival(Graphics2D g) {
		confetti(g, 7L, 26, 32, 32, 6, 25);
		g.setStroke(new BasicStroke(2.2F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		for (int k = 0; k < 4; k++) {
			double a0 = k * 90 + 20;
			g.setColor(new Color(255, 236, 200, 190));
			g.draw(new Arc2D.Double(12, 12, 40, 40, a0, 55, Arc2D.OPEN));
		}
		cut(g, 32, 32, 6.5, 0.2);
		head(g, 32, 16.5, 0.92, -8);
		fist(g, 48, 33, 0.82, 80);
		fist(g, 16, 31, 0.82, -100);
		boot(g, 25, 47, 0.95, 25);
		boot(g, 41, 47, 0.95, -25);
	}

	/** C : Corps morcelé — le haut du corps flotte, les jambes restent au sol, spirales aux coupures, lien en pointillés. */
	static void scatter(Graphics2D g) {
		// sol
		g.setColor(new Color(0, 0, 0, 70));
		g.fill(new Ellipse2D.Double(18, 49, 28, 6));
		// jambes ancrées
		block(g, 28.5, 45, 6, 10, 0, new Color(0x2E4E9E), new Color(0x6A8AD8));
		block(g, 35.5, 45, 6, 10, 0, new Color(0x2E4E9E), new Color(0x6A8AD8));
		cut(g, 32, 39.5, 4.0, 1.2);
		// lien en pointillés
		g.setStroke(new BasicStroke(1.3F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1, new float[] {2.0F, 2.6F}, 0));
		g.setColor(new Color(255, 214, 120, 220));
		g.draw(new Line2D.Double(32, 37, 37, 29));
		// haut du corps qui flotte, penché
		block(g, 22, 20, 5, 11, 35, new Color(0xD8301E), STRIPE);    // bras
		block(g, 49, 21, 5, 11, -40, new Color(0xD8301E), STRIPE);
		block(g, 36, 22, 12, 11, 8, new Color(0xD8301E), STRIPE);   // torse
		head(g, 35, 11, 0.8, 8);
		cut(g, 37, 28.5, 3.6, 0.0);
		speed(g, 13, 31, 20, 28, 1.3F, 170);
		speed(g, 50, 33, 56, 30, 1.3F, 150);
	}

	/** V : Tornade Bara Bara — entonnoir de vent rouge-orangé, morceaux du corps pris dans le tourbillon. */
	static void tornado(Graphics2D g) {
		for (int k = 0; k < 7; k++) {
			double s = k / 6.0;
			double y = 50 - s * 36;
			double w = 8 + s * 34;
			g.setStroke(new BasicStroke((float) (2.6 - s * 0.8), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.setColor(new Color(lerp(new Color(0xFFE0B0), ORANGE, s).getRGB() & 0xFFFFFF | 210 << 24, true));
			g.draw(new Arc2D.Double(32 - w / 2 + Math.sin(s * 3) * 2, y - 3, w, 6 + s * 2, 190, 300, Arc2D.OPEN));
		}
		cut(g, 32, 50, 3.6, 0.5);
		fist(g, 15, 23, 0.7, -60);
		boot(g, 49, 33, 0.8, 70);
		head(g, 44, 15, 0.7, 20);
		fist(g, 22, 40, 0.62, 140);
		confetti(g, 11L, 10, 32, 30, 14, 24);
	}

	// ------------------------------------------------------------------ outils

	static void aa(Graphics2D g) {
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
	}

	static Color lerp(Color a, Color b, double k) {
		k = Math.max(0, Math.min(1, k));
		return new Color((int) (a.getRed() + (b.getRed() - a.getRed()) * k), (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * k),
				(int) (a.getBlue() + (b.getBlue() - a.getBlue()) * k));
	}

	static int mix(int a, int b, float k) {
		int r = (int) ((a >> 16 & 255) * (1 - k) + (b >> 16 & 255) * k);
		int g = (int) ((a >> 8 & 255) * (1 - k) + (b >> 8 & 255) * k);
		int bl = (int) ((a & 255) * (1 - k) + (b & 255) * k);
		return r << 16 | g << 8 | bl;
	}
}
