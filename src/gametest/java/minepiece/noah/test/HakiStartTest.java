package minepiece.noah.test;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.haki.HakiData;
import minepiece.noah.network.SelectionPayload;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Haki au départ : en survie, un nouveau joueur n'a NI l'Armement NI l'Observation (touches J / K / Maj+K sans effet,
 * pas d'icône au HUD) ; la création du personnage les reverrouille ; /haki set les éveille ; le créatif garde tout.
 *   ./gradlew runClientGameTest     (captures : build/run/clientGameTest/screenshots, préfixe hakistart_)
 * Le résultat de chaque vérification est écrit dans la console ([HakiStartTest]) ; un échec fait échouer le test.
 */
public class HakiStartTest implements FabricClientGameTest {
	private static final int ACTIVE = HakiData.F_ARM | HakiData.F_OBS | HakiData.F_FUTURE | HakiData.F_INFUSE | HakiData.F_KING_HOLD;
	private final List<String> failures = new ArrayList<>();

	@Override
	public void runTest(ClientGameTestContext ctx) {
		ctx.getInput().resizeWindow(1600, 900);
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			// le menu de création s'ouvre (pas encore de profil) : on le ferme pour tester d'abord le joueur tout neuf
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			ctx.setScreen(() -> null);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule doDaylightCycle false");
			server.runCommand("gamemode survival @a");
			ctx.waitTicks(10);

			// ---------------- 1. nouveau joueur en survie
			expect(server, "nouveau joueur (survie)", 0, 0, 0);
			ctx.getInput().pressKey(InputConstants.KEY_J);
			ctx.waitTicks(4);
			ctx.takeScreenshot("hakistart_01_survie_touche_J");
			ctx.getInput().pressKey(InputConstants.KEY_K);
			ctx.waitTicks(4);
			ctx.getInput().holdKey(InputConstants.KEY_LSHIFT);
			ctx.waitTicks(2);
			ctx.getInput().pressKey(InputConstants.KEY_K);
			ctx.waitTicks(4);
			ctx.getInput().releaseKey(InputConstants.KEY_LSHIFT);
			ctx.waitTicks(10);
			expect(server, "survie après J, K et Maj+K", 0, 0, 0);
			check("HUD sans icône de Haki (maîtrises synchronisées à 0)",
					ctx.computeOnClient(mc -> HakiData.storedMastery(mc.player, HakiData.ARM) == 0
							&& HakiData.storedMastery(mc.player, HakiData.OBS) == 0));
			ctx.takeScreenshot("hakistart_02_survie_hud_vide");

			// ---------------- 2. création du personnage (même paquet que le menu) : Armement / Observation reverrouillés
			server.runCommand("haki set @p armement 2");
			server.runCommand("haki set @p observation 1");
			ctx.waitTicks(5);
			ctx.runOnClient(mc -> ClientPlayNetworking.send(new SelectionPayload(0, 0)));
			ctx.waitTicks(10);
			check("profil créé", server.computeOnServer(s -> player(s).hasAttached(ModAttachments.PROFILE)));
			expect(server, "après la création du personnage", 0, 0, 0);
			ctx.setScreen(() -> null);

			// ---------------- 3. éveil par commande : J / K activent
			server.runCommand("haki set @p armement 1");
			server.runCommand("haki set @p observation 1");
			ctx.waitTicks(5);
			ctx.getInput().pressKey(InputConstants.KEY_J);
			ctx.waitTicks(40);
			ctx.getInput().pressKey(InputConstants.KEY_K);
			ctx.waitTicks(10);
			expect(server, "éveillés par /haki set puis J et K", 1, 1, HakiData.F_ARM | HakiData.F_OBS);
			ctx.takeScreenshot("hakistart_03_eveille_actif");

			// ---------------- 4. retiré pendant qu'il est actif : coupé au tick suivant
			server.runCommand("haki set @p armement 0");
			server.runCommand("haki set @p observation 0");
			ctx.waitTicks(5);
			expect(server, "remis à 0 pendant l'activation", 0, 0, 0);
			ctx.takeScreenshot("hakistart_04_reverrouille");

			// ---------------- 5. créatif : tout reste disponible (réglage creativeAllMastery)
			server.runCommand("gamemode creative @a");
			ctx.waitTicks(20);
			ctx.getInput().pressKey(InputConstants.KEY_J);
			ctx.waitTicks(40);
			ctx.getInput().pressKey(InputConstants.KEY_K);
			ctx.waitTicks(10);
			check("créatif : Armement et Observation actifs",
					server.computeOnServer(s -> (HakiData.flags(player(s)) & (HakiData.F_ARM | HakiData.F_OBS)) == (HakiData.F_ARM | HakiData.F_OBS)));
			ctx.takeScreenshot("hakistart_05_creatif");

			// ---------------- 6. retour en survie avec le Haki actif : coupé
			server.runCommand("gamemode survival @a");
			ctx.waitTicks(10);
			expect(server, "retour en survie (Haki actif en créatif)", 0, 0, 0);
			ctx.takeScreenshot("hakistart_06_retour_survie");
		}
		if (!failures.isEmpty()) {
			throw new AssertionError("[HakiStartTest] échecs : " + failures);
		}
		log("TOUT EST OK");
	}

	/** Maîtrises enregistrées et Hakis actifs attendus côté serveur. */
	private void expect(TestServerContext server, String step, int arm, int obs, int active) {
		String got = server.computeOnServer(s -> {
			ServerPlayer p = player(s);
			return HakiData.storedMastery(p, HakiData.ARM) + "/" + HakiData.storedMastery(p, HakiData.OBS) + "/" + (HakiData.flags(p) & ACTIVE)
					+ " (utilisées : " + HakiData.mastery(p, HakiData.ARM) + "/" + HakiData.mastery(p, HakiData.OBS) + ")";
		});
		check(step + " -> armement/observation/actifs = " + got, got.startsWith(arm + "/" + obs + "/" + active + " "));
	}

	private void check(String what, boolean ok) {
		log((ok ? "OK     " : "ÉCHEC  ") + what);
		if (!ok) {
			failures.add(what);
		}
	}

	private static void log(String msg) {
		System.out.println("[HakiStartTest] " + msg);
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
