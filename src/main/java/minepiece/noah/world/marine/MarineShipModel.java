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
 * Modèle 3D d'un navire de la Marine (d'après l'anime et la maquette « Grand Ship Collection »), calculé une seule fois
 * (repère local, avant rotation) : x le long du navire (proue à +x), z en travers, y = 0 au niveau de la mer (l'eau
 * s'arrête en y = -1). Le pont principal est en y = 4 (on marche en y = 5).
 *
 * - coque bleu-vert à traits sombres en biais, rangée de sabords ronds, bandeau bleu marine à hublots carrés, liseré
 *   kaki et garde-corps ; proue effilée, poupe arrondie ;
 * - gaillard d'avant surélevé avec la tourelle aux trois canons, gaillard d'arrière avec la cabine du capitaine (porte,
 *   fenêtres, bureau) et une tourelle tournée vers l'arrière ; escaliers entre les ponts ;
 * - entrepont sous le pont (écoutille et échelle, tonneaux, hamacs) : de l'air, pas de l'eau ;
 * - trois mâts avec vigies vert olive, vergues, voiles blanches bombées vers l'avant : la mouette bleue de la Marine
 *   sur les basses voiles, « MARINE » en lettres bleues sur les huniers ; pavillons blancs en tête de mât.
 * Les barrières et vitres sont raccordées ici (le modèle connaît tous ses voisins).
 */
public final class MarineShipModel {
	public static final int MIN_X = -34;
	public static final int MAX_X = 40;
	public static final int MIN_Y = -6;
	public static final int MAX_Y = 50;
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

	private static final BlockState HULL = Blocks.WARPED_PLANKS.defaultBlockState();
	private static final BlockState STROKE = Blocks.DARK_PRISMARINE.defaultBlockState();
	private static final BlockState NAVY = Blocks.CONCRETE.pick(DyeColor.BLUE).defaultBlockState();
	private static final BlockState KHAKI = Blocks.BIRCH_PLANKS.defaultBlockState();
	private static final BlockState PORTHOLE = Blocks.SMOOTH_SANDSTONE.defaultBlockState();
	private static final BlockState GUNPORT = Blocks.POLISHED_BLACKSTONE.defaultBlockState();
	private static final BlockState DECK = Blocks.OAK_PLANKS.defaultBlockState();
	private static final BlockState RAIL = Blocks.BIRCH_FENCE.defaultBlockState();
	private static final BlockState MAST = Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState();
	private static final BlockState NEST = Blocks.DYED_TERRACOTTA.pick(DyeColor.GREEN).defaultBlockState();
	private static final BlockState SAIL = Blocks.WOOL.pick(DyeColor.WHITE).defaultBlockState();
	private static final BlockState EMBLEM = Blocks.WOOL.pick(DyeColor.BLUE).defaultBlockState();
	private static final BlockState LETTER = Blocks.WOOL.pick(DyeColor.BLUE).defaultBlockState();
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

	/** Poupe (x <= STERN) : gaillard d'arrière surélevé (pont en y = POOP), cabine du capitaine dessous. */
	private static final int STERN = -20, POOP = 10, CABIN_FLOOR = 6;

	/** Pont principal (y du bloc de pont) : tonture, il remonte vers la proue et vers la poupe. */
	static int deck(int x) {
		double t = x / 28.0;
		return 4 + (int) Math.round(x >= 0 ? 3.4 * t * t : 4.0 * t * t);
	}

	/** Haut du bordé : un bloc au-dessus du pont ; pavois plus haut à la proue ; poupe au-dessus du gaillard. */
	private static int sideTop(int x) {
		if (x <= STERN) return POOP + 1;
		return deck(x) + 1 + (x >= 22 ? 1 : 0);
	}

	/** Demi-largeur en plan (à la ligne la plus large) : proue effilée, poupe ronde et pleine. */
	private static double planWidth(int x) {
		if (x >= 0) return 8.4 * (1 - Math.pow(x / 31.0, 2.4));
		return 8.4 * (1 - Math.pow(-x / 30.0, 5.0));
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
		double g = y >= 1 ? 1 - 0.14 * Math.pow((y - 1) / (double) Math.max(1, top - 1), 1.4)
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
		turret(21, deck(21) + 1, 1);
		turret(-25, POOP + 1, -1);
		mast(13, 42, 11, true);
		mast(-1, 47, 12, true);
		mast(-14, 38, 9, false);
		below();
		// équipage
		double[][] spots = {{6, 3}, {6, -3}, {-6, 2}, {-8, -3}, {10, 0}, {-11, 4}};
		for (double[] s : spots) crew.add(new Crew(s[0] + 0.5, deck((int) s[0]) + 1, s[1] + 0.5, false));
		crew.add(new Crew(18.5, deck(18) + 1, 4.5, true));
		crew.add(new Crew(-23.5, POOP + 1, 4.5, true));
	}

	/**
	 * Bordé : bleu-vert à traits sombres en biais sous la flottaison et jusqu'au bandeau, bandeau bleu marine qui suit la
	 * tonture (hublots carrés), liseré kaki, garde-corps ; sabords ronds au milieu, « MARINE » peint près de la proue,
	 * étrave kaki, fenêtres de poupe.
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
					int bandLow = Math.max(2, textZone(x, 3) ? top - 1 : top - 2);   // bandeau bleu marine sous le liseré
					BlockState b;
					if (y == top) b = KHAKI;
					else if (y >= bandLow) {
						b = NAVY;
						if (y == top - 1 && Math.floorMod(x, 4) == 0 && Math.abs(z) > 2) b = PORTHOLE;
						if (x <= -27 && y >= top - 2 && Math.abs(z) <= 4 && Math.floorMod(z, 2) == 1) b = GLASS;   // fenêtres de poupe
					} else {
						b = HULL;
						boolean side = !inHull(x, y, z + 1) || !inHull(x, y, z - 1);
						if (Math.floorMod(y, 2) == 0 && Math.floorMod(x + y * 2, 5) == 0 && !textZone(x, y)) b = STROKE;   // traits sombres en biais
						if (y == 0 && Math.floorMod(x, 3) == 0 && x > -17 && x < HULL_X0 - 1 && Math.abs(z) > 3) b = GUNPORT;   // sabords
						if (side && hullText(x, y, z)) b = NAVY;
					}
					if (z == 0 && x >= 26) b = KHAKI;   // étrave
					set(x, y, z, b);
				}
				// garde-corps sur le liseré
				int top = sideTop(x);
				if (inHull(x, top, z) && (!inHull(x, top, z + 1) || !inHull(x, top, z - 1) || !inHull(x + 1, top, z) || !inHull(x - 1, top, z))) {
					set(x, top + 1, z, RAIL);
				}
			}
		}
		// bec plat à la proue (pointe kaki au niveau du pavois), beaupré
		int by = sideTop(29);
		for (int x = 28; x <= 33; x++)
			for (int z = -2; z <= 2; z++)
				if (Math.abs(z) <= (33 - x) / 2.0 + 0.2) set(x, by, z, x >= 32 ? slab(Blocks.BIRCH_SLAB, SlabType.BOTTOM) : KHAKI);
		by += 1;
		for (int k = 0; k <= 8; k++) set(31 + k, by + k / 2, 0, axis(Blocks.SPRUCE_LOG, Direction.Axis.X));
	}

	/** Lettres peintes sur la coque : 4 rangs (au-dessus de la flottaison, sous le bandeau). */
	private static final Map<Character, String[]> HULL_FONT = Map.of(
			'M', new String[] {"#...#", "##.##", "#.#.#", "#...#"},
			'A', new String[] {".#.", "#.#", "###", "#.#"},
			'R', new String[] {"##.", "#.#", "##.", "#.#"},
			'I', new String[] {"#", "#", "#", "#"},
			'N', new String[] {"#..#", "##.#", "#.##", "#..#"},
			'E', new String[] {"###", "##.", "#..", "###"});
	private static final int HULL_X0 = 4, HULL_ROW0 = 3;

	private static int hullTextWidth() {
		int w = 0;
		for (char c : "MARINE".toCharArray()) w += HULL_FONT.get(c)[0].length() + 1;
		return w - 1;
	}

	/** Zone du mot peint sur la coque (pas de traits sombres dedans, bandeau aminci au-dessus). */
	private static boolean textZone(int x, int y) {
		return x >= HULL_X0 - 1 && x <= HULL_X0 + hullTextWidth() && y <= HULL_ROW0 && y >= 0;
	}

	/** « MARINE » peint en bleu marine sur les deux flancs, près de la proue, lu de chaque côté. */
	private static boolean hullText(int x, int y, int z) {
		int row = HULL_ROW0 - y;
		if (row < 0 || row >= 4 || Math.abs(z) < 3) return false;
		int w = hullTextWidth();
		int col = z > 0 ? x - HULL_X0 : (HULL_X0 + w - 1) - x;   // côté +z : l'avant à droite ; côté -z : l'avant à gauche
		if (col < 0) return false;
		for (char c : "MARINE".toCharArray()) {
			String[] g = HULL_FONT.get(c);
			int gw = g[0].length();
			if (col < gw) return g[row].charAt(col) == '#';
			col -= gw + 1;
			if (col < 0) return false;
		}
		return false;
	}

	/** Pont principal (marches là où il monte), gaillard d'arrière, escaliers, écoutille, lanternes. */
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
				if (x <= STERN && inHull(x, POOP, z) && !edgeAt(x, POOP, z)) set(x, POOP, z, DECK);   // gaillard d'arrière
			}
		// escaliers du pont au gaillard d'arrière, de chaque côté
		int base = deck(STERN + 1);
		for (int k = 0; k <= POOP - base - 1; k++) {
			for (int z : new int[] {-6, -5, 5, 6}) {
				int x = STERN + 4 - k, y = base + 1 + k;
				if (inHull(x, y, z) || inHull(x, y - 1, z)) set(x, y, z, stairs(Blocks.SPRUCE_STAIRS, Direction.WEST, false));
			}
		}
		// écoutille et échelle vers l'entrepont
		fill(4, deck(4), -1, 5, deck(4), 0, AIR);
		for (int y = -3; y <= deck(3); y++) {
			set(2, y, 0, y == deck(2) ? DECK : Blocks.SPRUCE_PLANKS.defaultBlockState());   // poteau qui porte l'échelle
			set(3, y, 0, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.EAST));
		}
		// lanternes posées sur le pont, le long du pavois
		for (int x : new int[] {-12, -3, 8}) {
			set(x, deck(x) + 1, 5, Blocks.LANTERN);
			set(x, deck(x) + 1, -5, Blocks.LANTERN);
		}
	}

	/** Cabine du capitaine sous le gaillard d'arrière : façade bleu marine, fenêtres, porte, bureau. */
	private void cabin() {
		int fx = STERN;
		for (int z = -7; z <= 7; z++)
			for (int y = CABIN_FLOOR + 1; y < POOP; y++) {
				if (!inHull(fx, y, z) || edgeAt(fx, y, z)) continue;
				BlockState b = NAVY;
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

	/** Tourelle à trois canons : dôme gris, fûts tournés vers +x (dir = 1) ou -x (dir = -1). */
	private void turret(int cx, int y, int dir) {
		for (int dx = -3; dx <= 3; dx++)
			for (int dz = -3; dz <= 3; dz++)
				for (int dy = 0; dy <= 3; dy++) {
					double d = Math.hypot(dx, dz) + dy * 0.75;
					if (d <= 3.1) set(cx + dx, y + dy, dz, TURRET);
				}
		for (int dz = -1; dz <= 1; dz++)
			for (int k = 3; k <= 8; k++) set(cx + dir * k, y + 1, dz * 1, k == 8 ? MUZZLE : BARREL);
		set(cx, y + 4, 0, slab(Blocks.SMOOTH_STONE_SLAB, SlabType.BOTTOM));
	}

	/**
	 * Mât : fût, vigie, deux vergues et deux voiles bombées vers l'avant (basse voile à la mouette, hunier « MARINE »
	 * si text), pavillon en tête.
	 */
	private void mast(int mx, int top, int hw, boolean text) {
		for (int y = -4; y <= top; y++) set(mx, y, 0, axis(Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.Y));
		int deckY = deck(mx) + 1;
		int nest = deckY + (int) ((top - deckY) * 0.62);
		// vigie : coupe octogonale vert olive
		for (int dx = -2; dx <= 2; dx++)
			for (int dz = -2; dz <= 2; dz++) {
				if (Math.abs(dx) + Math.abs(dz) > 3) continue;
				if (dx == 0 && dz == 0) continue;
				set(mx + dx, nest, dz, NEST);
				if (Math.abs(dx) == 2 || Math.abs(dz) == 2 || Math.abs(dx) + Math.abs(dz) == 3) set(mx + dx, nest + 1, dz, NEST);
			}
		// basse voile (sous la vigie) et hunier (au-dessus)
		sail(mx, nest - 2, deckY + 4, hw, 0);
		sail(mx, top - 3, nest + 3, hw, text ? 1 : 2);
		// pavillon blanc
		for (int k = 1; k <= 3; k++)
			for (int y = top - 1; y <= top; y++) set(mx - k, y, 0, k == 2 && y == top ? EMBLEM : SAIL);
	}

	/** Voile entre la vergue (y = yTop) et le bas (yBot), largeur 2 hw + 1, bombée vers +x ; motif : 0 mouette, 1 texte. */
	private void sail(int mx, int yTop, int yBot, int hw, int motif) {
		// vergue
		for (int z = -hw - 1; z <= hw + 1; z++) set(mx + 1, yTop + 1, z, axis(Blocks.SPRUCE_LOG, Direction.Axis.Z));
		int h = yTop - yBot;
		for (int y = yBot; y <= yTop; y++) {
			int prev = Integer.MIN_VALUE;
			for (int z = -hw; z <= hw; z++) {
				double sz = Math.sin(Math.PI * (z + hw + 0.5) / (2 * hw + 1)), sy = Math.sin(Math.PI * (yTop - y + 0.5) / (h + 1));
				int b = (int) Math.round(2.2 * sz * Math.sqrt(sy));
				int x = mx + 1 + b;
				boolean mark = motif == 0 ? gull(z, y - yBot, hw, h) : motif == 1 && letter(z, y - yBot, hw, h);
				set(x, y, z, mark ? EMBLEM : SAIL);
				if (prev != Integer.MIN_VALUE && prev != x) set(prev, y, z, SAIL);   // pas de trou entre deux plis
				prev = x;
			}
		}
	}

	/**
	 * Mouette de la Marine : deux ailes en arcs plats côte à côte (les pointes intérieures se rejoignent au centre), une
	 * tige qui descend, une barre aux bouts recourbés en dessous (coordonnées dans la voile).
	 */
	private static boolean gull(int z, int y, int hw, int h) {
		double u = (double) -z / (hw * 0.95), v = (y - h * 0.55) / (h * 0.42);   // vu de face : la gauche du spectateur est +z
		for (int s = -1; s <= 1; s += 2) {
			double cx = s * 0.5, cy = -0.15;
			double dx = (u - cx) / 0.52, dy = (v - cy) / 0.6;
			double r = Math.hypot(dx, dy), ang = Math.toDegrees(Math.atan2(dy, dx));
			if (Math.abs(r - 1) < 0.16 && ang > 12 && ang < 168) return true;                            // aile
		}
		if (Math.abs(u) < 0.06 && v < 0.35 && v > -0.85) return true;                                        // tige
		if (Math.abs(v + 0.62) < 0.09 && Math.abs(u) < 0.34) return true;                                    // barre
		for (int s = -1; s <= 1; s += 2) {
			double r = Math.hypot((u - s * 0.42) / 0.12, (v + 0.62) / 0.2);
			if (Math.abs(r - 1) < 0.4 && s * u > 0.38) return true;                                          // bouts recourbés
		}
		return false;
	}

	private static final Map<Character, String[]> FONT = Map.of(
			'M', new String[] {"#...#", "##.##", "#.#.#", "#...#", "#...#"},
			'A', new String[] {"###", "#.#", "###", "#.#", "#.#"},
			'R', new String[] {"##.", "#.#", "##.", "#.#", "#.#"},
			'I', new String[] {"#", "#", "#", "#", "#"},
			'N', new String[] {"#.#", "###", "###", "#.#", "#.#"},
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

	/** « MARINE » centré sur la voile, lu de face (de +x : la gauche du spectateur est +z). */
	private static boolean letter(int z, int y, int hw, int h) {
		return glyph(textWidth() / 2 - z, (h / 2 + 2) - y);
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
			set(x, 1, 3, Blocks.WOOL.pick(DyeColor.WHITE).defaultBlockState());
			set(x, 1, -3, Blocks.WOOL.pick(DyeColor.WHITE).defaultBlockState());
			set(x, 2, 0, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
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
