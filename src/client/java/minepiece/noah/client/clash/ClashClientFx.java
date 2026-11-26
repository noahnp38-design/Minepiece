package minepiece.noah.client.clash;

import minepiece.noah.clash.ClashConfig;
import minepiece.noah.clash.ClashState;
import minepiece.noah.client.WadoShake;
import minepiece.noah.network.ClashSyncPayload;
import net.minecraft.client.Minecraft;

/**
 * Effets d'écran des clashs (client) : flash blanc et secousse de caméra à l'impact, à la résolution et à l'explosion
 * d'égalité (atténués avec la distance : LOD), légère vibration continue pour les deux participants pendant le QTE
 * (plus forte quand la barre est serrée ou que leur côté recule). Réglages locaux : cameraShake / screenFlash de
 * config/minepiece-clash.json.
 */
public final class ClashClientFx {
	private static float flash;
	private static float flashPrev;
	/** Après une grosse secousse, la petite vibration continue attend (sinon elle l écraserait). */
	private static int bigShake;

	private ClashClientFx() {}

	static void init() {}

	/** Opacité du flash blanc (0..1), interpolée entre deux ticks. */
	static float flashAlpha(float partial) {
		return flashPrev + (flash - flashPrev) * partial;
	}

	/** Distance au point de contact atténuée (1 au contact, 0 au-delà de range). */
	private static float near(ClashClient.View v, double range) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return 0.0F;
		}
		double d = Math.sqrt(mc.player.distanceToSqr(v.p.cx(), v.p.cy(), v.p.cz()));
		if (v.localSide() >= 0) {
			d = Math.min(d, range * 0.3);   // les participants ressentent toujours le clash
		}
		return (float) Math.max(0.0, 1.0 - d / range);
	}

	static void onEvent(ClashClient.View v, int event) {
		ClashConfig c = ClashConfig.get();
		float k;
		switch (event) {
			case ClashSyncPayload.EVENT_IMPACT -> {
				k = near(v, 90);
				addFlash(c, 0.85F * k);
				shake(c, 18, Math.round(5 * k));
			}
			case ClashSyncPayload.EVENT_RESOLVE -> {
				k = near(v, 80);
				addFlash(c, 0.45F * k);
				shake(c, 10, Math.round(3 * k));
			}
			case ClashSyncPayload.EVENT_EXPLODE -> {
				k = near(v, 120);
				addFlash(c, 1.0F * k);
				shake(c, 30, Math.round(7 * k));
			}
			case ClashSyncPayload.EVENT_RELEASE -> {
				k = near(v, 80);
				addFlash(c, 0.35F * k);
				shake(c, 12, Math.round(4 * k));
			}
			default -> {}
		}
	}

	private static void addFlash(ClashConfig c, float a) {
		if (c.screenFlash && a > 0.02F) {
			flash = Math.max(flash, Math.min(1.0F, a));
		}
	}

	private static void shake(ClashConfig c, int ticks, int intensity) {
		if (c.cameraShake && intensity >= 1) {
			WadoShake.start(ticks, intensity);
			bigShake = ticks;
		}
	}

	static void tick(Minecraft mc, ClashClient.View mine) {
		flashPrev = flash;
		flash = Math.max(0.0F, flash - 0.09F);
		if (bigShake > 0) {
			bigShake--;
			return;
		}
		if (mine == null || mine.ended || mine.state() != ClashState.CLASH_QTE || !ClashConfig.get().cameraShake) {
			return;
		}
		// vibration de l'effort : toutes les 5 ticks, plus fréquente quand on recule
		float mySide = mine.localSide() == 0 ? mine.shown : -mine.shown;
		int every = mySide < -0.3F ? 3 : 5;
		if (mc.level != null && mc.level.getGameTime() % every == 0) {
			WadoShake.start(3, 1);
		}
	}
}
