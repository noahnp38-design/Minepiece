package minepiece.noah.annexe.world;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.WallSide;

/**
 * Modèle 3D d'une structure secondaire, calculé une fois par (structure, graine, variante) puis gardé en cache :
 * repère local avant rotation, y = 0 = niveau où l'on marche (le sol est en y = -1).
 *
 * Chaque case : un bloc (null = on laisse le terrain) et un mode : {@link #ALWAYS} (remplace tout) ou {@link #FILL}
 * (ne bouche que l'air, l'eau et les plantes : murs de grotte qui ne dépassent jamais du terrain).
 * Le modèle liste aussi ses coffres (table de butin), panneaux, distributeurs garnis, cadres, et ses gardiens.
 * Les barrières, vitres, barreaux et murets sont raccordés ici (le modèle connaît tous ses voisins).
 */
public abstract class AnnexeModel {
	public static final byte ALWAYS = 0, FILL = 1;

	public final AnnexeKind kind;
	public final int minX, maxX, minY, maxY, minZ, maxZ;
	private final int sx, sy, sz;
	private final List<BlockState> palette = new ArrayList<>();
	private final Map<BlockState, Short> index = new HashMap<>();
	private final short[] cells;
	private final byte[] modes;

	protected final RandomSource random;
	protected final int variant;

	/** Bloc de soutien sous les colonnes posées au sol (null : aucun). */
	protected BlockState support;
	/** Hauteur locale de la couche de sol (soutien sous les colonnes qui ont un bloc à ce niveau). */
	protected int supportLevel = -1;

	public final List<Spawn> spawns = new ArrayList<>();
	public final List<Loot> loots = new ArrayList<>();
	public final List<Sign> signs = new ArrayList<>();
	public final List<Dispense> dispensers = new ArrayList<>();
	public final List<Frame> frames = new ArrayList<>();

	/** Gardiens : types de mobs posés par la structure. */
	public enum Guard { PIRATE, PIRATE_GUNNER, CAPTAIN, HUNTER, HUNTER_GUNNER, MARINE, MARINE_GUNNER, LIEUTENANT, DROWNED }

	public record Spawn(double x, double y, double z, Guard guard) {}

	/** Coffre, tonneau ou bloc suspect à remplir avec une table de butin (chests/annexe/&lt;table&gt;). */
	public record Loot(int x, int y, int z, String table) {}

	public record Sign(int x, int y, int z, String[] lines) {}

	public record Dispense(int x, int y, int z, ItemStack stack) {}

	/** Cadre accroché au mur (facing : direction vers laquelle il regarde, repère local). */
	public record Frame(int x, int y, int z, Direction facing, ItemStack stack) {}

	protected AnnexeModel(AnnexeKind kind, long seed, int variant) {
		this.kind = kind;
		this.minX = kind.minX;
		this.maxX = kind.maxX;
		this.minY = kind.minY;
		this.maxY = kind.maxY;
		this.minZ = kind.minZ;
		this.maxZ = kind.maxZ;
		this.sx = maxX - minX + 1;
		this.sy = maxY - minY + 1;
		this.sz = maxZ - minZ + 1;
		this.cells = new short[sx * sy * sz];
		this.modes = new byte[sx * sy * sz];
		this.random = RandomSource.create(seed);
		this.variant = variant;
		palette.add(null);
	}

	/** Construit le modèle puis raccorde barrières et vitres. */
	protected final void finish() {
		connect();
	}

	// ------------------------------------------------------------------ cache

