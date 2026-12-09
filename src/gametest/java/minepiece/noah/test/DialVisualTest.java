package minepiece.noah.test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.client.ComfortConfig;
import minepiece.noah.client.dial.DialFx;
import minepiece.noah.client.dial.DialGearScreen;
import minepiece.noah.client.dial.VisionAlbumScreen;
import minepiece.noah.client.dial.VisionCapture;
import minepiece.noah.client.dial.mixin.DialScreenAccess;
import minepiece.noah.dial.DialBlocks;
import minepiece.noah.dial.DialComponents;
import minepiece.noah.dial.DialGear;
import minepiece.noah.dial.DialItems;
import minepiece.noah.dial.DialLoot;
import minepiece.noah.dial.DialRecords;
import minepiece.noah.dial.DialRuntime;
import minepiece.noah.dial.DialSource;
import minepiece.noah.dial.DialType;
import minepiece.noah.dial.Dials;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Dials de Skypiea dans le vrai jeu, sur une plateforme à Y=110 (zone céleste). Les actions sont filmées monde figé,
 * avancé tick par tick ; les relevés serveur (énergie, recharges, PV des cibles, contrecoup, distance du Jet, nuages,
 * lumière) partent dans le journal « [DialTest] ». Scènes (DIAL_SCENES, défaut : toutes) :
 * <ul>
 *   <li>c : les 12 Dials dans des cadres (modèle 3D) ; i : inventaire, infobulle et jauge ; g : bouton Dials et
 *   fenêtre d'équipement ; m : Dials en main (1re et 3e personne) et cases du HUD ;</li>
 *   <li>1 Impact (posture + coups encaissés, puis onde) ; 2 Reject (charge, coup, contrecoup, fissures) ; 3 Axe ;
 *   4 Flame ; 5 Flash ; 6 Breath (rafale, propulsion) ; 7 Jet ; 8 Milky ; 9 Heat (cuisson, aura) ;</li>
 *   <li>l : Lamp (de nuit, en main puis posée) ; t : Tone (enregistrement, écoute) ; v : Vision (photo, album) ;
 *   s : sanctuaire céleste ; k : vraies touches Y / I (Maj) ; p : actions vues à la 1re personne.</li>
 * </ul>
 * Images : DIAL_OUT (défaut : dossier dial_shots du répertoire de lancement).
 */
