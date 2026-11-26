package minepiece.noah.world.village;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.mojang.datafixers.util.Pair;
import minepiece.noah.MinePiece;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.Vec3;

/**
 * Village de départ : à la création d'un NOUVEAU monde, on cherche une côte basse et assez plate au bord d'un vrai
 * océan, on y construit le village (voir {@link VillageBuilder}) et le point d'apparition du monde est déplacé sur sa
 * place. La zone autour est protégée ({@link SafeZone}).
 *
 * Choix du site (sur le relief « brut » du générateur, sans rien charger) :
 * - chaque candidat (grille de 16 blocs, en spirale) est noté : place sèche et plate, rivage à 16..60 blocs dans une
 *   direction cardinale, pleine mer derrière (de plus en plus profonde, biome océanique), terre continue entre la place
 *   et l'eau, part de terre ferme sous tout le plan du village (taverne, maisons, champs) ;
 * - recherche autour du point d'apparition vanilla, ou directement autour de l'océan le plus proche s'il est loin ;
 *   on garde la meilleure note, et l'on s'arrête dès qu'un site excellent est trouvé ;
 * - si rien n'est assez bon, seconde passe plus tolérante autour de l'océan le plus proche : le village a toujours
 *   la mer dès qu'il existe un océan dans un rayon de 4096 blocs (sinon, monde plat par exemple, il est construit sur
 *   place, sans quai).
 *
 * Une seule fois par monde : marqueur persistant VILLAGE_DONE sur l'Overworld (posé AVANT la construction, donc jamais
 * de second village, même après un plantage) ; un monde déjà joué (> 1 min) n'est jamais modifié.
 * Au premier passage, chaque joueur est placé exactement sur la place ; idem à chaque réapparition sans lit / ancre.
 */
public final class SpawnVillage {
	/** Rayon (blocs) de la recherche autour du point d'apparition vanilla. */
	private static final int SEARCH_RADIUS = 1024;
	/** Rayon de la recherche de l'océan le plus proche. */
	private static final int OCEAN_RADIUS = 4096;
	private static final int STEP = 16;
	/** Note à partir de laquelle un site est jugé excellent (on arrête de chercher). */
	private static final double GREAT = 93.0;
	/** Note minimale d'un site acceptable à la première passe. */
	private static final double GOOD = 70.0;

	/** Un bâtiment du village : repère local (lx le long de la façade, lz vers le fond, façade en lz = 0). */
	public record PlotInfo(String kind, int ax, int az, int y0, int w, int d, Rotation rot, Direction facing) {
		/** Centre du bloc local (lx, dy, lz) en coordonnées du monde. */
		public Vec3 world(double lx, double dy, double lz) {
			double x = lx - w / 2;
			double z = lz - d / 2;
			double rx = switch (rot) {
				case CLOCKWISE_90 -> -z;
				case CLOCKWISE_180 -> -x;
				case COUNTERCLOCKWISE_90 -> z;
				default -> x;
			};
			double rz = switch (rot) {
				case CLOCKWISE_90 -> x;
				case CLOCKWISE_180 -> -z;
				case COUNTERCLOCKWISE_90 -> -x;
				default -> z;
			};
			return new Vec3(ax + rx + 0.5, y0 + dy, az + rz + 0.5);
		}

		/** Direction du monde d'une direction locale (NORTH = vers la rue, devant la façade). */
		public Direction dir(Direction local) {
			return rot.rotate(local);
		}
	}

	/** Plan du dernier village construit pendant cette session (non sauvegardé ; sert aux tests visuels). */
	public record Layout(BlockPos plaza, BlockPos center, Direction sea, List<PlotInfo> plots, BlockPos landing, BlockPos pierEnd) {}

	public static volatile Layout lastLayout;

	private SpawnVillage() {}

