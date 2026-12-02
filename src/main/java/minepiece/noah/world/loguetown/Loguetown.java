package minepiece.noah.world.loguetown;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import minepiece.noah.MinePiece;
import minepiece.noah.world.arlong.ArlongPark;
import minepiece.noah.world.shells.ShellsTown;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;

/**
 * Île de Loguetown (East Blue, la ville du commencement et de la fin) : la ville fortifiée au pied de sa montagne, la
 * base de la Marine de Smoker, la grande place et l'échafaud de Gol D. Roger, l'église à dôme, le port et son phare.
 * Elle apparaît en pleine mer, comme Shells Town et Arlong Park.
 *
 * Fonctionnement (le même qu'Arlong Park) :
 * - la structure "minepiece:loguetown" (data/minepiece/worldgen/structure + structure_set) décide OÙ sont les îles :
 *   c'est elle que /locate structure minepiece:loguetown trouve ;
 * - l'île fait 20 x 20 chunks : les blocs sont posés par l'élément de génération "minepiece:loguetown", chunk par chunk,
 *   aux emplacements de la structure (même placement, même test) ; Smoker, Tashigi et les Marines sont à la base et
 *   sur la place, Baggy sur l'échafaud ;
 * - seulement en pleine mer (biome du tag has_structure/loguetown au centre, eau profonde sur tout le pourtour), jamais
 *   à moins de 24 chunks d'une Shells Town ou d'une île d'Arlong Park.
 * Les blocs viennent de minepiece/structures/loguetown.bin (tools/MakeLoguetown.java).
 */
public final class Loguetown {
	public static final ResourceKey<StructureSet> SET = ResourceKey.create(Registries.STRUCTURE_SET, MinePiece.id("loguetown"));
	public static final ResourceKey<Structure> KEY = ResourceKey.create(Registries.STRUCTURE, MinePiece.id("loguetown"));
	public static final ResourceKey<PlacedFeature> FEATURE = ResourceKey.create(Registries.PLACED_FEATURE, MinePiece.id("loguetown"));
	/** Dimensions de l'île en chunks. */
	public static final int CHUNKS = 20;
	/** Dernière couche d'eau dans le fichier (niveau de la mer - 1). */
	public static final int FILE_WATER_TOP = 10;
	/** Sol de la ville dans le fichier (bloc du dessus) et dessus des quais. */
	public static final int FILE_GROUND = FILE_WATER_TOP + 4, FILE_QUAY = FILE_WATER_TOP + 2;

	/** Mers où l'île peut apparaître : toutes sauf les mers gelées. */
	public static final net.minecraft.tags.TagKey<net.minecraft.world.level.biome.Biome> BIOMES =
			net.minecraft.tags.TagKey.create(Registries.BIOME, MinePiece.id("has_structure/loguetown"));

	public static StructureType<LoguetownStructure> TYPE;
	public static StructurePieceType PIECE;

	private record Key(long seed, long chunk) {}

	private static final Map<Key, Boolean> CACHE = new ConcurrentHashMap<>();

	/** Placements des Shells Town et des îles de Loguetown (lus au démarrage du serveur, avant les premiers chunks). */
	static volatile StructureSet shellsSet, ownSet;

	private Loguetown() {}

