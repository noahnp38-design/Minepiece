package minepiece.noah.test;

import java.util.ArrayList;
import java.util.List;

import minepiece.noah.chest.FruitChestConfig;
import minepiece.noah.client.chest.FruitChestScreen;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.item.ModItems;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Raretés des fruits (Commun gris, Rare bleu, Épique violet, Légendaire doré, Mythique rouge) : noms colorés dans
 * l'inventaire et Coffre à Fruits gagné sur chaque rareté. Affiche aussi les chances par défaut dans la console.
 *   captures : build/run/clientGameTest/screenshots, préfixe rar_
 */
public class FruitRarityTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext ctx) {
		int[] w = FruitChestConfig.weights();
		long total = 0;
		for (int x : w) {
			total += x;
		}
		for (DevilFruit f : DevilFruit.values()) {
			System.out.printf("[Rarete] %-24s %-9s poids %3d  %.2f %%%n", f.name(), ModItems.tierOf(f), w[f.ordinal()], 100.0 * w[f.ordinal()] / total);
		}
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.getInput().resizeWindow(1600, 900);
			server.runOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().get(0);
				DevilFruit[] all = DevilFruit.values();
				for (int i = 0; i < all.length && i < 36; i++) {
					p.getInventory().setItem(i, new ItemStack(ModItems.of(all[i])));
				}
			});
			ctx.waitTicks(10);
			ctx.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
			ctx.waitTicks(10);
			ctx.takeScreenshot("rar_inventaire");
			List<Integer> weights = new ArrayList<>();
			for (int x : w) {
				weights.add(x);
			}
			DevilFruit[] gagnants = {DevilFruit.SUKE_SUKE_NO_MI, DevilFruit.SUPA_SUPA_NO_MI, DevilFruit.GURA_GURA_NO_MI,
					DevilFruit.MOCHI_MOCHI_NO_MI, DevilFruit.YAMI_YAMI_NO_MI};
			for (DevilFruit g : gagnants) {
				ctx.setScreen(() -> new FruitChestScreen(g.ordinal(), 1234L, weights));
				ctx.waitTicks(40);
				ctx.takeScreenshot("rar_coffre_roule_" + ModItems.tierOf(g).toLowerCase());
				ctx.waitTicks(150);
				ctx.takeScreenshot("rar_coffre_" + ModItems.tierOf(g).toLowerCase());
			}
			ctx.setScreen(() -> null);
		}
	}
}
