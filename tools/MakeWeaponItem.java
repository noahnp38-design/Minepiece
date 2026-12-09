/*
 * Objets d'inventaire ACE, bisento, Yoru et Yubashiri : convertit le même modèle Blockbench que les armes tenues par Roger / Barbe Blanche
 * (format libre, rotations quelconques) en modèle d'objet Minecraft (éléments avec rotation x/y/z, appliquée en ZYX
 * comme dans Blockbench : CuboidRotation$EulerXYZRotation -> Matrix4f.rotationZYX).
 *
 *   java tools/MakeWeaponItem.java ace        (depuis la racine du projet ; réutilise MakeAce.java du même dossier)
 *   java tools/MakeWeaponItem.java bisento
 *   java tools/MakeWeaponItem.java yoru        (modèles de tools/MakeSwordModels.java)
 *   java tools/MakeWeaponItem.java yubashiri
 *
 * Produit :
 *   - src/client/resources/assets/minepiece/textures/item/<nom>.png
 *   - src/client/resources/assets/minepiece/models/item/<nom>.json
 *
 * Placement : le modèle est remis à l'échelle et déplacé pour tenir dans les bornes -16..32 des modèles d'objet ; les
 * transformations d'affichage (main, inventaire, sol...) sont reprises du Sandai Kitetsu et corrigées du décalage
 * entre la prise du Kitetsu et celle de l'arme, pour que la main tombe sur la poignée / la hampe.
 */
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public class MakeWeaponItem {
	static final Path ROOT = Path.of(System.getProperty("user.dir"));
	static final Path ASSETS = ROOT.resolve("src/client/resources/assets/minepiece");

	/** Prise du Sandai Kitetsu (milieu de la poignée) et son centre, en unités du modèle d'objet. */
	static final double[] KIT_GRIP = {-9.7, 7.6, 8.0};

	public static void main(String[] args) throws Exception {
		String nom = args.length > 0 ? args[0] : "ace";
		Path src;
		double[][] G;          // rotation globale Blockbench -> modèle d'objet (arme couchée le long de +x, poignée côté -x)
		double[] grip;         // point de prise dans le .bbmodel
		double length;         // longueur voulue dans le modèle d'objet (unités)
		double handScale = 1.0;   // taille en main par rapport au Kitetsu
		double shiftX = 0;        // marge aux deux bouts du modèle d'objet (pièces larges tournées : pommeau en boule)
		double[] fpShift = {0, 0, 0};   // décalage en 1re personne (pixels) : la poignée remonte dans le champ de vision
		if (nom.equals("ace")) {
			src = ROOT.resolve("tools/ace/ACE_Roger_Lame_Sabre.bbmodel");
			G = MakeAce.rotZYX(0, 0, 0);                       // lame déjà vers +x
			grip = new double[] {-6.0, -0.55, 0};              // AceLayer.GRIP_X / GRIP_Y
			length = 46;
		} else if (MakeSwordModels.bbmodel(nom) != null) {
			// modèles de tools/MakeSwordModels.java (Yoru et les sabres de Zoro) : épée debout (lame +y -> +x), dos côté -x
			// -> haut, tranchant vers le bas, pointe recourbée vers le haut comme le Kitetsu d'origine
			boolean yoru = nom.equals("yoru"), kiri = nom.equals("kiribachi"), kikoku = nom.equals("kikoku"), funk = nom.equals("funkfreed");
			boolean gryphon = nom.equals("gryphon"), mogura = nom.equals("mogura"), cloud = nom.equals("cloud_sword");
			src = MakeSwordModels.bbmodel(nom);
			G = MakeAce.rotZYX(0, 0, Math.toRadians(-90));
			grip = yoru ? new double[] {0, -13.6, 0} : kiri ? new double[] {-0.68, -15.3, 0} : funk ? new double[] {0, -11.0, 0}
					: gryphon ? new double[] {0, -9.7, 0} : mogura ? new double[] {0, 26.0, 0} : cloud ? new double[] {0, -24.8, 0} : nom.equals("marine_saber") ? new double[] {0, -9.1, 0}
					: new double[] {0, -13.5, 0};   // milieu de la poignée (Gryphon : poignée courte de sabre ; Mogura : sur la hampe)
			length = yoru || kiri || kikoku || mogura || cloud ? 47.5 : 45.3;
			// épées des officiers de la Marine (tools/MakeMarineOfficerSwords.java) : milieu de la fusée ; rapière et grand
			// sabre du capitaine (avec sa dragonne) un peu plus longs en main
			switch (nom) {
				case "sabre_lieutenant" -> grip = new double[] {0, -8.85, 0};
				case "rapiere_commandant" -> { grip = new double[] {0, -8.05, 0}; length = 47.5; }
				case "sabre_capitaine" -> { grip = new double[] {0, -9.05, 0}; length = 47.5; }
				default -> {}
			}
			handScale = yoru ? 1.2 : kiri ? 1.35 : kikoku ? 1.3 : cloud ? 1.35 : 1.0;
			if (cloud) {
				// pommeau en boule : ses couches (larges en travers) ne doivent pas toucher la limite -16 du modèle d'objet ;
				// le poing (dont le jeu place l'arrière ~4,5 unités au-delà de la prise) commence juste au-dessus de la boule et
				// de la bague dorée ; devant lui, un bout de manche puis la garde
				length = 47;
				shiftX = 0.5;
				fpShift = new double[] {1.5, 3.5, 0};
			}   // grande épée de Mihawk, scie d'Arlong, nodachi de Law
		} else {
			src = ROOT.resolve("tools/bisento/Bisento_Barbe_Blanche_Lame_Fidele.bbmodel");
			// hampe +y -> +x, pommeau côté -x ; puis demi-tour autour de la hampe : le tranchant regarde vers l'avant (vers
			// le viseur en 1re personne) au lieu de l'extérieur
			G = MakeAce.mul(MakeAce.rotZYX(Math.toRadians(180), 0, 0), MakeAce.rotZYX(0, 0, Math.toRadians(-90)));
			grip = new double[] {0, 24.5, 0};                  // BisentoLayer.GRIP_Y
			length = 47.5;
		}
		// épaisseur (axe z de l'objet) : ACE est épaissi pour ne plus paraître maigre en main
		double thick = nom.equals("ace") ? 1.5 : 1.0;

		@SuppressWarnings("unchecked")
		Map<String, Object> model = (Map<String, Object>) new MakeAce.Json(Files.readString(src, StandardCharsets.UTF_8)).value();
		Map<?, ?> res = (Map<?, ?>) model.get("resolution");
		double uvW = MakeAce.num(res.get("width")), uvH = MakeAce.num(res.get("height"));
		Map<?, ?> tex0 = (Map<?, ?>) ((List<?>) model.get("textures")).get(0);
		if (tex0.get("uv_width") != null) { uvW = MakeAce.num(tex0.get("uv_width")); uvH = MakeAce.num(tex0.get("uv_height")); }
		String source = (String) tex0.get("source");
		Path outTex = ASSETS.resolve("textures/item/" + nom + ".png");
		Files.write(outTex, Base64.getDecoder().decode(source.substring(source.indexOf(',') + 1)));

		// 1. Cubes dans le repère tourné par G : centre (monde), demi-tailles (repère local), rotation complète.
		List<Object[]> cubes = new ArrayList<>();
		double[] min = {1e9, 1e9, 1e9}, max = {-1e9, -1e9, -1e9};
		for (Object eo : (List<?>) model.get("elements")) {
			Map<?, ?> e = (Map<?, ?>) eo;
			if (e.get("type") != null && !"cube".equals(e.get("type"))) continue;
			if (Boolean.FALSE.equals(e.get("visibility")) || Boolean.FALSE.equals(e.get("export"))) continue;
			double[] f = MakeAce.vec(e.get("from")), t = MakeAce.vec(e.get("to"));
			double infl = e.get("inflate") == null ? 0 : MakeAce.num(e.get("inflate"));
			for (int i = 0; i < 3; i++) { f[i] -= infl; t[i] += infl; }
			double[] o = e.get("origin") == null ? new double[3] : MakeAce.vec(e.get("origin"));
			double[] r = e.get("rotation") == null ? new double[3] : MakeAce.vec(e.get("rotation"));
			double[][] R = MakeAce.mul(G, MakeAce.rotZYX(Math.toRadians(r[0]), Math.toRadians(r[1]), Math.toRadians(r[2])));
			double[][] Rl = MakeAce.rotZYX(Math.toRadians(r[0]), Math.toRadians(r[1]), Math.toRadians(r[2]));
			double[] c = new double[3], h = new double[3];
			for (int i = 0; i < 3; i++) { c[i] = (f[i] + t[i]) / 2 - o[i]; h[i] = (t[i] - f[i]) / 2; }
			double[] cw = MakeAce.mulv(Rl, c);
			for (int i = 0; i < 3; i++) cw[i] += o[i];
			cw = MakeAce.mulv(G, cw);
			if (thick != 1.0) {
				// épaisseur : centre et demi-épaisseur le long de z (exact pour les éléments tournés autour de z seulement)
				double gz = MakeAce.mulv(G, grip)[2];
				cw[2] = gz + (cw[2] - gz) * thick;
				h[2] *= thick;
			}
			for (int sx = -1; sx <= 1; sx += 2) for (int sy = -1; sy <= 1; sy += 2) for (int sz = -1; sz <= 1; sz += 2) {
				double[] p = MakeAce.mulv(R, new double[] {sx * h[0], sy * h[1], sz * h[2]});
				for (int i = 0; i < 3; i++) { min[i] = Math.min(min[i], cw[i] + p[i]); max[i] = Math.max(max[i], cw[i] + p[i]); }
			}
			cubes.add(new Object[] {cw, h, R, e.get("faces"), e.get("name") == null ? "" : e.get("name").toString()});
		}
		double[] gw = MakeAce.mulv(G, grip);

		// 2. Échelle et translation : longueur voulue le long de x ; la prise va sur celle du Kitetsu si ça tient dans
		//    les bornes, sinon on recale le modèle au plus près (le décalage est compensé dans l'affichage).
		double k = length / (max[0] - min[0]);
		double[] off = new double[3];
		for (int i = 0; i < 3; i++) off[i] = KIT_GRIP[i] - k * gw[i];
		for (int i = 0; i < 3; i++) {
			double m = i == 0 ? shiftX : 0;   // marge le long de la lame (pavés tournés de 45° : leurs coins dépassent)
			double lo = k * min[i] + off[i], hi = k * max[i] + off[i];
			if (lo < -16 + m) off[i] += -16 + m - lo;
			else if (hi > 32 - m) off[i] -= hi - (32 - m);
		}
		double[] newGrip = new double[3];
		for (int i = 0; i < 3; i++) newGrip[i] = k * gw[i] + off[i];

		// 3. Éléments
		StringBuilder els = new StringBuilder();
		int clipped = 0;
		int idx = 0;
		for (Object[] cb : cubes) {
			// anti-scintillement : les tranches de lame qui se chevauchent ont toutes la même épaisseur, leurs faces avant
			// et arrière sont donc dans le même plan (z-fighting : rayures noires sur la lame). On décale très légèrement
			// l épaisseur de chaque élément (motif sur 6) pour qu une face passe toujours devant l autre.
			double eps = 0.004 * (idx++ % 6);
			double[] cw = (double[]) cb[0], h = (double[]) cb[1];
			double[][] R = (double[][]) cb[2];
			Map<?, ?> faces = (Map<?, ?>) cb[3];
			double[] o = new double[3], f = new double[3], t = new double[3];
			for (int i = 0; i < 3; i++) {
				o[i] = k * cw[i] + off[i];
				f[i] = o[i] - k * h[i];
				t[i] = o[i] + k * h[i];
				if (i == 2) { f[i] -= eps; t[i] += eps; }
				if (f[i] < -16 || t[i] > 32) clipped++;
				f[i] = Math.max(-16, f[i]);
				t[i] = Math.min(32, t[i]);
			}
			// Euler ZYX de R = Rz * Ry * Rx
			double ry = Math.asin(Math.max(-1, Math.min(1, -R[2][0])));
			double rx = Math.atan2(R[2][1], R[2][2]);
			double rz = Math.atan2(R[1][0], R[0][0]);
			StringBuilder fs = new StringBuilder();
			for (String name : new String[] {"north", "south", "east", "west", "up", "down"}) {
				Map<?, ?> fc = (Map<?, ?>) faces.get(name);
				if (fc == null || fc.get("texture") == null || fc.get("uv") == null) continue;
				double[] uv = MakeAce.vec(fc.get("uv"));
				int uvRot = fc.get("rotation") == null ? 0 : (int) MakeAce.num(fc.get("rotation"));
				if (fs.length() > 0) fs.append(", ");
				fs.append(String.format(Locale.ROOT, "\"%s\": {\"uv\": [%s, %s, %s, %s]%s, \"texture\": \"#0\"}", name,
						n(uv[0] * 16 / uvW), n(uv[1] * 16 / uvH), n(uv[2] * 16 / uvW), n(uv[3] * 16 / uvH),
						uvRot != 0 ? ", \"rotation\": " + uvRot : ""));
			}
			if (fs.length() == 0) continue;
			if (els.length() > 0) els.append(",\n    ");
			els.append(String.format(Locale.ROOT,
					"{\"from\": [%s, %s, %s], \"to\": [%s, %s, %s], \"rotation\": {\"origin\": [%s, %s, %s], \"x\": %s, \"y\": %s, \"z\": %s}, \"faces\": {%s}}",
					n(f[0]), n(f[1]), n(f[2]), n(t[0]), n(t[1]), n(t[2]), n(o[0]), n(o[1]), n(o[2]),
					n(Math.toDegrees(rx)), n(Math.toDegrees(ry)), n(Math.toDegrees(rz)), fs));
		}

		// 4. Affichage : celui du Kitetsu d'origine (figé dans tools/sword_display.json, car le Kitetsu est lui-même refait
		//    par cet outil), décalé de (prise de l'arme - prise du Kitetsu) pour les mains, et du décalage des centres pour le
		//    reste (inventaire, sol, cadre, tête), avec l'échelle adaptée.
		@SuppressWarnings("unchecked")
		Map<String, Object> kit = (Map<String, Object>) new MakeAce.Json(
				Files.readString(ROOT.resolve("tools/sword_display.json"), StandardCharsets.UTF_8)).value();
		Map<?, ?> disp = (Map<?, ?>) kit.get("display");
		double kitLen = 45.3, kitCenterX = 8.25;
		double[] center = new double[3];
		for (int i = 0; i < 3; i++) center[i] = k * (min[i] + max[i]) / 2 + off[i];
		StringBuilder ds = new StringBuilder();
		for (Map.Entry<?, ?> en : disp.entrySet()) {
			String key = (String) en.getKey();
			Map<?, ?> tr = (Map<?, ?>) en.getValue();
			double[] rot = MakeAce.vec(tr.get("rotation")), tl = MakeAce.vec(tr.get("translation")), sc = MakeAce.vec(tr.get("scale"));
			boolean hand = key.contains("hand");
			double[] delta = new double[3];
			if (hand) for (int i = 0; i < 3; i++) { delta[i] = newGrip[i] - KIT_GRIP[i]; sc[i] *= handScale; }
			else {
				double fit = Math.min(1.0, kitLen / length);
				for (int i = 0; i < 3; i++) sc[i] *= fit;
				delta = new double[] {center[0] - kitCenterX, center[1] - 7.8, center[2] - 8.0};
			}
			// ItemTransform : v -> T + Rxyz * S * v ; on veut le même point écran pour la prise / le centre.
			// Main gauche : le jeu inverse translation x et rotations y, z (ItemTransform.apply(leftHand = true)).
			double m = key.contains("left") ? -1 : 1;
			double[][] Rd = MakeAce.mul(MakeAce.mul(rx(Math.toRadians(rot[0])), ry(Math.toRadians(m * rot[1]))), rz(Math.toRadians(m * rot[2])));
			double[] d = MakeAce.mulv(Rd, new double[] {delta[0] * sc[0], delta[1] * sc[1], delta[2] * sc[2]});
			d[0] *= m;
			for (int i = 0; i < 3; i++) tl[i] = Math.max(-80, Math.min(80, tl[i] - d[i] + (key.startsWith("firstperson") ? fpShift[i] : 0)));
			if (ds.length() > 0) ds.append(",\n    ");
			ds.append(String.format(Locale.ROOT, "\"%s\": {\"rotation\": [%s, %s, %s], \"translation\": [%s, %s, %s], \"scale\": [%s, %s, %s]}",
					key, n(rot[0]), n(rot[1]), n(rot[2]), n(tl[0]), n(tl[1]), n(tl[2]), n(sc[0]), n(sc[1]), n(sc[2])));
		}

		String json = "{\n  \"textures\": {\"0\": \"minepiece:item/" + nom + "\", \"particle\": \"minepiece:item/" + nom + "\"},\n"
				+ "  \"elements\": [\n    " + els + "\n  ],\n  \"display\": {\n    " + ds + "\n  }\n}\n";
		Files.writeString(ASSETS.resolve("models/item/" + nom + ".json"), json, StandardCharsets.UTF_8);
		System.out.printf(Locale.ROOT, "%s : %d éléments, échelle %.3f, prise (%.2f, %.2f, %.2f), bornes x %.2f..%.2f y %.2f..%.2f z %.2f..%.2f, rognés %d%n",
				nom, cubes.size(), k, newGrip[0], newGrip[1], newGrip[2],
				k * min[0] + off[0], k * max[0] + off[0], k * min[1] + off[1], k * max[1] + off[1], k * min[2] + off[2], k * max[2] + off[2], clipped);
	}

	static double[][] rx(double a) { return new double[][] {{1, 0, 0}, {0, Math.cos(a), -Math.sin(a)}, {0, Math.sin(a), Math.cos(a)}}; }
	static double[][] ry(double a) { return new double[][] {{Math.cos(a), 0, Math.sin(a)}, {0, 1, 0}, {-Math.sin(a), 0, Math.cos(a)}}; }
	static double[][] rz(double a) { return new double[][] {{Math.cos(a), -Math.sin(a), 0}, {Math.sin(a), Math.cos(a), 0}, {0, 0, 1}}; }

	static String n(double v) {
		String s = String.format(Locale.ROOT, "%.4f", v);
		s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
		return s.equals("-0") ? "0" : s;
	}
}
