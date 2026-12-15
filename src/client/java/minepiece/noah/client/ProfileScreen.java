package minepiece.noah.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.MinePiece;
import minepiece.noah.ability.FruitCooldowns;
import minepiece.noah.ability.doku.DokuAbilities;
import minepiece.noah.ability.gomu.GomuAbilities;
import minepiece.noah.ability.gomu.GomuConfig;
import minepiece.noah.ability.phoenix.PhoenixConfig;
import minepiece.noah.client.crew.ClientCrew;
import minepiece.noah.client.crew.CrewInviteScreen;
import minepiece.noah.client.crew.CrewNameScreen;
import minepiece.noah.client.profile.FruitGuide;
import minepiece.noah.client.profile.RaceGuide;
import minepiece.noah.crew.Crew;
import minepiece.noah.crew.CrewManager;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.Faction;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.data.PlayerLevel;
import minepiece.noah.data.PlayerProfile;
import minepiece.noah.data.PlayerStats;
import minepiece.noah.data.Race;
import minepiece.noah.item.ModItems;
import minepiece.noah.level.LevelSystem;
import minepiece.noah.network.CrewActionPayload;
import minepiece.noah.network.CrewSyncPayload;
import minepiece.noah.network.StatAllocatePayload;
import minepiece.noah.stats.StatSystem;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/**
 * Fiche du joueur (touche O) : panneau bleu nuit et or, façon fiche de personnage.
 * En-tête (emblème, nom, faction, race, prime), colonne de gauche commune (portrait 3D, niveau, XP, Berrys)
 * et 5 onglets : PROFIL (aperçu cliquable), ÉQUIPAGE, FRUIT (fiche du fruit et de chaque technique),
 * RACE (bonus, malus, commandes) et STATS (points gagnés en montant de niveau).
 * Toutes les données sont lues en direct chaque image : l'écran se met à jour tout seul.
 *
 * Tout est dessiné dans un repère fixe de PW x PH unités, centré et réduit si l'écran est trop petit.
 */
public class ProfileScreen extends Screen {
	// ---- Textures (réutilisées du menu de création)
	private static final Identifier BERRY_ICON = MinePiece.id("textures/gui/berry.png");
	private static final Identifier HALO = MinePiece.id("textures/gui/menu/halo.png");
	private static final Identifier WHEEL = MinePiece.id("textures/gui/menu/wheel.png");
	private static final Identifier RACE_ICONS = MinePiece.id("textures/gui/menu/ref_race_icons.png");
	private static final Identifier EMBLEMS = MinePiece.id("textures/gui/menu/ref_emblems.png");

	// ---- Repère de la fiche
	private static final int PW = 420;
	private static final int PH = 236;
	/** Colonne de gauche (portrait, niveau, Berrys). */
	private static final int LX = 10;
	private static final int LW = 120;
	private static final int PORTRAIT_Y = 44;
	private static final int PORTRAIT_H = 130;
	/** Onglets et contenu. */
	private static final int CX = 140;
	private static final int CW = 270;
	private static final int TAB_Y = 44;
	private static final int TAB_H = 16;
	private static final int CY = 66;
	private static final int CH = 160;

	// ---- Palette
	private static final int EDGE = 0xFF2C3F5E;
	private static final int EDGE_DARK = 0xFF080D17;
	private static final int GOLD = 0xFFE2B33C;
	private static final int GOLD_LIGHT = 0xFFF5D76E;
	private static final int GOLD_DIM = 0xFF9C7A2C;
	private static final int TEXT = 0xFFEAF0F7;
	private static final int TEXT_DIM = 0xFF9AADC4;
	private static final int TEXT_FAINT = 0xFF62779A;
	private static final int RED = 0xFFF0584E;
	private static final int GREEN = 0xFF5BD07A;
	private static final int CYAN = 0xFF5CC8E8;
	private static final int PURPLE = 0xFFC08CF0;
	private static final int ORANGE = 0xFFFF9A4A;

	private enum Tab {
		PROFILE("Profil"), CREW("Équipage"), FRUIT("Fruit"), RACE("Race"), STATS("Stats");

		final String label;

		Tab(String label) {
			this.label = label;
		}
	}

	private Tab tab = Tab.PROFILE;

	/** Zones cliquables dessinées à l'image précédente, dans le repère de la fiche. */
	private record Hot(int x, int y, int w, int h, Runnable action) {}

	private final List<Hot> hots = new ArrayList<>();
	private boolean crewRequested = false;
	/** Action dangereuse en attente de confirmation (deuxième clic dans les 3 s). */
	private String confirmKey;
	private long confirmUntil;
	/** Maj enfoncée au dernier clic (placer 5 points d'un coup). */
	private boolean shiftClick;
	/** Défilement des onglets Fruit et Race (en unités), et hauteur de leur contenu à l'image précédente. */
	private final float[] scroll = new float[Tab.values().length];
	private final int[] contentHeight = new int[Tab.values().length];

	/** Placement de la fiche à l'écran (recalculé chaque image). */
	private float scale = 1.0F;
	private float originX;
	private float originY;

	public ProfileScreen() {
		super(Component.literal("Profil"));
	}

	/** crewTab = true : ouvre directement l'onglet Équipage (retour de l'éditeur de logo / des invitations). */
	public ProfileScreen(boolean crewTab) {
		this();
		if (crewTab) {
			this.tab = Tab.CREW;
		}
	}

	/** Comme l'inventaire : le jeu continue de tourner en solo. */
	@Override
	public boolean isPauseScreen() {
		return false;
	}

