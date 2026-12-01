import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.QuadCurve2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;
import javax.imageio.ImageIO;

/**
 * Textures du Soru Soru no Mi :
 *  fx/soru/white.png      texture blanche (formes en couleurs de sommets)
 *  fx/soru/zeus_face.png  visage de Zeus (yeux mi-clos, masque sombre, grand sourire à dents), posé sur le nuage
 *  fx/soru/prom_face.png  visage de Prometheus (sourcils froncés, joues roses, sourire carnassier), posé sur le soleil
 *  fx/soru/flame.png      langue de feu (billboard), fx/soru/glow.png halo doux, fx/soru/ring.png anneau d'onde,
 *  fx/soru/scorch.png     sol brûlé
 *  (les icônes du HUD gui/fruit/soru_0..7.png viennent des logos de l'utilisateur : tools/CutSoruLogos.java)
 * Lancer depuis la racine : java tools/MakeSoruTextures.java [--fx-only]
 */
public class MakeSoruTextures {
	static final String R = "src/client/resources/assets/minepiece/textures/";

	public static void main(String[] args) throws Exception {
		BufferedImage w = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) w.setRGB(x, y, 0xFFFFFFFF);
		save(w, R + "fx/soru/white.png");


		save(flame(), R + "fx/soru/flame.png");
		save(glow(), R + "fx/soru/glow.png");
		save(ring(), R + "fx/soru/ring.png");
		save(scorch(), R + "fx/soru/scorch.png");
		if (args.length > 0 && args[0].equals("--fx-only")) return;
		// texture du fruit : dessin de l'utilisateur (tools/fruits/soru_soru_source.png, via tools/MakeFruitIcon.java)
		// icônes du HUD : logos de l'utilisateur, installés par tools/CutSoruLogos.java (ne plus écrire les provisoires ici)
	}

	static void save(BufferedImage img, String path) throws Exception {
		File f = new File(path);
		f.getParentFile().mkdirs();
		ImageIO.write(img, "png", f);
		System.out.println("ecrit " + path);
	}

	static Graphics2D g(BufferedImage img) {
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		return g;
	}

	static Color c(int rgb) {
		return new Color(rgb);
	}

	static Color c(int rgb, int a) {
		return new Color(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, a);
	}

	// ------------------------------------------------------------------ Zeus

	static BufferedImage zeusFace() {
		BufferedImage img = new BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = g(img);
		int dark = 0x120820;
		// stries sombres du front
		g.setColor(c(dark, 230));
		g.setStroke(new BasicStroke(9, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(new QuadCurve2D.Double(54, 74, 74, 58, 104, 64));
		g.draw(new QuadCurve2D.Double(202, 74, 182, 58, 152, 64));
		g.setStroke(new BasicStroke(6, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(new QuadCurve2D.Double(196, 44, 214, 52, 222, 70));
		// masque : nez + « moustache » en ailes, d'où sortent les yeux
		Path2D m = new Path2D.Double();
		m.moveTo(128, 96);
		m.curveTo(140, 100, 146, 112, 150, 118);
		m.curveTo(176, 108, 206, 108, 226, 122);
		m.curveTo(206, 126, 190, 138, 178, 146);
		m.curveTo(162, 150, 146, 150, 138, 160);
		m.lineTo(128, 166);
		m.lineTo(118, 160);
		m.curveTo(110, 150, 94, 150, 78, 146);
		m.curveTo(66, 138, 50, 126, 30, 122);
		m.curveTo(50, 108, 80, 108, 106, 118);
		m.curveTo(110, 112, 116, 100, 128, 96);
		m.closePath();
		g.setColor(c(dark));
		g.fill(m);
		// yeux mi-clos (lavande), paupière lourde, pupille en bas
		for (int s = -1; s <= 1; s += 2) {
			double ex = 128 + s * 44, ey = 128;
			Path2D eye = new Path2D.Double();
			eye.moveTo(ex - 22, ey + 2);
			eye.quadTo(ex, ey - 6, ex + 22, ey + 2);
			eye.quadTo(ex, ey + 14, ex - 22, ey + 2);
			eye.closePath();
			g.setColor(c(0xA88BD0));
			g.fill(eye);
			g.setColor(c(0x3A2456));
			g.fill(new Ellipse2D.Double(ex - 6 + s * 3, ey + 1, 12, 9));
			g.setColor(c(dark));
			g.setStroke(new BasicStroke(5, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.draw(new QuadCurve2D.Double(ex - 24, ey + 1, ex, ey - 8, ex + 24, ey + 1));
		}
		// grand sourire : croissant de dents
		Path2D mouth = new Path2D.Double();
		mouth.moveTo(46, 172);
		mouth.quadTo(128, 196, 210, 172);
		mouth.quadTo(196, 222, 128, 226);
		mouth.quadTo(60, 222, 46, 172);
		mouth.closePath();
		g.setColor(c(0xF4ECFA));
		g.fill(mouth);
		g.setClip(mouth);
		g.setColor(c(0x8E78AE));
		g.setStroke(new BasicStroke(2.6F));
		for (int x = 56; x < 210; x += 12) g.drawLine(x, 160, x + (x < 128 ? 2 : -2), 230);
		g.setStroke(new BasicStroke(3.2F));
		g.draw(new QuadCurve2D.Double(48, 186, 128, 214, 208, 186));
		g.setClip(null);
		g.setColor(c(dark));
		g.setStroke(new BasicStroke(6, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(mouth);
		// coins du sourire relevés
		g.draw(new QuadCurve2D.Double(38, 164, 44, 172, 50, 174));
		g.draw(new QuadCurve2D.Double(218, 164, 212, 172, 206, 174));
		g.dispose();
		return img;
	}

	// ------------------------------------------------------------------ Prometheus

	static BufferedImage promFace() {
		BufferedImage img = new BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = g(img);
		// ombrages orangés (orbites, sous le nez)
		for (int s = -1; s <= 1; s += 2) {
			g.setPaint(new RadialGradientPaint(128 + s * 38, 106, 46, new float[] {0, 1}, new Color[] {c(0xE85A10, 150), c(0xE85A10, 0)}));
			g.fill(new Ellipse2D.Double(128 + s * 38 - 46, 60, 92, 92));
		}
		g.setPaint(new RadialGradientPaint(128, 132, 30, new float[] {0, 1}, new Color[] {c(0xE85A10, 120), c(0xE85A10, 0)}));
		g.fill(new Ellipse2D.Double(98, 102, 60, 60));
		// joues roses
		for (int s = -1; s <= 1; s += 2) {
			g.setPaint(new RadialGradientPaint(128 + s * 76, 150, 18, new float[] {0, 1}, new Color[] {c(0xF58C9A, 230), c(0xF58C9A, 0)}));
			g.fill(new Ellipse2D.Double(128 + s * 76 - 18, 132, 36, 36));
		}
		// sourcils froncés épais (en V vers le centre)
		g.setColor(c(0xB8300C));
		for (int s = -1; s <= 1; s += 2) {
			Path2D b = new Path2D.Double();
			b.moveTo(128 + s * 10, 98);
			b.quadTo(128 + s * 40, 70, 128 + s * 74, 64);
			b.lineTo(128 + s * 70, 78);
			b.quadTo(128 + s * 42, 84, 128 + s * 14, 108);
			b.closePath();
			g.fill(b);
		}
		// yeux blancs plissés, pupilles noires tournées vers le centre
		for (int s = -1; s <= 1; s += 2) {
			double ex = 128 + s * 40, ey = 108;
			Path2D eye = new Path2D.Double();
			eye.moveTo(ex - s * 20, ey - 8);
			eye.quadTo(ex + s * 4, ey - 6, ex + s * 22, ey + 6);
			eye.quadTo(ex, ey + 16, ex - s * 20, ey - 8);
			eye.closePath();
			g.setColor(Color.WHITE);
			g.fill(eye);
			g.setColor(c(0x7A1606));
			g.setStroke(new BasicStroke(3.5F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.draw(eye);
			g.setColor(c(0x101010));
			g.fill(new Ellipse2D.Double(ex - s * 6 - 5, ey - 1, 10, 10));
		}
		// nez
		g.setColor(c(0xC24A10));
		g.setStroke(new BasicStroke(5, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(new QuadCurve2D.Double(120, 140, 130, 150, 142, 138));
		// sourire carnassier : bouche ouverte, rangées de dents en haut et en bas
		Path2D mouth = new Path2D.Double();
		mouth.moveTo(52, 156);
		mouth.quadTo(128, 172, 204, 156);
		mouth.quadTo(184, 236, 128, 238);
		mouth.quadTo(72, 236, 52, 156);
		mouth.closePath();
		g.setColor(c(0xA01E0A));
		g.fill(mouth);
		g.setClip(mouth);
		g.setColor(Color.WHITE);
		Path2D top = new Path2D.Double();
		top.moveTo(40, 150);
		top.quadTo(128, 166, 216, 150);
		top.lineTo(216, 176);
		top.quadTo(128, 196, 40, 176);
		top.closePath();
		g.fill(top);
		g.fill(new Ellipse2D.Double(78, 214, 100, 40));
		g.setColor(c(0xD27A60));
		g.setStroke(new BasicStroke(2.4F));
		for (int x = 62; x < 200; x += 14) g.drawLine(x, 150, x, 190);
		for (int x = 92; x < 170; x += 14) g.drawLine(x, 212, x, 250);
		g.setClip(null);
		g.setColor(c(0x6E1206));
		g.setStroke(new BasicStroke(5, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(mouth);
		g.dispose();
		return img;
	}

	// ------------------------------------------------------------------ effets

	/** Langue de feu : base ronde, pointe ondulée ; cœur jaune pâle, bords orange puis rouges, bords doux. */
	static BufferedImage flame() {
		int W = 64, H = 128;
		BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < H; y++) {
			double base = 96, rad = 26;
			double half;
			if (y >= base) half = Math.sqrt(Math.max(0, rad * rad - (y - base) * (y - base)));
			else half = rad * Math.pow(Math.max(0, 1 - (base - y) / base), 0.85);
			double cx = 32 + Math.sin(y * 0.09) * 3.0 * (1 - y / (double) H);
			for (int x = 0; x < W; x++) {
				if (half < 0.5) continue;
				double d = Math.abs(x - cx) / half;
				if (d > 1) continue;
				double h = 1 - y / (double) H;                 // 0 en bas, 1 en haut
				// dégradé radial continu (bords rouges -> orange -> jaune), cœur pâle qui s'estompe vers le haut
				int col = d < 0.62 ? mix(0xFFDA48, 0xFF9622, d / 0.62 * 0.8 + h * 0.25) : mix(0xFF9020, 0xE03814, (d - 0.62) / 0.38);
				double core = Math.max(0, 1 - d / 0.45) * Math.max(0, Math.min(1, (y - 40) / 40.0));
				col = mix(col, 0xFFF8DC, core * 0.9);
				double a = Math.min(1, (1 - d) * 3.2) * Math.min(1, (y + 4) / 30.0);
				img.setRGB(x, y, ((int) (a * 255) << 24) | col);
			}
		}
		return img;
	}

	static int mix(int a, int b, double t) {
		t = Math.max(0, Math.min(1, t));
		int r = (int) ((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t);
		int gg = (int) ((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t);
		int bb = (int) ((a & 255) + ((b & 255) - (a & 255)) * t);
		return r << 16 | gg << 8 | bb;
	}

	static BufferedImage glow() {
		int S = 64;
		BufferedImage img = new BufferedImage(S, S, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < S; y++) for (int x = 0; x < S; x++) {
			double r = Math.hypot(x - 31.5, y - 31.5) / 32.0;
			double a = r >= 1 ? 0 : Math.pow(1 - r, 2.2);
			img.setRGB(x, y, ((int) (a * 255) << 24) | 0xFFFFFF);
		}
		return img;
	}

	static BufferedImage ring() {
		int S = 128;
		BufferedImage img = new BufferedImage(S, S, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < S; y++) for (int x = 0; x < S; x++) {
			double r = Math.hypot(x - 63.5, y - 63.5) / 64.0;
			double a = Math.exp(-Math.pow((r - 0.86) / 0.07, 2));
			if (r < 0.86) a = Math.max(a, 0.18 * Math.pow(r / 0.86, 3));
			if (r > 1) a = 0;
			img.setRGB(x, y, ((int) (a * 255) << 24) | 0xFFFFFF);
		}
		return img;
	}

	static BufferedImage scorch() {
		int S = 128;
		BufferedImage img = new BufferedImage(S, S, BufferedImage.TYPE_INT_ARGB);
		Random rnd = new Random(7);
		for (int y = 0; y < S; y++) for (int x = 0; x < S; x++) {
			double r = Math.hypot(x - 63.5, y - 63.5) / 64.0;
			double a = r >= 1 ? 0 : 0.85 * Math.pow(1 - r, 0.9) * (0.85 + 0.15 * rnd.nextDouble());
			img.setRGB(x, y, ((int) (a * 255) << 24) | 0x140C0A);
		}
		Graphics2D g = g(img);
		g.setColor(c(0x050303, 235));
		for (int k = 0; k < 9; k++) {
			double ang = k / 9.0 * Math.PI * 2 + rnd.nextDouble() * 0.4;
			double x = 64, y = 64;
			g.setStroke(new BasicStroke(3.2F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			for (int s = 0; s < 6; s++) {
				double nx = x + Math.cos(ang) * 9, ny = y + Math.sin(ang) * 9;
				g.drawLine((int) x, (int) y, (int) nx, (int) ny);
				x = nx;
				y = ny;
				ang += (rnd.nextDouble() - 0.5) * 0.9;
				g.setStroke(new BasicStroke(Math.max(1F, 3.2F - s * 0.5F)));
			}
		}
		g.dispose();
		return img;
	}

	// ------------------------------------------------------------------ provisoires

	static BufferedImage fruit() {
		BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		int body = 0xFFD9479B, dark = 0xFF8A1F66, light = 0xFFF7A8D4, stem = 0xFF3E8A2E;
		for (int y = 0; y < 16; y++) {
			for (int x = 0; x < 16; x++) {
				double dx = x - 7.5, dy = y - 9.0;
				double r = Math.sqrt(dx * dx + dy * dy * 1.1);
				if (r < 6.4) {
					double a = Math.atan2(dy, dx);
					double sp = (a / (2 * Math.PI) * 3 + r * 0.42) % 1.0;
					int col = sp < 0 ? body : sp < 0.28 ? dark : body;
					if (r > 5.6) col = dark;
					if (dx < -1.5 && dy < -1.5 && r < 4.5 && r > 2.5) col = light;
					img.setRGB(x, y, col);
				}
			}
		}
		img.setRGB(8, 2, stem); img.setRGB(8, 1, stem); img.setRGB(9, 1, stem); img.setRGB(10, 1, 0xFF6BC24A); img.setRGB(9, 0, 0xFF6BC24A);
		return img;
	}

	static BufferedImage icon(int i) {
		BufferedImage img = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = g(img);
		boolean prom = i < 4;
		int k = i % 4;
		g.setPaint(new GradientPaint(0, 0, prom ? c(0x5A1606) : c(0x1E1030), 0, 64, prom ? c(0x2A0802) : c(0x0C0616)));
		g.fill(new Ellipse2D.Double(2, 2, 60, 60));
		g.setStroke(new BasicStroke(4));
		g.setColor(prom ? c(0xFFB13A) : c(0xC878FF));
		g.draw(new Ellipse2D.Double(4, 4, 56, 56));
		if (prom) {
			g.setPaint(new RadialGradientPaint(32, 34, 18, new float[] {0, 0.6F, 1}, new Color[] {c(0xFFF4B0), c(0xFFB020), c(0xE04A10, 0)}));
			switch (k) {
				case 0 -> g.fill(new Ellipse2D.Double(14, 14, 36, 36));
				case 1 -> { for (int f = 0; f < 4; f++) g.fill(new Ellipse2D.Double(10 + f * 11, 18 + (f % 2) * 6, 12, 30)); }
				case 2 -> { g.fill(new Ellipse2D.Double(30, 20, 24, 24)); g.fillRect(10, 28, 26, 8); }
				default -> { g.fill(new Ellipse2D.Double(10, 10, 44, 44)); }
			}
		} else {
			g.setColor(c(0xF0D8FF));
			for (int b = 0; b < (k == 3 ? 3 : k == 2 ? 2 : 1); b++) {
				double x = (k == 3 ? 16 + b * 14 : k == 2 ? 22 + b * 16 : 30), s = k == 3 ? 0.6 : 1.0;
				Path2D p = new Path2D.Double();
				p.moveTo(x + 4 * s, 12);
				p.lineTo(x - 6 * s, 12 + 18 * s);
				p.lineTo(x + 1 * s, 12 + 18 * s);
				p.lineTo(x - 4 * s, 12 + 38 * s);
				p.lineTo(x + 10 * s, 12 + 14 * s);
				p.lineTo(x + 3 * s, 12 + 14 * s);
				p.lineTo(x + 8 * s, 12);
				p.closePath();
				g.fill(p);
			}
			if (k == 1) { g.setStroke(new BasicStroke(5)); g.drawLine(12, 46, 54, 46); }
		}
		g.dispose();
		return img;
	}
}
