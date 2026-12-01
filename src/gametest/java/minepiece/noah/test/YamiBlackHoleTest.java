package minepiece.noah.test;

import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.yami.YamiConfig;
import minepiece.noah.ability.yami.YamiPose;
import minepiece.noah.ability.yami.YamiReserve;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * Test en jeu, avec les VRAIES touches, du Black Hole (X maintenu) et de la Tornade des Ténèbres (V) du Yami Yami no Mi.
 * Scène : prairie avec une colline en marches (+x), une fosse (-x), trois chênes, herbes et fleurs, un coffre et de
 * l'obsidienne (jamais aspirés), des objets au sol, des husks, une vache et un husk nommé (épargné).
 * Vérifications dans le journal (lignes "[YAMI-TEST]") ; captures préfixe yamibh_.
 *   ./gradlew runClientGameTest   (entrypoint minepiece.noah.test.YamiBlackHoleTest dans src/gametest/resources/fabric.mod.json)
 */
public class YamiBlackHoleTest implements FabricClientGameTest {
	private static final int OFFSET = 400;
	private static double cx, cy, cz;
	private static int px, py, pz;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			ctx.setScreen(() -> null);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamerule random_tick_speed 0");
			server.runCommand("gamerule mob_drops false");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.setAttached(ModAttachments.FRUIT, DevilFruit.YAMI_YAMI_NO_MI);
				// joueur de niveau 12 : X (6) et V (12, Tornade des Ténèbres, plus une ultime au niveau 25) doivent marcher
				p.setAttached(ModAttachments.LEVEL, new minepiece.noah.data.PlayerLevel(12, 0L));
				System.out.println("[YAMI-TEST] niveaux requis W X C V : " + java.util.Arrays.toString(YamiConfig.get().unlockLevels)
						+ (YamiConfig.get().unlockLevels[2] <= 12 ? " (C, la tornade, au niveau 12) OK" : " ECHEC"));
				ServerLevel level = (ServerLevel) p.level();
				int x = p.getBlockX() + OFFSET, z = p.getBlockZ();
				level.getChunk(x >> 4, z >> 4);
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				px = x;
				py = y;
				pz = z;
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				p.teleportTo(level, cx, cy, cz, java.util.Set.of(), 0.0F, 20.0F, true);
			});
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			server.runOnServer(s -> buildScene(player(s)));
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> mc.options.fov().set(70));
			server.runCommand("gamemode survival @a");
			// le joueur du test ne doit pas mourir sous les coups des husks (les ténèbres, elles, ne le touchent pas)
			server.runCommand("effect give @a minecraft:resistance infinite 4 true");
			server.runCommand("effect give @a minecraft:saturation infinite 0 true");
			spawnCreatures(server);
			ctx.waitTicks(20);

			blackHole(ctx, server);
			tornado(ctx, server);
			liberation(ctx, server);
			capacity(ctx, server);
			interruption(ctx, server);
		}
	}

	// ------------------------------------------------------------------ X : Black Hole (touche maintenue)

	private static void blackHole(ClientGameTestContext ctx, TestServerContext server) {
		int[] world0 = new int[1];
		int[] tree0 = new int[2];
		int[] reserve0 = new int[1];
		double[] dist0 = new double[1];
		server.runOnServer(s -> {
			world0[0] = countWorld(s);
			int[] t = countTrees(s);
			tree0[0] = t[0];
			tree0[1] = t[1];
			reserve0[0] = YamiReserve.of(player(s)).blockCount();
			dist0[0] = meanHuskDistance(s);
			FruitAbilities.resetCooldowns(player(s));
		});
		log("départ : " + world0[0] + " blocs dans la scène, arbres " + tree0[0] + " feuilles / " + tree0[1] + " bûches");
		// caméra de côté, au ras du sol : la main droite qui descend et se pose
		TestCamera.lookAt(cx - 3.2, cy + 0.9, cz + 1.3, cx - 0.3, cy + 0.4, cz + 0.6);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.waitTicks(3);
		ctx.getInput().holdKey(InputConstants.KEY_X);
		int[] firstLeaf = {-1};
		int[] firstLog = {-1};
		int[] poseSeen = {0};
		int[] totals = new int[4];
		for (int t = 1; t <= 220; t++) {
			ctx.waitTicks(1);
			final int tt = t;
			server.runOnServer(s -> {
				int[] tr = countTrees(s);
				if (firstLeaf[0] < 0 && tr[0] < tree0[0]) {
					firstLeaf[0] = tt;
				}
				if (firstLog[0] < 0 && tr[1] < tree0[1]) {
					firstLog[0] = tt;
				}
				if (YamiPose.pose(player(s)) == YamiPose.BLACK_HOLE) {
					poseSeen[0]++;
				}
				int r = YamiReserve.of(player(s)).total();
				if (tt == 50) totals[0] = r;
				if (tt == 100) totals[1] = r;
				if (tt == 150) totals[2] = r;
				if (tt == 220) totals[3] = r;
			});
			switch (t) {
				case 3, 6, 12 -> ctx.takeScreenshot("yamibh_1_main_au_sol_t" + t);
				case 30 -> {
					ctx.takeScreenshot("yamibh_1_main_au_sol_t" + t);
					// de côté, au ras de la mer noire : le premier chêne englouti par le bas
					TestCamera.lookAt(cx + 9, cy + 3.5, cz + 4, cx, cy + 2.2, cz + 10);
				}
				case 44, 50, 56, 62, 68, 74 -> ctx.takeScreenshot("yamibh_2_arbre_t" + t);
				case 78 -> TestCamera.lookAt(cx - 15, cy + 13, cz - 9, cx + 1, cy, cz + 9);
				case 90, 120, 150, 190 -> ctx.takeScreenshot("yamibh_2_maree_t" + t);
				case 200 -> {
					// vue du joueur (3e personne, HUD : jauge des ténèbres)
					TestCamera.active = false;
					ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
				}
				case 205 -> ctx.takeScreenshot("yamibh_3_jauge_3p_t" + t);
				case 212 -> {
					ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
				}
				case 216 -> ctx.takeScreenshot("yamibh_3_jauge_1p_t" + t);
				default -> {
				}
			}
		}
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.getInput().releaseKey(InputConstants.KEY_X);
		TestCamera.lookAt(cx - 15, cy + 13, cz - 9, cx + 1, cy, cz + 9);
		ctx.waitTicks(10);
		ctx.takeScreenshot("yamibh_4_retrait_t10");
		ctx.waitTicks(16);
		ctx.takeScreenshot("yamibh_4_retrait_t26");
		TestCamera.lookAt(cx - 3.2, cy + 0.9, cz + 1.3, cx - 0.3, cy + 0.4, cz + 0.6);
		ctx.waitTicks(10);
		ctx.takeScreenshot("yamibh_4_releve_t36");
		ctx.waitTicks(20);
		ctx.takeScreenshot("yamibh_4_releve_t56");
		TestCamera.active = false;
		int[] world1 = new int[1];
		int[] res1 = new int[1];
		server.runOnServer(s -> {
			world1[0] = countWorld(s);
			res1[0] = YamiReserve.of(player(s)).blockCount();
		});
		ctx.waitTicks(60);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			YamiReserve r = YamiReserve.of(p);
			int world2 = countWorld(s);
			int[] tr = countTrees(s);
			int removed = world0[0] - world1[0];
			int stored = r.blockCount() - reserve0[0];
			log("pose main au sol pendant " + poseSeen[0] + " ticks sur 220" + (poseSeen[0] > 200 ? " OK" : " ECHEC"));
			log("réserve pendant le maintien : t50=" + totals[0] + " t100=" + totals[1] + " t150=" + totals[2] + " t220=" + totals[3]
					+ (totals[0] < totals[1] && totals[1] < totals[2] ? " (grandit) OK" : " ECHEC"));
			log("arbres : première feuille aspirée à t" + firstLeaf[0] + ", première bûche à t" + firstLog[0] + ", restent "
					+ tr[0] + " feuilles / " + tr[1] + " bûches" + (firstLog[0] > 0 && firstLog[0] <= firstLeaf[0] ? " (par le tronc : l'arbre s'enfonce par le bas) OK" : " ECHEC"));
			log("conservation : " + removed + " blocs retirés du monde, " + stored + " blocs ajoutés à la réserve"
					+ (removed == stored && removed > 0 ? " OK" : " ECHEC"));
			log("après relâchement : " + world1[0] + " -> " + world2 + " blocs (plus rien n'est aspiré)" + (world1[0] == world2 ? " OK" : " ECHEC"));
			log("réserve gardée après l'attaque : " + r.total() + " (" + r.blocks().size() + " types : " + r.blocks() + "), objets "
					+ r.items().size() + ", créatures englouties " + r.entities() + (r.total() == res1[0] + r.items().stream().mapToInt(ItemStack::getCount).sum() ? " OK" : " (objets inclus)"));
			ServerLevel level = (ServerLevel) p.level();
			log("relief : fleur en haut de la colline " + (level.getBlockState(new BlockPos(px + 12, py + 3, pz + 7)).isAir() ? "engloutie OK" : "toujours là ECHEC")
					+ ", fleur au fond de la fosse " + (level.getBlockState(new BlockPos(px - 10, py - 2, pz + 7)).isAir() ? "engloutie OK" : "toujours là ECHEC"));
			log("protections : coffre " + (level.getBlockState(new BlockPos(px + 3, py, pz + 5)).is(Blocks.CHEST) ? "intact OK" : "ECHEC")
					+ ", obsidienne " + (level.getBlockState(new BlockPos(px - 3, py, pz + 5)).is(Blocks.OBSIDIAN) ? "intacte OK" : "ECHEC"));
			List<Husk> husks = husks(s);
			long named = husks.stream().filter(h -> h.hasCustomName()).count();
			log("créatures : distance moyenne des husks " + String.format("%.1f", dist0[0]) + " -> englouties " + r.entities()
					+ ", husk nommé " + (named == 1 ? "épargné OK" : "ECHEC") + ", vaches restantes " + cows(s).size()
					+ ", objets au sol restants " + level.getEntitiesOfClass(ItemEntity.class, new AABB(cx - 30, cy - 5, cz - 30, cx + 30, cy + 20, cz + 40)).size()
					+ (r.entities() >= 2 ? " OK" : " ECHEC"));
			boolean rooted = p.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(minepiece.noah.MinePiece.id("yami_black_hole_root")) != null;
			log("le joueur peut de nouveau bouger : " + (!rooted ? "OK" : "ECHEC"));
		});
	}

	// ------------------------------------------------------------------ V : Tornade des Ténèbres

	private static void tornado(ClientGameTestContext ctx, TestServerContext server) {
		// on dégage la vue (le husk nommé épargné par Black Hole était juste devant le joueur)
		server.runCommand("kill @e[type=minecraft:husk]");
		ctx.waitTicks(30);
		for (String pos : new String[] {"~0 ~ ~15", "~4 ~ ~19", "~-4 ~ ~21", "~1 ~ ~25"}) {
			summon(server, "minecraft:husk", pos, 60, null);
		}
		int[] before = new int[1];
		double[] hp0 = new double[1];
		server.runOnServer(s -> {
			before[0] = YamiReserve.of(player(s)).total();
			hp0[0] = husks(s).stream().filter(h -> !h.hasCustomName()).mapToDouble(LivingEntity::getHealth).sum();
			FruitAbilities.resetCooldowns(player(s));
			player(s).teleportTo((ServerLevel) player(s).level(), cx, cy, cz, java.util.Set.of(), 0.0F, 0.0F, true);
		});
		ctx.waitTicks(20);
		// caméra de trois quarts face : les ténèbres jaillissent du dos du joueur, son corps se change en ténèbres
		TestCamera.lookAt(cx + 3.2, cy + 1.9, cz + 4.2, cx, cy + 1.5, cz);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.waitTicks(3);
		ctx.getInput().pressKey(InputConstants.KEY_C);
		int[] reserveAt = new int[4];
		int k = 0;
		for (int t = 1; t <= 200; t++) {
			ctx.waitTicks(1);
			if (t == 6 || t == 14 || t == 24) {
				ctx.takeScreenshot("yamibh_5_tornade_lancement_t" + t);
			}
			if (t == 25) {
				// de côté, plus loin : la tornade qui sort du dos et s'élève au-dessus de lui
				TestCamera.lookAt(cx + 13, cy + 6, cz + 3, cx, cy + 7, cz - 1);
			}
			if (t == 32) {
				ctx.takeScreenshot("yamibh_5_tornade_dos_t" + t);
			}
			if (t == 36) {
				TestCamera.lookAt(cx - 16, cy + 9, cz - 10, cx + 1, cy + 6, cz + 8);
			}
			if (t == 40 || t == 70 || t == 100 || t == 130) {
				ctx.takeScreenshot("yamibh_6_tornade_t" + t);
				final int idx = k++;
				server.runOnServer(s -> reserveAt[idx] = YamiReserve.of(player(s)).total());
			}
			if (t == 135) {
				TestCamera.active = false;
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			}
			if (t == 140) {
				ctx.takeScreenshot("yamibh_7_tornade_jauge_t" + t);
			}
		}
		ctx.waitTicks(60);
		server.runOnServer(s -> {
			int after = YamiReserve.of(player(s)).total();
			double hp = husks(s).stream().filter(h -> !h.hasCustomName()).mapToDouble(LivingEntity::getHealth).sum();
			log("tornade : réserve " + before[0] + " -> " + reserveAt[0] + " -> " + reserveAt[1] + " -> " + reserveAt[2] + " -> " + reserveAt[3]
					+ " -> " + after + (before[0] > 0 && after == 0 && reserveAt[0] >= reserveAt[1] && reserveAt[1] >= reserveAt[2] ? " (se vide) OK" : " ECHEC"));
			log("tornade : vie totale des husks visés " + String.format("%.0f", hp0[0]) + " -> " + String.format("%.0f", hp)
					+ (hp < hp0[0] ? " OK" : " ECHEC"));
		});
		// réserve vide : V ne crée rien
		server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
		ctx.waitTicks(2);
		ctx.getInput().pressKey(InputConstants.KEY_C);
		ctx.waitTicks(10);
		server.runOnServer(s -> log("C avec la réserve vide : pose " + YamiPose.pose(player(s))
				+ (YamiPose.pose(player(s)) != YamiPose.TORNADO ? " (rien ne part) OK" : " ECHEC")));
	}

	/** V tapée (appui très bref) : un tout petit Soleil Noir part ; il consomme la réserve des créatures englouties. */
	private static void liberation(ClientGameTestContext ctx, TestServerContext server) {
		double[] before = new double[1];
		server.runOnServer(s -> {
			// le Soleil Noir est l'ultime : niveau 25 requis
			player(s).setAttached(ModAttachments.LEVEL, new minepiece.noah.data.PlayerLevel(25, 0L));
			FruitAbilities.resetCooldowns(player(s));
			before[0] = minepiece.noah.ability.yami.YamiAbilities.stock(player(s));
		});
		ctx.waitTicks(2);
		ctx.getInput().pressKey(InputConstants.KEY_V);
		ctx.waitTicks(8);
		ctx.takeScreenshot("yamibh_7_V_soleil_noir_tape");
		ctx.waitTicks(40);
		server.runOnServer(s -> log("V tapée = petit Soleil Noir : réserve des créatures " + before[0] + " -> " + minepiece.noah.ability.yami.YamiAbilities.stock(player(s))
				+ (before[0] > 0 && minepiece.noah.ability.yami.YamiAbilities.stock(player(s)) == 0.0 ? " OK" : " ECHEC")));
	}

	// ------------------------------------------------------------------ limite de capacité

	private static void capacity(ClientGameTestContext ctx, TestServerContext server) {
		server.runCommand("kill @e[type=minecraft:husk]");
		ctx.waitTicks(40);
		server.runOnServer(s -> {
			buildScene(player(s));
			YamiConfig.get().reserveCapacity = 25;
			FruitAbilities.resetCooldowns(player(s));
			player(s).teleportTo((ServerLevel) player(s).level(), cx, cy, cz, java.util.Set.of(), 0.0F, 20.0F, true);
		});
		ctx.waitTicks(20);
		ctx.getInput().holdKey(InputConstants.KEY_X);
		ctx.waitTicks(140);
		ctx.takeScreenshot("yamibh_8_reserve_pleine");
		ctx.getInput().releaseKey(InputConstants.KEY_X);
		ctx.waitTicks(50);
		server.runOnServer(s -> {
			int total = YamiReserve.of(player(s)).total();
			log("capacité 25 : réserve " + total + (total == 25 ? " (pleine, plus rien n'est absorbé) OK" : " ECHEC"));
			YamiConfig.get().reserveCapacity = 1000;
		});
	}

	// ------------------------------------------------------------------ interruption

	private static void interruption(ClientGameTestContext ctx, TestServerContext server) {
		summon(server, "minecraft:husk", "~0 ~ ~4", 200, null);
		server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
		ctx.waitTicks(10);
		ctx.getInput().holdKey(InputConstants.KEY_X);
		ctx.waitTicks(45);
		int[] before = new int[1];
		server.runOnServer(s -> {
			before[0] = YamiReserve.of(player(s)).total();
			// le fruit est retiré en pleine attaque : Black Hole doit s'arrêter proprement
			player(s).removeAttached(ModAttachments.FRUIT);
		});
		ctx.waitTicks(10);
		ctx.getInput().releaseKey(InputConstants.KEY_X);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			boolean rooted = p.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(minepiece.noah.MinePiece.id("yami_black_hole_root")) != null;
			double minY = husks(s).stream().mapToDouble(h -> h.getY() - surfaceAt(s, h.getBlockX(), h.getBlockZ())).min().orElse(0);
			log("interruption (fruit retiré) : joueur libéré " + (!rooted ? "OK" : "ECHEC") + ", créatures remontées (écart " + String.format("%.2f", minY)
					+ ")" + (minY > -0.3 ? " OK" : " ECHEC") + ", réserve gardée " + before[0] + " -> " + YamiReserve.of(p).total()
					+ (YamiReserve.of(p).total() >= before[0] ? " OK" : " ECHEC"));
		});
		server.runOnServer(s -> player(s).setAttached(ModAttachments.FRUIT, DevilFruit.YAMI_YAMI_NO_MI));
		ctx.waitTicks(60);
	}

	// ------------------------------------------------------------------ outils

	private static double surfaceAt(MinecraftServer s, int x, int z) {
		ServerLevel level = (ServerLevel) player(s).level();
		return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
	}

	private static void spawnCreatures(TestServerContext server) {
		summon(server, "minecraft:husk", "~1 ~ ~6", 40, null);
		summon(server, "minecraft:husk", "~-5 ~ ~9", 40, null);
		summon(server, "minecraft:cow", "~4 ~ ~12", 10, null);
		summon(server, "minecraft:husk", "~-1 ~ ~13", 40, "Gardien");
		server.runOnServer(s -> {
			ServerLevel level = (ServerLevel) player(s).level();
			drop(level, new ItemStack(Items.DIAMOND_SWORD), cx + 2, cy + 0.2, cz + 7);
			drop(level, new ItemStack(Items.ROTTEN_FLESH, 3), cx - 2, cy + 0.2, cz + 8);
		});
	}

	private static void drop(ServerLevel level, ItemStack st, double x, double y, double z) {
		ItemEntity e = new ItemEntity(level, x, y, z, st);
		e.setDeltaMovement(0, 0, 0);
		level.addFreshEntity(e);
	}

	private static void summon(TestServerContext server, String type, String rel, int health, String name) {
		String nbt = "{PersistenceRequired:1b,Silent:1b,attributes:[{id:\"minecraft:max_health\",base:" + health + ".0}],Health:" + health + ".0f"
				+ (name == null ? "" : ",CustomName:\"" + name + "\",CustomNameVisible:1b") + "}";
		server.runCommand("execute positioned " + cx + " " + cy + " " + cz + " run summon " + type + " " + rel + " " + nbt);
	}

	/** Blocs non vides de la scène (pour vérifier que chaque bloc retiré du monde est bien dans la réserve). */
	private static int countWorld(MinecraftServer s) {
		ServerLevel level = (ServerLevel) player(s).level();
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		int n = 0;
		for (int dx = -48; dx <= 48; dx++) {
			for (int dz = -42; dz <= 54; dz++) {
				for (int dy = -6; dy <= 14; dy++) {
					if (!level.getBlockState(m.set(px + dx, py + dy, pz + dz)).isAir()) {
						n++;
					}
				}
			}
		}
		return n;
	}

	/** Feuilles et bûches restantes des trois chênes. */
	private static int[] countTrees(MinecraftServer s) {
		ServerLevel level = (ServerLevel) player(s).level();
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		int leaves = 0, logs = 0;
		for (int dx = -8; dx <= 9; dx++) {
			for (int dz = 7; dz <= 22; dz++) {
				for (int dy = 0; dy <= 8; dy++) {
					BlockState st = level.getBlockState(m.set(px + dx, py + dy, pz + dz));
					if (st.is(BlockTags.LEAVES)) {
						leaves++;
					} else if (st.is(BlockTags.LOGS)) {
						logs++;
					}
				}
			}
		}
		return new int[] {leaves, logs};
	}

	private static double meanHuskDistance(MinecraftServer s) {
		return husks(s).stream().mapToDouble(h -> h.distanceTo(player(s))).average().orElse(0);
	}

	private static List<Husk> husks(MinecraftServer s) {
		return player(s).level().getEntitiesOfClass(Husk.class, new AABB(cx - 40, cy - 10, cz - 40, cx + 40, cy + 30, cz + 50));
	}

	private static List<Cow> cows(MinecraftServer s) {
		return player(s).level().getEntitiesOfClass(Cow.class, new AABB(cx - 40, cy - 10, cz - 40, cx + 40, cy + 30, cz + 50));
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void log(String msg) {
		System.out.println("[YAMI-TEST] " + msg);
	}

	/**
	 * Prairie (herbe sur terre, pierre dessous), colline en marches à droite (+x), fosse à gauche (-x), trois chênes,
	 * herbes et fleurs, un coffre et un bloc d'obsidienne.
	 */
	private static void buildScene(ServerPlayer p) {
		ServerLevel level = (ServerLevel) p.level();
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -36; dx <= 36; dx++) {
			for (int dz = -30; dz <= 42; dz++) {
				int ground = -1;
				if (dx >= 6 && dx <= 14 && dz >= 2 && dz <= 12) {
					ground = dx <= 7 ? 0 : dx <= 9 ? 1 : 2;   // colline : +1, +2, +3
				} else if (dx >= -14 && dx <= -7 && dz >= 2 && dz <= 12) {
					ground = -3;                            // fosse : 2 blocs plus bas
				}
				for (int dy = -5; dy <= 14; dy++) {
					BlockState st = dy < ground - 1 ? Blocks.STONE.defaultBlockState()
							: dy < ground ? Blocks.DIRT.defaultBlockState()
							: dy == ground ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.AIR.defaultBlockState();
					level.setBlock(m.set(px + dx, py + dy, pz + dz), st, 2);
				}
			}
		}
		// herbes et fleurs
		java.util.Random r = new java.util.Random(7);
		for (int i = 0; i < 90; i++) {
			int dx = r.nextInt(30) - 15, dz = r.nextInt(26) - 2;
			if (Math.abs(dx) < 2 && Math.abs(dz) < 2) {
				continue;
			}
			int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, px + dx, pz + dz);
			if (!level.getBlockState(m.set(px + dx, top - 1, pz + dz)).is(Blocks.GRASS_BLOCK)) {
				continue;
			}
			BlockState plant = i % 5 == 0 ? Blocks.DANDELION.defaultBlockState() : i % 7 == 0 ? Blocks.CORNFLOWER.defaultBlockState()
					: Blocks.SHORT_GRASS.defaultBlockState();
			level.setBlock(m.set(px + dx, top, pz + dz), plant, 2);
		}
		// fleurs témoins : en haut de la colline et au fond de la fosse
		level.setBlock(new BlockPos(px + 12, py + 3, pz + 7), Blocks.POPPY.defaultBlockState(), 2);
		level.setBlock(new BlockPos(px - 10, py - 2, pz + 7), Blocks.POPPY.defaultBlockState(), 2);
		// trois chênes
		tree(level, px, py, pz + 10);
		tree(level, px - 4, py, pz + 16);
		tree(level, px + 5, py, pz + 18);
		// jamais aspirés : un coffre (contenu) et de l'obsidienne (trop dure)
		level.setBlock(new BlockPos(px + 3, py, pz + 5), Blocks.CHEST.defaultBlockState(), 2);
		level.setBlock(new BlockPos(px - 3, py, pz + 5), Blocks.OBSIDIAN.defaultBlockState(), 2);
	}

	private static void tree(ServerLevel level, int x, int y, int z) {
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dy = 3; dy <= 6; dy++) {
			int rad = dy >= 5 ? 1 : 2;
			for (int dx = -rad; dx <= rad; dx++) {
				for (int dz = -rad; dz <= rad; dz++) {
					if (Math.abs(dx) == rad && Math.abs(dz) == rad && rad == 2) {
						continue;
					}
					level.setBlock(m.set(x + dx, y + dy, z + dz), Blocks.OAK_LEAVES.defaultBlockState()
							.setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true), 2);
				}
			}
		}
		for (int dy = 0; dy <= 4; dy++) {
			level.setBlock(m.set(x, y + dy, z), Blocks.OAK_LOG.defaultBlockState(), 2);
		}
	}
}
