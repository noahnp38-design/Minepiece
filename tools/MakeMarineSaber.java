/*
 * Sabre des Marines (objet minepiece:marine_saber, tenu par les soldats de la Marine) : modèle Blockbench construit comme
 * les autres sabres du mod (tools/MakeSwordModels.java, tools/MakeForgeCustom.java) : cubes au format libre, texture peinte
 * ici et intégrée au .bbmodel, même repère (garde en y = 0, lame vers +y, dos côté -x, tranchant côté +x, plat face à ±z).
 *
 * Sabre réglementaire de marine : lame droite à un tranchant, poli miroir, gouttière bleu marine filetée d'or avec une
 * vague blanche ; garde dorée avec coquille bleu marine bordée de blanc, écusson à l'ancre, quillon recourbé et branche de
 * garde qui rejoint le pommeau ; fusée en galuchat blanc tressée de fil bleu marine ; pommeau bleu et or.
 *
 *   java tools/MakeMarineSaber.java [<aperçu.png>]      (depuis la racine du projet)
 *   java tools/MakeWeaponItem.java marine_saber        -> modèle d'objet + texture du jeu
 *   java tools/MakeBusoSwords.java marine_saber        -> Haki de l'Armement et des Rois (+ items/marine_saber.json)
 *
 * Produit tools/marine_saber/Marine_Saber_ShookPiece.bbmodel (s'ouvre dans Blockbench) et marine_saber_texture.png.
 */
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.DoubleUnaryOperator;

public class MakeMarineSaber extends MakeForgeCustom {
	static final int NAVY_D = hex(0x16285A), NAVY_M = hex(0x22397A), NAVY_L = hex(0x3557A8), WHITE = hex(0xF4F5F2);

