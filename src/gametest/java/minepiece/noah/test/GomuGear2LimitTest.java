package minepiece.noah.test;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.gomu.GomuAbilities;
import minepiece.noah.ability.gomu.GomuConfig;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.CameraType;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * Gear Second limité (durée raccourcie à 6 s et recharge à 8 s pour le test) : il se relâche tout seul au bout du temps,
 * B est refusé pendant la recharge, accepté ensuite ; un retour volontaire avec B lance aussi la recharge ; /resetcd la
 * remet à zéro. Le bandeau du HUD affiche le temps qui reste puis la recharge.
 *   captures : build/run/clientGameTest/screenshots, préfixe g2lim_ ; vérifications : lignes [G2Limit] du journal.
 */
public class GomuGear2LimitTest implements FabricClientGameTest {
	private static int failures;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.getInput().resizeWindow(1600, 900);
			server.runCommand("time set noon");
			server.runCommand("gamemode survival @a");
			server.runCommand("clear @a");
			server.runCommand("give @a minepiece:gomu_gomu_no_mi");
			server.runCommand("effect give @a hunger 2 255 true");
			ctx.waitTicks(10);
			ctx.runOnClient(c -> c.player.getInventory().setSelectedSlot(0));
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.getInput().holdMouse(InputConstants.MOUSE_BUTTON_RIGHT);
			ctx.waitTicks(75);
			ctx.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_RIGHT);
			server.runCommand("effect give @a saturation 1000 20 true");
			GomuConfig.get().gear2DurationSeconds = 6;
			GomuConfig.get().gear2CooldownSeconds = 8;
			ctx.waitTicks(220);   // le message « Tu as mangé... » du chat s'efface

			// 1. activation : 2 s de passage animé, puis 6 s de Gear Second
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(60);
			check(server, "actif apres B", GomuAbilities.SECOND);
			ctx.takeScreenshot(TestScreenshotOptions.of("g2lim_1_actif"));
			// 2. le temps s'écoule : retour tout seul à la forme de base, la recharge commence
			ctx.waitTicks(110);
			check(server, "fin automatique apres 6 s", GomuAbilities.BASE);
			cooldown(server, "recharge apres la fin automatique");
			ctx.takeScreenshot(TestScreenshotOptions.of("g2lim_2_fin_auto"));
			// 3. B pendant la recharge : refusé
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(6);
			check(server, "B refuse pendant la recharge", GomuAbilities.BASE);
			ctx.takeScreenshot(TestScreenshotOptions.of("g2lim_3_refus"));
			// 4. après la recharge : accepté
			ctx.waitTicks(160);
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(10);
			check(server, "B accepte apres la recharge", GomuAbilities.SECOND);
			// 5. retour volontaire avec B : la recharge démarre aussi
			ctx.waitTicks(50);
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(10);
			check(server, "retour volontaire", GomuAbilities.BASE);
			cooldown(server, "recharge apres le retour volontaire");
			ctx.takeScreenshot(TestScreenshotOptions.of("g2lim_4_retour_volontaire"));
			// 6. /resetcd remet aussi le Gear Second à zéro
			server.runCommand("resetcd @p");
			ctx.waitTicks(4);
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(10);
			check(server, "B accepte apres /resetcd", GomuAbilities.SECOND);
			ctx.waitTicks(40);
			ctx.takeScreenshot(TestScreenshotOptions.of("g2lim_5_apres_resetcd"));

			GomuConfig def = new GomuConfig();
			GomuConfig.get().gear2DurationSeconds = def.gear2DurationSeconds;
			GomuConfig.get().gear2CooldownSeconds = def.gear2CooldownSeconds;
			System.out.println("[G2Limit] " + (failures == 0 ? "TOUT OK" : failures + " ECHEC(S)"));
		}
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void check(TestServerContext server, String what, int expected) {
		server.runOnServer(s -> {
			int g = GomuAbilities.gear(player(s));
			boolean ok = g == expected;
			if (!ok) {
				failures++;
			}
			System.out.println("[G2Limit] " + (ok ? "OK " : "ECHEC ") + what + " : gear = " + g + " (attendu " + expected + ")");
		});
	}

	private static void cooldown(TestServerContext server, String what) {
		server.runOnServer(s -> {
			long left = GomuAbilities.secondCooldown((ServerLevel) player(s).level(), player(s));
			boolean ok = left > 100 && left <= 160;
			if (!ok) {
				failures++;
			}
			System.out.println("[G2Limit] " + (ok ? "OK " : "ECHEC ") + what + " : " + left + " ticks (attendu 101..160)");
		});
	}
}
