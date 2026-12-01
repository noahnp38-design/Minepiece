package minepiece.noah.ability.mochi;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

import minepiece.noah.network.MochiFxPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import static minepiece.noah.ability.mochi.MochiTimes.ORDER;
import static minepiece.noah.ability.mochi.MochiTimes.V_BARRAGE_END;
import static minepiece.noah.ability.mochi.MochiTimes.V_BIG_FIST;
import static minepiece.noah.ability.mochi.MochiTimes.V_BIG_FORM;
import static minepiece.noah.ability.mochi.MochiTimes.V_COCK;
import static minepiece.noah.ability.mochi.MochiTimes.V_END;
import static minepiece.noah.ability.mochi.MochiTimes.V_FINAL_HIT;
import static minepiece.noah.ability.mochi.MochiTimes.V_FINAL_LAUNCH;
import static minepiece.noah.ability.mochi.MochiTimes.V_FIST;
import static minepiece.noah.ability.mochi.MochiTimes.V_PUNCH_OUT;
import static minepiece.noah.ability.mochi.MochiTimes.V_RANGE;
import static minepiece.noah.ability.mochi.MochiTimes.V_RINGS;

/**
 * C — Fusillade de Mochi : six anneaux de mochi se forment derrière et sur les côtés de Katakuri (V_FORM), des bras et
 * des poings s'y forment et s'arment (V_COCK), puis une rafale : un poing part par tick, d'un anneau différent à chaque
 * fois (alternance droite / gauche, bas / haut), vers la cible la plus proche du viseur (re-visée en continu). Chaque
 * poing qui arrive blesse un peu (invulnérabilité ignorée : chaque coup compte) et colle. Coup final : un grand anneau
 * et un poing géant se forment derrière le joueur, le poing traverse l'anneau et frappe (V_FINAL_HIT) : gros dégâts,
 * projection, onde de choc. Le lanceur reste planté pendant la technique.
 */
final class MochiFusillade {
	static final double PUNCH_DAMAGE = 0.65, FINAL_DAMAGE = 12.0;

	private record Pending(Vec3 end, Vec3 dir, long hitAt, boolean last) {}

	private static final class Cast {
		final ServerPlayer owner;
		final ServerLevel level;
		final long start;
		final int id;
		LivingEntity target;
		int fired;
		final List<Pending> pending = new ArrayList<>();

		Cast(ServerPlayer owner, ServerLevel level, long start, int id, LivingEntity target) {
			this.owner = owner;
			this.level = level;
			this.start = start;
			this.id = id;
			this.target = target;
		}
	}

	private static final List<Cast> ACTIVE = new ArrayList<>();

	private MochiFusillade() {}

	static boolean cast(ServerPlayer owner, ServerLevel level) {
		forget(owner.getUUID());
		LivingEntity target = MochiAbilities.aimTarget(owner, level, V_RANGE, 0.9);
		Cast c = new Cast(owner, level, level.getGameTime(), MochiAbilities.nextId(), target);
		ACTIVE.add(c);
		MochiAbilities.send(level, MochiFxPayload.FUSILLADE, c.id, aim(c), Vec3.ZERO, 0, 0, owner.getId(), target == null ? -1 : target.getId(), V_END);
		MochiPose.set(owner, MochiPose.FUSILLADE);
		MochiAbilities.anchor(owner, true);
		MochiAbilities.sound(level, owner.position(), SoundEvents.SLIME_BLOCK_PLACE, 1.4F, 0.4F);
		MochiAbilities.sound(level, owner.position(), SoundEvents.HONEY_BLOCK_SLIDE, 1.2F, 0.5F);
		return true;
	}

	/** Point visé : la cible (centre), sinon le premier obstacle dans la direction du regard. */
	private static Vec3 aim(Cast c) {
		if (valid(c, c.target)) {
			return MochiAbilities.center(c.target);
		}
		return MochiAbilities.reach(c.level, c.owner, c.owner.getEyePosition(), c.owner.getLookAngle(), V_RANGE);
	}

	private static boolean valid(Cast c, LivingEntity e) {
		return e != null && e.isAlive() && !e.isRemoved() && e.level() == c.level && e.distanceTo(c.owner) <= V_RANGE * 1.3;
	}

	static void tick() {
		for (Iterator<Cast> it = ACTIVE.iterator(); it.hasNext();) {
			Cast c = it.next();
			long now = c.level.getGameTime();
			long age = now - c.start;
			if (!MochiAbilities.active(c.owner, c.level)) {
				end(c);
				it.remove();
				continue;
			}
			if (age % 4 == 0 && !valid(c, c.target)) {
				c.target = MochiAbilities.aimTarget(c.owner, c.level, V_RANGE, 0.9);
			}
			if (age >= V_COCK && age < V_BARRAGE_END) {
				fire(c, now);
			}
			if (age == V_BIG_FORM) {
				MochiAbilities.sound(c.level, c.owner.position(), SoundEvents.SLIME_BLOCK_PLACE, 1.6F, 0.35F);
				MochiAbilities.sound(c.level, c.owner.position(), SoundEvents.BEACON_POWER_SELECT, 0.6F, 0.5F);
			}
			if (age == V_FINAL_LAUNCH) {
				Vec3 end = aim(c);
				Vec3 from = MochiTimes.ringPos(c.owner.position(), c.owner.getYRot(), -1);
				MochiAbilities.send(c.level, MochiFxPayload.VPUNCH, c.id, end, Vec3.ZERO, -1, 1, c.owner.getId(),
						valid(c, c.target) ? c.target.getId() : -1, V_FINAL_HIT - V_FINAL_LAUNCH);
				c.pending.add(new Pending(end, end.subtract(from).normalize(), now + (V_FINAL_HIT - V_FINAL_LAUNCH), true));
				MochiAbilities.sound(c.level, c.owner.position(), SoundEvents.PLAYER_ATTACK_SWEEP, 1.4F, 0.35F);
				MochiAbilities.sound(c.level, c.owner.position(), SoundEvents.SLIME_JUMP, 1.6F, 0.35F);
			}
			for (Iterator<Pending> pi = c.pending.iterator(); pi.hasNext();) {
				Pending p = pi.next();
				if (now >= p.hitAt()) {
					hit(c, p);
					pi.remove();
				}
			}
			if (age >= V_END) {
				end(c);
				it.remove();
			}
		}
	}

