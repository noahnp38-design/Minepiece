package minepiece.noah.world.marine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;

/**
 * Modèle 3D d'un navire de guerre de la Marine (d'après la maquette « Grand Ship Collection » : coque violet-bleu
 * foncé, voiles blanches à la mouette et au mot « MARINE »), calculé une seule fois (repère local, avant rotation) : x le
 * long du navire (proue à +x), z en travers, y = 0 au niveau de la mer (l'eau s'arrête en y = -1). Le pont principal est
 * en y = 6 (on marche en y = 7) : franc-bord haut, comme sur la maquette.
 *
 * - coque ventrue violet-bleu foncé en bordages (joints sombres en quinconce), liseré lavande, rangée de sabords carrés,
 *   proue ronde et haute, garde-corps ;
 * - gros canon gris à deux fûts sur une barbette ronde à la proue, au-dessus de l'étrave ;
 * - château arrière haut, flancs et tableau percés de deux rangées de fenêtres sombres encadrées de lavande, cabine du
 *   capitaine dessous (porte, bureau), escaliers entre les ponts ;
 * - entrepont sous le pont (écoutille et échelle, tonneaux, hamacs) : de l'air, pas de l'eau ;
 * - trois mâts couleur bois clair, hunes, vergues brunes, deux ou trois voiles blanches bombées vers l'avant par mât :
 *   la mouette de la Marine et « MARINE » en bleu sur les grandes voiles ; flammes bleu clair en tête de mât.
 * Les barrières et vitres sont raccordées ici (le modèle connaît tous ses voisins).
 */
public final class MarineShipModel {
	public static final int MIN_X = -34;
	public static final int MAX_X = 40;
	public static final int MIN_Y = -6;
	public static final int MAX_Y = 56;
	public static final int MIN_Z = -15;
	public static final int MAX_Z = 15;
	private static final int SX = MAX_X - MIN_X + 1;
	private static final int SY = MAX_Y - MIN_Y + 1;
	private static final int SZ = MAX_Z - MIN_Z + 1;

	/** Un Marine de l'équipage (gunner : tireur). */
	public record Crew(double x, double y, double z, boolean gunner) {}

	private static MarineShipModel instance;

	private final List<BlockState> palette = new ArrayList<>();
	private final Map<BlockState, Short> index = new HashMap<>();
	private final short[] cells = new short[SX * SY * SZ];
	private final List<Crew> crew = new ArrayList<>();

	public static synchronized MarineShipModel get() {
		if (instance == null) {
			instance = new MarineShipModel();
		}
		return instance;
	}

	private MarineShipModel() {
		palette.add(null);   // 0 = rien (on laisse l'eau ou l'air d'origine)
		build();
		connect();
	}

	// ------------------------------------------------------------------ accès

	/** Bloc du modèle en (x, y, z) local, ou null (rien à poser). */
	public BlockState at(int x, int y, int z) {
		if (x < MIN_X || x > MAX_X || y < MIN_Y || y > MAX_Y || z < MIN_Z || z > MAX_Z) {
			return null;
		}
		return palette.get(cells[idx(x, y, z)]);
	}

	public List<Crew> crew() {
		return crew;
	}

	private static int idx(int x, int y, int z) {
		return ((y - MIN_Y) * SZ + (z - MIN_Z)) * SX + (x - MIN_X);
	}

	private void set(int x, int y, int z, BlockState s) {
		if (x < MIN_X || x > MAX_X || y < MIN_Y || y > MAX_Y || z < MIN_Z || z > MAX_Z) {
			return;
		}
		short i = index.computeIfAbsent(s, k -> {
			palette.add(k);
			return (short) (palette.size() - 1);
		});
		cells[idx(x, y, z)] = i;
	}

	private void set(int x, int y, int z, Block b) {
		set(x, y, z, b.defaultBlockState());
	}

