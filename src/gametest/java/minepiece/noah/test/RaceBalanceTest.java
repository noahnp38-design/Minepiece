package minepiece.noah.test;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.data.CombatStyle;
import minepiece.noah.data.Faction;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.data.PlayerProfile;
import minepiece.noah.data.Race;
import minepiece.noah.data.RaceEffects;
import minepiece.noah.haki.HakiData;
import minepiece.noah.haki.HakiManager;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Équilibrage des races, mesuré dans le vrai jeu (le joueur bouge avec les vraies touches) puis captures :
 *  - Humain : +10 % de récupération d'énergie de Haki, +5 % d'expérience de maîtrise (fractions comprises) ;
 *  - Mink : +8 % de vitesse de marche, +10 % de hauteur de saut, étincelles en combat ;
 *  - Lunarien : touche H (flamme), -8 % de dégâts flamme allumée, +8 % de vitesse flamme éteinte, jamais les deux ;
 *  - Skypiéen : chute -50 %, +15 % de contrôle en l'air, plus de vol (ancien vol de sauvegarde retiré) ;
 *  - Homme-Poisson : +25 % de nage (normale et rapide), respiration illimitée.
 *   ./gradlew runClientGameTest     (captures : build/run/clientGameTest/screenshots, préfixe races_ ;
 *                                    mesures : build/run/clientGameTest/race_balance.txt)
 */
public class RaceBalanceTest implements FabricClientGameTest {
	private static final String TAG = "race_test";
	/** Plateforme (x0, y, z0) et bassin (px, y, pz : surface de l'eau à y - 1). */
	private static int x0, y0, z0, px, pz;
	private static final List<String> LINES = new ArrayList<>();
	private static final List<String> FAILS = new ArrayList<>();

