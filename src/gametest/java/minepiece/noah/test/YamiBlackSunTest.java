package minepiece.noah.test;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.yami.BlackSun;
import minepiece.noah.ability.yami.YamiAbilities;
import minepiece.noah.ability.yami.YamiConfig;
import minepiece.noah.ability.yami.YamiPose;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Test en jeu, avec la VRAIE touche V maintenue, du Soleil Noir (ultime du Yami Yami no Mi) :
 *  - charge : captures à 0, 25, 50, 75 et 100 % (de côté, de face, en 1re personne avec la jauge) ; la charge mesurée par
 *    le serveur, la taille et la position de la sphère (jamais dans le joueur) sont vérifiées ;
 *  - relâchement : lancer, vol et impact filmés image par image (dossier blacksun_gif, assemblé en GIF ensuite) ;
 *    dégâts sur les cibles, explosion ;
 *  - cas limites : appui très bref, mur juste devant, tir vers le sol, interruption (fruit retiré) : rien ne reste bloqué.
 * Journal : lignes "[YAMI-TEST]" ; captures préfixe yamisun_.
 *   ./gradlew runClientGameTest   (entrypoint minepiece.noah.test.YamiBlackSunTest dans src/gametest/resources/fabric.mod.json)
 */
public class YamiBlackSunTest implements FabricClientGameTest {
	private static final int OFFSET = 520;
	private static double cx, cy, cz;
	private static int px, py, pz;
	private static final Path GIF = Path.of("blacksun_gif");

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
				p.setAttached(ModAttachments.FRUIT, DevilFruit.YAMI_YAMI_NO_MI);
				p.setAttached(ModAttachments.LEVEL, new minepiece.noah.data.PlayerLevel(30, 0L));
				ServerLevel level = (ServerLevel) p.level();
				int x = p.getBlockX() + OFFSET, z = p.getBlockZ();
				level.getChunk(x >> 4, z >> 4);
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				// le monde de test est plat, tout en bas de la carte : la scène est construite 20 blocs plus haut (le cratère a un fond)
				y += 20;
				px = x;
				py = y;
				pz = z;
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				p.teleportTo(level, cx, cy, cz, java.util.Set.of(), 0.0F, 0.0F, true);
			});
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			server.runOnServer(s -> buildScene(player(s), false));
			ctx.waitTicks(30);
			ctx.runOnClient(mc -> mc.options.fov().set(70));
			server.runCommand("gamemode survival @a");
			server.runCommand("effect give @a minecraft:resistance infinite 4 true");
			log("V : niveau requis " + YamiConfig.get().unlockLevels[3] + ", recharge " + YamiConfig.get().cooldowns[3] / 20 + " s, nom "
					+ DevilFruit.YAMI_YAMI_NO_MI.abilityName(3));

			fullCharge(ctx, server);
			quickTap(ctx, server);
			wall(ctx, server);
			ground(ctx, server);
			interruption(ctx, server);
			clash(ctx, server);
		}
	}

	/** Bonus : Soleil Noir contre Entei (Mera Mera no Mi) : les deux ultimes se rencontrent -> clash du système existant. */
	private static void clash(ClientGameTestContext ctx, TestServerContext server) {
		reset(ctx, server, false);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, -8.0F, true);
			FruitAbilities.resetCooldowns(p);
		});
		ctx.waitTicks(3);
		ctx.getInput().holdKey(InputConstants.KEY_V);
		ctx.waitTicks(110);
		ctx.getInput().releaseKey(InputConstants.KEY_V);
		ctx.waitTicks(6);
		Vec3 mobPos = new Vec3(cx, cy + 1, cz + 62);
		server.runCommand(String.format(Locale.ROOT, "summon husk %.1f %.1f %.1f {NoAI:1b,Invulnerable:1b,PersistenceRequired:1b}",
				mobPos.x, mobPos.y, mobPos.z));
		server.runOnServer(s -> {
			ServerLevel level = (ServerLevel) player(s).level();
			List<Husk> found = level.getEntitiesOfClass(Husk.class, new AABB(mobPos, mobPos).inflate(3));
			if (!found.isEmpty()) {
				Vec3 from = new Vec3(cx, cy + 9, cz + 46);
				Vec3 target = new Vec3(cx, cy + 7, cz);
				log("Entei lancé contre le Soleil Noir : "
						+ minepiece.noah.ability.mera.MeraAbilities.launchEntei(level, found.get(0), from, target.subtract(from), 0.8));
			}
		});
		TestCamera.lookAt(cx + 26, cy + 10, cz + 22, cx, cy + 7, cz + 24);
		boolean started = false;
		for (int i = 0; i < 90 && !started; i++) {
			ctx.waitTick();
			started = ctx.computeOnClient(mc -> minepiece.noah.client.clash.ClashClient.mine() != null);
		}
		if (!started) {
			ctx.takeScreenshot("yamisun_7_clash_aucun");
			log("clash Soleil Noir contre Entei : AUCUN CLASH ECHEC");
			TestCamera.active = false;
			return;
		}
		ctx.waitTicks(4);
		ctx.takeScreenshot("yamisun_7_clash_impact");
		ctx.waitTicks(30);
		ctx.takeScreenshot("yamisun_7_clash_confrontation");
		String result = "?";
		for (int i = 0; i < 260; i++) {
			minepiece.noah.clash.ClashState st = ctx.computeOnClient(mc -> {
				var v = minepiece.noah.client.clash.ClashClient.mine();
				return v == null ? minepiece.noah.clash.ClashState.FINISHED : v.state();
			});
			if (st == minepiece.noah.clash.ClashState.RESOLUTION) {
				ctx.waitTicks(4);
				ctx.takeScreenshot("yamisun_7_clash_resolution");
				result = "résolution atteinte";
				break;
			}
			if (st == minepiece.noah.clash.ClashState.FINISHED || st == minepiece.noah.clash.ClashState.CANCELLED) {
				result = st.name();
				break;
			}
			ctx.waitTick();
		}
		TestCamera.active = false;
		ctx.waitTicks(80);
		final String res = result;
		server.runOnServer(s -> log("clash Soleil Noir contre Entei : démarré OK, " + res + ", soleils restants " + BlackSun.flyingCount()));
	}

	// ------------------------------------------------------------------ charge complète, lancer, impact

	private static void fullCharge(ClientGameTestContext ctx, TestServerContext server) {
		server.runOnServer(s -> player(s).teleportTo((ServerLevel) player(s).level(), cx, cy, cz, java.util.Set.of(), 0.0F, 0.0F, true));
		ctx.waitTicks(10);
		for (String pos : new String[] {"~0 ~ ~22", "~3 ~ ~24", "~-3 ~ ~25"}) {
			summon(server, pos, 100);
		}
		ctx.waitTicks(10);
		double[] hp0 = new double[1];
		int[] boom0 = new int[1];
		server.runOnServer(s -> {
			hp0[0] = husks(s).stream().mapToDouble(LivingEntity::getHealth).sum();
			boom0[0] = BlackSun.explosions();
			FruitAbilities.resetCooldowns(player(s));
		});
		// de côté : le bras se lève, la sphère naît au-dessus de la main puis monte en grossissant
		TestCamera.lookAt(cx + 11, cy + 4.5, cz + 2.5, cx, cy + 4.2, cz);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.waitTicks(3);
		ctx.getInput().holdKey(InputConstants.KEY_V);
		int charge = YamiConfig.get().sunChargeTicks;
		int[] pcts = {0, 25, 50, 75, 100};
		StringBuilder log = new StringBuilder();
		boolean[] clear = {true};
		int[] poseOk = {0};
		int[] counted = {0};
		int t = 0;
		for (int pct : pcts) {
			int at = Math.max(4, charge * pct / 100 + 1);
			while (t < at) {
				ctx.waitTicks(1);
				t++;
				counted[0]++;
				server.runOnServer(s -> {
					ServerPlayer p = player(s);
					if (YamiPose.pose(p) == YamiPose.BLACK_SUN) {
						poseOk[0]++;
					}
					Vec3 c = BlackSun.chargeCenter(p.getUUID());
					double k = BlackSun.chargeLevel(p.getUUID());
					if (c != null) {
						double r = BlackSun.diameter(YamiConfig.get().sunDiameters, k) * 0.5;
						// la sphère ne doit jamais toucher le corps : sa base reste au-dessus de la tête
						if (c.y - r < p.getY() + p.getBbHeight() + 0.05) {
							clear[0] = false;
						}
					}
				});
			}
			final int pp = pct;
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				double k = BlackSun.chargeLevel(p.getUUID());
				Vec3 c = BlackSun.chargeCenter(p.getUUID());
				log.append(String.format(Locale.ROOT, " [%d%% : serveur %.0f%%, diamètre %.1f, base à %.1f bloc au-dessus de la tête]", pp, k * 100,
						BlackSun.diameter(YamiConfig.get().sunDiameters, k), c == null ? -1 : c.y - BlackSun.diameter(YamiConfig.get().sunDiameters, k) * 0.5
								- (p.getY() + p.getBbHeight())));
			});
			// de côté, la caméra recule à mesure que la sphère grossit (le joueur et toute la sphère dans le cadre)
			double diam = BlackSun.diameter(YamiConfig.get().sunDiameters, Math.max(0, (pct - 1) / 100.0));
			TestCamera.lookAt(cx + 7 + 1.7 * diam, cy + 2.0 + 0.45 * diam, cz + 2.0, cx, cy + 1.4 + 0.55 * diam, cz);
			ctx.waitTicks(1);
			t++;
			ctx.takeScreenshot("yamisun_1_cote_" + pct);
			if (pct == 50 || pct == 75) {
				// de face, plus près : le bras levé, la main sous la sphère
				TestCamera.lookAt(cx + 2.8, cy + 2.6, cz + 5.5, cx, cy + 3.0, cz);
				ctx.waitTicks(1);
				t++;
				ctx.takeScreenshot("yamisun_2_face_" + pct);
			}
		}
		// 1re personne : main levée, sphère au-dessus, jauge « CHARGE MAXIMALE »
		TestCamera.active = false;
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		ctx.waitTicks(4);
		ctx.takeScreenshot("yamisun_3_premiere_personne_100");
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.waitTicks(3);
		ctx.takeScreenshot("yamisun_3_troisieme_personne_100");
		log("charge (vraie touche V maintenue) :" + log);
		log("pose bras levé pendant toute la charge : " + poseOk[0] + " ticks" + " sur " + counted[0] + (poseOk[0] >= counted[0] - 2 ? " OK" : " ECHEC"));
		log("la sphère ne traverse jamais le joueur : " + (clear[0] ? "OK" : "ECHEC"));
		// relâchement : lancer, vol, impact filmés image par image, caméra de côté plus large
		TestCamera.lookAt(cx + 24, cy + 9, cz + 10, cx, cy + 4, cz + 13);
		ctx.waitTicks(2);
		ctx.getInput().releaseKey(InputConstants.KEY_V);
		int frame = 0;
		for (int f = 0; f < 70; f++) {
			ctx.waitTicks(1);
			ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "f%03d", frame++)).withSize(640, 360)
					.withDestinationDir(GIF).disableCounterPrefix());
			if (f == 3 || f == 12 || f == 22 || f == 30 || f == 40) {
				ctx.takeScreenshot("yamisun_4_lancer_t" + f);
			}
		}
		// le cratère, vu d'en haut, une fois la fumée dissipée
		ctx.waitTicks(40);
		TestCamera.lookAt(cx + 9, cy + 16, cz + 8, cx, cy - 2, cz + 22);
		ctx.waitTicks(3);
		ctx.takeScreenshot("yamisun_8_cratere_haut");
		TestCamera.lookAt(cx + 16, cy + 4, cz + 22, cx, cy - 1, cz + 22);
		ctx.waitTicks(3);
		ctx.takeScreenshot("yamisun_8_cratere_cote");
		TestCamera.active = false;
		server.runOnServer(s -> {
			ServerLevel lv = (ServerLevel) player(s).level();
			int deepest = 0;
			for (int dz = 14; dz <= 32; dz++) {
				for (int dx = -10; dx <= 10; dx++) {
					int d = 0;
					while (d < 14 && lv.getBlockState(new BlockPos(px + dx, py - 1 - d, pz + dz)).isAir()) {
						d++;
					}
					deepest = Math.max(deepest, d);
				}
			}
			log("cratère : " + BlackSun.craterBlocks() + " blocs creusés, profondeur max " + deepest + " blocs sous le sol"
					+ (BlackSun.craterBlocks() > 50 && deepest >= 2 ? " OK" : " ECHEC"));
		});
		server.runOnServer(s -> {
			double hp = husks(s).stream().mapToDouble(LivingEntity::getHealth).sum();
			ServerPlayer p = player(s);
			boolean slowGone = p.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(minepiece.noah.MinePiece.id("yami_black_sun_slow")) == null;
			log("lancer et impact : explosions " + boom0[0] + " -> " + BlackSun.explosions() + ", vie totale des cibles " + String.format("%.0f", hp0[0])
					+ " -> " + String.format("%.0f", hp) + ", soleils encore actifs " + BlackSun.flyingCount() + ", joueur libre "
					+ slowGone + (BlackSun.explosions() > boom0[0] && hp < hp0[0] && BlackSun.flyingCount() == 0 && slowGone ? " OK" : " ECHEC"));
		});
	}

	// ------------------------------------------------------------------ cas limites

	/** Appui très bref : un tout petit Soleil Noir part quand même, et explose. */
	private static void quickTap(ClientGameTestContext ctx, TestServerContext server) {
		reset(ctx, server, false);
		int[] boom0 = new int[1];
		server.runOnServer(s -> {
			boom0[0] = BlackSun.explosions();
			FruitAbilities.resetCooldowns(player(s));
		});
		ctx.waitTicks(2);
		ctx.getInput().pressKey(InputConstants.KEY_V);
		ctx.waitTicks(90);
		server.runOnServer(s -> log("appui très bref : explosion " + (BlackSun.explosions() > boom0[0] ? "OK" : "ECHEC")
				+ ", rien de bloqué : " + (BlackSun.flyingCount() == 0 && BlackSun.chargeLevel(player(s).getUUID()) < 0 ? "OK" : "ECHEC")));
	}

	/** Mur juste devant : le Soleil Noir explose contre le mur (il ne le traverse pas) et y creuse une brèche. */
	private static void wall(ClientGameTestContext ctx, TestServerContext server) {
		reset(ctx, server, true);
		int[] boom0 = new int[1];
		server.runOnServer(s -> {
			boom0[0] = BlackSun.explosions();
			FruitAbilities.resetCooldowns(player(s));
		});
		ctx.waitTicks(2);
		ctx.getInput().holdKey(InputConstants.KEY_V);
		ctx.waitTicks(40);
		ctx.getInput().releaseKey(InputConstants.KEY_V);
		ctx.waitTicks(60);
		TestCamera.lookAt(cx + 7, cy + 4, cz + 1, cx, cy + 3, cz + 6);
		ctx.waitTicks(3);
		ctx.takeScreenshot("yamisun_5_mur_breche");
		TestCamera.active = false;
		server.runOnServer(s -> {
			ServerLevel lv = (ServerLevel) player(s).level();
			int gone = 0;
			for (int dx = -4; dx <= 4; dx++) {
				for (int dy = 0; dy < 12; dy++) {
					gone += lv.getBlockState(new BlockPos(px + dx, py + dy, pz + 6)).isAir() ? 1 : 0;
				}
			}
			log("mur juste devant : explosion " + (BlackSun.explosions() > boom0[0] ? "OK" : "ECHEC") + ", brèche de " + gone + " blocs sur 108"
					+ (gone > 0 && gone < 108 ? " OK" : " ECHEC"));
		});
	}

	/** Tir vers le sol : il explose au sol, tout près. */
	private static void ground(ClientGameTestContext ctx, TestServerContext server) {
		reset(ctx, server, false);
		int[] boom0 = new int[1];
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, 80.0F, true);
			boom0[0] = BlackSun.explosions();
			FruitAbilities.resetCooldowns(p);
		});
		ctx.waitTicks(4);
		ctx.getInput().holdKey(InputConstants.KEY_V);
		ctx.waitTicks(30);
		ctx.getInput().releaseKey(InputConstants.KEY_V);
		ctx.waitTicks(40);
		server.runOnServer(s -> log("tir vers le sol : explosion " + (BlackSun.explosions() > boom0[0] ? "OK" : "ECHEC")));
	}

	/** Interruption pendant la charge (fruit retiré) : la sphère disparaît, le joueur est libéré, rien ne reste. */
	private static void interruption(ClientGameTestContext ctx, TestServerContext server) {
		reset(ctx, server, false);
		server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
		ctx.waitTicks(2);
		ctx.getInput().holdKey(InputConstants.KEY_V);
		ctx.waitTicks(50);
		server.runOnServer(s -> player(s).removeAttached(ModAttachments.FRUIT));
		ctx.waitTicks(6);
		ctx.getInput().releaseKey(InputConstants.KEY_V);
		ctx.waitTicks(20);
		ctx.takeScreenshot("yamisun_6_interruption");
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			boolean slowGone = p.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(minepiece.noah.MinePiece.id("yami_black_sun_slow")) == null;
			log("interruption (fruit retiré) : charge annulée " + (BlackSun.chargeLevel(p.getUUID()) < 0 ? "OK" : "ECHEC") + ", aucun soleil lancé "
					+ (BlackSun.flyingCount() == 0 ? "OK" : "ECHEC") + ", joueur libéré " + (slowGone ? "OK" : "ECHEC") + ", pose "
					+ (YamiPose.pose(p) != YamiPose.BLACK_SUN ? "effacée OK" : "ECHEC"));
			p.setAttached(ModAttachments.FRUIT, DevilFruit.YAMI_YAMI_NO_MI);
		});
		ctx.waitTicks(10);
	}

	// ------------------------------------------------------------------ outils

	private static void reset(ClientGameTestContext ctx, TestServerContext server, boolean wall) {
		server.runCommand("kill @e[type=minecraft:husk]");
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, 0.0F, true);
			buildScene(p, wall);
		});
		ctx.waitTicks(20);
	}

	private static void summon(TestServerContext server, String rel, int health) {
		server.runCommand("execute positioned " + cx + " " + cy + " " + cz + " run summon minecraft:husk " + rel
				+ " {PersistenceRequired:1b,NoAI:1b,Silent:1b,attributes:[{id:\"minecraft:max_health\",base:" + health + ".0}],Health:" + health + ".0f}");
	}

	private static List<Husk> husks(MinecraftServer s) {
		return player(s).level().getEntitiesOfClass(Husk.class, new AABB(cx - 40, cy - 10, cz - 40, cx + 40, cy + 30, cz + 60));
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void log(String msg) {
		System.out.println("[YAMI-TEST] " + msg);
	}

	/** Prairie plate (herbe, terre, pierre), quelques arbustes ; mur de briques 6 blocs devant si wall. */
	private static void buildScene(ServerPlayer p, boolean wall) {
		ServerLevel level = (ServerLevel) p.level();
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -30; dx <= 30; dx++) {
			for (int dz = -20; dz <= 45; dz++) {
				for (int dy = -14; dy <= 24; dy++) {
					BlockState st = dy < -2 ? Blocks.STONE.defaultBlockState() : dy < -1 ? Blocks.DIRT.defaultBlockState()
							: dy == -1 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.AIR.defaultBlockState();
					level.setBlock(m.set(px + dx, py + dy, pz + dz), st, 2);
				}
			}
		}
		java.util.Random r = new java.util.Random(3);
		for (int i = 0; i < 60; i++) {
			int dx = r.nextInt(50) - 25, dz = r.nextInt(55) - 10;
			if (Math.abs(dx) < 3 && Math.abs(dz) < 3) {
				continue;
			}
			level.setBlock(m.set(px + dx, py, pz + dz), (i % 4 == 0 ? Blocks.POPPY : Blocks.SHORT_GRASS).defaultBlockState(), 2);
		}
		if (wall) {
			for (int dx = -4; dx <= 4; dx++) {
				for (int dy = 0; dy < 12; dy++) {
					level.setBlock(m.set(px + dx, py + dy, pz + 6), Blocks.STONE_BRICKS.defaultBlockState(), 2);
				}
			}
		}
	}
}
