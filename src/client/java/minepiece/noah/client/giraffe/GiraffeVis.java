package minepiece.noah.client.giraffe;

import minepiece.noah.ability.giraffe.GiraffeAnim;
import minepiece.noah.ability.giraffe.GiraffeState;

/**
 * Mélange visuel des formes du Ushi Ushi no Mi à un instant (côté client), calculé depuis l'état synchronisé : mêmes instants
 * que le serveur (le « pouf » de transformation tombe au moment où la silhouette change).
 *  - Humain -> hybride : la tête du joueur rapetisse, le cou jaillit du col avec un rebond, la tête de girafe pousse, les
 *    membres gonflent et se couvrent de taches ;
 *  - hybride -> girafe : le corps se met à quatre pattes, « pouf », la girafe apparaît petite et grandit avec un rebond ;
 *  - retour humain : la girafe (ou l'hybride) rapetisse, « pouf », le joueur réapparaît.
 *
 * @param growH       taille des accessoires de l'hybride (cou, tête de girafe, coques des membres), 0 = absents
 * @param growG       taille de la girafe complète, 0 = absente
 * @param showPlayer  le corps du joueur est dessiné (faux pendant la girafe complète)
 * @param playerHead  taille de la tête du joueur (0 = cachée, remplacée par la tête de girafe)
 * @param k4          hybride à quatre pattes (0..1)
 * @param kh          mains au sol pendant une technique (Amane Dachi : en équilibre sur une main ; Kirin Hōdai : à quatre
 *                    pattes), 0..1 : l'objet tenu disparaît
 * @param anim        attaque en cours (GiraffeAnim.ANIM_*), animTime son temps (ticks) ou -1
 */
public record GiraffeVis(float growH, float growG, boolean showPlayer, float playerHead, float k4, float kh, int anim, float animTime) {
	public static final GiraffeVis NONE = new GiraffeVis(0, 0, true, 1, 0, 0, 0, -1);

	public boolean active() {
		return growH > 0.001F || growG > 0.001F || playerHead < 0.999F;
	}

	private static float sm(float a, float b, float x) {
		float t = Math.max(0.0F, Math.min(1.0F, (x - a) / (b - a)));
		return t * t * (3.0F - 2.0F * t);
	}

	/** Sortie élastique : dépasse un peu puis se stabilise (le cou « jaillit »). */
	public static float elastic(float x) {
		if (x <= 0.0F) {
			return 0.0F;
		}
		if (x >= 1.0F) {
			return 1.0F;
		}
		return (float) (Math.pow(2.0, -9.0 * x) * Math.sin((x * 9.0 - 0.75) * (2.0 * Math.PI / 3.0)) + 1.0);
	}

	/** Mains au sol (poses des tables Blender) : Kirin Hōdai à quatre pattes, Amane Dachi en équilibre sur la main droite. */
	private static float hands(int anim, float t) {
		if (anim == GiraffeAnim.ANIM_BIGAN) {
			return sm(3, 6, t) * (1.0F - sm(GiraffeAnim.BIGAN_TICKS - 6, GiraffeAnim.BIGAN_TICKS - 3, t));
		}
		if (anim == GiraffeAnim.ANIM_AMANE) {
			return sm(3, 6, t) * (1.0F - sm(GiraffeAnim.AMANE_SPIN_END + 4, GiraffeAnim.AMANE_TICKS - 4, t));
		}
		return 0.0F;
	}

	public static GiraffeVis of(GiraffeState s, float now) {
		float animTime = GiraffeAnim.animTime(s, now);
		int anim = animTime < 0.0F ? GiraffeAnim.ANIM_NONE : s.anim();
		float k4 = s.form() == GiraffeAnim.HYBRID || s.prev() == GiraffeAnim.HYBRID ? GiraffeAnim.allFours(s, now) : 0.0F;
		float kh = s.form() == GiraffeAnim.HYBRID ? hands(anim, animTime) : 0.0F;
		if (!GiraffeAnim.transitioning(s, now)) {
			return switch (s.form()) {
				case GiraffeAnim.HYBRID -> new GiraffeVis(1, 0, true, 0, k4, kh, anim, animTime);
				case GiraffeAnim.GIRAFFE -> new GiraffeVis(0, 1, false, 0, 0, 0, anim, animTime);
				default -> new GiraffeVis(0, 0, true, 1, 0, 0, anim, animTime);
			};
		}
		float p = GiraffeAnim.rawTransition(s, now);
		int from = s.prev(), to = s.form();
		if (from == GiraffeAnim.HUMAN && to == GiraffeAnim.HYBRID) {
			float g = elastic(sm(0.30F, 0.85F, p));
			return new GiraffeVis(g, 0, true, 1.0F - sm(0.22F, 0.48F, p), 0, 0, anim, animTime);
		}
		if (from == GiraffeAnim.HYBRID && to == GiraffeAnim.HUMAN) {
			return new GiraffeVis(1.0F - sm(0.08F, 0.45F, p), 0, true, sm(0.38F, 0.62F, p), 0, 0, anim, animTime);
		}
		if (from == GiraffeAnim.HYBRID && to == GiraffeAnim.GIRAFFE) {
			if (p < 0.40F) {
				return new GiraffeVis(1.0F - 0.35F * sm(0.18F, 0.40F, p), 0, true, 0, k4, 0, anim, animTime);
			}
			return new GiraffeVis(0, 0.5F + 0.5F * elastic(sm(0.40F, 0.92F, p)), false, 0, 0, 0, anim, animTime);
		}
		if (from == GiraffeAnim.GIRAFFE) {
			if (p < 0.45F) {
				return new GiraffeVis(0, 1.0F - 0.45F * sm(0.04F, 0.45F, p), false, 0, 0, 0, anim, animTime);
			}
			boolean hybrid = to == GiraffeAnim.HYBRID;
			return new GiraffeVis(hybrid ? elastic(sm(0.45F, 0.9F, p)) : 0, 0, true, hybrid ? 0 : sm(0.45F, 0.7F, p), k4, 0, anim, animTime);
		}
		// humain -> girafe (jamais par le cycle normal) : comme hybride -> girafe sans l'hybride
		if (p < 0.40F) {
			return new GiraffeVis(0, 0, true, 1, 0, 0, anim, animTime);
		}
		return new GiraffeVis(0, 0.5F + 0.5F * elastic(sm(0.40F, 0.92F, p)), false, 0, 0, 0, anim, animTime);
	}
}