	@Override
	public void runTest(ClientGameTestContext ctx) {
		ctx.getInput().resizeWindow(1600, 900);
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			ctx.setScreen(() -> null);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			buildArena(ctx, server);
			ctx.waitTicks(40);
			boolean built = server.computeOnServer(s -> {
				ServerLevel level = (ServerLevel) player(s).level();
				return level.getBlockState(new net.minecraft.core.BlockPos(px + 4, y0 + 4, pz + 2)).is(net.minecraft.world.level.block.Blocks.WATER)
						&& level.getBlockState(new net.minecraft.core.BlockPos(x0, y0 - 1, z0)).is(net.minecraft.world.level.block.Blocks.SMOOTH_STONE);
			});
			check("Arène construite (plateforme et bassin)", built ? 1 : 0, 1, 0);
			ctx.runOnClient(mc -> {
				mc.options.fov().set(70);
				mc.options.setCameraType(CameraType.FIRST_PERSON);
			});

			measure(ctx, server);
			captures(ctx, server);
		}
		report();
	}

	// ------------------------------------------------------------------ mesures

	private static void measure(ClientGameTestContext ctx, TestServerContext server) {
		// ---- Mink et Humain : marche et saut (survie, vraies touches)
		server.runCommand("gamemode survival @a");
		double walkHuman = walk(ctx, server, Race.HUMAN);
		double walkMink = walk(ctx, server, Race.MINK);
		check("Mink : vitesse de marche", walkMink / walkHuman, 1.08, 0.01);
		double jumpHuman = jump(ctx, server, Race.HUMAN);
		double jumpMink = jump(ctx, server, Race.MINK);
		check("Mink : hauteur de saut", jumpMink / jumpHuman, 1.10, 0.012);
		line(String.format(Locale.ROOT, "   saut Humain %.4f bloc, Mink %.4f bloc", jumpHuman, jumpMink));
		double attrMinkWater = attributeInWater(ctx, server);
		check("Mink : pas de bonus de vitesse dans l'eau (attribut)", attrMinkWater, 0.10, 0.0001);

		// ---- Skypiéen : contrôle en l'air, chute, plus de vol
		server.runCommand("gamemode creative @a");
		double airHuman = airControl(ctx, server, Race.HUMAN);
		double airSky = airControl(ctx, server, Race.SKYPIEAN);
		check("Skypiéen : contrôle en plein air", airSky / airHuman, 1.15, 0.01);
		server.runCommand("gamemode survival @a");
		double fallHuman = fall(ctx, server, Race.HUMAN);
		double fallSky = fall(ctx, server, Race.SKYPIEAN);
		line(String.format(Locale.ROOT, "   chute de 13 blocs : Humain -%.1f PV, Skypiéen -%.1f PV", fallHuman, fallSky));
		check("Skypiéen : dégâts de chute (rapport)", fallSky / fallHuman, 0.5, 0.06);
		check("Skypiéen : multiplicateur de dégâts de chute (attribut)",
				server.computeOnServer(s -> player(s).getAttributeValue(Attributes.FALL_DAMAGE_MULTIPLIER)), 0.5, 0.0001);
		boolean[] flight = server.computeOnServer(s -> {
			ServerPlayer p = player(s);
			p.getAbilities().mayfly = true;
			p.getAbilities().setFlyingSpeed(0.06F);   // ancien vol de race enregistré dans une sauvegarde
			p.onUpdateAbilities();
			setRaceNow(p, Race.SKYPIEAN);
			return new boolean[] {p.getAbilities().mayfly, p.getAbilities().getFlyingSpeed() == 0.05F};
		});
		check("Skypiéen : ancien vol retiré (mayfly faux, vitesse de vol remise)", !flight[0] && flight[1] ? 1 : 0, 1, 0);
		ctx.waitTicks(5);
		boolean clientMayFly = ctx.computeOnClient(mc -> mc.player.getAbilities().mayfly);
		check("Skypiéen : le client ne peut plus voler", clientMayFly ? 0 : 1, 1, 0);

		// ---- Homme-Poisson : nage normale et rapide, souffle
		double swimHuman = swim(ctx, server, Race.HUMAN, false);
		double swimFish = swim(ctx, server, Race.FISHMAN, false);
		check("Homme-Poisson : nage", swimFish / swimHuman, 1.25, 0.02);
		double sprintHuman = swim(ctx, server, Race.HUMAN, true);
		double sprintFish = swim(ctx, server, Race.FISHMAN, true);
		check("Homme-Poisson : nage rapide (sprint)", sprintFish / sprintHuman, 1.25, 0.02);
		line(String.format(Locale.ROOT, "   nage Humain %.4f / %.4f b/t, Poisson %.4f / %.4f b/t", swimHuman, sprintHuman, swimFish, sprintFish));
		setRace(ctx, server, Race.FISHMAN);
		tp(ctx, server, px + 4.5, y0 + 3.0, pz + 20.5, 0.0F, 0.0F);
		server.runOnServer(s -> player(s).setAirSupply(5));
		ctx.waitTicks(40);
		int air = server.computeOnServer(s -> player(s).getAirSupply());
		int maxAir = server.computeOnServer(s -> player(s).getMaxAirSupply());
		check("Homme-Poisson : air plein sous l'eau après 2 s", air, maxAir, 0);

		// ---- Lunarien : flamme (vraie touche H), dégâts, vitesse
		setRace(ctx, server, Race.LUNARIAN);
		tp(ctx, server, x0 + 0.5, y0, z0 + 0.5, 0.0F, 0.0F);
		check("Lunarien : dégâts reçus flamme allumée (10 -> ?)", hurt(ctx, server), 9.2, 0.01);
		check("Lunarien : vitesse flamme allumée (attribut)", speedAttr(server), 0.10, 0.0001);
		ctx.getInput().pressKey(InputConstants.KEY_H);
		ctx.waitTicks(5);
		boolean outServer = server.computeOnServer(s -> Boolean.TRUE.equals(player(s).getAttached(ModAttachments.LUNARIAN_FLAME_OUT)));
		boolean outClient = ctx.computeOnClient(mc -> Boolean.TRUE.equals(mc.player.getAttached(ModAttachments.LUNARIAN_FLAME_OUT)));
		check("Lunarien : touche H éteint la flamme (serveur, client)", outServer && outClient ? 1 : 0, 1, 0);
		check("Lunarien : vitesse flamme éteinte (attribut)", speedAttr(server), 0.108, 0.0001);
		check("Lunarien : dégâts reçus flamme éteinte (10 -> ?)", hurt(ctx, server), 10.0, 0.01);
		double walkOut = walk(ctx, server, null);
		ctx.getInput().pressKey(InputConstants.KEY_H);
		ctx.waitTicks(4);
		boolean litAgain = server.computeOnServer(s -> RaceEffects.lunarianFlameLit(player(s)));
		check("Lunarien : rallumée avec H", litAgain ? 1 : 0, 1, 0);
		ctx.getInput().pressKey(InputConstants.KEY_H);   // 2e appui 4 ticks plus tard : ignoré (anti-spam, 1 s)
		ctx.waitTicks(4);
		boolean stillLit = server.computeOnServer(s -> RaceEffects.lunarianFlameLit(player(s)));
		check("Lunarien : 2e appui immédiat sur H ignoré", stillLit ? 1 : 0, 1, 0);
		double walkLit = walk(ctx, server, null);
		check("Lunarien : vitesse de marche éteinte / allumée", walkOut / walkLit, 1.08, 0.01);
		check("Lunarien : vitesse flamme rallumée (attribut)", speedAttr(server), 0.10, 0.0001);

		// ---- Humain : expérience de maîtrise (+5 %, fractions comprises) et énergie de Haki (+10 %)
		for (Race race : new Race[] {Race.HUMAN, Race.MINK}) {
			setRace(ctx, server, race);
			int[] xp = server.computeOnServer(s -> {
				ServerPlayer p = player(s);
				p.removeAttached(ModAttachments.HAKI_XP);
				HakiData.setMastery(p, HakiData.OBS, 1);
				HakiData.addXp(p, HakiData.OBS, 100);
				int a = HakiData.xp(p, HakiData.OBS);
				for (int i = 0; i < 20; i++) {
					HakiData.addXp(p, HakiData.OBS, 1);
				}
				return new int[] {a, HakiData.xp(p, HakiData.OBS)};
			});
			boolean human = race == Race.HUMAN;
			check(race.displayName() + " : XP de maîtrise (100 gagnés)", xp[0], human ? 105 : 100, 0);
			check(race.displayName() + " : XP de maîtrise (+20 x 1 point)", xp[1] - xp[0], human ? 21 : 20, 0);
			double regen = energyRegen(ctx, server);
			check(race.displayName() + " : énergie de Haki récupérée par seconde", regen, human ? 7.7 : 7.0, 0.05);
		}
	}

	/** Marche droit devant (touche avancer, sans sprint) : vitesse stabilisée en blocs par tick. */
	private static double walk(ClientGameTestContext ctx, TestServerContext server, Race race) {
		if (race != null) {
			setRace(ctx, server, race);
		}
		tp(ctx, server, x0 + 0.5, y0, z0 - 10.5, 0.0F, 0.0F);
		ctx.waitTicks(10);
		ctx.getInput().holdKey(o -> o.keyUp);
		ctx.waitTicks(20);
		Vec3 a = pos(ctx);
		ctx.waitTicks(20);
		Vec3 b = pos(ctx);
		ctx.getInput().releaseKey(o -> o.keyUp);
		ctx.waitTicks(10);
		return horizontal(a, b) / 20.0;
	}

	/** Un saut sur place : hauteur maximale atteinte (blocs). */
	private static double jump(ClientGameTestContext ctx, TestServerContext server, Race race) {
		setRace(ctx, server, race);
		tp(ctx, server, x0 + 4.5, y0, z0 + 4.5, 0.0F, 0.0F);
		ctx.waitTicks(15);
		double start = pos(ctx).y;
		double max = start;
		ctx.getInput().holdKey(o -> o.keyJump);
		for (int i = 0; i < 25; i++) {
			ctx.waitTick();
			if (i == 1) {
				ctx.getInput().releaseKey(o -> o.keyJump);
			}
			max = Math.max(max, pos(ctx).y);
		}
		ctx.getInput().releaseKey(o -> o.keyJump);
		return max - start;
	}

	/** Mink dans l'eau : valeur de l'attribut de vitesse (le bonus terrestre doit être retiré). */
	private static double attributeInWater(ClientGameTestContext ctx, TestServerContext server) {
		setRace(ctx, server, Race.MINK);
		tp(ctx, server, px + 4.5, y0 + 3.0, pz + 2.5, 0.0F, 0.0F);
		ctx.waitTicks(5);
		return speedAttr(server);
	}

	/** Lâché en plein ciel sans élan, touche avancer : distance horizontale parcourue en 12 ticks de chute. */
	private static double airControl(ClientGameTestContext ctx, TestServerContext server, Race race) {
		setRace(ctx, server, race);
		tp(ctx, server, x0 + 0.5, y0 + 70, z0 + 0.5, 0.0F, 0.0F);
		ctx.getInput().holdKey(o -> o.keyUp);
		Vec3 a = pos(ctx);
		ctx.waitTicks(12);
		Vec3 b = pos(ctx);
		ctx.getInput().releaseKey(o -> o.keyUp);
		tp(ctx, server, x0 + 0.5, y0, z0 + 0.5, 0.0F, 0.0F);
		ctx.waitTicks(5);
		return horizontal(a, b);
	}

	/** Chute de 13 blocs en survie : points de vie perdus. */
	private static double fall(ClientGameTestContext ctx, TestServerContext server, Race race) {
		setRace(ctx, server, race);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.setHealth(p.getMaxHealth());
			p.getFoodData().setFoodLevel(20);
		});
		tp(ctx, server, x0 + 6.5, y0 + 13, z0 + 6.5, 0.0F, 0.0F);
		ctx.waitTicks(50);
		return server.computeOnServer(s -> (double) (player(s).getMaxHealth() - player(s).getHealth()));
	}

	/** Nage droit devant sous l'eau (sprint = nage rapide) : vitesse horizontale stabilisée en blocs par tick. */
	private static double swim(ClientGameTestContext ctx, TestServerContext server, Race race, boolean sprint) {
		setRace(ctx, server, race);
		tp(ctx, server, px + 4.5, y0 + 3.0, pz + 2.5, 0.0F, 0.0F);
		ctx.waitTicks(5);
		if (sprint) {
			ctx.getInput().holdKey(o -> o.keySprint);
		}
		ctx.getInput().holdKey(o -> o.keyUp);
		ctx.waitTicks(25);
		Vec3 a = pos(ctx);
		ctx.waitTicks(20);
		Vec3 b = pos(ctx);
		ctx.getInput().releaseKey(o -> o.keyUp);
		ctx.getInput().releaseKey(o -> o.keySprint);
		ctx.waitTicks(5);
		return horizontal(a, b) / 20.0;
	}

	/** 10 points de dégâts génériques : points de vie réellement perdus. */
	private static double hurt(ClientGameTestContext ctx, TestServerContext server) {
		ctx.waitTicks(25);   // fin de l invulnérabilité du coup précédent (sinon le jeu n applique que la différence)
		return server.computeOnServer(s -> {
			ServerPlayer p = player(s);
			ServerLevel level = (ServerLevel) p.level();
			p.setHealth(p.getMaxHealth());
			p.setInvulnerableTime(0);
			p.hurtServer(level, level.damageSources().generic(), 10.0F);
			double lost = p.getMaxHealth() - p.getHealth();
			p.setHealth(p.getMaxHealth());
			p.setInvulnerableTime(0);
			return lost;
		});
	}

	private static double speedAttr(TestServerContext server) {
		return server.computeOnServer(s -> player(s).getAttributeValue(Attributes.MOVEMENT_SPEED));
	}

	/** Énergie de Haki : vidée, puis récupération mesurée sur 40 ticks de serveur (après le délai de reprise). */
	private static double energyRegen(ClientGameTestContext ctx, TestServerContext server) {
		double[] start = server.computeOnServer(s -> {
			ServerPlayer p = player(s);
			double[] st = energyState(p);
			st[0] = 0.0;
			st[1] = p.level().getGameTime() - 1000;
			return new double[] {p.level().getGameTime(), st[0]};
		});
		ctx.waitTicks(40);
		double[] end = server.computeOnServer(s -> {
			ServerPlayer p = player(s);
			return new double[] {p.level().getGameTime(), energyState(p)[0]};
		});
		return (end[1] - start[1]) / (end[0] - start[0]) * 20.0;
	}

	@SuppressWarnings("unchecked")
	private static double[] energyState(ServerPlayer p) {
		try {
			Field f = HakiManager.class.getDeclaredField("ENERGY");
			f.setAccessible(true);
			Map<UUID, double[]> map = (Map<UUID, double[]>) f.get(null);
			return map.computeIfAbsent(p.getUUID(), k -> new double[] {0.0, 0.0});
		} catch (ReflectiveOperationException e) {
			throw new RuntimeException(e);
		}
	}

	// ------------------------------------------------------------------ captures

	private static void captures(ClientGameTestContext ctx, TestServerContext server) {
		server.runCommand("gamemode creative @a");
		setRace(ctx, server, Race.HUMAN);

		// ---- Mannequins : Humain, Skypiéen, Homme-Poisson, Mink, Lunarien (flamme allumée), Lunarien (flamme éteinte)
		String[] skins = {"wide/steve", "slim/alex", "wide/kai", "slim/efe", "wide/noor", "slim/sunny"};
		Race[] races = {Race.HUMAN, Race.SKYPIEAN, Race.FISHMAN, Race.MINK, Race.LUNARIAN, Race.LUNARIAN};
		double mz = z0 + 3.5;
		for (int i = 0; i < skins.length; i++) {
			String model = skins[i].startsWith("slim") ? "slim" : "wide";
			server.runCommand(String.format(Locale.ROOT,
					"summon minecraft:mannequin %.2f %d %.2f {Rotation:[180f,0f],Tags:[\"%s\",\"m%d\"],hide_description:1b,"
							+ "profile:{texture:\"minecraft:entity/player/%s\",model:\"%s\"}}",
					x0 - 3.25 + i * 1.3, y0, mz, TAG, i, skins[i], model));
		}
		ctx.waitTicks(5);
		server.runOnServer(s -> {
			for (Entity e : ((ServerLevel) player(s).level()).getAllEntities()) {
				for (int i = 0; i < races.length; i++) {
					if (e.entityTags().contains("m" + i)) {
						e.setAttached(ModAttachments.PROFILE, new PlayerProfile(races[i], Faction.PIRATE, CombatStyle.SWORDSMAN));
						if (i == 5) {
							e.setAttached(ModAttachments.LUNARIAN_FLAME_OUT, true);
						}
					}
				}
			}
		});
		ctx.waitTicks(20);
		look(ctx, server, x0 + 0.0, y0 + 0.4, mz - 4.6, 0.0F, 8.0F);
		ctx.waitTicks(20);
		ctx.takeScreenshot("races_00_groupe_face");
		look(ctx, server, x0 + 0.0, y0 + 0.6, mz + 4.8, 180.0F, 10.0F);
		ctx.waitTicks(20);
		ctx.takeScreenshot("races_01_groupe_dos");
		double sky = x0 - 3.25 + 1.3;
		look(ctx, server, sky + 1.5, y0 + 0.4, mz + 2.2, 145.0F, 12.0F);
		ctx.waitTicks(20);
		ctx.takeScreenshot("races_02_skypieen_petites_ailes");
		double lun = x0 - 3.25 + 4 * 1.3;
		look(ctx, server, lun + 2.4, y0 + 0.6, mz + 2.9, 140.0F, 10.0F);
		ctx.waitTicks(20);
		ctx.takeScreenshot("races_03_lunariens_allumee_eteinte_dos");
		look(ctx, server, lun + 3.4, y0 + 0.4, mz + 0.2, 95.0F, 6.0F);
		ctx.waitTicks(20);
		ctx.takeScreenshot("races_04_lunarien_profil");
		server.runCommand("kill @e[tag=" + TAG + "]");

		// ---- Skypiéen joueur : au sol puis en plein saut (ailes ouvertes qui battent)
		setRace(ctx, server, Race.SKYPIEAN);
		tp(ctx, server, x0 + 0.5, y0, z0 + 0.5, 0.0F, 15.0F);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.waitTicks(20);
		ctx.takeScreenshot("races_10_skypieen_sol");
		ctx.getInput().holdKey(o -> o.keyJump);
		ctx.waitTicks(4);
		ctx.getInput().releaseKey(o -> o.keyJump);
		ctx.takeScreenshot("races_11_skypieen_saut");
		ctx.waitTicks(30);

		// ---- Lunarien joueur : flamme allumée, H = éteinte (fumée), H = rallumée (gerbe de feu)
		setRace(ctx, server, Race.LUNARIAN);
		tp(ctx, server, x0 + 0.5, y0, z0 + 0.5, 0.0F, 15.0F);
		ctx.waitTicks(20);
		ctx.takeScreenshot("races_20_lunarien_allumee_dos");
		ctx.getInput().pressKey(InputConstants.KEY_H);
		ctx.waitTicks(3);
		ctx.takeScreenshot("races_21_lunarien_touche_h_eteinte");
		ctx.waitTicks(30);
		ctx.takeScreenshot("races_22_lunarien_eteinte_dos");
		ctx.getInput().pressKey(InputConstants.KEY_H);
		ctx.waitTicks(3);
		ctx.takeScreenshot("races_23_lunarien_touche_h_rallumee");
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
		ctx.waitTicks(20);
		ctx.takeScreenshot("races_24_lunarien_face");

		// ---- Mink joueur : étincelles pendant le combat (coups donnés à un husk immobile, placé derrière lui sur le côté
		// pour que la caméra de face voie les deux)
		server.runCommand("title @a actionbar \"\"");
		setRace(ctx, server, Race.MINK);
		tp(ctx, server, x0 + 0.5, y0, z0 + 0.5, 0.0F, 10.0F);
		server.runCommand(String.format(Locale.ROOT,
				"summon minecraft:husk %.2f %d %.2f {NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[0f,0f],Tags:[\"%s\"],"
						+ "attributes:[{id:\"minecraft:max_health\",base:500}],Health:500f}", x0 + 1.9, y0, z0 - 0.9, TAG));
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
		ctx.waitTicks(10);
		takeAfterHit(ctx, server, 2, "races_30_mink_coup");
		ctx.waitTicks(8);
		takeAfterHit(ctx, server, 4, "races_31_mink_combat");
		ctx.waitTicks(8);
		takeAfterHit(ctx, server, 6, "races_32_mink_combat_2");
		ctx.waitTicks(20);
		ctx.takeScreenshot("races_33_mink_etincelles_corps");
		ctx.waitTicks(110);
		ctx.takeScreenshot("races_34_mink_hors_combat");
		server.runCommand("kill @e[tag=" + TAG + "]");
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
	}

	/** Le Mink frappe le husk (vrai coup de joueur, côté serveur), puis capture quelques ticks plus tard. */
	private static void takeAfterHit(ClientGameTestContext ctx, TestServerContext server, int delay, String name) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			ServerLevel level = (ServerLevel) p.level();
			for (Entity e : level.getAllEntities()) {
				if (e instanceof LivingEntity target && e.entityTags().contains(TAG)) {
					target.setInvulnerableTime(0);
					target.hurtServer(level, level.damageSources().playerAttack(p), 1.0F);
				}
			}
		});
		ctx.waitTicks(delay);
		ctx.takeScreenshot(name);
	}

	// ------------------------------------------------------------------ outils

	private static void buildArena(ClientGameTestContext ctx, TestServerContext server) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			ServerLevel level = (ServerLevel) p.level();
			int x = p.getBlockX() + 400, z = p.getBlockZ();
			for (int dx = -2; dx <= 4; dx++) {
				for (int dz = -2; dz <= 4; dz++) {
					level.getChunk((x >> 4) + dx, (z >> 4) + dz);
				}
			}
			x0 = x;
			z0 = z;
			y0 = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			px = x + 20;
			pz = z - 10;
			// le joueur va sur place AVANT de construire : sinon les chunks se déchargent et les « fill » échouent
			p.teleportTo(level, x + 0.5, y0 + 1, z + 0.5, Set.of(), 0.0F, 0.0F, true);
		});
		ctx.waitTicks(60);
		// plateforme (marche, saut, chute) et ciel dégagé au-dessus (contrôle en l'air)
		cmd(server, "fill %d %d %d %d %d %d minecraft:smooth_stone", x0 - 8, y0 - 1, z0 - 14, x0 + 8, y0 - 1, z0 + 14);
		cmd(server, "fill %d %d %d %d %d %d minecraft:air", x0 - 8, y0, z0 - 14, x0 + 8, y0 + 14, z0 + 14);
		cmd(server, "fill %d %d %d %d %d %d minecraft:air", x0 - 3, y0 + 15, z0 - 3, x0 + 3, y0 + 30, z0 + 6);
		cmd(server, "fill %d %d %d %d %d %d minecraft:air", x0 - 3, y0 + 31, z0 - 3, x0 + 3, y0 + 72, z0 + 6);
		// bassin POSÉ SUR LE SOL (le monde de test est plat, à -60 : impossible de creuser) : 9 de large, 41 de long,
		// 7 de profondeur (eau de y0 + 1 à y0 + 7)
		cmd(server, "fill %d %d %d %d %d %d minecraft:stone", px - 1, y0, pz - 1, px + 9, y0 + 8, pz + 41);
		cmd(server, "fill %d %d %d %d %d %d minecraft:water", px, y0 + 1, pz, px + 8, y0 + 7, pz + 40);
	}

	private static void cmd(TestServerContext server, String format, Object... args) {
		server.runCommand(String.format(Locale.ROOT, format, args));
	}

	private static void setRace(ClientGameTestContext ctx, TestServerContext server, Race race) {
		server.runOnServer(s -> setRaceNow(player(s), race));
		ctx.waitTicks(5);
	}

	private static void setRaceNow(ServerPlayer p, Race race) {
		p.setAttached(ModAttachments.PROFILE, new PlayerProfile(race, Faction.PIRATE, CombatStyle.SWORDSMAN));
		p.removeAttached(ModAttachments.LUNARIAN_FLAME_OUT);
		RaceEffects.apply(p);
	}

	/** Téléporte le joueur sans élan (serveur et client). */
	private static void tp(ClientGameTestContext ctx, TestServerContext server, double x, double y, double z, float yaw, float pitch) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.setDeltaMovement(Vec3.ZERO);
			p.teleportTo((ServerLevel) p.level(), x, y, z, Set.of(), yaw, pitch, true);
			p.resetFallDistance();
		});
		ctx.waitTicks(2);
		ctx.runOnClient(mc -> mc.player.setDeltaMovement(Vec3.ZERO));
	}

	private static void look(ClientGameTestContext ctx, TestServerContext server, double x, double y, double z, float yaw, float pitch) {
		tp(ctx, server, x, y, z, yaw, pitch);
	}

	private static Vec3 pos(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> mc.player.position());
	}

	private static double horizontal(Vec3 a, Vec3 b) {
		double dx = b.x - a.x, dz = b.z - a.z;
		return Math.sqrt(dx * dx + dz * dz);
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void check(String what, double value, double expected, double tolerance) {
		boolean ok = Math.abs(value - expected) <= tolerance + 1.0E-9;
		String text = String.format(Locale.ROOT, "%s %s : %.4f (attendu %.4f +- %.4f)", ok ? "OK  " : "ÉCHEC", what, value, expected, tolerance);
		line(text);
		if (!ok) {
			FAILS.add(text);
		}
	}

	private static void line(String text) {
		LINES.add(text);
		System.out.println("[RaceBalanceTest] " + text);
	}

	private static void report() {
		try {
			Files.writeString(Path.of("race_balance.txt"), String.join(System.lineSeparator(), LINES) + System.lineSeparator());
		} catch (Exception e) {
			System.out.println("[RaceBalanceTest] écriture du rapport impossible : " + e);
		}
		if (!FAILS.isEmpty()) {
			throw new AssertionError("Équilibrage des races : " + FAILS.size() + " écart(s)\n" + String.join("\n", FAILS));
		}
	}

}
