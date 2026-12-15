package minepiece.noah.client.gomu.gear5;

import minepiece.noah.MinePiece;
import minepiece.noah.ability.gomu.gear5.Gear5;
import minepiece.noah.ability.gomu.gear5.Gear5Config;
import minepiece.noah.ability.gomu.gear5.Gear5Save;
import minepiece.noah.ability.gomu.gear5.Gear5State;
import minepiece.noah.ability.gomu.gear5.Gear5Timeline;
import minepiece.noah.client.ComfortConfig;
import minepiece.noah.client.cinematic.CinematicCamera;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

/**
 * Interface du Gear 5 (joueur local) : barre blanche au contour doré, extrémités en vapeur, qui bat avec les tambours ;
 * clignote lentement dans les 30 dernières secondes, ses effets s'estompent dans les 10 dernières ; barre grise pendant
 * l'épuisement. Pendant l'éveil : vignettage, flashs, battements, puis les titres « GEAR 5 », « Les tambours de la
 * liberté », « Votre fruit s'est éveillé. ». Les flashs suivent l'option de confort « flashs ».
 */
public final class Gear5Hud {
	private Gear5Hud() {}

	private static final int GOLD = 0xFFE7B847, GOLD_DARK = 0xFF9A6A1C;

	private static float flash, flashO;
	private static int flashColor = 0xFFFFFF;
	private static float pulse, pulseO;
	private static long titleStart = Long.MIN_VALUE;

