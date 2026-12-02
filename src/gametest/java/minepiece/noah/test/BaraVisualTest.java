package minepiece.noah.test;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.bara.BaraState;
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
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Bara Bara no Mi (4 techniques), en vrai dans le jeu (caméra fixe TestCamera) :
 *  - u : vraies touches du clavier W X C V (AZERTY : Z X C V du clavier QWERTY), barre des techniques visible ;
 *  - w : Poing fusée, monde figé (armé, en vol, impact, retour) ;
 *  - x : Bara Bara Festival, monde figé (rafale des bras, puis tout le corps) ;
 *  - c : Corps morcelé (morceaux flottants, lien avec les jambes, percussion, rassemblement à la touche C) ;
 *  - v : Tornade Bara Bara, monde figé ;
 *  - s : passif, une lame passe dans le corps ;
 *  - f : 1re personne avec la barre des techniques (Poing fusée).
 * Variable d'environnement BARA_SCENES (ex. « wx ») : ne jouer que certaines scènes.
 *   captures : build/run/clientGameTest/screenshots (préfixe bara_) ; journal : lignes [BaraVisualTest]
 */
public class BaraVisualTest implements FabricClientGameTest {
	private static double cx, cy, cz;
	private static final String SCENES = System.getenv().getOrDefault("BARA_SCENES", "uwxcvsf");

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
				p.setAttached(ModAttachments.FRUIT, DevilFruit.BARA_BARA_NO_MI);
				// niveau max : les techniques du Bara se débloquent par niveau
				p.setAttached(ModAttachments.LEVEL, new minepiece.noah.data.PlayerLevel(100, 0L));
				ServerLevel level = (ServerLevel) p.level();
				cx = p.getBlockX() + 340.5;   // loin du village de départ (zone protégée)
				cy = 150;
				cz = p.getBlockZ() + 0.5;
				buildScene(level);
				p.teleportTo(level, cx, cy, cz, java.util.Set.of(), 0.0F, 5.0F, true);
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

			if (SCENES.contains("u")) {
				keys(ctx, server);
			}

			if (SCENES.contains("w")) {
				reset(ctx, server);
				summon(server, 0.3, 9.0);
				camera(ctx, cx + 5.5, cy + 2.2, cz + 2.0, cx, cy + 1.3, cz + 4.5);
				stills(ctx, server, 0, "bara_w_poing", 4, 9, 11, 13, 15, 20);
				logTargets(server, "Poing fusee");
				// de face, plus près : l'hélice autour du bras
				reset(ctx, server);
				summon(server, 0.3, 9.0);
				camera(ctx, cx - 2.6, cy + 2.0, cz - 1.8, cx + 0.2, cy + 1.4, cz + 5.0);
				stills(ctx, server, 0, "bara_w_poing_dos", 10, 13);
			}

			if (SCENES.contains("x")) {
				reset(ctx, server);
				summon(server, -1.6, 1.8);
				summon(server, 2.6, -1.0);
				summon(server, 0.5, -3.4);
				camera(ctx, cx + 5.0, cy + 3.3, cz + 4.6, cx, cy + 1.0, cz);
				stills(ctx, server, 1, "bara_x_festival", 6, 16, 24, 31, 38, 46, 56, 70);
				logTargets(server, "Festival");
			}

