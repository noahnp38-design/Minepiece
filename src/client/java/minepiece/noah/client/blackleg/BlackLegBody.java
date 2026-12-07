package minepiece.noah.client.blackleg;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;

/**
 * Corps du joueur déformé par le squelette de la Jambe Noire : chaque sommet du maillage (fait dans Blender avec les mêmes
 * coordonnées de texture que le skin Minecraft, couche extérieure comprise) suit un ou deux os, mélangés par « dual
 * quaternion » comme le modificateur Armature de Blender (volume préservé : genoux et coudes ne s'écrasent pas). Le skin
 * du joueur est gardé tel quel. Coordonnées en px du modèle, dans le repère du modèle du joueur (couche de rendu).
 */
public final class BlackLegBody {
	/** Pièces à dessiner. */
	public static final int HEAD = 1, TORSO = 2, ARM_R = 4, ARM_L = 8, LEG_R = 16, LEG_L = 32, INNER = 64, OUTER = 128;
	public static final int ALL = HEAD | TORSO | ARM_R | ARM_L | LEG_R | LEG_L | INNER | OUTER;

	private BlackLegBody() {}

	/** Dual quaternions des os (8 valeurs : réel x y z w, dual x y z w) pour la pose. */
	static float[] dualQuats(BlackLegRig.Skeleton s, BlackLegRig.Pose pose, float[] out) {
		int n = pose.bones();
		if (out == null || out.length < n * 8) {
			out = new float[n * 8];
		}
		for (int b = 0; b < n; b++) {
			float qx = pose.rot[b * 4], qy = pose.rot[b * 4 + 1], qz = pose.rot[b * 4 + 2], qw = pose.rot[b * 4 + 3];
			float hx = s.rest()[b * 3], hy = s.rest()[b * 3 + 1], hz = s.rest()[b * 3 + 2];
			// translation t = tête posée - q (tête au repos)
			float cx = 2 * (qy * hz - qz * hy), cy = 2 * (qz * hx - qx * hz), cz = 2 * (qx * hy - qy * hx);
			float rx = hx + qw * cx + (qy * cz - qz * cy);
			float ry = hy + qw * cy + (qz * cx - qx * cz);
			float rz = hz + qw * cz + (qx * cy - qy * cx);
			float tx = pose.head[b * 3] - rx, ty = pose.head[b * 3 + 1] - ry, tz = pose.head[b * 3 + 2] - rz;
			int o = b * 8;
			out[o] = qx;
			out[o + 1] = qy;
			out[o + 2] = qz;
			out[o + 3] = qw;
			// dual = 0.5 * (t, 0) * q
			out[o + 4] = 0.5F * (qw * tx + ty * qz - tz * qy);
			out[o + 5] = 0.5F * (qw * ty + tz * qx - tx * qz);
			out[o + 6] = 0.5F * (qw * tz + tx * qy - ty * qx);
			out[o + 7] = -0.5F * (tx * qx + ty * qy + tz * qz);
		}
		return out;
	}

	private static float[] dqBuffer = new float[20 * 8];
	private static final float[] POS = new float[3], NRM = new float[3], BL = new float[8];

	/**
	 * Écrit les pièces choisies (masque parts) avec le type de rendu donné. color : ARGB multiplié au skin.
	 *
	 * @param lookYaw   rotation de la tête en plus de l'animation (radians, comme le modèle vanilla), 0 sinon
	 * @param lookPitch idem, inclinaison
	 */
	public static void submit(PoseStack poseStack, OrderedSubmitNodeCollector collector, RenderType type, BlackLegRig.Pose pose, boolean slim,
			int parts, int light, int overlay, int color, float lookYaw, float lookPitch) {
		BlackLegRig.Skeleton s = BlackLegRig.skeleton();
		if (s.bones().length == 0 || pose == null) {
			return;
		}
		float[] dq = dualQuats(s, withLook(s, pose, lookYaw, lookPitch), dqBuffer);
		dqBuffer = dq;
		final float[] dqs = dq.clone();
		BlackLegRig.Part[] mesh = slim ? s.slim() : s.wide();
		collector.submitCustomGeometry(poseStack, type, (p, vc) -> {
			for (BlackLegRig.Part part : mesh) {
				if (!wanted(part, parts)) {
					continue;
				}
				emit(vc, p, part, dqs, light, overlay, color);
			}
		});
	}

	private static BlackLegRig.Pose lookPose;

