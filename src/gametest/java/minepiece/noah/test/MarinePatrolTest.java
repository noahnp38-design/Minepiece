package minepiece.noah.test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.entity.MarineEntity;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;

/**
 * Patrouilles de Marines nées à la création du monde (crash du 2026-12-05 : ConcurrentModificationException dans
 * addWorldGenChunkEntities, et « Detected unsafe terrain read during worldgen … step: minecraft:spawn » dans le journal).
 * <p>
 * Vrai monde (graine MP_SEED, défaut « minepiece »), sans structures : seuls comptent les Marines des patrouilles créées
 * avec les chunks (reconnus à leur chargement par addWorldGenChunkEntities). Le joueur, en spectateur, passe par des plaines, forêts et plages
 * (biomes où la patrouille apparaît). Chaque Marine est relevé au moment où il entre dans le monde (position d'apparition),
 * puis les Marines sont regroupés en patrouilles (moins de 8 blocs entre eux).
 *   lignes "[PATROUILLE] ..." ; à chercher ensuite dans le journal : "unsafe terrain read".
 *   capture : build/run/clientGameTest/screenshots, préfixe patrouille_.
 */
public class MarinePatrolTest implements FabricClientGameTest {
	private record Seen(Vec3 pos, int chunkX, int chunkZ, boolean gunner) {}

	private static final Map<UUID, Seen> SEEN = new ConcurrentHashMap<>();
	private static final java.util.concurrent.atomic.AtomicInteger RUNTIME = new java.util.concurrent.atomic.AtomicInteger();

