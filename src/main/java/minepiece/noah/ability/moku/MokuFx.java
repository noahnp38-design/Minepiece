package minepiece.noah.ability.moku;

import minepiece.noah.ability.zushi.ZushiFx;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Effets visuels du Moku Moku no Mi : uniquement des particules vanilla de fumée (fumée blanche, nuages, bouffées,
 * fumée de feu de camp), envoyées par le serveur. Aucune entité, aucune texture : tout le monde voit la même chose et
 * le réglage "Particules" de chaque joueur s'applique chez lui (densité commune : config/minepiece-zushi.json).
 */
final class MokuFx {
	private MokuFx() {}

	/** Bouffée de particules autour d'un point. */
	static void puff(ServerLevel level, ParticleOptions type, Vec3 at, int count, double spread, double speed) {
		ZushiFx.send(level, type, at.x, at.y, at.z, count, spread, spread, spread, speed);
	}

	/** Bouffée visible de loin (grandes techniques). */
	static void puffFar(ServerLevel level, ParticleOptions type, Vec3 at, int count, double spreadH, double spreadV, double speed) {
		ZushiFx.far(level, type, at.x, at.y, at.z, count, spreadH, spreadV, spreadH, speed);
	}

	/** Particules le long du segment a -> b, une tous les "step" blocs. */
	static void line(ServerLevel level, ParticleOptions type, Vec3 a, Vec3 b, double step, double spread) {
		Vec3 d = b.subtract(a);
		int n = Math.max(1, (int) Math.ceil(d.length() / step));
		for (int i = 0; i <= n; i++) {
			Vec3 p = a.add(d.scale(i / (double) n));
			ZushiFx.send(level, type, p.x, p.y, p.z, 1, spread, spread, spread, 0.004);
		}
	}

	/** Bras de fumée tendu de la main jusqu'au poing (White Blow). */
	static void arm(ServerLevel level, Vec3 hand, Vec3 fist) {
		line(level, ParticleTypes.WHITE_SMOKE, hand, fist, 0.4, 0.06);
		line(level, ParticleTypes.CLOUD, hand, fist, 1.1, 0.1);
		puff(level, ParticleTypes.CLOUD, fist, 3, 0.2, 0.01);
		puff(level, ParticleTypes.WHITE_SMOKE, fist, 3, 0.28, 0.01);
	}

	/** Fumée enroulée autour d'une entité : spirale à deux brins qui tourne avec le temps (White Snake, saisie). */
	static void coil(ServerLevel level, LivingEntity e, int age, int points) {
		double r = e.getBbWidth() * 0.75 + 0.25;
		double h = e.getBbHeight();
		for (int k = 0; k < 2; k++) {
			for (int i = 0; i < points; i++) {
				double t = (i + 0.5) / points;
				double a = age * 0.45 + k * Math.PI + t * Math.PI * 3.0;
				Vec3 p = new Vec3(e.getX() + Math.cos(a) * r, e.getY() + 0.1 + t * h * 0.95, e.getZ() + Math.sin(a) * r);
				ZushiFx.velocity(level, ParticleTypes.WHITE_SMOKE, p, Vec3.ZERO, false);
			}
		}
	}

	/** Centre du corps d'une entité. */
	static Vec3 center(LivingEntity e) {
		return e.position().add(0, e.getBbHeight() * 0.5, 0);
	}

	static void sound(ServerLevel level, Vec3 at, SoundEvent s, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, s, SoundSource.PLAYERS, volume, pitch);
	}
}
