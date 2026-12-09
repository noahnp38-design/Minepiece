package minepiece.noah.ability.ope;

import minepiece.noah.MinePiece;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/**
 * Sons de l'Ope Ope no Mi. Tous ORIGINAUX, synthétisés par tools/sounds/make_ope_sounds.py (lancé par Blender) : fichiers
 * .ogg mono dans assets/minepiece/sounds/ope/, événements ope.* déclarés dans assets/minepiece/sounds.json.
 */
public final class OpeSounds {
	/** ROOM : la petite sphère vibre dans la main puis s'étend dans un souffle grave et cristallin (1,6 s). */
	public static final SoundEvent ROOM_OPEN = register("room_open");
	/** ROOM : la paroi se fige (relâchement de B), tintement bref (0,6 s). */
	public static final SoundEvent ROOM_SET = register("room_set");
	/** ROOM : la paroi se dissout (0,9 s). */
	public static final SoundEvent ROOM_CLOSE = register("room_close");
	/** Shambles : claquement spatial sec, l'air se referme dans le vide laissé (0,5 s). */
	public static final SoundEvent SHAMBLES = register("shambles");
	/** Takt : bourdonnement qui monte quand les objets décollent (1,2 s). */
	public static final SoundEvent TAKT_LIFT = register("takt_lift");
	/** Takt : lancer, souffle qui file (0,7 s). */
	public static final SoundEvent TAKT_THROW = register("takt_throw");
	/** Counter Shock : choc de défibrillateur, coup sourd et crépitement électrique (1,0 s). */
	public static final SoundEvent COUNTER_SHOCK = register("counter_shock");
	/** Gamma Knife : la lame d'énergie se forme, bourdonnement qui monte (0,6 s). */
	public static final SoundEvent GAMMA_CHARGE = register("gamma_charge");
	/** Gamma Knife : la lame traverse, souffle d'énergie et grave étouffé (1,1 s). */
	public static final SoundEvent GAMMA_PIERCE = register("gamma_pierce");
	/** Amputate (clic gauche dans la ROOM) : « shing » bref, tintement, note cristalline de la ROOM (0,45 s). */
	public static final SoundEvent AMPUTATE = register("amputate");

	private OpeSounds() {}

	/** Charge la classe (les sons sont enregistrés au démarrage). */
	public static void init() {}

	private static SoundEvent register(String name) {
		Identifier id = MinePiece.id("ope." + name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}
}
