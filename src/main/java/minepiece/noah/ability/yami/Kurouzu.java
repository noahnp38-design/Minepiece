package minepiece.noah.ability.yami;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.ability.goro.GoroFx;
import minepiece.noah.ability.goro.GoroPose;
import minepiece.noah.particle.ModParticles;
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
 * W — Kurouzu (« Vortex noir »). Élan (WIND ticks) : le bras se tend, les ténèbres s'enroulent autour de la main.
 * Puis un vortex de ténèbres part de la main dans la direction visée : la première créature visée (tolérance de visée)
 * est aspirée jusqu'au joueur, les créatures proches du vortex sont attirées elles aussi, plus faiblement.
 * Arrivée à la main, la cible est saisie : dégâts, ralentissement, et son fruit est SCELLÉ (YamiSeal) — un Logia saisi
 * redevient de chair. Sans cible, le vortex balaie la ligne de visée et se dissipe.
 */
final class Kurouzu {
	private static final Map<UUID, Cast> CASTS = new HashMap<>();
	/** Élan avant le départ du vortex (ticks). */
	static final int WIND = 6;
	/** Distance à la main à laquelle la cible est saisie. */
	private static final double GRAB_DIST = 1.7;

	private Kurouzu() {}

	private static final class Cast {
		final ServerPlayer owner;
		final ServerLevel level;
		final float damage;
		LivingEntity target;
		/** Vortex sans cible : longueur actuelle (le vortex balaie la ligne puis se dissipe). */
		double reach;
		Vec3 dir;
		int pullAge;
		int age;

		Cast(ServerPlayer owner, ServerLevel level, float damage) {
			this.owner = owner;
			this.level = level;
			this.damage = damage;
		}
	}

	static boolean cast(ServerPlayer p, ServerLevel level) {
		if (CASTS.containsKey(p.getUUID())) {
			return false;
		}
		CASTS.put(p.getUUID(), new Cast(p, level, YamiAbilities.damage(p, YamiConfig.get().kurouzuDamage)));
		GoroPose.set(p, GoroPose.ARM_FORWARD);
		YamiFx.sound(level, p.position(), SoundEvents.WARDEN_SONIC_CHARGE, 0.7F, 1.7F);
		return true;
	}

	static void tick() {
		if (CASTS.isEmpty()) {
			return;
		}
		YamiConfig cfg = YamiConfig.get();
		for (Cast c : List.copyOf(CASTS.values())) {
			if (CASTS.get(c.owner.getUUID()) != c) {
				continue;
			}
			c.age++;
			ServerPlayer p = c.owner;
			YamiFx.caster(p);
			try {
				if (!YamiAbilities.active(p, c.level) || c.age > 120) {
					end(c);
					CASTS.remove(c.owner.getUUID(), c);
					continue;
				}
				Vec3 hand = GoroFx.handForward(p);
				if (c.age <= WIND) {
					// les ténèbres s'enroulent autour de la main
					YamiFx.charge(c.level, hand, 1.2, 4, false);
					YamiFx.vortex(c.level, hand, 0.5, 0.2, 3, c.age * 0.8, false);
					if (c.age == WIND) {
						launch(c, hand, cfg);
					}
					continue;
				}
				if (c.target != null) {
					if (!pull(c, hand, cfg)) {
						end(c);
						CASTS.remove(c.owner.getUUID(), c);
					}
					continue;
				}
				// sans cible : le vortex balaie la ligne de visée puis se dissipe
				double prev = c.reach;
				c.reach = Math.min(cfg.kurouzuRange, c.reach + 2.2);
				Vec3 a = hand.add(c.dir.scale(prev)), b = hand.add(c.dir.scale(c.reach));
				YamiFx.helix(c.level, a, b, 0.45, c.age, (int) Math.ceil((c.reach - prev) * 2));
				if (c.reach >= cfg.kurouzuRange) {
					YamiFx.dark(c.level, b, 6, 0.3, 0.02, false);
					end(c);
					CASTS.remove(c.owner.getUUID(), c);
				}
			} finally {
				YamiFx.caster(null);
			}
		}
	}

