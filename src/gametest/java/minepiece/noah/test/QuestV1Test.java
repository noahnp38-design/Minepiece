package minepiece.noah.test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.client.SelectionScreen;
import minepiece.noah.client.quest.DialogueScreen;
import minepiece.noah.client.quest.QuestJournalScreen;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.entity.MarineEntity;
import minepiece.noah.entity.MorganEntity;
import minepiece.noah.boss.buggy.BuggyEntity;
import minepiece.noah.haki.HakiData;
import minepiece.noah.item.ModItems;
import minepiece.noah.quest.QuestLog;
import minepiece.noah.quest.QuestManager;
import minepiece.noah.quest.Quests;
import minepiece.noah.quest.StoryNpcs;
import minepiece.noah.quest.StoryPlaces;
import minepiece.noah.world.village.SpawnVillage;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Arc 1 joué de bout en bout dans un vrai monde (préréglage normal, graine fixée QUEST_SEED, par défaut « minepiece ») :
 * création du personnage par le vrai menu (clics), village de départ, Makino, journal (touche N), combats (vrais coups
 * à la souris), Shells Town (Rika, soldats, Morgan), Loguetown (Baggy), fin de l'arc (Haki de l'Armement).
 * Les déplacements longs (traversées) sont des téléportations ; les objets de la quête 3 sont donnés par commande.
 * Tout le reste passe par les vraies touches : clic droit sur les PNJ, Espace / Entrée dans les dialogues, clic gauche
 * pour frapper, N pour le journal, E pour l'inventaire, 1 / 2 / 9 pour la main.
 *   captures : build/run/clientGameTest/screenshots, préfixe quete_ ; vérifications : lignes "[QUETES] ...".
 */
