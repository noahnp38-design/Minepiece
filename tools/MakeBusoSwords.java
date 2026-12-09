import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import javax.imageio.ImageIO;

/**
 * Armes recouvertes du Haki de l'Armement : Shisui, Wado Ichimonji, Sandai Kitetsu, Enma, Ame no Habakiri, Yakuza Kasen, Shigure, Kiribachi, Kikoku, Funkfreed, Yubashiri,
 * Yoru, ACE et le bisento.
 *
 * Comme dans l'anime, TOUTE l'arme prend une teinte noir-violet, mais ses motifs restent lisibles : chaque pixel est
 * recoloré selon sa luminosité d'origine dans un dégradé noir -> violet, avec une petite trace de la couleur d'origine.
 *
 * Propagation fluide : FRAMES images (item/haki/<arme>_koka_1..FRAMES). La lame se recouvre par une vague qui part de la
 * garde ; chaque pixel de lame a une « arrivée » a (0 = garde, 1 = pointe) et se fond progressivement dans le Haki
 * (front adouci) ; la garde, la poignée et la hampe foncent dès le début. Arrivées :
 *  - (anciens sabres : masque tools/buso_masks/<sabre>_wave.png, rouge = bande 1..6 ; plus utilisé) ;
 *  - armes en 3D (ACE, bisento, modèles de MakeSwordModels) : position de chaque élément Blockbench de la lame le long de l'arme, reportée sur les
 *    zones de texture de ses faces.
 * Le jeu choisit l'image à chaque rendu d'après le temps écoulé (propriété minepiece:buso_coat, côté client) : l'objet
 * n'est jamais modifié.
 *
 * Écrit aussi : models/item/haki/<arme>_koka_N.json, items/<arme>.json, et pour les armes en 3D la version imprégnée des
 * Rois (item/haki/<arme>_king.png animée + textures/entity/haki/bisento_king_0..7.png pour le bisento tenu en 3e personne).
 * Usage : java tools/MakeBusoSwords.java [armes...]   (depuis la racine du projet ; sans argument : toutes)
 */
public class MakeBusoSwords {
	static final String ASSETS = "src/client/resources/assets/minepiece/";
	static final String TEX = ASSETS + "textures/item/";
	static final String[] SWORDS = {};   // (anciens masques tools/buso_masks : les sabres viennent maintenant de MakeSwordModels)
	static final String[] WEAPONS = {"ace", "bisento", "yoru", "yubashiri", "wado_ichimonji", "shisui", "sandai_kitetsu", "enma", "ame_no_habakiri", "yakuza_kasen", "shigure", "kiribachi", "kikoku", "funkfreed", "gryphon", "mogura", "cloud_sword", "marine_saber",
			"sabre_lieutenant", "rapiere_commandant", "sabre_capitaine"};   // épées des officiers de la Marine
	/** Nombre d'images de la propagation. */
	public static final int FRAMES = 12;
	/** Largeur du front de la vague (part de la longueur de la lame). */
	static final double FRONT = 0.3;
	/** Dégradé noir-violet (position, couleur). */
	static final double[] STOPS = {0.00, 0.25, 0.50, 0.75, 1.00};
	static final int[] COLORS = {0x0A0810, 0x1E1530, 0x3D2A66, 0x6A4DB0, 0xB59BF0};

	public static void main(String[] args) throws Exception {
		// « java tools/MakeBusoSwords.java yoru yubashiri » ne refait que les armes nommées
		Set<String> only = new HashSet<>(Arrays.asList(args));
		for (String s : SWORDS) {
			if (!only.isEmpty() && !only.contains(s)) continue;
			BufferedImage orig = ImageIO.read(new File(TEX + s + ".png"));
			BufferedImage maskImg = ImageIO.read(new File("tools/buso_masks/" + s + "_wave.png"));
			double[][] arrive = new double[orig.getWidth()][orig.getHeight()];
			for (int y = 0; y < orig.getHeight(); y++)
				for (int x = 0; x < orig.getWidth(); x++) {
					int band = Math.round(((maskImg.getRGB(x, y) >> 16) & 255) / 40.0F);
					arrive[x][y] = band > 0 ? (band - 1) / 6.0 : -1;
				}
			frames(s, orig, arrive);
			itemJson(s);
		}
		for (String w : WEAPONS) {
			if (!only.isEmpty() && !only.contains(w)) continue;
			BufferedImage orig = ImageIO.read(new File(TEX + w + ".png"));
			double[][] arrive = weaponMask(w, orig.getWidth(), orig.getHeight());
			frames(w, orig, arrive);
			king(w, orig, arrive);
			itemJson(w);
		}
	}

