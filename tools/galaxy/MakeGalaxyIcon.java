import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.MultipleGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Galaxy Style (Garp) : icône de l'attaque Galaxy Impact (touche V), gui/fruit/galaxy_3.png, 64 x 64, dessinée
 * entièrement ici (aucune image copiée). Les logos W X C (galaxy_0..2) viennent de tools/blender/make_galaxy_style.py,
 * qui ne touche pas à galaxy_3.
 *  Médaillon rond à anneau doré, comme les autres icônes du mod (même anneau que tools/magu/MakeMaguIcons.java) :
 *   ciel de nuit étoilé ; en haut, une silhouette Minecraft anonyme (noire, en blocs, sans visage) plonge tête en bas,
 *   bras tendu, poing noir dirigé vers le sol ; autour du poing, éclairs de Haki des rois (cœur noir, bord rouge vif,
 *   halo rouge sombre) ; en dessous, une onde de choc géante en dôme, blanche et dorée, en partie transparente ; au sol,
 *   un terrain fracturé (fissures sombres) et des fragments cubiques soulevés.
 *  Dessin en 256 x 256 (anticrénelage), réduit en 64 x 64 par moyenne de zones 4 x 4 (alpha prémultiplié).
 *  Aperçu : l'icône en 64 px agrandie x4 et en 16 px agrandie x8 (taille du HUD), à côté de gomu_jet_3 et magu_3.
 *
 *   java tools/galaxy/MakeGalaxyIcon.java [dossier textures] [aperçu.png] [dessin 256 px.png]
 *   (depuis la racine du projet ; par défaut src/client/resources/assets/minepiece/textures et
 *    tools/galaxy/out/galaxy_impact_icon_preview.png ; le 3e argument, facultatif, écrit le dessin avant réduction)
 */
public class MakeGalaxyIcon {
	static final int BIG = 256, OUT = 64;
	static final Color WHITE_HOT = new Color(0xFFFDE5), GOLD = new Color(0xFFD34D), ORANGE = new Color(0xFF8500),
			ORANGE_DK = new Color(0xB84B00), RED = new Color(0xFF142D), RED_LT = new Color(0xFF5151), RED_DK = new Color(0x650009),
			INK = new Color(0x050306);
	/** Sol : ligne d'horizon, centre et rayons du dôme. */
	static final double GX = 128, GY = 202, RX = 114, RY = 72;
	/** Centre du poing (juste au-dessus du sommet du dôme). */
	static final double FX = 118, FY = 122, U = 2.45;
	static Random rng;

