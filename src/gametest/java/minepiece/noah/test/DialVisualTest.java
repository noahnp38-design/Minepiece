package minepiece.noah.test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.MinePiece;
import minepiece.noah.client.quest.ShopScreen;
import minepiece.noah.dial.DialEffects;
import minepiece.noah.dial.DialItem;
import minepiece.noah.dial.DialType;
import minepiece.noah.dial.DialWorldgen;
import minepiece.noah.dial.Dials;
import minepiece.noah.economy.BerryBank;
import minepiece.noah.quest.Shop;
import minepiece.noah.quest.StoryNpcs;
import minepiece.noah.world.SkyIslandData;
import minepiece.noah.world.SkyIslands;
import minepiece.noah.world.village.SafeZone;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;

/**
 * Les Dials, joués dans un vrai monde (préréglage normal, graine DIAL_SEED, par défaut « baratie ») :
 *   - arène de pierre à 200 blocs d'altitude : chaque Dial chargé ou vidé avec les vraies commandes (accroupi + clic
 *     droit maintenu pour absorber, clic droit pour libérer, maintenu pour Flame, Lamp, Milky et Heat) et son effet
 *     mesuré sur des cochons robustes (200 PV, immobiles) ;
 *   - recettes de fabrication, Dials dans les coffres au trésor ;
 *   - île céleste : étal de Pagaya, coquillages célestes sur la plage et ce qu'ils donnent, boutique (deux achats,
 *     puis bourse trop maigre).
 * Captures : build/run/clientGameTest/screenshots, préfixe dial_ ; vérifications : lignes "[DIAL] ...".
 */