	static void frames(String s, BufferedImage orig, double[][] arrive) throws Exception {
		new File(TEX + "haki").mkdirs();
		new File(ASSETS + "models/item/haki").mkdirs();
		for (int k = 1; k <= FRAMES; k++) {
			ImageIO.write(frame(orig, arrive, k / (double) FRAMES), "png", new File(TEX + "haki/" + s + "_koka_" + k + ".png"));
			model(s, s + "_koka_" + k);
		}
		model(s, s + "_king");
		System.out.println(s + " : " + FRAMES + " images");
	}

	static void model(String base, String name) throws Exception {
		Files.writeString(Path.of(ASSETS + "models/item/haki/" + name + ".json"),
				"{\n \"parent\": \"minepiece:item/" + base + "\",\n \"textures\": {\n  \"0\": \"minepiece:item/haki/" + name
						+ "\",\n  \"particle\": \"minepiece:item/haki/" + name + "\"\n }\n}\n", StandardCharsets.UTF_8);
	}

	/**
	 * items/<arme>.json : icône d'inventaire toujours normale (le modèle 3D, ou l'icône dessinée <arme>_icon si elle
	 * existe) ; ailleurs (main, 1re / 3e personne) l'image de propagation
	 * choisie par minepiece:buso_coat (0..1 = Armement, 2 = imprégnation des Rois).
	 */
	static void itemJson(String s) throws Exception {
		StringBuilder e = new StringBuilder();
		for (int k = 1; k <= FRAMES; k++) {
			e.append(String.format(Locale.ROOT, "     {\"threshold\": %.4f, \"model\": {\"type\": \"minecraft:model\", \"model\": \"minepiece:item/haki/%s_koka_%d\"}},\n",
					(k - 0.5) / FRAMES, s, k));
		}
		e.append("     {\"threshold\": 1.5, \"model\": {\"type\": \"minecraft:model\", \"model\": \"minepiece:item/haki/" + s + "_king\"}}\n");
		String base = "{\"type\": \"minecraft:model\", \"model\": \"minepiece:item/" + s + "\"}";
		// icône dessinée à part (tools/MakeSwordIcons.java) si elle existe : models/item/<arme>_icon.json
		String gui = Files.exists(Path.of(ASSETS + "models/item/" + s + "_icon.json"))
				? "{\"type\": \"minecraft:model\", \"model\": \"minepiece:item/" + s + "_icon\"}" : base;
		String json = "{\n \"model\": {\n  \"type\": \"minecraft:select\",\n  \"property\": \"minecraft:display_context\",\n"
				+ "  \"cases\": [{\"when\": \"gui\", \"model\": " + gui + "}],\n"
				+ "  \"fallback\": {\n   \"type\": \"minecraft:range_dispatch\",\n   \"property\": \"minepiece:buso_coat\",\n   \"entries\": [\n" + e
				+ "   ],\n   \"fallback\": " + base + "\n  }\n }\n}\n";
		Files.writeString(Path.of(ASSETS + "items/" + s + ".json"), json, StandardCharsets.UTF_8);
	}

