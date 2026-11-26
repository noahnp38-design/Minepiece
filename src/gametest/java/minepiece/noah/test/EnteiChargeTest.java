package minepiece.noah.test;

import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Charge du Dai Enkai : Entei (Mera Mera no Mi) vue de loin, sous plusieurs angles, à chaque étape (spirale de feu au sol,
 * colonne de flammes, soleil qui grossit), puis le lancer ; en option, le Raigo du Goro Goro no Mi pour comparer.
 *   captures : build/run/clientGameTest/screenshots, préfixe en_
 */
public class EnteiChargeTest implements FabricClientGameTest {
	private static final boolean WITH_RAIGO = Boolean.getBoolean("minepiece.test.raigo");
	private static double cx, cy, cz;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule doFireTick false");
			server.runCommand("gamemode creative @a");
			ctx.getInput().resizeWindow(1600, 900);
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				int x = p.getBlockX() + 300, z = p.getBlockZ();
				level.getChunk(x >> 4, z >> 4);
				cx = x + 0.5;
				cy = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				cz = z + 0.5;
				BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
				for (int dx = -30; dx <= 30; dx++) for (int dz = -30; dz <= 30; dz++) for (int dy = -2; dy <= 20; dy++) {
					level.setBlock(m.set(x + dx, (int) cy + dy, z + dz), dy < 0 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
				}
			});
			look(server, 0.0F, 0.0F);
			ctx.waitTicks(50);
			ctx.runOnClient(mc -> mc.options.fov().set(95));
			// caméra à la 3e personne reculée : le soleil entier (et la spirale au sol) dans le champ
			server.runCommand("attribute @p minecraft:camera_distance base set 17");
			charge(ctx, server, DevilFruit.MERA_MERA_NO_MI, 3, "en_entei");
			if (WITH_RAIGO) charge(ctx, server, DevilFruit.GORO_GORO_NO_MI, 2, "en_raigo");
		}
	}

	private static void charge(ClientGameTestContext ctx, TestServerContext server, DevilFruit fruit, int slot, String n) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.setAttached(ModAttachments.FRUIT, fruit);
			FruitAbilities.resetCooldowns(p);
		});
		look(server, 0.0F, 0.0F);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
		ctx.waitTicks(5);
		server.runOnServer(s -> FruitAbilities.use(player(s), slot));
		int t = 0;
		for (int shot : new int[] {4, 10, 18, 30, 50, 80, 120}) {
			ctx.waitTicks(shot - t);
			t = shot;
			ctx.takeScreenshot(n + "_face_t" + shot);
		}
		// pleine charge : de dos (vue plongeante), en 1re personne, puis lancer
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		look(server, 0.0F, 25.0F);
		ctx.waitTicks(3);
		ctx.takeScreenshot(n + "_dos");
		look(server, 90.0F, 8.0F);
		ctx.waitTicks(3);
		ctx.takeScreenshot(n + "_profil");
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		look(server, 0.0F, -40.0F);
		ctx.waitTicks(3);
		ctx.takeScreenshot(n + "_1re_personne");
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		look(server, 0.0F, 28.0F);   // visée vers le sol, une vingtaine de blocs devant : l.explosion reste dans la zone chargée
		ctx.waitTicks(3);
		server.runOnServer(s -> FruitAbilities.release(player(s), slot));
		ctx.waitTicks(3);
		ctx.takeScreenshot(n + "_lancer");
		ctx.waitTicks(10);
		ctx.takeScreenshot(n + "_vol");
		ctx.waitTicks(25);
		ctx.takeScreenshot(n + "_vol_loin");
		for (int i = 0; i < 5; i++) {
			ctx.waitTicks(i == 0 ? 30 : 8);
			ctx.takeScreenshot(n + "_explosion_" + i);
		}
		ctx.waitTicks(140);
	}

	private static ServerPlayer player(net.minecraft.server.MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void look(TestServerContext server, float yaw, float pitch) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), yaw, pitch, true);
		});
	}
}