public class QuestV1Test implements FabricClientGameTest {
	private final List<String> failures = new ArrayList<>();
	private int shots;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		ctx.getInput().resizeWindow(1600, 900);
		ctx.runOnClient(mc -> {
			mc.options.languageCode = "fr_fr";
			mc.getLanguageManager().setSelected("fr_fr");
			mc.reloadResourcePacks();
		});
		ctx.waitTicks(40);
		ctx.runOnClient(mc -> {
			mc.options.renderDistance().set(10);
			mc.options.fov().set(75);
			mc.options.setCameraType(CameraType.FIRST_PERSON);
		});
		try (TestSingleplayerContext sp = ctx.worldBuilder().adjustSettings(st -> {
			var presets = st.getSettings().worldgenLoadContext().lookupOrThrow(Registries.WORLD_PRESET);
			st.setWorldType(new WorldCreationUiState.WorldTypeEntry(presets.getOrThrow(WorldPresets.NORMAL)));
			st.setSeed(System.getenv().getOrDefault("QUEST_SEED", "minepiece"));
			st.setGenerateStructures(true);
		}).create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			server.runCommand("time set 6000");
			server.runCommand("weather clear");
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule advance_weather false");
			play(ctx, server);
		}
		if (!failures.isEmpty()) {
			throw new AssertionError("[QuestV1Test] échecs : " + failures);
		}
		log("TOUT EST OK");
	}

	private void play(ClientGameTestContext ctx, TestServerContext server) {
		// ------------------------------------------------------------ création du personnage (vrai menu)
		boolean menu = ctx.computeOnClient(mc -> mc.gui.screen() instanceof SelectionScreen);
		check("le menu de création s'ouvre à l'arrivée", menu);
		if (!menu) {
			ctx.setScreen(SelectionScreen::new);
		}
		ctx.waitTicks(10);
		park(ctx);
		shot(ctx, "menu_creation");
		click(ctx, s -> s.guiCenterOfFaction(0));
		click(ctx, s -> s.guiCenterOfRace(0));
		click(ctx, s -> s.guiCenterOfStart());
		ctx.waitTicks(30);
		check("profil créé (Pirate, Humain)", server.computeOnServer(s -> player(s).hasAttached(ModAttachments.PROFILE)));
		ctx.setScreen(() -> null);
		SpawnVillage.Layout layout = server.computeOnServer(s -> SpawnVillage.lastLayout);
		check("village de départ construit", layout != null);
		server.runCommand("gamemode survival @a");
		server.runCommand("effect give @a saturation infinite 0 true");

		// ------------------------------------------------------------ 1. Un nouveau départ
		waitFor(ctx, server, 100, l -> l.isActive(Quests.DEPART));
		check("quête 1 lancée d'elle-même", state(server).isActive(Quests.DEPART));
		ctx.waitTicks(30);
		faceNpc(ctx, server, StoryNpcs.MAKINO);
		ctx.waitTicks(5);
		shot(ctx, "q1_village_suivi");
		journal(ctx, "q1_journal");
		talk(ctx, server, StoryNpcs.MAKINO);
		shot(ctx, "q1_makino_en_jeu");
		dialogue(ctx, "q1_dialogue_makino", true);
		ctx.waitTicks(10);
		QuestLog l = state(server);
		check("quête 1 terminée", l.isDone(Quests.DEPART));
		check("quête 2 acceptée (Entrée)", l.isActive(Quests.PREUVES));
		check("Log Pose reçu", has(server, new ItemStack(ModItems.LOG_POSE), 1));
		shot(ctx, "q2_acceptee");

		// ------------------------------------------------------------ 2. Faire ses preuves (hors de la zone sûre)
		server.runCommand("item replace entity @a hotbar.0 with minecraft:netherite_sword");
		server.runCommand("effect give @a resistance infinite 4 true");
		server.runCommand("effect give @a strength infinite 40 true");
		ctx.getInput().pressKey(InputConstants.KEY_1);
		int[] husks = server.computeOnServer(s -> arena(s, layout));
		check("5 monstres pour la quête 2", husks.length == 5);
		ctx.waitTicks(40);
		for (int i = 0; i < husks.length; i++) {
			kill(ctx, server, husks[i], false);
			if (i == 1) {
				shot(ctx, "q2_combat");
			}
		}
		ctx.waitTicks(25);
		shot(ctx, "q2_objectif_rempli");
		check("épée en main (objectif « avoir une épée »)", server.computeOnServer(s -> QuestManager.count(player(s), Quests.get(Quests.PREUVES).goals().get(0))) >= 1);
		check("5 monstres tués", state(server).progress(Quests.PREUVES, 1) >= 5);
		talk(ctx, server, StoryNpcs.MAKINO);
		dialogue(ctx, "q2_retour_makino", false);
		l = state(server);
		check("quête 2 terminée", l.isDone(Quests.PREUVES));
		check("quête 3 acceptée", l.isActive(Quests.AMARRES));

		// ------------------------------------------------------------ 3. Larguer les amarres
		server.runCommand("give @a minecraft:oak_boat 1");
		server.runCommand("give @a minecraft:beef 4");
		server.runCommand("give @a minecraft:cod 2");
		ctx.waitTicks(30);
		shot(ctx, "q3_provisions");
		talk(ctx, server, StoryNpcs.MAKINO);
		dialogue(ctx, "q3_retour_makino", false);
		ctx.waitTicks(10);
		l = state(server);
		check("quête 3 terminée", l.isDone(Quests.AMARRES));
		check("viande crue reprise", !has(server, new ItemStack(Items.BEEF), 1) && !has(server, new ItemStack(Items.COD), 1));
		check("bateau gardé", has(server, new ItemStack(Items.OAK_BOAT), 1));
		check("10 pains reçus", has(server, new ItemStack(Items.BREAD), 10));
		check("quête 4 acceptée", l.isActive(Quests.CAP_SHELLS));

		// ------------------------------------------------------------ 4. Cap sur Shells Town (Log Pose, traversée)
		BlockPos shells = server.computeOnServer(s -> StoryPlaces.center(s.overworld(), Quests.SHELLS_TOWN));
		check("Shells Town trouvée", shells != null);
		if (shells == null) {
			return;
		}
		log("Shells Town : centre " + shells.toShortString());
		holdLogPose(ctx, server);
		atSea(ctx, server, shells, 260);
		shot(ctx, "q4_en_mer_log_pose");
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.stopRiding();
			BlockPos rika = StoryPlaces.center(s.overworld(), Quests.SHELLS_TOWN).offset(133 - 136, 0, 118 - 152);
			p.teleportTo(s.overworld(), rika.getX() + 0.5, rika.getY() + 20, rika.getZ() - 6.5, Set.of(), 180.0F, 10.0F, true);
		});
		ctx.waitTicks(60);
		dropToGround(server);
		waitFor(ctx, server, 200, x -> x.isDone(Quests.CAP_SHELLS));
		ctx.waitTicks(10);
		shot(ctx, "q4_arrivee_shells_town");
		check("quête 4 terminée à l'arrivée", state(server).isDone(Quests.CAP_SHELLS));

		// ------------------------------------------------------------ 5. La ville sous la botte (Rika)
		int rikaId = waitNpc(ctx, server, StoryNpcs.RIKA, 300);
		check("Rika est sur l'avenue", rikaId >= 0);
		ctx.getInput().pressKey(InputConstants.KEY_9);
		showcase(ctx, server, rikaId, "q5_rika", 2.6, 0.6);
		talk(ctx, server, StoryNpcs.RIKA);
		dialogue(ctx, "q5_dialogue_rika", true);
		check("quête 5 acceptée", state(server).isActive(Quests.VILLE_BOTTE));
		talk(ctx, server, StoryNpcs.RIKA);
		dialogue(ctx, "q5_rappel_rika", false);
		ctx.getInput().pressKey(InputConstants.KEY_1);
		soldiers(ctx, server);
		check("8 soldats de Morgan battus", state(server).progress(Quests.VILLE_BOTTE, 0) >= 8);
		talk(ctx, server, StoryNpcs.RIKA);
		dialogue(ctx, "q5_retour_rika", false);
		l = state(server);
		check("quête 5 terminée", l.isDone(Quests.VILLE_BOTTE));
		check("quête 6 acceptée", l.isActive(Quests.MAIN_HACHE));

		// ------------------------------------------------------------ 6. La Main-Hache
		int morgan = waitBoss(ctx, server, MorganEntity.class, 200);
		check("Morgan apparaît dans la cour", morgan >= 0);
		if (morgan >= 0) {
			standNear(ctx, server, morgan);
			ctx.waitTicks(20);
			showcase(ctx, server, morgan, "q6_morgan", 5.0, 1.4);
			freeze(server, morgan);
			kill(ctx, server, morgan, true);
			ctx.waitTicks(30);
			shot(ctx, "q6_morgan_vaincu");
		}
		check("Morgan vaincu", state(server).progress(Quests.MAIN_HACHE, 0) >= 1);
		talk(ctx, server, StoryNpcs.RIKA);
		dialogue(ctx, "q6_retour_rika", false);
		l = state(server);
		check("quête 6 terminée", l.isDone(Quests.MAIN_HACHE));
		check("coffre à fruit et clé reçus", has(server, new ItemStack(ModItems.FRUIT_CHEST), 1) && has(server, new ItemStack(ModItems.FRUIT_KEY), 1));
		check("quête 7 acceptée", l.isActive(Quests.CAP_LOGUETOWN));
		ctx.getInput().pressKey(InputConstants.KEY_E);
		ctx.waitTicks(10);
		check("inventaire ouvert (E)", ctx.computeOnClient(mc -> mc.gui.screen() instanceof InventoryScreen));
		shot(ctx, "q6_recompenses_inventaire");
		ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
		ctx.waitTicks(5);

		// ------------------------------------------------------------ 7. Cap sur Loguetown
		BlockPos logue = server.computeOnServer(s -> StoryPlaces.center(s.overworld(), Quests.LOGUETOWN));
		check("Loguetown trouvée", logue != null);
		if (logue == null) {
			return;
		}
		log("Loguetown : centre " + logue.toShortString());
		holdLogPose(ctx, server);
		atSea(ctx, server, logue, 280);
		shot(ctx, "q7_en_mer_log_pose");
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.stopRiding();
			BlockPos c = StoryPlaces.center(s.overworld(), Quests.LOGUETOWN);
			p.teleportTo(s.overworld(), c.getX() + 10.5, c.getY() + 25, c.getZ() + 30.5, Set.of(), 180.0F, 10.0F, true);
		});
		ctx.waitTicks(60);
		dropToGround(server);
		waitFor(ctx, server, 200, x -> x.isDone(Quests.CAP_LOGUETOWN));
		ctx.waitTicks(10);
		shot(ctx, "q7_arrivee_loguetown");
		l = state(server);
		check("quête 7 terminée à l'arrivée", l.isDone(Quests.CAP_LOGUETOWN));
		check("quête 8 lancée d'elle-même", l.isActive(Quests.CLOWN));

		// ------------------------------------------------------------ 8. Le clown de l'échafaud
		int buggy = waitBoss(ctx, server, BuggyEntity.class, 300);
		check("Baggy sur l'échafaud", buggy >= 0);
		if (buggy >= 0) {
			standNear(ctx, server, buggy);
			ctx.waitTicks(20);
			showcase(ctx, server, buggy, "q8_baggy", 5.0, 1.0);
			freeze(server, buggy);
			ctx.getInput().pressKey(InputConstants.KEY_9);   // poings : les lames passent à travers Baggy
			ctx.waitTicks(5);
			kill(ctx, server, buggy, true);
		}
		dialogue(ctx, "q8_fin_de_l_arc", true);
		ctx.waitTicks(20);
		shot(ctx, "q8_haki_eveille");
		l = state(server);
		check("quête 8 terminée", l.isDone(Quests.CLOWN));
		check("Haki de l'Armement éveillé", server.computeOnServer(s -> HakiData.storedMastery(player(s), HakiData.ARM) >= 1));
		journal(ctx, "fin_journal");
		log("quêtes terminées : " + l.done());
		log("berries : " + server.computeOnServer(s -> ModAttachments.berries(player(s))));
	}

	// ================================================================== étapes

	/** Sort de la zone sûre (140 blocs du village, côté terre) et pose 5 monstres immobiles en demi-cercle devant. */
	private static int[] arena(MinecraftServer s, SpawnVillage.Layout layout) {
		ServerLevel level = s.overworld();
		ServerPlayer p = player(s);
		BlockPos c = layout.center();
		Direction sea = layout.sea() == null ? Direction.EAST : layout.sea();
		BlockPos ground = null;
		for (Direction d : new Direction[] {sea.getOpposite(), sea.getClockWise(), sea.getCounterClockWise(), sea}) {
			for (int dist = 140; dist <= 220 && ground == null; dist += 20) {
				int x = c.getX() + d.getStepX() * dist, z = c.getZ() + d.getStepZ() * dist;
				level.getChunk(x >> 4, z >> 4);
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				BlockPos at = new BlockPos(x, y, z);
				if (level.getFluidState(at.below()).isEmpty() && level.getFluidState(at).isEmpty()) {
					ground = at;
				}
			}
			if (ground != null) {
				break;
			}
		}
		if (ground == null) {
			ground = c.offset(150, 40, 0);
		}
		// petite arène plate (le terrain naturel est inégal)
		for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) {
			level.setBlockAndUpdate(ground.offset(dx, -1, dz), net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState());
			for (int dy = 0; dy < 4; dy++) level.setBlockAndUpdate(ground.offset(dx, dy, dz), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
		}
		p.teleportTo(level, ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5, Set.of(), 180.0F, 0.0F, true);
		int[] ids = new int[5];
		for (int i = 0; i < 5; i++) {
			double a = Math.toRadians(-60 + 30 * i);
			double x = ground.getX() + 0.5 - Math.sin(a) * 2.7, z = ground.getZ() + 0.5 - Math.cos(a) * 2.7;
			Husk h = EntityTypes.HUSK.create(level, EntitySpawnReason.COMMAND);
			h.snapTo(x, ground.getY(), z, (float) Math.toDegrees(-a), 0.0F);
			h.setYHeadRot((float) Math.toDegrees(-a));
			h.setNoAi(true);
			h.setPersistenceRequired();
			level.addFreshEntity(h);
			ids[i] = h.getId();
		}
		return ids;
	}

	/** Quête 5 : bat les soldats de Morgan un par un (ils reviennent par 4 dans la cour) jusqu'à 8. */
	private void soldiers(ClientGameTestContext ctx, TestServerContext server) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			BlockPos c = StoryPlaces.center(s.overworld(), Quests.SHELLS_TOWN);
			p.teleportTo(s.overworld(), c.getX() + (133 - 136) + 0.5, c.getY() + 40, c.getZ() + (196 - 152) + 0.5, Set.of(), 180.0F, 10.0F, true);
		});
		ctx.waitTicks(40);
		dropToGround(server);
		ctx.waitTicks(60);
		shot(ctx, "q5_cour_de_la_base");
		boolean shotFight = false;
		for (int round = 0; round < 40 && state(server).progress(Quests.VILLE_BOTTE, 0) < 8; round++) {
			int id = server.computeOnServer(s -> {
				ServerPlayer p = player(s);
				Mob best = null;
				for (MarineEntity m : s.overworld().getEntitiesOfClass(MarineEntity.class, p.getBoundingBox().inflate(120),
						m -> !(m instanceof MorganEntity) && m.isAlive())) {
					if (best == null || m.distanceToSqr(p) < best.distanceToSqr(p)) {
						best = m;
					}
				}
				if (best == null) {
					return -1;
				}
				best.setNoAi(true);
				return best.getId();
			});
			if (id < 0) {
				ctx.waitTicks(45);
				continue;
			}
			standNear(ctx, server, id);
			ctx.waitTicks(8);
			if (!shotFight && state(server).progress(Quests.VILLE_BOTTE, 0) >= 3) {
				aim(ctx, id);
				ctx.waitTicks(2);
				shot(ctx, "q5_combat_soldats");
				shotFight = true;
			}
			kill(ctx, server, id, true);
			log("soldats battus : " + state(server).progress(Quests.VILLE_BOTTE, 0) + " / 8");
		}
		ctx.waitTicks(25);
		shot(ctx, "q5_objectif_rempli");
	}

	// ================================================================== actions du joueur

	/** Clic droit sur le PNJ : le joueur se place à deux pas de lui, le regarde, puis clique. */
	private void talk(ClientGameTestContext ctx, TestServerContext server, String npc) {
		int id = waitNpc(ctx, server, npc, 100);
		if (id < 0) {
			fail("PNJ introuvable : " + npc);
			return;
		}
		standNear(ctx, server, id);
		ctx.waitTicks(12);
		aim(ctx, id, true);
		ctx.waitTicks(3);
		boolean onNpc = ctx.computeOnClient(mc -> mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.ENTITY);
		if (!onNpc) {
			log("viseur pas sur " + npc + " : nouvel essai");
			aim(ctx, id, false);
			ctx.waitTicks(3);
		}
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
		ctx.waitTicks(6);
	}

	/** Lit le dialogue ouvert : Espace termine la ligne en cours / passe à la suivante, Entrée à la dernière (accepte). */
	private void dialogue(ClientGameTestContext ctx, String name, boolean everyLine) {
		for (int i = 0; i < 80 && !ctx.computeOnClient(mc -> mc.gui.screen() instanceof DialogueScreen); i++) {
			ctx.waitTicks(1);
		}
		if (!ctx.computeOnClient(mc -> mc.gui.screen() instanceof DialogueScreen)) {
			fail("pas de dialogue : " + name);
			return;
		}
		int count = ctx.computeOnClient(mc -> ((DialogueScreen) mc.gui.screen()).lineCount());
		log(name + " : " + count + " répliques");
		for (int guard = 0; guard < 40; guard++) {
			ctx.waitTicks(6);
			if (!ctx.computeOnClient(mc -> mc.gui.screen() instanceof DialogueScreen)) {
				break;
			}
			if (ctx.computeOnClient(mc -> mc.gui.screen() instanceof DialogueScreen d && d.isTyping())) {
				ctx.getInput().pressKey(InputConstants.KEY_SPACE);
				ctx.waitTicks(3);
			}
			int idx = ctx.computeOnClient(mc -> mc.gui.screen() instanceof DialogueScreen d ? d.lineIndex() : -1);
			if (idx < 0) {
				break;
			}
			boolean last = idx >= count - 1;
			if (everyLine || idx == 0 || last) {
				park(ctx);
				shot(ctx, name + "_" + (idx + 1));
			}
			ctx.getInput().pressKey(last ? InputConstants.KEY_RETURN : InputConstants.KEY_SPACE);
		}
		ctx.waitTicks(8);
		check("dialogue fermé : " + name, !ctx.computeOnClient(mc -> mc.gui.screen() instanceof DialogueScreen));
	}

	/** Touche N : journal, capture, N pour le refermer. */
	private void journal(ClientGameTestContext ctx, String name) {
		ctx.getInput().pressKey(InputConstants.KEY_N);
		ctx.waitTicks(8);
		check("journal ouvert (N) : " + name, ctx.computeOnClient(mc -> mc.gui.screen() instanceof QuestJournalScreen));
		park(ctx);
		shot(ctx, name);
		ctx.getInput().pressKey(InputConstants.KEY_N);
		ctx.waitTicks(5);
		check("journal refermé (N) : " + name, ctx.computeOnClient(mc -> mc.gui.screen() == null));
	}

	/** Frappe (clic gauche) jusqu'à la mort de la cible. */
	private void kill(ClientGameTestContext ctx, TestServerContext server, int id, boolean follow) {
		for (int hit = 0; hit < 25; hit++) {
			boolean alive = server.computeOnServer(s -> s.overworld().getEntity(id) instanceof LivingEntity e && e.isAlive());
			if (!alive) {
				return;
			}
			if (follow) {
				double d = server.computeOnServer(s -> {
					Entity e = s.overworld().getEntity(id);
					return e == null ? 0.0 : e.distanceTo(player(s));
				});
				if (d > 3.0) {
					standNear(ctx, server, id);
					ctx.waitTicks(6);
				}
			}
			aim(ctx, id);
			ctx.waitTicks(2);
			ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
			ctx.waitTicks(14);
		}
		fail("cible encore en vie après 25 coups (" + id + ")");
	}

	/** Met le Log Pose dans la main (case 2, touche 2). */
	private void holdLogPose(ClientGameTestContext ctx, TestServerContext server) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			var inv = p.getInventory();
			for (int i = 0; i < inv.getContainerSize(); i++) {
				if (inv.getItem(i).is(ModItems.LOG_POSE) && i != 1) {
					ItemStack pose = inv.getItem(i), other = inv.getItem(1);
					inv.setItem(1, pose);
					inv.setItem(i, other);
					break;
				}
			}
		});
		ctx.waitTicks(3);
		ctx.getInput().pressKey(InputConstants.KEY_2);
		ctx.waitTicks(3);
	}

	/** En barque sur l'océan, à « dist » blocs du centre de l'île, tourné vers elle. */
	private void atSea(ClientGameTestContext ctx, TestServerContext server, BlockPos island, int dist) {
		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			ServerPlayer p = player(s);
			double dx = p.getX() - island.getX(), dz = p.getZ() - island.getZ();
			double len = Math.max(1.0, Math.sqrt(dx * dx + dz * dz));
			double x = island.getX() + dx / len * dist, z = island.getZ() + dz / len * dist;
			float yaw = (float) Math.toDegrees(Math.atan2(-(island.getX() - x), island.getZ() - z));
			level.getChunk((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4);
			double y = level.getSeaLevel();
			p.teleportTo(level, x, y + 0.5, z, Set.of(), yaw, -2.0F, true);
			var boat = EntityTypes.OAK_BOAT.create(level, EntitySpawnReason.COMMAND);
			if (boat != null) {
				boat.snapTo(x, y - 0.4, z, yaw, 0.0F);
				level.addFreshEntity(boat);
				p.startRiding(boat, true, true);
			}
		});
		ctx.waitTicks(160);
		ctx.runOnClient(mc -> {
			if (mc.player != null) {
				mc.player.setXRot(4.0F);
			}
		});
		ctx.waitTicks(5);
	}

	/** Se tourne vers le PNJ (sans bouger). */
	private void faceNpc(ClientGameTestContext ctx, TestServerContext server, String npc) {
		int id = waitNpc(ctx, server, npc, 60);
		if (id >= 0) {
			aim(ctx, id);
		}
	}

	/** Vue en troisième personne (caméra de test) sur l'entité, depuis « dist » blocs devant elle. */
	private void showcase(ClientGameTestContext ctx, TestServerContext server, int id, String name, double dist, double height) {
		double[] v = server.computeOnServer(s -> {
			Entity e = s.overworld().getEntity(id);
			ServerPlayer p = player(s);
			if (e == null) {
				return null;
			}
			// d'abord du côté du joueur (l'entité le regarde), puis tout autour : premier point en vue directe
			// angle de départ : devant l'entité (là où elle regarde)
			float yaw = e instanceof LivingEntity le ? le.yBodyRot : e.getYRot();
			double base = Math.atan2(Math.cos(Math.toRadians(yaw)), -Math.sin(Math.toRadians(yaw)));
			Vec3 target = new Vec3(e.getX(), e.getY() + e.getBbHeight() * 0.6, e.getZ());
			ServerLevel level = s.overworld();
			for (int k = 0; k < 16; k++) {
				double a = base + Math.toRadians(25) + (k % 2 == 0 ? 1 : -1) * Math.toRadians(22.5 * ((k + 1) / 2));
				for (double d = dist; d >= 2.0; d -= 1.0) {
					Vec3 eye = new Vec3(e.getX() + Math.cos(a) * d, target.y + height, e.getZ() + Math.sin(a) * d);
					BlockPos cell = BlockPos.containing(eye);
					if (!level.getBlockState(cell).getCollisionShape(level, cell).isEmpty()) {
						continue;
					}
					if (level.clip(new ClipContext(eye, target, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, e)).getType() == HitResult.Type.MISS) {
						return new double[] {eye.x, eye.y, eye.z, target.x, target.y, target.z};
					}
				}
			}
			return new double[] {p.getX(), p.getEyeY() + 0.5, p.getZ(), target.x, target.y, target.z};
		});
		if (v == null) {
			return;
		}
		TestCamera.lookAt(v[0], v[1], v[2], v[3], v[4], v[5]);
		TestCamera.hideHud = true;
		ctx.waitTicks(6);
		shot(ctx, name);
		TestCamera.active = false;
		TestCamera.hideHud = false;
		ctx.waitTicks(3);
	}

	// ================================================================== aides

	/** Immobilise la cible (ses coups et ses fuites rendraient la visée aléatoire). */
	private static void freeze(TestServerContext server, int id) {
		server.runOnServer(s -> {
			if (s.overworld().getEntity(id) instanceof Mob m) {
				m.setNoAi(true);
			}
		});
	}

	private int waitNpc(ClientGameTestContext ctx, TestServerContext server, String npc, int ticks) {
		for (int t = 0; t < ticks; t += 10) {
			int id = server.computeOnServer(s -> {
				ServerPlayer p = player(s);
				Entity best = null;
				for (Entity e : s.overworld().getAllEntities()) {
					if (npc.equals(StoryNpcs.idOf(e)) && e.isAlive() && (best == null || e.distanceToSqr(p) < best.distanceToSqr(p))) {
						best = e;
					}
				}
				return best == null ? -1 : best.getId();
			});
			if (id >= 0) {
				return id;
			}
			ctx.waitTicks(10);
		}
		return -1;
	}

	private int waitBoss(ClientGameTestContext ctx, TestServerContext server, Class<? extends Mob> type, int ticks) {
		for (int t = 0; t < ticks; t += 10) {
			int id = server.computeOnServer(s -> {
				ServerPlayer p = player(s);
				List<? extends Mob> list = s.overworld().getEntitiesOfClass(type, p.getBoundingBox().inflate(200), Entity::isAlive);
				return list.isEmpty() ? -1 : list.get(0).getId();
			});
			if (id >= 0) {
				return id;
			}
			ctx.waitTicks(10);
		}
		return -1;
	}

	/** Place le joueur à environ deux pas de l'entité, sur un sol libre et en vue directe, tourné vers elle. */
	private static void standNear(ClientGameTestContext ctx, TestServerContext server, int id) {
		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			Entity e = level.getEntity(id);
			if (e == null) {
				return;
			}
			BlockPos base = e.blockPosition();
			Vec3 eye = e.getBoundingBox().getCenter();
			Vec3 best = null;
			double bestScore = Double.MAX_VALUE;
			for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) for (int dy = -1; dy <= 1; dy++) {
				double d = Math.sqrt(dx * dx + dz * dz);
				if (d < 1.4 || d > 2.9) {
					continue;
				}
				BlockPos at = base.offset(dx, dy, dz);
				if (!level.getBlockState(at).getCollisionShape(level, at).isEmpty()
						|| !level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty()
						|| level.getBlockState(at.below()).getCollisionShape(level, at.below()).isEmpty()
						|| !level.getFluidState(at).isEmpty()) {
					continue;
				}
				Vec3 from = new Vec3(at.getX() + 0.5, at.getY() + 1.62, at.getZ() + 0.5);
				if (level.clip(new ClipContext(from, eye, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e)).getType() != HitResult.Type.MISS) {
					continue;
				}
				double score = Math.abs(d - 2.5) + Math.abs(dy) * 0.7;
				if (score < bestScore) {
					bestScore = score;
					best = Vec3.atBottomCenterOf(at);
				}
			}
			if (best == null) {
				best = e.position().add(2.0, 0.0, 0.0);
			}
			double dx = eye.x - best.x, dz = eye.z - best.z, dy = eye.y - (best.y + 1.62);
			float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
			float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
			player(s).teleportTo(level, best.x, best.y, best.z, Set.of(), yaw, pitch, true);
		});
	}

	/** Tourne la tête du joueur (côté client, comme la souris) vers le centre de l'entité. */
	private static void aim(ClientGameTestContext ctx, int id) {
		aim(ctx, id, false);
	}

	/** head : vise le visage (dialogues), sinon le milieu du corps (coups). */
	private static void aim(ClientGameTestContext ctx, int id, boolean head) {
		ctx.runOnClient(mc -> {
			Entity e = mc.level == null ? null : mc.level.getEntity(id);
			if (e == null || mc.player == null) {
				return;
			}
			Vec3 from = mc.player.getEyePosition();
			Vec3 to = head ? e.getEyePosition().add(0, -0.05, 0) : e.getBoundingBox().getCenter().add(0, e.getBbHeight() * 0.15, 0);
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

	/** Pose le joueur sur le sol sous lui (après une téléportation en hauteur). */
	private static void dropToGround(TestServerContext server) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			ServerLevel level = s.overworld();
			BlockPos at = p.blockPosition();
			for (int y = at.getY(); y > level.getMinY(); y--) {
				BlockPos b = new BlockPos(at.getX(), y - 1, at.getZ());
				if (!level.getBlockState(b).getCollisionShape(level, b).isEmpty() || !level.getFluidState(b).isEmpty()) {
					p.teleportTo(level, p.getX(), y, p.getZ(), Set.of(), p.getYRot(), p.getXRot(), true);
					return;
				}
			}
		});
	}

	private interface LogTest {
		boolean ok(QuestLog log);
	}

	private void waitFor(ClientGameTestContext ctx, TestServerContext server, int ticks, LogTest test) {
		for (int t = 0; t < ticks && !test.ok(state(server)); t += 5) {
			ctx.waitTicks(5);
		}
	}

	private static QuestLog state(TestServerContext server) {
		return server.computeOnServer(s -> QuestManager.log(player(s)));
	}

	private static boolean has(TestServerContext server, ItemStack what, int count) {
		return server.computeOnServer(s -> {
			var inv = player(s).getInventory();
			int n = 0;
			for (int i = 0; i < inv.getContainerSize(); i++) {
				if (inv.getItem(i).is(what.getItem())) {
					n += inv.getItem(i).getCount();
				}
			}
			return n >= count;
		});
	}

	private void shot(ClientGameTestContext ctx, String name) {
		shots++;
		ctx.takeScreenshot(String.format("quete_%02d_%s", shots, name));
	}

	private static void park(ClientGameTestContext ctx) {
		int[] size = ctx.computeOnClient(mc -> new int[] {mc.getWindow().getWidth(), mc.getWindow().getHeight()});
		ctx.getInput().setCursorPos(size[0] * 0.5, size[1] * 0.12);
	}

	private static void click(ClientGameTestContext ctx, Function<SelectionScreen, double[]> where) {
		double[] p = ctx.computeOnClient(mc -> {
			double[] g = where.apply((SelectionScreen) mc.gui.screen());
			double k = mc.getWindow().getGuiScale();
			return new double[] {g[0] * k, g[1] * k};
		});
		ctx.getInput().setCursorPos(p[0], p[1]);
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTicks(3);
	}

	private void check(String what, boolean ok) {
		log((ok ? "OK    " : "ÉCHEC ") + what);
		if (!ok) {
			failures.add(what);
		}
	}

	private void fail(String what) {
		check(what, false);
	}

	private static void log(String msg) {
		System.out.println("[QUETES] " + msg);
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