	/**
	 * Arrivée de la vague pour chaque pixel de texture d'ACE / du bisento : chaque élément de la lame du modèle Blockbench
	 * reporte sa position le long de l'arme (0 = côté garde, 1 = pointe) sur les zones de texture de ses faces ; les autres
	 * éléments (garde, poignée, hampe, ornements) valent -1.
	 */
	@SuppressWarnings("unchecked")
	static double[][] weaponMask(String w, int tw, int th) throws Exception {
		Path src = MakeSwordModels.bbmodel(w) != null ? MakeSwordModels.bbmodel(w)
				: Path.of(w.equals("ace") ? "tools/ace/ACE_Roger_Lame_Sabre.bbmodel" : "tools/bisento/Bisento_Barbe_Blanche_Lame_Fidele.bbmodel");
		Map<String, Object> model = (Map<String, Object>) new MakeAce.Json(Files.readString(src, StandardCharsets.UTF_8)).value();
		Map<?, ?> res = (Map<?, ?>) model.get("resolution");
		double uvW = MakeAce.num(res.get("width")), uvH = MakeAce.num(res.get("height"));
		int axis = w.equals("ace") ? 0 : 1;
		List<Object[]> blade = new ArrayList<>(), other = new ArrayList<>();
		double lo = 1e9, hi = -1e9;
		for (Object eo : (List<?>) model.get("elements")) {
			Map<?, ?> e = (Map<?, ?>) eo;
			String name = e.get("name") == null ? "" : e.get("name").toString();
			double[] f = MakeAce.vec(e.get("from")), t = MakeAce.vec(e.get("to"));
			double pos = (f[axis] + t[axis]) / 2;
			boolean isBlade = isBlade(w, name);
			(isBlade ? blade : other).add(new Object[] {pos, e.get("faces")});
			if (isBlade) { lo = Math.min(lo, pos); hi = Math.max(hi, pos); }
		}
		double[][] a = new double[tw][th];
		for (double[] col : a) Arrays.fill(col, -1);
		boolean[][] isBladePx = new boolean[tw][th];
		for (Object[] el : other) paint(a, isBladePx, (Map<?, ?>) el[1], -1, uvW, uvH, false);
		for (Object[] el : blade) paint(a, isBladePx, (Map<?, ?>) el[1], ((double) el[0] - lo) / (hi - lo), uvW, uvH, true);
		return a;
	}

	static boolean isBlade(String w, String n) {
		if (w.equals("bisento")) return n.startsWith("Lame ");   // tranches de MakeSwordModels.bisento()
		if (MakeSwordModels.bbmodel(w) != null) return n.startsWith("Lame ");   // tranches de MakeSwordModels
		return n.contains("Lame") || n.startsWith("Fil argent") || n.startsWith("Biseau") || n.startsWith("Dos noir") || n.startsWith("Reflet acier")
				|| n.contains("hamon") || n.contains("kissaki");
	}

	static void paint(double[][] a, boolean[][] bl, Map<?, ?> faces, double v, double uvW, double uvH, boolean blade) {
		if (faces == null) return;
		int tw = a.length, th = a[0].length;
		for (Object fo : faces.values()) {
			Map<?, ?> fc = (Map<?, ?>) fo;
			if (fc.get("uv") == null || fc.get("texture") == null) continue;
			double[] uv = MakeAce.vec(fc.get("uv"));
			int x0 = (int) Math.floor(Math.min(uv[0], uv[2]) * tw / uvW), x1 = (int) Math.ceil(Math.max(uv[0], uv[2]) * tw / uvW);
			int y0 = (int) Math.floor(Math.min(uv[1], uv[3]) * th / uvH), y1 = (int) Math.ceil(Math.max(uv[1], uv[3]) * th / uvH);
			for (int y = Math.max(0, y0); y < Math.min(th, Math.max(y1, y0 + 1)); y++)
				for (int x = Math.max(0, x0); x < Math.min(tw, Math.max(x1, x0 + 1)); x++) {
					if (blade) {
						a[x][y] = bl[x][y] ? Math.min(a[x][y], v) : v;
						bl[x][y] = true;
					} else if (!bl[x][y]) {
						a[x][y] = -1;
					}
				}
		}
	}

