package minepiece.noah.ability.mera;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import minepiece.noah.ability.Engulfable;
import minepiece.noah.ability.zushi.ZushiFx;
import minepiece.noah.network.MeraFxPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * C — Hiken : Ace arme son bras, ses flammes enflent autour du poing, puis il frappe : un poing de feu géant jaillit du
 * bras et file en ligne droite. Il TRAVERSE les ennemis (chacun n'est touché qu'une fois : forte poussée, brûlure),
 * enflamme le terrain sous son passage, brûle à travers le feuillage, puis EXPLOSE au contact d'un obstacle solide
 * (onde de choc, cratère moyen, braises, fumée) ; en fin de course il s'éteint sans exploser.
 * L'explosion est plus faible que celle de l'Entei.
 * Le poing peut être ENGLOUTI en vol (Kurouzu du Yami Yami no Mi, voir Engulfable) : il s'arrête, rétrécit petit à petit
 * dans les ténèbres puis disparaît sans exploser.
 */
final class Hiken {
	private static final List<Fist> FISTS = new ArrayList<>();

	private Hiken() {}

	private static final class Fist implements Engulfable {
		final ServerLevel level;
		final UUID owner;
		final ServerPlayer ownerPlayer;
		final int id;
		final Vec3 vel;
		final double radius;
		final Set<UUID> hit = new HashSet<>();
		Vec3 pos;
		double travelled;
		int age;
		/** Fini (explosé, éteint, englouti) ; englouti : suspendu dans les ténèbres. */
		boolean finished;
		boolean engulfed;
		double engulfScale = 1.0;

		Fist(ServerLevel level, ServerPlayer owner, int id, Vec3 pos, Vec3 vel, double radius) {
			this.level = level;
			this.owner = owner.getUUID();
			this.ownerPlayer = owner;
			this.id = id;
			this.pos = pos;
			this.vel = vel;
			this.radius = radius;
		}

		// ---- Engulfable

		@Override
		public ServerLevel level() {
			return level;
		}

		@Override
		public UUID ownerId() {
			return owner;
		}

		@Override
		public Vec3 position() {
			return pos;
		}

		@Override
		public double radius() {
			return radius * engulfScale;
		}

		@Override
		public boolean canBeEngulfed() {
			return !finished && !engulfed;
		}

		@Override
		public void engulfBegin() {
			engulfed = true;
		}

		@Override
		public void engulfHold(Vec3 p, Vec3 dir, double scale) {
			if (finished) {
				return;
			}
			pos = p;
			engulfScale = Math.max(0.0, Math.min(1.0, scale));
			MeraNet.send(level, 1.3, MeraFxPayload.HIKEN_HOLD, id, p, dir, engulfScale, 0.0, -1, 0);
		}

		@Override
		public void engulfEnd() {
			if (finished) {
				return;
			}
			finished = true;
			MeraNet.send(level, 1.3, MeraFxPayload.HIKEN_END, id, pos, vel, 0.0, -1.0, -1, 0);
		}

		@Override
		public net.minecraft.core.particles.ParticleOptions engulfParticle() {
			return net.minecraft.core.particles.ParticleTypes.FLAME;
		}

		@Override
		public net.minecraft.sounds.SoundEvent engulfSound() {
			return SoundEvents.FIRE_EXTINGUISH;
		}
	}

	static void punch(ServerPlayer p, ServerLevel level) {
		MeraConfig cfg = MeraConfig.get();
		Vec3 fist = MeraAbilities.handPos(p, 1, 1.1);
		Vec3 target = MeraAbilities.aim(p, cfg.hikenRange);
		Vec3 dir = target.subtract(fist);
		dir = dir.lengthSqr() < 1.0E-3 ? p.getLookAngle() : dir.normalize();
		// le poing part devant le joueur (pas dans sa tête)
		Vec3 start = fist.add(dir.scale(cfg.hikenRadius * 0.9));
		Fist f = new Fist(level, p, MeraNet.newId(), start, dir.scale(cfg.hikenSpeed), cfg.hikenRadius);
		FISTS.add(f);
		Engulfable.register(f);
		MeraNet.send(level, 1.3, MeraFxPayload.HIKEN_FIST, f.id, start, f.vel, f.radius, 0.0, p.getId(),
				(int) Math.ceil(cfg.hikenRange / cfg.hikenSpeed));
		level.playSound(null, start.x, start.y, start.z, SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 3.0F, 0.45F);
		level.playSound(null, start.x, start.y, start.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 2.0F, 0.5F);
		// léger recul du lanceur
		p.push(-dir.x * 0.25, 0.04, -dir.z * 0.25);
		p.needsSync = true;
	}

	static void tick(MinecraftServer server) {
		for (Iterator<Fist> it = FISTS.iterator(); it.hasNext();) {
			if (!step(it.next())) {
				it.remove();
			}
		}
	}

