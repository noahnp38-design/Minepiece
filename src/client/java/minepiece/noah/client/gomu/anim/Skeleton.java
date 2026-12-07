package minepiece.noah.client.gomu.anim;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Squelette du joueur pendant une technique du Gomu Gomu no Mi, résolu à partir d'une BodyPose, en espace modèle
 * (pixels ; y vers le bas, avant = -z, droite du joueur = -x ; cou du modèle debout en (0, 0, 0), pieds à y = 24) :
 *  - bassin (position, rotation), torse (orientation complète : penché, tourné sur sa colonne, incliné), cou, tête ;
 *  - quatre membres en deux segments (épaule -> coude -> main, hanche -> genou -> pied), placés par cinématique inverse :
 *    pieds plantés au sol, genoux pliés vers l'avant et l'extérieur, coudes vers l'arrière ;
 *  - rotations des parties au format des ModelPart (angles ZYX), y compris la torsion des segments.
 * Les bras élastiques (étirés) ne sont pas dessinés par le modèle : leur épaule (pivot) sert de point de départ au bras
 * élastique dessiné dans le monde, via la même transformation que le rendu du joueur (toWorld) : rien ne se décale.
 */
public final class Skeleton {
	public static final float ARM_UPPER = 4.0F, ARM_LOWER = 6.0F, LEG_UPPER = 6.0F, LEG_LOWER = 6.0F;

	/** Un membre : pivot (épaule ou hanche), articulation (coude ou genou), bout ; rotations (ZYX) du haut, puis du bas (relative). */
	public static final class Limb {
		public final Vector3f pivot = new Vector3f(), joint = new Vector3f(), end = new Vector3f();
		public final Vector3f upperRot = new Vector3f(), lowerRot = new Vector3f();
		/** Dessiné par le modèle articulé (faux : bras élastique, dessiné dans le monde). */
		public boolean visible = true;
	}

	public final Vector3f hip = new Vector3f(), neck = new Vector3f();
	public final Quaternionf pelvis = new Quaternionf(), torso = new Quaternionf();
	/** Rotation du torse au format ModelPart (x, y, z). */
	public final Vector3f torsoRot = new Vector3f();
	public float headPitch, headYaw, headRoll;
	/** Tête tenue dans une direction fixe (passage en Gear Second : 0 = elle suit le regard, 1 = regard baissé headAbsPitch). */
	public float headAbsolute, headAbsPitch;
	public final Limb rightArm = new Limb(), leftArm = new Limb(), rightLeg = new Limb(), leftLeg = new Limb();
	public boolean slim;

	private Skeleton() {}

	/** Squelette de la pose p ; elasticR / elasticL : bras étirés (non dessinés par le modèle). */
	public static Skeleton solve(BodyPose p, boolean slim, boolean elasticR, boolean elasticL) {
		Skeleton s = new Skeleton();
		s.slim = slim;
		s.hip.set(p.hipX, 12.0F + p.hipY, p.hipZ);
		s.pelvis.rotationY(p.pelvisYaw);
		s.torso.rotationY(p.pelvisYaw).rotateX(p.lean).rotateY(p.twist).rotateZ(-p.roll);
		s.torso.getEulerAnglesZYX(s.torsoRot);
		s.neck.set(s.hip).add(s.torso.transform(new Vector3f(0, -12.0F, 0)));
		s.headPitch = p.headPitch;
		s.headYaw = p.headYaw;
		s.headRoll = p.headRoll;
		// épaules : sur le torse, deux pixels sous le haut (deux et demi pour les bras fins, comme le modèle vanilla)
		float sy = slim ? 2.5F : 2.0F;
		s.rightArm.pivot.set(s.torsoPoint(-5.0F, sy, 0));
		s.leftArm.pivot.set(s.torsoPoint(5.0F, sy, 0));
		s.rightLeg.pivot.set(s.hip).add(s.pelvis.transform(new Vector3f(-1.9F, 0, 0)));
		s.leftLeg.pivot.set(s.hip).add(s.pelvis.transform(new Vector3f(1.9F, 0, 0)));
		// jambes : pieds au sol, genoux vers l'avant et l'extérieur
		Vector3f front = s.pelvis.transform(new Vector3f(0, 0, -1));
		Vector3f out = s.pelvis.transform(new Vector3f(-1, 0, 0));
		ik(s.rightLeg, LEG_UPPER, LEG_LOWER, new Vector3f(p.footRX, 24.0F - p.footRLift, p.footRZ),
				new Vector3f(front).add(new Vector3f(out).mul(p.kneeOut)), front);
		ik(s.leftLeg, LEG_UPPER, LEG_LOWER, new Vector3f(p.footLX, 24.0F - p.footLLift, p.footLZ),
				new Vector3f(front).add(new Vector3f(out).mul(-p.kneeOut)), front);
		// bras libres : main placée dans le repère du torse, coude vers l'arrière (et un peu vers l'extérieur)
		Vector3f tFront = s.torso.transform(new Vector3f(0, 0, -1));
		s.rightArm.visible = !elasticR;
		s.leftArm.visible = !elasticL;
		armIk(s, s.rightArm, -1, p.handRX, p.handRY, p.handRZ, p.elbowROut, tFront);
		armIk(s, s.leftArm, 1, p.handLX, p.handLY, p.handLZ, p.elbowLOut, tFront);
		return s;
	}

