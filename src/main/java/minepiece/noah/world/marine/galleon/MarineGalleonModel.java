package minepiece.noah.world.marine.galleon;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.Direction;
import minepiece.noah.item.ModItems;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;

/**
 * Galion de la Marine, le deuxième navire de la Marine (l'autre est le grand navire de guerre du paquet marine) :
 * modèle 3D d'un galion de guerre de la Marine (style des navires de la Marine de One Piece : coque bleu marine et blanche,
 * château arrière haut, trois mâts aux voiles blanches à la mouette et au mot « MARINE »), calculé une seule fois (repère
 * local, avant rotation) : x le long du navire (proue à +x), z en travers, y = 0 au niveau de la mer (l'eau s'arrête en
 * y = -1).
 *
 * - coque galbée de partout : tonture (la coque se relève vers la proue et la poupe, ceinture et bande des
 *   sabords suivent la courbe), largeur qui varie sans partie droite, flancs bombés qui rentrent en haut, quille en
 *   banane, proue évasée ; décrochés adoucis par des escaliers de la même couleur ; ligne de flottaison et ceinture
 *   sombres, bordé bleu marine, bande blanche percée de sabords noirs, liseré bleu et garde-corps ; tableau arrière plat ;
 * - gaillard d'avant (pont en y = 9) avec un gros canon double sur une barbette, étrave sombre, ancres, beaupré et
 *   grand foc ;
 * - pont principal (y = 6) : écoutille, caillebotis, tonneaux ;
 * - château arrière à deux étages (dunette en y = 9, puis y = 12) : flancs et tableau blancs percés de grandes
 *   fenêtres sombres, galerie de poupe, barre, cabine du capitaine, lanternes ;
 * - trois mâts (bas-mâts épais), hunes à garde-corps, haubans, vergues aux bouts effilés, voiles bombées en trapèze ;
 *   pavillon blanc de la Marine au grand mât, flammes bleu clair ailleurs ;
 * - aménagements intérieurs (de l'air, jamais l'eau de la mer), tous éclairés :
 *   - château arrière : cabine du capitaine (bureau face à la porte, lit, bibliothèque, tapis), salle des cartes, carré
 *     des officiers (lits, table, lutrin) ;
 *   - gaillard d'avant : cuisine (fumoir, four, chaudron, plan de travail, gâteau, provisions) ;
 *   - entrepont (sous le pont principal) : armurerie (sabres et pistolets dans des cadres, porte-armures, canon de rechange, boulets,
 *     poudre, cible),
 *     couchettes superposées de l'équipage, réfectoire (longue table, bancs), prison à l'avant (cellules à barreaux,
 *     portes de fer ouvertes par levier) ;
 *   - cale (tout en bas) : tonneaux, foin, sacs, boulets, citrouilles et melons le long des bords ;
 *   - coffres à butin (tables minepiece:chests/galion/*) dans chaque pièce.
 * Les barrières sont raccordées ici (le modèle connaît tous ses voisins).
 */
public final class MarineGalleonModel {
	public static final int MIN_X = -34;
	public static final int MAX_X = 42;
	public static final int MIN_Y = -6;
	public static final int MAX_Y = 56;
	public static final int MIN_Z = -16;
	public static final int MAX_Z = 16;
	private static final int SX = MAX_X - MIN_X + 1;
	private static final int SY = MAX_Y - MIN_Y + 1;
	private static final int SZ = MAX_Z - MIN_Z + 1;

	/** Un Marine de l'équipage (gunner : tireur). */
	public record Crew(double x, double y, double z, boolean gunner) {}

	/** Coffre (ou tonneau) rempli à la génération avec la table de butin minepiece:chests/<table>. */
	public record Loot(int x, int y, int z, String table) {}

	/** Cadre accroché au mur dans la case (x, y, z), tourné vers facing, avec un objet. */
	public record Frame(int x, int y, int z, Direction facing, Item item) {}

	/** Porte-armure dans la case (x, y, z), tourné vers facing : plastron de fer et sabre de la Marine. */
	public record Stand(int x, int y, int z, Direction facing) {}

	private static MarineGalleonModel instance;

	private final List<BlockState> palette = new ArrayList<>();
	private final Map<BlockState, Short> index = new HashMap<>();
	private final short[] cells = new short[SX * SY * SZ];
	private final List<Crew> crew = new ArrayList<>();
	private final List<Loot> loot = new ArrayList<>();
	private final List<Frame> frames = new ArrayList<>();
	private final List<Stand> stands = new ArrayList<>();

	public static synchronized MarineGalleonModel get() {
		if (instance == null) {
			instance = new MarineGalleonModel();
		}
		return instance;
	}

	private MarineGalleonModel() {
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

	public List<Loot> loot() {
		return loot;
	}

	public List<Frame> frames() {
		return frames;
	}

	public List<Stand> stands() {
		return stands;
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

	/** Pose seulement si la case est vide (cordages : ils ne coupent ni voile ni vergue). */
	private void soft(int x, int y, int z, BlockState s) {
		BlockState cur = at(x, y, z);
		if (cur == null || cur.isAir()) set(x, y, z, s);
	}

	private void fill(int x0, int y0, int z0, int x1, int y1, int z1, BlockState s) {
		for (int y = Math.min(y0, y1); y <= Math.max(y0, y1); y++)
			for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++)
				for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++) set(x, y, z, s);
	}

	// ------------------------------------------------------------------ palette

	/** Bordé : bleu marine (la peinture des navires de la Marine). */
	private static final BlockState HULL = Blocks.CONCRETE.pick(DyeColor.BLUE).defaultBlockState();
	/** Ligne de flottaison, ceinture, étrave : noir bleuté. */
	private static final BlockState DARK = Blocks.POLISHED_BLACKSTONE.defaultBlockState();
	/** Bande des sabords, châteaux, cloisons : blanc (le blanc et le bleu de la Marine). */
	private static final BlockState BAND = Blocks.CONCRETE.pick(DyeColor.WHITE).defaultBlockState();
	private static final BlockState GUNPORT = Blocks.CONCRETE.pick(DyeColor.BLACK).defaultBlockState();
	private static final BlockState WINDOW = Blocks.STAINED_GLASS.pick(DyeColor.BLACK).defaultBlockState();
	private static final BlockState DECK = Blocks.OAK_PLANKS.defaultBlockState();
	private static final BlockState PLANK = Blocks.SPRUCE_PLANKS.defaultBlockState();
	private static final BlockState RAIL = Blocks.DARK_OAK_FENCE.defaultBlockState();
	private static final BlockState MAST = axis(Blocks.STRIPPED_OAK_LOG, Direction.Axis.Y);
	private static final BlockState YARD = axis(Blocks.SPRUCE_LOG, Direction.Axis.Z);
	private static final BlockState YARD_END = Blocks.SPRUCE_FENCE.defaultBlockState();
	private static final BlockState BOOM = axis(Blocks.SPRUCE_LOG, Direction.Axis.X);
	private static final BlockState TOP = slab(Blocks.SPRUCE_SLAB, SlabType.TOP);
	private static final BlockState SAIL = Blocks.WOOL.pick(DyeColor.WHITE).defaultBlockState();
	/** Mouette et lettres « MARINE » : bleu foncé, bien lisible sur le blanc. */
	private static final BlockState MARK = Blocks.WOOL.pick(DyeColor.BLUE).defaultBlockState();
	private static final BlockState PENNANT = Blocks.WOOL.pick(DyeColor.LIGHT_BLUE).defaultBlockState();
	private static final BlockState TURRET = Blocks.CONCRETE.pick(DyeColor.LIGHT_GRAY).defaultBlockState();
	private static final BlockState GUN = Blocks.CONCRETE.pick(DyeColor.GRAY).defaultBlockState();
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

