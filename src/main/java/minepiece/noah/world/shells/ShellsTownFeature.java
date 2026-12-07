package minepiece.noah.world.shells;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

/**
 * Pose Shells Town, chunk par chunk (dernière étape de décoration), aux emplacements choisis par la structure
 * minepiece:shells_town (même placement, même test d'océan) : jamais d'écriture hors du chunk en cours.
 * - colonnes de pleine mer du fichier (que de l'eau) : ignorées (la vraie mer et son fond restent) ;
 * - colonnes de l'île : posées entièrement (terrain, bâtiments, air au-dessus pour dégager la mer), puis la roche est
 *   prolongée jusqu'au vrai fond marin pour que l'île ne flotte jamais (pilotis : le même bois) ; les pontons et les
 *   barques restent sur l'eau.
 */
public record ShellsTownFeature() implements Feature {
	public static final MapCodec<ShellsTownFeature> CODEC = MapCodec.unit(new ShellsTownFeature());

	@Override
	public MapCodec<ShellsTownFeature> codec() {
		return CODEC;
	}

	@Override
	public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
		ServerLevel server = level.getLevel();
		if (server.dimension() != Level.OVERWORLD) {
			return false;
		}
		ShellsTownData data = ShellsTownData.get();
		if (data == null) {
			return false;
		}
		StructureSet set = server.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.STRUCTURE_SET)
				.getValue(ShellsTown.SET);
		if (set == null || !(set.placement() instanceof RandomSpreadStructurePlacement placement)) {
			return false;
		}
		long seed = level.getSeed();
		ChunkPos here = new ChunkPos(origin.getX() >> 4, origin.getZ() >> 4);
		int spacing = placement.spacing();
		// îles dont l'emprise (18 x 19 chunks autour de leur origine) peut toucher ce chunk
		for (int rx = Math.floorDiv(here.x() - ShellsTown.CHUNKS_X, spacing); rx <= Math.floorDiv(here.x() + ShellsTown.CHUNKS_X, spacing); rx++) {
			for (int rz = Math.floorDiv(here.z() - ShellsTown.CHUNKS_Z, spacing); rz <= Math.floorDiv(here.z() + ShellsTown.CHUNKS_Z, spacing); rz++) {
				ChunkPos start = placement.getPotentialStructureChunk(seed, rx * spacing, rz * spacing);
				ChunkPos c = ShellsTown.corner(start);
				int tx = here.x() - c.x();
				int tz = here.z() - c.z();
				if (tx < 0 || tz < 0 || tx >= ShellsTown.CHUNKS_X || tz >= ShellsTown.CHUNKS_Z) {
					continue;
				}
				if (!ShellsTown.valid(seed, start, generator, generator.getBiomeSource(), server.getChunkSource().randomState(), level)) {
					continue;
				}
				return placeTile(level, generator, data, tx, tz, here);
			}
		}
		return false;
	}

	private static boolean placeTile(WorldGenLevel level, ChunkGenerator generator, ShellsTownData data, int tx, int tz, ChunkPos here) {
		short[] col = data.tile(tx, tz);
		if (col == null) {
			return false;
		}
		int sea = generator.getSeaLevel();
		int dy = (sea - 1) - ShellsTown.FILE_WATER_TOP;
		int x0 = here.getMinBlockX();
		int z0 = here.getMinBlockZ();
		int minY = level.getMinY();
		int maxY = level.getMaxY();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		BlockState stone = Blocks.STONE.defaultBlockState();
		for (int z = 0; z < 16; z++) {
			for (int x = 0; x < 16; x++) {
				// colonne de l'île = au moins un bloc qui n'est ni de l'air ni de l'eau au-dessus du fond marin du fichier
				boolean island = false;
				for (int y = 0; y < data.height && !island; y++) {
					BlockState s = data.state(col[(y * 16 + z) * 16 + x]);
					island = s != null && !s.isAir() && !s.is(Blocks.WATER);
				}
				if (!island) {
					continue;
				}
				int lowest = Integer.MAX_VALUE;
				BlockState lowestState = stone;
				for (int y = 0; y < data.height; y++) {
					int wy = y + dy;
					if (wy < minY || wy > maxY) {
						continue;
					}
					BlockState s = data.state(col[(y * 16 + z) * 16 + x]);
					if (s == null) {
						continue;
					}
					if (s.isAir() && wy < sea) {
						continue;
					}
					level.setBlock(pos.set(x0 + x, wy, z0 + z), s, Block.UPDATE_CLIENTS);
					if (!s.isAir() && !s.is(Blocks.WATER) && wy < lowest) {
						lowest = wy;
						lowestState = s;
					}
				}
				// socle jusqu'au vrai fond (roche ; pilotis : le même bois) pour que l'île ne flotte pas au-dessus d'un océan
				// profond ; rien sous les tabliers des pontons et les coques des barques, qui restent sur l'eau
				boolean deck = lowestState.is(BlockTags.PLANKS) || lowestState.getBlock() instanceof SlabBlock;
				if (lowest != Integer.MAX_VALUE && !deck) {
					BlockState fillState = lowestState.is(BlockTags.LOGS) ? lowestState : stone;
					for (int wy = lowest - 1, n = 0; wy > minY && n < 96; wy--, n++) {
						BlockState cur = level.getBlockState(pos.set(x0 + x, wy, z0 + z));
						if (!cur.isAir() && cur.getFluidState().isEmpty() && !cur.canBeReplaced()) {
							break;
						}
						level.setBlock(pos, fillState, Block.UPDATE_CLIENTS);
					}
				}
			}
		}
		return true;
	}
}
