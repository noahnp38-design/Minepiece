package minepiece.noah.test;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.client.ProfileScreen;
import minepiece.noah.data.CombatStyle;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.Faction;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.data.PlayerLevel;
import minepiece.noah.data.PlayerProfile;
import minepiece.noah.data.Race;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Onglet Race de la fiche du joueur, sans la section « Commandes » : captures du haut en bas pour chaque race
 * (Skypiéen, Homme-Poisson et Lunarien avaient des commandes).
 *   ./gradlew runClientGameTest     (captures : build/run/clientGameTest/screenshots, préfixe race_)
 */
public class ProfileRaceTest implements FabricClientGameTest {
	private static final int RACE_TAB = 3;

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
				p.setAttached(ModAttachments.LEVEL, new PlayerLevel(100, 0L));
				p.setAttached(ModAttachments.FRUIT, DevilFruit.GOMU_GOMU_NO_MI);
				p.setAttached(ModAttachments.BOUNTY, 30_000_000L);
				p.setAttached(ModAttachments.BERRIES, 1370L);
			});
			ctx.setScreen(() -> null);
			ctx.waitTicks(10);
			for (Race race : Race.values()) {
				server.runOnServer(s -> player(s).setAttached(ModAttachments.PROFILE, new PlayerProfile(race, Faction.PIRATE, CombatStyle.SWORDSMAN)));
				ctx.waitTicks(10);
				sheet(ctx, race.name().toLowerCase());
			}
		}
	}

	/** Ouvre la fiche, onglet Race, et la capture du haut en bas (molette). */
	private static void sheet(ClientGameTestContext ctx, String name) {
		ctx.setScreen(ProfileScreen::new);
		ctx.waitTicks(6);
		hover(ctx, s -> s.guiCenterOfTab(RACE_TAB));
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTicks(6);
		park(ctx);
		ctx.takeScreenshot("race_" + name + "_1");
		int max = ctx.computeOnClient(mc -> ((ProfileScreen) mc.gui.screen()).maxContentScroll());
		int page = 1;
		while (page < 6 && ctx.computeOnClient(mc -> ((ProfileScreen) mc.gui.screen()).contentScroll()) < max) {
			hover(ctx, ProfileScreen::guiCenterOfContent);
			ctx.getInput().scroll(-6);
			ctx.waitTicks(4);
			park(ctx);
			ctx.waitTicks(2);
			page++;
			ctx.takeScreenshot("race_" + name + "_" + page);
		}
		System.out.println("[ProfileRaceTest] " + name + " : " + page + " capture(s), défilement max " + max);
		ctx.setScreen(() -> null);
		ctx.waitTicks(6);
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
