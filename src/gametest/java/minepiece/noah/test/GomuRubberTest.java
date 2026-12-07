package minepiece.noah.test;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.boss.buggy.BuggyBallEntity;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.entity.MarineGunnerEntity;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Gomu Gomu no Mi : corps en caoutchouc (GomuRubber). Un Marine tireur fait feu sur le joueur (tir déclenché à un instant
 * connu), puis un boulet Baggy lui est lancé : la balle et le boulet doivent rebondir, le corps se déformer, et le joueur
 * ne perdre aucun PV. Filmé image par image de côté et de près (face au joueur). Images dans GOMU_RUBBER_DIR (par défaut
 * gomu_rubber, dans build/run/clientGameTest) ; PV dans le log ([GomuRubber]).
 */
public class GomuRubberTest implements FabricClientGameTest {
	private static final int OFFSET = 5800, W = 1600, H = 900, VW = 960, VH = 540, SUB = 2;
	private static final Path OUT = Path.of(System.getenv().getOrDefault("GOMU_RUBBER_DIR", "gomu_rubber"));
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
				for (int dx = -16; dx <= 16; dx++)
					for (int dz = -12; dz <= 24; dz++) {
						for (int dy = 0; dy < 20; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), 2);
						for (int dy = -3; dy < 0; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
					}
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				p.removeAttached(ModAttachments.FRUIT);
				p.setAttached(ModAttachments.LEVEL, new minepiece.noah.data.PlayerLevel(20, 0));
			});
			place();
			ctx.waitTicks(20);
			ctx.runOnClient(mc -> {
				mc.options.fov().set(70);
				mc.options.fovEffectScale().set(0.0);
			});
			ctx.getInput().resizeWindow(W, H);

			// le joueur mange le fruit (clic droit maintenu)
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
			ctx.runOnClient(c -> c.player.getInventory().setSelectedSlot(4));
			TestCamera.hideHud = true;

			// 0) rafale de 3 Marines tireurs (2 balles chacun, au même tick), filmée de dos comme Luffy criblé de balles
			for (double gx : new double[] {-1.4, 0.0, 1.4}) {
				server.runCommand(String.format(Locale.ROOT, "summon minepiece:marine_gunner %.2f %.2f %.2f {NoAI:1b,PersistenceRequired:1b,Rotation:[180f,0f]}",
						cx + gx, cy, cz + 6.0 + Math.abs(gx) * -0.3));
			}
			ctx.waitTicks(10);
			side(ctx, cx - 0.5, cy + 0.35, cz - 2.3, cx, cy + 1.45, cz + 0.4);
			shot(ctx, "0_rafale_dos_contreplongee", 2);
			side(ctx, cx - 2.0, cy + 1.6, cz - 2.2, cx, cy + 1.15, cz);
			shot(ctx, "0_rafale_dos_trois_quarts", 2);
			side(ctx, cx + 2.6, cy + 1.3, cz - 0.2, cx, cy + 1.0, cz + 0.2);
			shot(ctx, "0_rafale_profil", 2);
			report("rafale");
			clearMobs();

			// 1) balles d'un Marine tireur (6 blocs devant le joueur)
			server.runCommand(String.format(Locale.ROOT, "summon minepiece:marine_gunner %.2f %.2f %.2f {NoAI:1b,PersistenceRequired:1b,Rotation:[180f,0f]}",
					cx, cy, cz + 6.0));
			ctx.waitTicks(10);
			for (int i = 0; i < 3; i++) {
				side(ctx, cx + 5.5, cy + 1.7, cz + 3.0, cx, cy + 1.1, cz + 3.0);
				shot(ctx, "1_balle_cote_" + i, 1);
			}
			for (int i = 0; i < 2; i++) {
				side(ctx, cx + 2.6, cy + 1.3, cz - 0.2, cx, cy + 1.0, cz + 0.2);
				shot(ctx, "2_balle_profil_" + i, 1);
			}
			report("balles");
			clearMobs();

			// 2) boulets Baggy lancés par un pirate (9 blocs devant le joueur)
			server.runCommand(String.format(Locale.ROOT, "summon minecraft:vindicator %.2f %.2f %.2f {NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[180f,0f],"
					+ "attributes:[{id:\"minecraft:max_health\",base:500}],Health:500f}", cx, cy, cz + 9.0));
			ctx.waitTicks(10);
			side(ctx, cx + 7.5, cy + 2.2, cz + 4.5, cx, cy + 1.2, cz + 4.5);
			ball(ctx, "3_boulet_cote");
			report("boulet cote");
			side(ctx, cx + 3.2, cy + 1.5, cz - 0.4, cx, cy + 1.0, cz + 0.6);
			ball(ctx, "4_boulet_profil");
			report("boulet profil");
			clearMobs();

			TestCamera.active = false;
			TestCamera.hideHud = false;
			for (Map.Entry<String, Integer> e : FRAMES.entrySet()) {
				System.out.println("[GomuRubber] video " + e.getKey() + " : " + e.getValue() + " images");
			}
		}
	}

	/** Le Marine tire (au tick connu), puis on filme la balle qui rebondit et le corps qui se déforme. */
	private static void shot(ClientGameTestContext ctx, String video, int volley) {
		place();
		server.runCommand("effect clear @a");
		server.runCommand("effect give @a saturation 1000 20 true");
		ctx.waitTicks(6);
		freeze(ctx);
		film(ctx, video, 2);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			for (MarineGunnerEntity g : p.level().getEntitiesOfClass(MarineGunnerEntity.class, new AABB(cx - 20, cy - 5, cz - 20, cx + 20, cy + 10, cz + 30))) {
				try {
					Method m = MarineGunnerEntity.class.getDeclaredMethod("shoot", ServerLevel.class, LivingEntity.class);
					m.setAccessible(true);
					for (int k = 0; k < volley; k++) m.invoke(g, (ServerLevel) p.level(), p);
				} catch (ReflectiveOperationException ex) {
					throw new RuntimeException(ex);
				}
			}
		});
		film(ctx, video, 16);
		unfreeze(ctx);
		ctx.waitTicks(10);
	}

	/** Un boulet Baggy part du pirate vers le joueur ; il doit rebondir et repartir vers le pirate. */
	private static void ball(ClientGameTestContext ctx, String video) {
		place();
		ctx.waitTicks(6);
		freeze(ctx);
		film(ctx, video, 2);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			ServerLevel level = (ServerLevel) p.level();
			LivingEntity thrower = level.getEntitiesOfClass(LivingEntity.class, new AABB(cx - 20, cy - 5, cz - 20, cx + 20, cy + 10, cz + 30),
					e -> !(e instanceof net.minecraft.world.entity.player.Player)).stream().findFirst().orElse(null);
			BuggyBallEntity b = thrower == null ? new BuggyBallEntity(minepiece.noah.entity.ModEntities.BUGGY_BALL, level) : new BuggyBallEntity(level, thrower);
			Vec3 from = new Vec3(cx, cy + 1.5, cz + 8.2);
			b.setPos(from);
			Vec3 to = p.position().add(0, 1.1, 0);
			Vec3 d = to.subtract(from);
			b.shoot(d.x, d.y + d.horizontalDistance() * 0.05, d.z, 1.1F, 0.0F);
			level.addFreshEntity(b);
		});
		film(ctx, video, 34);
		unfreeze(ctx);
		ctx.waitTicks(20);
	}

	private static void report(String name) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			StringBuilder sb = new StringBuilder(String.format(Locale.ROOT, "[GomuRubber] %s : joueur %.1f / %.1f PV", name, p.getHealth(), p.getMaxHealth()));
			for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, new AABB(cx - 20, cy - 5, cz - 20, cx + 20, cy + 10, cz + 30),
					e -> !(e instanceof net.minecraft.world.entity.player.Player))) {
				sb.append(String.format(Locale.ROOT, " | %s : %.1f / %.1f PV", e.getType().getDescription().getString(), e.getHealth(), e.getMaxHealth()));
			}
			System.out.println(sb);
		});
	}

	private static void clearMobs() {
		server.runOnServer(s -> {
			ServerLevel level = (ServerLevel) player(s).level();
			for (Entity e : level.getEntitiesOfClass(Entity.class, new AABB(cx - 30, cy - 10, cz - 30, cx + 30, cy + 30, cz + 40),
					e -> !(e instanceof net.minecraft.world.entity.player.Player))) {
				e.discard();
			}
		});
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

	/** Le joueur au point de départ, tourné vers le sud (le tireur), regard droit devant. */
	private static void place() {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, 0.0F, true);
			p.setYHeadRot(0.0F);
			p.setYBodyRot(0.0F);
			p.setDeltaMovement(0, 0, 0);
		});
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
