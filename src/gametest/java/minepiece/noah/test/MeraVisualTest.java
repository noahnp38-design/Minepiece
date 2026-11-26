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
 * Aperçus du Mera Mera no Mi (refonte) dans le vrai jeu : balles du Higan (1re et 3e personne), Hibashira à pleine
 * puissance, Hiken de face et de profil, Entei en formation, à taille maximale, en vol et son explosion finale.
 *   ./gradlew runClientGameTest     (captures : build/run/clientGameTest/screenshots, préfixe mera_)
 */
public class MeraVisualTest implements FabricClientGameTest {
	private static final int OFFSET = 420;
	private static double cx, cy, cz;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			ctx.setScreen(() -> null);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule doFireTick false");
			server.runCommand("gamemode creative @a");
			server.runOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().get(0);
				p.setAttached(ModAttachments.FRUIT, DevilFruit.MERA_MERA_NO_MI);
				ServerLevel level = (ServerLevel) p.level();
				int x = p.getBlockX() + OFFSET, z = p.getBlockZ();
				for (int dz = -1; dz <= 5; dz++) {
					level.getChunk(x >> 4, (z >> 4) + dz);
				}
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				// un mur de pierre loin devant (cible du Hiken)
				for (int dx = -5; dx <= 5; dx++) {
					int gx = x + dx, gz = z + 34;
					int gy = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, gx, gz);
					for (int dy = 0; dy < 7; dy++) {
						level.setBlock(new BlockPos(gx, gy + dy, gz), Blocks.STONE_BRICKS.defaultBlockState(), 3);
					}
				}
			});
			look(server, 0.0F, 0.0F);
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.runOnClient(mc -> {
				mc.options.fov().set(75);
			});

			// ---------------- W : Higan
			server.runOnServer(s -> FruitAbilities.use(player(s), 0));
			ctx.waitTicks(11);
			ctx.takeScreenshot("mera_higan_1re_personne");
			camera(ctx, CameraType.THIRD_PERSON_BACK);
			ctx.waitTicks(8);
			ctx.takeScreenshot("mera_higan_3e_personne");
			camera(ctx, CameraType.FIRST_PERSON);
			ctx.waitTicks(40);

			// ---------------- X : Hibashira
			look(server, 0.0F, 6.0F);
			server.runOnServer(s -> FruitAbilities.use(player(s), 1));
			ctx.waitTicks(9);
			ctx.takeScreenshot("mera_hibashira_concentration");
			ctx.waitTicks(16);
			ctx.takeScreenshot("mera_hibashira_1re_personne");
			camera(ctx, CameraType.THIRD_PERSON_BACK);
			look(server, 0.0F, -12.0F);
			ctx.waitTicks(6);
			ctx.takeScreenshot("mera_hibashira_pleine_puissance");
			ctx.waitTicks(40);
			ctx.takeScreenshot("mera_hibashira_dissipation");
			camera(ctx, CameraType.FIRST_PERSON);
			ctx.waitTicks(30);

			// ---------------- C : Hiken (de profil, puis de face)
			look(server, 0.0F, 0.0F);
			server.runOnServer(s -> FruitAbilities.use(player(s), 2));
			ctx.waitTicks(8);
			ctx.takeScreenshot("mera_hiken_armement");
			ctx.waitTicks(7);
			ctx.takeScreenshot("mera_hiken_coup");
			// on se place sur le côté de la trajectoire, regard vers elle : le poing passe de profil
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.teleportTo((ServerLevel) p.level(), cx + 9, cy + 2, cz + 17, java.util.Set.of(), 90.0F, 5.0F, true);
			});
			ctx.waitTicks(3);
			ctx.takeScreenshot("mera_hiken_profil");
			ctx.waitTicks(14);
			ctx.takeScreenshot("mera_hiken_explosion");
			ctx.waitTicks(60);
			server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
			look(server, 0.0F, 0.0F);
			ctx.waitTicks(10);
			server.runOnServer(s -> FruitAbilities.use(player(s), 2));
			ctx.waitTicks(16);
			// devant le poing, face à lui
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.teleportTo((ServerLevel) p.level(), cx, cy + 1, cz + 26, java.util.Set.of(), 180.0F, 0.0F, true);
			});
			ctx.waitTicks(4);
			ctx.takeScreenshot("mera_hiken_face");
			ctx.waitTicks(60);

			// ---------------- V : Dai Enkai : Entei
			look(server, 0.0F, -5.0F);
			server.runOnServer(s -> FruitAbilities.use(player(s), 3));
			ctx.waitTicks(30);
			ctx.takeScreenshot("mera_entei_formation_1re_personne");
			camera(ctx, CameraType.THIRD_PERSON_BACK);
			look(server, 0.0F, -38.0F);
			ctx.waitTicks(30);
			ctx.takeScreenshot("mera_entei_formation");
			ctx.waitTicks(85);
			ctx.takeScreenshot("mera_entei_taille_max");
			camera(ctx, CameraType.THIRD_PERSON_FRONT);
			look(server, 180.0F, 30.0F);
			ctx.waitTicks(2);
			ctx.takeScreenshot("mera_entei_taille_max_face");
			look(server, 0.0F, -5.0F);
			camera(ctx, CameraType.FIRST_PERSON);
			ctx.waitTicks(2);
			ctx.takeScreenshot("mera_entei_taille_max_1re_personne");
			camera(ctx, CameraType.THIRD_PERSON_BACK);
			look(server, 0.0F, 3.0F);
			ctx.waitTicks(3);
			server.runOnServer(s -> FruitAbilities.release(player(s), 3));
			ctx.waitTicks(16);
			ctx.takeScreenshot("mera_entei_lancer");
			ctx.waitTicks(14);
			ctx.takeScreenshot("mera_entei_vol");
			// on recule pour voir l'explosion
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.teleportTo((ServerLevel) p.level(), cx - 55, cy + 22, cz - 15, java.util.Set.of(), -45.0F, 14.0F, true);
			});
			camera(ctx, CameraType.FIRST_PERSON);
			for (int i = 0; i < 6; i++) {
				ctx.waitTicks(i < 3 ? 6 : 14);
				ctx.takeScreenshot("mera_entei_explosion_" + i);
			}
			ctx.waitTicks(40);
			ctx.takeScreenshot("mera_entei_cratere");
		}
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

	private static void camera(ClientGameTestContext ctx, CameraType type) {
		ctx.runOnClient(mc -> mc.options.setCameraType(type));
	}
}
