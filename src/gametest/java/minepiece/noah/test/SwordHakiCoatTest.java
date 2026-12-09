package minepiece.noah.test;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.client.haki.buso.BusoCoatProperty;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Haki de l'Armement sur les sabres sortis d'un style (Ittoryu, Nitoryu, Santoryu), hors technique, activé par la vraie
 * touche J : sabres sortis puis J, et J puis sortie du style. Valeur de la propriété minepiece:buso_coat pour chaque
 * sabre tenu, et vraies images à la 1re et à la 3e personne (de face).
 * Images dans HAKI_DIR (par défaut haki_sabres). Log : lignes [HakiSabres].
 */
public class SwordHakiCoatTest implements FabricClientGameTest {
	private static final int OFFSET = 7400, W = 1280, H = 720;
	private static final Path OUT = Path.of(System.getenv().getOrDefault("HAKI_DIR", "haki_sabres"));
	private static double cx, cy, cz;
	private static TestServerContext server;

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
			server.runCommand("gamemode survival @a");
			server.runCommand("clear @a");
			server.runCommand("effect give @a resistance infinite 4 true");
			server.runCommand("effect give @a saturation infinite 20 true");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				int x = p.getBlockX() + OFFSET, z = p.getBlockZ();
				for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) level.getChunk((x >> 4) + dx, (z >> 4) + dz);
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				for (int dx = -8; dx <= 8; dx++)
					for (int dz = -8; dz <= 8; dz++) {
						for (int dy = 0; dy < 8; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), 2);
						level.setBlock(new BlockPos(x + dx, y - 1, z + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
					}
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				p.setAttached(ModAttachments.PROFILE, new PlayerProfile(Race.HUMAN, Faction.PIRATE, CombatStyle.SWORDSMAN));
				SwordGear.sheatheNow(p);
				SwordGear.setSlots(p, SwordData.Slots.of(List.of(new ItemStack(ModItems.ENMA), new ItemStack(ModItems.SANDAI_KITETSU),
						new ItemStack(ModItems.WADO_ICHIMONJI))));
				HakiData.setMastery(p, HakiData.ARM, 3);
			});
			server.runCommand("sabres apprendre tout @p");
			server.runCommand("sabres maitrise santoryu 100 @p");
			server.runCommand("sabres maitrise nitoryu 100 @p");
			server.runCommand("sabres maitrise ittoryu 100 @p");
			place();
			ctx.waitTicks(20);
			ctx.getInput().resizeWindow(W, H);
			ctx.runOnClient(mc -> {
				mc.options.fov().set(70);
				mc.options.fovEffectScale().set(0.0);
			});
			for (SwordStyle style : new SwordStyle[] {SwordStyle.SANTORYU, SwordStyle.NITORYU, SwordStyle.ITTORYU}) {
				String name = style.name().toLowerCase(Locale.ROOT);
				draw(ctx, style);
				views(ctx, name + "_sans");
				// 1. sabres sortis, puis la vraie touche J (Armement)
				ctx.getInput().holdKeyFor(InputConstants.KEY_J, 2);
				ctx.waitTicks(70);
				report(ctx, name + " (J après la sortie)");
				views(ctx, name + "_touche");
				ctx.getInput().holdKeyFor(InputConstants.KEY_J, 2);
				ctx.waitTicks(40);
				// 2. Armement d'abord (sabres rangés), puis sortie du style
				server.runOnServer(s -> SwordGear.sheatheNow(player(s)));
				ctx.waitTicks(10);
				ctx.getInput().holdKeyFor(InputConstants.KEY_J, 2);
				ctx.waitTicks(60);
				draw(ctx, style);
				report(ctx, name + " (J avant la sortie)");
				views(ctx, name + "_avant");
				ctx.getInput().holdKeyFor(InputConstants.KEY_J, 2);
				ctx.waitTicks(40);
			}
		}
	}

	private static void draw(ClientGameTestContext ctx, SwordStyle style) {
		server.runOnServer(s -> SwordGear.sheatheNow(player(s)));
		ctx.waitTicks(5);
		server.runOnServer(s -> SwordGear.startDraw(player(s), style, false));
		ctx.waitTicks(40);
		place();
		ctx.waitTicks(2);
	}

	/** Valeur de minepiece:buso_coat pour chaque sabre sorti, côté client. */
	private static void report(ClientGameTestContext ctx, String name) {
		ctx.runOnClient(mc -> {
			var p = mc.player;
			StringBuilder sb = new StringBuilder();
			for (ItemStack s : SwordGear.drawnSwords(p)) {
				sb.append(String.format(Locale.ROOT, " [%s : %.2f]", s.getItem(), new BusoCoatProperty().get(s, mc.level, p, 0)));
			}
			log("%s : état %s, main %s, Haki %d, heure Armement %s (monde %d), sabres sortis%s", name, SwordGear.state(p),
					p.getMainHandItem().getItem(), HakiData.flags(p), p.getAttached(ModAttachments.HAKI_ARM_TIME), mc.level.getGameTime(), sb);
		});
	}

	/** 1re personne puis 3e personne de face (caméra fixe devant le joueur). */
	private static void views(ClientGameTestContext ctx, String name) {
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		TestCamera.active = false;
		ctx.waitTicks(4);
		shot(ctx, name + "_1re");
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		TestCamera.lookAt(cx + 1.2, cy + 1.6, cz + 3.0, cx, cy + 1.2, cz);
		ctx.waitTicks(4);
		shot(ctx, name + "_3e");
		TestCamera.active = false;
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
	}

	private static void shot(ClientGameTestContext ctx, String name) {
		ctx.takeScreenshot(TestScreenshotOptions.of(name).withSize(W, H).withDestinationDir(OUT).disableCounterPrefix());
	}

	/** Le joueur au centre, tourné vers le sud (+z), regard légèrement baissé. */
	private static void place() {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo(s.overworld(), cx, cy, cz, java.util.Set.of(), 0.0F, 10.0F, true);
			p.setYHeadRot(0.0F);
			p.setDeltaMovement(0, 0, 0);
		});
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void log(String fmt, Object... args) {
		System.out.println("[HakiSabres] " + String.format(Locale.ROOT, fmt, args));
	}
}
