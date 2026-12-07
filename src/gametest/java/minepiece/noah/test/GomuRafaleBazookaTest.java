package minepiece.noah.test;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.gomu.GomuAbilities;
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
 * Gomu Gomu no Mi : Rafale et Bazooka (forme de base), puis Jet Rafale et Jet Bazooka (Gear Second, touche B), avec les
 * vraies touches (X maintenue, C). Chaque attaque est filmée image par image (monde figé, /tick step 1, deux images par
 * tick) de côté, de dos (3e personne du jeu) et à la 1re personne, contre des cibles immobiles de 500 PV.
 * Images dans GOMU_RB_DIR (par défaut gomu_rb, dans build/run/clientGameTest) ; dégâts dans le log ([GomuRB]).
 */
public class GomuRafaleBazookaTest implements FabricClientGameTest {
	private static final int OFFSET = 5600, W = 1600, H = 900, VW = 960, VH = 540, SUB = 2;
	private static final Path OUT = Path.of(System.getenv().getOrDefault("GOMU_RB_DIR", "gomu_rb"));
	private static final Map<String, Integer> FRAMES = new HashMap<>();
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
				for (int dx = -24; dx <= 24; dx++)
					for (int dy = 0; dy < 10; dy++)
						for (int dz = 30; dz <= 31; dz++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.STONE_BRICKS.defaultBlockState(), 2);
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				p.removeAttached(ModAttachments.FRUIT);
				p.setAttached(ModAttachments.LEVEL, new minepiece.noah.data.PlayerLevel(20, 0));
			});
			place();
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
			TestCamera.hideHud = true;

			for (int gear = 0; gear < 2; gear++) {
				if (gear == 1) {
					ctx.getInput().pressKey(InputConstants.KEY_B);   // Gear Second
					ctx.waitTicks(60);
				}
				String g = gear == 0 ? "g1_" : "g2_";
				server.runOnServer(s -> System.out.println("[GomuRB] gear = " + GomuAbilities.gear(player(s)) + " : " + GomuAbilities.name(player(s), 1)
						+ " / " + GomuAbilities.name(player(s), 2)));
				for (int slot = 1; slot <= 2; slot++) {
					String n = g + (slot == 1 ? (gear == 0 ? "rafale" : "jet_rafale") : (gear == 0 ? "bazooka" : "jet_bazooka"));
					int ticks = slot == 1 ? 46 : gear == 0 ? 34 : 24;
					targets(slot);
					if (slot == 1) {
						side(ctx, cx + 7.0, cy + 2.2, cz + 4.0, cx, cy + 1.2, cz + 4.5);
					} else {
						// Bazooka : plan plus large, pour voir jusqu où les bras reculent derrière le joueur
						side(ctx, cx + 11.5, cy + 3.0, cz + 1.0, cx, cy + 1.2, cz + 1.0);
					}
					shoot(ctx, n + "_cote", slot, ticks);
					report(n + " cote");
					targets(slot);
					vanilla(ctx, CameraType.THIRD_PERSON_BACK);
					shoot(ctx, n + "_dos", slot, ticks);
					report(n + " dos");
					targets(slot);
					vanilla(ctx, CameraType.FIRST_PERSON);
					shoot(ctx, n + "_1re_personne", slot, ticks);
					report(n + " 1re personne");
				}
			}
			TestCamera.active = false;
			TestCamera.hideHud = false;
			for (Map.Entry<String, Integer> e : FRAMES.entrySet()) {
				System.out.println("[GomuRB] video " + e.getKey() + " : " + e.getValue() + " images");
			}
		}
	}

	/** Une prise : recharges remises à zéro, joueur à sa place, monde figé, la touche (X maintenue 36 ticks), puis la suite. */
	private static void shoot(ClientGameTestContext ctx, String video, int slot, int ticks) {
		int key = slot == 1 ? InputConstants.KEY_X : InputConstants.KEY_C;
		server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
		ctx.waitTicks(6);
		freeze(ctx);
		film(ctx, video, 2);
		if (slot == 1) {
			ctx.getInput().holdKey(key);
			ctx.waitTicks(3);
			film(ctx, video, 36);
			ctx.getInput().releaseKey(key);
			ctx.waitTicks(3);
			film(ctx, video, ticks - 36);
		} else {
			ctx.getInput().pressKey(key);
			ctx.waitTicks(3);
			film(ctx, video, ticks);
		}
		unfreeze(ctx);
		ctx.waitTicks(12);
	}

	/** Cibles immobiles devant le joueur (la rafale : trois cibles dans le cône) ; le joueur à sa place. */
	private static void targets(int slot) {
		clearTargets();
		double[][] at = slot == 1 ? new double[][] {{0, 5}, {1.3, 6.5}, {-1.4, 6}} : new double[][] {{0, 7}, {1.6, 7.8}};
		for (double[] a : at) {
			server.runCommand(String.format(Locale.ROOT,
					"summon minecraft:vindicator %.2f %.2f %.2f {NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[180f,0f],"
							+ "attributes:[{id:\"minecraft:max_health\",base:500}],Health:500f}", cx + a[0], cy, cz + a[1]));
		}
		place();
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
			StringBuilder sb = new StringBuilder("[GomuRB] " + name + " :");
			for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, new AABB(cx - 30, cy - 5, cz - 30, cx + 30, cy + 20, cz + 45),
					e -> !(e instanceof net.minecraft.world.entity.player.Player))) {
				sb.append(String.format(Locale.ROOT, " [x%+.1f z%+.1f : -%.1f PV]", e.getX() - cx, e.getZ() - cz, 500.0F - e.getHealth()));
			}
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

	/** Le joueur au point de départ, tourné vers le sud (les cibles), regard droit devant. */
	private static void place() {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, 0.0F, true);
			p.setYHeadRot(0.0F);
			p.setDeltaMovement(0, 0, 0);
		});
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
