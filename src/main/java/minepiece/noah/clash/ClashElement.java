package minepiece.noah.clash;

/**
 * Élément d'une attaque : couleurs (barre du QTE, effets, fusion des égalités) et emblème affiché au bout de la barre.
 * Les couleurs sont en 0xRRGGBB. L'emblème est textures/gui/clash/emblem_<id>.png (32 x 32).
 */
public enum ClashElement {
	LIGHTNING("lightning", 0x2E7BFF, 0x9FE6FF, 0xF2FBFF),
	FIRE("fire", 0xFF5A12, 0xFFB52E, 0xFFF4D6),
	QUAKE("quake", 0xE8F2FF, 0x8FA8C8, 0xFFFFFF),
	ICE("ice", 0x7FD8FF, 0xE0F8FF, 0xFFFFFF),
	GRAVITY("gravity", 0x7A2BD8, 0xC08BFF, 0xF4E8FF),
	NEUTRAL("neutral", 0xC8C8C8, 0xFFFFFF, 0xFFFFFF);

	public final String id;
	/** Couleur principale (moitié de la barre). */
	public final int primary;
	/** Couleur secondaire (reflets, éclats). */
	public final int secondary;
	/** Couleur du noyau (presque blanc). */
	public final int core;

	ClashElement(String id, int primary, int secondary, int core) {
		this.id = id;
		this.primary = primary;
		this.secondary = secondary;
		this.core = core;
	}

	public static ClashElement byId(String id) {
		for (ClashElement e : values()) {
			if (e.id.equals(id)) {
				return e;
			}
		}
		return NEUTRAL;
	}
}
