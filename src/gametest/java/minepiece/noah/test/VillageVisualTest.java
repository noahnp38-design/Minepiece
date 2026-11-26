package minepiece.noah.test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import minepiece.noah.MinePiece;
import minepiece.noah.entity.NpcEntity;
import minepiece.noah.world.village.SafeZone;
import minepiece.noah.world.village.SpawnVillage;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Captures du village de départ dans de VRAIS mondes (préréglage normal, graines fixées) : vues aériennes, côté mer,
 * taverne (façade, bar, salle, étage), maisons, quai, nuit ; puis preuves de la zone sûre (joueur NON opérateur en
 * survie : casse et pose refusées, TNT sans effet, aucun dégât, aucun monstre) et réouverture du monde (pas de second
 * village). Préfixe des captures : village_.
 *   ./gradlew runClientGameTest     (captures : build/run/clientGameTest/screenshots)
 */
public class VillageVisualTest implements FabricClientGameTest {
	private static final String[] SEEDS = {"minepiece", "taverne", "-4172144997902289642"};

	@Override
	public void runTest(ClientGameTestContext ctx) {
		ctx.getInput().resizeWindow(1600, 900);
		ctx.runOnClient(mc -> {
			mc.options.renderDistance().set(12);
			mc.options.fov().set(75);
		});
		for (int i = 0; i < SEEDS.length; i++) {
			world(ctx, SEEDS[i], "village" + (i + 1) + "_", i == 0);
		}
	}

	private static void world(ClientGameTestContext ctx, String seed, String prefix, boolean proofs) {
		TestSingleplayerContext sp = ctx.worldBuilder().adjustSettings(st -> {
			var presets = st.getSettings().worldgenLoadContext().lookupOrThrow(Registries.WORLD_PRESET);
			st.setWorldType(new WorldCreationUiState.WorldTypeEntry(presets.getOrThrow(WorldPresets.NORMAL)));
			st.setSeed(seed);
			st.setAllowCommands(false);   // joueur NON opérateur : la zone sûre s'applique à lui
		}).create();
		TestServerContext server = sp.getServer();
		ctx.waitTicks(40);
		ctx.setScreen(() -> null);
		ctx.waitTicks(5);
		ctx.setScreen(() -> null);
		server.runCommand("time set noon");
		server.runCommand("weather clear");
		SpawnVillage.Layout layout = server.computeOnServer(s -> SpawnVillage.lastLayout);
		if (layout == null) {
			MinePiece.LOGGER.error("[village] graine {} : aucun village construit", seed);
			sp.close();
			return;
		}
		Direction sea = layout.sea() == null ? Direction.EAST : layout.sea();
		MinePiece.LOGGER.info("[village] graine {} : place {}, mer {}, {} bâtiments, quai {} -> {}", seed, layout.plaza(), layout.sea(),
				layout.plots().size(), layout.landing(), layout.pierEnd());
		server.runOnServer(s -> player(s).setGameMode(GameType.SPECTATOR));
		gui(ctx, false);

		Vec3 c = Vec3.atBottomCenterOf(layout.center());
		Vec3 plaza = Vec3.atBottomCenterOf(layout.plaza());
		Vec3 su = new Vec3(sea.getStepX(), 0, sea.getStepZ());
		Vec3 sv = new Vec3(sea.getClockWise().getStepX(), 0, sea.getClockWise().getStepZ());

		// vues d'ensemble
		look(ctx, sp, c.subtract(su.scale(75)).add(sv.scale(35)).add(0, 58, 0), c.add(su.scale(8)), prefix + "1_aerien");
		look(ctx, sp, c.add(su.scale(70)).subtract(sv.scale(40)).add(0, 42, 0), plaza, prefix + "2_cote_mer");
		look(ctx, sp, c.add(0, 105, 0).subtract(su.scale(1)), c, prefix + "3_vue_du_ciel");

		// taverne
		SpawnVillage.PlotInfo tavern = first(layout, "TAVERN");
		if (tavern != null) {
			look(ctx, sp, tavern.world(10, 4, -16).add(0, 1, 0), tavern.world(7.5, 6, 4), prefix + "4_taverne_facade");
			look(ctx, sp, tavern.world(5, 1, 2), tavern.world(13, 1.6, 6), prefix + "5_taverne_bar");
			look(ctx, sp, tavern.world(9, 1, 8), tavern.world(2, 1.2, 3), prefix + "6_taverne_salle");
			look(ctx, sp, tavern.world(8, 6, 8), tavern.world(2, 6.2, 1), prefix + "7_taverne_etage");
		}
		// maisons
		SpawnVillage.PlotInfo house = first(layout, "HOUSE");
		if (house != null) {
			look(ctx, sp, house.world(6, 3, -7), house.world(4, 3, 3), prefix + "8_maison_facade");
			look(ctx, sp, house.world(7, 1, 2), house.world(1.5, 1.2, 4.5), prefix + "9_maison_interieur");
			look(ctx, sp, house.world(2, 1, 3), house.world(7, 1.6, 4.5), prefix + "10_maison_cuisine");
		}
		SpawnVillage.PlotInfo big = first(layout, "BIG_HOUSE");
		if (big != null) {
			look(ctx, sp, big.world(5, 4, -12), big.world(5, 6, 4), prefix + "11_grande_maison");
			look(ctx, sp, big.world(8, 1, 2), big.world(1, 1.4, 4), prefix + "12_grande_maison_salon");
			look(ctx, sp, big.world(3, 5, 2), big.world(9, 5.5, 6.5), prefix + "13_grande_maison_etage");
		}
		// accès à l'océan
		if (layout.landing() != null) {
			Vec3 landing = Vec3.atBottomCenterOf(layout.landing());
			Vec3 end = Vec3.atBottomCenterOf(layout.pierEnd());
			look(ctx, sp, landing.subtract(su.scale(4)).add(0, 3, 0), end, prefix + "14_quai");
			look(ctx, sp, end.add(sv.scale(16)).subtract(su.scale(6)).add(0, 6, 0), landing.add(0, 2, 0), prefix + "15_quai_cote");
			look(ctx, sp, end.add(su.scale(26)).add(0, 12, 0), plaza.add(0, 4, 0), prefix + "16_depuis_le_large");
		}
		// nuit
		server.runCommand("time set midnight");
		look(ctx, sp, c.subtract(su.scale(60)).add(sv.scale(25)).add(0, 40, 0), c.add(su.scale(5)), prefix + "17_nuit");
		server.runCommand("time set noon");

		int pits = server.computeOnServer(s -> pits(s.overworld(), layout));
		MinePiece.LOGGER.info("[village] graine {} : {} trou(s) ou rigole(s) autour des bâtiments", seed, pits);

		if (proofs) {
			proofs(ctx, sp, layout, tavern, house, prefix);
			reopen(ctx, sp, layout, house, prefix);
		} else {
			sp.close();
		}
	}

