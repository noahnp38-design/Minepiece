package minepiece.noah.test;

import java.util.List;

import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.moku.MokuConfig;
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
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * Test visuel et fonctionnel du Moku Moku no Mi : loin du village (zone protégée), sur un sol plat avec un mur devant,
 * chaque technique est lancée sur des cibles (husks), des captures sont prises aux moments clés et les effets sont
 * vérifiés dans le journal (lignes "[MOKU-TEST]") : traction du White Blow, propulsion du White Launcher,
 * immobilisation du White Snake, aveuglement et soulèvement du White Out, aucun dégât de chute.
 *   ./gradlew runClientGameTest     (captures : build/run/clientGameTest/screenshots)
 */
public class MokuVisualTest implements FabricClientGameTest {
	private static final int OFFSET = 260;
	private static double cx, cy, cz;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			ctx.setScreen(() -> null);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule spawn_mobs false");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.setAttached(ModAttachments.FRUIT, DevilFruit.MOKU_MOKU_NO_MI);
				MokuConfig.get().unlockLevels = new int[4];
				ServerLevel level = (ServerLevel) p.level();
				int x = p.getBlockX() + OFFSET, z = p.getBlockZ();
				level.getChunk(x >> 4, z >> 4);
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				p.teleportTo(level, cx, cy, cz, java.util.Set.of(), 0.0F, 5.0F, true);
			});
			ctx.waitTicks(40);
			ctx.setScreen(() -> null);
			server.runOnServer(s -> buildScene(player(s)));
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> mc.options.fov().set(70));
			server.runCommand("gamemode survival @a");

			// Passif : chute de 25 blocs, aucun dégât
			float[] hp = new float[1];
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.setHealth(p.getMaxHealth());
				hp[0] = p.getHealth();
				p.teleportTo((ServerLevel) p.level(), cx, cy + 25, cz, java.util.Set.of(), 0.0F, 5.0F, true);
			});
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			ctx.waitTicks(36);
			ctx.takeScreenshot("moku_0_chute");
			ctx.waitTicks(30);
			server.runOnServer(s -> log("passif chute 25 blocs : vie " + hp[0] + " -> " + player(s).getHealth()
					+ (player(s).getHealth() >= hp[0] ? " OK" : " ECHEC")));

			// W : White Blow
			reset(ctx, server);
			summon(server, "~ ~ ~9");
			ctx.waitTicks(10);
			double[] d0 = new double[1];
			server.runOnServer(s -> d0[0] = nearestHusk(s).distanceTo(player(s)));
			cast(ctx, server, 0, new int[] {4, 8, 14, 22}, "moku_1_W_white_blow_3p");
			server.runOnServer(s -> {
				Husk h = nearestHusk(s);
				log("White Blow : distance de la cible " + String.format("%.1f", d0[0]) + " -> " + String.format("%.1f", h.distanceTo(player(s)))
						+ ", vie " + h.getHealth() + "/" + h.getMaxHealth() + (h.distanceTo(player(s)) < d0[0] - 3 ? " OK" : " ECHEC"));
			});
			reset(ctx, server);
			summon(server, "~ ~ ~9");
			ctx.waitTicks(10);
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			cast(ctx, server, 0, new int[] {5, 12}, "moku_2_W_white_blow");

			// X : White Launcher
			reset(ctx, server);
			summon(server, "~1 ~ ~6");
			summon(server, "~-1 ~ ~10");
			ctx.waitTicks(10);
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			double[] z0 = new double[1];
			server.runOnServer(s -> z0[0] = player(s).getZ());
			cast(ctx, server, 1, new int[] {3, 6, 10, 16}, "moku_3_X_white_launcher_3p");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				List<Husk> hs = husks(s);
				StringBuilder b = new StringBuilder();
				for (Husk h : hs) {
					b.append(" ").append(h.getHealth()).append("/").append(h.getMaxHealth());
				}
				log("White Launcher : avance de " + String.format("%.1f", p.getZ() - z0[0]) + " blocs, vie des cibles" + b
						+ (p.getZ() - z0[0] > 6 ? " OK" : " ECHEC"));
			});

			// C : White Snake
			reset(ctx, server);
			for (String pos : new String[] {"~5 ~ ~6", "~-5 ~ ~7", "~0 ~ ~11"}) {
				summon(server, pos);
			}
			ctx.waitTicks(10);
			cast(ctx, server, 2, new int[] {6, 12, 24, 50}, "moku_4_C_white_snake_3p");
			server.runOnServer(s -> {
				int bound = 0;
				for (Husk h : husks(s)) {
					if (h.hasEffect(MobEffects.SLOWNESS)) {
						bound++;
					}
				}
				log("White Snake : " + bound + " cibles ligotées sur " + husks(s).size() + (bound == 3 ? " OK" : " ECHEC"));
			});

			// V : White Out
			reset(ctx, server);
			for (String pos : new String[] {"~5 ~ ~5", "~-6 ~ ~3", "~3 ~ ~-6", "~-4 ~ ~-5", "~0 ~ ~8"}) {
				// 40 points de vie : elles survivent au White Out complet, on peut mesurer le soulèvement final
				server.runCommand("execute positioned " + cx + " " + cy + " " + cz + " run summon minecraft:husk " + pos
						+ " {PersistenceRequired:1b,Silent:1b,attributes:[{id:\"minecraft:max_health\",base:40.0}],Health:40.0f}");
			}
			ctx.waitTicks(10);
			castWithChecks(ctx, server);
			ctx.waitTicks(40);
			ctx.takeScreenshot("moku_6_fin");
		}
	}

	/** White Out : captures + vérification de l'aveuglement pendant le nuage et du soulèvement final. */
	private static void castWithChecks(ClientGameTestContext ctx, TestServerContext server) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			FruitAbilities.resetCooldowns(p);
			FruitAbilities.use(p, 3);
		});
		int lift = minepiece.noah.ability.moku.MokuPose.OUT_CHARGE_TICKS + 20 + MokuConfig.get().whiteOutTicks;
		int t = 0;
		for (int shot : new int[] {8, 20, 60}) {
			ctx.waitTicks(shot - t);
			t = shot;
			ctx.takeScreenshot("moku_5_V_white_out_3p_t" + shot);
		}
		server.runOnServer(s -> {
			int blind = 0;
			for (Husk h : husks(s)) {
				if (h.hasEffect(MobEffects.BLINDNESS)) {
					blind++;
				}
			}
			log("White Out : " + blind + " cibles aveuglées sur " + husks(s).size() + (blind == 5 ? " OK" : " ECHEC"));
		});
		ctx.waitTicks(lift + 3 - t);
		t = lift + 3;
		ctx.takeScreenshot("moku_5_V_white_out_3p_t" + t);
		server.runOnServer(s -> {
			double maxRise = 0;
			for (Husk h : husks(s)) {
				maxRise = Math.max(maxRise, h.getY() - cy);
			}
			log("White Out : soulèvement, hauteur max des cibles " + String.format("%.1f", maxRise) + " blocs" + (maxRise > 1.5 ? " OK" : " ECHEC"));
		});
		ctx.waitTicks(12);
		ctx.takeScreenshot("moku_5_V_white_out_3p_t" + (t + 12));
		ctx.waitTicks(60);
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static List<Husk> husks(MinecraftServer s) {
		ServerPlayer p = player(s);
		return p.level().getEntitiesOfClass(Husk.class, new AABB(cx - 40, cy - 10, cz - 40, cx + 40, cy + 40, cz + 40));
	}

	private static Husk nearestHusk(MinecraftServer s) {
		ServerPlayer p = player(s);
		Husk best = null;
		for (Husk h : husks(s)) {
			if (best == null || h.distanceTo(p) < best.distanceTo(p)) {
				best = h;
			}
		}
		return best;
	}

	private static void log(String msg) {
		System.out.println("[MOKU-TEST] " + msg);
	}

	/** Scène reconstruite, joueur replacé au centre, anciennes cibles retirées. */
	private static void reset(ClientGameTestContext ctx, TestServerContext server) {
		server.runCommand("kill @e[type=minecraft:husk]");
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, 5.0F, true);
			p.setHealth(p.getMaxHealth());
			buildScene(p);
		});
		ctx.waitTicks(30);
	}

	private static void summon(TestServerContext server, String rel) {
		server.runCommand("execute positioned " + cx + " " + cy + " " + cz
				+ " run summon minecraft:husk " + rel + " {PersistenceRequired:1b,Silent:1b}");
	}

	/** Sol plat en herbe, mur de pierre droit devant (fin de course du White Launcher). */
	private static void buildScene(ServerPlayer p) {
		ServerLevel level = (ServerLevel) p.level();
		int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -24; dx <= 24; dx++) {
			for (int dz = -20; dz <= 30; dz++) {
				for (int dy = -3; dy <= 30; dy++) {
					m.set(px + dx, py + dy, pz + dz);
					BlockState st = dy < -1 ? Blocks.STONE.defaultBlockState() : dy == -1 ? Blocks.GRASS_BLOCK.defaultBlockState()
							: Blocks.AIR.defaultBlockState();
					level.setBlock(m, st, 2);
				}
			}
		}
		for (int dx = -4; dx <= 4; dx++) {
			for (int dy = 0; dy < 5; dy++) {
				level.setBlock(m.set(px + dx, py + dy, pz + 22), Blocks.STONE_BRICKS.defaultBlockState(), 2);
			}
		}
	}

	/** Lance la technique slot et prend une capture à chaque instant donné (ticks après le lancement). */
	private static void cast(ClientGameTestContext ctx, TestServerContext server, int slot, int[] shots, String name) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			FruitAbilities.resetCooldowns(p);
			FruitAbilities.use(p, slot);
		});
		int t = 0;
		for (int shot : shots) {
			ctx.waitTicks(shot - t);
			t = shot;
			ctx.takeScreenshot(name + "_t" + shot);
		}
		ctx.waitTicks(Math.max(10, 40 - t));
	}
}
