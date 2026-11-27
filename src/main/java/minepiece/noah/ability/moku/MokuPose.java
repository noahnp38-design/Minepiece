package minepiece.noah.ability.moku;

import minepiece.noah.data.ModAttachments;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * Pose du joueur pour les animations du Moku Moku no Mi, synchronisée à tous les clients (attachement MOKU_POSE :
 * temps de jeu du début * 8 + pose). Chaque client calcule l'avancement de l'animation à partir du temps de jeu ;
 * les durées ci-dessous sont partagées par le serveur (techniques) et le client (animations).
 */
public final class MokuPose {
	public static final int NONE = 0;
	/** White Blow : le bras recule (fumée qui s'enroule), puis se tend et s'étire en fumée. */
	public static final int BLOW = 1;
	/** White Launcher : le corps se penche dans la direction du vol, bras en arrière, jambes en fumée. */
	public static final int LAUNCH = 2;
	/** White Snake : les bras tourbillonnent (fumée qui s'enroule autour), puis se tendent et guident les serpents. */
	public static final int SNAKE = 3;
	/** White Out : bras croisés, le corps aspire la fumée (charge). */
	public static final int OUT_CHARGE = 4;
	/** White Out : bras grands ouverts, la fumée jaillit du corps. */
	public static final int OUT_RELEASE = 5;
	/** White Out : bras levés au ciel, la fumée soulève tout. */
	public static final int OUT_LIFT = 6;

	/** White Blow : ticks d'élan avant que le bras parte. */
	public static final int BLOW_WIND = 3;
	/** White Launcher : ticks d'appel avant la propulsion. */
	public static final int LAUNCH_CROUCH = 2;
	/** White Snake : ticks de tourbillon avant le départ des serpents. */
	public static final int SNAKE_WIND = 6;
	/** White Out : durée de la charge. */
	public static final int OUT_CHARGE_TICKS = 14;

	private MokuPose() {}

	public static void set(ServerPlayer player, int pose) {
		player.setAttached(ModAttachments.MOKU_POSE, player.level().getGameTime() * 8L + pose);
	}

	public static void clear(ServerPlayer player) {
		player.removeAttached(ModAttachments.MOKU_POSE);
	}

	/** Efface la pose seulement si c'est encore celle-ci (une autre technique a pu la remplacer). */
	public static void clear(ServerPlayer player, int pose) {
		if (pose(player) == pose) {
			clear(player);
		}
	}

	public static int pose(Player player) {
		Long v = player.getAttached(ModAttachments.MOKU_POSE);
		return v == null ? NONE : (int) (v & 7L);
	}

	/** Ticks écoulés depuis le début de la pose (avec la fraction de tick côté client). */
	public static float elapsed(Player player, float partial) {
		Long v = player.getAttached(ModAttachments.MOKU_POSE);
		return v == null ? -1.0F : (float) (player.level().getGameTime() - (v >> 3)) + partial;
	}
}
