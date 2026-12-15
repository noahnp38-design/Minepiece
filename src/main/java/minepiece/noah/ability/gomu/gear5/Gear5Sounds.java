package minepiece.noah.ability.gomu.gear5;

import minepiece.noah.MinePiece;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/**
 * Sons originaux du Gear 5 (synthétisés : tools/sounds/make_gear5_sounds.py ; aucun extrait d'œuvre existante).
 * Percussions joyeuses calées sur les impulsions, rebonds caoutchouteux discrets en déplacement, plus forts en attaque.
 */
public final class Gear5Sounds {
	private Gear5Sounds() {}

	public static final SoundEvent DRUM = register("drum");
	public static final SoundEvent DRUMS = register("drums");
	public static final SoundEvent DRUMS_SLOW = register("drums_slow");
	public static final SoundEvent HEARTBEAT = register("heartbeat");
	public static final SoundEvent STEP = register("step");
	public static final SoundEvent STEP_QUICK = register("step_quick");
	public static final SoundEvent JUMP = register("jump");
	public static final SoundEvent LANDING = register("landing");
	public static final SoundEvent STRETCH = register("stretch");
	public static final SoundEvent HAKI = register("haki");
	public static final SoundEvent DECOMPRESS = register("decompress");
	public static final SoundEvent RUBBER_HIT = register("rubber_hit");
	public static final SoundEvent GIGANT_STEP = register("gigant_step");
	public static final SoundEvent GIGANT_GROW = register("gigant_grow");
	public static final SoundEvent KAMINARI = register("kaminari");
	public static final SoundEvent THUNDER = register("thunder");
	public static final SoundEvent GATLING = register("gatling");
	public static final SoundEvent BAJRANG_CHARGE = register("bajrang_charge");
	public static final SoundEvent BAJRANG_IMPACT = register("bajrang_impact");
	public static final SoundEvent BREATH = register("breath");
	public static final SoundEvent WHOOSH = register("whoosh");
	public static final SoundEvent LAUGH = register("laugh");

	private static SoundEvent register(String name) {
		Identifier id = MinePiece.id("gear5." + name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}

	public static void init() {}
}
