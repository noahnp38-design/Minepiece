import java.util.ArrayList;
import java.util.List;

/**
 * Skin 64 x 64 (bras fins) et accessoires 3D 128 x 128 de Rika, la petite fille de Shells Town (donneuse de quêtes de
 * l'Arc 1). Géométrie : client/quest/RikaModel.java (UV repris à l'identique). Réutilise MakeSkins (même dossier).
 *
 *   java tools/MakeRika.java        (depuis la racine du projet)
 *
 * Référence : image officielle de l'anime avant l'ellipse (wiki One Piece, « Rika_Anime_Pre_Timeskip_Infobox ») :
 * cheveux châtain roux avec une frange en mèches et deux petites couettes basses derrière les oreilles, grands yeux
 * violet foncé, joues roses ; robe à rayures horizontales bleu clair et blanches à manches courtes, capuche blanche
 * rabattue sur les épaules (robe à cordon), jambes nues, chaussures marron à bride. Elle tient des boulettes de riz
 * (onigiri) sur un tissu rose.
 */
public class MakeRika extends MakeSkins {
	static final Part SRARM = new Part(40, 16, 3, 12, 4), SLARM = new Part(32, 48, 3, 12, 4);
	static final Part SRSLEEVE = new Part(40, 32, 3, 12, 4), SLSLEEVE = new Part(48, 48, 3, 12, 4);

	MakeRika() {
		super(0);
	}

