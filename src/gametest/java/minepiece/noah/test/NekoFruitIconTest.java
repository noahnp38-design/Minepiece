package minepiece.noah.test;

import minepiece.noah.item.ModItems;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/**
 * Icône du Neko Neko no Mi, modèle Léopard (dessin du joueur, tools/fruits/neko_neko_source.png -> tools/MakeFruitIcon.java) :
 * dans la barre (à côté d'autres fruits pour comparer), tenue en main en 1re et 3e personne, et dans l'inventaire.
 *   captures : build/run/clientGameTest/screenshots, préfixe ni_
 */
public class NekoFruitIconTest implements FabricClientGameTest {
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
				p.getInventory().setItem(0, new ItemStack(ModItems.NEKO_NEKO_NO_MI));
				p.getInventory().setItem(1, new ItemStack(ModItems.GOMU_GOMU_NO_MI));
				p.getInventory().setItem(2, new ItemStack(ModItems.MOCHI_MOCHI_NO_MI));
				p.getInventory().setItem(3, new ItemStack(ModItems.BUKI_BUKI_NO_MI));
				p.getInventory().setItem(4, new ItemStack(ModItems.DOKU_DOKU_NO_MI));
				p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.NEKO_NEKO_NO_MI));
			});
			ctx.runOnClient(c -> c.player.getInventory().setSelectedSlot(0));
			ctx.waitTicks(20);
			ctx.takeScreenshot("ni_main_1re_personne");
			ctx.runOnClient(c -> {
				c.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
				c.player.setYRot(0);
				c.player.setXRot(10);
			});
			ctx.waitTicks(20);
			ctx.takeScreenshot("ni_main_3e_personne");
			ctx.runOnClient(c -> c.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
			ctx.waitTicks(10);
			ctx.takeScreenshot("ni_inventaire");
			ctx.setScreen(() -> null);
		}
	}
}
