package minepiece.noah.client.doku;

import minepiece.noah.ability.doku.DokuAbilities;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;

/**
 * Doku Doku no Mi : poses du joueur, appelées à la fin de PlayerModel.setupAnim (mixin/PlayerModelMixin).
 *  W Chloro Ball  : trois lancers (bras droit, gauche, droit), élan derrière la tête puis jet vers l'avant, buste qui pivote ;
 *  X Souffle      : inspiration (buste et tête en arrière, bras écartés) puis souffle penché en avant, bras rejetés ;
 *  C Hydra        : courbé, bras grands ouverts (les têtes sortent du dos) ; au relâchement, les deux bras tendus en avant ;
 *  V Venom Demon  : bras levés, tête en arrière (rugissement) ; ensuite, posture menaçante tant que dure la transformation.
 */
public final class DokuPose {
	private DokuPose() {}

	public static void apply(HumanoidModel<?> m, AvatarRenderState state) {
		float partial = state.ageInTicks - (float) Math.floor(state.ageInTicks);
		float[] p = DokuFx.pose(state.id, partial);
		if (p == null) {
			return;
		}
		int pose = (int) p[0];
		float t = p[1], len = p[2];
		float w = pose < 0 ? 1 : Mth.clamp(Math.min(t / 3.0F, (len + 5 - t) / 5.0F), 0, 1);   // entrée / sortie en douceur
		float time = state.ageInTicks;
		switch (pose) {
			case DokuAbilities.POSE_THROW -> throwPose(m, t, w);
			case DokuAbilities.POSE_BREATH -> breath(m, t, w, time);
			case DokuAbilities.POSE_HYDRA -> hydra(m, w, time);
			case DokuAbilities.POSE_HYDRA_GO -> hydraGo(m, t, w);
			case DokuAbilities.POSE_ROAR -> roar(m, t, w, time);
			default -> menace(m, time);
		}
	}

	static void blend(ModelPart part, float x, float y, float z, float w) {
		part.xRot = Mth.lerp(w, part.xRot, x);
		part.yRot = Mth.lerp(w, part.yRot, y);
		part.zRot = Mth.lerp(w, part.zRot, z);
	}

	/** Bras qui lance : élan (main derrière la tête) puis jet vers l'avant, autour de l'instant e. */
	static float armThrow(float t, float e) {
		float d = t - e;
		if (d < -4 || d > 7) {
			return Float.NaN;
		}
		if (d < 0) {
			return Mth.lerp((d + 4) / 4.0F, -0.6F, -2.9F);
		}
		if (d < 2.5F) {
			float k = d / 2.5F;
			return Mth.lerp(1 - (1 - k) * (1 - k), -2.9F, -1.1F);
		}
		return Mth.lerp((d - 2.5F) / 4.5F, -1.1F, -0.4F);
	}

	static void throwPose(HumanoidModel<?> m, float t, float w) {
		float right = !Float.isNaN(armThrow(t, 3)) ? armThrow(t, 3) : !Float.isNaN(armThrow(t, 13)) ? armThrow(t, 13) : -0.4F;
		float left = !Float.isNaN(armThrow(t, 8)) ? armThrow(t, 8) : -0.4F;
		blend(m.rightArm, right, -0.15F, 0.12F, w);
		blend(m.leftArm, left, 0.15F, -0.12F, w);
		// le buste pivote vers le bras qui lance
		float twist = t < 6 ? 0.35F : t < 11 ? -0.35F : t < 16 ? 0.35F : 0;
		blend(m.body, 0.05F, twist, 0, w);
	}

	static void breath(HumanoidModel<?> m, float t, float w, float time) {
		float in = Mth.clamp(t / 10.0F, 0, 1);
		if (t < 10) {
			blend(m.body, -0.18F * in, 0, 0, w);
			blend(m.head, -0.45F * in, 0, 0, w);
			blend(m.rightArm, -0.35F * in, 0, 0.55F * in, w);
			blend(m.leftArm, -0.35F * in, 0, -0.55F * in, w);
		} else {
			float sh = Mth.sin(time * 2.1F) * 0.03F;
			blend(m.body, 0.28F, 0, sh, w);
			blend(m.head, 0.15F + sh, 0, 0, w);
			blend(m.rightArm, 0.45F, 0.2F, 0.95F, w);
			blend(m.leftArm, 0.45F, -0.2F, -0.95F, w);
		}
	}

	static void hydra(HumanoidModel<?> m, float w, float time) {
		float tr = Mth.sin(time * 1.7F) * 0.04F;
		blend(m.body, 0.3F, 0, 0, w);
		blend(m.head, -0.15F, 0, 0, w);
		blend(m.rightArm, -0.55F + tr, 0.1F, 1.25F, w);
		blend(m.leftArm, -0.55F - tr, -0.1F, -1.25F, w);
	}

	static void hydraGo(HumanoidModel<?> m, float t, float w) {
		float k = 1 - (1 - Mth.clamp(t / 4.0F, 0, 1)) * (1 - Mth.clamp(t / 4.0F, 0, 1));
		blend(m.body, Mth.lerp(k, 0.3F, 0.18F), 0, 0, w);
		blend(m.rightArm, Mth.lerp(k, -0.55F, -1.6F), -0.15F, Mth.lerp(k, 1.25F, 0.0F), w);
		blend(m.leftArm, Mth.lerp(k, -0.55F, -1.6F), 0.15F, Mth.lerp(k, -1.25F, 0.0F), w);
	}

	static void roar(HumanoidModel<?> m, float t, float w, float time) {
		float sh = Mth.sin(time * 2.4F) * 0.05F;
		blend(m.body, -0.22F, 0, 0, w);
		blend(m.head, -0.55F + sh, 0, 0, w);
		blend(m.rightArm, -0.4F, 0, 2.3F + sh, w);
		blend(m.leftArm, -0.4F, 0, -2.3F - sh, w);
	}

	/** Pendant le Venom Demon : légèrement courbé, bras un peu écartés. */
	static void menace(HumanoidModel<?> m, float time) {
		float b = Mth.sin(time * 0.08F) * 0.03F;
		m.rightArm.zRot += 0.22F + b;
		m.leftArm.zRot -= 0.22F + b;
		m.body.xRot += 0.06F;
	}
}
