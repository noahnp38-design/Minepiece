package minepiece.noah.client.chest;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.platform.InputConstants;

import minepiece.noah.client.UiUtil;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.item.ModItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;

/**
 * Écran du Coffre à Fruits : bande HORIZONTALE de fruits qui défile sous un sélecteur fixe, puis révélation du fruit
 * gagné (rayons et halo de la couleur de sa rareté, apparition qui rebondit, bandeau de rareté).
 *
 * Bande virtuelle : la case n°i est calculée à la volée à partir de la graine envoyée par le serveur (aucune liste
 * géante), seules ~10 cases visibles sont dessinées par image. La case n° STOP est le fruit gagnant choisi par le
 * serveur ; la position suit une courbe accélération rapide / longue décélération qui s'arrête au centre de cette case.
 *
 * Pendant le tirage, le bas de la fenêtre affiche les chances de chaque rareté. Le fruit est déjà décidé côté serveur :
 * fermer la fenêtre (bouton FERMER, Entrée, Espace ou Échap une fois le tirage fini) ne change rien.
 */
public class FruitChestScreen extends Screen {
	private static final double DURATION = 7.0; // secondes
	private static final int STOP = 64;         // indice de la case gagnante
	private static final int CELL = 44;         // largeur d'une case (pixels GUI)
	private static final int STRIP_H = CELL + 8;
	private static final int BTN_W = 104;
	private static final int BTN_H = 18;
	private static final double[] CURVE = buildCurve();
	private static final String[] TIERS = {"COMMON", "RARE", "EPIC", "LEGENDARY", "MYTHIC"};

	private final DevilFruit[] fruits = DevilFruit.values();
	private final ItemStack[] stacks = new ItemStack[fruits.length];
	private final String[] rarities = new String[fruits.length];
	private final int[] cumulative = new int[fruits.length];
	/** Chance de chaque rareté (en %), dans l'ordre de TIERS, seulement celles qui peuvent sortir. */
	private final Map<String, Double> tierChance = new LinkedHashMap<>();
	private final int winner;
	private final long seed;
	private final long totalWeight;

	private long startNanos = 0;
	private long finishNanos = 0;
	private boolean finished = false;
	private long lastCell = Long.MIN_VALUE;

	public FruitChestScreen(int winner, long seed, List<Integer> weights) {
		super(Component.literal("Coffre à Fruits"));
		this.winner = Math.max(0, Math.min(fruits.length - 1, winner));
		this.seed = seed;
		long sum = 0;
		Map<String, Long> perTier = new LinkedHashMap<>();
		for (int i = 0; i < fruits.length; i++) {
			stacks[i] = new ItemStack(ModItems.of(fruits[i]));
			rarities[i] = ModItems.tierOf(fruits[i]);
			int w = i < weights.size() ? Math.max(0, weights.get(i)) : 0;
			sum += w;
			cumulative[i] = (int) Math.min(Integer.MAX_VALUE, sum);
			perTier.merge(rarities[i], (long) w, Long::sum);
		}
		this.totalWeight = sum;
		for (String t : TIERS) {
			long w = perTier.getOrDefault(t, 0L);
			if (w > 0 && sum > 0) {
				tierChance.put(t, 100.0 * w / sum);
			}
		}
	}

	// ------------------------------------------------------------------ courbes

	/** f(t) : 0 -> 1, démarrage rapide (≈10 % du temps) puis décélération douce jusqu'à l'arrêt. */
	private static double[] buildCurve() {
		int n = 512;
		double[] c = new double[n + 1];
		double sum = 0;
		for (int i = 1; i <= n; i++) {
			double t = (i - 0.5) / n;
			double ramp = Math.min(1.0, t / 0.10);
			ramp = ramp * ramp * (3 - 2 * ramp);
			double v = ramp * (1 - t) * (1 - t);
			sum += v;
			c[i] = sum;
		}
		for (int i = 1; i <= n; i++) {
			c[i] /= sum;
		}
		return c;
	}

	private static double curve(double t) {
		if (t <= 0) {
			return 0;
		}
		if (t >= 1) {
			return 1;
		}
		double x = t * (CURVE.length - 1);
		int i = (int) x;
		double f = x - i;
		return CURVE[i] + (CURVE[i + 1] - CURVE[i]) * f;
	}

