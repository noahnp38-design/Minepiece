package minepiece.noah.test;

import java.util.UUID;

import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.level.block.Blocks;

/**
 * Rafales : chaque coup doit compter. Dans ce Minecraft (26.3), le délai entre deux dégâts est
 * LivingEntity.damageCooldownTime ; setInvulnerableTime(0) ne le remet pas à zéro, et un coup de même force à moins de
 * 10 ticks du précédent est alors ignoré. Ce test mesure la santé d'une cible (husk, 200 PV, sans IA) avant et après :
 *  - Mochi : Fusillade de Mochi (touche C = slot 2) : 32 petits poings (un par tick) puis le poing géant ;
 *  - Supa : Spiral Hollow (slot 3, touche V) : un coup toutes les 5 ticks, 6 coups au plus ; la cible est replacée devant le
 *    lanceur à chaque tick pour rester dans les lames pendant toute la ruée ; le rapport donne aussi la distance
 *    parcourue par le lanceur (~22 blocs attendus : la ruée doit vraiment le faire avancer).
 * « coups portés » = appels de dégâts du fruit sur la cible ; « coups comptés » = ticks où sa santé a baissé.
 *   captures : build/run/clientGameTest/screenshots, préfixe rd_
 */
public class RafaleDegatsTest implements FabricClientGameTest {
	private static double cx, cy, cz;
	/** RAFALE_SCENES : m = Mochi, s = Supa (les deux par défaut) ; RAFALE_DEBUG=1 : position du lanceur à chaque tick. */
	private static final String SCENES = System.getenv().getOrDefault("RAFALE_SCENES", "ms");
	private static final boolean DEBUG = "1".equals(System.getenv("RAFALE_DEBUG"));

