package minepiece.noah.client.sword.tech;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.client.AbilityKeys;
import minepiece.noah.client.UiUtil;
import minepiece.noah.sword.SwordGear;
import minepiece.noah.sword.SwordStyle;
import minepiece.noah.sword.SwordTechniques;
import minepiece.noah.sword.tech.SwordSkills;
import minepiece.noah.sword.tech.SwordTechs;
import minepiece.noah.sword.tech.TechData;
import minepiece.noah.sword.tech.TechDef;
import minepiece.noah.sword.tech.TechNet;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Player;

/**
 * Fenêtre des techniques d'épéiste (touche U, ou bouton « Techniques » de la fenêtre des sabres) :
 *  - un onglet par style (Ittoryu, Nitoryu, Santoryu ; un style pas encore appris est grisé) ;
 *  - la maîtrise du style (niveau sur 100, expérience vers le niveau suivant) ;
 *  - les 10 techniques du style : icône, verrou et niveau requis, touche si elle est équipée, recharge en cours ;
 *  - la fiche de la technique choisie : description, dégâts estimés avec les sabres équipés, recharge, endurance,
 *    portée, sabres requis, Haki, état ;
 *  - les 4 touches (W X C V) du style : clic sur une technique puis sur une touche pour l'équiper, clic droit pour la
 *    retirer. Le serveur vérifie tout (TechNet.LoadoutPayload).
 */
public class TechScreen extends Screen {
	private static final int W = 300, H = 240;
	private static final int GRID_X = 12, GRID_Y = 66, CELL = 28;
	private static final int INFO_X = 160, INFO_R = 288;
	private static final int SLOT_Y = 196, SLOT_X = 20, SLOT_STEP = 30, SLOT = 24;

	private SwordStyle style;
	private String selected;

	public TechScreen(SwordStyle initial) {
		super(Component.translatable("gui.minepiece.sword_tech.title"));
		this.style = initial == null ? SwordStyle.ITTORYU : initial;
	}

	private int px() {
		return (this.width - W) / 2;
	}

