package minepiece.noah.world.arlong;

import com.mojang.serialization.MapCodec;
import minepiece.noah.entity.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

/**
 * Pose l'île d'Arlong Park, chunk par chunk (dernière étape de décoration), aux emplacements choisis par la structure
 * minepiece:arlong_park (même placement, même test) : jamais d'écriture hors du chunk en cours.
 * - colonnes de pleine mer du fichier (que de l'eau) : ignorées (la vraie mer et son fond restent) ;
 * - colonnes de l'île : posées entièrement (terrain, bâtiments, eau des bassins et des canaux, air au-dessus), puis le
 *   socle est prolongé jusqu'au vrai fond marin (roche ; pilotis du ponton : le même bois) pour que rien ne flotte ;
 * - Arlong apparaît dans la salle du trône quand le chunk de la tour est généré.
 */
public record ArlongParkFeature() implements Feature {
	public static final MapCodec<ArlongParkFeature> CODEC = MapCodec.unit(new ArlongParkFeature());

	@Override
	public MapCodec<ArlongParkFeature> codec() {
		return CODEC;
	}

	@Override
	public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
		ServerLevel server = level.getLevel();
		if (server.dimension() != Level.OVERWORLD || ArlongParkData.get() == null) {
			return false;
		}
		StructureSet set = server.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.STRUCTURE_SET).getValue(ArlongPark.SET);
		if (set == null || !(set.placement() instanceof RandomSpreadStructurePlacement placement)) {
			return false;
		}
		long seed = level.getSeed();
		ChunkPos here = new ChunkPos(origin.getX() >> 4, origin.getZ() >> 4);
		int spacing = placement.spacing();
		for (int rx = Math.floorDiv(here.x() - ArlongPark.CHUNKS, spacing); rx <= Math.floorDiv(here.x() + ArlongPark.CHUNKS, spacing); rx++) {
			for (int rz = Math.floorDiv(here.z() - ArlongPark.CHUNKS, spacing); rz <= Math.floorDiv(here.z() + ArlongPark.CHUNKS, spacing); rz++) {
				ChunkPos start = placement.getPotentialStructureChunk(seed, rx * spacing, rz * spacing);
				ChunkPos c = ArlongPark.corner(start);
				int tx = here.x() - c.x();
				int tz = here.z() - c.z();
				if (tx < 0 || tz < 0 || tx >= ArlongPark.CHUNKS || tz >= ArlongPark.CHUNKS) {
					continue;
				}
				if (!ArlongPark.valid(seed, start, generator, generator.getBiomeSource(), server.getChunkSource().randomState(), level)) {
					continue;
				}
				return placeTile(level, generator, tx, tz, here);
			}
		}
		return false;
	}

	/** Pose la colonne de chunk (tx, tz) du fichier dans le chunk « here ». */
	static boolean placeTile(WorldGenLevel level, ChunkGenerator generator, int tx, int tz, ChunkPos here) {
		ArlongParkData data = ArlongParkData.get();
		short[] col = data == null ? null : data.tile(tx, tz);
		if (col == null) {
			return false;
		}
		int sea = generator.getSeaLevel();
		int dy = (sea - 1) - ArlongPark.FILE_WATER_TOP;
		int x0 = here.getMinBlockX();
		int z0 = here.getMinBlockZ();
		int minY = level.getMinY();
		int maxY = level.getMaxY();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		BlockState stone = Blocks.STONE.defaultBlockState();
		for (int z = 0; z < 16; z++) {
			for (int x = 0; x < 16; x++) {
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
					if (s == null || (s.isAir() && wy < sea)) {
						continue;
					}
					level.setBlock(pos.set(x0 + x, wy, z0 + z), s, Block.UPDATE_CLIENTS);
					if (!s.isAir() && !s.is(Blocks.WATER) && wy < lowest) {
						lowest = wy;
						lowestState = s;
					}
				}
				// socle : jusqu'au vrai fond (roche ; les pilotis du ponton descendent en bois)
				if (lowest != Integer.MAX_VALUE) {
					BlockState fillState = lowestState.is(net.minecraft.tags.BlockTags.LOGS) ? lowestState : stone;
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
		// Arlong, dans sa tour
		if (tx == ArlongPark.ARLONG_X >> 4 && tz == ArlongPark.ARLONG_Z >> 4) {
			Mob arlong = ModEntities.ARLONG.create(level.getLevel(), EntitySpawnReason.STRUCTURE);
			if (arlong != null) {
				arlong.snapTo(x0 + (ArlongPark.ARLONG_X & 15) + 0.5, ArlongPark.ARLONG_Y + dy, z0 + (ArlongPark.ARLONG_Z & 15) + 0.5, 180.0F, 0.0F);
				arlong.setPersistenceRequired();
				level.addFreshEntityWithPassengers(arlong);
			}
		}
		return true;
	}
}
