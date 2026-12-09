package minepiece.noah.ability.goro;

import minepiece.noah.data.ModAttachments;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * Pose du joueur pour les animations du Goro Goro no Mi, synchronisée à tous les clients (attachement GORO_POSE :
 * temps de jeu du début * 16 + pose). Chaque client calcule l'avancement de l'animation à partir du temps de jeu.
 */
public final class GoroPose {
	public static final int NONE = 0;
	/** Sango : bras droit tendu vers l'avant ; le bras devient foudre (de la main vers l'épaule) pendant la charge. */
	public static final int ARM_FORWARD = 1;
	/** El Thor : bras droit levé vers le ciel. */
	public static final int ARM_UP = 2;
	/** Raigo : les deux mains levées (charge). */
	public static final int BOTH_UP = 3;
	/** Raigo : lancer à deux mains vers l'avant. */
	public static final int THROW = 4;
	/** Défibrillateur : chute en arrière puis allongé sur le dos. */
	public static final int KO = 5;
	/** Défibrillateur : se relève. */
	public static final int GET_UP = 6;
	/** Sango, palier du dragon : bras toujours tendu, tout le corps devient foudre (depuis l'épaule du bras). */
	public static final int SANGO_BODY = 7;
	/** Fin du Sango : le bras redevient chair (après l'éclair). */
	public static final int SANGO_FADE_ARM = 8;
	/** Fin du Sango : tout le corps redevient chair (après le dragon). */
	public static final int SANGO_FADE_BODY = 9;

	/** Durées des animations (ticks), partagées avec le client. */
	public static final int KO_FALL_TICKS = 10;
	public static final int GET_UP_TICKS = 16;
	public static final int THROW_TICKS = 10;
	/** Le bras devient foudre de la main à l'épaule. */
	public static final int SANGO_ARM_TICKS = 10;
	/** La foudre gagne tout le corps (torse et tête, puis l'autre bras et les jambes). */
	public static final int SANGO_BODY_TICKS = 16;
	/** Retour à la chair. */
	public static final int SANGO_FADE_TICKS = 8;

	private static final int BITS = 4;
	private static final long MASK = (1L << BITS) - 1L;

	private GoroPose() {}

	public static void set(ServerPlayer player, int pose) {
		player.setAttached(ModAttachments.GORO_POSE, (player.level().getGameTime() << BITS) + pose);
	}

	public static void clear(ServerPlayer player) {
		player.removeAttached(ModAttachments.GORO_POSE);
	}

	/** Pose contenue dans la valeur synchronisée. */
	public static int poseOf(long v) {
		return (int) (v & MASK);
	}

	/** Temps de jeu du début de la pose contenu dans la valeur synchronisée. */
	public static long startOf(long v) {
		return v >> BITS;
	}

	public static int pose(Player player) {
		Long v = player.getAttached(ModAttachments.GORO_POSE);
		return v == null ? NONE : poseOf(v);
	}

	/** Ticks écoulés depuis le début de la pose (avec la fraction de tick côté client). */
	public static float elapsed(Player player, float partial) {
		Long v = player.getAttached(ModAttachments.GORO_POSE);
		return v == null ? -1.0F : (float) (player.level().getGameTime() - startOf(v)) + partial;
	}

	/** Pose du Sango où le bras est tendu (charge, puis tant que la foudre est reliée à la main). */
	public static boolean sangoArm(int pose) {
		return pose == ARM_FORWARD || pose == SANGO_BODY;
	}
}
