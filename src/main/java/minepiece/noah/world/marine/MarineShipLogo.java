package minepiece.noah.world.marine;

import java.util.Map;

/**
 * Grilles en pixel art du logo de la Marine, préparées avant la pose (d'après les deux images de référence : voiles de
 * l'anime et maquette « Grand Ship Collection ») :
 * - la mouette : deux ailes pleines en arc (épaisses en haut, effilées aux bouts), qui se rejoignent au centre en une
 *   pointe tournée vers le bas ; dessous, une barre horizontale aux bouts relevés, avec un anneau au milieu ;
 * - le mot MARINE en capitales.
 * Lecture : ligne 0 en haut, colonne 0 à gauche du spectateur qui regarde la voile de face (depuis l'avant du navire).
 */
public final class MarineShipLogo {
	private MarineShipLogo() {}

	/** Grande mouette (23 x 9) : basses voiles de misaine et du grand mât. */
	public static final String[] GULL = {
			"...#####.......#####...",
			".#########...#########.",
			"##......###.###......##",
			"#.........#.#.........#",
			"...........#...........",
			".......................",
			"#.........###.........#",
			"###########.###########",
			"..........###..........",
	};

	/** Petite mouette (17 x 7) : huniers et basse voile d'artimon. */
	public static final String[] GULL_SMALL = {
			"..####.....####..",
			".######...######.",
			"##....##.##....##",
			"#......#.#......#",
			"........#........",
			"#......###......#",
			"########.########",
	};

	private static final Map<Character, String[]> FONT = Map.of(
			'M', new String[] {"#...#", "##.##", "#.#.#", "#...#", "#...#"},
			'A', new String[] {".#.", "#.#", "###", "#.#", "#.#"},
			'R', new String[] {"##.", "#.#", "##.", "#.#", "#.#"},
			'I', new String[] {"#", "#", "#", "#", "#"},
			'N', new String[] {"#..#", "##.#", "#.##", "#..#", "#..#"},
			'E', new String[] {"###", "#..", "##.", "#..", "###"});

	/** Le mot MARINE (24 x 5), une colonne vide entre les lettres. */
	public static final String[] MARINE = word("MARINE");

	private static String[] word(String w) {
		StringBuilder[] rows = new StringBuilder[5];
		for (int r = 0; r < 5; r++) rows[r] = new StringBuilder();
		for (int i = 0; i < w.length(); i++) {
			String[] g = FONT.get(w.charAt(i));
			for (int r = 0; r < 5; r++) {
				if (i > 0) rows[r].append('.');
				rows[r].append(g[r]);
			}
		}
		String[] out = new String[5];
		for (int r = 0; r < 5; r++) out[r] = rows[r].toString();
		return out;
	}

	/** Pixel allumé de la grille (hors grille : non). */
	public static boolean on(String[] grid, int col, int row) {
		return row >= 0 && row < grid.length && col >= 0 && col < grid[row].length() && grid[row].charAt(col) == '#';
	}

	public static int width(String[] grid) {
		return grid[0].length();
	}
}
