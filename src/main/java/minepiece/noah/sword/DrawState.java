package minepiece.noah.sword;

/**
 * Machine à états du dégainage (décidée par le serveur, synchronisée à tous les joueurs qui voient l'épéiste) :
 * <pre>
 *   SHEATHED --(touche G, ou technique)--> DRAWING --(fin de l'animation)--> DRAWN
 *   DRAWN --(technique)--> ATTACKING --(fin de la technique)--> DRAWN
 *   DRAWN --(touche G, objet pris en main, transformation...)--> SHEATHING --(claquement de la garde)--> SHEATHED
 * </pre>
 * L'équipement ne peut changer qu'en SHEATHED ; une attaque ne part que depuis DRAWN (ou enchaîne DRAWING puis
 * l'attaque, voir SwordGear.prepareTechnique).
 */
public enum DrawState {
	SHEATHED,
	DRAWING,
	DRAWN,
	ATTACKING,
	SHEATHING;

	/** Les sabres du style sont dans les mains (ou la bouche). */
	public boolean inHands() {
		return this == DRAWN || this == ATTACKING;
	}

	/** Animation de dégainage ou de rangement en cours. */
	public boolean transition() {
		return this == DRAWING || this == SHEATHING;
	}

	public static DrawState byId(int id) {
		DrawState[] v = values();
		return id >= 0 && id < v.length ? v[id] : SHEATHED;
	}
}
