package minepiece.noah.client.cinematic;

import java.util.function.Supplier;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Point d'une cinématique (position de la caméra ou point regardé), évalué à chaque image : un ancrage qui peut bouger
 * (joueur, poing, point d'impact) et un décalage exprimé dans le repère d'un cap (x à droite, y en haut, z devant).
 */
@FunctionalInterface
public interface CinematicPoint {
	/** Position dans le monde à l'instant t (ticks depuis le début de la cinématique, fractions comprises). */
	Vec3 at(float t);

	static CinematicPoint fixed(Vec3 p) {
		return t -> p;
	}

	/**
	 * Décalage depuis un ancrage mobile, dans le repère du cap yaw (degrés, convention Minecraft : 0 = vers +z) : right à
	 * droite, up en haut, forward devant.
	 */
	static CinematicPoint relative(Supplier<Vec3> anchor, float yaw, double right, double up, double forward) {
		float r = yaw * Mth.DEG_TO_RAD;
		double fx = -Mth.sin(r), fz = Mth.cos(r);   // devant
		double rx = -fz, rz = fx;                   // droite (vue de dessus, sens horaire)
		return t -> anchor.get().add(rx * right + fx * forward, up, rz * right + fz * forward);
	}

	/** Comme relative, l'ancrage dépendant du temps. */
	static CinematicPoint relativeT(java.util.function.Function<Float, Vec3> anchor, float yaw, double right, double up, double forward) {
		float r = yaw * Mth.DEG_TO_RAD;
		double fx = -Mth.sin(r), fz = Mth.cos(r);
		double rx = -fz, rz = fx;
		return t -> anchor.apply(t).add(rx * right + fx * forward, up, rz * right + fz * forward);
	}

	/** Orbite autour d'un ancrage : angle (degrés, ajouté au cap) qui tourne à speed degrés par tick. */
	static CinematicPoint orbit(Supplier<Vec3> anchor, float yaw, float startAngle, float speed, double radius, double up, float t0) {
		return t -> {
			float a = (yaw + startAngle + speed * (t - t0)) * Mth.DEG_TO_RAD;
			return anchor.get().add(-Mth.sin(a) * radius, up, Mth.cos(a) * radius);
		};
	}

	/** Mélange de deux points (k = 0 : a, 1 : b). */
	static CinematicPoint mix(CinematicPoint a, CinematicPoint b, double k) {
		return t -> a.at(t).lerp(b.at(t), k);
	}
}
