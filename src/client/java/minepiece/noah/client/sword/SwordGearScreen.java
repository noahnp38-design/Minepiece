package minepiece.noah.client.sword;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.MinePiece;
import minepiece.noah.sword.SwordData;
import minepiece.noah.sword.SwordGear;
import minepiece.noah.sword.SwordGearMenu;
import minepiece.noah.sword.SwordProfiles;
import minepiece.noah.sword.SwordStyle;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Fenêtre d'équipement des sabres (onglet « Sabres » de l'inventaire, menu SwordGearMenu) :
 *  - à gauche, le personnage en 3D avec sa ceinture et ses fourreaux (vu de 3/4 côté hanche gauche ; la souris au-dessus
 *    le fait tourner) ;
 *  - au milieu, les trois emplacements (principal = main droite, secondaire = main gauche, troisième = bouche) ;
 *  - à droite, la fiche de chaque sabre : nom (couleur de rareté), dégâts, vitesse, solidité, et son état (au fourreau,
 *    en main, dans la bouche) ; bouton × pour le rendre à l'inventaire ;
 *  - en bas, le style (Ittoryu, Nitoryu, Santoryu ou automatique) : un style non appris, sans assez de sabres, ou refusé
 *    par un sabre (Yoru : un seul sabre) est grisé, la raison s'affiche au survol.
 * Tout est verrouillé (cadenas) tant que les sabres ne sont pas rangés. Le serveur vérifie chaque clic.
 * Fonds : tools/MakeSwordGearGui.java.
 */
public class SwordGearScreen extends AbstractContainerScreen<SwordGearMenu> {
	private static final Identifier TEXTURE = MinePiece.id("textures/gui/container/sword_equipment_gui.png");
	private static final Identifier SLOT = MinePiece.id("textures/gui/container/sword_slot.png");
	private static final int W = 214, H = 206;
	private static final int[] PREVIEW = {7, 18, 89, 102};
	private static final int INFO_X = 128, INFO_R = 205;
	private static final int TAB_Y = 105, TAB_W = 47, TAB_H = 12;
	private static final int[] TAB_X = {8, 58, 108, 158};
	private static final int CROSS_X = 116;
	/** Bouton « Techniques » (fenêtre des techniques d'épéiste, aussi touche U), en haut à droite. */
	private static final int TECH_X = 150, TECH_Y = 4, TECH_W = 57, TECH_H = 11;
	private static final String[] SLOT_NAMES = {"gui.minepiece.sword.slot.main", "gui.minepiece.sword.slot.off", "gui.minepiece.sword.slot.mouth"};

	public SwordGearScreen(SwordGearMenu menu, Inventory inv, Component title) {
		super(menu, inv, title, W, H);
		this.titleLabelX = 8;
		this.titleLabelY = 6;
		this.inventoryLabelY = 10_000;   // pas de titre « Inventaire » (le filet d'or sépare)
	}

	private Player player() {
		return this.minecraft.player;
	}

