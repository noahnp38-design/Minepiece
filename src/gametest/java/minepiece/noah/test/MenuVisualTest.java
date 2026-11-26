package minepiece.noah.test;

import java.util.function.Function;

import minepiece.noah.client.SelectionScreen;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.data.PlayerProfile;
import minepiece.noah.network.SelectionPayload;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import com.mojang.blaze3d.platform.InputConstants;

/**
 * Menu de création de personnage (SelectionScreen) dans le vrai jeu : ouverture automatique à la première connexion,
 * clics « comme un joueur » (factions, races, flèches, rotation, zoom, validation), plusieurs résolutions et GUI Scale,
 * puis contrôle côté serveur (profil enregistré une seule fois, paquet invalide refusé).
 *   ./gradlew runClientGameTest     (captures : build/run/clientGameTest/screenshots, préfixe menu_)
 */
public class MenuVisualTest implements FabricClientGameTest {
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
			boolean auto = ctx.computeOnClient(mc -> mc.gui.screen() instanceof SelectionScreen);
			log("ouverture automatique à la connexion : " + auto);
			if (!auto) {
				ctx.setScreen(SelectionScreen::new);
			}
			ctx.waitTicks(10);
			park(ctx);
			ctx.takeScreenshot("menu_1920_00_ouverture");

			// faction Pirate + race Homme-Poisson (comme l'image de référence)
			click(ctx, s -> s.guiCenterOfFaction(0));
			click(ctx, s -> s.guiCenterOfRace(2));
			park(ctx);
			ctx.waitTicks(5);
			ctx.takeScreenshot("menu_1920_01_homme_poisson");
			log("après clics : " + state(ctx));

			// races choisies dans la liste de gauche
			String[] names = {"humain", "skypieen", "homme_poisson", "mink", "lunarian"};
			for (int r : new int[] {3, 4, 0, 1}) {
				click(ctx, s -> s.guiCenterOfRace(r));
				park(ctx);
				ctx.waitTicks(6);
				ctx.takeScreenshot("menu_1920_02_" + names[r]);
				log("liste -> " + state(ctx));
			}
			click(ctx, s -> s.guiCenterOfRace(2));
			ctx.waitTicks(8);

			// survol des boutons (faction Marine : la description présente la faction ; bouton Commencer)
			hover(ctx, s -> s.guiCenterOfFaction(1));
			ctx.waitTicks(4);
			ctx.takeScreenshot("menu_1920_03_survol_marine");
			hover(ctx, s -> s.guiCenterOfStart());
			ctx.waitTicks(4);
			ctx.takeScreenshot("menu_1920_04_survol_commencer");

			// flèches : elles font TOURNER le personnage (la race ne change pas) ; 2 clics = profil, 4 clics = dos
			for (int i = 0; i < 2; i++) {
				click(ctx, s -> s.guiCenterOfArrow(1));
				ctx.waitTicks(4);
			}
			park(ctx);
			ctx.waitTicks(10);
			log("2 clics flèche droite : rotation " + yaw(ctx) + " / " + state(ctx));
			ctx.takeScreenshot("menu_1920_05_fleches_profil");
			for (int i = 0; i < 2; i++) {
				click(ctx, s -> s.guiCenterOfArrow(1));
				ctx.waitTicks(4);
			}
			park(ctx);
			ctx.waitTicks(10);
			log("4 clics flèche droite : rotation " + yaw(ctx) + " / " + state(ctx));
			ctx.takeScreenshot("menu_1920_06_fleches_dos");
			// flèche gauche maintenue 1,5 s : rotation continue
			hover(ctx, s -> s.guiCenterOfArrow(-1));
			ctx.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
			ctx.waitTicks(30);
			ctx.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
			ctx.waitTicks(10);
			log("flèche gauche maintenue 1,5 s : rotation " + yaw(ctx) + " / " + state(ctx));

			// Lunarian et Skypiéen de dos (flamme, ailes) : choisir la race la remet de face, puis 4 clics sur la flèche
			for (int r : new int[] {4, 1}) {
				click(ctx, s -> s.guiCenterOfRace(r));
				ctx.waitTicks(10);
				log("race " + names[r] + " : rotation " + yaw(ctx));
				for (int i = 0; i < 4; i++) {
					click(ctx, s -> s.guiCenterOfArrow(1));
					ctx.waitTicks(3);
				}
				park(ctx);
				ctx.waitTicks(12);
				ctx.takeScreenshot("menu_1920_07_dos_" + names[r]);
			}
			click(ctx, s -> s.guiCenterOfRace(2));
			ctx.waitTicks(10);

