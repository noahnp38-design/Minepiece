package minepiece.noah.test;

import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.buki.BukiAbilities;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * Buki Buki no Mi en jeu : le joueur MANGE le fruit (clic droit maintenu), puis les 4 techniques avec les vraies touches
 * (W = Z en AZERTY, X maintenue puis relâchée, C, V) sur des cibles immobiles. Vie des cibles et du joueur dans le log.
 *   ./gradlew runClientGameTest   (entrypoint minepiece.noah.test.BukiVisualTest dans src/gametest/resources/fabric.mod.json)
 *   captures : build/run/clientGameTest/screenshots, préfixe buki_
 */
public class BukiVisualTest implements FabricClientGameTest {
	private static final int OFFSET = 3600, W = 1600, H = 900;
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
			server.runCommand("clear @a");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				int x = p.getBlockX() + OFFSET, z = p.getBlockZ();
				for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) level.getChunk((x >> 4) + dx, (z >> 4) + dz);
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				for (int dx = -24; dx <= 24; dx++)
					for (int dz = -16; dz <= 36; dz++) {
						for (int dy = 0; dy < 26; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), 2);
						for (int dy = -3; dy < 0; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
					}
				// un mur au fond : le missile s'y écrase s'il manque les cibles
				for (int dx = -24; dx <= 24; dx++) for (int dy = 0; dy < 10; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + 36),
						Blocks.STONE_BRICKS.defaultBlockState(), 2);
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
			server.runCommand("give @a minepiece:buki_buki_no_mi");
			server.runCommand("effect give @a hunger 2 255 true");
			ctx.waitTicks(10);
			ctx.runOnClient(c -> c.player.getInventory().setSelectedSlot(0));
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.waitTicks(10);
			ctx.takeScreenshot(TestScreenshotOptions.of("buki_00_fruit_en_main"));
			ctx.getInput().holdMouse(InputConstants.MOUSE_BUTTON_RIGHT);
			ctx.waitTicks(30);
			ctx.takeScreenshot(TestScreenshotOptions.of("buki_01_mange"));
			ctx.waitTicks(45);
			ctx.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_RIGHT);
			ctx.waitTicks(10);
			server.runOnServer(s -> System.out.println("[BukiTest] fruit apres repas = " + player(s).getAttached(ModAttachments.FRUIT)));
			ctx.takeScreenshot(TestScreenshotOptions.of("buki_02_hud"));
			server.runCommand("effect give @a resistance infinite 4 true");

			// ---- 2. les 4 techniques (vraies touches)
			ctx.getInput().pressKey(InputConstants.KEY_F1);
			revolver(ctx);
			gatling(ctx);
			espada(ctx);
			missile(ctx);

			// ---- 3. le HUD après les quatre techniques (recharges en cours)
			TestCamera.active = false;
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.getInput().pressKey(InputConstants.KEY_F1);
			ctx.waitTicks(4);
			ctx.takeScreenshot(TestScreenshotOptions.of("buki_50_hud_recharges"));
			ctx.waitTicks(10);

			// ---- 4. Haki de l'Armement (vraie touche J) : armes noires, balles et onde noires, dégâts plus forts
			ctx.getInput().pressKey(InputConstants.KEY_F1);
			haki(ctx);
		}
	}

	/** Réserve de Haki pleine (comme SupaVisualTest) : l'Armement ne s'éteint pas pendant les prises de vue. */
	private static void refillHaki() {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.setAttached(ModAttachments.HAKI_ENERGY, 100.0F);
			try {
				var energy = minepiece.noah.haki.HakiManager.class.getDeclaredField("ENERGY");
				energy.setAccessible(true);
				((java.util.Map<?, ?>) energy.get(null)).remove(p.getUUID());
			} catch (ReflectiveOperationException e) {
				System.out.println("[BukiTest] reserve de Haki non remise a zero : " + e);
			}
		});
	}

	/**
	 * Haki : l'Armement est éveillé puis activé avec la vraie touche J ; les 4 techniques sont relancées (armes recouvertes
	 * de noir, balles noires, onde noire) ; puis l'imprégnation du Haki des Rois (reflets rouges).
	 */
	private static void haki(ClientGameTestContext ctx) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			minepiece.noah.haki.HakiData.setMastery(p, minepiece.noah.haki.HakiData.ARM, 3);
			FruitAbilities.resetCooldowns(p);
		});
		refillHaki();
		place(0.0F);
		TestCamera.active = false;
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		ctx.waitTicks(5);
		ctx.getInput().pressKey(InputConstants.KEY_J);
		ctx.waitTicks(45);
		server.runOnServer(s -> System.out.println("[BukiTest] Haki de l'Armement apres J = "
				+ minepiece.noah.haki.HakiData.has(player(s), minepiece.noah.haki.HakiData.F_ARM)));
		// W
		refillHaki();
		targets(9.0);
		place(0.0F);
		ctx.waitTicks(5);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		TestCamera.lookAt(cx + 3.4, cy + 2.0, cz + 2.4, cx - 0.2, cy + 1.3, cz + 1.6);
		ctx.waitTicks(3);
		server.runCommand("tick rate 5");
		ctx.waitTicks(2);
		ctx.getInput().pressKey(InputConstants.KEY_Z);
		for (int i = 0; i < 8; i++) {
			ctx.waitTicks(2);
			ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "buki_60_haki_revolver_arm_%02d", i)));
		}
		server.runCommand("tick rate 20");
		ctx.waitTicks(20);
		report("buki_60_haki_revolver_arm");
		// X
		refillHaki();
		targets(10.0, 10.0, 10.0);
		place(0.0F);
		ctx.waitTicks(5);
		TestCamera.lookAt(cx + 3.0, cy + 1.6, cz + 0.8, cx, cy + 0.8, cz + 2.0);
		ctx.getInput().holdKey(InputConstants.KEY_X);
		for (int i = 0; i < 8; i++) {
			ctx.waitTicks(3);
			ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "buki_61_haki_gatling_%02d", i)));
		}
		ctx.getInput().releaseKey(InputConstants.KEY_X);
		ctx.waitTicks(20);
		report("buki_61_haki_gatling");
		// C
		refillHaki();
		targets(4.0, 7.5, 12.0);
		place(0.0F);
		ctx.waitTicks(5);
		TestCamera.lookAt(cx + 13.0, cy + 4.5, cz + 3.0, cx, cy + 3.0, cz + 4.5);
		ctx.waitTicks(2);
		server.runCommand("tick rate 6");
		ctx.waitTicks(2);
		ctx.getInput().pressKey(InputConstants.KEY_C);
		for (int i = 0; i < 12; i++) {
			ctx.waitTicks(2);
			ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "buki_62_haki_espada_girl_%02d", i)));
		}
		server.runCommand("tick rate 20");
		ctx.waitTicks(30);
		report("buki_62_haki_espada_girl");
		// V
		refillHaki();
		targets(16.0, 16.0, 16.0);
		place(-2.0F);
		ctx.waitTicks(5);
		TestCamera.lookAt(cx + 6.0, cy + 2.4, cz + 1.0, cx, cy + 1.2, cz + 4.0);
		ctx.waitTicks(2);
		server.runCommand("tick rate 4");
		ctx.waitTicks(2);
		ctx.getInput().pressKey(InputConstants.KEY_V);
		for (int i = 0; i < 6; i++) {
			ctx.waitTicks(2);
			ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "buki_63_haki_missile_girl_%02d", i)));
		}
		server.runCommand("tick rate 20");
		ctx.waitTicks(60);
		report("buki_63_haki_missile_girl");
		// imprégnation du Haki des Rois : reflets et contour rouges
		refillHaki();
		server.runOnServer(s -> {
			minepiece.noah.haki.HakiData.setFlag(player(s), minepiece.noah.haki.HakiData.F_INFUSE, true);
			FruitAbilities.resetCooldowns(player(s));
		});
		targets(4.0, 7.5, 12.0);
		place(0.0F);
		ctx.waitTicks(5);
		TestCamera.lookAt(cx + 4.5, cy + 3.5, cz + 7.5, cx, cy + 3.2, cz);
		ctx.waitTicks(2);
		server.runCommand("tick rate 4");
		ctx.waitTicks(2);
		ctx.getInput().pressKey(InputConstants.KEY_C);
		ctx.waitTicks(9);
		ctx.takeScreenshot(TestScreenshotOptions.of("buki_64_haki_rois_espada_girl"));
		server.runCommand("tick rate 20");
		ctx.waitTicks(40);
		report("buki_64_haki_rois_espada_girl");
		server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
		targets(9.0);
		place(0.0F);
		TestCamera.lookAt(cx + 3.4, cy + 2.0, cz + 2.4, cx - 0.2, cy + 1.3, cz + 1.6);
		ctx.waitTicks(3);
		server.runCommand("tick rate 5");
		ctx.waitTicks(2);
		ctx.getInput().pressKey(InputConstants.KEY_Z);
		ctx.waitTicks(10);
		ctx.takeScreenshot(TestScreenshotOptions.of("buki_65_haki_rois_revolver_arm"));
		server.runCommand("tick rate 20");
		ctx.waitTicks(20);
		report("buki_65_haki_rois_revolver_arm");
		server.runOnServer(s -> minepiece.noah.haki.HakiData.setFlag(player(s), minepiece.noah.haki.HakiData.F_INFUSE, false));
		// J : l'Armement relâché
		TestCamera.active = false;
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		ctx.getInput().pressKey(InputConstants.KEY_J);
		ctx.waitTicks(10);
	}

	private static void targets(double... dists) {
		server.runCommand("kill @e[type=minecraft:vindicator]");
		server.runCommand("kill @e[type=minecraft:item]");
		for (int i = 0; i < dists.length; i++) {
			double side = dists.length == 3 && dists[0] == dists[1] ? (i - 1) * 2.4 : 0;
			server.runCommand(String.format(Locale.ROOT,
					"summon minecraft:vindicator %.2f %.2f %.2f {NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[180f,0f],"
							+ "attributes:[{id:\"minecraft:max_health\",base:500}],Health:500f}", cx + side, cy, cz + dists[i]));
		}
		server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
	}

	private static void report(String name) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			StringBuilder sb = new StringBuilder("[BukiTest] " + name + " : vie des cibles =");
			for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, new AABB(cx - 30, cy - 5, cz - 30, cx + 30, cy + 20, cz + 40),
					e -> e != p)) {
				sb.append(String.format(Locale.ROOT, " %.1f (z+%.1f)%s", e.getHealth(), e.getZ() - cz, e.isOnFire() ? "(feu)" : ""));
			}
			sb.append(String.format(Locale.ROOT, " | joueur %.1f / %.1f, action %d", p.getHealth(), p.getMaxHealth(), BukiAbilities.action(p)));
			System.out.println(sb);
		});
	}

	/** W Revolver Arm (vraie touche Z en AZERTY) : la transformation du bras de près image par image, vue de côté au ralenti, puis à la 1re personne. */
	private static void revolver(ClientGameTestContext ctx) {
		targets(9.0);
		place(0.0F);
		ctx.waitTicks(10);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		// la Buki-morphose du bras, de près, image par image (masse blanche et rubans, puis le revolver se solidifie)
		TestCamera.lookAt(cx + 2.6, cy + 2.0, cz + 1.9, cx - 0.2, cy + 1.35, cz + 0.9);
		ctx.waitTicks(5);
		server.runCommand("tick rate 4");
		ctx.waitTicks(2);
		ctx.getInput().pressKey(InputConstants.KEY_Z);
		for (int i = 0; i < 14; i++) {
			ctx.waitTicks(1);
			ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "buki_09_revolver_arm_morphose_%02d", i)));
		}
		server.runCommand("tick rate 20");
		ctx.waitTicks(30);
		report("buki_09_revolver_arm_morphose");
		// le tir, vu de côté au ralenti
		server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
		TestCamera.lookAt(cx + 5.5, cy + 1.8, cz + 2.6, cx, cy + 1.1, cz + 3.2);
		ctx.waitTicks(5);
		server.runCommand("tick rate 5");
		ctx.waitTicks(2);
		ctx.getInput().pressKey(InputConstants.KEY_Z);
		for (int i = 0; i < 12; i++) {
			ctx.waitTicks(2);
			ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "buki_10_revolver_arm_%02d", i)));
		}
		server.runCommand("tick rate 20");
		ctx.waitTicks(20);
		report("buki_10_revolver_arm");
		// 1re personne : le bras droit disparaît et devient le revolver (interface visible : F1 cache aussi la main)
		server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
		TestCamera.active = false;
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		ctx.getInput().pressKey(InputConstants.KEY_F1);
		ctx.waitTicks(8);
		ctx.takeScreenshot(TestScreenshotOptions.of("buki_11_revolver_arm_1re_personne_avant"));
		server.runCommand("tick rate 4");
		ctx.waitTicks(2);
		ctx.getInput().pressKey(InputConstants.KEY_Z);
		for (int i = 0; i < 12; i++) {
			ctx.waitTicks(1);
			ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "buki_11_revolver_arm_1re_personne_%02d", i)));
		}
		server.runCommand("tick rate 20");
		ctx.waitTicks(14);
		ctx.takeScreenshot(TestScreenshotOptions.of("buki_11_revolver_arm_1re_personne_apres"));
		ctx.getInput().pressKey(InputConstants.KEY_F1);
		ctx.waitTicks(6);
		report("buki_11_revolver_arm_1re_personne");
	}

	/** X Gatling Girl : vraie touche X MAINTENUE (rafale), vues de côté, de face, à la 1re personne, puis relâchée. */
	private static void gatling(ClientGameTestContext ctx) {
		targets(10.0, 10.0, 10.0);
		place(0.0F);
		ctx.waitTicks(10);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		TestCamera.lookAt(cx + 5.0, cy + 1.8, cz + 1.0, cx, cy + 0.9, cz + 3.5);
		ctx.waitTicks(5);
		ctx.getInput().holdKey(InputConstants.KEY_X);
		for (int i = 0; i < 8; i++) {
			ctx.waitTicks(2);
			ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "buki_20_gatling_cote_%02d", i)));
		}
		TestCamera.lookAt(cx + 2.2, cy + 1.6, cz + 4.2, cx, cy + 0.8, cz);
		ctx.waitTicks(3);
		ctx.takeScreenshot(TestScreenshotOptions.of("buki_21_gatling_face"));
		TestCamera.lookAt(cx - 6.0, cy + 3.0, cz - 3.0, cx, cy + 1.0, cz + 6.0);
		ctx.waitTicks(3);
		ctx.takeScreenshot(TestScreenshotOptions.of("buki_22_gatling_dos"));
		TestCamera.active = false;
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		for (int i = 0; i < 3; i++) {
			ctx.waitTicks(3);
			ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "buki_23_gatling_1re_personne_%02d", i)));
		}
		ctx.getInput().releaseKey(InputConstants.KEY_X);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		TestCamera.lookAt(cx + 5.0, cy + 1.8, cz + 1.0, cx, cy + 0.9, cz + 3.5);
		for (int i = 0; i < 4; i++) {
			ctx.waitTicks(3);
			ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "buki_24_gatling_arret_%02d", i)));
		}
		ctx.waitTicks(10);
		report("buki_20_gatling");
	}

	/** C Espada Girl : vraie touche C ; l'épée pousse, se dresse, s'abat, l'onde file ; vues de côté et de face. */
	private static void espada(ClientGameTestContext ctx) {
		targets(4.0, 7.5, 12.0);
		place(0.0F);
		ctx.waitTicks(10);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		TestCamera.lookAt(cx + 13.0, cy + 4.5, cz + 3.0, cx, cy + 3.0, cz + 4.5);
		ctx.waitTicks(5);
		server.runCommand("tick rate 6");
		ctx.waitTicks(2);
		ctx.getInput().pressKey(InputConstants.KEY_C);
		for (int i = 0; i < 18; i++) {
			ctx.waitTicks(2);
			ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "buki_30_espada_girl_%02d", i)));
		}
		server.runCommand("tick rate 20");
		ctx.waitTicks(30);
		report("buki_30_espada_girl");
		// la lame dressée, de face et de trois quarts (deuxième lancer)
		server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
		// lancée depuis la 1re personne : la caméra passe toute seule derrière le joueur
		TestCamera.active = false;
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		ctx.waitTicks(3);
		server.runCommand("tick rate 4");
		ctx.waitTicks(2);
		ctx.getInput().pressKey(InputConstants.KEY_C);
		ctx.waitTicks(5);
		ctx.takeScreenshot(TestScreenshotOptions.of("buki_31_espada_girl_camera_auto"));
		TestCamera.lookAt(cx + 4.5, cy + 3.5, cz + 7.5, cx, cy + 3.2, cz);
		ctx.waitTicks(1);
		ctx.takeScreenshot(TestScreenshotOptions.of("buki_32_espada_girl_lame_face"));
		TestCamera.lookAt(cx - 4.0, cy + 2.6, cz - 4.5, cx, cy + 3.2, cz + 0.5);
		ctx.waitTicks(1);
		ctx.takeScreenshot(TestScreenshotOptions.of("buki_33_espada_girl_lame_dos"));
		server.runCommand("tick rate 20");
		ctx.waitTicks(40);
		TestCamera.active = false;
		ctx.waitTicks(2);
		ctx.runOnClient(mc -> System.out.println("[BukiTest] camera apres Espada Girl = " + mc.options.getCameraType()));
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.waitTicks(30);
	}

	/** V Missile Girl : vraie touche V ; le joueur devient un missile, file vers les cibles, explose et se reforme. */
	private static void missile(ClientGameTestContext ctx) {
		targets(16.0, 16.0, 16.0);
		place(-2.0F);
		server.runOnServer(s -> System.out.println(String.format(Locale.ROOT, "[BukiTest] avant le missile : joueur %.1f", player(s).getHealth())));
		ctx.waitTicks(10);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		TestCamera.lookAt(cx + 14.0, cy + 4.0, cz + 6.0, cx, cy + 1.5, cz + 9.0);
		ctx.waitTicks(5);
		server.runCommand("tick rate 6");
		ctx.waitTicks(2);
		ctx.getInput().pressKey(InputConstants.KEY_V);
		for (int i = 0; i < 10; i++) {
			ctx.waitTicks(2);
			ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "buki_40_missile_girl_%02d", i)));
		}
		// le corps qui se reforme, de près (là où le missile a explosé)
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			System.out.println(String.format(Locale.ROOT, "[BukiTest] missile : action %d, joueur en z+%.1f", BukiAbilities.action(p), p.getZ() - cz));
			TestCamera.lookAt(p.getX() + 5.5, p.getY() + 2.2, p.getZ() - 3.0, p.getX(), p.getY() + 0.9, p.getZ());
		});
		for (int i = 10; i < 26; i++) {
			ctx.waitTicks(2);
			ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "buki_40_missile_girl_%02d", i)));
		}
		server.runCommand("tick rate 20");
		ctx.waitTicks(40);
		report("buki_40_missile_girl");
		server.runOnServer(s -> System.out.println(String.format(Locale.ROOT, "[BukiTest] apres le missile : joueur en z+%.1f, visible = %s",
				player(s).getZ() - cz, !player(s).isInvisible())));
		// gros plan du missile (deuxième lancer, vers le haut, caméra qui le suit de près)
		server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
		server.runCommand("kill @e[type=minecraft:vindicator]");
		place(-35.0F);
		ctx.waitTicks(10);
		server.runCommand("tick rate 3");
		ctx.waitTicks(2);
		ctx.getInput().pressKey(InputConstants.KEY_V);
		for (int i = 0; i < 6; i++) {
			ctx.waitTicks(2);
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				TestCamera.lookAt(p.getX() + 3.2, p.getY() + 1.6, p.getZ() - 1.2, p.getX(), p.getY() + 0.9, p.getZ() + 0.4);
			});
			ctx.waitTicks(1);
			ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "buki_41_missile_gros_plan_%02d", i)));
		}
		server.runCommand("tick rate 20");
		ctx.waitTicks(80);
		report("buki_41_missile_vers_le_ciel");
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
