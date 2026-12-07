package minepiece.noah.test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.client.sword.SwordGearScreen;
import minepiece.noah.client.sword.tech.TechScreen;
import minepiece.noah.data.CombatStyle;
import minepiece.noah.data.Faction;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.data.PlayerProfile;
import minepiece.noah.data.Race;
import minepiece.noah.item.ModItems;
import minepiece.noah.sword.SwordData;
import minepiece.noah.sword.SwordGear;
import minepiece.noah.sword.SwordStyle;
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
 * Techniques d'épéiste, style à trois sabres (Santoryu), en jeu (vraies images) :
 *  - fenêtre des techniques (onglet Santoryu : icônes, noms, fiche) ouverte par la touche U ;
 *  - les 10 techniques lancées par la vraie touche W (ability_1), monde figé et avancé tick par tick (/tick step 1),
 *    une image tous les quelques ticks, vue de côté : animation du corps, deux sabres en main et le troisième dans la
 *    bouche, fourreaux, effets, tornades et lames d'air ; Oni Giri lancé sabres rangés (dégainage automatique des trois
 *    sabres, puis technique) ; les autres sabres déjà dégainés ;
 *  - règles du serveur : niveau de maîtrise requis, recharge, pas de bonus d'enchaînement (réservé au Nitoryu),
 *    endurance, dégâts par cible ;
 *  - Nitoryu : Nigiri Toro et Nigiri Otoro relancés après leur réglage (coups sur les cibles au sol).
 * Images dans SWORD_TECH_DIR (par défaut sword_tech_santoryu, dans build/run/clientGameTest) ; vérifications dans le log ([TechTest]).
 */
public class SwordTechSantoryuTest implements FabricClientGameTest {
	private static final int OFFSET = 6000, W = 1280, H = 720;
	private static final Path OUT = Path.of(System.getenv().getOrDefault("SWORD_TECH_DIR", "sword_tech_santoryu"));
	private static double cx, cy, cz;
	private static TestServerContext server;

	/** Lancement : IAI au fourreau, AUTO sabre rangé (dégainage automatique), DRAWN sabre déjà sorti. */
	private enum Launch {
		IAI, AUTO, DRAWN
	}

	/** Une technique à filmer : caméra (relative au point de départ, le joueur regarde vers +z), une image tous les every ticks. */
	private record Shot(String id, Launch launch, double ex, double ey, double ez, double tx, double ty, double tz, int every) {}

	private static final List<Shot> SHOTS = List.of(
			new Shot("oni_giri", Launch.AUTO, 7.0, 2.6, 3.0, 0, 1.2, 3.5, 2),
			new Shot("tora_gari", Launch.DRAWN, 6.0, 2.6, 2.0, 0, 1.4, 2.5, 2),
			new Shot("tatsu_maki", Launch.DRAWN, 7.0, 3.5, -1.0, 0, 1.8, 2.0, 2),
			new Shot("ushi_bari", Launch.DRAWN, 7.0, 2.4, 3.0, 0, 1.2, 3.5, 2),
			new Shot("gazami_dori", Launch.DRAWN, 5.0, 2.2, 1.5, 0, 1.0, 2.0, 2),
			new Shot("pound_108", Launch.DRAWN, 6.5, 2.8, -1.0, 0, 1.2, 4.0, 2),
			new Shot("yaki_oni_giri", Launch.DRAWN, 7.0, 2.6, 3.0, 0, 1.2, 3.5, 2),
			new Shot("rengoku_oni_giri", Launch.DRAWN, 8.5, 3.0, 4.0, 0, 1.2, 4.5, 2),
			new Shot("kokujo_o_tatsu_maki", Launch.DRAWN, 10.0, 5.0, -3.0, 0, 2.5, 3.0, 3),
			new Shot("sanzen_sekai", Launch.DRAWN, 10.0, 3.5, 6.0, 0, 1.0, 6.0, 3));

	/** Nitoryu relancé après réglage (Nigiri Toro : coup au sol ajouté ; Nigiri Otoro : lames plus plongeantes). */
	private static final List<Shot> RETEST = List.of(
			new Shot("nigiri_toro", Launch.DRAWN, 6.5, 2.4, 2.5, 0, 2.0, 4.0, 2),
			new Shot("nigiri_otoro", Launch.DRAWN, 6.5, 2.6, 3.0, 0, 1.6, 4.5, 2));

