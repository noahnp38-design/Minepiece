package minepiece.noah.test;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;

/**
 * Goro Goro no Mi : Sango (touche W, maintenue) en vrai dans le jeu avec la VRAIE touche : pendant la charge la main puis
 * le bras deviennent foudre ; au palier du dragon, tout le corps devient foudre ; puis éclair (relâché tôt) et dragon.
 * Vue extérieure (face, profil) et 1re personne. Captures : build/run/clientGameTest/screenshots (préfixe sf_).
 */
public class SangoFoudreTest implements FabricClientGameTest {
	private static double cx, cy, cz;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			ctx.setScreen(() -> null);
			ctx.getInput().resizeWindow(1600, 900);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule show_advancement_messages false");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.setAttached(ModAttachments.FRUIT, DevilFruit.GORO_GORO_NO_MI);
				ServerLevel level = (ServerLevel) p.level();
				cx = p.getBlockX() + 320.5;
				cy = 150;
				cz = p.getBlockZ() + 0.5;
				buildScene(level);
				p.teleportTo(level, cx, cy, cz, java.util.Set.of(), 0.0F, 0.0F, true);
				FruitAbilities.resetCooldowns(p);
			});
			server.runCommand("gamemode survival @a");
			server.runCommand("summon minecraft:husk " + cx + " " + cy + " " + (cz + 22)
					+ " {PersistenceRequired:1b,Silent:1b,NoAI:1b,Health:300f,attributes:[{id:\"minecraft:max_health\",base:300}]}");
			ctx.waitTicks(40);
			ctx.setScreen(() -> null);
			ctx.runOnClient(mc -> {
				mc.options.fov().set(70);
				mc.options.fovEffectScale().set(0.0);
				if (mc.gui.hud.isHidden()) {
					mc.gui.hud.toggle();
				}
			});

			// ---- 1 : charge complète, vue de face (3/4) : main, bras, puis tout le corps ; dragon
			camera(ctx, cx - 2.6, cy + 1.7, cz + 3.2, cx - 0.2, cy + 1.15, cz + 0.3);
			ctx.waitTicks(5);
			ctx.takeScreenshot("sf_0_avant");
			ctx.getInput().holdKey(InputConstants.KEY_Z);
			ctx.waitTicks(4);
			ctx.takeScreenshot("sf_1_main_devient_foudre");
			ctx.waitTicks(9);
			ctx.takeScreenshot("sf_2_bras_foudre");
			ctx.waitTicks(33);
			ctx.takeScreenshot("sf_3_corps_gagne");
			ctx.waitTicks(14);
			ctx.takeScreenshot("sf_4_corps_foudre");
			ctx.getInput().releaseKey(InputConstants.KEY_Z);
			ctx.waitTicks(5);
			ctx.takeScreenshot("sf_5_dragon_lance");
			ctx.waitTicks(90);
			ctx.takeScreenshot("sf_6_retour_normal");

			// ---- 2 : vue de profil, charge complète (corps entier) puis éclair relâché tôt
			server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
			camera(ctx, cx - 3.7, cy + 1.4, cz + 0.7, cx, cy + 1.15, cz + 0.7);
			ctx.waitTicks(5);
			ctx.getInput().holdKey(InputConstants.KEY_Z);
			ctx.waitTicks(14);
			ctx.takeScreenshot("sf_7_profil_bras");
			ctx.getInput().releaseKey(InputConstants.KEY_Z);
			ctx.waitTicks(4);
			ctx.takeScreenshot("sf_8_profil_eclair");
			ctx.waitTicks(40);
			server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
			ctx.getInput().holdKey(InputConstants.KEY_Z);
			ctx.waitTicks(62);
			ctx.takeScreenshot("sf_9_profil_corps");
			ctx.getInput().releaseKey(InputConstants.KEY_Z);
			ctx.waitTicks(90);

			// ---- 3 : 1re personne
			server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
			TestCamera.active = false;
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.waitTicks(5);
			ctx.takeScreenshot("sf_fp_0_avant");
			ctx.getInput().holdKey(InputConstants.KEY_Z);
			ctx.waitTicks(4);
			ctx.takeScreenshot("sf_fp_1_main");
			ctx.waitTicks(10);
			ctx.takeScreenshot("sf_fp_2_bras");
			ctx.waitTicks(40);
			ctx.takeScreenshot("sf_fp_3_dragon");
			ctx.getInput().releaseKey(InputConstants.KEY_Z);
			ctx.waitTicks(4);
			ctx.takeScreenshot("sf_fp_4_lance");
			ctx.waitTicks(90);
			ctx.takeScreenshot("sf_fp_5_normal");
		}
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void camera(ClientGameTestContext ctx, double x, double y, double z, double tx, double ty, double tz) {
		TestCamera.lookAt(x, y, z, tx, ty, tz);
		ctx.runOnClient(mc -> {
			mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			mc.gui.toastManager().clear();
		});
		ctx.waitTicks(2);
	}

	private static void buildScene(ServerLevel level) {
		int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -20; dx <= 20; dx++) {
			for (int dz = -12; dz <= 36; dz++) {
				level.setBlock(m.set(px + dx, py - 1, pz + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
				for (int y = 2; y <= 4; y++) {
					level.setBlock(m.set(px + dx, py - y, pz + dz), Blocks.DIRT.defaultBlockState(), 2);
				}
			}
		}
	}
}
