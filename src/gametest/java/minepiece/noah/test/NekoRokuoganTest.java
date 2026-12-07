package minepiece.noah.test;

import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.neko.NekoAbilities;
import minepiece.noah.ability.neko.NekoForms;
import minepiece.noah.ability.neko.NekoRokuogan;
import minepiece.noah.client.ComfortConfig;
import minepiece.noah.client.cinematic.CinematicCamera;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * Neko Neko no Mi, forme hybride : V « Sai Dai Rin : Rokuōgan », cinématique faite dans Blender. Vraie touche V, vrais
 * ennemis (husks AVEC leur IA : ils marchent vers le joueur et frappent).
 *  1. V sans cible : refusé, pas de recharge ;
 *  2. cinématique (vue du joueur, depuis la 1re personne), monde avancé tick par tick : une capture par plan ; husk de
 *     200 PV (il survit : on voit la projection) ;
 *  3. même scène vue de l'extérieur (cinématiques désactivées dans le confort, caméra de test de côté) : queue, levée, coup ;
 *  4. temps réel, husk normal (20 PV) : il meurt, la caméra revient en 1re personne ;
 *  5. cible tuée pendant la prise : la technique s'arrête, la caméra est rendue.
 * Puis forme léopard (vraie touche B), sa propre cinématique (tools/blender/make_neko_rokuogan_leopard.py) :
 *  L1. cinématique vue du joueur, une capture par temps ; L2. de l'extérieur ; L3. temps réel, husk normal.
 *   ./gradlew runClientGameTest   (entrypoint minepiece.noah.test.NekoRokuoganTest dans src/gametest/resources/fabric.mod.json)
 *   captures : build/run/clientGameTest/screenshots, préfixe rk_
 */
