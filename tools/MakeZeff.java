import java.util.ArrayList;
import java.util.List;

/**
 * Skin 64 x 64 (bras larges) et accessoires 3D 128 x 128 de Zeff « au pied rouge », chef cuisinier du Baratie et maître
 * de Sanji. Géométrie : client/quest/ZeffModel.java (UV repris à l'identique). Réutilise MakeSkins (même dossier).
 *
 *   java tools/MakeZeff.java        (depuis la racine du projet)
 *
 * D'après les images officielles du wiki One Piece (Zeff_Anime_Infobox.png, Zeff_Gives_Krieg_Food.png,
 * Gin's_Shotgun.png) : homme âgé et musclé, peau hâlée, cheveux blond clair, gros sourcils froncés ; moustache blonde
 * prolongée par deux longues tresses qui tombent sur la poitrine, nouées au bout ; petite barbiche ; toque de chef
 * immense et plissée (presque aussi haute que lui), bandeau lacé ; veste de chef blanche croisée à manches retroussées,
 * foulard bleu au cou ; tablier blanc jusqu'aux genoux ; pantalon bordeaux ; jambe droite remplacée par une jambe de
 * bois (emboîture cerclée au genou), botte sombre à gauche.
 */
public class MakeZeff extends MakeSkins {
	MakeZeff() {
		super(0);
	}

