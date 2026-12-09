package minepiece.noah.test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.client.ComfortConfig;
import minepiece.noah.client.cinematic.CinematicCamera;
import minepiece.noah.data.CombatStyle;
import minepiece.noah.data.Faction;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.data.PlayerProfile;
import minepiece.noah.data.Race;
import minepiece.noah.haki.HakiData;
import minepiece.noah.item.ModItems;
import minepiece.noah.sword.SwordData;
import minepiece.noah.sword.SwordGear;
import minepiece.noah.sword.SwordStyle;
import minepiece.noah.sword.SwordTechniques;
import minepiece.noah.sword.tech.SwordSkills;
import minepiece.noah.sword.tech.SwordTechs;
import minepiece.noah.sword.tech.TechDef;
import minepiece.noah.sword.tech.TechRunner;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * Santoryu Ogi : Sanzen Sekai en jeu (vraies images). Le monde est figé et avancé tick par tick.
 * <ol>
 *  <li>cine : lancé par la vraie touche W, vue à la première personne : la cinématique exportée de Blender pilote la
 *      caméra ; une image tous les 2 ticks ; démarrage / arrêt de la cinématique, caméra et fov rendus, distance
 *      parcourue, dégâts des cibles (une seule application chacune, comparée au calcul attendu) ;</li>
 *  <li>cote / face : cinématiques désactivées (/confort), caméra fixe de côté puis de face, corps dessiné ;</li>
 *  <li>armement : Haki de l'Armement actif (lames noires, effets noirs et rouges) ;</li>
 *  <li>rois : Haki des Rois (imprégnation) : éclairs et halos ;</li>
 *  <li>interruptions : changement de dimension au tick 40, puis mort au tick 45 : technique et cinématique arrêtées,
 *      caméra rendue.</li>
 * </ol>
 * Images dans SANZEN_DIR (par défaut sanzen_sekai, dans build/run/clientGameTest). Log : lignes [Sanzen].
 */
public class SanzenSekaiTest implements FabricClientGameTest {
	private static final int OFFSET = 6800, W = 1280, H = 720;
	private static final Path OUT = Path.of(System.getenv().getOrDefault("SANZEN_DIR", "sanzen_sekai"));
	private static double cx, cy, cz;
	private static TestServerContext server;