	/** Style des techniques filmées (Santoryu, puis Nitoryu pour la relance). */
	private static SwordStyle style = SwordStyle.SANTORYU;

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
			server.runCommand("gamerule fire_spread_radius_around_player 0");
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
				for (int dx = -12; dx <= 12; dx++)
					for (int dz = -8; dz <= 40; dz++) {
						for (int dy = 0; dy < 12; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), 2);
						for (int dy = -2; dy < 0; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
					}
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				p.setAttached(ModAttachments.PROFILE, new PlayerProfile(Race.HUMAN, Faction.PIRATE, CombatStyle.SWORDSMAN));
			});
			server.runCommand("sabres apprendre tout @p");
			place();
			ctx.waitTicks(20);
			ctx.runOnClient(mc -> {
				mc.options.fov().set(60);
				mc.options.fovEffectScale().set(0.0);
			});
			ctx.getInput().resizeWindow(W, H);

			// ---------------------------------------------------------------- fiches chargées par le serveur
			server.runOnServer(s -> {
				StringBuilder b = new StringBuilder();
				for (TechDef t : SwordTechs.of(SwordStyle.SANTORYU)) {
					b.append(String.format(Locale.ROOT, "%n   %-18s niv %2d  dégâts %.1f  recharge %d  endurance %.0f  portée %.1f  durée %d  iai %s  anim %s  icône %s",
							t.id(), t.level(), t.damage(), t.cooldown(), t.stamina(), t.range(), t.duration(), t.iai(), t.anim(), t.icon()));
				}
				System.out.println("[TechTest] fiches Santoryu (" + SwordTechs.of(SwordStyle.SANTORYU).size() + ") :" + b);
			});

			// ---------------------------------------------------------------- trois sabres, maîtrise Santoryu
			equip();
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				SwordGear.setMastery(p, SwordGear.mastery(p).select(SwordStyle.SANTORYU));
			});
			server.runCommand("sabres maitrise santoryu 1 @p");
			ctx.waitTicks(4);
			rules(ctx);
			server.runCommand("sabres maitrise santoryu 100 @p");
			server.runCommand("sabres equiper santoryu 1 oni_giri @p");
			server.runCommand("sabres equiper santoryu 2 tatsu_maki @p");
			server.runCommand("sabres equiper santoryu 3 rengoku_oni_giri @p");
			server.runCommand("sabres equiper santoryu 4 sanzen_sekai @p");
			server.runCommand("sabres recharger @p");
			ctx.waitTicks(10);
			ui(ctx);

			// ---------------------------------------------------------------- les 10 techniques
			TestCamera.hideHud = true;
			for (Shot sh : SHOTS) technique(ctx, sh);

			// ---------------------------------------------------------------- Nitoryu : Nigiri Toro et Otoro après réglage
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				SwordGear.sheatheNow(p);
				SwordGear.setMastery(p, SwordGear.mastery(p).select(SwordStyle.NITORYU));
			});
			server.runCommand("sabres maitrise nitoryu 100 @p");
			style = SwordStyle.NITORYU;
			for (Shot sh : RETEST) technique(ctx, sh);
			TestCamera.active = false;
			TestCamera.hideHud = false;
		}
	}

	// ================================================================== interface

	/** Barre des techniques (1re personne) et fenêtre des techniques (touche U), onglet Santoryu, fiche survolée. */
	private static void ui(ClientGameTestContext ctx) {
		place();
		TestCamera.active = false;
		TestCamera.hideHud = false;
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		ctx.waitTicks(10);
		shot(ctx, "00_barre_techniques");
		ctx.getInput().pressKey(InputConstants.KEY_U);
		ctx.waitTicks(10);
		boolean open = ctx.computeOnClient(mc -> mc.gui.screen() instanceof TechScreen);
		System.out.println("[TechTest] touche U : fenêtre des techniques ouverte : " + open);
		ctx.getInput().setCursorPos(5, 5);
		ctx.waitTicks(3);
		shot(ctx, "01_fenetre_techniques");
		double[] cell = ctx.computeOnClient(mc -> {
			double k = mc.getWindow().getGuiScale();
			return new double[] {mc.gui.screen().width / 2.0 * k, mc.gui.screen().height / 2.0 * k};
		});
		// survol de deux techniques (fiche détaillée) : la 1re et la dernière (Sanzen Sekai, ultime)
		double k = ctx.computeOnClient(mc -> mc.getWindow().getGuiScale());
		ctx.getInput().setCursorPos(cell[0] - 124 * k, cell[1] - 40 * k);
		ctx.waitTicks(4);
		shot(ctx, "01_fenetre_techniques_survol");
		ctx.getInput().setCursorPos(cell[0] - 12 * k, cell[1] - 12 * k);
		ctx.waitTicks(4);
		shot(ctx, "01_fenetre_techniques_survol_sanzen");
		ctx.getInput().pressKey(InputConstants.KEY_U);
		ctx.waitTicks(6);
		System.out.println("[TechTest] touche U à nouveau : fenêtre fermée : " + ctx.computeOnClient(mc -> mc.gui.screen() == null));
		ctx.setScreen(() -> null);
		ctx.waitTicks(4);
	}

	// ================================================================== règles

	/**
	 * Niveau requis : à la maîtrise 1, seule Oni Giri (niveau 1) part ; Sanzen Sekai (niveau 92) est refusé. Recharge : la
	 * relance immédiate est refusée. Enchaînement : réservé au Nitoryu, une technique Santoryu lancée juste après une
	 * autre n'a pas de bonus.
	 */
	private static void rules(ClientGameTestContext ctx) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			SwordGear.startDraw(p, SwordStyle.SANTORYU, false);
		});
		ctx.waitTicks(40);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			TechRunner.resetCooldowns(p);
			System.out.println("[TechTest] trois sabres dégainés : état " + SwordGear.state(p).name() + ", sabres équipés " + SwordGear.slots(p).count());
			boolean ultimate = TechRunner.start(p, SwordTechs.get("sanzen_sekai"));
			System.out.println("[TechTest] maîtrise 1, Sanzen Sekai accepté : " + ultimate + " (attendu false)");
			boolean first = TechRunner.start(p, SwordTechs.get("oni_giri"));
			System.out.println("[TechTest] maîtrise 1, Oni Giri acceptée : " + first + " (attendu true)");
		});
		ctx.waitTicks(28);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			boolean again = TechRunner.start(p, SwordTechs.get("oni_giri"));
			System.out.println("[TechTest] relance immédiate d'Oni Giri : " + again + " (attendu false : recharge "
					+ String.format(Locale.ROOT, "%.1f", TechRunner.remaining(p, "oni_giri") / 20.0) + " s)");
		});
		server.runCommand("sabres maitrise santoryu 100 @p");
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			boolean next = TechRunner.start(p, SwordTechs.get("tora_gari"));
			System.out.println("[TechTest] Tora Gari juste après Oni Giri : acceptée " + next + ", bonus d'enchaînement "
					+ TechRunner.comboBonus(p) + " (attendu 1.0 : bonus réservé au Nitoryu)");
		});
		ctx.waitTicks(40);
	}

	// ================================================================== techniques

	private static void technique(ClientGameTestContext ctx, Shot sh) {
		TechDef def = server.computeOnServer(s -> SwordTechs.get(sh.id));
		if (def == null) {
			System.out.println("[TechTest] " + sh.id + " : FICHE ABSENTE");
			return;
		}
		// départ : sabre au fourreau ou sorti, recharges à zéro, endurance pleine, cibles neuves
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			SwordGear.sheatheNow(p);
			TechRunner.resetCooldowns(p);
		});
		server.runCommand("sabres recharger @p");
		server.runCommand("sabres equiper " + style.name().toLowerCase(Locale.ROOT) + " 1 " + sh.id + " @p");
		place();
		targets(sh.id);
		if (sh.launch == Launch.DRAWN) {
			server.runOnServer(s -> SwordGear.startDraw(player(s), style, false));
			ctx.waitTicks(40);
		}
		place();
		ctx.waitTicks(4);
		String state0 = server.computeOnServer(s -> SwordGear.state(player(s)).name());
		float stam0 = server.computeOnServer(s -> SwordSkills.stamina(player(s)));
		List<Float> hp0 = server.computeOnServer(s -> healths(s));
		cam(ctx, cx + sh.ex, cy + sh.ey, cz + sh.ez, cx + sh.tx, cy + sh.ty, cz + sh.tz);
		freeze(ctx);
		String dir = sh.id;
		shot(ctx, dir + "/t00");
		// vraie touche W (ability_1)
		ctx.getInput().holdKeyFor(InputConstants.KEY_Z, 2);
		ctx.waitTicks(2);
		int max = def.duration() + (sh.launch == Launch.AUTO ? 40 : 4);
		boolean started = false;
		float[] combo = {1.0F};
		int end = -1;
		StringBuilder states = new StringBuilder();
		String last = "";
		for (int t = 1; t <= max; t++) {
			server.runCommand("tick step 1");
			ctx.waitTicks(3);
			boolean run = server.computeOnServer(s -> TechRunner.running(player(s)));
			String st = server.computeOnServer(s -> SwordGear.state(player(s)).name());
			if (!st.equals(last)) states.append(' ').append(t).append(':').append(st);
			last = st;
			if (run && !started) combo[0] = server.computeOnServer(s -> TechRunner.comboBonus(player(s)));
			if (run) started = true;
			if (t % sh.every == 0) shot(ctx, String.format(Locale.ROOT, "%s/t%02d", dir, t));
			if (started && !run) {
				end = t;
				shot(ctx, String.format(Locale.ROOT, "%s/t%02d_fin", dir, t));
				break;
			}
		}
		unfreeze(ctx);
		ctx.waitTicks(30);
		final boolean ok = started;
		final int endT = end;
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			List<Float> hp1 = healths(s);
			StringBuilder dmg = new StringBuilder();
			List<LivingEntity> ts = targetList(s);
			for (int i = 0; i < hp1.size(); i++) {
				LivingEntity e = ts.get(i);
				dmg.append(String.format(Locale.ROOT, " [cible %d à %.1f bloc(s) : %.1f%s]", i, Math.hypot(e.getX() - cx, e.getZ() - cz),
						i < hp0.size() ? hp0.get(i) - hp1.get(i) : -1F, e.isOnFire() ? ", en feu" : ""));
			}
			float stam1 = SwordSkills.stamina(p);
			System.out.println(String.format(Locale.ROOT,
					"[TechTest] %s : départ %s, lancée %s (enchaînement x%.2f), fin au tick %d (durée %d), états%s ; endurance %.0f -> %.0f (coût %.0f) ; recharge %.1f s ; joueur déplacé de %.1f bloc(s) ; dégâts%s",
					sh.id, state0, ok, combo[0], endT, def.duration(), states, stam0, stam1, def.stamina(), TechRunner.remaining(p, sh.id) / 20.0,
					Math.hypot(p.getX() - cx, p.getZ() - cz), dmg));
		});
		server.runCommand("kill @e[type=minecraft:item]");
	}

	/** Cibles immobiles (husks, 200 PV) : devant, en biais, plus loin ; deux de plus au loin pour les lames d'air. */
	private static void targets(String id) {
		// retirées tout de suite (pas d'animation de mort : elles fausseraient la liste des cibles)
		server.runOnServer(s -> targetList(s).forEach(Entity::discard));
		server.runCommand("fill " + (int) Math.floor(cx - 6) + " " + (int) cy + " " + (int) Math.floor(cz - 4) + " " + (int) Math.floor(cx + 6) + " "
				+ (int) (cy + 2) + " " + (int) Math.floor(cz + 36) + " air replace minecraft:fire");
		double[][] at = {{0, 3.5}, {1.3, 6}, {-1.3, 9}, {0.4, 14}, {-0.4, 20}};
		for (double[] a : at) {
			server.runCommand(String.format(Locale.ROOT,
					"summon minecraft:husk %.2f %.2f %.2f {NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[180f,0f],Tags:[\"cible\"],"
							+ "attributes:[{id:\"minecraft:max_health\",base:200}],Health:200f}", cx + a[0], cy, cz + a[1]));
		}
	}

	private static List<LivingEntity> targetList(MinecraftServer s) {
		ServerLevel level = (ServerLevel) player(s).level();
		List<LivingEntity> l = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class, new AABB(cx - 20, cy - 4, cz - 20, cx + 20, cy + 10, cz + 60),
				e -> e.entityTags().contains("cible")));
		l.sort((a, b) -> Double.compare(a.getZ(), b.getZ()));
		return l;
	}

	private static List<Float> healths(MinecraftServer s) {
		List<Float> l = new ArrayList<>();
		for (Entity e : targetList(s)) l.add(((LivingEntity) e).getHealth());
		return l;
	}

	// ================================================================== outils

	private static void equip() {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			SwordGear.sheatheNow(p);
			SwordGear.setSlots(p, SwordData.Slots.of(List.of(new ItemStack(ModItems.ENMA), new ItemStack(ModItems.SANDAI_KITETSU), new ItemStack(ModItems.WADO_ICHIMONJI))));
		});
	}

	private static void cam(ClientGameTestContext ctx, double ex, double ey, double ez, double tx, double ty, double tz) {
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		TestCamera.hideHud = true;
		TestCamera.lookAt(ex, ey, ez, tx, ty, tz);
		ctx.waitTicks(3);
	}

	private static void shot(ClientGameTestContext ctx, String name) {
		Path file = OUT.resolve(name);
		ctx.takeScreenshot(TestScreenshotOptions.of(file.getFileName().toString()).withSize(W, H).withDeltaTicks(0.0F)
				.withDestinationDir(file.getParent() == null ? OUT : file.getParent()).disableCounterPrefix());
	}

	private static void freeze(ClientGameTestContext ctx) {
		TestCamera.freezeWithWorld = true;
		server.runCommand("tick freeze");
		ctx.waitTicks(3);
	}

	private static void unfreeze(ClientGameTestContext ctx) {
		server.runCommand("tick unfreeze");
		TestCamera.freezeWithWorld = false;
		ctx.waitTicks(3);
	}

	/** Le joueur au point de départ, tourné vers le sud (+z), immobile. */
	private static void place() {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, 0.0F, true);
			p.setYHeadRot(0.0F);
			p.setDeltaMovement(0, 0, 0);
		});
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
