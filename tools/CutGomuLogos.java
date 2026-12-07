import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;

import javax.imageio.ImageIO;

/**
 * Installe les logos d'attaques du Gomu Gomu no Mi fournis par l'utilisateur comme icônes du HUD (64 x 64) :
 *  - forme de base : textures/gui/fruit/gomu_0..3.png (Pistol, Gatling, Bazooka, Rocket) ;
 *  - Gear Second : textures/gui/fruit/gomu_jet_0..3.png (Jet Pistol, Jet Rafale, Jet Bazooka, Red Hawk).
 * Les sources (webp converties en PNG, tools/gomu/logos/<icône>_<nom>_source.png) ont un fond blanc autour de l'anneau
 * doré : le fond est retiré depuis les bords, le logo recadré sur lui-même, puis un masque rond net est posé au bord
 * extérieur de l'anneau. Les versions détourées en grand restent dans tools/gomu/logos. Même méthode que CutGoroLogos /
 * CutMochiLogos.
 * (Les logos des Gears 3 et 4, gomu_gigant / gomu_kong, restent ceux de tools/gomu/MakeGomuArt.java.)
 * Usage : java tools/CutGomuLogos.java
 */
public class CutGomuLogos {
	public static void main(String[] a) throws Exception {
		File dir = new File("tools/gomu/logos");
		String[][] series = {{"gomu", "pistol", "gatling", "bazooka", "rocket"}, {"gomu_jet", "jet_pistol", "jet_rafale", "jet_bazooka", "red_hawk"}};
		for (String[] s : series) {
			for (int i = 0; i < 4; i++) {
				String icon = s[0] + "_" + i;
				String base = icon + "_" + s[i + 1];
				BufferedImage im = CutMochiLogos.argb(ImageIO.read(new File(dir, base + "_source.png")));
				CutMochiLogos.removeWhite(im);
				List<int[]> boxes = CutMochiLogos.components(im);
				if (boxes.size() != 1) {
					throw new IllegalStateException(base + " : 1 logo attendu, trouvés : " + boxes.size());
				}
				BufferedImage logo = CutMochiLogos.circle(CutMochiLogos.square(im, boxes.get(0)));
				ImageIO.write(logo, "png", new File(dir, base + ".png"));
				ImageIO.write(CutMochiLogos.shrink(logo, CutMochiLogos.SIZE), "png", new File(CutMochiLogos.ICONS, icon + ".png"));
				System.out.println("logo " + base + " : " + logo.getWidth() + " px -> " + icon + ".png");
			}
		}
	}
}
