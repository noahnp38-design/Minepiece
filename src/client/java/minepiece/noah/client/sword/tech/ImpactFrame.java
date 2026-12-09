package minepiece.noah.client.sword.tech;

import minepiece.noah.MinePiece;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * Image d'impact des grandes techniques (style anime) : un éclair plein écran très bref (blanc, ou noir avec le Haki),
 * puis des lignes de vitesse qui rayonnent depuis les bords et s'effacent. Seulement pour les joueurs proches.
 */
final class ImpactFrame {
	private static final Identifier LINES = FxDraw.tex("speedlines");
	private static float strength;
	private static long start;
	private static boolean lines;
	private static int color = 0xFFFFFF;

	private ImpactFrame() {}

	static void init() {
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, MinePiece.id("sword_impact"), ImpactFrame::extract);
	}

	static void trigger(float s, boolean withLines, int rgb) {
		// désactivable (/confort image_impact false) ; atténuée avec /confort flashs false
		if (!minepiece.noah.client.ComfortConfig.get().impactFrames) return;
		strength = Math.max(0.0F, Math.min(1.0F, s * minepiece.noah.client.ComfortConfig.flashScale()));
		start = System.nanoTime();
		lines = withLines;
		color = rgb;
	}

	static void clear() {
		strength = 0.0F;
	}

	private static void extract(GuiGraphicsExtractor g, DeltaTracker tracker) {
		if (strength <= 0.0F) return;
		float age = (System.nanoTime() - start) / 50_000_000.0F;
		if (age > 10.0F) {
			strength = 0.0F;
			return;
		}
		int w = g.guiWidth(), h = g.guiHeight();
		float flash = strength * (1.0F - FxDraw.sm(age / 2.5F));
		if (flash > 0.01F) g.fill(0, 0, w, h, Mth.clamp((int) (flash * 0.7F * 255), 0, 255) << 24 | color);
		if (lines) {
			float a = strength * FxDraw.sm(age / 0.8F) * (1.0F - FxDraw.sm((age - 2.0F) / 7.0F));
			int lc = color == 0 ? 0xFFFFFF : 0x0A0A12;
			if (a > 0.01F) {
				int size = Math.max(w, h);
				g.blit(RenderPipelines.GUI_TEXTURED, LINES, (w - size) / 2, (h - size) / 2, 0, 0, size, size, 256, 256, 256, 256,
						Mth.clamp((int) (a * 0.85F * 255), 0, 255) << 24 | lc);
			}
		}
	}
}
