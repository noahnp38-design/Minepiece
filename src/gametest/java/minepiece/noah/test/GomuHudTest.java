package minepiece.noah.test;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.CameraType;

/**
 * HUD du Gomu Gomu no Mi : le joueur mange le fruit, capture des logos des techniques (forme de base : Pistol, Gatling,
 * Bazooka, Rocket), puis en Gear Second (logos Jet).
 *   captures : build/run/clientGameTest/screenshots, préfixe gomu_hud_.
 */
public class GomuHudTest implements FabricClientGameTest {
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
			server.runCommand("effect give @a saturation 100 20 true");
			ctx.waitTicks(220); // le message « Tu as mangé... » du chat s'efface (sinon il cache le bandeau de forme)
			ctx.takeScreenshot(TestScreenshotOptions.of("gomu_hud_base"));
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(60);
			ctx.takeScreenshot(TestScreenshotOptions.of("gomu_hud_gear2"));
			// B une 2e fois : retour à la forme de base (comme la touche de forme des Zoan)
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(30);
			ctx.takeScreenshot(TestScreenshotOptions.of("gomu_hud_retour_base"));
		}
	}
}
