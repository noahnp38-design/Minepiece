package minepiece.noah.test;

import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.ope.OpeAbilities;
import minepiece.noah.ability.ope.OpeState;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Ope Ope no Mi, touche B tenue comme un vrai joueur, et la charge de la ROOM à l'image.
 *  - Au bout d'une demi-seconde, le clavier répète la touche et le jeu compte chaque répétition comme un nouveau clic
 *    (KeyboardHandler appelle KeyMapping.click aussi pour les répétitions). Le test tient B 40 ticks en injectant une
 *    répétition tous les 2 ticks après les 10 premiers (comme Windows) et vérifie que la ROOM reste ouverte et grandit ;
 *    puis un appui bref la ferme, et un appui pendant la recharge ne fait rien.
 *  - Charge (GIF de l'anime envoyé par le joueur) : bras tendu, paume vers le bas, anneau tourbillon qui naît sous la
 *    main et grandit avec la ROOM, puis s'élargit et s'efface au relâchement. Vue rapprochée de côté, puis 1re personne.
 *   ./gradlew runClientGameTest   (entrypoint minepiece.noah.test.OpeRoomKeyTest)   captures : préfixe ope_b_
 */
public class OpeRoomKeyTest implements FabricClientGameTest {
	private static double cx, cy, cz;
	private static TestServerContext server;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			server = sp.getServer();
			ctx.waitTicks(40);
			ctx.setScreen(() -> null);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamemode survival @a");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				int x = p.getBlockX() + 2700, z = p.getBlockZ();
				for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) level.getChunk((x >> 4) + dx, (z >> 4) + dz);
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				for (int dx = -12; dx <= 12; dx++)
					for (int dz = -12; dz <= 12; dz++) {
						for (int dy = 0; dy < 10; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), 2);
						for (int dy = -3; dy < 0; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
					}
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				p.setAttached(ModAttachments.FRUIT, DevilFruit.OPE_OPE_NO_MI);
				p.teleportTo(level, cx, cy, cz, java.util.Set.of(), 0.0F, 0.0F, true);
			});
			ctx.getInput().resizeWindow(1600, 900);
			ctx.runOnClient(mc -> {
				mc.options.fov().set(70);
				mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
				mc.player.getInventory().setSelectedSlot(1);
			});
			ctx.waitTicks(30);
			face(ctx);
			ctx.getInput().pressKey(InputConstants.KEY_F1);   // interface masquée pour les vues rapprochées
			TestCamera.lookAt(cx - 3.0, cy + 2.0, cz + 1.1, cx - 0.3, cy + 1.1, cz + 0.6);   // de côté, un peu au-dessus : bras de profil
			ctx.waitTicks(3);
			ctx.takeScreenshot("ope_b_0_avant");

			// ---------------------------------------------------------------- B tenu 40 ticks, avec la répétition du clavier
			InputConstants.Key b = InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_B);
			ctx.getInput().holdKey(InputConstants.KEY_B);
			boolean closedWhileHeld = false;
			int[] at = {2, 4, 8, 16, 30};
			int idx = 0;
			for (int t = 1; t <= 40; t++) {
				if (t > 10 && t % 2 == 0) {
					ctx.runOnClient(mc -> KeyMapping.click(b));   // une répétition du clavier
				}
				ctx.waitTick();
				if (t > 4 && !server.computeOnServer(s -> OpeAbilities.state(player(s)).open())) {
					closedWhileHeld = true;
				}
				if (t == 32) {
					TestCamera.lookAt(cx - 1.5, cy + 0.55, cz + 2.3, cx - 0.33, cy + 1.1, cz + 0.62);   // d'en dessous, devant (vue du GIF)
				} else if (t == 35) {
					ctx.takeScreenshot("ope_b_1_charge_6_dessous_t35");
				} else if (t == 37) {
					TestCamera.lookAt(cx - 3.0, cy + 2.0, cz + 1.1, cx - 0.3, cy + 1.1, cz + 0.6);
				}
				if (idx < at.length && at[idx] == t) {
					ctx.takeScreenshot(String.format(Locale.ROOT, "ope_b_1_charge_%d_t%02d", idx + 1, t));
					idx++;
				}
			}
			ctx.getInput().releaseKey(InputConstants.KEY_B);
			for (int t = 1; t <= 8; t++) {
				ctx.waitTick();
				if (t == 1 || t == 3 || t == 6) {
					ctx.takeScreenshot(String.format(Locale.ROOT, "ope_b_2_relache_t%02d", t));
				}
			}
			log("B tenu 40 ticks (avec répétitions)");
			System.out.println("[OpeRoomKeyTest] ROOM refermée pendant que B était tenu : " + (closedWhileHeld ? "OUI -> BUG" : "non -> OK"));
			boolean open = server.computeOnServer(s -> OpeAbilities.state(player(s)).open());
			System.out.println("[OpeRoomKeyTest] ROOM ouverte après relâchement : " + (open ? "oui -> OK" : "NON -> BUG"));
			TestCamera.lookAt(cx + 9.0, cy + 3.5, cz - 9.0, cx, cy + 1.5, cz + 1.0);
			ctx.waitTicks(3);
			ctx.takeScreenshot("ope_b_3_room_de_dedans");

			// appui bref : fermeture ; appui pendant la recharge : rien ne s'ouvre
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(10);
			log("appui bref (doit fermer)");
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(10);
			log("appui pendant la recharge (doit rester fermée)");

			// ---------------------------------------------------------------- charge en 1re personne
			server.runOnServer(s -> {
				player(s).setAttached(OpeState.TYPE, OpeState.NONE);   // plus de recharge de la ROOM
				FruitAbilities.resetCooldowns(player(s));
			});
			TestCamera.active = false;
			ctx.getInput().pressKey(InputConstants.KEY_F1);   // interface (et main) de nouveau affichée
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.waitTicks(30);   // fondu de fermeture terminé
			face(ctx);
			ctx.getInput().holdKey(InputConstants.KEY_B);
			for (int t = 1; t <= 24; t++) {
				ctx.waitTick();
				if (t == 3 || t == 10 || t == 22) {
					ctx.takeScreenshot(String.format(Locale.ROOT, "ope_b_4_1re_personne_t%02d", t));
				}
			}
			ctx.getInput().releaseKey(InputConstants.KEY_B);
			ctx.waitTicks(2);
			ctx.takeScreenshot("ope_b_5_1re_personne_relache");
			ctx.waitTicks(10);
			log("1re personne, B tenu 24 ticks");
			ctx.waitTicks(3);
		}
	}

	private static void face(ClientGameTestContext ctx) {
		ctx.waitTicks(3);
		ctx.runOnClient(mc -> {
			mc.player.setYRot(0.0F);
			mc.player.setXRot(8.0F);
			mc.player.setYHeadRot(0.0F);
			mc.player.setYBodyRot(0.0F);
			mc.player.yBodyRotO = 0.0F;
			mc.player.yHeadRotO = 0.0F;
			mc.player.yRotO = 0.0F;
			mc.player.xRotO = 8.0F;
		});
		ctx.waitTicks(2);
	}

	private static void log(String label) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			OpeState st = OpeAbilities.state(p);
			long now = p.level().getGameTime();
			System.out.println(String.format(Locale.ROOT, "[OpeRoomKeyTest] %s : ouverte %b, rayon %.1f, croissance %b, recharge %d ticks", label,
					st.open(), st.radiusAt(now), st.growing(), Math.max(0, st.cooldownEnd() - now)));
		});
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
