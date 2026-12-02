package minepiece.noah.test;

import java.util.List;

import minepiece.noah.ability.DemonCurse;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.LogiaProtection;
import minepiece.noah.ability.yami.YamiAbilities;
import minepiece.noah.ability.yami.YamiConfig;
import minepiece.noah.ability.yami.YamiSeal;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * Test visuel et fonctionnel du Yami Yami no Mi : loin du village (zone protégée), sur un sol plat, chaque technique est
 * lancée sur des cibles (husks), des captures sont prises aux moments clés et les effets sont vérifiés dans le journal
 * (lignes "[YAMI-TEST]") : traction et saisie du Kurouzu, attaques de fruit englouties, débris de
 * Soleil Noir (charge puis explosion), Tornade des Ténèbres ; passif : douleur attirée, sceau des fruits, contact des Logia.
 *   ./gradlew runClientGameTest     (entrypoint minepiece.noah.test.YamiVisualTest dans src/gametest/resources/fabric.mod.json ;
 *                                    captures : build/run/clientGameTest/screenshots, préfixe yami_)
 */
public class YamiVisualTest implements FabricClientGameTest {
	private static final int OFFSET = 300;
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
			server.runCommand("gamerule spawn_mobs false");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.setAttached(ModAttachments.FRUIT, DevilFruit.YAMI_YAMI_NO_MI);
				YamiConfig.get().unlockLevels = new int[4];
				ServerLevel level = (ServerLevel) p.level();
				int x = p.getBlockX() + OFFSET, z = p.getBlockZ();
				level.getChunk(x >> 4, z >> 4);
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				p.teleportTo(level, cx, cy, cz, java.util.Set.of(), 0.0F, 5.0F, true);
			});
			ctx.waitTicks(40);
			ctx.setScreen(() -> null);
			server.runOnServer(s -> buildScene(player(s)));
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> mc.options.fov().set(70));
			server.runCommand("gamemode survival @a");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));

			passive(ctx, server);

			// W : Kurouzu (aspirée, collée au bras gauche, puis projetée par le coup de poing)
			reset(ctx, server);
			summon(server, "~ ~ ~11", 40);
			ctx.waitTicks(10);
			double[] d0 = new double[1];
			double[] held = new double[1];
			server.runOnServer(s -> {
				d0[0] = nearestHusk(s).distanceTo(player(s));
				FruitAbilities.resetCooldowns(player(s));
				FruitAbilities.use(player(s), 0);
			});
			int[] shots = {4, 10, 18};
			int t = 0;
			for (int shot : shots) {
				ctx.waitTicks(shot - t);
				t = shot;
				ctx.takeScreenshot("yami_1_W_kurouzu_3p_t" + shot);
			}
			// distance minimale pendant le maintien (mesurée chaque tick : indépendant de la vitesse d'affichage)
			held[0] = 99;
			for (; t < 30; t++) {
				ctx.waitTicks(1);
				server.runOnServer(s -> held[0] = Math.min(held[0], nearestHusk(s).distanceTo(player(s))));
			}
			ctx.takeScreenshot("yami_1_W_kurouzu_3p_t30");
			for (int shot : new int[] {33, 36, 44}) {
				ctx.waitTicks(shot - t);
				t = shot;
				ctx.takeScreenshot("yami_1_W_kurouzu_3p_t" + shot);
			}
			ctx.waitTicks(20);
			server.runOnServer(s -> {
				Husk h = nearestHusk(s);
				double d = h.distanceTo(player(s));
				log("Kurouzu : distance " + String.format("%.1f", d0[0]) + " -> collée au bras " + String.format("%.1f", held[0])
						+ " -> après le coup de poing " + String.format("%.1f", d) + ", vie " + h.getHealth() + "/" + h.getMaxHealth()
						+ ", réserve " + YamiAbilities.stock(player(s))
						+ (held[0] < 2.6 && d > 4.0 && h.getHealth() < h.getMaxHealth() ? " OK" : " ECHEC"));
			});
			reset(ctx, server);
			summon(server, "~ ~ ~10", 40);
			ctx.waitTicks(10);
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			cast(ctx, server, 0, new int[] {4, 12, 24, 31, 34}, "yami_2_W_kurouzu");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));

			// W contre une attaque de fruit : le tourbillon engloutit un Hiken (l'oiseau de glace du Hie, refait en HiePheasant,
			// n'est pas engloutissable pour l'instant)
			engulfCheck(ctx, server, "Hiken", "hiken");
			// ... et une tête de l'Hydra du Doku Doku no Mi (elle ne mord pas)
			engulfCheck(ctx, server, "tête d'Hydra", "hydra");

			// X : Black Hole maintenu (la marée engloutit les husks et le terrain), puis relâché ; la réserve se remplit
			reset(ctx, server);
			summon(server, "~1 ~ ~4", 40);
			summon(server, "~-2 ~ ~7", 40);
			ctx.waitTicks(10);
			double[] sunk = {99};
			server.runOnServer(s -> {
				FruitAbilities.resetCooldowns(player(s));
				FruitAbilities.use(player(s), 1);
			});
			for (int i = 1; i <= 150; i++) {
				ctx.waitTicks(1);
				if (i == 110) {
					server.runOnServer(s -> FruitAbilities.release(player(s), 1));
				}
				server.runOnServer(s -> {
					for (Husk h : husks(s)) {
						sunk[0] = Math.min(sunk[0], h.getY() - cy);
					}
				});
				if (i == 14 || i == 60 || i == 120) {
					ctx.takeScreenshot("yami_3_X_blackhole_3p_t" + i);
				}
			}
			server.runOnServer(s -> {
				var r = minepiece.noah.ability.yami.YamiReserve.of(player(s));
				log("Black Hole : enfoncés de " + String.format("%.2f", -sunk[0]) + " bloc, " + husks(s).size() + " husks restants, réserve "
						+ r.total() + " blocs, " + r.entities() + " créatures" + (sunk[0] < -0.7 && r.total() > 0 ? " OK" : " ECHEC"));
			});

			// V : Soleil Noir (chargé 2 s, puis relâché sur deux cibles)
			reset(ctx, server);
			summon(server, "~1 ~ ~8", 40);
			summon(server, "~-1 ~ ~11", 40);
			ctx.waitTicks(10);
			double[] before = new double[1];
			server.runOnServer(s -> {
				before[0] = YamiAbilities.stock(player(s));
				FruitAbilities.resetCooldowns(player(s));
				FruitAbilities.use(player(s), 3);
			});
			ctx.waitTicks(40);
			ctx.takeScreenshot("yami_4_V_soleil_noir_charge");
			server.runOnServer(s -> FruitAbilities.release(player(s), 3));
			ctx.waitTicks(30);
			ctx.takeScreenshot("yami_4_V_soleil_noir_impact");
			ctx.waitTicks(20);
			server.runOnServer(s -> {
				StringBuilder b = new StringBuilder();
				int hurt = 0;
				for (Husk h : husks(s)) {
					b.append(" ").append(h.getHealth()).append("/").append(h.getMaxHealth());
					if (h.getHealth() < h.getMaxHealth()) {
						hurt++;
					}
				}
				log("Soleil Noir : réserve " + before[0] + " -> " + YamiAbilities.stock(player(s)) + ", vie des cibles" + b
						+ (hurt >= 1 && YamiAbilities.stock(player(s)) == 0.0 ? " OK" : " ECHEC"));
			});

			// V : Tornade des Ténèbres (libère la réserve remplie par Black Hole)
			reset(ctx, server);
			for (String pos : new String[] {"~6 ~ ~5", "~-7 ~ ~3", "~3 ~ ~-7", "~-5 ~ ~-6", "~0 ~ ~9"}) {
				summon(server, pos, 80);
			}
			ctx.waitTicks(10);
			tornado(ctx, server);
			ctx.waitTicks(30);
			ctx.takeScreenshot("yami_6_fin");
		}
	}

	/** Passif : douleur attirée, sceau des fruits (via un faux joueur Logia), contact des Logia. */
	private static void passive(ClientGameTestContext ctx, TestServerContext server) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			ServerLevel level = (ServerLevel) p.level();
			// les ténèbres attirent la douleur
			p.setHealth(p.getMaxHealth());
			p.setInvulnerableTime(0);
			float hp = p.getHealth();
			p.hurtServer(level, level.damageSources().generic(), 4.0F);
			float lost = hp - p.getHealth();
			double expected = 4.0 * YamiConfig.get().painMultiplier;
			log("Douleur attirée : 4 dégâts -> " + String.format("%.2f", lost) + " perdus (attendu " + String.format("%.2f", expected) + ")"
					+ (Math.abs(lost - expected) < 0.05 ? " OK" : " ECHEC"));
			p.setHealth(p.getMaxHealth());

			// un faux joueur Moku (Logia) : intangible face à un coup normal, pas face aux ténèbres
			FakePlayer moku = FakePlayer.get(level);
			moku.setAttached(ModAttachments.FRUIT, DevilFruit.MOKU_MOKU_NO_MI);
			DamageSource punch = level.damageSources().playerAttack(p);
			minepiece.noah.haki.Busoshoku.beginPunch(p, moku);
			p.setAttached(ModAttachments.FRUIT, DevilFruit.MERA_MERA_NO_MI);
			boolean normalBlocked = LogiaProtection.blocks(moku, punch);
			p.setAttached(ModAttachments.FRUIT, DevilFruit.YAMI_YAMI_NO_MI);
			boolean yamiBlocked = LogiaProtection.blocks(moku, punch);
			minepiece.noah.haki.Busoshoku.endPunch(p);
			log("Contact des Logia : coup normal bloqué=" + normalBlocked + ", coup du Yami bloqué=" + yamiBlocked
					+ (normalBlocked && !yamiBlocked ? " OK" : " ECHEC"));

			// sceau : le fruit du Logia est scellé, il redevient de chair
			boolean sealed = YamiSeal.seal(moku, 60, p);
			boolean suppressed = DemonCurse.isSuppressed(moku.getUUID());
			p.setAttached(ModAttachments.FRUIT, DevilFruit.MERA_MERA_NO_MI);
			minepiece.noah.haki.Busoshoku.beginPunch(p, moku);
			boolean blockedWhileSealed = LogiaProtection.blocks(moku, punch);
			minepiece.noah.haki.Busoshoku.endPunch(p);
			p.setAttached(ModAttachments.FRUIT, DevilFruit.YAMI_YAMI_NO_MI);
			log("Sceau des ténèbres : posé=" + sealed + ", fruit scellé=" + suppressed + ", intangible pendant le sceau=" + blockedWhileSealed
					+ (sealed && suppressed && !blockedWhileSealed ? " OK" : " ECHEC"));
		});
		ctx.waitTicks(5);
	}

	/**
	 * Le joueur ouvre le Kurouzu, un ennemi (faux joueur) tire une attaque de fruit vers lui depuis 24 blocs : elle doit
	 * être happée et engloutie petit à petit (le joueur n'est pas touché, l'attaque disparaît, la réserve augmente).
	 */
	private static void engulfCheck(ClientGameTestContext ctx, TestServerContext server, String name, String kind) {
		reset(ctx, server);
		float[] hp = new float[1];
		double[] stock = new double[1];
		// le joueur se tourne vers -Z (côté sans mur), l'ennemi tire depuis 19 blocs
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 180.0F, 5.0F, true);
		});
		ctx.waitTicks(5);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.setHealth(p.getMaxHealth());
			hp[0] = p.getHealth();
			stock[0] = YamiAbilities.stock(p);
			FruitAbilities.resetCooldowns(p);
			FruitAbilities.use(p, 0);
		});
		ctx.waitTicks(3);
		server.runOnServer(s -> {
			ServerLevel level = (ServerLevel) player(s).level();
			net.minecraft.world.phys.Vec3 from = new net.minecraft.world.phys.Vec3(cx, cy, cz - 19);
			net.minecraft.world.phys.Vec3 to = player(s).getEyePosition();
			switch (kind) {
				case "hiken" -> TestEnemies.hiken(level, from, to);
				case "hydra" -> TestEnemies.hydra(level, from, player(s));
				default -> TestEnemies.pheasant(level, from, to, 0.5);
			}
		});
		String tag = switch (kind) {
			case "hiken" -> "yami_7_W_engloutit_hiken";
			case "hydra" -> "yami_9_W_engloutit_hydra";
			default -> "yami_8_W_engloutit_oiseau";
		};
		int t = 0;
		for (int shot : new int[] {6, 14, 30, 50, 75}) {
			ctx.waitTicks(shot - t);
			t = shot;
			ctx.takeScreenshot(tag + "_t" + shot);
		}
		ctx.waitTicks(60);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			int left = minepiece.noah.ability.Engulfable.active().size();
			log("Kurouzu contre " + name + " : vie du joueur " + hp[0] + " -> " + p.getHealth() + ", attaques encore en vol " + left
					+ ", réserve " + stock[0] + " -> " + YamiAbilities.stock(p)
					+ (p.getHealth() >= hp[0] && left == 0 && YamiAbilities.stock(p) > stock[0] + 2 ? " OK" : " ECHEC"));
		});
	}

	/** Tornade des Ténèbres : la réserve remplie par Black Hole est projetée ; elle doit se vider et blesser les cibles. */
	private static void tornado(ClientGameTestContext ctx, TestServerContext server) {
		double[] hp0 = new double[1];
		int[] before = new int[1];
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			hp0[0] = husks(s).stream().mapToDouble(Husk::getHealth).sum();
			before[0] = minepiece.noah.ability.yami.YamiReserve.of(p).total();
			FruitAbilities.resetCooldowns(p);
			FruitAbilities.use(p, 2);
		});
		int t = 0;
		for (int shot : new int[] {12, 40, 70}) {
			ctx.waitTicks(shot - t);
			t = shot;
			ctx.takeScreenshot("yami_5_V_tornade_3p_t" + shot);
		}
		ctx.waitTicks(200);
		server.runOnServer(s -> {
			double hp = husks(s).stream().mapToDouble(Husk::getHealth).sum();
			int after = minepiece.noah.ability.yami.YamiReserve.of(player(s)).total();
			log("Tornade : réserve " + before[0] + " -> " + after + ", vie totale des cibles " + String.format("%.0f", hp0[0]) + " -> "
					+ String.format("%.0f", hp) + (before[0] > 0 && after == 0 && hp < hp0[0] ? " OK" : " ECHEC"));
		});
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static List<Husk> husks(MinecraftServer s) {
		ServerPlayer p = player(s);
		return p.level().getEntitiesOfClass(Husk.class, new AABB(cx - 40, cy - 10, cz - 40, cx + 40, cy + 40, cz + 40));
	}

	private static Husk nearestHusk(MinecraftServer s) {
		ServerPlayer p = player(s);
		Husk best = null;
		for (Husk h : husks(s)) {
			if (best == null || h.distanceTo(p) < best.distanceTo(p)) {
				best = h;
			}
		}
		return best;
	}

	private static void log(String msg) {
		System.out.println("[YAMI-TEST] " + msg);
	}

	/** Scène reconstruite, joueur replacé au centre, anciennes cibles retirées. */
	private static void reset(ClientGameTestContext ctx, TestServerContext server) {
		server.runCommand("kill @e[type=minecraft:husk]");
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, 5.0F, true);
			p.setHealth(p.getMaxHealth());
			buildScene(p);
		});
		ctx.waitTicks(30);
	}

	private static void summon(TestServerContext server, String rel, int health) {
		server.runCommand("execute positioned " + cx + " " + cy + " " + cz + " run summon minecraft:husk " + rel
				+ " {PersistenceRequired:1b,Silent:1b,attributes:[{id:\"minecraft:max_health\",base:" + health + ".0}],Health:" + health + ".0f}");
	}

	/** Sol plat en herbe, mur de briques droit devant (les attaques s'y brisent). */
	private static void buildScene(ServerPlayer p) {
		ServerLevel level = (ServerLevel) p.level();
		int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -24; dx <= 24; dx++) {
			for (int dz = -20; dz <= 30; dz++) {
				for (int dy = -3; dy <= 30; dy++) {
					m.set(px + dx, py + dy, pz + dz);
					BlockState st = dy < -1 ? Blocks.STONE.defaultBlockState() : dy == -1 ? Blocks.GRASS_BLOCK.defaultBlockState()
							: Blocks.AIR.defaultBlockState();
					level.setBlock(m, st, 2);
				}
			}
		}
		for (int dx = -5; dx <= 5; dx++) {
			for (int dy = 0; dy < 5; dy++) {
				level.setBlock(m.set(px + dx, py + dy, pz + 22), Blocks.STONE_BRICKS.defaultBlockState(), 2);
			}
		}
	}

	/** Lance la technique slot et prend une capture à chaque instant donné (ticks après le lancement). */
	private static void cast(ClientGameTestContext ctx, TestServerContext server, int slot, int[] shots, String name) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			FruitAbilities.resetCooldowns(p);
			FruitAbilities.use(p, slot);
		});
		int t = 0;
		for (int shot : shots) {
			ctx.waitTicks(shot - t);
			t = shot;
			ctx.takeScreenshot(name + "_t" + shot);
		}
		ctx.waitTicks(Math.max(10, 40 - t));
	}
}
