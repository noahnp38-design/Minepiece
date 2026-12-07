package minepiece.noah.ability.neko;

/**
 * Formes du Neko Neko no Mi, modèle Léopard, et durées des métamorphoses : partagées par le serveur (statistiques appliquées
 * à la fin) et les clients (animations « transformation », « transformation_retour » et « vers_leopard » des modèles
 * Blockbench assets/minepiece/neko/neko_hybrid.bbmodel et neko_leopard.bbmodel, mêmes longueurs).
 */
public final class NekoForms {
	public static final int HUMAN = 0;
	public static final int HYBRID = 1;
	public static final int LEOPARD = 2;

	/**
	 * Forme léopard (quadrupède) disponible ? Vrai depuis son modèle Blockbench (neko_leopard.bbmodel) : la touche B fait
	 * humain -> hybride -> léopard -> humain (faux : humain <-> hybride seulement).
	 */
	public static final boolean LEOPARD_READY = true;

	/** Humain -> hybride : animation « transformation » (1,5 s = 30 ticks). */
	public static final int TO_HYBRID_TICKS = 30;
	/**
	 * Vers le léopard (1,7 s) : l'hybride se met à quatre pattes en rapetissant (« vers_leopard », 16 ticks), puis le modèle
	 * du léopard prend le relais dans une bouffée de fumée (« transformation » du léopard, 18 ticks).
	 */
	public static final int TO_LEOPARD_TICKS = 34;
	/** Instant (ticks après le début) où le modèle de l'hybride cède la place à celui du léopard. */
	public static final int LEOPARD_SWAP_TICKS = 16;
	/** Léopard -> hybride : le léopard se redresse, puis l'hybride se déploie. */
	public static final int LEOPARD_TO_HYBRID_TICKS = 30;
	/** Retour humain : animation « transformation_retour » (0,7 s = 14 ticks) de la forme quittée, qui se ramasse et rapetisse. */
	public static final int TO_HUMAN_TICKS = 14;

	private NekoForms() {}

	public static int transitionTicks(int from, int to) {
		if (to == HUMAN) {
			return from == HUMAN ? 0 : TO_HUMAN_TICKS;
		}
		if (to == LEOPARD) {
			return TO_LEOPARD_TICKS;
		}
		return from == LEOPARD ? LEOPARD_TO_HYBRID_TICKS : TO_HYBRID_TICKS;
	}

	/** Avancement 0..1 de la métamorphose (1 = terminée). */
	public static float progress(NekoState s, float now) {
		int len = transitionTicks(s.prev(), s.form());
		if (len <= 0) {
			return 1.0F;
		}
		return Math.max(0.0F, Math.min(1.0F, (now - s.formStart()) / len));
	}

	public static boolean transforming(NekoState s, float now) {
		return s.form() != s.prev() && progress(s, now) < 1.0F;
	}
}
