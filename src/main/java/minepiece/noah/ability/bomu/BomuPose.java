package minepiece.noah.ability.bomu;

import minepiece.noah.data.ModAttachments;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * Pose du joueur pendant une technique du Bomu Bomu no Mi, synchronisée à tous les clients (attachement BOMU_POSE :
 * (temps de jeu du début << 12) | (durée << 4) | pose). Chaque client calcule l'avancement de l'animation
 * (client/bomu/BomuAnim) et des effets autour du corps (client/bomu/BomuFx, BomuLayer) avec les durées de {@link BomuTimes}.
 */
public final class BomuPose {
	public static final int NONE = 0;
	/** W : la main droite monte au nez, puis pichenette vers la visée. */
	public static final int NOSE = 1;
	/** X : grande inspiration (buste cambré, bras en arrière), puis souffle penché en avant. */
	public static final int BREATH = 2;
	/** C : appel accroupi, puis course penchée. */
	public static final int KICK_DASH = 3;
	/** C : coup de pied haut de la jambe droite qui explose. */
	public static final int KICK_STRIKE = 4;
	/** V : bras écartés, tête renversée, le corps se charge (durée = la charge). */
	public static final int KIBAKU_CHARGE = 5;
	/** V : explosion du corps, bras grands ouverts. */
	public static final int KIBAKU_BLAST = 6;

	private BomuPose() {}

	public static void set(ServerPlayer player, int pose, int duration) {
		long d = Math.max(0, Math.min(255, duration));
		player.setAttached(ModAttachments.BOMU_POSE, player.level().getGameTime() << 12 | d << 4 | pose);
	}

	/** Efface la pose seulement si c'est encore celle-ci (une autre technique a pu la remplacer). */
	public static void clear(ServerPlayer player, int pose) {
		if (pose(player) == pose) {
			player.removeAttached(ModAttachments.BOMU_POSE);
		}
	}

	public static void clear(ServerPlayer player) {
		player.removeAttached(ModAttachments.BOMU_POSE);
	}

	public static int pose(Entity player) {
		Long v = player.getAttached(ModAttachments.BOMU_POSE);
		return v == null ? NONE : (int) (v & 15L);
	}

	/** Durée annoncée de la pose (ticks). */
	public static int duration(Entity player) {
		Long v = player.getAttached(ModAttachments.BOMU_POSE);
		return v == null ? 0 : (int) (v >> 4 & 255L);
	}

	/** Ticks écoulés depuis le début de la pose (avec la fraction de tick côté client), -1 sans pose. */
	public static float elapsed(Entity player, float partial) {
		Long v = player.getAttached(ModAttachments.BOMU_POSE);
		return v == null ? -1.0F : (float) (player.level().getGameTime() - (v >> 12)) + partial;
	}
}
