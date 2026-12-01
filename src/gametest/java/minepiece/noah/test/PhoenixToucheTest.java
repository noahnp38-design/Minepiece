package minepiece.noah.test;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.server.level.ServerPlayer;

/**
 * Touches du Phénix : plus de touche « forme humaine » ; B fait le tour des formes (humain -> hybride -> phénix -> humain),
 * N ne fait plus rien, et l'écran des commandes ne la propose plus. Vraies touches pressées.
 *   captures : build/run/clientGameTest/screenshots, préfixe touche_
 */
public class PhoenixToucheTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule doDaylightCycle false");
			server.runCommand("gamemode survival @a");
			server.runOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().get(0);
				p.setAttached(ModAttachments.FRUIT, DevilFruit.TORI_TORI_NO_MI_PHOENIX);
				p.setAttached(ModAttachments.LEVEL, new minepiece.noah.data.PlayerLevel(20, 0));
			});
			ctx.getInput().resizeWindow(1600, 900);
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			ctx.waitTicks(20);
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(60);
			ctx.takeScreenshot(TestScreenshotOptions.of("touche_b_1_hybride"));
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(80);
			ctx.takeScreenshot(TestScreenshotOptions.of("touche_b_2_phenix"));
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(60);
			ctx.takeScreenshot(TestScreenshotOptions.of("touche_b_3_humain"));
			// N : plus aucun effet (on reste humain)
			ctx.getInput().pressKey(InputConstants.KEY_N);
			ctx.waitTicks(40);
			ctx.takeScreenshot(TestScreenshotOptions.of("touche_n_sans_effet"));
			// écran des commandes : catégorie des techniques du mod (en fin de liste)
			ctx.setScreen(() -> new KeyBindsScreen(null, net.minecraft.client.Minecraft.getInstance().options));
			ctx.waitTicks(10);
			for (int i = 0; i < 40; i++) ctx.getInput().scroll(-10);
			ctx.waitTicks(10);
			ctx.takeScreenshot(TestScreenshotOptions.of("touche_commandes"));
			for (int i = 0; i < 6; i++) ctx.getInput().scroll(3);
			ctx.waitTicks(5);
			ctx.takeScreenshot(TestScreenshotOptions.of("touche_commandes_2"));
			ctx.setScreen(() -> null);
		}
	}
}
