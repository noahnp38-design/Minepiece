package minepiece.noah.test;

import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.neko.NekoAbilities;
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
 * Neko Neko no Mi, modèle Léopard : les 4 techniques en jeu, avec les vraies touches (W = Z physique, X, C, V) et des
 * cibles immobiles (husks sans IA, 200 PV). Monde figé, avancé tick par tick : chaque attaque est capturée à plusieurs
 * instants ; la santé des cibles est relevée après chaque attaque (dégâts réels).
 *  - humain : Bachi ; X refusé (forme hybride ou léopard) ;
 *  - hybride : Bachi, Gaichō (de côté et de dessus), Madara, Rokuōgan (saisie par la queue, onde qui traverse) ;
 *  - léopard : Bachi (coup de patte), Gaichō, Madara (bond et lacérations) ; V refusé.
 *   ./gradlew runClientGameTest   (entrypoint minepiece.noah.test.NekoAttackTest dans src/gametest/resources/fabric.mod.json)
 *   captures : build/run/clientGameTest/screenshots, préfixe atk_
 */
public class NekoAttackTest implements FabricClientGameTest {
	private static final int OFFSET = 2900, W = 1600, H = 900;
	private static final int KEY_W = InputConstants.KEY_Z, KEY_X = InputConstants.KEY_X, KEY_C = InputConstants.KEY_C, KEY_V = InputConstants.KEY_V;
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
						for (int dy = 0; dy < 14; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), 2);
						for (int dy = -3; dy < 0; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
					}
				// un mur au bout du couloir : la balle et la lame s'y arrêtent
				for (int dx = -6; dx <= 6; dx++) for (int dy = 0; dy < 6; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + 26), Blocks.STONE_BRICKS.defaultBlockState(), 2);
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				p.setAttached(ModAttachments.FRUIT, DevilFruit.NEKO_NEKO_NO_MI);
			});
			place();
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> mc.options.fov().set(70));
			ctx.getInput().resizeWindow(W, H);
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			ctx.waitTicks(5);

			// ---------------------------------------------------------------- humain : Bachi, X refusé
			ctx.getInput().pressKey(InputConstants.KEY_F1);   // interface masquée pour les captures d'attaques
			face(ctx);
			summon(0, 10);
			side(ctx, 10);
			attack(ctx, KEY_W, "atk_01_humain_bachi", new int[] {2, 3, 5}, 10);
			check(ctx, KEY_X, 1, "X en forme humaine (doit être refusé)");
			clean(ctx);

			// ---------------------------------------------------------------- hybride
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(45);
			ctx.getInput().pressKey(InputConstants.KEY_F1);   // interface visible : bandeau de forme et icônes
			TestCamera.active = false;
			ctx.waitTicks(5);
			shot(ctx, "atk_00_hud_hybride");
			ctx.getInput().pressKey(InputConstants.KEY_F1);

			place();
			face(ctx);
			summon(0, 10);
			side(ctx, 10);
			attack(ctx, KEY_W, "atk_02_bachi", new int[] {2, 4, 5, 7}, 12);
			clean(ctx);

			place();
			face(ctx);
			summon(0, 7);
			summon(-1.2, 13);
			side(ctx, 8);
			attack(ctx, KEY_X, "atk_03_gaicho", new int[] {5, 9, 11, 14, 17}, 22);
			clean(ctx);
			place();
			face(ctx);
			summon(0, 7);
			summon(-1.2, 13);
			TestCamera.lookAt(cx + 0.6, cy + 13.0, cz + 4.0, cx, cy + 1.0, cz + 9.0);
			ctx.waitTicks(2);
			attack(ctx, KEY_X, "atk_03b_gaicho_dessus", new int[] {11, 13, 15}, 22);
			clean(ctx);
			place();
			face(ctx);
			summon(0, 7);
			summon(-1.2, 13);
			TestCamera.lookAt(cx - 1.2, cy + 4.2, cz - 4.0, cx, cy + 1.0, cz + 8.0);
			ctx.waitTicks(2);
			attack(ctx, KEY_X, "atk_03c_gaicho_dos", new int[] {10, 12, 14}, 22);
			clean(ctx);

			place();
			face(ctx);
			summon(0, 2.3);
			TestCamera.lookAt(cx + 5.0, cy + 2.6, cz + 3.6, cx, cy + 1.5, cz + 1.3);
			ctx.waitTicks(2);
			attack(ctx, KEY_C, "atk_04_madara", new int[] {6, 9, 14, 19, 23}, 28);
			clean(ctx);

			place();
			face(ctx);
			summon(0, 4.5);
			summon(0.4, 8.5);
			TestCamera.lookAt(cx + 7.5, cy + 2.6, cz + 3.5, cx, cy + 1.3, cz + 3.0);
			ctx.waitTicks(2);
			attack(ctx, KEY_V, "atk_05_rokuogan", new int[] {4, 6, 9, 14, 17, 19, 21, 24}, 38);
			clean(ctx);

			// ---------------------------------------------------------------- léopard
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(50);
			place();
			face(ctx);
			summon(0, 10);
			side(ctx, 10);
			attack(ctx, KEY_W, "atk_06_leo_bachi", new int[] {2, 3, 5}, 10);
			clean(ctx);

			place();
			face(ctx);
			summon(0, 7);
			summon(-1.2, 13);
			side(ctx, 8);
			attack(ctx, KEY_X, "atk_07_leo_gaicho", new int[] {4, 8, 10, 13}, 22);
			clean(ctx);

			place();
			face(ctx);
			summon(0, 5);
			TestCamera.lookAt(cx + 7.0, cy + 2.4, cz + 3.4, cx, cy + 0.9, cz + 3.4);
			ctx.waitTicks(2);
			attackLive(ctx, KEY_C, "atk_08_leo_madara", new int[] {2, 5, 8, 11, 15, 20}, 28);
			check(ctx, KEY_V, 3, "V en forme léopard (doit être refusé)");
			clean(ctx);

			TestCamera.active = false;
			ctx.getInput().pressKey(InputConstants.KEY_F1);
			ctx.waitTicks(5);
		}
	}

	// ================================================================== outils

	/** Monde figé, touche, puis tick par tick ; captures aux ticks demandés (comptés depuis la prise en compte de la touche). */
	private static void attack(ClientGameTestContext ctx, int key, String name, int[] at, int total) {
		reset();
		ctx.waitTicks(2);
		TestCamera.freezeWithWorld = true;
		server.runCommand("tick freeze");
		ctx.waitTicks(3);
		ctx.getInput().pressKey(key);
		ctx.waitTicks(4);
		server.runOnServer(s -> {
			var st = NekoAbilities.state(player(s));
			System.out.println(String.format(Locale.ROOT, "[NekoAttackTest] %s : forme %d, technique %d (début %d, maintenant %d)", name, st.form(), st.move(),
					st.moveStart(), player(s).level().getGameTime()));
		});
		int idx = 0;
		for (int t = 1; t <= total; t++) {
			server.runCommand("tick step 1");
			ctx.waitTicks(3);
			if (idx < at.length && at[idx] == t) {
				shot(ctx, String.format(Locale.ROOT, "%s_%d_t%02d", name, idx + 1, t));
				idx++;
			}
		}
		server.runCommand("tick unfreeze");
		TestCamera.freezeWithWorld = false;
		ctx.waitTicks(25);
		logHealth(name);
	}

	/** Comme attack, mais en temps réel (le joueur doit bouger : bond du léopard) ; ticks comptés depuis l'appui. */
	private static void attackLive(ClientGameTestContext ctx, int key, String name, int[] at, int total) {
		reset();
		ctx.waitTicks(2);
		ctx.getInput().pressKey(key);
		int idx = 0;
		for (int t = 1; t <= total; t++) {
			ctx.waitTick();
			if (idx < at.length && at[idx] == t) {
				shot(ctx, String.format(Locale.ROOT, "%s_%d_t%02d", name, idx + 1, t));
				idx++;
			}
			if (t == 6 || t == 14) {
				server.runOnServer(s -> {
					ServerPlayer p = player(s);
					System.out.println(String.format(Locale.ROOT, "[NekoAttackTest] %s : joueur en %.2f,%.2f,%.2f", name, p.getX() - cx, p.getY() - cy, p.getZ() - cz));
				});
			}
		}
		ctx.waitTicks(25);
		logHealth(name);
	}

	/** Une touche qui doit être refusée : aucune recharge lancée. */
	private static void check(ClientGameTestContext ctx, int key, int slot, String label) {
		reset();
		ctx.waitTicks(2);
		ctx.getInput().pressKey(key);
		ctx.waitTicks(5);
		server.runOnServer(s -> {
			int cd = FruitAbilities.remainingCooldown(player(s), slot);
			System.out.println("[NekoAttackTest] " + label + " : recharge " + cd + (cd == 0 ? " -> OK (refusé)" : " -> ERREUR (lancé)"));
		});
	}

	private static void reset() {
		server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
	}

	private static void summon(double dx, double dz) {
		server.runCommand(String.format(Locale.ROOT, "summon minecraft:husk %.2f %.2f %.2f {PersistenceRequired:1b,Silent:1b,NoAI:1b,Rotation:[180f,0f],"
				+ "Health:200f,attributes:[{id:\"minecraft:max_health\",base:200}]}", cx + dx, cy, cz + dz));
	}

	private static void clean(ClientGameTestContext ctx) {
		server.runCommand("kill @e[type=minecraft:husk]");
		ctx.waitTicks(40);   // fumées de mort dissipées (sinon figées dans les captures suivantes)
		server.runCommand("kill @e[type=minecraft:item]");
		server.runCommand("kill @e[type=minecraft:experience_orb]");
		ctx.waitTicks(5);
	}

	private static void logHealth(String label) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			StringBuilder b = new StringBuilder("[NekoAttackTest] " + label + " : cibles");
			for (LivingEntity e : p.level().getEntitiesOfClass(Husk.class, new AABB(cx - 30, cy - 5, cz - 20, cx + 30, cy + 20, cz + 60))) {
				b.append(String.format(Locale.ROOT, " [%.1f,%.1f,%.1f sante %.0f/200]", e.getX() - cx, e.getY() - cy, e.getZ() - cz, e.getHealth()));
			}
			b.append(String.format(Locale.ROOT, " ; joueur en %.1f,%.1f,%.1f", p.getX() - cx, p.getY() - cy, p.getZ() - cz));
			System.out.println(b);
		});
	}

	/** Caméra de côté (à droite du couloir), centrée à mid blocs devant le joueur. */
	private static void side(ClientGameTestContext ctx, double mid) {
		TestCamera.lookAt(cx + 6.5, cy + 2.4, cz + mid * 0.5, cx, cy + 1.1, cz + mid * 0.5);
		ctx.waitTicks(2);
	}

	/** Corps et tête du joueur local tournés plein sud (le corps ne suit pas tout seul la tête à l'arrêt). */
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

	/** Le joueur au point de départ, tourné vers le sud. */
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
