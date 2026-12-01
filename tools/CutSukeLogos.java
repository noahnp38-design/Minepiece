import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;

import javax.imageio.ImageIO;

/**
 * Installe les quatre logos d'attaques du Suke Suke no Mi fournis par l'utilisateur (une image par logo, cadre doré)
 * comme icônes du HUD (textures/gui/fruit/suke_0..3.png, 64 x 64) : Disparition (W), Frappe fantôme (X),
 * Lame invisible (C), Massacre (V). Fond blanc éventuel retiré depuis les bords, logo recadré puis réduit
 * (même méthode que CutMochiLogos).
 * Usage : java tools/CutSukeLogos.java  (lit tools/suke/logos/source_<n>_<nom>.png)
 */
public class CutSukeLogos {
	public static void main(String[] a) throws Exception {
		String[] names = {"vanish", "phantom", "blade", "massacre"};
		for (int i = 0; i < 4; i++) {
			BufferedImage im = CutMochiLogos.argb(ImageIO.read(new File("tools/suke/logos/source_" + i + "_" + names[i] + ".png")));
			CutMochiLogos.removeWhite(im);
			List<int[]> boxes = CutMochiLogos.components(im);
			int[] b = boxes.get(0);
			for (int[] c : boxes) {
				if (c[2] - c[0] > b[2] - b[0]) b = c;
			}
			BufferedImage logo = CutMochiLogos.square(im, b);
			ImageIO.write(logo, "png", new File("tools/suke/logos/suke_" + i + "_" + names[i] + ".png"));
			ImageIO.write(CutMochiLogos.shrink(logo, CutMochiLogos.SIZE), "png", new File(CutMochiLogos.ICONS, "suke_" + i + ".png"));
			System.out.println("logo " + i + " (" + names[i] + ") : " + logo.getWidth() + " px -> suke_" + i + ".png");
		}
	}
}
