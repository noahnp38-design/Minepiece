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
 * Suke Suke no Mi en vrai dans le jeu, avec les VRAIES touches (AZERTY : W X C V = touches Z X C V du clavier QWERTY) :
 *  1. barre des 4 techniques ; 2. W Disparition : main transparente (1re personne) ; 3. soi-même un peu transparent
 *  (3e personne) ; 4. ce que voient les autres (mannequin invisible armé à côté d'un mannequin visible) ;
 *  5. K Observation : silhouette seule de l'invisible ; 6. X Coup fantôme ; 7. C Lame transparente ; 8. V Massacre
 *  invisible ; 9. W de nouveau : réapparition et recharges.
 *   captures : build/run/clientGameTest/screenshots (préfixe suke_) ; contrôles dans le journal : [SukeTest]
 */
public class SukeVisualTest implements FabricClientGameTest {
	private static double cx, cy, cz;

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
			server.runCommand("haki set @p observation 3");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.setAttached(ModAttachments.FRUIT, DevilFruit.SUKE_SUKE_NO_MI);
				ServerLevel level = (ServerLevel) p.level();
				cx = p.getBlockX() + 320.5;
				cy = 150;
				cz = p.getBlockZ() + 0.5;
				buildScene(level);
				p.teleportTo(level, cx, cy, cz, java.util.Set.of(), 0.0F, 5.0F, true);
				p.getInventory().clearContent();
			});
			server.runCommand("gamemode survival @a");
			ctx.waitTicks(40);
			ctx.setScreen(() -> null);
			ctx.runOnClient(mc -> mc.options.fov().set(70));

			// 1. barre des techniques, 1re personne
			reset(ctx, server);
			firstPerson(ctx);
			ctx.waitTicks(10);
			ctx.takeScreenshot("suke_01_barre_prete");

			// 2. W (touche Z en QWERTY) : Disparition -> main transparente à la 1re personne, liseré sur le logo
			ctx.getInput().pressKey(InputConstants.KEY_Z);
			ctx.waitTicks(6);
			log(server, "après W : invisible = " + ctx.computeOnClient(mc -> mc.player.isInvisible()));
			ctx.takeScreenshot("suke_02_W_main_transparente");

			// 3 et 4. soi-même un peu transparent ; à côté : un mannequin visible, et un mannequin invisible armé
			// (ce que voient les AUTRES d'un joueur invisible : rien du tout, ni armure, ni épée)
			server.runCommand(String.format(java.util.Locale.ROOT,
					"summon minecraft:mannequin %.2f %.2f %.2f {Rotation:[180f,0f],Tags:[\"suke_vis\"],hide_description:1b}", cx + 2.2, cy, cz + 3.0));
			server.runCommand(String.format(java.util.Locale.ROOT,
					"summon minecraft:mannequin %.2f %.2f %.2f {Rotation:[180f,0f],Tags:[\"suke_inv\"],hide_description:1b}", cx - 2.2, cy, cz + 3.0));
			for (String tag : new String[] {"suke_vis", "suke_inv"}) {
				server.runCommand("item replace entity @e[tag=" + tag + "] armor.chest with minecraft:diamond_chestplate");
				server.runCommand("item replace entity @e[tag=" + tag + "] armor.head with minecraft:iron_helmet");
				server.runCommand("item replace entity @e[tag=" + tag + "] weapon.mainhand with minecraft:iron_sword");
			}
			server.runCommand("effect give @e[tag=suke_inv] minecraft:invisibility infinite 0 true");
			camera(ctx, cx + 1.6, cy + 1.7, cz + 3.4, cx, cy + 1.0, cz);
			ctx.waitTicks(10);
			ctx.takeScreenshot("suke_03_W_soi_un_peu_transparent");
			camera(ctx, cx, cy + 2.0, cz + 8.5, cx, cy + 1.0, cz + 1.5);
			ctx.waitTicks(10);
			ctx.takeScreenshot("suke_04_vue_des_autres");

			// 5. K : Haki de l'Observation -> l'invisible n'apparaît qu'en silhouette
			ctx.getInput().pressKey(InputConstants.KEY_K);
			ctx.waitTicks(25);
			log(server, "Observation active = " + ctx.computeOnClient(mc -> {
				Integer f = mc.player.getAttached(ModAttachments.HAKI_FLAGS);
				return f != null && (f & 2) != 0;
			}));
			ctx.takeScreenshot("suke_05_K_observation_silhouette");
			camera(ctx, cx - 2.2, cy + 1.5, cz + 6.0, cx - 2.2, cy + 1.0, cz + 3.0);
			ctx.waitTicks(5);
			ctx.takeScreenshot("suke_05b_K_observation_silhouette_gros_plan");
			ctx.getInput().pressKey(InputConstants.KEY_K);
			ctx.waitTicks(10);
			server.runCommand("kill @e[type=minecraft:mannequin]");

			// 6. X : Coup fantôme (1re personne : on se retrouve dans le dos de l'ennemi visé)
			reset(ctx, server);
			ctx.getInput().pressKey(InputConstants.KEY_Z);     // Disparition (attaque surprise : +40 %)
			ctx.waitTicks(5);
			summon(server, 0.0, 10.0, 180.0F);
			firstPerson(ctx);
			ctx.waitTicks(15);
			ctx.takeScreenshot("suke_06a_X_avant");
			ctx.getInput().pressKey(InputConstants.KEY_X);
			ctx.waitTicks(3);
			ctx.takeScreenshot("suke_06b_X_coup_fantome_1re_personne");
			camera(ctx, cx + 4.5, cy + 2.2, cz + 7.0, cx, cy + 1.0, cz + 10.5);
			ctx.waitTicks(2);
			ctx.takeScreenshot("suke_06c_X_coup_fantome_3e_personne");
			logTargets(server, "X Coup fantôme");

			// 7. C : Lame transparente (trois ennemis devant)
			reset(ctx, server);
			summon(server, -1.8, 2.4, 180.0F);
			summon(server, 0.0, 2.8, 180.0F);
			summon(server, 1.8, 2.4, 180.0F);
			summon(server, 0.0, -3.0, 0.0F);   // derrière : ne doit PAS être touché
			camera(ctx, cx + 5.0, cy + 3.0, cz - 2.5, cx, cy + 1.0, cz + 1.5);
			ctx.waitTicks(15);
			ctx.getInput().pressKey(InputConstants.KEY_C);
			ctx.waitTicks(3);
			ctx.takeScreenshot("suke_07_C_lame_transparente");
			ctx.waitTicks(20);
			logTargets(server, "C Lame transparente (le 4e, derrière, doit rester à 200)");

			// 8. V : Massacre invisible (cinq ennemis en cercle), Disparition active : on voit son propre fantôme se téléporter
			reset(ctx, server);
			ctx.getInput().pressKey(InputConstants.KEY_Z);
			ctx.waitTicks(5);
			for (int i = 0; i < 5; i++) {
				double a = Math.toRadians(i * 72.0);
				summon(server, Math.sin(a) * 5.0, 4.0 + Math.cos(a) * 5.0, (float) (i * 72.0 + 180.0));
			}
			camera(ctx, cx + 9.0, cy + 7.0, cz - 5.0, cx, cy + 0.5, cz + 4.0);
			ctx.waitTicks(15);
			ctx.getInput().pressKey(InputConstants.KEY_V);
			int[] at = {3, 9, 19, 29, 41};
			int t = 0;
			for (int k = 0; k < at.length; k++) {
				ctx.waitTicks(at[k] - t);
				t = at[k];
				ctx.takeScreenshot("suke_08_V_massacre_" + (k + 1));
			}
			ctx.waitTicks(10);
			logTargets(server, "V Massacre invisible");

			// 9. W de nouveau : réapparition, recharges dans la barre
			ctx.getInput().pressKey(InputConstants.KEY_Z);
			ctx.waitTicks(6);
			log(server, "après 2e W : invisible = " + ctx.computeOnClient(mc -> mc.player.isInvisible()));
			camera(ctx, cx + 3.0, cy + 2.0, cz + 6.0, cx, cy + 1.0, cz + 2.0);
			ctx.waitTicks(4);
			ctx.takeScreenshot("suke_09_W_reapparition_recharges");
			TestCamera.active = false;
		}
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void log(TestServerContext server, String msg) {
		System.out.println("[SukeTest] " + msg);
	}

	private static void logTargets(TestServerContext server, String what) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			StringBuilder sb = new StringBuilder("[SukeTest] " + what + " : PV des cibles =");
			for (LivingEntity e : p.level().getEntitiesOfClass(Husk.class, new AABB(cx - 30, cy - 5, cz - 30, cx + 30, cy + 10, cz + 30))) {
				sb.append(String.format(java.util.Locale.ROOT, " %.1f", e.getHealth()));
			}
			sb.append(String.format(java.util.Locale.ROOT, " | joueur en (%.1f, %.1f, %.1f)", p.getX() - cx, p.getY() - cy, p.getZ() - cz));
			System.out.println(sb);
		});
	}

	private static void firstPerson(ClientGameTestContext ctx) {
		TestCamera.active = false;
		ctx.runOnClient(mc -> {
			mc.options.setCameraType(CameraType.FIRST_PERSON);
			if (mc.gui.hud.isHidden()) {
				mc.gui.hud.toggle();
			}
		});
	}

	private static void camera(ClientGameTestContext ctx, double x, double y, double z, double tx, double ty, double tz) {
		TestCamera.lookAt(x, y, z, tx, ty, tz);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.waitTicks(2);
	}

	/** Cibles retirées, joueur au centre (regard vers +z), Disparition coupée, recharges remises à zéro. */
	private static void reset(ClientGameTestContext ctx, TestServerContext server) {
		// les cibles partent dans le vide (pas de nuage de mort ni de butin dans les images : le fruit, lui, ne fait AUCUNE particule)
		server.runCommand("tp @e[type=minecraft:husk] ~ -400 ~");
		server.runCommand("kill @e[type=minecraft:item]");
		server.runCommand("kill @e[type=minecraft:experience_orb]");
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			FruitAbilities.cancelActive(p);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, 5.0F, true);
			p.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
			p.setHealth(p.getMaxHealth());
			FruitAbilities.resetCooldowns(p);
		});
		ctx.waitTicks(20);
	}

	private static void summon(TestServerContext server, double dx, double dz, float yaw) {
		server.runCommand(String.format(java.util.Locale.ROOT, "summon minecraft:husk %.2f %.2f %.2f {Rotation:[%.1ff,0f],PersistenceRequired:1b,Silent:1b,NoAI:1b,"
				+ "Health:200f,attributes:[{id:\"minecraft:max_health\",base:200}]}", cx + dx, cy, cz + dz, yaw));
	}

	/** Plaine d'herbe en hauteur, un muret de pierre au fond. */
	private static void buildScene(ServerLevel level) {
		int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -30; dx <= 30; dx++) {
			for (int dz = -24; dz <= 34; dz++) {
				level.setBlock(m.set(px + dx, py - 1, pz + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
				level.setBlock(m.set(px + dx, py - 2, pz + dz), Blocks.DIRT.defaultBlockState(), 2);
				for (int y = 0; y <= 14; y++) {
					if (!level.getBlockState(m.set(px + dx, py + y, pz + dz)).isAir()) {
						level.setBlock(m, Blocks.AIR.defaultBlockState(), 2);
					}
				}
			}
		}
		for (int dx = -6; dx <= 6; dx++) {
			for (int y = 0; y <= 2; y++) {
				level.setBlock(m.set(px + dx, py + y, pz + 26), Blocks.STONE_BRICKS.defaultBlockState(), 2);
			}
		}
	}
}
