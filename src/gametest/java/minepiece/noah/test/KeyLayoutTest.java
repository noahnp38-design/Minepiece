package minepiece.noah.test;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Disposition des touches commune à tous les fruits (vraies touches) : W X C V = techniques 1 à 4, B = transformation
 * des Zoan, R = page 2 (fruits à plus de 4 techniques) ou changement de kit (Soru), N ne fait plus rien.
 *   captures : build/run/clientGameTest/screenshots, préfixe kl_ ; journal : lignes [KeyLayout]
 */
public class KeyLayoutTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.getInput().resizeWindow(1600, 900);
			server.runCommand("time set noon");
			server.runCommand("gamemode creative @a");
			// niveau max : les techniques du Bara se débloquent par niveau
			server.runOnServer(s -> player(s).setAttached(ModAttachments.LEVEL, new minepiece.noah.data.PlayerLevel(100, 0L)));

			for (DevilFruit f : new DevilFruit[] {DevilFruit.ISHI_ISHI_NO_MI, DevilFruit.ZUSHI_ZUSHI_NO_MI}) {
				fruit(ctx, server, f);
				ctx.getInput().pressKey(InputConstants.KEY_N);
				ctx.waitTicks(10);
				log(server, f + " apres N (doit rester 0)", 3);
				ctx.getInput().pressKey(InputConstants.KEY_V);
				ctx.waitTicks(10);
				log(server, f + " apres V", 3);
				ctx.takeScreenshot("kl_" + f.name().toLowerCase().substring(0, 4) + "_v");
			}

			// Bara : 4 techniques sur une seule page (W X C V) ; R ne change pas de page
			fruit(ctx, server, DevilFruit.BARA_BARA_NO_MI);
			server.runOnServer(s -> System.out.println("[KeyLayout] BARA techniques = " + DevilFruit.BARA_BARA_NO_MI.abilityCount()
					+ ", pages = " + DevilFruit.BARA_BARA_NO_MI.pages()));
			ctx.takeScreenshot("kl_bara_4");
			ctx.getInput().pressKey(InputConstants.KEY_V);
			ctx.waitTicks(10);
			log(server, "BARA apres V (technique 4)", 3);
			ctx.waitTicks(130);   // la Tornade doit être finie (une technique à la fois)
			ctx.getInput().pressKey(InputConstants.KEY_R);
			ctx.waitTicks(10);
			ctx.takeScreenshot("kl_bara_apres_r");
			ctx.getInput().pressKey(InputConstants.KEY_Z);
			ctx.waitTicks(10);
			log(server, "BARA apres R puis W (une seule page : technique 1)", 0);
			ctx.waitTicks(30);
			ctx.getInput().pressKey(InputConstants.KEY_X);
			ctx.waitTicks(10);
			log(server, "BARA apres X (technique 2)", 1);
			ctx.waitTicks(80);

			fruit(ctx, server, DevilFruit.SORU_SORU_NO_MI);
			ctx.takeScreenshot("kl_soru_prometheus");
			ctx.getInput().pressKey(InputConstants.KEY_R);
			ctx.waitTicks(10);
			server.runOnServer(s -> System.out.println("[KeyLayout] SORU kit apres R = " + minepiece.noah.ability.soru.SoruAbilities.kit(player(s))));
			ctx.takeScreenshot("kl_soru_zeus");

			fruit(ctx, server, DevilFruit.USHI_USHI_NO_MI);
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(60);
			server.runOnServer(s -> System.out.println("[KeyLayout] USHI forme apres B = " + minepiece.noah.ability.giraffe.GiraffeAbilities.state(player(s)).form()));
			ctx.takeScreenshot("kl_ushi_b");
			ctx.getInput().pressKey(InputConstants.KEY_N);
			ctx.waitTicks(20);
			server.runOnServer(s -> System.out.println("[KeyLayout] USHI forme apres N (inchangee) = " + minepiece.noah.ability.giraffe.GiraffeAbilities.state(player(s)).form()));
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(60);
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(60);
			server.runOnServer(s -> System.out.println("[KeyLayout] USHI forme apres B B (retour humain) = " + minepiece.noah.ability.giraffe.GiraffeAbilities.state(player(s)).form()));
		}
	}

	private static void fruit(ClientGameTestContext ctx, TestServerContext server, DevilFruit f) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.setAttached(ModAttachments.FRUIT, f);
			FruitAbilities.resetCooldowns(p);
		});
		ctx.waitTicks(20);
	}

	private static void log(TestServerContext server, String what, int slot) {
		server.runOnServer(s -> {
			long left = 0;
			try {
				var field = FruitAbilities.class.getDeclaredField("COOLDOWNS");
				field.setAccessible(true);
				long[] ready = ((java.util.Map<java.util.UUID, long[]>) field.get(null)).get(player(s).getUUID());
				left = ready == null ? 0 : Math.max(0, ready[slot] - player(s).level().getGameTime());
			} catch (ReflectiveOperationException e) {
				left = -1;
			}
			System.out.println("[KeyLayout] " + what + " : recharge technique " + (slot + 1) + " = " + left + " ticks");
		});
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
