package minepiece.noah.client.gomu.gear5;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.ability.gomu.gear5.Gear5State;
import minepiece.noah.ability.gomu.gear5.Gear5Timeline;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

/**
 * Gear 5 à la 1re personne : les bras vus à l'écran suivent le corps (rebond des pas et du sol élastique), s'allongent
 * vers l'avant aux coups du combo, alternent très vite pendant la Dawn Gatling, se lèvent pour attraper l'éclair du
 * Kaminari, se tirent en arrière puis partent pour le Bajrang Gun, saisissent le sol pour le bouclier. Appliqué au début
 * de FirstPersonHandsAndItemsRenderer.submitArmWithItem (mixin/FirstPersonGomuMixin), sur la pile de matrices du bras.
 */
public final class Gear5FirstPerson {
	private Gear5FirstPerson() {}

	private static int punchIndex = -1;
	private static long punchStart;

	static void punch(int index) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level != null) {
			punchIndex = index;
			punchStart = mc.level.getGameTime();
		}
	}

	static void clear() {
		punchIndex = -1;
	}

	/** Transformation du bras droit (right) ou gauche à la 1re personne ; renvoie vrai si quelque chose a été appliqué. */
	public static boolean apply(PoseStack ps, boolean right, float partial) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) {
			return false;
		}
		Gear5State s = Gear5Stage.stateOf(mc.player);
		if (!Gear5Timeline.transformed(s.phase())) {
			return false;
		}
		double now = mc.level.getGameTime() + partial;
		float side = right ? 1.0F : -1.0F;
		float dx = 0.0F, dy = 0.0F, dz = 0.0F, stretch = 0.0F;
		// le corps rebondit sur le sol élastique : les bras suivent avec un peu de retard
		dy += Gear5Body.cameraOffset(mc.player, partial) * 0.35F;
		// combo
		if (punchIndex >= 0) {
			float t = (float) (now - punchStart);
			boolean mine = punchIndex == 3 || (punchIndex == 1) != right;
			if (t > 12.0F) {
				punchIndex = -1;
			} else if (mine) {
				float k = t < 2.0F ? Gear5Body.smooth(t / 2.0F) : 1.0F - Gear5Body.smooth((t - 2.0F) / 6.0F);
				float len = punchIndex == 3 ? 1.6F : 1.0F;
				dz -= 0.45F * k * len;
				dx -= 0.12F * side * k;
				dy += 0.1F * k;
				stretch += 1.4F * k * len;
			}
		}
		float t = (float) (now - s.abilityStart());
		int held = s.abilityData();
		switch (s.ability()) {
			case Gear5Timeline.AB_GATLING -> {
				if (held == 0 || t < held - 1 + Gear5Timeline.GATLING_FINISH) {
					float ph = t * 3.1F + (right ? 0.0F : Mth.PI);
					float k = 0.5F + 0.5F * Mth.sin(ph);
					dz -= 0.5F * k;
					dx -= 0.15F * side * k;
					dy += 0.12F * k + 0.04F * Mth.sin(t * 1.7F + side);
					stretch += 1.6F * k;
				}
			}
			case Gear5Timeline.AB_KAMINARI -> {
				if (right) {
					float raise = Gear5Body.smooth(t / Gear5Timeline.KAMINARI_CATCH);
					if (held > 0) {
						float r = t - (held - 1);
						float throwK = Gear5Body.smooth(r / Gear5Timeline.KAMINARI_THROW);
						raise *= 1.0F - throwK;
						dz -= 0.5F * throwK * (1.0F - Gear5Body.smooth((r - 10.0F) / 8.0F));
						stretch += 1.2F * throwK * (1.0F - Gear5Body.smooth((r - 8.0F) / 8.0F));
					}
					dy += 0.45F * raise;
					dz += 0.1F * raise;
				}
			}
			case Gear5Timeline.AB_BAJRANG -> {
				if (right) {
					if (held == 0) {
						float k = Gear5Body.smooth(t / 12.0F);
						dy -= 0.35F * k;
						dz += 0.25F * k;
						dx += 0.1F * k;
					} else {
						float r = t - (held - 1);
						float k = Gear5Body.smooth(r / 4.0F) * (1.0F - Gear5Body.smooth((r - Gear5Timeline.BAJRANG_FALL - 6.0F) / 12.0F));
						dz -= 0.7F * k;
						stretch += 3.0F * k;
					}
				}
			}
			case Gear5Timeline.AB_SHIELD -> {
				float k = Gear5Body.smooth(t / 6.0F);
				dy -= 0.3F * k;
				dz -= 0.15F * k;
			}
			default -> {
			}
		}
		if (dx == 0.0F && dy == 0.0F && dz == 0.0F && stretch == 0.0F) {
			return false;
		}
		ps.translate(dx, dy, dz);
		if (stretch != 0.0F) {
			// le bras s'allonge vers l'écran (vers l'avant), plus fin en s'étirant
			float thin = 1.0F / (float) Math.sqrt(1.0F + stretch * 0.5F);
			ps.scale(thin, thin, 1.0F + stretch);
		}
		return true;
	}
}
