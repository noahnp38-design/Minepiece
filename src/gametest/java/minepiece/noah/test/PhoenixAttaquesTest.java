package minepiece.noah.test;

import java.util.Locale;

import minepiece.noah.ability.phoenix.PhoenixAbilities;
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
 * Les 4 techniques du Phénix en jeu (refonte « Marco ») : Blue Bird (oiseau de feu), Hoo-in (météore, empreinte de serre),
 * Tempête du Phénix (plumes de Marco) et la nouvelle Ongle (ruée serre tendue, trois griffures), en forme hybride puis en
 * phénix complet, sur des cibles immobiles. Ralenti (/tick rate) pour saisir chaque étape ; caméra fixe de côté.
 *   ./gradlew runClientGameTest   (entrypoint minepiece.noah.test.PhoenixAttaquesTest dans src/gametest/resources/fabric.mod.json)
 *   captures : build/run/clientGameTest/screenshots, préfixe attaque_
 */
public class PhoenixAttaquesTest implements FabricClientGameTest {
	private static final int OFFSET = 1800, W = 1600, H = 900;
	private static double cx, cy, cz;
	private static TestServerContext server;
	private static final String[] NAMES = {"blue_bird", "hoo_in", "tempete", "ongle"};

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
				for (int dx = -24; dx <= 24; dx++)
					for (int dz = -16; dz <= 30; dz++) {
						for (int dy = 0; dy < 26; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), 2);
						for (int dy = -3; dy < 0; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
					}
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				p.setAttached(ModAttachments.FRUIT, DevilFruit.TORI_TORI_NO_MI_PHOENIX);
				p.setAttached(ModAttachments.LEVEL, new minepiece.noah.data.PlayerLevel(20, 0));
			});
			ctx.waitTicks(20);
			ctx.runOnClient(mc -> mc.options.fov().set(70));
			ctx.getInput().resizeWindow(W, H);
			ctx.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_F1);   // masque l'interface (F1)
			ctx.waitTicks(5);

			// ---- forme hybride
			server.runOnServer(s -> PhoenixAbilities.requestForm(player(s), false));
			ctx.waitTicks(60);
			for (int slot = 0; slot < 4; slot++) attack(ctx, slot, false, false);
			attack(ctx, 3, false, true);
			attack(ctx, 0, false, true);
			// interface : les 4 techniques (W X C V) et le bandeau de forme (touche B)
			TestCamera.active = false;
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			place(9.0, 0.0F);
			ctx.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_F1);
			ctx.waitTicks(30);
			ctx.takeScreenshot(TestScreenshotOptions.of("attaque_interface"));
			ctx.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_F1);
			ctx.waitTicks(5);

			// ---- phénix complet
			server.runOnServer(s -> PhoenixAbilities.requestForm(player(s), false));
			ctx.waitTicks(80);
			for (int slot = 0; slot < 4; slot++) attack(ctx, slot, true, false);
			attack(ctx, 3, true, true);
			attack(ctx, 0, true, true);
		}
	}

	/** Une technique : cibles replacées, joueur face à elles, ralenti, série de captures, retour à la normale. */
	private static void attack(ClientGameTestContext ctx, int slot, boolean full, boolean sideView) {
		double dist = full ? 13.0 : 9.0;
		server.runCommand("kill @e[type=minecraft:husk]");
		ctx.waitTicks(2);
		server.runCommand("kill @e[type=minecraft:item]");     // pas de butin des cibles retirées dans le cadre
		for (int i = -1; i <= 1; i++) {
			double tx = cx + i * (slot == 2 ? 1.6 : 2.2), tz = cz + dist + Math.abs(i) * 0.8;
			server.runCommand(String.format(Locale.ROOT,
					"summon minecraft:husk %.2f %.2f %.2f {NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[180f,0f],"
							+ "attributes:[{id:\"minecraft:max_health\",base:500}],Health:500f}", tx, cy, tz));
		}
		place(dist, slot == 2 ? 12.0F : 4.0F);
		ctx.waitTicks(10);
		// caméra fixe : de trois quarts derrière le phénix (les griffures et les plumes font face au lanceur), vers les cibles
		double k = full ? 1.9 : 1.0;
		if (sideView) TestCamera.lookAt(cx + 7.5 * k, cy + 2.2 * k, cz + dist * 0.55, cx, cy + 1.0 * k, cz + dist * 0.55);
		else TestCamera.lookAt(cx + 3.4 * k, cy + 2.5 * k, cz - 3.2 * k, cx, cy + 1.1 * k, cz + dist * 0.62);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.waitTicks(5);
		server.runCommand("tick rate 7");
		ctx.waitTicks(2);
		server.runOnServer(s -> PhoenixAbilities.cast(player(s), (ServerLevel) player(s).level(), slot));
		String base = "attaque_" + (full ? "phenix_" : "hybride_") + NAMES[slot] + (sideView ? "_cote" : "");
		int shots = slot == 0 ? 14 : slot == 2 ? 12 : 10;
		for (int i = 0; i < shots; i++) {
			ctx.waitTicks(slot == 0 ? 3 : 2);
			ctx.takeScreenshot(TestScreenshotOptions.of(base + String.format(Locale.ROOT, "_%02d", i)));
		}
		server.runCommand("tick rate 20");
		ctx.waitTicks(50);
	}

	/** Le joueur au point de départ, tourné vers les cibles (à dist blocs au sud), regard légèrement vers le bas. */
	private static void place(double dist, float pitch) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, pitch, true);
			p.setDeltaMovement(0, 0, 0);
		});
	}

	private static ServerPlayer player(net.minecraft.server.MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
