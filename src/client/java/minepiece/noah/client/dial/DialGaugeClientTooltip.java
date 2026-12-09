package minepiece.noah.client.dial;

import java.util.Locale;
import minepiece.noah.dial.DialGaugeTooltip;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.network.chat.Component;

/**
 * Ligne graphique de l'infobulle d'un Dial : barre d'énergie fine (couleur du Dial, crans tous les 20 %), quantité,
 * pastille d'état et, si besoin, le temps de recharge restant. Remplace les anciennes lignes « Énergie / État ».
 */
public final class DialGaugeClientTooltip implements ClientTooltipComponent {
	private static final int BAR_W = 44;
	private final DialGaugeTooltip g;
	private final Component state;
	private final String cooldown;

	public DialGaugeClientTooltip(DialGaugeTooltip g) {
		this.g = g;
		this.state = Component.translatable(g.stateKey());
		this.cooldown = g.cooldown() > 0 ? String.format(Locale.ROOT, "%.1f s", g.cooldown() / 20.0F) : null;
	}

	@Override
	public int getHeight(Font font) {
		return 12;
	}

	@Override
	public int getWidth(Font font) {
		int w = BAR_W + 5 + font.width(g.amount()) + 8 + 8 + font.width(state);
		return cooldown == null ? w : w + 8 + font.width(cooldown);
	}

	@Override
	public void extractImage(Font font, int x, int y, int w, int h, GuiGraphicsExtractor gr) {
		int rgb = g.color() & 0xFFFFFF;
		// cadre et creux de la barre
		gr.fill(x, y + 1, x + BAR_W, y + 8, 0xFF5D7E9E);
		gr.fill(x + 1, y + 2, x + BAR_W - 1, y + 7, 0xFF16233A);
		int fw = Math.round((BAR_W - 2) * g.fill());
		if (fw > 0) {
			gr.fillGradient(x + 1, y + 2, x + 1 + fw, y + 7, 0xFF000000 | lighten(rgb), 0xFF000000 | darken(rgb));
			gr.fill(x + 1, y + 2, x + 1 + fw, y + 3, 0x60FFFFFF);
		}
		for (int i = 1; i < 5; i++) {
			int tx = x + 1 + Math.round((BAR_W - 2) * i / 5.0F);
			gr.fill(tx, y + 2, tx + 1, y + 7, 0x50000000);
		}
		// pastille d'état
		int dx = x + BAR_W + 5 + font.width(g.amount()) + 8;
		gr.fill(dx + 1, y + 2, dx + 4, y + 7, 0xFF000000 | g.stateRgb());
		gr.fill(dx, y + 3, dx + 5, y + 6, 0xFF000000 | g.stateRgb());
	}

	@Override
	public void extractText(GuiGraphicsExtractor gr, Font font, int x, int y) {
		int ax = x + BAR_W + 5;
		gr.text(font, g.amount(), ax, y, 0xFFF2F8FF, true);
		int sx = ax + font.width(g.amount()) + 8 + 8;
		gr.text(font, state, sx, y, 0xFF000000 | g.stateRgb(), true);
		if (cooldown != null) {
			gr.text(font, cooldown, sx + font.width(state) + 8, y, 0xFFFF8A7A, true);
		}
	}

	private static int lighten(int rgb) {
		return mix(rgb, 0xFFFFFF, 0.35F);
	}

	private static int darken(int rgb) {
		return mix(rgb, 0x000000, 0.3F);
	}

	private static int mix(int a, int b, float t) {
		int r = Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
		int gg = Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
		int bl = Math.round((a & 255) * (1 - t) + (b & 255) * t);
		return r << 16 | gg << 8 | bl;
	}
}