			if (SCENES.contains("c")) {
				reset(ctx, server);
				summon(server, 0.0, 7.5);
				camera(ctx, cx + 2.3, cy + 2.0, cz + 2.7, cx, cy + 1.2, cz);
				cast(server, 2);
				ctx.waitTicks(14);
				ctx.takeScreenshot("bara_c_morcele");
				camera(ctx, cx - 2.6, cy + 2.0, cz + 2.4, cx, cy + 1.2, cz);
				ctx.waitTicks(3);
				ctx.takeScreenshot("bara_c_morcele_2");
				camera(ctx, cx + 7.5, cy + 3.6, cz + 1.5, cx - 0.5, cy + 1.5, cz + 3.5);
				// le haut du corps s'envole : lien en pointillés jusqu'aux jambes restées au sol
				server.runOnServer(s -> player(s).teleportTo((ServerLevel) player(s).level(), cx - 1.2, cy + 2.6, cz + 1.6,
						java.util.Set.of(), 0.0F, 10.0F, true));
				ctx.waitTicks(12);
				ctx.takeScreenshot("bara_c_envol");
				// percussion : le haut du corps fonce sur la cible
				for (int i = 0; i < 9; i++) {
					ctx.runOnClient(mc -> {
						Vec3 to = new Vec3(cx, cy + 1.0, cz + 7.5).subtract(mc.player.position()).normalize().scale(0.9);
						mc.player.setDeltaMovement(to);
					});
					ctx.waitTicks(1);
					if (i == 5 || i == 7) ctx.takeScreenshot("bara_c_percussion_" + i);
				}
				ctx.waitTicks(4);
				ctx.takeScreenshot("bara_c_percussion_apres");
				logTargets(server, "Corps morcele (percussion)");
				ctx.waitTicks(10);
				ctx.getInput().pressKey(InputConstants.KEY_C);   // vraie touche : rassemblement
				ctx.waitTicks(4);
				ctx.takeScreenshot("bara_c_rassemblement");
				logState(server, "Corps morcele apres C", BaraState.REASSEMBLE);
				ctx.waitTicks(20);
			}

			if (SCENES.contains("v")) {
				reset(ctx, server);
				summon(server, -3.0, 2.0);
				summon(server, 4.0, 1.5);
				summon(server, 1.0, -5.0);
				camera(ctx, cx + 9.0, cy + 5.0, cz + 8.0, cx, cy + 2.0, cz);
				stills(ctx, server, 3, "bara_v_tornade", 12, 25, 45, 70, 95, 108);
				logTargets(server, "Tornade");
			}

			if (SCENES.contains("s")) {
				reset(ctx, server);
				summon(server, 0.0, 1.6);
				camera(ctx, cx + 2.8, cy + 1.9, cz + 2.4, cx, cy + 1.1, cz + 0.4);
				server.runOnServer(s -> {
					ServerPlayer p = player(s);
					Husk h = husks(s).get(0);
					h.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
					float before = p.getHealth();
					p.hurtServer((ServerLevel) p.level(), p.level().damageSources().mobAttack(h), 8.0F);
					System.out.printf("[BaraVisualTest] Lame : coup de 8 -> le joueur perd %.2f%n", before - p.getHealth());
				});
				ctx.waitTicks(2);
				ctx.takeScreenshot("bara_s_lame");
				ctx.waitTicks(3);
				ctx.takeScreenshot("bara_s_lame_2");
				ctx.waitTicks(20);
			}

			if (SCENES.contains("h")) {
				// Haki de l'Armement : poing nu durci, puis épée en diamant (l'arme part avec le bras, dégâts en plus)
				server.runCommand("haki set @p armement 3");
				for (int pass = 0; pass < 3; pass++) {
					final int k = pass;
					String tag = k == 0 ? "sans_haki_epee" : k == 1 ? "haki_poing" : "haki_epee";
					reset(ctx, server);
					server.runOnServer(s -> {
						ServerPlayer p = player(s);
						p.setItemSlot(EquipmentSlot.MAINHAND, k == 1 ? ItemStack.EMPTY : new ItemStack(Items.DIAMOND_SWORD));
						haki(p, k > 0);
					});
					summon(server, 0.3, 9.0);
					ctx.waitTicks(45);   // le Haki recouvre le poing et l'avant-bras
					camera(ctx, cx + 4.2, cy + 2.0, cz + 2.6, cx, cy + 1.3, cz + 4.0);
					stills(ctx, server, 0, "bara_h_" + tag, 10, 13);
					logTargets(server, "Poing fusee (" + tag + ")");
				}
				// 1re personne, épée + Haki, vraie touche W
				TestCamera.active = false;
				reset(ctx, server);
				server.runOnServer(s -> {
					ServerPlayer p = player(s);
					p.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
					haki(p, true);
				});
				summon(server, 0.5, 8.0);
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
				ctx.waitTicks(45);
				ctx.getInput().pressKey(InputConstants.KEY_Z);
				ctx.waitTicks(9);
				ctx.takeScreenshot("bara_h_1re_personne_epee_vol");
				ctx.waitTicks(3);
				ctx.takeScreenshot("bara_h_1re_personne_epee_impact");
				ctx.waitTicks(30);
				logTargets(server, "Poing fusee 1re personne (haki + epee)");
				server.runOnServer(s -> {
					ServerPlayer p = player(s);
					haki(p, false);
					p.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
				});
			}

