import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;

/**
 * Skins 64 x 64, accessoires 3D 128 x 128 et oeufs d'apparition des PNJ d'East Blue : Alvida, Arlong, Don Krieg,
 * Smoker, Tashigi, Makino, Baggy (voir NpcModels pour la géométrie ; les UV y sont repris à l'identique).
 * Réutilise les outils de MakeSkins (même dossier).
 *
 *   java tools/MakeNpcSkins.java        (depuis la racine du projet)
 *
 * Références visuelles : apparences des personnages dans l'anime (arc East Blue).
 */
public class MakeNpcSkins extends MakeSkins {
	static final String ITEMS = "src/client/resources/assets/minepiece/textures/item/";

	MakeNpcSkins() {
		super(0);
	}

	public static void main(String[] args) throws Exception {
		// sans argument : tous les PNJ ; sinon seulement ceux nommés (ex. « java tools/MakeNpcSkins.java makino »)
		java.util.Set<String> only = java.util.Set.of(args);
		if (only.isEmpty() || only.contains("alvida")) alvida();
		if (only.isEmpty() || only.contains("arlong")) arlong();
		if (only.isEmpty() || only.contains("krieg")) krieg();
		if (only.isEmpty() || only.contains("smoker")) smoker();
		if (only.isEmpty() || only.contains("tashigi")) tashigi();
		if (only.isEmpty() || only.contains("makino")) makino();
		if (only.isEmpty() || only.contains("buggy")) buggy();
		System.out.println("PNJ generes dans " + OUT + " (oeufs : " + ITEMS + ", apercus : " + PREVIEW + ")");
	}

	// ------------------------------------------------------------------ outils

	/** Les quatre côtés d'un cube, x de 0 à 2 (w + d) : côté droit [0, d), devant [d, d + w), gauche, dos. */
	static void wrap(MakeSkins m, Part p, Shader s) {
		m.fill(p.u(), p.v() + p.d(), 2 * (p.w() + p.d()), p.h(), s);
	}

	/** Tête : côté droit (8 lignes), visage, cheveux de dos ; le côté gauche est le miroir du droit. */
	static void head(MakeSkins m, Part p, String[] right, String[] front, String[] back) {
		String[] rows = new String[8];
		for (int y = 0; y < 8; y++) rows[y] = right[y] + front[y] + new StringBuilder(right[y]).reverse() + back[y];
		m.strip(p, rows);
	}

