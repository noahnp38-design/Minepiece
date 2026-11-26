package minepiece.noah.ability.mera;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import minepiece.noah.ability.zushi.ZushiFx;
import minepiece.noah.ability.zushi.ZushiTerrain;
import minepiece.noah.world.shells.ShellsTownProtection;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Terrain et feu du Mera Mera no Mi (serveur) : cratères étalés sur plusieurs ticks (pas de pic de lag), débris projetés
 * (vraies textures de blocs), incendies temporaires autour des impacts. Respecte : destroyBlocks, dureté maximale, blocs
 * à contenu, liquides, blocs indestructibles, bordure du monde, protection du spawn, droits du lanceur (mods de
 * protection compris, ZushiTerrain.allowed) et îles protégées (Shells Town). Aucun chunk n'est chargé.
 * Les effets visuels n'en dépendent pas : explosion complète même avec destroyBlocks = false.
 */
final class MeraTerrain {
	private static final List<Crater> JOBS = new ArrayList<>();
	private static final int MAX_DEBRIS = 30;

	private MeraTerrain() {}

	private static final class Crater {
		final ServerLevel level;
		final Vec3 c;
		final ServerPlayer owner;
		final List<BlockPos> targets = new ArrayList<>();
		int index;
		int removed;
		int debris;

		Crater(ServerLevel level, Vec3 c, ServerPlayer owner) {
			this.level = level;
			this.c = c;
			this.owner = owner;
		}
	}

	static boolean breakable(ServerLevel level, BlockPos pos, BlockState st, ServerPlayer owner) {
		MeraConfig cfg = MeraConfig.get();
		if (st.isAir() || !st.getFluidState().isEmpty() || st.is(BlockTags.FIRE)) {
			return false;
		}
		if (!cfg.destroyBlockEntities && st.hasBlockEntity()) {
			return false;
		}
		float h = st.getDestroySpeed(level, pos);
		if (h < 0.0F || h > cfg.maxBlockHardness || st.is(BlockTags.WITHER_IMMUNE)) {
			return false;
		}
		if (ShellsTownProtection.isProtected(level, pos)) {
			return false;
		}
		return ZushiTerrain.allowed(level, pos, owner);
	}

	/** Programme un cratère (demi-sphère aplatie, bord irrégulier) de rayon r centré sur c. */
	static void crater(ServerLevel level, Vec3 c, double r, ServerPlayer owner) {
		MeraConfig cfg = MeraConfig.get();
		if (!cfg.destroyBlocks || r < 1.0 || cfg.maxBlocksPerExplosion <= 0) {
			return;
		}
		Crater job = new Crater(level, c, owner);
		int ri = (int) Math.ceil(r);
		BlockPos center = BlockPos.containing(c);
		RandomSource rnd = level.getRandom();
		List<long[]> list = new ArrayList<>();
		for (int x = -ri; x <= ri; x++) {
			for (int y = -ri; y <= ri; y++) {
				for (int z = -ri; z <= ri; z++) {
					// plus profond au centre, plus large que haut (impact de soleil : cuvette)
					double d2 = x * x + z * z + (y > 0 ? y * y * 0.8 : y * y * 1.9);
					double edge = r * (0.82 + 0.18 * rnd.nextDouble());
					if (d2 <= edge * edge) {
						list.add(new long[] {(long) (d2 * 100), x, y, z});
					}
				}
			}
		}
		list.sort((a, b) -> Long.compare(a[0], b[0]));
		for (long[] o : list) {
			job.targets.add(center.offset((int) o[1], (int) o[2], (int) o[3]));
		}
		JOBS.add(job);
	}

