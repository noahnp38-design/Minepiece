package minepiece.noah.world.marine;

import static minepiece.noah.world.marine.MarineShipShape.CREW;
import static minepiece.noah.world.marine.MarineShipShape.DECK;
import static minepiece.noah.world.marine.MarineShipShape.FORE;
import static minepiece.noah.world.marine.MarineShipShape.FORE_X;
import static minepiece.noah.world.marine.MarineShipShape.HOLD;
import static minepiece.noah.world.marine.MarineShipShape.POOP;
import static minepiece.noah.world.marine.MarineShipShape.POOP_X;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BellAttachType;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.WallSide;

/**
 * Grand navire de guerre de la Marine (d'après l'anime et la maquette « Grand Ship Collection » envoyées par le joueur),
 * calculé une seule fois, bloc par bloc, dans le repère local de {@link MarineShipShape} (proue à +x, y = 0 premier bloc
 * d'air au-dessus de la mer). Environ 65 x 23 blocs, 48 de haut dont 7 sous l'eau.
 *
 * - coque par couches (prismarine sombre sous l'eau, ligne de flottaison bleu marine, flancs cyan, préceinte claire,
 *   pavois, liseré bleu), chanfreins en escaliers, étrave métallique ; symétrique bâbord/tribord ;
 * - gaillard d'avant (plate-forme de tir, grand canon naval, deux sabords latéraux, vigie, ancres) et dunette (cabine
 *   de commandement, barre, balcon arrière, plate-forme supérieure, canons de retraite) ;
 * - pont principal dégagé (canons latéraux, descentes, écoutille, tonneaux, lanternes) ;
 * - trois mâts (pieds, vigies, vergues, haubans, échelles, pavillons), six voiles bombées sur plusieurs couches, bords
 *   irréguliers, plis gris clair, logo et mot MARINE en bleu qui suivent la courbure ;
 * - 19 canons décoratifs ; deux roues à aubes avec tambours ;
 * - trois niveaux intérieurs secs : commandement (dunette), équipage (faux-pont), cale.
 * Les cases null laissent le terrain (l'eau autour et sous la coque) ; l'intérieur de la coque est vidé (air).
 */
public final class MarineShipModel {
	public static final int MIN_X = -36, MAX_X = 36, MIN_Y = -8, MAX_Y = 42, MIN_Z = -15, MAX_Z = 15;
	private static final int SX = MAX_X - MIN_X + 1, SY = MAX_Y - MIN_Y + 1, SZ = MAX_Z - MIN_Z + 1;

	/** Rôle d'un Marine de l'équipage. */
	public enum Role { SOLDIER, GUNNER, OFFICER, CAPTAIN }

	/** Un Marine posé à bord (centre de bloc, y = pieds) ; home : rayon autour duquel il reste. */
	public record Crew(double x, double y, double z, Role role, int home) {}

	/** Coffre ou tonneau à remplir (table chests/navire/&lt;table&gt;). */
	public record Loot(int x, int y, int z, String table) {}

	/** Cadre accroché (facing : direction vers laquelle il regarde, repère local). */
	public record Frame(int x, int y, int z, Direction facing, ItemStack stack) {}

	private static MarineShipModel instance;

