package minepiece.noah.client.clash;

import minepiece.noah.MinePiece;
import minepiece.noah.clash.ClashElement;
import minepiece.noah.clash.ClashProfile;
import minepiece.noah.clash.ClashQTEHandler;
import minepiece.noah.clash.ClashRegistry;
import minepiece.noah.clash.ClashState;
import minepiece.noah.network.ClashSyncPayload;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/**
 * HUD du clash (haut-centre de l'écran) :
 *  - barre horizontale coupée entre les deux éléments (ex. bleu électrique à gauche contre orange / rouge à droite),
 *    la frontière glisse avec la balance calculée par le serveur ; départ à 50 / 50 ;
 *  - point de confrontation lumineux qui pulse sur la frontière ; emblèmes des fruits aux extrémités ;
 *  - piste de rythme sous la barre : les temps glissent vers la cible centrale (zone PARFAIT étroite, zone BIEN plus
 *    large) : il faut appuyer quand le temps est dans la cible, pas marteler ;
 *  - jugement du dernier appui (PARFAIT / BIEN / RATÉ / TROP TARD), série, temps restant, touche à presser ;
 *  - bandeau final VICTOIRE / DÉFAITE / ÉGALITÉ ; flash blanc plein écran (impact, explosion).
 * Les spectateurs proches voient une barre réduite (sans piste ni touche).
 */
public final class ClashHudRenderer {
	private static final Identifier CONTACT = MinePiece.id("textures/gui/clash/contact.png");
	private static final Identifier TARGET = MinePiece.id("textures/gui/clash/target.png");
	private static final Identifier BEAT = MinePiece.id("textures/gui/clash/beat.png");
	private static final Identifier FRAME = MinePiece.id("textures/gui/clash/frame.png");

	private ClashHudRenderer() {}

