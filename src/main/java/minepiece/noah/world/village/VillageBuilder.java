package minepiece.noah.world.village;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;

import minepiece.noah.MinePiece;
import minepiece.noah.entity.ModEntities;
import minepiece.noah.entity.NpcEntity;
import minepiece.noah.quest.StoryNpcs;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.vehicle.boat.Boat;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.ShelfBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBannerBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.WallHangingSignBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BellAttachType;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Construit le village de départ autour de (cx, cz), la mer étant dans la direction {@code sea} (null = pas de côte).
 * Repère local du village : u vers la mer, v à sa droite.
 *
 * Ordre de construction (tout est fait sur des chunks entièrement générés, chargés d'avance) :
 * 1. emplacements : place centrale, rivage et quai, puis taverne, maisons et champs posés chacun à la hauteur médiane
 *    du sol sous leur emprise (décalés si l'endroit est mouillé, trop pentu ou déjà pris, abandonnés sinon) ;
 * 2. les arbres qui touchent le village sont abattus EN ENTIER (troncs reliés), avant de poser le moindre bloc ;
 * 3. terrain : fondations comblées sous chaque bâtiment, volume dégagé au-dessus (toit compris), raccord en pente douce
 *    tout autour avec le matériau de surface d'origine ;
 * 4. bâtiments, étals, puits, quai avec escalier jusqu'à l'eau ;
 * 5. chemins calculés (plus court chemin sur la grille : contournent les bâtiments, évitent les pentes, passerelles
 *    sur l'eau) et lampadaires ;
 * 6. feuilles orphelines retirées (plus de feuillage flottant), villageois, Makino à la taverne, barques au quai.
 * Bois de sapin dans les biomes de taïga / neige, de chêne ailleurs.
 */
final class VillageBuilder {
	private static final int FLAGS = Block.UPDATE_CLIENTS;
	/** Rayon de la place pavée. */
	private static final double PLAZA_R = 8.5;

	private enum Kind { HOUSE, BIG_HOUSE, TAVERN, FARM }

	private static final class Plot {
		final Kind kind;
		final int w;
		final int d;
		final int wallH;
		final int split;
		final int apron;
		int ax;
		int az;
		Direction facing;
		Rotation rot;
		int y0;
		/** Emprise du bâtiment (murs). */
		int minX;
		int maxX;
		int minZ;
		int maxZ;
		/** Zone aplanie (emprise + parvis). */
		int fMinX;
		int fMaxX;
		int fMinZ;
		int fMaxZ;
		int index;
		/** Maison aménagée en forge (Tetsu, le forgeron). */
		boolean smithy;
		/** Maison aménagée en dojo (Kenji, le maître d'armes). */
		boolean dojo;

		Plot(Kind kind, int w, int d, int wallH, int split, int apron) {
			this.kind = kind;
			this.w = w;
			this.d = d;
			this.wallH = wallH;
			this.split = split;
			this.apron = apron;
		}

		/** Hauteur à dégager au-dessus du sol (toit et cheminée compris). */
		int clearance() {
			return kind == Kind.FARM ? 5 : wallH + (d + 1) / 2 + 4;
		}

		int doorX() {
			return kind == Kind.TAVERN ? 7 : w / 2;
		}
	}

	/** Emplacement prévu (du, dv) ; toSea : façade tournée vers la mer, sinon vers la place. */
	private record Slot(Kind kind, int du, int dv, boolean toSea) {}

	private static final Slot[] SLOTS = {
			new Slot(Kind.TAVERN, -20, 0, true),
			new Slot(Kind.HOUSE, -3, -16, false), new Slot(Kind.HOUSE, -3, 16, false),
			new Slot(Kind.HOUSE, 10, -16, false), new Slot(Kind.HOUSE, 10, 16, false),
			new Slot(Kind.BIG_HOUSE, -19, -22, true), new Slot(Kind.BIG_HOUSE, -19, 22, true),
			new Slot(Kind.HOUSE, -4, -31, true), new Slot(Kind.HOUSE, -4, 31, true),
			new Slot(Kind.HOUSE, 10, -31, true), new Slot(Kind.HOUSE, 10, 31, true),
			new Slot(Kind.FARM, -36, -14, true), new Slot(Kind.FARM, -36, 14, true),
			new Slot(Kind.HOUSE, -34, -32, true), new Slot(Kind.HOUSE, -34, 32, true),
	};

	private final ServerLevel level;
	private final int cx;
	private final int cz;
	private final Direction u;
	private final Direction v;
	private final boolean coast;
	private final RandomSource random;
	private final int sea;
	private final boolean spruce;
	private final List<Plot> plots = new ArrayList<>();
	private final List<BlockPos> shapes = new ArrayList<>();
	/** Colonnes réservées : bâtiments et leur marge, place, étals, quai (le terrain n'y est plus remodelé). */
	private final Set<Long> reserved = new HashSet<>();
	/** Colonnes au revêtement déjà posé (place, parvis, quai) : les chemins n'y touchent pas. */
	private final Set<Long> paved = new HashSet<>();
	/** Colonnes infranchissables pour les chemins (murs, étals, puits, cloche, lampadaires, quai). */
	private final Set<Long> obstacles = new HashSet<>();
	/** Colonnes construites : l'abattage d'un arbre ne s'y propage jamais. */
	private final Set<Long> built = new HashSet<>();
	private final Set<Long> pathCells = new HashSet<>();
	/** Hauteurs du sol mémorisées pendant le choix des emplacements (le terrain n'a pas encore bougé). */
	private final java.util.Map<Long, Integer> groundCache = new java.util.HashMap<>();
	private boolean siting;
	private final List<int[]> lamps = new ArrayList<>();
	private int plazaY;

	// quai (repère local, le long de l'axe u, dv = 0)
	private int shoreK = -1;
	private int landK;
	private int landG;
	private int waterY;
	private int deckY;
	private int stairs;
	private int deckStart;
	private int pierEnd;

	// emprise totale
	private int boxMinX;
	private int boxMaxX;
	private int boxMinZ;
	private int boxMaxZ;
	private BlockPos center;

	VillageBuilder(ServerLevel level, int cx, int cz, Direction sea, RandomSource random) {
		this.level = level;
		this.cx = cx;
		this.cz = cz;
		this.coast = sea != null;
		this.u = sea == null ? Direction.EAST : sea;
		this.v = this.u.getClockWise();
		this.random = random;
		this.sea = level.getSeaLevel();
		var biome = level.getBiome(new BlockPos(cx, this.sea, cz));
		this.spruce = biome.is(BiomeTags.IS_TAIGA) || biome.is(BiomeTags.SPAWNS_SNOW_FOXES);
	}

	/** Centre de la zone sûre (milieu du village et du quai), connu après {@link #build()}. */
	BlockPos center() {
		return center;
	}

	/** Le village a-t-il un quai sur la mer ? */
	boolean hasDock() {
		return shoreK >= 0;
	}

	int buildingCount() {
		return plots.size();
	}

	/** Plan du village construit (positions des bâtiments, du quai), pour les tests visuels. */
	SpawnVillage.Layout layout() {
		List<SpawnVillage.PlotInfo> infos = new ArrayList<>();
		for (Plot p : plots) {
			infos.add(new SpawnVillage.PlotInfo(p.smithy ? "SMITHY" : p.dojo ? "DOJO" : p.kind.name(), p.ax, p.az, p.y0, p.w, p.d, p.rot, p.facing));
		}
		BlockPos landing = null;
		BlockPos end = null;
		if (shoreK >= 0) {
			int[] l = uv(landK, 0);
			int[] e = uv(pierEnd, 0);
			landing = new BlockPos(l[0], landG + 1, l[1]);
			end = new BlockPos(e[0], deckY + 1, e[1]);
		}
		return new SpawnVillage.Layout(new BlockPos(cx, plazaY + 1, cz), center, coast ? u : null, infos, landing, end);
	}

	/** Construit tout et renvoie le point d'apparition (pieds du joueur, sur la place). */
	BlockPos build() {
		loadChunks();
		plazaY = plazaHeight();
		if (coast) {
			findShore();
		}
		siting = true;
		for (Slot s : SLOTS) {
			Plot p = create(s.kind());
			boolean ok = site(p, s.du(), s.dv(), s.toSea(), 7);
			if (!ok && s.kind() == Kind.TAVERN) {
				ok = siteTavern(p);
			}
			if (ok) {
				p.index = plots.size();
				plots.add(p);
			}
		}
		siting = false;
		pickSmithy();
		pickDojo();
		groundCache.clear();
		computeBox();
		clearTrees();
		plaza();
		for (Plot p : plots) {
			terraform(p);
		}
		stalls();
		for (Plot p : plots) {
			switch (p.kind) {
				case HOUSE -> {
					if (p.smithy) {
						smithy(p);
					} else if (p.dojo) {
						dojo(p);
					} else {
						house(p);
					}
				}
				case BIG_HOUSE -> bigHouse(p);
				case TAVERN -> tavern(p);
				case FARM -> farm(p);
			}
			// désormais construit : un arbre abattu plus tard (chemins) ne doit jamais emporter ses rondins
			for (int x = p.fMinX - 2; x <= p.fMaxX + 2; x++) {
				for (int z = p.fMinZ - 2; z <= p.fMaxZ + 2; z++) {
					built.add(key(x, z));
				}
			}
		}
		well();
		if (shoreK >= 0) {
			dock();
		}
		paths();
		fillPits();
		decorate();
		for (BlockPos p : shapes) {
			BlockState s = level.getBlockState(p);
			level.setBlock(p, Block.updateFromNeighbourShapes(s, level, p), FLAGS);
		}
		cleanLeaves();
		villagers();
		int[] sp = uv(0, 3);
		return new BlockPos(sp[0], plazaY + 1, sp[1]);
	}

	/** La maison la plus proche de la place devient la forge de Tetsu (le forgeron qui vend la première épée). */
	private void pickSmithy() {
		Plot best = null;
		for (Plot p : plots) {
			if (p.kind == Kind.HOUSE && (best == null || plazaDist(p.ax, p.az) < plazaDist(best.ax, best.az))) {
				best = p;
			}
		}
		if (best != null) {
			best.smithy = true;
		}
	}

	/** La maison suivante la plus proche de la place devient le dojo de Kenji (le maître d'armes qui enseigne l'Épéiste). */
	private void pickDojo() {
		Plot best = null;
		for (Plot p : plots) {
			if (p.kind == Kind.HOUSE && !p.smithy && (best == null || plazaDist(p.ax, p.az) < plazaDist(best.ax, best.az))) {
				best = p;
			}
		}
		if (best != null) {
			best.dojo = true;
		}
	}

	private static Plot create(Kind k) {
		return switch (k) {
			case HOUSE -> new Plot(k, 9, 7, 4, 0, 0);
			case BIG_HOUSE -> new Plot(k, 11, 9, 8, 4, 0);
			case TAVERN -> new Plot(k, 16, 11, 9, 5, 4);
			case FARM -> new Plot(k, 11, 9, 0, 0, 0);
		};
	}

	// ------------------------------------------------------------------ repères

	private int[] uv(int du, int dv) {
		return new int[] {cx + u.getStepX() * du + v.getStepX() * dv, cz + u.getStepZ() * du + v.getStepZ() * dv};
	}

	/** Colonne monde (x, z) d'un point local (lx, lz) d'un bâtiment (façade : lz = 0, tournée vers le « nord » local). */
	private static int[] local(Plot p, int lx, int lz) {
		BlockPos o = new BlockPos(lx - p.w / 2, 0, lz - p.d / 2).rotate(p.rot);
		return new int[] {p.ax + o.getX(), p.az + o.getZ()};
	}

	private BlockPos at(Plot p, int lx, int dy, int lz) {
		int[] c = local(p, lx, lz);
		return new BlockPos(c[0], p.y0 + dy, c[1]);
	}

	private void put(Plot p, int lx, int dy, int lz, BlockState s) {
		set(at(p, lx, dy, lz), s.rotate(p.rot));
	}

	private void set(BlockPos pos, BlockState s) {
		level.setBlock(pos, s, FLAGS);
		Block b = s.getBlock();
		if (b instanceof FenceBlock || b instanceof IronBarsBlock || b instanceof WallBlock || b instanceof StairBlock) {
			shapes.add(pos);
		}
	}

	private static long key(int x, int z) {
		return BlockPos.asLong(x, 0, z);
	}

	private double plazaDist(int x, int z) {
		double dx = x - cx;
		double dz = z - cz;
		return Math.sqrt(dx * dx + dz * dz);
	}

	private void loadChunks() {
		int[] a = uv(-62, -62);
		int[] b = uv(112, 62);
		int x0 = Math.min(a[0], b[0]);
		int x1 = Math.max(a[0], b[0]);
		int z0 = Math.min(a[1], b[1]);
		int z1 = Math.max(a[1], b[1]);
		for (int x = x0 >> 4; x <= x1 >> 4; x++) {
			for (int z = z0 >> 4; z <= z1 >> 4; z++) {
				level.getChunk(x, z);
			}
		}
	}

	// ------------------------------------------------------------------ terrain

	/** Hauteur du sol réel (sans arbres, plantes, neige, glace) ; à la surface de l'eau pour les colonnes immergées. */
	private int ground(int x, int z) {
		if (siting) {
			return groundCache.computeIfAbsent(key(x, z), k -> scanGround(x, z));
		}
		return scanGround(x, z);
	}

	private int scanGround(int x, int z) {
		int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(x, y, z);
		while (y > level.getMinY()) {
			m.setY(y);
			BlockState s = level.getBlockState(m);
			if (!s.getFluidState().isEmpty()) {
				break;   // surface de l'eau (le tag replaceable_by_trees contient l'eau : à tester avant)
			}
			if (s.isAir() || treeWood(s) || s.is(BlockTags.LEAVES) || s.is(BlockTags.REPLACEABLE_BY_TREES) || s.is(BlockTags.ICE)
					|| (s.canBeReplaced() && s.getFluidState().isEmpty()) || s.is(Blocks.BAMBOO) || s.is(Blocks.CACTUS)
					|| s.is(Blocks.SUGAR_CANE) || s.is(Blocks.PUMPKIN) || s.is(Blocks.MELON) || s.is(Blocks.SWEET_BERRY_BUSH)) {
				y--;
			} else {
				break;
			}
		}
		return y;
	}

	private boolean water(int x, int z, int g) {
		return !level.getFluidState(new BlockPos(x, g, z)).isEmpty();
	}

	/** Premier bloc solide sous la surface de l'eau (g) d'une colonne immergée. */
	private int floorBelow(int x, int g, int z) {
		int y = g;
		while (y > level.getMinY() && !level.getFluidState(new BlockPos(x, y, z)).isEmpty()) {
			y--;
		}
		return y;
	}

	/** Comble une colonne d'eau peu profonde jusqu'à {@code below} - 1 (fondations sur un ruisseau, une mare). */
	private void fillWater(int x, int z, int g, int below, BlockState fill) {
		for (int y = floorBelow(x, g, z) + 1; y < below; y++) {
			level.setBlock(new BlockPos(x, y, z), fill, FLAGS);
		}
	}

	/** Matériau de surface à reprendre quand on remodèle une colonne. */
	private BlockState topOf(int x, int g, int z) {
		BlockState s = level.getBlockState(new BlockPos(x, g, z));
		if (s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.SAND) || s.is(Blocks.RED_SAND) || s.is(Blocks.PODZOL) || s.is(Blocks.MYCELIUM)
				|| s.is(Blocks.COARSE_DIRT) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.GRAVEL) || s.is(Blocks.DIRT)) {
			return s;
		}
		return Blocks.GRASS_BLOCK.defaultBlockState();
	}

	private static BlockState fillOf(BlockState top) {
		if (top.is(Blocks.SAND)) {
			return Blocks.SAND.defaultBlockState();
		}
		if (top.is(Blocks.RED_SAND)) {
			return Blocks.RED_SAND.defaultBlockState();
		}
		if (top.is(Blocks.GRAVEL)) {
			return Blocks.GRAVEL.defaultBlockState();
		}
		return Blocks.DIRT.defaultBlockState();
	}

	/** Bois d'arbre (troncs, champignons géants, ruches) : la charpente d'un arbre, abattue en entier. */
	private static boolean trunk(BlockState s) {
		return s.is(BlockTags.LOGS) || s.is(Blocks.MUSHROOM_STEM) || s.is(Blocks.BROWN_MUSHROOM_BLOCK) || s.is(Blocks.RED_MUSHROOM_BLOCK)
				|| s.is(Blocks.BEE_NEST);
	}

	/** Tout ce qui pousse sur un arbre (charpente, lianes, cabosses) : ignoré pour trouver le sol. */
	private static boolean treeWood(BlockState s) {
		return trunk(s) || s.is(Blocks.VINE) || s.is(Blocks.COCOA);
	}

	/**
	 * Abat l'arbre entier auquel appartient ce bloc : troncs et branches reliés (26 voisins), avec les lianes et
	 * cabosses qui y sont accrochées ; ses feuilles et les lianes qui en pendent partent au nettoyage final. Le
	 * parcours ne suit que la charpente (les lianes relient les arbres entre eux et épuiseraient la limite).
	 */
	private void fellTree(BlockPos start) {
		if (!trunk(level.getBlockState(start))) {
			level.setBlock(start, Blocks.AIR.defaultBlockState(), FLAGS);
			return;
		}
		ArrayDeque<BlockPos> queue = new ArrayDeque<>();
		Set<Long> seen = new HashSet<>();
		queue.add(start);
		seen.add(start.asLong());
		int removed = 0;
		while (!queue.isEmpty() && removed < 3000) {
			BlockPos p = queue.poll();
			if (built.contains(key(p.getX(), p.getZ())) || !trunk(level.getBlockState(p))) {
				continue;
			}
			level.setBlock(p, Blocks.AIR.defaultBlockState(), FLAGS);
			removed++;
			for (Direction d : Direction.values()) {
				BlockPos n = p.relative(d);
				BlockState s = level.getBlockState(n);
				if (s.is(Blocks.VINE) || s.is(Blocks.COCOA)) {
					level.setBlock(n, Blocks.AIR.defaultBlockState(), FLAGS);
				}
			}
			for (int dx = -1; dx <= 1; dx++) {
				for (int dy = -1; dy <= 1; dy++) {
					for (int dz = -1; dz <= 1; dz++) {
						BlockPos n = p.offset(dx, dy, dz);
						if (seen.add(n.asLong())) {
							queue.add(n);
						}
					}
				}
			}
		}
	}

	/** Vide (air) de y0 à y1 inclus ; un tronc rencontré fait tomber tout son arbre. */
	private void clear(int x, int z, int y0, int y1) {
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(x, y0, z);
		for (int y = y0; y <= y1; y++) {
			m.setY(y);
			BlockState s = level.getBlockState(m);
			if (s.isAir()) {
				continue;
			}
			if (treeWood(s)) {
				fellTree(m.immutable());
			} else {
				level.setBlock(m, Blocks.AIR.defaultBlockState(), FLAGS);
			}
		}
	}

	/** Remodèle une colonne pour que son sol soit à {@code target} (comblée ou arasée), surface naturelle conservée. */
	private void shape(int x, int z, int target, BlockState top, int clearHeight) {
		int g = ground(x, z);
		if (water(x, z, g)) {
			if (g - floorBelow(x, g, z) > 3) {
				return;   // vraie mer : on n'y touche pas
			}
			// eau peu profonde contre un bâtiment : comblée (berge)
			BlockState floor = level.getBlockState(new BlockPos(x, floorBelow(x, g, z), z));
			BlockState bank = floor.is(Blocks.SAND) || floor.is(Blocks.GRAVEL) ? floor : Blocks.GRASS_BLOCK.defaultBlockState();
			fillWater(x, z, g, target, fillOf(bank));
			level.setBlock(new BlockPos(x, target, z), bank, FLAGS);
			clear(x, z, target + 1, Math.max(g, target) + clearHeight);
			return;
		}
		BlockState fill = fillOf(top);
		for (int y = g + 1; y < target; y++) {
			level.setBlock(new BlockPos(x, y, z), fill, FLAGS);
		}
		level.setBlock(new BlockPos(x, target, z), top, FLAGS);
		clear(x, z, target + 1, Math.max(g, target) + clearHeight);
	}

	/** Raccord en pente douce entre une zone plate (hauteur y) et le terrain naturel, sur la couronne r = 1..4. */
	private void blend(int x, int z, int y, int r) {
		if (reserved.contains(key(x, z))) {
			return;
		}
		int g = ground(x, z);
		if (water(x, z, g) || g == y) {
			return;
		}
		int target = y + (int) Math.round((g - y) * r / 5.0);
		shape(x, z, target, topOf(x, g, z), r <= 1 ? 6 : 3);
	}

	// ------------------------------------------------------------------ place

	private int plazaHeight() {
		int[] hs = new int[200];
		int n = 0;
		for (int dx = -6; dx <= 6; dx++) {
			for (int dz = -6; dz <= 6; dz++) {
				if (dx * dx + dz * dz <= 36) {
					hs[n++] = ground(cx + dx, cz + dz);
				}
			}
		}
		Arrays.sort(hs, 0, n);
		return Math.max(sea, hs[n / 2]);
	}

	private void plaza() {
		int outer = (int) Math.ceil(PLAZA_R + 4);
		for (int dx = -outer; dx <= outer; dx++) {
			for (int dz = -outer; dz <= outer; dz++) {
				double r = Math.sqrt(dx * dx + dz * dz);
				int x = cx + dx;
				int z = cz + dz;
				if (r > PLAZA_R) {
					continue;
				}
				long k = key(x, z);
				reserved.add(k);
				paved.add(k);
				int g = ground(x, z);
				if (water(x, z, g)) {
					fillWater(x, z, g, g + 1, Blocks.DIRT.defaultBlockState());
				}
				for (int y = Math.min(g, plazaY - 1) + 1; y < plazaY; y++) {
					level.setBlock(new BlockPos(x, y, z), Blocks.DIRT.defaultBlockState(), FLAGS);
				}
				float f = random.nextFloat();
				BlockState top;
				if (r <= 2.6) {
					top = (f < 0.75F ? Blocks.COBBLESTONE : Blocks.MOSSY_COBBLESTONE).defaultBlockState();
				} else {
					top = (f < 0.45F ? Blocks.DIRT_PATH : f < 0.6F ? Blocks.GRAVEL : f < 0.85F ? Blocks.COBBLESTONE
							: f < 0.95F ? Blocks.MOSSY_COBBLESTONE : Blocks.COARSE_DIRT).defaultBlockState();
				}
				if (r > PLAZA_R - 1.0 && random.nextFloat() < 0.4F) {
					top = Blocks.GRASS_BLOCK.defaultBlockState();
				}
				level.setBlock(new BlockPos(x, plazaY, z), top, FLAGS);
				clear(x, z, plazaY + 1, Math.max(g, plazaY) + 12);
			}
		}
		for (int dx = -outer; dx <= outer; dx++) {
			for (int dz = -outer; dz <= outer; dz++) {
				double r = Math.sqrt(dx * dx + dz * dz);
				if (r > PLAZA_R && r <= PLAZA_R + 4) {
					blend(cx + dx, cz + dz, plazaY, (int) Math.ceil(r - PLAZA_R));
				}
			}
		}
	}

	private void well() {
		int y = plazaY;
		BlockState cob = Blocks.COBBLESTONE.defaultBlockState();
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				BlockPos b = new BlockPos(cx + dx, y, cz + dz);
				obstacles.add(key(b.getX(), b.getZ()));
				level.setBlock(b.below(2), cob, FLAGS);
				boolean middle = dx == 0 && dz == 0;
				BlockState ring = random.nextFloat() < 0.3F ? Blocks.MOSSY_COBBLESTONE.defaultBlockState() : cob;
				level.setBlock(b.below(), middle ? Blocks.WATER.defaultBlockState() : cob, FLAGS);
				level.setBlock(b, middle ? Blocks.WATER.defaultBlockState() : ring, FLAGS);
				level.setBlock(b.above(), middle ? Blocks.AIR.defaultBlockState() : ring, FLAGS);
				if (dx != 0 && dz != 0) {
					set(b.above(2), fence());
					set(b.above(3), fence());
				}
				level.setBlock(b.above(4), slab(SlabType.BOTTOM), FLAGS);
			}
		}
		set(new BlockPos(cx, y + 3, cz), hangingLantern());
		// cloche du village (côté terre)
		int[] b = uv(-4, 0);
		obstacles.add(key(b[0], b[1]));
		level.setBlock(new BlockPos(b[0], y, b[1]), Blocks.STONE_BRICKS.defaultBlockState(), FLAGS);
		level.setBlock(new BlockPos(b[0], y + 1, b[1]), Blocks.BELL.defaultBlockState()
				.trySetValue(BellBlock.FACING, v).trySetValue(BellBlock.ATTACHMENT, BellAttachType.FLOOR), FLAGS);
	}

	/**
	 * Quatre étals de marché sur la place, dans les diagonales (les chemins arrivent par les axes) : comptoir de
	 * tonneaux avec une étagère de marchandises, poteaux, auvent de laine rayée.
	 */
	private void stalls() {
		DyeColor[] colors = {DyeColor.RED, DyeColor.BLUE, DyeColor.YELLOW, DyeColor.GREEN};
		ItemStack[][] goods = {
				{new ItemStack(Items.COD), new ItemStack(Items.SALMON), new ItemStack(Items.TROPICAL_FISH)},
				{new ItemStack(Items.APPLE), new ItemStack(Items.MELON_SLICE), new ItemStack(Items.SWEET_BERRIES)},
				{new ItemStack(Items.BREAD), new ItemStack(Items.COOKIE), new ItemStack(Items.PUMPKIN_PIE)},
				{new ItemStack(Items.COMPASS), new ItemStack(Items.SPYGLASS), new ItemStack(Items.MAP)},
		};
		int i = 0;
		for (int su : new int[] {1, -1}) {
			for (int sv : new int[] {1, -1}) {
				stall(su, sv, colors[i], goods[i]);
				i++;
			}
		}
	}

	private void stall(int su, int sv, DyeColor color, ItemStack[] goods) {
		int y = plazaY;
		Direction toCustomer = su > 0 ? u.getOpposite() : u;
		for (int a = 0; a < 3; a++) {
			int dv = sv * (4 + a);
			int[] front = uv(su * 4, dv);
			int[] back = uv(su * 5, dv);
			for (int[] c : new int[][] {front, back}) {
				long k = key(c[0], c[1]);
				reserved.add(k);
				obstacles.add(k);
				built.add(k);
				clear(c[0], c[1], y + 1, y + 4);
			}
			boolean side = a != 1;
			// comptoir (devant) : tonneaux, étagère de marchandises au milieu, poteaux aux bouts
			set(new BlockPos(front[0], y + 1, front[1]), Blocks.BARREL.defaultBlockState().trySetValue(BlockStateProperties.FACING, Direction.UP));
			if (side) {
				set(new BlockPos(front[0], y + 2, front[1]), fence());
			} else {
				BlockPos shelf = new BlockPos(front[0], y + 2, front[1]);
				set(shelf, Blocks.SPRUCE_SHELF.defaultBlockState().setValue(ShelfBlock.FACING, toCustomer));
				fill(shelf, goods);
			}
			// arrière : poteaux aux bouts, caisse au milieu
			if (side) {
				set(new BlockPos(back[0], y + 1, back[1]), fence());
				set(new BlockPos(back[0], y + 2, back[1]), fence());
			} else {
				set(new BlockPos(back[0], y + 1, back[1]), a == 1 && su > 0 ? Blocks.HAY_BLOCK.defaultBlockState()
						: Blocks.BARREL.defaultBlockState().trySetValue(BlockStateProperties.FACING, toCustomer));
			}
			// auvent rayé, qui déborde d'un bloc côté client
			BlockState wool = Blocks.WOOL_SLAB.pick(a == 1 ? DyeColor.WHITE : color).defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
			int[] over = uv(su * 3, dv);
			for (int[] c : new int[][] {front, back, over}) {
				set(new BlockPos(c[0], y + 3, c[1]), wool);
			}
		}
	}

	// ------------------------------------------------------------------ emplacements

	private Direction towardCenter(int du, int dv) {
		if (Math.abs(du) > Math.abs(dv)) {
			return du < 0 ? u : u.getOpposite();
		}
		return dv < 0 ? v : v.getOpposite();
	}

	private static Rotation rotationFor(Direction facing) {
		return switch (facing) {
			case EAST -> Rotation.CLOCKWISE_90;
			case SOUTH -> Rotation.CLOCKWISE_180;
			case WEST -> Rotation.COUNTERCLOCKWISE_90;
			default -> Rotation.NONE;
		};
	}

	private void bounds(Plot p) {
		p.minX = p.minZ = p.fMinX = p.fMinZ = Integer.MAX_VALUE;
		p.maxX = p.maxZ = p.fMaxX = p.fMaxZ = Integer.MIN_VALUE;
		for (int lx = 0; lx < p.w; lx += p.w - 1) {
			for (int lz = -p.apron; lz < p.d; lz++) {
				int[] c = local(p, lx, lz);
				p.fMinX = Math.min(p.fMinX, c[0]);
				p.fMaxX = Math.max(p.fMaxX, c[0]);
				p.fMinZ = Math.min(p.fMinZ, c[1]);
				p.fMaxZ = Math.max(p.fMaxZ, c[1]);
				if (lz >= 0) {
					p.minX = Math.min(p.minX, c[0]);
					p.maxX = Math.max(p.maxX, c[0]);
					p.minZ = Math.min(p.minZ, c[1]);
					p.maxZ = Math.max(p.maxZ, c[1]);
				}
			}
		}
	}

	/** Décalages essayés autour de l'emplacement prévu, du plus proche au plus lointain. */
	private static List<int[]> tries(int radius) {
		List<int[]> out = new ArrayList<>();
		for (int a = -radius; a <= radius; a++) {
			for (int b = -radius; b <= radius; b++) {
				if ((a & 1) == 0 && (b & 1) == 0 || a == 0 || b == 0) {
					out.add(new int[] {a, b});
				}
			}
		}
		out.sort(Comparator.comparingInt(t -> t[0] * t[0] + t[1] * t[1]));
		return out;
	}

	/**
	 * Cherche un emplacement acceptable près de (du, dv) : sol sec (ou eau de 3 blocs au plus sur un quart de
	 * l'emprise au maximum : ruisseau, mare, qui seront comblés), dénivelé de {@code maxSpread} blocs au plus (le
	 * terrain est ensuite arasé et les fondations comblées), sans chevauchement.
	 * La taverne, indispensable, cherche plus loin que les maisons.
	 */
	private boolean site(Plot p, int du, int dv, boolean toSea, int maxSpread) {
		for (int[] t : tries(p.kind == Kind.TAVERN ? 12 : 6)) {
			int tu = du + t[0];
			int tv = dv + t[1];
			int[] c = uv(tu, tv);
			p.ax = c[0];
			p.az = c[1];
			p.facing = toSea ? u : towardCenter(tu, tv);
			p.rot = rotationFor(p.facing);
			bounds(p);
			if (overlaps(p)) {
				continue;
			}
			int cells = (p.fMaxX - p.fMinX + 1) * (p.fMaxZ - p.fMinZ + 1);
			int[] hs = new int[cells];
			int n = 0;
			int wet = 0;
			boolean ok = true;
			for (int x = p.fMinX; x <= p.fMaxX && ok; x++) {
				for (int z = p.fMinZ; z <= p.fMaxZ; z++) {
					int g = ground(x, z);
					if (water(x, z, g)) {
						if (g - floorBelow(x, g, z) > 3 || ++wet > cells / 4) {
							ok = false;
							break;
						}
					} else if (g < sea - 1) {
						ok = false;
						break;
					}
					hs[n++] = g;
				}
			}
			if (!ok) {
				continue;
			}
			Arrays.sort(hs, 0, n);
			if (hs[n - 1] - hs[0] > maxSpread) {
				continue;
			}
			p.y0 = Math.max(sea, hs[n / 2]);
			for (int x = p.fMinX - 1; x <= p.fMaxX + 1; x++) {
				for (int z = p.fMinZ - 1; z <= p.fMaxZ + 1; z++) {
					reserved.add(key(x, z));
				}
			}
			for (int x = p.minX; x <= p.maxX; x++) {
				for (int z = p.minZ; z <= p.maxZ; z++) {
					obstacles.add(key(x, z));
				}
			}
			return true;
		}
		return false;
	}

	/** Emplacements de secours de la taverne (côté terre, de part et d'autre), essayés avec une pente de plus en plus forte. */
	private static final int[][] TAVERN_ANCHORS = {{-20, 0}, {-19, -22}, {-19, 22}, {-33, 0}, {-6, -24}, {-6, 24}, {-33, -22}, {-33, 22}};

	/** La taverne est indispensable : autres emplacements, puis terrain plus pentu (arasé et comblé ensuite). */
	private boolean siteTavern(Plot p) {
		for (int spread : new int[] {7, 10, 14}) {
			for (int[] a : TAVERN_ANCHORS) {
				if (site(p, a[0], a[1], true, spread)) {
					MinePiece.LOGGER.info("Taverne posée en secours en ({}, {}), dénivelé toléré {}", a[0], a[1], spread);
					return true;
				}
			}
		}
		MinePiece.LOGGER.warn("Village de départ : aucun emplacement pour la taverne");
		return false;
	}

	private boolean overlaps(Plot p) {
		// la place et ses étals
		int nx = Math.max(p.fMinX, Math.min(cx, p.fMaxX)) - cx;
		int nz = Math.max(p.fMinZ, Math.min(cz, p.fMaxZ)) - cz;
		if (nx * nx + nz * nz < (PLAZA_R + 4) * (PLAZA_R + 4)) {
			return true;
		}
		// le couloir du quai (de la place jusqu'au bout du ponton)
		if (shoreK >= 0) {
			for (int k = 0; k <= pierEnd + 2; k += 2) {
				for (int dv = -4; dv <= 4; dv += 2) {
					int[] c = uv(k, dv);
					if (c[0] >= p.fMinX - 1 && c[0] <= p.fMaxX + 1 && c[1] >= p.fMinZ - 1 && c[1] <= p.fMaxZ + 1) {
						return true;
					}
				}
			}
		}
		for (Plot o : plots) {
			if (p.fMinX - 3 <= o.fMaxX && p.fMaxX + 3 >= o.fMinX && p.fMinZ - 3 <= o.fMaxZ && p.fMaxZ + 3 >= o.fMinZ) {
				return true;
			}
		}
		return false;
	}

	/** Emprise totale (bâtiments, place, quai) et centre de la zone sûre. */
	private void computeBox() {
		boxMinX = cx - 14;
		boxMaxX = cx + 14;
		boxMinZ = cz - 14;
		boxMaxZ = cz + 14;
		for (Plot p : plots) {
			include(p.fMinX - 9, p.fMinZ - 9);
			include(p.fMaxX + 9, p.fMaxZ + 9);
		}
		if (shoreK >= 0) {
			for (int k = 0; k <= pierEnd + 2; k++) {
				for (int dv = -7; dv <= 7; dv += 14) {
					int[] c = uv(k, dv);
					include(c[0], c[1]);
				}
			}
		}
		center = new BlockPos((boxMinX + boxMaxX) / 2, plazaY, (boxMinZ + boxMaxZ) / 2);
		double reach = Math.max(Math.hypot(boxMinX - center.getX(), boxMinZ - center.getZ()), Math.hypot(boxMaxX - center.getX(), boxMaxZ - center.getZ()));
		if (reach > SafeZone.RADIUS) {
			MinePiece.LOGGER.warn("Village de départ plus grand que la zone sûre ({} > {} blocs)", (int) reach, SafeZone.RADIUS);
		}
	}

	private void include(int x, int z) {
		boxMinX = Math.min(boxMinX, x);
		boxMaxX = Math.max(boxMaxX, x);
		boxMinZ = Math.min(boxMinZ, z);
		boxMaxZ = Math.max(boxMaxZ, z);
	}

	/**
	 * Abat les arbres qui touchent le village (bâtiments + 5 blocs, place, couloir du quai) AVANT toute construction :
	 * plus de tronc coupé net ni de feuillage qui traverse un toit.
	 */
	private void clearTrees() {
		Set<Long> mask = new HashSet<>();
		for (Plot p : plots) {
			for (int x = p.fMinX - 8; x <= p.fMaxX + 8; x++) {
				for (int z = p.fMinZ - 8; z <= p.fMaxZ + 8; z++) {
					mask.add(key(x, z));
				}
			}
		}
		for (int dx = -14; dx <= 14; dx++) {
			for (int dz = -14; dz <= 14; dz++) {
				if (dx * dx + dz * dz <= 196) {
					mask.add(key(cx + dx, cz + dz));
				}
			}
		}
		if (shoreK >= 0) {
			for (int k = 0; k <= pierEnd + 3; k++) {
				for (int dv = -6; dv <= 6; dv++) {
					int[] c = uv(k, dv);
					mask.add(key(c[0], c[1]));
				}
			}
		}
		for (long k : mask) {
			int x = BlockPos.getX(k);
			int z = BlockPos.getZ(k);
			int g = ground(x, z);
			BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(x, g, z);
			for (int y = g + 1; y <= g + 40; y++) {
				m.setY(y);
				BlockState s = level.getBlockState(m);
				if (treeWood(s)) {
					fellTree(m.immutable());
				} else if (s.is(Blocks.BAMBOO) || s.is(Blocks.SUGAR_CANE) || s.is(Blocks.CACTUS)) {
					level.setBlock(m, Blocks.AIR.defaultBlockState(), FLAGS);
				}
			}
		}
	}

	/** Fondations sous la zone aplanie, dégagement au-dessus, raccord en pente douce autour (4 blocs). */
	private void terraform(Plot p) {
		for (int x = p.fMinX; x <= p.fMaxX; x++) {
			for (int z = p.fMinZ; z <= p.fMaxZ; z++) {
				int g = ground(x, z);
				BlockState top = topOf(x, g, z);
				boolean inside = x >= p.minX && x <= p.maxX && z >= p.minZ && z <= p.maxZ;
				if (water(x, z, g)) {
					fillWater(x, z, g, g + 1, p.kind == Kind.FARM ? Blocks.DIRT.defaultBlockState() : base());
				}
				for (int y = g + 1; y < p.y0; y++) {
					BlockState f = p.kind == Kind.FARM ? fillOf(top) : base();
					level.setBlock(new BlockPos(x, y, z), f, FLAGS);
				}
				BlockState surface;
				if (p.kind == Kind.FARM) {
					surface = Blocks.DIRT.defaultBlockState();
				} else if (inside) {
					surface = Blocks.COBBLESTONE.defaultBlockState();
				} else {
					// parvis pavé (taverne)
					float f = random.nextFloat();
					surface = (f < 0.55F ? Blocks.STONE_BRICKS : f < 0.75F ? Blocks.COBBLESTONE : f < 0.9F ? Blocks.MOSSY_STONE_BRICKS
							: Blocks.CRACKED_STONE_BRICKS).defaultBlockState();
					paved.add(key(x, z));
				}
				level.setBlock(new BlockPos(x, p.y0, z), surface, FLAGS);
				clear(x, z, p.y0 + 1, Math.max(g, p.y0) + p.clearance());
			}
		}
		// couronne immédiate (r = 1) : remodelée à la hauteur du bâtiment (on peut en faire le tour, les avant-toits sont dégagés)
		for (int r = 1; r <= 4; r++) {
			for (int x = p.fMinX - r; x <= p.fMaxX + r; x++) {
				for (int z = p.fMinZ - r; z <= p.fMaxZ + r; z++) {
					int cheb = Math.max(Math.max(p.fMinX - x, x - p.fMaxX), Math.max(p.fMinZ - z, z - p.fMaxZ));
					if (cheb != r) {
						continue;
					}
					if (r == 1) {
						int g = ground(x, z);
						shape(x, z, p.y0, topOf(x, g, z), p.clearance());
					} else {
						blend(x, z, p.y0, r - 1);
					}
				}
			}
		}
	}

	// ------------------------------------------------------------------ matériaux

	private BlockState planks(Plot p) {
		if (p.kind == Kind.TAVERN) {
			return Blocks.SPRUCE_PLANKS.defaultBlockState();
		}
		return spruce ? Blocks.SPRUCE_PLANKS.defaultBlockState() : (p.index % 3 == 2 ? Blocks.BIRCH_PLANKS : Blocks.OAK_PLANKS).defaultBlockState();
	}

	private BlockState log(Direction.Axis axis) {
		return (spruce ? Blocks.SPRUCE_LOG : Blocks.OAK_LOG).defaultBlockState().setValue(BlockStateProperties.AXIS, axis);
	}

	private BlockState stripped(Direction.Axis axis) {
		return (spruce ? Blocks.STRIPPED_SPRUCE_LOG : Blocks.STRIPPED_OAK_LOG).defaultBlockState().setValue(BlockStateProperties.AXIS, axis);
	}

	private Block roof(Plot p) {
		if (p.kind == Kind.TAVERN) {
			return Blocks.DARK_OAK_STAIRS;
		}
		Block[] roofs = spruce ? new Block[] {Blocks.SPRUCE_STAIRS, Blocks.DARK_OAK_STAIRS} : new Block[] {Blocks.SPRUCE_STAIRS, Blocks.DARK_OAK_STAIRS, Blocks.OAK_STAIRS};
		return roofs[p.index % roofs.length];
	}

	private BlockState fence() {
		return (spruce ? Blocks.SPRUCE_FENCE : Blocks.OAK_FENCE).defaultBlockState();
	}

	private BlockState slab(SlabType type) {
		return (spruce ? Blocks.SPRUCE_SLAB : Blocks.OAK_SLAB).defaultBlockState().setValue(SlabBlock.TYPE, type);
	}

	private static BlockState stairs(Block b, Direction facing) {
		return b.defaultBlockState().setValue(StairBlock.FACING, facing);
	}

	private static BlockState facing(Block b, Direction f) {
		return b.defaultBlockState().trySetValue(BlockStateProperties.HORIZONTAL_FACING, f);
	}

	private static BlockState barrel(Direction f) {
		return Blocks.BARREL.defaultBlockState().trySetValue(BlockStateProperties.FACING, f);
	}

	private BlockState floor(Plot p) {
		return (p.kind == Kind.TAVERN || spruce ? Blocks.DARK_OAK_PLANKS : Blocks.SPRUCE_PLANKS).defaultBlockState();
	}

	/** Soubassement en pierre (un peu de mousse). */
	private BlockState base() {
		return (random.nextFloat() < 0.2F ? Blocks.MOSSY_COBBLESTONE : Blocks.COBBLESTONE).defaultBlockState();
	}

	/** Mur de pierre du rez-de-chaussée (grande maison, taverne). */
	private BlockState stoneWall() {
		float f = random.nextFloat();
		return (f < 0.72F ? Blocks.STONE_BRICKS : f < 0.86F ? Blocks.MOSSY_STONE_BRICKS : f < 0.96F ? Blocks.CRACKED_STONE_BRICKS
				: Blocks.COBBLESTONE).defaultBlockState();
	}

	private Block trapdoor(Plot p) {
		return p.kind == Kind.TAVERN || spruce ? Blocks.DARK_OAK_TRAPDOOR : Blocks.SPRUCE_TRAPDOOR;
	}

	private Block chairBlock(Plot p) {
		return spruce || p.kind == Kind.TAVERN ? Blocks.SPRUCE_STAIRS : Blocks.OAK_STAIRS;
	}

	private static BlockState hangingLantern() {
		return Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);
	}

	private BlockState candle() {
		return Blocks.CANDLE.defaultBlockState().setValue(BlockStateProperties.CANDLES, 1 + random.nextInt(3)).setValue(BlockStateProperties.LIT, true);
	}

	private BlockState flowerPot() {
		Block[] pots = {Blocks.POTTED_POPPY, Blocks.POTTED_DANDELION, Blocks.POTTED_AZURE_BLUET, Blocks.POTTED_CORNFLOWER,
				Blocks.POTTED_RED_TULIP, Blocks.POTTED_ALLIUM, Blocks.POTTED_OXEYE_DAISY, Blocks.POTTED_FLOWERING_AZALEA};
		return pots[random.nextInt(pots.length)].defaultBlockState();
	}

	// ------------------------------------------------------------------ bâtiments (repère local : façade au nord, lz = 0)

	private static final int FRONT = 0;
	private static final int BACK = 1;
	private static final int LEFT = 2;
	private static final int RIGHT = 3;

	/** Coordonnées locales (lx, lz) du point t d'un mur, ou du point juste à l'extérieur. */
	private static int[] wallAt(Plot p, int side, int t, boolean outside) {
		int o = outside ? 1 : 0;
		return switch (side) {
			case FRONT -> new int[] {t, -o};
			case BACK -> new int[] {t, p.d - 1 + o};
			case LEFT -> new int[] {-o, t};
			default -> new int[] {p.w - 1 + o, t};
		};
	}

	private static Direction outward(int side) {
		return switch (side) {
			case FRONT -> Direction.NORTH;
			case BACK -> Direction.SOUTH;
			case LEFT -> Direction.WEST;
			default -> Direction.EAST;
		};
	}

	/** Fenêtre de {@code width} x 2 (dy0..dy0+1) à partir de t sur un mur, encadrée de volets ouverts plaqués contre le mur. */
	private void window(Plot p, int side, int t, int width, int dy0) {
		BlockState pane = Blocks.GLASS_PANE.defaultBlockState();
		BlockState shutter = trapdoor(p).defaultBlockState()
				.setValue(BlockStateProperties.HORIZONTAL_FACING, outward(side))
				.setValue(BlockStateProperties.OPEN, true)
				.setValue(BlockStateProperties.HALF, Half.BOTTOM);
		for (int dy = dy0; dy <= dy0 + 1; dy++) {
			for (int i = 0; i < width; i++) {
				int[] c = wallAt(p, side, t + i, false);
				put(p, c[0], dy, c[1], pane);
			}
			int[] a = wallAt(p, side, t - 1, true);
			int[] b = wallAt(p, side, t + width, true);
			put(p, a[0], dy, a[1], shutter);
			put(p, b[0], dy, b[1], shutter);
		}
	}

	/** Pots de fleurs au pied d'une fenêtre du rez-de-chaussée, côté rue. */
	private void planters(Plot p, int side, int t, int width) {
		for (int i = 0; i < width; i++) {
			int[] c = wallAt(p, side, t + i, true);
			put(p, c[0], 1, c[1], flowerPot());
		}
	}

	private boolean doorPost(Plot p, int lx) {
		return p.kind == Kind.TAVERN ? lx == 6 || lx == 9 : Math.abs(lx - p.w / 2) == 1;
	}

	/** Poteaux de colombage (hors angles) sur les longs murs. */
	private static boolean post(Plot p, boolean frontBack, int t) {
		return switch (p.kind) {
			case TAVERN -> t % 5 == 0;
			case BIG_HOUSE -> frontBack ? t % 5 == 0 : t % 4 == 0;
			default -> false;
		};
	}

	/**
	 * Murs à colombages : soubassement de pierre, poteaux d'angle et de colombage en rondins, sablière (et bandeau
	 * d'étage) en bois écorcé, rez-de-chaussée en pierre pour les grands bâtiments ; planchers ; poutre transversale ;
	 * toit à deux pans débordant, faîtage en dalles, pignons percés d'un oculus.
	 */
	private void shell(Plot p) {
		int w = p.w;
		int d = p.d;
		int wallH = p.wallH;
		boolean stone = p.kind != Kind.HOUSE;
		BlockState planks = planks(p);
		BlockState floor = floor(p);
		for (int lx = 0; lx < w; lx++) {
			for (int lz = 0; lz < d; lz++) {
				boolean edgeX = lx == 0 || lx == w - 1;
				boolean edgeZ = lz == 0 || lz == d - 1;
				if (!edgeX && !edgeZ) {
					put(p, lx, 0, lz, floor);
					if (p.split > 0) {
						put(p, lx, p.split, lz, floor);
					}
					continue;
				}
				boolean corner = edgeX && edgeZ;
				boolean framed = corner || (edgeZ && post(p, true, lx)) || (edgeX && post(p, false, lz));
				boolean jamb = lz == 0 && doorPost(p, lx);
				for (int y = 1; y <= wallH; y++) {
					BlockState s;
					if (framed || (jamb && y < wallH)) {
						s = log(Direction.Axis.Y);
					} else if (y == wallH || y == p.split) {
						s = stripped(edgeX ? Direction.Axis.Z : Direction.Axis.X);
					} else if (y == 1) {
						s = base();
					} else if (stone && (p.split == 0 || y < p.split)) {
						s = stoneWall();
					} else {
						s = planks;
					}
					put(p, lx, y, lz, s);
				}
			}
		}
		// poutre transversale (les lanternes y sont suspendues)
		for (int lz = 1; lz < d - 1; lz++) {
			put(p, w / 2, wallH, lz, stripped(Direction.Axis.Z));
		}
		Block roof = roof(p);
		for (int k = 0; ; k++) {
			int front = -1 + k;
			int back = d - k;
			if (front > back) {
				break;
			}
			int y = wallH + k;
			for (int lx = -1; lx <= w; lx++) {
				if (front == back) {
					put(p, lx, y, front, slab(SlabType.BOTTOM));
				} else {
					put(p, lx, y, front, stairs(roof, Direction.SOUTH));
					put(p, lx, y, back, stairs(roof, Direction.NORTH));
				}
			}
			if (k >= 1) {
				for (int lz = front + 1; lz <= back - 1; lz++) {
					put(p, 0, y, lz, planks);
					put(p, w - 1, y, lz, planks);
				}
			}
		}
		// oculus dans les deux pignons (plus grand sur les grands bâtiments)
		BlockState pane = Blocks.GLASS_PANE.defaultBlockState();
		int rows = p.kind == Kind.HOUSE ? 1 : 2;
		for (int r = 0; r < rows; r++) {
			for (int lz = (d - 1) / 2; lz <= d / 2; lz++) {
				put(p, 0, wallH + 2 + r, lz, pane);
				put(p, w - 1, wallH + 2 + r, lz, pane);
			}
		}
	}

	/** Porte (ouvre vers l'intérieur) et marche de pierre devant. */
	private void door(Plot p, int lx, DoorHingeSide hinge) {
		BlockState door = (spruce || p.kind == Kind.TAVERN ? Blocks.SPRUCE_DOOR : Blocks.OAK_DOOR).defaultBlockState()
				.setValue(DoorBlock.FACING, Direction.SOUTH).setValue(DoorBlock.HINGE, hinge);
		put(p, lx, 1, 0, door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
		put(p, lx, 2, 0, door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
		if (p.apron == 0) {
			put(p, lx, 0, -1, Blocks.STONE_BRICKS.defaultBlockState());
		}
	}

	/** Lanterne sur potence (barrière fixée au mur) à côté d'une porte. */
	private void bracketLantern(Plot p, int lx, int dy) {
		put(p, lx, dy, -1, fence());
		put(p, lx, dy - 1, -1, hangingLantern());
	}

	/** Conduit de cheminée en briques depuis dy0, qui perce le toit, feu de camp au sommet. */
	private void chimney(Plot p, int lx, int lz, int dy0) {
		int top = p.wallH + (p.d + 1) / 2;
		for (int y = dy0; y <= top; y++) {
			put(p, lx, y, lz, Blocks.BRICKS.defaultBlockState());
		}
		put(p, lx, top + 1, lz, Blocks.CAMPFIRE.defaultBlockState());
	}

	/** Âtre contre le mur gauche, centré en lz : feu de camp entre deux montants de briques, conduit au-dessus. */
	private void fireplace(Plot p, int lz) {
		BlockState brick = Blocks.BRICKS.defaultBlockState();
		put(p, 1, 1, lz - 1, brick);
		put(p, 1, 1, lz, facing(Blocks.CAMPFIRE, Direction.EAST));
		put(p, 1, 1, lz + 1, brick);
		for (int dz = -1; dz <= 1; dz++) {
			put(p, 1, 2, lz + dz, brick);
		}
		put(p, 1, 3, lz - 1, Blocks.BRICK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM));
		put(p, 1, 3, lz + 1, Blocks.BRICK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM));
		chimney(p, 1, lz, 3);
	}

	/** Petit tas de bûches contre le mur arrière (extérieur). */
	private void woodpile(Plot p, int lx) {
		BlockState l = log(Direction.Axis.X);
		put(p, lx, 1, p.d, l);
		put(p, lx + 1, 1, p.d, l);
		put(p, lx, 2, p.d, l);
	}

	/** Plateau de table (dalle haute). */
	private void table(Plot p, int lx, int dy, int lz) {
		put(p, lx, dy, lz, (p.kind == Kind.TAVERN ? Blocks.DARK_OAK_SLAB : spruce ? Blocks.SPRUCE_SLAB : Blocks.OAK_SLAB)
				.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP));
	}

	/** Chaise : marche d'escalier dont le dossier est du côté {@code back}. */
	private void chair(Plot p, int lx, int dy, int lz, Direction back) {
		put(p, lx, dy, lz, stairs(chairBlock(p), back));
	}

	/** Lit : pied en (lx, lzFoot), tête dans la direction {@code toHead}. */
	private void bed(Plot p, int lx, int dy, int lzFoot, Direction toHead, DyeColor color) {
		BlockState s = facing(Blocks.BED.pick(color), toHead);
		put(p, lx, dy, lzFoot, s.trySetValue(BlockStateProperties.BED_PART, BedPart.FOOT));
		put(p, lx + toHead.getStepX(), dy, lzFoot + toHead.getStepZ(), s.trySetValue(BlockStateProperties.BED_PART, BedPart.HEAD));
	}

	private void carpet(Plot p, int x0, int x1, int dy, int z0, int z1, DyeColor color) {
		for (int lx = x0; lx <= x1; lx++) {
			for (int lz = z0; lz <= z1; lz++) {
				put(p, lx, dy, lz, Blocks.CARPET.pick(color).defaultBlockState());
			}
		}
	}

	private void fill(BlockPos pos, ItemStack... items) {
		if (level.getBlockEntity(pos) instanceof Container box) {
			for (int i = 0; i < items.length && i < box.getContainerSize(); i++) {
				box.setItem(i, items[i].copy());
			}
			box.setChanged();
		}
	}

	private void chest(Plot p, int lx, int dy, int lz, Direction front, ItemStack... items) {
		put(p, lx, dy, lz, facing(Blocks.CHEST, front));
		BlockPos pos = at(p, lx, dy, lz);
		if (level.getBlockEntity(pos) instanceof Container box) {
			for (int i = 0; i < items.length; i++) {
				box.setItem(i * 2 % box.getContainerSize(), items[i]);
			}
		}
	}

	/** Étagère murale garnie (jusqu'à 3 objets exposés). */
	private void shelf(Plot p, int lx, int dy, int lz, Direction front, ItemStack... items) {
		put(p, lx, dy, lz, Blocks.SPRUCE_SHELF.defaultBlockState().setValue(ShelfBlock.FACING, front));
		fill(at(p, lx, dy, lz), items);
	}

	/** Lustre : chaîne accrochée au plafond et lanterne suspendue. */
	private void chandelier(Plot p, int lx, int dyChain, int lz) {
		put(p, lx, dyChain, lz, Blocks.IRON_CHAIN.defaultBlockState());
		put(p, lx, dyChain - 1, lz, hangingLantern());
	}

	/** Enseigne suspendue perpendiculaire à la façade (texte lisible des deux côtés de la rue). */
	private void sign(Plot p, int lx, int dy, String line1, String line2) {
		sign(p, lx, dy, Component.literal(line1), Component.literal(line2));
	}

	/** Même enseigne, texte traduit chez chaque joueur (Component.translatable). */
	private void sign(Plot p, int lx, int dy, Component line1, Component line2) {
		put(p, lx, dy, -1, Blocks.SPRUCE_WALL_HANGING_SIGN.defaultBlockState().setValue(WallHangingSignBlock.FACING, Direction.EAST));
		BlockEntity be = level.getBlockEntity(at(p, lx, dy, -1));
		if (be instanceof SignBlockEntity sign) {
			List<Component> lines = List.of(Component.empty(), line1, line2, Component.empty());
			SignText text = new SignText(lines, lines, DyeColor.YELLOW, true);
			sign.setText(text, SignTextSlot.FRONT);
			sign.setText(text, SignTextSlot.BACK);
			sign.setWaxed(true);
		}
	}

	private ItemStack[] pantry(int job) {
		ItemStack[][] food = {
				{new ItemStack(Items.COOKED_COD, 3 + random.nextInt(4)), new ItemStack(Items.SALMON, 2), new ItemStack(Items.BREAD, 2)},
				{new ItemStack(Items.COOKED_PORKCHOP, 2 + random.nextInt(3)), new ItemStack(Items.COOKED_BEEF, 2), new ItemStack(Items.BREAD, 2)},
				{new ItemStack(Items.CARROT, 4 + random.nextInt(4)), new ItemStack(Items.WHEAT_SEEDS, 6), new ItemStack(Items.BONE_MEAL, 3)},
				{new ItemStack(Items.STRING, 4), new ItemStack(Items.SHEARS), new ItemStack(Items.BREAD, 3)},
				{new ItemStack(Items.PAPER, 6), new ItemStack(Items.MAP), new ItemStack(Items.APPLE, 3)},
				{new ItemStack(Items.STICK, 8), new ItemStack(Items.FEATHER, 4), new ItemStack(Items.FLINT, 4), new ItemStack(Items.ARROW, 8)},
		};
		return food[job % food.length];
	}

	private static BlockState jobBlock(int job) {
		BlockState[] jobs = {
				barrel(Direction.UP),
				facing(Blocks.SMOKER, Direction.NORTH),
				Blocks.COMPOSTER.defaultBlockState(),
				facing(Blocks.LOOM, Direction.NORTH),
				Blocks.CARTOGRAPHY_TABLE.defaultBlockState(),
				Blocks.FLETCHING_TABLE.defaultBlockState(),
		};
		return jobs[job % jobs.length];
	}

	private static final DyeColor[] BEDS = {DyeColor.RED, DyeColor.BLUE, DyeColor.YELLOW, DyeColor.GREEN, DyeColor.WHITE, DyeColor.LIGHT_BLUE, DyeColor.ORANGE};
	private static final DyeColor[] RUGS = {DyeColor.BROWN, DyeColor.LIGHT_BLUE, DyeColor.ORANGE, DyeColor.LIME, DyeColor.LIGHT_GRAY, DyeColor.CYAN, DyeColor.RED};

	/**
	 * Maison 9 x 7, intérieur organisé en coins :
	 * - entrée : bibliothèque et pot de fleur sous la fenêtre, établi, paillasson, poste de travail du métier, jarre ;
	 * - coin nuit (fond gauche) : lit sous la fenêtre latérale, coffre de pied de lit, chevet avec bougie, tapis,
	 *   étagère garnie ;
	 * - cuisine (fond droit) : four sous la cheminée, évier (chaudron) et étagère à provisions, coffre, plan de travail ;
	 * - repas : table, deux chaises et bouquet ; lanterne suspendue à la poutre.
	 * Dehors : volets, pots de fleurs sous les fenêtres, lanterne sous l'avant-toit, tas de bûches, cheminée fumante.
	 */
	private void house(Plot p) {
		int job = p.index % 6;
		shell(p);
		door(p, 4, DoorHingeSide.LEFT);
		window(p, FRONT, 1, 2, 2);
		window(p, FRONT, 6, 2, 2);
		window(p, BACK, 4, 1, 2);
		window(p, LEFT, 3, 1, 2);
		window(p, RIGHT, 3, 1, 2);
		planters(p, FRONT, 1, 2);
		planters(p, FRONT, 6, 2);
		put(p, 4, 3, -1, hangingLantern());
		woodpile(p, 1);
		// cuisine
		put(p, 7, 1, 5, facing(Blocks.FURNACE, Direction.NORTH));
		chimney(p, 7, 5, 2);
		put(p, 6, 1, 5, Blocks.WATER_CAULDRON.defaultBlockState().setValue(BlockStateProperties.LEVEL_CAULDRON, 3));
		shelf(p, 6, 2, 5, Direction.NORTH, new ItemStack(Items.BREAD), new ItemStack(Items.APPLE), new ItemStack(Items.CARROT));
		put(p, 7, 1, 4, slab(SlabType.TOP));
		put(p, 7, 2, 4, p.index % 3 == 0 ? Blocks.CAKE.defaultBlockState() : Blocks.POTTED_FERN.defaultBlockState());
		chest(p, 5, 1, 5, Direction.NORTH, pantry(job));
		// repas
		table(p, 6, 1, 3);
		put(p, 6, 2, 3, p.index % 2 == 0 ? flowerPot() : candle());
		chair(p, 5, 1, 3, Direction.WEST);
		chair(p, 7, 1, 3, Direction.EAST);
		// coin nuit
		bed(p, 1, 1, 4, Direction.SOUTH, BEDS[p.index % BEDS.length]);
		put(p, 1, 1, 3, barrel(Direction.UP));
		put(p, 2, 1, 5, Blocks.BOOKSHELF.defaultBlockState());
		put(p, 2, 2, 5, candle());
		carpet(p, 2, 3, 1, 3, 4, RUGS[p.index % RUGS.length]);
		shelf(p, 3, 2, 5, Direction.NORTH, new ItemStack(Items.BOOK), new ItemStack(Items.CLOCK), new ItemStack(Items.WRITABLE_BOOK));
		// entrée et métier
		put(p, 1, 1, 1, Blocks.BOOKSHELF.defaultBlockState());
		put(p, 1, 2, 1, flowerPot());
		put(p, 2, 1, 1, Blocks.CRAFTING_TABLE.defaultBlockState());
		put(p, 4, 1, 1, Blocks.CARPET.brown().defaultBlockState());
		put(p, 6, 1, 1, Blocks.DECORATED_POT.defaultBlockState());
		put(p, 7, 1, 1, jobBlock(job));
		put(p, 4, 3, 3, hangingLantern());
	}

	/**
	 * Forge de Tetsu : la maison 9 x 7 aménagée en atelier de forgeron.
	 * - sol de pierre (pas de plancher près du feu) ;
	 * - forge (fond droit) : four et haut fourneau allumés sous la hotte de briques et la cheminée, bac de trempe
	 *   (chaudron d'eau) ;
	 * - enclume au milieu, Tetsu derrière, face à la porte : le client lui parle par-dessus l'enclume ;
	 * - entrée : établi et table de forgeron ; meule, coffre de charbon, tonneaux, étagères de matières (aucune arme ni
	 *   aucun lingot à prendre : l'épée se gagne chez Tetsu) ;
	 * - dehors : enseigne « Forge de Tetsu », une seule fenêtre en façade, lanterne sous l'avant-toit.
	 */
	private void smithy(Plot p) {
		shell(p);
		for (int lx = 1; lx < p.w - 1; lx++) {
			for (int lz = 1; lz < p.d - 1; lz++) {
				float f = random.nextFloat();
				put(p, lx, 0, lz, (f < 0.6F ? Blocks.STONE_BRICKS : f < 0.85F ? Blocks.COBBLESTONE : Blocks.ANDESITE).defaultBlockState());
			}
		}
		door(p, 4, DoorHingeSide.LEFT);
		window(p, FRONT, 1, 2, 2);
		window(p, BACK, 4, 1, 2);
		window(p, LEFT, 3, 1, 2);
		window(p, RIGHT, 3, 1, 2);
		planters(p, FRONT, 1, 2);
		put(p, 4, 3, -1, hangingLantern());
		sign(p, 6, 3, Component.translatableWithFallback("story.minepiece.sign.forge.1", "Forge"),
				Component.translatableWithFallback("story.minepiece.sign.forge.2", "de Tetsu"));
		woodpile(p, 1);
		// forge : four et haut fourneau allumés sous la hotte, cheminée, bac de trempe
		put(p, 7, 1, 5, facing(Blocks.FURNACE, Direction.NORTH).setValue(BlockStateProperties.LIT, true));
		chimney(p, 7, 5, 2);
		put(p, 6, 1, 5, facing(Blocks.BLAST_FURNACE, Direction.NORTH).setValue(BlockStateProperties.LIT, true));
		put(p, 6, 2, 5, Blocks.BRICKS.defaultBlockState());
		put(p, 6, 3, 5, Blocks.BRICK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM));
		put(p, 5, 1, 5, Blocks.WATER_CAULDRON.defaultBlockState().setValue(BlockStateProperties.LEVEL_CAULDRON, 3));
		// enclume (grand côté en travers de la pièce) et lanterne à la poutre au-dessus
		put(p, 4, 1, 3, facing(Blocks.ANVIL, Direction.EAST));
		put(p, 4, 3, 3, hangingLantern());
		// entrée : établi, table de forgeron, paillasson ; tonneau et jarre
		put(p, 1, 1, 1, Blocks.CRAFTING_TABLE.defaultBlockState());
		put(p, 2, 1, 1, Blocks.SMITHING_TABLE.defaultBlockState());
		put(p, 4, 1, 1, Blocks.CARPET.brown().defaultBlockState());
		put(p, 6, 1, 1, Blocks.DECORATED_POT.defaultBlockState());
		put(p, 7, 1, 1, barrel(Direction.UP));
		// réserve : tas de charbon, tonneau, coffre de charbon, meule, étagères de matières
		put(p, 1, 1, 3, Blocks.COAL_BLOCK.defaultBlockState());
		put(p, 1, 1, 4, barrel(Direction.UP));
		chest(p, 1, 1, 5, Direction.NORTH, new ItemStack(Items.COAL, 6 + random.nextInt(6)), new ItemStack(Items.CHARCOAL, 4));
		put(p, 2, 1, 5, facing(Blocks.GRINDSTONE, Direction.NORTH).trySetValue(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR));
		put(p, 3, 1, 5, barrel(Direction.UP));
		shelf(p, 1, 2, 5, Direction.NORTH, new ItemStack(Items.IRON_NUGGET, 5), new ItemStack(Items.COAL, 3), new ItemStack(Items.FLINT, 2));
		shelf(p, 2, 2, 5, Direction.NORTH, new ItemStack(Items.IRON_CHAIN), new ItemStack(Items.BUCKET), new ItemStack(Items.IRON_NUGGET, 3));
		put(p, 7, 1, 3, Blocks.SMOOTH_STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP));
		put(p, 7, 2, 3, candle());
		forgeron(p);
	}

	/** Tetsu derrière son enclume, face à la porte. */
	private void forgeron(Plot p) {
		Entity tetsu = StoryNpcs.FORGERON_TYPE.create(level, EntitySpawnReason.STRUCTURE);
		if (tetsu == null) {
			return;
		}
		BlockPos pos = at(p, 4, 1, 4);
		float yaw = p.rot.rotate(Direction.NORTH).toYRot();
		tetsu.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, yaw, 0.0F);
		if (tetsu instanceof Mob mob) {
			mob.setYHeadRot(yaw);
			mob.setYBodyRot(yaw);
			mob.setPersistenceRequired();
		}
		level.addFreshEntity(tetsu);
	}

	/**
	 * Dojo de Kenji : la maison 9 x 7 aménagée en salle d'entraînement au sabre.
	 * - sol : tatamis (mosaïque de bambou) bordés de chêne noir ;
	 * - fond : Kenji debout au milieu, face à la porte, sous une bannière rouge ; de part et d'autre, deux râteliers
	 *   (étagères) de sabres de bambou et des bougies (aucune vraie arme à prendre : le sabre s'achète chez Tetsu) ;
	 * - côtés : deux mannequins de paille (botte de foin sur un poteau) ; bambous en pot dans les coins ;
	 * - dehors : enseigne « Dojo de Kenji », une seule fenêtre en façade, lanterne sous l'avant-toit.
	 */
	private void dojo(Plot p) {
		shell(p);
		for (int lx = 1; lx < p.w - 1; lx++) {
			for (int lz = 1; lz < p.d - 1; lz++) {
				boolean edge = lx == 1 || lx == p.w - 2 || lz == 1 || lz == p.d - 2;
				put(p, lx, 0, lz, (edge ? Blocks.DARK_OAK_PLANKS : Blocks.BAMBOO_MOSAIC).defaultBlockState());
			}
		}
		door(p, 4, DoorHingeSide.LEFT);
		window(p, FRONT, 1, 2, 2);
		window(p, LEFT, 3, 1, 2);
		window(p, RIGHT, 3, 1, 2);
		planters(p, FRONT, 1, 2);
		put(p, 4, 3, -1, hangingLantern());
		sign(p, 6, 3, Component.translatableWithFallback("story.minepiece.sign.dojo.1", "Dojo"),
				Component.translatableWithFallback("story.minepiece.sign.dojo.2", "de Kenji"));
		woodpile(p, 1);
		// fond : bannière derrière le maître, râteliers de sabres de bambou, bougies sur des tablettes
		put(p, 4, 3, 5, Blocks.WALL_BANNER.pick(DyeColor.RED).defaultBlockState().setValue(WallBannerBlock.FACING, Direction.NORTH));
		table(p, 2, 1, 5);
		put(p, 2, 2, 5, candle());
		table(p, 6, 1, 5);
		put(p, 6, 2, 5, candle());
		shelf(p, 3, 2, 5, Direction.NORTH, new ItemStack(Items.BAMBOO), new ItemStack(Items.STICK), new ItemStack(Items.BAMBOO));
		shelf(p, 5, 2, 5, Direction.NORTH, new ItemStack(Items.BAMBOO), new ItemStack(Items.STICK), new ItemStack(Items.BAMBOO));
		put(p, 1, 1, 5, Blocks.POTTED_BAMBOO.defaultBlockState());
		put(p, 7, 1, 5, Blocks.POTTED_BAMBOO.defaultBlockState());
		// côtés : mannequins de paille
		put(p, 1, 1, 2, fence());
		put(p, 1, 2, 2, Blocks.HAY_BLOCK.defaultBlockState());
		put(p, 7, 1, 2, fence());
		put(p, 7, 2, 2, Blocks.HAY_BLOCK.defaultBlockState());
		// entrée : paillasson, bambous en pot ; lanterne à la poutre
		put(p, 4, 1, 1, Blocks.CARPET.brown().defaultBlockState());
		put(p, 1, 1, 1, Blocks.POTTED_BAMBOO.defaultBlockState());
		put(p, 7, 1, 1, barrel(Direction.UP));
		put(p, 4, 3, 2, hangingLantern());
		maitreArmes(p);
	}

	/** Kenji au fond de son dojo, face à la porte. */
	private void maitreArmes(Plot p) {
		Entity kenji = StoryNpcs.MAITRE_ARMES_TYPE.create(level, EntitySpawnReason.STRUCTURE);
		if (kenji == null) {
			return;
		}
		BlockPos pos = at(p, 4, 1, 4);
		float yaw = p.rot.rotate(Direction.NORTH).toYRot();
		kenji.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, yaw, 0.0F);
		if (kenji instanceof Mob mob) {
			mob.setYHeadRot(yaw);
			mob.setYBodyRot(yaw);
			mob.setPersistenceRequired();
		}
		level.addFreshEntity(kenji);
	}

	/**
	 * Grande maison 11 x 9 à étage : rez-de-chaussée en pierre, étage à colombages.
	 * - rez-de-chaussée : cheminée à âtre (feu de camp, conduit de briques), tapis et deux fauteuils, table à manger
	 *   pour quatre, cuisine le long du mur droit (four, fumoir, évier, étagères garnies, coffre), escalier le long du
	 *   mur du fond avec rangements dessous ;
	 * - étage : deux lits et chevet, bureau sous les fenêtres (étagères, bougie), coffre et armoire, tapis, rambarde
	 *   autour de la trémie, lanterne à la poutre.
	 */
	private void bigHouse(Plot p) {
		int job = p.index % 6;
		shell(p);
		door(p, 5, DoorHingeSide.LEFT);
		// fenêtres : rez-de-chaussée (dy 2..3) et étage (dy 5..6)
		window(p, FRONT, 1, 2, 2);
		window(p, FRONT, 8, 2, 2);
		window(p, BACK, 7, 2, 2);
		window(p, LEFT, 1, 1, 2);
		window(p, LEFT, 7, 1, 2);
		window(p, RIGHT, 1, 2, 2);
		window(p, FRONT, 2, 2, 5);
		window(p, FRONT, 7, 2, 5);
		window(p, BACK, 2, 2, 5);
		window(p, BACK, 7, 2, 5);
		window(p, LEFT, 2, 1, 5);
		window(p, LEFT, 6, 1, 5);
		window(p, RIGHT, 2, 2, 5);
		window(p, RIGHT, 6, 1, 5);
		planters(p, FRONT, 1, 2);
		planters(p, FRONT, 8, 2);
		bracketLantern(p, 4, 3);
		bracketLantern(p, 6, 3);
		woodpile(p, 2);
		// coin du feu
		fireplace(p, 4);
		carpet(p, 2, 3, 1, 3, 5, DyeColor.RED);
		chair(p, 4, 1, 3, Direction.EAST);
		chair(p, 4, 1, 5, Direction.EAST);
		table(p, 4, 1, 4);
		put(p, 4, 2, 4, candle());
		// table à manger
		table(p, 6, 1, 4);
		table(p, 7, 1, 4);
		put(p, 6, 2, 4, candle());
		put(p, 7, 2, 4, p.index % 2 == 0 ? Blocks.CAKE.defaultBlockState() : flowerPot());
		chair(p, 6, 1, 3, Direction.NORTH);
		chair(p, 7, 1, 3, Direction.NORTH);
		chair(p, 6, 1, 5, Direction.SOUTH);
		chair(p, 7, 1, 5, Direction.SOUTH);
		put(p, 6, 3, 4, hangingLantern());
		// cuisine
		put(p, 9, 1, 3, facing(Blocks.FURNACE, Direction.WEST));
		put(p, 9, 1, 4, facing(Blocks.SMOKER, Direction.WEST));
		put(p, 9, 1, 5, Blocks.WATER_CAULDRON.defaultBlockState().setValue(BlockStateProperties.LEVEL_CAULDRON, 3));
		put(p, 9, 1, 6, barrel(Direction.UP));
		chest(p, 9, 1, 7, Direction.WEST, pantry(job));
		shelf(p, 9, 2, 3, Direction.WEST, new ItemStack(Items.BREAD), new ItemStack(Items.BAKED_POTATO), new ItemStack(Items.PUMPKIN_PIE));
		shelf(p, 9, 2, 4, Direction.WEST, new ItemStack(Items.COOKED_COD), new ItemStack(Items.COOKED_SALMON), new ItemStack(Items.APPLE));
		shelf(p, 9, 2, 5, Direction.WEST, new ItemStack(Items.GLASS_BOTTLE), new ItemStack(Items.HONEY_BOTTLE), new ItemStack(Items.MUSHROOM_STEW));
		// entrée
		put(p, 1, 1, 1, Blocks.BOOKSHELF.defaultBlockState());
		put(p, 2, 1, 1, Blocks.BOOKSHELF.defaultBlockState());
		put(p, 1, 2, 1, flowerPot());
		put(p, 2, 2, 1, candle());
		put(p, 8, 1, 1, jobBlock(job + 1));
		put(p, 9, 1, 1, Blocks.CRAFTING_TABLE.defaultBlockState());
		put(p, 5, 1, 1, Blocks.CARPET.brown().defaultBlockState());
		// escalier le long du mur du fond (monte vers l'est local), trémie au-dessus, rangements dessous
		for (int i = 0; i < 4; i++) {
			put(p, 2 + i, 1 + i, 7, stairs(chairBlock(p), Direction.EAST));
		}
		for (int lx = 2; lx <= 4; lx++) {
			put(p, lx, p.split, 7, Blocks.AIR.defaultBlockState());
		}
		put(p, 3, 1, 7, barrel(Direction.NORTH));
		put(p, 4, 1, 7, Blocks.BOOKSHELF.defaultBlockState());
		put(p, 4, 2, 7, Blocks.BOOKSHELF.defaultBlockState());
		for (int y = 1; y <= 3; y++) {
			put(p, 5, y, 7, Blocks.BOOKSHELF.defaultBlockState());
		}
		// étage (pieds en dy 5)
		int up = p.split + 1;
		for (int lx = 2; lx <= 4; lx++) {
			put(p, lx, up, 6, fence());
		}
		put(p, 1, up, 7, fence());
		bed(p, 7, up, 6, Direction.SOUTH, BEDS[(p.index + 2) % BEDS.length]);
		bed(p, 9, up, 6, Direction.SOUTH, BEDS[(p.index + 3) % BEDS.length]);
		put(p, 8, up, 7, barrel(Direction.UP));
		put(p, 8, up + 1, 7, candle());
		table(p, 5, up, 1);
		put(p, 5, up + 1, 1, candle());
		chair(p, 5, up, 2, Direction.SOUTH);
		shelf(p, 4, up + 1, 1, Direction.SOUTH, new ItemStack(Items.BOOK), new ItemStack(Items.WRITABLE_BOOK), new ItemStack(Items.INK_SAC));
		shelf(p, 6, up + 1, 1, Direction.SOUTH, new ItemStack(Items.MAP), new ItemStack(Items.COMPASS), new ItemStack(Items.CLOCK));
		chest(p, 1, up, 1, Direction.SOUTH, new ItemStack(Items.LEATHER_HELMET), new ItemStack(Items.EMERALD, 2), new ItemStack(Items.GOLD_NUGGET, 5));
		put(p, 9, up, 1, barrel(Direction.WEST));
		put(p, 9, up + 1, 1, barrel(Direction.WEST));
		carpet(p, 4, 6, up, 3, 5, RUGS[(p.index + 1) % RUGS.length]);
		put(p, 5, p.wallH - 1, 4, hangingLantern());
	}

	/**
	 * Taverne du Port, 16 x 11 à étage : rez-de-chaussée en pierre, étage à colombages, toit de chêne noir.
	 * - façade : double porte et imposte vitrée, enseigne suspendue « Taverne du Port », bannières, lanternes sur
	 *   potence, pots de fleurs ; parvis pavé avec deux tables (tonneaux, bougies) ;
	 * - salle : cheminée à âtre et tapis, trois tables avec chaises et lustres (chaîne + lanterne), juke-box, pupitre
	 *   du menu, tapis rouge d'entrée ;
	 * - bar : comptoir en bois écorcé avec tabourets, lanternes, alambic, bougies, jarre, gâteau ; portillon ;
	 *   derrière, mur de tonneaux surmonté d'étagères de bouteilles, fumoir, chaudron et le coffre du voyageur
	 *   (équipement de départ) ; Makino tient le bar ;
	 * - étage : dortoir de quatre lits avec chevets et bougies, coffres, table, rangements, rambarde de la trémie.
	 */
	private void tavern(Plot p) {
		shell(p);
		door(p, 7, DoorHingeSide.RIGHT);
		door(p, 8, DoorHingeSide.LEFT);
		put(p, 7, 3, 0, Blocks.GLASS_PANE.defaultBlockState());
		put(p, 8, 3, 0, Blocks.GLASS_PANE.defaultBlockState());
		// fenêtres
		window(p, FRONT, 2, 3, 2);
		window(p, FRONT, 11, 3, 2);
		window(p, LEFT, 2, 1, 2);
		window(p, LEFT, 8, 1, 2);
		window(p, BACK, 8, 2, 2);
		window(p, FRONT, 2, 2, 6);
		window(p, FRONT, 7, 2, 6);
		window(p, FRONT, 12, 2, 6);
		window(p, LEFT, 2, 2, 6);
		window(p, LEFT, 7, 2, 6);
		window(p, RIGHT, 2, 2, 6);
		window(p, RIGHT, 7, 2, 6);
		window(p, BACK, 9, 2, 6);
		window(p, BACK, 12, 2, 6);
		planters(p, FRONT, 2, 3);
		planters(p, FRONT, 11, 3);
		// enseigne, bannières, lanternes
		sign(p, 8, 4, "Taverne", "du Port");
		for (int lx : new int[] {5, 10}) {
			put(p, lx, 8, -1, Blocks.WALL_BANNER.pick(DyeColor.RED).defaultBlockState().setValue(WallBannerBlock.FACING, Direction.NORTH));
		}
		bracketLantern(p, 6, 3);
		bracketLantern(p, 9, 3);
		woodpile(p, 11);
		// ---- bar (droite)
		for (int lz = 1; lz <= 7; lz++) {
			put(p, 11, 1, lz, stripped(Direction.Axis.Z));
		}
		put(p, 11, 2, 1, Blocks.POTTED_FLOWERING_AZALEA.defaultBlockState());
		put(p, 11, 2, 2, Blocks.LANTERN.defaultBlockState());
		put(p, 11, 2, 3, Blocks.BREWING_STAND.defaultBlockState());
		put(p, 11, 2, 4, candle());
		put(p, 11, 2, 5, Blocks.DECORATED_POT.defaultBlockState());
		put(p, 11, 2, 6, Blocks.CAKE.defaultBlockState());
		put(p, 11, 2, 7, Blocks.LANTERN.defaultBlockState());
		put(p, 11, 1, 8, facing(Blocks.SPRUCE_FENCE_GATE, Direction.EAST));
		put(p, 11, 1, 9, barrel(Direction.UP));
		put(p, 11, 2, 9, barrel(Direction.UP));
		for (int lz = 2; lz <= 6; lz += 2) {
			chair(p, 10, 1, lz, Direction.WEST);
		}
		// réserve derrière le comptoir : tonneaux couchés, étagères de bouteilles
		ItemStack[][] bottles = {
				{new ItemStack(Items.HONEY_BOTTLE), new ItemStack(Items.GLASS_BOTTLE), new ItemStack(Items.HONEY_BOTTLE)},
				{new ItemStack(Items.EXPERIENCE_BOTTLE), new ItemStack(Items.GLASS_BOTTLE), new ItemStack(Items.EXPERIENCE_BOTTLE)},
				{new ItemStack(Items.MUSHROOM_STEW), new ItemStack(Items.BEETROOT_SOUP), new ItemStack(Items.RABBIT_STEW)},
		};
		for (int lz = 2; lz <= 8; lz++) {
			put(p, 14, 1, lz, barrel(Direction.WEST));
			put(p, 14, 2, lz, barrel(Direction.WEST));
			shelf(p, 14, 3, lz, Direction.WEST, bottles[lz % bottles.length]);
		}
		put(p, 12, 1, 9, facing(Blocks.SMOKER, Direction.NORTH));
		chest(p, 13, 1, 9, Direction.NORTH,
				new ItemStack(Items.BREAD, 12), new ItemStack(Items.COOKED_COD, 8), new ItemStack(Items.APPLE, 6),
				new ItemStack(Items.STONE_SWORD), new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.STONE_AXE),
				new ItemStack(Items.TORCH, 24), new ItemStack(Items.FISHING_ROD), new ItemStack(Items.OAK_BOAT));
		put(p, 12, 1, 1, Blocks.WATER_CAULDRON.defaultBlockState().setValue(BlockStateProperties.LEVEL_CAULDRON, 3));
		put(p, 13, 1, 1, barrel(Direction.UP));
		put(p, 14, 1, 1, Blocks.CRAFTING_TABLE.defaultBlockState());
		chandelier(p, 12, 4, 5);
		// ---- salle (gauche)
		fireplace(p, 5);
		carpet(p, 2, 3, 1, 4, 6, DyeColor.BROWN);
		carpet(p, 7, 8, 1, 1, 4, DyeColor.RED);
		put(p, 1, 1, 1, Blocks.JUKEBOX.defaultBlockState());
		put(p, 1, 2, 1, Blocks.POTTED_FERN.defaultBlockState());
		put(p, 1, 1, 2, Blocks.NOTE_BLOCK.defaultBlockState());
		put(p, 6, 1, 1, facing(Blocks.LECTERN, Direction.EAST));
		int[][] tables = {{3, 2}, {4, 7}, {8, 6}};
		for (int[] t : tables) {
			int lx = t[0];
			int lz = t[1];
			table(p, lx, 1, lz);
			table(p, lx + 1, 1, lz);
			put(p, lx + 1, 2, lz, candle());
			put(p, lx, 2, lz, random.nextBoolean() ? Blocks.POTTED_AZURE_BLUET.defaultBlockState() : Blocks.CAKE.defaultBlockState());
			chair(p, lx, 1, lz - 1, Direction.NORTH);
			chair(p, lx + 1, 1, lz - 1, Direction.NORTH);
			chair(p, lx, 1, lz + 1, Direction.SOUTH);
			chair(p, lx + 1, 1, lz + 1, Direction.SOUTH);
			chandelier(p, lx, 4, lz);
		}
		// escalier le long du mur du fond (monte vers l'est local), trémie, rangements dessous
		for (int i = 0; i < 5; i++) {
			put(p, 2 + i, 1 + i, 9, stairs(Blocks.SPRUCE_STAIRS, Direction.EAST));
		}
		for (int lx = 3; lx <= 5; lx++) {
			put(p, lx, p.split, 9, Blocks.AIR.defaultBlockState());
		}
		put(p, 3, 1, 9, barrel(Direction.NORTH));
		put(p, 4, 1, 9, barrel(Direction.NORTH));
		put(p, 4, 2, 9, barrel(Direction.NORTH));
		for (int y = 1; y <= 3; y++) {
			put(p, 5, y, 9, Blocks.BOOKSHELF.defaultBlockState());
		}
		for (int y = 1; y <= 4; y++) {
			put(p, 6, y, 9, y == 1 ? barrel(Direction.NORTH) : Blocks.SPRUCE_PLANKS.defaultBlockState());
		}
		// ---- étage : dortoir (pieds en dy 6)
		int up = p.split + 1;
		for (int lx = 3; lx <= 5; lx++) {
			put(p, lx, up, 8, fence());
		}
		put(p, 2, up, 9, fence());
		int[] beds = {2, 4, 11, 13};
		for (int i = 0; i < beds.length; i++) {
			bed(p, beds[i], up, 2, Direction.NORTH, i % 2 == 0 ? DyeColor.RED : DyeColor.WHITE);
		}
		for (int lx : new int[] {3, 12}) {
			put(p, lx, up, 1, barrel(Direction.UP));
			put(p, lx, up + 1, 1, candle());
		}
		chest(p, 6, up, 1, Direction.SOUTH, new ItemStack(Items.BREAD, 4), new ItemStack(Items.TORCH, 8));
		chest(p, 9, up, 1, Direction.SOUTH, new ItemStack(Items.STRING, 6), new ItemStack(Items.PAPER, 4));
		carpet(p, 2, 4, up, 3, 4, DyeColor.RED);
		carpet(p, 11, 13, up, 3, 4, DyeColor.RED);
		table(p, 7, up, 5);
		table(p, 8, up, 5);
		put(p, 7, up + 1, 5, candle());
		chair(p, 7, up, 4, Direction.NORTH);
		chair(p, 8, up, 4, Direction.NORTH);
		chair(p, 7, up, 6, Direction.SOUTH);
		chair(p, 8, up, 6, Direction.SOUTH);
		for (int lx = 11; lx <= 14; lx++) {
			put(p, lx, up, 9, lx == 12 ? Blocks.BOOKSHELF.defaultBlockState() : barrel(Direction.NORTH));
		}
		put(p, 14, up, 8, barrel(Direction.WEST));
		put(p, 8, p.wallH - 1, 3, hangingLantern());
		put(p, 8, p.wallH - 1, 7, hangingLantern());
		// ---- parvis : deux tables en tonneau, lampadaires aux angles
		for (int lx : new int[] {3, 12}) {
			put(p, lx, 1, -3, barrel(Direction.UP));
			put(p, lx, 2, -3, candle());
			chair(p, lx - 1, 1, -3, Direction.WEST);
			chair(p, lx + 1, 1, -3, Direction.EAST);
			for (int dx = -1; dx <= 1; dx++) {
				int[] c = local(p, lx + dx, -3);
				obstacles.add(key(c[0], c[1]));
			}
		}
		for (int lx : new int[] {0, p.w - 1}) {
			put(p, lx, 1, -p.apron, fence());
			put(p, lx, 2, -p.apron, fence());
			put(p, lx, 3, -p.apron, Blocks.LANTERN.defaultBlockState());
			int[] c = local(p, lx, -p.apron);
			obstacles.add(key(c[0], c[1]));
		}
		makino(p);
	}

	/** Champ 11 x 9 : bordure de rondins, terre labourée hydratée par une rigole centrale, blé / carottes / patates, épouvantail. */
	private void farm(Plot p) {
		Block[] crops = {Blocks.WHEAT, Blocks.CARROTS, Blocks.POTATOES};
		for (int lx = 0; lx < p.w; lx++) {
			for (int lz = 0; lz < p.d; lz++) {
				boolean edge = lx == 0 || lz == 0 || lx == p.w - 1 || lz == p.d - 1;
				if (edge) {
					put(p, lx, 0, lz, log(lx == 0 || lx == p.w - 1 ? Direction.Axis.Z : Direction.Axis.X));
				} else if (lz == p.d / 2) {
					put(p, lx, 0, lz, Blocks.WATER.defaultBlockState());
				} else {
					put(p, lx, 0, lz, Blocks.FARMLAND.defaultBlockState().setValue(FarmlandBlock.MOISTURE, FarmlandBlock.MAX_MOISTURE));
					CropBlock crop = (CropBlock) crops[(lx - 1) * crops.length / (p.w - 2)];
					put(p, lx, 1, lz, crop.getStateForAge(random.nextInt(crop.getMaxAge() + 1)));
				}
			}
		}
		// épouvantail
		put(p, 2, 0, 2, Blocks.COARSE_DIRT.defaultBlockState());
		put(p, 2, 1, 2, fence());
		put(p, 2, 2, 2, Blocks.HAY_BLOCK.defaultBlockState());
		put(p, 2, 3, 2, facing(Blocks.CARVED_PUMPKIN, Direction.NORTH));
		put(p, 0, 1, 0, Blocks.COMPOSTER.defaultBlockState());
		put(p, p.w - 1, 1, 0, Blocks.HAY_BLOCK.defaultBlockState());
		put(p, p.w - 1, 1, p.d - 1, barrel(Direction.UP));
	}

	// ------------------------------------------------------------------ quai

	/** Rivage sur l'axe du village (premier bloc d'eau qui donne sur le large), hauteurs du quai et longueur du ponton. */
	private void findShore() {
		for (int k = (int) PLAZA_R + 2; k <= 72; k++) {
			int[] c = uv(k, 0);
			int g = ground(c[0], c[1]);
			if (water(c[0], c[1], g) && openWater(k)) {
				shoreK = k;
				waterY = g;
				break;
			}
		}
		if (shoreK < 0) {
			StringBuilder profile = new StringBuilder();
			for (int k = 6; k <= 80; k += 4) {
				int[] c = uv(k, 0);
				int g = ground(c[0], c[1]);
				profile.append(k).append(':').append(g).append(water(c[0], c[1], g) ? "~ " : " ");
			}
			MinePiece.LOGGER.warn("Village de départ : pas de rivage sur l'axe {} ; profil {}", u, profile);
			return;
		}
		landK = shoreK - 1;
		int[] l = uv(landK, 0);
		landG = ground(l[0], l[1]);
		deckY = waterY + 1;
		stairs = Math.max(0, landG - deckY);
		deckStart = shoreK + stairs;
		pierEnd = deckStart + 11;
		for (int k = deckStart; k <= deckStart + 24; k++) {
			int[] c = uv(k, 0);
			int g = ground(c[0], c[1]);
			if (!water(c[0], c[1], g)) {
				pierEnd = Math.max(deckStart + 4, k - 1);
				break;
			}
			pierEnd = k;
			if (k >= deckStart + 12 && depth(c[0], c[1]) >= 3) {
				break;
			}
		}
	}

	private boolean openWater(int k) {
		for (int j : new int[] {4, 8, 14}) {
			int[] c = uv(k + j, 0);
			if (!water(c[0], c[1], ground(c[0], c[1]))) {
				return false;
			}
		}
		return true;
	}

	private int depth(int x, int z) {
		int y = waterY;
		while (y > level.getMinY() && !level.getFluidState(new BlockPos(x, y, z)).isEmpty()) {
			y--;
		}
		return waterY - y;
	}

	/** Pieu en rondin depuis le fond (ou la terre) jusqu'à {@code top}. */
	private void pile(int x, int z, int top) {
		for (int y = top; y > level.getMinY(); y--) {
			BlockPos b = new BlockPos(x, y, z);
			BlockState s = level.getBlockState(b);
			if (y < deckY && !s.isAir() && s.getFluidState().isEmpty() && !s.canBeReplaced() && !s.is(BlockTags.ICE)) {
				break;
			}
			level.setBlock(b, log(Direction.Axis.Y), FLAGS);
		}
	}

	private void claim(int x, int z) {
		long k = key(x, z);
		reserved.add(k);
		paved.add(k);
		obstacles.add(k);
		built.add(k);
	}

	/**
	 * Quai : escalier en bois du haut du rivage jusqu'au niveau de l'eau (rampes sur pieux), ponton de 3 de large
	 * sur pilotis avec lanternes, terminé par une tête en T de 9 de large (garde-corps, deux passages pour embarquer,
	 * tonneaux de pêche) ; deux barques amarrées.
	 */
	private void dock() {
		BlockState plank = Blocks.SPRUCE_PLANKS.defaultBlockState();
		Direction up = u.getOpposite();
		// escalier
		for (int i = 0; i < stairs; i++) {
			int k = shoreK + i;
			int y = landG - 1 - i;
			for (int dv = -2; dv <= 2; dv++) {
				int[] c = uv(k, dv);
				claim(c[0], c[1]);
				if (Math.abs(dv) == 2) {
					pile(c[0], c[1], y);
					set(new BlockPos(c[0], y + 1, c[1]), fence());
					clear(c[0], c[1], y + 2, y + 4);
					continue;
				}
				set(new BlockPos(c[0], y, c[1]), stairs(Blocks.SPRUCE_STAIRS, up));
				clear(c[0], c[1], y + 1, y + 4);
				if (dv != 0) {
					pile(c[0], c[1], y - 1);
				}
			}
		}
		if (stairs == 0 && landG == deckY - 1) {
			for (int dv = -1; dv <= 1; dv++) {
				int[] c = uv(landK, dv);
				set(new BlockPos(c[0], deckY, c[1]), Blocks.SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM));
			}
		}
		// ponton et tête en T
		int headStart = pierEnd - 3;
		for (int k = deckStart; k <= pierEnd; k++) {
			boolean head = k >= headStart;
			int half = head ? 4 : 1;
			int rel = k - deckStart;
			for (int dv = -half; dv <= half; dv++) {
				int[] c = uv(k, dv);
				claim(c[0], c[1]);
				set(new BlockPos(c[0], deckY, c[1]), plank);
				clear(c[0], c[1], deckY + 1, deckY + 3);
				if (!head && dv != 0 && rel % 3 == 0) {
					pile(c[0], c[1], deckY - 1);
				}
				if (head && (dv == 0 || Math.abs(dv) == 3) && (k == headStart || k == pierEnd)) {
					pile(c[0], c[1], deckY - 1);
				}
			}
			if (!head && rel % 4 == 0) {
				for (int s = -2; s <= 2; s += 4) {
					int[] c = uv(k, s);
					claim(c[0], c[1]);
					pile(c[0], c[1], deckY + 1);
					if (rel % 8 == 4) {
						set(new BlockPos(c[0], deckY + 2, c[1]), Blocks.LANTERN.defaultBlockState());
					}
				}
			}
		}
		// tête : angles sur pieux avec lanternes, garde-corps, passages d'embarquement à gauche et à droite
		for (int k = headStart; k <= pierEnd; k++) {
			for (int dv = -4; dv <= 4; dv++) {
				int[] c = uv(k, dv);
				boolean cornerPost = (k == headStart || k == pierEnd) && Math.abs(dv) == 4;
				if (cornerPost) {
					pile(c[0], c[1], deckY + 1);
					set(new BlockPos(c[0], deckY + 2, c[1]), Blocks.LANTERN.defaultBlockState());
					continue;
				}
				boolean rail = k == pierEnd || (k == headStart && Math.abs(dv) >= 2);
				if (rail) {
					set(new BlockPos(c[0], deckY + 1, c[1]), fence());
				}
			}
		}
		int[] b1 = uv(pierEnd - 1, 3);
		BlockPos fish = new BlockPos(b1[0], deckY + 1, b1[1]);
		set(fish, barrel(Direction.UP));
		fill(fish, new ItemStack(Items.COD, 6), new ItemStack(Items.FISHING_ROD), new ItemStack(Items.SALMON, 3));
		int[] b2 = uv(pierEnd - 1, 2);
		set(new BlockPos(b2[0], deckY + 1, b2[1]), barrel(Direction.UP));
		int[] b3 = uv(pierEnd - 1, -3);
		set(new BlockPos(b3[0], deckY + 1, b3[1]), Blocks.HAY_BLOCK.defaultBlockState());
		// lampadaires au départ de l'escalier
		for (int s = -2; s <= 2; s += 4) {
			int[] c = uv(landK, s);
			lamps.add(new int[] {c[0], c[1]});
			obstacles.add(key(c[0], c[1]));
		}
		// barques amarrées de chaque côté de la tête
		for (int s = -1; s <= 1; s += 2) {
			Boat boat = (spruce ? EntityTypes.SPRUCE_BOAT : EntityTypes.OAK_BOAT).create(level, EntitySpawnReason.STRUCTURE);
			if (boat == null) {
				continue;
			}
			double du = pierEnd - 1.5;
			double dv = s * 5.7;
			double x = cx + 0.5 + u.getStepX() * du + v.getStepX() * dv;
			double z = cz + 0.5 + u.getStepZ() * du + v.getStepZ() * dv;
			boat.snapTo(x, waterY + 0.6, z, u.toYRot(), 0.0F);
			level.addFreshEntity(boat);
		}
	}

	// ------------------------------------------------------------------ chemins

	/**
	 * Chemins : plus court chemin (8 directions) de chaque porte jusqu'au réseau déjà tracé (la place au départ), sur
	 * une grille qui interdit les bâtiments, les étals et le puits, pénalise les marges des maisons, les marches de plus
	 * d'un bloc et l'eau (passerelle). Les chemins se rejoignent donc au lieu de se croiser. La rue du port (3 de
	 * large, pavée) part du haut de l'escalier du quai ; les autres font 2 de large. Lampadaires tous les 10 blocs.
	 */
	private void paths() {
		int x0 = boxMinX;
		int z0 = boxMinZ;
		int width = boxMaxX - boxMinX + 1;
		int height = boxMaxZ - boxMinZ + 1;
		int n = width * height;
		int[] hgt = new int[n];
		boolean[] wet = new boolean[n];
		boolean[] wall = new boolean[n];
		int[] extra = new int[n];
		boolean[] net = new boolean[n];
		for (int i = 0; i < n; i++) {
			int x = x0 + i % width;
			int z = z0 + i / width;
			long k = key(x, z);
			int g = ground(x, z);
			hgt[i] = g;
			wet[i] = water(x, z, g);
			wall[i] = obstacles.contains(k);
			extra[i] = (wet[i] ? 60 : 0) + (reserved.contains(k) && !paved.contains(k) ? 8 : 0);
			net[i] = !wall[i] && plazaDist(x, z) <= PLAZA_R - 0.5;
		}
		record Source(int x, int z, boolean main) {}
		List<Source> sources = new ArrayList<>();
		if (shoreK >= 0) {
			int[] c = uv(landK, 0);
			sources.add(new Source(c[0], c[1], true));
		}
		List<Plot> byDistance = new ArrayList<>(plots);
		byDistance.sort(Comparator.comparingDouble(p -> plazaDist(p.ax, p.az)));
		for (Plot p : byDistance) {
			int[] c = local(p, p.doorX(), -1 - p.apron);
			sources.add(new Source(c[0], c[1], false));
		}
		for (Source s : sources) {
			int sx = s.x() - x0;
			int sz = s.z() - z0;
			if (sx < 0 || sz < 0 || sx >= width || sz >= height) {
				continue;
			}
			int start = sx + sz * width;
			wall[start] = false;
			int[] route = route(start, width, height, hgt, wet, wall, extra, net);
			if (route == null) {
				continue;
			}
			carve(route, width, x0, z0, s.main());
			for (int i : route) {
				net[i] = true;
			}
		}
		for (int[] l : lamps) {
			lamp(l[0], l[1]);
		}
	}

	/** Dijkstra de start jusqu'à la première case du réseau ; renvoie les cases (start inclus) ou null. */
	private static int[] route(int start, int width, int height, int[] hgt, boolean[] wet, boolean[] wall, int[] extra, boolean[] net) {
		int n = width * height;
		int[] dist = new int[n];
		int[] prev = new int[n];
		Arrays.fill(dist, Integer.MAX_VALUE);
		Arrays.fill(prev, -1);
		PriorityQueue<long[]> queue = new PriorityQueue<>(Comparator.comparingLong(a -> a[0]));
		dist[start] = 0;
		queue.add(new long[] {0, start});
		int end = -1;
		while (!queue.isEmpty()) {
			long[] top = queue.poll();
			int i = (int) top[1];
			if (top[0] > dist[i]) {
				continue;
			}
			if (net[i] && i != start) {
				end = i;
				break;
			}
			int x = i % width;
			int z = i / width;
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					if (dx == 0 && dz == 0) {
						continue;
					}
					int nx = x + dx;
					int nz = z + dz;
					if (nx < 0 || nz < 0 || nx >= width || nz >= height) {
						continue;
					}
					int j = nx + nz * width;
					if (wall[j]) {
						continue;
					}
					boolean diagonal = dx != 0 && dz != 0;
					if (diagonal && (wall[nx + z * width] || wall[x + nz * width])) {
						continue;
					}
					int dh = (wet[i] || wet[j]) ? 0 : Math.abs(hgt[j] - hgt[i]);
					int cost = (diagonal ? 14 : 10) + extra[j] + dh * 12 + (dh > 1 ? 90 : 0);
					if (dist[i] + cost < dist[j]) {
						dist[j] = dist[i] + cost;
						prev[j] = i;
						queue.add(new long[] {dist[j], j});
					}
				}
			}
		}
		if (end < 0) {
			return null;
		}
		List<Integer> cells = new ArrayList<>();
		for (int i = prev[end]; i != -1; i = prev[i]) {
			cells.add(i);
		}
		int[] out = new int[cells.size()];
		for (int i = 0; i < out.length; i++) {
			out[i] = cells.get(out.length - 1 - i);
		}
		return out;
	}

	private void carve(int[] route, int width, int x0, int z0, boolean main) {
		int sinceLamp = 4;
		boolean leftSide = true;
		for (int idx = 0; idx < route.length; idx++) {
			int i = route[idx];
			int x = x0 + i % width;
			int z = z0 + i / width;
			int j = idx + 1 < route.length ? route[idx + 1] : (idx > 0 ? route[idx - 1] : i);
			int dx = Integer.signum((x0 + j % width) - x);
			int dz = Integer.signum((z0 + j / width) - z);
			if (idx + 1 >= route.length) {
				dx = -dx;
				dz = -dz;
			}
			stamp(x, z, main);
			if (dx != 0 && dz != 0) {
				stamp(x + dx, z, main);
				if (main) {
					stamp(x, z + dz, main);
				}
			} else {
				int px = dz != 0 ? 1 : 0;
				int pz = dx != 0 ? 1 : 0;
				stamp(x + px, z + pz, main);
				if (main) {
					stamp(x - px, z - pz, main);
				}
			}
			// lampadaire sur le côté, en alternance
			if (++sinceLamp >= 10 && idx > 2 && idx < route.length - 2 && (dx != 0 || dz != 0)) {
				int side = leftSide ? 1 : -1;
				int off = main ? 3 : 2;
				int lx = x - dz * side * off;
				int lz = z + dx * side * off;
				if (lampSpot(lx, lz)) {
					lamps.add(new int[] {lx, lz});
					obstacles.add(key(lx, lz));
					sinceLamp = 0;
					leftSide = !leftSide;
				}
			}
		}
	}

	private boolean lampSpot(int x, int z) {
		long k = key(x, z);
		if (reserved.contains(k) || obstacles.contains(k) || pathCells.contains(k) || paved.contains(k)) {
			return false;
		}
		for (int[] l : lamps) {
			if (Math.abs(l[0] - x) + Math.abs(l[1] - z) < 6) {
				return false;
			}
		}
		return !water(x, z, ground(x, z));
	}

	private static boolean soil(BlockState s) {
		return s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.DIRT) || s.is(Blocks.PODZOL) || s.is(Blocks.COARSE_DIRT) || s.is(Blocks.MYCELIUM)
				|| s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.SAND) || s.is(Blocks.RED_SAND) || s.is(Blocks.GRAVEL) || s.is(Blocks.STONE)
				|| s.is(Blocks.ROOTED_DIRT) || s.is(Blocks.MUD) || s.is(Blocks.ANDESITE) || s.is(Blocks.DIORITE) || s.is(Blocks.GRANITE)
				|| s.is(Blocks.TUFF) || s.is(Blocks.CALCITE) || s.is(Blocks.MOSS_BLOCK) || s.is(Blocks.CLAY) || s.is(Blocks.PACKED_MUD);
	}

	private BlockState surface(boolean main) {
		float f = random.nextFloat();
		if (main) {
			return (f < 0.35F ? Blocks.COBBLESTONE : f < 0.6F ? Blocks.GRAVEL : f < 0.9F ? Blocks.DIRT_PATH : Blocks.MOSSY_COBBLESTONE).defaultBlockState();
		}
		return (f < 0.8F ? Blocks.DIRT_PATH : f < 0.9F ? Blocks.COARSE_DIRT : Blocks.GRAVEL).defaultBlockState();
	}

	private void stamp(int x, int z, boolean main) {
		long k = key(x, z);
		if (paved.contains(k) || obstacles.contains(k) || !pathCells.add(k)) {
			return;
		}
		int g = ground(x, z);
		BlockPos top = new BlockPos(x, g, z);
		if (water(x, z, g)) {
			level.setBlock(top, Blocks.SPRUCE_PLANKS.defaultBlockState(), FLAGS);
		} else if (soil(level.getBlockState(top))) {
			level.setBlock(top, surface(main), FLAGS);
		}
		if (!reserved.contains(k)) {
			clear(x, z, g + 1, g + 3);
			return;
		}
		// abords d'un bâtiment : on ne retire que la végétation (volets, lanternes, bûches restent en place)
		for (int y = g + 1; y <= g + 2; y++) {
			BlockPos b = new BlockPos(x, y, z);
			BlockState s = level.getBlockState(b);
			if (s.canBeReplaced() && s.getFluidState().isEmpty() && !s.isAir()) {
				level.setBlock(b, Blocks.AIR.defaultBlockState(), FLAGS);
			}
		}
	}

	private void lamp(int x, int z) {
		int g = ground(x, z);
		if (water(x, z, g)) {
			return;
		}
		built.add(key(x, z));
		clear(x, z, g + 1, g + 4);
		set(new BlockPos(x, g + 1, z), fence());
		set(new BlockPos(x, g + 2, z), fence());
		level.setBlock(new BlockPos(x, g + 3, z), Blocks.LANTERN.defaultBlockState(), FLAGS);
	}

	// ------------------------------------------------------------------ finitions

	/**
	 * Comble les cuvettes et rigoles (colonne dont au moins 3 voisines sont plus hautes et aucune plus basse) laissées
	 * par les raccords en pente qui se chevauchent entre deux bâtiments : plus de trou dans une ruelle. Plusieurs passes
	 * (une rigole se comble par ses bouts). Hors bâtiments, place, quai, eau.
	 */
	private void fillPits() {
		int filled = 0;
		for (int pass = 0; pass < 4; pass++) {
			for (int x = boxMinX + 1; x < boxMaxX; x++) {
				for (int z = boxMinZ + 1; z < boxMaxZ; z++) {
					long k = key(x, z);
					if (reserved.contains(k) || obstacles.contains(k) || paved.contains(k)) {
						continue;
					}
					int g = ground(x, z);
					if (water(x, z, g)) {
						continue;
					}
					int low = Integer.MAX_VALUE;
					int higher = 0;
					boolean ok = true;
					for (Direction d : Direction.Plane.HORIZONTAL) {
						int nx = x + d.getStepX();
						int nz = z + d.getStepZ();
						if (obstacles.contains(key(nx, nz))) {
							ok = false;
							break;
						}
						int ng = ground(nx, nz);
						if (ng < g || water(nx, nz, ng)) {
							ok = false;
							break;
						}
						if (ng > g) {
							higher++;
							low = Math.min(low, ng);
						}
					}
					if (!ok || higher < 3 || low - g > 3) {
						continue;
					}
					BlockState top = level.getBlockState(new BlockPos(x, g, z));
					BlockState fill = fillOf(top.is(Blocks.SAND) || top.is(Blocks.GRAVEL) || top.is(Blocks.RED_SAND) ? top : Blocks.DIRT.defaultBlockState());
					for (int y = g; y < low; y++) {
						level.setBlock(new BlockPos(x, y, z), fill, FLAGS);
					}
					level.setBlock(new BlockPos(x, low, z), top, FLAGS);
					clear(x, z, low + 1, low + 2);
					filled++;
				}
			}
		}
		if (filled > 0) {
			MinePiece.LOGGER.info("Village de départ : {} cuvettes comblées", filled);
		}
	}

	/** Fleurs, bottes de foin et buissons d'azalée autour des bâtiments (à 2-3 blocs des murs, sur l'herbe). */
	private void decorate() {
		for (Plot p : plots) {
			for (int i = 0; i < 12; i++) {
				int off = 2 + random.nextInt(2);
				int x;
				int z;
				switch (random.nextInt(4)) {
					case 0 -> { x = p.fMinX - off; z = p.fMinZ + random.nextInt(p.fMaxZ - p.fMinZ + 1); }
					case 1 -> { x = p.fMaxX + off; z = p.fMinZ + random.nextInt(p.fMaxZ - p.fMinZ + 1); }
					case 2 -> { x = p.fMinX + random.nextInt(p.fMaxX - p.fMinX + 1); z = p.fMinZ - off; }
					default -> { x = p.fMinX + random.nextInt(p.fMaxX - p.fMinX + 1); z = p.fMaxZ + off; }
				}
				long k = key(x, z);
				if (pathCells.contains(k) || obstacles.contains(k)) {
					continue;
				}
				int g = ground(x, z);
				BlockPos top = new BlockPos(x, g, z);
				if (!level.getBlockState(top).is(Blocks.GRASS_BLOCK) || !level.getBlockState(top.above()).isAir()) {
					continue;
				}
				float f = random.nextFloat();
				BlockState s = f < 0.25F ? Blocks.POPPY.defaultBlockState() : f < 0.5F ? Blocks.DANDELION.defaultBlockState()
						: f < 0.7F ? Blocks.AZURE_BLUET.defaultBlockState() : f < 0.82F ? Blocks.CORNFLOWER.defaultBlockState()
						: f < 0.92F ? Blocks.FLOWERING_AZALEA_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true)
						: Blocks.HAY_BLOCK.defaultBlockState();
				level.setBlock(top.above(), s, FLAGS);
			}
		}
	}

	/**
	 * Retire les feuilles orphelines (arbres abattus) : parcours en largeur depuis tous les troncs restants à travers
	 * les feuilles (6 pas au plus, comme le jeu) ; une feuille non atteinte disparaîtrait d'elle-même en lâchant des
	 * pousses partout, on la retire tout de suite. Les feuilles posées à la main (persistantes) restent.
	 */
	private void cleanLeaves() {
		int margin = 10;
		int x0 = boxMinX - margin;
		int z0 = boxMinZ - margin;
		int sx = boxMaxX - boxMinX + 1 + 2 * margin;
		int sz = boxMaxZ - boxMinZ + 1 + 2 * margin;
		int yMin = Integer.MAX_VALUE;
		int yMax = Integer.MIN_VALUE;
		for (Plot p : plots) {
			yMin = Math.min(yMin, p.y0);
			yMax = Math.max(yMax, p.y0);
		}
		yMin = Math.max(level.getMinY(), Math.min(yMin, sea) - 8);
		yMax = Math.min(level.getMaxY() - 1, Math.max(yMax, plazaY) + 48);
		int sy = yMax - yMin + 1;
		byte[] kind = new byte[sx * sz * sy];   // 1 tronc, 2 feuille, 3 feuille atteinte
		ArrayDeque<int[]> queue = new ArrayDeque<>();
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int ix = 0; ix < sx; ix++) {
			for (int iz = 0; iz < sz; iz++) {
				for (int iy = 0; iy < sy; iy++) {
					BlockState s = level.getBlockState(m.set(x0 + ix, yMin + iy, z0 + iz));
					if (s.isAir()) {
						continue;
					}
					int idx = (iy * sz + iz) * sx + ix;
					if (s.is(BlockTags.LOGS)) {
						kind[idx] = 1;
						queue.add(new int[] {ix, iy, iz, 0});
					} else if (s.is(BlockTags.LEAVES) && s.hasProperty(LeavesBlock.PERSISTENT) && !s.getValue(LeavesBlock.PERSISTENT)) {
						kind[idx] = 2;
					}
				}
			}
		}
		int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
		while (!queue.isEmpty()) {
			int[] c = queue.poll();
			if (c[3] >= 6) {
				continue;
			}
			for (int[] d : dirs) {
				int ix = c[0] + d[0];
				int iy = c[1] + d[1];
				int iz = c[2] + d[2];
				if (ix < 0 || iy < 0 || iz < 0 || ix >= sx || iy >= sy || iz >= sz) {
					continue;
				}
				int idx = (iy * sz + iz) * sx + ix;
				if (kind[idx] == 2) {
					kind[idx] = 3;
					queue.add(new int[] {ix, iy, iz, c[3] + 1});
				}
			}
		}
		int removed = 0;
		for (int ix = margin - 2; ix < sx - margin + 2; ix++) {
			for (int iz = margin - 2; iz < sz - margin + 2; iz++) {
				for (int iy = 0; iy < sy; iy++) {
					if (kind[(iy * sz + iz) * sx + ix] == 2) {
						level.setBlock(m.set(x0 + ix, yMin + iy, z0 + iz), Blocks.AIR.defaultBlockState(), FLAGS);
						removed++;
					}
				}
			}
		}
		// lianes qui pendaient de ces feuilles : une liane tient si un bloc plein la touche sur un côté ou au-dessus,
		// ou si la liane du dessus tient (parcours de haut en bas)
		int vines = 0;
		for (int ix = margin - 2; ix < sx - margin + 2; ix++) {
			for (int iz = margin - 2; iz < sz - margin + 2; iz++) {
				boolean held = false;
				for (int iy = sy - 1; iy >= 0; iy--) {
					m.set(x0 + ix, yMin + iy, z0 + iz);
					BlockState s = level.getBlockState(m);
					if (!s.is(Blocks.VINE)) {
						held = false;
						continue;
					}
					boolean anchored = held || solid(m.above());
					for (Direction d : Direction.Plane.HORIZONTAL) {
						anchored |= solid(m.relative(d));
					}
					if (!anchored) {
						level.setBlock(m, Blocks.AIR.defaultBlockState(), FLAGS);
						vines++;
					}
					held = anchored;
				}
			}
		}
		MinePiece.LOGGER.info("Village de départ : {} feuilles et {} lianes orphelines retirées", removed, vines);
	}

	private boolean solid(BlockPos pos) {
		BlockState s = level.getBlockState(pos);
		return !s.isAir() && !s.is(Blocks.VINE) && s.getFluidState().isEmpty();
	}

	/** Huit civils sur la place (ils trouveront seuls lits et métiers). */
	private void villagers() {
		for (int i = 0; i < 8; i++) {
			double a = i * Math.PI * 2 / 8 + 0.2;
			double x = cx + 0.5 + Math.cos(a) * 3.3;
			double z = cz + 0.5 + Math.sin(a) * 3.3;
			Villager vil = EntityTypes.VILLAGER.create(level, EntitySpawnReason.STRUCTURE);
			if (vil == null) {
				continue;
			}
			vil.snapTo(x, plazaY + 1, z, random.nextFloat() * 360.0F, 0.0F);
			vil.finalizeSpawn(level, level.getCurrentDifficultyAt(vil.blockPosition()), EntitySpawnReason.STRUCTURE, null);
			vil.setPersistenceRequired();
			level.addFreshEntity(vil);
		}
	}

	/** Makino derrière le comptoir de la taverne (le portillon fermé la garde au bar). */
	private void makino(Plot p) {
		NpcEntity.Makino makino = ModEntities.MAKINO.create(level, EntitySpawnReason.STRUCTURE);
		if (makino == null) {
			return;
		}
		BlockPos pos = at(p, 13, 1, 5);
		makino.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, p.rot.rotate(Direction.WEST).toYRot(), 0.0F);
		makino.setPersistenceRequired();
		level.addFreshEntity(makino);
	}
}
