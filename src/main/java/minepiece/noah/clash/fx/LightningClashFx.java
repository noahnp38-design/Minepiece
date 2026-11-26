package minepiece.noah.clash.fx;

import minepiece.noah.ability.goro.GoroFx;
import minepiece.noah.clash.ClashBehavior;
import minepiece.noah.particle.ModParticles;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * Effets de clash de la FOUDRE (Goro Goro no Mi) : réutilise les éclairs volumétriques (GoroFx.bolt) et les particules
 * électriques du fruit. Bleu électrique, noyau blanc, arcs qui rampent et jaillissent vers le point de contact.
 */
public final class LightningClashFx implements ClashBehavior {
	@Override
	public void impact(ServerLevel level, Vec3 contact, Vec3 fromCenter, double radius, double fx) {
		RandomSource r = level.getRandom();
		Fx.far(level, ModParticles.ELECTRIC_SPARK, contact, 60, radius * 0.4, 0.9, fx);
		Fx.far(level, ModParticles.ELECTRIC_BLUE, contact, 40, radius * 0.5, 0.5, fx);
		Fx.far(level, ModParticles.ELECTRIC_BRANCH, contact, 10, radius * 0.5, 0.0, fx);
		for (int i = 0; i < Fx.n(6, fx); i++) {
			Vec3 d = Fx.randomDir(r);
			GoroFx.bolt(level, contact, contact.add(d.scale(radius * (1.0 + r.nextDouble() * 1.5) + 2)), 0.12, 4, 2, true);
		}
	}

	@Override
	public void confront(ServerLevel level, Vec3 center, double radius, Vec3 contact, double intensity, int tick, double fx) {
		RandomSource r = level.getRandom();
		Vec3 toward = contact.subtract(center);
		Vec3 n = toward.lengthSqr() < 1.0E-6 ? new Vec3(1, 0, 0) : toward.normalize();
		// surface qui crépite
		level.sendParticles(ModParticles.ELECTRIC_SPARK, false, true, center.x, center.y, center.z, Fx.n((int) (6 + 10 * intensity), fx),
				radius * 0.7, radius * 0.7, radius * 0.7, 0.1);
		// l'électricité est projetée vers le point de contact
		for (int i = 0; i < Fx.n((int) (3 + 4 * intensity), fx); i++) {
			Vec3 from = center.add(Fx.randomDir(r).add(n.scale(1.2)).normalize().scale(radius * 0.95));
			Fx.vel(level, ModParticles.ELECTRIC_BLUE, from, contact.subtract(from).scale(0.18));
		}
		// arcs qui partent de la surface vers le point de contact
		if (tick % 2 == 0) {
			Vec3 a = center.add(Fx.randomDir(r).add(n.scale(0.8)).normalize().scale(radius));
			GoroFx.bolt(level, a, contact.add(Fx.randomDir(r).scale(0.6)), 0.06 + 0.08 * intensity, 2, 1, true);
		}
		if (tick % 3 == 0) {
			Vec3 d = Fx.randomDir(r);
			Vec3 a = center.add(d.scale(radius));
			GoroFx.bolt(level, a, a.add(d.scale(1.5 + r.nextDouble() * radius * 0.6)), 0.06 + 0.1 * intensity, 2, 1, true);
		}
		if (tick % 9 == 0) {
			level.playSound(null, contact.x, contact.y, contact.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS,
					(float) (1.5 + intensity * 2), (float) (0.9 + 0.4 * r.nextDouble()));
		}
	}

	@Override
	public void crack(ServerLevel level, Vec3 center, double radius, double progress, int tick, double fx) {
		RandomSource r = level.getRandom();
		// fissures : éclairs blancs qui courent à la surface, de plus en plus nombreux
		for (int i = 0; i < 1 + (int) (3 * progress); i++) {
			Vec3 d1 = Fx.randomDir(r);
			Vec3 d2 = d1.add(Fx.randomDir(r).scale(0.7)).normalize();
			GoroFx.bolt(level, center.add(d1.scale(radius * 1.02)), center.add(d2.scale(radius * 1.02)), 0.05 + 0.08 * progress, 2, 1, true);
		}
		level.sendParticles(ModParticles.ELECTRIC_ARC, false, true, center.x, center.y, center.z, Fx.n((int) (4 + 10 * progress), fx),
				radius * 0.6, radius * 0.6, radius * 0.6, 0.05);
	}

