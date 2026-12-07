import java.awt.image.BufferedImage;
import java.io.File;

import javax.imageio.ImageIO;

/**
 * Textures des structures secondaires (lancer depuis la racine du projet : java tools/MakeAnnexeSkins.java) :
 * - skins 64 x 64 des gardiens (textures/entity/annexe/&lt;id&gt;_&lt;variante&gt;.png) : pirates (3 tenues), tireurs pirates
 *   (3, bandoulière), capitaine (manteau rouge galonné, barbe, cache-œil), chasseurs de primes (2, cache-poussière),
 *   tireurs chasseurs (2, manteau noir, cartouchière) ;
 * - chapeaux 64 x 64 (textures/entity/annexe/chapeaux.png) : tricorne du capitaine, chapeau à large bord des chasseurs
 *   (UV : AnnexHatModels) ;
 * - œufs d'apparition, bourse de berries ;
 * - Ponéglyphe (textures/block) : pierre bleu ardoise lisse, face gravée d'une grille régulière de glyphes.
 */
public class MakeAnnexeSkins extends MakeSkins {
	static final String DIR = OUT + "annexe/";
	static final String ITEMS = "src/client/resources/assets/minepiece/textures/item/";
	static final String BLOCKS = "src/client/resources/assets/minepiece/textures/block/";

	MakeAnnexeSkins(int seed, Object... palette) {
		super(seed, palette);
	}

	public static void main(String[] args) throws Exception {
		new File(DIR).mkdirs();
		for (int v = 0; v < 3; v++) pirate(v, false).save("pirate_" + v);
		for (int v = 0; v < 3; v++) pirate(v, true).save("pirate_tireur_" + v);
		captain().save("capitaine_pirate_0");
		for (int v = 0; v < 2; v++) hunter(v, false).save("chasseur_primes_" + v);
		for (int v = 0; v < 2; v++) hunter(v, true).save("chasseur_primes_tireur_" + v);
		hats();
		MakeNpcSkins.egg("pirate", 0x2C3E70, 0xE8E0D0);
		MakeNpcSkins.egg("pirate_tireur", 0x2C3E70, 0x8A5A2B);
		MakeNpcSkins.egg("capitaine_pirate", 0x9A1C1C, 0xE8B830);
		MakeNpcSkins.egg("chasseur_primes", 0x6B4A2C, 0x2A2A2A);
		MakeNpcSkins.egg("chasseur_primes_tireur", 0x3A3A3A, 0xB08030);
		pouch();
		poneglyph();
		System.out.println("ok");
	}

	void save(String name) throws Exception {
		noise(5);
		BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
		img.setRGB(0, 0, size, size, px, 0, size);
		ImageIO.write(img, "png", new File(DIR + name + ".png"));
	}

	// ------------------------------------------------------------------ tête

