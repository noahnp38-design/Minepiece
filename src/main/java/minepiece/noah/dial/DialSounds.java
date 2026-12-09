package minepiece.noah.dial;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/**
 * Sons des Dials. Tous ORIGINAUX, synthétisés par tools/sounds/make_dial_sounds.py (lancé par Blender) : fichiers .ogg
 * dans assets/minepiece_dials/sounds/dial/, événements déclarés dans assets/minepiece_dials/sounds.json (espace de noms
 * à part : le sounds.json principal du mod n'est pas touché). Sous-titres : assets/minepiece_dials/lang.
 */
public final class DialSounds {
	private DialSounds() {}

	public static final String NAMESPACE = "minepiece_dials";

	/** La coquille s'ouvre (posture). */
	public static final SoundEvent SHELL_OPEN = register("shell_open");
	/** Déclic creux : Dial vide. */
	public static final SoundEvent EMPTY = register("empty");
	/** Un choc est encaissé par la coquille (bruit sourd, étouffé). */
	public static final SoundEvent ABSORB = register("absorb");
	/** Énergie qui entre dans le Dial (scintillement de coquille). */
	public static final SoundEvent CHARGE = register("charge");
	/** La coquille se brise (fin de durabilité). */
	public static final SoundEvent SHELL_BREAK = register("shell_break");
	public static final SoundEvent IMPACT_PREP = register("impact_prep");
	/** Choc relâché : grave et sec. */
	public static final SoundEvent IMPACT_RELEASE = register("impact_release");
	public static final SoundEvent REJECT_CHARGE = register("reject_charge");
	public static final SoundEvent REJECT_RELEASE = register("reject_release");
	public static final SoundEvent REJECT_RECOIL = register("reject_recoil");
	public static final SoundEvent AXE_SLASH = register("axe_slash");
	public static final SoundEvent AXE_HIT = register("axe_hit");
	public static final SoundEvent FLAME_START = register("flame_start");
	public static final SoundEvent FLAME_LOOP = register("flame_loop");
	public static final SoundEvent FLAME_END = register("flame_end");
	public static final SoundEvent FLAME_ABSORB = register("flame_absorb");
	public static final SoundEvent FLASH_CHARGE = register("flash_charge");
	public static final SoundEvent FLASH = register("flash");
	public static final SoundEvent BREATH_GUST = register("breath_gust");
	public static final SoundEvent BREATH_PROPEL = register("breath_propel");
	public static final SoundEvent JET_DASH = register("jet_dash");
	public static final SoundEvent MILKY_RELEASE = register("milky_release");
	public static final SoundEvent CLOUD_VANISH = register("cloud_vanish");
	public static final SoundEvent HEAT_COOK = register("heat_cook");
	public static final SoundEvent HEAT_AURA = register("heat_aura");
	public static final SoundEvent LAMP_ON = register("lamp_on");
	public static final SoundEvent LAMP_OFF = register("lamp_off");
	public static final SoundEvent TONE_RECORD = register("tone_record");
	public static final SoundEvent TONE_STOP = register("tone_stop");
	public static final SoundEvent VISION_CAPTURE = register("vision_capture");

	private static SoundEvent register(String name) {
		Identifier id = Identifier.fromNamespaceAndPath(NAMESPACE, name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}

	public static void init() {}
}