	// ------------------------------------------------------------------ entrées

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (ProfileKey.matches(event)) {
			this.onClose();
			return true;
		}
		int key = event.key();
		if (key == InputConstants.KEY_RIGHT || key == InputConstants.KEY_TAB) {
			cycleTab(1);
			return true;
		}
		if (key == InputConstants.KEY_LEFT) {
			cycleTab(-1);
			return true;
		}
		if (key == InputConstants.KEY_DOWN || key == InputConstants.KEY_UP) {
			scrollBy(key == InputConstants.KEY_DOWN ? 20 : -20);
			return true;
		}
		return super.keyPressed(event);
	}

	private void cycleTab(int direction) {
		Tab[] tabs = Tab.values();
		setTab(tabs[(this.tab.ordinal() + direction + tabs.length) % tabs.length]);
	}

	/** Change d'onglet ; une fiche à défilement repart toujours du haut. */
	private void setTab(Tab t) {
		if (t != this.tab) {
			this.scroll[t.ordinal()] = 0;
		}
		this.tab = t;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			this.shiftClick = event.hasShiftDown();
			int mx = localX(event.x());
			int my = localY(event.y());
			for (Hot h : new ArrayList<>(this.hots)) {
				if (UiUtil.inside(mx, my, h.x(), h.y(), h.w(), h.h())) {
					h.action().run();
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (scrollY != 0) {
			scrollBy((float) (-scrollY * 22));
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	private void scrollBy(float amount) {
		int i = this.tab.ordinal();
		this.scroll[i] = Math.max(0, Math.min(maxScroll(this.tab), this.scroll[i] + amount));
	}

	private int maxScroll(Tab t) {
		return Math.max(0, this.contentHeight[t.ordinal()] - CH);
	}

	private int localX(double screenX) {
		return (int) Math.floor((screenX - this.originX) / this.scale);
	}

	private int localY(double screenY) {
		return (int) Math.floor((screenY - this.originY) / this.scale);
	}

	// ------------------------------------------------------------------ accès pour les tests en jeu

	/** Centre d'un onglet, en coordonnées d'interface (pour cliquer dessus « comme un joueur »). */
	public double[] guiCenterOfTab(int index) {
		return new double[] {this.originX + (tabX(index) + tabW(index) / 2.0) * this.scale,
				this.originY + (TAB_Y + TAB_H / 2.0) * this.scale};
	}

	/** Centre de la zone de contenu des onglets, en coordonnées d'interface (molette). */
	public double[] guiCenterOfContent() {
		return new double[] {this.originX + (CX + CW / 2.0) * this.scale, this.originY + (CY + CH / 2.0) * this.scale};
	}

	/** Centre d'un bouton du capitaine en bas de l'onglet Équipage (0 Renommer, 1 Inviter, 2 Quitter, 3 Dissoudre). */
	public double[] guiCenterOfCrewButton(int index) {
		int bw = (CW - 9) / 4;
		return new double[] {this.originX + (CX + index * (bw + 3) + bw / 2.0) * this.scale,
				this.originY + (CY + CH - 18 + 9) * this.scale};
	}

	public String tabName() {
		return this.tab.label;
	}

	public float contentScroll() {
		return this.scroll[this.tab.ordinal()];
	}

	public int maxContentScroll() {
		return maxScroll(this.tab);
	}

	// ------------------------------------------------------------------ rendu

	/** Le fond est dessiné dans extractRenderState : on neutralise celui de Minecraft. */
	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		this.hots.clear();
		g.fillGradient(0, 0, this.width, this.height, 0xD0050A14, 0xF0020409);
		super.extractRenderState(g, mouseX, mouseY, delta);

		LocalPlayer player = this.minecraft.player;
		if (player == null) {
			return;
		}

		// Place la fiche : centrée, réduite seulement si l'écran est trop petit.
		this.scale = Math.min(1.0F, Math.min((this.width - 8) / (float) PW, (this.height - 8) / (float) PH));
		this.originX = Math.round((this.width - PW * this.scale) / 2.0F);
		this.originY = Math.round((this.height - PH * this.scale) / 2.0F);
		int mx = localX(mouseX);
		int my = localY(mouseY);

		beginPanel(g);
		drawFrame(g);
		drawHeader(g, player);
		drawPortraitBackdrop(g, player);
		endPanel(g);

		// Portrait 3D : ses bornes sont en coordonnées d'écran (hors de la mise à l'échelle de la fiche).
		int size = Math.round(52 * this.scale);
		InventoryScreen.extractEntityInInventoryFollowsMouse(g, sx(LX + 4), sy(PORTRAIT_Y + 4), sx(LX + LW - 4),
				sy(PORTRAIT_Y + PORTRAIT_H - 6), size, 0.0625F, mouseX, mouseY, player);

		beginPanel(g);
		drawLevelAndWallet(g, player);
		drawTabs(g, mx, my);
		switch (this.tab) {
			case PROFILE -> drawOverview(g, player, mx, my);
			case CREW -> drawCrew(g, player, mx, my);
			case FRUIT -> drawScrolling(g, Tab.FRUIT, top -> drawFruitSheet(g, player, top));
			case RACE -> drawScrolling(g, Tab.RACE, top -> drawRaceSheet(g, player, top));
			case STATS -> drawStats(g, player, mx, my);
		}
		endPanel(g);

		// ---- Aide sous la fiche
		int helpY = Math.round(this.originY + PH * this.scale) + 4;
		if (helpY + 9 <= this.height) {
			UiUtil.centered(g, this.font, "[" + ProfileKey.keyName() + "] ou Échap : fermer   ·   ← → : onglets   ·   molette : défiler",
					this.width / 2, helpY, TEXT_FAINT, false);
		}
	}

	private void beginPanel(GuiGraphicsExtractor g) {
		g.pose().pushMatrix();
		g.pose().translate(this.originX, this.originY);
		g.pose().scale(this.scale, this.scale);
	}

	private void endPanel(GuiGraphicsExtractor g) {
		g.pose().popMatrix();
	}

	private int sx(float x) {
		return Math.round(this.originX + x * this.scale);
	}

	private int sy(float y) {
		return Math.round(this.originY + y * this.scale);
	}

	// ------------------------------------------------------------------ cadre et en-tête

	private void drawFrame(GuiGraphicsExtractor g) {
		// Ombre portée, fond bleu nuit, quadrillage de carte marine très léger
		g.fill(-4, -3, PW + 4, PH + 5, 0x50000000);
		g.fillGradient(0, 0, PW, PH, 0xF6132038, 0xF60A1120);
		for (int x = 16; x < PW; x += 16) {
			g.fill(x, 40, x + 1, PH - 2, 0x07FFFFFF);
		}
		for (int y = 48; y < PH; y += 16) {
			g.fill(2, y, PW - 2, y + 1, 0x07FFFFFF);
		}
		// Bordures : sombre, filet or, second filet fin
		g.outline(0, 0, PW, PH, EDGE_DARK);
		g.outline(1, 1, PW - 2, PH - 2, GOLD_DIM);
		g.outline(3, 3, PW - 6, PH - 6, 0x30E2B33C);
		corners(g, 1, 1, PW - 2, PH - 2, 12, GOLD);
		// Bandeau de l'en-tête
		g.fillGradient(2, 2, PW - 2, 38, 0x40E2B33C, 0x00E2B33C);
		fadeLine(g, 6, PW - 6, 38, 0xE2B33C, 0xC0);
	}

	private void drawHeader(GuiGraphicsExtractor g, LocalPlayer player) {
		PlayerProfile profile = player.getAttached(ModAttachments.PROFILE);

		// ---- Emblème de la faction
		emblem(g, profile == null ? null : profile.faction(), 10, 7, 30, 23);

		// ---- Nom
		String name = player.getName().getString().toUpperCase(Locale.ROOT);
		fitScaled(g, name, 46, 5, 220, 2.0F, TEXT, true);

		// ---- Faction · race
		if (profile != null) {
			String faction = profile.faction().displayName();
			g.text(this.font, faction, 46, 25, UiUtil.color(profile.faction()), true);
			int x = 46 + this.font.width(faction);
			g.text(this.font, "  ·  ", x, 25, TEXT_FAINT, true);
			x += this.font.width("  ·  ");
			g.text(this.font, profile.race().displayName(), x, 25, UiUtil.color(profile.race()), true);
		} else {
			g.text(this.font, "Profil non créé", 46, 25, TEXT_DIM, true);
		}

		// ---- Prime (en haut à droite)
		long bounty = ModAttachments.bounty(player);
		String label = "PRIME";
		g.text(this.font, label, PW - 12 - this.font.width(label), 6, GOLD, true);
		String amount = UiUtil.BERRY + " " + UiUtil.formatBerries(bounty);
		float s = Math.min(2.0F, 150F / this.font.width(amount));
		float w = this.font.width(amount) * s;
		UiUtil.scaled(g, this.font, amount, PW - 12 - w, 16 + (9 * 2.0F - 9 * s) / 2F, s, RED, true);
	}

	// ------------------------------------------------------------------ colonne de gauche

	private void drawPortraitBackdrop(GuiGraphicsExtractor g, LocalPlayer player) {
		PlayerProfile profile = player.getAttached(ModAttachments.PROFILE);
		int tint = profile == null ? 0x5C8CC8 : UiUtil.color(profile.faction()) & 0xFFFFFF;
		int x0 = LX;
		int y0 = PORTRAIT_Y;
		g.fillGradient(x0, y0, x0 + LW, y0 + PORTRAIT_H, 0xFF182844, 0xFF0A1322);
		// halo de la couleur de la faction
		blit(g, HALO, x0 + LW / 2F - 62, y0 + 6, 124, 124, 0, 0, 128, 128, 128, 128, 0x78000000 | tint);
		// gouvernail qui tourne lentement en filigrane
		float angle = (System.currentTimeMillis() % 120000L) / 120000F * (float) (Math.PI * 2);
		g.pose().pushMatrix();
		g.pose().translate(x0 + LW / 2F, y0 + 62);
		g.pose().rotate(angle);
		blit(g, WHEEL, -50, -50, 100, 100, 0, 0, 64, 64, 64, 64, 0x1EE2B33C);
		g.pose().popMatrix();
		// socle (ombre au sol)
		blit(g, HALO, x0 + LW / 2F - 40, y0 + PORTRAIT_H - 22, 80, 16, 0, 0, 128, 128, 128, 128, 0xB0000000);
		g.outline(x0, y0, LW, PORTRAIT_H, EDGE);
		corners(g, x0, y0, LW, PORTRAIT_H, 7, GOLD_DIM);
	}

	private void drawLevelAndWallet(GuiGraphicsExtractor g, LocalPlayer player) {
		PlayerLevel level = ModAttachments.level(player);
		boolean max = LevelSystem.isMaxLevel(level.level());

		// ---- Niveau et XP
		int y = PORTRAIT_Y + PORTRAIT_H + 6;
		g.text(this.font, "NIVEAU", LX, y, GOLD, true);
		g.text(this.font, bold(String.valueOf(level.level())), LX + this.font.width("NIVEAU") + 4, y, TEXT, true);
		String xp = max ? "MAX" : level.xp() + " / " + LevelSystem.xpToNext(level.level());
		UiUtil.fit(g, this.font, xp, LX + LW - Math.min(54, this.font.width(xp)), y, 54, TEXT_DIM, true);

		int by = y + 11;
		bar(g, LX, by, LW, 7, max ? 1.0F : (float) LevelSystem.progress(level), GOLD_LIGHT, 0xFFD98E1F, 10);

		// ---- Berrys (le portefeuille)
		int wy = by + 13;
		card(g, LX, wy, LW, 20, false);
		blit(g, BERRY_ICON, LX + 4, wy + 3, 14, 14, 0, 0, 64, 64, 64, 64, 0xFFFFFFFF);
		g.text(this.font, "Berrys", LX + 21, wy + 6, TEXT_DIM, true);
		String wallet = UiUtil.formatBerries(ModAttachments.berries(player));
		int ww = Math.min(this.font.width(wallet), LW - 64);
		UiUtil.fit(g, this.font, wallet, LX + LW - 5 - ww, wy + 6, LW - 64, GOLD_LIGHT, true);
	}

	// ------------------------------------------------------------------ onglets

	private static int tabX(int i) {
		return CX + i * CW / Tab.values().length;
	}

	private static int tabW(int i) {
		return tabX(i + 1) - tabX(i);
	}

	private void drawTabs(GuiGraphicsExtractor g, int mx, int my) {
		Tab[] tabs = Tab.values();
		g.fill(CX, TAB_Y, CX + CW, TAB_Y + TAB_H, 0x400A1222);
		for (int i = 0; i < tabs.length; i++) {
			Tab t = tabs[i];
			int x = tabX(i);
			int w = tabW(i);
			boolean selected = t == this.tab;
			boolean hover = !selected && UiUtil.inside(mx, my, x, TAB_Y, w, TAB_H);
			if (selected) {
				g.fillGradient(x, TAB_Y, x + w, TAB_Y + TAB_H, 0x08E2B33C, 0x48E2B33C);
				g.fill(x, TAB_Y + TAB_H - 2, x + w, TAB_Y + TAB_H, GOLD);
			} else if (hover) {
				g.fill(x, TAB_Y, x + w, TAB_Y + TAB_H, 0x18FFFFFF);
			}
			if (i > 0) {
				g.fill(x, TAB_Y + 4, x + 1, TAB_Y + TAB_H - 4, 0x30FFFFFF);
			}
			int color = selected ? GOLD_LIGHT : hover ? TEXT : TEXT_DIM;
			UiUtil.centered(g, this.font, t.label, x + w / 2, TAB_Y + 4, color, true);
			this.hots.add(new Hot(x, TAB_Y, w, TAB_H, () -> setTab(t)));
		}
		g.fill(CX, TAB_Y + TAB_H, CX + CW, TAB_Y + TAB_H + 1, EDGE);
	}

	// ------------------------------------------------------------------ onglet PROFIL (aperçu)

	private void drawOverview(GuiGraphicsExtractor g, LocalPlayer player, int mx, int my) {
		requestCrew();
		PlayerProfile profile = player.getAttached(ModAttachments.PROFILE);
		DevilFruit fruit = player.getAttached(ModAttachments.FRUIT);

		// ---- Fruit (pleine largeur)
		int y = CY;
		boolean hover = overviewCard(g, CX, y, CW, 48, "FRUIT DU DÉMON", 50, Tab.FRUIT, mx, my);
		iconBox(g, CX + 5, y + 5, 38, 38);
		if (fruit != null) {
			item(g, new ItemStack(ModItems.of(fruit)), CX + 8, y + 8, 2.0F);
			FruitGuide.Entry info = FruitGuide.of(fruit);
			UiUtil.fit(g, this.font, fruit.displayName(), CX + 50, y + 16, CW - 58, TEXT, true);
			int cx = CX + 50;
			cx += chip(g, cx, y + 30, info.type(), typeColor(info.type())) + 3;
			chip(g, cx, y + 30, fruit.abilityCount() + " techniques", GOLD);
		} else {
			UiUtil.centeredScaled(g, this.font, "?", CX + 24, y + 15, 2.0F, TEXT_FAINT, true);
			g.text(this.font, "Aucun fruit", CX + 50, y + 16, TEXT, true);
			g.text(this.font, "Trouve et mange un fruit du démon.", CX + 50, y + 29, TEXT_DIM, true);
		}
		seeMore(g, CX + CW, y + 5, hover);

		// ---- Race et faction
		int half = (CW - 6) / 2;
		int x2 = CX + half + 6;
		y = CY + 54;
		hover = overviewCard(g, CX, y, half, 50, "RACE", 6, Tab.RACE, mx, my);
		if (profile != null) {
			Race race = profile.race();
			raceIcon(g, race, CX + 5, y + 17, 32, 23);
			UiUtil.fit(g, this.font, race.displayName(), CX + 42, y + 17, half - 46, UiUtil.color(race), true);
			List<String> lines = wrap(RaceGuide.of(race).bonuses().get(0), half - 46, 2);
			for (int i = 0; i < lines.size(); i++) {
				g.text(this.font, lines.get(i), CX + 42, y + 28 + i * 9, TEXT_DIM, true);
			}
		}
		seeMore(g, CX + half, y + 5, hover);

		hover = overviewCard(g, x2, y, half, 50, "FACTION", 6, Tab.RACE, mx, my);
		if (profile != null) {
			Faction faction = profile.faction();
			emblem(g, faction, x2 + 5, y + 17, 30, 23);
			UiUtil.fit(g, this.font, faction.displayName(), x2 + 40, y + 17, half - 44, UiUtil.color(faction), true);
			List<String> lines = wrap(faction.description(), half - 44, 2);
			for (int i = 0; i < lines.size(); i++) {
				g.text(this.font, lines.get(i), x2 + 40, y + 28 + i * 9, TEXT_DIM, true);
			}
		}
		seeMore(g, x2 + half, y + 5, hover);

		// ---- Équipage et stats
		y = CY + 110;
		hover = overviewCard(g, CX, y, half, 50, "ÉQUIPAGE", 6, Tab.CREW, mx, my);
		iconBox(g, CX + 5, y + 16, 28, 28);
		CrewSyncPayload data = ClientCrew.get();
		CrewSyncPayload.Info info = data == null ? null : data.info();
		if (info != null) {
			ClientCrew.drawLogo(g, info.logo(), CX + 7, y + 18, 2);
			UiUtil.fit(g, this.font, info.name(), CX + 38, y + 18, half - 42, TEXT, true);
			g.text(this.font, info.members().size() + " membre" + (info.members().size() > 1 ? "s" : ""), CX + 38, y + 30, TEXT_DIM, true);
		} else {
			UiUtil.centered(g, this.font, "?", CX + 19, y + 26, TEXT_FAINT, true);
			g.text(this.font, data == null ? "..." : "Aucun", CX + 38, y + 18, TEXT, true);
			String hint = data != null && !data.allowed() ? "Indisponible" : "Crée ou rejoins-en un";
			UiUtil.fit(g, this.font, hint, CX + 38, y + 30, half - 42, TEXT_DIM, true);
		}
		seeMore(g, CX + half, y + 5, hover);

		hover = overviewCard(g, x2, y, half, 50, "STATS", 6, Tab.STATS, mx, my);
		PlayerStats stats = ModAttachments.stats(player);
		if (stats.points() > 0) {
			g.text(this.font, bold(String.valueOf(stats.points())), x2 + 6, y + 18, GREEN, true);
			g.text(this.font, "point" + (stats.points() > 1 ? "s" : "") + " à placer", x2 + 8 + this.font.width(bold(String.valueOf(stats.points()))), y + 18, TEXT, true);
		} else {
			g.text(this.font, "Tous les points placés", x2 + 6, y + 18, TEXT_DIM, true);
		}
		int bw = (half - 12 - 4 * 3) / 5;
		for (int stat = 0; stat < PlayerStats.COUNT; stat++) {
			int bx = x2 + 6 + stat * (bw + 3);
			bar(g, bx, y + 34, bw, 4, stats.get(stat) / (float) StatSystem.MAX_PER_STAT, STAT_COLORS[stat], STAT_COLORS[stat], 0);
		}
		seeMore(g, x2 + half, y + 5, hover);
	}

	/** Carte de l'aperçu : fond, titre, survol ; un clic ouvre l'onglet `target` (null : pas cliquable). */
	private boolean overviewCard(GuiGraphicsExtractor g, int x, int y, int w, int h, String title, int titleX, Tab target, int mx, int my) {
		boolean hover = target != null && UiUtil.inside(mx, my, x, y, w, h);
		card(g, x, y, w, h, hover);
		g.text(this.font, title, x + titleX, y + 5, GOLD, true);
		if (target != null) {
			this.hots.add(new Hot(x, y, w, h, () -> setTab(target)));
		}
		return hover;
	}

	/** « Détails › » en haut à droite d'une carte cliquable. */
	private void seeMore(GuiGraphicsExtractor g, int right, int y, boolean hover) {
		String s = "Détails ›";
		g.text(this.font, s, right - 6 - this.font.width(s), y, hover ? GOLD_LIGHT : TEXT_FAINT, true);
	}

	// ------------------------------------------------------------------ onglets à défilement (Fruit, Race)

	private interface Sheet {
		/** Dessine le contenu à partir de `top` et renvoie sa hauteur totale. */
		int draw(int top);
	}

	private void drawScrolling(GuiGraphicsExtractor g, Tab t, Sheet sheet) {
		int i = t.ordinal();
		this.scroll[i] = Math.max(0, Math.min(maxScroll(t), this.scroll[i]));
		g.enableScissor(CX, CY, CX + CW, CY + CH);
		this.contentHeight[i] = sheet.draw(CY - Math.round(this.scroll[i]));
		g.disableScissor();
		this.scroll[i] = Math.max(0, Math.min(maxScroll(t), this.scroll[i]));

		int max = maxScroll(t);
		if (max > 0) {
			// barre de défilement, et fondu en bas tant qu'il reste du contenu
			int trackX = CX + CW - 3;
			g.fill(trackX, CY, trackX + 2, CY + CH, 0x30FFFFFF);
			int thumbH = Math.max(14, CH * CH / this.contentHeight[i]);
			int thumbY = CY + Math.round((CH - thumbH) * (this.scroll[i] / max));
			g.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, GOLD);
			if (this.scroll[i] < max - 1) {
				g.fillGradient(CX, CY + CH - 12, CX + CW - 4, CY + CH, 0x000A1120, 0xE00A1120);
			}
		}
	}

	// ------------------------------------------------------------------ onglet FRUIT

	private int drawFruitSheet(GuiGraphicsExtractor g, LocalPlayer player, int top) {
		// Lu en direct : change tout seul quand le joueur mange un fruit ou perd son pouvoir.
		DevilFruit fruit = player.getAttached(ModAttachments.FRUIT);
		int x = CX;
		int w = CW - 7;
		int y = top;

		if (fruit == null) {
			card(g, x, y, w, 70, false);
			UiUtil.centeredScaled(g, this.font, "Sans fruit", x + w / 2, y + 14, 2.0F, TEXT, true);
			UiUtil.centered(g, this.font, "Trouve et mange un fruit du démon", x + w / 2, y + 38, TEXT_DIM, true);
			UiUtil.centered(g, this.font, "pour obtenir ses pouvoirs.", x + w / 2, y + 49, TEXT_DIM, true);
			return 70;
		}
		FruitGuide.Entry info = FruitGuide.of(fruit);
		String[] intro = splitDescription(fruit.description());

		// ---- En-tête : icône, nom, surnom du fruit, type et personnage
		card(g, x, y, w, 50, false);
		iconBox(g, x + 5, y + 5, 40, 40);
		item(g, new ItemStack(ModItems.of(fruit)), x + 9, y + 9, 2.0F);
		// Gomu Gomu no Mi éveillé (Gear 5) : sa vraie nature n'apparaît qu'après l'éveil (secret avant)
		boolean nika = fruit == DevilFruit.GOMU_GOMU_NO_MI && minepiece.noah.ability.gomu.gear5.Gear5.awakened(player);
		fitBold(g, nika ? "Hito Hito no Mi, modèle Nika" : fruit.displayName(), x + 52, y + 6, w - 58, GOLD_LIGHT, true);
		if (intro[0] != null) {
			UiUtil.fit(g, this.font, nika ? "« Gomu Gomu no Mi » : son vrai nom était caché" : intro[0], x + 52, y + 18, w - 58, TEXT_DIM, true);
		}
		int cx = x + 52;
		String type = nika ? "Zoan mythique" : info.type();
		cx += chip(g, cx, y + 32, type, nika ? 0xFFFFF5D6 : typeColor(info.type())) + 3;
		if (nika) {
			cx += chip(g, cx, y + 32, "Éveil débloqué", GOLD_LIGHT) + 3;
		}
		if (info.user() != null && !info.user().isEmpty()) {
			chip(g, cx, y + 32, info.user(), TEXT_DIM);
		}
		y += 56;

		// ---- Description
		y = paragraph(g, intro[1], x + 2, y, w - 4, TEXT);
		if (info.transform() != null && !info.transform().isEmpty()) {
			y += 2;
			y = paragraph(g, info.transform(), x + 2, y, w - 4, CYAN);
		}
		y += 4;

		// ---- Passifs
		if (!info.passives().isEmpty()) {
			y = section(g, "PASSIFS", x, y, w);
			for (String p : info.passives()) {
				g.fill(x + 3, y + 3, x + 6, y + 6, GOLD);
				y = paragraph(g, p, x + 10, y, w - 12, TEXT) + 1;
			}
			y += 4;
		}

		// ---- Techniques (W, X, C, V)
		boolean soru = fruit == DevilFruit.SORU_SORU_NO_MI;
		y = section(g, soru ? "TECHNIQUES · KIT PROMETHEUS" : "TECHNIQUES", x, y, w);
		int count = Math.min(info.attacks().size(), soru ? 4 : fruit.abilityCount());
		// Recharges : la même source que le code des techniques (FruitCooldowns), jamais les valeurs d'affichage de DevilFruit.
		// Logos : les mêmes que la barre d'attaques (FruitHud.abilityIcon) ; le Gomu montre ceux de sa forme de base ici.
		for (int slot = 0; slot < count; slot++) {
			Identifier icon = FruitHud.abilityIcon(fruit, slot, fruit == DevilFruit.GOMU_GOMU_NO_MI ? GomuAbilities.BASE : -1);
			y = attackCard(g, x, y, w, icon, keyLabel(slot), fruit.abilityName(slot), FruitCooldowns.ticks(fruit, slot), info.attacks().get(slot)) + 4;
		}
		String note = cooldownNote(fruit);
		if (note != null) {
			y = paragraph(g, note, x + 2, y, w - 4, TEXT_DIM) + 2;
		}

		// ---- Groupes supplémentaires (kit Zeus, Gear Second...)
		for (FruitGuide.Extra extra : info.extras()) {
			y += 2;
			y = section(g, extra.title().toUpperCase(Locale.ROOT), x, y, w);
			for (int j = 0; j < extra.attacks().size(); j++) {
				String name = j < extra.names().size() ? extra.names().get(j) : "?";
				int cooldown = -1;
				Identifier icon = null;
				if (soru && 4 + j < fruit.abilityCount()) {
					cooldown = FruitCooldowns.ticks(fruit, 4 + j);
					icon = FruitHud.abilityIcon(fruit, 4 + j, -1);   // kit Zeus : logos 4..7
				} else if (fruit == DevilFruit.GOMU_GOMU_NO_MI) {
					cooldown = GomuAbilities.cooldownTicks(GomuAbilities.SECOND, j);
					icon = FruitHud.abilityIcon(fruit, j, GomuAbilities.SECOND);   // logos Jet du Gear Second
				}
				y = attackCard(g, x, y, w, icon, keyLabel(j), name, cooldown, extra.attacks().get(j)) + 4;
			}
		}
		if (nika) {
			y = gear5Sheet(g, player, fruit, x, y, w);
		}
		return y - top;
	}

	/** Gear 5 (après l'éveil seulement) : disponibilité, recharge, bonus, mouvements et les 4 techniques. */
	private int gear5Sheet(GuiGraphicsExtractor g, LocalPlayer player, DevilFruit fruit, int x, int y, int w) {
		var cfg = minepiece.noah.ability.gomu.gear5.Gear5Config.get();
		var state = minepiece.noah.ability.gomu.gear5.Gear5.state(player);
		var save = minepiece.noah.ability.gomu.gear5.Gear5.save(player);
		long now = player.level().getGameTime();
		y += 2;
		y = section(g, ("Gear 5 · éveil (" + AbilityKeys.formHumanLabel() + " depuis le Gear Second)").toUpperCase(Locale.ROOT), x, y, w);
		String status;
		int color;
		switch (state.phase()) {
			case minepiece.noah.ability.gomu.gear5.Gear5Timeline.AWAKENING, minepiece.noah.ability.gomu.gear5.Gear5Timeline.TRANSITION -> {
				status = "En cours d'éveil";
				color = 0xFFFFFFFF;
			}
			case minepiece.noah.ability.gomu.gear5.Gear5Timeline.ACTIVE -> {
				status = "Actif : encore " + Math.max(0, (state.phaseEnd() - now + 19) / 20) + " s";
				color = 0xFFFFFFFF;
			}
			case minepiece.noah.ability.gomu.gear5.Gear5Timeline.EXITING -> {
				status = "Retour à la normale";
				color = TEXT_DIM;
			}
			case minepiece.noah.ability.gomu.gear5.Gear5Timeline.EXHAUSTED -> {
				status = "Épuisé : encore " + Math.max(0, (state.phaseEnd() - now + 19) / 20) + " s";
				color = 0xFF8A8F96;
			}
			default -> {
				long cd = save.cooldownEnd() - now;
				status = cd > 0 ? "Recharge : encore " + (cd + 19) / 20 + " s" : "Disponible";
				color = cd > 0 ? TEXT_DIM : GOLD_LIGHT;
			}
		}
		y = paragraph(g, status, x + 2, y, w - 4, color) + 2;
		String[] lines = {
				"Dure " + cfg.activeSeconds + " s, puis " + cfg.exhaustionSeconds + " s d'épuisement et " + cfg.cooldownSeconds + " s de recharge.",
				"Dégâts physiques +" + Math.round(cfg.physicalDamageBonus * 100) + " %, vitesse +" + Math.round(cfg.speedBonus * 100)
						+ " %, résistance +" + Math.round(cfg.damageResistance * 100) + " %, sauts x" + Math.round(cfg.jumpHeightFactor)
						+ ", aucune blessure de chute.",
				"Le monde devient élastique : le sol se creuse sous tes pieds et rebondit, tu cours sur les murs et sur l'eau, tu rebondis contre les murs.",
				"Super saut : accroupi + saut maintenus, relâche le saut (5 à 35 blocs). Saut maintenu à l'atterrissage : le sol te renvoie.",
				"Bouclier : main vide, clic droit maintenu vers le sol devant toi : un tapis de terrain arrête et renvoie les projectiles.",
				"Clic gauche : combo de 4 coups étirés, le dernier fait onduler le terrain."};
		for (String l : lines) {
			g.fill(x + 3, y + 3, x + 6, y + 6, GOLD);
			y = paragraph(g, l, x + 10, y, w - 12, TEXT) + 1;
		}
		y += 3;
		int[] cds = {cfg.gigantCooldownSeconds, cfg.kaminariCooldownSeconds, cfg.gatlingCooldownSeconds, cfg.bajrangCooldownSeconds};
		FruitGuide.Attack[] attacks = {
				new FruitGuide.Attack("Ton corps gonfle jusqu'à " + Math.round(cfg.gigantHeight) + " blocs de haut en " + cfg.gigantGrowSeconds
						+ " s (s'il y a la place) : chaque pas fait onduler le sol et repousse tout autour, " + Math.round(cfg.gigantSeconds) + " s.", false, "Gear 5"),
				new FruitGuide.Attack("Tu attrapes un éclair dans le ciel et le tiens comme une corde ; relâche pour le lancer sur la cible visée : "
						+ "foudre et onde de choc, plus fortes si tu l'as tenu longtemps.", true, "Gear 5"),
				new FruitGuide.Attack("Une rafale de poings étirés (8 à 16 visibles) frappe en continu dans un cône devant toi, jusqu'à "
						+ Math.round(cfg.gatlingMaxSeconds) + " s ; un dernier coup énorme projette tout.", true, "Gear 5"),
				new FruitGuide.Attack("Ton bras grossit derrière toi jusqu'à " + Math.round(cfg.bajrangMaxSeconds) + " s (3 à 25 blocs de diamètre) ; "
						+ "relâche pour l'abattre sur la zone visée : le terrain ondule jusqu'à 25 blocs.", true, "Gear 5")};
		for (int j = 0; j < 4; j++) {
			Identifier icon = FruitHud.abilityIcon(fruit, j, 4);
			y = attackCard(g, x, y, w, icon, keyLabel(j), minepiece.noah.ability.gomu.gear5.Gear5Abilities.NAMES[j], cds[j] * 20, attacks[j]) + 4;
		}
		return y;
	}

	/** Ce qui change les recharges affichées (lu dans les mêmes réglages que le jeu), ou null. */
	private static String cooldownNote(DevilFruit fruit) {
		return switch (fruit) {
			case TORI_TORI_NO_MI_PHOENIX -> "Recharges en forme hybride, sans maîtrise : la maîtrise les réduit jusqu'à "
					+ Math.round(PhoenixConfig.get().masteryCooldownReduction * 100) + " % ; en forme Phénix, la Tempête recharge 3 s de plus.";
			case DOKU_DOKU_NO_MI -> "Pendant le Venom Demon, les recharges de " + keyLabel(0) + ", " + keyLabel(1) + " et " + keyLabel(2)
					+ " sont réduites de " + Math.round((1 - DokuAbilities.DEMON_COOLDOWN) * 100) + " %.";
			case GOMU_GOMU_NO_MI -> "Gear Second (" + AbilityKeys.formHumanLabel().toUpperCase(Locale.ROOT) + ") : dure "
					+ GomuConfig.get().gear2DurationSeconds + " s, puis " + GomuConfig.get().gear2CooldownSeconds + " s avant de pouvoir le relancer.";
			default -> null;
		};
	}

	/**
	 * Une technique : logo (celui de la barre d'attaques, avec sa touche en petit dans le coin), nom, recharge, pastilles
	 * (maintenir, formes) et description. Sans logo (icon null ou texture absente) : la touche seule, en grand.
	 */
	private int attackCard(GuiGraphicsExtractor g, int x, int y, int w, Identifier icon, String key, String name, int cooldownTicks,
			FruitGuide.Attack attack) {
		List<String> lines = wrap(attack.summary(), w - 34, 6);
		boolean chips = attack.hold() || (attack.forms() != null && !attack.forms().isEmpty());
		int h = 18 + (chips ? 13 : 0) + lines.size() * 10 + 2;
		card(g, x, y, w, h, false);
		g.fill(x, y + 1, x + 2, y + h - 1, GOLD_DIM);
		if (hasTexture(icon)) {
			abilityLogo(g, x + 5, y + 5, icon, key);
		} else {
			keyBadge(g, x + 6, y + 4, key);
		}

		int right = x + w - 5;
		if (cooldownTicks > 0) {
			String cd = seconds(cooldownTicks);
			int cw = this.font.width(cd) + 6;
			right -= cw;
			chip(g, right, y + 5, cd, TEXT_DIM);
			right -= 3;
		}
		fitBold(g, name, x + 30, y + 6, right - x - 32, TEXT, true);

		int ty = y + 18;
		if (chips) {
			int cx = x + 30;
			if (attack.hold()) {
				cx += chip(g, cx, ty, "Maintenir", CYAN) + 3;
			}
			if (attack.forms() != null && !attack.forms().isEmpty()) {
				chip(g, cx, ty, attack.forms(), GREEN);
			}
			ty += 13;
		}
		for (String line : lines) {
			g.text(this.font, line, x + 30, ty, TEXT_DIM, true);
			ty += 10;
		}
		return y + h;
	}

	/** Touche affichée pour la technique n (la vraie touche du joueur, même s'il l'a changée). */
	private static String keyLabel(int slot) {
		int s = slot % 4;
		return (s < 3 ? AbilityKeys.label(s) : AbilityKeys.formLabel()).toUpperCase(Locale.ROOT);
	}

	/**
	 * Coupe la description du fruit : [0] = son surnom (« Fruit du Feu »), [1] = le texte sans l'en-tête
	 * ni la liste des techniques (elles ont chacune leur fiche).
	 */
	private static String[] splitDescription(String description) {
		String epithet = null;
		String body = description;
		int paren = description.indexOf(" (");
		int colon = description.indexOf(") : ");
		if (paren > 0 && paren < 48 && colon > paren) {
			epithet = description.substring(0, paren);
			body = description.substring(colon + 4);
		}
		for (String cut : new String[] {" Quatre techniques", " Deux kits", " Le Rokushiki"}) {
			int i = body.indexOf(cut);
			if (i > 0) {
				body = body.substring(0, i);
			}
		}
		body = body.trim();
		if (!body.isEmpty()) {
			body = Character.toUpperCase(body.charAt(0)) + body.substring(1);
		}
		return new String[] {epithet, body};
	}

	private static int typeColor(String type) {
		String t = type.toLowerCase(Locale.ROOT);
		if (t.contains("mythique")) {
			return GOLD_LIGHT;
		}
		if (t.startsWith("logia")) {
			return ORANGE;
		}
		if (t.startsWith("zoan")) {
			return GREEN;
		}
		return PURPLE;
	}

	/** 30 -> "1,5 s", 160 -> "8 s". */
	private static String seconds(int ticks) {
		return ticks % 20 == 0 ? (ticks / 20) + " s" : String.format(Locale.FRENCH, "%.1f s", ticks / 20.0);
	}

	// ------------------------------------------------------------------ onglet RACE

	private int drawRaceSheet(GuiGraphicsExtractor g, LocalPlayer player, int top) {
		PlayerProfile profile = player.getAttached(ModAttachments.PROFILE);
		int x = CX;
		int w = CW - 7;
		int y = top;
		if (profile == null) {
			card(g, x, y, w, 40, false);
			UiUtil.centered(g, this.font, "Profil non créé", x + w / 2, y + 16, TEXT_DIM, true);
			return 40;
		}
		Race race = profile.race();
		RaceGuide.Entry info = RaceGuide.of(race);
		int color = UiUtil.color(race);

		// ---- En-tête
		card(g, x, y, w, 50, false);
		g.fill(x, y + 1, x + 2, y + 49, color);
		iconBox(g, x + 6, y + 5, 40, 40);
		raceIcon(g, race, x + 8, y + 12, 36, 26);
		fitBold(g, race.displayName(), x + 54, y + 7, w - 60, color, true);
		g.text(this.font, "Race", x + 54, y + 19, TEXT_DIM, true);
		int cx = x + 54;
		if (race == Race.LUNARIAN) {
			// état actuel de la flamme (touche H) : un seul des deux bonus est actif
			boolean lit = minepiece.noah.data.RaceEffects.lunarianFlameLit(player);
			cx += chip(g, cx, y + 32, lit ? "Flamme allumée" : "Flamme éteinte", lit ? 0xFFFF9A3C : 0xFFB0B0B8) + 3;
		} else if (race.hasWings()) {
			cx += chip(g, cx, y + 32, "Ailes", CYAN) + 3;
		}
		if (race == Race.FISHMAN) {
			cx += chip(g, cx, y + 32, "Aquatique", CYAN) + 3;
		}
		chip(g, cx, y + 32, profile.faction().displayName(), UiUtil.color(profile.faction()));
		y += 56;

		// ---- Description
		y = paragraph(g, race.description(), x + 2, y, w - 4, TEXT) + 4;

		// ---- Bonus
		y = section(g, "BONUS", x, y, w);
		for (String b : info.bonuses()) {
			g.text(this.font, "+", x + 2, y, GREEN, true);
			y = paragraph(g, b, x + 10, y, w - 12, TEXT) + 1;
		}
		y += 4;

		// ---- Faction
		y = section(g, "FACTION", x, y, w);
		Faction faction = profile.faction();
		card(g, x, y, w, 32, false);
		emblem(g, faction, x + 5, y + 4, 30, 23);
		g.text(this.font, bold(faction.displayName()), x + 40, y + 5, UiUtil.color(faction), true);
		UiUtil.fit(g, this.font, faction.description(), x + 40, y + 18, w - 46, TEXT_DIM, true);
		y += 32;
		return y - top;
	}

	// ------------------------------------------------------------------ onglet STATS

	private static final String[] STAT_NAMES = {"Vitalité", "Épée", "Pistolet", "Fruit", "Mêlée"};
	private static final int[] STAT_COLORS = {0xFFF0584E, 0xFF84D4EC, 0xFFE8C850, 0xFFC08CF0, 0xFFFF9A4A};

	private static String statBonus(int stat, int value) {
		return switch (stat) {
			case PlayerStats.HP -> "+" + Math.round(value * StatSystem.HP_PER_POINT) + " PV max";
			case PlayerStats.SWORD -> "+" + Math.round(value * StatSystem.SWORD_PER_POINT * 100) + " % dégâts au sabre";
			case PlayerStats.GUN -> "+" + Math.round(value * StatSystem.GUN_PER_POINT * 100) + " % dégâts des tirs";
			case PlayerStats.FRUIT -> "+" + Math.round(value * StatSystem.FRUIT_PER_POINT * 100) + " % dégâts du fruit";
			default -> String.format(Locale.FRENCH, "+%.1f dégâts à mains nues", value * StatSystem.MELEE_PER_POINT);
		};
	}

	private void drawStats(GuiGraphicsExtractor g, LocalPlayer player, int mx, int my) {
		PlayerStats stats = ModAttachments.stats(player);
		int points = stats.points();

		// ---- Points à placer
		card(g, CX, CY, CW, 24, false);
		// à gauche : le nombre en grand, puis le libellé et le gain par niveau
		String count = String.valueOf(points);
		UiUtil.scaled(g, this.font, count, CX + 7, CY + 4, 2.0F, points > 0 ? GREEN : TEXT_FAINT, true);
		int lx = CX + 13 + this.font.width(count) * 2;
		g.text(this.font, "POINTS À PLACER", lx, CY + 3, GOLD, true);
		g.text(this.font, "+" + StatSystem.POINTS_PER_LEVEL + " par niveau", lx, CY + 13, TEXT_DIM, true);
		// à droite : l'astuce Maj + clic
		String hint = "Maj + clic : 5 points";
		g.text(this.font, hint, CX + CW - 6 - this.font.width(hint), CY + 8, TEXT_DIM, true);

		// ---- Les 5 statistiques
		for (int stat = 0; stat < PlayerStats.COUNT; stat++) {
			int y = CY + 30 + stat * 26;
			int value = stats.get(stat);
			int color = STAT_COLORS[stat];
			card(g, CX, y, CW, 23, false);
			g.fill(CX, y + 1, CX + 2, y + 22, color);
			g.text(this.font, bold(STAT_NAMES[stat]), CX + 8, y + 3, TEXT, true);
			g.text(this.font, statBonus(stat, value), CX + 8, y + 13, TEXT_DIM, true);

			String v = value + " / " + StatSystem.MAX_PER_STAT;
			int buttonX = CX + CW - 21;
			int vx = buttonX - 5 - this.font.width(v);
			g.text(this.font, v, vx, y + 8, value >= StatSystem.MAX_PER_STAT ? GOLD_LIGHT : TEXT, true);
			int barX = CX + 142;
			bar(g, barX, y + 9, vx - 6 - barX, 5, value / (float) StatSystem.MAX_PER_STAT, color, darker(color), 10);

			if (points > 0 && value < StatSystem.MAX_PER_STAT) {
				final int s = stat;
				button(g, buttonX, y + 4, 16, 15, "+", mx, my, 1,
						() -> ClientPlayNetworking.send(new StatAllocatePayload(s, this.shiftClick ? 5 : 1)));
			} else {
				g.outline(buttonX, y + 4, 16, 15, 0x30FFFFFF);
			}
		}
	}

	// ------------------------------------------------------------------ onglet ÉQUIPAGE

	private void requestCrew() {
		if (!this.crewRequested) {
			ClientCrew.send(new CrewActionPayload(CrewActionPayload.REFRESH));
			this.crewRequested = true;
		}
	}

	private void drawCrew(GuiGraphicsExtractor g, LocalPlayer player, int mx, int my) {
		requestCrew();
		CrewSyncPayload data = ClientCrew.get();
		CrewSyncPayload.Info info = data == null ? null : data.info();
		int cx = CX + CW / 2;

		if (data == null) {
			UiUtil.centered(g, this.font, "Chargement...", cx, CY + 60, TEXT_DIM, true);
			return;
		}
		if (info != null) {
			drawCrewInfo(g, info, mx, my);
		} else if (!data.allowed()) {
			card(g, CX, CY, CW, 70, false);
			Component title = bold("Pas d'équipage pour ta faction");
			g.text(this.font, title, cx - this.font.width(title) / 2, CY + 10, GOLD_LIGHT, true);
			UiUtil.centered(g, this.font, "Seuls les Pirates, la Marine et l'Armée", cx, CY + 28, TEXT, true);
			UiUtil.centered(g, this.font, "Révolutionnaire peuvent former un équipage.", cx, CY + 39, TEXT, true);
			PlayerProfile profile = player.getAttached(ModAttachments.PROFILE);
			if (profile != null) {
				UiUtil.centered(g, this.font, "Ta faction : " + profile.faction().displayName(), cx, CY + 55, TEXT_DIM, true);
			}
		} else {
			drawNoCrew(g, data, player, mx, my);
		}

		// ---- Message du serveur / confirmation
		String msg = null;
		int color = RED;
		if (this.confirmKey != null && System.currentTimeMillis() < this.confirmUntil) {
			msg = "Clique encore pour confirmer";
		} else {
			msg = ClientCrew.recentMessage(5000L);
			color = ClientCrew.messageOk() ? GREEN : RED;
		}
		if (msg != null) {
			float s = Math.min(1.0F, CW / (float) this.font.width(msg));
			UiUtil.centeredScaled(g, this.font, msg, cx, CY + 128, s, color, true);
		}
	}

	private void drawNoCrew(GuiGraphicsExtractor g, CrewSyncPayload data, LocalPlayer player, int mx, int my) {
		int cx = CX + CW / 2;
		card(g, CX, CY, CW, 56, false);
		g.text(this.font, bold("Tu n'as pas encore d'équipage"), CX + 8, CY + 7, TEXT, true);
		g.text(this.font, "Fonde le tien et invite tes amis.", CX + 8, CY + 19, TEXT_DIM, true);
		PlayerProfile profile = player.getAttached(ModAttachments.PROFILE);
		Faction faction = profile == null ? Faction.PIRATE : profile.faction();
		button(g, CX + 8, CY + 33, 110, 17, "Créer un équipage", mx, my, 1,
				() -> this.minecraft.gui.setScreen(new CrewNameScreen(true, "", faction)));

		int y = section(g, "INVITATIONS", CX, CY + 64, CW);
		List<CrewSyncPayload.Invite> invites = data.invites();
		if (invites.isEmpty()) {
			UiUtil.centered(g, this.font, "Aucune invitation pour l'instant.", cx, y + 6, TEXT_DIM, true);
			return;
		}
		for (int i = 0; i < Math.min(3, invites.size()); i++) {
			CrewSyncPayload.Invite inv = invites.get(i);
			int iy = y + i * 22;
			card(g, CX, iy, CW, 20, false);
			iconBox(g, CX + 3, iy + 3, 14, 14);
			ClientCrew.drawLogo(g, inv.logo(), CX + 4, iy + 4, 1);
			UiUtil.fit(g, this.font, inv.name(), CX + 22, iy + 2, 130, TEXT, true);
			g.text(this.font, "Capitaine : " + inv.captain(), CX + 22, iy + 11, TEXT_DIM, false);
			button(g, CX + CW - 82, iy + 3, 38, 14, "Rejoindre", mx, my, 1,
					() -> ClientCrew.send(new CrewActionPayload(CrewActionPayload.ACCEPT, inv.id())));
			button(g, CX + CW - 41, iy + 3, 36, 14, "Refuser", mx, my, 2,
					() -> ClientCrew.send(new CrewActionPayload(CrewActionPayload.DECLINE, inv.id())));
		}
	}

	private void drawCrewInfo(GuiGraphicsExtractor g, CrewSyncPayload.Info info, int mx, int my) {
		Faction faction = Faction.byId(info.faction());
		int fColor = faction == null ? TEXT_DIM : UiUtil.color(faction);

		// ---- Bandeau : logo, nom, type, capitaine, effectif
		card(g, CX, CY, CW, 52, false);
		g.fill(CX, CY + 1, CX + 2, CY + 51, fColor);
		iconBox(g, CX + 6, CY + 5, 42, 42);
		ClientCrew.drawLogo(g, info.logo(), CX + 9, CY + 8, 3);
		fitScaled(g, info.name(), CX + 54, CY + 5, CW - 60, 1.5F, GOLD_LIGHT, true);
		int x = CX + 54;
		if (faction != null) {
			x += chip(g, x, CY + 21, Crew.kind(faction), fColor) + 3;
		}
		chip(g, x, CY + 21, info.members().size() + " / " + CrewManager.MAX_MEMBERS + " membres", TEXT_DIM);
		g.text(this.font, "Capitaine :", CX + 54, CY + 37, TEXT_DIM, true);
		UiUtil.fit(g, this.font, info.captain(), CX + 58 + this.font.width("Capitaine :"), CY + 37, CW - 120, GOLD, true);

		// ---- Membres (2 colonnes, 5 lignes)
		int y = section(g, "MEMBRES", CX, CY + 57, CW);
		int colW = CW / 2;
		int shown = Math.min(info.members().size(), 10);
		for (int i = 0; i < shown; i++) {
			String name = info.members().get(i);
			boolean online = i < info.online().size() && info.online().get(i);
			boolean isCaptain = name.equals(info.captain());
			int mxPos = CX + (i / 5) * colW;
			int myPos = y + (i % 5) * 11;
			g.fill(mxPos + 2, myPos + 2, mxPos + 6, myPos + 6, online ? GREEN : 0xFF56627A);
			int nameW = colW - (info.isCaptain() && !isCaptain ? 26 : 14);
			UiUtil.fit(g, this.font, (isCaptain ? "★ " : "") + name, mxPos + 10, myPos, nameW, isCaptain ? GOLD_LIGHT : TEXT, true);
			if (info.isCaptain() && !isCaptain) {
				String key = "kick:" + name;
				boolean pending = key.equals(this.confirmKey) && System.currentTimeMillis() < this.confirmUntil;
				button(g, mxPos + colW - 14, myPos - 1, 10, 10, pending ? "!" : "x", mx, my, 2,
						confirm(key, () -> ClientCrew.send(new CrewActionPayload(CrewActionPayload.KICK, name))));
			}
		}
		if (info.members().size() > 10) {
			g.text(this.font, "+" + (info.members().size() - 10) + " autres", CX + CW - 50, y + 55, TEXT_DIM, true);
		}

		// ---- Actions (bas de l'onglet)
		int by = CY + CH - 18;
		if (info.isCaptain()) {
			int bw = (CW - 9) / 4;
			button(g, CX, by, bw, 18, "Renommer", mx, my, 0, () -> this.minecraft.gui.setScreen(
					new CrewNameScreen(false, info.name(), faction == null ? Faction.PIRATE : faction)));
			button(g, CX + (bw + 3), by, bw, 18, "Inviter", mx, my, 1, () -> this.minecraft.gui.setScreen(new CrewInviteScreen()));
			button(g, CX + 2 * (bw + 3), by, bw, 18, label("leave", "Quitter"), mx, my, 2,
					confirm("leave", () -> ClientCrew.send(new CrewActionPayload(CrewActionPayload.LEAVE))));
			button(g, CX + 3 * (bw + 3), by, bw, 18, label("disband", "Dissoudre"), mx, my, 2,
					confirm("disband", () -> ClientCrew.send(new CrewActionPayload(CrewActionPayload.DISBAND))));
		} else {
			button(g, CX + CW / 2 - 60, by, 120, 18, label("leave", "Quitter l'équipage"), mx, my, 2,
					confirm("leave", () -> ClientCrew.send(new CrewActionPayload(CrewActionPayload.LEAVE))));
		}
	}

	private String label(String key, String normal) {
		return key.equals(this.confirmKey) && System.currentTimeMillis() < this.confirmUntil ? "Sûr ?" : normal;
	}

	/** Premier clic : demande confirmation ; deuxième clic dans les 3 secondes : exécute. */
	private Runnable confirm(String key, Runnable action) {
		return () -> {
			long now = System.currentTimeMillis();
			if (key.equals(this.confirmKey) && now < this.confirmUntil) {
				this.confirmKey = null;
				action.run();
			} else {
				this.confirmKey = key;
				this.confirmUntil = now + 3000L;
			}
		};
	}

	// ------------------------------------------------------------------ éléments de dessin

	/** Bouton. style : 0 = normal, 1 = principal (or), 2 = danger (rouge). */
	private void button(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, int mx, int my, int style, Runnable action) {
		boolean hover = UiUtil.inside(mx, my, x, y, w, h);
		int accent = style == 1 ? GOLD : style == 2 ? RED : 0xFF6F8BB3;
		int rgb = accent & 0xFFFFFF;
		g.fillGradient(x, y, x + w, y + h, (hover ? 0x60000000 : 0x38000000) | rgb, (hover ? 0x38000000 : 0x18000000) | rgb);
		g.outline(x, y, w, h, hover ? accent : (0xA0000000 | rgb));
		float s = Math.min(1.0F, (w - 4) / (float) this.font.width(label));
		int color = hover ? 0xFFFFFFFF : (style == 0 ? TEXT : accent);
		UiUtil.centeredScaled(g, this.font, label, x + w / 2 + (w % 2 == 0 ? 0 : 1), y + (h - Math.round(8 * s)) / 2, s, color, true);
		this.hots.add(new Hot(x, y, w, h, action));
	}

	private static void card(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean hover) {
		g.fillGradient(x, y, x + w, y + h, 0xC81B2B47, 0xC8111C31);
		g.fill(x + 1, y + 1, x + w - 1, y + 2, 0x14FFFFFF);
		g.outline(x, y, w, h, hover ? GOLD : EDGE);
		if (hover) {
			g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0x10E2B33C);
		}
	}

	/** Case sombre pour une icône. */
	private static void iconBox(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		g.fillGradient(x, y, x + w, y + h, 0xFF0B1424, 0xFF101C30);
		g.outline(x, y, w, h, 0xFF3A4E70);
		corners(g, x, y, w, h, 4, GOLD_DIM);
	}

	/** Pastille de texte ; renvoie sa largeur. */
	private int chip(GuiGraphicsExtractor g, int x, int y, String text, int color) {
		int w = this.font.width(text) + 6;
		int rgb = color & 0xFFFFFF;
		g.fill(x, y, x + w, y + 11, 0x2C000000 | rgb);
		g.outline(x, y, w, 11, 0x90000000 | rgb);
		g.text(this.font, text, x + 3, y + 2, color, false);
		return w;
	}

	/** Pastille d'une touche du clavier. */
	private void keyBadge(GuiGraphicsExtractor g, int x, int y, String key) {
		g.fillGradient(x, y, x + 16, y + 16, 0xFF26364F, 0xFF121C2E);
		g.outline(x, y, 16, 16, GOLD);
		g.fill(x + 1, y + 14, x + 15, y + 15, 0x60000000);
		float s = Math.min(1.0F, 13F / this.font.width(key));
		UiUtil.centeredScaled(g, this.font, key, x + 8 + (this.font.width(key) % 2 == 0 ? 0 : 1), y + 4 + Math.round((9 - 9 * s) / 2), s, GOLD_LIGHT, true);
	}

	/** Logo d'une technique (20 x 20, sa texture fait 16 x 16) et, dans son coin bas-droit, la touche en petit. */
	private void abilityLogo(GuiGraphicsExtractor g, int x, int y, Identifier icon, String key) {
		int size = 20;
		blit(g, icon, x, y, size, size, 0, 0, 16, 16, 16, 16, 0xFFFFFFFF);
		int tw = this.font.width(key);
		float s = Math.min(0.75F, 10F / Math.max(1, tw));
		int bw = Math.round(tw * s) + 3;
		int bh = Math.round(8 * s) + 3;
		int bx = x + size - bw;       // dans le carré du logo : le texte de la carte reste dégagé
		int by = y + size - bh + 1;
		g.fill(bx, by, bx + bw, by + bh, 0xF00B1424);
		g.outline(bx, by, bw, bh, GOLD_DIM);
		g.pose().pushMatrix();
		g.pose().translate(bx + 2, by + 2);
		g.pose().scale(s, s);
		g.text(this.font, key, 0, 0, GOLD_LIGHT, false);
		g.pose().popMatrix();
	}

	/** Textures déjà cherchées : un logo absent laisse la touche seule, en grand (fruit ajouté sans ses logos). */
	private final java.util.Map<Identifier, Boolean> textureFound = new java.util.HashMap<>();

	private boolean hasTexture(Identifier id) {
		return id != null && this.textureFound.computeIfAbsent(id, k -> this.minecraft.getResourceManager().getResource(k).isPresent());
	}

	/** Titre de section (or) suivi d'un filet ; renvoie le y du contenu. */
	private int section(GuiGraphicsExtractor g, String title, int x, int y, int w) {
		g.text(this.font, title, x + 1, y, GOLD, true);
		int lx = x + this.font.width(title) + 6;
		g.fill(lx, y + 4, x + w, y + 5, 0x50E2B33C);
		return y + 13;
	}

	/** Texte coupé à la largeur ; renvoie le y sous le texte. */
	private int paragraph(GuiGraphicsExtractor g, String text, int x, int y, int w, int color) {
		for (String line : wrap(text, w, 99)) {
			g.text(this.font, line, x, y, color, true);
			y += 10;
		}
		return y;
	}

	/** Barre de progression (dégradé, reflet, graduations). */
	private static void bar(GuiGraphicsExtractor g, int x, int y, int w, int h, float progress, int top, int bottom, int ticks) {
		g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF070C16);
		g.fill(x, y, x + w, y + h, 0xFF1A2639);
		int filled = Math.round(w * Math.max(0F, Math.min(1F, progress)));
		if (filled > 0) {
			g.fillGradient(x, y, x + filled, y + h, top, bottom);
			g.fill(x, y, x + filled, y + 1, 0x50FFFFFF);
		}
		for (int i = 1; i < ticks; i++) {
			int tx = x + w * i / ticks;
			g.fill(tx, y, tx + 1, y + h, 0x50000000);
		}
	}

	/** Petits coins dorés en L. */
	private static void corners(GuiGraphicsExtractor g, int x, int y, int w, int h, int len, int color) {
		int x1 = x + w;
		int y1 = y + h;
		g.fill(x, y, x + len, y + 1, color);
		g.fill(x, y, x + 1, y + len, color);
		g.fill(x1 - len, y, x1, y + 1, color);
		g.fill(x1 - 1, y, x1, y + len, color);
		g.fill(x, y1 - 1, x + len, y1, color);
		g.fill(x, y1 - len, x + 1, y1, color);
		g.fill(x1 - len, y1 - 1, x1, y1, color);
		g.fill(x1 - 1, y1 - len, x1, y1, color);
	}

	/** Filet horizontal qui s'efface sur les bords. */
	private static void fadeLine(GuiGraphicsExtractor g, int x0, int x1, int y, int rgb, int maxAlpha) {
		int n = 32;
		int w = x1 - x0;
		for (int i = 0; i < n; i++) {
			int a0 = x0 + w * i / n;
			int a1 = x0 + w * (i + 1) / n;
			double k = Math.sin(Math.PI * (i + 0.5) / n);
			g.fill(a0, y, a1, y + 1, ((int) (maxAlpha * k) << 24) | rgb);
		}
	}

	/** Emblème de faction (images du menu de création), ou pastille avec l'initiale pour les autres factions. */
	private void emblem(GuiGraphicsExtractor g, Faction faction, int x, int y, int w, int h) {
		int index = faction == null ? -1 : switch (faction) {
			case PIRATE -> 0;
			case MARINE -> 1;
			case REVOLUTIONARY -> 2;
			default -> -1;
		};
		if (index >= 0) {
			blit(g, EMBLEMS, x, y, w, h, 108 * index, 0, 108, 84, 324, 84, 0xFFFFFFFF);
		} else {
			int color = faction == null ? TEXT_FAINT : UiUtil.color(faction);
			int s = Math.min(w, h);
			int ex = x + (w - s) / 2;
			g.fill(ex, y, ex + s, y + s, 0x40000000 | (color & 0xFFFFFF));
			g.outline(ex, y, s, s, color);
			String letter = faction == null ? "?" : faction.displayName().substring(0, 1);
			UiUtil.centeredScaled(g, this.font, letter, ex + s / 2, y + (s - 18) / 2 + 1, 2.0F, color, true);
		}
	}

	private static void raceIcon(GuiGraphicsExtractor g, Race race, int x, int y, int w, int h) {
		blit(g, RACE_ICONS, x, y, w, h, 92 * race.ordinal(), 0, 92, 66, 460, 66, 0xFFFFFFFF);
	}

	private static void item(GuiGraphicsExtractor g, ItemStack stack, int x, int y, float scale) {
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(scale, scale);
		g.item(stack, 0, 0);
		g.pose().popMatrix();
	}

	private static void blit(GuiGraphicsExtractor g, Identifier id, float x, float y, float w, float h, int u, int v, int uw, int vh,
			int texW, int texH, int color) {
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(w / uw, h / vh);
		g.blit(RenderPipelines.GUI_TEXTURED, id, 0, 0, u, v, uw, vh, uw, vh, texW, texH, color);
		g.pose().popMatrix();
	}

	private static int darker(int color) {
		int r = (color >> 16 & 0xFF) * 3 / 5;
		int gr = (color >> 8 & 0xFF) * 3 / 5;
		int b = (color & 0xFF) * 3 / 5;
		return 0xFF000000 | r << 16 | gr << 8 | b;
	}

	// ------------------------------------------------------------------ texte

	private static Component bold(String text) {
		return Component.literal(text).withStyle(ChatFormatting.BOLD);
	}

	/** Coupe un texte en lignes de largeur maximale w (au plus maxLines ; la dernière finit par « ... » si coupée). */
	private List<String> wrap(String text, int w, int maxLines) {
		List<String> lines = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : text.split(" ")) {
			String candidate = line.isEmpty() ? word : line + " " + word;
			if (this.font.width(candidate) <= w || line.isEmpty()) {
				line.setLength(0);
				line.append(candidate);
			} else {
				lines.add(line.toString());
				line.setLength(0);
				line.append(word);
			}
		}
		if (!line.isEmpty()) {
			lines.add(line.toString());
		}
		if (lines.size() > maxLines) {
			List<String> cut = new ArrayList<>(lines.subList(0, maxLines));
			String last = cut.get(maxLines - 1);
			while (!last.isEmpty() && this.font.width(last + "...") > w) {
				last = last.substring(0, last.length() - 1);
			}
			cut.set(maxLines - 1, last.stripTrailing() + "...");
			return cut;
		}
		return lines;
	}

	/** Texte écrit à (x, y) dans une largeur maximale, rétréci si besoin (échelle de départ : scale). */
	private void fitScaled(GuiGraphicsExtractor g, String text, int x, int y, int maxW, float scale, int color, boolean shadow) {
		float s = Math.min(scale, maxW / (float) this.font.width(text));
		UiUtil.scaled(g, this.font, text, x, y + (9 * scale - 9 * s) / 2f, s, color, shadow);
	}

	/** Texte en gras à (x, y), rétréci s'il dépasse maxW. */
	private void fitBold(GuiGraphicsExtractor g, String text, int x, int y, int maxW, int color, boolean shadow) {
		Component c = bold(text);
		int w = this.font.width(c);
		if (w <= maxW) {
			g.text(this.font, c, x, y, color, shadow);
			return;
		}
		float s = maxW / (float) w;
		g.pose().pushMatrix();
		g.pose().translate(x, y + (9 - 9 * s) / 2f);
		g.pose().scale(s, s);
		g.text(this.font, c, 0, 0, color, shadow);
		g.pose().popMatrix();
	}
}
