package minepiece.noah.clash;

/**
 * États explicites d'un clash, dans l'ordre : FLYING (les deux attaques volent, avant le contact) → COLLISION (flash,
 * onde de choc, les sphères se bloquent) → CLASH_QTE (confrontation + QTE ~4 s) → RESOLUTION (victoire ou égalité) →
 * FINISHED (plus rien à faire, la session est retirée). CANCELLED = fin anormale (les deux lanceurs partis…).
 */
public enum ClashState {
	FLYING,
	COLLISION,
	CLASH_QTE,
	RESOLUTION,
	FINISHED,
	CANCELLED;

	public static ClashState byId(int id) {
		ClashState[] v = values();
		return id >= 0 && id < v.length ? v[id] : FINISHED;
	}
}
