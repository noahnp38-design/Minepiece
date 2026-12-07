package minepiece.noah.test;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.MinePiece;
import minepiece.noah.ability.phoenix.PhoenixAbilities;
import minepiece.noah.ability.phoenix.PhoenixAnim;
import minepiece.noah.ability.phoenix.PhoenixState;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;

/**
 * Vol du phénix SANS touche à lui (les touches « Phénix : décoller / se poser » (G) et « Phénix : planer » (Alt gauche)
 * ont été supprimées) : tout avec les vraies touches normales du jeu, pressées au clavier, en forme hybride.
 *  - double appui sur Saut : décollage ; Saut maintenu : montée ;
 *  - Avancer : vol ; lâcher Avancer en vitesse : plané (on garde sa lancée, l'altitude baisse doucement) ;
 *  - G et Alt gauche : plus aucun effet ;
 *  - Reculer : freinage, puis vol sur place ;
 *  - double appui sur Saut en vol : vol coupé, chute amortie jusqu'au sol (aucun dégât, même de haut) ;
 *  - redécollage (double Saut), puis S'accroupir jusqu'au sol : atterrissage automatique ;
 *  - Options > Commandes : plus aucune touche ni catégorie du phénix.
 * Chaque étape est vérifiée sur l'état du serveur ; le test échoue à la fin si une vérification a raté.
 *   ./gradlew runClientGameTest   (entrypoint minepiece.noah.test.PhoenixVolTouchesTest dans src/gametest/resources/fabric.mod.json)
 *   captures : build/run/clientGameTest/screenshots, préfixe vol_
 */
public class PhoenixVolTouchesTest implements FabricClientGameTest {
	private static final int OFFSET = 2600;
	private static double cx, cy, cz;
	private static TestServerContext server;
	private static final List<String> FAILS = new ArrayList<>();

