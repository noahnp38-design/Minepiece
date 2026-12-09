package minepiece.noah.test;

import java.nio.file.Path;
import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.blackleg.BlackLegAttacks;
import minepiece.noah.ability.blackleg.BlackLegStyle;
import minepiece.noah.client.ComfortConfig;
import minepiece.noah.client.blackleg.BlackLegAnimator;
import minepiece.noah.client.blackleg.BlackLegClient;
import minepiece.noah.client.blackleg.BlackLegFx;
import minepiece.noah.item.ModItems;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Jambe Noire / Diable Jambe dans le vrai jeu. Les attaques sont filmées monde figé, avancé tick par tick (une image par
 * tick : vidéo à vitesse réelle à 20 i/s). Scènes (BLACKLEG_SCENES, défaut « sgpefdxPEFcG ») :
 * <ul>
 *   <li>s : parchemin en main, clic droit : style appris, logos de la page des attaques ;</li>
 *   <li>g : garde (corps animé), puis marche en avant ;</li>
 *   <li>p, e, f : Premier Hachis, Extra Hachis, Flambage Shot, plan large de côté, cible de 200 PV ;</li>
 *   <li>d : allumage de la Diable Jambe vu par le joueur (cinématique) ; x : extinction puis allumage en plan large ;</li>
 *   <li>P, E, F : les trois attaques en Diable Jambe (plan large) ; c : Flambage Shot Diable vu par le joueur ;</li>
 *   <li>G : garde en Diable Jambe, gros plan sur la jambe.</li>
 * </ul>
 * Images : BLACKLEG_OUT (défaut : dossier blackleg_shots du répertoire de lancement).
 */
