package minepiece.noah.ability.gomu;

/**
 * Chronologie d'un coup du Gomu Gomu no Mi (ticks), partagée par le serveur (instant des dégâts) et les clients
 * (animations) : les cinq phases de chaque attaque.
 * <pre>
 *  0 ─ pose ─ cock ─ tension ─┬─ extend ─┬─ impact ─┬─ retract ─┬─ recover ─ total
 *     anticipation            │accélération│  impact  │ rétraction│ récupération
 *                         launch()     hit()
 * </pre>
 *
 * @param pose    le corps prend sa posture (torse qui tourne, jambes qui s'écartent)
 * @param cock    le bras s'étire en arrière (armement)
 * @param tension le bras armé reste sous tension (il tremble)
 * @param extend  projection explosive vers la cible
 * @param impact  le poing (ou les paumes) reste sur la cible
 * @param retract rétraction élastique
 * @param recover retour à la position normale (petit rebond)
 */
public record GomuTiming(int pose, int cock, int tension, int extend, int impact, int retract, int recover) {
	/** Fin de l'anticipation : le poing part. */
	public int launch() {
		return pose + cock + tension;
	}

	/** Instant prévu de l'impact. */
	public int hit() {
		return launch() + extend;
	}

	public int total() {
		return hit() + impact + retract + recover;
	}

	public long pack() {
		return GomuConfig.pack(pose, cock, tension, extend, impact, retract, recover);
	}

	public static GomuTiming unpack(long packed) {
		return new GomuTiming(GomuConfig.unpack(packed, 0), GomuConfig.unpack(packed, 1), GomuConfig.unpack(packed, 2),
				GomuConfig.unpack(packed, 3), GomuConfig.unpack(packed, 4), GomuConfig.unpack(packed, 5), GomuConfig.unpack(packed, 6));
	}
}
