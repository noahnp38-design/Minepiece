package minepiece.noah.test;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.CameraType;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;

/**
 * Mera Mera no Mi et Magu Magu no Mi : insensibles au feu et à la lave SANS l'effet Résistance au feu de Minecraft.
 * Le joueur reste plongé dans la lave puis dans le feu : aucune perte de vie, aucun effet (ni sur le serveur, ni chez le
 * client, ni dans l'inventaire). Témoin : sans fruit, la même lave fait perdre de la vie.
 *   captures : build/run/clientGameTest/screenshots, préfixe feu_.   résultats : lignes [FEU] du journal.
 */
public class MeraMaguFireTest implements FabricClientGameTest {
	private static int failures;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.getInput().resizeWindow(1600, 900);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamemode survival @a");
			server.runCommand("clear @a");
			server.runCommand("give @a minepiece:mera_mera_no_mi");
			server.runCommand("effect give @a hunger 2 255 true");
			ctx.waitTicks(10);
			ctx.runOnClient(c -> c.player.getInventory().setSelectedSlot(0));
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.getInput().holdMouse(InputConstants.MOUSE_BUTTON_RIGHT);
			ctx.waitTicks(75);
			ctx.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_RIGHT);
			server.runCommand("effect clear @a");
			server.runCommand("effect give @a saturation 100 20 true");
			check("Mera mangé", server.computeOnServer(s -> player(s).getAttached(ModAttachments.FRUIT) == DevilFruit.MERA_MERA_NO_MI));
			// loin du village de départ : sa zone sûre (SafeZone, rayon 80) annule tous les dégâts, le test n'y voudrait rien dire
			server.runCommand("forceload add 2990 2990 3010 3010");
			server.runCommand("fill 2994 119 2994 3006 119 3006 minecraft:stone");
			server.runCommand("tp @a 3000.5 120 3000.5 0 10");
			ctx.waitTicks(200);   // le chat s'efface, les tronçons se chargent
			check("hors de la zone sûre", !server.computeOnServer(s -> minepiece.noah.world.village.SafeZone.isProtected(s.overworld(),
					player(s).getX(), player(s).getZ())));

			// ---- Mera : bain de lave
			lavaBath(server);
			ctx.runOnClient(c -> c.player.setXRot(10));
			ctx.waitTicks(100);
			expectUnhurt(ctx, server, "Mera dans la lave (5 s)");
			ctx.takeScreenshot(TestScreenshotOptions.of("feu_mera_dans_la_lave"));
			ctx.getInput().pressKey(InputConstants.KEY_E);
			ctx.waitTicks(10);
			ctx.takeScreenshot(TestScreenshotOptions.of("feu_mera_inventaire_sans_effet"));
			ctx.setScreen(() -> null);

			// ---- Mera : feu au sol
			fireFloor(server);
			ctx.waitTicks(80);
			expectUnhurt(ctx, server, "Mera dans le feu (4 s)");
			ctx.takeScreenshot(TestScreenshotOptions.of("feu_mera_dans_le_feu"));

			// ---- Magu : même chose
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.setAttached(ModAttachments.FRUIT, DevilFruit.MAGU_MAGU_NO_MI);
				p.setHealth(p.getMaxHealth());
			});
			ctx.waitTicks(40);
			lavaBath(server);
			ctx.waitTicks(100);
			expectUnhurt(ctx, server, "Magu dans la lave (5 s)");
			ctx.takeScreenshot(TestScreenshotOptions.of("feu_magu_dans_la_lave"));
			ctx.getInput().pressKey(InputConstants.KEY_E);
			ctx.waitTicks(10);
			ctx.takeScreenshot(TestScreenshotOptions.of("feu_magu_inventaire_sans_effet"));
			ctx.setScreen(() -> null);
			fireFloor(server);
			ctx.waitTicks(80);
			expectUnhurt(ctx, server, "Magu dans le feu (4 s)");

			// ---- témoin : sans fruit, la lave brûle
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.removeAttached(ModAttachments.FRUIT);
				p.setHealth(p.getMaxHealth());
			});
			ctx.waitTicks(20);
			lavaBath(server);
			ctx.waitTicks(25);
			float hp = server.computeOnServer(s -> player(s).getHealth());
			String why = server.computeOnServer(s -> {
				ServerPlayer p = player(s);
				return "lave=" + p.isInLava() + " feu=" + p.isOnFire() + " immunise=" + p.fireImmune() + " creatif=" + p.isCreative() + " spectateur=" + p.isSpectator()
						+ " invulnerable=" + p.getAbilities().invulnerable + " difficulte=" + s.overworld().getDifficulty()
						+ " fruit=" + p.getAttached(ModAttachments.FRUIT) + " effets=" + p.getActiveEffects()
						+ " degatsFeu=" + s.overworld().getGameRules().get(net.minecraft.world.level.gamerules.GameRules.FIRE_DAMAGE);
			});
			System.out.println("[FEU] témoin : " + why);
			check("témoin sans fruit : la lave fait perdre de la vie (" + hp + " PV)", hp < 19.5F);
			ctx.takeScreenshot(TestScreenshotOptions.of("feu_temoin_sans_fruit"));
			server.runCommand("execute at @a run fill ~-3 ~ ~-3 ~3 ~2 ~3 minecraft:air");
			server.runCommand("effect give @a instant_health 1 5 true");
			ctx.waitTicks(20);
			System.out.println("[FEU] " + (failures == 0 ? "TOUT EST OK" : failures + " ÉCHEC(S)"));
		}
	}

	/** Bassin de lave autour du joueur, sur un fond de pierre : il est plongé dedans jusqu'au-dessus de la tête. */
	private static void lavaBath(TestServerContext server) {
		server.runCommand("execute at @a run fill ~-4 ~-2 ~-4 ~4 ~-2 ~4 minecraft:stone");
		server.runCommand("execute at @a run fill ~-3 ~-1 ~-3 ~3 ~2 ~3 minecraft:lava");
	}

	/** Lave retirée, sol de pierre, feu tout autour et sous les pieds. */
	private static void fireFloor(TestServerContext server) {
		server.runCommand("execute at @a run fill ~-3 ~-1 ~-3 ~3 ~2 ~3 minecraft:air");
		server.runCommand("execute at @a run fill ~-3 ~-1 ~-3 ~3 ~-1 ~3 minecraft:netherrack");
		server.runCommand("execute at @a run fill ~-3 ~ ~-3 ~3 ~ ~3 minecraft:fire");
	}

	private static void expectUnhurt(ClientGameTestContext ctx, TestServerContext server, String what) {
		float hp = server.computeOnServer(s -> player(s).getHealth());
		boolean effect = server.computeOnServer(s -> player(s).hasEffect(MobEffects.FIRE_RESISTANCE));
		boolean clientEffect = ctx.computeOnClient(c -> c.player.hasEffect(MobEffects.FIRE_RESISTANCE));
		check(what + " : aucune perte de vie (" + hp + " PV)", hp >= 19.99F);
		check(what + " : pas d'effet Résistance au feu (serveur " + effect + ", client " + clientEffect + ")", !effect && !clientEffect);
	}

	private static void check(String what, boolean ok) {
		if (!ok) {
			failures++;
		}
		System.out.println("[FEU] " + what + " : " + (ok ? "OK" : "ÉCHEC"));
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
