package minepiece.noah.test;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import minepiece.noah.ability.bara.BaraState;
import minepiece.noah.boss.buggy.BuggyBallEntity;
import minepiece.noah.boss.buggy.BuggyEntity;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Baggy le Clown : apparence (seul, et à côté de Don Krieg et d'Alvida pour comparer le style), chaque technique figée à
 * un instant clé (poing fusée, Bara Bara Festival, corps qui se sépare sous une lame), puis un vrai combat contre l'IA
 * (le joueur se place à 9, 16 puis 2 blocs : poing fusée, boulet Baggy, Festival) et la vérification du passif (une épée
 * ne lui fait presque rien, un bâton le touche normalement).
 *   captures : build/run/clientGameTest/screenshots, préfixe bg_ ; vérifications : lignes "[BUGGY] ...".
 */
public class BuggyVisualTest implements FabricClientGameTest {
	private static final int OFFSET = 300;
	private static double cx, cy, cz;
	private static TestServerContext server;
	private static int failures;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		ctx.runOnClient(mc -> {
			mc.options.languageCode = "fr_fr";
			mc.getLanguageManager().setSelected("fr_fr");
			mc.reloadResourcePacks();
		});
		ctx.waitTicks(40);
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			ctx.setScreen(() -> null);
			ctx.getInput().resizeWindow(1600, 900);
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
			ctx.waitTicks(20);
			ctx.runOnClient(mc -> {
				mc.options.fov().set(60);
				if (mc.gui.hud.isHidden()) mc.gui.hud.toggle();
			});
			TestCamera.hideHud = true;

			appearance(ctx);
			techniques(ctx);
			passive(ctx);
			ctx.runOnClient(mc -> mc.gui.toastManager().clear());   // (notification de recette après l'épée)
			fight(ctx);

			TestCamera.active = false;
			TestCamera.hideHud = false;
			System.out.println("[BUGGY] " + (failures == 0 ? "toutes les vérifications sont bonnes" : failures + " ÉCHEC(S)"));
		}
	}

	// ------------------------------------------------------------------ apparence

	private static void appearance(ClientGameTestContext ctx) {
		// le joueur se cache derrière la caméra ; Baggy (sans IA) face à la caméra, Krieg et Alvida de chaque côté
		hidePlayer(ctx);
		summon("minepiece:buggy", cx, cz + 4, 180, "bg_main");
		summon("minepiece:krieg", cx - 2.6, cz + 4.4, 180, "bg_cmp");
		summon("minepiece:alvida", cx + 2.6, cz + 4.4, 180, "bg_cmp");
		ctx.waitTicks(40);
		TestCamera.lookAt(cx, cy + 1.6, cz - 3.5, cx, cy + 1.3, cz + 4);
		ctx.waitTicks(5);
		ctx.takeScreenshot("bg_groupe");
		remove("bg_cmp");
		ctx.waitTicks(5);
		double[][] views = {{0, 2.9, 1.75, 1.55}, {-1.9, 2.3, 1.7, 1.5}, {2.5, 1.2, 1.4, 1.3}, {0, -2.9, 1.8, 1.4}, {0, 1.35, 1.95, 1.75}};
		String[] names = {"face", "trois_quarts", "profil", "dos", "visage"};
		for (int i = 0; i < views.length; i++) {
			double[] v = views[i];
			TestCamera.lookAt(cx + v[0], cy + v[2], cz + 4 - v[1], cx, cy + v[3], cz + 4);
			ctx.waitTicks(3);
			ctx.takeScreenshot("bg_" + names[i]);
		}
	}

	// ------------------------------------------------------------------ techniques figées

	private static void techniques(ClientGameTestContext ctx) {
		TestCamera.freezeWithWorld = true;
		server.runCommand("tick freeze");
		ctx.waitTicks(3);
		// poing fusée vers le côté (+x), vu de face
		pose(ctx, BaraState.ROCKET, 12, -90.0F, 0.0F, 5.5F);
		TestCamera.lookAt(cx + 2.5, cy + 1.7, cz - 2.2, cx + 2.2, cy + 1.3, cz + 4);
		ctx.waitTicks(3);
		ctx.takeScreenshot("bg_poing_fusee");
		// Bara Bara Festival : tête et bras qui tournent autour de lui
		pose(ctx, BaraState.FESTIVAL, 28, 180.0F, 0.0F, 2.2F);
		TestCamera.lookAt(cx + 1.2, cy + 2.4, cz - 1.6, cx, cy + 1.2, cz + 4);
		ctx.waitTicks(3);
		ctx.takeScreenshot("bg_festival");
		pose(ctx, BaraState.FESTIVAL, 41, 180.0F, 0.0F, 2.2F);
		ctx.waitTicks(3);
		ctx.takeScreenshot("bg_festival2");
		// une lame passe : le corps se sépare
		pose(ctx, BaraState.SPLIT, 5, 0.0F, 0.0F, 0.0F);
		TestCamera.lookAt(cx, cy + 1.7, cz + 1.2, cx, cy + 1.3, cz + 4);
		ctx.waitTicks(3);
		ctx.takeScreenshot("bg_coupe");
		server.runOnServer(s -> main(s).removeAttached(ModAttachments.BARA));
		server.runCommand("tick unfreeze");
		TestCamera.freezeWithWorld = false;
		ctx.waitTicks(5);
	}

	/** Baggy (sans IA) prend la pose d'une technique, t ticks après son début. */
	private static void pose(ClientGameTestContext ctx, int action, int t, float yaw, float pitch, float dist) {
		server.runOnServer(s -> {
			BuggyEntity b = main(s);
			long now = b.level().getGameTime();
			b.setAttached(ModAttachments.BARA, new BaraState(action, now - t, yaw, pitch, dist, 0, 0, 0));
		});
		ctx.waitTicks(2);
	}

	// ------------------------------------------------------------------ passif : lames presque sans effet

	private static void passive(ClientGameTestContext ctx) {
		float[] drop = new float[2];
		String[] what = {"épée en diamant", "bâton"};
		ItemStack[] weapons = {new ItemStack(Items.DIAMOND_SWORD), new ItemStack(Items.STICK)};
		for (int i = 0; i < 2; i++) {
			final int k = i;
			server.runOnServer(s -> {
				BuggyEntity b = main(s);
				ServerPlayer p = player(s);
				b.removeAttached(ModAttachments.BARA);
				b.setHealth(b.getMaxHealth());
				b.setInvulnerableTime(0);
				p.setItemInHand(InteractionHand.MAIN_HAND, weapons[k]);
				float before = b.getHealth();
				b.hurtServer((ServerLevel) b.level(), p.damageSources().playerAttack(p), 10.0F);
				drop[k] = before - b.getHealth();
			});
			ctx.waitTicks(25);
		}
		AtomicReference<Boolean> split = new AtomicReference<>(false);
		server.runOnServer(s -> {
			BuggyEntity b = main(s);
			ServerPlayer p = player(s);
			b.removeAttached(ModAttachments.BARA);
			b.setInvulnerableTime(0);
			p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
			b.hurtServer((ServerLevel) b.level(), p.damageSources().playerAttack(p), 6.0F);
			BaraState st = b.bara();
			split.set(st != null && st.action() == BaraState.SPLIT);
		});
		for (int i = 0; i < 2; i++) System.out.printf(Locale.ROOT, "[BUGGY] coup de 10 avec %s : %.2f points de vie perdus%n", what[i], drop[i]);
		check("une épée le touche à peine (moins d'un quart d'un coup de bâton)", drop[0] > 0 && drop[0] < drop[1] * 0.25F);
		check("un coup d'épée sépare son corps (BaraState.SPLIT)", split.get());
		server.runOnServer(s -> player(s).setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY));
		ctx.waitTicks(15);
	}

	// ------------------------------------------------------------------ combat contre l'IA

	private static void fight(ClientGameTestContext ctx) {
		remove("bg_main");
		ctx.waitTicks(5);
		server.runCommand(String.format(Locale.ROOT, "summon minepiece:buggy %.2f %.2f %.2f {PersistenceRequired:1b,Rotation:[180f,0f],Tags:[\"bg_ai\"]}",
				cx, cy, cz + 2));
		server.runCommand("gamemode survival @a");
		server.runCommand("effect give @a minecraft:resistance infinite 4 true");
		server.runCommand("effect give @a minecraft:regeneration infinite 4 true");
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		Set<String> seen = new HashSet<>();
		Set<String> shot = new HashSet<>();
		double[] phases = {9.0, 16.0, 2.0};
		String[] phaseNames = {"à 9 blocs", "à 16 blocs", "au contact"};
		for (int ph = 0; ph < phases.length; ph++) {
			double dist = phases[ph];
			for (int t = 0; t < 200; t++) {
				if (t % 10 == 0) {
					// le joueur reste à la distance voulue, face à Baggy (il ne s'enfuit pas)
					server.runOnServer(s -> {
						BuggyEntity b = ai(s);
						ServerPlayer p = player(s);
						if (b == null) return;
						p.teleportTo((ServerLevel) p.level(), b.getX(), cy, b.getZ() - dist, java.util.Set.of(), 0.0F, 5.0F, true);
						p.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
					});
				}
				ctx.waitTick();
				AtomicReference<String> now = new AtomicReference<>();
				AtomicReference<double[]> where = new AtomicReference<>();
				server.runOnServer(s -> {
					BuggyEntity b = ai(s);
					if (b == null) return;
					BaraState st = b.bara();
					long age = st == null ? -1 : b.level().getGameTime() - st.start();
					String n = null;
					if (st != null && st.action() == BaraState.ROCKET && age == BaraState.ROCKET_REACH - 2) n = "poing_fusee";
					if (st != null && st.action() == BaraState.FESTIVAL && age == 30) n = "festival";
					var balls = ((ServerLevel) b.level()).getEntitiesOfClass(BuggyBallEntity.class, b.getBoundingBox().inflate(40));
					if (!balls.isEmpty() && balls.get(0).tickCount == 8) n = "boulet";
					now.set(n);
					where.set(new double[] {b.getX(), b.getZ(), player(s).getX(), player(s).getZ()});
				});
				String n = now.get();
				if (n != null) {
					seen.add(n);
					if (shot.add(n)) {
						double[] w = where.get();
						double mx = (w[0] + w[2]) / 2, mz = (w[1] + w[3]) / 2, span = Math.hypot(w[0] - w[2], w[1] - w[3]);
						TestCamera.lookAt(mx + 2.2 + span * 0.42, cy + 1.9 + span * 0.1, mz - 0.8, mx, cy + 1.1, mz);
						ctx.waitTicks(1);
						ctx.takeScreenshot("bg_combat_" + n);
						TestCamera.active = false;
					}
				}
			}
			System.out.println("[BUGGY] phase " + phaseNames[ph] + " : techniques vues jusqu'ici " + seen);
		}
		check("poing fusée utilisé à distance moyenne", seen.contains("poing_fusee"));
		check("boulet Baggy lancé de loin", seen.contains("boulet"));
		check("Bara Bara Festival au contact", seen.contains("festival"));
		remove("bg_ai");
		server.runCommand("gamemode creative @a");
	}

	// ------------------------------------------------------------------ outils

	/** Retire les personnages portant ce tag, sans animation de mort ni fumée. */
	private static void remove(String tag) {
		server.runOnServer(s -> {
			ServerLevel level = (ServerLevel) player(s).level();
			for (net.minecraft.world.entity.Entity e : level.getEntities((net.minecraft.world.entity.Entity) null,
					player(s).getBoundingBox().inflate(64), e -> e.entityTags().contains(tag))) {
				e.discard();
			}
		});
	}

	/** Personnage sans IA, immobile, tourné vers yaw. */
	private static void summon(String type, double x, double z, float yaw, String tag) {
		server.runCommand(String.format(Locale.ROOT, "summon %s %.2f %.2f %.2f {NoAI:1b,PersistenceRequired:1b,Silent:1b,Rotation:[%sf,0f],Tags:[\"%s\"]}",
				type, x, cy, z, yaw, tag));
	}

	private static void hidePlayer(ClientGameTestContext ctx) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz - 9, java.util.Set.of(), 0.0F, 0.0F, true);
		});
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
	}

	private static BuggyEntity main(MinecraftServer s) {
		return byTag(s, "bg_main");
	}

	private static BuggyEntity ai(MinecraftServer s) {
		return byTag(s, "bg_ai");
	}

	private static BuggyEntity byTag(MinecraftServer s, String tag) {
		ServerLevel level = (ServerLevel) player(s).level();
		for (BuggyEntity b : level.getEntitiesOfClass(BuggyEntity.class, player(s).getBoundingBox().inflate(64))) {
			if (b.entityTags().contains(tag)) return b;
		}
		return null;
	}

	private static void check(String what, boolean ok) {
		if (!ok) failures++;
		System.out.println("[BUGGY] " + what + " : " + (ok ? "OK" : "ÉCHEC"));
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void buildScene(ServerPlayer p) {
		ServerLevel level = (ServerLevel) p.level();
		int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -20; dx <= 20; dx++) {
			for (int dz = -24; dz <= 24; dz++) {
				for (int dy = -2; dy <= 12; dy++) {
					m.set(px + dx, py + dy, pz + dz);
					level.setBlock(m, dy < -1 ? Blocks.STONE.defaultBlockState() : dy == -1 ? Blocks.GRASS_BLOCK.defaultBlockState()
							: Blocks.AIR.defaultBlockState(), 2);
				}
			}
		}
	}
}
