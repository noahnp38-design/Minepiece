/*
 * Épées des officiers de la Marine (objets minepiece:sabre_lieutenant, rapiere_commandant, sabre_capitaine, tenues par
 * MarineOfficerEntity) : modèles Blockbench construits comme le sabre de la Marine (tools/MakeMarineSaber.java) et les
 * autres sabres du mod : cubes au format libre, texture peinte ici et intégrée au .bbmodel, même repère (garde en y = 0,
 * lame vers +y, dos côté -x, tranchant côté +x, plat face à ±z, poignée vers -y à partir de y = -1.45).
 *
 * Trois armes bien distinctes, une par grade, toutes aux couleurs de la Marine (bleu marine, blanc, or) :
 *  - Sabre de lieutenant : sabre d'officier de marine, lame courbe à gouttière, panneau bleui et doré près de la garde
 *    (rinceaux d'or) ; garde dorée en étrier (branche de garde jusqu'au pommeau), petite coquille ovale émaillée bleu à
 *    l'ancre dorée, quillon recourbé vers la poignée ; fusée en galuchat blanc filetée d'or, calotte et pommeau dorés.
 *  - Rapière de commandant : longue lame droite et fine à deux tranchants, talon gravé ; garde à l'espagnole en acier
 *    argenté : quillons droits à boules, coquille ronde gravée de la mouette de la Marine en bleu, anneaux de côté, branche
 *    de garde ; poignée noire filetée d'argent, pommeau en poire.
 *  - Sabre de capitaine : grand sabre à lame large à contre-tranchant (pointe en dos de sabre), rinceaux d'or gravés sur
 *    l'acier ; garde à panier dorée (grande coquille émaillée bleu marine à la mouette blanche, trois branches), quillon
 *    en volute ; poignée de cuir bleu marine filetée d'or, gros pommeau doré à anneau et dragonne bleu et or.
 *
 *   java tools/MakeMarineOfficerSwords.java [noms...] [--apercu <dossier>]   (depuis la racine du projet ; sans nom : les trois)
 *   puis, pour chacune :
 *   java tools/MakeWeaponItem.java <nom>        -> modèle d'objet + texture du jeu
 *   java tools/MakeBusoSwords.java <nom>        -> Haki de l'Armement et des Rois (+ items/<nom>.json)
 *   blender -b --factory-startup --python tools/blender/make_sword_gear.py -- --no-render   -> fourreaux et fiches
 *
 * Produit tools/<nom>/<Fichier>.bbmodel (s'ouvre dans Blockbench) et <nom>_texture.png.
 */
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.DoubleUnaryOperator;

public class MakeMarineOfficerSwords extends MakeForgeCustom {
	static final int NAVY_D = hex(0x15265A), NAVY_M = hex(0x22397A), NAVY_L = hex(0x3557A8), WHITE = hex(0xF4F5F2);
	static final int[] SILV = {hex(0xF2F4F7), hex(0xB4BBC4), hex(0x4E545D)};

	// =================================================================================================== lieutenant

