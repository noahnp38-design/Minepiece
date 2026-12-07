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
import net.minecraft.world.phys.Vec3;

/**
 * Attaques du Gear Second (Gomu Gomu no Mi) en jeu, avec les vraies touches : Jet Pistol (W), Jet Rafale (X maintenue),
 * Jet Bazooka (C), Red Hawk (V). Chaque attaque est filmée image par image (monde figé, /tick step 1, deux images par
 * tick) : de côté contre des cibles (3e personne), à la 1re personne, contre un mur (une cible cachée derrière ne doit
 * rien prendre). Puis un AUTRE joueur (faux joueur du serveur, peau Alex) lance Jet Pistol et Red Hawk sous les yeux du
 * joueur (rendu distant, comme en multijoueur), et une attaque coupée en plein vol.
 * Images dans GEAR2_ATK_DIR (par défaut gear2_attacks, dans build/run/clientGameTest) ; vérifications dans le log
 * ([Gear2Atk] : dégâts reçus, recul, feu, cible derrière le mur, recharges, technique coupée).
 */
public class GomuGear2AttacksTest implements FabricClientGameTest {
	private static final int OFFSET = 4800, W = 1600, H = 900, VW = 960, VH = 540, SUB = 2;
	private static final Path OUT = Path.of(System.getenv().getOrDefault("GEAR2_ATK_DIR", "gear2_attacks"));
	private static final Map<String, Integer> FRAMES = new HashMap<>();
	private static final String[] NAMES = {"jet_pistol", "jet_rafale", "jet_bazooka", "red_hawk"};
	private static final int[] KEYS = {InputConstants.KEY_Z, InputConstants.KEY_X, InputConstants.KEY_C, InputConstants.KEY_V};
	/** Ticks filmés après l'appui, et durée d'appui (X maintenue). */
	private static final int[] TICKS = {24, 54, 28, 34};
	private static final int[] HOLD = {0, 40, 0, 0};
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
				for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 3; dz++) level.getChunk((x >> 4) + dx, (z >> 4) + dz);
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				for (int dx = -24; dx <= 24; dx++)
					for (int dz = -16; dz <= 40; dz++) {
						for (int dy = 0; dy < 26; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), 2);
						for (int dy = -3; dy < 0; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
					}
				// mur de pierre (épais de 2) à z + 30 : les poings s'y arrêtent
				for (int dx = -24; dx <= 24; dx++)
					for (int dy = 0; dy < 10; dy++)
						for (int dz = 30; dz <= 31; dz++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.STONE_BRICKS.defaultBlockState(), 2);
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				p.removeAttached(ModAttachments.FRUIT);
				p.setAttached(ModAttachments.LEVEL, new minepiece.noah.data.PlayerLevel(20, 0));
			});
			place(0);
			ctx.waitTicks(20);
			ctx.runOnClient(mc -> {
				mc.options.fov().set(70);
				mc.options.fovEffectScale().set(0.0);
			});
			ctx.getInput().resizeWindow(W, H);

			// le joueur mange le fruit (clic droit maintenu), puis passe en Gear Second (touche B)
			server.runCommand("give @a minepiece:gomu_gomu_no_mi");
			server.runCommand("effect give @a hunger 2 255 true");
			ctx.waitTicks(10);
			ctx.runOnClient(c -> c.player.getInventory().setSelectedSlot(0));
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.waitTicks(10);
			ctx.getInput().holdMouse(InputConstants.MOUSE_BUTTON_RIGHT);
			ctx.waitTicks(75);
			ctx.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_RIGHT);
			ctx.waitTicks(10);
			server.runCommand("effect give @a saturation 1000 20 true");
			// prises longues et passages répétés : pas de limite de durée ni de recharge du Gear Second pendant ce test
			minepiece.noah.ability.gomu.GomuConfig.get().gear2DurationSeconds = 3600;
			minepiece.noah.ability.gomu.GomuConfig.get().gear2CooldownSeconds = 0;
			server.runCommand("effect give @a resistance infinite 4 true");
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(60);
			server.runOnServer(s -> System.out.println("[Gear2Atk] fruit = " + player(s).getAttached(ModAttachments.FRUIT) + ", gear = "
					+ GomuAbilities.gear(player(s)) + ", noms = " + GomuAbilities.name(player(s), 0) + " / " + GomuAbilities.name(player(s), 1)
					+ " / " + GomuAbilities.name(player(s), 2) + " / " + GomuAbilities.name(player(s), 3)));

			for (int slot = 0; slot < 4; slot++) {
				String n = (slot + 1) + "_" + NAMES[slot];
				// ---- 3e personne, de côté, contre des cibles
				TestCamera.hideHud = true;
				targets(slot);
				side(ctx, cx + 7.0, cy + 2.2, cz + 4.0, cx, cy + 1.2, cz + 5.0);
				shoot(ctx, n + "_cote", slot, 0);
				report(NAMES[slot] + " (cote)", slot);
				// ---- 1re personne (HUD visible : recharges)
				TestCamera.hideHud = false;
				targets(slot);
				vanilla(ctx, CameraType.FIRST_PERSON);
				shoot(ctx, n + "_1re_personne", slot, 0);
				report(NAMES[slot] + " (1re personne)", slot);
				TestCamera.hideHud = true;
			}
			// ---- Jet Rafale vue de dos (3e personne du jeu)
			targets(1);
			vanilla(ctx, CameraType.THIRD_PERSON_BACK);
			shoot(ctx, "5_jet_rafale_dos", 1, 0);
			report("jet_rafale (dos)", 1);

			// ---- contre un mur : le joueur à 8 blocs du mur, une cible cachée derrière (rien ne doit la toucher)
			for (int slot = 0; slot < 4; slot++) {
				wallTarget();
				side(ctx, cx + 6.0, cy + 2.4, cz + 19.0, cx, cy + 1.4, cz + 26.0);
				shoot(ctx, "6_mur_" + NAMES[slot], slot, 22);
				report("mur " + NAMES[slot], slot);
			}

			// ---- un AUTRE joueur lance Jet Pistol puis Red Hawk sous les yeux du joueur
			otherPlayer(ctx);

			// ---- technique coupée en plein vol (comme à la mort ou au changement de dimension) : tout s'arrête net
			targets(3);
			side(ctx, cx + 7.0, cy + 2.2, cz + 4.0, cx, cy + 1.2, cz + 5.0);
			server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
			place(0);
			ctx.waitTicks(6);
			freeze(ctx);
			film(ctx, "8_coupee", 2);
			ctx.getInput().pressKey(InputConstants.KEY_V);
			ctx.waitTicks(3);
			film(ctx, "8_coupee", 5);
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				int before = GomuAbilities.action(p);
				GomuAbilities.forget(p);
				System.out.println("[Gear2Atk] coupee : action avant " + before + ", apres " + GomuAbilities.action(p) + ", gear " + GomuAbilities.gear(p));
			});
			film(ctx, "8_coupee", 14);
			unfreeze(ctx);
			report("coupee", 3);
			// changement de dimension en pleine technique : le serveur l'arrête aussi
			server.runCommand("gamerule spawn_mobs false");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				GomuAbilities.setGear((ServerLevel) p.level(), p, GomuAbilities.SECOND);
			});
			ctx.waitTicks(50);
			server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
			ctx.getInput().pressKey(InputConstants.KEY_X);
			ctx.waitTicks(4);
			server.runOnServer(s -> System.out.println("[Gear2Atk] avant changement de dimension : action " + GomuAbilities.action(player(s))));
			server.runCommand("execute in minecraft:the_end run tp @a 100 60 0");
			ctx.waitTicks(30);
			server.runOnServer(s -> System.out.println("[Gear2Atk] apres changement de dimension : action " + GomuAbilities.action(player(s))
					+ ", gear " + GomuAbilities.gear(player(s))));
			TestCamera.active = false;
			TestCamera.hideHud = false;
			for (Map.Entry<String, Integer> e : FRAMES.entrySet()) {
				System.out.println("[Gear2Atk] video " + e.getKey() + " : " + e.getValue() + " images");
			}
		}
	}

	/** Une prise : recharges remises à zéro, joueur à sa place (tourné de yaw), monde figé, la touche, puis la suite filmée. */
	private static void shoot(ClientGameTestContext ctx, String video, int slot, int ticksOverride) {
		server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
		ctx.waitTicks(6);
		freeze(ctx);
		film(ctx, video, 2);
		int ticks = ticksOverride > 0 ? ticksOverride : TICKS[slot];
		if (HOLD[slot] > 0) {
			ctx.getInput().holdKey(KEYS[slot]);
			ctx.waitTicks(3);
			int hold = Math.min(HOLD[slot], ticks);
			film(ctx, video, hold);
			ctx.getInput().releaseKey(KEYS[slot]);
			ctx.waitTicks(3);
			film(ctx, video, Math.max(0, ticks - hold));
		} else {
			ctx.getInput().pressKey(KEYS[slot]);
			ctx.waitTicks(3);
			film(ctx, video, ticks);
		}
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			System.out.println("[Gear2Atk] " + video + " : recharge " + FruitAbilities.remainingCooldown(p, slot) + " ticks");
		});
		unfreeze(ctx);
		ctx.waitTicks(12);
	}

	// ================================================================== autre joueur

	private static void otherPlayer(ClientGameTestContext ctx) {
		UUID alex = ctx.computeOnClient(mc -> alexId());
		FakePlayer[] fake = new FakePlayer[1];
		place(0);
		server.runOnServer(s -> {
			ServerPlayer real = player(s);
			ServerLevel level = (ServerLevel) real.level();
			FakePlayer f = FakePlayer.get(level, new GameProfile(alex, "Alex"));
			f.setAttached(ModAttachments.FRUIT, minepiece.noah.data.DevilFruit.GOMU_GOMU_NO_MI);
			f.setPos(cx + 4.0, cy, cz);
			look(f, 0.0F);
			real.connection.send(ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(f)));
			level.addNewPlayer(f);
			GomuAbilities.setGear(level, f, GomuAbilities.SECOND);
			fake[0] = f;
		});
		ctx.waitTicks(55);   // le passage en Gear Second de l'autre joueur se termine
		String[] names = {"7_autre_joueur_jet_pistol", "7_autre_joueur_red_hawk"};
		int[] slots = {0, 3};
		for (int i = 0; i < 2; i++) {
			int slot = slots[i];
			server.runCommand("kill @e[type=minecraft:vindicator]");
			server.runCommand(String.format(Locale.ROOT, "summon minecraft:vindicator %.2f %.2f %.2f {NoAI:1b,Silent:1b,PersistenceRequired:1b,"
					+ "Rotation:[180f,0f],attributes:[{id:\"minecraft:max_health\",base:500}],Health:500f}", cx + 4.0, cy, cz + 9.0));
			side(ctx, cx - 3.0, cy + 2.0, cz + 2.5, cx + 4.0, cy + 1.2, cz + 5.0);
			ctx.waitTicks(6);
			freeze(ctx);
			film(ctx, names[i], 2);
			server.runOnServer(s -> {
				FakePlayer f = fake[0];
				look(f, 0.0F);
				FruitAbilities.resetCooldowns(f);
				boolean ok = GomuAbilities.cast(f, (ServerLevel) f.level(), slot);
				System.out.println("[Gear2Atk] autre joueur, " + GomuAbilities.name(f, slot) + " : lancee " + ok + ", gear " + GomuAbilities.gear(f));
			});
			film(ctx, names[i], slot == 3 ? 34 : 24);
			unfreeze(ctx);
			report("autre joueur " + GomuAbilities.NAMES[1][slot], slot);
		}
		server.runOnServer(s -> {
			ServerPlayer real = player(s);
			GomuAbilities.forget(fake[0]);
			((ServerLevel) fake[0].level()).removePlayerImmediately(fake[0], Entity.RemovalReason.DISCARDED);
			real.connection.send(new ClientboundPlayerInfoRemovePacket(List.of(fake[0].getUUID())));
		});
		ctx.waitTicks(5);
	}

	private static void look(ServerPlayer f, float yaw) {
		f.setYRot(yaw);
		f.setXRot(0.0F);
		f.setYHeadRot(yaw);
		f.yHeadRotO = yaw;
		f.yRotO = yaw;
		f.yBodyRot = yaw;
		f.yBodyRotO = yaw;
	}

	/** Identifiant dont la peau par défaut est Alex (bras fins). */
	private static UUID alexId() {
		for (int i = 0; i < 20000; i++) {
			UUID u = UUID.nameUUIDFromBytes(("minepiece-gear2-atk-" + i).getBytes());
			PlayerSkin skin = DefaultPlayerSkin.get(u);
			if (skin.body().texturePath().getPath().endsWith("/alex.png") && skin.model() == PlayerModelType.SLIM) {
				return u;
			}
		}
		return UUID.randomUUID();
	}

	// ================================================================== cibles

	/** Cibles immobiles devant le joueur pour la technique slot (la rafale : trois cibles dans le cône) ; le joueur à sa place. */
	private static void targets(int slot) {
		clearTargets();
		double[][] at = switch (slot) {
			case 0 -> new double[][] {{0, 11}};
			case 1 -> new double[][] {{0, 5}, {1.3, 6.5}, {-1.4, 6}};
			case 2 -> new double[][] {{0, 7}, {1.6, 7.8}};
			default -> new double[][] {{0, 9}, {1.4, 10}};
		};
		for (double[] a : at) {
			summon(cx + a[0], cz + a[1]);
		}
		place(0);
	}

	/** Le joueur à 8 blocs du mur (face au mur), une cible cachée juste derrière. */
	private static void wallTarget() {
		clearTargets();
		summon(cx, cz + 33.0);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz + 21.5, java.util.Set.of(), 0.0F, 0.0F, true);
			p.setYHeadRot(0.0F);
			p.setDeltaMovement(0, 0, 0);
		});
	}

	private static void summon(double x, double z) {
		server.runCommand(String.format(Locale.ROOT,
				"summon minecraft:vindicator %.2f %.2f %.2f {NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[180f,0f],"
						+ "attributes:[{id:\"minecraft:max_health\",base:500}],Health:500f}", x, cy, z));
	}

	private static void clearTargets() {
		server.runOnServer(s -> {
			ServerLevel level = (ServerLevel) player(s).level();
			for (var e : level.getEntitiesOfClass(Entity.class, new AABB(cx - 40, cy - 10, cz - 40, cx + 40, cy + 30, cz + 50),
					e -> e instanceof LivingEntity && !(e instanceof net.minecraft.world.entity.player.Player))) {
				e.discard();
			}
		});
	}

	/** Vie perdue, déplacement (recul) et feu de chaque cible. */
	private static void report(String name, int slot) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			StringBuilder sb = new StringBuilder("[Gear2Atk] " + name + " :");
			for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, new AABB(cx - 30, cy - 5, cz - 30, cx + 30, cy + 20, cz + 45),
					e -> !(e instanceof net.minecraft.world.entity.player.Player))) {
				Vec3 pos = e.position();
				sb.append(String.format(Locale.ROOT, " [cible z+%.1f : -%.1f PV, en feu %s]", pos.z - cz, 500.0F - e.getHealth(),
						e.getRemainingFireTicks() > 0 || e.isOnFire()));
			}
			sb.append(" | action ").append(GomuAbilities.action(p)).append(", gear ").append(GomuAbilities.gear(p));
			System.out.println(sb);
		});
	}

	// ================================================================== tournage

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

	/** Caméra du jeu (1re personne, 3e personne arrière). */
	private static void vanilla(ClientGameTestContext ctx, CameraType type) {
		TestCamera.active = false;
		ctx.runOnClient(mc -> {
			mc.options.setCameraType(type);
			mc.particleEngine.clearParticles();   // la vapeur du plan précédent (vue de 3e personne) resterait collée à la caméra
		});
		ctx.waitTicks(2);
	}

	/** Le joueur au point de départ, tourné vers le sud (les cibles), regard droit devant (léger tir vers le bas si pitch). */
	private static void place(float pitch) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, pitch, true);
			p.setYHeadRot(0.0F);
			p.setDeltaMovement(0, 0, 0);
		});
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
