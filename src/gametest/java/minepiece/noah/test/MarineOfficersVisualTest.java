package minepiece.noah.test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import minepiece.noah.entity.MarineEntity;
import minepiece.noah.entity.MarineOfficerEntity;
import minepiece.noah.entity.ModEntities;
import minepiece.noah.item.ModItems;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;

/**
 * Officiers de la Marine (MarineOfficerEntity) : lieutenant, commandant, capitaine, trois tenues chacun.
 * - rangée des 9 tenues de face, gros plans de face et de dos (manteau « 正義 ») par grade, trois-quarts, coups d'épée ;
 * - un commandant qui marche (le manteau se soulève) ;
 * - patrouilles naturelles : part menée par un lieutenant (une sur MarineEntity.LIEUTENANT_CHANCE attendue), capture d'une
 *   patrouille avec son lieutenant ;
 * - les trois épées d'officier à côté du sabre des Marines, les trois œufs d'apparition ; inventaire avec infobulles ;
 *   sabre de capitaine en main à la 1re personne.
 * Vérifications : lignes "[OFFICIERS] ...". Captures : build/run/clientGameTest/screenshots, préfixe of_.
 */
public class MarineOfficersVisualTest implements FabricClientGameTest {
	private static final String TAG = "of_test";

	@Override
	public void runTest(ClientGameTestContext ctx) {
		ctx.runOnClient(mc -> {
			mc.options.languageCode = "fr_fr";
			mc.getLanguageManager().setSelected("fr_fr");
			mc.reloadResourcePacks();
		});
		ctx.waitTicks(40);
		// monde plat sans structures : pas de village ni de villageois dans les vues
		try (TestSingleplayerContext sp = ctx.worldBuilder().adjustSettings(st -> st.setGenerateStructures(false)).create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			ctx.setScreen(() -> null);
			ctx.getInput().resizeWindow(1600, 900);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule advance_weather false");
			server.runCommand("gamerule spawn_mobs false");
			BlockPos[] baseRef = new BlockPos[1];
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.setGameMode(GameType.CREATIVE);
				baseRef[0] = p.blockPosition();
			});
			BlockPos b = baseRef[0];
			tidy(server);
			server.runCommand(String.format("fill %d %d %d %d %d %d air", b.getX() - 12, b.getY(), b.getZ() - 8, b.getX() + 12, b.getY() + 8, b.getZ() + 14));
			server.runCommand(String.format("fill %d %d %d %d %d %d smooth_stone", b.getX() - 12, b.getY() - 1, b.getZ() - 8, b.getX() + 12, b.getY() - 1, b.getZ() + 14));

			// ---- statistiques et rangée des 9 tenues
			server.runOnServer(s -> {
				for (MarineOfficerEntity.Rank r : MarineOfficerEntity.Rank.values()) {
					MarineOfficerEntity o = ModEntities.officerType(r).create(level(s), EntitySpawnReason.COMMAND);
					System.out.println("[OFFICIERS] " + r.id + " : nom « " + o.getName().getString() + " », PV " + o.getMaxHealth()
							+ ", attaque " + o.getAttributeValue(Attributes.ATTACK_DAMAGE) + ", armure " + o.getAttributeValue(Attributes.ARMOR)
							+ ", épée « " + o.getItemBySlot(EquipmentSlot.MAINHAND).getHoverName().getString() + " », tenues " + r.variants);
					o.discard();
				}
			});
			double z = b.getZ() + 6.5;
			for (MarineOfficerEntity.Rank r : MarineOfficerEntity.Rank.values()) {
				for (int v = 0; v < r.variants; v++) {
					double x = b.getX() + 0.5 + (r.ordinal() - 1) * 4.6 + (v - 1) * 1.35;
					spawn(server, r, v, x, b.getY(), z, 180.0F);
				}
			}
			TestCamera.hideHud = true;
			server.runCommand("gamemode spectator @a");
			ctx.runOnClient(mc -> {
				mc.options.fov().set(60);
				mc.options.setCameraType(CameraType.FIRST_PERSON);
			});
			tidy(server);
			cam(ctx, b, 0.5, 1.7, -4.0, 0.5, 1.0, 6.5);
			ctx.waitTicks(30);
			ctx.takeScreenshot("of_rangee_face");
			cam(ctx, b, 0.5, 2.6, 15.5, 0.5, 1.0, 6.5);
			ctx.waitTicks(10);
			ctx.takeScreenshot("of_rangee_dos");

