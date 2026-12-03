package minepiece.noah.test;

import java.util.concurrent.atomic.AtomicReference;

import com.mojang.blaze3d.platform.InputConstants;

import minepiece.noah.chest.FruitChestSystem;
import minepiece.noah.item.ModItems;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/**
 * Coffre à Fruits par le vrai chemin (coffre + clé, ouverture côté serveur) puis vrai clic de souris sur FERMER.
 *   captures : build/run/clientGameTest/screenshots, préfixe fc_
 */
public class FruitChestCloseTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.getInput().resizeWindow(1600, 900);
			for (int round = 0; round < 2; round++) {
				final int r = round;
				server.runOnServer(s -> {
					ServerPlayer p = s.getPlayerList().getPlayers().get(0);
					p.getInventory().clearContent();
					p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.FRUIT_CHEST));
					p.getInventory().setItem(8, new ItemStack(ModItems.FRUIT_KEY));
					FruitChestSystem.tryOpen(p, InteractionHand.MAIN_HAND);
				});
				ctx.waitTicks(20);
				ctx.takeScreenshot("fc_" + r + "_roule");
				ctx.waitTicks(60);
				ctx.takeScreenshot("fc_" + r + "_ralenti");
				ctx.waitTicks(90);
				AtomicReference<double[]> pos = new AtomicReference<>();
				ctx.runOnClient(mc -> {
					double scale = mc.getWindow().getGuiScale();
					int w = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();
					int[] c = minepiece.noah.client.chest.FruitChestScreen.closeButtonCenter(w, h);
					pos.set(new double[] {c[0] * scale, c[1] * scale});
				});
				ctx.getInput().setCursorPos(pos.get()[0], pos.get()[1]);
				ctx.waitTicks(4);
				ctx.takeScreenshot("fc_" + r + "_resultat");
				ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
				ctx.waitTicks(10);
				ctx.runOnClient(mc -> System.out.println("[FruitChestClose] tour " + r + " apres clic sur FERMER : ecran = "
						+ (mc.gui.screen() == null ? "ferme OK" : mc.gui.screen().getClass().getSimpleName() + " ECHEC")));
				ctx.takeScreenshot("fc_" + r + "_apres_clic");
				ctx.setScreen(() -> null);
				ctx.waitTicks(20);
			}
			// révélation de chaque rareté (écran ouvert directement, même rendu)
			java.util.List<Integer> w = new java.util.ArrayList<>();
			for (int x : minepiece.noah.chest.FruitChestConfig.weights()) {
				w.add(x);
			}
			for (minepiece.noah.data.DevilFruit f : new minepiece.noah.data.DevilFruit[] {minepiece.noah.data.DevilFruit.SUKE_SUKE_NO_MI,
					minepiece.noah.data.DevilFruit.GURA_GURA_NO_MI, minepiece.noah.data.DevilFruit.MOCHI_MOCHI_NO_MI, minepiece.noah.data.DevilFruit.YAMI_YAMI_NO_MI}) {
				ctx.setScreen(() -> new minepiece.noah.client.chest.FruitChestScreen(f.ordinal(), 99L, w));
				ctx.waitTicks(146);
				ctx.takeScreenshot("fc_eclair_" + ModItems.tierOf(f).toLowerCase());
				ctx.waitTicks(40);
				ctx.takeScreenshot("fc_rarete_" + ModItems.tierOf(f).toLowerCase());
			}
			ctx.setScreen(() -> null);
		}
	}
}
