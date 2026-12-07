package minepiece.noah.client.quest;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.client.UiUtil;
import minepiece.noah.quest.Quest;
import minepiece.noah.quest.QuestNet;
import minepiece.noah.quest.Quests;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * Dialogue avec un PNJ de l'histoire : le personnage en 3D à gauche, son nom, la réplique qui s'écrit lettre par lettre
 * dans un cadre en bas de l'écran. Clic, Espace ou Entrée : réplique suivante (ou affiche la réplique entière).
 * Dernière réplique d'une proposition : la quête, ses récompenses et les boutons Accepter (Entrée) / Plus tard (Échap).
 * Le narrateur (entityId -1) parle sans personnage, en italique.
 */
public class DialogueScreen extends Screen {
	private static final int BOX_H = 74;
	private static final int GOLD = UiUtil.GOLD;
	private static final int PANEL = 0xE60C1624;
	private static final int PANEL_EDGE = 0xFF8A6A2A;
	/** Lettres par seconde. */
	private static final float SPEED = 55.0F;

	private final int entityId;
	private final String npc;
	private final List<String> lines;
	private final Quest offer;
	/**
	 * Proposition qui n'est pas une quête de l'histoire (épreuve de Zeff...) : son identifiant, ou null. Sa carte vient des
	 * textes story.minepiece.offer.&lt;id&gt;.kind / .title / .goal.N / .reward.N.
	 */
	private final String special;
	private int index;
	private long lineStart = System.currentTimeMillis();
	private boolean skipTyping;
	private final List<int[]> buttons = new ArrayList<>();

	public DialogueScreen(QuestNet.Dialogue d) {
		super(Component.literal("Dialogue"));
		this.entityId = d.entityId();
		this.npc = d.npc();
		List<String> all = new ArrayList<>();
		for (String seg : d.segments()) {
			// « racine|a|b » : valeurs à glisser dans les répliques (%2$s, %3$s... après le nom du joueur)
			String[] parts = seg.split("\\|");
			Object[] extra = java.util.Arrays.copyOfRange(parts, 1, parts.length, Object[].class);
			all.addAll(StoryText.lines(parts[0], StoryText.player(), extra));
		}
		if (all.isEmpty()) {
			all.add("...");
		}
		this.lines = all;
		this.offer = d.offer().isEmpty() ? null : Quests.get(d.offer());
		this.special = !d.offer().isEmpty() && this.offer == null ? d.offer() : null;
	}

