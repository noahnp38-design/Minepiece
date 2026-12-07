import java.util.ArrayList;
import java.util.List;

/**
 * Skin 64 x 64 (bras larges) et accessoires 3D 128 x 128 de Tetsu, le forgeron du village de départ (personnage
 * original du mod, pas de référence officielle). Géométrie : client/quest/ForgeronModel.java (UV repris à l'identique).
 * Réutilise MakeSkins (même dossier).
 *
 *   java tools/MakeForgeron.java        (depuis la racine du projet)
 *
 * Allure : la cinquantaine, costaud, peau hâlée par le feu ; cheveux noirs courts, épais sourcils, barbe et moustache
 * noires ; bandeau rouge noué derrière la tête ; maillot gris anthracite sans manches, bras nus, brassards de cuir ;
 * grand tablier de cuir brun à bretelles croisées dans le dos, poche à rivets de laiton ; pantalon de toile brune,
 * bottes noires ; marteau de forge à la main.
 */
public class MakeForgeron extends MakeSkins {
	MakeForgeron() {
		super(0);
	}

	public static void main(String[] args) throws Exception {
		Object[] palette = {
				// peau hâlée : reflet, base, ombre douce, ombre, ombre profonde
				'T', 0xE8B48A, 'S', 0xD49A70, 's', 0xBC8058, 'z', 0x9E6644, 'Z', 0x7A4A30,
				// yeux (blanc, iris brun sombre), sourcils, bouche
				'i', 0xF4F0EA, 'E', 0x2A1A10, 'l', 0x18100A, 'M', 0x8A4030,
				// cheveux et barbe noirs : très sombre, sombre, base, clair, reflet gris
				'X', 0x120C08, 'D', 0x22180F, 'H', 0x34261A, 'h', 0x463424, 'G', 0x6A5A4C,
				// bandeau rouge
				'R', 0xB02A20, 'r', 0x861C16,
				// maillot anthracite
				'C', 0x4A4E54, 'c', 0x383C42, 'K', 0x26282C,
				// cuir du tablier : base, ombre, couture et bretelles, rivets de laiton
				'A', 0x8A5A32, 'a', 0x6E4424, 'q', 0x4E2E18, 'Y', 0xC8A050,
				// pantalon de toile, bottes
				'P', 0x5A4636, 'p', 0x463628, 'O', 0x2E221A, 'o', 0x1E1610, 'x', 0x0E0A06,
				// marteau : manche de bois, fer
				'W', 0x8A6A44, 'w', 0x6A4E30, 'I', 0x9AA0A8, 'j', 0x6E747C, 'J', 0xC8CED4};
		MakeSkins m = new MakeSkins(53, palette);

		// ---- tête : côté droit (nuque -> visage), visage, dos ; le côté gauche est le miroir du droit
		String[] right = {
				"DDHDDHDD",
				"RRRRRRRR", // bandeau
				"rRRRRRRR",
				"XDHhsSSS",
				"XDHzSsSS", // oreille
				"XDDHDsSS", // favori
				"XXDDDDDD", // barbe le long de la mâchoire
				"XXXDDDDX"};
		String[] front = {
				"DHhHHhHD", // cheveux sous le bandeau
				"RRRRRRRR", // bandeau
				"rRRrRRRr",
				"zllSSllz", // gros sourcils
				"SiEssEiS", // yeux
				"SSszzsSS", // nez
				"DXXDDXXD", // moustache
				"XDXMMXDX"}; // barbe, bouche
		String[] back = {
				"DDHDDHDD",
				"RRRRRRRR",
				"rRRRRRRr",
				"DHhHHhHD",
				"DHHhhHHD",
				"XDHDDHDX",
				"XDDDDDDX",
				"XXDDDDXX"};
		String[] rows = new String[8];
		for (int y = 0; y < 8; y++) rows[y] = right[y] + front[y] + new StringBuilder(right[y]).reverse() + back[y];
		m.strip(HEAD, rows);
		m.top(HEAD, "DHDHHDHD", "HhHDHhHH", "DHHhHHDH", "HDhHGhHD", "DHHDHhHH", "HhHGDHhD", "DHhHHDHH", "RRRRRRRR");
		m.bottom(HEAD, "XDDDDDDX", "DzzzzzzD", "DzZZZZzD", "DzZZZZzD", "DDzZZzDD", "XDDDDDDX", "XDXDDXDX", "XXDDDDXX");

		// ---- corps : côté droit | devant | côté gauche | dos ; maillot, tablier de cuir, bretelles croisées dans le dos
		m.strip(BODY,
				"cCCC" + "CqcSScqC" + "CCCc" + "CqCCCCqC",
				"cCCC" + "CqSzzSqC" + "CCCc" + "CCqCCqCC",
				"cCCC" + "CAAAAAAC" + "CCCc" + "CCCqqCCC",
				"cCCC" + "CAaAAaAC" + "CCCc" + "CCCqqCCC",
				"cCCC" + "CAAAAAAC" + "CCCc" + "CCqCCqCC",
				"cCCC" + "CAqqqqAC" + "CCCc" + "CqCCCCqC",
				"cCCc" + "cAYAAYAc" + "cCCc" + "cCCCCCCc",
				"qqqq" + "qqAAAAqq" + "qqqq" + "qqqaaqqq", // cordon du tablier, nœud dans le dos
				"pPPP" + "PAAAAAAP" + "PPPp" + "pPPqqPPp",
				"pPPP" + "PAAaaAAP" + "PPPp" + "pPPPPPPp",
				"pPPP" + "PAAAAAAP" + "PPPp" + "pPPPPPPp",
				"ppPP" + "PaAAAAaP" + "PPpp" + "ppPPPPpp");
		m.top(BODY, "CCCCCCCC", "CqCCCCqC", "CqCCCCqC", "CCCCCCCC");
		m.bottom(BODY, rep('P', 8, 4));

		// ---- bras larges et nus : épaule, biceps, brassard de cuir à rivet, main
		m.fill(RARM.u(), RARM.v() + RARM.d(), 2 * (RARM.w() + RARM.d()), RARM.h(), (x, y) -> {
			int f = x / 4, fx = x % 4;
			boolean dark = f >= 2; // côté intérieur et dos à l'ombre
			if (y == 8) return f == 1 && fx == 1 ? 'Y' : (dark ? 'q' : 'a');
			if (y == 9) return dark ? 'q' : 'a';
			if (y == 11) return dark ? 'z' : 's';
			if (y == 4 && f == 0) return 'z'; // creux sous le biceps
			if (f == 1 && fx == 1 && y >= 1 && y <= 6) return 'T'; // reflet du bras
			return dark ? 's' : 'S';
		});
		m.top(RARM, rep('S', 4, 4));
		m.bottom(RARM, rep('s', 4, 4));
		m.mirror(RARM, LARM);

		// ---- jambes : pantalon de toile, bottes noires à revers
		m.fill(RLEG.u(), RLEG.v() + RLEG.d(), 2 * (RLEG.w() + RLEG.d()), RLEG.h(), (x, y) -> {
			int f = x / 4, fx = x % 4;
			boolean dark = f >= 2;
			if (y <= 7) return f == 1 && fx == 1 && y >= 2 ? 'P' : (dark ? 'p' : 'P');
			if (y == 8) return 'o';
			if (y == 11) return 'x';
			return dark ? 'o' : 'O';
		});
		m.top(RLEG, rep('P', 4, 4));
		m.bottom(RLEG, rep('x', 4, 4));
		m.mirror(RLEG, LLEG);
		m.noise(2);
		m.write("forgeron");

		// ================================================================ accessoires 3D (ForgeronModel)
		MakeSkins ex = extras(59, palette);
		// bandeau : rouge, liseré sombre en bas
		Part band = new Part(0, 60, 8, 2, 8);
		ex.all(band, (x, y) -> y == 1 ? 'r' : (x % 5 == 2 ? 'r' : 'R'));
		ex.face(band, 'T', (x, y) -> 'R');
		ex.face(band, 'D', (x, y) -> 'r');
		Part knot = new Part(34, 60, 2, 2, 1);
		ex.all(knot, (x, y) -> (x + y) % 2 == 0 ? 'R' : 'r');
		Part tail = new Part(42, 60, 1, 4, 1);
		ex.all(tail, (x, y) -> y == 3 ? 'r' : 'R');
		// tablier : cuir, coutures sur les bords, poche à rivets
		Part apron = new Part(0, 72, 7, 16, 1);
		ex.all(apron, (x, y) -> 'a');
		ex.face(apron, 'F', (x, y) -> {
			if (y == 0) return 'q'; // ourlet du haut
			if (x == 0 || x == 6) return 'a';
			if (y == 9 && (x == 1 || x == 5)) return 'Y'; // rivets de la poche
			if (y == 9 || (y >= 9 && y <= 12 && (x == 1 || x == 5))) return 'q'; // couture de la poche
			if (y == 15) return 'q';
			return (x + y * 3) % 7 == 0 ? 'a' : 'A';
		});
		ex.face(apron, 'B', (x, y) -> 'q');
		// marteau : manche de bois (bout plus sombre), tête de fer à faces polies
		Part handle = new Part(20, 72, 1, 1, 7);
		ex.all(handle, (x, y) -> (x + y) % 3 == 0 ? 'w' : 'W');
		Part head = new Part(40, 72, 2, 5, 2);
		ex.all(head, (x, y) -> y == 0 || y == 4 ? 'J' : (x == 0 ? 'I' : 'j'));
		ex.face(head, 'T', (x, y) -> 'J');
		ex.face(head, 'D', (x, y) -> 'J');
		ex.noise(2);
		ex.write("forgeron_extras");

		List<Shot> shots = new ArrayList<>();
		shots.add(new Shot(apron, 'F', 4, 20, false, false));
		shots.add(new Shot(band, 'B', 4, 1, false, true));
		m.preview("forgeron", ex, shots);
		System.out.println("Tetsu : " + OUT + "forgeron.png, forgeron_extras.png (aperçu : " + PREVIEW + "forgeron.png)");
	}
}
