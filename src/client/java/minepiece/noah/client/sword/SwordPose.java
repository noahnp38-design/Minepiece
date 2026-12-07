package minepiece.noah.client.sword;

import minepiece.noah.client.sword.tech.TechAnim;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Pose du joueur pendant le dégainage et le rangement (tables SwordMoves, résolues dans Blender par
 * tools/blender/make_sword_anims.py) : torse penché / tourné autour de la taille, bras, tête. Appliqué à la fin de
 * HumanoidModel.setupAnim (le joueur ET son armure suivent). Les jambes et le bassin restent ceux de Minecraft (marche,
 * accroupi) : la ceinture et les fourreaux y sont accrochés, la pose du bassin est notée dans le SwordView.
 */
public final class SwordPose {
	private SwordPose() {}

	private static final Vector3f RIGHT_PIVOT = new Vector3f(-5, 2, 0);
	private static final Vector3f LEFT_PIVOT = new Vector3f(5, 2, 0);

	public static Matrix4f partMatrix(ModelPart p) {
		return SwordGearMath.part(p.x, p.y, p.z, p.xRot, p.yRot, p.zRot);
	}

	public static void apply(HumanoidModel<?> model, HumanoidRenderState state) {
		SwordView v = state.getData(SwordView.KEY);
		if (v == null) return;
		Matrix4f pelvis = partMatrix(model.body);
		boolean player = model instanceof PlayerModel;
		if (player || !v.pelvisSet) {
			v.pelvis.set(pelvis);
			v.pelvisSet = true;
		}
		if (v.inTechnique()) {
			technique(model, v, pelvis, player);
			return;
		}
		if (v.anim == null || v.weight <= 0.0F) return;
		float k = v.weight;
		Matrix4f body = new Matrix4f(pelvis).mul(SwordGearMath.torso(v.sample(0) * k, v.sample(1) * k, v.sample(2) * k));
		Matrix4f inv = new Matrix4f(pelvis).invert();

		// tête : suit le torse, la rotation de l'animation s'ajoute au regard
		Vector3f head = inv.transformPosition(new Vector3f(model.head.x, model.head.y, model.head.z));
		body.transformPosition(head);
		model.head.x = head.x;
		model.head.y = head.y;
		model.head.z = head.z;
		model.head.xRot += v.sample(3) * k;
		model.head.yRot += v.sample(4) * k;

		float dy = v.slim ? 0.5F : 0.0F;
		arm(model.rightArm, body, new Vector3f(RIGHT_PIVOT).add(0, dy, 0), v.sample(5), v.sample(6), v.sample(7), k);
		arm(model.leftArm, body, new Vector3f(LEFT_PIVOT).add(0, dy, 0), v.sample(8), v.sample(9), v.sample(10), k);
		set(model.body, body, 1.0F);
	}

	/** Centre du bassin (rotation du corps entier pendant une technique). */
	private static final Vector3f HIP_CENTER = new Vector3f(0, 12, 0);
	private static final Vector3f RIGHT_HIP = new Vector3f(-1.9F, 12, 0);
	private static final Vector3f LEFT_HIP = new Vector3f(1.9F, 12, 0);

