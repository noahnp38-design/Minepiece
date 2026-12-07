package minepiece.noah.test;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.data.CombatStyle;
import minepiece.noah.data.Faction;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.data.PlayerProfile;
import minepiece.noah.data.Race;
import minepiece.noah.sword.SwordGear;
import minepiece.noah.sword.SwordStyle;
import minepiece.noah.sword.tech.SwordSkills;
import minepiece.noah.sword.tech.SwordTechs;
import minepiece.noah.sword.tech.TechData;
import minepiece.noah.sword.tech.TechDef;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Commandes de maîtrise des sabres, tapées dans le vrai chat du client (monde avec triche, joueur opérateur) :
 *  - /sabres debloquer : les trois styles appris, maîtrise 100 partout, toutes les techniques débloquées et les touches
 *    vides remplies ; avertissement si le joueur n'est pas épéiste ;
 *  - /sabres xp &lt;style|tout&gt; &lt;quantité&gt; : xp ajoutée, montées de niveau ;
 *  - /sabres techniques : niveau et xp affichés.
 * Images du chat dans build/run/clientGameTest ; vérifications dans le log ([CmdTest]).
 */
public class SwordTechCommandsTest implements FabricClientGameTest {
	private static final List<String> FAILS = new ArrayList<>();

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			server.runCommand("gamerule spawn_mobs false");
			ctx.getInput().resizeWindow(1280, 720);
			// commandes réservées aux opérateurs (monde avec triche) : le joueur du test est mis opérateur
			server.runOnServer(s -> s.getPlayerList().op(player(s).nameAndId()));
			ctx.waitTicks(10);
			log("joueur opérateur : " + server.computeOnServer(s -> s.getPlayerList().isOp(player(s).nameAndId())));

			log("avant : " + state(server));
			boolean swordsman = server.computeOnServer(s -> SwordGear.isSwordsman(player(s)));
			log("joueur épéiste au départ : " + swordsman + " (le message rouge doit apparaître si false)");

			// ---- 1. /sabres debloquer, joueur pas encore épéiste : niveaux à 100, styles fermés, avertissement rouge
			clearChat(ctx);
			chat(ctx, "/sabres debloquer");
			ctx.waitTicks(10);
			log("pas épéiste, après /sabres debloquer : " + state(server));
			for (SwordStyle st : SwordStyle.values()) {
				int lv = server.computeOnServer(s -> SwordSkills.level(player(s), st));
				check(lv == TechData.MAX_LEVEL, st + " doit être au niveau " + TechData.MAX_LEVEL + " même sans être épéiste");
			}
			showChat(ctx, "cmd_00_debloquer_pas_epeiste");

			// ---- 1 bis. le joueur devient épéiste, /sabres debloquer à nouveau : tout est ouvert et équipé
			server.runCommand("sabres oublier tout @p");
			server.runCommand("sabres maitrise ittoryu 1 @p");
			server.runCommand("sabres maitrise nitoryu 1 @p");
			server.runCommand("sabres maitrise santoryu 1 @p");
			server.runOnServer(s -> player(s).setAttached(ModAttachments.PROFILE, new PlayerProfile(Race.HUMAN, Faction.PIRATE, CombatStyle.SWORDSMAN)));
			ctx.waitTicks(5);
			log("épéiste, styles oubliés, maîtrise 1 : " + state(server));
			clearChat(ctx);
			chat(ctx, "/sabres debloquer");
			ctx.waitTicks(10);
			log("épéiste, après /sabres debloquer : " + state(server));
			for (SwordStyle st : SwordStyle.values()) {
				boolean knows = server.computeOnServer(s -> SwordGear.knows(player(s), st));
				int lv = server.computeOnServer(s -> SwordSkills.level(player(s), st));
				int unlocked = server.computeOnServer(s -> (int) SwordTechs.of(st).stream().filter(t -> SwordSkills.unlocked(player(s), t)).count());
				int filled = server.computeOnServer(s -> {
					int n = 0;
					for (int k = 0; k < TechData.SLOTS; k++) if (!SwordSkills.get(player(s)).slot(st, k).isEmpty()) n++;
					return n;
				});
				log(st.displayName + " : appris " + knows + ", niveau " + lv + ", techniques débloquées " + unlocked + "/" + SwordTechs.of(st).size()
						+ ", touches remplies " + filled + "/" + TechData.SLOTS);
				check(knows, st + " doit être appris");
				check(lv == TechData.MAX_LEVEL, st + " doit être au niveau " + TechData.MAX_LEVEL);
				check(unlocked == SwordTechs.of(st).size(), st + " : toutes les techniques doivent être débloquées");
				check(filled == TechData.SLOTS, st + " : les touches doivent être remplies");
			}
			showChat(ctx, "cmd_01_debloquer");

