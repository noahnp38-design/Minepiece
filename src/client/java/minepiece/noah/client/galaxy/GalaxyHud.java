package minepiece.noah.client.galaxy;

import minepiece.noah.MinePiece;
import minepiece.noah.ability.galaxy.GalaxyStyle;
import minepiece.noah.client.AbilityKeys;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import minepiece.noah.ability.galaxy.GalaxyTimeline;
import minepiece.noah.client.ComfortConfig;

/**
 * Barre du Galaxy Style (page choisie avec R, ou seule page sans fruit) : même place et même allure que celle des fruits,
 * bandeau « Galaxy Style [R] », logos W X C V (faits dans Blender, tools/blender/make_galaxy_style.py), recharges.
 * Dessine aussi les flashs du Galaxy Impact (rouge du Haki, blanc et or de la libération et de l'impact).
 */
public final class GalaxyHud {
	private static final int SIZE = 18;
	private static final int GAP = 4;
	private static final int ACCENT = 0xFFE8303A;
	private static final Identifier[] ICONS = new Identifier[GalaxyStyle.ATTACKS];

	static {
		for (int i = 0; i < ICONS.length; i++) {
			ICONS[i] = MinePiece.id("textures/gui/fruit/galaxy_" + i + ".png");
		}
	}

	private GalaxyHud() {}

	static void init() {
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, MinePiece.id("galaxy_hud"), GalaxyHud::extract);
	}

	private static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return;
		}
		float partial = delta.getGameTimeDeltaPartialTick(false);
		flashes(g, mc, partial);
		if (!GalaxyClient.stylePage() || minepiece.noah.client.cinematic.CinematicCamera.hidesHud()) {
			return;
		}
		int total = GalaxyStyle.ATTACKS * SIZE + (GalaxyStyle.ATTACKS - 1) * GAP;
		int x0 = g.guiWidth() / 2 - 91 - 34 - total;
		int y = g.guiHeight() - 2 - SIZE - 10;
		banner(g, mc.font, x0, y - 13, Component.translatable("style.minepiece.galaxy").getString(), AbilityKeys.pageLabel());
		for (int i = 0; i < GalaxyStyle.ATTACKS; i++) {
			button(g, mc.font, x0 + i * (SIZE + GAP), y, i);
		}
	}

	/**
	 * Flashs à l'écran : rouge du Haki à chaque éclair géant de la pression maximale, rouge puis blanc et or à la
	 * libération (après l'image d'impact, si elle est active), blanc et or à l'impact (GalaxyFx.screenFlash). Forts pour le
	 * lanceur et ceux tout près ; très atténués si l'option de confort « flashs » est coupée.
	 */
	private static void flashes(GuiGraphicsExtractor g, Minecraft mc, float partial) {
		Entity viewer = mc.getCameraEntity();
		if (viewer == null) {
			return;
		}
		float red = 0.0F, white = 0.0F;
		boolean frames = ComfortConfig.get().impactFrames && ComfortConfig.get().flashes;
		for (GalaxyClient.Cast c : GalaxyClient.casts()) {
			float t = c.time(partial);
			float near = (float) Mth.clamp(1.0 - viewer.position().distanceTo(c.apex) / 48.0, 0.0, 1.0);
			if (near <= 0.0F || t < 0) {
				continue;
			}
			if (t >= GalaxyTimeline.PEAK && t < GalaxyTimeline.SILENCE) {
				float s = (t - GalaxyTimeline.PEAK) % 2.0F;   // un éclair géant tous les 2 ticks
				red = Math.max(red, 0.22F * near * Math.max(0.0F, 1.0F - s));
			}
			if (t >= GalaxyTimeline.RELEASE - 1 && t < GalaxyTimeline.RELEASE) {
				red = Math.max(red, 0.5F * near * (t - GalaxyTimeline.RELEASE + 1));
			}
			float w0 = frames ? GalaxyTimeline.RELEASE + 2 : GalaxyTimeline.RELEASE;
			if (t >= w0 && t < w0 + 4) {
				float f = t - w0;
				white = Math.max(white, 0.85F * near * (f < 1 ? 1.0F : 1.0F - (f - 1) / 3.0F));
			}
		}
		white = Math.max(white, GalaxyFx.screenFlash(partial));
		float k = ComfortConfig.flashScale();
		if (red * k > 0.01F) {
			g.fill(0, 0, g.guiWidth(), g.guiHeight(), Math.round(red * k * 255) << 24 | GalaxyCasterFx.HAKI_RED);
		}
		if (white * k > 0.01F) {
			g.fill(0, 0, g.guiWidth(), g.guiHeight(), Math.round(white * k * 235) << 24 | GalaxyCasterFx.IMP_WHITE);
			g.fill(0, 0, g.guiWidth(), g.guiHeight(), Math.round(white * k * 60) << 24 | GalaxyCasterFx.IMP_GOLD);
		}
	}

	private static void banner(GuiGraphicsExtractor g, Font font, int x, int y, String label, String key) {
		String k = "[" + key + "]";
		int w = 6 + font.width(label) + 5 + font.width(k) + 4;
		g.fill(x, y - 1, x + w, y + 9, 0x8C0A1620);
		g.fill(x, y - 1, x + 2, y + 9, ACCENT);
		g.text(font, label, x + 6, y, ACCENT, true);
		g.text(font, k, x + 6 + font.width(label) + 5, y, 0xFF8A98A4, true);
	}

	private static void button(GuiGraphicsExtractor g, Font font, int x, int y, int attack) {
		long remainingMs = GalaxyClient.remainingMs(attack);
		boolean ready = remainingMs <= 0;
		g.blit(RenderPipelines.GUI_TEXTURED, ICONS[attack], x, y, 0, 0, SIZE, SIZE, 16, 16, 16, 16);
		boolean available = attack == GalaxyStyle.IMPACT;
		if (!available) {
			g.fill(x + 1, y + 1, x + SIZE - 1, y + SIZE - 1, 0x80000000);   // à venir : logo assombri
		}
		if (!ready) {
			int h = Math.round((SIZE - 2) * GalaxyClient.fraction(attack));
			g.fill(x + 1, y + 1, x + SIZE - 1, y + 1 + h, 0xAA000000);
			g.fill(x + 1, y + 1 + h, x + SIZE - 1, y + SIZE - 1, 0x55000000);
			String t = remainingMs >= 10_000L ? String.valueOf(Math.round(remainingMs / 1000.0))
					: String.format(java.util.Locale.ROOT, "%.1f", remainingMs / 1000.0);
			g.text(font, t, x + (SIZE - font.width(t)) / 2, y + (SIZE - 8) / 2, 0xFFFFFFFF, true);
		}
		String key = attack == 3 ? AbilityKeys.formLabel() : AbilityKeys.label(attack);
		g.text(font, key, x + (SIZE - font.width(key)) / 2, y + SIZE + 1, ready && available ? 0xFFFFC2C2 : 0xFF8A98A4, true);
	}
}