	/** Pose des flammes au sol autour de c (sur le terrain intact), pour un incendie temporaire. */
	static void ignite(ServerLevel level, Vec3 c, double radius, int tries, ServerPlayer owner) {
		if (!MeraConfig.get().setFires) {
			return;
		}
		RandomSource r = level.getRandom();
		for (int i = 0; i < tries; i++) {
			double a = r.nextDouble() * Math.PI * 2, d = radius * Math.sqrt(r.nextDouble());
			BlockPos p = BlockPos.containing(c.x + Math.cos(a) * d, c.y + 2, c.z + Math.sin(a) * d);
			for (int k = 0; k < 6; k++, p = p.below()) {
				if (!level.isLoaded(p)) {
					break;
				}
				BlockState st = level.getBlockState(p);
				BlockState below = level.getBlockState(p.below());
				if (st.isAir() && below.isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP)) {
					if (!ShellsTownProtection.isProtected(level, p) && ZushiTerrain.allowed(level, p, owner)) {
						level.setBlock(p, BaseFireBlock.getState(level, p), Block.UPDATE_ALL);
					}
					break;
				}
			}
		}
	}

	static void tick() {
		MeraConfig cfg = MeraConfig.get();
		for (Iterator<Crater> it = JOBS.iterator(); it.hasNext();) {
			Crater j = it.next();
			RandomSource rnd = j.level.getRandom();
			int done = 0, scanned = 0;
			while (j.index < j.targets.size() && done < cfg.blocksPerTick && scanned < cfg.blocksPerTick * 6
					&& j.removed < cfg.maxBlocksPerExplosion) {
				BlockPos pos = j.targets.get(j.index++);
				scanned++;
				if (!j.level.isLoaded(pos)) {
					continue;
				}
				BlockState st = j.level.getBlockState(pos);
				if (!breakable(j.level, pos, st, j.owner)) {
					continue;
				}
				if (j.debris < MAX_DEBRIS && rnd.nextInt(6) == 0) {
					Vec3 from = Vec3.atCenterOf(pos);
					Vec3 out = from.subtract(j.c);
					out = out.lengthSqr() < 1.0E-4 ? new Vec3(0, 1, 0) : out.normalize();
					ZushiFx.throwBlock(j.level, st, from, out.scale(0.45 + rnd.nextDouble() * 0.6).add(0, 0.55 + rnd.nextDouble() * 0.6, 0),
							0.55 + rnd.nextDouble() * 0.35);
					j.debris++;
				}
				// blocs vitrifiés / calcinés au fond du cratère, sinon pulvérisés
				j.level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
				j.removed++;
				done++;
			}
			if (j.index >= j.targets.size() || j.removed >= cfg.maxBlocksPerExplosion) {
				scorch(j);
				it.remove();
			}
		}
	}

	/** Fond du cratère noirci (magma / pierre noire) et quelques flammes sur le bord : terrain frappé par un soleil. */
	private static void scorch(Crater j) {
		if (j.removed < 8) {
			return;
		}
		RandomSource r = j.level.getRandom();
		double radius = Math.sqrt(j.removed / 2.0) * 0.9;
		for (int i = 0; i < Math.min(80, j.removed / 6); i++) {
			double a = r.nextDouble() * Math.PI * 2, d = radius * Math.sqrt(r.nextDouble());
			BlockPos p = BlockPos.containing(j.c.x + Math.cos(a) * d, j.c.y + 1, j.c.z + Math.sin(a) * d);
			for (int k = 0; k < radius + 4; k++, p = p.below()) {
				if (!j.level.isLoaded(p)) {
					break;
				}
				BlockState st = j.level.getBlockState(p);
				if (!st.isAir()) {
					if (breakable(j.level, p, st, j.owner) && st.isSolid()) {
						j.level.setBlock(p, r.nextInt(4) == 0 ? Blocks.MAGMA_BLOCK.defaultBlockState() : Blocks.BLACKSTONE.defaultBlockState(),
								Block.UPDATE_ALL);
					}
					break;
				}
			}
		}
		ignite(j.level, j.c, radius * 1.4, (int) (radius * 6), j.owner);
	}

	static void cleanupAll() {
		JOBS.clear();
	}
}
