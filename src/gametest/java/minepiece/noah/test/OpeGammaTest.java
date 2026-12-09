package minepiece.noah.test;

import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.ope.OpeAbilities;
import minepiece.noah.client.cinematic.CinematicCamera;
import minepiece.noah.client.ope.OpeGamma;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * Ope Ope no Mi, Gamma Knife (V) : la cinématique faite dans Blender, vue par la vraie caméra du jeu.
 *  - husk solide (60 PV) : la lame se forme, Law bondit et la plante dans la poitrine, anneau vert et flash, éclairs
 *    verts et fumée blanche, veines vertes, convulsions ; 14 + 4 x 3 = 26 dégâts ; IA rendue à la fin ;
 *    puis la lance reste plantée : 3 décharges de 3 (35 en tout) et elle se dissout ;
 *  - husk normal (20 PV) : il ne meurt que quand Law lâche la lance (1 PV pendant le coup) ;
 *  - vache : les modèles non humains marchent aussi (veines, secousses, éclairs).
 *   ./gradlew runClientGameTest   (entrypoint minepiece.noah.test.OpeGammaTest)   captures : préfixe ope_gamma_
 */
public class OpeGammaTest implements FabricClientGameTest {
	private static double cx, cy, cz;
	private static TestServerContext server;
	private static int failures;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			server = sp.getServer();
			ctx.waitTicks(40);
			ctx.setScreen(() -> null);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamemode creative @a");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				int x = p.getBlockX() + 3400, z = p.getBlockZ();
				for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) level.getChunk((x >> 4) + dx, (z >> 4) + dz);
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				for (int dx = -24; dx <= 24; dx++)
					for (int dz = -24; dz <= 24; dz++) {
						for (int dy = 0; dy < 16; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), 2);
						level.setBlock(new BlockPos(x + dx, y - 1, z + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
					}
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				p.setAttached(ModAttachments.FRUIT, DevilFruit.OPE_OPE_NO_MI);
				p.teleportTo(level, cx, cy, cz, java.util.Set.of(), 0.0F, 0.0F, true);
			});
			ctx.getInput().resizeWindow(1600, 900);
			ctx.runOnClient(mc -> {
				mc.options.fov().set(70);
				mc.options.setCameraType(CameraType.FIRST_PERSON);
				mc.player.getInventory().setSelectedSlot(0);
			});
			ctx.waitTicks(30);
			ctx.getInput().holdKeyFor(InputConstants.KEY_B, 20);
			ctx.waitTicks(20);
			check("ROOM ouverte", server.computeOnServer(s -> OpeAbilities.state(player(s)).open()));

			// ---------------------------------------------------------------- husk solide : toute la cinématique
			summon("minecraft:husk", 0.0, 3.2, "solide", 60);
			ctx.waitTicks(10);
			aim(ctx, "solide");
			float hp0 = health("solide");
			ctx.getInput().pressKey(InputConstants.KEY_V);
			float t0 = waitStart(ctx);
			check("la cinématique démarre", t0 >= 0.0F);
			check("caméra de cinématique active", ctx.computeOnClient(mc -> CinematicCamera.active()));
			int[] frames = {2, 7, 11, 16, 20, 23, 24, 25, 27, 31, 36, 42, 47, 50, 55, 59, 63, 69};
			String[] names = {"main", "lame_pousse", "lame_formee", "elan", "elan_fin", "coup_arrive", "coup", "flash", "eclairs",
					"eclairs_large", "decharge", "veines_large", "veines", "veines_proche", "decharge_proche", "lache", "recul", "fin"};
			double distStab = -1.0;
			for (int i = 0; i < frames.length; i++) {
				waitUntil(ctx, frames[i]);
				ctx.takeScreenshot(String.format(Locale.ROOT, "ope_gamma_%02d_%s", frames[i], names[i]));
				if (frames[i] == 25) {
					distStab = server.computeOnServer(s -> {
						LivingEntity t = target(s, "solide");
						return t == null ? -1.0 : Math.sqrt(Math.pow(player(s).getX() - t.getX(), 2) + Math.pow(player(s).getZ() - t.getZ(), 2));
					});
				}
				if (frames[i] == 42) {
					check("la cible est figée (sans IA) pendant le coup", server.computeOnServer(s -> target(s, "solide") instanceof Mob m && m.isNoAi()));
				}
			}
			System.out.println("[OpeGammaTest] distance lanceur - cible au coup : " + String.format(Locale.ROOT, "%.2f", distStab));
			check("Law a bondi jusqu'à la cible (0,6 à 1,5 bloc)", distStab > 0.6 && distStab < 1.5);
			ctx.waitTicks(16);
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			ctx.waitTicks(2);
			ctx.takeScreenshot("ope_gamma_80_apres_veines");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			float hp1 = health("solide");
			System.out.println("[OpeGammaTest] husk solide : " + hp0 + " -> " + hp1 + " PV (" + (hp0 - hp1) + " dégâts)");
			check("26 dégâts (14 + 4 x 3)", Math.abs((hp0 - hp1) - 26.0F) < 0.6F);
			check("caméra rendue au joueur", !ctx.computeOnClient(mc -> CinematicCamera.active()));
			check("IA rendue à la cible", server.computeOnServer(s -> target(s, "solide") instanceof Mob m && !m.isNoAi()));
			// la lance reste plantée : 3 décharges (ticks 92, 112, 132), puis elle se dissout (136)
			server.runCommand("effect give @e[tag=solide] minecraft:slowness 10 9 true");
			aim(ctx, "solide");
			waitUntil(ctx, 89);
			ctx.takeScreenshot("ope_gamma_89_lance_plantee");
			waitUntil(ctx, 93);
			aim(ctx, "solide");
			ctx.takeScreenshot("ope_gamma_93_lance_decharge");
			// de côté : la lance traverse la poitrine
			waitUntil(ctx, 100);
			sideOf(ctx, "solide", 2.4);
			ctx.takeScreenshot("ope_gamma_100_lance_cote");
			waitUntil(ctx, 113);
			sideOf(ctx, "solide", 2.6);
			ctx.takeScreenshot("ope_gamma_113_lance_decharge_cote");
			waitUntil(ctx, 141);
			aim(ctx, "solide");
			ctx.takeScreenshot("ope_gamma_141_lance_dissoute");
			float hp2 = health("solide");
			System.out.println("[OpeGammaTest] husk solide après la lance plantée : " + hp2 + " PV (" + (hp0 - hp2) + " dégâts en tout)");
			check("35 dégâts en tout (26 + 3 x 3 de la lance plantée)", Math.abs((hp0 - hp2) - 35.0F) < 0.6F);
			server.runCommand("kill @e[tag=solide]");
			ctx.waitTicks(30);

			// ---------------------------------------------------------------- husk normal : ne meurt que quand Law lâche la lance
			server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
			resetPlayer(ctx);
			summon("minecraft:husk", 0.0, 4.5, "normal", 20);
			ctx.waitTicks(10);
			aim(ctx, "normal");
			ctx.getInput().pressKey(InputConstants.KEY_V);
			check("2e cinématique", waitStart(ctx) >= 0.0F);
			waitUntil(ctx, 52);
			float mid = health("normal");
			System.out.println("[OpeGammaTest] husk normal au tick 52 : " + mid + " PV");
			check("toujours en vie pendant le coup (1 PV)", mid > 0.0F && mid <= 1.01F);
			waitUntil(ctx, 66);
			ctx.takeScreenshot("ope_gamma_90_husk_normal_mort");
			check("mort quand Law lâche la lance", health("normal") <= 0.0F);
			ctx.waitTicks(30);

			// ---------------------------------------------------------------- vache : modèle non humain
			server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
			resetPlayer(ctx);
			summon("minecraft:cow", 0.0, 3.6, "vache", 30);
			ctx.waitTicks(10);
			aim(ctx, "vache");
			ctx.getInput().pressKey(InputConstants.KEY_V);
			check("3e cinématique (vache)", waitStart(ctx) >= 0.0F);
			waitUntil(ctx, 31);
			ctx.takeScreenshot("ope_gamma_95_vache_eclairs");
			waitUntil(ctx, 50);
			ctx.takeScreenshot("ope_gamma_96_vache_veines");
			ctx.waitTicks(40);

			System.out.println("[OpeGammaTest] " + (failures == 0 ? "TOUT OK" : failures + " ÉCHEC(S)"));
		}
	}

	/** Attend que le coup ait commencé côté client ; renvoie son temps (ticks), -1 si rien en 20 ticks. */
	private static float waitStart(ClientGameTestContext ctx) {
		for (int i = 0; i < 20; i++) {
			ctx.waitTick();
			float t = time(ctx);
			if (t >= 0.0F) {
				return t;
			}
		}
		return -1.0F;
	}

	private static float time(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> {
			OpeGamma.View v = mc.player == null ? null : OpeGamma.view(mc.player, 0.0F);
			return v == null ? -1.0F : v.t();
		});
	}

	/** Attend le tick t de la cinématique. */
	private static void waitUntil(ClientGameTestContext ctx, int t) {
		for (int i = 0; i < 200; i++) {
			float now = time(ctx);
			if (now < 0.0F || now >= t) {
				return;
			}
			ctx.waitTick();
		}
	}

	/** Joueur replacé au centre, regard droit devant. */
	private static void resetPlayer(ClientGameTestContext ctx) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, 0.0F, true);
		});
		ctx.waitTicks(5);
	}

	private static float health(String tag) {
		return server.computeOnServer(s -> {
			LivingEntity t = target(s, tag);
			return t == null || !t.isAlive() ? 0.0F : t.getHealth();
		});
	}

	private static LivingEntity target(MinecraftServer s, String tag) {
		AABB box = new AABB(cx - 30, cy - 5, cz - 30, cx + 30, cy + 30, cz + 30);
		var list = player(s).level().getEntitiesOfClass(LivingEntity.class, box, e -> e.entityTags().contains(tag));
		return list.isEmpty() ? null : list.get(0);
	}

	/** Regarde le milieu de la cible. */
	/** Place le joueur sur le flanc droit de la cible (perpendiculaire à son corps), à dist blocs, et la regarde. */
	private static void sideOf(ClientGameTestContext ctx, String tag, double dist) {
		server.runOnServer(s -> {
			LivingEntity t = target(s, tag);
			ServerPlayer p = player(s);
			if (t != null) {
				double r = Math.toRadians(t.yBodyRot);
				p.teleportTo((ServerLevel) p.level(), t.getX() + Math.cos(r) * dist, t.getY(), t.getZ() + Math.sin(r) * dist,
						java.util.Set.of(), p.getYRot(), p.getXRot(), true);
			}
		});
		ctx.waitTick();
		aim(ctx, tag);
	}

	private static void aim(ClientGameTestContext ctx, String tag) {
		float[] yp = server.computeOnServer(s -> {
			LivingEntity t = target(s, tag);
			ServerPlayer p = player(s);
			if (t == null) {
				return new float[] {0.0F, 8.0F};
			}
			double dx = t.getX() - p.getX(), dz = t.getZ() - p.getZ(), dy = t.getY() + t.getBbHeight() * 0.5 - p.getEyeY();
			return new float[] {(float) Math.toDegrees(Math.atan2(-dx, dz)), (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)))};
		});
		look(ctx, yp[0], yp[1]);
	}

	private static void look(ClientGameTestContext ctx, float yaw, float pitch) {
		ctx.runOnClient(mc -> {
			mc.player.setYRot(yaw);
			mc.player.setXRot(pitch);
			mc.player.setYHeadRot(yaw);
			mc.player.setYBodyRot(yaw);
			mc.player.yBodyRotO = yaw;
			mc.player.yHeadRotO = yaw;
			mc.player.yRotO = yaw;
			mc.player.xRotO = pitch;
		});
		ctx.waitTicks(2);
	}

	private static void check(String label, boolean ok) {
		if (!ok) {
			failures++;
		}
		System.out.println("[OpeGammaTest] " + label + " : " + (ok ? "OK" : "ÉCHEC"));
	}

	private static void summon(String type, double dx, double dz, String tag, int hp) {
		server.runCommand(String.format(Locale.ROOT,
				"summon %s %.2f %.2f %.2f {PersistenceRequired:1b,Silent:1b,Tags:[\"%s\"],Rotation:[180f,0f],attributes:[{id:\"minecraft:max_health\",base:%d}],Health:%df}",
				type, cx + dx, cy, cz + dz, tag, hp, hp));
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
