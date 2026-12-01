import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Générateur des ressources du Tori Tori no Mi, modèle Phénix (textures, modèles .bbmodel, modèle d'objet du fruit,
 * icônes, aperçus). Lancer depuis la racine du projet :
 *
 *   java tools/phoenix/MakePhoenix.java            (tout)
 *   java tools/phoenix/MakePhoenix.java previews   (aperçus seulement)
 *
 * Sorties :
 *   tools/phoenix/models/*.bbmodel                         modèles Blockbench (textures intégrées, os, animations)
 *   src/client/resources/assets/minepiece/phoenix/*.bbmodel les mêmes, lus par le jeu au chargement (PhoenixModels)
 *   src/client/resources/assets/minepiece/textures/...     textures (atlas, flammes, icônes)
 *   src/client/resources/assets/minepiece/models/item/tori_tori_no_mi_phoenix*.json  modèle d'objet du fruit
 *   tools/phoenix/previews/*.png                           aperçus rendus à partir des vrais modèles
 *
 * Les .bbmodel peuvent ensuite être retouchés dans Blockbench : le jeu relit le fichier de assets/minepiece/phoenix.
 * (Relancer ce générateur ÉCRASE ces fichiers : après une retouche manuelle, ne plus le relancer, ou ne copier que
 * les textures.)
 */
public class MakePhoenix {
	static final Path ROOT = Path.of(System.getProperty("user.dir"));
	static final Path ASSETS = ROOT.resolve("src/client/resources/assets/minepiece");
	static final Path TOOLS = ROOT.resolve("tools/phoenix");

	public static void main(String[] args) throws Exception {
		Files.createDirectories(TOOLS.resolve("models"));
		Files.createDirectories(TOOLS.resolve("previews"));
		Files.createDirectories(ASSETS.resolve("phoenix"));
		Set<String> only = new HashSet<>(Arrays.asList(args));
		boolean all = only.isEmpty();

		if (all || only.contains("fruit")) fruit();
		if (all || only.contains("hybrid") || only.contains("full") || only.contains("extras")) {
			Atlas.write(ASSETS);
		}
		if (all || only.contains("hybrid")) {
			HybridAtlas.write(ASSETS);
			Hybrid.run();
		}
		if (all || only.contains("full")) {
			FullAtlas.write(ASSETS);
			Full.run();
		}
		if (all || only.contains("extras")) Extras.run();
		if (all || only.contains("fx")) Fx.run(ASSETS);
		if (all || only.contains("icons")) Icons.run(ASSETS);
		System.out.println("OK");
	}

	// ------------------------------------------------------------------ sorties communes

	static void writeModel(Bb.Model m, boolean runtime) throws Exception {
		String json = Bb.toBbmodel(m);
		Files.writeString(TOOLS.resolve("models/" + m.name + ".bbmodel"), json, StandardCharsets.UTF_8);
		if (runtime) Files.writeString(ASSETS.resolve("phoenix/" + m.name + ".bbmodel"), json, StandardCharsets.UTF_8);
		System.out.println(m.name + " : " + m.cubeCount() + " cubes, " + m.anims.size() + " animations");
	}

	static void png(BufferedImage im, Path p) throws Exception {
		Files.createDirectories(p.getParent());
		javax.imageio.ImageIO.write(im, "png", p.toFile());
	}

	static void preview(Bb.Model m, Render.Pose pose, String name, int w, int h, Render.View v) throws Exception {
		BufferedImage big = Render.render(Render.quads(m, pose), w * 2, h * 2, scaled(v, 2));
		png(Render.down(big, 2), TOOLS.resolve("previews/" + name + ".png"));
	}

	/** Agrandissement au plus proche voisin (aperçu des icônes pixel art), fond uni. */
	static BufferedImage up(BufferedImage s, int f, int bg) {
		BufferedImage o = new BufferedImage(s.getWidth() * f, s.getHeight() * f, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < o.getHeight(); y++)
			for (int x = 0; x < o.getWidth(); x++) {
				int c = s.getRGB(x / f, y / f);
				o.setRGB(x, y, (c >>> 24) == 0 ? bg : c);
			}
		return o;
	}

	static Render.View scaled(Render.View v, int f) {
		Render.View o = new Render.View();
		o.yaw = v.yaw; o.pitch = v.pitch; o.roll = v.roll; o.scale = v.scale * f; o.cx = v.cx; o.cy = v.cy; o.cz = v.cz; o.bg = v.bg;
		o.emissive = v.emissive; o.offX = v.offX * f; o.offY = v.offY * f;
		return o;
	}

	static Render.View view(double yaw, double pitch, double scale, double cx, double cy, double cz, int bg) {
		Render.View v = new Render.View();
		v.yaw = yaw; v.pitch = pitch; v.scale = scale; v.cx = cx; v.cy = cy; v.cz = cz; v.bg = bg;
		return v;
	}

	// ------------------------------------------------------------------ fruit

	static void fruit() throws Exception {
		Bb.Model m = Fruit.build();
		writeModel(m, false);
		BufferedImage tex = m.textures.get(0).img;
		png(tex, ASSETS.resolve("textures/item/tori_phoenix_fruit_3d.png"));
		ItemModel.write(m, ASSETS.resolve("models/item/tori_tori_no_mi_phoenix_3d.json"), "minepiece:item/tori_phoenix_fruit_3d");

		// icône 64 x 64 : rendu du vrai modèle, trois quarts face, contour sombre (style des autres icônes de fruits)
		Render.View iv = view(205, 14, 2.55, 8, 10.6, 8, 0);
		iv.offY = 1;
		BufferedImage icon = Render.render(Render.quads(m, null), 64, 64, iv);
		icon = Render.outline(icon, 0xFF06122E);
		png(icon, ASSETS.resolve("textures/item/tori_tori_no_mi_phoenix.png"));
		png(icon, TOOLS.resolve("tori_tori_phoenix_fruit_icon.png"));
		png(up(icon, 4, 0xFF2A3140), TOOLS.resolve("previews/fruit_icone_x4.png"));

		for (int i = 0; i < 4; i++) {
			preview(m, null, "fruit_" + i, 256, 256, view(180 + i * 90 + 25, 18, 10, 8, 10.5, 8, 0xFF1B2333));
		}
		preview(m, null, "fruit_dessus", 256, 256, view(200, 62, 10, 8, 11, 8, 0xFF1B2333));
	}
}