	/** @return false quand le poing est fini */
	private static boolean step(Fist f) {
		if (f.engulfed || f.finished) {
			return !f.finished;   // retenu par les ténèbres : celui qui l'engloutit le place lui-même
		}
		MeraConfig cfg = MeraConfig.get();
		f.age++;
		int steps = Math.max(1, (int) Math.ceil(f.vel.length() / 0.5));
		Vec3 step = f.vel.scale(1.0 / steps);
		Vec3 dir = f.vel.normalize();
		for (int i = 0; i < steps; i++) {
			Vec3 next = f.pos.add(step);
			// obstacle important : un bloc solide au cœur ou à l'avant du poing (le feuillage brûle, il ne l'arrête pas)
			Vec3[] probes = {next, next.add(dir.scale(f.radius * 0.6))};
			for (Vec3 q : probes) {
				BlockPos bp = BlockPos.containing(q);
				if (!f.level.isLoaded(bp)) {
					end(f, false);
					return false;
				}
				BlockState st = f.level.getBlockState(bp);
				if (!st.getCollisionShape(f.level, bp).isEmpty() && !st.is(BlockTags.LEAVES)) {
					f.pos = next;
					explode(f);
					return false;
				}
			}
			// il traverse les ennemis : chacun n'est touché qu'une fois
			AABB box = new AABB(next, next).inflate(f.radius);
			for (LivingEntity e : f.level.getEntitiesOfClass(LivingEntity.class, box, e -> MeraAbilities.target(e, f.owner))) {
				if (e.position().add(0, e.getBbHeight() * 0.5, 0).distanceTo(next) > f.radius + e.getBbWidth() * 0.5) {
					continue;
				}
				if (f.hit.add(e.getUUID())) {
					MeraAbilities.hurt(f.level, f.owner, e, cfg.hikenDamage, cfg.burnSeconds);
					e.setDeltaMovement(e.getDeltaMovement().add(dir.x * cfg.hikenKnockback, 0.45 + 0.15 * cfg.hikenKnockback, dir.z * cfg.hikenKnockback));
					e.needsSync = true;
					f.level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.5F, 0.6F);
				}
			}
			f.pos = next;
			f.travelled += step.length();
		}
		// sillage : le sol prend feu derrière le poing
		if (f.age % 3 == 0) {
			MeraTerrain.ignite(f.level, f.pos.add(0, -f.radius - 1, 0), f.radius * 0.6, 1, f.ownerPlayer);
		}
		if (f.age % 4 == 0) {
			f.level.playSound(null, f.pos.x, f.pos.y, f.pos.z, SoundEvents.BLAZE_BURN, SoundSource.PLAYERS, 2.5F, 0.5F);
		}
		if (f.travelled >= cfg.hikenRange) {
			end(f, false);
			return false;
		}
		return true;
	}

	private static void end(Fist f, boolean exploded) {
		f.finished = true;
		MeraNet.send(f.level, 1.3, MeraFxPayload.HIKEN_END, f.id, f.pos, f.vel, MeraConfig.get().hikenBlastRadius, exploded ? 1.0 : 0.0, -1, 0);
	}

	/** Explosion au contact d'un obstacle : dégâts de zone une seule fois, onde de choc, cratère, incendie. */
	private static void explode(Fist f) {
		MeraConfig cfg = MeraConfig.get();
		Vec3 c = f.pos;
		double r = cfg.hikenBlastRadius;
		end(f, true);
		AABB box = new AABB(c, c).inflate(r);
		for (LivingEntity e : f.level.getEntitiesOfClass(LivingEntity.class, box, e -> MeraAbilities.target(e, f.owner))) {
			Vec3 mid = e.position().add(0, e.getBbHeight() * 0.5, 0);
			double d = mid.distanceTo(c);
			if (d > r) {
				continue;
			}
			double k = 1.0 - d / r;
			MeraAbilities.hurt(f.level, f.owner, e, cfg.hikenBlastDamage * (0.4 + 0.6 * k), cfg.burnSeconds);
			Vec3 push = mid.subtract(c);
			push = push.lengthSqr() < 1.0E-4 ? new Vec3(0, 1, 0) : push.normalize();
			e.setDeltaMovement(e.getDeltaMovement().add(push.scale(0.8 + 1.4 * k)).add(0, 0.3 * k, 0));
			e.needsSync = true;
		}
		MeraTerrain.crater(f.level, c, cfg.hikenCraterRadius, f.ownerPlayer);
		MeraTerrain.ignite(f.level, c, r * 1.2, (int) (r * 3), f.ownerPlayer);
		ZushiFx.shake(f.level, c, 56, 5, 20);
		f.level.playSound(null, c.x, c.y, c.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 5.0F, 0.6F);
		f.level.playSound(null, c.x, c.y, c.z, SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 4.0F, 0.4F);
	}

	static void cleanupAll() {
		FISTS.clear();
	}
}
