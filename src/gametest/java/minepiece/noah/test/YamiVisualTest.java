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
 * (lignes "[YAMI-TEST]") : traction et saisie du Kurouzu, enlisement et projectiles avalés du Black Hole, débris de
 * Liberation, aspiration et implosion du Black World ; passif : douleur attirée, sceau des fruits, contact des Logia.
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
			int[] shots = {4, 10, 18, 26};
			int t = 0;
			for (int shot : shots) {
				ctx.waitTicks(shot - t);
				t = shot;
				ctx.takeScreenshot("yami_1_W_kurouzu_3p_t" + shot);
			}
			server.runOnServer(s -> held[0] = nearestHusk(s).distanceTo(player(s)));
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

			// W contre des attaques de fruit : le tourbillon engloutit un Hiken, puis un oiseau de glace
			engulfCheck(ctx, server, "Hiken", true);
			engulfCheck(ctx, server, "Pheasant Beak", false);

			// X : Black Hole (cibles robustes, une flèche tirée dans les ténèbres)
			reset(ctx, server);
			for (String pos : new String[] {"~4 ~ ~3", "~-4 ~ ~4", "~1 ~ ~6"}) {
				summon(server, pos, 60);
			}
			ctx.waitTicks(10);
			double[] stock0 = new double[1];
			double[] dist0 = new double[1];
			server.runOnServer(s -> {
				stock0[0] = YamiAbilities.stock(player(s));
				dist0[0] = husks(s).stream().mapToDouble(h -> Math.hypot(h.getX() - cx, h.getZ() - cz)).average().orElse(0);
				FruitAbilities.resetCooldowns(player(s));
				FruitAbilities.use(player(s), 1);
			});
			ctx.waitTicks(12);
			ctx.takeScreenshot("yami_3_X_black_hole_t12");
			server.runOnServer(s -> {
				ServerLevel level = (ServerLevel) player(s).level();
				Arrow a = new Arrow(net.minecraft.world.entity.EntityTypes.ARROW, level);
				a.setPos(cx + 2, cy + 3, cz + 2);
				a.setDeltaMovement(0, -0.6, 0);
				level.addFreshEntity(a);
			});
			ctx.waitTicks(18);
			ctx.takeScreenshot("yami_3_X_black_hole_t30");
			server.runOnServer(s -> {
				int slowed = 0;
				List<Husk> hs = husks(s);
				for (Husk h : hs) {
					if (h.hasEffect(MobEffects.SLOWNESS)) {
						slowed++;
					}
				}
				double dist = hs.stream().mapToDouble(h -> Math.hypot(h.getX() - cx, h.getZ() - cz)).average().orElse(99);
				int arrows = player(s).level().getEntitiesOfClass(Arrow.class, new AABB(cx - 10, cy - 3, cz - 10, cx + 10, cy + 10, cz + 10)).size();
				log("Black Hole : " + slowed + "/" + hs.size() + " cibles enlisées, distance moyenne au centre " + String.format("%.1f", dist0[0])
						+ " -> " + String.format("%.1f", dist) + ", flèches restantes " + arrows + ", réserve " + stock0[0] + " -> "
						+ YamiAbilities.stock(player(s)) + (slowed == hs.size() && dist < dist0[0] - 1.0 && arrows == 0 ? " OK" : " ECHEC"));
			});
			ctx.waitTicks(40);
			ctx.takeScreenshot("yami_3_X_black_hole_t70");
			ctx.waitTicks(70);

			// C : Liberation (relâche la réserve)
			reset(ctx, server);
			summon(server, "~1 ~ ~8", 40);
			summon(server, "~-1 ~ ~11", 40);
			ctx.waitTicks(10);
			double[] before = new double[1];
			server.runOnServer(s -> before[0] = YamiAbilities.stock(player(s)));
			cast(ctx, server, 2, new int[] {5, 12, 20}, "yami_4_C_liberation_3p");
			server.runOnServer(s -> {
				StringBuilder b = new StringBuilder();
				int hurt = 0;
				for (Husk h : husks(s)) {
					b.append(" ").append(h.getHealth()).append("/").append(h.getMaxHealth());
					if (h.getHealth() < h.getMaxHealth()) {
						hurt++;
					}
				}
				log("Liberation : réserve " + before[0] + " -> " + YamiAbilities.stock(player(s)) + ", vie des cibles" + b
						+ (hurt >= 1 && YamiAbilities.stock(player(s)) == 0.0 ? " OK" : " ECHEC"));
			});

			// V : Black World
			reset(ctx, server);
			for (String pos : new String[] {"~6 ~ ~5", "~-7 ~ ~3", "~3 ~ ~-7", "~-5 ~ ~-6", "~0 ~ ~9"}) {
				summon(server, pos, 80);
			}
			ctx.waitTicks(10);
			blackWorld(ctx, server);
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
	private static void engulfCheck(ClientGameTestContext ctx, TestServerContext server, String name, boolean hiken) {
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
			if (hiken) {
				TestEnemies.hiken(level, from, to);
			} else {
				TestEnemies.pheasant(level, from, to, 0.5);
			}
		});
		String tag = hiken ? "yami_7_W_engloutit_hiken" : "yami_8_W_engloutit_oiseau";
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

	/** Black World : captures + vérification de l'aspiration pendant les ténèbres et de l'implosion finale. */
	private static void blackWorld(ClientGameTestContext ctx, TestServerContext server) {
		double[] hp0 = new double[1];
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			hp0[0] = husks(s).stream().mapToDouble(Husk::getHealth).sum();
			FruitAbilities.resetCooldowns(p);
			FruitAbilities.use(p, 3);
		});
		YamiConfig c = YamiConfig.get();
		int charge = c.blackWorldChargeTicks;
		int t = 0;
		for (int shot : new int[] {charge / 2, charge + 20, charge + 50}) {
			ctx.waitTicks(shot - t);
			t = shot;
			ctx.takeScreenshot("yami_5_V_black_world_3p_t" + shot);
		}
		server.runOnServer(s -> {
			double meanDist = husks(s).stream().mapToDouble(h -> Math.hypot(h.getX() - cx, h.getZ() - cz)).average().orElse(99);
			double maxRise = husks(s).stream().mapToDouble(h -> h.getY() - cy).max().orElse(0);
			log("Black World : aspiration, distance moyenne au centre " + String.format("%.1f", meanDist) + ", hauteur max "
					+ String.format("%.1f", maxRise) + (meanDist < 4.0 ? " OK" : " ECHEC"));
		});
		int blast = charge + c.blackWorldTicks + 6;
		ctx.waitTicks(blast - t);
		t = blast;
		ctx.takeScreenshot("yami_5_V_black_world_3p_t" + t);
		ctx.waitTicks(6);
		ctx.takeScreenshot("yami_5_V_black_world_3p_t" + (t + 6));
		ctx.waitTicks(20);
		server.runOnServer(s -> {
			double hp = husks(s).stream().mapToDouble(Husk::getHealth).sum();
			double meanDist = husks(s).stream().mapToDouble(h -> Math.hypot(h.getX() - cx, h.getZ() - cz)).average().orElse(0);
			log("Black World : implosion, vie totale des cibles " + String.format("%.0f", hp0[0]) + " -> " + String.format("%.0f", hp)
					+ ", distance moyenne après l'onde " + String.format("%.1f", meanDist) + ", " + husks(s).size() + " cibles en vie"
					+ (hp < hp0[0] - 20 && meanDist > 4.0 ? " OK" : " ECHEC"));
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

	/** Sol plat en herbe, mur de briques droit devant (les débris de Liberation s'y brisent). */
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
