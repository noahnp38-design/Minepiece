import java.awt.image.BufferedImage;
import java.nio.file.Path;

/**
 * Textures d'effets du phénix (textures/fx/phoenix) : les textures douces du feu du Mera Mera no Mi sont recolorées par
 * « chaleur » (canal vert) vers une rampe de flamme bleue (bleu roi -> azur -> turquoise -> cyan -> blanc bleuté) ou
 * dorée ; l'alpha est conservé. Ajoute une maille de chaîne dorée et une plume lumineuse (particules de régénération).
 */
public final class Fx implements Pal {
	static final int[] BLUE_FIRE = {0x0A2A7A, ROYAL, AZURE, LAGOON, TURQ, CYAN, PALE, WHITE_BLUE, 0xFFFFFF};
	static final int[] GOLD_FIRE = {0x8A3A08, DARK_ORANGE, ORANGE, GOLD, YELLOW, CREAM, WHITE_GOLD, 0xFFFFFF};
	static final int[] BRIGHT_FIRE = {AZURE, LAGOON, TURQ, CYAN, CYAN, PALE, WHITE_BLUE, 0xFFFFFF};

	private Fx() {}

	static BufferedImage recolor(BufferedImage src, int[] ramp, double boost) {
		BufferedImage out = Paint.img(src.getWidth(), src.getHeight());
		for (int y = 0; y < src.getHeight(); y++)
			for (int x = 0; x < src.getWidth(); x++) {
				int c = src.getRGB(x, y);
				int a = c >>> 24;
				if (a == 0) continue;
				int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
				double heat = Math.min(1, (0.25 * r + 0.6 * g + 0.15 * b) / 255.0 * boost);
				out.setRGB(x, y, a << 24 | Paint.rampSmooth(ramp, heat));
			}
		return out;
	}

	static void run(Path assets) throws Exception {
		Path in = assets.resolve("textures/fx/mera");
		Path out = assets.resolve("textures/fx/phoenix");
		String[] names = {"flame", "flame_sheet", "glow", "ring", "trail", "ember", "shock", "core", "surface", "smoke"};
		for (String n : names) {
			BufferedImage src = javax.imageio.ImageIO.read(in.resolve(n + ".png").toFile());
			MakePhoenix.png(recolor(src, BLUE_FIRE, n.equals("smoke") ? 1.6 : 1.12), out.resolve(n + ".png"));
		}
		// flamme claire du phénix complet : sans bleu sombre (un feu qui reste lumineux en plein jour)
		BufferedImage fl = javax.imageio.ImageIO.read(in.resolve("flame.png").toFile());
		MakePhoenix.png(recolor(fl, BRIGHT_FIRE, 1.12), out.resolve("flame_bright.png"));
		for (String n : new String[] {"flame", "ember", "trail", "glow"}) {
			BufferedImage src = javax.imageio.ImageIO.read(in.resolve(n + ".png").toFile());
			MakePhoenix.png(recolor(src, GOLD_FIRE, 1.05), out.resolve(n + "_gold.png"));
		}
		// maille de chaîne dorée (traînées en chaîne du phénix) : anneau ovale épais, reflet, transparent ailleurs
		BufferedImage chain = Paint.img(32, 32);
		for (int y = 0; y < 32; y++)
			for (int x = 0; x < 32; x++) {
				double dx = (x - 15.5) / 14.0, dy = (y - 15.5) / 10.0;
				double d = Math.sqrt(dx * dx + dy * dy);
				if (d > 1.0 || d < 0.55) continue;
				double t = 1 - Math.abs(d - 0.78) / 0.23;
				int c = Paint.rampSmooth(GOLD_FIRE, 0.35 + 0.6 * t - (y > 18 ? 0.15 : 0));
				int a = (int) (255 * Math.min(1, t * 2.2));
				chain.setRGB(x, y, a << 24 | c);
			}
		MakePhoenix.png(chain, out.resolve("chain.png"));
		// plume lumineuse (particule)
		BufferedImage f = Paint.img(16, 16);
		Paint.feather(f, 5, 0, 6, 16, BLUE_RAMP, 0.35, 1, 7, GOLD_RAMP);
		MakePhoenix.png(f, assets.resolve("textures/particle/phoenix_feather.png"));
		BufferedImage spark = Paint.img(8, 8);
		for (int y = 0; y < 8; y++)
			for (int x = 0; x < 8; x++) {
				double d = Math.hypot(x - 3.5, y - 3.5);
				if (d < 3.6) spark.setRGB(x, y, (int) (255 * (1 - d / 3.6)) << 24 | (d < 1.5 ? WHITE_BLUE : CYAN));
			}
		MakePhoenix.png(spark, assets.resolve("textures/particle/phoenix_spark.png"));
	}
}
