package minepiece.noah.world.arlong;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import minepiece.noah.MinePiece;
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
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;

/**
 * Île d'Arlong Park (East Blue) : Arlong Park (tour pagode, cour à bassins, canaux, kiosques), le village de
 * Cocoyashi, la mandarineraie de Bellemère, collines et plages. Elle apparaît en pleine mer, comme Shells Town.
 *
 * Fonctionnement (le même que Shells Town) :
 * - la structure "minepiece:arlong_park" (data/minepiece/worldgen/structure + structure_set) décide OÙ sont les îles :
 *   c'est elle que /locate structure minepiece:arlong_park trouve ;
 * - l'île fait 16 x 16 chunks : les blocs sont posés par l'élément de génération "minepiece:arlong_park", chunk par
 *   chunk, aux emplacements de la structure (même placement, même test) ; Arlong apparaît dans sa tour ;
 * - seulement en pleine mer tempérée ou chaude (biome du tag has_structure/arlong_park au centre, eau profonde sur
 *   tout le pourtour) et jamais à moins de 22 chunks d'une Shells Town.
 * Les blocs viennent de minepiece/structures/arlong_park.bin (tools/MakeArlongPark.java).
 */
public final class ArlongPark {
	public static final ResourceKey<StructureSet> SET = ResourceKey.create(Registries.STRUCTURE_SET, MinePiece.id("arlong_park"));
	public static final ResourceKey<PlacedFeature> FEATURE = ResourceKey.create(Registries.PLACED_FEATURE, MinePiece.id("arlong_park"));
	/** Dimensions de l'île en chunks. */
	public static final int CHUNKS = 16;
	/** Dernière couche d'eau dans le fichier (niveau de la mer - 1). */
	public static final int FILE_WATER_TOP = 10;
	/** Où Arlong apparaît (blocs, dans le fichier) : dans la salle du trône, au pied de la tour. */
	public static final int ARLONG_X = 88, ARLONG_Y = 15, ARLONG_Z = 128;

	/** Mers où l'île peut apparaître : tempérées et chaudes (île tropicale : jamais dans les mers froides ou gelées). */
	public static final net.minecraft.tags.TagKey<net.minecraft.world.level.biome.Biome> BIOMES =
			net.minecraft.tags.TagKey.create(Registries.BIOME, MinePiece.id("has_structure/arlong_park"));

	public static StructureType<ArlongParkStructure> TYPE;
	public static StructurePieceType PIECE;

	private record Key(long seed, long chunk) {}

	private static final Map<Key, Boolean> CACHE = new ConcurrentHashMap<>();

	private ArlongPark() {}

	public static void init() {
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTING.register(server -> {
			shellsSet = server.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).getValue(ShellsTown.SET);
			ownSet = server.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).getValue(SET);
			CACHE.clear();
		});
		TYPE = Registry.register(BuiltInRegistries.STRUCTURE_TYPE, MinePiece.id("arlong_park"), () -> ArlongParkStructure.CODEC);
		PIECE = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, MinePiece.id("arlong_park"),
				(StructurePieceType.ContextlessType) ArlongParkPiece::new);
		Registry.register(BuiltInRegistries.FEATURE_TYPE, MinePiece.id("arlong_park"), ArlongParkFeature.CODEC);
		BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(), GenerationStep.Decoration.TOP_LAYER_MODIFICATION, FEATURE);
	}

	/** Coin nord-ouest de l'île (chunk) pour une île dont l'origine de structure est le chunk donné. */
	public static ChunkPos corner(ChunkPos start) {
		return new ChunkPos(start.x() - CHUNKS / 2, start.z() - CHUNKS / 2);
	}

	/** L'île peut-elle se poser ici ? (pleine mer, loin des Shells Town ; résultat mis en cache, déterministe) */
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
		return !nearShellsTown(seed, start, gen, biomes, random, heights);
	}

	/** Une Shells Town à moins de 22 chunks (les deux îles se chevaucheraient) ? */
	private static boolean nearShellsTown(long seed, ChunkPos start, ChunkGenerator gen, BiomeSource biomes, RandomState random, LevelHeightAccessor heights) {
		StructureSet set = shellsSet;
		if (set == null || !(set.placement() instanceof RandomSpreadStructurePlacement p)) {
			return false;
		}
		int spacing = p.spacing(), reach = 22;
		for (int rx = Math.floorDiv(start.x() - reach, spacing); rx <= Math.floorDiv(start.x() + reach, spacing); rx++) {
			for (int rz = Math.floorDiv(start.z() - reach, spacing); rz <= Math.floorDiv(start.z() + reach, spacing); rz++) {
				ChunkPos s = p.getPotentialStructureChunk(seed, rx * spacing, rz * spacing);
				if (Math.abs(s.x() - start.x()) < reach && Math.abs(s.z() - start.z()) < reach && ShellsTown.valid(seed, s, gen, biomes, random, heights)) {
					return true;
				}
			}
		}
		return false;
	}

	/** Placements des Shells Town et des îles d'Arlong Park (lus au démarrage du serveur, avant les premiers chunks). */
	static volatile StructureSet shellsSet, ownSet;

	/** Une île d'Arlong Park à moins de « reach » chunks de ce chunk ? (Baratie : jamais sur l'île) */
	public static boolean near(long seed, ChunkPos at, int reach, ChunkGenerator gen, BiomeSource biomes, RandomState random, LevelHeightAccessor heights) {
		StructureSet set = ownSet;
		if (set == null || !(set.placement() instanceof RandomSpreadStructurePlacement p)) {
			return false;
		}
		int spacing = p.spacing();
		for (int rx = Math.floorDiv(at.x() - reach, spacing); rx <= Math.floorDiv(at.x() + reach, spacing); rx++) {
			for (int rz = Math.floorDiv(at.z() - reach, spacing); rz <= Math.floorDiv(at.z() + reach, spacing); rz++) {
				ChunkPos s = p.getPotentialStructureChunk(seed, rx * spacing, rz * spacing);
				if (Math.abs(s.x() - at.x()) < reach && Math.abs(s.z() - at.z()) < reach && valid(seed, s, gen, biomes, random, heights)) {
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
				ArlongParkFeature.placeTile(level, level.getChunkSource().getGenerator(), tx, tz, new ChunkPos(c.x() + tx, c.z() + tz));
			}
		}
	}
}