public class DialVisualTest implements FabricClientGameTest {
	private static double cx, cy, cz;
	private static int gx;
	private static final String SCENES = System.getenv().getOrDefault("DIAL_SCENES", "cigm123456789ltvskp");
	private static final Path OUT = Path.of(System.getenv().getOrDefault("DIAL_OUT", "dial_shots"));
	private static final int W = 1280, H = 720;
	private static TestServerContext server;
	private static ClientGameTestContext C;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		C = ctx;
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof Husk || entity instanceof ServerPlayer) {
				log(String.format(Locale.ROOT, "  dégâts t%d sur %s : %.2f reçus sur %.2f (%s)", entity.level().getGameTime(),
						entity instanceof Husk ? "cible" : "joueur", taken, base, source.getMsgId()));
			}
		});
		ctx.runOnClient(mc -> mc.options.renderDistance().set(12));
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
			server.runCommand("gamerule send_command_feedback false");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				cx = p.getBlockX() + 300.5;
				cy = 110;
				cz = p.getBlockZ() + 0.5;
				gx = (int) Math.floor(cx) - 18;
				buildScene(level);
				p.teleportTo(level, cx, cy, cz, java.util.Set.of(), 0.0F, 6.0F, true);
			});
			server.runCommand("gamemode survival @a");
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.runOnClient(mc -> {
				mc.options.fov().set(70);
				if (mc.gui.hud.isHidden()) {
					mc.gui.hud.toggle();
				}
				ComfortConfig.get().cinematics = false;
			});

			if (SCENES.contains("c")) {
				gallery(ctx);
			}
			if (SCENES.contains("i")) {
				inventory(ctx);
			}
			if (SCENES.contains("g")) {
				gear(ctx);
			}
			if (SCENES.contains("m")) {
				held(ctx);
			}
			if (SCENES.contains("1")) {
				impact(ctx);
			}
			if (SCENES.contains("2")) {
				reject(ctx);
			}
			if (SCENES.contains("3")) {
				axe(ctx);
			}
			if (SCENES.contains("4")) {
				flame(ctx);
			}
			if (SCENES.contains("5")) {
				flash(ctx);
			}
			if (SCENES.contains("6")) {
				breath(ctx);
			}
			if (SCENES.contains("7")) {
				jet(ctx);
			}
			if (SCENES.contains("9")) {
				heat(ctx);
			}
			if (SCENES.contains("l")) {
				lamp(ctx);
			}
			if (SCENES.contains("t")) {
				tone(ctx);
			}
			if (SCENES.contains("v")) {
				vision(ctx);
			}
			if (SCENES.contains("k")) {
				keys(ctx);
			}
			if (SCENES.contains("p")) {
				firstPerson(ctx);
			}
			if (SCENES.contains("8")) {
				milky(ctx);
			}
			if (SCENES.contains("s")) {
				shrine(ctx);
			}
			log("fin des scènes");
		} finally {
			TestCamera.active = false;
			TestCamera.freezeWithWorld = false;
			TestCamera.hideHud = false;
		}
	}

	// ------------------------------------------------------------------ scènes

	/** c : les 12 Dials dans des cadres, sur un mur de chêne noir (modèle 3D, présentation « fixed »). */
	private static void gallery(ClientGameTestContext ctx) {
		server.runOnServer(s -> {
			ServerLevel level = (ServerLevel) player(s).level();
			int zf = (int) Math.floor(cz) + 3;
			DialType[] all = DialType.values();
			for (int i = 0; i < all.length; i++) {
				int col = i % 6, row = i / 6;
				// vu vers +z, l'est (+x) est à gauche : colonnes posées d'est en ouest pour lire de gauche à droite
				BlockPos at = new BlockPos(gx + 2 - col, (int) cy + 2 - row, zf);
				ItemFrame f = new ItemFrame(level, at, Direction.NORTH);
				f.setItem(full(all[i]), false);
				level.addFreshEntity(f);
			}
			log("cadres posés : " + level.getEntitiesOfClass(ItemFrame.class, new AABB(gx - 8, cy - 2, cz - 2, gx + 8, cy + 6, cz + 8)).size());
		});
		ctx.waitTicks(20);
		hud(true);
		third();
		TestCamera.lookAt(gx, cy + 1.95, cz + 0.35, gx, cy + 1.95, cz + 3.5);
		ctx.waitTicks(10);
		shot(ctx, "c1_galerie_12_dials");
		TestCamera.lookAt(gx + 1.5, cy + 2.4, cz + 2.05, gx + 1.5, cy + 2.4, cz + 3.5);
		ctx.waitTicks(5);
		shot(ctx, "c2_gros_plan_impact_reject_axe");
		TestCamera.lookAt(gx - 1.0, cy + 1.4, cz + 1.6, gx - 1.0, cy + 1.4, cz + 3.5);
		ctx.waitTicks(5);
		shot(ctx, "c3_gros_plan_heat_lamp_tone_vision");
		TestCamera.active = false;
		hud(false);
	}

	/** i : les 12 Dials dans l'inventaire, puis l'infobulle (jauge, rareté, recharge) au survol. */
	private static void inventory(ClientGameTestContext ctx) {
		place(ctx, 0.0F, 6.0F);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			DialType[] all = DialType.values();
			for (int i = 0; i < all.length; i++) {
				ItemStack st = full(all[i]);
				if (i % 3 == 1) {
					Dials.set(st, Dials.data(st).withEnergy(all[i].capacity * 0.4F));
				}
				p.getInventory().setItem(9 + i, st);
			}
		});
		ctx.waitTicks(10);
		first();
		ctx.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
		ctx.waitTicks(10);
		ctx.runOnClient(mc -> mc.gui.toastManager().clear());
		ctx.waitTicks(2);
		shot(ctx, "i1_inventaire");
		hover(ctx, 1, 0);
		ctx.waitTicks(5);
		shot(ctx, "i2_infobulle_reject");
		ctx.getInput().holdShift();
		ctx.waitTicks(3);
		shot(ctx, "i2b_infobulle_reject_detail_maj");
		ctx.getInput().releaseShift();
		hover(ctx, 0, 1);
		ctx.waitTicks(5);
		shot(ctx, "i3_infobulle_lamp");
		hover(ctx, 1, 1);
		ctx.waitTicks(5);
		shot(ctx, "i4_infobulle_tone_charge_partielle");
		hover(ctx, 5, 0);
		ctx.waitTicks(5);
		shot(ctx, "i5_infobulle_breath");
		ctx.setScreen(() -> null);
		ctx.waitTicks(5);
	}

	/** g : bouton « Dials » de l'inventaire, puis la fenêtre d'équipement (deux Dials posés, l'un en recharge). */
	private static void gear(ClientGameTestContext ctx) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			ItemStack a = full(DialType.IMPACT);
			ItemStack b = full(DialType.JET);
			Dials.set(b, Dials.data(b).withEnergy(1.0F).withCooldown(p.level().getGameTime() + 140));
			DialGear.setSlots(p, DialGear.Slots.of(List.of(a, b)));
		});
		ctx.waitTicks(10);
		first();
		ctx.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
		ctx.waitTicks(10);
		shot(ctx, "g1_inventaire_bouton_dials");
		ctx.clickScreenButton("gui.minepiece.dial.open");
		ctx.waitForScreen(DialGearScreen.class);
		ctx.waitTicks(10);
		ctx.runOnClient(mc -> log("fenêtre ouverte par le bouton : " + mc.gui.screen().getClass().getSimpleName()));
		shot(ctx, "g2_fenetre_equipement");
		// fermeture comme avec Échap : le serveur referme aussi le menu (sinon la main gauche n'est plus synchronisée)
		ctx.runOnClient(mc -> mc.player.closeContainer());
		ctx.waitTicks(5);
	}

	/** m : un Dial en main à la 1re personne (cases du HUD visibles), puis le joueur vu de face (deux mains). */
	private static void held(ClientGameTestContext ctx) {
		place(ctx, 0.0F, 10.0F);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.getInventory().setSelectedSlot(0);
			p.setItemInHand(InteractionHand.MAIN_HAND, full(DialType.IMPACT));
			p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
		});
		ctx.waitTicks(20);
		first();
		hud(false);
		shot(ctx, "m1_impact_en_main_1re_personne_hud");
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.setItemInHand(InteractionHand.MAIN_HAND, full(DialType.REJECT));
			p.setItemInHand(InteractionHand.OFF_HAND, full(DialType.FLAME));
		});
		ctx.waitTicks(20);
		server.runOnServer(s -> log("main gauche côté serveur : " + player(s).getOffhandItem().getHoverName().getString()));
		ctx.runOnClient(mc -> log("main gauche côté client : " + mc.player.getOffhandItem().getHoverName().getString()));
		shot(ctx, "m2_reject_et_flame_1re_personne");
		third();
		hud(true);
		TestCamera.lookAt(cx + 0.4, cy + 1.45, cz + 2.4, cx, cy + 1.0, cz);
		ctx.waitTicks(10);
		shot(ctx, "m3_reject_et_flame_3e_personne_face");
		TestCamera.lookAt(cx - 1.25, cy + 1.05, cz + 0.9, cx - 0.35, cy + 0.75, cz + 0.1);
		ctx.waitTicks(5);
		shot(ctx, "m4_gros_plan_main");
		TestCamera.active = false;
		hud(false);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
		});
	}

	/** 1 : posture de l'Impact (deux coups de face encaissés), puis l'onde rendue sur une cible. */
	private static void impact(ClientGameTestContext ctx) {
		place(ctx, 0.0F, 6.0F);
		equip(DialType.IMPACT, 0.0F, DialType.JET);
		target(1.6);
		side();
		logState("impact avant posture");
		film(ctx, "1a_impact_posture", () -> press(DialSource.SLOT_1, false), 14, 1, t -> {
			if (t == 3 || t == 8) {
				server.runOnServer(s -> {
					ServerPlayer p = player(s);
					ServerLevel level = (ServerLevel) p.level();
					Husk h = husk(level);
					p.setInvulnerableTime(0);
					p.damageCooldownTime = 0;
					p.hurtServer(level, level.damageSources().mobAttack(h), 6.0F);
				});
			}
		});
		logState("impact après posture (2 coups de 6)");
		server.runOnServer(s -> DialRuntime.cancel(player(s)));
		place(ctx, 0.0F, 6.0F);
		equip(DialType.IMPACT, 1.0F, DialType.JET);
		target(2.4);
		side();
		film(ctx, "1b_impact_onde", () -> press(DialSource.SLOT_1, true), 16, 1, null);
		ctx.waitTicks(10);
		logTargets("impact onde");
		logState("impact après onde");
	}

	/** 2 : Reject chargé à fond : charge, coup, contrecoup sur le lanceur, puis les fissures au sol. */
	private static void reject(ClientGameTestContext ctx) {
		place(ctx, 0.0F, 6.0F);
		equip(DialType.REJECT, 1.0F, DialType.JET);
		target(2.4);
		TestCamera.lookAt(cx - 5.2, cy + 1.8, cz + 1.9, cx, cy + 0.9, cz + 1.4);
		third();
		logState("reject avant");
		film(ctx, "2_reject", () -> press(DialSource.SLOT_1, true), 30, 1, null);
		logTargets("reject juste après");
		logState("reject juste après (contrecoup attendu : 8 PV)");
		ctx.waitTicks(30);
		shot(ctx, "2z_reject_fissures_apres_1s5");
		TestCamera.active = false;
	}

	/** 3 : lame d'air de l'Axe vers une cible à 9 blocs (plan large de côté). */
	private static void axe(ClientGameTestContext ctx) {
		place(ctx, 0.0F, 4.0F);
		equip(DialType.AXE, 1.0F, DialType.JET);
		target(9.0);
		TestCamera.lookAt(cx - 2.4, cy + 2.3, cz - 3.2, cx + 0.2, cy + 1.2, cz + 5.0);
		third();
		film(ctx, "3_axe_lame", () -> press(DialSource.SLOT_1, true), 18, 1, null);
		ctx.waitTicks(10);
		logTargets("axe");
		logState("axe après");
	}

	/** 4 : jet de flammes du Flame (maintenu 1,2 s) sur une cible à 3 blocs. */
	private static void flame(ClientGameTestContext ctx) {
		place(ctx, 0.0F, 6.0F);
		equip(DialType.FLAME, 1.0F, DialType.JET);
		target(3.0);
		side();
		film(ctx, "4_flame_jet", () -> press(DialSource.SLOT_1, true), 24, 2, t -> {
			if (t == 23) {
				server.runOnServer(s -> DialRuntime.releaseHold(player(s), DialSource.SLOT_1));
			}
		});
		ctx.waitTicks(10);
		logTargets("flame");
		logState("flame après 24 ticks");
	}

	/** 5 : éclair du Flash, vu de trois quarts face ; la cible doit être aveuglée. */
	private static void flash(ClientGameTestContext ctx) {
		place(ctx, 0.0F, 6.0F);
		equip(DialType.FLASH, 1.0F, DialType.JET);
		target(3.0);
		TestCamera.lookAt(cx + 3.8, cy + 1.6, cz + 0.6, cx, cy + 1.3, cz + 1.3);
		third();
		film(ctx, "5_flash", () -> press(DialSource.SLOT_1, false), 10, 1, null);
		server.runOnServer(s -> {
			Husk h = husk((ServerLevel) player(s).level());
			log("flash : cible aveuglée " + (h != null && h.hasEffect(MobEffects.BLINDNESS)));
		});
		logState("flash après");
	}

	/** 6 : rafale du Breath (repousse la cible), puis propulsion du joueur (Maj). */
	private static void breath(ClientGameTestContext ctx) {
		place(ctx, 0.0F, 6.0F);
		equip(DialType.BREATH, 1.0F, DialType.JET);
		target(2.4);
		side();
		film(ctx, "6a_breath_rafale", () -> press(DialSource.SLOT_1, false), 12, 1, null);
		ctx.waitTicks(15);
		logTargets("breath rafale (cible poussée ?)");
		place(ctx, 0.0F, -20.0F);
		equip(DialType.BREATH, 1.0F, DialType.JET);
		TestCamera.lookAt(cx - 7.0, cy + 2.4, cz + 3.0, cx, cy + 1.6, cz + 3.0);
		third();
		film(ctx, "6b_breath_propulsion", () -> press(DialSource.SLOT_1, true), 14, 1, t -> {
			if (t % 4 == 3) {
				logState("propulsion t" + t);
			}
		});
	}

	/** 7 : élan du Jet (traînée, anneaux, images rémanentes) en plan large ; distance parcourue relevée. */
	private static void jet(ClientGameTestContext ctx) {
		place(ctx, 0.0F, 4.0F);
		equip(DialType.JET, 1.0F, DialType.BREATH);
		TestCamera.lookAt(cx - 6.0, cy + 1.8, cz + 5.0, cx, cy + 1.0, cz + 5.0);
		third();
		film(ctx, "7_jet", () -> press(DialSource.SLOT_1, false), 14, 1, null);
		ctx.waitTicks(10);
		logState("jet après (distance en z)");
	}

	/** 9 : cuisson d'un bœuf cru tenu en main, puis l'aura de chaleur (Maj). */
	private static void heat(ClientGameTestContext ctx) {
		place(ctx, 0.0F, 30.0F);
		equip(DialType.HEAT, 1.0F, DialType.JET);
		server.runOnServer(s -> player(s).setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BEEF, 3)));
		ctx.waitTicks(5);
		side();
		film(ctx, "9a_heat_cuisson", () -> press(DialSource.SLOT_1, false), 14, 2, null);
		ctx.waitTicks(5);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			log("heat cuisson : main = " + p.getMainHandItem().getHoverName().getString() + " x" + p.getMainHandItem().getCount()
					+ ", reste dans l'inventaire " + countItem(p, Items.COOKED_BEEF) + " bœuf cuit");
		});
		logState("heat après cuisson");
		server.runOnServer(s -> player(s).setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY));
		place(ctx, 0.0F, 6.0F);
		equip(DialType.HEAT, 1.0F, DialType.JET);
		TestCamera.lookAt(cx + 2.8, cy + 1.6, cz + 3.0, cx, cy + 1.0, cz);
		third();
		film(ctx, "9b_heat_aura", () -> press(DialSource.SLOT_1, true), 16, 2, null);
		ctx.waitTicks(30);
		shot(ctx, "9c_heat_aura_apres_1s5");
		logState("heat aura");
		TestCamera.active = false;
	}

	/** l : Lamp de nuit : allumée en main (fort), puis posée sur le sol (Maj + clic droit, vraies touches). */
	private static void lamp(ClientGameTestContext ctx) {
		server.runCommand("time set midnight");
		place(ctx, 0.0F, 6.0F);
		equip(DialType.FLASH, 1.0F, DialType.JET);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.setItemInHand(InteractionHand.MAIN_HAND, full(DialType.LAMP));
			DialRuntime.press(p, DialSource.MAIN_HAND, false);
			DialRuntime.press(p, DialSource.MAIN_HAND, true);
		});
		ctx.waitTicks(30);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			log(String.format(Locale.ROOT, "lamp en main : mode %d, lumière au joueur %d (bloc) ", Dials.data(p.getMainHandItem()).mode(),
					p.level().getBrightness(net.minecraft.world.level.LightLayer.BLOCK, p.blockPosition().above())));
		});
		TestCamera.lookAt(cx + 3.0, cy + 1.8, cz + 3.6, cx, cy + 1.0, cz);
		third();
		ctx.waitTicks(5);
		shot(ctx, "l1_lamp_en_main_nuit");
		TestCamera.active = false;
		first();
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, 62.0F, true);
		});
		ctx.waitTicks(10);
		ctx.getInput().holdShift();
		ctx.waitTicks(4);
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
		ctx.waitTicks(4);
		ctx.getInput().releaseShift();
		ctx.waitTicks(10);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			ServerLevel level = (ServerLevel) p.level();
			BlockPos found = null;
			for (BlockPos q : BlockPos.betweenClosed(BlockPos.containing(cx - 3, cy - 1, cz - 1), BlockPos.containing(cx + 3, cy + 2, cz + 4))) {
				if (level.getBlockState(q).is(DialBlocks.LAMP)) {
					found = q.immutable();
				}
			}
			log("lamp posée : " + (found == null ? "AUCUNE" : found + ", lumière " + level.getBlockState(found).getValue(DialBlocks.LampBlock.LIGHT))
					+ ", main = " + p.getMainHandItem().getHoverName().getString());
		});
		TestCamera.lookAt(cx - 1.6, cy + 1.3, cz + 0.2, cx, cy + 0.3, cz + 1.6);
		third();
		ctx.waitTicks(5);
		shot(ctx, "l2_lamp_posee_nuit");
		TestCamera.active = false;
		server.runCommand("time set noon");
		server.runOnServer(s -> {
			ServerLevel level = (ServerLevel) player(s).level();
			for (BlockPos q : BlockPos.betweenClosed(BlockPos.containing(cx - 3, cy - 1, cz - 1), BlockPos.containing(cx + 3, cy + 2, cz + 4))) {
				if (level.getBlockState(q).is(DialBlocks.LAMP)) {
					level.setBlock(q, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
				}
			}
			player(s).setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		});
	}

	/** t : le Tone enregistre des notes jouées autour (sons du jeu), puis les rejoue. */
	private static void tone(ClientGameTestContext ctx) {
		place(ctx, 0.0F, 6.0F);
		equip(DialType.TONE, 1.0F, DialType.JET);
		server.runOnServer(s -> press(s, DialSource.SLOT_1, true));
		float[] pitches = {0.7F, 0.8F, 0.9F, 1.05F, 1.2F, 1.4F};
		for (int i = 0; i < pitches.length; i++) {
			final float pt = pitches[i];
			server.runOnServer(s -> {
				ServerLevel level = (ServerLevel) player(s).level();
				level.playSound(null, cx + 1.5, cy + 1.0, cz + 1.5, SoundEvents.NOTE_BLOCK_HARP, SoundSource.RECORDS, 1.0F, pt);
			});
			ctx.waitTicks(5);
		}
		server.runOnServer(s -> press(s, DialSource.SLOT_1, true));
		ctx.waitTicks(5);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			DialRecords.Tone tn = DialGear.slots(p).get(0).getOrDefault(DialComponents.TONE, DialRecords.Tone.EMPTY);
			log("tone enregistré : vide " + tn.isEmpty() + ", durée " + tn.length() + " ticks");
		});
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			ItemStack st = DialGear.slots(p).get(0);
			Dials.set(st, Dials.data(st).withCooldown(0L));
			DialGear.resync(p);
		});
		ctx.waitTicks(3);
		TestCamera.lookAt(cx - 3.2, cy + 1.6, cz + 2.0, cx, cy + 1.2, cz + 0.6);
		third();
		film(ctx, "t_tone_ecoute", () -> press(DialSource.SLOT_1, false), 34, 3, null);
		TestCamera.active = false;
	}

	/** v : photo du Vision (vue du joueur, sans interface), puis l'album (Maj). */
	private static void vision(ClientGameTestContext ctx) {
		place(ctx, -40.0F, 4.0F);
		target(3.0);
		equip(DialType.VISION, 1.0F, DialType.JET);
		first();
		ctx.waitTicks(10);
		server.runOnServer(s -> press(s, DialSource.SLOT_1, false));
		ctx.waitTicks(4);
		shot(ctx, "v1_vision_declencheur");
		ctx.waitTicks(30);
		ctx.runOnClient(mc -> {
			try (var files = Files.list(VisionCapture.dir())) {
				log("vision : images locales " + files.map(f -> f.getFileName() + " (" + f.toFile().length() + " o)").toList());
			} catch (Exception e) {
				log("vision : dossier illisible " + e);
			}
		});
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			DialRecords.Vision v = DialGear.slots(p).get(0).getOrDefault(DialComponents.VISION, DialRecords.Vision.EMPTY);
			log("vision : vues enregistrées sur le Dial " + v.shots().size());
		});
		server.runOnServer(s -> press(s, DialSource.SLOT_1, true));
		ctx.waitForScreen(VisionAlbumScreen.class);
		ctx.waitTicks(10);
		shot(ctx, "v2_vision_album");
		ctx.setScreen(() -> null);
		ctx.waitTicks(5);
	}

	/** k : les vraies touches : Y (emplacement 1, Breath), Maj + I (emplacement 2, Impact : onde), I maintenue (posture). */
	private static void keys(ClientGameTestContext ctx) {
		place(ctx, 0.0F, 6.0F);
		equip(DialType.BREATH, 1.0F, DialType.IMPACT);
		first();
		ctx.waitTicks(10);
		ctx.runOnClient(mc -> log("touches : " + minepiece.noah.client.dial.DialClient.keyLabel(0) + " / "
				+ minepiece.noah.client.dial.DialClient.keyLabel(1)));
		ctx.getInput().holdKeyFor(InputConstants.KEY_Y, 2);
		ctx.runOnClient(mc -> {
			DialGear.Action a = DialGear.action(mc.player);
			log("touche Y : action côté client " + (a == null ? "aucune" : a.dialType() + " / " + a.dialAnim()));
		});
		logState("touche Y (Breath : 20 -> 15 attendu)");
		ctx.waitTicks(20);
		ctx.getInput().holdShift();
		ctx.waitTicks(4);
		ctx.getInput().holdKeyFor(InputConstants.KEY_I, 2);
		ctx.getInput().releaseShift();
		ctx.runOnClient(mc -> {
			DialGear.Action a = DialGear.action(mc.player);
			log("Maj + I : action côté client " + (a == null ? "aucune" : a.dialType() + " / " + a.dialAnim()));
		});
		ctx.waitTicks(25);
		logState("Maj + I (Impact : énergie 0, recharge 160 attendues)");
		equip(DialType.AXE, 0.0F, DialType.IMPACT);
		ctx.waitTicks(5);
		ctx.getInput().holdKey(InputConstants.KEY_Y);
		ctx.waitTicks(10);
		server.runOnServer(s -> {
			DialRuntime.Active a = DialRuntime.active(player(s));
			log("Y maintenue 10 ticks : posture " + (a == null ? "AUCUNE" : a.type + " maintenue " + a.start.hold()));
		});
		ctx.getInput().releaseKey(InputConstants.KEY_Y);
		ctx.waitTicks(4);
		server.runOnServer(s -> log("Y relâchée : action " + (DialRuntime.active(player(s)) == null ? "terminée" : "ENCORE ACTIVE")));
	}

	/** p : actions vues par le joueur (Dial d'emplacement dans la main) : jet du Flame, onde de l'Impact. */
	private static void firstPerson(ClientGameTestContext ctx) {
		place(ctx, 0.0F, 6.0F);
		equip(DialType.FLAME, 1.0F, DialType.IMPACT);
		target(3.0);
		first();
		TestCamera.hideHud = false;
		film(ctx, "p1_flame_1re_personne", () -> press(DialSource.SLOT_1, true), 16, 2, t -> {
			if (t == 15) {
				server.runOnServer(s -> DialRuntime.releaseHold(player(s), DialSource.SLOT_1));
			}
		});
		ctx.waitTicks(10);
		place(ctx, 0.0F, 6.0F);
		equip(DialType.FLAME, 1.0F, DialType.IMPACT);
		target(2.4);
		first();
		film(ctx, "p2_impact_1re_personne", () -> press(DialSource.SLOT_2, true), 12, 2, null);
	}

	/** 8 : chemin de nuage du Milky (Y=110 : zone céleste), puis le joueur marche dessus. */
	private static void milky(ClientGameTestContext ctx) {
		place(ctx, 0.0F, -22.0F);
		equip(DialType.MILKY, 1.0F, DialType.JET);
		TestCamera.lookAt(cx - 9.0, cy + 3.0, cz + 3.0, cx, cy + 2.6, cz + 6.5);
		third();
		film(ctx, "8_milky", () -> press(DialSource.SLOT_1, false), 16, 2, null);
		server.runOnServer(s -> {
			ServerLevel level = (ServerLevel) player(s).level();
			int n = 0;
			int minY = 999, maxY = -999, maxZ = -999;
			for (BlockPos q : BlockPos.betweenClosed(BlockPos.containing(cx - 4, cy - 2, cz - 2), BlockPos.containing(cx + 4, cy + 12, cz + 20))) {
				if (level.getBlockState(q).is(DialBlocks.CLOUD)) {
					n++;
					minY = Math.min(minY, q.getY());
					maxY = Math.max(maxY, q.getY());
					maxZ = Math.max(maxZ, q.getZ());
				}
			}
			log(String.format(Locale.ROOT, "milky : %d blocs de nuage, y %d..%d (sol du joueur %d), jusqu'à z+%.0f", n, minY, maxY,
					(int) cy - 1, maxZ - cz));
		});
		ctx.waitTicks(10);
		shot(ctx, "8z_milky_chemin");
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			BlockPos top = null;
			for (BlockPos q : BlockPos.betweenClosed(BlockPos.containing(cx - 4, cy - 2, cz - 2), BlockPos.containing(cx + 4, cy + 12, cz + 20))) {
				if (p.level().getBlockState(q).is(DialBlocks.CLOUD) && (top == null || q.getZ() > top.getZ())) {
					top = q.immutable();
				}
			}
			if (top != null) {
				p.teleportTo((ServerLevel) p.level(), top.getX() + 0.5, top.getY() + 1.0, top.getZ() + 0.5, java.util.Set.of(), 180.0F, 10.0F, true);
			}
		});
		ctx.waitTicks(20);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			log(String.format(Locale.ROOT, "milky : joueur sur le nuage y%+.2f, au sol %s", p.getY() - cy, p.onGround()));
		});
		shot(ctx, "8y_milky_joueur_sur_le_nuage");
		TestCamera.active = false;
	}

	/** s : sanctuaire céleste (/dial sanctuaire) posé à côté de la plateforme. */
	private static void shrine(ClientGameTestContext ctx) {
		place(ctx, 0.0F, 6.0F);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			ServerLevel level = (ServerLevel) p.level();
			BlockPos ground = BlockPos.containing(cx + 6, cy - 1, cz + 14);
			DialLoot.build(level, ground, p.getRandom());
			int chests = 0, clouds = 0;
			for (BlockPos q : BlockPos.betweenClosed(ground.offset(-6, -2, -6), ground.offset(6, 8, 6))) {
				BlockState st = level.getBlockState(q);
				if (st.is(Blocks.CHEST) || st.is(Blocks.BARREL)) {
					chests++;
				}
				if (st.is(DialBlocks.CLOUD)) {
					clouds++;
				}
			}
			log("sanctuaire : coffres " + chests + ", blocs de nuage " + clouds);
		});
		ctx.waitTicks(20);
		TestCamera.lookAt(cx + 0.5, cy + 4.0, cz + 6.0, cx + 6, cy + 0.5, cz + 14);
		third();
		ctx.waitTicks(5);
		shot(ctx, "s_sanctuaire");
		TestCamera.active = false;
	}

	// ------------------------------------------------------------------ outils

	/** Plateforme d'herbe à Y=109 (le joueur se tient à Y=110), mur de chêne noir pour les cadres. */
	private static void buildScene(ServerLevel level) {
		int x0 = (int) Math.floor(cx), z0 = (int) Math.floor(cz), y0 = (int) cy - 1;
		for (BlockPos q : BlockPos.betweenClosed(x0 - 26, y0, z0 - 10, x0 + 14, y0, z0 + 26)) {
			level.setBlock(q, Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		for (BlockPos q : BlockPos.betweenClosed(x0 - 26, y0 + 1, z0 - 10, x0 + 14, y0 + 12, z0 + 26)) {
			if (!level.getBlockState(q).isAir()) {
				level.setBlock(q, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}
		for (BlockPos q : BlockPos.betweenClosed(gx - 4, y0 + 1, z0 + 4, gx + 3, y0 + 4, z0 + 4)) {
			level.setBlock(q, Blocks.DARK_OAK_PLANKS.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
	}

	private static void film(ClientGameTestContext ctx, String name, Runnable start, int ticks, int every, IntConsumer perTick) {
		TestCamera.freezeWithWorld = true;
		TestCamera.hideHud = !name.startsWith("p");
		server.runCommand("tick freeze");
		ctx.waitTicks(3);
		start.run();
		ctx.waitTicks(3);
		Path dir = OUT.resolve(name);
		for (int t = 0; t < ticks; t++) {
			if (perTick != null) {
				perTick.accept(t);
			}
			server.runCommand("tick step 1");
			ctx.waitTicks(3);
			if (t % every == 0) {
				ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "f%03d", t)).withSize(W, H).withDestinationDir(dir)
						.disableCounterPrefix());
			}
		}
		server.runCommand("tick unfreeze");
		TestCamera.freezeWithWorld = false;
		TestCamera.hideHud = false;
		ctx.waitTicks(3);
	}

	private static void press(DialSource src, boolean shift) {
		server.runOnServer(s -> press(s, src, shift));
	}

	private static void press(MinecraftServer s, DialSource src, boolean shift) {
		ServerPlayer p = player(s);
		DialRuntime.Result r = DialRuntime.press(p, src, shift);
		DialRuntime.Active a = DialRuntime.active(p);
		log("appui " + src + (shift ? " + Maj" : "") + " (" + Dials.type(src.stack(p)) + ") : " + r
				+ (a == null ? "" : ", animation " + a.start.anim() + ", durée " + a.start.duration()));
	}

	private static ItemStack full(DialType t) {
		ItemStack s = DialItems.stack(t);
		Dials.set(s, Dials.data(s).withEnergy(t.capacity).withCooldown(0L).withTimer(0L));
		return s;
	}

	/** Emplacement 1 : `a` rempli à `fill` ; emplacement 2 : `b` plein. */
	private static void equip(DialType a, float fill, DialType b) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			ItemStack sa = full(a);
			Dials.set(sa, Dials.data(sa).withEnergy(a.capacity * fill));
			DialGear.setSlots(p, DialGear.Slots.of(List.of(sa, full(b))));
		});
	}

	private static void place(ClientGameTestContext ctx, float yaw, float pitch) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			// retirées sans mourir : ni nuage de mort, ni orbe d'expérience dans les images suivantes
			for (net.minecraft.world.entity.Entity e : ((ServerLevel) p.level()).getEntitiesOfClass(net.minecraft.world.entity.Entity.class,
					new AABB(cx - 40, cy - 20, cz - 40, cx + 40, cy + 40, cz + 60),
					e -> e instanceof Husk || e instanceof net.minecraft.world.entity.item.ItemEntity || e instanceof net.minecraft.world.entity.ExperienceOrb)) {
				e.discard();
			}
			DialRuntime.cancel(p);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), yaw, pitch, true);
			p.setDeltaMovement(Vec3.ZERO);
			p.removeAllEffects();
			p.setHealth(p.getMaxHealth());
			p.getFoodData().setFoodLevel(20);
			p.getFoodData().setSaturation(20.0F);
			p.clearFire();
		});
		ctx.waitTicks(20);
		ctx.runOnClient(mc -> {
			DialFx.clear();
			mc.particleEngine.clearParticles();
			mc.gui.toastManager().clear();
		});
	}

	/** Cible de 200 PV à `dist` blocs devant le joueur (il regarde vers +z) : ne marche pas, n'attaque pas, mais se laisse pousser. */
	private static void target(double dist) {
		server.runCommand("summon minecraft:husk " + cx + " " + cy + " " + (cz + dist)
				+ " {PersistenceRequired:1b,Silent:1b,Rotation:[180f,0f],Health:200f,attributes:[{id:\"minecraft:max_health\",base:200},"
				+ "{id:\"minecraft:movement_speed\",base:0},{id:\"minecraft:follow_range\",base:0},{id:\"minecraft:attack_damage\",base:0}]}");
	}

	private static Husk husk(ServerLevel level) {
		List<Husk> l = level.getEntitiesOfClass(Husk.class, new AABB(cx - 20, cy - 10, cz - 20, cx + 20, cy + 20, cz + 30), e -> true);
		return l.isEmpty() ? null : l.get(0);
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

	private static void logState(String label) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			long now = p.level().getGameTime();
			StringBuilder b = new StringBuilder(label + String.format(Locale.ROOT, " : PV %.1f, position x%+.2f y%+.2f z%+.2f, au sol %s",
					p.getHealth(), p.getX() - cx, p.getY() - cy, p.getZ() - cz, p.onGround()));
			for (int i = 0; i < DialGear.SLOT_COUNT; i++) {
				ItemStack st = DialGear.slots(p).get(i);
				DialType t = Dials.type(st);
				if (t != null) {
					b.append(String.format(Locale.ROOT, " | emplacement %d %s : énergie %.2f/%d, recharge %d ticks, état %s, usure %d/%d", i + 1, t.id,
							Dials.energy(st), t.capacity, Dials.cooldownLeft(st, now), Dials.state(st, now), Dials.data(st).wear(), t.durability));
				}
			}
			DialRuntime.Active a = DialRuntime.active(p);
			b.append(a == null ? " | aucune action" : " | action " + a.type + " " + a.start.anim());
			log(b.toString());
		});
	}

	private static int countItem(ServerPlayer p, net.minecraft.world.item.Item item) {
		int n = 0;
		for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
			ItemStack st = p.getInventory().getItem(i);
			if (st.is(item)) {
				n += st.getCount();
			}
		}
		return n;
	}

	/** Souris sur la case (colonne, rangée) de l'inventaire principal (rangée 0 = première rangée au-dessus de la barre). */
	private static void hover(ClientGameTestContext ctx, int col, int row) {
		double[] at = new double[2];
		ctx.runOnClient(mc -> {
			DialScreenAccess sc = (DialScreenAccess) mc.gui.screen();
			int scale = mc.getWindow().getGuiScale();
			at[0] = (sc.minepiece$dialLeftPos() + 8 + col * 18 + 8) * (double) scale;
			at[1] = (sc.minepiece$dialTopPos() + 84 + row * 18 + 8) * (double) scale;
		});
		ctx.getInput().setCursorPos(at[0], at[1]);
	}

	private static void hud(boolean hide) {
		TestCamera.hideHud = hide;
	}

	private static void third() {
		C.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
	}

	private static void first() {
		TestCamera.active = false;
		C.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
	}

	private static void side() {
		TestCamera.lookAt(cx - 4.6, cy + 1.5, cz + 1.4, cx, cy + 1.05, cz + 1.4);
		third();
	}

	private static void shot(ClientGameTestContext ctx, String name) {
		ctx.takeScreenshot(TestScreenshotOptions.of(name).withSize(W, H).withDestinationDir(OUT).disableCounterPrefix());
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void log(String s) {
		System.out.println("[DialTest] " + s);
	}
}
