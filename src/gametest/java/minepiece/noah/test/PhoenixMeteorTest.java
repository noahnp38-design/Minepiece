package minepiece.noah.test;

import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.phoenix.PhoenixAbilities;
import minepiece.noah.client.phoenix.PhoenixFlightClient;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Hoo-in du phénix en jeu : chute en MÉTÉORE BLEU jusqu'à l'impact.
 *  - forme hybride, lancé du sol : bond puis chute (vu de dos, puis de face), puis sur une cible (husk immobile) ;
 *  - phénix complet, lancé en vol : chute depuis le ciel (vu de dos, puis en première personne).
 *   ./gradlew runClientGameTest   (entrypoint minepiece.noah.test.PhoenixMeteorTest dans src/gametest/resources/fabric.mod.json)
 *   captures : build/run/clientGameTest/screenshots, préfixe meteore_
 */
public class PhoenixMeteorTest implements FabricClientGameTest {
	private static final int OFFSET = 1900;
	private static double cx, cy, cz;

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
				for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) level.getChunk((x >> 4) + dx, (z >> 4) + dz);
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				// grande esplanade dégagée : herbe et pierre, rien au-dessus
				for (int dx = -24; dx <= 24; dx++)
					for (int dz = -24; dz <= 24; dz++) {
						for (int dy = 0; dy < 30; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), 2);
						for (int dy = -3; dy < 0; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz),
								(dx * 3 + dz) % 5 == 0 ? Blocks.STONE.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState(), 2);
					}
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				p.setAttached(ModAttachments.FRUIT, DevilFruit.TORI_TORI_NO_MI_PHOENIX);
				p.setAttached(ModAttachments.LEVEL, new minepiece.noah.data.PlayerLevel(20, 0));
			});
			back(server, 0);
			look(server, 0.0F, 8.0F);
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> mc.options.fov().set(70));
			ctx.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_F1);   // masque l'interface (F1)
			ctx.waitTicks(5);

			// ---------------- 1. hybride, lancé du sol : bond puis chute en météore (vu de dos)
			server.runOnServer(s -> PhoenixAbilities.requestForm(player(s), false));
			ctx.waitTicks(60);
			camera(ctx, CameraType.THIRD_PERSON_BACK);
			look(server, 0.0F, 8.0F);
			ctx.waitTicks(5);
			server.runOnServer(s -> FruitAbilities.use(player(s), 1));
			burst(ctx, "meteore_hybride_dos_", 14);
			ctx.waitTicks(30);

			// ---------------- 2. même chose vu de face
			back(server, 0);
			look(server, 180.0F, 8.0F);
			camera(ctx, CameraType.THIRD_PERSON_FRONT);
			ctx.waitTicks(10);
			server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
			server.runOnServer(s -> FruitAbilities.use(player(s), 1));
			burst(ctx, "meteore_hybride_face_", 14);
			ctx.waitTicks(30);

			// ---------------- 3. sur une cible : husk immobile à 9 blocs
			back(server, 0);
			server.runCommand(String.format(java.util.Locale.ROOT, "summon husk %.2f %.2f %.2f {NoAI:1b,PersistenceRequired:1b}", cx, cy, cz + 9.0));
			look(server, 0.0F, 9.0F);
			camera(ctx, CameraType.THIRD_PERSON_BACK);
			ctx.waitTicks(10);
			server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
			server.runOnServer(s -> FruitAbilities.use(player(s), 1));
			burst(ctx, "meteore_hybride_cible_", 14);
			ctx.waitTicks(30);
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				for (var e : p.level().getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, p.getBoundingBox().inflate(30), e -> e != p)) {
					System.out.println("[meteore] cible " + e.getType().toShortString() + " : " + e.getHealth() + " / " + e.getMaxHealth()
							+ " PV, distance " + String.format(java.util.Locale.ROOT, "%.1f", e.distanceTo(p)));
				}
			});

			// ---------------- 4. phénix complet, en vol : chute depuis le ciel (vu de dos)
			back(server, -10);
			look(server, 0.0F, 5.0F);
			server.runOnServer(s -> PhoenixAbilities.requestForm(player(s), false));
			ctx.waitTicks(90);
			ctx.runOnClient(mc -> PhoenixFlightClient.testTakeoff = true);
			ctx.waitTicks(30);
			ctx.runOnClient(mc -> mc.options.keyJump.setDown(true));
			ctx.waitTicks(30);
			ctx.runOnClient(mc -> mc.options.keyJump.setDown(false));
			ctx.waitTicks(10);
			look(server, 0.0F, 45.0F);
			camera(ctx, CameraType.THIRD_PERSON_BACK);
			ctx.waitTicks(10);
			server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
			server.runOnServer(s -> FruitAbilities.use(player(s), 1));
			burst(ctx, "meteore_phenix_dos_", 16);
			ctx.waitTicks(40);

			// ---------------- 5. phénix complet, en vol, en première personne
			ctx.runOnClient(mc -> mc.options.keyJump.setDown(true));
			ctx.waitTicks(30);
			ctx.runOnClient(mc -> mc.options.keyJump.setDown(false));
			ctx.waitTicks(10);
			look(server, 0.0F, 50.0F);
			camera(ctx, CameraType.FIRST_PERSON);
			ctx.waitTicks(10);
			server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
			server.runOnServer(s -> FruitAbilities.use(player(s), 1));
			burst(ctx, "meteore_phenix_1re_personne_", 12);
			ctx.waitTicks(40);
		}
	}

	/** Captures toutes les 2 ticks (séquence de la chute). */
	private static void burst(ClientGameTestContext ctx, String prefix, int count) {
		for (int i = 0; i < count; i++) {
			ctx.takeScreenshot(TestScreenshotOptions.of(prefix + (i < 10 ? "0" : "") + i).withSize(960, 540));
			ctx.waitTicks(1);
		}
	}

	private static ServerPlayer player(net.minecraft.server.MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void back(TestServerContext server, double dz) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz + dz, java.util.Set.of(), p.getYRot(), p.getXRot(), true);
		});
	}

	/** Oriente le regard sans déplacer le joueur (fonctionne aussi en vol). */
	private static void look(TestServerContext server, float yaw, float pitch) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), p.getX(), p.getY(), p.getZ(), java.util.Set.of(), yaw, pitch, true);
		});
	}

	private static void camera(ClientGameTestContext ctx, CameraType type) {
		ctx.runOnClient(mc -> mc.options.setCameraType(type));
	}
}
