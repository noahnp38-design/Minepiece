import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Area;
import java.awt.geom.CubicCurve2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;

/**
 * Ope Ope no Mi (Trafalgar Law) : textures dessinées entièrement ici, d'après les images officielles du wiki One Piece
 * (tools/ope/reference/ : fruit, ROOM, Takt, Counter Shock, Gamma Knife ; aucune image copiée).
 *  - textures/fx/ope/atlas.png (512 x 256) : effets translucides blancs (intensité dans l'alpha, teinte par la couleur des
 *    sommets) rendus par client/ope/OpeBatch : DISC, SPARK, RING, SOLID (paroi de la ROOM), BOLT (trait d'éclair),
 *    FRAME (face du cube de Shambles), BLADE (lame du Gamma Knife, manche à gauche), RAYS (gerbe), DUST.
 *  - textures/gui/fruit/ope_0..3.png (64 x 64) : médaillons à anneau doré comme les autres fruits, fond bleu de la ROOM :
 *    0 Shambles (cube de découpe et deux flèches qui s'échangent), 1 Takt (index levé, rochers qui flottent),
 *    2 Counter Shock (éclairs bleu-blanc), 3 Gamma Knife (lame verte et rayons).
 *  - tools/fruits/ope_ope_source.png (1024 x 1024, fond blanc) : le fruit d'après l'image officielle (cœur rouge rosé
 *    couvert de spirales sombres, tige verte enroulée) ; l'icône d'objet s'en déduit avec tools/MakeFruitIcon.java.
 *
 *   javac -encoding UTF-8 -d build/tools-ope tools/ope/MakeOpeArt.java
 *   java -Djava.awt.headless=true -cp build/tools-ope MakeOpeArt src/client/resources/assets/minepiece/textures tools/fruits/ope_ope_source.png [aperçu.png]
 *   java tools/MakeFruitIcon.java tools/fruits/ope_ope_source.png white src/client/resources/assets/minepiece/textures/item/ope_ope_no_mi.png 64
 *   java tools/AddOutline.java src/client/resources/assets/minepiece/textures/item/ope_ope_no_mi.png
 * (icône du fruit remplacée le 07/12/2026 par tools/ope/MakeOpeFruit.java, d'après l'image du joueur : ne plus
 *  relancer les deux lignes ci-dessus)
 */
public class MakeOpeArt {
	static final int BIG = 256, OUT = 64;
	static final int AW = 512, AH = 256;
	static final Color ROOM = new Color(0x9FE4FF), GREEN = new Color(0x86FFAE);
	static Random rng;