			// ---- gros plans par grade : face, dos, trois-quarts
			ctx.runOnClient(mc -> mc.options.fov().set(40));
			for (MarineOfficerEntity.Rank r : MarineOfficerEntity.Rank.values()) {
				double cx = 0.5 + (r.ordinal() - 1) * 4.6;
				tidy(server);
				cam(ctx, b, cx, 1.55, 1.6, cx, 1.05, 6.5);
				ctx.waitTicks(10);
				ctx.takeScreenshot("of_" + r.id + "_face");
				cam(ctx, b, cx, 1.9, 11.6, cx, 1.05, 6.5);
				ctx.waitTicks(10);
				ctx.takeScreenshot("of_" + r.id + "_dos");
				cam(ctx, b, cx - 3.6, 1.6, 3.0, cx, 1.05, 6.5);
				ctx.waitTicks(10);
				ctx.takeScreenshot("of_" + r.id + "_trois_quarts");
			}

			// ---- coups d'épée (capitaines puis lieutenants)
			for (MarineOfficerEntity.Rank r : new MarineOfficerEntity.Rank[] {MarineOfficerEntity.Rank.CAPTAIN, MarineOfficerEntity.Rank.LIEUTENANT}) {
				double cx = 0.5 + (r.ordinal() - 1) * 4.6;
				cam(ctx, b, cx + 1.2, 1.5, 2.4, cx, 1.1, 6.5);
				ctx.waitTicks(5);
				server.runOnServer(s -> {
					for (MarineOfficerEntity o : officers(s)) {
						if (o.rank() == r) o.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
					}
				});
				ctx.waitTicks(3);
				ctx.takeScreenshot("of_" + r.id + "_attaque");
				ctx.waitTicks(15);
			}
			clear(server);

			// ---- un commandant qui marche : le manteau se soulève
			server.runOnServer(s -> {
				MarineOfficerEntity o = ModEntities.officerType(MarineOfficerEntity.Rank.COMMANDER).create(level(s), EntitySpawnReason.COMMAND);
				o.setVariant(0);
				o.snapTo(b.getX() + 6.5, b.getY(), b.getZ() + 4.5, 90.0F, 0.0F);
				o.setPersistenceRequired();
				o.addTag(TAG);
				level(s).addFreshEntity(o);
			});
			for (int k = 0; k < 30; k++) {
				server.runOnServer(s -> {
					for (MarineOfficerEntity o : officers(s)) o.getNavigation().moveTo(b.getX() - 8.5, b.getY(), b.getZ() + 4.5, 1.0);
				});
				ctx.waitTicks(1);
			}
			tidy(server);
			server.runCommand("tick freeze");
			ctx.waitTicks(2);
			AtomicReference<double[]> walker = new AtomicReference<>();
			server.runOnServer(s -> {
				for (MarineOfficerEntity o : officers(s)) walker.set(new double[] {o.getX(), o.getZ()});
			});
			double wx = walker.get()[0], wz = walker.get()[1];
			System.out.println("[OFFICIERS] commandant en marche figé en x=" + String.format(Locale.ROOT, "%.1f", wx - b.getX()));
			TestCamera.lookAt(wx, b.getY() + 1.4, wz + 4.4, wx, b.getY() + 1.0, wz);
			ctx.waitTicks(4);
			ctx.takeScreenshot("of_commandant_marche_profil");
			TestCamera.lookAt(wx + 3.6, b.getY() + 2.0, wz + 2.4, wx, b.getY() + 1.0, wz);
			ctx.waitTicks(4);
			ctx.takeScreenshot("of_commandant_marche_dos");
			server.runCommand("tick unfreeze");
			clear(server);

			// ---- patrouilles naturelles : combien sont menées par un lieutenant
			int patrols = 30;
			int[] led = new int[1];
			int[] total = new int[2];
			for (int k = 0; k < patrols; k++) {
				int kk = k;
				server.runOnServer(s -> {
					ServerLevel level = level(s);
					double px = b.getX() + 0.5 - 8.0 + (kk % 6) * 3.2, pz = b.getZ() - 4.0 + (kk / 6) * 3.0;
					MarineEntity m = ModEntities.MARINE.create(level, EntitySpawnReason.NATURAL);
					m.snapTo(px, b.getY(), pz, 180.0F, 0.0F);
					m.finalizeSpawn(level, level.getCurrentDifficultyAt(m.blockPosition()), EntitySpawnReason.NATURAL, null);
					level.addFreshEntityWithPassengers(m);
					List<MarineEntity> group = level.getEntitiesOfClass(MarineEntity.class, new AABB(px - 4, b.getY() - 2, pz - 4, px + 4, b.getY() + 3, pz + 4),
							e -> !e.entityTags().contains("of_compte"));
					boolean lt = false;
					for (MarineEntity e : group) {
						e.addTag("of_compte");
						if (e instanceof MarineOfficerEntity o && o.rank() == MarineOfficerEntity.Rank.LIEUTENANT) lt = true;
					}
					total[0] += group.size();
					if (lt) led[0]++;
					for (MarineEntity e : group) e.discard();
				});
			}
			System.out.println("[OFFICIERS] patrouilles : " + led[0] + " sur " + patrols + " menées par un lieutenant (attendu ~1 sur "
					+ MarineEntity.LIEUTENANT_CHANCE + "), " + total[0] + " Marines au total");

