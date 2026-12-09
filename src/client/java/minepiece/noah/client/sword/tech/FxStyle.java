package minepiece.noah.client.sword.tech;

import java.util.Locale;

import minepiece.noah.sword.tech.TechNet;

/**
 * Teintes des effets d'épéiste : cœur (trait vif) et lueur. Avec le Haki de l'armement, le vent et l'acier deviennent
 * noirs bordés de rouge (lames imprégnées) ; avec le Haki des rois, le rouge est plus vif.
 */
public enum FxStyle {
	WIND(0xFFFFFF, 0x9FE2FF),
	STEEL(0xFFFFFF, 0xC4D2EC),
	FIRE(0xFFF1B8, 0xFF6512),
	BLUE_FIRE(0xF0FFFF, 0x3A97FF),
	HAKI(0x0B0507, 0xC20F2C),
	KING(0x0B0507, 0xFF2236),
	DUST(0xEEE5D4, 0xB4A78F),
	DARK(0x150A1E, 0x8C3DE2),
	GOLD(0xFFF6D2, 0xFFC03A),
	/** Sanzen Sekai : blanc et argent bleuté (#FFFFFF, #CFDCE8). */
	SANZEN(0xFFFFFF, 0xCFDCE8);

	public final int core, glow;

	FxStyle(int core, int glow) {
		this.core = core;
		this.glow = glow;
	}

	public boolean dark() {
		return this == HAKI || this == KING || this == DARK;
	}

	/** Teinte nommée dans la fiche de la technique, transformée par le Haki du lanceur. */
	public static FxStyle of(String name, int flags) {
		FxStyle s;
		try {
			s = name == null ? WIND : valueOf(name.toUpperCase(Locale.ROOT));
		} catch (IllegalArgumentException e) {
			s = WIND;
		}
		return s.withHaki(flags);
	}

	public FxStyle withHaki(int flags) {
		boolean arm = (flags & TechNet.F_ARMAMENT) != 0, king = (flags & TechNet.F_KING) != 0;
		if ((this == WIND || this == STEEL || this == SANZEN) && (arm || king)) return king ? KING : HAKI;
		if (this == HAKI && king) return KING;
		return this;
	}
}
