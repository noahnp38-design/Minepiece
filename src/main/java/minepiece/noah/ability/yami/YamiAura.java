package minepiece.noah.ability.yami;

import minepiece.noah.data.ModAttachments;
import net.minecraft.server.level.ServerPlayer;

/**
 * Aura de ténèbres du Yami Yami no Mi : quand le joueur utilise une technique, une fumée noire s'élève autour de son corps
 * et en colonne au-dessus de lui (comme Barbe Noire dans l'animé). Le serveur ne fait que dire JUSQU'À QUAND l'aura est
 * visible (attachement YAMI_AURA, synchronisé) ; chaque client dessine la fumée lui-même (client/yami/YamiAuraClient),
 * ce qui permet de garder la vue dégagée du lanceur à la 1re personne.
 */
public final class YamiAura {
	private YamiAura() {}

	/** Une technique part : l'aura s'allume (ou se prolonge) pour attackAuraTicks ticks. */
	static void start(ServerPlayer p) {
		YamiConfig c = YamiConfig.get();
		if (c.attackAura) {
			extend(p, c.attackAuraTicks);
		}
	}

	/** Technique en cours : l'aura reste visible au moins "ticks" ticks de plus. */
	static void keep(ServerPlayer p, int ticks) {
		if (YamiConfig.get().attackAura) {
			extend(p, ticks);
		}
	}

	private static void extend(ServerPlayer p, int ticks) {
		long now = p.level().getGameTime();
		Long end = p.getAttached(ModAttachments.YAMI_AURA);
		long want = now + ticks;
		// on ne renvoie l'état que s'il change vraiment (pas un paquet à chaque tick)
		if (end == null || end < now || want > end + 8) {
			p.setAttached(ModAttachments.YAMI_AURA, want + 8);
		}
	}

	static void clear(ServerPlayer p) {
		p.removeAttached(ModAttachments.YAMI_AURA);
	}
}
