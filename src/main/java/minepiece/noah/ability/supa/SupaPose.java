package minepiece.noah.ability.supa;

import minepiece.noah.data.ModAttachments;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * Pose du joueur pendant une technique du Supa Supa no Mi, synchronisée à tous les clients (attachement SUPA_POSE :
 * (temps de jeu du début << 12) | (durée << 4) | pose). Chaque client calcule l'animation et les bras-lames
 * (client/supa/SupaAnim, SupaLayer) avec les durées de {@link SupaTimes}.
 */
public final class SupaPose {
	public static final int NONE = 0;
	/** W : garde immobile (jambes écartées, bras croisés à l'horizontale), corps d'acier. */
	public static final int SPIDER = 1;
	/** X : élan, mains ramenées aux hanches. */
	public static final int DAISY_WIND = 2;
	/** X : ruée, bras tendus poignets joints, lames sur les mains et les doigts. */
	public static final int DAISY_LUNGE = 3;
	/** X : les bras s'ouvrent, les coupes partent en éventail. */
	public static final int DAISY_RELEASE = 4;
	/** C : bras croisés sur la poitrine, doigts-lames. */
	public static final int SPAR_CROSS = 5;
	/** C : taille en X vers le bas. */
	public static final int SPAR_SLASH = 6;
	/** V : scies tournantes sur les avant-bras, rafale de coups de poing. */
	public static final int SPIRAL = 7;

	private SupaPose() {}

	public static void set(ServerPlayer player, int pose, int duration) {
		long d = Math.max(0, Math.min(255, duration));
		player.setAttached(ModAttachments.SUPA_POSE, player.level().getGameTime() << 12 | d << 4 | pose);
	}

	/** Efface la pose seulement si c'est encore celle-ci (une autre technique a pu la remplacer). */
	public static void clear(ServerPlayer player, int pose) {
		if (pose(player) == pose) {
			player.removeAttached(ModAttachments.SUPA_POSE);
		}
	}

	public static void clear(ServerPlayer player) {
		player.removeAttached(ModAttachments.SUPA_POSE);
	}

	public static int pose(Entity player) {
		Long v = player.getAttached(ModAttachments.SUPA_POSE);
		return v == null ? NONE : (int) (v & 15L);
	}

	/** Durée annoncée de la pose (ticks). */
	public static int duration(Entity player) {
		Long v = player.getAttached(ModAttachments.SUPA_POSE);
		return v == null ? 0 : (int) (v >> 4 & 255L);
	}

	/** Ticks écoulés depuis le début de la pose (avec la fraction de tick côté client), -1 sans pose. */
	public static float elapsed(Entity player, float partial) {
		Long v = player.getAttached(ModAttachments.SUPA_POSE);
		return v == null ? -1.0F : (float) (player.level().getGameTime() - (v >> 12)) + partial;
	}
}
