package minepiece.noah.test;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.FruitCooldowns;
import minepiece.noah.client.ProfileScreen;
import minepiece.noah.data.CombatStyle;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.Faction;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.data.PlayerLevel;
import minepiece.noah.data.PlayerProfile;
import minepiece.noah.data.Race;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Recharges affichées dans l'onglet Fruit de la fiche du joueur = recharges réellement lancées par les techniques.
 * Captures de l'onglet Fruit du Gomu Gomu no Mi (et du Phénix et du Doku, pour leurs notes de recharge), puis vraies
 * techniques du Gomu lancées au clavier : la recharge démarrée sur le serveur est comparée à la valeur de la fiche.
 *   ./gradlew runClientGameTest     (captures : build/run/clientGameTest/screenshots, préfixe recharge_)
 */
public class ProfileCooldownTest implements FabricClientGameTest {
	private static final int FRUIT_TAB = 2;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		ctx.getInput().resizeWindow(1920, 1080);
		ctx.runOnClient(mc -> {
			mc.options.guiScale().set(0);
			mc.resizeGui();
		});
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(40);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.setAttached(ModAttachments.PROFILE, new PlayerProfile(Race.HUMAN, Faction.PIRATE, CombatStyle.SWORDSMAN));
				p.setAttached(ModAttachments.LEVEL, new PlayerLevel(100, 0L));
				p.setAttached(ModAttachments.FRUIT, DevilFruit.GOMU_GOMU_NO_MI);
				p.setAttached(ModAttachments.BOUNTY, 30_000_000L);
				p.setAttached(ModAttachments.BERRIES, 1370L);
			});
			ctx.waitTicks(10);
			ctx.setScreen(() -> null);
			ctx.waitTicks(10);

			// ---- Fiche : onglet Fruit de chaque fruit, du haut en bas
			for (DevilFruit fruit : new DevilFruit[] {DevilFruit.GOMU_GOMU_NO_MI, DevilFruit.TORI_TORI_NO_MI_PHOENIX, DevilFruit.DOKU_DOKU_NO_MI}) {
				server.runOnServer(s -> player(s).setAttached(ModAttachments.FRUIT, fruit));
				ctx.waitTicks(6);
				ctx.setScreen(ProfileScreen::new);
				ctx.waitTicks(6);
				clickTab(ctx, FRUIT_TAB);
				pages(ctx, fruit.name().toLowerCase().replace("_no_mi", ""));
				StringBuilder shown = new StringBuilder();
				for (int slot = 0; slot < 4; slot++) {
					shown.append(fruit.abilityName(slot)).append(" = ").append(FruitCooldowns.ticks(fruit, slot)).append(" ticks ; ");
				}
				log(fruit + " : fiche " + shown);
				ctx.setScreen(() -> null);
				ctx.waitTicks(6);
			}

			// ---- Vraies techniques du Gomu au clavier : recharge lancée par le serveur contre valeur de la fiche
			server.runOnServer(s -> player(s).setAttached(ModAttachments.FRUIT, DevilFruit.GOMU_GOMU_NO_MI));
			ctx.waitTicks(10);
			int[] keys = {InputConstants.KEY_Z, InputConstants.KEY_X, InputConstants.KEY_C};
			for (int slot = 0; slot < 3; slot++) {
				final int sl = slot;
				server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
				ctx.waitTicks(4);
				int waited;
				if (slot == 1) {
					ctx.getInput().holdKey(keys[slot]);   // Gatling : se maintient
					ctx.waitTicks(20);
					ctx.getInput().releaseKey(keys[slot]);
					waited = 20;
				} else {
					ctx.getInput().pressKey(keys[slot]);
					waited = 0;
				}
				// attend que la technique se termine et que sa recharge démarre, puis lit la recharge restante
				int started = -1;
				for (int t = 0; t < 80 && started < 0; t++) {
					ctx.waitTick();
					waited++;
					int left = server.computeOnServer(s -> FruitAbilities.remainingCooldown(player(s), sl));
					if (left > 0) {
						started = left;
					}
				}
				int sheet = FruitCooldowns.ticks(DevilFruit.GOMU_GOMU_NO_MI, slot);
				log(DevilFruit.GOMU_GOMU_NO_MI.abilityName(slot) + " : recharge lancée par le serveur " + started
						+ " ticks (lue au 1er tick après le départ), fiche " + sheet + " ticks -> "
						+ (started > 0 && Math.abs(started - sheet) <= 1 ? "IDENTIQUE" : "DIFFÉRENT"));
				ctx.waitTicks(20);
			}
			ctx.setScreen(() -> null);
		}
	}

	/** Haut de l'onglet, puis la molette jusqu'en bas. */
	private static void pages(ClientGameTestContext ctx, String name) {
		ctx.waitTicks(6);
		park(ctx);
		ctx.takeScreenshot("recharge_" + name + "_1");
		int max = ctx.computeOnClient(mc -> ((ProfileScreen) mc.gui.screen()).maxContentScroll());
		int page = 1;
		while (page < 8 && ctx.computeOnClient(mc -> ((ProfileScreen) mc.gui.screen()).contentScroll()) < max) {
			hover(ctx, ProfileScreen::guiCenterOfContent);
			ctx.getInput().scroll(-6);
			ctx.waitTicks(4);
			park(ctx);
			ctx.waitTicks(2);
			page++;
			ctx.takeScreenshot("recharge_" + name + "_" + page);
		}
	}

	private static void log(String msg) {
		System.out.println("[ProfileCooldownTest] " + msg);
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void clickTab(ClientGameTestContext ctx, int index) {
		hover(ctx, s -> s.guiCenterOfTab(index));
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTicks(2);
	}

	private static void hover(ClientGameTestContext ctx, java.util.function.Function<ProfileScreen, double[]> where) {
		double[] p = ctx.computeOnClient(mc -> {
			double[] g = where.apply((ProfileScreen) mc.gui.screen());
			double k = mc.getWindow().getGuiScale();
			return new double[] {g[0] * k, g[1] * k};
		});
		ctx.getInput().setCursorPos(p[0], p[1]);
	}

	private static void park(ClientGameTestContext ctx) {
		int[] size = ctx.computeOnClient(mc -> new int[] {mc.getWindow().getWidth(), mc.getWindow().getHeight()});
		ctx.getInput().setCursorPos(size[0] * 0.02, size[1] * 0.5);
	}
}
