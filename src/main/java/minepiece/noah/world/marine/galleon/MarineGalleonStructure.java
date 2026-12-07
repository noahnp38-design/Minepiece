package minepiece.noah.world.marine.galleon;

import java.util.Optional;

import com.mojang.serialization.MapCodec;
import minepiece.noah.MinePiece;
import minepiece.noah.world.SkyIslandConfig;
import minepiece.noah.world.SkyIslandData;
import minepiece.noah.world.SkyIslands;
import minepiece.noah.world.marine.MarineShipConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BuiltinStructureSets;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

/**
 * Structure "minepiece:marine_galleon" : le galion de la Marine, en haute mer uniquement (biomes de
 * data/minepiece/tags/worldgen/biome/has_structure/marine_galleon.json). Mêmes règles que le grand navire
 * (MarineShipStructure, même fréquence : config/minepiece-navire-marine.json) : toute l'emprise en eau profonde dans un
 * océan accepté, loin du village de départ, des îles et structures de la mer et des îles volantes ; en plus, jamais à
 * côté d'un emplacement du grand navire de guerre.
 */
public class MarineGalleonStructure extends Structure {
	public static final MapCodec<MarineGalleonStructure> CODEC = simpleCodec(MarineGalleonStructure::new);

	private static final ResourceKey<StructureSet> BARATIE = ResourceKey.create(Registries.STRUCTURE_SET, MinePiece.id("baratie"));
	private static final ResourceKey<StructureSet> ANNEXES = ResourceKey.create(Registries.STRUCTURE_SET, MinePiece.id("annexes"));
	private static final ResourceKey<StructureSet> MARINE_SHIP = ResourceKey.create(Registries.STRUCTURE_SET, MinePiece.id("marine_ship"));
	private static final ResourceKey<StructureSet> SHELLS_TOWN = ResourceKey.create(Registries.STRUCTURE_SET, MinePiece.id("shells_town"));

	/** Points de contrôle de l'emprise (repère local du galion : x le long, de la poupe -34 au beaupré 42 ; z en travers). */
	private static final int[] CHECK_X = {-34, -26, -18, -10, -2, 6, 14, 22, 30, 40};
	private static final int[] CHECK_Z = {-15, -8, 0, 8, 15};

	public MarineGalleonStructure(StructureSettings settings) {
		super(settings);
	}

	@Override
	protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
		MarineShipConfig cfg = MarineShipConfig.get();
		if (!cfg.enabled || ctx.random().nextDouble() >= cfg.chance) {
			return Optional.empty();
		}
		Rotation rot = Rotation.getRandom(ctx.random());
		ChunkPos start = ctx.chunkPos();
		ChunkGenerator gen = ctx.chunkGenerator();
		int sea = gen.getSeaLevel();
		int cx = start.getMiddleBlockX();
		int cz = start.getMiddleBlockZ();
		BlockPos origin = new BlockPos(cx, sea, cz);

		// loin du village de départ
		BlockPos village = minepiece.noah.world.village.SafeZone.center();
		if (village != null) {
			double dx = cx - village.getX(), dz = cz - village.getZ();
			if (dx * dx + dz * dz < (double) cfg.villageDistance * cfg.villageDistance) {
				return Optional.empty();
			}
		}
		// toute l'emprise en eau profonde, dans un océan accepté
		BiomeResolver biomes = ctx.biomeSource().createUncachedResolver(ctx.randomState());
		for (int lx : CHECK_X) {
			for (int lz : CHECK_Z) {
				int[] w = MarineGalleonPiece.toWorld(lx, lz, rot);
				int x = cx + w[0], z = cz + w[1];
				if (gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, ctx.heightAccessor(), ctx.randomState()) > sea - cfg.minDepth) {
					return Optional.empty();
				}
				if (!ctx.validBiome().test(biomes.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(sea), QuartPos.fromBlock(z)))) {
					return Optional.empty();
				}
			}
		}
		// les autres structures de la mer
		if (minepiece.noah.world.arlong.ArlongPark.near(ctx.seed(), start, 12, gen, ctx.biomeSource(), ctx.randomState(), ctx.heightAccessor())
				|| minepiece.noah.world.loguetown.Loguetown.near(ctx.seed(), start, 14, gen, ctx.biomeSource(), ctx.randomState(), ctx.heightAccessor())
				|| near(ctx, BARATIE, start, 8)
				|| near(ctx, BuiltinStructureSets.OCEAN_MONUMENTS, start, 6)
				|| near(ctx, BuiltinStructureSets.SHIPWRECKS, start, 3)
				|| near(ctx, BuiltinStructureSets.OCEAN_RUINS, start, 3)
				|| near(ctx, ANNEXES, start, 4)
				|| near(ctx, SHELLS_TOWN, start, 10)
				|| underSkyIsland(ctx, cx, cz)) {
			return Optional.empty();
		}
		return Optional.of(new GenerationStub(origin, builder -> builder.addPiece(new MarineGalleonPiece(origin, rot))));
	}

	/**
	 * Un emplacement possible de cet ensemble de structures à moins de reach chunks ? (Sans savoir si la structure y
	 * apparaîtra vraiment : on préfère laisser la place.)
	 */
	private static boolean near(GenerationContext ctx, ResourceKey<StructureSet> key, ChunkPos start, int reach) {
		StructureSet set = ctx.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).getValue(key);
		if (set == null || !(set.placement() instanceof RandomSpreadStructurePlacement p)) {
			return false;
		}
		int spacing = p.spacing();
		for (int rx = Math.floorDiv(start.x() - reach, spacing); rx <= Math.floorDiv(start.x() + reach, spacing); rx++) {
			for (int rz = Math.floorDiv(start.z() - reach, spacing); rz <= Math.floorDiv(start.z() + reach, spacing); rz++) {
				ChunkPos s = p.getPotentialStructureChunk(ctx.seed(), rx * spacing, rz * spacing);
				if (Math.abs(s.x() - start.x()) <= reach && Math.abs(s.z() - start.z()) <= reach) {
					return true;
				}
			}
		}
		return false;
	}

	/** Une île volante au-dessus de l'emprise (les mâts montent à 56 blocs au-dessus de la mer) ? */
	private static boolean underSkyIsland(GenerationContext ctx, int cx, int cz) {
		SkyIslandConfig sky = SkyIslandConfig.get();
		SkyIslandData data = SkyIslandData.get();
		if (!sky.enabled || data == null) {
			return false;
		}
		int r = 48;
		for (int x = cx - r; x <= cx + r; x += 2 * r) {
			for (int z = cz - r; z <= cz + r; z += 2 * r) {
				SkyIslands.Island island = SkyIslands.islandAt(ctx.seed(), x, z, ctx.chunkGenerator(), ctx.heightAccessor(), ctx.randomState());
				if (island != null && cx + r >= island.x() && cx - r <= island.x() + data.width()
						&& cz + r >= island.z() && cz - r <= island.z() + data.length()) {
					return true;
				}
			}
		}
		return false;
	}

	@Override
	public StructureType<?> type() {
		return MarineGalleon.TYPE;
	}
}