	/** Fin de l'élan : on cherche la cible visée. */
	private static void launch(Cast c, Vec3 hand, YamiConfig cfg) {
		ServerPlayer p = c.owner;
		Vec3 eye = p.getEyePosition();
		c.dir = p.getLookAngle();
		Vec3 far = eye.add(c.dir.scale(cfg.kurouzuRange));
		BlockHitResult bh = c.level.clip(new ClipContext(eye, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		Vec3 end = bh.getType() == HitResult.Type.BLOCK ? bh.getLocation() : far;
		c.target = firstAimed(c, eye, end, cfg.kurouzuAimRadius);
		YamiFx.sound(c.level, hand, SoundEvents.WARDEN_SONIC_BOOM, 0.45F, 1.8F);
		YamiFx.shake(c.level, hand, 8, 1, 4);
		if (c.target != null) {
			YamiFx.sound(c.level, c.target.position(), SoundEvents.SCULK_CATALYST_BLOOM, 1.0F, 0.7F);
			YamiFx.dark(c.level, YamiAbilities.center(c.target), 10, 0.35, 0.03, false);
		} else {
			// le vortex part quand même et se dissipe au bout de la ligne
			c.reach = 0.0;
		}
	}

	/** Première créature dont la boîte (élargie de "radius") croise le segment a -> b : la plus proche de a. */
	private static LivingEntity firstAimed(Cast c, Vec3 a, Vec3 b, double radius) {
		AABB box = new AABB(a, b).inflate(radius + 1.0);
		LivingEntity best = null;
		double bestD = Double.MAX_VALUE;
		for (LivingEntity e : YamiAbilities.targets(c.owner, c.level, box)) {
			var hit = e.getBoundingBox().inflate(radius).clip(a, b);
			if (hit.isEmpty() && !e.getBoundingBox().inflate(radius).contains(a)) {
				continue;
			}
			double d = hit.map(a::distanceToSqr).orElse(0.0);
			if (d < bestD) {
				bestD = d;
				best = e;
			}
		}
		return best;
	}

	/** Traction de la cible vers la main ; renvoie faux quand c'est terminé (saisie ou cible perdue). */
	private static boolean pull(Cast c, Vec3 hand, YamiConfig cfg) {
		LivingEntity t = c.target;
		if (!t.isAlive() || t.level() != c.level) {
			return false;
		}
		c.pullAge++;
		Vec3 center = YamiAbilities.center(t);
		Vec3 to = hand.subtract(center);
		double dist = to.length();
		// vortex de ténèbres de la main à la cible
		YamiFx.helix(c.level, hand, center, 0.55, c.age, (int) Math.min(40, Math.ceil(dist * 2.2)));
		if (c.age % 2 == 0) {
			YamiFx.vortex(c.level, center, 0.9, t.getBbHeight() * 0.6, 4, c.age * 0.7, false);
		}
		if (dist <= GRAB_DIST || c.pullAge > cfg.kurouzuPullTicks) {
			grab(c, t, cfg);
			return false;
		}
		// la cible est aspirée (accélère en approchant de la main)
		double speed = Math.min(cfg.kurouzuPullSpeed, 0.35 + c.pullAge * 0.12) * YamiAbilities.resist(t);
		Vec3 v = to.normalize().scale(Math.min(speed, dist - GRAB_DIST + 0.2));
		t.setDeltaMovement(v);
		t.resetFallDistance();
		YamiAbilities.sync(t);
		// les créatures proches du vortex sont attirées elles aussi, plus faiblement
		if (cfg.kurouzuSideRadius > 0 && c.pullAge % 2 == 0) {
			for (LivingEntity e : YamiAbilities.targets(c.owner, c.level, t.getBoundingBox().inflate(cfg.kurouzuSideRadius))) {
				if (e == t) {
					continue;
				}
				Vec3 d = hand.subtract(YamiAbilities.center(e));
				if (d.lengthSqr() < 4.0) {
					continue;
				}
				e.setDeltaMovement(e.getDeltaMovement().scale(0.6).add(d.normalize().scale(0.25 * YamiAbilities.resist(e))));
				YamiAbilities.sync(e);
			}
		}
		return true;
	}

	/** La cible arrive dans la main : étranglée par les ténèbres, son fruit est scellé. */
	private static void grab(Cast c, LivingEntity t, YamiConfig cfg) {
		t.setDeltaMovement(Vec3.ZERO);
		YamiAbilities.sync(t);
		YamiAbilities.hurt(c.level, c.owner, t, c.damage);
		// la cible reste dans la main : pas de recul après l'étranglement
		t.setDeltaMovement(Vec3.ZERO);
		YamiAbilities.sync(t);
		YamiAbilities.seal(t, cfg.kurouzuSealTicks, c.owner);
		t.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 2, false, true, true));
		if (t instanceof ServerPlayer) {
			t.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 50, 0, false, false, true));
		}
		Vec3 at = YamiAbilities.center(t);
		YamiFx.dark(c.level, at, 16, 0.4, 0.06, false);
		YamiFx.spark(c.level, at, 12, 0.35, 0.08, false);
		YamiFx.circle(c.level, ModParticles.YAMI_DARK, at, 0.6, 12, 0.0, 0.12, false);
		YamiFx.sound(c.level, at, SoundEvents.WARDEN_ATTACK_IMPACT, 1.0F, 0.8F);
		YamiFx.shake(c.level, at, 10, 2, 6);
		YamiAbilities.addStock(c.owner, 1.0);
	}

	private static void end(Cast c) {
		if (GoroPose.pose(c.owner) == GoroPose.ARM_FORWARD) {
			GoroPose.clear(c.owner);
		}
	}

	/** Renvoie vrai si une technique était en cours (pose à retirer). */
	static boolean forget(UUID id) {
		return CASTS.remove(id) != null;
	}

	static void cleanupAll() {
		CASTS.clear();
	}
}
