package minepiece.noah.test;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.dial.DialType;
import minepiece.noah.dial.Dials;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/**
 * Modèles 3D des Dials : les 12 Dials dans des cadres, posés au sol, tenus en main (1re et 3e personne, au repos et
 * en utilisation) et dans la barre d'objets (icône 2D). Captures : build/run/clientGameTest/screenshots, préfixe dial3d_.
 * Variable DIAL3D_ONLY : un seul Dial pour les plans en main (par défaut, une sélection).
 */
public class DialModelTest implements FabricClientGameTest {
	private static final int X = 600, Y = 120, Z = 600;
	private int shots;

	private static Item[] dials() {
		Item[] all = new Item[DialType.values().length + 1];
		all[0] = Dials.DIAL_VIDE;
		for (DialType t : DialType.values()) {
			all[t.ordinal() + 1] = Dials.item(t);
		}
		return all;
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		ctx.getInput().resizeWindow(1600, 900);
		ctx.runOnClient(mc -> {
			mc.options.renderDistance().set(6);
			mc.options.fov().set(70);
			mc.options.setCameraType(CameraType.FIRST_PERSON);
		});
		try (TestSingleplayerContext sp = ctx.worldBuilder().adjustSettings(st -> {
			var presets = st.getSettings().worldgenLoadContext().lookupOrThrow(Registries.WORLD_PRESET);
			st.setWorldType(new WorldCreationUiState.WorldTypeEntry(presets.getOrThrow(WorldPresets.FLAT)));
		}).create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(40);
			ctx.setScreen(() -> null);
			for (String c : new String[] {"time set 6000", "weather clear", "gamerule advance_time false", "gamerule advance_weather false",
					"gamerule spawn_mobs false", "gamerule show_advancement_messages false", "difficulty peaceful", "gamemode creative @a"}) {
				server.runCommand(c);
			}
			Item[] all = dials();
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				for (int dx = -10; dx <= 10; dx++) {
					for (int dz = -6; dz <= 10; dz++) {
						level.setBlock(new BlockPos(X + dx, Y, Z + dz), Blocks.SMOOTH_STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
					}
				}
				// mur de planches au sud, cadres tournés vers le nord (vers le joueur)
				for (int dx = -8; dx <= 7; dx++) {
					for (int dy = 1; dy <= 5; dy++) {
						level.setBlock(new BlockPos(X + dx, Y + dy, Z + 6), Blocks.SPRUCE_PLANKS.defaultBlockState(), Block.UPDATE_CLIENTS);
					}
				}
				for (int i = 0; i < all.length; i++) {
					int col = i % 6, row = i / 6;
					ItemFrame frame = new ItemFrame(level, new BlockPos(X - 3 + col, Y + 3 - row, Z + 5), Direction.NORTH);
					frame.setItem(new ItemStack(all[i]), false);
					level.addFreshEntity(frame);
				}
				// au sol, en rangée
				for (int i = 0; i < all.length; i++) {
					ItemEntity e = new ItemEntity(level, X - 5.5 + i, Y + 1.05, Z + 2.5, new ItemStack(all[i]), 0, 0, 0);
					e.setPickUpDelay(32767);
					e.setUnlimitedLifetime();
					level.addFreshEntity(e);
				}
				ServerPlayer p = s.getPlayerList().getPlayers().get(0);
				p.teleportTo(level, X + 0.5, Y + 1, Z - 2.5, java.util.Set.of(), 0, 0, true);
			});
			ctx.waitTicks(60);

			// cadres au mur
			cam(ctx, X + 0.5, Y + 3.0, Z + 1.0, X + 0.5, Y + 2.9, Z + 5.9, "cadres");
			cam(ctx, X - 1.5, Y + 3.0, Z + 3.3, X - 1.5, Y + 2.9, Z + 5.9, "cadres_gauche");
			cam(ctx, X + 1.5, Y + 3.0, Z + 3.3, X + 1.5, Y + 2.9, Z + 5.9, "cadres_droite");
			cam(ctx, X - 3.5, Y + 3.2, Z + 3.0, X + 0.5, Y + 2.9, Z + 5.9, "cadres_biais");
			// au sol
			cam(ctx, X + 0.5, Y + 2.4, Z - 0.5, X + 0.5, Y + 1.2, Z + 2.5, "sol");
			cam(ctx, X - 3.0, Y + 1.8, Z + 0.8, X - 3.0, Y + 1.2, Z + 2.5, "sol_proche");

			// en main
			String only = System.getenv("DIAL3D_ONLY");
			Item[] held = only != null ? new Item[] {byId(only)} : all;
			server.runOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().get(0);
				p.teleportTo(s.overworld(), X + 0.5, Y + 1, Z - 2.5, java.util.Set.of(), 0, 0, true);
			});
			for (Item it : held) {
				String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(it).getPath();
				hold(ctx, server, it, Dials.item(DialType.LAMP));
				ctx.runOnClient(mc -> {
					mc.player.setYRot(0);
					mc.player.setXRot(10);
				});
				ctx.waitTicks(10);
				shot(ctx, "main_" + id);
				// en utilisation (accroupi + clic droit = absorber : pose BLOCK / TOOT_HORN)
				ctx.getInput().holdKey(o -> o.keyShift);
				ctx.getInput().holdMouse(InputConstants.MOUSE_BUTTON_RIGHT);
				ctx.waitTicks(12);
				shot(ctx, "main_utilise_" + id);
				ctx.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_RIGHT);
				ctx.getInput().releaseKey(o -> o.keyShift);
				ctx.waitTicks(6);
				// troisième personne : face, profil, dos
				double px = X + 0.5, pz = Z - 2.5;
				cam(ctx, px + 0.3, Y + 1.9, pz + 3.0, px, Y + 1.1, pz, "3p_face_" + id);
				cam(ctx, px - 3.0, Y + 1.8, pz + 0.4, px, Y + 1.1, pz, "3p_profil_" + id);
			}
			// barre d'objets : l'icône reste en 2D
			server.runOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().get(0);
				p.getInventory().clearContent();
				for (int i = 0; i < 9; i++) {
					p.getInventory().setItem(i, new ItemStack(all[i]));
				}
			});
			ctx.waitTicks(8);
			shot(ctx, "barre");
		}
	}

	private static Item byId(String id) {
		for (Item it : dials()) {
			if (net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(it).getPath().equals(id)) {
				return it;
			}
		}
		throw new IllegalArgumentException(id);
	}

	private static void hold(ClientGameTestContext ctx, TestServerContext server, Item main, Item off) {
		server.runOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayers().get(0);
			p.getInventory().clearContent();
			p.getInventory().setSelectedSlot(0);
			p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(main));
			p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(off));
		});
		ctx.waitTicks(4);
	}

	private void cam(ClientGameTestContext ctx, double ex, double ey, double ez, double tx, double ty, double tz, String name) {
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		TestCamera.lookAt(ex, ey, ez, tx, ty, tz);
		TestCamera.hideHud = true;
		ctx.waitTicks(5);
		shot(ctx, name);
		TestCamera.active = false;
		TestCamera.hideHud = false;
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		ctx.waitTicks(2);
	}

	private void shot(ClientGameTestContext ctx, String name) {
		shots++;
		ctx.takeScreenshot(String.format("dial3d_%02d_%s", shots, name));
	}
}
