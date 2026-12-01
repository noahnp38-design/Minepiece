import java.awt.image.BufferedImage;
import java.nio.file.Path;

/**
 * Texture de la FORME HYBRIDE : textures/entity/phoenix/phoenix_hybrid_atlas.png (espace UV 256 x 256, image peinte
 * S = 2 fois plus fine). Comme Marco à Wano : grandes ailes de plumes cyan pâle cernées d'un trait cyan (couvertures en
 * écailles sur le haut de l'aile, longues rémiges en dessous), taches de flamme jaune-orangé ; serres cyan à griffes
 * blanches et manchette de petites plumes. Les flammes vivantes (bords des ailes, éclats d'or) sont ajoutées par le jeu.
 */
public final class HybridAtlas implements Pal {
	public static final int W = 256, H = 256, S = 2;

	/** Rémiges primaires (12 x 56, pointe en bas). */
	public static final int[][] PRIMARY = {{0, 0}, {12, 0}, {24, 0}, {36, 0}};
	/** Rémiges secondaires (10 x 44). */
	public static final int[][] SECONDARY = {{48, 0}, {58, 0}, {68, 0}, {78, 0}};
	/** Petites couvertures isolées (8 x 20). */
	public static final int[][] COVERT = {{88, 0}, {96, 0}, {104, 0}, {112, 0}, {120, 0}, {128, 0}};
	/** Petites plumes d'épaule (8 x 16). */
	public static final int[][] SMALL = {{136, 0}, {144, 0}, {152, 0}};
	public static final int[] TALON_SCALE = {160, 0};  // 16 x 16
	public static final int[] TALON_SMOOTH = {176, 0}; // 16 x 16
	public static final int[] TOE = {192, 0};          // 16 x 8
	public static final int[] CLAW = {208, 0};         // 8 x 8
	/** Zone transparente : plaques invisibles qui ne servent qu'à faire jaillir des flammes (bord d'attaque). */
	public static final int[] NONE = {216, 0};         // 8 x 8
	public static final int[] CUFF = {224, 0};         // 32 x 8
	/** Couvertures en écailles qui couvrent le haut de chaque section d'aile (64 x 48, festons en bas). */
	public static final int[][] MEMBRANE = {{0, 64}, {64, 64}, {128, 64}};
	/** Os de l'aile (bord d'attaque), petites écailles (32 x 16). */
	public static final int[] EDGE = {192, 64};
	/** Épaulière : écailles (32 x 16). */
	public static final int[] SHOULDER = {192, 80};

	/** Zones couvertes par la surcouche de feu animée (miroitement discret des plumes). */
	public static final int[][] FIRE_REGIONS = {{0, 0, 160, 56}, {0, 64, 256, 32}, {0, 96, 192, 16}};

	private static BufferedImage cache;

	private HybridAtlas() {}

	public static BufferedImage get() {
		if (cache == null) cache = paint();
		return cache;
	}

	public static void write(Path assets) throws Exception {
		MakePhoenix.png(get(), assets.resolve("textures/entity/phoenix/phoenix_hybrid_atlas.png"));
		MakePhoenix.png(MakePhoenix.up(get(), 2, 0xFF20242C), MakePhoenix.TOOLS.resolve("previews/hybrid_atlas_x2.png"));
		for (int k = 0; k < Atlas.FIRE_FRAMES; k++) {
			MakePhoenix.png(FullAtlas.fire(get(), FIRE_REGIONS, S, k), assets.resolve("textures/entity/phoenix/phoenix_hybrid_fire_" + k + ".png"));
		}
	}

	private static BufferedImage paint() {
		Cel c = new Cel(W, H, S);
		for (int i = 0; i < 4; i++) Toon.feather(c, PRIMARY[i], 12, 56, 301 + i, 0.25 + 0.1 * i, i == 1 || i == 3 ? 1 : 0);
		for (int i = 0; i < 4; i++) Toon.feather(c, SECONDARY[i], 10, 44, 311 + i, 0.15, i == 2 ? 1 : 0);
		for (int i = 0; i < 6; i++) Toon.feather(c, COVERT[i], 8, 20, 321 + i, 0.1, 0);
		for (int i = 0; i < 3; i++) Toon.feather(c, SMALL[i], 8, 16, 331 + i, i - 1, 0);
		Toon.talonScale(c, TALON_SCALE, 16, 16);
		Toon.talonSmooth(c, TALON_SMOOTH, 16, 16);
		Toon.toe(c, TOE, 16, 8);
		Toon.claw(c, CLAW, 8, 8);
		c.clear(NONE, 8, 8);
		Toon.cuff(c, CUFF, 32, 8);
		for (int i = 0; i < 3; i++) Toon.scales(c, MEMBRANE[i], 64, 48, 341 + i * 5, 14.0 - i, 15.0 - i, 2 + (i == 1 ? 1 : 0));
		Toon.scales(c, EDGE, 32, 16, 361, 3.4, 4.0, 0);
		c.fill(EDGE, 32, 16, Cel.rect(0, 0, 32, 1.2), Toon.H_LIGHT, 0, 0, false);   // bord d'attaque clair
		Toon.scales(c, SHOULDER, 32, 16, 371, 4.5, 5.0, 0);
		// les écailles laissent des festons transparents en bas : l'os et l'épaulière sont des volumes pleins
		fillHoles(c, EDGE, 32, 16, Toon.H_SHADE);
		fillHoles(c, SHOULDER, 32, 16, Toon.H_SHADE);
		return c.img;
	}

	static void fillHoles(Cel c, int[] r, int w, int h, int rgb) {
		for (int y = r[1] * c.S; y < (r[1] + h) * c.S; y++)
			for (int x = r[0] * c.S; x < (r[0] + w) * c.S; x++)
				if ((c.img.getRGB(x, y) >>> 24) == 0) c.img.setRGB(x, y, 0xFF000000 | rgb);
	}
}
