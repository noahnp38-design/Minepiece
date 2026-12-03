package minepiece.noah.client.buki;

import minepiece.noah.ability.buki.BukiAbilities;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;

/**
 * Buki Buki no Mi : poses du joueur, appelées à la fin de PlayerModel.setupAnim (mixin/PlayerModelMixin), après les
 * autres fruits.
 *  W Revolver Arm : le bras droit se tend vers le viseur (l'avant-bras devient le revolver), la main gauche le soutient,
 *                   recul au tir ;
 *  X Gatling Girl : la jambe droite tendue vers le viseur (la Gatling), poings sur les hanches, tremblement pendant la
 *                   rafale ;
 *  C Espada Girl  : le haut du corps est devenu la lame (tête, buste et bras cachés) ; jambes écartées, plantées : la
 *                   poignée de l'épée.
 * Le bras droit (W) est raccourci au coude, la jambe droite (X) au genou : l'arme (BukiLayer) prend la suite.
 */
public final class BukiPose {
	private BukiPose() {}

	public static void apply(HumanoidModel<?> m, BukiFx.View v) {
		if (v == null) {
			return;
		}
		switch (v.action()) {
			case BukiAbilities.ACT_REVOLVER -> revolver(m, v);
			case BukiAbilities.ACT_GATLING, BukiAbilities.ACT_GATLING_STOP -> gatling(m, v);
			case BukiAbilities.ACT_ESPADA -> espada(m, v);
			default -> {}
		}
	}

	static void blend(ModelPart part, float x, float y, float z, float w) {
		part.xRot = Mth.lerp(w, part.xRot, x);
		part.yRot = Mth.lerp(w, part.yRot, y);
		part.zRot = Mth.lerp(w, part.zRot, z);
	}

	/** Jambe droite pointée vers le viseur (la tête donne le tangage). */
	static void aimLeg(HumanoidModel<?> m, float w, float lift) {
		blend(m.rightLeg, m.head.xRot - Mth.HALF_PI - lift, m.head.yRot, 0.0F, w);
		m.rightLeg.yScale = Mth.lerp(w, 1.0F, 0.46F);
	}

	/** Bras droit tendu vers le viseur ; l'avant-bras (raccourci au coude) devient le revolver ; recul au tir. */
	static void revolver(HumanoidModel<?> m, BukiFx.View v) {
		float w = BukiFx.sm(v.t() / 3.0F) * (1.0F - BukiFx.sm((v.t() - (BukiAbilities.REVOLVER_TICKS - 4)) / 4.0F));
		float kick = BukiFx.recoil(v.t()) * 0.45F;
		blend(m.rightArm, m.head.xRot - Mth.HALF_PI - kick, m.head.yRot, 0.0F, w);
		m.rightArm.yScale = Mth.lerp(v.form(), 1.0F, 0.45F);
		// la main gauche soutient le canon, jambes campées
		blend(m.leftArm, m.head.xRot - 1.1F, m.head.yRot + 0.55F, 0.0F, w);
		blend(m.rightLeg, -0.12F, 0.0F, 0.06F, w);
		blend(m.leftLeg, 0.2F, 0.0F, -0.08F, w);
		blend(m.body, -0.06F * kick, 0.0F, 0.0F, w);
	}

	static void gatling(HumanoidModel<?> m, BukiFx.View v) {
		float w = v.action() == BukiAbilities.ACT_GATLING ? BukiFx.sm(v.t() / 4.0F) : v.form();
		boolean firing = v.action() == BukiAbilities.ACT_GATLING && v.t() > BukiAbilities.GATLING_FIRE;
		float shake = firing ? Mth.sin(v.t() * 3.3F) * 0.025F : 0.0F;
		aimLeg(m, w, shake);
		m.rightLeg.yScale = Mth.lerp(v.form(), 1.0F, 0.46F);
		blend(m.leftLeg, 0.1F, 0.0F, -0.08F, w);
		blend(m.body, -0.1F + shake, 0.0F, 0.0F, w);
		// poings sur les hanches
		blend(m.rightArm, -0.25F, 0.0F, 0.75F, w);
		blend(m.leftArm, -0.25F, 0.0F, -0.75F, w);
	}

	static void espada(HumanoidModel<?> m, BukiFx.View v) {
		if (v.blade() > 0.02F) {
			m.head.visible = false;
			m.body.visible = false;
			m.rightArm.visible = false;
			m.leftArm.visible = false;
		}
		float w = BukiFx.sm(v.t() / 4.0F);
		blend(m.rightLeg, 0.0F, 0.0F, 0.16F, w);
		blend(m.leftLeg, 0.0F, 0.0F, -0.16F, w);
	}
}
