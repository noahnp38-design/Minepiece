package minepiece.noah.test;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import minepiece.noah.forge.ForgeMenu;
import minepiece.noah.forge.ForgePartItem;
import minepiece.noah.forge.ForgeSword;
import minepiece.noah.forge.SwordForge;
import minepiece.noah.block.ModBlocks;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.haki.HakiData;
import minepiece.noah.item.ModCreativeTabs;
import minepiece.noah.item.ModItems;
import net.fabricmc.fabric.api.client.creativetab.v1.FabricCreativeModeInventoryScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;

/**
 * Onglet créatif SwordBench et pièces de forge supplémentaires (20 styles de tools/MakeForgeCustom.java), en vrai dans le jeu :
 *  - l'onglet SwordBench (icône : la forge à sabre) ouvert dans l'inventaire créatif, ses deux pages, infobulle d'une pièce ;
 *  - un assemblage de pièces de styles différents dans la forge (stats vérifiées côté serveur) ;
 *  - un mur de cadres avec les 20 sabres complets (chaque style avec ses trois pièces) ;
 *  - des sabres mélangés tenus en 3e personne et en 1re personne, Haki de l'Armement et des Rois.
 *   captures : build/run/clientGameTest/screenshots, préfixe sb_
 */
public class SwordBenchTest implements FabricClientGameTest {
	private static BlockPos base;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		ctx.runOnClient(mc -> {
			mc.options.languageCode = "fr_fr";
			mc.getLanguageManager().setSelected("fr_fr");
			mc.reloadResourcePacks();
		});
		ctx.waitTicks(40);
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule doDaylightCycle false");
			server.runOnServer(s -> player(s).setGameMode(net.minecraft.world.level.GameType.CREATIVE));
			server.runCommand("haki set @p armement 3");
			server.runCommand("haki set @p rois 1");
			ctx.getInput().resizeWindow(1600, 900);
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				base = new BlockPos(p.getBlockX(), 160, p.getBlockZ());
				for (int dx = -14; dx <= 14; dx++) for (int dz = -6; dz <= 10; dz++) {
					level.setBlock(base.offset(dx, -1, dz), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
					for (int dy = 0; dy <= 6; dy++) level.setBlock(base.offset(dx, dy, dz), Blocks.AIR.defaultBlockState(), 3);
				}
				p.teleportTo(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, java.util.Set.of(), 0.0F, 10.0F, true);
			});
			ctx.waitTicks(20);

			// ---- onglet créatif SwordBench
			ctx.getInput().pressKey(o -> o.keyInventory);
			ctx.waitTicks(10);
			ctx.runOnClient(mc -> {
				if (!(mc.gui.screen() instanceof CreativeModeInventoryScreen scr)) throw new AssertionError("pas d'inventaire créatif : " + mc.gui.screen());
				FabricCreativeModeInventoryScreen f = (FabricCreativeModeInventoryScreen) scr;
				f.switchToPage(f.getPage(ModCreativeTabs.SWORDBENCH));
				f.setSelectedTab(ModCreativeTabs.SWORDBENCH);
			});
			ctx.waitTicks(10);
			creativeHover(ctx, 3, 2);
			ctx.waitTicks(5);
			ctx.takeScreenshot("sb_onglet_page1");
			// curseur sur l'onglet : son nom
			ctx.runOnClient(mc -> {
				CreativeModeInventoryScreen scr = (CreativeModeInventoryScreen) mc.gui.screen();
				List<net.minecraft.world.item.CreativeModeTab> tabs = ((FabricCreativeModeInventoryScreen) scr).getTabsOnPage(
						((FabricCreativeModeInventoryScreen) scr).getCurrentPage());
				System.out.println("[SwordBenchTest] onglets de la page : " + tabs.stream().map(t -> t.getDisplayName().getString()).toList());
			});
			hoverTab(ctx);
			ctx.waitTicks(5);
			ctx.takeScreenshot("sb_onglet_nom");
			// défilement : reste des pièces
			creativeHover(ctx, 4, 2);
			ctx.getInput().scroll(-3);
			ctx.waitTicks(5);
			ctx.takeScreenshot("sb_onglet_page2");
			ctx.getInput().scroll(-10);
			ctx.waitTicks(5);
			creativeHover(ctx, 6, 4);
			ctx.waitTicks(5);
			ctx.takeScreenshot("sb_onglet_fin");
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);

			// ---- forge : manche du Dragon, garde du Kraken, lame de Tonnerre (maj + clic fait côté serveur)
			server.runOnServer(s -> player(s).setGameMode(net.minecraft.world.level.GameType.SURVIVAL));
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				BlockPos forge = base.offset(0, 0, 2);
				level.setBlock(forge, ModBlocks.FORGE_DE_SABRE.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.EAST), 3);
				p.getInventory().clearContent();
				p.getInventory().setItem(9, part(ForgePartItem.Part.MANCHE, ForgeSword.DRAGON));
				p.getInventory().setItem(10, part(ForgePartItem.Part.GARDE, ForgeSword.KRAKEN));
				p.getInventory().setItem(11, part(ForgePartItem.Part.LAME, ForgeSword.TONNERRE));
				int i = 12;
				for (ForgeSword sw : new ForgeSword[] {ForgeSword.SAKURA, ForgeSword.LUNE, ForgeSword.JADE, ForgeSword.OS, ForgeSword.SOLEIL, ForgeSword.ABYSSE}) {
					for (ForgePartItem.Part part : ForgePartItem.Part.values()) {
						if (i < 36) p.getInventory().setItem(i++, part(part, sw));
					}
				}
			});
			ctx.waitTicks(5);
			ctx.getInput().lookAt(base.offset(0, 0, 2));
			ctx.waitTicks(3);
			ctx.getInput().pressKey(o -> o.keyUse);
			ctx.waitTicks(15);
			AtomicReference<String> report = new AtomicReference<>();
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				if (!(p.containerMenu instanceof ForgeMenu m)) throw new AssertionError("forge non ouverte : " + p.containerMenu);
				m.quickMoveStack(p, 4);
				m.quickMoveStack(p, 5);
				m.quickMoveStack(p, 6);
				m.setName("Foudre des Abysses");
				m.broadcastChanges();
				ItemStack out = m.getSlot(3).getItem();
				double[] dmg = {0}, spd = {0};
				out.forEachModifier(net.minecraft.world.entity.EquipmentSlot.MAINHAND, (attr, mod) -> {
					if (attr.equals(Attributes.ATTACK_DAMAGE)) dmg[0] += mod.amount();
					if (attr.equals(Attributes.ATTACK_SPEED)) spd[0] += mod.amount();
				});
				// lame Tonnerre 9 + garde Kraken 1,5 ; vitesse du manche Dragon -2,6 ; durabilité 1300 + 1200
				boolean ok = out.is(ModItems.SABRE_FORGE) && "dragon".equals(out.get(SwordForge.MANCHE)) && "kraken".equals(out.get(SwordForge.GARDE))
						&& "tonnerre".equals(out.get(SwordForge.LAME)) && dmg[0] == 10.5 && spd[0] == -2.6 && out.getMaxDamage() == 2500
						&& out.getHoverName().getString().equals("Foudre des Abysses");
				report.set(out.getHoverName().getString() + " degats=" + dmg[0] + " vitesse=" + spd[0] + " durabilite=" + out.getMaxDamage()
						+ (ok ? " -> OK" : " -> ERREUR"));
			});
			System.out.println("[SwordBenchTest] forge : " + report.get());
			if (report.get().contains("ERREUR")) throw new AssertionError(report.get());
			ctx.waitTicks(5);
			forgeHover(ctx, ForgeMenu.SLOT_POS[3][0], ForgeMenu.SLOT_POS[3][1]);
			ctx.waitTicks(5);
			ctx.takeScreenshot("sb_forge_melange");
			forgeHover(ctx, 8 + 3 * 18, ForgeMenu.INV_Y);   // manche de Sakura (inventaire 12)
			ctx.waitTicks(5);
			ctx.takeScreenshot("sb_forge_infobulle_piece");
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			server.runOnServer(s -> player(s).setGameMode(net.minecraft.world.level.GameType.CREATIVE));

			// ---- mur de présentation : les 20 sabres complets (chaque style avec ses trois pièces), en grand, nom dessous
			server.runCommand(String.format("fill %d %d %d %d %d %d air", base.getX() - 3, base.getY(), base.getZ() - 1, base.getX() + 3, base.getY() + 3, base.getZ() + 5));
			ForgeSword[] all = ForgeSword.values();
			int first = ForgeSword.CORAIL.ordinal();
			server.runCommand(String.format("fill %d %d %d %d %d %d polished_blackstone", base.getX() - 7, base.getY(), base.getZ() + 9,
					base.getX() + 7, base.getY() + 6, base.getZ() + 9));
			for (int k = 0; k < 20; k++) {
				int col = k % 4, row = k / 4;
				ForgeSword sw = all[first + k];
				double x = base.getX() + 0.5 + (col - 1.5) * 3.4, y = base.getY() + 5.0 - row * 1.12, z = base.getZ() + 8.4;
				server.runCommand(String.format(java.util.Locale.ROOT,
						"summon item_display %.2f %.2f %.2f {item:{id:\"minepiece:sabre_forge\",count:1,components:{\"minepiece:forge_manche\":\"%s\","
								+ "\"minepiece:forge_garde\":\"%s\",\"minepiece:forge_lame\":\"%s\"}},item_display:\"none\",Rotation:[180f,0f],"
								+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[0.85f,0.85f,0.85f]}}",
						x, y, z, sw.key, sw.key, sw.key));
				server.runCommand(String.format(java.util.Locale.ROOT,
						"summon text_display %.2f %.2f %.2f {text:{text:\"%s\",color:\"gold\"},Rotation:[180f,0f],background:0,"
								+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[0.7f,0.7f,0.7f]}}",
						x, y - 0.52, z, sw.displayName));
			}
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.teleportTo((ServerLevel) p.level(), base.getX() + 0.5, base.getY(), base.getZ() - 4.0, java.util.Set.of(), 0.0F, -6.5F, true);
			});
			ctx.waitTicks(30);
			ctx.getInput().pressKey(o -> o.keyToggleGui);
			ctx.runOnClient(mc -> mc.options.fov().set(40));
			ctx.waitTicks(10);
			ctx.takeScreenshot("sb_mur_20_sabres");
			ctx.runOnClient(mc -> mc.options.fov().set(30));
			for (int half = 0; half < 2; half++) {
				final double dx = half == 0 ? -3.4 : 3.4;
				server.runOnServer(s -> {
					ServerPlayer p = player(s);
					p.teleportTo((ServerLevel) p.level(), base.getX() + 0.5 + dx, base.getY(), base.getZ() + 0.5, java.util.Set.of(), 0.0F, -9.0F, true);
				});
				ctx.waitTicks(10);
				ctx.takeScreenshot(half == 0 ? "sb_mur_gros_plan_gauche" : "sb_mur_gros_plan_droite");
			}
			ctx.getInput().pressKey(o -> o.keyToggleGui);

			// ---- sabres mélangés en main
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.teleportTo((ServerLevel) p.level(), base.getX() + 0.5, base.getY(), base.getZ() - 3.5, java.util.Set.of(), 0.0F, 5.0F, true);
			});
			ctx.waitTicks(5);
			ctx.runOnClient(mc -> mc.options.fov().set(30));
			hold(server, SwordForge.forge(ForgeSword.DRAGON, ForgeSword.KRAKEN, ForgeSword.TONNERRE, "Foudre des Abysses"));
			shots(ctx, "sb_foudre");
			hold(server, SwordForge.forge(ForgeSword.JADE, ForgeSword.LUNE, ForgeSword.OBSIDIENNE, "Éclipse"));
			shots(ctx, "sb_eclipse");
			hold(server, SwordForge.forge(ForgeSword.YORU, ForgeSword.SOLEIL, ForgeSword.KRAKEN, ""));
			shots(ctx, "sb_yoru_soleil_kraken");
			hold(server, SwordForge.forge(ForgeSword.BAMBOU, ForgeSword.SAKURA, ForgeSword.GIVRE, "Printemps glacé"));
			shots(ctx, "sb_printemps");

			// ---- Haki sur un sabre forgé de pièces nouvelles
			hold(server, SwordForge.forge(ForgeSword.TIGRE, ForgeSword.DRAGON, ForgeSword.BRAISE, "Croc de braise"));
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.waitTicks(10);
			arm(server, true);
			ctx.waitTicks(38);
			ctx.takeScreenshot("sb_haki_vague");
			ctx.waitTicks(20);
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			ctx.waitTicks(5);
			ctx.takeScreenshot("sb_haki_3e");
			arm(server, false);
			server.runOnServer(s -> HakiData.setFlag(player(s), HakiData.F_INFUSE, true));
			ctx.waitTicks(10);
			ctx.takeScreenshot("sb_rois_3e");
			server.runOnServer(s -> HakiData.setFlag(player(s), HakiData.F_INFUSE, false));
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.runOnClient(mc -> mc.options.fov().set(70));
		}
	}

	private static ItemStack part(ForgePartItem.Part part, ForgeSword sword) {
		return new ItemStack(ModItems.FORGE_PARTS[part.ordinal()][sword.ordinal()]);
	}

	private static ServerPlayer player(net.minecraft.server.MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	/** Curseur sur une case de la grille de l'inventaire créatif (195 x 136). */
	private static void creativeHover(ClientGameTestContext ctx, int col, int row) {
		AtomicReference<double[]> pos = new AtomicReference<>();
		ctx.runOnClient(mc -> {
			double scale = mc.getWindow().getGuiScale();
			int left = (mc.getWindow().getGuiScaledWidth() - 195) / 2, top = (mc.getWindow().getGuiScaledHeight() - 136) / 2;
			pos.set(new double[] {(left + 9 + col * 18 + 8) * scale, (top + 18 + row * 18 + 8) * scale});
		});
		ctx.getInput().setCursorPos(pos.get()[0], pos.get()[1]);
	}

	/** Curseur sur l'onglet SwordBench (rangée du haut, d'après sa colonne). */
	private static void hoverTab(ClientGameTestContext ctx) {
		AtomicReference<double[]> pos = new AtomicReference<>();
		ctx.runOnClient(mc -> {
			double scale = mc.getWindow().getGuiScale();
			int left = (mc.getWindow().getGuiScaledWidth() - 195) / 2, top = (mc.getWindow().getGuiScaledHeight() - 136) / 2;
			int col = ModCreativeTabs.SWORDBENCH.column();
			boolean topRow = ModCreativeTabs.SWORDBENCH.row() == net.minecraft.world.item.CreativeModeTab.Row.TOP;
			pos.set(new double[] {(left + col * 27 + 13) * scale, (topRow ? top - 14 : top + 136 + 14) * scale});
		});
		ctx.getInput().setCursorPos(pos.get()[0], pos.get()[1]);
	}

	/** Curseur sur une case de la forge (coordonnées de la fenêtre, coin de l'objet). */
	private static void forgeHover(ClientGameTestContext ctx, int x, int y) {
		AtomicReference<double[]> pos = new AtomicReference<>();
		ctx.runOnClient(mc -> {
			double scale = mc.getWindow().getGuiScale();
			int left = (mc.getWindow().getGuiScaledWidth() - 176) / 2, top = (mc.getWindow().getGuiScaledHeight() - 198) / 2;
			pos.set(new double[] {(left + x + 8) * scale, (top + y + 8) * scale});
		});
		ctx.getInput().setCursorPos(pos.get()[0], pos.get()[1]);
	}

	private static void arm(TestServerContext server, boolean on) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			HakiData.setFlag(p, HakiData.F_ARM, on);
			p.setAttached(ModAttachments.HAKI_ARM_TIME, p.level().getGameTime());
		});
	}

	private static void hold(TestServerContext server, ItemStack stack) {
		server.runOnServer(s -> player(s).setItemInHand(InteractionHand.MAIN_HAND, stack));
	}

	private static void shots(ClientGameTestContext ctx, String name) {
		ctx.getInput().pressKey(o -> o.keyToggleGui);   // F1 : interface masquée
		ctx.waitTicks(10);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
		ctx.waitTicks(10);
		ctx.takeScreenshot(name + "_face");
		ctx.runOnClient(mc -> mc.player.setYBodyRot(mc.player.getYRot() + 90.0F));
		ctx.waitTicks(1);
		ctx.takeScreenshot(name + "_profil");
		ctx.getInput().pressKey(o -> o.keyToggleGui);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		ctx.waitTicks(10);
		ctx.takeScreenshot(name + "_fp");
	}
}
