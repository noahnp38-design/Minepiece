package minepiece.noah.client.gomu;

import minepiece.noah.ability.gomu.GomuAbilities;
import minepiece.noah.client.gomu.anim.Skeleton;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;

/**
 * Gomu Gomu no Mi : poses du joueur, appelées à la fin de PlayerModel.setupAnim (mixin/PlayerModelMixin).
 *  - pendant une technique et pendant le passage en Gear Second, tout le corps suit le squelette animé (anim/Skeleton) :
 *    torse (penché, tourné, incliné) et tête placés au cou du squelette ; bras et jambes du modèle cachés, remplacés par
 *    les membres ARTICULÉS (gear2/Gear2LimbsModel : coudes et genoux, dessinés par GomuLayer) ; les bras étirés sont
 *    dessinés dans le monde (arm/ElasticArmRenderer) ; les parties cachées gardent la direction du haut du membre pour ce
 *    qui s'y accroche ;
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
		}
		if (v.skel() != null) {
			skeleton(m, v.skel());
		}
		if (v.dent() != 0 || v.puff() != 0) {
			rubber(m, v);
		}
	}

	/**
	 * Corps en caoutchouc touché par une balle ou un boulet (GomuRubber), comme Luffy : le projectile emporte le ventre,
	 * qui s'étire loin derrière lui (le torse s'allonge le long du coup et bombe dans le dos, l'avant se creuse), les bras
	 * partent vers l'avant et la tête se penche ; puis tout ressort d'un coup (le ventre jaillit un peu en avant) et
	 * ondule. Par le côté : le torse s'aplatit. Un boulet fait en plus gonfler le corps comme un ballon (épaules et bras
	 * écartés et levés, tête soulevée). Mise à l'échelle autour du cou (pivot du torse ; boîte de -2 à 2 en profondeur).
	 */
	static void rubber(HumanoidModel<?> m, GomuFx.View v) {
		float d = v.dent(), f = v.dentFront(), front = f * f, side = 1.0F - front, p = v.puff();
		// le long du coup : allongé quand il s'enfonce, un peu tassé quand il ressort
		float stretch = 1.0F + (d > 0 ? 1.4F : 0.4F) * d * front;
		// décalé vers l'arrière du coup : l'avant recule de 1,8 px, le reste bombe de l'autre côté
		m.body.z -= f * (2.0F * (stretch - 1.0F) + 1.8F * d);
		m.body.zScale *= stretch * (1.0F + 0.4F * d * side) * (1.0F + 0.9F * p);
		m.body.xScale *= (1.0F - 0.15F * d * front) * (1.0F - 0.5F * d * side) * (1.0F + 0.6F * p);
		m.body.yScale *= (1.0F + 0.06F * Math.abs(d)) * (1.0F + 0.12F * p);
		// réaction : les bras partent vers l'avant (le corps est arraché vers l'arrière), la tête se penche vers le coup
		float jerk = d * front;
		m.rightArm.z -= f * 1.4F * d;
		m.leftArm.z -= f * 1.4F * d;
		m.rightArm.xRot -= 0.55F * jerk;
		m.leftArm.xRot -= 0.55F * jerk;
		m.head.z -= f * 0.9F * d;
		m.head.xRot += 0.35F * jerk;
		// gonflé : les bras s'écartent et se lèvent, la tête est poussée vers le haut
		float out = 2.4F * p;
		m.rightArm.x -= out;
		m.leftArm.x += out;
		m.rightArm.zRot += 0.45F * p;
		m.leftArm.zRot -= 0.45F * p;
		m.head.y -= 1.2F * p;
	}

	/** Torse et tête du modèle placés selon le squelette ; membres cachés (dessinés articulés par GomuLayer). */
	static void skeleton(HumanoidModel<?> m, Skeleton s) {
		m.body.x = s.neck.x;
		m.body.y = s.neck.y;
		m.body.z = s.neck.z;
		m.body.xRot = s.torsoRot.x;
		m.body.yRot = s.torsoRot.y;
		m.body.zRot = s.torsoRot.z;
		m.head.x = s.neck.x;
		m.head.y = s.neck.y;
		m.head.z = s.neck.z;
		if (s.headAbsolute > 0) {
			m.head.xRot = Mth.lerp(s.headAbsolute, m.head.xRot + s.headPitch, s.headAbsPitch);
			m.head.yRot = m.head.yRot * (1.0F - 0.7F * s.headAbsolute);
		} else {
			m.head.xRot += s.headPitch;
			m.head.yRot += s.headYaw;
		}
		m.head.zRot = s.headRoll;
		ModelPart[] parts = {m.rightArm, m.leftArm, m.rightLeg, m.leftLeg};
		Skeleton.Limb[] limbs = {s.rightArm, s.leftArm, s.rightLeg, s.leftLeg};
		for (int i = 0; i < 4; i++) {
			ModelPart part = parts[i];
			part.x = limbs[i].pivot.x;
			part.y = limbs[i].pivot.y;
			part.z = limbs[i].pivot.z;
			part.xRot = limbs[i].upperRot.x;
			part.yRot = limbs[i].upperRot.y;
			part.zRot = limbs[i].upperRot.z;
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
