package minepiece.noah.client.hie;

import minepiece.noah.ability.hie.HiePose;
import minepiece.noah.ability.hie.HieTimes;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;

/**
 * Animations du joueur pour le Hie Hie no Mi (vue à la 3e personne), calculées sur chaque client à partir de la pose
 * synchronisée (HiePose) et des durées partagées (HieTimes) :
 *  - W Partisan : bras droit levé haut pendant que les lances se forment (main gauche en garde), puis tendu vers la visée
 *    pendant les lancers, avec un petit coup de bras à chaque départ ;
 *  - X Ice Time : fente, main droite tendue droit devant, jambes en grande foulée ; main posée sur la cible ; raté : la
 *    main frappe le sol (accroupi) ;
 *  - V Ice Age : accroupi, main droite posée au sol devant soi, main gauche sur le genou, tête baissée vers la main.
 * (C Pheasant Beak : bras tendu vers le faisan, voir PlayerModelMixin / ICE_ARM.)
 */
public final class HieAnim {
	/** Pose courante : pose, ticks écoulés. */
	public record View(int pose, float t) {}

	public static final RenderStateDataKey<View> KEY = RenderStateDataKey.create(() -> "minepiece hie pose");

	private HieAnim() {}

	public static View extract(Avatar entity, AvatarRenderState state, float partial) {
		int pose = HiePose.pose(entity);
		if (pose == HiePose.NONE) {
			return null;
		}
		float t = HiePose.elapsed(entity, partial);
		if (pose == HiePose.AGE || pose == HiePose.TIME_MISS) {
			state.isCrouching = true;   // accroupi : la main va jusqu'au sol
		}
		return new View(pose, t);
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
			case HiePose.PARTISAN -> partisan(m, t);
			case HiePose.TIME_LUNGE -> lunge(m, t, false);
			case HiePose.TIME_GRAB -> lunge(m, t + 10, true);
			case HiePose.TIME_MISS -> miss(m, t);
			case HiePose.AGE -> age(m, t);
			default -> {}
		}
	}

	private static void partisan(HumanoidModel<?> m, float t) {
		if (t < HieTimes.W_FORM) {
			// bras levé : il fait naître les lances au-dessus de lui
			float k = sm(t / 4.0F);
			set(m.rightArm, -2.85F, -0.15F, 0.2F, k);
			set(m.leftArm, -0.7F, 0.4F, -0.2F, k);
			m.body.yRot += 0.15F * k;
		} else {
			// lancers : le bras s'abaisse vers la visée, petit coup de bras à chaque départ
			float k = out((t - HieTimes.W_FORM) / 3.0F);
			float beat = Math.abs(Mth.sin((t - HieTimes.W_FORM) * Mth.PI / HieTimes.W_GAP)) * 0.35F;
			float aim = m.head.xRot - 1.5708F - beat;
			set(m.rightArm, Mth.lerp(k, -2.85F, aim), Mth.lerp(k, -0.15F, m.head.yRot), 0.0F, 1.0F);
			set(m.leftArm, 0.45F, 0.0F, -0.15F, k);
			m.body.yRot += Mth.lerp(k, 0.15F, -0.25F);
			m.rightLeg.xRot += 0.25F * k;
			m.leftLeg.xRot += -0.28F * k;
		}
	}

	private static void lunge(HumanoidModel<?> m, float t, boolean grab) {
		float k = out(t / 2.5F);
		// main droite tendue droit devant (un peu plus bas sur une cible : la main est posée sur elle)
		set(m.rightArm, m.head.xRot - 1.5708F + (grab ? 0.12F : 0.0F), m.head.yRot - 0.05F, 0.0F, k);
		set(m.leftArm, 0.75F, 0.0F, -0.25F, k);
		m.body.yRot += -0.32F * k;
		m.rightLeg.xRot += 0.55F * k;
		m.leftLeg.xRot += -0.6F * k;
	}

	private static void miss(HumanoidModel<?> m, float t) {
		float k = out(t / 2.0F) * (1.0F - sm((t - 7.0F) / 3.0F));
		// accroupi (voir extract) : la main frappe le sol devant soi
		set(m.rightArm, -0.55F, -0.1F, 0.05F, k);
		set(m.leftArm, 0.3F, 0.0F, -0.35F, k);
		m.head.xRot += 0.35F * k;
	}

	private static void age(HumanoidModel<?> m, float t) {
		float k = sm(t / 4.0F);
		// accroupi (voir extract), main droite posée au sol, main gauche sur le genou, regard vers la main
		set(m.rightArm, -0.45F, -0.12F, 0.08F, k);
		set(m.leftArm, -0.75F, 0.35F, -0.1F, k);
		m.head.xRot = Mth.lerp(k, m.head.xRot, 0.45F);
		m.rightLeg.xRot += -0.35F * k;
		m.leftLeg.xRot += 0.25F * k;
	}
}
