package minepiece.noah.test;

import java.lang.reflect.Field;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.client.ProfileScreen;
import minepiece.noah.client.crew.ClientCrew;
import minepiece.noah.client.crew.CrewInviteScreen;
import minepiece.noah.data.CombatStyle;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.Faction;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.data.PlayerLevel;
import minepiece.noah.data.PlayerProfile;
import minepiece.noah.data.Race;
import minepiece.noah.network.CrewActionPayload;
import minepiece.noah.network.CrewSyncPayload;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Onglet Équipage : bouton « Inviter » du capitaine, puis l'écran des invitations : bouton « Inviter » d'une ligne et bouton
 * de fermeture, cliqués à la souris comme un joueur. En solo il n'y a personne à inviter : deux noms sont ajoutés à la
 * liste reçue du serveur pour avoir des lignes.
 *   ./gradlew runClientGameTest     (captures : build/run/clientGameTest/screenshots, préfixe crew_)
 */
public class ProfileCrewTest implements FabricClientGameTest {
	private static final int CREW_TAB = 1;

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
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.setAttached(ModAttachments.PROFILE, new PlayerProfile(Race.HUMAN, Faction.PIRATE, CombatStyle.SWORDSMAN));
				p.setAttached(ModAttachments.LEVEL, new PlayerLevel(100, 0L));
				p.setAttached(ModAttachments.FRUIT, DevilFruit.GOMU_GOMU_NO_MI);
			});
			ctx.waitTicks(10);
			ctx.runOnClient(mc -> ClientCrew.send(new CrewActionPayload(CrewActionPayload.CREATE, "Pirates du Chapeau",
					minepiece.noah.crew.CrewLogo.preset(Faction.PIRATE, 0))));
			ctx.waitTicks(20);
			ctx.setScreen(() -> null);
			ctx.waitTicks(10);

			// ---- Fiche, onglet Équipage, bouton « Inviter »
			ctx.setScreen(ProfileScreen::new);
			ctx.waitTicks(6);
			hover(ctx, s -> s.guiCenterOfTab(CREW_TAB));
			ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
			ctx.waitTicks(10);
			park(ctx);
			ctx.takeScreenshot("crew_1_onglet");
			hover(ctx, s -> s.guiCenterOfCrewButton(1));
			ctx.takeScreenshot("crew_2_survol_inviter");
			ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
			ctx.waitTicks(10);
			log("après clic sur Inviter : écran = " + screen(ctx));

			// ---- Écran des invitations : deux noms ajoutés à la liste du serveur
			if (ctx.computeOnClient(mc -> mc.gui.screen() instanceof CrewInviteScreen)) {
				ctx.runOnClient(mc -> addCandidates(List.of("Zoro", "Nami")));
				ctx.waitTicks(4);
				park(ctx);
				ctx.takeScreenshot("crew_3_invitations");
				// « Inviter » de la 1re ligne
				clickInvite(ctx, inviteRow(ctx, 0));
				ctx.waitTicks(10);
				log("après clic sur Inviter (ligne Zoro) : écran = " + screen(ctx) + ", message du serveur = " + ClientCrew.message());
				park(ctx);
				ctx.takeScreenshot("crew_4_apres_inviter");
				// bouton du bas (fermer)
				clickInvite(ctx, closeButton(ctx));
				ctx.waitTicks(10);
				log("après clic sur le bouton du bas : écran = " + screen(ctx));
				park(ctx);
				ctx.takeScreenshot("crew_5_apres_fermer");
				// écran des invitations ouvert directement (pas depuis un clic), puis clic sur le bouton du bas
				ctx.setScreen(CrewInviteScreen::new);
				ctx.waitTicks(10);
				clickInvite(ctx, closeButton(ctx));
				ctx.waitTicks(10);
				log("ouvert directement, après clic sur le bouton du bas : écran = " + screen(ctx));
				// Échap depuis l'écran des invitations
				ctx.setScreen(CrewInviteScreen::new);
				ctx.waitTicks(10);
				ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
				ctx.waitTicks(10);
				log("après Échap sur l'écran des invitations : écran = " + screen(ctx));
			}
			ctx.setScreen(() -> null);
		}
	}

	/** Ajoute des noms à la liste « joueurs à inviter » reçue du serveur (personne d'autre en solo). */
	private static void addCandidates(List<String> names) {
		try {
			Field f = ClientCrew.class.getDeclaredField("data");
			f.setAccessible(true);
			CrewSyncPayload d = (CrewSyncPayload) f.get(null);
			f.set(null, new CrewSyncPayload(d.allowed(), d.info(), d.invites(), names));
		} catch (ReflectiveOperationException e) {
			throw new RuntimeException(e);
		}
	}

	/** Centre du bouton « Inviter » de la ligne i (mêmes positions que CrewInviteScreen). */
	private static double[] inviteRow(ClientGameTestContext ctx, int i) {
		return ctx.computeOnClient(mc -> {
			int w = mc.gui.screen().width;
			int h = mc.gui.screen().height;
			int px = (w - 200) / 2;
			int py = Math.max(2, (h - 180) / 2);
			return new double[] {px + 200 - 60 + 23, py + 26 + i * 16 + 1 + 6};
		});
	}

	private static double[] closeButton(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> {
			int w = mc.gui.screen().width;
			int h = mc.gui.screen().height;
			int px = (w - 200) / 2;
			int py = Math.max(2, (h - 180) / 2);
			return new double[] {px + 100, py + 180 - 22 + 8};
		});
	}

	private static void clickInvite(ClientGameTestContext ctx, double[] gui) {
		double k = ctx.computeOnClient(mc -> mc.getWindow().getGuiScale());
		ctx.getInput().setCursorPos(gui[0] * k, gui[1] * k);
		ctx.waitTicks(2);
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
	}

	private static String screen(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> mc.gui.screen() == null ? "aucun"
				: mc.gui.screen().getClass().getSimpleName()
						+ (mc.gui.screen() instanceof ProfileScreen ps ? " (onglet " + ps.tabName() + ")" : ""));
	}

	private static void log(String msg) {
		System.out.println("[ProfileCrewTest] " + msg);
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void hover(ClientGameTestContext ctx, java.util.function.Function<ProfileScreen, double[]> where) {
		double[] p = ctx.computeOnClient(mc -> {
			double[] g = where.apply((ProfileScreen) mc.gui.screen());
			double k = mc.getWindow().getGuiScale();
			return new double[] {g[0] * k, g[1] * k};
		});
		ctx.getInput().setCursorPos(p[0], p[1]);
	}

	private static void park(ClientGameTestContext ctx) {
		int[] size = ctx.computeOnClient((Minecraft mc) -> new int[] {mc.getWindow().getWidth(), mc.getWindow().getHeight()});
		ctx.getInput().setCursorPos(size[0] * 0.02, size[1] * 0.5);
	}
}
