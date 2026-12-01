package minepiece.noah.test;

import java.util.concurrent.atomic.AtomicReference;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.block.ModBlocks;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.forge.ForgeMenu;
import minepiece.noah.forge.ForgePartItem;
import minepiece.noah.forge.ForgeSword;
import minepiece.noah.forge.SwordForge;
import minepiece.noah.haki.HakiData;
import minepiece.noah.item.ModItems;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;

/**
 * Forge à sabre, en vrai dans le jeu (en français) :
 *  - le bloc posé devant le joueur, ouvert par un clic droit ;
 *  - trois pièces prises dans l'inventaire et posées dans leurs cases (manche de Yubashiri, garde de Yoru, lame de Wado),
 *    nom tapé au clavier, infobulle du sabre proposé, sabre pris et posé dans la barre d.action ;
 *  - vérification côté serveur (nom, pièces, dégâts, vitesse, durabilité, pièces consommées) ;
 *  - le sabre forgé tenu en 3e et 1re personne, d'autres assemblages, Haki de l'Armement et des Rois ;
 *  - icônes des 15 pièces dans l'inventaire.
 *   captures : build/run/clientGameTest/screenshots, préfixe fo_
 */
public class ForgeTest implements FabricClientGameTest {
	private static BlockPos forgePos;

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
			ctx.setScreen(() -> null);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamemode survival @a");
			server.runCommand("haki set @p armement 3");
			server.runCommand("haki set @p rois 1");
			ctx.getInput().resizeWindow(1600, 900);
			// forge posée 2 blocs devant le joueur (regard vers le sud), sur un sol de pierre
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				BlockPos feet = new BlockPos(p.getBlockX(), 160, p.getBlockZ());   // plateforme en hauteur : rien autour, d.un monde à l.autre
				for (int dx = -6; dx <= 6; dx++) for (int dz = -6; dz <= 8; dz++) {
					level.setBlock(feet.offset(dx, -1, dz), Blocks.STONE.defaultBlockState(), 3);
					for (int dy = 0; dy <= 3; dy++) level.setBlock(feet.offset(dx, dy, dz), Blocks.AIR.defaultBlockState(), 3);
				}
				forgePos = feet.offset(0, 0, 2);
				level.setBlock(forgePos, ModBlocks.FORGE_DE_SABRE.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.EAST), 3);
				p.teleportTo(level, feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5, java.util.Set.of(), 0.0F, 35.0F, true);
				// les 15 pièces dans l'inventaire (rangées du haut), dans l'ordre manches, gardes, lames
				int i = 9;
				for (ForgePartItem.Part part : ForgePartItem.Part.values()) {
					for (ForgeSword sword : ForgeSword.values()) {
						if (sword.ordinal() > ForgeSword.YORU.ordinal()) break;   // les 15 pièces des sabres d.origine (SwordBenchTest : les autres)
						p.getInventory().setItem(i++, new ItemStack(ModItems.FORGE_PARTS[part.ordinal()][sword.ordinal()]));
					}
				}
			});
			ctx.waitTicks(20);
			ctx.setScreen(() -> null);
			ctx.takeScreenshot("fo_bloc");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			ctx.waitTicks(5);
			ctx.takeScreenshot("fo_bloc_3e");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));

			// clic droit sur la forge : la fenêtre s'ouvre
			ctx.getInput().lookAt(forgePos);
			ctx.waitTicks(3);
			ctx.getInput().pressKey(o -> o.keyUse);
			ctx.waitTicks(15);
			ctx.takeScreenshot("fo_fenetre_vide");

			// manche de Yubashiri (inventaire 12), garde de Yoru (18), lame de Wado (19) : prise puis dépôt dans sa case
			int[][] moves = {{12, 0}, {18, 1}, {19, 2}};
			for (int[] mv : moves) {
				int row = (mv[0] - 9) / 9, col = (mv[0] - 9) % 9;
				click(ctx, 8 + col * 18, ForgeMenu.INV_Y + row * 18);
				click(ctx, ForgeMenu.SLOT_POS[mv[1]][0], ForgeMenu.SLOT_POS[mv[1]][1]);
			}
			hover(ctx, 160, 10);
			ctx.waitTicks(5);
			ctx.takeScreenshot("fo_fenetre_pieces");
			ctx.getInput().typeChars("Lame du Destin");
			ctx.waitTicks(10);
			ctx.takeScreenshot("fo_fenetre_nom");
			hover(ctx, ForgeMenu.SLOT_POS[3][0], ForgeMenu.SLOT_POS[3][1]);
			ctx.waitTicks(5);
			ctx.takeScreenshot("fo_fenetre_infobulle");
			// sabre forgé pris, posé dans la barre d.action (dernière case)
			click(ctx, ForgeMenu.SLOT_POS[3][0], ForgeMenu.SLOT_POS[3][1]);
			click(ctx, 8 + 8 * 18, ForgeMenu.INV_Y + 58);
			ctx.waitTicks(10);
			hover(ctx, 160, 10);
			ctx.waitTicks(3);
			ctx.takeScreenshot("fo_fenetre_pris");

			// vérification côté serveur
			AtomicReference<String> report = new AtomicReference<>();
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ItemStack forged = ItemStack.EMPTY;
				for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
					if (p.getInventory().getItem(i).is(ModItems.SABRE_FORGE)) forged = p.getInventory().getItem(i);
				}
				StringBuilder r = new StringBuilder();
				if (forged.isEmpty()) {
					r.append("ERREUR : pas de sabre forgé dans l'inventaire");
				} else {
					double[] dmg = {0}, spd = {0};
					forged.forEachModifier(net.minecraft.world.entity.EquipmentSlot.MAINHAND, (attr, mod) -> {
						if (attr.equals(Attributes.ATTACK_DAMAGE)) dmg[0] += mod.amount();
						if (attr.equals(Attributes.ATTACK_SPEED)) spd[0] += mod.amount();
					});
					r.append("nom=").append(forged.getHoverName().getString())
							.append(" manche=").append(forged.get(SwordForge.MANCHE))
							.append(" garde=").append(forged.get(SwordForge.GARDE))
							.append(" lame=").append(forged.get(SwordForge.LAME))
							.append(" degats=").append(dmg[0]).append(" vitesse=").append(spd[0])
							.append(" durabilite=").append(forged.getMaxDamage());
					boolean ok = forged.getHoverName().getString().equals("Lame du Destin") && "yubashiri".equals(forged.get(SwordForge.MANCHE))
							&& "yoru".equals(forged.get(SwordForge.GARDE)) && "wado".equals(forged.get(SwordForge.LAME))
							&& dmg[0] == 11.0 && spd[0] == -2.0 && forged.getMaxDamage() == 3000;
					r.append(ok ? " -> OK" : " -> ERREUR");
					// les trois pièces ont été consommées
					int left = 0;
					for (int inv : new int[] {12, 18, 19}) left += p.getInventory().getItem(inv).getCount();
					r.append(left == 0 && p.containerMenu instanceof ForgeMenu m && m.getSlot(0).getItem().isEmpty() ? " ; pièces consommées OK"
							: " ; ERREUR pièces restantes " + left);
					p.setItemInHand(InteractionHand.MAIN_HAND, forged.copy());
					forged.setCount(0);
				}
				report.set(r.toString());
			});
			System.out.println("[ForgeTest] " + report.get());
			if (report.get().contains("ERREUR")) throw new AssertionError(report.get());

			// maj + clic (fait côté serveur : le test ne sait pas tenir maj pendant un clic) : chaque pièce part dans sa case
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ForgeMenu m = (ForgeMenu) p.containerMenu;
				m.quickMoveStack(p, 4);   // case 4 = inventaire 9 (manche de Wado)
				m.quickMoveStack(p, 4 + 7);   // inventaire 16 (garde du Kitetsu)
				m.quickMoveStack(p, 4 + 11);   // inventaire 20 (lame de Shisui)
				m.broadcastChanges();
				String got = m.getSlot(0).getItem() + " / " + m.getSlot(1).getItem() + " / " + m.getSlot(2).getItem() + " -> " + m.getSlot(3).getItem();
				System.out.println("[ForgeTest] maj + clic : " + got);
				if (!m.getSlot(3).getItem().is(ModItems.SABRE_FORGE)) throw new AssertionError("maj + clic : " + got);
			});
			ctx.waitTicks(5);
			hover(ctx, 160, 10);
			ctx.waitTicks(3);
			ctx.takeScreenshot("fo_fenetre_maj_clic");
			// fenêtre fermée avec des pièces dedans : rendues au joueur
			ctx.waitTicks(4);
			ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
			ctx.waitTicks(10);
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				boolean back = false;
				for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
					back |= p.getInventory().getItem(i).is(ModItems.FORGE_PARTS[0][0]);
				}
				System.out.println("[ForgeTest] pièce rendue à la fermeture : " + (back ? "OK" : "ERREUR"));
				if (!back) throw new AssertionError("pièce perdue à la fermeture de la forge");
			});

			// le sabre forgé en main
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.teleportTo((ServerLevel) p.level(), forgePos.getX() - 3.5, forgePos.getY(), forgePos.getZ() - 1.5, java.util.Set.of(), 0.0F, 5.0F, true);
			});
			ctx.waitTicks(5);
			ctx.runOnClient(mc -> mc.options.fov().set(30));
			shots(ctx, "fo_destin");
			hold(server, SwordForge.forge(ForgeSword.KITETSU, ForgeSword.SHISUI, ForgeSword.YORU, "Nuit Maudite"));
			shots(ctx, "fo_nuit_maudite");
			hold(server, SwordForge.forge(ForgeSword.YORU, ForgeSword.WADO, ForgeSword.YUBASHIRI, ""));
			shots(ctx, "fo_sans_nom");

			// Haki de l'Armement (vague puis sabre recouvert) et des Rois, sur la Lame du Destin
			hold(server, SwordForge.forge(ForgeSword.YUBASHIRI, ForgeSword.YORU, ForgeSword.WADO, "Lame du Destin"));
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.waitTicks(10);
			arm(server, true);
			ctx.waitTicks(38);
			ctx.takeScreenshot("fo_haki_vague");
			ctx.waitTicks(20);
			ctx.takeScreenshot("fo_haki_fp");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			ctx.waitTicks(5);
			ctx.takeScreenshot("fo_haki_3e");
			arm(server, false);
			server.runOnServer(s -> HakiData.setFlag(player(s), HakiData.F_INFUSE, true));
			ctx.waitTicks(10);
			ctx.takeScreenshot("fo_rois_3e");
			server.runOnServer(s -> HakiData.setFlag(player(s), HakiData.F_INFUSE, false));
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.runOnClient(mc -> mc.options.fov().set(70));

			// icônes : les pièces dans l'inventaire, infobulle d'une lame
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				int i = 9;
				for (ForgePartItem.Part part : ForgePartItem.Part.values()) {
					for (ForgeSword sword : ForgeSword.values()) {
						if (sword.ordinal() > ForgeSword.YORU.ordinal()) break;   // les 15 pièces des sabres d.origine (SwordBenchTest : les autres)
						p.getInventory().setItem(i++, new ItemStack(ModItems.FORGE_PARTS[part.ordinal()][sword.ordinal()]));
					}
				}
				p.getInventory().setItem(1, SwordForge.forge(ForgeSword.KITETSU, ForgeSword.SHISUI, ForgeSword.YORU, "Nuit Maudite"));
				p.getInventory().setItem(2, new ItemStack(ModItems.FORGE_DE_SABRE));
			});
			ctx.waitTicks(5);
			ctx.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
			ctx.waitTicks(10);
			invHover(ctx, 4, 1);    // lame de Yoru : rangée 2 de l'inventaire, colonne 5
			ctx.waitTicks(5);
			ctx.takeScreenshot("fo_inventaire_pieces");
			invHover(ctx, 1, -1);   // sabre forgé (barre d'action)
			ctx.waitTicks(5);
			ctx.takeScreenshot("fo_inventaire_sabre");
			ctx.setScreen(() -> null);
		}
	}

	private static ServerPlayer player(net.minecraft.server.MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	/** Curseur sur une case de la forge (coordonnées de la fenêtre, coin de l'objet). */
	private static void hover(ClientGameTestContext ctx, int x, int y) {
		AtomicReference<double[]> pos = new AtomicReference<>();
		ctx.runOnClient(mc -> {
			double scale = mc.getWindow().getGuiScale();
			int left = (mc.getWindow().getGuiScaledWidth() - 176) / 2, top = (mc.getWindow().getGuiScaledHeight() - 198) / 2;
			pos.set(new double[] {(left + x + 8) * scale, (top + y + 8) * scale});
		});
		ctx.getInput().setCursorPos(pos.get()[0], pos.get()[1]);
	}

	/** Curseur sur une case de l'inventaire du joueur (row -1 : barre d'action). */
	private static void invHover(ClientGameTestContext ctx, int col, int row) {
		AtomicReference<double[]> pos = new AtomicReference<>();
		ctx.runOnClient(mc -> {
			double scale = mc.getWindow().getGuiScale();
			int left = (mc.getWindow().getGuiScaledWidth() - 176) / 2, top = (mc.getWindow().getGuiScaledHeight() - 166) / 2;
			int y = row < 0 ? 142 : 84 + row * 18;
			pos.set(new double[] {(left + 8 + col * 18 + 8) * scale, (top + y + 8) * scale});
		});
		ctx.getInput().setCursorPos(pos.get()[0], pos.get()[1]);
	}

	/** Clic gauche sur une case de la forge (prendre / poser). */
	private static void click(ClientGameTestContext ctx, int x, int y) {
		hover(ctx, x, y);
		ctx.waitTicks(2);
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTicks(3);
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
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.waitTicks(10);
		ctx.takeScreenshot(name + "_dos");
		ctx.getInput().pressKey(o -> o.keyToggleGui);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		ctx.waitTicks(10);
		ctx.takeScreenshot(name + "_fp");
	}
}
