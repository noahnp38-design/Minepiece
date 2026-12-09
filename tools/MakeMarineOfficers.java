import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;

import javax.imageio.ImageIO;

/**
 * Textures des officiers de la Marine (lancer depuis la racine du projet : java tools/MakeMarineOfficers.java) :
 * - 9 skins 64 x 64 (textures/entity/marine_officer/&lt;grade&gt;_&lt;tenue&gt;.png), 3 tenues par grade, d'après les règles
 *   d'uniforme du wiki One Piece (page Marines, « Rank Insignia ») : à partir d'enseigne, manteau « Justice » porté comme
 *   une cape ; à partir de lieutenant-commandant, costume libre sous le manteau (couleur, rayures) ; casquette MARINE
 *   blanche à devant vert d'eau ; épaulettes dorées des capitaines.
 *     lieutenant : 0 costume bleu marine, chemise blanche, cravate bleue ; 1 costume pâle à fines rayures, chemise bleu
 *                  ciel ouverte ; 2 costume gris, cravate noire, moustache — tous avec la casquette MARINE (3D) ;
 *     commandant : 0 costume vert sombre, cravate rouge, balafre ; 1 costume brun à rayures, lunettes noires ;
 *                  2 chemise sombre à volutes bleues, col ouvert, ceinture ;
 *     capitaine  : 0 costume bordeaux, longs cheveux ; 1 costume noir, barbe grise ; 2 uniforme blanc à boutons dorés,
 *                  ceinture noire, casquette MARINE.
 * - manteau.png 128 x 128 (accessoires 3D de MarineOfficerRenderer) : manteau blanc à plis gris-bleu, doublure lavande,
 *   « 正義 » bleu marine dans le dos ; épaulettes dorées à dessus bleu ciel ; casquette MARINE (calotte et visière) ;
 * - 3 œufs d'apparition 48 x 48 (textures/item/&lt;grade&gt;_spawn_egg.png) : buste de l'officier, manteau sur les épaules,
 *   sur un fond bleu Marine d'autant plus sombre que le grade est élevé.
 * Aperçus dans tools/skins/.
 */
public class MakeMarineOfficers extends MakeSkins {
	static final String DIR = OUT + "marine_officer/";
	static final String ITEMS = "src/client/resources/assets/minepiece/textures/item/";
	/** Même cape que MarineOfficerRenderer.COAT. */
	static final Coat COAT = new Coat(18, 12, 9, 8, 12, 3);
	static final Part CROWN = new Part(0, 64, 9, 3, 9), VISOR = new Part(40, 64, 9, 1, 3);

	MakeMarineOfficers(int seed, Object... palette) {
		super(seed, palette);
	}

	enum Hair { SHORT, SLICK, SPIKY, BUZZ, LONG }

	/** Haut du corps : costume et cravate, costume et chemise ouverte, chemise seule, uniforme blanc. */
	enum Top { TIE, OPEN, SHIRT, WHITE }

	/** Une tenue. beard : 0 rasé, 1 moustache, 2 barbe. */
	record Look(String name, int seed, int skin, int hair, Hair style, int eyes, Top top, int suit, boolean stripes,
			int shirt, int tie, int pants, int shoes, boolean glasses, int beard, boolean scar, boolean cap) {}

