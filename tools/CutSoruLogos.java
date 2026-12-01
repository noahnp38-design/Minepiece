import java.awt.image.BufferedImage;
import java.io.File;

import javax.imageio.ImageIO;

/**
 * Installe les huit logos d'attaques du Soru Soru no Mi, fournis par l'utilisateur (une image par logo, cadre doré, fond
 * blanc ou transparent), comme icônes du HUD (textures/gui/fruit/soru_0..7.png, 64 x 64). Fond retiré comme dans
 * CutBomuLogos, logo recadré puis réduit comme dans CutMochiLogos.
 * Kit Prometheus (0..3) : W Heavenly Fire (boule de feu), X Vague de flammes (vague), C Charge solaire (soleil géant),
 * V Soleil Ardent (laser) ; kit Zeus (4..7) : W Nuage de Zeus (monture), X Thunder Lance (rayon), C Zeus Breeze (éclair
 * sur la cible), V Raitei (orage).
 * Usage : java tools/CutSoruLogos.java  (lit tools/soru/logos/source_<n>_<nom>.png)
 */
public class CutSoruLogos {
	public static void main(String[] a) throws Exception {
		String[] names = {"heavenly_fire", "vague_flammes", "charge_solaire", "soleil_ardent", "nuage_zeus", "thunder_lance", "zeus_breeze",
				"raitei"};
		for (int i = 0; i < names.length; i++) {
			File src = new File("tools/soru/logos/source_" + i + "_" + names[i] + ".png");
			if (!src.exists()) {
				System.out.println("absent : " + src);
				continue;
			}
			BufferedImage im = CutBomuLogos.clearBackground(CutMochiLogos.argb(ImageIO.read(src)));
			// masque rond au bord de l'anneau doré : retire aussi un fond noir opaque (logo de la monture)
			BufferedImage logo = CutMochiLogos.circle(CutMochiLogos.square(im, CutBomuLogos.biggest(CutMochiLogos.components(im))));
			ImageIO.write(logo, "png", new File("tools/soru/logos/soru_" + i + "_" + names[i] + ".png"));
			ImageIO.write(CutMochiLogos.shrink(logo, CutMochiLogos.SIZE), "png", new File(CutMochiLogos.ICONS, "soru_" + i + ".png"));
			System.out.println("logo " + i + " (" + names[i] + ") : " + logo.getWidth() + " px -> soru_" + i + ".png");
		}
	}
}
