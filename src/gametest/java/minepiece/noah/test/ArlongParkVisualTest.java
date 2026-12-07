package minepiece.noah.test;

import java.util.concurrent.atomic.AtomicReference;

import com.mojang.datafixers.util.Pair;
import minepiece.noah.entity.ModEntities;
import minepiece.noah.world.arlong.ArlongPark;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.core.Holder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.AABB;

/**
 * Île d'Arlong Park, générée naturellement dans un vrai monde (graine fixée, AP_SEED) : trouvée comme avec /locate, ses
 * chunks générés (à défaut : posée sur un océan profond par ArlongPark.placeNow), puis filmée
 * vue d'avion, depuis la mer face à Arlong Park, dans la cour (vers la tour), le village de Cocoyashi, la mandarineraie
 * et le ponton, puis les raccords du terrain autour des murs (portail, canaux, porte est, murs ouest et nord). Vérifie
 * qu'Arlong est bien dans sa tour. AP_ONLY=ap_canal,ap_mur_ouest : ne refaire que ces vues.
 *   captures : build/run/clientGameTest/screenshots, préfixe ap_ ; vérifications : lignes "[ARLONG-PARK] ...".
 */
public class ArlongParkVisualTest implements FabricClientGameTest {
	private static int ox, oz, dy;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		// distance de rendu réglée AVANT la création du monde : le serveur intégré la reprend (vues d'avion complètes)
		ctx.runOnClient(mc -> mc.options.renderDistance().set(16));
		try (TestSingleplayerContext sp = ctx.worldBuilder().adjustSettings(st -> {
			var presets = st.getSettings().worldgenLoadContext().lookupOrThrow(Registries.WORLD_PRESET);
			st.setWorldType(new WorldCreationUiState.WorldTypeEntry(presets.getOrThrow(WorldPresets.NORMAL)));
			st.setSeed(System.getenv().getOrDefault("AP_SEED", "arlong"));
			st.setGenerateStructures(true);   // désactivé par les réglages « cohérents » des tests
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
			// génération naturelle : l'île est cherchée comme avec /locate structure minepiece:arlong_park, puis ses chunks
			// sont générés (c'est l'élément de génération qui la pose) ; à défaut, elle est posée sur un océan profond
			AtomicReference<String> where = new AtomicReference<>();
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				ServerPlayer p = player(s);
				dy = (level.getSeaLevel() - 1) - ArlongPark.FILE_WATER_TOP;
				var holder = level.registryAccess().lookupOrThrow(Registries.STRUCTURE)
						.getOrThrow(net.minecraft.resources.ResourceKey.create(Registries.STRUCTURE, minepiece.noah.MinePiece.id("arlong_park")));
				BlockPos near = level.findNearestMapStructure(HolderSet.direct(holder), level.getRespawnData().pos(), 150, false);
				if (near != null) {
					ChunkPos c = ArlongPark.corner(new ChunkPos(near.getX() >> 4, near.getZ() >> 4));
					ox = c.getMinBlockX();
					oz = c.getMinBlockZ();
					for (int x = 0; x < ArlongPark.CHUNKS; x++) for (int z = 0; z < ArlongPark.CHUNKS; z++) level.getChunk(c.x() + x, c.z() + z);
					where.set("trouvée naturellement en " + near.getX() + " " + near.getZ() + ", à "
							+ (int) Math.sqrt(near.distSqr(level.getRespawnData().pos())) + " blocs du point d'apparition");
				} else {
					Pair<BlockPos, Holder<Biome>> ocean = level.findClosestBiome3d(b -> b.is(ArlongPark.BIOMES), p.blockPosition(), 6400, 64, 64);
					BlockPos c = ocean == null ? p.blockPosition().offset(600, 0, 0) : ocean.getFirst();
					ox = (c.getX() & ~15) - 128;
					oz = (c.getZ() & ~15) - 128;
					ArlongPark.placeNow(level, ox, oz);
					where.set("pas trouvée : posée sur " + (ocean == null ? "?" : ocean.getSecond().unwrapKey().map(k -> k.identifier().toString()).orElse("?")));
				}
				p.teleportTo(level, ox + 128, level.getSeaLevel() + 60, oz + 128, java.util.Set.of(), 0.0F, 30.0F, true);
			});
			System.out.println("[ARLONG-PARK] île " + where.get() + " ; coin " + ox + " " + oz);
			ctx.waitTicks(40);
			server.runCommand("gamemode spectator @a");
			ctx.runOnClient(mc -> {
				mc.options.renderDistance().set(16);
				mc.options.fov().set(70);
				mc.options.setCameraType(CameraType.FIRST_PERSON);
			});
			TestCamera.hideHud = true;
			ctx.waitTicks(200);
			AtomicReference<Integer> arlongs = new AtomicReference<>(0);
			server.runOnServer(s -> arlongs.set(s.overworld().getEntities(ModEntities.ARLONG,
					new AABB(ox, -64, oz, ox + 256, 320, oz + 256), e -> true).size()));
			System.out.println("[ARLONG-PARK] Arlong dans sa tour : " + (arlongs.get() == 1 ? "OK" : "ÉCHEC (" + arlongs.get() + ")"));

			shot(ctx, server, "ap_avion", 128, 70, 292, 128, 14, 120);
			shot(ctx, server, "ap_avion_ouest", -10, 62, 236, 110, 14, 130);
			shot(ctx, server, "ap_mer", 88, 26, 262, 88, 26, 150);
			shot(ctx, server, "ap_cour", 88, 18.6, 206, 88, 30, 132);
			shot(ctx, server, "ap_tour", 70, 22, 160, 88, 40, 132);
			shot(ctx, server, "ap_kiosque", 112, 26, 196, 128, 24, 212);
			shot(ctx, server, "ap_village", 190, 34, 222, 190, 14, 160);
			shot(ctx, server, "ap_place", 176, 17, 178, 190, 16, 166);
			shot(ctx, server, "ap_mandarines", 236, 30, 108, 212, 22, 80);
			shot(ctx, server, "ap_ponton", 232, 18, 252, 203, 12, 222);
			shot(ctx, server, "ap_dessus", 128, 175, 129, 128, 0, 128);
			// raccords du terrain autour des murs (sol extérieur au niveau de la cour, pas d'herbe au-dessus des murs)
			shot(ctx, server, "ap_portail_dehors", 88, 15.6, 232, 88, 15, 205);
			shot(ctx, server, "ap_portail_dedans", 88, 16.6, 200, 88, 14, 240);
			shot(ctx, server, "ap_canal", 74, 17, 236, 65, 11, 213);
			shot(ctx, server, "ap_porte_est_dedans", 121, 16.6, 168, 145, 15, 168);
			shot(ctx, server, "ap_porte_est_dehors", 144, 17.6, 174, 128, 15, 166);
			shot(ctx, server, "ap_mur_ouest", 58, 18, 172, 44, 15, 140);
			shot(ctx, server, "ap_mur_nord", 112, 17.5, 128, 118, 15, 104);
			TestCamera.active = false;
			TestCamera.hideHud = false;
		}
	}

	/** Caméra en (ex, ey, ez) vers (tx, ty, tz), en coordonnées du fichier de l'île ; le joueur (spectateur) suit. */
	private static void shot(ClientGameTestContext ctx, TestServerContext server, String name, double ex, double ey, double ez, double tx, double ty, double tz) {
		// AP_ONLY=ap_cour,ap_canal : ne refaire que ces vues
		String only = System.getenv().getOrDefault("AP_ONLY", "");
		if (!only.isEmpty() && !java.util.Arrays.asList(only.split(",")).contains(name)) {
			return;
		}
		double wx = ox + ex, wy = ey + dy, wz = oz + ez;
		server.runOnServer(s -> player(s).teleportTo(s.overworld(), wx, wy, wz, java.util.Set.of(), 0.0F, 0.0F, true));
		TestCamera.lookAt(wx, wy, wz, ox + tx, ty + dy, oz + tz);
		ctx.waitTicks(name.startsWith("ap_avion") || name.equals("ap_dessus") ? 400 : 100);   // vues lointaines : tous les chunks affichés
		ctx.takeScreenshot(name);
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