	@Override
	public void disperse(ServerLevel level, Vec3 center, double radius, Vec3 toward, double fx) {
		RandomSource r = level.getRandom();
		Fx.far(level, ModParticles.ELECTRIC_SPARK, center, 70, radius * 0.5, 0.8, fx);
		Fx.far(level, ModParticles.ELECTRIC_BLUE, center, 40, radius * 0.6, 0.4, fx);
		Fx.far(level, ModParticles.STORM_SMOKE, center, 16, radius * 0.5, 0.05, fx);
		for (int i = 0; i < Fx.n(5, fx); i++) {
			Vec3 d = Fx.randomDir(r);
			GoroFx.bolt(level, center, center.add(d.scale(radius * (1.2 + r.nextDouble()))), 0.1, 3, 1, true);
		}
		level.playSound(null, center.x, center.y, center.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 4.0F, 0.6F);
	}

	@Override
	public void absorb(ServerLevel level, Vec3 center, double radius, Vec3 from, double progress, int tick, double fx) {
		RandomSource r = level.getRandom();
		for (int i = 0; i < Fx.n(6, fx); i++) {
			Vec3 a = from.add(Fx.randomDir(r).scale(radius * 0.8));
			Fx.vel(level, ModParticles.ELECTRIC_CHARGE, a, center.subtract(a).scale(0.2));
		}
		if (tick % 2 == 0) {
			GoroFx.bolt(level, from, center.add(Fx.randomDir(r).scale(radius * 0.6)), 0.08 + 0.1 * progress, 2, 1, true);
		}
	}

	@Override
	public void explosion(ServerLevel level, Vec3 c, double radius, double intensity, double fx) {
		RandomSource r = level.getRandom();
		Fx.far(level, ModParticles.ELECTRIC_SPARK, c, (int) (60 + 80 * intensity), radius * 0.4, 0.9, fx);
		Fx.far(level, ModParticles.ELECTRIC_BLUE, c, (int) (40 + 40 * intensity), radius * 0.4, 0.5, fx);
		Fx.far(level, ModParticles.ELECTRIC_ARC, c, (int) (30 + 30 * intensity), radius * 0.3, 0.3, fx);
		Fx.far(level, ModParticles.ELECTRIC_BRANCH, c, (int) (8 + 10 * intensity), radius * 0.35, 0.0, fx);
		for (int i = 0; i < Fx.n((int) (6 + 6 * intensity), fx); i++) {
			Vec3 d = Fx.randomDir(r);
			GoroFx.bolt(level, c, c.add(d.scale(radius * (0.6 + r.nextDouble() * 0.6))), 0.2 + 0.2 * intensity, 5, 2, true);
		}
		level.playSound(null, c.x, c.y, c.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, (float) (6 + 6 * intensity), 0.6F);
	}

	@Override
	public void discharge(ServerLevel level, Vec3 from, Vec3 dir, double length, double intensity, double fx) {
		// éclair ramifié qui jaillit de la sphère en surcharge, étincelles à la racine
		GoroFx.bolt(level, from, from.add(dir.scale(length)), 0.08 + 0.14 * intensity, 3, 2, true);
		Fx.far(level, ModParticles.ELECTRIC_SPARK, from, (int) (4 + 6 * intensity), 0.4, 0.3, fx);
	}

	@Override
	public void hands(ServerLevel level, net.minecraft.server.level.ServerPlayer caster, Vec3 hand, Vec3 toward, double intensity, double fx) {
		Fx.spare(level, caster, CASTER_SHARE, ModParticles.ELECTRIC_SPARK, hand, Fx.n((int) (2 + 3 * intensity), fx), 0.12, 0.06);
		Fx.spare(level, caster, CASTER_SHARE, ModParticles.ELECTRIC_ARC, hand, Fx.n(1, fx), 0.1, 0.0);
		if (level.getRandom().nextInt(5) == 0) {
			GoroFx.bolt(level, hand, hand.add(toward.scale(1.2 + intensity)), 0.025 + 0.02 * intensity, 2, 0, false);
		}
	}
}
