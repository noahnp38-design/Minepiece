package minepiece.noah.client.yami;

import minepiece.noah.MinePiece;
import minepiece.noah.ability.yami.YamiReserve;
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
 * Jauge « TÉNÈBRES ABSORBÉES » du Yami Yami no Mi : réserve des ténèbres (YamiReserve, état réel du serveur, synchronisé).
 * Barre noire et violette juste au-dessus des quatre techniques (à gauche de la barre d'objets), sans rien cacher :
 * remplissage violet sombre parcouru de ténèbres qui ondulent, petites particules noires, compteur « 245 / 1000 ».
 * Visible pendant Black Hole, ou dès que la réserve contient quelque chose ; la valeur affichée suit la vraie valeur en
 * douceur (on voit la barre se remplir pendant Black Hole et se vider pendant la Tornade).
 */
public final class YamiReserveHud {
	/** Même géométrie que FruitHud : 4 icônes de 18 px espacées de 4 px, à gauche de la barre d'objets. */
	private static final int ICONS_WIDTH = 4 * 18 + 3 * 4;
	private static float shown = -1.0F;

	private YamiReserveHud() {}

	public static void init() {
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, MinePiece.id("yami_reserve"), YamiReserveHud::extract);
		YamiSunHud.init();   // jauge de charge du Soleil Noir (V)
	}

	private static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.player.getAttached(ModAttachments.FRUIT) != DevilFruit.YAMI_YAMI_NO_MI) {
			shown = -1.0F;
			return;
		}
		YamiReserve r = YamiReserve.of(mc.player);
		int total = r.total();
		int cap = Math.max(1, YamiReserve.capacity());
		boolean active = YamiDarkClient.localHoleActive();
		if (total <= 0 && !active && shown <= 0.5F) {
			shown = 0.0F;
			return;
		}
		// la valeur affichée rattrape la vraie en douceur
		shown = shown < 0 ? total : shown + (total - shown) * 0.25F;
		if (Math.abs(total - shown) < 0.5F) {
			shown = total;
		}
		float time = (mc.level == null ? 0 : mc.level.getGameTime()) + delta.getGameTimeDeltaPartialTick(false);
		Font font = mc.font;
		int x0 = g.guiWidth() / 2 - 91 - 34 - ICONS_WIDTH;
		int iconsY = g.guiHeight() - 2 - 18 - 10;
		int w = ICONS_WIDTH + 28;
		int barY = iconsY - 11;
		int barH = 6;
		int textY = barY - 8;

		// titre et compteur (petits, au-dessus de la barre)
		String title = "TÉNÈBRES ABSORBÉES";
		String count = Math.round(shown) + " / " + cap;
		// titre à gauche (petit), compteur à droite : jamais l'un sur l'autre
		g.pose().pushMatrix();
		g.pose().translate(x0, textY + 1);
		g.pose().scale(0.6F, 0.6F);
		g.text(font, title, 0, 0, active ? 0xFFC9A6FF : 0xFFA88CD8, true);
		g.pose().popMatrix();
		g.pose().pushMatrix();
		g.pose().translate(x0 + w - font.width(count) * 0.75F, textY);
		g.pose().scale(0.75F, 0.75F);
		g.text(font, count, 0, 0, total >= cap ? 0xFFFF7A9A : 0xFFE6DAFF, true);
		g.pose().popMatrix();

		// cadre discret
		g.fill(x0 - 1, barY - 1, x0 + w + 1, barY + barH + 1, 0xCC000000);
		g.outline(x0 - 2, barY - 2, w + 4, barH + 4, active ? 0xFF6A3FB0 : 0xFF3A2A55);
		// remplissage : violet sombre, ténèbres qui ondulent (colonne par colonne)
		int fill = Mth.clamp(Math.round(w * shown / cap), 0, w);
		for (int i = 0; i < fill; i++) {
			float wave = 0.5F + 0.5F * Mth.sin(i * 0.35F - time * 0.25F) * Mth.sin(i * 0.11F + time * 0.07F);
			int r0 = (int) (52 + 50 * wave), g0 = (int) (14 + 18 * wave), b0 = (int) (88 + 70 * wave);
			int top = 0xFF000000 | r0 << 16 | g0 << 8 | b0;
			int bottom = 0xFF000000 | (r0 / 2) << 16 | (g0 / 2) << 8 | (b0 / 2);
			g.fill(x0 + i, barY, x0 + i + 1, barY + barH / 2, top);
			g.fill(x0 + i, barY + barH / 2, x0 + i + 1, barY + barH, bottom);
		}
		// bord du remplissage qui palpite
		if (fill > 0 && fill < w) {
			int glow = (int) (140 + 100 * (0.5F + 0.5F * Mth.sin(time * 0.4F)));
			g.fill(x0 + fill - 1, barY, x0 + fill, barY + barH, 0xFF000000 | glow << 16 | (glow / 3) << 8 | Math.min(255, glow + 60));
		}
		// graduations (quarts)
		for (int q = 1; q < 4; q++) {
			int gx = x0 + w * q / 4;
			g.fill(gx, barY + barH - 2, gx + 1, barY + barH, 0x66000000);
		}
		// petites particules noires qui s'échappent de la barre
		for (int k = 0; k < 7; k++) {
			float life = (time * 0.04F + k * 0.37F) % 1.0F;
			int px = x0 + (int) ((k * 53 + (int) (time * 0.04F + k * 0.37F) * 29) % Math.max(1, fill > 4 ? fill : w));
			int py = barY - 1 - (int) (life * 6);
			int a = (int) (200 * (1.0F - life));
			if (fill > 0) {
				g.fill(px, py, px + 1, py + 1, a << 24);
			}
		}
		if (r.entities() > 0) {
			g.pose().pushMatrix();
			g.pose().translate(x0, textY - 6);
			g.pose().scale(0.6F, 0.6F);
			g.text(font, r.entities() + (r.entities() > 1 ? " créatures englouties" : " créature engloutie"), 0, 0, 0xFF8A78B0, true);
			g.pose().popMatrix();
		}
	}
}
