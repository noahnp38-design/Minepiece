package minepiece.noah.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;

/**
 * Les races jouables. Les textes bonus / malus ne servent qu'à l'affichage :
 * les vraies valeurs sont dans RaceEffects (attributs et multiplicateurs) et RacePowers (souffle, flamme, étincelles).
 * Aucune race ne vole : les ailes des Skypiéens et des Lunariens sont animées mais ne portent pas.
 */
public enum Race {
	HUMAN("Humain", "Race polyvalente, intéressante pour la progression.",
			"Endurance +10 %, maîtrise +5 %", "Aucun"),
	SKYPIEAN("Skypiéen", "Peuple du ciel aux petites ailes blanches, spécialiste des déplacements aériens et de l'exploration.",
			"Dégâts de chute -50 %, contrôle en l'air +15 %", "Ne vole pas"),
	FISHMAN("Homme-Poisson", "Venu des profondeurs, idéal pour l'exploration maritime.",
			"Respire sous l'eau sans limite, nage +25 %", "Aucun"),
	MINK("Mink", "Race spécialisée dans l'agilité.",
			"Vitesse +8 % sur terre, saut +10 %", "Aucun"),
	LUNARIAN("Lunarien", "Ailes noires et flamme dans le dos : alterne entre défense et mobilité.",
			"Flamme allumée : dégâts -8 % ; éteinte : vitesse +8 %", "Un seul des deux bonus à la fois");

	/**
	 * Lecture / écriture de la race dans les données du joueur.
	 * "MAN" et "GIANT" sont d anciennes races supprimées : les joueurs qui les avaient deviennent Humains au lieu de perdre
	 * leur profil (leur taille et leur portée redeviennent normales à la connexion : RaceEffects.apply).
	 */
	public static final Codec<Race> CODEC = Codec.STRING.comapFlatMap(name -> {
		if ("MAN".equals(name) || "GIANT".equals(name)) {
			return DataResult.success(HUMAN);
		}
		try {
			return DataResult.success(Race.valueOf(name));
		} catch (IllegalArgumentException e) {
			return DataResult.error(() -> "Valeur inconnue : " + name);
		}
	}, Race::name);

	private final String displayName;
	private final String description;
	private final String bonus;
	private final String malus;

	Race(String displayName, String description, String bonus, String malus) {
		this.displayName = displayName;
		this.description = description;
		this.bonus = bonus;
		this.malus = malus;
	}

	public String displayName() { return displayName; }
	public String description() { return description; }
	/** Texte court des bonus. */
	public String bonus() { return bonus; }
	/** Texte court des malus. */
	public String malus() { return malus; }

	/** Vrai si la race a des ailes (Skypiéen, Lunarien) : purement visuelles, elles ne permettent pas de voler. */
	public boolean hasWings() {
		return this == SKYPIEAN || this == LUNARIAN;
	}

	public static Race byId(int id) {
		Race[] v = values();
		return id >= 0 && id < v.length ? v[id] : null;
	}
}