	/** Pose avec la tête tournée vers le regard (modèle vanilla : rotation ZYX, axes du modèle). */
	private static BlackLegRig.Pose withLook(BlackLegRig.Skeleton s, BlackLegRig.Pose pose, float yaw, float pitch) {
		if (Math.abs(yaw) < 1.0E-4F && Math.abs(pitch) < 1.0E-4F) {
			return pose;
		}
		if (lookPose == null || lookPose.bones() != pose.bones()) {
			lookPose = new BlackLegRig.Pose(pose.bones());
		}
		lookPose.copy(pose);
		// q_regard = Ry(yaw) * Rx(pitch), appliqué après l'animation : q' = q_regard * q
		float cy = (float) Math.cos(yaw * 0.5), sy = (float) Math.sin(yaw * 0.5);
		float cp = (float) Math.cos(pitch * 0.5), sp = (float) Math.sin(pitch * 0.5);
		float lx = cy * sp, ly = sy * cp, lz = -sy * sp, lw = cy * cp;
		int h = BlackLegRig.HEAD * 4;
		float qx = pose.rot[h], qy = pose.rot[h + 1], qz = pose.rot[h + 2], qw = pose.rot[h + 3];
		lookPose.rot[h] = lw * qx + lx * qw + ly * qz - lz * qy;
		lookPose.rot[h + 1] = lw * qy - lx * qz + ly * qw + lz * qx;
		lookPose.rot[h + 2] = lw * qz + lx * qy - ly * qx + lz * qw;
		lookPose.rot[h + 3] = lw * qw - lx * qx - ly * qy - lz * qz;
		return lookPose;
	}

	private static boolean wanted(BlackLegRig.Part part, int parts) {
		if ((parts & (part.outer() ? OUTER : INNER)) == 0) {
			return false;
		}
		int bit = switch (part.name()) {
			case "head" -> HEAD;
			case "torso" -> TORSO;
			case "arm.R" -> ARM_R;
			case "arm.L" -> ARM_L;
			case "leg.R" -> LEG_R;
			case "leg.L" -> LEG_L;
			default -> 0;
		};
		return (parts & bit) != 0;
	}

	private static void emit(VertexConsumer vc, PoseStack.Pose pose, BlackLegRig.Part part, float[] dq, int light, int overlay, int color) {
		float[] v = part.verts();
		float[] rn = part.normals();
		for (int q = 0; q < part.quads(); q++) {
			int qb = q * 32;
			// normale : celle du quad au repos, tournée comme son premier sommet
			blend(dq, (int) v[qb + 5], (int) v[qb + 6], v[qb + 7], BL);
			rotate(BL, rn[q * 3], rn[q * 3 + 1], rn[q * 3 + 2], NRM);
			for (int k = 0; k < 4; k++) {
				int o = qb + k * 8;
				blend(dq, (int) v[o + 5], (int) v[o + 6], v[o + 7], BL);
				apply(BL, v[o], v[o + 1], v[o + 2], POS);
				vc.addVertex(pose, POS[0] / 16.0F, POS[1] / 16.0F, POS[2] / 16.0F).setColor(color)
						.setUv(v[o + 3] / 64.0F, v[o + 4] / 64.0F).setOverlay(overlay).setLight(light)
						.setNormal(pose, NRM[0], NRM[1], NRM[2]);
			}
		}
	}

	/** Mélange (normalisé) des dual quaternions des os a et b, poids w pour b. */
	static void blend(float[] dq, int a, int b, float w, float[] out) {
		int oa = a * 8, ob = b * 8;
		float wa = 1.0F - w, wb = w;
		if (a == b || w <= 0.0F) {
			wa = 1.0F;
			wb = 0.0F;
		} else if (dq[oa] * dq[ob] + dq[oa + 1] * dq[ob + 1] + dq[oa + 2] * dq[ob + 2] + dq[oa + 3] * dq[ob + 3] < 0) {
			wb = -wb;
		}
		for (int i = 0; i < 8; i++) {
			out[i] = dq[oa + i] * wa + dq[ob + i] * wb;
		}
		float len = (float) Math.sqrt(out[0] * out[0] + out[1] * out[1] + out[2] * out[2] + out[3] * out[3]);
		if (len < 1.0E-6F) {
			len = 1.0F;
		}
		for (int i = 0; i < 8; i++) {
			out[i] /= len;
		}
	}

	/** v' = r v r* + 2 (d r*).xyz */
	static void apply(float[] dq, float x, float y, float z, float[] out) {
		rotate(dq, x, y, z, out);
		float rx = dq[0], ry = dq[1], rz = dq[2], rw = dq[3];
		float dx = dq[4], dy = dq[5], dz = dq[6], dw = dq[7];
		// t = 2 (rw d - dw r + r x d)
		out[0] += 2 * (rw * dx - dw * rx + (ry * dz - rz * dy));
		out[1] += 2 * (rw * dy - dw * ry + (rz * dx - rx * dz));
		out[2] += 2 * (rw * dz - dw * rz + (rx * dy - ry * dx));
	}

	static void rotate(float[] q, float x, float y, float z, float[] out) {
		float qx = q[0], qy = q[1], qz = q[2], qw = q[3];
		float tx = 2 * (qy * z - qz * y), ty = 2 * (qz * x - qx * z), tz = 2 * (qx * y - qy * x);
		out[0] = x + qw * tx + (qy * tz - qz * ty);
		out[1] = y + qw * ty + (qz * tx - qx * tz);
		out[2] = z + qw * tz + (qx * ty - qy * tx);
	}
}
