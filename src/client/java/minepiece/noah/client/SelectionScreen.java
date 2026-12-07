package minepiece.noah.client;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.MinePiece;
import minepiece.noah.data.Faction;
import minepiece.noah.data.Race;
import minepiece.noah.network.SelectionPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Menu de création de personnage « ShookPiece » (ouvert à la première connexion, tant que le joueur n'a pas de profil).
 *
 * Disposition (repère virtuel de 640 x 360, mis à l'échelle de la fenêtre) :
 *   - en haut à gauche : les trois factions (Pirate, Marine, Révolutionnaire) ;
 *   - en haut à droite : le logo ShookPiece et son parchemin ;
 *   - à gauche : le panneau « Races » ;
 *   - au centre : le joueur en 3D (son skin, rendu réel des races du mod) sur une plateforme, encadré de deux flèches
 *     qui le font TOURNER (la race se choisit dans la liste de gauche, ou avec haut / bas au clavier) ;
 *   - en bas au centre : la description ; en bas à droite : « Commencer l'aventure ».
 * Le repère s'agrandit avec la fenêtre (jamais déformé) : chaque élément est accroché à un bord (gauche, droite, haut,
 * bas) ou au centre, donc rien ne sort de l'écran ni ne se chevauche, quels que soient la taille et le « GUI Scale ».
 *
 * Le choix n'est envoyé au serveur qu'à la validation ; le serveur revérifie tout (ModNetworking) et ignore les
 * validations multiples. Le style de combat n'est plus choisi ici (le système existe toujours, géré ailleurs).
 * Textures : textures/gui/menu/*.png. Interface : tools/MakeMenu.java. Décor (couches animées), icônes des races et
 * emblèmes : découpés dans l'image de référence par tools/MakeMenuDecor.java.
 */
public class SelectionScreen extends Screen {
	// ---- repère virtuel
	private static final int VW = 640;
	private static final int VH = 360;

	// ---- choix proposés (dans l'ordre d'affichage)
	private static final Race[] RACES = {Race.HUMAN, Race.SKYPIEAN, Race.FISHMAN, Race.MINK, Race.LUNARIAN};
	private static final String[] RACE_NAMES = {"Humain", "Skypiéen", "Homme-Poisson", "Mink", "Lunarien"};
	private static final String[] RACE_TEXTS = {
			"Race polyvalente, idéale pour progresser : endurance récupérée +10 % et expérience de maîtrise +5 %.",
			"Peuple du ciel aux petites ailes blanches : dégâts de chute -50 % et contrôle en plein air +15 %.",
			"Venu des profondeurs, idéal pour explorer les mers : respiration illimitée sous l'eau, nage +25 %.",
			"Peuple guerrier aux oreilles de lapin, tout en agilité : vitesse +8 % et hauteur de saut +10 %.",
			"Ailes noires et flamme dans le dos. Allumée : dégâts reçus -8 % ; éteinte : vitesse +8 %.",
	};
	private static final Faction[] FACTIONS = {Faction.PIRATE, Faction.MARINE, Faction.REVOLUTIONARY};
	private static final String[] FACTION_NAMES = {"Pirate", "Marine", "Révolutionnaire"};
	private static final String[] FACTION_TEXTS = {
			"Liberté, aventure et prime sur la tête : la mer t'appartient.",
			"Faire respecter la Justice sur toutes les mers du monde.",
			"Combattre le Gouvernement Mondial pour libérer les peuples.",
	};
	private static final int[] FACTION_EDGE = {0xFF3A0804, 0xFF06163E, 0xFF2A0606};

	// ---- textures (tailles = celles de tools/MakeMenu.java)
	private static final String MENU = "textures/gui/menu/";
	private static final Identifier[] FACTION_TEX = {tex("faction_pirate"), tex("faction_marine"), tex("faction_revolutionary")};
	private static final int[] FACTION_X = {44, 162, 276};
	private static final int[] FACTION_W = {112, 108, 140};
	private static final Identifier LOGO = tex("logo");
	private static final Identifier RIBBON = tex("ribbon");
	private static final Identifier WHEEL = tex("wheel");
	private static final Identifier SIGN = tex("sign");
	private static final Identifier RACES_PANEL = tex("races_panel");
	private static final Identifier RACE_BUTTON = tex("race_button");
	private static final Identifier POINTER = tex("pointer");
	private static final Identifier ARROWS = tex("arrows");
	private static final Identifier DESC_PANEL = tex("desc_panel");
	private static final Identifier START = tex("start_button");
	private static final Identifier ANCHOR = tex("anchor");
	private static final Identifier HALO = tex("halo");
	private static final Identifier RAYS = tex("rays");
	private static final Identifier SPARKLE = tex("sparkle");
	private static final Identifier GLOW = tex("glow");

	// ---- décor et icônes découpés dans l'image de référence (tools/MakeMenuDecor.java) : coordonnées en pixels de
	// la référence (1672 x 941), placées avec un seul facteur d'échelle qui couvre l'écran (aucune déformation)
	private static final float REF_W = 1672.0F;
	private static final float REF_H = 941.0F;
	private static final float REF_UNIT = REF_W / VW;   // pixels de référence par unité virtuelle (2,6125)
	private static final int SHIP_SHIFT = -24;   // décalage du bateau (pixels de référence)
	private static final Identifier DECO_SKY = tex("deco_sky");
	private static final Identifier DECO_CLOUDS = tex("deco_clouds");
	private static final Identifier DECO_SEA = tex("deco_sea");
	private static final Identifier DECO_ISLAND = tex("deco_island");
	private static final Identifier DECO_SHIP = tex("deco_ship");
	private static final Identifier DECO_LOWER = tex("deco_lower");
	private static final Identifier DECO_LEFT = tex("deco_left");
	private static final Identifier DECO_RIGHT = tex("deco_right");
	private static final Identifier DECO_PLATFORM = tex("deco_platform");
	/** Icônes des races (cases de 92 x 66) et emblèmes des factions (cases de 108 x 84), fond rendu transparent. */
	private static final Identifier RACE_ICONS = tex("ref_race_icons");
	private static final Identifier EMBLEMS = tex("ref_emblems");

	/** Rotation par les flèches : un clic = un quart de profil (45 degrés) ; maintenu = rotation continue. */
	private static final float ARROW_STEP = 45.0F;
	private static final float ARROW_SPEED = 140.0F;   // degrés par seconde quand on maintient la flèche
	/** Hauteur des pieds du personnage (centre du disque de la plateforme), en unités virtuelles depuis le haut (écran 16:9). */
	private static final float FEET_Y = 259.0F;

	// ---- souvenir du dernier choix (si l'écran est rouvert pendant la session)
	private static int lastRace = 0;
	private static int lastFaction = -1;

	// ---- état
	private int race;
	private int faction;
	private boolean submitted;
	private boolean sent;
	private long submitAt;
	private long openedAt;

	/**
	 * Rotation du personnage (degrés) : flèches gauche / droite (clic = 45 degrés, maintenu = rotation continue) ou glisser
	 * avec le clic maintenu sur le personnage. Retour de face : double-clic sur le personnage ou changement de race.
	 */
	private float yaw;
	private float yawTarget;
	private boolean dragging;
	private double dragStartX;
	private float dragStartYaw;
	private float zoom = 1.0F;
	private float zoomTarget = 1.0F;
	private float wheelAngle;
	private int heldArrow;          // flèche maintenue (-1, 1) ou 0
	private long heldArrowAt;
	private int pressedArrow;       // animation d'appui
	private long pressedArrowAt;
	private boolean pressingStart;
	private long lastFrame;

	// ---- mise en page
	private float s = 1.0F;   // pixels d'interface par unité virtuelle
	private float vw = VW;
	private float vh = VH;
	private boolean lowDetail;
	// placement du décor de référence (recalculé à chaque image)
	private float refScale = 1.0F / REF_UNIT;
	private float refX;
	private float refY;

	public SelectionScreen() {
		super(Component.literal("Création de personnage"));
		this.race = lastRace;
		this.faction = lastFaction;
	}

	private static Identifier tex(String name) {
		return MinePiece.id(MENU + name + ".png");
	}

	// ------------------------------------------------------------------ mise en page

	@Override
	protected void init() {
		s = Math.min(this.width / (float) VW, this.height / (float) VH);
		vw = this.width / s;
		vh = this.height / s;
		double guiScale = this.minecraft.getWindow().getGuiScale();
		// petite fenêtre : on garde la lisibilité, on retire des décorations secondaires
		lowDetail = s * guiScale < 1.6;
		if (openedAt == 0L) {
			openedAt = System.currentTimeMillis();
		}
	}

	/** Accroché au bord gauche. */
	private float left(float x) { return x; }
	/** Accroché au bord droit. */
	private float right(float x) { return vw - (VW - x); }
	/** Accroché au centre horizontal. */
	private float center(float x) { return vw / 2.0F + (x - VW / 2.0F); }
	/** Accroché au bas. */
	private float bottom(float y) { return vh - (VH - y); }
	/** Accroché au milieu vertical. */
	private float middle(float y) { return y + (vh - VH) / 2.0F; }

	private record Box(float x, float y, float w, float h) {
		boolean in(float px, float py) {
			return px >= x && px < x + w && py >= y && py < y + h;
		}
	}

	private Box factionBox(int i) { return new Box(left(FACTION_X[i]), 30, FACTION_W[i], 38); }
	private Box raceBox(int i) { return new Box(left(22), middle(124 + i * 29), 118, 24); }
	private Box arrowBox(int dir) { return new Box(center(dir < 0 ? 211 : 399), bottom(169), 42, 40); }
	private Box startBox() { return new Box(right(450), bottom(286), 182, 56); }
	private Box descBox() { return new Box(center(196), bottom(284), 248, 62); }
	/** Zone où un clic maintenu fait tourner le personnage. */
	private Box stageBox() { return new Box(center(248), bottom(84), 144, 186); }

	// ---- centres (coordonnées d'interface), utilisés par les tests visuels pour cliquer comme un joueur
	public double[] guiCenterOfFaction(int i) { return guiCenter(factionBox(i)); }
	public double[] guiCenterOfRace(int i) { return guiCenter(raceBox(i)); }
	public double[] guiCenterOfArrow(int dir) { return guiCenter(arrowBox(dir)); }
	public double[] guiCenterOfStart() { return guiCenter(startBox()); }
	public double[] guiCenterOfStage() { return guiCenter(stageBox()); }
	public Race selectedRace() { return RACES[race]; }
	public Faction selectedFaction() { return faction < 0 ? null : FACTIONS[faction]; }
	public float previewYaw() { return yaw; }

	private double[] guiCenter(Box b) {
		return new double[] {(b.x + b.w / 2.0F) * s, (b.y + b.h / 2.0F) * s};
	}

	private boolean ready() {
		return faction >= 0 && !submitted;
	}

	// ------------------------------------------------------------------ actions

	private void click() {
		this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
	}

	private void selectRace(int index) {
		race = Math.floorMod(index, RACES.length);
		lastRace = race;
		yawTarget = Math.round(yaw / 360.0F) * 360.0F;   // la nouvelle race se présente de face
		click();
	}

	/** Flèches : font tourner le personnage (elles ne changent plus de race). */
	private void rotateStep(int dir) {
		yawTarget += dir * ARROW_STEP;
		click();
	}

	private void selectFaction(int index) {
		faction = index;
		lastFaction = index;
		click();
	}

	private void pressStart() {
		if (!ready()) {
			this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 0.6F));
			return;
		}
		submitted = true;          // anti double validation : plus aucun clic n'est pris en compte
		submitAt = System.currentTimeMillis();
		click();
	}

	/** Envoi effectif, juste après l'animation du bouton. Le serveur valide et enregistre le profil. */
	private void send() {
		if (sent) {
			return;
		}
		sent = true;
		ClientPlayNetworking.send(new SelectionPayload(RACES[race].ordinal(), FACTIONS[faction].ordinal()));
		this.minecraft.gui.setScreen(null);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
			return super.mouseClicked(event, doubleClick);
		}
		if (submitted) {
			return true;
		}
		float x = (float) event.x() / s;
		float y = (float) event.y() / s;
		for (int i = 0; i < FACTIONS.length; i++) {
			if (factionBox(i).in(x, y)) {
				selectFaction(i);
				return true;
			}
		}
		for (int i = 0; i < RACES.length; i++) {
			if (raceBox(i).in(x, y)) {
				if (i != race) {
					selectRace(i);
				}
				return true;
			}
		}
		for (int dir = -1; dir <= 1; dir += 2) {
			if (arrowBox(dir).in(x, y)) {
				pressedArrow = dir;
				pressedArrowAt = System.currentTimeMillis();
				heldArrow = dir;
				heldArrowAt = pressedArrowAt;
				rotateStep(dir);
				return true;
			}
		}
		if (startBox().in(x, y)) {
			pressingStart = true;
			pressStart();
			return true;
		}
		if (stageBox().in(x, y)) {
			if (doubleClick) {
				// double-clic : retour de face
				yawTarget = Math.round(yaw / 360.0F) * 360.0F;
				return true;
			}
			dragging = true;
			dragStartX = event.x();
			dragStartYaw = yaw;
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
		if (dragging) {
			// position absolue de la souris (indépendant du GUI Scale) : 1,6 degré par unité virtuelle
			yaw = dragStartYaw + (float) ((event.x() - dragStartX) / s) * 1.6F;
			yawTarget = yaw;
			return true;
		}
		return super.mouseDragged(event, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		dragging = false;
		heldArrow = 0;
		pressingStart = false;
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		zoomTarget = Math.max(0.86F, Math.min(1.14F, zoomTarget + (float) scrollY * 0.07F));
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (!submitted) {
			int key = event.key();
			// haut / bas : race précédente / suivante ; gauche / droite : tourner le personnage (comme les flèches)
			if (key == InputConstants.KEY_UP) {
				selectRace(race - 1);
				return true;
			}
			if (key == InputConstants.KEY_DOWN) {
				selectRace(race + 1);
				return true;
			}
			if (key == InputConstants.KEY_LEFT || key == InputConstants.KEY_RIGHT) {
				int dir = key == InputConstants.KEY_LEFT ? -1 : 1;
				pressedArrow = dir;
				pressedArrowAt = System.currentTimeMillis();
				rotateStep(dir);
				return true;
			}
			if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
				pressStart();
				return true;
			}
		}
		return super.keyPressed(event);
	}

	/** Le joueur doit faire un choix : Échap ne ferme pas la fenêtre. */
	@Override
	public boolean shouldCloseOnEsc() {
		return false;
	}

	// ------------------------------------------------------------------ rendu

	/** Le décor est dessiné dans extractRenderState : on neutralise le fond (et le flou) de Minecraft. */
	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		super.extractRenderState(g, mx, my, delta);
		long now = System.currentTimeMillis();
		float dt = lastFrame == 0L ? 0.0F : Math.min(0.1F, (now - lastFrame) / 1000.0F);
		lastFrame = now;
		float t = (now - openedAt) / 1000.0F;
		animate(now, dt);

		float x = mx / s;
		float y = my / s;

		g.pose().pushMatrix();
		g.pose().scale(s, s);
		drawBackground(g, t);
		drawStage(g, t);
		g.pose().popMatrix();

		g.nextStratum();
		drawCharacter(g, x, y, t);
		g.nextStratum();

		g.pose().pushMatrix();
		g.pose().scale(s, s);
		drawFactions(g, x, y, t);
		drawLogo(g);
		drawRaces(g, x, y, t);
		drawArrows(g, x, y, now);
		drawDescription(g, x, y);
		drawStart(g, x, y, t, now);
		g.pose().popMatrix();

		if (submitted && now - submitAt > 160L) {
			send();
		}
	}

	private void animate(long now, float dt) {
		// flèche maintenue : rotation continue après un court délai
		if (heldArrow != 0 && now - heldArrowAt > 320L) {
			yawTarget += heldArrow * ARROW_SPEED * dt;
			pressedArrow = heldArrow;
			pressedArrowAt = now;
		}
		if (!dragging) {
			yaw += (yawTarget - yaw) * (1.0F - (float) Math.exp(-dt * 9.0));
			if (Math.abs(yawTarget - yaw) < 0.05F) {
				yaw = yawTarget;
			}
		}
		zoom += (zoomTarget - zoom) * (1.0F - (float) Math.exp(-dt * 10.0));
		float wheelTarget = race * 72.0F;
		wheelAngle += (wheelTarget - wheelAngle) * (1.0F - (float) Math.exp(-dt * 6.0));
		if (pressedArrow != 0 && now - pressedArrowAt > 140L) {
			pressedArrow = 0;
		}
	}

	// ------------------------------------------------------------------ outils de dessin (unités virtuelles)

	private void blit(GuiGraphicsExtractor g, Identifier id, float x, float y, float w, float h, int u, int v, int uw, int vh,
			int texW, int texH, int color) {
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(w / uw, h / vh);
		g.blit(RenderPipelines.GUI_TEXTURED, id, 0, 0, u, v, uw, vh, uw, vh, texW, texH, color);
		g.pose().popMatrix();
	}

	private void blit(GuiGraphicsExtractor g, Identifier id, float x, float y, int w, int h) {
		blit(g, id, x, y, w, h, 0, 0, w, h, w, h, 0xFFFFFFFF);
	}

	/** Texte entouré d'un contour d'un pixel de police (lisible sur tous les fonds). */
	private void outlined(GuiGraphicsExtractor g, Component text, float x, float y, float sc, int color, int edge) {
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(sc, sc);
		for (int dx = -1; dx <= 1; dx++) {
			for (int dy = -1; dy <= 1; dy++) {
				if (dx != 0 || dy != 0) {
					g.text(this.font, text, dx, dy, edge, false);
				}
			}
		}
		g.text(this.font, text, 0, 0, color, false);
		g.pose().popMatrix();
	}

	private void centeredOutlined(GuiGraphicsExtractor g, Component text, float cx, float y, float sc, int color, int edge) {
		outlined(g, text, cx - this.font.width(text) * sc / 2.0F, y, sc, color, edge);
	}

	private void centeredText(GuiGraphicsExtractor g, String text, float cx, float y, float sc, int color, boolean shadow) {
		g.pose().pushMatrix();
		g.pose().translate(cx - this.font.width(text) * sc / 2.0F, y);
		g.pose().scale(sc, sc);
		g.text(this.font, text, 0, 0, color, shadow);
		g.pose().popMatrix();
	}

	private static Component bold(String text) {
		return Component.literal(text).withStyle(ChatFormatting.BOLD);
	}

	private static int alpha(int a, int rgb) {
		return (Math.max(0, Math.min(255, a)) << 24) | (rgb & 0xFFFFFF);
	}

	// ------------------------------------------------------------------ décor

	private void drawBackground(GuiGraphicsExtractor g, float t) {
		// un seul facteur d'échelle pour toutes les couches : le décor couvre l'écran sans être déformé
		refScale = Math.max(vw / REF_W, vh / REF_H);
		refX = (vw - REF_W * refScale) / 2.0F;
		refY = (vh - REF_H * refScale) * 0.7F;

		// ciel (dégradé de la référence) et nuages qui dérivent lentement
		blit(g, DECO_SKY, 0, refY, vw + 1, 471 * refScale, 0, 0, 4, 471, 4, 471, 0xFFFFFFFF);
		float drift = (t * 4.0F) % REF_W;
		refBlit(g, DECO_CLOUDS, drift, 0, 1672, 470);
		refBlit(g, DECO_CLOUDS, drift - REF_W, 0, 1672, 470);

		// mer, avec des reflets qui scintillent par-dessus
		refBlit(g, DECO_SEA, 0, 467, 1672, 235);   // jusqu'au pont : visible entre les poteaux de la rambarde
		float seaY = refY + 469 * refScale;
		float seaH = 90 * refScale;
		int rows = Math.max(1, Math.min(64, Math.round(seaH)));
		for (int layer = 0; layer < 2; layer++) {
			float speed = layer == 0 ? 5.0F : -3.0F;
			float off = ((t * speed) % 128.0F + 128.0F) % 128.0F;
			int a = (int) (layer == 0 ? 70 + 40 * Math.sin(t * 1.7) : 50 + 35 * Math.sin(t * 2.3 + 1.0));
			for (float x = -128 + off; x < vw; x += 128) {
				blit(g, SPARKLE, x, seaY, 128, seaH, 0, 0, 128, rows, 128, 64,
						alpha(a, 0xFFFFFF));
			}
		}

		// île, bateau pirate qui tangue
		refBlit(g, DECO_ISLAND, 950, 280, 650, 208);
		// tangage autour de la ligne de flottaison du bateau (et non du coin de l'écran)
		// le bateau est un peu décalé vers la gauche (SHIP_SHIFT) : sa proue ne passe pas sous la flèche gauche du menu
		float pivotX = refX + (500 + SHIP_SHIFT) * refScale, pivotY = refY + 480 * refScale;
		g.pose().pushMatrix();
		g.pose().translate(pivotX, pivotY + (float) Math.sin(t * 1.3) * 1.6F * refScale);
		g.pose().rotate((float) Math.sin(t * 1.1) * 0.02F);
		g.pose().translate(-pivotX, -pivotY);
		refBlit(g, DECO_SHIP, 420 + SHIP_SHIFT, 320, 160, 176);
		g.pose().popMatrix();

		// rambarde, pont, tonneaux, rouleau de corde ; voiles, cordages, mât, lanternes, drapeau
		refBlit(g, DECO_LOWER, 0, 550, 1672, 391);
		refBlit(g, DECO_LEFT, 0, 0, 262, 560);
		refBlit(g, DECO_RIGHT, 1140, 0, 532, 560);

		// lumière des lanternes qui vacille
		float flicker = 0.75F + 0.15F * (float) Math.sin(t * 7.0) + 0.1F * (float) Math.sin(t * 13.0 + 1.0);
		refGlow(g, 118, 140, 120, (int) (120 * flicker));
		refGlow(g, 1606, 548, 110, (int) (110 * flicker));
	}

	/** Une couche du décor de référence, posée à ses coordonnées d'origine (pixels de la référence). */
	private void refBlit(GuiGraphicsExtractor g, Identifier id, float rx, float ry, int rw, int rh) {
		blit(g, id, refX + rx * refScale, refY + ry * refScale, rw * refScale, rh * refScale, 0, 0, rw, rh, rw, rh, 0xFFFFFFFF);
	}

	private void refGlow(GuiGraphicsExtractor g, float rx, float ry, float size, int a) {
		float sz = size * refScale;
		blit(g, GLOW, refX + rx * refScale - sz / 2.0F, refY + ry * refScale - sz / 2.0F, sz, sz, 0, 0, 64, 64, 64, 64, alpha(a, 0xFFFFFF));
	}

	/** Lumière derrière le personnage, rayons qui tournent lentement, plateforme en bois, ombre sous les pieds. */
	private void drawStage(GuiGraphicsExtractor g, float t) {
		float cx = center(320);
		float cy = bottom(170);
		blit(g, HALO, cx - 130, cy - 130, 260, 260, 0, 0, 128, 128, 128, 128, 0xC8FFFFFF);
		if (!lowDetail) {
			g.pose().pushMatrix();
			g.pose().translate(cx, cy);
			g.pose().rotate(t * 0.06F);
			blit(g, RAYS, -160, -160, 320, 320, 0, 0, 128, 128, 128, 128, 0x48FFFFFF);
			g.pose().popMatrix();
		}
		// plateforme de la référence (565 x 95 pixels), à la même place qu'elle
		blit(g, DECO_PLATFORM, center(555 / REF_UNIT), bottom(638 / REF_UNIT), 565 / REF_UNIT, 95 / REF_UNIT, 0, 0, 565, 95, 565, 95,
				0xFFFFFFFF);
		blit(g, HALO, cx - 50, bottom(FEET_Y) - 9, 100, 18, 0, 0, 128, 128, 128, 128, 0xB4000000);
	}

	// ------------------------------------------------------------------ personnage 3D

	private void drawCharacter(GuiGraphicsExtractor g, float mvx, float mvy, float t) {
		LocalPlayer player = this.minecraft.player;
		if (player == null) {
			return;
		}
		EntityRenderer<? super LocalPlayer, ?> renderer = this.minecraft.getEntityRenderDispatcher().getRenderer(player);
		EntityRenderState state;
		RacePreview.begin(player, RACES[race]);
		try {
			state = renderer.createRenderState(player, 1.0F);
		} finally {
			RacePreview.end();
		}
		state.shadowPieces.clear();
		state.outlineColor = 0;
		state.ageInTicks = (System.currentTimeMillis() - openedAt) / 50.0F;   // animation de repos, même jeu en pause

		// la tête suit discrètement la souris (seulement de face)
		float face = (float) Math.cos(Math.toRadians(yaw));
		float headYaw = dragging ? 0.0F : (float) Math.toDegrees(Math.atan((mvx - center(320)) / 200.0)) * 0.32F * Math.max(0, face);
		float headPitch = dragging ? 0.0F : (float) Math.toDegrees(Math.atan((mvy - bottom(118)) / 240.0)) * 0.25F;
		float sway = (float) Math.sin(t * 0.7) * 3.0F;
		if (state instanceof LivingEntityRenderState living) {
			living.bodyRot = 180.0F + yaw + sway;
			living.yRot = headYaw;
			living.xRot = headPitch;
			living.walkAnimationPos = 0.0F;
			living.walkAnimationSpeed = 0.0F;
			living.boundingBoxWidth /= living.scale;
			living.boundingBoxHeight /= living.scale;
			living.scale = 1.0F;
		}

		float perBlock = 89.0F * zoom * s;                 // pixels d'interface par bloc
		float bbH = state.boundingBoxHeight;
		float feet = bottom(FEET_Y) * s;
		float cx = center(320) * s;
		float cy = feet - bbH / 2.0F * perBlock;
		float hh = bbH / 2.0F * perBlock + 0.35F * perBlock;
		float hw = 1.75F * perBlock;   // assez large pour les grandes ailes (Skypiéen, Lunarian)
		g.entity(state, perBlock, new Vector3f(0.0F, bbH / 2.0F, 0.0F), new Quaternionf().rotateZ((float) Math.PI), new Quaternionf(),
				Math.round(cx - hw), Math.round(cy - hh), Math.round(cx + hw), Math.round(cy + hh));
	}

	// ------------------------------------------------------------------ interface

	private void drawFactions(GuiGraphicsExtractor g, float mx, float my, float t) {
		float pulse = 0.5F + 0.5F * (float) Math.sin(t * 3.0);
		for (int i = 0; i < FACTIONS.length; i++) {
			Box b = factionBox(i);
			boolean sel = faction == i;
			boolean hover = !submitted && b.in(mx, my);
			float lift = hover && !sel ? -1.0F : 0.0F;
			if (sel) {
				// rayons dorés qui tournent derrière la faction choisie
				g.pose().pushMatrix();
				g.pose().translate(b.x + b.w / 2.0F, b.y + b.h / 2.0F);
				g.pose().rotate(t * 0.25F);
				blit(g, RAYS, -80, -80, 160, 160, 0, 0, 128, 128, 128, 128, alpha(170 + (int) (60 * pulse), 0xFFFFFF));
				g.pose().popMatrix();
				blit(g, HALO, b.x - 14, b.y - 14, b.w + 28, b.h + 28, 0, 0, 128, 128, 128, 128, alpha(120, 0xFFD870));
			}
			int tint = faction >= 0 && !sel && !hover ? 0xFFC4C4C4 : 0xFFFFFFFF;
			blit(g, FACTION_TEX[i], b.x, b.y + lift, b.w, 38, 0, sel ? 38 : 0, (int) b.w, 38, (int) b.w, 76, tint);
			if (hover && !sel) {
				blit(g, FACTION_TEX[i], b.x, b.y + lift, b.w, 38, 0, 38, (int) b.w, 38, (int) b.w, 76, 0x80FFFFFF);
			} else if (faction < 0) {
				// aucune faction choisie : les boutons scintillent pour attirer l'oeil
				blit(g, FACTION_TEX[i], b.x, b.y, b.w, 38, 0, 38, (int) b.w, 38, (int) b.w, 76, alpha((int) (90 * pulse), 0xFFFFFF));
			}
			// emblème de la référence (case 108 x 84 pixels), à sa taille d'origine
			blit(g, EMBLEMS, b.x + 3, b.y + 3 + lift, 108 / REF_UNIT, 84 / REF_UNIT, 108 * i, 0, 108, 84, 324, 84, tint);
			Component label = Component.literal(FACTION_NAMES[i]);
			float avail = b.w - 50;
			float sc = Math.min(1.3F, avail / this.font.width(label));
			float tx = b.x + 44 + (avail - this.font.width(label) * sc) / 2.0F;
			float ty = b.y + 19 - 4 * sc + lift;
			outlined(g, label, tx, ty, sc, tint == 0xFFFFFFFF ? 0xFFFFFFFF : 0xFFD8D8D8, FACTION_EDGE[i]);
		}
	}

	private void drawLogo(GuiGraphicsExtractor g) {
		blit(g, LOGO, right(432), 17, 200, 40, 0, 0, 400, 80, 400, 80, 0xFFFFFFFF);
		blit(g, RIBBON, right(418), 56, 220, 22);
		String sub = "Choisis ta destinée sur la Grand Line";
		float sc = Math.min(0.9F, 172.0F / this.font.width(sub));
		centeredText(g, sub, right(528), 56 + 11 - 4 * sc, sc, 0xFF3B2410, false);
	}

	private void drawRaces(GuiGraphicsExtractor g, float mx, float my, float t) {
		float px = left(12);
		float py = middle(110);
		blit(g, RACES_PANEL, px, py, 138, 166);
		blit(g, SIGN, left(30), middle(90), 120, 26);
		centeredOutlined(g, bold("Races"), left(96), middle(90) + 7, 1.45F, 0xFF3A220E, 0x40FFF0C0);
		// gouvernail : il tourne quand on change de race
		g.pose().pushMatrix();
		g.pose().translate(left(23), middle(101));
		g.pose().rotate((float) Math.toRadians(wheelAngle));
		blit(g, WHEEL, -17, -17, 34, 34, 0, 0, 64, 64, 64, 64, 0xFFFFFFFF);
		g.pose().popMatrix();

		for (int i = 0; i < RACES.length; i++) {
			Box b = raceBox(i);
			boolean sel = race == i;
			boolean hover = !submitted && b.in(mx, my);
			int frame = sel ? 2 : hover ? 1 : 0;
			blit(g, RACE_BUTTON, b.x - 3, b.y - 3, 124, 30, 0, frame * 30, 124, 30, 124, 90, 0xFFFFFFFF);
			// icône de la référence (case 92 x 66 pixels), à sa taille d'origine
			float iw = 92 / REF_UNIT, ih = 66 / REF_UNIT;
			blit(g, RACE_ICONS, b.x + 19 - iw / 2.0F, b.y + 12 - ih / 2.0F, iw, ih, 92 * i, 0, 92, 66, 460, 66, 0xFFFFFFFF);
			String name = RACE_NAMES[i];
			float avail = 75;
			float sc = Math.min(1.05F, avail / this.font.width(name));
			float tx = b.x + 39 + (avail - this.font.width(name) * sc) / 2.0F;
			g.pose().pushMatrix();
			g.pose().translate(tx, b.y + 12 - 4 * sc);
			g.pose().scale(sc, sc);
			g.text(this.font, name, 0, 0, sel ? 0xFFFFFFFF : hover ? 0xFFFFF2D0 : 0xFFE2DCCC, true);
			g.pose().popMatrix();
			if (sel) {
				float bob = (float) Math.sin(t * 5.0) * 1.5F;
				blit(g, POINTER, b.x - 14 + bob, b.y + 5, 12, 14);
			}
		}
	}

	private void drawArrows(GuiGraphicsExtractor g, float mx, float my, long now) {
		for (int dir = -1; dir <= 1; dir += 2) {
			Box b = arrowBox(dir);
			boolean hover = !submitted && b.in(mx, my);
			boolean pressed = pressedArrow == dir;
			float dy = pressed ? 1.0F : hover ? -1.0F : 0.0F;
			if (hover) {
				blit(g, HALO, b.x - 10, b.y - 10, 60, 58, 0, 0, 128, 128, 128, 128, 0x70FFE0A0);
			}
			blit(g, ARROWS, b.x, b.y + dy, b.w, b.h, dir < 0 ? 0 : 40, hover || pressed ? 38 : 0, 40, 38, 80, 76,
					pressed ? 0xFFD8D8D8 : 0xFFFFFFFF);
		}
	}

	private void drawDescription(GuiGraphicsExtractor g, float mx, float my) {
		Box d = descBox();
		blit(g, DESC_PANEL, d.x, d.y, 248, 62);

		// survol d'une faction : on la présente ; sinon : la race choisie
		int hoveredFaction = -1;
		for (int i = 0; i < FACTIONS.length; i++) {
			if (!submitted && factionBox(i).in(mx, my)) {
				hoveredFaction = i;
			}
		}
		String title;
		String text;
		if (hoveredFaction >= 0) {
			title = FACTION_NAMES[hoveredFaction];
			text = FACTION_TEXTS[hoveredFaction];
		} else {
			title = RACE_NAMES[race];
			text = RACE_TEXTS[race];
		}
		Component t = bold(title.toUpperCase(java.util.Locale.ROOT));
		float sc = Math.min(1.3F, 170.0F / this.font.width(t));
		float tw = this.font.width(t) * sc;
		float cx = d.x + 124;
		centeredOutlined(g, t, cx, d.y + 7, sc, 0xFFFFD34A, 0xFF3A2206);
		// icônes de part et d'autre du titre
		if (hoveredFaction >= 0) {
			float ew = 20.6F, eh = 16.0F;
			blit(g, EMBLEMS, cx - tw / 2 - 4 - ew, d.y + 3, ew, eh, 108 * hoveredFaction, 0, 108, 84, 324, 84, 0xFFFFFFFF);
			blit(g, EMBLEMS, cx + tw / 2 + 4, d.y + 3, ew, eh, 108 * hoveredFaction, 0, 108, 84, 324, 84, 0xFFFFFFFF);
		} else {
			float iw = 22.4F, ih = 16.0F;
			blit(g, RACE_ICONS, cx - tw / 2 - 3 - iw, d.y + 3, iw, ih, 92 * race, 0, 92, 66, 460, 66, 0xFFFFFFFF);
			blit(g, RACE_ICONS, cx + tw / 2 + 3, d.y + 3, iw, ih, 92 * race, 0, 92, 66, 460, 66, 0xFFFFFFFF);
		}
		float ts = 0.95F;
		List<String> lines = wrap(text, 226 / ts);
		int n = Math.min(3, lines.size());
		float lineH = 10.0F;
		float y0 = d.y + 27 + (3 - n) * lineH / 2.0F;
		for (int i = 0; i < n; i++) {
			centeredText(g, lines.get(i), cx, y0 + i * lineH, ts, 0xFFF2EEE4, true);
		}
	}

	private void drawStart(GuiGraphicsExtractor g, float mx, float my, float t, long now) {
		Box b = startBox();
		boolean ok = faction >= 0;
		boolean hover = ok && !submitted && b.in(mx, my);
		boolean pressed = submitted || pressingStart && hover;
		float pulse = 0.5F + 0.5F * (float) Math.sin(t * 3.2);
		if (ok) {
			// léger éclat autour du bouton
			blit(g, HALO, b.x - 26, b.y - 22, b.w + 52, b.h + 44, 0, 0, 128, 128, 128, 128,
					alpha((int) ((hover ? 150 : 70) + 50 * pulse), 0xFFB040));
		}
		float dy = pressed ? 1.5F : hover ? -1.0F : 0.0F;
		int frame = !ok ? 2 : hover ? 1 : 0;
		blit(g, START, b.x, b.y + dy, 182, 56, 0, frame * 56, 182, 56, 182, 168, pressed ? 0xFFD0C0C0 : 0xFFFFFFFF);
		blit(g, ANCHOR, b.x + 15, b.y + 14 + dy, 24, 28, 0, 0, 48, 56, 48, 56, ok ? 0xFFFFFFFF : 0xFF8C8478);
		int color = ok ? 0xFFFFFFFF : 0xFFB8ACA4;
		int edge = ok ? 0xFF4A0804 : 0xFF2A1410;
		Component l1 = bold("COMMENCER");
		Component l2 = bold("L'AVENTURE");
		float sc = Math.min(1.45F, 116.0F / Math.max(this.font.width(l1), this.font.width(l2)));
		float cx = b.x + 117;
		float lh = 9.5F * sc;
		float y0 = b.y + 28 + dy - lh;
		centeredOutlined(g, l1, cx, y0 - 1, sc, color, edge);
		centeredOutlined(g, l2, cx, y0 + lh + 1, sc, color, edge);
		if (!ok) {
			Component hint = bold("Choisis d'abord ta faction");
			float hs = 0.9F;
			int a = 170 + (int) (85 * pulse);
			centeredOutlined(g, hint, b.x + b.w / 2.0F, b.y - 12, hs, alpha(a, 0xFFE27A), alpha(a, 0x2A1606));
		}
	}

	/** Coupe un texte en lignes de largeur maximale maxW (en pixels de police, avant mise à l'échelle). */
	private List<String> wrap(String text, float maxW) {
		List<String> out = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : text.split(" ")) {
			String test = line.length() == 0 ? word : line + " " + word;
			if (this.font.width(test) > maxW && line.length() > 0) {
				out.add(line.toString());
				line = new StringBuilder(word);
			} else {
				line = new StringBuilder(test);
			}
		}
		if (line.length() > 0) {
			out.add(line.toString());
		}
		return out;
	}
}
