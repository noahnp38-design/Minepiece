package minepiece.noah.ability.mochi;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import minepiece.noah.network.MochiFxPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import static minepiece.noah.ability.mochi.MochiTimes.X_END;
import static minepiece.noah.ability.mochi.MochiTimes.X_HALF_WIDTH;
import static minepiece.noah.ability.mochi.MochiTimes.X_HOLD;
import static minepiece.noah.ability.mochi.MochiTimes.X_LENGTH;
import static minepiece.noah.ability.mochi.MochiTimes.X_MAX_GRABS;
import static minepiece.noah.ability.mochi.MochiTimes.X_POUR;
import static minepiece.noah.ability.mochi.MochiTimes.X_SLAM_RISE;
import static minepiece.noah.ability.mochi.MochiTimes.X_SPREAD;

/**
 * X — Rivière de Mochi : Katakuri tend le bras vers le sol, le mochi coule (X_POUR) puis avance devant lui en rivière
 * épaisse qui épouse le terrain (X_SPREAD), longue de X_LENGTH blocs. Tout ennemi que le front atteint est saisi par un
 * bras de mochi qui sort de la rivière : petits dégâts, immobilisé et soulevé un peu (position tenue par le serveur)
 * pendant X_HOLD ticks ; une masse de mochi surgit alors de la rivière et le projette (gros dégâts). La rivière se retire
 * ensuite. Le client dessine la rivière, les bras et les masses (client/mochi/MochiFx.River).
 */
final class MochiRiver {
	static final double GRAB_DAMAGE = 3.0, SLAM_DAMAGE = 10.0;

	private static final class Grab {
		final LivingEntity e;
		final long at;
		final Vec3 hold;
		final boolean gravity;
		boolean warned;
		boolean done;

		Grab(LivingEntity e, long at, Vec3 hold, boolean gravity) {
			this.e = e;
			this.at = at;
			this.hold = hold;
			this.gravity = gravity;
		}
	}

	private static final class Cast {
		final ServerPlayer owner;
		final ServerLevel level;
		final long start;
		final int id;
		final Vec3 origin, dir;
		final List<Grab> grabs = new ArrayList<>();
		final Set<Integer> seen = new HashSet<>();

		Cast(ServerPlayer owner, ServerLevel level, long start, int id, Vec3 origin, Vec3 dir) {
			this.owner = owner;
			this.level = level;
			this.start = start;
			this.id = id;
			this.origin = origin;
			this.dir = dir;
		}
	}

	private static final List<Cast> ACTIVE = new ArrayList<>();

	private MochiRiver() {}

	static boolean cast(ServerPlayer owner, ServerLevel level) {
		forget(owner.getUUID());
		Vec3 dir = MochiAbilities.flatLook(owner);
		Vec3 origin = owner.position().add(dir.scale(0.9));
		Cast c = new Cast(owner, level, level.getGameTime(), MochiAbilities.nextId(), origin, dir);
		ACTIVE.add(c);
		MochiAbilities.send(level, MochiFxPayload.RIVER, c.id, origin, dir, X_LENGTH, X_HALF_WIDTH, owner.getId(), -1, X_END);
		MochiPose.set(owner, MochiPose.RIVER);
		MochiAbilities.sound(level, origin, SoundEvents.SLIME_BLOCK_BREAK, 1.4F, 0.4F);
		MochiAbilities.sound(level, origin, SoundEvents.HONEY_BLOCK_SLIDE, 1.4F, 0.45F);
		return true;
	}

	static void tick() {
		for (Iterator<Cast> it = ACTIVE.iterator(); it.hasNext();) {
			Cast c = it.next();
			long now = c.level.getGameTime();
			long age = now - c.start;
			boolean alive = MochiAbilities.active(c.owner, c.level);
			if (!alive) {
				releaseAll(c);
				MochiPose.clear(c.owner, MochiPose.RIVER);
				it.remove();
				continue;
			}
			if (age == X_POUR) {
				MochiAbilities.sound(c.level, c.origin, SoundEvents.MUD_PLACE, 1.6F, 0.5F);
			}
			if (age == X_POUR + 9) {
				MochiPose.clear(c.owner, MochiPose.RIVER);
			}
			if (age >= X_POUR && age <= X_POUR + X_SPREAD) {
				spread(c, now, age);
			}
			for (Grab g : c.grabs) {
				if (!g.done) {
					holdTick(c, g, now);
				}
			}
			if (age >= X_END) {
				releaseAll(c);
				it.remove();
			}
		}
	}

