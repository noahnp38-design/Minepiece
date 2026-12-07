package minepiece.noah.test;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import minepiece.noah.MinePiece;
import minepiece.noah.annexe.AnnexMob;
import minepiece.noah.annexe.Annexes;
import minepiece.noah.annexe.world.AnnexeKind;
import minepiece.noah.annexe.world.AnnexePiece;
import minepiece.noah.entity.MarineEntity;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BrushableBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Structures secondaires générées naturellement dans un vrai monde (graine ANX_SEED, défaut « minepiece ») :
 * - parcourt la grille de l'ensemble minepiece:annexes autour du point d'apparition (chunks générés jusqu'aux départs de
 *   structures seulement) et relève la structure réellement posée dans chaque case : nombre par type, la plus proche ;
 * - pour chacune : génère ses chunks, compte les gardiens, vérifie qu'ils attaquent un joueur en survie (avant-poste :
 *   les Marines ignorent un joueur sans faction, puis le pillage de l'armurerie les met en colère), ouvre les coffres
 *   et liste le butin, vérifie les blocs suspects (ruines) ;
 * - captures : vue d'ensemble, vue rapprochée, combat. Dossier build/run/clientGameTest/screenshots, préfixe anx_ ;
 *   vérifications : lignes "[ANNEXE] ...". ANX_ONLY=camp_pirate,epave... pour n'en visiter que certaines.
 */
public class AnnexesVisualTest implements FabricClientGameTest {
	record Found(AnnexeKind kind, BlockPos origin, Rotation rot, int variant, BoundingBox box, int dist) {}

	/** Vues : œil puis cible, en coordonnées locales de la structure (avant rotation). */
	private static final Map<AnnexeKind, int[][]> VIEWS = new EnumMap<>(AnnexeKind.class);

