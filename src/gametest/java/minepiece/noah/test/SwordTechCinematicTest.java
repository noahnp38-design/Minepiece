package minepiece.noah.test;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import minepiece.noah.data.CombatStyle;
import minepiece.noah.data.Faction;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.data.PlayerProfile;
import minepiece.noah.data.Race;
import minepiece.noah.item.ModItems;
import minepiece.noah.sword.SwordData;
import minepiece.noah.sword.SwordGear;
import minepiece.noah.sword.SwordStyle;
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

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import minepiece.noah.client.cinematic.CinematicCamera;

/**
 * Cinématiques des attaques ultimes d'épéiste, en jeu (vraies images, vue du joueur : la caméra de test est coupée, la
 * cinématique pilote la caméra) : Shi Shishi Sonson (Ittoryu, Iai), Rashomon (Nitoryu, Iai), Sanzen Sekai (Santoryu,
 * sabres sortis). Chaque technique part de la vraie touche W ; le monde est figé et avancé tick par tick, une image tous
 * les 2 ticks jusqu'au retour à la vue du joueur. Le log ([TechTest]) dit quand la cinématique démarre et s'arrête.
 * Images dans SWORD_TECH_DIR (par défaut sword_tech_cinematiques, dans build/run/clientGameTest).
 */
public class SwordTechCinematicTest implements FabricClientGameTest {
	private static final int OFFSET = 6200, W = 1280, H = 720;
	private static final Path OUT = Path.of(System.getenv().getOrDefault("SWORD_TECH_DIR", "sword_tech_cinematiques"));
	private static double cx, cy, cz;
	private static TestServerContext server;

	private record Ult(String id, SwordStyle style, boolean iai) {}

	private static final List<Ult> ULTS = List.of(
			new Ult("shi_shishi_sonson", SwordStyle.ITTORYU, true),
			new Ult("rashomon", SwordStyle.NITORYU, true),
			new Ult("sanzen_sekai", SwordStyle.SANTORYU, false));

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
			});
			server.runCommand("sabres apprendre tout @p");
			for (String st : List.of("ittoryu", "nitoryu", "santoryu")) server.runCommand("sabres maitrise " + st + " 100 @p");
			place();
			ctx.waitTicks(20);
			ctx.runOnClient(mc -> {
				mc.options.fov().set(70);
				mc.options.fovEffectScale().set(0.0);
				mc.options.setCameraType(CameraType.FIRST_PERSON);
			});
			ctx.getInput().resizeWindow(W, H);
			TestCamera.active = false;
			TestCamera.hideHud = false;
			for (Ult u : ULTS) ultimate(ctx, u);
			otoro(ctx);
		}
	}

	private static void ultimate(ClientGameTestContext ctx, Ult u) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			SwordGear.sheatheNow(p);
			SwordGear.setMastery(p, SwordGear.mastery(p).select(u.style));
			TechRunner.resetCooldowns(p);
		});
		server.runCommand("sabres recharger @p");
		server.runCommand("sabres equiper " + u.style.name().toLowerCase(Locale.ROOT) + " 1 " + u.id + " @p");
		place();
		targets();
		if (!u.iai) {
			server.runOnServer(s -> SwordGear.startDraw(player(s), u.style, false));
			ctx.waitTicks(40);
		}
		place();
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		ctx.waitTicks(6);
		TestCamera.freezeWithWorld = true;
		server.runCommand("tick freeze");
		ctx.waitTicks(3);
		shot(ctx, u.id + "/t00");
		ctx.getInput().holdKeyFor(InputConstants.KEY_Z, 2);
		ctx.waitTicks(2);
		int started = -1, stopped = -1;
		for (int t = 1; t <= 80; t++) {
			server.runCommand("tick step 1");
			ctx.waitTicks(3);
			boolean cin = ctx.computeOnClient(mc -> CinematicCamera.active());
			if (cin && started < 0) started = t;
			if (!cin && started >= 0 && stopped < 0) stopped = t;
			if (t % 2 == 0 || (started >= 0 && stopped == t)) shot(ctx, String.format(Locale.ROOT, "%s/t%02d%s", u.id, t, cin ? "" : "_joueur"));
			if (stopped >= 0 && t >= stopped + 4) break;
		}
		server.runCommand("tick unfreeze");
		TestCamera.freezeWithWorld = false;
		ctx.waitTicks(30);
		final int st = started, sp = stopped;
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			StringBuilder dmg = new StringBuilder();
			for (LivingEntity e : targetList(s)) dmg.append(String.format(Locale.ROOT, " %.0f", 200 - e.getHealth()));
			System.out.println(String.format(Locale.ROOT, "[TechTest] cinématique %s : démarrée au tick %d, arrêtée au tick %d ; joueur déplacé de %.1f bloc(s) ; dégâts des cibles%s",
					u.id, st, sp, Math.hypot(p.getX() - cx, p.getZ() - cz), dmg));
		});
		ctx.waitTicks(10);
	}

/** Nitoryu : Nigiri Otoro après réglage (retombée brusque, lames d'air au ras du sol) : images de côté et dégâts. */
private static void otoro(ClientGameTestContext ctx) {
	server.runOnServer(s -> {
		ServerPlayer p = player(s);
		SwordGear.sheatheNow(p);
		SwordGear.setMastery(p, SwordGear.mastery(p).select(SwordStyle.NITORYU));
		TechRunner.resetCooldowns(p);
	});
	server.runCommand("sabres recharger @p");
	place();
	targets();
	server.runOnServer(s -> SwordGear.startDraw(player(s), SwordStyle.NITORYU, false));
	ctx.waitTicks(40);
	place();
	ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
	TestCamera.lookAt(cx + 6.5, cy + 2.6, cz + 3.0, cx, cy + 1.4, cz + 4.5);
	TestCamera.hideHud = true;
	ctx.waitTicks(4);
	TestCamera.freezeWithWorld = true;
	server.runCommand("tick freeze");
	ctx.waitTicks(3);
	boolean ok = server.computeOnServer(s -> TechRunner.start(player(s), SwordTechs.get("nigiri_otoro")));
	for (int t = 1; t <= 28; t++) {
		server.runCommand("tick step 1");
		ctx.waitTicks(3);
		if (t % 2 == 0) shot(ctx, String.format(Locale.ROOT, "nigiri_otoro/t%02d", t));
	}
	server.runCommand("tick unfreeze");
	TestCamera.freezeWithWorld = false;
	TestCamera.active = false;
	TestCamera.hideHud = false;
	ctx.waitTicks(30);
	server.runOnServer(s -> {
		StringBuilder dmg = new StringBuilder();
		for (LivingEntity e : targetList(s)) dmg.append(String.format(Locale.ROOT, " [à %.1f bloc(s) : %.1f]", Math.hypot(e.getX() - cx, e.getZ() - cz), 200 - e.getHealth()));
		System.out.println("[TechTest] nigiri_otoro (après réglage) : lancée " + ok + " ; dégâts des cibles" + dmg);
	});
}

/** Cibles immobiles (husks, 200 PV) sur la trajectoire. */
	private static void targets() {
		server.runOnServer(s -> targetList(s).forEach(Entity::discard));
		for (double[] a : new double[][] {{0, 3.5}, {1.2, 6}, {-1.2, 8}}) {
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

	private static void shot(ClientGameTestContext ctx, String name) {
		Path file = OUT.resolve(name);
		ctx.takeScreenshot(TestScreenshotOptions.of(file.getFileName().toString()).withSize(W, H).withDeltaTicks(0.0F)
				.withDestinationDir(file.getParent() == null ? OUT : file.getParent()).disableCounterPrefix());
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