	private boolean hasOffer() {
		return this.offer != null || this.special != null;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private boolean narrator() {
		return this.entityId < 0;
	}

	/** Lecture seule (tests) : réplique affichée, nombre de répliques, texte encore en train de s'écrire. */
	public int lineIndex() {
		return this.index;
	}

	public int lineCount() {
		return this.lines.size();
	}

	public boolean isTyping() {
		return typing();
	}

	private boolean last() {
		return this.index >= this.lines.size() - 1;
	}

	private boolean typing() {
		return !this.skipTyping && visibleChars() < this.lines.get(this.index).length();
	}

	private int visibleChars() {
		return (int) ((System.currentTimeMillis() - this.lineStart) / 1000.0F * SPEED);
	}

	/** Réplique suivante ; à la fin : accepte la quête proposée (accept) ou ferme. */
	private void next(boolean accept) {
		if (typing()) {
			this.skipTyping = true;
			return;
		}
		if (!last()) {
			this.index++;
			this.lineStart = System.currentTimeMillis();
			this.skipTyping = false;
			return;
		}
		if (hasOffer() && accept) {
			ClientPlayNetworking.send(new QuestNet.Accept(this.offer != null ? this.offer.id() : this.special, this.entityId));
		}
		this.onClose();
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int key = event.key();
		if (key == InputConstants.KEY_SPACE || key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
			next(true);
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			int mx = (int) event.x(), my = (int) event.y();
			for (int[] b : this.buttons) {
				if (UiUtil.inside(mx, my, b[0], b[1], b[2], b[3])) {
					if (b[4] == 1) {
						next(true);
					} else {
						this.onClose();
					}
					return true;
				}
			}
			if (!hasOffer() || !last() || typing()) {
				next(false);
			}
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		// le monde reste visible : seulement un voile sombre sur le bas de l'écran
		g.fillGradient(0, this.height / 2, this.width, this.height, 0x00000000, 0xB0000000);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		super.extractRenderState(g, mx, my, delta);
		this.buttons.clear();
		int boxW = Math.min(this.width - 20, 420);
		int bx = (this.width - boxW) / 2;
		int by = this.height - BOX_H - 10;
		boolean showOffer = hasOffer() && last() && !typing();

		// ---- portrait 3D du PNJ (buste, dans un cadre posé sur la boîte), tourné vers le texte
		Entity e = this.minecraft.level == null || narrator() ? null : this.minecraft.level.getEntity(this.entityId);
		int pw = 62, ph = 68, px = bx + 6, py = by - ph + 3;
		boolean portrait = e instanceof LivingEntity;
		if (e instanceof LivingEntity living) {
			frame(g, px, py, pw, ph);
			float h = Math.max(0.6F, living.getBbHeight());
			int scale = (int) ((ph - 8) / (h * 0.62F));
			int cx = px + pw / 2, cy = py + ph / 2;
			InventoryScreen.extractEntityInInventoryFollowsMouse(g, px + 3, py + 3, px + pw - 3, py + ph - 3, scale,
					h * 0.28F / living.getScale(), cx + 34.0F, cy + 6.0F, living);
		}

		// ---- cadre de la réplique
		frame(g, bx, by, boxW, BOX_H);
		int textX = bx + 12;
		if (!narrator()) {
			String name = StoryText.npc(this.npc);
			int nw = this.font.width(name) + 16;
			int nx = portrait ? px + pw + 6 : bx + 10;
			frame(g, nx, by - 13, nw, 15);
			UiUtil.centered(g, this.font, name, nx + nw / 2, by - 9, GOLD, true);
		}
		String full = this.lines.get(this.index);
		boolean italic = narrator() || full.startsWith("*");
		String shown = typing() ? full.substring(0, Math.min(full.length(), visibleChars())) : full;
		if (italic && shown.startsWith("*")) {
			shown = shown.substring(1);
		}
		if (shown.endsWith("*") && !typing()) {
			shown = shown.substring(0, shown.length() - 1);
		}
		Component text = italic ? Component.literal(shown).withStyle(net.minecraft.ChatFormatting.ITALIC) : Component.literal(shown);
		List<FormattedCharSequence> wrapped = this.font.split(text, boxW - 24);
		int ty = by + 12;
		for (int i = 0; i < wrapped.size() && i < 5; i++) {
			g.text(this.font, wrapped.get(i), textX, ty + i * 11, italic ? 0xFFD8E2F0 : UiUtil.TEXT, true);
		}

		// ---- bas du cadre : page, et « suite » qui clignote
		String page = (this.index + 1) + "/" + this.lines.size();
		UiUtil.text(g, this.font, page, bx + 10, by + BOX_H - 13, UiUtil.TEXT_DIM, false);
		if (!showOffer) {
			boolean blink = (System.currentTimeMillis() / 400) % 2 == 0;
			String hint = StoryText.tr(last() ? "story.minepiece.ui.close" : "story.minepiece.ui.continue");
			int hw = this.font.width(hint);
			UiUtil.text(g, this.font, hint, bx + boxW - hw - 22, by + BOX_H - 13, UiUtil.TEXT_DIM, false);
			if (!typing() && blink) {
				UiUtil.text(g, this.font, "▼", bx + boxW - 16, by + BOX_H - 13, GOLD, false);
			}
		}

		// ---- proposition de quête : carte de la quête + boutons
		if (showOffer) {
			drawOffer(g, bx, by, boxW, mx, my);
		}
	}

	private void drawOffer(GuiGraphicsExtractor g, int bx, int by, int boxW, int mx, int my) {
		String kind, title;
		List<String> goals = new ArrayList<>();
		List<String> rewards;
		if (this.offer != null) {
			kind = StoryText.tr("story.minepiece.ui.quest_n", Quests.number(this.offer.id()), Quests.all().size());
			title = StoryText.title(this.offer);
			for (Quest.Goal goal : this.offer.goals()) {
				goals.add(StoryText.tr(goal.key()) + (goal.count() > 1 ? " (" + goal.count() + ")" : ""));
			}
			rewards = StoryText.rewards(this.offer);
		} else {
			String root = "story.minepiece.offer." + this.special;
			kind = StoryText.tr(root + ".kind");
			title = StoryText.tr(root + ".title");
			goals = numbered(root + ".goal");
			rewards = numbered(root + ".reward");
		}
		int cw = 190;
		int ch = 46 + goals.size() * 10 + rewards.size() * 10;
		int cx = bx + boxW - cw;
		int cy = by - ch - 6;
		frame(g, cx, cy, cw, ch);
		UiUtil.text(g, this.font, kind, cx + 8, cy + 6, UiUtil.TEXT_DIM, false);
		UiUtil.fit(g, this.font, title, cx + 8, cy + 17, cw - 16, GOLD, true);
		int y = cy + 31;
		for (String goal : goals) {
			UiUtil.fit(g, this.font, "• " + goal, cx + 8, y, cw - 16, UiUtil.TEXT, false);
			y += 10;
		}
		y += 3;
		UiUtil.text(g, this.font, StoryText.tr("story.minepiece.ui.rewards"), cx + 8, y, 0xFF9FD07A, false);
		y += 10;
		for (String r : rewards) {
			UiUtil.fit(g, this.font, "+ " + r, cx + 14, y, cw - 22, 0xFFE8E0C8, false);
			y += 10;
		}
		// boutons
		String yes = StoryText.tr("story.minepiece.ui.accept"), no = StoryText.tr("story.minepiece.ui.later");
		int yw = Math.max(70, this.font.width(yes) + 14), nw = Math.max(70, this.font.width(no) + 14), bh = 16;
		int nx = bx + boxW - nw - 8, yx = nx - yw - 6, yy = by + BOX_H - 21;
		button(g, yx, yy, yw, bh, yes, true, mx, my);
		button(g, nx, yy, nw, bh, no, false, mx, my);
		this.buttons.add(new int[] {yx, yy, yw, bh, 1});
		this.buttons.add(new int[] {nx, yy, nw, bh, 0});
	}

	private void button(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, boolean primary, int mx, int my) {
		boolean hover = UiUtil.inside(mx, my, x, y, w, h);
		int fill = primary ? (hover ? 0xFFC8962C : 0xFFA47A22) : (hover ? 0xFF3A4A60 : 0xFF263244);
		g.fill(x, y, x + w, y + h, 0xFF000000);
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
		g.fill(x + 1, y + 1, x + w - 1, y + 2, 0x40FFFFFF);
		UiUtil.centered(g, this.font, label, x + w / 2, y + 4, primary ? 0xFF1A1006 : UiUtil.TEXT, false);
	}

	/** Textes numérotés d'une racine (.1, .2... jusqu'au premier absent). */
	private static List<String> numbered(String root) {
		List<String> out = new ArrayList<>();
		for (int n = 1; n <= 12 && StoryText.has(root + "." + n); n++) {
			out.add(StoryText.tr(root + "." + n));
		}
		return out;
	}

	/** Cadre : fond bleu nuit, double filet doré. */
	static void frame(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		g.fill(x, y, x + w, y + h, 0xFF000000);
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, PANEL_EDGE);
		g.fill(x + 2, y + 2, x + w - 2, y + h - 2, PANEL);
		g.fill(x + 3, y + 3, x + w - 3, y + 4, 0x30E2B33C);
	}
}
