package minepiece.noah.test;

import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;

/**
 * Goro Goro no Mi : Mamaragan (touche C), en vrai dans le jeu avec la VRAIE touche C : HUD à 4 cases, nuage d'orage
 * qui se forme, pluie d'éclairs sur des ennemis répartis autour du joueur, recharge de C dans le HUD.
 * Captures : build/run/clientGameTest/screenshots (préfixe ma_).
 */
public class MamaraganTest implements FabricClientGameTest {
	private static double cx, cy, cz;
	private static final double[][] FOES = {{6, 8}, {-9, 5}, {12, -4}, {-5, -11}, {2, 15}, {-14, -2}, {10, 12}};

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			ctx.setScreen(() -> null);
			ctx.getInput().resizeWindow(1600, 900);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule show_advancement_messages false");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.setAttached(ModAttachments.FRUIT, DevilFruit.GORO_GORO_NO_MI);
				ServerLevel level = (ServerLevel) p.level();
				cx = p.getBlockX() + 320.5;
				cy = 150;
				cz = p.getBlockZ() + 0.5;
				buildScene(level);
				p.teleportTo(level, cx, cy, cz, java.util.Set.of(), 0.0F, 6.0F, true);
				FruitAbilities.resetCooldowns(p);
			});
			server.runCommand("gamemode survival @a");
			for (double[] f : FOES) {
				server.runCommand("summon minecraft:husk " + (cx + f[0]) + " " + cy + " " + (cz + f[1])
						+ " {PersistenceRequired:1b,Silent:1b,NoAI:1b,Health:300f,attributes:[{id:\"minecraft:max_health\",base:300}]}");
			}
			ctx.waitTicks(40);
			ctx.setScreen(() -> null);
			ctx.runOnClient(mc -> {
				mc.options.fov().set(70);
				mc.options.fovEffectScale().set(0.0);
				if (mc.gui.hud.isHidden()) {
					mc.gui.hud.toggle();
				}
			});

			camera(ctx, cx + 52.0, cy + 16.0, cz - 46.0, cx, cy + 10.0, cz);
			ctx.waitTicks(5);
			ctx.takeScreenshot("ma_0_avant_hud");
			logTick(server, "avant");
			// ---- vraie touche C
			ctx.getInput().pressKey(InputConstants.KEY_C);
			ctx.waitTicks(16);
			ctx.takeScreenshot("ma_1_nuage_se_forme");
			ctx.waitTicks(16);
			ctx.takeScreenshot("ma_2_premiers_eclairs");
			ctx.waitTicks(22);
			ctx.takeScreenshot("ma_3_pluie_eclairs");
			logTick(server, "pendant la pluie");
			camera(ctx, cx - 62.0, cy + 8.0, cz + 10.0, cx, cy + 14.0, cz);
			ctx.waitTicks(10);
			ctx.takeScreenshot("ma_4_pluie_cote");
			logTick(server, "fin de la pluie");
			ctx.waitTicks(30);
			logHealth(server);
			camera(ctx, cx + 52.0, cy + 16.0, cz - 46.0, cx, cy + 6.0, cz);
			ctx.waitTicks(10);
			ctx.takeScreenshot("ma_5_apres_recharge_c");
			// 1re personne : le bras levé vers le nuage
			server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
			TestCamera.active = false;
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			server.runOnServer(s -> player(s).teleportTo((ServerLevel) player(s).level(), cx, cy, cz, java.util.Set.of(), 0.0F, -35.0F, true));
			ctx.waitTicks(5);
			ctx.getInput().pressKey(InputConstants.KEY_C);
			ctx.waitTicks(30);
			ctx.takeScreenshot("ma_6_premiere_personne");
			ctx.waitTicks(80);
		}
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void camera(ClientGameTestContext ctx, double x, double y, double z, double tx, double ty, double tz) {
		TestCamera.lookAt(x, y, z, tx, ty, tz);
		ctx.runOnClient(mc -> {
			mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			mc.gui.toastManager().clear();
		});
		ctx.waitTicks(2);
	}

	private static void logTick(TestServerContext server, String label) {
		server.runOnServer(s -> System.out.println(String.format(Locale.ROOT, "[MamaraganTest] tick serveur %s : %.1f ms",
				label, s.getCurrentSmoothedTickTime())));
	}

	private static void logHealth(TestServerContext server) {
		server.runOnServer(s -> {
			StringBuilder b = new StringBuilder();
			int hit = 0, n = 0;
			for (LivingEntity e : ((ServerLevel) player(s).level()).getEntitiesOfClass(LivingEntity.class,
					player(s).getBoundingBox().inflate(40), e -> e instanceof net.minecraft.world.entity.monster.zombie.Husk)) {
				float d = 300.0F - e.getHealth();
				n++;
				if (d > 0) {
					hit++;
				}
				b.append(String.format(Locale.ROOT, " [%.0f,%.0f : %.1f]", e.getX() - cx, e.getZ() - cz, d));
			}
			ServerPlayer p = player(s);
			System.out.println("[MamaraganTest] ennemis touches " + hit + "/" + n + " (position : degats)" + b
					+ String.format(Locale.ROOT, " ; sante du lanceur %.1f/%.1f", p.getHealth(), p.getMaxHealth()));
		});
	}

	private static void buildScene(ServerLevel level) {
		int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -44; dx <= 44; dx++) {
			for (int dz = -44; dz <= 44; dz++) {
				level.setBlock(m.set(px + dx, py - 1, pz + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
				for (int y = 2; y <= 6; y++) {
					level.setBlock(m.set(px + dx, py - y, pz + dz), Blocks.DIRT.defaultBlockState(), 2);
				}
				for (int y = 0; y <= 40; y++) {
					if (!level.getBlockState(m.set(px + dx, py + y, pz + dz)).isAir()) {
						level.setBlock(m, Blocks.AIR.defaultBlockState(), 2);
					}
				}
			}
		}
	}
}