	/** Le front avance : les ennemis qu'il atteint sont saisis par un bras de mochi. */
	private static void spread(Cast c, long now, long age) {
		float front = MochiTimes.riverFront(age);
		if (age % 4 == 0) {
			MochiAbilities.sound(c.level, c.origin.add(c.dir.scale(front)), SoundEvents.SLIME_SQUISH, 1.1F, 0.4F + age * 0.01F);
		}
		Vec3 right = MochiAbilities.right(c.dir);
		AABB box = new AABB(c.origin, c.origin.add(c.dir.scale(front))).inflate(X_HALF_WIDTH + 1.5, 4.0, X_HALF_WIDTH + 1.5);
		for (LivingEntity e : MochiAbilities.targets(c.owner, c.level, box)) {
			if (c.grabs.size() >= X_MAX_GRABS || c.seen.contains(e.getId())) {
				continue;
			}
			Vec3 d = e.position().subtract(c.origin);
			double s = d.dot(c.dir);
			double l = d.dot(right) - MochiTimes.riverMeander((float) s);
			if (s < 0 || s > front || Math.abs(l) > MochiTimes.riverHalfWidth((float) s) + e.getBbWidth() * 0.5 + 0.3
					|| Math.abs(e.getY() - c.origin.y) > 3.5) {
				continue;
			}
			c.seen.add(e.getId());
			boolean grabbable = e.getBbWidth() <= 3.0F && e.getBbHeight() <= 4.0F;
			MochiAbilities.hurt(c.level, c.owner, e, MochiAbilities.damage(c.owner, GRAB_DAMAGE));
			if (!grabbable) {
				MochiSticky.slow(c.level, e, 40);
				continue;
			}
			Grab g = new Grab(e, now, e.position(), !e.isNoGravity());
			c.grabs.add(g);
			e.setNoGravity(true);
			MochiSticky.root(c.level, e, X_HOLD + 4);
			MochiAbilities.send(c.level, MochiFxPayload.GRAB, c.id, e.position(), c.dir, e.getBbWidth(), e.getBbHeight(), c.owner.getId(), e.getId(),
					X_HOLD);
			MochiAbilities.sound(c.level, e.position(), SoundEvents.SLIME_ATTACK, 1.2F, 0.5F);
			MochiAbilities.sound(c.level, e.position(), SoundEvents.HONEY_BLOCK_STEP, 1.2F, 0.5F);
		}
	}

	/** Cible tenue (soulevée doucement), puis une masse de mochi la projette. */
	private static void holdTick(Cast c, Grab g, long now) {
		LivingEntity e = g.e;
		long tau = now - g.at;
		if (!e.isAlive() || e.isRemoved() || e.level() != c.level) {
			release(g);
			return;
		}
		if (tau < X_HOLD) {
			double lift = 0.7 * MochiTimes.sm(tau / 6.0F);
			double prev = 0.7 * MochiTimes.sm((tau - 1) / 6.0F);
			MochiAbilities.hold(e, g.hold.add(0, lift, 0), new Vec3(0, lift - prev, 0));
		}
		if (tau == X_HOLD - X_SLAM_RISE && !g.warned) {
			g.warned = true;
			MochiAbilities.send(c.level, MochiFxPayload.RSLAM, c.id, g.hold, c.dir, e.getBbWidth(), e.getBbHeight(), c.owner.getId(), e.getId(),
					X_SLAM_RISE);
			MochiAbilities.sound(c.level, g.hold, SoundEvents.SLIME_BLOCK_PLACE, 1.4F, 0.4F);
		}
		if (tau >= X_HOLD) {
			release(g);
			boolean haki = MochiAbilities.haki(c.owner);
			MochiAbilities.hurt(c.level, c.owner, e, MochiAbilities.damage(c.owner, SLAM_DAMAGE));
			MochiAbilities.push(e, c.dir.scale(0.85).add(0, 1.0, 0));
			MochiAbilities.send(c.level, MochiFxPayload.IMPACT, 0, e.position().add(0, e.getBbHeight() * 0.3, 0), new Vec3(0, 1, 0),
					haki ? 1.1 : 0.9, 0, c.owner.getId(), -1, 18);
			MochiAbilities.sound(c.level, e.position(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.3F, 0.55F);
			MochiAbilities.sound(c.level, e.position(), SoundEvents.SLIME_BLOCK_FALL, 1.5F, 0.45F);
		}
	}

	private static void release(Grab g) {
		if (g.done) {
			return;
		}
		g.done = true;
		if (g.gravity) {
			g.e.setNoGravity(false);
		}
		MochiSticky.release(g.e);
	}

	private static void releaseAll(Cast c) {
		for (Grab g : c.grabs) {
			release(g);
		}
	}

	static void forget(UUID id) {
		for (Iterator<Cast> it = ACTIVE.iterator(); it.hasNext();) {
			Cast c = it.next();
			if (c.owner.getUUID().equals(id)) {
				releaseAll(c);
				it.remove();
			}
		}
	}

	static void cleanupAll() {
		for (Cast c : ACTIVE) {
			releaseAll(c);
		}
		ACTIVE.clear();
	}
}
