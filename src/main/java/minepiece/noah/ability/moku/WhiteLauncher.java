package minepiece.noah.ability.moku;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import minepiece.noah.particle.ModParticles;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * X — White Launcher. Appel (MokuPose.LAUNCH_CROUCH ticks) : les jambes se changent en fumée, qui s'accumule sous le
 * joueur. Puis décollage (onde de fumée au sol, bouffées, secousse) : le joueur, penché dans la direction du vol,
 * est propulsé et laisse une épaisse queue de fumée 3D (chaîne de bouffées qui suit sa trajectoire). Les ennemis sur
 * la route sont frappés et projetés sur le côté ; s'il percute un mur, la fumée explose contre l'obstacle (onde
 * verticale, secousse) et touche les ennemis autour.
 */
final class WhiteLauncher {
	private static final Map<UUID, Cast> CASTS = new HashMap<>();
	/** Bouffées de la queue de fumée. */
	private static final int TAIL = 6;

	private WhiteLauncher() {}

	private static final class Cast {
		final ServerPlayer owner;
		final ServerLevel level;
		final float damage;
		final Set<UUID> hit = new HashSet<>();
		final MokuFx.Chain tail;
		final ArrayDeque<Vec3> history = new ArrayDeque<>();
		Vec3 dir;
		int age;

		Cast(ServerPlayer owner, ServerLevel level, float damage) {
			this.owner = owner;
			this.level = level;
			this.damage = damage;
			this.tail = new MokuFx.Chain(level, TAIL);
		}
	}

	static boolean cast(ServerPlayer p, ServerLevel level) {
		if (CASTS.containsKey(p.getUUID())) {
			return false;
		}
		CASTS.put(p.getUUID(), new Cast(p, level, MokuAbilities.damage(p, MokuConfig.get().launcherDamage)));
		MokuPose.set(p, MokuPose.LAUNCH);
		MokuFx.sound(level, p.position(), SoundEvents.BREEZE_CHARGE, 0.9F, 1.4F);
		return true;
	}

