package minepiece.noah.ability.hie;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

import minepiece.noah.network.HieFxPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import static minepiece.noah.ability.hie.HieTimes.W_COUNT;
import static minepiece.noah.ability.hie.HieTimes.W_END;
import static minepiece.noah.ability.hie.HieTimes.W_HIT_RADIUS;
import static minepiece.noah.ability.hie.HieTimes.W_LEN;
import static minepiece.noah.ability.hie.HieTimes.W_RANGE;
import static minepiece.noah.ability.hie.HieTimes.W_SPEED;

/**
 * W — Ice Block : Partisan : le bras droit gèle et se lève, six lances de glace cristallisent en éventail au-dessus du
 * lanceur (de la pointe vers la hampe), pointées vers la visée ; puis elles partent l'une après l'autre (W_GAP ticks), chacune
 * visant à son départ l'ennemi visé ou le point sous le viseur. Une lance qui touche une créature s'y brise (dégâts, gel
 * léger, recul) ; une lance qui touche le terrain s'y plante et reste un moment avant de se briser. Le lanceur reste planté
 * pendant les lancers. Le client dessine les lances (client/hie/HieFx.Partisan) à partir des départs et des arrêts envoyés ici.
 */
final class HiePartisan {
	static final double DAMAGE = 4.5;
	/** Gel d'une lance : durée du ralentissement, niveau. */
	private static final int CHILL_TICKS = 50, CHILL_LEVEL = 2;
	private static final int SUBSTEPS = 4;

	private static final class Lance {
		Vec3 pos, dir;
		double travelled;
		boolean flying, done;
	}

	private static final class Cast {
		final ServerPlayer owner;
		final ServerLevel level;
		final long start;
		final int id;
		final float yaw;
		final Vec3 feet;
		final LivingEntity target;
		final Lance[] lances = new Lance[W_COUNT];
		boolean released;

		Cast(ServerPlayer owner, ServerLevel level, LivingEntity target) {
			this.owner = owner;
			this.level = level;
			this.start = level.getGameTime();
			this.id = HieAbilities.nextId();
			this.yaw = owner.getYRot();
			this.feet = owner.position();
			this.target = target;
			for (int i = 0; i < W_COUNT; i++) {
				lances[i] = new Lance();
			}
		}
	}

	private static final List<Cast> ACTIVE = new ArrayList<>();

	private HiePartisan() {}

	static boolean cast(ServerPlayer owner, ServerLevel level) {
		forget(owner.getUUID());
		LivingEntity target = HieAbilities.aimTarget(owner, level, W_RANGE, 0.92);
		Cast c = new Cast(owner, level, target);
		ACTIVE.add(c);
		Vec3 aim = aim(c);
		HieAbilities.send(level, HieFxPayload.PARTISAN, c.id, c.feet, aim, c.yaw, 0, owner.getId(), target == null ? -1 : target.getId(),
				W_END + 80);
		HiePose.set(owner, HiePose.PARTISAN);
		HieAbilities.anchor(owner, true);
		HieArm.freeze(owner);
		HieAbilities.sound(level, owner.position(), SoundEvents.AMETHYST_BLOCK_RESONATE, 1.2F, 0.7F);
		HieAbilities.sound(level, owner.position(), SoundEvents.POWDER_SNOW_PLACE, 1.2F, 0.6F);
		return true;
	}

	/** Point visé maintenant : l'ennemi visé au départ s'il est encore là et visible, sinon le point sous le viseur. */
	private static Vec3 aim(Cast c) {
		if (c.target != null && c.target.isAlive() && !c.target.isRemoved() && c.owner.hasLineOfSight(c.target)
				&& c.target.distanceTo(c.owner) < W_RANGE) {
			return HieAbilities.center(c.target);
		}
		LivingEntity t = HieAbilities.aimTarget(c.owner, c.level, W_RANGE, 0.96);
		if (t != null) {
			return HieAbilities.center(t);
		}
		return HieAbilities.reach(c.level, c.owner, c.owner.getEyePosition(), c.owner.getLookAngle(), W_RANGE);
	}

	static void tick() {
		for (Iterator<Cast> it = ACTIVE.iterator(); it.hasNext();) {
			Cast c = it.next();
			long age = c.level.getGameTime() - c.start;
			boolean alive = HieAbilities.active(c.owner, c.level);
			if (!alive && !c.released) {
				// technique coupée : les lances pas encore parties se brisent sur place
				for (int i = 0; i < W_COUNT; i++) {
					Lance l = c.lances[i];
					if (!l.flying && !l.done) {
						l.done = true;
						stop(c, i, HieTimes.partisanRest(c.feet, c.yaw, i), Vec3.ZERO, false);
					}
				}
				release(c);
			}
			if (alive) {
				for (int i = 0; i < W_COUNT; i++) {
					Lance l = c.lances[i];
					if (!l.flying && !l.done && age == HieTimes.partisanLaunch(i)) {
						launch(c, i);
					}
				}
				if (age % 3 == 0 && age < HieTimes.W_FORM) {
					HieParticles.mistAt(c.level, c.feet.add(0, 3.0, 0), 1.2, 2);
				}
			}
			boolean any = false;
			for (int i = 0; i < W_COUNT; i++) {
				Lance l = c.lances[i];
				if (l.flying && !l.done) {
					fly(c, i);
				}
				any |= !l.done;
			}
			if (age >= W_END && !c.released) {
				release(c);
			}
			if (!any && c.released) {
				it.remove();
			}
		}
	}