			// une patrouille menée par un lieutenant, figée pour la capture
			Map<String, Integer> found = new LinkedHashMap<>();
			for (int tries = 0; tries < 30 && found.isEmpty(); tries++) {
				server.runOnServer(s -> {
					ServerLevel level = level(s);
					double px = b.getX() + 0.5, pz = b.getZ() + 6.5;
					MarineEntity m = ModEntities.MARINE.create(level, EntitySpawnReason.NATURAL);
					m.snapTo(px, b.getY(), pz, 180.0F, 0.0F);
					m.finalizeSpawn(level, level.getCurrentDifficultyAt(m.blockPosition()), EntitySpawnReason.NATURAL, null);
					level.addFreshEntityWithPassengers(m);
					List<MarineEntity> group = level.getEntitiesOfClass(MarineEntity.class, new AABB(px - 5, b.getY() - 2, pz - 5, px + 5, b.getY() + 3, pz + 5));
					boolean lt = group.stream().anyMatch(e -> e instanceof MarineOfficerEntity);
					if (!lt) {
						group.forEach(MarineEntity::discard);
						return;
					}
					for (MarineEntity e : group) {
						e.setNoAi(true);
						e.addTag(TAG);
						e.setYRot(180.0F);
						e.setYHeadRot(180.0F);
						e.setYBodyRot(180.0F);
						found.merge(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath(), 1, Integer::sum);
					}
				});
			}
			System.out.println("[OFFICIERS] patrouille capturée : " + found);
			ctx.runOnClient(mc -> mc.options.fov().set(55));
			tidy(server);
			cam(ctx, b, 0.5, 2.6, 0.5, 0.5, 0.8, 6.5);
			ctx.waitTicks(15);
			ctx.takeScreenshot("of_patrouille_lieutenant");
			clear(server);

			// ---- épées d'officier à côté du sabre des Marines, œufs d'apparition
			server.runCommand(String.format("fill %d %d %d %d %d %d polished_blackstone", b.getX() - 7, b.getY(), b.getZ() + 10,
					b.getX() + 7, b.getY() + 5, b.getZ() + 10));
			String[][] wall = {
					{"minepiece:marine_saber", "Sabre de la Marine", "gray"}, {"minepiece:sabre_lieutenant", "Sabre de lieutenant", "aqua"},
					{"minepiece:rapiere_commandant", "Rapière de commandant", "aqua"}, {"minepiece:sabre_capitaine", "Sabre de capitaine", "gold"}};
			for (int k = 0; k < wall.length; k++) {
				double x = b.getX() + 0.5 + (1.5 - k) * 3.2, y = b.getY() + 3.6, wz2 = b.getZ() + 9.4;   // vu de face : de gauche à droite
				display(server, wall[k][0], x, y, wz2, 1.1F);
				label(server, x, y - 0.75, wz2, wall[k][2], wall[k][1]);
			}
			String[][] eggs = {{"minepiece:lieutenant_marine_spawn_egg", "Lieutenant"}, {"minepiece:commandant_marine_spawn_egg", "Commandant"},
					{"minepiece:capitaine_marine_spawn_egg", "Capitaine"}, {"minepiece:marine_spawn_egg", "Marine"}};
			for (int k = 0; k < eggs.length; k++) {
				double x = b.getX() + 0.5 + (1.5 - k) * 2.4, y = b.getY() + 1.2, wz2 = b.getZ() + 9.4;
				display(server, eggs[k][0], x, y, wz2, 0.9F);
				label(server, x, y - 0.62, wz2, k < 3 ? "white" : "gray", eggs[k][1]);
			}
			ctx.runOnClient(mc -> mc.options.fov().set(50));
			tidy(server);
			cam(ctx, b, 0.5, 2.6, 1.8, 0.5, 2.5, 9.4);
			ctx.waitTicks(20);
			ctx.takeScreenshot("of_epees_et_oeufs");
			ctx.runOnClient(mc -> mc.options.fov().set(30));
			cam(ctx, b, 0.5, 3.6, 4.2, 0.5, 3.5, 9.4);
			ctx.waitTicks(10);
			ctx.takeScreenshot("of_epees_gros_plan");
			cam(ctx, b, 0.5, 1.2, 4.6, 0.5, 1.1, 9.4);
			ctx.waitTicks(10);
			ctx.takeScreenshot("of_oeufs_gros_plan");
			TestCamera.active = false;
			TestCamera.hideHud = false;

