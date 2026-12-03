package minepiece.noah.test;

import java.util.List;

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
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * Test visuel et fonctionnel de la 4e attaque du Zushi Zushi no Mi (Lévitation gravitationnelle), lancée avec la
 * vraie touche C : HUD à 4 icônes, cibles (husks) soulevées, morceaux de sol en suspension, écrasement et dégâts.
 * Journal : lignes "[ZUSHI-TEST]".
 *   ./gradlew runClientGameTest     (captures : build/run/clientGameTest/screenshots)
 */
public class ZushiLevitationTest implements FabricClientGameTest {
	private static final int OFFSET = 300;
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
				p.setAttached(ModAttachments.FRUIT, DevilFruit.ZUSHI_ZUSHI_NO_MI);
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
			server.runCommand("effect give @a minecraft:resistance 99999 4 true");

			for (String pos : new String[] {"~5 ~ ~6", "~-6 ~ ~5", "~2 ~ ~10", "~-3 ~ ~11", "~8 ~ ~2", "~-9 ~ ~8"}) {
				server.runCommand("execute positioned " + cx + " " + cy + " " + cz + " run summon minecraft:husk " + pos
						+ " {PersistenceRequired:1b,Silent:1b,attributes:[{id:\"minecraft:max_health\",base:60.0}],Health:60.0f}");
			}
			ctx.waitTicks(20);

			// HUD : 4 icônes en vue première personne
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.waitTicks(5);
			ctx.takeScreenshot("zushi_lev_0_hud");

			// Caméra fixe de côté, en hauteur : toute la zone visible
			TestCamera.lookAt(cx - 19, cy + 9, cz - 6, cx, cy + 4, cz + 5);
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			ctx.waitTicks(5);

			float[] hp0 = new float[1];
			server.runOnServer(s -> {
				FruitAbilities.resetCooldowns(player(s));
				hp0[0] = husks(s).get(0).getHealth();
			});
			// vraie touche C : Lévitation
			ctx.getInput().pressKey(InputConstants.KEY_C);
			int t = 0;
			for (int shot : new int[] {8, 20, 40, 60}) {
				ctx.waitTicks(shot - t);
				t = shot;
				ctx.takeScreenshot("zushi_lev_1_t" + shot);
			}
			server.runOnServer(s -> {
				double minRise = 99, maxRise = 0;
				for (Husk h : husks(s)) {
					double rise = h.getY() - cy;
					minRise = Math.min(minRise, rise);
					maxRise = Math.max(maxRise, rise);
				}
				log("suspension : " + husks(s).size() + " cibles, hauteur " + String.format("%.1f", minRise) + " a "
						+ String.format("%.1f", maxRise) + " blocs" + (minRise > 3.5 ? " OK" : " ECHEC"));
				log("vie lanceur " + player(s).getHealth() + "/" + player(s).getMaxHealth());
			});
			for (int shot : new int[] {72, 75, 80, 92}) {
				ctx.waitTicks(shot - t);
				t = shot;
				ctx.takeScreenshot("zushi_lev_2_t" + shot);
			}
			server.runOnServer(s -> {
				double maxRise = 0;
				StringBuilder b = new StringBuilder();
				for (Husk h : husks(s)) {
					maxRise = Math.max(maxRise, h.getY() - cy);
					b.append(" ").append(h.getHealth());
				}
				log("ecrasement : hauteur max " + String.format("%.1f", maxRise) + ", vie des cibles (avant " + hp0[0] + ") :" + b
						+ (maxRise < 1.0 ? " OK" : " ECHEC"));
				long chunks = s.overworld().getEntitiesOfClass(net.minecraft.world.entity.Display.class,
						new AABB(cx - 40, cy - 10, cz - 40, cx + 40, cy + 40, cz + 40)).size();
				log("modeles restants (attendu 0 apres la fin) : " + chunks);
			});
			ctx.waitTicks(40);
			server.runOnServer(s -> {
				long left = s.overworld().getEntitiesOfClass(net.minecraft.world.entity.Display.class,
						new AABB(cx - 40, cy - 10, cz - 40, cx + 40, cy + 40, cz + 40)).size();
				log("modeles restants 40 ticks apres : " + left + (left == 0 ? " OK" : " ECHEC"));
			});
			TestCamera.active = false;
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.takeScreenshot("zushi_lev_3_fin");
			// vraie touche V maintenue : Météorite (charge puis lancement au relâchement)
			server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			ctx.getInput().holdKeyFor(InputConstants.KEY_V, 50);
			ctx.takeScreenshot("zushi_meteor_relache");
			for (int shot : new int[] {20, 40, 60}) {
				ctx.waitTicks(20);
				ctx.takeScreenshot("zushi_meteor_t" + shot);
			}
		}
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static List<Husk> husks(MinecraftServer s) {
		ServerPlayer p = player(s);
		return p.level().getEntitiesOfClass(Husk.class, new AABB(cx - 40, cy - 10, cz - 40, cx + 40, cy + 40, cz + 40));
	}

	private static void log(String msg) {
		System.out.println("[ZUSHI-TEST] " + msg);
	}

	/** Sol plat (herbe, avec des taches de terre, pierre et gravier : morceaux soulevés variés). */
	private static void buildScene(ServerPlayer p) {
		ServerLevel level = (ServerLevel) p.level();
		int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		java.util.Random r = new java.util.Random(3);
		for (int dx = -26; dx <= 26; dx++) {
			for (int dz = -26; dz <= 26; dz++) {
				double n = r.nextDouble();
				BlockState top = n < 0.12 ? Blocks.COARSE_DIRT.defaultBlockState() : n < 0.2 ? Blocks.STONE.defaultBlockState()
						: n < 0.25 ? Blocks.GRAVEL.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState();
				for (int dy = -3; dy <= 30; dy++) {
					m.set(px + dx, py + dy, pz + dz);
					BlockState st = dy < -1 ? Blocks.STONE.defaultBlockState() : dy == -1 ? top : Blocks.AIR.defaultBlockState();
					level.setBlock(m, st, 2);
				}
			}
		}
	}
}
