package minepiece.noah.test;

import java.util.List;
import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.zushi.ZushiDisplay;
import minepiece.noah.haki.HakiConfig;
import minepiece.noah.haki.HakiData;
import minepiece.noah.haki.HakiKo;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * Haki des Rois (touche L maintenue) : onde d'ouverture, éclairs noirs et rouges, aura autour du corps, effets d'écran.
 * Le joueur est entouré de husks immobiles ; la vraie touche L est maintenue. Vues : caméra fixe large, 3e personne de
 * face (aura), 1re personne (écran), puis de nuit.
 *   ./gradlew runClientGameTest     (captures : build/run/clientGameTest/screenshots, préfixe rois_)
 */
public class HaoshokuVisualTest implements FabricClientGameTest {
	private static final int OFFSET = 300;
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
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamemode creative @a");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				int x = p.getBlockX() + OFFSET, z = p.getBlockZ();
				level.getChunk(x >> 4, z >> 4);
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				p.teleportTo(level, cx, cy, cz, java.util.Set.of(), 0.0F, 0.0F, true);
			});
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			// scène : esplanade d'herbe dégagée
			int bx = (int) Math.floor(cx), by = (int) cy, bz = (int) Math.floor(cz);
			server.runCommand(String.format(Locale.ROOT, "fill %d %d %d %d %d %d minecraft:air", bx - 20, by, bz - 20, bx + 20, by + 14, bz + 20));
			server.runCommand(String.format(Locale.ROOT, "fill %d %d %d %d %d %d minecraft:grass_block", bx - 20, by - 1, bz - 20, bx + 20, by - 1, bz + 20));
			server.runCommand(String.format(Locale.ROOT, "fill %d %d %d %d %d %d minecraft:dirt", bx - 20, by - 3, bz - 20, bx + 20, by - 2, bz + 20));
			server.runOnServer(s -> {
				HakiConfig cfg = HakiConfig.get();
				cfg.kingCooldown = 0;
				cfg.kingHoldDrainPerSecond = 4.0;
			});
			server.runCommand("haki set @p rois 1");
			ctx.runOnClient(mc -> mc.options.fov().set(80));
			ctx.waitTicks(20);

			// ---------------- 1. caméra fixe large, de jour
			scene(ctx, server, "jour");

			// ---------------- 2. de nuit
			server.runCommand("time set midnight");
			ctx.waitTicks(40);
			scene(ctx, server, "nuit");
			TestCamera.active = false;
		}
	}

	private static void scene(ClientGameTestContext ctx, TestServerContext server, String name) {
		reset(ctx, server);
		// vue large : derrière le joueur, sur sa gauche, les ennemis devant lui
		TestCamera.lookAt(cx - 6.0, cy + 3.3, cz - 5.5, cx + 0.6, cy + 2.3, cz + 3.0);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.waitTicks(10);
		ctx.takeScreenshot("rois_" + name + "_0_avant");
		ctx.getInput().holdKey(InputConstants.KEY_L);
		int t = 0;
		for (int at : new int[] {2, 3, 5, 8, 12, 18, 26, 36, 46}) {
			ctx.waitTicks(at - t);
			t = at;
			ctx.takeScreenshot(String.format(Locale.ROOT, "rois_%s_1_large_t%02d", name, at));
			measure(server, name + " maintien t" + at);
		}
		// de loin : la foudre qui tombe du ciel tout autour
		TestCamera.lookAt(cx - 17.0, cy + 5.0, cz - 15.0, cx, cy + 7.0, cz + 2.0);
		for (int i = 0; i < 4; i++) {
			ctx.waitTicks(i == 0 ? 6 : 4);
			ctx.takeScreenshot("rois_" + name + "_1_loin_" + (char) ('a' + i));
			measure(server, name + " maintien (loin) " + i);
		}
		// de face, de près : l'aura autour du corps
		TestCamera.lookAt(cx + 1.6, cy + 1.5, cz + 3.6, cx, cy + 1.05, cz);
		ctx.waitTicks(6);
		ctx.takeScreenshot("rois_" + name + "_2_aura_face_a");
		ctx.waitTicks(7);
		ctx.takeScreenshot("rois_" + name + "_2_aura_face_b");
		// de profil, plus loin : silhouette entière
		TestCamera.lookAt(cx + 6.5, cy + 2.2, cz + 0.5, cx, cy + 1.4, cz);
		ctx.waitTicks(6);
		ctx.takeScreenshot("rois_" + name + "_3_profil_a");
		ctx.waitTicks(5);
		ctx.takeScreenshot("rois_" + name + "_3_profil_b");
		// 1re personne : ce que voit le lanceur
		TestCamera.active = false;
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		ctx.waitTicks(18);
		ctx.takeScreenshot("rois_" + name + "_4_1re_personne_a");
		ctx.waitTicks(9);
		ctx.takeScreenshot("rois_" + name + "_4_1re_personne_b");
		// relâchement
		TestCamera.lookAt(cx - 6.0, cy + 3.3, cz - 5.5, cx + 0.6, cy + 2.3, cz + 3.0);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.waitTicks(4);
		ctx.getInput().releaseKey(InputConstants.KEY_L);
		ctx.waitTicks(4);
		ctx.takeScreenshot("rois_" + name + "_5_relache_t04");
		ctx.waitTicks(16);
		ctx.takeScreenshot("rois_" + name + "_5_relache_t20");
		ctx.waitTicks(30);
		ctx.takeScreenshot("rois_" + name + "_5_relache_t50");
		measure(server, name + " 50 ticks après le relâchement (attendu : 0 modèle)");
		ctx.waitTicks(10);

		// ouverture seule, en 1re personne (onde + écran)
		reset(ctx, server);
		TestCamera.active = false;
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		ctx.waitTicks(10);
		ctx.getInput().holdKey(InputConstants.KEY_L);
		t = 0;
		for (int at : new int[] {1, 2, 4, 6, 9, 13, 18}) {
			ctx.waitTicks(at - t);
			t = at;
			ctx.takeScreenshot(String.format(Locale.ROOT, "rois_%s_6_ouverture_1re_t%02d", name, at));
		}
		ctx.getInput().releaseKey(InputConstants.KEY_L);
		ctx.waitTicks(30);
	}

	/** Replace le joueur, recharge son énergie (attente) et remet des husks immobiles autour de lui. */
	private static void reset(ClientGameTestContext ctx, TestServerContext server) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			ServerLevel level = (ServerLevel) p.level();
			level.getEntitiesOfClass(Husk.class, new AABB(cx - 30, cy - 5, cz - 30, cx + 30, cy + 20, cz + 30))
					.forEach(net.minecraft.world.entity.Entity::discard);
			p.teleportTo(level, cx, cy, cz, java.util.Set.of(), 0.0F, 0.0F, true);
			HakiConfig.get().energyRegenPerSecond = 200.0;
			HakiConfig.get().energyRegenDelay = 0;
		});
		ctx.waitTicks(30);
		server.runOnServer(s -> HakiConfig.get().energyRegenPerSecond = 7.0);
		double[][] spots = {{-4, 7}, {0, 9.5}, {4.5, 7.5}, {-7, 3.5}, {7.5, 4}, {2, 5}, {-2.5, 12}, {5, 12.5}};
		for (double[] sp : spots) {
			server.runCommand(String.format(Locale.ROOT,
					"summon minecraft:husk %.2f %.2f %.2f {NoAI:1b,PersistenceRequired:1b,Silent:1b,Rotation:[180f,0f]}", cx + sp[0], cy, cz + sp[1]));
		}
		ctx.waitTicks(10);
		System.out.println("[HaoshokuVisualTest] maîtrise Rois = " + server.computeOnServer(s -> HakiData.mastery(player(s), HakiData.KING)));
	}

	/** Écrit dans la console le nombre de modèles 3D d'effets vivants (plafond commun : 280) et de husks évanouis. */
	private static void measure(TestServerContext server, String label) {
		int[] n = server.computeOnServer(s -> {
			ServerLevel level = (ServerLevel) player(s).level();
			int displays = 0;
			for (net.minecraft.world.entity.Entity e : level.getAllEntities()) {
				if (e.entityTags().contains(ZushiDisplay.TAG)) {
					displays++;
				}
			}
			int ko = 0;
			List<Husk> husks = level.getEntitiesOfClass(Husk.class, new AABB(cx - 30, cy - 5, cz - 30, cx + 30, cy + 20, cz + 30));
			for (Husk h : husks) {
				if (HakiKo.isKo(h)) {
					ko++;
				}
			}
			return new int[] {displays, ko, husks.size()};
		});
		System.out.println("[HaoshokuVisualTest] " + label + " : " + n[0] + " modèles 3D, " + n[1] + "/" + n[2] + " husks évanouis");
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
