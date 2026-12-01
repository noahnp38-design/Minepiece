import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.QuadCurve2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.function.Consumer;
import javax.imageio.ImageIO;

/**
 * Visages des homies du Soru Soru no Mi, en calques transparents posés sur leur tête 3D (client/soru/SoruHomies) :
 *  zeus_face_base (masque sombre en moustache), zeus_eyes_open / zeus_eyes_closed, zeus_mouth_grin / zeus_mouth_open ;
 *  prom_face_base (ombrages, joues roses, nez), prom_eyes_open / prom_eyes_closed, prom_mouth_grin / prom_mouth_open.
 * Le jeu change de calque pour animer (clignement, rire, cri pendant une attaque).
 * Lancer depuis la racine : java tools/soru/MakeSoruFaces.java
 */
public class MakeSoruFaces {
	static final String R = "src/client/resources/assets/minepiece/textures/fx/soru/";
	static final int S = 512;

	public static void main(String[] args) throws Exception {
		save("zeus_face_base", MakeSoruFaces::zeusBase);
		save("zeus_eyes_open", g -> zeusEyes(g, false));
		save("zeus_eyes_closed", g -> zeusEyes(g, true));
		save("zeus_mouth_grin", g -> zeusMouth(g, false));
		save("zeus_mouth_open", g -> zeusMouth(g, true));
		save("prom_face_base", MakeSoruFaces::promBase);
		save("prom_eyes_open", g -> promEyes(g, false));
		save("prom_eyes_closed", g -> promEyes(g, true));
		save("prom_mouth_grin", g -> promMouth(g, false));
		save("prom_mouth_open", g -> promMouth(g, true));
		new File(R + "zeus_face.png").delete();
		new File(R + "prom_face.png").delete();
	}

