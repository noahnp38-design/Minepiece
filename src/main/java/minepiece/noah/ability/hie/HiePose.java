package minepiece.noah.ability.hie;

import minepiece.noah.data.ModAttachments;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * Pose du joueur pendant une technique du Hie Hie no Mi, synchronisée à tous les clients (attachement HIE_POSE : temps de
 * jeu du début * 8 + pose). Chaque client calcule l'avancement de l'animation (client/hie/HieAnim) avec les durées de
 * {@link HieTimes}.
 */
public final class HiePose {
	public static final int NONE = 0;
	/** W : bras droit levé (les lances se forment), puis lancers successifs vers la visée. */
	public static final int PARTISAN = 1;
	/** X : fente en avant, main droite tendue. */
	public static final int TIME_LUNGE = 2;
	/** X : main posée sur la cible pendant que la glace la recouvre. */
	public static final int TIME_GRAB = 3;
	/** X raté : la main frappe le sol devant soi. */
	public static final int TIME_MISS = 4;
	/** V : accroupi, main droite posée au sol (préparation de l'Ice Age), puis relevé. */
	public static final int AGE = 5;

	private HiePose() {}

	public static void set(ServerPlayer player, int pose) {
		player.setAttached(ModAttachments.HIE_POSE, player.level().getGameTime() * 8L + pose);
	}

	/** Efface la pose seulement si c'est encore celle-ci (une autre technique a pu la remplacer). */
	public static void clear(ServerPlayer player, int pose) {
		if (pose(player) == pose) {
			player.removeAttached(ModAttachments.HIE_POSE);
		}
	}

	public static void clear(ServerPlayer player) {
		player.removeAttached(ModAttachments.HIE_POSE);
	}

	public static int pose(Entity player) {
		Long v = player.getAttached(ModAttachments.HIE_POSE);
		return v == null ? NONE : (int) (v & 7L);
	}

	/** Ticks écoulés depuis le début de la pose (avec la fraction de tick côté client), -1 sans pose. */
	public static float elapsed(Entity player, float partial) {
		Long v = player.getAttached(ModAttachments.HIE_POSE);
		return v == null ? -1.0F : (float) (player.level().getGameTime() - (v >> 3)) + partial;
	}
}
