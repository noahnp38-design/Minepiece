import java.awt.image.BufferedImage;
import java.io.File;

import javax.imageio.ImageIO;

/**
 * Installe les quatre logos d'attaques du Gura Gura no Mi fournis par l'utilisateur (une image par logo,
 * cadre doré, fond blanc ou faux damier de transparence dessiné) comme icônes du HUD (textures/gui/fruit/gura_0..3.png,
 * 64 x 64) : Shima Yurashi (W), Kabutowari (X), Gekishin (C), Kaishin : Tsunami (V). Fond retiré comme dans CutBomuLogos, logo recadré puis
 * réduit comme dans CutMochiLogos.
 * Usage : java tools/CutGuraLogos.java  (lit tools/gura/logos/source_<n>_<nom>.png)
 */
public class CutGuraLogos {
	public static void main(String[] a) throws Exception {
		String[] names = {"shima_yurashi", "kabutowari", "gekishin", "kaishin"};
		for (int i = 0; i < 4; i++) {
			BufferedImage im = CutBomuLogos.clearBackground(CutMochiLogos.argb(ImageIO.read(new File("tools/gura/logos/source_" + i + "_" + names[i] + ".png"))));
			BufferedImage logo = CutMochiLogos.square(im, CutBomuLogos.biggest(CutMochiLogos.components(im)));
			ImageIO.write(logo, "png", new File("tools/gura/logos/gura_" + i + "_" + names[i] + ".png"));
			ImageIO.write(CutMochiLogos.shrink(logo, CutMochiLogos.SIZE), "png", new File(CutMochiLogos.ICONS, "gura_" + i + ".png"));
			System.out.println("logo " + i + " (" + names[i] + ") : " + logo.getWidth() + " px -> gura_" + i + ".png");
		}
	}
}
