import java.awt.image.BufferedImage;
import java.nio.file.Path;

/**
 * Texture du PHÉNIX COMPLET : textures/entity/phoenix/phoenix_full_atlas.png. Espace UV 256 x 256 (celui du modèle),
 * image peinte S = 2 fois plus fine (512 x 512) en style anime (Toon / Cel) : formes nettes, 3 à 4 tons, trait fin.
 *
 * Comme le phénix de Marco dans l'anime : tout l'oiseau est du feu cyan vif à reflets blanc bleuté, traversé de taches de
 * flamme jaune-orangé ; huppe et flammes des joues orangées ; marque bleu sombre en croix sur le poitrail ; ailes en
 * trois zones (base dense, couches étirées, extrémités divisées qui s'enroulent) ; serres cyan à griffes blanches.
 * (La queue en chaînes d'anneaux dorés est dessinée par le jeu : textures/fx/phoenix/tail_ring.png.)
 */
public final class FullAtlas implements Pal {
	public static final int W = 256, H = 256, S = 2;

	// ---- corps et tête
	public static final int[] BODY = {0, 0};          // 32 x 32 : poitrail / ventre
	public static final int[] BACK = {32, 0};         // 32 x 32 : dos, croupion
	public static final int[] NECK = {64, 0};         // 16 x 32
	public static final int[] THIGH = {80, 0};        // 16 x 16 : cuisses de feu
	public static final int[] HEAD_SIDE = {96, 0};    // 16 x 16 (l'œil est une plaque à part)
	public static final int[] HEAD_TOP = {112, 0};    // 16 x 16
	public static final int[] HEAD_FRONT = {128, 0};  // 16 x 16
	public static final int[] BEAK = {144, 0};        // 16 x 16
	public static final int[] EYE = {160, 0};         // 8 x 8 : œil mi-clos de Marco
	public static final int[] CLAW = {168, 0};        // 8 x 8
	public static final int[] TALON_SCALE = {176, 0}; // 16 x 16
	public static final int[] TALON_SMOOTH = {192, 0};// 16 x 16
	public static final int[] TOE = {208, 0};         // 16 x 8
	public static final int[] CUFF = {224, 0};        // 32 x 8
	public static final int[] WING_EDGE = {80, 16};   // 32 x 16 : os des ailes (bord d'attaque)
	public static final int[][] RUFF = {{112, 16}, {120, 16}, {128, 16}};   // 8 x 16 : petites flammes du cou
	public static final int[][] SMALL = {{136, 16}, {144, 16}, {152, 16}};  // 8 x 16 : flammes du dos et des cuisses
	public static final int[] CHEST_MARK = {160, 16}; // 16 x 16 : marque en croix (transparente autour)
	/** Huppe : grandes flammes orangées, pointe vers le HAUT de la région (16 x 32). */
	public static final int[][] CREST = {{0, 32}, {16, 32}, {32, 32}};
	/** Flamme orangée des joues, pointe vers le haut (16 x 32). */
	public static final int[] CHEEK = {48, 32};

	// ---- ailes (trois zones)
	/** Zone 1 : base dense, rangées de langues imbriquées, taches d'or (64 x 64). */
	public static final int[][] WING_BASE = {{0, 64}, {64, 64}};
	/** Zone 2 : couches de flammes étirées dans le sens de l'aile (16 x 64). */
	public static final int[][] WING_MID = {{128, 64}, {144, 64}, {160, 64}, {176, 64}};
	/** Zone 3 : extrémités, langues de feu divisées qui s'enroulent (16 x 64). */
	public static final int[][] WING_TIP = {{192, 64}, {208, 64}, {224, 64}, {240, 64}};

	// ---- queue : traînées de feu cyan (racine, pointe) autour des chaînes dorées
	public static final int[][] TAIL = {{0, 128}, {16, 128}, {32, 128}, {48, 128}};   // 16 x 64

	/** Zones de feu animées par la surcouche (x, y, w, h en UV). Le bec, les yeux, la marque et les serres n'en font pas partie. */
	public static final int[][] FIRE_REGIONS = {
			{0, 0, 96, 32}, {96, 0, 48, 16}, {80, 16, 80, 16}, {0, 32, 64, 32}, {0, 64, 256, 64}, {0, 128, 64, 64}};

	private static BufferedImage cache;

	private FullAtlas() {}

	public static BufferedImage get() {
		if (cache == null) cache = paint();
		return cache;
	}

