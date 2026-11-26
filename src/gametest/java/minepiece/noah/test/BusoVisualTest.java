package minepiece.noah.test;

import java.util.ArrayList;
import java.util.List;

import minepiece.noah.data.ModAttachments;
import minepiece.noah.haki.HakiData;
import minepiece.noah.haki.HakiPose;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Aperçus du Haki de l'Armement de base (refonte) dans le vrai jeu :
 * - mannequins aux skins par défaut (bras larges, bras fins, manches longues) : concentration, propagation (un bras
 *   puis l'autre), stabilisation, Haki stable, retrait, retour exact au skin d'origine ;
 * - joueur à la 1re personne : poings levés pendant la propagation, poings noirs stables, coup de poing ;
 * - joueur en 3e personne (dos et face), impact d'un coup de poing.
 *   ./gradlew runClientGameTest     (captures : build/run/clientGameTest/screenshots, préfixe buso_)
 */
public class BusoVisualTest implements FabricClientGameTest {
	private static final int OFFSET = 260;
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
			server.runCommand("gamerule doDaylightCycle false");
			server.runCommand("gamemode creative @a");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				int x = p.getBlockX() + OFFSET, z = p.getBlockZ();
				for (int dz = -1; dz <= 2; dz++) {
					level.getChunk(x >> 4, (z >> 4) + dz);
				}
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				// petite dalle claire pour bien voir les bras
				for (int dx = -4; dx <= 4; dx++) {
					for (int dz = -2; dz <= 6; dz++) {
						level.setBlock(new BlockPos(x + dx, y - 1, z + dz), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
						for (int dy = 0; dy < 4; dy++) {
							level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), 3);
						}
					}
				}
			});
			look(server, 0.0F, 8.0F);
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> mc.options.fov().set(70));

			// ---------------- mannequins : larges, fins, manches
			String[] skins = {"wide/steve", "slim/alex", "wide/kai", "slim/efe"};
			for (int i = 0; i < skins.length; i++) {
				double mx = cx - 1.65 + i * 1.1;
				String model = skins[i].startsWith("slim") ? "slim" : "wide";
				server.runCommand(String.format(java.util.Locale.ROOT,
						"summon minecraft:mannequin %.2f %.2f %.2f {Rotation:[180f,0f],Tags:[\"buso_test\"],hide_description:1b,"
								+ "profile:{texture:\"minecraft:entity/player/%s\",model:\"%s\"}}", mx, cy, cz + 2.4, skins[i], model));
			}
			ctx.waitTicks(20);
			ctx.takeScreenshot("buso_00_mannequins_normaux");
			server.runOnServer(s -> {
				long now = player(s).level().getGameTime();
				for (Entity e : mannequins(s)) {
					e.setAttached(ModAttachments.HAKI_FLAGS, 1 | (1 << 5));
					e.setAttached(ModAttachments.HAKI_ARM_TIME, now);
					e.setAttached(ModAttachments.HAKI_POSE, now * 32L + HakiPose.ARM_FOCUS);
				}
			});
			int[] at = {5, 13, 19, 25, 31, 34, 40, 70};
			int done = 0;
			for (int t : at) {
				ctx.waitTicks(t - done);
				done = t;
				ctx.takeScreenshot(String.format("buso_01_mannequins_t%02d", t));
			}
			// retrait
			server.runOnServer(s -> {
				long now = player(s).level().getGameTime();
				for (Entity e : mannequins(s)) {
					e.setAttached(ModAttachments.HAKI_FLAGS, 1 << 5);
					e.setAttached(ModAttachments.HAKI_ARM_TIME, now);
				}
			});
			ctx.waitTicks(7);
			ctx.takeScreenshot("buso_02_mannequins_retrait_t07");
			ctx.waitTicks(7);
			ctx.takeScreenshot("buso_02_mannequins_retrait_t14");
			ctx.waitTicks(16);
			ctx.takeScreenshot("buso_02_mannequins_retour_normal");

			// gros plan de dos et de profil sur les mannequins durcis
			server.runOnServer(s -> {
				long now = player(s).level().getGameTime();
				for (Entity e : mannequins(s)) {
					e.setAttached(ModAttachments.HAKI_FLAGS, 1 | (1 << 5));
					e.setAttached(ModAttachments.HAKI_ARM_TIME, now - 200L);
				}
				ServerPlayer p = player(s);
				p.teleportTo((ServerLevel) p.level(), cx, cy + 0.2, cz + 4.6, java.util.Set.of(), 180.0F, 10.0F, true);
			});
			ctx.waitTicks(15);
			ctx.takeScreenshot("buso_03_mannequins_dos");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.teleportTo((ServerLevel) p.level(), cx - 0.55, cy + 0.4, cz + 1.25, java.util.Set.of(), 0.0F, 22.0F, true);
			});
			ctx.waitTicks(15);
			ctx.takeScreenshot("buso_03_gros_plan_face");
			server.runCommand("kill @e[tag=buso_test]");

			// ---------------- joueur, 1re personne
			look(server, 0.0F, 8.0F);
			ctx.waitTicks(20);
			ctx.takeScreenshot("buso_10_fps_normal");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				HakiData.setFlag(p, HakiData.F_ARM, true);
				p.setAttached(ModAttachments.HAKI_ARM_TIME, p.level().getGameTime());
				HakiPose.set(p, HakiPose.ARM_FOCUS);
			});
			int[] fps = {3, 10, 16, 22, 28, 33, 40, 60};
			done = 0;
			for (int t : fps) {
				ctx.waitTicks(t - done);
				done = t;
				ctx.takeScreenshot(String.format("buso_11_fps_t%02d", t));
			}
			// coup de poing (animation vanilla, Haki stable)
			ctx.getInput().pressMouse(0);
			ctx.waitTicks(2);
			ctx.takeScreenshot("buso_12_fps_coup");
			ctx.waitTicks(10);

			// ---------------- 3e personne
			camera(ctx, CameraType.THIRD_PERSON_BACK);
			ctx.waitTicks(10);
			ctx.takeScreenshot("buso_20_3e_dos");
			camera(ctx, CameraType.THIRD_PERSON_FRONT);
			ctx.waitTicks(10);
			ctx.takeScreenshot("buso_21_3e_face");
			// réactivation vue de face : concentration et propagation sur le joueur
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				HakiData.setFlag(p, HakiData.F_ARM, false);
				p.setAttached(ModAttachments.HAKI_ARM_TIME, p.level().getGameTime());
			});
			ctx.waitTicks(30);
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				HakiData.setFlag(p, HakiData.F_ARM, true);
				p.setAttached(ModAttachments.HAKI_ARM_TIME, p.level().getGameTime());
				HakiPose.set(p, HakiPose.ARM_FOCUS);
			});
			ctx.waitTicks(18);
			ctx.takeScreenshot("buso_22_3e_face_propagation");
			ctx.waitTicks(40);
			// impact : un mannequin devant, coup de poing réel côté serveur
			camera(ctx, CameraType.FIRST_PERSON);
			server.runCommand(String.format(java.util.Locale.ROOT,
					"summon minecraft:mannequin %.2f %.2f %.2f {Rotation:[180f,0f],Tags:[\"buso_test\"],hide_description:1b}", cx, cy, cz + 1.7));
			ctx.waitTicks(10);
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				List<Entity> m = mannequins(s);
				if (!m.isEmpty()) {
					p.attack(m.get(0));
				}
			});
			ctx.waitTicks(1);
			ctx.takeScreenshot("buso_30_impact_t1");
			ctx.waitTicks(2);
			ctx.takeScreenshot("buso_30_impact_t3");
			server.runCommand("kill @e[tag=buso_test]");
			camera(ctx, CameraType.FIRST_PERSON);
		}
	}

	private static List<Entity> mannequins(MinecraftServer s) {
		List<Entity> out = new ArrayList<>();
		ServerLevel level = (ServerLevel) player(s).level();
		for (Entity e : level.getAllEntities()) {
			if (e.entityTags().contains("buso_test")) {
				out.add(e);
			}
		}
		return out;
	}

	private static ServerPlayer player(MinecraftServer s) {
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
