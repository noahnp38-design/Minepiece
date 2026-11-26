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
 * Aperçus de l'Homme-Poisson requin dans le vrai jeu (captures : build/run/clientGameTest/screenshots, préfixe fishman_) :
 * mannequins aux skins par défaut (bras larges / fins, manches), face, dos, profil, trois-quarts, gros plans du visage,
 * Haki de l'Observation (yeux), Haki de l'Armement (mains), armure, sous l'eau (branchies ouvertes, nage) ; joueur à la
 * 1re personne (bras, coup de poing, objet tenu) et en 3e personne.
 *   ./gradlew runClientGameTest
 */
public class FishmanVisualTest implements FabricClientGameTest {
	private static final String TAG = "fishman_test";
	private static final int OFFSET = 300;
	private static double cx, cy, cz;
	private static double px, py, pz;   // bassin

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
			server.runCommand("gamerule doDaylightCycle false");
			server.runCommand("gamerule doMobSpawning false");
			server.runCommand("gamemode creative @a");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				int x = p.getBlockX() + OFFSET, z = p.getBlockZ();
				for (int dx = -1; dx <= 2; dx++) {
					for (int dz = -1; dz <= 2; dz++) {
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
				// bassin (branchies sous l'eau, nage) : 7 x 9, 4 de profondeur, à côté de la dalle
				int bx = x + 16;
				for (int dx = -4; dx <= 4; dx++) {
					for (int dz = -3; dz <= 7; dz++) {
						for (int dy = -5; dy <= 3; dy++) {
							boolean wall = Math.abs(dx) == 4 || dz == -3 || dz == 7 || dy == -5;
							BlockPos bp = new BlockPos(bx + dx, y + dy, z + dz);
							if (wall) {
								level.setBlock(bp, Blocks.SEA_LANTERN.defaultBlockState(), 3);
							} else {
								level.setBlock(bp, dy <= 0 ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
							}
						}
					}
				}
				px = bx + 0.5;
				py = y - 4;
				pz = z + 0.5;
				p.setAttached(ModAttachments.PROFILE, new PlayerProfile(Race.FISHMAN, Faction.PIRATE, CombatStyle.FISHMAN_KARATE));
			});
			look(server, cx, cy, cz, 0.0F, 6.0F);
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> mc.options.fov().set(70));

			// ---------------- mannequins (skins par défaut : larges, fins, manches longues, fins)
			String[] skins = {"wide/steve", "slim/alex", "wide/kai", "slim/efe", "wide/noor"};
			for (int i = 0; i < skins.length; i++) {
				double mx = cx - 2.2 + i * 1.1;
				String model = skins[i].startsWith("slim") ? "slim" : "wide";
				server.runCommand(String.format(Locale.ROOT,
						"summon minecraft:mannequin %.2f %.2f %.2f {Rotation:[180f,0f],Tags:[\"%s\"],hide_description:1b,"
								+ "profile:{texture:\"minecraft:entity/player/%s\",model:\"%s\"}}", mx, cy, cz + 2.8, TAG, skins[i], model));
			}
			ctx.waitTicks(5);
			setRace(server, true);
			ctx.waitTicks(20);
			ctx.takeScreenshot("fishman_00_groupe_face");

			// gros plans du visage (mannequin Alex, au centre-gauche)
			double m1 = cx - 1.1;
			look(server, m1, cy + 0.12, cz + 1.75, 0.0F, 8.0F);
			ctx.waitTicks(15);
			ctx.takeScreenshot("fishman_01_visage_face");
			look(server, m1 + 0.8, cy + 0.12, cz + 2.0, 45.0F, 8.0F);
			ctx.waitTicks(15);
			ctx.takeScreenshot("fishman_02_visage_trois_quarts");
			look(server, cx + 2.2 + 1.25, cy + 0.05, cz + 2.8, 90.0F, 6.0F);   // mannequin du bout : rien entre lui et la caméra
			ctx.waitTicks(15);
			ctx.takeScreenshot("fishman_03_visage_profil");
			// corps entier : profil, trois-quarts, dos
			look(server, cx + 3.2, cy + 0.3, cz + 2.8, 90.0F, 10.0F);
			ctx.waitTicks(15);
			ctx.takeScreenshot("fishman_04_profil_corps");
			look(server, cx + 2.6, cy + 0.3, cz + 0.6, 45.0F, 12.0F);
			ctx.waitTicks(15);
			ctx.takeScreenshot("fishman_05_trois_quarts_corps");
			look(server, cx, cy + 0.3, cz + 5.6, 180.0F, 10.0F);
			ctx.waitTicks(15);
			ctx.takeScreenshot("fishman_06_groupe_dos");
			look(server, m1 - 0.9, cy + 0.2, cz + 4.4, 145.0F, 12.0F);
			ctx.waitTicks(15);
			ctx.takeScreenshot("fishman_07_dos_trois_quarts_aileron");

