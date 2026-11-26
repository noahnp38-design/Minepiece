package minepiece.noah.ability.mera;

import minepiece.noah.data.ModAttachments;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * Pose animée du lanceur pour le Mera Mera no Mi, synchronisée à tous les clients (attachement MERA_POSE : temps de jeu
 * du début * 8 + action). Les instants clés sont partagés par le serveur (gameplay) et le client (animations).
 */
public final class MeraPose {
	public static final int NONE = 0;
	/** W : main tendue, index pointé, tirs rapides. */
	public static final int HIGAN = 1;
	/** X : concentration des flammes autour des bras puis bras projetés vers le ciel. */
	public static final int HIBASHIRA = 2;
	/** C : bras armé puis énorme coup de poing. */
	public static final int HIKEN = 3;
	/** V : bras levés, le soleil se forme au-dessus de la tête. */
	public static final int ENTEI_CHARGE = 4;
	/** V : lancer à deux mains. */
	public static final int ENTEI_THROW = 5;

	/** Higan : premier tir, puis un tir toutes les HIGAN_INTERVAL ticks. */
	public static final int HIGAN_FIRST = 5;
	public static final int HIGAN_INTERVAL = 3;
	/** Hibashira : le pilier jaillit à cet instant. */
	public static final int PILLAR_RELEASE = 16;
	public static final int PILLAR_LENGTH = 34;
	/** Hiken : le coup part à cet instant. */
	public static final int HIKEN_PUNCH = 13;
	public static final int HIKEN_LENGTH = 32;
	/** Entei : les bras finissent de se lever. */
	public static final int ENTEI_RAISE = 18;
	/** Entei : durée du lancer (le soleil part à THROW_RELEASE). */
	public static final int THROW_RELEASE = 7;
	public static final int THROW_LENGTH = 22;

	private MeraPose() {}

	public static void set(ServerPlayer player, int action) {
		player.setAttached(ModAttachments.MERA_POSE, player.level().getGameTime() * 8L + action);
	}

	public static void clear(ServerPlayer player) {
		if (player.hasAttached(ModAttachments.MERA_POSE)) {
			player.removeAttached(ModAttachments.MERA_POSE);
		}
	}

	public static int action(Entity e) {
		Long v = e.getAttached(ModAttachments.MERA_POSE);
		return v == null ? NONE : (int) (v & 7L);
	}

	/** Ticks écoulés depuis le début de l'action (avec la fraction de tick côté client), -1 sans action. */
	public static float elapsed(Entity e, float partial) {
		Long v = e.getAttached(ModAttachments.MERA_POSE);
		return v == null ? -1.0F : (float) (e.level().getGameTime() - (v >> 3)) + partial;
	}
}