	private static final Map<String, AnnexeModel> CACHE = new LinkedHashMap<>(16, 0.75F, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<String, AnnexeModel> e) {
			return size() > 24;
		}
	};

	public static AnnexeModel get(AnnexeKind kind, long seed, int variant) {
		String key = kind.name() + ":" + seed + ":" + variant;
		synchronized (CACHE) {
			AnnexeModel m = CACHE.get(key);
			if (m == null) {
				m = kind.build(seed, variant);
				CACHE.put(key, m);
			}
			return m;
		}
	}

	// ------------------------------------------------------------------ accès

	public BlockState at(int x, int y, int z) {
		if (!inside(x, y, z)) {
			return null;
		}
		return palette.get(cells[idx(x, y, z)]);
	}

	public byte mode(int x, int y, int z) {
		return inside(x, y, z) ? modes[idx(x, y, z)] : ALWAYS;
	}

	/** Hauteur (locale) à partir de laquelle soutenir la colonne jusqu'au terrain, ou MIN_VALUE. */
	public int supportFrom(int x, int z) {
		if (support == null) {
			return Integer.MIN_VALUE;
		}
		BlockState s = at(x, supportLevel, z);
		return s != null && !s.isAir() && s.getFluidState().isEmpty() ? supportLevel : Integer.MIN_VALUE;
	}

	public BlockState supportState() {
		return support;
	}

	private boolean inside(int x, int y, int z) {
		return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
	}

	private int idx(int x, int y, int z) {
		return ((y - minY) * sz + (z - minZ)) * sx + (x - minX);
	}

	// ------------------------------------------------------------------ dessin

	protected void set(int x, int y, int z, BlockState s) {
		set(x, y, z, s, ALWAYS);
	}

	protected void set(int x, int y, int z, BlockState s, byte mode) {
		if (!inside(x, y, z)) {
			return;
		}
		short i = index.computeIfAbsent(s, k -> {
			palette.add(k);
			return (short) (palette.size() - 1);
		});
		int id = idx(x, y, z);
		cells[id] = i;
		modes[id] = mode;
	}

	protected void set(int x, int y, int z, Block b) {
		set(x, y, z, b.defaultBlockState());
	}

	/** Bouche seulement l'air et l'eau (murs enterrés). */
	protected void fillOnly(int x, int y, int z, BlockState s) {
		set(x, y, z, s, FILL);
	}

	protected void erase(int x, int y, int z) {
		if (inside(x, y, z)) {
			cells[idx(x, y, z)] = 0;
		}
	}

	protected void air(int x, int y, int z) {
		set(x, y, z, AIR);
	}

	protected void fill(int x0, int y0, int z0, int x1, int y1, int z1, BlockState s) {
		for (int y = Math.min(y0, y1); y <= Math.max(y0, y1); y++)
			for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++)
				for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++) set(x, y, z, s);
	}

	protected void fill(int x0, int y0, int z0, int x1, int y1, int z1, Block b) {
		fill(x0, y0, z0, x1, y1, z1, b.defaultBlockState());
	}

	/** Murs d'une boîte (sans dessus ni dessous). */
	protected void walls(int x0, int y0, int z0, int x1, int y1, int z1, BlockState s) {
		for (int y = y0; y <= y1; y++) {
			for (int x = x0; x <= x1; x++) {
				set(x, y, z0, s);
				set(x, y, z1, s);
			}
			for (int z = z0; z <= z1; z++) {
				set(x0, y, z, s);
				set(x1, y, z, s);
			}
		}
	}

	protected void clear(int x0, int y0, int z0, int x1, int y1, int z1) {
		fill(x0, y0, z0, x1, y1, z1, AIR);
	}

	protected boolean isSet(int x, int y, int z) {
		BlockState s = at(x, y, z);
		return s != null && !s.isAir();
	}

	protected boolean chance(float p) {
		return random.nextFloat() < p;
	}

	protected <T> T pick(T[] values) {
		return values[random.nextInt(values.length)];
	}

	// ------------------------------------------------------------------ contenu

	protected void spawn(double x, double y, double z, Guard g) {
		spawns.add(new Spawn(x, y, z, g));
	}

	/** Coffre (facing = direction de l'ouverture, repère local) avec table de butin. */
	protected void chest(int x, int y, int z, Direction facing, String table) {
		set(x, y, z, Blocks.CHEST.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing));
		loots.add(new Loot(x, y, z, table));
	}

	protected void barrel(int x, int y, int z, Direction facing, String table) {
		set(x, y, z, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, facing));
		if (table != null) {
			loots.add(new Loot(x, y, z, table));
		}
	}

	protected void sign(int x, int y, int z, Direction facing, Block wallSign, String... lines) {
		set(x, y, z, wallSign.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing));
		signs.add(new Sign(x, y, z, lines));
	}

	protected void frame(int x, int y, int z, Direction facing, ItemStack stack) {
		frames.add(new Frame(x, y, z, facing, stack));
	}

	// ------------------------------------------------------------------ états utiles

	protected static final BlockState AIR = Blocks.AIR.defaultBlockState();
	protected static final BlockState WATER = Blocks.WATER.defaultBlockState();

	protected static BlockState wool(DyeColor c) {
		return Blocks.WOOL.pick(c).defaultBlockState();
	}

	protected static BlockState carpet(DyeColor c) {
		return Blocks.CARPET.pick(c).defaultBlockState();
	}

	protected static BlockState concrete(DyeColor c) {
		return Blocks.CONCRETE.pick(c).defaultBlockState();
	}

	protected static BlockState stairs(Block b, Direction facing, boolean top) {
		return b.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing)
				.setValue(BlockStateProperties.HALF, top ? net.minecraft.world.level.block.state.properties.Half.TOP
						: net.minecraft.world.level.block.state.properties.Half.BOTTOM);
	}

	protected static BlockState slab(Block b, boolean top) {
		return b.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE,
				top ? net.minecraft.world.level.block.state.properties.SlabType.TOP : net.minecraft.world.level.block.state.properties.SlabType.BOTTOM);
	}

	protected static BlockState log(Block b, Direction.Axis axis) {
		return b.defaultBlockState().setValue(BlockStateProperties.AXIS, axis);
	}

	protected static BlockState facing(Block b, Direction d) {
		BlockState s = b.defaultBlockState();
		if (s.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
			return s.setValue(BlockStateProperties.HORIZONTAL_FACING, d);
		}
		return s.setValue(BlockStateProperties.FACING, d);
	}

	protected static BlockState trapdoor(Block b, Direction facing, boolean top, boolean open) {
		return b.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing)
				.setValue(BlockStateProperties.HALF, top ? net.minecraft.world.level.block.state.properties.Half.TOP
						: net.minecraft.world.level.block.state.properties.Half.BOTTOM)
				.setValue(BlockStateProperties.OPEN, open);
	}

	protected static BlockState lantern(boolean hanging) {
		return Blocks.LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, hanging);
	}

	protected static BlockState wallTorch(Direction facing) {
		return Blocks.WALL_TORCH.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
	}

	/** Porte (deux moitiés) ; facing = côté extérieur. */
	protected void door(int x, int y, int z, Block door, Direction facing) {
		BlockState d = door.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
		set(x, y, z, d.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER));
		set(x, y + 1, z, d.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
	}

	/** Lit (pied en (x, z), tête vers facing). */
	protected void bed(int x, int y, int z, Block bed, Direction facing) {
		BlockState b = bed.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
		set(x, y, z, b.setValue(BlockStateProperties.BED_PART, net.minecraft.world.level.block.state.properties.BedPart.FOOT));
		set(x + facing.getStepX(), y, z + facing.getStepZ(), b.setValue(BlockStateProperties.BED_PART,
				net.minecraft.world.level.block.state.properties.BedPart.HEAD));
	}

	/** Drapeau (plan vertical de laine, colonnes le long de x ou de z) ; motif : lignes du haut vers le bas. */
	protected void flag(int x0, int y0, int z0, boolean alongX, Map<Character, BlockState> colors, String... rows) {
		for (int r = 0; r < rows.length; r++) {
			String row = rows[r];
			for (int c = 0; c < row.length(); c++) {
				BlockState s = colors.get(row.charAt(c));
				if (s == null) {
					continue;
				}
				int y = y0 - r;
				if (alongX) set(x0 + c, y, z0, s);
				else set(x0, y, z0 + c, s);
			}
		}
	}

	// ------------------------------------------------------------------ raccords

	private void connect() {
		Direction[] dirs = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
		for (int y = minY; y <= maxY; y++) {
			for (int z = minZ; z <= maxZ; z++) {
				for (int x = minX; x <= maxX; x++) {
					BlockState s = palette.get(cells[idx(x, y, z)]);
					if (s == null) {
						continue;
					}
					Block b = s.getBlock();
					boolean fence = b instanceof FenceBlock;
					boolean bars = b instanceof IronBarsBlock;
					boolean wall = b instanceof WallBlock;
					if (!fence && !bars && !wall) {
						continue;
					}
					byte mode = modes[idx(x, y, z)];
					int links = 0;
					boolean[] l = new boolean[4];
					for (int i = 0; i < 4; i++) {
						Direction d = dirs[i];
						BlockState n = at(x + d.getStepX(), y, z + d.getStepZ());
						boolean link = n != null && !n.isAir() && n.getFluidState().isEmpty()
								&& (n.getBlock().getClass() == b.getClass() || (fence && n.getBlock() instanceof net.minecraft.world.level.block.FenceGateBlock)
										|| n.canOcclude() || (wall && n.getBlock() instanceof IronBarsBlock));
						l[i] = link;
						if (link) links++;
						if (fence || bars) {
							s = s.setValue(cross(d), link);
						} else {
							s = s.setValue(wallSide(d), link ? WallSide.LOW : WallSide.NONE);
						}
					}
					if (wall) {
						boolean straight = links == 2 && ((l[0] && l[2]) || (l[1] && l[3]));
						BlockState above = at(x, y + 1, z);
						s = s.setValue(WallBlock.UP, !straight || (above != null && !above.isAir()));
					}
					set(x, y, z, s, mode);
				}
			}
		}
	}

	private static BooleanProperty cross(Direction d) {
		return switch (d) {
			case NORTH -> CrossCollisionBlock.NORTH;
			case EAST -> CrossCollisionBlock.EAST;
			case SOUTH -> CrossCollisionBlock.SOUTH;
			default -> CrossCollisionBlock.WEST;
		};
	}

	private static EnumProperty<WallSide> wallSide(Direction d) {
		return switch (d) {
			case NORTH -> WallBlock.NORTH;
			case EAST -> WallBlock.EAST;
			case SOUTH -> WallBlock.SOUTH;
			default -> WallBlock.WEST;
		};
	}
}