public class DialVisualTest implements FabricClientGameTest {
	private static final String SEED = System.getenv().getOrDefault("DIAL_SEED", "baratie");
	/** Sol de l'arène ; les pieds du joueur sont un bloc au-dessus. */
	private static final int FLOOR = 199;
	private static final int RIGHT = InputConstants.MOUSE_BUTTON_RIGHT;
	private final List<String> failures = new ArrayList<>();
	private int shots;
	/** Centre de l'arène (bloc). */
	private int ax, az;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		ctx.getInput().resizeWindow(1600, 900);
		ctx.runOnClient(mc -> {
			mc.options.languageCode = "fr_fr";
			mc.getLanguageManager().setSelected("fr_fr");
			mc.reloadResourcePacks();
		});
		ctx.waitTicks(40);
		ctx.runOnClient(mc -> {
			mc.options.renderDistance().set(10);
			mc.options.fov().set(75);
			mc.options.setCameraType(CameraType.FIRST_PERSON);
		});
		try (TestSingleplayerContext sp = ctx.worldBuilder().adjustSettings(st -> {
			var presets = st.getSettings().worldgenLoadContext().lookupOrThrow(Registries.WORLD_PRESET);
			st.setWorldType(new WorldCreationUiState.WorldTypeEntry(presets.getOrThrow(WorldPresets.NORMAL)));
			st.setSeed(SEED);
			st.setGenerateStructures(true);
		}).create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			ctx.setScreen(() -> null);
			for (String c : new String[] {"time set 6000", "weather clear", "gamerule advance_time false", "gamerule advance_weather false",
					"gamerule spawn_mobs false", "gamerule show_advancement_messages false", "difficulty normal", "gamemode survival @a"}) {
				server.runCommand(c);
			}
			arena(ctx, server);
			if (want("data")) data(server);
			if (want("island")) island(ctx, server);
		}
		if (!failures.isEmpty()) {
			throw new AssertionError("[DialVisualTest] échecs : " + failures);
		}
		log("TOUT EST OK");
	}

	// ================================================================== arène

	private void arena(ClientGameTestContext ctx, TestServerContext server) {
		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			// loin de la zone sûre du village de départ (rayon 80), où aucun bloc ne peut être retiré
			BlockPos spawn = level.getRespawnData().pos();
			BlockPos village = SafeZone.center();
			BlockPos from = village != null ? village : spawn;
			this.ax = from.getX() + SafeZone.RADIUS + 90;
			this.az = from.getZ();
			BlockState stone = Blocks.SMOOTH_STONE.defaultBlockState();
			BlockState line = Blocks.CONCRETE.pick(net.minecraft.world.item.DyeColor.WHITE).defaultBlockState();
			BlockState edge = Blocks.CONCRETE.pick(net.minecraft.world.item.DyeColor.LIGHT_BLUE).defaultBlockState();
			for (int dx = -20; dx <= 20; dx++) {
				for (int dz = -20; dz <= 20; dz++) {
					BlockState b = Math.abs(dx) == 20 || Math.abs(dz) == 20 ? edge : dx % 5 == 0 || dz % 5 == 0 ? line : stone;
					level.setBlock(new BlockPos(this.ax + dx, FLOOR, this.az + dz), b, Block.UPDATE_CLIENTS);
				}
			}
			log("arène en " + this.ax + " " + FLOOR + " " + this.az);
		});
		place(ctx, server, 0, 0, 0.0F, 0.0F);
		ctx.waitTicks(60);
		ctx.setScreen(() -> null);
		cam(ctx, ax + 0.5 + 14, FLOOR + 9, az + 0.5 - 16, ax + 0.5, FLOOR + 1, az + 0.5, "arene");

		if (want("breath")) breath(ctx, server);
		long eisenAt = eisen(ctx, server);
		if (want("impact")) impact(ctx, server);
		if (want("reject")) reject(ctx, server);
		if (want("jet")) jet(ctx, server);
		if (want("axe")) axe(ctx, server);
		if (want("flame")) flame(ctx, server);
		if (want("lamp")) lamp(ctx, server);
		if (want("heat")) heat(ctx, server);
		if (want("milky")) milky(ctx, server);
		if (want("tone")) tone(ctx, server);
		if (want("sources")) sources(ctx, server);

		// le mur de l'Eisen Dial se dissipe (12 à 14 s)
		long now = server.computeOnServer(s -> s.overworld().getGameTime());
		if (now - eisenAt < 300) {
			ctx.waitTicks((int) (300 - (now - eisenAt)));
		}
		log("Eisen : " + server.computeOnServer(s -> s.overworld().getGameTime()) + " - " + eisenAt + " ticks écoulés ; " + eisenDebug(server));
		int left = count(server, Dials.EISEN_CLOUD, ax - 16, FLOOR, az - 4, ax - 12, FLOOR + 6, az + 4);
		check("le mur de nuage de fer s'est dissipé (" + left + " bloc restant)", left == 0);
		check("plus aucune utilisation en cours (" + DialEffects.debugState() + ")",
				server.computeOnServer(s -> DialEffects.debugState().get("holds") == 0 && DialEffects.debugState().get("replays") == 0));

		if (want("safezone")) safeZone(ctx, server);
		if (want("inventory")) inventory(ctx, server);
	}

	/** Breath Dial : chargé par le vent d'altitude (accroupi + clic droit maintenu), puis bourrasque sur un cochon. */
	private void breath(ClientGameTestContext ctx, TestServerContext server) {
		place(ctx, server, 0, -6, 0.0F, -12.0F);
		give(ctx, server, () -> new ItemStack(Dials.item(DialType.BREATH)));
		startAbsorb(ctx);
		ctx.waitTicks(45);
		int mid = charge(server);
		shot(ctx, "breath_charge_au_vent");
		for (int t = 0; t < 160 && charge(server) < DialType.BREATH.capacity; t += 5) {
			ctx.waitTicks(5);
		}
		int full = charge(server);
		boolean stillUsing = server.computeOnServer(s -> player(s).isUsingItem());
		stopAbsorb(ctx);
		log("Breath : " + mid + " après 45 ticks, " + full + " à la fin");
		check("Breath : le vent d'altitude le charge (" + mid + " en 2 s)", mid >= 15 && mid < DialType.BREATH.capacity);
		check("Breath : plein (" + full + "/" + DialType.BREATH.capacity + ")", full == DialType.BREATH.capacity);
		check("Breath : l'absorption s'arrête toute seule quand il est plein", !stillUsing);
		shot(ctx, "breath_plein");

		int pig = pig(server, 0, -2);
		face(ctx, server, 0.0F, 4.0F);
		Vec3 before = pos(server, pig);
		ctx.getInput().pressMouse(RIGHT);
		ctx.waitTicks(3);
		shot(ctx, "breath_rafale");
		ctx.waitTicks(8);
		Vec3 after = pos(server, pig);
		double moved = before == null || after == null ? 0 : Math.hypot(after.x - before.x, after.z - before.z);
		log(String.format(Locale.ROOT, "Breath : cochon poussé de %.2f blocs", moved));
		check("Breath : la bourrasque repousse le cochon (" + fmt(moved) + " blocs)", moved > 1.5 && after.z > before.z);
		check("Breath : une rafale coûte 25 (" + charge(server) + ")", charge(server) == DialType.BREATH.capacity - 25);
		clear(server);
	}

	/** Eisen Dial : mur de nuage de fer 5 x 4 à deux blocs devant soi (côté ouest de l'arène). */
	private long eisen(ClientGameTestContext ctx, TestServerContext server) {
		place(ctx, server, -10, 0, 90.0F, 0.0F);
		give(ctx, server, () -> Dials.charged(DialType.EISEN));
		ctx.getInput().pressMouse(RIGHT);
		ctx.waitTicks(4);
		long at = server.computeOnServer(s -> s.overworld().getGameTime());
		int n = count(server, Dials.EISEN_CLOUD, ax - 16, FLOOR, az - 4, ax - 10, FLOOR + 6, az + 4);
		log("Eisen posé à " + at + " ; " + eisenDebug(server));
		check("Eisen : mur de 20 blocs de nuage de fer (" + n + ")", n == 20);
		check("Eisen : Dial vidé (" + charge(server) + ")", charge(server) == 0);
		cam(ctx, ax + 0.5 - 4, FLOOR + 3.5, az + 0.5 + 7, ax + 0.5 - 12, FLOOR + 2.5, az + 0.5, "eisen_mur");
		clear(server);
		return at;
	}

	/** Impact Dial : garde (accroupi + clic droit) contre un coup de face, puis coup rendu au contact. */
	private void impact(ClientGameTestContext ctx, TestServerContext server) {
		place(ctx, server, 8, -6, 0.0F, 0.0F);
		int front = pig(server, 8, -4);
		int back = pig(server, 8, -8);
		give(ctx, server, () -> new ItemStack(Dials.item(DialType.IMPACT)));
		startAbsorb(ctx);
		ctx.waitTicks(6);
		shot(ctx, "impact_garde");
		float[] r = server.computeOnServer(s -> {
			ServerPlayer p = player(s);
			ServerLevel level = s.overworld();
			float h0 = p.getHealth();
			boolean took = p.hurtServer(level, level.damageSources().mobAttack((LivingEntity) level.getEntity(front)), 6.0F);
			float h1 = p.getHealth();
			int c1 = Dials.charge(p.getMainHandItem());
			boolean took2 = p.hurtServer(level, level.damageSources().mobAttack((LivingEntity) level.getEntity(back)), 3.0F);
			return new float[] {took ? 1 : 0, h0, h1, c1, took2 ? 1 : 0, p.getHealth(), Dials.charge(p.getMainHandItem())};
		});
		log("Impact : coup de face pris=" + (r[0] > 0) + " PV " + r[1] + " -> " + r[2] + " charge " + r[3] + " ; coup de dos pris="
				+ (r[4] > 0) + " PV " + r[5] + " charge " + r[6]);
		check("Impact : le coup de face est absorbé (aucun PV perdu)", r[0] == 0 && r[1] == r[2]);
		check("Impact : 6 dégâts gardés (charge " + (int) r[3] + " = 60)", (int) r[3] == 60);
		check("Impact : un coup dans le dos n'est pas absorbé", r[4] > 0 && r[5] < r[2] && (int) r[6] == 60);
		ctx.waitTicks(8);
		stopAbsorb(ctx);
		server.runOnServer(s -> player(s).setHealth(20.0F));
		aim(ctx, front);
		ctx.waitTicks(3);
		float h0 = health(server, front);
		ctx.getInput().pressMouse(RIGHT);
		ctx.waitTicks(3);
		shot(ctx, "impact_rendu");
		float h1 = health(server, front);
		log("Impact : cochon " + h0 + " -> " + h1 + " PV");
		check("Impact : le coup est rendu (" + fmt(h0 - h1) + " dégâts)", h0 - h1 >= 5.0F);
		check("Impact : Dial vidé (" + charge(server) + ")", charge(server) == 0);
		clear(server);
	}

	/** Reject Dial : cinq fois le coup gardé, contrecoup terrible pour son porteur. */
	private void reject(ClientGameTestContext ctx, TestServerContext server) {
		place(ctx, server, 8, 4, 0.0F, 0.0F);
		int target = pig(server, 8, 6.5);
		give(ctx, server, () -> Dials.charged(DialType.REJECT));
		server.runOnServer(s -> player(s).setHealth(20.0F));
		aim(ctx, target);
		ctx.waitTicks(3);
		float h0 = health(server, target);
		ctx.getInput().pressMouse(RIGHT);
		for (int t = 0; t < 10 && health(server, target) == h0; t++) {
			ctx.waitTicks(1);
		}
		float h1 = health(server, target);
		float self = server.computeOnServer(s -> player(s).getHealth());
		boolean slowed = server.computeOnServer(s -> player(s).hasEffect(MobEffects.SLOWNESS));
		ctx.waitTicks(2);
		shot(ctx, "reject_contrecoup");
		log("Reject : cochon " + h0 + " -> " + h1 + " PV, porteur " + self + " PV, ralenti " + slowed);
		check("Reject : 150 dégâts (" + fmt(h0 - h1) + ")", h0 - h1 >= 140.0F);
		check("Reject : le porteur perd près de la moitié de sa vie (" + fmt(self) + " PV)", self <= 12.5F && self > 0.0F);
		check("Reject : le porteur est ralenti", slowed);
		clear(server);
	}

	/** Jet Dial : ruée de 10 à 20 blocs, sans dégâts de chute. */
	private void jet(ClientGameTestContext ctx, TestServerContext server) {
		place(ctx, server, -4, -17, 0.0F, -5.0F);
		give(ctx, server, () -> Dials.charged(DialType.JET));
		Vec3 start = server.computeOnServer(s -> player(s).position());
		ctx.getInput().pressMouse(RIGHT);
		ctx.waitTicks(5);
		shot(ctx, "jet_ruee");
		ctx.waitTicks(35);
		Vec3 end = server.computeOnServer(s -> player(s).position());
		float hp = server.computeOnServer(s -> player(s).getHealth());
		double d = Math.hypot(end.x - start.x, end.z - start.z);
		log(String.format(Locale.ROOT, "Jet : %.1f blocs, PV %.1f", d, hp));
		check("Jet : ruée de plus de 8 blocs (" + fmt(d) + ")", d > 8.0 && end.z > start.z);
		check("Jet : pas de dégâts de chute", hp >= 20.0F);
		check("Jet : une ruée coûte 34 (" + charge(server) + ")", charge(server) == DialType.JET.capacity - 34);
		clear(server);
	}

	/** Axe Dial : lame d'air qui file droit devant et touche un cochon à 10 blocs. */
	private void axe(ClientGameTestContext ctx, TestServerContext server) {
		place(ctx, server, 4, -10, 0.0F, 0.0F);
		int target = pig(server, 4, 0);
		give(ctx, server, () -> Dials.charged(DialType.AXE));
		aim(ctx, target);
		ctx.waitTicks(3);
		float h0 = health(server, target);
		ctx.getInput().pressMouse(RIGHT);
		ctx.waitTicks(3);
		shot(ctx, "axe_lame");
		ctx.waitTicks(15);
		float h1 = health(server, target);
		log("Axe : cochon " + h0 + " -> " + h1);
		check("Axe : la lame touche à 10 blocs (" + fmt(h0 - h1) + " dégâts)", h0 - h1 >= 8.0F);
		check("Axe : une lame coûte 34 (" + charge(server) + ")", charge(server) == DialType.AXE.capacity - 34);
		clear(server);
	}

	/** Flame Dial : lance-flammes maintenu. */
	private void flame(ClientGameTestContext ctx, TestServerContext server) {
		place(ctx, server, -8, -6, 0.0F, 0.0F);
		int target = pig(server, -8, -2.5);
		give(ctx, server, () -> Dials.charged(DialType.FLAME));
		aim(ctx, target);
		ctx.waitTicks(3);
		ctx.getInput().holdMouse(RIGHT);
		ctx.waitTicks(20);
		shot(ctx, "flame_lance_flammes");
		ctx.waitTicks(5);
		boolean fire = server.computeOnServer(s -> s.overworld().getEntity(target) instanceof LivingEntity e && e.isOnFire());
		ctx.getInput().releaseMouse(RIGHT);
		ctx.waitTicks(3);
		float h = health(server, target);
		int c = charge(server);
		log("Flame : cochon en feu " + fire + ", PV " + h + ", charge " + c);
		check("Flame : le cochon prend feu", fire);
		check("Flame : le cochon est brûlé (" + fmt(h) + " PV)", h < 200.0F);
		check("Flame : la charge baisse tant qu'on tient (" + c + ")", c < DialType.FLAME.capacity && c > 0);
		check("Flame : relâché, plus d'utilisation", !server.computeOnServer(s -> player(s).isUsingItem()));
		clear(server);
	}

	/** Lamp Dial, de nuit : lumière qui suit le porteur, fait briller ce qu'il vise ; éteinte quand on lâche. */
	private void lamp(ClientGameTestContext ctx, TestServerContext server) {
		server.runCommand("time set 18000");
		place(ctx, server, 0, 6, 0.0F, 0.0F);
		int target = pig(server, 0, 11);
		give(ctx, server, () -> Dials.charged(DialType.LAMP));
		ctx.waitTicks(10);
		ctx.getInput().holdMouse(RIGHT);
		ctx.waitTicks(22);
		int lights = count(server, Dials.LAMP_LIGHT, ax - 2, FLOOR, az + 4, ax + 2, FLOOR + 4, az + 8);
		boolean glowing = server.computeOnServer(s -> s.overworld().getEntity(target) instanceof LivingEntity e && e.hasEffect(MobEffects.GLOWING));
		shot(ctx, "lamp_nuit");
		cam(ctx, ax + 0.5 + 3, FLOOR + 2.6, az + 0.5 + 10, ax + 0.5, FLOOR + 1.8, az + 0.5 + 6, "lamp_nuit_de_face");
		ctx.getInput().releaseMouse(RIGHT);
		ctx.waitTicks(12);
		int after = count(server, Dials.LAMP_LIGHT, ax - 3, FLOOR, az + 3, ax + 3, FLOOR + 5, az + 9);
		check("Lamp : une lumière suit le porteur (" + lights + ")", lights >= 1);
		check("Lamp : le cochon visé brille", glowing);
		check("Lamp : lâché, la lumière s'éteint (" + after + ")", after == 0);
		server.runCommand("time set 6000");
		clear(server);
	}

	/** Heat Dial : fait fondre glace et neige, cuit la viande posée au sol. */
	private void heat(ClientGameTestContext ctx, TestServerContext server) {
		place(ctx, server, 12, 12, 0.0F, 20.0F);
		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			int y = FLOOR + 1;
			level.setBlock(new BlockPos(ax + 14, FLOOR, az + 13), Blocks.ICE.defaultBlockState(), Block.UPDATE_ALL);
			level.setBlock(new BlockPos(ax + 12, FLOOR, az + 15), Blocks.ICE.defaultBlockState(), Block.UPDATE_ALL);
			level.setBlock(new BlockPos(ax + 10, y, az + 12), Blocks.SNOW_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
			ItemEntity beef = new ItemEntity(level, ax + 12.5, y + 0.1, az + 9.5, new ItemStack(Items.BEEF, 3));
			beef.setNeverPickUp();
			beef.setDeltaMovement(Vec3.ZERO);
			level.addFreshEntity(beef);
		});
		give(ctx, server, () -> Dials.charged(DialType.HEAT));
		ctx.waitTicks(5);
		shot(ctx, "heat_avant");
		ctx.getInput().holdMouse(RIGHT);
		ctx.waitTicks(25);
		shot(ctx, "heat_chaleur");
		ctx.getInput().releaseMouse(RIGHT);
		ctx.waitTicks(3);
		String r = server.computeOnServer(s -> {
			ServerLevel level = s.overworld();
			int y = FLOOR + 1;
			int frozen = 0;
			for (BlockPos p : new BlockPos[] {new BlockPos(ax + 14, FLOOR, az + 13), new BlockPos(ax + 12, FLOOR, az + 15), new BlockPos(ax + 10, y, az + 12)}) {
				if (level.getBlockState(p).is(Blocks.ICE) || level.getBlockState(p).is(Blocks.SNOW_BLOCK)) {
					frozen++;
				}
			}
			int cooked = 0, raw = 0;
			for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new net.minecraft.world.phys.AABB(ax + 6, y - 1, az + 6, ax + 19, y + 3, az + 19))) {
				if (e.getItem().is(Items.COOKED_BEEF)) {
					cooked += e.getItem().getCount();
				}
				if (e.getItem().is(Items.BEEF)) {
					raw += e.getItem().getCount();
				}
			}
			return frozen + " " + cooked + " " + raw;
		});
		String[] n = r.split(" ");
		log("Heat : blocs gelés restants " + n[0] + ", boeuf cuit " + n[1] + ", cru " + n[2]);
		check("Heat : glace et neige fondues", n[0].equals("0"));
		check("Heat : la viande au sol est cuite (" + n[1] + " cuite, " + n[2] + " crue)", n[1].equals("3") && n[2].equals("0"));
		server.runCommand("fill " + (ax + 4) + " " + FLOOR + " " + (az + 4) + " " + (ax + 19) + " " + FLOOR + " " + (az + 19)
				+ " smooth_stone replace water");
		clear(server);
	}

	/** Milky Dial : route de nuage déroulée sous ses pas, au-dessus du vide ; on y marche sans ralentir. */
	private void milky(ClientGameTestContext ctx, TestServerContext server) {
		place(ctx, server, -6, -18, 180.0F, 0.0F);
		give(ctx, server, () -> Dials.charged(DialType.MILKY));
		ctx.waitTicks(5);
		ctx.getInput().holdMouse(RIGHT);
		ctx.getInput().holdKey(o -> o.keyUp);
		ctx.getInput().holdKey(o -> o.keySprint);
		ctx.waitTicks(40);
		cam(ctx, ax + 0.5 + 2, FLOOR + 6, az + 0.5 - 34, ax + 0.5 - 6, FLOOR + 1, az + 0.5 - 24, "milky_route");
		ctx.waitTicks(10);
		Vec3 p = server.computeOnServer(s -> player(s).position());
		ctx.getInput().releaseKey(o -> o.keySprint);
		ctx.getInput().releaseKey(o -> o.keyUp);
		ctx.getInput().releaseMouse(RIGHT);
		ctx.waitTicks(5);
		int clouds = count(server, Dials.MILKY_CLOUD, ax - 10, FLOOR - 2, az - 60, ax - 2, FLOOR + 2, az - 21);
		log(String.format(Locale.ROOT, "Milky : joueur en z %.1f (bord de l'arène %d), y %.2f ; %d blocs de nuage", p.z, az - 20, p.y, clouds));
		check("Milky : une route de nuage au-dessus du vide (" + clouds + " blocs)", clouds >= 15);
		check("Milky : le joueur marche dessus loin du bord (" + fmt(az - 20 - p.z) + " blocs)", p.z < az - 24 && p.y > FLOOR + 0.9);
		cam(ctx, ax + 0.5 + 6, FLOOR + 4, az + 0.5 - 18, ax + 0.5 - 6, FLOOR, az + 0.5 - 34, "milky_route_arriere");
		clear(server);
	}

	/** Tone Dial : enregistre trois notes jouées autour de lui, puis les rejoue et se vide. */
	private void tone(ClientGameTestContext ctx, TestServerContext server) {
		place(ctx, server, 0, 0, 0.0F, 0.0F);
		give(ctx, server, () -> new ItemStack(Dials.item(DialType.TONE)));
		startAbsorb(ctx);
		ctx.waitTicks(5);
		float[] pitches = {0.7F, 0.9F, 1.2F};
		for (float pitch : pitches) {
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = s.overworld();
				level.playSeededSound(null, p.getX() + 2, p.getY(), p.getZ(), SoundEvents.NOTE_BLOCK_BELL, SoundSource.RECORDS, 1.0F, pitch,
						level.getRandom().nextLong());
			});
			ctx.waitTicks(8);
		}
		shot(ctx, "tone_enregistre");
		stopAbsorb(ctx);
		String notes = server.computeOnServer(s -> {
			StringBuilder b = new StringBuilder();
			for (Dials.ToneNote n : Dials.tone(player(s).getMainHandItem())) {
				b.append(n.sound().getPath()).append('@').append(String.format(Locale.ROOT, "%.1f", n.pitch())).append('+').append(n.delay()).append(' ');
			}
			return b.toString().trim();
		});
		log("Tone : notes enregistrées : " + notes);
		long bells = java.util.Arrays.stream(notes.split(" ")).filter(x -> x.startsWith("block.note_block.bell")).count();
		check("Tone : les trois notes sont enregistrées (" + bells + ")", bells == 3);
		ctx.getInput().pressMouse(RIGHT);
		ctx.waitTicks(2);
		int playing = server.computeOnServer(s -> DialEffects.debugState().get("replays"));
		ctx.waitTicks(30);
		int done = server.computeOnServer(s -> DialEffects.debugState().get("replays"));
		check("Tone : rejoué (" + playing + " en cours, " + done + " ensuite)", playing == 1 && done == 0);
		check("Tone : vidé après le rejeu (" + charge(server) + ")", charge(server) == 0);
		clear(server);
	}

	/** Chaque élément recharge son Dial : soleil (Lamp), feu (Flame), chaleur (Heat), nuages (Milky). */
	private void sources(ClientGameTestContext ctx, TestServerContext server) {
		// Lamp au grand soleil
		place(ctx, server, -12, 12, 0.0F, -30.0F);
		give(ctx, server, () -> new ItemStack(Dials.item(DialType.LAMP)));
		int lamp = absorb(ctx, server, 30);
		check("Lamp : le soleil le charge (" + lamp + " en 30 ticks)", lamp >= 30);
		// Flame et Heat entre des feux de camp
		server.runOnServer(s -> {
			for (int[] c : new int[][] {{-15, 12}, {-9, 12}, {-12, 15}, {-12, 9}, {-15, 15}}) {
				s.overworld().setBlock(new BlockPos(ax + c[0], FLOOR + 1, az + c[1]), Blocks.CAMPFIRE.defaultBlockState(), Block.UPDATE_ALL);
			}
		});
		place(ctx, server, -12, 12, 0.0F, 30.0F);
		give(ctx, server, () -> new ItemStack(Dials.item(DialType.FLAME)));
		int flame = absorb(ctx, server, 30);
		shot(ctx, "flame_absorbe_le_feu");
		check("Flame : les feux de camp le chargent (" + flame + " en 30 ticks)", flame >= 20);
		give(ctx, server, () -> new ItemStack(Dials.item(DialType.HEAT)));
		int heat = absorb(ctx, server, 30);
		check("Heat : la chaleur des feux le charge (" + heat + " en 30 ticks)", heat >= 20);
		server.runCommand("fill " + (ax - 16) + " " + (FLOOR + 1) + " " + (az + 8) + " " + (ax - 8) + " " + (FLOOR + 1) + " " + (az + 16)
				+ " air replace campfire");
		// Milky entre des blocs de laine blanche, en altitude
		server.runOnServer(s -> {
			BlockState wool = Blocks.WOOL.pick(net.minecraft.world.item.DyeColor.WHITE).defaultBlockState();
			for (int dx = -2; dx <= 2; dx++) {
				for (int dz = -2; dz <= 2; dz++) {
					if (Math.abs(dx) == 2 || Math.abs(dz) == 2) {
						s.overworld().setBlock(new BlockPos(ax + 12 + dx, FLOOR + 1, az - 12 + dz), wool, Block.UPDATE_ALL);
					}
				}
			}
		});
		place(ctx, server, 12, -12, 0.0F, 30.0F);
		give(ctx, server, () -> new ItemStack(Dials.item(DialType.MILKY)));
		int milky = absorb(ctx, server, 30);
		shot(ctx, "milky_absorbe_les_nuages");
		check("Milky : la laine blanche et l'altitude le chargent (" + milky + " en 30 ticks)", milky >= 30);
		server.runCommand("fill " + (ax + 9) + " " + (FLOOR + 1) + " " + (az - 15) + " " + (ax + 15) + " " + (FLOOR + 1) + " " + (az - 9)
				+ " air replace minecraft:white_wool");
		// au sol, sans rien autour : rien à absorber
		place(ctx, server, 0, 0, 0.0F, 30.0F);
		give(ctx, server, () -> new ItemStack(Dials.item(DialType.FLAME)));
		int none = absorb(ctx, server, 20);
		check("Flame : rien ne le charge loin du feu (" + none + ")", none == 0);
		clear(server);
	}

	/**
	 * Au-dessus du village de départ (zone sûre : aucun bloc n'y peut être retiré) : le mur de l'Eisen Dial s'y dresse
	 * et s'y dissipe quand même.
	 */
	private void safeZone(ClientGameTestContext ctx, TestServerContext server) {
		BlockPos c = server.computeOnServer(s -> SafeZone.center());
		if (c == null) {
			log("pas de village de départ dans ce monde : étape de la zone sûre sautée");
			return;
		}
		int cx = c.getX(), cz = c.getZ();
		server.runOnServer(s -> {
			for (int dx = -3; dx <= 3; dx++) {
				for (int dz = -3; dz <= 3; dz++) {
					s.overworld().setBlock(new BlockPos(cx + dx, FLOOR, cz + dz), Blocks.SMOOTH_STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
				}
			}
			player(s).teleportTo(s.overworld(), cx + 0.5, FLOOR + 1, cz + 0.5, Set.of(), 0.0F, 0.0F, true);
		});
		ctx.waitTicks(40);
		check("plateforme au-dessus du village : en zone sûre",
				server.computeOnServer(s -> SafeZone.isProtected(s.overworld(), new BlockPos(cx, FLOOR + 1, cz))));
		face(ctx, server, 0.0F, 0.0F);
		give(ctx, server, () -> Dials.charged(DialType.EISEN));
		ctx.getInput().pressMouse(RIGHT);
		ctx.waitTicks(4);
		int up = count(server, Dials.EISEN_CLOUD, cx - 3, FLOOR, cz + 1, cx + 3, FLOOR + 5, cz + 3);
		check("zone sûre : le mur de l'Eisen Dial se dresse (" + up + ")", up == 20);
		ctx.waitTicks(290);
		int left = count(server, Dials.EISEN_CLOUD, cx - 3, FLOOR, cz + 1, cx + 3, FLOOR + 5, cz + 3);
		check("zone sûre : le mur se dissipe quand même (" + left + " bloc restant)", left == 0);
		server.runCommand("fill " + (cx - 3) + " " + FLOOR + " " + (cz - 3) + " " + (cx + 3) + " " + FLOOR + " " + (cz + 3) + " air");
		server.runOnServer(s -> player(s).getInventory().setItem(0, ItemStack.EMPTY));
		place(ctx, server, 0, 0, 0.0F, 0.0F);
	}

	/** Tous les Dials en main, puis l'inventaire avec l'info-bulle de l'Impact Dial. */
	private void inventory(ClientGameTestContext ctx, TestServerContext server) {
		place(ctx, server, 0, 0, 30.0F, 10.0F);
		server.runOnServer(s -> {
			var inv = player(s).getInventory();
			inv.clearContent();
			int i = 0;
			for (DialType t : DialType.values()) {
				ItemStack st = t == DialType.TONE ? new ItemStack(Dials.item(t)) : Dials.charged(t);
				if (t == DialType.IMPACT) {
					Dials.setCharge(st, t, 340);
				}
				inv.setItem(i++, st);
			}
			inv.setItem(i++, new ItemStack(Dials.DIAL_VIDE, 8));
			inv.setItem(i, new ItemStack(Dials.SKY_SHELL_ITEM, 4));
			inv.setSelectedSlot(2);
		});
		ctx.getInput().pressKey(InputConstants.KEY_3);
		ctx.waitTicks(8);
		shot(ctx, "barre_des_dials");
		ctx.getInput().pressKey(InputConstants.KEY_E);
		ctx.waitTicks(8);
		if (ctx.computeOnClient(mc -> mc.gui.screen() instanceof InventoryScreen)) {
			double[] at = ctx.computeOnClient(mc -> {
				InventoryScreen inv = (InventoryScreen) mc.gui.screen();
				for (var sl : inv.getMenu().slots) {
					if (sl.getItem().is(Dials.item(DialType.IMPACT))) {
						double k = mc.getWindow().getGuiScale();
						int left = (inv.width - 176) / 2, top = (inv.height - 166) / 2;
						return new double[] {(left + sl.x + 8) * k, (top + sl.y + 8) * k};
					}
				}
				return null;
			});
			if (at != null) {
				ctx.getInput().setCursorPos(at[0], at[1]);
			}
			ctx.waitTicks(6);
			shot(ctx, "inventaire_impact");
			ctx.getInput().pressKey(InputConstants.KEY_E);
			ctx.waitTicks(5);
		} else {
			fail("l'inventaire ne s'ouvre pas");
		}
		server.runOnServer(s -> player(s).getInventory().clearContent());
	}

	// ================================================================== recettes, coffres

	private void data(TestServerContext server) {
		String missing = server.computeOnServer(s -> {
			StringBuilder b = new StringBuilder();
			List<String> ids = new ArrayList<>();
			ids.add("dial_vide");
			for (DialType t : DialType.values()) {
				ids.add(t.id);
			}
			for (String id : ids) {
				if (s.getRecipeManager().byKey(ResourceKey.create(Registries.RECIPE, MinePiece.id(id))).isEmpty()) {
					b.append(id).append(' ');
				}
			}
			return b.toString().trim();
		});
		check("une recette pour le Dial vide et chaque Dial" + (missing.isEmpty() ? "" : " (manque : " + missing + ")"), missing.isEmpty());
		for (var table : List.of(BuiltInLootTables.BURIED_TREASURE, BuiltInLootTables.SHIPWRECK_SUPPLY)) {
			Map<String, Integer> found = server.computeOnServer(s -> {
				ServerLevel level = s.overworld();
				LootTable lt = s.reloadableRegistries().getLootTable(table);
				Map<String, Integer> m = new HashMap<>();
				for (int i = 0; i < 300; i++) {
					LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.ZERO).create(LootContextParamSets.CHEST);
					for (ItemStack st : lt.getRandomItems(params)) {
						if (st.getItem() instanceof DialItem || st.is(Dials.DIAL_VIDE)) {
							m.merge(st.getItem().toString(), 1, Integer::sum);
						}
					}
				}
				return m;
			});
			int total = found.values().stream().mapToInt(Integer::intValue).sum();
			log("coffre " + table.identifier() + " : " + total + " Dials sur 300 ouvertures " + found);
			check("des Dials dans " + table.identifier() + " (" + total + "/300)", total >= 20);
		}
	}

	// ================================================================== île céleste

	private void island(ClientGameTestContext ctx, TestServerContext server) {
		SkyIslands.Island island = server.computeOnServer(s -> SkyIslands.locate(s.overworld(), s.overworld().getRespawnData().pos(), 6));
		check("une île céleste près de l'apparition", island != null);
		if (island == null) {
			return;
		}
		BlockPos pg = server.computeOnServer(s -> DialWorldgen.pagayaPos(island, SkyIslandData.get()));
		log("île céleste en " + island + " ; étal de Pagaya en " + pg.toShortString());
		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					level.getChunk((pg.getX() >> 4) + dx, (pg.getZ() >> 4) + dz);
				}
			}
			ServerPlayer p = player(s);
			p.getInventory().clearContent();
			p.setHealth(20.0F);
			p.teleportTo(level, pg.getX() - 2.5, pg.getY(), pg.getZ() + 0.5, Set.of(), -90.0F, 10.0F, true);
		});
		ctx.waitTicks(120);
		ctx.setScreen(() -> null);

		// ------------------------------------------------------------ l'étal et Pagaya
		int pagaya = waitNpc(ctx, server, StoryNpcs.PAGAYA, 200);
		check("Pagaya est à son étal", pagaya >= 0);
		if (pagaya < 0) {
			return;
		}
		double off = server.computeOnServer(s -> {
			Entity e = s.overworld().getEntity(pagaya);
			return e == null ? 99.0 : Math.sqrt(e.distanceToSqr(pg.getX() + 0.5, pg.getY(), pg.getZ() + 0.5));
		});
		check("Pagaya derrière son comptoir (à " + fmt(off) + " bloc de sa place)", off < 1.5);
		int barrels = count(server, Blocks.BARREL, pg.getX() - 3, pg.getY(), pg.getZ() - 3, pg.getX() + 3, pg.getY() + 1, pg.getZ() + 3);
		int roof = count(server, Blocks.WOOL.pick(net.minecraft.world.item.DyeColor.LIGHT_BLUE), pg.getX() - 4, pg.getY() + 3, pg.getZ() - 4,
				pg.getX() + 4, pg.getY() + 3, pg.getZ() + 4);
		log("étal : " + barrels + " tonneaux, " + roof + " blocs de laine bleue au toit");
		check("étal : comptoir et étagère de tonneaux (" + barrels + ")", barrels >= 7);
		check("étal : toit rayé bleu ciel (" + roof + ")", roof >= 14);
		cam(ctx, pg.getX() - 8.5, pg.getY() + 3.2, pg.getZ() - 5.5, pg.getX() - 0.5, pg.getY() + 1.0, pg.getZ() + 0.5, "etal_de_pagaya");
		cam(ctx, pg.getX() - 2.0, pg.getY() + 1.9, pg.getZ() - 1.2, pg.getX() + 0.5, pg.getY() + 1.4, pg.getZ() + 0.5, "pagaya");

		// ------------------------------------------------------------ coquillages célestes
		List<BlockPos> shells = server.computeOnServer(s -> {
			ServerLevel level = s.overworld();
			List<BlockPos> out = new ArrayList<>();
			BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
			for (int x = pg.getX() - 64; x <= pg.getX() + 64; x++) {
				for (int z = pg.getZ() - 64; z <= pg.getZ() + 64; z++) {
					if (!level.hasChunk(x >> 4, z >> 4)) {
						continue;
					}
					for (int y = pg.getY() - 30; y <= pg.getY() + 12; y++) {
						if (level.getBlockState(m.set(x, y, z)).is(Dials.SKY_SHELL)) {
							out.add(m.immutable());
						}
					}
				}
			}
			out.sort(java.util.Comparator.comparingDouble(b -> b.distSqr(pg)));
			return out;
		});
		log("coquillages célestes à moins de 64 blocs de l'étal : " + shells.size() + (shells.isEmpty() ? "" : ", le plus proche en "
				+ shells.get(0).toShortString()));
		check("des coquillages célestes sur la plage (" + shells.size() + ")", shells.size() >= 3);
		if (!shells.isEmpty()) {
			BlockPos sh = shells.get(0);
			String below = server.computeOnServer(s -> s.overworld().getBlockState(sh.below()).getBlock().toString());
			log("le coquillage repose sur " + below);
			cam(ctx, sh.getX() + 2.2, sh.getY() + 1.1, sh.getZ() + 1.6, sh.getX() + 0.5, sh.getY() + 0.2, sh.getZ() + 0.5, "coquillage");
			Map<String, Integer> drops = server.computeOnServer(s -> {
				ServerLevel level = s.overworld();
				Map<String, Integer> m = new HashMap<>();
				BlockState st = level.getBlockState(sh);
				for (int i = 0; i < 60; i++) {
					for (ItemStack it : Block.getDrops(st, level, sh, null)) {
						m.merge(it.getItem() instanceof DialItem || it.is(Dials.DIAL_VIDE) ? it.getItem().toString() : "AUTRE:" + it.getItem(), 1,
								Integer::sum);
					}
				}
				return m;
			});
			log("ce que donne un coquillage (60 tirages) : " + drops);
			check("un coquillage donne toujours un Dial (" + drops.values().stream().mapToInt(Integer::intValue).sum() + "/60)",
					drops.values().stream().mapToInt(Integer::intValue).sum() == 60 && drops.keySet().stream().noneMatch(k -> k.startsWith("AUTRE")));
			String broke = server.computeOnServer(s -> {
				ServerLevel level = s.overworld();
				level.destroyBlock(sh, true, player(s));
				for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new net.minecraft.world.phys.AABB(sh).inflate(2))) {
					return e.getItem().getItem().toString();
				}
				return "";
			});
			log("coquillage cassé : " + broke);
			check("casser un coquillage fait tomber un Dial (" + broke + ")", !broke.isEmpty());
		}

		// ------------------------------------------------------------ la boutique
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.getInventory().clearContent();
			BerryBank.set(p, 2000);
			p.teleportTo(s.overworld(), pg.getX() - 2.5, pg.getY(), pg.getZ() + 0.5, Set.of(), -90.0F, 10.0F, true);
		});
		ctx.waitTicks(10);
		check("douze articles chez Pagaya", Shop.offers(StoryNpcs.PAGAYA).size() == 12);
		aim(ctx, pagaya);
		ctx.waitTicks(3);
		ctx.getInput().pressMouse(RIGHT);
		boolean open = waitScreen(ctx, ShopScreen.class, 60);
		check("clic droit sur Pagaya : boutique", open);
		if (!open) {
			return;
		}
		check("la boutique s'ouvre sur le Dial vide", "dial_vide".equals(ctx.computeOnClient(mc -> ((ShopScreen) mc.gui.screen()).selectedOffer())));
		check("la bourse affichée est la bonne", ctx.computeOnClient(mc -> ((ShopScreen) mc.gui.screen()).balance()) == 2000);
		ctx.waitTicks(10);
		ctx.getInput().pressKey(InputConstants.KEY_SPACE);
		ctx.waitTicks(4);
		park(ctx);
		shot(ctx, "boutique_accueil");
		buy(ctx, server, DialType.BREATH, 80, 2000 - 80, true);
		buy(ctx, server, DialType.REJECT, 1500, 2000 - 80 - 1500, true);
		buy(ctx, server, DialType.EISEN, 800, 2000 - 80 - 1500, false);
		ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
		ctx.waitTicks(6);
		check("Échap ferme la boutique", ctx.computeOnClient(mc -> mc.gui.screen() == null));
	}

	private void buy(ClientGameTestContext ctx, TestServerContext server, DialType type, long price, long expected, boolean affordable) {
		ctx.runOnClient(mc -> ((ShopScreen) mc.gui.screen()).selectOffer(type.id));
		ctx.waitTicks(4);
		check("boutique : " + type.id + " sélectionné", type.id.equals(ctx.computeOnClient(mc -> ((ShopScreen) mc.gui.screen()).selectedOffer())));
		park(ctx);
		shot(ctx, "boutique_" + type.id);
		int had = items(server, Dials.item(type));
		ctx.getInput().pressKey(InputConstants.KEY_RETURN);
		for (int i = 0; i < 40 && !ctx.computeOnClient(mc -> mc.gui.screen() instanceof ShopScreen s && s.bought()); i++) {
			ctx.waitTicks(1);
		}
		ctx.waitTicks(4);
		boolean bought = ctx.computeOnClient(mc -> mc.gui.screen() instanceof ShopScreen s && s.bought());
		long purse = server.computeOnServer(s -> BerryBank.get(player(s)));
		int has = items(server, Dials.item(type));
		log("achat " + type.id + " (" + price + ") : confirmé " + bought + ", bourse " + purse + ", en poche " + had + " -> " + has);
		if (affordable) {
			check("achat du " + type.id + " : confirmé, " + price + " berries débitées, Dial en poche", bought && purse == expected && has == had + 1);
		} else {
			check("bourse trop maigre pour le " + type.id + " : refusé, rien débité", !bought && purse == expected && has == had);
		}
		park(ctx);
		shot(ctx, "boutique_" + type.id + (affordable ? "_achete" : "_trop_cher"));
	}

	// ================================================================== aides

	private static final String PARTS = System.getenv().getOrDefault("DIAL_PARTS", "all");

	private static boolean want(String part) {
		return PARTS.equals("all") || java.util.Arrays.asList(PARTS.split(",")).contains(part);
	}

	/** Diagnostic du mur de l'Eisen Dial : tick programmé, chunk actif. */
	private String eisenDebug(TestServerContext server) {
		return server.computeOnServer(s -> {
			ServerLevel level = s.overworld();
			BlockPos p = new BlockPos(ax - 12, FLOOR + 1, az);
			return "bloc " + level.getBlockState(p).getBlock() + ", tick programmé " + level.getBlockTicks().hasScheduledTick(p, Dials.EISEN_CLOUD)
					+ ", chunk actif " + level.isPositionEntityTicking(p) + ", temps " + level.getGameTime();
		});
	}

	/** Accroupi + clic droit maintenu : absorption. */
	private static void startAbsorb(ClientGameTestContext ctx) {
		ctx.getInput().holdKey(o -> o.keyShift);
		ctx.waitTicks(4);
		ctx.getInput().holdMouse(RIGHT);
	}

	private static void stopAbsorb(ClientGameTestContext ctx) {
		ctx.getInput().releaseMouse(RIGHT);
		ctx.waitTicks(2);
		ctx.getInput().releaseKey(o -> o.keyShift);
		ctx.waitTicks(4);
	}

	/** Absorbe pendant ticks, rend la charge obtenue. */
	private int absorb(ClientGameTestContext ctx, TestServerContext server, int ticks) {
		int c0 = charge(server);
		startAbsorb(ctx);
		ctx.waitTicks(ticks);
		int c1 = charge(server);
		stopAbsorb(ctx);
		return c1 - c0;
	}

	/** Le joueur au point (dx, dz) de l'arène, tourné (yaw, pitch). */
	private void place(ClientGameTestContext ctx, TestServerContext server, double dx, double dz, float yaw, float pitch) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.setDeltaMovement(Vec3.ZERO);
			p.resetFallDistance();
			p.teleportTo(s.overworld(), ax + 0.5 + dx, FLOOR + 1, az + 0.5 + dz, Set.of(), yaw, pitch, true);
		});
		ctx.waitTicks(4);
		face(ctx, server, yaw, pitch);
	}

	private static void face(ClientGameTestContext ctx, TestServerContext server, float yaw, float pitch) {
		ctx.runOnClient(mc -> {
			if (mc.player != null) {
				mc.player.setYRot(yaw);
				mc.player.setXRot(pitch);
				mc.player.yRotO = yaw;
				mc.player.xRotO = pitch;
				mc.player.setYHeadRot(yaw);
			}
		});
		ctx.waitTicks(3);
	}

	/** Le Dial donné dans la case 1 de la barre, en main. */
	private static void give(ClientGameTestContext ctx, TestServerContext server, Supplier<ItemStack> stack) {
		server.runOnServer(s -> {
			var inv = player(s).getInventory();
			inv.setSelectedSlot(0);
			inv.setItem(0, stack.get());
		});
		ctx.getInput().pressKey(InputConstants.KEY_1);
		ctx.waitTicks(4);
	}

	private static int charge(TestServerContext server) {
		return server.computeOnServer(s -> Dials.charge(player(s).getInventory().getItem(0)));
	}

	/** Cochon de 200 PV, immobile (lenteur XI), au point (dx, dz) de l'arène. */
	private int pig(TestServerContext server, double dx, double dz) {
		return server.computeOnServer(s -> {
			ServerLevel level = s.overworld();
			var pig = EntityTypes.PIG.create(level, EntitySpawnReason.COMMAND);
			pig.snapTo(ax + 0.5 + dx, FLOOR + 1, az + 0.5 + dz, 90.0F, 0.0F);
			pig.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200.0);
			pig.setHealth(200.0F);
			pig.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 1000000, 10, false, false));
			level.addFreshEntity(pig);
			return pig.getId();
		});
	}

	private static float health(TestServerContext server, int id) {
		return server.computeOnServer(s -> s.overworld().getEntity(id) instanceof LivingEntity e ? e.getHealth() : -1.0F);
	}

	private static Vec3 pos(TestServerContext server, int id) {
		return server.computeOnServer(s -> {
			Entity e = s.overworld().getEntity(id);
			return e == null ? null : e.position();
		});
	}

	/** Fin d'une épreuve : cochons et objets retirés, joueur soigné, main vide. */
	private void clear(TestServerContext server) {
		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			for (Entity e : level.getEntitiesOfClass(Entity.class, new net.minecraft.world.phys.AABB(ax - 40, FLOOR - 30, az - 70, ax + 40, FLOOR + 30, az + 40),
					e -> e.getType() == EntityTypes.PIG || e instanceof ItemEntity)) {
				e.discard();
			}
			ServerPlayer p = player(s);
			p.removeAllEffects();
			p.clearFire();
			p.setHealth(20.0F);
			p.getInventory().setItem(0, ItemStack.EMPTY);
		});
	}

	private static int count(TestServerContext server, Block block, int x0, int y0, int z0, int x1, int y1, int z1) {
		return server.computeOnServer(s -> {
			int n = 0;
			for (BlockPos p : BlockPos.betweenClosed(x0, y0, z0, x1, y1, z1)) {
				if (s.overworld().getBlockState(p).is(block)) {
					n++;
				}
			}
			return n;
		});
	}

	private static int items(TestServerContext server, Item item) {
		return server.computeOnServer(s -> {
			int n = 0;
			var inv = player(s).getInventory();
			for (int i = 0; i < inv.getContainerSize(); i++) {
				if (inv.getItem(i).is(item)) {
					n += inv.getItem(i).getCount();
				}
			}
			return n;
		});
	}

	/** Plan fixe en vue extérieure : le joueur est dessiné. */
	private void cam(ClientGameTestContext ctx, double ex, double ey, double ez, double tx, double ty, double tz, String name) {
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		TestCamera.lookAt(ex, ey, ez, tx, ty, tz);
		TestCamera.hideHud = true;
		ctx.waitTicks(5);
		shot(ctx, name);
		TestCamera.active = false;
		TestCamera.hideHud = false;
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		ctx.waitTicks(2);
	}

	/** Tourne la tête du joueur (côté client, comme la souris) vers le milieu de l'entité. */
	private static void aim(ClientGameTestContext ctx, int id) {
		ctx.runOnClient(mc -> {
			Entity e = mc.level == null ? null : mc.level.getEntity(id);
			if (e == null || mc.player == null) {
				return;
			}
			Vec3 from = mc.player.getEyePosition();
			Vec3 to = e.getBoundingBox().getCenter().add(0, e.getBbHeight() * 0.2, 0);
			double dx = to.x - from.x, dy = to.y - from.y, dz = to.z - from.z;
			float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
			float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
			mc.player.setYRot(yaw);
			mc.player.setXRot(pitch);
			mc.player.yRotO = yaw;
			mc.player.xRotO = pitch;
			mc.player.setYHeadRot(yaw);
		});
	}

	private boolean waitScreen(ClientGameTestContext ctx, Class<?> type, int ticks) {
		for (int i = 0; i < ticks && !ctx.computeOnClient(mc -> type.isInstance(mc.gui.screen())); i++) {
			ctx.waitTicks(1);
		}
		return ctx.computeOnClient(mc -> type.isInstance(mc.gui.screen()));
	}

	private int waitNpc(ClientGameTestContext ctx, TestServerContext server, String npc, int ticks) {
		for (int t = 0; t < ticks; t += 10) {
			int id = server.computeOnServer(s -> {
				ServerPlayer p = player(s);
				Entity best = null;
				for (Entity e : s.overworld().getAllEntities()) {
					if (npc.equals(StoryNpcs.idOf(e)) && e.isAlive() && (best == null || e.distanceToSqr(p) < best.distanceToSqr(p))) {
						best = e;
					}
				}
				return best == null ? -1 : best.getId();
			});
			if (id >= 0) {
				return id;
			}
			ctx.waitTicks(10);
		}
		return -1;
	}

	private void shot(ClientGameTestContext ctx, String name) {
		shots++;
		ctx.takeScreenshot(String.format("dial_%02d_%s", shots, name));
	}

	private static void park(ClientGameTestContext ctx) {
		int[] size = ctx.computeOnClient(mc -> new int[] {mc.getWindow().getWidth(), mc.getWindow().getHeight()});
		ctx.getInput().setCursorPos(size[0] * 0.5, size[1] * 0.12);
	}

	private static String fmt(double v) {
		return String.format(Locale.ROOT, "%.1f", v);
	}

	private void check(String what, boolean ok) {
		log((ok ? "OK    " : "ÉCHEC ") + what);
		if (!ok) {
			failures.add(what);
		}
	}

	private void fail(String what) {
		check(what, false);
	}

	private static void log(String msg) {
		System.out.println("[DIAL] " + msg);
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
