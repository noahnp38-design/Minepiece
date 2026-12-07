package minepiece.noah.annexe.world;

import java.util.Arrays;
import java.util.Optional;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import minepiece.noah.annexe.Annexes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

/**
 * Structure "minepiece:annexe" : une des six structures secondaires (champ "kind" du fichier
 * worldgen/structure/&lt;id&gt;.json). Choisit le lieu (relief brut du générateur, sans rien charger), la rotation et la
 * variante ; refuse :
 * - tant que le serveur démarre (l'emplacement du village de départ n'est pas encore décidé) ;
 * - à moins de Annexes.VILLAGE_DISTANCE blocs du centre du village de départ ;
 * - près des îles d'Arlong Park et de Loguetown (Shells Town : zone d'exclusion du structure_set) ;
 * - si le terrain ne convient pas (plage pour le camp, eau peu profonde ou plage pour l'épave, terrain plat et sec pour
 *   l'avant-poste, les ruines et le repaire, colline au-dessus de la salle pour la grotte).
 */
public class AnnexeStructure extends Structure {
	public static final MapCodec<AnnexeStructure> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
			settingsCodec(i),
			AnnexeKind.CODEC.fieldOf("kind").forGetter(s -> s.kind)
	).apply(i, AnnexeStructure::new));

	private final AnnexeKind kind;

	public AnnexeStructure(StructureSettings settings, AnnexeKind kind) {
		super(settings);
		this.kind = kind;
	}

	@Override
	public StructureType<?> type() {
		return Annexes.STRUCTURE;
	}

	private record Site(BlockPos origin, Rotation rotation, int variant) {}

	/**
	 * Points essayés autour du milieu du chunk de départ, du plus proche au plus loin (pas de 16 blocs, jusqu'à 48) : les
	 * biomes recherchés (plage, eau peu profonde, jungle...) sont souvent étroits, le milieu du chunk tombe rarement dedans.
	 * 48 blocs + la demi-emprise (30 au plus) restent loin des 8 chunks au-delà desquels une pièce n'est plus référencée.
	 */
	private static final int[][] OFFSETS = offsets(3, 16);
	/** Points au bon biome dont on teste le terrain, au plus (le relief coûte plus cher que le biome). */
	private static final int MAX_TERRAIN_TRIES = 4;

	private static int[][] offsets(int n, int step) {
		java.util.List<int[]> l = new java.util.ArrayList<>();
		for (int i = -n; i <= n; i++) {
			for (int j = -n; j <= n; j++) {
				l.add(new int[] {i * step, j * step});
			}
		}
		l.sort(java.util.Comparator.comparingInt(o -> o[0] * o[0] + o[1] * o[1]));
		return l.toArray(int[][]::new);
	}

	@Override
	protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
		if (!Annexes.ready()) {
			return Optional.empty();
		}
		ChunkPos start = ctx.chunkPos();
		int mx = start.getMiddleBlockX();
		int mz = start.getMiddleBlockZ();
		BlockPos village = minepiece.noah.world.village.SafeZone.center();
		var biomes = ctx.biomeSource().createUncachedResolver(ctx.randomState());
		Site site = null;
		int tries = 0;
		for (int[] o : OFFSETS) {
			int cx = mx + o[0], cz = mz + o[1];
			if (village != null) {
				double dx = cx - village.getX(), dz = cz - village.getZ();
				if (dx * dx + dz * dz < (double) Annexes.VILLAGE_DISTANCE * Annexes.VILLAGE_DISTANCE) {
					continue;
				}
			}
			// biome à la hauteur du sol (sous une montagne, le biome au niveau de la mer peut être une grotte)
			int y = floor(ctx, cx, cz);
			if (!ctx.validBiome().test(biomes.getNoiseBiome(QuartPos.fromBlock(cx), QuartPos.fromBlock(y), QuartPos.fromBlock(cz)))) {
				continue;
			}
			Site s = switch (kind) {
				case PIRATE_CAMP -> camp(ctx, cx, cz);
				case SHIPWRECK -> wreck(ctx, cx, cz);
				case MARINE_OUTPOST -> flatLand(ctx, cx, cz, 14, 5, 0);
				case TREASURE_CAVE -> cave(ctx, cx, cz);
				case RUINS -> flatLand(ctx, cx, cz, 13, 6, desert(ctx, cx, cz) ? 1 : 0);
				case BOUNTY_DEN -> flatLand(ctx, cx, cz, 12, 5, 0);
			};
			// le jeu revérifie le biome à l'origine exacte : on ne garde que ce qu'il acceptera
			if (s != null && ctx.validBiome().test(biomes.getNoiseBiome(QuartPos.fromBlock(s.origin().getX()),
					QuartPos.fromBlock(s.origin().getY()), QuartPos.fromBlock(s.origin().getZ())))) {
				site = s;
				break;
			}
			if (++tries >= MAX_TERRAIN_TRIES) {
				break;
			}
		}
		if (site == null) {
			return Optional.empty();
		}
		ChunkGenerator gen = ctx.chunkGenerator();
		if (minepiece.noah.world.arlong.ArlongPark.near(ctx.seed(), start, 10, gen, ctx.biomeSource(), ctx.randomState(), ctx.heightAccessor())
				|| minepiece.noah.world.loguetown.Loguetown.near(ctx.seed(), start, 12, gen, ctx.biomeSource(), ctx.randomState(), ctx.heightAccessor())) {
			return Optional.empty();
		}
		long seed = ctx.random().nextLong();
		Site s = site;
		return Optional.of(new GenerationStub(s.origin(), b -> b.addPiece(new AnnexePiece(kind, s.origin(), s.rotation(), s.variant(), seed))));
	}

	// ------------------------------------------------------------------ relief

	/** Hauteur du sol (premier bloc libre au-dessus du dernier solide, l'eau ne compte pas). */
	private static int floor(GenerationContext ctx, int x, int z) {
		return height(ctx, x, z, Heightmap.Types.OCEAN_FLOOR_WG);
	}

	/** Hauteur de la surface (l'eau compte). */
	private static int surface(GenerationContext ctx, int x, int z) {
		return height(ctx, x, z, Heightmap.Types.WORLD_SURFACE_WG);
	}

	/**
	 * Hauteurs déjà calculées sur ce fil de génération : une case essaie jusqu'à six structures de suite aux mêmes points.
	 * Vidé quand le monde change (RandomState différent).
	 */
	private static final class HeightCache extends java.util.LinkedHashMap<Long, Integer> {
		java.lang.ref.WeakReference<Object> owner = new java.lang.ref.WeakReference<>(null);

		HeightCache() {
			super(256, 0.75F, true);
		}

		@Override
		protected boolean removeEldestEntry(java.util.Map.Entry<Long, Integer> eldest) {
			return size() > 1024;
		}
	}

	private static final ThreadLocal<HeightCache> HEIGHTS = ThreadLocal.withInitial(HeightCache::new);

	private static int height(GenerationContext ctx, int x, int z, Heightmap.Types type) {
		HeightCache cache = HEIGHTS.get();
		if (cache.owner.get() != ctx.randomState()) {
			cache.clear();
			cache.owner = new java.lang.ref.WeakReference<>(ctx.randomState());
		}
		long key = ((long) x << 33) ^ ((z & 0xFFFFFFFFL) << 1) ^ (type == Heightmap.Types.OCEAN_FLOOR_WG ? 0 : 1);
		Integer h = cache.get(key);
		if (h == null) {
			h = ctx.chunkGenerator().getBaseHeight(x, z, type, ctx.heightAccessor(), ctx.randomState());
			cache.put(key, h);
		}
		return h;
	}

	private static boolean desert(GenerationContext ctx, int x, int z) {
		int y = ctx.chunkGenerator().getSeaLevel();
		return ctx.biomeSource().createUncachedResolver(ctx.randomState()).getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z))
				.is(Biomes.DESERT);
	}

	/** Terrain sec et assez plat sur une grille 3 x 3 de demi-largeur r : niveau = médiane, rotation au hasard. */
	private static Site flatLand(GenerationContext ctx, int cx, int cz, int r, int tolerance, int variant) {
		int sea = ctx.chunkGenerator().getSeaLevel();
		int[] h = new int[9];
		int n = 0;
		for (int i = -1; i <= 1; i++) {
			for (int j = -1; j <= 1; j++) {
				int x = cx + i * r, z = cz + j * r;
				int f = floor(ctx, x, z);
				if (f <= sea || surface(ctx, x, z) != f) {
					return null;   // eau ou trop bas
				}
				h[n++] = f;
			}
		}
		Arrays.sort(h);
		if (h[8] - h[0] > tolerance) {
			return null;
		}
		return new Site(new BlockPos(cx, h[4], cz), Rotation.getRandom(ctx.random()), variant);
	}

	/** Camp de pirates : centre sur la plage, au moins 5 points sur 9 émergés ; l'entrée (+x) regarde la mer. */
	private static Site camp(GenerationContext ctx, int cx, int cz) {
		int sea = ctx.chunkGenerator().getSeaLevel();
		int c = floor(ctx, cx, cz);
		if (c < sea || c > sea + 5) {
			return null;
		}
		int land = 0, lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
		for (int i = -1; i <= 1; i++) {
			for (int j = -1; j <= 1; j++) {
				int f = floor(ctx, cx + i * 11, cz + j * 11);
				if (f >= sea) {
					land++;
					lo = Math.min(lo, f);
					hi = Math.max(hi, f);
				} else if (f < sea - 4) {
					return null;   // pas de falaise sous-marine
				}
			}
		}
		if (land < 5 || hi - lo > 6) {
			return null;
		}
		Rotation rot = towardsLowest(ctx, cx, cz, 18);
		return new Site(new BlockPos(cx, Math.max(sea + 1, c), cz), rot, 0);
	}

	/** Rotation qui fait pointer +x local vers le terrain le plus bas (la mer). */
	private static Rotation towardsLowest(GenerationContext ctx, int cx, int cz, int d) {
		Rotation best = Rotation.NONE;
		int lowest = Integer.MAX_VALUE;
		for (Rotation r : Rotation.values()) {
			int[] w = AnnexePiece.toWorld(d, 0, r);
			int f = floor(ctx, cx + w[0], cz + w[1]);
			if (f < lowest) {
				lowest = f;
				best = r;
			}
		}
		return best;
	}

	/** Épave : eau peu profonde ou plage, fond régulier sous la coque ; variante = profondeur de l'eau au centre. */
	private static Site wreck(GenerationContext ctx, int cx, int cz) {
		int sea = ctx.chunkGenerator().getSeaLevel();
		int c = floor(ctx, cx, cz);
		if (c < sea - 7 || c > sea + 1) {
			return null;
		}
		Rotation rot = Rotation.getRandom(ctx.random());
		int[][] pts = {{-14, 0}, {14, 0}, {0, -6}, {0, 6}, {-8, 5}, {8, -5}};
		for (int[] p : pts) {
			int[] w = AnnexePiece.toWorld(p[0], p[1], rot);
			int f = floor(ctx, cx + w[0], cz + w[1]);
			if (f < sea - 11 || f > sea + 4 || Math.abs(f - c) > 6) {
				return null;
			}
		}
		return new Site(new BlockPos(cx, c, cz), rot, Math.max(-4, Math.min(10, sea - c)));
	}

	/**
	 * Grotte : entrée au sol, à sec ; la salle (vers +x local, 16 à 28 blocs) doit rester sous le terrain. Rotation : celle
	 * où le terrain au-dessus de la salle est le plus haut (le tunnel s'enfonce dans la colline).
	 */
	private static Site cave(GenerationContext ctx, int cx, int cz) {
		int sea = ctx.chunkGenerator().getSeaLevel();
		int c = floor(ctx, cx, cz);
		if (c < sea + 3 || surface(ctx, cx, cz) != c) {
			return null;
		}
		for (int[] p : new int[][] {{3, 0}, {-3, 0}, {0, 3}, {0, -3}}) {
			if (Math.abs(floor(ctx, cx + p[0], cz + p[1]) - c) > 4) {
				return null;
			}
		}
		Rotation best = null;
		int bestCover = Integer.MIN_VALUE;
		for (Rotation r : Rotation.values()) {
			int cover = Integer.MAX_VALUE;
			for (int[] p : new int[][] {{17, -7}, {17, 7}, {22, 0}, {28, -7}, {28, 7}}) {
				int[] w = AnnexePiece.toWorld(p[0], p[1], r);
				int f = floor(ctx, cx + w[0], cz + w[1]);
				if (surface(ctx, cx + w[0], cz + w[1]) != f) {
					cover = Integer.MIN_VALUE;   // de l'eau au-dessus de la salle
					break;
				}
				cover = Math.min(cover, f);
			}
			if (cover > bestCover) {
				bestCover = cover;
				best = r;
			}
		}
		// une vraie colline : le terrain au-dessus de la salle dépasse l'entrée d'au moins 3 blocs
		if (best == null || bestCover < c + 3) {
			return null;
		}
		return new Site(new BlockPos(cx, c, cz), best, 0);
	}
}