	private static void launch(Cast c, int i) {
		Lance l = c.lances[i];
		l.pos = HieTimes.partisanRest(c.feet, c.yaw, i);
		Vec3 d = aim(c).subtract(l.pos);
		l.dir = d.lengthSqr() < 1.0E-4 ? c.owner.getLookAngle() : d.normalize();
		l.flying = true;
		HieAbilities.send(c.level, HieFxPayload.LANCE_LAUNCH, c.id, l.pos, l.dir, i, W_SPEED, c.owner.getId(), -1, 0);
		HieAbilities.sound(c.level, l.pos, SoundEvents.TRIDENT_THROW.value(), 1.0F, 1.3F + 0.08F * i);
		HieAbilities.sound(c.level, l.pos, SoundEvents.BREEZE_SHOOT, 0.7F, 1.6F);
	}

	/** Une lance avance (sous-pas) : terrain -> plantée ; créature -> brisée sur elle ; portée -> brisée en l'air. */
	private static void fly(Cast c, int i) {
		Lance l = c.lances[i];
		double step = W_SPEED / SUBSTEPS;
		for (int s = 0; s < SUBSTEPS; s++) {
			Vec3 tip = l.pos.add(l.dir.scale(W_LEN * 0.5));
			Vec3 nextTip = tip.add(l.dir.scale(step));
			// créature sur le trajet de la pointe
			AABB box = new AABB(tip, nextTip).inflate(W_HIT_RADIUS + 0.6);
			LivingEntity hit = null;
			double best = Double.MAX_VALUE;
			for (LivingEntity e : HieAbilities.targets(c.owner, c.level, box)) {
				AABB bb = e.getBoundingBox().inflate(W_HIT_RADIUS);
				if (bb.contains(nextTip) || bb.clip(tip, nextTip).isPresent()) {
					double d = e.distanceToSqr(tip);
					if (d < best) {
						best = d;
						hit = e;
					}
				}
			}
			if (hit != null) {
				l.done = true;
				strike(c, i, hit);
				return;
			}
			BlockHitResult bh = c.level.clip(new ClipContext(tip, nextTip, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, c.owner));
			if (bh.getType() == HitResult.Type.BLOCK) {
				l.done = true;
				// la pointe s'enfonce un peu dans le bloc : la lance reste plantée de biais
				Vec3 center = bh.getLocation().add(l.dir.scale(0.55 - W_LEN * 0.5));
				stop(c, i, center, l.dir, true);
				Vec3 at = bh.getLocation();
				HieParticles.shards(c.level, at, 0.8);
				HieAbilities.sound(c.level, at, SoundEvents.GLASS_PLACE, 1.2F, 0.8F);
				HieAbilities.sound(c.level, at, SoundEvents.AMETHYST_BLOCK_HIT, 1.0F, 0.6F);
				// éclats de givre autour du point d'impact
				for (LivingEntity e : HieAbilities.targets(c.owner, c.level, new AABB(at, at).inflate(1.4))) {
					HieAbilities.chill(e, CHILL_TICKS / 2, 1);
				}
				return;
			}
			if (!c.level.isLoaded(BlockPos.containing(nextTip))) {
				l.done = true;
				stop(c, i, l.pos, l.dir, false);
				return;
			}
			l.pos = l.pos.add(l.dir.scale(step));
			l.travelled += step;
			if (l.travelled >= W_RANGE) {
				l.done = true;
				stop(c, i, l.pos, l.dir, false);
				return;
			}
		}
		if (c.level.getGameTime() % 2 == 0) {
			HieParticles.mistAt(c.level, l.pos.subtract(l.dir.scale(W_LEN * 0.4)), 0.15, 1);
		}
	}

	private static void strike(Cast c, int i, LivingEntity e) {
		Lance l = c.lances[i];
		Vec3 at = HieAbilities.center(e).subtract(l.dir.scale(e.getBbWidth() * 0.5));
		stop(c, i, at.subtract(l.dir.scale(W_LEN * 0.5)), l.dir, false);
		HieAbilities.hurt(c.level, c.owner, e, HieAbilities.damage(c.owner, DAMAGE));
		if (e.isAlive()) {
			HieAbilities.chill(e, CHILL_TICKS, CHILL_LEVEL);
			HieAbilities.push(e, new Vec3(l.dir.x * 0.35, 0.12, l.dir.z * 0.35));
		}
		HieParticles.shards(c.level, at, 1.2);
		HieAbilities.sound(c.level, at, SoundEvents.GLASS_BREAK, 1.4F, 1.1F);
		HieAbilities.sound(c.level, at, SoundEvents.PLAYER_HURT_FREEZE, 1.0F, 1.0F);
	}

	/** Arrêt de la lance i en pos : plantée (stuck, orientée dir) ou brisée. */
	private static void stop(Cast c, int i, Vec3 pos, Vec3 dir, boolean stuck) {
		HieAbilities.send(c.level, HieFxPayload.LANCE_STOP, c.id, pos, dir, i, stuck ? 1 : 0, c.owner.getId(), -1, HieTimes.W_STUCK);
	}

	/** Le lanceur est libéré (fin des départs ou technique coupée). */
	private static void release(Cast c) {
		c.released = true;
		HieAbilities.anchor(c.owner, false);
		HiePose.clear(c.owner, HiePose.PARTISAN);
		HieArm.thaw(c.owner, 6);
	}

	static void forget(UUID owner) {
		for (Iterator<Cast> it = ACTIVE.iterator(); it.hasNext();) {
			Cast c = it.next();
			if (c.owner.getUUID().equals(owner)) {
				for (int i = 0; i < W_COUNT; i++) {
					Lance l = c.lances[i];
					if (!l.done) {
						stop(c, i, l.flying ? l.pos : HieTimes.partisanRest(c.feet, c.yaw, i), l.flying ? l.dir : Vec3.ZERO, false);
					}
				}
				HieAbilities.anchor(c.owner, false);
				it.remove();
			}
		}
	}

	static void cleanupAll() {
		ACTIVE.clear();
	}
}
