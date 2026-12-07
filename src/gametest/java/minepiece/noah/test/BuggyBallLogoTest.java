package minepiece.noah.test;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.CameraType;

/**
 * Logo du Boulet Baggy (objet boulet_baggy, 64 x 64) : dans la barre et en main, au sol, puis lancé (le projectile
 * BuggyBallEntity est dessiné avec la même texture).
 *   captures : build/run/clientGameTest/screenshots, préfixe buggy_ball_.
 */
public class BuggyBallLogoTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.getInput().resizeWindow(1600, 900);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamemode survival @a");
			server.runCommand("clear @a");
			server.runCommand("give @a minepiece:boulet_baggy 16");
			ctx.waitTicks(20);
			ctx.runOnClient(c -> c.player.getInventory().setSelectedSlot(0));
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.waitTicks(220);   // les messages du chat s'effacent
			ctx.takeScreenshot(TestScreenshotOptions.of("buggy_ball_main"));
			// au sol, devant le joueur
			server.runCommand("execute at @a run summon item ~ ~0.2 ~2.2 {Item:{id:\"minepiece:boulet_baggy\",count:1},PickupDelay:32767}");
			ctx.waitTicks(30);
			ctx.takeScreenshot(TestScreenshotOptions.of("buggy_ball_sol"));
			// 3e personne de face : le boulet tenu en main
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			ctx.waitTicks(10);
			ctx.takeScreenshot(TestScreenshotOptions.of("buggy_ball_3e_personne"));
			// lancé
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.runOnClient(c -> c.player.setXRot(-5));
			ctx.waitTicks(5);
			ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
			ctx.waitTicks(3);
			ctx.takeScreenshot(TestScreenshotOptions.of("buggy_ball_lance"));
			ctx.waitTicks(3);
			ctx.takeScreenshot(TestScreenshotOptions.of("buggy_ball_lance2"));
		}
	}
}