	static final Look[] LOOKS = {
			new Look("lieutenant_marine_0", 11, 0xEDBE98, 0x5A3820, Hair.SHORT, 0x2A1E14, Top.TIE, 0x22305E, false,
					0xF2F2F0, 0x3A6CC0, 0x22305E, 0x1A1A1E, false, 0, false, true),
			new Look("lieutenant_marine_1", 12, 0xD49A70, 0x1E1814, Hair.SLICK, 0x1E1410, Top.OPEN, 0xD8D4DE, true,
					0x9CCBEA, 0, 0xD8D4DE, 0xF0F0EC, false, 0, false, true),
			new Look("lieutenant_marine_2", 13, 0xF0C8A8, 0xD8B860, Hair.SHORT, 0x2E4A6A, Top.TIE, 0x6E737C, false,
					0xF2F2F0, 0x141418, 0x5E636C, 0x2A1C14, false, 1, false, true),
			new Look("commandant_marine_0", 21, 0xE2B08A, 0x141214, Hair.SLICK, 0x201814, Top.TIE, 0x26463A, false,
					0xEEEEEA, 0xB0242A, 0x1E3A30, 0x141414, false, 0, true, false),
			new Look("commandant_marine_1", 22, 0xB07A54, 0x2A1A10, Hair.BUZZ, 0x1A1410, Top.TIE, 0x6A4630, true,
					0xE8DCC4, 0x3A2416, 0x6A4630, 0x3A2416, true, 0, false, false),
			new Look("commandant_marine_2", 23, 0x8E5E3E, 0xC8CCD4, Hair.SPIKY, 0x2A2030, Top.SHIRT, 0x1E2230, false,
					0x1E2230, 0, 0xD8D8D4, 0x1A1A1E, false, 0, false, false),
			new Look("capitaine_marine_0", 31, 0xF2CCB0, 0x7A2A44, Hair.LONG, 0x3A1A2A, Top.TIE, 0x6E1A2A, false,
					0xF4F0EA, 0x1E1418, 0x6E1A2A, 0x1A1416, false, 0, false, false),
			new Look("capitaine_marine_1", 32, 0xE0AE88, 0xA8A8AE, Hair.SHORT, 0x1E2430, Top.TIE, 0x1A1A20, false,
					0xF2F2F0, 0x8A1E24, 0x1A1A20, 0x0E0E10, false, 2, false, false),
			new Look("capitaine_marine_2", 33, 0xE8B894, 0x1A1410, Hair.SHORT, 0x1E1410, Top.WHITE, 0xEDEDE8, false,
					0xB8D4EE, 0x22305E, 0xEDEDE8, 0x1A1A1E, false, 1, false, true)};

	public static void main(String[] args) throws Exception {
		new File(DIR).mkdirs();
		MakeSkins ex = coatSheet();
		for (Look l : LOOKS) {
			MakeMarineOfficers m = skin(l);
			m.noise(4);
			m.write("marine_officer/" + l.name);
			List<Shot> shots = new ArrayList<>();
			coatShots(shots, COAT);
			if (!l.name.startsWith("capitaine")) shots.removeIf(s -> s.part() == PLATE || s.part() == FRINGE);
			if (l.cap) {
				shots.add(new Shot(CROWN, 'F', 4, -1, false, false));
				shots.add(new Shot(VISOR, 'B', 4, 2, false, false));
				shots.add(new Shot(CROWN, 'B', 4, -1, false, true));
			}
			m.preview(l.name, ex, shots);
		}
		eggs();
		System.out.println("ok");
	}

	static int shade(int c, float f) {
		return clamp((int) (((c >> 16) & 255) * f)) << 16 | clamp((int) (((c >> 8) & 255) * f)) << 8 | clamp((int) ((c & 255) * f));
	}

	static int lighten(int c, float f) {
		int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
		return clamp((int) (r + (255 - r) * f)) << 16 | clamp((int) (g + (255 - g) * f)) << 8 | clamp((int) (b + (255 - b) * f));
	}

	// ================================================================== skins

	static MakeMarineOfficers skin(Look l) {
		boolean pale = brightness(l.suit) > 150;
		int stripe = pale ? shade(l.suit, 0.78F) : lighten(l.suit, 0.28F);
		int beardC = l.beard == 2 ? lighten(l.hair, 0.15F) : shade(l.hair, 0.85F);
		MakeMarineOfficers m = new MakeMarineOfficers(l.seed,
				'S', l.skin, 's', shade(l.skin, 0.86F), 'z', shade(l.skin, 0.68F), 'm', shade(l.skin, 0.58F),
				'H', l.hair, 'h', shade(l.hair, 0.7F), 'I', lighten(l.hair, 0.22F), 'M', beardC,
				'E', l.eyes, 'W', 0xF2F2F2, 'k', 0x121216, 'i', 0x5C6E88,
				'U', l.suit, 'u', shade(l.suit, 0.74F), 'p', stripe, 'A', l.shirt, 'a', shade(l.shirt, 0.82F),
				'T', l.tie == 0 ? l.shirt : l.tie, 't', shade(l.tie == 0 ? l.shirt : l.tie, 0.7F),
				'P', l.pants, 'q', shade(l.pants, 0.76F), 'B', l.shoes, 'b', shade(l.shoes, 0.6F),
				'C', 0xF4F4F2, 'c', 0xCBD1DB, 'K', 0x1A1A1E, 'Y', 0xE2B838, 'y', 0x9A7420, 'O', 0x3C78C8, 'o', 0x2A5494);
		m.head(l);
		m.torso(l);
		m.arms(l);
		m.legs(l);
		return m;
	}

	static int brightness(int c) {
		return (((c >> 16) & 255) * 3 + ((c >> 8) & 255) * 6 + (c & 255)) / 10;
	}

