import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;

/**
 * Détoure la planche 2 x 2 des logos d'attaques du Hie Hie no Mi fournie par l'utilisateur (fond blanc, cadres dorés)
 * et les installe comme icônes du HUD (textures/gui/fruit/hie_0..3.png, 64 x 64) dans l'ordre des touches :
 * haut gauche Partisan (W), haut droite Ice Time (X), bas gauche Pheasant (C), bas droite Ice Age (V).
 * Garde aussi les versions détourées en grand (tools/hie/logos). Même méthode que CutMochiLogos.
 * Usage : java tools/CutHieLogos.java tools/hie/logos/hie_planche_source.png
 */
public class CutHieLogos {
	public static void main(String[] a) throws Exception {
		File big = new File("tools/hie/logos");
		big.mkdirs();
		BufferedImage sheet = CutMochiLogos.argb(ImageIO.read(new File(a[0])));
		CutMochiLogos.removeWhite(sheet);
		// components() lit les logos par colonnes : on traite la moitié haute puis la moitié basse
		int midY = sheet.getHeight() / 2;
		List<BufferedImage> rows = List.of(sheet.getSubimage(0, 0, sheet.getWidth(), midY), sheet.getSubimage(0, midY, sheet.getWidth(), sheet.getHeight() - midY));
		List<BufferedImage> logos = new ArrayList<>();
		for (BufferedImage row : rows) {
			for (int[] b : CutMochiLogos.components(row)) {
				logos.add(CutMochiLogos.square(row, b));
			}
		}
		if (logos.size() != 4) {
			throw new IllegalStateException("4 logos attendus sur la planche, trouvés : " + logos.size());
		}
		String[] names = {"partisan", "ice_time", "pheasant", "ice_age"};
		for (int i = 0; i < 4; i++) {
			BufferedImage logo = logos.get(i);
			ImageIO.write(logo, "png", new File(big, "hie_" + i + "_" + names[i] + ".png"));
			ImageIO.write(CutMochiLogos.shrink(logo, CutMochiLogos.SIZE), "png", new File(CutMochiLogos.ICONS, "hie_" + i + ".png"));
			System.out.println("logo " + i + " (" + names[i] + ") : " + logo.getWidth() + " px -> hie_" + i + ".png");
		}
	}
}
