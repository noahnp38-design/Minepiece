package minepiece.noah.dial;

/**
 * Équilibrage des Dials (valeurs du cahier des charges). Les durées sont en ticks (20 par seconde).
 * Les instants « marqueurs » (contact, tir...) sont ceux des animations Blender (dial_anims.py) ramenés à 20 TPS.
 */
public final class DialRules {
	private DialRules() {}

	/** Posture d'absorption : 2 s au plus. */
	public static final int ABSORB_MAX = 40;
	/** Part des dégâts physiques reçus de face absorbée en posture (jamais d'invulnérabilité). */
	public static final float ABSORB_SHARE = 0.40F;
	/** Demi-angle du « de face » de la posture (degrés). */
	public static final float ABSORB_HALF_ANGLE = 75.0F;

	// ---- Impact Dial
	public static final int IMPACT_RELEASE = 14;      // 0,7 s
	public static final int IMPACT_HIT = 6;
	public static final float IMPACT_MAX_DAMAGE = 12.0F;
	public static final float IMPACT_RANGE = 4.0F;

	// ---- Reject Dial
	public static final int REJECT_RELEASE = 24;      // 1,2 s (10 étapes dans l'animation)
	public static final int REJECT_HIT = 14;
	public static final int REJECT_RECOIL = 16;
	public static final float REJECT_MULT = 2.5F;
	public static final float REJECT_MAX_DAMAGE = 30.0F;
	public static final float REJECT_MAX_RECOIL = 8.0F;
	public static final float REJECT_RANGE = 4.0F;
	public static final int REJECT_WEAR = 3;

	// ---- Axe Dial
	public static final int AXE_RELEASE = 10;
	public static final int AXE_FIRE = 4;
	public static final float AXE_DAMAGE = 10.0F;
	public static final float AXE_RANGE = 14.0F;
	public static final float AXE_COST = 10.0F;
	/** Aiguisage sur une meule : énergie gagnée et attente avant le suivant. */
	public static final float AXE_GRIND = 10.0F;
	public static final int AXE_GRIND_DELAY = 30;

	// ---- Flame Dial
	public static final int FLAME_CHANNEL = 40;       // 2 s au plus
	public static final float FLAME_RANGE = 6.0F;
	public static final float FLAME_MAX_DAMAGE = 10.0F;  // cumulé par cible et par jet
	public static final float FLAME_PER_TICK = 0.5F;     // énergie consommée par tick
	public static final float FLAME_HIT = 1.25F;          // dégâts d'une touche (toutes les 5 ticks par cible)
	public static final float FLAME_DRAW = 5.0F;          // énergie bue à un feu (clic droit)
	public static final float FLAME_ABSORB_SHARE = 0.60F; // part des dégâts de feu bue en posture

	// ---- Flash Dial
	public static final int FLASH_RELEASE = 8;
	public static final int FLASH_AT = 3;
	public static final float FLASH_RADIUS = 6.0F;
	public static final int FLASH_BLIND = 30;            // 1,5 s
	public static final float FLASH_COST = 10.0F;

	// ---- Breath Dial
	public static final int BREATH_RELEASE = 10;
	public static final int BREATH_AT = 3;
	public static final float BREATH_COST = 5.0F;
	public static final float BREATH_RANGE = 5.0F;
	/** Vitesse de la propulsion (blocs/tick) : 4 à 5 blocs parcourus. */
	public static final double BREATH_PROPEL = 1.05;

	// ---- Jet Dial
	public static final int JET_DASH = 8;
	public static final double JET_SPEED = 1.42;         // 8 ticks : 11 blocs environ
	public static final int JET_CHARGE_TIME = 12 * 20;

	// ---- Milky Dial
	public static final int MILKY_RELEASE = 14;
	public static final int MILKY_LENGTH = 12;
	public static final int MILKY_LIFE = 10 * 20;
	public static final int MILKY_DISSIPATE = 40;        // les 2 dernières secondes, le nuage se défait
	/** Hauteur à partir de laquelle on est « dans le ciel » (les nuages porteurs de Skypiea commencent à Y=95). */
	public static final int MILKY_SKY_Y = 95;
	public static final int MILKY_REGEN = 30 * 20;       // un nuage par 30 s en altitude

	// ---- Heat Dial
	public static final int HEAT_RELEASE = 12;
	public static final int HEAT_AT = 8;
	public static final float HEAT_COOK = 10.0F;
	public static final float HEAT_FURNACE = 5.0F;
	public static final int HEAT_FURNACE_TICKS = 200;
	public static final float HEAT_AURA = 6.0F;
	public static final int HEAT_AURA_TICKS = 200;

	// ---- Lamp Dial (énergie = secondes de lumière à pleine puissance x 2)
	public static final int LAMP_LOW_LIGHT = 10, LAMP_MAX_LIGHT = 15;

	// ---- Tone Dial
	public static final int TONE_MAX_TICKS = 10 * 20;
	public static final int TONE_MAX_NOTES = 64;
	public static final float TONE_HEAR = 8.0F;

	// ---- Vision Dial
	public static final int VISION_RELEASE = 12;
	public static final int VISION_AT = 6;

	/** Bonus de recharge des Skypiéens sur les Dials non offensifs. */
	public static final float SKYPIEAN_BONUS = 1.10F;
}
