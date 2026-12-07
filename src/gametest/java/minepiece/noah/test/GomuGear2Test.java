package minepiece.noah.test;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import java.util.Locale;
import java.util.Map;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.gomu.GomuAbilities;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * Gear Second du Gomu Gomu no Mi en jeu : le joueur mange le fruit, puis le passage en Gear Second (vraie touche B) est
 * filmé image par image (monde figé, /tick step 1, deux images par tick) sous quatre angles : de trois-quarts, de face, de
 * dos (3e personne) et à la 1re personne ; puis un Jet Pistol en Gear Second et le retour à la forme de base.
 * Images rangées par prise dans GEAR2_VIDEO_DIR (par défaut gear2_video, dans build/run/clientGameTest) ; vérifications
 * dans le log ([Gear2Test]).
 */
public class GomuGear2Test implements FabricClientGameTest {
	private static final int OFFSET = 4600, W = 1600, H = 900, VW = 960, VH = 540, SUB = 2;
	private static final Path OUT = Path.of(System.getenv().getOrDefault("GEAR2_VIDEO_DIR", "gear2_video"));
	private static final Map<String, Integer> FRAMES = new HashMap<>();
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
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamerule show_advancement_messages false");
			server.runCommand("gamemode survival @a");
			server.runCommand("clear @a");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				int x = p.getBlockX() + OFFSET, z = p.getBlockZ();
				for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) level.getChunk((x >> 4) + dx, (z >> 4) + dz);
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				for (int dx = -24; dx <= 24; dx++)
					for (int dz = -16; dz <= 36; dz++) {
						for (int dy = 0; dy < 26; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), 2);
						for (int dy = -3; dy < 0; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
					}
				for (int dx = -24; dx <= 24; dx++) for (int dy = 0; dy < 10; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + 30),
						Blocks.STONE_BRICKS.defaultBlockState(), 2);
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				p.removeAttached(ModAttachments.FRUIT);
				p.setAttached(ModAttachments.LEVEL, new minepiece.noah.data.PlayerLevel(20, 0));
			});
			place();
			ctx.waitTicks(20);
			ctx.runOnClient(mc -> {
				mc.options.fov().set(70);
				mc.options.fovEffectScale().set(0.0);   // cadrage fixe : la vitesse du Gear Second n'élargit pas le champ de vision
			});
			ctx.getInput().resizeWindow(W, H);

			// le joueur mange le fruit (clic droit maintenu)
			server.runCommand("give @a minepiece:gomu_gomu_no_mi");
			server.runCommand("effect give @a hunger 2 255 true");
			ctx.waitTicks(10);
			ctx.runOnClient(c -> c.player.getInventory().setSelectedSlot(0));
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.waitTicks(10);
			ctx.getInput().holdMouse(InputConstants.MOUSE_BUTTON_RIGHT);
			ctx.waitTicks(75);
			ctx.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_RIGHT);
			ctx.waitTicks(10);
			server.runOnServer(s -> System.out.println("[Gear2Test] fruit = " + player(s).getAttached(ModAttachments.FRUIT)));
			server.runCommand("effect give @a saturation 1000 20 true");
			// prises longues et passages répétés : pas de limite de durée ni de recharge du Gear Second pendant ce test
			minepiece.noah.ability.gomu.GomuConfig.get().gear2DurationSeconds = 3600;
			minepiece.noah.ability.gomu.GomuConfig.get().gear2CooldownSeconds = 0;
			server.runCommand("effect give @a resistance infinite 4 true");
			TestCamera.hideHud = true;

			// ---- passage en Gear Second : trois-quarts, profil (côté du poing au sol), face, dos, 1re personne
			passage(ctx, "1_passage_trois_quarts", () -> side(ctx, cx - 3.2, cy + 1.5, cz + 3.4, cx, cy + 0.7, cz));
			passage(ctx, "2_passage_profil", () -> side(ctx, cx - 4.4, cy + 1.0, cz - 0.4, cx, cy + 0.6, cz - 0.4));
			passage(ctx, "3_passage_face", () -> side(ctx, cx + 0.4, cy + 1.2, cz + 4.4, cx, cy + 0.7, cz));
			passage(ctx, "4_passage_dos", () -> vanilla(ctx, CameraType.THIRD_PERSON_BACK));
			TestCamera.hideHud = false;
			passage(ctx, "5_passage_1re_personne", () -> vanilla(ctx, CameraType.FIRST_PERSON));
			// ---- Gear Second actif à la 1re personne : bras rosés, volutes autour de l'avant-bras, viseur dégagé
			place();
			server.runOnServer(s -> player(s).teleportTo((ServerLevel) player(s).level(), cx, cy, cz, java.util.Set.of(), 0.0F, 18.0F, true));
			ctx.waitTicks(6);
			freeze(ctx);
			film(ctx, "6_actif_1re_personne", 40);
			unfreeze(ctx);
			TestCamera.hideHud = true;

			// ---- Gear Second actif, en pleine course : la vapeur se détache et laisse une traînée
			side(ctx, cx + 7.0, cy + 2.2, cz + 9.0, cx, cy + 1.0, cz + 9.0);
			place();
			ctx.waitTicks(6);
			freeze(ctx);
			for (int i = 0; i < 44; i++) {
				final double z = cz + i * 0.42;
				server.runOnServer(s -> {
					ServerPlayer p = player(s);
					p.setSprinting(true);
					p.teleportTo((ServerLevel) p.level(), cx, cy, z, java.util.Set.of(), 0.0F, 0.0F, true);
				});
				film(ctx, "7_actif_course", 1);
			}
			unfreeze(ctx);
			report("course");

			// ---- Jet Pistol en Gear Second (de côté) : bras élastique, vapeur jusqu'au poing
			targets(10.0);
			side(ctx, cx + 6.5, cy + 2.2, cz + 3.5, cx, cy + 1.3, cz + 5.0);
			server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
			place();
			ctx.waitTicks(6);
			freeze(ctx);
			film(ctx, "8_jet_pistol", 2);
			ctx.getInput().pressKey(InputConstants.KEY_Z);
			ctx.waitTicks(3);
			film(ctx, "8_jet_pistol", 26);
			unfreeze(ctx);
			report("jet_pistol");

			// ---- désactivation : la peau et la vapeur s'estompent doucement
			side(ctx, cx - 3.2, cy + 1.5, cz + 3.4, cx, cy + 0.7, cz);
			place();
			ctx.waitTicks(6);
			freeze(ctx);
			film(ctx, "9_desactivation", 4);
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(3);
			film(ctx, "9_desactivation", 50);
			unfreeze(ctx);
			report("desactivation");

			// ---- un AUTRE joueur (peau Alex, bras fins) passe en Gear Second sous les yeux du joueur : rendu distant
			otherPlayer(ctx);
			TestCamera.active = false;
			TestCamera.hideHud = false;
			for (Map.Entry<String, Integer> e : FRAMES.entrySet()) {
				System.out.println("[Gear2Test] video " + e.getKey() + " : " + e.getValue() + " images");
			}
		}
	}

	/**
	 * Une prise du passage en Gear Second : forme de base, joueur à sa place, monde figé, 3 ticks au repos, touche B, puis
	 * 60 ticks filmés (2 s de transformation et 1 s de Gear Second) ; vérifications au milieu et à la fin.
	 */
	private static void passage(ClientGameTestContext ctx, String video, Runnable camera) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			if (GomuAbilities.gear(p) != GomuAbilities.BASE) {
				GomuAbilities.setGear((ServerLevel) p.level(), p, GomuAbilities.BASE);
			}
		});
		ctx.waitTicks(40);   // la vapeur du retour se dissipe
		camera.run();
		place();
		ctx.waitTicks(6);
		freeze(ctx);
		film(ctx, video, 3);
		ctx.getInput().pressKey(InputConstants.KEY_B);
		ctx.waitTicks(3);
		film(ctx, video, 20);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			boolean blocked = !GomuAbilities.cast(p, (ServerLevel) p.level(), 0);
			System.out.println("[Gear2Test] " + video + " : gear " + GomuAbilities.gear(p) + ", en transformation " + GomuAbilities.transforming(p)
					+ ", technique bloquee " + blocked);
		});
		film(ctx, video, 40);
		unfreeze(ctx);
		report(video);
	}

	// ================================================================== autre joueur

	/**
	 * Un faux joueur du serveur (peau Alex : bras fins), envoyé au client comme un vrai joueur, passe en Gear Second devant la
	 * caméra : tout ce que voit le joueur vient des paquets du serveur, comme en multijoueur.
	 */
	private static void otherPlayer(ClientGameTestContext ctx) {
		UUID alex = ctx.computeOnClient(mc -> alexId());
		FakePlayer[] fake = new FakePlayer[1];
		server.runOnServer(s -> {
			ServerPlayer real = player(s);
			ServerLevel level = (ServerLevel) real.level();
			FakePlayer f = FakePlayer.get(level, new GameProfile(alex, "Alex"));
			f.setAttached(ModAttachments.FRUIT, minepiece.noah.data.DevilFruit.GOMU_GOMU_NO_MI);
			f.setPos(cx + 3.0, cy, cz + 3.0);
			f.setYRot(180.0F);
			f.setYHeadRot(180.0F);
			f.yHeadRotO = 180.0F;
			f.yRotO = 180.0F;
			f.yBodyRot = 180.0F;
			f.yBodyRotO = 180.0F;
			real.connection.send(ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(f)));
			level.addNewPlayer(f);
			fake[0] = f;
		});
		ctx.waitTicks(20);
		side(ctx, cx - 1.8, cy + 1.6, cz - 0.6, cx + 3.0, cy + 0.7, cz + 3.0);
		freeze(ctx);
		film(ctx, "10_autre_joueur", 3);
		server.runOnServer(s -> GomuAbilities.setGear((ServerLevel) fake[0].level(), fake[0], GomuAbilities.SECOND));
		ctx.waitTicks(3);
		film(ctx, "10_autre_joueur", 56);
		unfreeze(ctx);
		server.runOnServer(s -> {
			ServerPlayer real = player(s);
			((ServerLevel) fake[0].level()).removePlayerImmediately(fake[0], Entity.RemovalReason.DISCARDED);
			real.connection.send(new ClientboundPlayerInfoRemovePacket(List.of(fake[0].getUUID())));
		});
		ctx.waitTicks(5);
	}

	/** Identifiant dont la peau par défaut est Alex (bras fins). */
	private static UUID alexId() {
		for (int i = 0; i < 20000; i++) {
			UUID u = UUID.nameUUIDFromBytes(("minepiece-gear2-test-" + i).getBytes());
			PlayerSkin skin = DefaultPlayerSkin.get(u);
			if (skin.body().texturePath().getPath().endsWith("/alex.png") && skin.model() == PlayerModelType.SLIM) {
				return u;
			}
		}
		return UUID.randomUUID();
	}

	// ================================================================== tournage

	private static void freeze(ClientGameTestContext ctx) {
		TestCamera.freezeWithWorld = true;
		server.runCommand("tick freeze");
		ctx.waitTicks(3);
	}

	private static void unfreeze(ClientGameTestContext ctx) {
		server.runCommand("tick unfreeze");
		TestCamera.freezeWithWorld = false;
		ctx.waitTicks(3);
	}

	/** Un tick de jeu (serveur puis client), puis SUB images à des instants intermédiaires. */
	private static void film(ClientGameTestContext ctx, String video, int ticks) {
		Path dir = OUT.resolve(video);
		for (int t = 0; t < ticks; t++) {
			server.runCommand("tick step 1");
			ctx.waitTicks(3);
			for (int k = 0; k < SUB; k++) {
				int n = FRAMES.merge(video, 1, Integer::sum) - 1;
				ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "f%05d", n)).withDeltaTicks(k / (float) SUB).withSize(VW, VH)
						.withDestinationDir(dir).disableCounterPrefix());
			}
		}
	}

	/** Caméra fixe (le joueur est dessiné). */
	private static void side(ClientGameTestContext ctx, double ex, double ey, double ez, double tx, double ty, double tz) {
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		TestCamera.lookAt(ex, ey, ez, tx, ty, tz);
		ctx.waitTicks(2);
	}

	/** Caméra du jeu (1re personne, 3e personne arrière ou avant). */
	private static void vanilla(ClientGameTestContext ctx, CameraType type) {
		TestCamera.active = false;
		ctx.runOnClient(mc -> mc.options.setCameraType(type));
		ctx.waitTicks(2);
	}

	/** Cibles immobiles à ces distances devant le joueur ; les anciennes sont retirées. */
	private static void targets(double... dists) {
		server.runOnServer(s -> {
			ServerLevel level = (ServerLevel) player(s).level();
			for (var e : level.getEntitiesOfClass(Entity.class, new AABB(cx - 40, cy - 10, cz - 40, cx + 40, cy + 30, cz + 50),
					e -> e instanceof LivingEntity && !(e instanceof net.minecraft.world.entity.player.Player))) {
				e.discard();
			}
		});
		for (double d : dists) {
			server.runCommand(String.format(Locale.ROOT,
					"summon minecraft:vindicator %.2f %.2f %.2f {NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[180f,0f],"
							+ "attributes:[{id:\"minecraft:max_health\",base:500}],Health:500f}", cx, cy, cz + d));
		}
	}

	private static void report(String name) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			StringBuilder sb = new StringBuilder("[Gear2Test] " + name + " : vie des cibles =");
			for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, new AABB(cx - 30, cy - 5, cz - 30, cx + 30, cy + 20, cz + 40),
					e -> !(e instanceof net.minecraft.world.entity.player.Player))) {
				sb.append(String.format(Locale.ROOT, " %.1f", e.getHealth()));
			}
			sb.append(String.format(Locale.ROOT, " | gear %d, vitesse %s, en z+%.1f", GomuAbilities.gear(p),
					p.hasEffect(net.minecraft.world.effect.MobEffects.SPEED), p.getZ() - cz));
			System.out.println(sb);
		});
	}

	/** Le joueur au point de départ, tourné vers le sud (les cibles). */
	private static void place() {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, 0.0F, true);
			p.setYHeadRot(0.0F);
			p.setDeltaMovement(0, 0, 0);
		});
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