			// ---- inventaire : œufs et épées, infobulles
			Item[] items = {ModItems.LIEUTENANT_MARINE_SPAWN_EGG, ModItems.COMMANDANT_MARINE_SPAWN_EGG, ModItems.CAPITAINE_MARINE_SPAWN_EGG,
					ModItems.SABRE_LIEUTENANT, ModItems.RAPIERE_COMMANDANT, ModItems.SABRE_CAPITAINE, ModItems.MARINE_SABER};
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.setGameMode(GameType.SURVIVAL);
				p.getInventory().clearContent();
				for (int i = 0; i < items.length; i++) p.getInventory().setItem(i, new ItemStack(items[i]));
				p.getInventory().setSelectedSlot(5);
				p.teleportTo(level(s), b.getX() + 0.5, b.getY(), b.getZ() + 3.0, Set.of(), 0.0F, 10.0F, true);
			});
			ctx.waitTicks(5);
			ctx.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(5));
			ctx.waitTicks(15);
			ctx.takeScreenshot("of_fp_sabre_capitaine");
			ctx.getInput().pressKey(o -> o.keyInventory);
			ctx.waitTicks(10);
			for (int slot : new int[] {0, 2, 5}) {
				AtomicReference<double[]> pos = new AtomicReference<>();
				ctx.runOnClient(mc -> {
					double scale = mc.getWindow().getGuiScale();
					int left = (mc.getWindow().getGuiScaledWidth() - 176) / 2, top = (mc.getWindow().getGuiScaledHeight() - 166) / 2;
					pos.set(new double[] {(left + 8 + slot * 18 + 8) * scale, (top + 142 + 8) * scale});
				});
				ctx.getInput().setCursorPos(pos.get()[0], pos.get()[1]);
				ctx.waitTicks(5);
				ctx.takeScreenshot("of_inventaire_" + slot);
			}
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
		}
	}

	// ------------------------------------------------------------------ outils

	private static void spawn(TestServerContext server, MarineOfficerEntity.Rank r, int v, double x, int y, double z, float yaw) {
		server.runOnServer(s -> {
			MarineOfficerEntity o = ModEntities.officerType(r).create(level(s), EntitySpawnReason.COMMAND);
			o.setVariant(v);
			o.snapTo(x, y, z, yaw, 0.0F);
			o.setYHeadRot(yaw);
			o.setYBodyRot(yaw);
			o.setNoAi(true);
			o.setPersistenceRequired();
			o.addTag(TAG);
			level(s).addFreshEntity(o);
		});
	}

	/** Retire les entités du test sans les tuer (pas de fumée de mort dans les vues suivantes). */
	private static void clear(TestServerContext server) {
		server.runOnServer(s -> {
			List<net.minecraft.world.entity.Entity> l = new ArrayList<>();
			for (var e : level(s).getAllEntities()) if (e.entityTags().contains(TAG)) l.add(e);
			l.forEach(net.minecraft.world.entity.Entity::discard);
		});
	}

	/** Retire ce qui n'est pas du test (villageois du village voisin, objets au sol…). */
	private static void tidy(TestServerContext server) {
		server.runOnServer(s -> {
			List<net.minecraft.world.entity.Entity> l = new ArrayList<>();
			for (var e : level(s).getAllEntities()) if (!(e instanceof ServerPlayer) && !e.entityTags().contains(TAG)) l.add(e);
			l.forEach(net.minecraft.world.entity.Entity::discard);
		});
	}

	private static List<MarineOfficerEntity> officers(MinecraftServer s) {
		List<MarineOfficerEntity> l = new ArrayList<>();
		for (var e : level(s).getAllEntities()) {
			if (e instanceof MarineOfficerEntity o && o.entityTags().contains(TAG)) l.add(o);
		}
		return l;
	}

	private static void cam(ClientGameTestContext ctx, BlockPos b, double ex, double ey, double ez, double tx, double ty, double tz) {
		TestCamera.lookAt(b.getX() + ex, b.getY() + ey, b.getZ() + ez, b.getX() + tx, b.getY() + ty, b.getZ() + tz);
	}

	private static void display(TestServerContext server, String id, double x, double y, double z, float scale) {
		server.runCommand(String.format(Locale.ROOT,
				"summon item_display %.2f %.2f %.2f {item:{id:\"%s\",count:1},item_display:\"none\",Rotation:[180f,0f],"
						+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[%.2ff,%.2ff,%.2ff]},Tags:[\"%s\"]}",
				x, y, z, id, scale, scale, scale, TAG));
	}

	private static void label(TestServerContext server, double x, double y, double z, String color, String text) {
		server.runCommand(String.format(Locale.ROOT,
				"summon text_display %.2f %.2f %.2f {text:{text:\"%s\",color:\"%s\"},Rotation:[180f,0f],background:0,"
						+ "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[0.7f,0.7f,0.7f]},Tags:[\"%s\"]}",
				x, y, z, text, color, TAG));
	}

	private static ServerLevel level(MinecraftServer s) {
		return (ServerLevel) player(s).level();
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
