package minepiece.noah.test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Set;

import minepiece.noah.MinePiece;
import minepiece.noah.world.SkyIslandData;
import minepiece.noah.world.SkyIslands;
import minepiece.noah.world.baratie.Baratie;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.Structure;

/**
 * Tournage de la bande-annonce, dans un VRAI monde (préréglage normal, graine TRAILER_SEED) avec les structures du mod
 * générées naturellement. TRAILER_ONLY choisit les plans ("scout" : repérage des lieux et mesure du temps de rendu).
 * Images : TRAILER_DIR/<plan>/f%05d.png, en 1920x1080.
 */
public class TrailerTest implements FabricClientGameTest {
	static final int W = 1920, H = 1080;
	static final Path OUT = Path.of(System.getenv().getOrDefault("TRAILER_DIR", "trailer"));
	static final String ONLY = System.getenv().getOrDefault("TRAILER_ONLY", "scout");
	static final String SEED = System.getenv().getOrDefault("TRAILER_SEED", "baratie");
	static final Path CACHE = Path.of(System.getenv().getOrDefault("TRAILER_WORLD_CACHE", "trailer_world"));
	static final ResourceKey<Structure> SHELLS = ResourceKey.create(Registries.STRUCTURE, MinePiece.id("shells_town"));

	static BlockPos baratie, shells, sky;
	static BlockPos bOrigin;
	static net.minecraft.world.level.block.Rotation bRot = net.minecraft.world.level.block.Rotation.NONE;

	/** Point local du Baratie (x vers la proue, z en travers, y = 0 au niveau de la mer) en coordonnées du monde. */
	static double[] bw(double x, double y, double z) {
		double rx = switch (bRot) {
			case CLOCKWISE_90 -> -z;
			case CLOCKWISE_180 -> -x;
			case COUNTERCLOCKWISE_90 -> z;
			default -> x;
		};
		double rz = switch (bRot) {
			case CLOCKWISE_90 -> x;
			case CLOCKWISE_180 -> -z;
			case COUNTERCLOCKWISE_90 -> -x;
			default -> z;
		};
		return new double[] {bOrigin.getX() + rx + 0.5, bOrigin.getY() + y, bOrigin.getZ() + rz + 0.5};
	}