			// glisser avec le clic maintenu sur le personnage : 1,6 degré par unité virtuelle (10 x 5,625 = 90 degrés)
			double step = 5.625 * unit(ctx);
			hover(ctx, s -> s.guiCenterOfStage());
			ctx.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
			for (int i = 0; i < 10; i++) {
				ctx.getInput().moveCursor(-step, 0);
			}
			ctx.waitTicks(2);
			log("glissé de 90 degrés : rotation " + yaw(ctx));
			ctx.takeScreenshot("menu_1920_08_glisse_profil");
			ctx.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
			ctx.waitTicks(8);
			// double-clic sur le personnage : retour de face
			ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
			ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
			ctx.waitTicks(20);
			log("double-clic : rotation " + yaw(ctx));
			ctx.getInput().scroll(3);
			ctx.waitTicks(10);
			park(ctx);
			ctx.takeScreenshot("menu_1920_09_zoom");
			ctx.getInput().scroll(-3);
			ctx.waitTicks(10);

			// résolutions et GUI Scale
			int[][] sizes = {{1920, 1080}, {1600, 900}, {1366, 768}};
			for (int[] size : sizes) {
				ctx.getInput().resizeWindow(size[0], size[1]);
				for (int gs : new int[] {0, 2, 3, 4}) {
					ctx.runOnClient(mc -> {
						mc.options.guiScale().set(gs);
						mc.resizeGui();
					});
					ctx.waitTicks(4);
					park(ctx);
					ctx.waitTicks(2);
					int real = ctx.computeOnClient(mc -> (int) mc.getWindow().getGuiScale());
					ctx.takeScreenshot("menu_" + size[0] + "x" + size[1] + "_gui" + (gs == 0 ? "auto" + real : String.valueOf(gs)));
				}
			}
			ctx.getInput().resizeWindow(1920, 1080);
			ctx.runOnClient(mc -> {
				mc.options.guiScale().set(0);
				mc.resizeGui();
			});
			ctx.waitTicks(4);

			// validation (double clic rapide : un seul enregistrement)
			click(ctx, s -> s.guiCenterOfStart());
			ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
			ctx.waitTicks(20);
			boolean closed = ctx.computeOnClient(mc -> !(mc.gui.screen() instanceof SelectionScreen));
			log("écran fermé après validation : " + closed);
			log("profil serveur : " + profile(server));

			// un 2e paquet (client modifié) ne change rien
			ctx.runOnClient(mc -> ClientPlayNetworking.send(new SelectionPayload(4, 1)));
			ctx.waitTicks(10);
			log("après 2e paquet : " + profile(server));

			// paquet invalide sans profil (faction Chasseur de primes) : refusé, menu rouvert
			server.runOnServer(s -> player(s).removeAttached(ModAttachments.PROFILE));
			ctx.runOnClient(mc -> ClientPlayNetworking.send(new SelectionPayload(0, 3)));
			ctx.waitTicks(20);
			log("après paquet invalide : " + profile(server) + " / menu rouvert : "
					+ ctx.computeOnClient(mc -> mc.gui.screen() instanceof SelectionScreen));
			ctx.takeScreenshot("menu_1920_08_rouvert");
			ctx.setScreen(() -> null);
		}
	}

	private static void log(String msg) {
		System.out.println("[MenuVisualTest] " + msg);
	}

	private static float yaw(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> mc.gui.screen() instanceof SelectionScreen s ? s.previewYaw() : Float.NaN);
	}

	private static String state(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> mc.gui.screen() instanceof SelectionScreen s
				? s.selectedRace() + " / " + s.selectedFaction() : "écran fermé");
	}

	private static String profile(TestServerContext server) {
		return server.computeOnServer(s -> {
			PlayerProfile p = player(s).getAttached(ModAttachments.PROFILE);
			return p == null ? "aucun" : p.race() + " / " + p.faction() + " / " + p.combatStyle();
		});
	}

	private static ServerPlayer player(net.minecraft.server.MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	/** Pixels de fenêtre par unité virtuelle du menu (repère 640 x 360). */
	private static double unit(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> Math.min(mc.getWindow().getWidth() / 640.0, mc.getWindow().getHeight() / 360.0));
	}

	/** Place la souris sur un élément de l'écran (coordonnées d'interface -> pixels de la fenêtre). */
	private static void hover(ClientGameTestContext ctx, Function<SelectionScreen, double[]> where) {
		double[] p = ctx.computeOnClient(mc -> {
			double[] g = where.apply((SelectionScreen) mc.gui.screen());
			double k = mc.getWindow().getGuiScale();
			return new double[] {g[0] * k, g[1] * k};
		});
		ctx.getInput().setCursorPos(p[0], p[1]);
	}

	private static void click(ClientGameTestContext ctx, Function<SelectionScreen, double[]> where) {
		hover(ctx, where);
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTicks(2);
	}

	/** Souris dans un coin neutre (ciel), pour des captures sans survol. */
	private static void park(ClientGameTestContext ctx) {
		int[] size = ctx.computeOnClient(mc -> new int[] {mc.getWindow().getWidth(), mc.getWindow().getHeight()});
		ctx.getInput().setCursorPos(size[0] * 0.50, size[1] * 0.22);
	}
}