	private static BlockState trapdoor(Block b, Direction d, boolean open, boolean top) {
		return b.defaultBlockState().setValue(TrapDoorBlock.FACING, d).setValue(TrapDoorBlock.OPEN, open)
				.setValue(TrapDoorBlock.HALF, top ? Half.TOP : Half.BOTTOM);
	}

	// ------------------------------------------------------------------ forme de la coque

	/** Poupe : le tableau arrière est en x = STERN. */
	private static final int STERN = -28;
	/** Avant du gaillard d'avant, de la dunette et du château de poupe. */
	private static final int FORE = 19, QUARTER = -13, POOP = -22;
	/** Mâts. */
	private static final int FORE_MAST = 15, MAIN_MAST = 0, MIZZEN = -16;

	/** Pont le plus haut au-dessus de x (y du bloc de pont). */
	static int topDeck(int x) {
		if (x >= FORE) return 9;
		if (x <= POOP) return 12;
		if (x <= QUARTER) return 9;
		return 6;
	}

	/**
	 * Tonture : de combien la coque se relève vers les bouts (0 au milieu, 3 à la proue, 2 à la poupe). Le liseré du pont
	 * principal, la ceinture et la bande des sabords suivent cette courbe.
	 */
	private static double sheer(int x) {
		double t = (x - 2) / 30.0;
		return x >= 2 ? 3.2 * t * t : 2.2 * t * t;
	}

	static int lift(int x) {
		return (int) Math.round(sheer(x));
	}

	/**
	 * Haut du bordé (liseré), garde-corps par-dessus : pavois du pont principal qui remonte vers l'avant, gaillard d'avant
	 * dont le pavois se relève jusqu'à la pointe, dunette, château de poupe avec un couronnement plus haut au bout.
	 */
	private static int sideTop(int x) {
		if (x >= FORE) return Math.max(10, 9 + lift(x));
		if (x <= POOP) return x <= POOP - 3 ? 14 : 13;
		if (x <= QUARTER) return 10;
		return 7 + lift(x);
	}

	/**
	 * Largeur en plan (0..1), courbe d'un bout à l'autre (pas de partie droite) : la plus large vers x = 4, proue en
	 * ogive, arrière qui se resserre doucement jusqu'au tableau.
	 */
	private static double plan(double xe) {
		if (xe > 32.5 || xe < STERN) return 0;
		if (xe >= 4) return 1 - Math.pow((xe - 4) / 28.5, 2.5);
		return 1 - 0.32 * Math.pow((4 - xe) / 32.0, 2.2);
	}

	/** Quille en banane : elle remonte franchement vers les deux bouts. */
	private static double keel(int x) {
		return -5 + 4 * Math.pow(Math.abs(x - 2) / 30.0, 2.2);
	}

	/**
	 * Section : flancs bombés, la coque est la plus large vers y = 3 puis rentre en douceur vers le haut (le château de
	 * poupe est nettement plus étroit en haut), fond arrondi ; à l'avant, l'œuvre morte s'évase et s'avance en montant.
	 */
	static boolean inHull(int x, int y, int z) {
		if (y > sideTop(x)) return false;
		double kb = keel(x);
		if (y < kb) return false;
		double xe = x > 4 ? x - 0.3 * Math.max(0, y - 3) : x;
		double p = plan(xe);
		if (p <= 0.02) return false;
		double s = y >= 3 ? 1 - 0.25 * Math.pow((y - 3) / 8.0, 2)
				: Math.sqrt(Math.max(0, 1 - Math.pow((3 - y) / (3 - kb + 0.6), 2)));
		return Math.abs(z) <= 8.6 * p * s + 0.25;
	}

	/**
	 * Le bloc touche l'extérieur par un côté. Au-dessus du pont, un voisin en x plus bas qui donne sur le même pont ne
	 * compte pas (pavois qui se relève : pas de mur en travers du pont).
	 */
	private static boolean exposed(int x, int y, int z) {
		if (!inHull(x, y, z - 1) || !inHull(x, y, z + 1)) return true;
		int d = topDeck(x);
		for (int dx = -1; dx <= 1; dx += 2) {
			if (!inHull(x + dx, y, z) && (y <= d || topDeck(x + dx) != d || !inHull(x + dx, d, z))) return true;
		}
		return false;
	}

	private static boolean shell(int x, int y, int z) {
		return exposed(x, y, z) || !inHull(x, y - 1, z);
	}

	/** Bord en travers (le bloc touche l'extérieur côté bâbord ou tribord). */
	private static boolean sideEdge(int x, int y, int z) {
		return !inHull(x, y, z + 1) || !inHull(x, y, z - 1);
	}

	/** Demi-largeur intérieure (z max d'un bloc de pont) en (x, y). */
	private static int edgeZ(int x, int y) {
		int z = 0;
		while (inHull(x, y, z + 1)) z++;
		return z;
	}

	// ------------------------------------------------------------------ construction

	private void build() {
		hull();
		decks();
		castles();
		turret(24);
		mast(FORE_MAST, 6, new int[][] {{14, 12, 2}, {11, 9, 1}, {8, 6, 0}}, false);
		mast(MAIN_MAST, 6, new int[][] {{14, 12, 2}, {12, 10, 1}, {9, 7, 0}}, true);
		mast(MIZZEN, 9, new int[][] {{11, 9, 1}, {9, 7, 0}}, false);
		bowsprit();
		details();
		rooms();
		// équipage : sur le pont principal (on y marche en y = 7), deux tireurs sur le gaillard et la dunette,
		// un gardien devant la prison et un dans la cale
		double[][] spots = {{6, 3}, {6, -3}, {-3, 3}, {-5, -3}, {12, -2}, {-9, 3}};
		for (double[] s : spots) crew.add(new Crew(s[0] + 0.5, 7, s[1] + 0.5, false));
		crew.add(new Crew(22.5, 10, 4.5, true));
		crew.add(new Crew(-25.5, 13, 3.5, true));
		crew.add(new Crew(23.5, 3, 0.5, false));
		crew.add(new Crew(7.5, -2, 0.5, false));
	}

