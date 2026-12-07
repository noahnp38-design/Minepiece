package minepiece.noah.ability.blackleg;

import minepiece.noah.MinePiece;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/**
 * Sons de la Jambe Noire. Tous ORIGINAUX, synthétisés par tools/sounds/make_blackleg_sounds.py (lancé par Blender) :
 * fichiers .ogg mono dans assets/minepiece/sounds/blackleg/, événements blackleg.* déclarés dans assets/minepiece/sounds.json.
 * Ils sont joués aux instants des événements des animations (dj_attacks.py), donc synchronisés avec le corps.
 */
public final class BlackLegSounds {
	/** Fouet de l'air d'un coup de pied (3 variantes). */
	public static final SoundEvent WHOOSH = register("whoosh");
	/** Coup de pied qui porte, sec et lourd (3 variantes). */
	public static final SoundEvent HIT = register("hit");
	/** Coup de pied enflammé : impact + souffle de feu (2 variantes). */
	public static final SoundEvent FIRE_HIT = register("fire_hit");
	/** Élan du Premier Hachis : départ explosif, air déchiré. */
	public static final SoundEvent DASH = register("dash");
	/** Rafale de l'Extra Hachis : claquements très serrés (2 s). */
	public static final SoundEvent BARRAGE = register("barrage");
	/** Vrille de l'activation : frottement qui monte, crissements (1,3 s). */
	public static final SoundEvent SPIN = register("spin");
	/** La jambe chauffe : grésillement qui monte (0,8 s). */
	public static final SoundEvent HEAT = register("heat");
	/** Embrasement de la jambe : souffle de feu (1,0 s). */
	public static final SoundEvent IGNITE = register("ignite");
	/** Crépitement des flammes de la jambe (court, rejoué en boucle douce). */
	public static final SoundEvent CRACKLE = register("crackle");
	/** Flambage Shot : explosion de feu à l'impact (1,6 s). */
	public static final SoundEvent EXPLOSION = register("explosion");
	/** La cible écrase le sol : boum sourd, éboulis (1,4 s). */
	public static final SoundEvent SLAM = register("slam");
	/** Extinction : coup de talon au sol et bouffée de fumée (0,7 s). */
	public static final SoundEvent EXTINGUISH = register("extinguish");
	/** Réception au sol après une attaque (0,4 s). */
	public static final SoundEvent LAND = register("land");

	private BlackLegSounds() {}

	private static SoundEvent register(String name) {
		Identifier id = MinePiece.id("blackleg." + name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}

	/** Appelé au démarrage : charge la classe, donc enregistre les sons. */
	public static void init() {}
}
