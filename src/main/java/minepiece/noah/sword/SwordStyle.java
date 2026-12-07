package minepiece.noah.sword;

/**
 * Styles de sabre de l'épéiste. Le nombre de sabres équipés (SwordGear) dit quels styles sont POSSIBLES ; le joueur doit
 * en plus les avoir appris (SwordMastery). Les techniques propres à chaque style viendront plus tard : chaque technique
 * déclare le style minimal qu'elle demande (SwordTechniques).
 */
public enum SwordStyle {
	ITTORYU(1, "Ittoryu", "Style à un sabre"),
	NITORYU(2, "Nitoryu", "Style à deux sabres"),
	SANTORYU(3, "Santoryu", "Style à trois sabres");

	/** Nombre de sabres tenus : main droite, puis main gauche, puis bouche. */
	public final int swords;
	public final String displayName;
	public final String description;

	SwordStyle(int swords, String displayName, String description) {
		this.swords = swords;
		this.displayName = displayName;
		this.description = description;
	}

	/** Bit de ce style dans le masque des styles appris. */
	public int bit() {
		return 1 << ordinal();
	}

	public static SwordStyle byId(int id) {
		SwordStyle[] v = values();
		return id >= 0 && id < v.length ? v[id] : null;
	}

	/** Style qui tient exactement n sabres (1 à 3), sinon null. */
	public static SwordStyle forCount(int n) {
		for (SwordStyle s : values()) {
			if (s.swords == n) return s;
		}
		return null;
	}
}
