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
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Techniques d'épéiste : icônes des techniques (textures/gui/sword_tech/&lt;id&gt;.png, 64 x 64), dessinées entièrement ici.
 * Même médaillon que les autres attaques du mod (anneau doré de tools/galaxy/MakeGalaxyIcon.java, extérieur
 * transparent, aucun texte) ; au centre, une scène propre à chaque technique avec un personnage Minecraft anonyme en
 * ombre noire (blocs, sans visage, sans cheveux ni bandana : personne d'identifiable) et ses vrais sabres (lame courbe,
 * garde, poignée) ou fourreaux.
 *  Dessin en 256 x 256 (anticrénelage), réduit en 64 x 64 par moyenne de zones 4 x 4 (alpha prémultiplié).
 *  Aperçu : toutes les icônes en 64 px agrandies x3 et en 16 px (taille du HUD) agrandies x6.
 *
 *   java tools/sword_tech/MakeSwordTechIcons.java [--only id1,id2] [--big dossier] [dossier icônes] [aperçu.png]
 *   (--big : écrit aussi les dessins 256 px avant réduction, pour la mise au point)
 *   (depuis la racine du projet ; par défaut src/client/resources/assets/minepiece/textures/gui/sword_tech et
 *    tools/sword_tech/out/icons_preview.png)
 *
 * Ajouter une technique : écrire une méthode de dessin (fond, effets, personnage) et l'inscrire dans ICONS.
 */
public class MakeSwordTechIcons {
	static final int BIG = 256, OUT = 64;
	static final Color INK = new Color(0x050306), WHITE_HOT = new Color(0xFFFDF0), GOLD = new Color(0xFFD34D);
	static Random rng;

	interface Painter {
		void paint(Graphics2D g);
	}

	static final Map<String, Painter> ICONS = new LinkedHashMap<>();
	static {
		ICONS.put("shishi_sonson", MakeSwordTechIcons::shishiSonson);
		ICONS.put("pound_36", MakeSwordTechIcons::pound36);
		ICONS.put("yakkodori", MakeSwordTechIcons::yakkodori);
		ICONS.put("baki", MakeSwordTechIcons::baki);
		ICONS.put("contre_samourai", MakeSwordTechIcons::contreSamourai);
		ICONS.put("daishinkan", MakeSwordTechIcons::daishinkan);
		ICONS.put("hiryu_kaen", MakeSwordTechIcons::hiryuKaen);
		ICONS.put("pound_360", MakeSwordTechIcons::pound360);
		ICONS.put("homurasaki", MakeSwordTechIcons::homurasaki);
		ICONS.put("shi_shishi_sonson", MakeSwordTechIcons::shiShishiSonson);
		ICONS.put("taka_nami", MakeSwordTechIcons::takaNami);
		ICONS.put("sai_kuru", MakeSwordTechIcons::saiKuru);
		ICONS.put("pound_72", MakeSwordTechIcons::pound72);
		ICONS.put("nigiri_toro", MakeSwordTechIcons::nigiriToro);
		ICONS.put("nigiri_otoro", MakeSwordTechIcons::nigiriOtoro);
		ICONS.put("nigiri_hirameki", MakeSwordTechIcons::nigiriHirameki);
		ICONS.put("nigiri_samon", MakeSwordTechIcons::nigiriSamon);
		ICONS.put("nigiri_maguma", MakeSwordTechIcons::nigiriMaguma);
		ICONS.put("pound_720", MakeSwordTechIcons::pound720);
		ICONS.put("rashomon", MakeSwordTechIcons::rashomon);
		ICONS.put("oni_giri", MakeSwordTechIcons::oniGiri);
		ICONS.put("tora_gari", MakeSwordTechIcons::toraGari);
		ICONS.put("tatsu_maki", MakeSwordTechIcons::tatsuMaki);
		ICONS.put("ushi_bari", MakeSwordTechIcons::ushiBari);
		ICONS.put("gazami_dori", MakeSwordTechIcons::gazamiDori);
		ICONS.put("pound_108", MakeSwordTechIcons::pound108);
		ICONS.put("yaki_oni_giri", MakeSwordTechIcons::yakiOniGiri);
		ICONS.put("rengoku_oni_giri", MakeSwordTechIcons::rengokuOniGiri);
		ICONS.put("kokujo_o_tatsu_maki", MakeSwordTechIcons::kokujoOTatsuMaki);
		ICONS.put("sanzen_sekai", MakeSwordTechIcons::sanzenSekai);
	}

