/*
 * Pièces de la forge à sabre : découpe les cinq sabres de tools/MakeSwordModels.java (Yoru, Wado Ichimonji, Shisui,
 * Sandai Kitetsu, Yubashiri) en trois pièces : manche (groupe « Poignée »), garde (« Garde », « Habaki et tsuba ») et
 * lame (« Lame », et « Plaque de lame » de Yoru). Puis les 20 styles de tools/MakeForgeCustom.java et les sabres ajoutés
 * depuis (Enma, Ame no Habakiri, Yakuza Kasen, Shigure, Kiribachi, Kikoku, Funkfreed, Gryphon, Mogura, Cloud Sword, Sabre de
 * la Marine : « Hampe » et « Pommeau » vont au manche ; bague / colliers dorés de la canne de Fujitora et du Kiribachi à la
 * garde).
 *
 * Toutes les pièces sont converties dans le MÊME repère (celui du Sandai Kitetsu d'origine, tools/MakeWeaponItem.java) :
 * dans les .bbmodel la garde est toujours en y = 0, la lame vers +y et la poignée vers -y, donc n'importe quel manche
 * s'emboîte sous n'importe quelle garde et n'importe quelle lame. Le sabre forgé est un modèle « composite » des trois
 * pièces choisies (items/sabre_forge.json), avec pour chacune la même vague de Haki de l'Armement que le sabre d'origine
 * (textures item/haki/<sabre>_koka_N, tools/MakeBusoSwords.java).
 *
 *   java tools/MakeForgeParts.java          (depuis la racine du projet ; réutilise MakeAce.java et MakeSwordModels.java)
 *
 * Écrit :
 *   - models/item/forge/<sabre>_<pièce>.json            pièce dans le repère commun, affichage du Kitetsu
 *   - models/item/forge/<sabre>_<pièce>_icon.json       même pièce, inventaire / sol / cadre centrés sur la pièce
 *   - models/item/forge/haki/<sabre>_<pièce>_koka_N.json, _king.json
 *   - items/<pièce>_<sabre>.json (manche_yoru, garde_wado...) et items/sabre_forge.json
 */
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public class MakeForgeParts {
	static final Path ROOT = Path.of(System.getProperty("user.dir"));
	static final Path ASSETS = ROOT.resolve("src/client/resources/assets/minepiece");

	/**
	 * Sabres ajoutés au mod après coup (tools/MakeSwordModels.java) : leurs pièces sont ramenées dans le repère commun
	 * SANS le changer (voir {@link #fit}) ; les pièces trop longues pour lui sont réduites.
	 */
	static final String[][] ADDED = {
			{"enma", "enma"}, {"ame_no_habakiri", "ame_no_habakiri"}, {"yakuza_kasen", "yakuza_kasen"}, {"shigure", "shigure"},
			{"kiribachi", "kiribachi"}, {"kikoku", "kikoku"}, {"funkfreed", "funkfreed"}, {"gryphon", "gryphon"}, {"mogura", "mogura"},
			{"cloud_sword", "cloud_sword"}, {"sabre_marine", "marine_saber"}};
	/** Clé courte (composants de l'objet, noms des pièces) -> nom du sabre (textures, .bbmodel). */
	static final String[][] SWORDS = swords();

	/** Les cinq sabres d'origine, les 20 styles de tools/MakeForgeCustom.java (forge_corail...), puis {@link #ADDED}. */
	static String[][] swords() {
		List<String[]> l = new ArrayList<>(List.of(new String[][] {
				{"wado", "wado_ichimonji"}, {"shisui", "shisui"}, {"kitetsu", "sandai_kitetsu"}, {"yubashiri", "yubashiri"}, {"yoru", "yoru"}}));
		for (String[] st : MakeForgeCustom.STYLES) l.add(new String[] {st[0], "forge_" + st[0]});
		l.addAll(List.of(ADDED));
		return l.toArray(new String[0][]);
	}

	static boolean added(String key) {
		for (String[] a : ADDED) if (a[0].equals(key)) return true;
		return false;
	}

	/**
	 * Pièce d'un sabre ajouté ramenée dans le repère commun (bornes -15,8..31,8 une fois mise à l'échelle k et décalée de
	 * off) : lame et garde réduites d'un même facteur autour de la garde (x = 0) ; manche raccourci seulement en longueur
	 * (hampe du Mogura), pour qu'il ne devienne pas un fil.
	 */
	static List<Cube> fit(List<Cube> cubes, String part, double k, double[] off, double grow) {
		double[][] b = bounds(cubes);
		double f = grow;
		for (int i = 0; i < 3; i++) {
			if (part.equals("manche") && i == 0) continue;
			double lo = (-15.8 - off[i]) / k, hi = (31.8 - off[i]) / k;
			if (b[1][i] * f > hi && b[1][i] > 0) f = hi / b[1][i];
			if (b[0][i] * f < lo && b[0][i] < 0) f = lo / b[0][i];
		}
		double fx = f;
		if (part.equals("manche")) {
			double lo = (-15.8 - off[0]) / k, hi = (31.8 - off[0]) / k;
			if (b[0][0] * fx < lo) fx = lo / b[0][0];
			if (b[1][0] * fx > hi) fx = hi / b[1][0];
		}
		if (f == 1 && fx == 1) return cubes;
		List<Cube> out = new ArrayList<>();
		for (Cube cb : cubes) {
			double[] c = {cb.c()[0] * fx, cb.c()[1] * f, cb.c()[2] * f};
			double[] h = {cb.h()[0] * f, cb.h()[1] * f, cb.h()[2] * f};
			if (fx != f) {
				// axe local du cube qui suit x (la longueur du manche) : seul lui est raccourci en plus
				for (int j = 0; j < 3; j++) if (Math.abs(cb.R()[0][j]) > 0.999) h[j] = cb.h()[j] * fx;
			}
			out.add(new Cube(c, h, cb.R(), cb.faces(), cb.name(), cb.uvW(), cb.uvH()));
		}
		System.out.printf(Locale.ROOT, "  %s ajusté : x %.3f, reste %.3f%n", part, fx, f);
		return out;
	}
	static final String[] PARTS = {"manche", "garde", "lame"};
	static final int FRAMES = 12;

	/** Prise et longueur du Sandai Kitetsu dans MakeWeaponItem (repère de référence). */
	static final double[] KIT_GRIP_BB = {0, -13.5, 0};
	static final double[] KIT_GRIP = {-9.7, 7.6, 8.0};
	static final double KIT_LENGTH = 45.3;

	record Cube(double[] c, double[] h, double[][] R, Map<?, ?> faces, String name, double uvW, double uvH) {}

	public static void main(String[] args) throws Exception {
		double[][] G = MakeAce.rotZYX(0, 0, Math.toRadians(-90));
		// 1. repère de référence : celui du Kitetsu (échelle k et décalage off de MakeWeaponItem)
		Map<String, List<Cube>> kit = load("sandai_kitetsu", G);
		double[][] kb = bounds(all(kit));
		double kKit = KIT_LENGTH / (kb[1][0] - kb[0][0]);
		double[] gw = MakeAce.mulv(G, KIT_GRIP_BB);
		double[] offKit = new double[3];
		for (int i = 0; i < 3; i++) offKit[i] = KIT_GRIP[i] - kKit * gw[i];
		for (int i = 0; i < 3; i++) {
			double lo = kKit * kb[0][i] + offKit[i], hi = kKit * kb[1][i] + offKit[i];
			if (lo < -16) offKit[i] += -16 - lo;
			else if (hi > 32) offKit[i] -= hi - 32;
		}

		// 2. toutes les pièces ; bornes de la pire combinaison (plus long manche + plus longue lame, plus grande garde)
		Map<String, Map<String, List<Cube>>> parts = new LinkedHashMap<>();
		double handleMin = 0, bladeMax = 0, yMin = 0, yMax = 0, zMin = 0, zMax = 0;
		for (String[] s : SWORDS) {
			Map<String, List<Cube>> p = load(s[1], G);
			parts.put(s[0], p);
			if (added(s[0])) continue;   // repère commun : celui des 25 premiers sabres, inchangé
			for (String part : PARTS) {
				double[][] b = bounds(p.get(part));
				System.out.printf(Locale.ROOT, "%-10s %-7s %3d cubes  x %7.2f..%7.2f  y %6.2f..%6.2f  z %6.2f..%6.2f%n",
						s[0], part, p.get(part).size(), b[0][0], b[1][0], b[0][1], b[1][1], b[0][2], b[1][2]);
				handleMin = Math.min(handleMin, b[0][0]);
				bladeMax = Math.max(bladeMax, b[1][0]);
				yMin = Math.min(yMin, b[0][1]); yMax = Math.max(yMax, b[1][1]);
				zMin = Math.min(zMin, b[0][2]); zMax = Math.max(zMax, b[1][2]);
			}
		}
		// échelle commune : celle du Kitetsu, réduite si la pire combinaison ne tient pas dans les bornes -16..32
		double k = kKit;
		k = Math.min(k, 47.6 / (bladeMax - handleMin));
		k = Math.min(k, 47.6 / (yMax - yMin));
		k = Math.min(k, 47.6 / (zMax - zMin));
		double[] off = offKit.clone();
		double[] lo = {k * handleMin + off[0], k * yMin + off[1], k * zMin + off[2]};
		double[] hi = {k * bladeMax + off[0], k * yMax + off[1], k * zMax + off[2]};
		for (int i = 0; i < 3; i++) {
			if (lo[i] < -15.8) off[i] += -15.8 - lo[i];
			else if (hi[i] > 31.8) off[i] -= hi[i] - 31.8;
		}
		double s = k / kKit;
		System.out.printf(Locale.ROOT, "repère commun : k = %.4f (Kitetsu %.4f, rapport %.3f), décalage (%.2f, %.2f, %.2f) au lieu de (%.2f, %.2f, %.2f)%n",
				k, kKit, s, off[0], off[1], off[2], offKit[0], offKit[1], offKit[2]);
		for (String[] sw : ADDED) {
			System.out.println(sw[0] + " :");
			Map<String, List<Cube>> p = parts.get(sw[0]);
			// Mogura : tête de lance courte au bout d'une longue hampe ; grossie pour faire une vraie lame de sabre
			double grow = sw[0].equals("mogura") ? 1.5 : 1.0;
			for (String part : PARTS) p.put(part, fit(p.get(part), part, k, off, part.equals("manche") ? 1.0 : grow));
		}

		// 3. affichage : celui du Kitetsu (models/item/sandai_kitetsu.json) ramené au repère commun
		@SuppressWarnings("unchecked")
		Map<String, Object> kitModel = (Map<String, Object>) new MakeAce.Json(
				Files.readString(ASSETS.resolve("models/item/sandai_kitetsu.json"), StandardCharsets.UTF_8)).value();
		Map<?, ?> disp = (Map<?, ?>) kitModel.get("display");
		Map<String, double[][]> display = new LinkedHashMap<>();
		for (Map.Entry<?, ?> en : disp.entrySet()) {
			String key = (String) en.getKey();
			Map<?, ?> tr = (Map<?, ?>) en.getValue();
			double[] rot = MakeAce.vec(tr.get("rotation")), tl = MakeAce.vec(tr.get("translation")), sc = MakeAce.vec(tr.get("scale"));
			// un point du Kitetsu p = kKit*q + offKit se retrouve en p' = k*q + off : même place à l'écran si
			// T' = T + R S (offKit - 8 - (off - 8) / s) et S' = S / s
			double[] v = new double[3];
			for (int i = 0; i < 3; i++) v[i] = (offKit[i] - 8 - (off[i] - 8) / s) * sc[i];
			display.put(key, new double[][] {rot, shift(key, rot, tl, v), {sc[0] / s, sc[1] / s, sc[2] / s}});
		}

		Files.createDirectories(ASSETS.resolve("models/item/forge/haki"));
		Map<String, double[][]> partBounds = new HashMap<>();
		for (String[] sw : SWORDS) {
			for (String part : PARTS) {
				String name = sw[1] + "_" + part;
				List<Cube> cubes = parts.get(sw[0]).get(part);
				String els = elements(cubes, k, off);
				Files.writeString(ASSETS.resolve("models/item/forge/" + name + ".json"),
						"{\n  \"textures\": {\"0\": \"minepiece:item/" + sw[1] + "\", \"particle\": \"minepiece:item/" + sw[1] + "\"},\n"
								+ "  \"elements\": [\n    " + els + "\n  ],\n  \"display\": {\n    " + displayJson(display) + "\n  }\n}\n",
						StandardCharsets.UTF_8);
				// Haki : mêmes éléments, textures de la vague (et des Rois) du sabre d'origine
				for (int f = 1; f <= FRAMES + 1; f++) {
					String tex = f <= FRAMES ? sw[1] + "_koka_" + f : sw[1] + "_king";
					String file = f <= FRAMES ? name + "_koka_" + f : name + "_king";
					Files.writeString(ASSETS.resolve("models/item/forge/haki/" + file + ".json"),
							"{\n \"parent\": \"minepiece:item/forge/" + name + "\",\n \"textures\": {\n  \"0\": \"minepiece:item/haki/" + tex
									+ "\",\n  \"particle\": \"minepiece:item/haki/" + tex + "\"\n }\n}\n", StandardCharsets.UTF_8);
				}
				// icône de la pièce seule, centrée sur la case : manche et lame en diagonale (comme le Kitetsu), garde vue de
				// face le long de la lame (la tsuba est un disque perpendiculaire à la lame : de biais, on ne verrait qu'un trait)
				double[][] b = bounds(cubes);
				double[] c = new double[3], ext = new double[3];
				for (int i = 0; i < 3; i++) {
					c[i] = k * (b[0][i] + b[1][i]) / 2 + off[i];
					ext[i] = k * (b[1][i] - b[0][i]);
				}
				// (garde en croix de Yoru, longue et plate : vue de côté comme les lames)
				boolean guard = part.equals("garde") && Math.max(ext[1], ext[2]) < 2.5 * Math.min(ext[1], ext[2]);
				double[] rot = guard ? new double[] {-20, 90, 0} : new double[] {-180, 0, -47.5};
				// taille dans la case (16 unités) : la diagonale fait ~21 unités pour une pièce longue, ~13 pour une garde
				double fit = guard ? 13.0 / Math.max(ext[1], ext[2]) : Math.min(20.5 / ext[0], 9.0 / Math.max(ext[1], ext[2]));
				StringBuilder icon = new StringBuilder();
				for (String key : new String[] {"gui", "ground", "fixed"}) {
					// (échelle plafonnée à 4 par le jeu : le centrage doit utiliser l'échelle réelle, sinon une petite garde
					// comme la bague de la canne de Fujitora part hors de la case)
					double f = Math.min(4, fit * (key.equals("ground") ? 0.5 : key.equals("fixed") ? 0.9 : 1.0));
					double[] sc2 = {f, f, f};
					// centre de la pièce au centre de la case : T = -R S (c - 8)
					double[] v = new double[3];
					for (int i = 0; i < 3; i++) v[i] = -(c[i] - 8) * sc2[i];
					double[] tl2 = shift(key, rot, new double[3], v);
					if (icon.length() > 0) icon.append(",\n    ");
					icon.append(tr(key, rot, tl2, sc2));
				}
				Files.writeString(ASSETS.resolve("models/item/forge/" + name + "_icon.json"),
						"{\n  \"parent\": \"minepiece:item/forge/" + name + "\",\n  \"display\": {\n    " + icon + "\n  }\n}\n",
						StandardCharsets.UTF_8);
				Files.writeString(ASSETS.resolve("items/" + part + "_" + sw[0] + ".json"),
						"{\n \"model\": {\"type\": \"minecraft:model\", \"model\": \"minepiece:item/forge/" + name + "_icon\"}\n}\n",
						StandardCharsets.UTF_8);
				partBounds.put(name, b);
			}
		}

		// 4. sabre forgé : composite des trois pièces choisies (composants minepiece:forge_manche / _garde / _lame)
		StringBuilder gui = new StringBuilder(), held = new StringBuilder();
		for (String part : PARTS) {
			if (gui.length() > 0) { gui.append(",\n      "); held.append(",\n      "); }
			gui.append(select(part, false));
			held.append(select(part, true));
		}
		String json = "{\n \"model\": {\n  \"type\": \"minecraft:select\",\n  \"property\": \"minecraft:display_context\",\n"
				+ "  \"cases\": [{\"when\": \"gui\", \"model\": {\"type\": \"minecraft:composite\", \"models\": [\n      " + gui + "\n    ]}}],\n"
				+ "  \"fallback\": {\"type\": \"minecraft:composite\", \"models\": [\n      " + held + "\n    ]}\n }\n}\n";
		Files.writeString(ASSETS.resolve("items/sabre_forge.json"), json, StandardCharsets.UTF_8);
		System.out.println("Pièces de forge écrites dans models/item/forge et items/");
	}

	/** Choix d'une pièce d'après le composant ; avec le Haki (vague / Rois) hors inventaire. */
	static String select(String part, boolean haki) {
		StringBuilder cases = new StringBuilder();
		for (String[] sw : SWORDS) {
			String name = sw[1] + "_" + part;
			String plain = "{\"type\": \"minecraft:model\", \"model\": \"minepiece:item/forge/" + name + "\"}";
			String m = plain;
			if (haki) {
				StringBuilder e = new StringBuilder();
				for (int f = 1; f <= FRAMES; f++) {
					double th = (f - 0.5) / FRAMES;
					e.append(String.format(Locale.ROOT, "{\"threshold\": %.4f, \"model\": {\"type\": \"minecraft:model\", \"model\": \"minepiece:item/forge/haki/%s_koka_%d\"}}, ",
							th, name, f));
				}
				e.append("{\"threshold\": 1.5, \"model\": {\"type\": \"minecraft:model\", \"model\": \"minepiece:item/forge/haki/" + name + "_king\"}}");
				m = "{\"type\": \"minecraft:range_dispatch\", \"property\": \"minepiece:buso_coat\", \"entries\": [" + e + "], \"fallback\": " + plain + "}";
			}
			if (cases.length() > 0) cases.append(", ");
			cases.append("{\"when\": \"" + sw[0] + "\", \"model\": " + m + "}");
		}
		// sans composant (sabre forgé obtenu autrement) : la pièce du Kitetsu
		String fb = "{\"type\": \"minecraft:model\", \"model\": \"minepiece:item/forge/sandai_kitetsu_" + part + "\"}";
		return "{\"type\": \"minecraft:select\", \"property\": \"minecraft:component\", \"component\": \"minepiece:forge_" + part
				+ "\", \"cases\": [" + cases + "], \"fallback\": " + fb + "}";
	}

	/** Translation d'affichage décalée de R*v (rotation du jeu ; main gauche : x, ry et rz inversés). */
	static double[] shift(String key, double[] rot, double[] tl, double[] v) {
		double m = key.contains("left") ? -1 : 1;
		double[][] Rd = MakeAce.mul(MakeAce.mul(MakeWeaponItem.rx(Math.toRadians(rot[0])), MakeWeaponItem.ry(Math.toRadians(m * rot[1]))),
				MakeWeaponItem.rz(Math.toRadians(m * rot[2])));
		double[] d = MakeAce.mulv(Rd, v);
		d[0] *= m;
		double[] out = new double[3];
		for (int i = 0; i < 3; i++) out[i] = Math.max(-80, Math.min(80, tl[i] + d[i]));
		return out;
	}

	static String tr(String key, double[] rot, double[] tl, double[] sc) {
		return String.format(Locale.ROOT, "\"%s\": {\"rotation\": [%s, %s, %s], \"translation\": [%s, %s, %s], \"scale\": [%s, %s, %s]}",
				key, n(rot[0]), n(rot[1]), n(rot[2]), n(tl[0]), n(tl[1]), n(tl[2]), n(Math.min(4, sc[0])), n(Math.min(4, sc[1])), n(Math.min(4, sc[2])));
	}

	static String displayJson(Map<String, double[][]> d) {
		StringBuilder sb = new StringBuilder();
		for (Map.Entry<String, double[][]> e : d.entrySet()) {
			if (sb.length() > 0) sb.append(",\n    ");
			sb.append(tr(e.getKey(), e.getValue()[0], e.getValue()[1], e.getValue()[2]));
		}
		return sb.toString();
	}

	/** Cubes d'un sabre, répartis par pièce, dans le repère tourné par G (comme MakeWeaponItem, étape 1). */
	static Map<String, List<Cube>> load(String nom, double[][] G) throws Exception {
		Path src = MakeSwordModels.bbmodel(nom);
		@SuppressWarnings("unchecked")
		Map<String, Object> model = (Map<String, Object>) new MakeAce.Json(Files.readString(src, StandardCharsets.UTF_8)).value();
		Map<?, ?> res = (Map<?, ?>) model.get("resolution");
		double uvW = MakeAce.num(res.get("width")), uvH = MakeAce.num(res.get("height"));
		Map<?, ?> tex0 = (Map<?, ?>) ((List<?>) model.get("textures")).get(0);
		if (tex0.get("uv_width") != null) { uvW = MakeAce.num(tex0.get("uv_width")); uvH = MakeAce.num(tex0.get("uv_height")); }
		Map<String, String> partOf = new HashMap<>();
		for (Object go : (List<?>) model.get("outliner")) {
			Map<?, ?> g = (Map<?, ?>) go;
			String gname = (String) g.get("name");
			String part = switch (gname) {
				case "Poignée", "Hampe", "Pommeau" -> "manche";
				case "Lame", "Plaque de lame" -> "lame";   // Yoru : plaque décorée le long de la lame
				default -> "garde";   // Garde, Habaki et tsuba
			};
			collect(g, part, partOf);
		}
		Map<String, List<Cube>> out = new LinkedHashMap<>();
		for (String p : PARTS) out.put(p, new ArrayList<>());
		for (Object eo : (List<?>) model.get("elements")) {
			Map<?, ?> e = (Map<?, ?>) eo;
			if (e.get("type") != null && !"cube".equals(e.get("type"))) continue;
			if (Boolean.FALSE.equals(e.get("visibility")) || Boolean.FALSE.equals(e.get("export"))) continue;
			String part = partOf.get((String) e.get("uuid"));
			if (part == null) throw new IllegalStateException(nom + " : élément hors groupe " + e.get("name"));
			double[] f = MakeAce.vec(e.get("from")), t = MakeAce.vec(e.get("to"));
			double infl = e.get("inflate") == null ? 0 : MakeAce.num(e.get("inflate"));
			for (int i = 0; i < 3; i++) { f[i] -= infl; t[i] += infl; }
			double[] o = e.get("origin") == null ? new double[3] : MakeAce.vec(e.get("origin"));
			double[] r = e.get("rotation") == null ? new double[3] : MakeAce.vec(e.get("rotation"));
			double[][] Rl = MakeAce.rotZYX(Math.toRadians(r[0]), Math.toRadians(r[1]), Math.toRadians(r[2]));
			double[][] R = MakeAce.mul(G, Rl);
			double[] c = new double[3], h = new double[3];
			for (int i = 0; i < 3; i++) { c[i] = (f[i] + t[i]) / 2 - o[i]; h[i] = (t[i] - f[i]) / 2; }
			double[] cw = MakeAce.mulv(Rl, c);
			for (int i = 0; i < 3; i++) cw[i] += o[i];
			cw = MakeAce.mulv(G, cw);
			out.get(part).add(new Cube(cw, h, R, (Map<?, ?>) e.get("faces"), e.get("name") == null ? "" : e.get("name").toString(), uvW, uvH));
		}
		// sabres sans tsuba (canne de Fujitora, Kiribachi d'Arlong) : la bague / les colliers dorés au ras de la lame font la garde
		if (nom.equals("yakuza_kasen") || nom.equals("kiribachi")) {
			for (Iterator<Cube> it = out.get("manche").iterator(); it.hasNext(); ) {
				Cube cb = it.next();
				if (cb.name().startsWith("Bague dorée") || cb.name().startsWith("Collier doré")) {
					out.get("garde").add(cb);
					it.remove();
				}
			}
		}
		// Mogura : modélisé depuis le bout de la hampe ; ramené pour que les bagues (sa garde) soient en x = 0 comme les sabres
		if (nom.equals("mogura")) {
			for (List<Cube> l : out.values()) {
				l.replaceAll(cb -> new Cube(new double[] {cb.c()[0] - 58.4, cb.c()[1], cb.c()[2]}, cb.h(), cb.R(), cb.faces(), cb.name(), cb.uvW(), cb.uvH()));
			}
		}
		return out;
	}

	static void collect(Map<?, ?> g, String part, Map<String, String> partOf) {
		for (Object c : (List<?>) g.get("children")) {
			if (c instanceof String u) partOf.put(u, part);
			else collect((Map<?, ?>) c, part, partOf);
		}
	}

	static List<Cube> all(Map<String, List<Cube>> m) {
		List<Cube> l = new ArrayList<>();
		for (List<Cube> v : m.values()) l.addAll(v);
		return l;
	}

	static double[][] bounds(List<Cube> cubes) {
		double[] min = {1e9, 1e9, 1e9}, max = {-1e9, -1e9, -1e9};
		for (Cube cb : cubes) {
			for (int sx = -1; sx <= 1; sx += 2) for (int sy = -1; sy <= 1; sy += 2) for (int sz = -1; sz <= 1; sz += 2) {
				double[] p = MakeAce.mulv(cb.R(), new double[] {sx * cb.h()[0], sy * cb.h()[1], sz * cb.h()[2]});
				for (int i = 0; i < 3; i++) { min[i] = Math.min(min[i], cb.c()[i] + p[i]); max[i] = Math.max(max[i], cb.c()[i] + p[i]); }
			}
		}
		return new double[][] {min, max};
	}

	/** Éléments du modèle d'objet (comme MakeWeaponItem, étape 3). */
	static String elements(List<Cube> cubes, double k, double[] off) {
		StringBuilder els = new StringBuilder();
		int idx = 0;
		for (Cube cb : cubes) {
			double eps = 0.004 * (idx++ % 6);
			double[] o = new double[3], f = new double[3], t = new double[3];
			for (int i = 0; i < 3; i++) {
				o[i] = k * cb.c()[i] + off[i];
				f[i] = o[i] - k * cb.h()[i];
				t[i] = o[i] + k * cb.h()[i];
				if (i == 2) { f[i] -= eps; t[i] += eps; }
				f[i] = Math.max(-16, f[i]);
				t[i] = Math.min(32, t[i]);
			}
			double[][] R = cb.R();
			double ry = Math.asin(Math.max(-1, Math.min(1, -R[2][0])));
			double rx = Math.atan2(R[2][1], R[2][2]);
			double rz = Math.atan2(R[1][0], R[0][0]);
			StringBuilder fs = new StringBuilder();
			for (String name : new String[] {"north", "south", "east", "west", "up", "down"}) {
				Map<?, ?> fc = (Map<?, ?>) cb.faces().get(name);
				if (fc == null || fc.get("texture") == null || fc.get("uv") == null) continue;
				double[] uv = MakeAce.vec(fc.get("uv"));
				int uvRot = fc.get("rotation") == null ? 0 : (int) MakeAce.num(fc.get("rotation"));
				if (fs.length() > 0) fs.append(", ");
				fs.append(String.format(Locale.ROOT, "\"%s\": {\"uv\": [%s, %s, %s, %s]%s, \"texture\": \"#0\"}", name,
						n(uv[0] * 16 / cb.uvW()), n(uv[1] * 16 / cb.uvH()), n(uv[2] * 16 / cb.uvW()), n(uv[3] * 16 / cb.uvH()),
						uvRot != 0 ? ", \"rotation\": " + uvRot : ""));
			}
			if (fs.length() == 0) continue;
			if (els.length() > 0) els.append(",\n    ");
			els.append(String.format(Locale.ROOT,
					"{\"from\": [%s, %s, %s], \"to\": [%s, %s, %s], \"rotation\": {\"origin\": [%s, %s, %s], \"x\": %s, \"y\": %s, \"z\": %s}, \"faces\": {%s}}",
					n(f[0]), n(f[1]), n(f[2]), n(t[0]), n(t[1]), n(t[2]), n(o[0]), n(o[1]), n(o[2]),
					n(Math.toDegrees(rx)), n(Math.toDegrees(ry)), n(Math.toDegrees(rz)), fs));
		}
		return els.toString();
	}

	static String n(double v) {
		String s = String.format(Locale.ROOT, "%.4f", v);
		s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
		return s.equals("-0") ? "0" : s;
	}
}