	/** Un calque 512 x 512, dessiné dans un repère de 100 x 100 unités. */
	static void save(String name, Consumer<Graphics2D> d) throws Exception {
		BufferedImage img = new BufferedImage(S, S, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		g.scale(S / 100.0, S / 100.0);
		d.accept(g);
		g.dispose();
		ImageIO.write(img, "png", new File(R + name + ".png"));
		System.out.println("ecrit " + name);
	}

	static Color c(int rgb) {
		return new Color(rgb);
	}

	static Color c(int rgb, int a) {
		return new Color(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, a);
	}

	static BasicStroke st(double w) {
		return new BasicStroke((float) w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
	}

	// ================================================================== Zeus

	static final int Z_MASK = 0x1A1026, Z_LINE = 0x120A1C;

	/** Masque sombre : nez au centre qui descend en pointe, ailes en moustache sous les yeux, stries du front. */
	static void zeusBase(Graphics2D g) {
		// stries du front (dessinées en noir violacé, comme dans l'anime)
		g.setColor(c(Z_MASK, 220));
		g.setStroke(st(2.2));
		g.draw(new QuadCurve2D.Double(22, 20, 30, 12, 42, 16));
		g.draw(new QuadCurve2D.Double(78, 20, 70, 12, 58, 16));
		g.draw(new QuadCurve2D.Double(80, 8, 88, 12, 90, 22));
		// masque
		Path2D m = new Path2D.Double();
		m.moveTo(50, 30);
		m.curveTo(54, 31, 56, 36, 57, 40);
		m.curveTo(66, 36, 80, 36, 92, 44);
		m.curveTo(82, 45, 74, 50, 68, 54);
		m.curveTo(62, 56, 57, 56, 54, 60);
		m.lineTo(50, 63);
		m.lineTo(46, 60);
		m.curveTo(43, 56, 38, 56, 32, 54);
		m.curveTo(26, 50, 18, 45, 8, 44);
		m.curveTo(20, 36, 34, 36, 43, 40);
		m.curveTo(44, 36, 46, 31, 50, 30);
		m.closePath();
		g.setColor(c(Z_MASK));
		g.fill(m);
		// petit reflet sur le nez
		g.setColor(c(0x3A2A52));
		g.fill(new Ellipse2D.Double(48.3, 44, 3.4, 6));
	}

	/** Yeux mi-clos (lavande, paupière lourde, pupille en bas) ou fermés (trait souriant). */
	static void zeusEyes(Graphics2D g, boolean closed) {
		for (int s = -1; s <= 1; s += 2) {
			double ex = 50 + s * 19, ey = 47;
			if (closed) {
				g.setColor(c(0xB89ADF));
				g.setStroke(st(2.4));
				g.draw(new QuadCurve2D.Double(ex - 10, ey + 1, ex, ey + 5, ex + 10, ey + 1));
				continue;
			}
			Path2D eye = new Path2D.Double();
			eye.moveTo(ex - 10, ey);
			eye.quadTo(ex, ey - 3, ex + 10, ey);
			eye.quadTo(ex, ey + 8, ex - 10, ey);
			eye.closePath();
			g.setColor(c(0xC7AEEA));
			g.fill(eye);
			Shape clip = g.getClip();
			g.clip(eye);
			g.setColor(c(0x3A2456));
			g.fill(new Ellipse2D.Double(ex - 3.6 + s * 1.2, ey + 0.6, 7.2, 7));
			g.setColor(c(0x1A0E28));
			g.fill(new Ellipse2D.Double(ex - 1.8 + s * 1.2, ey + 2.2, 3.6, 3.6));
			g.setClip(clip);
			g.setColor(c(Z_LINE));
			g.setStroke(st(2.2));
			g.draw(new QuadCurve2D.Double(ex - 11.5, ey + 0.5, ex, ey - 4.5, ex + 11.5, ey + 0.5));
			g.setStroke(st(1.0));
			g.draw(new QuadCurve2D.Double(ex - 9, ey + 1.5, ex, ey + 7.5, ex + 9, ey + 1.5));
		}
	}

	/** Grand sourire à dents (anime) ou bouche grande ouverte (rire / cri). */
	static void zeusMouth(Graphics2D g, boolean open) {
		Path2D mouth = new Path2D.Double();
		if (!open) {
			mouth.moveTo(16, 64);
			mouth.quadTo(50, 72, 84, 64);
			mouth.quadTo(78, 88, 50, 89);
			mouth.quadTo(22, 88, 16, 64);
		} else {
			mouth.moveTo(18, 62);
			mouth.quadTo(50, 68, 82, 62);
			mouth.quadTo(80, 97, 50, 98);
			mouth.quadTo(20, 97, 18, 62);
		}
		mouth.closePath();
		g.setColor(c(open ? 0x2A0E30 : 0xEDE4F6));
		g.fill(mouth);
		Shape clip = g.getClip();
		g.clip(mouth);
		if (open) {
			// dents du haut et du bas, langue
			g.setColor(c(0xEDE4F6));
			Path2D top = new Path2D.Double();
			top.moveTo(10, 60);
			top.quadTo(50, 68, 90, 60);
			top.lineTo(90, 72);
			top.quadTo(50, 79, 10, 72);
			top.closePath();
			g.fill(top);
			g.fill(new Ellipse2D.Double(28, 90, 44, 14));
			g.setColor(c(0xA04A8E));
			g.fill(new Ellipse2D.Double(34, 82, 32, 14));
			g.setColor(c(0x9A86B6));
			g.setStroke(st(0.8));
			for (double x = 22; x < 80; x += 5.4) g.draw(new java.awt.geom.Line2D.Double(x, 62, x, 76));
		} else {
			g.setColor(c(0x9A86B6));
			g.setStroke(st(0.9));
			for (double x = 20; x < 82; x += 5.2) g.draw(new java.awt.geom.Line2D.Double(x, 60, x + (x < 50 ? 0.8 : -0.8), 92));
			g.setStroke(st(1.2));
			g.draw(new QuadCurve2D.Double(16, 73, 50, 84, 84, 73));
			// ombre sous la lèvre du haut
			g.setColor(c(0x8E78AA, 120));
			g.fill(new Ellipse2D.Double(20, 63, 60, 5));
		}
		g.setClip(clip);
		g.setColor(c(Z_LINE));
		g.setStroke(st(2.0));
		g.draw(mouth);
		// coins du sourire
		g.setStroke(st(1.6));
		g.draw(new QuadCurve2D.Double(12, 60, 14, 64, 18, 65));
		g.draw(new QuadCurve2D.Double(88, 60, 86, 64, 82, 65));
	}

	// ================================================================== Prometheus

	static final int P_LINE = 0x7A1E08, P_SHADE = 0xE8641A, P_SHADE2 = 0xD8461A;

	/** Ombrages orangés (front froncé, orbites, autour du nez), joues roses, gros nez rond. */
	static void promBase(Graphics2D g) {
		// grandes zones d'ombre orange-rouge en V autour des yeux (comme le dessin : visage froncé)
		Path2D sh = new Path2D.Double();
		sh.moveTo(50, 44);
		sh.curveTo(40, 30, 24, 28, 10, 36);
		sh.curveTo(16, 44, 26, 52, 38, 52);
		sh.curveTo(44, 52, 47, 56, 50, 62);
		sh.curveTo(53, 56, 56, 52, 62, 52);
		sh.curveTo(74, 52, 84, 44, 90, 36);
		sh.curveTo(76, 28, 60, 30, 50, 44);
		sh.closePath();
		g.setColor(c(P_SHADE, 200));
		g.fill(sh);
		// joues roses
		for (int s = -1; s <= 1; s += 2) {
			g.setPaint(new RadialGradientPaint((float) (50 + s * 33), 62f, 7f, new float[] {0, 1}, new Color[] {c(0xF07A70, 240), c(0xF07A70, 0)}));
			g.fill(new Ellipse2D.Double(50 + s * 33 - 7, 55, 14, 14));
		}
		// gros nez rond (ombre + reflet)
		g.setColor(c(0xF09A2A));
		g.fill(new Ellipse2D.Double(43, 50, 14, 12));
		g.setColor(c(P_LINE));
		g.setStroke(st(1.4));
		g.draw(new QuadCurve2D.Double(43, 57, 50, 64, 57, 57));
		g.setColor(c(0xFFF2B0));
		g.fill(new Ellipse2D.Double(47, 51.5, 5, 3.5));
	}

	/** Yeux blancs plissés de colère (iris gris, pupille noire), sourcils froncés ; ou fermés (traits). */
	static void promEyes(Graphics2D g, boolean closed) {
		for (int s = -1; s <= 1; s += 2) {
			double ex = 50 + s * 17, ey = 45;
			// sourcil épais froncé
			Path2D b = new Path2D.Double();
			b.moveTo(50 + s * 4, 42);
			b.curveTo(50 + s * 12, 34, 50 + s * 24, 32, 50 + s * 32, 34);
			b.lineTo(50 + s * 30, 37.5);
			b.curveTo(50 + s * 22, 37, 50 + s * 13, 39, 50 + s * 7, 45);
			b.closePath();
			g.setColor(c(P_SHADE2));
			g.fill(b);
			g.setColor(c(P_LINE));
			g.setStroke(st(1.2));
			g.draw(b);
			if (closed) {
				g.setStroke(st(2.2));
				g.draw(new QuadCurve2D.Double(ex - 8, ey + 1, ex, ey - 2 + s * 0, ex + 8, ey + 2));
				continue;
			}
			Path2D eye = new Path2D.Double();
			eye.moveTo(ex - s * 8, ey - 2.5);
			eye.quadTo(ex + s * 3, ey - 3, ex + s * 9, ey + 2);
			eye.quadTo(ex, ey + 8, ex - s * 8, ey - 2.5);
			eye.closePath();
			g.setColor(Color.WHITE);
			g.fill(eye);
			Shape clip = g.getClip();
			g.clip(eye);
			g.setColor(c(0x9AA0A8));
			g.fill(new Ellipse2D.Double(ex - s * 1.5 - 3, ey - 1.2, 6, 6));
			g.setColor(c(0x101010));
			g.fill(new Ellipse2D.Double(ex - s * 1.5 - 1.5, ey + 0.3, 3, 3));
			g.setClip(clip);
			g.setColor(c(P_LINE));
			g.setStroke(st(1.6));
			g.draw(eye);
		}
	}

	/** Sourire carnassier (dents serrées, rangées haut / bas) ou rugissement (bouche ouverte, langue). */
	static void promMouth(Graphics2D g, boolean open) {
		Path2D mouth = new Path2D.Double();
		if (!open) {
			mouth.moveTo(18, 64);
			mouth.quadTo(50, 74, 82, 62);
			mouth.quadTo(76, 92, 50, 93);
			mouth.quadTo(24, 92, 18, 64);
		} else {
			mouth.moveTo(20, 62);
			mouth.quadTo(50, 64, 80, 62);
			mouth.quadTo(82, 99, 50, 99);
			mouth.quadTo(18, 99, 20, 62);
		}
		mouth.closePath();
		g.setColor(c(open ? 0x6A0E06 : 0xC2402A));
		g.fill(mouth);
		Shape clip = g.getClip();
		g.clip(mouth);
		g.setColor(Color.WHITE);
		Path2D top = new Path2D.Double();
		top.moveTo(12, 62);
		top.quadTo(50, open ? 66 : 72, 88, 60);
		top.lineTo(88, open ? 70 : 77);
		top.quadTo(50, open ? 76 : 84, 12, open ? 70 : 76);
		top.closePath();
		g.fill(top);
		if (open) {
			g.fill(new Ellipse2D.Double(26, 92, 48, 14));
			g.setColor(c(0xE85A6A));
			g.fill(new Ellipse2D.Double(32, 84, 36, 14));
		} else {
			g.fill(new Ellipse2D.Double(24, 84, 52, 16));
		}
		g.setColor(c(0xB48A7A));
		g.setStroke(st(0.8));
		for (double x = 22; x < 80; x += 5.6) g.draw(new java.awt.geom.Line2D.Double(x, 60, x, open ? 72 : 80));
		if (!open) for (double x = 30; x < 72; x += 5.6) g.draw(new java.awt.geom.Line2D.Double(x, 84, x, 96));
		g.setClip(clip);
		g.setColor(c(P_LINE));
		g.setStroke(st(1.9));
		g.draw(mouth);
		g.setStroke(st(1.4));
		g.draw(new QuadCurve2D.Double(14, 60, 15, 64, 19, 66));
		g.draw(new QuadCurve2D.Double(86, 58, 85, 62, 81, 64));
	}
}