	public static void main(String[] a) throws Exception {
		File tex = new File(a.length > 0 ? a[0] : "src/client/resources/assets/minepiece/textures");
		File prevFile = new File(a.length > 1 ? a[1] : "tools/galaxy/out/galaxy_impact_icon_preview.png");
		rng = new Random(0x6A1A);
		BufferedImage big = new BufferedImage(BIG, BIG, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = big.createGraphics();
		hints(g);
		Shape disc = new Ellipse2D.Double(BIG / 2.0 - 112, BIG / 2.0 - 112, 224, 224);
		g.setClip(disc);
		sky(g);
		ground(g);
		dome(g);
		fragments(g);
		diver(g);
		g.setClip(null);
		ring(g);
		g.dispose();
		BufferedImage icon = down(big, BIG / OUT);
		File out = new File(tex, "gui/fruit/galaxy_3.png");
		ImageIO.write(icon, "png", out);
		if (a.length > 2) ImageIO.write(big, "png", new File(a[2]));   // dessin 256 px avant réduction (mise au point)
		preview(icon, new File(tex, "gui/fruit/gomu_jet_3.png"), new File(tex, "gui/fruit/magu_3.png"), prevFile);
		System.out.println("icône écrite : " + out.getPath() + " ; aperçu : " + prevFile.getPath());
	}

	static void hints(Graphics2D g) {
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		g.setRenderingHint(RenderingHints.KEY_COLOR_RENDERING, RenderingHints.VALUE_COLOR_RENDER_QUALITY);
	}

	static Color alpha(Color c, int a) {
		return new Color(c.getRed(), c.getGreen(), c.getBlue(), a);
	}

	static Shape intersect(Shape a, Shape b) {
		Area r = new Area(a);
		r.intersect(new Area(b));
		return r;
	}

	static BasicStroke stroke(double w) {
		return new BasicStroke((float) w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
	}

	// ------------------------------------------------------------------ ciel

	/** Ciel de nuit : indigo un peu plus clair derrière la silhouette (pour qu'elle se détache), presque noir au bord ; étoiles. */
	static void sky(Graphics2D g) {
		g.setPaint(new RadialGradientPaint(new Point2D.Double(128, 74), 150f, new float[] {0f, 0.42f, 1f},
				new Color[] {new Color(0x232A62), new Color(0x11153C), new Color(0x05060F)}));
		g.fillRect(0, 0, BIG, BIG);
		// étoiles : points fins, quelques étincelles à quatre branches (lisibles une fois réduites)
		for (int k = 0; k < 22; k++) {
			double x = 22 + rng.nextDouble() * 212, y = 18 + rng.nextDouble() * 110;
			if (Math.hypot(x - 128, (y - 74) * 0.8) < 50) continue;   // pas derrière la silhouette
			double r = 1.2 + rng.nextDouble() * 1.6;
			g.setColor(new Color(0xE6, 0xEC, 0xFF, 150 + rng.nextInt(100)));
			g.fill(new Ellipse2D.Double(x - r, y - r, 2 * r, 2 * r));
		}
		double[][] sparkles = {{58, 52, 7}, {196, 40, 6}, {212, 96, 5}, {40, 104, 5}, {172, 76, 4}};
		for (double[] s : sparkles) sparkle(g, s[0], s[1], s[2]);
	}

	static void sparkle(Graphics2D g, double x, double y, double r) {
		g.setColor(new Color(0xC8, 0xD4, 0xFF, 70));
		g.fill(new Ellipse2D.Double(x - r * 0.9, y - r * 0.9, r * 1.8, r * 1.8));
		Path2D p = new Path2D.Double();
		double w = r * 0.22;
		p.moveTo(x, y - r);
		p.lineTo(x + w, y - w);
		p.lineTo(x + r, y);
		p.lineTo(x + w, y + w);
		p.lineTo(x, y + r);
		p.lineTo(x - w, y + w);
		p.lineTo(x - r, y);
		p.lineTo(x - w, y - w);
		p.closePath();
		g.setColor(new Color(0xF4F6FF));
		g.fill(p);
	}

	// ------------------------------------------------------------------ sol

	/** Terrain sombre éclairé par l'impact (lumière chaude au point zéro), fissures sombres qui rayonnent. */
	static void ground(Graphics2D g) {
		Path2D land = new Path2D.Double();
		land.moveTo(0, BIG);
		land.lineTo(0, GY + 2);
		for (int x = 0; x <= BIG; x += 8) land.lineTo(x, GY + Math.sin(x * 0.09) * 1.5 + rng.nextDouble() * 2);
		land.lineTo(BIG, BIG);
		land.closePath();
		AffineTransform gt = new AffineTransform();
		gt.translate(GX, GY);
		gt.scale(130, 56);
		g.setPaint(new RadialGradientPaint(new Point2D.Double(0, 0), 1f, new Point2D.Double(0, 0), new float[] {0f, 0.22f, 0.5f, 1f},
				new Color[] {new Color(0xFFB45A), new Color(0xC06A2A), new Color(0x6A361A), new Color(0x22120C)},
				MultipleGradientPaint.CycleMethod.NO_CYCLE, MultipleGradientPaint.ColorSpaceType.SRGB, gt));
		g.fill(land);
		Shape clip = g.getClip();
		g.setClip(intersect(clip, land));
		// fissures : rayonnent du point zéro, aplaties par la perspective, larges près du centre
		double[] angs = {0.06, 0.32, 0.62, 0.95, 1.32, 1.62, 1.95, 2.3, 2.62, 3.05};
		for (double an : angs) {
			double len = 90 + rng.nextDouble() * 60;
			crack(g, GX + Math.cos(an) * 30, GY + 4 + Math.sin(an) * 8, an, len, 6.5);
		}
		g.setClip(clip);
	}

	/** Fissure sombre en ligne brisée qui s'amincit, avec une ou deux branches ; lèvre éclairée côté impact. */
	static void crack(Graphics2D g, double x, double y, double ang, double len, double w) {
		int seg = 6;
		double cx = x, cy = y;
		for (int s = 0; s < seg; s++) {
			double a = ang + (rng.nextDouble() - 0.5) * 0.7;
			double step = len / seg;
			double nx = cx + Math.cos(a) * step, ny = cy + Math.sin(a) * step * 0.42 + step * 0.1 * Math.sin(ang);
			double ww = w * (1 - s / (double) seg * 0.8);
			g.setColor(new Color(0xFF, 0xC0, 0x60, 90));
			g.setStroke(stroke(ww + 2.5));
			g.draw(new Line2D.Double(cx, cy - 1.5, nx, ny - 1.5));
			g.setColor(new Color(0x080403));
			g.setStroke(stroke(ww));
			g.draw(new Line2D.Double(cx, cy, nx, ny));
			if (s == 2 || (s == 4 && rng.nextBoolean())) {
				double ba = a + (rng.nextBoolean() ? 0.6 : -0.6);
				double bx = nx + Math.cos(ba) * step * 1.3, by = ny + Math.sin(ba) * step * 0.55;
				g.setStroke(stroke(ww * 0.55));
				g.draw(new Line2D.Double(nx, ny, bx, by));
			}
			cx = nx;
			cy = ny;
		}
	}

	// ------------------------------------------------------------------ dôme

	/** Onde de choc en dôme : halo, corps translucide (blanc au point zéro, or puis orange), front lumineux, ondes internes, éclair au sol. */
	static void dome(Graphics2D g) {
		Area dome = new Area(new Ellipse2D.Double(GX - RX, GY - RY, 2 * RX, 2 * RY));
		dome.intersect(new Area(new Rectangle2D.Double(0, 0, BIG, GY + 1)));
		glow(g, dome, 30, ORANGE, 0.75f);
		AffineTransform gt = new AffineTransform();
		gt.translate(GX, GY);
		gt.scale(RX, RY);
		g.setPaint(new RadialGradientPaint(new Point2D.Double(0, 0), 1f, new Point2D.Double(0, 0),
				new float[] {0f, 0.22f, 0.45f, 0.68f, 0.83f, 0.93f, 1f},
				new Color[] {alpha(WHITE_HOT, 250), alpha(new Color(0xFFF0A8), 230), alpha(GOLD, 165), alpha(new Color(0xFFA020), 100),
						alpha(ORANGE_DK, 82), alpha(GOLD, 225), alpha(WHITE_HOT, 255)},
				MultipleGradientPaint.CycleMethod.NO_CYCLE, MultipleGradientPaint.ColorSpaceType.SRGB, gt));
		g.fill(dome);
		Shape clip = g.getClip();
		g.setClip(intersect(clip, dome));
		// ondes internes : arcs dorés concentriques
		for (double k : new double[] {0.5, 0.72}) {
			g.setColor(alpha(new Color(0xFFE88A), 165));
			g.setStroke(stroke(3.2));
			g.draw(new Arc2D.Double(GX - RX * k, GY - RY * k, 2 * RX * k, 2 * RY * k, 0, 180, Arc2D.OPEN));
		}
		g.setClip(clip);
		// front de l'onde : liseré blanc brillant, avec sa lueur
		Shape front = new Arc2D.Double(GX - RX + 1.5, GY - RY + 1.5, 2 * RX - 3, 2 * RY - 3, 0, 180, Arc2D.OPEN);
		glow(g, stroke(5).createStrokedShape(front), 10, WHITE_HOT, 0.7f);
		g.setColor(alpha(WHITE_HOT, 255));
		g.setStroke(stroke(4.4));
		g.draw(front);
		// éclair au point zéro, qui déborde sur le sol
		Shape flash = new Ellipse2D.Double(GX - 50, GY - 12, 100, 24);
		glow(g, flash, 18, WHITE_HOT, 0.9f);
		AffineTransform ft = new AffineTransform();
		ft.translate(GX, GY);
		ft.scale(50, 12);
		g.setPaint(new RadialGradientPaint(new Point2D.Double(0, 0), 1f, new Point2D.Double(0, 0), new float[] {0f, 0.5f, 1f},
				new Color[] {alpha(WHITE_HOT, 255), alpha(GOLD, 160), alpha(ORANGE, 0)},
				MultipleGradientPaint.CycleMethod.NO_CYCLE, MultipleGradientPaint.ColorSpaceType.SRGB, ft));
		g.fill(flash);
	}

	// ------------------------------------------------------------------ fragments

	/** Fragments cubiques soulevés par l'onde (blocs de roche, face du dessus éclairée). */
	static void fragments(Graphics2D g) {
		double[][] cubes = {{52, 184, 15, 0.25}, {205, 176, 13, -0.35}, {90, 225, 11, 0.4}, {170, 229, 12, -0.2}};
		for (double[] c : cubes) cube(g, c[0], c[1], c[2], c[3]);
	}

	static void cube(Graphics2D g, double x, double y, double s, double rot) {
		AffineTransform t = new AffineTransform();
		t.translate(x, y);
		t.rotate(rot);
		double h = s * 0.5;
		Path2D top = new Path2D.Double();
		top.moveTo(0, -s);
		top.lineTo(s, -h);
		top.lineTo(0, 0);
		top.lineTo(-s, -h);
		top.closePath();
		Path2D left = new Path2D.Double();
		left.moveTo(-s, -h);
		left.lineTo(0, 0);
		left.lineTo(0, s);
		left.lineTo(-s, h);
		left.closePath();
		Path2D right = new Path2D.Double();
		right.moveTo(s, -h);
		right.lineTo(0, 0);
		right.lineTo(0, s);
		right.lineTo(s, h);
		right.closePath();
		Area all = new Area(top);
		all.add(new Area(left));
		all.add(new Area(right));
		all.transform(t);
		g.setColor(new Color(0x0A0504));
		g.setStroke(stroke(3.5));
		g.draw(all);
		g.setColor(new Color(0xF2A24A));
		g.fill(t.createTransformedShape(top));
		g.setColor(new Color(0x6A3618));
		g.fill(t.createTransformedShape(left));
		g.setColor(new Color(0x2A140A));
		g.fill(t.createTransformedShape(right));
	}

	// ------------------------------------------------------------------ silhouette et poing

	/**
	 * Silhouette Minecraft anonyme vue de face (blocs : tête 8 x 8, corps 8 x 12, bras et jambes 4 x 12). (x, y) : pieds,
	 * u : un pixel du modèle, angles des membres (radians, 0 = pendant le long du corps ; R = côté +x du corps),
	 * lean : rotation du corps.
	 */
	static Area figure(double x, double y, double u, double armR, double armL, double legR, double legL, double lean) {
		Area a = new Area();
		a.add(new Area(new Rectangle2D.Double(-4 * u, -24 * u, 8 * u, 12 * u)));
		a.add(new Area(new Rectangle2D.Double(-4 * u, -32 * u, 8 * u, 8 * u)));
		a.add(limb(-2 * u, -12 * u, 4 * u, 12 * u, legL));
		a.add(limb(2 * u, -12 * u, 4 * u, 12 * u, legR));
		a.add(limb(-6 * u, -24 * u, 4 * u, 12 * u, armL));
		a.add(limb(6 * u, -24 * u, 4 * u, 12 * u, armR));
		AffineTransform base = new AffineTransform();
		base.translate(x, y);
		base.rotate(lean);
		a.transform(base);
		return a;
	}

	/** Membre de largeur w et de longueur l, pivot (px, py) en haut au centre, tourné de ang. */
	static Area limb(double px, double py, double w, double l, double ang) {
		Area r = new Area(new Rectangle2D.Double(px - w / 2, py, w, l));
		r.transform(AffineTransform.getRotateInstance(ang, px, py));
		return r;
	}

	/** Angle de membre (repère du corps) pour que le membre pointe vers la direction (dx, dy) du dessin. */
	static double aim(double dx, double dy, double lean) {
		return Math.atan2(-dx, dy) - lean;
	}

	/**
	 * Silhouette qui plonge tête en bas : jambes ouvertes en V vers le ciel, un bras jeté sur le côté, l'autre tendu vers
	 * le sol ; poing noir (bloc plus gros que le bras) entouré d'éclairs de Haki des rois. Corps presque à l'envers : le
	 * côté droit du corps (+x) se retrouve à gauche du dessin.
	 */
	static void diver(Graphics2D g) {
		double u = U, lean = Math.PI - 0.3;
		double[] dArm = {-0.16, 1};                 // bras tendu vers le sol (à gauche de la tête)
		double armR = aim(dArm[0], dArm[1], lean);
		double armL = aim(0.95, -0.35, lean);       // bras jeté vers la droite
		double legR = aim(-0.5, -1, lean), legL = aim(0.4, -1, lean);
		// centre du poing dans le repère des pieds : épaule (6u, -24u), bout du bras à 12.5u
		AffineTransform body = new AffineTransform();
		body.rotate(lean);
		body.rotate(armR, 6 * u, -24 * u);
		Point2D.Double fist0 = new Point2D.Double();
		body.transform(new Point2D.Double(6 * u, -24 * u + 12.5 * u), fist0);
		double fx = FX, fy = FY;
		Area fig = figure(fx - fist0.x, fy - fist0.y, u, armR, armL, legR, legL, lean);
		AffineTransform ft = new AffineTransform();
		ft.translate(fx, fy);
		ft.rotate(Math.atan2(dArm[1], dArm[0]) - Math.PI / 2);   // le poing suit l'axe du bras
		Area fist = new Area(new Rectangle2D.Double(-3.5 * u, -3.5 * u, 7 * u, 7 * u));
		fist.transform(ft);
		Area all = new Area(fig);
		all.add(fist);
		// ordre : boule de Haki rouge sombre, halo des éclairs, aura rouge et corps noir, éclairs, poing par-dessus
		List<Shape> bolts = bolts(fx, fy, u);
		g.setPaint(new RadialGradientPaint(new Point2D.Double(fx, fy + 4), 28f, new float[] {0f, 0.5f, 1f},
				new Color[] {alpha(RED_DK, 210), alpha(RED_DK, 140), alpha(RED_DK, 0)}));
		g.fill(new Ellipse2D.Double(fx - 28, fy + 4 - 28, 56, 56));
		Area halo = new Area();
		for (Shape s : bolts) halo.add(new Area(stroke(8).createStrokedShape(s)));
		glow(g, halo, 14, RED_DK, 0.9f);
		// éclat rouge vif derrière le poing : le poing noir s'y découpe (point focal, lisible même en 16 px)
		glow(g, new Ellipse2D.Double(fx - 13, fy - 11, 26, 26), 16, RED, 1.0f);
		glow(g, new Ellipse2D.Double(fx - 7, fy - 5, 14, 14), 8, new Color(0xFF8A80), 0.9f);
		glow(g, all, 14, RED, 0.85f);
		g.setColor(RED_LT);
		g.setStroke(stroke(3.4));
		g.draw(all);
		g.setColor(INK);
		g.fill(all);
		// jointure tête / corps : fine ligne rouge sombre, pour que la tête carrée se lise
		AffineTransform bt = new AffineTransform();
		bt.translate(fx - fist0.x, fy - fist0.y);
		bt.rotate(lean);
		g.setColor(new Color(0x3A0610));
		g.setStroke(new BasicStroke(2.6f));
		g.draw(bt.createTransformedShape(new Line2D.Double(-4 * u, -24 * u, 4 * u, -24 * u)));
		drawBolts(g, bolts);
		g.setColor(RED_LT);
		g.setStroke(stroke(3.2));
		g.draw(fist);
		g.setColor(INK);
		g.fill(fist);
		Point2D.Double h0 = new Point2D.Double(), h1 = new Point2D.Double();
		ft.transform(new Point2D.Double(-2 * u, -1.9 * u), h0);
		ft.transform(new Point2D.Double(1.6 * u, -1.9 * u), h1);
		g.setColor(new Color(0x5A3446));
		g.setStroke(stroke(2.4));
		g.draw(new Line2D.Double(h0, h1));
	}

	/**
	 * Éclairs de Haki des rois autour du poing, sur les côtés et vers le bas (jamais sur la tête) : rubans en zigzag à
	 * angles vifs (forme d'éclair classique), larges au poing, pointus au bout ; une fourche sur les deux grands.
	 */
	static List<Shape> bolts(double x, double y, double u) {
		List<Shape> out = new ArrayList<>();
		// {angle, longueur, fourche, sens du zigzag, largeur}
		double[][] spec = {{Math.PI + 0.14, 86, 1, 1, 8.5}, {0.14, 82, 1, -1, 8.5}, {0.98, 44, 0, 1, 6.5}, {Math.PI - 0.42, 42, 0, -1, 6.5},
				{Math.PI + 0.98, 28, 0, 1, 5.5}};
		for (double[] s : spec) {
			double ang = s[0], len = s[1], side = s[3];
			double[] p = zig(x + Math.cos(ang) * 3 * u, y + Math.sin(ang) * 3 * u, ang, len, side);
			out.add(ribbon(p, s[4]));
			if (s[2] > 0) out.add(ribbon(zig(p[6], p[7], ang + side * 0.75, len * 0.36, -side), 4.5));
		}
		return out;
	}

	/** Ligne brisée d'éclair : avance, cassure en arrière, avance (forme en Z), petits écarts aléatoires. */
	static double[] zig(double x, double y, double ang, double len, double side) {
		double[] t = len > 60 ? new double[] {0, 0.2, 0.31, 0.56, 0.66, 0.88, 1} : new double[] {0, 0.3, 0.45, 0.78, 1};
		double[] o = len > 60 ? new double[] {0, 0.1, -0.05, 0.07, -0.04, 0.04, 0} : new double[] {0, 0.15, -0.07, 0.09, -0.02};
		double cx = Math.cos(ang), cy = Math.sin(ang), nx = -cy, ny = cx;
		double[] p = new double[t.length * 2];
		for (int i = 0; i < t.length; i++) {
			double tt = t[i] + (i > 0 ? (rng.nextDouble() - 0.5) * 0.05 : 0), oo = (o[i] + (i > 0 ? (rng.nextDouble() - 0.5) * 0.04 : 0)) * side;
			p[2 * i] = x + cx * tt * len + nx * oo * len;
			p[2 * i + 1] = y + cy * tt * len + ny * oo * len;
		}
		return p;
	}

	/** Ruban le long d'une ligne brisée : largeur w0 au départ, pointe au bout, coins vifs (décalage sur la bissectrice). */
	static Path2D ribbon(double[] p, double w0) {
		int n = p.length / 2;
		double[] lx = new double[n], ly = new double[n], rx = new double[n], ry = new double[n];
		for (int i = 0; i < n; i++) {
			double ax, ay, bx, by;
			if (i > 0) {
				ax = p[2 * i] - p[2 * i - 2];
				ay = p[2 * i + 1] - p[2 * i - 1];
			} else {
				ax = p[2] - p[0];
				ay = p[3] - p[1];
			}
			if (i < n - 1) {
				bx = p[2 * i + 2] - p[2 * i];
				by = p[2 * i + 3] - p[2 * i + 1];
			} else {
				bx = ax;
				by = ay;
			}
			double la = Math.hypot(ax, ay), lb = Math.hypot(bx, by);
			double tx = ax / la + bx / lb, ty = ay / la + by / lb, lt = Math.hypot(tx, ty);
			tx /= lt;
			ty /= lt;
			double miter = Math.min(2.2, 1 / Math.max(0.2, Math.abs(tx * bx / lb + ty * by / lb)));
			double w = w0 / 2 * Math.pow(1 - i / (n - 1.0), 0.85) * miter;
			lx[i] = p[2 * i] - ty * w;
			ly[i] = p[2 * i + 1] + tx * w;
			rx[i] = p[2 * i] + ty * w;
			ry[i] = p[2 * i + 1] - tx * w;
		}
		Path2D r = new Path2D.Double();
		r.moveTo(lx[0], ly[0]);
		for (int i = 1; i < n; i++) r.lineTo(lx[i], ly[i]);
		for (int i = n - 1; i >= 0; i--) r.lineTo(rx[i], ry[i]);
		r.closePath();
		return r;
	}

	/** Trace les éclairs : bord rouge vif, liseré rouge clair, cœur noir. */
	static void drawBolts(Graphics2D g, List<Shape> bolts) {
		g.setStroke(new BasicStroke(6.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_MITER, 3f));
		g.setColor(RED);
		for (Shape s : bolts) g.draw(s);
		g.setStroke(new BasicStroke(3.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_MITER, 3f));
		g.setColor(RED_LT);
		for (Shape s : bolts) g.draw(s);
		g.setColor(INK);
		for (Shape s : bolts) g.fill(s);
	}

	// ------------------------------------------------------------------ halo (flou)

	/** Lueur douce autour d'une forme : masque teinté, flou en boîte trois fois, composé par-dessus (comme MakeMaguIcons). */
	static void glow(Graphics2D g, Shape s, int radius, Color c, float strength) {
		BufferedImage m = new BufferedImage(BIG, BIG, BufferedImage.TYPE_INT_ARGB);
		Graphics2D mg = m.createGraphics();
		hints(mg);
		mg.setColor(c);
		mg.fill(s);
		mg.setStroke(stroke(radius * 0.6));
		mg.draw(s);
		mg.dispose();
		int[] px = m.getRGB(0, 0, BIG, BIG, null, 0, BIG);
		float[][] ch = new float[4][BIG * BIG];
		for (int i = 0; i < px.length; i++) {
			float a = (px[i] >>> 24) / 255f;
			ch[0][i] = a;
			ch[1][i] = (px[i] >> 16 & 255) * a;
			ch[2][i] = (px[i] >> 8 & 255) * a;
			ch[3][i] = (px[i] & 255) * a;
		}
		int r = Math.max(1, radius / 3);
		for (int pass = 0; pass < 3; pass++) {
			for (float[] k : ch) {
				boxBlur(k, r, true);
				boxBlur(k, r, false);
			}
		}
		for (int i = 0; i < px.length; i++) {
			float a = Math.min(1f, ch[0][i] * strength);
			if (a <= 0.004f) {
				px[i] = 0;
				continue;
			}
			float inv = ch[0][i] > 1e-4f ? 1f / ch[0][i] : 0;
			int R = Math.min(255, Math.round(ch[1][i] * inv)), G = Math.min(255, Math.round(ch[2][i] * inv)), B = Math.min(255, Math.round(ch[3][i] * inv));
			px[i] = Math.round(a * 255) << 24 | R << 16 | G << 8 | B;
		}
		m.setRGB(0, 0, BIG, BIG, px, 0, BIG);
		g.drawImage(m, 0, 0, null);
	}

	static void boxBlur(float[] a, int r, boolean horizontal) {
		float[] out = new float[a.length];
		for (int line = 0; line < BIG; line++) {
			float sum = 0;
			for (int i = -r; i <= r; i++) sum += a[idx(line, Math.max(0, Math.min(BIG - 1, i)), horizontal)];
			for (int i = 0; i < BIG; i++) {
				out[idx(line, i, horizontal)] = sum / (2 * r + 1);
				int add = Math.min(BIG - 1, i + r + 1), rem = Math.max(0, i - r);
				sum += a[idx(line, add, horizontal)] - a[idx(line, rem, horizontal)];
			}
		}
		System.arraycopy(out, 0, a, 0, a.length);
	}

	static int idx(int line, int i, boolean horizontal) {
		return horizontal ? line * BIG + i : i * BIG + line;
	}

	// ------------------------------------------------------------------ anneau

	/** Anneau doré (identique à MakeMaguIcons.ring) : liseré sombre, bande dorée en dégradé, reflets clairs. */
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

	// ------------------------------------------------------------------ réduction et aperçu

	/** Réduction par moyenne de zones f x f (alpha prémultiplié), couleurs ramenées sur une grille (comme MakeMaguIcons.down). */
	static BufferedImage down(BufferedImage src, int f) {
		int w = src.getWidth() / f, h = src.getHeight() / f;
		BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				double r = 0, gg = 0, b = 0, al = 0;
				for (int j = 0; j < f; j++) {
					for (int i = 0; i < f; i++) {
						int c = src.getRGB(x * f + i, y * f + j);
						double a = (c >>> 24) / 255.0;
						r += (c >> 16 & 255) * a;
						gg += (c >> 8 & 255) * a;
						b += (c & 255) * a;
						al += a;
					}
				}
				if (al <= 0.02) continue;
				int A = (int) Math.round(al / (f * f) * 255);
				int R = q(r / al), G = q(gg / al), B = q(b / al);
				out.setRGB(x, y, A << 24 | R << 16 | G << 8 | B);
			}
		}
		return out;
	}

