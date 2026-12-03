package minepiece.noah.test;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.gomu.GomuAbilities;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.client.CameraType;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * Gomu Gomu no Mi en jeu, bras élastiques : le joueur MANGE le fruit, puis chaque technique est filmée avec les vraies
 * touches (W = Z en AZERTY, X maintenue, C, V), monde figé et avancé d'un tick par image (/tick step 1), deux images par
 * tick (40 images/s) :
 *  - Pistol : de côté, 3e personne arrière, 3e personne avant, 1re personne ; puis deux faux joueurs (skins Steve et
 *    Alex, bras larges et fins) qui frappent en même temps que le joueur : leurs bras sont ceux d'AUTRES joueurs, reçus du
 *    serveur comme en multijoueur ;
 *  - Gatling (de côté, de face, 1re personne), Bazooka (de côté, 3e personne arrière, 1re personne), Rocket (de côté,
 *    3e personne arrière, 1re personne) ;
 *  - Haki de l'Armement sur le Pistol, HUD des recharges.
 * Images rangées par technique dans GOMU_VIDEO_DIR (par défaut gomu_video, dans build/run/clientGameTest) ; captures
 * fixes dans build/run/clientGameTest/screenshots (préfixe gomu_). Vie des cibles dans le log ([GomuTest]).
 *   ./gradlew runClientGameTest   (entrypoint minepiece.noah.test.GomuVisualTest dans src/gametest/resources/fabric.mod.json)
 */