	static void init() {
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, MinePiece.id("gear5_hud"), Gear5Hud::extract);
	}

	static void clear() {
		flash = flashO = pulse = pulseO = 0.0F;
		titleStart = Long.MIN_VALUE;
	}

	static void flash(float strength, int color) {
		float s = strength * ComfortConfig.flashScale();
		if (s > flash) {
			flash = s;
			flashColor = color;
		}
	}

	static void pulse(float strength) {
		pulse = Math.max(pulse, strength);
	}

	static void title(long now) {
		titleStart = now;
	}

	static void tick() {
		flashO = flash;
		flash *= 0.72F;
		if (flash < 0.01F) {
			flash = 0.0F;
		}
		pulseO = pulse;
		pulse *= 0.8F;
		if (pulse < 0.01F) {
			pulse = 0.0F;
		}
	}

	private static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) {
			return;
		}
		float partial = delta.getGameTimeDeltaPartialTick(false);
		long now = mc.level.getGameTime();
		double time = now + partial;
		Gear5State s = Gear5Stage.stateOf(mc.player);
		int w = g.guiWidth(), h = g.guiHeight();

		// vignettage et désaturation (l'image grise est faite par l'effet de post-traitement)
		float vig = Gear5Stage.vignette(partial);
		if (vig > 0.01F) {
			vignette(g, w, h, vig);
		}
		float pl = Mth.lerp(partial, pulseO, pulse);
		if (pl > 0.01F && s.phase() == Gear5Timeline.AWAKENING) {
			// battement : les bords de l'écran se serrent (rouge sombre puis noir)
			int a = (int) (pl * 90.0F * ComfortConfig.flashScale());
			edges(g, w, h, (int) (h * 0.18F), a << 24 | 0x3A0010);
		}
		float fl = Mth.lerp(partial, flashO, flash);
		if (fl > 0.01F) {
			g.fill(0, 0, w, h, Math.min(255, (int) (fl * 235.0F)) << 24 | (flashColor & 0xFFFFFF));
		}
		titles(g, mc.font, w, h, time);
		if (CinematicCamera.hidesHud() || mc.gui.hud.isHidden()) {
			return;
		}
		DevilFruit fruit = mc.player.getAttached(ModAttachments.FRUIT);
		if (fruit != DevilFruit.GOMU_GOMU_NO_MI) {
			return;
		}
		bar(g, mc.font, s, Gear5.save(mc.player), w, h, now, time);
	}

	/** Barre du Gear 5, au-dessus des techniques du fruit (FruitHud). */
	private static void bar(GuiGraphicsExtractor g, Font font, Gear5State s, Gear5Save save, int w, int h, long now, double time) {
		int total = 4 * 18 + 3 * 4;
		int x0 = w / 2 - 91 - 34 - total, y = h - 30 - 13 - 9;
		float fill;
		int body = 0xFFFFFFFF;
		boolean steam = true;
		String label = null;
		switch (s.phase()) {
			case Gear5Timeline.TRANSITION -> fill = Mth.clamp((float) (time - s.phaseStart()) / Math.max(1, s.phaseEnd() - s.phaseStart()), 0, 1);
			case Gear5Timeline.ACTIVE -> {
				float left = (float) (s.phaseEnd() - time);
				fill = Mth.clamp(left / (Gear5Config.get().activeSeconds * 20.0F), 0, 1);
				// 30 dernières secondes : clignotement lent ; 10 dernières : la vapeur s'éteint
				if (left < 600.0F && (time / 16.0) % 2.0 < 0.6) {
					body = 0xFFE4ECF6;
				}
				steam = left > 200.0F;
				label = "Gear 5  " + Math.max(0, (int) Math.ceil(left / 20.0F)) + " s";
			}
			case Gear5Timeline.EXITING -> {
				fill = 1.0F - Mth.clamp((float) (time - s.phaseStart()) / Math.max(1, s.phaseEnd() - s.phaseStart()), 0, 1);
				steam = false;
			}
			case Gear5Timeline.EXHAUSTED -> {
				fill = Mth.clamp((float) (s.phaseEnd() - time) / Math.max(1, s.phaseEnd() - s.phaseStart()), 0, 1);
				body = 0xFF8A8F96;
				steam = false;
				label = "Épuisé  " + Math.max(0, (s.phaseEnd() - now + 19) / 20) + " s";
			}
			default -> {
				return;
			}
		}
		int bw = total, bh = 5;
		// battement des tambours (toutes les 2 s) : la barre s'épaissit un instant
		float beat = s.phase() == Gear5Timeline.ACTIVE ? Gear5Layer.beat(time) : 0.0F;
		int grow = beat > 0.5F ? 1 : 0;
		g.fill(x0 - 1, y - 1 - grow, x0 + bw + 1, y + bh + 1 + grow, GOLD_DARK);
		g.outline(x0 - 1, y - 1 - grow, bw + 2, bh + 2 + 2 * grow, GOLD);
		g.fill(x0, y - grow, x0 + bw, y + bh + grow, 0xC0101820);
		int fw = Math.round(bw * fill);
		if (fw > 0) {
			g.fillGradient(x0, y - grow, x0 + fw, y + bh + grow, body, (body & 0xFF000000) | 0xDCEBFF);
			if (beat > 0.05F) {
				g.fill(x0, y - grow, x0 + fw, y + bh + grow, ((int) (beat * 90.0F)) << 24 | 0xFFF5D6);
			}
		}
		if (steam && fw > 0) {
			// extrémités en vapeur : petites bouffées qui montent aux deux bouts
			for (int k = 0; k < 4; k++) {
				double ph = (time * 0.08 + k * 0.25) % 1.0;
				int a = (int) ((1.0 - ph) * 200.0);
				int py = y - 2 - (int) (ph * 7.0);
				g.fill(x0 - 3 + k % 2, py, x0 - 1 + k % 2, py + 2, a << 24 | 0xFFFFFF);
				g.fill(x0 + fw + k % 2, py, x0 + fw + 2 + k % 2, py + 2, a << 24 | 0xFFFFFF);
			}
		}
		if (label != null) {
			g.text(font, label, x0 + bw + 6, y - 2, s.phase() == Gear5Timeline.EXHAUSTED ? 0xFFB0B4BA : GOLD, true);
		}
	}

	private static void titles(GuiGraphicsExtractor g, Font font, int w, int h, double time) {
		if (titleStart == Long.MIN_VALUE) {
			return;
		}
		float t = (float) (time - titleStart);
		if (t > 130.0F) {
			titleStart = Long.MIN_VALUE;
			return;
		}
		float a1 = fade(t, 0.0F, 100.0F);
		float a2 = fade(t, 14.0F, 110.0F);
		float a3 = fade(t, 34.0F, 125.0F);
		if (a1 > 0.0F) {
			var pose = g.pose();
			pose.pushMatrix();
			float scale = 4.0F + 0.6F * (float) Math.exp(-t / 6.0F);
			pose.translate(w / 2.0F, h * 0.3F);
			pose.scale(scale, scale);
			String s = "GEAR 5";
			int tw = font.width(s);
			g.text(font, s, -tw / 2 + 1, 1, alpha(a1, GOLD_DARK), false);
			g.text(font, s, -tw / 2, 0, alpha(a1, 0xFFFFFFFF), false);
			pose.popMatrix();
		}
		if (a2 > 0.0F) {
			var pose = g.pose();
			pose.pushMatrix();
			pose.translate(w / 2.0F, h * 0.3F + 26.0F);
			pose.scale(1.6F, 1.6F);
			String s = "Les tambours de la liberté";
			g.text(font, s, -font.width(s) / 2, 0, alpha(a2, 0xFFFFF5D6), true);
			pose.popMatrix();
		}
		if (a3 > 0.0F) {
			String s = "Votre fruit s’est éveillé.";
			g.text(font, s, w / 2 - font.width(s) / 2, (int) (h * 0.3F + 44.0F), alpha(a3, 0xFFDCEBFF), true);
		}
	}

	private static float fade(float t, float in, float out) {
		if (t < in) {
			return 0.0F;
		}
		return Math.min(1.0F, (t - in) / 8.0F) * Mth.clamp((out - t) / 15.0F, 0.0F, 1.0F);
	}

	private static int alpha(float a, int argb) {
		int base = (argb >>> 24) == 0 ? 255 : argb >>> 24;
		return Mth.clamp((int) (a * base), 4, 255) << 24 | (argb & 0xFFFFFF);
	}

	private static void vignette(GuiGraphicsExtractor g, int w, int h, float k) {
		edges(g, w, h, (int) (Math.min(w, h) * 0.32F), ((int) (k * 210.0F)) << 24);
	}

	/** Bords assombris (dégradés en haut, en bas, à gauche, à droite). */
	private static void edges(GuiGraphicsExtractor g, int w, int h, int size, int color) {
		int transparent = color & 0x00FFFFFF;
		g.fillGradient(0, 0, w, size, color, transparent);
		g.fillGradient(0, h - size, w, h, transparent, color);
		// côtés : le même dégradé vertical, tourné d'un quart de tour (dégradé continu, sans bandes)
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(0.0F, h);
		pose.rotate(-Mth.HALF_PI);
		g.fillGradient(0, 0, h, size, color, transparent);
		pose.popMatrix();
		pose.pushMatrix();
		pose.translate(w, 0.0F);
		pose.rotate(Mth.HALF_PI);
		g.fillGradient(0, 0, h, size, color, transparent);
		pose.popMatrix();
	}
}