	public static void write(Path assets) throws Exception {
		MakePhoenix.png(get(), assets.resolve("textures/entity/phoenix/phoenix_full_atlas.png"));
		MakePhoenix.png(MakePhoenix.up(get(), 2, 0xFF20242C), MakePhoenix.TOOLS.resolve("previews/full_atlas_x2.png"));
		for (int k = 0; k < Atlas.FIRE_FRAMES; k++) {
			MakePhoenix.png(fire(get(), FIRE_REGIONS, S, k), assets.resolve("textures/entity/phoenix/phoenix_full_fire_" + k + ".png"));
		}
		MakePhoenix.png(ring(), assets.resolve("textures/fx/phoenix/tail_ring.png"));
		MakePhoenix.png(claw(), assets.resolve("textures/fx/phoenix/claw.png"));
		MakePhoenix.png(shock(), assets.resolve("textures/fx/phoenix/shock_cel.png"));
	}

	/**
	 * Griffure de flamme (Ongle, empreinte du Hoo-in), 128 x 32 : u le long du trait, v en travers. Bandes nettes (style
	 * anime) : cœur blanc, corps cyan pâle puis cyan, liseré doré, bord qui s'efface ; petites encoches de flamme dorées.
	 */
	static BufferedImage claw() {
		int w = 128, h = 32;
		BufferedImage im = Paint.img(w, h);
		for (int y = 0; y < h; y++)
			for (int x = 0; x < w; x++) {
				double v = (y + 0.5) / h, u = (x + 0.5) / w;
				// léger ondoiement du trait (flamme)
				double d = Math.abs(v - 0.5 - 0.05 * Math.sin(u * 19.0)) * 2.0;
				int a, c;
				if (d < 0.2) { c = Toon.F_WHITE; a = 255; }
				else if (d < 0.45) { c = Toon.F_PALE; a = 250; }
				else if (d < 0.68) { c = Toon.F_LIGHT; a = 240; }
				else if (d < 0.8) { c = Paint.hash(x / 6, 1, 7) > 0.35 ? Toon.G_LIGHT : Toon.F_MID; a = 235; }
				else if (d < 1.0) { c = Toon.G_MID; a = (int) (200 * (1.0 - (d - 0.8) / 0.2)); }
				else continue;
				im.setRGB(x, y, a << 24 | c);
			}
		return im;
	}

	/**
	 * Onde de choc nette (Hoo-in, Ongle, Tempête), 64 x 32 : u autour de l'anneau, v de l'intérieur (0) vers l'extérieur
	 * (1). Trait blanc, corps cyan, bord doré moucheté, halo qui s'efface.
	 */
	static BufferedImage shock() {
		int w = 64, h = 32;
		BufferedImage im = Paint.img(w, h);
		for (int y = 0; y < h; y++)
			for (int x = 0; x < w; x++) {
				double r = (y + 0.5) / h;
				int a, c;
				if (r < 0.12) continue;
				else if (r < 0.26) { c = Toon.F_LIGHT; a = (int) (220 * (r - 0.12) / 0.14); }
				else if (r < 0.38) { c = Toon.F_PALE; a = 235; }
				else if (r < 0.52) { c = Toon.F_WHITE; a = 255; }
				else if (r < 0.7) { c = Toon.F_LIGHT; a = 235; }
				else if (r < 0.8) { c = Paint.hash(x / 3, 2, 11) > 0.45 ? Toon.G_LIGHT : Toon.F_MID; a = 225; }
				else { c = Toon.F_MID; a = (int) (170 * (1.0 - (r - 0.8) / 0.2)); }
				im.setRGB(x, y, a << 24 | c);
			}
		return im;
	}

