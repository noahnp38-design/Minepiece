package minepiece.noah.ability.moku;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import minepiece.noah.ability.goro.GoroFx;
import minepiece.noah.ability.zushi.ZushiDisplay;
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
 * W — White Blow. Élan (MokuPose.BLOW_WIND ticks) : le bras recule, la fumée s'enroule autour et rentre dans la main.
 * Puis le bras se change en fumée et s'étire droit devant (direction visée) : un vrai bras de fumée 3D (chaîne de
 * bouffées) terminé par un poing de fumée 3D. Le poing frappe la première créature sur sa route (bouffée d'impact,
 * secousse), l'empoigne et la tire jusqu'au joueur. S'il touche un mur ou atteint sa portée, le bras se rétracte.
 */
final class WhiteBlow {
	private static final Map<UUID, Cast> CASTS = new HashMap<>();
	/** Écart entre deux bouffées du bras (blocs). */
	private static final double SPACING = 0.8;
	/** Distance à la main où commencent le poing et le bras de fumée 3D (la traînée de particules comble l'écart). */
	private static final double START = 1.3;

	private WhiteBlow() {}

	private static final class Cast {
		final ServerPlayer owner;
		final ServerLevel level;
		final float damage;
		final MokuFx.Chain arm;
		Vec3 dir;
		ZushiDisplay fist;
		/** Longueur actuelle du bras (blocs). */
		double length;
		boolean retracting;
		/** Cible saisie, tirée vers le joueur. */
		LivingEntity grabbed;
		int pullAge;
		int age;

		Cast(ServerPlayer owner, ServerLevel level, float damage) {
			this.owner = owner;
			this.level = level;
			this.damage = damage;
			this.arm = new MokuFx.Chain(level, 18);
		}
	}

