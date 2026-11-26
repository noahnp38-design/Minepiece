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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Blue Bird du phénix en jeu : le phénix pointe une cible (husk immobile), une grosse boule de feu bleue et jaune se forme
 * au bout de son aile, file jusqu'à la cible et explose.
 *  - forme hybride : vue de côté (caméra posée sur un porte-armure invisible), vue de face rapprochée, 1re personne ;
 *  - phénix complet en vol, sur une cible au sol, vue de côté.
 *   ./gradlew runClientGameTest   (entrypoint minepiece.noah.test.PhoenixBlueBirdTest dans src/gametest/resources/fabric.mod.json)
 *   captures : build/run/clientGameTest/screenshots, préfixe bluebird_
 */
public class PhoenixBlueBirdTest implements FabricClientGameTest {
	private static final int OFFSET = 2300;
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
			back(server);
			look(server, 0.0F, 3.0F);
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> mc.options.fov().set(70));
			ctx.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_F1);   // masque l'interface (F1)
			ctx.waitTicks(5);
			server.runOnServer(s -> PhoenixAbilities.requestForm(player(s), false));
			ctx.waitTicks(60);

			// ---------------- 1. hybride, vue de côté : il pointe, la boule se forme, file et explose
			husk(server, 0.0, 14.0);
			cam(server, ctx, 9.0, 1.6, 7.0, 90.0F, 6.0F);
			lookAtTarget(server);
			ctx.waitTicks(10);
			server.runOnServer(s -> FruitAbilities.use(player(s), 0));
			burst(ctx, "bluebird_hybride_cote_", 16, 2);
			ctx.waitTicks(30);
			report(server, "hybride cote");
			uncam(server, ctx);

			// ---------------- 2. hybride, vue de face rapprochée : aile pointée, boule qui se forme
			kill(server);
			husk(server, 0.0, 12.0);
			back(server);
			lookAtTarget(server);
			camera(ctx, CameraType.THIRD_PERSON_FRONT);
			ctx.waitTicks(10);
			server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
			server.runOnServer(s -> FruitAbilities.use(player(s), 0));
			burst(ctx, "bluebird_hybride_face_", 8, 2);
			ctx.waitTicks(40);

			// ---------------- 3. hybride : première personne
			kill(server);
			husk(server, 0.0, 12.0);
			back(server);
			lookAtTarget(server);
			camera(ctx, CameraType.FIRST_PERSON);
			ctx.waitTicks(10);
			server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
			server.runOnServer(s -> FruitAbilities.use(player(s), 0));
			burst(ctx, "bluebird_hybride_1re_personne_", 12, 2);
			ctx.waitTicks(30);
			report(server, "hybride 1re personne");

			// ---------------- 4. phénix complet en vol, sur une cible au sol, vue de côté
			kill(server);
			husk(server, 0.0, 16.0);
			back(server);
			look(server, 0.0F, 5.0F);
			camera(ctx, CameraType.THIRD_PERSON_BACK);
			server.runOnServer(s -> PhoenixAbilities.requestForm(player(s), false));
			ctx.waitTicks(90);
			ctx.runOnClient(mc -> PhoenixFlightClient.testTakeoff = true);
			ctx.waitTicks(40);
			cam(server, ctx, 14.0, 3.0, 8.0, 90.0F, 4.0F);
			lookAtTarget(server);
			ctx.waitTicks(8);
			server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
			server.runOnServer(s -> FruitAbilities.use(player(s), 0));
			burst(ctx, "bluebird_phenix_cote_", 16, 2);
			ctx.waitTicks(30);
			report(server, "phenix");
			uncam(server, ctx);
		}
	}

	private static void husk(TestServerContext server, double dx, double dz) {
		server.runCommand(String.format(java.util.Locale.ROOT, "summon husk %.2f %.2f %.2f {NoAI:1b,PersistenceRequired:1b,Tags:[\"bb_cible\"]}", cx + dx, cy, cz + dz));
	}

	private static void kill(TestServerContext server) {
		server.runCommand("kill @e[tag=bb_cible]");
	}

	/** Caméra posée à côté de la scène : porte-armure invisible (la vue suit son regard), le joueur reste contrôlé. */
	private static void cam(TestServerContext server, ClientGameTestContext ctx, double dx, double dy, double dz, float yaw, float pitch) {
		server.runCommand("kill @e[tag=bb_cam]");
		server.runCommand(String.format(java.util.Locale.ROOT,
				"summon armor_stand %.2f %.2f %.2f {Invisible:1b,NoGravity:1b,Marker:1b,Rotation:[%.1ff,%.1ff],Tags:[\"bb_cam\"]}", cx + dx, cy + dy, cz + dz, yaw, pitch));
		ctx.waitTicks(5);
		double tx = cx + dx, ty = cy + dy, tz = cz + dz;
		ctx.runOnClient(mc -> {
			mc.options.setCameraType(CameraType.FIRST_PERSON);
			for (Entity e : mc.level.entitiesForRendering()) {
				if (e.getType() == EntityTypes.ARMOR_STAND && e.position().distanceTo(new Vec3(tx, ty, tz)) < 0.5) {
					mc.setCameraEntity(e);
				}
			}
		});
	}

	private static void uncam(TestServerContext server, ClientGameTestContext ctx) {
		ctx.runOnClient(mc -> mc.setCameraEntity(mc.player));
		server.runCommand("kill @e[tag=bb_cam]");
	}

	/** Le joueur regarde le centre de la cible (husk). */
	private static void lookAtTarget(TestServerContext server) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(40), e -> e != p && e.getType() != EntityTypes.ARMOR_STAND)) {
				Vec3 d = e.position().add(0, e.getBbHeight() * 0.5, 0).subtract(p.getEyePosition());
				float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
				float pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
				p.teleportTo((ServerLevel) p.level(), p.getX(), p.getY(), p.getZ(), java.util.Set.of(), yaw, pitch, true);
				return;
			}
		});
	}

	private static void report(TestServerContext server, String label) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(40), e -> e != p)) {
				System.out.println("[bluebird] " + label + " : " + e.getType().toShortString() + " " + e.getHealth() + " / " + e.getMaxHealth() + " PV");
			}
		});
	}

	/** Captures toutes les step ticks. */
	private static void burst(ClientGameTestContext ctx, String prefix, int count, int step) {
		for (int i = 0; i < count; i++) {
			ctx.takeScreenshot(TestScreenshotOptions.of(prefix + (i < 10 ? "0" : "") + i).withSize(960, 540));
			ctx.waitTicks(step - 1);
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
