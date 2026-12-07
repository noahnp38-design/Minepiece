package minepiece.noah.test;

import java.util.concurrent.atomic.AtomicReference;

import minepiece.noah.block.ModBlocks;
import minepiece.noah.item.ModItems;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;

/**
 * Modèle de la forge à sabre (tools/blender/make_forge_block.py), en vrai dans le jeu : bloc posé (vu de trois quarts, de
 * face, de dos, de près ; deux orientations côte à côte), tenu en main (3e et 1re personne), dans l'inventaire.
 *   captures : build/run/clientGameTest/screenshots, préfixe fb_
 */
public class ForgeBlockTest implements FabricClientGameTest {
	private static BlockPos base;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		ctx.runOnClient(mc -> {
			mc.options.languageCode = "fr_fr";
			mc.getLanguageManager().setSelected("fr_fr");
			mc.reloadResourcePacks();
		});
		ctx.waitTicks(40);
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule doDaylightCycle false");
			ctx.getInput().resizeWindow(1600, 900);
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				base = new BlockPos(p.getBlockX(), 160, p.getBlockZ());
				for (int dx = -8; dx <= 8; dx++) for (int dz = -8; dz <= 8; dz++) {
					level.setBlock(base.offset(dx, -1, dz), (dx + dz) % 2 == 0 ? Blocks.STONE_BRICKS.defaultBlockState()
							: Blocks.POLISHED_ANDESITE.defaultBlockState(), 3);
					for (int dy = 0; dy <= 4; dy++) level.setBlock(base.offset(dx, dy, dz), Blocks.AIR.defaultBlockState(), 3);
				}
				// forge principale (table le long de x) et une seconde tournée d'un quart de tour à côté
				level.setBlock(base, ModBlocks.FORGE_DE_SABRE.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH), 3);
				level.setBlock(base.offset(3, 0, 0), ModBlocks.FORGE_DE_SABRE.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.EAST), 3);
				p.getInventory().clearContent();
				p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			});
			ctx.waitTicks(20);
			ctx.getInput().pressKey(o -> o.keyToggleGui);   // F1 : interface masquée
			ctx.runOnClient(mc -> mc.options.fov().set(50));
			view(ctx, server, "fb_trois_quarts", 2.2, 1.6, -2.4);
			view(ctx, server, "fb_face", 0.0, 1.2, -3.0);
			view(ctx, server, "fb_dos", -1.6, 1.6, 2.6);
			view(ctx, server, "fb_dessus", 0.6, 2.6, -1.5);
			view(ctx, server, "fb_de_pres", 1.2, 1.4, -1.4);
			view(ctx, server, "fb_deux_orientations", 1.5, 2.2, -4.8);
			ctx.getInput().pressKey(o -> o.keyToggleGui);

			// en main
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.teleportTo((ServerLevel) p.level(), base.getX() + 0.5, base.getY(), base.getZ() - 4.5, java.util.Set.of(), 180.0F, 5.0F, true);
				p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.FORGE_DE_SABRE));
			});
			ctx.runOnClient(mc -> mc.options.fov().set(70));
			ctx.waitTicks(10);
			ctx.takeScreenshot("fb_main_1re_personne");
			ctx.getInput().pressKey(o -> o.keyToggleGui);
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			ctx.runOnClient(mc -> mc.options.fov().set(30));
			ctx.waitTicks(10);
			ctx.takeScreenshot("fb_main_3e_personne");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.getInput().pressKey(o -> o.keyToggleGui);
			ctx.runOnClient(mc -> mc.options.fov().set(70));

			// inventaire
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.getInventory().setItem(9, new ItemStack(ModItems.FORGE_DE_SABRE));
				p.getInventory().setItem(10, new ItemStack(Blocks.ANVIL));
			});
			ctx.waitTicks(5);
			ctx.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
			ctx.waitTicks(10);
			invHover(ctx, 0, 0);
			ctx.waitTicks(5);
			ctx.takeScreenshot("fb_inventaire");
			ctx.setScreen(() -> null);
		}
	}

	/** Joueur placé en (dx, dy, dz) du centre de la forge, regard sur le centre de la table. */
	private static void view(ClientGameTestContext ctx, TestServerContext server, String name, double dx, double dy, double dz) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			double tx = base.getX() + 0.5, ty = base.getY() + 0.6, tz = base.getZ() + 0.5;
			double ex = tx + dx, ey = ty + dy, ez = tz + dz;
			double vx = tx - ex, vy = ty - ey, vz = tz - ez;
			float yaw = (float) Math.toDegrees(Math.atan2(-vx, vz));
			float pitch = (float) Math.toDegrees(-Math.atan2(vy, Math.hypot(vx, vz)));
			p.teleportTo((ServerLevel) p.level(), ex, ey - p.getEyeHeight(), ez, java.util.Set.of(), yaw, pitch, true);
		});
		ctx.waitTicks(12);
		ctx.takeScreenshot(name);
	}

	private static ServerPlayer player(net.minecraft.server.MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void invHover(ClientGameTestContext ctx, int col, int row) {
		AtomicReference<double[]> pos = new AtomicReference<>();
		ctx.runOnClient(mc -> {
			double scale = mc.getWindow().getGuiScale();
			int left = (mc.getWindow().getGuiScaledWidth() - 176) / 2, top = (mc.getWindow().getGuiScaledHeight() - 166) / 2;
			int y = row < 0 ? 142 : 84 + row * 18;
			pos.set(new double[] {(left + 8 + col * 18 + 8) * scale, (top + y + 8) * scale});
		});
		ctx.getInput().setCursorPos(pos.get()[0], pos.get()[1]);
	}
}