	/** Cibles (husks immobiles, 200 PV) : dans le couloir de la charge (largeur 2 de part et d'autre) ou hors de portée. */
	private static final double[][] TARGETS = {{0, 3.5}, {1.2, 6}, {-1.2, 8}, {2.0, 10}, {3.6, 6}};

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamerule show_advancement_messages false");
			server.runCommand("gamerule immediate_respawn true");
			server.runCommand("gamemode survival @a");
			server.runCommand("clear @a");
			server.runCommand("effect give @a resistance infinite 4 true");
			server.runCommand("effect give @a saturation infinite 20 true");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				int x = p.getBlockX() + OFFSET, z = p.getBlockZ();
				for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 4; dz++) level.getChunk((x >> 4) + dx, (z >> 4) + dz);
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				for (int dx = -14; dx <= 14; dx++)
					for (int dz = -10; dz <= 40; dz++) {
						for (int dy = 0; dy < 12; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), 2);
						for (int dy = -2; dy < 0; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
					}
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				p.setAttached(ModAttachments.PROFILE, new PlayerProfile(Race.HUMAN, Faction.PIRATE, CombatStyle.SWORDSMAN));
				SwordGear.sheatheNow(p);
				SwordGear.setSlots(p, SwordData.Slots.of(List.of(new ItemStack(ModItems.ENMA), new ItemStack(ModItems.SANDAI_KITETSU),
						new ItemStack(ModItems.WADO_ICHIMONJI))));
				SwordGear.setMastery(p, SwordGear.mastery(p).select(SwordStyle.SANTORYU));
			});
			server.runCommand("sabres apprendre tout @p");
			server.runCommand("sabres maitrise santoryu 100 @p");
			server.runCommand("sabres equiper santoryu 1 sanzen_sekai @p");
			place();
			ctx.waitTicks(20);
			ctx.runOnClient(mc -> {
				mc.options.fov().set(70);
				mc.options.fovEffectScale().set(0.0);
				mc.options.setCameraType(CameraType.FIRST_PERSON);
				ComfortConfig.get().cinematics = true;
			});
			ctx.getInput().resizeWindow(W, H);
			TestCamera.active = false;
			TestCamera.hideHud = false;
			fiche();
			cinematic(ctx);
			ctx.runOnClient(mc -> ComfortConfig.get().cinematics = false);
			// de côté : toute la technique ; ticks des rendus Blender (images 30, 60, 100, 130, 162, 180) compris
			outside(ctx, "cote", 0, new double[] {7.5, 2.3, 5.0, 0, 1.1, 5.5},
					new int[] {0, 10, 16, 20, 26, 30, 33, 37, 40, 43, 46, 49, 51, 52, 53, 54, 55, 56, 58, 60, 64, 70});
			// de face, au ras des lames, pendant le moulinet sur place
			outside(ctx, "face", 0, new double[] {1.4, 1.7, 3.6, 0, 1.3, 0.3}, new int[] {10, 14, 18, 22, 26, 30, 33, 36});
			// trois quarts arrière, plus large : la triple coupe et l'onde
			outside(ctx, "coupe", 0, new double[] {-5.0, 3.2, 4.0, 0, 1.2, 11.0}, new int[] {50, 52, 53, 54, 55, 56, 57, 58, 60, 63, 66});
			outside(ctx, "armement", HakiData.F_ARM, new double[] {7.5, 2.3, 5.0, 0, 1.1, 5.5}, new int[] {20, 33, 43, 51, 54, 56, 60});
			outside(ctx, "rois", HakiData.F_INFUSE, new double[] {7.5, 2.3, 5.0, 0, 1.1, 5.5}, new int[] {30, 34, 36, 44, 54, 55, 56, 60});
			ctx.runOnClient(mc -> ComfortConfig.get().cinematics = true);
			interruptions(ctx);
		}
	}

	/** Valeurs de la fiche chargée (et réglages du serveur appliqués). */
	private static void fiche() {
		server.runOnServer(s -> {
			TechDef d = SwordTechs.get("sanzen_sekai");
			TechDef.Move dash = d.moves().stream().filter(m -> m.type() == TechDef.MoveType.DASH).findFirst().orElse(null);
			float sum = 0;
			if (dash != null) for (int t = 0; t <= d.duration(); t++) sum += dash.step(t);
			log("fiche : niveau %d, dégâts %.2f, recharge %d ticks (%.0f s), endurance %.0f, durée %d ticks, coups %d (tick %d), course %s blocs (profil Blender : %s, somme des pas %.3f)",
					d.level(), d.damage(), d.cooldown(), d.cooldown() / 20.0, d.stamina(), d.duration(), d.hits().size(), d.hits().get(0).tick(),
					dash == null ? "?" : String.valueOf(dash.distance()), dash != null && dash.profile() != null, sum);
		});
	}

	// ------------------------------------------------------------------ 1. cinématique

	private static void cinematic(ClientGameTestContext ctx) {
		prepare(ctx, 0);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		ctx.waitTicks(6);
		TestCamera.freezeWithWorld = true;
		server.runCommand("tick freeze");
		ctx.waitTicks(3);
		shot(ctx, "cine/t00");
		float stamina0 = server.computeOnServer(s -> SwordSkills.stamina(player(s)));
		ctx.getInput().holdKeyFor(InputConstants.KEY_Z, 2);
		ctx.waitTicks(2);
		int started = -1, stopped = -1;
		for (int t = 1; t <= 80; t++) {
			server.runCommand("tick step 1");
			ctx.waitTicks(3);
			boolean cin = ctx.computeOnClient(mc -> CinematicCamera.active());
			if (cin && started < 0) started = t;
			if (!cin && started >= 0 && stopped < 0) stopped = t;
			if (t % 2 == 0 || t == 33 || t == 43 || t == 53 || (started >= 0 && stopped == t)) {
				shot(ctx, String.format(Locale.ROOT, "cine/t%02d%s", t, cin ? "" : "_joueur"));
			}
			if (t == 2) {
				server.runOnServer(s -> log("tick 2 : endurance %.0f -> %.0f juste après le lancement (attendu -60)", stamina0, SwordSkills.stamina(player(s))));
			}
			if (t == 20 || t == 45) {
				final int tt = t;
				server.runOnServer(s -> log("tick %d : joueur à %.2f bloc(s) du départ", tt, Math.hypot(player(s).getX() - cx, player(s).getZ() - cz)));
			}
			if (stopped >= 0 && t >= stopped + 4) break;
		}
		server.runCommand("tick unfreeze");
		TestCamera.freezeWithWorld = false;
		ctx.waitTicks(20);
		final int st = started, sp = stopped;
		String view = ctx.computeOnClient(mc -> mc.options.getCameraType() + ", fov " + mc.options.fov().get() + ", cinématique active " + CinematicCamera.active()
				+ "");
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			float expected = SwordTechniques.damage(SwordGear.slots(p).held(3), SwordTechs.get("sanzen_sekai").damage())
					* (1.0F + SwordSkills.DAMAGE_PER_LEVEL * (SwordSkills.level(p, SwordStyle.SANTORYU) - 1));
			StringBuilder dmg = new StringBuilder();
			for (LivingEntity e : targetList(s)) {
				dmg.append(String.format(Locale.ROOT, " [x %+.1f z %.1f : %.1f]", e.getX() - cx, e.getZ() - cz, 200 - e.getHealth()));
			}
			log("cinématique : démarrée au tick %d, arrêtée au tick %d ; vue ensuite : %s", st, sp, view);
			log("charge : joueur déplacé de %.2f bloc(s) (attendu ~12) ; endurance %.0f -> %.0f ; recharge restante %.1f s",
					Math.hypot(p.getX() - cx, p.getZ() - cz), stamina0, SwordSkills.stamina(p), TechRunner.remaining(p, "sanzen_sekai") / 20.0);
			log("dégâts attendus d'UNE frappe (sans Haki) : %.1f ; dégâts des cibles :%s", expected, dmg);
		});
		ctx.waitTicks(10);
	}

	// ------------------------------------------------------------------ 2-4. vues extérieures

	private static void outside(ClientGameTestContext ctx, String name, int hakiFlag, double[] cam, int[] ticks) {
		prepare(ctx, hakiFlag);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		TestCamera.lookAt(cx + cam[0], cy + cam[1], cz + cam[2], cx + cam[3], cy + cam[4], cz + cam[5]);
		TestCamera.hideHud = true;
		ctx.waitTicks(4);
		TestCamera.freezeWithWorld = true;
		server.runCommand("tick freeze");
		ctx.waitTicks(3);
		boolean ok = server.computeOnServer(s -> TechRunner.start(player(s), SwordTechs.get("sanzen_sekai")));
		int last = ticks[ticks.length - 1];
		int k = 0;
		if (ticks[0] == 0) {
			shot(ctx, name + "/t00");
			k = 1;
		}
		for (int t = 1; t <= last; t++) {
			server.runCommand("tick step 1");
			ctx.waitTicks(3);
			if (k < ticks.length && ticks[k] == t) {
				shot(ctx, String.format(Locale.ROOT, "%s/t%02d", name, t));
				k++;
			}
		}
		server.runCommand("tick unfreeze");
		TestCamera.freezeWithWorld = false;
		TestCamera.active = false;
		TestCamera.hideHud = false;
		ctx.waitTicks(30);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			StringBuilder dmg = new StringBuilder();
			for (LivingEntity e : targetList(s)) dmg.append(String.format(Locale.ROOT, " %.1f", 200 - e.getHealth()));
			log("%s : lancée %s, Haki %s ; déplacé de %.2f bloc(s) ; dégâts des cibles%s", name, ok, HakiData.flags(p), Math.hypot(p.getX() - cx, p.getZ() - cz), dmg);
			if (hakiFlag != 0) HakiData.setFlag(p, hakiFlag, false);
		});
		ctx.waitTicks(10);
	}

	// ------------------------------------------------------------------ 5. interruptions

	private static void interruptions(ClientGameTestContext ctx) {
		// changement de dimension au tick 40 (pendant la charge)
		prepare(ctx, 0);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		ctx.waitTicks(6);
		boolean ok = server.computeOnServer(s -> TechRunner.start(player(s), SwordTechs.get("sanzen_sekai")));
		ctx.waitTicks(40);
		boolean cinBefore = ctx.computeOnClient(mc -> CinematicCamera.active());
		server.runCommand("execute in minecraft:the_nether run tp @p 0 120 0");
		ctx.waitTicks(20);
		boolean running = server.computeOnServer(s -> TechRunner.running(player(s)));
		String view = ctx.computeOnClient(mc -> mc.options.getCameraType() + ", cinématique active " + CinematicCamera.active());
		shot(ctx, "interruption/dimension");
		log("dimension : lancée %s ; cinématique avant le tp %s ; technique encore en cours après %s (attendu false) ; vue %s", ok, cinBefore, running, view);
		server.runCommand("execute in minecraft:overworld run tp @p " + cx + " " + cy + " " + cz);
		ctx.waitTicks(40);

		// mort au tick 45
		prepare(ctx, 0);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		ctx.waitTicks(6);
		ok = server.computeOnServer(s -> TechRunner.start(player(s), SwordTechs.get("sanzen_sekai")));
		ctx.waitTicks(45);
		cinBefore = ctx.computeOnClient(mc -> CinematicCamera.active());
		server.runCommand("kill @p");
		ctx.waitTicks(20);
		running = server.computeOnServer(s -> TechRunner.running(player(s)));
		view = ctx.computeOnClient(mc -> mc.options.getCameraType() + ", cinématique active " + CinematicCamera.active() + ", fov " + mc.options.fov().get());
		shot(ctx, "interruption/mort");
		log("mort : lancée %s ; cinématique avant %s ; technique encore en cours après %s (attendu false) ; vue %s", ok, cinBefore, running, view);
	}

	// ------------------------------------------------------------------ outils

	/** Sabres sortis, recharge et endurance remises, cibles neuves, joueur au départ ; Haki éventuel. */
	private static void prepare(ClientGameTestContext ctx, int hakiFlag) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			SwordGear.sheatheNow(p);
			TechRunner.resetCooldowns(p);
			if (hakiFlag == HakiData.F_ARM) {
				// sinon HakiManager coupe l'Armement aussitôt (pas éveillé) ; revêtement déjà stabilisé
				HakiData.setMastery(p, HakiData.ARM, 3);
				p.setAttached(ModAttachments.HAKI_ARM_TIME, p.level().getGameTime() - 400);
			}
			if (hakiFlag != 0) HakiData.setFlag(p, hakiFlag, true);
		});
		server.runCommand("sabres recharger @p");
		place();
		targets();
		server.runOnServer(s -> SwordGear.startDraw(player(s), SwordStyle.SANTORYU, false));
		ctx.waitTicks(40);
		place();
	}

	private static void targets() {
		server.runOnServer(s -> targetList(s).forEach(Entity::discard));
		for (double[] a : TARGETS) {
			server.runCommand(String.format(Locale.ROOT,
					"summon minecraft:husk %.2f %.2f %.2f {NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[180f,0f],Tags:[\"cible\"],"
							+ "attributes:[{id:\"minecraft:max_health\",base:200}],Health:200f}", cx + a[0], cy, cz + a[1]));
		}
	}

	private static List<LivingEntity> targetList(MinecraftServer s) {
		ServerLevel level = s.overworld();
		List<LivingEntity> l = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class, new AABB(cx - 20, cy - 4, cz - 20, cx + 20, cy + 10, cz + 60),
				e -> e.entityTags().contains("cible")));
		l.sort((a, b) -> Double.compare(a.getZ(), b.getZ()));
		return l;
	}

	private static void shot(ClientGameTestContext ctx, String name) {
		Path file = OUT.resolve(name);
		ctx.takeScreenshot(TestScreenshotOptions.of(file.getFileName().toString()).withSize(W, H).withDeltaTicks(0.0F)
				.withDestinationDir(file.getParent() == null ? OUT : file.getParent()).disableCounterPrefix());
	}

	/** Le joueur au point de départ, tourné vers le sud (+z), immobile. */
	private static void place() {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo(s.overworld(), cx, cy, cz, java.util.Set.of(), 0.0F, 0.0F, true);
			p.setYHeadRot(0.0F);
			p.setDeltaMovement(0, 0, 0);
		});
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void log(String fmt, Object... args) {
		System.out.println("[Sanzen] " + String.format(Locale.ROOT, fmt, args));
	}
}