	/**
	 * Tête : peau S / s (ombre), cheveux H, yeux E, bouche m ; band = couleur du bandana ('.' = aucun, alors cheveux
	 * sur le dessus), beard = barbe ('.' = rasé, 'x' = barbe de trois jours), patch : cache-œil sur l'œil gauche.
	 */
	static void head(MakeSkins m, char band, char bandDark, char beard, boolean patch, boolean scar) {
		Part h = HEAD;
		// dessus et dos : cheveux ou bandana
		m.face(h, 'T', (x, y) -> band != '.' ? ((x + y) % 5 == 0 ? bandDark : band) : 'H');
		m.face(h, 'D', (x, y) -> beard != '.' && beard != 'x' ? beard : 's');
		m.face(h, 'B', (x, y) -> {
			if (band != '.' && y <= 2) return (x == 3 || x == 4) && y == 2 ? bandDark : band;
			if (band != '.' && y >= 3 && y <= 5 && (x == 3 || x == 4)) return bandDark;   // nœud qui pend
			return y >= 7 && beard != '.' && beard != 'x' ? beard : 'H';
		});
		for (char side : new char[] {'R', 'L'}) {
			m.face(h, side, (x, y) -> {
				if (band != '.' && y <= 2) return band;
				if (y <= 1) return 'H';
				boolean back = side == 'R' ? x <= 2 : x >= 5;
				if (back && y <= 5) return 'H';
				if (beard != '.' && beard != 'x' && y >= 5 && !back) return beard;
				if (beard == 'x' && y >= 6 && !back) return 's';
				return y == 3 && !back && (side == 'R' ? x == 6 : x == 1) ? 's' : 'S';   // oreille
			});
		}
		m.face(h, 'F', (x, y) -> {
			if (band != '.' && y <= 1) return y == 1 && (x == 0 || x == 7) ? bandDark : band;
			if (band == '.' && y <= 1) return 'H';
			if (y == 2) return x == 0 || x == 7 ? 'H' : (patch && x >= 4 ? 'k' : 'S');
			if (y == 3) {
				if (patch && x >= 4 && x <= 6) return 'k';
				if (patch && (x == 7 || x == 0)) return 'k';
				if (x == 1 || x == 6) return 'W';
				if (x == 2 || x == 5) return 'E';
				if (scar && x == 3) return 'z';
				return 'S';
			}
			if (y == 4) {
				if (patch && x >= 4 && x <= 6) return 'k';
				if (scar && (x == 2 || x == 3)) return 'z';
				return x == 3 || x == 4 ? 's' : 'S';
			}
			if (y == 5) {
				if (beard != '.' && beard != 'x' && (x <= 1 || x >= 6)) return beard;
				return x == 3 || x == 4 ? 's' : 'S';
			}
			if (y == 6) {
				if (beard != '.' && beard != 'x') return x >= 2 && x <= 5 ? 'm' : beard;
				if (x >= 2 && x <= 5) return 'm';
				return beard == 'x' ? 's' : 'S';
			}
			if (beard != '.' && beard != 'x') return beard;
			return beard == 'x' || x == 0 || x == 7 ? 's' : 'S';
		});
	}

	// ------------------------------------------------------------------ pirates

	static MakeAnnexeSkins pirate(int v, boolean gunner) {
		int[] skins = {0xE8B890, 0xC89068, 0x9A6A48};
		int[] hairs = {0x2A1A10, 0x6A3A18, 0x141010};
		int[] bands = {0xC02028, 0x202020, 0x2E6A34};
		int sk = skins[v], hr = hairs[(v + (gunner ? 1 : 0)) % 3];
		MakeAnnexeSkins m = new MakeAnnexeSkins(40 + v + (gunner ? 10 : 0),
				'S', sk, 's', shade(sk, 0.85F), 'z', shade(sk, 0.7F), 'H', hr, 'E', 0x201410, 'W', 0xF0F0F0, 'm', 0x7A3A30,
				'k', 0x101010, 'X', bands[v], 'x', shade(bands[v], 0.7F), 'Y', 0xD8B040, 'y', 0x8A6A20,
				'A', 0xF0ECE0, 'a', 0xC8C4B8, 'N', 0x23366E, 'n', 0x1A2850, 'R', 0xB02424, 'r', 0x7A1818,
				'V', 0x6A4628, 'v', 0x4A301A, 'P', 0x5A4632, 'p', 0x3E3022, 'Q', 0x3C4A6A, 'q', 0x2A3450,
				'B', 0x2A1C12, 'b', 0x1A100A, 'L', 0x8A5A2B, 'l', 0x5E3C1C, 'G', 0x9A9AA0);
		char beard = v == 1 ? 'H' : v == 2 ? 'x' : '.';
		head(m, gunner && v == 2 ? '.' : 'X', 'x', beard, false, v == 0);
		// corps : 0 marinière, 1 chemise rouge ouverte, 2 gilet de cuir sur chemise
		Shader shirt = switch (v) {
			case 0 -> (x, y) -> y % 2 == 0 ? 'A' : 'N';
			case 1 -> (x, y) -> 'R';
			default -> (x, y) -> 'A';
		};
		m.face(BODY, 'F', (x, y) -> {
			if (y >= 10) return y == 10 && (x == 3 || x == 4) ? 'Y' : 'r';    // ceinture-écharpe
			if (v == 1 && y <= 3 && (x == 3 || x == 4) && y >= x - 3) return 'S';
			if (v == 1 && y <= 2 && (x == 3 || x == 4)) return 'S';
			if (v == 2 && (x <= 1 || x >= 6)) return x == 1 || x == 6 ? 'v' : 'V';
			if (gunner && (x + y == 9 || x + y == 10)) return (y % 2 == 0) ? 'Y' : 'l';   // bandoulière
			return shirt.at(x, y);
		});
		m.face(BODY, 'B', (x, y) -> {
			if (y >= 10) return 'r';
			if (v == 2 && (x <= 1 || x >= 6 || y <= 7)) return 'V';
			if (gunner && (x - y == -2 || x - y == -1)) return 'l';
			return shirt.at(x, y);
		});
		for (char f : new char[] {'R', 'L'}) m.face(BODY, f, (x, y) -> y >= 10 ? 'r' : v == 2 ? 'V' : shirt.at(x, y));
		m.face(BODY, 'T', (x, y) -> v == 2 && (x <= 1 || x >= 6) ? 'V' : v == 1 && (x == 3 || x == 4) ? 'S' : shirt.at(x, 0));
		m.face(BODY, 'D', (x, y) -> 'r');
		// bras : manches retroussées (avant-bras nus), mains
		for (Part arm : new Part[] {RARM, LARM}) {
			m.all(arm, (x, y) -> y < 5 ? shirt.at(x, y) : y == 5 ? (v == 0 ? 'a' : v == 1 ? 'r' : 'a') : 'S');
			m.face(arm, 'T', (x, y) -> shirt.at(x, 0));
			m.face(arm, 'D', (x, y) -> 'S');
		}
		// jambes : pantalon et bottes
		char pant = v == 0 ? 'P' : v == 1 ? 'Q' : 'p';
		char pantD = v == 1 ? 'q' : 'p';
		for (Part leg : new Part[] {RLEG, LLEG}) {
			m.all(leg, (x, y) -> y >= 9 ? (y == 9 ? 'b' : 'B') : (x == 0 && y > 2 ? pantD : pant));
			m.face(leg, 'T', (x, y) -> pant);
			m.face(leg, 'D', (x, y) -> 'b');
		}
		// seconde couche : boucle d'oreille (or), bandoulière en relief pour le tireur
		if (v != 1) m.face(HAT, 'R', (x, y) -> y == 4 && x == 6 ? 'Y' : '.');
		if (gunner) m.face(JACKET, 'F', (x, y) -> (x + y == 9) && y % 2 == 1 ? 'Y' : '.');
		return m;
	}

