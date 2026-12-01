import java.awt.image.BufferedImage;
import java.io.File;

import javax.imageio.ImageIO;

/**
 * Installe les quatre logos d'attaques de l'Ushi Ushi no Mi, modèle Girafe, fournis par l'utilisateur (une image par logo,
 * cadre doré, fond blanc ou faux damier de transparence dessiné) comme icônes du HUD (textures/gui/fruit/ushi_0..3.png,
 * 64 x 64) : Sen (W), Bigan (X), Henchi (C), Amane Dachi (V). Fond retiré comme dans CutBomuLogos, logo recadré puis
 * réduit comme dans CutMochiLogos.
 * Usage : java tools/CutUshiLogos.java  (lit tools/ushi/logos/source_<n>_<nom>.png)
 */
public class CutUshiLogos {
	public static void main(String[] a) throws Exception {
		String[] names = {"sen", "bigan", "henchi", "amane"};
		for (int i = 0; i < 4; i++) {
			BufferedImage im = CutBomuLogos.clearBackground(CutMochiLogos.argb(ImageIO.read(new File("tools/ushi/logos/source_" + i + "_" + names[i] + ".png"))));
			BufferedImage logo = CutMochiLogos.square(im, CutBomuLogos.biggest(CutMochiLogos.components(im)));
			ImageIO.write(logo, "png", new File("tools/ushi/logos/ushi_" + i + "_" + names[i] + ".png"));
			ImageIO.write(CutMochiLogos.shrink(logo, CutMochiLogos.SIZE), "png", new File(CutMochiLogos.ICONS, "ushi_" + i + ".png"));
			System.out.println("logo " + i + " (" + names[i] + ") : " + logo.getWidth() + " px -> ushi_" + i + ".png");
		}
	}
}
