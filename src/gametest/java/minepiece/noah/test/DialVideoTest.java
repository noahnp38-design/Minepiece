package minepiece.noah.test;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.dial.DialType;
import minepiece.noah.dial.Dials;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Vidéo des Dials : chaque Dial déclenché avec les vraies commandes (clic droit, maintenu pour Flame, Lamp, Milky et
 * Heat ; accroupi + clic droit maintenu pour charger) sur une arène dans le ciel, et filmé image par image (monde figé,
 * /tick step 1, deux images par tick). Cibles : cochons robustes (200 PV) qui ne marchent pas, mais volent.
 * Images dans DIAL_VIDEO_DIR (par défaut dial_video, dans build/run/clientGameTest), un dossier par plan ;
 * DIAL_VIDEO_ONLY=breath,jet,... pour ne tourner que certains plans ; résumé dans le log ([DialVideo]).
 */
public class DialVideoTest implements FabricClientGameTest {
	private static final int OFFSET = 6000, FLOOR = 110, W = 1280, H = 720, SUB = 2;
	private static final int RIGHT = InputConstants.MOUSE_BUTTON_RIGHT;
	private static final Path OUT = Path.of(System.getenv().getOrDefault("DIAL_VIDEO_DIR", "dial_video"));
	private static final String ONLY = System.getenv().getOrDefault("DIAL_VIDEO_ONLY", "all");
	private static final Map<String, Integer> FRAMES = new HashMap<>();
	private static TestServerContext server;
	/** Centre de l'arène (bloc). */
	private static int ax, az;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		ctx.runOnClient(mc -> {
			mc.options.languageCode = "fr_fr";
			mc.getLanguageManager().setSelected("fr_fr");
			mc.reloadResourcePacks();
		});
		ctx.waitTicks(40);
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			for (String c : new String[] {"time set 6000", "weather clear", "gamerule advance_time false", "gamerule advance_weather false",
					"gamerule spawn_mobs false", "gamerule show_advancement_messages false", "difficulty normal", "gamemode survival @a", "clear @a"}) {
				server.runCommand(c);
			}
			arena(ctx);
			ctx.runOnClient(mc -> {
				mc.options.fov().set(70);
				mc.options.fovEffectScale().set(0.0);
				mc.options.renderDistance().set(8);
			});
			ctx.getInput().resizeWindow(W, H);
			ctx.waitTicks(40);

			if (want("breath")) breath(ctx);
			if (want("jet")) jet(ctx);
			if (want("impact")) impact(ctx);
			if (want("reject")) reject(ctx);
			if (want("flame")) flame(ctx);
			if (want("axe")) axe(ctx);
			if (want("lamp")) lamp(ctx);
			if (want("tone")) tone(ctx);
			if (want("milky")) milky(ctx);
			if (want("heat")) heat(ctx);
			if (want("eisen")) eisen(ctx);