	/** Dépasse un peu puis revient : apparition qui « rebondit ». */
	private static double easeOutBack(double t) {
		t = Math.max(0, Math.min(1, t));
		double c1 = 1.9;
		double c3 = c1 + 1;
		return 1 + c3 * Math.pow(t - 1, 3) + c1 * Math.pow(t - 1, 2);
	}

	// ------------------------------------------------------------------ bande virtuelle

	private static long mix(long z) {
		z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
		z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
		return z ^ (z >>> 31);
	}

	/** Fruit affiché dans la case i (déterministe : même résultat à chaque image). */
	private int cellFruit(long i) {
		if (i == STOP) {
			return winner;
		}
		long h = mix(seed + i * 0x9E3779B97F4A7C15L) >>> 1;
		if (totalWeight <= 0) {
			return (int) (h % fruits.length);
		}
		long r = h % totalWeight;
		for (int k = 0; k < cumulative.length; k++) {
			if (r < cumulative[k]) {
				return k;
			}
		}
		return fruits.length - 1;
	}

	// ------------------------------------------------------------------ couleurs et textes

	private static int rarityColor(String r) {
		return 0xFF000000 | ModItems.tierColor(r);
	}

	private static String rarityLabel(String r) {
		return switch (r) {
			case "COMMON" -> "Commun";
			case "RARE" -> "Rare";
			case "EPIC" -> "Épique";
			case "LEGENDARY" -> "Légendaire";
			case "MYTHIC" -> "Mythique";
			default -> r.substring(0, 1) + r.substring(1).toLowerCase();
		};
	}

	/** Rang de la rareté (0 commun ... 4 mythique) : plus c'est rare, plus la révélation est chargée. */
	private static int rank(String r) {
		for (int i = 0; i < TIERS.length; i++) {
			if (TIERS[i].equals(r)) {
				return i;
			}
		}
		return 0;
	}

	private static int withAlpha(int rgb, double a) {
		int al = (int) Math.max(0, Math.min(255, a * 255));
		return (al << 24) | (rgb & 0xFFFFFF);
	}

	/** Couleur assombrie (k entre 0 et 1), opaque. */
	private static int shade(int rgb, double k) {
		int r = (int) (((rgb >> 16) & 0xFF) * k);
		int gr = (int) (((rgb >> 8) & 0xFF) * k);
		int b = (int) ((rgb & 0xFF) * k);
		return 0xFF000000 | (r << 16) | (gr << 8) | b;
	}

	// ------------------------------------------------------------------ disposition

	private static int panelW(int width) {
		return Math.min(width - 16, 460);
	}

	private static int panelH(int height) {
		return Math.max(200, Math.min(height - 8, 236));
	}

	private static int panelY(int height) {
		return Math.max(2, (height - panelH(height)) / 2);
	}

	private static int buttonY(int height) {
		return panelY(height) + panelH(height) - BTN_H - 9;
	}

	/** Centre du bouton FERMER (coordonnées GUI), pour les tests. */
	public static int[] closeButtonCenter(int width, int height) {
		return new int[] {width / 2, buttonY(height) + BTN_H / 2};
	}

	// ------------------------------------------------------------------ écran

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** On ne peut pas fermer (ni annuler) avant la fin ; de toute façon le fruit est déjà décidé côté serveur. */
	@Override
	public boolean shouldCloseOnEsc() {
		return finished;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (closeEnabled() && (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_SPACE
				|| event.key() == InputConstants.KEY_NUMPADENTER)) {
			close();
			return true;
		}
		return super.keyPressed(event);
	}

	private boolean closeEnabled() {
		return finished && (System.nanoTime() - finishNanos) > 300_000_000L;
	}