	// suivi de la cible (thread serveur)
	private static volatile UUID target;
	private static volatile boolean carry;
	private static volatile float lastHealth;
	private static volatile int tries, counted;
	private static volatile float lost;
	private static boolean hooked;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			ctx.setScreen(() -> null);
			ctx.getInput().resizeWindow(1600, 900);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule show_advancement_messages false");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				// loin du village de départ (sa zone sûre)
				cx = p.getBlockX() + 340.5;
				cy = 150;
				cz = p.getBlockZ() + 0.5;
				buildScene(level);
				p.teleportTo(level, cx, cy, cz, java.util.Set.of(), 0.0F, 5.0F, true);
				hook();
			});
			server.runCommand("gamemode survival @a");
			ctx.waitTicks(40);
			ctx.setScreen(() -> null);
			ctx.runOnClient(mc -> {
				mc.options.fov().set(70);
				mc.options.fovEffectScale().set(0.0);
				if (!mc.gui.hud.isHidden()) {
					mc.gui.hud.toggle();
				}
			});

			// ---------------- Mochi : Fusillade de Mochi
			if (SCENES.contains("m")) {
				reset(ctx, server, DevilFruit.MOCHI_MOCHI_NO_MI);
				summon(ctx, server, 0.0, 6.0, false);
				camera(ctx, cx - 9.0, cy + 3.5, cz + 1.5, cx, cy + 1.4, cz + 3.5);
				ctx.takeScreenshot("rd_mochi_avant");
				cast(server, 2);
				ctx.waitTicks(30);
				ctx.takeScreenshot("rd_mochi_rafale_1");
				ctx.waitTicks(12);
				ctx.takeScreenshot("rd_mochi_rafale_2");
				ctx.waitTicks(27);
				ctx.takeScreenshot("rd_mochi_poing_geant");
				ctx.waitTicks(50);
				ctx.takeScreenshot("rd_mochi_apres");
				report(server, "mochi fusillade", 33);
			}

			// ---------------- Supa : Spiral Hollow
			if (SCENES.contains("s")) {
				reset(ctx, server, DevilFruit.SUPA_SUPA_NO_MI);
				summon(ctx, server, 0.0, 1.4, true);
				camera(ctx, cx - 17.0, cy + 5.0, cz + 11.0, cx, cy + 1.0, cz + 11.0);
				ctx.takeScreenshot("rd_supa_avant");
				cast(server, 3);
				ctx.waitTicks(8);
				ctx.takeScreenshot("rd_supa_ruee_1");
				ctx.waitTicks(10);
				ctx.takeScreenshot("rd_supa_ruee_2");
				ctx.waitTicks(30);
				carry = false;
				ctx.takeScreenshot("rd_supa_apres");
				report(server, "supa spiral hollow", 6);
			}
		}
	}

	// ------------------------------------------------------------------ suivi des dégâts

	private static void hook() {
		if (hooked) {
			return;
		}
		hooked = true;
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (entity.getUUID().equals(target) && source.is(DamageTypes.PLAYER_ATTACK)) {
				tries++;
			}
			return true;
		});
		ServerTickEvents.END_SERVER_TICK.register(s -> {
			UUID id = target;
			if (id == null) {
				return;
			}
			ServerPlayer p = player(s);
			Entity e = ((ServerLevel) p.level()).getEntity(id);
			if (!(e instanceof LivingEntity t)) {
				return;
			}
			float h = t.getHealth();
			if (h < lastHealth - 1.0E-3F) {
				counted++;
				lost += lastHealth - h;
				System.out.printf(java.util.Locale.ROOT, "[RafaleDegatsTest]   tick %d : -%.2f (sante %.2f)%n", s.getTickCount(), lastHealth - h, h);
			}
			lastHealth = h;
			if (carry) {
				if (DEBUG) {
					System.out.printf(java.util.Locale.ROOT, "[RafaleDegatsTest]   tick %d : lanceur z=%.2f vitesse=%s sol=%s%n", s.getTickCount(),
							p.getZ() - cz, p.getDeltaMovement(), p.onGround());
				}
				// la cible reste dans les lames : juste devant le lanceur (qui fonce vers +z)
				t.teleportTo(p.getX(), p.getY(), p.getZ() + 1.2);
				t.setDeltaMovement(0, 0, 0);
			}
		});
	}

	private static void report(TestServerContext server, String label, int expected) {
		server.runOnServer(s -> {
			Entity e = ((ServerLevel) player(s).level()).getEntity(target);
			float h = e instanceof LivingEntity t ? t.getHealth() : -1;
			ServerPlayer p = player(s);
			double moved = Math.hypot(p.getX() - cx, p.getZ() - cz);
			System.out.printf(java.util.Locale.ROOT,
					"[RafaleDegatsTest] %s : sante 200.0 -> %.2f (-%.2f) ; coups portes %d ; coups comptes %d (attendu %d) ; lanceur deplace de %.1f blocs -> %s%n",
					label, h, lost, tries, counted, expected, moved, counted >= expected ? "OK" : "ERREUR");
			target = null;
		});
	}

	// ------------------------------------------------------------------ outils

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void cast(TestServerContext server, int slot) {
		server.runOnServer(s -> {
			FruitAbilities.use(player(s), slot);
			System.out.println("[RafaleDegatsTest] technique " + slot + " lancee");
		});
	}

	private static void camera(ClientGameTestContext ctx, double x, double y, double z, double tx, double ty, double tz) {
		TestCamera.lookAt(x, y, z, tx, ty, tz);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.waitTicks(2);
	}

	private static void reset(ClientGameTestContext ctx, TestServerContext server, DevilFruit fruit) {
		carry = false;
		target = null;
		server.runCommand("kill @e[type=minecraft:husk]");
		server.runCommand("kill @e[type=minecraft:item]");
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			FruitAbilities.cancelActive(p);
			p.setAttached(ModAttachments.FRUIT, fruit);
			buildScene((ServerLevel) p.level());
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, 5.0F, true);
			p.setHealth(p.getMaxHealth());
			FruitAbilities.resetCooldowns(p);
		});
		ctx.waitTicks(30);
	}

	private static void summon(ClientGameTestContext ctx, TestServerContext server, double dx, double dz, boolean carried) {
		server.runCommand("summon minecraft:husk " + (cx + dx) + " " + cy + " " + (cz + dz)
				+ " {PersistenceRequired:1b,Silent:1b,NoAI:1b,Health:200f,attributes:[{id:\"minecraft:max_health\",base:200}]}");
		ctx.waitTicks(5);
		server.runOnServer(s -> {
			for (Husk h : ((ServerLevel) player(s).level()).getEntitiesOfClass(Husk.class, player(s).getBoundingBox().inflate(30))) {
				tries = 0;
				counted = 0;
				lost = 0;
				lastHealth = h.getHealth();
				target = h.getUUID();
				carry = carried;
				System.out.printf(java.util.Locale.ROOT, "[RafaleDegatsTest] cible : sante %.1f%n", h.getHealth());
			}
		});
	}

	/** Grande plateforme d'herbe en hauteur, ciel dégagé (la ruée du Supa parcourt ~23 blocs vers +z). */
	private static void buildScene(ServerLevel level) {
		int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -14; dx <= 14; dx++) {
			for (int dz = -10; dz <= 40; dz++) {
				level.setBlock(m.set(px + dx, py - 1, pz + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
				level.setBlock(m.set(px + dx, py - 2, pz + dz), Blocks.DIRT.defaultBlockState(), 2);
				for (int y = 0; y <= 10; y++) {
					if (!level.getBlockState(m.set(px + dx, py + y, pz + dz)).isAir()) {
						level.setBlock(m, Blocks.AIR.defaultBlockState(), 2);
					}
				}
			}
		}
	}
}