	// ------------------------------------------------------------------ zone sûre

	private static void proofs(ClientGameTestContext ctx, TestSingleplayerContext sp, SpawnVillage.Layout layout,
			SpawnVillage.PlotInfo tavern, SpawnVillage.PlotInfo house, String prefix) {
		TestServerContext server = sp.getServer();
		List<String> results = new ArrayList<>();
		// joueur en survie, non opérateur, sur la place
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.setGameMode(GameType.SURVIVAL);
			boolean op = SafeZone.mayBuild(p);
			results.add((op ? "§c" : "§a") + "Joueur opérateur / créatif : " + op);
		});
		// TNT allumée contre la taverne
		BlockPos tntPos = BlockPos.containing(tavern.world(4, 1, -1));
		int[] before = new int[1];
		server.runOnServer(s -> before[0] = snapshot(s.overworld(), BlockPos.containing(tavern.world(0, 0, -4)), BlockPos.containing(tavern.world(15, 9, 3))));
		server.runCommand("summon minecraft:tnt " + tntPos.getX() + " " + tntPos.getY() + " " + tntPos.getZ() + " {fuse:20}");
		Vec3 eye = tavern.world(7.5, 2, -12);
		look(ctx, sp, eye, tavern.world(4, 2, 0), prefix + "20_tnt_allumee", true);
		ctx.waitTicks(40);
		server.runOnServer(s -> {
			int after = snapshot(s.overworld(), BlockPos.containing(tavern.world(0, 0, -4)), BlockPos.containing(tavern.world(15, 9, 3)));
			results.add((after == before[0] ? "§a" : "§c") + "TNT contre la taverne : façade intacte = " + (after == before[0]));
		});
		ctx.takeScreenshot(prefix + "21_apres_tnt");
		// dégâts
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			float hp = p.getHealth();
			boolean hurt = p.hurtServer(s.overworld(), s.overworld().damageSources().generic(), 8.0F);
			results.add((!hurt && p.getHealth() == hp ? "§a" : "§c") + "Dégâts subis dans la zone : " + (hp - p.getHealth()));
			Villager vil = s.overworld().getEntitiesOfClass(Villager.class, new AABB(layout.plaza()).inflate(40)).stream().findFirst().orElse(null);
			if (vil != null) {
				boolean hit = vil.hurtServer(s.overworld(), s.overworld().damageSources().playerAttack(p), 6.0F);
				results.add((!hit ? "§a" : "§c") + "Villageois frappé par un joueur : blessé = " + hit);
			}
		});
		// pose d'un bloc sur la place
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			ServerLevel level = s.overworld();
			BlockPos ground = layout.plaza().offset(2, -1, -2);
			ItemStack cobble = new ItemStack(Items.COBBLESTONE, 16);
			p.setItemInHand(InteractionHand.MAIN_HAND, cobble);
			BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(ground).add(0, 0.5, 0), Direction.UP, ground, false);
			p.gameMode.useItemOn(p, level, cobble, InteractionHand.MAIN_HAND, hit);
			boolean placed = level.getBlockState(ground.above()).is(Blocks.COBBLESTONE);
			results.add((!placed ? "§a" : "§c") + "Pose d'un bloc sur la place : posé = " + placed);
		});
		// monstres : règle d'apparition naturelle (dedans refusée, dehors permise), zombies invoqués dedans et dehors,
		// puis 15 s de nuit avec l'apparition naturelle activée
		server.runCommand("difficulty normal");
		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			level.getGameRules().set(GameRules.SPAWN_MOBS, true, s);
			level.getGameRules().set(GameRules.SPAWN_MONSTERS, true, s);
			Zombie probe = new Zombie(EntityTypes.ZOMBIE, level);
			probe.snapTo(layout.plaza().getX() + 0.5, layout.plaza().getY(), layout.plaza().getZ() + 0.5, 0.0F, 0.0F);
			boolean deniedIn = SafeZone.deniesSpawn(level, probe);
			BlockPos far = outsideZone(layout, 20);
			probe.snapTo(far.getX() + 0.5, far.getY(), far.getZ() + 0.5, 0.0F, 0.0F);
			boolean deniedOut = SafeZone.deniesSpawn(level, probe);
			results.add((deniedIn && !deniedOut ? "§a" : "§c") + "Apparition naturelle d'un zombie : refusée dans la zone = "
					+ deniedIn + ", dehors = " + deniedOut);
		});
		server.runCommand("time set midnight");
		for (int i = 0; i < 3; i++) {
			BlockPos zin = layout.plaza().offset(3, 0, i - 1);
			server.runCommand("summon minecraft:zombie " + zin.getX() + " " + zin.getY() + " " + zin.getZ() + " {Tags:[\"zone_in\"]}");
			BlockPos edge = outsideZone(layout, 12 + 3 * i);
			BlockPos zout = server.computeOnServer(s -> {
				s.overworld().getChunk(edge);
				return new BlockPos(edge.getX(), s.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, edge.getX(), edge.getZ()), edge.getZ());
			});
			server.runCommand("summon minecraft:zombie " + zout.getX() + " " + zout.getY() + " " + zout.getZ() + " {Tags:[\"zone_out\"]}");
		}
		ctx.waitTicks(40);
		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			AABB box = new AABB(layout.center()).inflate(SafeZone.RADIUS + 60, 160, SafeZone.RADIUS + 60);
			long in = level.getEntitiesOfClass(Zombie.class, box, z -> z.entityTags().contains("zone_in")).size();
			long out = level.getEntitiesOfClass(Zombie.class, box, z -> z.entityTags().contains("zone_out")).size();
			results.add((in == 0 && out == 3 ? "§a" : "§c") + "Zombies invoqués : " + in + "/3 restent dans la zone, " + out + "/3 dehors");
		});
		ctx.waitTicks(300);
		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			BlockPos c = layout.center();
			AABB box = new AABB(c).inflate(220, 160, 220);
			int inside = 0;
			int outside = 0;
			for (Mob m : level.getEntitiesOfClass(Mob.class, box, m -> m instanceof Enemy && !m.entityTags().contains("zone_out"))) {
				if (SafeZone.isProtected(level, m.getX(), m.getZ())) {
					inside++;
				} else {
					outside++;
				}
			}
			results.add((inside == 0 ? "§a" : "§c") + "Monstres apparus en 15 s de nuit : " + inside + " dans la zone, " + outside + " dehors");
			level.getGameRules().set(GameRules.SPAWN_MOBS, false, s);
		});
		server.runCommand("time set noon");
		// tentative de casse d'un mur de maison, résultats affichés dans le tchat
		BlockPos wall = BlockPos.containing(house.world(0, 3, 0));
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			ServerLevel level = s.overworld();
			Vec3 spot = house.world(1.5, 1, -3);
			Vec3 to = Vec3.atCenterOf(wall);
			p.teleportTo(level, spot.x, spot.y, spot.z, Set.of(), yaw(spot.add(0, 1.62, 0), to), pitch(spot.add(0, 1.62, 0), to), true);
			BlockState old = level.getBlockState(wall);
			boolean broke = p.gameMode.destroyBlock(wall);
			boolean intact = level.getBlockState(wall) == old;
			results.add((intact && !broke ? "§a" : "§c") + "Casse d'un mur de maison : refusée = " + (intact && !broke));
			p.sendSystemMessage(Component.literal("§e[Test zone sûre]"));
			for (String r : results) {
				p.sendSystemMessage(Component.literal(r));
				MinePiece.LOGGER.info("[village] {}", r.replaceAll("§.", ""));
			}
			p.gameMode.destroyBlock(wall);   // ré-affiche l'avertissement dans la barre d'action
		});
		gui(ctx, true);
		ctx.waitTicks(8);
		ctx.takeScreenshot(prefix + "22_protection");
		gui(ctx, false);
	}

	/** Ferme puis rouvre le monde : le village ne doit pas être reconstruit, la zone sûre doit rester active. */
	private static void reopen(ClientGameTestContext ctx, TestSingleplayerContext sp, SpawnVillage.Layout layout,
			SpawnVillage.PlotInfo house, String prefix) {
		SpawnVillage.Layout before = layout;
		sp.close();
		SpawnVillage.lastLayout = null;
		try (TestSingleplayerContext again = sp.getWorldSave().open()) {
			TestServerContext server = again.getServer();
			ctx.waitTicks(40);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			ctx.setScreen(() -> null);
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				AABB box = new AABB(before.center()).inflate(100, 80, 100);
				int villagers = level.getEntitiesOfClass(Villager.class, box).size();
				int makino = level.getEntitiesOfClass(NpcEntity.Makino.class, box).size();
				boolean rebuilt = SpawnVillage.lastLayout != null;
				BlockPos zc = SafeZone.center();
				boolean zone = zc != null && zc.getX() == before.center().getX() && zc.getZ() == before.center().getZ();
				ServerPlayer p = player(s);
				p.setGameMode(GameType.SURVIVAL);
				BlockPos wall = BlockPos.containing(house.world(0, 3, 0));
				BlockState old = level.getBlockState(wall);
				p.gameMode.destroyBlock(wall);
				boolean intact = level.getBlockState(wall) == old;
				String[] lines = {
						"§e[Test après réouverture du monde]",
						(!rebuilt ? "§a" : "§c") + "Village reconstruit : " + rebuilt,
						(villagers == 8 ? "§a" : "§e") + "Villageois : " + villagers + " (8 au départ)",
						(makino == 1 ? "§a" : "§c") + "Makino : " + makino,
						(zone ? "§a" : "§c") + "Zone sûre toujours active : " + zone,
						(intact ? "§a" : "§c") + "Mur toujours incassable : " + intact,
				};
				for (String l : lines) {
					p.sendSystemMessage(Component.literal(l));
					MinePiece.LOGGER.info("[village] {}", l.replaceAll("§.", ""));
				}
				Vec3 spot = house.world(1.5, 1, -3);
				Vec3 to = Vec3.atCenterOf(wall);
				p.teleportTo(level, spot.x, spot.y, spot.z, Set.of(), yaw(spot.add(0, 1.62, 0), to), pitch(spot.add(0, 1.62, 0), to), true);
			});
			gui(ctx, true);
			ctx.waitTicks(20);
			ctx.waitTicks(60);
			ctx.takeScreenshot(prefix + "23_apres_reouverture");
			gui(ctx, false);
		}
	}

	// ------------------------------------------------------------------ outils

	private static boolean guiHidden;

	/** Interface visible ou masquée (F1). */
	private static void gui(ClientGameTestContext ctx, boolean visible) {
		if (guiHidden == !visible) {
			return;
		}
		ctx.getInput().pressKey(o -> o.keyToggleGui);
		guiHidden = !visible;
	}

	/**
	 * Trous et rigoles dans le sol autour des bâtiments (colonne de terre / sable / chemin dont 3 voisines au moins sont
	 * plus hautes et aucune plus basse), entre 2 et 6 blocs des murs ; les 5 premiers sont détaillés.
	 */
	private static int pits(ServerLevel level, SpawnVillage.Layout layout) {
		java.util.Set<Long> seen = new java.util.HashSet<>();
		int count = 0;
		for (SpawnVillage.PlotInfo p : layout.plots()) {
			int inner = Math.max(p.w(), p.d()) / 2 + 2;
			int outer = inner + 5;
			for (int x = p.ax() - outer; x <= p.ax() + outer; x++) {
				for (int z = p.az() - outer; z <= p.az() + outer; z++) {
					if (Math.max(Math.abs(x - p.ax()), Math.abs(z - p.az())) <= inner || !seen.add(BlockPos.asLong(x, 0, z))) {
						continue;
					}
					int g = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
					BlockState top = level.getBlockState(new BlockPos(x, g, z));
					if (!(top.is(Blocks.SAND) || top.is(Blocks.GRASS_BLOCK) || top.is(Blocks.DIRT) || top.is(Blocks.DIRT_PATH)
							|| top.is(Blocks.GRAVEL) || top.is(Blocks.SNOW_BLOCK) || top.is(Blocks.COARSE_DIRT))) {
						continue;
					}
					int higher = 0;
					boolean lower = false;
					StringBuilder around = new StringBuilder();
					for (Direction d : Direction.Plane.HORIZONTAL) {
						int ng = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x + d.getStepX(), z + d.getStepZ()) - 1;
						around.append(ng - g).append(' ');
						if (ng > g) {
							higher++;
						} else if (ng < g) {
							lower = true;
						}
					}
					if (higher < 3 || lower) {
						continue;
					}
					if (count++ < 5) {
					StringBuilder col = new StringBuilder();
					for (int y = g + 2; y >= g - 3; y--) {
						col.append(y).append('=').append(level.getBlockState(new BlockPos(x, y, z)).getBlock().getDescriptionId()).append(' ');
					}
					MinePiece.LOGGER.info("[village] trou en {} {} {} (voisins +{}) : {}", x, g, z, around, col);
				}
			}
			}
		}
		return count;
	}

	/** Point au sol juste hors de la zone sûre (côté terre, à {@code beyond} blocs du bord). */
	private static BlockPos outsideZone(SpawnVillage.Layout layout, int beyond) {
		Direction sea = layout.sea() == null ? Direction.EAST : layout.sea();
		BlockPos c = layout.center();
		int d = SafeZone.RADIUS + beyond;
		return new BlockPos(c.getX() - sea.getStepX() * d, layout.plaza().getY() + 40, c.getZ() - sea.getStepZ() * d);
	}

	private static SpawnVillage.PlotInfo first(SpawnVillage.Layout layout, String kind) {
		return layout.plots().stream().filter(p -> p.kind().equals(kind)).findFirst().orElse(null);
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	/** Nombre de blocs non vides (et somme de leurs identifiants) dans une boîte : change si un bloc est détruit. */
	private static int snapshot(ServerLevel level, BlockPos a, BlockPos b) {
		int h = 0;
		for (BlockPos p : BlockPos.betweenClosed(a, b)) {
			BlockState s = level.getBlockState(p);
			if (!s.isAir()) {
				h = h * 31 + s.hashCode();
			}
		}
		return h;
	}

	private static float yaw(Vec3 from, Vec3 to) {
		return (float) Math.toDegrees(Math.atan2(-(to.x - from.x), to.z - from.z));
	}

	private static float pitch(Vec3 from, Vec3 to) {
		double dx = to.x - from.x;
		double dz = to.z - from.z;
		return (float) -Math.toDegrees(Math.atan2(to.y - from.y, Math.sqrt(dx * dx + dz * dz)));
	}

	private static void look(ClientGameTestContext ctx, TestSingleplayerContext sp, Vec3 feet, Vec3 target, String name) {
		look(ctx, sp, feet, target, name, false);
	}

	/** Place la caméra (pieds en feet) en visant target, attend le rendu des chunks et prend la capture. */
	private static void look(ClientGameTestContext ctx, TestSingleplayerContext sp, Vec3 feet, Vec3 target, String name, boolean quick) {
		Vec3 eye = feet.add(0, 1.62, 0);
		float yaw = yaw(eye, target);
		float pitch = pitch(eye, target);
		sp.getServer().runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo(s.overworld(), feet.x, feet.y, feet.z, Set.of(), yaw, pitch, true);
		});
		ctx.waitTicks(quick ? 3 : 10);
		if (!quick) {
			try {
				sp.getConnection().waitForChunksRender(false, 400);
			} catch (AssertionError e) {
				MinePiece.LOGGER.warn("[village] chunks pas tous affichés pour {}", name);
			}
			ctx.waitTicks(30);
		}
		ctx.takeScreenshot(name);
	}
}