public class BlackLegVisualTest implements FabricClientGameTest {
	private static double cx, cy, cz;
	private static final String SCENES = System.getenv().getOrDefault("BLACKLEG_SCENES", "sgpefdxPEFcG");
	private static final Path OUT = Path.of(System.getenv().getOrDefault("BLACKLEG_OUT", "blackleg_shots"));
	private static final int W = 1280, H = 720;
	private static TestServerContext server;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		// chaque coup reçu par une cible : tick, dégâts (relevé des coups qui touchent vraiment)
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof Husk) {
				log(String.format(Locale.ROOT, "  coup reçu t%d : %.2f PV (%s)", entity.level().getGameTime(), taken, source.getMsgId()));
			}
		});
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
				cx = p.getBlockX() + 420.5;
				cy = 110;
				cz = p.getBlockZ() + 0.5;
				buildScene(level);
				p.teleportTo(level, cx, cy, cz, java.util.Set.of(), 0.0F, 6.0F, true);
			});
			server.runCommand("gamemode survival @a");
			ctx.waitTicks(40);
			ctx.setScreen(() -> null);
			ctx.runOnClient(mc -> {
				mc.options.fov().set(70);
				if (mc.gui.hud.isHidden()) {
					mc.gui.hud.toggle();
				}
				ComfortConfig.get().cinematics = true;
			});

			// s : apprendre avec le parchemin (clic droit), en vue à la 1re personne
			reset(ctx, -12.0F);
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.getInventory().setSelectedSlot(0);
				p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.BLACK_LEG_STYLE_SCROLL));
			});
			ctx.waitTicks(10);
			if (SCENES.contains("s")) {
				shot(ctx, "s1_parchemin_en_main");
			}
			ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
			ctx.waitTicks(20);
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				log("parchemin utilisé : style appris " + BlackLegStyle.learned(p) + ", objet restant en main « "
						+ p.getMainHandItem().getHoverName().getString() + " » x" + p.getMainHandItem().getCount());
			});
			ctx.runOnClient(mc -> log("côté client : appris " + BlackLegClient.learned(mc.player) + ", page du style " + BlackLegClient.stylePage()));
			if (SCENES.contains("s")) {
				shot(ctx, "s2_style_appris");
			}

			if (SCENES.contains("g")) {
				reset(ctx, 6.0F);
				ctx.waitTicks(30);
				TestCamera.lookAt(cx - 2.6, cy + 1.7, cz + 3.6, cx, cy + 1.0, cz);
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
				ctx.waitTicks(3);
				ctx.runOnClient(mc -> log("garde : corps animé " + BlackLegAnimator.active(mc.player)));
				shot(ctx, "g1_garde");
				TestCamera.lookAt(cx - 5.0, cy + 1.6, cz + 7.0, cx, cy + 1.0, cz + 4.0);
				ctx.getInput().holdKey(o -> o.keyUp);
				for (int t = 0; t < 24; t++) {
					ctx.waitTick();
					if (t % 4 == 3) {
						shot(ctx, String.format(Locale.ROOT, "g2_marche_%02d", t));
					}
				}
				ctx.getInput().releaseKey(o -> o.keyUp);
				ctx.waitTicks(10);
				TestCamera.active = false;
			}

			if (SCENES.contains("k")) {
				// clic gauche sur une cible : coup de pied simple (droite puis gauche), une image par tick
				reset(ctx, 16.0F);
				targets(2.0);
				ctx.waitTicks(20);
				TestCamera.lookAt(cx - 3.3, cy + 1.3, cz + 1.0, cx, cy + 0.9, cz + 1.0);
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
				ctx.waitTicks(3);
				for (int k = 0; k < 2; k++) {
					ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
					final int kk = k;
					ctx.runOnClient(mc -> {
						BlackLegAnimator.Action a = BlackLegAnimator.action(mc.player);
						log("clic gauche " + kk + " : animation " + (a == null ? "aucune" : a.name) + ", visée " + mc.hitResult.getType());
					});
					for (int t = 0; t < 10; t++) {
						shot(ctx, String.format(Locale.ROOT, "k%d_coup_de_pied_%02d", k + 1, t));
						ctx.waitTick();
					}
					ctx.waitTicks(8);
				}
				logTargets("coups de pied simples");
				TestCamera.active = false;
			}

			if (SCENES.contains("m")) {
				// casser un bloc : c'est la main qui frappe (pas de coup de pied)
				reset(ctx, 2.0F);
				server.runOnServer(s -> {
					ServerLevel level = (ServerLevel) player(s).level();
					BlockPos base = BlockPos.containing(cx, cy, cz + 2.0);
					level.setBlock(base, Blocks.STONE.defaultBlockState(), 2);
					level.setBlock(base.above(), Blocks.STONE.defaultBlockState(), 2);
				});
				ctx.waitTicks(5);
				TestCamera.lookAt(cx - 3.0, cy + 1.6, cz + 0.6, cx, cy + 1.2, cz + 0.8);
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
				ctx.waitTicks(3);
				ctx.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
				for (int t = 0; t < 12; t++) {
					ctx.waitTick();
					if (t == 2) {
						ctx.runOnClient(mc -> {
							BlackLegAnimator.Action a = BlackLegAnimator.action(mc.player);
							log("minage : visée " + mc.hitResult.getType() + ", animation " + (a == null ? "aucune" : a.name)
									+ ", geste du bras " + mc.player.getSwingAnimation(0.0F));
						});
					}
					shot(ctx, String.format(Locale.ROOT, "m_minage_%02d", t));
				}
				ctx.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
				ctx.waitTicks(5);
				TestCamera.active = false;
			}

			if (SCENES.contains("h")) {
				// Haki de l'Armement avec le style affiché : il recouvre les jambes (pas les poings)
				reset(ctx, 16.0F);
				haki(true);
				ctx.waitTicks(60);
				TestCamera.lookAt(cx - 1.9, cy + 1.1, cz + 2.2, cx, cy + 0.7, cz);
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
				ctx.waitTicks(3);
				shot(ctx, "h1_haki_jambes_garde");
				targets(2.0);
				ctx.waitTicks(20);
				TestCamera.lookAt(cx - 3.3, cy + 1.3, cz + 1.0, cx, cy + 0.9, cz + 1.0);
				ctx.waitTicks(2);
				kicks(ctx, "h2_haki_coup_de_pied", 2, 8);
				logTargets("coups de pied durcis");
				// page du style quittée : le Haki revient sur les poings
				server.runOnServer(s -> BlackLegStyle.key(player(s), BlackLegStyle.SLOT_GUARD_OFF, true));
				ctx.waitTicks(6);
				TestCamera.lookAt(cx - 1.9, cy + 1.3, cz + 2.2, cx, cy + 0.9, cz);
				ctx.waitTicks(2);
				shot(ctx, "h3_haki_poings_hors_style");
				server.runOnServer(s -> BlackLegStyle.key(player(s), BlackLegStyle.SLOT_GUARD_ON, true));
				haki(false);
				ctx.waitTicks(40);
				TestCamera.active = false;
			}

			if (SCENES.contains("b")) {
				// coups de pied simples en Diable Jambe : la cible brûle
				ensureDiable(ctx);
				place(ctx, 16.0F);
				targets(2.0);
				ctx.waitTicks(20);
				TestCamera.lookAt(cx - 3.3, cy + 1.3, cz + 1.0, cx, cy + 0.9, cz + 1.0);
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
				ctx.waitTicks(3);
				kicks(ctx, "b1_diable_coup_de_pied", 2, 10);
				logTargets("coups de pied en Diable Jambe");
				ctx.waitTicks(10);
				shot(ctx, "b2_cible_en_feu");
				// Diable Jambe + Haki sur les jambes ensemble
				haki(true);
				ctx.waitTicks(60);
				TestCamera.lookAt(cx - 1.9, cy + 1.1, cz + 2.2, cx, cy + 0.7, cz);
				ctx.waitTicks(2);
				shot(ctx, "b3_diable_et_haki");
				haki(false);
				ctx.waitTicks(40);
				TestCamera.active = false;
			}

			attack(ctx, "p", "p_premier_hachis", InputConstants.KEY_Z, 7.0, 30, false);
			attack(ctx, "e", "e_extra_hachis", InputConstants.KEY_X, 3.5, 62, false);
			attack(ctx, "f", "f_flambage_shot", InputConstants.KEY_C, 5.5, 68, false);

			if (SCENES.contains("d")) {
				// allumage vu par le joueur : caméra du jeu (cinématique), départ en 1re personne
				reset(ctx, 6.0F);
				TestCamera.active = false;
				ctx.runOnClient(mc -> {
					ComfortConfig.get().cinematics = true;
					mc.options.setCameraType(CameraType.FIRST_PERSON);
				});
				ctx.waitTicks(3);
				film(ctx, "d_allumage_cinematique", InputConstants.KEY_V, 82);
				logState("après l'allumage");
			} else {
				server.runCommand("tick unfreeze");
			}

			if (SCENES.contains("x")) {
				reset(ctx, 6.0F);
				ctx.runOnClient(mc -> ComfortConfig.get().cinematics = false);
				TestCamera.lookAt(cx - 4.4, cy + 1.9, cz + 3.4, cx, cy + 1.0, cz + 0.4);
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
				ctx.waitTicks(3);
				boolean on = server.computeOnServer(s -> BlackLegStyle.diable(player(s)));
				if (on) {
					film(ctx, "x1_extinction", InputConstants.KEY_V, 28);
					resetKeepDiable(ctx);
				}
				film(ctx, "x2_allumage_large", InputConstants.KEY_V, 82);
				logState("après l'allumage (plan large)");
				TestCamera.active = false;
			}
			ensureDiable(ctx);

			attack(ctx, "P", "P_premier_hachis_diable", InputConstants.KEY_Z, 7.0, 34, true);
			attack(ctx, "E", "E_extra_hachis_diable", InputConstants.KEY_X, 3.5, 62, true);
			attack(ctx, "F", "F_flambage_shot_diable", InputConstants.KEY_C, 5.5, 72, true);

			if (SCENES.contains("c")) {
				resetKeepDiable(ctx);
				targets(5.5);
				TestCamera.active = false;
				ctx.runOnClient(mc -> {
					ComfortConfig.get().cinematics = true;
					mc.options.setCameraType(CameraType.FIRST_PERSON);
				});
				ctx.waitTicks(3);
				film(ctx, "c_flambage_diable_cinematique", InputConstants.KEY_C, 72);
				logTargets("Flambage Diable (cinématique)");
			}

			if (SCENES.contains("G")) {
				resetKeepDiable(ctx);
				ctx.waitTicks(20);
				TestCamera.lookAt(cx - 2.2, cy + 1.3, cz + 2.4, cx, cy + 0.8, cz);
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
				ctx.waitTicks(3);
				ctx.runOnClient(mc -> log(String.format(Locale.ROOT, "garde Diable : chaleur %.2f, corps animé %s",
						BlackLegAnimator.heat(mc.player, 0.0F), BlackLegAnimator.active(mc.player))));
				shot(ctx, "G1_garde_diable");
				TestCamera.lookAt(cx - 0.9, cy + 0.7, cz + 1.3, cx - 0.1, cy + 0.5, cz);
				ctx.waitTicks(2);
				shot(ctx, "G2_jambe_gros_plan");
				TestCamera.active = false;
			}
		} finally {
			TestCamera.active = false;
			TestCamera.freezeWithWorld = false;
		}
	}

	/** Une attaque en plan large de côté : cible à `dist` blocs devant, puis une image par tick. */
	private static void attack(ClientGameTestContext ctx, String scene, String name, int key, double dist, int ticks, boolean diable) {
		if (!SCENES.contains(scene)) {
			return;
		}
		if (diable) {
			resetKeepDiable(ctx);
		} else {
			reset(ctx, 6.0F);
		}
		targets(dist);
		ctx.runOnClient(mc -> ComfortConfig.get().cinematics = false);
		double side = key == InputConstants.KEY_C ? 7.5 : 5.0;
		double mid = key == InputConstants.KEY_X ? dist - 0.8 : dist * 0.55;
		TestCamera.lookAt(cx - side, cy + (key == InputConstants.KEY_C ? 2.6 : 1.6), cz + mid, cx, cy + (key == InputConstants.KEY_C ? 1.6 : 1.0), cz + mid);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.waitTicks(3);
		film(ctx, name, key, ticks);
		ctx.waitTicks(10);
		logTargets(name);
		logState(name);
		TestCamera.active = false;
		ctx.runOnClient(mc -> ComfortConfig.get().cinematics = true);
	}

	private static void log(String s) {
		System.out.println("[BlackLegTest] " + s);
	}

	/** Monde figé : appuie sur la touche, puis une image par tick pendant `ticks` ticks. */
	private static void film(ClientGameTestContext ctx, String name, int key, int ticks) {
		TestCamera.freezeWithWorld = true;
		server.runCommand("tick freeze");
		ctx.waitTicks(3);
		ctx.getInput().pressKey(key);
		ctx.waitTicks(3);
		Path dir = OUT.resolve(name);
		for (int t = 0; t < ticks; t++) {
			server.runCommand("tick step 1");
			ctx.waitTicks(3);
			if (t % 6 == 0) {
				final int tt = t;
				server.runOnServer(s -> {
					ServerPlayer p = player(s);
					log(String.format(Locale.ROOT, "%s t%03d : joueur x%+.2f y%+.2f z%+.2f (au sol %s), attaque active %s, Diable %s", name, tt,
							p.getX() - cx, p.getY() - cy, p.getZ() - cz, p.onGround(), BlackLegAttacks.active(p), BlackLegStyle.diable(p)));
				});
			}
			ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "f%04d", t)).withSize(W, H).withDestinationDir(dir)
					.disableCounterPrefix());
		}
		server.runCommand("tick unfreeze");
		TestCamera.freezeWithWorld = false;
		ctx.waitTicks(3);
	}

	/** Clics gauches (coups de pied simples), une image par tick après chaque clic. */
	private static void kicks(ClientGameTestContext ctx, String name, int count, int frames) {
		for (int k = 0; k < count; k++) {
			ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
			final int kk = k;
			ctx.runOnClient(mc -> {
				BlackLegAnimator.Action a = BlackLegAnimator.action(mc.player);
				log(name + " clic " + kk + " : animation " + (a == null ? "aucune" : a.name) + ", visée " + mc.hitResult.getType());
			});
			for (int t = 0; t < frames; t++) {
				shot(ctx, String.format(Locale.ROOT, "%s_%d_%02d", name, k + 1, t));
				ctx.waitTick();
			}
			ctx.waitTicks(8);
		}
	}

	/** Haki de l'Armement allumé / éteint (drapeau + temps de bascule, comme le fait la touche). */
	private static void haki(boolean on) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			if (on && !minepiece.noah.haki.HakiData.unlocked(p, minepiece.noah.haki.HakiData.ARM)) {
				minepiece.noah.haki.HakiData.setMastery(p, minepiece.noah.haki.HakiData.ARM, 3);
			}
			minepiece.noah.haki.HakiData.setFlag(p, minepiece.noah.haki.HakiData.F_ARM, on);
			p.setAttached(minepiece.noah.data.ModAttachments.HAKI_ARM_TIME, p.level().getGameTime());
		});
	}

	private static void shot(ClientGameTestContext ctx, String name) {
		ctx.takeScreenshot(TestScreenshotOptions.of(name).withSize(W, H).withDestinationDir(OUT).disableCounterPrefix());
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void logState(String label) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			long now = p.level().getGameTime();
			log(String.format(Locale.ROOT, "%s : attaque active %s, Diable %s, recharges %d/%d/%d/%d ticks, faim %d, position x%+.2f y%+.2f z%+.2f",
					label, BlackLegAttacks.active(p), BlackLegStyle.diable(p),
					Math.max(0L, BlackLegStyle.cooldownEnd(p, 0) - now), Math.max(0L, BlackLegStyle.cooldownEnd(p, 1) - now),
					Math.max(0L, BlackLegStyle.cooldownEnd(p, 2) - now), Math.max(0L, BlackLegStyle.cooldownEnd(p, 3) - now),
					p.getFoodData().getFoodLevel(), p.getX() - cx, p.getY() - cy, p.getZ() - cz));
		});
	}

	/** Cible de 200 PV, immobile, à `dist` blocs devant le joueur (il regarde vers +z). */
	private static void targets(double dist) {
		server.runCommand("summon minecraft:husk " + cx + " " + cy + " " + (cz + dist)
				+ " {PersistenceRequired:1b,Silent:1b,NoAI:1b,Rotation:[180f,0f],Health:200f,attributes:[{id:\"minecraft:max_health\",base:200}]}");
	}

	private static void logTargets(String label) {
		server.runOnServer(s -> {
			ServerLevel level = (ServerLevel) player(s).level();
			StringBuilder b = new StringBuilder(label + " :");
			for (Husk h : level.getEntitiesOfClass(Husk.class, new AABB(cx - 40, cy - 20, cz - 40, cx + 40, cy + 40, cz + 60), e -> true)) {
				b.append(String.format(Locale.ROOT, " cible (x%+.1f y%+.1f z%+.1f) %.1f/200 PV, en feu %s", h.getX() - cx, h.getY() - cy,
						h.getZ() - cz, h.getHealth(), h.isOnFire()));
			}
			log(b.toString());
		});
	}

	private static void reset(ClientGameTestContext ctx, float pitch) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			if (BlackLegStyle.diable(p)) {
				BlackLegStyle.key(p, BlackLegStyle.SLOT_BASE + BlackLegStyle.DIABLE, true);
			}
		});
		ctx.waitTicks(30);
		place(ctx, pitch);
	}

	private static void resetKeepDiable(ClientGameTestContext ctx) {
		place(ctx, 6.0F);
	}

	private static void place(ClientGameTestContext ctx, float pitch) {
		server.runCommand("kill @e[type=minecraft:husk]");
		server.runCommand("kill @e[type=minecraft:item]");
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			BlackLegAttacks.cancel(p);
			buildScene((ServerLevel) p.level());
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, pitch, true);
			p.setDeltaMovement(Vec3.ZERO);
			p.setHealth(p.getMaxHealth());
			p.getFoodData().setFoodLevel(20);
			p.getFoodData().setSaturation(20.0F);
			p.clearFire();
			BlackLegStyle.resetCooldowns(p);
		});
		ctx.waitTicks(30);
		ctx.runOnClient(mc -> BlackLegFx.clear());
		ctx.waitTicks(2);
	}

	/** Diable Jambe allumée (sans film) si elle ne l'est pas encore. */
	private static void ensureDiable(ClientGameTestContext ctx) {
		boolean on = server.computeOnServer(s -> BlackLegStyle.diable(player(s)));
		if (!on) {
			place(ctx, 6.0F);
			ctx.runOnClient(mc -> ComfortConfig.get().cinematics = false);
			ctx.getInput().pressKey(InputConstants.KEY_V);
			ctx.waitTicks(BlackLegStyle.ACTIVATION_TICKS + 20);
			ctx.runOnClient(mc -> ComfortConfig.get().cinematics = true);
		}
		logState("Diable Jambe prête");
	}

	/** Plaine en hauteur (herbe, plaques de pierre et de gravier), ciel dégagé, un muret au fond. Refaite à chaque scène. */
	private static void buildScene(ServerLevel level) {
		int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -24; dx <= 24; dx++) {
			for (int dz = -16; dz <= 32; dz++) {
				int h = (dx * 7 + dz * 13) & 31;
				BlockState top = h < 3 ? Blocks.STONE.defaultBlockState() : h < 5 ? Blocks.GRAVEL.defaultBlockState()
						: h == 5 ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState();
				level.setBlock(m.set(px + dx, py - 1, pz + dz), top, 2);
				for (int y = 2; y <= 4; y++) {
					level.setBlock(m.set(px + dx, py - y, pz + dz), y < 4 ? Blocks.DIRT.defaultBlockState() : Blocks.STONE.defaultBlockState(), 2);
				}
				for (int y = 0; y <= 20; y++) {
					if (!level.getBlockState(m.set(px + dx, py + y, pz + dz)).isAir()) {
						level.setBlock(m, Blocks.AIR.defaultBlockState(), 2);
					}
				}
			}
		}
		for (int dx = -8; dx <= 8; dx++) {
			for (int y = 0; y <= 3; y++) {
				level.setBlock(m.set(px + dx, py + y, pz + 26), Blocks.STONE_BRICKS.defaultBlockState(), 2);
			}
		}
	}
}
