package minepiece.noah.test;

import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.ope.OpeAbilities;
import minepiece.noah.ability.ope.OpeState;
import minepiece.noah.client.ProfileScreen;
import minepiece.noah.data.CombatStyle;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.Faction;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.data.PlayerLevel;
import minepiece.noah.data.PlayerProfile;
import minepiece.noah.data.Race;
import minepiece.noah.item.ModItems;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * Ope Ope no Mi : la ROOM (B maintenu : le dôme grandit) et les 4 techniques en jeu, avec les vraies touches (W = Z
 * physique, X maintenu, C, V) et des cibles immobiles (husks sans IA, 200 PV). Captures en temps réel, caméra fixe ;
 * santé des cibles et positions relevées après chaque technique (dégâts et échanges réels).
 *  - interface : logos des 4 attaques, bandeau ROOM ;
 *  - ROOM : ouverture vue de loin (le dôme grandit puis se fige), vue de l'intérieur, fermeture ;
 *  - Shambles : échange avec un husk, puis saut vers un point visé au sol ;
 *  - Takt : un carré de pierre soulevé, qui suit le regard puis est lancé sur deux husks ; puis un husk soulevé et lancé ;
 *  - Counter Shock : décharge à bout portant, arcs vers deux voisins ;
 *  - Gamma Knife : cinématique du coup ultime (le détail : OpeGammaTest) ;
 *  - fiche du joueur (onglet Fruit), fruit en main et dans l'inventaire.
 *   ./gradlew runClientGameTest   (entrypoint minepiece.noah.test.OpeVisualTest dans src/gametest/resources/fabric.mod.json)
 *   captures : build/run/clientGameTest/screenshots, préfixe ope_
 */
