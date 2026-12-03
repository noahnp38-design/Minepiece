package minepiece.noah.client.gomu.gear2;

import minepiece.noah.ability.gomu.GomuAbilities;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Squelette du passage en Gear Second, en espace modèle du joueur (pixels ; y vers le bas, avant = -z, droite du joueur =
 * -x ; pivot du torse et de la tête au cou, en (0, 0, 0) debout). Torse et tête : parties du modèle vanilla, penchées ;
 * bras et jambes : deux segments chacun (coudes et genoux, Gear2LimbsModel), placés par cinématique inverse :
 *  - pieds plantés, jambes écartées, genoux légèrement pliés vers l'avant et l'extérieur ;
 *  - torse très incliné vers l'avant, hanches reculées ;
 *  - poing droit posé contre le sol devant lui, main gauche posée sur le genou gauche ;
 *  - tête légèrement baissée.
 * Chronologie (ticks depuis l'appui sur B, voir GomuAbilities.G2_*) :
 *  phase 1 (0 - 10)  : il prend la pose ;
 *  phase 2 (10 - 26) : il pompe avec ses jambes (les hanches descendent à chaque pompe, pieds et mains restent posés) ;
 *  phase 3 (26 - 34) : la pression monte puis se libère (à 27 : le torse se soulève d'un coup) ;
 *  phase 4 (34 - 40) : il relève la tête, puis se redresse.
 * Tout se calcule à partir du seul temps : le modèle des membres, la pose vanilla et la vapeur (points du corps) tombent
 * toujours d'accord, chez tous les joueurs.
 */
public final class Gear2Rig {
	public static final int POSE = GomuAbilities.G2_POSE, PRESSURE = GomuAbilities.G2_PRESSURE, RELEASE = GomuAbilities.G2_RELEASE,
			RISE = GomuAbilities.G2_RISE, END = GomuAbilities.G2_TRANSFORM;

	/** Bras : du pivot de l'épaule au coude (4), du coude au bout du poing (6). Jambes : 6 + 6. */
	public static final float ARM_UPPER = 4.0F, ARM_LOWER = 6.0F, LEG_UPPER = 6.0F, LEG_LOWER = 6.0F;

	/** Un membre : pivot (épaule ou hanche), articulation, bout ; rotations du segment haut, puis du bas (relative). */
	public static final class Limb {
		public final Vector3f pivot = new Vector3f(), joint = new Vector3f(), end = new Vector3f();
		public float upperX, upperZ, lowerX, lowerZ;
		final float a, b;

		Limb(float a, float b) {
			this.a = a;
			this.b = b;
		}
	}

	/** Poids de la pose (0 debout .. 1 pose du Gear Second). */
	public float k;
	/** Inclinaison du torse (radians, vers l'avant). */
	public float lean;
	/** Tête : regard baissé (radians) et relevé (0..1). */
	public float headDown, headUp;
	public final Vector3f hip = new Vector3f(), neck = new Vector3f();
	public final Limb rightArm = new Limb(ARM_UPPER, ARM_LOWER), leftArm = new Limb(ARM_UPPER, ARM_LOWER);
	public final Limb rightLeg = new Limb(LEG_UPPER, LEG_LOWER), leftLeg = new Limb(LEG_UPPER, LEG_LOWER);

	private Gear2Rig() {}

	// ================================================================== chronologie

	static float sm(float x) {
		x = Mth.clamp(x, 0, 1);
		return x * x * (3 - 2 * x);
	}

	/** Poids de la pose : il la prend pendant la phase 1, la garde, puis se redresse à la fin de la phase 4. */
	public static float pose(float t) {
		return sm(t / POSE) * (1.0F - sm((t - (RISE + 2)) / (END - RISE - 2.0F)));
	}

	/** Pompe des jambes (pic à chaque pompe de la phase 2). */
	public static float pump(float t) {
		float best = 0;
		for (int p : GomuAbilities.G2_PUMPS) {
			float d = (t - p) / 1.25F;
			best = Math.max(best, (float) Math.exp(-d * d));
		}
		return best;
	}

	/** Libération de la pression (secousse brève du torse autour de RELEASE). */
	public static float release(float t) {
		return sm((t - RELEASE + 1.0F) / 1.5F) * (1.0F - sm((t - RELEASE - 2.0F) / 5.0F));
	}

	/**
	 * Chaleur de la peau pendant le passage : rosit dès la mise en pose, monte vite pendant le pompage (presque au maximum
	 * après la dernière pompe), avec un afflux de rose à chaque pompe ; au maximum à la libération.
	 */
	public static float heat(float t) {
		float base = 0.25F * sm((t - POSE + 2.0F) / 6.0F) + 0.75F * sm((t - 12.0F) / 12.0F);
		return Math.min(1.0F, base + 0.2F * pump(t));
	}

	// ================================================================== pose

	/** Squelette au temps t (ticks depuis l'appui sur B ; t >= END : debout). slim : bras fins (3 pixels). */
	public static Gear2Rig compute(float t, boolean slim) {
		Gear2Rig r = new Gear2Rig();
		float k = pose(t), pump = pump(t) * k, rel = release(t) * k;
		r.k = k;
		r.headUp = sm((t - RISE) / 3.0F);
		r.headDown = 0.5F * (1.0F - r.headUp) - 0.12F * r.headUp;
		// hanches : descendent (genoux pliés), reculent ; plus bas à chaque pompe, remontent d'un coup à la libération
		float sink = k * 4.0F + 1.1F * pump - 0.9F * rel;
		r.hip.set(0, 12.0F + sink, 2.5F * k);
		r.lean = k * 1.4F - 0.3F * rel;
		r.neck.set(0, r.hip.y - 12.0F * Mth.cos(r.lean), r.hip.z - 12.0F * Mth.sin(r.lean));
		// épaules et hanches (articulations) : suivent le torse penché
		float sy = slim ? 2.5F : 2.0F;
		for (int side = -1; side <= 1; side += 2) {
			Limb arm = side < 0 ? r.rightArm : r.leftArm;
			arm.pivot.set(5.0F * side, r.neck.y + sy * Mth.cos(r.lean), r.neck.z + sy * Mth.sin(r.lean));
			Limb leg = side < 0 ? r.rightLeg : r.leftLeg;
			leg.pivot.set(1.9F * side, r.hip.y, r.hip.z);
		}
		// jambes : pieds plantés, écartés ; genoux vers l'avant et l'extérieur
		Vector3f restLeg = new Vector3f(0, LEG_UPPER + LEG_LOWER, 0);
		solve(r.rightLeg, lerp(new Vector3f(r.rightLeg.pivot).add(restLeg), new Vector3f(-5.0F, 24.0F, -0.5F), k), new Vector3f(-0.5F, -0.2F, -1.0F));
		solve(r.leftLeg, lerp(new Vector3f(r.leftLeg.pivot).add(restLeg), new Vector3f(5.0F, 24.0F, -0.5F), k), new Vector3f(0.5F, -0.2F, -1.0F));
		// bras : poing droit contre le sol devant lui, main gauche posée sur le genou gauche
		Vector3f restArm = new Vector3f(0, ARM_UPPER + ARM_LOWER, 0);
		Vector3f fist = new Vector3f(-5.4F, 23.4F - 0.6F * rel, -9.8F);
		solve(r.rightArm, lerp(new Vector3f(r.rightArm.pivot).add(restArm), fist, k), new Vector3f(-0.3F, -0.4F, 1.0F));
		Vector3f knee = new Vector3f(r.leftLeg.joint).add(0.3F, -1.6F, -0.2F);
		solve(r.leftArm, lerp(new Vector3f(r.leftArm.pivot).add(restArm), knee, k), new Vector3f(1.0F, -0.5F, 0.3F));
		return r;
	}

	private static Vector3f lerp(Vector3f a, Vector3f b, float k) {
		return a.lerp(b, k);
	}

	/**
	 * Cinématique inverse à deux segments : articulation dans le plan (pivot, cible, pôle), du côté du pôle. Rotations
	 * au format des parties de modèle (ZYX, y = 0) : le segment haut pointe vers l'articulation, le bas (relatif) vers la
	 * cible.
	 */
	static void solve(Limb l, Vector3f target, Vector3f pole) {
		Vector3f d = new Vector3f(target).sub(l.pivot);
		float dist = d.length();
		Vector3f dir = dist < 1.0E-4F ? new Vector3f(0, 1, 0) : new Vector3f(d).div(dist);
		dist = Mth.clamp(dist, Math.abs(l.a - l.b) + 0.01F, l.a + l.b - 0.001F);
		float cosA = Mth.clamp((l.a * l.a + dist * dist - l.b * l.b) / (2.0F * l.a * dist), -1.0F, 1.0F);
		float sinA = (float) Math.sqrt(1.0F - cosA * cosA);
		Vector3f n = new Vector3f(pole).sub(new Vector3f(dir).mul(pole.dot(dir)));
		if (n.lengthSquared() < 1.0E-6F) {
			n.set(0, 0, -1).sub(new Vector3f(dir).mul(-dir.z));
		}
		n.normalize();
		l.joint.set(l.pivot).add(new Vector3f(dir).mul(l.a * cosA)).add(new Vector3f(n).mul(l.a * sinA));
		l.end.set(l.pivot).add(new Vector3f(dir).mul(dist));
		Vector3f up = new Vector3f(l.joint).sub(l.pivot).normalize();
		Vector3f lo = new Vector3f(l.end).sub(l.joint).normalize();
		l.upperX = (float) Math.asin(Mth.clamp(up.z, -1.0F, 1.0F));
		l.upperZ = (float) Math.atan2(-up.x, up.y);
		new Quaternionf().rotationZYX(l.upperZ, 0.0F, l.upperX).conjugate().transform(lo);
		l.lowerX = (float) Math.asin(Mth.clamp(lo.z, -1.0F, 1.0F));
		l.lowerZ = (float) Math.atan2(-lo.x, lo.y);
	}

	/** Point du modèle (pixels) le long d'un segment : u = 0 au pivot, 1 à l'articulation, 2 au bout. */
	public static Vector3f along(Limb l, float u) {
		return u <= 1.0F ? new Vector3f(l.pivot).lerp(l.joint, u) : new Vector3f(l.joint).lerp(l.end, u - 1.0F);
	}

	/** Point du torse (pixels) : (x, y) dans le torse debout (y de 0 au cou à 12 aux hanches), z = -2 devant, +2 dans le dos. */
	public Vector3f torso(float x, float y, float z) {
		float c = Mth.cos(this.lean), s = Mth.sin(this.lean);
		return new Vector3f(x, this.neck.y + y * c - z * s, this.neck.z + y * s + z * c);
	}
}
