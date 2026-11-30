package minepiece.noah.ability.yami;

import minepiece.noah.data.ModAttachments;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * Pose du joueur pour les animations du Yami Yami no Mi, synchronisée à tous les clients (attachement YAMI_POSE :
 * temps de jeu du début * 8 + pose). Chaque client calcule l'avancement de l'animation à partir du temps de jeu ;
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

	/** Kurouzu : ticks d'élan (le bras gauche se tend, le tourbillon s'ouvre) avant l'aspiration. */
	public static final int KUROUZU_WIND = 6;
	/** Kurouzu : le bras droit recule pendant ces ticks, le coup part juste après. */
	public static final int PUNCH_WIND = 5;
	/** Kurouzu : ticks entre le départ du coup et l'impact. */
	public static final int PUNCH_HIT = 2;
	/** Kurouzu : durée (ticks) pendant laquelle les ténèbres montent du poing à l'épaule (pose KUROUZU_HOLD). */
	public static final int DARK_GROW = 8;

	private YamiPose() {}

	public static void set(ServerPlayer player, int pose) {
		player.setAttached(ModAttachments.YAMI_POSE, player.level().getGameTime() * 8L + pose);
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

	public static int pose(Player player) {
		Long v = player.getAttached(ModAttachments.YAMI_POSE);
		return v == null ? NONE : (int) (v & 7L);
	}

	/** Ticks écoulés depuis le début de la pose (avec la fraction de tick côté client). */
	public static float elapsed(Player player, float partial) {
		Long v = player.getAttached(ModAttachments.YAMI_POSE);
		return v == null ? -1.0F : (float) (player.level().getGameTime() - (v >> 3)) + partial;
	}
}
