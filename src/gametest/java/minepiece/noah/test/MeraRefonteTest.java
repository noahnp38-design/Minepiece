package minepiece.noah.test;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.LogiaProtection;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.haki.HakiData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/**
 * Refonte « toon » du Mera Mera no Mi dans le vrai jeu, avec les VRAIES touches (AZERTY : W X C V = touches Z X C V du
 * clavier QWERTY ; V maintenue pour l'Entei) : captures de chaque technique de côté et en 1re personne avec la barre,
 * dégâts sur des cibles (sans / avec Haki de l'Armement), et attaques de feu contre les autres Logia (joueurs factices).
 *   ./gradlew runClientGameTest     (captures : build/run/clientGameTest/screenshots, préfixe mr_)
 * Scènes (variable MERA_SCENES, défaut « wxacvfl ») : w Higan, x Hibashira (tornade), a bras en feu du Hiken, c Hiken (+ Haki), v Entei, f 1re personne, l Logia.
 */
public class MeraRefonteTest implements FabricClientGameTest {
	private static double cx, cy, cz;
	private static final String SCENES = System.getenv().getOrDefault("MERA_SCENES", "wxacvfl");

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
			server.runCommand("gamerule fire_spread_radius_around_player 0");
			server.runCommand("haki set @p armement 3");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.setAttached(ModAttachments.FRUIT, DevilFruit.MERA_MERA_NO_MI);
				ServerLevel level = (ServerLevel) p.level();
				// loin du village de départ (zone protégée)
				cx = p.getBlockX() + 360.5;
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
				if (mc.gui.hud.isHidden()) {
					mc.gui.hud.toggle();
				}
			});

			if (SCENES.contains("w")) {
				// W (touche Z) : Higan
				reset(ctx, server, false, 3.0F);
				summon(server, 0.0, 12.0);
				summon(server, 1.5, 14.0);
				camera(ctx, cx - 6.5, cy + 2.3, cz + 3.5, cx, cy + 1.3, cz + 6.5);
				ctx.getInput().pressKey(InputConstants.KEY_Z);
				ctx.waitTicks(7);
				ctx.takeScreenshot("mr_w_higan_tir_t7");
				ctx.waitTicks(4);
				ctx.takeScreenshot("mr_w_higan_salve_t11");
				ctx.waitTicks(5);
				ctx.takeScreenshot("mr_w_higan_impacts_t16");
				camera(ctx, cx + 2.2, cy + 1.9, cz + 2.4, cx, cy + 1.4, cz + 0.5);
				ctx.waitTicks(1);
				ctx.takeScreenshot("mr_w_higan_pose");
				ctx.waitTicks(50);
				camera(ctx, cx - 3.0, cy + 3.5, cz + 7.0, cx, cy + 0.5, cz + 12.0);
				ctx.waitTicks(2);
				ctx.takeScreenshot("mr_w_higan_traces");
				logTargets(server, "Higan");
			}

			if (SCENES.contains("a")) {
				// C : Hiken, le bras entier s'embrase : gros plan 3e personne puis 1re personne
				reset(ctx, server, false, 3.0F);
				camera(ctx, cx - 2.6, cy + 1.9, cz + 1.8, cx + 0.3, cy + 1.3, cz - 0.2);
				ctx.getInput().pressKey(InputConstants.KEY_C);
				ctx.waitTicks(5);
				ctx.takeScreenshot("mr_a_bras_feu_t7");
				ctx.waitTicks(4);
				ctx.takeScreenshot("mr_a_bras_feu_t11");
				camera(ctx, cx + 2.8, cy + 1.8, cz + 1.4, cx - 0.2, cy + 1.3, cz + 0.2);
				ctx.takeScreenshot("mr_a_bras_feu_cote_t13");
				ctx.waitTicks(2);
				ctx.takeScreenshot("mr_a_bras_feu_coup_t15");
				ctx.waitTicks(60);
				reset(ctx, server, false, 3.0F);
				TestCamera.active = false;
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
				ctx.waitTicks(3);
				ctx.getInput().pressKey(InputConstants.KEY_C);
				ctx.waitTicks(6);
				ctx.takeScreenshot("mr_a_bras_feu_1re_t6");
				ctx.waitTicks(5);
				ctx.takeScreenshot("mr_a_bras_feu_1re_t11");
				ctx.waitTicks(4);
				ctx.takeScreenshot("mr_a_bras_feu_1re_coup_t15");
				ctx.waitTicks(60);
			}

			if (SCENES.contains("x")) {
				// X : Hibashira (le pilier jaillit là où le joueur regarde)
				reset(ctx, server, false, 14.0F);
				summon(server, 0.0, 7.0);
				summon(server, 9.0, 9.0);
				summon(server, -8.0, 12.0);
				// deux cochons (avec IA : ils peuvent être déplacés) pour mesurer l'aspiration de la tornade
				server.runCommand("summon minecraft:pig " + (cx + 8.0) + " " + cy + " " + (cz + 7.0) + " {PersistenceRequired:1b}");
				server.runCommand("summon minecraft:pig " + (cx - 7.0) + " " + cy + " " + (cz + 6.0) + " {PersistenceRequired:1b}");
				logPigs(server, "avant");
				camera(ctx, cx - 5.0, cy + 2.2, cz - 2.5, cx, cy + 1.4, cz + 2.0);
				ctx.getInput().pressKey(InputConstants.KEY_X);
				ctx.waitTicks(9);
				ctx.takeScreenshot("mr_x_hibashira_concentration_t9");
				camera(ctx, cx - 24.0, cy + 7.0, cz - 10.0, cx, cy + 12.0, cz + 7.0);
				ctx.waitTicks(8);
				ctx.takeScreenshot("mr_x_hibashira_eruption_t19");
				ctx.waitTicks(9);
				ctx.takeScreenshot("mr_x_tornade_t28");
				ctx.waitTicks(8);
				ctx.takeScreenshot("mr_x_tornade_t36");
				logPigs(server, "pendant (t36)");
				camera(ctx, cx + 6.0, cy + 1.6, cz - 5.0, cx, cy + 8.0, cz + 7.0);
				ctx.waitTicks(4);
				ctx.takeScreenshot("mr_x_tornade_contre_plongee_t42");
				camera(ctx, cx - 9.0, cy + 9.0, cz - 3.0, cx, cy, cz + 7.0);
				ctx.waitTicks(2);
				ctx.takeScreenshot("mr_x_tornade_sol_aspiration_t46");
				camera(ctx, cx - 24.0, cy + 7.0, cz - 10.0, cx, cy + 12.0, cz + 7.0);
				ctx.waitTicks(16);
				ctx.takeScreenshot("mr_x_tornade_dissipation_t64");
				ctx.waitTicks(12);
				ctx.takeScreenshot("mr_x_tornade_fin_t78");
				logPigs(server, "après");
				logTargets(server, "Hibashira");
				server.runCommand("kill @e[type=minecraft:pig]");
			}

			if (SCENES.contains("c")) {
				// C : Hiken, sans puis avec Haki de l'Armement (même cible, mêmes dégâts de base)
				for (int pass = 0; pass < 2; pass++) {
					boolean haki = pass == 1;
					String tag = haki ? "haki" : "normal";
					reset(ctx, server, haki, 3.0F);
					summon(server, 0.0, 9.0);
					camera(ctx, haki ? cx - 9.0 : cx - 5.5, haki ? cy + 3.0 : cy + 2.2, haki ? cz + 2.0 : cz - 1.0, cx, cy + 1.4, haki ? cz + 10.0 : cz + 3.0);
					ctx.getInput().pressKey(InputConstants.KEY_C);
					if (!haki) {
						ctx.waitTicks(9);
						ctx.takeScreenshot("mr_c_hiken_armement_t9");
						camera(ctx, cx - 9.0, cy + 3.0, cz + 2.0, cx, cy + 1.8, cz + 10.0);
						ctx.waitTicks(4);
						ctx.takeScreenshot("mr_c_hiken_coup_t15");
						camera(ctx, cx + 3.5, cy + 2.4, cz + 19.0, cx, cy + 1.6, cz + 6.0);
						ctx.takeScreenshot("mr_c_hiken_poing_face_t17");
						camera(ctx, cx - 9.0, cy + 3.0, cz + 2.0, cx, cy + 1.8, cz + 10.0);
						ctx.takeScreenshot("mr_c_hiken_poing_t19");
						ctx.waitTicks(2);
						camera(ctx, cx - 12.0, cy + 5.0, cz + 10.0, cx, cy + 2.0, cz + 22.0);
						ctx.waitTicks(8);
						ctx.takeScreenshot("mr_c_hiken_explosion_t29");
						ctx.waitTicks(6);
						ctx.takeScreenshot("mr_c_hiken_explosion_t35");
						ctx.waitTicks(25);
						ctx.takeScreenshot("mr_c_hiken_fumee_t60");
						ctx.waitTicks(10);
					} else {
						ctx.waitTicks(80);
					}
					logTargets(server, "Hiken (" + tag + ")");
				}
			}

			if (SCENES.contains("v")) {
				// V maintenue : Dai Enkai : Entei (charge), relâchée : lancer, vol, explosion
				reset(ctx, server, false, 16.0F);
				summon(server, -2.0, 24.0);
				summon(server, 3.0, 22.0);
				camera(ctx, cx - 16.0, cy + 5.0, cz - 14.0, cx, cy + 6.0, cz + 2.0);
				ctx.getInput().holdKey(InputConstants.KEY_V);
				ctx.waitTicks(12);
				ctx.takeScreenshot("mr_v_entei_formation_t12");
				ctx.waitTicks(30);
				ctx.takeScreenshot("mr_v_entei_charge_t42");
				camera(ctx, cx + 6.0, cy + 2.0, cz + 9.0, cx, cy + 7.0, cz);
				ctx.waitTicks(40);
				ctx.takeScreenshot("mr_v_entei_charge_max_t82");
				camera(ctx, cx - 3.0, cy + 1.2, cz - 6.0, cx, cy + 6.0, cz + 2.0);
				ctx.waitTicks(4);
				ctx.takeScreenshot("mr_v_entei_dos_t86");
				camera(ctx, cx - 26.0, cy + 9.0, cz + 4.0, cx, cy + 5.0, cz + 18.0);
				int before = minepiece.noah.client.mera.MeraFx.enteiExplosions;
				ctx.getInput().releaseKey(InputConstants.KEY_V);
				ctx.waitTicks(6);
				ctx.takeScreenshot("mr_v_entei_lancer");
				// fluidité du vol : position affichée échantillonnée 10 fois par tick (comme des images à 200 i/s)
				java.util.List<net.minecraft.world.phys.Vec3> track = new java.util.ArrayList<>();
				for (int t = 0; t < 10; t++) {
					ctx.waitTicks(1);
					ctx.runOnClient(mc -> {
						long g = mc.level.getGameTime();
						for (int j = 0; j < 10; j++) {
							net.minecraft.world.phys.Vec3 p = minepiece.noah.client.mera.MeraFx.enteiSunAt(g + j / 10.0);
							if (p != null) {
								track.add(p);
							}
						}
					});
				}
				if (track.size() > 2) {
					double min = Double.MAX_VALUE, max = 0.0, sum = 0.0, jerk = 0.0;
					for (int i = 1; i < track.size(); i++) {
						double d = track.get(i).distanceTo(track.get(i - 1));
						min = Math.min(min, d);
						max = Math.max(max, d);
						sum += d;
						if (i > 1) {
							jerk = Math.max(jerk, Math.abs(d - track.get(i - 1).distanceTo(track.get(i - 2))));
						}
					}
					double avg = sum / (track.size() - 1);
					StringBuilder steps = new StringBuilder();
					for (int i = 1; i < track.size(); i++) {
						steps.append(i % 10 == 0 ? " | " : " ").append(String.format(java.util.Locale.ROOT, "%.3f", track.get(i).distanceTo(track.get(i - 1))));
					}
					System.out.println("[MeraRefonte] Entei pas :" + steps);
					System.out.printf(java.util.Locale.ROOT, "[MeraRefonte] Entei vol : %d positions, pas moyen %.3f, min %.3f, max %.3f, plus grand écart entre deux pas %.3f (%.0f %%)%n",
							track.size(), avg, min, max, jerk, 100.0 * jerk / Math.max(avg, 1.0E-6));
				} else {
					System.out.println("[MeraRefonte] Entei vol : soleil introuvable (" + track.size() + ")");
				}
				ctx.takeScreenshot("mr_v_entei_vol");
				// quatre images consécutives (un tick d'écart) : le soleil avance sans à-coups et son plasma change en douceur
				for (int k = 1; k <= 4; k++) {
					ctx.waitTicks(1);
					ctx.takeScreenshot("mr_v_entei_vol_suite_" + k);
				}
				int waited = 4;
				while (minepiece.noah.client.mera.MeraFx.enteiExplosions == before && waited < 120) {
					ctx.waitTicks(1);
					waited++;
				}
				System.out.println("[MeraRefonte] Entei : explosion " + (waited < 120 ? "après " + (16 + waited) + " ticks de vol" : "non reçue"));
				ctx.waitTicks(3);
				ctx.takeScreenshot("mr_v_entei_explosion_a");
				ctx.waitTicks(8);
				ctx.takeScreenshot("mr_v_entei_explosion_b");
				ctx.waitTicks(20);
				ctx.takeScreenshot("mr_v_entei_explosion_c");
				ctx.waitTicks(45);
				ctx.takeScreenshot("mr_v_entei_champignon");
				ctx.waitTicks(80);
				ctx.takeScreenshot("mr_v_entei_cratere");
				logTargets(server, "Entei");
			}

			if (SCENES.contains("f")) {
				// 1re personne avec la barre : les quatre vraies touches l'une après l'autre
				reset(ctx, server, false, 4.0F);
				summon(server, 0.0, 12.0);
				TestCamera.active = false;
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
				ctx.waitTicks(5);
				ctx.takeScreenshot("mr_f_barre_prete");
				ctx.getInput().pressKey(InputConstants.KEY_Z);
				ctx.waitTicks(9);
				ctx.takeScreenshot("mr_f_touche_w_higan");
				ctx.waitTicks(50);
				server.runOnServer(s -> player(s).teleportTo((ServerLevel) player(s).level(), cx, cy, cz, java.util.Set.of(), 0.0F, 14.0F, true));
				ctx.getInput().pressKey(InputConstants.KEY_X);
				ctx.waitTicks(10);
				ctx.takeScreenshot("mr_f_touche_x_concentration");
				ctx.waitTicks(10);
				ctx.takeScreenshot("mr_f_touche_x_hibashira");
				ctx.waitTicks(50);
				server.runOnServer(s -> player(s).teleportTo((ServerLevel) player(s).level(), cx, cy, cz, java.util.Set.of(), 0.0F, 3.0F, true));
				ctx.getInput().pressKey(InputConstants.KEY_C);
				ctx.waitTicks(10);
				ctx.takeScreenshot("mr_f_touche_c_armement");
				ctx.waitTicks(8);
				ctx.takeScreenshot("mr_f_touche_c_hiken");
				ctx.waitTicks(60);
				server.runOnServer(s -> player(s).teleportTo((ServerLevel) player(s).level(), cx, cy, cz, java.util.Set.of(), 0.0F, -35.0F, true));
				ctx.getInput().holdKey(InputConstants.KEY_V);
				ctx.waitTicks(60);
				ctx.takeScreenshot("mr_f_touche_v_entei");
				ctx.getInput().releaseKey(InputConstants.KEY_V);
				// vu de derrière : la traînée vient vers la caméra (elle doit rester devant le soleil)
				ctx.waitTicks(6);
				ctx.takeScreenshot("mr_f_entei_vol_1re");
				ctx.waitTicks(4);
				ctx.takeScreenshot("mr_f_recharges");
				ctx.waitTicks(80);
			}

			if (SCENES.contains("l")) {
				// les techniques du Mera touchent les autres Logia (même source de dégâts que MeraAbilities.hurt)
				summon(server, 10.0, 0.0);
				ctx.waitTicks(5);
				server.runOnServer(s -> {
					ServerPlayer p = player(s);
					ServerLevel level = (ServerLevel) p.level();
					DamageSource fire = level.damageSources().playerAttack(p);
					for (DevilFruit f : DevilFruit.values()) {
						if (!f.isLogia()) {
							continue;
						}
						FakePlayer fake = FakePlayer.get(level);
						fake.setPos(cx + 3.0, cy, cz + 3.0);   // hors de la zone protégée du village (où rien ne prend de dégâts)
						fake.setAttached(ModAttachments.FRUIT, f);
						fake.setHealth(fake.getMaxHealth());
						boolean blocked = LogiaProtection.blocks(fake, fire);
						// tous les filtres de dégâts du mod (Logia, Moku, Hie, Haki, zone protégée...) : vrai = le coup de feu touche
						boolean allowed = net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DAMAGE.invoker().allowDamage(fake, fire, 6.0F);
						// pour comparer : un coup de poing ordinaire d.un mob (physique) traverse le Logia
						Husk husk = husks(s).isEmpty() ? null : husks(s).get(0);
						boolean punch = net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DAMAGE.invoker().allowDamage(fake,
								husk == null ? level.damageSources().generic() : level.damageSources().mobAttack(husk), 6.0F);
						System.out.println("[MeraRefonte] Logia " + f.name() + " : feu du Mera bloque=" + blocked + " touche=" + allowed
								+ " | coup physique touche=" + punch);
						fake.removeAttached(ModAttachments.FRUIT);
					}
				});
			}
			TestCamera.active = false;
		}
	}

	/** Retire les bulles (« Progrès réalisé ») avant les captures (accesseur cherché par réflexion : son nom change selon les versions). */
	private static void clearToasts(net.minecraft.client.Minecraft mc) {
		for (Object o : new Object[] {mc, mc.gui}) {
			for (java.lang.reflect.Method m : o.getClass().getMethods()) {
				if (m.getParameterCount() == 0 && m.getReturnType() == net.minecraft.client.gui.components.toasts.ToastManager.class) {
					try {
						((net.minecraft.client.gui.components.toasts.ToastManager) m.invoke(o)).clear();
						return;
					} catch (ReflectiveOperationException ignored) {
						// accesseur suivant
					}
				}
			}
		}
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void camera(ClientGameTestContext ctx, double x, double y, double z, double tx, double ty, double tz) {
		TestCamera.lookAt(x, y, z, tx, ty, tz);
		ctx.runOnClient(mc -> {
			mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			clearToasts(mc);
		});
		ctx.waitTicks(2);
	}

	private static java.util.List<Husk> husks(MinecraftServer s) {
		ServerLevel level = (ServerLevel) player(s).level();
		return level.getEntitiesOfClass(Husk.class, new AABB(cx - 40, cy - 20, cz - 40, cx + 40, cy + 30, cz + 60), e -> true);
	}

	/** Distance horizontale des cochons au point visé par le Hibashira (6,5 blocs devant le joueur, regard incliné de 14°). */
	private static void logPigs(TestServerContext server, String label) {
		server.runOnServer(s -> {
			ServerLevel level = (ServerLevel) player(s).level();
			StringBuilder b = new StringBuilder("[MeraRefonte] tornade, cochons " + label + " :");
			for (net.minecraft.world.entity.LivingEntity pig : level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
					new AABB(cx - 30, cy - 5, cz - 30, cx + 30, cy + 40, cz + 40),
					e -> net.minecraft.world.entity.EntityType.getKey(e.getType()).getPath().equals("pig"))) {
				b.append(String.format(" %.1f blocs (vie %.0f)", Math.hypot(pig.getX() - cx, pig.getZ() - (cz + 6.5)), pig.getHealth()));
			}
			System.out.println(b);
		});
	}

	private static void logTargets(TestServerContext server, String label) {
		server.runOnServer(s -> {
			StringBuilder b = new StringBuilder("[MeraRefonte] " + label + " :");
			for (Husk h : husks(s)) {
				b.append(String.format(" cible %.1f/200 (z+%.1f)", h.getHealth(), h.getZ() - cz));
			}
			if (husks(s).isEmpty()) {
				b.append(" aucune cible restante (tuées)");
			}
			System.out.println(b);
		});
	}

	/** Cibles retirées, terrain refait, joueur au centre (regard vers +z, inclinaison pitch), recharges remises à zéro. */
	private static void reset(ClientGameTestContext ctx, TestServerContext server, boolean haki, float pitch) {
		server.runCommand("kill @e[type=minecraft:husk]");
		server.runCommand("kill @e[type=minecraft:item]");
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			FruitAbilities.cancelActive(p);
			buildScene((ServerLevel) p.level());
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, pitch, true);
			p.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
			p.setHealth(p.getMaxHealth());
			p.getFoodData().setFoodLevel(20);
			FruitAbilities.resetCooldowns(p);
			boolean was = HakiData.has(p, HakiData.F_ARM);
			HakiData.setFlag(p, HakiData.F_ARM, haki);
			if (was != haki) {
				p.setAttached(ModAttachments.HAKI_ARM_TIME, p.level().getGameTime() - 200);
			}
		});
		ctx.waitTicks(50);
	}

	private static void summon(TestServerContext server, double dx, double dz) {
		server.runCommand("summon minecraft:husk " + (cx + dx) + " " + cy + " " + (cz + dz)
				+ " {PersistenceRequired:1b,Silent:1b,NoAI:1b,Health:200f,attributes:[{id:\"minecraft:max_health\",base:200}]}");
	}

	/** Plaine d'herbe en hauteur (épaisse pour les cratères), un muret de pierre au fond. Refaite à chaque scène. */
	private static void buildScene(ServerLevel level) {
		int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -36; dx <= 36; dx++) {
			for (int dz = -24; dz <= 48; dz++) {
				level.setBlock(m.set(px + dx, py - 1, pz + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
				for (int y = 2; y <= 12; y++) {
					level.setBlock(m.set(px + dx, py - y, pz + dz), Blocks.DIRT.defaultBlockState(), 2);
				}
				for (int y = 0; y <= 30; y++) {
					if (!level.getBlockState(m.set(px + dx, py + y, pz + dz)).isAir()) {
						level.setBlock(m, Blocks.AIR.defaultBlockState(), 2);
					}
				}
			}
		}
		for (int dx = -6; dx <= 6; dx++) {
			for (int y = 0; y <= 3; y++) {
				level.setBlock(m.set(px + dx, py + y, pz + 26), Blocks.STONE_BRICKS.defaultBlockState(), 2);
			}
		}
	}
}