	private static BufferedImage paint() {
		Cel c = new Cel(W, H, S);
		Toon.flameSurface(c, BODY, 32, 32, 2001, 0, 1, 4.2);
		Toon.flameSurface(c, BACK, 32, 32, 2003, 0, 1, 4.6);
		Toon.flameSurface(c, NECK, 16, 32, 2005, 0, 1, 3.4);
		Toon.flameSurface(c, THIGH, 16, 16, 2007, 0, 1, 3.0);
		Toon.flameSurface(c, HEAD_SIDE, 16, 16, 2009, 1, 0.25, 2.8);
		Toon.flameSurface(c, HEAD_TOP, 16, 16, 2011, 0, 1, 2.8);
		Toon.flameSurface(c, HEAD_FRONT, 16, 16, 2015, 0, 1, 2.6);
		// trait orangé qui file de l'œil vers l'arrière de la tête (la région a le bec à gauche)
		Toon.goldPatch(c, HEAD_SIDE, 16, 16, 6.5, 6.8, 1, -0.25, 9, 1.4, 2017);
		beak(c);
		eye(c);
		Toon.claw(c, CLAW, 8, 8);
		Toon.talonScale(c, TALON_SCALE, 16, 16);
		Toon.talonSmooth(c, TALON_SMOOTH, 16, 16);
		Toon.toe(c, TOE, 16, 8);
		Toon.cuff(c, CUFF, 32, 8);
		Toon.flameSurface(c, WING_EDGE, 32, 16, 2013, 1, 0.6, 3.2);
		for (int i = 0; i < 3; i++) Toon.flameFeather(c, RUFF[i], 8, 16, 2021 + i, i % 2 == 0 ? 1 : -1, 0, 0);
		for (int i = 0; i < 3; i++) Toon.flameFeather(c, SMALL[i], 8, 16, 2031 + i, i % 2 == 0 ? -1 : 1, 0, i == 1 ? 1 : 0);
		chestMark(c);
		for (int i = 0; i < 3; i++) crest(c, CREST[i], 2041 + i, i == 1 ? 1 : -1, i == 0);
		crest(c, CHEEK, 2051, 1, false);
		for (int i = 0; i < 2; i++) Toon.flameMass(c, WING_BASE[i], 64, 64, 2061 + i * 7, 4);
		for (int i = 0; i < 4; i++) Toon.flameFeather(c, WING_MID[i], 16, 64, 2081 + i, i % 2 == 0 ? 1 : -1, 1, i % 2 == 0 ? 2 : 1);
		for (int i = 0; i < 4; i++) Toon.flameFeather(c, WING_TIP[i], 16, 64, 2101 + i, i % 2 == 0 ? 1 : -1, 2 + i % 2, i == 1 ? 1 : 0);
		for (int i = 0; i < 4; i++) Toon.flameFeather(c, TAIL[i], 16, 64, 2121 + i, i % 2 == 0 ? 1 : -1, i % 2, i == 2 ? 1 : 0);
		return c.img;
	}

	/** Grande flamme orangée (huppe, joues) qui monte : contour orange, corps jaune-orangé, cœur pâle ; base cyan. */
	static void crest(Cel c, int[] r, int seed, double curl, boolean big) {
		c.clear(r, 16, 32);
		// petites langues secondaires de chaque côté
		Toon.flame(c, r, 16, 32, 5.5, 30, -0.45, -1, 15, 2.6, -1, seed + 3, true);
		Toon.flame(c, r, 16, 32, 10.5, 30, 0.45, -1, 13, 2.4, 1, seed + 4, true);
		Toon.flame(c, r, 16, 32, 8, 32.5, 0, -1, big ? 32 : 29, big ? 6.4 : 5.6, curl * 0.8, seed, true);
		// racine cyan (la huppe naît des flammes bleues de la tête)
		c.fill(r, 16, 32, Cel.inter(Cel.rect(0, 26.5, 16, 32), Cel.tongue(8, 32.5, 0, -1, 32, 6.4, 0, 0.5, seed)), Toon.F_MID, 0.5, Toon.F_SHADE, true);
	}

	/** Bec fin couleur crème (jaune pâle comme dans l'anime) : arête claire, ombre, commissure orangée en bas. */
	static void beak(Cel c) {
		c.gradient(BEAK, 16, 16, Cel.all(), new int[] {0xFFFBE6, 0xFFEFB0, 0xFFDC7A, 0xF0B04A}, 0, 1, 0, 0);
		c.fill(BEAK, 16, 16, Cel.rect(0, 15, 16, 16), 0xC86A1E);
		c.fill(BEAK, 16, 16, Cel.rect(0, 0, 16, 1.2), 0xFFFFF4);
	}

	/** Œil de Marco : grand œil mi-clos (paupière lourde), blanc bleuté, iris sombre, trait bleu nuit ; fond = flammes. */
	static void eye(Cel c) {
		c.flat(EYE, 8, 8, Toon.F_MID);
		Cel.Field white = Cel.ellipse(4, 4.4, 3.5, 2.7);
		c.fill(EYE, 8, 8, white, Toon.F_WHITE, 0.5, 0x0A2A66, false);
		c.fill(EYE, 8, 8, Cel.inter(Cel.shrink(white, 0.3), Cel.ellipse(4.5, 4.9, 1.3, 1.6)), 0x0A1E4C);
		c.fill(EYE, 8, 8, Cel.inter(Cel.shrink(white, 0.3), Cel.ellipse(4.1, 4.4, 0.35, 0.35)), 0xFFFFFF);
		// paupière lourde (le regard endormi de Marco) : le haut de l'œil est recouvert
		c.fill(EYE, 8, 8, Cel.inter(Cel.shrink(white, -0.5), Cel.rect(0, 0, 8, 3.9)), Toon.F_LIGHT, 0, 0, false);
		c.fill(EYE, 8, 8, Cel.inter(Cel.shrink(white, -0.5), Cel.rect(0, 3.5, 8, 4.15)), 0x0A2A66);
	}

