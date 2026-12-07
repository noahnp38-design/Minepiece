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
 * Neko Neko no Mi, modèle Léopard : la forme HYBRIDE (modèle Blockbench animé) en jeu, avec la vraie touche B.
 * Transformation, vues (trois quarts, face, profil, dos, visage), regard, marche, course, virage (queue), saut et
 * atterrissage, coup de griffe, nuit (éclairage du monde), retour à l'humain.
 *   ./gradlew runClientGameTest   (entrypoint minepiece.noah.test.NekoHybridTest dans src/gametest/resources/fabric.mod.json)
 *   captures : build/run/clientGameTest/screenshots, préfixe neko_
 */
public class NekoHybridTest implements FabricClientGameTest {
	private static final int OFFSET = 2400, W = 1600, H = 900;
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
				for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) level.getChunk((x >> 4) + dx, (z >> 4) + dz);
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				for (int dx = -30; dx <= 30; dx++)
					for (int dz = -20; dz <= 40; dz++) {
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

			// ---------------------------------------------------------------- transformation (touche B)
			TestCamera.lookAt(cx + 3.2, cy + 2.4, cz + 7.0, cx, cy + 1.4, cz);
			ctx.waitTicks(4);
			shot(ctx, "neko_00_humain");
			ctx.getInput().pressKey(InputConstants.KEY_B);
			for (int i = 1; i <= 5; i++) {
				ctx.waitTicks(i == 1 ? 3 : 6);
				shot(ctx, "neko_01_transfo_" + i);
			}
			ctx.waitTicks(30);
			shot(ctx, "neko_02_hybride_trois_quarts");

			// ---------------------------------------------------------------- vues fixes
			TestCamera.lookAt(cx + 0.4, cy + 1.9, cz + 7.2, cx, cy + 1.5, cz);
			ctx.waitTicks(4);
			shot(ctx, "neko_03_face");
			TestCamera.lookAt(cx + 7.2, cy + 1.8, cz + 0.4, cx, cy + 1.5, cz);
			ctx.waitTicks(4);
			shot(ctx, "neko_04_profil");
			TestCamera.lookAt(cx - 2.0, cy + 2.2, cz - 7.0, cx, cy + 1.5, cz);
			ctx.waitTicks(4);
			shot(ctx, "neko_05_dos");
			TestCamera.lookAt(cx + 1.2, cy + 2.85, cz + 3.0, cx, cy + 2.55, cz + 0.5);
			ctx.waitTicks(4);
			shot(ctx, "neko_06_visage");
			// regard : la tête suit le regard du joueur (à droite et vers le bas)
			ctx.runOnClient(mc -> {
				mc.player.setYRot(40.0F);
				mc.player.setYHeadRot(40.0F);
				mc.player.setXRot(25.0F);
			});
			TestCamera.lookAt(cx + 0.6, cy + 2.4, cz + 6.0, cx, cy + 1.9, cz);
			ctx.waitTicks(3);
			shot(ctx, "neko_07_regard");
			place(0.0F, 0.0F);
			ctx.waitTicks(10);

			// ---------------------------------------------------------------- marche, course, virage
			moving(ctx, false, "neko_08_marche");
			moving(ctx, true, "neko_09_course");
			// virage en courant : la queue traîne vers l'extérieur, le buste s'incline
			place(0.0F, 0.0F);
			ctx.waitTicks(5);
			ctx.getInput().holdKey(InputConstants.KEY_LCONTROL);
			ctx.getInput().holdKey(InputConstants.KEY_W);
			ctx.waitTicks(14);
			for (int i = 0; i < 6; i++) {
				ctx.runOnClient(mc -> mc.player.setYRot(mc.player.getYRot() - 9.0F));
				ctx.waitTick();
			}
			Vec3 at = ctx.computeOnClient(mc -> mc.player.position());
			TestCamera.lookAt(at.x - 3.0, at.y + 4.5, at.z - 6.0, at.x, at.y + 1.2, at.z);
			ctx.waitTick();
			shot(ctx, "neko_10_virage");
			ctx.getInput().releaseKey(InputConstants.KEY_W);
			ctx.getInput().releaseKey(InputConstants.KEY_LCONTROL);
			ctx.waitTicks(20);

			// ---------------------------------------------------------------- saut et atterrissage
			place(0.0F, 0.0F);
			ctx.waitTicks(25);
			face(ctx);
			TestCamera.lookAt(cx + 7.0, cy + 2.2, cz + 1.0, cx, cy + 2.0, cz);
			ctx.getInput().holdKey(InputConstants.KEY_SPACE);
			ctx.waitTicks(2);
			ctx.getInput().releaseKey(InputConstants.KEY_SPACE);
			int[] jumpAt = {1, 3, 3, 3, 2, 2, 3};
			for (int i = 0; i < jumpAt.length; i++) {
				ctx.waitTicks(jumpAt[i]);
				shot(ctx, "neko_11_saut_" + (i + 1));
			}
			ctx.waitTicks(20);

			// ---------------------------------------------------------------- coup de griffe (de profil, une image par tick)
			face(ctx);
			TestCamera.lookAt(cx + 6.0, cy + 2.0, cz + 1.2, cx, cy + 1.7, cz + 0.3);
			ctx.waitTicks(2);
			ctx.runOnClient(mc -> mc.player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false));
			for (int i = 1; i <= 4; i++) {
				ctx.waitTicks(1);
				shot(ctx, "neko_12_griffe_" + i);
			}
			ctx.waitTicks(20);

			// ---------------------------------------------------------------- éclairage du monde (nuit)
			server.runCommand("time set midnight");
			ctx.waitTicks(20);
			TestCamera.lookAt(cx + 3.2, cy + 2.4, cz + 7.0, cx, cy + 1.4, cz);
			ctx.waitTicks(3);
			shot(ctx, "neko_13_nuit");
			server.runCommand("time set noon");
			ctx.waitTicks(20);

			// ---------------------------------------------------------------- retour à l'humain (touche B)
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(4);
			shot(ctx, "neko_14_retour_1");
			ctx.waitTicks(6);
			shot(ctx, "neko_14_retour_2");
			ctx.waitTicks(20);
			shot(ctx, "neko_15_humain");
			TestCamera.active = false;
		}
	}

	/** Marche (ou course) vers le sud ; la caméra suit le joueur de côté, 4 captures à 3 ticks d'écart. */
	private static void moving(ClientGameTestContext ctx, boolean sprint, String name) {
		place(0.0F, 0.0F);
		ctx.waitTicks(10);
		if (sprint) ctx.getInput().holdKey(InputConstants.KEY_LCONTROL);
		ctx.getInput().holdKey(InputConstants.KEY_W);
		ctx.waitTicks(16);
		for (int i = 1; i <= 4; i++) {
			Vec3 at = ctx.computeOnClient(mc -> mc.player.position());
			TestCamera.lookAt(at.x + 6.5, at.y + 1.9, at.z + 3.2, at.x, at.y + 1.4, at.z + 0.6);
			ctx.waitTick();
			shot(ctx, name + "_" + i);
			ctx.waitTicks(2);
		}
		ctx.getInput().releaseKey(InputConstants.KEY_W);
		if (sprint) ctx.getInput().releaseKey(InputConstants.KEY_LCONTROL);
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
