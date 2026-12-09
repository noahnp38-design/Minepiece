package minepiece.noah.client.dial;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.dial.DialGear;
import minepiece.noah.dial.DialGearMenu;
import minepiece.noah.dial.DialSource;
import minepiece.noah.dial.DialType;
import minepiece.noah.dial.Dials;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Fenêtre des Dials (bouton « Dials » de l'inventaire, commande /dial) : deux emplacements, chacun lié à sa touche (Y et
 * I par défaut). Sous chaque emplacement : la jauge d'énergie et la recharge ; bouton × pour rendre le Dial à
 * l'inventaire. Un Dial en pleine action est verrouillé. Le serveur vérifie chaque clic (DialGearMenu).
 */
public class DialGearScreen extends AbstractContainerScreen<DialGearMenu> {
	private static final int W = 176, H = 166;
	private static final int SKY_TOP = 0xFFBFE3FF, SKY_BOTTOM = 0xFFE9F5FF, PANEL = 0xFFC6C6C6;

	public DialGearScreen(DialGearMenu menu, Inventory inv, Component title) {
		super(menu, inv, title, W, H);
		this.titleLabelX = 8;
		this.titleLabelY = 6;
		this.inventoryLabelX = 8;
		this.inventoryLabelY = DialGearMenu.INV_Y - 11;
	}

	private Player player() {
		return this.minecraft.player;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		super.extractBackground(g, mouseX, mouseY, partialTick);
		int x = leftPos, y = topPos;
		// cadre façon Minecraft
		g.fill(x, y, x + W, y + H, 0xFF000000);
		g.fill(x + 1, y + 1, x + W - 1, y + H - 1, PANEL);
		g.fill(x + 1, y + 1, x + W - 2, y + 3, 0xFFFFFFFF);
		g.fill(x + 1, y + 1, x + 3, y + H - 2, 0xFFFFFFFF);
		g.fill(x + 3, y + H - 3, x + W - 1, y + H - 1, 0xFF555555);
		g.fill(x + W - 3, y + 3, x + W - 1, y + H - 1, 0xFF555555);
		// bandeau « ciel » (îles célestes) derrière les deux emplacements
		g.fillGradient(x + 7, y + 17, x + W - 7, y + 70, SKY_TOP, SKY_BOTTOM);
		g.outline(x + 7, y + 17, W - 14, 53, 0xFF8FA9C4);
		cloud(g, x + 18, y + 54, 0xC0FFFFFF);
		cloud(g, x + 128, y + 26, 0xA0FFFFFF);
		cloud(g, x + 140, y + 56, 0x90FFFFFF);
		for (int i = 0; i < DialGear.SLOT_COUNT; i++) {
			slotFrame(g, x + DialGearMenu.SLOT_POS[i][0] - 1, y + DialGearMenu.SLOT_POS[i][1] - 1, true);
		}
		for (int r = 0; r < 3; r++) {
			for (int c = 0; c < 9; c++) {
				slotFrame(g, x + DialGearMenu.INV_X + c * 18 - 1, y + DialGearMenu.INV_Y + r * 18 - 1, false);
			}
		}
		for (int c = 0; c < 9; c++) {
			slotFrame(g, x + DialGearMenu.INV_X + c * 18 - 1, y + DialGearMenu.INV_Y + 58 - 1, false);
		}
	}

	private static void cloud(GuiGraphicsExtractor g, int x, int y, int color) {
		g.fill(x + 3, y, x + 13, y + 3, color);
		g.fill(x, y + 3, x + 18, y + 6, color);
		g.fill(x + 6, y - 2, x + 10, y, color);
	}

	private static void slotFrame(GuiGraphicsExtractor g, int x, int y, boolean dial) {
		g.fill(x, y, x + 18, y + 18, 0xFF373737);
		g.fill(x + 1, y + 1, x + 18, y + 18, 0xFFFFFFFF);
		g.fill(x + 1, y + 1, x + 17, y + 17, dial ? 0xFF7E93A8 : 0xFF8B8B8B);
	}

