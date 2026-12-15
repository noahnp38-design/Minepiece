package minepiece.noah.test;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.gomu.gear5.Gear5;
import minepiece.noah.ability.gomu.gear5.Gear5Config;
import minepiece.noah.client.ProfileScreen;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.haki.HakiData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.util.Mth;

/**
 * Gear 5 (éveil secret du Gomu Gomu no Mi) en jeu, de bout en bout, filmé image par image :
 * mort normale sans Haki des Rois ; menu K avant l'éveil (secret) ; coup mortel avec le Haki des Rois -> éveil de 20 s
 * (chute, silence, tambours, transformation, libération, réveil) vu par la caméra du joueur ; terrain élastique sous la
 * marche, la course, un atterrissage de 10 et 20 blocs, le super saut, une onde sur escaliers et dalles ; course sur l'eau ;
 * bouclier ; combo ; Gigant, Kaminari, Dawn Gatling, Bajrang Gun ; 1re personne et HUD ; menu K après l'éveil ; un autre
 * joueur en Gear 5 ; sortie et épuisement ; mort suivante normale ; déconnexion pendant un éveil puis reconnexion.
 * Images dans GEAR5_SHOTS_DIR (par défaut gear5_shots, dans build/run/clientGameTest) ; vérifications dans le log ([Gear5Test]).
 */
