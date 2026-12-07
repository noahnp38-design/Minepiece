package minepiece.noah.test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.MinePiece;
import minepiece.noah.ability.blackleg.BlackLegAttacks;
import minepiece.noah.ability.blackleg.BlackLegStyle;
import minepiece.noah.client.blackleg.BlackLegAnimator;
import minepiece.noah.client.blackleg.BlackLegClient;
import minepiece.noah.client.quest.DialogueScreen;
import minepiece.noah.quest.StoryNpcs;
import minepiece.noah.quest.ZeffTrial;
import minepiece.noah.world.baratie.Baratie;
import minepiece.noah.world.baratie.BaratiePiece;
import minepiece.noah.world.baratie.BaratieZeff;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Zeff au Baratie et l'épreuve de la Jambe Noire, joués dans un vrai monde (préréglage normal, graine « baratie », le
 * Baratie généré naturellement, comme BaratieVisualTest) :
 * Zeff posé à la génération derrière le comptoir du bar (un seul), vues de la salle et de Zeff ; clic droit : dialogue,
 * proposition de l'épreuve (carte, Accepter) ; technique W refusée pendant l'épreuve ; élimination à l'épée non comptée ;
 * coups de pied simples au clic gauche sur des cibles du pont : 4 éliminations, monde fermé puis rouvert (progression
 * gardée), 6 autres ; retour à Zeff : style appris (titre, barre W X C V ouverte), Premier Hachis lancé ; Zeff tué :
 * il revient à sa place.
 *   captures : build/run/clientGameTest/screenshots, préfixe zeff_ ; vérifications : lignes "[ZEFF] ...".
 */
