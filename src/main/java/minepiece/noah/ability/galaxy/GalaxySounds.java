package minepiece.noah.ability.galaxy;

import minepiece.noah.MinePiece;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/**
 * Sons de Galaxy Impact (Galaxy Style de Garp). Tous ORIGINAUX, synthétisés par tools/sounds/make_galaxy_sounds.py
 * (lancé par Blender) : fichiers .ogg mono dans assets/minepiece/sounds/galaxy/, événements galaxy.* déclarés dans
 * assets/minepiece/sounds.json (haki_crackle : 3 variantes, haki_snap : 2 ; impact, concentrate et debris en flux).
 */
public final class GalaxySounds {
	/** Préparation : grondement grave qui monte, vibration (1,6 s). */
	public static final SoundEvent PREP_RUMBLE = register("prep_rumble");
	/** Petits craquements secs et sombres du Haki (0,5 s, 3 variantes). */
	public static final SoundEvent HAKI_CRACKLE = register("haki_crackle");
	/** Décollage : explosion d'air sourde et souffle puissant (1,2 s). */
	public static final SoundEvent LAUNCH_BURST = register("launch_burst");
	/** Ascension : sifflement de vitesse qui monte puis retombe (1,0 s). */
	public static final SoundEvent RISE_WIND = register("rise_wind");
	/** Concentration : basses qui enflent, crépitements de plus en plus serrés (2,4 s). */
	public static final SoundEvent CONCENTRATE = register("concentrate");
	/** Montée de tension, coupée net à la fin (1,3 s). */
	public static final SoundEvent TENSION = register("tension");
	/** Claquement violent du Haki (0,6 s, 2 variantes). */
	public static final SoundEvent HAKI_SNAP = register("haki_snap");
	/** La frappe : claquement, explosion de pression, gros impact grave (1,8 s). */
	public static final SoundEvent RELEASE = register("release");
	/** Onde de pression qui descend du poing vers le sol (0,6 s). */
	public static final SoundEvent WAVE = register("wave");
	/** Impact au sol massif : boum très grave, grondement qui roule, échos (4,5 s). */
	public static final SoundEvent IMPACT = register("impact");
	/** Fracturation de la roche (2,0 s). */
	public static final SoundEvent ROCK_FRACTURE = register("rock_fracture");
	/** Débris et cailloux qui retombent, de plus en plus espacés (2,5 s). */
	public static final SoundEvent DEBRIS = register("debris");
	/** Atterrissage : choc sourd et bouffée de poussière (0,8 s). */
	public static final SoundEvent LAND = register("land");

	private GalaxySounds() {}

	private static SoundEvent register(String name) {
		Identifier id = MinePiece.id("galaxy." + name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}

	/** Appelé au démarrage : charge la classe, donc enregistre les sons. */
	public static void init() {}
}
