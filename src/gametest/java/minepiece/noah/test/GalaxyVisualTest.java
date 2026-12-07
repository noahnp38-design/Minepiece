package minepiece.noah.test;

import java.nio.file.Path;
import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.galaxy.GalaxyImpact;
import minepiece.noah.ability.galaxy.GalaxyStyle;
import minepiece.noah.client.ComfortConfig;
import minepiece.noah.client.cinematic.CinematicCamera;
import minepiece.noah.haki.HakiData;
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
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Galaxy Impact (Galaxy Style, touche V) dans le vrai jeu, monde figé et avancé tick par tick (une image par tick : vidéo
 * à vitesse réelle à 20 i/s) :
 * <ul>
 *   <li>c : la cinématique du lanceur, telle qu'il la voit (bandes noires, gros plans, plan large, orbite) ;</li>
 *   <li>l : plan large fixe, cinématique coupée (ce que voit un autre joueur) : saut, suspension, onde, dôme, débris ;</li>
 *   <li>r : refus (plafond trop bas, Haki insuffisant) : rien n'est consommé ;</li>
 *   <li>dégâts relevés sur des cibles de 200 PV (une seule fois par cible).</li>
 * </ul>
 * Images : GALAXY_OUT (défaut : dossier galaxy_shots du répertoire de lancement). Scènes : GALAXY_SCENES (défaut « clr »).
 */