	/**
	 * Pose d'une technique d'épéiste (TechAnim, résolue dans Blender par tools/blender/make_sword_techniques.py) : bassin
	 * (décalage et rotation autour de son centre), torse autour de la taille, tête (s'ajoute au regard), bras (épaule,
	 * coude, poignet) et jambes (hanche, genou). Sur le modèle du joueur, les bras et jambes vanilla sont cachés : ils sont
	 * redessinés pliés par TechLimbsModel (SwordGearLayer). L'armure suit le segment haut de chaque membre.
	 */
	private static void technique(HumanoidModel<?> model, SwordView v, Matrix4f pelvis, boolean player) {
		TechAnim a = v.techAnim;
		float t = v.techTick, k = v.techWeight;
		float[] c = new float[TechAnim.SWORDS];
		for (int i = 0; i < c.length; i++) c[i] = a.sample(t, i);

		// bassin : pose de l'animation, mélangée avec celle de Minecraft (accroupi compris)
		Matrix4f animRoot = new Matrix4f().translation(c[TechAnim.ROOT], c[TechAnim.ROOT + 1], c[TechAnim.ROOT + 2])
				.translate(HIP_CENTER).rotateY(c[TechAnim.ROOT_ROT + 1]).rotateX(c[TechAnim.ROOT_ROT]).rotateZ(c[TechAnim.ROOT_ROT + 2])
				.translate(-HIP_CENTER.x, -HIP_CENTER.y, -HIP_CENTER.z);
		Matrix4f root = SwordGearMath.blend(pelvis, animRoot, k, HIP_CENTER);
		Matrix4f body = new Matrix4f(root).mul(SwordGearMath.torso(c[TechAnim.TORSO] * k, c[TechAnim.TORSO + 1] * k, c[TechAnim.TORSO + 2] * k));
		Matrix4f inv = new Matrix4f(pelvis).invert();

		// tête : portée par le torse, son orientation reste celle du regard (plus l'animation)
		Vector3f head = inv.transformPosition(new Vector3f(model.head.x, model.head.y, model.head.z));
		body.transformPosition(head);
		model.head.x = head.x;
		model.head.y = head.y;
		model.head.z = head.z;
		model.head.xRot += c[TechAnim.HEAD] * k;
		model.head.yRot += c[TechAnim.HEAD + 1] * k;
		model.head.zRot += c[TechAnim.HEAD + 2] * k;

		float dy = v.slim ? 0.5F : 0.0F;
		int ra = TechAnim.R_ARM, la = TechAnim.L_ARM, rl = TechAnim.R_LEG, ll = TechAnim.L_LEG;
		arm(model.rightArm, body, new Vector3f(RIGHT_PIVOT).add(0, dy, 0), c[ra], c[ra + 1], c[ra + 2], k);
		arm(model.leftArm, body, new Vector3f(LEFT_PIVOT).add(0, dy, 0), c[la], c[la + 1], c[la + 2], k);
		arm(model.rightLeg, root, RIGHT_HIP, c[rl], c[rl + 1], c[rl + 2], k);
		arm(model.leftLeg, root, LEFT_HIP, c[ll], c[ll + 1], c[ll + 2], k);
		set(model.body, body, 1.0F);

		if (!player) return;
		v.pelvis.set(root);
		float rElbow = c[ra + 3] * k, lElbow = c[la + 3] * k, rKnee = c[rl + 3] * k, lKnee = c[ll + 3] * k;
		float[] limbs = new float[28];
		store(limbs, 0, model.rightArm, rElbow);
		store(limbs, 1, model.leftArm, lElbow);
		store(limbs, 2, model.rightLeg, rKnee);
		store(limbs, 3, model.leftLeg, lKnee);
		v.limbs = limbs;
		model.rightArm.visible = false;
		model.leftArm.visible = false;
		model.rightLeg.visible = false;
		model.leftLeg.visible = false;
		float slim = v.slim ? 0.5F : 0.0F;
		v.rHand.set(hand(model.rightArm, slim, rElbow, c[ra + 4] * k, c[ra + 5] * k, c[ra + 6] * k, SwordGearMath.HAND_RIGHT));
		v.lHand.set(hand(model.leftArm, -slim, lElbow, c[la + 4] * k, c[la + 5] * k, c[la + 6] * k, SwordGearMath.HAND_LEFT));
		v.handsSet = true;
	}

	private static void store(float[] out, int i, ModelPart p, float bend) {
		int b = i * 7;
		out[b] = p.x;
		out[b + 1] = p.y;
		out[b + 2] = p.z;
		out[b + 3] = p.xRot;
		out[b + 4] = p.yRot;
		out[b + 5] = p.zRot;
		out[b + 6] = bend;
	}

	/**
	 * Repère de la main (celui de ItemInHandLayer) : bras, puis avant-bras plié au coude (0, 4, 0), puis poignet tourné
	 * autour du point tenu. Mêmes formules que TechLimbsModel et que le script Blender.
	 */
	public static Matrix4f hand(ModelPart arm, float shift, float elbow, float wx, float wy, float wz, Vector3f grip) {
		return new Matrix4f().translation(shift, 0, 0).mul(partMatrix(arm))
				.translate(0, 4, 0).rotateX(-elbow).translate(0, -4, 0)
				.translate(grip).rotateZYX(wz, wy, wx).translate(-grip.x, -grip.y, -grip.z);
	}

	private static void arm(ModelPart arm, Matrix4f body, Vector3f pivot, float x, float y, float z, float k) {
		Matrix4f m = new Matrix4f(body).mul(SwordGearMath.part(pivot.x, pivot.y, pivot.z, x, y, z));
		set(arm, m, k);
	}

	/** Pièce placée selon la matrice m (mélange k avec sa pose actuelle). */
	private static void set(ModelPart p, Matrix4f m, float k) {
		Vector3f t = m.getTranslation(new Vector3f());
		Vector3f r = SwordGearMath.eulerZYX(m);
		if (k >= 1.0F) {
			p.x = t.x;
			p.y = t.y;
			p.z = t.z;
			p.xRot = r.x;
			p.yRot = r.y;
			p.zRot = r.z;
			return;
		}
		p.x = Mth.lerp(k, p.x, t.x);
		p.y = Mth.lerp(k, p.y, t.y);
		p.z = Mth.lerp(k, p.z, t.z);
		p.xRot = p.xRot + Mth.wrapDegrees((r.x - p.xRot) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD * k;
		p.yRot = p.yRot + Mth.wrapDegrees((r.y - p.yRot) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD * k;
		p.zRot = p.zRot + Mth.wrapDegrees((r.z - p.zRot) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD * k;
	}
}