	// ------------------------------------------------------------------ tête

	void head(Look l) {
		Part h = HEAD;
		Hair st = l.style;
		face(h, 'T', (x, y) -> switch (st) {
			case BUZZ -> (x + y) % 3 == 0 ? 'H' : 'h';
			case SLICK -> x % 3 == 1 ? 'I' : 'H';
			default -> (x * 3 + y) % 5 == 0 ? 'h' : (x + y) % 7 == 0 ? 'I' : 'H';
		});
		face(h, 'D', (x, y) -> 's');
		face(h, 'B', (x, y) -> switch (st) {
			case LONG -> x % 3 == 1 ? 'h' : 'H';
			case BUZZ -> y <= 4 ? 'h' : 's';
			case SLICK -> y <= 5 ? (y == 5 ? 'h' : x % 3 == 1 ? 'I' : 'H') : 's';
			default -> y <= 5 ? (y == 5 ? 'h' : 'H') : 's';
		});
		for (char side : new char[] {'R', 'L'}) {
			face(h, side, (x, y) -> {
				int f = side == 'R' ? x : 7 - x;   // 7 = côté du visage
				if (l.glasses && y == 3 && f >= 5) return 'k';                         // branche des lunettes
				switch (st) {
					case BUZZ -> {
						if (y <= 1 || f <= 2 && y <= 4) return 'h';
					}
					case LONG -> {
						if (y <= 1 || f <= 5 || f == 6 && y <= 3) return y % 3 == 2 && f % 2 == 0 ? 'h' : 'H';
					}
					case SPIKY -> {
						if (y <= 2 && f <= 6 || f <= 2 && y <= 5) return 'H';
					}
					default -> {
						if (y <= 1 || f <= 2 && y <= 5 || f == 3 && y <= 2) return 'H';
						if (f == 6 && y == 2) return 'H';                                   // tempe
					}
				}
				if (l.beard == 2 && f >= 4 && y >= 4) return 'M';
				if (f == 4 && (y == 3 || y == 4)) return 's';                           // oreille
				return y == 7 ? 's' : 'S';
			});
		}
		String[] fringe = switch (st) {
			case SHORT -> new String[] {"HHHHHHHH", "HHSHHSSH"};
			case SLICK -> new String[] {"HIHHIHHH", "HSSSSSSH"};
			case SPIKY -> new String[] {"HHHHHHHH", "HSHSHHSH"};
			case BUZZ -> new String[] {"hhhhhhhh", "hSSSSSSh"};
			case LONG -> new String[] {"HHHHHHHH", "HHSSSSHH"};
		};
		face(h, 'F', (x, y) -> {
			if (y <= 1) return fringe[y].charAt(x);
			if (st == Hair.LONG && (x == 0 || x == 7)) return 'H';
			if (y == 2) return x == 1 || x == 2 || x == 5 || x == 6 ? 'h' : (l.scar && x == 6 ? 'z' : 'S');   // sourcils
			if (y == 3) {
				if (l.glasses) return x >= 1 && x <= 6 ? (x == 1 || x == 5 ? 'i' : 'k') : 'S';
				if (x == 1 || x == 6) return 'W';
				if (x == 2 || x == 5) return 'E';
				return l.scar && x == 6 ? 'z' : 'S';
			}
			if (y == 4) {
				if (l.scar && x == 5) return 'z';
				return x == 3 || x == 4 ? 's' : 'S';
			}
			if (y == 5) {
				if (l.scar && x == 6) return 'z';
				if (l.beard >= 1 && x >= 2 && x <= 5) return 'M';
				if (l.beard == 2 && (x <= 0 || x >= 7)) return 'M';
				return x == 0 || x == 7 ? 's' : 'S';
			}
			if (y == 6) {
				if (x == 3 || x == 4) return 'm';
				if (l.beard == 2) return 'M';
				return x == 0 || x == 7 ? 's' : 'S';
			}
			if (l.beard == 2) return x >= 3 && x <= 4 ? 'M' : 'M';
			return x == 0 || x == 7 ? 's' : 'S';
		});
		// seconde couche : volume des cheveux longs (dos et côtés), mèches en pointes
		if (st == Hair.LONG) {
			face(HAT, 'B', (x, y) -> y >= 1 ? (x % 3 == 0 ? 'h' : 'H') : '.');
			face(HAT, 'R', (x, y) -> x <= 4 && y >= 2 ? (y % 3 == 0 ? 'h' : 'H') : '.');
			face(HAT, 'L', (x, y) -> x >= 3 && y >= 2 ? (y % 3 == 0 ? 'h' : 'H') : '.');
		}
		if (st == Hair.SPIKY) {
			face(HAT, 'F', (x, y) -> y == 0 && x % 2 == 0 ? 'I' : '.');
			face(HAT, 'T', (x, y) -> (x + y) % 3 == 0 ? 'I' : '.');
		}
	}