	public static void init() {
		SafeZone.init();
		ServerLifecycleEvents.SERVER_STARTED.register(SpawnVillage::onStarted);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> onJoin(handler.getPlayer()));
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
			if (!alive && newPlayer.getRespawnConfig() == null) {
				sendToPlaza(newPlayer);
			}
		});
	}

	// ------------------------------------------------------------------ création

	private static void onStarted(MinecraftServer server) {
		ServerLevel level = server.overworld();
		if (level.getAttached(ModAttachments.VILLAGE_DONE) == null) {
			level.setAttached(ModAttachments.VILLAGE_DONE, Boolean.TRUE);
			if (level.getGameTime() <= 1200L) {
				SafeZone.bypass(() -> create(server, level));
			}
		} else {
			MinePiece.LOGGER.info("Village de départ déjà traité pour ce monde : rien à construire");
		}
		SafeZone.reload(server);
	}

	private static void create(MinecraftServer server, ServerLevel level) {
		long t0 = System.currentTimeMillis();
		try {
			Site site = find(level);
			long t1 = System.currentTimeMillis();
			VillageBuilder builder = new VillageBuilder(level, site.x, site.z, site.dir, level.getRandom());
			BlockPos spawn = builder.build();
			level.setAttached(ModAttachments.VILLAGE_SPAWN, spawn);
			level.setAttached(SafeZone.CENTER, builder.center());
			lastLayout = builder.layout();
			server.setRespawnData(LevelData.RespawnData.of(Level.OVERWORLD, spawn, site.dir == null ? 0.0F : site.dir.toYRot(), 0.0F));
			MinePiece.LOGGER.info("Village de départ construit en {} {} {} (mer : {} à {} blocs, quai : {}, note {}, {} bâtiments) : site en {} ms, construction en {} ms",
					spawn.getX(), spawn.getY(), spawn.getZ(), site.dir, site.shore, builder.hasDock(), String.format("%.1f", site.score),
					builder.buildingCount(), t1 - t0, System.currentTimeMillis() - t1);
		} catch (Exception e) {
			MinePiece.LOGGER.error("Impossible de construire le village de départ", e);
		}
	}

	private record Site(int x, int z, Direction dir, double score, int shore) {}

	@FunctionalInterface
	private interface Heights {
		/** Hauteur du dernier bloc solide (fond de l'eau pour les colonnes immergées). */
		int at(int x, int z);
	}

	private static Site find(ServerLevel level) {
		BlockPos o = level.getRespawnData().pos();
		ChunkGenerator gen = level.getChunkSource().getGenerator();
		if (gen instanceof FlatLevelSource) {
			MinePiece.LOGGER.info("Monde plat : village de départ construit sur place, sans quai");
			return new Site(o.getX(), o.getZ(), null, 0.0, -1);
		}
		RandomState rs = level.getChunkSource().randomState();
		int sea = level.getSeaLevel();
		Map<Long, Integer> cache = new HashMap<>();
		Heights h = (x, z) -> {
			int qx = x & ~3;
			int qz = z & ~3;
			return cache.computeIfAbsent(BlockPos.asLong(qx, 0, qz), k -> gen.getBaseHeight(qx, qz, Heightmap.Types.OCEAN_FLOOR_WG, level, rs) - 1);
		};
		Pair<BlockPos, Holder<Biome>> ocean = level.findClosestBiome3d(b -> b.is(BiomeTags.IS_OCEAN), o.atY(sea), OCEAN_RADIUS, 32, 64);
		if (ocean == null) {
			MinePiece.LOGGER.warn("Aucun océan à moins de {} blocs : village de départ construit sur place, sans quai", OCEAN_RADIUS);
			return new Site(o.getX(), o.getZ(), null, 0.0, -1);
		}
		BlockPos sea0 = ocean.getFirst();
		double oceanDist = Math.hypot(sea0.getX() - o.getX(), sea0.getZ() - o.getZ());
		// 1) côte la plus proche du point d'apparition (ou de l'océan le plus proche s'il est loin)
		Site best = oceanDist <= SEARCH_RADIUS - 256
				? spiral(level, h, sea, o.getX(), o.getZ(), (int) Math.min(SEARCH_RADIUS, oceanDist + 384), GOOD, false)
				: spiral(level, h, sea, sea0.getX(), sea0.getZ(), 512, GOOD, false);
		// 2) sinon, plus tolérant, autour de l'océan le plus proche
		if (best == null) {
			best = spiral(level, h, sea, sea0.getX(), sea0.getZ(), 768, 0.0, true);
		}
		if (best == null) {
			MinePiece.LOGGER.warn("Aucune côte utilisable près de l'océan {} : village construit sur place", sea0);
			return new Site(o.getX(), o.getZ(), null, 0.0, -1);
		}
		return best;
	}

	/** Recherche en spirale (carrés concentriques) : meilleur site de note >= min, arrêt dès un site excellent. */
	private static Site spiral(ServerLevel level, Heights h, int sea, int x0, int z0, int radius, double min, boolean relaxed) {
		int ox = Math.floorDiv(x0, 8) * 8;
		int oz = Math.floorDiv(z0, 8) * 8;
		Site best = null;
		for (int r = 0; r * STEP <= radius; r++) {
			for (int i = -r; i <= r; i++) {
				for (int j = -r; j <= r; j++) {
					if (Math.max(Math.abs(i), Math.abs(j)) != r) {
						continue;
					}
					int x = ox + i * STEP;
					int z = oz + j * STEP;
					Site s = evaluate(level, h, sea, x, z, relaxed);
					if (s == null) {
						continue;
					}
					// léger bonus de proximité (à note égale, le plus proche)
					s = new Site(s.x, s.z, s.dir, s.score - r * STEP / 256.0, s.shore);
					if (s.score >= min && (best == null || s.score > best.score)) {
						best = s;
					}
				}
			}
			if (best != null && best.score >= GREAT) {
				return best;
			}
		}
		return best;
	}

	/**
	 * Note d'un candidat (place en (cx, cz)) pour la meilleure direction de mer, ou null s'il ne convient pas.
	 * Plan du village dans le repère local (u vers la mer, v à droite) : du de -44 à +14, dv de -36 à +36.
	 */
	private static Site evaluate(ServerLevel level, Heights h, int sea, int cx, int cz, boolean relaxed) {
		int g0 = h.at(cx, cz);
		if (g0 < sea - 1 || g0 > sea + (relaxed ? 24 : 16)) {
			return null;
		}
		Site best = null;
		for (Direction dir : Direction.Plane.HORIZONTAL) {
			int ux = dir.getStepX();
			int uz = dir.getStepZ();
			int vx = dir.getClockWise().getStepX();
			int vz = dir.getClockWise().getStepZ();
			// rivage sur l'axe
			int shore = -1;
			for (int d = 16; d <= 60; d += 4) {
				if (h.at(cx + ux * d, cz + uz * d) < sea - 1) {
					shore = d;
					break;
				}
			}
			if (shore < 0) {
				continue;
			}
			// pleine mer derrière, de plus en plus profonde, biome océanique
			if (h.at(cx + ux * (shore + 12), cz + uz * (shore + 12)) >= sea - 3
					|| h.at(cx + ux * (shore + 28), cz + uz * (shore + 28)) >= sea - 4
					|| h.at(cx + ux * (shore + 52), cz + uz * (shore + 52)) >= sea - 4) {
				continue;
			}
			int bx = cx + ux * (shore + 24);
			int bz = cz + uz * (shore + 24);
			if (!level.getUncachedNoiseBiome(bx >> 2, sea >> 2, bz >> 2).is(BiomeTags.IS_OCEAN)) {
				continue;
			}
			// terre continue de la place jusqu'au rivage
			boolean continuous = true;
			for (int k = 4; k <= shore - 4; k += 4) {
				if (h.at(cx + ux * k, cz + uz * k) < sea - 1) {
					continuous = false;
					break;
				}
			}
			if (!continuous) {
				continue;
			}
			// terrain sous le plan du village
			int land = 0;
			int total = 0;
			int min = Integer.MAX_VALUE;
			int max = Integer.MIN_VALUE;
			int coreMin = Integer.MAX_VALUE;
			int coreMax = Integer.MIN_VALUE;
			boolean coreDry = true;
			int duMax = Math.min(14, shore - 6);
			for (int du = -44; du <= duMax; du += 6) {
				for (int dv = -36; dv <= 36; dv += 6) {
					int g = h.at(cx + ux * du + vx * dv, cz + uz * du + vz * dv);
					boolean dry = g >= sea - 1 && g <= sea + (relaxed ? 26 : 18);
					total++;
					if (dry) {
						land++;
						min = Math.min(min, g);
						max = Math.max(max, g);
					}
					if (Math.abs(du) <= 12 && Math.abs(dv) <= 12) {
						if (!dry) {
							coreDry = false;
						}
						coreMin = Math.min(coreMin, g);
						coreMax = Math.max(coreMax, g);
					}
				}
			}
			if (!coreDry || coreMax - coreMin > (relaxed ? 10 : 6)) {
				continue;
			}
			double frac = land / (double) total;
			if (!relaxed && frac < 0.6) {
				continue;
			}
			double score = frac * 100.0 - Math.max(0, (max - min) - 8) * 1.5 - Math.max(0, coreMax - coreMin - 3) * 2.0
					- Math.abs(shore - 30) * 0.15;
			if (best == null || score > best.score) {
				best = new Site(cx, cz, dir, score, shore);
			}
		}
		return best;
	}

	// ------------------------------------------------------------------ joueurs

	private static void onJoin(ServerPlayer p) {
		if (Boolean.TRUE.equals(p.getAttached(ModAttachments.VILLAGE_ARRIVED))) {
			return;
		}
		p.setAttached(ModAttachments.VILLAGE_ARRIVED, Boolean.TRUE);
		sendToPlaza(p);
	}

	private static void sendToPlaza(ServerPlayer p) {
		ServerLevel level = ((ServerLevel) p.level()).getServer().overworld();
		BlockPos spawn = level.getAttached(ModAttachments.VILLAGE_SPAWN);
		if (spawn == null) {
			return;
		}
		float yaw = level.getRespawnData().yaw();
		p.teleportTo(level, spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5, Set.of(), yaw, 0.0F, false);
	}
}
