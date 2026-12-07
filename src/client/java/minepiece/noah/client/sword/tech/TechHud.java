package minepiece.noah.client.sword.tech;

import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.MinePiece;
import minepiece.noah.client.AbilityKeys;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.sword.DrawState;
import minepiece.noah.sword.SwordGear;
import minepiece.noah.sword.SwordStyle;
import minepiece.noah.sword.tech.SwordSkills;
import minepiece.noah.sword.tech.SwordTechs;
import minepiece.noah.sword.tech.TechData;
import minepiece.noah.sword.tech.TechDef;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.world.entity.player.Player;

/**
 * Barre des techniques d'épéiste, à droite de la barre d'inventaire : les 4 techniques équipées du style en cours (style
 * dégainé, sinon celui choisi dans la fenêtre des sabres), avec leur touche, la recharge (voile qui descend, secondes) et
 * l'endurance. Grisée quand les sabres sont rangés et qu'un fruit garde les touches. La touche U ouvre la fenêtre des
 * techniques.
 */
public final class TechHud {
	private static final int SIZE = 18, GAP = 3;
	private static KeyMapping openKey;

	private TechHud() {}

	static KeyMapping openKey() {
		return openKey;
	}

	public static void init() {
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, MinePiece.id("sword_tech_hud"), TechHud::extract);
		openKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.minepiece.sword_techniques", InputConstants.KEY_U,
				KeyMapping.Category.register(MinePiece.id("sword_tech"))));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (openKey.consumeClick()) {
				if (mc.player != null && mc.gui.screen() == null) mc.gui.setScreen(new TechScreen(style(mc.player)));
			}
		});
	}

	/** Style dont les touches commandent les techniques : style dégainé, sinon celui choisi. */
	public static SwordStyle style(Player p) {
		DrawState st = SwordGear.state(p);
		SwordStyle s = st == DrawState.SHEATHED ? SwordGear.activeStyle(p) : SwordGear.draw(p).swordStyle();
		return s == null ? SwordGear.activeStyle(p) : s;
	}

	/** La barre est affichée (sabres équipés, au moins une technique sur une touche du style en cours). */
	public static boolean visible(Player p) {
		if (p == null || SwordGear.slots(p).count() == 0) return false;
		SwordStyle s = style(p);
		if (s == null || !SwordSkills.styleOpen(p, s)) return false;
		TechData.Skills skills = SwordSkills.get(p);
		for (int k = 0; k < TechData.SLOTS; k++) if (!skills.slot(s, k).isEmpty()) return true;
		return false;
	}

	private static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		Player p = mc.player;
		if (!visible(p) || minepiece.noah.client.cinematic.CinematicCamera.hidesHud()) return;
		SwordStyle s = style(p);
		boolean idle = SwordGear.state(p) == DrawState.SHEATHED && p.getAttached(ModAttachments.FRUIT) != null;
		TechData.Skills skills = SwordSkills.get(p);
		Font font = mc.font;
		int x0 = g.guiWidth() / 2 + 91 + 30, y = g.guiHeight() - 2 - SIZE - 10;
		int total = TechData.SLOTS * SIZE + (TechData.SLOTS - 1) * GAP;
		// style et maîtrise, endurance
		String head = s.displayName + " · Nv " + skills.level(s);
		g.text(font, head, x0, y - 20, idle ? 0xFF7A8494 : 0xFFF5D76E, true);
		float st = SwordSkills.stamina(p) / TechData.STAMINA_MAX;
		g.fill(x0, y - 9, x0 + total, y - 6, 0xAA0A0E16);
		g.fill(x0, y - 9, x0 + Math.round(total * st), y - 6, st < 0.25F ? 0xFFE0703A : 0xFF9FD86A);
		for (int k = 0; k < TechData.SLOTS; k++) {
			int x = x0 + k * (SIZE + GAP);
			TechDef t = SwordTechs.get(skills.slot(s, k));
			g.fill(x, y, x + SIZE, y + SIZE, 0xCC0A1620);
			if (t != null) {
				g.blit(RenderPipelines.GUI_TEXTURED, t.icon(), x + 1, y + 1, 0, 0, 16, 16, 64, 64, 64, 64);
				float cd = TechClient.cooldown(t.id());
				if (cd > 0) {
					int h = Math.round((SIZE - 2) * cd);
					g.fill(x + 1, y + 1, x + SIZE - 1, y + 1 + h, 0xAA000000);
					g.fill(x + 1, y + 1 + h, x + SIZE - 1, y + SIZE - 1, 0x55000000);
					float sec = TechClient.cooldownSeconds(t.id());
					String txt = sec >= 10 ? String.valueOf(Math.round(sec)) : String.format(Locale.ROOT, "%.1f", sec);
					g.text(font, txt, x + (SIZE - font.width(txt)) / 2, y + (SIZE - 8) / 2, 0xFFFFFFFF, true);
				} else if (t.stamina() > SwordSkills.stamina(p)) {
					g.fill(x + 1, y + 1, x + SIZE - 1, y + SIZE - 1, 0x66301008);
				}
			}
			if (idle) g.fill(x, y, x + SIZE, y + SIZE, 0x88000000);
			g.outline(x, y, SIZE, SIZE, t != null && TechClient.cooldown(t.id()) <= 0 && !idle ? 0xFFE2B33C : 0xFF3A4A56);
			String key = k == 3 ? AbilityKeys.formLabel() : AbilityKeys.label(k);
			g.text(font, key, x + (SIZE - font.width(key)) / 2, y + SIZE + 1, idle ? 0xFF6A7484 : 0xFFF5D76E, true);
		}
	}
}
