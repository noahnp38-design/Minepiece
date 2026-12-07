package minepiece.noah.world.shells;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import minepiece.noah.MinePiece;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BiomeTags;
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
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;

/**
 * Shells Town : île complète (port, ville en terrasses, base de la Marine de Morgan et ses deux tours, phare...) qui
 * apparaît en pleine mer. Les blocs viennent de minepiece/structures/shells_town.bin, construit par
 * tools/MakeShellsTown.java d'après les images officielles (tools/shells_town/reference).
 *
 * Fonctionnement :
 * - la structure "minepiece:shells_town" (data/minepiece/worldgen/structure + structure_set) décide OÙ sont les îles :
 *   c'est elle que /locate structure minepiece:shells_town trouve ;
 * - l'île fait 17 x 19 chunks, plus que ce qu'une structure vanilla peut couvrir (17 chunks max autour de son origine) :
 *   les blocs sont donc posés par l'élément de génération "minepiece:shells_town", chunk par chunk, exactement aux
 *   emplacements de la structure (même placement, même test d'océan) ;
 * - seulement en pleine mer : biome océanique au centre ET eau profonde sur tout le pourtour de l'île.
 */
public final class ShellsTown {
	public static final ResourceKey<StructureSet> SET = ResourceKey.create(Registries.STRUCTURE_SET, MinePiece.id("shells_town"));
	public static final ResourceKey<PlacedFeature> FEATURE = ResourceKey.create(Registries.PLACED_FEATURE, MinePiece.id("shells_town"));
	/** Dimensions de l'île en chunks (272 x 304 blocs, construite par tools/MakeShellsTown.java). */
	public static final int CHUNKS_X = 17;
	public static final int CHUNKS_Z = 19;
	/** Niveau de l'eau dans le fichier (dernière couche d'eau). */
	public static final int FILE_WATER_TOP = 5;
	/** Haut de l'île au-dessus du niveau de la mer (drapeau de la grande tour de la Marine). */
	public static final int TOP_ABOVE_SEA = 106;

	public static StructureType<ShellsTownStructure> TYPE;
	public static StructurePieceType PIECE;

	private record Key(long seed, long chunk) {}

	private static final Map<Key, Boolean> CACHE = new ConcurrentHashMap<>();

	private ShellsTown() {}

	public static void init() {
		TYPE = Registry.register(BuiltInRegistries.STRUCTURE_TYPE, MinePiece.id("shells_town"), () -> ShellsTownStructure.CODEC);
		PIECE = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, MinePiece.id("shells_town"),
				(StructurePieceType.ContextlessType) ShellsTownPiece::new);
		Registry.register(BuiltInRegistries.FEATURE_TYPE, MinePiece.id("shells_town"), ShellsTownFeature.CODEC);
		BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(), GenerationStep.Decoration.TOP_LAYER_MODIFICATION, FEATURE);
	}

	/** Coin nord-ouest de l'île (chunk) pour une île dont l'origine de structure est le chunk donné. */
	public static ChunkPos corner(ChunkPos start) {
		return new ChunkPos(start.x() - CHUNKS_X / 2, start.z() - CHUNKS_Z / 2);
	}

	/**
	 * L'île peut-elle se poser ici ? Centre en biome océanique (même test que la vérification de biome de la structure) et
	 * eau d'au moins 4 blocs de profondeur sur le centre, les coins et le pourtour : jamais collée à une côte ou à un
	 * village. Résultat mis en cache (déterministe : même graine = même réponse partout).
	 */
	public static boolean valid(long seed, ChunkPos start, ChunkGenerator gen, BiomeSource biomes, RandomState random, LevelHeightAccessor heights) {
		return CACHE.computeIfAbsent(new Key(seed, start.pack()), k -> compute(start, gen, biomes, random, heights));
	}

	private static boolean compute(ChunkPos start, ChunkGenerator gen, BiomeSource biomes, RandomState random, LevelHeightAccessor heights) {
		int sea = gen.getSeaLevel();
		int cx = start.getMiddleBlockX();
		int cz = start.getMiddleBlockZ();
		if (!biomes.createUncachedResolver(random).getNoiseBiome(QuartPos.fromBlock(cx), QuartPos.fromBlock(sea), QuartPos.fromBlock(cz)).is(BiomeTags.IS_OCEAN)) {
			return false;
		}
		int hx = CHUNKS_X * 8 + 8;
		int hz = CHUNKS_Z * 8 + 8;
		for (int i = -2; i <= 2; i++) {
			for (int j = -2; j <= 2; j++) {
				int x = cx + hx * i / 2;
				int z = cz + hz * j / 2;
				if (gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, heights, random) > sea - 4) {
					return false;
				}
			}
		}
		return true;
	}
}
