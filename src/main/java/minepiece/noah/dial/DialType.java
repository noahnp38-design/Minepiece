package minepiece.noah.dial;

import net.minecraft.ChatFormatting;

/**
 * Les 12 Dials de Skypiea (coquillages qui stockent une énergie et la relâchent). Chaque Dial a :
 *  - sa catégorie (combat, mobilité, utilitaire) et sa rareté ;
 *  - sa capacité, dans SON unité (points de choc pour l'Impact, secondes de lumière pour le Lamp...) ;
 *  - son temps de recharge après usage (ticks) et sa durabilité (usages avant que la coquille ne se brise) ;
 *  - sa façon de se recharger ({@link Recharge}) et la couleur de sa lueur (jauge, rendu, effets).
 * Les valeurs d'équilibrage du cahier des charges sont ici et dans {@link DialRules}.
 */
public enum DialType {
	IMPACT("impact", Category.COMBAT, Tier.RARE, 12, 8 * 20, 160, Recharge.ABSORB_IMPACT, 0x8FD8FF),
	REJECT("reject", Category.COMBAT, Tier.LEGENDARY, 12, 30 * 20, 40, Recharge.ABSORB_IMPACT, 0xFF4A32),
	AXE("axe", Category.COMBAT, Tier.RARE, 30, 6 * 20, 120, Recharge.ABSORB_SLASH, 0xBFE6FF),
	FLAME("flame", Category.COMBAT, Tier.UNCOMMON, 20, 10 * 20, 150, Recharge.ABSORB_FIRE, 0xFF9A3C),
	FLASH("flash", Category.COMBAT, Tier.UNCOMMON, 30, 15 * 20, 150, Recharge.SUNLIGHT, 0xFFF4C8),
	BREATH("breath", Category.MOBILITY, Tier.COMMON, 20, 5 * 20, 250, Recharge.OPEN_AIR, 0xCFF0FF),
	JET("jet", Category.MOBILITY, Tier.EPIC, 2, 10, 200, Recharge.TIME, 0xA8F4FF),
	MILKY("milky", Category.MOBILITY, Tier.RARE, 4, 15 * 20, 150, Recharge.ALTITUDE, 0xE8F6FF),
	HEAT("heat", Category.UTILITY, Tier.UNCOMMON, 40, 20, 300, Recharge.HEAT_SOURCE, 0xFFA050),
	LAMP("lamp", Category.UTILITY, Tier.COMMON, 600, 4, 600, Recharge.SUNLIGHT, 0xFFD27A),
	TONE("tone", Category.UTILITY, Tier.COMMON, 10, 2 * 20, 600, Recharge.NONE, 0xE6D8FF),
	VISION("vision", Category.UTILITY, Tier.UNCOMMON, 8, 3 * 20, 400, Recharge.NONE, 0xD8F6FF);

	public enum Category {
		COMBAT, MOBILITY, UTILITY;

		public String key() {
			return "dial.minepiece.category." + name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/** Rareté (5 niveaux : Minecraft n'en a que 4, d'où cette énumération). */
	public enum Tier {
		COMMON(ChatFormatting.WHITE, net.minecraft.world.item.Rarity.COMMON),
		UNCOMMON(ChatFormatting.YELLOW, net.minecraft.world.item.Rarity.UNCOMMON),
		RARE(ChatFormatting.AQUA, net.minecraft.world.item.Rarity.RARE),
		EPIC(ChatFormatting.LIGHT_PURPLE, net.minecraft.world.item.Rarity.EPIC),
		LEGENDARY(ChatFormatting.GOLD, net.minecraft.world.item.Rarity.EPIC);

		public final ChatFormatting color;
		public final net.minecraft.world.item.Rarity vanilla;

		Tier(ChatFormatting color, net.minecraft.world.item.Rarity vanilla) {
			this.color = color;
			this.vanilla = vanilla;
		}

		public String key() {
			return "dial.minepiece.tier." + name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/** Comment le Dial se remplit. */
	public enum Recharge {
		/** En posture (clic droit maintenu) : encaisse une part des coups physiques reçus de face. */
		ABSORB_IMPACT,
		/** En posture : encaisse les coups tranchants ; ou aiguisé sur une meule. */
		ABSORB_SLASH,
		/** En posture : boit les flammes reçues ; ou clic droit sur un feu, un feu de camp, de la lave. */
		ABSORB_FIRE,
		/** Seul, à la lumière du jour (ciel visible). */
		SUNLIGHT,
		/** Seul, à l'air libre, quand on ne s'en sert pas. */
		OPEN_AIR,
		/** Seul, avec le temps (charges). */
		TIME,
		/** Seul, en altitude ou sur une île céleste (nuages). */
		ALTITUDE,
		/** Seul, près d'une source de chaleur (feu, lave, fourneau allumé...). */
		HEAT_SOURCE,
		/** Pas d'énergie : le Dial enregistre (Tone, Vision). */
		NONE;

		public String key() {
			return "dial.minepiece.recharge." + name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	public final String id;
	public final Category category;
	public final Tier tier;
	/** Capacité dans l'unité du Dial. */
	public final int capacity;
	/** Recharge après usage, en ticks. */
	public final int cooldown;
	/** Nombre d'usages avant que la coquille ne se brise. */
	public final int durability;
	public final Recharge recharge;
	/** Couleur de la lueur (rainures, ouverture), aussi celle de la jauge. */
	public final int glow;

	DialType(String id, Category category, Tier tier, int capacity, int cooldown, int durability, Recharge recharge, int glow) {
		this.id = id;
		this.category = category;
		this.tier = tier;
		this.capacity = capacity;
		this.cooldown = cooldown;
		this.durability = durability;
		this.recharge = recharge;
		this.glow = glow;
	}

	/** Nom de l'objet : minepiece:&lt;id&gt;_dial. */
	public String itemName() {
		return id + "_dial";
	}

	/** Dial offensif (le bonus de recharge des Skypiéens ne s'applique qu'aux Dials NON offensifs). */
	public boolean offensive() {
		return category == Category.COMBAT;
	}

	/** Dial qui s'utilise en posture (clic droit maintenu = absorber, Maj = relâcher). */
	public boolean absorbs() {
		return this == IMPACT || this == REJECT || this == AXE || this == FLAME;
	}

	/** Le Dial a une jauge d'énergie (Tone et Vision enregistrent, ils n'ont pas d'énergie). */
	public boolean hasEnergy() {
		return recharge != Recharge.NONE;
	}

	public static DialType byId(String id) {
		for (DialType t : values()) {
			if (t.id.equals(id)) {
				return t;
			}
		}
		return null;
	}

	public static DialType byOrdinal(int i) {
		DialType[] v = values();
		return i >= 0 && i < v.length ? v[i] : null;
	}
}
