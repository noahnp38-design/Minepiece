import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.GeneralPath;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;

/**
 * Gomu Gomu no Mi : textures dessinées par le code.
 *   java tools/gomu/MakeGomuArt.java
 * -> textures/item/gomu_gomu_no_mi.png (fruit PROVISOIRE, d'après l'image officielle du wiki : boule lilas couverte de
 *    spirales en relief, tige dorée qui finit en boucle ; à remplacer par le dessin du joueur via tools/MakeFruitIcon.java),
 *    textures/gui/fruit/gomu_[jet_|gigant_|kong_]0..3.png (logos ronds : Pistol, Gatling, Bazooka, Rocket, une série par Gear),
 *    textures/fx/gomu/boundman.png (masque de peau du Gear Fourth : bras et bas des jambes rouge sombre brillant, flammes sur
 *    le torse ; transparent ailleurs). Grands formats dans tools/gomu/out/.
 */
public class MakeGomuArt {
	static final String ASSETS = "src/client/resources/assets/minepiece/textures/";
	static final Color INK = new Color(0x2A140E);
	static final Color SKIN = new Color(0xF2C49A), SKIN_SH = new Color(0xD89A6E);

	public static void main(String[] a) throws Exception {
		new File("tools/gomu/out").mkdirs();
		fruit();
		String[] prefix = {"gomu", "gomu_jet", "gomu_gigant", "gomu_kong"};
		for (int g = 0; g < 4; g++) {
			for (int s = 0; s < 4; s++) {
				BufferedImage big = logo(g, s);
				ImageIO.write(big, "png", new File("tools/gomu/out/" + prefix[g] + "_" + s + ".png"));
				if (g > 1) {   // forme de base et Gear Second : logos fournis par le joueur (tools/CutGomuLogos.java)
					ImageIO.write(down(big, 64), "png", new File(ASSETS + "gui/fruit/" + prefix[g] + "_" + s + ".png"));
				}
			}
		}
		boundman();
		System.out.println("Gomu : textures écrites.");
	}

	static Graphics2D gfx(BufferedImage img) {
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		return g;
	}

