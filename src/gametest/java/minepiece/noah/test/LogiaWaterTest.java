package minepiece.noah.test;

import minepiece.noah.ability.DemonCurse;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import java.util.Locale;

/**
 * Logia et eau, vérifiés dans le journal (lignes "[LOGIA-TEST]") :
 *  - un utilisateur de fruit dans l'eau profonde coule, même en restant appuyé sur saut (sans fruit, il reste à la surface) ;
 *  - une flèche traverse un joueur Logia sans le blesser et touche la cible derrière lui.
 *   ./gradlew runClientGameTest     (mettre minepiece.noah.test.LogiaWaterTest dans src/gametest/resources/fabric.mod.json)
 */
public class LogiaWaterTest implements FabricClientGameTest {
	private static final int OFFSET = 300;
	private static final int DEPTH = 10;
	private static double cx, cy, cz;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			ctx.setScreen(() -> null);
			server.runCommand("time set noon");
			server.runCommand("gamerule spawn_mobs false");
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
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			ctx.waitTicks(20);

			// ---- eau : sans fruit, appuyé sur saut, il reste à la surface ; avec un fruit, il coule
			double plain = swim(ctx, server, null);
			double fruit = swim(ctx, server, DevilFruit.MOKU_MOKU_NO_MI);
			log(String.format(Locale.ROOT, "eau profonde, saut maintenu 80 ticks : sans fruit %.1f blocs sous la surface, avec fruit %.1f%s",
					plain, fruit, plain < 1.5 && fruit > DEPTH - 3.0 ? " OK" : " ECHEC"));

			// ---- flèche : elle traverse le joueur Logia et touche le husk derrière lui
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.setAttached(ModAttachments.FRUIT, DevilFruit.MOKU_MOKU_NO_MI);
				p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, 0.0F, true);
				p.setHealth(p.getMaxHealth());
			});
			server.runCommand(String.format(Locale.ROOT, "summon minecraft:husk %.2f %.2f %.2f {NoAI:1b,PersistenceRequired:1b,Silent:1b}", cx, cy, cz + 3.0));
			ctx.waitTicks(20);
			server.runCommand(String.format(Locale.ROOT, "summon minecraft:arrow %.2f %.2f %.2f {Motion:[0.0d,0.03d,1.6d],damage:4.0d}", cx, cy + 1.1, cz - 4.0));
			ctx.waitTicks(4);
			ctx.takeScreenshot("logia_fleche_traverse");
			ctx.waitTicks(30);
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				Husk h = p.level().getEntitiesOfClass(Husk.class, new AABB(cx - 3, cy - 2, cz, cx + 3, cy + 4, cz + 6)).stream().findFirst().orElse(null);
				java.util.List<Long> logia = p.getAttached(ModAttachments.LOGIA_BODY);   // ouverture de fumée (LogiaBody)
				log(String.format(Locale.ROOT, "flèche : vie du joueur Logia %.1f/%.1f, effet Logia %s, vie du husk derrière %s%s",
						p.getHealth(), p.getMaxHealth(), logia != null ? "oui" : "non",
						h == null ? "?" : String.format(Locale.ROOT, "%.1f/%.1f", h.getHealth(), h.getMaxHealth()),
						p.getHealth() >= p.getMaxHealth() && logia != null && h != null && h.getHealth() < h.getMaxHealth() ? " OK" : " ECHEC"));
			});
		}
	}

	/** Met le joueur à la surface du bassin, saut maintenu 80 ticks ; renvoie la profondeur atteinte (blocs sous la surface). */
	private static double swim(ClientGameTestContext ctx, TestServerContext server, DevilFruit fruit) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			if (fruit == null) {
				p.removeAttached(ModAttachments.FRUIT);
			} else {
				p.setAttached(ModAttachments.FRUIT, fruit);
			}
			p.teleportTo((ServerLevel) p.level(), cx + 8, cy + DEPTH - 1.2, cz + 8, java.util.Set.of(), 0.0F, 0.0F, true);
		});
		ctx.waitTicks(5);
		ctx.getInput().holdKey(o -> o.keyJump);
		ctx.waitTicks(15);
		boolean[] pull = new boolean[1];
		server.runOnServer(s -> pull[0] = player(s).getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.GRAVITY).getValue() > 0.1);
		ctx.waitTicks(65);
		ctx.takeScreenshot("eau_" + (fruit == null ? "sans_fruit" : "avec_fruit"));
		double[] depth = new double[1];
		boolean[] cursed = new boolean[1];
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			depth[0] = (cy + DEPTH - 1.0) - p.getY();
			cursed[0] = DemonCurse.isSuppressed(p);
		});
		ctx.getInput().releaseKey(o -> o.keyJump);
		ctx.waitTicks(40);
		boolean[] cursedLater = new boolean[1];
		server.runOnServer(s -> cursedLater[0] = DemonCurse.isSuppressed(player(s)));
		log(String.format(Locale.ROOT, "%s : attiré vers le fond dès la surface %s, profondeur %.1f, malédiction %s (2 s plus tard : %s)",
				fruit == null ? "sans fruit" : "avec fruit", pull[0] ? "oui" : "non", depth[0], cursed[0] ? "oui" : "non",
				cursedLater[0] ? "oui" : "non"));
		server.runOnServer(s -> player(s).teleportTo((ServerLevel) player(s).level(), cx, cy, cz, java.util.Set.of(), 0.0F, 0.0F, true));
		ctx.waitTicks(20);
		return depth[0];
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void log(String msg) {
		System.out.println("[LOGIA-TEST] " + msg);
	}

	/**
	 * Sol plat ; à côté, un bassin de DEPTH blocs de profondeur (7 x 7) construit AU-DESSUS du sol (parois de verre) : le
	 * monde de test est plat et son sol est tout en bas, on ne peut pas creuser.
	 */
	private static void buildScene(ServerPlayer p) {
		ServerLevel level = (ServerLevel) p.level();
		int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -6; dx <= 14; dx++) {
			for (int dz = -8; dz <= 14; dz++) {
				for (int dy = -1; dy <= DEPTH + 6; dy++) {
					boolean pool = dx >= 5 && dx <= 11 && dz >= 5 && dz <= 11;
					boolean wall = dx >= 4 && dx <= 12 && dz >= 4 && dz <= 12 && !pool;
					BlockState st;
					if (dy == -1) st = Blocks.STONE.defaultBlockState();
					else if (dy < DEPTH && pool) st = Blocks.WATER.defaultBlockState();
					else if (dy < DEPTH && wall) st = Blocks.GLASS.defaultBlockState();
					else st = Blocks.AIR.defaultBlockState();
					level.setBlock(m.set(px + dx, py + dy, pz + dz), st, 2);
				}
			}
		}
	}
}
