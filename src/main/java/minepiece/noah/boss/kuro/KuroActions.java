package minepiece.noah.boss.kuro;

/**
 * Actions du Capitaine Kuro et leur minutage (ticks), partagés par le serveur (IA, moment exact des dégâts) et le
 * client (animations). Une action est synchronisée sous la forme (numéro << 5) | type.
 */
public final class KuroActions {
	public static final int NONE = 0;
	public static final int CLAW_RIGHT = 1;   // Coup de griffes (bras droit)
	public static final int CLAW_LEFT = 2;    // Coup de griffes (bras gauche)
	public static final int DOUBLE = 3;       // Double entaille (2 balayages + croix)
	public static final int NUKI_ASHI = 4;    // Déplacement éclair + coup
	public static final int SHAKUSHI = 5;     // Attaque de zone à vitesse extrême
	public static final int AMBUSH = 6;       // Embuscade du Chat Noir
	public static final int INTRO = 7;        // Apparition : ajuste ses lunettes, se met en garde
	public static final int PHASE = 8;        // Passage en phase 2
	public static final int GLASSES = 9;      // Ajuste ses lunettes (au repos)
	public static final int DODGE = 10;       // Esquive latérale

	// ---- moments clés
	public static final int CLAW_HIT = 8;
	public static final int CLAW_LENGTH = 16;
	public static final int DOUBLE_HIT1 = 7;
	public static final int DOUBLE_HIT2 = 13;
	public static final int DOUBLE_CROSS = 21;
	public static final int DOUBLE_LENGTH = 30;
	public static final int NUKI_DASH = 7;
	public static final int NUKI_HIT = 11;
	public static final int NUKI_LENGTH = 18;
	public static final int SHAKUSHI_TELL = 24;
	/** Intervalle entre deux coups du Shakushi (phase 1 / phase 2). */
	public static final int SHAKUSHI_STEP = 5;
	public static final int SHAKUSHI_STEP_PHASE2 = 4;
	public static final int SHAKUSHI_RECOVER = 18;
	public static final int AMBUSH_CIRCLE = 40;
	public static final int AMBUSH_RAISE = 48;
	public static final int AMBUSH_HIT = 52;
	public static final int AMBUSH_LENGTH = 72;
	public static final int INTRO_LENGTH = 56;
	public static final int PHASE_LENGTH = 64;
	public static final int GLASSES_LENGTH = 34;
	public static final int DODGE_LENGTH = 8;
	public static final int DEATH_LENGTH = 60;

	private KuroActions() {}

	/** Durée totale d'une action (le Shakushi dépend du nombre de coups, donc de la phase). */
	public static int length(int type, boolean phase2, int shakushiStrikes) {
		return switch (type) {
			case CLAW_RIGHT, CLAW_LEFT -> CLAW_LENGTH;
			case DOUBLE -> DOUBLE_LENGTH;
			case NUKI_ASHI -> NUKI_LENGTH;
			case SHAKUSHI -> SHAKUSHI_TELL + shakushiStrikes * (phase2 ? SHAKUSHI_STEP_PHASE2 : SHAKUSHI_STEP) + SHAKUSHI_RECOVER;
			case AMBUSH -> AMBUSH_LENGTH;
			case INTRO -> INTRO_LENGTH;
			case PHASE -> PHASE_LENGTH;
			case GLASSES -> GLASSES_LENGTH;
			case DODGE -> DODGE_LENGTH;
			default -> 0;
		};
	}
}
