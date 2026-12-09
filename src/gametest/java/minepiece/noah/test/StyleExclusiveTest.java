package minepiece.noah.test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.MinePiece;
import minepiece.noah.ability.blackleg.BlackLegStyle;
import minepiece.noah.ability.galaxy.GalaxyStyle;
import minepiece.noah.client.blackleg.BlackLegClient;
import minepiece.noah.client.galaxy.GalaxyClient;
import minepiece.noah.client.quest.DialogueScreen;
import minepiece.noah.data.CombatStyle;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.Faction;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.data.PlayerProfile;
import minepiece.noah.data.Race;
import minepiece.noah.item.ModItems;
import minepiece.noah.network.SelectionPayload;
import minepiece.noah.quest.StoryNpcs;
import minepiece.noah.quest.ZeffTrial;
import minepiece.noah.style.CombatStyles;
import minepiece.noah.sword.SwordGear;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Un seul style de combat à la fois (CombatStyles), joué au clavier et à la souris dans un vrai monde :
 * <ol>
 *   <li>menu de création (vrai paquet de sélection) : nouveau personnage sans style ; fruit du Gomu donné ;</li>
 *   <li>parchemin du Galaxy Style (clic droit) : appris sans question ; parchemin de la Jambe Noire : avertissement, rien ne
 *       change ; 5 s plus tard, clic droit MAINTENU : toujours rien ; relâché puis nouveau clic : Jambe Noire apprise, Galaxy
 *       oublié, fruit gardé ; parchemin du Galaxy Style relu : avertissement, pas de cumul ;</li>
 *   <li>fruit + style : touche R, page du fruit puis de la Jambe Noire ;</li>
 *   <li>commande /style tapée dans le chat : avertissement, puis relancée : remplacée (Galaxy, puis Épéiste) ;</li>
 *   <li>Zeff : avertissement dans la proposition, épreuve acceptée sans cumul ; épreuve réussie : Zeff redemande, Accepter :
 *       Jambe Noire, plus épéiste ;</li>
 *   <li>« ancien monde » : trois styles posés en même temps, monde fermé puis rouvert : un seul style (Jambe Noire), parchemin
 *       du Galaxy Style rendu, fruit gardé ; rouvert encore : rien de plus (pas de second parchemin).</li>
 * </ol>
 *   captures : build/run/clientGameTest/screenshots, préfixe style_ ; vérifications : lignes "[STYLE] ...".
 */