	@Override
	public void runTest(ClientGameTestContext ctx) {
		ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
			// seuls les Marines nés avec leur chunk, pas ceux des apparitions en cours de partie (spawn_mobs doit rester
			// actif, voir plus bas) : celles des créatures n'ont lieu qu'aux ticks multiples de 400 (ServerChunkCache).
			// L'événement arrive quand le chunk commence à suivre ses entités : avant toute mise à jour, donc à la
			// position d'apparition.
			if (entity instanceof MarineEntity m && !SEEN.containsKey(m.getUUID())) {
				if (world.getGameTime() % 400L == 0L) {
					RUNTIME.incrementAndGet();
					return;
				}
				SEEN.put(m.getUUID(), new Seen(m.position(), m.chunkPosition().x(), m.chunkPosition().z(),
						m.getClass() != MarineEntity.class));
			}
		});
		ctx.runOnClient(mc -> {
			mc.options.renderDistance().set(10);
			mc.options.simulationDistance().set(6);
		});
		try (TestSingleplayerContext sp = ctx.worldBuilder().adjustSettings(st -> {
			var presets = st.getSettings().worldgenLoadContext().lookupOrThrow(Registries.WORLD_PRESET);
			st.setWorldType(new WorldCreationUiState.WorldTypeEntry(presets.getOrThrow(WorldPresets.NORMAL)));
			st.setSeed(System.getenv().getOrDefault("MP_SEED", "minepiece"));
			st.setGenerateStructures(false);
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
			// spawn_mobs activé (coupé par défaut dans le monde de test) : en 26.3 il commande aussi les apparitions à la création
			// des chunks
			server.runCommand("gamerule spawn_mobs true");
			server.runCommand("gamemode spectator @a");
			ctx.runOnClient(mc -> {
				mc.options.fov().set(70);
				mc.options.setCameraType(CameraType.FIRST_PERSON);
			});

			// étapes : le point de plaine / forêt / plage le plus proche de chaque nœud d'une grille de 4 x 4 (pas de 1200 blocs)
			List<BlockPos> stops = server.computeOnServer(s -> {
				ServerLevel level = s.overworld();
				List<BlockPos> out = new ArrayList<>();
				for (int gx = 0; gx < 4; gx++)
					for (int gz = 0; gz < 4; gz++) {
						BlockPos origin = new BlockPos((gx - 2) * 1200, 64, (gz - 2) * 1200);
						var found = level.findClosestBiome3d(h -> h.is(Biomes.PLAINS) || h.is(Biomes.SUNFLOWER_PLAINS)
								|| h.is(Biomes.MEADOW) || h.is(Biomes.FOREST) || h.is(Biomes.BIRCH_FOREST) || h.is(Biomes.BEACH),
								origin, 600, 32, 64);
						if (found != null) out.add(found.getFirst());
					}
				return out;
			});
			System.out.println("[PATROUILLE] etapes : " + stops.size());

			long t0 = System.currentTimeMillis();
			for (BlockPos stop : stops) {
				server.runOnServer(s -> {
					ServerPlayer p = s.getPlayerList().getPlayers().get(0);
					p.teleportTo(s.overworld(), stop.getX() + 0.5, 140, stop.getZ() + 0.5, Set.of(), 0.0F, 30.0F, true);
				});
				ctx.waitTicks(90);
				// contrôle : les chunks sont-ils générés avec leurs animaux ? (vaches, moutons… apparaissent comme les Marines)
				String census = server.computeOnServer(s -> {
					ServerLevel level = s.overworld();
					Map<String, Integer> n = new java.util.TreeMap<>();
					for (var e : level.getAllEntities()) {
						if (e instanceof net.minecraft.world.entity.animal.Animal || e instanceof MarineEntity)
							n.merge(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath(), 1, Integer::sum);
					}
					String biome = level.getBiome(stop).unwrapKey().map(k -> k.identifier().getPath()).orElse("?");
					return biome + " " + n;
				});
				System.out.println("[PATROUILLE] etape " + stop.getX() + " " + stop.getZ() + " : " + census + ", relevés : " + SEEN.size());
			}
			System.out.println("[PATROUILLE] parcours : " + (System.currentTimeMillis() - t0) / 1000 + " s, Marines relevés : " + SEEN.size()
					+ " (écartés, nés en cours de partie : " + RUNTIME.get() + ")");

			// regroupement en patrouilles (union-find, moins de 8 blocs à l'horizontale)
			List<Seen> all = new ArrayList<>(SEEN.values());
			int[] parent = new int[all.size()];
			for (int i = 0; i < parent.length; i++) parent[i] = i;
			for (int i = 0; i < all.size(); i++)
				for (int j = i + 1; j < all.size(); j++) {
					Vec3 a = all.get(i).pos(), b = all.get(j).pos();
					if (Math.hypot(a.x - b.x, a.z - b.z) < 8.0) parent[find(parent, i)] = find(parent, j);
				}
			Map<Integer, List<Seen>> groups = new java.util.TreeMap<>();
			for (int i = 0; i < all.size(); i++) groups.computeIfAbsent(find(parent, i), k -> new ArrayList<>()).add(all.get(i));
			int[] bySize = new int[12];
			int crossing = 0;
			List<Seen> best = null;
			for (List<Seen> g : groups.values()) {
				Set<Long> chunks = new HashSet<>();
				int gunners = 0;
				for (Seen m : g) {
					chunks.add(((long) m.chunkX() << 32) ^ (m.chunkZ() & 0xFFFFFFFFL));
					if (m.gunner()) gunners++;
				}
				bySize[Math.min(g.size(), bySize.length - 1)]++;
				if (chunks.size() > 1) crossing++;
				Vec3 p = g.get(0).pos();
				System.out.println("[PATROUILLE] groupe de " + g.size() + " (" + (g.size() - gunners) + " sabres, " + gunners
						+ " tireurs) en " + (int) p.x + " " + (int) p.y + " " + (int) p.z + ", chunks : " + chunks.size());
				if (best == null || g.size() > best.size()) best = g;
			}
			StringBuilder sizes = new StringBuilder();
			for (int n = 1; n < bySize.length; n++) if (bySize[n] > 0) sizes.append(" ").append(n).append("→").append(bySize[n]);
			System.out.println("[PATROUILLE] patrouilles : " + groups.size() + ", tailles :" + sizes
					+ ", sur plusieurs chunks : " + crossing);

			// capture de la plus grande patrouille
			if (best != null) {
				Vec3 c = best.get(0).pos();
				double sx = 0, sz = 0;
				for (Seen m : best) { sx += m.pos().x; sz += m.pos().z; }
				double tx = sx / best.size(), tz = sz / best.size(), ty = c.y;
				server.runOnServer(s -> {
					ServerPlayer p = s.getPlayerList().getPlayers().get(0);
					p.teleportTo(s.overworld(), tx + 7, ty + 4, tz + 7, Set.of(), 135.0F, 25.0F, true);
				});
				ctx.waitTicks(60);
				ctx.getInput().pressKey(InputConstants.KEY_F1);
				TestCamera.lookAt(tx + 7, ty + 4, tz + 7, tx, ty + 1, tz);
				ctx.waitTicks(10);
				ctx.takeScreenshot(TestScreenshotOptions.of("patrouille_groupe"));
				TestCamera.active = false;
			}
			System.out.println("[PATROUILLE] fini");
		}
	}

	private static int find(int[] parent, int i) {
		while (parent[i] != i) i = parent[i] = parent[parent[i]];
		return i;
	}
}
