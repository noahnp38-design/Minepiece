package minepiece.noah.world.marine;

import java.util.Optional;

import com.mojang.serialization.MapCodec;
import minepiece.noah.MinePiece;
import minepiece.noah.world.SkyIslandConfig;
import minepiece.noah.world.SkyIslandData;
import minepiece.noah.world.SkyIslands;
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
 * Structure "minepiece:marine_ship" : le grand navire de guerre de la Marine, en haute mer uniquement (biomes de
 * data/minepiece/tags/worldgen/biome/has_structure/marine_ship.json). Le point est refusé :
 * - si la tentative est écartée par la fréquence (config/minepiece-navire-marine.json, chance) ;
 * - si un seul point de l'emprise tournée (coque, roues à aubes et une marge, grille de 9 x 5 points) a un fond à moins
 *   de minDepth blocs sous la surface (terre, île, plage, haut-fond, rivière étroite) ou un biome qui n'est pas un océan
 *   accepté ;
 * - près du village de départ, d'Arlong Park, de Loguetown, du Baratie, d'un monument, d'une épave, de ruines sous-marines,
 *   d'une structure annexe du mod (épave, camp...) ou sous une île volante.
 * La ligne de flottaison est le niveau de la mer du monde ; l'orientation est l'une des quatre, au hasard (graine).
 */
public class MarineShipStructure extends Structure {
	public static final MapCodec<MarineShipStructure> CODEC = simpleCodec(MarineShipStructure::new);

	private static final ResourceKey<StructureSet> BARATIE = ResourceKey.create(Registries.STRUCTURE_SET, MinePiece.id("baratie"));
	private static final ResourceKey<StructureSet> ANNEXES = ResourceKey.create(Registries.STRUCTURE_SET, MinePiece.id("annexes"));

	/** Points de contrôle de l'emprise (repère local du navire : x le long, z en travers ; roues à |z| = 12). */
	private static final int[] CHECK_X = {-34, -26, -18, -10, -2, 6, 14, 22, 34};
	private static final int[] CHECK_Z = {-14, -7, 0, 7, 14};

	public MarineShipStructure(StructureSettings settings) {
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
				int[] w = MarineShipPiece.toWorld(lx, lz, rot);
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
				|| underSkyIsland(ctx, cx, cz)) {
			return Optional.empty();
		}
		return Optional.of(new GenerationStub(origin, builder -> builder.addPiece(new MarineShipPiece(origin, rot))));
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

	/** Une île volante au-dessus de l'emprise (les mâts montent à 42 blocs au-dessus de la mer) ? */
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
		return MarineShip.TYPE;
	}
}
