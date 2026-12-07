package minepiece.noah.test;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.client.render.FxAfterWater;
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
 * Les effets translucides des fruits de feu (phénix, Mera, Magu) ne doivent plus cacher l'eau. Le joueur se tient sur un
 * pilier de sable au milieu d'un bassin ; chaque scène est figée (/tick freeze) puis photographiée deux fois :
 * « avant » (ancien ordre de rendu, FxAfterWater coupé) et « apres » (effets dessinés après l'eau).
 *   captures : build/run/clientGameTest/screenshots, préfixe eau_.
 */
public class FxWaterTest implements FabricClientGameTest {
	private static final int OFFSET = 2600;
	private static double cx, cy, cz;
	private static TestServerContext server;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule doDaylightCycle false");
			server.runCommand("gamerule doMobSpawning false");
			server.runCommand("gamemode survival @a");
			server.runCommand("effect give @a saturation infinite 1 true");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				int x = p.getBlockX() + OFFSET, z = p.getBlockZ();
				for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) level.getChunk((x >> 4) + dx, (z >> 4) + dz);
				// bassin construit AU-DESSUS du sol (le monde de test est plat : rien à creuser), fond et murs en pierre,
				// pilier de grès au centre (pas de sable : il tomberait), surface de l'eau au niveau y
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) + 5;
				for (int dx = -23; dx <= 23; dx++)
					for (int dz = -23; dz <= 23; dz++) {
						boolean pillar = Math.abs(dx) <= 1 && Math.abs(dz) <= 1;
						boolean wall = Math.abs(dx) == 23 || Math.abs(dz) == 23;
						for (int dy = 0; dy < 26; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), 2);
						level.setBlock(new BlockPos(x + dx, y - 5, z + dz), Blocks.STONE.defaultBlockState(), 2);
						for (int dy = -4; dy < 0; dy++)
							level.setBlock(new BlockPos(x + dx, y + dy, z + dz),
									(wall ? Blocks.STONE : pillar ? Blocks.SANDSTONE : Blocks.WATER).defaultBlockState(), 2);
					}
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				p.setAttached(ModAttachments.FRUIT, DevilFruit.TORI_TORI_NO_MI_PHOENIX);
				p.setAttached(ModAttachments.LEVEL, new minepiece.noah.data.PlayerLevel(20, 0));
			});
			place(0.0F, 0.0F);
			ctx.waitTicks(60);
			ctx.runOnClient(mc -> mc.options.fov().set(70));
			ctx.getInput().resizeWindow(1600, 900);
			ctx.getInput().pressKey(InputConstants.KEY_F1);
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			ctx.waitTicks(5);

			// ---------------------------------------------------------------- phénix complet au-dessus de l'eau
			TestCamera.lookAt(cx + 6.0, cy + 4.0, cz + 9.0, cx, cy + 1.2, cz);
			ctx.getInput().pressKey(InputConstants.KEY_B);   // hybride
			ctx.waitTicks(90);
			compare(ctx, "eau_phenix_hybride");
			ctx.getInput().pressKey(InputConstants.KEY_B);   // phénix complet
			ctx.waitTicks(140);
			place(0.0F, 0.0F);
			ctx.waitTicks(20);
			TestCamera.lookAt(cx + 7.0, cy + 5.0, cz + 10.0, cx, cy + 1.5, cz);
			compare(ctx, "eau_phenix_complet");
			TestCamera.lookAt(cx - 3.0, cy + 9.0, cz - 6.0, cx, cy + 0.5, cz + 1.0);
			compare(ctx, "eau_phenix_dessus");
			ctx.getInput().pressKey(InputConstants.KEY_B);   // retour à l'humain
			ctx.waitTicks(100);

			// ---------------------------------------------------------------- Mera : technique W tirée au-dessus de l'eau
			fruit(DevilFruit.MERA_MERA_NO_MI);
			ctx.waitTicks(40);
			fire(ctx, "eau_mera_w", InputConstants.KEY_Z, 8);
			fire(ctx, "eau_mera_x", InputConstants.KEY_X, 10);

			// ---------------------------------------------------------------- Magu : technique W tirée au-dessus de l'eau
			fruit(DevilFruit.MAGU_MAGU_NO_MI);
			ctx.waitTicks(40);
			fire(ctx, "eau_magu_w", InputConstants.KEY_Z, 14);
			fire(ctx, "eau_magu_x", InputConstants.KEY_X, 14);

			TestCamera.active = false;
			FxAfterWater.enabled = true;
			System.out.println("[EAU] fini");
		}
	}

	/** Le joueur regarde vers le large (+z), lance la technique, et la scène est figée après `ticks` ticks. */
	private static void fire(ClientGameTestContext ctx, String name, int key, int ticks) {
		place(0.0F, 8.0F);
		server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
		ctx.waitTicks(10);
		TestCamera.lookAt(cx + 5.5, cy + 4.0, cz - 3.5, cx, cy + 0.5, cz + 6.0);
		ctx.waitTicks(4);
		ctx.getInput().pressKey(key);
		ctx.waitTicks(ticks);
		compare(ctx, name);
		ctx.waitTicks(60);
	}

	/** Scène figée, photographiée avec l'ancien ordre de rendu puis avec le nouveau. */
	private static void compare(ClientGameTestContext ctx, String name) {
		server.runCommand("tick freeze");
		TestCamera.freezeWithWorld = true;
		ctx.waitTicks(2);
		FxAfterWater.enabled = false;
		ctx.waitTicks(2);
		ctx.takeScreenshot(TestScreenshotOptions.of(name + "_avant"));
		FxAfterWater.enabled = true;
		ctx.waitTicks(2);
		ctx.takeScreenshot(TestScreenshotOptions.of(name + "_apres"));
		// contrôle : de nouveau l'ancien ordre, pour distinguer un effet qui s'éteint avec le temps d'un effet caché
		FxAfterWater.enabled = false;
		ctx.waitTicks(2);
		ctx.takeScreenshot(TestScreenshotOptions.of(name + "_avant_bis"));
		FxAfterWater.enabled = true;
		TestCamera.freezeWithWorld = false;
		server.runCommand("tick unfreeze");
		ctx.waitTicks(2);
	}

	private static void fruit(DevilFruit f) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.setAttached(ModAttachments.FRUIT, f);
			p.setHealth(p.getMaxHealth());
		});
	}

	private static void place(float yaw, float pitch) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), yaw, pitch, true);
			p.setDeltaMovement(0, 0, 0);
		});
	}

	private static ServerPlayer player(net.minecraft.server.MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
