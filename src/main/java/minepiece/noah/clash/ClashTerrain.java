package minepiece.noah.clash;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import minepiece.noah.MinePiece;
import minepiece.noah.ability.zushi.ZushiFx;
import minepiece.noah.ability.zushi.ZushiTerrain;
import minepiece.noah.world.shells.ShellsTownProtection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Destruction du terrain par les explosions de clash, configurable (ClashConfig) : on/off, mode purement visuel,
 * rayon max, nombre max de blocs, dureté max. Toujours respectés : blocs indestructibles (dureté -1, tag
 * minepiece:clash_indestructible, blocs immunisés au Wither), blocs avec contenu (coffres...), liquides, bordure du
 * monde, protection du spawn et droits de construction des lanceurs (ZushiTerrain.allowed), îles de progression
 * protégées (Shells Town) et rayon protégé autour du spawn. Ne charge AUCUN chunk (zones non chargées ignorées) et
 * étale le travail sur plusieurs ticks (blocsPerTick) : pas de pic de lag.
 */
public final class ClashTerrain {
	public static final TagKey<Block> INDESTRUCTIBLE = TagKey.create(Registries.BLOCK, MinePiece.id("clash_indestructible"));
	private static final List<Job> JOBS = new ArrayList<>();
	private static final int MAX_DEBRIS = 28;

	private ClashTerrain() {}

	private static final class Job {
		final ServerLevel level;
		final Vec3 c;
		final List<BlockPos> targets;
		final ServerPlayer a;
		final ServerPlayer b;
		int index;
		int removed;
		int debris;

		Job(ServerLevel level, Vec3 c, List<BlockPos> targets, ServerPlayer a, ServerPlayer b) {
			this.level = level;
			this.c = c;
			this.targets = targets;
			this.a = a;
			this.b = b;
		}
	}

	/** Programme la destruction d'une sphère de rayon "radius" (plafonné par la config) autour de c. */
	public static void blast(ServerLevel level, Vec3 c, double radius, ServerPlayer a, ServerPlayer b) {
		ClashConfig cfg = ClashConfig.get();
		double r = Math.min(radius, cfg.maxDestructionRadius);
		if (!cfg.destroyTerrain || r < 1.0 || cfg.maxBlocks <= 0) {
			return;
		}
		int ri = (int) Math.ceil(r);
		List<long[]> offs = new ArrayList<>();
		BlockPos center = BlockPos.containing(c);
		RandomSource rnd = level.getRandom();
		for (int x = -ri; x <= ri; x++) {
			for (int y = -ri; y <= ri; y++) {
				for (int z = -ri; z <= ri; z++) {
					// bord irrégulier (pas une boule parfaite)
					double d2 = x * x + y * y * 1.25 + z * z;
					double edge = r * (0.85 + 0.15 * rnd.nextDouble());
					if (d2 <= edge * edge) {
						offs.add(new long[] {(long) (d2 * 1000), x, y, z});
					}
				}
			}
		}
		offs.sort((p, q) -> Long.compare(p[0], q[0]));
		List<BlockPos> targets = new ArrayList<>(Math.min(offs.size(), cfg.maxBlocks * 3));
		for (long[] o : offs) {
			targets.add(center.offset((int) o[1], (int) o[2], (int) o[3]));
		}
		JOBS.add(new Job(level, c, targets, a, b));
	}

	public static boolean breakable(ServerLevel level, BlockPos pos, BlockState st, ServerPlayer a, ServerPlayer b) {
		ClashConfig cfg = ClashConfig.get();
		if (st.isAir() || !st.getFluidState().isEmpty() || st.hasBlockEntity()) {
			return false;
		}
		float hardness = st.getDestroySpeed(level, pos);
		if (hardness < 0.0F || hardness > cfg.maxBlockHardness) {
			return false;
		}
		if (st.is(INDESTRUCTIBLE) || st.is(BlockTags.WITHER_IMMUNE) || st.is(Blocks.BEDROCK)) {
			return false;
		}
		if (ShellsTownProtection.isProtected(level, pos)) {
			return false;   // île de progression : jamais abîmée
		}
		if (cfg.protectedSpawnRadius > 0) {
			BlockPos spawn = level.getRespawnData().pos();
			if (spawn.distSqr(pos) < (double) cfg.protectedSpawnRadius * cfg.protectedSpawnRadius) {
				return false;
			}
		}
		return ZushiTerrain.allowed(level, pos, a) && ZushiTerrain.allowed(level, pos, b);
	}

	static boolean busy() {
		return !JOBS.isEmpty();
	}

	static void tick() {
		ClashConfig cfg = ClashConfig.get();
		for (Iterator<Job> it = JOBS.iterator(); it.hasNext();) {
			Job j = it.next();
			int done = 0, scanned = 0;
			RandomSource rnd = j.level.getRandom();
			while (j.index < j.targets.size() && done < cfg.blocksPerTick && scanned < cfg.blocksPerTick * 6 && j.removed < cfg.maxBlocks) {
				BlockPos pos = j.targets.get(j.index++);
				scanned++;
				if (!j.level.isLoaded(pos)) {
					continue;   // jamais de chargement de chunk
				}
				BlockState st = j.level.getBlockState(pos);
				if (!breakable(j.level, pos, st, j.a, j.b)) {
					continue;
				}
				if (j.debris < MAX_DEBRIS && rnd.nextInt(8) == 0) {
					Vec3 from = Vec3.atCenterOf(pos);
					Vec3 out = from.subtract(j.c);
					out = out.lengthSqr() < 1.0E-4 ? new Vec3(0, 1, 0) : out.normalize();
					ZushiFx.throwBlock(j.level, st, from, out.scale(0.5 + rnd.nextDouble() * 0.6).add(0, 0.5 + rnd.nextDouble() * 0.5, 0),
							0.6 + rnd.nextDouble() * 0.3);
					j.debris++;
				}
				if (!cfg.visualOnlyDestruction) {
					j.level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
				}
				j.removed++;
				done++;
			}
			if (j.index >= j.targets.size() || j.removed >= cfg.maxBlocks) {
				it.remove();
			}
		}
	}

	static void cleanupAll() {
		JOBS.clear();
	}
}
