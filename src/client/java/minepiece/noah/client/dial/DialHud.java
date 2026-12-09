package minepiece.noah.client.dial;

import minepiece.noah.client.cinematic.CinematicCamera;
import minepiece.noah.dial.DialGear;
import minepiece.noah.dial.DialType;
import minepiece.noah.dial.Dials;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * HUD des Dials : les deux emplacements à droite de la barre d'objets (icône, jauge d'énergie, voile de recharge,
 * touche), affichés seulement si un Dial est équipé ; et l'éblouissement du Flash Dial (voile blanc qui s'efface,
 * très atténué si les flashs sont réduits dans le menu Confort).
 */
public final class DialHud {
	private DialHud() {}

	static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		Player p = mc.player;
		if (p == null) {
			return;
		}
		float partial = delta.getGameTimeDeltaPartialTick(false);
		float dazzle = DialFx.dazzleAmount(partial);
		if (dazzle > 0.01F) {
			g.fill(0, 0, g.guiWidth(), g.guiHeight(), Math.round(Math.min(1.0F, dazzle) * 235) << 24 | 0xFFFDF0);
		}
		float flash = DialFx.screenFlash(partial);
		if (flash > 0.01F) {
			g.fill(0, 0, g.guiWidth(), g.guiHeight(), Math.round(Math.min(1.0F, flash) * 200) << 24 | 0xFFF4E8);
		}
		if (mc.gui.hud.isHidden() || p.isSpectator() || CinematicCamera.hidesHud()) {
			return;
		}
		DialGear.Slots slots = DialGear.slots(p);
		if (slots.count() == 0) {
			return;
		}
		// coin bas-droit de l'écran : la droite de la barre d'objets est déjà prise
		// par les HUD du Haki, des techniques d'épée et du Wado
		int x = g.guiWidth() - 4 - 22 - 24;
		int y = g.guiHeight() - 4 - 22;
		long now = p.level().getGameTime();
		for (int i = 0; i < DialGear.SLOT_COUNT; i++) {
			int bx = x + i * 24;
			ItemStack s = slots.get(i);
			g.fill(bx, y, bx + 22, y + 22, 0x90101820);
			g.outline(bx, y, 22, 22, s.isEmpty() ? 0x60FFFFFF : 0xC0BFE3FF);
			if (!s.isEmpty()) {
				g.item(p, s, bx + 3, y + 3, i);
				g.itemDecorations(mc.font, s, bx + 3, y + 3);
				DialType t = Dials.type(s);
				DialGear.Action a = DialGear.action(p);
				if (t != null && a != null && a.source() == 2 + i) {
					// action en cours : liseré de la couleur du Dial
					g.outline(bx - 1, y - 1, 24, 24, 0xFF000000 | t.glow);
				}
				if (Dials.cooldownLeft(s, now) > 0 && t != null) {
					long left = Dials.cooldownLeft(s, now);
					String sec = left >= 20 ? String.valueOf((left + 19) / 20) : String.format(java.util.Locale.ROOT, "%.1f", left / 20.0F);
					g.text(mc.font, sec, bx + 11 - mc.font.width(sec) / 2, y + 7, 0xFFFFFFFF, true);
				}
			}
			String key = DialClient.keyLabel(i);
			g.pose().pushMatrix();
			g.pose().translate(bx + 1, y - 7);
			g.pose().scale(0.75F, 0.75F);
			g.text(mc.font, key, 0, 0, 0xFFE6F2FF, true);
			g.pose().popMatrix();
		}
	}
}
