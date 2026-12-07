package minepiece.noah.client.sword;

import minepiece.noah.sword.SwordProfiles;
import minepiece.noah.sword.SwordProfiles.Profile;
import minepiece.noah.sword.SwordProfiles.Vec;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Repères des sabres portés, IDENTIQUES à tools/blender/sword_gear_common.py (les animations y sont résolues avec les
 * mêmes formules). Toutes les matrices vont du repère du modèle d'objet (unités Blockbench) aux pixels du modèle de
 * joueur (y vers le bas, avant vers -z, gauche du perso vers +x), dans le repère du bassin, du bras ou de la tête.
 */
public final class SwordGearMath {
	private SwordGearMath() {}

	public static final float DEG = (float) (Math.PI / 180.0);
	/** Porté sur la hanche : axe de la lame vers l'arrière (+z), tranchant vers le haut (-y), face extérieure vers +x. */
	private static final Matrix3f HIP_BASE = new Matrix3f(new Vector3f(0, 0, 1), new Vector3f(0, -1, 0), new Vector3f(1, 0, 0));
	/** Dans la bouche : lame vers la gauche du perso (+x), tranchant vers l'avant (-z). */
	private static final Matrix3f MOUTH_BASE = new Matrix3f(new Vector3f(1, 0, 0), new Vector3f(0, 0, -1), new Vector3f(0, 1, 0));
	/** Origine de la main dans le repère du bras (ItemInHandLayer : rotX(-90) rotY(180) translate(±1, 2, -10) px). */
	public static final Vector3f HAND_RIGHT = new Vector3f(-1, 10, -2);
	public static final Vector3f HAND_LEFT = new Vector3f(1, 10, -2);

	public static Vector3f v(Vec v) {
		return new Vector3f(v.x(), v.y(), v.z());
	}

	/** Colonnes : axe de la lame, côté du tranchant, face extérieure (repère direct). */
	public static Matrix3f itemFrame(Profile p) {
		Vector3f a = v(p.axis()).normalize();
		Vector3f u = v(p.edge()).normalize();
		Vector3f w = new Vector3f(a).cross(u);
		return new Matrix3f(a, u, w);
	}

	private static Matrix4f place(Vector3f anchor, Matrix3f rot, float scale, Vector3f itemPoint) {
		Matrix3f r = new Matrix3f(rot).scale(scale);
		return new Matrix4f().translation(anchor).mul(new Matrix4f().set(r)).translate(-itemPoint.x, -itemPoint.y, -itemPoint.z);
	}

	/** Fourreau porté sur la hanche (bouche au point anchor), repère du bassin. extraPitch / extraYaw : balancement (degrés). */
	public static Matrix4f sheath(Profile p, SwordProfiles.HipSlot s, float dx, float extraPitch, float extraYaw) {
		float pitch = (s.pitch() + p.beltPitch() + extraPitch) * DEG;
		float yaw = (s.yaw() + p.beltYaw() + extraYaw) * DEG;
		float roll = (s.roll() + p.beltRoll()) * DEG;
		Matrix3f hip = new Matrix3f().rotationY(yaw).mul(new Matrix3f().rotationX(-pitch)).mul(new Matrix3f().rotationZ(roll));
		Matrix3f r = hip.mul(HIP_BASE).mul(itemFrame(p).transpose());
		Vector3f anchor = v(s.anchor()).add(v(p.beltOffset())).add(dx, 0, 0);
		return place(anchor, r, p.scale(), v(p.koiguchi()));
	}

	/** Arme portée dans le dos (sans fourreau) : garde au point anchor, lame vers down. */
	public static Matrix4f back(Profile p) {
		SwordProfiles.Back b = p.back();
		Vector3f d = v(b.down()).normalize();
		Vector3f e = v(b.edge());
		e.sub(new Vector3f(d).mul(e.dot(d))).normalize();
		Vector3f w = new Vector3f(d).cross(e);
		Matrix3f r = new Matrix3f(d, e, w).mul(itemFrame(p).transpose());
		return place(v(b.anchor()), r, p.scale(), v(p.koiguchi()));
	}