public class ZeffTrialTest implements FabricClientGameTest {
	private final List<String> failures = new ArrayList<>();
	private int shots;
	private static BlockPos origin;
	private static Rotation rotation;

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
			st.setSeed("baratie");
			st.setGenerateStructures(true);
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
			// ------------------------------------------------------------ monde rouvert : la progression est gardée
			try (TestSingleplayerContext again = sp.getWorldSave().open()) {
				secondPart(ctx, again);
			}
		}
		if (!failures.isEmpty()) {
			throw new AssertionError("[ZeffTrialTest] échecs : " + failures);
		}
		log("TOUT EST OK");
	}

	// ================================================================== 1re partie : Zeff, dialogue, début de l'épreuve

	private boolean firstPart(ClientGameTestContext ctx, TestSingleplayerContext sp) {
		TestServerContext server = sp.getServer();
		ctx.waitTicks(60);
		clearScreen(ctx);
		server.runCommand("time set 6000");
		server.runCommand("weather clear");
		server.runCommand("gamerule advance_time false");
		server.runCommand("gamerule advance_weather false");
		server.runCommand("gamerule spawn_mobs false");
		server.runCommand("gamerule show_advancement_messages false");
		boolean found = server.computeOnServer(ZeffTrialTest::locate);
		check("Baratie trouvé (graine « baratie »)", found);
		if (!found) {
			return false;
		}
		log("Baratie en " + origin.toShortString() + ", rotation " + rotation);
		server.runCommand("gamemode survival @a");
		server.runCommand("effect give @a saturation infinite 0 true");
		server.runCommand("effect give @a resistance infinite 4 true");
		teleport(server, w(16, 2, 1), w(18, 3.6, 0));
		ctx.waitTicks(20);
		clearScreen(ctx);
		try {
			sp.getConnection().waitForChunksRender(false, 400);
		} catch (AssertionError e) {
			log("chunks pas tous affichés");
		}

		// ------------------------------------------------------------ Zeff est là, derrière le comptoir, et seul
		int zeff = waitNpc(ctx, server, 200);
		check("Zeff est au Baratie", zeff >= 0);
		if (zeff < 0) {
			return false;
		}
		ctx.waitTicks(60);   // passage de BaratieZeff.tick (toutes les 2 s) : il ne doit pas en ajouter un second
		String where = server.computeOnServer(s -> {
			Entity e = s.overworld().getEntity(zeff);
			BlockPos cell = BaratieZeff.cell(origin, rotation);
			double d = e == null ? 99 : Math.sqrt(e.distanceToSqr(cell.getX() + 0.5, cell.getY(), cell.getZ() + 0.5));
			int n = s.overworld().getEntities(StoryNpcs.ZEFF_TYPE, new AABB(cell).inflate(60), x -> true).size();
			return String.format("%.2f %d %.0f %.0f", d, n, e == null ? 0 : e.getYRot(), BaratieZeff.yaw(rotation));
		});
		String[] wz = where.split(" ");
		log("Zeff : à " + wz[0] + " bloc de sa case, " + wz[1] + " Zeff sur le bateau, orientation " + wz[2] + " (attendue " + wz[3] + ")");
		check("Zeff est derrière le comptoir du bar", Double.parseDouble(wz[0].replace(',', '.')) < 0.6);
		check("un seul Zeff (pas de doublon)", Integer.parseInt(wz[1]) == 1);

		// vues : la salle et le bar, puis Zeff de près
		TestCamera.hideHud = true;
		Vec3 a = w(-2, 4.4, 7);
		Vec3 b = w(18, 3.6, 0);
		TestCamera.lookAt(a.x, a.y, a.z, b.x, b.y, b.z);
		ctx.waitTicks(30);
		shot(ctx, "salle_et_bar");
		portrait(ctx, server, zeff, "zeff_derriere_le_comptoir", w(15, 2, 3), 0.45);
		portrait(ctx, server, zeff, "zeff_de_face", w(15, 2, 0), 0.75);
		portrait(ctx, server, zeff, "zeff_de_cote", w(18, 2, 4), 0.6);
		// côté droit, à hauteur de genou, depuis le couloir du bar : la jambe de bois
		portrait(ctx, server, zeff, "jambe_de_bois", w(19, 2, -3), -0.4, 0.3);
		TestCamera.active = false;
		TestCamera.hideHud = false;

		// ------------------------------------------------------------ dialogue : proposition de l'épreuve
		talk(ctx, server, zeff);
		check("clic droit sur Zeff : dialogue", waitScreen(ctx, DialogueScreen.class, 60));
		dialogue(ctx, "proposition", new int[] {0, 3}, true);
		ctx.waitTicks(10);
		int t0 = trial(server);
		check("épreuve acceptée (serveur : " + t0 + "/10)", t0 == 0);
		check("épreuve acceptée (client)", ctx.computeOnClient(mc -> BlackLegClient.trial(mc.player)) == 0);
		check("style pas encore appris", !server.computeOnServer(s -> BlackLegStyle.learned(player(s))));
		ctx.waitTicks(20);
		shot(ctx, "epreuve_acceptee_chat");

		// ------------------------------------------------------------ pendant l'épreuve : techniques fermées
		ctx.getInput().pressKey(InputConstants.KEY_Z);
		ctx.waitTicks(4);
		check("W (Premier Hachis) refusé pendant l'épreuve", !server.computeOnServer(s -> BlackLegAttacks.active(player(s))));

		// ------------------------------------------------------------ sur le pont : une élimination à l'épée ne compte pas
		toDeck(ctx, server);
		server.runOnServer(s -> player(s).setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD)));
		ctx.waitTicks(10);
		hit(ctx, server, "epee", false);
		check("élimination à l'épée : non comptée", trial(server) == 0);
		clearTargets(server);
		server.runOnServer(s -> player(s).setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY));
		ctx.waitTicks(25);
		boolean guard = server.computeOnServer(s -> Boolean.TRUE.equals(player(s).getAttached(BlackLegStyle.GUARD)));
		boolean page = ctx.computeOnClient(mc -> BlackLegClient.stylePage() && BlackLegAnimator.active(mc.player));
		check("mains vides : Jambe Noire affichée (serveur " + guard + ", client " + page + ")", guard && page);
		shot(ctx, "barre_epreuve_0_sur_10");

		// ------------------------------------------------------------ 4 éliminations à coups de pied
		for (int i = 1; i <= 4; i++) {
			hit(ctx, server, "coup_de_pied_" + i, i == 1);
			int n = trial(server);
			check("coup de pied " + i + " : " + n + "/10", n == i);
		}
		ctx.waitTicks(10);
		shot(ctx, "barre_epreuve_4_sur_10");
		return true;
	}

	// ================================================================== 2e partie : monde rouvert, fin de l'épreuve

	private void secondPart(ClientGameTestContext ctx, TestSingleplayerContext sp) {
		TestServerContext server = sp.getServer();
		ctx.waitTicks(60);
		clearScreen(ctx);
		int kept = trial(server);
		check("monde rouvert : progression gardée (" + kept + "/10)", kept == 4);
		check("monde rouvert : progression connue du client", ctx.computeOnClient(mc -> BlackLegClient.trial(mc.player)) == 4);
		try {
			sp.getConnection().waitForChunksRender(false, 400);
		} catch (AssertionError e) {
			log("chunks pas tous affichés");
		}
		toDeck(ctx, server);
		ctx.waitTicks(25);
		for (int i = 5; i <= 10; i++) {
			hit(ctx, server, "coup_de_pied_" + i, i == 10);
			int n = trial(server);
			check("coup de pied " + i + " : " + n + "/10", n == i);
		}
		ctx.waitTicks(10);
		shot(ctx, "epreuve_reussie");
		check("épreuve réussie, style pas encore appris", !server.computeOnServer(s -> BlackLegStyle.learned(player(s))));

		// ------------------------------------------------------------ retour à Zeff : il enseigne le style
		int zeff = waitNpc(ctx, server, 200);
		check("Zeff toujours là après réouverture", zeff >= 0);
		if (zeff < 0) {
			return;
		}
		teleport(server, w(16, 2, 1), w(18, 3.6, 0));
		ctx.waitTicks(20);
		talk(ctx, server, zeff);
		check("retour à Zeff : dialogue", waitScreen(ctx, DialogueScreen.class, 60));
		// le style est appris dès que Zeff parle (le dialogue s'ouvre après)
		check("style appris (serveur)", server.computeOnServer(s -> BlackLegStyle.learned(player(s))));
		check("épreuve close (serveur)", trial(server) < 0);
		dialogue(ctx, "enseignement", new int[] {1, 2}, false);
		ctx.waitTicks(4);
		shot(ctx, "titre_jambe_noire");
		check("style appris (client)", ctx.computeOnClient(mc -> BlackLegClient.learned(mc.player) && BlackLegClient.trial(mc.player) < 0));
		ctx.waitTicks(60);
		shot(ctx, "barre_jambe_noire_ouverte");

		// ------------------------------------------------------------ les techniques marchent maintenant
		toDeck(ctx, server);
		clearTargets(server);   // chair du dernier husk ramassée sinon (main plus vide)
		server.runCommand(huskAt(w(-8, 2, 25), 200));
		ctx.waitTicks(10);
		aimNearestHusk(ctx, server);
		ctx.waitTicks(3);
		// vu de côté, comme les coups de pied
		Vec3 eye = w(-13, 4, 21);
		Vec3 at = w(-8, 3, 22);
		TestCamera.lookAt(eye.x, eye.y, eye.z, at.x, at.y, at.z);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.waitTicks(2);
		ctx.getInput().pressKey(InputConstants.KEY_Z);
		boolean cast = false;
		int waited = 0;
		for (; waited < 6 && !cast; waited++) {
			ctx.waitTicks(1);
			cast = server.computeOnServer(s -> BlackLegAttacks.active(player(s)));
		}
		check("W : Premier Hachis lancé une fois le style appris", cast);
		ctx.waitTicks(Math.max(0, 6 - waited));
		for (int t = 0; t < 3; t++) {
			shot(ctx, "premier_hachis_" + t);
			ctx.waitTicks(5);
		}
		TestCamera.active = false;
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		ctx.waitTicks(40);
		clearTargets(server);

		// ------------------------------------------------------------ Zeff parle autrement maintenant
		teleport(server, w(16, 2, 1), w(18, 3.6, 0));
		ctx.waitTicks(20);
		talk(ctx, server, zeff);
		if (waitScreen(ctx, DialogueScreen.class, 60)) {
			dialogue(ctx, "apres", new int[] {0}, false);
		} else {
			fail("Zeff ne répond plus après l'enseignement");
		}

		// ------------------------------------------------------------ Zeff enlevé (/kill) : il revient à sa place
		server.runCommand("kill @e[type=minepiece:zeff]");
		ctx.waitTicks(5);
		check("Zeff enlevé", server.computeOnServer(s -> s.overworld().getEntity(zeff) == null || !s.overworld().getEntity(zeff).isAlive()));
		int back = -1;
		for (int t = 0; t < 160 && back < 0; t += 10) {
			ctx.waitTicks(10);
			back = server.computeOnServer(s -> {
				BlockPos cell = BaratieZeff.cell(origin, rotation);
				var list = s.overworld().getEntities(StoryNpcs.ZEFF_TYPE, new AABB(cell).inflate(2), Entity::isAlive);
				return list.isEmpty() ? -1 : list.get(0).getId();
			});
		}
		check("Zeff revenu derrière le comptoir", back >= 0);
		ctx.waitTicks(20);
		int n = server.computeOnServer(s -> s.overworld().getEntities(StoryNpcs.ZEFF_TYPE,
				new AABB(BaratieZeff.cell(origin, rotation)).inflate(60), Entity::isAlive).size());
		check("toujours un seul Zeff (" + n + ")", n == 1);
		if (back >= 0) {
			aim(ctx, back);
			ctx.waitTicks(10);
			shot(ctx, "zeff_revenu");
		}
	}

	// ================================================================== actions

	/** Le joueur sur le pont du Baratie (côté tribord), tourné vers le large. */
	private static void toDeck(ClientGameTestContext ctx, TestServerContext server) {
		teleport(server, w(-8, 2, 18), w(-8, 2.6, 24));
		ctx.waitTicks(10);
		clearScreen(ctx);
	}

	/**
	 * Une cible (husk immobile, 1 PV) à deux pas devant le joueur, visée, puis un clic gauche. film : quelques images vues de
	 * côté pendant le coup de pied.
	 */
	private void hit(ClientGameTestContext ctx, TestServerContext server, String name, boolean film) {
		clearTargets(server);
		server.runCommand(huskAt(w(-8, 2, 20), 1));
		ctx.waitTicks(4);
		aimNearestHusk(ctx, server);
		ctx.waitTicks(12);   // coup chargé (Minecraft : force de l'attaque)
		if (film) {
			Vec3 eye = w(-11.5, 3.4, 18.6);
			Vec3 at = w(-8, 2.9, 19.2);
			TestCamera.lookAt(eye.x, eye.y, eye.z, at.x, at.y, at.z);
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			ctx.waitTicks(2);
		}
		boolean entity = ctx.computeOnClient(mc -> mc.hitResult != null && mc.hitResult.getType() == net.minecraft.world.phys.HitResult.Type.ENTITY);
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		String anim = ctx.computeOnClient(mc -> {
			BlackLegAnimator.Action a = BlackLegAnimator.action(mc.player);
			return a == null ? "aucune" : a.name;
		});
		log(name + " : visée sur la cible " + entity + ", animation " + anim);
		if (film) {
			for (int t = 0; t < 8; t += 2) {
				shot(ctx, name + "_" + t);
				ctx.waitTicks(2);
			}
			TestCamera.active = false;
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		}
		ctx.waitTicks(10);
		String left = server.computeOnServer(s -> {
			StringBuilder b = new StringBuilder();
			for (Husk h : s.overworld().getEntitiesOfClass(Husk.class, new AABB(w(-8, 2, 20), w(-8, 2, 20)).inflate(4), Entity::isAlive)) {
				b.append(String.format(java.util.Locale.ROOT, " %.2f PV", h.getHealth()));
			}
			return b.toString();
		});
		if (!left.isEmpty()) {
			log(name + " : cible encore en vie," + left);
		}
		check(name + " : cible vaincue", left.isEmpty());
	}

	/**
	 * Cibles et butin enlevés sans rien lâcher : un /kill fait tomber de la chair putréfiée, que le joueur ramasse (main
	 * plus vide = plus de coup de pied).
	 */
	private static void clearTargets(TestServerContext server) {
		server.runOnServer(s -> {
			for (Husk h : s.overworld().getEntitiesOfClass(Husk.class, player(s).getBoundingBox().inflate(48), Entity::isAlive)) {
				h.discard();
			}
		});
		server.runCommand("kill @e[type=minecraft:item]");
		server.runCommand("clear @a minecraft:rotten_flesh");
	}

	/** Husk immobile, sans armure (l'armure naturelle du husk ramène le coup de poing de 1 à 0,94 : il survivrait à 1 PV). */
	private static String huskAt(Vec3 at, int health) {
		return String.format(java.util.Locale.ROOT,
				"summon minecraft:husk %.2f %.2f %.2f {PersistenceRequired:1b,Silent:1b,NoAI:1b,Health:%df,"
						+ "attributes:[{id:\"minecraft:max_health\",base:%d},{id:\"minecraft:armor\",base:0}]}",
				at.x, at.y, at.z, health, health);
	}

	private static void aimNearestHusk(ClientGameTestContext ctx, TestServerContext server) {
		int id = server.computeOnServer(s -> {
			ServerPlayer p = player(s);
			Husk best = null;
			for (Husk h : s.overworld().getEntitiesOfClass(Husk.class, p.getBoundingBox().inflate(12), Entity::isAlive)) {
				if (best == null || h.distanceToSqr(p) < best.distanceToSqr(p)) {
					best = h;
				}
			}
			return best == null ? -1 : best.getId();
		});
		ctx.runOnClient(mc -> {
			Entity e = mc.level == null ? null : mc.level.getEntity(id);
			if (e == null || mc.player == null) {
				return;
			}
			look(mc.player, e.position().add(0, e.getBbHeight() * 0.55, 0));
		});
	}

	private void talk(ClientGameTestContext ctx, TestServerContext server, int id) {
		clearScreen(ctx);
		aim(ctx, id);
		ctx.waitTicks(3);
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
		ctx.waitTicks(6);
	}

	/** Lit tout le dialogue (Espace), capture les répliques demandées, Entrée (accepter) ou Espace à la fin. */
	private void dialogue(ClientGameTestContext ctx, String name, int[] shotLines, boolean accept) {
		if (!waitScreen(ctx, DialogueScreen.class, 60)) {
			fail("pas de dialogue : " + name);
			return;
		}
		int lines = ctx.computeOnClient(mc -> mc.gui.screen() instanceof DialogueScreen d ? d.lineCount() : 0);
		log("dialogue « " + name + " » : " + lines + " répliques");
		for (int guard = 0; guard < 40; guard++) {
			ctx.waitTicks(4);
			if (!ctx.computeOnClient(mc -> mc.gui.screen() instanceof DialogueScreen)) {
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
			}
			ctx.getInput().pressKey(last && accept ? InputConstants.KEY_RETURN : InputConstants.KEY_SPACE);
		}
		ctx.waitTicks(6);
		check("dialogue « " + name + " » fermé", ctx.computeOnClient(mc -> mc.gui.screen() == null));
	}

	/** Vue fixe (sans interface) depuis la case donnée vers le buste de Zeff. */
	private void portrait(ClientGameTestContext ctx, TestServerContext server, int id, String name, Vec3 from, double rise) {
		portrait(ctx, server, id, name, from, rise, 0.62);
	}

	/** aim : hauteur visée sur Zeff, en fraction de sa taille (0.62 : buste, 0.3 : genoux). */
	private void portrait(ClientGameTestContext ctx, TestServerContext server, int id, String name, Vec3 from, double rise, double aim) {
		double[] t = server.computeOnServer(s -> {
			Entity e = s.overworld().getEntity(id);
			return e == null ? null : new double[] {e.getX(), e.getY() + e.getBbHeight() * aim, e.getZ()};
		});
		if (t == null) {
			return;
		}
		TestCamera.lookAt(from.x, from.y + 1.5 + rise, from.z, t[0], t[1] + 0.25, t[2]);
		ctx.waitTicks(8);
		shot(ctx, name);
	}

	// ================================================================== aides

	/** Trouve le Baratie le plus proche (comme /locate), charge ses chunks, retient son centre et sa rotation. */
	private static boolean locate(MinecraftServer s) {
		ServerLevel level = s.overworld();
		var holder = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(Baratie.KEY);
		BlockPos near = level.findNearestMapStructure(HolderSet.direct(holder), level.getRespawnData().pos(), 100, false);
		if (near == null) {
			return false;
		}
		Structure structure = holder.value();
		StructureStart start = level.getChunk(near.getX() >> 4, near.getZ() >> 4).getStartForStructure(structure);
		if (start == null || start.getPieces().isEmpty()) {
			return false;
		}
		for (StructurePiece piece : start.getPieces()) {
			if (piece instanceof BaratiePiece bp) {
				origin = bp.origin();
				rotation = bp.rotation();
			}
		}
		var box = start.getBoundingBox();
		for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) {
			for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) {
				level.getChunk(x, z);
			}
		}
		return origin != null;
	}

	/** Centre de la case locale (x, z) du bateau (x vers la proue, z en travers), y au-dessus du niveau de la mer. */
	private static Vec3 w(double x, double y, double z) {
		int[] c = switch (rotation) {
			case CLOCKWISE_90 -> new int[] {(int) -z, (int) x};
			case CLOCKWISE_180 -> new int[] {(int) -x, (int) -z};
			case COUNTERCLOCKWISE_90 -> new int[] {(int) z, (int) -x};
			default -> new int[] {(int) x, (int) z};
		};
		return new Vec3(origin.getX() + c[0] + 0.5, origin.getY() + y, origin.getZ() + c[1] + 0.5);
	}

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
		return server.computeOnServer(s -> ZeffTrial.progress(player(s)));
	}

	private int waitNpc(ClientGameTestContext ctx, TestServerContext server, int ticks) {
		for (int t = 0; t < ticks; t += 10) {
			int id = server.computeOnServer(s -> {
				for (Entity e : s.overworld().getAllEntities()) {
					if (StoryNpcs.ZEFF.equals(StoryNpcs.idOf(e)) && e.isAlive()) {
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

	private void shot(ClientGameTestContext ctx, String name) {
		shots++;
		ctx.takeScreenshot(String.format("zeff_%02d_%s", shots, name));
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
		System.out.println("[ZEFF] " + msg);
		MinePiece.LOGGER.info("[ZEFF] {}", msg);
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
