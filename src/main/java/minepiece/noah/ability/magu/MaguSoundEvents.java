package minepiece.noah.ability.magu;

import minepiece.noah.MinePiece;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/**
 * Sons du Magu Magu no Mi (magma d'Akainu). Tous ORIGINAUX, synthétisés par tools/sounds/make_magu_sounds.py (lancé par
 * Blender) : fichiers .ogg mono dans assets/minepiece/sounds/magu/, événements magu.* déclarés dans
 * assets/minepiece/sounds.json (magma_crackle : 3 variantes ; volcanic_explosion en flux). Joués par MaguSounds.
 */
public final class MaguSoundEvents {
	/** Grondement volcanique profond qui monte : transformation des bras (2,0 s). */
	public static final SoundEvent VOLCANO_RUMBLE = register("volcano_rumble");
	/** Bulles de magma visqueuses qui éclatent, grésillement (0,6 s, 3 variantes). */
	public static final SoundEvent MAGMA_CRACKLE = register("magma_crackle");
	/** Montée de chaleur, le magma gonfle puis se libère : formation du poing / de la tête de chien (1,2 s). */
	public static final SoundEvent MAGMA_SURGE = register("magma_surge");
	/** Éruption qui propulse : lancement du Dai Funka et de l'Inugami Guren (1,5 s). */
	public static final SoundEvent ERUPTION_LAUNCH = register("eruption_launch");
	/** Grognement démoniaque grave et rauque mêlé de bouillonnement (1,4 s). */
	public static final SoundEvent HOUND_GROWL = register("hound_growl");
	/** Mâchoire de roche qui claque violemment (0,5 s). */
	public static final SoundEvent JAW_SNAP = register("jaw_snap");
	/** Meigo : avancée fulgurante, air comprimé, claquement sec (0,5 s). */
	public static final SoundEvent MEIGO_THRUST = register("meigo_thrust");
	/** Meigo : impact perforant très grave et giclée de magma (1,2 s). */
	public static final SoundEvent MEIGO_IMPACT = register("meigo_impact");
	/** Explosion volcanique très grave, grondement qui roule (4,0 s). */
	public static final SoundEvent VOLCANIC_EXPLOSION = register("volcanic_explosion");
	/** Fracturation de roche (1,5 s). */
	public static final SoundEvent ROCK_FRACTURE = register("rock_fracture");
	/** Débris, cailloux et paquets de magma qui retombent, de plus en plus espacés (2,5 s). */
	public static final SoundEvent DEBRIS_FALL = register("debris_fall");
	/** Sifflement de météore qui descend (Doppler) et souffle (2,0 s). */
	public static final SoundEvent METEOR_WHISTLE = register("meteor_whistle");
	/** Impact de météore lourd (2,5 s). */
	public static final SoundEvent METEOR_IMPACT = register("meteor_impact");
	/** Poing de magma projeté vers le ciel (0,8 s). */
	public static final SoundEvent SKY_LAUNCH = register("sky_launch");

	private MaguSoundEvents() {}

	private static SoundEvent register(String name) {
		Identifier id = MinePiece.id("magu." + name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}

	/** Appelé au démarrage : charge la classe, donc enregistre les sons. */
	public static void init() {}
}
