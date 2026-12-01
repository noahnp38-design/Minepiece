import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;

import javax.imageio.ImageIO;

/**
 * Détoure la planche des quatre logos d'attaques du Moku Moku no Mi fournie par l'utilisateur (fond blanc, cadres dorés)
 * et les installe comme icônes du HUD (textures/gui/fruit/moku_0..3.png, 64 x 64 : White Blow, White Launcher,
 * White Snake, White Out) ; garde aussi les versions détourées en grand (tools/moku/logos). Même méthode que
 * CutMochiLogos (fond retiré depuis les bords, découpe de chaque logo).
 * Usage : java tools/CutMokuLogos.java tools/moku/logos/moku_planche_source.png
 */
public class CutMokuLogos {
	public static void main(String[] a) throws Exception {
		File big = new File("tools/moku/logos");
		big.mkdirs();
		BufferedImage sheet = CutMochiLogos.argb(ImageIO.read(new File(a[0])));
		CutMochiLogos.removeWhite(sheet);
		List<int[]> boxes = CutMochiLogos.components(sheet);
		if (boxes.size() != 4) {
			throw new IllegalStateException("4 logos attendus sur la planche, trouvés : " + boxes.size());
		}
		String[] names = {"white_blow", "white_launcher", "white_snake", "white_out"};
		for (int i = 0; i < 4; i++) {
			BufferedImage logo = CutMochiLogos.square(sheet, boxes.get(i));
			ImageIO.write(logo, "png", new File(big, "moku_" + i + "_" + names[i] + ".png"));
			ImageIO.write(CutMochiLogos.shrink(logo, CutMochiLogos.SIZE), "png", new File(CutMochiLogos.ICONS, "moku_" + i + ".png"));
			System.out.println("logo " + i + " (" + names[i] + ") : " + logo.getWidth() + " px -> moku_" + i + ".png");
		}
	}
}
