package minepiece.noah.test;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.FruitAbilities;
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
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/**
 * Ishi Ishi no Mi, 4e technique « Mains de pierre » (touche V), en vrai dans le jeu :
 *  - vue de côté et de trois quarts : fissures, mains qui sortent du sol, prise, écrasements, claquement final ;
 *  - vraie touche V du clavier (1re personne, HUD visible avec les 4 icônes) ;
 *  - version Titan (C puis V) : mains colossales sur un groupe.
 * Variable ISHI_SCENES (ex. « s », « k », « t ») ; captures : build/run/clientGameTest/screenshots, préfixe ih_
 */
public class IshiHandsTest implements FabricClientGameTest {
	private static double cx, cy, cz;
	private static final String SCENES = System.getenv().getOrDefault("ISHI_SCENES", "skt");

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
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
				p.setAttached(ModAttachments.FRUIT, DevilFruit.ISHI_ISHI_NO_MI);
				ServerLevel level = (ServerLevel) p.level();
				cx = p.getBlockX() + 300.5;
				cy = 150;
				cz = p.getBlockZ() + 0.5;
				buildScene(level);
				p.teleportTo(level, cx, cy, cz, java.util.Set.of(), 0.0F, 10.0F, true);
			});
			server.runCommand("gamemode survival @a");
			ctx.waitTicks(40);
			ctx.setScreen(() -> null);
			ctx.runOnClient(mc -> {
				mc.options.fov().set(70);
				if (!mc.gui.hud.isHidden()) {
					mc.gui.hud.toggle();
				}
			});

			if (SCENES.contains("s")) {
				// de côté
				reset(ctx, server);
				summon(server, 0, 8);
				camera(ctx, cx - 9.0, cy + 3.0, cz + 6.0, cx, cy + 1.6, cz + 6.5);
				cast(server, 2);
				log(server, "lancer");
				shots(ctx, server, "ih_cote", 4, 9, 12, 15, 18, 21, 26, 32, 45, 60, 70, 72, 78, 86);
				// de trois quarts, derrière le joueur
				reset(ctx, server);
				summon(server, 0, 8);
				camera(ctx, cx + 3.5, cy + 3.2, cz - 4.0, cx, cy + 1.5, cz + 8.0);
				cast(server, 2);
				shots(ctx, server, "ih_dos", 13, 20, 35, 70);
				// gros plan de face (derrière la cible)
				reset(ctx, server);
				summon(server, 0, 8);
				camera(ctx, cx + 2.0, cy + 2.6, cz + 14.0, cx, cy + 1.8, cz + 8.0);
				cast(server, 2);
				shots(ctx, server, "ih_face", 13, 20, 33, 70);
				// dans le vide (aucune cible) : vise le sol
				reset(ctx, server);
				camera(ctx, cx - 9.0, cy + 3.0, cz + 6.0, cx, cy + 1.6, cz + 6.5);
				server.runOnServer(s -> player(s).setXRot(30.0F));
				cast(server, 2);
				shots(ctx, server, "ih_vide", 20);
			}

			if (SCENES.contains("k")) {
				// vraie touche C, 1re personne, HUD visible
				reset(ctx, server);
				summon(server, 0, 8);
				TestCamera.active = false;
				ctx.runOnClient(mc -> {
					mc.options.setCameraType(CameraType.FIRST_PERSON);
					if (mc.gui.hud.isHidden()) {
						mc.gui.hud.toggle();
					}
				});
				ctx.waitTicks(10);
				ctx.takeScreenshot("ih_touche_avant");
				// les mains de pierre sont sur C
				ctx.getInput().pressKey(InputConstants.KEY_C);
				ctx.waitTicks(22);
				ctx.takeScreenshot("ih_touche_prise");
				log(server, "touche C");
				ctx.waitTicks(20);
				ctx.takeScreenshot("ih_touche_hud_recharge");
				ctx.waitTicks(60);
				ctx.runOnClient(mc -> {
					if (!mc.gui.hud.isHidden()) {
						mc.gui.hud.toggle();
					}
				});
			}

			if (SCENES.contains("t")) {
				// version Titan : V (formation) puis C sur un groupe éloigné
				reset(ctx, server);
				camera(ctx, cx - 34.0, cy + 22.0, cz - 6.0, cx, cy + 10.0, cz + 18.0);
				ctx.getInput().pressKey(InputConstants.KEY_V); // vraie touche V : le titan
				ctx.waitTicks(125);
				summon(server, -1.5, 28);
				summon(server, 1.5, 29);
				summon(server, 0, 31);
				ctx.waitTicks(5);
				server.runOnServer(s -> {
					ServerPlayer p = player(s);
					p.setYRot(0.0F);
					p.setXRot(40.0F);
				});
				ctx.waitTicks(2);
				cast(server, 2);
				log(server, "titan");
				shots(ctx, server, "ih_titan", 12, 18, 24, 40, 72);
			}

			if (SCENES.contains("w")) {
				// marche du titan : vraies touches avancer + sprint maintenues, saut tenté ; vitesse mesurée
				reset(ctx, server);
				camera(ctx, cx - 62.0, cy + 22.0, cz + 12.0, cx, cy + 18.0, cz + 12.0);
				cast(server, 3);
				ctx.waitTicks(125);
				server.runOnServer(s -> {
					ServerPlayer p = player(s);
					p.setYRot(0.0F);
					p.setXRot(0.0F);
				});
				ctx.waitTicks(5);
				ctx.getInput().holdKey(o -> o.keyUp);
				ctx.getInput().holdKey(o -> o.keySprint);
				double[] last = {cz};
				for (int i = 1; i <= 12; i++) {
					ctx.waitTicks(5);
					if (i == 6) {
						ctx.getInput().pressKey(o -> o.keyJump);
					}
					ctx.takeScreenshot("ih_marche_" + (i * 5));
					server.runOnServer(s -> {
						ServerPlayer p = player(s);
						System.out.println(String.format(java.util.Locale.ROOT, "[IshiHandsTest] marche z=%.2f (+%.2f en 5 ticks) y=%.2f sprint=%s",
								p.getZ() - cz, p.getZ() - last[0], p.getY() - cy, p.isSprinting()));
						last[0] = p.getZ();
					});
				}
				ctx.getInput().releaseKey(o -> o.keyUp);
				ctx.getInput().releaseKey(o -> o.keySprint);
				ctx.waitTicks(20);
			}
		}
	}

	private static void log(TestServerContext server, String label) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			Long a = p.getAttached(ModAttachments.ISHI_ACTION);
			StringBuilder sb = new StringBuilder("[IshiHandsTest] " + label + " action=" + (a == null ? "aucune" : (a & 31)));
			for (LivingEntity e : p.level().getEntitiesOfClass(Husk.class, new AABB(p.blockPosition()).inflate(60))) {
				sb.append(String.format(java.util.Locale.ROOT, " | husk (%.2f %.2f %.2f) pv=%.1f", e.getX() - cx, e.getY() - cy, e.getZ() - cz, e.getHealth()));
			}
			System.out.println(sb);
		});
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void cast(TestServerContext server, int slot) {
		server.runOnServer(s -> FruitAbilities.use(player(s), slot));
	}

	private static void shots(ClientGameTestContext ctx, TestServerContext server, String name, int... at) {
		int t = 0;
		for (int tick : at) {
			ctx.waitTicks(tick - t);
			t = tick;
			ctx.takeScreenshot(name + "_t" + tick);
			log(server, name + " t" + tick);
		}
		ctx.waitTicks(30);
	}

	private static void camera(ClientGameTestContext ctx, double x, double y, double z, double tx, double ty, double tz) {
		TestCamera.lookAt(x, y, z, tx, ty, tz);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.waitTicks(2);
	}

	private static void reset(ClientGameTestContext ctx, TestServerContext server) {
		server.runCommand("kill @e[type=minecraft:husk]");
		server.runCommand("kill @e[type=minecraft:item]");
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			buildScene((ServerLevel) p.level());
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, 10.0F, true);
			p.setHealth(p.getMaxHealth());
			FruitAbilities.cancelActive(p);
			FruitAbilities.resetCooldowns(p);
		});
		ctx.waitTicks(30);
	}

	private static void summon(TestServerContext server, double dx, double dz) {
		server.runCommand("summon minecraft:husk " + (cx + dx) + " " + cy + " " + (cz + dz)
				+ " {PersistenceRequired:1b,Silent:1b,NoAI:1b,Health:200f,attributes:[{id:\"minecraft:max_health\",base:200}]}");
	}

	/** Plateforme d'herbe sur de la pierre (la roche est exigée par le fruit), ciel dégagé pour le titan. */
	private static void buildScene(ServerLevel level) {
		int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -30; dx <= 30; dx++) {
			for (int dz = -20; dz <= 44; dz++) {
				level.setBlock(m.set(px + dx, py - 1, pz + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
				level.setBlock(m.set(px + dx, py - 2, pz + dz), Blocks.DIRT.defaultBlockState(), 2);
				for (int y = 3; y <= 9; y++) {
					level.setBlock(m.set(px + dx, py - y, pz + dz), Blocks.STONE.defaultBlockState(), 2);
				}
				for (int y = 0; y <= 40; y++) {
					if (!level.getBlockState(m.set(px + dx, py + y, pz + dz)).isAir()) {
						level.setBlock(m, Blocks.AIR.defaultBlockState(), 2);
					}
				}
			}
		}
	}
}
