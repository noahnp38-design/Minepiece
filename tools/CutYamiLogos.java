import java.awt.image.BufferedImage;
import java.io.File;

import javax.imageio.ImageIO;

/**
 * Installe les quatre logos d'attaques du Yami Yami no Mi (Barbe Noire), fournis par l'utilisateur (une image par logo,
 * cadre doré, fond blanc ou faux damier de transparence dessiné) comme icônes du HUD (textures/gui/fruit/yami_0..3.png,
 * 64 x 64) : Kurouzu (W), Black Hole (X), Tornade des Ténèbres (C), Soleil Noir (V). Fond retiré comme dans CutBomuLogos, logo recadré puis
 * réduit comme dans CutMochiLogos.
 * Logo 0 (Kurouzu) : la main avait 6 doigts ; source_0 est la version corrigée à 5 doigts (doigt replié du centre
 * recouvert de paume), l'original est gardé dans original_0_kurouzu_6_doigts.png.
 * Usage : java tools/CutYamiLogos.java  (lit tools/yami/logos/source_<n>_<nom>.png)
 */
public class CutYamiLogos {
	public static void main(String[] a) throws Exception {
		String[] names = {"kurouzu", "black_hole", "tornade", "soleil_noir"};
		for (int i = 0; i < 4; i++) {
			BufferedImage im = CutBomuLogos.clearBackground(CutMochiLogos.argb(ImageIO.read(new File("tools/yami/logos/source_" + i + "_" + names[i] + ".png"))));
			BufferedImage logo = CutMochiLogos.square(im, CutBomuLogos.biggest(CutMochiLogos.components(im)));
			ImageIO.write(logo, "png", new File("tools/yami/logos/yami_" + i + "_" + names[i] + ".png"));
			ImageIO.write(CutMochiLogos.shrink(logo, CutMochiLogos.SIZE), "png", new File(CutMochiLogos.ICONS, "yami_" + i + ".png"));
			System.out.println("logo " + i + " (" + names[i] + ") : " + logo.getWidth() + " px -> yami_" + i + ".png");
		}
	}
}
