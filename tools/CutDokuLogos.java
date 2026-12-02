import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.File;

import javax.imageio.ImageIO;

/**
 * Installe les quatre logos d'attaques du Doku Doku no Mi fournis par l'utilisateur (cadre doré, fond blanc ou
 * transparent) comme icônes du HUD : textures/gui/fruit/doku_0..3.png (64 x 64), et les versions rouges de W / X / C
 * affichées pendant le Venom Demon (doku_red_0..2.png : le violet passe au rouge, l'anneau doré ne change pas).
 * Fond retiré comme dans CutBomuLogos, logo recadré puis découpé en rond comme dans CutMochiLogos.
 * Ordre : 0 Chloro Ball (W), 1 Souffle de poison (X), 2 Hydra (C), 3 Venom Demon (V).
 * Usage : java tools/CutDokuLogos.java   (lit tools/doku/logos/1.png .. 4.png, ou source_<n>_<nom>.png)
 */
public class CutDokuLogos {
	static final String[] NAMES = {"chloro_ball", "souffle", "hydra", "venom_demon"};

	public static void main(String[] a) throws Exception {
		File dir = new File("tools/doku/logos");
		for (int i = 0; i < NAMES.length; i++) {
			File src = new File(dir, "source_" + i + "_" + NAMES[i] + ".png");
			if (!src.exists()) {
				src = new File(dir, (i + 1) + ".png");
			}
			if (!src.exists()) {
				System.out.println("absent : " + src);
				continue;
			}
			BufferedImage im = CutBomuLogos.clearBackground(CutMochiLogos.argb(ImageIO.read(src)));
			BufferedImage logo = CutMochiLogos.circle(CutMochiLogos.square(im, CutBomuLogos.biggest(CutMochiLogos.components(im))));
			ImageIO.write(logo, "png", new File(dir, "doku_" + i + "_" + NAMES[i] + ".png"));
			ImageIO.write(CutMochiLogos.shrink(logo, CutMochiLogos.SIZE), "png", new File(CutMochiLogos.ICONS, "doku_" + i + ".png"));
			System.out.println("logo " + i + " (" + NAMES[i] + ") : " + logo.getWidth() + " px -> doku_" + i + ".png");
			if (i < 3) {
				BufferedImage red = toRed(logo);
				ImageIO.write(red, "png", new File(dir, "doku_red_" + i + "_" + NAMES[i] + ".png"));
				ImageIO.write(CutMochiLogos.shrink(red, CutMochiLogos.SIZE), "png", new File(CutMochiLogos.ICONS, "doku_red_" + i + ".png"));
				System.out.println("  version rouge -> doku_red_" + i + ".png");
			}
		}
	}

	/** Violets et magentas -> rouge sang (même luminosité et saturation) ; l'or, le blanc et le noir ne bougent pas. */
	static BufferedImage toRed(BufferedImage src) {
		BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
		float[] hsb = new float[3];
		for (int y = 0; y < src.getHeight(); y++) {
			for (int x = 0; x < src.getWidth(); x++) {
				int c = src.getRGB(x, y);
				int al = c >>> 24;
				Color.RGBtoHSB(c >> 16 & 255, c >> 8 & 255, c & 255, hsb);
				float deg = hsb[0] * 360;
				if (hsb[1] > 0.18F && deg > 225 && deg < 335) {
					// du violet (260°) au magenta (310°) : vers 352° à 2° (rouge un peu cramoisi)
					float t = (deg - 225) / 110F;
					float nh = (352 + 10 * t) / 360F % 1F;
					int rgb = Color.HSBtoRGB(nh, Math.min(1F, hsb[1] * 1.05F), hsb[2]);
					out.setRGB(x, y, al << 24 | rgb & 0xFFFFFF);
				} else {
					out.setRGB(x, y, c);
				}
			}
		}
		return out;
	}
}