public class GalaxyVisualTest implements FabricClientGameTest {
	private static double cx, cy, cz;
	private static final String SCENES = System.getenv().getOrDefault("GALAXY_SCENES", "clr");
	private static final Path OUT = Path.of(System.getenv().getOrDefault("GALAXY_OUT", "galaxy_shots"));
	private static final int W = 1280, H = 720;
	private static TestServerContext server;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			ctx.setScreen(() -> null);
			ctx.getInput().resizeWindow(W, H);   // même taille que les captures : interface et bandes de cinéma entières
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule show_advancement_messages false");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				cx = p.getBlockX() + 420.5;
				cy = 110;
				cz = p.getBlockZ() + 0.5;
				buildScene(level);
				p.teleportTo(level, cx, cy, cz, java.util.Set.of(), 0.0F, 6.0F, true);
				GalaxyStyle.learn(p);
				HakiData.setMastery(p, HakiData.KING, 1);
				HakiData.setMastery(p, HakiData.ARM, 5);
				HakiData.setMastery(p, HakiData.OBS, 3);
			});
			server.runCommand("gamemode survival @a");
			ctx.waitTicks(40);
			ctx.setScreen(() -> null);
			ctx.runOnClient(mc -> {
				mc.options.fov().set(70);
				if (mc.gui.hud.isHidden()) {
					mc.gui.hud.toggle();
				}
			});

			if (SCENES.contains("r")) {
				// refus : plafond à 5 blocs, puis Haki des Rois absent ; aucune recharge ne doit partir
				reset(ctx, 6.0F);
				server.runOnServer(s -> ceiling((ServerLevel) player(s).level(), true));
				ctx.waitTicks(5);
				ctx.getInput().pressKey(InputConstants.KEY_V);
				ctx.waitTicks(10);
				logState("plafond à 5 blocs");
				shot(ctx, "r1_refus_plafond");
				server.runOnServer(s -> {
					ceiling((ServerLevel) player(s).level(), false);
					HakiData.setMastery(player(s), HakiData.KING, 0);
				});
				ctx.waitTicks(5);
				ctx.getInput().pressKey(InputConstants.KEY_V);
				ctx.waitTicks(10);
				logState("sans Haki des Rois");
				shot(ctx, "r2_refus_haki");
				server.runOnServer(s -> HakiData.setMastery(player(s), HakiData.KING, 1));
			}

			if (SCENES.contains("c")) {
				// cinématique du lanceur : caméra du jeu (pas de caméra de test), vue de départ 1re personne
				reset(ctx, 6.0F);
				targets();
				TestCamera.active = false;
				ctx.runOnClient(mc -> {
					ComfortConfig.get().cinematics = true;
					mc.options.setCameraType(CameraType.FIRST_PERSON);
				});
				ctx.waitTicks(3);
				film(ctx, "c_cinematique", 124);
				logTargets("après la cinématique");
				logState("fin de la cinématique");
				ctx.runOnClient(mc -> log("caméra rendue : " + mc.options.getCameraType() + ", cinématique active : " + CinematicCamera.active()));
			}

			if (SCENES.contains("l")) {
				// plan large fixe, cinématique coupée (ce que voient les autres joueurs)
				reset(ctx, 6.0F);
				targets();
				ctx.runOnClient(mc -> ComfortConfig.get().cinematics = false);
				TestCamera.lookAt(cx + 44.0, cy + 15.0, cz - 16.0, cx, cy + 8.0, cz + 12.0);
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
				ctx.waitTicks(3);
				film(ctx, "l_plan_large", 124);
				logTargets("après le plan large");
				TestCamera.active = false;
				ctx.runOnClient(mc -> ComfortConfig.get().cinematics = true);
			}
		} finally {
			TestCamera.active = false;
			TestCamera.freezeWithWorld = false;
		}
	}

	private static void log(String s) {
		System.out.println("[GalaxyTest] " + s);
	}

	/** Monde figé : appuie sur V, puis une image par tick pendant `ticks` ticks. */
	private static void film(ClientGameTestContext ctx, String name, int ticks) {
		TestCamera.freezeWithWorld = true;
		server.runCommand("tick freeze");
		ctx.waitTicks(3);
		ctx.getInput().pressKey(InputConstants.KEY_V);
		ctx.waitTicks(3);
		Path dir = OUT.resolve(name);
		for (int t = 0; t < ticks; t++) {
			server.runCommand("tick step 1");
			ctx.waitTicks(3);
			if (t == 1 || t == 16 || t == 50 || t == 55 || t == 58 || t == 70 || t == 100 || t == 121) {
				final int tt = t;
				server.runOnServer(s -> {
					ServerPlayer p = player(s);
					log(String.format(Locale.ROOT, "%s t%03d : joueur y%+.2f (au sol %s), attaque active %s", name, tt, p.getY() - cy,
							p.onGround(), GalaxyImpact.active(p)));
				});
				ctx.runOnClient(mc -> log(String.format(Locale.ROOT, "%s t%03d : temps de l'animation côté client %.2f", name, tt,
						minepiece.noah.client.galaxy.GalaxyClient.animTime(mc.player, mc.getDeltaTracker().getGameTimeDeltaPartialTick(false)))));
			}
			ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "f%04d", t)).withSize(W, H).withDestinationDir(dir)
					.disableCounterPrefix());
		}
		server.runCommand("tick unfreeze");
		TestCamera.freezeWithWorld = false;
		ctx.waitTicks(3);
	}

	private static void shot(ClientGameTestContext ctx, String name) {
		ctx.takeScreenshot(TestScreenshotOptions.of(name).withSize(W, H).withDestinationDir(OUT).disableCounterPrefix());
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void logState(String label) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			log(String.format(Locale.ROOT, "%s : attaque active %s, recharge restante %d ticks, y%+.2f", label, GalaxyImpact.active(p),
					Math.max(0L, GalaxyStyle.cooldownEnd(p, GalaxyStyle.IMPACT) - p.level().getGameTime()), p.getY() - cy));
		});
	}

	/** Cibles de 200 PV dans la zone visée (le joueur regarde vers +z, la cible tombe vers 15 blocs devant). */
	private static void targets() {
		double[][] at = {{0.0, 15.0}, {6.0, 19.0}, {-10.0, 9.0}, {0.0, 40.0}};
		for (double[] a : at) {
			server.runCommand("summon minecraft:husk " + (cx + a[0]) + " " + cy + " " + (cz + a[1])
					+ " {PersistenceRequired:1b,Silent:1b,NoAI:1b,Health:200f,attributes:[{id:\"minecraft:max_health\",base:200}]}");
		}
	}

	private static void logTargets(String label) {
		server.runOnServer(s -> {
			ServerLevel level = (ServerLevel) player(s).level();
			StringBuilder b = new StringBuilder(label + " :");
			for (Husk h : level.getEntitiesOfClass(Husk.class, new AABB(cx - 60, cy - 20, cz - 60, cx + 60, cy + 40, cz + 80), e -> true)) {
				b.append(String.format(Locale.ROOT, " cible (x%+.0f z%+.0f) %.1f/200", h.getX() - cx, h.getZ() - cz, h.getHealth()));
			}
			log(b.toString());
		});
	}

	private static void reset(ClientGameTestContext ctx, float pitch) {
		server.runCommand("kill @e[type=minecraft:husk]");
		server.runCommand("kill @e[type=minecraft:item]");
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			GalaxyImpact.cancel(p);
			buildScene((ServerLevel) p.level());
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, pitch, true);
			p.setDeltaMovement(Vec3.ZERO);
			p.setHealth(p.getMaxHealth());
			p.getFoodData().setFoodLevel(20);
			GalaxyStyle.resetCooldowns(p);
		});
		ctx.waitTicks(40);
		ctx.runOnClient(mc -> minepiece.noah.client.galaxy.GalaxyClient.clearEffects());
		ctx.waitTicks(2);
	}

	/** Plafond de pierre 5 blocs au-dessus du joueur (refus du lancer), ou retiré. */
	private static void ceiling(ServerLevel level, boolean on) {
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
		for (int dx = -3; dx <= 3; dx++) {
			for (int dz = -3; dz <= 3; dz++) {
				level.setBlock(m.set(px + dx, py + 5, pz + dz), on ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
			}
		}
	}

	/**
	 * Plaine en hauteur (herbe sur terre, plaques de pierre, de gravier et de sable pour varier les débris), ciel dégagé
	 * sur 45 blocs, un muret de briques au fond. Refaite à chaque scène.
	 */
	private static void buildScene(ServerLevel level) {
		int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -52; dx <= 52; dx++) {
			for (int dz = -36; dz <= 64; dz++) {
				int h = (dx * 7 + dz * 13) & 31;
				BlockState top = h < 3 ? Blocks.STONE.defaultBlockState() : h < 5 ? Blocks.GRAVEL.defaultBlockState()
						: h == 5 ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState();
				level.setBlock(m.set(px + dx, py - 1, pz + dz), top, 2);
				for (int y = 2; y <= 6; y++) {
					level.setBlock(m.set(px + dx, py - y, pz + dz), y < 4 ? Blocks.DIRT.defaultBlockState() : Blocks.STONE.defaultBlockState(), 2);
				}
				for (int y = 0; y <= 45; y++) {
					if (!level.getBlockState(m.set(px + dx, py + y, pz + dz)).isAir()) {
						level.setBlock(m, Blocks.AIR.defaultBlockState(), 2);
					}
				}
			}
		}
		for (int dx = -8; dx <= 8; dx++) {
			for (int y = 0; y <= 3; y++) {
				level.setBlock(m.set(px + dx, py + y, pz + 48), Blocks.STONE_BRICKS.defaultBlockState(), 2);
			}
		}
	}
}
