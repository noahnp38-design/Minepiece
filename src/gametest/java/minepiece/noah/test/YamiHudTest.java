package minepiece.noah.test;

import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.server.level.ServerPlayer;

/**
 * HUD du Yami Yami no Mi : les quatre logos d'attaques (tools/CutYamiLogos.java) sans cadre, puis C et V en recharge.
 * Captures préfixe yamihud_.
 *   ./gradlew runClientGameTest   (entrypoint minepiece.noah.test.YamiHudTest dans src/gametest/resources/fabric.mod.json)
 */
public class YamiHudTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			sp.getServer().runCommand("time set noon");
			sp.getServer().runOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().get(0);
				p.setAttached(ModAttachments.FRUIT, DevilFruit.YAMI_YAMI_NO_MI);
				p.setAttached(ModAttachments.LEVEL, new minepiece.noah.data.PlayerLevel(30, 0L));
			});
			ctx.waitTicks(20);
			ctx.takeScreenshot("yamihud_1_icones");
			sp.getServer().runOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().get(0);
				FruitAbilities.startCooldown(p, 2, 400);
				FruitAbilities.startCooldown(p, 3, 240);
			});
			ctx.waitTicks(10);
			ctx.takeScreenshot("yamihud_2_recharges");
		}
	}
}