	/** Marque en croix bleu sombre sur le poitrail (comme sur le phénix de Marco dans l'anime). Transparent autour. */
	static void chestMark(Cel c) {
		int[] r = CHEST_MARK;
		c.clear(r, 16, 16);
		int ink = 0x123C86, edge = 0x0A2458;
		Cel.Field cross = Cel.union(
				Cel.rect(6.6, 1.0, 9.4, 15.0), Cel.rect(1.5, 5.4, 14.5, 8.2),
				Cel.ellipse(8, 1.6, 2.0, 1.1), Cel.ellipse(8, 14.6, 2.0, 1.1), Cel.ellipse(1.6, 6.8, 1.1, 2.0), Cel.ellipse(14.4, 6.8, 1.1, 2.0));
		// croissant (moustache) en travers de la croix
		Cel.Field crescent = Cel.minus(Cel.ellipse(8, 9.2, 6.0, 3.2), Cel.ellipse(8, 7.6, 6.2, 3.0));
		Cel.Field mark = Cel.union(cross, crescent);
		c.fill(r, 16, 16, mark, ink, 0.5, edge, false);
	}

	/** Anneau doré des chaînes de la queue (billboard du jeu, 64 x 64) : anneau net, reflet, halo doux. */
	static BufferedImage ring() {
		int n = 64;
		BufferedImage im = Paint.img(n, n);
		double cx = n / 2.0, cy = n / 2.0, rOut = 25.0, rIn = 16.5;
		for (int y = 0; y < n; y++)
			for (int x = 0; x < n; x++) {
				double dx = x + 0.5 - cx, dy = y + 0.5 - cy, d = Math.hypot(dx, dy);
				int a = 0, col = 0;
				if (d >= rIn && d <= rOut) {
					double t = (d - rIn) / (rOut - rIn);
					boolean line = d < rIn + 1.1 || d > rOut - 1.1;
					double ang = Math.atan2(dy, dx);
					boolean hi = t > 0.3 && t < 0.62 && ang < -0.6 && ang > -2.6;
					col = line ? Toon.G_MID : hi ? Toon.G_PALE : t < 0.5 ? 0xFFE98A : Toon.G_LIGHT;
					a = 255;
				} else {
					double g = d > rOut ? (d - rOut) / 6.0 : (rIn - d) / 5.0;
					if (g < 1) {
						a = (int) (110 * (1 - g) * (1 - g));
						col = Toon.G_LIGHT;
					}
				}
				if (a > 0) im.setRGB(x, y, a << 24 | col);
			}
		return im;
	}

	/**
	 * Surcouche de feu animée (image k) d'un atlas peint à l'échelle s : sur chaque pixel de feu, des filaments clairs qui
	 * coulent dans le sens des plumes (v croissant), plus une légère lueur. Motif périodique (32 UV), boucle parfaite ; les
	 * pixels dorés coulent en or. Partagée avec la forme hybride.
	 */
	static BufferedImage fire(BufferedImage base, int[][] regions, int s, int k) {
		BufferedImage im = Paint.img(base.getWidth(), base.getHeight());
		double shift = 32.0 / Atlas.FIRE_FRAMES * k;
		for (int[] r : regions) {
			for (int y = r[1] * s; y < (r[1] + r[3]) * s; y++)
				for (int x = r[0] * s; x < (r[0] + r[2]) * s; x++) {
					int c0 = base.getRGB(x, y);
					if ((c0 >>> 24) == 0) continue;
					boolean gold = ((c0 >> 16) & 255) > (c0 & 255) + 40;
					double lx = (x + 0.5) / s - r[0], ly = (y + 0.5) / s - r[1];
					double ph = (ly - shift) / 32.0 * 2.0 * Math.PI;
					double xo = 0.9 * Math.sin(lx * 0.37 + r[0] * 0.1) + 0.6 * Math.sin(lx * 1.13 + r[1]);
					double f = 0.5 + 0.5 * Math.sin(ph + 2.2 * xo);
					double g = 0.5 + 0.5 * Math.sin(2.0 * ph + lx * 0.8 + 1.4 * Math.sin(lx * 0.29));
					double h = 0.62 * f + 0.38 * g;
					int a, c;
					if (h > 0.66) {
						double e = (h - 0.66) / 0.34;
						a = (int) (60 + 150 * e);
						c = gold ? Paint.lerp(Toon.G_LIGHT, Toon.G_PALE, e) : Paint.lerp(Toon.F_PALE, Toon.F_WHITE, e);
					} else {
						a = (int) (28 * h);
						c = gold ? Toon.G_LIGHT : Toon.F_LIGHT;
					}
					Paint.pxa(im, x, y, Math.min(255, a) << 24 | c);
				}
		}
		return im;
	}
}