	// ------------------------------------------------------------------ dessin

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		super.extractBackground(g, mouseX, mouseY, partialTick);
		g.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, leftPos, topPos, 0, 0, W, H, 256, 256);
		Player p = player();
		if (p == null) return;
		SwordData.Slots slots = SwordGear.slots(p);
		int held = SwordGear.drawnSwords(p).size();
		for (int i = 0; i < SwordData.SLOT_COUNT; i++) {
			int x = leftPos + SwordGearMenu.SLOT_POS[i][0] - 1, y = topPos + SwordGearMenu.SLOT_POS[i][1] - 1;
			ItemStack s = slots.get(i);
			boolean out = !s.isEmpty() && rank(slots, i) < held;
			g.blit(RenderPipelines.GUI_TEXTURED, SLOT, x, y, out ? 18 : 0, 0, 18, 18, 64, 32);
			if (s.isEmpty()) g.blit(RenderPipelines.GUI_TEXTURED, SLOT, x + 1, y + 1, 36, 0, 16, 16, 64, 32);
		}
		preview(g, p, mouseX, mouseY);
	}

	/** Rang du sabre de l'emplacement i parmi les sabres équipés (0 = main droite, 1 = main gauche, 2 = bouche). */
	private static int rank(SwordData.Slots slots, int i) {
		int r = 0;
		for (int j = 0; j < i; j++) if (!slots.get(j).isEmpty()) r++;
		return r;
	}

	/** Le personnage, vu de 3/4 côté hanche gauche (fourreaux), ou tourné par la souris quand elle survole la vitrine. */
	private void preview(GuiGraphicsExtractor g, Player p, int mouseX, int mouseY) {
		int x0 = leftPos + PREVIEW[0] + 1, y0 = topPos + PREVIEW[1] + 1, x1 = leftPos + PREVIEW[2], y1 = topPos + PREVIEW[3];
		float yaw = 40.0F, pitch = 0.0F;
		if (mouseX >= x0 && mouseX < x1 && mouseY >= y0 && mouseY < y1) {
			yaw = (mouseX - (x0 + x1) / 2.0F) / ((x1 - x0) / 2.0F) * 180.0F;
			pitch = Mth.clamp((mouseY - (y0 + y1) / 2.0F) / ((y1 - y0) / 2.0F), -1.0F, 1.0F) * 12.0F;
		}
		@SuppressWarnings("unchecked")
		EntityRenderer<Player, ?> renderer = (EntityRenderer<Player, ?>) this.minecraft.getEntityRenderDispatcher().getRenderer(p);
		EntityRenderState st = renderer.createRenderState(p, 1.0F);
		st.shadowPieces.clear();
		st.outlineColor = 0;
		if (st instanceof LivingEntityRenderState l) {
			l.bodyRot = 180.0F + yaw;
			l.yRot = 0.0F;
			l.xRot = -pitch;
			l.boundingBoxWidth /= l.scale;
			l.boundingBoxHeight /= l.scale;
			l.scale = 1.0F;
		}
		Quaternionf rot = new Quaternionf().rotateZ((float) Math.PI);
		Quaternionf cam = new Quaternionf().rotateX(pitch * Mth.DEG_TO_RAD);
		rot.mul(cam);
		Vector3f translation = new Vector3f(0.0F, st.boundingBoxHeight / 2.0F + 0.0625F, 0.0F);
		g.entity(st, 36.0F, translation, rot, cam, x0, y0, x1, y1);
	}

	@Override
	protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		g.text(this.font, this.title, this.titleLabelX, this.titleLabelY, 0xFFF3DE8A, true);
		Player p = player();
		if (p == null) return;
		SwordData.Slots slots = SwordGear.slots(p);
		boolean locked = SwordGear.locked(p);
		List<ItemStack> drawn = SwordGear.drawnSwords(p);
		int mx = mouseX - leftPos, my = mouseY - topPos;

		for (int i = 0; i < SwordData.SLOT_COUNT; i++) {
			int sy = SwordGearMenu.SLOT_POS[i][1];
			ItemStack s = slots.get(i);
			int y = sy - 2;
			if (s.isEmpty()) {
				g.text(this.font, Component.translatable(SLOT_NAMES[i]).withStyle(ChatFormatting.DARK_GRAY), INFO_X, y, 0xFF505050, false);
				small(g, Component.translatable("gui.minepiece.sword.empty"), INFO_X, y + 10, 0xFF6A6A6A);
				continue;
			}
			// nom, couleur de rareté, coupé à la largeur de la fiche
			FormattedCharSequence name = clip(s.getStyledHoverName(), INFO_R - INFO_X);
			g.text(this.font, name, INFO_X, y, 0xFFFFFFFF, true);
			small(g, Component.literal(stats(s)), INFO_X, y + 10, 0xFF303030);
			int r = rank(slots, i);
			Component status;
			int color;
			if (r < drawn.size()) {
				status = Component.translatable(r == 2 ? "gui.minepiece.sword.state.mouth" : r == 1 ? "gui.minepiece.sword.state.left" : "gui.minepiece.sword.state.right");
				color = 0xFF8A1A1A;
			} else if (SwordGear.state(p).transition()) {
				status = Component.translatable("gui.minepiece.sword.state.moving");
				color = 0xFF7A5A10;
			} else {
				status = Component.translatable(SwordProfiles.of(s).mount() == SwordProfiles.Mount.BACK
						? "gui.minepiece.sword.state.back" : "gui.minepiece.sword.state.sheathed");
				color = 0xFF2E5A2E;
			}
			small(g, Component.translatable(SLOT_NAMES[i]).append(" · ").append(status), INFO_X, y + 17, color);
			// bouton × (rendre à l'inventaire)
			if (!locked) {
				boolean hover = mx >= CROSS_X && mx < CROSS_X + 9 && my >= sy + 4 && my < sy + 13;
				g.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, CROSS_X, sy + 4, hover ? 202 : 192, 208, 9, 9, 256, 256);
				if (hover) g.setTooltipForNextFrame(this.font, Component.translatable("gui.minepiece.sword.unequip"), mouseX, mouseY);
			}
		}
		if (locked) {
			g.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, CROSS_X + 1, 20, 212, 208, 7, 9, 256, 256);
			if (mx >= CROSS_X && mx < CROSS_X + 9 && my >= 19 && my < 30) {
				g.setTooltipForNextFrame(this.font, Component.translatable("gui.minepiece.sword.locked"), mouseX, mouseY);
			}
		}
		tabs(g, p, slots, mx, my, mouseX, mouseY);
		techButton(g, mx, my, mouseX, mouseY);
	}

	private boolean overTech(int mx, int my) {
		return mx >= TECH_X && mx < TECH_X + TECH_W && my >= TECH_Y && my < TECH_Y + TECH_H;
	}

	private void techButton(GuiGraphicsExtractor g, int mx, int my, int mouseX, int mouseY) {
		boolean hover = overTech(mx, my);
		g.fill(TECH_X, TECH_Y, TECH_X + TECH_W, TECH_Y + TECH_H, hover ? 0xFF3A2A10 : 0xFF1E1A14);
		g.outline(TECH_X, TECH_Y, TECH_W, TECH_H, hover ? 0xFFF5D76E : 0xFFB08A2C);
		Component label = Component.translatable("gui.minepiece.sword.techniques");
		g.pose().pushMatrix();
		g.pose().translate(TECH_X + TECH_W / 2.0F, TECH_Y + 2.5F);
		g.pose().scale(0.75F, 0.75F);
		g.text(this.font, label, -this.font.width(label) / 2, 0, hover ? 0xFFFFF2B0 : 0xFFF3DE8A, false);
		g.pose().popMatrix();
		if (hover) g.setTooltipForNextFrame(this.font, Component.translatable("gui.minepiece.sword.techniques.tooltip"), mouseX, mouseY);
	}

	private void tabs(GuiGraphicsExtractor g, Player p, SwordData.Slots slots, int mx, int my, int mouseX, int mouseY) {
		int selected = SwordGear.mastery(p).selected();
		SwordStyle active = SwordGear.activeStyle(p);
		for (int t = 0; t < 4; t++) {
			SwordStyle style = t < 3 ? SwordStyle.values()[t] : null;
			Component reason = style == null ? null : unavailable(p, slots, style);
			boolean chosen = style == null ? SwordStyle.byId(selected) == null : selected == style.ordinal();
			boolean hover = mx >= TAB_X[t] && mx < TAB_X[t] + TAB_W && my >= TAB_Y && my < TAB_Y + TAB_H;
			int u = reason != null && !(style != null && SwordGear.knows(p, style)) ? 144 : chosen ? 96 : hover ? 48 : 0;
			g.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, TAB_X[t], TAB_Y, u, 208, TAB_W, TAB_H, 256, 256);
			Component label = style == null ? Component.translatable("gui.minepiece.sword.style.auto") : Component.literal(style.displayName);
			int color = u == 144 ? 0xFF606060 : chosen ? 0xFFF3DE8A : 0xFF2A2A2A;
			int w = this.font.width(label);
			g.text(this.font, label, TAB_X[t] + (TAB_W - w) / 2, TAB_Y + 2, color, false);
			if (style != null && style == active) {
				g.fill(TAB_X[t] + 3, TAB_Y + 5, TAB_X[t] + 5, TAB_Y + 7, chosen ? 0xFFF3DE8A : 0xFF8A1A1A);
			}
			if (hover) {
				List<Component> tip = new ArrayList<>();
				if (style == null) {
					tip.add(Component.translatable("gui.minepiece.sword.style.auto.tooltip"));
				} else {
					tip.add(Component.literal(style.displayName + " — " + style.description).withStyle(ChatFormatting.GOLD));
					tip.add(reason == null ? Component.translatable("gui.minepiece.sword.style.ready").withStyle(ChatFormatting.GREEN)
							: reason.copy().withStyle(ChatFormatting.RED));
				}
				g.setTooltipForNextFrame(this.font, tip, java.util.Optional.empty(), mouseX, mouseY);
			}
		}
	}

	/** Pourquoi ce style ne peut pas sortir maintenant (null s'il le peut). */
	private static Component unavailable(Player p, SwordData.Slots slots, SwordStyle style) {
		if (!SwordGear.isSwordsman(p)) return Component.translatable("gui.minepiece.sword.need.swordsman");
		if (!SwordGear.knows(p, style)) return Component.translatable("gui.minepiece.sword.need.learn");
		if (slots.count() < style.swords) return Component.translatable("gui.minepiece.sword.need.count", style.swords);
		if (!SwordProfiles.styleAllowed(slots.held(style.swords), style)) return Component.translatable("gui.minepiece.sword.need.single");
		return null;
	}

	private FormattedCharSequence clip(Component c, int width) {
		if (this.font.width(c) <= width) return c.getVisualOrderText();
		return net.minecraft.locale.Language.getInstance().getVisualOrder(
				net.minecraft.network.chat.FormattedText.composite(this.font.substrByWidth(c, width - this.font.width("…")),
						net.minecraft.network.chat.FormattedText.of("…")));
	}

	/** Texte à 3/4 de la taille normale (fiches). */
	private void small(GuiGraphicsExtractor g, Component c, int x, int y, int color) {
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(0.75F, 0.75F);
		g.text(this.font, clip(c, (int) ((INFO_R - x) / 0.75F)), 0, 0, color, false);
		g.pose().popMatrix();
	}

	/** Dégâts (attaque totale), vitesse d'attaque, solidité restante (%). */
	private static String stats(ItemStack s) {
		double[] dmg = {1.0}, speed = {4.0};
		ItemAttributeModifiers mods = s.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
		mods.forEach(EquipmentSlot.MAINHAND, (attr, mod) -> {
			if (mod.operation() != AttributeModifier.Operation.ADD_VALUE) return;
			if (attr.equals(Attributes.ATTACK_DAMAGE)) dmg[0] += mod.amount();
			if (attr.equals(Attributes.ATTACK_SPEED)) speed[0] += mod.amount();
		});
		StringBuilder b = new StringBuilder();
		b.append("⚔ ").append(fmt(dmg[0])).append("  ⏱ ").append(fmt(speed[0]));
		if (s.isDamageableItem()) {
			b.append("  ♦ ").append(Math.round(100.0 * (s.getMaxDamage() - s.getDamageValue()) / Math.max(1, s.getMaxDamage()))).append('%');
		}
		return b.toString();
	}

	private static String fmt(double v) {
		return Math.abs(v - Math.rint(v)) < 0.05 ? String.valueOf((long) Math.rint(v)) : String.format(Locale.ROOT, "%.1f", v);
	}

	// ------------------------------------------------------------------ clics

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && player() != null) {
			int mx = (int) event.x() - leftPos, my = (int) event.y() - topPos;
			if (overTech(mx, my)) {
				this.minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
						net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0F));
				this.minecraft.gui.setScreen(new minepiece.noah.client.sword.tech.TechScreen(minepiece.noah.client.sword.tech.TechHud.style(player())));
				return true;
			}
			SwordData.Slots slots = SwordGear.slots(player());
			if (!SwordGear.locked(player())) {
				for (int i = 0; i < SwordData.SLOT_COUNT; i++) {
					int sy = SwordGearMenu.SLOT_POS[i][1];
					if (!slots.get(i).isEmpty() && mx >= CROSS_X && mx < CROSS_X + 9 && my >= sy + 4 && my < sy + 13) {
						button(SwordGearMenu.BUTTON_UNEQUIP + i);
						return true;
					}
				}
			}
			for (int t = 0; t < 4; t++) {
				if (mx >= TAB_X[t] && mx < TAB_X[t] + TAB_W && my >= TAB_Y && my < TAB_Y + TAB_H) {
					SwordStyle style = t < 3 ? SwordStyle.values()[t] : null;
					if (style == null) {
						button(SwordGearMenu.BUTTON_AUTO);
					} else if (SwordGear.knows(player(), style)) {
						button(SwordGearMenu.BUTTON_STYLE + style.ordinal());
					}
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	private void button(int id) {
		this.minecraft.gameMode.handleInventoryButtonClick(this.menu.containerId, id);
		this.minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
				net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0F));
	}
}