	@Override
	public void runTest(ClientGameTestContext ctx) {
		FAILS.clear();
		try (TestSingleplayerContext sp = ctx.worldBuilder().adjustSettings(st -> {
			var presets = st.getSettings().worldgenLoadContext().lookupOrThrow(Registries.WORLD_PRESET);
			st.setWorldType(new WorldCreationUiState.WorldTypeEntry(presets.getOrThrow(WorldPresets.FLAT)));
		}).create()) {
			server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamemode survival @a");
			server.runCommand("effect give @a saturation infinite 1 true");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				int x = p.getBlockX() + OFFSET, z = p.getBlockZ();
				for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 8; dz++) level.getChunk((x >> 4) + dx, (z >> 4) + dz);
				cx = x + 0.5;
				cy = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				cz = z + 0.5;
				p.setAttached(ModAttachments.FRUIT, DevilFruit.TORI_TORI_NO_MI_PHOENIX);
				p.setAttached(ModAttachments.LEVEL, new minepiece.noah.data.PlayerLevel(20, 0));
			});
			place();
			ctx.waitTicks(40);
			ctx.getInput().resizeWindow(1600, 900);
			ctx.runOnClient(mc -> {
				mc.options.fov().set(70);
				mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			});
			ctx.waitTicks(5);

			// ---- forme hybride (B), au sol
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(80);
			check("forme hybride", state().form() == PhoenixAnim.HYBRID, "forme " + state().form());
			shot(ctx, "vol_01_hybride_au_sol");

			// ---- 1. décollage : double appui sur Saut
			doubleJump(ctx);
			ctx.waitTicks(8);
			shot(ctx, "vol_02_decollage_double_saut");
			ctx.waitTicks(30);
			check("décollage par double Saut", state().flying(), "mode " + state().flight());

			// ---- 2. montée : Saut maintenu
			double y0 = y(ctx);
			ctx.getInput().holdKey(InputConstants.KEY_SPACE);
			ctx.waitTicks(30);
			shot(ctx, "vol_03_montee_saut_maintenu");
			ctx.waitTicks(25);
			ctx.getInput().releaseKey(InputConstants.KEY_SPACE);
			ctx.waitTicks(10);
			double y1 = y(ctx);
			check("montée avec Saut", y1 - y0 > 12.0 && state().flying(), fmt("+%.1f blocs", y1 - y0));

			// ---- 3. vol : Avancer maintenu
			ctx.getInput().holdKey(InputConstants.KEY_W);
			ctx.waitTicks(30);
			shot(ctx, "vol_04_vol_avancer");
			ctx.waitTicks(10);
			int fwdMode = state().flight();
			double fwdSpeed = hSpeed(ctx);
			check("vol en avançant", fwdMode == PhoenixAnim.FLY_CRUISE && fwdSpeed > 0.4, fmt("mode %d, %.2f bloc/tick", fwdMode, fwdSpeed));

			// ---- 4. plané : on lâche Avancer en pleine vitesse
			ctx.getInput().releaseKey(InputConstants.KEY_W);
			ctx.waitTicks(6);
			Vec3 g0 = pos(ctx);
			int glideMode = state().flight();
			shot(ctx, "vol_05_plane_avancer_lache");
			ctx.waitTicks(20);
			Vec3 g1 = pos(ctx);
			double glideH = Math.hypot(g1.x - g0.x, g1.z - g0.z), glideDrop = g0.y - g1.y;
			check("plané en lâchant Avancer", glideMode == PhoenixAnim.FLY_GLIDE && state().flight() == PhoenixAnim.FLY_GLIDE
					&& glideH > 6.0 && glideDrop > 0.2 && glideDrop < 4.0,
					fmt("mode %d puis %d ; %.1f blocs parcourus, %.1f blocs perdus en 1 s", glideMode, state().flight(), glideH, glideDrop));
			shot(ctx, "vol_06_plane_suite");

			// ---- 5. les anciennes touches G et Alt gauche ne font plus rien
			tap(ctx, InputConstants.KEY_G);
			ctx.getInput().holdKey(InputConstants.KEY_LALT);     // l'ancienne touche « planer » se maintenait
			ctx.waitTicks(10);
			ctx.getInput().releaseKey(InputConstants.KEY_LALT);
			ctx.waitTicks(10);
			check("G et Alt gauche sans effet", state().flying() && state().flight() == PhoenixAnim.FLY_GLIDE, "mode " + state().flight());

			// ---- 6. freinage (Reculer), puis vol sur place
			// le freinage est bref (quelques ticks) : on relève l'état du serveur à chaque tick
			ctx.getInput().holdKey(InputConstants.KEY_S);
			boolean braked = false;
			for (int i = 0; i < 16; i++) {
				ctx.waitTick();
				braked |= state().flight() == PhoenixAnim.FLY_BRAKE;
				if (i == 1) shot(ctx, "vol_07_freinage_reculer");
			}
			ctx.getInput().releaseKey(InputConstants.KEY_S);
			ctx.waitTicks(25);
			check("freinage puis vol sur place", braked && state().flight() == PhoenixAnim.FLY_HOVER && hSpeed(ctx) < 0.15,
					fmt("freinage vu : %b, puis mode %d à %.2f bloc/tick", braked, state().flight(), hSpeed(ctx)));
			shot(ctx, "vol_08_vol_sur_place");

			// ---- 7. double Saut en vol : vol coupé, chute amortie jusqu'au sol
			double high = y(ctx) - cy;
			float hp0 = health();
			doubleJump(ctx);
			ctx.waitTicks(6);
			check("vol coupé par double Saut", !state().flying(), "mode " + state().flight());
			shot(ctx, "vol_09_vol_coupe_chute");
			float minHp = hp0;
			int fall = 0;
			while (!onGround() && fall < 200) {
				ctx.waitTick();
				fall++;
				minHp = Math.min(minHp, health());
			}
			for (int i = 0; i < 10; i++) {
				ctx.waitTick();
				minHp = Math.min(minHp, health());
			}
			check("chute amortie jusqu'au sol", onGround() && minHp >= hp0 - 0.01F,
					fmt("chute de %.1f blocs en %d ticks, vie %.1f -> min %.1f", high, fall, hp0, minHp));
			shot(ctx, "vol_10_au_sol_sans_degat");

			// ---- 8. redécollage (double Saut), un peu de vol, puis S'accroupir jusqu'au sol : atterrissage
			doubleJump(ctx);
			ctx.waitTicks(30);
			check("redécollage par double Saut", state().flying(), "mode " + state().flight());
			ctx.getInput().holdKey(InputConstants.KEY_W);
			ctx.waitTicks(20);
			ctx.getInput().releaseKey(InputConstants.KEY_W);
			shot(ctx, "vol_11_redecollage");
			float hp1 = health();
			ctx.getInput().holdKey(InputConstants.KEY_LSHIFT);
			ctx.waitTicks(8);
			shot(ctx, "vol_12_descente_accroupi");
			int down = 0;
			while (state().flying() && down < 200) {
				ctx.waitTick();
				down++;
			}
			ctx.waitTicks(6);
			shot(ctx, "vol_13_atterrissage");
			ctx.getInput().releaseKey(InputConstants.KEY_LSHIFT);
			ctx.waitTicks(20);
			check("atterrissage automatique au sol", !state().flying() && onGround() && health() >= hp1 - 0.01F,
					fmt("posé en %d ticks, vie %.1f -> %.1f", down, hp1, health()));
			shot(ctx, "vol_14_pose");

			// ---- 9. Options > Commandes : plus aucune touche ni catégorie du phénix
			String phoenixKeys = ctx.computeOnClient(mc -> {
				StringBuilder found = new StringBuilder();
				for (KeyMapping k : mc.options.keyMappings) {
					if (k.getName().contains("phoenix") || k.getCategory().id().getPath().contains("phoenix")) found.append(k.getName()).append(' ');
				}
				return found.toString().trim();
			});
			check("aucune touche du phénix dans les commandes", phoenixKeys.isEmpty(), phoenixKeys.isEmpty() ? "aucune" : phoenixKeys);
			ctx.setScreen(() -> new KeyBindsScreen(null, Minecraft.getInstance().options));
			ctx.waitTicks(10);
			for (int i = 0; i < 60; i++) ctx.getInput().scroll(-10);
			ctx.waitTicks(10);
			shot(ctx, "vol_15_commandes_fin");
			for (int page = 1; page <= 3; page++) {
				for (int i = 0; i < 4; i++) ctx.getInput().scroll(3);
				ctx.waitTicks(5);
				shot(ctx, "vol_" + (15 + page) + "_commandes_" + (page + 1));
			}
			ctx.setScreen(() -> null);
		}
		MinePiece.LOGGER.info("[vol phénix] bilan : {}", FAILS.isEmpty() ? "tout est bon" : FAILS.size() + " échec(s) : " + FAILS);
		if (!FAILS.isEmpty()) throw new AssertionError("Vol du phénix : " + FAILS);
	}

	/**
	 * Double appui sur Saut, comme au clavier : chaque appui dure 2 ticks (pressKey de Fabric relâche la touche avant le
	 * tick suivant : le jeu, qui lit « Saut enfoncé » à chaque tick, ne la verrait jamais).
	 */
	private static void doubleJump(ClientGameTestContext ctx) {
		tap(ctx, InputConstants.KEY_SPACE);
		ctx.waitTicks(2);
		tap(ctx, InputConstants.KEY_SPACE);
	}

	private static void tap(ClientGameTestContext ctx, int key) {
		ctx.getInput().holdKeyFor(key, 2);
	}

	private static void check(String what, boolean ok, String detail) {
		MinePiece.LOGGER.info("[vol phénix] {} : {} ({})", ok ? "OK   " : "ÉCHEC", what, detail);
		if (!ok) FAILS.add(what + " (" + detail + ")");
	}

	private static String fmt(String f, Object... args) {
		return String.format(Locale.ROOT, f, args);
	}

	private static void shot(ClientGameTestContext ctx, String name) {
		ctx.takeScreenshot(TestScreenshotOptions.of(name));
	}

	private static PhoenixState state() {
		return server.computeOnServer(s -> PhoenixAbilities.state(player(s)));
	}

	private static float health() {
		return server.computeOnServer(s -> player(s).getHealth());
	}

	private static boolean onGround() {
		return server.computeOnServer(s -> player(s).onGround());
	}

	private static double y(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> mc.player.getY());
	}

	private static Vec3 pos(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> mc.player.position());
	}

	private static double hSpeed(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> {
			Vec3 v = mc.player.getDeltaMovement();
			return Math.sqrt(v.x * v.x + v.z * v.z);
		});
	}

	/** Le joueur au point de départ, tourné vers le sud (+Z), regard à l'horizontale. */
	private static void place() {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, 0.0F, true);
			p.setDeltaMovement(0, 0, 0);
		});
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
