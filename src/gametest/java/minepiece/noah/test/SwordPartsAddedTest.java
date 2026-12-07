package minepiece.noah.test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import minepiece.noah.block.ModBlocks;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.forge.ForgeMenu;
import minepiece.noah.forge.ForgePartItem;
import minepiece.noah.forge.ForgeSword;
import minepiece.noah.forge.SwordForge;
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
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;

/**
 * Pièces de forge des sabres ajoutés au mod (Enma, Ame no Habakiri, Yakuza Kasen, Shigure, Kiribachi, Kikoku, Funkfreed,
 * Gryphon, Mogura, Cloud Sword, Sabre de la Marine), en vrai dans le jeu :
 *  - chaque sabre reforgé avec ses trois pièces redonne exactement les stats du sabre d'origine (vérifié côté serveur) ;
 *  - les pièces dans l'onglet SwordBench, infobulle d'une pièce ;
 *  - un mélange assemblé dans la forge (stats vérifiées) ;
 *  - un mur avec les 11 sabres reconstitués, des mélanges tenus en main, le Haki de l'Armement.
 *   captures : build/run/clientGameTest/screenshots, préfixe sp_
 */
public class SwordPartsAddedTest implements FabricClientGameTest {
	private static BlockPos base;

	private static final Map<ForgeSword, Item> ORIGINAL = Map.ofEntries(
			Map.entry(ForgeSword.ENMA, ModItems.ENMA), Map.entry(ForgeSword.AME_NO_HABAKIRI, ModItems.AME_NO_HABAKIRI),
			Map.entry(ForgeSword.YAKUZA_KASEN, ModItems.YAKUZA_KASEN), Map.entry(ForgeSword.SHIGURE, ModItems.SHIGURE),
			Map.entry(ForgeSword.KIRIBACHI, ModItems.KIRIBACHI), Map.entry(ForgeSword.KIKOKU, ModItems.KIKOKU),
			Map.entry(ForgeSword.FUNKFREED, ModItems.FUNKFREED), Map.entry(ForgeSword.GRYPHON, ModItems.GRYPHON),
			Map.entry(ForgeSword.MOGURA, ModItems.MOGURA), Map.entry(ForgeSword.CLOUD_SWORD, ModItems.CLOUD_SWORD),
			Map.entry(ForgeSword.SABRE_MARINE, ModItems.MARINE_SABER));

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
			ctx.getInput().resizeWindow(1600, 900);

			// ---- stats : chaque sabre reforgé de ses trois pièces = le sabre d'origine
			List<String> errors = new ArrayList<>();
			for (Map.Entry<ForgeSword, Item> e : ORIGINAL.entrySet()) {
				ForgeSword sw = e.getKey();
				double[] o = stats(new ItemStack(e.getValue())), f = stats(SwordForge.forge(sw, sw, sw, ""));
				String line = String.format(java.util.Locale.ROOT, "%-18s origine %.1f / %.1f / %.0f   forgé %.1f / %.1f / %.0f", sw.displayName,
						o[0], o[1], o[2], f[0], f[1], f[2]);
				System.out.println("[SwordPartsAddedTest] " + line);
				if (Math.abs(o[0] - f[0]) > 1e-6 || Math.abs(o[1] - f[1]) > 1e-6 || o[2] != f[2]) errors.add(line);
			}
			if (!errors.isEmpty()) throw new AssertionError("stats différentes : " + errors);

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