	// ------------------------------------------------------------------ buste

	void torso(Look l) {
		Shader suit = (x, y) -> l.stripes && x % 2 == 1 ? 'p' : 'U';
		Top top = l.top;
		face(BODY, 'F', (x, y) -> switch (top) {
			case TIE, OPEN -> {
				// encolure en V : x 2..5 sur les trois premières lignes, x 3..4 jusqu'à la ligne 4
				boolean wide = y <= 2 && x >= 2 && x <= 5, narrow = y >= 3 && y <= 4 && x >= 3 && x <= 4;
				if (wide || narrow) {
					if (top == Top.TIE) yield x == 3 || x == 4 ? (y == 0 || x == 3 ? 'T' : 't') : 'A';
					if (y <= 1 && (x == 3 || x == 4)) yield y == 0 ? 'S' : 's';
					yield x == 2 || x == 5 ? 'A' : 'a';
				}
				boolean lapel = y <= 2 && (x == 1 || x == 6) || y >= 3 && y <= 4 && (x == 2 || x == 5) || y == 5 && (x == 3 || x == 4);
				if (lapel) yield 'u';
				if ((y == 7 || y == 9) && x == 3) yield 'K';                               // boutons
				if (y == 3 && x == 6 && top == Top.TIE) yield 'A';                          // pochette
				yield y == 11 ? 'u' : suit.at(x, y);
			}
			case SHIRT -> {
				if (y <= 1 && (x == 3 || x == 4)) yield y == 0 ? 'S' : 's';                // col ouvert
				if (y <= 1 && (x == 2 || x == 5)) yield 'u';
				if (y == 10) yield x == 3 || x == 4 ? 'Y' : 'K';                          // ceinture
				if (y == 11) yield 'P';
				if (x == 4 && y % 2 == 0) yield 'u';                                        // boutons
				yield swirl(x, y);
			}
			case WHITE -> {
				if (y <= 1 && (x == 3 || x == 4)) yield y == 0 || x == 3 ? 'T' : 't';      // cravate bleu marine
				if (y <= 1 && (x == 2 || x == 5)) yield 'A';
				if (y == 2 && (x == 3 || x == 4)) yield 'u';
				if (y == 9) yield x == 3 || x == 4 ? 'Y' : 'K';                           // ceinture noire
				if ((x == 2 || x == 5) && (y == 3 || y == 5 || y == 7)) yield 'Y';          // boutons dorés
				yield y >= 10 && (x == 3 || x == 4) ? 'u' : 'U';
			}
		});
		face(BODY, 'B', (x, y) -> switch (top) {
			case SHIRT -> y == 10 ? 'K' : y == 11 ? 'P' : swirl(x + 3, y);
			case WHITE -> y == 9 ? 'K' : y >= 10 && (x == 3 || x == 4) ? 'u' : 'U';
			default -> y >= 9 && (x == 3 || x == 4) ? 'u' : suit.at(x, y);
		});
		for (char f : new char[] {'R', 'L'}) {
			face(BODY, f, (x, y) -> switch (top) {
				case SHIRT -> y == 10 ? 'K' : y == 11 ? 'P' : swirl(x + 5, y);
				case WHITE -> y == 9 ? 'K' : 'U';
				default -> suit.at(x, y);
			});
		}
		face(BODY, 'T', (x, y) -> top == Top.SHIRT ? 'U' : (x == 3 || x == 4) && y >= 2 ? 'A' : suit.at(x, y));
		face(BODY, 'D', (x, y) -> 'P');
	}

	/** Chemise sombre à volutes bleues (commandant, tenue 2). */
	static char swirl(int x, int y) {
		int k = Math.floorMod(x * 2 + y * 3, 7);
		if (k == 0) return 'O';
		if (k == 1 && y % 2 == 0) return 'o';
		return 'U';
	}