	void lieutenant() {
		final double L = 58;
		// ---- lame courbe : gouttière le long du dos, panneau bleui et doré sur le premier tiers
		DoubleUnaryOperator width = t -> point(t, 0.86, 2.75 - 0.55 * t, 1.5);
		blade(L, 56, t -> -1.4 - 2.4 * Math.pow(t, 1.8), width, (u, v, w, h, fw, s) -> {
			double e = w - u;
			int c = mix(hex(0xA3ABB5), hex(0xDDE2E8), u / Math.max(0.01, w));
			c = grain(c, s * 0.3, u * 0.3, 0.07, 2);
			double f0 = fw * 0.12, f1 = fw * 0.32;
			if (s < L * 0.82 && u > f0 && u < f1) c = mix(c, hex(0x66707C), 0.6 * Math.sin(Math.PI * (u - f0) / (f1 - f0)));
			double p0 = fw * 0.38, p1 = fw * 0.84;
			if (s > 1.0 && s < L * 0.36 && u > p0 && u < p1) {
				double k = (u - p0) / (p1 - p0);
				int b = grain(mix(NAVY_D, NAVY_L, 0.25 + 0.45 * Math.sin(Math.PI * k)), s, u, 0.1, 7);
				double a = Math.sin(s * 1.25), mid = (p0 + p1) / 2;
				if (Math.abs(u - (mid + (p1 - p0) * 0.26 * a)) < 0.06) b = Y_GOLD[0];
				if (Math.abs(u - (mid - (p1 - p0) * 0.26 * a)) < 0.05) b = Y_GOLD[1];
				if (Math.abs(u - mid) < 0.09 && frac(s / 2.5) < 0.12) b = Y_GOLD[0];   // fleurons
				if (k < 0.08 || k > 0.92) b = Y_GOLD[1];
				if (s > L * 0.36 - 0.5) b = mix(b, c, smooth(L * 0.36 - 0.5, L * 0.36, s));
				c = b;
			}
			double bev = fw * 0.28;
			if (e < bev) c = mix(c, hex(0xF4F7FA), smooth(bev, 0, e) * 0.8);
			if (e < 0.07) c = hex(0xFFFFFF);
			if (u < 0.07) c = hex(0x59606A);
			return c;
		}, hex(0xF2F5F8), hex(0x7E8692), hex(0xE6EAEE), 0.26);

		// ---- garde dorée : cœur, coquille ovale émaillée à l'ancre, branche en étrier, quillon recourbé vers la poignée
		Paint goldP = gold(Y_GOLD, 0.06);
		crossCore(Y_GOLD, null, 1.5);
		int n = 32;
		double[] shell = new double[2 * n];
		for (int i = 0; i < n; i++) {
			double a = 2 * Math.PI * (i + 0.5) / n;
			shell[2 * i] = 0.7 + 2.45 * Math.cos(a);
			shell[2 * i + 1] = 1.55 * Math.sin(a);
		}
		tsubaPlate("Coquille", shell, goldP, (x, z) -> {
			double d = edgeDist(shell, x, z);
			if (d < 0.12) return mix(Y_GOLD[1], Y_GOLD[2], 0.5);
			if (d < 0.42) return grain(Y_GOLD[0], x, z, 0.06, 21);
			if (d < 0.5) return Y_GOLD[2];
			double cx = x - 1.7, cz = z;
			int c = grain(mix(NAVY_L, NAVY_D, Math.min(1, Math.hypot(cx, cz) / 1.3)), x, z, 0.12, 22);
			// ancre dorée (vue de dessus, en travers de la coquille côté tranchant)
			double s = 0.85;
			boolean anchor = (Math.abs(cz) < 0.09 * s * 1.4 && cx > -0.62 * s && cx < 0.5 * s)
					|| (Math.abs(cx - 0.3 * s) < 0.08 * s * 1.4 && Math.abs(cz) < 0.36 * s)
					|| Math.abs(Math.hypot(cx - 0.62 * s, cz) - 0.13 * s) < 0.07
					|| (cx < -0.18 * s && Math.abs(Math.hypot(cx + 0.18 * s, cz) - 0.5 * s) < 0.08 && cx > -0.75 * s);
			return anchor ? Y_GOLD[0] : c;
		});
		group = "Garde";
		// branche de garde en étrier, côté tranchant, de la garde au pommeau
		int m = 16;
		double[][] bow = new double[m + 1][];
		for (int i = 0; i <= m; i++) {
			double t = i / (double) m;
			bow[i] = new double[] {2.2 + (1.0 - 2.2) * t + 2.5 * Math.pow(Math.sin(Math.PI * t), 0.8), -0.8 + (-16.9 + 0.8) * t};
		}
		Paint rod = (u, v, w, h) -> grain(mix(Y_GOLD[1], Y_GOLD[0], 0.3 + 0.6 * Math.sin(Math.PI * Math.max(0, Math.min(1, u / w)))), u, v, 0.06, 54);
		tube("Branche de garde", "Garde", bow, 0.3, 0.26, 0, "sabre_lieutenant_branche", rod);
		chain("Quillon", new double[] {-1.9, -0.7, -3.3, -0.95, -4.15, -1.6, -4.4, -2.6}, 0.85, 0.6, 0.45, 0.38, goldP);
		disc("Bout de quillon", -4.3, -3.05, 0.5, 0.42, goldP, goldP);

		// ---- poignée : galuchat blanc fileté d'or, virole, calotte et pommeau dorés
		group = "Poignée";
		Paint ray = nodules(hex(0xF4F2EA), hex(0xD6D1C2), 0.3);
		Paint grip = (u, v, w, h) -> {
			double shade = 0.8 + 0.2 * Math.sin(Math.PI * Math.max(0, Math.min(1, u / w)));
			double b = frac((v + u * 0.5) / 0.95);
			if (b < 0.17) return mul(mix(Y_GOLD[1], Y_GOLD[0], Math.sin(Math.PI * b / 0.17)), shade);
			return ray.at(u, v, w, h);
		};
		box("Fusée", -1.1, -16.2, -0.82, 1.1, -1.45, 0.82).allShared("sabre_lieutenant_fusee", grip).no("up", "down");
		box("Fusée (arrondi)", -0.88, -16.2, -1.02, 0.88, -1.45, 1.02).allShared("sabre_lieutenant_fusee", grip).no("up", "down");
		Paint ring = ringed(Y_GOLD);
		collar("sabre_lieutenant", "Virole", -2.5, -1.45, 1.3, 0.96, ring);
		collar("sabre_lieutenant", "Calotte", -17.2, -16.1, 1.34, 1.0, ring);
		octo("Pommeau", -18.5, -17.2, 1.0, "sabre_lieutenant_pommeau", gold(Y_GOLD, 0.05));
		octo("Bouton du pommeau", -19.0, -18.45, 0.55, "sabre_lieutenant_bouton", gold(Y_GOLD, 0.05));
	}

