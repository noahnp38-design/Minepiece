package minepiece.noah.client.gura;

import minepiece.noah.ability.gura.GuraState;
import minepiece.noah.data.ModAttachments;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

/**
 * Gura Gura no Mi : « coup de poing » de la caméra du lanceur à chaque impact. Le champ de vision se resserre d'un coup
 * puis revient en douceur : l'impact paraît lourd, comme un arrêt sur image. Calculé depuis l'état synchronisé (aucun
 * paquet), appliqué par CameraGuraMixin.
 */
public final class GuraCamera {
	private GuraCamera() {}

	/** Impacts de chaque technique : {tick, force (part du champ de vision retirée)}. */
	private static float[][] impacts(int action) {
		return switch (action) {
			case GuraState.AIR_CRACK -> new float[][] {{GuraState.CRACK_HIT, 0.14F}};
			case GuraState.GRAB -> new float[][] {{GuraState.GRAB_CATCH, 0.05F}, {GuraState.GRAB_SLAM, 0.18F}};
			case GuraState.RING -> new float[][] {{GuraState.RING_HIT, 0.14F}, {GuraState.RING_HIT + GuraState.RING_PULSE, 0.09F},
					{GuraState.RING_HIT + 2 * GuraState.RING_PULSE, 0.07F}};
			case GuraState.TSUNAMI -> new float[][] {{GuraState.TSU_LEFT, 0.1F}, {GuraState.TSU_RIGHT, 0.1F}, {GuraState.TSU_RISE, 0.12F},
					{GuraState.TSU_CRASH, 0.1F}};
			default -> new float[0][];
		};
	}

	/** Facteur appliqué au champ de vision (1 = inchangé). */
	public static float fovFactor(float partial) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) return 1.0F;
		GuraState s = mc.player.getAttached(ModAttachments.GURA);
		if (s == null) return 1.0F;
		float t = (float) (mc.level.getGameTime() - s.start()) + partial;
		float k = 0.0F;
		for (float[] imp : impacts(s.action())) {
			float d = t - imp[0];
			if (d < 0 || d > 10) continue;
			// attaque très sèche (1 tick), retour lent : sensation de poids
			float env = d < 1.0F ? d : (float) Math.exp(-(d - 1.0F) * 0.45F);
			k = Math.max(k, imp[1] * env);
		}
		return 1.0F - Mth.clamp(k, 0.0F, 0.3F);
	}
}
