package minepiece.noah.ability.moku;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * C — White Snake. Des serpents de fumée (un par cible, jusqu'à snakeCount) jaillissent du corps du joueur, ondulent vers
 * les ennemis proches les plus en face, s'enroulent autour d'eux et les immobilisent quelques secondes en les étouffant.
 */
final class WhiteSnake {
	private static final List<Snake> SNAKES = new ArrayList<>();
	private static final Vec3 UP = new Vec3(0, 1, 0);
	/** Points du corps du serpent gardés en mémoire (longueur de la traînée). */
	private static final int BODY = 9;

	private WhiteSnake() {}

	private static final class Snake {
		final ServerPlayer owner;
		final ServerLevel level;
		final LivingEntity target;
		final float damage;
		final float tickDamage;
		final double phase;
		final ArrayDeque<Vec3> body = new ArrayDeque<>();
		/** Position de la tête sans l'ondulation. */
		Vec3 base;
		Vec3 vel;
		int age;
		/** Ticks passés enroulé autour de la cible (-1 : encore en vol). */
		int bound = -1;

		Snake(ServerPlayer owner, ServerLevel level, LivingEntity target, Vec3 start, Vec3 vel, double phase) {
			this.owner = owner;
			this.level = level;
			this.target = target;
			this.base = start;
			this.vel = vel;
			this.phase = phase;
			MokuConfig cfg = MokuConfig.get();
			this.damage = MokuAbilities.damage(owner, cfg.snakeDamage);
			this.tickDamage = MokuAbilities.damage(owner, cfg.snakeTickDamage);
		}
	}

	static boolean cast(ServerPlayer p, ServerLevel level) {
		MokuConfig cfg = MokuConfig.get();
		List<LivingEntity> targets = pick(p, level, cfg.snakeRange, cfg.snakeCount);
		if (targets.isEmpty()) {
			p.sendSystemMessage(Component.literal("§7White Snake : aucun ennemi à portée."), true);
			return false;
		}
		Vec3 look = p.getLookAngle();
		Vec3 right = look.cross(UP);
		right = right.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : right.normalize();
		Vec3 chest = p.getEyePosition().add(0, -0.5, 0);
		double mid = (targets.size() - 1) * 0.5;
		for (int i = 0; i < targets.size(); i++) {
			double off = i - mid;
			Vec3 start = chest.add(right.scale(off * 0.45));
			Vec3 v = look.scale(0.6).add(0, 0.35, 0).add(right.scale(off * 0.5)).normalize().scale(cfg.snakeSpeed);
			SNAKES.add(new Snake(p, level, targets.get(i), start, v, i * 2.1));
		}
		MokuFx.puff(level, ParticleTypes.CLOUD, chest, 16, 0.4, 0.05);
		MokuFx.sound(level, chest, SoundEvents.BREEZE_WHIRL, 1.2F, 0.6F);
		MokuFx.sound(level, chest, SoundEvents.FIRE_EXTINGUISH, 0.8F, 0.6F);
		return true;
	}

	/** Les ennemis visibles à portée, en priorité ceux qui sont proches et devant le joueur. */
	private static List<LivingEntity> pick(ServerPlayer p, ServerLevel level, double range, int count) {
		Vec3 eye = p.getEyePosition();
		Vec3 look = p.getLookAngle();
		List<LivingEntity> found = new ArrayList<>();
		for (LivingEntity e : MokuAbilities.targets(p, level, p.getBoundingBox().inflate(range))) {
			Vec3 c = MokuFx.center(e);
			if (c.distanceTo(eye) > range) {
				continue;
			}
			if (level.clip(new ClipContext(eye, c, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() != HitResult.Type.MISS) {
				continue;   // derrière un mur
			}
			found.add(e);
		}
		found.sort(Comparator.comparingDouble(e -> {
			Vec3 to = MokuFx.center(e).subtract(eye);
			double d = to.length();
			double cos = d < 1.0E-4 ? 1.0 : to.scale(1.0 / d).dot(look);
			return d * (2.0 - cos);
		}));
		return found.size() > count ? new ArrayList<>(found.subList(0, count)) : found;
	}

	static void tick() {
		if (SNAKES.isEmpty()) {
			return;
		}
		MokuConfig cfg = MokuConfig.get();
		int maxTravel = (int) (cfg.snakeRange / cfg.snakeSpeed * 2.5) + 10;
		for (Iterator<Snake> it = SNAKES.iterator(); it.hasNext();) {
			Snake s = it.next();
			s.age++;
			LivingEntity t = s.target;
			boolean targetGone = !t.isAlive() || t.isRemoved() || t.level() != s.level;
			if (!MokuAbilities.active(s.owner, s.level) || targetGone || (s.bound < 0 && s.age > maxTravel)) {
				dissipate(s);
				it.remove();
				continue;
			}
			if (s.bound < 0) {
				travel(s, cfg);
			} else if (!hold(s, cfg)) {
				dissipate(s);
				it.remove();
			}
		}
	}

	/** Le serpent ondule vers sa cible ; il s'enroule autour d'elle en l'atteignant. */
	private static void travel(Snake s, MokuConfig cfg) {
		LivingEntity t = s.target;
		Vec3 goal = MokuFx.center(t);
		Vec3 to = goal.subtract(s.base);
		double d = to.length();
		if (d < 0.9 + t.getBbWidth() * 0.5) {
			bind(s);
			return;
		}
		double homing = Math.min(0.85, 0.3 + s.age * 0.04);
		s.vel = s.vel.normalize().scale(1.0 - homing).add(to.scale(homing / d)).normalize().scale(Math.min(cfg.snakeSpeed, d));
		s.base = s.base.add(s.vel);
		Vec3 perp = s.vel.cross(UP);
		perp = perp.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : perp.normalize();
		Vec3 head = s.base.add(perp.scale(Math.sin(s.age * 0.8 + s.phase) * 0.3));
		s.body.addFirst(head);
		while (s.body.size() > BODY) {
			s.body.removeLast();
		}
		// tête plus dense, corps en filet de fumée
		MokuFx.puff(s.level, ParticleTypes.CLOUD, head, 2, 0.1, 0.005);
		for (Vec3 b : s.body) {
			MokuFx.puff(s.level, ParticleTypes.WHITE_SMOKE, b, 1, 0.05, 0.003);
		}
		if (s.age % 4 == 0) {
			MokuFx.sound(s.level, head, SoundEvents.BREEZE_IDLE_AIR, 0.5F, 1.6F);
		}
	}

	private static void bind(Snake s) {
		LivingEntity t = s.target;
		s.bound = 0;
		MokuAbilities.hurt(s.level, s.owner, t, s.damage);
		t.setDeltaMovement(Vec3.ZERO);
		MokuAbilities.sync(t);
		Vec3 at = MokuFx.center(t);
		MokuFx.puff(s.level, ParticleTypes.CLOUD, at, 14, 0.4, 0.04);
		MokuFx.sound(s.level, at, SoundEvents.BREEZE_DEFLECT, 1.0F, 0.6F);
		MokuFx.sound(s.level, at, SoundEvents.FIRE_EXTINGUISH, 0.7F, 1.0F);
	}

	/** Cible ligotée : immobilisée, étouffée une fois par seconde. Renvoie false à la fin. */
	private static boolean hold(Snake s, MokuConfig cfg) {
		LivingEntity t = s.target;
		s.bound++;
		if (s.bound > cfg.snakeBindTicks) {
			return false;
		}
		Vec3 v = t.getDeltaMovement();
		t.setDeltaMovement(0, Math.min(0.0, v.y), 0);
		MokuAbilities.sync(t);
		if (t instanceof Mob mob) {
			mob.getNavigation().stop();
		}
		if (s.bound % 10 == 1) {
			t.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 15, 6, false, false, true));
		}
		if (s.bound % 20 == 0) {
			MokuAbilities.hurt(s.level, s.owner, t, s.tickDamage);
		}
		MokuFx.coil(s.level, t, s.bound, 6);
		if (s.bound % 3 == 0) {
			MokuFx.puff(s.level, ParticleTypes.CLOUD, t.position().add(0, t.getBbHeight() + 0.15, 0), 1, 0.15, 0.005);
		}
		return true;
	}

	private static void dissipate(Snake s) {
		Vec3 at = s.bound >= 0 ? MokuFx.center(s.target) : (s.body.isEmpty() ? s.base : s.body.peekFirst());
		MokuFx.puff(s.level, ParticleTypes.POOF, at, 8, 0.35, 0.03);
	}

	static void forget(UUID id) {
		SNAKES.removeIf(s -> s.owner.getUUID().equals(id));
	}

	static void cleanupAll() {
		SNAKES.clear();
	}
}
