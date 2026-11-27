package minepiece.noah.ability.moku;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.ability.goro.GoroFx;
import minepiece.noah.ability.zushi.ZushiDisplay;
import minepiece.noah.particle.ModParticles;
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
 * C — White Snake. Tourbillon (MokuPose.SNAKE_WIND ticks) : la fumée s'enroule autour des deux bras. Puis un serpent de
 * fumée par cible (jusqu'à snakeCount) jaillit des mains, en alternance : tête de serpent 3D (gueule ouverte) et corps
 * de bouffées 3D qui suit sa trajectoire. Les serpents ondulent vers les ennemis visibles les plus proches et les plus
 * en face, puis s'enroulent autour d'eux (le corps forme une spirale de fumée qui tourne, la tête au-dessus) : la cible
 * est immobilisée quelques secondes et étouffée.
 */
final class WhiteSnake {
	private static final List<Snake> SNAKES = new ArrayList<>();
	/** Lancers en attente (pendant le tourbillon des bras), par joueur. */
	private static final Map<UUID, Pending> PENDING = new HashMap<>();
	private static final Vec3 UP = new Vec3(0, 1, 0);
	/** Bouffées du corps d'un serpent. */
	private static final int BODY = 7;
	/** Écart (en ticks d'historique) entre deux bouffées du corps. */
	private static final int GAP = 2;
	/** Ticks pour s'enrouler autour de la cible. */
	private static final int WRAP = 6;

	private WhiteSnake() {}

	private static final class Pending {
		final ServerPlayer owner;
		final ServerLevel level;
		final List<LivingEntity> targets;
		int age;

		Pending(ServerPlayer owner, ServerLevel level, List<LivingEntity> targets) {
			this.owner = owner;
			this.level = level;
			this.targets = targets;
		}
	}

	private static final class Snake {
		final ServerPlayer owner;
		final ServerLevel level;
		final LivingEntity target;
		final float damage;
		final float tickDamage;
		final double phase;
		final ArrayDeque<Vec3> history = new ArrayDeque<>();
		final MokuFx.Chain body;
		final ZushiDisplay head;
		/** Position de la tête sans l'ondulation. */
		Vec3 base;
		Vec3 headPos;
		Vec3 vel;
		int age;
		/** Ticks passés enroulé autour de la cible (-1 : encore en vol). */
		int bound = -1;

		Snake(ServerPlayer owner, ServerLevel level, LivingEntity target, Vec3 start, Vec3 vel, double phase) {
			this.owner = owner;
			this.level = level;
			this.target = target;
			this.base = start;
			this.headPos = start;
			this.vel = vel;
			this.phase = phase;
			MokuConfig cfg = MokuConfig.get();
			this.damage = MokuAbilities.damage(owner, cfg.snakeDamage);
			this.tickDamage = MokuAbilities.damage(owner, cfg.snakeTickDamage);
			this.body = new MokuFx.Chain(level, BODY);
			this.head = MokuFx.model(level, "moku_snake_head", start, MokuFx.yawOf(vel), MokuFx.pitchOf(vel), 0.4, 2);
			this.head.scaleTo(1.05, 0.0, 4);
		}
	}

	static boolean cast(ServerPlayer p, ServerLevel level) {
		if (PENDING.containsKey(p.getUUID())) {
			return false;
		}
		MokuConfig cfg = MokuConfig.get();
		List<LivingEntity> targets = pick(p, level, cfg.snakeRange, cfg.snakeCount);
		if (targets.isEmpty()) {
			p.sendSystemMessage(Component.literal("§7White Snake : aucun ennemi à portée."), true);
			return false;
		}
		PENDING.put(p.getUUID(), new Pending(p, level, targets));
		MokuPose.set(p, MokuPose.SNAKE);
		MokuFx.sound(level, p.position(), SoundEvents.BREEZE_WHIRL, 1.2F, 0.6F);
		MokuFx.sound(level, p.position(), SoundEvents.BREEZE_INHALE, 0.8F, 0.8F);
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
		if (!PENDING.isEmpty()) {
			for (Iterator<Pending> it = PENDING.values().iterator(); it.hasNext();) {
				Pending w = it.next();
				w.age++;
				MokuFx.caster(w.owner);
				if (!MokuAbilities.active(w.owner, w.level)) {
					MokuPose.clear(w.owner, MokuPose.SNAKE);
					it.remove();
					continue;
				}
				windup(w);
				if (w.age >= MokuPose.SNAKE_WIND) {
					launch(w);
					it.remove();
				}
			}
		}
		MokuFx.caster(null);
		if (SNAKES.isEmpty()) {
			return;
		}
		MokuConfig cfg = MokuConfig.get();
		int maxTravel = (int) (cfg.snakeRange / cfg.snakeSpeed * 2.5) + 10;
		for (Iterator<Snake> it = SNAKES.iterator(); it.hasNext();) {
			Snake s = it.next();
			s.age++;
			MokuFx.caster(s.owner);
			LivingEntity t = s.target;
			boolean targetGone = !t.isAlive() || t.isRemoved() || t.level() != s.level;
			if (!MokuAbilities.active(s.owner, s.level) || targetGone || (s.bound < 0 && s.age > maxTravel)) {
				dissipate(s);
				it.remove();
				releasePose(s.owner);
				continue;
			}
			if (s.bound < 0) {
				travel(s, cfg);
			} else if (!hold(s, cfg)) {
				dissipate(s);
				it.remove();
				releasePose(s.owner);
			}
		}
		MokuFx.caster(null);
	}

	/** Mains (droite ou gauche) du joueur, bras tendus. */
	private static Vec3 hand(ServerPlayer p, boolean right) {
		return GoroFx.shoulder(p, right).add(p.getLookAngle().scale(0.72));
	}

	/** Tourbillon : la fumée s'enroule autour des deux bras et rentre dans les mains. */
	private static void windup(Pending w) {
		ServerPlayer p = w.owner;
		for (boolean right : new boolean[] {true, false}) {
			Vec3 h = hand(p, right);
			MokuFx.helix(w.level, GoroFx.shoulder(p, right), h, 0.3, w.age + (right ? 0 : 7), 5);
			MokuFx.charge(w.level, h, 1.2, 3, false);
		}
	}

	/** Les serpents jaillissent des mains, en alternance. */
	private static void launch(Pending w) {
		ServerPlayer p = w.owner;
		MokuConfig cfg = MokuConfig.get();
		Vec3 look = p.getLookAngle();
		Vec3 right = look.cross(UP);
		right = right.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : right.normalize();
		double mid = (w.targets.size() - 1) * 0.5;
		for (int i = 0; i < w.targets.size(); i++) {
			LivingEntity t = w.targets.get(i);
			if (!t.isAlive() || t.isRemoved()) {
				continue;
			}
			double off = i - mid;
			Vec3 start = hand(p, i % 2 == 0).add(look.scale(1.1));   // devant la main : la tête ne passe pas devant la caméra
			Vec3 v = look.scale(0.6).add(0, 0.35, 0).add(right.scale(off * 0.6)).normalize().scale(cfg.snakeSpeed);
			SNAKES.add(new Snake(p, w.level, t, start, v, i * 2.1));
			MokuFx.burst(w.level, start, 6, 0.15, false);
		}
		MokuFx.sound(w.level, p.position(), SoundEvents.BREEZE_SHOOT, 1.0F, 0.6F);
		MokuFx.sound(w.level, p.position(), SoundEvents.FIRE_EXTINGUISH, 0.8F, 0.6F);
		if (!hasSnakes(p)) {
			MokuPose.clear(p, MokuPose.SNAKE);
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
		Vec3 headPos = s.base.add(perp.scale(Math.sin(s.age * 0.8 + s.phase) * 0.35)).add(0, Math.cos(s.age * 0.6 + s.phase) * 0.15, 0);
		Vec3 facing = headPos.subtract(s.headPos);
		s.headPos = headPos;
		s.history.addFirst(headPos);
		while (s.history.size() > BODY * GAP + 2) {
			s.history.removeLast();
		}
		s.head.move(headPos, MokuFx.yawOf(facing.lengthSqr() > 1.0E-6 ? facing : s.vel), MokuFx.pitchOf(facing.lengthSqr() > 1.0E-6 ? facing : s.vel));
		s.body.update(bodyPoints(s), i -> 0.95 - i * 0.07);
		MokuFx.trail(s.level, headPos, 2, 0.12);
		if (s.age % 2 == 0) {
			MokuFx.velocity(s.level, ModParticles.MOKU_WISP, headPos, s.vel.scale(-0.2), false);
		}
		if (s.age % 4 == 0) {
			MokuFx.sound(s.level, headPos, SoundEvents.BREEZE_IDLE_AIR, 0.5F, 1.6F);
		}
	}

	/** Points du corps : l'historique de la tête, une bouffée tous les GAP ticks. */
	private static List<Vec3> bodyPoints(Snake s) {
		List<Vec3> pts = new ArrayList<>();
		int i = 0;
		for (Vec3 p : s.history) {
			if (i > 0 && i % GAP == 0) {
				pts.add(p);
			}
			i++;
		}
		return pts;
	}

	private static void bind(Snake s) {
		LivingEntity t = s.target;
		s.bound = 0;
		MokuAbilities.hurt(s.level, s.owner, t, s.damage);
		t.setDeltaMovement(Vec3.ZERO);
		MokuAbilities.sync(t);
		Vec3 at = MokuFx.center(t);
		MokuFx.burst(s.level, at, 16, 0.3, false);
		MokuFx.shake(s.level, at, 10, 1, 4);
		MokuFx.sound(s.level, at, SoundEvents.BREEZE_DEFLECT, 1.0F, 0.6F);
		MokuFx.sound(s.level, at, SoundEvents.FIRE_EXTINGUISH, 0.7F, 1.0F);
	}

	/** Cible ligotée : le corps s'enroule en spirale qui tourne, la tête au-dessus ; immobilisée, étouffée. */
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
			MokuFx.burst(s.level, MokuFx.center(t), 6, 0.15, false);
		}
		// spirale autour de la cible (s'enroule en WRAP ticks depuis la trajectoire)
		double radius = t.getBbWidth() * 0.6 + 0.4;
		double h = t.getBbHeight();
		float wrap = Math.min(1.0F, s.bound / (float) WRAP);
		List<Vec3> trailing = bodyPoints(s);
		List<Vec3> pts = new ArrayList<>(BODY);
		for (int i = 0; i < BODY; i++) {
			double a = s.bound * 0.3 + s.phase + i * 0.95;
			double y = t.getY() + 0.15 + (1.0 - i / (double) (BODY - 1)) * h * 0.85;
			Vec3 coil = new Vec3(t.getX() + Math.cos(a) * radius, y, t.getZ() + Math.sin(a) * radius);
			Vec3 from = i < trailing.size() ? trailing.get(i) : coil;
			pts.add(from.lerp(coil, wrap));
		}
		s.body.update(pts, i -> 0.8 - i * 0.05);
		// tête au-dessus, qui tourne et regarde la cible
		double ha = s.bound * 0.3 + s.phase - 0.95;
		Vec3 headCoil = new Vec3(t.getX() + Math.cos(ha) * radius * 0.8, t.getY() + h + 0.35, t.getZ() + Math.sin(ha) * radius * 0.8);
		Vec3 headPos = s.headPos.lerp(headCoil, wrap);
		Vec3 look = t.getEyePosition().subtract(headPos);
		s.head.move(headPos, MokuFx.yawOf(look), MokuFx.pitchOf(look));
		if (s.bound % 2 == 0) {
			MokuFx.coil(s.level, t, s.bound, 3);
		}
		return true;
	}

	private static void dissipate(Snake s) {
		s.body.burst();
		Vec3 at = s.head.entity() != null ? s.head.entity().position() : s.headPos;
		MokuFx.burst(s.level, at, 10, 0.25, false);
		s.head.remove();
	}

	private static boolean hasSnakes(ServerPlayer owner) {
		for (Snake s : SNAKES) {
			if (s.owner == owner) {
				return true;
			}
		}
		return false;
	}

	/** Le dernier serpent du joueur a disparu : ses bras retombent. */
	private static void releasePose(ServerPlayer owner) {
		if (!hasSnakes(owner) && !PENDING.containsKey(owner.getUUID())) {
			MokuPose.clear(owner, MokuPose.SNAKE);
		}
	}

	static void forget(UUID id) {
		PENDING.remove(id);
		for (Iterator<Snake> it = SNAKES.iterator(); it.hasNext();) {
			Snake s = it.next();
			if (s.owner.getUUID().equals(id)) {
				s.body.remove();
				s.head.remove();
				it.remove();
			}
		}
	}

	static void cleanupAll() {
		for (Snake s : SNAKES) {
			s.body.remove();
			s.head.remove();
		}
		SNAKES.clear();
		PENDING.clear();
	}
}