	private void fill(int x0, int y0, int z0, int x1, int y1, int z1, BlockState s) {
		for (int y = Math.min(y0, y1); y <= Math.max(y0, y1); y++)
			for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++)
				for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++) set(x, y, z, s);
	}

	// ------------------------------------------------------------------ palette

	/** Coque : violet-bleu foncé (terre cuite bleue), joints sombres. */
	private static final BlockState HULL = Blocks.DYED_TERRACOTTA.pick(DyeColor.BLUE).defaultBlockState();
	private static final BlockState SEAM = Blocks.POLISHED_BLACKSTONE.defaultBlockState();
	/** Liseré, cadres des fenêtres : lavande (terre cuite bleu clair). */
	private static final BlockState RIM = Blocks.DYED_TERRACOTTA.pick(DyeColor.LIGHT_BLUE).defaultBlockState();
	private static final BlockState GUNPORT = Blocks.CONCRETE.pick(DyeColor.BLACK).defaultBlockState();
	private static final BlockState WINDOW = Blocks.STAINED_GLASS.pick(DyeColor.BLACK).defaultBlockState();
	private static final BlockState DECK = Blocks.OAK_PLANKS.defaultBlockState();
	private static final BlockState RAIL = Blocks.DARK_OAK_FENCE.defaultBlockState();
	private static final BlockState MAST = axis(Blocks.STRIPPED_OAK_LOG, Direction.Axis.Y);
	private static final BlockState YARD = axis(Blocks.SPRUCE_LOG, Direction.Axis.Z);
	private static final BlockState TOP = slab(Blocks.SPRUCE_SLAB, SlabType.TOP);
	private static final BlockState SAIL = Blocks.WOOL.pick(DyeColor.WHITE).defaultBlockState();
	/** Mouette et lettres « MARINE » : bleu Marine. */
	private static final BlockState MARK = Blocks.CONCRETE.pick(DyeColor.LIGHT_BLUE).defaultBlockState();
	private static final BlockState FLAG = Blocks.WOOL.pick(DyeColor.LIGHT_BLUE).defaultBlockState();
	private static final BlockState TURRET = Blocks.CONCRETE.pick(DyeColor.LIGHT_GRAY).defaultBlockState();
	private static final BlockState BARREL = Blocks.CONCRETE.pick(DyeColor.GRAY).defaultBlockState();
	private static final BlockState MUZZLE = Blocks.CONCRETE.pick(DyeColor.BLACK).defaultBlockState();
	private static final BlockState GLASS = Blocks.GLASS_PANE.defaultBlockState();
	private static final BlockState AIR = Blocks.AIR.defaultBlockState();

	private static BlockState stairs(Block b, Direction d, boolean top) {
		return b.defaultBlockState().setValue(StairBlock.FACING, d).setValue(StairBlock.HALF, top ? Half.TOP : Half.BOTTOM);
	}

	private static BlockState slab(Block b, SlabType t) {
		return b.defaultBlockState().setValue(SlabBlock.TYPE, t);
	}

	private static BlockState axis(Block b, Direction.Axis a) {
		return b.defaultBlockState().setValue(BlockStateProperties.AXIS, a);
	}

	// ------------------------------------------------------------------ forme de la coque

	/** Poupe (x <= STERN) : château arrière haut (pont en y = POOP), cabine du capitaine dessous. */
	private static final int STERN = -19, POOP = 14, CABIN_FLOOR = 8;

	/** Pont principal (y du bloc de pont) : tonture, il remonte vers la proue et vers la poupe. */
	static int deck(int x) {
		double t = x / 28.0;
		return 6 + (int) Math.round(x >= 0 ? 3.4 * t * t : 4.0 * t * t);
	}

	/** Haut du bordé : un bloc au-dessus du pont ; pavois plus haut à la proue ; poupe au-dessus du château. */
	private static int sideTop(int x) {
		if (x <= STERN) return POOP + 1;
		return deck(x) + 1 + (x >= 20 ? 1 : 0);
	}

	/** Demi-largeur en plan (à la ligne la plus large) : proue ronde et pleine, poupe large et carrée. */
	private static double planWidth(int x) {
		if (x >= 0) return 8.6 * (1 - Math.pow(x / 31.0, 3.0));
		return 8.6 * (1 - Math.pow(-x / 31.0, 6.0));
	}

	/** Quille : elle remonte vers les deux bouts (coque en banane). */
	private static double keel(int x) {
		return -5.4 + 4.6 * Math.pow(Math.abs(x) / 30.0, 2.4);
	}

	/** Flancs bombés : coque la plus large juste au-dessus de la flottaison (y = 1), rentrée vers le haut, fond arrondi. */
	private static boolean inHull(int x, int y, int z) {
		double hw = planWidth(x);
		if (hw <= 0.4) return false;
		int top = sideTop(x);
		double kb = keel(x);
		if (y > top || y < kb) return false;
		double g = y >= 1 ? 1 - 0.12 * Math.pow((y - 1) / (double) Math.max(1, top - 1), 1.4)
				: Math.sqrt(Math.max(0, 1 - Math.pow((1 - y) / (1 - kb + 0.8), 2)));
		return Math.abs(z) <= hw * g + 0.25;
	}

	private static boolean edgeAt(int x, int y, int z) {
		return !inHull(x, y, z + 1) || !inHull(x, y, z - 1) || !inHull(x + 1, y, z) || !inHull(x - 1, y, z);
	}

	// ------------------------------------------------------------------ construction

	private void build() {
		hull();
		decks();
		cabin();
		cannon(20, deck(20) + 1);
		mast(13, 46, new int[][] {{13, 12, 2}, {10, 8, 1}, {7, 4, 0}});
		mast(-1, 51, new int[][] {{13, 12, 2}, {11, 9, 1}, {8, 5, 0}});
		mast(-13, 38, new int[][] {{10, 10, 1}, {8, 6, 0}});
		below();
		// équipage
		double[][] spots = {{6, 3}, {6, -3}, {-6, 2}, {-8, -3}, {10, 0}, {-11, 4}};
		for (double[] s : spots) crew.add(new Crew(s[0] + 0.5, deck((int) s[0]) + 1, s[1] + 0.5, false));
		crew.add(new Crew(17.5, deck(17) + 1, 4.5, true));
		crew.add(new Crew(-24.5, POOP + 1, 4.5, true));
	}

	/**
	 * Bordé violet-bleu foncé en bordages (joints sombres en quinconce), liseré lavande au sommet, rangée de sabords
	 * carrés sous le liseré ; grille de fenêtres bleues encadrées de lavande sur les flancs et le tableau du château
	 * arrière ; garde-corps sur le liseré.
	 */
	private void hull() {
		for (int x = MIN_X; x <= MAX_X; x++) {
			for (int z = MIN_Z; z <= MAX_Z; z++) {
				for (int y = MIN_Y; y <= MAX_Y; y++) {
					if (!inHull(x, y, z)) continue;
					boolean shell = !inHull(x + 1, y, z) || !inHull(x - 1, y, z) || !inHull(x, y, z + 1) || !inHull(x, y, z - 1)
							|| !inHull(x, y - 1, z);
					if (!shell) {
						set(x, y, z, AIR);   // intérieur : de l'air (jamais l'eau de la mer)
						continue;
					}
					int top = sideTop(x);
					BlockState b = HULL;
					// bordages : un joint horizontal tous les 3 rangs, joints verticaux décalés d'un rang sur l'autre
					int course = Math.floorDiv(y, 3);
					if (Math.floorMod(y, 3) == 0 || Math.floorMod(x + Math.floorMod(course, 2) * 4, 8) == 0) b = SEAM;
					if (y == top || y == top - 1 && x > STERN) b = RIM;
					// sabords carrés sous le liseré, au milieu du navire
					if (y == top - 2 && x > STERN + 2 && x < 19 && Math.floorMod(x, 4) == 1 && Math.abs(z) > 3) b = GUNPORT;
					if (x > STERN + 2 && x < 19 && y == top - 2 && Math.floorMod(x, 4) != 1 && Math.abs(z) > 3) b = HULL;
					// château arrière : deux rangées de fenêtres bleues (2 blocs de large) dans un cadre lavande, sur les
					// flancs et sur le tableau
					if (x <= STERN && y >= CABIN_FLOOR && y <= POOP) {
						boolean row = y == CABIN_FLOOR + 2 || y == CABIN_FLOOR + 4;
						boolean side = Math.abs(z) > 3;
						boolean win = row && (side ? Math.floorMod(x, 3) != 0 && x < STERN - 1 && x > -31
								: x <= -30 && Math.floorMod(z, 3) != 0);
						b = win ? WINDOW : RIM;
					}
					set(x, y, z, b);
				}
				// garde-corps sur le liseré
				int top = sideTop(x);
				if (inHull(x, top, z) && (!inHull(x, top, z + 1) || !inHull(x, top, z - 1) || !inHull(x + 1, top, z) || !inHull(x - 1, top, z))) {
					set(x, top + 1, z, RAIL);
				}
			}
		}
	}

	/** Pont principal (marches là où il monte), château arrière, escaliers, écoutille, lanternes. */
	private void decks() {
		for (int x = MIN_X; x <= MAX_X; x++)
			for (int z = MIN_Z; z <= MAX_Z; z++) {
				int d = x <= STERN ? CABIN_FLOOR : deck(x);
				if (inHull(x, d, z) && !edgeAt(x, d, z)) {
					BlockState surf = DECK;
					if (x > 0 && x > STERN && deck(x) > deck(x - 1)) surf = stairs(Blocks.OAK_STAIRS, Direction.EAST, false);
					if (x < 0 && x > STERN && deck(x) > deck(x + 1)) surf = stairs(Blocks.OAK_STAIRS, Direction.WEST, false);
					set(x, d, z, surf);
					for (int y = d + 1; y < sideTop(x); y++) set(x, y, z, AIR);
				}
				if (x <= STERN && inHull(x, POOP, z) && !edgeAt(x, POOP, z)) set(x, POOP, z, DECK);   // château arrière
			}
		// escaliers du pont au château arrière, de chaque côté : la dernière marche arrive au niveau du château
		for (int k = 0; ; k++) {
			int x = STERN + 1 + k, y = POOP - k;
			if (y <= deck(x)) break;
			for (int z : new int[] {-6, -5, 5, 6}) set(x, y, z, stairs(Blocks.SPRUCE_STAIRS, Direction.WEST, false));
		}
		// écoutille et échelle vers l'entrepont
		fill(4, deck(4), -1, 5, deck(4), 0, AIR);
		for (int y = -3; y <= deck(3); y++) {
			set(2, y, 0, y == deck(2) ? DECK : Blocks.SPRUCE_PLANKS.defaultBlockState());   // poteau qui porte l'échelle
			set(3, y, 0, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.EAST));
		}
		// lanternes posées sur le pont, le long du pavois
		for (int x : new int[] {-10, -4, 8}) {
			set(x, deck(x) + 1, 5, Blocks.LANTERN);
			set(x, deck(x) + 1, -5, Blocks.LANTERN);
		}
		// lanternes aux coins du château arrière
		set(-31, POOP + 1, 4, Blocks.LANTERN);
		set(-31, POOP + 1, -4, Blocks.LANTERN);
	}

	/** Cabine du capitaine sous le château arrière : cloison lavande, fenêtres, porte, bureau. */
	private void cabin() {
		int fx = STERN;
		for (int z = -8; z <= 8; z++)
			for (int y = CABIN_FLOOR + 1; y < POOP; y++) {
				if (!inHull(fx, y, z) || edgeAt(fx, y, z)) continue;
				BlockState b = RIM;
				if (Math.abs(z) == 3 && y == CABIN_FLOOR + 2) b = GLASS;
				if (z == 0 && y <= CABIN_FLOOR + 2) b = AIR;
				set(fx, y, z, b);
			}
		set(fx, CABIN_FLOOR + 1, 0, Blocks.SPRUCE_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.WEST)
				.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER).setValue(DoorBlock.HINGE, DoorHingeSide.LEFT));
		set(fx, CABIN_FLOOR + 2, 0, Blocks.SPRUCE_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.WEST)
				.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER).setValue(DoorBlock.HINGE, DoorHingeSide.LEFT));
		set(fx + 1, CABIN_FLOOR + 3, 3, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
		// bureau, carte, coffre
		set(-25, CABIN_FLOOR + 1, 0, Blocks.CARTOGRAPHY_TABLE);
		set(-24, CABIN_FLOOR + 1, 0, stairs(Blocks.SPRUCE_STAIRS, Direction.WEST, false));
		set(-24, CABIN_FLOOR + 1, -3, Blocks.BARREL);
		set(-23, CABIN_FLOOR + 3, 0, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
	}

	/**
	 * Gros canon de proue : barbette ronde lavande qui monte du pont, tourelle grise en dôme posée dessus, deux longs fûts
	 * gris qui passent au-dessus de l'étrave.
	 */
	private void cannon(int cx, int y) {
		int top = 11;   // dessus de la barbette : au-dessus du bastingage de la proue
		for (int dx = -3; dx <= 3; dx++)
			for (int dz = -3; dz <= 3; dz++) {
				double r = Math.hypot(dx, dz);
				for (int yy = y; yy <= top; yy++) {
					if (r <= 3.2) set(cx + dx, yy, dz, yy == top ? BARREL : (r > 2.3 ? RIM : AIR));   // barbette creuse
				}
				for (int dy = 1; dy <= 3; dy++)
					if (r + (dy - 1) * 0.9 <= 2.7) set(cx + dx, top + dy, dz, TURRET);   // tourelle
			}
		// porte dans la barbette (côté arrière) pour y entrer
		set(cx - 3, y, 0, AIR);
		set(cx - 3, y + 1, 0, AIR);
		for (int dz : new int[] {-1, 1})
			for (int k = 2; k <= 8; k++) set(cx + k, top + 2, dz, k == 8 ? MUZZLE : BARREL);
		set(cx - 1, top + 4, 0, slab(Blocks.SMOOTH_STONE_SLAB, SlabType.BOTTOM));
	}

	/**
	 * Mât : fût bois clair, voiles empilées (chaque voile : {demi-largeur, hauteur, motif}, motif 2 = mouette + « MARINE »,
	 * 1 = mouette, 0 = unie), vergue brune et hune au-dessus de la basse voile, flamme bleu clair en tête.
	 */
	private void mast(int mx, int top, int[][] sails) {
		for (int y = -4; y <= top; y++) set(mx, y, 0, MAST);
		int y = deck(mx) + 4;
		for (int i = 0; i < sails.length; i++) {
			int hw = sails[i][0], h = sails[i][1];
			sail(mx, y + h, y, hw, sails[i][2]);
			if (i == 0) {
				// hune : petite plate-forme au-dessus de la basse voile
				for (int dx = -1; dx <= 1; dx++)
					for (int dz = -2; dz <= 2; dz++) if (dx != 0 || dz != 0) set(mx + dx, y + h + 2, dz, TOP);
			}
			y += h + 3;
		}
		// flamme bleu clair qui flotte vers l'avant
		for (int k = 1; k <= 5; k++) {
			set(mx + k, top, 0, FLAG);
			if (k <= 3) set(mx + k, top - 1, 0, FLAG);
		}
	}

	/** Voile entre la vergue (y = yTop) et le bas (yBot), largeur 2 hw + 1, bombée vers +x. */
	private void sail(int mx, int yTop, int yBot, int hw, int motif) {
		// vergue brune
		for (int z = -hw - 1; z <= hw + 1; z++) set(mx + 1, yTop + 1, z, YARD);
		int h = yTop - yBot;
		for (int y = yBot; y <= yTop; y++) {
			int prev = Integer.MIN_VALUE;
			for (int z = -hw; z <= hw; z++) {
				double sz = Math.sin(Math.PI * (z + hw + 0.5) / (2 * hw + 1)), sy = Math.sin(Math.PI * (yTop - y + 0.5) / (h + 1));
				int b = (int) Math.round(2.2 * sz * Math.sqrt(sy));
				int x = mx + 1 + b;
				// motif vu de face (de +x : la gauche du spectateur est +z) ; row = rang depuis le haut de la voile
				int col = hw - z, row = yTop - y;
				boolean mark = switch (motif) {
					case 2 -> gull(col - (hw - 8), row - 1) || glyph(col - (hw - textWidth() / 2), row - 7);
					case 1 -> gull(col - (hw - 8), row - (h - 3) / 2);
					default -> false;
				};
				set(x, y, z, mark ? MARK : SAIL);
				if (prev != Integer.MIN_VALUE && prev != x) set(prev, y, z, SAIL);   // pas de trou entre deux plis
				prev = x;
			}
		}
	}

	/** Mouette de la Marine (17 x 4) : deux ailes en arcs qui se rejoignent au centre, pointes tombantes. */
	private static final String[] GULL = {
			"..#####...#####..",
			".##...##.##...##.",
			"##.....###.....##",
			"#...............#"};

	private static boolean gull(int col, int row) {
		return row >= 0 && row < GULL.length && col >= 0 && col < GULL[0].length() && GULL[row].charAt(col) == '#';
	}

	private static final Map<Character, String[]> FONT = Map.of(
			'M', new String[] {"#...#", "##.##", "#.#.#", "#...#", "#...#"},
			'A', new String[] {"###", "#.#", "###", "#.#", "#.#"},
			'R', new String[] {"##.", "#.#", "##.", "#.#", "#.#"},
			'I', new String[] {"#", "#", "#", "#", "#"},
			'N', new String[] {"#..#", "##.#", "#.##", "#..#", "#..#"},
			'E', new String[] {"###", "#..", "##.", "#..", "###"});

	private static int textWidth() {
		int w = 0;
		for (char c : "MARINE".toCharArray()) w += FONT.get(c)[0].length() + 1;
		return w - 1;
	}

	/** Pixel (col, row) du mot « MARINE » (col depuis la gauche, row depuis le haut). */
	private static boolean glyph(int col, int row) {
		if (col < 0 || row < 0 || row >= 5) return false;
		for (char c : "MARINE".toCharArray()) {
			String[] g = FONT.get(c);
			int gw = g[0].length();
			if (col < gw) return g[row].charAt(col) == '#';
			col -= gw + 1;
			if (col < 0) return false;
		}
		return false;
	}

	/** Entrepont : plancher, tonneaux, hamacs, lanternes. */
	private void below() {
		for (int x = -18; x <= 14; x++)
			for (int z = -6; z <= 6; z++)
				if (inHull(x, -3, z) && !edgeAt(x, -3, z) && inHull(x, -4, z)) set(x, -4, z, Blocks.SPRUCE_PLANKS);
		for (int x : new int[] {-14, -10, 8, 11}) {
			set(x, -3, 4, Blocks.BARREL);
			set(x, -3, -4, Blocks.BARREL);
		}
		for (int x = -8; x <= 4; x += 4) {
			set(x, -3, 3, Blocks.WOOL.pick(DyeColor.WHITE).defaultBlockState());
			set(x, -3, -3, Blocks.WOOL.pick(DyeColor.WHITE).defaultBlockState());
			set(x, deck(x) - 1, 0, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));   // sous le pont
		}
	}

	// ------------------------------------------------------------------ liaisons

	private void connect() {
		Direction[] dirs = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
		for (int y = MIN_Y; y <= MAX_Y; y++) {
			for (int z = MIN_Z; z <= MAX_Z; z++) {
				for (int x = MIN_X; x <= MAX_X; x++) {
					BlockState s = palette.get(cells[idx(x, y, z)]);
					if (s == null || !(s.getBlock() instanceof FenceBlock || s.getBlock() instanceof IronBarsBlock)) {
						continue;
					}
					boolean fence = s.getBlock() instanceof FenceBlock;
					for (Direction d : dirs) {
						BlockState n = at(x + d.getStepX(), y, z + d.getStepZ());
						boolean link = n != null && !n.isAir() && (fence ? n.getBlock() instanceof FenceBlock || n.canOcclude()
								: n.getBlock() instanceof IronBarsBlock || n.canOcclude());
						s = s.setValue(property(d), link);
					}
					set(x, y, z, s);
				}
			}
		}
	}

	private static net.minecraft.world.level.block.state.properties.BooleanProperty property(Direction d) {
		return switch (d) {
			case NORTH -> CrossCollisionBlock.NORTH;
			case EAST -> CrossCollisionBlock.EAST;
			case SOUTH -> CrossCollisionBlock.SOUTH;
			default -> CrossCollisionBlock.WEST;
		};
	}
}