	/** Bordé : couleurs par rang, ceinture en escaliers, sabords, châteaux lavande à fenêtres ; garde-corps. */
	private void hull() {
		for (int x = MIN_X; x <= MAX_X; x++) {
			for (int z = MIN_Z; z <= MAX_Z; z++) {
				for (int y = MIN_Y; y <= MAX_Y; y++) {
					if (!inHull(x, y, z)) continue;
					set(x, y, z, shell(x, y, z) ? smooth(x, y, z, skin(x, y, z)) : AIR);   // intérieur : de l'air (jamais l'eau)
				}
				int top = sideTop(x);
				if (inHull(x, top, z) && exposed(x, top, z)) set(x, top + 1, z, RAIL);
			}
		}
	}

	/** Couleur du bordé : les bandes suivent la tonture (décalées de lift(x) vers le haut aux deux bouts). */
	private static BlockState skin(int x, int y, int z) {
		int top = sideTop(x), o = lift(x);
		if (y <= 0) return DARK;   // ligne de flottaison
		if (y == top) return HULL;   // liseré bleu marine sous le garde-corps
		if (y == 3 + o) return DARK;   // ceinture
		if (y < 3 + o) return HULL;
		if (x <= QUARTER) return castle(x, y, z, top);
		// bande blanche des sabords (sabords noirs), comme les vaisseaux de ligne
		if (y <= 6 + o) {
			return y == 5 + o && x >= -11 && x <= 25 && Math.floorMod(x, 4) == 0 && sideEdge(x, y, z) && Math.abs(z) >= 3 ? GUNPORT : BAND;
		}
		return HULL;
	}

	/**
	 * Arrondit la coque : un bloc de bordé dont le dessus (ou le dessous) est à l'air devient un escalier de la même
	 * couleur tourné vers l'intérieur, comme un bordé qui s'incurve (ceinture, bouchain, avancée de la proue).
	 */
	private static BlockState smooth(int x, int y, int z, BlockState b) {
		Block st = b == HULL ? Blocks.CONCRETE_STAIRS.pick(DyeColor.BLUE) : b == DARK ? Blocks.POLISHED_BLACKSTONE_STAIRS
				: b == BAND ? Blocks.CONCRETE_STAIRS.pick(DyeColor.WHITE) : null;
		if (st == null) return b;
		if (y < sideTop(x) && !inHull(x, y + 1, z)) {
			Direction d = inward(x, y + 1, z);
			if (d != null) return stairs(st, d, false);
		}
		if (!inHull(x, y - 1, z)) {
			Direction d = inward(x, y - 1, z);
			if (d != null) return stairs(st, d, true);
		}
		return b;
	}

	/** Côté où la coque continue au rang y (vers l'axe du navire), ou null. */
	private static Direction inward(int x, int y, int z) {
		boolean n = inHull(x, y, z - 1), s = inHull(x, y, z + 1), w = inHull(x - 1, y, z), e = inHull(x + 1, y, z);
		if (z > 0 && n && !s) return Direction.NORTH;
		if (z < 0 && s && !n) return Direction.SOUTH;
		if (x > 0 && w && !e) return Direction.WEST;
		if (x < 0 && e && !w) return Direction.EAST;
		if (n && !s) return Direction.NORTH;
		if (s && !n) return Direction.SOUTH;
		if (w && !e) return Direction.WEST;
		if (e && !w) return Direction.EAST;
		return null;
	}

	/** Château arrière : blanc, grandes fenêtres sombres sur deux étages (flancs et tableau), bandeau bleu entre les deux. */
	private static BlockState castle(int x, int y, int z, int top) {
		if (top >= 13 && y == 9) return HULL;   // bandeau bleu entre les deux étages
		boolean row = y == 7 || y == 8 || top >= 13 && (y == 10 || y == 11);
		if (row) {
			if (x == STERN) {
				int a = Math.abs(z);
				if (a <= 1 || a >= 3 && a < edgeZ(x, y)) return WINDOW;
			} else if (sideEdge(x, y, z) && x <= QUARTER - 1 && x > STERN + 1 && Math.floorMod(x + 1, 3) != 0) {
				return WINDOW;
			}
		}
		return BAND;
	}

