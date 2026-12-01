package minepiece.noah.client.mochi;

import minepiece.noah.ability.mochi.MochiPose;
import minepiece.noah.ability.mochi.MochiTimes;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;

/**
 * Animations du joueur pour le Mochi Mochi no Mi (vue à la 3e personne), calculées sur chaque client à partir de la pose
 * synchronisée (MochiPose) et des durées partagées (MochiTimes) :
 *  - Z : élan (bras ramené, buste tourné), bras tendu vers la visée pendant le coup, retour ;
 *  - X : bras tendu vers le sol devant soi pendant que le mochi coule ;
 *  - V : Buzz Cut — le bras droit est remplacé par le bras de mochi (caché sur le modèle) ; bras gauche en balancier,
 *        jambes écartées ; le corps reste face à l'avant (seul le mochi tourne), se penche en arrière pendant la rotation et la
 *        montée, se cambre en armant le coup, plante le pied droit, puis se plie en avant en abattant le bras ;
 *  - C : Fusillade — bras croisés pendant que les anneaux se forment, coups alternés des deux poings, bras armé puis tendu pour le
 *        poing géant final.
 */
public final class MochiAnim {
	/** Pose courante : pose, ticks écoulés, rotation du corps (degrés), inclinaison du corps (degrés, vers l'avant), Buzz Cut. */
	public record View(int pose, float t, float turn, float lean, MochiFx.BuzzPose buzz) {}

	public static final RenderStateDataKey<View> KEY = RenderStateDataKey.create(() -> "minepiece mochi pose");

	private MochiAnim() {}

	public static View extract(Avatar entity, AvatarRenderState state, float partial) {
		float t = MochiPose.elapsed(entity, partial);
		MochiFx.BuzzPose bp = MochiFx.buzzPose(entity.getId(), partial);
		if (bp != null) {
			float turn = Float.isNaN(bp.yaw()) ? 0.0F : Mth.wrapDegrees(bp.yaw() - state.bodyRot);
			return new View(MochiPose.BUZZ, t, turn, MochiFx.buzzLean(bp.phase(), bp.k()), bp);
		}
		int pose = MochiPose.pose(entity);
		if (pose == MochiPose.NONE || pose == MochiPose.BUZZ) {
			return null;
		}
		return new View(pose, t, 0.0F, 0.0F, null);
	}

	/** Rotation supplémentaire du corps entier (degrés) : Buzz Cut, le corps suit la masse qui tourne. */
	public static float turn(View v) {
		return v == null ? 0.0F : v.turn();
	}

	/** Inclinaison du corps entier (degrés, vers l'avant), autour des hanches. */
	public static float lean(View v) {
		return v == null ? 0.0F : v.lean();
	}

	private static float sm(float k) {
		k = Mth.clamp(k, 0.0F, 1.0F);
		return k * k * (3.0F - 2.0F * k);
	}

	private static float out(float k) {
		k = Mth.clamp(k, 0.0F, 1.0F);
		return 1.0F - (1.0F - k) * (1.0F - k);
	}

	private static void set(ModelPart p, float x, float y, float z, float w) {
		p.xRot = Mth.lerp(w, p.xRot, x);
		p.yRot = Mth.lerp(w, p.yRot, y);
		p.zRot = Mth.lerp(w, p.zRot, z);
	}

	/** Pose du modèle du joueur (appelée après l'animation vanilla). */
	public static void pose(HumanoidModel<?> m, View v) {
		if (v == null || v.t() < 0) {
			return;
		}
		float t = v.t();
		switch (v.pose()) {
			case MochiPose.PUNCH -> punch(m, t);
			case MochiPose.RIVER -> river(m, t);
			case MochiPose.BUZZ -> buzz(m, v);
			case MochiPose.FUSILLADE -> fusillade(m, t);
			default -> {}
		}
	}

	private static void punch(HumanoidModel<?> m, float t) {
		float end = MochiTimes.Z_HIT + MochiTimes.Z_HOLD;
		float w = 1.0F - sm((t - end) / MochiTimes.Z_RETRACT);
		if (w <= 0.0F) {
			return;
		}
		if (t < MochiTimes.Z_WIND) {
			// élan : le bras droit recule et s'écarte, le buste tourne, la main gauche en garde
			float k = sm(t / (MochiTimes.Z_WIND - 1.0F));
			set(m.rightArm, 0.65F, 0.45F, 0.35F, k);
			m.body.yRot += 0.45F * k;
			set(m.leftArm, -1.0F, 0.35F, -0.1F, k);
		} else {
			// coup : le bras se tend vers la visée, le buste se retourne
			float k = out((t - MochiTimes.Z_WIND) / 2.0F) * w;
			set(m.rightArm, m.head.xRot - 1.5708F, m.head.yRot, 0.0F, k);
			m.body.yRot += -0.3F * k;
			set(m.leftArm, 0.55F, 0.0F, -0.15F, k);
			m.rightLeg.xRot += 0.28F * k;
			m.leftLeg.xRot += -0.32F * k;
		}
	}

	private static void river(HumanoidModel<?> m, float t) {
		float end = MochiTimes.X_POUR + 9;
		float k = sm(t / 3.0F) * (1.0F - sm((t - end + 4.0F) / 4.0F));
		if (k <= 0.0F) {
			return;
		}
		set(m.rightArm, -0.62F, -0.12F, 0.05F, k);
		set(m.leftArm, 0.35F, 0.0F, -0.2F, k);
		m.head.xRot += 0.3F * k;
	}