	// ------------------------------------------------------------------ capitaine

	static MakeAnnexeSkins captain() {
		int sk = 0xD8A47C;
		MakeAnnexeSkins m = new MakeAnnexeSkins(77,
				'S', sk, 's', shade(sk, 0.85F), 'z', 0x9A5A48, 'H', 0x1A1210, 'E', 0x201410, 'W', 0xF0F0F0, 'm', 0x6A2A24,
				'k', 0x0E0E0E, 'C', 0xA41C20, 'c', 0x701416, 'Y', 0xE2B838, 'y', 0x9A7420, 'A', 0xF4F0E6, 'a', 0xCCC6B8,
				'D', 0x2A2228, 'd', 0x1A1418, 'B', 0x161010, 'b', 0x0A0808, 'G', 0x8C8C94);
		head(m, '.', '.', 'H', true, true);
		// manteau rouge galonné d'or, ouvert sur une chemise blanche à jabot
		m.face(BODY, 'F', (x, y) -> {
			if (x <= 1 || x >= 6) return x == 1 || x == 6 ? 'Y' : 'C';
			if (y >= 9) return y == 9 ? (x == 3 || x == 4 ? 'Y' : 'k') : 'D';
			return y <= 3 && (x == 3 || x == 4) ? (y % 2 == 0 ? 'A' : 'a') : 'A';
		});
		m.face(BODY, 'B', (x, y) -> y == 0 ? 'Y' : (x == 3 || x == 4) && y > 6 ? 'c' : 'C');
		for (char f : new char[] {'R', 'L'}) m.face(BODY, f, (x, y) -> y == 9 ? 'k' : 'C');
		m.face(BODY, 'T', (x, y) -> x <= 1 || x >= 6 ? 'Y' : 'A');
		m.face(BODY, 'D', (x, y) -> 'C');
		for (Part arm : new Part[] {RARM, LARM}) {
			m.all(arm, (x, y) -> y >= 11 ? 'S' : y >= 8 ? (y == 8 ? 'y' : 'Y') : y == 0 ? 'Y' : 'C');
			m.face(arm, 'T', (x, y) -> 'Y');
			m.face(arm, 'D', (x, y) -> 'S');
		}
		for (Part leg : new Part[] {RLEG, LLEG}) {
			m.all(leg, (x, y) -> y >= 5 ? (y == 5 ? 'b' : 'B') : 'D');
			m.face(leg, 'T', (x, y) -> 'D');
			m.face(leg, 'D', (x, y) -> 'b');
		}
		// pans du manteau sur le haut des jambes (seconde couche)
		for (Part pants : new Part[] {RPANTS, LPANTS}) {
			m.all(pants, (x, y) -> y <= 6 ? (y == 6 ? 'Y' : 'C') : '.');
			m.face(pants, 'T', (x, y) -> '.');
			m.face(pants, 'D', (x, y) -> '.');
		}
		// col relevé et épaulettes dorées
		m.face(JACKET, 'F', (x, y) -> y == 0 && (x <= 1 || x >= 6) ? 'Y' : '.');
		m.face(RSLEEVE, 'T', (x, y) -> 'Y');
		m.face(LSLEEVE, 'T', (x, y) -> 'Y');
		m.all(RSLEEVE, (x, y) -> y == 0 ? 'Y' : '.');
		m.all(LSLEEVE, (x, y) -> y == 0 ? 'Y' : '.');
		return m;
	}