	/** Objet -> repère du bras : exactement ItemInHandLayer + ItemTransform.apply (3e personne). */
	public static Matrix4f hand(Profile p, boolean left) {
		SwordProfiles.Display d = left ? p.left() : p.right();
		float rx = d.rotation().x(), ry = d.rotation().y(), rz = d.rotation().z(), tx = d.translation().x();
		if (left) {   // ItemTransform.apply(leftHand = true)
			ry = -ry;
			rz = -rz;
			tx = -tx;
		}
		Matrix4f m = new Matrix4f().rotationX(-90 * DEG).rotateY(180 * DEG);
		m.translate(left ? -1 : 1, 2, -10);
		m.translate(tx, d.translation().y(), d.translation().z());
		m.rotateXYZ(rx * DEG, ry * DEG, rz * DEG);
		m.scale(d.scale());
		m.translate(-8, -8, -8);
		return m;
	}

	/** Objet -> repère de la tête : la poignée serrée entre les dents, devant le visage. */
	public static Matrix4f mouth(Profile p, Vec anchor) {
		Matrix3f r = new Matrix3f(MOUTH_BASE).mul(itemFrame(p).transpose());
		return place(v(anchor), r, p.scale(), v(p.mouthGrip()));
	}

	/** Sabre sorti de la fraction f de sa lame, dans l'axe de son fourreau. */
	public static Matrix4f slide(Matrix4f sheath, Profile p, float f) {
		Vector3f a = v(p.axis()).normalize().mul(-f * p.bladeLength());
		return new Matrix4f(sheath).translate(a);
	}

	/** Fourreau reculé de pull px le long de son axe (saya-biki). */
	public static Matrix4f pulled(Matrix4f sheath, Profile p, float pull) {
		if (pull == 0.0F) return sheath;
		Vector3f axis = sheath.transformDirection(v(p.axis()).normalize(), new Vector3f()).normalize().mul(pull);
		return new Matrix4f().translation(axis).mul(sheath);
	}

	/** Mélange de deux poses autour du point tenu (repère de l'objet) : rotation sphérique, point tenu en ligne droite. */
	public static Matrix4f blend(Matrix4f a, Matrix4f b, float w, Vector3f pivot) {
		if (w <= 0.0F) return a;
		if (w >= 1.0F) return b;
		float s = (float) Math.cbrt(a.determinant3x3());
		Quaternionf qa = a.getNormalizedRotation(new Quaternionf());
		Quaternionf qb = b.getNormalizedRotation(new Quaternionf());
		Quaternionf q = qa.slerp(qb, w, new Quaternionf());
		Vector3f pa = a.transformPosition(new Vector3f(pivot));
		Vector3f pb = b.transformPosition(new Vector3f(pivot));
		Vector3f p = pa.lerp(pb, w);
		Matrix4f r = new Matrix4f().rotation(q).scale(s);
		Vector3f rp = r.transformPosition(new Vector3f(pivot));
		return new Matrix4f().translation(p.sub(rp)).mul(r);
	}

	/** Matrice d'une pièce (ModelPart.translateAndRotate) en px : pivot puis Rz * Ry * Rx. */
	public static Matrix4f part(float x, float y, float z, float xRot, float yRot, float zRot) {
		return new Matrix4f().translation(x, y, z).rotateZYX(zRot, yRot, xRot);
	}

	/** Torse penché / tourné / incliné autour de la taille (0, 12, 0) du bassin. */
	public static Matrix4f torso(float lean, float twist, float roll) {
		return new Matrix4f().translation(0, 12, 0).rotateY(twist).rotateX(lean).rotateZ(roll).translate(0, -12, 0);
	}

	/** Angles (xRot, yRot, zRot) d'une rotation Rz * Ry * Rx (ModelPart). */
	public static Vector3f eulerZYX(Matrix4f m) {
		float m20 = m.m02(), m21 = m.m12(), m22 = m.m22(), m10 = m.m01(), m00 = m.m00();
		float sy = (float) Math.sqrt(m00 * m00 + m10 * m10);
		float y = (float) Math.atan2(-m20, sy);
		float x = (float) Math.atan2(m21, m22);
		float z = (float) Math.atan2(m10, m00);
		return new Vector3f(x, y, z);
	}
}