public class OpeVisualTest implements FabricClientGameTest {
	private static final int OFFSET = 3100, W = 1600, H = 900, FRUIT_TAB = 2;
	private static final int KEY_W = InputConstants.KEY_Z, KEY_X = InputConstants.KEY_X, KEY_C = InputConstants.KEY_C,
			KEY_V = InputConstants.KEY_V, KEY_B = InputConstants.KEY_B;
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
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamemode survival @a");
			server.runCommand("effect give @a saturation infinite 1 true");
			server.runCommand("effect give @a resistance infinite 4 true");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				int x = p.getBlockX() + OFFSET, z = p.getBlockZ();
				for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) level.getChunk((x >> 4) + dx, (z >> 4) + dz);
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				for (int dx = -26; dx <= 26; dx++)
					for (int dz = -26; dz <= 30; dz++) {
						for (int dy = 0; dy < 16; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), 2);
						for (int dy = -3; dy < 0; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
					}
				// quelques repères dans la ROOM (rochers, colonne) pour juger de sa taille
				for (int[] r : new int[][] {{-12, 8}, {14, 4}, {-6, -14}, {9, -10}, {17, 15}}) {
					for (int dy = 0; dy < 2 + Math.abs(r[0]) % 3; dy++) level.setBlock(new BlockPos(x + r[0], y + dy, z + r[1]), Blocks.MOSSY_COBBLESTONE.defaultBlockState(), 2);
				}
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				p.setAttached(ModAttachments.PROFILE, new PlayerProfile(Race.HUMAN, Faction.PIRATE, CombatStyle.SWORDSMAN));
				p.setAttached(ModAttachments.LEVEL, new PlayerLevel(100, 0L));
				p.setAttached(ModAttachments.FRUIT, DevilFruit.OPE_OPE_NO_MI);
				p.getInventory().setItem(0, new ItemStack(ModItems.OPE_OPE_NO_MI));
			});
			place();
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> mc.options.fov().set(70));
			ctx.getInput().resizeWindow(W, H);
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			ctx.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(1));
			ctx.waitTicks(5);
			face(ctx, 0.0F);

			// ---------------------------------------------------------------- interface : logos, technique sans ROOM refusée
			shot(ctx, "ope_00_hud");
			check(ctx, KEY_C, 2, "C sans ROOM (doit être refusé)");
			ctx.getInput().pressKey(InputConstants.KEY_F1);   // interface masquée pour les captures
			ctx.waitTicks(2);

			// ---------------------------------------------------------------- ROOM : B maintenu 20 ticks (rayon 10 -> 20)
			wide();
			ctx.waitTicks(2);
			ctx.getInput().holdKey(KEY_B);
			int[] at = {2, 6, 12, 19};
			int idx = 0;
			for (int t = 1; t <= 20; t++) {
				ctx.waitTick();
				if (idx < at.length && at[idx] == t) {
					shot(ctx, String.format(Locale.ROOT, "ope_01_room_ouverture_%d_t%02d", idx + 1, t));
					idx++;
				}
			}
			ctx.getInput().releaseKey(KEY_B);
			ctx.waitTicks(8);
			shot(ctx, "ope_01_room_ouverture_5_figee");
			logRoom("ROOM après relâchement de B");
			ctx.waitTicks(30);
			logRoom("ROOM 30 ticks plus tard");
			TestCamera.lookAt(cx - 9.0, cy + 1.8, cz - 8.0, cx + 6.0, cy + 4.0, cz + 10.0);
			ctx.waitTicks(3);
			shot(ctx, "ope_02_room_interieur");
			TestCamera.lookAt(cx + 3.0, cy + 34.0, cz - 3.0, cx, cy, cz + 0.5);
			ctx.waitTicks(3);
			shot(ctx, "ope_02_room_dessus");

			// bandeau ROOM visible dans l'interface
			ctx.getInput().pressKey(InputConstants.KEY_F1);
			TestCamera.active = false;
			ctx.waitTicks(4);
			shot(ctx, "ope_03_hud_room");
			ctx.getInput().pressKey(InputConstants.KEY_F1);
			ctx.waitTicks(2);

			// ---------------------------------------------------------------- Shambles : échange avec un husk
			extendRoom();
			place();
			face(ctx, 0.0F);
			summon(0, 9);
			side(ctx, 9);
			live(ctx, KEY_W, "ope_04_shambles_echange", new int[] {1, 2, 4, 7}, 12);
			logScene("Shambles (échange) : le joueur doit être vers z=9, le husk vers z=0");
			clean(ctx);

			// Shambles vers un point visé au sol
			place();
			face(ctx, 11.0F);
			side(ctx, 8);
			live(ctx, KEY_W, "ope_05_shambles_point", new int[] {1, 3, 6}, 10);
			logScene("Shambles (point au sol) : le joueur doit être vers z=8");

			// ---------------------------------------------------------------- Takt : carré de pierre
			extendRoom();
			place();
			server.runOnServer(s -> {
				ServerLevel level = (ServerLevel) player(s).level();
				for (int dx = -1; dx <= 1; dx++) for (int dz = 3; dz <= 5; dz++) level.setBlock(new BlockPos((int) Math.floor(cx) + dx, (int) cy, (int) Math.floor(cz) + dz), Blocks.COBBLESTONE.defaultBlockState(), 3);
			});
			summon(-1.6, 15);
			summon(1.6, 15);
			ctx.waitTicks(3);
			face(ctx, 8.8F);
			TestCamera.lookAt(cx + 10.5, cy + 3.6, cz + 3.0, cx, cy + 2.2, cz + 8.0);
			ctx.waitTicks(2);
			takt(ctx, "ope_06_takt_pierre", 30, -14.0F, -1.0F);
			clean(ctx);

			// Takt : un husk soulevé et lancé
			extendRoom();
			place();
			summon(0, 6);
			face(ctx, 0.0F);
			TestCamera.lookAt(cx + 11.0, cy + 4.0, cz + 4.0, cx, cy + 3.0, cz + 9.0);
			ctx.waitTicks(2);
			takt(ctx, "ope_07_takt_husk", 26, -24.0F, 4.0F);
			clean(ctx);

			// ---------------------------------------------------------------- Counter Shock : à bout portant, deux voisins
			extendRoom();
			place();
			face(ctx, 0.0F);
			summon(0, 2.4);
			summon(1.7, 4.6);
			summon(-1.7, 4.6);
			TestCamera.lookAt(cx + 6.2, cy + 2.6, cz + 0.6, cx, cy + 1.2, cz + 2.6);
			ctx.waitTicks(2);
			live(ctx, KEY_C, "ope_08_counter_shock", new int[] {1, 2, 3, 5, 9}, 30);
			logScene("Counter Shock : 12 dégâts sur la cible (+ recul, étourdie), 5 sur les voisins");
			clean(ctx);

			// ---------------------------------------------------------------- Gamma Knife : cinématique (le détail : OpeGammaTest)
			extendRoom();
			place();
			face(ctx, 0.0F);
			summon(0, 4.2);
			TestCamera.lookAt(cx + 5.6, cy + 2.2, cz + 1.4, cx, cy + 1.3, cz + 3.4);
			ctx.waitTicks(2);
			live(ctx, KEY_V, "ope_09_gamma_knife", new int[] {1, 3, 5, 6, 8, 12, 24}, 30);
			logScene("Gamma Knife (la lame se forme, Law bondit)");
			ctx.waitTicks(100);
			logScene("Gamma Knife (fin de la cinématique) : 14 + 4 x 3 = 26 dégâts");
			clean(ctx);

			// ---------------------------------------------------------------- fermeture de la ROOM
			place();
			face(ctx, 0.0F);
			wide();
			ctx.waitTicks(2);
			live(ctx, KEY_B, "ope_10_room_fermeture", new int[] {1, 4, 8, 11}, 14);
			logRoom("ROOM après B");
			check(ctx, KEY_W, 0, "W après fermeture de la ROOM (doit être refusé)");
			TestCamera.active = false;
			ctx.getInput().pressKey(InputConstants.KEY_F1);
			ctx.waitTicks(3);
			shot(ctx, "ope_11_hud_recharge_room");

			// ---------------------------------------------------------------- fiche du joueur : onglet Fruit
			ctx.getInput().resizeWindow(1920, 1080);
			ctx.runOnClient(mc -> {
				mc.options.guiScale().set(0);
				mc.resizeGui();
			});
			ctx.waitTicks(5);
			ctx.setScreen(ProfileScreen::new);
			ctx.waitTicks(6);
			clickTab(ctx, FRUIT_TAB);
			pages(ctx);
			ctx.setScreen(() -> null);
			ctx.waitTicks(4);

			// ---------------------------------------------------------------- le fruit : en main, inventaire
			ctx.getInput().resizeWindow(W, H);
			ctx.runOnClient(mc -> {
				mc.options.setCameraType(CameraType.FIRST_PERSON);
				mc.player.getInventory().setSelectedSlot(0);
				mc.player.setXRot(10.0F);
			});
			server.runOnServer(s -> player(s).setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.OPE_OPE_NO_MI)));
			ctx.waitTicks(20);
			shot(ctx, "ope_12_fruit_en_main");
			ctx.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
			ctx.waitTicks(10);
			shot(ctx, "ope_13_fruit_inventaire");
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
		}
	}

	// ================================================================== outils

	/** Touche appuyée, captures en temps réel aux ticks demandés (comptés depuis l'appui). */
	private static void live(ClientGameTestContext ctx, int key, String name, int[] at, int total) {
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
		}
	}

	/** Takt : X maintenu hold ticks, le regard monte jusqu'à upPitch, puis vise throwPitch et relâche. */
	private static void takt(ClientGameTestContext ctx, String name, int hold, float upPitch, float throwPitch) {
		reset();
		ctx.waitTicks(2);
		float startPitch = ctx.computeOnClient(mc -> mc.player.getXRot());
		ctx.getInput().holdKey(KEY_X);
		int[] at = {4, 11, hold - 8, hold};
		int idx = 0;
		for (int t = 1; t <= hold; t++) {
			if (t > 12) {
				float u = Math.min(1.0F, (t - 12) / (float) Math.max(1, hold - 16));
				float pitch = t >= hold - 2 ? throwPitch : startPitch + (upPitch - startPitch) * u;
				ctx.runOnClient(mc -> mc.player.setXRot(pitch));
			}
			ctx.waitTick();
			if (idx < at.length && at[idx] == t) {
				shot(ctx, String.format(Locale.ROOT, "%s_%d_tenu_t%02d", name, idx + 1, t));
				idx++;
			}
		}
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			System.out.println(String.format(Locale.ROOT, "[OpeVisualTest] %s : tenus %s, regard %.1f", name, OpeAbilities.state(p).held(), p.getXRot()));
		});
		ctx.getInput().releaseKey(KEY_X);
		int[] after = {2, 4, 7, 11};
		idx = 0;
		for (int t = 1; t <= 24; t++) {
			ctx.waitTick();
			if (idx < after.length && after[idx] == t) {
				shot(ctx, String.format(Locale.ROOT, "%s_%d_lance_t%02d", name, idx + 5, t));
				idx++;
			}
		}
		ctx.waitTicks(30);
		server.runOnServer(s -> System.out.println("[OpeVisualTest] " + name + " : recharge X lancée " + FruitAbilities.remainingCooldown(player(s), 1) + " ticks"));
		logScene(name);
	}

	/** Une touche qui doit être refusée : aucune recharge lancée. */
	private static void check(ClientGameTestContext ctx, int key, int slot, String label) {
		reset();
		ctx.waitTicks(2);
		ctx.getInput().pressKey(key);
		ctx.waitTicks(5);
		server.runOnServer(s -> {
			int cd = FruitAbilities.remainingCooldown(player(s), slot);
			System.out.println("[OpeVisualTest] " + label + " : recharge " + cd + (cd == 0 ? " -> OK (refusé)" : " -> ERREUR (lancé)"));
		});
	}

	private static void reset() {
		server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
	}

	/** La ROOM reste ouverte toute la durée du test (40 s ne suffisent pas pour toutes les scènes). */
	private static void extendRoom() {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			OpeState st = OpeAbilities.state(p);
			if (st.open()) {
				p.setAttached(OpeState.TYPE, new OpeState(true, st.x(), st.y(), st.z(), st.r0(), st.growStart(), st.growing(), st.radius(),
						p.level().getGameTime() + OpeState.DURATION, st.closed(), st.cooldownEnd(), st.held()));
			} else {
				System.out.println("[OpeVisualTest] ERREUR : ROOM fermée avant la scène");
			}
		});
	}

	private static void logRoom(String label) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			OpeState st = OpeAbilities.state(p);
			long now = p.level().getGameTime();
			System.out.println(String.format(Locale.ROOT, "[OpeVisualTest] %s : ouverte %b, rayon %.1f, croissance %b, reste %d ticks, recharge %d ticks",
					label, st.open(), st.radiusAt(now), st.growing(), Math.max(0, st.end() - now), Math.max(0, st.cooldownEnd() - now)));
		});
	}

	private static void summon(double dx, double dz) {
		server.runCommand(String.format(Locale.ROOT, "summon minecraft:husk %.2f %.2f %.2f {PersistenceRequired:1b,Silent:1b,NoAI:1b,Rotation:[180f,0f],"
				+ "Health:200f,attributes:[{id:\"minecraft:max_health\",base:200}]}", cx + dx, cy, cz + dz));
	}

	private static void clean(ClientGameTestContext ctx) {
		server.runCommand("kill @e[type=minecraft:husk]");
		ctx.waitTicks(40);
		server.runCommand("kill @e[type=minecraft:item]");
		server.runCommand("kill @e[type=minecraft:experience_orb]");
		server.runCommand("kill @e[type=minecraft:falling_block]");
		ctx.waitTicks(5);
	}

	private static void logScene(String label) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			StringBuilder b = new StringBuilder("[OpeVisualTest] " + label + " : cibles");
			for (LivingEntity e : p.level().getEntitiesOfClass(Husk.class, new AABB(cx - 30, cy - 5, cz - 30, cx + 30, cy + 30, cz + 40))) {
				b.append(String.format(Locale.ROOT, " [%.1f,%.1f,%.1f santé %.1f/200%s]", e.getX() - cx, e.getY() - cy, e.getZ() - cz, e.getHealth(),
						e.hasEffect(net.minecraft.world.effect.MobEffects.SLOWNESS) ? " étourdi" : ""));
			}
			b.append(String.format(Locale.ROOT, " ; joueur en %.1f,%.1f,%.1f santé %.1f", p.getX() - cx, p.getY() - cy, p.getZ() - cz, p.getHealth()));
			System.out.println(b);
		});
	}

	/** Vue large, de biais et en hauteur : tout le dôme d'une ROOM de rayon 20. */
	private static void wide() {
		TestCamera.lookAt(cx + 31.0, cy + 17.0, cz - 27.0, cx, cy + 3.0, cz + 2.0);
	}

	/** Caméra de côté (à droite), centrée à mid blocs devant le joueur. */
	private static void side(ClientGameTestContext ctx, double mid) {
		TestCamera.lookAt(cx + 7.0, cy + 2.4, cz + mid * 0.5, cx, cy + 1.1, cz + mid * 0.5);
		ctx.waitTicks(2);
	}

	/** Corps et tête du joueur local tournés plein sud, regard incliné de pitch degrés. */
	private static void face(ClientGameTestContext ctx, float pitch) {
		ctx.waitTicks(3);   // la téléportation de place() (regard remis à 0) doit être arrivée avant
		ctx.runOnClient(mc -> {
			mc.player.setYRot(0.0F);
			mc.player.setXRot(pitch);
			mc.player.setYHeadRot(0.0F);
			mc.player.setYBodyRot(0.0F);
			mc.player.yBodyRotO = 0.0F;
			mc.player.yHeadRotO = 0.0F;
			mc.player.yRotO = 0.0F;
			mc.player.xRotO = pitch;
		});
		ctx.waitTicks(2);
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

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	// ---- fiche du joueur (repris de ProfileCooldownTest)

	private static void pages(ClientGameTestContext ctx) {
		ctx.waitTicks(6);
		park(ctx);
		ctx.takeScreenshot("ope_14_fiche_1");
		int max = ctx.computeOnClient(mc -> ((ProfileScreen) mc.gui.screen()).maxContentScroll());
		int page = 1;
		while (page < 6 && ctx.computeOnClient(mc -> ((ProfileScreen) mc.gui.screen()).contentScroll()) < max) {
			hover(ctx, ProfileScreen::guiCenterOfContent);
			ctx.getInput().scroll(-6);
			ctx.waitTicks(4);
			park(ctx);
			ctx.waitTicks(2);
			page++;
			ctx.takeScreenshot("ope_14_fiche_" + page);
		}
	}

	private static void clickTab(ClientGameTestContext ctx, int index) {
		hover(ctx, s -> s.guiCenterOfTab(index));
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTicks(2);
	}

	private static void hover(ClientGameTestContext ctx, java.util.function.Function<ProfileScreen, double[]> where) {
		double[] p = ctx.computeOnClient(mc -> {
			double[] g = where.apply((ProfileScreen) mc.gui.screen());
			double k = mc.getWindow().getGuiScale();
			return new double[] {g[0] * k, g[1] * k};
		});
		ctx.getInput().setCursorPos(p[0], p[1]);
	}

	private static void park(ClientGameTestContext ctx) {
		int[] size = ctx.computeOnClient(mc -> new int[] {mc.getWindow().getWidth(), mc.getWindow().getHeight()});
		ctx.getInput().setCursorPos(size[0] * 0.02, size[1] * 0.5);
	}
}
