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
 *  - Gear Second : passage animé (accroupi très bas, genoux écartés, les deux mains au sol, tête baissée ; les jambes
 *    gonflent à chaque pompe, le corps sursaute ; bras écartés quand la vapeur jaillit, puis il se relève),
 *    ensuite posture basse, penché en avant, prêt à bondir ;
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
			boolean passing = v.gearT() < GomuAbilities.G2_TRANSFORM;
			if (passing) {
				secondTransform(m, v.gearT());
			}
			float w = passing ? GomuFx.sm((v.gearT() - GomuAbilities.G2_BURST - 1) / 8.0F) : 1.0F;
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

	/**
	 * Passage en Gear Second (t = ticks depuis l'appui sur B), comme à Enies Lobby : il s'accroupit très bas sur ses deux
	 * pieds, genoux écartés, buste penché en avant entre les genoux, les deux mains posées au sol devant lui, tête baissée
	 * (les yeux dans l'ombre). À chaque pompe ses jambes gonflent et tout le corps sursaute ; quand la vapeur jaillit il
	 * écarte les bras, se redresse, relève la tête, puis se relève.
	 * (Modèle sans genoux : les cuisses partent en avant et vers l'extérieur depuis les hanches, qui suivent le bas du buste.)
	 */
	static void secondTransform(HumanoidModel<?> m, float t) {
		float c = GomuFx.sm(t / GomuAbilities.G2_CROUCH) * (1.0F - GomuFx.sm((t - GomuAbilities.G2_BURST) / 7.0F));
		float pump = GomuFx.secondPump(t);
		float burst = GomuFx.sm((t - GomuAbilities.G2_BURST) / 2.0F) * (1.0F - GomuFx.sm((t - GomuAbilities.G2_BURST - 4) / 5.0F));
		float k = Math.max(c, burst);
		// buste penché très en avant (il se redresse quand la vapeur jaillit)
		float lean = Mth.lerp(k, m.body.xRot, 0.9F - 0.6F * burst);
		m.body.xRot = lean;
		m.body.yRot = Mth.lerp(k, m.body.yRot, 0.0F);
		m.body.xScale = 1.0F + 0.05F * pump * c;
		m.body.zScale = 1.0F + 0.08F * pump * c;
		// les hanches suivent le bas du buste penché ; tout le corps descend jusqu'à ce que les jambes touchent le sol
		float legAngle = 0.75F, legLen = 12.0F * Mth.lerp(c, 1.0F, 0.8F);
		float hipY = 12.0F * Mth.cos(lean) - 12.0F, hipZ = 12.0F * Mth.sin(lean);
		float sink = c * Math.max(0.0F, 24.0F - 12.0F * Mth.cos(lean) - legLen * Mth.cos(legAngle)) + 0.9F * pump * c;
		// jambes : cuisses en avant et écartées (genoux ouverts), elles gonflent à chaque pompe
		blend(m.rightLeg, -legAngle, 0.38F, 0.0F, c);
		blend(m.leftLeg, -legAngle, -0.38F, 0.0F, c);
		for (ModelPart leg : new ModelPart[] {m.rightLeg, m.leftLeg}) {
			leg.yScale = Mth.lerp(c, 1.0F, 0.8F);
			leg.xScale = 1.0F + 0.24F * pump * c;
			leg.zScale = 1.0F + 0.24F * pump * c;
			leg.y += hipY + sink;
			leg.z += hipZ;
		}
		// bras : les deux mains posées au sol devant lui ; écartés quand la vapeur jaillit
		blend(m.rightArm, -0.28F, 0.0F, 0.2F, c);
		blend(m.leftArm, -0.28F, 0.0F, -0.2F, c);
		blend(m.rightArm, -0.5F, 0.0F, 1.25F, burst);
		blend(m.leftArm, -0.5F, 0.0F, -1.25F, burst);
		for (ModelPart arm : new ModelPart[] {m.rightArm, m.leftArm}) {
			arm.yScale = Mth.lerp(c, 1.0F, 1.1F);
			arm.y += 2.0F * Mth.cos(lean) - 2.0F + sink;
			arm.z += 2.0F * Mth.sin(lean);
		}
		// tête baissée (les yeux dans l'ombre), relevée au cri
		m.head.xRot = Mth.lerp(c, m.head.xRot, 0.6F) - 0.45F * burst;
		m.head.y += sink;
		m.body.y += sink;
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
