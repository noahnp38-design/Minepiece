package minepiece.noah.test;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.client.ProfileScreen;
import minepiece.noah.client.crew.ClientCrew;
import minepiece.noah.data.CombatStyle;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.Faction;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.data.PlayerLevel;
import minepiece.noah.data.PlayerProfile;
import minepiece.noah.data.PlayerStats;
import minepiece.noah.data.Race;
import minepiece.noah.network.CrewActionPayload;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Fiche du joueur (ProfileScreen, touche O) dans le vrai jeu : chaque onglet, clics « comme un joueur » sur les onglets,
 * molette dans les fiches Fruit et Race, bouton + des stats, plusieurs fruits, races et résolutions.
 *   ./gradlew runClientGameTest     (captures : build/run/clientGameTest/screenshots, préfixe profil_)
 */
public class ProfileVisualTest implements FabricClientGameTest {
	private static final int PROFILE = 0, CREW = 1, FRUIT = 2, RACE = 3, STATS = 4;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		ctx.getInput().resizeWindow(1920, 1080);
		ctx.runOnClient(mc -> {
			mc.options.guiScale().set(0);
			mc.resizeGui();
		});
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(40);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.setAttached(ModAttachments.PROFILE, new PlayerProfile(Race.HUMAN, Faction.PIRATE, CombatStyle.SWORDSMAN));
				p.setAttached(ModAttachments.LEVEL, new PlayerLevel(65, 590L));
				p.setAttached(ModAttachments.FRUIT, DevilFruit.MAGU_MAGU_NO_MI);
				p.setAttached(ModAttachments.BOUNTY, 30_000_000L);
				p.setAttached(ModAttachments.BERRIES, 1370L);
				p.setAttached(ModAttachments.STATS, new PlayerStats(4, 20, 12, 5, 30, 8));
			});
			ctx.waitTicks(10);
			ctx.setScreen(() -> null);
			ctx.waitTicks(10);

			// ---- Ouverture : aperçu, puis Équipage sans équipage
			ctx.setScreen(ProfileScreen::new);
			ctx.waitTicks(10);
			park(ctx);
			ctx.waitTicks(4);
			ctx.takeScreenshot("profil_00_ouverture");
			clickTab(ctx, CREW);
			ctx.waitTicks(10);
			park(ctx);
			ctx.takeScreenshot("profil_01_equipage_vide");

			// ---- Création d'un équipage (paquet envoyé comme le fait l'écran de nom), puis l'onglet Équipage rempli
			ctx.runOnClient(mc -> ClientCrew.send(new CrewActionPayload(CrewActionPayload.CREATE, "Pirates du Magma",
					minepiece.noah.crew.CrewLogo.preset(Faction.PIRATE, 0))));
			ctx.waitTicks(20);
			ctx.runOnClient(mc -> ClientCrew.send(new CrewActionPayload(CrewActionPayload.REFRESH)));
			ctx.waitTicks(20);
			park(ctx);
			ctx.takeScreenshot("profil_02_equipage");
			log("onglet : " + tab(ctx));

			// ---- Aperçu, avec survol de la carte du fruit
			clickTab(ctx, PROFILE);
			ctx.waitTicks(6);
			park(ctx);
			ctx.takeScreenshot("profil_03_apercu");
			hoverContent(ctx, 0.5, 0.12);
			ctx.waitTicks(4);
			ctx.takeScreenshot("profil_04_apercu_survol_fruit");
			ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
			ctx.waitTicks(6);
			log("clic sur la carte du fruit -> onglet " + tab(ctx));

			// ---- Fiche du fruit : haut, milieu, bas (molette)
			clickTab(ctx, FRUIT);
			fruitPages(ctx, "magu");

			// ---- Fiche de la race
			clickTab(ctx, RACE);
			ctx.waitTicks(6);
			park(ctx);
			ctx.takeScreenshot("profil_08_race_humain");

			// ---- Stats : un clic sur « + » (Vitalité)
			clickTab(ctx, STATS);
			ctx.waitTicks(6);
			park(ctx);
			ctx.takeScreenshot("profil_09_stats");
			hover(ctx, s -> {
				double[] c = s.guiCenterOfContent();
				return new double[] {c[0] + 125 * scale(s), c[1] - 38 * scale(s)};
			});
			ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
			ctx.waitTicks(10);
			log("points après un clic sur + : " + server.computeOnServer(s -> ModAttachments.stats(player(s)).toString()));
			ctx.takeScreenshot("profil_10_stats_apres_clic");

			// ---- Autres races (Skypiéen, Lunarien, Homme-Poisson), faction Marine pour l'une d'elles
			Object[][] races = {{Race.SKYPIEAN, Faction.PIRATE, "skypieen"}, {Race.LUNARIAN, Faction.REVOLUTIONARY, "lunarien"},
					{Race.FISHMAN, Faction.MARINE, "homme_poisson"}};
			for (Object[] r : races) {
				server.runOnServer(s -> player(s).setAttached(ModAttachments.PROFILE,
						new PlayerProfile((Race) r[0], (Faction) r[1], CombatStyle.SWORDSMAN)));
				ctx.waitTicks(6);
				clickTab(ctx, RACE);
				ctx.waitTicks(6);
				park(ctx);
				ctx.takeScreenshot("profil_11_race_" + r[2]);
				scrollToEnd(ctx);
				ctx.takeScreenshot("profil_11_race_" + r[2] + "_bas");
				clickTab(ctx, PROFILE);
				ctx.waitTicks(6);
				park(ctx);
				ctx.takeScreenshot("profil_12_apercu_" + r[2]);
			}
			server.runOnServer(s -> player(s).setAttached(ModAttachments.PROFILE,
					new PlayerProfile(Race.HUMAN, Faction.PIRATE, CombatStyle.SWORDSMAN)));

			// ---- Autres fruits : kits (Soru), Gear Second (Gomu), formes (Neko), Logia (Mera)
			for (DevilFruit fruit : new DevilFruit[] {DevilFruit.SORU_SORU_NO_MI, DevilFruit.GOMU_GOMU_NO_MI,
					DevilFruit.NEKO_NEKO_NO_MI, DevilFruit.MERA_MERA_NO_MI}) {
				server.runOnServer(s -> player(s).setAttached(ModAttachments.FRUIT, fruit));
				ctx.waitTicks(6);
				clickTab(ctx, PROFILE);
				clickTab(ctx, FRUIT);
				fruitPages(ctx, fruit.name().toLowerCase().replace("_no_mi", ""));
			}

			// ---- Sans fruit
			server.runOnServer(s -> player(s).removeAttached(ModAttachments.FRUIT));
			ctx.waitTicks(6);
			clickTab(ctx, FRUIT);
			ctx.waitTicks(6);
			park(ctx);
			ctx.takeScreenshot("profil_20_sans_fruit");
			clickTab(ctx, PROFILE);
			ctx.waitTicks(6);
			park(ctx);
			ctx.takeScreenshot("profil_21_apercu_sans_fruit");
			server.runOnServer(s -> player(s).setAttached(ModAttachments.FRUIT, DevilFruit.MAGU_MAGU_NO_MI));

			// ---- Flèches du clavier : onglet suivant
			ctx.getInput().pressKey(InputConstants.KEY_RIGHT);
			ctx.waitTicks(4);
			log("flèche droite depuis Profil -> " + tab(ctx));

			// ---- Résolutions et GUI Scale
			clickTab(ctx, PROFILE);
			int[][] sizes = {{1920, 1080}, {1366, 768}, {1280, 720}};
			for (int[] size : sizes) {
				ctx.getInput().resizeWindow(size[0], size[1]);
				for (int gs : new int[] {0, 2, 3}) {
					ctx.runOnClient(mc -> {
						mc.options.guiScale().set(gs);
						mc.resizeGui();
					});
					ctx.waitTicks(4);
					park(ctx);
					ctx.waitTicks(2);
					int real = ctx.computeOnClient(mc -> (int) mc.getWindow().getGuiScale());
					ctx.takeScreenshot("profil_30_" + size[0] + "x" + size[1] + "_gui" + (gs == 0 ? "auto" + real : String.valueOf(gs)));
				}
			}
			ctx.getInput().resizeWindow(1920, 1080);
			ctx.runOnClient(mc -> {
				mc.options.guiScale().set(0);
				mc.resizeGui();
			});
			ctx.waitTicks(4);
			ctx.setScreen(() -> null);
		}
	}

	/** Haut, milieu et bas de la fiche du fruit (molette dans la zone de contenu). */
	private static void fruitPages(ClientGameTestContext ctx, String name) {
		ctx.waitTicks(6);
		park(ctx);
		ctx.takeScreenshot("profil_05_fruit_" + name + "_1");
		int max = ctx.computeOnClient(mc -> ((ProfileScreen) mc.gui.screen()).maxContentScroll());
		log("fiche " + name + " : défilement max " + max);
		int page = 1;
		while (page < 6 && ctx.computeOnClient(mc -> ((ProfileScreen) mc.gui.screen()).contentScroll()) < max) {
			hover(ctx, ProfileScreen::guiCenterOfContent);
			ctx.getInput().scroll(-6);
			ctx.waitTicks(4);
			park(ctx);
			ctx.waitTicks(2);
			page++;
			ctx.takeScreenshot("profil_05_fruit_" + name + "_" + page);
		}
	}

	private static void scrollToEnd(ClientGameTestContext ctx) {
		hover(ctx, ProfileScreen::guiCenterOfContent);
		ctx.getInput().scroll(-30);
		ctx.waitTicks(4);
		park(ctx);
		ctx.waitTicks(2);
	}

	private static void log(String msg) {
		System.out.println("[ProfileVisualTest] " + msg);
	}

	private static String tab(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> mc.gui.screen() instanceof ProfileScreen s ? s.tabName() : "écran fermé");
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	/** Unités d'interface par unité de la fiche (1, ou moins si l'écran est petit). */
	private static double scale(ProfileScreen s) {
		double[] a = s.guiCenterOfTab(0);
		double[] b = s.guiCenterOfTab(1);
		return (b[0] - a[0]) / 54.0;
	}

	private static void clickTab(ClientGameTestContext ctx, int index) {
		hover(ctx, s -> s.guiCenterOfTab(index));
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTicks(2);
	}

	/** Souris à une position relative de la zone de contenu (0..1), pour un survol. */
	private static void hoverContent(ClientGameTestContext ctx, double fx, double fy) {
		hover(ctx, s -> {
			double[] c = s.guiCenterOfContent();
			double k = scale(s);
			return new double[] {c[0] + (fx - 0.5) * 270 * k, c[1] + (fy - 0.5) * 160 * k};
		});
	}

	/** Place la souris sur un élément de l'écran (coordonnées d'interface -> pixels de la fenêtre). */
	private static void hover(ClientGameTestContext ctx, java.util.function.Function<ProfileScreen, double[]> where) {
		double[] p = ctx.computeOnClient(mc -> {
			double[] g = where.apply((ProfileScreen) mc.gui.screen());
			double k = mc.getWindow().getGuiScale();
			return new double[] {g[0] * k, g[1] * k};
		});
		ctx.getInput().setCursorPos(p[0], p[1]);
	}

	/** Souris en bas à gauche de la fenêtre, hors de la fiche, pour des captures sans survol. */
	private static void park(ClientGameTestContext ctx) {
		int[] size = ctx.computeOnClient(mc -> new int[] {mc.getWindow().getWidth(), mc.getWindow().getHeight()});
		ctx.getInput().setCursorPos(size[0] * 0.02, size[1] * 0.5);
	}
}