	void arms(Look l) {
		for (Part arm : new Part[] {RARM, LARM}) {
			all(arm, (x, y) -> switch (l.top) {
				case SHIRT -> y <= 6 ? swirl(x, y) : y == 7 ? 'u' : y == 11 ? 's' : 'S';       // manches retroussées
				case WHITE -> y <= 8 ? (y == 6 || y == 7 ? (y == 6 ? 'Y' : 'y') : 'U') : y == 9 ? 'A' : y == 11 ? 's' : 'S';
				default -> y <= 8 ? (y == 8 ? 'u' : l.stripes && x % 2 == 1 ? 'p' : 'U') : y == 9 ? 'A' : y == 11 ? 's' : 'S';
			});
			face(arm, 'T', (x, y) -> l.top == Top.SHIRT ? 'U' : 'U');
			face(arm, 'D', (x, y) -> 's');
		}
		// le manteau repose sur le haut des épaules (seconde couche) ; les rabats 3D pendent à l'extérieur
		for (Part sleeve : new Part[] {RSLEEVE, LSLEEVE}) {
			all(sleeve, (x, y) -> y == 0 ? 'C' : '.');
			face(sleeve, 'T', (x, y) -> (x + y) % 4 == 0 ? 'c' : 'C');
			face(sleeve, 'D', (x, y) -> '.');
		}
	}

	void legs(Look l) {
		boolean stripes = l.stripes && l.pants == l.suit;
		for (Part leg : new Part[] {RLEG, LLEG}) {
			all(leg, (x, y) -> {
				if (y >= 9) return y == 11 ? 'b' : 'B';
				if (y == 8) return 'q';
				if (stripes && x % 2 == 1) return 'p';
				return x == 1 && y >= 2 ? 'q' : 'P';                                         // pli du pantalon
			});
			face(leg, 'T', (x, y) -> 'P');
			face(leg, 'D', (x, y) -> 'b');
		}
	}

	// ================================================================== manteau, épaulettes, casquette

	static MakeSkins coatSheet() throws Exception {
		MakeSkins ex = extras(51, 'C', 0xF4F4F2, 'c', 0xCBD1DB, 'L', 0xB7B3D2, 'l', 0x9894B8,
				'G', 0xE2B838, 'g', 0x9A7420, 'Y', 0xFFE27A, 'D', 0x26346E, 'B', 0x9CC8EC,
				'V', 0x5CC0AC, 'v', 0x3E9A8A, 'N', 0x1E2A5A, 'n', 0x141C40, 'w', 0xE2E4E6);
		ex.coat(COAT, 'C', 'c', 'L', 'l', '.', 'L');
		// « JUSTICE » (正義) de la Marine en haut du dos
		int[] back = rect(COAT.upperP(), 'B');
		ex.paint(back[0] + 3, back[1] + 2,
				"DDDDD.D.D.D",
				"..D...DDDDD",
				"D.DDD...D..",
				"D.D...DDDDD",
				"DDDDD.D.D.D");
		// épaulettes : plaque dorée à dessus bleu ciel
		ex.face(PLATE, 'T', "gGGGg", "GBBBG", "GBYBG", "GBBBG", "gGGGg");
		// casquette : calotte blanche (coutures), devant vert d'eau marqué « MARINE » en bleu, visière bleu marine
		ex.all(CROWN, (x, y) -> y == 2 ? 'w' : 'C');
		ex.face(CROWN, 'T', (x, y) -> x == 4 || y == 4 ? 'w' : 'C');
		ex.face(CROWN, 'F', "VVVVVVVVV", "VNVNNVNNV", "vvvvvvvvv");
		ex.face(CROWN, 'D', (x, y) -> 'w');
		ex.all(VISOR, (x, y) -> 'N');
		ex.face(VISOR, 'T', (x, y) -> y == 0 ? 'n' : 'N');
		ex.face(VISOR, 'D', (x, y) -> 'n');
		ex.noise(3);
		ex.write("marine_officer/manteau");
		return ex;
	}

	// ================================================================== œufs d'apparition (48 x 48)

	static final int N = 48;

	/** Une toile 48 x 48 : couleur et numéro de zone par pixel (le contour et les reliefs suivent les zones). */
	static class Egg {
		final int[] col = new int[N * N];
		final int[] zone = new int[N * N];
		int next = 1;

		static boolean egg(int x, int y) {
			double cx = 23.5, cy = 26.0, ry = 20.6, rx = 18.2;
			double dy = (y - cy) / ry;
			double rxe = rx * (1.0 - 0.17 * Math.max(0.0, -dy));
			double dx = (x - cx) / rxe;
			return dx * dx + dy * dy <= 1.0;
		}

