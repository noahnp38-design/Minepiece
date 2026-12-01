package minepiece.noah.clash.fx;

import minepiece.noah.clash.ClashBehavior;
import minepiece.noah.particle.ModParticles;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * Effets de clash des TÉNÈBRES (Yami Yami no Mi, Soleil Noir) : masses d'encre noire, fumée, flammes noires et éclats
 * violets. Les ténèbres rongent la sphère adverse au point de contact et aspirent son énergie quand elles gagnent.
 */
public final class DarkClashFx implements ClashBehavior {
	@Override
	public void impact(ServerLevel level, Vec3 contact, Vec3 fromCenter, double radius, double fx) {
		Fx.far(level, ModParticles.YAMI_DARK, contact, 60, radius * 0.5, 0.25, fx);
		Fx.far(level, ModParticles.YAMI_FLAME, contact, 30, radius * 0.5, 0.1, fx);
		Fx.far(level, ModParticles.YAMI_SPARK, contact, 30, radius * 0.6, 0.2, fx);
	}

	@Override
	public void confront(ServerLevel level, Vec3 center, double radius, Vec3 contact, double intensity, int tick, double fx) {
		RandomSource r = level.getRandom();
		Vec3 toward = contact.subtract(center);
		Vec3 n = toward.lengthSqr() < 1.0E-6 ? new Vec3(1, 0, 0) : toward.normalize();
		Fx.far(level, ModParticles.YAMI_SMOKE, center, (int) (4 + 6 * intensity), radius * 0.6, 0.02, fx);
		// filets de ténèbres projetés vers le contact, qui rongent l'autre sphère
		for (int i = 0; i < Fx.n((int) (4 + 6 * intensity), fx); i++) {
			Vec3 from = center.add(Fx.randomDir(r).add(n.scale(1.2)).normalize().scale(radius * 0.95));
			Fx.vel(level, ModParticles.YAMI_DARK, from, contact.subtract(from).normalize().scale(0.25 + 0.2 * intensity));
		}
		if (tick % 2 == 0) {
			Fx.far(level, ModParticles.YAMI_FLAME, contact, (int) (3 + 6 * intensity), radius * 0.25, 0.06, fx);
			Fx.far(level, ModParticles.YAMI_SPARK, contact, (int) (2 + 4 * intensity), radius * 0.3, 0.15, fx);
		}
	}

	@Override
	public void crack(ServerLevel level, Vec3 center, double radius, double progress, int tick, double fx) {
		Fx.far(level, ModParticles.YAMI_SPARK, center, (int) (4 + 10 * progress), radius * 0.8, 0.05, fx);
		Fx.far(level, ModParticles.YAMI_SMOKE, center, (int) (2 + 6 * progress), radius * 0.7, 0.03, fx);
	}

	@Override
	public void disperse(ServerLevel level, Vec3 center, double radius, Vec3 toward, double fx) {
		Fx.far(level, ModParticles.YAMI_DARK, center, 80, radius * 0.8, 0.3, fx);
		Fx.far(level, ModParticles.YAMI_SMOKE, center, 50, radius, 0.1, fx);
	}

	@Override
	public void absorb(ServerLevel level, Vec3 center, double radius, Vec3 from, double progress, int tick, double fx) {
		RandomSource r = level.getRandom();
		// l'énergie du perdant est avalée par les ténèbres
		for (int i = 0; i < Fx.n(6, fx); i++) {
			Vec3 p = from.add(Fx.randomDir(r).scale(radius * 0.8));
			Fx.vel(level, ModParticles.YAMI_CHARGE, p, center.subtract(p).scale(0.12));
		}
	}

	@Override
	public void explosion(ServerLevel level, Vec3 c, double radius, double intensity, double fx) {
		Fx.far(level, ModParticles.YAMI_DARK, c, (int) (60 + 80 * intensity), radius * 0.6, 0.35, fx);
		Fx.far(level, ModParticles.YAMI_SMOKE, c, (int) (30 + 40 * intensity), radius * 0.7, 0.12, fx);
		Fx.far(level, ModParticles.YAMI_SPARK, c, (int) (20 + 30 * intensity), radius * 0.8, 0.3, fx);
	}

	@Override
	public void discharge(ServerLevel level, Vec3 from, Vec3 dir, double length, double intensity, double fx) {
		for (int i = 0; i < Fx.n((int) (6 + 8 * intensity), fx); i++) {
			Vec3 p = from.add(dir.scale(length * i / 12.0));
			Fx.vel(level, ModParticles.YAMI_FLAME, p, dir.scale(0.08));
		}
	}

	@Override
	public void hands(ServerLevel level, net.minecraft.server.level.ServerPlayer caster, Vec3 hand, Vec3 toward, double intensity, double fx) {
		Fx.spare(level, caster, CASTER_SHARE, ModParticles.YAMI_DARK, hand, Fx.n((int) (2 + 3 * intensity), fx), 0.25, 0.04);
	}
}