	private final List<BlockState> palette = new ArrayList<>();
	private final Map<BlockState, Short> index = new HashMap<>();
	private final short[] cells = new short[SX * SY * SZ];
	private final List<Crew> crew = new ArrayList<>();
	private final List<Loot> loots = new ArrayList<>();
	private final List<Frame> frames = new ArrayList<>();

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
		if (x < MIN_X || x > MAX_X || y < MIN_Y || y > MAX_Y || z < MIN_Z || z > MAX_Z) return null;
		return palette.get(cells[idx(x, y, z)]);
	}

	/** Case à l'abri dans la coque : jamais gorgée d'eau à la pose. */
	public boolean dry(int x, int y, int z) {
		return MarineShipShape.inHull(x, y, z);
	}

	public List<Crew> crew() {
		return crew;
	}

	public List<Loot> loots() {
		return loots;
	}

	public List<Frame> frames() {
		return frames;
	}

	private static int idx(int x, int y, int z) {
		return ((y - MIN_Y) * SZ + (z - MIN_Z)) * SX + (x - MIN_X);
	}

	private void set(int x, int y, int z, BlockState s) {
		if (s == null) {
			if (!(x < MIN_X || x > MAX_X || y < MIN_Y || y > MAX_Y || z < MIN_Z || z > MAX_Z)) cells[idx(x, y, z)] = 0;
			return;
		}
		if (x < MIN_X || x > MAX_X || y < MIN_Y || y > MAX_Y || z < MIN_Z || z > MAX_Z) return;
		short i = index.computeIfAbsent(s, k -> {
			palette.add(k);
			return (short) (palette.size() - 1);
		});
		cells[idx(x, y, z)] = i;
	}

	private void set(int x, int y, int z, Block b) {
		set(x, y, z, b.defaultBlockState());
	}

	/** Pose en (x, y, z) et son reflet en -z (orientations reflétées). */
	private void sym(int x, int y, int z, BlockState s) {
		set(x, y, z, s);
		if (z != 0) set(x, y, -z, s == null ? null : s.mirror(Mirror.LEFT_RIGHT));
	}

	private void sym(int x, int y, int z, Block b) {
		sym(x, y, z, b.defaultBlockState());
	}

	private void fill(int x0, int y0, int z0, int x1, int y1, int z1, BlockState s) {
		for (int y = Math.min(y0, y1); y <= Math.max(y0, y1); y++)
			for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++)
				for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++) set(x, y, z, s);
	}

	private void symFill(int x0, int y0, int z0, int x1, int y1, int z1, BlockState s) {
		for (int y = Math.min(y0, y1); y <= Math.max(y0, y1); y++)
			for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++)
				for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++) sym(x, y, z, s);
	}

	private boolean empty(int x, int y, int z) {
		return at(x, y, z) == null;
	}

	// ------------------------------------------------------------------ palette (peu de matériaux, ton militaire)

	// coque
	private static final BlockState DARK = Blocks.DARK_PRISMARINE.defaultBlockState();
	private static final BlockState PRIS_BRICKS = Blocks.PRISMARINE_BRICKS.defaultBlockState();
	private static final BlockState CYAN_TC = Blocks.DYED_TERRACOTTA.pick(DyeColor.CYAN).defaultBlockState();
	private static final BlockState CYAN_CC = Blocks.CONCRETE.pick(DyeColor.CYAN).defaultBlockState();
	private static final BlockState GREY_BLUE = Blocks.DYED_TERRACOTTA.pick(DyeColor.LIGHT_BLUE).defaultBlockState();
	// bordures bleu marine
	private static final BlockState NAVY_TC = Blocks.DYED_TERRACOTTA.pick(DyeColor.BLUE).defaultBlockState();
	private static final BlockState BLUE_CC = Blocks.CONCRETE.pick(DyeColor.BLUE).defaultBlockState();
	// ponts
	private static final BlockState OAK = Blocks.OAK_PLANKS.defaultBlockState();
	private static final BlockState SPRUCE = Blocks.SPRUCE_PLANKS.defaultBlockState();
	private static final BlockState DARK_OAK = Blocks.DARK_OAK_PLANKS.defaultBlockState();
	// renforts
	private static final BlockState METAL = Blocks.POLISHED_DEEPSLATE.defaultBlockState();
	private static final BlockState STONE = Blocks.POLISHED_ANDESITE.defaultBlockState();
	private static final BlockState IRON = Blocks.IRON_BLOCK.defaultBlockState();
	private static final BlockState BARS = Blocks.IRON_BARS.defaultBlockState();
	private static final BlockState RAIL = Blocks.DARK_OAK_FENCE.defaultBlockState();
	private static final BlockState ROPE = Blocks.SPRUCE_FENCE.defaultBlockState();
	// voiles
	private static final BlockState SAIL = Blocks.WOOL.pick(DyeColor.WHITE).defaultBlockState();
	private static final BlockState SAIL_SEAM = Blocks.CONCRETE.pick(DyeColor.WHITE).defaultBlockState();
	private static final BlockState SAIL_SHADE = Blocks.WOOL.pick(DyeColor.LIGHT_GRAY).defaultBlockState();
	private static final BlockState LOGO = Blocks.WOOL.pick(DyeColor.BLUE).defaultBlockState();
	// divers
	private static final BlockState GLASS = Blocks.GLASS_PANE.defaultBlockState();
	/**
	 * Hublots et fenêtres percés dans le bordé : verre plein, au ras de la coque. (Une vitre fine posée dans une coque d'un
	 * bloc se raccordait mal aux marches de la coque, à l'ancre ou à la roue : vitre en L, poteau seul, jour à côté.)
	 */
	private static final BlockState PORTHOLE = Blocks.STAINED_GLASS.pick(DyeColor.LIGHT_BLUE).defaultBlockState();
	private static final BlockState AIR = Blocks.AIR.defaultBlockState();
	private static final BlockState LANTERN = Blocks.LANTERN.defaultBlockState();
	private static final BlockState HANGING = Blocks.LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true);

	private static BlockState stairs(Block b, Direction d, boolean top) {
		return b.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, d)
				.setValue(BlockStateProperties.HALF, top ? Half.TOP : Half.BOTTOM);
	}

	private static BlockState slab(Block b, SlabType t) {
		return b.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, t);
	}

	private static BlockState axis(Block b, Direction.Axis a) {
		return b.defaultBlockState().setValue(BlockStateProperties.AXIS, a);
	}

	private static BlockState facing(Block b, Direction d) {
		return b.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, d);
	}

	/** Trappe ouverte (plaque verticale du côté opposé à d : d pointe hors du support). */
	private static BlockState openTrapdoor(Block b, Direction d) {
		return b.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, d).setValue(BlockStateProperties.OPEN, true);
	}

	private static BlockState trapdoor(Block b, boolean top) {
		return b.defaultBlockState().setValue(BlockStateProperties.HALF, top ? Half.TOP : Half.BOTTOM);
	}

	/** Bouton fixé à un mur, pointant vers d. */
	private static BlockState wallButton(Block b, Direction d) {
		return b.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE, AttachFace.WALL).setValue(BlockStateProperties.HORIZONTAL_FACING, d);
	}

	private static BlockState ladder(Direction d) {
		return Blocks.LADDER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, d);
	}

	// ------------------------------------------------------------------ construction

	/** Mâts : x, pied, vergue basse, vigie, vergue haute, tête. */
	private static final int[][] MASTS = {
			// x, vergue basse, voile basse (bas), vergue haute, voile haute (bas), tête, demi-largeur basse, demi-largeur haute
			{MarineShipShape.FORE_MAST, 23, 12, 34, 26, 36, 12, 9},
			{MarineShipShape.MAIN_MAST, 26, 9, 37, 29, 39, 13, 10},
			{MarineShipShape.MIZZEN_MAST, 22, 12, 31, 25, 33, 10, 8},
	};

	private void build() {
		hull();
		walls();
		rails();
		mainDeck();
		sternCastle();
		bow();
		cannons();
		paddleWheels();
		crewDeck();
		hold();
		command();
		for (int[] m : MASTS) mast(m);
		sails();
		rigging();
		chamfers();
		floorEdges();
		crewAndGuards();
	}

	/**
	 * Planchers du faux-pont et de la cale jusqu'au bordé : là où la coque s'élargit d'un bloc juste au-dessus du plancher,
	 * la case de bordé du plancher (prismarine sombre) affleurait dans la pièce (dalles bleu-vert au pied des murs de
	 * l'armurerie, du dortoir, de la cale). Elle prend le bois du plancher quand son côté extérieur reste couvert (coque ou
	 * chanfrein).
	 */
	private void floorEdges() {
		for (int y : new int[] {HOLD, CREW})
			for (int x = MIN_X + 1; x < MAX_X; x++)
				for (int z = 0; z < MAX_Z; z++) {
					if (!MarineShipShape.shell(x, y, z) || !MarineShipShape.inHull(x, y + 1, z) || MarineShipShape.shell(x, y + 1, z)) continue;
					BlockState hullHere = hullBlock(x, y, z), floor = inside(x, y, z);
					if (at(x, y, z) != hullHere || floor == hullHere) continue;
					boolean covered = true;
					for (Direction d : Direction.Plane.HORIZONTAL) {
						int nx = x + d.getStepX(), nz = z + d.getStepZ();
						if (!MarineShipShape.inHull(nx, y, nz) && empty(nx, y, nz)) covered = false;
					}
					if (covered) sym(x, y, z, floor);
				}
	}

	// ------------------------------------------------------------------ coque

	/** Coque pleine par couches : bordé coloré par bandes, intérieur vidé, planchers des trois niveaux. */
	private void hull() {
		for (int x = MIN_X; x <= MAX_X; x++)
			for (int y = MIN_Y; y <= MAX_Y; y++)
				for (int z = MIN_Z; z <= MAX_Z; z++) {
					if (!MarineShipShape.inHull(x, y, z)) continue;
					if (MarineShipShape.shell(x, y, z)) {
						set(x, y, z, hullBlock(x, y, z));
					} else {
						set(x, y, z, inside(x, y, z));
					}
				}
	}

	/** Bandes de la coque : carène sombre, ligne de flottaison, flancs, préceinte, pavois, liseré bleu marine. */
	private static BlockState hullBlock(int x, int y, int z) {
		if (y == MarineShipShape.top(x)) return BLUE_CC;
		if (x >= 27 && z == 0 && !MarineShipShape.inPlan(x + 1, y, z) && y >= -3 && y <= 3) return METAL;   // éperon de fer à la flottaison
		if (y <= 0) return DARK;
		// bandes claires à la hauteur des ponts : pont principal, gaillard d'avant, dunette
		if (y == 4 || (y == FORE && x >= FORE_X - 1) || (y == POOP && x <= POOP_X + 1)) return PRIS_BRICKS;
		return CYAN_CC;
	}

	/** Les trois niveaux : x couverts. */
	static final int HOLD_X0 = -29, HOLD_X1 = 21, CREW_X0 = -30, CREW_X1 = 28, ROOM_X0 = -30, CAPSTAN_X1 = 28;

	/** Intérieur de la coque : salles (air), planchers, lest plein ailleurs. */
	private static BlockState inside(int x, int y, int z) {
		BlockState solid = hullBlock(x, y, z);
		if (y < HOLD) return DARK;
		if (y <= -1) {
			if (x < HOLD_X0 || x > HOLD_X1) return solid;
			return y == HOLD ? (x <= -11 && x >= -21 ? Blocks.STONE_BRICKS.defaultBlockState() : SPRUCE) : AIR;
		}
		if (y <= 3) {
			if (x < CREW_X0 || x > CREW_X1) return solid;
			return y == CREW ? OAK : AIR;
		}
		if (y == DECK) {
			if (x <= POOP_X) return DARK_OAK;
			return x >= FORE_X ? SPRUCE : OAK;
		}
		if (x >= FORE_X) {
			if (y < FORE) return x <= CAPSTAN_X1 ? AIR : solid;
			return y == FORE ? SPRUCE : AIR;
		}
		if (x <= POOP_X) {
			if (y < POOP) return x >= ROOM_X0 ? AIR : solid;
			return y == POOP ? SPRUCE : AIR;
		}
		return AIR;
	}

	/** Cloisons : façades du gaillard et de la dunette, cloisons du faux-pont, de la cale et du niveau de commandement. */
	private void walls() {
		// façade du gaillard d'avant (porte de 3 au centre)
		wallAcross(FORE_X, DECK + 1, FORE - 1, CYAN_TC, 1, DECK + 2);
		// façade de la dunette : porte au centre, fenêtres
		wallAcross(POOP_X, DECK + 1, POOP - 1, CYAN_CC, 1, DECK + 2);
		for (int z = 3; z <= 4; z++) sym(POOP_X, DECK + 3, z, GLASS);
		// faux-pont
		for (int x : new int[] {-18, -9, 1, 14, 22}) {
			wallAcross(x, CREW + 1, DECK - 1, SPRUCE, 1, DECK - 1);
			for (int y = CREW + 1; y <= DECK - 1; y++) sym(x, y, 2, axis(Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.Y));
		}
		// cale (la prison est fermée par de la pierre taillée)
		for (int x : new int[] {-22, -10, 1, 11}) {
			BlockState m = x == -22 || x == -10 ? Blocks.STONE_BRICKS.defaultBlockState() : SPRUCE;
			wallAcross(x, HOLD + 1, CREW - 1, m, 1, CREW - 1);
			for (int y = HOLD + 1; y <= CREW - 1; y++) sym(x, y, 2, axis(Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.Y));
		}
		// niveau de commandement
		for (int x : new int[] {-22, -26}) {
			wallAcross(x, DECK + 1, POOP - 1, DARK_OAK, 1, POOP - 2);
			for (int y = DECK + 1; y <= POOP - 1; y++) sym(x, y, 2, axis(Blocks.STRIPPED_DARK_OAK_LOG, Direction.Axis.Y));
		}
	}

	/** Cloison en travers à l'abscisse x (cases intérieures seulement), percée au centre (|z| <= door, y <= doorTop). */
	private void wallAcross(int x, int y0, int y1, BlockState m, int door, int doorTop) {
		for (int y = y0; y <= y1; y++) {
			int h = MarineShipShape.half(x, y);
			for (int z = -h + 1; z <= h - 1; z++) {
				if (MarineShipShape.shell(x, y, z)) continue;
				set(x, y, z, Math.abs(z) <= door && y <= doorTop ? AIR : m);
			}
		}
	}

	/** Garde-corps sur le liseré (barrières en bois ; barreaux de fer sur le gaillard d'avant). */
	private void rails() {
		for (int x = MIN_X; x <= MAX_X; x++) {
			int top = MarineShipShape.top(x);
			for (int z = MIN_Z; z <= MAX_Z; z++) {
				if (!MarineShipShape.inHull(x, top, z) || !MarineShipShape.shell(x, top, z)) continue;
				set(x, top + 1, z, x >= FORE_X ? BARS : RAIL);
			}
		}
		// fenêtres des flancs : faux-pont (hublots) et niveau de commandement (armurerie : x = 23, pas derrière l'ancre)
		for (int x : new int[] {-28, -24, -16, -12, -6, -3, 16, 19, 23}) sideWindow(x, 2);
		for (int x : new int[] {-29, -28, -24, -23, -20, -19}) {
			sideWindow(x, DECK + 2);
			sideWindow(x, DECK + 3);
		}
	}

	private void sideWindow(int x, int y) {
		int h = MarineShipShape.half(x, y);
		if (h > 0 && MarineShipShape.shell(x, y, h)) sym(x, y, h, PORTHOLE);
	}

	// ------------------------------------------------------------------ pont principal

	private void mainDeck() {
		// lattes de bois écorcé le long du pont
		for (int x = POOP_X + 1; x < FORE_X; x++)
			for (int z : new int[] {4, 0}) if (!MarineShipShape.shell(x, DECK, z)) sym(x, DECK, z, axis(Blocks.STRIPPED_OAK_LOG, Direction.Axis.X));

		// descentes vers le faux-pont (deux, de part et d'autre de l'axe) : de x = 10 (pont) à x = 6 (faux-pont)
		descent(10, DECK, 3, false);
		symFill(7, DECK + 1, 2, 10, DECK + 1, 2, RAIL);
		symFill(7, DECK + 1, 5, 10, DECK + 1, 5, RAIL);
		symFill(7, DECK + 1, 3, 7, DECK + 1, 4, RAIL);

		// écoutille (trappes) au-dessus du couloir du réfectoire
		fill(-4, DECK, -1, -2, DECK, 1, trapdoor(Blocks.SPRUCE_TRAPDOOR, true));

		// montée au gaillard d'avant : x = 17..18, de |z| = 2 (y = 5) à |z| = 5 (y = 8), limon en x = 16
		sideStair(17, 18, 16, FORE - DECK);
		for (int z = 4; z <= 5; z++) sym(FORE_X, FORE + 1, z, AIR);   // accès sur le gaillard
		for (int z = -3; z <= 3; z++) set(FORE_X, FORE + 1, z, BARS);   // garde-corps du bord avant du gaillard (4 blocs de chute)

		// montée à la dunette : x = -16..-15, de |z| = 2 (y = 5) à |z| = 6 (y = 9), limon en x = -14
		sideStair(-16, -15, -14, POOP - DECK);   // (dernière marche aussi en escalier : pas de saut)
		sym(POOP_X, POOP + 1, 6, AIR);   // accès sur la dunette (garde-corps de façade)
		for (int z = -5; z <= 5; z++) set(POOP_X, POOP + 1, z, RAIL);

		// pieds des mâts, tonneaux, cordages, lanternes sur les garde-corps
		for (int[] m : MASTS) plinth(m[0]);
		for (int x : new int[] {12, 14}) sym(x, DECK + 1, 3, Blocks.BARREL);
		sym(13, DECK + 2, 3, Blocks.BARREL);
		sym(-3, DECK + 1, 6, Blocks.BARREL);
		sym(-2, DECK + 1, 6, Blocks.BARREL);
		sym(-3, DECK + 2, 6, Blocks.BARREL);
		sym(1, DECK + 1, 6, trapdoor(Blocks.DARK_OAK_TRAPDOOR, false));   // rouleaux de cordage
		sym(-9, DECK + 1, 6, trapdoor(Blocks.DARK_OAK_TRAPDOOR, false));
		sym(-8, DECK + 1, 6, trapdoor(Blocks.DARK_OAK_TRAPDOOR, false));
		for (int x : new int[] {-8, 1, 12}) {
			int h = MarineShipShape.half(x, MarineShipShape.top(x));
			sym(x, MarineShipShape.top(x) + 2, h, LANTERN);
		}
	}

	/**
	 * Montée en travers du pont (reflétée) : steps marches de |z| = 2 (y = DECK + 1) vers le bord, en x = x0..x1, limon plein
	 * côté pont (xWall) et main courante continue (poteaux de deux barrières : le haut de l'un rejoint le bas du suivant),
	 * puis palier plein de la dernière marche jusqu'au bordé, garde-corps compris. Tout en bois : avant, le remplissage et
	 * le limon en béton cyan, au milieu du pont, se lisaient comme la coque qui traversait le plancher, et un puits de 2 blocs
	 * restait ouvert entre l'escalier et la coque jusqu'au pont principal (4 à 5 blocs de chute).
	 */
	private void sideStair(int x0, int x1, int xWall, int steps) {
		int topY = DECK + steps, zTop = 1 + steps;
		for (int k = 0; k < steps; k++) {
			int z = 2 + k, y = DECK + 1 + k;
			for (int x = x0; x <= x1; x++) {
				sym(x, y, z, stairs(Blocks.SPRUCE_STAIRS, Direction.SOUTH, false));
				for (int yy = DECK + 1; yy < y; yy++) sym(x, yy, z, SPRUCE);
			}
			for (int yy = DECK + 1; yy <= y; yy++) sym(xWall, yy, z, DARK_OAK);
			sym(xWall, y + 1, z, RAIL);
			if (k < steps - 1) sym(xWall, y + 2, z, RAIL);
		}
		// palier : plein jusqu'au bordé, dessus au niveau de la dernière marche
		for (int x = Math.min(x0, xWall); x <= Math.max(x1, xWall); x++) {
			int inner = MarineShipShape.planHalf(x, topY);
			for (int z = zTop + 1; z < inner; z++) {
				for (int y = DECK + 1; y <= topY; y++) sym(x, y, z, x == xWall ? DARK_OAK : SPRUCE);
				if (x == xWall) sym(x, topY + 1, z, RAIL);
			}
			// bordé plus bas que le palier (tonture) : barrière à hauteur de marche au-dessus de celle du liseré
			if (MarineShipShape.top(x) < topY && (empty(x, topY + 1, inner) || at(x, topY + 1, inner).isAir())) sym(x, topY + 1, inner, RAIL);
		}
	}

	/** Descente de 4 marches vers -x (largeur 2, à |z| = z0..z0+1) depuis le plancher y (marche haute en x). */
	private void descent(int x, int y, int z0, boolean center) {
		for (int k = 0; k < 4; k++) {
			for (int z = z0; z <= z0 + 1; z++) {
				sym(x - k, y - k, z, stairs(Blocks.SPRUCE_STAIRS, Direction.EAST, false));
				for (int yy = y - 3; yy < y - k; yy++) sym(x - k, yy, z, SPRUCE);   // plein sous les marches
				if (k >= 1) sym(x - k, y, z, AIR);                                  // trémie (sur 3 marches : 1,8 de place jusqu'en bas)
				for (int yy = y - k + 1; yy < y; yy++) if (k >= 1) sym(x - k, yy, z, AIR);
			}
		}
		for (int z = z0; z <= z0 + 1; z++) sym(x - 4, y - 4, z, at(x - 4, y - 4, z) == null ? SPRUCE : at(x - 4, y - 4, z));
	}

	/** Pied de mât : croix de rondins et coins en dalles, sur le pont. */
	private void plinth(int mx) {
		for (int dx = -1; dx <= 1; dx++)
			for (int dz = -1; dz <= 1; dz++)
				set(mx + dx, DECK + 1, dz, dx != 0 && dz != 0 ? slab(Blocks.DARK_OAK_SLAB, SlabType.BOTTOM)
						: axis(Blocks.STRIPPED_DARK_OAK_LOG, Direction.Axis.Y));
		for (Direction d : Direction.Plane.HORIZONTAL) {
			int x = mx + d.getStepX() * 2, z = d.getStepZ() * 2;
			if (d != Direction.WEST) set(x, DECK + 1, z, trapdoor(Blocks.IRON_TRAPDOOR, false));
		}
	}

	// ------------------------------------------------------------------ dunette

	private void sternCastle() {
		int floor = POOP;
		// cabine de commandement (passerelle) : x -25..-20, |z| <= 3, murs y 10..12, toit y 13
		for (int x = -25; x <= -20; x++)
			for (int z = -3; z <= 3; z++) {
				boolean wall = x == -25 || x == -20 || Math.abs(z) == 3;
				boolean corner = (x == -25 || x == -20) && Math.abs(z) == 3;
				for (int y = floor + 1; y <= floor + 3; y++) {
					BlockState b = AIR;
					if (wall) {
						if (corner) b = axis(Blocks.STRIPPED_DARK_OAK_LOG, Direction.Axis.Y);
						else if (y == floor + 1) b = CYAN_TC;
						else if (y == floor + 2) b = GLASS;
						else b = BLUE_CC;
					}
					set(x, y, z, b);
				}
				set(x, floor + 4, z, wall ? BLUE_CC : SPRUCE);   // toit : plate-forme supérieure
				if (wall) set(x, floor + 5, z, RAIL);
			}
		// porte (face avant), barre, cloche, table des cartes, lutrin
		door(-20, floor + 1, 0, Blocks.DARK_OAK_DOOR, Direction.EAST);
		set(-22, floor + 1, 0, axis(Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.Y));
		set(-22, floor + 2, 0, openTrapdoor(Blocks.SPRUCE_TRAPDOOR, Direction.WEST));
		set(-23, floor + 3, 0, Blocks.BELL.defaultBlockState().setValue(BlockStateProperties.BELL_ATTACHMENT, BellAttachType.CEILING)
				.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
		set(-24, floor + 1, 2, facing(Blocks.LECTERN, Direction.EAST));
		set(-24, floor + 1, -2, Blocks.CARTOGRAPHY_TABLE);
		set(-21, floor + 3, 2, HANGING);
		// échelle vers la plate-forme supérieure (face arrière, à côté de l'axe : l'étai d'artimon passe au-dessus de l'axe et
		// fermait la sortie en haut)
		set(-25, floor + 2, 2, BLUE_CC);   // (pas de vitre derrière l'échelle : elle doit s'y accrocher)
		for (int y = floor + 1; y <= floor + 4; y++) set(-26, y, 2, ladder(Direction.WEST));
		set(-25, floor + 5, 2, AIR);
		// lanternes sur la dunette
		sym(-18, floor + 2, 6, LANTERN);
		set(-18, floor + 1, 6, RAIL);
		set(-18, floor + 1, -6, RAIL);

		// balcon arrière au niveau de la cabine du capitaine (plancher en y = 4)
		for (int z = -4; z <= 4; z++) {
			int sx = sternX(DECK, z);
			if (sx == Integer.MIN_VALUE) continue;
			for (int x = sx - 2; x <= sx - 1; x++) set(x, DECK, z, slab(Blocks.DARK_OAK_SLAB, SlabType.TOP));
			set(sx - 2, DECK + 1, z, RAIL);
			set(sx - 1, DECK - 1, z, Math.abs(z) % 2 == 0 ? stairs(Blocks.DARK_OAK_STAIRS, Direction.EAST, true) : null);
		}
		for (int z = -4; z <= 4; z += 8) {
			int sx = sternX(DECK, z);
			if (sx != Integer.MIN_VALUE) set(sx - 1, DECK + 1, z, RAIL);
		}
		for (int z : new int[] {-5, 5}) {
			int sx = sternX(DECK, z);
			if (sx != Integer.MIN_VALUE) {
				set(sx - 1, DECK, z, slab(Blocks.DARK_OAK_SLAB, SlabType.TOP));
				set(sx - 1, DECK + 1, z, RAIL);
			}
		}
		// porte du balcon et fenêtres de poupe
		int sx = sternX(DECK + 1, 0);
		door(sx, DECK + 1, 0, Blocks.DARK_OAK_DOOR, Direction.WEST);
		for (int z = 1; z <= 3; z++) {
			for (int y = DECK + 2; y <= DECK + 3; y++) {
				int wx = sternX(y, z);
				if (wx != Integer.MIN_VALUE && MarineShipShape.shell(wx, y, z)) sym(wx, y, z, PORTHOLE);
			}
		}
		set(sx, DECK + 3, 0, PORTHOLE);
	}

	/** Abscisse du bordé arrière (case de coque la plus à l'arrière) à la couche y, colonne z. */
	private static int sternX(int y, int z) {
		for (int x = MarineShipShape.STERN - 1; x <= 0; x++) if (MarineShipShape.inHull(x, y, z)) return x;
		return Integer.MIN_VALUE;
	}

	private void door(int x, int y, int z, Block b, Direction f) {
		set(x, y, z, b.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, f)
				.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER).setValue(BlockStateProperties.DOOR_HINGE, DoorHingeSide.LEFT));
		set(x, y + 1, z, b.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, f)
				.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER).setValue(BlockStateProperties.DOOR_HINGE, DoorHingeSide.LEFT));
	}

	// ------------------------------------------------------------------ gaillard d'avant

	private void bow() {
		int deck = FORE;
		// dalles de la plate-forme de tir autour du canon
		for (int x = FORE_X + 1; x <= 27; x++)
			for (int z = -4; z <= 4; z++)
				if (Math.hypot(x - 23, z) <= 3.6 && !MarineShipShape.shell(x, deck, z) && MarineShipShape.inHull(x, deck, z)) set(x, deck, z, STONE);
		// tourelle : caisson x 21..24, |z| <= 2, y 9..11, toit (vigie) en y 12
		for (int x = 21; x <= 24; x++)
			for (int z = -2; z <= 2; z++) {
				for (int y = deck + 1; y <= deck + 3; y++) {
					boolean edge = Math.abs(z) == 2 || x == 21 || x == 24;
					set(x, y, z, edge ? (y == deck + 2 && Math.abs(z) == 2 && x > 21 && x < 24 ? BARS : STONE) : METAL);
				}
				set(x, deck + 4, z, slab(Blocks.SMOOTH_STONE_SLAB, SlabType.TOP));
				if (Math.abs(z) == 2 || x == 21 || x == 24) set(x, deck + 5, z, BARS);
			}
		set(21, deck + 4, 0, Blocks.SMOOTH_STONE.defaultBlockState());   // appui plein pour le haut de l'échelle
		for (int y = deck + 1; y <= deck + 4; y++) set(20, y, 0, ladder(Direction.WEST));
		set(21, deck + 5, 0, AIR);
		// grand canon naval : tube en croix de x = 25 à 33, frettes, bouche creuse en x = 34 (dépasse l'étrave)
		for (int x = 25; x <= 34; x++) {
			boolean band = x == 26 || x == 29 || x == 32;
			for (int dy = -1; dy <= 1; dy++)
				for (int dz = -1; dz <= 1; dz++) {
					boolean cross = dy == 0 || dz == 0;
					int y = deck + 2 + dy;
					if (x == 34) {
						set(x, y, dz, dy == 0 && dz == 0 ? AIR : METAL);
					} else if (dy == 0 && dz == 0) {
						set(x, y, dz, x >= 32 ? AIR : axis(Blocks.POLISHED_BASALT, Direction.Axis.X));
					} else if (cross) {
						set(x, y, dz, band ? METAL : Blocks.DEEPSLATE_TILES.defaultBlockState());
					} else if (band) {
						set(x, y, dz, METAL);
					} else if (x <= 29) {
						set(x, y, dz, AIR);
					}
				}
		}
		// ancres pendues aux bossoirs (x = 27), chaîne, jas, verge, bras et pattes
		for (int z = 4; z <= 6; z++) sym(27, deck + 1, z, axis(Blocks.STRIPPED_DARK_OAK_LOG, Direction.Axis.Z));
		for (int y = DECK + 2; y <= deck; y++) sym(27, y, 6, axis(Blocks.IRON_CHAIN, Direction.Axis.Y));
		sym(26, DECK + 1, 6, BARS);
		sym(28, DECK + 1, 6, BARS);
		for (int y = 2; y <= DECK + 1; y++) sym(27, y, 6, y == DECK + 1 ? METAL : Blocks.POLISHED_DEEPSLATE_WALL.defaultBlockState());
		for (int x = 26; x <= 28; x++) sym(x, 1, 6, METAL);
		sym(25, 2, 6, stairs(Blocks.POLISHED_DEEPSLATE_STAIRS, Direction.EAST, true));
		sym(29, 2, 6, stairs(Blocks.POLISHED_DEEPSLATE_STAIRS, Direction.WEST, true));
		sym(25, 3, 6, stairs(Blocks.POLISHED_DEEPSLATE_STAIRS, Direction.WEST, false));
		sym(29, 3, 6, stairs(Blocks.POLISHED_DEEPSLATE_STAIRS, Direction.EAST, false));
		// chaumard : la chaîne d'ancre entre dans la coque
		for (int y = DECK + 2; y <= DECK + 3; y++) sym(27, y, 5, y == DECK + 2 ? axis(Blocks.IRON_CHAIN, Direction.Axis.Z) : null);

		// salle du cabestan sous le gaillard (y 5..7)
		set(23, DECK + 1, 0, axis(Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.Y));
		set(23, DECK + 2, 0, axis(Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.Y));
		set(22, DECK + 2, 0, ROPE);
		set(24, DECK + 2, 0, ROPE);
		sym(23, DECK + 2, 1, ROPE);
		for (int x = 24; x <= 26; x++) set(x, DECK + 1, 0, axis(Blocks.IRON_CHAIN, Direction.Axis.X));
		sym(21, DECK + 1, 3, Blocks.BARREL);
		sym(21, DECK + 2, 3, Blocks.BARREL);
		sym(25, DECK + 1, 3, trapdoor(Blocks.DARK_OAK_TRAPDOOR, false));
		sym(22, DECK + 3, 2, HANGING);
		set(26, DECK + 3, 0, HANGING);
	}

	// ------------------------------------------------------------------ canons

	/**
	 * Canon pointé vers +z (le reflet le pointe vers -z) : affût (escalier et rondin) en baseY, tube de len blocs en
	 * baseY + 1 à partir de z0, joues de l'affût, bouton de culasse, frette de fer sur la culasse.
	 */
	private void sideCannon(int x, int baseY, int z0, int len, boolean knob) {
		symInside(x, baseY, z0, stairs(Blocks.DARK_OAK_STAIRS, Direction.NORTH, false));
		symInside(x, baseY, z0 + 1, axis(Blocks.STRIPPED_DARK_OAK_LOG, Direction.Axis.Z));
		for (int k = 0; k < len; k++) sym(x, baseY + 1, z0 + k, axis(Blocks.POLISHED_BASALT, Direction.Axis.Z));   // (seul le tube traverse le sabord)
		for (int k = 0; k <= 1; k++) {
			symInside(x + 1, baseY + 1, z0 + k, openTrapdoor(Blocks.DARK_OAK_TRAPDOOR, Direction.EAST));
			symInside(x - 1, baseY + 1, z0 + k, openTrapdoor(Blocks.DARK_OAK_TRAPDOOR, Direction.WEST));
		}
		symInside(x + 1, baseY, z0 + 1, wallButton(Blocks.POLISHED_BLACKSTONE_BUTTON, Direction.EAST));
		symInside(x - 1, baseY, z0 + 1, wallButton(Blocks.POLISHED_BLACKSTONE_BUTTON, Direction.WEST));
		if (knob) symInside(x, baseY + 1, z0 - 1, wallButton(Blocks.POLISHED_BLACKSTONE_BUTTON, Direction.NORTH));
		symInside(x, baseY + 2, z0, trapdoor(Blocks.IRON_TRAPDOOR, false));
	}

	/**
	 * Comme sym, mais jamais sur le bordé : là où la coque se resserre (canon du faux-pont en x = 12, coque en |z| = 8 dès
	 * x = 13), la joue de l'affût et son bouton perçaient le flanc d'une ouverture de deux blocs au ras de l'eau.
	 */
	private void symInside(int x, int y, int z, BlockState s) {
		if (!MarineShipShape.shell(x, y, z)) sym(x, y, z, s);
	}

	private void cannons() {
		// pont principal : 3 par bord, tirent par-dessus le pavois
		for (int x : new int[] {-12, 5, 9}) sideCannon(x, DECK + 1, 6, 4, true);   // (5 et non 6 : passage libre entre les canons, le long de la descente)
		// batterie du faux-pont : 4 par bord, par les sabords (y = 2), mantelets de bois relevés
		for (int x : new int[] {3, 6, 9, 12}) {
			int h = MarineShipShape.half(x, CREW + 2);
			sideCannon(x, CREW + 1, h - 2, 4, true);
			sym(x, CREW + 3, h + 1, openTrapdoor(Blocks.DARK_OAK_TRAPDOOR, Direction.SOUTH));
		}
		// gaillard d'avant : deux petits canons par les ouvertures latérales (x = 26)
		sideCannon(26, FORE + 1, 2, 4, false);
		// canons de retraite sur la dunette, tournés vers l'arrière (|z| = 2)
		for (int z = 2; z >= -2; z -= 4) {
			int y = POOP + 1;
			set(-28, y, z, stairs(Blocks.DARK_OAK_STAIRS, Direction.EAST, false));
			set(-29, y, z, axis(Blocks.STRIPPED_DARK_OAK_LOG, Direction.Axis.X));
			for (int x = -28; x >= -32; x--) set(x, y + 1, z, axis(Blocks.POLISHED_BASALT, Direction.Axis.X));
			set(-27, y + 1, z, wallButton(Blocks.POLISHED_BLACKSTONE_BUTTON, Direction.EAST));
			for (int x = -29; x >= -28; x--) {
				set(x, y + 1, z + 1, openTrapdoor(Blocks.DARK_OAK_TRAPDOOR, Direction.SOUTH));
				set(x, y + 1, z - 1, openTrapdoor(Blocks.DARK_OAK_TRAPDOOR, Direction.NORTH));
			}
			set(-28, y + 2, z, trapdoor(Blocks.IRON_TRAPDOOR, false));
		}
	}

	// ------------------------------------------------------------------ roues à aubes

	private void paddleWheels() {
		int wx = MarineShipShape.WHEEL_X, wy = MarineShipShape.WHEEL_Y;
		BlockState rim = Blocks.STRIPPED_DARK_OAK_WOOD.defaultBlockState();
		BlockState paddle = Blocks.BIRCH_PLANKS.defaultBlockState();
		for (int dx = -6; dx <= 6; dx++)
			for (int dy = -6; dy <= 6; dy++) {
				double r = Math.hypot(dx, dy);
				int x = wx + dx, y = wy + dy;
				// tambour (garde) au-dessus : arc de rayon 5, de la coque jusqu'à |z| = 12 ; face extérieure (|z| = 13) en
				// demi-disque à rayons clairs et sarcelle, rebord bleu marine, moyeu de fer
				if (dy >= 0 && r >= 4.6 && r < 5.6) {
					// (depuis le flanc : au-dessus du pavois, half() vaut -1 et le tambour traversait tout le pont)
					for (int z = MarineShipShape.planHalf(x, y) + 1; z <= MarineShipShape.WHEEL_Z1; z++) sym(x, y, z, CYAN_CC);
					sym(x, y, MarineShipShape.WHEEL_Z1 + 1, BLUE_CC);
					continue;
				}
				if (dy >= 1 && r < 4.6) {
					int ray = (int) Math.floor(Math.atan2(dy, dx) / (Math.PI / 7));
					sym(x, y, MarineShipShape.WHEEL_Z1 + 1, r < 1.6 ? METAL : ray % 2 == 0 ? PRIS_BRICKS : CYAN_CC);
				}
				if (r > 4.6) continue;
				boolean spoke = (dx == 0 || dy == 0 || Math.abs(dx) == Math.abs(dy)) && r > 0.5 && r < 2.6;
				boolean ring = Math.abs(r - 3) < 0.55;
				for (int z : new int[] {MarineShipShape.WHEEL_Z0, MarineShipShape.WHEEL_Z1}) {
					if (ring) sym(x, y, z, rim);
					else if (spoke) sym(x, y, z, Blocks.DARK_OAK_FENCE.defaultBlockState());
				}
			}
		// aubes en bois clair : 8 pales au bord de la roue, sur toute la largeur
		for (int k = 0; k < 8; k++) {
			double a = Math.PI / 4 * k;
			for (double r : new double[] {3.6, 4.3}) {
				int x = wx + (int) Math.round(r * Math.cos(a)), y = wy + (int) Math.round(r * Math.sin(a));
				for (int z = MarineShipShape.WHEEL_Z0; z <= MarineShipShape.WHEEL_Z1; z++) sym(x, y, z, paddle);
			}
		}
		// axe, moyeu et palier extérieur (dans la face du tambour)
		for (int z = MarineShipShape.half(wx, wy) + 1; z <= MarineShipShape.WHEEL_Z1 + 1; z++)
			sym(wx, wy, z, z == MarineShipShape.WHEEL_Z1 + 1 ? METAL : axis(Blocks.STRIPPED_DARK_OAK_LOG, Direction.Axis.Z));
		sym(wx, wy, MarineShipShape.WHEEL_Z0 + 1, IRON);
	}

	// ------------------------------------------------------------------ faux-pont (équipage)

	private void crewDeck() {
		int f = CREW + 1;
		// lanternes du couloir
		for (int x = -28; x <= 26; x += 6) set(x == -4 ? -6 : x == 14 ? 15 : x, DECK - 1, 0, HANGING);   // (pas sous l'écoutille ni dans une cloison)

		// armurerie (x 23..28) : coffres, poudre, râteliers à sabres, enclume et meule
		sym(24, f, 4, facing(Blocks.CHEST, Direction.NORTH));
		loots.add(new Loot(24, f, 4, "navire_armurerie"));
		loots.add(new Loot(24, f, -4, "navire_armurerie"));
		sym(26, f, 3, Blocks.BARREL);
		sym(26, f + 1, 3, Blocks.BARREL);
		set(27, f, 0, Blocks.ANVIL.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
		set(28, f, 0, Blocks.GRINDSTONE.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR));
		for (int z : new int[] {3, 4}) {
			sym(23, f + 1, z, AIR);
			frames.add(new Frame(23, f + 1, z, Direction.EAST, sabre()));
			frames.add(new Frame(23, f + 1, -z, Direction.EAST, z == 3 ? pistol() : sabre()));
		}
		sym(25, f + 2, 3, HANGING);

		// dortoir (x 15..21) : couchettes contre la coque, coffres de l'équipage
		for (int x = 15; x <= 21; x += 2) {
			int in = MarineShipShape.half(x, f) - 1;
			bed(x, f, in, Direction.SOUTH);
		}
		for (int x : new int[] {16, 18, 20}) {
			int in = MarineShipShape.half(x, f) - 1;
			if (x == 16) {
				sym(x, f, in, facing(Blocks.CHEST, Direction.NORTH));
				loots.add(new Loot(x, f, in, "navire_equipage"));
				loots.add(new Loot(x, f, -in, "navire_equipage"));
			} else {
				sym(x, f, in, Blocks.BARREL);
			}
		}
		sym(17, DECK - 1, 3, HANGING);

		// batterie (x 2..13) : boulets près des canons
		for (int x : new int[] {4, 7, 10}) {
			int h = MarineShipShape.half(x, f) - 1;
			sym(x, f, h - 3, Blocks.COAL_BLOCK);
		}
		sym(2, f, 3, Blocks.BARREL);
		sym(13, f, 3, Blocks.BARREL);

		// réfectoire (x -8..0) : descente vers la cale, tables et bancs
		descent(-1, CREW, 3, false);
		symFill(-4, f, 2, -1, f, 2, RAIL);
		symFill(-4, f, 5, -1, f, 5, RAIL);
		symFill(-5, f, 3, -5, f, 4, RAIL);
		for (int x = -8; x <= -5; x++) {
			sym(x, f, 7, slab(Blocks.SPRUCE_SLAB, SlabType.TOP));
			sym(x, f, 6, stairs(Blocks.SPRUCE_STAIRS, Direction.NORTH, false));
			sym(x, f, 8, stairs(Blocks.SPRUCE_STAIRS, Direction.SOUTH, false));
		}
		sym(-6, f + 1, 7, Blocks.CANDLE.defaultBlockState().setValue(BlockStateProperties.CANDLES, 3));
		sym(-6, DECK - 1, 4, HANGING);

		// cuisine (x -17..-10) : fourneaux, fumoirs, chaudron, plans de travail
		BlockState[] counter = {facing(Blocks.SMOKER, Direction.NORTH), facing(Blocks.FURNACE, Direction.NORTH),
				Blocks.WATER_CAULDRON.defaultBlockState().setValue(BlockStateProperties.LEVEL_CAULDRON, 3), Blocks.BARREL.defaultBlockState(),
				facing(Blocks.SMOKER, Direction.NORTH), Blocks.CRAFTING_TABLE.defaultBlockState()};
		for (int i = 0; i < counter.length; i++) {
			int x = -16 + i;
			int in = MarineShipShape.half(x, f) - 1;
			sym(x, f, in, counter[i]);
			sym(x, f + 1, in, slab(Blocks.SPRUCE_SLAB, SlabType.BOTTOM));
		}
		for (int x = -15; x <= -12; x++) sym(x, f, 4, slab(Blocks.OAK_SLAB, SlabType.TOP));
		set(-16, f, 6, facing(Blocks.CHEST, Direction.NORTH));
		loots.add(new Loot(-16, f, 6, "navire_cuisine"));
		sym(-13, DECK - 1, 3, HANGING);

		// quartier des officiers (x -29..-19) : arrivée de l'escalier du commandement, deux cabines
		for (int x = -29; x <= -24; x++)
			for (int y = f; y <= DECK - 1; y++) sym(x, y, 2, x == -26 ? null : DARK_OAK);
		for (int z = 2; z <= 7; z++)
			for (int y = f; y <= DECK - 1; y++) if (!MarineShipShape.shell(-23, y, z) && MarineShipShape.inHull(-23, y, z)) sym(-23, y, z, DARK_OAK);
		for (int y = f; y <= DECK - 1; y++) sym(-26, y, 2, y == f ? null : y == f + 1 ? null : DARK_OAK);
		// fond des cabines contre la poupe (x -30..-29) : plein. La cloison s'arrêtait en x = -29 alors que la coque, très
		// resserrée, laisse encore deux cases en x = -30 : un passage contournait la porte, et le lit était coincé entre les
		// marches de la coque.
		for (int x = -30; x <= -29; x++)
			for (int z = 2; z <= 7; z++)
				for (int y = f; y <= DECK - 1; y++)
					if (MarineShipShape.inHull(x, y, z) && !MarineShipShape.shell(x, y, z)) sym(x, y, z, DARK_OAK);
		doorZ(-26, f, 2);
		bed(-27, f, 4, Direction.WEST, -28);
		sym(-24, f, 4, facing(Blocks.CHEST, Direction.WEST));
		loots.add(new Loot(-24, f, 4, "navire_officier"));
		loots.add(new Loot(-24, f, -4, "navire_officier"));
		sym(-25, f, 5, slab(Blocks.SPRUCE_SLAB, SlabType.TOP));
		sym(-25, f + 1, 5, LANTERN);
		sym(-27, DECK - 1, 4, HANGING);
		sym(-29, f, 1, Blocks.BARREL);
	}

	/** Lit 2 cases : pied en (x, y, z), tête vers dir (en z) ; reflété en -z. */
	private void bed(int x, int y, int z, Direction dir) {
		Block b = Blocks.BED.pick(DyeColor.BLUE);
		int dz = dir.getStepZ();
		sym(x, y, z - dz, b.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, dir).setValue(BlockStateProperties.BED_PART, BedPart.FOOT));
		sym(x, y, z, b.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, dir).setValue(BlockStateProperties.BED_PART, BedPart.HEAD));
	}

	/** Lit 2 cases le long de x : pied en (x, y, z), tête en (headX, y, z). */
	private void bed(int x, int y, int z, Direction dir, int headX) {
		Block b = Blocks.BED.pick(DyeColor.LIGHT_BLUE);
		sym(x, y, z, b.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, dir).setValue(BlockStateProperties.BED_PART, BedPart.FOOT));
		sym(headX, y, z, b.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, dir).setValue(BlockStateProperties.BED_PART, BedPart.HEAD));
	}

	/** Porte dans une cloison parallèle à x (en |z|), reflétée. */
	private void doorZ(int x, int y, int z) {
		BlockState lo = Blocks.DARK_OAK_DOOR.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH)
				.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER).setValue(BlockStateProperties.DOOR_HINGE, DoorHingeSide.LEFT);
		sym(x, y, z, lo);
		sym(x, y + 1, z, lo.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
	}

	private static ItemStack sabre() {
		return new ItemStack(minepiece.noah.item.ModItems.MARINE_SABER);
	}

	private static ItemStack pistol() {
		return new ItemStack(minepiece.noah.item.ModItems.PISTOLET_SILEX_MARINE);
	}

	// ------------------------------------------------------------------ cale

	private void hold() {
		int f = HOLD + 1;
		for (int x = -27; x <= 20; x += 6) set(x, CREW - 1, 0, HANGING);

		// vivres (x 12..21) : tonneaux, foin, caisses
		for (int x = 12; x <= 19; x++) {
			int in = MarineShipShape.half(x, f) - 1;
			boolean chest = x == 14;
			if (chest) {
				sym(x, f, in, facing(Blocks.CHEST, Direction.NORTH));
				loots.add(new Loot(x, f, in, "navire_vivres"));
				loots.add(new Loot(x, f, -in, "navire_vivres"));
			} else {
				sym(x, f, in, x % 3 == 0 ? Blocks.HAY_BLOCK.defaultBlockState() : Blocks.BARREL.defaultBlockState());
				if (x % 2 == 0) sym(x, f + 1, in, Blocks.BARREL);
			}
		}
		sym(16, f, 3, Blocks.BARREL);
		sym(17, f, 3, Blocks.HAY_BLOCK);

		// munitions (x 2..10) : piles de boulets, poudre
		for (int x : new int[] {3, 7}) {
			int in = MarineShipShape.half(x, f) - 1;
			for (int dx = 0; dx <= 1; dx++)
				for (int dz = 0; dz <= 1; dz++) sym(x + dx, f, in - dz, Blocks.COAL_BLOCK);
			sym(x, f + 1, in, Blocks.COAL_BLOCK);
		}
		for (int x : new int[] {5, 9}) {
			int in = MarineShipShape.half(x, f) - 1;
			sym(x, f, in, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
			if (x == 5) {
				loots.add(new Loot(x, f, in, "navire_munitions"));
				loots.add(new Loot(x, f, -in, "navire_munitions"));
			}
			sym(x, f + 1, in, Blocks.BARREL);
		}

		// salle technique (x -9..0) : arbre des roues, chaudières, bielles, leviers
		for (int z = -7; z <= 7; z++) {
			if (!MarineShipShape.inHull(-7, CREW - 1, z) || MarineShipShape.shell(-7, CREW - 1, z)) continue;
			set(-7, CREW - 1, z, Math.abs(z) == 4 ? Blocks.GRINDSTONE.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE, AttachFace.WALL)
					.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST) : axis(Blocks.STRIPPED_DARK_OAK_LOG, Direction.Axis.Z));
		}
		for (int x = -9; x <= -8; x++)
			for (int z = 5; z <= 6; z++) {
				sym(x, f, z, x == -8 ? facing(Blocks.BLAST_FURNACE, Direction.EAST) : IRON);
				sym(x, f + 1, z, IRON);
			}
		sym(-7, f, 6, axis(Blocks.IRON_CHAIN, Direction.Axis.Y));
		sym(-7, f + 1, 6, axis(Blocks.IRON_CHAIN, Direction.Axis.Y));
		sym(-5, f, 6, Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
		sym(-4, f, 6, Blocks.OBSERVER.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.WEST));
		sym(0, f + 1, 6, Blocks.LEVER.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE, AttachFace.WALL)
				.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST));

		// prison (x -21..-11) : cellules à barreaux, portes de fer, gardes dans le couloir
		for (int x = -21; x <= -11; x++) {
			for (int y = f; y <= CREW - 1; y++) {
				boolean pillar = x == -14 || x == -12 || x == -20 || x == -18;
				sym(x, y, 2, pillar ? Blocks.STONE_BRICKS.defaultBlockState() : BARS);
			}
			// mur entre les deux cellules d'un bord
			if (x == -16) {
				for (int z = 3; z <= 8; z++)
					for (int y = f; y <= CREW - 1; y++)
						if (MarineShipShape.inHull(x, y, z) && !MarineShipShape.shell(x, y, z)) sym(x, y, z, Blocks.STONE_BRICKS);
			}
		}
		for (int x : new int[] {-13, -19}) {
			BlockState lo = Blocks.IRON_DOOR.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH)
					.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER).setValue(BlockStateProperties.DOOR_HINGE, DoorHingeSide.LEFT);
			sym(x, f, 2, lo);
			sym(x, f + 1, 2, lo.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
			sym(x - 1, f + 1, 1, wallButton(Blocks.STONE_BUTTON, Direction.NORTH));
			sym(x, CREW - 1, 2, Blocks.STONE_BRICKS);
		}
		for (int x : new int[] {-14, -20}) {
			int in = MarineShipShape.half(x, f) - 1;
			sym(x, f, in, Blocks.HAY_BLOCK);
			sym(x + 2, f, in, Blocks.CAULDRON);
			sym(x + 1, f + 1, in, axis(Blocks.IRON_CHAIN, Direction.Axis.Y));
		}
		set(-20, f, -4, AIR);
		set(-19, f, 4, facing(Blocks.CHEST, Direction.NORTH));
		loots.add(new Loot(-19, f, 4, "navire_saisies"));
		sym(-16, CREW - 1, 1, HANGING);

		// soute arrière (x -29..-23) : coffres, tonneaux, voiles de rechange
		for (int x = -28; x <= -23; x++) {
			int in = MarineShipShape.half(x, f) - 1;
			if (in < 2) continue;
			BlockState b = x == -26 ? facing(Blocks.CHEST, Direction.NORTH) : x % 2 == 0 ? Blocks.BARREL.defaultBlockState() : SAIL;
			sym(x, f, in, b);
			if (x == -26) {
				loots.add(new Loot(x, f, in, "navire_soute"));
				loots.add(new Loot(x, f, -in, "navire_soute"));
			}
		}
	}

	// ------------------------------------------------------------------ niveau de commandement

	private void command() {
		int f = DECK + 1;
		// entrée : descente vers le faux-pont, table des cartes, lutrin
		descent(-18, DECK, 3, false);
		symFill(-21, f, 2, -19, f, 2, RAIL);
		symFill(-21, f, 5, -19, f, 5, RAIL);
		sym(-18, f, 7, Blocks.CARTOGRAPHY_TABLE);
		sym(-21, f, 7, facing(Blocks.LECTERN, Direction.NORTH));
		set(-20, POOP - 1, 0, HANGING);
		// salle de réunion : deux tables (une par bord), chaises côté arrière ; allée libre au centre (|z| <= 1) entre les deux
		// portes et le long de la cloison avant (x = -23) jusqu'au fond ; bibliothèques, bannières
		for (int z = 2; z <= 4; z++) {
			sym(-24, f, z, slab(Blocks.DARK_OAK_SLAB, SlabType.TOP));
			sym(-25, f, z, stairs(Blocks.DARK_OAK_STAIRS, Direction.WEST, false));
		}
		for (int x = -25; x <= -23; x++)
			for (int y = f; y <= f + 2; y++) {
				int in = MarineShipShape.half(x, y) - 1;
				sym(x, y, in, Blocks.BOOKSHELF);
			}
		sym(-24, f + 1, 3, Blocks.CANDLE.defaultBlockState().setValue(BlockStateProperties.CANDLES, 4).setValue(BlockStateProperties.LIT, true));
		set(-24, POOP - 1, 0, HANGING);
		for (int z = 4; z <= 5; z++) {
			BlockState banner = Blocks.WALL_BANNER.pick(DyeColor.BLUE).defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST);
			sym(-23, f + 2, z, banner);
		}
		// cabine du capitaine : bureau, cartes, bibliothèques, lit, coffre personnel, tapis
		for (int z = 4; z <= 5; z++)
			for (int y = f; y <= f + 2; y++) {
				int in = MarineShipShape.half(-27, y) - 1;
				if (z <= in) sym(-27, y, z, Blocks.BOOKSHELF);
			}
		set(-28, f, -3, Blocks.CARTOGRAPHY_TABLE);
		set(-28, f, -2, slab(Blocks.DARK_OAK_SLAB, SlabType.TOP));
		set(-27, f, -2, stairs(Blocks.DARK_OAK_STAIRS, Direction.EAST, false));
		set(-28, f + 1, -2, LANTERN);
		Block bed = Blocks.BED.pick(DyeColor.BLUE);
		set(-29, f, 2, bed.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST).setValue(BlockStateProperties.BED_PART, BedPart.FOOT));
		set(-30, f, 2, bed.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST).setValue(BlockStateProperties.BED_PART, BedPart.HEAD));
		set(-30, f, -2, facing(Blocks.CHEST, Direction.EAST));
		loots.add(new Loot(-30, f, -2, "navire_capitaine"));
		for (int x = -30; x <= -27; x++)
			for (int z = -1; z <= 1; z++) if (empty(x, f, z) || at(x, f, z).isAir()) set(x, f, z, Blocks.CARPET.pick(DyeColor.BLUE));
		set(-28, POOP - 1, 0, HANGING);
		set(-29, f + 2, -3, Blocks.WALL_BANNER.pick(DyeColor.WHITE).defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
	}

	// ------------------------------------------------------------------ mâts, vergues, vigies

	/** Mât : croix de rondins jusqu'à la vigie (frettes sombres), mât de hune au-dessus, échelles, vigie, pavillon. */
	private void mast(int[] m) {
		int mx = m[0], lowYard = m[1], highYard = m[3], top = m[5];
		int nest = lowYard + 1;
		BlockState log = axis(Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.Y);
		for (int y = DECK + 1; y <= nest; y++) {
			set(mx, y, 0, log);
			boolean band = (y - DECK) % 5 == 0;
			for (Direction d : Direction.Plane.HORIZONTAL) set(mx + d.getStepX(), y, d.getStepZ(), band ? METAL : log);
		}
		for (int y = nest + 1; y <= top; y++) set(mx, y, 0, log);
		// vigie ronde (rayon 2), garde-corps, trou d'homme à l'arrière
		for (int dx = -2; dx <= 2; dx++)
			for (int dz = -2; dz <= 2; dz++) {
				if (dx * dx + dz * dz > 6) continue;
				if (dx == 0 && dz == 0 || Math.abs(dx) + Math.abs(dz) == 1) continue;
				set(mx + dx, nest, dz, slab(Blocks.SPRUCE_SLAB, SlabType.TOP));
				if (dx * dx + dz * dz >= 4) set(mx + dx, nest + 1, dz, RAIL);
			}
		// échelles : pied -> vigie (derrière la croix), vigie -> vergue haute (derrière le mât de hune)
		for (int y = DECK + 1; y <= nest; y++) set(mx - 2, y, 0, ladder(Direction.WEST));
		set(mx - 2, nest + 1, 0, AIR);
		for (int y = nest + 1; y <= highYard - 1; y++) set(mx - 1, y, 0, ladder(Direction.WEST));
		// pavillon blanc de la Marine qui flotte vers l'avant, au bout d'une hampe
		set(mx, top + 1, 0, ROPE);
		for (int k = 1; k <= 3; k++)
			for (int y = top - 1; y <= top; y++) set(mx + k, y, 0, k == 2 && y == top - 1 ? LOGO : SAIL);
	}

	/** Les six voiles : basses voiles (vergue devant la croix) et huniers (vergue devant le mât de hune). */
	private void sails() {
		int[][] logos = {{2, 1}, {3, 1}, {1, 0}};   // basse, haute : 0 rien, 1 petite mouette, 2 grande, 3 grande + MARINE
		double[][] depth = {{3.2, 2.4}, {4.2, 3.0}, {3.0, 2.2}};
		for (int i = 0; i < MASTS.length; i++) {
			int[] m = MASTS[i];
			int mx = m[0];
			sail(mx + 2, m[1], m[2], m[6], depth[i][0], logos[i][0]);
			sail(mx + 1, m[3], m[4], m[7], depth[i][1], logos[i][1]);
		}
	}

	/**
	 * Voile carrée suspendue à la vergue (yard, en x = yardX) jusqu'à yBot, demi-largeur hw, gonflée vers l'avant (+x)
	 * d'au plus depth blocs : surface continue sur plusieurs couches (les marches entre deux rangs sont bouchées et
	 * ombrées en gris clair), bas irrégulier, coins relevés, laizes cousues (blanc béton), logo qui épouse le galbe.
	 */
	private void sail(int yardX, int yard, int yBot, int hw, double depth, int logo) {
		int yTop = yard - 1;
		int h = yTop - yBot;
		// vergue et bouts de cordage
		for (int z = -hw - 1; z <= hw + 1; z++) set(yardX, yard, z, axis(Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.Z));
		sym(yardX, yard - 1, hw + 1, ROPE);
		// bas de chaque colonne : coins relevés, ourlet irrégulier
		int[] bottom = new int[2 * hw + 1];
		for (int z = -hw; z <= hw; z++) {
			double u = (z + hw) / (2.0 * hw);
			int b = yBot;
			if (u < 0.07 || u > 0.93) b += 1;
			int hz = Math.abs(z) * 7 + yard * 3;
			if (Math.abs(z) < hw - 1 && (hz % 5 == 0 || hz % 7 == 3)) b += 1;
			bottom[z + hw] = b;
		}
		int[][] sx = new int[2 * hw + 1][h + 1];
		for (int z = -hw; z <= hw; z++)
			for (int y = yBot; y <= yTop; y++) {
				double u = (z + hw) / (2.0 * hw), v = (yTop - y) / (double) Math.max(1, h);
				double bz = Math.pow(Math.sin(Math.PI * u), 0.85);
				double bv = Math.pow(Math.sin(Math.PI * 0.78 * v), 0.8);
				sx[z + hw][y - yBot] = yardX + (int) Math.round(depth * bz * bv);
			}
		for (int z = -hw; z <= hw; z++)
			for (int y = yBot; y <= yTop; y++) {
				if (y < bottom[z + hw]) continue;
				int x0 = sx[z + hw][y - yBot];
				int xmin = x0;
				int[][] nb = {{z + 1, y}, {z - 1, y}, {z, y + 1}, {z, y - 1}};
				for (int[] n : nb) {
					if (n[0] < -hw || n[0] > hw || n[1] < yBot || n[1] > yTop || n[1] < bottom[n[0] + hw]) continue;
					xmin = Math.min(xmin, sx[n[0] + hw][n[1] - yBot] + 1);
				}
				int col = hw - z, row = yTop - y;
				boolean mark = logoPixel(logo, col, row, hw, h);
				for (int x = Math.min(xmin, x0); x <= x0; x++) {
					BlockState s;
					if (mark) s = LOGO;
					else if (x < x0) s = SAIL_SHADE;
					else if ((z + hw) % 5 == 2) s = SAIL_SEAM;
					else s = SAIL;
					set(x, y, z, s);
				}
			}
	}

	/** Pixel du logo dans la voile (col depuis la gauche vue de l'avant, row depuis le haut). */
	private static boolean logoPixel(int logo, int col, int row, int hw, int h) {
		int w = 2 * hw + 1;
		switch (logo) {
			case 1 -> {
				String[] g = MarineShipLogo.GULL_SMALL;
				int c0 = (w - MarineShipLogo.width(g)) / 2;
				int r0 = Math.max(1, (h + 1 - g.length) / 2);
				return MarineShipLogo.on(g, col - c0, row - r0);
			}
			case 2 -> {
				String[] g = MarineShipLogo.GULL;
				int c0 = (w - MarineShipLogo.width(g)) / 2;
				return MarineShipLogo.on(g, col - c0, row - 1);
			}
			case 3 -> {
				String[] g = MarineShipLogo.GULL;
				int c0 = (w - MarineShipLogo.width(g)) / 2;
				if (MarineShipLogo.on(g, col - c0, row - 1)) return true;
				String[] t = MarineShipLogo.MARINE;
				int t0 = (w - MarineShipLogo.width(t)) / 2;
				return MarineShipLogo.on(t, col - t0, row - 1 - g.length - 1);
			}
			default -> {
				return false;
			}
		}
	}

	/** Haubans (des vigies au pavois), étai de misaine (vers l'étrave), pataras (vers la poupe), écoutes des basses voiles. */
	private void rigging() {
		for (int[] m : MASTS) {
			int mx = m[0], nest = m[1] + 1;
			for (int k = 0; k <= 1; k++) {
				int bx = mx + k;
				int top = MarineShipShape.top(bx);
				int h = MarineShipShape.half(bx, top);
				line(mx - 1 + k, nest - 1, 2, bx, top + 1, h, true);
			}
		}
		int[] fore = MASTS[0], mizzen = MASTS[2];
		line(fore[0], fore[5] - 1, 0, 30, MarineShipShape.top(30) + 1, 0, false);
		line(mizzen[0], mizzen[5] - 1, 0, -30, MarineShipShape.top(-30) + 1, 0, false);
	}

	/** Cordage en barrières (ligne 6-connexe, les pas horizontaux se raccordent) ; reflété si mirror. */
	private void line(int x0, int y0, int z0, int x1, int y1, int z1, boolean mirror) {
		int n = Math.max(Math.abs(x1 - x0), Math.max(Math.abs(y1 - y0), Math.abs(z1 - z0))) * 3;
		int px = x0, py = y0, pz = z0;
		rope(px, py, pz, mirror);
		for (int i = 1; i <= n; i++) {
			double t = i / (double) n;
			int x = (int) Math.round(x0 + (x1 - x0) * t), y = (int) Math.round(y0 + (y1 - y0) * t), z = (int) Math.round(z0 + (z1 - z0) * t);
			while (px != x || py != y || pz != z) {
				if (py != y) py += Integer.signum(y - py);
				else if (pz != z) pz += Integer.signum(z - pz);
				else px += Integer.signum(x - px);
				rope(px, py, pz, mirror);
			}
		}
	}

	private void rope(int x, int y, int z, boolean mirror) {
		BlockState cur = at(x, y, z);
		if (cur != null && !cur.isAir() && !(cur.getBlock() instanceof FenceBlock) && !(cur.getBlock() instanceof IronBarsBlock)) return;
		if (mirror) sym(x, y, z, ROPE);
		else set(x, y, z, ROPE);
	}

	// ------------------------------------------------------------------ chanfreins

	/**
	 * Courbes progressives : sous la coque, un escalier renversé comble l'angle sous chaque débord (bouchain arrondi) ;
	 * à la rentrée des flancs (préceinte, dunette), un escalier posé fait un rebord incliné.
	 */
	private void chamfers() {
		for (int x = MIN_X + 1; x < MAX_X; x++)
			for (int y = MIN_Y; y <= 8; y++)
				for (int z = 1; z < MAX_Z; z++) {
					if (MarineShipShape.inHull(x, y, z) || !empty(x, y, z)) continue;
					// sous un débord, contre la couche plus étroite
					if (y < 2 && MarineShipShape.inHull(x, y + 1, z) && MarineShipShape.inHull(x, y, z - 1)) {
						sym(x, y, z, stairs(y <= 0 ? Blocks.DARK_PRISMARINE_STAIRS : Blocks.PRISMARINE_BRICK_STAIRS, Direction.NORTH, true));
					} else if (y >= 3 && y <= 7 && MarineShipShape.inHull(x, y - 1, z) && MarineShipShape.inHull(x, y, z - 1)
							&& MarineShipShape.shell(x, y - 1, z) && y - 1 < MarineShipShape.top(x)) {
						Block b = y == 4 ? Blocks.PRISMARINE_BRICK_STAIRS : y == 3 ? Blocks.PRISMARINE_BRICK_STAIRS : Blocks.CONCRETE_STAIRS.pick(DyeColor.CYAN);
						sym(x, y, z, stairs(b, Direction.NORTH, false));
					}
				}
		// bouts : sous l'étrave et sous la poupe
		for (int y = MIN_Y; y < 2; y++)
			for (int z = -6; z <= 6; z++)
				for (int x = MIN_X + 1; x < MAX_X; x++) {
					if (MarineShipShape.inHull(x, y, z) || !empty(x, y, z) || !MarineShipShape.inHull(x, y + 1, z)) continue;
					if (MarineShipShape.inHull(x - 1, y, z)) set(x, y, z, stairs(Blocks.DARK_PRISMARINE_STAIRS, Direction.WEST, true));
					else if (MarineShipShape.inHull(x + 1, y, z)) set(x, y, z, stairs(Blocks.DARK_PRISMARINE_STAIRS, Direction.EAST, true));
				}
	}

	// ------------------------------------------------------------------ équipage

	private void crewAndGuards() {
		// sentinelles sur le pont et le gaillard
		crew.add(new Crew(11.5, DECK + 1, -5.5, Role.SOLDIER, 6));
		crew.add(new Crew(11.5, DECK + 1, 6.5, Role.SOLDIER, 6));
		crew.add(new Crew(-4.5, DECK + 1, 0.5, Role.SOLDIER, 6));
		crew.add(new Crew(20.5, FORE + 1, 3.5, Role.GUNNER, 3));
		crew.add(new Crew(-27.5, POOP + 1, 0.5, Role.GUNNER, 3));
		crew.add(new Crew(-22.5, POOP + 5, 0.5, Role.GUNNER, 1));
		// servants des canons, réfectoire, armurerie
		crew.add(new Crew(4.5, CREW + 1, 4.5, Role.SOLDIER, 4));
		crew.add(new Crew(11.5, CREW + 1, -2.5, Role.SOLDIER, 4));   // (pas sous l'escalier : plein)
		crew.add(new Crew(-6.5, CREW + 1, 4.5, Role.SOLDIER, 4));
		crew.add(new Crew(25.5, CREW + 1, 0.5, Role.GUNNER, 3));
		// gardes des cellules
		crew.add(new Crew(-13.5, HOLD + 1, 0.5, Role.SOLDIER, 3));
		crew.add(new Crew(-19.5, HOLD + 1, 0.5, Role.SOLDIER, 3));
		// officiers près de la cabine, capitaine au commandement
		crew.add(new Crew(-19.5, DECK + 1, 0.5, Role.OFFICER, 3));
		crew.add(new Crew(-24.5, DECK + 1, 5.5, Role.OFFICER, 3));
		crew.add(new Crew(-28.5, DECK + 1, 0.5, Role.CAPTAIN, 2));
	}

	// ------------------------------------------------------------------ liaisons

	/** Barrières, barreaux, vitres et murets raccordés à leurs voisins (le modèle connaît tous ses voisins). */
	private void connect() {
		Direction[] dirs = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
		for (int y = MIN_Y; y <= MAX_Y; y++)
			for (int z = MIN_Z; z <= MAX_Z; z++)
				for (int x = MIN_X; x <= MAX_X; x++) {
					BlockState s = palette.get(cells[idx(x, y, z)]);
					if (s == null) continue;
					Block b = s.getBlock();
					if (b instanceof FenceBlock || b instanceof IronBarsBlock) {
						boolean fence = b instanceof FenceBlock;
						for (Direction d : dirs) {
							BlockState n = at(x + d.getStepX(), y, z + d.getStepZ());
							boolean link = n != null && !n.isAir() && (fence ? n.getBlock() instanceof FenceBlock || n.canOcclude()
									: n.getBlock() instanceof IronBarsBlock || n.getBlock() instanceof WallBlock || n.canOcclude());
							s = s.setValue(property(d), link);
						}
						set(x, y, z, s);
					} else if (b instanceof WallBlock) {
						boolean[] l = new boolean[4];
						for (int i = 0; i < 4; i++) {
							Direction d = dirs[i];
							BlockState n = at(x + d.getStepX(), y, z + d.getStepZ());
							l[i] = n != null && !n.isAir() && (n.getBlock() instanceof WallBlock || n.canOcclude());
							s = s.setValue(wallProperty(d), l[i] ? WallSide.LOW : WallSide.NONE);
						}
						boolean straight = (l[0] && l[2] && !l[1] && !l[3]) || (l[1] && l[3] && !l[0] && !l[2]);
						s = s.setValue(WallBlock.UP, !straight);
						set(x, y, z, s);
					}
				}
	}

	private static BooleanProperty property(Direction d) {
		return switch (d) {
			case NORTH -> CrossCollisionBlock.NORTH;
			case EAST -> CrossCollisionBlock.EAST;
			case SOUTH -> CrossCollisionBlock.SOUTH;
			default -> CrossCollisionBlock.WEST;
		};
	}

	private static EnumProperty<WallSide> wallProperty(Direction d) {
		return switch (d) {
			case NORTH -> WallBlock.NORTH;
			case EAST -> WallBlock.EAST;
			case SOUTH -> WallBlock.SOUTH;
			default -> WallBlock.WEST;
		};
	}
}