			TestCamera.active = false;
			TestCamera.hideHud = false;
			FRAMES.entrySet().stream().sorted(Map.Entry.comparingByKey())
					.forEach(e -> log("video " + e.getKey() + " : " + e.getValue() + " images"));
		}
	}

	private static boolean want(String part) {
		return ONLY.equals("all") || java.util.Arrays.asList(ONLY.split(",")).contains(part);
	}

	// ================================================================== arène

	/** Arène de pierre dans le ciel (41 x 41), loin du point d'apparition, avec quelques nuages de laine autour. */
	private static void arena(ClientGameTestContext ctx) {
		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			BlockPos spawn = level.getRespawnData().pos();
			ax = spawn.getX() + OFFSET;
			az = spawn.getZ();
			for (int dx = -3; dx <= 3; dx++) {
				for (int dz = -3; dz <= 3; dz++) {
					level.getChunk((ax >> 4) + dx, (az >> 4) + dz);
				}
			}
			BlockState stone = Blocks.SMOOTH_STONE.defaultBlockState();
			BlockState line = Blocks.CONCRETE.pick(DyeColor.WHITE).defaultBlockState();
			BlockState edge = Blocks.CONCRETE.pick(DyeColor.LIGHT_BLUE).defaultBlockState();
			for (int dx = -20; dx <= 20; dx++) {
				for (int dz = -20; dz <= 20; dz++) {
					BlockState b = Math.abs(dx) == 20 || Math.abs(dz) == 20 ? edge : dx % 5 == 0 || dz % 5 == 0 ? line : stone;
					level.setBlock(new BlockPos(ax + dx, FLOOR, az + dz), b, Block.UPDATE_CLIENTS);
				}
			}
			// nuages blancs en contrebas, pour le décor
			BlockState wool = Blocks.WOOL.pick(DyeColor.WHITE).defaultBlockState();
			int[][] puffs = {{-30, -8, -6}, {28, 6, -9}, {6, 32, -12}, {-14, 30, -7}, {34, -22, -10}, {-34, 18, -14}};
			for (int[] p : puffs) {
				for (int dx = -5; dx <= 5; dx++) {
					for (int dz = -3; dz <= 3; dz++) {
						for (int dy = 0; dy <= 2; dy++) {
							double r = dx * dx / 25.0 + dz * dz / 9.0 + dy * dy / 4.0;
							if (r <= 1.0 && (dx * 7 + dz * 3 + dy) % 5 != 0) {
								level.setBlock(new BlockPos(ax + p[0] + dx, FLOOR + p[2] + dy, az + p[1] + dz), wool, Block.UPDATE_CLIENTS);
							}
						}
					}
				}
			}
			log("arène en " + ax + " " + FLOOR + " " + az);
		});
		place(ctx, 0, 0, 0.0F, 0.0F);
		ctx.waitTicks(80);
		ctx.setScreen(() -> null);
	}

	// ================================================================== plans

	/** Breath Dial : bourrasque qui envoie valser trois cochons et des objets posés au sol. */
	private static void breath(ClientGameTestContext ctx) {
		place(ctx, 0, -8, 0.0F, 6.0F);
		pig(0, -4.6);
		pig(1.3, -3.8);
		pig(-1.4, -4.1);
		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			ItemStack[] stuff = {new ItemStack(Items.FEATHER), new ItemStack(Items.POPPY), new ItemStack(Items.DANDELION)};
			for (int i = 0; i < stuff.length; i++) {
				ItemEntity e = new ItemEntity(level, ax + 0.5 + (i - 1) * 0.8, FLOOR + 1.1, az + 0.5 - 5.8, stuff[i]);
				e.setNeverPickUp();
				e.setDeltaMovement(Vec3.ZERO);
				level.addFreshEntity(e);
			}
		});
		give(ctx, () -> Dials.charged(DialType.BREATH));
		double px = ax + 0.5, pz = az + 0.5 - 8;
		side(ctx, px + 7.5, FLOOR + 3.4, pz + 1.5, px, FLOOR + 1.6, pz + 4.5);
		burst(ctx, "01_breath_dial", 4, 34);
		clear();
	}

	/** Jet Dial : ruée de plus de dix blocs, vue de côté puis à la 1re personne. */
	private static void jet(ClientGameTestContext ctx) {
		place(ctx, -6, -15, 0.0F, -8.0F);
		give(ctx, () -> Dials.charged(DialType.JET));
		double px = ax + 0.5 - 6, pz = az + 0.5 - 15;
		side(ctx, px + 8.5, FLOOR + 3.0, pz + 6.5, px, FLOOR + 1.8, pz + 7.5);
		burst(ctx, "02_jet_dial", 4, 40);
		place(ctx, -6, -15, 0.0F, -8.0F);
		give(ctx, () -> Dials.charged(DialType.JET));
		vanilla(ctx, CameraType.FIRST_PERSON);
		burst(ctx, "02_jet_dial_1re_personne", 4, 34);
		clear();
	}

	/** Impact Dial : garde, une momie frappe et le coup est encaissé ; puis le coup est rendu, la momie s'envole. */
	private static void impact(ClientGameTestContext ctx) {
		place(ctx, 8, -6, 0.0F, 0.0F);
		give(ctx, () -> new ItemStack(Dials.item(DialType.IMPACT)));
		double px = ax + 0.5 + 8, pz = az + 0.5 - 6;
		side(ctx, px + 5.5, FLOOR + 2.8, pz + 0.6, px, FLOOR + 1.3, pz + 2.6);
		startAbsorb(ctx);
		ctx.waitTicks(6);
		int husk = mob(EntityTypes.HUSK, 8, -4.7, 200.0F);
		String clip = "03_impact_dial";
		freeze(ctx);
		film(ctx, clip, 8);
		hit(husk, 5.0F);
		film(ctx, clip, 18);
		hit(husk, 5.0F);
		film(ctx, clip, 16);
		unfreeze(ctx);
		server.runOnServer(s -> log("Impact : charge " + Dials.charge(player(s).getMainHandItem()) + " (" + player(s).getHealth() + " PV)"));
		stopAbsorb(ctx);
		aim(ctx, husk);
		ctx.waitTicks(4);
		freeze(ctx);
		film(ctx, clip, 4);
		ctx.getInput().pressMouse(RIGHT);
		ctx.waitTicks(2);
		film(ctx, clip, 30);
		unfreeze(ctx);
		report("impact");
		clear();
	}

	/** Reject Dial : un coup énorme, mais le contrecoup broie le porteur (vue de côté puis 1re personne). */
	private static void reject(ClientGameTestContext ctx) {
		for (int take = 0; take < 2; take++) {
			place(ctx, 8, 5, 0.0F, 0.0F);
			int target = pig(8, 7.4);
			pig(9.8, 8.6);
			pig(6.2, 8.4);
			give(ctx, () -> Dials.charged(DialType.REJECT));
			double px = ax + 0.5 + 8, pz = az + 0.5 + 5;
			if (take == 0) {
				side(ctx, px + 10.5, FLOOR + 4.2, pz + 0.5, px, FLOOR + 1.5, pz + 2.5);
			} else {
				vanilla(ctx, CameraType.FIRST_PERSON);
			}
			aim(ctx, target);
			ctx.waitTicks(4);
			burst(ctx, take == 0 ? "04_reject_dial" : "04_reject_dial_1re_personne", 4, take == 0 ? 30 : 50);
			report("reject");
			clear();
		}
	}

	/** Flame Dial : il avale le feu de feux de camp (accroupi), puis crache un lance-flammes sur deux cochons. */
	private static void flame(ClientGameTestContext ctx) {
		// charge : entre des feux de camp
		server.runOnServer(s -> {
			for (int[] c : new int[][] {{-15, 12}, {-9, 12}, {-12, 15}, {-12, 9}, {-14, 14}, {-10, 14}}) {
				s.overworld().setBlock(new BlockPos(ax + c[0], FLOOR + 1, az + c[1]), Blocks.CAMPFIRE.defaultBlockState(), Block.UPDATE_ALL);
			}
		});
		place(ctx, -12, 12, 0.0F, 25.0F);
		give(ctx, () -> new ItemStack(Dials.item(DialType.FLAME)));
		double px = ax + 0.5 - 12, pz = az + 0.5 + 12;
		side(ctx, px + 3.0, FLOOR + 2.3, pz - 2.6, px, FLOOR + 1.0, pz + 0.2);
		startAbsorb(ctx);
		ctx.waitTicks(3);
		freeze(ctx);
		film(ctx, "05_flame_dial_charge", 44);
		unfreeze(ctx);
		stopAbsorb(ctx);
		server.runCommand("fill " + (ax - 16) + " " + (FLOOR + 1) + " " + (az + 8) + " " + (ax - 8) + " " + (FLOOR + 1) + " " + (az + 16)
				+ " air replace campfire");
		clear();
		// lance-flammes : de côté, puis à la 1re personne
		for (int take = 0; take < 2; take++) {
			place(ctx, -8, -7, 0.0F, 0.0F);
			int target = pig(-8, -3.4);
			pig(-6.9, -2.4);
			give(ctx, () -> Dials.charged(DialType.FLAME));
			double qx = ax + 0.5 - 8, qz = az + 0.5 - 7;
			if (take == 0) {
				side(ctx, qx + 7.0, FLOOR + 3.0, qz + 1.2, qx, FLOOR + 1.4, qz + 3.6);
			} else {
				vanilla(ctx, CameraType.FIRST_PERSON);
			}
			aim(ctx, target);
			ctx.waitTicks(4);
			hold(ctx, take == 0 ? "05_flame_dial" : "05_flame_dial_1re_personne", 4, 44, 14);
			report("flame");
			clear();
		}
	}

	/** Axe Dial : lame d'air qui traverse deux cochons et tranche une haie de feuilles. */
	private static void axe(ClientGameTestContext ctx) {
		place(ctx, 4, -14, 0.0F, 0.0F);
		pig(4, -8);
		pig(4.3, -3.5);
		server.runOnServer(s -> {
			for (int dx = -2; dx <= 2; dx++) {
				for (int dy = 1; dy <= 3; dy++) {
					s.overworld().setBlock(new BlockPos(ax + 4 + dx, FLOOR + dy, az + 2), Blocks.OAK_LEAVES.defaultBlockState()
							.setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true), Block.UPDATE_ALL);
				}
			}
		});
		give(ctx, () -> Dials.charged(DialType.AXE));
		double px = ax + 0.5 + 4, pz = az + 0.5 - 14;
		face(ctx, 0.0F, 2.0F);
		side(ctx, px + 7.5, FLOOR + 2.9, pz + 6.0, px, FLOOR + 1.4, pz + 8.0);
		burst(ctx, "06_axe_dial", 4, 32);
		report("axe");
		server.runCommand("fill " + (ax + 1) + " " + (FLOOR + 1) + " " + (az + 2) + " " + (ax + 7) + " " + (FLOOR + 4) + " " + (az + 2) + " air");
		clear();
	}

	/** Lamp Dial, de nuit : la lumière suit le porteur, le cochon visé brille, la momie proche est éblouie. */
	private static void lamp(ClientGameTestContext ctx) {
		// une pièce fermée, noire : murs et toit de briques de deepslate
		server.runCommand("fill " + (ax - 5) + " " + (FLOOR + 1) + " " + (az + 2) + " " + (ax + 5) + " " + (FLOOR + 5) + " " + (az + 14)
				+ " deepslate_bricks hollow");
		server.runCommand("time set 18000");
		place(ctx, 0, 5, 0.0F, 0.0F);
		int target = pig(0, 11);
		mob(EntityTypes.HUSK, 2.2, 9.5, 200.0F);
		give(ctx, () -> Dials.charged(DialType.LAMP));
		double px = ax + 0.5, pz = az + 0.5 + 5;
		side(ctx, px - 3.6, FLOOR + 3.4, pz - 1.8, px + 0.6, FLOOR + 1.2, pz + 3.5);
		aim(ctx, target);
		ctx.waitTicks(10);
		hold(ctx, "07_lamp_dial", 10, 56, 16);
		report("lamp");
		server.runCommand("time set 6000");
		server.runCommand("fill " + (ax - 5) + " " + (FLOOR + 1) + " " + (az + 2) + " " + (ax + 5) + " " + (FLOOR + 5) + " " + (az + 14) + " air");
		clear();
	}

	/** Tone Dial (1re personne) : il enregistre trois notes de blocs musicaux, puis les rejoue. */
	private static void tone(ClientGameTestContext ctx) {
		BlockPos[] notes = {new BlockPos(ax - 2, FLOOR + 1, az - 12), new BlockPos(ax, FLOOR + 1, az - 11), new BlockPos(ax + 2, FLOOR + 1, az - 12)};
		int[] pitch = {6, 10, 13};
		server.runOnServer(s -> {
			for (int i = 0; i < notes.length; i++) {
				s.overworld().setBlock(notes[i].below(), Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
				s.overworld().setBlock(notes[i], Blocks.NOTE_BLOCK.defaultBlockState().setValue(NoteBlock.INSTRUMENT, NoteBlockInstrument.BELL)
						.setValue(NoteBlock.NOTE, pitch[i]), Block.UPDATE_ALL);
			}
		});
		place(ctx, 0, -17, 0.0F, 12.0F);
		give(ctx, () -> new ItemStack(Dials.item(DialType.TONE)));
		vanilla(ctx, CameraType.FIRST_PERSON);
		String clip = "08_tone_dial_1re_personne";
		startAbsorb(ctx);
		ctx.waitTicks(4);
		freeze(ctx);
		film(ctx, clip, 6);
		for (BlockPos p : notes) {
			server.runOnServer(s -> s.overworld().blockEvent(p, Blocks.NOTE_BLOCK, 0, 0));
			film(ctx, clip, 9);
		}
		film(ctx, clip, 8);
		unfreeze(ctx);
		stopAbsorb(ctx);
		server.runOnServer(s -> log("Tone : " + Dials.tone(player(s).getMainHandItem()).size() + " sons enregistrés"));
		freeze(ctx);
		film(ctx, clip, 4);
		ctx.getInput().pressMouse(RIGHT);
		ctx.waitTicks(2);
		film(ctx, clip, 34);
		unfreeze(ctx);
		server.runOnServer(s -> {
			for (BlockPos p : notes) {
				s.overworld().setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
				s.overworld().setBlock(p.below(), Blocks.SMOOTH_STONE.defaultBlockState(), Block.UPDATE_ALL);
			}
		});
		clear();
	}

	/** Milky Dial : en marchant, une route de nuage se déroule au-dessus du vide ; on lève les yeux, elle monte. */
	private static void milky(ClientGameTestContext ctx) {
		place(ctx, -6, -17, 180.0F, 8.0F);
		give(ctx, () -> Dials.charged(DialType.MILKY));
		double px = ax + 0.5 - 6, pz = az + 0.5 - 17;
		side(ctx, px + 8.5, FLOOR + 3.4, pz - 6.5, px, FLOOR + 1.6, pz - 7.5);
		String clip = "09_milky_dial";
		freeze(ctx);
		film(ctx, clip, 4);
		ctx.getInput().holdMouse(RIGHT);
		ctx.getInput().holdKey(o -> o.keyUp);
		ctx.getInput().holdKey(o -> o.keySprint);
		ctx.waitTicks(2);
		film(ctx, clip, 30);
		face(ctx, 180.0F, -28.0F);
		ctx.getInput().holdKey(o -> o.keyJump);
		film(ctx, clip, 40);
		ctx.getInput().releaseKey(o -> o.keyJump);
		ctx.getInput().releaseKey(o -> o.keySprint);
		ctx.getInput().releaseKey(o -> o.keyUp);
		ctx.getInput().releaseMouse(RIGHT);
		ctx.waitTicks(2);
		film(ctx, clip, 10);
		unfreeze(ctx);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			log(String.format(Locale.ROOT, "Milky : joueur en z %.1f (bord %d), y %.1f", p.getZ(), az - 20, p.getY()));
		});
		// le joueur redescend sur l'arène
		clear();
		place(ctx, 0, 0, 0.0F, 0.0F);
	}

	/** Heat Dial : la glace et la neige fondent, la viande crue posée au sol cuit. */
	private static void heat(ClientGameTestContext ctx) {
		place(ctx, 12, 12, 0.0F, 30.0F);
		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			// glace dans le sol, sur un bloc de pierre : l'eau de fonte reste dans son trou
			for (BlockPos ice : new BlockPos[] {new BlockPos(ax + 14, FLOOR, az + 14), new BlockPos(ax + 11, FLOOR, az + 15)}) {
				level.setBlock(ice.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
				level.setBlock(ice, Blocks.ICE.defaultBlockState(), Block.UPDATE_ALL);
			}
			level.setBlock(new BlockPos(ax + 10, FLOOR + 1, az + 13), Blocks.SNOW_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
			level.setBlock(new BlockPos(ax + 14, FLOOR + 1, az + 12), Blocks.SNOW_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
			ItemStack[] food = {new ItemStack(Items.BEEF, 2), new ItemStack(Items.PORKCHOP), new ItemStack(Items.CHICKEN)};
			double[][] at = {{12.5, 13.9}, {11.6, 13.4}, {13.4, 13.5}};
			for (int i = 0; i < food.length; i++) {
				ItemEntity e = new ItemEntity(level, ax + at[i][0], FLOOR + 1.1, az + at[i][1], food[i]);
				e.setNeverPickUp();
				e.setDeltaMovement(Vec3.ZERO);
				level.addFreshEntity(e);
			}
		});
		give(ctx, () -> Dials.charged(DialType.HEAT));
		double px = ax + 0.5 + 12, pz = az + 0.5 + 12;
		side(ctx, px + 4.0, FLOOR + 3.4, pz + 5.5, px, FLOOR + 0.8, pz + 1.4);
		ctx.waitTicks(8);
		hold(ctx, "10_heat_dial", 6, 60, 10);
		report("heat");
		server.runCommand("fill " + (ax + 6) + " " + FLOOR + " " + (az + 6) + " " + (ax + 19) + " " + FLOOR + " " + (az + 19) + " smooth_stone replace water");
		server.runCommand("fill " + (ax + 6) + " " + (FLOOR + 1) + " " + (az + 6) + " " + (ax + 19) + " " + (FLOOR + 1) + " " + (az + 19) + " air replace water");
		clear();
	}

	/** Eisen Dial : un mur de nuage de fer se dresse ; une volée de flèches s'y plante. */
	private static void eisen(ClientGameTestContext ctx) {
		place(ctx, -10, 2, 90.0F, 0.0F);
		give(ctx, () -> Dials.charged(DialType.EISEN));
		double px = ax + 0.5 - 10, pz = az + 0.5 + 2;
		side(ctx, px - 3.0, FLOOR + 3.4, pz + 8.5, px - 4.5, FLOOR + 1.8, pz);
		String clip = "11_eisen_dial";
		freeze(ctx);
		film(ctx, clip, 4);
		ctx.getInput().pressMouse(RIGHT);
		ctx.waitTicks(2);
		film(ctx, clip, 14);
		for (int i = 0; i < 4; i++) {
			double y = FLOOR + 1.4 + (i % 2) * 1.1, z = pz - 1.4 + i * 0.9;
			server.runCommand(String.format(Locale.ROOT, "summon minecraft:arrow %.2f %.2f %.2f {Motion:[1.7d,0.04d,0.0d]}", px - 15.0, y, z));
		}
		film(ctx, clip, 26);
		unfreeze(ctx);
		int n = server.computeOnServer(s -> {
			int c = 0;
			for (BlockPos p : BlockPos.betweenClosed(ax - 16, FLOOR, az - 4, ax - 10, FLOOR + 6, az + 8)) {
				if (s.overworld().getBlockState(p).is(Dials.EISEN_CLOUD)) {
					c++;
				}
			}
			return c;
		});
		log("Eisen : " + n + " blocs de nuage de fer");
		server.runCommand("kill @e[type=minecraft:arrow]");
		clear();
	}

	// ================================================================== prises

	/** Dial BURST : monde figé, quelques images, clic droit, puis la suite filmée. */
	private static void burst(ClientGameTestContext ctx, String clip, int before, int after) {
		freeze(ctx);
		film(ctx, clip, before);
		ctx.getInput().pressMouse(RIGHT);
		ctx.waitTicks(2);
		film(ctx, clip, after);
		unfreeze(ctx);
	}

	/** Dial HOLD : clic droit maintenu pendant ticks, puis relâché et la suite filmée. */
	private static void hold(ClientGameTestContext ctx, String clip, int before, int ticks, int after) {
		freeze(ctx);
		film(ctx, clip, before);
		ctx.getInput().holdMouse(RIGHT);
		ctx.waitTicks(2);
		film(ctx, clip, ticks);
		ctx.getInput().releaseMouse(RIGHT);
		ctx.waitTicks(2);
		film(ctx, clip, after);
		unfreeze(ctx);
	}

	/** Accroupi + clic droit maintenu : absorption (le monde tourne, pour que le serveur sache qu'on est accroupi). */
	private static void startAbsorb(ClientGameTestContext ctx) {
		ctx.getInput().holdKey(o -> o.keyShift);
		ctx.waitTicks(4);
		ctx.getInput().holdMouse(RIGHT);
	}

	private static void stopAbsorb(ClientGameTestContext ctx) {
		ctx.getInput().releaseMouse(RIGHT);
		ctx.waitTicks(2);
		ctx.getInput().releaseKey(o -> o.keyShift);
		ctx.waitTicks(6);
	}

	// ================================================================== tournage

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

	/** Un tick de jeu (serveur puis client), puis SUB images à des instants intermédiaires. */
	private static void film(ClientGameTestContext ctx, String video, int ticks) {
		Path dir = OUT.resolve(video);
		for (int t = 0; t < ticks; t++) {
			server.runCommand("tick step 1");
			ctx.waitTicks(3);
			for (int k = 0; k < SUB; k++) {
				int n = FRAMES.merge(video, 1, Integer::sum) - 1;
				ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "f%05d", n)).withDeltaTicks(k / (float) SUB).withSize(W, H)
						.withDestinationDir(dir).disableCounterPrefix());
			}
		}
	}

	/** Caméra fixe (le joueur est dessiné), interface masquée. */
	private static void side(ClientGameTestContext ctx, double ex, double ey, double ez, double tx, double ty, double tz) {
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		TestCamera.hideHud = true;
		TestCamera.lookAt(ex, ey, ez, tx, ty, tz);
		ctx.waitTicks(2);
	}

	/** Caméra du jeu (1re personne), interface visible. */
	private static void vanilla(ClientGameTestContext ctx, CameraType type) {
		TestCamera.active = false;
		TestCamera.hideHud = false;
		ctx.runOnClient(mc -> {
			mc.options.setCameraType(type);
			mc.particleEngine.clearParticles();
		});
		ctx.waitTicks(2);
	}

	// ================================================================== mise en scène

	/** Le joueur au point (dx, dz) de l'arène, tourné (yaw, pitch). */
	private static void place(ClientGameTestContext ctx, double dx, double dz, float yaw, float pitch) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.setDeltaMovement(Vec3.ZERO);
			p.resetFallDistance();
			p.teleportTo(s.overworld(), ax + 0.5 + dx, FLOOR + 1, az + 0.5 + dz, Set.of(), yaw, pitch, true);
		});
		ctx.waitTicks(4);
		face(ctx, yaw, pitch);
	}

	private static void face(ClientGameTestContext ctx, float yaw, float pitch) {
		ctx.runOnClient(mc -> {
			if (mc.player != null) {
				mc.player.setYRot(yaw);
				mc.player.setXRot(pitch);
				mc.player.yRotO = yaw;
				mc.player.xRotO = pitch;
				mc.player.setYHeadRot(yaw);
				mc.player.yBodyRot = yaw;
			}
		});
		ctx.waitTicks(3);
	}

	/** Tourne la tête du joueur (côté client, comme la souris) vers le milieu de l'entité. */
	private static void aim(ClientGameTestContext ctx, int id) {
		ctx.runOnClient(mc -> {
			Entity e = mc.level == null ? null : mc.level.getEntity(id);
			if (e == null || mc.player == null) {
				return;
			}
			Vec3 from = mc.player.getEyePosition();
			Vec3 to = e.getBoundingBox().getCenter();
			double dx = to.x - from.x, dy = to.y - from.y, dz = to.z - from.z;
			float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
			float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
			mc.player.setYRot(yaw);
			mc.player.setXRot(pitch);
			mc.player.yRotO = yaw;
			mc.player.xRotO = pitch;
			mc.player.setYHeadRot(yaw);
		});
	}

	/** Le Dial donné dans la case 1 de la barre, en main. */
	private static void give(ClientGameTestContext ctx, Supplier<ItemStack> stack) {
		server.runOnServer(s -> {
			var inv = player(s).getInventory();
			inv.setSelectedSlot(0);
			inv.setItem(0, stack.get());
		});
		ctx.getInput().pressKey(InputConstants.KEY_1);
		ctx.waitTicks(4);
	}

	/** Cochon de 200 PV qui ne marche pas (lenteur XI) mais vole quand on le frappe, tourné vers le joueur. */
	private static int pig(double dx, double dz) {
		return mob(EntityTypes.PIG, dx, dz, 200.0F);
	}

	private static int mob(EntityType<? extends Mob> type, double dx, double dz, float health) {
		return server.computeOnServer(s -> {
			ServerLevel level = s.overworld();
			Mob m = type.create(level, EntitySpawnReason.COMMAND);
			m.snapTo(ax + 0.5 + dx, FLOOR + 1, az + 0.5 + dz, 180.0F, 0.0F);
			m.setYHeadRot(180.0F);
			m.yBodyRot = 180.0F;
			m.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
			m.setHealth(health);
			m.setSilent(true);
			m.setPersistenceRequired();
			m.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 1000000, 10, false, false));
			level.addFreshEntity(m);
			return m.getId();
		});
	}

	/** La momie frappe le joueur (bras levé, coup de face). */
	private static void hit(int attacker, float damage) {
		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			if (level.getEntity(attacker) instanceof LivingEntity a) {
				a.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				player(s).hurtServer(level, level.damageSources().mobAttack(a), damage);
			}
		});
	}

	/** Vie perdue, feu et éblouissement des créatures autour de l'arène. */
	private static void report(String name) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			StringBuilder sb = new StringBuilder(name + " :");
			for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, new AABB(ax - 30, FLOOR - 40, az - 30, ax + 30, FLOOR + 30, az + 30),
					e -> !(e instanceof Player))) {
				sb.append(String.format(Locale.ROOT, " [%s -%.1f PV%s%s%s]", e.getType().toShortString(), e.getMaxHealth() - e.getHealth(),
						e.isOnFire() ? ", en feu" : "", e.hasEffect(MobEffects.GLOWING) ? ", brille" : "",
						e.hasEffect(MobEffects.BLINDNESS) ? ", ébloui" : ""));
			}
			sb.append(String.format(Locale.ROOT, " | joueur %.1f PV", p.getHealth()));
			log(sb.toString());
		});
	}

	/** Fin d'un plan : créatures, objets et flèches retirés, joueur soigné, main vide. */
	private static void clear() {
		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			for (Entity e : level.getEntitiesOfClass(Entity.class, new AABB(ax - 60, FLOOR - 60, az - 60, ax + 60, FLOOR + 40, az + 60),
					e -> !(e instanceof Player))) {
				e.discard();
			}
			ServerPlayer p = player(s);
			p.removeAllEffects();
			p.clearFire();
			p.setHealth(20.0F);
			p.getFoodData().setFoodLevel(20);
			p.getInventory().setItem(0, ItemStack.EMPTY);
		});
		server.runCommand("fill " + (ax - 20) + " " + (FLOOR + 1) + " " + (az - 20) + " " + (ax + 20) + " " + (FLOOR + 3) + " " + (az + 20) + " air replace fire");
	}

	private static void log(String msg) {
		System.out.println("[DialVideo] " + msg);
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
