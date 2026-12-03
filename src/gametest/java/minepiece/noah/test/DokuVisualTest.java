package minepiece.noah.test;

import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.doku.DokuAbilities;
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
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * Doku Doku no Mi en jeu : le joueur MANGE le fruit (clic droit maintenu), passif vérifié (le poison ne prend pas), puis
 * les 4 techniques avec les vraies touches (W = Z, X, C maintenue puis relâchée, V) sur des cibles immobiles ; ensuite W,
 * X et C pendant le Venom Demon (poison rouge), et V pour reprendre la forme normale. Vie et poison des cibles dans le log.
 *   ./gradlew runClientGameTest   (entrypoint minepiece.noah.test.DokuVisualTest dans src/gametest/resources/fabric.mod.json)
 *   captures : build/run/clientGameTest/screenshots, préfixe doku_
 */
public class DokuVisualTest implements FabricClientGameTest {
	private static final int OFFSET = 3400, W = 1600, H = 900;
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
			server.runCommand("effect give @a resistance infinite 4 true");
			server.runCommand("clear @a");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				int x = p.getBlockX() + OFFSET, z = p.getBlockZ();
				for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) level.getChunk((x >> 4) + dx, (z >> 4) + dz);
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				for (int dx = -24; dx <= 24; dx++)
					for (int dz = -16; dz <= 34; dz++) {
						for (int dy = 0; dy < 26; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), 2);
						for (int dy = -3; dy < 0; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
					}
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				p.removeAttached(ModAttachments.FRUIT);
				p.setAttached(ModAttachments.LEVEL, new minepiece.noah.data.PlayerLevel(20, 0));
			});
			place(0.0F);
			ctx.waitTicks(20);
			ctx.runOnClient(mc -> mc.options.fov().set(70));
			ctx.getInput().resizeWindow(W, H);

			// ---- 1. manger le fruit (vrai clic droit maintenu, interface visible)
			server.runCommand("give @a minepiece:doku_doku_no_mi");
			server.runCommand("effect give @a hunger 2 255 true");
			ctx.waitTicks(10);
			ctx.runOnClient(c -> c.player.getInventory().setSelectedSlot(0));
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.waitTicks(10);
			ctx.takeScreenshot(TestScreenshotOptions.of("doku_00_fruit_en_main"));
			ctx.getInput().holdMouse(InputConstants.MOUSE_BUTTON_RIGHT);
			ctx.waitTicks(30);
			ctx.takeScreenshot(TestScreenshotOptions.of("doku_01_mange"));
			ctx.waitTicks(45);
			ctx.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_RIGHT);
			ctx.waitTicks(10);
			server.runOnServer(s -> System.out.println("[DokuTest] fruit apres repas = " + player(s).getAttached(ModAttachments.FRUIT)));
			ctx.takeScreenshot(TestScreenshotOptions.of("doku_02_hud"));

			// ---- 2. passif : le poison et le wither ne prennent pas
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.addEffect(new MobEffectInstance(MobEffects.POISON, 200, 1));
				p.addEffect(new MobEffectInstance(MobEffects.WITHER, 200, 1));
				System.out.println("[DokuTest] passif : poison = " + p.hasEffect(MobEffects.POISON) + ", wither = " + p.hasEffect(MobEffects.WITHER));
			});

			// ---- 3. les 4 techniques (vraies touches)
			ctx.getInput().pressKey(InputConstants.KEY_F1);
			chloro(ctx, "doku_10_chloro_ball");
			breath(ctx, "doku_11_souffle");
			hydra(ctx, "doku_12_hydra", 0.0);
			hydraTwo(ctx);
			demon(ctx);
			// ---- 4. pendant le Venom Demon : les attaques passent au rouge
			chloro(ctx, "doku_20_chloro_ball_rouge");
			breath(ctx, "doku_21_souffle_rouge");
			hydra(ctx, "doku_22_hydra_rouge", 6.0);
			// HUD rouge en vue normale
			TestCamera.active = false;
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.getInput().pressKey(InputConstants.KEY_F1);
			ctx.waitTicks(4);
			ctx.takeScreenshot(TestScreenshotOptions.of("doku_23_hud_venom_demon"));
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			ctx.waitTicks(4);
			ctx.takeScreenshot(TestScreenshotOptions.of("doku_24_venom_demon_vue_de_dos"));
			ctx.getInput().pressKey(InputConstants.KEY_F1);
			// ---- 5. V : fin de la transformation
			TestCamera.lookAt(cx + 3.0, cy + 6.5, cz + 21.0, cx, cy + 6.0, cz);
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			ctx.waitTicks(4);
			ctx.getInput().pressKey(InputConstants.KEY_V);
			for (int i = 0; i < 4; i++) {
				ctx.waitTicks(4);
				ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "doku_30_fin_demon_%02d", i)));
			}
			server.runOnServer(s -> System.out.println("[DokuTest] apres le 2e V : demon = " + DokuAbilities.isDemon(player(s))));
			ctx.waitTicks(20);
		}
	}

	private static void targets(double dist, double spread) {
		server.runCommand("kill @e[type=minecraft:vindicator]");
		server.runCommand("kill @e[type=minecraft:item]");
		for (int i = -1; i <= 1; i++) {
			server.runCommand(String.format(Locale.ROOT,
					"summon minecraft:vindicator %.2f %.2f %.2f {NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[180f,0f],"
							+ "attributes:[{id:\"minecraft:max_health\",base:500}],Health:500f}", cx + i * spread, cy, cz + dist + Math.abs(i) * 0.6));
		}
		server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
	}

	private static void report(String name) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			StringBuilder sb = new StringBuilder("[DokuTest] " + name + " : vie des cibles =");
			for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, new AABB(cx - 30, cy - 5, cz - 30, cx + 30, cy + 20, cz + 40),
					e -> e != p)) {
				sb.append(String.format(Locale.ROOT, " %.1f%s%s", e.getHealth(), e.hasEffect(MobEffects.POISON) ? "(poison)" : "",
						e.hasEffect(MobEffects.WITHER) ? "(wither)" : ""));
			}
			System.out.println(sb);
		});
	}

	/** W Chloro Ball (vraie touche Z en AZERTY). */
	private static void chloro(ClientGameTestContext ctx, String base) {
		targets(11.0, 1.8);
		place(4.0F);
		ctx.waitTicks(10);
		TestCamera.lookAt(cx + 8.0, cy + 4.0, cz - 4.0, cx, cy + 1.5, cz + 6.5);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.waitTicks(5);
		server.runCommand("tick rate 7");
		ctx.waitTicks(2);
		ctx.getInput().pressKey(InputConstants.KEY_Z);
		for (int i = 0; i < 14; i++) {
			ctx.waitTicks(3);
			ctx.takeScreenshot(TestScreenshotOptions.of(base + String.format(Locale.ROOT, "_%02d", i)));
		}
		server.runCommand("tick rate 20");
		// la flaque bouillonne
		TestCamera.lookAt(cx + 3.5, cy + 2.6, cz + 7.0, cx, cy + 0.3, cz + 11.0);
		ctx.waitTicks(16);
		ctx.takeScreenshot(TestScreenshotOptions.of(base + "_flaque"));
		ctx.waitTicks(12);
		report(base);
	}

	/** X Souffle (vraie touche X). */
	private static void breath(ClientGameTestContext ctx, String base) {
		targets(8.0, 2.2);
		place(12.0F);
		ctx.waitTicks(10);
		TestCamera.lookAt(cx + 9.0, cy + 4.0, cz - 1.0, cx, cy + 1.2, cz + 5.5);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.waitTicks(5);
		server.runCommand("tick rate 7");
		ctx.waitTicks(2);
		ctx.getInput().pressKey(InputConstants.KEY_X);
		for (int i = 0; i < 14; i++) {
			ctx.waitTicks(4);
			ctx.takeScreenshot(TestScreenshotOptions.of(base + String.format(Locale.ROOT, "_%02d", i)));
		}
		server.runCommand("tick rate 20");
		ctx.waitTicks(20);
		TestCamera.lookAt(cx - 6.0, cy + 3.5, cz + 2.0, cx, cy + 0.8, cz + 7.5);
		ctx.waitTicks(4);
		ctx.takeScreenshot(TestScreenshotOptions.of(base + "_nuage"));
		ctx.waitTicks(25);
		report(base);
	}

	/**
	 * C Hydra : vraie touche C MAINTENUE (trois têtes sortent du dos et se dressent très haut), puis relâchée (elles
	 * mordent). up : hauteur en plus des têtes (Venom Demon), pour cadrer.
	 */
	private static void hydra(ClientGameTestContext ctx, String base, double up) {
		targets(10.0, 3.0);
		place(6.0F);
		ctx.waitTicks(10);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		TestCamera.lookAt(cx + 22.0 + up, cy + 10.0 + up, cz + 18.0 + up, cx, cy + 8.0 + up * 0.8, cz - 1.0 - up * 0.6);
		ctx.waitTicks(5);
		ctx.getInput().holdKey(InputConstants.KEY_C);
		int shot = 0;
		if (up == 0) {
			// sortie des têtes image par image (1 tick = 50 ms) : on en fait un GIF pour voir l'ondulation
			for (int i = 0; i < 26; i++) {
				ctx.waitTicks(1);
				ctx.takeScreenshot(TestScreenshotOptions.of(base + String.format(Locale.ROOT, "_sortie_%02d", i)));
			}
			// puis les têtes au repos, de près : elles ondulent, hochent, se penchent, claquent des mâchoires
			TestCamera.lookAt(cx + 11.0, cy + 13.0, cz + 13.0, cx, cy + 11.5, cz - 1.5);
			for (int i = 0; i < 24; i++) {
				ctx.waitTicks(1);
				ctx.takeScreenshot(TestScreenshotOptions.of(base + String.format(Locale.ROOT, "_repos_%02d", i)));
			}
		} else {
			for (int i = 0; i < 8; i++) {
				ctx.waitTicks(5);
				ctx.takeScreenshot(TestScreenshotOptions.of(base + String.format(Locale.ROOT, "_%02d_charge", shot++)));
			}
		}
		// gros plan sur une tête, vue de face, vue de dos, puis la caméra du jeu (troisième personne, derrière le joueur)
		TestCamera.lookAt(cx + 14.0 + up * 0.5, cy + 13.0 + up, cz + 8.0, cx + 7.0 + up * 0.2, cy + 11.0 + up, cz - 1.0 - up * 0.8);
		ctx.waitTicks(3);
		ctx.takeScreenshot(TestScreenshotOptions.of(base + String.format(Locale.ROOT, "_%02d_gros_plan", shot++)));
		TestCamera.lookAt(cx + 2.0, cy + 9.0 + up, cz + 24.0 + up, cx, cy + 9.0 + up * 0.9, cz);
		ctx.waitTicks(3);
		ctx.takeScreenshot(TestScreenshotOptions.of(base + String.format(Locale.ROOT, "_%02d_face", shot++)));
		TestCamera.lookAt(cx - 5.0, cy + 7.0 + up, cz - 22.0 - up, cx, cy + 8.0 + up * 0.8, cz + 1.0);
		ctx.waitTicks(3);
		ctx.takeScreenshot(TestScreenshotOptions.of(base + String.format(Locale.ROOT, "_%02d_dos", shot++)));
		TestCamera.active = false;
		ctx.waitTicks(3);
		ctx.takeScreenshot(TestScreenshotOptions.of(base + String.format(Locale.ROOT, "_%02d_camera_du_jeu", shot++)));
		// le joueur de près : corps teinté de violet pendant l'attaque (rouge corail pendant le Venom Demon)
		TestCamera.lookAt(cx + 1.6, cy + 1.9, cz + 4.2, cx, cy + 1.1, cz);
		ctx.waitTicks(2);
		ctx.takeScreenshot(TestScreenshotOptions.of(base + String.format(Locale.ROOT, "_%02d_joueur", shot++)));
		TestCamera.lookAt(cx + 24.0 + up, cy + 11.0 + up, cz - 4.0, cx, cy + 5.0 + up * 0.5, cz + 6.0);
		ctx.waitTicks(2);
		server.runCommand("tick rate 7");
		ctx.waitTicks(2);
		ctx.getInput().releaseKey(InputConstants.KEY_C);
		for (int i = 0; i < 12; i++) {
			ctx.waitTicks(3);
			ctx.takeScreenshot(TestScreenshotOptions.of(base + String.format(Locale.ROOT, "_%02d_morsure", shot++)));
		}
		server.runCommand("tick rate 20");
		ctx.waitTicks(40);
		report(base);
	}

	/** C Hydra relâchée tôt : deux têtes seulement (la 3e n'a pas eu le temps de sortir) ; le compteur s'affiche en jeu. */
	private static void hydraTwo(ClientGameTestContext ctx) {
		targets(10.0, 3.0);
		place(6.0F);
		ctx.waitTicks(10);
		TestCamera.active = false;
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		ctx.getInput().pressKey(InputConstants.KEY_F1);
		ctx.waitTicks(4);
		ctx.getInput().holdKey(InputConstants.KEY_C);
		ctx.waitTicks(20);
		ctx.takeScreenshot(TestScreenshotOptions.of("doku_12b_hydra_compteur"));
		ctx.getInput().pressKey(InputConstants.KEY_F1);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		TestCamera.lookAt(cx + 24.0, cy + 11.0, cz - 4.0, cx, cy + 5.0, cz + 6.0);
		ctx.waitTicks(1);
		ctx.takeScreenshot(TestScreenshotOptions.of("doku_12b_hydra_deux_tetes_00"));
		ctx.getInput().releaseKey(InputConstants.KEY_C);
		for (int i = 1; i <= 8; i++) {
			ctx.waitTicks(3);
			ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "doku_12b_hydra_deux_tetes_%02d", i)));
		}
		ctx.waitTicks(40);
		report("doku_12b_hydra_deux_tetes");
	}

	/** V Venom Demon : transformation (vraie touche V), puis vues de face, de côté et du joueur. */
	private static void demon(ClientGameTestContext ctx) {
		server.runCommand("kill @e[type=minecraft:vindicator]");
		place(0.0F);
		ctx.waitTicks(10);
		TestCamera.lookAt(cx + 3.0, cy + 6.5, cz + 21.0, cx, cy + 6.0, cz);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
		ctx.waitTicks(5);
		server.runCommand("tick rate 7");
		ctx.waitTicks(2);
		ctx.getInput().pressKey(InputConstants.KEY_V);
		for (int i = 0; i < 10; i++) {
			ctx.waitTicks(3);
			ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "doku_13_venom_demon_%02d", i)));
		}
		server.runCommand("tick rate 20");
		ctx.waitTicks(10);
		server.runOnServer(s -> System.out.println("[DokuTest] apres V : demon = " + DokuAbilities.isDemon(player(s))));
		TestCamera.lookAt(cx + 2.0, cy + 9.6, cz + 8.0, cx, cy + 8.8, cz - 0.5);
		ctx.waitTicks(4);
		ctx.takeScreenshot(TestScreenshotOptions.of("doku_14_venom_demon_tete"));
		// le joueur pris dans le bas de la robe, son corps devenu poison brillant
		TestCamera.lookAt(cx + 1.6, cy + 2.2, cz + 4.6, cx, cy + 1.2, cz);
		ctx.waitTicks(4);
		ctx.takeScreenshot(TestScreenshotOptions.of("doku_14_venom_demon_joueur"));
		TestCamera.lookAt(cx + 21.0, cy + 6.5, cz + 1.0, cx, cy + 6.0, cz + 1.5);
		ctx.waitTicks(4);
		ctx.takeScreenshot(TestScreenshotOptions.of("doku_14_venom_demon_cote"));
		for (int i = 0; i < 4; i++) {
			TestCamera.lookAt(cx + 19.0 * Math.sin(i * 0.4), cy + 6.5, cz + 19.0 * Math.cos(i * 0.4), cx, cy + 6.0, cz);
			ctx.waitTicks(6);
			ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "doku_15_venom_demon_anim_%02d", i)));
		}
		// le démon frappe du poing à chaque Chloro Ball (vraie touche W = Z en AZERTY), vu de face
		server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
		TestCamera.lookAt(cx + 9.0, cy + 5.5, cz + 18.0, cx, cy + 5.0, cz);
		ctx.waitTicks(3);
		server.runCommand("tick rate 7");
		ctx.waitTicks(2);
		ctx.getInput().pressKey(InputConstants.KEY_Z);
		for (int i = 0; i < 6; i++) {
			ctx.waitTicks(3);
			ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "doku_15_venom_demon_poing_%02d", i)));
		}
		server.runCommand("tick rate 20");
		ctx.waitTicks(5);
		server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
		TestCamera.active = false;
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		ctx.waitTicks(4);
		ctx.takeScreenshot(TestScreenshotOptions.of("doku_16_venom_demon_premiere_personne"));
	}

	/** Le joueur au point de départ, tourné vers le sud (les cibles). */
	private static void place(float pitch) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, pitch, true);
			p.setYHeadRot(0.0F);
			p.setDeltaMovement(0, 0, 0);
		});
	}

	private static ServerPlayer player(net.minecraft.server.MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