			// ---- onglet SwordBench : les nouvelles pièces sont en fin d'onglet
			ctx.getInput().pressKey(o -> o.keyInventory);
			ctx.waitTicks(10);
			ctx.runOnClient(mc -> {
				if (!(mc.gui.screen() instanceof CreativeModeInventoryScreen scr)) throw new AssertionError("pas d'inventaire créatif : " + mc.gui.screen());
				FabricCreativeModeInventoryScreen f = (FabricCreativeModeInventoryScreen) scr;
				f.switchToPage(f.getPage(ModCreativeTabs.SWORDBENCH));
				f.setSelectedTab(ModCreativeTabs.SWORDBENCH);
			});
			ctx.waitTicks(10);
			creativeHover(ctx, 4, 2);
			ctx.getInput().scroll(-30);
			ctx.waitTicks(5);
			ctx.getInput().scroll(3);   // un cran au-dessus de la fin : toutes les nouvelles pièces visibles
			ctx.waitTicks(5);
			creativeHover(ctx, 1, 0);
			ctx.waitTicks(5);
			ctx.takeScreenshot("sp_onglet_nouvelles_pieces");
			ctx.getInput().scroll(-30);
			ctx.waitTicks(5);
			creativeHover(ctx, 6, 4);
			ctx.waitTicks(5);
			ctx.takeScreenshot("sp_onglet_fin");
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);

			// ---- forge : manche de Kikoku, garde d'Enma, lame de Gryphon
			server.runOnServer(s -> player(s).setGameMode(net.minecraft.world.level.GameType.SURVIVAL));
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				level.setBlock(base.offset(0, 0, 2), ModBlocks.FORGE_DE_SABRE.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.EAST), 3);
				p.getInventory().clearContent();
				p.getInventory().setItem(9, part(ForgePartItem.Part.MANCHE, ForgeSword.KIKOKU));
				p.getInventory().setItem(10, part(ForgePartItem.Part.GARDE, ForgeSword.ENMA));
				p.getInventory().setItem(11, part(ForgePartItem.Part.LAME, ForgeSword.GRYPHON));
				int i = 12;
				for (ForgeSword sw : ORIGINAL.keySet().stream().sorted().toList()) {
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
				m.setName("Griffe des Enfers");
				m.broadcastChanges();
				ItemStack out = m.getSlot(3).getItem();
				double[] st = stats(out);
				// lame Gryphon 10 + garde Enma 2 ; vitesse du manche Kikoku -2,6 ; durabilité 1700 + 1200
				boolean ok = out.is(ModItems.SABRE_FORGE) && "kikoku".equals(out.get(SwordForge.MANCHE)) && "enma".equals(out.get(SwordForge.GARDE))
						&& "gryphon".equals(out.get(SwordForge.LAME)) && st[0] == 12.0 && st[1] == -2.6 && st[2] == 2900;
				report.set(out.getHoverName().getString() + " degats=" + st[0] + " vitesse=" + st[1] + " durabilite=" + st[2] + (ok ? " -> OK" : " -> ERREUR"));
			});
			System.out.println("[SwordPartsAddedTest] forge : " + report.get());
			if (report.get().contains("ERREUR")) throw new AssertionError(report.get());
			ctx.waitTicks(5);
			forgeHover(ctx, ForgeMenu.SLOT_POS[3][0], ForgeMenu.SLOT_POS[3][1]);
			ctx.waitTicks(5);
			ctx.takeScreenshot("sp_forge_melange");
			forgeHover(ctx, 8 + 6 * 18, ForgeMenu.INV_Y);   // inventaire 15 : première pièce du 2e sabre
			ctx.waitTicks(5);
			ctx.takeScreenshot("sp_forge_infobulle_piece");
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			server.runOnServer(s -> player(s).setGameMode(net.minecraft.world.level.GameType.CREATIVE));

			// ---- mur : les 11 sabres reconstitués de leurs trois pièces
			server.runCommand(String.format("fill %d %d %d %d %d %d air", base.getX() - 3, base.getY(), base.getZ() - 1, base.getX() + 3, base.getY() + 3, base.getZ() + 5));
			server.runCommand(String.format("fill %d %d %d %d %d %d polished_blackstone", base.getX() - 7, base.getY(), base.getZ() + 9,
					base.getX() + 7, base.getY() + 6, base.getZ() + 9));
			List<ForgeSword> added = ORIGINAL.keySet().stream().sorted().toList();
			for (int k = 0; k < added.size(); k++) {
				int col = k % 4, row = k / 4;
				ForgeSword sw = added.get(k);
				double x = base.getX() + 0.5 + (col - 1.5) * 3.4, y = base.getY() + 4.6 - row * 1.4, z = base.getZ() + 8.4;
				server.runCommand(String.format(java.util.Locale.ROOT,
						"summon item_display %.2f %.2f %.2f {item:{id:\"minepiece:sabre_forge\",count:1,components:{\"minepiece:forge_manche\":\"%s\","
								+ "\"minepiece:forge_garde\":\"%s\",\"minepiece:forge_lame\":\"%s\"}},item_display:\"none\",Rotation:[180f,0f],"
								+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[0.85f,0.85f,0.85f]}}",
						x, y, z, sw.key, sw.key, sw.key));
				server.runCommand(String.format(java.util.Locale.ROOT,
						"summon text_display %.2f %.2f %.2f {text:{text:\"%s\",color:\"gold\"},Rotation:[180f,0f],background:0,"
								+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[0.7f,0.7f,0.7f]}}",
						x, y - 0.6, z, sw.displayName));
			}
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.teleportTo((ServerLevel) p.level(), base.getX() + 0.5, base.getY(), base.getZ() - 4.0, java.util.Set.of(), 0.0F, -6.5F, true);
			});
			ctx.waitTicks(30);
			ctx.getInput().pressKey(o -> o.keyToggleGui);
			ctx.runOnClient(mc -> mc.options.fov().set(40));
			ctx.waitTicks(10);
			ctx.takeScreenshot("sp_mur_11_sabres");
			ctx.runOnClient(mc -> mc.options.fov().set(30));
			for (int half = 0; half < 2; half++) {
				final double dx = half == 0 ? -3.4 : 3.4;
				server.runOnServer(s -> {
					ServerPlayer p = player(s);
					p.teleportTo((ServerLevel) p.level(), base.getX() + 0.5 + dx, base.getY(), base.getZ() + 0.5, java.util.Set.of(), 0.0F, -9.0F, true);
				});
				ctx.waitTicks(10);
				ctx.takeScreenshot(half == 0 ? "sp_mur_gros_plan_gauche" : "sp_mur_gros_plan_droite");
			}
			ctx.getInput().pressKey(o -> o.keyToggleGui);

			// ---- mélanges en main
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.teleportTo((ServerLevel) p.level(), base.getX() + 0.5, base.getY(), base.getZ() - 3.5, java.util.Set.of(), 0.0F, 5.0F, true);
			});
			ctx.waitTicks(5);
			hold(server, SwordForge.forge(ForgeSword.KIKOKU, ForgeSword.ENMA, ForgeSword.GRYPHON, "Griffe des Enfers"));
			shots(ctx, "sp_griffe");
			hold(server, SwordForge.forge(ForgeSword.MOGURA, ForgeSword.KIRIBACHI, ForgeSword.SHIGURE, "Pluie de scie"));
			shots(ctx, "sp_pluie");
			hold(server, SwordForge.forge(ForgeSword.YAKUZA_KASEN, ForgeSword.WADO, ForgeSword.CLOUD_SWORD, ""));
			shots(ctx, "sp_canne_nuage");

			// ---- Haki de l'Armement sur un sabre de pièces nouvelles
			hold(server, SwordForge.forge(ForgeSword.ENMA, ForgeSword.AME_NO_HABAKIRI, ForgeSword.ENMA, "Oden"));
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.waitTicks(10);
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				HakiData.setFlag(p, HakiData.F_ARM, true);
				p.setAttached(ModAttachments.HAKI_ARM_TIME, p.level().getGameTime());
			});
			ctx.waitTicks(60);
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			ctx.waitTicks(5);
			ctx.takeScreenshot("sp_haki_3e");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.runOnClient(mc -> mc.options.fov().set(70));
		}
	}

	/** Dégâts ajoutés, vitesse ajoutée, durabilité. */
	private static double[] stats(ItemStack stack) {
		double[] r = {0, 0, stack.getMaxDamage()};
		stack.forEachModifier(EquipmentSlot.MAINHAND, (attr, mod) -> {
			if (attr.equals(Attributes.ATTACK_DAMAGE)) r[0] += mod.amount();
			if (attr.equals(Attributes.ATTACK_SPEED)) r[1] += mod.amount();
		});
		return r;
	}

	private static ItemStack part(ForgePartItem.Part part, ForgeSword sword) {
		return new ItemStack(ModItems.FORGE_PARTS[part.ordinal()][sword.ordinal()]);
	}

	private static ServerPlayer player(net.minecraft.server.MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void creativeHover(ClientGameTestContext ctx, int col, int row) {
		AtomicReference<double[]> pos = new AtomicReference<>();
		ctx.runOnClient(mc -> {
			double scale = mc.getWindow().getGuiScale();
			int left = (mc.getWindow().getGuiScaledWidth() - 195) / 2, top = (mc.getWindow().getGuiScaledHeight() - 136) / 2;
			pos.set(new double[] {(left + 9 + col * 18 + 8) * scale, (top + 18 + row * 18 + 8) * scale});
		});
		ctx.getInput().setCursorPos(pos.get()[0], pos.get()[1]);
	}

	private static void forgeHover(ClientGameTestContext ctx, int x, int y) {
		AtomicReference<double[]> pos = new AtomicReference<>();
		ctx.runOnClient(mc -> {
			double scale = mc.getWindow().getGuiScale();
			int left = (mc.getWindow().getGuiScaledWidth() - 176) / 2, top = (mc.getWindow().getGuiScaledHeight() - 198) / 2;
			pos.set(new double[] {(left + x + 8) * scale, (top + y + 8) * scale});
		});
		ctx.getInput().setCursorPos(pos.get()[0], pos.get()[1]);
	}

	private static void hold(TestServerContext server, ItemStack stack) {
		server.runOnServer(s -> player(s).setItemInHand(InteractionHand.MAIN_HAND, stack));
	}

	private static void shots(ClientGameTestContext ctx, String name) {
		ctx.getInput().pressKey(o -> o.keyToggleGui);
		ctx.waitTicks(10);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
		ctx.runOnClient(mc -> mc.options.fov().set(30));
		ctx.waitTicks(10);
		ctx.takeScreenshot(name + "_face");
		ctx.getInput().pressKey(o -> o.keyToggleGui);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		ctx.runOnClient(mc -> mc.options.fov().set(70));
		ctx.waitTicks(10);
		ctx.takeScreenshot(name + "_fp");
	}
}