		/** Remplit une forme (limitée à l'œuf) : clair en haut à gauche, sombre en bas à droite, moyen ailleurs. */
		void fill(BiPredicate<Integer, Integer> in, int light, int mid, int dark) {
			int z = next++;
			for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
				if (!egg(x, y) || !in.test(x, y)) continue;
				boolean top = !in.test(x, y - 1) || !in.test(x - 1, y);
				boolean bot = !in.test(x, y + 1) || !in.test(x + 1, y) || !in.test(x + 1, y + 1);
				col[y * N + x] = 0xFF000000 | (bot ? dark : top ? light : mid);
				zone[y * N + x] = z;
			}
		}

		/** Fond de l'œuf : dégradé vertical (clair en haut), reflet en diagonale en haut à gauche. */
		void backdrop(int top, int bottom) {
			int z = next++;
			for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
				if (!egg(x, y)) continue;
				float t = y / (float) (N - 1);
				int c = mix(top, bottom, t);
				if (x + y >= 20 && x + y <= 22 && y <= 16) c = lighten(c, 0.35F);
				col[y * N + x] = 0xFF000000 | c;
				zone[y * N + x] = z;
			}
		}

		void dot(int x, int y, int c) {
			if (x < 0 || y < 0 || x >= N || y >= N || zone[y * N + x] == 0) return;
			col[y * N + x] = 0xFF000000 | c;
		}

		void row(int x0, int x1, int y, int c) {
			for (int x = x0; x <= x1; x++) dot(x, y, c);
		}

		/** Contour sombre : autour de l'œuf, et un trait entre deux zones (sur le pixel du dessous / de droite). */
		void outline() {
			int[] out = col.clone();
			for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
				int i = y * N + x;
				if (zone[i] == 0) {
					boolean near = false;
					for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
						int xx = x + d[0], yy = y + d[1];
						if (xx >= 0 && yy >= 0 && xx < N && yy < N && zone[yy * N + xx] != 0) near = true;
					}
					if (near) out[i] = 0xFF0E0E16;
				} else {
					int up = y > 0 ? zone[i - N] : 0, left = x > 0 ? zone[i - 1] : 0;
					if (up != 0 && up != zone[i] || left != 0 && left != zone[i]) out[i] = 0xFF000000 | shade(col[i], 0.55F);
				}
			}
			System.arraycopy(out, 0, col, 0, col.length);
		}

		void write(String name) throws Exception {
			BufferedImage img = new BufferedImage(N, N, BufferedImage.TYPE_INT_ARGB);
			img.setRGB(0, 0, N, N, col, 0, N);
			ImageIO.write(img, "png", new File(ITEMS + name + "_spawn_egg.png"));
			int s = 10;
			BufferedImage big = new BufferedImage(N * s, N * s, BufferedImage.TYPE_INT_ARGB);
			java.awt.Graphics2D g = big.createGraphics();
			g.setColor(new java.awt.Color(0x30, 0x33, 0x3A));
			g.fillRect(0, 0, N * s, N * s);
			for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
				int c = col[y * N + x];
				if ((c >>> 24) == 0) continue;
				g.setColor(new java.awt.Color(c, true));
				g.fillRect(x * s, y * s, s, s);
			}
			g.dispose();
			new File(PREVIEW).mkdirs();
			ImageIO.write(big, "png", new File(PREVIEW + name + "_oeuf_apercu.png"));
		}
	}

	static int mix(int a, int b, float t) {
		int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
		int g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
		int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
		return r << 16 | g << 8 | bl;
	}

	static double sq(double v) {
		return v * v;
	}

	/** Buste commun : manteau blanc sur les épaules, col relevé, costume, chemise et cravate, cou et visage. */
	static void bust(Egg e, int suit, int shirt, int tie, int skin, boolean tieOn) {
		// manteau Justice sur les épaules : blanc, plis gris-bleu
		e.fill((x, y) -> y >= 28 && Math.abs(x - 23.5) <= 11.0 + (y - 28) * 1.7, 0xFFFFFF, 0xEEEFF1, 0xBCC4D2);
		for (int y = 36; y < N; y++) {
			e.dot(11 - (y - 36) / 4, y, 0xC8CFDA);
			e.dot(36 + (y - 36) / 4, y, 0xC8CFDA);
		}
		// col relevé du manteau, derrière la nuque
		e.fill((x, y) -> y >= 25 && y <= 31 && Math.abs(x - 23.5) >= 6 && Math.abs(x - 23.5) <= 11 - (y - 25) * 0.4,
				0xFFFFFF, 0xE6E8EC, 0xB4BCCA);
		// costume : buste qui s'évase vers le bas
		e.fill((x, y) -> y >= 31 && Math.abs(x - 23.5) <= 7.5 + (y - 31) * 0.38, lighten(suit, 0.25F), suit, shade(suit, 0.7F));
		// doublure lavande le long de l'ouverture du manteau
		for (int y = 32; y < N; y++) {
			int hw = (int) (7.5 + (y - 31) * 0.38);
			e.dot((int) Math.floor(23.5 - hw) - 1, y, 0xB7B3D2);
			e.dot((int) Math.ceil(23.5 + hw) + 1, y, 0xB7B3D2);
		}
		// chemise en V
		e.fill((x, y) -> y >= 30 && Math.abs(x - 23.5) <= 3.6 - (y - 30) * 0.32, 0xFFFFFF, shirt, shade(shirt, 0.8F));
		// cou
		e.fill((x, y) -> y >= 25 && y <= 31 && Math.abs(x - 23.5) <= 3.2 - (y > 29 ? (y - 29) * 0.9 : 0), skin, shade(skin, 0.9F), shade(skin, 0.75F));
		if (tieOn) {
			e.fill((x, y) -> y >= 31 && y <= 45 && Math.abs(x - 23.5) <= 1.0 + Math.max(0, y - 35) * 0.12, lighten(tie, 0.25F), tie, shade(tie, 0.7F));
		}
	}

	/** Visage ovale, oreilles ; yeux, sourcils, nez et bouche. */
	static void face(Egg e, int skin, int eyes, int brows, boolean glasses, boolean scar, int mustache) {
		e.fill((x, y) -> sq((x - 14.6) / 1.6) + sq((y - 20.5) / 2.2) <= 1.0, skin, shade(skin, 0.92F), shade(skin, 0.75F));
		e.fill((x, y) -> sq((x - 32.4) / 1.6) + sq((y - 20.5) / 2.2) <= 1.0, skin, shade(skin, 0.92F), shade(skin, 0.75F));
		e.fill((x, y) -> sq((x - 23.5) / 8.2) + sq((y - 19.5) / 9.4) <= 1.0, lighten(skin, 0.15F), skin, shade(skin, 0.82F));
		int dark = shade(skin, 0.6F);
		if (glasses) {
			e.row(17, 30, 20, 0x121216);
			e.row(17, 21, 21, 0x121216);
			e.row(26, 30, 21, 0x121216);
			e.row(18, 20, 22, 0x121216);
			e.row(27, 29, 22, 0x121216);
			e.dot(18, 21, 0x5C6E88);
			e.dot(27, 21, 0x5C6E88);
		} else {
			e.row(18, 21, 19, brows);
			e.row(26, 29, 19, brows);
			e.row(19, 20, 21, 0xF4F4F4);
			e.row(27, 28, 21, 0xF4F4F4);
			e.dot(20, 21, eyes);
			e.dot(27, 21, eyes);
			e.dot(20, 22, shade(eyes, 0.6F));
			e.dot(27, 22, shade(eyes, 0.6F));
			e.row(19, 20, 20, dark);
			e.row(27, 28, 20, dark);
		}
		e.dot(23, 24, dark);
		e.dot(24, 24, shade(skin, 0.8F));
		if (mustache != 0) {
			e.row(20, 27, 25, mustache);
			e.row(21, 26, 26, mustache);
		}
		e.row(22, 25, 26, shade(skin, 0.5F));
		if (scar) {
			for (int i = 0; i < 6; i++) e.dot(26 + i / 2, 17 + i, shade(skin, 0.55F));
		}
	}

	static void eggs() throws Exception {
		// ---- lieutenant : casquette MARINE, costume bleu marine, cravate bleue, cheveux bruns
		Egg lt = new Egg();
		lt.backdrop(0xC4E2F8, 0x7AAEDC);
		bust(lt, 0x22305E, 0xF2F2F0, 0x3A6CC0, 0xEDBE98, true);
		lt.fill((x, y) -> y >= 13 && y <= 24 && Math.abs(x - 23.5) <= 9.5 && Math.abs(x - 23.5) >= 7.0, 0x7A5030, 0x5A3820, 0x3A2414);
		face(lt, 0xEDBE98, 0x2A1E14, 0x3A2414, false, false, 0);
		// calotte blanche (coutures), devant vert d'eau, « MARINE » en bleu, visière bleu marine
		lt.fill((x, y) -> y >= 4 && y <= 15 && sq((x - 23.5) / 11.0) + sq((y - 15.5) / 11.0) <= 1.0, 0xFFFFFF, 0xEEEFF1, 0xBFC6D2);
		lt.fill((x, y) -> y >= 10 && y <= 14 && Math.abs(x - 23.5) <= 9.0 - (14 - y) * 0.5, 0x8CDCCC, 0x5CC0AC, 0x3E9A8A);
		int[][] letters = {{15, 12}, {16, 11}, {17, 12}, {19, 11}, {19, 12}, {20, 11}, {22, 11}, {22, 12}, {23, 11}, {25, 11},
				{25, 12}, {27, 11}, {27, 12}, {28, 11}, {29, 12}, {31, 11}, {31, 12}, {32, 11}};
		for (int[] p : letters) lt.dot(p[0], p[1], 0x1E2A5A);
		lt.fill((x, y) -> y >= 15 && y <= 17 && Math.abs(x - 23.5) <= 11.5 - (y - 15) * 0.6, 0x34488A, 0x1E2A5A, 0x141C40);
		for (int x = 16; x <= 31; x += 5) lt.dot(x, 6, 0xC8CFDA);
		lt.outline();
		lt.write("lieutenant_marine");

		// ---- commandant : cheveux noirs plaqués, balafre, costume vert sombre, cravate rouge
		Egg cm = new Egg();
		cm.backdrop(0x8EB8E4, 0x3E66A8);
		bust(cm, 0x26463A, 0xEEEEEA, 0xB0242A, 0xE2B08A, true);
		face(cm, 0xE2B08A, 0x201814, 0x141214, false, true, 0);
		cm.fill((x, y) -> y >= 4 && y <= 17 && sq((x - 23.5) / 10.2) + sq((y - 15.0) / 10.5) <= 1.0
				&& !(y >= 14 && Math.abs(x - 23.5) <= 6.5 - (y - 14) * 0.2), 0x3A3640, 0x1A181C, 0x0A0A0C);
		for (int y = 6; y <= 14; y++) {
			cm.dot(18 + (y - 6) / 4, y, 0x4A4652);
			cm.dot(25 + (y - 6) / 3, y, 0x4A4652);
			cm.dot(30 - (y - 6) / 5, y, 0x4A4652);
		}
		cm.outline();
		cm.write("commandant_marine");

		// ---- capitaine : longs cheveux bordeaux, costume bordeaux, épaulettes dorées à dessus bleu ciel
		Egg cp = new Egg();
		cp.backdrop(0x5A78B8, 0x1E2E66);
		bust(cp, 0x6E1A2A, 0xF4F0EA, 0x1E1418, 0xF2CCB0, true);
		// cheveux qui tombent sur les épaules (derrière le visage)
		cp.fill((x, y) -> y >= 8 && y <= 33 && Math.abs(x - 23.5) <= 11.5 - Math.max(0, y - 28) * 0.4 && Math.abs(x - 23.5) >= 6.5,
				0xA04060, 0x7A2A44, 0x521A2C);
		face(cp, 0xF2CCB0, 0x3A1A2A, 0x521A2C, false, false, 0);
		cp.fill((x, y) -> y >= 4 && y <= 15 && sq((x - 23.5) / 10.4) + sq((y - 15.0) / 10.8) <= 1.0
				&& !(y >= 13 && Math.abs(x - 23.5) <= 5.0), 0xA04060, 0x7A2A44, 0x521A2C);
		for (int y = 6; y <= 30; y += 2) {
			cp.dot(15, y, 0x9A3A5A);
			cp.dot(32, y, 0x9A3A5A);
		}
		// épaulettes : plaque dorée bombée, dessus bleu ciel, franges
		for (int side = 0; side < 2; side++) {
			int x0 = side == 0 ? 6 : 31;
			cp.fill((x, y) -> y >= 29 && y <= 33 && x >= x0 && x <= x0 + 10, 0xFFE27A, 0xE2B838, 0x9A7420);
			cp.fill((x, y) -> y >= 30 && y <= 32 && x >= x0 + 2 && x <= x0 + 8, 0xC8E4FA, 0x9CC8EC, 0x6E9CC4);
			cp.fill((x, y) -> y >= 34 && y <= 38 && x >= x0 && x <= x0 + 10 && (x - x0) % 2 == 0, 0xFFE27A, 0xE2B838, 0x9A7420);
		}
		cp.outline();
		cp.write("capitaine_marine");
	}
}