	/** Ponts : pont principal (y = 6) partout, gaillard et dunette (y = 9), château de poupe (y = 12). */
	private void decks() {
		for (int x = MIN_X; x <= MAX_X; x++)
			for (int z = MIN_Z; z <= MAX_Z; z++) {
				if (inHull(x, 6, z) && !shell(x, 6, z)) set(x, 6, z, DECK);
				int d = topDeck(x);
				if (d >= 9 && inHull(x, 9, z) && !shell(x, 9, z)) set(x, 9, z, DECK);
				if (d >= 12 && inHull(x, 12, z) && !shell(x, 12, z)) set(x, 12, z, DECK);
			}
		// escaliers (deux de large, de chaque bord) : pont principal -> gaillard, pont principal -> dunette,
		// dunette -> château de poupe ; on ouvre le garde-corps en haut
		// (la proue et le château de poupe sont plus étroits : leurs escaliers sont plus près de l'axe)
		for (int k = 0; k < 3; k++) {
			for (int z : new int[] {-5, -4, 4, 5}) stair(FORE - 3 + k, 7 + k, z, Direction.EAST);
			for (int z : new int[] {-6, -5, 5, 6}) stair(QUARTER + 3 - k, 7 + k, z, Direction.WEST);
			for (int z : new int[] {-4, -3, 3, 4}) stair(POOP + 3 - k, 10 + k, z, Direction.WEST);
		}
		for (int z : new int[] {-5, -4, 4, 5}) fill(FORE, sideTop(FORE), z, FORE, sideTop(FORE) + 1, z, AIR);
		for (int z : new int[] {-6, -5, 5, 6}) fill(QUARTER, sideTop(QUARTER), z, QUARTER, sideTop(QUARTER) + 1, z, AIR);
		for (int z : new int[] {-4, -3, 3, 4}) fill(POOP, sideTop(POOP), z, POOP, sideTop(POOP) + 1, z, AIR);
		// écoutille et échelle vers l'entrepont
		fill(4, 6, -1, 5, 6, 0, AIR);
		for (int y = -2; y <= 6; y++) {
			set(2, y, 0, y == 6 ? DECK : PLANK);   // poteau qui porte l'échelle
			set(3, y, 0, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.EAST));
		}
		// caillebotis (trappes fermées, à fleur de pont)
		for (int z = -1; z <= 1; z++)
			for (int x : new int[] {8, 9, 10, -7, -6, -5}) set(x, 6, z, trapdoor(Blocks.DARK_OAK_TRAPDOOR, Direction.NORTH, false, true));
	}

	/** Marche d'escalier en (x, y, z) qui monte vers d, pleine en dessous. */
	private void stair(int x, int y, int z, Direction d) {
		set(x, y, z, stairs(Blocks.SPRUCE_STAIRS, d, false));
		int base = y >= 10 ? 10 : 7;
		for (int yy = base; yy < y; yy++) set(x, yy, z, PLANK);
	}

	/** Cloisons des châteaux (portes, fenêtres), cabine du capitaine, galerie de poupe, gouvernail. */
	private void castles() {
		bulkhead(FORE, 7, 9, Direction.WEST);
		bulkhead(QUARTER, 7, 9, Direction.EAST);
		bulkhead(POOP, 10, 12, Direction.EAST);
		// galerie de poupe : balcon devant les fenêtres de la cabine, consoles en dessous
		int e = edgeZ(STERN, 10);
		for (int z = -e; z <= e; z++) {
			set(STERN - 1, 9, z, TOP);
			set(STERN - 2, 9, z, TOP);
			set(STERN - 2, 10, z, RAIL);
			if (Math.abs(z) == e) set(STERN - 1, 10, z, RAIL);
			if (Math.abs(z) == 2 || Math.abs(z) == e) set(STERN - 1, 8, z, stairs(Blocks.SPRUCE_STAIRS, Direction.EAST, true));
		}
		// gouvernail
		for (int y = -2; y <= 7; y++) {
			set(STERN - 1, y, 0, Blocks.DARK_OAK_PLANKS);
			if (y <= 4) set(STERN - 2, y, 0, Blocks.DARK_OAK_PLANKS);
		}
	}

	/** Cloison blanche en travers en x, de y0 à y1, porte au milieu, deux fenêtres. */
	private void bulkhead(int x, int y0, int y1, Direction face) {
		for (int y = y0; y <= y1; y++)
			for (int z = MIN_Z; z <= MAX_Z; z++) {
				if (!inHull(x, y, z) || sideEdge(x, y, z)) continue;
				set(x, y, z, y == y0 + 1 && Math.abs(z) == 3 ? GLASS : BAND);
			}
		door(x, y0, 0, face, Blocks.SPRUCE_DOOR);
	}

	private void door(int x, int y, int z, Direction face, Block b) {
		BlockState door = b.defaultBlockState().setValue(DoorBlock.FACING, face).setValue(DoorBlock.HINGE, DoorHingeSide.LEFT);
		set(x, y, z, door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
		set(x, y + 1, z, door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
	}

	private static BlockState hanging() {
		return Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);
	}

	/**
	 * Gros canon de proue : barbette blanche sur le gaillard, plateau gris, tourelle en dôme gris clair, deux longs fûts
	 * qui passent au-dessus de l'étrave.
	 */
	private void turret(int cx) {
		for (int dx = -4; dx <= 4; dx++)
			for (int dz = -4; dz <= 4; dz++) {
				double r = Math.hypot(dx, dz);
				if (r <= 3.2) {
					set(cx + dx, 10, dz, BAND);
					set(cx + dx, 11, dz, BAND);
					set(cx + dx, 12, dz, GUN);
				}
				for (int dy = 1; dy <= 3; dy++)
					if (r + (dy - 1) * 0.9 <= 2.7) set(cx + dx, 12 + dy, dz, TURRET);
			}
		for (int dz : new int[] {-1, 1})
			for (int k = 2; k <= 8; k++) set(cx + k, 14, dz, k == 8 ? MUZZLE : GUN);
		set(cx - 1, 16, 0, slab(Blocks.SMOOTH_STONE_SLAB, SlabType.BOTTOM));
	}

	/**
	 * Mât en mx posé sur le pont y = base : voiles empilées ({demi-largeur, hauteur, motif}, motif 2 = mouette + « MARINE »,
	 * 1 = mouette, 0 = unie), chaque voile pend sous sa vergue, la suivante part juste au-dessus ; bas-mât épais, hune à
	 * garde-corps, haubans ; pavillon de la Marine (grand mât) ou flamme bleu clair en tête.
	 */
	private void mast(int mx, int base, int[][] sails, boolean flag) {
		int y = base + 5;
		int firstYard = 0, lastYard = 0;
		for (int i = 0; i < sails.length; i++) {
			int hw = sails[i][0], h = sails[i][1];
			sail(mx, y + h, y, hw, sails[i][2]);
			int yard = y + h + 1;
			if (i == 0) firstYard = yard;
			lastYard = yard;
			y = yard + 1;
		}
		int top = lastYard + 6;
		for (int yy = -2; yy <= top; yy++) set(mx, yy, 0, MAST);
		for (int yy = base + 1; yy < firstYard; yy++) {   // bas-mât épais
			set(mx - 1, yy, 0, MAST);
			set(mx, yy, 1, MAST);
			set(mx, yy, -1, MAST);
		}
		// hune : plate-forme derrière le mât, à la hauteur de la basse vergue, garde-corps
		for (int dx = -3; dx <= 0; dx++)
			for (int dz = -2; dz <= 2; dz++) {
				if (dx == 0 && dz == 0) continue;
				set(mx + dx, firstYard, dz, TOP);
				if (dx == -3 || Math.abs(dz) == 2) set(mx + dx, firstYard + 1, dz, RAIL);
			}
		// haubans : une ligne continue par bord, du garde-corps jusque sous la hune
		int hx = mx - 1, st = sideTop(hx), ez = edgeZ(hx, st);
		int y0 = st + 2, y1 = firstYard - 1, last = ez;
		for (int yy = y0; yy <= y1; yy++) {
			int zz = (int) Math.round(ez + (2 - ez) * (yy - y0) / (double) Math.max(1, y1 - y0));
			for (int k = Math.min(zz, last); k <= Math.max(zz, last); k++) {   // marche : on relie au rang du dessous
				soft(hx, yy, k, RAIL);
				soft(hx, yy, -k, RAIL);
			}
			last = zz;
		}
		if (flag) {
			// pavillon blanc de la Marine (petite mouette bleue), qui flotte vers l'avant
			for (int k = 1; k <= 8; k++)
				for (int r = 0; r < 4; r++) {
					int col = k - 1;
					boolean g = r >= 1 && r <= 2 && col < FLAG_GULL[0].length() && FLAG_GULL[r - 1].charAt(col) == '#';
					set(mx + k, top - r, 0, g ? MARK : SAIL);
				}
		} else {
			for (int k = 1; k <= 7; k++) {
				set(mx + k, top, 0, PENNANT);
				if (k <= 4) set(mx + k, top - 1, 0, PENNANT);
			}
		}
	}

	private static final String[] FLAG_GULL = {".##.##.", "#..#..#"};

	/**
	 * Voile carrée sous sa vergue (yTop = rang du haut, yBot = rang du bas) : toile pleine un peu plus étroite en haut,
	 * gonflée vers l'avant en arc de haut en bas (creux le plus profond au milieu, la toile revient sur la vergue en haut
	 * et sur la vergue du dessous en bas). Chaque marche de l'arc est adoucie par des escaliers en laine, devant et
	 * derrière : vue de côté la voile est une courbe lisse, vue de face une toile nette où la mouette et « MARINE » ne
	 * sont pas déformés.
	 */
	private void sail(int mx, int yTop, int yBot, int hw, int motif) {
		for (int z = -hw - 1; z <= hw + 1; z++) set(mx + 1, yTop + 1, z, Math.abs(z) >= hw ? YARD_END : YARD);
		int h = yTop - yBot;
		int depth = h >= 11 ? 3 : 2;
		int[] d = new int[h + 1];
		for (int row = 0; row <= h; row++) d[row] = (int) Math.round(depth * Math.sin(Math.PI * (row + 0.5) / (h + 1)));
		for (int row = 0; row <= h; row++) {
			int y = yTop - row, x = mx + 1 + d[row];
			int w = width(hw, h, row);
			for (int z = -w; z <= w; z++) {
				int col = hw - z;   // motif vu de face (depuis +x, la gauche du spectateur est +z)
				boolean m = mark(motif, hw, h, col, row);
				set(x, y, z, m ? MARK : SAIL);
				if (row == h || Math.abs(z) > width(hw, h, row + 1)) continue;
				boolean mb = mark(motif, hw, h, col, row + 1);
				if (d[row + 1] == d[row] + 1) {          // la toile avance en descendant
					set(x + 1, y, z, cloth(m, Direction.WEST, false));
					set(x, y - 1, z, cloth(mb, Direction.EAST, true));
				} else if (d[row + 1] == d[row] - 1) {   // elle recule en descendant
					set(x, y - 1, z, cloth(mb, Direction.WEST, true));
					set(x - 1, y, z, cloth(m, Direction.EAST, false));
				}
			}
		}
	}

	/** Demi-largeur de la voile au rang row (le tiers du haut est plus étroit d'un bloc de chaque côté). */
	private static int width(int hw, int h, int row) {
		return hw - (row <= h / 3 ? 1 : 0);
	}

	/** Escalier de laine (blanc, ou bleu sur le motif) qui adoucit un pli de la voile. */
	private static BlockState cloth(boolean mark, Direction d, boolean top) {
		return stairs(Blocks.WOOL_STAIRS.pick(mark ? DyeColor.BLUE : DyeColor.WHITE), d, top);
	}

	/**
	 * Pixel bleu du motif (col depuis la gauche vue de face, row depuis le haut) : 2 = grande mouette + « MARINE »
	 * centré dessous (le blanc entre « MAR » et « INE » tombe pile sur l'axe : le foc et le beaupré, vus de face, ne
	 * coupent aucune lettre),
	 * 1 = mouette au milieu, 0 = voile unie.
	 */
	private static boolean mark(int motif, int hw, int h, int col, int row) {
		return switch (motif) {
			case 2 -> gull(hw, col - hw, row - 1) || glyph(col - (hw - 13), row - 7);
			case 1 -> gull(hw, col - hw, row - (h + 1 - (hw >= 13 ? GULL_BIG : GULL).length) / 2);
			default -> false;
		};
	}

	/**
	 * Mouette de la Marine vue de face : tête au centre, ailes en arcs épais qui retombent en pointe, corps et queue
	 * dessous. Grande (25 x 5) sur les basses voiles, petite (21 x 4) ailleurs.
	 */
	private static final String[] GULL_BIG = {
			"....######.###.######....",
			"..###....#######....###..",
			".##........###........##.",
			"##.........###.........##",
			"#...........#...........#"};
	private static final String[] GULL = {
			"...#####.###.#####...",
			".##....#######....##.",
			"##.......###.......##",
			"#.........#.........#"};

	/** dc = écart à la colonne du milieu de la voile. */
	private static boolean gull(int hw, int dc, int row) {
		String[] g = hw >= 13 ? GULL_BIG : GULL;
		int col = dc + g[0].length() / 2;
		return row >= 0 && row < g.length && col >= 0 && col < g[0].length() && g[row].charAt(col) == '#';
	}

	private static final Map<Character, String[]> FONT = Map.of(
			'M', new String[] {"#...#", "##.##", "#.#.#", "#...#", "#...#"},
			'A', new String[] {".#.", "#.#", "###", "#.#", "#.#"},
			'R', new String[] {"##.", "#.#", "##.", "#.#", "#.#"},
			'I', new String[] {"###", ".#.", ".#.", ".#.", "###"},
			'N', new String[] {"#...#", "##..#", "#.#.#", "#..##", "#...#"},
			'E', new String[] {"###", "#..", "##.", "#..", "###"});

	/** Pixel (col, row) du mot « MARINE » (27 de large : « MAR » 13, blanc, « INE » 13 ; col depuis la gauche, row depuis le haut). */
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

	/** Beaupré incliné qui part du gaillard, grand foc triangulaire jusqu'en haut du mât de misaine. */
	private void bowsprit() {
		for (int k = 0; k <= 10; k++) set(30 + k, 12 + k / 4, 0, BOOM);
		set(41, 14, 0, YARD_END);
		triangle(39, 15, 25, 20, 19, 40);
	}

	/**
	 * Voile triangulaire dans le plan z = 0 (amure, point d'écoute, point de drisse). Chaque case est découpée en quatre
	 * quarts : pleine si les quatre sont dans la voile, escalier de laine s'il en manque un, dalle s'il ne reste que la
	 * moitié haute ou basse : les bords en biais sont lissés au lieu de faire des marches d'un bloc.
	 */
	private void triangle(int ax, int ay, int bx, int by, int cx, int cy) {
		int x0 = Math.min(ax, Math.min(bx, cx)), x1 = Math.max(ax, Math.max(bx, cx));
		int y0 = Math.min(ay, Math.min(by, cy)), y1 = Math.max(ay, Math.max(by, cy));
		for (int x = x0 - 1; x <= x1 + 1; x++)
			for (int y = y0 - 1; y <= y1 + 1; y++) {
				// quarts : 0 = bas-ouest, 1 = bas-est, 2 = haut-ouest, 3 = haut-est
				boolean[] q = new boolean[4];
				int n = 0;
				for (int k = 0; k < 4; k++) {
					int hits = 0;
					for (int i = 0; i < 2; i++)
						for (int j = 0; j < 2; j++) {
							double px = x - 0.5 + (k % 2) * 0.5 + 0.125 + i * 0.25;
							double py = y - 0.5 + (k / 2) * 0.5 + 0.125 + j * 0.25;
							if (inTriangle(px, py, ax, ay, bx, by, cx, cy)) hits++;
						}
					q[k] = hits >= 2;
					if (q[k]) n++;
				}
				BlockState b = null;
				if (n == 4) {
					b = SAIL;
				} else if (n == 3) {
					boolean bottom = q[0] && q[1];   // le quart manquant est en haut : escalier posé
					boolean westFull = bottom ? q[2] : q[0];
					b = stairs(Blocks.WOOL_STAIRS.pick(DyeColor.WHITE), westFull ? Direction.WEST : Direction.EAST, !bottom);
				} else if (n == 2 && q[0] && q[1]) {
					b = slab(Blocks.WOOL_SLAB.pick(DyeColor.WHITE), SlabType.BOTTOM);
				} else if (n == 2 && q[2] && q[3]) {
					b = slab(Blocks.WOOL_SLAB.pick(DyeColor.WHITE), SlabType.TOP);
				}
				if (b != null) soft(x, y, 0, b);
			}
	}

	private static boolean inTriangle(double px, double py, int ax, int ay, int bx, int by, int cx, int cy) {
		double d1 = (px - bx) * (ay - by) - (ax - bx) * (py - by);
		double d2 = (px - cx) * (by - cy) - (bx - cx) * (py - cy);
		double d3 = (px - ax) * (cy - ay) - (cx - ax) * (py - ay);
		boolean neg = d1 < 0 || d2 < 0 || d3 < 0, pos = d1 > 0 || d2 > 0 || d3 > 0;
		return !(neg && pos);
	}

	/** Barre, étrave, ancres, tonneaux, lanternes sur les garde-corps. */
	private void details() {
		// étrave sombre : une arête tout le long de la pointe de la proue
		for (int y = -2; y <= 12; y++) {
			int tip = FORE;
			while (inHull(tip + 1, y, 0)) tip++;
			if (inHull(tip, y, 0)) set(tip + 1, y, 0, DARK);
		}
		// ancres pendues de chaque bord de la proue (chaîne depuis le liseré)
		int ez = edgeZ(27, 8) + 1;
		for (int s : new int[] {-1, 1}) {
			for (int y = 6; y < sideTop(27); y++) set(27, y, ez * s, Blocks.IRON_CHAIN);
			set(27, 5, ez * s, Blocks.ANVIL.defaultBlockState().setValue(AnvilBlock.FACING, Direction.NORTH));
		}
		// barre à roue sur la dunette, devant le château de poupe
		set(-18, 10, 0, RAIL);
		set(-18, 11, 0, trapdoor(Blocks.SPRUCE_TRAPDOOR, Direction.EAST, true, false));
		// tonneaux le long du pavois
		for (int s : new int[] {-1, 1}) {
			set(11, 7, 5 * s, Blocks.BARREL);
			set(12, 7, 5 * s, Blocks.BARREL);
			set(11, 8, 5 * s, Blocks.BARREL);
			set(-8, 7, 6 * s, Blocks.BARREL);
		}
		// lanternes sur les poteaux des garde-corps (fronts des châteaux, coins de la poupe)
		int st = sideTop(STERN), se = edgeZ(STERN, st);
		for (int s : new int[] {-1, 1}) {
			set(FORE, sideTop(FORE) + 2, 2 * s, Blocks.LANTERN);
			set(QUARTER, sideTop(QUARTER) + 2, 4 * s, Blocks.LANTERN);
			set(POOP, sideTop(POOP) + 2, 2 * s, Blocks.LANTERN);
			set(STERN, st + 2, se * s, Blocks.LANTERN);
		}
	}

	// ------------------------------------------------------------------ aménagements intérieurs

	/**
	 * Pièces du navire. Sous le pont principal, un faux-pont (y = 2) sépare l'entrepont (y 3..5) de la cale (y -2..1,
	 * plancher en y = -3) ; les bouts de la cale, trop bas et trop étroits, sont comblés (pas de recoin noir où des
	 * monstres apparaîtraient). Puis l'ameublement, pièce par pièce.
	 */
	private void rooms() {
		for (int x = MIN_X; x <= MAX_X; x++)
			for (int z = MIN_Z; z <= MAX_Z; z++) {
				if (inHull(x, -3, z) && !shell(x, -3, z)) set(x, -3, z, PLANK);
				for (int y = MIN_Y; y <= 1; y++)
					if ((x <= -14 || x >= 18) && air(x, y, z)) set(x, y, z, PLANK);
				if (air(x, 2, z)) set(x, 2, z, PLANK);   // (l'échelle et les mâts traversent)
			}
		hold();
		partition(-18, 3, 5, Direction.EAST);
		partition(19, 3, 5, Direction.WEST);
		armory();
		crewDeck();
		brig();
		galley();
		officers();
		chartRoom();
		captain();
	}

	/** Case d'air à l'intérieur de la coque. */
	private boolean air(int x, int y, int z) {
		BlockState s = at(x, y, z);
		return s != null && s.isAir();
	}

	/** Demi-largeur intérieure en (x, y) : |z| de la dernière case d'air avant le bordé. */
	private static int inner(int x, int y) {
		int z = 0;
		while (inHull(x, y, z + 1) && !shell(x, y, z + 1)) z++;
		return z;
	}

	/** Cloison de planches en travers en x (de y0 à y1), porte au milieu. */
	private void partition(int x, int y0, int y1, Direction face) {
		for (int y = y0; y <= y1; y++)
			for (int z = MIN_Z; z <= MAX_Z; z++)
				if (air(x, y, z)) set(x, y, z, PLANK);
		door(x, y0, 0, face, Blocks.SPRUCE_DOOR);
	}

	/** Coffre tourné vers front, rempli avec minepiece:chests/<table>. */
	private void chest(int x, int y, int z, Direction front, String table) {
		set(x, y, z, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, front));
		loot.add(new Loot(x, y, z, table));
	}

	private static BlockState barrel(Direction d) {
		return Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, d);
	}

	/** Lit : pied en (x, y, z), tête un bloc plus loin vers toHead. */
	private void bed(int x, int y, int z, Direction toHead, DyeColor color) {
		BlockState b = Blocks.BED.pick(color).defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, toHead);
		set(x, y, z, b.setValue(BlockStateProperties.BED_PART, BedPart.FOOT));
		set(x + toHead.getStepX(), y, z + toHead.getStepZ(), b.setValue(BlockStateProperties.BED_PART, BedPart.HEAD));
	}

	private static BlockState facing(Block b, Direction d) {
		return b.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, d);
	}

	private static BlockState candles(int n) {
		return Blocks.CANDLE.defaultBlockState().setValue(CandleBlock.CANDLES, n).setValue(CandleBlock.LIT, true);
	}

	private static BlockState onFloor(Block b, Direction d) {
		return facing(b, d).setValue(FaceAttachedHorizontalDirectionalBlock.FACE, AttachFace.FLOOR);
	}

	private static final BlockState SHELF = slab(Blocks.SPRUCE_SLAB, SlabType.TOP);
	private static final BlockState DESK = slab(Blocks.DARK_OAK_SLAB, SlabType.TOP);
	private static final BlockState WATER_CAULDRON = Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3);

	/**
	 * Cale : marchandises contre chaque bord (une lettre par x de -13 à 17 : B tonneaux debout sur deux rangs, b un seul,
	 * X tonneaux couchés, H foin sur deux rangs et deux de profondeur, h une botte, K boulets, S sacs, P citrouille,
	 * M melon, C coffre, L tonneau à butin), allée au milieu, lanternes au plafond.
	 */
	private void hold() {
		String[] rows = {"HHhBBXX.CKK.SSb..BBXXPM.CbHHhBB", "BBXXhH.KC.SSS.bB..XXBBLMP.CBBhH"};
		for (int side = 0; side < 2; side++) {
			int s = side == 0 ? -1 : 1;
			Direction in = s > 0 ? Direction.NORTH : Direction.SOUTH;
			for (int i = 0; i < rows[side].length(); i++) {
				int x = -13 + i, e = inner(x, -2) * s, e1 = e - s;
				switch (rows[side].charAt(i)) {
					case 'B' -> { set(x, -2, e, barrel(Direction.UP)); set(x, -1, e, barrel(Direction.UP)); }
					case 'b' -> set(x, -2, e, barrel(Direction.UP));
					case 'X' -> { set(x, -2, e, barrel(in)); set(x, -1, e, barrel(in)); }
					case 'H' -> { set(x, -2, e, Blocks.HAY_BLOCK); set(x, -1, e, Blocks.HAY_BLOCK); set(x, -2, e1, Blocks.HAY_BLOCK); }
					case 'h' -> set(x, -2, e, Blocks.HAY_BLOCK);
					case 'K' -> { set(x, -2, e, Blocks.HEAVY_CORE); set(x, -2, e1, Blocks.HEAVY_CORE); }
					case 'S' -> { set(x, -2, e, SAIL); set(x, -2, e1, slab(Blocks.WOOL_SLAB.pick(DyeColor.WHITE), SlabType.BOTTOM)); }
					case 'P' -> set(x, -2, e, Blocks.PUMPKIN);
					case 'M' -> set(x, -2, e, Blocks.MELON);
					case 'C' -> chest(x, -2, e, in, "galion/cale");
					case 'L' -> {
						set(x, -2, e, barrel(Direction.UP));
						loot.add(new Loot(x, -2, e, "galion/cale"));
					}
					default -> { }
				}
			}
		}
		for (int x : new int[] {-10, -4, 6, 12}) set(x, 1, 0, hanging());
	}

	/**
	 * Armurerie (arrière de l'entrepont) : sabres et pistolets de la Marine dans des cadres le long des deux bords,
	 * tonneaux de poudre, boulets, deux coffres, établi de forgeron et meule, deux porte-armures équipés, canon de
	 * rechange sur son affût pointé sur une cible de paille.
	 */
	private void armory() {
		for (int s : new int[] {-1, 1}) {
			Direction in = s > 0 ? Direction.NORTH : Direction.SOUTH;
			for (int x = -26; x <= -21; x++) {
				int e = inner(x, 3) * s;
				switch (x) {
					case -23 -> chest(x, 3, e, in, "galion/armurerie");
					case -24, -22 -> set(x, 3, e, Blocks.HEAVY_CORE);
					default -> set(x, 3, e, barrel(Direction.UP));
				}
			}
			frames.add(new Frame(-25, 4, inner(-25, 4) * s, in, ModItems.MARINE_SABER));
			frames.add(new Frame(-23, 4, inner(-23, 4) * s, in, ModItems.PISTOLET_SILEX_MARINE));
			frames.add(new Frame(-21, 4, inner(-21, 4) * s, in, ModItems.MARINE_SABER));
			int e = inner(-20, 3) * s;
			set(-20, 3, e, s > 0 ? onFloor(Blocks.GRINDSTONE, Direction.EAST) : Blocks.SMITHING_TABLE.defaultBlockState());
			// poudre : tonneaux debout contre le tableau arrière, boulets à côté
			int eb = inner(-27, 3) * s;
			set(-27, 3, eb, barrel(Direction.UP));
			set(-27, 4, eb, barrel(Direction.UP));
			set(-27, 3, eb - s, barrel(Direction.UP));
			set(-27, 3, eb - 2 * s, Blocks.HEAVY_CORE);
			stands.add(new Stand(-26, 3, 3 * s, Direction.EAST));
		}
		// cible de paille contre le tableau
		set(-27, 3, 0, Blocks.HAY_BLOCK);
		set(-27, 4, 0, Blocks.TARGET);
		// canon de rechange : long fût (deux enclumes dans l'axe), culasse, roues, boulets
		BlockState barrelX = Blocks.ANVIL.defaultBlockState().setValue(AnvilBlock.FACING, Direction.EAST);
		set(-26, 3, 0, barrelX);
		set(-25, 3, 0, barrelX);
		set(-24, 3, 0, stairs(Blocks.POLISHED_BLACKSTONE_STAIRS, Direction.EAST, false));
		set(-25, 3, 1, trapdoor(Blocks.DARK_OAK_TRAPDOOR, Direction.SOUTH, true, false));
		set(-25, 3, -1, trapdoor(Blocks.DARK_OAK_TRAPDOOR, Direction.NORTH, true, false));
		set(-23, 3, 1, Blocks.HEAVY_CORE);
		set(-23, 5, 0, hanging());
		set(-20, 5, 0, hanging());
	}

	/**
	 * Entrepont de l'équipage : couchettes superposées tête contre la coque (coffres et tonneaux entre elles), réfectoire
	 * au milieu (longue table, bancs, bougies, gâteau), tonneaux d'eau et chaudron le long des bords, lanternes.
	 */
	private void crewDeck() {
		for (int x : new int[] {-15, -13, -11, -9, -7, -5, 13, 15, 17})
			for (int s : new int[] {-1, 1}) {
				int e = Math.min(inner(x, 3), inner(x, 5));
				Direction out = s > 0 ? Direction.SOUTH : Direction.NORTH;
				bed(x, 3, s * (e - 1), out, DyeColor.WHITE);
				set(x, 4, s * e, SHELF);
				set(x, 4, s * (e - 1), SHELF);
				bed(x, 5, s * (e - 1), out, DyeColor.BLUE);
			}
		chest(-14, 3, inner(-14, 3), Direction.NORTH, "galion/equipage");
		chest(-10, 3, -inner(-10, 3), Direction.SOUTH, "galion/equipage");
		chest(-6, 3, inner(-6, 3), Direction.NORTH, "galion/equipage");
		for (int[] b : new int[][] {{-12, -1}, {-8, 1}}) {
			int z = inner(b[0], 3) * b[1];
			set(b[0], 3, z, barrel(Direction.UP));
			set(b[0], 4, z, Blocks.LANTERN);
		}
		// réfectoire
		for (int x = 6; x <= 12; x++) {
			set(x, 3, 0, x == 6 || x == 12 ? RAIL : SHELF);
			if (x > 6 && x < 12) {
				set(x, 3, 1, stairs(Blocks.SPRUCE_STAIRS, Direction.SOUTH, false));
				set(x, 3, -1, stairs(Blocks.SPRUCE_STAIRS, Direction.NORTH, false));
			}
		}
		set(7, 4, 0, candles(3));
		set(9, 4, 0, Blocks.CAKE);
		set(11, 4, 0, candles(2));
		for (int s : new int[] {-1, 1}) {
			int e = inner(5, 3) * s;
			Direction in = s > 0 ? Direction.NORTH : Direction.SOUTH;
			set(5, 3, e, barrel(in));
			set(6, 3, e, barrel(in));
			set(5, 4, e, barrel(in));
			set(8, 3, inner(8, 3) * s, s > 0 ? WATER_CAULDRON : barrel(Direction.UP));
		}
		for (int x : new int[] {-11, -6, 9, 16}) set(x, 5, 0, hanging());
	}

	/** Prison à l'avant de l'entrepont : deux cellules à barreaux, portes de fer (levier devant), coffre des effets saisis. */
	private void brig() {
		for (int s : new int[] {-1, 1}) {
			for (int y = 3; y <= 5; y++) {
				for (int x = 20; x <= 24; x++) set(x, y, 2 * s, Blocks.IRON_BARS);
				for (int z = 2; z <= inner(25, y); z++) set(25, y, z * s, Blocks.IRON_BARS);
			}
			door(22, 3, 2 * s, s > 0 ? Direction.NORTH : Direction.SOUTH, Blocks.IRON_DOOR);
			set(22, 3, s, onFloor(Blocks.LEVER, Direction.EAST));
			// dans la cellule : paillasse, chaînes, toile d'araignée
			set(20, 3, 5 * s, axis(Blocks.HAY_BLOCK, Direction.Axis.X));
			set(21, 3, 5 * s, axis(Blocks.HAY_BLOCK, Direction.Axis.X));
			set(24, 5, 4 * s, Blocks.IRON_CHAIN);
			set(24, 4, 4 * s, Blocks.IRON_CHAIN);
			set(23, 5, 3 * s, Blocks.COBWEB);
		}
		set(22, 5, 0, hanging());
		// coin du gardien : coffre des effets saisis, tonneaux, lanterne
		chest(27, 3, 0, Direction.WEST, "galion/prison");
		set(26, 3, 2, barrel(Direction.UP));
		set(26, 4, 2, Blocks.LANTERN);
		set(26, 3, -2, barrel(Direction.UP));
	}

	/** Cuisine sous le gaillard d'avant : fumoir, four, plan de travail, chaudron, garde-manger, gâteau. */
	private void galley() {
		set(20, 7, -5, facing(Blocks.SMOKER, Direction.SOUTH).setValue(AbstractFurnaceBlock.LIT, false));
		set(21, 7, -5, facing(Blocks.FURNACE, Direction.SOUTH));
		set(22, 7, -5, Blocks.CRAFTING_TABLE);
		set(23, 7, -4, WATER_CAULDRON);
		set(24, 7, -4, barrel(Direction.UP));
		set(24, 8, -4, Blocks.LANTERN);
		chest(20, 7, 5, Direction.NORTH, "galion/cuisine");
		set(21, 7, 5, SHELF);
		set(21, 8, 5, Blocks.CAKE);
		set(22, 7, 5, SHELF);
		set(22, 8, 5, Blocks.LANTERN);
		set(23, 7, 4, barrel(Direction.UP));
		loot.add(new Loot(23, 7, 4, "galion/cuisine"));
		set(24, 7, 4, SAIL);   // sac de farine
		for (int s : new int[] {-1, 1}) {
			set(26, 7, 3 * s, barrel(Direction.UP));
			set(28, 7, 2 * s, barrel(Direction.UP));
		}
		set(29, 7, 1, Blocks.MELON);
		set(29, 7, -1, Blocks.PUMPKIN);
		set(28, 8, 2, Blocks.LANTERN);
	}

	/** Carré des officiers (sous la dunette) : quatre lits, coffre, table et chaises, lutrin, bibliothèque. */
	private void officers() {
		bulkhead(-22, 7, 8, Direction.EAST);
		for (int s : new int[] {-1, 1}) {
			Direction out = s > 0 ? Direction.SOUTH : Direction.NORTH;
			bed(-21, 7, 4 * s, out, DyeColor.LIGHT_BLUE);
			bed(-19, 7, 5 * s, out, DyeColor.LIGHT_BLUE);
		}
		chest(-20, 7, -5, Direction.SOUTH, "galion/officier");
		set(-20, 7, 5, barrel(Direction.UP));
		set(-20, 8, 5, Blocks.LANTERN);
		set(-16, 7, -3, DESK);
		set(-15, 7, -3, DESK);
		set(-17, 7, -3, stairs(Blocks.DARK_OAK_STAIRS, Direction.WEST, false));
		set(-14, 7, -3, stairs(Blocks.DARK_OAK_STAIRS, Direction.EAST, false));
		set(-16, 8, -3, Blocks.LANTERN);
		set(-15, 8, -3, candles(1));
		set(-15, 7, 5, facing(Blocks.LECTERN, Direction.NORTH));
		set(-14, 7, 6, Blocks.BOOKSHELF);
		set(-14, 8, 6, Blocks.BOOKSHELF);
		set(-17, 7, 6, Blocks.POTTED_FERN);
	}

	/** Salle des cartes (sous le château de poupe, derrière le carré) : table à cartes, bibliothèque, coffre. */
	private void chartRoom() {
		for (int x = -26; x <= -25; x++)
			for (int z = -1; z <= 1; z++) {
				set(x, 7, z, SHELF);
				if (x == -25 && z == 1) set(x, 8, z, Blocks.LANTERN);
				else set(x, 8, z, Blocks.CARPET.pick(DyeColor.WHITE));   // cartes étalées
			}
		for (int x = -25; x <= -24; x++) {
			set(x, 7, -5, Blocks.BOOKSHELF);
			set(x, 8, -5, Blocks.BOOKSHELF);
		}
		chest(-23, 7, -5, Direction.SOUTH, "galion/officier");
		set(-26, 7, 5, Blocks.POTTED_FERN);
		set(-25, 7, 5, Blocks.CARTOGRAPHY_TABLE);
		set(-24, 7, 5, facing(Blocks.LECTERN, Direction.NORTH));
		set(-23, 7, 5, barrel(Direction.UP));
	}

	/** Cabine du capitaine : bureau face à la porte devant les fenêtres de poupe, lit, coffre, bibliothèque, tapis bleu. */
	private void captain() {
		for (int z = -1; z <= 1; z++) set(-26, 10, z, DESK);
		set(-27, 10, 0, stairs(Blocks.DARK_OAK_STAIRS, Direction.WEST, false));
		set(-26, 11, 1, Blocks.LANTERN);
		set(-26, 11, 0, Blocks.CARPET.pick(DyeColor.WHITE));
		set(-26, 11, -1, candles(2));
		bed(-26, 10, -4, Direction.WEST, DyeColor.BLUE);
		chest(-25, 10, -4, Direction.SOUTH, "galion/capitaine");
		set(-23, 10, -4, Blocks.DECORATED_POT);
		set(-27, 10, 4, Blocks.BOOKSHELF);
		set(-26, 10, 4, Blocks.BOOKSHELF);
		for (int x = -25; x <= -24; x++) {
			set(x, 10, 4, Blocks.BOOKSHELF);
			set(x, 11, 4, Blocks.BOOKSHELF);
		}
		set(-23, 10, 4, Blocks.POTTED_FERN);
		for (int x = -25; x <= -23; x++)
			for (int z = -2; z <= 2; z++) set(x, 10, z, Blocks.CARPET.pick(DyeColor.BLUE));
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
