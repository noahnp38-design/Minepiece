package minepiece.noah.test;

import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.client.phoenix.PhoenixFlightClient;
import minepiece.noah.client.phoenix.PhoenixUltClient;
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
 * Phénix V2 (maillages lisses et feu simulé dans Blender) en jeu, avec les VRAIES touches : B (forme suivante), Z / X / C
 * (Blue Bird, Hoo-in, Tempête) et V (ULTIME : combo en cinématique). Forme hybride (transformation, vues, régénération,
 * nuit, 3 techniques, cinématique de l'ultime), puis phénix complet (cocon, explosion, vues, vol stationnaire, météore du
 * Hoo-in en vol, 3 techniques, cinématique de l'ultime), retour à l'humain.
 * Loin du village de départ (sa zone sûre annule les dégâts : la régénération ne se verrait pas).
 *   ./gradlew runClientGameTest   (entrypoint minepiece.noah.test.PhoenixV2Test dans src/gametest/resources/fabric.mod.json)
 *   captures : build/run/clientGameTest/screenshots, préfixe v2_
 */
public class PhoenixV2Test implements FabricClientGameTest {
	private static final int OFFSET = 2400, W = 1600, H = 900;
	private static final int[] KEYS = {InputConstants.KEY_Z, InputConstants.KEY_X, InputConstants.KEY_C, InputConstants.KEY_V};
	private static final String[] NAMES = {"blue_bird", "hoo_in", "tempete", "ongle"};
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
				for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) level.getChunk((x >> 4) + dx, (z >> 4) + dz);
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				for (int dx = -24; dx <= 24; dx++)
					for (int dz = -18; dz <= 30; dz++) {
						for (int dy = 0; dy < 28; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), 2);
						for (int dy = -3; dy < 0; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
					}
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				p.setAttached(ModAttachments.FRUIT, DevilFruit.TORI_TORI_NO_MI_PHOENIX);
				p.setAttached(ModAttachments.LEVEL, new minepiece.noah.data.PlayerLevel(20, 0));
			});
			place(0.0F, 0.0F);
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> mc.options.fov().set(70));
			ctx.getInput().resizeWindow(W, H);
			ctx.getInput().pressKey(InputConstants.KEY_F1);   // masque l'interface (F1)
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			ctx.waitTicks(5);

			// ================================================================ forme hybride (touche B)
			TestCamera.lookAt(cx + 2.2, cy + 1.7, cz + 4.6, cx, cy + 1.15, cz);
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(14);
			shot(ctx, "v2_hybride_transfo_1");
			ctx.waitTicks(14);
			shot(ctx, "v2_hybride_transfo_2");
			ctx.waitTicks(50);
			shot(ctx, "v2_hybride_face");
			TestCamera.lookAt(cx + 4.8, cy + 1.6, cz + 0.6, cx, cy + 1.2, cz);
			ctx.waitTicks(4);
			shot(ctx, "v2_hybride_profil");
			TestCamera.lookAt(cx - 2.6, cy + 2.3, cz - 4.0, cx, cy + 1.2, cz);
			ctx.waitTicks(4);
			shot(ctx, "v2_hybride_dos");
			TestCamera.lookAt(cx + 1.3, cy + 1.55, cz + 2.4, cx, cy + 1.35, cz);
			ctx.waitTicks(4);
			shot(ctx, "v2_hybride_gros_plan");
			// régénération : un coup reçu, les flammes bleues referment la blessure
			TestCamera.lookAt(cx + 2.2, cy + 1.7, cz + 4.6, cx, cy + 1.15, cz);
			server.runCommand("damage @p 6 minecraft:generic");
			ctx.waitTicks(5);
			shot(ctx, "v2_hybride_regen_1");
			ctx.waitTicks(10);
			shot(ctx, "v2_hybride_regen_2");
			// de nuit
			server.runCommand("time set midnight");
			ctx.waitTicks(30);
			shot(ctx, "v2_hybride_nuit");
			server.runCommand("time set noon");
			ctx.waitTicks(10);
			for (int slot = 0; slot < 3; slot++) attack(ctx, slot, false);
			ult(ctx, false);

			// ================================================================ phénix complet (touche B)
			place(0.0F, 0.0F);
			ctx.waitTicks(5);
			TestCamera.lookAt(cx + 5.5, cy + 3.6, cz + 9.0, cx, cy + 2.0, cz);
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(30);
			shot(ctx, "v2_phenix_transfo_cocon");
			ctx.waitTicks(16);
			shot(ctx, "v2_phenix_transfo_explosion");
			ctx.waitTicks(70);
			shot(ctx, "v2_phenix_sol_trois_quarts");
			TestCamera.lookAt(cx + 10.0, cy + 2.8, cz + 0.5, cx, cy + 2.0, cz);
			ctx.waitTicks(4);
			shot(ctx, "v2_phenix_sol_profil");
			TestCamera.lookAt(cx - 4.0, cy + 7.5, cz - 8.0, cx, cy + 1.8, cz);
			ctx.waitTicks(4);
			shot(ctx, "v2_phenix_sol_dos");
			// vol stationnaire, ailes déployées qui battent
			ctx.runOnClient(mc -> PhoenixFlightClient.testTakeoff = true);
			ctx.waitTicks(45);
			double fy = server.computeOnServer(s -> player(s).getY());
			TestCamera.lookAt(cx + 6.0, fy + 3.0, cz + 10.0, cx, fy + 1.8, cz);
			ctx.waitTicks(4);
			shot(ctx, "v2_phenix_vol_stationnaire_1");
			ctx.waitTicks(6);
			shot(ctx, "v2_phenix_vol_stationnaire_2");
			TestCamera.lookAt(cx - 5.0, fy + 7.0, cz - 9.0, cx, fy + 1.5, cz);
			ctx.waitTicks(4);
			shot(ctx, "v2_phenix_vol_stationnaire_dos");
			// Hoo-in en vol : le météore bleu
			resetCooldowns();
			summonTargets(13.0, 1);
			TestCamera.lookAt(cx + 9.0, fy + 2.0, cz + 4.0, cx, cy + 2.0, cz + 8.0);
			server.runCommand("tick rate 7");
			ctx.waitTicks(2);
			ctx.getInput().pressKey(KEYS[1]);
			for (int i = 0; i < 10; i++) {
				ctx.waitTicks(2);
				shot(ctx, String.format(Locale.ROOT, "v2_phenix_meteore_%02d", i));
			}
			server.runCommand("tick rate 20");
			ctx.waitTicks(60);
			for (int slot = 0; slot < 3; slot++) attack(ctx, slot, true);
			ult(ctx, true);

			// ================================================================ retour à l'humain (touche B)
			place(0.0F, 0.0F);
			TestCamera.lookAt(cx + 5.5, cy + 3.6, cz + 9.0, cx, cy + 2.0, cz);
			ctx.waitTicks(10);
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(20);
			shot(ctx, "v2_humain_retour_1");
			ctx.waitTicks(60);
			shot(ctx, "v2_humain_retour_2");
			TestCamera.active = false;
		}
	}

	private static void shot(ClientGameTestContext ctx, String name) {
		ctx.takeScreenshot(TestScreenshotOptions.of(name));
	}

	/** Une technique lancée avec sa vraie touche : cibles devant, ralenti, série de captures, retour à la normale. */
	private static void attack(ClientGameTestContext ctx, int slot, boolean full) {
		double dist = full ? 13.0 : 9.0;
		summonTargets(dist, slot);
		place(0.0F, slot == 2 ? 12.0F : 4.0F);
		ctx.waitTicks(10);
		resetCooldowns();
		// caméra fixe : de trois quarts derrière le lanceur, vers les cibles
		double k = full ? 1.9 : 1.0;
		TestCamera.lookAt(cx + 3.6 * k, cy + 2.4 * k, cz - 3.2 * k, cx, cy + 1.1 * k, cz + dist * 0.6);
		ctx.waitTicks(3);
		server.runCommand("tick rate 7");
		ctx.waitTicks(2);
		ctx.getInput().pressKey(KEYS[slot]);
		String base = "v2_" + (full ? "phenix_" : "hybride_") + NAMES[slot];
		int shots = slot == 0 ? 11 : 8;
		for (int i = 0; i < shots; i++) {
			ctx.waitTicks(slot == 0 ? 3 : 2);
			shot(ctx, base + String.format(Locale.ROOT, "_%02d", i));
		}
		server.runCommand("tick rate 20");
		ctx.waitTicks(45);
	}

	/**
	 * Ultime (touche V) : la cinématique du combo telle que la voit le lanceur (la caméra fixe du test est rendue au jeu),
	 * une capture par temps fort ; une cible tenue sur sa trajectoire. Puis on coupe le vol (double Saut).
	 */
	private static void ult(ClientGameTestContext ctx, boolean full) {
		double dist = full ? 14.0 : 9.0;
		server.runCommand("kill @e[type=minecraft:husk]");
		server.runCommand(String.format(Locale.ROOT,
				"summon minecraft:husk %.2f %.2f %.2f {NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[180f,0f],"
						+ "attributes:[{id:\"minecraft:max_health\",base:500}],Health:500f}", cx, cy, cz + dist));
		place(0.0F, 6.0F);
		ctx.waitTicks(10);
		resetCooldowns();
		TestCamera.active = false;
		ctx.waitTicks(2);
		ctx.getInput().pressKey(KEYS[3]);
		int[] at = full ? new int[] {6, 14, 22, 30, 37, 41, 48, 58, 65, 71, 80, 90, 97, 103, 110, 122, 134}
				: new int[] {4, 10, 16, 21, 27, 33, 39, 45, 51, 57, 66, 71, 76, 82, 92, 104};
		// les captures se calent sur l'horloge de l'ultime vue par le client (le serveur avance pendant chaque capture)
		for (int i = 0; i < at.length; i++) {
			int want = at[i];
			long t = -1;
			for (int guard = 0; guard < 200; guard++) {
				t = ctx.computeOnClient(PhoenixUltClient::elapsed);
				if (t >= want || t < 0 && guard > 10) break;
				ctx.waitTick();
			}
			shot(ctx, "v2_" + (full ? "phenix" : "hybride") + String.format(Locale.ROOT, "_ult_%02d_t%03d", i, t));
			if (t < 0) break;
		}
		ctx.waitTicks(20);
		ctx.getInput().holdKeyFor(InputConstants.KEY_SPACE, 2);  // couper le vol : double appui sur Saut (2 ticks par appui)
		ctx.waitTicks(2);
		ctx.getInput().holdKeyFor(InputConstants.KEY_SPACE, 2);
		ctx.waitTicks(50);
		server.runCommand("kill @e[type=minecraft:husk]");
	}

	private static void summonTargets(double dist, int slot) {
		server.runCommand("kill @e[type=minecraft:husk]");
		server.runCommand("kill @e[type=minecraft:item]");
		for (int i = -1; i <= 1; i++) {
			double tx = cx + i * (slot == 2 ? 1.6 : 2.2), tz = cz + dist + Math.abs(i) * 0.8;
			server.runCommand(String.format(Locale.ROOT,
					"summon minecraft:husk %.2f %.2f %.2f {NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[180f,0f],"
							+ "attributes:[{id:\"minecraft:max_health\",base:500}],Health:500f}", tx, cy, tz));
		}
	}

	private static void resetCooldowns() {
		server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
	}

	/** Le joueur au point de départ, tourné vers le sud (les cibles). */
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
