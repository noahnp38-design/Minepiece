package minepiece.noah.dial;

/**
 * Animations du corps pour les Dials (faites dans Blender sur le squelette articulé du mod, 60 images/s, exportées dans
 * assets/minepiece/dial/anim/&lt;nom&gt;.json par tools/blender/dials/dial_anims.py). Le serveur ne connaît que leur
 * nom et leur durée ; les instants clés (contact, tir...) sont dans DialRules.
 */
public enum DialAnim {
	HOLD("dial_hold"),
	ACTIVATE("dial_activate"),
	ABSORB("dial_absorb"),
	RELEASE("dial_release"),
	IMPACT_BLOCK("impact_dial_block"),
	IMPACT_RELEASE("impact_dial_release"),
	REJECT_CHARGE("reject_dial_charge"),
	REJECT_RELEASE("reject_dial_release"),
	REJECT_RECOIL("reject_dial_recoil"),
	AXE_SLASH("axe_dial_slash"),
	FLAME_CHANNEL("flame_dial_channel"),
	FLASH_ACTIVATE("flash_dial_activate"),
	BREATH_PUSH("breath_dial_push"),
	JET_DASH("jet_dial_dash"),
	MILKY_RELEASE("milky_dial_release"),
	VISION_CAPTURE("vision_dial_capture");

	public final String file;

	DialAnim(String file) {
		this.file = file;
	}

	public static DialAnim byId(int i) {
		DialAnim[] v = values();
		return i >= 0 && i < v.length ? v[i] : HOLD;
	}
}