	// =================================================================================================== commandant

	void commandant() {
		final double L = 66;
		// ---- lame droite et fine à deux tranchants, arête centrale, talon (ricasso) gravé
		DoubleUnaryOperator width = t -> point(t, 0.9, 1.6 - 0.45 * t, 1.25);
		dbl(L, 60, width, t -> 0.0, (u, v, w, h, fw, s) -> {
			int c = dblSteel(u, w, s, hex(0xDCE1E7), hex(0xB7BEC7), hex(0xEEF2F5), hex(0xFFFFFF));
			if (Math.abs(u - w / 2) < 0.05) c = hex(0x7E8692);                 // arête
			if (s < L * 0.3 && Math.abs(u - w / 2) < fw * 0.16) c = mix(c, hex(0x6B7480), 0.55);   // courte gouttière
			return c;
		}, hex(0xF2F5F8), hex(0xE6EAEE), 0.2);
		Paint silver = gold(SILV, 0.06);
		group = "Lame";
		box("Talon", -0.9, 0.3, -0.32, 0.9, 3.6, 0.32).ns((u, v, w, h) -> {
			int c = grain(mix(SILV[0], SILV[1], 0.5), u, v, 0.08, 61);
			if (Math.abs(u - w / 2) < 0.12 && v > 0.6 && v < h - 0.6) c = NAVY_M;     // filet gravé bleu
			if (v < 0.15 || h - v < 0.15) c = Y_GOLD[1];
			return c;
		}).sides(silver);

		// ---- garde à l'espagnole en acier argenté
		crossCore(SILV, null, 0.5);
		double[] cup = circle(2.7, 40);
		tsubaPlate("Coquille", cup, silver, (x, z) -> {
			double d = edgeDist(cup, x, z), r = Math.hypot(x, z);
			if (d < 0.12) return SILV[2];
			if (d < 0.38) return grain(Y_GOLD[0], x, z, 0.06, 62);                   // filet doré au bord
			if (d < 0.46) return SILV[2];
			int c = grain(mix(SILV[0], SILV[1], r / 2.7), x, z, 0.06, 63);
			// mouette de la Marine gravée en bleu, ailes de part et d'autre de la lame
			double ax = Math.abs(x), wing = -0.55 + 0.75 * Math.sin(Math.min(Math.PI, ax / 2.0 * Math.PI)) * 0.6 - 0.18 * ax;
			if (ax > 0.95 && ax < 2.0 && Math.abs(z - wing) < 0.14) c = NAVY_M;
			if (ax > 0.95 && ax < 1.85 && Math.abs(z - wing - 0.32) < 0.08) c = NAVY_L;
			return c;
		});
		group = "Garde";
		chain2("Quillon", new double[] {1.4, -0.85, 3.0, -0.75, 4.5, -0.3, 5.1, 0.45}, 0.62, 0.5, 0.36, 0.32, silver);
		disc("Boule de quillon (droite)", 5.2, 0.85, 0.5, 0.44, silver, silver);
		disc("Boule de quillon (gauche)", -5.2, 0.85, 0.5, 0.44, silver, silver);
		// anneaux de côté (pas d'âne), dans le plan de la lame, au-dessus des quillons
		for (int side = -1; side <= 1; side += 2) {
			int k = 14;
			double[][] loop = new double[k + 1][];
			for (int i = 0; i <= k; i++) {
				double a = Math.PI * 2 * i / k;
				loop[i] = new double[] {side * (1.9 + 0.95 * Math.cos(a)), 0.9 + 0.95 * Math.sin(a)};
			}
			tube("Anneau " + (side < 0 ? "dos" : "tranchant"), "Garde", loop, 0.2, 0.2, 0, "rapiere_anneau", silver);
		}
		// branche de garde : du quillon côté tranchant jusqu'au pommeau
		int m = 16;
		double[][] bow = new double[m + 1][];
		for (int i = 0; i <= m; i++) {
			double t = i / (double) m;
			bow[i] = new double[] {4.3 + (0.9 - 4.3) * t + 0.9 * Math.pow(Math.sin(Math.PI * t), 0.9), -0.55 + (-15.0 + 0.55) * t};
		}
		tube("Branche de garde", "Garde", bow, 0.27, 0.24, 0, "rapiere_branche", silver);

		// ---- poignée noire filetée d'argent, viroles et pommeau en poire
		group = "Poignée";
		Paint grip = (u, v, w, h) -> {
			double shade = 0.78 + 0.22 * Math.sin(Math.PI * Math.max(0, Math.min(1, u / w)));
			double b = frac((v + u * 0.3) / 0.42);
			int c = b < 0.5 ? mix(SILV[1], SILV[0], Math.sin(Math.PI * b / 0.5)) : mix(hex(0x1A1C22), hex(0x2C2F38), Math.sin(Math.PI * (b - 0.5) / 0.5));
			return mul(c, shade);
		};
		box("Fusée", -0.95, -14.6, -0.72, 0.95, -1.45, 0.72).allShared("rapiere_fusee", grip).no("up", "down");
		box("Fusée (arrondi)", -0.76, -14.6, -0.9, 0.76, -1.45, 0.9).allShared("rapiere_fusee", grip).no("up", "down");
		Paint ring = ringed(SILV);
		collar("rapiere_commandant", "Virole", -2.3, -1.45, 1.15, 0.86, ring);
		collar("rapiere_commandant", "Virole basse", -15.3, -14.5, 1.15, 0.86, ring);
		octo("Pommeau", -16.9, -15.3, 1.1, "rapiere_pommeau", silver);
		octo("Pommeau (pointe)", -17.7, -16.85, 0.7, "rapiere_pommeau_pointe", silver);
		octo("Bouton du pommeau", -18.2, -17.65, 0.4, "rapiere_bouton", gold(Y_GOLD, 0.05));
	}

