package minepiece.noah.haki;

/**
 * Chronologie du Haki de l'Armement (Busoshoku), partagée par le serveur (sons, dépenses) et le client (texture du
 * skin, poses en 1re et 3e personne). Unité : ticks (20 = 1 s).
 *
 * Activation : la « couverture » c monte de 0 à {@link #FULL} à raison de 1 par tick :
 *   0 .. FOCUS                 concentration : garde, poings serrés, léger voile sombre sur les mains ;
 *   FOCUS .. FOCUS+SPREAD      propagation sur le bras principal : doigts -> main -> poignet -> avant-bras -> coude ;
 *   FOCUS+LAG .. +SPREAD       même propagation sur l'autre bras, décalée de LAG (jamais les deux bras d'un coup) ;
 *   .. FULL                    stabilisation : un léger reflet remonte l'avant-bras puis tout se fige.
 * Désactivation : c redescend jusqu'à 0 en {@link #RETREAT} ticks (le noir se retire dans l'ordre inverse) ; à 0, le
 * skin d'origine est rendu tel quel.
 */
public final class BusoTimeline {
	public static final float FOCUS = 8.0F;
	public static final float SPREAD = 18.0F;
	public static final float LAG = 6.0F;
	public static final float SETTLE = 4.0F;
	public static final float FULL = FOCUS + LAG + SPREAD + SETTLE;   // 36
	public static final float RETREAT = 20.0F;
	/** Durée de la pose d'activation (concentration -> retour aux animations normales). */
	public static final int POSE = 44;

	private BusoTimeline() {}

	private static float clamp(float x) {
		return Math.max(0.0F, Math.min(1.0F, x));
	}

	/** Avancement (0..1) de la propagation sur le bras principal. */
	public static float first(float c) {
		return clamp((c - FOCUS) / SPREAD);
	}

	/** Avancement (0..1) de la propagation sur le second bras. */
	public static float second(float c) {
		return clamp((c - FOCUS - LAG) / SPREAD);
	}

	/** Voile sombre de la concentration (0..1). */
	public static float veil(float c) {
		float x = clamp(c / FOCUS);
		return x * x * (3.0F - 2.0F * x);
	}

	/** Position (0..1) du reflet de stabilisation, -1 en dehors de cette phase. */
	public static float settle(float c) {
		float s = FULL - SETTLE;
		return c < s || c >= FULL ? -1.0F : (c - s) / SETTLE;
	}
}