	/** Clé de caméra : œil et cible, en coordonnées locales du Baratie. */
	static double[] bk(double ex, double ey, double ez, double tx, double ty, double tz) {
		double[] e = bw(ex, ey, ez), t = bw(tx, ty, tz);
		return new double[] {e[0], e[1], e[2], t[0], t[1], t[2]};
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		// petite fenêtre : les images d'attente coûtent peu ; les captures sont rendues à part en 1920x1080
		ctx.getInput().resizeWindow(640, 360);
		ctx.runOnClient(mc -> {
			mc.options.renderDistance().set(RD);
			mc.options.fov().set(70);
		});
		TestSingleplayerContext sp = ctx.worldBuilder().adjustSettings(st -> {
			var presets = st.getSettings().worldgenLoadContext().lookupOrThrow(Registries.WORLD_PRESET);
			st.setWorldType(new WorldCreationUiState.WorldTypeEntry(presets.getOrThrow(WorldPresets.NORMAL)));
			st.setSeed(SEED);
			st.setGenerateStructures(true);
		}).create();
		Path save = sp.getWorldSave().getSaveDirectory();
		if (Files.exists(CACHE.resolve("level.dat"))) {
			// monde déjà généré lors d'un tournage précédent (même graine) : on le reprend tel quel
			sp.close();
			copyTree(CACHE, save);
			sp = sp.getWorldSave().open();
			MinePiece.LOGGER.info("[TRAILER] monde repris du cache {}", CACHE);
		}
		try {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(40);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			ctx.setScreen(() -> null);
			server.runCommand("weather clear");
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule advance_weather false");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamerule show_advancement_messages false");
			server.runOnServer(TrailerTest::locate);
			server.runOnServer(s -> player(s).setGameMode(GameType.SPECTATOR));
			ctx.runOnClient(mc -> {
				mc.options.setCameraType(CameraType.FIRST_PERSON);
				if (!mc.gui.hud.isHidden()) {
					mc.gui.hud.toggle();
				}
			});
			if (ONLY.contains("scout1")) {
				scout(ctx, sp);
			}
			if (ONLY.contains("scout2")) {
				scout2(ctx, sp);
			}
			server.runCommand("xpadd @a 1000000000");
			server.runCommand("xpadd @a 1000000000");
			scenery(ctx, sp);
			powers(ctx, sp);
			adventure(ctx, sp);
			TestCamera.active = false;
		} finally {
			sp.close();
			copyTree(save, CACHE);
		}
	}

	/** Sauvegarde le monde sur disque puis le copie dans le cache (au cas où le tournage s'interromprait). */
	static void saveCache(TestSingleplayerContext sp) {
		sp.getServer().runCommand("save-all flush");
		copyTree(sp.getWorldSave().getSaveDirectory(), CACHE);
	}

	/** Copie récursive (remplace les fichiers existants), sans le verrou de session. */
	static void copyTree(Path from, Path to) {
		try (var files = Files.walk(from)) {
			for (Path f : (Iterable<Path>) files::iterator) {
				Path dest = to.resolve(from.relativize(f).toString());
				if (Files.isDirectory(f)) {
					Files.createDirectories(dest);
				} else if (!f.getFileName().toString().equals("session.lock")) {
					Files.copy(f, dest, StandardCopyOption.REPLACE_EXISTING);
				}
			}
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
	}

	/** Génère (côté serveur, sans rendu) tous les chunks à moins de r chunks de (x, z). */
	static void generate(TestSingleplayerContext sp, double x, double z, int r) {
		long t0 = System.nanoTime();
		sp.getServer().runOnServer(s -> {
			ServerLevel level = s.overworld();
			int cx = (int) Math.floor(x) >> 4, cz = (int) Math.floor(z) >> 4;
			for (int dx = -r; dx <= r; dx++) {
				for (int dz = -r; dz <= r; dz++) {
					level.getChunk(cx + dx, cz + dz);
				}
			}
		});
		MinePiece.LOGGER.info("[TRAILER] {} chunks générés autour de ({}, {}) en {} s", (2 * r + 1) * (2 * r + 1), (int) x, (int) z,
				(System.nanoTime() - t0) / 1e9);
	}

	static void locate(MinecraftServer s) {
		ServerLevel level = s.overworld();
		BlockPos spawn = level.getRespawnData().pos();
		var reg = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		baratie = level.findNearestMapStructure(HolderSet.direct(reg.getOrThrow(Baratie.KEY)), spawn, 100, false);
		shells = level.findNearestMapStructure(HolderSet.direct(reg.getOrThrow(SHELLS)), spawn, 100, false);
		if (baratie != null) {
			var holder = reg.getOrThrow(Baratie.KEY);
			var start = level.getChunk(baratie.getX() >> 4, baratie.getZ() >> 4).getStartForStructure(holder.value());
			if (start != null) {
				for (var piece : start.getPieces()) {
					if (piece instanceof minepiece.noah.world.baratie.BaratiePiece bp) {
						bOrigin = bp.origin();
						bRot = bp.rotation();
					}
				}
			}
			MinePiece.LOGGER.info("[TRAILER] Baratie : origine {} rotation {}", bOrigin, bRot);
		}
		SkyIslands.Island i = SkyIslands.locate(level, spawn, 4);
		SkyIslandData data = SkyIslandData.get();
		sky = i == null || data == null ? null : i.center(data);
		MinePiece.LOGGER.info("[TRAILER] graine {} : apparition {}, Baratie {}, Shells Town {}, île céleste {} (taille {})", SEED, spawn, baratie,
				shells, sky, data == null ? "-" : data.width() + "x" + data.height + "x" + data.length());
	}

	/** Repérage : quelques vues fixes à l'aube autour du Baratie, temps de rendu mesuré. */
	static void scout(ClientGameTestContext ctx, TestSingleplayerContext sp) {
		if (baratie == null) {
			return;
		}
		sp.getServer().runCommand("time set 23200");
		double bx = baratie.getX(), bz = baratie.getZ();
		double[][] views = {{bx - 60, 72, bz - 40, bx, 66, bz}, {bx + 80, 90, bz + 10, bx, 66, bz}, {bx - 20, 64, bz + 70, bx + 40, 70, bz - 20}};
		for (int v = 0; v < views.length; v++) {
			double[] c = views[v];
			sp.getServer().runOnServer(s -> player(s).teleportTo(s.overworld(), c[0], c[1], c[2], Set.of(), 0, 0, true));
			TestCamera.lookAt(c[0], c[1], c[2], c[3], c[4], c[5]);
			ctx.waitTicks(20);
			long t0 = System.nanoTime();
			try {
				sp.getConnection().waitForChunksRender(false, 1200);
			} catch (AssertionError e) {
				MinePiece.LOGGER.warn("[TRAILER] chunks pas tous affichés (vue {})", v);
			}
			long t1 = System.nanoTime();
			ctx.waitTicks(20);
			long t2 = System.nanoTime();
			for (int k = 0; k < 3; k++) {
				ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "scout_%d_%d", v, k)).withSize(W, H)
						.withDestinationDir(OUT.resolve("scout")).disableCounterPrefix());
			}
			long t3 = System.nanoTime();
			MinePiece.LOGGER.info("[TRAILER] vue {} : chunks {} s, capture {} s/image", v, (t1 - t0) / 1e9, (t3 - t2) / 3e9);
		}
	}

	/** Repérage 2 : Shells Town, village de départ, île céleste, Baratie au couchant. */
	static void scout2(ClientGameTestContext ctx, TestSingleplayerContext sp) {
		var layout = sp.getServer().computeOnServer(s -> minepiece.noah.world.village.SpawnVillage.lastLayout);
		MinePiece.LOGGER.info("[TRAILER] village {}", layout == null ? "aucun" : layout.center() + " mer " + layout.sea());
		if (shells != null) {
			double x = shells.getX(), z = shells.getZ();
			still(ctx, sp, "shells_1", 6000, x - 120, 130, z - 120, x + 40, 64, z + 40);
			still(ctx, sp, "shells_2", 6000, x + 136, 110, z + 136, x + 136 - 120, 64, z + 136 - 120);
			still(ctx, sp, "shells_3", 6000, x + 136, 200, z + 152, x + 136, 64, z + 151);
		}
		if (layout != null) {
			var c = layout.center();
			still(ctx, sp, "village_1", 6000, c.getX() - 70, c.getY() + 50, c.getZ() - 40, c.getX(), c.getY(), c.getZ());
		}
		if (sky != null) {
			double x = sky.getX(), y = sky.getY(), z = sky.getZ();
			still(ctx, sp, "sky_1", 6000, x - 300, 140, z - 200, x, y, z);
			still(ctx, sp, "sky_2", 23200, x - 340, 70, z + 40, x, y + 20, z);
			still(ctx, sp, "sky_3", 6000, x, y + 60, z, x + 60, y, z + 40);
		}
		if (baratie != null) {
			still(ctx, sp, "baratie_couchant", 12600, baratie.getX() + 60, 80, baratie.getZ() + 60, baratie.getX() + 8, 68, baratie.getZ() + 8);
		}
	}

	/** Une vue fixe : joueur (spectateur) amené sur place, chunks téléchargés et affichés, capture 1080p. */
	static void still(ClientGameTestContext ctx, TestSingleplayerContext sp, String name, long time, double x, double y, double z,
			double tx, double ty, double tz) {
		goTo(ctx, sp, x, y, z, time);
		TestCamera.lookAt(x, y, z, tx, ty, tz);
		ctx.waitTicks(10);
		ctx.takeScreenshot(TestScreenshotOptions.of(name).withSize(W, H).withDestinationDir(OUT.resolve("scout")).disableCounterPrefix());
	}

	/** Amène le joueur (spectateur) en (x, y, z) et attend que tous les chunks autour soient générés, reçus et affichés. */
	static void goTo(ClientGameTestContext ctx, TestSingleplayerContext sp, double x, double y, double z, long time) {
		generate(sp, x, z, RD + 1);
		sp.getServer().runCommand("time set " + time);
		sp.getServer().runOnServer(s -> player(s).teleportTo(s.overworld(), x, y, z, Set.of(), 0, 0, true));
		long t0 = System.nanoTime();
		ctx.waitTicks(10);
		try {
			sp.getConnection().waitForChunksDownload(300);
			sp.getConnection().waitForChunksRender(false, 250);
		} catch (AssertionError e) {
			MinePiece.LOGGER.warn("[TRAILER] chunks pas tous prêts en ({}, {}, {}) : {}", (int) x, (int) y, (int) z, e.getMessage());
		}
		ctx.waitTicks(10);
		MinePiece.LOGGER.info("[TRAILER] lieu ({}, {}, {}) prêt en {} s", (int) x, (int) y, (int) z, (System.nanoTime() - t0) / 1e9);
		saveCache(sp);
	}

	// ------------------------------------------------------------------------------------------------ tournage

	/** Trajectoire de caméra : pour u dans [0, 1], {œil x, y, z, cible x, y, z}. */
	interface Cam {
		double[] at(double u);
	}

	/** Trajectoire lisse (Catmull-Rom) passant par les clés, parcourue avec un départ et une arrivée en douceur. */
	static Cam spline(double[]... keys) {
		return spline(true, keys);
	}

	static Cam spline(boolean ease, double[]... keys) {
		return u -> {
			double e = ease ? u * u * (3 - 2 * u) : u;
			double x = e * (keys.length - 1);
			int i = Math.min((int) Math.floor(x), keys.length - 2);
			double t = x - i;
			double[] p0 = keys[Math.max(i - 1, 0)], p1 = keys[i], p2 = keys[i + 1], p3 = keys[Math.min(i + 2, keys.length - 1)];
			double[] r = new double[6];
			for (int k = 0; k < 6; k++) {
				r[k] = 0.5 * ((2 * p1[k]) + (-p0[k] + p2[k]) * t + (2 * p0[k] - 5 * p1[k] + 4 * p2[k] - p3[k]) * t * t
						+ (-p0[k] + 3 * p1[k] - 3 * p2[k] + p3[k]) * t * t * t);
			}
			return r;
		};
	}

	/** Orbite autour de (cx, cy, cz) : rayon, hauteur de la caméra, angles de départ et d'arrivée (degrés). */
	static Cam orbit(double cx, double cy, double cz, double radius, double camY, double a0, double a1, boolean ease) {
		return u -> {
			double e = ease ? u * u * (3 - 2 * u) : u;
			double a = Math.toRadians(a0 + (a1 - a0) * e);
			return new double[] {cx + Math.cos(a) * radius, camY, cz + Math.sin(a) * radius, cx, cy, cz};
		};
	}

	/** Action côté serveur lancée au tick donné du plan (avant que ce tick ne soit joué). */
	interface TickAction {
		void run(MinecraftServer s, int tick);
	}

	static final int FPS = 60;
	static final int RD = Integer.parseInt(System.getenv().getOrDefault("TRAILER_RD", "12"));
	static final int PREROLL = Integer.parseInt(System.getenv().getOrDefault("TRAILER_PREROLL", "40"));

	/**
	 * Filme un plan : frames images à 60 i/s ; le monde est figé et avancé d'un tick toutes les "sub" images (sub = 3 :
	 * vitesse réelle ; 6 ou 12 : vrai ralenti, images intermédiaires calculées par le jeu). La caméra suit cam. Journaux
	 * des sons (sounds.tsv) et de la caméra (camera.tsv) enregistrés avec les images.
	 */
	static void film(ClientGameTestContext ctx, TestSingleplayerContext sp, String name, int frames, int sub, Cam cam, TickAction action) {
		film(ctx, sp, name, frames, f -> 1.0 / sub, cam, action);
	}

	/**
	 * Comme film, mais la vitesse peut varier : rate(f) = ticks de jeu entre l'image f et la suivante (1/3 : vitesse
	 * réelle à 60 i/s ; 1/12 : ralenti x4). Les images intermédiaires sont calculées par le jeu (vrai ralenti).
	 */
	static void film(ClientGameTestContext ctx, TestSingleplayerContext sp, String name, int frames, java.util.function.IntToDoubleFunction rate,
			Cam cam, TickAction action) {
		TestServerContext server = sp.getServer();
		Path dir = OUT.resolve(name);
		StringBuilder camLog = new StringBuilder();
		TestCamera.freezeWithWorld = true;
		server.runCommand("tick freeze");
		ctx.waitTicks(3);
		// pré-chargement : la caméra est posée à son point de départ le temps que les chunks autour s'affichent
		double[] c0 = cam.at(0);
		TestCamera.lookAt(c0[0], c0[1], c0[2], c0[3], c0[4], c0[5]);
		ctx.waitTicks(PREROLL);
		SoundLog.start();
		long t0 = System.nanoTime();
		int stepped = 0;
		double time = 0;
		for (int f = 0; f < frames; f++) {
			SoundLog.frame = f;
			while (stepped <= (int) Math.floor(time + 1e-9)) {
				if (action != null) {
					int t = stepped;
					server.runOnServer(s -> action.run(s, t));
				}
				server.runCommand("tick step 1");
				ctx.waitTicks(3);
				stepped++;
			}
			float delta = (float) (time - Math.floor(time + 1e-9));
			double[] c = cam.at(frames == 1 ? 0 : f / (double) (frames - 1));
			TestCamera.lookAt(c[0], c[1], c[2], c[3], c[4], c[5]);
			camLog.append(String.format(Locale.ROOT, "%d\t%.3f\t%.3f\t%.3f\t%.3f\t%.3f\t%.4f%n", f, c[0], c[1], c[2], TestCamera.yaw, TestCamera.pitch, time));
			ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "f%05d", f)).withDeltaTicks(Math.max(0, Math.min(0.999F, delta)))
					.withSize(W, H).withDestinationDir(dir).disableCounterPrefix());
			time += rate.applyAsDouble(f);
		}
		SoundLog.save(dir.resolve("sounds.tsv"));
		try {
			Files.writeString(dir.resolve("camera.tsv"), camLog);
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
		server.runCommand("tick unfreeze");
		TestCamera.freezeWithWorld = false;
		ctx.waitTicks(3);
		MinePiece.LOGGER.info("[TRAILER] plan {} : {} images en {} s", name, frames, (System.nanoTime() - t0) / 1e9);
	}

	static boolean want(String shot) {
		for (String s : ONLY.split(",")) {
			if (!s.isBlank() && (shot.equals(s.trim()) || shot.startsWith(s.trim() + "_") || s.trim().equals("all"))) {
				return true;
			}
		}
		return false;
	}

	// ------------------------------------------------------------------------------------------------ paysages

	static final double[] VILLAGE = {544.5, 69, 452.5};

	/** Île céleste : {hauteur du sol au centre, x du bord ouest, sol au bord ouest, z du centre}. */
	static double[] skyInfo(TestSingleplayerContext sp) {
		return sp.getServer().computeOnServer(s -> {
			ServerLevel level = s.overworld();
			int cx = sky.getX(), cz = sky.getZ();
			var NL = net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES;
			level.getChunk(cx >> 4, cz >> 4);
			int g = level.getHeight(NL, cx, cz);
			int ex = cx, ey = g;
			for (int x = cx - 300; x < cx; x++) {
				level.getChunk(x >> 4, cz >> 4);
				int h = level.getHeight(NL, x, cz);
				if (h >= g - 10 && h > 150) {
					ex = x;
					ey = h;
					break;
				}
			}
			MinePiece.LOGGER.info("[TRAILER] île céleste : sol au centre {}, bord ouest x={} y={}", g, ex, ey);
			return new double[] {g, ex, ey, cz};
		});
	}

	/** Hauteur de la canopée (feuilles comprises) en (x, z). */
	static int canopy(TestSingleplayerContext sp, double x, double z) {
		return sp.getServer().computeOnServer(s -> {
			ServerLevel level = s.overworld();
			level.getChunk((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4);
			return level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(x), (int) Math.floor(z));
		});
	}

	static void scenery(ClientGameTestContext ctx, TestSingleplayerContext sp) {
		TestCamera.hideHud = false;
		if (baratie != null && bOrigin != null && (want("s11") || want("s12") || want("s25") || want("s26") || want("s51"))) {
			double[] c = bw(0, 0, 0);
			double cx = c[0], cy = c[1], cz = c[2];
			goTo(ctx, sp, cx - 60, cy + 20, cz + 20, 23200);
			specView(ctx, sp, cx - 60, cy + 20, cz + 20);
			if (want("s11")) {
				// l'océan à l'aube, au ras de l'eau, vers le soleil : la silhouette du Baratie au loin
				film(ctx, sp, "s11_ocean", 260, 3, spline(false,
						new double[] {cx - 235, cy + 2.6, cz + 22, cx, cy + 12, cz},
						new double[] {cx - 190, cy + 2.2, cz + 17, cx, cy + 11, cz}), null);
			}
			if (want("s12")) {
				// révélation du Baratie : la caméra part de l'eau et s'élève en reculant
				film(ctx, sp, "s12_baratie", 260, 3, spline(
						new double[] {cx - 48, cy + 1.6, cz + 52, cx + 4, cy + 9, cz},
						new double[] {cx - 66, cy + 16, cz + 66, cx + 4, cy + 13, cz},
						new double[] {cx - 84, cy + 34, cz + 78, cx + 2, cy + 14, cz}), null);
			}
			if (want("s25")) {
				sp.getServer().runCommand("time set 12550");
				ctx.waitTicks(5);
				// le Baratie au couchant : orbite lente, soleil derrière
				film(ctx, sp, "s25_baratie_couchant", 190, 3, orbit(cx, cy + 12, cz, 82, cy + 24, -28, 2, false), null);
			}
			if (want("s26")) {
				logPose(ctx, sp);
			}
			if (want("s51")) {
				finalShot(ctx, sp);
			}
		}
		if (shells != null && (want("s21") || want("s22"))) {
			double x = shells.getX(), z = shells.getZ();
			goTo(ctx, sp, x - 40, 120, z - 40, 1000);
			specView(ctx, sp, x - 40, 120, z - 40);
			if (want("s21")) {
				film(ctx, sp, "s21_shells_air", 190, 3, spline(
						new double[] {x - 130, 128, z - 130, x + 40, 64, z + 40},
						new double[] {x - 96, 112, z - 104, x + 46, 68, z + 44}), null);
			}
			if (want("s22")) {
				// vers la base de la Marine, au-dessus des toits
				film(ctx, sp, "s22_shells_low", 190, 3, spline(
						new double[] {x - 30, 116, z - 30, x + 80, 100, z + 80},
						new double[] {x + 8, 111, z + 8, x + 86, 98, z + 86}), null);
			}
		}
		if (want("s23")) {
			double vx = VILLAGE[0], vy = VILLAGE[1], vz = VILLAGE[2];
			goTo(ctx, sp, vx, vy + 40, vz, 2000);
			specView(ctx, sp, vx, vy + 40, vz);
			film(ctx, sp, "s23_village", 190, 3, orbit(vx, vy + 2, vz, 74, vy + 34, 125, 160, false), null);
		}
		if (sky != null && (want("s13") || want("s24"))) {
			double[] info = skyInfo(sp);
			double sx = sky.getX(), sz = sky.getZ(), g = info[0];
			goTo(ctx, sp, sx - 200, g, sz, 23200);
			specView(ctx, sp, sx - 200, g, sz);
			if (want("s13")) {
				// l'île céleste à l'aube : la caméra monte depuis l'océan, assez près pour que l'île sorte du brouillard
				specView(ctx, sp, sx - 250, g, sz);
				film(ctx, sp, "s13_ile_celeste", 190, 3, spline(
						new double[] {sx - 330, 78, sz + 70, sx - 40, g - 24, sz},
						new double[] {sx - 318, 158, sz + 60, sx - 40, g + 8, sz}), null);
			}
			if (want("s24")) {
				sp.getServer().runCommand("time set 5000");
				// le bord de l'île : la caméra longe la falaise de nuages puis passe au-dessus de la forêt
				double ex = info[1], ey = info[2], ez = sz + 10;
				specView(ctx, sp, ex + 20, ey + 10, ez);
				int c1 = Math.max(canopy(sp, ex - 15, ez), (int) ey) + 6, c2 = Math.max(canopy(sp, ex + 30, ez), (int) ey) + 10;
				int c3 = Math.max(canopy(sp, ex + 80, ez), (int) ey) + 10;
				film(ctx, sp, "s24_ile_vol", 190, 3, spline(false,
						new double[] {ex - 46, ey - 14, ez, ex + 20, ey - 6, ez},
						new double[] {ex - 15, Math.max(ey + 6, c1), ez, ex + 45, ey + 8, ez},
						new double[] {ex + 30, Math.max(c2, c3), ez, ex + 120, c3 - 4, ez}), null);
			}
		}
	}

	/** Le joueur, spectateur, posé à côté de la caméra (chunks chargés autour), vue sans interface. */
	static void specView(ClientGameTestContext ctx, TestSingleplayerContext sp, double x, double y, double z) {
		sp.getServer().runOnServer(s -> {
			ServerPlayer p = player(s);
			p.setGameMode(GameType.SPECTATOR);
			p.teleportTo(s.overworld(), x, y, z, Set.of(), 0, 0, true);
		});
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		ctx.waitTicks(10);
	}

	/** Vue de dessus (repérage). */
	static void stillTop(ClientGameTestContext ctx, TestSingleplayerContext sp, String name, double x, double z) {
		TestCamera.lookAt(x, 300, z, x + 0.01, 0, z);
		ctx.waitTicks(5);
		ctx.takeScreenshot(TestScreenshotOptions.of(name).withSize(W, H).withDestinationDir(OUT.resolve("scout")).disableCounterPrefix());
	}

	/** Le Log Pose en main, à la 1re personne, sur le pont du Baratie au crépuscule. */
	static void logPose(ClientGameTestContext ctx, TestSingleplayerContext sp) {
		double[] feet = stern(sp);
		sp.getServer().runCommand("time set 12700");
		actor(ctx, sp, null, feet[0], feet[1], feet[2], 80, 0, GameType.SURVIVAL);
		sp.getServer().runOnServer(s -> {
			ServerPlayer p = player(s);
			p.getInventory().clearContent();
			p.getInventory().setSelectedSlot(0);
			p.getInventory().setItem(0, new net.minecraft.world.item.ItemStack(minepiece.noah.item.ModItems.LOG_POSE));
			p.getAbilities().flying = false;
			p.onUpdateAbilities();
		});
		TestCamera.active = false;
		TestCamera.hideHud = true;   // interface masquée, mais pas les mains
		ctx.runOnClient(mc -> {
			mc.options.setCameraType(CameraType.FIRST_PERSON);
			if (mc.gui.hud.isHidden()) {
				mc.gui.hud.toggle();
			}
		});
		// le joueur tourne lentement la tête vers le large, au couchant
		float yaw0 = 55, yaw1 = 95;
		int frames = 190;
		ctx.waitTicks(PREROLL);
		filmFirstPerson(ctx, sp, "s26_log_pose", frames, (f) -> new float[] {yaw0 + (yaw1 - yaw0) * smooth(f / (float) (frames - 1)), 6 - 4 * smooth(f / (float) (frames - 1))});
		TestCamera.hideHud = false;
		ctx.runOnClient(mc -> {
			if (!mc.gui.hud.isHidden()) {
				mc.gui.hud.toggle();
			}
		});
	}

	static float smooth(float u) {
		return u * u * (3 - 2 * u);
	}

	interface Look {
		float[] at(int frame);
	}

	/** Plan à la 1re personne (vraie vue du joueur, mains visibles) : l'orientation du regard suit look. */
	static void filmFirstPerson(ClientGameTestContext ctx, TestSingleplayerContext sp, String name, int frames, Look look) {
		TestServerContext server = sp.getServer();
		Path dir = OUT.resolve(name);
		StringBuilder camLog = new StringBuilder();
		TestCamera.freezeWithWorld = true;
		server.runCommand("tick freeze");
		ctx.waitTicks(3);
		SoundLog.start();
		for (int f = 0; f < frames; f++) {
			SoundLog.frame = f;
			float[] yp = look.at(f);
			ctx.runOnClient(mc -> {
				mc.player.setYRot(yp[0]);
				mc.player.setXRot(yp[1]);
				mc.player.yRotO = yp[0];
				mc.player.xRotO = yp[1];
				mc.player.setYHeadRot(yp[0]);
			});
			if (f % 3 == 0) {
				server.runCommand("tick step 1");
				ctx.waitTicks(3);
			}
			var pos = ctx.computeOnClient(mc -> mc.player.getEyePosition());
			camLog.append(String.format(Locale.ROOT, "%d\t%.3f\t%.3f\t%.3f\t%.3f\t%.3f%n", f, pos.x, pos.y, pos.z, yp[0], yp[1]));
			ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "f%05d", f)).withDeltaTicks((f % 3) / 3.0F)
					.withSize(W, H).withDestinationDir(dir).disableCounterPrefix());
		}
		SoundLog.save(dir.resolve("sounds.tsv"));
		try {
			Files.writeString(dir.resolve("camera.tsv"), camLog);
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
		server.runCommand("tick unfreeze");
		TestCamera.freezeWithWorld = false;
		ctx.waitTicks(3);
	}

	/** La poupe du Baratie (côté ouest) : premier point du pont en venant du large, puis trois blocs vers l'intérieur. */
	static double[] stern(TestSingleplayerContext sp) {
		return sp.getServer().computeOnServer(s -> {
			ServerLevel level = s.overworld();
			for (int lx = -45; lx < 0; lx++) {
				double[] w = bw(lx, 0, 0);
				BlockPos top = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
						BlockPos.containing(w[0], 0, w[2]));
				if (level.getBlockState(top.below()).getFluidState().isEmpty()) {
					double[] in = bw(lx + 3, 0, 0);
					int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(in[0]), (int) Math.floor(in[2]));
					MinePiece.LOGGER.info("[TRAILER] pont du Baratie : x local {} -> {}", lx + 3, y);
					return new double[] {in[0], y, in[2]};
				}
			}
			return bw(-20, 3, 0);
		});
	}

	/** Plan final : le héros sur la poupe du Baratie face au couchant ; la caméra s'écarte au-dessus de la mer et s'élève. */
	static void finalShot(ClientGameTestContext ctx, TestSingleplayerContext sp) {
		double[] a = stern(sp);
		float yaw = 90;
		sp.getServer().runCommand("time set 12450");
		actor(ctx, sp, minepiece.noah.data.DevilFruit.MOKU_MOKU_NO_MI, a[0], a[1], a[2], yaw, -4, GameType.SURVIVAL);
		sp.getServer().runOnServer(s -> {
			ServerPlayer p = player(s);
			p.getInventory().clearContent();
		});
		ctx.waitTicks(10);
		film(ctx, sp, "s51_final", 200, 3, spline(
				rk(a, yaw, -2.8, 0.9, 1.9, 8, 0, 1.6),
				rk(a, yaw, -1, 9, 5, 10, 0, 1.0),
				rk(a, yaw, 6, 22, 13, 10, -2, 0.5)), null);
	}

	// ------------------------------------------------------------------------------------------------ pouvoirs

	/**
	 * Terrains d'essai autour du village (hors zone sûre) : sol sec et plat, les plus proches d'abord, sur une grille de
	 * 42 blocs pour que les pouvoirs ne se gênent pas. Toujours les mêmes d'un tournage à l'autre (même graine).
	 */
	static java.util.List<double[]> arena(TestSingleplayerContext sp, int n) {
		// liste calculée une seule fois puis gardée avec le monde : les terrains abîmés par un pouvoir ne la décalent pas
		Path saved = CACHE.resolve("arena.txt");
		try {
			if (Files.exists(saved)) {
				java.util.List<double[]> out = new java.util.ArrayList<>();
				for (String line : Files.readAllLines(saved)) {
					String[] v = line.trim().split(" ");
					if (v.length == 3) {
						out.add(new double[] {Double.parseDouble(v[0]), Double.parseDouble(v[1]), Double.parseDouble(v[2])});
					}
				}
				if (out.size() >= n) {
					return out.subList(0, n);
				}
			}
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
		java.util.List<double[]> found = arenaSearch(sp, Math.max(n, 20));
		try {
			Files.createDirectories(CACHE);
			StringBuilder b = new StringBuilder();
			for (double[] a : found) {
				b.append(String.format(Locale.ROOT, "%.1f %.1f %.1f%n", a[0], a[1], a[2]));
			}
			Files.writeString(saved, b);
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
		return found.subList(0, Math.min(n, found.size()));
	}

	static java.util.List<double[]> arenaSearch(TestSingleplayerContext sp, int n) {
		return sp.getServer().computeOnServer(s -> {
			ServerLevel level = s.overworld();
			var NL = net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES;
			java.util.List<double[]> cand = new java.util.ArrayList<>();
			for (int gx = -9; gx <= 9; gx++) {
				for (int gz = -9; gz <= 9; gz++) {
					double d = Math.sqrt(gx * gx + gz * gz) * 42;
					if (d >= 120) {
						cand.add(new double[] {VILLAGE[0] + gx * 42, VILLAGE[2] + gz * 42, d});
					}
				}
			}
			cand.sort(java.util.Comparator.comparingDouble(c -> c[2]));
			java.util.List<double[]> out = new java.util.ArrayList<>();
			for (double[] c : cand) {
				if (out.size() >= n) {
					break;
				}
				int x = (int) Math.floor(c[0]), z = (int) Math.floor(c[1]);
				level.getChunk(x >> 4, z >> 4);
				int y = level.getHeight(NL, x, z);
				if (y < 63 || !level.getBlockState(new BlockPos(x, y - 1, z)).getFluidState().isEmpty()) {
					continue;
				}
				int max = y, min = y;
				boolean dry = true;
				for (int dx = -12; dx <= 12 && dry; dx += 6) {
					for (int dz = -12; dz <= 12; dz += 6) {
						level.getChunk((x + dx) >> 4, (z + dz) >> 4);
						int h = level.getHeight(NL, x + dx, z + dz);
						max = Math.max(max, h);
						min = Math.min(min, h);
						if (!level.getBlockState(new BlockPos(x + dx, h - 1, z + dz)).getFluidState().isEmpty()) {
							dry = false;
							break;
						}
					}
				}
				if (dry && max - min <= 6) {
					out.add(new double[] {x + 0.5, y, z + 0.5});
				}
			}
			MinePiece.LOGGER.info("[TRAILER] {} terrains d'essai trouvés : {}", out.size(),
					out.stream().map(a -> (int) a[0] + "," + (int) a[2]).toList());
			return out;
		});
	}

	record Power(String name, minepiece.noah.data.DevilFruit fruit, int slot, int hold, int frames, long time) {}

	static void powers(ClientGameTestContext ctx, TestSingleplayerContext sp) {
		Power[] list = {
				new Power("p_gura", minepiece.noah.data.DevilFruit.GURA_GURA_NO_MI, 2, 0, 240, 12000),
				new Power("p_mera", minepiece.noah.data.DevilFruit.MERA_MERA_NO_MI, 2, 14, 240, 12000),
				new Power("p_goro", minepiece.noah.data.DevilFruit.GORO_GORO_NO_MI, 1, 0, 240, 18000),
				new Power("p_hie", minepiece.noah.data.DevilFruit.HIE_HIE_NO_MI, 2, 22, 240, 12000),
				new Power("p_moku", minepiece.noah.data.DevilFruit.MOKU_MOKU_NO_MI, 3, 0, 300, 12000),
				new Power("p_phoenix", minepiece.noah.data.DevilFruit.TORI_TORI_NO_MI_PHOENIX, 0, 0, 330, 12000),
				new Power("p_zushi", minepiece.noah.data.DevilFruit.ZUSHI_ZUSHI_NO_MI, 2, 24, 300, 12000),
				new Power("p_bomu", minepiece.noah.data.DevilFruit.BOMU_BOMU_NO_MI, 0, 0, 200, 12000),
				new Power("p_supa", minepiece.noah.data.DevilFruit.SUPA_SUPA_NO_MI, 2, 0, 220, 12000),
				new Power("p_ishi", minepiece.noah.data.DevilFruit.ISHI_ISHI_NO_MI, 2, 0, 360, 12000),
				new Power("p_bara", minepiece.noah.data.DevilFruit.BARA_BARA_NO_MI, 3, 0, 240, 12000),
				new Power("p_ushi", minepiece.noah.data.DevilFruit.USHI_USHI_NO_MI, 2, 0, 300, 12000),
		};
		boolean any = want("p_fruits");
		for (Power pw : list) {
			any |= want(pw.name());
		}
		if (!any) {
			return;
		}
		java.util.List<double[]> spots = arena(sp, 20);
		if (spots.size() < 20) {
			return;
		}
		double[] first = spots.get(0);
		goTo(ctx, sp, first[0] + 40, first[1] + 20, first[2] + 40, 12000);
		if (want("p_fruits")) {
			fruitsRow(ctx, sp, spots.get(12));
		}
		for (int i = 0; i < list.length && i < spots.size(); i++) {
			Power pw = list[i];
			if (!want(pw.name())) {
				continue;
			}
			// reprises : terrains neufs pour les plans dont le terrain d'origine a été abîmé
			double[] a = spots.get(pw.name().equals("p_bara") ? 17 : pw.name().equals("p_zushi") ? 18 : i);
			float yaw = 90;   // le joueur regarde vers l'ouest (le couchant)
			goTo(ctx, sp, a[0] + 6, a[1] + 4, a[2] + 4, pw.time());
			sp.getServer().runCommand("time set " + pw.time());
			clearAround(sp, a[0], a[1], a[2], 30);
			actor(ctx, sp, pw.fruit(), a[0], a[1], a[2], yaw, 2, GameType.CREATIVE);
			// des Marines en face, à 9 - 13 blocs
			for (double[] m : new double[][] {{10, -2.5}, {12, 2.0}, {9, 4.5}, {13, -5.5}}) {
				double[] at = rel(a[0], a[1], a[2], yaw, m[0], m[1], 0);
				at[1] = ground(sp, at[0], at[2]);
				summon(sp, "minepiece:marine", at, yaw + 180, ",NoAI:1b,Health:60f,attributes:[{id:\"minecraft:max_health\",base:60.0}]");
			}
			ctx.waitTicks(10);
			// caméra de trois quarts arrière : le héros, ses cibles et le ciel du couchant
			Cam cam = spline(rk(a, yaw, -9, 8, 3.6, 6, 0, 1.8), rk(a, yaw, -7.5, 6.5, 3.0, 7, 0, 2.0));
			if (pw.name().equals("p_supa") || pw.name().equals("p_bomu")) {
				cam = spline(rk(a, yaw, -4.5, 3.4, 2.1, 5, 0, 1.4), rk(a, yaw, -3.6, 2.6, 1.9, 6, 0, 1.5));
			}
			if (pw.name().equals("p_ishi")) {
				cam = spline(rk(a, yaw, -12, 9, 5, 7, 0, 4), rk(a, yaw, -11, 7, 4.5, 8, 0, 5));
			}
			if (pw.name().equals("p_moku") || pw.name().equals("p_gura")) {
				cam = spline(rk(a, yaw, -16, 12, 7, 8, 0, 3), rk(a, yaw, -14, 10, 6, 9, 0, 3.5));
			}
			// la végétation autour de l'acteur (cactus...) est retirée pour qu'elle ne le cache pas
			sp.getServer().runCommand(String.format(Locale.ROOT, "fill %d %d %d %d %d %d minecraft:air replace minecraft:cactus",
					(int) a[0] - 12, (int) a[1], (int) a[2] - 12, (int) a[0] + 12, (int) a[1] + 4, (int) a[2] + 12));
			TickAction act = cast(pw.slot(), 6, pw.hold());
			if (pw.fruit() == minepiece.noah.data.DevilFruit.USHI_USHI_NO_MI) {
				// la girafe se transforme d'abord, puis lance le Kirin Roundabout
				act = (s, t) -> {
					if (t == 4) {
						minepiece.noah.ability.giraffe.GiraffeAbilities.requestForm(player(s), false);
					}
					cast(pw.slot(), 50, 0).run(s, t);
				};
			}
			if (pw.fruit() == minepiece.noah.data.DevilFruit.ISHI_ISHI_NO_MI) {
				// le titan de pierre se forme même sur le sable du désert (la roche manque sous les dunes)
				sp.getServer().runOnServer(s -> minepiece.noah.ability.ishi.IshiConfig.get().requireStone = false);
			}
			if (pw.fruit() == minepiece.noah.data.DevilFruit.TORI_TORI_NO_MI_PHOENIX) {
				// le Phénix se transforme d'abord (forme hybride, flammes bleues), puis lance le Blue Bird
				act = (s, t) -> {
					if (t == 4) {
						minepiece.noah.ability.phoenix.PhoenixAbilities.requestForm(player(s), false);
					}
					cast(pw.slot(), 64, 0).run(s, t);
				};
			}
			film(ctx, sp, pw.name(), pw.frames(), 3, cam, act);
			sp.getServer().runOnServer(s -> minepiece.noah.ability.FruitAbilities.cancelActive(player(s)));
			clearAround(sp, a[0], a[1], a[2], 40);
		}
	}

	/**
	 * Les fruits du démon présentés en arc au-dessus du sable, au couchant ; la caméra glisse le long de l'arc. (Le Moku Moku
	 * no Mi n'y est pas : la texture de son objet n'est pas encore dans le dépôt.)
	 */
	static void fruitsRow(ClientGameTestContext ctx, TestSingleplayerContext sp, double[] a) {
		String[] ids = {"gura_gura_no_mi", "mera_mera_no_mi", "goro_goro_no_mi", "hie_hie_no_mi", "tori_tori_no_mi_phoenix", "zushi_zushi_no_mi",
				"bomu_bomu_no_mi", "supa_supa_no_mi", "ishi_ishi_no_mi", "bara_bara_no_mi", "ushi_ushi_no_mi", "suke_suke_no_mi"};
		sp.getServer().runCommand("time set 12550");
		clearAround(sp, a[0], a[1], a[2], 30);
		specView(ctx, sp, a[0], a[1] + 3, a[2] - 4);
		double y0 = a[1];
		for (int i = 0; i < ids.length; i++) {
			double dx = -8.25 + i * 1.5;
			double x = a[0] + dx, z = a[2] + 0.045 * dx * dx;
			double y = y0 + 1.35 + 0.12 * Math.sin(i * 1.7);
			sp.getServer().runCommand(String.format(Locale.ROOT,
					"summon minecraft:item_display %.2f %.2f %.2f {item:{id:\"minepiece:%s\",count:1},billboard:\"vertical\","
							+ "brightness:{sky:15,block:15},transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],"
							+ "translation:[0f,0f,0f],scale:[1.25f,1.25f,1.25f]}}", x, y, z, ids[i]));
		}
		ctx.waitTicks(20);
		film(ctx, sp, "p_fruits", 200, 3, spline(
				new double[] {a[0] - 9.5, y0 + 1.6, a[2] - 3.3, a[0] - 5.5, y0 + 1.35, a[2] + 1.2},
				new double[] {a[0] + 3.5, y0 + 1.9, a[2] - 4.1, a[0] + 7.5, y0 + 1.35, a[2] + 2.2}), null);
	}

	// ------------------------------------------------------------------------------------------------ aventure

	/** Rivage au nord du village : {x, y, z} du dernier bloc de sable avant l'eau, puis {x, y, z} en eau profonde. */
	static double[][] shore(TestSingleplayerContext sp) {
		return sp.getServer().computeOnServer(s -> {
			ServerLevel level = s.overworld();
			var NL = net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES;
			int x = (int) VILLAGE[0];
			double[] land = null, deep = null;
			for (int z = (int) VILLAGE[2]; z > VILLAGE[2] - 260; z--) {
				level.getChunk(x >> 4, z >> 4);
				int h = level.getHeight(NL, x, z);
				boolean water = !level.getBlockState(new BlockPos(x, h - 1, z)).getFluidState().isEmpty();
				if (!water) {
					land = new double[] {x + 0.5, h, z + 0.5};
				} else if (land != null) {
					int floor = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR, x, z);
					if (h - floor >= 7) {
						deep = new double[] {x + 0.5, h, z + 0.5, floor};
						break;
					}
				}
			}
			MinePiece.LOGGER.info("[TRAILER] rivage {} eau profonde {}", land == null ? "-" : java.util.Arrays.toString(land),
					deep == null ? "-" : java.util.Arrays.toString(deep));
			return new double[][] {land, deep};
		});
	}

	static void adventure(ClientGameTestContext ctx, TestSingleplayerContext sp) {
		if (want("a_eat")) {
			double[][] sh = shore(sp);
			if (sh[0] != null) {
				goTo(ctx, sp, sh[0][0], sh[0][1] + 10, sh[0][2], 11800);
				eat(ctx, sp, sh[0]);
			}
		}
		if (want("a_sink") && bOrigin != null) {
			// en pleine mer, à l'ouest de la poupe du Baratie : il tombe à l'eau et coule
			double[] w = bw(-62, 0, 6);
			goTo(ctx, sp, w[0], w[1] + 8, w[2], 6000);
			double[] deep = sp.getServer().computeOnServer(s -> {
				ServerLevel level = s.overworld();
				int x = (int) Math.floor(w[0]), z = (int) Math.floor(w[2]);
				int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				int floor = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR, x, z);
				MinePiece.LOGGER.info("[TRAILER] mer près du Baratie : surface {} fond {}", top, floor);
				return new double[] {x + 0.5, top, z + 0.5, floor};
			});
			sink(ctx, sp, deep);
		}
		boolean any = want("a_marines") || want("a_kuro") || want("p_haki") || want("p_clash");
		if (!any) {
			return;
		}
		java.util.List<double[]> spots = arena(sp, 17);
		if (spots.size() < 17) {
			MinePiece.LOGGER.error("[TRAILER] pas assez de terrains ({})", spots.size());
			return;
		}
		double[] first = spots.get(13);
		goTo(ctx, sp, first[0], first[1] + 20, first[2], 12000);
		sp.getServer().runCommand("effect give @a minecraft:resistance infinite 4 true");
		sp.getServer().runCommand("effect give @a minecraft:regeneration infinite 4 true");
		if (want("a_marines")) {
			goTo(ctx, sp, spots.get(13)[0], spots.get(13)[1] + 6, spots.get(13)[2], 12000);
			marines(ctx, sp, spots.get(13));
		}
		if (want("a_kuro")) {
			goTo(ctx, sp, spots.get(14)[0], spots.get(14)[1] + 6, spots.get(14)[2], 12000);
			kuro(ctx, sp, spots.get(14));
		}
		if (want("p_haki")) {
			goTo(ctx, sp, spots.get(15)[0], spots.get(15)[1] + 6, spots.get(15)[2], 12000);
			haki(ctx, sp, spots.get(15));
		}
		if (want("p_clash")) {
			goTo(ctx, sp, spots.get(16)[0], spots.get(16)[1] + 6, spots.get(16)[2], 12000);
			clash(ctx, sp, spots.get(16));
		}
	}

	/** Manger un fruit du démon, à la 1re personne, sur la plage au couchant (interface du jeu visible). */
	static void eat(ClientGameTestContext ctx, TestSingleplayerContext sp, double[] at) {
		sp.getServer().runCommand("time set 11800");
		actor(ctx, sp, null, at[0], at[1], at[2] + 2, 180, 20, GameType.SURVIVAL);
		sp.getServer().runOnServer(s -> {
			ServerPlayer p = player(s);
			p.getInventory().clearContent();
			p.getInventory().setSelectedSlot(0);
			p.getInventory().setItem(0, new net.minecraft.world.item.ItemStack(minepiece.noah.item.ModItems.MERA_MERA_NO_MI));
		});
		TestCamera.active = false;
		TestCamera.hideHud = false;
		ctx.getInput().resizeWindow(W, H);
		ctx.runOnClient(mc -> {
			mc.options.setCameraType(CameraType.FIRST_PERSON);
			if (mc.gui.hud.isHidden()) {
				mc.gui.hud.toggle();
			}
		});
		ctx.waitTicks(10);
		int frames = 270;
		boolean[] held = {false};
		filmFirstPerson(ctx, sp, "a_eat", frames, f -> {
			if (f == 6 && !held[0]) {
				ctx.getInput().holdKey(o -> o.keyUse);
				held[0] = true;
			}
			float u = smooth(f / (float) (frames - 1));
			return new float[] {180 + 8 * u, 24 - 10 * u};
		});
		ctx.getInput().releaseKey(o -> o.keyUse);
		ctx.runOnClient(mc -> {
			if (!mc.gui.hud.isHidden()) {
				mc.gui.hud.toggle();
			}
		});
		ctx.getInput().resizeWindow(640, 360);
	}

	/** Un utilisateur de fruit tombe à l'eau : il coule, vu sous l'eau. */
	static void sink(ClientGameTestContext ctx, TestSingleplayerContext sp, double[] deep) {
		sp.getServer().runCommand("time set 6000");
		sp.getServer().runCommand("effect give @a minecraft:water_breathing infinite 0 true");
		sp.getServer().runCommand("effect give @a minecraft:resistance infinite 4 true");
		double x = deep[0], top = deep[1], z = deep[2], floor = deep[3];
		actor(ctx, sp, minepiece.noah.data.DevilFruit.MERA_MERA_NO_MI, x, top + 1.2, z, 0, 0, GameType.SURVIVAL);
		ctx.getInput().holdKey(o -> o.keyJump);   // il se débat (saut maintenu), en vain
		double bottom = Math.max(floor + 2.5, top - 14);
		Cam cam = spline(new double[] {x + 5.5, top - 4.5, z + 4.0, x, top - 0.5, z}, new double[] {x + 5.0, bottom + 0.5, z + 3.6, x, bottom - 0.5, z});
		film(ctx, sp, "a_sink", 280, 3, cam, null);
		ctx.getInput().releaseKey(o -> o.keyJump);
		sp.getServer().runCommand("effect clear @a minecraft:water_breathing");
	}

	/** Les Marines attaquent un Logia : les balles et les coups le traversent, puis il riposte (White Launcher). */
	static void marines(ClientGameTestContext ctx, TestSingleplayerContext sp, double[] a) {
		float yaw = 90;
		sp.getServer().runCommand("time set 12000");
		clearAround(sp, a[0], a[1], a[2], 30);
		actor(ctx, sp, minepiece.noah.data.DevilFruit.MOKU_MOKU_NO_MI, a[0], a[1], a[2], yaw, 0, GameType.SURVIVAL);
		for (double[] m : new double[][] {{9, -4}, {11, 0}, {9, 4}}) {
			double[] at = rel(a[0], a[1], a[2], yaw, m[0], m[1], 0);
			at[1] = ground(sp, at[0], at[2]);
			summon(sp, "minepiece:marine_gunner", at, yaw + 180, "");
		}
		for (double[] m : new double[][] {{3.5, -1.5}, {4, 2}}) {
			double[] at = rel(a[0], a[1], a[2], yaw, m[0], m[1], 0);
			at[1] = ground(sp, at[0], at[2]);
			summon(sp, "minepiece:marine", at, yaw + 180, "");
		}
		ctx.waitTicks(5);
		Cam cam = spline(rk(a, yaw, 2, 7.5, 1.6, 2, 0, 1.2), rk(a, yaw, -1, 6.5, 2.2, 4, 0, 1.3));
		// ralenti au milieu (balles qui traversent), puis vitesse réelle pour la riposte
		java.util.function.IntToDoubleFunction rate = f -> f < 60 ? 1.0 / 3 : f < 240 ? 1.0 / 9 : 1.0 / 3;
		film(ctx, sp, "a_marines", 420, rate, cam, (s, t) -> {
			ServerPlayer p = player(s);
			if (t % 7 == 3) {
				for (var g : s.overworld().getEntitiesOfClass(minepiece.noah.entity.MarineGunnerEntity.class, p.getBoundingBox().inflate(20))) {
					try {
						var m = minepiece.noah.entity.MarineGunnerEntity.class.getDeclaredMethod("shoot", ServerLevel.class, net.minecraft.world.entity.LivingEntity.class);
						m.setAccessible(true);
						m.invoke(g, s.overworld(), p);
					} catch (ReflectiveOperationException e) {
						MinePiece.LOGGER.warn("[TRAILER] tir impossible", e);
					}
				}
			}
			if (t == 52) {
				minepiece.noah.ability.FruitAbilities.resetCooldowns(p);
				minepiece.noah.ability.FruitAbilities.use(p, 1);
			}
		});
		clearAround(sp, a[0], a[1], a[2], 40);
	}

	/** Combat contre le Capitaine Kuro, sabre Wado Ichimonji en main. */
	static void kuro(ClientGameTestContext ctx, TestSingleplayerContext sp, double[] a) {
		float yaw = 90;
		sp.getServer().runCommand("time set 13200");
		clearAround(sp, a[0], a[1], a[2], 30);
		actor(ctx, sp, minepiece.noah.data.DevilFruit.MERA_MERA_NO_MI, a[0], a[1], a[2], yaw, 0, GameType.SURVIVAL);
		sp.getServer().runOnServer(s -> {
			ServerPlayer p = player(s);
			p.getInventory().clearContent();
			p.getInventory().setSelectedSlot(0);
			p.getInventory().setItem(0, new net.minecraft.world.item.ItemStack(minepiece.noah.item.ModItems.WADO_ICHIMONJI));
		});
		double[] k = rel(a[0], a[1], a[2], yaw, 7, 0, 0);
		k[1] = ground(sp, k[0], k[2]);
		summon(sp, "minepiece:kuro", k, yaw + 180, "");
		ctx.waitTicks(5);
		Cam cam = spline(rk(a, yaw, -3, 5.5, 1.8, 6, 0, 1.4), rk(a, yaw, 1, 7, 2.2, 6, 0, 1.4), rk(a, yaw, 5, 6, 2, 8, 0, 1.4));
		film(ctx, sp, "a_kuro", 360, 3, cam, (s, t) -> {
			ServerPlayer p = player(s);
			var kuros = s.overworld().getEntitiesOfClass(minepiece.noah.boss.kuro.KuroEntity.class, p.getBoundingBox().inflate(24));
			if (!kuros.isEmpty() && (t == 30 || t == 38 || t == 46 || t == 54)) {
				// coups de sabre au corps à corps (vraie attaque du joueur), s'il est à portée
				var boss = kuros.get(0);
				p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, boss.getEyePosition());
				if (p.distanceTo(boss) < 4.5) {
					p.attack(boss);
				}
				p.swing(net.minecraft.world.InteractionHand.MAIN_HAND, p.getMainHandItem().getOrDefault(net.minecraft.core.component.DataComponents.ATTACK_ANIMATION, net.minecraft.world.item.component.SwingAnimation.DEFAULT), true);
			}
			if (t == 70) {
				// puis le Hiken du Mera Mera no Mi
				if (!kuros.isEmpty()) {
					p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, kuros.get(0).getEyePosition());
				}
				minepiece.noah.ability.FruitAbilities.resetCooldowns(p);
				minepiece.noah.ability.FruitAbilities.use(p, 2);
			}
			if (t == 82) {
				minepiece.noah.ability.FruitAbilities.release(p, 2);
			}
		});
		clearAround(sp, a[0], a[1], a[2], 40);
	}

	/** Haki des Rois : éclairs noirs et rouges, les Marines autour s'évanouissent. */
	static void haki(ClientGameTestContext ctx, TestSingleplayerContext sp, double[] a) {
		float yaw = 90;
		sp.getServer().runCommand("time set 13600");
		clearAround(sp, a[0], a[1], a[2], 30);
		actor(ctx, sp, null, a[0], a[1], a[2], yaw, -5, GameType.SURVIVAL);
		sp.getServer().runCommand("haki set @p rois 1");
		for (int i = 0; i < 8; i++) {
			double ang = i * Math.PI / 4;
			double[] at = {a[0] + Math.cos(ang) * 6, 0, a[2] + Math.sin(ang) * 6};
			at[1] = ground(sp, at[0], at[2]);
			summon(sp, "minepiece:marine", at, (float) Math.toDegrees(Math.atan2(a[0] - at[0], at[2] - a[2])), ",NoAI:1b");
		}
		ctx.waitTicks(5);
		Cam cam = spline(rk(a, yaw, 3.5, 2.5, 0.4, 0, 0, 1.9), rk(a, yaw, 5.5, 3.5, 0.6, 0, 0, 2.0));
		film(ctx, sp, "p_haki", 300, 3, cam, (s, t) -> {
			ServerPlayer p = player(s);
			try {
				Class<?> c = Class.forName("minepiece.noah.haki.Haoshoku");
				if (t == 8) {
					var m = c.getDeclaredMethod("press", ServerPlayer.class);
					m.setAccessible(true);
					m.invoke(null, p);
				}
				if (t == 70) {
					var m = c.getDeclaredMethod("releaseKey", ServerPlayer.class);
					m.setAccessible(true);
					m.invoke(null, p);
				}
			} catch (ReflectiveOperationException e) {
				MinePiece.LOGGER.warn("[TRAILER] Haki des Rois impossible", e);
			}
		});
		clearAround(sp, a[0], a[1], a[2], 40);
	}

	/** Clash : le Raigo du joueur (Goro Goro no Mi) contre un Entei (Mera Mera no Mi) lancé par un adversaire. */
	static void clash(ClientGameTestContext ctx, TestSingleplayerContext sp, double[] a) {
		float yaw = 0;   // vers le sud (+z)
		sp.getServer().runCommand("time set 14500");
		clearAround(sp, a[0], a[1], a[2], 70);
		sp.getServer().runOnServer(s -> {
			minepiece.noah.clash.ClashConfig.get().drawThreshold = 1.0;
			minepiece.noah.clash.ClashConfig.get().earlyFinish = false;
		});
		actor(ctx, sp, minepiece.noah.data.DevilFruit.GORO_GORO_NO_MI, a[0], a[1], a[2], yaw, -8, GameType.CREATIVE);
		double[] mob = {a[0], a[1] + 1, a[2] + 62};
		sp.getServer().runCommand(String.format(Locale.ROOT, "summon minecraft:husk %.1f %.1f %.1f {NoAI:1b,Invulnerable:1b,PersistenceRequired:1b,Silent:1b}", mob[0], mob[1], mob[2]));
		ctx.waitTicks(5);
		// plan large de côté, à mi-chemin : les deux attaques se percutent au centre ; ralenti au contact
		Cam cam = spline(new double[] {a[0] - 34, a[1] + 8, a[2] + 22, a[0], a[1] + 10, a[2] + 24},
				new double[] {a[0] - 30, a[1] + 10, a[2] + 31, a[0], a[1] + 11, a[2] + 31});
		int[] contact = {-1};
		film(ctx, sp, "p_clash", 480, f -> f > 150 && f < 330 ? 1.0 / 8 : 1.0 / 3, cam, (s, t) -> {
			ServerPlayer p = player(s);
			ServerLevel level = s.overworld();
			if (t == 2) {
				minepiece.noah.ability.FruitAbilities.resetCooldowns(p);
				minepiece.noah.ability.FruitAbilities.use(p, 2);
			}
			if (t == 37) {
				minepiece.noah.ability.FruitAbilities.release(p, 2);
			}
			if (t == 40) {
				var found = level.getEntitiesOfClass(net.minecraft.world.entity.monster.zombie.Husk.class,
						new net.minecraft.world.phys.AABB(mob[0] - 3, mob[1] - 3, mob[2] - 3, mob[0] + 3, mob[1] + 3, mob[2] + 3));
				if (!found.isEmpty()) {
					var from = new net.minecraft.world.phys.Vec3(a[0], a[1] + 11, a[2] + 46);
					var target = new net.minecraft.world.phys.Vec3(a[0], a[1] + 9, a[2]);
					minepiece.noah.ability.mera.MeraAbilities.launchEntei(level, found.get(0), from, target.subtract(from), 0.8);
				}
			}
		});
		clearAround(sp, a[0], a[1], a[2], 80);
	}

	// ------------------------------------------------------------------------------------------------ acteur et pouvoirs

	/** Repère du joueur : point à "fwd" blocs devant, "right" à droite, "up" au-dessus de (x, y, z) regardant vers yaw. */
	static double[] rel(double x, double y, double z, float yaw, double fwd, double right, double up) {
		double a = Math.toRadians(yaw);
		double fx = -Math.sin(a), fz = Math.cos(a);
		double rx = -fz, rz = fx;
		return new double[] {x + fx * fwd + rx * right, y + up, z + fz * fwd + rz * right};
	}

	/** Clé de caméra dans le repère du joueur : œil (fwd, right, up) et cible (fwd, right, up). */
	static double[] rk(double[] a, float yaw, double ef, double er, double eu, double tf, double tr, double tu) {
		double[] e = rel(a[0], a[1], a[2], yaw, ef, er, eu), t = rel(a[0], a[1], a[2], yaw, tf, tr, tu);
		return new double[] {e[0], e[1], e[2], t[0], t[1], t[2]};
	}

	/** Sol (hauteur du premier bloc libre) en (x, z), chunks générés. */
	static int ground(TestSingleplayerContext sp, double x, double z) {
		return sp.getServer().computeOnServer(s -> {
			ServerLevel level = s.overworld();
			level.getChunk((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4);
			return level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
		});
	}

	/** Le joueur devient l'acteur : fruit donné, créatif (ni dégâts ni mort), placé en (x, y, z) regardant vers yaw. */
	static void actor(ClientGameTestContext ctx, TestSingleplayerContext sp, minepiece.noah.data.DevilFruit fruit, double x, double y, double z,
			float yaw, float pitch, GameType mode) {
		sp.getServer().runOnServer(s -> {
			ServerPlayer p = player(s);
			p.setGameMode(mode);
			minepiece.noah.ability.FruitAbilities.cancelActive(p);
			if (fruit == null) {
				p.removeAttached(minepiece.noah.data.ModAttachments.FRUIT);
			} else {
				p.setAttached(minepiece.noah.data.ModAttachments.FRUIT, fruit);
			}
			minepiece.noah.ability.FruitAbilities.resetCooldowns(p);
			p.teleportTo(s.overworld(), x, y, z, Set.of(), yaw, pitch, true);
			p.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
			p.setHealth(p.getMaxHealth());
			p.getFoodData().setFoodLevel(20);
		});
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.waitTicks(15);
	}

	static void summon(TestSingleplayerContext sp, String type, double[] at, float yaw, String extra) {
		sp.getServer().runCommand(String.format(Locale.ROOT, "summon %s %.2f %.2f %.2f {PersistenceRequired:1b,Rotation:[%.1ff,0f]%s}", type, at[0], at[1], at[2],
				yaw, extra));
	}

	/** Retire les figurants et les objets au sol autour du point. */
	static void clearAround(TestSingleplayerContext sp, double x, double y, double z, double r) {
		sp.getServer().runCommand(String.format(Locale.ROOT,
				"kill @e[type=!minecraft:player,x=%.1f,y=%.1f,z=%.1f,distance=..%.1f]", x, y, z, r));
	}

	/** Un pouvoir filmé : lancé au tick "at", relâché au tick "at + hold" (attaques maintenues ; hold <= 0 : rien). */
	static TickAction cast(int slot, int at, int hold) {
		return (s, t) -> {
			ServerPlayer p = player(s);
			if (t == at) {
				minepiece.noah.ability.FruitAbilities.resetCooldowns(p);
				minepiece.noah.ability.FruitAbilities.use(p, slot);
			}
			if (hold > 0 && t == at + hold) {
				minepiece.noah.ability.FruitAbilities.release(p, slot);
			}
		};
	}

	static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
