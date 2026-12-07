import java.util.ArrayList;
import java.util.List;

/**
 * Skin 64 x 64 (bras larges) et accessoires 3D 128 x 128 de Pagaya, l'artisan de Dials de Skypiea, marchand posé
 * sur une plage de chaque île céleste. Géométrie : client/quest/PagayaModel.java (UV repris à l'identique).
 * Réutilise MakeSkins (même dossier).
 *
 *   java tools/MakePagaya.java        (depuis la racine du projet)
 *
 * Allure : un Skypiéen âgé et affable ; cheveux blancs courts, grosse moustache blanche, lunettes d'artisan relevées
 * sur le front ; deux petites antennes sur le crâne ; chemise bleu ciel à motifs de vagues blancs, ceinture d'étoffe
 * crème, pantalon blanc, sandales de cuir ; petites ailes blanches dans le dos ; un Impact Dial à la main.
 */
public class MakePagaya extends MakeSkins {
	MakePagaya() {
		super(0);
	}

	public static void main(String[] args) throws Exception {
		Object[] palette = {
				// peau claire : reflet, base, ombre douce, ombre, ombre profonde
				'T', 0xF6D6B4, 'S', 0xEABF98, 's', 0xD4A47E, 'z', 0xB88862, 'Z', 0x94684A,
				// yeux, sourcils blancs, bouche
				'i', 0xF8F6F0, 'E', 0x3A2A1A, 'l', 0xF2F2F6, 'M', 0x9A5040,
				// cheveux et moustache blancs : reflet, base, ombre, ombre profonde
				'W', 0xFAFAFC, 'w', 0xE2E4EA, 'V', 0xC4C8D2, 'v', 0xA4A8B6,
				// lunettes d'artisan : sangle de cuir, verres
				'B', 0x5A3A22, 'L', 0x9AD8E8, 'J', 0xD8F4FA,
				// chemise bleu ciel, ombre, ombre profonde, motif de vagues
				'C', 0x8CC8F0, 'c', 0x6AAAD8, 'K', 0x4A88B8, 'Q', 0xF2FAFF,
				// ceinture d'étoffe crème
				'R', 0xF4EEDC, 'r', 0xD6CCB4,
				// pantalon blanc cassé
				'P', 0xF0EADC, 'p', 0xD6CCBA,
				// sandales
				'O', 0x8A5A32, 'o', 0x6A4224, 'x', 0x4A2E18,
				// Impact Dial (accessoire)
				'Y', 0xF2A23A, 'y', 0xB8701C, 'G', 0xFFE2A8,
				// plumes des ailes
				'F', 0xFFFFFF, 'f', 0xE8ECF4, 'g', 0xC6CEDC};
		MakeSkins m = new MakeSkins(71, palette);

		// ---- tête : côté droit (nuque -> visage), visage, dos ; le côté gauche est le miroir du droit
		String[] right = {
				"VWWWWwWW",
				"BBBBBBBB", // sangle des lunettes
				"VwWWwSSS",
				"VwWzSsSS", // oreille
				"VwwVSsSS",
				"vVwwwsSS", // favori blanc
				"vVwwwSSS",
				"vVVwSSSs"};
		String[] front = {
				"WWwWWwWW",
				"BLJBBLJB", // lunettes relevées sur le front
				"SllSSllS", // sourcils blancs
				"SiEssEiS",
				"SSszzsSS",
				"wWWWWWWw", // grosse moustache
				"WWwMMwWW",
				"SwSSSSwS"};
		String[] back = {
				"VWWWWWWV",
				"BBBBBBBB",
				"VWWwwWWV",
				"VWwWWwWV",
				"VwWWWWwV",
				"vVwWWwVv",
				"vVVwwVVv",
				"vvVVVVvv"};
		String[] rows = new String[8];
		for (int y = 0; y < 8; y++) rows[y] = right[y] + front[y] + new StringBuilder(right[y]).reverse() + back[y];
		m.strip(HEAD, rows);
		m.top(HEAD, "VWWwWWWV", "WwWWWwWW", "WWWwWWwW", "WwWWWWWw", "WWwWwWWW", "wWWWWwWW", "WWwWWWwW", "BBBBBBBB");
		m.bottom(HEAD, "vVVVVVVv", "VsssssSV", "VszzzzsV", "VszZZzsV", "VszzzzsV", "VwwwwwwV", "VwWWWWwV", "vVwwwwVv");

		// ---- corps : côté droit | devant | côté gauche | dos ; chemise à vagues, ceinture, pantalon
		m.strip(BODY,
				"cCCC" + "CCQSSQCC" + "CCCc" + "CCCCCCCC",
				"cCCC" + "CQCSSCQC" + "CCCc" + "CQCCCCQC",
				"cCQC" + "CCQCCQCC" + "CQCc" + "CCQCCQCC",
				"cCCC" + "CQCCCCQC" + "CCCc" + "CQCCCCQC",
				"cCQC" + "CCCQQCCC" + "CQCc" + "CCCQQCCC",
				"cCCC" + "CQCCCCQC" + "CCCc" + "CQCCCCQC",
				"cccc" + "cCCCCCCc" + "cccc" + "cCCCCCCc",
				"rrRR" + "RRRrrRRR" + "RRrr" + "RRRrrRRR", // ceinture nouée devant
				"pPPP" + "PPPrrPPP" + "PPPp" + "pPPPPPPp",
				"pPPP" + "PPPPPPPP" + "PPPp" + "pPPPPPPp",
				"pPPP" + "PPPppPPP" + "PPPp" + "pPPPPPPp",
				"ppPP" + "PPpPPpPP" + "PPpp" + "ppPPPPpp");
		m.top(BODY, "CCCCCCCC", "CCCSSCCC", "CCCCCCCC", "CCCCCCCC");
		m.bottom(BODY, rep('P', 8, 4));

		// ---- bras : manches courtes bleu ciel (vagues), avant-bras nus, mains
		m.fill(RARM.u(), RARM.v() + RARM.d(), 2 * (RARM.w() + RARM.d()), RARM.h(), (x, y) -> {
			int f = x / 4, fx = x % 4;
			boolean dark = f >= 2;
			if (y <= 3) {
				if (y == 3) return dark ? 'K' : 'c';
				return (y == 1 && fx == 2 && !dark) ? 'Q' : (dark ? 'c' : 'C');
			}
			if (y == 11) return dark ? 'z' : 's';
			if (f == 1 && fx == 1 && y >= 5 && y <= 9) return 'T';
			return dark ? 's' : 'S';
		});
		m.top(RARM, rep('C', 4, 4));
		m.bottom(RARM, rep('s', 4, 4));
		m.mirror(RARM, LARM);

		// ---- jambes : pantalon blanc, chevilles nues, sandales à lanière
		m.fill(RLEG.u(), RLEG.v() + RLEG.d(), 2 * (RLEG.w() + RLEG.d()), RLEG.h(), (x, y) -> {
			int f = x / 4, fx = x % 4;
			boolean dark = f >= 2;
			if (y <= 8) return (f == 1 && fx == 1 && y >= 2) ? 'P' : (dark ? 'p' : 'P');
			if (y == 9) return dark ? 's' : 'S';
			if (y == 10) return fx == 1 || fx == 2 ? 'O' : (dark ? 's' : 'S');
			return 'x';
		});
		m.top(RLEG, rep('P', 4, 4));
		m.bottom(RLEG, rep('x', 4, 4));
		m.mirror(RLEG, LLEG);
		m.noise(2);
		m.write("pagaya");

		// ================================================================ accessoires 3D (PagayaModel)
		MakeSkins ex = extras(73, palette);
		// antennes : tige couleur peau, petite boule au bout
		Part stalk = new Part(0, 60, 1, 3, 1);
		ex.all(stalk, (x, y) -> y == 2 ? 's' : 'S');
		Part bulb = new Part(8, 60, 2, 2, 2);
		ex.all(bulb, (x, y) -> (x + y) % 3 == 0 ? 'T' : 'S');
		ex.face(bulb, 'T', (x, y) -> 'T');
		// Impact Dial tenu à la main : coquille orange, pointe claire
		Part dial = new Part(30, 60, 2, 2, 3);
		ex.all(dial, (x, y) -> (x + y) % 2 == 0 ? 'Y' : 'y');
		ex.face(dial, 'F', (x, y) -> 'G');
		// ailes : plumes blanches en rangées, pointes ombrées
		Part wing = new Part(0, 70, 1, 7, 6);
		ex.all(wing, (x, y) -> {
			if (y >= 5) return x % 2 == 0 ? 'g' : 'f';
			return (x + y) % 3 == 0 ? 'f' : 'F';
		});
		ex.noise(2);
		ex.write("pagaya_extras");

		List<Shot> shots = new ArrayList<>();
		shots.add(new Shot(wing, 'L', 2, 9, true, false));
		shots.add(new Shot(wing, 'R', 12, 9, true, false));
		m.preview("pagaya", ex, shots);
		System.out.println("Pagaya : " + OUT + "pagaya.png, pagaya_extras.png (aperçu : " + PREVIEW + "pagaya.png)");
	}
}