	public static void main(String[] a) throws Exception {
		File tex = new File(a[0]);
		BufferedImage atlas = atlas();
		new File(tex, "fx/ope").mkdirs();
		ImageIO.write(atlas, "png", new File(tex, "fx/ope/atlas.png"));
		BufferedImage[] outs = new BufferedImage[4];
		BufferedImage[] bigs = new BufferedImage[4];
		for (int i = 0; i < 4; i++) {
			rng = new Random(0x0BE0 + i * 37);
			BufferedImage big = new BufferedImage(BIG, BIG, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = big.createGraphics();
			hints(g);
			Shape disc = new Ellipse2D.Double(BIG / 2.0 - 112, BIG / 2.0 - 112, 224, 224);
			g.setClip(disc);
			background(g, i);
			switch (i) {
				case 0 -> shambles(g);
				case 1 -> takt(g);
				case 2 -> counterShock(g);
				default -> gammaKnife(g);
			}
			g.setClip(null);
			ring(g);
			g.dispose();
			bigs[i] = big;
			outs[i] = down(big, BIG / OUT);
			ImageIO.write(outs[i], "png", new File(tex, "gui/fruit/ope_" + i + ".png"));
		}
		BufferedImage fruit = fruit();
		File src = new File(a[1]);
		src.getParentFile().mkdirs();
		ImageIO.write(fruit, "png", src);
		if (a.length > 2) {
			BufferedImage prev = new BufferedImage(1300, 560, BufferedImage.TYPE_INT_ARGB);
			Graphics2D p = prev.createGraphics();
			p.setColor(new Color(40, 44, 52));
			p.fillRect(0, 0, prev.getWidth(), prev.getHeight());
			for (int y = 0; y < AH; y += 16) for (int x = 0; x < AW; x += 16) {
				p.setColor(((x + y) / 16) % 2 == 0 ? new Color(30, 34, 40) : new Color(58, 64, 74));
				p.fillRect(8 + x, 8 + y, 16, 16);
			}
			p.drawImage(atlas, 8, 8, null);
			p.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
			for (int i = 0; i < 4; i++) {
				p.drawImage(bigs[i], 530 + (i % 2) * 256, 8 + (i / 2) * 256, 248, 248, null);
				p.drawImage(outs[i], 8 + i * 130, 290, 120, 120, null);
				p.drawImage(outs[i], 8 + i * 130, 430, 18, 18, null);
			}
			p.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			p.drawImage(fruit, 1050, 8, 240, 240, null);
			p.dispose();
			ImageIO.write(prev, "png", new File(a[2]));
		}
		System.out.println("atlas fx/ope/atlas.png, icônes ope_0..3 et " + src + " écrits");
	}

	static void hints(Graphics2D g) {
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
	}

	static int q(double v) {
		return (int) Math.max(0, Math.min(255, Math.round(v)));
	}

	// ================================================================== atlas

	interface Field {
		/** Alpha (0..1) en (u, v) normalisés 0..1 de la zone. */
		double at(double u, double v);
	}

	static void region(BufferedImage img, int x0, int y0, int x1, int y1, Field f) {
		int ss = 3;
		for (int y = y0; y < y1; y++) {
			for (int x = x0; x < x1; x++) {
				double al = 0;
				for (int j = 0; j < ss; j++) for (int i = 0; i < ss; i++) {
					double u = (x - x0 + (i + 0.5) / ss) / (x1 - x0), v = (y - y0 + (j + 0.5) / ss) / (y1 - y0);
					al += Math.max(0, Math.min(1, f.at(u, v)));
				}
				al /= ss * ss;
				if (x == x0 || y == y0 || x == x1 - 1 || y == y1 - 1) al = 0;   // bord de zone toujours transparent
				img.setRGB(x, y, q(al * 255) << 24 | 0xFFFFFF);
			}
		}
	}

	static double sstep(double a, double b, double x) {
		double t = Math.max(0, Math.min(1, (x - a) / (b - a)));
		return t * t * (3 - 2 * t);
	}

	static BufferedImage atlas() {
		BufferedImage img = new BufferedImage(AW, AH, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < AH; y++) for (int x = 0; x < AW; x++) img.setRGB(x, y, 0x00FFFFFF);
		// DISC : lueur ronde douce
		region(img, 0, 0, 64, 64, (u, v) -> {
			double r = Math.hypot(u - 0.5, v - 0.5) * 2;
			return Math.pow(Math.max(0, 1 - r), 2.2);
		});
		// SPARK : étoile à 4 branches
		region(img, 64, 0, 128, 64, (u, v) -> {
			double x = Math.abs(u - 0.5) * 2, y = Math.abs(v - 0.5) * 2;
			double arms = Math.max(Math.exp(-y * y / 0.004) * (1 - x), Math.exp(-x * x / 0.004) * (1 - y));
			double core = Math.pow(Math.max(0, 1 - Math.hypot(x, y) * 1.6), 2);
			return arms + core;
		});
		// RING : anneau fin avec un halo
		region(img, 128, 0, 192, 64, (u, v) -> {
			double r = Math.hypot(u - 0.5, v - 0.5) * 2;
			double d = Math.abs(r - 0.84);
			return Math.exp(-d * d / 0.0012) + 0.35 * Math.exp(-d * d / 0.012);
		});
		// SOLID : blanc uni (paroi du dôme)
		region(img, 192, 0, 256, 64, (u, v) -> 1.0);
		// BOLT : trait lumineux (u le long, constant), cœur net et halo
		region(img, 256, 0, 512, 32, (u, v) -> {
			double d = Math.abs(v - 0.5) * 2;
			return Math.exp(-d * d / 0.05) * 0.85 + Math.exp(-d * d / 0.4) * 0.25;
		});
		// RAYS : gerbe de rayons inégaux autour d'un cœur
		Random rr = new Random(77);
		double[] len = new double[18];
		double[] wid = new double[18];
		for (int k = 0; k < len.length; k++) {
			len[k] = 0.55 + rr.nextDouble() * 0.45;
			wid[k] = 0.05 + rr.nextDouble() * 0.06;
		}
		region(img, 256, 32, 384, 160, (u, v) -> {
			double x = (u - 0.5) * 2, y = (v - 0.5) * 2;
			double r = Math.hypot(x, y), ang = Math.atan2(y, x);
			double best = 0;
			for (int k = 0; k < len.length; k++) {
				double a0 = k * Math.PI * 2 / len.length;
				double da = Math.abs(Math.atan2(Math.sin(ang - a0), Math.cos(ang - a0)));
				double w = wid[k] * (1 - r / len[k]);
				if (r < len[k] && w > 0) {
					best = Math.max(best, sstep(w, w * 0.3, da) * (1 - r / len[k]));
				}
			}
			double core = Math.pow(Math.max(0, 1 - r * 2.2), 1.5);
			return best + core;
		});
		// DUST : bouffée de poussière (bruit doux)
		Random rd = new Random(5);
		double[][] blobs = new double[14][];
		for (int k = 0; k < blobs.length; k++) {
			double a0 = rd.nextDouble() * Math.PI * 2, r0 = rd.nextDouble() * 0.28;
			blobs[k] = new double[] {0.5 + Math.cos(a0) * r0, 0.5 + Math.sin(a0) * r0, 0.12 + rd.nextDouble() * 0.12};
		}
		region(img, 384, 32, 480, 128, (u, v) -> {
			double s = 0;
			for (double[] b : blobs) {
				double d = Math.hypot(u - b[0], v - b[1]) / b[2];
				s += Math.max(0, 1 - d * d) * 0.45;
			}
			return Math.min(1, s) * sstep(0.5, 0.36, Math.hypot(u - 0.5, v - 0.5));
		});
		// FRAME : face du cube de Shambles (bord clair, intérieur à peine teinté, deux traits de découpe)
		region(img, 192, 64, 256, 128, (u, v) -> {
			double e = Math.min(Math.min(u, 1 - u), Math.min(v, 1 - v));
			double border = Math.exp(-e * e / 0.0018);
			double cut = Math.exp(-Math.pow(u - v, 2) / 0.0006) * 0.35;
			return border + 0.18 + cut;
		});
		// BLADE : lame d'énergie (manche à gauche, pointe à droite), cœur plus dense
		region(img, 0, 64, 192, 128, (u, v) -> {
			double half = u < 0.28 ? 0.2 + 0.25 * sstep(0, 0.28, u) : 0.45 * Math.pow(Math.max(0, 1 - (u - 0.28) / 0.72), 0.8);
			double d = Math.abs(v - 0.5) * 2 / Math.max(1e-3, half * 2);
			double body = sstep(1.0, 0.55, d);
			double core = Math.exp(-d * d / 0.08) * 0.6;
			return (body * 0.75 + core) * sstep(0, 0.05, u);
		});
		vortex(img, 0, 160, 512, 224);
		return img;
	}

	/**
	 * VORTEX : bande de l'anneau tourbillon qui se forme sous la paume de Law quand il charge la ROOM (référence : le GIF
	 * de l'anime envoyé par le joueur). u = le long de l'anneau (raccord sans couture sur toute la largeur), v = du bord
	 * intérieur (0) au bord extérieur (1). Corps gris très clair, reflet blanc au milieu, liseré gris plus sombre, bords
	 * déchirés en pointes qui traînent vers +u (l'anneau tourne vers -u : les pointes font des traînées de vitesse).
	 * Contrairement aux autres zones, celle-ci est en couleur (le moteur la teinte à peine, en bleu très pâle).
	 */
	static void vortex(BufferedImage img, int x0, int y0, int x1, int y1) {
		Random rv = new Random(2016);
		int ns = 44;
		double[] su = new double[ns], sl = new double[ns], sh = new double[ns];
		for (int k = 0; k < ns; k++) {
			su[k] = rv.nextDouble();
			sl[k] = 0.03 + rv.nextDouble() * 0.08;
			sh[k] = 0.06 + rv.nextDouble() * 0.15;
		}
		int nl = 26;
		double[] lu = new double[nl], ll = new double[nl], lv = new double[nl];
		for (int k = 0; k < nl; k++) {
			lu[k] = rv.nextDouble();
			ll[k] = 0.04 + rv.nextDouble() * 0.16;
			lv[k] = 0.35 + rv.nextDouble() * 0.3;
		}
		int w = x1 - x0, h = y1 - y0, ss = 3;
		for (int y = y0; y < y1; y++) {
			for (int x = x0; x < x1; x++) {
				double cov = 0, cr = 0, cg = 0, cb = 0;
				for (int j = 0; j < ss; j++) for (int i = 0; i < ss; i++) {
					double u = (x - x0 + (i + 0.5) / ss) / w, v = (y - y0 + (j + 0.5) / ss) / h;
					double tau = Math.PI * 2;
					double in = 0.32 + 0.035 * Math.sin(tau * 3 * u) + 0.025 * Math.sin(tau * 7 * u + 1.0);
					double out = 0.68 + 0.035 * Math.sin(tau * 4 * u + 2.0) + 0.025 * Math.sin(tau * 9 * u);
					for (int k = 0; k < ns; k++) {
						double d = u - su[k];
						d -= Math.floor(d);
						if (d < sl[k]) {
							// pointe : front court et raide, longue traînée qui s'affine (trait de vitesse)
							double f = d / sl[k], rise = 0.12;
							double ext = sh[k] * (f < rise ? sstep(0, rise, f) : Math.pow(1 - (f - rise) / (1 - rise), 1.8));
							if (k % 2 == 0) {
								out = Math.max(out, 0.68 + ext);
							} else {
								in = Math.min(in, 0.32 - ext);
							}
						}
					}
					if (v <= in || v >= out) {
						continue;
					}
					double across = (v - in) / (out - in);
					double edge = Math.min(v - in, out - v);
					// gris clair, plus blanc au milieu, liseré sombre au bord, ombre côté intérieur
					double shade = 0.80 + 0.17 * Math.exp(-Math.pow((across - 0.46) / 0.2, 2)) - 0.08 * Math.exp(-across / 0.18);
					for (int k = 0; k < nl; k++) {
						double d = u - lu[k];
						d -= Math.floor(d);
						if (d < ll[k] && Math.abs(v - lv[k]) < 0.016) {
							shade = Math.max(shade, 1.0 - 0.15 * d / ll[k]);   // traits de vitesse blancs
						}
					}
					if (edge < 0.022) {
						shade = Math.min(shade, 0.66);
					}
					cov += 1;
					cr += shade * 0.97;
					cg += shade * 0.99;
					cb += shade;
				}
				int a = q(cov / (ss * ss) * 255);
				int rgb = cov == 0 ? 0xFFFFFF : q(cr / cov * 255) << 16 | q(cg / cov * 255) << 8 | q(cb / cov * 255);
				img.setRGB(x, y, a << 24 | rgb);
			}
		}
	}

	// ================================================================== icônes

	static void background(Graphics2D g, int i) {
		Color[][] pal = {
				{new Color(0x3C86B0), new Color(0x123A58), new Color(0x061626)},   // Shambles : bleu de la ROOM
				{new Color(0x4C7FA8), new Color(0x1A3550), new Color(0x08121E)},   // Takt : bleu nuit (neige)
				{new Color(0x3A5FD0), new Color(0x14246A), new Color(0x060A24)},   // Counter Shock : bleu électrique
				{new Color(0x2E7A5A), new Color(0x0E3324), new Color(0x04120C)}};  // Gamma Knife : vert sombre
		g.setPaint(new RadialGradientPaint(new Point2D.Float(BIG * 0.5f, BIG * 0.45f), BIG * 0.6f, new float[] {0, 0.55f, 1}, pal[i]));
		g.fillRect(0, 0, BIG, BIG);
		// la paroi de la ROOM en arrière-plan : grand arc clair, comme une bulle
		g.setColor(new Color(220, 245, 255, 60));
		g.setStroke(new BasicStroke(5f));
		g.draw(new Arc2D.Double(BIG / 2.0 - 150, BIG * 0.55 - 120, 300, 300, 20, 140, Arc2D.OPEN));
		g.setColor(new Color(220, 245, 255, 25));
		g.setStroke(new BasicStroke(14f));
		g.draw(new Arc2D.Double(BIG / 2.0 - 150, BIG * 0.55 - 120, 300, 300, 20, 140, Arc2D.OPEN));
	}

	static void glowStroke(Graphics2D g, Shape s, float w, Color core, Color glow) {
		for (int k = 6; k >= 1; k--) {
			g.setColor(new Color(glow.getRed(), glow.getGreen(), glow.getBlue(), 26));
			g.setStroke(new BasicStroke(w + k * 4, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.draw(s);
		}
		g.setColor(core);
		g.setStroke(new BasicStroke(w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(s);
	}

	static void glowDot(Graphics2D g, double x, double y, double r, Color glow) {
		g.setPaint(new RadialGradientPaint(new Point2D.Double(x, y), (float) (r * 2.4), new float[] {0, 0.35f, 1},
				new Color[] {new Color(255, 255, 255, 255), new Color(glow.getRed(), glow.getGreen(), glow.getBlue(), 170),
						new Color(glow.getRed(), glow.getGreen(), glow.getBlue(), 0)}));
		g.fill(new Ellipse2D.Double(x - r * 2.4, y - r * 2.4, r * 4.8, r * 4.8));
	}

	/** Shambles : cube de découpe en perspective, deux flèches courbes qui s'échangent. */
	static void shambles(Graphics2D g) {
		double c = BIG / 2.0, s = 46, dx = 22, dy = -20;
		double[][] f = {{c - s - dx / 2, c - s - dy / 2 + 6}, {c + s - dx / 2, c - s - dy / 2 + 6}, {c + s - dx / 2, c + s - dy / 2 + 6}, {c - s - dx / 2, c + s - dy / 2 + 6}};
		Path2D back = new Path2D.Double();
		Path2D front = new Path2D.Double();
		for (int k = 0; k < 4; k++) {
			double bx = f[k][0] + dx, by = f[k][1] + dy;
			if (k == 0) {
				back.moveTo(bx, by);
				front.moveTo(f[k][0], f[k][1]);
			} else {
				back.lineTo(bx, by);
				front.lineTo(f[k][0], f[k][1]);
			}
		}
		back.closePath();
		front.closePath();
		g.setColor(new Color(160, 228, 255, 60));
		g.fill(front);
		Color core = new Color(0xF2FBFF);
		glowStroke(g, back, 3f, new Color(200, 238, 255, 200), ROOM);
		for (double[] p : f) {
			glowStroke(g, new Line2D.Double(p[0], p[1], p[0] + dx, p[1] + dy), 3f, new Color(200, 238, 255, 220), ROOM);
		}
		glowStroke(g, front, 5f, core, ROOM);
		// deux flèches qui tournent l'une vers l'autre (échange)
		Color arrow = new Color(0xFFFFFF);
		Path2D a1 = new Path2D.Double();
		a1.moveTo(c - 88, c + 40);
		a1.curveTo(c - 98, c - 50, c - 40, c - 92, c + 20, c - 90);
		Path2D a2 = new Path2D.Double();
		a2.moveTo(c + 88, c - 40);
		a2.curveTo(c + 98, c + 50, c + 40, c + 92, c - 20, c + 90);
		glowStroke(g, a1, 6f, arrow, ROOM);
		glowStroke(g, a2, 6f, arrow, ROOM);
		arrowHead(g, c + 20, c - 90, 0, arrow);
		arrowHead(g, c - 20, c + 90, Math.PI, arrow);
	}

	static void arrowHead(Graphics2D g, double x, double y, double ang, Color col) {
		Path2D h = new Path2D.Double();
		h.moveTo(22, 0);
		h.lineTo(-8, -15);
		h.lineTo(-2, 0);
		h.lineTo(-8, 15);
		h.closePath();
		AffineTransform t = new AffineTransform();
		t.translate(x, y);
		t.rotate(ang);
		Shape s = t.createTransformedShape(h);
		g.setColor(new Color(ROOM.getRed(), ROOM.getGreen(), ROOM.getBlue(), 90));
		g.setStroke(new BasicStroke(6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(s);
		g.setColor(col);
		g.fill(s);
	}

	/** Takt : main dont l'index se lève, rochers qui flottent au-dessus, traits qui montent. */
	static void takt(Graphics2D g) {
		double c = BIG / 2.0;
		// rochers qui flottent (gris bleuté, arêtes claires, halo bleu)
		double[][] rocks = {{c - 50, c - 58, 30}, {c + 34, c - 76, 24}, {c + 66, c - 18, 18}, {c - 78, c - 2, 15}};
		for (double[] r : rocks) {
			glowDot(g, r[0], r[1], r[2] * 0.55, ROOM);
			Path2D p = new Path2D.Double();
			int n = 7;
			for (int k = 0; k < n; k++) {
				double a0 = k * Math.PI * 2 / n + rng.nextDouble() * 0.3;
				double rad = r[2] * (0.75 + rng.nextDouble() * 0.3);
				double x = r[0] + Math.cos(a0) * rad, y = r[1] + Math.sin(a0) * rad * 0.8;
				if (k == 0) p.moveTo(x, y);
				else p.lineTo(x, y);
			}
			p.closePath();
			g.setPaint(new GradientPaint((float) (r[0] - r[2]), (float) (r[1] - r[2]), new Color(0xB8C6D2), (float) (r[0] + r[2]),
					(float) (r[1] + r[2]), new Color(0x4A5866)));
			g.fill(p);
			g.setColor(new Color(0x1E2830));
			g.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.draw(p);
			// traits qui montent sous le rocher
			for (int k = -1; k <= 1; k++) {
				g.setColor(new Color(200, 240, 255, 120));
				g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
				g.draw(new Line2D.Double(r[0] + k * r[2] * 0.45, r[1] + r[2] * 1.1, r[0] + k * r[2] * 0.45, r[1] + r[2] * 1.7));
			}
		}
		// main (silhouette claire) : poing fermé, index levé
		Area hand = new Area(new java.awt.geom.RoundRectangle2D.Double(c - 30, c + 34, 64, 58, 22, 22));
		hand.add(new Area(new java.awt.geom.RoundRectangle2D.Double(c - 4, c - 26, 20, 72, 18, 18)));   // index
		hand.add(new Area(new java.awt.geom.RoundRectangle2D.Double(c - 44, c + 44, 28, 20, 14, 14)));   // pouce
		hand.add(new Area(new java.awt.geom.RoundRectangle2D.Double(c - 14, c + 96, 40, 40, 10, 10)));   // poignet
		g.setColor(new Color(160, 228, 255, 70));
		g.setStroke(new BasicStroke(12f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(hand);
		g.setPaint(new GradientPaint((float) c - 30, (float) c, new Color(0xF4E2CC), (float) c + 30, (float) c + 120, new Color(0xB89A80)));
		g.fill(hand);
		g.setColor(new Color(0x2A1E18));
		g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(hand);
		// plis des doigts repliés
		for (int k = 0; k < 2; k++) {
			g.draw(new Line2D.Double(c + 14 + k * 0, c + 52 + k * 16, c + 32, c + 52 + k * 16));
		}
		glowDot(g, c + 6, c - 30, 6, ROOM);
	}

	/** Counter Shock : éclair bleu-blanc qui jaillit d'un point, ramifié dans toutes les directions. */
	static void counterShock(Graphics2D g) {
		double c = BIG / 2.0;
		glowDot(g, c, c + 6, 22, new Color(0x9CC8FF));
		Color core = new Color(0xF6FBFF), glow = new Color(0x6FB0FF);
		for (int k = 0; k < 7; k++) {
			double a0 = -Math.PI / 2 + (k - 3) * 0.75 + rng.nextDouble() * 0.2;
			double len = 70 + rng.nextDouble() * 40;
			Path2D p = new Path2D.Double();
			double x = c, y = c + 6;
			p.moveTo(x, y);
			int seg = 6;
			for (int s = 1; s <= seg; s++) {
				double t = s / (double) seg;
				double px = c + Math.cos(a0) * len * t, py = c + 6 + Math.sin(a0) * len * t;
				double off = (s < seg ? (rng.nextDouble() - 0.5) * 26 : 0);
				px += -Math.sin(a0) * off;
				py += Math.cos(a0) * off;
				p.lineTo(px, py);
				if (s == 3 && rng.nextBoolean()) {
					Path2D b = new Path2D.Double();
					b.moveTo(px, py);
					double ba = a0 + (rng.nextBoolean() ? 0.6 : -0.6);
					b.lineTo(px + Math.cos(ba) * 24, py + Math.sin(ba) * 24 + 6);
					b.lineTo(px + Math.cos(ba) * 40, py + Math.sin(ba) * 40);
					glowStroke(g, b, 2.5f, core, glow);
				}
			}
			glowStroke(g, p, 4.5f, core, glow);
		}
		// deux paumes stylisées en bas (le défibrillateur de Law)
		for (int s = -1; s <= 1; s += 2) {
			Area palm = new Area(new java.awt.geom.RoundRectangle2D.Double(c + s * 34 - 20, c + 50, 40, 46, 18, 18));
			g.setPaint(new GradientPaint((float) c, (float) c + 50, new Color(0xF4E2CC), (float) c, (float) c + 96, new Color(0xB89A80)));
			g.fill(palm);
			g.setColor(new Color(0x2A1E18));
			g.setStroke(new BasicStroke(3f));
			g.draw(palm);
		}
		glowDot(g, c, c + 50, 10, glow);
	}

	/** Gamma Knife : courte lame d'énergie vert pâle tenue par une main, gerbe de rayons verts à la pointe. */
	static void gammaKnife(Graphics2D g) {
		double c = BIG / 2.0;
		// rayons à la pointe
		double tx = c + 40, ty = c - 44;
		for (int k = 0; k < 16; k++) {
			double a0 = k * Math.PI * 2 / 16 + rng.nextDouble() * 0.2;
			double l = 30 + rng.nextDouble() * 40;
			glowStroke(g, new Line2D.Double(tx, ty, tx + Math.cos(a0) * l, ty + Math.sin(a0) * l), 2.5f, new Color(0xE8FFF0), GREEN);
		}
		glowDot(g, tx, ty, 16, GREEN);
		// lame : de la main (bas gauche) vers la pointe (haut droite)
		Path2D blade = new Path2D.Double();
		double bx = c - 46, by = c + 50;
		blade.moveTo(bx - 10, by - 12);
		blade.curveTo(bx + 20, by - 50, tx - 30, ty + 10, tx, ty);
		blade.curveTo(tx - 10, ty + 30, bx + 30, by - 10, bx + 10, by + 10);
		blade.closePath();
		for (int k = 6; k >= 1; k--) {
			g.setColor(new Color(GREEN.getRed(), GREEN.getGreen(), GREEN.getBlue(), 30));
			g.setStroke(new BasicStroke(k * 5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.draw(blade);
		}
		g.setPaint(new GradientPaint((float) bx, (float) by, new Color(0x9CFFC0), (float) tx, (float) ty, new Color(0xF4FFF8)));
		g.fill(blade);
		// main qui tient la lame
		Area hand = new Area(new java.awt.geom.RoundRectangle2D.Double(bx - 34, by - 6, 50, 44, 18, 18));
		hand.add(new Area(new java.awt.geom.RoundRectangle2D.Double(bx - 30, by + 30, 30, 40, 10, 10)));
		g.setPaint(new GradientPaint((float) bx - 30, (float) by, new Color(0xF4E2CC), (float) bx + 10, (float) by + 60, new Color(0xB89A80)));
		g.fill(hand);
		g.setColor(new Color(0x2A1E18));
		g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(hand);
	}

	static void ring(Graphics2D g) {
		double c = BIG / 2.0;
		Area band = new Area(new Ellipse2D.Double(c - 124, c - 124, 248, 248));
		band.subtract(new Area(new Ellipse2D.Double(c - 111, c - 111, 222, 222)));
		g.setColor(new Color(0x3A2200));
		g.fill(band);
		Area gold = new Area(new Ellipse2D.Double(c - 121.5, c - 121.5, 243, 243));
		gold.subtract(new Area(new Ellipse2D.Double(c - 113.5, c - 113.5, 227, 227)));
		g.setPaint(new GradientPaint(30, 20, new Color(0xFFF0A0), 220, 236, new Color(0xA86A06)));
		g.fill(gold);
		Area mid = new Area(new Ellipse2D.Double(c - 119, c - 119, 238, 238));
		mid.subtract(new Area(new Ellipse2D.Double(c - 116, c - 116, 232, 232)));
		g.setPaint(new GradientPaint(40, 30, new Color(0xFFD84A), 210, 226, new Color(0xD08A10)));
		g.fill(mid);
		g.setColor(new Color(255, 250, 220, 200));
		g.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(new Arc2D.Double(c - 118, c - 118, 236, 236, 110, 50, Arc2D.OPEN));
		g.draw(new Arc2D.Double(c - 118, c - 118, 236, 236, 300, 18, Arc2D.OPEN));
	}

	/** Réduction (moyenne pondérée par l'alpha). */
	static BufferedImage down(BufferedImage big, int f) {
		int ow = big.getWidth() / f, oh = big.getHeight() / f;
		BufferedImage out = new BufferedImage(ow, oh, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < oh; y++) {
			for (int x = 0; x < ow; x++) {
				double r = 0, gg = 0, b = 0, al = 0;
				for (int j = 0; j < f; j++) {
					for (int i = 0; i < f; i++) {
						int c = big.getRGB(x * f + i, y * f + j);
						double a = (c >>> 24) / 255.0;
						r += (c >> 16 & 255) * a;
						gg += (c >> 8 & 255) * a;
						b += (c & 255) * a;
						al += a;
					}
				}
				if (al <= 0.02) continue;
				int A = (int) Math.round(al / (f * f) * 255);
				out.setRGB(x, y, A << 24 | q(r / al) << 16 | q(gg / al) << 8 | q(b / al));
			}
		}
		return out;
	}

	// ================================================================== fruit

	/**
	 * Le fruit d'après l'image officielle (Ope_Ope_no_Mi_Infobox) : gros cœur rouge rosé, plus clair en haut à gauche,
	 * couvert de spirales sombres serrées, contour sombre ; tige verte qui monte du creux du cœur et s'enroule en spirale.
	 * Fond blanc (MakeFruitIcon le détoure).
	 */
	static BufferedImage fruit() {
		int S = 1024;
		BufferedImage img = new BufferedImage(S, S, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		hints(g);
		g.setColor(Color.WHITE);
		g.fillRect(0, 0, S, S);
		// cœur : deux lobes et une pointe arrondie
		Path2D heart = new Path2D.Double();
		double cx = S / 2.0, top = 330, bottom = 930, w = 400;
		heart.moveTo(cx, top + 40);
		heart.curveTo(cx - 40, top - 70, cx - w - 20, top - 90, cx - w + 10, top + 140);
		heart.curveTo(cx - w + 30, top + 320, cx - 160, bottom - 160, cx, bottom);
		heart.curveTo(cx + 160, bottom - 160, cx + w - 30, top + 320, cx + w - 10, top + 140);
		heart.curveTo(cx + w + 20, top - 90, cx + 40, top - 70, cx, top + 40);
		heart.closePath();
		// tige : du creux du cœur, monte et s'enroule (dessinée avant le cœur : son pied est caché)
		Path2D stem = new Path2D.Double();
		stem.moveTo(cx + 4, top + 60);
		stem.curveTo(cx - 6, top - 40, cx - 10, top - 120, cx + 10, top - 170);
		stem.curveTo(cx + 40, top - 240, cx + 160, top - 250, cx + 190, top - 190);
		stem.curveTo(cx + 215, top - 140, cx + 160, top - 100, cx + 120, top - 130);
		stem.curveTo(cx + 90, top - 155, cx + 110, top - 190, cx + 140, top - 180);
		Path2D stem2 = new Path2D.Double();   // petit rameau qui part à gauche
		stem2.moveTo(cx + 2, top - 150);
		stem2.curveTo(cx - 60, top - 210, cx - 170, top - 200, cx - 200, top - 150);
		g.setColor(new Color(0x10301E));
		g.setStroke(new BasicStroke(58f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(stem);
		g.draw(stem2);
		g.setColor(new Color(0x3E9E72));
		g.setStroke(new BasicStroke(36f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(stem);
		g.draw(stem2);
		g.setColor(new Color(0x7CCB9E));
		g.setStroke(new BasicStroke(10f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(stem);
		// corps du cœur
		g.setPaint(new RadialGradientPaint(new Point2D.Double(cx - 140, top + 120), 720, new float[] {0, 0.5f, 1},
				new Color[] {new Color(0xEE6E84), new Color(0xD44860), new Color(0x9A2438)}));
		g.fill(heart);
		// spirales sombres (motif des fruits du démon), serrées sur toute la surface
		Shape oldClip = g.getClip();
		g.setClip(heart);
		Random rs = new Random(1611);
		g.setColor(new Color(0x6E1426));
		g.setStroke(new BasicStroke(9f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		for (int row = 0; row < 8; row++) {
			for (int col = 0; col < 9; col++) {
				double x = cx - w + 20 + col * 96 + (row % 2) * 48 + rs.nextDouble() * 16;
				double y = top - 60 + row * 96 + rs.nextDouble() * 16;
				spiral(g, x, y, 34 + rs.nextDouble() * 10, rs.nextBoolean());
			}
		}
		// reflet doux en haut à gauche
		g.setPaint(new RadialGradientPaint(new Point2D.Double(cx - 210, top + 60), 200, new float[] {0, 1},
				new Color[] {new Color(255, 230, 236, 120), new Color(255, 230, 236, 0)}));
		g.fill(new Ellipse2D.Double(cx - 410, top - 140, 400, 400));
		g.setClip(oldClip);
		g.setColor(new Color(0x3A0A14));
		g.setStroke(new BasicStroke(16f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(heart);
		g.dispose();
		return img;
	}

	/** Spirale (environ deux tours) centrée en (x, y). */
	static void spiral(Graphics2D g, double x, double y, double r, boolean cw) {
		Path2D p = new Path2D.Double();
		int n = 60;
		for (int k = 0; k <= n; k++) {
			double t = k / (double) n;
			double a0 = t * Math.PI * 4.0 * (cw ? 1 : -1);
			double rad = r * t;
			double px = x + Math.cos(a0) * rad, py = y + Math.sin(a0) * rad;
			if (k == 0) p.moveTo(px, py);
			else p.lineTo(px, py);
		}
		g.draw(p);
	}
}