	public static void init() {
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, MinePiece.id("clash_hud"), ClashHudRenderer::extract);
	}

	private static Identifier emblem(ClashProfile p, String fallbackId) {
		String e = p != null ? p.emblem : fallbackId;
		return MinePiece.id("textures/gui/clash/emblem_" + e + ".png");
	}

	private static int argb(int rgb, int alpha) {
		return (Math.max(0, Math.min(255, alpha)) << 24) | (rgb & 0xFFFFFF);
	}

	private static int mix(int a, int b, float t) {
		int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
		int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
		return ((int) (ar + (br - ar) * t) << 16) | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
	}

	private static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) {
			return;
		}
		int w = g.guiWidth(), h = g.guiHeight();
		float partial = delta.getGameTimeDeltaPartialTick(false);
		// flash blanc plein écran (impact, résolution, explosion)
		float flash = ClashClientFx.flashAlpha(partial);
		if (flash > 0.01F) {
			g.fill(0, 0, w, h, argb(0xFFFFFF, (int) (flash * 235)));
		}
		ClashClient.View mine = ClashClient.mine();
		if (mine != null) {
			draw(g, mc, mine, w, partial, true);
			return;
		}
		ClashClient.View watched = ClashClient.nearestWatched();
		if (watched != null) {
			draw(g, mc, watched, w, partial, false);
		}
	}

	private static void draw(GuiGraphicsExtractor g, Minecraft mc, ClashClient.View v, int w, float partial, boolean participant) {
		ClashSyncPayload p = v.p;
		ClashState state = v.state();
		Font font = mc.font;
		ClashProfile pa = ClashRegistry.get(p.profileA());
		ClashProfile pb = ClashRegistry.get(p.profileB());
		int colA = pa != null ? pa.primary : ClashElement.NEUTRAL.primary;
		int colA2 = pa != null ? pa.secondary : 0xFFFFFF;
		int colB = pb != null ? pb.primary : ClashElement.NEUTRAL.primary;
		int colB2 = pb != null ? pb.secondary : 0xFFFFFF;
		int side = v.localSide();
		// le joueur voit TOUJOURS son élément à gauche
		boolean flip = side == 1;
		int leftCol = flip ? colB : colA, leftCol2 = flip ? colB2 : colA2;
		int rightCol = flip ? colA : colB, rightCol2 = flip ? colA2 : colB2;
		ClashProfile leftP = flip ? pb : pa, rightP = flip ? pa : pb;
		float bal = flip ? -v.shown : v.shown;   // > 0 : le côté gauche domine

		long gt = mc.level.getGameTime();
		float now = gt + partial;
		int barW = participant ? Math.min(260, (int) (w * 0.55F)) : Math.min(160, (int) (w * 0.35F));
		int barH = participant ? 10 : 6;
		int x0 = (w - barW) / 2, x1 = x0 + barW;
		int y0 = participant ? 30 : 22, y1 = y0 + barH;
		boolean ending = v.ended || state == ClashState.RESOLUTION || state == ClashState.FINISHED;
		int alpha = v.ended ? Math.max(0, Math.min(255, v.endTicks * 12)) : 255;
		if (alpha <= 4) {
			return;
		}

		// cadre
		g.fill(x0 - 3, y0 - 3, x1 + 3, y1 + 3, argb(0x05060C, alpha * 200 / 255));
		g.fill(x0 - 2, y0 - 2, x1 + 2, y1 + 2, argb(0x9A9AB0, alpha * 140 / 255));
		g.blit(RenderPipelines.GUI_TEXTURED, FRAME, x0 - 3, y0 - 3, 0, 0, barW + 6, barH + 6, 64, 16, 64, 16, argb(0xFFFFFF, alpha * 120 / 255));
		g.fill(x0, y0, x1, y1, argb(0x000000, alpha));

		// moitiés colorées (dégradé vers la frontière + reflets qui défilent)
		int split = x0 + Math.round(barW * (0.5F + 0.5F * Math.max(-1.0F, Math.min(1.0F, bal))));
		split = Math.max(x0 + 2, Math.min(x1 - 2, split));
		int bands = 14;
		for (int i = 0; i < bands; i++) {
			int a = x0 + (split - x0) * i / bands, b = x0 + (split - x0) * (i + 1) / bands;
			float t = i / (float) bands;
			float wave = 0.5F + 0.5F * (float) Math.sin(now * 0.35F - i * 0.7F);
			g.fill(a, y0, b, y1, argb(mix(leftCol, leftCol2, t * 0.6F + 0.25F * wave), alpha));
		}
		for (int i = 0; i < bands; i++) {
			int a = split + (x1 - split) * i / bands, b = split + (x1 - split) * (i + 1) / bands;
			float t = 1.0F - i / (float) bands;
			float wave = 0.5F + 0.5F * (float) Math.sin(now * 0.35F + i * 0.7F);
			g.fill(a, y0, b, y1, argb(mix(rightCol, rightCol2, t * 0.6F + 0.25F * wave), alpha));
		}
		g.fill(x0, y0, x1, y0 + 1, argb(0xFFFFFF, alpha * 70 / 255));   // reflet du haut
		g.fill(x0 + barW / 2, y1, x0 + barW / 2 + 1, y1 + 2, argb(0xFFFFFF, alpha * 120 / 255));   // repère 50/50

		// point de confrontation lumineux
		float pulse = 1.0F + 0.25F * (float) Math.sin(now * 0.9F) + (v.pressFlash > 0 ? 0.25F : 0.0F);
		int cs = Math.round((participant ? 22 : 14) * pulse);
		int cy = (y0 + y1) / 2;
		g.blit(RenderPipelines.GUI_TEXTURED, CONTACT, split - cs / 2, cy - cs / 2, 0, 0, cs, cs, 32, 32, 32, 32, argb(0xFFFFFF, alpha));
		g.fill(split - 1, y0 - 2, split + 1, y1 + 2, argb(0xFFFFFF, alpha));

		// emblèmes
		int es = participant ? 22 : 14;
		g.fill(x0 - es - 7, cy - es / 2 - 2, x0 - 5, cy + es / 2 + 2, argb(leftCol, alpha * 200 / 255));
		g.blit(RenderPipelines.GUI_TEXTURED, emblem(leftP, "neutral"), x0 - es - 6, cy - es / 2 - 1, 0, 0, es, es, 32, 32, 32, 32,
				argb(0xFFFFFF, alpha));
		g.fill(x1 + 5, cy - es / 2 - 2, x1 + es + 7, cy + es / 2 + 2, argb(rightCol, alpha * 200 / 255));
		g.blit(RenderPipelines.GUI_TEXTURED, emblem(rightP, "neutral"), x1 + 6, cy - es / 2 - 1, 0, 0, es, es, 32, 32, 32, 32,
				argb(0xFFFFFF, alpha));

		// noms des attaques
		if (participant) {
			String ln = leftP != null ? leftP.displayName : "?";
			String rn = rightP != null ? rightP.displayName : "?";
			g.text(font, ln, x0, y0 - 12, argb(0xFFFFFF, alpha), true);
			g.text(font, rn, x1 - font.width(rn), y0 - 12, argb(0xFFFFFF, alpha), true);
			int pct = Math.round(50 + 50 * bal);
			String mid = pct + " %";
			g.text(font, mid, (x0 + x1) / 2 - font.width(mid) / 2, y0 - 12, argb(0xFFE070, alpha), true);
		}

		if (!participant) {
			return;
		}

		// ---- piste de rythme
		int ty = y1 + 8;
		if (state == ClashState.CLASH_QTE && p.qteStart() > 0) {
			drawTrack(g, font, v, x0, x1, ty, now, alpha);
		} else if (state == ClashState.COLLISION) {
			String s = "CLASH !";
			g.pose().pushMatrix();
			g.pose().translate(w / 2.0F, ty + 6);
			float sc = 1.6F + 0.2F * (float) Math.sin(now * 0.8F);
			g.pose().scale(sc, sc);
			g.text(font, s, -font.width(s) / 2, -4, argb(0xFFFFFF, alpha), true);
			g.pose().popMatrix();
		}

		// ---- résultat
		if (ending && p.result() >= 0) {
			String s;
			int col;
			if (p.result() == 2) {
				s = "ÉGALITÉ !";
				col = 0xFFE070;
			} else if (p.result() == side) {
				s = "VICTOIRE !";
				col = 0x7CFF7C;
			} else {
				s = "DÉFAITE...";
				col = 0xFF6060;
			}
			g.pose().pushMatrix();
			g.pose().translate(w / 2.0F, ty + 30);
			g.pose().scale(2.2F, 2.2F);
			g.text(font, s, -font.width(s) / 2, -4, argb(col, alpha), true);
			g.pose().popMatrix();
		}
	}

	private static void drawTrack(GuiGraphicsExtractor g, Font font, ClashClient.View v, int x0, int x1, int ty, float now, int alpha) {
		ClashSyncPayload p = v.p;
		int cx = (x0 + x1) / 2;
		int half = (x1 - x0) / 2;
		float pxPerTick = 4.0F;
		int th = 12;
		g.fill(x0, ty, x1, ty + th, argb(0x0A0A12, alpha * 170 / 255));
		// zones BIEN / PARFAIT autour de la cible
		int good = Math.round(p.goodWindow() * pxPerTick);
		int perf = Math.round(p.perfectWindow() * pxPerTick);
		g.fill(cx - good, ty, cx + good, ty + th, argb(0x4AE04A, alpha * 70 / 255));
		g.fill(cx - perf, ty, cx + perf, ty + th, argb(0xFFE070, alpha * 120 / 255));
		g.blit(RenderPipelines.GUI_TEXTURED, TARGET, cx - 8, ty + th / 2 - 8, 0, 0, 16, 16, 16, 16, 16, 16, argb(0xFFFFFF, alpha));
		// temps qui arrivent de la droite (et de la gauche, en miroir) vers la cible
		for (int off : p.beats()) {
			float dt = (p.qteStart() + off) - now;
			if (dt < -p.goodWindow() - 2 || dt * pxPerTick > half) {
				continue;
			}
			int bx = Math.round(dt * pxPerTick);
			float near = Math.max(0.0F, 1.0F - Math.abs(dt) / 12.0F);
			int sz = 8 + Math.round(4 * near);
			int col = Math.abs(dt) <= p.perfectWindow() ? 0xFFF4A0 : 0xFFFFFF;
			g.blit(RenderPipelines.GUI_TEXTURED, BEAT, cx + bx - sz / 2, ty + th / 2 - sz / 2, 0, 0, sz, sz, 16, 16, 16, 16, argb(col, alpha));
			g.blit(RenderPipelines.GUI_TEXTURED, BEAT, cx - bx - sz / 2, ty + th / 2 - sz / 2, 0, 0, sz, sz, 16, 16, 16, 16, argb(col, alpha * 140 / 255));
		}
		// jugement du joueur local + série
		int side = v.localSide();
		int judge = side == 0 ? p.judgeA() : p.judgeB();
		long jt = side == 0 ? p.judgeTickA() : p.judgeTickB();
		int combo = side == 0 ? p.comboA() : p.comboB();
		float age = now - jt;
		if (judge != ClashQTEHandler.JUDGE_NONE && age < 14) {
			String s;
			int col;
			switch (judge) {
				case ClashQTEHandler.JUDGE_PERFECT -> { s = "PARFAIT !"; col = 0xFFE070; }
				case ClashQTEHandler.JUDGE_GOOD -> { s = "BIEN"; col = 0x7CFF7C; }
				case ClashQTEHandler.JUDGE_MISS -> { s = "RATÉ"; col = 0xFF5050; }
				default -> { s = "TROP TARD"; col = 0xA0A0A0; }
			}
			int a = Math.round(alpha * Math.max(0.0F, 1.0F - age / 14.0F));
			g.pose().pushMatrix();
			g.pose().translate(cx, ty + th + 12 - age * 0.4F);
			float sc = 1.2F + Math.max(0.0F, 0.4F - age * 0.06F);
			g.pose().scale(sc, sc);
			g.text(font, s, -font.width(s) / 2, -4, argb(col, a), true);
			g.pose().popMatrix();
		}
		if (combo >= 2) {
			String c = "Série x" + combo;
			g.text(font, c, x1 - font.width(c), ty + th + 3, argb(0xFFD040, alpha), true);
		}
		// temps restant et touche
		float left = Math.max(0.0F, (p.qteEnd() - now) / 20.0F);
		String t = String.format(java.util.Locale.ROOT, "%.1f s", left);
		g.text(font, t, x0, ty + th + 3, argb(0xC8C8D8, alpha), true);
		String k = "[" + ClashClient.keyLabel() + "] dans la cible !";
		int kc = v.pressFlash > 0 ? 0xFFFFFF : 0xB8B8C8;
		g.text(font, k, cx - font.width(k) / 2, ty + th + 24, argb(kc, alpha), true);
	}
}