	/** Squelette du passage en Gear Second (Gear2Rig : torse penché, poing au sol, main sur le genou). */
	public static Skeleton fromGear2(minepiece.noah.client.gomu.gear2.Gear2Rig r, boolean slim) {
		Skeleton s = new Skeleton();
		s.slim = slim;
		s.hip.set(r.hip);
		s.neck.set(r.neck);
		s.torso.rotationX(r.lean);
		s.torsoRot.set(r.lean, 0, 0);
		s.pelvis.identity();
		s.headAbsolute = r.k;
		s.headAbsPitch = r.headDown;
		minepiece.noah.client.gomu.gear2.Gear2Rig.Limb[] src = {r.rightArm, r.leftArm, r.rightLeg, r.leftLeg};
		Limb[] dst = {s.rightArm, s.leftArm, s.rightLeg, s.leftLeg};
		for (int i = 0; i < 4; i++) {
			dst[i].pivot.set(src[i].pivot);
			dst[i].joint.set(src[i].joint);
			dst[i].end.set(src[i].end);
			dst[i].upperRot.set(src[i].upperX, 0, src[i].upperZ);
			dst[i].lowerRot.set(src[i].lowerX, 0, src[i].lowerZ);
		}
		return s;
	}

	private static void armIk(Skeleton s, Limb l, int side, float hx, float hy, float hz, float elbowOut, Vector3f front) {
		Vector3f target = new Vector3f(l.pivot).add(s.torso.transform(new Vector3f(hx, hy, hz)));
		Vector3f pole = s.torso.transform(new Vector3f(side * (0.35F + elbowOut), 0.25F, 1.0F));
		ik(l, ARM_UPPER, ARM_LOWER, target, pole, front);
	}

	/** Point du torse (pixels, repère du torse, depuis le cou) -> espace modèle. */
	public Vector3f torsoPoint(float x, float y, float z) {
		return new Vector3f(neck).add(torso.transform(new Vector3f(x, y, z)));
	}

	/** Direction du repère du torse -> espace modèle. */
	public Vector3f torsoDir(float x, float y, float z) {
		return torso.transform(new Vector3f(x, y, z));
	}

	// ================================================================== cinématique inverse