	// ------------------------------------------------------------------ chasseurs de primes

	static MakeAnnexeSkins hunter(int v, boolean gunner) {
		int sk = v == 0 ? 0xE0AE88 : 0xB07A56;
		int coat = gunner ? 0x2A2626 : 0x6B4A2C;
		int scarf = v == 0 ? 0xA02828 : 0x2E5A7A;
		MakeAnnexeSkins m = new MakeAnnexeSkins(90 + v + (gunner ? 5 : 0),
				'S', sk, 's', shade(sk, 0.85F), 'z', shade(sk, 0.68F), 'H', v == 0 ? 0x3A2614 : 0x18120E, 'E', 0x201410,
				'W', 0xF0F0F0, 'm', 0x6E3A30, 'k', 0x101010,
				'C', coat, 'c', shade(coat, 0.72F), 'F', scarf, 'f', shade(scarf, 0.7F),
				'V', 0x3A3A40, 'v', 0x26262C, 'A', 0xD8D0C0, 'J', 0x4A5468, 'j', 0x343C4C,
				'B', 0x4A2E18, 'b', 0x2E1C0E, 'Y', 0xC8A040, 'y', 0x7A5E20, 'L', 0x5A3A1E, 'l', 0x3C2614);
		head(m, '.', '.', 'x', false, v == 1);
		m.face(BODY, 'F', (x, y) -> {
			if (y <= 1) return y == 0 || x == 2 || x == 5 ? 'F' : 'f';          // foulard
			if (x <= 1 || x >= 6) return x == 1 || x == 6 ? 'c' : 'C';          // cache-poussière ouvert
			if (y >= 9) return y == 9 ? (x == 3 || x == 4 ? 'Y' : 'l') : 'j';
			if (gunner && (x - y == -1 || x - y == 0)) return y % 2 == 0 ? 'Y' : 'L';   // cartouchière
			return y == 2 || x == 3 ? 'v' : 'V';                                  // gilet
		});
		m.face(BODY, 'B', (x, y) -> y <= 1 ? 'F' : (x == 3 || x == 4) && y >= 8 ? 'c' : 'C');
		for (char f : new char[] {'R', 'L'}) m.face(BODY, f, (x, y) -> y <= 1 ? 'F' : y == 9 ? 'l' : 'C');
		m.face(BODY, 'T', (x, y) -> 'F');
		m.face(BODY, 'D', (x, y) -> 'C');
		for (Part arm : new Part[] {RARM, LARM}) {
			m.all(arm, (x, y) -> y >= 10 ? 'l' : y == 9 ? 'L' : 'C');
			m.face(arm, 'T', (x, y) -> 'C');
			m.face(arm, 'D', (x, y) -> 'l');
		}
		for (Part leg : new Part[] {RLEG, LLEG}) {
			m.all(leg, (x, y) -> y >= 8 ? (y == 8 ? 'b' : 'B') : (x == 0 ? 'j' : 'J'));
			m.face(leg, 'T', (x, y) -> 'J');
			m.face(leg, 'D', (x, y) -> 'b');
		}
		// pans du cache-poussière (seconde couche des jambes)
		for (Part pants : new Part[] {RPANTS, LPANTS}) {
			m.all(pants, (x, y) -> y <= 7 ? (y == 7 ? 'c' : 'C') : '.');
			m.face(pants, 'T', (x, y) -> '.');
			m.face(pants, 'D', (x, y) -> '.');
		}
		// col relevé du manteau
		m.all(JACKET, (x, y) -> y == 0 ? 'c' : '.');
		m.face(JACKET, 'F', (x, y) -> y == 0 && (x <= 1 || x >= 6) ? 'c' : '.');
		m.face(JACKET, 'T', (x, y) -> '.');
		m.face(JACKET, 'D', (x, y) -> '.');
		return m;
	}

