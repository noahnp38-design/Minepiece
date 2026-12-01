package minepiece.noah.test;

import java.util.Locale;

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
 * Refonte « Marco » du Phénix (modèles, textures, animations) vue en jeu : transformation en hybride image par image (monde
 * figé, /tick step), forme hybride au sol sous tous les angles, en vol stationnaire et en vol, transformation en phénix
 * complet dans les airs image par image, phénix en vol (de face, de dos, lancé, plané, chaînes dorées de la queue),
 * posé au sol, de nuit, et deux séquences d'images (battements) pour des GIF.
 *   ./gradlew runClientGameTest   (entrypoint minepiece.noah.test.PhoenixRefonteTest dans src/gametest/resources/fabric.mod.json)
 *   captures : build/run/clientGameTest/screenshots, préfixe refonte_
 */
public class PhoenixRefonteTest implements FabricClientGameTest {
	private static final int OFFSET = 1600, W = 1600, H = 900;
	private static double cx, cy, cz;
	private static float bodyYaw;
	private static boolean pendingBody;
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
			server.runCommand("effect give @a resistance infinite 4 true");
			server.runCommand("effect give @a saturation infinite 1 true");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				int x = p.getBlockX() + OFFSET, z = p.getBlockZ();
				for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) level.getChunk((x >> 4) + dx, (z >> 4) + dz);
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				for (int dx = -18; dx <= 18; dx++)
					for (int dz = -18; dz <= 18; dz++) {
						for (int dy = 0; dy < 26; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), 2);
						for (int dy = -3; dy < 0; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
					}
				// un mur de planches au loin pour donner l'échelle
				for (int dx = -5; dx <= 5; dx++)
					for (int dy = 0; dy < 4; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + 12), Blocks.OAK_PLANKS.defaultBlockState(), 2);
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				p.setAttached(ModAttachments.FRUIT, DevilFruit.TORI_TORI_NO_MI_PHOENIX);
				p.setAttached(ModAttachments.LEVEL, new minepiece.noah.data.PlayerLevel(20, 0));
			});
			back();
			look(200.0F, 10.0F);
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> mc.options.fov().set(70));
			ctx.getInput().resizeWindow(W, H);
			ctx.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_F1);   // masque l'interface (F1)
			ctx.waitTicks(5);
			camera(ctx, CameraType.THIRD_PERSON_FRONT);
			ctx.waitTicks(5);

			// ---- humain -> hybride, image par image (monde figé)
			alignBody(ctx);
			freeze(ctx);
			server.runOnServer(s -> PhoenixAbilities.requestForm(player(s), false));
			step(ctx, "refonte_hybride_transfo", new int[] {6, 12, 18, 23, 26, 28, 30, 32, 34, 36, 40});
			unfreeze(ctx);
			ctx.waitTicks(20);

			// ---- hybride au sol
			look(200.0F, 10.0F);
			ctx.waitTicks(30);
			shot(ctx, "refonte_hybride_trois_quarts");
			look(180.0F, 6.0F);
			ctx.waitTicks(4);
			shot(ctx, "refonte_hybride_face");
			look(250.0F, 8.0F);
			ctx.waitTicks(4);
			shot(ctx, "refonte_hybride_profil");
			camera(ctx, CameraType.THIRD_PERSON_BACK);
			look(20.0F, 14.0F);
			ctx.waitTicks(4);
			shot(ctx, "refonte_hybride_dos");
			// gros plans (caméra fixe)
			look(180.0F, 0.0F);
			ctx.waitTicks(4);
			closeUp(ctx, "refonte_hybride_gros_plan", cx + 1.5, cy + 1.8, cz - 2.7, cx, cy + 1.25, cz);
			closeUp(ctx, "refonte_hybride_dos_gros_plan", cx - 1.3, cy + 2.1, cz + 2.9, cx, cy + 1.1, cz);
			// marche (vue de trois quarts)
			camera(ctx, CameraType.THIRD_PERSON_FRONT);
			look(200.0F, 10.0F);
			ctx.runOnClient(mc -> mc.options.keyUp.setDown(true));
			ctx.waitTicks(12);
			shot(ctx, "refonte_hybride_marche");
			ctx.runOnClient(mc -> mc.options.keyUp.setDown(false));
			ctx.waitTicks(20);
			back();

			// ---- hybride en vol stationnaire, puis en vol
			ctx.runOnClient(mc -> PhoenixFlightClient.testTakeoff = true);
			ctx.waitTicks(45);
			look(200.0F, 8.0F);
			ctx.waitTicks(6);
			shot(ctx, "refonte_hybride_vol_stationnaire");
			look(160.0F, 2.0F);
			ctx.waitTicks(4);
			shot(ctx, "refonte_hybride_vol_stationnaire_face");
			// séquence de battements (GIF), monde figé : 1 tick par pas, 2 images par tick
			look(200.0F, 8.0F);
			alignBody(ctx);
			freeze(ctx);
			film(ctx, "refonte_gif_hybride", 26);
			unfreeze(ctx);
			camera(ctx, CameraType.THIRD_PERSON_BACK);
			look(0.0F, 10.0F);
			ctx.runOnClient(mc -> mc.options.keyUp.setDown(true));
			ctx.waitTicks(30);
			shot(ctx, "refonte_hybride_vol_dos");
			closeUpPlayer(ctx, "refonte_hybride_vol_cote", 5.0, 1.2, 0.6, 0.6);
			closeUpPlayer(ctx, "refonte_hybride_vol_dos_gros_plan", -2.0, 3.2, -4.2, 0.4);
			camera(ctx, CameraType.THIRD_PERSON_BACK);
			ctx.runOnClient(mc -> mc.options.keySprint.setDown(true));
			ctx.waitTicks(20);
			shot(ctx, "refonte_hybride_vol_rapide_dos");
			ctx.runOnClient(mc -> {
				mc.options.keySprint.setDown(false);
				mc.options.keyUp.setDown(false);
			});
			ctx.waitTicks(30);

			// ---- hybride -> phénix complet dans les airs, image par image
			camera(ctx, CameraType.THIRD_PERSON_FRONT);
			look(200.0F, 8.0F);
			ctx.waitTicks(10);
			alignBody(ctx);
			freeze(ctx);
			server.runOnServer(s -> PhoenixAbilities.requestForm(player(s), false));
			step(ctx, "refonte_phenix_transfo", new int[] {8, 16, 22, 26, 30, 34, 38, 42, 46, 50, 54, 60});
			unfreeze(ctx);
			ctx.waitTicks(30);

			// ---- phénix complet en vol stationnaire
			look(200.0F, 8.0F);
			ctx.waitTicks(10);
			shot(ctx, "refonte_phenix_vol_stationnaire");
			look(160.0F, 4.0F);
			ctx.waitTicks(4);
			shot(ctx, "refonte_phenix_vol_stationnaire_face");
			look(270.0F, 4.0F);
			ctx.waitTicks(4);
			shot(ctx, "refonte_phenix_vol_stationnaire_profil");
			look(200.0F, 0.0F);
			ctx.waitTicks(4);
			closeUpPlayer(ctx, "refonte_phenix_vol_gros_plan", 6.3, 3.9, -8.1, 2.1);
			closeUpPlayer(ctx, "refonte_phenix_vol_gros_plan_dos", -6.0, 6.0, 8.5, 1.8);
			// vol vers l'avant, vu de dos : chaînes de la queue
			camera(ctx, CameraType.THIRD_PERSON_BACK);
			look(0.0F, 10.0F);
			ctx.runOnClient(mc -> mc.options.keyUp.setDown(true));
			ctx.waitTicks(30);
			shot(ctx, "refonte_phenix_vol_dos");
			closeUpPlayer(ctx, "refonte_phenix_vol_cote", 15.0, 2.6, 2.6, 1.4);
			camera(ctx, CameraType.THIRD_PERSON_BACK);
			alignBody(ctx);
			freeze(ctx);
			film(ctx, "refonte_gif_phenix", 26);
			unfreeze(ctx);
			ctx.runOnClient(mc -> mc.options.keySprint.setDown(true));
			ctx.waitTicks(25);
			shot(ctx, "refonte_phenix_vol_rapide_dos");
			ctx.runOnClient(mc -> {
				mc.options.keySprint.setDown(false);
				PhoenixFlightClient.testGlide = true;
			});
			ctx.waitTicks(20);
			shot(ctx, "refonte_phenix_plane_dos");
			camera(ctx, CameraType.THIRD_PERSON_FRONT);
			ctx.waitTicks(4);
			shot(ctx, "refonte_phenix_plane_face");
			ctx.runOnClient(mc -> {
				PhoenixFlightClient.testGlide = false;
				mc.options.keyUp.setDown(false);
			});
			ctx.waitTicks(30);

			// ---- posé au sol
			ctx.runOnClient(mc -> PhoenixFlightClient.testTakeoff = true);
			ctx.waitTicks(80);
			back();
			// un villageois immobile à côté, pour l'échelle
			server.runCommand(String.format(Locale.ROOT, "summon minecraft:villager %.2f %.2f %.2f {NoAI:1b,Silent:1b,Invulnerable:1b,Rotation:[150f,0f]}",
					cx + 3.5, cy, cz - 1.5));
			ctx.waitTicks(20);
			look(210.0F, 10.0F);
			ctx.waitTicks(10);
			shot(ctx, "refonte_phenix_sol_trois_quarts");
			look(270.0F, 6.0F);
			ctx.waitTicks(4);
			shot(ctx, "refonte_phenix_sol_profil");
			camera(ctx, CameraType.THIRD_PERSON_BACK);
			look(30.0F, 16.0F);
			ctx.waitTicks(4);
			shot(ctx, "refonte_phenix_sol_dos");
			look(180.0F, 0.0F);
			ctx.waitTicks(4);
			closeUp(ctx, "refonte_phenix_sol_gros_plan", cx + 4.9, cy + 3.9, cz - 6.3, cx, cy + 2.3, cz);
			closeUp(ctx, "refonte_phenix_sol_queue", cx - 6.0, cy + 4.6, cz + 6.0, cx, cy + 1.6, cz + 1.8);
			closeUp(ctx, "refonte_phenix_sol_tete", cx + 2.6, cy + 4.4, cz - 6.2, cx, cy + 3.7, cz - 1.8);
			closeUp(ctx, "refonte_phenix_sol_echelle", cx + 10.0, cy + 3.5, cz - 10.0, cx + 2.0, cy + 2.0, cz);

			// ---- de nuit
			server.runCommand("time set midnight");
			camera(ctx, CameraType.THIRD_PERSON_FRONT);
			look(205.0F, 8.0F);
			ctx.waitTicks(20);
			shot(ctx, "refonte_phenix_nuit");
			// retour en hybride, de nuit
			server.runOnServer(s -> PhoenixAbilities.requestForm(player(s), true));
			ctx.waitTicks(60);
			server.runOnServer(s -> PhoenixAbilities.requestForm(player(s), false));
			ctx.waitTicks(60);
			look(200.0F, 8.0F);
			ctx.waitTicks(10);
			shot(ctx, "refonte_hybride_nuit");
			server.runCommand("time set noon");
		}
	}

	private static ServerPlayer player(net.minecraft.server.MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void back() {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), p.getYRot(), p.getXRot(), true);
		});
	}

	private static void look(float yaw, float pitch) {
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

	private static void freeze(ClientGameTestContext ctx) {
		TestCamera.freezeWithWorld = true;
		server.runCommand("tick freeze");
		ctx.waitTicks(3);
	}

	private static void unfreeze(ClientGameTestContext ctx) {
		server.runCommand("tick unfreeze");
		TestCamera.freezeWithWorld = false;
		ctx.waitTicks(3);
	}

	/** Monde figé : avance tick par tick et prend une capture aux ticks demandés (comptés depuis l'appel). */
	private static void step(ClientGameTestContext ctx, String name, int[] at) {
		int t = 0;
		for (int target : at) {
			while (t < target) {
				server.runCommand("tick step 1");
				ctx.waitTicks(2);
				t++;
			}
			ctx.waitTicks(2);
			ctx.takeScreenshot(TestScreenshotOptions.of(name + String.format(Locale.ROOT, "_t%02d", target)));
		}
	}

	/** Séquence pour GIF : 1 tick par pas, 2 images par tick (960 x 540). */
	private static void film(ClientGameTestContext ctx, String name, int ticks) {
		int f = 0;
		for (int t = 0; t < ticks; t++) {
			server.runCommand("tick step 1");
			ctx.waitTicks(2);
			for (int k = 0; k < 2; k++) {
				ctx.takeScreenshot(TestScreenshotOptions.of(name + String.format(Locale.ROOT, "_%03d", f++)).withDeltaTicks(k * 0.5F)
						.withSize(960, 540));
			}
		}
	}

	/** Gros plan, caméra fixe en (x, y, z) tournée vers (tx, ty, tz) ; vue troisième personne (le joueur est dessiné). */
	private static void closeUp(ClientGameTestContext ctx, String name, double x, double y, double z, double tx, double ty, double tz) {
		alignBody(ctx);
		camera(ctx, CameraType.THIRD_PERSON_BACK);
		TestCamera.lookAt(x, y, z, tx, ty, tz);
		ctx.waitTicks(3);
		ctx.takeScreenshot(TestScreenshotOptions.of(name));
		TestCamera.active = false;
		ctx.waitTicks(1);
	}

	/** Gros plan relatif à la position actuelle du joueur (en vol). */
	private static void closeUpPlayer(ClientGameTestContext ctx, String name, double dx, double dy, double dz, double ty) {
		alignBody(ctx);
		camera(ctx, CameraType.THIRD_PERSON_BACK);
		ctx.runOnClient(mc -> {
			var p = mc.player;
			// le joueur avance pendant les 3 ticks d'attente : on vise là où il sera
			var vel = p.getDeltaMovement();
			double x = p.getX() + vel.x * 3.5, y = p.getY() + vel.y * 3.5, z = p.getZ() + vel.z * 3.5;
			TestCamera.lookAt(x + dx, y + dy, z + dz, x, y + ty, z);
		});
		ctx.waitTicks(3);
		ctx.takeScreenshot(TestScreenshotOptions.of(name));
		TestCamera.active = false;
		ctx.waitTicks(1);
	}

	private static void shot(ClientGameTestContext ctx, String name) {
		alignBody(ctx);
		ctx.takeScreenshot(TestScreenshotOptions.of(name));
	}

	private static void camera(ClientGameTestContext ctx, CameraType type) {
		ctx.runOnClient(mc -> mc.options.setCameraType(type));
	}
}