			// ---- 2. /sabres xp : maîtrise Nitoryu remise à 1, puis xp ajoutée
			clearChat(ctx);
			chat(ctx, "/sabres maitrise nitoryu 1");
			ctx.waitTicks(5);
			int need = TechData.xpFor(10);
			chat(ctx, "/sabres xp nitoryu " + need);
			ctx.waitTicks(10);
			int lvN = server.computeOnServer(s -> SwordSkills.level(player(s), SwordStyle.NITORYU));
			int xpN = server.computeOnServer(s -> SwordSkills.get(player(s)).xp(SwordStyle.NITORYU));
			log("Nitoryu remis au niveau 1, puis /sabres xp nitoryu " + need + " (xp du niveau 10) -> niveau " + lvN + ", xp " + xpN);
			check(lvN == 10, "Nitoryu : +" + need + " xp depuis le niveau 1 doit donner le niveau 10");
			showChat(ctx, "cmd_02_xp_nitoryu");

			// ---- 3. /sabres xp tout : les trois styles
			server.runCommand("sabres maitrise ittoryu 1 @p");
			server.runCommand("sabres maitrise nitoryu 1 @p");
			server.runCommand("sabres maitrise santoryu 1 @p");
			clearChat(ctx);
			chat(ctx, "/sabres xp tout 500");
			ctx.waitTicks(10);
			String mid = state(server);
			log("niveaux remis à 1, puis /sabres xp tout 500 -> " + mid);
			chat(ctx, "/sabres xp tout 100000");
			ctx.waitTicks(10);
			String max = state(server);
			log("puis /sabres xp tout 100000 -> " + max);
			for (SwordStyle st : SwordStyle.values()) {
				int lv = server.computeOnServer(s -> SwordSkills.level(player(s), st));
				check(lv > 1, st + " : /sabres xp tout doit faire monter le niveau");
			}
			showChat(ctx, "cmd_03_xp_tout");

			// ---- 4. /sabres techniques : niveaux et xp
			server.runCommand("sabres maitrise santoryu 42 @p");
			clearChat(ctx);
			chat(ctx, "/sabres techniques");
			ctx.waitTicks(10);
			showChat(ctx, "cmd_04_techniques");

			// ---- 5. complétion de /sabres xp
			ctx.setScreen(() -> new ChatScreen("", false));
			ctx.waitTicks(3);
			ctx.getInput().typeChars("/sabres xp ");
			ctx.waitTicks(8);
			ctx.takeScreenshot("cmd_05_completion_xp");
			ctx.setScreen(() -> null);
			ctx.waitTicks(3);
		}
		log("RÉSULTAT : " + (FAILS.isEmpty() ? "tout est bon" : FAILS.size() + " échec(s) " + FAILS));
		if (!FAILS.isEmpty()) throw new AssertionError("/sabres debloquer, /sabres xp : " + FAILS);
	}

	private static String state(TestServerContext server) {
		return server.computeOnServer(s -> {
			ServerPlayer p = player(s);
			StringBuilder b = new StringBuilder();
			for (SwordStyle st : SwordStyle.values()) {
				b.append(st.displayName).append(SwordGear.knows(p, st) ? "" : " (non appris)").append(" niv ").append(SwordSkills.level(p, st))
						.append(" xp ").append(SwordSkills.get(p).xp(st)).append(" ; ");
			}
			int all = 0;
			for (SwordStyle st : SwordStyle.values()) for (TechDef t : SwordTechs.of(st)) if (SwordSkills.unlocked(p, t)) all++;
			return b.append("techniques débloquées ").append(all).toString();
		});
	}

	/** Commande tapée dans le vrai chat du client, puis Entrée. */
	private static void chat(ClientGameTestContext ctx, String text) {
		ctx.setScreen(() -> new ChatScreen("", false));
		ctx.waitTicks(2);
		ctx.getInput().typeChars(text);
		ctx.waitTicks(2);
		ctx.getInput().pressKey(InputConstants.KEY_RETURN);
		ctx.waitTicks(3);
		ctx.setScreen(() -> null);
	}

	private static void clearChat(ClientGameTestContext ctx) {
		ctx.runOnClient(mc -> mc.gui.hud.getChat().clearMessages(false));
	}

	/** Chat ouvert (historique entier visible), capture, fermeture. */
	private static void showChat(ClientGameTestContext ctx, String name) {
		ctx.setScreen(() -> new ChatScreen("", false));
		ctx.waitTicks(5);
		ctx.takeScreenshot(name);
		ctx.setScreen(() -> null);
		ctx.waitTicks(3);
	}

	private static void check(boolean ok, String what) {
		if (!ok) {
			FAILS.add(what);
			log("ÉCHEC : " + what);
		}
	}

	private static void log(String s) {
		System.out.println("[CmdTest] " + s);
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
