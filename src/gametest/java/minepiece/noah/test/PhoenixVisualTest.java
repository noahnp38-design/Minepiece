package minepiece.noah.test;

import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.phoenix.PhoenixAbilities;
import minepiece.noah.client.phoenix.PhoenixFlightClient;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.item.ModItems;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Aperçus réels du Tori Tori no Mi, modèle Phénix, dans le jeu : fruit (main, sol, cadre), transformation hybride, forme
 * hybride sous plusieurs angles, vol (décollage, stationnaire, rapide, plané), Blue Bird, Hoo-in, Tempête du Phénix,
 * transformation en phénix (aura, cocon, explosion), phénix complet au sol et en vol, de nuit, régénération, retour.
 *   ./gradlew runClientGameTest   (captures : build/run/clientGameTest/screenshots, préfixe phenix_)
 */
public class PhoenixVisualTest implements FabricClientGameTest {
	private static final int OFFSET = 900;
	private static double cx, cy, cz;
	/** Le torse suit la tête avec retard après un changement brusque de regard : on l aligne pour des vues de face / de dos exactes. */
	private static float bodyYaw;
	private static boolean pendingBody;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule doDaylightCycle false");
			server.runCommand("gamerule doMobSpawning false");
			server.runCommand("gamemode survival @a");
			server.runCommand("effect give @a resistance infinite 4 true");
			server.runCommand("effect give @a saturation infinite 1 true");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				int x = p.getBlockX() + OFFSET, z = p.getBlockZ();
				for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) level.getChunk((x >> 4) + dx, (z >> 4) + dz);
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				// esplanade dégagée : herbe, rien au-dessus
				for (int dx = -14; dx <= 14; dx++)
					for (int dz = -14; dz <= 14; dz++) {
						for (int dy = 0; dy < 20; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), 2);
						for (int dy = -3; dy < 0; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), (dx + dz) % 7 == 0 ? Blocks.STONE_BRICKS.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState(), 2);
					}
				// mur pour le cadre
				for (int dx = -2; dx <= 2; dx++) for (int dy = 0; dy < 4; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + 6), Blocks.SPRUCE_PLANKS.defaultBlockState(), 2);
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
			});
			back(server);
			look(server, 0.0F, 10.0F);
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> mc.options.fov().set(70));

			// ---------------- 1. le fruit : en main, au sol, dans un cadre
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.TORI_TORI_NO_MI_PHOENIX));
				p.getInventory().setItem(1, new ItemStack(ModItems.TORI_TORI_NO_MI_PHOENIX));
				ServerLevel level = (ServerLevel) p.level();
				ItemEntity it = new ItemEntity(level, cx + 0.6, cy + 0.2, cz + 2.2, new ItemStack(ModItems.TORI_TORI_NO_MI_PHOENIX), 0, 0, 0);
				it.setPickUpDelay(32767);
				it.setNoGravity(false);
				level.addFreshEntity(it);
				ItemFrame frame = new ItemFrame(level, BlockPos.containing(cx, cy + 1, cz + 5), Direction.NORTH);
				frame.setItem(new ItemStack(ModItems.TORI_TORI_NO_MI_PHOENIX));
				level.addFreshEntity(frame);
			});
			ctx.waitTicks(30);
			look(server, 0.0F, 22.0F);
			ctx.waitTicks(5);
			shot(ctx, "phenix_fruit_main_et_sol");
			look(server, 0.0F, 2.0F);
			ctx.waitTicks(3);
			shot(ctx, "phenix_fruit_cadre");
			camera(ctx, CameraType.THIRD_PERSON_FRONT);
			look(server, 180.0F, 10.0F);
			ctx.waitTicks(4);
			shot(ctx, "phenix_fruit_3e_personne");
			camera(ctx, CameraType.FIRST_PERSON);
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
				p.setAttached(ModAttachments.FRUIT, DevilFruit.TORI_TORI_NO_MI_PHOENIX);
				p.setAttached(ModAttachments.LEVEL, new minepiece.noah.data.PlayerLevel(20, 0));
				ServerLevel level = (ServerLevel) p.level();
				level.getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(10)).forEach(e -> e.discard());
				level.getEntitiesOfClass(ItemFrame.class, p.getBoundingBox().inflate(10)).forEach(e -> e.discard());
			});

			// ---------------- 2. transformation hybride
			look(server, 180.0F, 8.0F);
			camera(ctx, CameraType.THIRD_PERSON_FRONT);
			ctx.waitTicks(10);
			server.runOnServer(s -> PhoenixAbilities.requestForm(player(s), false));
			ctx.waitTicks(10);
			shot(ctx, "phenix_hybride_transformation_1_flammes");
			ctx.waitTicks(10);
			shot(ctx, "phenix_hybride_transformation_2_plumes");
			ctx.waitTicks(10);
			shot(ctx, "phenix_hybride_transformation_3_deploiement");
			ctx.waitTicks(25);
			shot(ctx, "phenix_hybride_face");
			look(server, 0.0F, 15.0F);
			camera(ctx, CameraType.THIRD_PERSON_BACK);
			ctx.waitTicks(4);
			shot(ctx, "phenix_hybride_dos");
			look(server, 120.0F, 5.0F);
			camera(ctx, CameraType.THIRD_PERSON_FRONT);
			ctx.waitTicks(4);
			shot(ctx, "phenix_hybride_trois_quarts");
			camera(ctx, CameraType.FIRST_PERSON);
			look(server, 0.0F, 0.0F);
			ctx.waitTicks(4);
			shot(ctx, "phenix_hybride_1re_personne");

			// ---------------- 2b. course (ailes en balancier, calées sur les pas)
			look(server, 180.0F, 12.0F);
			camera(ctx, CameraType.THIRD_PERSON_FRONT);
			ctx.runOnClient(mc -> { mc.options.keyUp.setDown(true); mc.options.keySprint.setDown(true); });
			ctx.waitTicks(14);
			shot(ctx, "phenix_hybride_course_face");
			camera(ctx, CameraType.THIRD_PERSON_BACK);
			ctx.waitTicks(6);
			shot(ctx, "phenix_hybride_course_dos");
			ctx.runOnClient(mc -> { mc.options.keyUp.setDown(false); mc.options.keySprint.setDown(false); });
			ctx.waitTicks(10);
			back(server);
			look(server, 0.0F, 0.0F);
			ctx.waitTicks(4);

			// ---------------- 3. vol hybride
			camera(ctx, CameraType.THIRD_PERSON_BACK);
			ctx.runOnClient(mc -> PhoenixFlightClient.testTakeoff = true);
			ctx.waitTicks(9);
			shot(ctx, "phenix_hybride_decollage");
			ctx.waitTicks(30);
			shot(ctx, "phenix_hybride_vol_stationnaire");
			ctx.runOnClient(mc -> mc.options.keyUp.setDown(true));
			ctx.waitTicks(25);
			shot(ctx, "phenix_hybride_vol");
			ctx.runOnClient(mc -> mc.options.keySprint.setDown(true));
			ctx.waitTicks(20);
			shot(ctx, "phenix_hybride_vol_rapide");
			ctx.runOnClient(mc -> {
				mc.options.keySprint.setDown(false);
				PhoenixFlightClient.testGlide = true;
			});
			ctx.waitTicks(20);
			shot(ctx, "phenix_hybride_plane");
			ctx.runOnClient(mc -> {
				PhoenixFlightClient.testGlide = false;
				mc.options.keyUp.setDown(false);
			});
			ctx.waitTicks(20);
			// Blue Bird en vol
			// il pointe la cible, la boule de feu se forme au bout de l'aile, puis file
			server.runOnServer(s -> FruitAbilities.use(player(s), 0));
			ctx.waitTicks(9);
			shot(ctx, "phenix_hybride_blue_bird_charge");
			ctx.waitTicks(8);
			shot(ctx, "phenix_hybride_blue_bird_boule");
			ctx.waitTicks(30);

			// ---------------- 4. au sol : Hoo-in, Tempête
			ctx.runOnClient(mc -> PhoenixFlightClient.testTakeoff = true);   // se poser
			ctx.waitTicks(60);
			back(server);
			camera(ctx, CameraType.THIRD_PERSON_FRONT);
			look(server, 150.0F, 10.0F);
			ctx.waitTicks(10);
			// Hoo-in du sol : bond, puis chute en météore bleu jusqu'à l'impact
			server.runOnServer(s -> FruitAbilities.use(player(s), 1));
			ctx.waitTicks(6);
			shot(ctx, "phenix_hybride_hoo_in_bond");
			ctx.waitTicks(6);
			shot(ctx, "phenix_hybride_hoo_in_meteore");
			ctx.waitTicks(6);
			shot(ctx, "phenix_hybride_hoo_in_impact");
			ctx.waitTicks(30);
			back(server);
			look(server, 160.0F, 5.0F);
			camera(ctx, CameraType.THIRD_PERSON_FRONT);
			server.runOnServer(s -> FruitAbilities.use(player(s), 2));
			ctx.waitTicks(10);
			shot(ctx, "phenix_hybride_tempete_armement");
			camera(ctx, CameraType.THIRD_PERSON_BACK);
			look(server, 0.0F, 25.0F);
			ctx.waitTicks(8);
			shot(ctx, "phenix_hybride_tempete_plumes");
			ctx.waitTicks(10);
			shot(ctx, "phenix_hybride_tempete_impact");
			ctx.waitTicks(40);

			// ---------------- 5. régénération
			look(server, 180.0F, 8.0F);
			camera(ctx, CameraType.THIRD_PERSON_FRONT);
			server.runCommand("effect clear @a resistance");
			server.runCommand("damage @p 8 minecraft:generic");
			ctx.waitTicks(20);
			shot(ctx, "phenix_regeneration");
			server.runCommand("effect give @a resistance infinite 4 true");
			ctx.waitTicks(40);

			// ---------------- 6. transformation en phénix complet
			back(server);
			look(server, 200.0F, 12.0F);
			camera(ctx, CameraType.THIRD_PERSON_FRONT);
			server.runOnServer(s -> PhoenixAbilities.requestForm(player(s), false));
			ctx.waitTicks(14);
			shot(ctx, "phenix_complet_transformation_1_aura");
			ctx.waitTicks(14);
			shot(ctx, "phenix_complet_transformation_2_cocon");
			ctx.waitTicks(17);
			shot(ctx, "phenix_complet_transformation_3_explosion");
			ctx.waitTicks(25);
			shot(ctx, "phenix_complet_sol_face");
			look(server, 290.0F, 6.0F);
			ctx.waitTicks(4);
			shot(ctx, "phenix_complet_sol_profil");
			look(server, 20.0F, 20.0F);
			camera(ctx, CameraType.THIRD_PERSON_BACK);
			ctx.waitTicks(4);
			shot(ctx, "phenix_complet_sol_dos");

			// ---------------- 7. vol du phénix
			ctx.runOnClient(mc -> PhoenixFlightClient.testTakeoff = true);
			ctx.waitTicks(12);
			shot(ctx, "phenix_complet_decollage");
			ctx.waitTicks(30);
			shot(ctx, "phenix_complet_stationnaire");
			ctx.runOnClient(mc -> mc.options.keyUp.setDown(true));
			ctx.waitTicks(30);
			shot(ctx, "phenix_complet_vol");
			ctx.runOnClient(mc -> mc.options.keySprint.setDown(true));
			ctx.waitTicks(20);
			shot(ctx, "phenix_complet_vol_rapide");
			ctx.runOnClient(mc -> {
				mc.options.keySprint.setDown(false);
				PhoenixFlightClient.testGlide = true;
			});
			ctx.waitTicks(15);
			shot(ctx, "phenix_complet_plane");
			ctx.runOnClient(mc -> {
				PhoenixFlightClient.testGlide = false;
				mc.options.keyUp.setDown(false);
			});
			ctx.waitTicks(25);
			server.runOnServer(s -> FruitAbilities.use(player(s), 0));
			ctx.waitTicks(10);
			shot(ctx, "phenix_complet_blue_bird_charge");
			ctx.waitTicks(8);
			shot(ctx, "phenix_complet_blue_bird");
			ctx.waitTicks(25);
			camera(ctx, CameraType.FIRST_PERSON);
			ctx.waitTicks(3);
			shot(ctx, "phenix_complet_1re_personne");
			camera(ctx, CameraType.THIRD_PERSON_BACK);
			// Hoo-in en vol : chute en météore bleu vers le sol
			look(server, 0.0F, 60.0F);
			server.runOnServer(s -> FruitAbilities.use(player(s), 1));
			ctx.waitTicks(6);
			shot(ctx, "phenix_complet_hoo_in_meteore");
			ctx.waitTicks(30);
			shot(ctx, "phenix_complet_hoo_in_impact");
			ctx.waitTicks(30);

			// ---------------- 8. de nuit
			server.runCommand("time set midnight");
			ctx.runOnClient(mc -> PhoenixFlightClient.testTakeoff = true);
			ctx.waitTicks(40);
			camera(ctx, CameraType.THIRD_PERSON_FRONT);
			look(server, 200.0F, 10.0F);
			ctx.waitTicks(10);
			shot(ctx, "phenix_complet_nuit");
			server.runOnServer(s -> FruitAbilities.use(player(s), 2));
			ctx.waitTicks(22);
			shot(ctx, "phenix_complet_tempete_nuit");
			ctx.waitTicks(30);

			// ---------------- 9. retour à l'humain
			server.runCommand("time set noon");
			ctx.runOnClient(mc -> PhoenixFlightClient.testTakeoff = true);
			ctx.waitTicks(40);
			back(server);
			look(server, 200.0F, 10.0F);
			server.runOnServer(s -> PhoenixAbilities.requestForm(player(s), true));
			ctx.waitTicks(22);
			shot(ctx, "phenix_retour_humain_cocon");
			ctx.waitTicks(30);
			shot(ctx, "phenix_retour_humain_fin");
		}
	}

	private static ServerPlayer player(net.minecraft.server.MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void back(TestServerContext server) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), p.getYRot(), p.getXRot(), true);
		});
	}

	/** Oriente le regard sans déplacer le joueur (fonctionne aussi en vol). */
	private static void look(TestServerContext server, float yaw, float pitch) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), p.getX(), p.getY(), p.getZ(), java.util.Set.of(), yaw, pitch, true);
		});
		bodyYaw = yaw;
		pendingBody = true;
	}

	private static void shot(ClientGameTestContext ctx, String name) {
		if (pendingBody) {
			float y = bodyYaw;
			ctx.runOnClient(mc -> {
				if (mc.player != null) {
					mc.player.setYBodyRot(y);
					mc.player.yBodyRotO = y;
					mc.player.setYHeadRot(y);
					mc.player.yHeadRotO = y;
				}
			});
			ctx.waitTicks(1);
		}
		ctx.takeScreenshot(name);
	}

	private static void camera(ClientGameTestContext ctx, CameraType type) {
		ctx.runOnClient(mc -> mc.options.setCameraType(type));
	}
}
