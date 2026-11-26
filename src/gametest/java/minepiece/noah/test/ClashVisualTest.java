package minepiece.noah.test;

import java.util.List;

import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.mera.MeraAbilities;
import minepiece.noah.clash.ClashConfig;
import minepiece.noah.clash.ClashState;
import minepiece.noah.client.clash.ClashClient;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Test de bout en bout du CLASH Goro contre Mera : le joueur (Goro Goro no Mi) charge puis lance un Raigo ; un Entei
 * lancé par un mob (confrontation automatique) arrive en face. On vérifie : détection, impact, QTE (le test appuie sur
 * la touche de clash au rythme des temps affichés), résolution ; puis un second clash forcé en ÉGALITÉ (explosion
 * commune). Captures : build/run/clientGameTest/screenshots (clash_*).
 *   ./gradlew runClientGameTest
 */
public class ClashVisualTest implements FabricClientGameTest {
	private static final int OFFSET = 260;
	private static double cx, cy, cz;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			ctx.setScreen(() -> null);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamemode creative @a");
			server.runOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().get(0);
				p.setAttached(ModAttachments.FRUIT, DevilFruit.GORO_GORO_NO_MI);
				ServerLevel level = (ServerLevel) p.level();
				int x = p.getBlockX() + OFFSET, z = p.getBlockZ();
				level.getChunk(x >> 4, z >> 4);
				level.getChunk(x >> 4, (z + 64) >> 4);
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				p.teleportTo(level, cx, cy, cz, java.util.Set.of(), 0.0F, -8.0F, true);
			});
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.runOnClient(mc -> mc.options.fov().set(80));

			// ---- clash 1 : QTE joué au rythme (le joueur devrait dominer le mob)
			int result1 = clash(ctx, server, "clash1", true);
			System.out.println("[ClashVisualTest] clash 1 : résultat = " + result1);
			ctx.waitTicks(230);   // le Raigo vainqueur doit finir son vol (une seule sphère à la fois)

			// ---- clash 2 : égalité forcée (seuil d'égalité maximal), vue à la 3e personne
			server.runOnServer(s -> {
				ClashConfig.get().drawThreshold = 1.0;
				ClashConfig.get().earlyFinish = false;
				FruitAbilities.resetCooldowns(s.getPlayerList().getPlayers().get(0));
			});
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			int result2 = clash(ctx, server, "clash2", false);
			System.out.println("[ClashVisualTest] clash 2 : résultat = " + result2 + " (2 = égalité attendue)");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.waitTicks(60);
			ctx.takeScreenshot("clash2_apres");

			// ---- vue du lanceur pendant une longue charge du Raigo (1re personne) : il doit encore voir devant lui
			ctx.waitTicks(200);
			server.runOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().get(0);
				FruitAbilities.resetCooldowns(p);
				p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, -8.0F, true);
				FruitAbilities.use(p, 2);
			});
			ctx.waitTicks(60);
			ctx.takeScreenshot("raigo_charge_mi");
			ctx.waitTicks(80);
			ctx.takeScreenshot("raigo_charge_pleine");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			ctx.waitTicks(2);
			ctx.takeScreenshot("raigo_charge_3e_personne");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			server.runOnServer(s -> FruitAbilities.release(s.getPlayerList().getPlayers().get(0), 2));
			ctx.waitTicks(20);
		}
	}

	/** @return résultat vu par le client (0 = A, 1 = B, 2 = égalité, -1 = pas de clash) */
	private static int clash(ClientGameTestContext ctx, TestServerContext server, String name, boolean play) {
		server.runOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayers().get(0);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, -8.0F, true);
			FruitAbilities.use(p, 2);   // Raigo : charge
		});
		ctx.waitTicks(35);
		server.runOnServer(s -> FruitAbilities.release(s.getPlayerList().getPlayers().get(0), 2));
		ctx.waitTicks(3);
		Vec3 mobPos = new Vec3(cx, cy + 1, cz + 62);
		server.runCommand(String.format(java.util.Locale.ROOT, "summon husk %.1f %.1f %.1f {NoAI:1b,Invulnerable:1b,PersistenceRequired:1b}",
				mobPos.x, mobPos.y, mobPos.z));
		server.runOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayers().get(0);
			ServerLevel level = (ServerLevel) p.level();
			List<Husk> found = level.getEntitiesOfClass(Husk.class, new AABB(mobPos, mobPos).inflate(3));
			if (found.isEmpty()) {
				System.out.println("[ClashVisualTest] pas de husk !");
				return;
			}
			LivingEntity mob = found.get(0);
			Vec3 from = new Vec3(cx, cy + 11, cz + 46);
			Vec3 target = new Vec3(cx, cy + 9, cz);
			boolean ok = MeraAbilities.launchEntei(level, mob, from, target.subtract(from), 0.8);
			System.out.println("[ClashVisualTest] Entei lancé : " + ok);
		});
		// attente du contact
		boolean started = false;
		for (int i = 0; i < 80 && !started; i++) {
			ctx.waitTick();
			started = ctx.computeOnClient(mc -> ClashClient.mine() != null);
		}
		if (!started) {
			ctx.takeScreenshot(name + "_pas_de_clash");
			System.out.println("[ClashVisualTest] " + name + " : AUCUN CLASH DÉTECTÉ");
			return -1;
		}
		ctx.waitTicks(3);
		ctx.takeScreenshot(name + "_1_impact");
		int shots = 0;
		for (int i = 0; i < 200; i++) {
			ClashState st = ctx.computeOnClient(mc -> {
				ClashClient.View v = ClashClient.mine();
				return v == null ? ClashState.FINISHED : v.state();
			});
			if (st == ClashState.CLASH_QTE) {
				if (play) {
					boolean press = ctx.computeOnClient(mc -> {
						ClashClient.View v = ClashClient.mine();
						if (v == null || mc.level == null) {
							return false;
						}
						long now = mc.level.getGameTime();
						for (int off : v.p.beats()) {
							long d = v.p.qteStart() + off - now;
							if (d == 0) {
								return true;
							}
						}
						return false;
					});
					if (press) {
						ctx.getInput().pressKey(ClashClient.key());
					}
				}
				if (shots == 0 && i > 25) {
					ctx.takeScreenshot(name + "_2_qte");
					shots++;
				} else if (shots == 1 && i > 55) {
					ctx.takeScreenshot(name + "_3_qte_fin");
					shots++;
				}
			} else if (st == ClashState.RESOLUTION && shots < 3) {
				ctx.waitTicks(4);
				ctx.takeScreenshot(name + "_4_resolution");
				shots = 3;
			} else if (st == ClashState.FINISHED || st == ClashState.CANCELLED) {
				break;
			}
			ctx.waitTick();
		}
		int result = ctx.computeOnClient(mc -> {
			ClashClient.View v = ClashClient.mine();
			return v == null ? -9 : v.p.result();
		});
		ctx.waitTicks(6);
		ctx.takeScreenshot(name + "_5_fin");
		return result;
	}
}
