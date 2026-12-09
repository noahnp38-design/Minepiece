package minepiece.noah.dial;

import com.mojang.serialization.MapCodec;
import minepiece.noah.MinePiece;
import minepiece.noah.world.SkyIslandConfig;
import minepiece.noah.world.SkyIslandData;
import minepiece.noah.world.SkyIslands;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * Où trouver les Dials : surtout dans le ciel.
 *  - Sanctuaires célestes : petites ruines de pierre blanche posées sur les îles volantes (Skypiea), avec un coffre
 *    (loot_table/chests/dial/sanctuaire_celeste) : toujours un Dial, tiré selon sa rareté (communs : Breath, Lamp,
 *    Tone ; peu communs : Flame, Flash, Heat, Vision ; rares : Impact, Axe, Milky ; épique : Jet ; légendaire :
 *    Reject). Un sanctuaire par ~28 chunks d'île (réglage shrineRarity) ; seulement dans les NOUVEAUX chunks ;
 *  - butin rare : un monstre tué par un joueur dans le ciel (Y ≥ 95 ou au-dessus d'une île) lâche un Dial 1 fois sur 40 ;
 *  - tests : /dial donner (opérateurs) et l'onglet créatif.
 * Pas de dimension de Skypiea complète (pas sans l'accord du joueur) : on se sert des îles volantes existantes.
 */
public final class DialLoot {
	private DialLoot() {}

	public static final ResourceKey<LootTable> SHRINE = ResourceKey.create(Registries.LOOT_TABLE, MinePiece.id("chests/dial/sanctuaire_celeste"));
	public static final ResourceKey<PlacedFeature> SHRINE_FEATURE = ResourceKey.create(Registries.PLACED_FEATURE, MinePiece.id("dial_shrine"));

	public static void init() {
		Registry.register(BuiltInRegistries.FEATURE_TYPE, MinePiece.id("dial_shrine"), ShrineFeature.CODEC);
		// même étape que l'île (TOP_LAYER_MODIFICATION), ajoutée après elle : l'île est déjà posée dans ce chunk
		BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(), GenerationStep.Decoration.TOP_LAYER_MODIFICATION, SHRINE_FEATURE);

		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (!(entity instanceof Mob mob) || !(mob instanceof Enemy) || !(source.getEntity() instanceof ServerPlayer killer)
					|| !(entity.level() instanceof ServerLevel level)) {
				return;
			}
			if (level.getRandom().nextInt(40) != 0 || !DialCombat.inSky(level, entity.blockPosition())) {
				return;
			}
			ItemStack dial = DialItems.stack(randomByRarity(level.getRandom()));
			entity.spawnAtLocation(level, dial);
		});
	}

	/** Un Dial tiré selon sa rareté (mêmes poids que le coffre du sanctuaire). */
	public static DialType randomByRarity(RandomSource r) {
		int total = 0;
		for (DialType t : DialType.values()) {
			total += weight(t.tier);
		}
		int k = r.nextInt(total);
		for (DialType t : DialType.values()) {
			k -= weight(t.tier);
			if (k < 0) {
				return t;
			}
		}
		return DialType.BREATH;
	}

	public static int weight(DialType.Tier tier) {
		return switch (tier) {
			case COMMON -> 30;
			case UNCOMMON -> 14;
			case RARE -> 6;
			case EPIC -> 2;
			case LEGENDARY -> 1;
		};
	}

	// ------------------------------------------------------------------ sanctuaire céleste

	/** Élément de génération minepiece:dial_shrine (un chunk à la fois, jamais hors du chunk). */
	public record ShrineFeature() implements Feature {
		public static final MapCodec<ShrineFeature> CODEC = MapCodec.unit(new ShrineFeature());

		@Override
		public MapCodec<ShrineFeature> codec() {
			return CODEC;
		}

		@Override
		public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
			if (!SkyIslandConfig.get().enabled) {
				return false;
			}
			ServerLevel server = level.getLevel();
			if (server.dimension() != Level.OVERWORLD) {
				return false;
			}
			int x0 = (origin.getX() >> 4) << 4;
			int z0 = (origin.getZ() >> 4) << 4;
			long h = level.getSeed() ^ (x0 * 341873128712L) ^ (z0 * 132897987541L) ^ 0x5DEECE66DL;
			RandomSource r = RandomSource.create(h);
			if (r.nextInt(Math.max(1, DialConfig.get().shrineRarity)) != 0) {
				return false;
			}
			SkyIslandData data = SkyIslandData.get();
			if (data == null) {
				return false;
			}
			SkyIslands.Island island = SkyIslands.islandAt(level.getSeed(), x0, z0, generator, level, server.getChunkSource().randomState());
			if (island == null) {
				return false;
			}
			int top = Math.min(level.getMaxY() - 6, island.baseY() + data.yMin + data.height);
			int bottom = island.baseY() + data.yMin;
			int cx = x0 + 5 + r.nextInt(6), cz = z0 + 5 + r.nextInt(6);
			BlockPos ground = findGround(level, cx, cz, top, bottom);
			if (ground == null) {
				return false;
			}
			build(level, ground, r);
			return true;
		}
	}

	/** Sol de l'île sous les arbres : un bloc solide (pas une feuille ni un tronc) avec 4 blocs libres au-dessus. */
	private static BlockPos findGround(WorldGenLevel level, int x, int z, int top, int bottom) {
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int y = top; y > bottom; y--) {
			BlockState s = level.getBlockState(m.set(x, y, z));
			if (s.isAir() || s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS) || !s.getFluidState().isEmpty() || s.canBeReplaced()) {
				continue;
			}
			if (!s.isFaceSturdy(level, m, Direction.UP)) {
				continue;
			}
			boolean free = true;
			for (int k = 1; k <= 4 && free; k++) {
				BlockState above = level.getBlockState(new BlockPos(x, y + k, z));
				free = above.isAir() || above.canBeReplaced() && above.getFluidState().isEmpty();
			}
			if (free) {
				return new BlockPos(x, y, z);
			}
		}
		return null;
	}

	/**
	 * Ruine céleste (5 x 5) : dalle de calcite et de quartz fissuré, quatre colonnes de quartz brisées à des hauteurs
	 * différentes, coquillages (blocs d'os polis), et au centre un coffre sur un petit autel.
	 */
	public static void build(WorldGenLevel level, BlockPos ground, RandomSource r) {
		BlockState floor = Blocks.CALCITE.defaultBlockState();
		BlockState floor2 = Blocks.SMOOTH_QUARTZ.defaultBlockState();
		BlockState pillar = Blocks.QUARTZ_PILLAR.defaultBlockState();
		for (int dx = -2; dx <= 2; dx++) {
			for (int dz = -2; dz <= 2; dz++) {
				BlockPos p = ground.offset(dx, 0, dz);
				if (Math.abs(dx) == 2 && Math.abs(dz) == 2 || r.nextInt(7) != 0) {
					level.setBlock(p, (dx + dz & 1) == 0 ? floor : floor2, Block.UPDATE_CLIENTS);
				}
				for (int k = 1; k <= 4; k++) {
					BlockPos up = p.above(k);
					if (!level.getBlockState(up).isAir() && level.getBlockState(up).canBeReplaced()) {
						level.setBlock(up, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
					}
				}
			}
		}
		int[][] corners = {{-2, -2}, {2, -2}, {-2, 2}, {2, 2}};
		for (int[] c : corners) {
			int hgt = 1 + r.nextInt(3);
			for (int k = 1; k <= hgt; k++) {
				level.setBlock(ground.offset(c[0], k, c[1]), pillar, Block.UPDATE_CLIENTS);
			}
			if (hgt == 3) {
				level.setBlock(ground.offset(c[0], 4, c[1]), Blocks.QUARTZ_SLAB.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}
		// coquillages tombés des colonnes
		for (int i = 0; i < 2; i++) {
			BlockPos p = ground.offset(r.nextInt(5) - 2, 1, r.nextInt(5) - 2);
			if (level.getBlockState(p).isAir() && !(p.getX() == ground.getX() && p.getZ() == ground.getZ())) {
				level.setBlock(p, Blocks.BONE_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}
		level.setBlock(ground, Blocks.CHISELED_QUARTZ_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
		BlockPos chest = ground.above();
		level.setBlock(chest, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.Plane.HORIZONTAL.getRandomDirection(r)),
				Block.UPDATE_CLIENTS);
		RandomizableContainer.setBlockEntityLootTable(level, r, chest, SHRINE);
	}
}
