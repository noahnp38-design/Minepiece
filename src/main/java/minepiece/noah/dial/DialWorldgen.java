package minepiece.noah.dial;

import java.util.ArrayList;
import java.util.List;

import minepiece.noah.quest.StoryNpcs;
import minepiece.noah.world.SkyIslandData;
import minepiece.noah.world.SkyIslands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Les Dials sur les îles célestes (appelé par SkyIslandFeature après la pose de chaque colonne de chunk) :
 *   - des coquillages célestes posés au hasard sur le sable des plages (1 colonne sur 22) et, plus rarement, sur les
 *     nuages (1 sur 900) ;
 *   - l'étal de Pagaya, l'artisan de Dials, sur la plage qui longe la mer de nuages intérieure, avec Pagaya derrière
 *     son comptoir.
 * Comme l'île, tout est posé chunk par chunk : chaque chunk ne pose que ses propres blocs.
 */
public final class DialWorldgen {
	/** Étal : position dans le fichier de l'île (x, z) et niveau du sable (y du fichier) ; plage plate repérée à la main. */
	private static final int STALL_X = 361, STALL_Z = 411, SAND_Y = 95;
	/** Pagaya, derrière le comptoir (coordonnées du fichier, sur le sable). */
	private static final int NPC_X = 363, NPC_Z = 413;

	private record Put(int x, int y, int z, BlockState state) {}

	private static List<Put> stall;

	private DialWorldgen() {}