	void marineSaber() {
		final double L = 54;
		// ---- lame : presque droite (léger cambré du dos), pointe de sabre côté tranchant
		DoubleUnaryOperator width = t -> point(t, 0.86, 3.1 - 0.45 * t, 1.6);
		blade(L, 56, t -> -1.55 - 0.7 * t * t, width, (u, v, w, h, fw, s) -> {
			double e = w - u;
			int c = mix(hex(0x9EA7B2), hex(0xD6DCE3), u / Math.max(0.01, w));
			c = grain(c, s * 0.3, u * 0.3, 0.08, 2);
			double bev = fw * 0.3;
			if (e < bev) c = mix(c, hex(0xF3F6F9), smooth(bev, 0, e) * 0.85);
			// gouttière bleu marine filetée d'or, avec une vague blanche, de la garde aux trois quarts de la lame
			double f0 = fw * 0.13, f1 = fw * 0.43;
			if (s > 0.9 && s < L * 0.72 && u > f0 && u < f1) {
				double k = (u - f0) / (f1 - f0);
				c = grain(mix(NAVY_D, NAVY_L, 0.25 + 0.5 * Math.sin(Math.PI * k)), s, u, 0.1, 6);
				double mid = (f0 + f1) / 2 + (f1 - f0) * 0.22 * Math.sin(s * 1.5);
				if (Math.abs(u - mid) < 0.045) c = WHITE;
				if (u - f0 < 0.05 || f1 - u < 0.05) c = Y_GOLD[0];
				if (s > L * 0.72 - 0.6) c = mix(c, Y_GOLD[1], smooth(L * 0.72 - 0.6, L * 0.72, s));
			}
			if (e < 0.08) c = hex(0xFFFFFF);
			if (u < 0.07) c = hex(0x59606A);
			return c;
		}, hex(0xF2F5F8), hex(0x7E8692), hex(0xE6EAEE), 0.27);

		// ---- garde : cœur doré, écusson à l'ancre, coquille bleu marine, quillon et branche de garde
		Paint goldP = gold(Y_GOLD, 0.06);
		crossCore(Y_GOLD, null, 1.7);
		disc("Écusson de la Marine", 0, -0.55, 1.15, 1.16, (u, v, w, h) -> {
			double x = u - w / 2, y = h / 2 - v, r = Math.hypot(x, y);
			if (r > w * 0.47) return goldP.at(u, v, w, h);
			if (r > w * 0.40) return WHITE;
			int c = grain(mix(NAVY_L, NAVY_D, r / (w * 0.4)), u, v, 0.1, 31);
			// ancre dorée
			double s = w / 2.3;
			boolean anchor = (Math.abs(x) < 0.09 * s && y > -0.62 * s && y < 0.5 * s)
					|| (Math.abs(y - 0.32 * s) < 0.08 * s && Math.abs(x) < 0.36 * s)
					|| Math.abs(Math.hypot(x, y - 0.62 * s) - 0.13 * s) < 0.06 * s
					|| (y < -0.18 * s && Math.abs(Math.hypot(x, y + 0.18 * s) - 0.5 * s) < 0.08 * s && y > -0.75 * s);
			return anchor ? Y_GOLD[0] : c;
		}, goldP);
		// coquille : plaque ovale bleu marine, bordure blanche et filet d'or, décalée côté tranchant
		int n = 36;
		double[] shell = new double[2 * n];
		for (int i = 0; i < n; i++) {
			double a = 2 * Math.PI * (i + 0.5) / n;
			shell[2 * i] = 0.9 + 3.1 * Math.cos(a);
			shell[2 * i + 1] = 1.85 * Math.sin(a);
		}
		tsubaPlate("Coquille", shell, goldP, (x, z) -> {
			double d = edgeDist(shell, x, z);
			if (d < 0.12) return mix(Y_GOLD[1], Y_GOLD[2], 0.5);
			if (d < 0.26) return Y_GOLD[0];
			if (d < 0.52) return grain(WHITE, x, z, 0.06, 21);
			if (d < 0.6) return Y_GOLD[1];
			int c = grain(mix(NAVY_M, NAVY_D, Math.min(1, Math.hypot(x - 0.9, z) / 3)), x, z, 0.12, 22);
			// étoiles dorées (galons) sur la coquille
			double sx = x - 2.6, sz = Math.abs(z) - 0.0;
			if (Math.hypot(sx, sz) < 0.22) c = Y_GOLD[0];
			return c;
		});
		group = "Garde";
		chain("Quillon", new double[] {-1.9, -0.6, -3.5, -0.5, -4.4, 0.05, -4.85, 0.95}, 0.95, 0.65, 0.5, 0.42, goldP);
		disc("Bout de quillon", -4.9, 1.4, 0.55, 0.46, goldP, goldP);
		chain("Branche de garde", new double[] {2.0, -0.9, 3.35, -2.3, 3.75, -5.0, 3.75, -10.0, 3.35, -14.4, 2.2, -17.1, 0.9, -18.1},
				0.8, 0.62, 0.38, 0.3, goldP);

		// ---- poignée : galuchat blanc tressé de fil bleu marine, bagues dorées, pommeau bleu et or
		group = "Poignée";
		Paint ray = nodules(hex(0xF1EFE8), hex(0xD5D1C6), 0.3);
		Paint grip = (u, v, w, h) -> {
			double shade = 0.8 + 0.2 * Math.sin(Math.PI * Math.max(0, Math.min(1, u / w)));
			double b = frac((v + u * 0.55) / 1.15);
			if (b < 0.24) {
				double k = Math.sin(Math.PI * b / 0.24);
				int c = mix(NAVY_D, NAVY_L, k);
				if (frac(b / 0.12) < 0.12) c = mul(c, 0.7);   // deux brins torsadés
				return mul(c, shade);
			}
			if (b < 0.28) return mul(Y_GOLD[1], shade);
			return ray.at(u, v, w, h);
		};
		box("Fusée", -1.1, -16.7, -0.82, 1.1, -1.45, 0.82).allShared("marine_saber_fusee", grip).no("up", "down");
		box("Fusée (arrondi)", -0.88, -16.7, -1.02, 0.88, -1.45, 1.02).allShared("marine_saber_fusee", grip).no("up", "down");
		Paint ring = ringed(Y_GOLD);
		collar("marine_saber", "Virole", -2.55, -1.45, 1.32, 0.98, ring);
		collar("marine_saber", "Calotte", -17.6, -16.55, 1.36, 1.0, ring);
		octo("Pommeau", -19.0, -17.6, 1.05, "marine_saber_pommeau", (u, v, w, h) -> {
			int c = grain(mix(NAVY_L, NAVY_D, v / h), u, v, 0.1, 33);
			if (v < 0.12 || h - v < 0.12) c = Y_GOLD[1];
			if (Math.abs(v - h / 2) < 0.07) c = WHITE;
			return c;
		});
		octo("Bouton du pommeau", -19.55, -18.95, 0.58, "marine_saber_bouton", gold(Y_GOLD, 0.05));
	}

	public static void main(String[] args) throws Exception {
		String nom = "marine_saber";
		Path dir = ROOT.resolve("tools/" + nom);
		Files.createDirectories(dir);
		MakeMarineSaber m = new MakeMarineSaber();
		m.marineSaber();
		m.write(nom, SWORDS.get(nom)[1], bbmodel(nom), dir.resolve(nom + "_texture.png"), args.length > 0 ? Path.of(args[0]) : null);
	}
}
