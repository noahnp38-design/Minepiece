package minepiece.noah.test;

import minepiece.noah.item.ModItems;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/**
 * Textures des fruits Moku Moku no Mi et Mochi Mochi no Mi (tools/MakeFruitIcon.java) : dans l'inventaire (avec les
 * autres fruits à côté pour comparer) et tenus en main.
 *   captures : build/run/clientGameTest/screenshots, préfixe fi_
 */
public class FruitIconTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.getInput().resizeWindow(1600, 900);
			server.runCommand("time set noon");
			server.runOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().get(0);
				p.getInventory().setItem(0, new ItemStack(ModItems.MOKU_MOKU_NO_MI));
				p.getInventory().setItem(1, new ItemStack(ModItems.MOCHI_MOCHI_NO_MI));
				p.getInventory().setItem(2, new ItemStack(ModItems.MORGAN_SPAWN_EGG));
				p.getInventory().setItem(3, new ItemStack(ModItems.BUGGY_SPAWN_EGG));
				p.getInventory().setItem(4, new ItemStack(ModItems.MARINE_SPAWN_EGG));
				p.getInventory().setItem(5, new ItemStack(ModItems.MARINE_GUNNER_SPAWN_EGG));
				p.getInventory().setItem(6, new ItemStack(ModItems.ROGER_SPAWN_EGG));
				p.getInventory().setItem(7, new ItemStack(ModItems.WHITEBEARD_SPAWN_EGG));
				p.getInventory().setItem(8, new ItemStack(ModItems.BOMU_BOMU_NO_MI));
				p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.MOKU_MOKU_NO_MI));
			});
			ctx.waitTicks(10);
			ctx.takeScreenshot("fi_main_moku");
			ctx.runOnClient(c -> c.player.getInventory().setSelectedSlot(1));
			ctx.waitTicks(10);
			ctx.takeScreenshot("fi_main_mochi");
			ctx.runOnClient(c -> c.player.getInventory().setSelectedSlot(5));
			ctx.waitTicks(10);
			ctx.takeScreenshot("fi_main_gunner");
			ctx.runOnClient(c -> c.player.getInventory().setSelectedSlot(6));
			ctx.waitTicks(10);
			ctx.takeScreenshot("fi_main_roger");
			ctx.runOnClient(c -> c.player.getInventory().setSelectedSlot(3));
			ctx.waitTicks(10);
			ctx.takeScreenshot("fi_main_buggy");
			ctx.runOnClient(c -> c.player.getInventory().setSelectedSlot(7));
			ctx.waitTicks(10);
			ctx.takeScreenshot("fi_main_barbe");
			ctx.runOnClient(c -> c.player.getInventory().setSelectedSlot(8));
			ctx.waitTicks(10);
			ctx.takeScreenshot("fi_main_bomu");
			ctx.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
			ctx.waitTicks(10);
			ctx.takeScreenshot("fi_inventaire");
			ctx.setScreen(() -> null);
			// barre des techniques du Moku Moku no Mi (logos tools/CutMokuLogos.java)
			server.runOnServer(s -> s.getPlayerList().getPlayers().get(0).setAttached(minepiece.noah.data.ModAttachments.FRUIT, minepiece.noah.data.DevilFruit.MOKU_MOKU_NO_MI));
			ctx.waitTicks(20);
			ctx.takeScreenshot("fi_hud_moku");
			server.runOnServer(s -> s.getPlayerList().getPlayers().get(0).setAttached(minepiece.noah.data.ModAttachments.FRUIT, minepiece.noah.data.DevilFruit.HIE_HIE_NO_MI));
			ctx.waitTicks(20);
			ctx.takeScreenshot("fi_hud_hie");
			server.runOnServer(s -> s.getPlayerList().getPlayers().get(0).setAttached(minepiece.noah.data.ModAttachments.FRUIT, minepiece.noah.data.DevilFruit.SUKE_SUKE_NO_MI));
			ctx.waitTicks(20);
			ctx.takeScreenshot("fi_hud_suke");
			server.runOnServer(s -> s.getPlayerList().getPlayers().get(0).setAttached(minepiece.noah.data.ModAttachments.FRUIT, minepiece.noah.data.DevilFruit.BOMU_BOMU_NO_MI));
			ctx.waitTicks(20);
			ctx.takeScreenshot("fi_hud_bomu");
			server.runOnServer(s -> s.getPlayerList().getPlayers().get(0).setAttached(minepiece.noah.data.ModAttachments.FRUIT, minepiece.noah.data.DevilFruit.USHI_USHI_NO_MI));
			ctx.waitTicks(20);
			ctx.takeScreenshot("fi_hud_ushi");
			server.runOnServer(s -> s.getPlayerList().getPlayers().get(0).setAttached(minepiece.noah.data.ModAttachments.FRUIT, minepiece.noah.data.DevilFruit.GURA_GURA_NO_MI));
			ctx.waitTicks(20);
			ctx.takeScreenshot("fi_hud_gura");
			server.runOnServer(s -> { var pl = s.getPlayerList().getPlayers().get(0); pl.setAttached(minepiece.noah.data.ModAttachments.FRUIT, minepiece.noah.data.DevilFruit.YAMI_YAMI_NO_MI); pl.getInventory().setItem(8, new ItemStack(ModItems.YAMI_YAMI_NO_MI)); });
			ctx.waitTicks(20);
			ctx.takeScreenshot("fi_hud_yami");
			server.runOnServer(s -> s.getPlayerList().getPlayers().get(0).setAttached(minepiece.noah.data.ModAttachments.FRUIT, minepiece.noah.data.DevilFruit.SORU_SORU_NO_MI));
			ctx.waitTicks(20);
			ctx.takeScreenshot("fi_hud_soru");
			server.runOnServer(s -> s.getPlayerList().getPlayers().get(0).setAttached(minepiece.noah.data.ModAttachments.FRUIT, minepiece.noah.data.DevilFruit.SUPA_SUPA_NO_MI));
			ctx.waitTicks(20);
			ctx.takeScreenshot("fi_hud_supa");
			server.runOnServer(s -> s.getPlayerList().getPlayers().get(0).setAttached(minepiece.noah.data.ModAttachments.FRUIT, minepiece.noah.data.DevilFruit.ISHI_ISHI_NO_MI));
			ctx.waitTicks(20);
			ctx.takeScreenshot("fi_hud_ishi");
			server.runOnServer(s -> s.getPlayerList().getPlayers().get(0).setAttached(minepiece.noah.data.ModAttachments.FRUIT, minepiece.noah.data.DevilFruit.ZUSHI_ZUSHI_NO_MI));
			ctx.waitTicks(20);
			ctx.takeScreenshot("fi_hud_zushi");
		}
	}
}