			if (SCENES.contains("m")) {
				// Corps morcelé, puis W et X lancés en vol (vraies touches) ; les jambes restent au sol
				reset(ctx, server);
				summon(server, 0.5, 6.0);
				summon(server, 2.5, 2.5);
				camera(ctx, cx + 7.0, cy + 3.8, cz - 1.5, cx, cy + 1.8, cz + 3.0);
				ctx.getInput().pressKey(InputConstants.KEY_C);
				ctx.waitTicks(10);
				server.runOnServer(s -> player(s).teleportTo((ServerLevel) player(s).level(), cx + 0.5, cy + 2.2, cz + 1.0,
						java.util.Set.of(), 0.0F, 26.0F, true));
				ctx.waitTicks(10);
				logState(server, "Corps morcele", BaraState.SCATTER);
				ctx.getInput().pressKey(InputConstants.KEY_Z);
				ctx.waitTicks(3);
				logScattered(server, "touche W pendant le Corps morcele", BaraState.ROCKET);
				ctx.waitTicks(7);
				ctx.takeScreenshot("bara_m_poing_en_vol");
				ctx.waitTicks(18);
				logState(server, "apres le Poing fusee (le Corps morcele reprend)", BaraState.SCATTER);
				ctx.getInput().pressKey(InputConstants.KEY_X);
				ctx.waitTicks(3);
				logScattered(server, "touche X pendant le Corps morcele", BaraState.FESTIVAL);
				ctx.waitTicks(18);
				ctx.takeScreenshot("bara_m_festival_en_vol_bras");
				ctx.waitTicks(22);
				ctx.takeScreenshot("bara_m_festival_en_vol_tout");
				ctx.waitTicks(40);
				logState(server, "apres le Festival (le Corps morcele reprend)", BaraState.SCATTER);
				ctx.takeScreenshot("bara_m_retour_corps_morcele");
				ctx.getInput().pressKey(InputConstants.KEY_C);
				ctx.waitTicks(3);
				logState(server, "touche C (rassemblement)", BaraState.REASSEMBLE);
				logTargets(server, "W et X pendant le Corps morcele");
				ctx.waitTicks(20);
			}

