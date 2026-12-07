package minepiece.noah.ability.phoenix;

/**
 * Constantes et fonctions PARTAGÉES par le serveur (durées, physique de vol de référence) et le client (rendu, animations,
 * contrôleur de vol). Tout se calcule à partir du temps de jeu : rien d'autre à synchroniser que PhoenixState.
 */
public final class PhoenixAnim {
	public static final int HUMAN = 0;
	public static final int HYBRID = 1;
	public static final int PHOENIX = 2;

	/**
	 * Taille d'affichage du phénix complet (1 = 1 pixel du modèle Blockbench par 1/16 de bloc) : envergure ~13 blocs, ~4
	 * blocs de haut posé (un grand oiseau mythique, pas un paon). La hitbox reste celle du joueur.
	 */
	public static final float FULL_SCALE = 1.5F;
	/** Rapport à la taille d'origine (0,85) : les décalages réglés pour l'ancien oiseau (effets, départ des attaques) le suivent. */
	public static final float FULL_GROWTH = FULL_SCALE / 0.85F;

	// ---- techniques (animations additives, le vol continue)
	public static final int ANIM_NONE = 0;
	public static final int ANIM_BLUE_BIRD = 1;
	public static final int ANIM_HOOIN_GROUND = 2;
	/** Hoo-in : chute en météore bleu (animation hoo_in_air en boucle) jusqu'à l'impact. */
	public static final int ANIM_HOOIN_AIR = 3;
	public static final int ANIM_STORM = 4;
	/** Hoo-in lancé du sol : bond (animation takeoff) avant la chute en météore. */
	public static final int ANIM_HOOIN_LEAP = 5;
	/** Ongle (griffe de grue) : ruée en vol, une serre tendue, puis lacération (animation ongle). */
	public static final int ANIM_ONGLE = 6;
	/** Ultime (touche V) : combo en cinématique (PhoenixUlt), en forme hybride ou en phénix complet. */
	public static final int ANIM_ULT_HYBRID = 7;
	public static final int ANIM_ULT_FULL = 8;

	// ---- modes de vol (choisis par le contrôleur du client, validés par le serveur)
	public static final int FLY_NONE = 0;
	public static final int FLY_HOVER = 1;     // sur place
	public static final int FLY_CRUISE = 2;    // vol normal (battements)
	public static final int FLY_FAST = 3;      // rapide, profilé
	public static final int FLY_GLIDE = 4;     // plané
	public static final int FLY_DIVE = 5;      // piqué
	public static final int FLY_BRAKE = 6;     // freinage
	public static final int FLY_CLIMB = 7;     // montée

	// ---- zones touchées (régénération)
	public static final int ZONE_HEAD = 0;
	public static final int ZONE_TORSO = 1;
	public static final int ZONE_LEFT = 2;
	public static final int ZONE_RIGHT = 3;
	public static final int ZONE_LEGS = 4;

	// ---- durées des techniques (ticks) : identiques aux animations des .bbmodel
	// Blue Bird : l'aile se tend et pointe la cible, la boule de feu se forme au bout (charge), puis part
	public static final int BLUE_BIRD_RELEASE = 14;    // la boule de feu part à 0,7 s
	public static final int BLUE_BIRD_TICKS = 20;      // pose blue_bird_cast tenue pendant la charge, puis relâchée
	public static final int HOOIN_GROUND_TICKS = 18;   // hoo_in_ground 0,9 s
	public static final int HOOIN_GROUND_DASH = 5;     // élan
	public static final int HOOIN_GROUND_HIT = 8;      // impact
	public static final int HOOIN_AIR_MAX = 60;        // chute en météore : 3 s au plus
	public static final int HOOIN_LEAP_TICKS = 9;      // bond depuis le sol avant la chute (0,45 s)
	public static final int STORM_TICKS = 20;          // phoenix_storm_cast 1 s
	public static final int STORM_RELEASE = 12;        // les plumes partent à 0,62 s
	public static final int ONGLE_TICKS = 24;          // ongle 1,2 s (élan, serre tendue pendant la ruée, lacération)
	public static final int ONGLE_DASH_MAX = 16;       // ruée : 0,8 s au plus avant la lacération

	public static final int TAKEOFF_TICKS = 24;
	public static final int LANDING_TICKS = 14;

	private PhoenixAnim() {}

	/** Durée (ticks) d'une transformation (réglable dans config/minepiece-phoenix.json). */
	public static int transitionTicks(int from, int to) {
		PhoenixConfig c = PhoenixConfig.get();
		if (to == HUMAN) {
			return from == PHOENIX ? c.transformFullToHumanTicks : c.transformHybridToHumanTicks;
		}
		if (to == PHOENIX) {
			return c.transformFullTicks;
		}
		return from == PHOENIX ? c.transformFullToHumanTicks : c.transformHybridTicks;
	}

	/** Avancement 0..1 (linéaire) de la transition en cours ; 1 = terminée. */
	public static float transition(PhoenixState s, float now) {
		if (s.form() == s.prev()) {
			return 1.0F;
		}
		float t = (now - s.formStart()) / Math.max(1, transitionTicks(s.prev(), s.form()));
		return Math.max(0.0F, Math.min(1.0F, t));
	}

	public static boolean transitioning(PhoenixState s, float now) {
		return s.form() != s.prev() && now - s.formStart() < transitionTicks(s.prev(), s.form());
	}

	/** Durée totale (ticks) de l'animation d'une technique. */
	public static int animTicks(int anim) {
		return switch (anim) {
			case ANIM_BLUE_BIRD -> BLUE_BIRD_TICKS;
			case ANIM_HOOIN_GROUND -> HOOIN_GROUND_TICKS;
			case ANIM_HOOIN_AIR -> HOOIN_AIR_MAX;
			case ANIM_HOOIN_LEAP -> HOOIN_LEAP_TICKS + 4;
			case ANIM_STORM -> STORM_TICKS;
			case ANIM_ONGLE -> ONGLE_TICKS;
			case ANIM_ULT_HYBRID -> PhoenixUlt.HYBRID_TICKS;
			case ANIM_ULT_FULL -> PhoenixUlt.FULL_TICKS;
			default -> 0;
		};
	}

	/** Temps écoulé (ticks) dans la technique en cours, -1 si aucune. */
	public static float animTime(PhoenixState s, float now) {
		if (s.anim() == ANIM_NONE) {
			return -1.0F;
		}
		float t = now - s.animStart();
		return t < 0.0F || t > animTicks(s.anim()) ? -1.0F : t;
	}

	/** Facteur de maîtrise 0..1 à partir du niveau du joueur (système de progression existant). */
	public static float mastery(int level) {
		PhoenixConfig c = PhoenixConfig.get();
		return Math.max(0.0F, Math.min(1.0F, (level - 1) / (float) Math.max(1, c.masteryMaxLevel - 1)));
	}
}
