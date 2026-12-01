package minepiece.noah.ability.yami;

import minepiece.noah.data.ModAttachments;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * Pose du joueur pour les animations du Yami Yami no Mi, synchronisée à tous les clients (attachement YAMI_POSE :
 * temps de jeu du début * 16 + pose). Chaque client calcule l'avancement de l'animation à partir du temps de jeu ;
 * les durées ci-dessous sont partagées par le serveur (techniques) et le client (animations, client/yami/YamiAnim).
 */
public final class YamiPose {
	public static final int NONE = 0;
	/** Kurouzu : la main gauche se tend, paume vers la cible ; le tourbillon tourne dans la main (aspiration, maintien). */
	public static final int KUROUZU = 1;
	/** Kurouzu : la main gauche tient toujours la cible ; le bras droit recule puis frappe (coup de poing). */
	public static final int KUROUZU_PUNCH = 2;
	/** Kurouzu : la cible est collée au tourbillon ; les ténèbres recouvrent le bras droit, du poing à l'épaule. */
	public static final int KUROUZU_HOLD = 3;
	/** Black Hole (maintenu) : le joueur se penche, fléchit les jambes et pose la main droite à plat au sol ; il y reste. */
	public static final int BLACK_HOLE = 4;
	/** Tornade des Ténèbres : jambes écartées, torse redressé, bras qui se lèvent puis poussent vers le vortex. */
	public static final int TORNADO = 5;
	/** Black Hole terminé : la main quitte le sol, le joueur se redresse (BLACK_HOLE_RISE ticks), puis plus rien. */
	public static final int BLACK_HOLE_END = 6;
	/** Soleil Noir (V maintenu) : jambes écartées, bras droit levé, paume vers le ciel, la sphère au-dessus de la main. */
	public static final int BLACK_SUN = 7;
	/** Soleil Noir : le bras droit projette la sphère vers l'avant, le buste bascule, puis retour à la posture normale. */
	public static final int BLACK_SUN_THROW = 8;

	/** Kurouzu : ticks d'élan (le bras gauche se tend, le tourbillon s'ouvre) avant l'aspiration. */
	public static final int KUROUZU_WIND = 6;
	/** Kurouzu : le bras droit recule pendant ces ticks, le coup part juste après. */
	public static final int PUNCH_WIND = 5;
	/** Kurouzu : ticks entre le départ du coup et l'impact. */
	public static final int PUNCH_HIT = 2;
	/** Kurouzu : durée (ticks) pendant laquelle les ténèbres montent du poing à l'épaule (pose KUROUZU_HOLD). */
	public static final int DARK_GROW = 8;
	/** Black Hole : ticks d'élan (le joueur s'accroupit, la main descend) avant que la paume touche le sol. */
	public static final int BLACK_HOLE_WIND = 6;
	/** Black Hole : durée du relèvement après le retrait des ténèbres (ticks). */
	public static final int BLACK_HOLE_RISE = 8;
	/** Tornade : durée de la levée des bras (ticks) ; ensuite les bras poussent vers le vortex. */
	public static final int TORNADO_RAISE = 18;
	/** Tornade : le corps entier se change en ténèbres (effet Logia) en ce nombre de ticks. */
	public static final int TORNADO_LOGIA = 10;
	/** Soleil Noir : le bras droit se lève en ce nombre de ticks. */
	public static final int SUN_RAISE = 10;
	/** Soleil Noir : durée du lancer (ticks) ; la sphère part à SUN_RELEASE. */
	public static final int SUN_THROW = 16;
	public static final int SUN_RELEASE = 4;

	private YamiPose() {}

	public static void set(ServerPlayer player, int pose) {
		player.setAttached(ModAttachments.YAMI_POSE, player.level().getGameTime() * 16L + pose);
	}

	public static void clear(ServerPlayer player) {
		player.removeAttached(ModAttachments.YAMI_POSE);
	}

	/** Efface la pose seulement si c'est encore celle-ci (une autre technique a pu la remplacer). */
	public static void clear(ServerPlayer player, int pose) {
		if (pose(player) == pose) {
			clear(player);
		}
	}

	/** Pose contenue dans la valeur synchronisée (4 bits : 16 poses possibles). */
	public static int poseOf(long v) {
		return (int) (v & 15L);
	}

	/** Temps de jeu du début de la pose contenu dans la valeur synchronisée. */
	public static long startOf(long v) {
		return v >> 4;
	}

	public static int pose(Player player) {
		Long v = player.getAttached(ModAttachments.YAMI_POSE);
		return v == null ? NONE : poseOf(v);
	}

	/** Ticks écoulés depuis le début de la pose (avec la fraction de tick côté client). */
	public static float elapsed(Player player, float partial) {
		Long v = player.getAttached(ModAttachments.YAMI_POSE);
		return v == null ? -1.0F : (float) (player.level().getGameTime() - startOf(v)) + partial;
	}
}
