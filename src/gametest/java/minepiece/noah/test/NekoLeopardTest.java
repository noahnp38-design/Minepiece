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
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Neko Neko no Mi, modèle Léopard : la forme LÉOPARD (modèle Blockbench animé) en jeu, avec la vraie touche B (humain ->
 * hybride -> léopard -> humain). Passage hybride -> léopard image par image, vues, regard, pas (accroupi), trot, galop
 * (poussière), virage, saut et atterrissage, coup de patte, nuit, retour à l'humain.
 *   ./gradlew runClientGameTest   (entrypoint minepiece.noah.test.NekoLeopardTest dans src/gametest/resources/fabric.mod.json)
 *   captures : build/run/clientGameTest/screenshots, préfixe leo_
 */
public class NekoLeopardTest implements FabricClientGameTest {
	private static final int OFFSET = 2600, W = 1600, H = 900;
	private static double cx, cy, cz;
	private static TestServerContext server;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule doDaylightCycle false");
			server.runCommand("gamerule doMobSpawning false");
			server.runCommand("gamemode survival @a");
			server.runCommand("effect give @a saturation infinite 1 true");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				int x = p.getBlockX() + OFFSET, z = p.getBlockZ();
				for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 4; dz++) level.getChunk((x >> 4) + dx, (z >> 4) + dz);
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				for (int dx = -30; dx <= 30; dx++)
					for (int dz = -20; dz <= 60; dz++) {
						for (int dy = 0; dy < 12; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), 2);
						for (int dy = -3; dy < 0; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
					}
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				p.setAttached(ModAttachments.FRUIT, DevilFruit.NEKO_NEKO_NO_MI);
			});
			place(0.0F, 0.0F);
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> mc.options.fov().set(70));
			ctx.getInput().resizeWindow(W, H);
			ctx.getInput().pressKey(InputConstants.KEY_F1);   // masque l'interface (F1)
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			ctx.waitTicks(5);

			// ---------------------------------------------------------------- humain -> hybride -> léopard (touche B deux fois)
			TestCamera.lookAt(cx + 4.2, cy + 2.4, cz + 6.5, cx, cy + 1.2, cz - 0.3);
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(45);
			shot(ctx, "leo_00_hybride");
			ctx.getInput().pressKey(InputConstants.KEY_B);
			int[] at = {3, 5, 5, 3, 1, 2, 3, 4, 6};   // ticks depuis le début : 3, 8, 13, 16, 17, 19, 22, 26, 32
			for (int i = 0; i < at.length; i++) {
				ctx.waitTicks(at[i]);
				shot(ctx, "leo_01_transfo_" + (i + 1));
			}
			ctx.waitTicks(20);
			shot(ctx, "leo_02_trois_quarts");

			// ---------------------------------------------------------------- vues fixes
			TestCamera.lookAt(cx + 0.4, cy + 1.6, cz + 6.0, cx, cy + 1.0, cz);
			ctx.waitTicks(4);
			shot(ctx, "leo_03_face");
			TestCamera.lookAt(cx + 7.5, cy + 1.4, cz + 0.6, cx, cy + 0.9, cz + 0.6);
			ctx.waitTicks(4);
			shot(ctx, "leo_04_profil");
			TestCamera.lookAt(cx - 2.5, cy + 2.2, cz - 7.5, cx, cy + 0.9, cz);
			ctx.waitTicks(4);
			shot(ctx, "leo_05_dos");
			TestCamera.lookAt(cx + 1.0, cy + 1.8, cz + 4.2, cx, cy + 1.45, cz + 1.9);
			ctx.waitTicks(4);
			shot(ctx, "leo_06_visage");
			TestCamera.lookAt(cx + 3.0, cy + 6.5, cz + 3.0, cx, cy + 0.5, cz + 0.6);
			ctx.waitTicks(4);
			shot(ctx, "leo_07_dessus");
			// regard : la tête suit le regard du joueur (à droite et vers le bas)
			ctx.runOnClient(mc -> {
				mc.player.setYRot(40.0F);
				mc.player.setYHeadRot(40.0F);
				mc.player.setXRot(25.0F);
			});
			TestCamera.lookAt(cx + 0.6, cy + 1.8, cz + 6.0, cx, cy + 1.1, cz + 1.0);
			ctx.waitTicks(3);
			shot(ctx, "leo_08_regard");
			place(0.0F, 0.0F);
			ctx.waitTicks(10);

			// ---------------------------------------------------------------- pas (accroupi), trot, galop
			moving(ctx, 0, "leo_09_pas");
			moving(ctx, 1, "leo_10_trot");
			moving(ctx, 2, "leo_11_galop");
			// virage en galopant : le dos se courbe, la queue traîne
			place(0.0F, 0.0F);
			ctx.waitTicks(5);
			ctx.getInput().holdKey(InputConstants.KEY_LCONTROL);
			ctx.getInput().holdKey(InputConstants.KEY_W);
			ctx.waitTicks(14);
			for (int i = 0; i < 6; i++) {
				ctx.runOnClient(mc -> mc.player.setYRot(mc.player.getYRot() + 9.0F));
				ctx.waitTick();
			}
			Vec3 pt = ctx.computeOnClient(mc -> mc.player.position());
			TestCamera.lookAt(pt.x + 2.0, pt.y + 5.0, pt.z - 5.5, pt.x, pt.y + 0.8, pt.z);
			ctx.waitTick();
			shot(ctx, "leo_12_virage");
			ctx.getInput().releaseKey(InputConstants.KEY_W);
			ctx.getInput().releaseKey(InputConstants.KEY_LCONTROL);
			ctx.waitTicks(25);

			// ---------------------------------------------------------------- saut et atterrissage
			place(0.0F, 0.0F);
			ctx.waitTicks(25);
			face(ctx);
			TestCamera.lookAt(cx + 7.5, cy + 2.0, cz + 0.8, cx, cy + 1.4, cz + 0.6);
			ctx.getInput().holdKey(InputConstants.KEY_SPACE);
			ctx.waitTicks(2);
			ctx.getInput().releaseKey(InputConstants.KEY_SPACE);
			int[] jumpAt = {1, 3, 3, 3, 3, 2, 2, 3};
			for (int i = 0; i < jumpAt.length; i++) {
				ctx.waitTicks(jumpAt[i]);
				shot(ctx, "leo_13_saut_" + (i + 1));
			}
			ctx.waitTicks(20);

			// ---------------------------------------------------------------- coup de patte (avant droite, vue du côté droit, une image par tick)
			face(ctx);
			TestCamera.lookAt(cx - 5.5, cy + 1.7, cz + 2.4, cx, cy + 1.1, cz + 0.9);
			ctx.waitTicks(2);
			ctx.runOnClient(mc -> mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false));
			for (int i = 1; i <= 4; i++) {
				ctx.waitTicks(1);
				shot(ctx, "leo_14_patte_" + i);
			}
			ctx.waitTicks(20);

			// ---------------------------------------------------------------- éclairage du monde (nuit)
			server.runCommand("time set midnight");
			ctx.waitTicks(20);
			TestCamera.lookAt(cx + 4.2, cy + 2.4, cz + 6.5, cx, cy + 0.9, cz);
			ctx.waitTicks(3);
			shot(ctx, "leo_15_nuit");
			server.runCommand("time set noon");
			ctx.waitTicks(20);

			// ---------------------------------------------------------------- retour à l'humain (touche B)
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(4);
			shot(ctx, "leo_16_retour_1");
			ctx.waitTicks(6);
			shot(ctx, "leo_16_retour_2");
			ctx.waitTicks(6);
			shot(ctx, "leo_16_retour_3");
			ctx.waitTicks(20);
			shot(ctx, "leo_17_humain");
			TestCamera.active = false;
		}
	}

	/** 0 = pas (accroupi), 1 = trot (vitesse normale), 2 = galop (sprint) ; la caméra suit de côté, 4 captures à 2 ticks d'écart. */
	private static void moving(ClientGameTestContext ctx, int gait, String name) {
		place(0.0F, 0.0F);
		ctx.waitTicks(10);
		if (gait == 0) ctx.getInput().holdKey(InputConstants.KEY_LSHIFT);
		if (gait == 2) ctx.getInput().holdKey(InputConstants.KEY_LCONTROL);
		ctx.getInput().holdKey(InputConstants.KEY_W);
		ctx.waitTicks(16);
		for (int i = 1; i <= 4; i++) {
			Vec3 at = ctx.computeOnClient(mc -> mc.player.position());
			TestCamera.lookAt(at.x + 7.0, at.y + 1.6, at.z + 2.5, at.x, at.y + 0.9, at.z + 0.6);
			ctx.waitTick();
			shot(ctx, name + "_" + i);
			ctx.waitTicks(gait == 0 ? 4 : 1);
		}
		ctx.getInput().releaseKey(InputConstants.KEY_W);
		if (gait == 0) ctx.getInput().releaseKey(InputConstants.KEY_LSHIFT);
		if (gait == 2) ctx.getInput().releaseKey(InputConstants.KEY_LCONTROL);
		ctx.waitTicks(15);
	}

	/** Corps et tête du joueur local tournés plein sud (le corps ne suit pas tout seul la tête à l'arrêt). */
	private static void face(ClientGameTestContext ctx) {
		ctx.runOnClient(mc -> {
			mc.player.setYRot(0.0F);
			mc.player.setXRot(0.0F);
			mc.player.setYHeadRot(0.0F);
			mc.player.setYBodyRot(0.0F);
			mc.player.yBodyRotO = 0.0F;
			mc.player.yHeadRotO = 0.0F;
			mc.player.yRotO = 0.0F;
		});
		ctx.waitTick();
	}

	private static void shot(ClientGameTestContext ctx, String name) {
		ctx.takeScreenshot(TestScreenshotOptions.of(name));
	}

	/** Le joueur au point de départ, tourné vers le sud. */
	private static void place(float yaw, float pitch) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), yaw, pitch, true);
			p.setDeltaMovement(0, 0, 0);
		});
	}

	private static ServerPlayer player(net.minecraft.server.MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
