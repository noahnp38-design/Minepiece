package minepiece.noah.client.profile;

import java.util.List;

import minepiece.noah.client.RaceKeys;
import minepiece.noah.data.Race;

/**
 * Fiche de l'onglet Race du profil : bonus de chaque race. Pas de commandes ni de malus : retirés à la demande du joueur
 * (les races n'ont pas de malus).
 * Texte d'affichage seulement : les vraies valeurs sont dans RaceEffects (tableau d'équilibrage en tête du fichier) et
 * RacePowers (flamme, étincelles, souffle). Si un nombre change là-bas, le changer ici aussi.
 */
public final class RaceGuide {
	public record Entry(List<String> bonuses) {}

	public static Entry of(Race race) {
		return switch (race) {
			case HUMAN -> new Entry(
					List.of("+10 % de récupération d'endurance (énergie de Haki, vol du Phénix)",
							"+5 % d'expérience de maîtrise du Haki et des styles de combat",
							"Race polyvalente, intéressante pour la progression"));
			case SKYPIEAN -> new Entry(
					List.of("Dégâts de chute -50 %",
							"+15 % de contrôle des déplacements en plein air",
							"Petites ailes blanches animées"));
			case FISHMAN -> new Entry(
					List.of("Respiration illimitée sous l'eau",
							"Vitesse de nage +25 %",
							"Branchies et caractéristiques aquatiques"));
			case MINK -> new Entry(
					List.of("Vitesse de déplacement +8 % sur terre",
							"Hauteur de saut +10 %",
							"Petites étincelles électriques pendant les combats (visuelles)"));
			case LUNARIAN -> new Entry(
					List.of("Flamme allumée : dégâts reçus -8 %",
							"Flamme éteinte : vitesse de déplacement +8 % sur terre",
							"Touche " + RaceKeys.keyName() + " : allumer ou éteindre la flamme",
							"Ailes noires et flamme animée dans le dos"));
		};
	}

	private RaceGuide() {}
}
