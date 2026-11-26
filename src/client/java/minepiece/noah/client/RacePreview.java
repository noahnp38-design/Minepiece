package minepiece.noah.client;

import minepiece.noah.data.Race;
import net.minecraft.world.entity.Entity;

/**
 * Aperçu d'une race dans le menu de création : pendant que SelectionScreen extrait l'état de rendu du joueur, la race
 * choisie à l'écran remplace (pour ce seul appel) celle de son profil. Le rendu utilise donc les VRAIS modèles des races
 * (RaceLayer : ailes, branchies, oreilles, flamme...). Rien n'est modifié côté serveur ni dans le profil.
 */
public final class RacePreview {
	private static Entity target;
	private static Race race;

	private RacePreview() {}

	public static void begin(Entity entity, Race previewRace) {
		target = entity;
		race = previewRace;
	}

	public static void end() {
		target = null;
		race = null;
	}

	/** Race à dessiner pour cette entité : celle de l'aperçu pendant l'extraction du menu, sinon celle du profil. */
	public static Race raceFor(Entity entity, Race fallback) {
		return entity != null && entity == target && race != null ? race : fallback;
	}
}
