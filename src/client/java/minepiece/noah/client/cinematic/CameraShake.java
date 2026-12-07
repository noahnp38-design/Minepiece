package minepiece.noah.client.cinematic;

import minepiece.noah.client.ComfortConfig;
import net.minecraft.util.Mth;

/**
 * Tremblements de caméra (image seulement : le regard du joueur et sa visée ne bougent pas). Plusieurs secousses peuvent
 * se superposer ; chacune décroît jusqu'à sa fin. Coupé par l'option de confort « secousses ».
 */
public final class CameraShake {
	private static final int MAX = 8;
	private static final float[] STRENGTH = new float[MAX];
	private static final float[] END = new float[MAX];
	private static final float[] LENGTH = new float[MAX];
	/** Horloge des secousses (ticks + fractions), avancée par CinematicCamera.tick. */
	private static float clock;

	private CameraShake() {}

	/** Secousse de force strength (degrés environ) pendant ticks ticks. */
	public static void shake(float strength, float ticks) {
		if (!ComfortConfig.get().cameraShake || strength <= 0 || ticks <= 0) {
			return;
		}
		int slot = 0;
		float weakest = Float.MAX_VALUE;
		for (int i = 0; i < MAX; i++) {
			float left = remaining(i);
			if (left <= 0) {
				slot = i;
				break;
			}
			if (left < weakest) {
				weakest = left;
				slot = i;
			}
		}
		STRENGTH[slot] = strength;
		LENGTH[slot] = ticks;
		END[slot] = clock + ticks;
	}

	private static float remaining(int i) {
		return END[i] - clock <= 0 ? 0 : STRENGTH[i] * (END[i] - clock) / LENGTH[i];
	}

	static void tick() {
		clock += 1.0F;
	}

	public static void clear() {
		java.util.Arrays.fill(END, 0.0F);
	}

	/** Intensité actuelle (degrés). */
	public static float amount(float partial) {
		float now = clock + partial, sum = 0.0F;
		for (int i = 0; i < MAX; i++) {
			if (END[i] > now) {
				float k = (END[i] - now) / LENGTH[i];
				sum += STRENGTH[i] * k * k;
			}
		}
		return ComfortConfig.get().cameraShake ? sum : 0.0F;
	}

	/** Décalage de lacet, de tangage et de roulis (degrés) : bruit de sinus non commensurables. */
	public static float[] offsets(float partial) {
		float a = amount(partial);
		if (a <= 0.0F) {
			return null;
		}
		float t = (clock + partial) * 1.7F;
		return new float[] {
				a * (Mth.sin(t * 2.31F) * 0.6F + Mth.sin(t * 5.17F + 1.3F) * 0.4F),
				a * (Mth.sin(t * 2.73F + 0.7F) * 0.6F + Mth.sin(t * 6.11F + 2.1F) * 0.4F),
				a * 0.35F * Mth.sin(t * 3.37F + 0.4F)};
	}
}