public class StyleExclusiveTest implements FabricClientGameTest {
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
			mc.options.fov().set(75);
			mc.options.setCameraType(CameraType.FIRST_PERSON);
		});
		// commandes permises (joueur opérateur) : /style &lt;style&gt; est réservé aux opérateurs
		TestSingleplayerContext sp = ctx.worldBuilder().adjustSettings(st -> st.setAllowCommands(true)).create();
		try {
			firstPart(ctx, sp);
		} catch (RuntimeException | AssertionError e) {
			sp.close();
			throw e;
		}
		sp.close();
		// ------------------------------------------------------------ monde rouvert : ramené à un seul style
		try (TestSingleplayerContext again = sp.getWorldSave().open()) {
			reopened(ctx, again);
		}
		// ------------------------------------------------------------ rouvert encore : rien ne bouge
		try (TestSingleplayerContext third = sp.getWorldSave().open()) {
			reopenedAgain(ctx, third);
		}
		if (!failures.isEmpty()) {
			throw new AssertionError("[StyleExclusiveTest] échecs : " + failures);
		}
		log("TOUT EST OK");
	}

	// ================================================================== 1re partie

	private void firstPart(ClientGameTestContext ctx, TestSingleplayerContext sp) {
		TestServerContext server = sp.getServer();
		ctx.waitTicks(40);
		server.runCommand("time set noon");
		server.runCommand("weather clear");
		server.runCommand("gamerule advance_time false");
		server.runCommand("gamerule advance_weather false");
		server.runCommand("gamerule spawn_mobs false");
		server.runCommand("gamerule show_advancement_messages false");
		server.runCommand("gamemode survival @a");
		server.runCommand("effect give @a saturation infinite 0 true");
		server.runCommand("effect give @a resistance infinite 4 true");

		// ------------------------------------------------------------ menu de création : aucun style au départ
		check("monde neuf : pas encore de personnage", server.computeOnServer(s -> !player(s).hasAttached(ModAttachments.PROFILE)));
		ctx.runOnClient(mc -> ClientPlayNetworking.send(new SelectionPayload(Race.HUMAN.ordinal(), Faction.PIRATE.ordinal())));
		ctx.waitTicks(10);
		clearScreen(ctx);
		String created = server.computeOnServer(s -> {
			PlayerProfile pr = player(s).getAttached(ModAttachments.PROFILE);
			return pr == null ? "aucun profil" : pr.combatStyle() + " / " + CombatStyles.current(player(s));
		});
		log("profil créé par le menu : " + created);
		check("nouveau personnage : aucun style (" + created + ")", created.equals("NONE / NONE"));
		check("nouveau personnage : pas épéiste", !server.computeOnServer(s -> SwordGear.isSwordsman(player(s))));
		server.runOnServer(s -> player(s).setAttached(ModAttachments.FRUIT, DevilFruit.GOMU_GOMU_NO_MI));
		lookUp(server);
		ctx.waitTicks(10);
		command(ctx, "style");
		ctx.waitTicks(10);
		chatShot(ctx, "nouveau_personnage_sans_style");

		// ------------------------------------------------------------ parchemin du Galaxy Style : appris sans question
		give(server, 0, ModItems.GALAXY_STYLE_SCROLL);
		give(server, 1, ModItems.BLACK_LEG_STYLE_SCROLL);
		ctx.getInput().pressKey(InputConstants.KEY_1);
		ctx.waitTicks(4);
		rightClick(ctx);
		state(server, "après le parchemin du Galaxy Style");
		check("Galaxy Style appris", is(server, CombatStyle.GALAXY));
		check("parchemin du Galaxy Style consommé", count(server, 0) == 0);
		check("fruit gardé (Galaxy)", fruitKept(server));
		chatShot(ctx, "galaxy_appris");

		// ------------------------------------------------------------ parchemin de la Jambe Noire : avertissement
		ctx.getInput().pressKey(InputConstants.KEY_2);
		ctx.waitTicks(4);
		rightClick(ctx);
		state(server, "1er clic droit, parchemin de la Jambe Noire");
		check("1er clic : Jambe Noire PAS apprise, Galaxy gardé", is(server, CombatStyle.GALAXY));
		check("1er clic : parchemin pas consommé", count(server, 1) == 1);
		chatShot(ctx, "avertissement_jambe_noire");

		// 5 s plus tard, clic droit maintenu 1,5 s : nouvel avertissement, et l'appui maintenu ne confirme pas
		ctx.waitTicks(CombatStyles.SCROLL_WINDOW + 10);
		ctx.getInput().holdMouseFor(InputConstants.MOUSE_BUTTON_RIGHT, 30);
		ctx.waitTicks(4);
		state(server, "clic droit maintenu 30 ticks");
		check("clic maintenu : toujours pas de Jambe Noire", is(server, CombatStyle.GALAXY));
		check("clic maintenu : parchemin pas consommé", count(server, 1) == 1);

		// relâché puis nouveau clic : confirmé
		ctx.waitTicks(15);
		rightClick(ctx);
		state(server, "clic de confirmation");
		check("confirmé : Jambe Noire apprise, Galaxy oublié", is(server, CombatStyle.BLACK_LEG));
		check("confirmé : parchemin consommé", count(server, 1) == 0);
		check("fruit gardé (Jambe Noire)", fruitKept(server));
		check("client : Jambe Noire oui, Galaxy non", ctx.computeOnClient(mc -> BlackLegClient.learned(mc.player) && !GalaxyClient.learned(mc.player)));
		chatShot(ctx, "jambe_noire_confirmee_galaxy_oublie");

		// parchemin du Galaxy Style relu : avertissement seulement
		give(server, 0, ModItems.GALAXY_STYLE_SCROLL);
		ctx.getInput().pressKey(InputConstants.KEY_1);
		ctx.waitTicks(4);
		rightClick(ctx);
		state(server, "parchemin du Galaxy Style, 1 clic, avec la Jambe Noire");
		check("Galaxy relu une fois : pas de cumul, Jambe Noire gardée", is(server, CombatStyle.BLACK_LEG));
		check("Galaxy relu une fois : parchemin pas consommé", count(server, 0) == 1);
		chatShot(ctx, "avertissement_galaxy");

		// ------------------------------------------------------------ fruit + style : touche R
		server.runOnServer(s -> player(s).getInventory().setItem(0, ItemStack.EMPTY));
		ctx.waitTicks(4);
		ctx.getInput().pressKey(InputConstants.KEY_1);   // main vide
		ctx.waitTicks(10);
		boolean fruitPage = ctx.computeOnClient(mc -> !BlackLegClient.stylePage() && !GalaxyClient.stylePage());
		check("avec un fruit : page du fruit d'abord", fruitPage);
		shot(ctx, "page_du_fruit");
		ctx.getInput().pressKey(InputConstants.KEY_R);
		ctx.waitTicks(10);
		check("R : page de la Jambe Noire", ctx.computeOnClient(mc -> BlackLegClient.stylePage() && !GalaxyClient.stylePage()));
		shot(ctx, "page_jambe_noire_avec_fruit");
		ctx.getInput().pressKey(InputConstants.KEY_R);
		ctx.waitTicks(10);
		check("R encore : retour au fruit (pas de page Galaxy)", ctx.computeOnClient(mc -> !BlackLegClient.stylePage() && !GalaxyClient.stylePage()));

		// ------------------------------------------------------------ commande /style : avertissement puis remplacement
		command(ctx, "style galaxy");
		ctx.waitTicks(10);
		check("/style galaxy une fois : rien ne change", is(server, CombatStyle.BLACK_LEG));
		command(ctx, "style galaxy");
		ctx.waitTicks(10);
		state(server, "/style galaxy relancée");
		check("/style galaxy relancée : Galaxy seul", is(server, CombatStyle.GALAXY));
		command(ctx, "style epeiste");
		ctx.waitTicks(10);
		check("/style epeiste une fois : rien ne change", is(server, CombatStyle.GALAXY));
		command(ctx, "style epeiste");
		ctx.waitTicks(10);
		state(server, "/style epeiste relancée");
		check("/style epeiste relancée : Épéiste seul", is(server, CombatStyle.SWORDSMAN));
		check("épéiste : techniques de sabre permises", server.computeOnServer(s -> SwordGear.isSwordsman(player(s))));
		check("fruit gardé (commande)", fruitKept(server));
		chatShot(ctx, "commande_style");

		// ------------------------------------------------------------ Zeff : avertissement, puis confirmation à la fin
		int zeff = summonZeff(server);
		check("Zeff posé", zeff >= 0);
		if (zeff >= 0) {
			ctx.waitTicks(10);
			talk(ctx, zeff);
			dialogue(ctx, "zeff_proposition", true);
			ctx.waitTicks(10);
			state(server, "épreuve acceptée");
			check("épreuve acceptée", server.computeOnServer(s -> ZeffTrial.progress(player(s))) == 0);
			check("épreuve acceptée : toujours Épéiste seul (pas de cumul)", is(server, CombatStyle.SWORDSMAN));
			// l'épreuve elle-même est vérifiée par ZeffTrialTest : on la marque réussie
			server.runOnServer(s -> player(s).setAttached(ZeffTrial.TRIAL, ZeffTrial.GOAL));
			ctx.waitTicks(10);
			talk(ctx, zeff);
			check("fin d'épreuve : Zeff redemande (pas encore appris)", waitScreen(ctx, DialogueScreen.class, 60) && is(server, CombatStyle.SWORDSMAN));
			dialogue(ctx, "zeff_confirmation", true);
			ctx.waitTicks(10);
			state(server, "Accepter chez Zeff");
			check("Accepter : Jambe Noire seule, plus épéiste", is(server, CombatStyle.BLACK_LEG)
					&& !server.computeOnServer(s -> SwordGear.isSwordsman(player(s))));
			check("épreuve close", server.computeOnServer(s -> ZeffTrial.progress(player(s))) < 0);
			if (waitScreen(ctx, DialogueScreen.class, 40)) {
				dialogue(ctx, "zeff_enseignement", false);
			}
			check("fruit gardé (Zeff)", fruitKept(server));
			ctx.waitTicks(10);
			chatShot(ctx, "zeff_jambe_noire");
			server.runOnServer(s -> {
				Entity e = s.overworld().getEntity(zeff);
				if (e != null) {
					e.discard();
				}
			});
		}

		// ------------------------------------------------------------ « ancien monde » : trois styles en même temps
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.getInventory().clearContent();
			// posé à la main, sans passer par la règle (comme une sauvegarde d'avant)
			p.setAttached(BlackLegStyle.LEARNED, true);
			p.setAttached(GalaxyStyle.LEARNED, true);
			PlayerProfile pr = p.getAttached(ModAttachments.PROFILE);
			p.setAttached(ModAttachments.PROFILE, new PlayerProfile(pr.race(), pr.faction(), CombatStyle.SWORDSMAN));
		});
		ctx.waitTicks(10);
		String before = server.computeOnServer(s -> CombatStyles.held(player(s)).toString());
		log("sauvegarde « ancienne » : styles tenus " + before);
		check("ancien monde simulé : trois styles tenus", before.equals("[BLACK_LEG, GALAXY, SWORDSMAN]"));
	}

	// ================================================================== monde rouvert

	private void reopened(ClientGameTestContext ctx, TestSingleplayerContext sp) {
		TestServerContext server = sp.getServer();
		ctx.waitTicks(40);
		clearScreen(ctx);
		state(server, "monde rouvert");
		String held = server.computeOnServer(s -> CombatStyles.held(player(s)).toString());
		check("rouvert : un seul style, la Jambe Noire (" + held + ")", held.equals("[BLACK_LEG]"));
		check("rouvert : profil « Jambe Noire »", server.computeOnServer(s ->
				player(s).getAttached(ModAttachments.PROFILE).combatStyle() == CombatStyle.BLACK_LEG));
		int scrolls = server.computeOnServer(s -> player(s).getInventory().countItem(ModItems.GALAXY_STYLE_SCROLL));
		check("rouvert : parchemin du Galaxy Style rendu (" + scrolls + ")", scrolls == 1);
		check("rouvert : fruit gardé", fruitKept(server));
		check("rouvert : client à jour (Jambe Noire oui, Galaxy non)", ctx.computeOnClient(mc ->
				BlackLegClient.learned(mc.player) && !GalaxyClient.learned(mc.player)));
		lookUp(server);
		ctx.waitTicks(10);
		chatShot(ctx, "monde_rouvert_un_seul_style");
		ctx.setScreen(() -> new InventoryScreen(net.minecraft.client.Minecraft.getInstance().player));
		ctx.waitTicks(10);
		park(ctx);
		shot(ctx, "inventaire_parchemin_rendu");
		clearScreen(ctx);
	}

	private void reopenedAgain(ClientGameTestContext ctx, TestSingleplayerContext sp) {
		TestServerContext server = sp.getServer();
		ctx.waitTicks(40);
		clearScreen(ctx);
		state(server, "rouvert une 2e fois");
		check("2e réouverture : toujours la Jambe Noire seule",
				server.computeOnServer(s -> CombatStyles.held(player(s)).toString()).equals("[BLACK_LEG]"));
		int scrolls = server.computeOnServer(s -> player(s).getInventory().countItem(ModItems.GALAXY_STYLE_SCROLL));
		check("2e réouverture : pas de second parchemin (" + scrolls + ")", scrolls == 1);
		check("2e réouverture : fruit gardé", fruitKept(server));
	}

	// ================================================================== actions

	private static void give(TestServerContext server, int slot, Item item) {
		server.runOnServer(s -> player(s).getInventory().setItem(slot, new ItemStack(item)));
	}

	private static int count(TestServerContext server, int slot) {
		return server.computeOnServer(s -> player(s).getInventory().getItem(slot).getCount());
	}

	private static void rightClick(ClientGameTestContext ctx) {
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
		ctx.waitTicks(10);
	}

	/** Commande tapée dans le chat, comme un joueur (Entrée). */
	private static void command(ClientGameTestContext ctx, String cmd) {
		ctx.setScreen(() -> new ChatScreen("/" + cmd, false));
		ctx.waitTicks(4);
		ctx.getInput().pressKey(InputConstants.KEY_RETURN);
		ctx.waitTicks(4);
		clearScreen(ctx);
	}

	/** Regard vers le ciel (rien à viser : le clic droit utilise l'objet tenu). */
	private static void lookUp(TestServerContext server) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo(s.overworld(), p.getX(), p.getY(), p.getZ(), Set.of(), 0F, -35F, true);
		});
	}

	private static int summonZeff(TestServerContext server) {
		return server.computeOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo(s.overworld(), p.getX(), p.getY(), p.getZ(), Set.of(), 0F, 10F, true);
			Entity e = StoryNpcs.ZEFF_TYPE.create(s.overworld(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
			if (e == null) {
				return -1;
			}
			e.snapTo(p.getX(), p.getY(), p.getZ() + 2.5, 180F, 0F);
			if (e instanceof net.minecraft.world.entity.Mob m) {
				m.setNoAi(true);
				m.setPersistenceRequired();
			}
			s.overworld().addFreshEntity(e);
			return e.getId();
		});
	}

	private void talk(ClientGameTestContext ctx, int id) {
		clearScreen(ctx);
		ctx.runOnClient(mc -> {
			Entity e = mc.level == null ? null : mc.level.getEntity(id);
			if (e != null && mc.player != null) {
				var from = mc.player.getEyePosition();
				var to = e.getEyePosition().add(0, -0.15, 0);
				double dx = to.x - from.x, dy = to.y - from.y, dz = to.z - from.z;
				float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
				float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
				mc.player.setYRot(yaw);
				mc.player.setXRot(pitch);
				mc.player.yRotO = yaw;
				mc.player.xRotO = pitch;
			}
		});
		ctx.waitTicks(3);
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
		ctx.waitTicks(6);
	}

	/** Lit tout le dialogue (Espace), capture la dernière réplique (avec la carte), Entrée (accepter) ou Espace à la fin. */
	private void dialogue(ClientGameTestContext ctx, String name, boolean accept) {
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
			if (last) {
				park(ctx);
				shot(ctx, name + "_fin");
			}
			ctx.getInput().pressKey(last && accept ? InputConstants.KEY_RETURN : InputConstants.KEY_SPACE);
		}
		ctx.waitTicks(6);
	}

	// ================================================================== aides

	private static boolean is(TestServerContext server, CombatStyle style) {
		return server.computeOnServer(s -> {
			ServerPlayer p = player(s);
			List<CombatStyle> h = CombatStyles.held(p);
			PlayerProfile pr = p.getAttached(ModAttachments.PROFILE);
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
					+ ", Jambe Noire " + BlackLegStyle.learned(p) + ", Galaxy " + GalaxyStyle.learned(p)
					+ ", fruit " + p.getAttached(ModAttachments.FRUIT);
		});
		log(when + " : " + st);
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
		ctx.takeScreenshot(String.format("style_%02d_%s", shots, name));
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
		System.out.println("[STYLE] " + msg);
		MinePiece.LOGGER.info("[STYLE] {}", msg);
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