	// ------------------------------------------------------------------ chapeaux

	/**
	 * Chapeaux, texture 128 x 64 (UV repris par AnnexHats côté client) :
	 * - tricorne noir galonné d'or : calotte 9 x 3 x 9 (0, 0), bord plat 12 x 1 x 12 (0, 12), bords relevés gauche /
	 *   droite 1 x 2 x 12 (0, 26), arrière 14 x 2 x 1 (28, 26), tête de mort sur le devant de la calotte ;
	 * - chapeau de chasseur en cuir : bord 16 x 1 x 16 (64, 0), calotte 9 x 4 x 9 (64, 18), ruban 9 x 1 x 9 (64, 32),
	 *   rebords relevés 1 x 1 x 16 (64, 43).
	 */
	static void hats() throws Exception {
		MakeSkins m = extras(5,
				'K', 0x1A1618, 'k', 0x2C2628, 'Y', 0xE2B838, 'y', 0x9A7420, 'W', 0xF0F0F0,
				'T', 0x5A3C22, 't', 0x442C18, 'u', 0x6E4C2C, 'R', 0x2A1A10);
		Part crown = new Part(0, 0, 9, 3, 9), plate = new Part(0, 12, 12, 1, 12), side = new Part(0, 26, 1, 2, 12), back = new Part(28, 26, 14, 2, 1);
		m.all(crown, (x, y) -> (x + y) % 4 == 0 ? 'k' : 'K');
		m.face(crown, 'F', (x, y) -> {
			if (y == 0 && x >= 3 && x <= 5) return 'W';
			if (y == 1 && (x == 3 || x == 5)) return 'W';
			if (y == 2 && x == 4) return 'W';
			return 'K';
		});
		m.all(plate, (x, y) -> (x + y) % 5 == 0 ? 'k' : 'K');
		m.all(side, (x, y) -> y == 0 ? 'Y' : 'K');
		m.face(side, 'T', (x, y) -> 'Y');
		m.all(back, (x, y) -> y == 0 ? 'Y' : 'K');
		m.face(back, 'T', (x, y) -> 'Y');
		Part brim2 = new Part(64, 0, 16, 1, 16), crown2 = new Part(64, 18, 9, 4, 9), band = new Part(64, 32, 9, 1, 9), edge = new Part(64, 43, 1, 1, 16);
		m.all(brim2, (x, y) -> 't');
		m.face(brim2, 'T', (x, y) -> x == 0 || y == 0 || x == 15 || y == 15 ? 't' : (x + y) % 6 == 0 ? 'u' : 'T');
		m.all(crown2, (x, y) -> (x * 3 + y) % 7 == 0 ? 'u' : 'T');
		m.face(crown2, 'T', (x, y) -> x == 4 ? 't' : 'T');
		m.all(band, (x, y) -> 'R');
		m.all(edge, (x, y) -> 't');
		m.face(edge, 'T', (x, y) -> 'T');
		BufferedImage img = new BufferedImage(128, 64, BufferedImage.TYPE_INT_ARGB);
		img.setRGB(0, 0, 128, 64, m.px, 0, 128);
		ImageIO.write(img, "png", new File(DIR + "chapeaux.png"));
	}


	// ------------------------------------------------------------------ objets et bloc

