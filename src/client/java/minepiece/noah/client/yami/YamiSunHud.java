package minepiece.noah.client.yami;

import minepiece.noah.MinePiece;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

/**
 * Jauge « SOLEIL NOIR — CHARGE » (V du Yami Yami no Mi) : visible seulement pendant la charge, centrée sous le viseur
 * (elle ne cache ni les techniques ni les autres jauges). Fond noir, contour violet discret, remplissage violet sombre
 * lumineux où circulent des ténèbres, pourcentage ; à 100 % elle s'illumine brièvement et affiche « CHARGE MAXIMALE ».
 * La charge affichée vient de YamiSunClient (début envoyé par le serveur, qui mesure seul la durée réelle du maintien).
 */
public final class YamiSunHud {
	private YamiSunHud() {}

	public static void init() {
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, MinePiece.id("yami_black_sun"), YamiSunHud::extract);
	}

	private static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		float partial = delta.getGameTimeDeltaPartialTick(false);
		float k = YamiSunClient.localCharge(partial);
		if (mc.player == null || k < 0.0F) {
			return;
		}
		float full = YamiSunClient.localFullFor(partial);
		float time = (mc.level == null ? 0 : mc.level.getGameTime()) + partial;
		Font font = mc.font;
		int w = 150, h = 7;
		int x0 = g.guiWidth() / 2 - w / 2;
		int y0 = g.guiHeight() / 2 + 38;
		// titre et pourcentage
		String title = "SOLEIL NOIR — CHARGE";
		String pct = Math.round(k * 100) + " %";
		g.pose().pushMatrix();
		g.pose().translate(x0, y0 - 8);
		g.pose().scale(0.75F, 0.75F);
		g.text(font, title, 0, 0, 0xFFC9A6FF, true);
		g.pose().popMatrix();
		g.pose().pushMatrix();
		g.pose().translate(x0 + w - font.width(pct) * 0.75F, y0 - 8);
		g.pose().scale(0.75F, 0.75F);
		g.text(font, pct, 0, 0, k >= 1.0F ? 0xFFFFE8FF : 0xFFE6DAFF, true);
		g.pose().popMatrix();
		// cadre
		float flash = full >= 0.0F ? (float) Math.exp(-full / 5.0F) : 0.0F;
		g.fill(x0 - 1, y0 - 1, x0 + w + 1, y0 + h + 1, 0xDD000000);
		int edge = k >= 1.0F ? lerpColor(0xFF8B3DFF, 0xFFF0DFFF, flash) : 0xFF4A2A78;
		g.outline(x0 - 2, y0 - 2, w + 4, h + 4, edge);
		// remplissage : ténèbres qui circulent dans un violet sombre lumineux
		int fill = Mth.clamp(Math.round(w * k), 0, w);
		for (int i = 0; i < fill; i++) {
			float wave = 0.5F + 0.5F * Mth.sin(i * 0.28F - time * 0.35F) * Mth.sin(i * 0.09F + time * 0.11F);
			float glow = 0.55F + 0.45F * k + flash * 0.6F;
			int r = Mth.clamp((int) ((60 + 80 * wave) * glow), 0, 255), gg = Mth.clamp((int) ((14 + 28 * wave) * glow), 0, 255),
					b = Mth.clamp((int) ((110 + 120 * wave) * glow), 0, 255);
			g.fill(x0 + i, y0, x0 + i + 1, y0 + h / 2 + 1, 0xFF000000 | r << 16 | gg << 8 | b);
			g.fill(x0 + i, y0 + h / 2 + 1, x0 + i + 1, y0 + h, 0xFF000000 | (r / 2) << 16 | (gg / 2) << 8 | (b / 2));
		}
		// ténèbres qui circulent : taches noires qui défilent dans le remplissage
		for (int q = 0; q < 6 && fill > 6; q++) {
			int px = x0 + (int) ((time * 1.7F + q * 37) % fill);
			g.fill(px, y0 + 1 + q % 3, px + 2, y0 + 3 + q % 3, 0xAA000000);
		}
		if (k >= 1.0F) {
			String max = "CHARGE MAXIMALE";
			int a = (int) (170 + 85 * (0.5F + 0.5F * Mth.sin(time * 0.4F)));
			g.pose().pushMatrix();
			g.pose().translate(g.guiWidth() / 2.0F - font.width(max) * 0.4F, y0 + h + 4);
			g.pose().scale(0.8F, 0.8F);
			g.text(font, max, 0, 0, a << 24 | 0xE8D2FF, true);
			g.pose().popMatrix();
		}
	}

	private static int lerpColor(int a, int b, float t) {
		t = Mth.clamp(t, 0.0F, 1.0F);
		int r = 0;
		for (int s = 0; s < 32; s += 8) {
			int ca = (a >>> s) & 255, cb = (b >>> s) & 255;
			r |= ((int) (ca + (cb - ca) * t) & 255) << s;
		}
		return r;
	}
}
