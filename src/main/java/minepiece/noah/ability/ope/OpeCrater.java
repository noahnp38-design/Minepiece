package minepiece.noah.ability.ope;

import java.util.ArrayList;
import java.util.List;

import minepiece.noah.ability.zushi.ZushiTerrain;
import minepiece.noah.network.OpeFxPayload;
import minepiece.noah.world.shells.ShellsTownProtection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Takt : ce qui est lancé (ou plaqué d'un coup de regard vers le bas) creuse un cratère là où il touche le sol. Le cratère
 * grandit avec la taille de ce que Takt tenait : un bloc, une créature, un arbre entier coupé par la découpe...
 */
final class OpeCrater {
	static final float MIN_RADIUS = 1.6F;
	static final float MAX_RADIUS = 7.0F;
	/** Profondeur de la cuvette, en part du rayon. */
	private static final double DEPTH = 0.55;
	/** Ce qui dépasse du sol au-dessus de l'impact (herbes, bosses) part aussi, jusqu'à cette part du rayon. */
	private static final double CAP = 0.35;
	private static final int MAX_BLOCKS = 900;
	private static final int MAX_DEBRIS = 40;
	private static final int MAX_BREAK_FX = 70;

	private OpeCrater() {}

	/** Un lancer de Takt : tout ce qui part d'un même geste ne fait qu'un cratère, au premier contact avec le terrain. */
	static final class Slam {
		final ServerPlayer owner;
		final float mass;
		boolean done;

		Slam(ServerPlayer owner, float mass) {
			this.owner = owner;
			this.mass = mass;
		}
	}

	/** Poids d'un objet tenu : un bloc vaut 1, une créature son volume (un zombie ≈ 0,7, un golem de fer ≈ 5). */
	static float mass(Entity e) {
		if (e instanceof FallingBlockEntity) {
			return 1.0F;
		}
		return Math.max(0.5F, e.getBbWidth() * e.getBbWidth() * e.getBbHeight());
	}

	/** Rayon du cratère : 1 bloc ≈ 2,1 ; 9 blocs ≈ 3,3 ; un arbre de 20 blocs ≈ 4,2 ; un gros morceau de 60 ≈ 5,6. */
	static float radius(float mass) {
		return Mth.clamp(0.9F + 1.2F * (float) Math.cbrt(Math.max(0.0F, mass)), MIN_RADIUS, MAX_RADIUS);
	}

	/**
	 * Le point du terrain que touche e, ou null si rien de solide n'est tout près. Un bloc lancé est vu juste AVANT le choc :
	 * on cherche devant lui, le long de sa vitesse v. Une créature est vue juste APRÈS (elle est déjà posée ou contre un
	 * mur) : sous ses pieds, sinon contre le mur dans le sens du lancer.
	 */
	static BlockHitResult surface(ServerLevel level, Entity e, Vec3 v) {
		Vec3 c = e.getBoundingBox().getCenter();
		BlockHitResult r = null;
		if (e instanceof FallingBlockEntity) {
			Vec3 d = v.lengthSqr() < 1.0E-4 ? new Vec3(0, -1, 0) : v.normalize();
			r = clip(level, e, c, c.add(d.scale(v.length() + 1.2)));
		} else {
			Vec3 flat = new Vec3(v.x, 0, v.z);
			if (e.horizontalCollision && !e.onGround() && flat.lengthSqr() > 1.0E-4) {
				r = clip(level, e, c, c.add(flat.normalize().scale(e.getBbWidth() * 0.5 + 1.0)));
			}
			if (r == null) {
				r = clip(level, e, c, c.add(0, -(e.getBbHeight() * 0.5 + 1.0), 0));
			}
		}
		if (r == null) {
			r = clip(level, e, c, c.add(0, -(e.getBbHeight() * 0.5 + 1.5), 0));
		}
		return r;
	}

	private static BlockHitResult clip(ServerLevel level, Entity e, Vec3 from, Vec3 to) {
		BlockHitResult r = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e));
		return r.getType() == HitResult.Type.MISS ? null : r;
	}

	/**
	 * Creuse le cratère au point touché : une cuvette (ellipsoïde aplati) dans la surface, bord irrégulier, dont la terre
	 * jaillit en mottes qui retombent autour et forment le rebord. Les créatures proches sont frappées et soufflées.
	 * Renvoie le nombre de blocs retirés.
	 */
	static int blast(ServerLevel level, Slam slam, BlockHitResult hit, Entity slammed) {
		float r = radius(slam.mass);
		ServerPlayer owner = slam.owner;
		Direction face = hit.getDirection();
		Vec3 n = new Vec3(-face.getStepX(), -face.getStepY(), -face.getStepZ());   // vers l'intérieur de la surface
		Vec3 at = hit.getLocation();
		// deux axes dans le plan de la surface, pour un bord en dents de scie
		Vec3 u = Math.abs(n.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
		u = u.subtract(n.scale(u.dot(n))).normalize();
		Vec3 w = n.cross(u);
		RandomSource rng = level.getRandom();
		double ph1 = rng.nextDouble() * Math.PI * 2.0;
		double ph2 = rng.nextDouble() * Math.PI * 2.0;
		double depth = r * DEPTH;
		double cap = r * CAP;

		List<BlockPos> cut = new ArrayList<>();
		List<BlockState> states = new ArrayList<>();
		List<Double> depths = new ArrayList<>();
		int span = Mth.ceil(r) + 1;
		BlockPos base = BlockPos.containing(at);
		for (int dx = -span; dx <= span; dx++) {
			for (int dy = -span; dy <= span; dy++) {
				for (int dz = -span; dz <= span; dz++) {
					BlockPos pos = base.offset(dx, dy, dz);
					Vec3 p = Vec3.atCenterOf(pos).subtract(at);
					double a = p.dot(n);                       // profondeur sous la surface (négatif : au-dessus)
					double pu = p.dot(u), pw = p.dot(w);
					double lat = Math.sqrt(pu * pu + pw * pw);
					double ang = Math.atan2(pw, pu);
					double edge = r * (1.0 + 0.10 * Math.sin(3.0 * ang + ph1) + 0.07 * Math.sin(5.0 * ang + ph2))
							+ (hash(pos) - 0.5) * 0.6;
					double h = a >= 0.0 ? depth : cap;
					double k = (lat / edge) * (lat / edge) + (a / h) * (a / h);
					if (k > 1.0) {
						continue;
					}
					if (!level.isLoaded(pos)) {
						continue;
					}
					BlockState st = level.getBlockState(pos);
					if (st.isAir() || !st.getFluidState().isEmpty() || st.hasBlockEntity() || OpeSlice.stops(level, pos, st)
							|| ShellsTownProtection.isProtected(level, pos) || !ZushiTerrain.allowed(level, pos, owner)) {
						continue;
					}
					cut.add(pos);
					states.add(st);
					depths.add(a);
				}
			}
		}
		// le plus gros d'abord vers le centre, si la limite coupe : le cratère reste rond
		if (cut.size() > MAX_BLOCKS) {
			List<Integer> order = new ArrayList<>();
			for (int i = 0; i < cut.size(); i++) {
				order.add(i);
			}
			order.sort((x, y) -> Double.compare(cut.get(x).distToCenterSqr(at), cut.get(y).distToCenterSqr(at)));
			List<BlockPos> c2 = new ArrayList<>();
			List<BlockState> s2 = new ArrayList<>();
			List<Double> d2 = new ArrayList<>();
			for (int i = 0; i < MAX_BLOCKS; i++) {
				int j = order.get(i);
				c2.add(cut.get(j));
				s2.add(states.get(j));
				d2.add(depths.get(j));
			}
			cut.clear();
			cut.addAll(c2);
			states.clear();
			states.addAll(s2);
			depths.clear();
			depths.addAll(d2);
		}

		// mottes : prises dans la couche du dessus (ce qui jaillit d'un impact), blocs pleins seulement
		List<Integer> debris = new ArrayList<>();
		int wantDebris = Math.min(MAX_DEBRIS, 4 + cut.size() / 7);
		boolean[] full = new boolean[cut.size()];
		for (int i = 0; i < cut.size(); i++) {
			BlockPos pos = cut.get(i);
			full[i] = Block.isShapeFullBlock(states.get(i).getCollisionShape(level, pos));
		}
		int fxEvery = Math.max(1, cut.size() / MAX_BREAK_FX);
		for (int i = 0; i < cut.size(); i++) {
			BlockPos pos = cut.get(i);
			BlockState st = states.get(i);
			if (i % fxEvery == 0) {
				level.levelEvent(2001, pos, Block.getId(st));   // éclats et bruit du bloc
			}
			level.setBlock(pos, st.getFluidState().createLegacyBlock(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
		}
		for (int i = 0; i < cut.size() && debris.size() < wantDebris * 3; i++) {
			if (full[i] && depths.get(i) < 1.6) {
				debris.add(i);
			}
		}
		for (int k = 0; k < wantDebris && !debris.isEmpty(); k++) {
			int i = debris.remove(rng.nextInt(debris.size()));
			BlockPos pos = cut.get(i);
			if (!level.getBlockState(pos).isAir()) {
				continue;
			}
			Vec3 p = Vec3.atCenterOf(pos).subtract(at);
			Vec3 side = p.subtract(n.scale(p.dot(n)));
			side = side.lengthSqr() < 1.0E-4 ? u.scale(rng.nextBoolean() ? 1 : -1) : side.normalize();
			FallingBlockEntity fb = FallingBlockEntity.fall(level, pos, states.get(i));
			fb.dropItem = false;   // pas disableDrop() : la motte doit se reposer en bloc (le rebord), sinon elle disparaît
			double out = 0.22 + rng.nextDouble() * 0.28 + r * 0.025;
			double up = 0.42 + rng.nextDouble() * 0.3;
			fb.setDeltaMovement(side.scale(out).add(n.scale(-up)));
			fb.needsSync = true;
		}

		// souffle : les créatures autour sont frappées et projetées hors du cratère
		float damage = 3.0F + r * 0.9F;
		double reach = r + 0.8;
		for (LivingEntity o : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(reach),
				o -> o != owner && o != slammed && o.isAlive() && !o.isSpectator())) {
			Vec3 d = o.position().subtract(at);
			double dist = d.length();
			if (dist > reach || (o instanceof Player pl && pl.isCreative())) {
				continue;
			}
			float f = (float) (1.0 - 0.5 * dist / reach);
			o.hurtServer(level, level.damageSources().playerAttack(owner), damage * f);
			Vec3 flat = new Vec3(d.x, 0, d.z);
			flat = flat.lengthSqr() < 1.0E-4 ? Vec3.ZERO : flat.normalize();
			OpeAbilities.push(o, o.getDeltaMovement().add(flat.scale(0.7 * f + 0.2)).add(0, 0.45 + 0.2 * f, 0));
		}

		OpeAbilities.fx(level, OpeFxPayload.CRATER, at, n, r, cut.size(), owner.getId(), -1);
		float big = Mth.clamp((r - MIN_RADIUS) / (MAX_RADIUS - MIN_RADIUS), 0.0F, 1.0F);
		OpeAbilities.sound(level, at, SoundEvents.MACE_SMASH_GROUND_HEAVY, 1.4F + big, 0.85F - 0.25F * big);
		OpeAbilities.sound(level, at, SoundEvents.GENERIC_EXPLODE.value(), 0.5F + 0.9F * big, 0.9F - 0.2F * big);
		return cut.size();
	}

	/** Un nombre fixe entre 0 et 1 par bloc (bord irrégulier, le même d'un tick à l'autre). */
	private static double hash(BlockPos pos) {
		long h = pos.asLong() * 0x9E3779B97F4A7C15L;
		h ^= h >>> 31;
		h *= 0xBF58476D1CE4E5B9L;
		h ^= h >>> 29;
		return (h >>> 11) * 0x1.0p-53;
	}
}
