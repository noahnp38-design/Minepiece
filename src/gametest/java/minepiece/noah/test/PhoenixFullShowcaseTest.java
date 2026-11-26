package minepiece.noah.test;

import minepiece.noah.ability.phoenix.PhoenixAbilities;
import minepiece.noah.client.phoenix.PhoenixFlightClient;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Vitrine du PHÉNIX COMPLET en jeu (captures 1600 x 900, rendu réel du mod) : au sol (face, profil, dos, trois quarts),
 * en vol stationnaire, en vol, lancé, plané, de nuit, et deux séquences d'images (vol stationnaire de face, vol vu de dos)
 * pour fabriquer des GIF animés des flammes.
 *   ./gradlew runClientGameTest   (entrypoint minepiece.noah.test.PhoenixFullShowcaseTest dans src/gametest/resources/fabric.mod.json)
 *   captures : build/run/clientGameTest/screenshots, préfixe vitrine_
 */
public class PhoenixFullShowcaseTest implements FabricClientGameTest {
	private static final int OFFSET = 1400, W = 1600, H = 900;
	private static double cx, cy, cz;
	private static float bodyYaw;
	private static boolean pendingBody;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule doDaylightCycle false");
			server.runCommand("gamerule doMobSpawning false");
			server.runCommand("gamemode survival @a");
			server.runCommand("effect give @a resistance infinite 4 true");
			server.runCommand("effect give @a saturation infinite 1 true");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				int x = p.getBlockX() + OFFSET, z = p.getBlockZ();
				for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) level.getChunk((x >> 4) + dx, (z >> 4) + dz);
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				for (int dx = -16; dx <= 16; dx++)
					for (int dz = -16; dz <= 16; dz++) {
						for (int dy = 0; dy < 24; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), 2);
						for (int dy = -3; dy < 0; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
					}
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				p.setAttached(ModAttachments.FRUIT, DevilFruit.TORI_TORI_NO_MI_PHOENIX);
				p.setAttached(ModAttachments.LEVEL, new minepiece.noah.data.PlayerLevel(20, 0));
			});
			back(server);
			look(server, 180.0F, 10.0F);
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> mc.options.fov().set(70));
			ctx.getInput().resizeWindow(W, H);
			ctx.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_F1);   // masque l'interface (F1)
			ctx.waitTicks(5);

			// humain -> hybride -> phénix complet
			camera(ctx, CameraType.THIRD_PERSON_FRONT);
			server.runOnServer(s -> PhoenixAbilities.requestForm(player(s), false));
			ctx.waitTicks(60);
			server.runOnServer(s -> PhoenixAbilities.requestForm(player(s), false));
			ctx.waitTicks(30);
			shot(ctx, "vitrine_transformation_cocon");
			ctx.waitTicks(15);
			shot(ctx, "vitrine_transformation_explosion");
			ctx.waitTicks(50);

			// ---- au sol
			look(server, 200.0F, 12.0F);
			ctx.waitTicks(6);
			shot(ctx, "vitrine_sol_trois_quarts_face");
			look(server, 180.0F, 6.0F);
			ctx.waitTicks(4);
			shot(ctx, "vitrine_sol_face");
			look(server, 270.0F, 6.0F);
			ctx.waitTicks(4);
			shot(ctx, "vitrine_sol_profil");
			look(server, 20.0F, 18.0F);
			camera(ctx, CameraType.THIRD_PERSON_BACK);
			ctx.waitTicks(4);
			shot(ctx, "vitrine_sol_dos");

			// ---- vol stationnaire : ailes déployées qui battent
			ctx.runOnClient(mc -> PhoenixFlightClient.testTakeoff = true);
			ctx.waitTicks(45);
			camera(ctx, CameraType.THIRD_PERSON_FRONT);
			look(server, 180.0F, 4.0F);
			ctx.waitTicks(6);
			shot(ctx, "vitrine_vol_stationnaire_face");
			look(server, 215.0F, 10.0F);
			ctx.waitTicks(4);
			shot(ctx, "vitrine_vol_stationnaire_trois_quarts");
			look(server, 270.0F, 4.0F);
			ctx.waitTicks(4);
			shot(ctx, "vitrine_vol_stationnaire_profil");
			// séquence (GIF) : vol stationnaire de trois quarts face, 30 images toutes les 2 ticks
			look(server, 200.0F, 8.0F);
			ctx.waitTicks(4);
			for (int i = 0; i < 30; i++) {
				frame(ctx, "vitrine_gif_stationnaire_" + (i < 10 ? "0" : "") + i);
				ctx.waitTicks(2);
			}

			// ---- vol vers l'avant, vu de dos
			camera(ctx, CameraType.THIRD_PERSON_BACK);
			look(server, 0.0F, 8.0F);
			ctx.runOnClient(mc -> mc.options.keyUp.setDown(true));
			ctx.waitTicks(30);
			shot(ctx, "vitrine_vol_dos");
			for (int i = 0; i < 24; i++) {
				frame(ctx, "vitrine_gif_vol_" + (i < 10 ? "0" : "") + i);
				ctx.waitTicks(2);
			}
			ctx.runOnClient(mc -> mc.options.keySprint.setDown(true));
			ctx.waitTicks(25);
			shot(ctx, "vitrine_vol_rapide_dos");
			ctx.runOnClient(mc -> {
				mc.options.keySprint.setDown(false);
				PhoenixFlightClient.testGlide = true;
			});
			ctx.waitTicks(20);
			shot(ctx, "vitrine_plane_dos");
			camera(ctx, CameraType.THIRD_PERSON_FRONT);
			ctx.waitTicks(4);
			shot(ctx, "vitrine_plane_face");
			ctx.runOnClient(mc -> {
				PhoenixFlightClient.testGlide = false;
				mc.options.keyUp.setDown(false);
			});
			ctx.waitTicks(30);

			// ---- de nuit
			server.runCommand("time set midnight");
			look(server, 200.0F, 8.0F);
			ctx.waitTicks(20);
			shot(ctx, "vitrine_nuit_trois_quarts");
			camera(ctx, CameraType.THIRD_PERSON_BACK);
			look(server, 10.0F, 14.0F);
			ctx.waitTicks(6);
			shot(ctx, "vitrine_nuit_dos");
			server.runCommand("time set noon");

		}
	}

	private static ServerPlayer player(net.minecraft.server.MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void back(TestServerContext server) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), p.getYRot(), p.getXRot(), true);
		});
	}

	private static void look(TestServerContext server, float yaw, float pitch) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), p.getX(), p.getY(), p.getZ(), java.util.Set.of(), yaw, pitch, true);
		});
		bodyYaw = yaw;
		pendingBody = true;
	}

	private static void alignBody(ClientGameTestContext ctx) {
		if (pendingBody) {
			float y = bodyYaw;
			ctx.runOnClient(mc -> {
				if (mc.player != null) {
					mc.player.setYBodyRot(y);
					mc.player.yBodyRotO = y;
					mc.player.setYHeadRot(y);
					mc.player.yHeadRotO = y;
				}
			});
			ctx.waitTicks(1);
			pendingBody = false;
		}
	}

	private static void shot(ClientGameTestContext ctx, String name) {
		alignBody(ctx);
		ctx.takeScreenshot(TestScreenshotOptions.of(name));
	}

	/** Image d'une séquence animée (plus petite). */
	private static void frame(ClientGameTestContext ctx, String name) {
		alignBody(ctx);
		ctx.takeScreenshot(TestScreenshotOptions.of(name).withSize(960, 540));
	}

	private static void camera(ClientGameTestContext ctx, CameraType type) {
		ctx.runOnClient(mc -> mc.options.setCameraType(type));
	}
}