public class GomuVisualTest implements FabricClientGameTest {
	private static final int OFFSET = 4200, W = 1600, H = 900, VW = 960, VH = 540;
	/** Images par tick. */
	private static final int SUB = 2;
	private static final Path OUT = Path.of(System.getenv().getOrDefault("GOMU_VIDEO_DIR", "gomu_video"));
	private static final Map<String, Integer> FRAMES = new HashMap<>();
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
			server.runCommand("gamerule show_advancement_messages false");
			server.runCommand("gamemode survival @a");
			server.runCommand("clear @a");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				int x = p.getBlockX() + OFFSET, z = p.getBlockZ();
				for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) level.getChunk((x >> 4) + dx, (z >> 4) + dz);
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				for (int dx = -24; dx <= 24; dx++)
					for (int dz = -16; dz <= 36; dz++) {
						for (int dy = 0; dy < 26; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), 2);
						for (int dy = -3; dy < 0; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
					}
				// un mur au fond : le Pistol s'y écrase quand il rate, le Rocket s'y accroche
				for (int dx = -24; dx <= 24; dx++) for (int dy = 0; dy < 10; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + 30),
						Blocks.STONE_BRICKS.defaultBlockState(), 2);
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				p.removeAttached(ModAttachments.FRUIT);
				p.setAttached(ModAttachments.LEVEL, new minepiece.noah.data.PlayerLevel(20, 0));
			});
			place();
			ctx.waitTicks(20);
			ctx.runOnClient(mc -> mc.options.fov().set(70));
			ctx.getInput().resizeWindow(W, H);

			// ---- 1. manger le fruit (vrai clic droit maintenu, interface visible)
			server.runCommand("give @a minepiece:gomu_gomu_no_mi");
			server.runCommand("effect give @a hunger 2 255 true");
			ctx.waitTicks(10);
			ctx.runOnClient(c -> c.player.getInventory().setSelectedSlot(0));
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.waitTicks(10);
			ctx.takeScreenshot(TestScreenshotOptions.of("gomu_00_fruit_en_main"));
			ctx.getInput().holdMouse(InputConstants.MOUSE_BUTTON_RIGHT);
			ctx.waitTicks(30);
			ctx.takeScreenshot(TestScreenshotOptions.of("gomu_01_mange"));
			ctx.waitTicks(45);
			ctx.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_RIGHT);
			ctx.waitTicks(10);
			server.runOnServer(s -> System.out.println("[GomuTest] fruit apres repas = " + player(s).getAttached(ModAttachments.FRUIT)));
			server.runCommand("effect give @a saturation 5 20 true");
			ctx.waitTicks(10);
			ctx.takeScreenshot(TestScreenshotOptions.of("gomu_02_hud"));
			server.runCommand("effect give @a resistance infinite 4 true");
			TestCamera.hideHud = true;

			// ---- 2. Pistol : de côté, 3e personne arrière et avant, 1re personne
			pistol(ctx);
			// ---- 3. Pistol de deux autres joueurs (skins Steve et Alex) en même temps que le joueur
			otherPlayers(ctx);
			// ---- 4. Gatling, Bazooka, Rocket
			gatling(ctx);
			bazooka(ctx);
			rocket(ctx);
			// ---- 5. Haki de l'Armement : bras noircis
			haki(ctx);

			// ---- 6. HUD après les techniques (recharges) ; B ne change rien tant que les Gears ne sont pas faits
			TestCamera.active = false;
			TestCamera.hideHud = false;
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			place();
			server.runCommand("clear @a");
			ctx.waitTicks(6);
			server.runOnServer(s -> GomuAbilities.cast(player(s), (ServerLevel) player(s).level(), 0));
			ctx.waitTicks(4);
			ctx.takeScreenshot(TestScreenshotOptions.of("gomu_50_hud_recharges"));
			ctx.waitTicks(30);
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(10);
			server.runOnServer(s -> System.out.println("[GomuTest] gear apres B = " + GomuAbilities.gear(player(s)) + " (attendu 1 : Gear Second ; Gears 3 et 4 pas encore actifs)"));
			ctx.takeScreenshot(TestScreenshotOptions.of("gomu_51_b_gears_bientot"));
			for (Map.Entry<String, Integer> e : FRAMES.entrySet()) {
				System.out.println("[GomuTest] video " + e.getKey() + " : " + e.getValue() + " images");
			}
		}
	}

	// ================================================================== techniques

	/** W Pistol : de côté, 3e personne arrière, 3e personne avant, 1re personne. */
	private static void pistol(ClientGameTestContext ctx) {
		String v = "1_pistol";
		targets(10.0);
		side(ctx, cx + 6.5, cy + 2.2, cz + 3.5, cx, cy + 1.3, cz + 5.0);
		shoot(ctx, v, InputConstants.KEY_Z, 26, 0);
		report("pistol_cote");
		targets(10.0);
		vanilla(ctx, CameraType.THIRD_PERSON_BACK);
		shoot(ctx, v, InputConstants.KEY_Z, 26, 0);
		report("pistol_3e_arriere");
		targets(10.0);
		vanilla(ctx, CameraType.THIRD_PERSON_FRONT);
		shoot(ctx, v, InputConstants.KEY_Z, 26, 0);
		report("pistol_3e_avant");
		targets(10.0);
		vanilla(ctx, CameraType.FIRST_PERSON);
		shoot(ctx, v, InputConstants.KEY_Z, 26, 0);
		report("pistol_1re_personne");
	}

	/**
	 * Deux autres joueurs (faux joueurs du serveur, envoyés au client comme de vrais joueurs) aux skins par défaut Steve
	 * (bras larges) et Alex (bras fins) lancent un Pistol en même temps que le joueur. Leurs bras sont dessinés à partir des
	 * seuls paquets du serveur, comme ceux d'un autre joueur en multijoueur.
	 */
	private static void otherPlayers(ClientGameTestContext ctx) {
		UUID[] ids = ctx.computeOnClient(mc -> skins());
		System.out.println("[GomuTest] skins : Steve = " + ids[0] + ", Alex = " + ids[1]);
		FakePlayer[] fakes = new FakePlayer[2];
		server.runOnServer(s -> {
			ServerPlayer real = player(s);
			ServerLevel level = (ServerLevel) real.level();
			fakes[0] = fake(level, real, ids[0], "Steve", cx - 3.0);
			fakes[1] = fake(level, real, ids[1], "Alex", cx + 3.0);
		});
		ctx.waitTicks(20);
		String v = "2_pistol_steve_alex_2e_joueur";
		for (int view = 0; view < 2; view++) {
			summon(cx - 3.0, cz + 9.0, cx, cz + 9.0, cx + 3.0, cz + 9.0);
			if (view == 0) {
				side(ctx, cx + 7.5, cy + 2.4, cz + 7.0, cx, cy + 1.2, cz + 2.5);
			} else {
				side(ctx, cx - 6.0, cy + 3.0, cz - 5.0, cx, cy + 1.0, cz + 4.0);
			}
			server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
			place();
			ctx.waitTicks(4);
			freeze(ctx);
			film(ctx, v, 2);
			ctx.getInput().pressKey(InputConstants.KEY_Z);
			server.runOnServer(s -> {
				for (FakePlayer f : fakes) {
					boolean ok = GomuAbilities.cast(f, (ServerLevel) f.level(), 0);
					System.out.println("[GomuTest] Pistol de " + f.getName().getString() + " : " + ok);
				}
			});
			ctx.waitTicks(3);
			film(ctx, v, 26);
			unfreeze(ctx);
			report("pistol_3_joueurs_vue_" + view);
		}
		server.runOnServer(s -> {
			ServerPlayer real = player(s);
			for (FakePlayer f : fakes) {
				((ServerLevel) f.level()).removePlayerImmediately(f, Entity.RemovalReason.DISCARDED);
				real.connection.send(new ClientboundPlayerInfoRemovePacket(List.of(f.getUUID())));
			}
		});
		ctx.waitTicks(5);
	}

	/** X Gatling : touche maintenue ; de côté, de face, 1re personne. */
	private static void gatling(ClientGameTestContext ctx) {
		String v = "3_gatling";
		targets(6.0, 6.0, 6.0);
		side(ctx, cx + 7.0, cy + 2.4, cz + 1.5, cx, cy + 1.2, cz + 3.5);
		shoot(ctx, v, InputConstants.KEY_X, 58, 56);
		report("gatling_cote");
		targets(6.0, 6.0, 6.0);
		side(ctx, cx + 6.0, cy + 2.2, cz + 7.5, cx, cy + 1.3, cz + 1.0);
		shoot(ctx, v, InputConstants.KEY_X, 30, 24);
		report("gatling_face");
		targets(6.0, 6.0, 6.0);
		vanilla(ctx, CameraType.FIRST_PERSON);
		shoot(ctx, v, InputConstants.KEY_X, 40, 34);
		report("gatling_1re_personne");
	}

	/** C Bazooka : de côté, 3e personne arrière, 1re personne. */
	private static void bazooka(ClientGameTestContext ctx) {
		String v = "4_bazooka";
		targets(6.0, 6.0, 6.0);
		side(ctx, cx + 8.0, cy + 2.6, cz + 1.0, cx, cy + 1.2, cz + 3.0);
		shoot(ctx, v, InputConstants.KEY_C, 34, 0);
		report("bazooka_cote");
		targets(6.0, 6.0, 6.0);
		vanilla(ctx, CameraType.THIRD_PERSON_BACK);
		shoot(ctx, v, InputConstants.KEY_C, 34, 0);
		report("bazooka_3e_arriere");
		targets(6.0, 6.0, 6.0);
		vanilla(ctx, CameraType.FIRST_PERSON);
		shoot(ctx, v, InputConstants.KEY_C, 34, 0);
		report("bazooka_1re_personne");
	}

	/** V Rocket : les mains s'accrochent au mur au loin, le corps y est catapulté ; de côté, 3e personne arrière, 1re personne. */
	private static void rocket(ClientGameTestContext ctx) {
		String v = "5_rocket";
		targets(14.0);
		side(ctx, cx + 12.5, cy + 3.5, cz + 15.0, cx, cy + 1.5, cz + 15.0);
		shoot(ctx, v, InputConstants.KEY_V, 36, 0);
		report("rocket_cote");
		targets();
		vanilla(ctx, CameraType.THIRD_PERSON_BACK);
		shoot(ctx, v, InputConstants.KEY_V, 36, 0);
		report("rocket_3e_arriere");
		vanilla(ctx, CameraType.FIRST_PERSON);
		shoot(ctx, v, InputConstants.KEY_V, 36, 0);
		report("rocket_1re_personne");
	}

	/** Haki de l'Armement (vraie touche J) puis un Pistol de côté : bras noircis jusqu'au poing. */
	private static void haki(ClientGameTestContext ctx) {
		server.runOnServer(s -> {
			minepiece.noah.haki.HakiData.setMastery(player(s), minepiece.noah.haki.HakiData.ARM, 3);
			FruitAbilities.resetCooldowns(player(s));
		});
		refillHaki();
		place();
		TestCamera.active = false;
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		ctx.waitTicks(5);
		ctx.getInput().pressKey(InputConstants.KEY_J);
		ctx.waitTicks(45);
		server.runOnServer(s -> System.out.println("[GomuTest] Haki de l'Armement apres J = "
				+ minepiece.noah.haki.HakiData.has(player(s), minepiece.noah.haki.HakiData.F_ARM)));
		refillHaki();
		targets(10.0);
		side(ctx, cx + 6.5, cy + 2.2, cz + 3.5, cx, cy + 1.3, cz + 5.0);
		shoot(ctx, "6_haki_pistol", InputConstants.KEY_Z, 26, 0);
		report("haki_pistol");
		TestCamera.active = false;
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		ctx.getInput().pressKey(InputConstants.KEY_J);
		ctx.waitTicks(10);
	}

	// ================================================================== tournage

	/**
	 * Une prise : recharges remises à zéro, joueur à sa place, monde figé, 2 ticks au repos, la touche (pressée, ou
	 * maintenue holdTicks ticks), puis ticks ticks filmés.
	 */
	private static void shoot(ClientGameTestContext ctx, String video, int key, int ticks, int holdTicks) {
		server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
		place();
		ctx.waitTicks(6);
		freeze(ctx);
		film(ctx, video, 2);
		if (holdTicks > 0) {
			ctx.getInput().holdKey(key);
			ctx.waitTicks(3);
			film(ctx, video, holdTicks);
			ctx.getInput().releaseKey(key);
			ctx.waitTicks(3);
			film(ctx, video, Math.max(0, ticks - holdTicks));
		} else {
			ctx.getInput().pressKey(key);
			ctx.waitTicks(3);
			film(ctx, video, ticks);
		}
		unfreeze(ctx);
		ctx.waitTicks(10);
	}

	private static void freeze(ClientGameTestContext ctx) {
		TestCamera.freezeWithWorld = true;
		server.runCommand("tick freeze");
		ctx.waitTicks(3);
	}

	private static void unfreeze(ClientGameTestContext ctx) {
		server.runCommand("tick unfreeze");
		TestCamera.freezeWithWorld = false;
		ctx.waitTicks(3);
	}

	/** Un tick de jeu (serveur puis client), puis SUB images à des instants intermédiaires. */
	private static void film(ClientGameTestContext ctx, String video, int ticks) {
		Path dir = OUT.resolve(video);
		for (int t = 0; t < ticks; t++) {
			server.runCommand("tick step 1");
			ctx.waitTicks(3);
			for (int k = 0; k < SUB; k++) {
				int n = FRAMES.merge(video, 1, Integer::sum) - 1;
				ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "f%05d", n)).withDeltaTicks(k / (float) SUB).withSize(VW, VH)
						.withDestinationDir(dir).disableCounterPrefix());
			}
		}
	}

	/** Caméra fixe (le joueur est dessiné). */
	private static void side(ClientGameTestContext ctx, double ex, double ey, double ez, double tx, double ty, double tz) {
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		TestCamera.lookAt(ex, ey, ez, tx, ty, tz);
		ctx.waitTicks(2);
	}

	/** Caméra du jeu (1re personne, 3e personne arrière ou avant). */
	private static void vanilla(ClientGameTestContext ctx, CameraType type) {
		TestCamera.active = false;
		ctx.runOnClient(mc -> mc.options.setCameraType(type));
		ctx.waitTicks(2);
	}

	// ================================================================== autres joueurs

	/** Identifiants dont le skin par défaut est Steve (bras larges) et Alex (bras fins). */
	private static UUID[] skins() {
		UUID steve = null, alex = null;
		for (int i = 0; i < 20000 && (steve == null || alex == null); i++) {
			UUID u = UUID.nameUUIDFromBytes(("minepiece-gomu-test-" + i).getBytes());
			PlayerSkin skin = DefaultPlayerSkin.get(u);
			String path = skin.body().texturePath().getPath();
			if (steve == null && path.endsWith("/steve.png") && skin.model() == PlayerModelType.WIDE) {
				steve = u;
			}
			if (alex == null && path.endsWith("/alex.png") && skin.model() == PlayerModelType.SLIM) {
				alex = u;
			}
		}
		return new UUID[] {steve, alex};
	}

	/** Un faux joueur (Gomu Gomu no Mi) placé en (x, cy, cz), tourné vers le sud, montré au client comme un vrai joueur. */
	private static FakePlayer fake(ServerLevel level, ServerPlayer real, UUID id, String name, double x) {
		FakePlayer f = FakePlayer.get(level, new GameProfile(id, name));
		f.setAttached(ModAttachments.FRUIT, DevilFruit.GOMU_GOMU_NO_MI);
		f.setAttached(ModAttachments.LEVEL, new minepiece.noah.data.PlayerLevel(20, 0));
		f.setPos(x, cy, cz);
		f.setYRot(0.0F);
		f.setXRot(0.0F);
		f.setYHeadRot(0.0F);
		f.yHeadRotO = 0.0F;
		f.yRotO = 0.0F;
		f.xRotO = 0.0F;
		f.yBodyRot = 0.0F;
		f.setHealth(f.getMaxHealth());
		// fiche du joueur (nom, skin) d'abord, puis l'entité dans le monde : le client crée alors un joueur distant
		real.connection.send(ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(f)));
		level.addNewPlayer(f);
		return f;
	}

	// ================================================================== outils

	/** Réserve de Haki pleine (comme BukiVisualTest) : l'Armement ne s'éteint pas pendant les prises de vue. */
	private static void refillHaki() {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.setAttached(ModAttachments.HAKI_ENERGY, 100.0F);
			try {
				var energy = minepiece.noah.haki.HakiManager.class.getDeclaredField("ENERGY");
				energy.setAccessible(true);
				((java.util.Map<?, ?>) energy.get(null)).remove(p.getUUID());
			} catch (ReflectiveOperationException e) {
				System.out.println("[GomuTest] reserve de Haki non remise a zero : " + e);
			}
		});
	}

	/** Cibles immobiles à ces distances devant le joueur (trois à la même distance : côte à côte). */
	private static void targets(double... dists) {
		double[] xz = new double[dists.length * 2];
		for (int i = 0; i < dists.length; i++) {
			double side = dists.length == 3 && dists[0] == dists[1] ? (i - 1) * 2.0 : 0;
			xz[2 * i] = cx + side;
			xz[2 * i + 1] = cz + dists[i];
		}
		summon(xz);
	}

	/** Cibles immobiles aux points (x, z) donnés ; les anciennes sont retirées sans animation de mort. */
	private static void summon(double... xz) {
		server.runOnServer(s -> {
			ServerLevel level = (ServerLevel) player(s).level();
			for (var e : level.getEntitiesOfClass(Entity.class, new AABB(cx - 40, cy - 10, cz - 40, cx + 40, cy + 30, cz + 50),
					e -> (e instanceof LivingEntity && !(e instanceof net.minecraft.world.entity.player.Player))
							|| e instanceof net.minecraft.world.entity.item.ItemEntity)) {
				e.discard();
			}
		});
		for (int i = 0; i + 1 < xz.length; i += 2) {
			server.runCommand(String.format(Locale.ROOT,
					"summon minecraft:vindicator %.2f %.2f %.2f {NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[180f,0f],"
							+ "attributes:[{id:\"minecraft:max_health\",base:500}],Health:500f}", xz[i], cy, xz[i + 1]));
		}
		server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
	}

	private static void report(String name) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			StringBuilder sb = new StringBuilder("[GomuTest] " + name + " : vie des cibles =");
			for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, new AABB(cx - 30, cy - 5, cz - 30, cx + 30, cy + 20, cz + 40),
					e -> !(e instanceof net.minecraft.world.entity.player.Player))) {
				sb.append(String.format(Locale.ROOT, " %.1f (x%+.1f z+%.1f)", e.getHealth(), e.getX() - cx, e.getZ() - cz));
			}
			sb.append(String.format(Locale.ROOT, " | joueur %.1f / %.1f en z+%.1f, gear %d, action %d", p.getHealth(), p.getMaxHealth(),
					p.getZ() - cz, GomuAbilities.gear(p), GomuAbilities.action(p)));
			System.out.println(sb);
		});
	}

	/** Le joueur au point de départ, tourné vers le sud (les cibles). */
	private static void place() {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, 0.0F, true);
			p.setYHeadRot(0.0F);
			p.setDeltaMovement(0, 0, 0);
		});
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
