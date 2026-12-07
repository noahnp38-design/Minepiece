package minepiece.noah.client.gomu.anim;

import net.minecraft.util.Mth;

/**
 * Pose du corps (une image clé) en espace modèle du joueur : pixels, y vers le bas, avant = -z, droite du joueur = -x.
 * Le squelette (Skeleton) en déduit le torse, la tête, les genoux et les coudes (cinématique inverse).
 *
 * Bassin : décalage (hipY > 0 : il descend, les genoux se plient ; hipZ < 0 : poids vers l'avant ; hipX < 0 : vers la
 * droite) et rotation (pelvisYaw > 0 : la hanche droite recule). Torse, par rapport au bassin : lean > 0 penché vers
 * l'avant, twist > 0 épaule droite en arrière (armement d'un coup du droit), roll > 0 épaule droite plus basse.
 * Tête : décalages ajoutés au regard du joueur. Pieds : positions au sol (x, z) et levée. Bras libres (non étirés) :
 * bout de la main dans le repère du torse, relatif à l'épaule ; elbowOut écarte le coude.
 */
public final class BodyPose {
	public float hipX, hipY, hipZ;
	public float pelvisYaw, lean, twist, roll;
	public float headPitch, headYaw, headRoll;
	public float footRX = -1.9F, footRZ, footLX = 1.9F, footLZ, footRLift, footLLift;
	/** Genoux vers l'extérieur (0 : droit devant). */
	public float kneeOut = 0.25F;
	/** Bout des mains (pixels, repère du torse, depuis l'épaule) : par défaut le bras pend (0, 10, 0). */
	public float handRX, handRY = 10, handRZ, handLX, handLY = 10, handLZ;
	public float elbowROut, elbowLOut;

	public BodyPose copy() {
		BodyPose p = new BodyPose();
		p.set(this);
		return p;
	}

	public BodyPose set(BodyPose o) {
		hipX = o.hipX;
		hipY = o.hipY;
		hipZ = o.hipZ;
		pelvisYaw = o.pelvisYaw;
		lean = o.lean;
		twist = o.twist;
		roll = o.roll;
		headPitch = o.headPitch;
		headYaw = o.headYaw;
		headRoll = o.headRoll;
		footRX = o.footRX;
		footRZ = o.footRZ;
		footLX = o.footLX;
		footLZ = o.footLZ;
		footRLift = o.footRLift;
		footLLift = o.footLLift;
		kneeOut = o.kneeOut;
		handRX = o.handRX;
		handRY = o.handRY;
		handRZ = o.handRZ;
		handLX = o.handLX;
		handLY = o.handLY;
		handLZ = o.handLZ;
		elbowROut = o.elbowROut;
		elbowLOut = o.elbowLOut;
		return this;
	}

	/** this = a + (b - a) * k. */
	public BodyPose lerp(BodyPose a, BodyPose b, float k) {
		hipX = Mth.lerp(k, a.hipX, b.hipX);
		hipY = Mth.lerp(k, a.hipY, b.hipY);
		hipZ = Mth.lerp(k, a.hipZ, b.hipZ);
		pelvisYaw = Mth.lerp(k, a.pelvisYaw, b.pelvisYaw);
		lean = Mth.lerp(k, a.lean, b.lean);
		twist = Mth.lerp(k, a.twist, b.twist);
		roll = Mth.lerp(k, a.roll, b.roll);
		headPitch = Mth.lerp(k, a.headPitch, b.headPitch);
		headYaw = Mth.lerp(k, a.headYaw, b.headYaw);
		headRoll = Mth.lerp(k, a.headRoll, b.headRoll);
		footRX = Mth.lerp(k, a.footRX, b.footRX);
		footRZ = Mth.lerp(k, a.footRZ, b.footRZ);
		footLX = Mth.lerp(k, a.footLX, b.footLX);
		footLZ = Mth.lerp(k, a.footLZ, b.footLZ);
		footRLift = Mth.lerp(k, a.footRLift, b.footRLift);
		footLLift = Mth.lerp(k, a.footLLift, b.footLLift);
		kneeOut = Mth.lerp(k, a.kneeOut, b.kneeOut);
		handRX = Mth.lerp(k, a.handRX, b.handRX);
		handRY = Mth.lerp(k, a.handRY, b.handRY);
		handRZ = Mth.lerp(k, a.handRZ, b.handRZ);
		handLX = Mth.lerp(k, a.handLX, b.handLX);
		handLY = Mth.lerp(k, a.handLY, b.handLY);
		handLZ = Mth.lerp(k, a.handLZ, b.handLZ);
		elbowROut = Mth.lerp(k, a.elbowROut, b.elbowROut);
		elbowLOut = Mth.lerp(k, a.elbowLOut, b.elbowLOut);
		return this;
	}

	// ------------------------------------------------------------------ construction (chaînable)

	public static BodyPose stand() {
		return new BodyPose();
	}

	public BodyPose hip(float x, float y, float z) {
		hipX = x;
		hipY = y;
		hipZ = z;
		return this;
	}

	public BodyPose torso(float lean, float twist, float roll) {
		this.lean = lean;
		this.twist = twist;
		this.roll = roll;
		return this;
	}

	public BodyPose pelvis(float yaw) {
		pelvisYaw = yaw;
		return this;
	}

	public BodyPose head(float pitch, float yaw, float roll) {
		headPitch = pitch;
		headYaw = yaw;
		headRoll = roll;
		return this;
	}

	/** Pieds : droit (x, z), gauche (x, z) ; x du pied droit négatif (à droite du joueur). */
	public BodyPose feet(float rx, float rz, float lx, float lz) {
		footRX = rx;
		footRZ = rz;
		footLX = lx;
		footLZ = lz;
		return this;
	}

	public BodyPose lift(float right, float left) {
		footRLift = right;
		footLLift = left;
		return this;
	}

	public BodyPose knees(float out) {
		kneeOut = out;
		return this;
	}

	/** Main droite libre (pixels, repère du torse depuis l'épaule : x < 0 vers la droite, y vers le bas, z < 0 devant). */
	public BodyPose handR(float x, float y, float z, float elbowOut) {
		handRX = x;
		handRY = y;
		handRZ = z;
		elbowROut = elbowOut;
		return this;
	}

	public BodyPose handL(float x, float y, float z, float elbowOut) {
		handLX = x;
		handLY = y;
		handLZ = z;
		elbowLOut = elbowOut;
		return this;
	}
}