	static boolean cast(ServerPlayer p, ServerLevel level) {
		if (CASTS.containsKey(p.getUUID())) {
			return false;
		}
		CASTS.put(p.getUUID(), new Cast(p, level, MokuAbilities.damage(p, MokuConfig.get().blowDamage)));
		MokuPose.set(p, MokuPose.BLOW);
		MokuFx.sound(level, p.position(), SoundEvents.BREEZE_INHALE, 0.9F, 1.3F);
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
			MokuFx.caster(p);
			if (!MokuAbilities.active(p, c.level) || c.age > 200) {
				end(c, false);
				it.remove();
				continue;
			}
			Vec3 hand = GoroFx.handForward(p);
			if (c.age <= MokuPose.BLOW_WIND) {
				windup(c, hand);
				continue;
			}
			if (c.grabbed != null) {
				if (!pull(c, hand, cfg)) {
					end(c, true);
					it.remove();
				}
				continue;
			}
			if (!c.retracting) {
				double prev = c.length;
				c.length = Math.min(cfg.blowRange, c.length + cfg.blowSpeed);
				// premier allongement : on teste depuis la main (un ennemi collé au joueur est touché aussi)
				Vec3 a = hand.add(c.dir.scale(prev <= START + 1.0E-6 ? 0.0 : prev));
				Vec3 b = hand.add(c.dir.scale(c.length));
				BlockHitResult bh = c.level.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
				Vec3 end = bh.getType() == HitResult.Type.BLOCK ? bh.getLocation() : b;
				LivingEntity hit = firstHit(c, a, end, cfg.blowHitRadius);
				if (hit != null) {
					grab(c, hit);
					draw(c, hand, MokuFx.center(hit));
					continue;
				}
				if (bh.getType() == HitResult.Type.BLOCK) {
					// le poing s'écrase contre le mur et se rétracte
					c.length = Math.max(0.5, hand.distanceTo(end));
					MokuFx.burst(c.level, end, 10, 0.25, false);
					MokuFx.sound(c.level, end, SoundEvents.WIND_CHARGE_BURST.value(), 0.7F, 1.2F);
					MokuFx.shake(c.level, end, 12, 1, 4);
					c.retracting = true;
				} else if (c.length >= cfg.blowRange) {
					c.retracting = true;
				}
			} else {
				c.length -= cfg.blowSpeed * 1.4;
				if (c.length <= START) {
					end(c, false);
					it.remove();
					continue;
				}
			}
			draw(c, hand, hand.add(c.dir.scale(c.length)));
		}
		MokuFx.caster(null);
	}

	/** Élan : la fumée s'enroule autour du bras et rentre dans la main, puis le bras part (poing de fumée 3D). */
	private static void windup(Cast c, Vec3 hand) {
		ServerPlayer p = c.owner;
		Vec3 shoulder = GoroFx.shoulder(p, true);
		MokuFx.helix(c.level, shoulder, hand, 0.28, c.age, 6);
		MokuFx.charge(c.level, hand, 1.4, 6, false);
		MokuFx.trail(c.level, hand, 2, 0.12);
		if (c.age == MokuPose.BLOW_WIND) {
			c.dir = p.getLookAngle();
			c.length = START;   // le poing naît devant la main (à la 1re personne il ne cache pas tout l'écran)
			c.fist = MokuFx.model(c.level, "moku_fist", hand.add(c.dir.scale(START)), MokuFx.yawOf(c.dir), MokuFx.pitchOf(c.dir), 0.6, 2);
			c.fist.scaleTo(1.2, 0.0, 3);
			MokuFx.burst(c.level, hand, 8, 0.18, false);
			MokuFx.sound(c.level, hand, SoundEvents.BREEZE_SHOOT, 1.0F, 0.7F);
			MokuFx.sound(c.level, hand, SoundEvents.PLAYER_ATTACK_STRONG, 0.8F, 0.8F);
		}
	}

	/** Bras de fumée de la main jusqu'au poing : bouffées 3D qui grossissent vers le poing, traînée, volutes. */
	private static void draw(Cast c, Vec3 hand, Vec3 fist) {
		Vec3 d = fist.subtract(hand);
		double len = d.length();
		int n = (int) Math.floor(len / SPACING);
		List<Vec3> points = new ArrayList<>(n);
		for (int i = 1; i <= n; i++) {
			if (i * SPACING >= START) {   // rien de solide tout près de la main (vue à la 1re personne)
				points.add(hand.add(d.scale(i * SPACING / Math.max(len, 1.0E-4))));
			}
		}
		c.arm.update(points, i -> 0.75 + 0.3 * Math.min(1.0, i / 8.0));
		if (c.fist != null) {
			Vec3 face = len > 1.0E-3 ? d : c.dir;
			c.fist.move(fist, MokuFx.yawOf(face), MokuFx.pitchOf(face));
		}
		MokuFx.line(c.level, ModParticles.MOKU_TRAIL, hand, fist, 0.7, 0.1);
		// le vrai bras est devenu fumée (caché côté client) : un flot de fumée part de l'épaule jusqu'au bras 3D
		Vec3 shoulder = GoroFx.shoulder(c.owner, true);
		Vec3 armStart = len > START ? hand.add(d.scale(START / len)) : fist;
		MokuFx.line(c.level, ModParticles.MOKU_SMOKE, shoulder, armStart, 0.45, 0.07);
		MokuFx.smoke(c.level, fist, 1, 0.2, 0.01);
		if (c.age % 2 == 0) {
			MokuFx.velocity(c.level, ModParticles.MOKU_WISP, fist, d.normalize().scale(-0.08), false);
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

	/** Le poing frappe et empoigne : bouffée d'impact, secousse, le poing grossit autour de la cible. */
	private static void grab(Cast c, LivingEntity t) {
		MokuAbilities.hurt(c.level, c.owner, t, c.damage);
		c.grabbed = t;
		c.pullAge = 0;
		Vec3 at = MokuFx.center(t);
		MokuFx.burst(c.level, at, 18, 0.35, false);
		MokuFx.smoke(c.level, at, 4, 0.35, 0.03);
		if (c.fist != null) {
			c.fist.scaleTo(1.75, 0.0, 3);
		}
		MokuFx.shake(c.level, at, 18, 2, 6);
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
		draw(c, hand, MokuFx.center(t));
		MokuFx.coil(c.level, t, c.pullAge, 3);
		return true;
	}

	/** La fumée relâche la cible : elle reste un instant engourdie. */
	private static void release(Cast c, LivingEntity t) {
		if (t.isAlive()) {
			t.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 20, 1, false, false, true));
			MokuFx.burst(c.level, MokuFx.center(t), 10, 0.2, false);
		}
	}

	/** Fin : le bras et le poing se dissipent en fumée, le bras du joueur se reforme. */
	private static void end(Cast c, boolean burst) {
		if (burst) {
			c.arm.burst();
		} else {
			c.arm.dissolve(5);
		}
		if (c.fist != null) {
			Vec3 at = c.fist.entity() != null ? c.fist.entity().position() : null;
			if (at != null) {
				MokuFx.burst(c.level, at, burst ? 12 : 6, 0.2, false);
			}
			c.fist.remove();
			c.fist = null;
		}
		MokuPose.clear(c.owner, MokuPose.BLOW);
	}

	static void forget(UUID id) {
		Cast c = CASTS.remove(id);
		if (c != null) {
			c.arm.remove();
			if (c.fist != null) {
				c.fist.remove();
			}
			MokuPose.clear(c.owner, MokuPose.BLOW);
		}
	}

	static void cleanupAll() {
		for (Cast c : CASTS.values()) {
			c.arm.remove();
			if (c.fist != null) {
				c.fist.remove();
			}
		}
		CASTS.clear();
	}
}
