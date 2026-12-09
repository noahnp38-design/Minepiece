package minepiece.noah.test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.MinePiece;
import minepiece.noah.ability.blackleg.BlackLegStyle;
import minepiece.noah.ability.galaxy.GalaxyStyle;
import minepiece.noah.client.quest.DialogueScreen;
import minepiece.noah.data.CombatStyle;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.Faction;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.data.PlayerProfile;
import minepiece.noah.data.Race;
import minepiece.noah.network.SelectionPayload;
import minepiece.noah.quest.Shop;
import minepiece.noah.quest.StoryNpcs;
import minepiece.noah.quest.SwordsmanTrial;
import minepiece.noah.style.CombatStyles;
import minepiece.noah.sword.SwordGear;
import minepiece.noah.world.village.SpawnVillage;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Devenir Épéiste en jeu : Kenji, le maître d'armes du dojo du village de départ (SwordsmanTrial), joué au clavier et à
 * la souris dans un vrai monde (préréglage normal, graine « minepiece », village de départ construit, commandes permises) :
 * <ol>
 *   <li>nouveau personnage (vrai paquet du menu de création) : aucun style ; fruit du Gomu donné ;</li>
 *   <li>le dojo existe (tatamis, mannequins, bannière), Kenji est au fond, face à la porte : vues du dojo et de Kenji ;</li>
 *   <li>clic droit sur Kenji : proposition de l'épreuve (carte, Accepter) ; un ennemi vaincu au poing ne compte pas ;
 *       10 ennemis vaincus au sabre (clic gauche, sabre d'abordage en main) ; retour à Kenji : Épéiste, titre, fruit
 *       gardé ; Kenji parle autrement ensuite ;</li>
 *   <li>Jambe Noire (commande /style relancée) : Kenji prévient dès la proposition ; épreuve acceptée sans cumul ;
 *       épreuve réussie : Kenji redemande ; Échap (plus tard) : rien ne change ; Accepter : Épéiste seul, Jambe Noire
 *       oubliée, fruit gardé ;</li>
 *   <li>Galaxy Style : même chose (avertissement, confirmation, pas de cumul) ;</li>
 *   <li>monde fermé puis rouvert : toujours Épéiste seul, Kenji toujours dans son dojo.</li>
 * </ol>
 *   captures : build/run/clientGameTest/screenshots, préfixe kenji_ ; vérifications : lignes "[KENJI] ...".
 */
public class SwordsmanTrialTest implements FabricClientGameTest {
	private final List<String> failures = new ArrayList<>();
	private int shots;
	private SpawnVillage.PlotInfo dojo;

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
		TestSingleplayerContext sp = ctx.worldBuilder().adjustSettings(st -> {
			var presets = st.getSettings().worldgenLoadContext().lookupOrThrow(Registries.WORLD_PRESET);
			st.setWorldType(new WorldCreationUiState.WorldTypeEntry(presets.getOrThrow(WorldPresets.NORMAL)));
			st.setSeed(System.getenv().getOrDefault("QUEST_SEED", "minepiece"));
			st.setGenerateStructures(true);
			st.setAllowCommands(true);   // /style <style> est réservé aux opérateurs
		}).create();
		boolean go;
		try {
			go = firstPart(ctx, sp);
		} catch (RuntimeException | AssertionError e) {
			sp.close();
			throw e;
		}
		sp.close();
		if (go) {
			try (TestSingleplayerContext again = sp.getWorldSave().open()) {
				reopened(ctx, again);
			}
		}
		if (!failures.isEmpty()) {
			throw new AssertionError("[SwordsmanTrialTest] échecs : " + failures);
		}
		log("TOUT EST OK");
	}

	// ================================================================== 1re partie

	private boolean firstPart(ClientGameTestContext ctx, TestSingleplayerContext sp) {
		TestServerContext server = sp.getServer();
		ctx.waitTicks(60);
		server.runCommand("time set 6000");
		server.runCommand("weather clear");
		server.runCommand("gamerule advance_time false");
		server.runCommand("gamerule advance_weather false");
		server.runCommand("gamerule spawn_mobs false");
		server.runCommand("gamerule show_advancement_messages false");

		// ------------------------------------------------------------ nouveau personnage : aucun style
		ctx.runOnClient(mc -> ClientPlayNetworking.send(new SelectionPayload(Race.HUMAN.ordinal(), Faction.PIRATE.ordinal())));
		ctx.waitTicks(20);
		clearScreen(ctx);
		state(server, "personnage créé");
		check("nouveau personnage : aucun style", is(server, CombatStyle.NONE));
		check("nouveau personnage : pas épéiste", !server.computeOnServer(s -> SwordGear.isSwordsman(player(s))));
		server.runCommand("gamemode survival @a");
		server.runCommand("effect give @a saturation infinite 0 true");
		server.runCommand("effect give @a resistance infinite 4 true");

		// ------------------------------------------------------------ le dojo et Kenji
		SpawnVillage.Layout layout = server.computeOnServer(s -> SpawnVillage.lastLayout);
		check("village de départ construit", layout != null);
		if (layout == null) {
			return false;
		}
		for (SpawnVillage.PlotInfo p : layout.plots()) {
			if ("DOJO".equals(p.kind())) {
				dojo = p;
			}
		}
		check("une maison du village est le dojo", dojo != null);
		if (dojo == null) {
			return false;
		}
		log("dojo en " + dojo.ax() + " " + dojo.y0() + " " + dojo.az() + ", façade " + dojo.facing() + ", rotation " + dojo.rot());
		String blocks = server.computeOnServer(s -> {
			ServerLevel level = s.overworld();
			int mats = 0, hay = 0, banners = 0;
			for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) for (int dy = 0; dy <= 3; dy++) {
				var b = level.getBlockState(new BlockPos(dojo.ax() + dx, dojo.y0() + dy, dojo.az() + dz));
				if (b.is(Blocks.BAMBOO_MOSAIC)) mats++;
				if (b.is(Blocks.HAY_BLOCK)) hay++;
				if (b.is(Blocks.WALL_BANNER.pick(net.minecraft.world.item.DyeColor.RED))) banners++;
			}
			return mats + " " + hay + " " + banners;
		});
		log("tatamis / mannequins / bannière : " + blocks);
		String[] n = blocks.split(" ");
		check("dojo : tatamis", Integer.parseInt(n[0]) >= 10);
		check("dojo : deux mannequins de paille", Integer.parseInt(n[1]) == 2);
		check("dojo : bannière au fond", Integer.parseInt(n[2]) == 1);
		int kenji = waitNpc(ctx, server, 200);
		check("Kenji est là", kenji >= 0);
		if (kenji < 0) {
			return false;
		}
		Vec3 spot = dojo.world(4, 1, 4);
		String where = server.computeOnServer(s -> {
			Entity e = s.overworld().getEntity(kenji);
			int count = 0;
			for (Entity x : s.overworld().getAllEntities()) {
				if (StoryNpcs.MAITRE_ARMES.equals(StoryNpcs.idOf(x)) && x.isAlive()) count++;
			}
			double d = e == null ? 99 : Math.sqrt(e.distanceToSqr(spot.x, e.getY(), spot.z));
			return String.format(java.util.Locale.ROOT, "%.2f %d", d, count);
		});
		log("Kenji : à " + where.split(" ")[0] + " bloc de sa place, " + where.split(" ")[1] + " Kenji dans le monde");
		check("Kenji est au fond du dojo", Double.parseDouble(where.split(" ")[0]) < 0.6);
		check("un seul Kenji", where.split(" ")[1].equals("1"));

		// vues : le dojo de la rue, l'intérieur depuis la porte, puis Kenji de près
		teleport(server, dojo.world(4, 1, 1), dojo.world(4, 2.5, 4));
		ctx.waitTicks(20);
		clearScreen(ctx);
		try {
			sp.getConnection().waitForChunksRender(false, 400);
		} catch (AssertionError e) {
			log("chunks pas tous affichés");
		}
		TestCamera.hideHud = true;
		Vec3 out = Vec3.atLowerCornerOf(dojo.facing().getUnitVec3i());
		Vec3 side = Vec3.atLowerCornerOf(dojo.facing().getClockWise().getUnitVec3i());
		Vec3 front = new Vec3(dojo.ax() + 0.5, dojo.y0() + 2.2, dojo.az() + 0.5).add(out.scale(dojo.d() / 2.0 + 0.5));
		Vec3 eye = front.add(out.scale(7.0)).add(side.scale(-3.0)).add(0, 1.4, 0);
		hideSelf(server, true);
		TestCamera.lookAt(eye.x, eye.y, eye.z, front.x, front.y, front.z);
		ctx.waitTicks(30);
		shot(ctx, "dojo_dehors");
		Vec3 in = dojo.world(4, 2.5, 1);
		Vec3 back = dojo.world(4, 2.0, 5);
		TestCamera.lookAt(in.x, in.y, in.z, back.x, back.y, back.z);
		ctx.waitTicks(10);
		shot(ctx, "dojo_dedans");
		portrait(ctx, server, kenji, "kenji_de_face", dojo.world(4, 1, 2.6), 0.0, 0.7);
		// Kenji regarde la porte (nord local) : sa main gauche, qui tient le sabre, est du côté des petits lx
		portrait(ctx, server, kenji, "kenji_cote_gauche_sabre", dojo.world(2.2, 1, 3.8), -0.3, 0.45);
		portrait(ctx, server, kenji, "kenji_trois_quarts", dojo.world(5.6, 1, 2.4), 0.1, 0.6);
		TestCamera.active = false;
		TestCamera.hideHud = false;
		hideSelf(server, false);

		// ------------------------------------------------------------ proposition de l'épreuve
		toTalkSpot(ctx, server);
		talk(ctx, kenji);
		check("clic droit sur Kenji : dialogue", waitScreen(ctx, DialogueScreen.class, 60));
		check("sans style : 5 répliques, pas d'avertissement", lineCount(ctx) == 5);
		dialogue(ctx, "proposition", new int[] {0, 3}, Answer.ACCEPT);
		ctx.waitTicks(10);
		check("épreuve acceptée (0/10)", trial(server) == 0);
		check("épreuve acceptée : toujours aucun style", is(server, CombatStyle.NONE));
		chatShot(ctx, "epreuve_acceptee");

		// ------------------------------------------------------------ au poing : ne compte pas
		toArena(ctx, server);
		server.runOnServer(s -> player(s).getInventory().setItem(0, ItemStack.EMPTY));
		ctx.getInput().pressKey(InputConstants.KEY_1);
		ctx.waitTicks(5);
		hit(ctx, server, "coup_de_poing");
		check("ennemi vaincu au poing : non compté", trial(server) == 0);
		ctx.waitTicks(2);
		shot(ctx, "coup_de_poing_non_compte");
		// un fruit du démon en plus : il ne doit jamais être touché (vérifié à chaque changement de style)
		server.runOnServer(s -> player(s).setAttached(ModAttachments.FRUIT, DevilFruit.GOMU_GOMU_NO_MI));

		// ------------------------------------------------------------ 10 ennemis au sabre
		server.runOnServer(s -> player(s).getInventory().setItem(0, Shop.sabreAbordage()));
		ctx.getInput().pressKey(InputConstants.KEY_1);
		ctx.waitTicks(10);
		for (int i = 1; i <= SwordsmanTrial.GOAL; i++) {
			hit(ctx, server, "sabre_" + i);
			int v = trial(server);
			check("ennemi " + i + " vaincu au sabre : " + v + "/10", v == i);
			if (i == 1 || i == 5) {
				ctx.waitTicks(2);
				shot(ctx, "epreuve_" + i + "_sur_10");
			}
		}
		ctx.waitTicks(4);
		chatShot(ctx, "epreuve_reussie");
		check("épreuve réussie, pas encore épéiste", is(server, CombatStyle.NONE));

		// ------------------------------------------------------------ retour à Kenji : Épéiste
		clearTargets(server);
		toTalkSpot(ctx, server);
		talk(ctx, kenji);
		check("retour à Kenji : dialogue", waitScreen(ctx, DialogueScreen.class, 60));
		check("enseignement : 4 répliques", lineCount(ctx) == 4);
		state(server, "Kenji enseigne");
		check("Épéiste seul (serveur)", is(server, CombatStyle.SWORDSMAN));
		check("épéiste : techniques de sabre permises", server.computeOnServer(s -> SwordGear.isSwordsman(player(s))));
		check("épreuve close", trial(server) < 0);
		check("fruit gardé (Kenji)", fruitKept(server));
		dialogue(ctx, "enseignement", new int[] {2}, Answer.NEXT);
		ctx.waitTicks(2);
		shot(ctx, "titre_epeiste");
		check("client : profil Épéiste", ctx.computeOnClient(mc -> {
			PlayerProfile pr = mc.player.getAttached(ModAttachments.PROFILE);
			return pr != null && pr.combatStyle() == CombatStyle.SWORDSMAN;
		}));
		ctx.waitTicks(20);
		chatShot(ctx, "epeiste_appris");
		talk(ctx, kenji);
		check("Kenji parle autrement ensuite (1 réplique)", waitScreen(ctx, DialogueScreen.class, 60) && lineCount(ctx) == 1);
		dialogue(ctx, "apres", new int[0], Answer.NEXT);

		// ------------------------------------------------------------ Jambe Noire : avertissement puis confirmation
		command(ctx, "style jambe_noire");
		command(ctx, "style jambe_noire");
		state(server, "/style jambe_noire relancée");
		check("Jambe Noire seule", is(server, CombatStyle.BLACK_LEG));
		otherStyle(ctx, server, kenji, "jambe_noire", CombatStyle.BLACK_LEG, true);

		// ------------------------------------------------------------ Galaxy Style : avertissement puis confirmation
		command(ctx, "style galaxy");
		command(ctx, "style galaxy");
		state(server, "/style galaxy relancée");
		check("Galaxy Style seul", is(server, CombatStyle.GALAXY));
		otherStyle(ctx, server, kenji, "galaxy", CombatStyle.GALAXY, false);
		return true;
	}

	/**
	 * Le joueur a déjà un autre style : Kenji prévient dès la proposition, l'épreuve s'accepte sans cumul ; épreuve
	 * réussie : Kenji redemande ; decline : Échap d'abord (rien ne change) ; Accepter : Épéiste seul.
	 */
	private void otherStyle(ClientGameTestContext ctx, TestServerContext server, int kenji, String name, CombatStyle style,
			boolean decline) {
		toTalkSpot(ctx, server);
		talk(ctx, kenji);
		check(name + " : dialogue", waitScreen(ctx, DialogueScreen.class, 60));
		check(name + " : proposition + avertissement (6 répliques)", lineCount(ctx) == 6);
		dialogue(ctx, name + "_avertissement", new int[0], Answer.ACCEPT);
		ctx.waitTicks(10);
		check(name + " : épreuve acceptée", trial(server) == 0);
		check(name + " : pas de cumul pendant l'épreuve", is(server, style) && !server.computeOnServer(s -> SwordGear.isSwordsman(player(s))));

		// l'épreuve elle-même est vérifiée plus haut : on la marque réussie
		server.runOnServer(s -> player(s).setAttached(SwordsmanTrial.TRIAL, SwordsmanTrial.GOAL));
		ctx.waitTicks(5);
		if (decline) {
			talk(ctx, kenji);
			check(name + " : fin d'épreuve, Kenji redemande (2 répliques)", waitScreen(ctx, DialogueScreen.class, 60) && lineCount(ctx) == 2);
			dialogue(ctx, name + "_redemande", new int[0], Answer.ESCAPE);
			ctx.waitTicks(10);
			state(server, name + " : Échap (plus tard)");
			check(name + " : plus tard, rien ne change", is(server, style) && trial(server) == SwordsmanTrial.GOAL);
		}
		talk(ctx, kenji);
		check(name + " : Kenji redemande", waitScreen(ctx, DialogueScreen.class, 60) && lineCount(ctx) == 2 && is(server, style));
		dialogue(ctx, name + "_confirmation", new int[0], Answer.ACCEPT);
		ctx.waitTicks(10);
		state(server, name + " : Accepter chez Kenji");
		check(name + " : Accepter, Épéiste seul", is(server, CombatStyle.SWORDSMAN)
				&& server.computeOnServer(s -> SwordGear.isSwordsman(player(s))));
		check(name + " : ancien style oublié", !server.computeOnServer(s -> BlackLegStyle.learned(player(s)) || GalaxyStyle.learned(player(s))));
		check(name + " : épreuve close", trial(server) < 0);
		check(name + " : fruit gardé", fruitKept(server));
		if (waitScreen(ctx, DialogueScreen.class, 40)) {
			dialogue(ctx, name + "_enseignement", new int[0], Answer.NEXT);
		} else {
			fail(name + " : pas de dialogue d'enseignement");
		}
		ctx.waitTicks(10);
		chatShot(ctx, name + "_oublie_epeiste");
	}

	// ================================================================== monde rouvert

	private void reopened(ClientGameTestContext ctx, TestSingleplayerContext sp) {
		TestServerContext server = sp.getServer();
		ctx.waitTicks(60);
		clearScreen(ctx);
		state(server, "monde rouvert");
		check("rouvert : toujours Épéiste seul", is(server, CombatStyle.SWORDSMAN));
		check("rouvert : fruit gardé", fruitKept(server));
		int kenji = waitNpc(ctx, server, 200);
		check("rouvert : Kenji toujours là", kenji >= 0);
		check("rouvert : un seul Kenji", server.computeOnServer(s -> {
			int count = 0;
			for (Entity x : s.overworld().getAllEntities()) {
				if (StoryNpcs.MAITRE_ARMES.equals(StoryNpcs.idOf(x)) && x.isAlive()) count++;
			}
			return count;
		}) == 1);
		if (dojo != null && kenji >= 0) {
			toTalkSpot(ctx, server);
			ctx.waitTicks(10);
			command(ctx, "style");
			ctx.waitTicks(4);
			aim(ctx, kenji);
			ctx.waitTicks(4);
			chatShot(ctx, "monde_rouvert");
		}
	}

	// ================================================================== actions

	/** Devant Kenji, à deux pas, tourné vers lui. */
	private void toTalkSpot(ClientGameTestContext ctx, TestServerContext server) {
		clearScreen(ctx);
		teleport(server, dojo.world(4, 1, 2), dojo.world(4, 2.6, 4));
		ctx.waitTicks(10);
	}

	/** Dans le dojo, sur le côté gauche, tourné vers le milieu de la salle (la cible apparaît là). */
	private void toArena(ClientGameTestContext ctx, TestServerContext server) {
		clearScreen(ctx);
		teleport(server, dojo.world(2, 1, 2), dojo.world(4, 2.0, 2));
		ctx.waitTicks(10);
	}

	/** Une cible (husk immobile, 1 PV, sans armure) au milieu du dojo, visée, puis un clic gauche (coup chargé). */
	private void hit(ClientGameTestContext ctx, TestServerContext server, String name) {
		clearTargets(server);
		Vec3 at = dojo.world(4, 1, 2);
		server.runCommand(String.format(java.util.Locale.ROOT,
				"summon minecraft:husk %.2f %.2f %.2f {PersistenceRequired:1b,Silent:1b,NoAI:1b,Health:1f,"
						+ "attributes:[{id:\"minecraft:max_health\",base:1},{id:\"minecraft:armor\",base:0}]}",
				at.x, at.y, at.z));
		ctx.waitTicks(4);
		int id = server.computeOnServer(s -> {
			ServerPlayer p = player(s);
			Husk best = null;
			for (Husk h : s.overworld().getEntitiesOfClass(Husk.class, p.getBoundingBox().inflate(12), Entity::isAlive)) {
				if (best == null || h.distanceToSqr(p) < best.distanceToSqr(p)) best = h;
			}
			return best == null ? -1 : best.getId();
		});
		ctx.runOnClient(mc -> {
			Entity e = mc.level == null ? null : mc.level.getEntity(id);
			if (e != null && mc.player != null) {
				look(mc.player, e.position().add(0, e.getBbHeight() * 0.55, 0));
			}
		});
		ctx.waitTicks(14);   // coup chargé
		boolean entity = ctx.computeOnClient(mc -> mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.ENTITY);
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTicks(8);
		boolean alive = server.computeOnServer(s -> {
			Entity e = s.overworld().getEntity(id);
			return e != null && e.isAlive();
		});
		log(name + " : visée sur la cible " + entity + ", cible " + (alive ? "encore en vie" : "vaincue"));
		check(name + " : cible vaincue", !alive);
	}

	/** Cibles et butin enlevés (chair putréfiée ramassée sinon). */
	private static void clearTargets(TestServerContext server) {
		server.runOnServer(s -> {
			for (Husk h : s.overworld().getEntitiesOfClass(Husk.class, player(s).getBoundingBox().inflate(48), Entity::isAlive)) {
				h.discard();
			}
		});
		server.runCommand("kill @e[type=minecraft:item]");
		server.runCommand("clear @a minecraft:rotten_flesh");
	}

	private void talk(ClientGameTestContext ctx, int id) {
		clearScreen(ctx);
		aim(ctx, id);
		ctx.waitTicks(3);
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
		ctx.waitTicks(6);
	}

	private enum Answer { ACCEPT, NEXT, ESCAPE }

	/** Lit tout le dialogue (Espace), capture les répliques demandées et la dernière (avec la carte), puis répond. */
	private void dialogue(ClientGameTestContext ctx, String name, int[] shotLines, Answer answer) {
		if (!waitScreen(ctx, DialogueScreen.class, 60)) {
			fail("pas de dialogue : " + name);
			return;
		}
		int lines = lineCount(ctx);
		log("dialogue « " + name + " » : " + lines + " répliques");
		Object screen = ctx.computeOnClient(mc -> mc.gui.screen());
		for (int guard = 0; guard < 40; guard++) {
			ctx.waitTicks(4);
			// fermé, ou remplacé par un nouveau dialogue (Kenji répond après Accepter) : celui-ci est fini
			if (ctx.computeOnClient(mc -> mc.gui.screen() != screen)) {
				break;
			}
			if (ctx.computeOnClient(mc -> mc.gui.screen() instanceof DialogueScreen d && d.isTyping())) {
				ctx.getInput().pressKey(InputConstants.KEY_SPACE);
				ctx.waitTicks(3);
			}
			int[] st = ctx.computeOnClient(mc -> mc.gui.screen() instanceof DialogueScreen d ? new int[] {d.lineIndex(), d.lineCount()} : null);
			if (st == null) {
				break;
			}
			boolean last = st[0] >= st[1] - 1;
			for (int l : shotLines) {
				if (l == st[0] && !last) {
					park(ctx);
					shot(ctx, name + "_replique_" + (st[0] + 1));
				}
			}
			if (last) {
				park(ctx);
				shot(ctx, name + "_fin");
				if (answer == Answer.ESCAPE) {
					ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
					break;
				}
			}
			ctx.getInput().pressKey(last && answer == Answer.ACCEPT ? InputConstants.KEY_RETURN : InputConstants.KEY_SPACE);
		}
		ctx.waitTicks(6);
		// fermé (après Accepter, Kenji peut rouvrir un nouveau dialogue : ce n'est plus le même écran)
		check("dialogue « " + name + " » fermé", ctx.computeOnClient(mc -> mc.gui.screen() != screen));
	}

	/** Commande tapée dans le chat, comme un joueur (Entrée). */
	private static void command(ClientGameTestContext ctx, String cmd) {
		clearScreen(ctx);
		ctx.setScreen(() -> new ChatScreen("/" + cmd, false));
		ctx.waitTicks(4);
		ctx.getInput().pressKey(InputConstants.KEY_RETURN);
		ctx.waitTicks(10);
		clearScreen(ctx);
	}

	/** Vue fixe (sans interface) depuis la case donnée vers Kenji ; aim : hauteur visée en fraction de sa taille. */
	private void portrait(ClientGameTestContext ctx, TestServerContext server, int id, String name, Vec3 from, double rise, double aim) {
		double[] t = server.computeOnServer(s -> {
			Entity e = s.overworld().getEntity(id);
			return e == null ? null : new double[] {e.getX(), e.getY() + e.getBbHeight() * aim, e.getZ()};
		});
		if (t == null) {
			return;
		}
		TestCamera.lookAt(from.x, from.y + 1.5 + rise, from.z, t[0], t[1], t[2]);
		ctx.waitTicks(8);
		shot(ctx, name);
	}

	/** Joueur invisible pendant les vues fixes (il ne masque pas la scène). */
	private static void hideSelf(TestServerContext server, boolean hide) {
		server.runCommand(hide ? "effect give @a invisibility infinite 0 true" : "effect clear @a invisibility");
	}

	// ================================================================== aides

	private static void teleport(TestServerContext server, Vec3 feet, Vec3 target) {
		Vec3 eye = feet.add(0, 1.62, 0);
		double dx = target.x - eye.x, dy = target.y - eye.y, dz = target.z - eye.z;
		float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
		float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
		server.runOnServer(s -> player(s).teleportTo(s.overworld(), feet.x, feet.y, feet.z, Set.of(), yaw, pitch, true));
	}

	private static void aim(ClientGameTestContext ctx, int id) {
		ctx.runOnClient(mc -> {
			Entity e = mc.level == null ? null : mc.level.getEntity(id);
			if (e != null && mc.player != null) {
				look(mc.player, e.getEyePosition().add(0, -0.15, 0));
			}
		});
	}

	private static void look(net.minecraft.world.entity.player.Player p, Vec3 to) {
		Vec3 from = p.getEyePosition();
		double dx = to.x - from.x, dy = to.y - from.y, dz = to.z - from.z;
		float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
		float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
		p.setYRot(yaw);
		p.setXRot(pitch);
		p.yRotO = yaw;
		p.xRotO = pitch;
		p.setYHeadRot(yaw);
	}

	private static int trial(TestServerContext server) {
		return server.computeOnServer(s -> SwordsmanTrial.progress(player(s)));
	}

	private static int lineCount(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> mc.gui.screen() instanceof DialogueScreen d ? d.lineCount() : -1);
	}

	private static boolean is(TestServerContext server, CombatStyle style) {
		return server.computeOnServer(s -> {
			ServerPlayer p = player(s);
			List<CombatStyle> h = CombatStyles.held(p);
			PlayerProfile pr = p.getAttached(ModAttachments.PROFILE);
			if (style == CombatStyle.NONE) {
				return h.isEmpty() && pr != null && pr.combatStyle() == CombatStyle.NONE;
			}
			return h.size() == 1 && h.get(0) == style && pr != null && pr.combatStyle() == style;
		});
	}

	private static boolean fruitKept(TestServerContext server) {
		return server.computeOnServer(s -> player(s).getAttached(ModAttachments.FRUIT) == DevilFruit.GOMU_GOMU_NO_MI);
	}

	private static void state(TestServerContext server, String when) {
		String st = server.computeOnServer(s -> {
			ServerPlayer p = player(s);
			PlayerProfile pr = p.getAttached(ModAttachments.PROFILE);
			return "styles tenus " + CombatStyles.held(p) + ", profil " + (pr == null ? "-" : pr.combatStyle())
					+ ", épéiste " + SwordGear.isSwordsman(p) + ", épreuve " + SwordsmanTrial.progress(p)
					+ ", fruit " + p.getAttached(ModAttachments.FRUIT);
		});
		log(when + " : " + st);
	}

	private int waitNpc(ClientGameTestContext ctx, TestServerContext server, int ticks) {
		for (int t = 0; t < ticks; t += 10) {
			int id = server.computeOnServer(s -> {
				for (Entity e : s.overworld().getAllEntities()) {
					if (StoryNpcs.MAITRE_ARMES.equals(StoryNpcs.idOf(e)) && e.isAlive()) {
						return e.getId();
					}
				}
				return -1;
			});
			if (id >= 0) {
				return id;
			}
			ctx.waitTicks(10);
		}
		return -1;
	}

	private boolean waitScreen(ClientGameTestContext ctx, Class<?> type, int ticks) {
		for (int i = 0; i < ticks && !ctx.computeOnClient(mc -> type.isInstance(mc.gui.screen())); i++) {
			ctx.waitTicks(1);
		}
		return ctx.computeOnClient(mc -> type.isInstance(mc.gui.screen()));
	}

	/** Ferme l'écran de création du personnage (et tout autre écran) s'il est ouvert. */
	private static void clearScreen(ClientGameTestContext ctx) {
		for (int i = 0; i < 3 && ctx.computeOnClient(mc -> mc.gui.screen() != null); i++) {
			ctx.setScreen(() -> null);
			ctx.waitTicks(3);
		}
	}

	/** Capture avec le chat ouvert (tous les messages récents visibles). */
	private void chatShot(ClientGameTestContext ctx, String name) {
		ctx.setScreen(() -> new ChatScreen("", false));
		ctx.waitTicks(4);
		park(ctx);
		shot(ctx, name);
		clearScreen(ctx);
	}

	private void shot(ClientGameTestContext ctx, String name) {
		shots++;
		ctx.takeScreenshot(String.format("kenji_%02d_%s", shots, name));
	}

	private static void park(ClientGameTestContext ctx) {
		int[] size = ctx.computeOnClient(mc -> new int[] {mc.getWindow().getWidth(), mc.getWindow().getHeight()});
		ctx.getInput().setCursorPos(size[0] * 0.5, size[1] * 0.12);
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
		System.out.println("[KENJI] " + msg);
		MinePiece.LOGGER.info("[KENJI] {}", msg);
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