	// =================================================================================================== capitaine

	void capitaine() {
		final double L = 60;
		// ---- grande lame large, légèrement courbe, à contre-tranchant : le dos descend vers le fil sur le dernier quart
		DoubleUnaryOperator full = t -> 3.35 + 0.35 * t;
		DoubleUnaryOperator width = t -> point(t, 0.76, full.applyAsDouble(t), 1.2);
		DoubleUnaryOperator back = t -> -1.75 - 2.0 * Math.pow(t, 1.6) + (full.applyAsDouble(t) - width.applyAsDouble(t)) * 0.88;
		blade(L, 60, back, width, (u, v, w, h, fw, s) -> {
			double e = w - u;
			int c = mix(hex(0xB2B9C3), hex(0xE8ECF0), u / Math.max(0.01, w));
			c = grain(c, s * 0.3, u * 0.3, 0.06, 2);
			// large gouttière près du dos
			double f0 = fw * 0.1, f1 = fw * 0.3;
			if (s < L * 0.74 && u > f0 && u < f1) c = mix(c, hex(0x5E6874), 0.62 * Math.sin(Math.PI * (u - f0) / (f1 - f0)));
			// rinceaux d'or gravés sur l'acier, de la garde à mi-lame
			if (s > 1.2 && s < L * 0.56) {
				double mid = fw * 0.6, amp = fw * 0.13, a = Math.sin(s * 0.95);
				if (Math.abs(u - (mid + amp * a)) < 0.06) c = Y_GOLD[0];
				if (Math.abs(u - (mid - amp * a)) < 0.05) c = Y_GOLD[1];
				double leaf = Math.hypot(u - (mid + amp * Math.signum(a) * 1.25), (frac(s / (Math.PI / 0.95)) - 0.5) * 2.0);
				if (leaf < 0.16) c = Y_GOLD[0];
				if (s < 1.6 + 0.4 && Math.abs(u - mid) < fw * 0.32) c = Y_GOLD[1];   // filet au talon
			}
			double bev = fw * 0.24;
			if (e < bev) c = mix(c, hex(0xF6F8FA), smooth(bev, 0, e) * 0.85);
			if (e < 0.08) c = hex(0xFFFFFF);
			if (u < 0.08) c = s > L * 0.74 ? hex(0xE8ECF0) : hex(0x59606A);       // contre-tranchant poli
			return c;
		}, hex(0xF2F5F8), hex(0x7E8692), hex(0xE6EAEE), 0.3);

		// ---- garde à panier dorée
		Paint goldP = gold(Y_GOLD, 0.06);
		crossCore(Y_GOLD, null, 1.7);
		int n = 40;
		double[] shell = new double[2 * n];
		for (int i = 0; i < n; i++) {
			double a = 2 * Math.PI * (i + 0.5) / n;
			shell[2 * i] = 0.9 + 3.4 * Math.cos(a);
			shell[2 * i + 1] = 2.15 * Math.sin(a);
		}
		tsubaPlate("Coquille", shell, goldP, (x, z) -> {
			double d = edgeDist(shell, x, z);
			if (d < 0.12) return mix(Y_GOLD[1], Y_GOLD[2], 0.5);
			if (d < 0.3) return Y_GOLD[0];
			if (d < 0.55) return grain(WHITE, x, z, 0.05, 71);
			if (d < 0.64) return Y_GOLD[1];
			double cx = x - 2.3, cz = z;
			int c = grain(mix(NAVY_M, NAVY_D, Math.min(1, Math.hypot(cx, cz) / 1.8)), x, z, 0.12, 72);
			// mouette de la Marine en blanc : deux ailes en arc, corps au centre
			double ax = Math.abs(cz);
			double wing = -0.15 + 0.55 * Math.sin(Math.min(1.0, ax / 1.35) * Math.PI) - 0.25 * ax;
			if (ax < 1.45 && Math.abs(cx - wing) < 0.15) c = WHITE;
			if (ax < 1.2 && Math.abs(cx - wing + 0.3) < 0.07) c = mix(WHITE, NAVY_L, 0.4);
			if (Math.abs(cz) < 0.18 && cx > -0.55 && cx < 0.25) c = WHITE;
			// petites étoiles dorées
			if (Math.hypot(cx + 1.05, Math.abs(cz) - 1.15) < 0.15) c = Y_GOLD[0];
			return c;
		});
		group = "Garde";
		// trois branches : la branche de garde jusqu'au pommeau, deux branches de panier qui la rejoignent
		int m = 18;
		double[][] bow = new double[m + 1][];
		double[][] b2 = new double[m + 1][];
		double[][] b3 = new double[m + 1][];
		DoubleUnaryOperator bowX = t -> 3.6 + (1.1 - 3.6) * t + 2.3 * Math.pow(Math.sin(Math.PI * t), 0.75);
		DoubleUnaryOperator bowY = t -> -0.85 + (-17.6 + 0.85) * t;
		for (int i = 0; i <= m; i++) {
			double t = i / (double) m;
			bow[i] = new double[] {bowX.applyAsDouble(t), bowY.applyAsDouble(t)};
			// les branches de panier partent de la coquille et rejoignent la branche de garde
			b2[i] = new double[] {2.9 + (bowX.applyAsDouble(0.4) - 2.9) * t + 0.9 * Math.sin(Math.PI * t), -1.0 + (bowY.applyAsDouble(0.4) + 1.0) * t};
			b3[i] = new double[] {1.9 + (bowX.applyAsDouble(0.66) - 1.9) * t + 0.8 * Math.sin(Math.PI * t), -1.05 + (bowY.applyAsDouble(0.66) + 1.05) * t};
		}
		Paint rod = (u, v, w, h) -> grain(mix(Y_GOLD[1], Y_GOLD[0], 0.3 + 0.6 * Math.sin(Math.PI * Math.max(0, Math.min(1, u / w)))), u, v, 0.06, 74);
		tube("Branche de garde", "Garde", bow, 0.34, 0.3, 0, "sabre_capitaine_branche", rod);
		tube("Branche de panier 1", "Garde", b2, 0.24, 0.22, 0.4, "sabre_capitaine_panier", rod);
		tube("Branche de panier 2", "Garde", b3, 0.22, 0.2, -0.4, "sabre_capitaine_panier", rod);
		// quillon en volute côté dos
		chain("Quillon", new double[] {-2.3, -0.75, -3.8, -0.95, -4.9, -1.7, -5.2, -2.8, -4.6, -3.6}, 1.0, 0.62, 0.5, 0.4, goldP);
		disc("Volute", -4.05, -3.45, 0.55, 0.42, goldP, goldP);

		// ---- poignée de cuir bleu marine filetée d'or, gros pommeau doré à anneau, dragonne bleu et or
		group = "Poignée";
		Paint leather = leather(NAVY_M, NAVY_D, 0.75, 0.45);
		Paint grip = (u, v, w, h) -> {
			double shade = 0.8 + 0.2 * Math.sin(Math.PI * Math.max(0, Math.min(1, u / w)));
			double b = frac((v - u * 0.45) / 0.75);
			if (b < 0.12) return mul(mix(Y_GOLD[1], Y_GOLD[0], Math.sin(Math.PI * b / 0.12)), shade);
			return leather.at(u, v, w, h);
		};
		box("Fusée", -1.2, -16.6, -0.88, 1.2, -1.45, 0.88).allShared("sabre_capitaine_fusee", grip).no("up", "down");
		box("Fusée (arrondi)", -0.96, -16.6, -1.1, 0.96, -1.45, 1.1).allShared("sabre_capitaine_fusee", grip).no("up", "down");
		Paint ring = ringed(Y_GOLD);
		collar("sabre_capitaine", "Virole", -2.7, -1.45, 1.42, 1.04, ring);
		collar("sabre_capitaine", "Calotte", -17.7, -16.5, 1.45, 1.08, ring);
		octo("Pommeau", -19.3, -17.7, 1.25, "sabre_capitaine_pommeau", (u, v, w, h) -> {
			int c = gold(Y_GOLD, 0.05).at(u, v, w, h);
			if (Math.abs(v - h / 2) < 0.08) c = NAVY_M;
			return c;
		});
		octo("Bouton du pommeau", -19.9, -19.25, 0.6, "sabre_capitaine_bouton", gold(Y_GOLD, 0.05));
		// anneau sous le pommeau, côté tranchant, et dragonne qui pend
		int k = 12;
		double[][] loop = new double[k + 1][];
		for (int i = 0; i <= k; i++) {
			double a = Math.PI * 2 * i / k;
			loop[i] = new double[] {1.55 + 0.55 * Math.cos(a), -18.6 + 0.55 * Math.sin(a)};
		}
		tube("Anneau de dragonne", "Poignée", loop, 0.14, 0.14, 0, "sabre_capitaine_anneau", gold(Y_GOLD, 0.0));
		Paint cord = (u, v, w, h) -> frac(v / 0.5) < 0.5 ? NAVY_M : Y_GOLD[0];
		box("Dragonne", 1.83, -21.6, -0.17, 2.17, -18.9, 0.17).all(cord);
		box("Gland (tête)", 1.55, -22.4, -0.45, 2.45, -21.5, 0.45).all(gold(Y_GOLD, 0.05));
		box("Gland (franges)", 1.5, -24.0, -0.5, 2.5, -22.35, 0.5).all((u, v, w, h) -> {
			int c = frac(u / 0.25) < 0.55 ? Y_GOLD[0] : Y_GOLD[1];
			return v > h - 0.2 && frac(u / 0.25) > 0.55 ? CLEAR : c;
		});
	}

