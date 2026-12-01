package minepiece.noah.forge;

import org.jspecify.annotations.Nullable;

/**
 * Sabres dont on peut récupérer les pièces pour la forge (modèles 3D : tools/MakeForgeParts.java) et ce que chaque pièce
 * apporte au sabre forgé :
 *  - la lame donne l'essentiel des dégâts ;
 *  - la garde ajoute un peu de dégâts et une part de la durabilité ;
 *  - le manche fixe la vitesse d'attaque et donne le reste de la durabilité.
 * Les trois pièces d'un même sabre redonnent exactement ses stats d'origine (ex. Yoru : 13 + 1 de base = 14 de dégâts,
 * vitesse 1,6, 3000 de durabilité) ; en mélangeant, on combine les points forts de chacun.
 */
public enum ForgeSword {
	//                         lame   garde   garde   manche  manche
	//                         dégâts dégâts  durab.  vitesse durab.
	WADO("wado", "Wado Ichimonji", 9.0, 2.0, 1500, -2.2, 1000),
	SHISUI("shisui", "Shisui", 7.0, 2.0, 1600, -2.4, 900),
	KITETSU("kitetsu", "Sandai Kitetsu", 9.0, 1.0, 1400, -2.2, 1100),
	YUBASHIRI("yubashiri", "Yubashiri", 7.5, 1.5, 1300, -2.0, 1200),
	YORU("yoru", "Yoru", 11.0, 2.0, 1800, -2.4, 1200),
	// pièces seules (styles originaux de tools/MakeForgeCustom.java) : chacune a ses points forts et ses faiblesses
	CORAIL("corail", "Corail", 8.5, 1.5, 1400, -2.2, 1000),
	TEMPETE("tempete", "Tempête", 9.0, 2.0, 1600, -2.4, 1100),
	KRAKEN("kraken", "Kraken", 8.0, 1.5, 1300, -2.1, 1000),
	SAKURA("sakura", "Sakura", 7.0, 1.0, 1200, -1.8, 900),
	LUNE("lune", "Lune", 8.5, 1.5, 1400, -2.0, 1000),
	BRAISE("braise", "Braise", 9.5, 1.5, 1500, -2.3, 1100),
	GIVRE("givre", "Givre", 8.0, 1.0, 1300, -2.1, 1000),
	JADE("jade", "Jade", 10.0, 1.5, 1700, -2.6, 1200),
	OBSIDIENNE("obsidienne", "Obsidienne", 10.5, 2.5, 900, -2.4, 800),
	OS("os", "Os", 7.5, 2.0, 1100, -2.2, 900),
	MARINE("marine", "Marine", 8.0, 1.5, 1600, -2.0, 1300),
	PIRATE("pirate", "Pirate", 7.0, 1.0, 1000, -1.9, 800),
	TIGRE("tigre", "Tigre", 9.0, 1.5, 1400, -2.1, 1000),
	DRAGON("dragon", "Dragon", 10.5, 2.0, 1800, -2.6, 1200),
	SOLEIL("soleil", "Soleil", 9.0, 2.0, 1500, -2.3, 1100),
	ABYSSE("abysse", "Abysse", 9.5, 1.5, 1500, -2.2, 1000),
	TONNERRE("tonnerre", "Tonnerre", 9.0, 1.5, 1300, -1.9, 900),
	ROSE_DES_VENTS("rose_des_vents", "Rose des vents", 6.5, 1.0, 1200, -1.5, 900),
	BAMBOU("bambou", "Bambou", 7.5, 1.0, 1100, -1.8, 1000),
	CREPUSCULE("crepuscule", "Crépuscule", 6.0, 1.0, 1000, -1.4, 700);

	/** Valeur des composants minepiece:forge_manche / _garde / _lame (et suffixe des objets : lame_yoru...). */
	public final String key;
	public final String displayName;
	public final double bladeDamage, guardDamage, handleSpeed;
	public final int guardDurability, handleDurability;

	ForgeSword(String key, String displayName, double bladeDamage, double guardDamage, int guardDurability, double handleSpeed,
			int handleDurability) {
		this.key = key;
		this.displayName = displayName;
		this.bladeDamage = bladeDamage;
		this.guardDamage = guardDamage;
		this.guardDurability = guardDurability;
		this.handleSpeed = handleSpeed;
		this.handleDurability = handleDurability;
	}

	/** « de Corail », « d'Obsidienne »... */
	public String ofName() {
		return ("AEIOUYÉ".indexOf(Character.toUpperCase(displayName.charAt(0))) >= 0 ? "d'" : "de ") + displayName;
	}

	public static @Nullable ForgeSword byKey(@Nullable String key) {
		for (ForgeSword s : values()) {
			if (s.key.equals(key)) {
				return s;
			}
		}
		return null;
	}
}