	public static void main(String[] args) throws Exception {
		List<String> a = new ArrayList<>(Arrays.asList(args));
		Set<String> only = null;
		File bigDir = null;
		int bd = a.indexOf("--big");
		if (bd >= 0) {
			bigDir = new File(a.get(bd + 1));
			bigDir.mkdirs();
			a.remove(bd + 1);
			a.remove(bd);
		}
		int o = a.indexOf("--only");
		if (o >= 0) {
			only = new HashSet<>(Arrays.asList(a.get(o + 1).split(",")));
			a.remove(o + 1);
			a.remove(o);
		}
		File dir = new File(a.size() > 0 ? a.get(0) : "src/client/resources/assets/minepiece/textures/gui/sword_tech");
		File prev = new File(a.size() > 1 ? a.get(1) : "tools/sword_tech/out/icons_preview.png");
		dir.mkdirs();
		List<String> names = new ArrayList<>();
		List<BufferedImage> icons = new ArrayList<>();
		for (Map.Entry<String, Painter> e : ICONS.entrySet()) {
			if (only != null && !only.contains(e.getKey())) continue;
			rng = new Random(e.getKey().hashCode());
			BufferedImage big = new BufferedImage(BIG, BIG, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = big.createGraphics();
			hints(g);
			g.setClip(new Ellipse2D.Double(BIG / 2.0 - 112, BIG / 2.0 - 112, 224, 224));
			e.getValue().paint(g);
			g.setClip(null);
			ring(g);
			g.dispose();
			if (bigDir != null) ImageIO.write(big, "png", new File(bigDir, e.getKey() + "_256.png"));
			BufferedImage icon = down(big, BIG / OUT);
			File out = new File(dir, e.getKey() + ".png");
			ImageIO.write(icon, "png", out);
			names.add(e.getKey());
			icons.add(icon);
			System.out.println("icône : " + out.getPath());
		}
		preview(names, icons, prev);
		System.out.println("aperçu : " + prev.getPath());
	}

	// ================================================================== scènes

	/**
	 * Shishi Sonson : le personnage est déjà passé (accroupi à droite, de profil vers la droite) et rengaine : main sur
	 * la poignée à la bouche du fourreau, petit éclat du claquement ; derrière lui, la coupe horizontale apparaît, et le
	 * lion spectral surgit de la coupe.
	 */
	static void shishiSonson(Graphics2D g) {
		radial(g, 86, 112, 170, new float[] {0f, 0.35f, 0.7f, 1f}, 0xFFF0BE, 0xF59A2C, 0x8A1C10, 0x2A0605);
		speedLines(g, 0, 150, 1, -0.12, 9, 0x40FFF3D0);
		lion(g, 78, 96, 50, new Color(0xFFE9A0), 215);
		lensSlash(g, 16, 158, 150, 118, 15, new Color(0xFFB040));
		Fig f = new Fig(168, 172, 3.8).side().torso(30, -12).arms(5, -55, 15, -70).legs(68, 12, -8, -98);
		Point2D k = sheathe(f, f.handA, 104);
		Area body = f.build();
		Area saya = saya(k, -78, 17, f.u);
		Area all = new Area(body);
		all.add(saya);
		all.add(hilt(k, 104, f.u));
		ink(g, all, new Color(0xFF7A1A), new Color(0xFFD27A), 12);
		star(g, k.getX() + 1, k.getY() - 2, 11, 4, WHITE_HOT, new Color(0xFFC040));
	}

	/** 36 Pound Ho : après le swing, sabre tendu à l'horizontale ; une spirale d'air comprimé part vers la droite. */
	static void pound36(Graphics2D g) {
		radial(g, 150, 110, 165, new float[] {0f, 0.4f, 0.75f, 1f}, 0xBFF6FF, 0x2FA9C4, 0x0D5670, 0x041C28);
		speedLines(g, 0, 60, 1, -0.2, 12, 0x36FFFFFF);
		helix(g, 100, 92, 222, 64, 10, 36, 1.7, 2, new Color(0xF4FFFF), new Color(0x7FE8FF));
		Fig f = new Fig(70, 178, 3.5).side().torso(10, -8).arms(118, 140, 108, 134).legs(34, 8, -36, -18);
		Blade b = katana(f.handA, 122, 16, f.u);
		Area all = f.build();
		all.add(b.shape);
		ink(g, all, new Color(0x2FD0FF), new Color(0xCFF8FF), 12);
		b.edge(g, WHITE_HOT);
	}

	/** Yakkodori : coupe montante éclair ; un croissant fin et très rapide file vers le haut à droite. */
	static void yakkodori(Graphics2D g) {
		radial(g, 160, 80, 190, new float[] {0f, 0.3f, 0.7f, 1f}, 0x4D6EC8, 0x22337E, 0x0B1240, 0x03051A);
		glow(g, new Ellipse2D.Double(160, 46, 56, 56), 26, new Color(0xCFE0FF), 0.55f);
		g.setColor(new Color(0xE8F0FF));
		g.fill(new Ellipse2D.Double(166, 52, 44, 44));
		g.setColor(new Color(0x1A2766));
		g.fill(new Ellipse2D.Double(176, 46, 44, 44));
		for (int i = 0; i < 18; i++) {
			double x = 20 + rng.nextDouble() * 216, y = 20 + rng.nextDouble() * 120, r = 0.8 + rng.nextDouble() * 1.4;
			g.setColor(new Color(0xDDE6FF | (120 + rng.nextInt(120)) << 24, true));
			g.fill(new Ellipse2D.Double(x - r, y - r, 2 * r, 2 * r));
		}
		crescent(g, 70, 206, 116, 262, 336, 9, new Color(0xBFD8FF, false), 90);
		crescent(g, 70, 206, 140, 266, 340, 26, new Color(0xFFFFFF), 255);
		Fig f = new Fig(78, 186, 3.5).side().torso(-6, -18).arms(150, 168, 140, 160).legs(28, 4, -32, -22);
		Blade b = katana(f.handA, 156, 15, f.u);
		Area all = f.build();
		all.add(b.shape);
		ink(g, all, new Color(0x6FA0FF), new Color(0xD8E6FF), 12);
		b.edge(g, WHITE_HOT);
	}

	/** Baki : coupe en biais à deux mains qui fend un rocher ; l'ogre-cheval spectral au-dessus. */
	static void baki(Graphics2D g) {
		radial(g, 128, 120, 170, new float[] {0f, 0.4f, 0.75f, 1f}, 0xE07A3A, 0x9A2E18, 0x4A0E08, 0x160403);
		oni(g, 124, 74, 44, new Color(0xFF6A3A), 190);
		ground(g, 214, 0x5A2A18, 0x1E0C06);
		// rocher anguleux fendu en biais : deux moitiés écartées le long de la normale à la coupe
		Path2D rock = poly(150, 214, 140, 168, 162, 128, 200, 112, 232, 134, 244, 180, 236, 214);
		double cx0 = 150, cy0 = 100, cx1 = 236, cy1 = 222;
		double nx = (cy1 - cy0), ny = -(cx1 - cx0), nl = Math.hypot(nx, ny);
		nx /= nl;
		ny /= nl;
		Path2D half = new Path2D.Double();
		half.moveTo(cx0 - 200 * (cx1 - cx0), cy0 - 200 * (cy1 - cy0));
		half.lineTo(cx0 + 200 * (cx1 - cx0), cy0 + 200 * (cy1 - cy0));
		half.lineTo(cx0 + 200 * (cx1 - cx0) + nx * 400, cy0 + 200 * (cy1 - cy0) + ny * 400);
		half.lineTo(cx0 - 200 * (cx1 - cx0) + nx * 400, cy0 - 200 * (cy1 - cy0) + ny * 400);
		half.closePath();
		Area h1 = new Area(rock), h2 = new Area(rock);
		h1.intersect(new Area(half));
		h2.subtract(new Area(half));
		h1.transform(AffineTransform.getTranslateInstance(nx * 5, ny * 5 - 4));
		h2.transform(AffineTransform.getTranslateInstance(-nx * 5, -ny * 5));
		for (Area h : new Area[] {h1, h2}) {
			g.setColor(new Color(0x120806));
			g.setStroke(stroke(4));
			g.draw(h);
			g.setPaint(new GradientPaint(150, 120, new Color(0xB88A6A), 220, 220, new Color(0x4A3022)));
			g.fill(h);
		}
		lensSlash(g, 138, 86, 244, 234, 9, new Color(0xFF8A3A));
		double[][] deb = {{226, 100, 7}, {246, 122, 5}, {140, 120, 5}, {208, 86, 4}, {134, 150, 4}};
		for (double[] d : deb) cube(g, d[0], d[1], d[2], rng.nextDouble() * 1.5);
		Fig f = new Fig(64, 176, 3.5).side().torso(34, 0).arms(58, 70, 50, 64).legs(52, 6, -40, -40);
		Blade b = katana(f.handA, 62, 15, f.u);
		Area all = f.build();
		all.add(b.shape);
		ink(g, all, new Color(0xFF5A2A), new Color(0xFFC09A), 12);
		b.edge(g, WHITE_HOT);
	}

	/** Contre du samouraï : garde basse, sabre au fourreau ; le coup adverse (lame venue de droite) est arrêté net. */
	static void contreSamourai(Graphics2D g) {
		radial(g, 150, 128, 165, new float[] {0f, 0.35f, 0.75f, 1f}, 0xD6E4F0, 0x6A86A2, 0x26384C, 0x0A121C);
		// riposte à venir : flèche courbe pâle qui contourne l'agresseur
		crescent(g, 176, 140, 54, 200, 340, 9, new Color(0xFFFFFF), 120);
		// lame adverse (gris acier, venant de la droite), arrêtée par l'étincelle
		Blade enemy = katana(new Point2D.Double(252, 66), -60, 20, 3.0);
		g.setColor(new Color(0x1A222C));
		g.setStroke(stroke(3));
		g.draw(enemy.shape);
		g.setPaint(new GradientPaint(250, 70, new Color(0x6A7C90), 190, 104, new Color(0xC8D6E4)));
		g.fill(enemy.shape);
		enemy.edge(g, WHITE_HOT);
		Fig f = new Fig(92, 182, 3.7).side().torso(22, 22).arms(18, 100, 10, 70).legs(46, 6, -36, -30);
		Point2D k = sheathe(f, f.handA, 96);
		Area all = f.build();
		all.add(saya(k, -84, 17, f.u));
		all.add(hilt(k, 96, f.u));
		ink(g, all, new Color(0x9AC8FF), new Color(0xE8F2FF), 12);
		star(g, 186, 110, 34, 8, WHITE_HOT, new Color(0xFFB040));
		ringWave(g, 186, 110, 26, 3, new Color(0xFFF4D0));
		sparks(g, 186, 110, 12, 46, new Color(0xFFD27A));
	}

	/** Daishinkan : en l'air, coup à deux mains vers le sol ; une onde lumineuse fend le terrain loin devant. */
	static void daishinkan(Graphics2D g) {
		radial(g, 110, 90, 175, new float[] {0f, 0.4f, 0.75f, 1f}, 0xFFD890, 0xE58A30, 0x7A3412, 0x2A1006);
		ground(g, 176, 0x6A3A1A, 0x1A0C06);
		// fissure lumineuse : lèvres claires, cœur blanc, du point d'impact au bord droit
		Path2D crack = new Path2D.Double();
		double x = 92, y = 196;
		crack.moveTo(x, y);
		List<double[]> pts = new ArrayList<>();
		pts.add(new double[] {x, y});
		for (int i = 0; i < 9; i++) {
			x += 18 + rng.nextDouble() * 6;
			y += (rng.nextDouble() - 0.55) * 10 - 1.6;
			pts.add(new double[] {x, y});
			crack.lineTo(x, y);
		}
		glow(g, stroke(16).createStrokedShape(crack), 18, new Color(0xFFD060), 0.95f);
		g.setColor(new Color(0xFFE6A0));
		g.setStroke(stroke(9));
		g.draw(crack);
		g.setColor(WHITE_HOT);
		g.setStroke(stroke(4));
		g.draw(crack);
		for (int i = 1; i < pts.size(); i += 2) {
			double[] p = pts.get(i);
			cube(g, p[0] + (rng.nextDouble() - 0.5) * 12, p[1] - 14 - rng.nextDouble() * 18, 5 + rng.nextDouble() * 5, rng.nextDouble() * 1.4);
		}
		Fig f = new Fig(86, 104, 3.4).side().torso(42, 6).arms(96, 66, 88, 60).legs(80, -20, 30, -52);
		Blade b = katana(f.handA, 50, 17, f.u);
		Area all = f.build();
		all.add(b.shape);
		ink(g, all, new Color(0xFF9A2A), new Color(0xFFE0A0), 12);
		b.edge(g, WHITE_HOT);
		speedLines(g, 20, 30, 0.6, 0.8, 6, 0x50FFF4D8);
	}

	/** Hiryu Kaen : plongée sabre en bas, main gauche sur le poignet ; dragon de flammes bleues enroulé derrière. */
	static void hiryuKaen(Graphics2D g) {
		radial(g, 128, 128, 170, new float[] {0f, 0.4f, 0.75f, 1f}, 0x2A4CA8, 0x122466, 0x060E36, 0x020414);
		dragon(g);
		for (int i = 0; i < 9; i++) {
			double fx = 150 + rng.nextDouble() * 70, fy = 214 - rng.nextDouble() * 6;
			flame(g, fx, fy, 22 + rng.nextDouble() * 26, 9 + rng.nextDouble() * 7, (rng.nextDouble() - 0.5) * 0.5,
					new Color(0x1E6AFF), new Color(0x8AE0FF), WHITE_HOT);
		}
		Fig f = new Fig(126, 104, 3.4).side().torso(58, 10).arms(66, 44, 74, 40).legs(-36, -76, -18, -60);
		Blade b = katana(f.handA, 36, 17, f.u);
		Area all = f.build();
		all.add(b.shape);
		ink(g, all, new Color(0x3A8AFF), new Color(0xC8E8FF), 12);
		b.edge(g, new Color(0xD8F4FF));
	}

	/** 360 Pound Ho : fin du tour complet (anneau de rotation autour du corps) ; immense tunnel d'air en spirale. */
	static void pound360(Graphics2D g) {
		radial(g, 160, 100, 175, new float[] {0f, 0.35f, 0.72f, 1f}, 0xF2FCFF, 0x7CD4EA, 0x1A7290, 0x06283A);
		helix(g, 116, 134, 232, 80, 16, 60, 1.5, 3, new Color(0xFFFFFF), new Color(0xA8F0FF));
		Fig f = new Fig(66, 180, 3.3).side().torso(8, -4).arms(84, 92, 76, 88).legs(30, 6, -34, -16);
		// anneau de rotation (ellipse en perspective) : arrière, puis corps, puis avant
		Shape ringBack = new Arc2D.Double(14, 142, 104, 36, 0, 180, Arc2D.OPEN), ringFront = new Arc2D.Double(14, 142, 104, 36, 180, 180, Arc2D.OPEN);
		glow(g, stroke(6).createStrokedShape(ringBack), 10, new Color(0xCFF8FF), 0.7f);
		g.setColor(new Color(0xE8FDFF));
		g.setStroke(stroke(3.4));
		g.draw(ringBack);
		Blade b = katana(f.handA, 92, 17, f.u);
		Area all = f.build();
		all.add(b.shape);
		ink(g, all, new Color(0x3FD8FF), new Color(0xDFFAFF), 12);
		b.edge(g, WHITE_HOT);
		glow(g, stroke(7).createStrokedShape(ringFront), 10, new Color(0xCFF8FF), 0.8f);
		g.setColor(WHITE_HOT);
		g.setStroke(stroke(4.4));
		g.draw(ringFront);
	}

	/** Homura Saki : un renard de flammes (feu follet) tranché net à l'horizontale ; le personnage achève la coupe. */
	static void homurasaki(Graphics2D g) {
		radial(g, 120, 96, 170, new float[] {0f, 0.35f, 0.72f, 1f}, 0xB65ADA, 0x5E1E8C, 0x2A0A48, 0x0C0318);
		double cutY = 112;
		BufferedImage fox = new BufferedImage(BIG, BIG, BufferedImage.TYPE_INT_ARGB);
		Graphics2D fg = fox.createGraphics();
		hints(fg);
		foxFire(fg, 122, 104, 64);
		fg.dispose();
		// moitié haute décalée en haut à gauche, moitié basse en bas à droite
		Shape clip = g.getClip();
		g.setClip(intersect(clip, new Rectangle2D.Double(0, 0, BIG, cutY)));
		g.drawImage(fox, -6, -5, null);
		g.setClip(intersect(clip, new Rectangle2D.Double(0, cutY, BIG, BIG)));
		g.drawImage(fox, 6, 4, null);
		g.setClip(clip);
		lensSlash(g, 24, cutY + 2, 234, cutY - 4, 10, new Color(0xFF7AE0));
		for (int i = 0; i < 16; i++) {
			double ex = 40 + rng.nextDouble() * 180, ey = 60 + rng.nextDouble() * 120, r = 1.5 + rng.nextDouble() * 2.5;
			g.setColor(new Color(rng.nextBoolean() ? 0xFFB050 : 0xFF70D0));
			g.fill(new Ellipse2D.Double(ex - r, ey - r, 2 * r, 2 * r));
		}
		Fig f = new Fig(184, 184, 3.4).side().torso(18, -6).arms(80, 98, 70, 90).legs(36, 6, -30, -24).mirror();
		Blade b = katana(f.handA, -92, 17, f.u);
		Area all = f.build();
		all.add(b.shape);
		ink(g, all, new Color(0xE05AFF), new Color(0xF4C8FF), 12);
		b.edge(g, WHITE_HOT);
	}

	/**
	 * Shi Shishi Sonson (ultime) : rayons dorés d'impact, immense coupe en biais et grand lion spectral ; au premier plan
	 * le personnage, debout, finit de rengainer (éclat du claquement).
	 */
	static void shiShishiSonson(Graphics2D g) {
		radial(g, 96, 116, 180, new float[] {0f, 0.3f, 0.65f, 1f}, 0xFFF6D0, 0xFFB028, 0xB01E0E, 0x2A0404);
		rays(g, 96, 116, 22, 0x55FFF0B0, 0x00FFFFFF);
		lion(g, 90, 102, 66, new Color(0xFFF2C0), 225);
		lensSlash(g, 6, 196, 214, 52, 17, new Color(0xFF3A1A));
		lensSlash(g, 30, 120, 150, 98, 7, new Color(0xFFB040));
		Fig f = new Fig(182, 176, 3.7).side().torso(4, -6).arms(10, -40, 18, -60).legs(22, 4, -18, -24);
		Point2D k = sheathe(f, f.handA, 108);
		Area all = f.build();
		all.add(saya(k, -72, 17, f.u));
		all.add(hilt(k, 108, f.u));
		ink(g, all, new Color(0xFF3A1A), new Color(0xFFD8A0), 14);
		star(g, k.getX() + 1, k.getY() - 2, 16, 4, WHITE_HOT, new Color(0xFFD040));
	}

	// ------------------------------------------------------------------ Nitoryu (deux sabres)

	/** Personnage et ses deux sabres (main A et main B) en une seule ombre, fils des deux lames. */
	static void twoSwords(Graphics2D g, Fig f, double angA, double angB, double len, Color glowC, Color rim) {
		Blade a = katana(f.handA, angA, len, f.u), b = katana(f.handB, angB, len * 0.96, f.u);
		Area all = f.build();
		all.add(a.shape);
		all.add(b.shape);
		ink(g, all, glowC, rim, 12);
		a.edge(g, WHITE_HOT);
		b.edge(g, WHITE_HOT);
	}

	/**
	 * Santoryu : un sabre dans chaque main et le troisième serré entre les dents (poignée mordue, lame dans la direction
	 * angM). De profil la bouche est à l'avant du bas de la tête, de face au milieu du bas de la tête.
	 */
	static void threeSwords(Graphics2D g, Fig f, double angA, double angB, double angM, double len, Color glowC, Color rim) {
		Area all = f.build();
		Blade a = katana(f.handA, angA, len, f.u), b = katana(f.handB, angB, len * 0.96, f.u), c = katana(mouth(f), angM, len * 0.92, f.u);
		all.add(a.shape);
		all.add(b.shape);
		all.add(c.shape);
		ink(g, all, glowC, rim, 12);
		a.edge(g, WHITE_HOT);
		b.edge(g, WHITE_HOT);
		c.edge(g, WHITE_HOT);
	}

	/** Bouche du personnage (où le sabre de bouche est mordu). */
	static Point2D mouth(Fig f) {
		f.solve();
		double up = 180 - f.lean - f.head;
		Point2D.Double hc = add(f.neck, dir(f.m(up)), 4 * f.u);
		Point2D.Double m = add(hc, dir(f.m(up)), -1.8 * f.u);
		return f.w < 8 ? add(m, dir(f.m(90 - f.lean - f.head)), 2.6 * f.u) : m;
	}

	/** Pointe d'un katana tenu en hand (même géométrie que katana()). */
	static Point2D tip(Point2D hand, double ang, double len, double u) {
		return add(hand, dir(ang), 2.6 * u + len * u);
	}

	/** Angle (au sens de dir()) de from vers (tx, ty). */
	static double angTo(Point2D from, double tx, double ty) {
		return Math.toDegrees(Math.atan2(tx - from.getX(), ty - from.getY()));
	}

	/** Taka Nami : de face, bras grands ouverts comme des ailes, un sabre de chaque côté ; faucon spectral et rafale. */
	static void takaNami(Graphics2D g) {
		radial(g, 128, 214, 200, new float[] {0f, 0.35f, 0.72f, 1f}, 0xF2FDFF, 0x6CCBEA, 0x1A5E8C, 0x061C30);
		hawk(g, 128, 96, 104, new Color(0xE8FAFF), 210);
		speedLines(g, 0, 0, 1, 0.08, 10, 0x40FFFFFF);
		crescent(g, 128, 160, 100, 250, 196, 16, new Color(0xFFFFFF), 220);
		crescent(g, 128, 160, 100, 290, 344, 16, new Color(0xFFFFFF), 220);
		Fig f = new Fig(128, 190, 3.2).torso(0, 0).arms(116, 146, -116, -146).legs(16, 6, -16, -6);
		twoSwords(g, f, 150, -150, 16, new Color(0x5FD8FF), new Color(0xF0FDFF));
	}

	/** Sai Kuru : de profil, les deux sabres levés devant le visage comme des cornes ; anneau du tour complet ; rhinocéros. */
	static void saiKuru(Graphics2D g) {
		radial(g, 196, 214, 230, new float[] {0f, 0.3f, 0.62f, 1f}, 0xFFE6A8, 0xB07A2A, 0x4A2A0A, 0x140802);
		rhino(g, 92, 84, 74, new Color(0xFFF0D0), 235);
		Fig f = new Fig(138, 180, 3.3).side().torso(6, -4).arms(150, 174, 138, 170).legs(30, 6, -30, -20);
		Shape back = new Arc2D.Double(70, 150, 136, 40, 0, 180, Arc2D.OPEN), front = new Arc2D.Double(70, 150, 136, 40, 180, 180, Arc2D.OPEN);
		glow(g, stroke(6).createStrokedShape(back), 10, new Color(0xFFE6A0), 0.7f);
		g.setColor(new Color(0xFFF4D8));
		g.setStroke(stroke(3.4));
		g.draw(back);
		twoSwords(g, f, 166, 150, 15, new Color(0xFFB040), new Color(0xFFF0C8));
		glow(g, stroke(7).createStrokedShape(front), 10, new Color(0xFFE6A0), 0.8f);
		g.setColor(WHITE_HOT);
		g.setStroke(stroke(4.4));
		g.draw(front);
	}

	/** 72 Pound Ho : les deux sabres tendus après le swing ; deux spirales d'air côte à côte. */
	static void pound72(Graphics2D g) {
		radial(g, 60, 200, 210, new float[] {0f, 0.4f, 0.75f, 1f}, 0xDFFFF0, 0x44C890, 0x0D6A48, 0x04261A);
		speedLines(g, 0, 60, 1, -0.2, 12, 0x36FFFFFF);
		helix(g, 96, 72, 228, 42, 9, 32, 1.6, 2, new Color(0xF4FFFA), new Color(0x7FFFC8));
		helix(g, 106, 124, 236, 104, 9, 32, 1.6, 2, new Color(0xF4FFFA), new Color(0x7FFFC8));
		Fig f = new Fig(62, 182, 3.3).side().torso(10, -8).arms(118, 140, 104, 128).legs(34, 8, -36, -18);
		twoSwords(g, f, 122, 110, 16, new Color(0x2FFFB0), new Color(0xCFFFE8));
	}

	/** Nigiri Toro : en plein saut, coupe montante ; deux croissants parallèles qui montent vers la droite. */
	static void nigiriToro(Graphics2D g) {
		radial(g, 160, 70, 185, new float[] {0f, 0.35f, 0.72f, 1f}, 0xFFE8F2, 0xF07AA8, 0x7A1A4A, 0x22061A);
		speedLines(g, 0, 0, 0.3, -1, 9, 0x40FFFFFF);
		ground(g, 226, 0x5A1A38, 0x1E0612);
		crescent(g, 66, 196, 140, 268, 338, 20, new Color(0xFFFFFF), 245);
		crescent(g, 66, 234, 140, 268, 338, 20, new Color(0xFFF0F6), 215);
		Fig f = new Fig(82, 152, 3.2).side().torso(-10, -14).arms(150, 168, 138, 158).legs(64, -18, 26, -40);
		twoSwords(g, f, 156, 146, 15, new Color(0xFF7AC0), new Color(0xFFE0F0));
	}

	/** Nigiri Otoro : en retombant, sabres abattus vers l'avant ; deux croissants parallèles qui plongent vers le sol. */
	static void nigiriOtoro(Graphics2D g) {
		radial(g, 120, 90, 175, new float[] {0f, 0.38f, 0.74f, 1f}, 0xFFD8C0, 0xE0583A, 0x7A1410, 0x240404);
		speedLines(g, 0, 0, 0.5, 1, 8, 0x40FFF0E0);
		ground(g, 212, 0x5A1A10, 0x1A0604);
		crescent(g, 26, 14, 172, 16, 62, 20, new Color(0xFFFFFF), 245);
		crescent(g, 26, 52, 172, 16, 62, 20, new Color(0xFFF2EC), 215);
		Fig f = new Fig(78, 110, 3.1).side().torso(32, 2).arms(70, 40, 58, 30).legs(-20, -62, 10, -34);
		twoSwords(g, f, 40, 28, 16, new Color(0xFF5A3A), new Color(0xFFD8C8));
	}

	/** Nigiri Hirameki : fente en avant, sabres à l'horizontale ; deux lames d'air plates filent droit devant. */
	static void nigiriHirameki(Graphics2D g) {
		radial(g, 170, 116, 180, new float[] {0f, 0.36f, 0.74f, 1f}, 0xF2F2FF, 0xA0A0E8, 0x3A3A8A, 0x0E0E2A);
		speedLines(g, 0, 0, 1, 0, 14, 0x40FFFFFF);
		lensSlash(g, 118, 100, 236, 92, 12, new Color(0xB8B8FF));
		lensSlash(g, 118, 130, 238, 122, 12, new Color(0xB8B8FF));
		crescent(g, 196, 96, 34, -64, 64, 9, new Color(0xFFFFFF), 230);
		crescent(g, 198, 126, 34, -64, 64, 9, new Color(0xFFFFFF), 230);
		Fig f = new Fig(66, 180, 3.3).side().torso(24, -10).arms(96, 92, 102, 98).legs(58, 8, -52, -40);
		twoSwords(g, f, 92, 97, 16, new Color(0x9A9AFF), new Color(0xE8E8FF));
	}

	/** Nigiri Samon : coupe basse vers le sol ; deux lames rasent le sable en traçant des sillons ondulés. */
	static void nigiriSamon(Graphics2D g) {
		radial(g, 128, 90, 175, new float[] {0f, 0.36f, 0.74f, 1f}, 0xFFF2CC, 0xE2B266, 0x7A5420, 0x2A1A08);
		ground(g, 166, 0xC09050, 0x3A2410);
		for (int k = 0; k < 6; k++) {
			Path2D w = new Path2D.Double();
			for (int x = 0; x <= BIG; x += 4) {
				double y = 176 + k * 13 + Math.sin(x * 0.07 + k * 1.3) * (2 + k * 0.6);
				if (x == 0) w.moveTo(x, y);
				else w.lineTo(x, y);
			}
			g.setColor(new Color(0x5A3A14));
			g.setStroke(stroke(3));
			g.draw(w);
			g.setColor(new Color(0xFFE6A8));
			g.setStroke(stroke(1.4));
			g.draw(AffineTransform.getTranslateInstance(0, -2).createTransformedShape(w));
		}
		lensSlash(g, 100, 186, 238, 176, 11, new Color(0xFFC060));
		lensSlash(g, 96, 214, 240, 204, 13, new Color(0xFFC060));
		for (double[] d : new double[][] {{230, 170, 12}, {234, 198, 14}, {214, 166, 8}}) {
			glow(g, new Ellipse2D.Double(d[0] - d[2], d[1] - d[2] * 0.7, d[2] * 2, d[2] * 1.4), 8, new Color(0xFFE6B0), 0.6f);
		}
		Fig f = new Fig(64, 156, 3.2).side().torso(36, 0).arms(62, 42, 52, 34).legs(50, 6, -40, -40);
		twoSwords(g, f, 52, 40, 16, new Color(0xFFB040), new Color(0xFFEEC8));
	}

	/** Nigiri Maguma : les deux sabres abattus ensemble, le sol se fend ; ours démon spectral derrière. */
	static void nigiriMaguma(Graphics2D g) {
		radial(g, 150, 214, 210, new float[] {0f, 0.38f, 0.74f, 1f}, 0xF0A080, 0xA03A20, 0x4A1008, 0x140402);
		bear(g, 140, 82, 78, new Color(0xFFB088), 225);
		ground(g, 204, 0x4A1A0C, 0x140604);
		Path2D crack;
		crack = new Path2D.Double();
		double x = 170, y = 214;
		crack.moveTo(x, y);
		for (int i = 0; i < 5; i++) {
			x += 16 + rng.nextDouble() * 6;
			y += (rng.nextDouble() - 0.5) * 10;
			crack.lineTo(x, y);
		}
		glow(g, stroke(14).createStrokedShape(crack), 16, new Color(0xFF7040), 0.95f);
		g.setColor(new Color(0xFFC080));
		g.setStroke(stroke(7));
		g.draw(crack);
		g.setColor(WHITE_HOT);
		g.setStroke(stroke(3));
		g.draw(crack);
		for (double[] d : new double[][] {{196, 186, 7}, {224, 192, 5}, {170, 190, 5}, {238, 176, 4}}) cube(g, d[0], d[1], d[2], rng.nextDouble() * 1.5);
		Fig f = new Fig(92, 176, 3.4).side().torso(30, 4).arms(80, 50, 68, 42).legs(50, 8, -40, -36);
		twoSwords(g, f, 50, 40, 17, new Color(0xFF5A2A), new Color(0xFFC8A8));
	}

	/** 720 Pound Ho : deux spirales partent des sabres et fusionnent en une immense spirale. */
	static void pound720(Graphics2D g) {
		radial(g, 40, 210, 220, new float[] {0f, 0.35f, 0.72f, 1f}, 0xF6F2FF, 0x9C8CF2, 0x3A2A9A, 0x0C0830);
		helix(g, 132, 106, 238, 80, 22, 58, 1.4, 3, new Color(0xFFFFFF), new Color(0xC8B8FF));
		helix(g, 70, 112, 142, 100, 6, 18, 1.0, 2, new Color(0xFFFFFF), new Color(0xC8B8FF));
		helix(g, 76, 160, 142, 116, 6, 18, 1.0, 2, new Color(0xFFFFFF), new Color(0xC8B8FF));
		Fig f = new Fig(48, 198, 2.9).side().torso(8, -4).arms(112, 130, 98, 120).legs(30, 6, -34, -16);
		twoSwords(g, f, 120, 106, 14, new Color(0x9A7AFF), new Color(0xE8E0FF));
	}

	/**
	 * Rashomon (ultime) : une grande porte fendue par deux immenses coupes verticales ; au premier plan, le personnage
	 * accroupi, passé de l'autre côté, rengaine ses deux sabres (deux éclats de claquement).
	 */
	static void rashomon(Graphics2D g) {
		radial(g, 100, 110, 180, new float[] {0f, 0.3f, 0.66f, 1f}, 0xFFF2D0, 0xFF8A3A, 0x9A0E1E, 0x200408);
		rays(g, 100, 110, 22, 0x50FFF0B0, 0x00FFFFFF);
		// porte : toit recourbé, linteau, deux piliers (rouge sombre)
		Area gate = new Area(poly(8, 64, 40, 54, 98, 48, 156, 54, 188, 64, 170, 74, 26, 74));
		gate.add(new Area(new Rectangle2D.Double(30, 84, 136, 10)));
		gate.add(new Area(new Rectangle2D.Double(42, 74, 15, 170)));
		gate.add(new Area(new Rectangle2D.Double(140, 74, 15, 170)));
		gate.add(new Area(new Rectangle2D.Double(91, 74, 14, 12)));
		glow(g, gate, 10, new Color(0xFF6A3A), 0.5f);
		g.setColor(new Color(0x4A0A10));
		g.fill(gate);
		g.setColor(new Color(0xFF9A6A));
		g.setStroke(stroke(2));
		g.draw(gate);
		lensSlash(g, 74, 10, 80, 246, 16, new Color(0xFF3A1A));
		lensSlash(g, 118, 10, 124, 246, 16, new Color(0xFF3A1A));
		Fig f = new Fig(194, 184, 3.5).side().torso(28, -6).arms(10, -40, 20, -56).legs(68, 12, -8, -98);
		Point2D k1 = sheathe(f, f.handA, 104), k2 = sheathe(f, f.handB, 94);
		Area all = f.build();
		all.add(saya(k1, -78, 16, f.u));
		all.add(hilt(k1, 104, f.u));
		all.add(saya(k2, -86, 16, f.u));
		all.add(hilt(k2, 94, f.u));
		ink(g, all, new Color(0xFF3A1A), new Color(0xFFD8A0), 14);
		star(g, k1.getX() + 1, k1.getY() - 2, 13, 4, WHITE_HOT, new Color(0xFFD040));
		star(g, k2.getX() - 2, k2.getY() + 1, 10, 4, WHITE_HOT, new Color(0xFFD040));
	}

	// ------------------------------------------------------------------ Santoryu (trois sabres : deux en main, un dans la bouche)

	/** Oni Giri : de face, bras grands ouverts après la coupe, trois sabres ; derrière, la coupe en X, la coupe du sabre de bouche et l'ogre. */
	static void oniGiri(Graphics2D g) {
		radial(g, 128, 110, 190, new float[] {0f, 0.32f, 0.7f, 1f}, 0xFFF0D8, 0xFF6A3A, 0x8A0E14, 0x220406);
		oni(g, 128, 88, 62, new Color(0xFFC8B0), 200);
		lensSlash(g, 34, 34, 222, 210, 16, new Color(0xFF3A2A));
		lensSlash(g, 222, 34, 34, 210, 16, new Color(0xFF3A2A));
		lensSlash(g, 14, 130, 242, 122, 9, new Color(0xFFB040));
		Fig f = new Fig(128, 198, 2.9).torso(0, 0).arms(70, 84, -70, -84).legs(14, 4, -14, -4);
		threeSwords(g, f, 112, -112, 104, 15, new Color(0xFF5A3A), new Color(0xFFE0D0));
	}

	/** Tora Gari : en plongée depuis le saut, trois sabres abattus vers l'avant ; trois griffures parallèles ; tigre spectral. */
	static void toraGari(Graphics2D g) {
		radial(g, 170, 90, 200, new float[] {0f, 0.34f, 0.72f, 1f}, 0xFFF6D0, 0xFFB030, 0x9A4A08, 0x2A1002);
		tiger(g, 82, 86, 52, new Color(0xFFE2A0), 230);
		ground(g, 214, 0x5A3008, 0x1A0C02);
		for (int k = 0; k < 3; k++) lensSlash(g, 140 + k * 26, 26 + k * 6, 192 + k * 26, 216 + k * 2, 11, new Color(0xFF8A20));
		Fig f = new Fig(96, 120, 3.0).side().torso(50, 8).arms(70, 44, 78, 40).legs(-36, -76, -18, -60);
		threeSwords(g, f, 40, 30, 70, 15, new Color(0xFF9A2A), new Color(0xFFF0C8));
	}

	/** Tatsu Maki : de face au cœur d'une tornade, bras écartés, sabres à l'horizontale ; débris soulevés. */
	static void tatsuMaki(Graphics2D g) {
		radial(g, 128, 128, 190, new float[] {0f, 0.36f, 0.72f, 1f}, 0xEAFBFF, 0x7AC8E8, 0x1E5E86, 0x061A2C);
		tornado(g, 128, 230, 22, 24, 108, 7, new Color(0xF4FDFF), new Color(0x9ADCFF), new Color(0x60C8F0, false), 110);
		for (double[] d : new double[][] {{46, 96, 6}, {212, 74, 5}, {204, 150, 6}, {56, 160, 4}, {178, 42, 4}}) cube(g, d[0], d[1], d[2], rng.nextDouble() * 1.5);
		Fig f = new Fig(128, 178, 3.0).torso(0, 0).arms(84, 88, -84, -88).legs(12, 4, -12, -4);
		threeSwords(g, f, 94, -94, 108, 15, new Color(0x5FD0FF), new Color(0xF0FDFF));
	}

	/** Ushi Bari : charge tête baissée, les trois sabres pointés en avant comme des cornes ; taureau spectral, poussière. */
	static void ushiBari(Graphics2D g) {
		radial(g, 200, 150, 210, new float[] {0f, 0.34f, 0.72f, 1f}, 0xFFE8C8, 0xD0602A, 0x6A1A0A, 0x1E0602);
		bull(g, 80, 80, 62, new Color(0xFFD0A8), 225);
		speedLines(g, 0, 0, -1, 0, 14, 0x40FFFFFF);
		ground(g, 222, 0x4A1A0A, 0x140602);
		for (double[] d : new double[][] {{30, 212, 16}, {58, 220, 11}, {14, 196, 9}}) {
			glow(g, new Ellipse2D.Double(d[0] - d[2], d[1] - d[2] * 0.7, d[2] * 2, d[2] * 1.4), 10, new Color(0xFFD8B0), 0.7f);
		}
		Fig f = new Fig(100, 178, 3.2).side().torso(42, -24).arms(118, 100, 110, 96).legs(52, 12, -42, -30);
		threeSwords(g, f, 98, 104, 94, 16, new Color(0xFF7A3A), new Color(0xFFE0C8));
		f.solve();
		Point2D t = tip(f.handA, 98, 16, f.u);
		star(g, t.getX() + 4, t.getY(), 12, 4, WHITE_HOT, new Color(0xFFB060));
	}

	/** Gazami Dori : les sabres se referment comme des pinces sur un point devant ; crabe spectral. */
	static void gazamiDori(Graphics2D g) {
		radial(g, 176, 128, 190, new float[] {0f, 0.34f, 0.72f, 1f}, 0xE8FBFF, 0x58B8D8, 0x14507A, 0x041628);
		crab(g, 158, 84, 54, new Color(0xFF8A6A), 235);
		speedLines(g, 0, 0, 1, 0, 8, 0x30FFFFFF);
		Fig f = new Fig(70, 190, 3.1).side().torso(18, -6).arms(150, 118, 64, 84).legs(36, 6, -34, -20);
		f.solve();
		double tx = (f.handA.x + f.handB.x) / 2 + 58, ty = (f.handA.y + f.handB.y) / 2 + 2;
		threeSwords(g, f, angTo(f.handA, tx, ty) - 4, angTo(f.handB, tx, ty) + 4, 108, 16, new Color(0xFF7A5A), new Color(0xFFE8E0));
		star(g, tx + 6, ty, 14, 4, WHITE_HOT, new Color(0xFFB0A0));
	}

	/** 108 Pound Ho : trois spirales partent des sabres et fusionnent en un canon d'air. */
	static void pound108(Graphics2D g) {
		radial(g, 40, 200, 220, new float[] {0f, 0.35f, 0.72f, 1f}, 0xFFF6E0, 0xF2B04A, 0x9A5A10, 0x2E1804);
		helix(g, 132, 108, 238, 84, 20, 54, 1.4, 3, new Color(0xFFFFFF), new Color(0xFFD890));
		helix(g, 72, 96, 140, 100, 5, 15, 1.0, 2, new Color(0xFFFFFF), new Color(0xFFD890));
		helix(g, 78, 132, 140, 110, 5, 15, 1.0, 2, new Color(0xFFFFFF), new Color(0xFFD890));
		helix(g, 76, 168, 140, 120, 5, 15, 1.0, 2, new Color(0xFFFFFF), new Color(0xFFD890));
		Fig f = new Fig(44, 200, 2.8).side().torso(8, -4).arms(112, 130, 98, 120).legs(30, 6, -34, -16);
		threeSwords(g, f, 120, 106, 104, 14, new Color(0xFFA030), new Color(0xFFF0D0));
	}

	/** Yaki Oni Giri : passé de l'autre côté, sabres enflammés ; derrière, la coupe en X en feu. */
	static void yakiOniGiri(Graphics2D g) {
		radial(g, 90, 120, 190, new float[] {0f, 0.3f, 0.66f, 1f}, 0xFFF4C8, 0xFF8A1A, 0xA0200A, 0x2A0602);
		for (int i = 0; i < 10; i++) {
			flame(g, 16 + rng.nextDouble() * 160, 236 - rng.nextDouble() * 10, 30 + rng.nextDouble() * 40, 12 + rng.nextDouble() * 8,
					(rng.nextDouble() - 0.5) * 0.5, new Color(0xFF4A10), new Color(0xFFB040), WHITE_HOT);
		}
		lensSlash(g, 18, 40, 160, 204, 15, new Color(0xFF5A10));
		lensSlash(g, 160, 40, 18, 204, 15, new Color(0xFF5A10));
		lensSlash(g, 4, 126, 176, 118, 9, new Color(0xFFC040));
		Fig f = new Fig(176, 178, 3.1).side().torso(24, -6).arms(56, 76, 136, 150).legs(64, 10, -12, -86);
		threeSwords(g, f, 96, 146, 110, 15, new Color(0xFF5A10), new Color(0xFFE0B0));
		f.solve();
		for (Point2D t : new Point2D[] {tip(f.handA, 96, 15, f.u), tip(f.handB, 146, 14.4, f.u)}) {
			for (int i = 0; i < 3; i++) {
				flame(g, t.getX() - 10 - i * 9, t.getY() + 2, 14 + rng.nextDouble() * 8, 7, -0.5, new Color(0xFF4A10), new Color(0xFFB040), WHITE_HOT);
			}
		}
	}

	/** Rengoku Oni Giri : réception accroupie de face, ciel noir et rouge, immense coupe en X noircie, ogre sombre, sol fendu. */
	static void rengokuOniGiri(Graphics2D g) {
		radial(g, 128, 120, 190, new float[] {0f, 0.3f, 0.66f, 1f}, 0xFFB8A0, 0xC0182A, 0x4A0410, 0x0E0104);
		rays(g, 128, 120, 20, 0x40FF6060, 0x00FFFFFF);
		oni(g, 128, 80, 68, new Color(0xFF6A5A), 215);
		ground(g, 212, 0x3A0408, 0x0A0102);
		lensSlash(g, 20, 22, 236, 206, 18, new Color(0xFF1A3A));
		lensSlash(g, 236, 22, 20, 206, 18, new Color(0xFF1A3A));
		lensSlash(g, 6, 118, 250, 110, 11, new Color(0xFF6A2A));
		for (int side = -1; side <= 1; side += 2) {
			Path2D crack = new Path2D.Double();
			double x = 128 + side * 18, y = 218;
			crack.moveTo(x, y);
			for (int i = 0; i < 5; i++) {
				x += side * (16 + rng.nextDouble() * 6);
				y += (rng.nextDouble() - 0.3) * 8;
				crack.lineTo(x, y);
			}
			glow(g, stroke(10).createStrokedShape(crack), 12, new Color(0xFF3A2A), 0.9f);
			g.setColor(new Color(0xFFB0A0));
			g.setStroke(stroke(3));
			g.draw(crack);
		}
		Fig f = new Fig(128, 196, 2.9).torso(0, 0).arms(64, 40, -64, -40).legs(40, -10, -40, 10);
		threeSwords(g, f, 64, -64, 104, 15, new Color(0xFF2A3A), new Color(0xFFD0C8));
	}

	/** Kokujo O Tatsu Maki : immense tornade noire habitée par un dragon ; au pied, le personnage bras levés. */
	static void kokujoOTatsuMaki(Graphics2D g) {
		radial(g, 128, 60, 210, new float[] {0f, 0.3f, 0.66f, 1f}, 0xF0E4FF, 0x8A5AD8, 0x2A0A5A, 0x08021A);
		tornado(g, 128, 236, 6, 30, 122, 8, new Color(0xE0D0FF), new Color(0xA070FF), new Color(0x1A0A30), 215);
		dragonCoil(g, new Color(0x241038), new Color(0xB080FF));
		Fig f = new Fig(128, 212, 2.5).torso(0, 0).arms(150, 162, -150, -162).legs(12, 4, -12, -4);
		threeSwords(g, f, 164, -164, 104, 14, new Color(0xC090FF), new Color(0xF4ECFF));
	}

	/** Sanzen Sekai (ultime) : passé de l'autre côté, accroupi, trois sabres ; derrière, trois coupes géantes et les rayons. */
	static void sanzenSekai(Graphics2D g) {
		radial(g, 96, 112, 190, new float[] {0f, 0.3f, 0.66f, 1f}, 0xFFFBE8, 0xFFD050, 0xB0600A, 0x2A1402);
		rays(g, 96, 112, 24, 0x55FFF6C0, 0x00FFFFFF);
		lensSlash(g, 4, 34, 188, 214, 16, new Color(0xFF9A1A));
		lensSlash(g, 4, 214, 188, 34, 16, new Color(0xFF9A1A));
		lensSlash(g, 0, 124, 196, 116, 12, new Color(0xFFC040));
		Fig f = new Fig(182, 178, 3.2).side().torso(30, -6).arms(-30, -64, 20, -40).legs(66, 12, -8, -96);
		threeSwords(g, f, -100, -126, 104, 15, new Color(0xFFA020), new Color(0xFFF0C0));
		star(g, 96, 124, 16, 4, WHITE_HOT, new Color(0xFFD040));
	}

	// ================================================================== personnage

	/** Direction d'un angle en degrés dans le dessin : 0 = vers le bas, 90 = vers la droite, 180 = vers le haut. */
	static Point2D.Double dir(double deg) {
		double r = Math.toRadians(deg);
		return new Point2D.Double(Math.sin(r), Math.cos(r));
	}

	static Point2D.Double add(Point2D p, Point2D d, double k) {
		return new Point2D.Double(p.getX() + d.getX() * k, p.getY() + d.getY() * k);
	}

	/** Bloc (largeur w, longueur len) partant de (x, y) dans la direction ang. */
	static Area seg(Point2D p, double ang, double len, double w) {
		Area r = new Area(new Rectangle2D.Double(-w / 2, 0, w, len));
		AffineTransform t = new AffineTransform();
		t.translate(p.getX(), p.getY());
		t.rotate(-Math.toRadians(ang));
		r.transform(t);
		return r;
	}

	/**
	 * Personnage Minecraft articulé (bassin, torse, tête, épaules, coudes, hanches, genoux), en pixels du modèle (u) :
	 * tête 8, torse 8 x 12 (4 de profil), bras et jambes 4 x 12 coupés en deux blocs de 6. Angles absolus des membres
	 * (dir), torse penché de lean degrés vers l'avant (+x). De profil, il regarde vers +x ; mirror() le retourne.
	 * Bras A = bras du premier plan (celui qui tient le sabre).
	 */
	static final class Fig {
		final double hx, hy, u;
		double w = 8, sh = 6, hip = 2, lean, head;
		double aUp, aLo, bUp, bLo, legAT, legAS, legBT, legBS;
		boolean mirror;
		Point2D.Double handA, handB, neck;

		Fig(double hx, double hy, double u) {
			this.hx = hx;
			this.hy = hy;
			this.u = u;
		}

		/** Vue de trois quarts (de profil, un peu tournée vers nous) : torse de 6, épaules et hanches légèrement écartées. */
		Fig side() {
			this.w = 6;
			this.sh = 1.6;
			this.hip = 1;
			return this;
		}

		Fig torso(double lean, double head) {
			this.lean = lean;
			this.head = head;
			return this;
		}

		Fig arms(double aUp, double aLo, double bUp, double bLo) {
			this.aUp = aUp;
			this.aLo = aLo;
			this.bUp = bUp;
			this.bLo = bLo;
			this.solve();
			return this;
		}

		Fig legs(double at, double as, double bt, double bs) {
			this.legAT = at;
			this.legAS = as;
			this.legBT = bt;
			this.legBS = bs;
			return this;
		}

		/** Retourne le personnage (il regarde vers -x) ; à appeler après arms() et legs(). */
		Fig mirror() {
			this.mirror = true;
			this.solve();
			return this;
		}

		double m(double ang) {
			return this.mirror ? -ang : ang;
		}

		Point2D.Double shoulder(double side) {
			Point2D.Double hp = new Point2D.Double(this.hx, this.hy);
			this.neck = add(hp, dir(m(180 - this.lean)), 12 * this.u);
			Point2D.Double s = add(this.neck, dir(m(180 - this.lean)), -1.2 * this.u);
			return add(s, dir(m(90 - this.lean)), side * this.sh * this.u);
		}

		void solve() {
			Point2D.Double sa = shoulder(this.mirror ? -1 : 1), sb = shoulder(this.mirror ? 1 : -1);
			this.handA = add(add(sa, dir(m(this.aUp)), 6 * this.u), dir(m(this.aLo)), 5 * this.u);
			this.handB = add(add(sb, dir(m(this.bUp)), 6 * this.u), dir(m(this.bLo)), 5 * this.u);
		}

		Area limb(Point2D start, double up, double lo, double l2) {
			Area a = seg(start, m(up), 6.4 * this.u, 4 * this.u);
			Point2D.Double j = add(start, dir(m(up)), 6 * this.u);
			Area sq = seg(add(j, dir(m(up)), -2 * this.u), m(up), 4 * this.u, 4 * this.u);
			a.add(sq);
			a.add(seg(add(j, dir(m(lo)), -0.4 * this.u), m(lo), l2 * this.u, 4 * this.u));
			return a;
		}

		Area build() {
			solve();
			Point2D.Double hp = new Point2D.Double(this.hx, this.hy);
			Area a = new Area(seg(add(hp, dir(m(180 - this.lean)), -0.6 * this.u), m(180 - this.lean), 12.6 * this.u, this.w * this.u));
			// tête : cube de 8, posé sur le cou, inclinée de head degrés (vers l'avant si > 0)
			Point2D.Double hc = add(this.neck, dir(m(180 - this.lean - this.head)), 4 * this.u);
			Area hd = new Area(new Rectangle2D.Double(-4 * this.u, -4 * this.u, 8 * this.u, 8 * this.u));
			AffineTransform t = new AffineTransform();
			t.translate(hc.x, hc.y);
			t.rotate(Math.toRadians(m(this.lean + this.head)));
			hd.transform(t);
			a.add(hd);
			a.add(limb(shoulder(1), this.mirror ? this.bUp : this.aUp, this.mirror ? this.bLo : this.aLo, 6.6));
			a.add(limb(shoulder(-1), this.mirror ? this.aUp : this.bUp, this.mirror ? this.aLo : this.bLo, 6.6));
			Point2D.Double ha = add(hp, dir(m(90 - this.lean)), this.hip * this.u), hb = add(hp, dir(m(90 - this.lean)), -this.hip * this.u);
			a.add(limb(ha, this.legAT, this.legAS, 6.4));
			a.add(limb(hb, this.legBT, this.legBS, 6.4));
			return a;
		}
	}

	/** Lame (forme) et fil (ligne claire du tranchant). */
	static final class Blade {
		Area shape;
		Path2D edge;

		void edge(Graphics2D g, Color c) {
			g.setColor(c);
			g.setStroke(stroke(1.6));
			g.draw(this.edge);
		}
	}

	/**
	 * Katana tenu en (hand) : poignée en arrière de la main, garde, lame courbe de len pixels du modèle dans la direction
	 * ang (angle dir), légère courbure (sori) vers le dos.
	 */
	static Blade katana(Point2D hand, double ang, double len, double u) {
		Point2D.Double d = dir(ang), n = dir(ang + 90);
		Point2D.Double tsuba = add(hand, d, 2.2 * u);
		Area a = seg(add(hand, d, -3.4 * u), ang, 5.6 * u, 1.9 * u);
		a.add(seg(add(tsuba, d, -0.5 * u), ang, 1.0 * u, 3.6 * u));
		int N = 18;
		Path2D blade = new Path2D.Double(), edge = new Path2D.Double();
		double[][] spine = new double[N + 1][2], cut = new double[N + 1][2];
		for (int i = 0; i <= N; i++) {
			double s = i / (double) N, along = 0.4 * u + s * len * u, sori = Math.sin(s * Math.PI * 0.9) * 0.9 * u * s;
			double half = (s < 0.86 ? 0.8 - 0.18 * s : 0.8 * (1 - s) / 0.14 * 0.85) * u;
			Point2D.Double c = add(add(tsuba, d, along), n, sori);
			spine[i] = new double[] {c.x + n.x * half, c.y + n.y * half};
			cut[i] = new double[] {c.x - n.x * half, c.y - n.y * half};
		}
		blade.moveTo(spine[0][0], spine[0][1]);
		for (int i = 1; i <= N; i++) blade.lineTo(spine[i][0], spine[i][1]);
		for (int i = N; i >= 0; i--) blade.lineTo(cut[i][0], cut[i][1]);
		blade.closePath();
		a.add(new Area(blade));
		edge.moveTo(cut[1][0] + n.x * 0.5, cut[1][1] + n.y * 0.5);
		for (int i = 2; i < N; i++) edge.lineTo(cut[i][0] + n.x * 0.5, cut[i][1] + n.y * 0.5);
		Blade b = new Blade();
		b.shape = a;
		b.edge = edge;
		return b;
	}

	/** Bouche du fourreau (koiguchi) sous la main qui tient la poignée, la poignée pointant vers hiltAng. */
	static Point2D sheathe(Fig f, Point2D hand, double hiltAng) {
		return add(hand, dir(f.m(hiltAng)), -1.6 * f.u);
	}

	/** Poignée et garde d'un sabre rengainé, depuis la bouche du fourreau k. */
	static Area hilt(Point2D k, double ang, double u) {
		Area a = seg(k, ang, 5.4 * u, 1.9 * u);
		a.add(seg(add(k, dir(ang), 0.2 * u), ang, 1.0 * u, 3.6 * u));
		return a;
	}

	/** Fourreau : long étui légèrement courbe depuis la bouche k. */
	static Area saya(Point2D k, double ang, double len, double u) {
		Area a = seg(k, ang, len * u, 2.2 * u);
		a.add(new Area(new Ellipse2D.Double(add(k, dir(ang), len * u).x - 1.1 * u, add(k, dir(ang), len * u).y - 1.1 * u, 2.2 * u, 2.2 * u)));
		return a;
	}

	/** Ombre noire avec halo coloré et liseré clair (comme la silhouette de MakeGalaxyIcon). */
	static void ink(Graphics2D g, Area all, Color glowC, Color rim, int r) {
		glow(g, all, r, glowC, 0.85f);
		g.setColor(rim);
		g.setStroke(stroke(3.2));
		g.draw(all);
		g.setColor(INK);
		g.fill(all);
	}

	// ================================================================== effets

	static void radial(Graphics2D g, double cx, double cy, float r, float[] f, int... cols) {
		Color[] c = new Color[cols.length];
		for (int i = 0; i < cols.length; i++) c[i] = new Color(cols[i]);
		g.setPaint(new RadialGradientPaint(new Point2D.Double(cx, cy), r, f, c));
		g.fillRect(0, 0, BIG, BIG);
	}

	/** Rayons d'impact alternés autour de (cx, cy). */
	static void rays(Graphics2D g, double cx, double cy, int n, int argbA, int argbB) {
		for (int i = 0; i < n; i++) {
			double a0 = i * 2 * Math.PI / n + 0.06, a1 = a0 + Math.PI / n * (0.6 + rng.nextDouble() * 0.5);
			Path2D p = new Path2D.Double();
			p.moveTo(cx, cy);
			p.lineTo(cx + Math.cos(a0) * 300, cy + Math.sin(a0) * 300);
			p.lineTo(cx + Math.cos(a1) * 300, cy + Math.sin(a1) * 300);
			p.closePath();
			g.setColor(new Color(i % 2 == 0 ? argbA : argbB, true));
			g.fill(p);
		}
	}

	/** Traits de vitesse fins dans une direction (dx, dy). */
	static void speedLines(Graphics2D g, double x0, double y0, double dx, double dy, int n, int argb) {
		double l = Math.hypot(dx, dy);
		dx /= l;
		dy /= l;
		g.setColor(new Color(argb, true));
		for (int i = 0; i < n; i++) {
			double ox = 20 + rng.nextDouble() * 216, oy = 30 + rng.nextDouble() * 190, len = 26 + rng.nextDouble() * 50;
			g.setStroke(stroke(1.2 + rng.nextDouble() * 1.6));
			g.draw(new Line2D.Double(ox, oy, ox + dx * len, oy + dy * len));
		}
	}

	/** Coupe droite en lentille (fine aux bouts), cœur blanc et halo. */
	static void lensSlash(Graphics2D g, double x0, double y0, double x1, double y1, double w, Color glowC) {
		double dx = x1 - x0, dy = y1 - y0, l = Math.hypot(dx, dy), nx = -dy / l, ny = dx / l;
		Path2D p = new Path2D.Double();
		int N = 24;
		for (int i = 0; i <= N; i++) {
			double t = i / (double) N, h = w / 2 * Math.pow(Math.sin(Math.PI * t), 0.7) * (0.65 + 0.35 * t);
			double x = x0 + dx * t + nx * h, y = y0 + dy * t + ny * h;
			if (i == 0) p.moveTo(x, y);
			else p.lineTo(x, y);
		}
		for (int i = N; i >= 0; i--) {
			double t = i / (double) N, h = w / 2 * Math.pow(Math.sin(Math.PI * t), 0.7) * (0.65 + 0.35 * t);
			p.lineTo(x0 + dx * t - nx * h, y0 + dy * t - ny * h);
		}
		p.closePath();
		glow(g, p, 22, glowC, 1.0f);
		glow(g, p, 8, WHITE_HOT, 0.9f);
		g.setColor(WHITE_HOT);
		g.fill(p);
	}

	/** Croissant : arc de rayon r autour de (cx, cy), de a0 à a1 degrés (sens horaire), épais au milieu. */
	static void crescent(Graphics2D g, double cx, double cy, double r, double a0, double a1, double w, Color c, int alpha) {
		Path2D p = new Path2D.Double();
		int N = 40;
		for (int i = 0; i <= N; i++) {
			double t = i / (double) N, a = Math.toRadians(a0 + (a1 - a0) * t);
			double x = cx + Math.cos(a) * r, y = cy + Math.sin(a) * r;
			if (i == 0) p.moveTo(x, y);
			else p.lineTo(x, y);
		}
		for (int i = N; i >= 0; i--) {
			double t = i / (double) N, a = Math.toRadians(a0 + (a1 - a0) * t), rr = r - w * Math.pow(Math.sin(Math.PI * t), 0.8) * (0.4 + 0.6 * t);
			p.lineTo(cx + Math.cos(a) * rr, cy + Math.sin(a) * rr);
		}
		p.closePath();
		glow(g, p, 18, new Color(0x9CC8FF), alpha / 255f);
		g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), alpha));
		g.fill(p);
	}

	/**
	 * Spirale d'air comprimé : brins hélicoïdaux autour de l'axe (x0, y0) → (x1, y1), rayon r0 → r1, turns tours ;
	 * brins de devant épais et clairs, de derrière fins ; anneaux de compression ; halo.
	 */
	static void helix(Graphics2D g, double x0, double y0, double x1, double y1, double r0, double r1, double turns, int strands, Color core, Color glowC) {
		double dx = x1 - x0, dy = y1 - y0, l = Math.hypot(dx, dy), nx = -dy / l, ny = dx / l;
		Path2D env = new Path2D.Double();
		int N = 120;
		for (int i = 0; i <= N; i++) {
			double t = i / (double) N, r = r0 + (r1 - r0) * t;
			double x = x0 + dx * t + nx * r, y = y0 + dy * t + ny * r;
			if (i == 0) env.moveTo(x, y);
			else env.lineTo(x, y);
		}
		for (int i = N; i >= 0; i--) {
			double t = i / (double) N, r = r0 + (r1 - r0) * t;
			env.lineTo(x0 + dx * t - nx * r, y0 + dy * t - ny * r);
		}
		env.closePath();
		glow(g, env, 26, glowC, 0.6f);
		g.setColor(new Color(glowC.getRed(), glowC.getGreen(), glowC.getBlue(), 60));
		g.fill(env);
		// spire vue de biais : chaque tour est une boucle penchée (avance le long de l'axe avec sin(th)), le devant
		// (sin > 0) épais et clair, l'arrière fin et pâle, dessiné d'abord
		double ax = dx / l, ay = dy / l;
		for (int pass = 0; pass < 2; pass++) {
			for (int s = 0; s < strands; s++) {
				double ph = s * 2 * Math.PI / strands;
				for (int i = 0; i < N; i++) {
					double t0 = i / (double) N, t1 = (i + 1) / (double) N;
					double th = ph + 2 * Math.PI * turns * t0, depth = Math.sin(th);
					if ((pass == 0) != (depth < 0)) continue;
					double rA = r0 + (r1 - r0) * t0, rB = r0 + (r1 - r0) * t1, thB = ph + 2 * Math.PI * turns * t1;
					double xa = x0 + dx * t0 + nx * rA * Math.cos(th) + ax * rA * 0.55 * Math.sin(th);
					double ya = y0 + dy * t0 + ny * rA * Math.cos(th) + ay * rA * 0.55 * Math.sin(th);
					double xb = x0 + dx * t1 + nx * rB * Math.cos(thB) + ax * rB * 0.55 * Math.sin(thB);
					double yb = y0 + dy * t1 + ny * rB * Math.cos(thB) + ay * rB * 0.55 * Math.sin(thB);
					double wdt = (3.5 + 9 * t0) * (depth < 0 ? 0.35 : 0.55 + 0.45 * depth);
					int al = (int) (depth < 0 ? 100 : 255);
					if (depth >= 0) {
						// liseré plus sombre sous le brin de devant : il se détache du fond clair
						g.setColor(new Color(glowC.getRed() / 3, glowC.getGreen() / 2, glowC.getBlue() / 2, 110));
						g.setStroke(stroke(wdt + 3));
						g.draw(new Line2D.Double(xa, ya, xb, yb));
					}
					g.setColor(new Color(core.getRed(), core.getGreen(), core.getBlue(), Math.min(255, al)));
					g.setStroke(stroke(wdt));
					g.draw(new Line2D.Double(xa, ya, xb, yb));
				}
			}
		}
		// pointe : tête de la spirale, ogive blanche
		AffineTransform tip = new AffineTransform();
		tip.translate(x1, y1);
		tip.rotate(Math.atan2(dy, dx));
		Shape nose = tip.createTransformedShape(new Ellipse2D.Double(-r1 * 0.5, -r1 * 0.8, r1 * 0.9, r1 * 1.6));
		glow(g, nose, 16, glowC, 0.8f);
		g.setColor(new Color(core.getRed(), core.getGreen(), core.getBlue(), 150));
		g.fill(nose);
		// anneaux de compression (ellipses vues de biais), plus grands vers l'avant
		double ang = Math.atan2(dy, dx);
		for (double t : new double[] {0.35, 0.65, 0.92}) {
			double r = r0 + (r1 - r0) * t, cx = x0 + dx * t, cy = y0 + dy * t;
			AffineTransform at = new AffineTransform();
			at.translate(cx, cy);
			at.rotate(ang);
			Shape e = at.createTransformedShape(new Ellipse2D.Double(-r * 0.28, -r, r * 0.56, 2 * r));
			g.setColor(new Color(core.getRed(), core.getGreen(), core.getBlue(), 150));
			g.setStroke(stroke(1.6 + 2 * t));
			g.draw(e);
		}
	}

	/** Étoile d'éclat (n branches) : halo, branches dorées, cœur blanc. */
	static void star(Graphics2D g, double x, double y, double r, int n, Color core, Color glowC) {
		Path2D p = new Path2D.Double();
		for (int i = 0; i < 2 * n; i++) {
			double a = i * Math.PI / n - Math.PI / 2, rr = i % 2 == 0 ? r : r * 0.22;
			double px = x + Math.cos(a) * rr, py = y + Math.sin(a) * rr;
			if (i == 0) p.moveTo(px, py);
			else p.lineTo(px, py);
		}
		p.closePath();
		glow(g, new Ellipse2D.Double(x - r * 0.7, y - r * 0.7, r * 1.4, r * 1.4), (int) Math.max(8, r), glowC, 1.0f);
		g.setColor(glowC);
		g.setStroke(stroke(3));
		g.draw(p);
		g.setColor(core);
		g.fill(p);
	}

	static void ringWave(Graphics2D g, double x, double y, double r, double w, Color c) {
		Shape e = new Ellipse2D.Double(x - r, y - r, 2 * r, 2 * r);
		glow(g, stroke(w + 3).createStrokedShape(e), 8, c, 0.6f);
		g.setColor(c);
		g.setStroke(stroke(w));
		g.draw(e);
	}

	/** Étincelles métalliques : traits courts qui partent de (x, y). */
	static void sparks(Graphics2D g, double x, double y, int n, double len, Color c) {
		for (int i = 0; i < n; i++) {
			double a = rng.nextDouble() * 2 * Math.PI, r0 = 14 + rng.nextDouble() * 8, r1 = r0 + len * (0.4 + rng.nextDouble() * 0.6);
			g.setColor(c);
			g.setStroke(stroke(1.6 + rng.nextDouble() * 1.4));
			g.draw(new Line2D.Double(x + Math.cos(a) * r0, y + Math.sin(a) * r0, x + Math.cos(a) * r1, y + Math.sin(a) * r1));
		}
	}

	/** Sol sombre sous la ligne d'horizon y. */
	static void ground(Graphics2D g, double y, int top, int bottom) {
		Path2D land = new Path2D.Double();
		land.moveTo(0, BIG);
		land.lineTo(0, y);
		for (int x = 0; x <= BIG; x += 8) land.lineTo(x, y + Math.sin(x * 0.07) * 1.5 + rng.nextDouble() * 2);
		land.lineTo(BIG, BIG);
		land.closePath();
		g.setPaint(new GradientPaint(0, (float) y, new Color(top), 0, BIG, new Color(bottom)));
		g.fill(land);
	}

	/** Forme irrégulière (rocher) : n sommets autour de (cx, cy), rayons rx, ry, irrégularité jit. */
	static Path2D blob(double cx, double cy, double rx, double ry, int n, double jit) {
		Path2D p = new Path2D.Double();
		for (int i = 0; i < n; i++) {
			double a = i * 2 * Math.PI / n, k = 1 + (rng.nextDouble() - 0.5) * 2 * jit;
			double x = cx + Math.cos(a) * rx * k, y = cy + Math.sin(a) * ry * k;
			if (i == 0) p.moveTo(x, y);
			else p.lineTo(x, y);
		}
		p.closePath();
		return p;
	}

	/** Bloc cubique de roche (faces éclairée, ombrée, sombre). */
	static void cube(Graphics2D g, double x, double y, double s, double rot) {
		AffineTransform t = new AffineTransform();
		t.translate(x, y);
		t.rotate(rot);
		double h = s * 0.5;
		Path2D top = poly(0, -s, s, -h, 0, 0, -s, -h), left = poly(-s, -h, 0, 0, 0, s, -s, h), right = poly(s, -h, 0, 0, 0, s, s, h);
		Area all = new Area(top);
		all.add(new Area(left));
		all.add(new Area(right));
		all.transform(t);
		g.setColor(new Color(0x0A0504));
		g.setStroke(stroke(2.5));
		g.draw(all);
		g.setColor(new Color(0xD8A070));
		g.fill(t.createTransformedShape(top));
		g.setColor(new Color(0x6A3E24));
		g.fill(t.createTransformedShape(left));
		g.setColor(new Color(0x2E180C));
		g.fill(t.createTransformedShape(right));
	}

	static Path2D poly(double... xy) {
		Path2D p = new Path2D.Double();
		p.moveTo(xy[0], xy[1]);
		for (int i = 2; i < xy.length; i += 2) p.lineTo(xy[i], xy[i + 1]);
		p.closePath();
		return p;
	}

	/** Langue de flamme en goutte, pointe vers le haut (inclinée de lean), dégradé base → pointe. */
	static void flame(Graphics2D g, double x, double y, double h, double w, double lean, Color outer, Color mid, Color core) {
		Path2D p = new Path2D.Double();
		double tx = x + Math.sin(lean) * h, ty = y - Math.cos(lean) * h;
		p.moveTo(x - w / 2, y);
		p.curveTo(x - w * 0.7, y - h * 0.45, tx - w * 0.15, ty + h * 0.35, tx, ty);
		p.curveTo(tx + w * 0.3, ty + h * 0.4, x + w * 0.75, y - h * 0.4, x + w / 2, y);
		p.closePath();
		glow(g, p, 10, outer, 0.7f);
		g.setPaint(new GradientPaint((float) x, (float) y, mid, (float) tx, (float) ty, new Color(outer.getRed(), outer.getGreen(), outer.getBlue(), 200)));
		g.fill(p);
		Path2D c = new Path2D.Double();
		double ch = h * 0.45;
		c.moveTo(x - w * 0.22, y);
		c.quadTo(x - w * 0.1, y - ch * 0.8, x + Math.sin(lean) * ch, y - ch);
		c.quadTo(x + w * 0.2, y - ch * 0.6, x + w * 0.22, y);
		c.closePath();
		g.setColor(core);
		g.fill(c);
	}

	/** Lion spectral vu de face : crinière en étoile, face, yeux blancs farouches, museau. */
	static void lion(Graphics2D g, double cx, double cy, double s, Color c, int alpha) {
		Path2D mane = new Path2D.Double();
		int n = 15;
		for (int i = 0; i < 2 * n; i++) {
			double a = i * Math.PI / n - Math.PI / 2, r = (i % 2 == 0 ? s : s * 0.72) * (1 + (rng.nextDouble() - 0.5) * 0.12);
			double x = cx + Math.cos(a) * r, y = cy + Math.sin(a) * r * 0.95;
			if (i == 0) mane.moveTo(x, y);
			else mane.lineTo(x, y);
		}
		mane.closePath();
		// crinière plus chaude (orangée) que la face, pour que la tête de lion se lise même en 16 px
		Color maneC = new Color((c.getRed() + 0xFF) / 2, (c.getGreen() + 0x8A) / 2, (c.getBlue() + 0x20) / 2, (int) (alpha * 0.8));
		glow(g, mane, 20, c, alpha / 255f * 0.8f);
		g.setColor(maneC);
		g.fill(mane);
		Area face = new Area(new Ellipse2D.Double(cx - s * 0.46, cy - s * 0.48, s * 0.92, s * 0.98));
		face.add(new Area(new Ellipse2D.Double(cx - s * 0.56, cy - s * 0.6, s * 0.26, s * 0.26)));
		face.add(new Area(new Ellipse2D.Double(cx + s * 0.3, cy - s * 0.6, s * 0.26, s * 0.26)));
		g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), alpha));
		g.fill(face);
		// yeux en amande inclinés (farouches), museau sombre
		Color dark = new Color(0x5A1A08);
		g.setColor(dark);
		g.fill(poly(cx - s * 0.34, cy - s * 0.16, cx - s * 0.08, cy - s * 0.06, cx - s * 0.3, cy - s * 0.02));
		g.fill(poly(cx + s * 0.34, cy - s * 0.16, cx + s * 0.08, cy - s * 0.06, cx + s * 0.3, cy - s * 0.02));
		g.fill(poly(cx - s * 0.13, cy + s * 0.14, cx + s * 0.13, cy + s * 0.14, cx, cy + s * 0.27));
		g.setStroke(stroke(Math.max(1.6, s * 0.04)));
		g.draw(new Line2D.Double(cx, cy + s * 0.27, cx, cy + s * 0.36));
		g.draw(new Arc2D.Double(cx - s * 0.22, cy + s * 0.22, s * 0.22, s * 0.2, 180, 90, Arc2D.OPEN));
		g.draw(new Arc2D.Double(cx, cy + s * 0.22, s * 0.22, s * 0.2, 270, 90, Arc2D.OPEN));
	}

	/** Ogre spectral (Baki) : tête large, deux cornes recourbées, yeux blancs, crocs. */
	static void oni(Graphics2D g, double cx, double cy, double s, Color c, int alpha) {
		Area head = new Area(new Ellipse2D.Double(cx - s * 0.55, cy - s * 0.5, s * 1.1, s * 1.05));
		Path2D hl = new Path2D.Double();
		hl.moveTo(cx - s * 0.42, cy - s * 0.3);
		hl.quadTo(cx - s * 0.95, cy - s * 0.7, cx - s * 0.78, cy - s * 1.25);
		hl.quadTo(cx - s * 0.55, cy - s * 0.75, cx - s * 0.12, cy - s * 0.45);
		hl.closePath();
		Path2D hr = new Path2D.Double();
		hr.moveTo(cx + s * 0.42, cy - s * 0.3);
		hr.quadTo(cx + s * 0.95, cy - s * 0.7, cx + s * 0.78, cy - s * 1.25);
		hr.quadTo(cx + s * 0.55, cy - s * 0.75, cx + s * 0.12, cy - s * 0.45);
		hr.closePath();
		head.add(new Area(hl));
		head.add(new Area(hr));
		glow(g, head, 22, c, alpha / 255f);
		g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) (alpha * 0.6)));
		g.fill(head);
		g.setColor(new Color(0xFFF4E0));
		g.fill(poly(cx - s * 0.4, cy - s * 0.14, cx - s * 0.08, cy - s * 0.02, cx - s * 0.34, cy + s * 0.04));
		g.fill(poly(cx + s * 0.4, cy - s * 0.14, cx + s * 0.08, cy - s * 0.02, cx + s * 0.34, cy + s * 0.04));
		Color dark = new Color(0x3A0804);
		g.setColor(dark);
		g.fill(new Ellipse2D.Double(cx - s * 0.3, cy + s * 0.16, s * 0.6, s * 0.26));
		g.setColor(new Color(0xFFF4E0));
		g.fill(poly(cx - s * 0.22, cy + s * 0.18, cx - s * 0.12, cy + s * 0.18, cx - s * 0.17, cy + s * 0.32));
		g.fill(poly(cx + s * 0.22, cy + s * 0.18, cx + s * 0.12, cy + s * 0.18, cx + s * 0.17, cy + s * 0.32));
	}

	/**
	 * Dragon de flammes bleues : corps qui monte du bas, le long du bord gauche, tête en haut à gauche,
	 * gueule ouverte tournée vers la droite (il plonge avec le personnage), cornes, œil blanc, flammes le long du dos.
	 */
	static void dragon(Graphics2D g) {
		double[][] cp = {{170, 244}, {70, 240}, {10, 186}, {28, 132}, {42, 88}, {14, 34}, {70, 50}};
		List<double[]> pts = new ArrayList<>();
		for (int seg = 0; seg + 3 < cp.length; seg += 3) {
			for (int i = 0; i <= 30; i++) {
				double t = i / 30.0, a = (1 - t) * (1 - t) * (1 - t), b = 3 * (1 - t) * (1 - t) * t, c = 3 * (1 - t) * t * t, d = t * t * t;
				pts.add(new double[] {a * cp[seg][0] + b * cp[seg + 1][0] + c * cp[seg + 2][0] + d * cp[seg + 3][0],
						a * cp[seg][1] + b * cp[seg + 1][1] + c * cp[seg + 2][1] + d * cp[seg + 3][1]});
			}
		}
		int n = pts.size();
		Path2D body = new Path2D.Double();
		double[][] L = new double[n][2], R = new double[n][2];
		for (int i = 0; i < n; i++) {
			double[] p = pts.get(i), q = pts.get(Math.min(n - 1, i + 1)), o = pts.get(Math.max(0, i - 1));
			double tx = q[0] - o[0], ty = q[1] - o[1], tl = Math.hypot(tx, ty);
			double w = 3 + 12 * Math.pow(i / (double) n, 0.6);
			L[i] = new double[] {p[0] - ty / tl * w, p[1] + tx / tl * w};
			R[i] = new double[] {p[0] + ty / tl * w, p[1] - tx / tl * w};
		}
		body.moveTo(L[0][0], L[0][1]);
		for (int i = 1; i < n; i++) body.lineTo(L[i][0], L[i][1]);
		for (int i = n - 1; i >= 0; i--) body.lineTo(R[i][0], R[i][1]);
		body.closePath();
		// tête dans son repère (x vers l'avant = sens du corps à son extrémité, y vers le bas de la tête)
		double[] h = pts.get(n - 1), hp = pts.get(n - 4);
		AffineTransform ht = new AffineTransform();
		ht.translate(h[0], h[1]);
		ht.rotate(Math.atan2(h[1] - hp[1], h[0] - hp[0]));
		ht.scale(1.25, 1.25);
		Area head = new Area(poly(-12, -13, 10, -16, 30, -11, 44, -4, 44, 1, 20, 1, -2, 5, -12, 10));   // crâne et mâchoire haute
		head.add(new Area(poly(-6, 8, 14, 7, 38, 18, 36, 22, 12, 17, -10, 14)));                             // mâchoire basse ouverte
		head.add(new Area(poly(-8, -12, -40, -30, -30, -14)));                                                // cornes
		head.add(new Area(poly(2, -15, -24, -38, -14, -15)));
		head.transform(ht);
		Area all = new Area(body);
		all.add(head);
		glow(g, all, 24, new Color(0x2A7AFF), 0.95f);
		g.setColor(new Color(0x0A1A60));
		g.setStroke(stroke(3.5));
		g.draw(all);
		g.setPaint(new GradientPaint(30, 220, new Color(0x1A4ACC), 200, 50, new Color(0x7AD8FF)));
		g.fill(all);
		for (int i = 6; i < n - 4; i += 6) {
			double[] p = R[i];
			double[] q = pts.get(i);
			double lean = Math.atan2(p[0] - q[0], -(p[1] - q[1]));
			flame(g, p[0], p[1], 14 + 10 * i / (double) n, 7, lean, new Color(0x2A7AFF), new Color(0x9AE6FF), new Color(0xE8FAFF));
		}
		// œil, crocs, flamme qui sort de la gueule
		Point2D.Double eye = new Point2D.Double(), f0 = new Point2D.Double();
		ht.transform(new Point2D.Double(12, -8), eye);
		ht.transform(new Point2D.Double(40, 10), f0);
		g.setColor(WHITE_HOT);
		g.fill(new Ellipse2D.Double(eye.x - 4, eye.y - 3, 8, 6));
		g.fill(ht.createTransformedShape(poly(26, 1, 30, 1, 28, 6)));
		g.fill(ht.createTransformedShape(poly(34, 1, 38, 1, 36, 5)));
		double ang = Math.atan2(h[1] - hp[1], h[0] - hp[0]);
		flame(g, f0.x, f0.y, 30, 14, ang + Math.PI / 2, new Color(0x2A7AFF), new Color(0x9AE6FF), WHITE_HOT);
	}

	/** Renard de feu follet (Homura Saki) : tête de profil faite de flammes, grandes oreilles, museau pointu. */
	static void foxFire(Graphics2D g, double cx, double cy, double s) {
		Path2D head = poly(cx - s * 0.7, cy + s * 0.15, cx - s * 0.55, cy - s * 0.35, cx - s * 0.5, cy - s * 1.0, cx - s * 0.2, cy - s * 0.45,
				cx + s * 0.05, cy - s * 0.95, cx + s * 0.2, cy - s * 0.35, cx + s * 0.95, cy + s * 0.1, cx + s * 0.25, cy + s * 0.32,
				cx - s * 0.1, cy + s * 0.6, cx - s * 0.55, cy + s * 0.55);
		glow(g, head, 30, new Color(0xFF5AC8), 1.0f);
		// flammes qui s'échappent vers l'arrière (gauche), derrière la tête
		for (int i = 0; i < 7; i++) {
			double fx = cx - s * 0.9 + rng.nextDouble() * s * 0.7, fy = cy + s * 0.45 - rng.nextDouble() * s * 0.5;
			flame(g, fx, fy, s * (0.45 + rng.nextDouble() * 0.4), s * 0.2, -0.9 + rng.nextDouble() * 0.4, new Color(0xFF4AB8),
					new Color(0xFFB060), new Color(0xFFF0D0));
		}
		g.setColor(new Color(0x6A0A6A));
		g.setStroke(stroke(4));
		g.draw(head);
		g.setPaint(new GradientPaint((float) (cx - s), (float) (cy + s * 0.6), new Color(0xFFA040), (float) (cx + s * 0.6), (float) (cy - s),
				new Color(0xF070FF)));
		g.fill(head);
		// reflet clair du front et de l'oreille
		g.setColor(new Color(0xFFE0F8));
		g.setStroke(stroke(3));
		g.draw(new Line2D.Double(cx - s * 0.45, cy - s * 0.85, cx - s * 0.3, cy - s * 0.45));
		g.draw(new Line2D.Double(cx + s * 0.25, cy - s * 0.25, cx + s * 0.7, cy + s * 0.02));
		g.setColor(WHITE_HOT);
		g.fill(poly(cx + s * 0.18, cy - s * 0.12, cx + s * 0.42, cy - s * 0.02, cx + s * 0.2, cy + s * 0.02));
	}

	/** Faucon spectral de face, ailes déployées en V (plumes en dents de scie), queue en éventail, bec crochu. */
	static void hawk(Graphics2D g, double cx, double cy, double s, Color c, int alpha) {
		Area all = new Area();
		double[] wing = {0.06, -0.08, 0.34, -0.44, 0.7, -0.62, 1.0, -0.58, 0.95, -0.42, 0.86, -0.36, 0.86, -0.24, 0.76, -0.2, 0.73, -0.1,
				0.63, -0.08, 0.58, 0.0, 0.5, 0.0, 0.42, 0.07, 0.34, 0.05, 0.26, 0.12, 0.18, 0.1, 0.08, 0.16};
		for (int side = -1; side <= 1; side += 2) {
			double[] p = new double[wing.length];
			for (int i = 0; i < wing.length; i += 2) {
				p[i] = cx + side * wing[i] * s;
				p[i + 1] = cy + wing[i + 1] * s;
			}
			all.add(new Area(poly(p)));
		}
		all.add(new Area(new Ellipse2D.Double(cx - s * 0.12, cy - s * 0.22, s * 0.24, s * 0.56)));
		all.add(new Area(new Ellipse2D.Double(cx - s * 0.1, cy - s * 0.38, s * 0.2, s * 0.2)));
		all.add(new Area(poly(cx - s * 0.08, cy + s * 0.28, cx + s * 0.08, cy + s * 0.28, cx + s * 0.2, cy + s * 0.58, cx - s * 0.2, cy + s * 0.58)));
		glow(g, all, 20, c, alpha / 255f * 0.9f);
		g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) (alpha * 0.62)));
		g.fill(all);
		Color dark = new Color(0x0E3A5A);
		g.setColor(new Color(dark.getRed(), dark.getGreen(), dark.getBlue(), 150));
		g.setStroke(stroke(Math.max(1.4, s * 0.02)));
		for (int side = -1; side <= 1; side += 2) {
			for (int i = 0; i < 4; i++) {
				double tx = 0.95 - i * 0.2, ty = -0.4 + i * 0.12;
				g.draw(new Line2D.Double(cx + side * s * 0.14, cy - s * 0.02, cx + side * s * tx * 0.92, cy + s * ty));
			}
		}
		g.setColor(new Color(0xFFD34D));
		g.fill(poly(cx - s * 0.04, cy - s * 0.24, cx + s * 0.04, cy - s * 0.24, cx, cy - s * 0.14));
		g.setColor(dark);
		g.fill(poly(cx - s * 0.08, cy - s * 0.31, cx - s * 0.02, cy - s * 0.28, cx - s * 0.07, cy - s * 0.26));
		g.fill(poly(cx + s * 0.08, cy - s * 0.31, cx + s * 0.02, cy - s * 0.28, cx + s * 0.07, cy - s * 0.26));
	}

	/** Rhinocéros spectral de profil (tourné vers la droite) : grande corne sur le nez, petite corne, oreille, plis. */
	static void rhino(Graphics2D g, double cx, double cy, double s, Color c, int alpha) {
		Area head = new Area(poly(cx - s * 0.75, cy - s * 0.2, cx - s * 0.25, cy - s * 0.45, cx + s * 0.3, cy - s * 0.32, cx + s * 0.78, cy + s * 0.02,
				cx + s * 0.74, cy + s * 0.34, cx + s * 0.25, cy + s * 0.46, cx - s * 0.5, cy + s * 0.42, cx - s * 0.85, cy + s * 0.12));
		Path2D horn = new Path2D.Double();
		horn.moveTo(cx + s * 0.44, cy - s * 0.14);
		horn.quadTo(cx + s * 0.78, cy - s * 0.34, cx + s * 0.92, cy - s * 0.86);
		horn.quadTo(cx + s * 0.96, cy - s * 0.3, cx + s * 0.76, cy + s * 0.02);
		horn.closePath();
		head.add(new Area(horn));
		head.add(new Area(poly(cx + s * 0.12, cy - s * 0.34, cx + s * 0.32, cy - s * 0.7, cx + s * 0.4, cy - s * 0.24)));
		head.add(new Area(poly(cx - s * 0.48, cy - s * 0.3, cx - s * 0.66, cy - s * 0.78, cx - s * 0.3, cy - s * 0.4)));
		glow(g, head, 22, c, alpha / 255f);
		g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) (alpha * 0.62)));
		g.fill(head);
		Color dark = new Color(0x4A2A08);
		g.setColor(dark);
		g.fill(poly(cx - s * 0.02, cy - s * 0.12, cx + s * 0.18, cy - s * 0.06, cx + s * 0.0, cy - s * 0.0));
		g.setStroke(stroke(Math.max(1.6, s * 0.035)));
		g.draw(new Arc2D.Double(cx - s * 0.5, cy - s * 0.2, s * 0.3, s * 0.5, 280, 140, Arc2D.OPEN));
		g.draw(new Arc2D.Double(cx - s * 0.66, cy - s * 0.16, s * 0.3, s * 0.5, 280, 140, Arc2D.OPEN));
		g.draw(new Line2D.Double(cx + s * 0.5, cy + s * 0.3, cx + s * 0.72, cy + s * 0.26));
	}

	/** Ours démon de face (Nigiri Maguma) : oreilles rondes, petites cornes, yeux furieux, museau clair, gueule et crocs. */
	static void bear(Graphics2D g, double cx, double cy, double s, Color c, int alpha) {
		Area head = new Area(new Ellipse2D.Double(cx - s * 0.62, cy - s * 0.5, s * 1.24, s * 1.08));
		head.add(new Area(new Ellipse2D.Double(cx - s * 0.74, cy - s * 0.74, s * 0.44, s * 0.44)));
		head.add(new Area(new Ellipse2D.Double(cx + s * 0.3, cy - s * 0.74, s * 0.44, s * 0.44)));
		head.add(new Area(poly(cx - s * 0.28, cy - s * 0.42, cx - s * 0.2, cy - s * 0.94, cx - s * 0.08, cy - s * 0.46)));
		head.add(new Area(poly(cx + s * 0.28, cy - s * 0.42, cx + s * 0.2, cy - s * 0.94, cx + s * 0.08, cy - s * 0.46)));
		glow(g, head, 22, c, alpha / 255f);
		g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) (alpha * 0.6)));
		g.fill(head);
		g.setColor(new Color(0xFFF0E0));
		g.fill(new Ellipse2D.Double(cx - s * 0.32, cy + s * 0.0, s * 0.64, s * 0.48));
		g.fill(poly(cx - s * 0.44, cy - s * 0.2, cx - s * 0.1, cy - s * 0.06, cx - s * 0.36, cy - s * 0.02));
		g.fill(poly(cx + s * 0.44, cy - s * 0.2, cx + s * 0.1, cy - s * 0.06, cx + s * 0.36, cy - s * 0.02));
		Color dark = new Color(0x3A0804);
		g.setColor(dark);
		g.fill(new Ellipse2D.Double(cx - s * 0.14, cy + s * 0.04, s * 0.28, s * 0.16));
		g.fill(new Ellipse2D.Double(cx - s * 0.22, cy + s * 0.26, s * 0.44, s * 0.18));
		g.setColor(new Color(0xFFF4E0));
		g.fill(poly(cx - s * 0.16, cy + s * 0.27, cx - s * 0.06, cy + s * 0.27, cx - s * 0.11, cy + s * 0.4));
		g.fill(poly(cx + s * 0.16, cy + s * 0.27, cx + s * 0.06, cy + s * 0.27, cx + s * 0.11, cy + s * 0.4));
	}

	/** Tigre spectral de face : tête large et collerette, oreilles rondes, rayures sombres, yeux farouches, museau clair, crocs. */
	static void tiger(Graphics2D g, double cx, double cy, double s, Color c, int alpha) {
		Area head = new Area(new Ellipse2D.Double(cx - s * 0.6, cy - s * 0.48, s * 1.2, s * 1.0));
		head.add(new Area(poly(cx - s * 0.6, cy - s * 0.05, cx - s * 0.8, cy + s * 0.26, cx - s * 0.4, cy + s * 0.5, cx + s * 0.4, cy + s * 0.5,
				cx + s * 0.8, cy + s * 0.26, cx + s * 0.6, cy - s * 0.05)));
		head.add(new Area(new Ellipse2D.Double(cx - s * 0.64, cy - s * 0.66, s * 0.34, s * 0.34)));
		head.add(new Area(new Ellipse2D.Double(cx + s * 0.3, cy - s * 0.66, s * 0.34, s * 0.34)));
		glow(g, head, 22, c, alpha / 255f);
		g.setColor(new Color((c.getRed() + 0xFF) / 2, (c.getGreen() + 0x90) / 2, (c.getBlue() + 0x20) / 2, (int) (alpha * 0.85)));
		g.fill(head);
		Color dark = new Color(0x2A0E02);
		g.setColor(dark);
		g.fill(poly(cx - s * 0.06, cy - s * 0.47, cx + s * 0.06, cy - s * 0.47, cx, cy - s * 0.22));
		g.fill(poly(cx - s * 0.28, cy - s * 0.42, cx - s * 0.15, cy - s * 0.45, cx - s * 0.17, cy - s * 0.24));
		g.fill(poly(cx + s * 0.28, cy - s * 0.42, cx + s * 0.15, cy - s * 0.45, cx + s * 0.17, cy - s * 0.24));
		for (int side = -1; side <= 1; side += 2) {
			for (int i = 0; i < 3; i++) {
				double y = cy + s * (0.0 + i * 0.14);
				g.fill(poly(cx + side * s * 0.78, y, cx + side * s * 0.4, y + s * 0.04, cx + side * s * 0.74, y + s * 0.08));
			}
		}
		g.setColor(new Color(0xFFF6E8));
		g.fill(new Ellipse2D.Double(cx - s * 0.3, cy + s * 0.04, s * 0.6, s * 0.42));
		g.fill(poly(cx - s * 0.42, cy - s * 0.18, cx - s * 0.1, cy - s * 0.06, cx - s * 0.36, cy - s * 0.0));
		g.fill(poly(cx + s * 0.42, cy - s * 0.18, cx + s * 0.1, cy - s * 0.06, cx + s * 0.36, cy - s * 0.0));
		g.setColor(dark);
		g.fill(poly(cx - s * 0.12, cy + s * 0.06, cx + s * 0.12, cy + s * 0.06, cx, cy + s * 0.18));
		g.fill(new Ellipse2D.Double(cx - s * 0.2, cy + s * 0.27, s * 0.4, s * 0.15));
		g.setColor(new Color(0xFFF4E0));
		g.fill(poly(cx - s * 0.15, cy + s * 0.28, cx - s * 0.07, cy + s * 0.28, cx - s * 0.11, cy + s * 0.42));
		g.fill(poly(cx + s * 0.15, cy + s * 0.28, cx + s * 0.07, cy + s * 0.28, cx + s * 0.11, cy + s * 0.42));
	}

	/** Taureau spectral de face : tête en trapèze, grandes cornes recourbées vers le haut, oreilles, yeux furieux, mufle clair. */
	static void bull(Graphics2D g, double cx, double cy, double s, Color c, int alpha) {
		Area head = new Area(poly(cx - s * 0.42, cy - s * 0.4, cx + s * 0.42, cy - s * 0.4, cx + s * 0.32, cy + s * 0.3, cx + s * 0.26, cy + s * 0.52,
				cx - s * 0.26, cy + s * 0.52, cx - s * 0.32, cy + s * 0.3));
		for (int side = -1; side <= 1; side += 2) {
			Path2D horn = new Path2D.Double();
			horn.moveTo(cx + side * s * 0.3, cy - s * 0.44);
			horn.quadTo(cx + side * s * 1.08, cy - s * 0.5, cx + side * s * 0.96, cy - s * 1.08);
			horn.quadTo(cx + side * s * 0.82, cy - s * 0.62, cx + side * s * 0.36, cy - s * 0.22);
			horn.closePath();
			head.add(new Area(horn));
			head.add(new Area(poly(cx + side * s * 0.4, cy - s * 0.24, cx + side * s * 0.8, cy - s * 0.18, cx + side * s * 0.42, cy - s * 0.04)));
		}
		glow(g, head, 22, c, alpha / 255f);
		g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) (alpha * 0.66)));
		g.fill(head);
		g.setColor(new Color(0xFFF4E0));
		g.fill(poly(cx - s * 0.34, cy - s * 0.17, cx - s * 0.08, cy - s * 0.04, cx - s * 0.3, cy + s * 0.0));
		g.fill(poly(cx + s * 0.34, cy - s * 0.17, cx + s * 0.08, cy - s * 0.04, cx + s * 0.3, cy + s * 0.0));
		g.setColor(new Color(0xFFE0CC));
		g.fill(new Ellipse2D.Double(cx - s * 0.27, cy + s * 0.2, s * 0.54, s * 0.32));
		g.setColor(new Color(0x3A0A04));
		g.fill(new Ellipse2D.Double(cx - s * 0.17, cy + s * 0.3, s * 0.11, s * 0.11));
		g.fill(new Ellipse2D.Double(cx + s * 0.06, cy + s * 0.3, s * 0.11, s * 0.11));
	}

	/** Crabe spectral de face : carapace large, deux grandes pinces levées et ouvertes, yeux sur pédoncules, pattes. */
	static void crab(Graphics2D g, double cx, double cy, double s, Color c, int alpha) {
		Area all = new Area(new Ellipse2D.Double(cx - s * 0.56, cy - s * 0.2, s * 1.12, s * 0.58));
		for (int side = -1; side <= 1; side += 2) {
			all.add(seg(new Point2D.Double(cx + side * s * 0.42, cy - s * 0.02), side * 140, s * 0.42, s * 0.13));
			double px = cx + side * s * 0.72, py = cy - s * 0.38;
			all.add(new Area(new Ellipse2D.Double(px - s * 0.21, py - s * 0.15, s * 0.42, s * 0.32)));
			all.add(new Area(poly(px + side * -0.14 * s, py - s * 0.08, px + side * 0.04 * s, py - s * 0.66, px + side * 0.16 * s, py - s * 0.08)));
			all.add(new Area(poly(px - side * 0.2 * s, py - s * 0.02, px - side * 0.34 * s, py - s * 0.46, px - side * 0.06 * s, py - s * 0.1)));
			for (int i = 0; i < 3; i++) {
				all.add(seg(new Point2D.Double(cx + side * s * 0.42, cy + s * (0.1 + i * 0.08)), side * (50 + i * 16), s * 0.42, s * 0.07));
			}
			all.add(seg(new Point2D.Double(cx + side * s * 0.14, cy - s * 0.12), 180 + side * 12, s * 0.2, s * 0.05));
		}
		glow(g, all, 20, c, alpha / 255f);
		g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) (alpha * 0.7)));
		g.fill(all);
		for (int side = -1; side <= 1; side += 2) {
			double ex = cx + side * s * 0.18, ey = cy - s * 0.33;
			g.setColor(new Color(0xFFF4E0));
			g.fill(new Ellipse2D.Double(ex - s * 0.07, ey - s * 0.07, s * 0.14, s * 0.14));
			g.setColor(new Color(0x3A0804));
			g.fill(new Ellipse2D.Double(ex - s * 0.03, ey - s * 0.03, s * 0.06, s * 0.06));
		}
	}

	/**
	 * Tornade : entonnoir du pied (cx, by), rayon r0, au sommet (cx, ty), rayon r1 ; remplissage (fill, fillAlpha), bandes
	 * d'air claires sur l'avant (moitié basse des ellipses), halo.
	 */
	static void tornado(Graphics2D g, double cx, double by, double ty, double r0, double r1, int bands, Color core, Color glowC, Color fill, int fillAlpha) {
		Path2D env = new Path2D.Double();
		int N = 40;
		double[] xs = new double[N + 1], rs = new double[N + 1], ys = new double[N + 1];
		for (int i = 0; i <= N; i++) {
			double t = i / (double) N;
			ys[i] = by + (ty - by) * t;
			rs[i] = r0 + (r1 - r0) * Math.pow(t, 1.4);
			xs[i] = cx + Math.sin(t * 5) * 7 * (1 - t);
		}
		env.moveTo(xs[0] - rs[0], ys[0]);
		for (int i = 1; i <= N; i++) env.lineTo(xs[i] - rs[i], ys[i]);
		for (int i = N; i >= 0; i--) env.lineTo(xs[i] + rs[i], ys[i]);
		env.closePath();
		glow(g, env, 24, glowC, 0.9f);
		g.setColor(new Color(fill.getRed(), fill.getGreen(), fill.getBlue(), fillAlpha));
		g.fill(env);
		int strands = bands * 3;
		for (int k = 0; k < strands; k++) {
			double t = (k + 0.5) / strands;
			int i = (int) Math.round(t * N);
			double r = rs[i] * (0.8 + rng.nextDouble() * 0.2), h = Math.max(5, r * 0.3);
			Arc2D front = new Arc2D.Double(xs[i] - r, ys[i] - h / 2, 2 * r, h, 196 + rng.nextDouble() * 24, 120 + rng.nextDouble() * 50, Arc2D.OPEN);
			g.setColor(new Color(core.getRed(), core.getGreen(), core.getBlue(), 110 + rng.nextInt(130)));
			g.setStroke(stroke(1.4 + 2.6 * t));
			g.draw(front);
		}
	}

	/** Dragon sombre enroulé autour de la tornade (Kokujo) : corps épais en S montant, tête en haut tournée vers la droite. */
	static void dragonCoil(Graphics2D g, Color fill, Color glowC) {
		Path2D spine = new Path2D.Double();
		spine.moveTo(220, 214);
		spine.curveTo(110, 236, 28, 190, 60, 150);
		spine.curveTo(96, 110, 210, 128, 186, 86);
		spine.curveTo(166, 52, 96, 70, 118, 46);
		Area all = new Area(new BasicStroke(13, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND).createStrokedShape(spine));
		AffineTransform ht = new AffineTransform();
		ht.translate(118, 46);
		ht.rotate(Math.toRadians(-30));
		ht.scale(1.05, 1.05);
		Area head = new Area(poly(-12, -13, 10, -16, 30, -11, 44, -4, 44, 1, 20, 1, -2, 5, -12, 10));
		head.add(new Area(poly(-6, 8, 14, 7, 38, 18, 36, 22, 12, 17, -10, 14)));
		head.add(new Area(poly(-8, -12, -40, -30, -30, -14)));
		head.add(new Area(poly(2, -15, -24, -38, -14, -15)));
		head.transform(ht);
		all.add(head);
		glow(g, all, 22, glowC, 0.95f);
		g.setColor(glowC);
		g.setStroke(stroke(3));
		g.draw(all);
		g.setColor(fill);
		g.fill(all);
		Point2D.Double eye = new Point2D.Double();
		ht.transform(new Point2D.Double(12, -8), eye);
		g.setColor(WHITE_HOT);
		g.fill(new Ellipse2D.Double(eye.x - 4, eye.y - 3, 8, 6));
		g.fill(ht.createTransformedShape(poly(26, 1, 30, 1, 28, 6)));
		g.fill(ht.createTransformedShape(poly(34, 1, 38, 1, 36, 5)));
	}

	// ================================================================== halo, anneau, réduction (repris de MakeGalaxyIcon)

	static void hints(Graphics2D g) {
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		g.setRenderingHint(RenderingHints.KEY_COLOR_RENDERING, RenderingHints.VALUE_COLOR_RENDER_QUALITY);
	}

	static Shape intersect(Shape a, Shape b) {
		Area r = new Area(a);
		r.intersect(new Area(b));
		return r;
	}

	static BasicStroke stroke(double w) {
		return new BasicStroke((float) w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
	}

	/** Lueur douce autour d'une forme : masque teinté, flou en boîte trois fois, composé par-dessus. */
	static void glow(Graphics2D g, Shape s, int radius, Color c, float strength) {
		BufferedImage m = new BufferedImage(BIG, BIG, BufferedImage.TYPE_INT_ARGB);
		Graphics2D mg = m.createGraphics();
		hints(mg);
		mg.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue()));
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

	/** Anneau doré (identique à MakeGalaxyIcon.ring / MakeMaguIcons.ring). */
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

	/** Réduction par moyenne de zones f x f (alpha prémultiplié), couleurs ramenées sur une grille. */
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
				out.setRGB(x, y, A << 24 | q(r / al) << 16 | q(gg / al) << 8 | q(b / al));
			}
		}
		return out;
	}

	static int q(double v) {
		int i = (int) Math.round(v / 6.0) * 6;
		return Math.max(0, Math.min(255, i));
	}

	/** Planche : chaque icône en 64 px agrandie x3, et en dessous en 16 px (moyenne de zones) agrandie x6. */
	static void preview(List<String> names, List<BufferedImage> icons, File out) throws Exception {
		int cols = Math.min(5, Math.max(1, icons.size())), rows = (icons.size() + cols - 1) / cols;
		int cw = 192 + 16, chh = 18 + 192 + 8 + 96 + 16;
		BufferedImage p = new BufferedImage(16 + cols * cw, 8 + rows * chh, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = p.createGraphics();
		g.setColor(new Color(0x2A2A2E));
		g.fillRect(0, 0, p.getWidth(), p.getHeight());
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
		for (int i = 0; i < icons.size(); i++) {
			int x = 16 + i % cols * cw, y = 8 + i / cols * chh;
			g.setColor(Color.WHITE);
			g.drawString(names.get(i), x, y + 13);
			g.drawImage(icons.get(i), x, y + 18, 192, 192, null);
			g.drawImage(down(icons.get(i), icons.get(i).getWidth() / 16), x, y + 18 + 192 + 8, 96, 96, null);
		}
		g.dispose();
		out.getParentFile().mkdirs();
		ImageIO.write(p, "png", out);
	}
}