	/**
	 * Deux segments a et b : articulation dans le plan (pivot, cible, pôle), du côté du pôle ; puis orientation des deux
	 * segments (axe +y du segment vers le bas du membre, face avant -z tournée vers front).
	 */
	static void ik(Limb l, float a, float b, Vector3f target, Vector3f pole, Vector3f front) {
		Vector3f d = new Vector3f(target).sub(l.pivot);
		float dist = d.length();
		Vector3f dir = dist < 1.0E-4F ? new Vector3f(0, 1, 0) : new Vector3f(d).div(dist);
		dist = Mth.clamp(dist, Math.abs(a - b) + 0.01F, a + b - 0.001F);
		float cosA = Mth.clamp((a * a + dist * dist - b * b) / (2.0F * a * dist), -1.0F, 1.0F);
		float sinA = (float) Math.sqrt(1.0F - cosA * cosA);
		Vector3f n = new Vector3f(pole).sub(new Vector3f(dir).mul(pole.dot(dir)));
		if (n.lengthSquared() < 1.0E-6F) {
			n.set(0, 0, -1).sub(new Vector3f(dir).mul(-dir.z));
		}
		n.normalize();
		l.joint.set(l.pivot).add(new Vector3f(dir).mul(a * cosA)).add(new Vector3f(n).mul(a * sinA));
		l.end.set(l.pivot).add(new Vector3f(dir).mul(dist));
		Vector3f up = new Vector3f(l.joint).sub(l.pivot).normalize();
		Vector3f lo = new Vector3f(l.end).sub(l.joint);
		if (lo.lengthSquared() < 1.0E-8F) {
			lo.set(up);
		}
		lo.normalize();
		Quaternionf qu = basis(up, front);
		Vector3f front2 = qu.transform(new Vector3f(0, 0, -1));
		Quaternionf ql = basis(lo, front2);
		Quaternionf rel = new Quaternionf(qu).conjugate().mul(ql);
		qu.getEulerAnglesZYX(l.upperRot);
		rel.getEulerAnglesZYX(l.lowerRot);
	}

	/** Orientation qui envoie l'axe local +y sur y et la face avant (-z local) vers front (projeté). */
	static Quaternionf basis(Vector3f y, Vector3f front) {
		Vector3f f = new Vector3f(front).sub(new Vector3f(y).mul(front.dot(y)));
		if (f.lengthSquared() < 1.0E-6F) {
			Vector3f alt = Math.abs(y.z) < 0.9F ? new Vector3f(0, 0, -1) : new Vector3f(1, 0, 0);
			f.set(alt).sub(new Vector3f(y).mul(alt.dot(y)));
		}
		f.normalize();
		Vector3f z = new Vector3f(f).negate();
		Vector3f x = new Vector3f(y).cross(z).normalize();
		return new Quaternionf().setFromNormalized(new Matrix3f(x, y, z));
	}

	// ================================================================== espace modèle -> monde

	/**
	 * Matrice espace modèle (pixels) -> monde, relative à la position du joueur, identique au rendu du joueur :
	 * décalage accroupi, échelle de l'entité, orientation du corps (bodyYaw, degrés), inclinaison de tout le corps
	 * (wholeLean, degrés, GomuFx.body), retournement du modèle, échelle 15/16, pieds au sol.
	 */
	public static Matrix4f toWorld(float bodyYaw, float scale, float wholeLean, boolean crouching) {
		Matrix4f m = new Matrix4f();
		if (crouching) {
			m.translate(0, scale * -2.0F / 16.0F, 0);
		}
		m.scale(scale);
		m.rotateY((180.0F - bodyYaw) * Mth.DEG_TO_RAD);
		if (wholeLean != 0.0F) {
			m.translate(0, 0.9F, 0).rotateX(-wholeLean * Mth.DEG_TO_RAD).translate(0, -0.9F, 0);
		}
		m.scale(-1.0F, -1.0F, 1.0F);
		m.scale(0.9375F);
		m.translate(0, -1.501F, 0);
		m.scale(1.0F / 16.0F);
		return m;
	}

	/** Point du modèle (pixels) -> monde. */
	public static Vec3 world(Matrix4f m, Vec3 entityPos, Vector3f modelPoint) {
		Vector3f v = m.transformPosition(new Vector3f(modelPoint));
		return entityPos.add(v.x, v.y, v.z);
	}

	/** Direction du modèle -> monde (normalisée). */
	public static Vec3 worldDir(Matrix4f m, Vector3f modelDir) {
		Vector3f v = m.transformDirection(new Vector3f(modelDir)).normalize();
		return new Vec3(v.x, v.y, v.z);
	}
}
