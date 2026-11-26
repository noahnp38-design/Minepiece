package minepiece.noah.clash.fx;

import minepiece.noah.clash.ClashBehavior;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * Effets de clash du FEU (Mera Mera no Mi) : flammes, braises, lave et poussière orange / jaune (les teintes de la boule
 * de l'Entei). Les flammes sont refoulées autour du point de contact et lèchent la sphère adverse.
 */
public final class FireClashFx implements ClashBehavior {
	private static final DustParticleOptions ORANGE = new DustParticleOptions(0xFF7A1C, 2.2F);
	private static final DustParticleOptions YELLOW = new DustParticleOptions(0xFFD84A, 1.8F);
	private static final DustParticleOptions RED = new DustParticleOptions(0xD8300C, 2.4F);

	@Override
	public void impact(ServerLevel level, Vec3 contact, Vec3 fromCenter, double radius, double fx) {
		Fx.far(level, ParticleTypes.FLAME, contact, 90, radius * 0.4, 0.35, fx);
		Fx.far(level, ParticleTypes.LAVA, contact, 20, radius * 0.4, 0.0, fx);
		Fx.far(level, ORANGE, contact, 40, radius * 0.6, 0.1, fx);
		Fx.far(level, ParticleTypes.LARGE_SMOKE, contact, 20, radius * 0.5, 0.08, fx);
	}

	@Override
	public void confront(ServerLevel level, Vec3 center, double radius, Vec3 contact, double intensity, int tick, double fx) {
		RandomSource r = level.getRandom();
		Vec3 toward = contact.subtract(center);
		Vec3 n = toward.lengthSqr() < 1.0E-6 ? new Vec3(1, 0, 0) : toward.normalize();
		level.sendParticles(ParticleTypes.FLAME, false, true, center.x, center.y, center.z, Fx.n((int) (8 + 12 * intensity), fx),
				radius * 0.55, radius * 0.55, radius * 0.55, 0.03);
		// jets de flammes projetés vers le contact, puis refoulés sur les côtés (la pression)
		for (int i = 0; i < Fx.n((int) (4 + 6 * intensity), fx); i++) {
			Vec3 from = center.add(Fx.randomDir(r).add(n.scale(1.3)).normalize().scale(radius * 0.9));
			Vec3 rd = Fx.randomDir(r);
			Vec3 side = rd.subtract(n.scale(rd.dot(n)));
			side = side.lengthSqr() < 1.0E-6 ? Vec3.ZERO : side.normalize();
			Fx.vel(level, i % 2 == 0 ? ParticleTypes.FLAME : ParticleTypes.SMALL_FLAME, from,
					contact.subtract(from).scale(0.12).add(side.scale(0.12 + 0.2 * intensity)));
		}
		if (tick % 2 == 0) {
			level.sendParticles(ORANGE, false, true, contact.x, contact.y, contact.z, Fx.n(4, fx), radius * 0.25, radius * 0.25, radius * 0.25, 0.02);
			level.sendParticles(ParticleTypes.LARGE_SMOKE, false, true, center.x, center.y + radius * 0.6, center.z, Fx.n(2, fx),
					radius * 0.4, radius * 0.2, radius * 0.4, 0.02);
		}
		if (tick % 4 == 0) {
			level.sendParticles(ParticleTypes.LAVA, false, true, contact.x, contact.y, contact.z, Fx.n(2, fx), radius * 0.2, radius * 0.2, radius * 0.2, 0.0);
		}
		if (tick % 6 == 0) {
			level.playSound(null, center.x, center.y, center.z, SoundEvents.BLAZE_BURN, SoundSource.PLAYERS,
					(float) (1.5 + intensity * 2), (float) (0.5 + 0.3 * intensity));
		}
	}

	@Override
	public void crack(ServerLevel level, Vec3 center, double radius, double progress, int tick, double fx) {
		RandomSource r = level.getRandom();
		// la boule se craquelle : fentes de lumière (poussière jaune), flammes et fumée qui s'échappent
		for (int i = 0; i < Fx.n((int) (6 + 14 * progress), fx); i++) {
			Vec3 d = Fx.randomDir(r);
			if (i % 3 == 0) {
				Fx.vel(level, YELLOW, center.add(d.scale(radius)), d.scale(0.05 + 0.25 * progress));
			} else {
				Fx.vel(level, ParticleTypes.FLAME, center.add(d.scale(radius)), d.scale(0.05 + 0.25 * progress));
			}
		}
		level.sendParticles(ParticleTypes.LARGE_SMOKE, false, true, center.x, center.y, center.z, Fx.n((int) (2 + 6 * progress), fx),
				radius * 0.5, radius * 0.5, radius * 0.5, 0.03);
	}

	@Override
	public void disperse(ServerLevel level, Vec3 center, double radius, Vec3 toward, double fx) {
		RandomSource r = level.getRandom();
		for (int i = 0; i < Fx.n(40, fx); i++) {
			Vec3 d = Fx.randomDir(r);
			Fx.vel(level, i % 2 == 0 ? ParticleTypes.FLAME : ParticleTypes.SMALL_FLAME, center.add(d.scale(radius * 0.6)),
					d.scale(0.3 + r.nextDouble() * 0.4));
		}
		Fx.far(level, ParticleTypes.LARGE_SMOKE, center, 30, radius * 0.6, 0.08, fx);
		Fx.far(level, RED, center, 20, radius * 0.6, 0.05, fx);
		level.playSound(null, center.x, center.y, center.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 3.0F, 0.6F);
	}

	@Override
	public void absorb(ServerLevel level, Vec3 center, double radius, Vec3 from, double progress, int tick, double fx) {
		RandomSource r = level.getRandom();
		for (int i = 0; i < Fx.n(8, fx); i++) {
			Vec3 a = from.add(Fx.randomDir(r).scale(radius * 0.8));
			if (i % 2 == 0) {
				Fx.vel(level, ParticleTypes.FLAME, a, center.subtract(a).scale(0.16));
			} else {
				Fx.vel(level, ORANGE, a, center.subtract(a).scale(0.16));
			}
		}
	}

	@Override
	public void explosion(ServerLevel level, Vec3 c, double radius, double intensity, double fx) {
		Fx.far(level, ParticleTypes.EXPLOSION_EMITTER, c, (int) (2 + 3 * intensity), radius * 0.25, 0.0, Math.min(1.0, fx));
		Fx.far(level, ParticleTypes.FLAME, c, (int) (120 + 150 * intensity), radius * 0.4, 0.25, fx);
		Fx.far(level, ParticleTypes.LAVA, c, (int) (20 + 30 * intensity), radius * 0.35, 0.0, fx);
		Fx.far(level, ParticleTypes.LARGE_SMOKE, c, (int) (40 + 40 * intensity), radius * 0.45, 0.06, fx);
		Fx.far(level, ORANGE, c, (int) (40 + 40 * intensity), radius * 0.5, 0.1, fx);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, (float) (6 + 6 * intensity), 0.5F);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, (float) (4 + 3 * intensity), 0.4F);
	}

	@Override
	public void discharge(ServerLevel level, Vec3 from, Vec3 dir, double length, double intensity, double fx) {
		// jet de flammes qui gicle de la sphère en surcharge (flammes rapides, braises, fumée au bout)
		RandomSource r = level.getRandom();
		double speed = 0.35 + 0.05 * length;
		for (int i = 0; i < Fx.n((int) (8 + 8 * intensity), fx); i++) {
			Vec3 spread = Fx.randomDir(r).scale(0.12);
			Vec3 v = dir.add(spread).normalize().scale(speed * (0.6 + 0.6 * r.nextDouble()));
			if (i % 3 == 0) {
				Fx.vel(level, ORANGE, from, v);
			} else {
				Fx.vel(level, ParticleTypes.FLAME, from, v);
			}
		}
		Vec3 tip = from.add(dir.scale(length));
		level.sendParticles(ParticleTypes.LARGE_SMOKE, false, true, tip.x, tip.y, tip.z, Fx.n(2, fx), 0.4, 0.4, 0.4, 0.03);
		level.sendParticles(ParticleTypes.LAVA, false, true, from.x, from.y, from.z, Fx.n(1, fx), 0.2, 0.2, 0.2, 0.0);
	}

	@Override
	public void hands(ServerLevel level, net.minecraft.server.level.ServerPlayer caster, Vec3 hand, Vec3 toward, double intensity, double fx) {
		Fx.spare(level, caster, CASTER_SHARE, ParticleTypes.FLAME, hand, Fx.n((int) (2 + 3 * intensity), fx), 0.1, 0.02);
		Fx.spare(level, caster, CASTER_SHARE, ParticleTypes.SMALL_FLAME, hand, Fx.n(1, fx), 0.08, 0.01);
	}
}
