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
 * Textures du Bomu Bomu no Mi, dessinées entièrement ici (aucune image copiée) :
 *  - icônes des techniques gui/fruit/bomu_0..3 (médaillon rouge-orangé, motif crème cerné de brun) :
 *    0 Nose Fancy Cannon (boulette qui file, traînée), 1 Breeze Breath Bomb (souffle en cône qui explose),
 *    2 Bomu Kick (botte dont la pointe explose), 3 Kibaku (silhouette au cœur d'une grande explosion) ;
 *  - fx/bomu/*.png : feu, fumée, bouffée, onde de choc, traînée d'étincelle, trace brûlée (effets 3D, client/bomu/BomuFx) ;
 *  - entity/bomu/cracks*.png : fissures incandescentes sur le corps (coordonnées de la peau du joueur, client/bomu/BomuLayer).
 *
 *   java tools/MakeBomuTextures.java src/client/resources/assets/minepiece/textures
 */
public class MakeBomuTextures {
	static final int BIG = 512, OUT = 64;

	public static void main(String[] a) throws Exception {
		File root = new File(a[0]);
		File gui = new File(root, "gui/fruit");
		for (int i = 0; i < 4; i++) {
			BufferedImage big = new BufferedImage(BIG, BIG, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = big.createGraphics();
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
			badge(g);
			g.setClip(new Ellipse2D.Float(BIG * 0.06f, BIG * 0.06f, BIG * 0.88f, BIG * 0.88f));
			switch (i) {
				case 0 -> nose(g);
				case 1 -> breath(g);
				case 2 -> kick(g);
				default -> kibaku(g);
			}
			g.dispose();
			ImageIO.write(down(big), "png", new File(gui, "bomu_" + i + ".png"));
		}
		fxTextures(root);
		System.out.println("icônes bomu_0..3, textures fx/bomu et entity/bomu écrites dans " + root);
	}

	/** Médaillon : disque rouge-orangé (dégradé radial), anneau doré, contour brun foncé. */
	static void badge(Graphics2D g) {
		float c = BIG / 2f, r = BIG * 0.47f;
		g.setPaint(new RadialGradientPaint(new Point2D.Float(c, c * 0.85f), r * 1.15f, new float[] {0f, 0.55f, 1f},
				new Color[] {new Color(0xFF9A2E), new Color(0xD8401A), new Color(0x5A1208)}, MultipleGradientPaint.CycleMethod.NO_CYCLE));
		g.fill(new Ellipse2D.Float(c - r, c - r, 2 * r, 2 * r));
		g.setPaint(new GradientPaint(0, c - r, new Color(255, 255, 255, 60), 0, c, new Color(255, 255, 255, 0)));
		g.fill(new Ellipse2D.Float(c - r * 0.8f, c - r * 0.95f, r * 1.6f, r * 1.0f));
		g.setStroke(new BasicStroke(BIG * 0.03f));
		g.setColor(new Color(0xFFD45A));
		g.draw(new Ellipse2D.Float(c - r + BIG * 0.02f, c - r + BIG * 0.02f, 2 * r - BIG * 0.04f, 2 * r - BIG * 0.04f));
		g.setStroke(new BasicStroke(BIG * 0.025f));
		g.setColor(new Color(0x2A0A04));
		g.draw(new Ellipse2D.Float(c - r, c - r, 2 * r, 2 * r));
	}

	/** Motif : contour sombre épais, remplissage crème -> jaune, petit liseré clair. */
	static void glyph(Graphics2D g, Shape s) {
		g.setStroke(new BasicStroke(BIG * 0.034f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(new Color(0x2A0A04));
		g.draw(s);
		g.setPaint(new GradientPaint(0, BIG * 0.15f, new Color(0xFFFBEA), 0, BIG * 0.85f, new Color(0xFFC83A)));
		g.fill(s);
		g.setStroke(new BasicStroke(BIG * 0.008f));
		g.setColor(new Color(255, 255, 255, 170));
		g.draw(s);
	}

	/** Bombe sombre (disque violet-noir) cernée de crème, avec un reflet. */
	static void bomb(Graphics2D g, double cx, double cy, double r) {
		Ellipse2D e = new Ellipse2D.Double((cx - r) * BIG, (cy - r) * BIG, 2 * r * BIG, 2 * r * BIG);
		g.setStroke(new BasicStroke(BIG * 0.03f));
		g.setColor(new Color(0xFFF3D0));
		g.draw(e);
		g.setPaint(new RadialGradientPaint(new Point2D.Double((cx - r * 0.3) * BIG, (cy - r * 0.3) * BIG), (float) (r * 1.3 * BIG),
				new float[] {0f, 1f}, new Color[] {new Color(0x6A3A8A), new Color(0x1A0A22)}));
		g.fill(e);
		g.setColor(new Color(255, 255, 255, 150));
		g.fill(new Ellipse2D.Double((cx - r * 0.55) * BIG, (cy - r * 0.6) * BIG, r * 0.45 * BIG, r * 0.35 * BIG));
	}

	/** Étoile d'explosion à n branches. */
	static Path2D star(double cx, double cy, double rOut, double rIn, int n, double rot) {
		Path2D p = new Path2D.Double();
		for (int i = 0; i < n * 2; i++) {
			double r = i % 2 == 0 ? rOut : rIn * (0.85 + 0.3 * ((i * 7) % 5) / 4.0);
			double a = rot + Math.PI * i / n;
			double x = (cx + Math.cos(a) * r) * BIG, y = (cy + Math.sin(a) * r) * BIG;
			if (i == 0) {
				p.moveTo(x, y);
			} else {
				p.lineTo(x, y);
			}
		}
		p.closePath();
		return p;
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

	/** 0 : boulette qui file vers le haut à droite, traînée de vitesse, petite étincelle. */
	static void nose(Graphics2D g) {
		Area trail = new Area();
		double[][] lines = {{0.2, 0.72, 0.5, 0.45, 0.035}, {0.24, 0.82, 0.55, 0.55, 0.028}, {0.14, 0.6, 0.45, 0.38, 0.022}};
		for (double[] l : lines) {
			double dx = l[2] - l[0], dy = l[3] - l[1], len = Math.hypot(dx, dy);
			RoundRectangle2D r = new RoundRectangle2D.Double(0, -l[4] * BIG / 2, len * BIG, l[4] * BIG, l[4] * BIG, l[4] * BIG);
			AffineTransform t = AffineTransform.getTranslateInstance(l[0] * BIG, l[1] * BIG);
			t.rotate(Math.atan2(dy, dx));
			trail.add(new Area(t.createTransformedShape(r)));
		}
		glyph(g, trail);
		glyph(g, star(0.64, 0.36, 0.2, 0.1, 9, 0.2));
		bomb(g, 0.64, 0.36, 0.1);
	}

	/** 1 : souffle en cône (trois bouffées) qui s'embrase au bout. */
	static void breath(Graphics2D g) {
		glyph(g, star(0.68, 0.42, 0.24, 0.12, 11, 0.1));
		Area puffs = new Area();
		puffs.add(new Area(new Ellipse2D.Double(0.14 * BIG, 0.58 * BIG, 0.13 * BIG, 0.13 * BIG)));
		puffs.add(new Area(new Ellipse2D.Double(0.24 * BIG, 0.5 * BIG, 0.17 * BIG, 0.17 * BIG)));
		puffs.add(new Area(new Ellipse2D.Double(0.36 * BIG, 0.42 * BIG, 0.2 * BIG, 0.2 * BIG)));
		g.setStroke(new BasicStroke(BIG * 0.034f));
		g.setColor(new Color(0x2A0A04));
		g.draw(puffs);
		g.setPaint(new GradientPaint(0, BIG * 0.4f, new Color(0xFFFFFF), 0, BIG * 0.75f, new Color(0xC8E4FF)));
		g.fill(puffs);
		// petites volutes dans les bouffées
		g.setStroke(new BasicStroke(BIG * 0.014f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(new Color(0x6A8AB0));
		g.draw(new java.awt.geom.Arc2D.Double(0.29 * BIG, 0.54 * BIG, 0.08 * BIG, 0.08 * BIG, 30, 250, java.awt.geom.Arc2D.OPEN));
		g.draw(new java.awt.geom.Arc2D.Double(0.42 * BIG, 0.47 * BIG, 0.1 * BIG, 0.1 * BIG, 30, 250, java.awt.geom.Arc2D.OPEN));
	}

	/** 2 : botte qui frappe vers la droite, la pointe dans une explosion. */
	static void kick(Graphics2D g) {
		glyph(g, star(0.7, 0.58, 0.22, 0.11, 10, 0.35));
		Area leg = new Area(poly(0.16, 0.2, 0.3, 0.16, 0.48, 0.48, 0.66, 0.5, 0.7, 0.62, 0.66, 0.7, 0.38, 0.7, 0.32, 0.58));
		g.setStroke(new BasicStroke(BIG * 0.034f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(new Color(0xFFF3D0));
		g.draw(leg);
		g.setPaint(new GradientPaint(0, BIG * 0.2f, new Color(0x4A2A5A), 0, BIG * 0.7f, new Color(0x1A0A22)));
		g.fill(leg);
		// semelle et bande de la botte
		g.setColor(new Color(0xFFC83A));
		g.fill(poly(0.38, 0.66, 0.67, 0.66, 0.66, 0.7, 0.38, 0.7));
		g.fill(poly(0.27, 0.42, 0.4, 0.37, 0.43, 0.43, 0.3, 0.48));
	}

	/** 3 : silhouette au cœur d'une grande explosion. */
	static void kibaku(Graphics2D g) {
		glyph(g, star(0.5, 0.5, 0.42, 0.25, 14, 0.0));
		g.setPaint(new RadialGradientPaint(new Point2D.Float(BIG * 0.5f, BIG * 0.5f), BIG * 0.24f, new float[] {0f, 1f},
				new Color[] {new Color(0xFFFFFF), new Color(255, 200, 80, 0)}));
		g.fill(new Ellipse2D.Double(0.26 * BIG, 0.26 * BIG, 0.48 * BIG, 0.48 * BIG));
		Area body = new Area(new Ellipse2D.Double(0.455 * BIG, 0.3 * BIG, 0.09 * BIG, 0.09 * BIG));
		body.add(new Area(poly(0.44, 0.4, 0.56, 0.4, 0.58, 0.55, 0.42, 0.55)));
		body.add(new Area(poly(0.44, 0.41, 0.32, 0.31, 0.3, 0.34, 0.43, 0.47)));    // bras levés
		body.add(new Area(poly(0.56, 0.41, 0.68, 0.31, 0.7, 0.34, 0.57, 0.47)));
		body.add(new Area(poly(0.43, 0.54, 0.49, 0.54, 0.44, 0.71, 0.38, 0.71)));   // jambes écartées
		body.add(new Area(poly(0.51, 0.54, 0.57, 0.54, 0.62, 0.71, 0.56, 0.71)));
		g.setColor(new Color(0x2A0A04));
		g.fill(body);
	}

	// ================================================================== textures des effets 3D (client/bomu/BomuFx, BomuLayer)

	/** Bruit de valeur qui se répète tous les `period` pixels (graine seed), lissé, entre 0 et 1. */
	static double vnoise(double x, double y, int period, int seed) {
		int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y);
		double fx = x - x0, fy = y - y0;
		fx = fx * fx * (3 - 2 * fx);
		fy = fy * fy * (3 - 2 * fy);
		double a = h(x0, y0, period, seed), b = h(x0 + 1, y0, period, seed), c = h(x0, y0 + 1, period, seed), d = h(x0 + 1, y0 + 1, period, seed);
		return (a * (1 - fx) + b * fx) * (1 - fy) + (c * (1 - fx) + d * fx) * fy;
	}

	static int mix(int a, int b, double k) {
		k = Math.max(0, Math.min(1, k));
		int r = (int) Math.round(((a >> 16) & 255) * (1 - k) + ((b >> 16) & 255) * k);
		int g = (int) Math.round(((a >> 8) & 255) * (1 - k) + ((b >> 8) & 255) * k);
		int bl = (int) Math.round((a & 255) * (1 - k) + (b & 255) * k);
		return r << 16 | g << 8 | bl;
	}

	static double h(int x, int y, int period, int seed) {
		x = Math.floorMod(x, period);
		y = Math.floorMod(y, period);
		int k = x * 374761393 + y * 668265263 + seed * 982451653;
		k = (k ^ (k >>> 13)) * 1274126177;
		k ^= k >>> 16;
		return (k & 0xFFFF) / 65535.0;
	}

	/** Bruit fractal tuilable (64 pixels), 4 octaves. */
	static double fbm(int x, int y, int seed) {
		double v = 0, amp = 0.5, tot = 0;
		for (int o = 0; o < 4; o++) {
			int cells = 4 << o;
			v += amp * vnoise(x * cells / 64.0, y * cells / 64.0, cells, seed + o * 31);
			tot += amp;
			amp *= 0.5;
		}
		return v / tot;
	}

	static void fxTextures(File root) throws Exception {
		File fx = new File(root, "fx/bomu");
		fx.mkdirs();
		int S = 64;
		// feu : clair et marbré (la couleur vient des sommets : blanc -> jaune -> orange -> rouge), veines plus sombres
		BufferedImage fire = new BufferedImage(S, S, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < S; y++) for (int x = 0; x < S; x++) {
			double n = fbm(x, y, 7);
			double vein = Math.abs(fbm(x, y, 19) - 0.5) * 2;
			double v = 0.62 + 0.38 * n - (vein < 0.12 ? 0.22 * (1 - vein / 0.12) : 0);
			int g = (int) Math.round(255 * Math.max(0, Math.min(1, v)));
			int al = (int) Math.round(255 * (0.8 + 0.2 * n));
			fire.setRGB(x, y, al << 24 | g << 16 | g << 8 | g);
		}
		ImageIO.write(fire, "png", new File(fx, "fire.png"));
		// fumée : grise, épaisse au centre des volutes, plus légère entre elles
		BufferedImage smoke = new BufferedImage(S, S, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < S; y++) for (int x = 0; x < S; x++) {
			double n = fbm(x, y, 41);
			int g = (int) Math.round(255 * (0.62 + 0.3 * n));
			int al = (int) Math.round(255 * Math.min(1, 0.45 + 0.75 * n));
			smoke.setRGB(x, y, al << 24 | g << 16 | g << 8 | g);
		}
		ImageIO.write(smoke, "png", new File(fx, "smoke.png"));
		// bouffée : tache ronde douce au bord irrégulier (éclair, halo, air du souffle)
		BufferedImage puff = new BufferedImage(S, S, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < S; y++) for (int x = 0; x < S; x++) {
			double dx = (x + 0.5 - 32) / 32, dy = (y + 0.5 - 32) / 32;
			double r = Math.sqrt(dx * dx + dy * dy) * (0.9 + 0.2 * fbm(x, y, 63));
			if (r >= 1) continue;
			int al = (int) Math.round(255 * Math.pow(1 - r, 1.6));
			puff.setRGB(x, y, al << 24 | 0xFFFFFF);
		}
		ImageIO.write(puff, "png", new File(fx, "puff.png"));
		// onde de choc : u autour de l'anneau, v de l'intérieur (0) vers l'extérieur (1) ; bord extérieur net et lumineux
		BufferedImage shock = new BufferedImage(S, S, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < S; y++) for (int x = 0; x < S; x++) {
			double v = (y + 0.5) / S;
			double edge = Math.exp(-Math.pow((v - 0.84) / 0.07, 2));
			double inner = 0.35 * Math.pow(v, 3);
			double n = 0.75 + 0.25 * fbm(x, y, 83);
			int al = (int) Math.round(255 * Math.min(1, (edge + inner) * n));
			shock.setRGB(x, y, al << 24 | 0xFFFFFF);
		}
		ImageIO.write(shock, "png", new File(fx, "shock.png"));
		// traînée d'étincelle : tête vive (u = 1), queue qui s'efface (u = 0), fine au centre (v = 0,5)
		BufferedImage streak = new BufferedImage(S, 16, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 16; y++) for (int x = 0; x < S; x++) {
			double u = (x + 0.5) / S, v = (y + 0.5) / 16 - 0.5;
			double al = Math.pow(u, 1.5) * Math.exp(-v * v / 0.03);
			streak.setRGB(x, y, (int) Math.round(255 * Math.min(1, al)) << 24 | 0xFFFFFF);
		}
		ImageIO.write(streak, "png", new File(fx, "streak.png"));
		// trace brûlée au sol : cœur noir, bord déchiqueté brun, fissures, cendres
		BufferedImage scorch = new BufferedImage(S, S, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < S; y++) for (int x = 0; x < S; x++) {
			double dx = (x + 0.5 - 32) / 32, dy = (y + 0.5 - 32) / 32;
			double th = Math.atan2(dy, dx);
			double edge = 0.78 + 0.16 * Math.sin(th * 7 + 1.1) * Math.sin(th * 3 - 0.4) + 0.1 * (fbm(x, y, 97) - 0.5);
			double r = Math.sqrt(dx * dx + dy * dy) / edge;
			if (r >= 1) continue;
			double crack = Math.abs(Math.sin(th * 9 + r * 4.0 + fbm(x, y, 101) * 3)) < 0.08 && r > 0.25 ? 1 : 0;
			double k = Math.pow(r, 2.2);
			int col = mix(0x0C0806, 0x3A2A1C, k);
			if (crack > 0) col = 0x050302;
			if (h(x, y, 64, 5) > 0.93 && r < 0.8) col = 0x6A625A;
			int al = (int) Math.round(255 * (0.92 - 0.6 * Math.pow(r, 4)) * Math.min(1, (1 - r) * 6));
			scorch.setRGB(x, y, al << 24 | col);
		}
		ImageIO.write(scorch, "png", new File(fx, "scorch.png"));
		// bouffées (feu et fumée, dessinées face caméra) : 4 variantes en chou-fleur dans un atlas 128x128, blanches, la
		// couleur vient des sommets ; bord grumeleux, grain à l'intérieur
		BufferedImage puffs = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
		for (int v = 0; v < 4; v++) {
			int ox = (v % 2) * 64, oy = (v / 2) * 64;
			double[][] lobes = new double[7][3];
			for (int i = 0; i < lobes.length; i++) {
				double a = h(i, v, 997, 21) * Math.PI * 2, d = i == 0 ? 0 : 0.28 + 0.12 * h(i, v, 997, 23);
				lobes[i] = new double[] {32 + Math.cos(a) * d * 32, 32 + Math.sin(a) * d * 32, (i == 0 ? 0.62 : 0.34 + 0.12 * h(i, v, 997, 25)) * 32};
			}
			for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) {
				double f = 0;
				for (double[] l : lobes) {
					double dx = x + 0.5 - l[0], dy = y + 0.5 - l[1];
					f = Math.max(f, 1 - Math.sqrt(dx * dx + dy * dy) / l[2]);
				}
				double n = fbm(x + v * 17, y + v * 29, 131 + v);
				double edge = f + 0.22 * (n - 0.5);
				if (edge <= 0) continue;
				double al = Math.min(1, edge / 0.35) * (0.72 + 0.28 * n);
				// fenêtre ronde : rien ne touche le bord de la case (sinon on verrait les arêtes du carré)
				double rr = Math.sqrt(Math.pow((x + 0.5 - 32) / 32, 2) + Math.pow((y + 0.5 - 32) / 32, 2));
				al *= Math.max(0, Math.min(1, (0.94 - rr) / 0.2));
				if (al <= 0) continue;
				int g = (int) Math.round(255 * (0.78 + 0.22 * n));
				puffs.setRGB(ox + x, oy + y, (int) Math.round(255 * al) << 24 | g << 16 | g << 8 | g);
			}
		}
		ImageIO.write(puffs, "png", new File(fx, "puffs.png"));
		// fissures incandescentes sur le corps (mêmes coordonnées que la peau 64x64 du joueur) : orange vif ; rouge (Haki)
		File ent = new File(root, "entity/bomu");
		ent.mkdirs();
		for (boolean haki : new boolean[] {false, true}) {
			BufferedImage cr = new BufferedImage(S, S, BufferedImage.TYPE_INT_ARGB);
			double[][] seeds = new double[46][2];
			for (int i = 0; i < seeds.length; i++) {
				seeds[i][0] = h(i, 3, 997, 11) * 64;
				seeds[i][1] = h(i, 9, 997, 13) * 64;
			}
			int core = haki ? 0xFF6070 : 0xFFF2B0, mid = haki ? 0xFF1030 : 0xFFA020, outer = haki ? 0x9A0010 : 0xFF5A00;
			for (int y = 0; y < S; y++) for (int x = 0; x < S; x++) {
				double d1 = 1e9, d2 = 1e9;
				for (double[] s : seeds) {
					double dx = Math.abs(x + 0.5 - s[0]), dy = Math.abs(y + 0.5 - s[1]);
					dx = Math.min(dx, 64 - dx);
					dy = Math.min(dy, 64 - dy);
					double d = Math.sqrt(dx * dx + dy * dy);
					if (d < d1) {
						d2 = d1;
						d1 = d;
					} else if (d < d2) {
						d2 = d;
					}
				}
				double e = d2 - d1;
				if (e < 0.9) {
					cr.setRGB(x, y, 0xFF000000 | (e < 0.45 ? core : mid));
				} else if (e < 2.2) {
					int al = (int) Math.round(200 * (1 - (e - 0.9) / 1.3));
					cr.setRGB(x, y, al << 24 | outer);
				}
			}
			ImageIO.write(cr, "png", new File(ent, haki ? "cracks_haki.png" : "cracks.png"));
		}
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