	static {
		VIEWS.put(AnnexeKind.PIRATE_CAMP, new int[][] {{24, 14, -18, 0, 1, 0}, {10, 3, 7, -4, 1, -4}});
		VIEWS.put(AnnexeKind.SHIPWRECK, new int[][] {{-6, 12, 24, 0, 0, 0}, {14, 5, 9, -6, 0, 0}});
		VIEWS.put(AnnexeKind.MARINE_OUTPOST, new int[][] {{30, 18, 24, 0, 3, 0}, {12, 2, 6, -5, 2, -3}});
		VIEWS.put(AnnexeKind.TREASURE_CAVE, new int[][] {{-17, 7, 9, 0, 3, 0}, {21, -11, 4, 29, -12, -1}});
		VIEWS.put(AnnexeKind.RUINS, new int[][] {{25, 13, 21, 0, 3, 0}, {8, 4, 4, -1, 4, 0}});   // vue de la crypte retirée : la caméra spectateur y rendait le décor en transparence
		VIEWS.put(AnnexeKind.BOUNTY_DEN, new int[][] {{22, 24, 15, -2, 2, -1}, {0, 2, 2, -9, 2, -1}});
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		ctx.runOnClient(mc -> {
			mc.options.renderDistance().set(12);
			mc.options.simulationDistance().set(8);
		});
		try (TestSingleplayerContext sp = ctx.worldBuilder().adjustSettings(st -> {
			var presets = st.getSettings().worldgenLoadContext().lookupOrThrow(Registries.WORLD_PRESET);
			st.setWorldType(new WorldCreationUiState.WorldTypeEntry(presets.getOrThrow(WorldPresets.NORMAL)));
			st.setSeed(System.getenv().getOrDefault("ANX_SEED", "minepiece"));
			st.setGenerateStructures(true);
		}).create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			ctx.setScreen(() -> null);
			ctx.getInput().resizeWindow(1600, 900);
			server.runCommand("time set 6000");
			server.runCommand("weather clear");
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule advance_weather false");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamemode spectator @a");
			ctx.runOnClient(mc -> {
				mc.options.fov().set(70);
				mc.options.setCameraType(CameraType.FIRST_PERSON);
			});

			long t0 = System.currentTimeMillis();
			Map<AnnexeKind, Found> found = server.computeOnServer(AnnexesVisualTest::scan);
			System.out.println("[ANNEXE] recherche : " + (System.currentTimeMillis() - t0) + " ms");

			String only = System.getenv().getOrDefault("ANX_ONLY", "");
			for (AnnexeKind kind : AnnexeKind.values()) {
				Found f = found.get(kind);
				if (f == null) {
					System.out.println("[ANNEXE] " + kind.id + " : AUCUNE dans la zone parcourue");
					continue;
				}
				if (!only.isEmpty() && !only.contains(kind.id)) continue;
				visit(ctx, server, f);
			}
			TestCamera.active = false;
			TestCamera.hideHud = false;
		}
	}

	// ------------------------------------------------------------------ recherche

	private static Map<AnnexeKind, Found> scan(MinecraftServer s) {
		ServerLevel level = s.overworld();
		var sets = level.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET);
		var set = sets.getValueOrThrow(ResourceKey.create(Registries.STRUCTURE_SET, MinePiece.id("annexes")));
		RandomSpreadStructurePlacement pl = (RandomSpreadStructurePlacement) set.placement();
		var structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		BlockPos spawn = level.getRespawnData().pos();
		int spacing = pl.spacing();
		int rx0 = Math.floorDiv(spawn.getX() >> 4, spacing), rz0 = Math.floorDiv(spawn.getZ() >> 4, spacing);
		int radius = Integer.parseInt(System.getenv().getOrDefault("ANX_RADIUS", "9"));
		Map<AnnexeKind, Found> out = new EnumMap<>(AnnexeKind.class);
		Map<AnnexeKind, Integer> counts = new EnumMap<>(AnnexeKind.class);
		int cells = 0;
		for (int r = 0; r <= radius; r++) {
			for (int rx = rx0 - r; rx <= rx0 + r; rx++) {
				for (int rz = rz0 - r; rz <= rz0 + r; rz++) {
					if (Math.max(Math.abs(rx - rx0), Math.abs(rz - rz0)) != r) continue;
					cells++;
					ChunkPos cp = pl.getPotentialStructureChunk(level.getSeed(), rx * spacing, rz * spacing);   // 26.3 : coordonnées de chunk (floorDiv interne)
					ChunkAccess c = level.getChunk(cp.x(), cp.z(), ChunkStatus.STRUCTURE_STARTS, true);
					for (var e : c.getAllStarts().entrySet()) {
						var id = structures.getKey(e.getKey());
						StructureStart st = e.getValue();
						if (id == null || !id.getNamespace().equals(MinePiece.MOD_ID) || !st.isValid()) continue;
						for (StructurePiece p : st.getPieces()) {
							if (!(p instanceof AnnexePiece ap)) continue;
							counts.merge(ap.kind(), 1, Integer::sum);
							int d = (int) Math.sqrt(ap.origin().distSqr(spawn));
							Found old = out.get(ap.kind());
							if (old == null || d < old.dist()) {
								out.put(ap.kind(), new Found(ap.kind(), ap.origin(), ap.rotation(), ap.variant(), ap.getBoundingBox(), d));
							}
						}
					}
				}
			}
		}
		int side = (2 * radius + 1) * spacing * 16;
		System.out.println("[ANNEXE] grille : " + cells + " cases de " + spacing * 16 + " blocs (zone " + side + " x " + side + " blocs autour de "
				+ spawn.getX() + " " + spawn.getZ() + ")");
		int total = 0;
		for (AnnexeKind k : AnnexeKind.values()) {
			int n = counts.getOrDefault(k, 0);
			total += n;
			Found f = out.get(k);
			System.out.println("[ANNEXE] " + k.id + " : " + n + " (une pour " + (n == 0 ? "-" : (long) Math.sqrt((double) side * side / n)) + " blocs de côté)"
					+ (f == null ? "" : " ; la plus proche en " + f.origin().toShortString() + " à " + f.dist() + " blocs, variante " + f.variant()));
		}
		System.out.println("[ANNEXE] total : " + total + " structures sur " + cells + " cases");
		return out;
	}

	// ------------------------------------------------------------------ visite

	private static void visit(ClientGameTestContext ctx, TestServerContext server, Found f) {
		String id = f.kind().id;
		BoundingBox box = f.box();
		// chunks entièrement générés (blocs, coffres, gardiens)
		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			for (int x = (box.minX() >> 4) - 1; x <= (box.maxX() >> 4) + 1; x++) {
				for (int z = (box.minZ() >> 4) - 1; z <= (box.maxZ() >> 4) + 1; z++) level.getChunk(x, z);
			}
		});
		int[][] views = VIEWS.get(f.kind());
		TestCamera.hideHud = true;
		shot(ctx, server, f, views[0], "anx_" + id + "_vue", 220);

		// gardiens
		String guards = server.computeOnServer(s -> {
			Map<String, Integer> n = new LinkedHashMap<>();
			for (Mob m : s.overworld().getEntitiesOfClass(Mob.class, aabb(box, 6))) {
				if (m instanceof AnnexMob || m instanceof MarineEntity || m instanceof net.minecraft.world.entity.monster.zombie.Drowned) {
					n.merge(BuiltInRegistries.ENTITY_TYPE.getKey(m.getType()).getPath(), 1, Integer::sum);
				}
			}
			return n.toString();
		});
		System.out.println("[ANNEXE] " + id + " gardiens : " + guards);

		// combat (l'avant-poste d'abord : le pillage se déclenche sur le coffre d'armurerie encore plein)
		fight(ctx, server, f);

		// butin
		List<String> loot = server.computeOnServer(s -> {
			ServerLevel level = s.overworld();
			ServerPlayer p = player(s);
			List<String> lines = new ArrayList<>();
			for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) {
				for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
					for (BlockEntity be : new ArrayList<>(level.getChunk(cx, cz).getBlockEntities().values())) {
						if (!box.isInside(be.getBlockPos()) && !box.inflatedBy(0, 30, 0).isInside(be.getBlockPos())) continue;
						if (be instanceof RandomizableContainerBlockEntity c && c.getLootTable() != null
								&& c.getLootTable().identifier().getPath().startsWith("chests/annexe/")) {
							String table = c.getLootTable().identifier().getPath().substring("chests/annexe/".length());
							c.unpackLootTable(p);
							Map<String, Integer> items = new LinkedHashMap<>();
							for (int i = 0; i < c.getContainerSize(); i++) {
								ItemStack st = c.getItem(i);
								if (!st.isEmpty()) items.merge(BuiltInRegistries.ITEM.getKey(st.getItem()).getPath(), st.getCount(), Integer::sum);
							}
							lines.add(table + " " + be.getBlockPos().toShortString() + " -> " + (items.isEmpty() ? "VIDE" : items.toString()));
						} else if (be instanceof BrushableBlockEntity b) {
							String tag = b.saveWithoutMetadata(level.registryAccess()).toString();
							lines.add("bloc suspect " + be.getBlockPos().toShortString() + " -> " + (tag.contains("ruines_fouille") ? "table ruines_fouille" : "SANS TABLE " + tag));
						} else if (be instanceof net.minecraft.world.level.block.entity.SignBlockEntity sign) {
							// panneaux posés pendant la génération (ancien crash : setText sans monde)
							StringBuilder sb = new StringBuilder();
							for (var line : sign.getText(net.minecraft.world.level.block.entity.SignTextSlot.FRONT).getMessages(false)) {
								String t = line.getString();
								if (!t.isEmpty()) sb.append(sb.length() == 0 ? "" : " / ").append(t);
							}
							lines.add("panneau " + be.getBlockPos().toShortString() + (sign.isWaxed() ? " (cire)" : " (NON CIRE)") + " -> " + (sb.length() == 0 ? "VIDE" : "\"" + sb + "\""));
						}
					}
				}
			}
			return lines;
		});
		if (loot.isEmpty()) System.out.println("[ANNEXE] " + id + " butin : AUCUN COFFRE");
		loot.forEach(l -> System.out.println("[ANNEXE] " + id + " butin : " + l));

		for (int i = 1; i < views.length; i++) {
			shot(ctx, server, f, views[i], "anx_" + id + "_" + (i == 1 ? "proche" : "detail"), 140);
		}
	}

	/** Le joueur en survie près d'un gardien : on attend un coup reçu, image du combat, soins. */
	private static void fight(ClientGameTestContext ctx, TestServerContext server, Found f) {
		String id = f.kind().id;
		BoundingBox box = f.box();
		boolean outpost = f.kind() == AnnexeKind.MARINE_OUTPOST;
		Vec3 spot = server.computeOnServer(s -> {
			ServerLevel level = s.overworld();
			LivingEntity g = null;
			for (Mob m : level.getEntitiesOfClass(Mob.class, aabb(box, 6))) {
				boolean guard = outpost ? m instanceof MarineEntity : (m instanceof AnnexMob || m instanceof net.minecraft.world.entity.monster.zombie.Drowned);
				if (guard && (g == null || m instanceof AnnexMob)) g = m;
			}
			if (g == null) return null;
			// avant-poste : le voleur est à côté du coffre d'armurerie ; ailleurs : une case libre en vue d'un gardien
			// (3 blocs devant lui pouvait tomber dans la roche du tunnel de la grotte ou derrière l'enceinte)
			BlockPos anchor = g.blockPosition();
			LivingEntity seer = g;
			if (outpost) {
				for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) {
					for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
						for (BlockEntity be : level.getChunk(cx, cz).getBlockEntities().values()) {
							if (be instanceof RandomizableContainerBlockEntity c && Annexes.ARMORY.equals(c.getLootTable())) {
								anchor = be.getBlockPos();
								seer = null;
							}
						}
					}
				}
			}
			BlockPos free = freeSpot(level, anchor, seer);
			if (free == null) return null;
			ServerPlayer p = player(s);
			p.setGameMode(GameType.SURVIVAL);
			p.setHealth(p.getMaxHealth());
			Vec3 at = Vec3.atBottomCenterOf(free);
			p.teleportTo(level, at.x, at.y + 0.05, at.z, java.util.Set.of(), p.getYRot(), 0.0F, true);
			return at;
		});
		if (spot == null) {
			System.out.println("[ANNEXE] " + id + " combat : aucun gardien trouvé");
			return;
		}
		TestCamera.active = false;
		TestCamera.hideHud = false;
		server.runCommand("effect give @a minecraft:resistance 600 3 true");
		if (outpost) {
			ctx.waitTicks(60);
			String calm = server.computeOnServer(s -> {
				int angry = 0;
				for (MarineEntity m : s.overworld().getEntitiesOfClass(MarineEntity.class, aabb(box, 6))) if (m.getTarget() == player(s)) angry++;
				return angry == 0 ? "OK (aucun Marine ne vise un joueur sans faction)" : "ÉCHEC : " + angry + " Marines le visent";
			});
			System.out.println("[ANNEXE] " + id + " avant pillage : " + calm);
			String pillage = server.computeOnServer(s -> {
				ServerLevel level = s.overworld();
				ServerPlayer p = player(s);
				for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) {
					for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
						for (BlockEntity be : level.getChunk(cx, cz).getBlockEntities().values()) {
							if (be instanceof RandomizableContainerBlockEntity c && Annexes.ARMORY.equals(c.getLootTable())) {
								BlockPos pos = be.getBlockPos();
								UseBlockCallback.EVENT.invoker().interact(p, level, InteractionHand.MAIN_HAND,
										new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
								return "coffre d'armurerie en " + pos.toShortString();
							}
						}
					}
				}
				return "PAS DE COFFRE D'ARMURERIE";
			});
			System.out.println("[ANNEXE] " + id + " pillage : " + pillage);
		}
		int hits = 0;
		String by = "";
		// les Marines contournent l'enceinte par la porte : 10 s pour l'avant-poste, 6 s ailleurs
		int polls = outpost ? 40 : 24;
		for (int t = 0; t < polls; t++) {
			ctx.waitTicks(5);
			if (t == 8) ctx.takeScreenshot("anx_" + id + "_combat");
			String hit = server.computeOnServer(s -> {
				ServerPlayer p = player(s);
				LivingEntity src = p.getLastHurtByMob();
				String r = p.getHealth() < p.getMaxHealth() && src != null ? BuiltInRegistries.ENTITY_TYPE.getKey(src.getType()).getPath() : null;
				p.setHealth(p.getMaxHealth());
				return r;
			});
			if (hit != null) {
				hits++;
				if (!by.contains(hit)) by += (by.isEmpty() ? "" : ", ") + hit;
			}
		}
		String angry = server.computeOnServer(s -> {
			int n = 0;
			for (Mob m : s.overworld().getEntitiesOfClass(Mob.class, aabb(box, 10))) if (m.getTarget() == player(s)) n++;
			return n + " gardiens le ciblent";
		});
		System.out.println("[ANNEXE] " + id + " combat : " + (hits > 0 ? "OK, " + hits + " coups reçus en " + polls / 4 + " s (" + by + ")" : "ÉCHEC, aucun coup reçu")
				+ ", " + angry);
		server.runCommand("effect clear @a");
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.setHealth(p.getMaxHealth());
			p.setGameMode(GameType.SPECTATOR);
		});
	}

	private static AABB aabb(BoundingBox b, int grow) {
		return new AABB(b.minX() - grow, b.minY() - 30, b.minZ() - grow, b.maxX() + 1 + grow, b.maxY() + 1 + grow, b.maxZ() + 1 + grow);
	}

	private static void shot(ClientGameTestContext ctx, TestServerContext server, Found f, int[] v, String name, int wait) {
		int[] e = AnnexePiece.toWorld(v[0], v[2], f.rot());
		int[] t = AnnexePiece.toWorld(v[3], v[5], f.rot());
		double ex = f.origin().getX() + e[0] + 0.5, ey = f.origin().getY() + v[1] + 0.6, ez = f.origin().getZ() + e[1] + 0.5;
		double tx = f.origin().getX() + t[0] + 0.5, ty = f.origin().getY() + v[4] + 0.5, tz = f.origin().getZ() + t[1] + 0.5;
		server.runOnServer(s -> player(s).teleportTo(s.overworld(), ex, ey, ez, java.util.Set.of(), 0.0F, 0.0F, true));
		TestCamera.hideHud = true;
		TestCamera.lookAt(ex, ey, ez, tx, ty, tz);
		ctx.waitTicks(wait);
		ctx.takeScreenshot(name);
	}

	/**
	 * Case où un joueur tient debout (2 blocs libres, sol dessous) à 2-4 blocs de pos, en vue de seer s'il est donné ; à
	 * défaut à 1 bloc. null si rien.
	 */
	private static BlockPos freeSpot(ServerLevel level, BlockPos pos, LivingEntity seer) {
		for (int r : new int[] {2, 3, 4, 1}) {
			for (int dy : new int[] {0, 1, -1}) {
				for (int dx = -r; dx <= r; dx++) {
					for (int dz = -r; dz <= r; dz++) {
						if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
						BlockPos p = pos.offset(dx, dy, dz);
						if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty()
								|| !level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()
								|| level.getBlockState(p.below()).getCollisionShape(level, p.below()).isEmpty()
								|| !level.getFluidState(p).isEmpty()) continue;
						if (seer != null && level.clip(new net.minecraft.world.level.ClipContext(seer.getEyePosition(),
								Vec3.atBottomCenterOf(p).add(0, 1.5, 0), net.minecraft.world.level.ClipContext.Block.COLLIDER,
								net.minecraft.world.level.ClipContext.Fluid.NONE, seer)).getType() != net.minecraft.world.phys.HitResult.Type.MISS) continue;
						return p;
					}
				}
			}
		}
		return null;
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
