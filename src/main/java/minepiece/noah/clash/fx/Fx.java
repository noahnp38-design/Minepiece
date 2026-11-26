package minepiece.noah.clash.fx;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/** Petits utilitaires de particules partagés par les effets de clash (quantités déjà multipliées par le LOD). */
final class Fx {
	private Fx() {}

	static int n(int count, double fx) {
		return count <= 0 || fx <= 0 ? 0 : Math.max(1, (int) Math.round(count * fx));
	}

	/** Nuage de particules visible de loin. */
	static void far(ServerLevel level, ParticleOptions type, Vec3 c, int count, double spread, double speed, double fx) {
		int k = n(count, fx);
		if (k > 0) {
			level.sendParticles(type, false, true, c.x, c.y, c.z, k, spread, spread, spread, speed);
		}
	}

	/** Une particule lancée avec une vitesse précise. */
	static void vel(ServerLevel level, ParticleOptions type, Vec3 at, Vec3 v) {
		level.sendParticles(type, false, true, at.x, at.y, at.z, 0, v.x, v.y, v.z, 1.0);
	}

	/** Particules envoyées joueur par joueur : le lanceur n en reçoit qu une part (vue dégagée en 1re personne). */
	static void spare(ServerLevel level, net.minecraft.server.level.ServerPlayer caster, double share, ParticleOptions type, Vec3 c,
			int count, double spread, double speed) {
		if (count <= 0) {
			return;
		}
		RandomSource r = level.getRandom();
		for (net.minecraft.server.level.ServerPlayer viewer : level.players()) {
			int k = viewer == caster ? (int) Math.floor(count * share + r.nextDouble()) : count;
			if (k > 0) {
				level.sendParticles(viewer, type, false, false, c.x, c.y, c.z, k, spread, spread, spread, speed);
			}
		}
	}

	static Vec3 randomDir(RandomSource r) {
		Vec3 d = new Vec3(r.nextDouble() - 0.5, r.nextDouble() - 0.5, r.nextDouble() - 0.5);
		return d.lengthSqr() < 1.0E-6 ? new Vec3(0, 1, 0) : d.normalize();
	}
}