	private static void buzz(HumanoidModel<?> m, View v) {
		MochiFx.BuzzPose b = v.buzz();
		if (b == null) {
			return;
		}
		if (b.hideArm()) {
			m.rightArm.visible = false;   // le bras droit EST le bras de mochi (dessiné par MochiFx depuis l'épaule)
		}
		// la tête garde le regard du joueur malgré la rotation du corps
		m.head.yRot -= Mth.clamp(v.turn() * Mth.DEG_TO_RAD, -1.1F, 1.1F);
		m.head.xRot -= v.lean() * Mth.DEG_TO_RAD * 0.6F;
		float k = b.k();
		switch (b.phase()) {
			case MochiFx.B_PREP -> {
				// élan du coup de poing : buste tourné, main gauche en garde
				float e = sm(k * 1.3F);
				set(m.leftArm, -1.0F, 0.35F, -0.1F, e);
				m.body.yRot += 0.45F * e;
				spread(m, 0.12F * e);
			}
			case MochiFx.B_REACH -> {
				// le coup part : le buste se retourne, grande foulée
				float e = out(k * 2.0F);
				set(m.leftArm, 0.55F, 0.0F, -0.15F, e);
				m.body.yRot += Mth.lerp(e, 0.45F, -0.3F);
				m.rightLeg.xRot += 0.28F * e;
				m.leftLeg.xRot += -0.32F * e;
			}
			case MochiFx.B_STICK -> {
				// le poing est collé à l'ennemi : il tient la pose du coup, puis se met en garde pour tirer
				float e = sm(k);
				set(m.leftArm, Mth.lerp(e, 0.55F, -0.2F), 0.0F, Mth.lerp(e, -0.15F, -1.1F), 1.0F);
				m.body.yRot += -0.3F * (1.0F - e);
				m.rightLeg.xRot += 0.28F * (1.0F - e);
				m.leftLeg.xRot += -0.32F * (1.0F - e);
				spread(m, 0.22F * e);
			}
			case MochiFx.B_PULL -> {
				set(m.leftArm, -0.2F, 0.0F, -1.1F, 1.0F);
				spread(m, 0.22F);
			}
			case MochiFx.B_SPIN -> {
				set(m.leftArm, -0.3F, 0.0F, -1.25F, 1.0F);
				spread(m, 0.28F);
			}
			case MochiFx.B_LIFT -> {
				set(m.leftArm, -0.6F, 0.0F, -0.8F, 1.0F);
				spread(m, 0.2F);
				m.rightLeg.xRot = Mth.lerp(sm((k - 0.45F) / 0.55F), m.rightLeg.xRot, -1.0F);   // en haut de la montée, il lève le pied droit...
			}
			case MochiFx.B_HOLD -> {
				set(m.leftArm, -0.6F, 0.0F, -0.8F, 1.0F);
				spread(m, 0.25F);
				m.rightLeg.xRot = Mth.lerp(Math.min(1.0F, k * 3.0F) * Math.min(1.0F, k * 3.0F), -1.0F, 0.0F);   // ... et le plante
			}
			case MochiFx.B_SMASH -> {
				set(m.leftArm, 0.8F, 0.0F, -0.45F, 1.0F);
				spread(m, 0.3F);
			}
			case MochiFx.B_IMPACT -> {
				set(m.leftArm, 0.9F, 0.0F, -0.5F, 1.0F);
				spread(m, 0.32F);
			}
			default -> {
				float e = 1.0F - sm(k);
				set(m.leftArm, 0.6F, 0.0F, -0.4F, e);
				spread(m, 0.25F * e);
			}
		}
	}

	private static void spread(HumanoidModel<?> m, float a) {
		m.rightLeg.zRot += a;
		m.leftLeg.zRot -= a;
	}

	private static void fusillade(HumanoidModel<?> m, float t) {
		float w = 1.0F - sm((t - (MochiTimes.V_FINAL_HIT + 8)) / 10.0F);
		if (w <= 0.0F) {
			return;
		}
		if (t < MochiTimes.V_COCK) {
			// bras croisés : il commande les anneaux
			float k = sm(t / 6.0F);
			set(m.rightArm, -1.25F, -0.62F, 0.0F, k);
			set(m.leftArm, -1.25F, 0.62F, 0.0F, k);
		} else if (t < MochiTimes.V_BARRAGE_END) {
			// rafale : les deux poings partent en alternance
			float k = sm((t - MochiTimes.V_COCK) / 2.0F);
			float a = Math.abs(Mth.sin(t * 1.5708F)), b = Math.abs(Mth.cos(t * 1.5708F));
			set(m.rightArm, m.head.xRot - 1.5708F + 0.7F * a, m.head.yRot - 0.1F, 0.0F, k);
			set(m.leftArm, m.head.xRot - 1.5708F + 0.7F * b, m.head.yRot + 0.1F, 0.0F, k);
			m.body.yRot += 0.18F * (a - b) * k;
		} else if (t < MochiTimes.V_FINAL_LAUNCH) {
			// armé pour le poing géant
			float k = sm((t - MochiTimes.V_BARRAGE_END) / 4.0F);
			set(m.rightArm, 0.7F, 0.4F, 0.35F, k);
			set(m.leftArm, -1.2F, 0.3F, -0.1F, k);
			m.body.yRot += 0.5F * k;
		} else {
			float k = out((t - MochiTimes.V_FINAL_LAUNCH) / 2.0F) * w;
			set(m.rightArm, m.head.xRot - 1.5708F, m.head.yRot, 0.0F, k);
			set(m.leftArm, 0.6F, 0.0F, -0.2F, k);
			m.body.yRot += -0.35F * k;
			m.rightLeg.xRot += 0.3F * k;
			m.leftLeg.xRot += -0.35F * k;
		}
	}
}
