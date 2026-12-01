import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;

import javax.imageio.ImageIO;

/**
 * Icône HUD de la 4e technique du Ishi Ishi no Mi (« Mains de pierre ») : deux mains de pierre qui sortent d'un sol
 * fissuré et se referment, dans le cadre doré des autres icônes (cadre recopié depuis ishi_1.png).
 * Lancer : java tools/MakeIshiHandsIcon.java (depuis la racine du projet).
 */
public class MakeIshiHandsIcon {
	static final String DIR = "src/client/resources/assets/minepiece/textures/gui/fruit/";
	static final int S = 256;   // dessin en 4x puis réduction

	public static void main(String[] args) throws Exception {
		BufferedImage frame = ImageIO.read(new File(DIR + "ishi_1.png"));
		BufferedImage big = new BufferedImage(S, S, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = big.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

		// fond : brun sombre, halo chaud au centre (comme les autres icônes)
		g.setPaint(new RadialGradientPaint(S / 2f, S * 0.45f, S * 0.6f, new float[] {0f, 0.55f, 1f},
				new Color[] {new Color(170, 120, 70), new Color(80, 52, 32), new Color(30, 20, 14)}));
		g.fillRect(0, 0, S, S);
		Random r = new Random(7);
		// poussière en suspension
		for (int i = 0; i < 160; i++) {
			int a = 30 + r.nextInt(70);
			g.setColor(new Color(200, 170, 120, a));
			int d = 3 + r.nextInt(9);
			g.fillOval(r.nextInt(S), (int) (S * 0.25 + r.nextInt((int) (S * 0.7))), d, d);
		}
		// sol fissuré en bas
		g.setPaint(new GradientPaint(0, S * 0.78f, new Color(110, 98, 86), 0, S, new Color(55, 48, 42)));
		Path2D ground = new Path2D.Double();
		ground.moveTo(0, S * 0.8);
		for (int x = 0; x <= S; x += 16) {
			ground.lineTo(x, S * 0.79 + r.nextInt(10));
		}
		ground.lineTo(S, S);
		ground.lineTo(0, S);
		ground.closePath();
		g.fill(ground);
		g.setColor(new Color(25, 20, 16));
		g.setStroke(new BasicStroke(3f));
		for (int i = 0; i < 7; i++) {
			int x = 20 + r.nextInt(S - 40);
			int y = (int) (S * 0.83) + r.nextInt(20);
			g.drawLine(x, y, x + r.nextInt(40) - 20, y + 12 + r.nextInt(20));
		}

		// silhouette prise entre les mains
		g.setColor(new Color(20, 14, 10, 230));
		g.fillOval(S / 2 - 14, 92, 28, 28);
		g.fillRoundRect(S / 2 - 20, 116, 40, 60, 14, 14);

		// deux mains, symétriques
		hand(g, false, r);
		hand(g, true, r);

		// éclats de pierre autour de la prise
		for (int i = 0; i < 22; i++) {
			double a = r.nextDouble() * Math.PI * 2;
			double d = 70 + r.nextDouble() * 40;
			int x = (int) (S / 2 + Math.cos(a) * d);
			int y = (int) (120 + Math.sin(a) * d * 0.7);
			int sz = 5 + r.nextInt(8);
			Polygon p = new Polygon();
			for (int k = 0; k < 4; k++) {
				double b = a + k * Math.PI / 2 + r.nextDouble() * 0.6;
				p.addPoint((int) (x + Math.cos(b) * sz), (int) (y + Math.sin(b) * sz));
			}
			g.setColor(new Color(150 + r.nextInt(40), 140 + r.nextInt(30), 125 + r.nextInt(30)));
			g.fill(p);
		}
		g.dispose();

		// réduction en 64x64 puis cadre doré recopié de ishi_1.png
		BufferedImage out = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
		Graphics2D o = out.createGraphics();
		o.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
		o.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		o.drawImage(big, 0, 0, 64, 64, null);
		o.dispose();
		int border = 3;
		for (int y = 0; y < 64; y++) {
			for (int x = 0; x < 64; x++) {
				if (x < border || y < border || x >= 64 - border || y >= 64 - border) {
					out.setRGB(x, y, frame.getRGB(x, y));
				}
			}
		}
		ImageIO.write(out, "png", new File(DIR + "ishi_3.png"));
		System.out.println("ok");
	}

	/** Main de pierre (avant-bras + paume + 4 doigts recourbés vers le centre + pouce). mirror = main droite. */
	static void hand(Graphics2D g0, boolean mirror, Random r) {
		Graphics2D g = (Graphics2D) g0.create();
		if (mirror) {
			g.transform(new AffineTransform(-1, 0, 0, 1, S, 0));
		}
		Color light = new Color(178, 170, 158);
		Color mid = new Color(128, 120, 110);
		Color dark = new Color(70, 64, 58);
		Color edge = new Color(30, 26, 22);
		// avant-bras sortant du sol
		Path2D arm = new Path2D.Double();
		arm.moveTo(40, S * 0.86);
		arm.lineTo(50, 150);
		arm.lineTo(92, 140);
		arm.lineTo(96, S * 0.86);
		arm.closePath();
		fillStone(g, arm, light, dark, edge, 40, 140, 96, 230);
		// paume
		Path2D palm = new Path2D.Double();
		palm.moveTo(44, 158);
		palm.lineTo(38, 100);
		palm.lineTo(62, 78);
		palm.lineTo(100, 84);
		palm.lineTo(106, 140);
		palm.closePath();
		fillStone(g, palm, light, dark, edge, 38, 78, 106, 158);
		// doigts : chacun part du haut de la paume et se recourbe vers le centre (x = S/2)
		int[][] fingers = {{44, 86, 70, 46, 100, 40, 116, 62}, {58, 78, 88, 36, 112, 40, 122, 72}, {74, 78, 100, 46, 120, 58, 124, 86},
				{88, 84, 106, 64, 120, 76, 122, 100}};
		for (int[] f : fingers) {
			Path2D p = new Path2D.Double();
			double w = 9;
			p.moveTo(f[0] - w, f[1]);
			p.curveTo(f[2] - w, f[3] - w, f[4], f[5] - w, f[6] + w, f[7]);
			p.lineTo(f[6] - w * 0.6, f[7] + w * 0.4);
			p.curveTo(f[4] - w, f[5] + w, f[2] + w, f[3] + w, f[0] + w, f[1] + 6);
			p.closePath();
			fillStone(g, p, light, mid, edge, f[0] - 10, f[3] - 10, f[6] + 10, f[1] + 10);
		}
		// pouce
		Path2D th = new Path2D.Double();
		th.moveTo(98, 128);
		th.curveTo(118, 126, 126, 116, 120, 104);
		th.lineTo(110, 106);
		th.curveTo(110, 114, 104, 116, 96, 112);
		th.closePath();
		fillStone(g, th, light, dark, edge, 96, 104, 126, 128);
		// fissures sur la pierre
		g.setColor(new Color(40, 34, 30, 200));
		g.setStroke(new BasicStroke(2f));
		for (int i = 0; i < 6; i++) {
			int x = 48 + r.nextInt(48);
			int y = 100 + r.nextInt(100);
			g.drawLine(x, y, x + r.nextInt(16) - 8, y + 6 + r.nextInt(10));
		}
		g.dispose();
	}

	static void fillStone(Graphics2D g, java.awt.Shape s, Color light, Color dark, Color edge, int x0, int y0, int x1, int y1) {
		g.setPaint(new GradientPaint(x0, y0, light, x1, y1, dark));
		g.fill(s);
		g.setColor(edge);
		g.setStroke(new BasicStroke(3.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(s);
	}
}
