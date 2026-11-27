package minepiece.noah.test;

import java.nio.file.Path;
import java.util.Locale;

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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Effet Logia quand on prend un coup, pour les quatre Logia : un coup de poing au torse, une flèche à la tête, une flèche
 * aux jambes. La partie touchée se change en l'élément du fruit puis se reforme. Filmé de côté (3e personne : ce que
 * voient les autres joueurs) puis à la 1re personne (ce que voit le joueur touché : mains qui se dissolvent...).
 * Le joueur filmé est le joueur touché, comme en jeu (spectatorView désactivé). Images : LOGIA_HIT_DIR/<plan>/f%05d.png.
 * Vérifie aussi que chaque coup a bien déclenché l'effet (attachement MOKU_LOGIA) : "[LOGIA-HIT] ... OK / ÉCHEC".
 */
public class LogiaHitVideoTest implements FabricClientGameTest {
	private static final int OFFSET = 300;
	private static final int W = 1280, H = 720;
	private static final int SUB = 2;
	private static final Path OUT = Path.of(System.getenv().getOrDefault("LOGIA_HIT_DIR", "logia_hit"));
	private static final DevilFruit[] FRUITS = {DevilFruit.MOKU_MOKU_NO_MI, DevilFruit.MERA_MERA_NO_MI, DevilFruit.GORO_GORO_NO_MI,
			DevilFruit.HIE_HIE_NO_MI};
	private static double cx, cy, cz;
	private static TestServerContext server;
	private static int failures;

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
			server.runCommand("effect give @a minecraft:resistance infinite 4 true");
			minepiece.noah.ability.moku.MokuAbilities.spectatorView = false;   // le joueur filmé est le joueur touché
			ctx.waitTicks(30);
			ctx.runOnClient(mc -> {
				mc.options.fov().set(70);
				if (mc.gui.hud.isHidden()) {
					mc.gui.hud.toggle();   // interface « visible » (sinon pas de mains à la 1re personne)...
				}
			});
			TestCamera.hideHud = true;   // ... mais barre d'objets, viseur et messages masqués

			for (DevilFruit fruit : FRUITS) {
				String name = fruit.name().toLowerCase(Locale.ROOT).replace("_no_mi", "");
				// 3e personne : vu de côté, comme les autres joueurs le voient
				setFruit(ctx, fruit);
				TestCamera.lookAt(cx - 3.6, cy + 1.5, cz + 1.0, cx, cy + 1.0, cz + 0.3);
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
				ctx.waitTicks(5);
				hits(ctx, name + "_cote");
				// 1re personne : ce que voit le joueur touché
				setFruit(ctx, fruit);
				TestCamera.active = false;
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
				ctx.waitTicks(5);
				hits(ctx, name + "_1re_personne");
			}
			TestCamera.hideHud = false;
			System.out.println("[LOGIA-HIT] " + (failures == 0 ? "tous les coups ont déclenché l'effet Logia" : failures + " ÉCHEC(S)"));
		}
	}

	/** Le joueur reçoit le fruit, est replacé au centre (regard vers +z), le husk d'en face est remis. */
	private static void setFruit(ClientGameTestContext ctx, DevilFruit fruit) {
		server.runCommand("kill @e[type=minecraft:husk]");
		server.runCommand("kill @e[type=minecraft:arrow]");
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.setAttached(ModAttachments.FRUIT, fruit);
			p.removeAttached(ModAttachments.MOKU_LOGIA);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, 8.0F, true);
			p.setHealth(p.getMaxHealth());
		});
		server.runCommand(String.format(Locale.ROOT, "summon minecraft:husk %.2f %.2f %.2f {NoAI:1b,PersistenceRequired:1b,Silent:1b,Rotation:[180f,0f]}",
				cx, cy, cz + 1.6));
		ctx.waitTicks(20);
	}

	/** Coup de poing du husk au torse, flèche à la tête, flèche aux jambes (tirées de dos, elles traversent). */
	private static void hits(ClientGameTestContext ctx, String name) {
		int[] frame = {0};
		TestCamera.freezeWithWorld = true;
		server.runCommand("tick freeze");
		ctx.waitTicks(3);
		film(ctx, name, 6, frame);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			for (var h : p.level().getEntitiesOfClass(net.minecraft.world.entity.monster.zombie.Husk.class, p.getBoundingBox().inflate(4))) {
				p.hurtServer((ServerLevel) p.level(), p.level().damageSources().mobAttack(h), 4.0F);
			}
		});
		check(name + " coup au torse", minepiece.noah.ability.moku.MokuLogia.TORSO);
		film(ctx, name, 22, frame);
		server.runCommand(String.format(Locale.ROOT, "summon minecraft:arrow %.2f %.2f %.2f {Motion:[0.0d,0.04d,1.6d]}", cx + 0.05, cy + 1.62, cz - 5.0));
		film(ctx, name, 22, frame);
		check(name + " flèche à la tête", minepiece.noah.ability.moku.MokuLogia.HEAD);
		server.runCommand(String.format(Locale.ROOT, "summon minecraft:arrow %.2f %.2f %.2f {Motion:[0.0d,0.06d,1.6d]}", cx - 0.05, cy + 0.45, cz - 5.0));
		film(ctx, name, 22, frame);
		check(name + " flèche aux jambes", minepiece.noah.ability.moku.MokuLogia.LEGS);
		server.runCommand("tick unfreeze");
		TestCamera.freezeWithWorld = false;
		ctx.waitTicks(3);
		System.out.println("[LOGIA-HIT] " + name + " : " + frame[0] + " images");
	}

	/** La dernière partie touchée (attachement synchronisé) doit être celle attendue, et le joueur n'a rien perdu. */
	private static void check(String what, int part) {
		boolean ok = server.computeOnServer(s -> {
			ServerPlayer p = player(s);
			return minepiece.noah.ability.moku.MokuLogia.part(p) == part && p.getHealth() >= p.getMaxHealth();
		});
		if (!ok) {
			failures++;
		}
		System.out.println("[LOGIA-HIT] " + what + " : " + (ok ? "OK" : "ÉCHEC"));
	}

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

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	/** Sol plat en herbe autour du point de tournage. */
	private static void buildScene(ServerPlayer p) {
		ServerLevel level = (ServerLevel) p.level();
		int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -16; dx <= 16; dx++) {
			for (int dz = -16; dz <= 16; dz++) {
				for (int dy = -2; dy <= 12; dy++) {
					m.set(px + dx, py + dy, pz + dz);
					level.setBlock(m, dy < -1 ? Blocks.STONE.defaultBlockState() : dy == -1 ? Blocks.GRASS_BLOCK.defaultBlockState()
							: Blocks.AIR.defaultBlockState(), 2);
				}
			}
		}
	}
}