	/** Direction du vol : celle du regard, un peu vers le haut si le joueur part du sol. */
	private static Vec3 flightDir(ServerPlayer p) {
		Vec3 look = p.getLookAngle();
		double y = Mth.clamp(look.y, -0.45, 0.8);
		if (p.onGround()) {
			y = Math.max(y, 0.12);
		}
		Vec3 flat = new Vec3(look.x, 0, look.z);
		flat = flat.lengthSqr() < 1.0E-4 ? Vec3.ZERO : flat.normalize().scale(Math.sqrt(1.0 - y * y));
		return new Vec3(flat.x, y, flat.z).normalize();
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
			if (!MokuAbilities.active(p, c.level)) {
				c.tail.remove();
				MokuPose.clear(p, MokuPose.LAUNCH);
				it.remove();
				continue;
			}
			if (c.age < MokuPose.LAUNCH_CROUCH) {
				crouch(c);
				continue;
			}
			if (c.age == MokuPose.LAUNCH_CROUCH) {
				takeoff(c);
			}
			int flight = c.age - MokuPose.LAUNCH_CROUCH;
			if (flight > cfg.launcherTicks) {
				end(c, false);
				it.remove();
				continue;
			}
			if (flight > 1 && blocked(c)) {
				end(c, true);
				it.remove();
				continue;
			}
			p.setDeltaMovement(c.dir.scale(cfg.launcherSpeed));
			MokuAbilities.sync(p);
			p.resetFallDistance();
			trail(c);
			hits(c, cfg);
		}
		MokuFx.caster(null);
	}

	/** Appel : la fumée s'accumule sous les pieds, les jambes se dissolvent. */
	private static void crouch(Cast c) {
		ServerPlayer p = c.owner;
		Vec3 feet = p.position().add(0, 0.25, 0);
		MokuFx.charge(c.level, feet, 1.6, 8, false);
		MokuFx.trail(c.level, p.position().add(0, 0.5, 0), 4, 0.2);
	}

	/** Décollage : onde de fumée au sol, bouffées, secousse. */
	private static void takeoff(Cast c) {
		ServerPlayer p = c.owner;
		c.dir = flightDir(p);
		Vec3 feet = p.position();
		MokuFx.ring(c.level, feet.add(0, 0.1, 0), 0.0F, 0.0F, 0.3, 2.2, 7);
		MokuFx.burst(c.level, feet.add(0, 0.3, 0), 22, 0.35, false);
		MokuFx.smoke(c.level, feet.add(0, 0.4, 0), 6, 0.5, 0.03);
		MokuFx.velocity(c.level, net.minecraft.core.particles.ParticleTypes.GUST, feet.add(0, 0.4, 0), Vec3.ZERO, false);
		MokuFx.shake(c.level, feet, 16, 2, 5);
		MokuFx.sound(c.level, feet, SoundEvents.WIND_CHARGE_BURST.value(), 1.0F, 0.7F);
		MokuFx.sound(c.level, feet, SoundEvents.BREEZE_JUMP, 1.0F, 0.8F);
		p.resetFallDistance();
	}

	/** Obstacle juste devant (mur, plafond, sol en piqué) ? */
	private static boolean blocked(Cast c) {
		ServerPlayer p = c.owner;
		AABB ahead = p.getBoundingBox().move(c.dir.x * 0.7, c.dir.y * 0.7 + 0.05, c.dir.z * 0.7);
		return !c.level.noCollision(p, ahead);
	}

	/** Queue de fumée 3D qui suit la trajectoire, grosses fumées qui restent en l'air, volutes autour du corps. */
	private static void trail(Cast c) {
		ServerPlayer p = c.owner;
		Vec3 body = p.position().add(0, 0.7, 0);
		c.history.addFirst(body);
		while (c.history.size() > TAIL + 1) {
			c.history.removeLast();
		}
		List<Vec3> points = new ArrayList<>(c.history);
		if (!points.isEmpty()) {
			points.remove(0);   // la première bouffée reste derrière les jambes
		}
		c.tail.update(points, i -> 1.35 - i * 0.14);
		RandomSource r = c.level.getRandom();
		MokuFx.smoke(c.level, body.subtract(c.dir.scale(0.6)), 2, 0.3, 0.015);
		// les jambes ne sont plus que fumée (cachées côté client) : jet épais qui sort des hanches
		Vec3 hips = p.position().add(0, 0.75, 0);
		for (int i = 0; i < 3; i++) {
			MokuFx.velocity(c.level, ModParticles.MOKU_SMOKE, hips.add((r.nextDouble() - 0.5) * 0.3, -r.nextDouble() * 0.4, (r.nextDouble() - 0.5) * 0.3),
					c.dir.scale(-0.25 - r.nextDouble() * 0.2).add(0, -0.05, 0), false);
		}
		MokuFx.trail(c.level, p.position().add(0, 0.4, 0), 5, 0.3);
		for (int i = 0; i < 2; i++) {
			double a = c.age * 1.1 + i * Math.PI;
			Vec3 side = new Vec3(-c.dir.z, 0, c.dir.x);
			side = side.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : side.normalize();
			Vec3 at = body.add(side.scale(Math.cos(a) * 0.6)).add(0, Math.sin(a) * 0.6, 0);
			MokuFx.velocity(c.level, ModParticles.MOKU_WISP, at, c.dir.scale(-0.15 - r.nextDouble() * 0.1), false);
		}
		if (c.age % 3 == 1) {
			MokuFx.sound(c.level, body, SoundEvents.BREEZE_IDLE_AIR, 0.8F, 1.3F);
		}
	}

	/** Les ennemis sur la route sont frappés une fois et projetés sur le côté. */
	private static void hits(Cast c, MokuConfig cfg) {
		ServerPlayer p = c.owner;
		Vec3 flat = horizontal(c);
		Vec3 side = new Vec3(-flat.z, 0, flat.x);
		for (LivingEntity e : MokuAbilities.targets(p, c.level, p.getBoundingBox().inflate(cfg.launcherHitRadius))) {
			if (!c.hit.add(e.getUUID())) {
				continue;
			}
			MokuAbilities.hurt(c.level, p, e, c.damage);
			double s = Math.signum(side.dot(e.position().subtract(p.position())));
			if (s == 0.0) {
				s = 1.0;
			}
			double k = cfg.launcherKnockback * MokuAbilities.resist(e);
			e.setDeltaMovement(e.getDeltaMovement().add(flat.x * k * 0.7 + side.x * s * k * 0.6, 0.35 * MokuAbilities.resist(e),
					flat.z * k * 0.7 + side.z * s * k * 0.6));
			MokuAbilities.sync(e);
			MokuFx.burst(c.level, MokuFx.center(e), 12, 0.3, false);
			MokuFx.shake(c.level, e.position(), 10, 1, 4);
			MokuFx.sound(c.level, e.position(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.0F, 0.8F);
		}
	}

	/** Fin de la propulsion. crash = le joueur a percuté un obstacle : la fumée explose contre lui. */
	private static void end(Cast c, boolean crash) {
		ServerPlayer p = c.owner;
		c.tail.dissolve(8);
		MokuPose.clear(p, MokuPose.LAUNCH);
		if (c.dir == null) {
			return;
		}
		p.setDeltaMovement(crash ? new Vec3(0, 0.1, 0) : c.dir.scale(0.35));
		MokuAbilities.sync(p);
		p.resetFallDistance();
		Vec3 at = p.position().add(0, p.getBbHeight() * 0.5, 0);
		if (!crash) {
			MokuFx.burst(c.level, at, 10, 0.2, false);
			MokuFx.smoke(c.level, at, 3, 0.4, 0.02);
			return;
		}
		Vec3 impact = at.add(c.dir.scale(0.6));
		for (LivingEntity e : MokuAbilities.targets(p, c.level, new AABB(impact, impact).inflate(2.5))) {
			if (!c.hit.add(e.getUUID())) {
				continue;
			}
			MokuAbilities.hurt(c.level, p, e, c.damage * 0.6F);
			Vec3 away = e.position().subtract(p.position()).multiply(1, 0, 1);
			away = away.lengthSqr() < 1.0E-4 ? horizontal(c) : away.normalize();
			double k = 0.9 * MokuAbilities.resist(e);
			e.setDeltaMovement(e.getDeltaMovement().add(away.x * k, 0.3 * MokuAbilities.resist(e), away.z * k));
			MokuAbilities.sync(e);
		}
		MokuFx.ring(c.level, impact, MokuFx.yawOf(c.dir), 90.0F, 0.3, 1.6, 6);
		MokuFx.burst(c.level, impact, 34, 0.45, false);
		MokuFx.smoke(c.level, impact, 6, 0.6, 0.04);
		MokuFx.velocity(c.level, net.minecraft.core.particles.ParticleTypes.GUST, impact, Vec3.ZERO, false);
		MokuFx.shake(c.level, impact, 28, 3, 9);
		MokuFx.sound(c.level, impact, SoundEvents.WIND_CHARGE_BURST.value(), 1.2F, 0.6F);
		MokuFx.sound(c.level, impact, SoundEvents.FIRE_EXTINGUISH, 0.9F, 0.8F);
	}

	/** Direction horizontale de la propulsion (ou du regard si elle est verticale). */
	private static Vec3 horizontal(Cast c) {
		Vec3 flat = c.dir == null ? Vec3.ZERO : c.dir.multiply(1, 0, 1);
		if (flat.lengthSqr() < 1.0E-4) {
			flat = c.owner.getLookAngle().multiply(1, 0, 1);
		}
		return flat.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : flat.normalize();
	}

	static void forget(UUID id) {
		Cast c = CASTS.remove(id);
		if (c != null) {
			c.tail.remove();
			MokuPose.clear(c.owner, MokuPose.LAUNCH);
		}
	}

	static void cleanupAll() {
		for (Cast c : CASTS.values()) {
			c.tail.remove();
		}
		CASTS.clear();
	}
}
