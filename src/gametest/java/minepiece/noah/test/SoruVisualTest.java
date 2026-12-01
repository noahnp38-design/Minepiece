package minepiece.noah.test;

import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.soru.SoruAbilities;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.haki.HakiData;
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
 * Soru Soru no Mi en jeu : le joueur MANGE le fruit (clic droit maintenu), puis les 8 techniques sont lancées avec les
 * vraies touches (Z / X / C / V, N pour changer de kit) sur des cibles immobiles ; on relève leur vie pour vérifier les
 * dégâts. Ralenti (/tick rate) pour saisir chaque étape ; caméra fixe.
 *   ./gradlew runClientGameTest   (entrypoint minepiece.noah.test.SoruVisualTest dans src/gametest/resources/fabric.mod.json)
 *   captures : build/run/clientGameTest/screenshots, préfixe soru_
 */
public class SoruVisualTest implements FabricClientGameTest {
	private static final int OFFSET = 2600, W = 1600, H = 900;
	private static double cx, cy, cz;
	private static TestServerContext server;
	private static final String[] NAMES = {"heavenly_fire", "vague_flammes", "charge_solaire", "soleil_ardent", "nuage_zeus", "thunder_lance",
			"zeus_breeze", "raitei"};
	private static final int[] KEYS = {InputConstants.KEY_Z, InputConstants.KEY_X, InputConstants.KEY_C, InputConstants.KEY_V};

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
			server.runCommand("give @a minepiece:soru_soru_no_mi");
			server.runCommand("effect give @a hunger 2 255 true");
			ctx.waitTicks(10);
			ctx.runOnClient(c -> c.player.getInventory().setSelectedSlot(0));
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.waitTicks(10);
			ctx.takeScreenshot(TestScreenshotOptions.of("soru_00_fruit_en_main"));
			ctx.getInput().holdMouse(InputConstants.MOUSE_BUTTON_RIGHT);
			ctx.waitTicks(30);
			ctx.takeScreenshot(TestScreenshotOptions.of("soru_01_mange"));
			ctx.waitTicks(45);
			ctx.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_RIGHT);
			ctx.waitTicks(10);
			server.runOnServer(s -> System.out.println("[SoruTest] fruit apres repas = " + player(s).getAttached(ModAttachments.FRUIT)));
			ctx.takeScreenshot(TestScreenshotOptions.of("soru_02_hud_prometheus"));

			// ---- 2. homies au repos : vue de face (Zeus à gauche du joueur, Prometheus à droite), puis gros plans
			ctx.getInput().pressKey(InputConstants.KEY_F1);
			TestCamera.lookAt(cx + 0.6, cy + 2.4, cz + 3.6, cx, cy + 1.9, cz);
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			ctx.waitTicks(30);
			ctx.takeScreenshot(TestScreenshotOptions.of("soru_03_homies_face"));
			TestCamera.lookAt(cx + 1.3, cy + 2.7, cz + 2.4, cx + 1.15, cy + 2.55, cz);
			ctx.waitTicks(10);
			ctx.takeScreenshot(TestScreenshotOptions.of("soru_03_zeus_gros_plan"));
			TestCamera.lookAt(cx - 1.3, cy + 2.7, cz + 2.4, cx - 1.15, cy + 2.5, cz);
			ctx.waitTicks(10);
			ctx.takeScreenshot(TestScreenshotOptions.of("soru_03_prometheus_gros_plan"));
			// animations au repos (flottement, clignement, rire, rayons qui tournent) : une image toutes les 5 ticks
			TestCamera.lookAt(cx, cy + 2.6, cz + 3.4, cx, cy + 2.5, cz);
			for (int i = 0; i < 12; i++) {
				ctx.waitTicks(5);
				ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "soru_05_anim_%02d", i)));
			}
			// animation d'attaque vue de face (bouche grande ouverte) : R passe au kit Zeus (Zeus se charge), puis revient
			// au kit Prometheus (Prometheus rugit)
			ctx.getInput().pressKey(InputConstants.KEY_R);
			ctx.waitTicks(5);
			ctx.takeScreenshot(TestScreenshotOptions.of("soru_06_zeus_attaque_face"));
			ctx.waitTicks(30);
			ctx.getInput().pressKey(InputConstants.KEY_R);
			ctx.waitTicks(4);
			ctx.takeScreenshot(TestScreenshotOptions.of("soru_06_prometheus_attaque_face"));
			ctx.waitTicks(20);
			TestCamera.lookAt(cx + 4.5, cy + 3.0, cz - 3.5, cx, cy + 1.8, cz + 1.0);
			ctx.waitTicks(15);
			ctx.takeScreenshot(TestScreenshotOptions.of("soru_04_homies_dos"));

			// ---- 3. kit Prometheus (vraies touches)
			for (int slot = 0; slot < 4; slot++) attack(ctx, slot, false);

			// ---- 4. touche R : kit Zeus
			TestCamera.active = false;
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.getInput().pressKey(InputConstants.KEY_F1);
			ctx.waitTicks(5);
			ctx.getInput().pressKey(InputConstants.KEY_R);
			ctx.waitTicks(10);
			server.runOnServer(s -> System.out.println("[SoruTest] kit apres R = " + SoruAbilities.kit(player(s))));
			ctx.takeScreenshot(TestScreenshotOptions.of("soru_20_hud_zeus"));
			ctx.getInput().pressKey(InputConstants.KEY_F1);

			// ---- 5. kit Zeus (vraies touches)
			for (int slot = 4; slot < 8; slot++) attack(ctx, slot, false);
			server.runOnServer(s -> HakiData.setFlag(player(s), HakiData.F_ARM, false));
		}
	}

	/** Une technique lancée par sa vraie touche : cibles replacées, ralenti, série de captures, vie des cibles relevée. */
	/**
	 * W du kit Zeus (Nuage de Zeus) avec les vraies touches : W (Z) pour monter, Saut pour s'élever, Avancer pour filer
	 * au-dessus de trois cibles (le nuage les électrocute), vue de face en vol stationnaire, W pour descendre.
	 */
	private static void ride(ClientGameTestContext ctx) {
		server.runCommand("kill @e[type=minecraft:husk]");
		ctx.waitTicks(2);
		for (int i = 0; i < 3; i++) {
			server.runCommand(String.format(Locale.ROOT,
					"summon minecraft:husk %.2f %.2f %.2f {NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[180f,0f],"
							+ "attributes:[{id:\"minecraft:max_health\",base:500}],Health:500f}", cx + (i - 1) * 0.6, cy, cz + 7 + i * 4.0));
		}
		server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
		place(10.0F);
		ctx.waitTicks(10);
		TestCamera.lookAt(cx + 13.0, cy + 5.0, cz + 4.0, cx, cy + 2.2, cz + 9.0);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.waitTicks(5);
		ctx.getInput().pressKey(InputConstants.KEY_Z);            // W (AZERTY) : monter sur Zeus
		ctx.waitTicks(6);
		ctx.takeScreenshot(TestScreenshotOptions.of("soru_14_nuage_zeus_00_monte"));
		server.runOnServer(s -> System.out.println("[SoruTest] monté sur Zeus = " + SoruAbilities.riding(player(s))));
		ctx.getInput().holdKey(o -> o.keyJump);                   // s'élever un peu
		ctx.waitTicks(4);
		ctx.getInput().releaseKey(o -> o.keyJump);
		ctx.waitTicks(4);
		ctx.takeScreenshot(TestScreenshotOptions.of("soru_14_nuage_zeus_01_monte"));
		ctx.getInput().holdKey(o -> o.keyUp);                     // avancer : survole les cibles
		for (int i = 0; i < 6; i++) {
			ctx.waitTicks(4);
			ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "soru_14_nuage_zeus_%02d_vol", 2 + i)));
		}
		ctx.getInput().releaseKey(o -> o.keyUp);
		ctx.waitTicks(15);
		// vue de face (Zeus et le joueur monté), puis vue de la caméra du jeu (derrière le joueur)
		net.minecraft.world.phys.Vec3 pp = ctx.computeOnClient(mc -> mc.player.position());
		TestCamera.lookAt(pp.x + 2.5, pp.y + 1.5, pp.z + 6.0, pp.x, pp.y - 0.3, pp.z);
		ctx.waitTicks(4);
		ctx.takeScreenshot(TestScreenshotOptions.of("soru_14_nuage_zeus_08_face"));
		TestCamera.lookAt(pp.x + 4.5, pp.y + 0.9, pp.z + 0.5, pp.x, pp.y - 0.2, pp.z);
		ctx.waitTicks(4);
		ctx.takeScreenshot(TestScreenshotOptions.of("soru_14_nuage_zeus_08_cote"));
		TestCamera.active = false;
		ctx.waitTicks(4);
		ctx.takeScreenshot(TestScreenshotOptions.of("soru_14_nuage_zeus_09_derriere"));
		server.runOnServer(s -> System.out.println(String.format(Locale.ROOT, "[SoruTest] en vol : y = %.2f (sol %.2f), z = %.2f",
				player(s).getY(), cy, player(s).getZ() - cz)));
		ctx.getInput().pressKey(InputConstants.KEY_Z);            // W : descendre de Zeus
		ctx.waitTicks(6);
		ctx.takeScreenshot(TestScreenshotOptions.of("soru_14_nuage_zeus_10_descend"));
		server.runOnServer(s -> System.out.println("[SoruTest] après W : monté = " + SoruAbilities.riding(player(s))));
		ctx.waitTicks(50);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			StringBuilder sb = new StringBuilder(String.format(Locale.ROOT, "[SoruTest] nuage_zeus : vie du joueur %.1f, vie des cibles =", p.getHealth()));
			for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, new AABB(cx - 30, cy - 5, cz - 30, cx + 30, cy + 20, cz + 40),
					e -> e != p)) {
				sb.append(String.format(Locale.ROOT, " %.1f", e.getHealth()));
			}
			System.out.println(sb);
		});
	}

	private static void attack(ClientGameTestContext ctx, int slot, boolean haki) {
		if (slot == 4) {
			ride(ctx);
			return;
		}
		double dist = switch (slot) {
			case 0 -> 11.0;
			case 1, 2 -> 8.0;
			case 3 -> 11.0;
			case 4 -> 9.0;
			case 5 -> 10.0;
			case 6 -> 7.0;
			default -> 10.0;
		};
		server.runCommand("kill @e[type=minecraft:husk]");
		ctx.waitTicks(2);
		server.runCommand("kill @e[type=minecraft:item]");
		for (int i = -1; i <= 1; i++) {
			double tx = cx + i * (slot == 6 || slot == 7 ? 4.0 : slot == 3 ? 3.0 : 1.8), tz = cz + dist + Math.abs(i) * (slot == 6 ? 3.0 : 0.6);
			server.runCommand(String.format(Locale.ROOT,
					"summon minecraft:husk %.2f %.2f %.2f {NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[180f,0f],"
							+ "attributes:[{id:\"minecraft:max_health\",base:500}],Health:500f}", tx, cy, tz));
		}
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			FruitAbilities.resetCooldowns(p);
			HakiData.setMastery(p, HakiData.ARM, 3);
			boolean was = HakiData.has(p, HakiData.F_ARM);
			HakiData.setFlag(p, HakiData.F_ARM, haki);
			if (was != haki) {
				p.setAttached(ModAttachments.HAKI_ARM_TIME, p.level().getGameTime() - 200);
			}
			p.setAttached(ModAttachments.HAKI_ENERGY, 100.0F);
		});
		place(slot == 0 || slot == 4 ? 4.0F : slot == 5 ? 8.0F : 6.0F);
		ctx.waitTicks(haki ? 30 : 12);
		if (slot == 3) TestCamera.lookAt(cx - 9.0, cy + 8.0, cz - 1.0, cx + 1.0, cy + 2.0, cz + 7.0);
		else if (slot == 7) TestCamera.lookAt(cx + 24.0, cy + 9.0, cz - 12.0, cx, cy + 7.0, cz + 6.0);
		else if (slot == 4) TestCamera.lookAt(cx + 10.0, cy + 5.0, cz - 4.0, cx, cy + 3.5, cz + 6.0);
		else TestCamera.lookAt(cx + 8.0, cy + 4.0, cz - 5.0, cx, cy + 1.5, cz + dist * 0.6);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.waitTicks(5);
		server.runCommand("tick rate 7");
		ctx.waitTicks(2);
		String base = "soru_" + (slot < 4 ? "1" : "3") + slot + "_" + NAMES[slot] + (haki ? "_haki" : "");
		if (slot == 3) {
			sunBeam(ctx, base);
		} else {
			ctx.getInput().pressKey(KEYS[slot % 4]);
			int shots = switch (slot) {
				case 0 -> 14;
				case 1 -> 10;
				case 7 -> 18;
				default -> 12;
			};
			int gap = slot == 7 ? 7 : 3;
			for (int i = 0; i < shots; i++) {
				ctx.waitTicks(gap);
				ctx.takeScreenshot(TestScreenshotOptions.of(base + String.format(Locale.ROOT, "_%02d", i)));
			}
		}
		server.runCommand("tick rate 20");
		ctx.waitTicks(slot == 3 || slot == 7 ? 60 : 40);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			StringBuilder sb = new StringBuilder("[SoruTest] " + NAMES[slot] + (haki ? " (haki)" : "") + " : vie des cibles =");
			for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, new AABB(cx - 30, cy - 5, cz - 30, cx + 30, cy + 20, cz + 40),
					e -> e != p)) {
				sb.append(String.format(Locale.ROOT, " %.1f", e.getHealth()));
			}
			System.out.println(sb);
		});
	}

	/**
	 * V Soleil Ardent : vraie touche V MAINTENUE ; pendant le laser, le viseur balaie les cibles de gauche à droite (le laser
	 * doit suivre), puis V est relâchée (le laser s'éteint, dernière explosion).
	 */
	private static void sunBeam(ClientGameTestContext ctx, String base) {
		setYaw(ctx, 16.0F);
		ctx.getInput().holdKey(InputConstants.KEY_V);
		int shot = 0;
		for (int i = 0; i < 2; i++) {   // charge
			ctx.waitTicks(6);
			ctx.takeScreenshot(TestScreenshotOptions.of(base + String.format(Locale.ROOT, "_%02d_charge", shot++)));
		}
		ctx.waitTicks(5);
		for (int i = 0; i < 12; i++) {   // laser : balayage du viseur de +16° (ouest) à -16° (est)
			setYaw(ctx, 16.0F - 32.0F * i / 11.0F);
			ctx.waitTicks(3);
			ctx.takeScreenshot(TestScreenshotOptions.of(base + String.format(Locale.ROOT, "_%02d_laser", shot++)));
			if (i == 4 || i == 8) {
				// vue du joueur (première personne), comme en jeu
				TestCamera.active = false;
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
				ctx.waitTicks(1);
				ctx.takeScreenshot(TestScreenshotOptions.of(base + String.format(Locale.ROOT, "_%02d_premiere_personne", shot++)));
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
				TestCamera.active = true;
			}
		}
		server.runOnServer(s -> System.out.println(String.format(Locale.ROOT, "[SoruTest] soleil_ardent : V maintenue, viseur y = %.1f",
				player(s).getYRot())));
		ctx.getInput().releaseKey(InputConstants.KEY_V);
		for (int i = 0; i < 4; i++) {   // relâché : le laser s'éteint
			ctx.waitTicks(3);
			ctx.takeScreenshot(TestScreenshotOptions.of(base + String.format(Locale.ROOT, "_%02d_fin", shot++)));
		}
		setYaw(ctx, 0.0F);
	}

	/** Oriente le joueur (côté client : le serveur reçoit la rotation comme en jeu). */
	private static void setYaw(ClientGameTestContext ctx, float yaw) {
		ctx.runOnClient(mc -> {
			mc.player.setYRot(yaw);
			mc.player.setYHeadRot(yaw);
			mc.player.yRotO = yaw;
		});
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
