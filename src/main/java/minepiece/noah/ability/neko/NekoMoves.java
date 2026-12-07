package minepiece.noah.ability.neko;

/**
 * Techniques du Neko Neko no Mi, modèle Léopard (Rob Lucci), partagées par le serveur (NekoAttacks : instants des coups) et
 * les clients (NekoView : animation jouée depuis l'état synchronisé). Durées = longueurs des animations des modèles
 * Blockbench (générées par tools/neko/NekoAttackAnims.java) ; instants des coups calés sur ces animations.
 */
public final class NekoMoves {
	public static final int NONE = 0;
	/** W Tobu Shigan « Bachi » : balle d'air tirée d'une pichenette du doigt (toutes les formes). */
	public static final int BACHI = 1;
	/** X Rankyaku « Gaichō » : grande lame d'air en forme d'oiseau (hybride, léopard). */
	public static final int GAICHO = 2;
	/** C Shigan « Madara » : rafale de coups de doigt (hybride) ; bond et lacérations (léopard). */
	public static final int MADARA = 3;
	/**
	 * V Sai Dai Rin : Rokuōgan (hybride, léopard ; cinématique) : la queue enserre la cible et la soulève, les deux poings
	 * (les deux pattes avant du léopard cabré) libèrent l'onde.
	 */
	public static final int ROKUOGAN = 4;

	/** Bachi : instant du tir (ticks) selon la forme. */
	public static final int BACHI_FIRE_HUMAN = 1, BACHI_FIRE_HYBRID = 4, BACHI_FIRE_LEOPARD = 3;
	/** Gaichō : instant où la lame part (0,45 s). */
	public static final int GAICHO_FIRE = 9;
	/** Madara hybride : coups de doigt aux ticks 5, 7, ..., 23 (10 coups, main droite aux rangs pairs). */
	public static final int MADARA_FIRST_JAB = 5, MADARA_JABS = 10;
	/** Madara léopard : bond au tick 3, puis 7 coups de griffes / crocs aux ticks 10, 12, ..., 22. */
	public static final int MADARA_LEAP = 3, MADARA_FIRST_MAUL = 10, MADARA_MAULS = 7;
	// Rokuōgan : instants dans NekoRokuogan et NekoRokuoganLeopard (mêmes instants ; générés avec leurs cinématiques par
	// tools/blender/make_neko_rokuogan.py et make_neko_rokuogan_leopard.py)

	private NekoMoves() {}

	/** Durée de la technique (ticks) dans cette forme. */
	public static int ticks(int move, int form) {
		return switch (move) {
			case BACHI -> form == NekoForms.LEOPARD ? 8 : form == NekoForms.HYBRID ? 10 : 6;
			case GAICHO -> 18;
			case MADARA -> 26;
			case ROKUOGAN -> NekoRokuogan.TICKS;
			default -> 0;
		};
	}

	/** Nom de l'animation Blockbench de la technique (null en forme humaine : bras du joueur, pas de modèle). */
	public static String anim(int move, int form) {
		if (form == NekoForms.LEOPARD) {
			return switch (move) {
				case BACHI -> "swipe";
				case GAICHO -> "gaicho";
				case MADARA -> "madara";
				case ROKUOGAN -> "rokuogan";
				default -> null;
			};
		}
		if (form == NekoForms.HYBRID) {
			return switch (move) {
				case BACHI -> "bachi";
				case GAICHO -> "gaicho";
				case MADARA -> "madara";
				case ROKUOGAN -> "rokuogan";
				default -> null;
			};
		}
		return null;
	}
}
