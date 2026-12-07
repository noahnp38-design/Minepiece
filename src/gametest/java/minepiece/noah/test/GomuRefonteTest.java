package minepiece.noah.test;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.gomu.GomuAbilities;
import minepiece.noah.client.gomu.GomuDebug;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * Gomu Gomu no Mi (refonte) : les 8 techniques avec les vraies touches (W/Z, X maintenue, C, V), puis le passage en Gear
 * Second (B). Forme de base : Pistol, Gatling, Bazooka, Rocket ; Gear Second : Jet Pistol, Jet Gatling, Jet Bazooka, Red
 * Hawk. Chaque attaque est filmée image par image (monde figé, /tick step 1, deux images par tick) de côté, de dos
 * (3e personne du jeu) et à la 1re personne, contre des cibles immobiles de 500 PV ; le passage en Gear Second de côté, de
 * face et à la 1re personne ; deux prises avec le mode debug (/gomudebug). Le Rocket vise un mur à 16 blocs.
 * Images dans GOMU_REFONTE_DIR (par défaut gomu_refonte, dans build/run/clientGameTest) ; dégâts dans le log ([GomuRF]).
 */
public class GomuRefonteTest implements FabricClientGameTest {
	private static final int OFFSET = 5600, W = 1600, H = 900, VW = 960, VH = 540, SUB = 2;
	private static final Path OUT = Path.of(System.getenv().getOrDefault("GOMU_REFONTE_DIR", "gomu_refonte"));
	private static final Map<String, Integer> FRAMES = new HashMap<>();
	private static final int[] KEYS = {InputConstants.KEY_Z, InputConstants.KEY_X, InputConstants.KEY_C, InputConstants.KEY_V};
	/** Rocket : regard un peu relevé, vers le mur. */
	private static final float ROCKET_PITCH = -7.0F;
	private static double cx, cy, cz;
	private static TestServerContext server;
	/** Si non nul : seulement ces techniques (ex. « 9_red_hawk », ou plusieurs séparées par des virgules), avec des prises de plus. */
	static String only;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamerule show_advancement_messages false");
			server.runCommand("gamemode survival @a");
			server.runCommand("clear @a");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				int x = p.getBlockX() + OFFSET, z = p.getBlockZ();
				for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 3; dz++) level.getChunk((x >> 4) + dx, (z >> 4) + dz);
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				for (int dx = -24; dx <= 24; dx++)
					for (int dz = -16; dz <= 40; dz++) {
						for (int dy = 0; dy < 26; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), 2);
						for (int dy = -3; dy < 0; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
					}
				// mur du fond
				for (int dx = -24; dx <= 24; dx++)
					for (int dy = 0; dy < 10; dy++)
						for (int dz = 30; dz <= 31; dz++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.STONE_BRICKS.defaultBlockState(), 2);
				// mur du Rocket (16 blocs devant)
				for (int dx = -4; dx <= 4; dx++)
					for (int dy = 0; dy < 8; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + 16), Blocks.STONE_BRICKS.defaultBlockState(), 2);
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				p.removeAttached(ModAttachments.FRUIT);
				p.setAttached(ModAttachments.LEVEL, new minepiece.noah.data.PlayerLevel(20, 0));
			});
			place(0);
			ctx.waitTicks(20);
			ctx.runOnClient(mc -> {
				mc.options.fov().set(70);
				mc.options.fovEffectScale().set(0.0);
			});
			ctx.getInput().resizeWindow(W, H);

			// le joueur mange le fruit (clic droit maintenu)
			server.runCommand("give @a minepiece:gomu_gomu_no_mi");
			server.runCommand("effect give @a hunger 2 255 true");
			ctx.waitTicks(10);
			ctx.runOnClient(c -> c.player.getInventory().setSelectedSlot(0));
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.waitTicks(10);
			ctx.getInput().holdMouse(InputConstants.MOUSE_BUTTON_RIGHT);
			ctx.waitTicks(75);
			ctx.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_RIGHT);
			ctx.waitTicks(10);
			server.runCommand("effect give @a saturation 1000 20 true");
			// prises longues et passages répétés : pas de limite de durée ni de recharge du Gear Second pendant ce test
			minepiece.noah.ability.gomu.GomuConfig.get().gear2DurationSeconds = 3600;
			minepiece.noah.ability.gomu.GomuConfig.get().gear2CooldownSeconds = 0;
			server.runCommand("effect give @a resistance infinite 4 true");
			ctx.runOnClient(c -> c.player.getInventory().setSelectedSlot(4));   // main vide
			TestCamera.hideHud = true;
			GomuDebug.set(false);

			String[][] names = {{"1_pistol", "2_gatling", "3_bazooka", "4_rocket"}, {"6_jet_pistol", "7_jet_gatling", "8_jet_bazooka", "9_red_hawk"}};
			int[][] lengths = {{26, 60, 32, 40}, {18, 60, 22, 38}};
			for (int gear = 0; gear < 2; gear++) {
				if (gear == 1) {
					if (only == null) {
						transformation(ctx);
					} else {
						place(0);
						ctx.waitTicks(6);
						ctx.getInput().pressKey(InputConstants.KEY_B);   // passage en Gear Second, non filmé
						ctx.waitTicks(80);
					}
				}
				int g = gear;
				server.runOnServer(s -> System.out.println("[GomuRF] gear = " + GomuAbilities.gear(player(s)) + " : " + GomuAbilities.name(player(s), 0)
						+ " / " + GomuAbilities.name(player(s), 1) + " / " + GomuAbilities.name(player(s), 2) + " / " + GomuAbilities.name(player(s), 3)));
				for (int slot = 0; slot < 4; slot++) {
					String n = names[g][slot];
					if (only != null && !only.contains(n)) {
						continue;
					}
					int ticks = lengths[g][slot];
					boolean rocket = gear == 0 && slot == 3;
					targets(slot, rocket);
					if (rocket) {
						side(ctx, cx + 7.5, cy + 2.8, cz + 3.0, cx, cy + 1.8, cz + 6.0);
					} else if (slot == 1) {
						side(ctx, cx + 7.0, cy + 2.2, cz + 4.0, cx, cy + 1.2, cz + 4.5);
					} else if (slot == 2) {
						side(ctx, cx + 9.5, cy + 2.6, cz + 1.5, cx, cy + 1.2, cz + 1.5);
					} else {
						side(ctx, cx + 6.5, cy + 2.0, cz + 2.0, cx, cy + 1.2, cz + 2.5);
					}
					shoot(ctx, n + "_cote", slot, ticks, rocket);
					report(n + " cote");
					targets(slot, rocket);
					vanilla(ctx, CameraType.THIRD_PERSON_BACK);
					shoot(ctx, n + "_dos", slot, ticks, rocket);
					report(n + " dos");
					targets(slot, rocket);
					vanilla(ctx, CameraType.FIRST_PERSON);
					shoot(ctx, n + "_1re_personne", slot, ticks, rocket);
					report(n + " 1re personne");
					if (only != null && slot == 1) {
						// Rafale : de face (trois quarts avant) et de dos en hauteur, pour voir la nuée de poings tout autour
						targets(slot, rocket);
						side(ctx, cx + 3.8, cy + 2.4, cz + 6.0, cx, cy + 1.3, cz + 0.8);
						shoot(ctx, n + "_face", slot, ticks, rocket);
						report(n + " face");
						targets(slot, rocket);
						side(ctx, cx - 2.4, cy + 3.4, cz - 3.4, cx, cy + 1.2, cz + 2.0);
						shoot(ctx, n + "_dos_haut", slot, ticks, rocket);
						report(n + " dos haut");
					} else if (only != null) {
						// plan large de côté (le bras tiré loin derrière) et gros plan sur le bras armé (étincelles)
						targets(slot, rocket);
						side(ctx, cx + 10.5, cy + 2.6, cz + 0.5, cx, cy + 1.3, cz + 0.5);
						shoot(ctx, n + "_large", slot, ticks, rocket);
						report(n + " large");
						targets(slot, rocket);
						side(ctx, cx - 3.6, cy + 1.9, cz - 2.2, cx - 0.4, cy + 1.4, cz - 1.6);
						shoot(ctx, n + "_etincelles", slot, ticks, rocket);
						report(n + " etincelles");
					}
				}
			}

			if (only != null) {
				TestCamera.active = false;
				TestCamera.hideHud = false;
				FRAMES.forEach((k, v) -> System.out.println("[GomuRF] video " + k + " : " + v + " images"));
				return;
			}
			// mode debug (trajectoires, points d'attache, zones de coup, images d'impact)
			GomuDebug.set(true);
			TestCamera.hideHud = false;
			targets(0, false);
			side(ctx, cx + 6.5, cy + 2.0, cz + 2.0, cx, cy + 1.2, cz + 2.5);
			shoot(ctx, "debug_jet_pistol_cote", 0, 18, false);
			targets(1, false);
			side(ctx, cx + 7.0, cy + 2.2, cz + 4.0, cx, cy + 1.2, cz + 4.5);
			shoot(ctx, "debug_jet_gatling_cote", 1, 60, false);
			targets(3, false);
			side(ctx, cx + 6.5, cy + 2.0, cz + 2.0, cx, cy + 1.2, cz + 2.5);
			shoot(ctx, "debug_red_hawk_cote", 3, 38, false);
			GomuDebug.set(false);

			TestCamera.active = false;
			TestCamera.hideHud = false;
			for (Map.Entry<String, Integer> e : FRAMES.entrySet()) {
				System.out.println("[GomuRF] video " + e.getKey() + " : " + e.getValue() + " images");
			}
		}
	}

	/** Passage en Gear Second filmé trois fois (de côté, de face, 1re personne) ; entre deux, retour à la forme de base. */
	private static void transformation(ClientGameTestContext ctx) {
		String[] views = {"5_gear2_cote", "5_gear2_face", "5_gear2_1re_personne"};
		for (int i = 0; i < 3; i++) {
			clearTargets();
			place(0);
			if (i == 0) {
				side(ctx, cx + 4.2, cy + 1.7, cz + 0.6, cx, cy + 1.0, cz + 0.2);
			} else if (i == 1) {
				side(ctx, cx + 1.4, cy + 1.6, cz + 4.4, cx, cy + 1.0, cz);
			} else {
				vanilla(ctx, CameraType.FIRST_PERSON);
			}
			ctx.waitTicks(6);
			freeze(ctx);
			film(ctx, views[i], 2);
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(3);
			film(ctx, views[i], 66);
			unfreeze(ctx);
			ctx.waitTicks(10);
			if (i < 2) {
				ctx.getInput().pressKey(InputConstants.KEY_B);   // retour à la forme de base
				ctx.waitTicks(30);
			}
		}
	}

	/** Une prise : recharges remises à zéro, joueur à sa place, monde figé, la touche (X maintenue), puis la suite. */
	private static void shoot(ClientGameTestContext ctx, String video, int slot, int ticks, boolean rocket) {
		int key = KEYS[slot];
		server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
		place(rocket ? ROCKET_PITCH : 0);
		ctx.waitTicks(6);
		freeze(ctx);
		film(ctx, video, 2);
		if (slot == 1) {
			int hold = 46;
			ctx.getInput().holdKey(key);
			ctx.waitTicks(3);
			film(ctx, video, hold);
			ctx.getInput().releaseKey(key);
			ctx.waitTicks(3);
			film(ctx, video, ticks - hold);
		} else {
			ctx.getInput().pressKey(key);
			ctx.waitTicks(3);
			film(ctx, video, ticks);
		}
		unfreeze(ctx);
		ctx.waitTicks(12);
	}

	/** Cibles immobiles devant le joueur (la rafale : trois cibles dans le cône ; le Rocket : une sur sa route). */
	private static void targets(int slot, boolean rocket) {
		clearTargets();
		double[][] at = rocket ? new double[][] {{0.3, 9}} : slot == 1 ? new double[][] {{0, 5}, {1.3, 6.5}, {-1.4, 6}}
				: slot == 2 ? new double[][] {{0, 7}, {1.6, 7.8}} : new double[][] {{0, 7.5}};
		for (double[] a : at) {
			server.runCommand(String.format(Locale.ROOT,
					"summon minecraft:vindicator %.2f %.2f %.2f {NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[180f,0f],"
							+ "attributes:[{id:\"minecraft:max_health\",base:500}],Health:500f}", cx + a[0], cy, cz + a[1]));
		}
		place(rocket ? ROCKET_PITCH : 0);
	}

	private static void clearTargets() {
		server.runOnServer(s -> {
			ServerLevel level = (ServerLevel) player(s).level();
			for (var e : level.getEntitiesOfClass(Entity.class, new AABB(cx - 40, cy - 10, cz - 40, cx + 40, cy + 30, cz + 50),
					e -> e instanceof LivingEntity && !(e instanceof net.minecraft.world.entity.player.Player))) {
				e.discard();
			}
		});
	}

	private static void report(String name) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			StringBuilder sb = new StringBuilder("[GomuRF] " + name + " :");
			for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, new AABB(cx - 30, cy - 5, cz - 30, cx + 30, cy + 20, cz + 45),
					e -> !(e instanceof net.minecraft.world.entity.player.Player))) {
				sb.append(String.format(Locale.ROOT, " [x%+.1f z%+.1f : -%.1f PV]", e.getX() - cx, e.getZ() - cz, 500.0F - e.getHealth()));
			}
			sb.append(String.format(Locale.ROOT, " | joueur z%+.1f y%+.1f", p.getZ() - cz, p.getY() - cy));
			sb.append(" | action ").append(GomuAbilities.action(p)).append(", gear ").append(GomuAbilities.gear(p));
			System.out.println(sb);
		});
	}

	private static void freeze(ClientGameTestContext ctx) {
		TestCamera.freezeWithWorld = true;
		server.runCommand("tick freeze");
		ctx.waitTicks(3);
	}

	private static void unfreeze(ClientGameTestContext ctx) {
		server.runCommand("tick unfreeze");
		TestCamera.freezeWithWorld = false;
		ctx.waitTicks(3);
	}

	/** Un tick de jeu (serveur puis client), puis SUB images à des instants intermédiaires. */
	private static void film(ClientGameTestContext ctx, String video, int ticks) {
		Path dir = OUT.resolve(video);
		for (int t = 0; t < ticks; t++) {
			server.runCommand("tick step 1");
			ctx.waitTicks(3);
			for (int k = 0; k < SUB; k++) {
				int n = FRAMES.merge(video, 1, Integer::sum) - 1;
				ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "f%05d", n)).withDeltaTicks(k / (float) SUB).withSize(VW, VH)
						.withDestinationDir(dir).disableCounterPrefix());
			}
		}
	}

	/** Caméra fixe (le joueur est dessiné). */
	private static void side(ClientGameTestContext ctx, double ex, double ey, double ez, double tx, double ty, double tz) {
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		TestCamera.lookAt(ex, ey, ez, tx, ty, tz);
		ctx.waitTicks(2);
	}

	/** Caméra du jeu (1re personne, 3e personne arrière). */
	private static void vanilla(ClientGameTestContext ctx, CameraType type) {
		TestCamera.active = false;
		ctx.runOnClient(mc -> {
			mc.options.setCameraType(type);
			mc.particleEngine.clearParticles();
		});
		ctx.waitTicks(2);
	}

	/** Le joueur au point de départ, tourné vers le sud (les cibles), regard à l'horizontale ou relevé de pitch degrés. */
	private static void place(float pitch) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, pitch, true);
			p.setYHeadRot(0.0F);
			p.setDeltaMovement(0, 0, 0);
		});
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