			if (SCENES.contains("f")) {
				TestCamera.active = false;
				reset(ctx, server);
				summon(server, 0.5, 8.0);
				ctx.runOnClient(mc -> {
					mc.options.setCameraType(CameraType.FIRST_PERSON);
					if (mc.gui.hud.isHidden()) mc.gui.hud.toggle();
				});
				ctx.waitTicks(10);
				ctx.takeScreenshot("bara_f_barre");
				ctx.getInput().pressKey(InputConstants.KEY_Z);
				ctx.waitTicks(10);
				ctx.takeScreenshot("bara_f_poing");
				ctx.waitTicks(3);
				ctx.takeScreenshot("bara_f_poing_impact");
				ctx.waitTicks(30);
				ctx.getInput().pressKey(InputConstants.KEY_X);
				ctx.waitTicks(40);
				ctx.takeScreenshot("bara_f_festival");
				ctx.waitTicks(50);
				ctx.runOnClient(mc -> mc.gui.hud.toggle());
			}
			TestCamera.active = false;
		}
	}

	/** Vraies touches : W, X, C (puis C pour se rassembler), V ; une technique à la fois. */
	private static void keys(ClientGameTestContext ctx, TestServerContext server) {
		reset(ctx, server);
		summon(server, 0.4, 6.0);
		summon(server, 2.0, 1.5);
		camera(ctx, cx + 6.0, cy + 3.5, cz - 4.0, cx, cy + 1.2, cz + 3.0);
		ctx.runOnClient(mc -> {
			if (mc.gui.hud.isHidden()) mc.gui.hud.toggle();
		});
		ctx.waitTicks(10);
		ctx.takeScreenshot("bara_u_barre");
		ctx.getInput().pressKey(InputConstants.KEY_Z);
		ctx.waitTicks(3);
		logState(server, "touche W (Z)", BaraState.ROCKET);
		ctx.waitTicks(8);
		ctx.takeScreenshot("bara_u_touche_w");
		ctx.waitTicks(25);
		ctx.getInput().pressKey(InputConstants.KEY_X);
		ctx.waitTicks(3);
		logState(server, "touche X", BaraState.FESTIVAL);
		ctx.getInput().pressKey(InputConstants.KEY_C);   // une technique à la fois : ignorée pendant le Festival
		ctx.waitTicks(2);
		logState(server, "touche C pendant le Festival (doit rester Festival)", BaraState.FESTIVAL);
		ctx.waitTicks(40);
		ctx.takeScreenshot("bara_u_touche_x");
		ctx.waitTicks(40);
		ctx.getInput().pressKey(InputConstants.KEY_C);
		ctx.waitTicks(3);
		logState(server, "touche C", BaraState.SCATTER);
		ctx.waitTicks(15);
		ctx.takeScreenshot("bara_u_touche_c");
		ctx.getInput().pressKey(InputConstants.KEY_C);
		ctx.waitTicks(3);
		logState(server, "touche C une 2e fois (rassemblement)", BaraState.REASSEMBLE);
		ctx.waitTicks(20);
		ctx.getInput().pressKey(InputConstants.KEY_V);
		ctx.waitTicks(3);
		logState(server, "touche V", BaraState.TORNADO);
		ctx.waitTicks(50);
		ctx.takeScreenshot("bara_u_touche_v");
		ctx.waitTicks(80);
		ctx.getInput().pressKey(InputConstants.KEY_R);   // une seule page : R ne change rien
		ctx.waitTicks(5);
		ctx.takeScreenshot("bara_u_recharges");
		logCooldowns(server);
		logTargets(server, "vraies touches");
		ctx.runOnClient(mc -> {
			if (!mc.gui.hud.isHidden()) mc.gui.hud.toggle();
		});
	}

	/** Monde figé : on lance la technique puis on avance tick par tick, une capture à chaque tick demandé. */
	private static void stills(ClientGameTestContext ctx, TestServerContext server, int slot, String name, int... at) {
		TestCamera.freezeWithWorld = true;
		server.runCommand("tick freeze");
		ctx.waitTicks(3);
		cast(server, slot);
		int t = 0;
		for (int tick : at) {
			while (t < tick) {
				server.runCommand("tick step 1");
				ctx.waitTicks(2);
				t++;
			}
			ctx.waitTicks(2);
			ctx.takeScreenshot(name + "_t" + tick);
		}
		server.runCommand("tick unfreeze");
		TestCamera.freezeWithWorld = false;
		ctx.waitTicks(60);
	}

	private static java.util.List<Husk> husks(MinecraftServer s) {
		ServerPlayer p = player(s);
		return ((ServerLevel) p.level()).getEntitiesOfClass(Husk.class, p.getBoundingBox().inflate(60));
	}

	private static void logTargets(TestServerContext server, String label) {
		server.runOnServer(s -> {
			for (Husk h : husks(s)) {
				System.out.printf("[BaraVisualTest] %s : cible (%.2f, %.2f, %.2f), degats %.1f%n", label, h.getX() - cx, h.getY() - cy,
						h.getZ() - cz, 200 - h.getHealth());
			}
		});
	}

	private static void logState(TestServerContext server, String label, int expected) {
		server.runOnServer(s -> {
			BaraState st = player(s).getAttached(ModAttachments.BARA);
			int a = st == null ? 0 : st.action();
			System.out.println("[BaraVisualTest] " + label + " : technique = " + a + (a == expected ? " -> OK" : " -> ERREUR (attendu " + expected + ")"));
		});
	}

	private static void logScattered(TestServerContext server, String label, int expected) {
		server.runOnServer(s -> {
			BaraState st = player(s).getAttached(ModAttachments.BARA);
			boolean ok = st != null && st.action() == expected && st.scattered();
			ServerPlayer p = player(s);
			System.out.println("[BaraVisualTest] " + label + " : technique = " + (st == null ? 0 : st.action()) + ", jambes au sol = "
					+ (st != null && st.scattered()) + (ok ? " -> OK" : " -> ERREUR")
					+ String.format(" (haut du corps %.2f %.2f %.2f, visee yaw %.1f pitch %.1f)", p.getX() - cx, p.getY() - cy, p.getZ() - cz,
							st == null ? 0 : st.yaw(), st == null ? 0 : st.pitch()));
		});
	}

	/** Haki de l'Armement allumé (poings déjà recouverts) ou éteint. */
	private static void haki(ServerPlayer p, boolean on) {
		boolean was = minepiece.noah.haki.HakiData.has(p, minepiece.noah.haki.HakiData.F_ARM);
		minepiece.noah.haki.HakiData.setFlag(p, minepiece.noah.haki.HakiData.F_ARM, on);
		if (was != on) p.setAttached(ModAttachments.HAKI_ARM_TIME, p.level().getGameTime() - 200);
		p.setAttached(ModAttachments.HAKI_ENERGY, 100.0F);
	}

	@SuppressWarnings("unchecked")
	private static void logCooldowns(TestServerContext server) {
		server.runOnServer(s -> {
			StringBuilder b = new StringBuilder("[BaraVisualTest] recharges (ticks) :");
			try {
				var field = FruitAbilities.class.getDeclaredField("COOLDOWNS");
				field.setAccessible(true);
				long[] ready = ((java.util.Map<java.util.UUID, long[]>) field.get(null)).get(player(s).getUUID());
				for (int i = 0; i < 4; i++) {
					b.append(' ').append(ready == null ? 0 : Math.max(0, ready[i] - player(s).level().getGameTime()));
				}
			} catch (ReflectiveOperationException e) {
				b.append(" illisibles ").append(e);
			}
			System.out.println(b + " ; techniques du fruit = " + DevilFruit.BARA_BARA_NO_MI.abilityCount() + ", pages = "
					+ DevilFruit.BARA_BARA_NO_MI.pages());
		});
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void cast(TestServerContext server, int slot) {
		server.runOnServer(s -> FruitAbilities.use(player(s), slot));
	}

	private static void camera(ClientGameTestContext ctx, double x, double y, double z, double tx, double ty, double tz) {
		TestCamera.lookAt(x, y, z, tx, ty, tz);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.waitTicks(2);
	}

	/** Cibles retirées, terrain refait, joueur au centre (regard vers +z), recharges remises à zéro. */
	private static void reset(ClientGameTestContext ctx, TestServerContext server) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			// cibles retirées sans animation de mort (ni fumée, ni orbes d'expérience)
			for (net.minecraft.world.entity.Entity e : ((ServerLevel) p.level()).getEntitiesOfClass(net.minecraft.world.entity.Entity.class,
					p.getBoundingBox().inflate(64), e -> e instanceof Husk || e instanceof net.minecraft.world.entity.item.ItemEntity
							|| e instanceof net.minecraft.world.entity.ExperienceOrb)) {
				e.discard();
			}
			FruitAbilities.cancelActive(p);
			minepiece.noah.ability.bara.BaraAbilities.forget(p);
			buildScene((ServerLevel) p.level());
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, 5.0F, true);
			p.setDeltaMovement(Vec3.ZERO);
			p.setHealth(p.getMaxHealth());
			FruitAbilities.resetCooldowns(p);
		});
		ctx.waitTicks(30);
	}

	private static void summon(TestServerContext server, double dx, double dz) {
		server.runCommand("summon minecraft:husk " + (cx + dx) + " " + cy + " " + (cz + dz)
				+ " {PersistenceRequired:1b,Silent:1b,NoAI:1b,Health:200f,attributes:[{id:\"minecraft:max_health\",base:200}]}");
	}

	/** Plaine d'herbe en hauteur, refaite à chaque scène. */
	private static void buildScene(ServerLevel level) {
		int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -24; dx <= 24; dx++) {
			for (int dz = -20; dz <= 30; dz++) {
				level.setBlock(m.set(px + dx, py - 1, pz + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
				for (int y = 2; y <= 4; y++) {
					level.setBlock(m.set(px + dx, py - y, pz + dz), Blocks.DIRT.defaultBlockState(), 2);
				}
				for (int y = 0; y <= 10; y++) {
					if (!level.getBlockState(m.set(px + dx, py + y, pz + dz)).isAir()) {
						level.setBlock(m, Blocks.AIR.defaultBlockState(), 2);
					}
				}
			}
		}
	}
}
