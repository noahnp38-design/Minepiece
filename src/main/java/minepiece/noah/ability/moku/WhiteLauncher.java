package minepiece.noah.ability.moku;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * X — White Launcher. Le bas du corps se change en fumée et propulse le joueur dans la direction visée (un peu vers le
 * haut s'il part du sol). Les ennemis sur la trajectoire sont frappés et projetés sur le côté. Si le joueur percute un
 * mur, la fumée explose contre l'obstacle et touche les ennemis autour.
 */
final class WhiteLauncher {
	private static final Map<UUID, Cast> CASTS = new HashMap<>();

	private WhiteLauncher() {}

	private static final class Cast {
		final ServerPlayer owner;
		final ServerLevel level;
		final Vec3 dir;
		final float damage;
		final Set<UUID> hit = new HashSet<>();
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
		Vec3 look = p.getLookAngle();
		double y = Mth.clamp(look.y, -0.45, 0.8);
		if (p.onGround()) {
			y = Math.max(y, 0.12);   // décolle du sol
		}
		Vec3 flat = new Vec3(look.x, 0, look.z);
		flat = flat.lengthSqr() < 1.0E-4 ? Vec3.ZERO : flat.normalize().scale(Math.sqrt(1.0 - y * y));
		Vec3 dir = new Vec3(flat.x, y, flat.z).normalize();
		CASTS.put(p.getUUID(), new Cast(p, level, dir, MokuAbilities.damage(p, MokuConfig.get().launcherDamage)));
		Vec3 feet = p.position();
		MokuFx.puff(level, ParticleTypes.CLOUD, feet.add(0, 0.2, 0), 24, 0.5, 0.08);
		MokuFx.puff(level, ParticleTypes.POOF, feet.add(0, 0.2, 0), 10, 0.4, 0.05);
		MokuFx.puff(level, ParticleTypes.GUST, feet.add(0, 0.4, 0), 1, 0.0, 0.0);
		MokuFx.sound(level, feet, SoundEvents.WIND_CHARGE_BURST.value(), 1.0F, 0.7F);
		MokuFx.sound(level, feet, SoundEvents.BREEZE_JUMP, 1.0F, 0.8F);
		p.resetFallDistance();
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
			if (!MokuAbilities.active(p, c.level)) {
				it.remove();
				continue;
			}
			if (c.age > cfg.launcherTicks) {
				end(c, false);
				it.remove();
				continue;
			}
			if (c.age > 1 && blocked(c)) {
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
	}

	/** Obstacle juste devant (mur, plafond, sol en piqué) ? */
	private static boolean blocked(Cast c) {
		ServerPlayer p = c.owner;
		AABB ahead = p.getBoundingBox().move(c.dir.x * 0.7, c.dir.y * 0.7 + 0.05, c.dir.z * 0.7);
		return !c.level.noCollision(p, ahead);
	}

	/** Traînée : le bas du corps n'est plus que fumée. */
	private static void trail(Cast c) {
		ServerPlayer p = c.owner;
		Vec3 pos = p.position();
		MokuFx.puff(c.level, ParticleTypes.CLOUD, pos.add(0, 0.5, 0), 5, 0.32, 0.02);
		MokuFx.puff(c.level, ParticleTypes.WHITE_SMOKE, pos.add(0, 0.4, 0), 8, 0.38, 0.02);
		if (c.age % 2 == 0) {
			MokuFx.puff(c.level, ParticleTypes.CAMPFIRE_COSY_SMOKE, pos.add(0, 0.4, 0), 1, 0.2, 0.004);
		}
		if (c.age % 3 == 1) {
			MokuFx.sound(c.level, pos, SoundEvents.BREEZE_IDLE_AIR, 0.8F, 1.3F);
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
			MokuFx.puff(c.level, ParticleTypes.POOF, MokuFx.center(e), 10, 0.3, 0.05);
			MokuFx.sound(c.level, e.position(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.0F, 0.8F);
		}
	}

	/** Fin de la propulsion. crash = le joueur a percuté un obstacle : la fumée explose contre lui. */
	private static void end(Cast c, boolean crash) {
		ServerPlayer p = c.owner;
		p.setDeltaMovement(crash ? new Vec3(0, 0.1, 0) : c.dir.scale(0.35));
		MokuAbilities.sync(p);
		p.resetFallDistance();
		Vec3 at = p.position().add(0, p.getBbHeight() * 0.5, 0);
		if (!crash) {
			MokuFx.puff(c.level, ParticleTypes.CLOUD, at, 12, 0.4, 0.03);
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
		MokuFx.puff(c.level, ParticleTypes.CLOUD, impact, 30, 0.6, 0.12);
		MokuFx.puff(c.level, ParticleTypes.POOF, impact, 16, 0.5, 0.08);
		MokuFx.puff(c.level, ParticleTypes.GUST, impact, 1, 0.0, 0.0);
		MokuFx.sound(c.level, impact, SoundEvents.WIND_CHARGE_BURST.value(), 1.2F, 0.6F);
		MokuFx.sound(c.level, impact, SoundEvents.FIRE_EXTINGUISH, 0.9F, 0.8F);
	}

	/** Direction horizontale de la propulsion (ou du regard si elle est verticale). */
	private static Vec3 horizontal(Cast c) {
		Vec3 flat = c.dir.multiply(1, 0, 1);
		if (flat.lengthSqr() < 1.0E-4) {
			flat = c.owner.getLookAngle().multiply(1, 0, 1);
		}
		return flat.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : flat.normalize();
	}

	static void forget(UUID id) {
		CASTS.remove(id);
	}

	static void cleanupAll() {
		CASTS.clear();
	}
}
