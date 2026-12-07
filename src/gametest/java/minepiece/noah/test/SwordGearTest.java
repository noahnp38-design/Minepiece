package minepiece.noah.test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.client.sword.SwordGearScreen;
import minepiece.noah.data.CombatStyle;
import minepiece.noah.data.Faction;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.data.PlayerProfile;
import minepiece.noah.data.Race;
import minepiece.noah.item.ModItems;
import minepiece.noah.sword.SwordData;
import minepiece.noah.sword.SwordGear;
import minepiece.noah.sword.SwordStyle;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Équipement de l'épéiste en jeu (vraies images) :
 *  - 1, 2 puis 3 sabres au fourreau (Wado, Kitetsu, Shusui) : côté gauche, 3/4 avant, dos, face, gros plan de la hanche ;
 *  - autres fourreaux (Enma, Yubashiri, Kikoku), Yoru dans le dos, plastron de fer, accroupi ;
 *  - dégainage et rangement image par image (monde figé, /tick step 1) : Ittoryu, Santoryu (vraie touche G) ;
 *  - sabres sortis : Nitoryu de face, Santoryu (sabre dans la bouche), 1re personne ;
 *  - inventaire (bouton « Sabres » cliqué à la souris) et fenêtre d'équipement ;
 *  - règles : Yoru + Wado refusent le Nitoryu, seconde main occupée refuse le Nitoryu, durées des états.
 * Images dans SWORD_GEAR_DIR (par défaut sword_gear, dans build/run/clientGameTest) ; vérifications dans le log ([SwordTest]).
 */