	/** Coquillages et étal pour la colonne de chunk (x0, z0) de l'île ; y0 = altitude du niveau 0 du fichier. */
	public static void decorate(WorldGenLevel level, RandomSource random, SkyIslands.Island island, SkyIslandData data, byte[] col,
			int x0, int z0, int y0) {
		int fx0 = x0 - island.x(), fz0 = z0 - island.z();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int z = 0; z < 16; z++) {
			for (int x = 0; x < 16; x++) {
				int top = -1;
				for (int y = data.height - 1; y >= 0; y--) {
					if (col[(y * 16 + z) * 16 + x] != 0) {
						top = y;
						break;
					}
				}
				if (top < 0 || inStall(fx0 + x, fz0 + z)) {
					continue;
				}
				BlockState s = data.state(col[(top * 16 + z) * 16 + x]);
				if (s == null) {
					continue;
				}
				float chance = s.is(Blocks.SAND) ? 1.0F / 22.0F
						: s.is(Blocks.WOOL.pick(DyeColor.WHITE)) || s.is(Blocks.CONCRETE.pick(DyeColor.WHITE)) ? 1.0F / 900.0F : 0.0F;
				if (chance <= 0.0F || random.nextFloat() >= chance) {
					continue;
				}
				pos.set(x0 + x, y0 + top + 1, z0 + z);
				if (pos.getY() < level.getMaxY() && level.getBlockState(pos).isAir()) {
					Direction facing = Direction.from2DDataValue(random.nextInt(4));
					level.setBlock(pos, Dials.SKY_SHELL.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, facing), Block.UPDATE_CLIENTS);
				}
			}
		}
		buildStall(level, island, x0, z0, y0);
	}

	private static boolean inStall(int fx, int fz) {
		return fx >= STALL_X - 2 && fx <= STALL_X + 6 && fz >= STALL_Z - 2 && fz <= STALL_Z + 6;
	}

	/** Pose les blocs de l'étal qui tombent dans ce chunk ; Pagaya apparaît avec le chunk de son comptoir. */
	private static void buildStall(WorldGenLevel level, SkyIslands.Island island, int x0, int z0, int y0) {
		int sx0 = island.x() + STALL_X - 1, sz0 = island.z() + STALL_Z - 1;
		if (sx0 > x0 + 15 || sx0 + 6 < x0 || sz0 > z0 + 15 || sz0 + 6 < z0) {
			return;
		}
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (Put p : stall()) {
			int wx = island.x() + p.x, wz = island.z() + p.z;
			if (wx < x0 || wx > x0 + 15 || wz < z0 || wz > z0 + 15) {
				continue;
			}
			level.setBlock(pos.set(wx, y0 + p.y, wz), p.state, Block.UPDATE_CLIENTS);
		}
		int nx = island.x() + NPC_X, nz = island.z() + NPC_Z;
		if (nx >= x0 && nx <= x0 + 15 && nz >= z0 && nz <= z0 + 15) {
			Entity pagaya = StoryNpcs.PAGAYA_TYPE.create(level.getLevel(), EntitySpawnReason.STRUCTURE);
			if (pagaya != null) {
				// face à la mer de nuages (ouest), d'où arrivent les clients
				float yaw = Direction.WEST.toYRot();
				pagaya.snapTo(nx + 0.5, y0 + SAND_Y + 1, nz + 0.5, yaw, 0.0F);
				if (pagaya instanceof Mob mob) {
					mob.setYHeadRot(yaw);
					mob.setYBodyRot(yaw);
					mob.setPersistenceRequired();
				}
				level.addFreshEntity(pagaya);
			}
		}
	}

	/**
	 * L'étal (coordonnées du fichier de l'île) : quatre poteaux de bouleau, toit rayé blanc et bleu ciel surmonté d'un
	 * petit nuage, comptoir de tonneaux face à la mer de nuages, étagère de tonneaux au fond, tapis bleu ciel, lanternes.
	 */
	private static synchronized List<Put> stall() {
		if (stall != null) {
			return stall;
		}
		List<Put> out = new ArrayList<>();
		int fy = SAND_Y + 1;
		int x0 = STALL_X, z0 = STALL_Z;
		BlockState post = Blocks.BIRCH_FENCE.defaultBlockState();
		BlockState white = Blocks.WOOL.pick(DyeColor.WHITE).defaultBlockState();
		BlockState blue = Blocks.WOOL.pick(DyeColor.LIGHT_BLUE).defaultBlockState();
		BlockState barrelUp = Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP);
		BlockState barrelWest = Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.WEST);
		// dégage l'espace de l'étal (herbe haute, coquillages…)
		for (int x = x0 - 1; x <= x0 + 5; x++) {
			for (int z = z0 - 1; z <= z0 + 5; z++) {
				for (int y = fy; y <= fy + 4; y++) {
					out.add(new Put(x, y, z, Blocks.AIR.defaultBlockState()));
				}
			}
		}
		// poteaux
		for (int[] c : new int[][] {{x0, z0}, {x0 + 4, z0}, {x0, z0 + 4}, {x0 + 4, z0 + 4}}) {
			for (int y = fy; y < fy + 3; y++) {
				out.add(new Put(c[0], y, c[1], post));
			}
		}
		// toit rayé (débord d'un bloc) et petit nuage au sommet
		for (int x = x0 - 1; x <= x0 + 5; x++) {
			for (int z = z0 - 1; z <= z0 + 5; z++) {
				out.add(new Put(x, fy + 3, z, (z - z0) % 2 == 0 ? white : blue));
			}
		}
		for (int x = x0 + 1; x <= x0 + 3; x++) {
			for (int z = z0 + 1; z <= z0 + 3; z++) {
				out.add(new Put(x, fy + 4, z, white));
			}
		}
		// comptoir face à l'ouest (la mer de nuages) : tonneaux, lanterne posée dessus
		for (int z = z0 + 1; z <= z0 + 3; z++) {
			out.add(new Put(x0, fy, z, barrelWest));
		}
		out.add(new Put(x0, fy + 1, z0 + 1, Blocks.LANTERN.defaultBlockState()));
		out.add(new Put(x0, fy + 1, z0 + 3, Blocks.DYED_CANDLE.pick(DyeColor.LIGHT_BLUE).defaultBlockState()));
		// étagère du fond : tonneaux sur deux rangs
		for (int z = z0 + 1; z <= z0 + 3; z++) {
			out.add(new Put(x0 + 4, fy, z, barrelUp));
			out.add(new Put(x0 + 4, fy + 1, z, z == z0 + 2 ? Blocks.LANTERN.defaultBlockState() : barrelUp));
		}
		// tapis bleu ciel derrière le comptoir
		for (int x = x0 + 1; x <= x0 + 3; x++) {
			for (int z = z0 + 1; z <= z0 + 3; z++) {
				out.add(new Put(x, fy, z, Blocks.CARPET.pick(DyeColor.LIGHT_BLUE).defaultBlockState()));
			}
		}
		stall = List.copyOf(out);
		return stall;
	}

	/** Position (monde) de Pagaya pour une île donnée : tests et commandes. */
	public static BlockPos pagayaPos(SkyIslands.Island island, SkyIslandData data) {
		return new BlockPos(island.x() + NPC_X, island.baseY() + data.yMin + SAND_Y + 1, island.z() + NPC_Z);
	}
}
