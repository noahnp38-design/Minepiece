package minepiece.noah.test;

import java.nio.file.Path;
import java.util.Locale;

import minepiece.noah.ability.moku.MokuAbilities;
import minepiece.noah.data.DevilFruit;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * Vidéo des Logia : flèches qui traversent les quatre Logia (fumée, flammes, électricité, glace), balles des Marines
 * qui les traversent, et un utilisateur de fruit qui coule au fond de l'eau (comparé à un joueur sans fruit qui reste à
 * la surface). Même tournage que MokuVideoTest : caméra fixe (TestCamera), monde figé et avancé d'un tick par image.
 * Les images vont dans MOKU_VIDEO_DIR ; chaque plan est noté dans le journal ("[LOGIA-VIDEO] plan début fin libellé")
 * pour y incruster le nom du fruit au montage (ffmpeg drawtext).
 */
public class LogiaVideoTest implements FabricClientGameTest {
	private static final int OFFSET = 320;
	private static final int DEPTH = 10;
	private static final int W = 1280, H = 720;
	private static final int SUB = 2;
	private static final Path OUT = Path.of(System.getenv().getOrDefault("MOKU_VIDEO_DIR", "moku_video"));
	/** Plans à filmer (ex. "3") ; tous par défaut. */
	private static final String ONLY = System.getenv().getOrDefault("LOGIA_VIDEO_ONLY", "1,2,3");
	private static double cx, cy, cz;
	private static TestServerContext server;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			ctx.setScreen(() -> null);
			ctx.getInput().resizeWindow(W, H);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule show_advancement_messages false");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				int x = p.getBlockX() + OFFSET, z = p.getBlockZ();
				level.getChunk(x >> 4, z >> 4);
				cx = x + 0.5;
				cy = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				cz = z + 0.5;
				p.teleportTo(level, cx, cy, cz, java.util.Set.of(), 0.0F, 0.0F, true);
			});
			ctx.waitTicks(40);
			server.runOnServer(s -> buildScene(player(s)));
			server.runCommand("gamemode survival @a");
			MokuAbilities.spectatorView = true;   // filmé depuis le client du joueur : il voit tous les effets
			ctx.waitTicks(30);
			ctx.runOnClient(mc -> {
				mc.options.fov().set(70);
				if (!mc.gui.hud.isHidden()) {
					mc.gui.hud.toggle();
				}
			});

			// 1 : une flèche traverse chaque Logia et touche le husk derrière lui
			if (ONLY.contains("1")) {
			camera(ctx, cx - 4.6, cy + 1.6, cz - 0.4, cx, cy + 1.0, cz + 1.3);
			int[] f1 = {0};
			freeze(ctx);
			String[] names = {"Moku Moku no Mi : fumée", "Mera Mera no Mi : flammes", "Goro Goro no Mi : foudre", "Hie Hie no Mi : glace"};
			DevilFruit[] fruits = {DevilFruit.MOKU_MOKU_NO_MI, DevilFruit.MERA_MERA_NO_MI, DevilFruit.GORO_GORO_NO_MI, DevilFruit.HIE_HIE_NO_MI};
			for (int i = 0; i < fruits.length; i++) {
				DevilFruit fruit = fruits[i];
				int start = f1[0];
				clearScene();
				server.runOnServer(s -> {
					ServerPlayer p = player(s);
					p.setAttached(ModAttachments.FRUIT, fruit);
					p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, 0.0F, true);
					p.setHealth(p.getMaxHealth());
				});
				summonHusk(cx, cy, cz + 3.0);
				film(ctx, "1_fleches", 8, f1);
				server.runCommand(String.format(Locale.ROOT, "summon minecraft:arrow %.2f %.2f %.2f {Motion:[0.0d,0.03d,1.6d]}", cx, cy + 1.15, cz - 5.0));
				film(ctx, "1_fleches", 26, f1);
				plan("1_fleches", start, f1[0] - 1, names[i]);
			}
			unfreeze(ctx);
			}

			// 2 : les balles des Marines traversent le Logia et touchent le husk derrière lui
			if (ONLY.contains("2")) {
			camera(ctx, cx - 7.0, cy + 2.0, cz - 3.0, cx, cy + 1.0, cz - 1.5);
			int[] f2 = {0};
			freeze(ctx);
			clearScene();
			server.runCommand(String.format(Locale.ROOT,
					"summon minepiece:marine_gunner %.2f %.2f %.2f {NoAI:1b,PersistenceRequired:1b,Rotation:[0f,0f]}", cx, cy, cz - 8.0));
			summonHusk(cx, cy, cz + 3.0);
			DevilFruit[] shooters = {DevilFruit.MOKU_MOKU_NO_MI, DevilFruit.GORO_GORO_NO_MI};
			String[] shotNames = {"Balle des Marines : Moku Moku no Mi", "Balle des Marines : Goro Goro no Mi"};
			for (int i = 0; i < shooters.length; i++) {
				DevilFruit fruit = shooters[i];
				int start = f2[0];
				server.runOnServer(s -> {
					ServerPlayer p = player(s);
					p.setAttached(ModAttachments.FRUIT, fruit);
					p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, 0.0F, true);
					p.setHealth(p.getMaxHealth());
				});
				film(ctx, "2_balles", 10, f2);
				server.runOnServer(s -> {
					try {
						gunnerShoots(s);
					} catch (ReflectiveOperationException e) {
						throw new RuntimeException(e);
					}
				});
				film(ctx, "2_balles", 30, f2);
				plan("2_balles", start, f2[0] - 1, shotNames[i]);
			}
			unfreeze(ctx);
			}

			// 3 : dans l'eau profonde, saut maintenu : sans fruit il reste à la surface, avec un fruit il coule
			if (ONLY.contains("3")) {
			int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
			clearScene();
			server.runOnServer(s -> ((ServerLevel) player(s).level()).getEntitiesOfClass(MarineGunnerEntity.class,
					new AABB(cx - 20, cy - 5, cz - 20, cx + 20, cy + 20, cz + 20)).forEach(net.minecraft.world.entity.Entity::discard));
			camera(ctx, px - 2.0, py + 5.4, pz + 8.5, px + 8.5, py + 5.0, pz + 8.5);
			// le tournage fige le monde mais pas le joueur (son air diminue pendant les captures) : respiration aquatique pour
			// ne pas se noyer à cause de la caméra ; la Malédiction du Démon reste active
			server.runCommand("effect give @a minecraft:water_breathing infinite 0 true");
			int[] f3 = {0};
			freeze(ctx);
			for (int k = 0; k < 2; k++) {
				boolean withFruit = k == 1;
				int start = f3[0];
				server.runOnServer(s -> {
					ServerPlayer p = player(s);
					if (withFruit) {
						p.setAttached(ModAttachments.FRUIT, DevilFruit.MOKU_MOKU_NO_MI);
					} else {
						p.removeAttached(ModAttachments.FRUIT);
					}
					p.setHealth(p.getMaxHealth());
					p.teleportTo((ServerLevel) p.level(), px + 8.5, py + DEPTH - 1.2, pz + 8.5, java.util.Set.of(), 90.0F, 0.0F, true);
				});
				film(ctx, "3_eau", 4, f3);
				ctx.getInput().holdKey(o -> o.keyJump);
				film(ctx, "3_eau", withFruit ? 120 : 60, f3);
				ctx.getInput().releaseKey(o -> o.keyJump);
				plan("3_eau", start, f3[0] - 1, withFruit ? "Avec un fruit : il coule (touche saut maintenue)" : "Sans fruit : il nage (touche saut maintenue)");
			}
			unfreeze(ctx);
			}
			server.runOnServer(s -> player(s).teleportTo((ServerLevel) player(s).level(), cx, cy, cz, java.util.Set.of(), 0.0F, 0.0F, true));
			ctx.waitTicks(10);
			TestCamera.active = false;
			MokuAbilities.spectatorView = false;
		}
	}

	/** Le Marine tireur tire sur le husk (le joueur Logia est entre les deux). */
	private static void gunnerShoots(MinecraftServer s) throws ReflectiveOperationException {
		ServerPlayer p = player(s);
		ServerLevel level = (ServerLevel) p.level();
		AABB area = new AABB(cx - 6, cy - 2, cz - 12, cx + 6, cy + 4, cz + 6);
		MarineGunnerEntity gunner = level.getEntitiesOfClass(MarineGunnerEntity.class, area).stream().findFirst().orElse(null);
		Husk husk = level.getEntitiesOfClass(Husk.class, area).stream().findFirst().orElse(null);
		if (gunner == null || husk == null) {
			System.out.println("[LOGIA-VIDEO] tireur ou cible introuvable");
			return;
		}
		java.lang.reflect.Method shoot = MarineGunnerEntity.class.getDeclaredMethod("shoot", ServerLevel.class, LivingEntity.class);
		shoot.setAccessible(true);
		shoot.invoke(gunner, level, husk);
	}

	/** Retire tout de suite les husks et flèches des plans précédents (sans animation de mort figée par le tournage). */
	private static void clearScene() {
		server.runOnServer(s -> {
			ServerLevel level = (ServerLevel) player(s).level();
			AABB area = new AABB(cx - 20, cy - 5, cz - 20, cx + 20, cy + 20, cz + 20);
			level.getEntitiesOfClass(Husk.class, area).forEach(net.minecraft.world.entity.Entity::discard);
			level.getEntitiesOfClass(net.minecraft.world.entity.projectile.arrow.AbstractArrow.class, area)
					.forEach(net.minecraft.world.entity.Entity::discard);
		});
	}

	private static void summonHusk(double x, double y, double z) {
		server.runCommand(String.format(Locale.ROOT, "summon minecraft:husk %.2f %.2f %.2f {NoAI:1b,PersistenceRequired:1b,Silent:1b,Rotation:[180f,0f]}", x, y, z));
	}

	private static void plan(String clip, int first, int last, String label) {
		System.out.println("[LOGIA-VIDEO] " + clip + " " + first + " " + last + " " + label);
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

	/** Un tick de jeu par pas (/tick step 1), SUB images par tick. */
	private static void film(ClientGameTestContext ctx, String name, int ticks, int[] frame) {
		Path dir = OUT.resolve(name);
		for (int t = 0; t < ticks; t++) {
			server.runCommand("tick step 1");
			ctx.waitTicks(3);
			for (int k = 0; k < SUB; k++) {
				ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "f%05d", frame[0]++))
						.withDeltaTicks(k / (float) SUB).withSize(W, H).withDestinationDir(dir).disableCounterPrefix());
			}
		}
	}

	private static void camera(ClientGameTestContext ctx, double x, double y, double z, double tx, double ty, double tz) {
		TestCamera.lookAt(x, y, z, tx, ty, tz);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.waitTicks(2);
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	/** Sol plat ; bassin de DEPTH blocs (7 x 7) construit au-dessus du sol, parois invisibles (on voit dans l'eau). */
	private static void buildScene(ServerPlayer p) {
		ServerLevel level = (ServerLevel) p.level();
		int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -12; dx <= 16; dx++) {
			for (int dz = -14; dz <= 16; dz++) {
				for (int dy = -1; dy <= DEPTH + 6; dy++) {
					boolean pool = dx >= 5 && dx <= 11 && dz >= 5 && dz <= 11;
					boolean wall = dx >= 4 && dx <= 12 && dz >= 4 && dz <= 12 && !pool;
					BlockState st;
					if (dy == -1) st = Blocks.GRASS_BLOCK.defaultBlockState();
					else if (dy < DEPTH && pool) st = Blocks.WATER.defaultBlockState();
					else if (dy < DEPTH && wall) st = Blocks.BARRIER.defaultBlockState();   // paroi invisible : on voit l'eau directement
					else st = Blocks.AIR.defaultBlockState();
					level.setBlock(m.set(px + dx, py + dy, pz + dz), st, 2);
				}
			}
		}
	}
}
