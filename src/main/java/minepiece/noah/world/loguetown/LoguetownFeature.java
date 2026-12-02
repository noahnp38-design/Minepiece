package minepiece.noah.world.loguetown;

import com.mojang.serialization.MapCodec;
import minepiece.noah.entity.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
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
 * Pose l'île de Loguetown, chunk par chunk (dernière étape de décoration), aux emplacements choisis par la structure
 * minepiece:loguetown (même placement, même test) : jamais d'écriture hors du chunk en cours.
 * - colonnes de pleine mer du fichier (que de l'eau) : ignorées (la vraie mer et son fond restent) ;
 * - colonnes de l'île : posées entièrement (terrain, bâtiments, eau des fontaines, air au-dessus), puis le socle est
 *   prolongé jusqu'au vrai fond marin (roche ; pilotis : le même bois) pour que rien ne flotte — sauf sous les tabliers
 *   de bois des pontons, qui restent sur l'eau, portés par leurs pilotis ;
 * - les habitants apparaissent quand leur chunk est généré : Smoker, Tashigi et les Marines (base, place, porte du
 *   port), Baggy debout sur l'échafaud.
 */
public record LoguetownFeature() implements Feature {
	public static final MapCodec<LoguetownFeature> CODEC = MapCodec.unit(new LoguetownFeature());

	/** Habitant à faire apparaître (coordonnées du fichier ; regard : 0 = sud, 90 = ouest, 180 = nord, 270 = est). */
	private record Resident(EntityType<? extends Mob> type, int x, int y, int z, float yaw, boolean marine) {}

	private static final int GY = Loguetown.FILE_GROUND + 1, QY = Loguetown.FILE_QUAY + 1;

	private static Resident[] residents() {
		return new Resident[] {
				new Resident(ModEntities.SMOKER, 170, GY, 128, 180.0F, false),
				new Resident(ModEntities.TASHIGI, 175, GY, 128, 180.0F, false),
				new Resident(ModEntities.BUGGY, 170, GY + 10, 166, 0.0F, false),
				new Resident(ModEntities.MARINE, 166, GY, 157, 0.0F, true),
				new Resident(ModEntities.MARINE, 174, GY, 157, 0.0F, true),
				new Resident(ModEntities.MARINE, 158, GY, 182, 0.0F, true),
				new Resident(ModEntities.MARINE, 184, GY, 182, 0.0F, true),
				new Resident(ModEntities.MARINE, 152, GY, 118, 270.0F, true),
				new Resident(ModEntities.MARINE, 188, GY, 118, 90.0F, true),
				new Resident(ModEntities.MARINE, 166, QY, 264, 0.0F, true),
				new Resident(ModEntities.MARINE, 174, QY, 264, 0.0F, true)};
	}

	@Override
	public MapCodec<LoguetownFeature> codec() {
		return CODEC;
	}

	@Override
	public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
		ServerLevel server = level.getLevel();
		if (server.dimension() != Level.OVERWORLD || LoguetownData.get() == null) {
			return false;
		}
		StructureSet set = server.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.STRUCTURE_SET).getValue(Loguetown.SET);
		if (set == null || !(set.placement() instanceof RandomSpreadStructurePlacement placement)) {
			return false;
		}
		long seed = level.getSeed();
		ChunkPos here = new ChunkPos(origin.getX() >> 4, origin.getZ() >> 4);
		int spacing = placement.spacing();
		for (int rx = Math.floorDiv(here.x() - Loguetown.CHUNKS, spacing); rx <= Math.floorDiv(here.x() + Loguetown.CHUNKS, spacing); rx++) {
			for (int rz = Math.floorDiv(here.z() - Loguetown.CHUNKS, spacing); rz <= Math.floorDiv(here.z() + Loguetown.CHUNKS, spacing); rz++) {
				ChunkPos start = placement.getPotentialStructureChunk(seed, rx * spacing, rz * spacing);
				ChunkPos c = Loguetown.corner(start);
				int tx = here.x() - c.x();
				int tz = here.z() - c.z();
				if (tx < 0 || tz < 0 || tx >= Loguetown.CHUNKS || tz >= Loguetown.CHUNKS) {
					continue;
				}
				if (!Loguetown.valid(seed, start, generator, generator.getBiomeSource(), server.getChunkSource().randomState(), level)) {
					continue;
				}
				return placeTile(level, generator, tx, tz, here);
			}
		}
		return false;
	}

	/** Pose la colonne de chunk (tx, tz) du fichier dans le chunk « here ». */
	static boolean placeTile(WorldGenLevel level, ChunkGenerator generator, int tx, int tz, ChunkPos here) {
		LoguetownData data = LoguetownData.get();
		short[] col = data == null ? null : data.tile(tx, tz);
		if (col == null) {
			return false;
		}
		int sea = generator.getSeaLevel();
		int dy = (sea - 1) - Loguetown.FILE_WATER_TOP;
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
				// socle jusqu'au vrai fond (roche ; pilotis en bois) ; rien sous les tabliers des pontons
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
		for (Resident r : residents()) {
			if (r.x() >> 4 != tx || r.z() >> 4 != tz) {
				continue;
			}
			Mob mob = r.type().create(level.getLevel(), EntitySpawnReason.STRUCTURE);
			if (mob == null) {
				continue;
			}
			BlockPos at = new BlockPos(x0 + (r.x() & 15), r.y() + dy, z0 + (r.z() & 15));
			mob.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, r.yaw(), 0.0F);
			if (r.marine()) {
				mob.finalizeSpawn(level, level.getCurrentDifficultyAt(at), EntitySpawnReason.STRUCTURE, null);
			}
			mob.setPersistenceRequired();
			level.addFreshEntityWithPassengers(mob);
		}
		return true;
	}
}
