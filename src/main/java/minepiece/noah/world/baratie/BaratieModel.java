package minepiece.noah.world.baratie;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;

/**
 * Modèle 3D du Baratie, le restaurant flottant, calculé une seule fois (repère local, avant rotation) :
 * x le long du bateau (proue à +x : la tête de poisson), z en travers, y = 0 au niveau de la mer (l'eau s'arrête en
 * y = -1). Le pont est en y = 1 (on marche en y = 2).
 *
 * - pont-nageoires : grande plate-forme ovale en chêne clair au ras de l'eau, flanc crème, bord orange et lèvre rouge,
 *   lanternes sur poteaux ;
 * - coque en trois étages octogonaux vert menthe (cuivre oxydé ciré), bandeaux et garde-corps de chêne noir,
 *   fenêtres en arc encadrées de jaune, portes rouges sous arche jaune ;
 *   1er étage : salle du restaurant (tables nappées, lustres, bar avec tonneaux, aquariums) ;
 *   2e étage : cuisine (fumoirs, fours, feux, chaudrons, plans de travail) puis couchettes de l'équipage, et dehors un
 *   grand bandeau blanc portant « BARATIE » en lettres de 5 blocs, encadré de deux bouées ;
 * - maison du restaurant au toit mansardé rouge, cheminée fumante, enseigne « RESTAURANT » ;
 * - tête de poisson blanche à la proue : bouche ouverte (trois canons), grosses lèvres orange, yeux ;
 * - poupe : caisson rouge à liserés jaunes avec porte ;
 * - deux mâts verts, chacun avec deux voiles bombées rayées jaune et blanc, hune, drapeau rouge.
 * Les barrières, vitres et garde-corps sont raccordés ici (le modèle connaît tous ses voisins), pour que la
 * génération chunk par chunk n'ait rien à recalculer.
 */
public final class BaratieModel {
	public static final int MIN_X = -48;
	public static final int MAX_X = 48;
	public static final int MIN_Y = -5;
	public static final int MAX_Y = 54;
	public static final int MIN_Z = -40;
	public static final int MAX_Z = 40;
	private static final int SX = MAX_X - MIN_X + 1;
	private static final int SY = MAX_Y - MIN_Y + 1;
	private static final int SZ = MAX_Z - MIN_Z + 1;

	/** Bloc spécial à compléter après la pose (texte de panneau, contenu de coffre). */
	public record Special(int x, int y, int z, String[] lines, ItemStack[] items) {}

	/** Créature à faire apparaître (villageois cuisinier / serveur). */
	public record Crew(double x, double y, double z) {}

	private static BaratieModel instance;

	private final List<BlockState> palette = new ArrayList<>();
	private final Map<BlockState, Short> index = new HashMap<>();
	private final short[] cells = new short[SX * SY * SZ];
	private final List<Special> specials = new ArrayList<>();
	private final List<Crew> crew = new ArrayList<>();

	public static synchronized BaratieModel get() {
		if (instance == null) {
			instance = new BaratieModel();
		}
		return instance;
	}

