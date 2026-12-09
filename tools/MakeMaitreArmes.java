import java.util.ArrayList;
import java.util.List;

/**
 * Skin 64 x 64 (bras larges) et accessoires 3D 128 x 128 de Kenji, le maître d'armes du dojo du village de départ
 * (personnage original du mod, pas de référence officielle). Géométrie : client/quest/MaitreArmesModel.java (UV repris à
 * l'identique). Réutilise MakeSkins (même dossier).
 *
 *   java tools/MakeMaitreArmes.java        (depuis la racine du projet)
 *
 * Allure : la soixantaine, sec et droit ; cheveux gris tirés en arrière et noués en chignon (lien blanc), sourcils
 * épais, courte barbe grise et moustache, cicatrice verticale sur l'œil gauche ; kimono d'entraînement indigo au col
 * blanc croisé, larges manches jusqu'au milieu de l'avant-bras, ceinture noire ; hakama gris anthracite plissé ;
 * chaussettes blanches et sandales de paille à bride rouge ; sabre au fourreau laqué noir (poignée tressée noir et blanc,
 * garde de fer, cordon violet) tenu de la main gauche.
 */
public class MakeMaitreArmes extends MakeSkins {
	MakeMaitreArmes() {
		super(0);
	}

	public static void main(String[] args) throws Exception {
		Object[] palette = {
				// peau : reflet, base, ombre douce, ombre, ombre profonde
				'T', 0xE6B898, 'S', 0xD6A07C, 's', 0xBE8862, 'z', 0xA06C4C, 'Z', 0x7E5238,
				// yeux (blanc, iris sombre), sourcils gris, bouche, cicatrice
				'i', 0xF2EEE8, 'E', 0x2A1C12, 'l', 0x707076, 'M', 0x8A4A3A, 'r', 0xA85E4E,
				// cheveux et barbe gris : très sombre, sombre, base, clair, reflet
				'X', 0x4A4A50, 'D', 0x6E6E76, 'H', 0x9A9AA2, 'h', 0xB8B8C0, 'G', 0xD8D8DE,
				// kimono indigo : base, ombre, fond (intérieur des manches), reflet
				'K', 0x34466E, 'k', 0x26345A, 'N', 0x1A2442, 'n', 0x45598A,
				// col blanc, chaussettes
				'W', 0xEDEBE4, 'w', 0xC9C6BC,
				// ceinture noire
				'O', 0x1C1A1E, 'o', 0x3A3640,
				// hakama anthracite : base, ombre, plis
				'P', 0x4A4A52, 'p', 0x38383F, 'x', 0x26262C,
				// sandales de paille, bride rouge
				'J', 0xC8AE6E, 'j', 0xA08850, 'R', 0x9A2A22,
				// sabre : tresse de la poignée (noir, blanc), fer de la garde, or du pommeau, laque du fourreau, cordon
				'C', 0x1E1E22, 'c', 0xE8E2D0, 'I', 0x7A746A, 'L', 0xB8A060, 'A', 0x161418, 'a', 0x343038, 'V', 0x5A2A6E};
		MakeSkins m = new MakeSkins(57, palette);

		// ---- tête : côté droit (nuque -> visage), visage, dos ; le côté gauche est le miroir du droit
		String[] right = {
				"DHHhHHhH",
				"DHhHHhHH", // cheveux tirés en arrière
				"XDHHhHHS",
				"XDHHzsSS", // oreille
				"XDDHzsSS",
				"XXDDHsSS", // favori
				"XXDDHHsS", // barbe le long de la mâchoire
				"XXXDHHHH"};
		String[] front = {
				"HhHHHHhH", // front dégagé, cheveux tirés
				"SSTSSTSS",
				"SllSSlrS", // sourcils épais ; cicatrice sur l'œil gauche
				"SiESSErS", // yeux (le gauche, balafré, à demi fermé)
				"SSszzsrS", // nez
				"sHHHHHHs", // moustache
				"DHhMMhHD", // barbe, bouche
				"XDHHHHDX"}; // barbiche
		String[] back = {
				"DHHhHHhD",
				"DHhHHhHD",
				"DHHhhHHD",
				"XDHHHHDX",
				"XDDHHDDX",
				"XDDDDDDX",
				"zsSSSSsz", // nuque dégagée (cheveux relevés en chignon)
				"zzsssszz"};
		String[] rows = new String[8];
		for (int y = 0; y < 8; y++) rows[y] = right[y] + front[y] + new StringBuilder(right[y]).reverse() + back[y];
		m.strip(HEAD, rows);
		m.top(HEAD, "DDHHHHDD", "DHHhhHHD", "HHhHHhHH", "HhHGHhHH", "HHhHGhHH", "HhHHhHhH", "HHhHHhHH", "HhHHHHhH");
		m.bottom(HEAD, "XDDDDDDX", "DzzzzzzD", "DzZZZZzD", "DzZZZZzD", "DDzZZzDD", "XDHDDHDX", "XDHHHHDX", "XXDHHDXX");

		// ---- corps : côté droit | devant | côté gauche | dos ; kimono croisé, ceinture, haut du hakama
		m.strip(BODY,
				"kKKK" + "KKWSSWKK" + "KKKk" + "KKWWWWKK", // col blanc autour du cou
				"kKKK" + "KKWsSWKK" + "KKKk" + "KKKKKKKK",
				"kKKK" + "KKKWsWKK" + "KKKk" + "KkKKKKkK",
				"kKKK" + "KKKWWKKK" + "KKKk" + "KKKKKKKK", // les deux pans se croisent
				"kKKK" + "KKKkKKKK" + "KKKk" + "KKkKKkKK", // bord du pan de dessus
				"kKKK" + "KKkKKKKK" + "KKKk" + "KKKKKKKK",
				"kKKK" + "KkKKKKnK" + "KKKk" + "kKKKKKKk",
				"OOOO" + "OOOOOOOO" + "OOOO" + "OOOOOOOO", // ceinture noire
				"OOOO" + "oOOOOOOo" + "OOOO" + "OpPPPPpO", // dosseret du hakama
				"pPPP" + "pPPPPPPp" + "PPPp" + "pPPPPPPp",
				"pPxP" + "PxPPPxPP" + "PxPp" + "PxPPPPxP", // plis du hakama
				"pPxP" + "PxPPPxPP" + "PxPp" + "PxPPPPxP");
		m.top(BODY, "KKKKKKKK", "KKWWWWKK", "KKWSSWKK", "KKKWWKKK");
		m.bottom(BODY, rep('P', 8, 4));

		// ---- bras larges : manche indigo (recouverte par la manche 3D), avant-bras nu, main
		m.fill(RARM.u(), RARM.v() + RARM.d(), 2 * (RARM.w() + RARM.d()), RARM.h(), (x, y) -> {
			int f = x / 4, fx = x % 4;
			boolean dark = f >= 2; // côté intérieur et dos à l'ombre
			if (y <= 7) return y == 7 ? 'N' : (dark ? 'k' : 'K');
			if (y == 11) return dark ? 'z' : 's';
			if (f == 1 && fx == 1) return 'T'; // reflet de l'avant-bras
			return dark ? 's' : 'S';
		});
		m.top(RARM, rep('K', 4, 4));
		m.bottom(RARM, rep('s', 4, 4));
		m.mirror(RARM, LARM);

		// ---- jambes : hakama (recouvert par le hakama 3D), chaussettes blanches, sandales de paille à bride rouge
		m.fill(RLEG.u(), RLEG.v() + RLEG.d(), 2 * (RLEG.w() + RLEG.d()), RLEG.h(), (x, y) -> {
			int f = x / 4, fx = x % 4;
			boolean dark = f >= 2;
			if (y <= 9) return (f == 1 || f == 3) && fx == 1 ? 'x' : (dark ? 'p' : 'P');
			if (y == 10) return f == 1 && (fx == 1 || fx == 2) ? 'R' : (dark ? 'w' : 'W');
			return dark ? 'j' : 'J';
		});
		m.top(RLEG, rep('P', 4, 4));
		m.bottom(RLEG, rep('J', 4, 4));
		m.mirror(RLEG, LLEG);
		m.noise(2);
		m.write("maitre_armes");

		// ================================================================ accessoires 3D (MaitreArmesModel)
		MakeSkins ex = extras(61, palette);
		// hakama : plis verticaux, ourlet sombre
		Part hakama = new Part(0, 60, 5, 10, 5);
		ex.all(hakama, (x, y) -> y == 9 ? 'x' : (x == 1 || x == 3) ? 'p' : 'P');
		ex.face(hakama, 'T', (x, y) -> 'p');
		ex.face(hakama, 'D', (x, y) -> 'x');
		// manches du kimono : un pli, revers sombre, intérieur dans l'ombre
		Part sleeve = new Part(24, 60, 5, 8, 5);
		ex.all(sleeve, (x, y) -> y == 7 ? 'k' : (x == 2 && y >= 2 && y <= 5) ? 'k' : (y == 0 && x == 1) ? 'n' : 'K');
		ex.face(sleeve, 'T', (x, y) -> 'K');
		ex.face(sleeve, 'D', (x, y) -> 'N');
		// chignon gris et son lien blanc
		Part bun = new Part(48, 60, 3, 2, 3);
		ex.all(bun, (x, y) -> (x + y) % 2 == 0 ? 'H' : 'h');
		ex.face(bun, 'T', (x, y) -> x == 1 && y == 1 ? 'G' : 'h');
		Part tie = new Part(64, 60, 3, 1, 3);
		ex.all(tie, (x, y) -> x == 1 ? 'w' : 'W');
		// poignée tressée (losanges noir et blanc), pommeau doré
		Part hilt = new Part(80, 60, 1, 1, 5);
		ex.all(hilt, (x, y) -> (x + y) % 2 == 0 ? 'C' : 'c');
		ex.face(hilt, 'F', (x, y) -> 'L');
		// garde de fer
		Part tsuba = new Part(96, 60, 3, 3, 1);
		ex.all(tsuba, (x, y) -> 'I');
		ex.face(tsuba, 'F', (x, y) -> x == 1 && y == 1 ? 'L' : 'I');
		ex.face(tsuba, 'B', (x, y) -> x == 1 && y == 1 ? 'L' : 'I');
		// fourreau laqué noir : bout ferré à l'arrière, cordon violet près de l'embouchure
		Part saya = new Part(0, 80, 1, 1, 12);
		ex.face(saya, 'R', (x, y) -> x == 0 ? 'I' : (x == 8 || x == 9) ? 'V' : 'A');
		ex.face(saya, 'L', (x, y) -> x == 11 ? 'I' : (x == 2 || x == 3) ? 'V' : 'A');
		ex.face(saya, 'T', (x, y) -> y == 0 ? 'I' : (y == 8 || y == 9) ? 'V' : 'a');
		ex.face(saya, 'D', (x, y) -> y == 11 ? 'I' : (y == 2 || y == 3) ? 'V' : 'A');
		ex.face(saya, 'F', (x, y) -> 'a');
		ex.face(saya, 'B', (x, y) -> 'I');
		ex.noise(2);
		ex.write("maitre_armes_extras");

		List<Shot> shots = new ArrayList<>();
		shots.add(new Shot(hakama, 'F', 3, 20, false, false));
		shots.add(new Shot(hakama, 'F', 8, 20, false, false));
		shots.add(new Shot(sleeve, 'F', -1, 8, false, false));
		shots.add(new Shot(sleeve, 'F', 12, 8, false, false));
		shots.add(new Shot(bun, 'B', 6, -2, false, true));
		m.preview("maitre_armes", ex, shots);
		System.out.println("Kenji : " + OUT + "maitre_armes.png, maitre_armes_extras.png (aperçu : " + PREVIEW + "maitre_armes_apercu.png)");
	}
}
