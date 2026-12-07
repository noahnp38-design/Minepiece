package minepiece.noah.client.quest;

import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.client.UiUtil;
import minepiece.noah.quest.Quest;
import minepiece.noah.quest.QuestLog;
import minepiece.noah.quest.Quests;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * Journal de bord (touche N) : un livre ouvert. Page de gauche : l'arc, le rêve du personnage (selon sa faction) et la
 * liste des quêtes (terminées, en cours, à venir : « ??? » tant qu'elles ne sont pas débloquées). Page de droite : la
 * quête choisie (clic dans la liste, flèches haut / bas) : lieu, histoire, objectifs, à qui la rendre, récompenses.
 */
public class QuestJournalScreen extends Screen {
	private static final int W = 340, H = 212;
	private static final int INK = 0xFF2E1F0E, INK_DIM = 0xFF7A6446, RED = 0xFF9A2A1C, GREEN = 0xFF2F6E2A, GOLD_INK = 0xFF8A5E12;
	private Quest selected;

	public QuestJournalScreen() {
		super(Component.translatable("story.minepiece.ui.journal"));
		LocalPlayer p = net.minecraft.client.Minecraft.getInstance().player;
		this.selected = StoryText.current(p);
		if (this.selected == null) {
			this.selected = StoryText.nextOffer(p);
		}
		if (this.selected == null) {
			List<Quest> all = Quests.all();
			this.selected = all.get(all.size() - 1);
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (QuestClient.matchesJournalKey(event)) {
			this.onClose();
			return true;
		}
		int key = event.key();
		if (key == InputConstants.KEY_DOWN || key == InputConstants.KEY_UP) {
			List<Quest> all = Quests.all();
			int i = all.indexOf(this.selected) + (key == InputConstants.KEY_DOWN ? 1 : -1);
			if (i >= 0 && i < all.size() && unlocked(all.get(i))) {
				this.selected = all.get(i);
			}
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			int x0 = (this.width - W) / 2, y0 = (this.height - H) / 2;
			List<Quest> all = Quests.all();
			for (int i = 0; i < all.size(); i++) {
				int ry = listY(y0) + i * 13;
				if (UiUtil.inside((int) event.x(), (int) event.y(), x0 + 14, ry - 2, W / 2 - 24, 12) && unlocked(all.get(i))) {
					this.selected = all.get(i);
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	private static int listY(int y0) {
		return y0 + 76;
	}

	private boolean unlocked(Quest q) {
		QuestLog log = StoryText.log(this.minecraft.player);
		return log.isDone(q.id()) || log.isActive(q.id()) || Quests.available(log, q);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		g.fillGradient(0, 0, this.width, this.height, 0xA0101A28, 0xD0050A12);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		super.extractRenderState(g, mx, my, delta);
		LocalPlayer p = this.minecraft.player;
		if (p == null) {
			return;
		}
		int x0 = (this.width - W) / 2, y0 = (this.height - H) / 2;
		book(g, x0, y0);
		int lx = x0 + 16, rx = x0 + W / 2 + 10, pageW = W / 2 - 26;

		// ---- page de gauche
		UiUtil.centeredScaled(g, this.font, StoryText.tr("story.minepiece.ui.journal"), x0 + W / 4 + 2, y0 + 12, 1.3F, INK, false);
		UiUtil.centered(g, this.font, StoryText.tr("story.minepiece.arc1"), x0 + W / 4 + 2, y0 + 28, RED, false);
		List<FormattedCharSequence> dream = this.font.split(
				Component.literal(StoryText.variant("story.minepiece.dream", p)).withStyle(net.minecraft.ChatFormatting.ITALIC), pageW);
		for (int i = 0; i < dream.size() && i < 3; i++) {
			g.text(this.font, dream.get(i), lx, y0 + 42 + i * 10, INK_DIM, false);
		}
		QuestLog log = StoryText.log(p);
		List<Quest> all = Quests.all();
		for (int i = 0; i < all.size(); i++) {
			Quest q = all.get(i);
			int ry = listY(y0) + i * 13;
			boolean done = log.isDone(q.id()), active = log.isActive(q.id()), open = Quests.available(log, q);
			if (q == this.selected) {
				g.fill(lx - 2, ry - 2, lx + pageW + 4, ry + 10, 0x30A0701C);
			} else if (unlocked(q) && UiUtil.inside(mx, my, lx - 2, ry - 2, pageW + 6, 12)) {
				g.fill(lx - 2, ry - 2, lx + pageW + 4, ry + 10, 0x18A0701C);
			}
			String icon = done ? "✔" : active ? "◆" : open ? "!" : "·";
			int color = done ? GREEN : active ? RED : open ? GOLD_INK : INK_DIM;
			UiUtil.text(g, this.font, icon, lx, ry, color, false);
			String title = unlocked(q) ? (i + 1) + ". " + StoryText.title(q) : (i + 1) + ". ???";
			UiUtil.fit(g, this.font, title, lx + 10, ry, pageW - 8, done ? INK_DIM : unlocked(q) ? INK : 0xFFAA9A80, false);
		}

		// ---- page de droite : la quête choisie
		Quest q = this.selected;
		int y = y0 + 12;
		boolean done = log.isDone(q.id()), active = log.isActive(q.id());
		String state = StoryText.tr(done ? "story.minepiece.ui.state_done" : active ? "story.minepiece.ui.state_active" : "story.minepiece.ui.state_open");
		int sw = this.font.width(state);
		UiUtil.fit(g, this.font, StoryText.tr("story.minepiece.place." + q.chapter()).toUpperCase(java.util.Locale.ROOT), rx, y, pageW - sw - 8, INK_DIM, false);
		UiUtil.text(g, this.font, state, rx + pageW - sw, y, done ? GREEN : active ? RED : GOLD_INK, false);
		y += 12;
		// titre agrandi s'il tient sur une ligne, sinon à taille normale (la description garde sa place)
		String titleText = StoryText.title(q);
		float ts = this.font.width(titleText) * 1.2F <= pageW ? 1.2F : 1.0F;
		g.pose().pushMatrix();
		g.pose().translate(rx, y);
		g.pose().scale(ts, ts);
		UiUtil.fit(g, this.font, titleText, 0, 0, (int) (pageW / ts), INK, false);
		g.pose().popMatrix();
		y += 12;
		g.fill(rx, y + 1, rx + pageW, y + 2, 0x40553A1A);
		y += 6;
		// la description prend la place laissée par les objectifs et les récompenses
		boolean onlyTalk = q.goals().stream().allMatch(gl -> gl.kind() == Quest.Kind.TALK && gl.target().equals(q.turnIn()));
		boolean hintLine = (q.turnIn() != null && !done && !onlyTalk) || (!active && !done && q.giver() != null);
		int after = 4 + 11 + q.goals().size() * 10 + (hintLine ? 10 : 0) + 4 + 11 + StoryText.rewards(q).size() * 10;
		int maxDesc = Math.max(2, (y0 + H - 8 - y - after) / 10);
		List<FormattedCharSequence> desc = this.font.split(Component.literal(StoryText.variant(q.key("desc"), p)), pageW - 6);
		for (int i = 0; i < desc.size() && i < maxDesc; i++) {
			FormattedCharSequence line = desc.get(i);
			if (i == maxDesc - 1 && desc.size() > maxDesc) {
				line = FormattedCharSequence.composite(line, FormattedCharSequence.forward("…", net.minecraft.network.chat.Style.EMPTY));
			}
			g.text(this.font, line, rx, y, INK, false);
			y += 10;
		}
		y += 4;
		UiUtil.text(g, this.font, StoryText.tr("story.minepiece.ui.objectives"), rx, y, RED, false);
		y += 11;
		for (int i = 0; i < q.goals().size(); i++) {
			boolean ok = done || (active && StoryText.goalDone(p, q, i));
			String line = (ok ? "✔ " : "☐ ") + (active ? StoryText.goal(p, q, i) : StoryText.tr(q.goals().get(i).key()));
			UiUtil.fit(g, this.font, line, rx + 2, y, pageW - 2, ok ? GREEN : INK, false);
			y += 10;
		}
		if (q.turnIn() != null && !done && !onlyTalk) {
			UiUtil.fit(g, this.font, "➜ " + StoryText.tr("story.minepiece.ui.turn_in", StoryText.npc(q.turnIn())), rx + 2, y, pageW - 2,
					active && StoryText.allDone(p, q) ? GOLD_INK : INK_DIM, false);
			y += 10;
		} else if (!active && !done && q.giver() != null) {
			UiUtil.fit(g, this.font, "➜ " + StoryText.tr("story.minepiece.ui.talk_to", StoryText.npc(q.giver())), rx + 2, y, pageW - 2, GOLD_INK, false);
			y += 10;
		}
		y += 4;
		UiUtil.text(g, this.font, StoryText.tr("story.minepiece.ui.rewards"), rx, y, RED, false);
		y += 11;
		for (String r : StoryText.rewards(q)) {
			UiUtil.fit(g, this.font, "+ " + r, rx + 2, y, pageW - 2, done ? INK_DIM : GOLD_INK, false);
			y += 10;
		}

		UiUtil.centered(g, this.font, StoryText.tr("story.minepiece.ui.journal_hint", QuestClient.journalKeyName()),
				this.width / 2, y0 + H + 6, UiUtil.TEXT_DIM, false);
	}

	/** Livre ouvert : couverture de cuir, deux pages de parchemin, reliure et signet. */
	private static void book(GuiGraphicsExtractor g, int x, int y) {
		g.fill(x - 6, y - 6, x + W + 6, y + H + 6, 0xFF1E0F06);
		g.fill(x - 5, y - 5, x + W + 5, y + H + 5, 0xFF5A3418);
		g.fill(x - 3, y - 3, x + W + 3, y + H + 3, 0xFF6E4220);
		g.fill(x, y, x + W, y + H, 0xFFE6D3AA);
		g.fillGradient(x + 2, y + 2, x + W / 2, y + H - 2, 0xFFF3E6C6, 0xFFEADAB4);
		g.fillGradient(x + W / 2, y + 2, x + W - 2, y + H - 2, 0xFFF3E6C6, 0xFFEADAB4);
		// ombre de la reliure
		for (int i = 0; i < 10; i++) {
			int a = (int) (60 * (1.0 - i / 10.0));
			g.fill(x + W / 2 - i - 1, y + 2, x + W / 2 - i, y + H - 2, a << 24 | 0x5A3A18);
			g.fill(x + W / 2 + i, y + 2, x + W / 2 + i + 1, y + H - 2, a << 24 | 0x5A3A18);
		}
		g.fill(x + W / 2 - 1, y, x + W / 2 + 1, y + H, 0xFF6E4220);
		// signet rouge, qui dépasse sous le livre (hors du texte)
		g.fill(x + 12, y + H - 6, x + 20, y + H + 14, 0xFF8E1F18);
		g.fill(x + 12, y + H + 14, x + 16, y + H + 18, 0xFF8E1F18);
		// coins dorés
		int gold = 0xFFC8962C;
		for (int[] c : new int[][] {{x - 5, y - 5}, {x + W - 1, y - 5}, {x - 5, y + H - 1}, {x + W - 1, y + H - 1}}) {
			g.fill(c[0], c[1], c[0] + 6, c[1] + 6, gold);
		}
	}
}
