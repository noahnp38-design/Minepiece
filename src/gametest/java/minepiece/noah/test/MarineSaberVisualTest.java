package minepiece.noah.test;

import java.util.Locale;
import java.util.Set;

import minepiece.noah.item.ModItems;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Sabre des Marines refait sous Blockbench (tools/MakeMarineSaber.java) : mur de comparaison avec les autres sabres du mod,
 * tenu par le joueur (3e et 1re personne, barre d'action) et par les Marines.
 *   captures : build/run/clientGameTest/screenshots, préfixe ms_
 */
public class MarineSaberVisualTest implements FabricClientGameTest {
	private static final String TAG = "ms_test";

	@Override
	public void runTest(ClientGameTestContext ctx) {
		ctx.runOnClient(mc -> {
			mc.options.languageCode = "fr_fr";
			mc.getLanguageManager().setSelected("fr_fr");
			mc.reloadResourcePacks();
		});
		ctx.waitTicks(40);
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			ctx.setScreen(() -> null);
			ctx.getInput().resizeWindow(1600, 900);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule spawn_mobs false");
			BlockPos[] baseRef = new BlockPos[1];
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
				baseRef[0] = p.blockPosition();
			});
			BlockPos b = baseRef[0];
			// dalle et place libre
			server.runCommand(String.format("fill %d %d %d %d %d %d air", b.getX() - 9, b.getY(), b.getZ() - 8, b.getX() + 9, b.getY() + 8, b.getZ() + 10));
			server.runCommand(String.format("fill %d %d %d %d %d %d smooth_stone", b.getX() - 9, b.getY() - 1, b.getZ() - 8, b.getX() + 9, b.getY() - 1, b.getZ() + 10));

			// ---- mur : le sabre des Marines au milieu des autres sabres du mod
			server.runCommand(String.format("fill %d %d %d %d %d %d polished_blackstone", b.getX() - 7, b.getY(), b.getZ() + 9,
					b.getX() + 7, b.getY() + 5, b.getZ() + 9));
			String[][] wall = {
					{"minepiece:yoru", "Yoru"}, {"minepiece:marine_saber", "Sabre de la Marine"}, {"minepiece:wado_ichimonji", "Wado Ichimonji"},
					{"minepiece:shisui", "Shisui"}, {"minepiece:sandai_kitetsu", "Sandai Kitetsu"}, {"minepiece:yubashiri", "Yubashiri"}};
			for (int k = 0; k < wall.length; k++) {
				int col = k % 2, row = k / 2;
				double x = b.getX() + 0.5 + (col - 0.5) * 6.0, y = b.getY() + 4.2 - row * 1.35, z = b.getZ() + 8.4;
				summonDisplay(server, wall[k][0], x, y, z, k == 1 ? "aqua" : "gold", wall[k][1]);
			}
			// sabre forgé « Marine » (pièces de forge) en dessous, pour comparer aussi
			double fx = b.getX() + 0.5, fy = b.getY() + 0.55, fz = b.getZ() + 8.4;
			server.runCommand(String.format(Locale.ROOT,
					"summon item_display %.2f %.2f %.2f {item:{id:\"minepiece:sabre_forge\",count:1,components:{\"minepiece:forge_manche\":\"marine\","
							+ "\"minepiece:forge_garde\":\"marine\",\"minepiece:forge_lame\":\"marine\"}},item_display:\"none\",Rotation:[180f,0f],"
							+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[0.85f,0.85f,0.85f]}}",
					fx, fy, fz));
			label(server, fx, fy - 0.52, fz, "gold", "Sabre forgé Marine");
			look(server, b.getX() + 0.5, b.getY(), b.getZ() + 1.0, 0.0F, -12.0F);
			ctx.waitTicks(30);
			ctx.getInput().pressKey(o -> o.keyToggleGui);
			ctx.runOnClient(mc -> mc.options.fov().set(50));
			ctx.waitTicks(10);
			ctx.takeScreenshot("ms_mur_comparaison");
			ctx.runOnClient(mc -> mc.options.fov().set(25));
			look(server, b.getX() + 0.5 + 3.0, b.getY(), b.getZ() + 4.5, 0.0F, -26.0F);
			ctx.waitTicks(10);
			ctx.takeScreenshot("ms_mur_gros_plan");
			ctx.getInput().pressKey(o -> o.keyToggleGui);

			// ---- barre d'action : icônes côte à côte
			Item[] bar = {ModItems.MARINE_SABER, ModItems.YORU, ModItems.WADO_ICHIMONJI, ModItems.SHISUI, ModItems.SANDAI_KITETSU, ModItems.YUBASHIRI};
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				for (int i = 0; i < bar.length; i++) p.getInventory().setItem(i, new ItemStack(bar[i]));
				p.getInventory().setSelectedSlot(0);
			});
			look(server, b.getX() + 0.5, b.getY(), b.getZ() - 2.0, 0.0F, 5.0F);
			ctx.runOnClient(mc -> mc.options.fov().set(70));
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.waitTicks(15);
			ctx.takeScreenshot("ms_fp_barre");

			// ---- joueur : 3e personne face, trois-quarts, dos, coup ; puis Yoru en main pour comparer
			ctx.runOnClient(mc -> mc.options.fov().set(30));
			for (Item it : new Item[] {ModItems.MARINE_SABER, ModItems.WADO_ICHIMONJI}) {
				String n = it == ModItems.MARINE_SABER ? "ms_joueur" : "ms_joueur_wado";
				hold(server, it);
				ctx.getInput().pressKey(o -> o.keyToggleGui);
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
				ctx.waitTicks(10);
				ctx.takeScreenshot(n + "_face");
				ctx.runOnClient(mc -> mc.player.setYBodyRot(mc.player.getYRot() + 60.0F));
				ctx.waitTicks(1);
				ctx.takeScreenshot(n + "_trois_quarts");
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
				ctx.waitTicks(10);
				ctx.takeScreenshot(n + "_dos");
				ctx.getInput().pressMouse(0);
				ctx.waitTicks(2);
				ctx.takeScreenshot(n + "_coup");
				ctx.getInput().pressKey(o -> o.keyToggleGui);
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
				ctx.waitTicks(10);
				ctx.takeScreenshot(n + "_fp");
			}

			// ---- Marines armés du sabre
			server.runCommand("kill @e[type=item_display]");
			server.runCommand("kill @e[type=text_display]");
			for (int i = 0; i < 3; i++)
				server.runCommand(String.format(Locale.ROOT,
						"summon minepiece:marine %.2f %d %.2f {Rotation:[%df,0f],NoAI:1b,PersistenceRequired:1b,Tags:[\"%s\"]}",
						b.getX() + 0.5 + (i - 1) * 1.6, b.getY(), b.getZ() + 4.5, 180 + (i - 1) * 25, TAG));
			hold(server, ModItems.MARINE_SABER);
			look(server, b.getX() + 0.5, b.getY(), b.getZ() + 0.5, 0.0F, 8.0F);
			ctx.runOnClient(mc -> mc.options.fov().set(45));
			ctx.getInput().pressKey(o -> o.keyToggleGui);
			ctx.waitTicks(20);
			ctx.takeScreenshot("ms_marines_face");
			look(server, b.getX() + 3.2, b.getY(), b.getZ() + 3.0, 70.0F, 10.0F);
			ctx.runOnClient(mc -> mc.options.fov().set(35));
			ctx.waitTicks(10);
			ctx.takeScreenshot("ms_marines_profil");
			for (int k = 0; k < 2; k++) {
				server.runOnServer(s -> {
					for (Entity e : ((ServerLevel) player(s).level()).getAllEntities())
						if (e.entityTags().contains(TAG) && e instanceof Mob m)
							m.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				});
				ctx.waitTicks(k == 0 ? 3 : 2);
				ctx.takeScreenshot("ms_marines_attaque_" + k);
				ctx.waitTicks(12);
			}
			ctx.getInput().pressKey(o -> o.keyToggleGui);
		}
	}

	private static void summonDisplay(TestServerContext server, String id, double x, double y, double z, String color, String name) {
		server.runCommand(String.format(Locale.ROOT,
				"summon item_display %.2f %.2f %.2f {item:{id:\"%s\",count:1},item_display:\"none\",Rotation:[180f,0f],"
						+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[0.85f,0.85f,0.85f]}}",
				x, y, z, id));
		label(server, x, y - 0.52, z, color, name);
	}

	private static void label(TestServerContext server, double x, double y, double z, String color, String text) {
		server.runCommand(String.format(Locale.ROOT,
				"summon text_display %.2f %.2f %.2f {text:{text:\"%s\",color:\"%s\"},Rotation:[180f,0f],background:0,"
						+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[0.7f,0.7f,0.7f]}}",
				x, y, z, text, color));
	}

	private static void hold(TestServerContext server, Item item) {
		server.runOnServer(s -> player(s).setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item)));
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void look(TestServerContext server, double x, double y, double z, float yaw, float pitch) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), x, y, z, Set.of(), yaw, pitch, true);
		});
	}
}