	private boolean overButton(double mx, double my) {
		int bx = this.width / 2 - BTN_W / 2;
		return UiUtil.inside((int) mx, (int) my, bx, buttonY(this.height), BTN_W, BTN_H);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		// En 26.3, le numéro du clic gauche est InputConstants.MOUSE_BUTTON_LEFT (pas 0) : c'est ce qui empêchait FERMER.
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && closeEnabled() && overButton(event.x(), event.y())) {
			close();
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	private void close() {
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
		this.onClose();
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		long now = System.nanoTime();
		if (startNanos == 0) {
			startNanos = now;
		}
		double t = (now - startNanos) / 1.0e9 / DURATION;
		double pos = STOP * curve(t);
		if (t >= 1 && !finished) {
			finished = true;
			finishNanos = now;
			playFinishSound();
		}
		double since = finished ? (now - finishNanos) / 1.0e9 : 0;
		double time = (now - startNanos) / 1.0e9;

		g.fillGradient(0, 0, this.width, this.height, 0xB8060610, 0xD0020205);
		super.extractRenderState(g, mx, my, delta);

		int pw = panelW(this.width);
		int ph = panelH(this.height);
		int px = (this.width - pw) / 2;
		int py = panelY(this.height);
		int cx = this.width / 2;
		String rar = rarities[winner];
		int rc = rarityColor(rar);

		drawFrame(g, px, py, pw, ph, finished ? rc : UiUtil.GOLD, finished ? Math.max(0, 1 - since / 1.2) : 0);
		drawTitle(g, px, py, pw, cx, time);

		int sx = px + 14;
		int sy = py + 37;
		int sw = pw - 28;
		drawStrip(g, sx, sy, sw, cx, pos, t, since);

		int areaTop = sy + STRIP_H + 13;
		int areaBottom = buttonY(this.height) - 6;
		if (!finished) {
			drawWaiting(g, px, pw, cx, areaTop, areaBottom, now);
		} else {
			drawResult(g, px, pw, areaTop, areaBottom, since, time);
		}

		drawCloseButton(g, mx, my, cx, buttonY(this.height), time);

		// éclair de la couleur de la rareté au moment de l'arrêt
		if (finished && since < 0.6) {
			double a = (1 - since / 0.6) * (0.35 + 0.1 * rank(rar));
			g.fill(px + 2, py + 2, px + pw - 2, py + ph - 2, withAlpha(0xFFFFFF, a * 0.5));
			g.fill(px + 2, py + 2, px + pw - 2, py + ph - 2, withAlpha(rc, a * 0.5));
		}
	}

	// ------------------------------------------------------------------ cadre et titre

	private void drawFrame(GuiGraphicsExtractor g, int px, int py, int pw, int ph, int accent, double accentMix) {
		// ombre portée
		g.fill(px + 4, py + 5, px + pw + 4, py + ph + 5, 0x80000000);
		// fond : dégradé nuit
		g.fillGradient(px, py, px + pw, py + ph, 0xF21A1428, 0xF20A0812);
		// léger reflet en haut
		g.fillGradient(px + 4, py + 4, px + pw - 4, py + 40, 0x18FFFFFF, 0x00FFFFFF);
		int border = accentMix > 0 ? lerpColor(UiUtil.GOLD, accent, accentMix) : UiUtil.GOLD;
		g.outline(px, py, pw, ph, border);
		g.outline(px + 3, py + 3, pw - 6, ph - 6, 0xFF6E5418);
		g.outline(px + 4, py + 4, pw - 8, ph - 8, 0x40000000);
		int[][] corners = {{px, py}, {px + pw - 9, py}, {px, py + ph - 9}, {px + pw - 9, py + ph - 9}};
		for (int[] c : corners) {
			g.fill(c[0], c[1], c[0] + 9, c[1] + 9, border);
			g.fill(c[0] + 2, c[1] + 2, c[0] + 7, c[1] + 7, 0xFF140F1A);
			g.fill(c[0] + 3, c[1] + 3, c[0] + 6, c[1] + 6, UiUtil.GOLD_LIGHT);
			g.fill(c[0] + 4, c[1] + 4, c[0] + 5, c[1] + 5, 0xFFFFFFFF);
		}
	}

	private static int lerpColor(int a, int b, double k) {
		k = Math.max(0, Math.min(1, k));
		int r = (int) (((a >> 16) & 0xFF) * (1 - k) + ((b >> 16) & 0xFF) * k);
		int gr = (int) (((a >> 8) & 0xFF) * (1 - k) + ((b >> 8) & 0xFF) * k);
		int bl = (int) ((a & 0xFF) * (1 - k) + (b & 0xFF) * k);
		return 0xFF000000 | (r << 16) | (gr << 8) | bl;
	}

	private void drawTitle(GuiGraphicsExtractor g, int px, int py, int pw, int cx, double time) {
		String title = "COFFRE À FRUITS";
		g.pose().pushMatrix();
		g.pose().translate(cx, py + 10);
		g.pose().scale(1.5F, 1.5F);
		g.centeredText(this.font, title, 1, 1, 0xFF3A2808);
		g.centeredText(this.font, title, 0, 0, UiUtil.GOLD_LIGHT);
		g.pose().popMatrix();
		int tw = (int) (this.font.width(title) * 1.5F / 2) + 14;
		int ly = py + 16;
		g.fillGradient(px + 16, ly, cx - tw, ly + 1, 0x008A6A20, 0xFF8A6A20);
		g.fill(px + 16, ly, cx - tw, ly + 1, 0x808A6A20);
		g.fill(cx + tw, ly, px + pw - 16, ly + 1, 0x808A6A20);
		// petits losanges qui scintillent de part et d'autre du titre
		double tw1 = 0.6 + 0.4 * Math.sin(time * 3);
		diamond(g, cx - tw + 5, ly, 3, withAlpha(0xF5D76E, tw1));
		diamond(g, cx + tw - 5, ly, 3, withAlpha(0xF5D76E, 1.6 - tw1));
	}

	private static void diamond(GuiGraphicsExtractor g, int x, int y, int r, int color) {
		for (int i = -r; i <= r; i++) {
			int w = r - Math.abs(i);
			g.fill(x - w, y + i, x + w + 1, y + i + 1, color);
		}
	}

	// ------------------------------------------------------------------ bande

	private void drawStrip(GuiGraphicsExtractor g, int sx, int sy, int sw, int cx, double pos, double t, double since) {
		int sh = STRIP_H;
		g.fill(sx - 1, sy - 1, sx + sw + 1, sy + sh + 1, 0xFF8A6A20);
		g.fillGradient(sx, sy, sx + sw, sy + sh, 0xFF07060C, 0xFF110E1A);

		g.enableScissor(sx + 1, sy + 1, sx + sw - 1, sy + sh - 1);
		int half = sw / (2 * CELL) + 2;
		long first = (long) Math.floor(pos) - half;
		long last = (long) Math.floor(pos) + half + 1;
		int top = sy + 4;
		for (long k = first; k <= last; k++) {
			int f = cellFruit(k);
			float cellCx = (float) (cx + (k - pos) * CELL);
			int rc = rarityColor(rarities[f]);
			double centerK = Math.max(0, 1 - Math.abs(cellCx - cx) / CELL);
			boolean won = finished && k == STOP;

			g.pose().pushMatrix();
			g.pose().translate(cellCx, 0);
			int l = -CELL / 2 + 2;
			int r = CELL / 2 - 2;
			// carte : fond sombre, lueur de la rareté qui monte du bas, liseré et barre de rareté
			g.fill(l, top, r, top + CELL, 0xFF16131F);
			g.fillGradient(l, top + CELL / 3, r, top + CELL, withAlpha(rc, 0.0), withAlpha(rc, 0.30 + 0.25 * centerK));
			g.outline(l, top, r - l, CELL, withAlpha(rc, 0.35 + 0.4 * centerK));
			g.fill(l + 1, top + CELL - 3, r - 1, top + CELL - 1, rc);
			if (won) {
				double p = 0.5 + 0.5 * Math.sin(since * 6);
				g.outline(l - 1, top - 1, r - l + 2, CELL + 2, withAlpha(rc, 0.6 + 0.4 * p));
				g.fill(l, top, r, top + CELL, withAlpha(rc, 0.10 + 0.08 * p));
			}
			g.pose().pushMatrix();
			float bob = won ? (float) Math.sin(since * 4) * 1.0F : 0;
			g.pose().translate(0, top + CELL / 2.0F - 2 + bob);
			float sc = 2F + (float) (0.18 * centerK);
			g.pose().scale(sc, sc);
			g.item(stacks[f], -8, -8);
			g.pose().popMatrix();
			g.pose().popMatrix();
		}

		// fondu sombre sur les bords
		for (int i = 0; i < 10; i++) {
			int a = (int) (0xD0 * (1 - i / 10.0)) << 24;
			g.fill(sx + 1 + i * 4, sy + 1, sx + 5 + i * 4, sy + sh - 1, a | 0x07060C);
			g.fill(sx + sw - 5 - i * 4, sy + 1, sx + sw - 1 - i * 4, sy + sh - 1, a | 0x07060C);
		}
		// sélecteur central : cadre doré lumineux et trait
		int gold = UiUtil.GOLD_LIGHT;
		g.fill(cx - CELL / 2, sy + 1, cx + CELL / 2, sy + sh - 1, 0x1AF5D76E);
		g.fill(cx - CELL / 2 - 1, sy + 1, cx - CELL / 2 + 1, sy + sh - 1, 0xCCF5D76E);
		g.fill(cx + CELL / 2 - 1, sy + 1, cx + CELL / 2 + 1, sy + sh - 1, 0xCCF5D76E);
		g.fill(cx - CELL / 2 - 4, sy + 1, cx - CELL / 2 - 1, sy + sh - 1, 0x30F5D76E);
		g.fill(cx + CELL / 2 + 1, sy + 1, cx + CELL / 2 + 4, sy + sh - 1, 0x30F5D76E);
		if (!finished) {
			g.fill(cx, sy + 1, cx + 1, sy + sh - 1, 0x55FFFFFF);
		}
		g.disableScissor();

		// flèches du sélecteur (au-dessus et au-dessous)
		for (int r = 0; r < 6; r++) {
			g.fill(cx - 6 + r, sy - 9 + r, cx + 7 - r, sy - 8 + r, gold);
			g.fill(cx - 6 + r, sy + sh + 8 - r, cx + 7 - r, sy + sh + 9 - r, gold);
		}
		g.fill(cx - 7, sy - 10, cx + 8, sy - 9, 0xFF8A6A20);
		g.fill(cx - 7, sy + sh + 9, cx + 8, sy + sh + 10, 0xFF8A6A20);

		// tic sonore à chaque case qui passe
		long cell = (long) Math.floor(pos + 0.5);
		if (cell != lastCell) {
			if (lastCell != Long.MIN_VALUE && !finished) {
				float pitch = 0.9F + 0.5F * (float) Math.min(1.0, t);
				Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_HAT, pitch));
			}
			lastCell = cell;
		}
	}

	// ------------------------------------------------------------------ pendant le tirage

	private void drawWaiting(GuiGraphicsExtractor g, int px, int pw, int cx, int top, int bottom, long now) {
		int dots = (int) ((now / 400_000_000L) % 4);
		int y = Math.max(top + 4, (top + bottom) / 2 - 34);
		g.pose().pushMatrix();
		g.pose().translate(cx, y);
		g.pose().scale(1.25F, 1.25F);
		g.centeredText(this.font, "Tirage en cours" + ".".repeat(dots), 0, 0, UiUtil.TEXT);
		g.pose().popMatrix();
		g.centeredText(this.font, "Bonne chance !", cx, y + 16, UiUtil.TEXT_DIM);

		// chances de chaque rareté
		int chipH = 14;
		int gap = 6;
		int total = 0;
		String[] labels = new String[tierChance.size()];
		int i = 0;
		for (Map.Entry<String, Double> e : tierChance.entrySet()) {
			labels[i] = rarityLabel(e.getKey()) + " " + formatPct(e.getValue());
			total += this.font.width(labels[i]) + 16 + (i > 0 ? gap : 0);
			i++;
		}
		int cy = Math.min(bottom - chipH - 2, y + 46);
		g.centeredText(this.font, "Chances", cx, cy - 11, 0xFF6F6880);
		int x = cx - total / 2;
		i = 0;
		for (Map.Entry<String, Double> e : tierChance.entrySet()) {
			int rc = rarityColor(e.getKey());
			int w = this.font.width(labels[i]) + 16;
			g.fill(x, cy, x + w, cy + chipH, shade(rc, 0.18));
			g.outline(x, cy, w, chipH, withAlpha(rc, 0.8));
			g.fill(x + 4, cy + 5, x + 8, cy + 9, rc);
			g.centeredText(this.font, labels[i], x + 10 + (w - 12) / 2, cy + 3, lerpColor(rc, 0xFFFFFF, 0.35));
			x += w + gap;
			i++;
		}
	}

	private static String formatPct(double p) {
		return (p >= 10 ? String.valueOf(Math.round(p)) : String.format(java.util.Locale.FRANCE, "%.1f", p)) + " %";
	}

	// ------------------------------------------------------------------ résultat

	private void playFinishSound() {
		var sm = Minecraft.getInstance().getSoundManager();
		int rank = rank(rarities[winner]);
		if (rank == 0) {
			sm.play(SimpleSoundInstance.forUI(SoundEvents.AMETHYST_BLOCK_CHIME, 1.0F));
		} else if (rank <= 1) {
			sm.play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.0F));
		} else {
			sm.play(SimpleSoundInstance.forUI(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0F));
		}
		if (rank == 4) {
			sm.play(SimpleSoundInstance.forUI(SoundEvents.END_PORTAL_SPAWN, 1.2F));
		}
	}

	private void drawResult(GuiGraphicsExtractor g, int px, int pw, int top, int bottom, double r, double time) {
		double a = Math.min(1.0, r / 0.4);
		String rar = rarities[winner];
		int rc = rarityColor(rar);
		int rank = rank(rar);
		ItemStack stack = stacks[winner];

		// ---- à gauche : le fruit, avec halo et rayons de la couleur de la rareté
		int fx = px + (int) (pw * 0.23);
		int fy = (top + bottom) / 2;
		int radius = Math.min(48, (bottom - top) / 2 + 6);
		drawGlow(g, fx, fy, radius, rc, a * (0.7 + 0.1 * rank));
		int rays = 8 + rank * 3;
		drawRays(g, fx, fy, radius + 6, rays, (float) (time * (0.25 + 0.12 * rank)), rc, a * (0.18 + 0.05 * rank));
		drawRays(g, fx, fy, radius - 6, rays, (float) (-time * 0.4 + 0.2), 0xFFFFFF, a * 0.10);
		double pop = easeOutBack(r / 0.5);
		float bob = (float) Math.sin(r * 2.5) * 1.5F;
		g.pose().pushMatrix();
		g.pose().translate(fx, fy + bob);
		float sc = (float) (3.4 * pop);
		g.pose().scale(sc, sc);
		g.item(stack, -8, -8);
		g.pose().popMatrix();
		drawSparkles(g, fx, fy, r, rc, a, 8 + rank * 10, radius);

		// ---- à droite : les textes
		int tx = px + (int) (pw * 0.62);
		int maxW = (int) (pw * 0.66) - 20;
		if (a * 255 < 8) {
			return;
		}
		int ty = fy - 34;
		g.pose().pushMatrix();
		g.pose().translate(tx, ty);
		float ts = (float) (1.5 * (0.8 + 0.2 * easeOutBack(r / 0.4)));
		g.pose().scale(ts, ts);
		g.centeredText(this.font, "FÉLICITATIONS !", 1, 1, withAlpha(0x3A2808, a));
		g.centeredText(this.font, "FÉLICITATIONS !", 0, 0, withAlpha(0xF5D76E, a));
		g.pose().popMatrix();
		g.centeredText(this.font, "Vous avez obtenu :", tx, ty + 18, withAlpha(0xC9D2DE, a));

		String name = stack.getHoverName().getString();
		float ns = Math.min(1.3F, maxW / (float) Math.max(1, this.font.width(name)));
		g.pose().pushMatrix();
		g.pose().translate(tx, ty + 31);
		g.pose().scale(ns, ns);
		g.centeredText(this.font, name, 1, 1, withAlpha(shade(rc, 0.25), a));
		g.centeredText(this.font, name, 0, 0, withAlpha(lerpColor(rc, 0xFFFFFF, 0.15), a));
		g.pose().popMatrix();

		// bandeau de rareté
		String label = rarityLabel(rar).toUpperCase(java.util.Locale.ROOT);
		int lw = this.font.width(label) + 26;
		int lx = tx - lw / 2;
		int ly = ty + 47;
		double shine = (r * 0.8) % 1.6;
		g.fill(lx, ly, lx + lw, ly + 14, withAlpha(shade(rc, 0.30), a));
		g.fillGradient(lx, ly, lx + lw, ly + 7, withAlpha(0xFFFFFF, a * 0.12), withAlpha(0xFFFFFF, 0));
		g.outline(lx, ly, lw, 14, withAlpha(rc, a));
		diamond(g, lx + 7, ly + 7, 2, withAlpha(rc, a));
		diamond(g, lx + lw - 8, ly + 7, 2, withAlpha(rc, a));
		if (shine < 1) {
			int sxp = lx + (int) (shine * lw);
			g.enableScissor(lx + 1, ly + 1, lx + lw - 1, ly + 13);
			g.fill(sxp, ly + 1, sxp + 2, ly + 13, withAlpha(0xFFFFFF, a * 0.12));
			g.fill(sxp + 2, ly + 1, sxp + 3, ly + 13, withAlpha(0xFFFFFF, a * 0.06));
			g.disableScissor();
		}
		g.centeredText(this.font, label, tx, ly + 3, withAlpha(lerpColor(rc, 0xFFFFFF, 0.45), a));
	}

	/** Halo doux : carrés tournés empilés (presque un disque), plus opaques au centre. */
	private static void drawGlow(GuiGraphicsExtractor g, int x, int y, int radius, int rgb, double a) {
		for (int ring = 0; ring < 5; ring++) {
			float s = radius * (1 - ring * 0.18F);
			for (int k = 0; k < 4; k++) {
				g.pose().pushMatrix();
				g.pose().translate(x, y);
				g.pose().rotate((float) (k * Math.PI / 8));
				int si = Math.round(s * 0.72F);
				g.fill(-si, -si, si, si, withAlpha(rgb, a * 0.03));
				g.pose().popMatrix();
			}
		}
	}

	/** Rayons qui tournent autour du fruit (dégradé : opaques au centre, transparents au bout). */
	private static void drawRays(GuiGraphicsExtractor g, int x, int y, int length, int count, float rot, int rgb, double a) {
		for (int i = 0; i < count; i++) {
			g.pose().pushMatrix();
			g.pose().translate(x, y);
			g.pose().rotate((float) (rot + i * 2 * Math.PI / count));
			g.fillGradient(-3, -length, 3, -6, withAlpha(rgb, 0), withAlpha(rgb, a));
			g.fillGradient(-1, -length, 1, -6, withAlpha(rgb, 0), withAlpha(rgb, Math.min(1, a * 1.8)));
			g.pose().popMatrix();
		}
	}

	private static void drawSparkles(GuiGraphicsExtractor g, int cx, int cy, double r, int rgb, double a, int count, int radius) {
		for (int i = 0; i < count; i++) {
			double ang = i * 2.399963 + r * (0.5 + (i % 5) * 0.12);
			double rad = radius * 0.55 + radius * 0.3 * Math.sin(r * 2 + i) + (i % 3) * 4;
			int x = cx + (int) (Math.cos(ang) * rad);
			int y = cy + (int) (Math.sin(ang) * rad * 0.85);
			double tw = 0.5 + 0.5 * Math.sin(r * 6 + i * 1.7);
			int col = withAlpha(i % 4 == 0 ? 0xFFFFFF : rgb, a * (0.35 + 0.65 * tw));
			g.fill(x - 1, y, x + 2, y + 1, col);
			g.fill(x, y - 1, x + 1, y + 2, col);
		}
	}

	// ------------------------------------------------------------------ bouton

	private void drawCloseButton(GuiGraphicsExtractor g, int mx, int my, int cx, int by, double time) {
		int bx = cx - BTN_W / 2;
		boolean on = closeEnabled();
		boolean hover = on && overButton(mx, my);
		if (on) {
			g.fill(bx + 2, by + 3, bx + BTN_W + 2, by + BTN_H + 3, 0x70000000);
			g.fillGradient(bx, by, bx + BTN_W, by + BTN_H, hover ? 0xFF7A5C1C : 0xFF4C3912, hover ? 0xFF4A3510 : 0xFF2A200A);
			g.fillGradient(bx + 1, by + 1, bx + BTN_W - 1, by + BTN_H / 2, 0x30FFFFFF, 0x00FFFFFF);
			g.outline(bx, by, BTN_W, BTN_H, hover ? UiUtil.GOLD_LIGHT : UiUtil.GOLD);
			g.centeredText(this.font, "FERMER", cx, by + 5, hover ? 0xFFFFFFFF : UiUtil.GOLD_LIGHT);
		} else {
			g.fill(bx, by, bx + BTN_W, by + BTN_H, 0xFF16141A);
			g.outline(bx, by, BTN_W, BTN_H, 0xFF3A3640);
			g.centeredText(this.font, "Patientez…", cx, by + 5, 0xFF6A6672);
		}
	}
}