	private BaratieModel() {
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

	public List<Special> specials() {
		return specials;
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

	// ------------------------------------------------------------------ palette

	private static final BlockState MINT = Blocks.CUT_COPPER.waxed().oxidized().defaultBlockState();
	private static final BlockState MINT_PANEL = Blocks.COPPER_BLOCK.waxed().oxidized().defaultBlockState();
	private static final BlockState DARK = Blocks.DARK_OAK_PLANKS.defaultBlockState();
	private static final BlockState DARK_FENCE = Blocks.DARK_OAK_FENCE.defaultBlockState();
	private static final BlockState YELLOW = Blocks.CONCRETE.pick(DyeColor.YELLOW).defaultBlockState();
	private static final BlockState WHITE = Blocks.CONCRETE.pick(DyeColor.WHITE).defaultBlockState();
	private static final BlockState LETTER = Blocks.CONCRETE.pick(DyeColor.CYAN).defaultBlockState();
	private static final BlockState RED = Blocks.MANGROVE_PLANKS.defaultBlockState();
	private static final BlockState ORANGE = Blocks.CONCRETE.pick(DyeColor.ORANGE).defaultBlockState();
	private static final BlockState BLACK = Blocks.CONCRETE.pick(DyeColor.BLACK).defaultBlockState();
	private static final BlockState DECK = Blocks.OAK_PLANKS.defaultBlockState();
	private static final BlockState GLASS = Blocks.GLASS_PANE.defaultBlockState();
	private static final BlockState AIR = Blocks.AIR.defaultBlockState();

	private static BlockState facing(Block b, Direction d) {
		return b.defaultBlockState().trySetValue(BlockStateProperties.HORIZONTAL_FACING, d);
	}

	private static BlockState stairs(Block b, Direction d) {
		return b.defaultBlockState().setValue(StairBlock.FACING, d);
	}

	private static BlockState slab(Block b, SlabType t) {
		return b.defaultBlockState().setValue(SlabBlock.TYPE, t);
	}

	private static BlockState hangingLantern() {
		return Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);
	}

	// ------------------------------------------------------------------ formes

	/** Octogone centré : |x| <= hx, |z| <= hz, coins coupés de c. */
	private static boolean oct(int x, int z, int hx, int hz, int c) {
		return Math.abs(x) <= hx && Math.abs(z) <= hz && Math.abs(x) + Math.abs(z) <= hx + hz - c;
	}

	private static boolean octEdge(int x, int z, int hx, int hz, int c) {
		return oct(x, z, hx, hz, c) && (!oct(x + 1, z, hx, hz, c) || !oct(x - 1, z, hx, hz, c) || !oct(x, z + 1, hx, hz, c)
				|| !oct(x, z - 1, hx, hz, c));
	}

	// étages (demi-longueur, demi-largeur, pan coupé)
	private static final int T1X = 24;
	private static final int T1Z = 11;
	private static final int T1C = 6;
	private static final int T2X = 20;
	private static final int T2Z = 8;
	private static final int T2C = 4;
	// pont-nageoires : ellipse
	private static final int DECK_CX = -8;
	private static final int DECK_A = 40;
	private static final int DECK_B = 34;

	private static boolean deck(int x, int z) {
		double dx = (x - DECK_CX) / (double) DECK_A;
		double dz = z / (double) DECK_B;
		return dx * dx + dz * dz <= 1.0;
	}

	// ------------------------------------------------------------------ construction

	private void build() {
		deckAndHull();
		tier1();
		tier2();
		tier3();
		stern();
		head();
		mast(13, 21, 49, new int[][] {{24, 32, 12}, {35, 41, 9}});
		mast(-15, 21, 45, new int[][] {{24, 30, 11}, {33, 38, 8}});
		interior();
	}

	/** Pont-nageoires ovale au ras de l'eau et coque immergée sous les étages. */
	private void deckAndHull() {
		for (int x = MIN_X; x <= MAX_X; x++) {
			for (int z = MIN_Z; z <= MAX_Z; z++) {
				if (!deck(x, z)) {
					continue;
				}
				boolean rim = !deck(x + 1, z) || !deck(x - 1, z) || !deck(x, z + 1) || !deck(x, z - 1);
				boolean nearRim = !rim && (!deck(x + 2, z) || !deck(x - 2, z) || !deck(x, z + 2) || !deck(x, z - 2));
				if (rim) {
					set(x, 0, z, Blocks.BIRCH_PLANKS);
					set(x, 1, z, ORANGE);
					set(x, 2, z, slab(Blocks.MANGROVE_SLAB, SlabType.BOTTOM));
				} else {
					set(x, 0, z, nearRim ? Blocks.BIRCH_PLANKS.defaultBlockState() : DECK);
					set(x, 1, z, Math.floorMod(z, 4) == 0
							? Blocks.STRIPPED_OAK_LOG.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X) : DECK);
				}
			}
		}
		// lanternes sur poteaux le long du bord
		for (int x = MIN_X; x <= MAX_X; x++) {
			for (int z = MIN_Z; z <= MAX_Z; z++) {
				boolean onRing = deck(x, z) && (!deck(x + 2, z) || !deck(x - 2, z) || !deck(x, z + 2) || !deck(x, z - 2))
						&& deck(x + 1, z) && deck(x - 1, z) && deck(x, z + 1) && deck(x, z - 1);
				if (onRing && Math.floorMod(x * 7 + z * 13, 23) == 0 && !oct(x, z, T1X + 3, T1Z + 3, T1C)) {
					set(x, 2, z, DARK_FENCE);
					set(x, 3, z, Blocks.LANTERN);
				}
			}
		}
		// coque sous les étages
		for (int x = -T1X; x <= T1X; x++) {
			for (int z = -T1Z; z <= T1Z; z++) {
				if (oct(x, z, T1X, T1Z, T1C)) {
					for (int y = -4; y <= 0; y++) {
						set(x, y, z, y >= -1 ? RED : DARK);
					}
					set(x, 1, z, DARK);
				}
			}
		}
	}

