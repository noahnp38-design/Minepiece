package minepiece.noah.ability.mochi;

import minepiece.noah.data.ModAttachments;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * Pose du joueur pendant une technique du Mochi Mochi no Mi, synchronisée à tous les clients (attachement MOCHI_POSE :
 * temps de jeu du début * 8 + pose). Chaque client calcule l'avancement de l'animation (client/mochi/MochiAnim) avec les
 * durées partagées de {@link MochiTimes}.
 */
public final class MochiPose {
	public static final int NONE = 0;
	/** Z : élan (bras ramené, buste tourné), coup (bras tendu vers la visée), retour. */
	public static final int PUNCH = 1;
	/** X : le bras se tend vers le sol devant soi, le buste se penche. */
	public static final int RIVER = 2;
	/** C : bras levé qui tourne (préparation), tendu vers la masse (saisie, rotation : le corps suit), levé, abattu. */
	public static final int BUZZ = 3;
	/** V : bras croisés (anneaux), coups alternés des deux poings (rafale), bras droit tendu (coup final). */
	public static final int FUSILLADE = 4;

	private MochiPose() {}

	public static void set(ServerPlayer player, int pose) {
		player.setAttached(ModAttachments.MOCHI_POSE, player.level().getGameTime() * 8L + pose);
	}

	/** Efface la pose seulement si c'est encore celle-ci (une autre technique a pu la remplacer). */
	public static void clear(ServerPlayer player, int pose) {
		if (pose(player) == pose) {
			player.removeAttached(ModAttachments.MOCHI_POSE);
		}
	}

	public static void clear(ServerPlayer player) {
		player.removeAttached(ModAttachments.MOCHI_POSE);
	}

	public static int pose(Entity player) {
		Long v = player.getAttached(ModAttachments.MOCHI_POSE);
		return v == null ? NONE : (int) (v & 7L);
	}

	/** Ticks écoulés depuis le début de la pose (avec la fraction de tick côté client), -1 sans pose. */
	public static float elapsed(Entity player, float partial) {
		Long v = player.getAttached(ModAttachments.MOCHI_POSE);
		return v == null ? -1.0F : (float) (player.level().getGameTime() - (v >> 3)) + partial;
	}
}
