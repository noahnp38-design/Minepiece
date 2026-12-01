package minepiece.noah.ability.mochi;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

import minepiece.noah.network.MochiFxPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import static minepiece.noah.ability.mochi.MochiTimes.Z_FIST;
import static minepiece.noah.ability.mochi.MochiTimes.Z_HIT;
import static minepiece.noah.ability.mochi.MochiTimes.Z_RANGE;
import static minepiece.noah.ability.mochi.MochiTimes.Z_TOTAL;
import static minepiece.noah.ability.mochi.MochiTimes.Z_WIND;

/**
 * Z — Poing de Mochi : le mochi enveloppe le bras et forme un poing géant (élan, Z_WIND ticks), le bras élastique se
 * propulse vers la visée (la cible la plus proche du viseur la suit), le poing percute à Z_HIT : gros dégâts à la cible
 * et à tout ce qui se trouve sur le trajet du bras, recul puissant, la cible reste collée (ralentie), onde de choc.
 * Puis le bras se rétracte. Tout est décidé ici ; le client anime le mochi (client/mochi/MochiFx.Punch).
 */
final class MochiPunch {
	static final double DAMAGE = 12.0;

	private static final class Cast {
		final ServerPlayer owner;
		final ServerLevel level;
		final long start;
		final int id;
		final LivingEntity target;
		Vec3 end;

		Cast(ServerPlayer owner, ServerLevel level, long start, int id, LivingEntity target, Vec3 end) {
			this.owner = owner;
			this.level = level;
			this.start = start;
			this.id = id;
			this.target = target;
			this.end = end;
		}
	}

	private static final List<Cast> ACTIVE = new ArrayList<>();

	private MochiPunch() {}

	static boolean cast(ServerPlayer owner, ServerLevel level) {
		forget(owner.getUUID());
		Vec3 eye = owner.getEyePosition();
		LivingEntity target = MochiAbilities.aimTarget(owner, level, Z_RANGE, 0.94);
		Vec3 end = target != null ? MochiAbilities.center(target) : MochiAbilities.reach(level, owner, eye, owner.getLookAngle(), Z_RANGE);
		Cast c = new Cast(owner, level, level.getGameTime(), MochiAbilities.nextId(), target, end);
		ACTIVE.add(c);
		MochiAbilities.send(level, MochiFxPayload.PUNCH, c.id, end, owner.getLookAngle(), Z_FIST, 0, owner.getId(),
				target == null ? -1 : target.getId(), Z_TOTAL);
		MochiPose.set(owner, MochiPose.PUNCH);
		MochiAbilities.sound(level, owner.position(), SoundEvents.SLIME_BLOCK_PLACE, 1.2F, 0.5F);
		MochiAbilities.sound(level, owner.position(), SoundEvents.HONEY_BLOCK_SLIDE, 1.0F, 0.6F);
		return true;
	}

	static void tick() {
		for (Iterator<Cast> it = ACTIVE.iterator(); it.hasNext();) {
			Cast c = it.next();
			long age = c.level.getGameTime() - c.start;
			if (!MochiAbilities.active(c.owner, c.level)) {
				MochiPose.clear(c.owner, MochiPose.PUNCH);
				it.remove();
				continue;
			}
			if (age == Z_WIND) {
				MochiAbilities.sound(c.level, c.owner.position(), SoundEvents.PLAYER_ATTACK_SWEEP, 1.0F, 0.45F);
				MochiAbilities.sound(c.level, c.owner.position(), SoundEvents.SLIME_JUMP, 1.2F, 0.45F);
			}
			if (age == Z_HIT) {
				hit(c);
			}
			if (age >= Z_TOTAL) {
				MochiPose.clear(c.owner, MochiPose.PUNCH);
				it.remove();
			}
		}
	}

	private static void hit(Cast c) {
		ServerPlayer o = c.owner;
		Vec3 eye = o.getEyePosition();
		// le poing suit sa cible (comme le dessin du client), dans la limite de la portée
		if (c.target != null && c.target.isAlive() && !c.target.isRemoved() && c.target.level() == c.level) {
			Vec3 t = MochiAbilities.center(c.target);
			if (t.distanceTo(eye) <= Z_RANGE * 1.25) {
				c.end = t;
			}
		}
		Vec3 dir = c.end.subtract(eye);
		dir = dir.lengthSqr() < 1.0E-4 ? o.getLookAngle() : dir.normalize();
		double fistR = Z_FIST * 0.62;
		boolean any = false;
		for (LivingEntity e : MochiAbilities.targets(o, c.level, new AABB(eye, c.end).inflate(fistR + 1.5))) {
			Vec3 ce = MochiAbilities.center(e);
			double reachR = e.getBbWidth() * 0.5 + e.getBbHeight() * 0.25;
			boolean onFist = ce.distanceTo(c.end) <= fistR + 0.6 + reachR;
			boolean onArm = MochiAbilities.segDist(ce, eye.add(dir.scale(1.2)), c.end) <= 0.7 + reachR;
			if (!onFist && !onArm) {
				continue;
			}
			MochiAbilities.hurt(c.level, o, e, MochiAbilities.damage(o, onFist ? DAMAGE : DAMAGE * 0.5));
			MochiAbilities.push(e, dir.scale(onFist ? 1.55 : 0.8).add(0, 0.38, 0));
			MochiSticky.slow(c.level, e, 30);
			any = true;
		}
		boolean haki = MochiAbilities.haki(o);
		MochiAbilities.send(c.level, MochiFxPayload.IMPACT, 0, c.end, dir, any ? (haki ? 1.35 : 1.15) : 0.85, 0, o.getId(), -1, 22);
		MochiAbilities.sound(c.level, c.end, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.4F, 0.55F);
		MochiAbilities.sound(c.level, c.end, SoundEvents.SLIME_BLOCK_FALL, 1.6F, 0.45F);
		MochiAbilities.sound(c.level, c.end, SoundEvents.GENERIC_EXPLODE.value(), any ? 0.55F : 0.3F, haki ? 0.75F : 0.95F);
		if (any) {
			MochiAbilities.sound(c.level, c.end, SoundEvents.PLAYER_ATTACK_STRONG, 1.2F, 0.6F);
		}
	}

	static void forget(UUID id) {
		ACTIVE.removeIf(c -> c.owner.getUUID().equals(id));
	}

	static void cleanupAll() {
		ACTIVE.clear();
	}
}