	/** Fenêtre en arc : vitre sur 2 blocs, encadrement jaune (appui, montants, linteau). */
	private void archWindow(int x, int y, int z, boolean alongX) {
		for (int dy = 0; dy <= 1; dy++) {
			set(x, y + dy, z, GLASS);
		}
		for (int d = -1; d <= 1; d += 2) {
			int fx = alongX ? x + d : x;
			int fz = alongX ? z : z + d;
			set(fx, y, fz, YELLOW);
			set(fx, y + 1, fz, YELLOW);
			set(fx, y + 2, fz, YELLOW);
		}
		set(x, y + 2, z, YELLOW);
		set(x, y - 1, z, YELLOW);
	}

	/** Porte rouge sous arche jaune ; facing = direction de l'extérieur vers l'intérieur. */
	private void redDoor(int x, int y, int z, Direction inward, boolean alongX) {
		BlockState door = Blocks.MANGROVE_DOOR.defaultBlockState().setValue(DoorBlock.FACING, inward).setValue(DoorBlock.HINGE, DoorHingeSide.LEFT);
		set(x, y, z, door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
		set(x, y + 1, z, door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
		for (int d = -1; d <= 1; d += 2) {
			int fx = alongX ? x + d : x;
			int fz = alongX ? z : z + d;
			for (int dy = 0; dy <= 2; dy++) {
				set(fx, y + dy, fz, YELLOW);
			}
		}
		set(x, y + 2, z, YELLOW);
	}

	/** 1er étage : salle du restaurant (y 2..7), plancher-balcon en y 8, garde-corps en y 9. */
	private void tier1() {
		for (int x = -T1X; x <= T1X; x++) {
			for (int z = -T1Z; z <= T1Z; z++) {
				if (!oct(x, z, T1X, T1Z, T1C)) {
					continue;
				}
				boolean edge = octEdge(x, z, T1X, T1Z, T1C);
				if (edge) {
					boolean stern = x <= -T1X + 4;
					for (int y = 2; y <= 7; y++) {
						BlockState s;
						if (y == 2) {
							s = DARK;
						} else if (stern) {
							s = y == 7 ? YELLOW : RED;
						} else {
							s = Math.floorMod(x + z, 6) == 0 ? MINT_PANEL : MINT;
						}
						set(x, y, z, s);
					}
					set(x, 8, z, DARK);
					if (!oct(x, z, T2X, T2Z, T2C)) {
						set(x, 9, z, DARK_FENCE);
					}
				} else {
					for (int y = 2; y <= 7; y++) {
						set(x, y, z, AIR);
					}
					set(x, 8, z, DECK);
				}
			}
		}
		// fenêtres des grands côtés et portes au milieu
		for (int s = -1; s <= 1; s += 2) {
			int z = s * T1Z;
			for (int x = -15; x <= 15; x += 6) {
				archWindow(x, 4, z, true);
			}
			redDoor(0, 2, z, s > 0 ? Direction.NORTH : Direction.SOUTH, true);
			specials.add(new Special(0, 5, z + s, new String[] {"", "BARATIE", "Restaurant", ""}, null));
			set(0, 5, z + s, facing(Blocks.SPRUCE_WALL_SIGN, s > 0 ? Direction.SOUTH : Direction.NORTH));
		}
		// lanternes et tonneaux sur le balcon
		for (int x = -T1X; x <= T1X; x++) {
			for (int z = -T1Z; z <= T1Z; z++) {
				if (octEdge(x, z, T1X, T1Z, T1C) && !oct(x, z, T2X, T2Z, T2C) && Math.floorMod(x, 8) == 0) {
					set(x, 10, z, Blocks.LANTERN);
				}
			}
		}
		for (int s = -1; s <= 1; s += 2) {
			set(-6, 9, s * 10, Blocks.BARREL.defaultBlockState().trySetValue(BlockStateProperties.FACING, Direction.UP));
			set(-5, 9, s * 10, Blocks.BARREL.defaultBlockState().trySetValue(BlockStateProperties.FACING, Direction.UP));
		}
	}

	private static final String[] FONT_B = {"##.", "#.#", "##.", "#.#", "##."};
	private static final String[] FONT_A = {".#.", "#.#", "###", "#.#", "#.#"};
	private static final String[] FONT_R = {"##.", "#.#", "##.", "#.#", "#.#"};
	private static final String[] FONT_T = {"###", ".#.", ".#.", ".#.", ".#."};
	private static final String[] FONT_I = {"###", ".#.", ".#.", ".#.", "###"};
	private static final String[] FONT_E = {"###", "#..", "##.", "#..", "###"};

	/** 2e étage : cuisine (y 9..13), plancher y 14, couchettes (y 15..19), toit-terrasse y 20, garde-corps y 21. */
	private void tier2() {
		for (int x = -T2X; x <= T2X; x++) {
			for (int z = -T2Z; z <= T2Z; z++) {
				if (!oct(x, z, T2X, T2Z, T2C)) {
					continue;
				}
				if (octEdge(x, z, T2X, T2Z, T2C)) {
					for (int y = 9; y <= 20; y++) {
						BlockState s;
						if (y == 20 || y == 13) {
							s = DARK;
						} else if (y >= 14) {
							s = WHITE;
						} else {
							s = Math.floorMod(x + z, 5) == 0 ? MINT_PANEL : MINT;
						}
						set(x, y, z, s);
					}
					set(x, 21, z, DARK_FENCE);
				} else {
					for (int y = 9; y <= 19; y++) {
						set(x, y, z, y == 14 ? Blocks.SPRUCE_PLANKS.defaultBlockState() : AIR);
					}
					set(x, 20, z, DECK);
				}
			}
		}
		// fenêtres de la cuisine (grands côtés) et hublots des bouts
		for (int s = -1; s <= 1; s += 2) {
			int z = s * T2Z;
			for (int x : new int[] {-14, -9, -4, 4, 9, 14}) {
				archWindow(x, 10, z, true);
			}
			archWindow(s * T2X, 16, 0, false);
			archWindow(s * T2X, 10, 2, false);
			archWindow(s * T2X, 10, -2, false);
		}
		// « BARATIE » sur les deux grands côtés, entre deux bouées
		String[][] word = {FONT_B, FONT_A, FONT_R, FONT_A, FONT_T, FONT_I, FONT_E};
		for (int s = -1; s <= 1; s += 2) {
			int z = s * T2Z;
			for (int i = 0; i < word.length; i++) {
				for (int row = 0; row < 5; row++) {
					for (int col = 0; col < 3; col++) {
						if (word[i][row].charAt(col) != '#') {
							continue;
						}
						int along = -13 + i * 4 + col;
						// lu de gauche à droite depuis l'extérieur : x croissant côté +z, décroissant côté -z
						int x = s > 0 ? along : -along;
						set(x, 18 - row, z, LETTER);
					}
				}
			}
			for (int bx : new int[] {-16, 16}) {
				buoy(bx, 16, z);
			}
		}
	}

	/** Bouée 3 x 3 rouge et blanche sur le bandeau. */
	private void buoy(int x, int y, int z) {
		for (int dx = -1; dx <= 1; dx++) {
			for (int dy = -1; dy <= 1; dy++) {
				BlockState s = dx == 0 && dy == 0 ? Blocks.CONCRETE.pick(DyeColor.LIGHT_BLUE).defaultBlockState()
						: (dx != 0 && dy != 0) ? Blocks.CONCRETE.pick(DyeColor.RED).defaultBlockState() : WHITE;
				set(x + dx, y + dy, z, s);
			}
		}
	}

	/** Maison du restaurant (x -9..7, z -5..5) : murs y 21..26, toit mansardé rouge, cheminée, enseigne. */
	private void tier3() {
		int x0 = -9;
		int x1 = 7;
		int z0 = -5;
		int z1 = 5;
		for (int x = x0; x <= x1; x++) {
			for (int z = z0; z <= z1; z++) {
				boolean edge = x == x0 || x == x1 || z == z0 || z == z1;
				for (int y = 21; y <= 26; y++) {
					if (edge) {
						boolean corner = (x == x0 || x == x1) && (z == z0 || z == z1);
						set(x, y, z, corner ? DARK : y == 26 ? WHITE : MINT);
					} else {
						set(x, y, z, AIR);
					}
				}
			}
		}
		for (int s = -1; s <= 1; s += 2) {
			for (int x : new int[] {-6, -2, 2}) {
				archWindow(x, 22, s * 5, true);
			}
			archWindow(x0, 22, s * 3, false);
		}
		redDoor(x1, 21, 0, Direction.WEST, false);
		set(x1 + 1, 24, 0, facing(Blocks.SPRUCE_WALL_SIGN, Direction.EAST));
		specials.add(new Special(x1 + 1, 24, 0, new String[] {"", "RESTAURANT", "~ Baratie ~", ""}, null));
		// toit mansardé : anneaux d'escaliers rouges qui rentrent d'un bloc par étage, dalles au sommet
		for (int k = 0; k <= 4; k++) {
			int ax = x0 - 1 + k;
			int bx = x1 + 1 - k;
			int az = z0 - 1 + k;
			int bz = z1 + 1 - k;
			int y = 27 + k;
			for (int x = ax; x <= bx; x++) {
				for (int z = az; z <= bz; z++) {
					Direction d = z == az ? Direction.SOUTH : z == bz ? Direction.NORTH : x == ax ? Direction.EAST : x == bx ? Direction.WEST : null;
					if (d != null) {
						set(x, y, z, stairs(Blocks.MANGROVE_STAIRS, d));
					}
				}
			}
		}
		for (int x = x0 + 4; x <= x1 - 4; x++) {
			for (int z = z0 + 4; z <= z1 - 4; z++) {
				set(x, 32, z, slab(Blocks.MANGROVE_SLAB, SlabType.BOTTOM));
			}
		}
		for (int y = 27; y <= 35; y++) {
			set(-7, y, 3, Blocks.BRICKS);
		}
		set(-7, 36, 3, Blocks.CAMPFIRE);
		// lanternes aux angles de la terrasse
		for (int x : new int[] {-12, 10}) {
			for (int s = -1; s <= 1; s += 2) {
				set(x, 21, s * 6, DARK_FENCE);
				set(x, 22, s * 6, Blocks.LANTERN);
			}
		}
	}

	/** Poupe : caisson rouge à liserés jaunes contre l'arrière du 1er étage, avec porte. */
	private void stern() {
		for (int x = -28; x <= -T1X; x++) {
			for (int z = -3; z <= 3; z++) {
				for (int y = -2; y <= 13; y++) {
					boolean shell = x == -28 || Math.abs(z) == 3 || y == 13 || y <= 1;
					if (!shell) {
						set(x, y, z, AIR);
						continue;
					}
					boolean trim = (Math.abs(z) == 3 && (x == -28 || y == 13)) || (y == 13 && x == -28) || y == 12 && Math.abs(z) == 3;
					set(x, y, z, trim ? YELLOW : y <= 1 ? DARK : RED);
				}
			}
		}
		redDoor(-28, 2, 0, Direction.EAST, false);
		for (int z = -3; z <= 3; z++) {
			set(-28, 14, z, DARK_FENCE);
		}
		for (int y = 2; y <= 7; y++) {
			set(-T1X, y, 0, AIR);
			set(-T1X, y, 1, y <= 3 ? AIR : RED);
			set(-T1X, y, -1, y <= 3 ? AIR : RED);
		}
	}

	/**
	 * Tête de poisson à la proue : demi-ellipsoïde blanc (x >= 23), bouche ouverte de y 2 à 5 (fond noir, trois
	 * canons), lèvre supérieure et grosse lèvre inférieure orange qui dépasse, un œil de chaque côté.
	 */
	private void head() {
		double hx = 23;
		double hy = 5;
		double rx = 14;
		double ry = 8;
		double rz = 11;
		for (int x = 23; x <= 40; x++) {
			for (int y = -4; y <= 14; y++) {
				for (int z = -12; z <= 12; z++) {
					double e = sq((x - hx) / rx) + sq((y - hy) / ry) + sq(z / rz);
					if (e > 1.0) {
						continue;
					}
					if (x <= 24 && y >= 2 && y <= 8 && oct(x, z, T1X, T1Z, T1C)) {
						continue;   // l'avant de la salle du restaurant garde son mur
					}
					// tête pleine et blanche (une coque d'un bloc laisserait voir l'intérieur entre les marches)
					set(x, y, z, WHITE);
				}
			}
		}
		// bouche : cavité ouverte, fond et palais noirs, langue rouge, canons
		for (int x = 29; x <= 40; x++) {
			for (int y = 2; y <= 5; y++) {
				for (int z = -7; z <= 7; z++) {
					if (at(x, y, z) != null) {
						set(x, y, z, x <= 29 ? BLACK : AIR);
					}
				}
			}
			for (int z = -7; z <= 7; z++) {
				if (at(x, 1, z) != null && x >= 30) {
					set(x, 1, z, Blocks.CONCRETE.pick(DyeColor.RED).defaultBlockState());
				}
			}
		}
		for (int z : new int[] {-4, 0, 4}) {
			for (int x = 30; x <= 33; x++) {
				set(x, 3, z, Blocks.POLISHED_BLACKSTONE.defaultBlockState());
			}
			set(34, 3, z, Blocks.BLACKSTONE.defaultBlockState());
		}
		// lèvres
		for (int z = -8; z <= 8; z++) {
			double fz = sq(z / rz);
			int topEdge = (int) Math.floor(hx + rx * Math.sqrt(Math.max(0, 1 - sq((6 - hy) / ry) - fz)));
			for (int x = 29; x <= topEdge + 1; x++) {
				set(x, 6, z, ORANGE);
			}
			for (int y = 0; y <= 1; y++) {
				int lowEdge = (int) Math.floor(hx + rx * Math.sqrt(Math.max(0, 1 - sq((y - hy) / ry) - fz)));
				int reach = lowEdge + 3 - Math.abs(z) / 3;
				for (int x = 29; x <= reach; x++) {
					set(x, y, z, y == 1 && x >= 30 && x <= lowEdge - 1 && Math.abs(z) <= 7 ? Blocks.CONCRETE.pick(DyeColor.RED).defaultBlockState() : ORANGE);
				}
			}
		}
		// yeux (anneau noir, prunelle noire)
		for (int s = -1; s <= 1; s += 2) {
			for (int x = 27; x <= 35; x++) {
				for (int y = 6; y <= 12; y++) {
					double d = Math.sqrt(sq(x - 31) + sq(y - 9));
					if (d > 2.3) {
						continue;
					}
					int zs = outerZ(x, y, s);
					// seulement sur le flanc (pas sur le dessus de la tête)
					if (zs == Integer.MIN_VALUE || Math.abs(zs) < 6) {
						continue;
					}
					set(x, y, zs, d >= 1.6 || d <= 0.6 ? BLACK : WHITE);
				}
			}
		}
	}

	/** z de la surface extérieure de la tête en (x, y), côté s. */
	private int outerZ(int x, int y, int s) {
		for (int z = s * 12; z != 0; z -= s) {
			BlockState b = at(x, y, z);
			if (b != null && !b.isAir()) {
				return z;
			}
		}
		return Integer.MIN_VALUE;
	}

	private static double sq(double v) {
		return v * v;
	}

	/**
	 * Mât vert en (mx, 0) de y0 à top, hune (plateforme à barrières), drapeau rouge au sommet, et voiles bombées vers
	 * l'avant (sails : {bas, haut (vergue), demi-largeur}), rayées jaune et blanc.
	 */
	private void mast(int mx, int y0, int top, int[][] sails) {
		for (int y = y0; y <= top; y++) {
			set(mx, y, 0, MINT_PANEL);
		}
		set(mx, top + 1, 0, Blocks.BANNER.pick(DyeColor.RED).defaultBlockState());
		int nest = top - 3;
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				if (dx == 0 && dz == 0) {
					continue;
				}
				set(mx + dx, nest, dz, slab(Blocks.DARK_OAK_SLAB, SlabType.TOP));
				set(mx + dx, nest + 1, dz, DARK_FENCE);
			}
		}
		for (int[] sail : sails) {
			int bottom = sail[0];
			int yard = sail[1];
			int half = sail[2];
			for (int z = -half - 1; z <= half + 1; z++) {
				set(mx, yard, z, Blocks.SPRUCE_LOG.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Z));
			}
			int rows = yard - bottom;
			for (int y = bottom; y < yard; y++) {
				for (int z = -half; z <= half; z++) {
					int b = bulge(y, z, bottom, rows, half);
					int lo = b;
					for (int[] n : new int[][] {{y + 1, z}, {y - 1, z}, {y, z + 1}, {y, z - 1}}) {
						if (n[0] >= bottom && n[0] < yard && Math.abs(n[1]) <= half) {
							lo = Math.min(lo, bulge(n[0], n[1], bottom, rows, half));
						}
					}
					// bas de voile arrondi
					double edge = Math.abs(z) / (double) half;
					if (y == bottom && edge > 0.75) {
						continue;
					}
					BlockState wool = Blocks.WOOL.pick(Math.floorMod(z + half, 4) < 2 ? DyeColor.YELLOW : DyeColor.WHITE).defaultBlockState();
					for (int x = mx + 1 + lo; x <= mx + 1 + b; x++) {
						set(x, y, z, wool);
					}
				}
			}
		}
	}

	/** Voile gonflée en arc horizontal (comme sur la maquette), un peu moins au ras de la bordure basse. */
	private static int bulge(int y, int z, int bottom, int rows, int half) {
		double across = 1.0 - sq(z / (double) (half + 1));
		return (int) Math.round(2.2 * across * (y == bottom ? 0.6 : 1.0));
	}

	// ------------------------------------------------------------------ intérieur

	private void interior() {
		BlockState barrelUp = Blocks.BARREL.defaultBlockState().trySetValue(BlockStateProperties.FACING, Direction.UP);
		// --- salle du restaurant (y 2..7) : tables nappées et chaises, lustres
		int[] tx = {-15, -9, 5, 11};
		int[] tz = {-6, 0, 6};
		DyeColor[] cloths = {DyeColor.WHITE, DyeColor.RED, DyeColor.WHITE};
		for (int x : tx) {
			for (int i = 0; i < tz.length; i++) {
				int z = tz[i];
				set(x, 2, z, Blocks.DARK_OAK_FENCE);
				set(x, 3, z, Blocks.CARPET.pick(cloths[i]).defaultBlockState());
				set(x + 1, 2, z, stairs(Blocks.SPRUCE_STAIRS, Direction.EAST));
				set(x - 1, 2, z, stairs(Blocks.SPRUCE_STAIRS, Direction.WEST));
				set(x, 2, z + 1, stairs(Blocks.SPRUCE_STAIRS, Direction.SOUTH));
				set(x, 2, z - 1, stairs(Blocks.SPRUCE_STAIRS, Direction.NORTH));
				set(x, 7, z, Blocks.IRON_CHAIN);
				set(x, 6, z, hangingLantern());
			}
		}
		// tapis rouge entre les deux portes
		for (int z = -10; z <= 10; z++) {
			for (int x = -1; x <= 1; x++) {
				set(x, 2, z, Blocks.CARPET.pick(DyeColor.RED).defaultBlockState());
			}
		}
		// bar (côté proue) : comptoir, tabourets, tonneaux et étagères derrière
		for (int z = -6; z <= 6; z++) {
			set(17, 2, z, Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Z));
			if (Math.floorMod(z, 3) == 0) {
				set(16, 2, z, stairs(Blocks.SPRUCE_STAIRS, Direction.WEST));
			}
		}
		set(17, 3, -6, Blocks.LANTERN);
		set(17, 3, 6, Blocks.LANTERN);
		set(17, 3, -3, Blocks.BREWING_STAND);
		set(17, 3, 0, Blocks.CAKE);
		set(17, 3, 3, Blocks.DECORATED_POT);
		for (int z = -5; z <= 5; z++) {
			if (oct(20, z, T1X, T1Z, T1C) && !octEdge(20, z, T1X, T1Z, T1C)) {
				set(20, 2, z, Blocks.BARREL.defaultBlockState().trySetValue(BlockStateProperties.FACING, Direction.WEST));
				set(20, 3, z, Blocks.BARREL.defaultBlockState().trySetValue(BlockStateProperties.FACING, Direction.WEST));
			}
		}
		// aquariums de part et d'autre du bar
		for (int s = -1; s <= 1; s += 2) {
			for (int x = 18; x <= 20; x++) {
				for (int dz = 0; dz <= 2; dz++) {
					int z = s * (8 + dz);
					if (!oct(x, z, T1X, T1Z, T1C) || octEdge(x, z, T1X, T1Z, T1C)) {
						continue;
					}
					boolean wall = x == 18 || x == 20 || dz == 0 || dz == 2;
					set(x, 2, z, wall ? Blocks.GLASS.defaultBlockState() : Blocks.WATER.defaultBlockState());
					set(x, 3, z, wall ? Blocks.GLASS.defaultBlockState() : Blocks.WATER.defaultBlockState());
					set(x, 4, z, Blocks.DARK_OAK_SLAB.defaultBlockState());
				}
			}
		}
		// échelle vers la cuisine, les couchettes et le toit (contre un pilier près de la poupe)
		for (int y = 2; y <= 20; y++) {
			set(-19, y, 0, DARK);
			set(-18, y, 0, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.EAST));
		}
		// --- cuisine (y 9..13)
		for (int x = -12; x <= 12; x++) {
			int k = Math.floorMod(x, 4);
			BlockState s = k == 0 ? facing(Blocks.SMOKER, Direction.SOUTH) : k == 1 ? facing(Blocks.FURNACE, Direction.SOUTH)
					: k == 2 ? Blocks.CAMPFIRE.defaultBlockState() : facing(Blocks.SMOKER, Direction.SOUTH);
			set(x, 9, -7, s);
			if (k == 3) {
				set(x, 10, -7, facing(Blocks.SPRUCE_SHELF, Direction.SOUTH));
				specials.add(new Special(x, 10, -7, null, new ItemStack[] {new ItemStack(Items.COOKED_COD), new ItemStack(Items.COOKED_SALMON), new ItemStack(Items.BREAD)}));
			}
		}
		for (int x = -12; x <= 12; x++) {
			int k = Math.floorMod(x, 5);
			if (k == 0) {
				set(x, 9, 7, facing(Blocks.CHEST, Direction.NORTH));
				specials.add(new Special(x, 9, 7, null, new ItemStack[] {new ItemStack(Items.COD, 8), new ItemStack(Items.SALMON, 6),
						new ItemStack(Items.BREAD, 6), new ItemStack(Items.COOKED_BEEF, 4), new ItemStack(Items.PUMPKIN_PIE, 3)}));
			} else if (k == 2) {
				set(x, 9, 7, Blocks.WATER_CAULDRON.defaultBlockState().setValue(BlockStateProperties.LEVEL_CAULDRON, 3));
			} else {
				set(x, 9, 7, barrelUp);
			}
		}
		for (int x = -8; x <= 8; x++) {
			for (int z = -1; z <= 1; z++) {
				set(x, 9, z, slab(Blocks.SPRUCE_SLAB, SlabType.TOP));
			}
			if (Math.floorMod(x, 4) == 0) {
				set(x, 10, 0, Blocks.CAKE);
				set(x, 13, 0, hangingLantern());
			}
		}
		set(14, 9, 0, Blocks.CRAFTING_TABLE);
		set(15, 9, 0, Blocks.SMITHING_TABLE);
		// --- couchettes (y 15..19)
		for (int x = -14; x <= 14; x += 4) {
			for (int s = -1; s <= 1; s += 2) {
				BlockState bed = Blocks.BED.pick(s > 0 ? DyeColor.BLUE : DyeColor.WHITE).defaultBlockState()
						.trySetValue(BlockStateProperties.HORIZONTAL_FACING, s > 0 ? Direction.SOUTH : Direction.NORTH);
				set(x, 15, s * 6, bed.trySetValue(BlockStateProperties.BED_PART, BedPart.FOOT));
				set(x, 15, s * 7, bed.trySetValue(BlockStateProperties.BED_PART, BedPart.HEAD));
				set(x + 1, 15, s * 7, barrelUp);
				set(x + 1, 16, s * 7, Blocks.CANDLE.defaultBlockState().setValue(BlockStateProperties.LIT, true));
			}
			set(x, 19, 0, hangingLantern());
		}
		// --- bureau du chef (maison du restaurant)
		for (int z = -4; z <= 4; z++) {
			set(-8, 21, z, Blocks.BOOKSHELF);
			set(-8, 22, z, z == 0 ? Blocks.LECTERN.defaultBlockState().trySetValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST) : Blocks.BOOKSHELF.defaultBlockState());
		}
		set(-4, 21, 3, Blocks.BED.pick(DyeColor.RED).defaultBlockState().trySetValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH)
				.trySetValue(BlockStateProperties.BED_PART, BedPart.FOOT));
		set(-4, 21, 4, Blocks.BED.pick(DyeColor.RED).defaultBlockState().trySetValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH)
				.trySetValue(BlockStateProperties.BED_PART, BedPart.HEAD));
		set(0, 21, -3, slab(Blocks.DARK_OAK_SLAB, SlabType.TOP));
		set(1, 21, -3, slab(Blocks.DARK_OAK_SLAB, SlabType.TOP));
		set(0, 22, -3, Blocks.CANDLE.defaultBlockState().setValue(BlockStateProperties.LIT, true));
		set(0, 21, -2, stairs(Blocks.SPRUCE_STAIRS, Direction.SOUTH));
		set(3, 21, 4, facing(Blocks.CHEST, Direction.NORTH));
		specials.add(new Special(3, 21, 4, null, new ItemStack[] {new ItemStack(Items.GOLDEN_APPLE), new ItemStack(Items.MAP),
				new ItemStack(Items.SPYGLASS), new ItemStack(Items.GOLD_INGOT, 4)}));
		for (int x = -6; x <= 4; x++) {
			for (int z = -2; z <= 2; z++) {
				set(x, 21, z, at(x, 21, z) == null || at(x, 21, z).isAir() ? Blocks.CARPET.pick(DyeColor.RED).defaultBlockState() : at(x, 21, z));
			}
		}
		set(-1, 26, 0, hangingLantern());
		// équipage : deux serveurs dans la salle, un cuisinier
		crew.add(new Crew(13.5, 2, -3.5));
		crew.add(new Crew(-3.5, 2, 4.5));
		crew.add(new Crew(0.5, 10, 3.5));
	}

	// ------------------------------------------------------------------ raccords

	/** Raccorde barrières et vitres à leurs voisins (barrières, vitres, blocs pleins). */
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
						boolean link = n != null && !n.isAir() && (fence
								? n.getBlock() instanceof FenceBlock || n.canOcclude()
								: n.getBlock() instanceof IronBarsBlock || n.canOcclude() || n.is(Blocks.GLASS));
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