	static int q(double v) {
		int i = (int) Math.round(v / 6.0) * 6;
		return Math.max(0, Math.min(255, i));
	}

	/**
	 * Aperçu : ligne 1, les trois médaillons en 64 px agrandis x4 (Galaxy Impact, gomu_jet_3, magu_3) ; ligne 2, les
	 * mêmes en 16 px (moyenne de zones) agrandis x8, plus Galaxy Impact en 16 px échantillonné au plus proche (pire cas
	 * d'un affichage sans filtrage).
	 */
	static void preview(BufferedImage icon, File jet, File magu, File out) throws Exception {
		BufferedImage[] row = {icon, jet.exists() ? ImageIO.read(jet) : null, magu.exists() ? ImageIO.read(magu) : null};
		String[] names = {"galaxy_3 (Galaxy Impact)", "gomu_jet_3", "magu_3"};
		int pad = 16, label = 18;
		int w = pad + 3 * (256 + pad), h = pad + label + 256 + pad + label + 128 + pad;
		BufferedImage p = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = p.createGraphics();
		g.setColor(new Color(0x5A5A5A));
		g.fillRect(0, 0, w, h);
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
		int y1 = pad + label, y2 = y1 + 256 + pad + label;
		for (int i = 0; i < 3; i++) {
			int x = pad + i * (256 + pad);
			g.setColor(Color.WHITE);
			g.drawString(names[i] + " : 64 px x4", x, y1 - 5);
			if (row[i] == null) continue;
			g.drawImage(row[i], x, y1, 256, 256, null);
			BufferedImage s = down(row[i], row[i].getWidth() / 16);
			g.drawString("16 px x8", x, y2 - 5);
			g.drawImage(s, x, y2, 128, 128, null);
			if (i == 0) {
				BufferedImage n = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
				int f = icon.getWidth() / 16;
				for (int yy = 0; yy < 16; yy++) for (int xx = 0; xx < 16; xx++) n.setRGB(xx, yy, icon.getRGB(xx * f + f / 2, yy * f + f / 2));
				g.drawString("plus proche x7", x + 128 + 8, y2 - 5);
				g.drawImage(n, x + 128 + 8, y2, 112, 112, null);
			}
		}
		g.dispose();
		out.getParentFile().mkdirs();
		ImageIO.write(p, "png", out);
	}
}
