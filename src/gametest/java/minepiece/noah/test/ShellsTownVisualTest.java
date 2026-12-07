package minepiece.noah.test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import minepiece.noah.MinePiece;
import minepiece.noah.world.shells.ShellsTown;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/**
 * Shells Town (tools/MakeShellsTown.java), générée naturellement dans un vrai monde (graine ST_SEED, défaut
 * « minepiece ») : trouvée comme avec /locate structure minepiece:shells_town, ses chunks générés, puis filmée : depuis
 * la mer, la rue vers la base (cadrage de l'image de l'animé), le portail, la cour et les tours vues de la cour, le
 * sommet des tours, le marché, le restaurant de Rika, le port, vue d'avion. Vérifie que les points des quêtes (Rika,
 * Morgan, soldats) ont un sol où se tenir. Captures : build/run/clientGameTest/screenshots, préfixe st_ ;
 * vérifications : lignes "[SHELLS] ...".
 */
public class ShellsTownVisualTest implements FabricClientGameTest {
	private static int ox, oz, dy;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		// distance de rendu réglée AVANT la création du monde : le serveur intégré la reprend (vues lointaines complètes)
		ctx.runOnClient(mc -> {
			mc.options.renderDistance().set(24);
			mc.options.simulationDistance().set(12);
		});
		try (TestSingleplayerContext sp = ctx.worldBuilder().adjustSettings(st -> {
			var presets = st.getSettings().worldgenLoadContext().lookupOrThrow(Registries.WORLD_PRESET);
			st.setWorldType(new WorldCreationUiState.WorldTypeEntry(presets.getOrThrow(WorldPresets.NORMAL)));
			st.setSeed(System.getenv().getOrDefault("ST_SEED", "minepiece"));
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
				dy = (level.getSeaLevel() - 1) - ShellsTown.FILE_WATER_TOP;
				var key = ResourceKey.create(Registries.STRUCTURE, MinePiece.id("shells_town"));
				var holder = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(key);
				BlockPos near = level.findNearestMapStructure(HolderSet.direct(holder), level.getRespawnData().pos(), 200, false);
				if (near == null) {
					where.set("PAS TROUVÉE");
					return;
				}
				ChunkPos c = ShellsTown.corner(new ChunkPos(near.getX() >> 4, near.getZ() >> 4));
				ox = c.getMinBlockX();
				oz = c.getMinBlockZ();
				for (int x = 0; x < ShellsTown.CHUNKS_X; x++) for (int z = 0; z < ShellsTown.CHUNKS_Z; z++) level.getChunk(c.x() + x, c.z() + z);
				where.set("trouvée en " + near.getX() + " " + near.getZ() + ", à " + (int) Math.sqrt(near.distSqr(level.getRespawnData().pos()))
						+ " blocs du point d'apparition");
				p.teleportTo(level, ox + 136, level.getSeaLevel() + 70, oz + 150, java.util.Set.of(), 0.0F, 30.0F, true);
			});
			System.out.println("[SHELLS] île " + where.get() + " ; coin " + ox + " " + oz);
			ctx.waitTicks(40);
			// points des quêtes (quest/StoryPlaces) : sol solide dessous, deux blocs libres
			List<String> checks = server.computeOnServer(s -> {
				ServerLevel l = s.overworld();
				List<String> out = new ArrayList<>();
				int[][] spots = {{133, 16, 118}, {133, 31, 182}, {100, 31, 190}, {170, 31, 190}, {162, 31, 172}, {133, 31, 210}};
				String[] names = {"Rika", "Morgan", "soldat 1", "soldat 2", "soldat 3", "soldat 4"};
				for (int i = 0; i < spots.length; i++) {
					BlockPos p = new BlockPos(ox + spots[i][0], spots[i][1] + dy, oz + spots[i][2]);
					boolean ok = l.getBlockState(p.below()).isFaceSturdy(l, p.below(), Direction.UP) && l.getBlockState(p).getCollisionShape(l, p).isEmpty()
							&& l.getBlockState(p.above()).getCollisionShape(l, p.above()).isEmpty();
					out.add(names[i] + " " + (ok ? "OK" : "ÉCHEC (" + l.getBlockState(p.below()).getBlock() + " / " + l.getBlockState(p).getBlock() + ")"));
				}
				return out;
			});
			checks.forEach(c -> System.out.println("[SHELLS] point " + c));
			// habitants pour les images : Rika devant le restaurant, des soldats dans la cour (immobiles) ; Morgan seulement
			// pour les vues de la cour (sa barre de boss couvrirait les autres images)
			summon(server, "minepiece:rika", 133, 16, 118, 90);
			for (int[] p : new int[][] {{100, 31, 190}, {170, 31, 190}, {162, 31, 172}, {133, 31, 210}}) summon(server, "minepiece:marine", p[0], p[1], p[2], 180);
			server.runCommand("gamemode spectator @a");
			server.runOnServer(s -> s.getPlayerList().setViewDistance(24));
			ctx.runOnClient(mc -> {
				mc.options.renderDistance().set(24);
				mc.options.fov().set(70);
				mc.options.setCameraType(CameraType.FIRST_PERSON);
			});
			TestCamera.hideHud = true;
			ctx.waitTicks(200);
			String only = System.getenv().getOrDefault("ST_ONLY", "");
			shot(ctx, server, only, "st_rue", 133.5, 15.7, 95, 138, 52, 230);
			shot(ctx, server, only, "st_rue_basse", 133.5, 8.6, 52, 142, 52, 230);
			shot(ctx, server, only, "st_portail", 133.5, 33.5, 141, 133.5, 38, 158);
			summon(server, "minepiece:morgan", 133, 31, 182, 0);
			shot(ctx, server, only, "st_cour", 152, 37, 207, 120, 32, 170);
			shot(ctx, server, only, "st_cour_tours", 133.5, 40, 163, 133, 50, 235);
			// retiré sans mourir (pas d'évènement de quête)
			server.runOnServer(s -> {
				List<Entity> morgan = new ArrayList<>();
				for (Entity e : s.overworld().getAllEntities()) if (BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).equals(MinePiece.id("morgan"))) morgan.add(e);
				morgan.forEach(Entity::discard);
			});
			shot(ctx, server, only, "st_tour_marine", 146, 38, 182, 152, 60, 230);
			shot(ctx, server, only, "st_tours", 112, 116, 190, 148, 90, 236);
			shot(ctx, server, only, "st_marche", 105.5, 17, 104.5, 160, 14, 104);
			shot(ctx, server, only, "st_restaurant", 130, 17.2, 106, 142, 17, 118);
			shot(ctx, server, only, "st_ruelle", 58, 16, 109.5, 110, 16, 109.5);
			shot(ctx, server, only, "st_port", 133.5, 10.6, 14, 133.5, 30, 110);
			shot(ctx, server, only, "st_mer", 136, 34, -75, 136, 34, 160);
			shot(ctx, server, only, "st_mer_cote", 10, 38, -50, 150, 45, 190);
			shot(ctx, server, only, "st_avion", 40, 120, -30, 140, 20, 170);
			shot(ctx, server, only, "st_dessus", 136, 260, 153, 136, 0, 152);
			TestCamera.active = false;
			TestCamera.hideHud = false;
		}
	}

	private static void summon(TestServerContext server, String type, int x, int y, int z, int yaw) {
		server.runCommand("summon " + type + " " + (ox + x + 0.5) + " " + (y + dy) + " " + (oz + z + 0.5) + " {NoAI:1b,PersistenceRequired:1b,Rotation:[" + yaw
				+ "f,0f]}");
	}

	/** Caméra en (ex, ey, ez) vers (tx, ty, tz), en coordonnées du fichier de l'île ; le joueur (spectateur) suit. */
	private static void shot(ClientGameTestContext ctx, TestServerContext server, String only, String name, double ex, double ey, double ez, double tx,
			double ty, double tz) {
		if (!only.isEmpty() && !only.contains(name)) {
			return;
		}
		double wx = ox + ex, wy = ey + dy, wz = oz + ez;
		server.runOnServer(s -> player(s).teleportTo(s.overworld(), wx, wy, wz, java.util.Set.of(), 0.0F, 0.0F, true));
		TestCamera.lookAt(wx, wy, wz, ox + tx, ty + dy, oz + tz);
		boolean far = name.startsWith("st_mer") || name.equals("st_avion") || name.equals("st_dessus");
		ctx.waitTicks(far ? 500 : 120);
		ctx.takeScreenshot(name);
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
