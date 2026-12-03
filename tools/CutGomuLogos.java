import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;

import javax.imageio.ImageIO;

/**
 * Installe les quatre logos d'attaques du Gomu Gomu no Mi (forme de base) fournis par l'utilisateur comme icônes du HUD
 * (textures/gui/fruit/gomu_0..3.png, 64 x 64 : Pistol, Gatling, Bazooka, Rocket). Les sources (webp converties en PNG,
 * tools/gomu/logos/gomu_N_*_source.png) ont un fond blanc autour de l'anneau doré : le fond est retiré depuis les bords,
 * le logo recadré sur lui-même, puis un masque rond net est posé au bord extérieur de l'anneau. Les versions détourées en
 * grand restent dans tools/gomu/logos. Même méthode que CutGoroLogos / CutMochiLogos.
 * (Les logos des Gears 2 à 4, gomu_jet / gomu_gigant / gomu_kong, restent ceux de tools/gomu/MakeGomuArt.java.)
 * Usage : java tools/CutGomuLogos.java
 */
public class CutGomuLogos {
	public static void main(String[] a) throws Exception {
		File dir = new File("tools/gomu/logos");
		String[] names = {"pistol", "gatling", "bazooka", "rocket"};
		for (int i = 0; i < 4; i++) {
			String base = "gomu_" + i + "_" + names[i];
			BufferedImage im = CutMochiLogos.argb(ImageIO.read(new File(dir, base + "_source.png")));
			CutMochiLogos.removeWhite(im);
			List<int[]> boxes = CutMochiLogos.components(im);
			if (boxes.size() != 1) {
				throw new IllegalStateException(base + " : 1 logo attendu, trouvés : " + boxes.size());
			}
			BufferedImage logo = CutMochiLogos.circle(CutMochiLogos.square(im, boxes.get(0)));
			ImageIO.write(logo, "png", new File(dir, base + ".png"));
			ImageIO.write(CutMochiLogos.shrink(logo, CutMochiLogos.SIZE), "png", new File(CutMochiLogos.ICONS, "gomu_" + i + ".png"));
			System.out.println("logo " + i + " (" + names[i] + ") : " + logo.getWidth() + " px -> gomu_" + i + ".png");
		}
	}
}
