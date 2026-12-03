package minepiece.noah.client.gomu;

import minepiece.noah.ability.gomu.GomuAbilities;
import minepiece.noah.client.gomu.arm.ElasticArmState;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;

/**
 * Gomu Gomu no Mi : poses du joueur, appelées à la fin de PlayerModel.setupAnim (mixin/PlayerModelMixin).
 *  - pendant une technique, seuls les bras étirés sont cachés (dessinés dans le monde par arm/ElasticArmRenderer) ; tout
 *    le corps se penche (GomuFx.body), les jambes prennent appui, le torse tourne à chaque coup du Gatling ;
 *  - Gear Second : posture basse, penché en avant, prêt à bondir ;
 *  - Gear Fourth (Boundman) : haut du corps gonflé (torse et bras énormes), jambes fléchies, le corps rebondit sans
 *    arrêt sur place.
 */
public final class GomuPose {
	private GomuPose() {}

	public static void apply(HumanoidModel<?> m, GomuFx.View v) {
		if (v == null) {
			return;
		}
		if (v.gear() == GomuAbilities.FOURTH) {
			boundman(m, v);
		} else if (v.gear() == GomuAbilities.SECOND && v.action() == GomuAbilities.ACT_NONE) {
			float w = GomuFx.sm(v.gearT() / 6.0F);
			blend(m.body, 0.32F, 0.0F, 0.0F, w);
			blend(m.rightLeg, -0.35F, 0.0F, 0.06F, w);
			blend(m.leftLeg, 0.25F, 0.0F, -0.06F, w);
			shift(m, 0, 1.2F * w, -1.4F * w);
		}
		ElasticArmState s = v.state();
		if (s == null) {
			return;
		}
		// fin annoncée : la pose se relâche en même temps que les bras reviennent
		float relax = s.endAt >= 0 ? GomuFx.sm((float) (v.t() - (s.endAt - s.start)) / 5.0F) : 0.0F;
		switch (v.action()) {
			case GomuAbilities.ACT_PISTOL -> {
				// seul le bras droit est étiré (dessiné dans le monde) ; le gauche reste en garde, jambes en appui
				m.rightArm.visible = false;
				float k = GomuFx.sm(v.t() / 2.0F) * (1.0F - relax);
				blend(m.leftArm, -0.55F, 0.25F, 0.12F, k);
				blend(m.rightLeg, -0.3F, 0.0F, 0.08F, k);
				blend(m.leftLeg, 0.35F, 0.0F, -0.08F, k);
			}
			case GomuAbilities.ACT_GATLING -> {
				m.rightArm.visible = false;
				m.leftArm.visible = false;
				float k = GomuFx.sm(v.t() / 3.0F) * (1.0F - relax);
				// le torse tourne d'un côté à l'autre à chaque coup (bras alterné)
				int every = Math.max(1, s.phase(1));
				float twist = Mth.sin((v.t() - 2.0F) / (2.0F * every) * Mth.TWO_PI) * 0.22F;
				blend(m.body, 0.08F, twist, 0.0F, k);
				blend(m.head, m.head.xRot, -twist * 0.5F + m.head.yRot, 0.0F, k);
				blend(m.rightLeg, -0.45F, 0.0F, 0.1F, k);
				blend(m.leftLeg, 0.4F, 0.0F, -0.1F, k);
			}
			case GomuAbilities.ACT_BAZOOKA -> {
				m.rightArm.visible = false;
				m.leftArm.visible = false;
				int prep = Math.max(1, s.phase(0));
				float k = GomuFx.sm(v.t() / 3.0F) * (1.0F - relax);
				float thrust = GomuFx.sm((v.t() - prep) / 2.0F);
				// appui : jambe arrière tendue, jambe avant fléchie ; elles s'inversent un peu à la projection
				blend(m.rightLeg, -0.35F - 0.2F * thrust, 0.0F, 0.1F, k);
				blend(m.leftLeg, 0.45F + 0.1F * thrust, 0.0F, -0.1F, k);
			}
			case GomuAbilities.ACT_ROCKET -> {
				m.rightArm.visible = false;
				m.leftArm.visible = false;
				int grab = s.phase(0), tension = s.phase(1);
				float fly = GomuFx.sm((v.t() - grab - tension) / 2.0F) * (1.0F - relax);
				float crouch = GomuFx.sm(v.t() / 2.0F) * (1.0F - GomuFx.sm((v.t() - grab - tension) / 2.0F)) * (1.0F - relax);
				// accroupi sous tension, puis le corps (déjà couché par l'inclinaison) laisse traîner les jambes
				blend(m.rightLeg, 0.15F * fly - 0.45F * crouch, 0.0F, 0.1F, Math.max(crouch, fly));
				blend(m.leftLeg, 0.45F * fly + 0.3F * crouch, 0.0F, -0.1F, Math.max(crouch, fly));
				blend(m.head, -0.9F * fly + m.head.xRot * (1 - fly), m.head.yRot, 0.0F, Math.max(crouch, fly));
			}
			default -> {}
		}
	}

	/** Gear Fourth : Boundman. Torse et bras gonflés, jambes fléchies, rebond permanent. */
	static void boundman(HumanoidModel<?> m, GomuFx.View v) {
		float w = GomuFx.sm(v.gearT() / 12.0F);   // le corps se gonfle en 12 ticks
		float bounce = Math.abs(Mth.sin(v.gearT() * 0.32F));   // rebonds sur place
		float up = -3.0F * bounce * w;
		// torse gonflé, épaules énormes
		m.body.xScale = Mth.lerp(w, 1.0F, 1.45F);
		m.body.zScale = Mth.lerp(w, 1.0F, 1.6F);
		m.body.yScale = Mth.lerp(w, 1.0F, 1.05F);
		for (ModelPart arm : new ModelPart[] {m.rightArm, m.leftArm}) {
			arm.xScale = Mth.lerp(w, 1.0F, 1.9F);
			arm.zScale = Mth.lerp(w, 1.0F, 1.9F);
			arm.yScale = Mth.lerp(w, 1.0F, 1.05F);
		}
		m.rightArm.x -= 2.4F * w;
		m.leftArm.x += 2.4F * w;
		// garde de boxeur : poings levés devant le torse
		if (v.action() == GomuAbilities.ACT_NONE) {
			blend(m.rightArm, -1.15F + bounce * 0.12F, -0.35F, 0.25F, w);
			blend(m.leftArm, -1.0F + bounce * 0.12F, 0.35F, -0.25F, w);
		}
		m.head.y += 1.5F * w;
		blend(m.rightLeg, -0.25F, 0.0F, 0.22F, w);
		blend(m.leftLeg, 0.15F, 0.0F, -0.22F, w);
		shift(m, 0, up, 0);
	}

	/** Décale tout le corps (pixels du modèle ; y vers le bas). */
	static void shift(HumanoidModel<?> m, float x, float y, float z) {
		for (ModelPart part : new ModelPart[] {m.head, m.body, m.rightArm, m.leftArm, m.rightLeg, m.leftLeg}) {
			part.x += x;
			part.y += y;
			part.z += z;
		}
	}

	static void blend(ModelPart part, float x, float y, float z, float w) {
		part.xRot = Mth.lerp(w, part.xRot, x);
		part.yRot = Mth.lerp(w, part.yRot, y);
		part.zRot = Mth.lerp(w, part.zRot, z);
	}
}