public class NekoRokuoganTest implements FabricClientGameTest {
	private static final int OFFSET = 3300, W = 1600, H = 900;
	private static final int KEY_V = InputConstants.KEY_V;
	private static double cx, cy, cz;
	private static TestServerContext server;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule doDaylightCycle false");
			server.runCommand("gamerule doMobSpawning false");
			server.runCommand("gamemode survival @a");
			server.runCommand("effect give @a saturation infinite 1 true");
			server.runCommand("effect give @a resistance infinite 4 true");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				int x = p.getBlockX() + OFFSET, z = p.getBlockZ();
				for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 4; dz++) level.getChunk((x >> 4) + dx, (z >> 4) + dz);
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				for (int dx = -30; dx <= 30; dx++)
					for (int dz = -20; dz <= 60; dz++) {
						for (int dy = 0; dy < 16; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), 2);
						for (int dy = -3; dy < 0; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
					}
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				p.setAttached(ModAttachments.FRUIT, DevilFruit.NEKO_NEKO_NO_MI);
			});
			place();
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> {
				mc.options.fov().set(70);
				mc.options.setCameraType(CameraType.FIRST_PERSON);
				ComfortConfig.get().cinematics = true;
			});
			ctx.getInput().resizeWindow(W, H);
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(50);

			// ---------------------------------------------------------------- 1. sans cible : refusé
			place();
			face(ctx);
			check(ctx, "V sans cible (doit être refusé)");
			shot(ctx, "rk_00_sans_cible");

			// ---------------------------------------------------------------- 2. cinématique, vue du joueur
			place();
			face(ctx);
			summon(0.3, 4.2, true);
			ctx.waitTicks(2);
			stepped(ctx, "rk_1_cine", new int[] {3, 5, 7, 9, 12, 15, 20, 26, 31, 36, 40, 43, 46, 48, 51, 53, 57, 63, 72, 79}, 84);
			ctx.runOnClient(mc -> System.out.println("[NekoRokuoganTest] après la cinématique : vue " + mc.options.getCameraType()
					+ ", cinématique active " + CinematicCamera.active()));
			shot(ctx, "rk_1_cine_zz_apres");
			clean(ctx);

			// ---------------------------------------------------------------- 3. de l'extérieur (cinématiques coupées)
			ctx.runOnClient(mc -> {
				ComfortConfig.get().cinematics = false;
				mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			});
			place();
			face(ctx);
			summon(0.3, 4.2, true);
			TestCamera.lookAt(cx + 6.8, cy + 2.4, cz + 1.2, cx, cy + 1.3, cz + 2.3);
			TestCamera.hideHud = true;
			ctx.waitTicks(2);
			stepped(ctx, "rk_2_ext", new int[] {5, 7, 10, 14, 22, 30, 38, 44, 50, 52, 56, 62, 70}, 82);
			TestCamera.lookAt(cx - 3.2, cy + 3.0, cz - 3.5, cx, cy + 1.2, cz + 2.5);
			place();
			face(ctx);
			summon(0.3, 4.2, true);
			ctx.waitTicks(2);
			stepped(ctx, "rk_3_dos", new int[] {6, 12, 18, 30, 42, 51}, 82);
			TestCamera.active = false;
			TestCamera.hideHud = false;
			clean(ctx);
			ctx.runOnClient(mc -> {
				ComfortConfig.get().cinematics = true;
				mc.options.setCameraType(CameraType.FIRST_PERSON);
			});
			ctx.waitTicks(5);

			// ---------------------------------------------------------------- 4. temps réel, husk normal
			place();
			face(ctx);
			summon(-0.6, 5.0, false);
			ctx.waitTicks(2);
			reset();
			ctx.getInput().pressKey(KEY_V);
			for (int t = 1; t <= 92; t++) {
				ctx.waitTick();
				if (t == 30 || t == 47) {
					shot(ctx, String.format(Locale.ROOT, "rk_4_temps_reel_t%02d", t));
				}
				if (t == 20 || t == 40) {
					logTarget("temps réel t=" + t);
				}
			}
			ctx.runOnClient(mc -> System.out.println("[NekoRokuoganTest] temps réel, après : vue " + mc.options.getCameraType()
					+ ", cinématique active " + CinematicCamera.active()));
			logHealth("temps réel (husk de 20 PV)");
			shot(ctx, "rk_4_temps_reel_apres");
			clean(ctx);

			// ---------------------------------------------------------------- 5. cible tuée pendant la prise
			place();
			face(ctx);
			summon(0.0, 4.0, true);
			ctx.waitTicks(2);
			reset();
			ctx.getInput().pressKey(KEY_V);
			ctx.waitTicks(25);
			ctx.runOnClient(mc -> System.out.println("[NekoRokuoganTest] cible tuée : avant, cinématique active " + CinematicCamera.active()));
			server.runCommand("kill @e[type=minecraft:husk]");
			ctx.waitTicks(6);
			server.runOnServer(s -> {
				var st = NekoAbilities.state(player(s));
				System.out.println("[NekoRokuoganTest] cible tuée : technique " + st.move() + " (0 = arrêtée)");
			});
			ctx.runOnClient(mc -> System.out.println("[NekoRokuoganTest] cible tuée : après, cinématique active " + CinematicCamera.active()
					+ ", vue " + mc.options.getCameraType()));
			shot(ctx, "rk_5_cible_tuee");
			clean(ctx);

			// ================================================================ LÉOPARD : vraie touche B, puis V
			place();
			face(ctx);
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(60);
			server.runOnServer(s -> System.out.println("[NekoRokuoganTest] léopard : forme " + NekoAbilities.state(player(s)).form()
					+ " (attendu " + NekoForms.LEOPARD + ")"));
			shot(ctx, "rk_l0_forme");

			// ---------------------------------------------------------------- L1. cinématique, vue du joueur
			place();
			face(ctx);
			summon(0.3, 4.2, true);
			ctx.waitTicks(2);
			stepped(ctx, "rk_l1_cine", new int[] {3, 7, 12, 16, 20, 26, 31, 36, 40, 43, 46, 48, 51, 53, 57, 63, 72, 79}, 84);
			ctx.runOnClient(mc -> System.out.println("[NekoRokuoganTest] léopard, après la cinématique : vue " + mc.options.getCameraType()
					+ ", cinématique active " + CinematicCamera.active()));
			shot(ctx, "rk_l1_cine_zz_apres");
			clean(ctx);

			// ---------------------------------------------------------------- L2. de l'extérieur (cinématiques coupées)
			ctx.runOnClient(mc -> {
				ComfortConfig.get().cinematics = false;
				mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			});
			place();
			face(ctx);
			summon(0.3, 4.2, true);
			TestCamera.lookAt(cx + 8.5, cy + 2.6, cz + 0.6, cx, cy + 1.5, cz + 2.0);
			TestCamera.hideHud = true;
			ctx.waitTicks(2);
			stepped(ctx, "rk_l2_ext", new int[] {5, 8, 12, 18, 26, 34, 42, 46, 50, 52, 56, 62, 72}, 82);
			TestCamera.active = false;
			TestCamera.hideHud = false;
			clean(ctx);
			ctx.runOnClient(mc -> {
				ComfortConfig.get().cinematics = true;
				mc.options.setCameraType(CameraType.FIRST_PERSON);
			});
			ctx.waitTicks(5);

			// ---------------------------------------------------------------- L3. temps réel, husk normal
			place();
			face(ctx);
			summon(-0.6, 5.0, false);
			ctx.waitTicks(2);
			reset();
			ctx.getInput().pressKey(KEY_V);
			for (int t = 1; t <= 92; t++) {
				ctx.waitTick();
				if (t == 30 || t == 51) {
					shot(ctx, String.format(Locale.ROOT, "rk_l3_temps_reel_t%02d", t));
				}
				if (t == 20 || t == 40) {
					logTarget("léopard temps réel t=" + t);
				}
			}
			ctx.runOnClient(mc -> System.out.println("[NekoRokuoganTest] léopard temps réel, après : vue " + mc.options.getCameraType()
					+ ", cinématique active " + CinematicCamera.active()));
			logHealth("léopard temps réel (husk de 20 PV)");
			shot(ctx, "rk_l3_temps_reel_apres");
			clean(ctx);
		}
	}

	// ================================================================== outils

	/** Monde figé, touche V, puis tick par tick ; captures aux ticks demandés (depuis le début de la technique). */
	private static void stepped(ClientGameTestContext ctx, String name, int[] at, int total) {
		reset();
		TestCamera.freezeWithWorld = true;
		server.runCommand("tick freeze");
		ctx.waitTicks(3);
		ctx.getInput().pressKey(KEY_V);
		ctx.waitTicks(4);
		server.runOnServer(s -> {
			var st = NekoAbilities.state(player(s));
			System.out.println(String.format(Locale.ROOT, "[NekoRokuoganTest] %s : forme %d, technique %d, cible %d (début %d, maintenant %d)", name,
					st.form(), st.move(), st.target(), st.moveStart(), player(s).level().getGameTime()));
		});
		int idx = 0;
		for (int t = 1; t <= total; t++) {
			server.runCommand("tick step 1");
			ctx.waitTicks(3);
			if (t == NekoRokuogan.GRAB + 1 || t == NekoRokuogan.PULLED || t == NekoRokuogan.LIFTED || t == NekoRokuogan.BLAST - 1) {
				logTarget(name + " t=" + t);
			}
			if (idx < at.length && at[idx] == t) {
				final int tt = t;
				ctx.runOnClient(mc -> System.out.println(String.format(Locale.ROOT, "[NekoRokuoganTest] %s t=%d : cinématique %s, vue %s", name, tt,
						CinematicCamera.active(), mc.options.getCameraType())));
				shot(ctx, String.format(Locale.ROOT, "%s_%02d_t%02d", name, idx + 1, t));
				idx++;
			}
		}
		server.runCommand("tick unfreeze");
		TestCamera.freezeWithWorld = false;
		ctx.waitTicks(25);
		logHealth(name);
	}

	/** V sans cible : aucune recharge lancée, aucune technique. */
	private static void check(ClientGameTestContext ctx, String label) {
		reset();
		ctx.waitTicks(2);
		ctx.getInput().pressKey(KEY_V);
		ctx.waitTicks(5);
		server.runOnServer(s -> {
			int cd = FruitAbilities.remainingCooldown(player(s), 3);
			int move = NekoAbilities.state(player(s)).move();
			System.out.println("[NekoRokuoganTest] " + label + " : recharge " + cd + ", technique " + move
					+ (cd == 0 && move == 0 ? " -> OK (refusé)" : " -> ERREUR (lancé)"));
		});
	}

	private static void reset() {
		server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
	}

	/** Husk AVEC son IA (il marche vers le joueur et frappe) ; tough : 200 PV (survit au coup). */
	private static void summon(double dx, double dz, boolean tough) {
		String hp = tough ? ",Health:200f,attributes:[{id:\"minecraft:max_health\",base:200}]" : "";
		server.runCommand(String.format(Locale.ROOT, "summon minecraft:husk %.2f %.2f %.2f {PersistenceRequired:1b,Rotation:[180f,0f]%s}", cx + dx, cy, cz + dz, hp));
	}

	private static void clean(ClientGameTestContext ctx) {
		server.runCommand("kill @e[type=minecraft:husk]");
		ctx.waitTicks(40);
		server.runCommand("kill @e[type=minecraft:item]");
		server.runCommand("kill @e[type=minecraft:experience_orb]");
		ctx.waitTicks(5);
	}

	private static void logTarget(String label) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			StringBuilder b = new StringBuilder("[NekoRokuoganTest] " + label + " : husks");
			for (LivingEntity e : p.level().getEntitiesOfClass(Husk.class, new AABB(cx - 30, cy - 5, cz - 20, cx + 30, cy + 20, cz + 60))) {
				b.append(String.format(Locale.ROOT, " [pieds %.2f,%.2f,%.2f du joueur]", e.getX() - p.getX(), e.getY() - p.getY(), e.getZ() - p.getZ()));
			}
			System.out.println(b);
		});
	}

	private static void logHealth(String label) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			StringBuilder b = new StringBuilder("[NekoRokuoganTest] " + label + " : husks");
			int n = 0;
			for (LivingEntity e : p.level().getEntitiesOfClass(Husk.class, new AABB(cx - 30, cy - 5, cz - 20, cx + 30, cy + 20, cz + 60))) {
				b.append(String.format(Locale.ROOT, " [%.1f,%.1f,%.1f santé %.0f/%.0f]", e.getX() - cx, e.getY() - cy, e.getZ() - cz, e.getHealth(), e.getMaxHealth()));
				n++;
			}
			b.append(n == 0 ? " aucun (mort)" : "");
			b.append(String.format(Locale.ROOT, " ; joueur en %.1f,%.1f,%.1f, recharge V %d", p.getX() - cx, p.getY() - cy, p.getZ() - cz,
					FruitAbilities.remainingCooldown(p, 3)));
			System.out.println(b);
		});
	}

	/** Corps et tête du joueur local tournés plein sud. */
	private static void face(ClientGameTestContext ctx) {
		ctx.runOnClient(mc -> {
			mc.player.setYRot(0.0F);
			mc.player.setXRot(0.0F);
			mc.player.setYHeadRot(0.0F);
			mc.player.setYBodyRot(0.0F);
			mc.player.yBodyRotO = 0.0F;
			mc.player.yHeadRotO = 0.0F;
			mc.player.yRotO = 0.0F;
		});
		ctx.waitTick();
	}

	private static void shot(ClientGameTestContext ctx, String name) {
		ctx.takeScreenshot(TestScreenshotOptions.of(name));
	}

	private static void place() {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, 0.0F, true);
			p.setDeltaMovement(0, 0, 0);
		});
	}

	private static ServerPlayer player(net.minecraft.server.MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