	@Override
	protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		g.text(this.font, this.title, this.titleLabelX, this.titleLabelY, 0xFF404040, false);
		g.text(this.font, this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, 0xFF404040, false);
		Player p = player();
		if (p == null) {
			return;
		}
		long now = p.level().getGameTime();
		int mx = mouseX - leftPos, my = mouseY - topPos;
		DialGear.Slots slots = DialGear.slots(p);
		for (int i = 0; i < DialGear.SLOT_COUNT; i++) {
			int sx = DialGearMenu.SLOT_POS[i][0], sy = DialGearMenu.SLOT_POS[i][1];
			// touche au-dessus de l'emplacement
			String key = "[" + DialClient.keyLabel(i) + "]";
			g.text(this.font, key, sx + 8 - this.font.width(key) / 2, sy - 11, 0xFF2F4C6B, false);
			ItemStack s = slots.get(i);
			if (s.isEmpty()) {
				small(g, Component.translatable("gui.minepiece.dial.slot_empty"), sx + 8, sy + 19, 0xFF5A6A7A);
				continue;
			}
			DialType t = Dials.type(s);
			if (t == null) {
				continue;
			}
			// jauge d'énergie sous l'emplacement
			float fill = Dials.fill(s);
			int gx = sx - 3, gy = sy + 19, gw = 22;
			g.fill(gx, gy, gx + gw, gy + 3, 0xFF1C2630);
			g.fill(gx + 1, gy + 1, gx + 1 + Math.round((gw - 2) * fill), gy + 2, 0xFF000000 | t.glow);
			long cd = Dials.cooldownLeft(s, now);
			if (cd > 0) {
				small(g, Component.literal(String.format(java.util.Locale.ROOT, "%.1fs", cd / 20.0F)), sx + 8, sy + 24, 0xFF8A3A1A);
			} else {
				small(g, Component.translatable(Dials.state(s, now).key()), sx + 8, sy + 24, 0xFF2E4A2E);
			}
			// × pour rendre le Dial à l'inventaire (verrouillé pendant une action)
			DialGear.Action act = DialGear.action(p);
			boolean busy = act != null && act.source() == DialSource.ofSlot(i).ordinal();
			int cx = sx + 17, cy = sy - 3;
			if (!busy) {
				boolean hover = mx >= cx && mx < cx + 7 && my >= cy && my < cy + 7;
				g.fill(cx, cy, cx + 7, cy + 7, hover ? 0xFFB03A2A : 0xFF6A2A22);
				g.text(this.font, "×", cx + 1, cy - 1, 0xFFFFFFFF, false);
				if (hover) {
					g.setTooltipForNextFrame(this.font, Component.translatable("gui.minepiece.dial.unequip"), mouseX, mouseY);
				}
			}
		}
		// aide en bas du bandeau
		small(g, Component.translatable("gui.minepiece.dial.help"), W / 2, 63, 0xFF3A5670);
	}

	/** Texte centré à 2/3 de la taille normale. */
	private void small(GuiGraphicsExtractor g, Component c, int cx, int y, int color) {
		g.pose().pushMatrix();
		g.pose().translate(cx, y);
		g.pose().scale(0.66F, 0.66F);
		g.text(this.font, c, -this.font.width(c) / 2, 0, color, false);
		g.pose().popMatrix();
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && player() != null) {
			int mx = (int) event.x() - leftPos, my = (int) event.y() - topPos;
			DialGear.Slots slots = DialGear.slots(player());
			for (int i = 0; i < DialGear.SLOT_COUNT; i++) {
				int cx = DialGearMenu.SLOT_POS[i][0] + 17, cy = DialGearMenu.SLOT_POS[i][1] - 3;
				if (!slots.get(i).isEmpty() && mx >= cx && mx < cx + 7 && my >= cy && my < cy + 7) {
					this.minecraft.gameMode.handleInventoryButtonClick(this.menu.containerId, i);
					this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}
}