	/** Réduction par moyenne (transparence comprise). */
	static BufferedImage down(BufferedImage src, int size) {
		int f = src.getWidth() / size;
		BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
			double r = 0, gg = 0, b = 0, al = 0;
			for (int j = 0; j < f; j++) for (int i = 0; i < f; i++) {
				int c = src.getRGB(x * f + i, y * f + j);
				double aa = (c >>> 24) / 255.0;
				r += ((c >> 16) & 255) * aa;
				gg += ((c >> 8) & 255) * aa;
				b += (c & 255) * aa;
				al += aa;
			}
			if (al <= 0) continue;
			int A = (int) Math.round(255 * al / (f * f));
			out.setRGB(x, y, A << 24 | (int) Math.round(r / al) << 16 | (int) Math.round(gg / al) << 8 | (int) Math.round(b / al));
		}
		return out;
	}

	// ================================================================== fruit

	static void fruit() throws Exception {
		int S = 512;
		BufferedImage img = new BufferedImage(S, S, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = gfx(img);
		double cx = 256, cy = 292, R = 196;
		// corps : lilas, ombré en bas à droite
		g.setPaint(new RadialGradientPaint((float) (cx - 70), (float) (cy - 80), (float) (R * 1.5),
				new float[] {0f, 0.55f, 1f}, new Color[] {new Color(0xCDB4F7), new Color(0xA987E8), new Color(0x6E48C0)}));
		g.fill(new Ellipse2D.Double(cx - R, cy - R, 2 * R, 2 * R));
		// spirales en relief, de l'arrière vers l'avant (les plus proches du centre par-dessus)
		Random rnd = new Random(7);
		double[][] spots = new double[34][];
		int n = 0;
		double golden = Math.PI * (3 - Math.sqrt(5));
		for (int i = 0; i < 60 && n < spots.length; i++) {
			double z = 1 - (i + 0.5) / 13.0;   // hémisphère avant
			if (z < -0.05) break;
			double r = Math.sqrt(Math.max(0, 1 - z * z));
			double th = i * golden;
			spots[n++] = new double[] {Math.cos(th) * r, Math.sin(th) * r, z};
		}
		java.util.Arrays.sort(spots, 0, n, (p, q) -> Double.compare(p[2], q[2]));
		for (int i = 0; i < n; i++) {
			double[] p = spots[i];
			double px = cx + p[0] * R * 0.97, py = cy + p[1] * R * 0.97;
			double depth = p[2];
			double size = 72 + 8 * rnd.nextDouble();
			double sx = size * (0.55 + 0.45 * depth), sy = size * (0.62 + 0.38 * depth);
			double ang = Math.atan2(p[1], p[0]);
			AffineTransform old = g.getTransform();
			g.translate(px, py);
			g.rotate(ang);
			// la bosse
			float lightK = (float) Math.max(0, Math.min(1, 0.5 - p[0] * 0.3 - p[1] * 0.35 + depth * 0.2));
			Color top = mix(new Color(0x9C78DE), new Color(0xE2D4FB), lightK);
			g.setPaint(new RadialGradientPaint((float) (-sx * 0.3), (float) (-sy * 0.35), (float) Math.max(sx, sy) * 1.3f,
					new float[] {0f, 1f}, new Color[] {top, mix(top, new Color(0x7A56C8), 0.6f)}));
			Ellipse2D bump = new Ellipse2D.Double(-sx, -sy, 2 * sx, 2 * sy);
			g.fill(bump);
			g.setColor(new Color(0x3C2470));
			g.setStroke(new BasicStroke(8f));
			g.draw(bump);
			// la spirale
			g.setStroke(new BasicStroke(9f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			Path2D sp = new Path2D.Double();
			for (int k = 0; k <= 60; k++) {
				double t = k / 60.0;
				double a = t * Math.PI * 3.2;
				double rr = (1 - t) * 0.72 + 0.05;
				double x = Math.cos(a) * sx * rr, y = Math.sin(a) * sy * rr;
				if (k == 0) sp.moveTo(x, y); else sp.lineTo(x, y);
			}
			g.draw(sp);
			// reflet
			g.setColor(new Color(255, 255, 255, (int) (150 * lightK + 40)));
			g.fill(new Ellipse2D.Double(-sx * 0.55, -sy * 0.75, sx * 0.45, sy * 0.28));
			g.setTransform(old);
		}
		// contour du fruit
		g.setColor(new Color(0x3C2470));
		g.setStroke(new BasicStroke(9f));
		g.draw(new Ellipse2D.Double(cx - R, cy - R, 2 * R, 2 * R));
		// tige dorée : monte, part à gauche en bout coupé, à droite en boucle
		Path2D stem = new Path2D.Double();
		stem.moveTo(256, 112);
		stem.lineTo(258, 66);
		Path2D bar = new Path2D.Double();
		bar.moveTo(88, 52);
		bar.curveTo(160, 60, 220, 70, 270, 58);
		bar.curveTo(330, 44, 380, 26, 420, 40);
		bar.curveTo(470, 56, 470, 118, 432, 120);
		bar.curveTo(404, 122, 398, 90, 422, 86);
		for (int pass = 0; pass < 2; pass++) {
			g.setColor(pass == 0 ? new Color(0x6A4206) : new Color(0xE9B321));
			g.setStroke(new BasicStroke(pass == 0 ? 34f : 24f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.draw(stem);
			g.draw(bar);
		}
		g.setColor(new Color(0xFFE88A));
		g.setStroke(new BasicStroke(7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		Path2D hl = new Path2D.Double();
		hl.moveTo(110, 48);
		hl.curveTo(170, 54, 220, 62, 268, 50);
		g.draw(hl);
		g.dispose();
		ImageIO.write(img, "png", new File("tools/gomu/out/gomu_gomu_fruit.png"));
		ImageIO.write(down(img, 64), "png", new File(ASSETS + "item/gomu_gomu_no_mi.png"));
	}

	static Color mix(Color a, Color b, float k) {
		k = Math.max(0, Math.min(1, k));
		return new Color((int) (a.getRed() + (b.getRed() - a.getRed()) * k), (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * k),
				(int) (a.getBlue() + (b.getBlue() - a.getBlue()) * k));
	}

	// ================================================================== logos

	/** Couleurs par Gear : fond (centre, bord), anneau, peau des poings. */
	static final int[][] PAL = {
			{0xE23A34, 0x7A1014, 0xF2C230, 0xF2C49A},   // base : rouge du gilet, anneau jaune paille
			{0xFF8FB6, 0xB8305E, 0xFFFFFF, 0xF7A6A0},   // Gear Second : rose, vapeur blanche
			{0xFFC94A, 0xC06A10, 0x7A1014, 0xF2C49A},   // Gear Third : jaune-orange, poings géants
			{0x5A121A, 0x12040A, 0xE0303A, 0x3A0C12}};  // Gear Fourth : sombre, poings rouge sombre brillant

	static BufferedImage logo(int gear, int slot) {
		int S = 512;
		BufferedImage img = new BufferedImage(S, S, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = gfx(img);
		int[] pal = PAL[gear];
		g.setPaint(new RadialGradientPaint(220f, 200f, 300f, new float[] {0f, 1f}, new Color[] {new Color(pal[0]), new Color(pal[1])}));
		g.fill(new Ellipse2D.Double(8, 8, S - 16, S - 16));
		// lignes de vitesse en fond
		g.setColor(new Color(255, 255, 255, gear == 3 ? 40 : 70));
		g.setStroke(new BasicStroke(10f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		Random r = new Random(slot * 31 + gear);
		for (int i = 0; i < 9; i++) {
			double y = 90 + r.nextDouble() * 330, x0 = 40 + r.nextDouble() * 60, len = 80 + r.nextDouble() * 120;
			g.drawLine((int) x0, (int) y, (int) (x0 + len), (int) y);
		}
		Color skin = new Color(pal[3]);
		boolean kong = gear == 3;
		float big = gear == 2 ? 1.45f : kong ? 1.2f : 1.0f;
		switch (slot) {
			case 0 -> {   // Pistol : un bras étiré qui traverse le logo, poing au bout
				arm(g, 30, 300, 330, 230, 34 * (kong ? 1.4f : 1f), skin, kong);
				fist(g, 360, 222, 92 * big, -0.25, skin, kong);
			}
			case 1 -> {   // Gatling : une pluie de poings
				double[][] f = {{170, 140, 0.9}, {330, 150, 0.8}, {250, 250, 1.1}, {150, 340, 0.85}, {350, 330, 0.95}, {260, 420, 0.7}};
				int cnt = gear == 2 ? 3 : 6;
				for (int i = 0; i < cnt; i++) {
					double[] p = f[gear == 2 ? new int[] {0, 2, 4}[i] : i];
					double sc = p[2] * (gear == 2 ? 1.5 : 1.0);
					// traînées derrière chaque poing
					g.setColor(new Color(255, 255, 255, 90));
					g.setStroke(new BasicStroke((float) (36 * sc), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
					g.drawLine((int) (p[0] - 110 * sc), (int) (p[1] + 30 * sc), (int) p[0], (int) p[1]);
					fist(g, p[0], p[1], 60 * sc * (kong ? 1.15 : 1.0), -0.2, skin, kong);
				}
			}
			case 2 -> {   // Bazooka : deux paumes ouvertes côte à côte, onde de choc
				g.setColor(new Color(255, 255, 255, 120));
				g.setStroke(new BasicStroke(14f));
				g.draw(new Ellipse2D.Double(300, 110, 170, 290));
				arm(g, 20, 250, 220, 190, 30, skin, kong);
				arm(g, 20, 330, 220, 330, 30, skin, kong);
				palm(g, 270, 180, 110 * big, skin, kong);
				palm(g, 270, 330, 110 * big, skin, kong);
			}
			default -> {
				if (gear == 1) {   // Gear Second, V : Red Hawk (poing enflammé, traînée de feu)
					redHawk(g, skin);
					break;
				}
				// Rocket : deux bras tendus vers le haut, les mains agrippées, le corps qui file
				arm(g, 150, 420, 360, 110, 26, skin, kong);
				arm(g, 205, 440, 400, 140, 26, skin, kong);
				fist(g, 370, 104, 62 * big, -0.9, skin, kong);
				fist(g, 412, 142, 62 * big, -0.9, skin, kong);
				// petit corps qui file (chapeau de paille)
				g.setColor(new Color(0xC8202A));
				g.fill(new Ellipse2D.Double(118, 380, 120, 110));
				g.setColor(new Color(0xF2C230));
				g.fill(new Ellipse2D.Double(98, 360, 150, 60));
				g.setColor(new Color(0xC8202A));
				g.fillRect(130, 372, 90, 14);
				g.setColor(INK);
				g.setStroke(new BasicStroke(8f));
				g.draw(new Ellipse2D.Double(98, 360, 150, 60));
				g.draw(new Ellipse2D.Double(118, 380, 120, 110));
			}
		}
		// vapeur (Gear Second ; pas sur le poing enflammé du Red Hawk)
		if (gear == 1 && slot != 3) {
			g.setColor(new Color(255, 255, 255, 170));
			for (int i = 0; i < 7; i++) {
				double x = 80 + r.nextDouble() * 340, y = 60 + r.nextDouble() * 120, s = 40 + r.nextDouble() * 40;
				g.fill(new Ellipse2D.Double(x, y, s, s * 0.8));
			}
		}
		// anneau
		g.setColor(new Color(pal[2]));
		g.setStroke(new BasicStroke(30f));
		g.draw(new Ellipse2D.Double(22, 22, S - 44, S - 44));
		g.setColor(INK);
		g.setStroke(new BasicStroke(8f));
		g.draw(new Ellipse2D.Double(8, 8, S - 16, S - 16));
		g.draw(new Ellipse2D.Double(38, 38, S - 76, S - 76));
		g.dispose();
		// découpe ronde (transparent hors du disque)
		for (int y = 0; y < S; y++) for (int x = 0; x < S; x++) {
			double dx = x + 0.5 - 256, dy = y + 0.5 - 256;
			if (dx * dx + dy * dy > 250 * 250) img.setRGB(x, y, 0);
		}
		return img;
	}

	/** Red Hawk : bras étiré, traînée de feu derrière le poing, poing rougi entouré de flammes. */
	static void redHawk(Graphics2D g, Color skin) {
		Random r = new Random(77);
		double x0 = 40, y0 = 340, x1 = 330, y1 = 226;
		double dx = x1 - x0, dy = y1 - y0, len = Math.hypot(dx, dy);
		double ang = Math.atan2(-dy, -dx) + 0.75;   // les flammes lèchent vers l'arrière et vers le haut
		// traînée de feu le long du bras
		for (int i = 0; i < 9; i++) {
			double t = 0.15 + i / 9.0 * 0.8;
			double x = x0 + dx * t + (r.nextDouble() - 0.5) * 30, y = y0 + dy * t + (r.nextDouble() - 0.5) * 30;
			flameTongue(g, x, y, 80 + 70 * t, 56 + 30 * t, ang + (r.nextDouble() - 0.5) * 0.3, new Color(0xE8401C), new Color(0xFFB040));
		}
		arm(g, x0, y0, x1, y1, 34, mix(skin, new Color(0xFF8A60), 0.35f), false);
		// grandes flammes autour du poing
		for (int i = 0; i < 7; i++) {
			double a0 = ang + (i - 3) * 0.36;
			double fx = 362 + Math.cos(a0 + Math.PI) * 30, fy = 218 + Math.sin(a0 + Math.PI) * 30;
			flameTongue(g, fx, fy, 190 + r.nextDouble() * 50, 120, a0, new Color(0xD8301A), new Color(0xFF9A2A));
		}
		for (int i = 0; i < 5; i++) {
			double a0 = ang + (i - 2) * 0.35;
			flameTongue(g, 362, 218, 140 + r.nextDouble() * 30, 84, a0, new Color(0xFFA030), new Color(0xFFF0A0));
		}
		fist(g, 362, 218, 88, -0.38, mix(skin, new Color(0xFF6A3A), 0.55f), false);
		// lueur
		g.setPaint(new RadialGradientPaint(362f, 218f, 120f, new float[] {0f, 1f}, new Color[] {new Color(255, 220, 120, 90), new Color(255, 120, 40, 0)}));
		g.fill(new Ellipse2D.Double(242, 98, 240, 240));
	}

	/** Langue de flamme : base ronde en (x, y), pointe à len dans la direction ang ; contour encré, cœur clair. */
	static void flameTongue(Graphics2D g, double x, double y, double len, double w, double ang, Color outer, Color inner) {
		AffineTransform old = g.getTransform();
		g.translate(x, y);
		g.rotate(ang);
		GeneralPath f = new GeneralPath();
		f.moveTo(0, -w * 0.5);
		f.curveTo(len * 0.35, -w * 0.55, len * 0.6, -w * 0.05, len, w * 0.08);
		f.curveTo(len * 0.6, w * 0.3, len * 0.3, w * 0.6, 0, w * 0.5);
		f.curveTo(-w * 0.62, w * 0.45, -w * 0.62, -w * 0.45, 0, -w * 0.5);
		f.closePath();
		g.setColor(outer);
		g.fill(f);
		g.setColor(INK);
		g.setStroke(new BasicStroke(6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(f);
		AffineTransform in = g.getTransform();
		g.scale(0.55, 0.5);
		g.setColor(inner);
		g.fill(f);
		g.setTransform(in);
		g.setTransform(old);
	}

	/** Bras de caoutchouc étiré (tube de peau avec contour). */
	static void arm(Graphics2D g, double x0, double y0, double x1, double y1, float w, Color skin, boolean kong) {
		g.setStroke(new BasicStroke(w + 14, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
		g.setColor(INK);
		g.drawLine((int) x0, (int) y0, (int) x1, (int) y1);
		g.setStroke(new BasicStroke(w, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
		g.setColor(skin);
		g.drawLine((int) x0, (int) y0, (int) x1, (int) y1);
		g.setStroke(new BasicStroke(w * 0.25f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(kong ? new Color(0xD8303C) : new Color(255, 255, 255, 110));
		double nx = -(y1 - y0), ny = x1 - x0, l = Math.hypot(nx, ny);
		nx /= l;
		ny /= l;
		g.drawLine((int) (x0 - nx * w * 0.25), (int) (y0 - ny * w * 0.25), (int) (x1 - nx * w * 0.25), (int) (y1 - ny * w * 0.25));
	}

	/** Poing fermé (vu de face, doigts repliés), centré en (x, y), taille s, tourné de rot. */
	static void fist(Graphics2D g, double x, double y, double s, double rot, Color skin, boolean kong) {
		AffineTransform old = g.getTransform();
		g.translate(x, y);
		g.rotate(rot);
		RoundRectangle2D body = new RoundRectangle2D.Double(-s, -s * 0.8, s * 2, s * 1.6, s * 0.7, s * 0.7);
		g.setPaint(new GradientPaint((float) -s, (float) -s, kong ? new Color(0x8A1C26) : skin.brighter(), (float) s, (float) s,
				kong ? new Color(0x1A0408) : SKIN_SH));
		g.fill(body);
		g.setColor(INK);
		g.setStroke(new BasicStroke((float) (s * 0.11), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(body);
		// doigts
		for (int i = 1; i < 4; i++) {
			double fx = -s + i * s * 0.5;
			g.drawLine((int) fx, (int) (-s * 0.75), (int) fx, (int) (s * 0.05));
		}
		g.drawLine((int) (-s * 0.95), (int) (s * 0.05), (int) (s * 0.95), (int) (s * 0.05));
		// pouce
		RoundRectangle2D th = new RoundRectangle2D.Double(-s * 0.7, s * 0.05, s * 1.1, s * 0.42, s * 0.4, s * 0.4);
		g.setColor(kong ? new Color(0x5A0E16) : skin);
		g.fill(th);
		g.setColor(INK);
		g.draw(th);
		// reflet (rouge vif brillant en Gear Fourth)
		g.setColor(kong ? new Color(0xFF4A5A) : new Color(255, 255, 255, 140));
		g.fill(new Ellipse2D.Double(-s * 0.75, -s * 0.65, s * 0.5, s * 0.25));
		g.setTransform(old);
	}

	/** Paume ouverte (Bazooka), doigts vers le haut. */
	static void palm(Graphics2D g, double x, double y, double s, Color skin, boolean kong) {
		AffineTransform old = g.getTransform();
		g.translate(x, y);
		Color fill = kong ? new Color(0x6A141E) : skin;
		g.setStroke(new BasicStroke((float) (s * 0.09), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		for (int i = 0; i < 4; i++) {
			RoundRectangle2D f = new RoundRectangle2D.Double(s * 0.55, -s * 0.62 + i * s * 0.32, s * 0.55, s * 0.26, s * 0.22, s * 0.22);
			g.setColor(fill);
			g.fill(f);
			g.setColor(INK);
			g.draw(f);
		}
		RoundRectangle2D p = new RoundRectangle2D.Double(-s * 0.1, -s * 0.66, s * 0.75, s * 1.3, s * 0.4, s * 0.4);
		g.setColor(fill);
		g.fill(p);
		g.setColor(INK);
		g.draw(p);
		GeneralPath thumb = new GeneralPath();
		thumb.moveTo(s * 0.1, s * 0.5);
		thumb.curveTo(s * 0.4, s * 0.95, s * 0.75, s * 0.85, s * 0.7, s * 0.55);
		g.setColor(fill);
		g.fill(thumb);
		g.setColor(INK);
		g.draw(thumb);
		g.setColor(kong ? new Color(0xFF4A5A) : new Color(255, 255, 255, 120));
		g.fill(new Ellipse2D.Double(s * 0.05, -s * 0.5, s * 0.22, s * 0.5));
		g.setTransform(old);
	}

	// ================================================================== Boundman

	/** Masque de peau du Gear Fourth (disposition de skin 64x64) : bras, bas des jambes et flammes du torse. */
	static void boundman() throws Exception {
		BufferedImage img = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
		Random r = new Random(4);
		// bras droit (40,16) et gauche (32,48) : faces dessus/dessous + côtés
		for (int[] o : new int[][] {{40, 16}, {32, 48}}) {
			for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
				boolean top = y < 4;
				if (top && (x < 4 || x >= 12)) continue;
				img.setRGB(o[0] + x, o[1] + y, haki(x, y, r));
			}
		}
		// jambes droite (0,16) et gauche (16,48) : du genou au pied
		for (int[] o : new int[][] {{0, 16}, {16, 48}}) {
			for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
				boolean top = y < 4;
				if (top && (x < 8 || x >= 12)) continue;   // seulement la face du dessous (pied)
				if (!top && y < 10 + (x * 7 % 3)) continue;   // bas de la jambe, bord dentelé
				img.setRGB(o[0] + x, o[1] + y, haki(x, y, r));
			}
		}
		// torse (face avant 20..28, 20..32) : flammes de Haki qui montent depuis la ceinture
		for (int y = 20; y < 32; y++) for (int x = 20; x < 28; x++) {
			int h = 32 - y;
			int lim = (x == 20 || x == 27) ? 7 : (x == 21 || x == 26) ? 4 : (x == 23 || x == 24) ? 1 : 3;
			if (h <= lim) img.setRGB(x, y, haki(x, y, r));
		}
		// épaules : le haut du torse (côtés 16..20 et 28..32) recouvert
		for (int y = 20; y < 23; y++) for (int x : new int[] {16, 17, 30, 31}) img.setRGB(x, y, haki(x, y, r));
		ImageIO.write(img, "png", new File(ASSETS + "fx/gomu/boundman.png"));
	}

	/** Rouge sombre presque noir, reflets rouge vif (Haki de l'Armement du Gear Fourth). */
	static int haki(int x, int y, Random r) {
		int base = ((x + y) % 5 == 0) ? 0x4A0E16 : 0x2A060C;
		if (r.nextInt(9) == 0) base = 0xB0202E;
		if ((x % 4 == 1) && (y % 6 == 2)) base = 0xE04050;
		return 0xFF000000 | base;
	}
}