	/** Oeuf d'apparition 16 x 16 : fond, taches, contour plus sombre et reflet. */
	static void egg(String name, int base, int spot) throws Exception {
		String[] shape = {
				"......XXXX......",
				".....XXXXXX.....",
				"....XXXXXXXX....",
				"...XXXXXXXXXX...",
				"...XXXXXXXXXX...",
				"..XXXXXXXXXXXX..",
				"..XXXXXXXXXXXX..",
				"..XXXXXXXXXXXX..",
				".XXXXXXXXXXXXXX.",
				".XXXXXXXXXXXXXX.",
				".XXXXXXXXXXXXXX.",
				".XXXXXXXXXXXXXX.",
				"..XXXXXXXXXXXX..",
				"..XXXXXXXXXXXX..",
				"...XXXXXXXXXX...",
				".....XXXXXX....."};
		String[] spots = {
				"................",
				"................",
				"......SS........",
				".....SSS....S...",
				"............SS..",
				"..S.............",
				"..SS.....SS.....",
				".........SSS....",
				"....S.......S...",
				"...SSS......SS..",
				"....S...........",
				"........SS......",
				"..S....SSS...S..",
				"..SS.........SS.",
				"................",
				"................"};
		BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
			if (shape[y].charAt(x) != 'X') continue;
			boolean edge = x == 0 || x == 15 || y == 0 || y == 15 || shape[y].charAt(x - 1) != 'X' || shape[y].charAt(x + 1) != 'X'
					|| shape[y - 1].charAt(x) != 'X' || shape[y + 1].charAt(x) != 'X';
			int c = spots[y].charAt(x) == 'S' ? spot : base;
			if (edge) c = shade(c, 0.6F);
			else if ((x == 5 && (y == 3 || y == 4)) || (x == 4 && y == 5)) c = shade(c, 1.45F);
			else if (x + y > 20) c = shade(c, 0.85F);
			img.setRGB(x, y, 0xFF000000 | c);
		}
		ImageIO.write(img, "png", new File(ITEMS + name + "_spawn_egg.png"));
	}

	static int shade(int c, float f) {
		int r = clamp((int) (((c >> 16) & 255) * f)), g = clamp((int) (((c >> 8) & 255) * f)), b = clamp((int) ((c & 255) * f));
		return r << 16 | g << 8 | b;
	}

	static MakeSkins skin(int seed, Object... palette) {
		return new MakeSkins(seed, palette);
	}

	// ================================================================== Alvida
	static void alvida() throws Exception {
		MakeSkins m = skin(21,
				'S', 0xF0C8A0, 's', 0xD8A880, 'f', 0xD49272, 'z', 0xC89070, 'P', 0xF0A090,
				'H', 0x141018, 'h', 0x2E2436, 'W', 0xF4F4F4, 'E', 0x301818, 'K', 0x0E0A0E,
				'R', 0xD02030, 'r', 0x901020, 'w', 0xF6F0F0, 'X', 0xC82838,
				'B', 0x2848A8, 'b', 0x1C3480, 'G', 0xE6B830, 'k', 0x1A1416,
				'Q', 0xF08CB0, 'q', 0xC86A90, 'O', 0xC02030, 'o', 0x801820);
		// visage rond : cils épais, taches de rousseur, joues roses, grosse bouche rouge ; boucles noires
		head(m, HEAD,
				new String[] {"HHHHHHHH", "HHHHHHHH", "HHHHHHSS", "HHHHHSSS", "HHHHsSSP", "HHHHSSfS", "HHHSSSSs", "HHSSssss"},
				new String[] {"HHhHHhHH", "HHSSSSHH", "SKhSShKS", "SWESSEWS", "PSSzzSSP", "PfSSSSfP", "SSRRRRSS", "sSSSSSSs"},
				new String[] {"HhHHhHHh", "HHhHHHhH", "hHHHhHHH", "HHhHHhHH", "HhHHHHhH", "HHHhHHHh", "hHHHHhHH", "HHhHHHhH"});
		m.top(HEAD, "HHhHHhHH", "HhHHHHhH", "HHHhHHHH", "HhHHHhHH", "HHHHhHHh", "HhHHHHHH", "HHHhHHhH", "HHhHHHHH");
		m.bottom(HEAD, rep('s', 8, 8));
		m.strip(HAT,
				"HHhHHHHH" + "HhHHHHhH" + "HHHHHhHH" + "HhHHhHHH",
				"HhHHHHh." + "........" + ".hHHHHhH" + "HHhHHhHh",
				"HHHHhH.." + "........" + "..HhHHHH" + "hHHHHHHH",
				"HhHHH..." + "........" + "...HHHhH" + "HHhHHhHH",
				"HHHh...." + "........" + "....hHHH" + "HhHHHHhH",
				"HhH....." + "........" + ".....HhH" + "HHHhHHHh",
				"HH......" + "........" + "......HH" + "hHHHHhHH",
				"H......." + "........" + ".......H" + "H.Hh.HH.");
		// corps (caché par le buste élargi en 3D) : chemise rayée, ceinture, pantalon rose
		wrap(m, BODY, (x, y) -> y >= 10 ? (y == 10 ? 'k' : 'Q') : (y % 2 == 0 ? 'X' : 'w'));
		m.caps(BODY, 'X', 'Q');
		// bras : manches bleues, revers doré, mains
		wrap(m, RARM, (x, y) -> y >= 8 ? (y == 11 && x % 4 == 1 ? 's' : 'S') : (y == 7 ? 'G' : (x % 4 == 0 ? 'b' : 'B')));
		m.caps(RARM, 'B', 'S');
		m.mirror(RARM, LARM);
		// jambes : pantalon rose bouffant, souliers rouges
		wrap(m, RLEG, (x, y) -> y >= 10 ? (y == 11 ? 'o' : 'O') : (x % 4 == 3 ? 'q' : 'Q'));
		m.caps(RLEG, 'Q', 'o');
		m.mirror(RLEG, LLEG);
		m.noise(4);
		m.write("alvida");

		MakeSkins ex = extras(31, 'B', 0x2848A8, 'b', 0x1C3480, 'L', 0xB01828, 'l', 0x801018,
				'G', 0xE6B830, 'g', 0xA87C1C, 'Y', 0xFFE27A, 'W', 0xF6F4EE, 'w', 0xD0CCC2, 'R', 0xD02838, 'r', 0x901820,
				'E', 0xF05060, 'F', 0xF8F8F4, 'n', 0xCFCFC8, 'H', 0x141018, 'h', 0x2E2436,
				'K', 0x34343C, 'k', 0x55555F, 'i', 0x9696A2, 'T', 0x6A4A2A, 't', 0x46301A,
				'S', 0xF0C8A0, 's', 0xD8A880, 'z', 0xC09070,
				'X', 0xC82838, 'x', 0x9A1C28, 'V', 0xF6F0F0, 'v', 0xD8D0D0, 'D', 0x1A1416, 'd', 0x3A3036,
				'Q', 0xF08CB0, 'q', 0xC86A90, 'O', 0xC02030, 'o', 0x801820);
		Coat coat = new Coat(20, 13, 10, 9, 12, 5);
		ex.coat(coat, 'B', 'b', 'L', 'l', 'G', 'L');
		// chapeau
		Part brim = new Part(0, 100, 14, 1, 12), curl = new Part(52, 100, 1, 2, 10), crown = new Part(74, 100, 8, 4, 8);
		Part band = new Part(74, 88, 8, 1, 8), flower = new Part(106, 88, 3, 3, 2), feather = new Part(116, 88, 1, 5, 3);
		ex.all(brim, (x, y) -> (x + y) % 6 == 0 ? 'w' : 'W');
		ex.face(brim, 'D', (x, y) -> (x + y) % 5 == 0 ? 'n' : 'w');
		ex.all(curl, (x, y) -> y == 0 ? 'W' : 'w');
		ex.all(crown, (x, y) -> y == 3 ? 'w' : 'W');
		ex.face(crown, 'T', (x, y) -> x == 3 || x == 4 ? 'w' : 'W');
		ex.all(band, (x, y) -> x % 4 == 3 ? 'r' : 'R');
		ex.all(flower, (x, y) -> (x + y) % 2 == 0 ? 'R' : 'r');
		ex.face(flower, 'F', "rRr", "RYR", "rRr");
		ex.all(feather, (x, y) -> (x + y) % 3 == 0 ? 'n' : 'F');
		// boucles : masse arrière, touffes latérales, anglaises
		Part hairBack = new Part(30, 88, 9, 8, 2), hairSide = new Part(52, 88, 2, 7, 5), drop = new Part(66, 88, 2, 4, 2);
		Shader curly = (x, y) -> (x * 3 + y * 5) % 7 == 0 || (x * 5 + y * 3) % 11 == 0 ? 'h' : 'H';
		ex.all(hairBack, curly);
		ex.face(hairBack, 'B', (x, y) -> y == 7 && x % 2 == 1 ? '.' : curly.at(x, y));
		ex.all(hairSide, curly);
		ex.face(hairSide, 'R', (x, y) -> y == 6 && x % 2 == 0 ? '.' : curly.at(x, y));
		ex.face(hairSide, 'L', (x, y) -> y == 6 && x % 2 == 0 ? '.' : curly.at(x, y));
		ex.all(drop, (x, y) -> (x + y) % 2 == 0 ? 'h' : 'H');
		// visage : double menton (dans l'ombre de la mâchoire), lèvres
		Part chin = new Part(0, 88, 6, 2, 1), lips = new Part(20, 88, 4, 1, 1);
		ex.all(chin, (x, y) -> 'z');
		ex.face(chin, 'F', "zssssz", "zzsszz");
		ex.face(chin, 'T', (x, y) -> 's');
		ex.all(lips, (x, y) -> 'r');
		ex.face(lips, 'F', "rREr");
		ex.face(lips, 'T', (x, y) -> 'R');
		// buste rayé, poitrine, ventre, bourrelet, ceinture, boucle, hanches
		Shader stripes = (x, y) -> y % 2 == 0 ? 'X' : 'V';
		Shader stripesSide = (x, y) -> y % 2 == 0 ? 'x' : 'v';
		Part girth = new Part(0, 60, 11, 10, 6), bust = new Part(34, 60, 10, 3, 1), belly = new Part(34, 64, 9, 6, 1);
		Part roll = new Part(56, 60, 7, 4, 1), belt = new Part(72, 60, 11, 2, 6), buckle = new Part(106, 60, 2, 2, 1);
		Part hips = new Part(0, 76, 11, 3, 6);
		ex.all(girth, stripes);
		ex.face(girth, 'R', (x, y) -> x <= 1 ? stripesSide.at(x, y) : stripes.at(x, y));
		ex.face(girth, 'L', (x, y) -> x >= 4 ? stripesSide.at(x, y) : stripes.at(x, y));
		ex.face(girth, 'F', (x, y) -> x == 0 || x == 10 ? stripesSide.at(x, y) : stripes.at(x, y));
		ex.face(girth, 'T', (x, y) -> 'X');
		ex.all(bust, (x, y) -> (y + 1) % 2 == 0 ? 'X' : 'V');
		ex.face(bust, 'F', (x, y) -> x == 0 || x == 9 ? ((y + 1) % 2 == 0 ? 'x' : 'v') : ((y + 1) % 2 == 0 ? 'X' : 'V'));
		ex.face(bust, 'T', (x, y) -> 'X');
		ex.face(bust, 'D', (x, y) -> 'x');
		ex.all(belly, stripes);
		ex.face(belly, 'F', (x, y) -> x == 0 || x == 8 ? stripesSide.at(x, y) : stripes.at(x, y));
		ex.face(belly, 'D', (x, y) -> 'x');
		ex.all(roll, (x, y) -> (y + 1) % 2 == 0 ? 'X' : 'V');
		ex.face(roll, 'F', (x, y) -> x == 0 || x == 6 || y == 3 ? ((y + 1) % 2 == 0 ? 'x' : 'v') : ((y + 1) % 2 == 0 ? 'X' : 'V'));
		ex.face(roll, 'D', (x, y) -> 'x');
		ex.all(belt, (x, y) -> y == 0 && x % 3 == 1 ? 'd' : 'D');
		ex.all(buckle, (x, y) -> 'G');
		ex.face(buckle, 'F', "GY", "gG");
		ex.all(hips, (x, y) -> x % 4 == 1 ? 'q' : 'Q');
		ex.face(hips, 'T', (x, y) -> 'Q');
		Part knot = new Part(34, 72, 4, 2, 1), tail = new Part(44, 72, 2, 3, 1);
		ex.all(knot, (x, y) -> x == 1 || x == 2 ? 'r' : 'R');
		ex.all(tail, (x, y) -> y == 2 ? 'r' : 'R');
		// bras : manche bouffante, revers doré, avant-bras
		Part sleeve = new Part(68, 76, 4, 7, 4), cuff = new Part(84, 76, 4, 1, 4), forearm = new Part(100, 76, 4, 4, 4);
		ex.all(sleeve, (x, y) -> y == 6 ? 'b' : (x % 3 == 0 ? 'b' : 'B'));
		ex.face(sleeve, 'T', (x, y) -> 'B');
		ex.face(sleeve, 'D', (x, y) -> 'b');
		ex.all(cuff, (x, y) -> x % 2 == 0 ? 'G' : 'g');
		ex.face(cuff, 'T', (x, y) -> 'G');
		ex.face(cuff, 'D', (x, y) -> 'g');
		ex.all(forearm, (x, y) -> y == 3 && x % 2 == 1 ? 's' : 'S');
		ex.face(forearm, 'D', (x, y) -> 's');
		// cuisses et souliers
		Part thigh = new Part(34, 76, 4, 7, 4), shoe = new Part(50, 76, 4, 2, 5);
		ex.all(thigh, (x, y) -> y == 6 || x % 3 == 2 ? 'q' : 'Q');
		ex.face(thigh, 'T', (x, y) -> 'Q');
		ex.all(shoe, (x, y) -> y == 1 ? 'o' : 'O');
		ex.face(shoe, 'T', (x, y) -> y == 0 ? 'o' : 'O');
		ex.face(shoe, 'D', (x, y) -> 'o');
		// massue
		Part handle = new Part(0, 114, 2, 2, 12), ball = new Part(28, 114, 5, 5, 6), spike = new Part(50, 114, 1, 1, 1);
		Part grip = new Part(56, 114, 2, 2, 3);
		ex.all(handle, (x, y) -> (x + y) % 5 == 0 ? 't' : 'T');
		ex.all(ball, (x, y) -> (x + y) % 3 == 0 ? 'k' : 'K');
		ex.face(ball, 'T', (x, y) -> x == 1 && y == 1 ? 'i' : ((x + y) % 3 == 0 ? 'k' : 'K'));
		ex.face(ball, 'F', (x, y) -> x == 1 && y == 1 ? 'i' : (x == 4 || y == 4 ? 'K' : ((x + y) % 3 == 0 ? 'k' : 'K')));
		ex.all(spike, (x, y) -> 'i');
		ex.all(grip, (x, y) -> (x + y) % 2 == 0 ? 't' : 'T');
		ex.noise(4);
		ex.write("alvida_extras");
		List<Shot> shots = new ArrayList<>();
		coatShots(shots, coat);
		for (boolean back : new boolean[] {false, true}) {
			shots.add(new Shot(brim, back ? 'B' : 'F', 1, -2, false, back));
			shots.add(new Shot(crown, back ? 'B' : 'F', 4, -6, false, back));
			shots.add(new Shot(girth, back ? 'B' : 'F', 2, 9, false, back));
		}
		shots.add(new Shot(band, 'F', 4, -3, false, false));
		shots.add(new Shot(flower, 'F', 10, -5, false, false));
		shots.add(new Shot(bust, 'F', 3, 8, false, false));
		shots.add(new Shot(belly, 'F', 3, 12, false, false));
		shots.add(new Shot(roll, 'F', 4, 13, false, false));
		shots.add(new Shot(belt, 'F', 2, 17, false, false));
		shots.add(new Shot(knot, 'F', 6, 8, false, false));
		shots.add(new Shot(chin, 'F', 5, 7, false, false));
		shots.add(new Shot(lips, 'F', 6, 6, false, false));
		m.preview("alvida", ex, shots);
		// oeuf d'apparition dessiné à la main (48 x 48) : textures/item/alvida_spawn_egg.png, ne pas régénérer
	}

	// ================================================================== Arlong
	/** Motif de la chemise hawaïenne : taches noires déchiquetées sur fond jaune (tuile 6 x 6). */
	static final String[] SHIRT = {"YKKYYY", "KKYYYK", "YKYYKK", "YYYKKY", "YYKKYY", "KYYYyK"};

	static char shirt(int x, int y) {
		return SHIRT[Math.floorMod(y, 6)].charAt(Math.floorMod(x, 6));
	}

	static void arlong() throws Exception {
		MakeSkins m = skin(22,
				'S', 0xA2A2DC, 's', 0x8282C0, 'z', 0x5A5A9E, 'l', 0xBCBCEA,
				'H', 0x16161E, 'h', 0x2C2C3C,
				'W', 0xF0F0C8, 'E', 0x1A1010, 'R', 0xC02828, 'r', 0x8A1818,
				'Y', 0xF2C830, 'y', 0xC89A20, 'K', 0x1A1E2A,
				'V', 0x7E62B0, 'v', 0x5E4690, 'G', 0x3E5A2A, 'g', 0x2C4220, 'B', 0x5A3E24);
		// visage : yeux étroits et cernés (le nez, le sourire, le bonnet et la crinière sont en 3D) ; branchies rouges au cou
		head(m, HEAD,
				new String[] {"HHHHHHHH", "HHHHHHHH", "HHHHHHSS", "HHHHHSSS", "HHHHrSSS", "HHHrSrSS", "HHrSrSSS", "HHSrSSSs"},
				new String[] {"HHHHHHHH", "HHHHHHHH", "SzzSSzzS", "zWEzzEWz", "SszSSzsS", "SSSSSSSS", "SSsSSsSS", "SSSzzSSS"},
				new String[] {"HHHHHHHH", "HhHHHHhH", "HHHHHHHH", "HHhHHhHH", "HHHHHHHH", "HhHHHHhH", "HHHHHHHH", "HHhHHhHH"});
		m.top(HEAD, rep('H', 8, 8));
		m.bottom(HEAD, rep('s', 8, 8));
		m.strip(HAT,
				"........" + "........" + "........" + "........",
				"........" + "........" + "........" + "........",
				"HHH....." + "........" + ".....HHH" + "HHHHHHHH",
				"HHHH...." + "........" + "....HHHH" + "HhHHHHhH",
				"HHHh...." + "........" + "....hHHH" + "HHHHHHHH",
				"HHH....." + "........" + ".....HHH" + "HHhHHhHH",
				"HH......" + "........" + "......HH" + "HHHHHHHH",
				"H......." + "........" + ".......H" + "H.HH.HH.");
		// corps : torse nu (pectoraux, abdominaux), tatouage soleil des Arlong Pirates à gauche, ceinture violette, pantacourt
		m.strip(BODY,
				"SSSS" + "SSSSSSSS" + "SSSS" + "SSSSSSSS",
				"SSSS" + "SSSSSRSR" + "SSSS" + "SSSsSSSS",
				"SSSS" + "SSsSRRRS" + "SSSS" + "SSSSSSSS",
				"sSSS" + "sssSRRRR" + "SSSs" + "SSSSsSSS",
				"SSSS" + "SSSzsRsS" + "SSSS" + "SSsSSSSS",
				"SSSs" + "SSzSSzSS" + "sSSS" + "SSSSSSSS",
				"SSSS" + "SlSzzSlS" + "SSSS" + "SSSSSSSS",
				"SSsS" + "SSzSSzSS" + "SsSS" + "SSSSSSSS",
				"SSSS" + "SlSzzSlS" + "SSSS" + "SSSSSSSS",
				"VVVV" + "VVVVVVVV" + "VVVV" + "VVVVVVVV",
				"GGGG" + "GGGGGGGG" + "GGGG" + "GGGGGGGG",
				"GgGG" + "GGgGGgGG" + "GGgG" + "GgGGGGgG");
		m.caps(BODY, 'S', 'G');
		// chemise hawaïenne (couche externe) : ouverte devant, motif déchiqueté
		wrap(m, JACKET, (x, y) -> {
			if (y >= 9) return '.';
			if (x >= 4 && x < 12) {
				int fx = x - 4;
				if (fx >= 2 && fx <= 5) return '.';
			}
			return shirt(x, y);
		});
		m.top(JACKET, "YKYYKYYK", "KYYKYYKY", "YK....YK", "KY....YY");
		// bras musclés lavande, haut couvert par la manche ; jointures plus sombres
		wrap(m, RARM, (x, y) -> {
			if (y <= 2) return shirt(x, y);
			if (y == 11) return x % 4 == 1 || x % 4 == 2 ? 'z' : 's';
			if (y == 6 && x % 4 == 0) return 's';
			if (y == 9 && x % 4 == 3) return 's';
			return 'S';
		});
		m.caps(RARM, 'Y', 's');
		m.mirror(RARM, LARM);
		// tatouage tribal rouge sur l'avant-bras gauche (devant et côté extérieur)
		int[] lf = rect(LARM, 'F'), lo = rect(LARM, 'L');
		m.paint(lf[0], lf[1] + 4, ".RR.", "R..R", ".RRr", "..R.", ".R..", "RR..");
		m.paint(lo[0], lo[1] + 4, "RR..", "..R.", ".RRR", "R...", ".RR.", "..R.");
		// jambes : pantacourt vert sous le genou, mollets, pieds (sandales : semelles en 3D, lanière ici)
		wrap(m, RLEG, (x, y) -> {
			if (y <= 6) return x % 4 == 0 ? 'g' : 'G';
			if (y == 10) return 'B';
			if (y == 11) return x >= 4 && x < 8 && x % 2 == 0 ? 'z' : 'S';
			return y == 8 && x % 4 == 2 ? 's' : 'S';
		});
		m.caps(RLEG, 'G', 'S');
		wrap(m, RPANTS, (x, y) -> y <= 5 ? (x % 4 == 0 ? 'g' : 'G') : (y == 6 ? (x % 2 == 0 ? 'g' : '.') : '.'));
		m.mirror(RLEG, LLEG);
		m.mirror(RPANTS, LPANTS);
		m.noise(4);
		m.write("arlong");

		MakeSkins ex = extras(32, 'S', 0xA2A2DC, 's', 0x8282C0, 'z', 0x5A5A9E, 'l', 0xBCBCEA,
				'F', 0xB0B4D6, 'f', 0x8C90B4, 'T', 0xF8F8F2, 'R', 0xC02838, 'm', 0x3A1018,
				'H', 0x16161E, 'h', 0x2E2E40, 'C', 0x6A4A30, 'c', 0x4A3220, 'W', 0xEEE6CC, 'w', 0xCFC6A6, 'K', 0x1A1E2A,
				'Y', 0xF2C830, 'y', 0xC89A20, 'V', 0x7E62B0, 'v', 0x5E4690,
				'G', 0xE6B830, 'g', 0xA87C1C, 'P', 0xE8D890, 'p', 0xC2B060, 'B', 0x5A3E24, 'b', 0x3A2614);
		// nez (toutes les colonnes partagent cette zone), dents de la scie, arête du front
		ex.fill(0, 60, 16, 5, (x, y) -> y == 0 ? 'l' : (y >= 4 ? 's' : 'S'));
		ex.fill(0, 66, 4, 2, (x, y) -> y == 0 ? 'l' : 'S');
		ex.fill(6, 66, 4, 4, (x, y) -> x == 1 ? 'l' : 'S');
		// aileron
		ex.fill(20, 60, 8, 13, (x, y) -> y == 0 || x % 4 == 0 ? 'f' : 'F');
		// bonnet marron à coutures, bandeau de fourrure crème avec un bouton sur le côté
		Part cap = new Part(30, 60, 8, 2, 8), band = new Part(64, 60, 8, 1, 8);
		ex.all(cap, (x, y) -> (x + y) % 5 == 0 ? 'c' : 'C');
		ex.face(cap, 'T', (x, y) -> x == 3 || x == 4 || y == 3 || y == 4 ? 'c' : 'C');
		ex.all(band, (x, y) -> (x + 2 * y) % 3 == 0 ? 'w' : 'W');
		ex.face(band, 'R', (x, y) -> x == 4 ? 'K' : ((x + y) % 3 == 0 ? 'w' : 'W'));
		ex.face(band, 'L', (x, y) -> x == 3 ? 'K' : ((x + y) % 3 == 0 ? 'w' : 'W'));
		// sourire de requin : lèvres, gencives rouges, dents triangulaires (demi-échelle)
		Part grin = new Part(0, 74, 16, 5, 1);
		String[] grinFront = {
				"mm............mm",
				".mTTTTTTTTTTTTm.",
				".mRTTRTTRTTRTTm.",
				".mTRRTRRTRRTRRm.",
				"..mTTTTTTTTTTm.."};
		ex.face(grin, 'F', grinFront);
		ex.face(grin, 'B', (x, y) -> grinFront[y].charAt(15 - x) == '.' ? '.' : 'm');
		ex.face(grin, 'T', (x, y) -> grinFront[0].charAt(x) == '.' ? '.' : 'm');
		ex.face(grin, 'D', (x, y) -> grinFront[4].charAt(x) == '.' ? '.' : 'm');
		ex.face(grin, 'R', (x, y) -> '.');
		ex.face(grin, 'L', (x, y) -> '.');
		// crinière noire en mèches
		Shader hair = (x, y) -> (x * 3 + y) % 4 == 0 ? 'h' : 'H';
		ex.all(new Part(36, 72, 10, 9, 3), hair);
		ex.all(new Part(64, 72, 2, 6, 2), (x, y) -> y >= 4 ? 'h' : 'H');
		ex.all(new Part(74, 72, 2, 7, 4), hair);
		// chemise : col, pans, dos, manches (intérieur plus sombre)
		Shader cloth = (x, y) -> shirt(x, y);
		for (Part p : new Part[] {new Part(88, 72, 3, 5, 1), new Part(96, 72, 3, 9, 1), new Part(106, 72, 9, 10, 1)}) {
			ex.all(p, cloth);
		}
		Part sleeve = new Part(0, 84, 5, 5, 5);
		ex.all(sleeve, cloth);
		ex.face(sleeve, 'D', (x, y) -> 'y');
		// ceinture violette, nœud et pan
		ex.all(new Part(22, 84, 8, 2, 4), (x, y) -> x % 3 == 1 ? 'v' : 'V');
		ex.all(new Part(48, 84, 2, 2, 1), (x, y) -> (x + y) % 2 == 0 ? 'v' : 'V');
		ex.all(new Part(56, 84, 2, 10, 1), (x, y) -> y == 9 ? 'v' : (y % 3 == 2 ? 'v' : 'V'));
		// bracelet d'or, chevillères et franges de paille, semelles
		ex.all(new Part(64, 84, 4, 1, 4), (x, y) -> x % 2 == 0 ? 'G' : 'g');
		ex.all(new Part(82, 84, 4, 1, 4), (x, y) -> x % 2 == 0 ? 'G' : 'g');
		Part fringe = new Part(100, 84, 4, 2, 4);
		for (char f : "RFLB".toCharArray()) ex.face(fringe, f, (x, y) -> y == 0 ? 'P' : (x % 2 == 0 ? 'p' : '.'));
		ex.face(fringe, 'T', (x, y) -> '.');
		ex.face(fringe, 'D', (x, y) -> '.');
		ex.all(new Part(0, 96, 4, 1, 5), (x, y) -> 'B');
		ex.face(new Part(0, 96, 4, 1, 5), 'T', (x, y) -> y == 1 ? 'b' : 'B');
		// muscles, pectoraux (tatouage soleil sur le gauche)
		ex.muscles(20, 96);
		Part pecR = new Part(46, 96, 4, 3, 1), pecL = new Part(58, 96, 4, 3, 1);
		ex.all(pecR, (x, y) -> y == 2 ? 's' : 'S');
		ex.face(pecR, 'F', "SSSS", "SSSs", "ssss");
		ex.all(pecL, (x, y) -> y == 2 ? 's' : 'S');
		ex.face(pecL, 'F', "SRSR", "RRRS", "sRRs");
		ex.noise(4);
		ex.write("arlong_extras");
		List<Shot> shots = new ArrayList<>();
		shots.add(new Shot(band, 'F', 4, -1, false, false));
		shots.add(new Shot(cap, 'F', 4, -2, false, false));
		shots.add(new Shot(new Part(36, 72, 10, 9, 3), 'B', 3, 1, false, true));
		shots.add(new Shot(new Part(74, 72, 2, 7, 4), 'F', 2, 1, true, false));
		shots.add(new Shot(new Part(74, 72, 2, 7, 4), 'F', 12, 1, true, false));
		shots.add(new Shot(new Part(106, 72, 9, 10, 1), 'B', 3, 8, false, true));
		shots.add(new Shot(new Part(22, 84, 8, 2, 4), 'F', 4, 16, false, false));
		shots.add(new Shot(new Part(56, 84, 2, 10, 1), 'F', 10, 17, false, false));
		shots.add(new Shot(sleeve, 'F', -1, 7, false, false));
		shots.add(new Shot(sleeve, 'F', 12, 7, false, false));
		shots.add(new Shot(pecR, 'F', 4, 8, false, false));
		shots.add(new Shot(pecL, 'F', 8, 8, false, false));
		m.preview("arlong", ex, shots);
		// gros plan du visage : sourire et aileron à double résolution
		int cell = 16;
		BufferedImage img = new BufferedImage(18 * cell, 22 * cell, BufferedImage.TYPE_INT_ARGB);
		java.awt.Graphics2D g = img.createGraphics();
		g.setColor(new java.awt.Color(0x30, 0x33, 0x3A));
		g.fillRect(0, 0, img.getWidth(), img.getHeight());
		int[] hf = rect(HEAD, 'F');
		for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) {
			g.setColor(new java.awt.Color(m.px[(hf[1] + y) * 64 + hf[0] + x], true));
			g.fillRect((1 + 2 * x) * cell, (5 + 2 * y) * cell, 2 * cell, 2 * cell);
		}
		int[] bf = rect(band, 'F'), cf = rect(cap, 'F'), gf = rect(grin, 'F');
		for (int y = 0; y < 2; y++) for (int x = 0; x < 8; x++) {
			g.setColor(new java.awt.Color(ex.px[(cf[1] + y) * 128 + cf[0] + x], true));
			g.fillRect((1 + 2 * x) * cell, (2 + 2 * y) * cell, 2 * cell, 2 * cell);
			if (y == 0) {
				g.setColor(new java.awt.Color(ex.px[bf[1] * 128 + bf[0] + x], true));
				g.fillRect((1 + 2 * x) * cell, 6 * cell, 2 * cell, 3 * cell);
			}
		}
		for (int y = 0; y < 5; y++) for (int x = 0; x < 16; x++) {
			int c = ex.px[(gf[1] + y) * 128 + gf[0] + x];
			if ((c >>> 24) == 0) continue;
			g.setColor(new java.awt.Color(c, true));
			g.fillRect((1 + x) * cell, (15 + y) * cell, cell, cell);
		}
		g.setColor(new java.awt.Color(0xA2A2DC));
		g.fillRect(7 * cell + cell / 2, 11 * cell, 3 * cell, 6 * cell);
		g.dispose();
		ImageIO.write(img, "png", new File(PREVIEW + "arlong_visage_apercu.png"));
		// oeuf d'apparition dessiné à la main (48 x 48) : textures/item/arlong_spawn_egg.png, ne pas régénérer
	}

	// ================================================================== Don Krieg
	/*
	 * Don Krieg (arc Baratie) : cheveux courts gris violacé, bandage blanc autour du front (en relief sur la seconde
	 * couche, noeud derrière), favoris, sourcils épais froncés, yeux plissés, rides, dents serrées, mâchoire carrée.
	 * Armure d'or poli (3D) : plastron à deux plaques pectorales, arête centrale, bande ventrale, rivets, reflets noirs
	 * façon anime, fourrure blanche sur les flancs ; épaulières bombées à tête de mort, rebord de fourrure ; brassards
	 * à anneaux, manchette de fourrure, gants sombres. Cape noir violacé à plis profonds, boutons dorés et ourlet de
	 * fourrure. Pantalon mauve clair, chaussures noires. Lumière venant d'en haut, côté droit du personnage.
	 */
	static void krieg() throws Exception {
		MakeSkins m = skin(23,
				// cheveux gris violacé : reflet, base, ombre, ombre profonde
				'h', 0xA8A4C2, 'H', 0x8A86A6, 'd', 0x5E5A7A, 'x', 0x3E3A54,
				// bandage
				'W', 0xF4F2EC, 'w', 0xD2CEC6, 'v', 0xA8A49C,
				// peau : reflet, base, ombre douce, ombre, ombre profonde
				'T', 0xE4B486, 'S', 0xCC9468, 's', 0xAE7850, 'z', 0x8A5A38, 'Z', 0x5E3A22,
				// yeux, sourcils, bouche, dents
				'E', 0x1A1410, 'e', 0xE6E0D4, 'k', 0x3A3448, 'm', 0x2A1410, 't', 0xF0ECE0,
				// sous-vêtement sombre, pantalon mauve, chaussures, gants
				'D', 0x2A2430, 'u', 0x3E3446, 'Q', 0xDCC0E2, 'P', 0xC6A2CC, 'p', 0xA884B0, 'q', 0x8E6A98,
				'B', 0x2A2A30, 'b', 0x4A4A54, 'n', 0x16161A, 'L', 0x3A3628, 'l', 0x52503C,
				// or (sous les pièces 3D)
				'Y', 0xFFF4B0, 'G', 0xF2CC3A, 'A', 0xD8A422, 'a', 0xA87414, 'o', 0x6E4A10, 'K', 0x1E1A14, 'r', 0x8A6A2A);

		// ---- tête : côté droit (nuque -> visage), visage, dos ; le côté gauche est le miroir du droit
		head(m, HEAD,
				new String[] {
						"dHhHHhHH",
						"WWwWWWwW",
						"wvWWwWvW",
						"dHhHHsdd", // favori
						"dHdHzSdd", // oreille
						"xdHdzsdd",
						"xddszsSd",
						"xxdzZzsZ"},
				new String[] {
						"HhHHhHdH",
						"WwWWWvWW", // bandage
						"WWvWwWWv",
						"dkkzzkkd", // sourcils épais froncés, ride du lion
						"deETsEed", // yeux plissés
						"dzsTzszd", // rides, nez
						"dszZZzsd", // bouche fermée, pli dur
						"ZzsSSszZ"}, // mâchoire carrée
				new String[] {
						"HhHHhHHh",
						"WWwvvwWW", // noeud du bandage
						"wWvWWvWw",
						"dHhHHhHd",
						"dHHhHHhd",
						"xdHdHdHx",
						"xddddddx",
						"zsszzssz"});
		m.top(HEAD, "HhHHdHhH", "HHhHHHHd", "dHHhHdHH", "HhHHHHhH", "HHdHhHHH", "hHHHHdHh", "HHhHHHHH", "HdHHhHHd");
		m.bottom(HEAD, rep('s', 8, 8));
		// seconde couche : épaisseur du bandage tout autour de la tête
		head(m, HAT,
				new String[] {"........", "WWwWWWwW", "wvWWwWvW", "........", "........", "........", "........", "........"},
				new String[] {"........", "WwWWWvWW", "WWvWwWWv", "........", "........", "........", "........", "........"},
				new String[] {"........", "WWwvvwWW", "wWvWWvWw", "........", "........", "........", "........", "........"});

		// ---- corps (sous le plastron 3D) : sous-vêtement sombre, haut du pantalon
		wrap(m, BODY, (x, y) -> y == 11 ? (x % 6 == 0 ? 'p' : 'P') : (x % 5 == 2 ? 'u' : 'D'));
		m.caps(BODY, 'D', 'P');
		// ---- bras : or sous l'épaulière, manche sombre, gant (sous le brassard 3D)
		wrap(m, RARM, (x, y) -> {
			int f = x / 4, fx = x % 4;
			boolean dark = f >= 2;
			if (y <= 3) return dark ? 'a' : (fx == 1 ? 'G' : 'A');
			if (y <= 6) return !dark && fx == 1 ? 'u' : 'D';
			if (y == 10 && f == 1) return fx % 2 == 0 ? 'l' : 'L'; // jointures
			return dark ? 'L' : (fx == 1 ? 'l' : 'L');
		});
		m.caps(RARM, 'A', 'L');
		m.mirror(RARM, LARM);
		// ---- jambes : pantalon mauve (pli, reflet), chaussures noires
		wrap(m, RLEG, (x, y) -> {
			int f = x / 4, fx = x % 4;
			boolean dark = f >= 2;
			if (y == 11) return 'n';
			if (y == 10) return f == 1 && (fx == 1 || fx == 2) ? 'b' : 'B';
			if (y == 9) return 'q'; // ourlet
			if (f == 1 && fx == 1) return 'Q'; // pli repassé
			if (f == 1 && y == 4 && fx == 2) return 'q'; // genou
			if (f == 1 && fx == 3 || f == 0 && fx == 0) return 'p';
			return dark ? 'p' : 'P';
		});
		m.caps(RLEG, 'P', 'n');
		m.mirror(RLEG, LLEG);
		m.noise(2);
		m.write("krieg");

		// ================================================================ accessoires 3D (géométrie inchangée)
		MakeSkins ex = extras(33,
				// cape noir violacé : reflet de pli, base, pli, doublure, doublure sombre
				'V', 0x4E3C5C, 'C', 0x3A2A44, 'c', 0x2A1E34, 'L', 0x241A2C, 'l', 0x160E1C,
				// fourrure blanche
				'W', 0xF4F2EC, 'w', 0xD2CEC6, 'v', 0xA8A49C,
				// or : reflet presque blanc, or lumineux, or classique, or foncé, bronze des creux, reflet noir, rivet
				'Y', 0xFFF4B0, 'G', 0xF2CC3A, 'A', 0xD8A422, 'a', 0xA87414, 'o', 0x6E4A10, 'K', 0x1E1A14, 'r', 0x7A5A1C,
				// os et crâne, gants, arme
				'S', 0xEEEAE0, 's', 0xB8B2A4, 't', 0x8A8478, 'g', 0x3A3628, 'k', 0x3A3A44, 'e', 0xD8DCE2, 'n', 0x9AA0AA);
		Coat coat = new Coat(20, 12, 10, 10, 14, 7);
		int w = coat.w();
		// pans de la cape : plis verticaux (reflet à gauche du creux), plis plus profonds en bas, fourrure en bas
		int[] folds = {3, 7, 12, 16};
		Shader capeOut = (x, y) -> {
			if (x == 0 || x == w - 1) return 'c';
			for (int f : folds) {
				if (x == f) return 'c';
				if (x == f - 1) return 'V';
			}
			return 'C';
		};
		ex.face(coat.upperP(), 'B', (x, y) -> y == 0 ? 'V' : capeOut.at(x, y));
		ex.face(coat.lowerP(), 'B', (x, y) -> {
			if (y == coat.lower() - 1) return x % 3 == 1 ? 'w' : 'W';
			if (y == coat.lower() - 2) return x % 4 == 1 ? 'c' : (x % 3 == 0 ? 'w' : 'W');
			for (int f : folds) if (x == f + 1 && y >= 3) return 'l'; // creux profonds
			return capeOut.at(x, y);
		});
		Shader lining = (x, y) -> x == 0 || x == w - 1 ? 'c' : (x % 4 == 1 ? 'l' : 'L');
		ex.face(coat.upperP(), 'F', lining);
		ex.face(coat.lowerP(), 'F', (x, y) -> y >= coat.lower() - 2 ? (x % 3 == 1 ? 'w' : 'W') : lining.at(x, y));
		for (Part p : new Part[] {coat.upperP(), coat.lowerP()}) {
			ex.face(p, 'R', (x, y) -> 'c');
			ex.face(p, 'L', (x, y) -> 'c');
			ex.face(p, 'T', (x, y) -> 'C');
			ex.face(p, 'D', (x, y) -> 'W');
		}
		ex.all(coat.hem(), (x, y) -> x % 3 == 1 ? 'w' : (x % 5 == 3 ? 'v' : 'W'));
		// rabats (devant de la cape sur les épaules) : bord avant à boutons dorés, fourrure en bas, doublure
		Part wr = coat.wingR(), wl = coat.wingL();
		int wing = coat.wing();
		ex.face(wr, 'R', (x, y) -> y == wing - 1 ? 'W' : (x == 3 ? (y % 3 == 1 ? 'G' : 'V') : (x == 1 ? 'c' : 'C')));
		ex.face(wl, 'L', (x, y) -> y == wing - 1 ? 'W' : (x == 0 ? (y % 3 == 1 ? 'G' : 'V') : (x == 2 ? 'c' : 'C')));
		ex.face(wr, 'L', (x, y) -> 'L');
		ex.face(wl, 'R', (x, y) -> 'L');
		for (Part p : new Part[] {wr, wl}) {
			ex.face(p, 'F', (x, y) -> y == wing - 1 ? 'W' : (y % 3 == 1 ? 'G' : 'c'));
			ex.face(p, 'B', (x, y) -> 'C');
			ex.face(p, 'T', (x, y) -> 'C');
			ex.face(p, 'D', (x, y) -> 'W');
		}
		// col montant : extérieur à plis, liseré clair en haut, intérieur doublé
		ex.face(coat.collar(), 'B', (x, y) -> y == 0 ? 'V' : (x % 3 == 1 && y > 1 ? 'c' : 'C'));
		ex.face(coat.collar(), 'F', (x, y) -> y == 0 ? 'V' : (y == coat.ch() - 1 ? 'l' : 'L'));
		for (char f : "RLTD".toCharArray()) ex.face(coat.collar(), f, (x, y) -> 'C');
		for (Part p : new Part[] {coat.collarR(), coat.collarL()}) {
			ex.face(p, 'B', (x, y) -> y == 0 ? 'V' : 'C');
			ex.face(p, 'F', (x, y) -> y == 0 ? 'V' : 'L');
			for (char f : "RLTD".toCharArray()) ex.face(p, f, (x, y) -> 'C');
		}
		// épaulettes de la cape : laissées transparentes (Krieg n'en porte pas, ses épaulières les recouvrent)

		// ---- épaulières bombées : dôme poli, rivets sur le rebord, tête de mort à l'extérieur, fourrure en bas
		Part pauldron = new Part(0, 60, 7, 5, 7);
		ex.face(pauldron, 'T',
				"aAArAAa",
				"AYGGAKa",
				"rYGGAKr",
				"AGGAaKa",
				"rGGAaKr",
				"AGAAaKa",
				"aAArAAa");
		ex.face(pauldron, 'R', // extérieur (le miroir du modèle la met aussi à l'extérieur du bras gauche)
				"SGSSSGS",
				"aSKSKSa",
				"YAsSsAa",
				"ASAsASA",
				"WwWWwWv");
		String[] plate = {"G", "Y", "G", "A", "K", "A", "a"};
		for (char f : "FLB".toCharArray()) ex.face(pauldron, f, (x, y) -> {
			if (y == 4) return x % 3 == 2 ? 'w' : 'W';
			if (y == 0) return x % 2 == 1 ? 'r' : 'a';
			if (y == 2 && (x == 0 || x == 6)) return 'r';
			char c = plate[x].charAt(0);
			return f == 'L' ? (c == 'Y' ? 'A' : (c == 'G' ? 'a' : (c == 'A' ? 'o' : c))) : c;
		});
		ex.face(pauldron, 'D', (x, y) -> (x + y) % 3 == 0 ? 'v' : 'w');

		// ---- plastron : deux plaques pectorales, arête centrale, bande ventrale, rivets, fourrure sur les flancs
		Part chest = new Part(30, 60, 9, 9, 4);
		ex.face(chest, 'F',
				"arAAoAAra", // encolure, rivets
				"YYGAYYGAK",
				"YGAKGGAKa", // reflets noirs
				"GAKaGAKaa",
				"aaooaoooo", // ombre sous les plaques
				"rAGYYGAar", // bande ventrale
				"WGYGoGAaW", // plaques du ventre, fourrure
				"WGGAoAaKW",
				"wAaaoaaaw");
		ex.face(chest, 'R', // flanc droit : col 3 côté devant
				"aAGa",
				"rGAa",
				"AGwW",
				"aAWW",
				"rAwW",
				"aAWw",
				"AGwW",
				"aAWW",
				"oawW");
		ex.face(chest, 'L', // flanc gauche (ombre) : col 0 côté devant
				"aoaa",
				"aaor",
				"Wwao",
				"WWao",
				"wWar",
				"WWao",
				"Wwao",
				"WWao",
				"wvoo");
		ex.face(chest, 'B', (x, y) -> y == 0 || y == 8 ? 'o' : (x == 4 ? 'o' : (x % 4 == 1 ? 'A' : 'a')));
		ex.face(chest, 'T', (x, y) -> y == 3 ? (x % 2 == 1 ? 'r' : 'A') : (x % 4 == 1 ? 'G' : 'A'));
		ex.face(chest, 'D', (x, y) -> 'o');
		// ---- bande de taille : sangles, rivets, fourrure en bas
		Part fauld = new Part(60, 60, 9, 3, 4);
		ex.face(fauld, 'F', "aGoYYGoAa", "rGoGGAoar", "WwWWwWWwW");
		for (char f : "RLB".toCharArray()) ex.face(fauld, f, (x, y) -> y == 2 ? (x % 3 == 1 ? 'w' : 'W') : (y == 0 ? 'A' : 'a'));
		ex.face(fauld, 'T', (x, y) -> 'a');
		ex.face(fauld, 'D', (x, y) -> 'w');
		// ---- brassards : anneaux d'or, rivets, manchette de fourrure, gant sombre
		Part gauntlet = new Part(90, 60, 5, 5, 5);
		for (char f : "RFLB".toCharArray()) ex.face(gauntlet, f, (x, y) -> {
			boolean dark = f == 'L' || f == 'B';
			if (y == 0) return x % 2 == 0 ? 'r' : 'a';
			if (y == 1) return x == 0 ? (dark ? 'G' : 'Y') : (x == 3 ? 'K' : (dark ? 'A' : 'G'));
			if (y == 2) return x == 0 ? (dark ? 'A' : 'G') : (x == 3 ? 'K' : (dark ? 'a' : 'A'));
			if (y == 3) return x % 3 == 1 ? 'w' : 'W';
			return x == 1 ? 'k' : 'g';
		});
		ex.face(gauntlet, 'T', (x, y) -> x == 0 || x == 4 || y == 0 || y == 4 ? 'a' : 'o');
		ex.face(gauntlet, 'D', (x, y) -> (x + y) % 2 == 0 ? 'g' : 'k');
		ex.noise(2);
		ex.write("krieg_extras");
		List<Shot> shots = new ArrayList<>();
		coatShots(shots, coat);
		shots.add(new Shot(chest, 'F', 4, 8, false, false));
		shots.add(new Shot(fauld, 'F', 4, 16, false, false));
		shots.add(new Shot(pauldron, 'F', -2, 6, false, false));
		shots.add(new Shot(pauldron, 'F', 11, 6, false, false));
		shots.add(new Shot(pauldron, 'B', -2, 6, false, true));
		shots.add(new Shot(pauldron, 'B', 11, 6, false, true));
		shots.add(new Shot(gauntlet, 'F', -1, 15, false, false));
		m.preview("krieg", ex, shots);
		// oeuf d'apparition dessiné à la main (32 x 32) : textures/item/krieg_spawn_egg.png, ne pas régénérer
	}

	// ================================================================== Smoker
	/*
	 * Smoker : cheveux blancs plaqués en arrière et hérissés (volume sur la seconde couche), grand front, sourcils
	 * froncés, regard dur et plissé, dents serrées sur deux cigares (3D, bague dorée, braise), barbe de quelques jours,
	 * mâchoire carrée ; torse nu musclé sous la veste blanche ouverte à liserés bleu marine, col et bas en fourrure
	 * vert sombre, sangles à boucles dorées, porte-cigares sur la poitrine, gants de cuir, manchettes en fourrure,
	 * ceinture à boucle dorée, jean bleu roulé sur des bottes lacées. Lumière venant d'en haut, côté droit.
	 */
	static void smoker() throws Exception {
		MakeSkins m = skin(24,
				// peau hâlée : reflet, base, ombre douce, ombre, ombre profonde
				'T', 0xE6B486, 'S', 0xD49C6C, 's', 0xB8834F, 'z', 0x98653E, 'Z', 0x6A4228,
				// barbe de quelques jours, yeux, sourcils, bouche
				'b', 0xA8805E, 'B', 0x7E5C40, 'W', 0xECE8DE, 'E', 0x18120E, 'k', 0x4A4C48, 'm', 0x3A1E16, 't', 0xF2EEE4,
				// cheveux blancs : reflet, base, ombre, ombre profonde, racines
				'n', 0xFFFFFF, 'H', 0xE6ECE8, 'h', 0xC4CEC9, 'd', 0x909E99, 'x', 0x6A7672,
				// veste blanche, liseré bleu marine
				'J', 0xF2F2EE, 'j', 0xD2D3CF, 'q', 0xA8AAA8, 'N', 0x233A6E,
				// fourrure vert sombre
				'F', 0x2F4A36, 'f', 0x1C3224, 'l', 0x4A6A50,
				// sangles, boucles dorées, ceinture
				'a', 0xC6C6BE, 'G', 0xD8AA3C, 'g', 0xA07A22, 'L', 0x6A4426, 'o', 0x4A2C16,
				// jean
				'D', 0x2A3C6C, 'e', 0x1C2A50, 'c', 0x3E548A,
				// gants
				'P', 0x5A3A26, 'p', 0x3A2416, 'r', 0x7A5236,
				// bottes lacées
				'u', 0x6E5038, 'U', 0x4A3424, 'i', 0x8E6C4C, 'v', 0x2A1C12, 'y', 0x24201C);

		// ---- tête : côté droit (nuque -> visage), visage, dos ; le côté gauche est le miroir du droit
		head(m, HEAD,
				new String[] {
						"dHHnHHHH",
						"dHhHHnHH",
						"ddHhHHhd",
						"ddHhzSSs",
						"dhHdZsSs", // oreille
						"ddhdzbSs",
						"xdddsbBb", // barbe sur la mâchoire
						"xdxzZBBZ"},
				new String[] {
						"HnHHnHHH",
						"dhHSTHhd", // cheveux plaqués, golfes
						"dSTSSTSd", // grand front
						"skksskks", // sourcils épais froncés
						"sWETsEWs", // regard plissé
						"zsSTzSsz", // pommettes, nez
						"sbzmmzbs", // bouche fermée, cigares en 3D
						"ZsbBBbsZ"}, // bouc, mâchoire carrée
				new String[] {
						"HnHHHnHH",
						"hHHnHHHh",
						"HhHHhHHH",
						"dHhHHhHd",
						"dhHdHhHd",
						"ddhdhddd",
						"szdszdsz", // nuque
						"zsszzssz"});
		m.top(HEAD, "HHnHHHnH", "HnHHnHHH", "HHHnHHHn", "nHHHHnHH", "HHnHHHHn", "HnHHnHHH", "HHHnHhHH", "hHhHHhHh");
		m.bottom(HEAD, rep('z', 8, 8));
		// seconde couche : mèches hérissées vers l'arrière
		head(m, HAT,
				new String[] {"HHnHHHH.", ".HHhHHh.", "..d.H.h.", "........", "........", "........", "........", "........"},
				new String[] {".H....H.", "........", "........", "........", "........", "........", "........", "........"},
				new String[] {"HnHHHnHH", "HHhHHhHH", "hHdHHdHh", "d.hd.h.d", ".d..d...", "........", "........", "........"});
		m.top(HAT, "HHnHHHnH", "nHHHnHHH", "HHhHHHhH", "HnHHhHHn", "hHHnHHhH", "HHhHHnHH", "H.HHH.HH", ".H.n.H..");

		// ---- corps : torse nu (abdominaux) entre les pans de la veste, ceinture à boucle dorée, jean
		m.strip(BODY,
				"JJJj" + "JNTSSsNj" + "jJJq" + "jJJJJJJj",
				"JJJj" + "JNSSSsNj" + "jJJq" + "jJJJJJJj",
				"JJJj" + "JNSsssNj" + "jJJq" + "jJJjJJJj",
				"JJjj" + "JNsSSzNj" + "jjJq" + "jJJjJJJj",
				"JJJj" + "JNTSzSNj" + "jJJq" + "jJJjJJJj", // abdominaux
				"JJJj" + "JNssZsNj" + "jJJq" + "jJJjJJJj",
				"JJjj" + "JNTSzSNj" + "jjJq" + "jJJjJJJj",
				"JJJj" + "JNsSzsNj" + "jJJq" + "qjJjJjjq",
				"LLLo" + "oLLGGLLo" + "oLLL" + "oLLLLLLo", // ceinture
				"DcDe" + "DcDeDDcD" + "eDcD" + "DDcDDcDD",
				"DcDe" + "DcDeDDcD" + "eDcD" + "DDcDDcDD",
				"DDDe" + "DcDDeDcD" + "eDDD" + "DDDeDDDD");
		m.top(BODY, "JJJJJJJJ", "JJJJJJJJ", "JNSSSSNJ", "JNSSSSNJ");
		m.bottom(BODY, rep('D', 8, 4));
		// veste blanche ouverte : liserés bleu marine le long de l'ouverture, plis, sangles à boucles, bas en fourrure
		wrap(m, JACKET, (x, y) -> {
			if (y == 11) return '.';
			if (y == 10) return (x + y) % 3 == 0 ? 'f' : (x % 4 == 1 ? 'l' : 'F');
			if (x < 4) { // côté droit (éclairé), col 3 côté devant
				if (y == 9) return x == 3 ? 'G' : 'a';
				return x == 0 ? 'j' : (y == 6 && x == 2 ? 'j' : 'J');
			}
			if (x < 12) { // devant
				int fx = x - 4;
				if (fx >= 2 && fx <= 5) return '.';
				if (fx == 1 || fx == 6) return 'N';
				if (y == 9) return 'a';
				return fx == 0 ? (y == 5 ? 'j' : 'J') : 'j';
			}
			if (x < 16) { // côté gauche (ombre), col 0 côté devant
				int fx = x - 12;
				if (y == 9) return fx == 0 ? 'g' : 'a';
				return fx == 3 ? 'q' : (fx == 0 ? 'J' : 'j');
			}
			int fx = x - 16; // dos
			if (y == 9) return 'a';
			if (fx == 0 || fx == 7) return 'j';
			if ((fx == 3 || fx == 4) && y >= 2) return fx == 3 ? 'j' : 'J'; // couture
			if (y == 7 && (fx == 2 || fx == 5)) return 'q'; // pli au creux des reins
			return 'J';
		});
		m.top(JACKET, "JJJJJJJJ", "JJJJJJJJ", "JJ....JJ", "JN....NJ");
		m.bottom(JACKET, "FfFF..FF", "FFfF..fF", "FFFFFFFF", "fFFfFFFf");

		// ---- bras : manche blanche à liseré, bande bleu marine, manchette en fourrure, gants de cuir
		wrap(m, RARM, (x, y) -> {
			int f = x / 4, fx = x % 4;
			boolean dark = f >= 2;
			if (y >= 10) {
				if (y == 10) return f == 1 ? (fx % 2 == 0 ? 'r' : 'P') : (dark ? 'p' : 'P'); // jointures
				return f == 1 && fx % 2 == 1 ? 'p' : (dark ? 'p' : 'P'); // doigts
			}
			if (y == 9) return dark ? 'f' : (fx == 1 ? 'l' : 'F');
			if (y == 8) return 'N';
			if (f == 0 && fx == 2) return 'N'; // liseré extérieur
			if (y == 5 && (f == 1 || f == 2) && fx == 1) return 'q'; // pli du coude
			return dark ? 'j' : (f == 0 && fx == 0 ? 'j' : 'J');
		});
		m.top(RARM, rep('J', 4, 4));
		m.bottom(RARM, rep('p', 4, 4));
		wrap(m, RSLEEVE, (x, y) -> y == 9 ? (x % 3 == 0 ? 'l' : 'F') : (y == 10 ? (x % 2 == 0 ? 'f' : '.') : '.'));
		m.mirror(RARM, LARM);
		m.mirror(RSLEEVE, LSLEEVE);

		// ---- jambes : jean (couture extérieure, reflet), revers roulé, bottes lacées
		wrap(m, RLEG, (x, y) -> {
			int f = x / 4, fx = x % 4;
			boolean dark = f >= 2;
			if (y == 11) return 'y';
			if (y >= 8) {
				if (y == 8) return dark ? 'u' : 'i';
				if (f == 1 && (fx == 1 || fx == 2)) return (y + fx) % 2 == 0 ? 'v' : 'i'; // lacets croisés
				return dark ? 'U' : 'u';
			}
			if (y == 7) return dark ? 'D' : 'c'; // revers
			if (f == 0 && fx == 1) return 'c'; // couture extérieure
			if (f == 1 && y == 3 && fx == 1) return 'e'; // pli du genou
			if (f == 1 && fx == 2 && y < 7) return 'c';
			return f == 2 ? 'e' : 'D';
		});
		m.top(RLEG, rep('D', 4, 4));
		m.bottom(RLEG, rep('y', 4, 4));
		wrap(m, RPANTS, (x, y) -> y == 7 ? (x / 4 >= 2 ? 'D' : 'c') : '.');
		m.mirror(RLEG, LLEG);
		m.mirror(RPANTS, LPANTS);
		m.noise(2);
		m.write("smoker");

		// ================================================================ accessoires 3D (géométrie inchangée)
		MakeSkins ex = extras(34,
				'J', 0xF2F2EE, 'j', 0xD2D3CF, 'n', 0xFFFFFF, 'N', 0x233A6E,
				'F', 0x2F4A36, 'f', 0x1C3224, 'l', 0x4A6A50,
				'C', 0xA06A3A, 'c', 0x7A4C26, 'o', 0x4E2E16, 'G', 0xD8AA3C, 'O', 0xA89488, 'w', 0xE8E6DE, 'W', 0xC8C6BE,
				'K', 0x3A2A20, 'A', 0x8A929C, 'e', 0xC8CCD2, 'a', 0x5E646E, 'x', 0x2E3238, 'R', 0x9A2A2E, 'r', 0x6A1A1E,
				'T', 0xE6B486, 'S', 0xD49C6C, 's', 0xB8834F, 'z', 0x98653E);
		// col en fourrure vert sombre, ouvert devant, bord inférieur effiloché
		Part collar = new Part(0, 60, 10, 3, 6), holster = new Part(34, 60, 3, 4, 1), cigar = new Part(44, 60, 1, 1, 3);
		for (char f : "RFLB".toCharArray()) ex.face(collar, f, (x, y) -> {
			if (f == 'F' && (x >= 3 && x <= 6 || (x == 2 || x == 7) && y >= 1)) return '.';
			if (y == 2) return x % 3 == 2 ? 'F' : 'f';
			if (y == 0) return x % 3 == 1 ? 'l' : 'F';
			return (x + y) % 3 == 0 ? 'f' : 'F';
		});
		ex.face(collar, 'T', (x, y) -> (x + 2 * y) % 5 == 0 ? 'l' : 'F');
		ex.face(collar, 'D', (x, y) -> 'f');
		// porte-cigares : cigares debout tenus par deux sangles blanches
		ex.all(holster, (x, y) -> 'K');
		ex.face(holster, 'F', "CcC", "wWw", "CcC", "coc");
		ex.face(holster, 'T', "coc");
		// cigares : bout dans la bouche, bague dorée, braise
		ex.face(cigar, 'R', "cGC");
		ex.face(cigar, 'L', "CGc");
		ex.face(cigar, 'T', "c", "G", "C");
		ex.face(cigar, 'D', "o", "G", "c");
		ex.face(cigar, 'F', "O");
		ex.face(cigar, 'B', "o");
		// muscles : épaules et biceps dans la manche de la veste, pectoraux entre les revers
		Part delt = new Part(0, 100, 4, 4, 4), bicep = new Part(16, 100, 3, 3, 1), pec = new Part(26, 100, 4, 3, 1);
		for (char f : "RFLB".toCharArray()) ex.face(delt, f, (x, y) -> y == 3 ? 'j' : ((f == 'R' || f == 'L') && x == 2 ? 'N' : 'J'));
		ex.face(delt, 'T', (x, y) -> (x + y) % 3 == 0 ? 'n' : 'J');
		ex.face(delt, 'D', (x, y) -> 'j');
		ex.all(bicep, (x, y) -> y == 2 ? 'j' : 'J');
		ex.all(pec, (x, y) -> 'S');
		ex.face(pec, 'F', "JNTS", "JNSs", "jNsz");
		ex.face(pec, 'T', "JNSS");
		ex.face(pec, 'D', "jNss");
		ex.face(pec, 'R', "J", "J", "j");
		ex.noise(2);
		ex.write("smoker_extras");
		List<Shot> shots = new ArrayList<>();
		shots.add(new Shot(collar, 'F', 3, 7, false, false));
		shots.add(new Shot(collar, 'B', 3, 7, false, true));
		shots.add(new Shot(holster, 'F', 4, 10, false, false));
		shots.add(new Shot(holster, 'F', 9, 10, false, false));
		m.preview("smoker", ex, shots);
		// oeuf d'apparition dessiné à la main (32 x 32) : textures/item/smoker_spawn_egg.png, ne pas régénérer
	}

	// ================================================================== Tashigi
	/** Bras fins (skin « slim ») : 3 pixels de large, mêmes origines UV que les bras larges. */
	static final Part SRARM = new Part(40, 16, 3, 12, 4), SLARM = new Part(32, 48, 3, 12, 4);
	static final Part SRSLEEVE = new Part(40, 32, 3, 12, 4), SLSLEEVE = new Part(48, 48, 3, 12, 4);

	static void tashigi() throws Exception {
		MakeSkins m = skin(25,
				'S', 0xF6D8BC, 's', 0xE2BC9C, 'z', 0xD0A484, 'p', 0xF2A8A0,
				'H', 0x1C2244, 'h', 0x2E3A6A, 'W', 0xF6F6F6, 'E', 0x5A361C, 'K', 0x14141C, 'm', 0xC86A6A,
				'F', 0x5E9A3E, 'v', 0x46802C, 'f', 0xF07090, 'y', 0xF8D84A,
				'N', 0x26306A, 'n', 0x1A2250, 'D', 0x6E96CE, 'd', 0x4E74AA, 'e', 0xD8B060, 'B', 0x2A2018, 'w', 0xEEEEEE);
		// visage : grands yeux bruns, sourcils fins, joues roses (frange, mèches et lunettes en 3D)
		head(m, HEAD,
				new String[] {"HHHHHHHH", "HHHHHHHH", "HHHHHHHS", "HHHHHHSS", "HHHHHsSS", "HHHHHSSS", "HHHHHHSS", "HHHHHHHs"},
				new String[] {"HHHHHHHH", "HhHHHHhH", "SKKSSKKS", "SWESSEWS", "SSSSSSSS", "SpSzSSpS", "SSSmmSSS", "sSSSSSSs"},
				new String[] {"HHHHHHHH", "HhHHHHhH", "HHHhHHHH", "HhHHHhHH", "HHHHHHHH", "HHhHHHhH", "HHHHHHHH", "HhHHhHHh"});
		m.top(HEAD, "HHHHHHHH", "HhHHHHhH", "HHHHHHHH", "HHhHHhHH", "HHHHHHHH", "HhHHHHhH", "HHHHHHHH", "HHHHHHHH");
		m.bottom(HEAD, rep('s', 8, 8));
		m.strip(HAT,
				"HHHHHHHH" + "HHHHHHHH" + "HHHHHHHH" + "HHHHHHHH",
				"HHHHHHH." + "........" + ".HHHHHHH" + "HHhHHhHH",
				"HHHHHHH." + "........" + ".HHHHHHH" + "HHHHHHHH",
				"HHHHHH.." + "........" + "..HHHHHH" + "HhHHHHhH",
				"HHHHHH.." + "........" + "..HHHHHH" + "HHHHHHHH",
				"HHHHHH.." + "........" + "..HHHHHH" + "HHhHHhHH",
				"HHHHHHH." + "........" + ".HHHHHHH" + "HHHHHHHH",
				"H.HH.H.." + "........" + "..H.HH.H" + "HhHHHHhH");
		// corps : chemise verte à hibiscus roses (coeur jaune), ceinture, jean
		String[] flowers = {"vFFfFF", "FFfyfF", "FvFfFv", "FFFFFF", "fFFvFF", "yfFFFv"};
		wrap(m, BODY, (x, y) -> {
			if (y >= 10) return x % 6 == 1 ? 'd' : 'D';
			if (y == 9) return 'B';
			return flowers[y % 6].charAt(x % 6);
		});
		m.caps(BODY, 'F', 'D');
		// veste bleu marine ouverte (s'arrête aux hanches)
		wrap(m, JACKET, (x, y) -> {
			if (y >= 11) return '.';
			if (x >= 4 && x < 12) {
				int fx = x - 4;
				return fx == 0 || fx == 7 ? 'N' : (fx == 1 || fx == 6 ? 'n' : '.');
			}
			return y == 10 ? 'n' : (x % 6 == 2 ? 'n' : 'N');
		});
		m.top(JACKET, "NNNNNNNN", "NNNNNNNN", "NN....NN", "NN....NN");
		// bras fins : manches retroussées sous le coude, avant-bras et mains nus
		wrap(m, SRARM, (x, y) -> y >= 7 ? (y == 11 ? 's' : 'S') : (x % 7 == 3 ? 'n' : 'N'));
		m.caps(SRARM, 'N', 's');
		wrap(m, SRSLEEVE, (x, y) -> y <= 1 ? (x % 7 == 0 ? 'n' : 'N') : '.');
		m.mirror(SRARM, SLARM);
		m.mirror(SRSLEEVE, SLSLEEVE);
		// jambes : jean à couture dorée, ourlet retroussé, baskets
		wrap(m, RLEG, (x, y) -> {
			if (y >= 10) return y == 11 ? 'w' : 'N';
			if (y == 9) return 'd';
			return x == 0 || x == 8 ? 'e' : (x % 4 == 2 && y % 3 == 0 ? 'd' : 'D');
		});
		m.caps(RLEG, 'D', 'w');
		m.mirror(RLEG, LLEG);
		m.noise(3);
		m.write("tashigi");

		MakeSkins ex = extras(35, 'O', 0x3A2430, 'o', 0xE8F0FF, 'H', 0x1C2244, 'h', 0x2E3A6A,
				'N', 0x26306A, 'n', 0x1A2250, 'B', 0x2A2018, 'b', 0x4A3A2A, 'G', 0xD8B040, 'g', 0x9A7820, 'Y', 0xF8E080,
				'Z', 0xF0F0F0, 'z', 0xC4C4C4, 'K', 0x1A1A20, 'W', 0xEEEEE4,
				'a', 0xA8AEB8, 'e', 0xEEF2F8, 'c', 0x7A808A, 'V', 0x2E5A2E, 'v', 0x1E3E1E);
		// lunettes : fine monture (demi-échelle), verres transparents avec un reflet ; branches sur les tempes
		Part glasses = new Part(0, 60, 18, 4, 1), temples = new Part(40, 60, 9, 1, 8);
		String[] frame = {"O.OOOOO....OOOOO.O", "OO.o...OOOO.o...OO", "OO.....O..O.....OO", ".OOOOOO....OOOOOO."};
		ex.face(glasses, 'F', frame);
		String[] rev = new String[4];
		for (int i = 0; i < 4; i++) rev[i] = new StringBuilder(frame[i]).reverse().toString().replace('o', '.');
		ex.face(glasses, 'B', rev);
		ex.face(glasses, 'R', "O", "O", "O", ".");
		ex.face(glasses, 'L', "O", "O", "O", ".");
		ex.face(temples, 'R', (x, y) -> 'O');
		ex.face(temples, 'L', (x, y) -> 'O');
		// carré : frange droite, mèches jusqu'à la mâchoire (plus longues devant), arrière bombé
		Part fringe = new Part(0, 66, 9, 3, 1), lock = new Part(0, 72, 1, 7, 7), back = new Part(16, 72, 10, 8, 2);
		ex.all(fringe, (x, y) -> 'H');
		ex.face(fringe, 'F', "HHhHHHhHH", "HhHHhHHhH", "HH.HHH.HH");
		ex.face(fringe, 'D', (x, y) -> 'h');
		ex.all(lock, (x, y) -> 'H');
		ex.face(lock, 'R', "HHhHHHH", "HHHHhHH", "HhHHHHH", "HHHHHhH", "HHhHHHH", "..HHhHH", "....HHH");
		ex.face(lock, 'L', "HHHHhHH", "HHhHHHH", "HHHHHhH", "HhHHHHH", "HHHHhHH", "HHhHH..", "hHH....");
		ex.face(lock, 'B', (x, y) -> y >= 5 ? '.' : 'H');
		ex.face(lock, 'D', (x, y) -> 'h');
		ex.all(back, (x, y) -> x % 3 == 1 ? 'h' : 'H');
		ex.face(back, 'D', (x, y) -> 'h');
		// veste : revers, col ; ceinture et boucle ; revers de manches ; baskets
		Part lapel = new Part(40, 72, 2, 6, 1), collar = new Part(48, 72, 9, 2, 1);
		ex.all(lapel, (x, y) -> 'n');
		ex.face(lapel, 'F', (x, y) -> x == 0 ? 'n' : 'N');
		ex.all(collar, (x, y) -> y == 0 ? 'n' : 'N');
		Part belt = new Part(48, 76, 8, 1, 4), buckle = new Part(72, 76, 2, 1, 1);
		ex.all(belt, (x, y) -> x % 3 == 0 ? 'b' : 'B');
		ex.all(buckle, (x, y) -> 'G');
		ex.face(buckle, 'F', "GY");
		Part cuff = new Part(80, 72, 3, 1, 4), shoe = new Part(80, 78, 4, 2, 5);
		ex.all(cuff, (x, y) -> x % 2 == 0 ? 'N' : 'n');
		ex.all(shoe, (x, y) -> y == 1 ? 'Z' : 'N');
		ex.face(shoe, 'F', "NZZN", "ZZZZ");
		ex.face(shoe, 'T', (x, y) -> (x == 1 || x == 2) && y % 2 == 0 ? 'Z' : 'N');
		ex.face(shoe, 'D', (x, y) -> 'z');
		// Shigure : fusée tressée noire sur galuchat blanc, kashira et fuchi dorés, tsuba dorée, lame à hamon
		Part grip = new Part(0, 88, 2, 2, 7), tsuba = new Part(20, 88, 4, 4, 1);
		Shader braid = (x, y) -> x == 0 || x == 6 ? 'G' : ((x + y) % 2 == 0 ? 'K' : 'W');
		ex.face(grip, 'R', braid);
		ex.face(grip, 'L', braid);
		ex.face(grip, 'T', (x, y) -> y == 0 || y == 6 ? 'G' : ((x + y) % 2 == 0 ? 'K' : 'W'));
		ex.face(grip, 'D', (x, y) -> y == 0 || y == 6 ? 'G' : ((x + y) % 2 == 0 ? 'W' : 'K'));
		ex.face(grip, 'F', (x, y) -> 'G');
		ex.face(grip, 'B', (x, y) -> 'g');
		ex.all(tsuba, (x, y) -> 'g');
		ex.face(tsuba, 'F', "gGGg", "GYKG", "GKYG", "gGGg");
		ex.face(tsuba, 'B', "gGGg", "GKYG", "GYKG", "gGGg");
		Part blade = new Part(0, 100, 1, 2, 16), tip = new Part(36, 100, 1, 2, 5);
		Shader steel = (x, y) -> y == 0 ? 'a' : 'e';
		ex.face(blade, 'R', (x, y) -> y == 0 && x % 5 == 2 ? 'e' : steel.at(x, y));
		ex.face(blade, 'L', (x, y) -> y == 0 && x % 5 == 2 ? 'e' : steel.at(x, y));
		ex.face(blade, 'T', (x, y) -> 'c');
		ex.face(blade, 'D', (x, y) -> 'e');
		ex.face(blade, 'F', "a", "e");
		ex.face(blade, 'B', "a", "e");
		ex.face(tip, 'R', "aaaaa", "eeee.");
		ex.face(tip, 'L', "aaaaa", ".eeee");
		ex.face(tip, 'T', (x, y) -> 'c');
		ex.face(tip, 'D', (x, y) -> y == 0 ? '.' : 'e');
		ex.face(tip, 'B', "a", "e");
		// fourreau vert à bandes sombres, embout doré ; embouchure dorée
		Part sheath = new Part(50, 88, 2, 2, 17), mouth = new Part(90, 88, 2, 2, 1);
		Shader saya = (x, y) -> x <= 1 ? 'G' : ((x + y) % 4 == 0 ? 'v' : 'V');
		ex.face(sheath, 'R', saya);
		ex.face(sheath, 'L', (x, y) -> saya.at(16 - x, y));
		ex.face(sheath, 'T', (x, y) -> y >= 15 ? 'G' : ((x + y) % 4 == 0 ? 'v' : 'V'));
		ex.face(sheath, 'D', (x, y) -> y <= 1 ? 'G' : 'v');
		ex.face(sheath, 'B', (x, y) -> 'G');
		ex.face(sheath, 'F', (x, y) -> 'K');
		ex.all(mouth, (x, y) -> 'g');
		ex.face(mouth, 'F', "KK", "KK");
		ex.noise(3);
		ex.write("tashigi_extras");
		List<Shot> shots = new ArrayList<>();
		shots.add(new Shot(fringe, 'F', 4, 0, false, false));
		shots.add(new Shot(back, 'B', 3, 0, false, true));
		shots.add(new Shot(blade, 'R', -18, 18, true, false));
		m.preview("tashigi", ex, shots);
		// oeuf d'apparition dessiné à la main (48 x 48) : textures/item/tashigi_spawn_egg.png, ne pas régénérer
	}

	// ================================================================== Makino
	/*
	 * Makino (bar Party's de Fuchsia) : visage doux aux grands yeux sombres, sourcils fins, joues roses, léger sourire ;
	 * carré vert foncé à raie au milieu, mèches qui encadrent le visage et cheveux coincés derrière l'oreille (seconde
	 * couche de la tête pour le volume) ; foulard rouge à pois noué derrière (3D) ; collier de perles, chemisier blanc
	 * au col ouvert et aux manches retroussées (revers en relief sur la seconde couche), gilet bordeaux lacé, cordon et
	 * noeud du tablier, longue jupe jaune plissée, bottes bordeaux à revers. Lumière venant d'en haut, côté droit.
	 */
	static void makino() throws Exception {
		MakeSkins m = skin(26,
				// peau : reflet, base, ombre douce, ombre, ombre profonde, joues
				'T', 0xFCE7D4, 'S', 0xF6D6BC, 's', 0xE8BC9E, 'z', 0xD4A284, 'Z', 0xB47E66, 'p', 0xF2B4A8,
				// yeux, sourcils, bouche
				'E', 0x1A1216, 'e', 0x4E2E26, 'l', 0x0C080A, 'b', 0x6A5444, 'M', 0xCC7C74, 'q', 0xEEC4AE, 'i', 0xF2F0F0,
				// cheveux vert foncé : très sombre, sombre, base, clair, reflet
				'X', 0x0A1C12, 'D', 0x12301F, 'H', 0x1E4A32, 'h', 0x2C6446, 'G', 0x4A8A64,
				// foulard
				'R', 0x8A1A28, 'K', 0xC42E3C, 'k', 0xF4ECE6,
				// chemisier : reflet, base, ombre, pli
				'n', 0xFFFFFF, 'B', 0xF1EEE8, 'c', 0xDCD7CE, 'C', 0xBAB3A8,
				// collier de perles
				'Q', 0xEFCB76, 'j', 0xB98E3E,
				// gilet bordeaux et lacet crème
				'U', 0xA43A48, 'V', 0x842434, 'v', 0x641A28, 'u', 0x44101A, 'L', 0xF0E0BA, 'J', 0xB8A27A,
				// cordon du tablier, jupe
				'P', 0xF8F7F2, 'w', 0xD6D4CC, 'A', 0xF4D47A, 'Y', 0xE4B94C, 'y', 0xC09430,
				// bas, bottes bordeaux
				'g', 0xD9CFC2, 'I', 0x8E4C3E, 'O', 0x6A3228, 'o', 0x481E18, 'x', 0x2A120E);

		// ---- tête : côté droit (nuque -> visage), visage, dos ; le côté gauche est le miroir du droit.
		// Les trois premières lignes des côtés et du dos sont sous le foulard 3D.
		String[] right = {
				"DDHDDHDD",
				"DHDHHDHD",
				"DHhHDHhH",
				"XDHhHhHH",
				"XDHhsSHH", // oreille dégagée, cheveux coincés derrière
				"XDHhzsHh",
				"XDHHDzHD",
				"XXDHDZDD"};
		String[] front = {
				"RKkKKkKR", // bord du foulard
				"DHGHsHGD", // raie au milieu, reflets
				"HhbsSbhH", // front, sourcils fins
				"HiETTiEH", // grands yeux sombres, reflet en haut
				"HEeSSEeH", // iris brun en bas
				"HpSTsSpH", // joues roses, nez
				"HSqMMqSH", // léger sourire
				"DzsSSszD"}; // menton, pointes des mèches
		String[] back = {
				"DDHDDHDD",
				"DHDHHDHD",
				"HhHDDHhH",
				"DHhHHhHD",
				"DHHhhHHD",
				"XDHhhHDX",
				"XDHDDHDX",
				"XXDDDDXX"};
		head(m, HEAD, right, front, back);
		m.top(HEAD, "DHDHHDHD", "HhHDHhHH", "DHHhHHDH", "HDhHHhHD", "DHHDHhHH", "HhHHDHhD", "DHhHHDHH", "HDHhhHDH");
		m.bottom(HEAD, "XDDDDDDX", "Dzzzzzzd".replace('d', 'D'), "DzZZZZzD", "DzZZZZzD", "DzZZZZzD", "DzzZZzzD",
				"zzsssszz", "zssSSssz");
		// seconde couche : volume des cheveux, mèches devant le visage, pointes effilées
		String[] hatRight = {
				"........",
				"........",
				"........",
				"DHhHHhHh",
				"DHHh..HH",
				"DhHH..hH",
				"DHhHD.HD",
				".DH.D.D."};
		String[] hatFront = {
				"........",
				"Dh....hD",
				"H......H",
				"h......h",
				"H......H",
				"H......H",
				"D......D",
				"D......D"};
		String[] hatBack = {
				"........",
				"........",
				"........",
				"Hh....hH",
				"HH....HH",
				"Dh....hD",
				"DH....HD",
				".D....D."};
		head(m, HAT, hatRight, hatFront, hatBack);

		// ---- corps : côté droit | devant | côté gauche | dos
		m.strip(BODY,
				"cBBB" + "BnsSSsnB" + "BBBc" + "cBBBBBBc", // col ouvert
				"CcBc" + "cBnQjnBc" + "cBcC" + "CcBBBBcC", // collier de perles
				"vVVV" + "UVcBBcVv" + "VVVv" + "vVVUUVVv", // encolure du gilet
				"vVVU" + "UVuLLuVv" + "UVVv" + "vVVVVVVv", // oeillets
				"uvVV" + "UVVJLVVv" + "VVvu" + "vVuVVuVv", // lacet croisé, coutures du dos
				"uvVV" + "VVuLJuVv" + "VVvu" + "vVuVVuVv",
				"uvvV" + "VVVJLVvv" + "Vvvu" + "uVuVVuVu",
				"uvvV" + "vVuLJuvu" + "Vvvu" + "uvuVVuvu", // taille cintrée
				"uvVV" + "vVVJLVvu" + "VVvu" + "uvuVVuvu",
				"uuuu" + "uuuuuuuu" + "uuuu" + "uuwPPwuu", // bas du gilet, boucles du noeud
				"wPPP" + "PPPPPPPP" + "PPPw" + "PPPwwPPP", // cordon du tablier
				"yYYY" + "AYYYYYYy" + "YYYy" + "yYPYYPYy"); // taille de la jupe, pans du noeud
		m.top(BODY, "BBBBBBBB", "BnnBBnnB", "BBBBBBBB", "cBBBBBBc");
		m.bottom(BODY, rep('Y', 8, 4));

		// ---- bras : manche blanche (bouffante en 3D), retroussée au coude, avant-bras, main
		wrap(m, RARM, (x, y) -> {
			int f = x / 4, fx = x % 4;
			boolean dark = f >= 2;
			if (y <= 3) return dark ? 'c' : 'B';
			if (y == 4) return f == 1 && fx == 2 || f == 0 && fx == 1 ? 'c' : (dark ? 'c' : 'B'); // plis
			if (y == 5) return dark ? 'B' : 'n'; // revers roulé
			if (y == 6) return dark ? 'C' : 'c';
			if (y == 7) return dark ? 'z' : 's'; // ombre sous le revers
			if (y == 11) return f == 1 && fx % 2 == 1 ? 's' : (dark ? 's' : 'S'); // doigts
			if (f == 0 && fx == 0) return 's';
			if (f == 1 && fx == 1 && y <= 9) return 'T'; // reflet de l'avant-bras
			return dark ? 's' : 'S';
		});
		m.top(RARM, "BBBB", "BnBB", "BBBB", "BBBc");
		m.bottom(RARM, "SSSs", "SSss", "Ssss", "ssss");
		wrap(m, RSLEEVE, (x, y) -> {
			boolean dark = x / 4 >= 2;
			if (y == 5) return dark ? 'B' : 'n';
			if (y == 6) return dark ? 'C' : 'c';
			return '.';
		});
		m.mirror(RARM, LARM);
		m.mirror(RSLEEVE, LSLEEVE);

		// ---- jambes (sous la jupe) : bas clairs, bottes bordeaux à revers (revers en relief sur la seconde couche)
		wrap(m, RLEG, (x, y) -> {
			int f = x / 4, fx = x % 4;
			boolean dark = f >= 2;
			if (y <= 4) return dark ? 'w' : 'g';
			if (y == 5) return dark ? 'O' : 'I';
			if (y == 6) return 'o';
			if (y == 11) return 'x';
			if (y == 10) return f == 1 ? (fx == 1 ? 'I' : 'O') : 'o';
			if (f == 1 && fx == 1) return 'I';
			return dark ? 'o' : 'O';
		});
		m.top(RLEG, rep('g', 4, 4));
		m.bottom(RLEG, rep('x', 4, 4));
		wrap(m, RPANTS, (x, y) -> {
			boolean dark = x / 4 >= 2;
			if (y == 5) return dark ? 'O' : 'I';
			if (y == 6) return dark ? 'o' : 'O';
			return '.';
		});
		m.mirror(RLEG, LLEG);
		m.mirror(RPANTS, LPANTS);
		m.noise(2);
		m.write("makino");

		// ================================================================ accessoires 3D (géométrie inchangée)
		MakeSkins ex = extras(36,
				'K', 0xC42E3C, 'R', 0x8A1A28, 'r', 0xDC4A56, 'k', 0xF4ECE6, 'i', 0xD9C8C2,
				'X', 0x0A1C12, 'D', 0x12301F, 'H', 0x1E4A32, 'h', 0x2C6446, 'G', 0x4A8A64,
				'n', 0xFFFFFF, 'B', 0xF1EEE8, 'c', 0xDCD7CE, 'C', 0xBAB3A8,
				'A', 0xF4D47A, 'Y', 0xE4B94C, 'y', 0xC09430, 'a', 0x9A7222,
				'W', 0xFAF9F4, 'w', 0xE2E0D8, 'x', 0xCCC8BE, 'Z', 0xACA89E);
		// foulard : pois blancs en quinconce, ourlet sombre, reflet sur l'arrondi du front
		Part kerchief = new Part(0, 60, 9, 3, 8);
		for (char f : "RFLB".toCharArray()) {
			int shift = f == 'B' || f == 'L' ? 2 : 0;
			ex.face(kerchief, f, (x, y) -> {
				if (y == 1 && (x + shift) % 4 == 1) return 'k';
				return y == 2 ? 'R' : (y == 0 ? 'r' : 'K');
			});
		}
		ex.face(kerchief, 'T', (x, y) -> {
			if (y % 2 == 1 && (x + (y / 2 % 2) * 2) % 4 == 1) return x == 8 ? 'i' : 'k';
			if (y == 0 || x == 8) return 'R'; // plis vers le noeud, côté à l'ombre
			return y == 7 || x == 0 ? 'r' : 'K';
		});
		ex.face(kerchief, 'D', (x, y) -> 'R');
		// noeud et pans
		ex.all(new Part(36, 60, 3, 2, 1), (x, y) -> x == 1 ? 'R' : (y == 0 ? 'r' : 'K'));
		ex.all(new Part(46, 60, 1, 3, 1), (x, y) -> y == 2 ? 'R' : (y == 1 ? 'k' : 'K'));
		// queue de cheval : mèches, reflet, pointe effilée
		Part tail = new Part(52, 60, 2, 7, 2);
		for (char f : "RFLB".toCharArray()) ex.face(tail, f, (x, y) -> {
			if (y == 0) return 'R'; // attache sous le foulard
			if (y == 6) return x == 0 ? 'D' : 'X';
			if (y == 5) return x == 0 ? 'H' : 'D';
			if (y == 2 && x == 0) return 'G';
			return x == 0 ? 'h' : 'H';
		});
		ex.face(tail, 'T', (x, y) -> 'R');
		ex.face(tail, 'D', (x, y) -> 'X');
		// manches bouffantes : fronces, élastique sous la bouffe, reflet en haut
		Part puff = new Part(0, 72, 4, 4, 4);
		for (char f : "RFLB".toCharArray()) ex.face(puff, f, (x, y) -> {
			if (y == 3) return 'C';
			if (y == 0) return x % 2 == 0 ? 'n' : 'B';
			return x % 2 == 0 ? 'B' : 'c';
		});
		ex.face(puff, 'T', (x, y) -> (x + y) % 2 == 0 ? 'n' : 'B');
		ex.face(puff, 'D', (x, y) -> 'C');
		// jupe : plis qui s'évasent vers le bas, ceinture froncée, ourlet
		Shader skirt = (x, y) -> {
			int k = x % 3;
			if (y == 0) return 'y';
			if (y == 10) return k == 2 ? 'a' : 'y';
			if (y < 3) return k == 2 && y == 2 ? 'y' : 'Y';
			if (y < 7) return k == 0 ? 'A' : (k == 2 ? 'y' : 'Y');
			return k == 0 ? 'A' : (k == 2 ? 'a' : 'Y');
		};
		Part front3d = new Part(0, 84, 9, 11, 1), back3d = new Part(22, 84, 9, 11, 1);
		Part side = new Part(44, 84, 1, 11, 5), side2 = new Part(58, 84, 1, 11, 5), apron = new Part(72, 84, 6, 10, 1);
		for (Part p : new Part[] {front3d, back3d, side, side2}) ex.all(p, skirt);
		// tablier : ceinture froncée, plis, petite poche cousue, ourlet
		ex.all(apron, (x, y) -> 'w');
		ex.face(apron, 'F',
				"ZwwwwZ",
				"wWnWWw",
				"wnWwWw",
				"wWWwWw",
				"wxxxxw",
				"wxWnxw",
				"wxxxxw",
				"wWWwWw",
				"wWwWWx",
				"ZxxxxZ");
		ex.noise(2);
		ex.write("makino_extras");
		List<Shot> shots = new ArrayList<>();
		shots.add(new Shot(kerchief, 'F', 3, -1, false, false));
		shots.add(new Shot(kerchief, 'B', 3, -1, false, true));
		shots.add(new Shot(front3d, 'F', 4, 19, false, false));
		shots.add(new Shot(apron, 'F', 5, 18, false, false));
		shots.add(new Shot(back3d, 'B', 4, 19, false, true));
		shots.add(new Shot(tail, 'B', 7, 4, false, true));
		m.preview("makino", ex, shots);
		// oeuf d'apparition dessiné à la main (32 x 32) : textures/item/makino_spawn_egg.png, ne pas régénérer
	}

	// ================================================================== Baggy le Clown
	/*
	 * Baggy le Clown (arc d'Orange Town, d'après l'anime) : gros nez rouge rond (3D), maquillage de clown (yeux soulignés
	 * de noir, grand sourire rouge aux dents blanches), bandeau blanc rayé de rouge sous un grand chapeau orange bordé de
	 * blanc, à son pavillon (crâne au nez rouge sur tibias croisés), deux longues mèches bleues qui pendent du chapeau ;
	 * foulard violet noué au cou ; chemise à grosses rayures rouges et blanches à manches courtes, bras nus, gants blancs
	 * à revers ; large ceinture vert d'eau nouée sur la hanche gauche ; pantalon vert pâle ample ; bottes brunes.
	 * Sa cape (3D, à lui seul) : longue cape orange qui descend jusqu'aux chevilles, doublée de bleu marine, gros boa de
	 * fourrure blanche autour du cou qui descend le long des deux bords avant, épaulettes vertes à franges jaunes.
	 * Quatre couteaux à garde dorée entre les doigts de chaque main. Lumière venant d'en haut, côté droit du personnage.
	 */
	static void buggy() throws Exception {
		MakeSkins m = skin(27,
				// cheveux bleus : reflet, base, ombre, ombre profonde
				'i', 0x8CC4F0, 'B', 0x4E8ED0, 'b', 0x2F6AAE, 'x', 0x22508A,
				// peau : reflet, base, ombre douce, ombre
				'T', 0xF8D8BC, 'S', 0xF0C4A0, 's', 0xD6A27E, 'z', 0xB07E5C,
				// maquillage : trait noir, blanc de l'oeil, pupille, rouge à lèvres, rouge sombre, dents
				'K', 0x141016, 'e', 0xF2EEE8, 'E', 0x2A2430, 'R', 0xD8202C, 'r', 0x9A1420, 't', 0xF6F2EA,
				// chemise : blanc, blanc ombré, rouge, rouge ombré ; gants blancs (mêmes blancs) ; foulard violet
				'W', 0xF6F2EC, 'w', 0xD6D0C8, 'Q', 0xD62A2E, 'q', 0xA81C22, 'L', 0xB28AD8, 'l', 0x8C62B8,
				// ceinture vert d'eau : reflet, base, ombre
				'u', 0x3FAE84, 'V', 0x2A8A64, 'v', 0x1C6648,
				// pantalon vert pâle : reflet, base, ombre, ombre profonde ; bottes : reflet, base, semelle
				'Y', 0xE4F6EE, 'P', 0xCDEBDD, 'p', 0xA9D3C2, 'o', 0x86B8A4, 'd', 0x6A4630, 'D', 0x3A2216, 'n', 0x1E120C);

		// ---- tête : côté droit (nuque -> visage), visage, dos ; le côté gauche est le miroir du droit
		// (les deux lignes du haut sont sous le bandeau 3D)
		head(m, HEAD,
				new String[] {
						"xbBBBiBB",
						"xbBBiBBB",
						"xbBBBBSS",
						"xbBBBSSS",
						"xbBBsSsS",
						"xbBBzSsS",
						"xbBzzssS",
						"xbbzzsss"},
				new String[] {
						"BBiBBiBB",
						"bTTSSSsb", // front
						"TKKSSKKs", // trait noir au-dessus des yeux
						"TeESsEes", // yeux
						"TTsSssSs", // pommettes (le nez 3D couvre le milieu)
						"STRRRRsz", // grandes lèvres rouges
						"sRttttRz", // grand sourire de clown
						"zsRrrRsz"}, // lèvre, menton
				new String[] {
						"BBiBBiBB",
						"BiBBBBiB",
						"BBBiBBBB",
						"bBBBBBBb",
						"bBbBBbBb",
						"bbBbbBbb",
						"xbbBbbbx",
						"zxbbbbxz"});
		m.top(HEAD, rep('B', 8, 8));
		m.bottom(HEAD, rep('s', 8, 8));

		// ---- corps : grosses rayures rouges et blanches, foulard violet à l'encolure, ceinture vert d'eau
		wrap(m, BODY, (x, y) -> {
			int f = x < 4 ? 0 : x < 12 ? 1 : x < 16 ? 2 : 3;   // droite, devant, gauche, dos
			int fx = f == 1 ? x - 4 : x % 4;
			boolean dark = f >= 2 || (f == 1 && fx >= 6);
			if (y >= 9) return y == 9 && !dark ? 'u' : (dark ? 'v' : 'V');
			if (f == 1 && y <= 1 && fx >= 2 && fx <= 5) return y == 0 || fx == 2 ? 'l' : 'L';
			return (y / 2) % 2 == 0 ? (dark ? 'q' : 'Q') : (dark ? 'w' : 'W');
		});
		m.caps(BODY, 'Q', 'V');
		// ---- bras : manche courte rayée, bras nu, gant blanc
		wrap(m, RARM, (x, y) -> {
			int f = x / 4, fx = x % 4;
			boolean dark = f >= 2;
			if (y >= 8) return y == 8 ? 'w' : (y == 11 && f == 1 && fx % 2 == 1 ? 'w' : (dark ? 'w' : 'W'));
			if (y >= 5) return dark ? 's' : (f == 0 && y == 5 ? 'T' : 'S');
			if (y == 4) return dark ? 'q' : 'Q';
			return (y / 2) % 2 == 0 ? (dark ? 'q' : 'Q') : (dark ? 'w' : 'W');
		});
		m.caps(RARM, 'Q', 'W');
		m.mirror(RARM, LARM);
		// ---- jambes : pantalon vert pâle ample (pli éclairé), bottes brunes
		wrap(m, RLEG, (x, y) -> {
			int f = x / 4, fx = x % 4;
			boolean dark = f >= 2;
			if (y == 11) return 'n';
			if (y == 10) return f == 1 && fx == 1 ? 'd' : (dark ? 'n' : 'D');
			if (y == 9) return dark ? 'o' : 'p';
			if (f == 1 && fx == 1) return 'Y';
			return dark ? 'p' : 'P';
		});
		m.caps(RLEG, 'P', 'n');
		wrap(m, RPANTS, (x, y) -> y <= 7 ? (x / 4 >= 2 || x % 4 == 3 ? 'p' : 'P') : (y == 8 ? 'o' : '.'));
		m.mirror(RLEG, LLEG);
		m.mirror(RPANTS, LPANTS);
		m.noise(2);
		m.write("buggy");

		// ================================================================ accessoires 3D (géométrie : NpcModels.buggy)
		MakeSkins ex = extras(37,
				// cape orange : reflet, base, pli, pli profond ; doublure bleu marine, doublure sombre
				'O', 0xFFA54A, 'C', 0xF08428, 'c', 0xC4641A, 'k', 0x8E4610, 'L', 0x2E3656, 'l', 0x1E2440,
				// fourrure blanche : blanc, gris clair, ombre
				'F', 0xFAF8F2, 'f', 0xDCD8CE, 'h', 0xB8B2A6,
				// épaulettes : vert clair, vert, vert sombre ; franges jaunes : jaune, jaune sombre
				'E', 0x8CD45E, 'e', 0x62AE3E, 'j', 0x3E7E26, 'Y', 0xF8E450, 'y', 0xC8AE2A,
				// pavillon : os, ombre de l'os, orbites ; bandeau rouge ; nez rouge : base, reflet, ombre
				'W', 0xF4F0E6, 'w', 0xC8C2B4, 'K', 0x161214, 'R', 0xD02A2E, 'N', 0xE0242C, 'n', 0xFF7A70, 'm', 0xA8141C,
				// mèches bleues
				'i', 0x8CC4F0, 'B', 0x4E8ED0, 'b', 0x2F6AAE, 'x', 0x22508A,
				// foulard violet : reflet, base, ombre ; ceinture vert d'eau : reflet, base, ombre
				't', 0xD0B0EC, 'S', 0xB28AD8, 's', 0x8C62B8, 'u', 0x3FAE84, 'V', 0x2A8A64, 'v', 0x1C6648,
				// couteaux : acier, acier sombre, dos de lame ; garde dorée ; manche bordeaux
				'A', 0xE6EBF0, 'a', 0xA6AFB8, 'X', 0x6A727C, 'G', 0xE8C040, 'g', 0xA88420, 'M', 0x6A1E2A);
		// fourrure en touffes : ombres et gris répartis irrégulièrement
		Shader fur = (x, y) -> {
			int h = Math.floorMod(x * 7 + y * 13 + (x * y) % 5, 9);
			return h == 0 ? 'h' : (h < 3 ? 'f' : 'F');
		};

		// ---- cape : pan haut, pan bas, ourlet ; extérieur orange à plis, doublure marine
		Part capeU = new Part(0, 0, 18, 12, 1), capeL = new Part(0, 14, 18, 11, 1), hem = new Part(0, 27, 18, 1, 2);
		int[] folds = {3, 7, 11, 15};
		Shader capeOut = (x, y) -> {
			if (x == 0 || x == 17) return 'c';
			for (int f : folds) {
				if (x == f) return 'c';
				if (x == f - 1) return 'O';
			}
			return 'C';
		};
		ex.face(capeU, 'B', (x, y) -> y == 0 ? 'O' : capeOut.at(x, y));
		ex.face(capeL, 'B', (x, y) -> {
			for (int f : folds) if (x == f + 1 && y >= 2) return 'k';   // plis plus profonds vers le bas
			return y == 10 ? 'c' : capeOut.at(x, y);
		});
		Shader lining = (x, y) -> x % 4 == 1 ? 'l' : 'L';
		ex.face(capeU, 'F', lining);
		ex.face(capeL, 'F', lining);
		for (Part p : new Part[] {capeU, capeL}) {
			for (char f : "RLT".toCharArray()) ex.face(p, f, (x, y) -> 'C');
			ex.face(p, 'D', (x, y) -> 'c');
		}
		ex.all(hem, (x, y) -> x % 3 == 1 ? 'k' : 'c');
		// ---- pans latéraux (jusqu'aux chevilles) : extérieur orange, doublure marine ; boa de fourrure sur le bord avant
		Part wingR = new Part(40, 0, 1, 22, 5), wingL = new Part(54, 0, 1, 22, 5);
		Shader side = (x, y) -> x == 1 || x == 3 ? 'c' : (x == 0 ? 'O' : 'C');
		ex.face(wingR, 'R', side);
		ex.face(wingL, 'L', (x, y) -> side.at(4 - x, y));
		ex.face(wingR, 'L', lining);
		ex.face(wingL, 'R', lining);
		for (Part p : new Part[] {wingR, wingL}) {
			ex.face(p, 'F', (x, y) -> 'F');
			ex.face(p, 'B', (x, y) -> 'C');
			ex.face(p, 'T', (x, y) -> 'C');
			ex.face(p, 'D', (x, y) -> 'c');
		}
		Part furR = new Part(68, 0, 2, 22, 2), furL = new Part(78, 0, 2, 22, 2);
		ex.all(furR, fur);
		ex.all(furL, fur);
		// ---- boa autour du cou (dos et épaules) ; épaulettes vertes à franges jaunes
		Part collarB = new Part(88, 0, 12, 3, 3), collarS = new Part(88, 8, 3, 3, 6);
		ex.all(collarB, fur);
		ex.all(collarS, fur);
		Part plate = new Part(88, 18, 6, 1, 6), fringe = new Part(92, 58, 6, 3, 6);
		ex.face(plate, 'T', "jeeeej", "eEEEEe", "eEEEEe", "eEEEEe", "eEEEEe", "jeeeej");
		for (char f : "RFLB".toCharArray()) ex.face(plate, f, (x, y) -> 'e');
		ex.face(plate, 'D', (x, y) -> 'j');
		for (char f : "RFLB".toCharArray()) ex.face(fringe, f, (x, y) -> y == 0 ? 'j' : (y == 2 && x % 2 == 1 ? '.' : (x % 2 == 0 ? 'Y' : 'y')));
		ex.face(fringe, 'T', (x, y) -> 'j');
		ex.face(fringe, 'D', (x, y) -> '.');

		// ---- chapeau : calotte, grand pan avant au pavillon, pan arrière, côtés ; bord blanc
		Part crown = new Part(0, 32, 8, 4, 8), front = new Part(34, 32, 14, 8, 1), back = new Part(66, 32, 14, 6, 1),
				hatSide = new Part(98, 32, 1, 3, 9);
		ex.all(crown, (x, y) -> y == 3 ? 'c' : ((x + y) % 5 == 0 ? 'O' : 'C'));
		ex.face(crown, 'T', (x, y) -> x == 0 || y == 0 || x == 7 || y == 7 ? 'c' : ((x + y) % 4 == 0 ? 'O' : 'C'));
		String[] frontRows = {
				".....FFFF.....",
				"...FFCCCCFF...",
				"..FWCCWWCCWF..", // bouts des tibias, haut du crâne
				".FCCWWWWWWCCF.", // tibias, crâne
				"FCCCCKWWKCCCCF", // orbites
				"FCCCCWNNWCCCCF", // nez rouge
				"FCCCWCWWCWCCCF", // tibias, mâchoire
				"cCCWCCCCCCWCCc"}; // bouts des tibias
		String[] backRows = {
				".....FFFF.....",
				"...FFCCCCFF...",
				".FFCCOCCOCCFF.",
				"FCCCCCCCCCCCCF",
				"FCOCCCCCCCOCCF",
				"cCCCCCCCCCCCCc"};
		ex.face(front, 'F', frontRows);
		ex.face(back, 'B', backRows);
		for (Part p : new Part[] {front, back}) {
			String[] rows = p == front ? frontRows : backRows;
			// même découpe sur l'autre face (vue de derrière) et sur les tranches
			ex.face(p, p == front ? 'B' : 'F', (x, y) -> rows[y].charAt(13 - x) == '.' ? '.' : (y <= 1 ? 'f' : 'c'));
			ex.face(p, 'R', (x, y) -> rows[y].charAt(0) == '.' ? '.' : (y == p.h() - 1 ? 'c' : 'F'));
			ex.face(p, 'L', (x, y) -> rows[y].charAt(13) == '.' ? '.' : (y == p.h() - 1 ? 'c' : 'F'));
			ex.face(p, 'T', (x, y) -> rows[0].charAt(x) == '.' ? '.' : 'F');
			ex.face(p, 'D', (x, y) -> 'c');
		}
		ex.all(hatSide, (x, y) -> y == 0 ? 'F' : (y == 2 ? 'c' : 'C'));
		// ---- bandeau blanc rayé de rouge sous le chapeau ; mèches bleues qui pendent du chapeau
		Part band = new Part(0, 46, 8, 2, 8), tassel = new Part(34, 46, 2, 10, 2);
		ex.all(band, (x, y) -> x % 3 == 1 ? 'R' : 'F');
		ex.face(band, 'T', (x, y) -> 'F');
		ex.face(band, 'D', (x, y) -> 'F');
		ex.all(tassel, (x, y) -> y == 9 ? 'x' : (y == 0 ? 'i' : ((x + y / 3) % 2 == 0 ? 'B' : 'b')));
		ex.face(tassel, 'T', (x, y) -> 'b');

		// ---- nez rond (demi-échelle) : rouge vif, reflet en haut à droite du personnage, ombre en bas
		Part n1 = new Part(44, 46, 6, 4, 4), n2 = new Part(66, 46, 4, 6, 4), n3 = new Part(84, 46, 4, 4, 2);
		for (Part p : new Part[] {n1, n2, n3}) ex.all(p, (x, y) -> y >= p.h() - 1 ? 'm' : (x <= 1 && y <= 1 ? 'n' : 'N'));

		// ---- foulard violet : noeud et deux pans
		Part knot = new Part(98, 46, 3, 2, 1), scarf = new Part(108, 46, 2, 6, 1);
		ex.all(knot, (x, y) -> y == 0 ? 't' : 'S');
		ex.all(scarf, (x, y) -> y == 5 ? 's' : (x == 0 ? 't' : 'S'));
		ex.face(scarf, 'F', "tS", "tS", "Ss", "tS", "Ss", "ss");

		// ---- ceinture vert d'eau nouée sur la hanche gauche, long pan
		Part sash = new Part(0, 58, 8, 3, 4), sashKnot = new Part(26, 58, 2, 2, 1), sashTail = new Part(34, 58, 2, 8, 1);
		ex.all(sash, (x, y) -> y == 0 ? 'u' : (x % 3 == 0 ? 'v' : 'V'));
		ex.all(sashKnot, (x, y) -> x == 0 && y == 0 ? 'u' : 'V');
		ex.all(sashTail, (x, y) -> y == 7 ? 'v' : (x == 0 ? 'u' : (y % 3 == 2 ? 'v' : 'V')));
		// ---- revers des gants blancs
		Part cuff = new Part(44, 58, 4, 2, 4);
		ex.all(cuff, (x, y) -> y == 1 ? 'f' : 'F');

		// ---- couteaux (demi-échelle) : lame (dos sombre), garde dorée, manche bordeaux
		Part blade = new Part(62, 58, 2, 14, 1), guard = new Part(70, 58, 3, 1, 2), handle = new Part(82, 58, 2, 3, 2);
		ex.all(blade, (x, y) -> y >= 12 ? 'a' : (x == 0 ? 'X' : 'A'));
		ex.face(blade, 'F', (x, y) -> y == 13 && x == 0 ? '.' : (x == 0 ? 'a' : 'A'));
		ex.face(blade, 'B', (x, y) -> y == 13 && x == 1 ? '.' : (x == 1 ? 'a' : 'A'));
		ex.all(guard, (x, y) -> x == 1 ? 'G' : 'g');
		ex.all(handle, (x, y) -> 'M');
		ex.noise(2);
		ex.write("buggy_extras");

		List<Shot> shots = new ArrayList<>();
		shots.add(new Shot(capeU, 'B', -1, 8, false, true));
		shots.add(new Shot(capeL, 'B', -1, 20, false, true));
		shots.add(new Shot(capeU, 'F', -1, 8, true, false));
		shots.add(new Shot(capeL, 'F', -1, 20, true, false));
		shots.add(new Shot(furR, 'F', -2, 8, false, false));
		shots.add(new Shot(furL, 'F', 16, 8, false, false));
		shots.add(new Shot(collarB, 'B', 2, 6, false, true));
		for (boolean bk : new boolean[] {false, true}) {
			shots.add(new Shot(crown, bk ? 'B' : 'F', 4, -4, false, bk));
			shots.add(new Shot(plate, bk ? 'B' : 'F', -2, 6, false, bk));
			shots.add(new Shot(plate, bk ? 'B' : 'F', 13, 6, false, bk));
			shots.add(new Shot(fringe, bk ? 'B' : 'F', -2, 7, false, bk));
			shots.add(new Shot(fringe, bk ? 'B' : 'F', 13, 7, false, bk));
			shots.add(new Shot(tassel, bk ? 'B' : 'F', 2, 0, false, bk));
			shots.add(new Shot(tassel, bk ? 'B' : 'F', 12, 0, false, bk));
		}
		shots.add(new Shot(front, 'F', 1, -7, false, false));
		shots.add(new Shot(back, 'B', 1, -6, false, true));
		shots.add(new Shot(band, 'F', 4, 0, false, false));
		shots.add(new Shot(n3, 'F', 6, 4, false, false));
		shots.add(new Shot(knot, 'F', 6, 8, false, false));
		shots.add(new Shot(scarf, 'F', 6, 10, false, false));
		shots.add(new Shot(sash, 'F', 4, 16, false, false));
		shots.add(new Shot(sashTail, 'F', 10, 18, false, false));
		m.preview("buggy", ex, shots);
		buggyEgg();
		buggyBall();
	}

	/** Boulet Baggy (objet, 16 x 16) : boulet de fonte, pavillon de Baggy (crâne au nez rouge), mèche allumée. */
	static void buggyBall() throws Exception {
		String[] rows = {
				"..........y.....",
				".........yOy....",
				"..........f.....",
				".........ff.....",
				".....KKKfKK.....",
				"....KhhKKKKK....",
				"...KhhKKKKKKK...",
				"...KhKKWWWWKKd..",
				"..KKKKWKWWKWKKd.",
				"..KKKKWWRRWWKKd.",
				"..KKKKKWWWWKKdd.",
				"..KKKKWKWWKWKdd.",
				"...KKKKKKKKKddd.",
				"...dKKKKKKKddd..",
				".....dddddddd...",
				"................"};
		java.util.Map<Character, Integer> pal = java.util.Map.of('K', 0x2E2E36, 'h', 0x6E6E7C, 'd', 0x16161C, 'W', 0xF0ECE0,
				'R', 0xE0242C, 'f', 0x6A4630, 'y', 0xFFE45A, 'O', 0xFF8A2A);
		BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
			Integer c = pal.get(rows[y].charAt(x));
			if (c != null) img.setRGB(x, y, 0xFF000000 | c);
		}
		ImageIO.write(img, "png", new File(ITEMS + "boulet_baggy.png"));
	}

	/** Oeuf d'apparition de Baggy (32 x 32) : orange de sa cape, taches bleu clair de ses cheveux, son gros nez rouge. */
	static void buggyEgg() throws Exception {
		int n = 32;
		BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		double cx = 15.5, cy = 17.0, ry = 14.6;
		java.util.function.BiPredicate<Integer, Integer> in = (x, y) -> {
			double t = (y + 0.5 - cy) / ry;
			double rx = 10.6 + 1.6 * t;   // plus étroit en haut
			return Math.abs(t) <= 1 && Math.pow((x + 0.5 - cx) / rx, 2) + t * t <= 1;
		};
		double[][] spots = {{10, 8, 2.2}, {21, 11, 1.8}, {8, 20, 2.0}, {23, 23, 2.3}, {15, 27, 1.6}, {18, 5, 1.3}};
		for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
			if (!in.test(x, y)) continue;
			boolean edge = !in.test(x - 1, y) || !in.test(x + 1, y) || !in.test(x, y - 1) || !in.test(x, y + 1);
			int c = 0xEE7A1E;
			for (double[] s : spots) if (Math.hypot(x + 0.5 - s[0], y + 0.5 - s[1]) < s[2]) c = 0x6AB4E8;
			double nd = Math.hypot(x + 0.5 - 15.5, y + 0.5 - 17.5);
			if (nd < 4.2) c = nd > 3.3 ? 0xA8141C : 0xE0242C;
			if (Math.hypot(x + 0.5 - 14.2, y + 0.5 - 16.0) < 1.2) c = 0xFF8A80;
			double lx = (x + 0.5 - cx) / 11.0, ly = (y + 0.5 - cy) / ry;
			if (edge) c = shade(c, 0.55F);
			else if (lx + ly > 0.75) c = shade(c, 0.8F);
			else if (Math.hypot(lx + 0.45, ly + 0.5) < 0.18) c = shade(c, 1.3F);
			img.setRGB(x, y, 0xFF000000 | c);
		}
		ImageIO.write(img, "png", new File(ITEMS + "buggy_spawn_egg.png"));
	}
}