	public static void main(String[] args) throws Exception {
		MakeSkins m = new MakeSkins(31,
				// peau : reflet, base, ombre douce, ombre, ombre profonde, joues
				'T', 0xFCE4D0, 'S', 0xF6D0B4, 's', 0xE6B496, 'z', 0xCC987C, 'Z', 0xA8765E, 'p', 0xF2A496,
				// yeux violet foncé (reflet blanc), bouche
				'i', 0xFFFFFF, 'E', 0x2A1638, 'e', 0x5E3E86, 'l', 0x140A14, 'M', 0xB65A52,
				// cheveux châtain roux : très sombre, sombre, base, clair, reflet
				'X', 0x3A120A, 'D', 0x5A2014, 'H', 0x7C321E, 'h', 0x98442C, 'G', 0xB65C3C,
				// robe : rayures bleues (base, ombre) et blanches (base, ombre), capuche
				'A', 0x8AB8E6, 'a', 0x6C9ACE, 'W', 0xF2F6FA, 'w', 0xD2DCE8, 'n', 0xFFFFFF, 'c', 0xDEE4EC, 'C', 0xBAC4D0,
				// chaussures marron, boucle
				'O', 0x9E5E2C, 'o', 0x76421E, 'x', 0x4A2812, 'Y', 0xD8B060);

		// ---- tête : côté droit (nuque -> visage), visage, dos ; le côté gauche est le miroir du droit
		String[] right = {
				"DDHDDHDD",
				"DHDHHDHH",
				"DHhHHhHH",
				"XDHhHHhH",
				"XDHHsSHH", // oreille sous les cheveux
				"XDDzsSSH",
				"XXDZzsSS",
				"XXDDZzss"};
		String[] front = {
				"DHhHHhHD", // cheveux
				"HhGHhGhH", // frange, reflets
				"HShHHhSH", // pointes de la frange sur le front
				"HiEsSiEH", // grands yeux, reflet blanc
				"SEeSSEeS", // iris violet en bas
				"SpSTsSpS", // joues roses, nez
				"SSsMMsSS", // petit sourire
				"zsSSSSsz"}; // menton
		String[] back = {
				"DDHDDHDD",
				"DHDHHDHD",
				"HhHDDHhH",
				"DHhHHhHD",
				"DHHhhHHD",
				"DHHDDHHD",
				"XDHDDHDX",
				"XXDDDDXX"};
		String[] rows = new String[8];
		for (int y = 0; y < 8; y++) rows[y] = right[y] + front[y] + new StringBuilder(right[y]).reverse() + back[y];
		m.strip(HEAD, rows);
		m.top(HEAD, "DHDHHDHD", "HhHDHhHH", "DHHhHHDH", "HDhHGhHD", "DHHDHhHH", "HhHGDHhD", "DHhHHDHH", "HDHhhHDH");
		m.bottom(HEAD, "XDDDDDDX", "DzzzzzzD", "DzZZZZzD", "DzZZZZzD", "DzZZZZzD", "DzzZZzzD", "zzsssszz", "zssSSssz");
		// seconde couche : mèches qui encadrent le visage jusqu'aux joues, volume sur les côtés
		String[] hRight = {"........", "........", "........", "DHhH...H", "DHH....H", "DD......", "........", "........"};
		String[] hFront = {"........", "........", "H......H", "H......H", "D......D", "........", "........", "........"};
		String[] hBack = {"........", "........", "........", "Hh....hH", "HH....HH", "Dh....hD", "........", "........"};
		for (int y = 0; y < 8; y++) rows[y] = hRight[y] + hFront[y] + new StringBuilder(hRight[y]).reverse() + hBack[y];
		m.strip(HAT, rows);

		// ---- corps : côté droit | devant | côté gauche | dos ; capuche blanche sur les épaules puis rayures
		m.strip(BODY,
				"cnnn" + "nnnSSnnn" + "nnnc" + "nnnnnnnn",
				"Cccn" + "cnnwwnnc" + "nccC" + "nnnnnnnn",
				"aAAA" + "AAcnncAA" + "AAAa" + "ccnnnncc",
				"aAAA" + "AAAccAAA" + "AAAa" + "cCccccCc",
				"wWWW" + "WWWWWWWW" + "WWWw" + "wWWWWWWw",
				"wWWW" + "WWWWWWWW" + "WWWw" + "wwWWWWww",
				"aAAA" + "AAAAAAAA" + "AAAa" + "aAAAAAAa",
				"aAAA" + "AAAAAAAA" + "AAAa" + "aaAAAAaa",
				"wWWW" + "WWWWWWWW" + "WWWw" + "wWWWWWWw",
				"wWWW" + "WWWWWWWW" + "WWWw" + "wwWWWWww",
				"aAAA" + "AAAAAAAA" + "AAAa" + "aAAAAAAa",
				"aaAA" + "aAAAAAAa" + "AAaa" + "aaAAAAaa");
		m.top(BODY, "nnnnnnnn", "nnnSSnnn", "nnnnnnnn", "cnnnnnnc");
		m.bottom(BODY, rep('A', 8, 4));

		// ---- bras fins : manche courte rayée (bleu, blanc, bleu), bras nu, main
		m.fill(SRARM.u(), SRARM.v() + SRARM.d(), 2 * (SRARM.w() + SRARM.d()), SRARM.h(), (x, y) -> {
			boolean dark = x >= 7; // côté gauche et dos à l'ombre
			if (y <= 1) return dark ? 'a' : 'A';
			if (y == 2) return dark ? 'w' : 'W';
			if (y == 3) return dark ? 'a' : 'A';
			if (y == 4) return 'z'; // ombre sous la manche
			if (y == 11) return dark ? 'z' : 's';
			if (x == 5 && y <= 9) return 'T'; // reflet de l'avant-bras
			return dark ? 's' : 'S';
		});
		m.top(SRARM, "AAA", "AAA", "AAA", "AAA");
		m.bottom(SRARM, "sss", "sss", "sss", "sss");
		m.mirror(SRARM, SLARM);

		// ---- jambes : bas de la robe (sous la jupe 3D), jambes nues, chaussures marron à bride et boucle
		m.fill(RLEG.u(), RLEG.v() + RLEG.d(), 2 * (RLEG.w() + RLEG.d()), RLEG.h(), (x, y) -> {
			int f = x / 4, fx = x % 4;
			boolean dark = f >= 2;
			if (y <= 1) return dark ? 'w' : 'W';
			if (y == 2) return 'z';
			if (y <= 8) return f == 1 && fx == 1 ? 'T' : (dark ? 's' : 'S');
			if (y == 9) return f == 1 ? (fx == 2 ? 'Y' : 'o') : (dark ? 'o' : 'O'); // bride et boucle
			if (y == 11) return 'x';
			return dark ? 'o' : 'O';
		});
		m.top(RLEG, rep('W', 4, 4));
		m.bottom(RLEG, rep('x', 4, 4));
		m.mirror(RLEG, LLEG);
		m.noise(2);
		m.write("rika");

		// ================================================================ accessoires 3D (RikaModel)
		MakeSkins ex = extras(37,
				'X', 0x3A120A, 'D', 0x5A2014, 'H', 0x7C321E, 'h', 0x98442C, 'G', 0xB65C3C, 'k', 0x2A0C06,
				'A', 0x8AB8E6, 'a', 0x6C9ACE, 'W', 0xF2F6FA, 'w', 0xD2DCE8, 'n', 0xFFFFFF, 'c', 0xDEE4EC, 'C', 0xBAC4D0,
				'R', 0xFBFBF6, 'r', 0xDEDED4, 'N', 0x1C221C, 'P', 0xF08070, 'q', 0xC85A50);
		// couettes : mèches, élastique sombre en haut, pointe
		Part tail = new Part(0, 60, 2, 3, 2);
		for (char f : "RFLB".toCharArray()) ex.face(tail, f, (x, y) -> y == 0 ? 'k' : y == 2 ? (x == 0 ? 'H' : 'D') : (x == 0 ? 'h' : 'H'));
		ex.face(tail, 'T', (x, y) -> 'k');
		ex.face(tail, 'D', (x, y) -> 'D');
		// capuche rabattue derrière les épaules
		Part hood = new Part(12, 60, 6, 3, 2);
		ex.all(hood, (x, y) -> y == 2 ? 'C' : (x % 3 == 1 ? 'c' : 'n'));
		ex.face(hood, 'T', (x, y) -> 'n');
		// jupe : rayures horizontales (2 lignes bleu, 2 lignes blanc), ourlet bleu
		Shader skirt = (x, y) -> {
			boolean blue = (y / 2) % 2 == 0;
			boolean fold = x % 3 == 2;
			return blue ? (fold ? 'a' : 'A') : (fold ? 'w' : 'W');
		};
		Part front3d = new Part(0, 70, 9, 6, 1), back3d = new Part(22, 70, 9, 6, 1);
		Part side = new Part(44, 70, 1, 6, 5), side2 = new Part(58, 70, 1, 6, 5);
		for (Part p : new Part[] {front3d, back3d, side, side2}) ex.all(p, skirt);
		// boulette de riz : riz blanc, bande de nori, sur un tissu rose
		Part rice = new Part(0, 84, 3, 3, 3);
		for (char f : "RFLB".toCharArray()) ex.face(rice, f, (x, y) -> y == 2 ? 'N' : (x + y) % 3 == 0 ? 'r' : 'R');
		ex.face(rice, 'T', (x, y) -> (x + y) % 2 == 0 ? 'R' : 'r');
		ex.face(rice, 'D', (x, y) -> 'N');
		Part cloth = new Part(14, 84, 4, 1, 4);
		ex.all(cloth, (x, y) -> (x + y) % 3 == 0 ? 'q' : 'P');
		ex.noise(2);
		ex.write("rika_extras");

		List<Shot> shots = new ArrayList<>();
		shots.add(new Shot(front3d, 'F', 4, 20, false, false));
		shots.add(new Shot(back3d, 'B', 4, 20, false, true));
		shots.add(new Shot(hood, 'B', 5, 8, false, true));
		m.preview("rika", ex, shots);
		System.out.println("Rika : " + OUT + "rika.png, rika_extras.png (aperçu : " + PREVIEW + "rika.png)");
	}
}