	private int py() {
		return (this.height - H) / 2;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** La touche qui ouvre la fenêtre (U) la referme aussi. */
	@Override
	public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
		if (TechHud.openKey() != null && TechHud.openKey().matches(event)) {
			this.onClose();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {}

	private static String keyLabel(int k) {
		return k == 3 ? AbilityKeys.formLabel() : AbilityKeys.label(k);
	}

	// ------------------------------------------------------------------ dessin

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		Player p = this.minecraft.player;
		int px = px(), py = py();
		g.fillGradient(0, 0, this.width, this.height, 0xC0101A28, 0xE0050A12);
		g.fill(px, py, px + W, py + H, 0xF0141824);
		g.outline(px, py, W, H, UiUtil.GOLD);
		g.outline(px + 3, py + 3, W - 6, H - 6, 0xFF6E5418);
		UiUtil.centered(g, this.font, this.title.getString(), px + W / 2, py + 9, UiUtil.GOLD_LIGHT, true);
		super.extractRenderState(g, mx, my, delta);
		if (p == null) return;
		TechData.Skills skills = SwordSkills.get(p);

		// onglets
		for (SwordStyle s : SwordStyle.values()) {
			int tx = px + 12 + s.ordinal() * 94, ty = py + 22;
			boolean open = SwordSkills.styleOpen(p, s), on = s == this.style;
			g.fill(tx, ty, tx + 88, ty + 15, on ? 0xFF2A2414 : 0xFF1A1E2A);
			g.outline(tx, ty, 88, 15, on ? UiUtil.GOLD : 0xFF3A4252);
			String label = s.displayName + " (" + s.swords + ")";
			UiUtil.centered(g, this.font, label, tx + 44, ty + 4, open ? (on ? UiUtil.GOLD_LIGHT : UiUtil.TEXT) : 0xFF5A6270, false);
			if (UiUtil.inside(mx, my, tx, ty, 88, 15) && !open) {
				g.setTooltipForNextFrame(Component.translatable("gui.minepiece.sword_tech.style_locked", s.displayName), mx, my);
			}
		}

		// maîtrise
		int level = skills.level(this.style), xp = skills.xp(this.style);
		int from = TechData.xpFor(level), need = TechData.xpToNext(level);
		float frac = level >= TechData.MAX_LEVEL ? 1.0F : Math.min(1.0F, (xp - from) / (float) need);
		String mastery = Component.translatable("gui.minepiece.sword_tech.mastery", level, TechData.MAX_LEVEL).getString();
		g.text(this.font, mastery, px + 12, py + 44, UiUtil.TEXT, true);
		int bx = px + 12 + this.font.width(mastery) + 8, bw = px + W - 14 - bx;
		g.fill(bx, py + 46, bx + bw, py + 51, 0xFF0A0E16);
		g.fill(bx, py + 46, bx + Math.round(bw * frac), py + 51, UiUtil.GOLD);
		g.outline(bx - 1, py + 45, bw + 2, 7, 0xFF3A4252);
		if (UiUtil.inside(mx, my, bx, py + 44, bw, 9)) {
			g.setTooltipForNextFrame(Component.translatable("gui.minepiece.sword_tech.xp", xp - from, need), mx, my);
		}

		// grille des techniques
		List<TechDef> list = SwordTechs.of(this.style);
		TechDef hover = null;
		for (int i = 0; i < list.size() && i < 10; i++) {
			TechDef t = list.get(i);
			int cx = px + GRID_X + (i % 5) * CELL, cy = py + GRID_Y + (i / 5) * (CELL + 12);
			boolean unlocked = SwordSkills.unlocked(p, t);
			boolean sel = t.id().equals(this.selected);
			g.fill(cx, cy, cx + 24, cy + 24, 0xFF0C1018);
			g.blit(RenderPipelines.GUI_TEXTURED, t.icon(), cx + 1, cy + 1, 0, 0, 22, 22, 64, 64, 64, 64);
			if (!unlocked) {
				g.fill(cx + 1, cy + 1, cx + 23, cy + 23, 0xB0000000);
				UiUtil.centeredScaled(g, this.font, Component.translatable("gui.minepiece.sword_tech.lvl_short", t.level()).getString(), cx + 12, cy + 9, 0.75F,
						0xFFB8C0CC, true);
			} else {
				float cd = TechClient.cooldown(t.id());
				if (cd > 0) g.fill(cx + 1, cy + 1, cx + 23, cy + 1 + Math.round(22 * cd), 0x99000000);
			}
			g.outline(cx - 1, cy - 1, 26, 26, sel ? UiUtil.GOLD_LIGHT : t.ultimate() ? 0xFF9A3A2A : 0xFF3A4252);
			int key = equippedKey(skills, t);
			if (key >= 0) {
				String k = keyLabel(key);
				g.fill(cx + 15, cy + 15, cx + 25, cy + 25, 0xEE1A1408);
				UiUtil.centered(g, this.font, k, cx + 20, cy + 16, UiUtil.GOLD_LIGHT, false);
			}
			UiUtil.centeredScaled(g, this.font, shortName(t, CELL - 2, 0.5F), cx + 12, cy + 27, 0.5F, unlocked ? UiUtil.TEXT_DIM : 0xFF5A6270, false);
			if (UiUtil.inside(mx, my, cx, cy, 24, 24)) hover = t;
		}

		// fiche
		TechDef shown = hover != null ? hover : SwordTechs.get(this.selected);
		if (shown == null && !list.isEmpty()) shown = list.get(0);
		if (shown != null) info(g, p, skills, shown, px + INFO_X, py + 62);

		// touches
		g.text(this.font, Component.translatable("gui.minepiece.sword_tech.keys"), px + 12, py + SLOT_Y - 12, UiUtil.GOLD, true);
		for (int k = 0; k < TechData.SLOTS; k++) {
			int sx = px + SLOT_X + k * SLOT_STEP, sy = py + SLOT_Y;
			TechDef t = SwordTechs.get(skills.slot(this.style, k));
			g.fill(sx, sy, sx + SLOT, sy + SLOT, 0xFF0C1018);
			g.outline(sx - 1, sy - 1, SLOT + 2, SLOT + 2, UiUtil.inside(mx, my, sx, sy, SLOT, SLOT) ? UiUtil.GOLD_LIGHT : 0xFF6E5418);
			if (t != null) g.blit(RenderPipelines.GUI_TEXTURED, t.icon(), sx + 1, sy + 1, 0, 0, 22, 22, 64, 64, 64, 64);
			String key = keyLabel(k);
			// lettre de la touche dans le coin de l'emplacement (au centre s'il est vide) : rien ne dépasse sous les emplacements
			if (t == null) {
				UiUtil.centered(g, this.font, key, sx + SLOT / 2, sy + SLOT / 2 - 4, 0xFF8A7A50, false);
			} else {
				g.fill(sx, sy, sx + 9, sy + 9, 0xEE1A1408);
				UiUtil.centeredScaled(g, this.font, key, sx + 5, sy + 2, 0.75F, UiUtil.GOLD_LIGHT, false);
			}
			if (UiUtil.inside(mx, my, sx, sy, SLOT, SLOT)) {
				List<Component> tip = new ArrayList<>();
				tip.add(t == null ? Component.translatable("gui.minepiece.sword_tech.empty_key", key)
						: Component.translatableWithFallback(t.key(), t.name()).withStyle(ChatFormatting.GOLD));
				tip.add(Component.translatable(t == null ? "gui.minepiece.sword_tech.key_hint" : "gui.minepiece.sword_tech.key_remove")
						.withStyle(ChatFormatting.GRAY));
				g.setTooltipForNextFrame(this.font, tip, java.util.Optional.empty(), mx, my);
			}
		}
		// endurance
		float st = SwordSkills.stamina(p) / TechData.STAMINA_MAX;
		int ex = px + SLOT_X + 4 * SLOT_STEP + 6, ew = px + W - 14 - ex;
		g.text(this.font, Component.translatable("gui.minepiece.sword_tech.stamina"), ex, py + SLOT_Y + 2, UiUtil.TEXT_DIM, false);
		g.fill(ex, py + SLOT_Y + 13, ex + ew, py + SLOT_Y + 17, 0xFF0A0E16);
		g.fill(ex, py + SLOT_Y + 13, ex + Math.round(ew * st), py + SLOT_Y + 17, 0xFF9FD86A);
		// aide : coupée en deux lignes au besoin pour rester dans le cadre
		List<FormattedCharSequence> help = this.font.split(Component.translatable("gui.minepiece.sword_tech.help"), (int) ((W - 24) / 0.6F));
		int hy = py + H - (help.size() > 1 ? 17 : 10);
		for (int i = 0; i < help.size() && i < 2; i++) {
			g.pose().pushMatrix();
			g.pose().translate(px + 12, hy + i * 7);
			g.pose().scale(0.6F, 0.6F);
			g.text(this.font, help.get(i), 0, 0, 0xFF6A7484, false);
			g.pose().popMatrix();
		}
	}

	private static int equippedKey(TechData.Skills skills, TechDef t) {
		for (int k = 0; k < TechData.SLOTS; k++) if (skills.slot(t.style(), k).equals(t.id())) return k;
		return -1;
	}

	/** Nom raccourci pour tenir sous l'icône (largeur max en pixels de l'écran, à l'échelle scale). */
	private String shortName(TechDef t, int max, float scale) {
		String n = Component.translatableWithFallback(t.key(), t.name()).getString();
		if (this.font.width(n) * scale <= max) return n;
		while (n.length() > 1 && this.font.width(n + ".") * scale > max) n = n.substring(0, n.length() - 1).stripTrailing();
		return n + ".";
	}

	/** Fiche d'une technique, en colonne à droite de la grille. */
	private void info(GuiGraphicsExtractor g, Player p, TechData.Skills skills, TechDef t, int x, int y) {
		int w = INFO_R - INFO_X;
		Component name = Component.translatableWithFallback(t.key(), t.name());
		for (FormattedCharSequence line : this.font.split(name, w)) {
			g.text(this.font, line, x, y, UiUtil.GOLD_LIGHT, true);
			y += 10;
		}
		String kind = t.style().displayName + (t.ultimate() ? " · " + Component.translatable("gui.minepiece.sword_tech.ultimate").getString() : "")
				+ (t.iai() ? " · Iai" : "");
		UiUtil.scaled(g, this.font, kind, x, y, 0.75F, t.ultimate() ? 0xFFE07A5A : UiUtil.TEXT_DIM, false);
		y += 9;
		Component desc = Component.translatableWithFallback(t.key() + ".desc", "");
		List<FormattedCharSequence> lines = this.font.split(desc, (int) (w / 0.75F));
		for (int i = 0; i < lines.size() && i < 6; i++) {
			g.pose().pushMatrix();
			g.pose().translate(x, y);
			g.pose().scale(0.75F, 0.75F);
			g.text(this.font, lines.get(i), 0, 0, 0xFFC8D0DC, false);
			g.pose().popMatrix();
			y += 7;
		}
		y += 3;
		int lvl = skills.level(t.style());
		float est = estimate(p, t, lvl);
		stat(g, x, y, "gui.minepiece.sword_tech.damage", est > 0 ? String.format(Locale.ROOT, "≈ %.0f", est) : "—");
		stat(g, x, y += 8, "gui.minepiece.sword_tech.cooldown", String.format(Locale.ROOT, "%.1f s", t.cooldown() / 20.0F));
		stat(g, x, y += 8, "gui.minepiece.sword_tech.cost", String.format(Locale.ROOT, "%.0f", t.stamina()));
		stat(g, x, y += 8, "gui.minepiece.sword_tech.range", String.format(Locale.ROOT, "%.0f", t.range()));
		stat(g, x, y += 8, "gui.minepiece.sword_tech.swords", String.valueOf(t.swords()));
		stat(g, x, y += 8, "gui.minepiece.sword_tech.level", String.valueOf(t.level()));
		String haki = switch (t.haki().require()) {
			case ARMAMENT -> Component.translatable("gui.minepiece.sword_tech.haki.armament").getString();
			case KING -> Component.translatable("gui.minepiece.sword_tech.haki.king").getString();
			default -> Component.translatable("gui.minepiece.sword_tech.haki.none").getString();
		};
		stat(g, x, y += 8, "gui.minepiece.sword_tech.haki", haki);
		y += 10;
		Component status;
		if (!SwordSkills.styleOpen(p, t.style())) status = Component.translatable("gui.minepiece.sword_tech.status.style").withStyle(ChatFormatting.RED);
		else if (lvl < t.level()) status = Component.translatable("gui.minepiece.sword_tech.status.level", t.level()).withStyle(ChatFormatting.RED);
		else if (TechClient.cooldownSeconds(t.id()) > 0)
			status = Component.translatable("gui.minepiece.sword_tech.status.cooldown", String.format(Locale.ROOT, "%.1f", TechClient.cooldownSeconds(t.id())))
					.withStyle(ChatFormatting.YELLOW);
		else status = Component.translatable("gui.minepiece.sword_tech.status.ready").withStyle(ChatFormatting.GREEN);
		UiUtil.scaled(g, this.font, status.getString(), x, y, 0.75F, status.getStyle().getColor() == null ? UiUtil.TEXT
				: 0xFF000000 | status.getStyle().getColor().getValue(), false);
	}

	/** Ligne « libellé  valeur » de la fiche ; une valeur trop longue est réduite pour ne pas sortir du cadre. */
	private void stat(GuiGraphicsExtractor g, int x, int y, String key, String value) {
		String label = Component.translatable(key).getString();
		UiUtil.scaled(g, this.font, label, x, y, 0.75F, UiUtil.TEXT_DIM, false);
		int off = Math.max(56, Math.round(this.font.width(label) * 0.75F) + 4);
		float scale = Math.min(0.75F, (INFO_R - INFO_X - off) / (float) Math.max(1, this.font.width(value)));
		UiUtil.scaled(g, this.font, value, x + off, y + (0.75F - scale) * 4, scale, UiUtil.TEXT, false);
	}

	/** Dégâts totaux estimés (tous les coups et tirs) avec les sabres équipés et la maîtrise actuelle. */
	static float estimate(Player p, TechDef t, int level) {
		float base = SwordTechniques.damage(SwordGear.slots(p).held(t.swords()), t.damage());
		float coef = 0;
		for (TechDef.Hit h : t.hits()) coef += h.coef() * Math.max(1, h.repeat());
		for (TechDef.Shot s : t.shots()) coef += s.coef() * Math.max(1, s.count()) * (s.life() > 0 ? Math.max(1, s.life() / 10) : 1);
		return base * coef * (1.0F + SwordSkills.DAMAGE_PER_LEVEL * (level - 1));
	}

	// ------------------------------------------------------------------ clics

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		Player p = this.minecraft.player;
		if (p == null) return super.mouseClicked(event, doubleClick);
		int mx = (int) event.x(), my = (int) event.y(), px = px(), py = py();
		boolean left = event.button() == InputConstants.MOUSE_BUTTON_LEFT, right = event.button() == InputConstants.MOUSE_BUTTON_RIGHT;
		for (SwordStyle s : SwordStyle.values()) {
			int tx = px + 12 + s.ordinal() * 94, ty = py + 22;
			if (left && UiUtil.inside(mx, my, tx, ty, 88, 15)) {
				this.style = s;
				this.selected = null;
				click();
				return true;
			}
		}
		List<TechDef> list = SwordTechs.of(this.style);
		for (int i = 0; i < list.size() && i < 10; i++) {
			int cx = px + GRID_X + (i % 5) * CELL, cy = py + GRID_Y + (i / 5) * (CELL + 12);
			if (UiUtil.inside(mx, my, cx, cy, 24, 24)) {
				TechDef t = list.get(i);
				this.selected = t.id();
				// Maj + clic : équipe directement sur la première touche libre
				if (left && event.hasShiftDown() && SwordSkills.unlocked(p, t)) {
					TechData.Skills skills = SwordSkills.get(p);
					for (int k = 0; k < TechData.SLOTS; k++) {
						if (skills.slot(this.style, k).isEmpty()) {
							send(k, t.id());
							break;
						}
					}
				}
				click();
				return true;
			}
		}
		for (int k = 0; k < TechData.SLOTS; k++) {
			int sx = px + SLOT_X + k * SLOT_STEP, sy = py + SLOT_Y;
			if (!UiUtil.inside(mx, my, sx, sy, SLOT, SLOT)) continue;
			if (right) {
				send(k, "");
			} else if (left) {
				TechDef t = SwordTechs.get(this.selected);
				if (t != null && t.style() == this.style && SwordSkills.unlocked(p, t)) {
					send(k, t.id());
				} else if (t != null && !SwordSkills.unlocked(p, t)) {
					p.sendOverlayMessage(Component.translatable("gui.minepiece.sword_tech.status.level", t.level()).withStyle(ChatFormatting.RED));
				} else {
					String cur = SwordSkills.get(p).slot(this.style, k);
					if (!cur.isEmpty()) this.selected = cur;
				}
			}
			click();
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	private void send(int slot, String id) {
		ClientPlayNetworking.send(new TechNet.LoadoutPayload(this.style.ordinal(), slot, id));
	}

	private void click() {
		this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
	}
}