	static int mix(int a, int b, double k) {
		k = Math.max(0, Math.min(1, k));
		int r = (int) Math.round(((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * k);
		int g = (int) Math.round(((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * k);
		int bl = (int) Math.round((a & 255) + ((b & 255) - (a & 255)) * k);
		return (r << 16) | (g << 8) | bl;
	}

	static int ramp(double t) {
		t = Math.max(0, Math.min(1, t));
		int i = 0;
		while (i + 2 < STOPS.length && t > STOPS[i + 1]) {
			i++;
		}
		return mix(COLORS[i], COLORS[i + 1], (t - STOPS[i]) / (STOPS[i + 1] - STOPS[i]));
	}

	/** Couleur recouverte de Haki : dégradé noir-violet selon la luminosité, trace de la couleur d'origine. */
	static int coat(int c, boolean blade) {
		int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
		double l = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0;
		int base = ramp(blade ? Math.pow(l, 0.75) : Math.min(0.8, Math.pow(l, 0.95)));
		int hint = ((int) (r * 0.5) << 16) | ((int) (g * 0.36) << 8) | (int) (b * 0.55);
		return mix(base, hint, 0.3);
	}

	/** Image au temps t (0..1) : la lame se recouvre selon son arrivée (front adouci), le reste fonce dès le début. */
	static BufferedImage frame(BufferedImage orig, double[][] arrive, double t) {
		BufferedImage out = new BufferedImage(orig.getWidth(), orig.getHeight(), BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < orig.getHeight(); y++) {
			for (int x = 0; x < orig.getWidth(); x++) {
				int c = orig.getRGB(x, y);
				int a = c >>> 24;
				if (a == 0) {
					out.setRGB(x, y, c);
					continue;
				}
				double ar = arrive[x][y];
				double amount = ar >= 0 ? (t * (1 + FRONT) - ar) / FRONT : t * 3.0;
				out.setRGB(x, y, (a << 24) | mix(c & 0xFFFFFF, coat(c, ar >= 0), amount));
			}
		}
		return out;
	}

	/**
	 * Imprégnation des Rois (ACE, bisento) : lame entièrement noire parcourue d'éclairs rouges qui changent à chaque image
	 * (8 images, 2 ticks chacune, comme les sabres) ; garde et hampe gardent leurs couleurs.
	 */
	static void king(String w, BufferedImage orig, double[][] arrive) throws Exception {
		int W = orig.getWidth(), H = orig.getHeight(), n = 8;
		BufferedImage strip = new BufferedImage(W, H * n, BufferedImage.TYPE_INT_ARGB);
		for (int f = 0; f < n; f++) {
			BufferedImage fr = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
			double[] lines = new double[7];
			for (int i = 0; i < lines.length; i++) lines[i] = hash(f * 31 + i * 7) * H;
			for (int y = 0; y < H; y++)
				for (int x = 0; x < W; x++) {
					int c = orig.getRGB(x, y);
					int a = c >>> 24;
					if (a == 0 || arrive[x][y] < 0) {
						fr.setRGB(x, y, c);
						continue;
					}
					int col = mix(0x07060A, coat(c, true), 0.25);
					for (int i = 0; i < lines.length; i++) {
						double yy = lines[i] + 3.0 * Math.sin(x * 0.11 + f * 1.7 + i) + 1.5 * Math.sin(x * 0.37 + i * 2.1);
						double d = Math.abs(y - yy);
						if (d < 0.8) col = 0xFF2020;
						else if (d < 1.8) col = mix(col, 0xA00010, 0.7);
					}
					fr.setRGB(x, y, (a << 24) | col);
				}
			strip.getGraphics().drawImage(fr, 0, f * H, null);
			if (w.equals("bisento") || w.equals("mogura")) {   // armes d'hast dessinées à part en 3e personne (HeldWeapons)
				new File(ASSETS + "textures/entity/haki").mkdirs();
				ImageIO.write(fr, "png", new File(ASSETS + "textures/entity/haki/" + w + "_king_" + f + ".png"));
			}
		}
		ImageIO.write(strip, "png", new File(TEX + "haki/" + w + "_king.png"));
		Files.writeString(Path.of(TEX + "haki/" + w + "_king.png.mcmeta"),
				"{\"animation\": {\"frametime\": 2, \"interpolate\": false, \"width\": " + W + ", \"height\": " + H + "}}", StandardCharsets.UTF_8);
	}

	static double hash(int n) {
		n = (n << 13) ^ n;
		n = n * (n * n * 15731 + 789221) + 1376312589;
		return (n & 0x7FFFFFFF) / (double) 0x7FFFFFFF;
	}
}
