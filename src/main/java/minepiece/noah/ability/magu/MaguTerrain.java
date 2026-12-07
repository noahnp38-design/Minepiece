package minepiece.noah.ability.magu;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import minepiece.noah.ability.zushi.ZushiFx;
import minepiece.noah.ability.zushi.ZushiTerrain;
import minepiece.noah.world.shells.ShellsTownProtection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Destruction du terrain par le magma (serveur, donc vue par tous) : chaque impact creuse une cavité ORIENTÉE dans le
 * sens du coup (un poing qui frappe un mur s'y enfonce, un météore creuse une cuvette dans le sol), au bord déchiqueté
 * (lobes angulaires + bruit, jamais une demi-boule de TNT). Creusée du centre vers le bord sur quelques ticks (budget de
 * blocs par tick commun à tous les impacts : pas de pic de lag), avec des blocs arrachés projetés (copies visuelles qui
 * disparaissent à l'atterrissage, aucun objet lâché). Une fois creusée, la paroi est calcinée (magma, basalte, pierre
 * noire, un peu d'obsidienne) et les grands cratères du Ryusei Kazan reçoivent un bourrelet de débris.
 * Jamais : roche-mère et blocs plus durs que terrainMaxHardness, blocs à inventaire, liquides, blocs immunisés contre le
 * Wither ; jamais dans les zones protégées (village de départ, Shells Town, protection du spawn, bordure du monde, droits
 * du lanceur et mods de protection : ZushiTerrain.allowed), ni en mode aventure. Aucune vraie lave, aucun feu posé.
 * Tout dépend de MaguConfig.terrainDamage : désactivé, les effets visuels et les dégâts restent identiques.
 */
final class MaguTerrain {
	private static final List<Job> JOBS = new ArrayList<>();

	private MaguTerrain() {}

	/** Forme d'une cavité : rayon latéral, profondeur dans le sens du coup, recul (côté lanceur / au-dessus du sol). */
	record Shape(double radius, double depth, double back, boolean rim, int debris) {}

	private static final class Job {
		final ServerLevel level;
		final ServerPlayer owner;
		final Vec3 c;
		final Vec3 dir;
		final Shape shape;
		final List<BlockPos> targets = new ArrayList<>();
		final Set<Long> removed = new HashSet<>();
		final List<BlockState> ejecta = new ArrayList<>();
		final Consumer<Vec3> after;
		final double[] lobes = new double[3];
		int index;
		int debris;

		Job(ServerLevel level, ServerPlayer owner, Vec3 c, Vec3 dir, Shape shape, Consumer<Vec3> after) {
			this.level = level;
			this.owner = owner;
			this.c = c;
			this.dir = dir;
			this.shape = shape;
			this.after = after;
		}
	}

	static void cleanupAll() {
		JOBS.clear();
	}

	static boolean busy() {
		return !JOBS.isEmpty();
	}

	/** Le lanceur a-t-il le droit de casser ce bloc, et le bloc peut-il l'être ? */
	static boolean breakable(ServerLevel level, BlockPos pos, BlockState st, ServerPlayer owner) {
		if (st.isAir() || !st.getFluidState().isEmpty() || st.hasBlockEntity() || st.is(BlockTags.FIRE)) {
			return false;
		}
		float h = st.getDestroySpeed(level, pos);
		if (h < 0.0F || h > MaguConfig.get().terrainMaxHardness || st.is(BlockTags.WITHER_IMMUNE)) {
			return false;
		}
		if (ShellsTownProtection.isProtected(level, pos)) {
			return false;
		}
		return ZushiTerrain.allowed(level, pos, owner);
	}

	/**
	 * Programme une cavité centrée sur at, creusée dans la direction dir. after reçoit le fond de la cavité (là où poser
	 * la lave visuelle) une fois le creusement fini ; il est appelé tout de suite avec at si rien n'est creusé.
	 */
	static void blast(ServerLevel level, Vec3 at, Vec3 dir, Shape shape, ServerPlayer owner, Consumer<Vec3> after) {
		MaguConfig cfg = MaguConfig.get();
		if (!cfg.terrainDamage || shape.radius() < 0.8 || cfg.terrainMaxBlocksPerImpact <= 0
				|| (owner != null && !owner.mayBuild()) || !level.hasChunkAt(BlockPos.containing(at))) {
			if (after != null) {
				after.accept(at);
			}
			return;
		}
		Vec3 d = dir.lengthSqr() < 1.0E-6 ? new Vec3(0, -1, 0) : dir.normalize();
		Job job = new Job(level, owner, at, d, shape, after);
		RandomSource rnd = level.getRandom();
		for (int i = 0; i < job.lobes.length; i++) {
			job.lobes[i] = rnd.nextDouble() * Math.PI * 2;
		}
		// base orthonormée autour de dir (pour l'angle des lobes du bord)
		Vec3 u = Math.abs(d.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
		u = u.subtract(d.scale(u.dot(d))).normalize();
		Vec3 w = d.cross(u);
		double reach = Math.max(shape.radius() * 1.15, Math.max(shape.depth(), shape.back())) + 1;
		int ri = Mth.ceil(reach);
		BlockPos center = BlockPos.containing(at);
		List<double[]> list = new ArrayList<>();
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int x = -ri; x <= ri; x++) {
			for (int y = -ri; y <= ri; y++) {
				for (int z = -ri; z <= ri; z++) {
					m.set(center.getX() + x, center.getY() + y, center.getZ() + z);
					Vec3 v = new Vec3(m.getX() + 0.5 - at.x, m.getY() + 0.5 - at.y, m.getZ() + 0.5 - at.z);
					double along = v.dot(d);
					Vec3 perpV = v.subtract(d.scale(along));
					double perp = perpV.length();
					double a = Math.atan2(perpV.dot(w), perpV.dot(u));
					double edge = 0.86 + 0.08 * Math.sin(3 * a + job.lobes[0]) + 0.06 * Math.sin(5 * a + job.lobes[1])
							+ 0.04 * Math.sin(9 * a + job.lobes[2]) + 0.05 * (rnd.nextDouble() - 0.5);
					double lr = shape.radius() * edge;
					double ll = along >= 0 ? shape.depth() * (0.9 + 0.2 * rnd.nextDouble()) : shape.back();
					double k = (perp * perp) / (lr * lr) + (along * along) / (ll * ll);
					if (k <= 1.0) {
						list.add(new double[] {v.lengthSqr(), m.getX(), m.getY(), m.getZ()});
					}
				}
			}
		}
		list.sort((p, q) -> Double.compare(p[0], q[0]));
		for (double[] o : list) {
			job.targets.add(new BlockPos((int) o[1], (int) o[2], (int) o[3]));
		}
		JOBS.add(job);
	}

	/** Tick serveur : creuse les cavités en attente, du centre vers le bord, dans la limite du budget par tick. */
	static void tick() {
		MaguConfig cfg = MaguConfig.get();
		int budget = cfg.terrainBlocksPerTick;
		for (Iterator<Job> it = JOBS.iterator(); it.hasNext() && budget > 0;) {
			Job j = it.next();
			RandomSource rnd = j.level.getRandom();
			int scanned = 0;
			while (j.index < j.targets.size() && budget > 0 && scanned < cfg.terrainBlocksPerTick * 6
					&& j.removed.size() < cfg.terrainMaxBlocksPerImpact) {
				BlockPos pos = j.targets.get(j.index++);
				scanned++;
				if (!j.level.isLoaded(pos)) {
					continue;
				}
				BlockState st = j.level.getBlockState(pos);
				if (!breakable(j.level, pos, st, j.owner)) {
					continue;
				}
				dig(j, pos, st, rnd);
				budget--;
			}
			if (j.index >= j.targets.size() || j.removed.size() >= cfg.terrainMaxBlocksPerImpact) {
				finish(j);
				it.remove();
			}
		}
	}

	private static void dig(Job j, BlockPos pos, BlockState st, RandomSource rnd) {
		Vec3 from = Vec3.atCenterOf(pos);
		if (j.debris < j.shape.debris() && st.isSolid() && rnd.nextInt(5) == 0) {
			// bloc arraché projeté hors de la cavité (vers le lanceur / vers le ciel), parfois un bloc de magma rougeoyant
			Vec3 out = from.subtract(j.c);
			out = out.lengthSqr() < 1.0E-4 ? j.dir.scale(-1) : out.normalize();
			Vec3 v = out.scale(0.25 + rnd.nextDouble() * 0.35).add(j.dir.scale(-(0.35 + rnd.nextDouble() * 0.4)))
					.add(0, 0.45 + rnd.nextDouble() * 0.55, 0);
			BlockState shown = rnd.nextInt(4) == 0 ? Blocks.MAGMA_BLOCK.defaultBlockState() : st;
			ZushiFx.throwStone(j.level, shown, null, from, v, 0.45 + rnd.nextDouble() * 0.4);
			j.debris++;
		}
		if (rnd.nextInt(4) == 0) {
			j.level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, st), from.x, from.y, from.z, 3, 0.3, 0.3, 0.3, 0.12);
		}
		if (st.isSolid() && j.ejecta.size() < 24 && rnd.nextInt(3) == 0) {
			j.ejecta.add(st);
		}
		j.level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		j.removed.add(pos.asLong());
	}

	/** Cavité terminée : paroi calcinée, bourrelet de débris (grands cratères), puis la suite (lave visuelle au fond). */
	private static void finish(Job j) {
		MaguConfig cfg = MaguConfig.get();
		RandomSource rnd = j.level.getRandom();
		if (j.shape.rim() && !j.removed.isEmpty()) {
			erode(j);
		}
		if (!j.removed.isEmpty() && cfg.terrainScorch) {
			scorch(j, rnd);
		}
		if (j.shape.rim() && j.shape.radius() >= 5.0 && j.removed.size() > 12) {
			rim(j, rnd);   // seuls les grands cratères ont un bourrelet (sinon la zone se couvre de blocs épars)
		}
		if (j.after != null) {
			j.after.accept(bottom(j));
		}
	}

	/**
	 * Grands cratères qui se chevauchent : les blocs restés isolés au bord du vide (au moins trois côtés à l'air et rien
	 * au-dessus : piliers, arêtes d'un bloc entre deux cratères) s'effondrent aussi. Le bord reste net, pas en dents de scie.
	 */
	private static void erode(Job j) {
		BlockPos.MutableBlockPos n = new BlockPos.MutableBlockPos();
		BlockPos.MutableBlockPos k = new BlockPos.MutableBlockPos();
		List<BlockPos> fall = new ArrayList<>();
		Set<Long> seen = new HashSet<>();
		for (long l : j.removed) {
			BlockPos p = BlockPos.of(l);
			for (Direction dir : Direction.Plane.HORIZONTAL) {
				n.setWithOffset(p, dir);
				if (j.removed.contains(n.asLong()) || !seen.add(n.asLong()) || !j.level.isLoaded(n)) {
					continue;
				}
				BlockState st = j.level.getBlockState(n);
				if (st.isAir() || !j.level.getBlockState(k.setWithOffset(n, Direction.UP)).isAir()) {
					continue;
				}
				int open = 0;
				for (Direction side : Direction.Plane.HORIZONTAL) {
					if (j.level.getBlockState(k.setWithOffset(n, side)).isAir()) {
						open++;
					}
				}
				if (open >= 3 && breakable(j.level, n, st, j.owner)) {
					fall.add(n.immutable());
				}
			}
		}
		for (BlockPos p : fall) {
			j.level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			j.removed.add(p.asLong());
		}
	}

	/** Paroi de la cavité : les blocs restés autour du vide deviennent de la roche volcanique, du magma au coeur. */
	private static void scorch(Job j, RandomSource rnd) {
		BlockPos.MutableBlockPos n = new BlockPos.MutableBlockPos();
		Set<Long> seen = new HashSet<>();
		double r = Math.max(1.0, j.shape.radius());
		for (long l : j.removed) {
			BlockPos p = BlockPos.of(l);
			for (Direction dir : Direction.values()) {
				n.setWithOffset(p, dir);
				long key = n.asLong();
				if (j.removed.contains(key) || !seen.add(key) || !j.level.isLoaded(n)) {
					continue;
				}
				BlockState st = j.level.getBlockState(n);
				if (!st.isSolid() || !breakable(j.level, n, st, j.owner)) {
					continue;
				}
				double f = Mth.clamp(1.0 - Vec3.atCenterOf(n).distanceTo(j.c) / (r * 1.2), 0.0, 1.0);
				if (rnd.nextDouble() > 0.55 + 0.45 * f) {
					continue;   // quelques blocs d'origine restent visibles : paroi irrégulière
				}
				j.level.setBlock(n.immutable(), volcanic(rnd, f), Block.UPDATE_ALL);
			}
		}
	}

	/**
	 * Roche volcanique sombre et cohérente (pas de patchwork de pierres claires) : magma rougeoyant au coeur (f proche de
	 * 1), pierre noire et basalte, un peu d'obsidienne (lave figée) ; vers le bord, terre brûlée.
	 */
	private static BlockState volcanic(RandomSource rnd, double f) {
		double magma = 0.05 + 0.4 * f * f;
		double v = rnd.nextDouble();
		if (v < magma) {
			return Blocks.MAGMA_BLOCK.defaultBlockState();
		}
		if (v < magma + 0.06 * f) {
			return Blocks.OBSIDIAN.defaultBlockState();
		}
		if (f < 0.25 && rnd.nextInt(3) == 0) {
			return Blocks.COARSE_DIRT.defaultBlockState();
		}
		return switch (rnd.nextInt(5)) {
			case 0, 1 -> Blocks.BLACKSTONE.defaultBlockState();
			case 2, 3 -> Blocks.BASALT.defaultBlockState();
			default -> Blocks.COBBLED_DEEPSLATE.defaultBlockState();
		};
	}

	/**
	 * Bourrelet : terre et roche éjectées en anneau presque continu juste au-delà du bord (de plus en plus clairsemé vers
	 * l'extérieur), posées UNIQUEMENT sur le sol d'origine : jamais empilées sur un autre bourrelet ni jetées au fond d'un
	 * cratère voisin.
	 */
	private static void rim(Job j, RandomSource rnd) {
		double r = j.shape.radius();
		double inner = r * 0.92, width = r * 0.42;
		int groundY = (int) Math.round(j.c.y) - 1;   // bloc de surface au point d'impact
		int ri = Mth.ceil(inner + width);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -ri; dx <= ri; dx++) {
			for (int dz = -ri; dz <= ri; dz++) {
				double d = Math.sqrt(dx * dx + dz * dz);
				if (d < inner || d > inner + width || rnd.nextDouble() > 0.5 * (1.0 - (d - inner) / width)) {
					continue;
				}
				int x = Mth.floor(j.c.x) + dx, z = Mth.floor(j.c.z) + dz;
				for (int y = groundY + 1; y >= groundY - 1; y--) {
					m.set(x, y, z);
					if (!j.level.isLoaded(m)) {
						break;
					}
					BlockState s = j.level.getBlockState(m);
					if (s.isAir()) {
						continue;
					}
					if (y == groundY + 1 || !s.isSolid() || !s.getFluidState().isEmpty()) {
						break;   // déjà un bloc posé là, ou eau, herbe haute, fleurs : on n'empile rien
					}
					BlockPos above = m.above();
					if (j.level.getBlockState(above).isAir() && ZushiTerrain.allowed(j.level, above, j.owner)
							&& !ShellsTownProtection.isProtected(j.level, above)) {
						BlockState pile = !j.ejecta.isEmpty() && rnd.nextInt(5) < 3 ? j.ejecta.get(rnd.nextInt(j.ejecta.size()))
								: volcanic(rnd, 0.15);
						j.level.setBlock(above, pile, Block.UPDATE_ALL);
					}
					break;
				}
			}
		}
	}

	/** Fond de la cavité : premier bloc solide dans le sens du coup depuis le centre (ou le centre lui-même). */
	private static Vec3 bottom(Job j) {
		Vec3 from = j.c.subtract(j.dir.scale(0.5));
		Vec3 to = j.c.add(j.dir.scale(j.shape.depth() + 2.5));
		HitResult h = j.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
				net.minecraft.world.phys.shapes.CollisionContext.empty()));
		return h.getType() == HitResult.Type.MISS ? j.c : h.getLocation().add(0, 0.05, 0);
	}
}
