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
 *  - Gear Second : passage animé (Gear2Rig : jambes écartées, genoux pliés, torse penché, poing droit au sol, main gauche
 *    sur le genou, tête baissée ; pompage ; il relève la tête et se redresse), membres articulés (gear2/Gear2LimbsModel) ;
 *    ensuite debout, comme d'habitude ;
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
		} else if (v.gear() == GomuAbilities.SECOND && v.action() == GomuAbilities.ACT_NONE && v.gearT() < GomuAbilities.G2_TRANSFORM) {
			secondTransform(m, v.gearT());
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
				if (s.gear == GomuAbilities.SECOND) {
					// Jet Pistol : posture agressive et compacte (garde haute serrée, jambes bien écartées, genoux fléchis)
					float k = GomuFx.sm(v.t() / 1.5F) * (1.0F - relax);
					blend(m.leftArm, -1.2F, 0.5F, 0.0F, k);
					blend(m.rightLeg, -0.42F, 0.0F, 0.2F, k);
					blend(m.leftLeg, 0.45F, 0.0F, -0.2F, k);
				} else {
					float k = GomuFx.sm(v.t() / 2.0F) * (1.0F - relax);
					blend(m.leftArm, -0.55F, 0.25F, 0.12F, k);
					blend(m.rightLeg, -0.3F, 0.0F, 0.08F, k);
					blend(m.leftLeg, 0.35F, 0.0F, -0.08F, k);
				}
			}
			case GomuAbilities.ACT_RED_HAWK -> {
				// Red Hawk : le bras gauche vise la cible pendant que le droit (étiré, en feu) est armé loin derrière ; grand
				// écart des jambes ; au départ du coup, le bras gauche se replie contre le torse
				m.rightArm.visible = false;
				int prep = Math.max(1, s.phase(0));
				float k = GomuFx.sm(v.t() / 3.0F) * (1.0F - relax);
				float go = GomuFx.sm((v.t() - prep) / 2.0F);
				blend(m.leftArm, Mth.lerp(go, -1.45F, -0.9F), Mth.lerp(go, 0.15F, 0.75F), -0.05F, k);
				blend(m.rightLeg, -0.5F - 0.1F * go, 0.0F, 0.24F, k);
				blend(m.leftLeg, 0.5F + 0.1F * go, 0.0F, -0.24F, k);
			}
			case GomuAbilities.ACT_GATLING -> {
				m.rightArm.visible = false;
				m.leftArm.visible = false;
				float k = GomuFx.sm(v.t() / 3.0F) * (1.0F - relax);
				// le torse tourne d'un côté à l'autre à chaque coup (bras alterné)
				int every = Math.max(1, s.phase(1));
				int speed = Math.max(1, s.phase(3));
				boolean jet = s.gear == GomuAbilities.SECOND;
				float twist = Mth.sin((v.t() - 2.0F) / (2.0F * every / speed) * Mth.TWO_PI) * (jet ? 0.14F : 0.22F);
				blend(m.body, 0.08F, twist, 0.0F, k);
				blend(m.head, m.head.xRot, -twist * 0.5F + m.head.yRot, 0.0F, k);
				blend(m.rightLeg, jet ? -0.5F : -0.45F, 0.0F, jet ? 0.2F : 0.1F, k);
				blend(m.leftLeg, jet ? 0.45F : 0.4F, 0.0F, jet ? -0.2F : -0.1F, k);
				if (jet) {
					// Jet Rafale : tout le corps vibre (petites secousses rapides)
					float vib = k * (1.0F - relax);
					shift(m, Mth.sin(v.t() * 7.1F) * 0.35F * vib, Mth.sin(v.t() * 11.3F) * 0.25F * vib, 0.0F);
				}
			}
			case GomuAbilities.ACT_BAZOOKA -> {
				m.rightArm.visible = false;
				m.leftArm.visible = false;
				int prep = Math.max(1, s.phase(0));
				float k = GomuFx.sm(v.t() / 3.0F) * (1.0F - relax);
				float thrust = GomuFx.sm((v.t() - prep) / (s.gear == GomuAbilities.SECOND ? 1.0F : 2.0F));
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

	/**
	 * Passage en Gear Second (t = ticks depuis l'appui sur B) : torse et tête du modèle vanilla placés selon le squelette
	 * (Gear2Rig : torse très penché, tête baissée puis relevée) ; les bras et les jambes vanilla sont cachés, remplacés par
	 * les membres articulés (Gear2LimbsModel, dessinés par GomuLayer) ; ils gardent la direction du haut du membre pour ce
	 * qui s'y accroche (objet tenu).
	 */
	static void secondTransform(HumanoidModel<?> m, float t) {
		boolean slim = m.rightArm.getInitialPose().y() > 2.25F;
		minepiece.noah.client.gomu.gear2.Gear2Rig r = minepiece.noah.client.gomu.gear2.Gear2Rig.compute(t, slim);
		m.body.x = 0.0F;
		m.body.y = r.neck.y;
		m.body.z = r.neck.z;
		m.body.xRot = r.lean;
		m.body.yRot = 0.0F;
		m.body.zRot = 0.0F;
		m.head.x = 0.0F;
		m.head.y = r.neck.y;
		m.head.z = r.neck.z;
		m.head.xRot = Mth.lerp(r.k, m.head.xRot, r.headDown);
		m.head.yRot = m.head.yRot * (1.0F - 0.7F * r.k);
		ModelPart[] parts = {m.rightArm, m.leftArm, m.rightLeg, m.leftLeg};
		minepiece.noah.client.gomu.gear2.Gear2Rig.Limb[] limbs = {r.rightArm, r.leftArm, r.rightLeg, r.leftLeg};
		for (int i = 0; i < 4; i++) {
			ModelPart part = parts[i];
			part.x = limbs[i].pivot.x;
			part.y = limbs[i].pivot.y;
			part.z = limbs[i].pivot.z;
			part.xRot = limbs[i].upperX;
			part.yRot = 0.0F;
			part.zRot = limbs[i].upperZ;
			part.visible = false;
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