			// Haki de l'Observation (yeux lumineux) et de l'Armement (mains noircies) sur les mannequins
			server.runOnServer(s -> {
				long now = player(s).level().getGameTime();
				List<Entity> m = mannequins(s);
				for (int i = 0; i < m.size(); i++) {
					Entity e = m.get(i);
					if (i % 2 == 0) {
						e.setAttached(ModAttachments.HAKI_FLAGS, 2);
					} else {
						e.setAttached(ModAttachments.HAKI_FLAGS, 1 | (1 << 5));
						e.setAttached(ModAttachments.HAKI_ARM_TIME, now - 200L);
					}
				}
			});
			look(server, cx, cy + 0.3, cz + 0.2, 0.0F, 8.0F);
			ctx.waitTicks(15);
			ctx.takeScreenshot("fishman_08_haki_yeux_et_armement");
			server.runOnServer(s -> {
				for (Entity e : mannequins(s)) {
					e.removeAttached(ModAttachments.HAKI_FLAGS);
					e.removeAttached(ModAttachments.HAKI_ARM_TIME);
				}
			});
			// armure + humain de référence (race retirée au dernier mannequin)
			server.runCommand(String.format(Locale.ROOT, "item replace entity @e[tag=%s,limit=1,sort=nearest,x=%.2f,y=%.2f,z=%.2f] armor.head with minecraft:iron_helmet",
					TAG, cx - 2.2, cy, cz + 2.8));
			server.runCommand(String.format(Locale.ROOT, "item replace entity @e[tag=%s,limit=1,sort=nearest,x=%.2f,y=%.2f,z=%.2f] armor.chest with minecraft:diamond_chestplate",
					TAG, cx - 2.2, cy, cz + 2.8));
			server.runCommand(String.format(Locale.ROOT, "item replace entity @e[tag=%s,limit=1,sort=nearest,x=%.2f,y=%.2f,z=%.2f] weapon.mainhand with minecraft:iron_sword",
					TAG, cx - 1.1, cy, cz + 2.8));
			server.runOnServer(s -> {
				List<Entity> m = mannequins(s);
				m.get(m.size() - 1).setAttached(ModAttachments.PROFILE, new PlayerProfile(Race.HUMAN, Faction.PIRATE, CombatStyle.SWORDSMAN));
			});
			look(server, cx, cy + 0.3, cz + 0.2, 0.0F, 8.0F);
			ctx.waitTicks(15);
			ctx.takeScreenshot("fishman_09_armure_epee_et_humain");
			look(server, cx, cy + 0.3, cz + 5.6, 180.0F, 10.0F);
			ctx.waitTicks(15);
			ctx.takeScreenshot("fishman_10_armure_dos");
			server.runCommand("kill @e[tag=" + TAG + "]");

			// ---------------- joueur : 1re personne
			look(server, cx, cy, cz, 0.0F, 10.0F);
			ctx.waitTicks(20);
			ctx.takeScreenshot("fishman_20_fps_main_vide");
			ctx.getInput().pressMouse(0);
			ctx.waitTicks(2);
			ctx.takeScreenshot("fishman_21_fps_coup_de_poing");
			ctx.waitTicks(10);
			server.runCommand("item replace entity @p weapon.mainhand with minecraft:iron_sword");
			server.runCommand("item replace entity @p weapon.offhand with minecraft:shield");
			ctx.waitTicks(10);
			ctx.takeScreenshot("fishman_22_fps_epee_bouclier");
			server.runCommand("item replace entity @p weapon.mainhand with minecraft:air");
			server.runCommand("item replace entity @p weapon.offhand with minecraft:air");
			look(server, cx, cy, cz, 0.0F, 60.0F);
			ctx.waitTicks(10);
			ctx.takeScreenshot("fishman_23_fps_regard_bas");

