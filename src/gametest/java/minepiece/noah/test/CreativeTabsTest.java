package minepiece.noah.test;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import minepiece.noah.dial.DialType;
import minepiece.noah.item.ModCreativeTabs;
import minepiece.noah.item.ModItems;
import net.fabricmc.fabric.api.client.creativetab.v1.FabricCreativeModeInventoryScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;

/**
 * Onglets créatifs : MinePiece (allégé), SwordBench, « Sabres et lames » (icône Yoru) et « Dials ».
 * Vérifie l'ordre (les deux nouveaux juste après SwordBench), le contenu de chaque onglet, et fait les captures
 * (préfixe tabs_ dans build/run/clientGameTest/screenshots).
 */
public class CreativeTabsTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext ctx) {
		ctx.runOnClient(mc -> {
			mc.options.languageCode = "fr_fr";
			mc.getLanguageManager().setSelected("fr_fr");
			mc.reloadResourcePacks();
		});
		ctx.waitTicks(40);
		ctx.getInput().resizeWindow(1600, 900);
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			sp.getServer().runCommand("time set noon");
			sp.getServer().runCommand("gamemode creative @a");
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			ctx.getInput().pressKey(o -> o.keyInventory);
			ctx.waitTicks(10);

			// ordre et contenu
			ctx.runOnClient(mc -> {
				FabricCreativeModeInventoryScreen f = (FabricCreativeModeInventoryScreen) mc.gui.screen();
				List<CreativeModeTab> tabs = f.getTabsOnPage(f.getPage(ModCreativeTabs.SWORDBENCH));
				System.out.println("[CreativeTabsTest] onglets : " + tabs.stream().map(t -> t.getDisplayName().getString()).toList());
				int i = tabs.indexOf(ModCreativeTabs.SWORDBENCH);
				if (i < 0 || i + 2 >= tabs.size() || tabs.get(i + 1) != ModCreativeTabs.SWORDS || tabs.get(i + 2) != ModCreativeTabs.DIALS) {
					throw new AssertionError("ordre des onglets inattendu : " + tabs);
				}
				if (!(ModCreativeTabs.SWORDS.getIconItem().is(ModItems.YORU))) throw new AssertionError("icône Sabres != Yoru");
				check(ModCreativeTabs.SWORDS.getDisplayItems().stream().anyMatch(s -> s.is(ModItems.YORU)), "Yoru absent de Sabres");
				check(ModCreativeTabs.SWORDS.getDisplayItems().stream().anyMatch(s -> s.is(ModItems.WADO_ICHIMONJI)), "Wado absent de Sabres");
				check(ModCreativeTabs.SWORDS.getDisplayItems().stream().noneMatch(s -> s.is(ModItems.SABRE_FORGE)), "sabre forgé dans Sabres");
				check(ModCreativeTabs.DIALS.getDisplayItems().size() == DialType.values().length, "Dials : " + ModCreativeTabs.DIALS.getDisplayItems().size());
				for (ItemStack s : ModCreativeTabs.MINEPIECE.getDisplayItems()) {
					check(!s.is(ModItems.YORU) && !s.is(ModItems.MARINE_SABER) && !(s.getItem() instanceof minepiece.noah.dial.DialItem),
							"reste dans MinePiece : " + s);
				}
				check(ModCreativeTabs.MINEPIECE.getDisplayItems().stream().anyMatch(s -> s.is(ModItems.PISTOLET_SILEX_MARINE)), "pistolet absent de MinePiece");
				System.out.println("[CreativeTabsTest] MinePiece=" + ModCreativeTabs.MINEPIECE.getDisplayItems().size()
						+ " Sabres=" + ModCreativeTabs.SWORDS.getDisplayItems().size() + " Dials=" + ModCreativeTabs.DIALS.getDisplayItems().size());
			});

			shoot(ctx, ModCreativeTabs.SWORDS, "tabs_sabres", 2, 0);
			shoot(ctx, ModCreativeTabs.DIALS, "tabs_dials", 3, 0);
			shoot(ctx, ModCreativeTabs.MINEPIECE, "tabs_minepiece", 0, 0);
			ctx.getInput().scroll(-10);
			ctx.waitTicks(5);
			ctx.takeScreenshot("tabs_minepiece_bas");
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
		}
	}

	private static void check(boolean ok, String msg) {
		if (!ok) throw new AssertionError(msg);
	}

	/** Ouvre l'onglet, capture avec le curseur sur une case, puis avec le curseur sur l'onglet (son nom). */
	private static void shoot(ClientGameTestContext ctx, CreativeModeTab tab, String name, int col, int row) {
		ctx.runOnClient(mc -> {
			FabricCreativeModeInventoryScreen f = (FabricCreativeModeInventoryScreen) (CreativeModeInventoryScreen) mc.gui.screen();
			f.switchToPage(f.getPage(tab));
			f.setSelectedTab(tab);
		});
		ctx.waitTicks(10);
		hover(ctx, tab, col, row, false);
		ctx.waitTicks(5);
		ctx.takeScreenshot(name);
		hover(ctx, tab, col, row, true);
		ctx.waitTicks(5);
		ctx.takeScreenshot(name + "_nom");
	}

	private static void hover(ClientGameTestContext ctx, CreativeModeTab tab, int col, int row, boolean onTab) {
		AtomicReference<double[]> pos = new AtomicReference<>();
		ctx.runOnClient(mc -> {
			double scale = mc.getWindow().getGuiScale();
			int left = (mc.getWindow().getGuiScaledWidth() - 195) / 2, top = (mc.getWindow().getGuiScaledHeight() - 136) / 2;
			if (onTab) {
				boolean topRow = tab.row() == CreativeModeTab.Row.TOP;
				pos.set(new double[] {(left + tab.column() * 27 + 13) * scale, (topRow ? top - 14 : top + 136 + 14) * scale});
			} else {
				pos.set(new double[] {(left + 9 + col * 18 + 8) * scale, (top + 18 + row * 18 + 8) * scale});
			}
		});
		ctx.getInput().setCursorPos(pos.get()[0], pos.get()[1]);
	}
}
