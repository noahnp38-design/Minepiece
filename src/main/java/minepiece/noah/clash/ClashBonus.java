package minepiece.noah.clash;

/**
 * Bonus accordés au vainqueur d'un clash (tous des multiplicateurs, 1 = aucun changement). Appliqués à la VRAIE attaque :
 * taille du modèle ET rayon de collision, dégâts, rayon d'explosion, cratère, quantité de particules, volume du son.
 */
public record ClashBonus(double size, double damage, double blastRadius, double crater, double particles, double sound,
		boolean shockwave) {
	public static final ClashBonus NONE = new ClashBonus(1, 1, 1, 1, 1, 1, false);

	public static ClashBonus fromConfig(ClashConfig c) {
		return new ClashBonus(c.winSizeBonus, c.winDamageBonus, c.winBlastRadiusBonus,
				c.winTerrainDestruction ? c.winCraterBonus : 0.0, c.winParticleBonus, c.winSoundBonus, c.winShockwave);
	}
}
