package minepiece.noah.client.cinematic;

/**
 * Image clé d'une cinématique : à l'instant time (ticks depuis le début, fractions comprises), la caméra est en
 * position, regarde vers target, avec ce champ de vision (degrés) et ce roulis (degrés). ease : courbe d'arrivée sur
 * cette clé depuis la précédente. Les points sont évalués à l'instant courant (ils suivent ce qu'ils visent), puis reliés
 * par une courbe de Catmull-Rom : pas d'à-coups entre les plans.
 */
public record CinematicKeyframe(float time, CinematicPoint position, CinematicPoint target, float fov, float roll, Ease ease) {

	/** Courbes d'easing (0..1 -> 0..1). */
	public enum Ease {
		LINEAR, IN, OUT, IN_OUT, OUT_BACK, OUT_EXPO;

		public float apply(float x) {
			x = Math.max(0.0F, Math.min(1.0F, x));
			return switch (this) {
				case LINEAR -> x;
				case IN -> x * x * x;
				case OUT -> 1.0F - (1.0F - x) * (1.0F - x) * (1.0F - x);
				case IN_OUT -> x < 0.5F ? 4.0F * x * x * x : 1.0F - (float) Math.pow(-2.0F * x + 2.0F, 3) / 2.0F;
				case OUT_BACK -> {
					float c1 = 1.4F, c3 = c1 + 1.0F, t = x - 1.0F;
					yield 1.0F + c3 * t * t * t + c1 * t * t;
				}
				case OUT_EXPO -> x >= 1.0F ? 1.0F : 1.0F - (float) Math.pow(2.0, -9.0 * x);
			};
		}
	}
}
