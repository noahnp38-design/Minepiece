package minepiece.noah.client.gomu.anim;

import net.minecraft.util.Mth;

/**
 * Courbes d'accélération et de décélération du moteur d'animation Gomu (x de 0 à 1, bornée). La préparation peut être
 * lente (IN_OUT), la frappe explosive (OUT_EXPO, OUT_QUINT), la rétraction élastique (OUT_BACK, spring).
 */
@FunctionalInterface
public interface Ease {
	float apply(float x);

	Ease LINEAR = x -> Mth.clamp(x, 0, 1);
	Ease SMOOTH = Ease::smooth;
	Ease IN_QUAD = x -> {
		x = Mth.clamp(x, 0, 1);
		return x * x;
	};
	Ease OUT_QUAD = x -> {
		x = Mth.clamp(x, 0, 1);
		return 1 - (1 - x) * (1 - x);
	};
	Ease IN_CUBIC = x -> {
		x = Mth.clamp(x, 0, 1);
		return x * x * x;
	};
	Ease OUT_CUBIC = Ease::outCubic;
	Ease IN_OUT = Ease::inOutCubic;
	Ease OUT_QUINT = x -> {
		x = Mth.clamp(x, 0, 1);
		float u = 1 - x;
		return 1 - u * u * u * u * u;
	};
	Ease OUT_EXPO = x -> {
		x = Mth.clamp(x, 0, 1);
		return x >= 1 ? 1 : 1 - (float) Math.pow(2, -10 * x);
	};
	/** Dépasse un peu la cible puis revient (claquement élastique). */
	Ease OUT_BACK = x -> outBack(x, 1.7F);
	/** Petit recul avant de partir (élan). */
	Ease IN_BACK = x -> {
		x = Mth.clamp(x, 0, 1);
		float c = 1.6F;
		return (c + 1) * x * x * x - c * x * x;
	};

	static float smooth(float x) {
		x = Mth.clamp(x, 0, 1);
		return x * x * (3 - 2 * x);
	}

	static float smoother(float x) {
		x = Mth.clamp(x, 0, 1);
		return x * x * x * (x * (x * 6 - 15) + 10);
	}

	static float outCubic(float x) {
		x = Mth.clamp(x, 0, 1);
		float u = 1 - x;
		return 1 - u * u * u;
	}

	static float inOutCubic(float x) {
		x = Mth.clamp(x, 0, 1);
		return x < 0.5F ? 4 * x * x * x : 1 - (float) Math.pow(-2 * x + 2, 3) / 2;
	}

	static float outBack(float x, float c) {
		x = Mth.clamp(x, 0, 1);
		float u = x - 1;
		return 1 + (c + 1) * u * u * u + c * u * u;
	}

	/** Ressort amorti : 0 à x = 0, oscille autour de 0 et s'éteint (freq oscillations, amortissement damp). */
	static float spring(float x, float freq, float damp) {
		x = Mth.clamp(x, 0, 1);
		return (float) (Math.exp(-damp * x) * Math.sin(Mth.TWO_PI * freq * x)) * (1 - x);
	}

	/** Avancement (0..1) de t dans l'intervalle [a, a + len] (len <= 0 : déjà fini). */
	static float in(float t, float a, float len) {
		return len <= 0 ? (t >= a ? 1 : 0) : Mth.clamp((t - a) / len, 0, 1);
	}
}
