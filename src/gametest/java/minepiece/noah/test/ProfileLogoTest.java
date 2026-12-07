package minepiece.noah.test;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.doku.DokuAbilities;
import minepiece.noah.ability.gomu.GomuAbilities;
import minepiece.noah.client.FruitHud;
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
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Onglet Fruit de la fiche du joueur : chaque technique montre le logo de la barre d'attaques (FruitHud.abilityIcon), avec sa
 * touche en petit dans le coin. Captures de plusieurs fruits (Mera, Magu, Neko, Soru avec ses deux kits, Doku normal puis en
 * Venom Demon, Gomu en forme de base puis en Gear Second lancé au clavier), et de la barre d'attaques pour comparer.
 *   ./gradlew runClientGameTest     (captures : build/run/clientGameTest/screenshots, préfixe logo_)
 */
public class ProfileLogoTest implements FabricClientGameTest {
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
			server.runCommand("gamemode survival @a");
			server.runCommand("effect give @a saturation 1000 20 true");
			server.runCommand("effect give @a resistance 1000 5 true");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.setAttached(ModAttachments.PROFILE, new PlayerProfile(Race.HUMAN, Faction.PIRATE, CombatStyle.SWORDSMAN));
				p.setAttached(ModAttachments.LEVEL, new PlayerLevel(100, 0L));
				p.setAttached(ModAttachments.BOUNTY, 30_000_000L);
				p.setAttached(ModAttachments.BERRIES, 1370L);
			});
			ctx.setScreen(() -> null);
			ctx.waitTicks(10);

			// ---- Plusieurs fruits : onglet Fruit, du haut en bas
			for (DevilFruit fruit : new DevilFruit[] {DevilFruit.MERA_MERA_NO_MI, DevilFruit.MAGU_MAGU_NO_MI, DevilFruit.NEKO_NEKO_NO_MI,
					DevilFruit.SORU_SORU_NO_MI, DevilFruit.DOKU_DOKU_NO_MI}) {
				eat(ctx, server, fruit);
				sheet(ctx, name(fruit));
			}

			// ---- Doku en Venom Demon (V) : W / X / C passent en rouge dans la barre, et donc sur la fiche
			ctx.getInput().pressKey(InputConstants.KEY_V);
			ctx.waitTicks(30);
			boolean demon = server.computeOnServer(s -> DokuAbilities.isDemon(player(s)));
			log("Doku : Venom Demon actif sur le serveur = " + demon + ", logo de W lu par la fiche = " + icon(ctx, DevilFruit.DOKU_DOKU_NO_MI, 0, -1));
			park(ctx);
			ctx.takeScreenshot("logo_doku_demon_barre");
			sheet(ctx, "doku_demon");

			// ---- Gomu : forme de base, puis Gear Second lancé avec B
			eat(ctx, server, DevilFruit.GOMU_GOMU_NO_MI);
			park(ctx);
			ctx.takeScreenshot("logo_gomu_base_barre");
			sheet(ctx, "gomu_base");
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(80);
			int gear = server.computeOnServer(s -> GomuAbilities.gear(player(s)));
			log("Gomu : Gear sur le serveur = " + gear + " (1 = Gear Second) ; logos de la fiche : base = "
					+ icon(ctx, DevilFruit.GOMU_GOMU_NO_MI, 0, GomuAbilities.BASE) + ", Gear Second = "
					+ icon(ctx, DevilFruit.GOMU_GOMU_NO_MI, 0, GomuAbilities.SECOND) + ", barre en ce moment = "
					+ icon(ctx, DevilFruit.GOMU_GOMU_NO_MI, 0, -1));
			park(ctx);
			ctx.takeScreenshot("logo_gomu_gear2_barre");
			sheet(ctx, "gomu_gear2");
			ctx.setScreen(() -> null);
		}
	}

	private static void eat(ClientGameTestContext ctx, TestServerContext server, DevilFruit fruit) {
		ctx.setScreen(() -> null);
		server.runOnServer(s -> player(s).setAttached(ModAttachments.FRUIT, fruit));
		ctx.waitTicks(10);
		StringBuilder icons = new StringBuilder();
		for (int slot = 0; slot < fruit.abilityCount(); slot++) {
			Identifier id = icon(ctx, fruit, slot, -1);
			boolean found = id != null && ctx.computeOnClient(mc -> mc.getResourceManager().getResource(id).isPresent());
			icons.append(id == null ? "aucun" : id.getPath().replace("textures/gui/fruit/", "")).append(found ? "" : " (ABSENT)").append(" ; ");
		}
		log(fruit + " : logos " + icons);
	}

	private static Identifier icon(ClientGameTestContext ctx, DevilFruit fruit, int slot, int gear) {
		return ctx.computeOnClient(mc -> FruitHud.abilityIcon(fruit, slot, gear));
	}

	/** Ouvre la fiche, onglet Fruit, et la capture du haut en bas (molette). */
	private static void sheet(ClientGameTestContext ctx, String name) {
		ctx.setScreen(ProfileScreen::new);
		ctx.waitTicks(6);
		hover(ctx, s -> s.guiCenterOfTab(FRUIT_TAB));
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTicks(6);
		park(ctx);
		ctx.takeScreenshot("logo_" + name + "_1");
		int max = ctx.computeOnClient(mc -> ((ProfileScreen) mc.gui.screen()).maxContentScroll());
		int page = 1;
		while (page < 9 && ctx.computeOnClient(mc -> ((ProfileScreen) mc.gui.screen()).contentScroll()) < max) {
			hover(ctx, ProfileScreen::guiCenterOfContent);
			ctx.getInput().scroll(-6);
			ctx.waitTicks(4);
			park(ctx);
			ctx.waitTicks(2);
			page++;
			ctx.takeScreenshot("logo_" + name + "_" + page);
		}
		ctx.setScreen(() -> null);
		ctx.waitTicks(6);
	}

	private static String name(DevilFruit fruit) {
		return fruit.name().toLowerCase().replace("_no_mi", "");
	}

	private static void log(String msg) {
		System.out.println("[ProfileLogoTest] " + msg);
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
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
		int[] size = ctx.computeOnClient((Minecraft mc) -> new int[] {mc.getWindow().getWidth(), mc.getWindow().getHeight()});
		ctx.getInput().setCursorPos(size[0] * 0.02, size[1] * 0.5);
	}
}
