package minepiece.noah.client.quest;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import minepiece.noah.MinePiece;
import minepiece.noah.client.UiUtil;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.quest.Quest;
import minepiece.noah.quest.QuestManager;
import minepiece.noah.quest.QuestNet;
import minepiece.noah.quest.Quests;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

/**
 * Suivi de quête à l'écran (en haut à gauche) : la quête en cours, ses objectifs avec leur progression, et la direction
 * du prochain lieu (flèche et distance, calculées depuis le point envoyé par le serveur). Sans quête en cours : le PNJ
 * qui en propose une nouvelle. Au centre, en haut : bandeaux d'annonce (nouvelle quête, objectif rempli, quête
 * terminée, fin de l'arc), l'un après l'autre.
 */
public final class QuestHud {
	private static final String[] ARROWS = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};
	private static final long BANNER_MS = 3800L;

	private record Row(String text, int color) {}

	private record Banner(String head, String text, int color, long duration) {}

	private static final Deque<Banner> QUEUE = new ArrayDeque<>();
	private static Banner shown;
	private static long shownAt;

	private QuestHud() {}

	static void init() {
		HudElementRegistry.attachElementAfter(VanillaHudElements.BOSS_BAR, MinePiece.id("quest_tracker"), QuestHud::extract);
	}

	/** Annonce reçue du serveur. */
	static void notice(QuestNet.Notice n) {
		Quest q = Quests.get(n.quest());
		if (q == null) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		switch (n.kind()) {
			case QuestNet.Notice.STARTED -> QUEUE.add(new Banner(StoryText.tr("story.minepiece.notice.started"), StoryText.title(q), UiUtil.GOLD, BANNER_MS));
			case QuestNet.Notice.GOAL_DONE -> {
				QUEUE.add(new Banner(StoryText.tr("story.minepiece.notice.goal"), StoryText.tr(q.goals().get(Math.min(n.goal(), q.goals().size() - 1)).key()),
						0xFF8FE07A, 2800L));
				mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F));
			}
			case QuestNet.Notice.READY -> {
				QUEUE.add(new Banner(StoryText.tr("story.minepiece.notice.ready"),
						StoryText.tr("story.minepiece.ui.turn_in", StoryText.npc(q.turnIn())), 0xFF8FE07A, BANNER_MS));
				mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0F));
			}
			case QuestNet.Notice.COMPLETED -> QUEUE.add(new Banner(StoryText.tr("story.minepiece.notice.completed"), StoryText.title(q), 0xFFF5D76E, BANNER_MS));
			case QuestNet.Notice.ARC_END -> QUEUE.add(new Banner(StoryText.tr("story.minepiece.notice.arc_end"), StoryText.tr("story.minepiece.notice.to_be_continued"),
					0xFFFF8A5A, 7000L));
			default -> {
			}
		}
	}

	private static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null || !p.hasAttached(ModAttachments.PROFILE)) {
			return;
		}
		tracker(g, mc.font, p);
		banner(g, mc.font);
	}

	// ------------------------------------------------------------------ suivi

	private static void tracker(GuiGraphicsExtractor g, Font font, LocalPlayer p) {
		List<Row> rows = new ArrayList<>();
		Quest q = StoryText.current(p);
		if (q != null) {
			rows.add(new Row(StoryText.tr("story.minepiece.ui.quest_n", Quests.number(q.id()), Quests.all().size())
					+ "  ·  " + StoryText.tr("story.minepiece.place." + q.chapter()), UiUtil.TEXT_DIM));
			rows.add(new Row(StoryText.title(q), UiUtil.GOLD));
			for (int i = 0; i < q.goals().size(); i++) {
				boolean ok = StoryText.goalDone(p, q, i);
				rows.add(new Row((ok ? "✔ " : "• ") + StoryText.goal(p, q, i), (ok ? 0xFF8FE07A : UiUtil.TEXT)));
			}
			if (q.turnIn() != null && StoryText.allDone(p, q)) {
				rows.add(new Row("➜ " + StoryText.tr("story.minepiece.ui.turn_in", StoryText.npc(q.turnIn())), 0xFFF5D76E));
			}
		} else {
			Quest next = StoryText.nextOffer(p);
			if (next != null) {
				rows.add(new Row(StoryText.tr("story.minepiece.ui.new_quest"), UiUtil.GOLD));
				rows.add(new Row("➜ " + StoryText.tr("story.minepiece.ui.talk_to", StoryText.npc(next.giver())), UiUtil.TEXT));
			} else if (!StoryText.log(p).done().isEmpty()) {
				rows.add(new Row(StoryText.tr("story.minepiece.ui.arc_done"), 0xFFF5D76E));
			} else {
				return;
			}
		}
		QuestManager.Waypoint w = p.getAttached(QuestManager.WAYPOINT);
		if (w != null && p.level().dimension() == Level.OVERWORLD) {
			double dx = w.pos().getX() + 0.5 - p.getX(), dz = w.pos().getZ() + 0.5 - p.getZ();
			int dist = (int) Math.sqrt(dx * dx + dz * dz);
			float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
			int dir = Math.floorMod(Math.round(Mth.wrapDegrees(yaw - p.getYRot()) / 45.0F), 8);
			String where = StoryText.tr(w.label());
			rows.add(new Row((dist < 6 ? "⌖ " + where : ARROWS[dir] + " " + where + "  " + dist + " m"), 0xFF9AD0FF));
		}
		int width = 0;
		for (Row r : rows) {
			width = Math.max(width, font.width(r.text()));
		}
		width = Math.min(width, 200);
		int x = 6, y = 6, h = rows.size() * 10 + 6;
		g.fill(x - 3, y - 3, x + width + 6, y + h - 3, 0x88000000);
		g.fill(x - 3, y - 3, x - 1, y + h - 3, UiUtil.GOLD);
		for (int i = 0; i < rows.size(); i++) {
			UiUtil.fit(g, font, rows.get(i).text(), x + 2, y + i * 10, 200, rows.get(i).color(), true);
		}
	}

	// ------------------------------------------------------------------ bandeaux

	private static void banner(GuiGraphicsExtractor g, Font font) {
		long now = System.currentTimeMillis();
		if (shown == null || now - shownAt > shown.duration()) {
			shown = QUEUE.poll();
			shownAt = now;
			if (shown == null) {
				return;
			}
		}
		float t = (now - shownAt) / (float) shown.duration();
		float alpha = Math.min(1.0F, Math.min(t / 0.08F, (1.0F - t) / 0.15F));
		if (alpha <= 0.02F) {
			return;
		}
		int a = Math.max(4, (int) (alpha * 255)) << 24;
		int cx = g.guiWidth() / 2;
		int y = g.guiHeight() / 5;
		int w = Math.max(font.width(shown.head()), (int) (font.width(shown.text()) * 1.5F)) + 40;
		g.fillGradient(cx - w / 2, y - 6, cx + w / 2, y + 30, (int) (alpha * 0xA0) << 24, (int) (alpha * 0x60) << 24);
		g.fill(cx - w / 2, y - 6, cx + w / 2, y - 5, a | (shown.color() & 0xFFFFFF));
		g.fill(cx - w / 2, y + 29, cx + w / 2, y + 30, a | (shown.color() & 0xFFFFFF));
		UiUtil.centered(g, font, shown.head(), cx, y - 1, a | (shown.color() & 0xFFFFFF), true);
		UiUtil.centeredScaled(g, font, shown.text(), cx, y + 11, 1.5F, a | 0xFFFFFF, true);
	}
}
