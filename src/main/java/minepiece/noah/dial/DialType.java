package minepiece.noah.dial;

import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Rarity;

/**
 * Les Dials de Skypiea : des coquillages qui absorbent un élément (vent, impact, feu, lumière, son, nuage, chaleur)
 * puis le relâchent quand on appuie sur leur pointe.
 *
 * Commandes (DialItem) :
 *   accroupi + clic droit maintenu : le Dial absorbe son élément (Impact et Reject : garde, ils encaissent les coups) ;
 *   clic droit : le Dial relâche ce qu'il contient (BURST : d'un coup ; HOLD : tant qu'on maintient le clic).
 *
 * La charge (Dials.CHARGE) va de 0 à {@link #capacity} ; elle s'affiche en barre sous l'icône, l'objet brille une fois
 * plein. Unités : Impact et Reject comptent les dégâts encaissés en dixièmes de point ; Tone compte les sons enregistrés.
 */
public enum DialType {
	/** Souffle de vent : bourrasque qui repousse, coussin d'air en chute. */
	BREATH("breath_dial", 0x9FE3FF, 100, Release.BURST, Source.WIND, Rarity.COMMON, ItemUseAnimation.TOOT_HORN),
	/** Jet de vent surpuissant : propulse son porteur (ruée dans la direction du regard). */
	JET("jet_dial", 0x3D8BFF, 100, Release.BURST, Source.WIND, Rarity.RARE, ItemUseAnimation.BLOCK),
	/** Encaisse les coups (garde) et rend toute leur force au contact. */
	IMPACT("impact_dial", 0xFFB347, 600, Release.BURST, Source.HIT, Rarity.RARE, ItemUseAnimation.BLOCK),
	/** Impact décuplé : dévastateur, mais le contrecoup broie le bras de celui qui le déclenche. */
	REJECT("reject_dial", 0xC8283C, 300, Release.BURST, Source.HIT, Rarity.EPIC, ItemUseAnimation.BLOCK),
	/** Lance-flammes. */
	FLAME("flame_dial", 0xFF6A1F, 400, Release.HOLD, Source.FIRE, Rarity.UNCOMMON, ItemUseAnimation.BLOCK),
	/** Lame d'air tranchante qui file droit devant. */
	AXE("axe_dial", 0x7FE0A8, 100, Release.BURST, Source.WIND, Rarity.RARE, ItemUseAnimation.BLOCK),
	/** Lumière : éclaire autour de soi, fait briller et éblouit ce qu'on vise. */
	LAMP("lamp_dial", 0xFFF07A, 600, Release.HOLD, Source.LIGHT, Rarity.COMMON, ItemUseAnimation.BLOCK),
	/** Enregistre les sons alentour et les rejoue. */
	TONE("tone_dial", 0xD08CFF, 32, Release.BURST, Source.SOUND, Rarity.UNCOMMON, ItemUseAnimation.TOOT_HORN),
	/** Nuage de route : déroule un chemin de nuage sous ses pas (Milky Road). */
	MILKY("milky_dial", 0xEEF2FF, 200, Release.HOLD, Source.CLOUD, Rarity.UNCOMMON, ItemUseAnimation.BLOCK),
	/** Chaleur : fait fondre la glace, cuit la nourriture au sol, réchauffe. */
	HEAT("heat_dial", 0xFF8A5A, 400, Release.HOLD, Source.HEAT, Rarity.COMMON, ItemUseAnimation.BLOCK),
	/** Nuage de fer : dresse un mur de nuage aussi dur que l'acier. */
	EISEN("eisen_dial", 0xA9B6C4, 100, Release.BURST, Source.CLOUD, Rarity.EPIC, ItemUseAnimation.BLOCK);

	/** BURST : un clic libère tout (ou une dose) ; HOLD : libération continue tant que le clic est maintenu. */
	public enum Release { BURST, HOLD }

	/** Ce que le Dial absorbe quand on le charge. */
	public enum Source { WIND, HIT, FIRE, LIGHT, SOUND, CLOUD, HEAT }

	public final String id;
	public final int color;
	public final int capacity;
	public final Release release;
	public final Source source;
	public final Rarity rarity;
	public final ItemUseAnimation animation;

	DialType(String id, int color, int capacity, Release release, Source source, Rarity rarity, ItemUseAnimation animation) {
		this.id = id;
		this.color = color;
		this.capacity = capacity;
		this.release = release;
		this.source = source;
		this.rarity = rarity;
		this.animation = animation;
	}

	/** Coût d'un déclenchement (BURST) ou d'un tick de libération (HOLD), en unités de charge. */
	public int cost() {
		return switch (this) {
			case BREATH -> 25;
			case JET -> 34;
			case AXE -> 34;
			case EISEN -> 100;
			case FLAME -> 3;
			case LAMP -> 1;
			case HEAT -> 2;
			case MILKY -> 1;
			// Impact, Reject, Tone : tout le contenu part d'un coup
			default -> 1;
		};
	}

	/** Recharge (ticks) après un déclenchement BURST. */
	public int cooldown() {
		return switch (this) {
			case BREATH -> 12;
			case JET -> 16;
			case AXE -> 14;
			case IMPACT -> 20;
			case REJECT -> 60;
			case EISEN -> 40;
			default -> 10;
		};
	}

	public static DialType byId(String id) {
		for (DialType t : values()) {
			if (t.id.equals(id)) {
				return t;
			}
		}
		return null;
	}
}
