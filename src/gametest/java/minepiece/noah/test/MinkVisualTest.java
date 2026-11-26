package minepiece.noah.test;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import minepiece.noah.data.CombatStyle;
import minepiece.noah.data.Faction;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.data.PlayerProfile;
import minepiece.noah.data.Race;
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
 * Aperçus des Minks (oreilles et queue de lapin) dans le vrai jeu : mannequins aux skins par défaut (face, trois-quarts,
 * profil, dos, casque), joueur en 3e personne (immobile, marche, accroupi).
 *   ./gradlew runClientGameTest     (captures : build/run/clientGameTest/screenshots, préfixe mink_)
 */
public class MinkVisualTest implements FabricClientGameTest {
	private static final String TAG = "mink_test";
	private static double cx, cy, cz;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		ctx.getInput().resizeWindow(1600, 900);
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			ctx.setScreen(() -> null);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamemode creative @a");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				int x = p.getBlockX() + 320, z = p.getBlockZ();
				for (int dx = -1; dx <= 1; dx++) {
					for (int dz = -1; dz <= 1; dz++) {
						level.getChunk((x >> 4) + dx, (z >> 4) + dz);
					}
				}
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				for (int dx = -6; dx <= 6; dx++) {
					for (int dz = -3; dz <= 8; dz++) {
						level.setBlock(new BlockPos(x + dx, y - 1, z + dz), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
						for (int dy = 0; dy < 5; dy++) {
							level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), 3);
						}
					}
				}
				p.setAttached(ModAttachments.PROFILE, new PlayerProfile(Race.MINK, Faction.PIRATE, CombatStyle.BLACK_LEG));
			});
			look(server, cx, cy, cz, 0.0F, 6.0F);
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> mc.options.fov().set(70));

			String[] skins = {"wide/steve", "slim/alex", "wide/kai", "slim/efe", "wide/noor"};
			for (int i = 0; i < skins.length; i++) {
				String model = skins[i].startsWith("slim") ? "slim" : "wide";
				server.runCommand(String.format(Locale.ROOT,
						"summon minecraft:mannequin %.2f %.2f %.2f {Rotation:[180f,0f],Tags:[\"%s\"],hide_description:1b,"
								+ "profile:{texture:\"minecraft:entity/player/%s\",model:\"%s\"}}", cx - 2.2 + i * 1.1, cy, cz + 2.8, TAG, skins[i], model));
			}
			ctx.waitTicks(5);
			server.runOnServer(s -> {
				for (Entity e : mannequins(s)) {
					e.setAttached(ModAttachments.PROFILE, new PlayerProfile(Race.MINK, Faction.PIRATE, CombatStyle.BLACK_LEG));
				}
			});
			ctx.waitTicks(20);
			ctx.takeScreenshot("mink_00_groupe_face");
			double m1 = cx - 1.1;
			look(server, m1 + 0.8, cy + 0.2, cz + 1.9, 45.0F, 12.0F);
			ctx.waitTicks(15);
			ctx.takeScreenshot("mink_01_tete_trois_quarts");
			look(server, cx + 2.2 + 1.6, cy + 0.2, cz + 2.8, 90.0F, 8.0F);
			ctx.waitTicks(15);
			ctx.takeScreenshot("mink_02_profil");
			look(server, cx, cy + 0.3, cz + 5.6, 180.0F, 10.0F);
			ctx.waitTicks(15);
			ctx.takeScreenshot("mink_03_groupe_dos");
			look(server, m1 - 0.9, cy + 0.0, cz + 4.3, 145.0F, 14.0F);
			ctx.waitTicks(15);
			ctx.takeScreenshot("mink_04_dos_trois_quarts_queue");
			server.runCommand(String.format(Locale.ROOT, "item replace entity @e[tag=%s,limit=1,sort=nearest,x=%.2f,y=%.2f,z=%.2f] armor.head with minecraft:iron_helmet",
					TAG, cx - 2.2, cy, cz + 2.8));
			server.runCommand(String.format(Locale.ROOT, "item replace entity @e[tag=%s,limit=1,sort=nearest,x=%.2f,y=%.2f,z=%.2f] armor.legs with minecraft:diamond_leggings",
					TAG, cx - 2.2, cy, cz + 2.8));
			look(server, cx - 1.0, cy + 0.2, cz + 0.6, -30.0F, 8.0F);
			ctx.waitTicks(15);
			ctx.takeScreenshot("mink_05_casque");
			server.runCommand("kill @e[tag=" + TAG + "]");

			// joueur, 3e personne : immobile, marche, accroupi
			look(server, cx, cy, cz, 0.0F, 15.0F);
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			ctx.waitTicks(15);
			ctx.takeScreenshot("mink_10_3e_dos");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			ctx.waitTicks(15);
			ctx.takeScreenshot("mink_11_3e_face");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			ctx.getInput().holdKeyFor(o -> o.keyUp, 10);
			ctx.takeScreenshot("mink_12_3e_marche");
			ctx.getInput().holdKey(o -> o.keyShift);
			ctx.waitTicks(10);
			ctx.takeScreenshot("mink_13_3e_accroupi");
			ctx.getInput().releaseKey(o -> o.keyShift);
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		}
	}

	private static List<Entity> mannequins(MinecraftServer s) {
		List<Entity> out = new ArrayList<>();
		for (Entity e : ((ServerLevel) player(s).level()).getAllEntities()) {
			if (e.entityTags().contains(TAG)) {
				out.add(e);
			}
		}
		return out;
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void look(TestServerContext server, double x, double y, double z, float yaw, float pitch) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), x, y, z, Set.of(), yaw, pitch, true);
		});
	}
}
