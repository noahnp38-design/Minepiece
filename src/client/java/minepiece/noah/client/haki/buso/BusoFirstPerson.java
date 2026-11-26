package minepiece.noah.client.haki.buso;

import org.joml.Vector3f;

/**
 * Vue à la 1re personne pendant l'activation du Haki de l'Armement : les deux poings se lèvent brièvement devant la
 * caméra (garde), pendant que le noir se propage des doigts aux coudes, se serrent à la stabilisation, puis reviennent
 * à leur place. Le bras principal part de la pose vanilla au repos (raccord sans à-coup), l'autre monte depuis le bas
 * de l'écran (il n'est normalement pas affiché) et y redescend.
 * Pose = épaule S et direction D (vers le poing) dans le repère de la vue, pour le bras DROIT (le gauche est symétrique).
 */
public final class BusoFirstPerson {
	public record Arm(Vector3f s, Vector3f d) {}

	/** Pose vanilla au repos (même raccord que les autres animations en 1re personne du mod). */
	private static final Arm REST = arm(0.50F, -0.82F, -0.66F, 0.26F, 0.38F, -0.44F);
	/** Sous le bord de l'écran (départ et retour du second bras). */
	private static final Arm LOW = arm(0.46F, -1.42F, -0.62F, -0.05F, 0.55F, -0.45F);
	/** Garde : poing levé devant la caméra, avant-bras incliné vers le haut et vers le centre. */
	private static final Arm GUARD = guard(0.20F, -0.19F, -0.74F, -0.26F, 0.86F, -0.44F);
	/** Stabilisation : le poing se serre et pousse un peu vers l'avant. */
	private static final Arm CLENCH = guard(0.19F, -0.175F, -0.79F, -0.24F, 0.88F, -0.41F);

	private static final float RAISE = 6.0F;
	private static final float HOLD_END = 31.0F;
	private static final float CLENCH_AT = 33.0F;
	private static final float RELEASE = 35.5F;
	private static final float END = 44.0F;

	private BusoFirstPerson() {}

	private static Arm arm(float sx, float sy, float sz, float dx, float dy, float dz) {
		return new Arm(new Vector3f(sx, sy, sz), new Vector3f(dx, dy, dz).normalize());
	}

	/** Pose définie par la position du poing : l'épaule est placée à 0,62 bloc en arrière le long du bras. */
	private static Arm guard(float hx, float hy, float hz, float dx, float dy, float dz) {
		Vector3f d = new Vector3f(dx, dy, dz).normalize();
		Vector3f s = new Vector3f(hx, hy, hz).sub(new Vector3f(d).mul(0.62F));
		return new Arm(s, d);
	}

	private static float smooth(float x) {
		x = Math.max(0.0F, Math.min(1.0F, x));
		return x * x * (3.0F - 2.0F * x);
	}

	private static Arm lerp(Arm a, Arm b, float k) {
		float f = smooth(k);
		return new Arm(new Vector3f(a.s()).lerp(b.s(), f), new Vector3f(a.d()).lerp(b.d(), f).normalize());
	}

	/**
	 * Pose du bras principal (primary) ou de l'autre, au temps t de la pose d'activation ; null en dehors.
	 * Le second bras suit avec 2 ticks de retard (les bras ne bougent pas comme un bloc).
	 */
	public static Arm pose(float t, boolean primary) {
		float u = primary ? t : t - 2.0F;
		Arm rest = primary ? REST : LOW;
		if (u >= END || t < 0.0F) {
			return null;
		}
		if (u <= 0.0F) {
			return rest;
		}
		Arm res;
		if (u < RAISE) {
			res = lerp(rest, GUARD, u / RAISE);
		} else if (u < HOLD_END) {
			res = GUARD;
		} else if (u < CLENCH_AT) {
			res = lerp(GUARD, CLENCH, (u - HOLD_END) / (CLENCH_AT - HOLD_END));
		} else if (u < RELEASE) {
			res = lerp(CLENCH, GUARD, (u - CLENCH_AT) / (RELEASE - CLENCH_AT));
		} else {
			res = lerp(GUARD, rest, (u - RELEASE) / (END - RELEASE));
		}
		// tension pendant la garde : un très léger frémissement du poing
		if (u > RAISE && u < RELEASE) {
			float tr = 0.004F;
			Vector3f d = new Vector3f(res.d()).add((float) Math.sin(t * 2.3F + (primary ? 0 : 1.7F)) * tr,
					(float) Math.cos(t * 2.9F) * tr, 0.0F);
			res = new Arm(res.s(), d.normalize());
		}
		return res;
	}
}
