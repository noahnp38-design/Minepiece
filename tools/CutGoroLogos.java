import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;

import javax.imageio.ImageIO;

/**
 * Installe les quatre logos d'attaques du Goro Goro no Mi fournis par l'utilisateur comme icônes du HUD
 * (textures/gui/fruit/goro_0..3.png, 64 x 64 : Sango, El Thor, Mamaragan, Raigo). Les sources (webp converties en PNG,
 * tools/goro/logos/goro_N_*_source.png) ont un fond blanc ou transparent autour de l'anneau doré : le fond est retiré
 * depuis les bords, le logo recadré sur lui-même, puis un masque rond net est posé au bord extérieur de l'anneau.
 * Les versions détourées en grand restent dans tools/goro/logos. Même méthode que CutMochiLogos / CutMokuLogos.
 * Usage : java tools/CutGoroLogos.java
 */
public class CutGoroLogos {
	public static void main(String[] a) throws Exception {
		File dir = new File("tools/goro/logos");
		String[] names = {"sango", "el_thor", "mamaragan", "raigo"};
		for (int i = 0; i < 4; i++) {
			String base = "goro_" + i + "_" + names[i];
			BufferedImage im = CutMochiLogos.argb(ImageIO.read(new File(dir, base + "_source.png")));
			CutMochiLogos.removeWhite(im);
			List<int[]> boxes = CutMochiLogos.components(im);
			if (boxes.size() != 1) {
				throw new IllegalStateException(base + " : 1 logo attendu, trouvés : " + boxes.size());
			}
			BufferedImage logo = CutMochiLogos.circle(CutMochiLogos.square(im, boxes.get(0)));
			ImageIO.write(logo, "png", new File(dir, base + ".png"));
			ImageIO.write(CutMochiLogos.shrink(logo, CutMochiLogos.SIZE), "png", new File(CutMochiLogos.ICONS, "goro_" + i + ".png"));
			System.out.println("logo " + i + " (" + names[i] + ") : " + logo.getWidth() + " px -> goro_" + i + ".png");
		}
	}
}
