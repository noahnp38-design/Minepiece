package minepiece.noah.client.blackleg;

import minepiece.noah.MinePiece;
import minepiece.noah.ability.blackleg.BlackLegStyle;
import minepiece.noah.client.AbilityKeys;
import minepiece.noah.client.cinematic.CinematicCamera;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Barre de la Jambe Noire (page choisie avec R) : même place et même allure que celles des fruits et du Galaxy Style,
 * bandeau « Jambe Noire [R] » (« Diable Jambe » quand la jambe brûle), logos ronds W X C V (bord doré, silhouette noire,
 * faits dans Blender : tools/blender/blackleg/make_blackleg_icons.py), recharges. Dessine aussi les éclairs d'impact.
 */
public final class BlackLegHud {
	private static final int SIZE = 18;
	private static final int GAP = 4;
	private static final int ACCENT = 0xFFFFB347, ACCENT_DIABLE = 0xFFFF6A1E;
	private static final Identifier[] ICONS = new Identifier[BlackLegStyle.ATTACKS];

	static {
		for (int i = 0; i < ICONS.length; i++) {
			ICONS[i] = MinePiece.id("textures/gui/fruit/blackleg_" + i + ".png");
		}
	}

	private BlackLegHud() {}

	static void init() {
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, MinePiece.id("blackleg_hud"), BlackLegHud::extract);
	}

	private static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return;
		}
		float partial = delta.getGameTimeDeltaPartialTick(false);
		int[] color = new int[1];
		float f = BlackLegFx.screenFlash(partial, color);
		if (f > 0.01F) {
			g.fill(0, 0, g.guiWidth(), g.guiHeight(), Math.round(Math.min(1.0F, f) * 200) << 24 | color[0]);
		}
		if (!BlackLegClient.stylePage() || CinematicCamera.hidesHud()) {
			return;
		}
		boolean diable = BlackLegAnimator.diable(mc.player);
		int total = BlackLegStyle.ATTACKS * SIZE + (BlackLegStyle.ATTACKS - 1) * GAP;
		int x0 = g.guiWidth() / 2 - 91 - 34 - total;
		int y = g.guiHeight() - 2 - SIZE - 10;
		// épreuve de Zeff (style pas encore appris) : compteur dans le bandeau, techniques fermées
		int trial = BlackLegClient.learned(mc.player) ? -1 : BlackLegClient.trial(mc.player);
		boolean locked = trial >= 0;
		String title;
		if (locked) {
			int goal = minepiece.noah.quest.ZeffTrial.GOAL;
			title = Component.translatable(trial >= goal ? "hud.minepiece.zeff.return" : "hud.minepiece.zeff.trial", trial, goal).getString();
		} else {
			title = Component.translatable(diable ? "style.minepiece.blackleg.diable" : "style.minepiece.blackleg").getString();
		}
		banner(g, mc.font, x0, y - 13, title, AbilityKeys.pageLabel(), diable ? ACCENT_DIABLE : ACCENT);
		for (int i = 0; i < BlackLegStyle.ATTACKS; i++) {
			button(g, mc.font, x0 + i * (SIZE + GAP), y, i, diable, locked);
		}
	}

	private static void banner(GuiGraphicsExtractor g, Font font, int x, int y, String label, String key, int accent) {
		String k = "[" + key + "]";
		int w = 6 + font.width(label) + 5 + font.width(k) + 4;
		g.fill(x, y - 1, x + w, y + 9, 0x8C1A0E08);
		g.fill(x, y - 1, x + 2, y + 9, accent);
		g.text(font, label, x + 6, y, accent, true);
		g.text(font, k, x + 6 + font.width(label) + 5, y, 0xFFA8988A, true);
	}

	private static void button(GuiGraphicsExtractor g, Font font, int x, int y, int attack, boolean diable, boolean locked) {
		g.blit(RenderPipelines.GUI_TEXTURED, ICONS[attack], x, y, 0, 0, SIZE, SIZE, 64, 64, 64, 64);
		if (locked) {
			// technique pas encore enseignée par Zeff : logo assombri, touche grisée
			g.fill(x, y, x + SIZE, y + SIZE, 0xB4000000);
			String key = attack == 3 ? AbilityKeys.formLabel() : AbilityKeys.label(attack);
			g.text(font, key, x + (SIZE - font.width(key)) / 2, y + SIZE + 1, 0xFF6A625C, true);
			return;
		}
		long remainingMs = BlackLegClient.remainingMs(attack);
		boolean ready = remainingMs <= 0;
		if (diable && attack == BlackLegStyle.DIABLE) {
			// V allumé : liseré orange autour du logo
			g.fill(x, y - 1, x + SIZE, y, ACCENT_DIABLE);
			g.fill(x, y + SIZE, x + SIZE, y + SIZE + 1, ACCENT_DIABLE);
		}
		if (!ready) {
			int h = Math.round((SIZE - 2) * BlackLegClient.fraction(attack));
			g.fill(x + 1, y + 1, x + SIZE - 1, y + 1 + h, 0xAA000000);
			g.fill(x + 1, y + 1 + h, x + SIZE - 1, y + SIZE - 1, 0x55000000);
			String t = remainingMs >= 10_000L ? String.valueOf(Math.round(remainingMs / 1000.0))
					: String.format(java.util.Locale.ROOT, "%.1f", remainingMs / 1000.0);
			g.text(font, t, x + (SIZE - font.width(t)) / 2, y + (SIZE - 8) / 2, 0xFFFFFFFF, true);
		}
		String key = attack == 3 ? AbilityKeys.formLabel() : AbilityKeys.label(attack);
		g.text(font, key, x + (SIZE - font.width(key)) / 2, y + SIZE + 1, ready ? 0xFFFFD9B0 : 0xFF8A7F76, true);
	}
}