public class SwordGearTest implements FabricClientGameTest {
	private static final int OFFSET = 5200, W = 1280, H = 720;
	private static final Path OUT = Path.of(System.getenv().getOrDefault("SWORD_GEAR_DIR", "sword_gear"));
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
			server.runCommand("effect give @a resistance infinite 4 true");
			server.runCommand("effect give @a saturation infinite 20 true");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				int x = p.getBlockX() + OFFSET, z = p.getBlockZ();
				for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) level.getChunk((x >> 4) + dx, (z >> 4) + dz);
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				for (int dx = -12; dx <= 12; dx++)
					for (int dz = -12; dz <= 12; dz++) {
						for (int dy = 0; dy < 12; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), 2);
						for (int dy = -2; dy < 0; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
					}
				for (int dx = -12; dx <= 12; dx++) for (int dy = 0; dy < 6; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + 12),
						Blocks.STONE_BRICKS.defaultBlockState(), 2);
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				p.setAttached(ModAttachments.PROFILE, new PlayerProfile(Race.HUMAN, Faction.PIRATE, CombatStyle.SWORDSMAN));
			});
			server.runCommand("sabres apprendre tout @p");
			place();
			ctx.waitTicks(20);
			ctx.runOnClient(mc -> {
				mc.options.fov().set(60);
				mc.options.fovEffectScale().set(0.0);
			});
			ctx.getInput().resizeWindow(W, H);
			TestCamera.hideHud = true;

			// ---------------------------------------------------------------- au fourreau : 1, 2, 3 sabres
			equip(ModItems.WADO_ICHIMONJI);
			views(ctx, "1_un_sabre");
			equip(ModItems.WADO_ICHIMONJI, ModItems.SANDAI_KITETSU);
			views(ctx, "2_deux_sabres");
			equip(ModItems.WADO_ICHIMONJI, ModItems.SANDAI_KITETSU, ModItems.SHISUI);
			views(ctx, "3_trois_sabres");
			cam(ctx, cx + 1.25, cy + 1.0, cz + 0.35, cx + 0.15, cy + 0.8, cz - 0.05);
			shot(ctx, "3_trois_sabres_hanche");

			equip(ModItems.ENMA, ModItems.YUBASHIRI, ModItems.KIKOKU);
			cam(ctx, cx + 2.6, cy + 1.1, cz + 0.2, cx, cy + 0.85, cz);
			shot(ctx, "4_enma_yubashiri_kikoku_gauche");
			cam(ctx, cx + 1.9, cy + 1.3, cz + 1.9, cx, cy + 0.85, cz);
			shot(ctx, "4_enma_yubashiri_kikoku_trois_quarts");

			equip(ModItems.YORU);
			cam(ctx, cx + 0.8, cy + 1.5, cz - 2.8, cx, cy + 1.0, cz);
			shot(ctx, "5_yoru_dos");
			cam(ctx, cx + 2.2, cy + 1.4, cz + 1.6, cx, cy + 1.0, cz);
			shot(ctx, "5_yoru_trois_quarts");

			// plastron de fer : la ceinture et les fourreaux passent par-dessus
			equip(ModItems.WADO_ICHIMONJI, ModItems.SANDAI_KITETSU, ModItems.SHISUI);
			server.runOnServer(s -> player(s).setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE)));
			server.runOnServer(s -> player(s).setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS)));
			cam(ctx, cx + 2.4, cy + 1.2, cz + 1.0, cx, cy + 0.85, cz);
			shot(ctx, "6_armure_gauche");
			server.runOnServer(s -> {
				player(s).setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
				player(s).setItemSlot(EquipmentSlot.LEGS, ItemStack.EMPTY);
			});
			// accroupi : la ceinture suit le bassin
			ctx.getInput().holdKey(o -> o.keyShift);
			ctx.waitTicks(6);
			cam(ctx, cx + 2.6, cy + 1.0, cz + 0.4, cx, cy + 0.7, cz);
			shot(ctx, "6_accroupi_gauche");
			ctx.getInput().releaseKey(o -> o.keyShift);
			ctx.waitTicks(6);

			// ---------------------------------------------------------------- règles
			rules(ctx);

			// ---------------------------------------------------------------- Ittoryu : dégainage / rangement
			equip(ModItems.WADO_ICHIMONJI);
			select(SwordStyle.ITTORYU);
			sequence(ctx, "7_ittoryu_degainage", 16, 2, cx + 2.0, cy + 1.3, cz + 2.2);
			cam(ctx, cx + 0.3, cy + 1.4, cz + 2.8, cx, cy + 1.0, cz);
			shot(ctx, "7_ittoryu_sorti_face");
			sequence(ctx, "8_ittoryu_rangement", 18, 2, cx + 2.0, cy + 1.3, cz + 2.2);

			// ---------------------------------------------------------------- Nitoryu sorti
			equip(ModItems.WADO_ICHIMONJI, ModItems.SANDAI_KITETSU);
			select(SwordStyle.NITORYU);
			sequence(ctx, "9_nitoryu_degainage", 22, 3, cx + 2.0, cy + 1.3, cz + 2.2);
			cam(ctx, cx + 0.3, cy + 1.4, cz + 2.8, cx, cy + 1.0, cz);
			shot(ctx, "9_nitoryu_sorti_face");
			firstPerson(ctx, "9_nitoryu_1re_personne");
			sequence(ctx, "10_nitoryu_rangement", 24, 3, cx + 2.0, cy + 1.3, cz + 2.2);

			// ---------------------------------------------------------------- Santoryu : dégainage, sabre dans la bouche, rangement
			equip(ModItems.WADO_ICHIMONJI, ModItems.SANDAI_KITETSU, ModItems.SHISUI);
			select(SwordStyle.SANTORYU);
			sequence(ctx, "11_santoryu_degainage", 32, 3, cx + 2.0, cy + 1.3, cz + 2.2);
			cam(ctx, cx + 0.3, cy + 1.4, cz + 2.9, cx, cy + 1.0, cz);
			shot(ctx, "11_santoryu_sorti_face");
			cam(ctx, cx + 0.55, cy + 1.75, cz + 1.05, cx, cy + 1.55, cz);
			shot(ctx, "11_santoryu_bouche_gros_plan");
			cam(ctx, cx + 2.8, cy + 1.4, cz + 0.2, cx, cy + 1.1, cz);
			shot(ctx, "11_santoryu_sorti_gauche");
			firstPerson(ctx, "11_santoryu_1re_personne");
			sequence(ctx, "12_santoryu_rangement", 36, 3, cx + 2.0, cy + 1.3, cz + 2.2);

			// ---------------------------------------------------------------- Yoru (dans le dos)
			equip(ModItems.YORU);
			select(SwordStyle.ITTORYU);
			sequence(ctx, "13_yoru_degainage", 16, 2, cx + 2.4, cy + 1.4, cz - 1.6);

			// ---------------------------------------------------------------- inventaire et fenêtre d'équipement
			server.runOnServer(s -> SwordGear.sheatheNow(player(s)));
			equip(ModItems.WADO_ICHIMONJI, ModItems.SANDAI_KITETSU, ModItems.SHISUI);
			menu(ctx);
			TestCamera.active = false;
			TestCamera.hideHud = false;
		}
	}

	// ================================================================== scènes

	/** Quatre vues fixes du joueur immobile. */
	private static void views(ClientGameTestContext ctx, String name) {
		place();
		cam(ctx, cx + 2.0, cy + 1.0, cz - 0.1, cx, cy + 0.8, cz - 0.1);
		shot(ctx, name + "_gauche");
		cam(ctx, cx + 1.45, cy + 1.2, cz + 1.45, cx, cy + 0.85, cz);
		shot(ctx, name + "_trois_quarts");
		cam(ctx, cx + 0.5, cy + 1.2, cz - 2.1, cx, cy + 0.85, cz);
		shot(ctx, name + "_dos");
		cam(ctx, cx + 0.2, cy + 1.2, cz + 2.1, cx, cy + 0.85, cz);
		shot(ctx, name + "_face");
	}

	/**
	 * Dégainage (sabres rangés) ou rangement (sabres sortis) déclenché par la vraie touche G, monde figé, une image tous les
	 * every ticks ; l'état du serveur est noté à chaque tick (durées vérifiées dans le log).
	 */
	private static void sequence(ClientGameTestContext ctx, String name, int ticks, int every, double ex, double ey, double ez) {
		place();
		ctx.waitTicks(4);
		cam(ctx, ex, ey, ez, cx, cy + 1.0, cz);
		freeze(ctx);
		shot(ctx, name + "/t00");
		ctx.getInput().pressKey(InputConstants.KEY_G);
		ctx.waitTicks(3);
		StringBuilder states = new StringBuilder(" style " + server.computeOnServer(s -> String.valueOf(SwordGear.draw(player(s)).style())) + " :");
		String last = "";
		for (int t = 1; t <= ticks; t++) {
			server.runCommand("tick step 1");
			ctx.waitTicks(3);
			String st = server.computeOnServer(s -> SwordGear.state(player(s)).name());
			if (!st.equals(last)) states.append(' ').append(t).append(':').append(st);
			last = st;
			if (t % every == 0 || t == ticks) shot(ctx, String.format(Locale.ROOT, "%s/t%02d", name, t));
		}
		unfreeze(ctx);
		System.out.println("[SwordTest] " + name + " :" + states);
	}

	private static void firstPerson(ClientGameTestContext ctx, String name) {
		TestCamera.active = false;
		TestCamera.hideHud = false;
		ctx.runOnClient(mc -> {
			mc.options.setCameraType(CameraType.FIRST_PERSON);
		});
		ctx.waitTicks(8);
		shot(ctx, name);
		TestCamera.hideHud = true;
	}

	/** Règles du serveur : style refusé par un sabre « seul », seconde main occupée, styles non appris. */
	private static void rules(ClientGameTestContext ctx) {
		equip(ModItems.YORU, ModItems.WADO_ICHIMONJI);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			boolean nito = SwordGear.startDraw(p, SwordStyle.NITORYU, false);
			System.out.println("[SwordTest] Yoru + Wado, Nitoryu accepte : " + nito + " (attendu false) ; style actif : " + SwordGear.activeStyle(p));
			SwordGear.sheatheNow(p);
		});
		equip(ModItems.WADO_ICHIMONJI, ModItems.SANDAI_KITETSU);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
			boolean nito = SwordGear.startDraw(p, SwordStyle.NITORYU, false);
			System.out.println("[SwordTest] bouclier en seconde main, Nitoryu accepte : " + nito + " (attendu false)");
			SwordGear.sheatheNow(p);
			p.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
			// trois sabres équipés mais Santoryu non appris : jamais de Santoryu
			SwordGear.setMastery(p, SwordData.Mastery.NONE);
			SwordGear.setSlots(p, SwordData.Slots.of(List.of(new ItemStack(ModItems.WADO_ICHIMONJI), new ItemStack(ModItems.SANDAI_KITETSU),
					new ItemStack(ModItems.SHISUI))));
			System.out.println("[SwordTest] 3 sabres, rien appris : style actif " + SwordGear.activeStyle(p) + " (attendu ITTORYU)");
			boolean santo = SwordGear.startDraw(p, SwordStyle.SANTORYU, false);
			System.out.println("[SwordTest] 3 sabres, rien appris, Santoryu accepte : " + santo + " (attendu false)");
			SwordGear.sheatheNow(p);
		});
		server.runCommand("sabres apprendre tout @p");
		ctx.waitTicks(4);
	}

	/** Inventaire : clic sur le bouton « Sabres » ; puis la fenêtre (aperçu tourné par la souris, choix du style). */
	private static void menu(ClientGameTestContext ctx) {
		place();
		TestCamera.active = false;
		TestCamera.hideHud = false;
		ctx.runOnClient(mc -> {
			mc.options.setCameraType(CameraType.FIRST_PERSON);
		});
		ctx.setScreen(() -> new InventoryScreen(net.minecraft.client.Minecraft.getInstance().player));
		ctx.waitTicks(10);
		shot(ctx, "14_inventaire_bouton");
		double[] at = ctx.computeOnClient(mc -> {
			for (AbstractWidget w : Screens.getWidgets(mc.gui.screen())) {
				if (w.getMessage().getString().equals("Sabres") || w.getMessage().getString().equals("Swords")) {
					double k = mc.getWindow().getGuiScale();
					return new double[] {(w.getX() + w.getWidth() / 2.0) * k, (w.getY() + w.getHeight() / 2.0) * k};
				}
			}
			return null;
		});
		System.out.println("[SwordTest] bouton Sabres trouvé : " + (at != null));
		if (at != null) {
			ctx.getInput().setCursorPos(at[0], at[1]);
			ctx.waitTicks(2);
			ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		}
		ctx.waitTicks(15);
		boolean open = ctx.computeOnClient(mc -> mc.gui.screen() instanceof SwordGearScreen);
		System.out.println("[SwordTest] fenêtre d'équipement ouverte par le bouton : " + open);
		if (!open) {
			server.runCommand("sabres");
			ctx.waitTicks(15);
		}
		ctx.getInput().setCursorPos(5, 5);
		ctx.waitTicks(4);
		shot(ctx, "15_fenetre_equipement");
		// souris sur l'onglet Nitoryu (clic : style choisi), puis sur l'aperçu (il tourne)
		double[] tab = ctx.computeOnClient(mc -> {
			SwordGearScreen sc = (SwordGearScreen) mc.gui.screen();
			double k = mc.getWindow().getGuiScale();
			int left = (sc.width - 214) / 2, top = (sc.height - 206) / 2;
			return new double[] {(left + 58 + 23) * k, (top + 105 + 6) * k, (left + 48 + 20) * k, (top + 60) * k};
		});
		ctx.getInput().setCursorPos(tab[0], tab[1]);
		ctx.waitTicks(3);
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTicks(6);
		shot(ctx, "15_fenetre_onglet_nitoryu");
		System.out.println("[SwordTest] style choisi apres clic : " + server.computeOnServer(s -> SwordGear.mastery(player(s)).selected())
				+ " (attendu 1 = Nitoryu)");
		ctx.getInput().setCursorPos(tab[2], tab[3]);
		ctx.waitTicks(4);
		shot(ctx, "15_fenetre_apercu_tourne");
		ctx.setScreen(() -> null);
		ctx.waitTicks(4);
	}

	// ================================================================== outils

	private static void equip(Item... items) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			SwordGear.sheatheNow(p);
			List<ItemStack> l = new ArrayList<>();
			for (Item i : items) l.add(new ItemStack(i));
			SwordGear.setSlots(p, SwordData.Slots.of(l));
		});
	}

	private static void select(SwordStyle style) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			SwordGear.setMastery(p, SwordGear.mastery(p).select(style));
			System.out.println("[SwordTest] choix " + style + " : style actif " + SwordGear.activeStyle(p)
					+ ", sabreur " + SwordGear.isSwordsman(p) + ", maîtrise " + SwordGear.mastery(p));
		});
	}

	private static void cam(ClientGameTestContext ctx, double ex, double ey, double ez, double tx, double ty, double tz) {
		ctx.runOnClient(mc -> {
			mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		});
		TestCamera.hideHud = true;
		TestCamera.lookAt(ex, ey, ez, tx, ty, tz);
		ctx.waitTicks(3);
	}

	private static void shot(ClientGameTestContext ctx, String name) {
		Path file = OUT.resolve(name);
		ctx.takeScreenshot(TestScreenshotOptions.of(file.getFileName().toString()).withSize(W, H).withDeltaTicks(0.0F)
				.withDestinationDir(file.getParent() == null ? OUT : file.getParent()).disableCounterPrefix());
	}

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

	/** Le joueur au point de départ, tourné vers le sud, immobile. */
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