			// ---------------- joueur : 3e personne
			look(server, cx, cy, cz, 0.0F, 15.0F);
			camera(ctx, CameraType.THIRD_PERSON_BACK);
			ctx.waitTicks(10);
			ctx.takeScreenshot("fishman_30_3e_dos");
			camera(ctx, CameraType.THIRD_PERSON_FRONT);
			ctx.waitTicks(10);
			ctx.takeScreenshot("fishman_31_3e_face");
			ctx.getInput().holdKeyFor(o -> o.keyUp, 12);
			ctx.takeScreenshot("fishman_32_3e_face_marche");
			camera(ctx, CameraType.FIRST_PERSON);

			// ---------------- sous l'eau (mannequins sans gravité : ils restent en place dans le bassin)
			server.runCommand(String.format(Locale.ROOT,
					"summon minecraft:mannequin %.2f %.2f %.2f {Rotation:[180f,0f],Tags:[\"%s\"],hide_description:1b,NoGravity:1b,"
							+ "profile:{texture:\"minecraft:entity/player/slim/alex\",model:\"slim\"}}", px - 0.6, py + 0.5, pz + 2.4, TAG));
			server.runCommand(String.format(Locale.ROOT,
					"summon minecraft:mannequin %.2f %.2f %.2f {Rotation:[90f,0f],Tags:[\"%s\"],hide_description:1b,NoGravity:1b,pose:\"swimming\","
							+ "profile:{texture:\"minecraft:entity/player/wide/steve\",model:\"wide\"}}", px + 1.5, py + 2.4, pz + 4.6, TAG));
			ctx.waitTicks(5);
			setRace(server, true);
			look(server, px - 0.6, py + 0.5, pz + 1.15, 0.0F, 6.0F);
			ctx.waitTicks(30);
			ctx.takeScreenshot("fishman_40_eau_face");
			look(server, px + 0.7, py + 0.45, pz + 2.4, 90.0F, 4.0F);
			ctx.waitTicks(10);
			ctx.takeScreenshot("fishman_41_eau_branchies_t0");
			ctx.waitTicks(8);
			ctx.takeScreenshot("fishman_42_eau_branchies_t8");
			look(server, px + 1.5, py + 1.3, pz + 2.3, 0.0F, 6.0F);
			ctx.waitTicks(15);
			ctx.takeScreenshot("fishman_43_eau_nage_cote");
			ctx.waitTicks(7);
			ctx.takeScreenshot("fishman_44_eau_nage_cote_t7");
			look(server, px + 3.6, py + 1.8, pz + 4.6, 90.0F, 18.0F);
			ctx.waitTicks(15);
			ctx.takeScreenshot("fishman_45_eau_nage_dos");
			server.runCommand("kill @e[tag=" + TAG + "]");
		}
	}

	private static void setRace(TestServerContext server, boolean fishman) {
		server.runOnServer(s -> {
			for (Entity e : mannequins(s)) {
				e.setAttached(ModAttachments.PROFILE, new PlayerProfile(fishman ? Race.FISHMAN : Race.HUMAN, Faction.PIRATE,
						CombatStyle.FISHMAN_KARATE));
			}
		});
	}

	private static List<Entity> mannequins(MinecraftServer s) {
		List<Entity> out = new ArrayList<>();
		ServerLevel level = (ServerLevel) player(s).level();
		for (Entity e : level.getAllEntities()) {
			if (e.entityTags().contains(TAG)) {
				out.add(e);
			}
		}
		out.sort((a, b) -> Double.compare(a.getX(), b.getX()));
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

	private static void camera(ClientGameTestContext ctx, CameraType type) {
		ctx.runOnClient(mc -> mc.options.setCameraType(type));
	}
}
