package minepiece.noah.clash;

/**
 * Famille d'une attaque pour la compatibilité des clashs (réglable dans config/minepiece-clash.json, "compatibility").
 * Les attaques au corps à corps n'ont PAS de type : elles ne s'enregistrent jamais auprès du ClashManager.
 */
public enum ClashType {
	/** Sphère d'énergie lancée (Raigo, Entei...). */
	SPHERE,
	/** Projectile géant non sphérique (poing de feu, dragon...). */
	GIANT_PROJECTILE,
	/** Attaque ultime (la plus puissante d'un fruit). */
	ULTIMATE,
	/** Rayon continu (réservé à de futures attaques). */
	BEAM;

	public static ClashType byName(String s) {
		for (ClashType t : values()) {
			if (t.name().equalsIgnoreCase(s)) {
				return t;
			}
		}
		return null;
	}
}
