package minepiece.noah.ability.moku;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import minepiece.noah.ability.goro.GoroFx;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * W — White Blow. Le bras se change en fumée et s'étire droit devant (direction visée à l'appui) : le poing de fumée
 * frappe la première créature sur sa route, puis la tire jusqu'au joueur. S'il touche un mur ou atteint sa portée
 * sans rien toucher, le bras se rétracte.
 */
final class WhiteBlow {
	private static final Map<UUID, Cast> CASTS = new HashMap<>();

	private WhiteBlow() {}

	private static final class Cast {
		final ServerPlayer owner;
		final ServerLevel level;
		final Vec3 dir;
		final float damage;
		/** Longueur actuelle du bras (blocs). */
		double length;
		boolean retracting;
		/** Cible saisie, tirée vers le joueur. */
		LivingEntity grabbed;
		int pullAge;
		int age;

		Cast(ServerPlayer owner, ServerLevel level, Vec3 dir, float damage) {
			this.owner = owner;
			this.level = level;
			this.dir = dir;
			this.damage = damage;
		}
	}

	static boolean cast(ServerPlayer p, ServerLevel level) {
		if (CASTS.containsKey(p.getUUID())) {
			return false;
		}
		CASTS.put(p.getUUID(), new Cast(p, level, p.getLookAngle(), MokuAbilities.damage(p, MokuConfig.get().blowDamage)));
		Vec3 h = GoroFx.handForward(p);
		MokuFx.puff(level, ParticleTypes.CLOUD, h, 8, 0.15, 0.03);
		MokuFx.sound(level, h, SoundEvents.BREEZE_SHOOT, 1.0F, 0.7F);
		MokuFx.sound(level, h, SoundEvents.PLAYER_ATTACK_STRONG, 0.8F, 0.8F);
		return true;
	}

	static void tick() {
		if (CASTS.isEmpty()) {
			return;
		}
		MokuConfig cfg = MokuConfig.get();
		for (Iterator<Cast> it = CASTS.values().iterator(); it.hasNext();) {
			Cast c = it.next();
			c.age++;
			ServerPlayer p = c.owner;
			if (!MokuAbilities.active(p, c.level) || c.age > 200) {
				it.remove();
				continue;
			}
			Vec3 hand = GoroFx.handForward(p);
			if (c.grabbed != null) {
				if (!pull(c, hand, cfg)) {
					it.remove();
				}
				continue;
			}
			if (!c.retracting) {
				double prev = c.length;
				c.length = Math.min(cfg.blowRange, c.length + cfg.blowSpeed);
				Vec3 a = hand.add(c.dir.scale(prev));
				Vec3 b = hand.add(c.dir.scale(c.length));
				BlockHitResult bh = c.level.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
				Vec3 end = bh.getType() == HitResult.Type.BLOCK ? bh.getLocation() : b;
				LivingEntity hit = firstHit(c, a, end, cfg.blowHitRadius);
				if (hit != null) {
					grab(c, hit);
					MokuFx.arm(c.level, hand, MokuFx.center(hit));
					continue;
				}
				if (bh.getType() == HitResult.Type.BLOCK) {
					// le poing s'écrase contre le mur et se rétracte
					c.length = Math.max(0.5, hand.distanceTo(end));
					MokuFx.puff(c.level, ParticleTypes.POOF, end, 8, 0.25, 0.04);
					MokuFx.sound(c.level, end, SoundEvents.FIRE_EXTINGUISH, 0.7F, 1.3F);
					c.retracting = true;
				} else if (c.length >= cfg.blowRange) {
					c.retracting = true;
				}
			} else {
				c.length -= cfg.blowSpeed * 1.4;
				if (c.length <= 0.4) {
					MokuFx.puff(c.level, ParticleTypes.WHITE_SMOKE, hand, 4, 0.15, 0.01);
					it.remove();
					continue;
				}
			}
			MokuFx.arm(c.level, hand, hand.add(c.dir.scale(c.length)));
		}
	}

	/** Première créature (la plus proche de a) dont la boîte, élargie du rayon du poing, coupe le segment a -> b. */
	private static LivingEntity firstHit(Cast c, Vec3 a, Vec3 b, double radius) {
		LivingEntity best = null;
		double bestDist = Double.MAX_VALUE;
		for (LivingEntity e : MokuAbilities.targets(c.owner, c.level, new AABB(a, b).inflate(radius + 1.0))) {
			AABB box = e.getBoundingBox().inflate(radius);
			double d;
			if (box.contains(a)) {
				d = 0.0;
			} else {
				Optional<Vec3> at = box.clip(a, b);
				if (at.isEmpty()) {
					continue;
				}
				d = a.distanceToSqr(at.get());
			}
			if (d < bestDist) {
				bestDist = d;
				best = e;
			}
		}
		return best;
	}

	private static void grab(Cast c, LivingEntity t) {
		MokuAbilities.hurt(c.level, c.owner, t, c.damage);
		c.grabbed = t;
		c.pullAge = 0;
		Vec3 at = MokuFx.center(t);
		MokuFx.puff(c.level, ParticleTypes.CLOUD, at, 18, 0.4, 0.06);
		MokuFx.puff(c.level, ParticleTypes.POOF, at, 8, 0.3, 0.05);
		MokuFx.sound(c.level, at, SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 1.0F, 0.8F);
		MokuFx.sound(c.level, at, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.0F, 0.7F);
	}

	/** Traction de la cible saisie jusque devant le joueur. Renvoie false quand c'est terminé. */
	private static boolean pull(Cast c, Vec3 hand, MokuConfig cfg) {
		LivingEntity t = c.grabbed;
		c.pullAge++;
		if (!t.isAlive() || t.isRemoved() || t.level() != c.level || c.pullAge > cfg.blowPullTicks) {
			release(c, t);
			return false;
		}
		ServerPlayer p = c.owner;
		Vec3 flat = p.getLookAngle().multiply(1, 0, 1);
		flat = flat.lengthSqr() < 1.0E-4 ? Vec3.ZERO : flat.normalize();
		Vec3 front = p.position().add(flat.scale(1.4 + t.getBbWidth() * 0.5));
		Vec3 to = front.subtract(t.position());
		double d = to.length();
		if (d < 0.9) {
			t.setDeltaMovement(t.getDeltaMovement().scale(0.2));
			MokuAbilities.sync(t);
			release(c, t);
			return false;
		}
		double speed = Math.min(cfg.blowPullSpeed, d * 0.45) * MokuAbilities.resist(t);
		Vec3 v = to.scale(speed / d);
		t.setDeltaMovement(v.x, v.y + 0.06, v.z);   // +0,06 : compense un peu la gravité
		MokuAbilities.sync(t);
		t.resetFallDistance();
		MokuFx.arm(c.level, hand, MokuFx.center(t));
		MokuFx.coil(c.level, t, c.pullAge, 4);
		return true;
	}

	/** La fumée relâche la cible : elle reste un instant engourdie. */
	private static void release(Cast c, LivingEntity t) {
		if (t.isAlive()) {
			t.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 20, 1, false, false, true));
			MokuFx.puff(c.level, ParticleTypes.WHITE_SMOKE, MokuFx.center(t), 8, 0.35, 0.02);
		}
	}

	static void forget(UUID id) {
		CASTS.remove(id);
	}

	static void cleanupAll() {
		CASTS.clear();
	}
}
