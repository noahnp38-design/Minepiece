package minepiece.noah.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import minepiece.noah.MinePiece;
import minepiece.noah.boss.kuro.KuroEntity;
import minepiece.noah.entity.MorganEntity;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;

/**
 * Barres de vie illustrées des boss (Capitaine Kuro, Capitaine Morgan), en haut de l'écran, à la place de la barre
 * vanilla. Chaque barre = deux images : pleine (rouge) et vide (même cadre, jauge sombre) ; la partie perdue de la
 * jauge est dessinée avec l'image vide. La vie est lue sur l'entité (synchronisée par le jeu), avec un léger lissage.
 * Visible quand le boss est vivant à moins de 48 blocs (Kuro : seulement une fois réveillé).
 */
public final class BossBars {
	private record Style(Identifier full, Identifier empty, int texW, int texH, int gaugeX0, int gaugeX1) {}

	private static final Style KURO = new Style(MinePiece.id("textures/gui/boss/kuro_full.png"),
			MinePiece.id("textures/gui/boss/kuro_empty.png"), 1024, 210, 71, 974);
	private static final Style MORGAN = new Style(MinePiece.id("textures/gui/boss/morgan_full.png"),
			MinePiece.id("textures/gui/boss/morgan_empty.png"), 1024, 226, 168, 983);
	private static final int WIDTH = 147;          // largeur à l'écran (pixels d'interface) : allongée de 15 %
	private static final int HEIGHT_BASE = 128;    // la hauteur est celle d'une barre de 128 de large (non étirée)
	private static final double RANGE = 48.0;

	private static final Map<Integer, Float> SHOWN = new HashMap<>();

	private BossBars() {}

	public static void init() {
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, MinePiece.id("boss_bars"), BossBars::extract);
	}

	private static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) {
			return;
		}
		List<LivingEntity> bosses = new ArrayList<>();
		for (LivingEntity e : mc.level.getEntitiesOfClass(LivingEntity.class, mc.player.getBoundingBox().inflate(RANGE),
				e -> (e instanceof MorganEntity || e instanceof KuroEntity k && !k.isDormant()) && e.isAlive())) {
			bosses.add(e);
		}
		SHOWN.keySet().removeIf(id -> bosses.stream().noneMatch(b -> b.getId() == id));
		int y = 3;
		for (LivingEntity boss : bosses) {
			Style st = boss instanceof KuroEntity ? KURO : MORGAN;
			float target = Math.max(0.0F, Math.min(1.0F, boss.getHealth() / boss.getMaxHealth()));
			float shown = SHOWN.getOrDefault(boss.getId(), target);
			shown += (target - shown) * 0.15F;
			if (Math.abs(target - shown) < 0.001F) shown = target;
			SHOWN.put(boss.getId(), shown);
			y += draw(g, st, (g.guiWidth() - WIDTH) / 2, y, shown) + 2;
		}
	}

	/** @return hauteur dessinée */
	private static int draw(GuiGraphicsExtractor g, Style st, int x, int y, float frac) {
		int h = Math.round(HEIGHT_BASE * st.texH() / (float) st.texW());
		g.blit(RenderPipelines.GUI_TEXTURED, st.full(), x, y, 0, 0, WIDTH, h, st.texW(), st.texH(), st.texW(), st.texH());
		// partie perdue de la jauge : même cadre, jauge vide
		int cutTex = Math.round(st.gaugeX0() + (st.gaugeX1() - st.gaugeX0()) * frac);
		int endTex = st.gaugeX1() + 2;
		if (cutTex < endTex) {
			int sx = x + Math.round(cutTex * WIDTH / (float) st.texW());
			int ex = x + Math.round(endTex * WIDTH / (float) st.texW());
			int u = Math.round((sx - x) * st.texW() / (float) WIDTH);
			int uw = Math.round((ex - sx) * st.texW() / (float) WIDTH);
			g.blit(RenderPipelines.GUI_TEXTURED, st.empty(), sx, y, u, 0, ex - sx, h, uw, st.texH(), st.texW(), st.texH());
		}
		return h;
	}
}
