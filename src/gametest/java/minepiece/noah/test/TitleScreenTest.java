package minepiece.noah.test;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.TitleScreen;

/**
 * Menu principal (image SHOOKPIECE - PIRATE EDITION) à plusieurs tailles de fenêtre : l'image remplit l'écran sans être
 * déformée, le logo reste visible au-dessus des boutons de Minecraft.
 *   captures : build/run/clientGameTest/screenshots, préfixe titre_
 */
public class TitleScreenTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext ctx) {
		ctx.setScreen(TitleScreen::new);
		for (int[] s : new int[][] {{1920, 1080}, {1600, 900}, {1366, 768}, {1280, 1024}}) {
			ctx.getInput().resizeWindow(s[0], s[1]);
			ctx.waitTicks(20);
			ctx.takeScreenshot("titre_" + s[0] + "x" + s[1]);
		}
	}
}