	public static void init() {
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTING.register(server -> {
			shellsSet = server.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).getValue(ShellsTown.SET);
			ownSet = server.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).getValue(SET);
			CACHE.clear();
		});
		TYPE = Registry.register(BuiltInRegistries.STRUCTURE_TYPE, MinePiece.id("loguetown"), () -> LoguetownStructure.CODEC);
		PIECE = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, MinePiece.id("loguetown"),
				(StructurePieceType.ContextlessType) LoguetownPiece::new);
		Registry.register(BuiltInRegistries.FEATURE_TYPE, MinePiece.id("loguetown"), LoguetownFeature.CODEC);
		BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(), GenerationStep.Decoration.TOP_LAYER_MODIFICATION, FEATURE);
	}

	/** Coin nord-ouest de l'île (chunk) pour une île dont l'origine de structure est le chunk donné. */
	public static ChunkPos corner(ChunkPos start) {
		return new ChunkPos(start.x() - CHUNKS / 2, start.z() - CHUNKS / 2);
	}

	/** L'île peut-elle se poser ici ? (pleine mer, loin des autres îles ; résultat mis en cache, déterministe) */
	public static boolean valid(long seed, ChunkPos start, ChunkGenerator gen, BiomeSource biomes, RandomState random, LevelHeightAccessor heights) {
		return CACHE.computeIfAbsent(new Key(seed, start.pack()), k -> compute(seed, start, gen, biomes, random, heights));
	}

	private static boolean compute(long seed, ChunkPos start, ChunkGenerator gen, BiomeSource biomes, RandomState random, LevelHeightAccessor heights) {
		int sea = gen.getSeaLevel();
		int cx = start.getMiddleBlockX();
		int cz = start.getMiddleBlockZ();
		if (!biomes.createUncachedResolver(random).getNoiseBiome(QuartPos.fromBlock(cx), QuartPos.fromBlock(sea), QuartPos.fromBlock(cz)).is(BIOMES)) {
			return false;
		}
		int half = CHUNKS * 8 + 8;
		for (int i = -2; i <= 2; i++) {
			for (int j = -2; j <= 2; j++) {
				int x = cx + half * i / 2;
				int z = cz + half * j / 2;
				if (gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, heights, random) > sea - 4) {
					return false;
				}
			}
		}
		return !near(shellsSet, seed, start, 24, gen, biomes, random, heights, true)
				&& !ArlongPark.near(seed, start, 24, gen, biomes, random, heights);
	}

	/** Une île de Loguetown à moins de « reach » chunks de ce chunk ? (Baratie, navires : jamais sur l'île) */
	public static boolean near(long seed, ChunkPos at, int reach, ChunkGenerator gen, BiomeSource biomes, RandomState random, LevelHeightAccessor heights) {
		return near(ownSet, seed, at, reach, gen, biomes, random, heights, false);
	}

	private static boolean near(StructureSet set, long seed, ChunkPos at, int reach, ChunkGenerator gen, BiomeSource biomes, RandomState random,
			LevelHeightAccessor heights, boolean shells) {
		if (set == null || !(set.placement() instanceof RandomSpreadStructurePlacement p)) {
			return false;
		}
		int spacing = p.spacing();
		for (int rx = Math.floorDiv(at.x() - reach, spacing); rx <= Math.floorDiv(at.x() + reach, spacing); rx++) {
			for (int rz = Math.floorDiv(at.z() - reach, spacing); rz <= Math.floorDiv(at.z() + reach, spacing); rz++) {
				ChunkPos s = p.getPotentialStructureChunk(seed, rx * spacing, rz * spacing);
				if (Math.abs(s.x() - at.x()) < reach && Math.abs(s.z() - at.z()) < reach
						&& (shells ? ShellsTown.valid(seed, s, gen, biomes, random, heights) : valid(seed, s, gen, biomes, random, heights))) {
					return true;
				}
			}
		}
		return false;
	}

	/** Pose toute l'île tout de suite (chunks chargés), coin nord-ouest en (x, z) : commandes et tests. */
	public static void placeNow(ServerLevel level, int x, int z) {
		ChunkPos c = new ChunkPos(x >> 4, z >> 4);
		for (int tx = 0; tx < CHUNKS; tx++) {
			for (int tz = 0; tz < CHUNKS; tz++) {
				level.getChunk(c.x() + tx, c.z() + tz);
				LoguetownFeature.placeTile(level, level.getChunkSource().getGenerator(), tx, tz, new ChunkPos(c.x() + tx, c.z() + tz));
			}
		}
	}
}
