package minepiece.noah.client.bara;

import minepiece.noah.ability.bara.BaraState;
import minepiece.noah.data.ModAttachments;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;

/** Bara Bara no Mi, 1re personne : décalage du bras (0 = normal, > 0 = il s'éloigne, -1 = détaché, invisible). */
public final class BaraFirstPerson {
	private BaraFirstPerson() {}

	public static float offset(InteractionHand hand, float partial) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return 0.0F;
		BaraState s = mc.player.getAttached(ModAttachments.BARA);
		if (s == null) return 0.0F;
		float t = (float) (mc.player.level().getGameTime() - s.start()) + partial;
		return switch (s.action()) {
			case BaraState.ROCKET -> hand == InteractionHand.MAIN_HAND ? slide(t, 0, BaraState.ROCKET_LAUNCH, BaraState.ROCKET_REACH + 4, BaraState.ROCKET_LENGTH) : 0.0F;
			case BaraState.BARRAGE -> slide(t, 0, 8, 52, BaraState.BARRAGE_LENGTH);
			case BaraState.FESTIVAL -> slide(t, 0, 10, 60, BaraState.FESTIVAL_LENGTH);
			case BaraState.CAR -> slide(t, 0, 8, 48, BaraState.CAR_LENGTH);
			case BaraState.TORNADO -> slide(t, 0, 15, 105, BaraState.TORNADO_LENGTH);
			default -> 0.0F;
		};
	}

	/** Le bras glisse vers l'avant sur [a, b], est absent jusqu'à c, revient sur [c, d]. */
	private static float slide(float t, float a, float b, float c, float d) {
		if (t < b) {
			float k = (t - a) / (b - a);
			return k <= 0 ? 0.0F : 1.6F * k * k;
		}
		if (t < c) return -1.0F;
		if (t < d) {
			float k = 1.0F - (t - c) / (d - c);
			return 1.6F * k * k + 0.0001F;
		}
		return 0.0F;
	}
}
