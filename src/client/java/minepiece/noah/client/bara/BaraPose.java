package minepiece.noah.client.bara;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;

/** Applique au modèle du joueur la pose calculée par BaraAnim (les vrais membres, avec leur skin et leur seconde couche). */
public final class BaraPose {
	private BaraPose() {}

	public static void apply(HumanoidModel<?> m, BaraAnim.Pose p) {
		ModelPart[] parts = {m.head, m.body, m.rightArm, m.leftArm, m.rightLeg, m.leftLeg};
		for (int i = 0; i < parts.length; i++) {
			ModelPart part = parts[i];
			part.x += p.off[i][0];
			part.y += p.off[i][1];
			part.z += p.off[i][2];
			if (p.setRot[i]) {
				part.xRot = p.abs[i][0];
				part.yRot = p.abs[i][1];
				part.zRot = p.abs[i][2];
			} else {
				part.xRot += p.rot[i][0];
				part.yRot += p.rot[i][1];
				part.zRot += p.rot[i][2];
			}
		}
	}
}