public class Gear5VisualTest implements FabricClientGameTest {
	private static final int OFFSET = 5200, W = 1600, H = 900, VW = 960, VH = 540, FRUIT_TAB = 2;
	private static final Path OUT = Path.of(System.getenv().getOrDefault("GEAR5_SHOTS_DIR", "gear5_shots"));
	private static final Map<String, Integer> FRAMES = new HashMap<>();
	private static double cx, cy, cz;
	private static TestServerContext server;
	private static volatile FakePlayer fake;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		TestSingleplayerContext sp = ctx.worldBuilder().create();
		server = sp.getServer();
		ctx.waitTicks(60);
		ctx.setScreen(() -> null);
		for (String c : new String[] {"time set noon", "weather clear", "gamerule advance_time false", "gamerule spawn_mobs false",
				"gamerule show_advancement_messages false", "gamerule show_death_messages false", "gamemode survival @a", "clear @a"}) {
			server.runCommand(c);
		}
		arena();
		place(0.0F, 0.0F);
		ctx.waitTicks(20);
		ctx.runOnClient(mc -> {
			mc.options.fov().set(70);
			mc.options.fovEffectScale().set(1.0);
		});
		ctx.getInput().resizeWindow(W, H);
		Gear5Config cfg = Gear5Config.get();
		cfg.activeSeconds = 3600;   // une seule transformation pour tout le tournage
		cfg.graphicsLevel = 2;
		tickFakePlayers();
		if ("eau".equals(System.getenv("GEAR5_ONLY"))) {
			// diagnostic rapide de la course sur l'eau (sans le scénario complet)
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.setAttached(ModAttachments.FRUIT, DevilFruit.GOMU_GOMU_NO_MI);
				HakiData.setMastery(p, HakiData.KING, 1);
			});
			server.runCommand("minepiece gear5 unlock @a");
			server.runCommand("minepiece gear5 activate @a");
			ctx.waitTicks(100);
			TestCamera.hideHud = true;
			waterRun(ctx, true);
			sp.close();
			return;
		}
		if ("attaques".equals(System.getenv("GEAR5_ONLY"))) {
			// une vidéo par attaque, image par image (sans le scénario complet)
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.setAttached(ModAttachments.FRUIT, DevilFruit.GOMU_GOMU_NO_MI);
				HakiData.setMastery(p, HakiData.KING, 1);
			});
			server.runCommand("minepiece gear5 unlock @a");
			server.runCommand("minepiece gear5 activate @a");
			ctx.waitTicks(100);
			TestCamera.hideHud = true;
			attackVideos(ctx);
			TestCamera.active = false;
			TestCamera.hideHud = false;
			sp.close();
			return;
		}

		// ---- 0. sans Haki des Rois : un coup mortel tue normalement (pas d'éveil)
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.setAttached(ModAttachments.FRUIT, DevilFruit.GOMU_GOMU_NO_MI);
			p.setAttached(ModAttachments.LEVEL, new minepiece.noah.data.PlayerLevel(40, 0));
			p.hurtServer((ServerLevel) p.level(), p.level().damageSources().generic(), 1000.0F);
			log("0 sans Haki des Rois : mort " + p.isDeadOrDying() + ", phase " + Gear5.state(p).phase());
		});
		ctx.waitTicks(10);
		shot(ctx, "0_mort_sans_haki_des_rois");
		ctx.runOnClient(mc -> mc.player.respawn());
		ctx.waitTicks(30);
		ctx.setScreen(() -> null);
		place(0.0F, 0.0F);
		ctx.waitTicks(10);

		// ---- 1. menu K avant l'éveil : le Gear 5 reste secret
		profileFruitTab(ctx, "1_menu_k_avant_eveil");

		// ---- 2. Haki des Rois débloqué, inventaire et XP : coup mortel -> éveil (rien n'est perdu)
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			HakiData.setMastery(p, HakiData.KING, 1);
			p.giveExperienceLevels(30);
		});
		server.runCommand("give @a minecraft:diamond_sword 1");
		server.runCommand("give @a minecraft:cobblestone 32");
		ctx.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(4));   // main vide (bouclier, combo)
		ctx.waitTicks(10);
		state("2 avant le coup mortel");
		TestCamera.active = false;
		TestCamera.hideHud = false;
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		place(0.0F, 0.0F);
		ctx.waitTicks(5);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			// deux coups mortels dans le même tick : un seul éveil
			p.hurtServer((ServerLevel) p.level(), p.level().damageSources().generic(), 1000.0F);
			p.setInvulnerableTime(0);
			p.hurtServer((ServerLevel) p.level(), p.level().damageSources().generic(), 1000.0F);
			log("2 coup mortel : vivant " + p.isAlive() + ", vie " + p.getHealth() + ", phase " + Gear5.state(p).phase()
					+ ", éveillé " + Gear5.save(p).awakened() + ", résurrection utilisée " + Gear5.save(p).reviveUsed());
		});
		int[] marks = {2, 30, 58, 100, 121, 124, 141, 144, 161, 164, 181, 184, 201, 204, 230, 260, 290, 300, 304, 307, 309, 315, 330, 360,
				367, 372, 380, 395};
		for (int m : marks) {
			ctx.waitFor(mc -> mc.level != null && mc.player != null && age(mc) >= m, 600);
			if (m >= 372) {
				full(ctx, "2_eveil_titres");
			} else {
				shot(ctx, "2_eveil", String.format(Locale.ROOT, "t%03d", m));
			}
			if (m == 161 || m == 304) {
				state("2 éveil t=" + m);
			}
		}
		ctx.waitTicks(60);
		state("2 après l'éveil");
		ctx.setScreen(() -> null);

		// ---- 3. terrain élastique : marche puis course, caméra de côté qui suit le joueur
		TestCamera.hideHud = true;
		place(0.0F, 0.0F);
		teleport(cx, cy, cz - 10, 0.0F, 0.0F);
		ctx.waitTicks(30);
		ctx.getInput().holdKey(o -> o.keyUp);
		for (int t = 0; t < 46; t++) {
			follow(ctx, -2.4, 0.9, 1.6, 0.1);
			ctx.waitTick();
			if (t >= 6) {
				shot(ctx, "3_marche");
			}
			if (t == 20 || t == 44) {
				terrainMap(ctx, "3 marche t=" + t);
			}
		}
		// course : on repart loin du mur (sinon le joueur s'y écrase et la caméra entre dans les briques)
		teleport(cx - 1.5, cy, cz - 14, 0.0F, 0.0F);
		ctx.waitTicks(4);
		ctx.getInput().holdKey(o -> o.keySprint);
		for (int t = 0; t < 36; t++) {
			follow(ctx, -5.0, 1.8, 0.5, 0.2);
			ctx.waitTick();
			if (t % 2 == 0) {
				shot(ctx, "4_course");
			}
			if (t == 10 || t == 30) {
				terrainMap(ctx, "4 course t=" + t);
			}
		}
		ctx.getInput().releaseKey(o -> o.keySprint);
		ctx.getInput().releaseKey(o -> o.keyUp);
		for (int t = 0; t < 14; t++) {
			follow(ctx, -5.0, 1.8, 0.5, 0.2);
			ctx.waitTick();
			shot(ctx, "4_course");   // freinage
		}
		state("3-4 marche et course");
		terrainMap(ctx, "4 après la course");
		shot(ctx, "4b_sans_reservations");
		ctx.runOnClient(mc -> minepiece.noah.client.gomu.gear5.ElasticTerrain.clear());
		ctx.waitTicks(10);
		shot(ctx, "4b_sans_reservations");
		terrainMap(ctx, "4 après effacement des réservations");
		log(ctx.computeOnClient(mc -> {
			Vec3 c = mc.gameRenderer.mainCamera().position();
			BlockPos b = BlockPos.containing(c);
			return String.format(Locale.ROOT, "4 caméra en %.2f %.2f %.2f (relatif %.2f %.2f %.2f), bloc %s", c.x, c.y, c.z, c.x - cx, c.y - cy, c.z - cz,
					mc.level.getBlockState(b));
		}));
		// sans l'élimination des sections cachées de Minecraft (diagnostic d'un trou dans le sol)
		ctx.runOnClient(mc -> {
			mc.smartCull = false;
			mc.levelRenderer.clearVisibleSections();
		});
		ctx.waitTicks(20);
		shot(ctx, "4b_sans_reservations");
		ctx.runOnClient(mc -> mc.smartCull = true);

		// ---- 5. repos : pulsation du sol toutes les 2 s, vapeur
		place(0.0F, 0.0F);
		side(ctx, cx - 3.0, cy + 1.6, cz + 3.4, cx, cy + 0.8, cz);
		ctx.waitTicks(10);
		for (int t = 0; t < 60; t += 3) {
			ctx.waitTicks(3);
			shot(ctx, "5_repos");
		}

		// ---- 6. atterrissages de 10 et 20 blocs (aucun dégât de chute), vus de côté au ras du sol
		for (int h : new int[] {10, 20}) {
			place(0.0F, 0.0F);
			side(ctx, cx - 7.5, cy + 1.2, cz, cx, cy + 0.6, cz);
			ctx.waitTicks(10);
			teleport(cx, cy + h, cz, 0.0F, 0.0F);
			ctx.waitTicks(2);
			float before = health();
			int fall = h == 10 ? 22 : 34;
			ctx.waitTicks(fall - 8);
			for (int t = 0; t < 34; t++) {
				ctx.waitTick();
				shot(ctx, "6_atterrissage_" + h);
			}
			log("6 atterrissage " + h + " blocs : vie " + before + " -> " + health());
		}

		// ---- 7. super saut : accroupi + saut maintenus 1 s, relâcher le saut
		place(0.0F, 0.0F);
		side(ctx, cx - 9.0, cy + 2.0, cz + 1.0, cx, cy + 1.5, cz);
		ctx.waitTicks(10);
		ctx.getInput().holdKey(o -> o.keyShift);
		ctx.waitTicks(2);
		ctx.getInput().holdKey(o -> o.keyJump);
		for (int t = 0; t < 22; t++) {
			ctx.waitTick();
			if (t % 3 == 0) {
				shot(ctx, "7_super_saut");
			}
		}
		ctx.getInput().releaseKey(o -> o.keyJump);
		ctx.waitTick();
		ctx.getInput().releaseKey(o -> o.keyShift);
		double top = 0.0;
		for (int t = 0; t < 70; t++) {
			follow(ctx, -14.0, 1.0, 0.0, 0.5);
			ctx.waitTick();
			top = Math.max(top, ctx.computeOnClient(mc -> mc.player.getY()) - cy);
			if (t % 2 == 0) {
				shot(ctx, "7_super_saut");
			}
		}
		log(String.format(Locale.ROOT, "7 super saut (charge ~1 s) : hauteur max %.1f blocs (attendu ~10), vie %.1f", top, health()));
		ctx.waitTicks(40);

		// ---- 8. onde de test sur escaliers, dalles et marche
		teleport(cx - 7.5, cy, cz + 8, 0.0F, 0.0F);
		side(ctx, cx - 11.5, cy + 3.5, cz + 2.0, cx - 7.5, cy, cz + 8);
		ctx.waitTicks(10);
		server.runCommand("execute as @a at @s run minepiece gear5 testwave 6 0.7");
		for (int t = 0; t < 40; t++) {
			ctx.waitTick();
			if (t % 2 == 0) {
				shot(ctx, "8_onde_escaliers_dalles");
			}
		}

		// ---- 9. course sur l'eau
		waterRun(ctx, false);

		// ---- 10. bouclier de terrain (main vide, clic droit vers le sol) et une flèche renvoyée
		place(0.0F, 35.0F);
		side(ctx, cx - 6.0, cy + 2.2, cz + 2.0, cx, cy + 1.0, cz + 2.5);
		ctx.waitTicks(10);
		ctx.getInput().holdMouse(InputConstants.MOUSE_BUTTON_RIGHT);
		for (int t = 0; t < 40; t++) {
			if (t == 12) {
				server.runCommand(String.format(Locale.ROOT, "summon minecraft:arrow %.2f %.2f %.2f {Motion:[0.0,0.05,-1.6d]}", cx, cy + 1.4, cz + 10.0));
			}
			ctx.waitTick();
			if (t % 2 == 0) {
				shot(ctx, "10_bouclier");
			}
		}
		ctx.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_RIGHT);
		for (int t = 0; t < 16; t++) {
			ctx.waitTick();
			if (t % 2 == 0) {
				shot(ctx, "10_bouclier");
			}
		}
		server.runOnServer(s -> log("10 bouclier : flèches restantes " + player(s).level().getEntitiesOfClass(
				net.minecraft.world.entity.projectile.arrow.AbstractArrow.class, new AABB(cx - 30, cy - 5, cz - 30, cx + 30, cy + 20, cz + 40)).size()
				+ ", vie " + player(s).getHealth()));

		// ---- 11. combo de 4 coups (clic gauche), le dernier fait onduler le terrain
		targets(2.6);
		place(0.0F, 5.0F);
		side(ctx, cx - 5.0, cy + 1.8, cz + 1.0, cx, cy + 1.0, cz + 1.5);
		ctx.waitTicks(10);
		for (int i = 0; i < 4; i++) {
			ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
			for (int t = 0; t < 7; t++) {
				ctx.waitTick();
				shot(ctx, "11_combo");
			}
		}
		for (int t = 0; t < 14; t++) {
			ctx.waitTick();
			shot(ctx, "11_combo");
		}
		report("11 combo");

		// ---- 12. Gigant (W/Z), Kaminari (X maintenu), Dawn Gatling (C maintenu), Bajrang Gun (V maintenu)
		ability(ctx, "12_gigant", InputConstants.KEY_Z, 0, 60, 3, cx - 16.0, cy + 6.0, cz - 6.0, cy + 5.0);
		ctx.waitTicks(Math.round((float) cfg.gigantSeconds * 20.0F) - 40);
		shot(ctx, "12_gigant");
		ability(ctx, "13_kaminari", InputConstants.KEY_X, 26, 40, 2, cx - 9.0, cy + 4.0, cz + 2.0, cy + 2.5);
		ability(ctx, "14_gatling", InputConstants.KEY_C, 50, 20, 2, cx - 6.0, cy + 2.4, cz + 2.0, cy + 1.2);
		ability(ctx, "15_bajrang", InputConstants.KEY_V, 70, 50, 3, cx - 22.0, cy + 10.0, cz - 4.0, cy + 6.0);
		server.runCommand("minepiece gear5 cooldown reset @a");

		// ---- 16. 1re personne : bras, énergie, HUD (barre blanche et or)
		TestCamera.active = false;
		TestCamera.hideHud = false;
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		targets(2.6);
		place(0.0F, 10.0F);
		ctx.waitTicks(20);
		full(ctx, "16_premiere_personne");
		for (int i = 0; i < 3; i++) {
			ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
			ctx.waitTicks(2);
			shot(ctx, "16_premiere_personne");
			ctx.waitTicks(5);
		}
		ctx.getInput().holdKey(InputConstants.KEY_C);
		ctx.waitTicks(10);
		shot(ctx, "16_premiere_personne");
		ctx.waitTicks(4);
		shot(ctx, "16_premiere_personne");
		ctx.getInput().releaseKey(InputConstants.KEY_C);
		ctx.waitTicks(30);
		server.runCommand("minepiece gear5 cooldown reset @a");

		// ---- 17. menu K après l'éveil : Hito Hito no Mi, modèle Nika
		profileFruitTab(ctx, "17_menu_k_apres_eveil");

		// ---- 18. un autre joueur (faux joueur Alex) en Gear 5, vu par le joueur : tout vient des paquets du serveur
		otherPlayer(ctx);

		// ---- 19. sortie (B) puis épuisement
		TestCamera.hideHud = false;
		place(0.0F, 0.0F);
		side(ctx, cx - 3.2, cy + 1.6, cz + 3.4, cx, cy + 0.8, cz);
		ctx.waitTicks(10);
		ctx.getInput().pressKey(InputConstants.KEY_B);
		for (int t = 0; t < 80; t++) {
			ctx.waitTick();
			if (t % 4 == 0) {
				shot(ctx, "19_sortie_epuisement");
			}
			if (t == 70) {
				state("19 épuisement");
			}
		}
		ctx.getInput().pressKey(InputConstants.KEY_B);
		ctx.waitTicks(5);
		state("19 B pendant l'épuisement (doit rester épuisé)");
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		TestCamera.active = false;
		ctx.waitTicks(5);
		shot(ctx, "19_sortie_epuisement");

		// ---- 20. mort suivante : normale (la résurrection n'existe qu'une fois)
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.hurtServer((ServerLevel) p.level(), p.level().damageSources().generic(), 1000.0F);
			log("20 second coup mortel : mort " + p.isDeadOrDying() + ", phase " + Gear5.state(p).phase());
		});
		ctx.waitTicks(20);
		shot(ctx, "20_mort_normale");
		ctx.runOnClient(mc -> mc.player.respawn());
		ctx.waitTicks(30);
		ctx.setScreen(() -> null);
		state("20 après réapparition");

		// ---- 21. déconnexion pendant un éveil, puis reconnexion : ni bloqué, ni seconde résurrection
		server.runCommand("minepiece gear5 reset @a");
		place(0.0F, 0.0F);
		ctx.waitTicks(10);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.hurtServer((ServerLevel) p.level(), p.level().damageSources().generic(), 1000.0F);
		});
		ctx.waitTicks(150);
		state("21 éveil en cours, avant la déconnexion");
		TestWorldSave save = sp.getWorldSave();
		sp.close();
		ctx.waitTicks(10);
		TestSingleplayerContext sp2 = save.open();
		server = sp2.getServer();
		ctx.waitTicks(60);
		ctx.setScreen(() -> null);
		state("21 après reconnexion");
		Vec3 a = ctx.computeOnClient(mc -> mc.player.position());
		ctx.getInput().holdKey(o -> o.keyUp);
		ctx.waitTicks(15);
		ctx.getInput().releaseKey(o -> o.keyUp);
		Vec3 b = ctx.computeOnClient(mc -> mc.player.position());
		log(String.format(Locale.ROOT, "21 après reconnexion : le joueur avance de %.2f blocs en 15 ticks", a.distanceTo(b)));
		shot(ctx, "21_reconnexion");
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.hurtServer((ServerLevel) p.level(), p.level().damageSources().generic(), 1000.0F);
			log("21 coup mortel après reconnexion : mort " + p.isDeadOrDying() + " (attendu : vrai, plus de résurrection)");
		});
		ctx.waitTicks(10);
		ctx.runOnClient(mc -> mc.player.respawn());
		ctx.waitTicks(20);
		TestCamera.active = false;
		TestCamera.hideHud = false;
		fake = null;
		for (Map.Entry<String, Integer> e : FRAMES.entrySet()) {
			log("images " + e.getKey() + " : " + e.getValue());
		}
		sp2.close();
	}

	// ================================================================== vidéos des attaques (GEAR5_ONLY=attaques)

	/** Images par tick de jeu (vidéo encodée à 20 x CLIP_SUB images/s : vitesse réelle). */
	private static final int CLIP_SUB = 2, CW = 1280, CH = 720;

	private static void attackVideos(ClientGameTestContext ctx) {
		Gear5Config cfg = Gear5Config.get();

		// combo : quatre coups, le dernier en double poing (onde de choc)
		String v = "attaque_1_combo";
		prepare(ctx, 5.0F, 2.6);
		side(ctx, cx - 3.0, cy + 1.45, cz + 1.3, cx, cy + 1.15, cz + 1.3);
		int[] f = startClip(ctx);
		film(ctx, v, 8, f);
		for (int i = 0; i < 4; i++) {
			punch(ctx);
			film(ctx, v, i < 3 ? 8 : 30, f);
		}
		endClip(ctx, v, f);

		// Gigant : il grandit, avance (chaque pas déforme le sol), frappe deux fois, puis dégonfle
		v = "attaque_2_gigant";
		double gigant = cfg.gigantSeconds;
		cfg.gigantSeconds = 5.0;
		prepare(ctx, 5.0F, 9.0, 13.0);
		side(ctx, cx - 13.0, cy + 4.5, cz + 3.0, cx, cy + 4.5, cz + 5.0);
		f = startClip(ctx);
		film(ctx, v, 8, f);
		serverAbility(0, true);
		film(ctx, v, 34, f);
		ctx.getInput().holdKey(o -> o.keyUp);
		film(ctx, v, 36, f);
		ctx.getInput().releaseKey(o -> o.keyUp);
		film(ctx, v, 4, f);
		punch(ctx);
		film(ctx, v, 8, f);
		punch(ctx);
		film(ctx, v, 48, f);
		endClip(ctx, v, f);
		cfg.gigantSeconds = gigant;

		// Kaminari : l'éclair est attrapé, chargé, lancé
		v = "attaque_3_kaminari";
		prepare(ctx, 8.0F, 8.0, 12.0);
		side(ctx, cx - 5.5, cy + 2.6, cz + 3.5, cx, cy + 2.3, cz + 5.0);
		f = startClip(ctx);
		film(ctx, v, 8, f);
		serverAbility(1, true);
		film(ctx, v, 34, f);
		serverAbility(1, false);
		film(ctx, v, 40, f);
		endClip(ctx, v, f);

		// Dawn Gatling : 3 s de rafale, puis le coup final
		v = "attaque_4_dawn_gatling";
		prepare(ctx, 8.0F, 6.0, 8.5);
		side(ctx, cx - 4.5, cy + 2.0, cz + 3.5, cx, cy + 1.4, cz + 4.2);
		f = startClip(ctx);
		film(ctx, v, 8, f);
		serverAbility(2, true);
		film(ctx, v, 60, f);
		serverAbility(2, false);
		film(ctx, v, 34, f);
		endClip(ctx, v, f);

		// Bajrang Gun : 4,5 s de charge, le poing géant tombe
		v = "attaque_5_bajrang_gun";
		prepare(ctx, 8.0F, 10.0, 13.0);
		side(ctx, cx - 16.0, cy + 6.0, cz + 1.0, cx, cy + 5.0, cz + 3.0);
		f = startClip(ctx);
		film(ctx, v, 8, f);
		serverAbility(3, true);
		film(ctx, v, 90, f);
		serverAbility(3, false);
		film(ctx, v, 60, f);
		endClip(ctx, v, f);
	}

	/** Recharges remises à zéro, technique précédente terminée, cibles neuves, joueur au centre (tourné vers +Z). */
	private static void prepare(ClientGameTestContext ctx, float pitch, double... dists) {
		for (int i = 0; i < 300 && server.computeOnServer(s -> Gear5.state(player(s)).ability()) != 0; i++) {
			ctx.waitTick();
		}
		server.runCommand("minepiece gear5 cooldown reset @a");
		targets(dists);
		place(0.0F, pitch);
		ctx.waitTicks(15);
	}

	private static void serverAbility(int slot, boolean press) {
		server.runOnServer(s -> {
			if (press) {
				minepiece.noah.ability.gomu.gear5.Gear5Abilities.press(player(s), slot);
			} else {
				minepiece.noah.ability.gomu.gear5.Gear5Abilities.release(player(s), slot);
			}
		});
	}

	/** Clic gauche sur la cible la plus proche (chemin normal : le client attaque, le serveur reçoit le paquet). */
	private static void punch(ClientGameTestContext ctx) {
		ctx.runOnClient(mc -> {
			Entity best = null;
			double bestD = Double.MAX_VALUE;
			for (Entity e : mc.level.entitiesForRendering()) {
				if (e instanceof LivingEntity le && !(e instanceof net.minecraft.world.entity.player.Player) && le.isAlive()
						&& e.distanceToSqr(mc.player) < bestD) {
					best = e;
					bestD = e.distanceToSqr(mc.player);
				}
			}
			if (best != null) {
				mc.gameMode.attack(mc.player, best);
				mc.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			}
		});
	}

	/** Le monde est figé (/tick freeze) puis avancé d'un tick par image : chaque capture prend du temps réel. */
	private static int[] startClip(ClientGameTestContext ctx) {
		TestCamera.freezeWithWorld = true;
		server.runCommand("tick freeze");
		ctx.waitTicks(3);
		return new int[] {0};
	}

	private static void endClip(ClientGameTestContext ctx, String video, int[] frame) {
		server.runCommand("tick unfreeze");
		TestCamera.freezeWithWorld = false;
		ctx.waitTicks(5);
		server.runOnServer(s -> {
			ServerLevel level = (ServerLevel) player(s).level();
			StringBuilder sb = new StringBuilder();
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(cx - 60, cy - 10, cz - 60, cx + 60, cy + 40, cz + 60),
					e -> !(e instanceof net.minecraft.world.entity.player.Player))) {
				sb.append(String.format(Locale.ROOT, " %.1f", e.getHealth()));
			}
			log(video + " : " + frame[0] + " images, vie des cibles" + sb + ", recharges " + Gear5.save(player(s)));
		});
	}

	private static void film(ClientGameTestContext ctx, String video, int ticks, int[] frame) {
		Path dir = OUT.resolve(video);
		for (int t = 0; t < ticks; t++) {
			server.runCommand("tick step 1");
			ctx.waitTicks(3);
			for (int k = 0; k < CLIP_SUB; k++) {
				ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "f%05d", frame[0]++))
						.withDeltaTicks(k / (float) CLIP_SUB).withSize(CW, CH).withDestinationDir(dir).disableCounterPrefix());
			}
		}
	}

	// ================================================================== scènes

	private static void ability(ClientGameTestContext ctx, String video, int key, int hold, int after, int every,
			double ex, double ey, double ez, double ty) {
		server.runCommand("minepiece gear5 cooldown reset @a");
		targets(8.0, 12.0);
		place(0.0F, 8.0F);
		side(ctx, ex, ey, ez, cx, ty, cz + 5.0);
		ctx.waitTicks(10);
		if (hold <= 0) {
			ctx.getInput().pressKey(key);
		} else {
			ctx.getInput().holdKey(key);
			for (int t = 0; t < hold; t++) {
				ctx.waitTick();
				if (t % (every * 2) == 0) {
					shot(ctx, video);
				}
			}
			ctx.getInput().releaseKey(key);
		}
		for (int t = 0; t < after; t++) {
			ctx.waitTick();
			if (t % every == 0) {
				shot(ctx, video);
			}
		}
		report(video);
	}

	private static void profileFruitTab(ClientGameTestContext ctx, String video) {
		ctx.setScreen(ProfileScreen::new);
		ctx.waitTicks(6);
		hover(ctx, s -> s.guiCenterOfTab(FRUIT_TAB));
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTicks(6);
		park(ctx);
		full(ctx, video);
		int max = ctx.computeOnClient(mc -> ((ProfileScreen) mc.gui.screen()).maxContentScroll());
		int page = 1;
		while (page < 10 && ctx.computeOnClient(mc -> ((ProfileScreen) mc.gui.screen()).contentScroll()) < max) {
			hover(ctx, ProfileScreen::guiCenterOfContent);
			ctx.getInput().scroll(-6);
			ctx.waitTicks(4);
			park(ctx);
			ctx.waitTicks(2);
			page++;
			full(ctx, video);
		}
		ctx.setScreen(() -> null);
		ctx.waitTicks(6);
	}

	private static void otherPlayer(ClientGameTestContext ctx) {
		UUID alex = UUID.nameUUIDFromBytes("minepiece-gear5-test-alex".getBytes());
		server.runOnServer(s -> {
			ServerPlayer real = player(s);
			ServerLevel level = (ServerLevel) real.level();
			FakePlayer f = FakePlayer.get(level, new GameProfile(alex, "Alex"));
			f.setAttached(ModAttachments.FRUIT, DevilFruit.GOMU_GOMU_NO_MI);
			f.setPos(cx + 3.0, cy, cz + 4.0);
			f.setYRot(180.0F);
			f.setYHeadRot(180.0F);
			f.yHeadRotO = 180.0F;
			f.yRotO = 180.0F;
			f.yBodyRot = 180.0F;
			f.yBodyRotO = 180.0F;
			real.connection.send(ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(f)));
			level.addNewPlayer(f);
			fake = f;
		});
		ctx.waitTicks(20);
		place(0.0F, 0.0F);
		side(ctx, cx - 1.5, cy + 1.7, cz - 0.5, cx + 3.0, cy + 0.9, cz + 4.0);
		ctx.waitTicks(5);
		shot(ctx, "18_autre_joueur");
		server.runOnServer(s -> log("18 autre joueur : activation " + Gear5.tryActivate(fake, true)));
		for (int t = 0; t < 90; t++) {
			ctx.waitTick();
			if (t % 3 == 0) {
				shot(ctx, "18_autre_joueur");
			}
		}
		server.runOnServer(s -> log("18 autre joueur : phase " + Gear5.state(fake).phase()));
		server.runOnServer(s -> {
			ServerPlayer real = player(s);
			FakePlayer f = fake;
			fake = null;
			((ServerLevel) f.level()).removePlayerImmediately(f, Entity.RemovalReason.DISCARDED);
			real.connection.send(new ClientboundPlayerInfoRemovePacket(List.of(f.getUUID())));
		});
		ctx.waitTicks(5);
	}

	/** Les faux joueurs ne sont pas dans la liste des joueurs du serveur : leur Gear 5 avance par ce tick de test. */
	private static void tickFakePlayers() {
		Method tick;
		try {
			tick = Gear5.class.getDeclaredMethod("tick", ServerPlayer.class);
			tick.setAccessible(true);
		} catch (ReflectiveOperationException e) {
			log("tick introuvable : " + e);
			return;
		}
		ServerTickEvents.END_SERVER_TICK.register(s -> {
			FakePlayer f = fake;
			if (f != null && !f.isRemoved()) {
				try {
					tick.invoke(null, f);
				} catch (ReflectiveOperationException e) {
					log("tick : " + e);
				}
			}
		});
	}

	// ================================================================== décor

	private static void arena() {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			ServerLevel level = (ServerLevel) p.level();
			int x = p.getBlockX() + OFFSET, z = p.getBlockZ();
			for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) level.getChunk((x >> 4) + dx, (z >> 4) + dz);
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			for (int dx = -34; dx <= 34; dx++)
				for (int dz = -30; dz <= 40; dz++) {
					for (int dy = 0; dy < 40; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), 2);
					for (int dy = -4; dy < 0; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz),
							dy == -1 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.DIRT.defaultBlockState(), 2);
				}
			// mur (course murale, rebond)
			for (int dx = -20; dx <= 20; dx++) for (int dy = 0; dy < 12; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + 26),
					Blocks.STONE_BRICKS.defaultBlockState(), 2);
			// bassin (course sur l'eau)
			for (int dx = 7; dx <= 12; dx++) for (int dz = -4; dz <= 16; dz++) for (int dy = -3; dy < 0; dy++)
				level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.WATER.defaultBlockState(), 2);
			// escaliers, dalles et une marche (surfaces non pleines)
			for (int dx = -11; dx <= -4; dx++) {
				level.setBlock(new BlockPos(x + dx, y, z + 5), Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING,
						net.minecraft.core.Direction.SOUTH), 2);
				level.setBlock(new BlockPos(x + dx, y, z + 6), Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM), 2);
				level.setBlock(new BlockPos(x + dx, y, z + 7), Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM), 2);
				level.setBlock(new BlockPos(x + dx, y, z + 10), Blocks.STONE.defaultBlockState(), 2);
				level.setBlock(new BlockPos(x + dx, y, z + 11), Blocks.STONE.defaultBlockState(), 2);
			}
			cx = x + 0.5;
			cy = y;
			cz = z + 0.5;
		});
	}

	private static void targets(double... dists) {
		server.runOnServer(s -> {
			ServerLevel level = (ServerLevel) player(s).level();
			for (var e : level.getEntitiesOfClass(Entity.class, new AABB(cx - 60, cy - 10, cz - 60, cx + 60, cy + 40, cz + 60),
					e -> e instanceof LivingEntity && !(e instanceof net.minecraft.world.entity.player.Player))) {
				e.discard();
			}
		});
		for (double d : dists) {
			server.runCommand(String.format(Locale.ROOT,
					"summon minecraft:vindicator %.2f %.2f %.2f {NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[180f,0f],"
							+ "attributes:[{id:\"minecraft:max_health\",base:500}],Health:500f}", cx, cy, cz + d));
		}
	}

	// ================================================================== tournage

	private static void shot(ClientGameTestContext ctx, String video) {
		int n = FRAMES.merge(video, 1, Integer::sum) - 1;
		shot(ctx, video, String.format(Locale.ROOT, "f%04d", n));
	}

	private static void shot(ClientGameTestContext ctx, String video, String name) {
		FRAMES.merge(video + "#", 1, Integer::sum);
		ctx.takeScreenshot(TestScreenshotOptions.of(name).withSize(VW, VH).withDestinationDir(OUT.resolve(video)).disableCounterPrefix());
	}

	/** Capture à la taille de la fenêtre (menus : l'interface est mise en page pour la fenêtre entière). */
	private static void full(ClientGameTestContext ctx, String video) {
		int n = FRAMES.merge(video, 1, Integer::sum) - 1;
		ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "f%04d", n)).withDestinationDir(OUT.resolve(video)).disableCounterPrefix());
	}

	/** Caméra fixe (le joueur est dessiné en 3e personne). */
	private static void side(ClientGameTestContext ctx, double ex, double ey, double ez, double tx, double ty, double tz) {
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		aim(ex, ey, ez, tx, ty, tz);
		ctx.waitTicks(2);
	}

	/** Caméra en (ex, ey, ez) vers (tx, ty, tz) (placée après le recul de la vue 3e personne : position exacte). */
	private static void aim(double ex, double ey, double ez, double tx, double ty, double tz) {
		TestCamera.lookAt(ex, ey, ez, tx, ty, tz);
	}

	/** Caméra qui suit le joueur local, décalée de (dx, dy, dz). */
	private static void follow(ClientGameTestContext ctx, double dx, double dy, double dz, double ty) {
		Vec3 p = ctx.computeOnClient(mc -> {
			mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			return mc.player.position();
		});
		aim(p.x + dx, p.y + dy, p.z + dz, p.x, p.y + ty, p.z + dz * 0.4);
	}

	private static void place(float yaw, float pitch) {
		teleport(cx, cy, cz, yaw, pitch);
	}

	private static void teleport(double x, double y, double z, float yaw, float pitch) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), x, y, z, Set.of(), yaw, pitch, true);
			p.setYHeadRot(yaw);
			p.setDeltaMovement(0, 0, 0);
			p.resetFallDistance();
		});
	}

	private static void waterRun(ClientGameTestContext ctx, boolean verbose) {
		teleport(cx + 9.5, cy, cz - 12, 0.0F, 0.0F);

		ctx.waitTicks(10);
		ctx.getInput().holdKey(o -> o.keyUp);
		ctx.getInput().holdKey(o -> o.keySprint);
		double minY = 99.0;
		for (int t = 0; t < 40; t++) {
			follow(ctx, -5.0, 1.6, 1.0, 0.0);
			ctx.waitTick();
			Vec3 pos = ctx.computeOnClient(mc -> mc.player.position());
			if (verbose) {
				final int tt = t;
				log(ctx.computeOnClient(mc -> {
					var pl = mc.player;
					Vec3 v = pl.getDeltaMovement();
					var water = net.minecraft.world.level.material.Fluids.WATER.defaultFluidState();
					return String.format(Locale.ROOT, "eau t=%d z%+.2f y%+.3f vh %.3f sprint %s sol %s dansEau %s actif %s porte %s faim %d",
							tt, pl.getZ() - cz, pl.getY() - cy, Math.sqrt(v.x * v.x + v.z * v.z), pl.isSprinting(), pl.onGround(), pl.isInWater(),
							Gear5.active(pl), minepiece.noah.ability.gomu.gear5.Gear5Movement.canRunOnWater(pl, water),
							pl.getFoodData().getFoodLevel());
				}));
			}
			if (pos.z > cz - 4 && pos.z < cz + 15) {
				minY = Math.min(minY, pos.y - cy);
			}
			if (t % 2 == 0) {
				shot(ctx, "9_course_sur_l_eau");
			}
		}
		ctx.getInput().releaseKey(o -> o.keySprint);
		ctx.getInput().releaseKey(o -> o.keyUp);
		log(String.format(Locale.ROOT, "9 course sur l'eau : hauteur minimale au-dessus de l'eau %.2f (surface de l'eau = -0.11)", minY));
	}

	/** Âge de la phase du Gear 5 du joueur local, tel que le client le voit. */
	private static long age(net.minecraft.client.Minecraft mc) {
		return mc.level.getGameTime() - Gear5.state(mc.player).phaseStart();
	}

	private static void terrainMap(ClientGameTestContext ctx, String label) {
		String map = ctx.computeOnClient(mc -> minepiece.noah.client.gomu.gear5.ElasticTerrain.debugMap(mc.player.getBlockX(),
				Mth.floor(cy) - 1, mc.player.getBlockZ(), 12));
		log(label + " (joueur au centre) :\n" + map);
	}

	private static float health() {
		float[] h = new float[1];
		server.runOnServer(s -> h[0] = player(s).getHealth());
		return h[0];
	}

	private static void state(String label) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			var st = Gear5.state(p);
			var sv = Gear5.save(p);
			int items = 0;
			for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
				items += p.getInventory().getItem(i).getCount();
			}
			long now = p.level().getGameTime();
			log(String.format(Locale.ROOT, "%s : phase %d (âge %d, fin dans %d), vivant %s, vie %.1f/%.1f, éveillé %s, résurrection utilisée %s,"
							+ " recharge %d s, épuisement %d s, niveau XP %d, objets %d, vitesse %.3f, lenteur %s, faiblesse %s, y %+.2f",
					label, st.phase(), now - st.phaseStart(), st.phaseEnd() - now, p.isAlive(), p.getHealth(), p.getMaxHealth(), sv.awakened(),
					sv.reviveUsed(), Math.max(0, sv.cooldownEnd() - now) / 20, Math.max(0, sv.exhaustEnd() - now) / 20, p.experienceLevel, items,
					p.getAttributeValue(Attributes.MOVEMENT_SPEED), p.hasEffect(net.minecraft.world.effect.MobEffects.SLOWNESS),
					p.hasEffect(net.minecraft.world.effect.MobEffects.WEAKNESS), p.getY() - cy));
		});
	}

	private static void report(String name) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			StringBuilder sb = new StringBuilder(name + " : vie des cibles =");
			for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, new AABB(cx - 60, cy - 10, cz - 60, cx + 60, cy + 40, cz + 60),
					e -> !(e instanceof net.minecraft.world.entity.player.Player))) {
				sb.append(String.format(Locale.ROOT, " %.1f", e.getHealth()));
			}
			var st = Gear5.state(p);
			sb.append(String.format(Locale.ROOT, " | phase %d, technique %d, recharges %d/%d/%d/%d s", st.phase(), st.ability(),
					cd(p, 0), cd(p, 1), cd(p, 2), cd(p, 3)));
			log(sb.toString());
		});
	}

	private static long cd(ServerPlayer p, int slot) {
		return Math.max(0, Gear5.save(p).abilityCd(slot) - p.level().getGameTime()) / 20;
	}

	private static void hover(ClientGameTestContext ctx, java.util.function.Function<ProfileScreen, double[]> where) {
		double[] p = ctx.computeOnClient(mc -> {
			double[] g = where.apply((ProfileScreen) mc.gui.screen());
			double k = mc.getWindow().getGuiScale();
			return new double[] {g[0] * k, g[1] * k};
		});
		ctx.getInput().setCursorPos(p[0], p[1]);
	}

	private static void park(ClientGameTestContext ctx) {
		int[] size = ctx.computeOnClient(mc -> new int[] {mc.getWindow().getWidth(), mc.getWindow().getHeight()});
		ctx.getInput().setCursorPos(size[0] * 0.02, size[1] * 0.5);
	}

	private static void log(String msg) {
		System.out.println("[Gear5Test] " + msg);
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
