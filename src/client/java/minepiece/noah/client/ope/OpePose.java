package minepiece.noah.client.ope;

import minepiece.noah.ability.ope.OpeAbilities;
import minepiece.noah.ability.ope.OpeState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * Ope Ope no Mi : pendant la charge de la ROOM (B tenu), le bras droit tendu devant, paume vers le bas, comme Law dans
 * l'anime ; l'anneau tourbillon tourne sous la main (OpeFx.chargeRing). Le bras redescend en douceur après le relâchement.
 * Appelé à la fin de PlayerModel.setupAnim (mixin/PlayerModelMixin). En 1re personne : OpeHand.
 */
public final class OpePose {
	private OpePose() {}

	/** Part de la pose « bras tendu » (0..1) : monte en 3 ticks au début de la charge, redescend en 6 ticks après. */
	static float weight(OpeState s, double now) {
		if (!s.open()) {
			return 0.0F;
		}
		double rel = OpeFx.releaseTime(s);
		return now < rel ? Mth.clamp((float) (now - s.growStart()) / 3.0F, 0.0F, 1.0F) : 1.0F - Mth.clamp((float) (now - rel) / 6.0F, 0.0F, 1.0F);
	}

	/** Léger frémissement du bras pendant la charge (rien après le relâchement). */
	static float tremble(OpeState s, double now, float ageInTicks) {
		return now < OpeFx.releaseTime(s) ? 0.025F * Mth.sin(ageInTicks * 1.7F) : 0.0F;
	}

	public static void apply(HumanoidModel<?> m, AvatarRenderState state) {
		// Gamma Knife (V) : pose de la cinématique faite dans Blender (OpeGamma) ; rien d'autre pendant le coup
		if (OpeGamma.poseCaster(m, state)) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			return;
		}
		Entity e = mc.level.getEntity(state.id);
		if (!(e instanceof Player pl)) {
			return;
		}
		OpeState s = OpeAbilities.state(pl);
		float partial = state.ageInTicks - (float) Math.floor(state.ageInTicks);
		double now = mc.level.getGameTime() + partial;
		float w = weight(s, now);
		if (w <= 0.0F) {
			return;
		}
		// bras tendu à l'horizontale, un peu rentré vers le centre
		m.rightArm.xRot = Mth.lerp(w, m.rightArm.xRot, -1.52F + tremble(s, now, state.ageInTicks));
		m.rightArm.yRot = Mth.lerp(w, m.rightArm.yRot, -0.12F);
		m.rightArm.zRot = Mth.lerp(w, m.rightArm.zRot, 0.0F);
	}
}