	public static void main(String[] args) throws Exception {
		Object[] palette = {
				// peau hâlée : reflet, base, ombre douce, ombre, ombre profonde
				'T', 0xECBE94, 'S', 0xDCA67C, 's', 0xC48C62, 'z', 0xA46E4A, 'Z', 0x7E5236,
				// yeux (blanc, iris gris-bleu sombre), bouche
				'i', 0xF2EEE6, 'E', 0x2C3444, 'l', 0x3A2018, 'M', 0x8C4C3A,
				// blond clair (cheveux, moustache, tresses) : reflet, base, ombre, ombre profonde
				'Y', 0xF4E2A4, 'y', 0xDCC27A, 'b', 0xBA9C56, 'B', 0x8E723A,
				// blanc du cuisinier : base, ombre, ombre profonde, boutons / coutures
				'W', 0xF6F5EF, 'w', 0xDEDDD4, 'v', 0xC2C1B8, 'K', 0x9C9A92,
				// lacet gris de la toque
				'k', 0x5C606A,
				// foulard bleu : base, ombre, ombre profonde
				'A', 0x3264B0, 'a', 0x224A88, 'q', 0x16325E,
				// pantalon bordeaux : base, ombre, ombre profonde
				'P', 0x74302A, 'p', 0x5A2420, 'O', 0x3E1816,
				// botte sombre
				'X', 0x2E221A, 'x', 0x1A120D,
				// jambe de bois : clair, base, sombre ; cercle de fer
				'D', 0x8A6040, 'd', 0x6A4628, 'G', 0x46301C, 'I', 0x9AA0A8, 'j', 0x6A7078};
		MakeSkins m = new MakeSkins(61, palette);

		// ---- tête : côté droit (nuque -> visage), visage, dos ; le côté gauche est le miroir du droit.
		// Les deux premières lignes sont sous le bandeau de la toque.
		String[] right = {
				"yYyyYyyy",
				"yyYyybSS",
				"byyyyySS",
				"byyyzSsS", // oreille
				"bbyyzsSS",
				"bbyyySSY", // favori, départ de la moustache
				"BbbyySSy",
				"BBbSSSsS"}; // mâchoire
		String[] front = {
				"yYyyyyYy", // cheveux (sous le bandeau)
				"SzSSSSzS", // rides du front
				"zbbzzbbz", // gros sourcils froncés
				"SiEssEiS", // yeux
				"sSSzzSSs", // nez, joues creusées
				"zYYYYYYz", // moustache
				"YzsMMszY", // bouche serrée, bouts de la moustache (départ des tresses)
				"SsSyySsS"}; // début de la barbiche
		String[] back = {
				"yYyyYyyy",
				"yyYyyYyy",
				"yyyYyyyy",
				"byyyyyyb",
				"bbyyyybb",
				"bbbyybbb",
				"SBbbbbBS", // nuque
				"SSBBBBSS"};
		String[] rows = new String[8];
		for (int y = 0; y < 8; y++) rows[y] = right[y] + front[y] + new StringBuilder(right[y]).reverse() + back[y];
		m.strip(HEAD, rows);
		m.top(HEAD, "yYyyYyyy", "yyYyyyYy", "YyyyYyyy", "yyYyyyYy", "yYyyYyyy", "yyyYyyyy", "yYyyyYyy", "yyyyyyyy");
		m.bottom(HEAD, "BbbbbbbB", "bssssssb", "bszzzzsb", "bszZZzsb", "bszZZzsb", "bsszzssb", "SsSyySsS", "SSSyySSS");

		// ---- corps : côté droit | devant | côté gauche | dos ; veste croisée (deux rangées de boutons), foulard bleu au
		// col, cordon du tablier à la taille (nœud dans le dos)
		m.strip(BODY,
				"WWWw" + "WwaAAawW" + "wWWW" + "wWWWWWWw",
				"WWWw" + "WWaAAaWW" + "wWWW" + "WWWWWWWW",
				"WWWw" + "WKWaaWKW" + "wWWW" + "WWWwWWWW",
				"WWww" + "WWWwvWWW" + "wwWW" + "WWWwWWWW",
				"WWWw" + "WKWWvWKW" + "wWWW" + "WWWwWWWW",
				"WWWw" + "WWWWvWWW" + "wWWW" + "wWWwWWWw",
				"WWww" + "WKWWvWKW" + "wwWW" + "wWWwWWWw",
				"vvvv" + "vvvvvvvv" + "vvvv" + "vvvKKvvv", // cordon du tablier, nœud dans le dos
				"WWWw" + "wWWWWWWw" + "wWWW" + "wWWvvWWw",
				"WWWw" + "wWWWWWWw" + "wWWW" + "wWWWWWWw",
				"wWWw" + "wWWWWWWw" + "wWWw" + "wwWWWWww",
				"wwww" + "wWWwWWWw" + "wwww" + "wwwwwwww");
		m.top(BODY, "WWaAAaWW", "WwAAAAwW", "WwAAAAwW", "WWaAAaWW");
		m.bottom(BODY, rep('P', 8, 4));

		// ---- bras larges : manche blanche retroussée au coude (gros rouleau), avant-bras hâlé et musclé, main
		m.fill(RARM.u(), RARM.v() + RARM.d(), 2 * (RARM.w() + RARM.d()), RARM.h(), (x, y) -> {
			int f = x / 4, fx = x % 4;
			boolean dark = f >= 2; // côté intérieur et dos à l'ombre
			if (y <= 4) {
				if (y == 0) return 'W';
				return dark ? 'w' : (fx == 3 && f == 0 ? 'w' : 'W');
			}
			if (y == 5) return dark ? 'v' : 'w';        // manche roulée
			if (y == 6) return dark ? 'K' : 'v';
			if (y == 11) return dark ? 'z' : 's';       // main
			if (y == 10) return dark ? 's' : 'S';
			if (f == 1 && fx == 1 && y >= 7 && y <= 9) return 'T'; // reflet de l'avant-bras
			if (y == 8 && f == 0 && fx == 2) return 'z'; // veine / creux du muscle
			return dark ? 's' : 'S';
		});
		m.top(RARM, rep('W', 4, 4));
		m.bottom(RARM, rep('s', 4, 4));
		m.mirror(RARM, LARM);

		// ---- jambe gauche : pantalon bordeaux, botte sombre
		m.fill(LLEG.u(), LLEG.v() + LLEG.d(), 2 * (LLEG.w() + LLEG.d()), LLEG.h(), (x, y) -> {
			int f = x / 4, fx = x % 4;
			boolean dark = f == 0 || f == 3; // côté intérieur (droit) et dos
			if (y <= 8) {
				if (f == 1 && fx == 2 && y >= 1 && y <= 7) return 'p'; // pli du pantalon
				return y == 8 ? 'p' : (dark ? 'p' : 'P');
			}
			if (y == 11) return 'x';
			return dark ? 'x' : 'X';
		});
		m.top(LLEG, rep('P', 4, 4));
		m.bottom(LLEG, rep('x', 4, 4));
		// ---- jambe droite : la cuisse seulement (pantalon jusqu'au genou) ; sous le genou, rien : c'est la jambe de bois
		// (accessoire 3D)
		m.fill(RLEG.u(), RLEG.v() + RLEG.d(), 2 * (RLEG.w() + RLEG.d()), 6, (x, y) -> {
			int f = x / 4, fx = x % 4;
			boolean dark = f == 2 || f == 3;
			if (f == 1 && fx == 1 && y >= 1) return 'p';
			return y == 5 ? 'O' : (dark ? 'p' : 'P');
		});
		m.top(RLEG, rep('P', 4, 4));
		m.noise(2);
		m.write("zeff");

		// ================================================================ accessoires 3D (ZeffModel)
		MakeSkins ex = extras(67, palette);
		// bandeau de la toque : blanc, lacet gris en croix sur le devant (côté gauche du visage), ourlet
		Part band = new Part(0, 60, 8, 2, 8);
		ex.all(band, (x, y) -> y == 1 ? 'w' : 'W');
		ex.face(band, 'F', (x, y) -> {
			if (x >= 4 && x <= 6) return (x + y) % 2 == 0 ? 'k' : 'W'; // lacet en X
			return y == 1 ? 'w' : 'W';
		});
		ex.face(band, 'T', (x, y) -> 'w');
		ex.face(band, 'D', (x, y) -> 'v');
		// fût de la toque : plis verticaux, un peu plus d'ombre derrière
		Part column = new Part(34, 60, 6, 16, 6);
		ex.all(column, (x, y) -> x % 2 == 1 ? 'w' : 'W');
		ex.face(column, 'B', (x, y) -> x % 2 == 1 ? 'v' : 'w');
		ex.face(column, 'L', (x, y) -> x % 2 == 1 ? 'v' : 'w');
		ex.face(column, 'T', (x, y) -> 'W');
		ex.face(column, 'D', (x, y) -> 'w');
		// sommet bombé
		Part puff = new Part(60, 60, 7, 2, 7);
		ex.all(puff, (x, y) -> y == 1 ? 'w' : 'W');
		ex.face(puff, 'T', (x, y) -> (x == 0 || y == 0 || x == 6 || y == 6) ? 'w' : 'W');
		ex.face(puff, 'D', (x, y) -> 'v');
		// tresses de la moustache : nattes (une bosse claire, une base, un creux sombre), nœud bleu, houppe
		Part braid = new Part(90, 60, 2, 9, 2);
		ex.all(braid, (x, y) -> {
			int k = (y + (x % 2) * 2) % 3;
			return k == 0 ? 'Y' : k == 1 ? 'y' : 'b';
		});
		ex.face(braid, 'T', (x, y) -> 'y');
		ex.face(braid, 'D', (x, y) -> 'b');
		Part tie = new Part(100, 60, 2, 1, 2);
		ex.all(tie, (x, y) -> x % 2 == 0 ? 'A' : 'a');
		Part tuft = new Part(110, 60, 3, 2, 3);
		ex.all(tuft, (x, y) -> y == 1 ? (x % 2 == 0 ? 'b' : 'y') : (x % 2 == 0 ? 'Y' : 'y'));
		ex.face(tuft, 'D', (x, y) -> (x + y) % 2 == 0 ? 'b' : 'B');
		Part knot = new Part(100, 66, 2, 2, 2);
		ex.all(knot, (x, y) -> (x + y) % 2 == 0 ? 'Y' : 'y');
		// barbiche
		Part goatee = new Part(110, 66, 2, 3, 1);
		ex.all(goatee, (x, y) -> y == 2 ? 'b' : (x == 0 ? 'y' : 'Y'));
		// foulard bleu : tour de cou, nœud, pans sur la poitrine
		Part collar = new Part(0, 72, 8, 1, 4);
		ex.all(collar, (x, y) -> x % 3 == 0 ? 'a' : 'A');
		ex.face(collar, 'T', (x, y) -> 'a');
		ex.face(collar, 'D', (x, y) -> 'q');
		Part ascot = new Part(0, 78, 3, 2, 1);
		ex.all(ascot, (x, y) -> x == 1 ? 'a' : 'A');
		Part tails = new Part(10, 78, 3, 3, 1);
		ex.all(tails, (x, y) -> x == 1 ? 'q' : (y == 2 ? 'a' : 'A'));
		// tablier blanc, ourlet en bas, pli au milieu
		Part apron = new Part(60, 72, 8, 11, 1);
		ex.all(apron, (x, y) -> 'w');
		ex.face(apron, 'F', (x, y) -> {
			if (y == 10) return 'v';
			if (x == 0 || x == 7) return 'w';
			if (x == 4 && y >= 3) return 'w';
			return 'W';
		});
		ex.face(apron, 'B', (x, y) -> 'v');
		// jambe de bois : pantalon noué au genou, emboîture cerclée de fer, pilon
		Part cuff = new Part(80, 72, 4, 1, 4);
		ex.all(cuff, (x, y) -> x % 2 == 0 ? 'O' : 'p');
		ex.face(cuff, 'D', (x, y) -> 'O');
		Part socket = new Part(98, 72, 3, 2, 3);
		ex.all(socket, (x, y) -> y == 0 ? (x % 3 == 1 ? 'j' : 'I') : (x % 3 == 0 ? 'd' : 'D'));
		ex.face(socket, 'T', (x, y) -> 'd');
		ex.face(socket, 'D', (x, y) -> 'G');
		Part peg = new Part(112, 72, 2, 4, 2);
		ex.all(peg, (x, y) -> y == 3 ? 'G' : (x % 2 == 0 ? 'd' : 'D'));
		ex.face(peg, 'D', (x, y) -> 'G');
		ex.noise(2);
		ex.write("zeff_extras");

		List<Shot> shots = new ArrayList<>();
		shots.add(new Shot(apron, 'F', 4, 15, false, false));
		shots.add(new Shot(collar, 'F', 4, 8, false, false));
		shots.add(new Shot(band, 'F', 4, -1, false, false));
		shots.add(new Shot(peg, 'F', 5, 28, false, false));
		shots.add(new Shot(socket, 'F', 4, 26, false, false));
		shots.add(new Shot(band, 'B', 4, -1, false, true));
		m.preview("zeff", ex, shots);
		System.out.println("Zeff : " + OUT + "zeff.png, zeff_extras.png (aperçu : " + PREVIEW + "zeff_apercu.png)");
	}
}