	private static void fire(Cast c, long now) {
		RandomSource r = c.level.getRandom();
		int ring = ORDER[c.fired % V_RINGS];
		Vec3 from = MochiTimes.ringPos(c.owner.position(), c.owner.getYRot(), ring);
		Vec3 end;
		if (valid(c, c.target)) {
			end = MochiAbilities.center(c.target).add((r.nextDouble() - 0.5) * 0.7, (r.nextDouble() - 0.45) * c.target.getBbHeight() * 0.6,
					(r.nextDouble() - 0.5) * 0.7);
		} else {
			Vec3 aim = MochiAbilities.reach(c.level, c.owner, c.owner.getEyePosition(), c.owner.getLookAngle(), V_RANGE);
			end = aim.add((r.nextDouble() - 0.5) * 1.6, (r.nextDouble() - 0.5) * 1.2, (r.nextDouble() - 0.5) * 1.6);
		}
		Vec3 dir = end.subtract(from);
		dir = dir.lengthSqr() < 1.0E-4 ? c.owner.getLookAngle() : dir.normalize();
		MochiAbilities.send(c.level, MochiFxPayload.VPUNCH, c.id, end, Vec3.ZERO, ring, 0, c.owner.getId(),
				valid(c, c.target) ? c.target.getId() : -1, V_PUNCH_OUT);
		c.pending.add(new Pending(end, dir, now + V_PUNCH_OUT, false));
		if (c.fired % 2 == 0) {
			MochiAbilities.sound(c.level, from, SoundEvents.SLIME_JUMP, 0.7F, 0.55F + r.nextFloat() * 0.3F);
		}
		c.fired++;
	}

	private static void hit(Cast c, Pending p) {
		ServerPlayer o = c.owner;
		double rad = p.last() ? V_BIG_FIST * 0.75 : V_FIST * 0.75;
		boolean any = false;
		for (LivingEntity e : MochiAbilities.targets(o, c.level, new AABB(p.end(), p.end()).inflate(rad + 2.0))) {
			double reachR = e.getBbWidth() * 0.5 + e.getBbHeight() * 0.3;
			Vec3 ce = MochiAbilities.center(e);
			boolean onFist = ce.distanceTo(p.end()) <= rad + 0.5 + reachR;
			boolean onPath = p.last() && MochiAbilities.segDist(ce, p.end().subtract(p.dir().scale(6)), p.end()) <= rad * 0.6 + reachR;
			if (!onFist && !onPath) {
				continue;
			}
			if (p.last()) {
				MochiAbilities.hurt(c.level, o, e, MochiAbilities.damage(o, FINAL_DAMAGE));
				MochiAbilities.push(e, p.dir().scale(2.0).add(0, 0.55, 0));
				MochiSticky.slow(c.level, e, 40);
			} else {
				MochiAbilities.hurt(c.level, o, e, MochiAbilities.damage(o, PUNCH_DAMAGE));
				MochiAbilities.push(e, p.dir().scale(0.06));
				MochiSticky.slow(c.level, e, 16);
			}
			any = true;
		}
		boolean haki = MochiAbilities.haki(o);
		if (p.last()) {
			MochiAbilities.send(c.level, MochiFxPayload.IMPACT, 0, p.end(), p.dir(), haki ? 2.3 : 2.0, 0, o.getId(), -1, 26);
			MochiAbilities.sound(c.level, p.end(), SoundEvents.GENERIC_EXPLODE.value(), 1.0F, haki ? 0.6F : 0.75F);
			MochiAbilities.sound(c.level, p.end(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.6F, 0.5F);
			MochiAbilities.sound(c.level, p.end(), SoundEvents.SLIME_BLOCK_FALL, 2.0F, 0.4F);
		} else {
			MochiAbilities.send(c.level, MochiFxPayload.IMPACT, 0, p.end(), p.dir(), any ? 0.42 : 0.3, 0, o.getId(), -1, 10);
			if (any) {
				MochiAbilities.sound(c.level, p.end(), SoundEvents.PLAYER_ATTACK_STRONG, 0.6F, 0.75F + c.level.getRandom().nextFloat() * 0.3F);
			}
		}
	}

	private static void end(Cast c) {
		MochiAbilities.anchor(c.owner, false);
		MochiPose.clear(c.owner, MochiPose.FUSILLADE);
	}

	static void forget(UUID id) {
		for (Iterator<Cast> it = ACTIVE.iterator(); it.hasNext();) {
			Cast c = it.next();
			if (c.owner.getUUID().equals(id)) {
				end(c);
				it.remove();
			}
		}
	}

	static void cleanupAll() {
		for (Cast c : ACTIVE) {
			MochiAbilities.anchor(c.owner, false);
		}
		ACTIVE.clear();
	}
}