	static void pouch() throws Exception {
		String[] rows = {
				"................",
				"......l.l.......",
				".....lYlYl......",
				"......lll.......",
				".....LLLLL......",
				"....LllllLL.....",
				"...LLLLLLLLL....",
				"..LLuLLLLLLLL...",
				"..LuLLLYYYLLLl..",
				".LLuLLYyyYLLLl..",
				".LLLLLYyYYLLLl..",
				".LLLLLLYYLLLll..",
				"..LLLLLLLLLLl...",
				"..lLLLLLLLLll...",
				"...llllllllll...",
				"................"};
		int[][] pal = {{'L', 0x8A5A2B}, {'l', 0x5A3A1A}, {'u', 0xB07E48}, {'Y', 0xF0C840}, {'y', 0xB08A20}};
		write16(rows, pal, ITEMS + "bourse_berries.png");
	}

	static void poneglyph() throws Exception {
		int base = 0x3E5590;
		// glyphes 4 x 4 (motifs fixes, choisis au hasard), grille 3 x 3 par bloc ; trois faces gravées différentes
		String[] shapes = {"XXXXX..XXXX.X...", "X.X.XXXX..X.XXX.", ".XX.X..XX..X.XX.", "XXX...X.XXXXX...", "X..XXXXXX..XX.XX", "XX.XX..XX.XXX...",
				"XXXX.X...XXX...X", "X...XXX.X.X.XXXX", ".X.XXXXX.X..XX..", "XX...XXX.X.XXX.X", "X.XXX..XXXX...X.", "XXXXX...XX.X...X"};
		int[] side = new int[256], top = new int[256];
		java.util.Random r = new java.util.Random(1234);
		for (int i = 0; i < 256; i++) {
			side[i] = tint(base, r.nextInt(11) - 5);
			top[i] = tint(shade(base, 0.92F), r.nextInt(9) - 4);
		}
		for (int f = 1; f <= 3; f++) {
		int[] front = new int[256];
		for (int i = 0; i < 256; i++) front[i] = tint(base, r.nextInt(13) - 6);
		boolean[] cut = new boolean[256];
		for (int gy = 0; gy < 3; gy++) {
			for (int gx = 0; gx < 3; gx++) {
				String s = shapes[r.nextInt(shapes.length)];
				for (int k = 0; k < 16; k++) {
					if (s.charAt(k) == 'X') cut[(1 + gy * 5 + k / 4) * 16 + 1 + gx * 5 + k % 4] = true;
				}
			}
		}
		for (int i = 0; i < 256; i++) {
			int x = i % 16, y = i / 16;
			if (cut[i]) front[i] = shade(base, 0.62F);
			// lumière sur le bord bas-droit de chaque trait gravé (même case de glyphe)
			else if (x > 0 && y > 0 && cut[(y - 1) * 16 + x - 1]) front[i] = shade(base, 1.12F);
		}
		writeArgb(front, BLOCKS + "poneglyphe_front" + (f == 1 ? "" : "_" + f) + ".png");
		}
		writeArgb(side, BLOCKS + "poneglyphe.png");
		writeArgb(top, BLOCKS + "poneglyphe_top.png");
	}

	static int tint(int c, int n) {
		int r = clamp(((c >> 16) & 255) + n), g = clamp(((c >> 8) & 255) + n), b = clamp((c & 255) + n);
		return r << 16 | g << 8 | b;
	}

	static int shade(int c, float f) {
		int r = clamp((int) (((c >> 16) & 255) * f)), g = clamp((int) (((c >> 8) & 255) * f)), b = clamp((int) ((c & 255) * f));
		return r << 16 | g << 8 | b;
	}

	static void write16(String[] rows, int[][] pal, String path) throws Exception {
		BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 16; y++) {
			for (int x = 0; x < 16; x++) {
				char c = rows[y].charAt(x);
				for (int[] p : pal) if (p[0] == c) img.setRGB(x, y, 0xFF000000 | p[1]);
			}
		}
		ImageIO.write(img, "png", new File(path));
	}

	static void writeArgb(int[] rgb, String path) throws Exception {
		BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		for (int i = 0; i < 256; i++) img.setRGB(i % 16, i / 16, 0xFF000000 | rgb[i]);
		ImageIO.write(img, "png", new File(path));
	}
}