	// =================================================================================================== sortie

	/** Nom de l'objet -> {fichier .bbmodel, titre Blockbench} (mêmes entrées que MakeSwordModels.SWORDS). */
	static final Map<String, String[]> OFFICER_SWORDS = new LinkedHashMap<>();
	static {
		OFFICER_SWORDS.put("sabre_lieutenant", new String[] {"Sabre_Lieutenant_ShookPiece.bbmodel", "Sabre de lieutenant de la Marine | ShookPiece"});
		OFFICER_SWORDS.put("rapiere_commandant", new String[] {"Rapiere_Commandant_ShookPiece.bbmodel", "Rapière de commandant de la Marine | ShookPiece"});
		OFFICER_SWORDS.put("sabre_capitaine", new String[] {"Sabre_Capitaine_ShookPiece.bbmodel", "Sabre de capitaine de la Marine | ShookPiece"});
	}

	public static void main(String[] args) throws Exception {
		List<String> names = new ArrayList<>();
		Path preview = null;
		for (int i = 0; i < args.length; i++) {
			if (args[i].equals("--apercu")) preview = Path.of(args[++i]);
			else names.add(args[i]);
		}
		if (names.isEmpty()) names.addAll(OFFICER_SWORDS.keySet());
		for (String nom : names) {
			String[] s = OFFICER_SWORDS.get(nom);
			if (s == null) throw new IllegalArgumentException("épée inconnue : " + nom + " (" + OFFICER_SWORDS.keySet() + ")");
			Path dir = ROOT.resolve("tools/" + nom);
			Files.createDirectories(dir);
			MakeMarineOfficerSwords m = new MakeMarineOfficerSwords();
			switch (nom) {
				case "sabre_lieutenant" -> m.lieutenant();
				case "rapiere_commandant" -> m.commandant();
				default -> m.capitaine();
			}
			m.write(nom, s[1], dir.resolve(s[0]), dir.resolve(nom + "_texture.png"),
					preview == null ? null : preview.resolve(nom + "_apercu.png"));
			System.out.println("ok " + nom);
		}
	}
}
