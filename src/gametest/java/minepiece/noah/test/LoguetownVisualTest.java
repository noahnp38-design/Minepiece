package minepiece.noah.test;

import java.util.concurrent.atomic.AtomicReference;

import com.mojang.datafixers.util.Pair;
import minepiece.noah.entity.MarineEntity;
import minepiece.noah.entity.ModEntities;
import minepiece.noah.world.loguetown.Loguetown;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;

/**
 * Île de Loguetown, générée naturellement dans un vrai monde (graine fixée, LT_SEED) : trouvée comme avec
 * /locate structure minepiece:loguetown, ses chunks générés (à défaut : posée sur un océan profond par
 * Loguetown.placeNow), puis filmée : vue d'avion, arrivée par le port (enseigne LOGUETOWN), la grande place vue de
 * l'échafaud, l'échafaud, la base de la Marine et sa cour, l'église, l'avenue, le quartier ouest, le phare, la montagne
 * et la tour de guet. Vérifie que Smoker, Tashigi, Baggy et les Marines sont là.
 *   captures : build/run/clientGameTest/screenshots, préfixe lt_ ; vérifications : lignes "[LOGUETOWN] ...".
 */
public class LoguetownVisualTest implements FabricClientGameTest {
	private static int ox, oz, dy;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().adjustSettings(st -> {
			var presets = st.getSettings().worldgenLoadContext().lookupOrThrow(Registries.WORLD_PRESET);
			st.setWorldType(new WorldCreationUiState.WorldTypeEntry(presets.getOrThrow(WorldPresets.NORMAL)));
			st.setSeed(System.getenv().getOrDefault("LT_SEED", "loguetown"));
			st.setGenerateStructures(true);
		}).create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			ctx.setScreen(() -> null);
			ctx.getInput().resizeWindow(1600, 900);
			server.runCommand("time set 6000");
			server.runCommand("weather clear");
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule advance_weather false");
			server.runCommand("gamerule spawn_mobs false");
			AtomicReference<String> where = new AtomicReference<>();
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				ServerPlayer p = player(s);
				dy = (level.getSeaLevel() - 1) - Loguetown.FILE_WATER_TOP;
				var holder = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(Loguetown.KEY);
				BlockPos near = level.findNearestMapStructure(HolderSet.direct(holder), level.getRespawnData().pos(), 200, false);
				if (near != null) {
					ChunkPos c = Loguetown.corner(new ChunkPos(near.getX() >> 4, near.getZ() >> 4));
					ox = c.getMinBlockX();
					oz = c.getMinBlockZ();
					for (int x = 0; x < Loguetown.CHUNKS; x++) for (int z = 0; z < Loguetown.CHUNKS; z++) level.getChunk(c.x() + x, c.z() + z);
					where.set("trouvée naturellement en " + near.getX() + " " + near.getZ() + ", à "
							+ (int) Math.sqrt(near.distSqr(level.getRespawnData().pos())) + " blocs du point d'apparition");
				} else {
					Pair<BlockPos, Holder<Biome>> ocean = level.findClosestBiome3d(b -> b.is(Loguetown.BIOMES), p.blockPosition(), 6400, 64, 64);
					BlockPos c = ocean == null ? p.blockPosition().offset(600, 0, 0) : ocean.getFirst();
					ox = (c.getX() & ~15) - 160;
					oz = (c.getZ() & ~15) - 160;
					Loguetown.placeNow(level, ox, oz);
					where.set("pas trouvée : posée sur " + (ocean == null ? "?" : ocean.getSecond().unwrapKey().map(k -> k.identifier().toString()).orElse("?")));
				}
				p.teleportTo(level, ox + 160, level.getSeaLevel() + 70, oz + 160, java.util.Set.of(), 0.0F, 30.0F, true);
			});
			System.out.println("[LOGUETOWN] île " + where.get() + " ; coin " + ox + " " + oz);
			ctx.waitTicks(40);
			server.runCommand("gamemode spectator @a");
			int vd = server.computeOnServer(s -> {
				int before = s.getPlayerList().getViewDistance();
				s.getPlayerList().setViewDistance(16);
				return before;
			});
			System.out.println("[LOGUETOWN] distance de vue du serveur : " + vd + " -> 16");
			ctx.runOnClient(mc -> {
				mc.options.renderDistance().set(16);
				mc.options.fov().set(70);
				mc.options.setCameraType(CameraType.FIRST_PERSON);
			});
			TestCamera.hideHud = true;
			ctx.waitTicks(200);
			int[] n = server.computeOnServer(s -> {
				AABB box = new AABB(ox, -64, oz, ox + 320, 320, oz + 320);
				ServerLevel l = s.overworld();
				return new int[] {l.getEntities(ModEntities.SMOKER, box, e -> true).size(), l.getEntities(ModEntities.TASHIGI, box, e -> true).size(),
						l.getEntities(ModEntities.BUGGY, box, e -> true).size(), l.getEntitiesOfClass(MarineEntity.class, box).size()};
			});
			System.out.println("[LOGUETOWN] Smoker " + n[0] + ", Tashigi " + n[1] + ", Baggy " + n[2] + ", Marines " + n[3]
					+ (n[0] == 1 && n[1] == 1 && n[2] == 1 && n[3] >= 8 ? " : OK" : " : ÉCHEC"));

			shot(ctx, server, "lt_port", 170, 20, 318, 170, 26, 250);
			shot(ctx, server, "lt_place_echafaud", 170, 26.8, 171.6, 170, 21, 230);
			shot(ctx, server, "lt_echafaud", 186, 19, 198, 170, 22, 165);
			shot(ctx, server, "lt_marine", 154, 20, 186, 170, 26, 145);
			shot(ctx, server, "lt_cour", 170, 22, 110, 170, 15, 127);
			shot(ctx, server, "lt_smoker", 168, 17, 135, 172, 16, 128);
			shot(ctx, server, "lt_arcades", 100.5, 16.6, 171.5, 100.5, 16.2, 200);
			shot(ctx, server, "lt_eglise", 196, 21, 200, 196, 32, 240);
			shot(ctx, server, "lt_avenue", 170, 16, 252, 170, 19, 214);
			shot(ctx, server, "lt_rue", 124, 18, 250, 124, 18, 220);
			shot(ctx, server, "lt_quartier_ouest", 102, 44, 168, 60, 20, 146);
			shot(ctx, server, "lt_phare", 100, 18, 306, 68, 30, 276);
			shot(ctx, server, "lt_montagne", 170, 62, 150, 170, 48, 50);
			shot(ctx, server, "lt_tour_guet", 258, 32, 108, 284, 34, 70);
			shot(ctx, server, "lt_avion", 160, 150, 262, 160, 14, 150);
			shot(ctx, server, "lt_avion_ouest", 60, 110, 230, 165, 14, 150);
			shot(ctx, server, "lt_dessus", 160, 230, 161, 160, 0, 160);
			TestCamera.active = false;
			TestCamera.hideHud = false;
		}
	}

	/** Caméra en (ex, ey, ez) vers (tx, ty, tz), en coordonnées du fichier de l'île ; le joueur (spectateur) suit. */
	private static void shot(ClientGameTestContext ctx, TestServerContext server, String name, double ex, double ey, double ez, double tx, double ty, double tz) {
		double wx = ox + ex, wy = ey + dy, wz = oz + ez;
		server.runOnServer(s -> player(s).teleportTo(s.overworld(), wx, wy, wz, java.util.Set.of(), 0.0F, 0.0F, true));
		TestCamera.lookAt(wx, wy, wz, ox + tx, ty + dy, oz + tz);
		ctx.waitTicks(name.startsWith("lt_avion") || name.equals("lt_dessus") ? 400 : 100);
		ctx.takeScreenshot(name);
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
