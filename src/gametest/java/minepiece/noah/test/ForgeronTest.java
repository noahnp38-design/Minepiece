package minepiece.noah.test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.client.SelectionScreen;
import minepiece.noah.client.quest.DialogueScreen;
import minepiece.noah.client.quest.QuestJournalScreen;
import minepiece.noah.client.quest.ShopScreen;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.economy.BerryBank;
import minepiece.noah.item.ModItems;
import minepiece.noah.quest.QuestLog;
import minepiece.noah.quest.QuestManager;
import minepiece.noah.quest.Quests;
import minepiece.noah.quest.StoryNpcs;
import minepiece.noah.world.village.SpawnVillage;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Forge de Tetsu, jouée dans un vrai monde (préréglage normal, graine QUEST_SEED, par défaut « minepiece ») :
 * création du personnage par le vrai menu, quête 1 chez Makino (100 berries), la forge trouvée dans le village (dehors,
 * dedans), clic droit sur Tetsu, écran d'achat, Entrée pour acheter : le sabre arrive dans l'inventaire et les berries
 * sont débitées ; nouvel essai bourse vide (refusé, rien de débité) ; objectif « avoir une épée » de la quête 2 coché.
 *   captures : build/run/clientGameTest/screenshots, préfixe forge_ ; vérifications : lignes "[FORGE] ...".
 */
public class ForgeronTest implements FabricClientGameTest {
	private final List<String> failures = new ArrayList<>();
	private int shots;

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
			st.setSeed(System.getenv().getOrDefault("QUEST_SEED", "minepiece"));
			st.setGenerateStructures(true);
		}).create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			server.runCommand("time set 6000");
			server.runCommand("weather clear");
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule advance_weather false");
			play(ctx, server);
		}
		if (!failures.isEmpty()) {
			throw new AssertionError("[ForgeronTest] échecs : " + failures);
		}
		log("TOUT EST OK");
	}

	private void play(ClientGameTestContext ctx, TestServerContext server) {
		// ------------------------------------------------------------ création du personnage (vrai menu)
		if (!ctx.computeOnClient(mc -> mc.gui.screen() instanceof SelectionScreen)) {
			ctx.setScreen(SelectionScreen::new);
		}
		ctx.waitTicks(10);
		click(ctx, s -> s.guiCenterOfFaction(0));
		click(ctx, s -> s.guiCenterOfRace(0));
		click(ctx, s -> s.guiCenterOfStart());
		ctx.waitTicks(30);
		check("profil créé", server.computeOnServer(s -> player(s).hasAttached(ModAttachments.PROFILE)));
		ctx.setScreen(() -> null);
		SpawnVillage.Layout layout = server.computeOnServer(s -> SpawnVillage.lastLayout);
		check("village de départ construit", layout != null);
		if (layout == null) {
			return;
		}
		server.runCommand("gamemode survival @a");
		server.runCommand("effect give @a saturation infinite 0 true");

		// ------------------------------------------------------------ la forge existe, Tetsu est dedans
		SpawnVillage.PlotInfo smithy = null;
		for (SpawnVillage.PlotInfo p : layout.plots()) {
			if ("SMITHY".equals(p.kind())) {
				smithy = p;
			}
		}
		check("une maison du village est la forge", smithy != null);
		if (smithy == null) {
			return;
		}
		SpawnVillage.PlotInfo forge = smithy;
		log("forge en " + forge.ax() + " " + forge.y0() + " " + forge.az() + ", façade " + forge.facing() + ", rotation " + forge.rot());
		String blocks = server.computeOnServer(s -> {
			ServerLevel level = s.overworld();
			int anvils = 0, furnaces = 0, tables = 0, smithing = 0;
			for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) for (int dy = 1; dy <= 2; dy++) {
				var b = level.getBlockState(new BlockPos(forge.ax() + dx, forge.y0() + dy, forge.az() + dz));
				if (b.is(Blocks.ANVIL)) anvils++;
				if (b.is(Blocks.FURNACE) || b.is(Blocks.BLAST_FURNACE)) furnaces++;
				if (b.is(Blocks.CRAFTING_TABLE)) tables++;
				if (b.is(Blocks.SMITHING_TABLE)) smithing++;
			}
			return anvils + " " + furnaces + " " + tables + " " + smithing;
		});
		log("enclume / fours / établi / table de forgeron : " + blocks);
		String[] n = blocks.split(" ");
		check("la forge a une enclume", Integer.parseInt(n[0]) >= 1);
		check("la forge a un four et un haut fourneau", Integer.parseInt(n[1]) >= 2);
		check("la forge a un établi", Integer.parseInt(n[2]) >= 1);
		check("la forge a une table de forgeron", Integer.parseInt(n[3]) >= 1);
		int tetsu = waitNpc(ctx, server, StoryNpcs.FORGERON, 100);
		check("Tetsu est là", tetsu >= 0);
		if (tetsu < 0) {
			return;
		}
		double inside = server.computeOnServer(s -> {
			Entity e = s.overworld().getEntity(tetsu);
			return e == null ? 99.0 : Math.sqrt(e.distanceToSqr(forge.ax() + 0.5, e.getY(), forge.az() + 0.5));
		});
		check("Tetsu est dans la forge (à " + String.format("%.1f", inside) + " bloc du centre)", inside < 3.5);

		// ------------------------------------------------------------ quête 1 : Makino donne 100 berries
		waitFor(ctx, server, 100, l -> l.isActive(Quests.DEPART));
		long before = server.computeOnServer(s -> BerryBank.get(player(s)));
		talk(ctx, server, StoryNpcs.MAKINO);
		dialogue(ctx, "makino", 6);
		ctx.waitTicks(10);
		long after = server.computeOnServer(s -> BerryBank.get(player(s)));
		log("berries : " + before + " -> " + after);
		check("quête 1 : +100 berries", after - before == 100);
		check("quête 2 acceptée", state(server).isActive(Quests.PREUVES));
		check("quête 2 : objectif « avoir une épée » pas encore rempli", weaponGoal(server) == 0);
		journal(ctx, "journal_quete2_epee_a_acheter");

		ctx.waitTicks(80);   // la bannière « nouvelle quête » s'efface
		// ------------------------------------------------------------ la forge vue de la place, puis la porte
		double[] cam = server.computeOnServer(s -> {
			Vec3 out = Vec3.atLowerCornerOf(forge.facing().getUnitVec3i());
			Vec3 side = Vec3.atLowerCornerOf(forge.facing().getClockWise().getUnitVec3i());
			Vec3 front = new Vec3(forge.ax() + 0.5, forge.y0() + 2.2, forge.az() + 0.5).add(out.scale(forge.d() / 2.0 + 0.5));
			Vec3 eye = front.add(out.scale(6.0)).add(side.scale(-3.0)).add(0, 1.2, 0);
			return new double[] {eye.x, eye.y, eye.z, front.x, front.y, front.z};
		});
		TestCamera.lookAt(cam[0], cam[1], cam[2], cam[3], cam[4], cam[5]);
		TestCamera.hideHud = true;
		ctx.waitTicks(30);
		shot(ctx, "forge_dehors");
		TestCamera.active = false;
		TestCamera.hideHud = false;
		// le joueur arrive devant la porte, ouverte par un clic droit
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			Vec3 out = Vec3.atLowerCornerOf(forge.facing().getUnitVec3i());
			Vec3 at = new Vec3(forge.ax() + 0.5, forge.y0() + 1, forge.az() + 0.5).add(out.scale(forge.d() / 2.0 + 3.5));
			float yaw = forge.facing().getOpposite().toYRot();
			p.teleportTo(s.overworld(), at.x, at.y, at.z, Set.of(), yaw, 8.0F, true);
		});
		ctx.waitTicks(10);
		shot(ctx, "devant_la_porte");
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
		ctx.waitTicks(6);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			Vec3 out = Vec3.atLowerCornerOf(forge.facing().getUnitVec3i());
			Vec3 at = new Vec3(forge.ax() + 0.5, forge.y0() + 1, forge.az() + 0.5).add(out.scale(forge.d() / 2.0 - 1.5));
			p.teleportTo(s.overworld(), at.x, at.y, at.z, Set.of(), forge.facing().getOpposite().toYRot(), 12.0F, true);
		});
		ctx.waitTicks(10);
		aim(ctx, tetsu);
		ctx.waitTicks(30);
		shot(ctx, "dans_la_forge");
		showcase(ctx, server, tetsu, "tetsu_et_son_enclume", 3.5, 0.3);

		// ------------------------------------------------------------ clic droit sur Tetsu : la boutique
		long purse = server.computeOnServer(s -> BerryBank.get(player(s)));
		talk(ctx, server, StoryNpcs.FORGERON);
		boolean shop = waitScreen(ctx, ShopScreen.class, 60);
		check("clic droit sur Tetsu : écran d'achat", shop);
		if (!shop) {
			return;
		}
		check("l'écran montre la bonne bourse", ctx.computeOnClient(mc -> ((ShopScreen) mc.gui.screen()).balance()) == purse);
		ctx.waitTicks(10);
		ctx.getInput().pressKey(InputConstants.KEY_SPACE);
		ctx.waitTicks(4);
		park(ctx);
		shot(ctx, "boutique");
		ctx.getInput().pressKey(InputConstants.KEY_RETURN);
		for (int i = 0; i < 40 && !ctx.computeOnClient(mc -> mc.gui.screen() instanceof ShopScreen s && s.bought()); i++) {
			ctx.waitTicks(1);
		}
		check("achat confirmé à l'écran", ctx.computeOnClient(mc -> mc.gui.screen() instanceof ShopScreen s && s.bought()));
		long paid = server.computeOnServer(s -> BerryBank.get(player(s)));
		log("bourse : " + purse + " -> " + paid);
		check("100 berries débitées", purse - paid == 100);
		check("le sabre est dans l'inventaire", count(server) == 1);
		String name = server.computeOnServer(s -> {
			var inv = player(s).getInventory();
			for (int i = 0; i < inv.getContainerSize(); i++) {
				ItemStack it = inv.getItem(i);
				if (it.is(ModItems.MARINE_SABER)) {
					return String.valueOf(it.get(DataComponents.ITEM_NAME));
				}
			}
			return "";
		});
		check("il porte le nom du sabre d'abordage (" + name + ")", name.contains("sabre_abordage"));
		ctx.waitTicks(30);
		park(ctx);
		shot(ctx, "achat_fait");
		// bourse vide : Tetsu refuse, rien n'est débité
		ctx.getInput().pressKey(InputConstants.KEY_RETURN);
		ctx.waitTicks(6);
		ctx.getInput().pressKey(InputConstants.KEY_SPACE);
		ctx.waitTicks(4);
		park(ctx);
		shot(ctx, "bourse_vide");
		check("bourse vide : pas de second achat", count(server) == 1);
		check("bourse vide : rien débité", server.computeOnServer(s -> BerryBank.get(player(s))) == paid);
		ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
		ctx.waitTicks(6);
		check("Échap ferme la boutique", ctx.computeOnClient(mc -> mc.gui.screen() == null));

		// ------------------------------------------------------------ le sabre en main, la quête avance
		int slot = server.computeOnServer(s -> {
			var inv = player(s).getInventory();
			for (int i = 0; i < 9; i++) {
				if (inv.getItem(i).is(ModItems.MARINE_SABER)) {
					return i;
				}
			}
			return -1;
		});
		check("le sabre est dans la barre d'action", slot >= 0);
		if (slot >= 0) {
			ctx.getInput().pressKey(InputConstants.KEY_1 + slot);
		}
		ctx.waitTicks(30);
		check("quête 2 : objectif « avoir une épée » rempli", weaponGoal(server) >= 1);
		aim(ctx, tetsu);
		ctx.waitTicks(5);
		shot(ctx, "sabre_en_main");
		ctx.getInput().pressKey(InputConstants.KEY_E);
		ctx.waitTicks(8);
		if (ctx.computeOnClient(mc -> mc.gui.screen() instanceof InventoryScreen)) {
			// survol du sabre : son info-bulle (nom, inscription, dégâts)
			double[] at = ctx.computeOnClient(mc -> {
				InventoryScreen inv = (InventoryScreen) mc.gui.screen();
				int idx = -1;
				for (int i = 0; i < inv.getMenu().slots.size(); i++) {
					if (inv.getMenu().slots.get(i).getItem().is(ModItems.MARINE_SABER)) {
						idx = i;
					}
				}
				if (idx < 0) {
					return null;
				}
				var sl = inv.getMenu().slots.get(idx);
				double k = mc.getWindow().getGuiScale();
				int left = (inv.width - 176) / 2, top = (inv.height - 166) / 2;
				return new double[] {(left + sl.x + 8) * k, (top + sl.y + 8) * k};
			});
			if (at != null) {
				ctx.getInput().setCursorPos(at[0], at[1]);
			}
			ctx.waitTicks(6);
			shot(ctx, "inventaire");
			ctx.getInput().pressKey(InputConstants.KEY_E);
			ctx.waitTicks(5);
		}
		journal(ctx, "journal_quete2_epee_ok");
	}

	// ================================================================== actions du joueur

	private void talk(ClientGameTestContext ctx, TestServerContext server, String npc) {
		int id = waitNpc(ctx, server, npc, 100);
		if (id < 0) {
			fail("PNJ introuvable : " + npc);
			return;
		}
		standNear(server, id);
		ctx.waitTicks(12);
		aim(ctx, id);
		ctx.waitTicks(3);
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
		ctx.waitTicks(6);
	}

	/** Lit le dialogue : Espace jusqu'à la dernière réplique, capture de la réplique n° shotLine, Entrée à la fin. */
	private void dialogue(ClientGameTestContext ctx, String name, int shotLine) {
		if (!waitScreen(ctx, DialogueScreen.class, 80)) {
			fail("pas de dialogue : " + name);
			return;
		}
		for (int guard = 0; guard < 40; guard++) {
			ctx.waitTicks(6);
			if (!ctx.computeOnClient(mc -> mc.gui.screen() instanceof DialogueScreen)) {
				break;
			}
			if (ctx.computeOnClient(mc -> mc.gui.screen() instanceof DialogueScreen d && d.isTyping())) {
				ctx.getInput().pressKey(InputConstants.KEY_SPACE);
				ctx.waitTicks(3);
			}
			int[] st = ctx.computeOnClient(mc -> mc.gui.screen() instanceof DialogueScreen d ? new int[] {d.lineIndex(), d.lineCount()} : null);
			if (st == null) {
				break;
			}
			boolean last = st[0] >= st[1] - 1;
			if (last) {
				park(ctx);
				shot(ctx, name + "_proposition");
			}
			ctx.getInput().pressKey(last ? InputConstants.KEY_RETURN : InputConstants.KEY_SPACE);
		}
		ctx.waitTicks(8);
	}

	private void journal(ClientGameTestContext ctx, String name) {
		ctx.getInput().pressKey(InputConstants.KEY_N);
		ctx.waitTicks(8);
		check("journal ouvert : " + name, ctx.computeOnClient(mc -> mc.gui.screen() instanceof QuestJournalScreen));
		park(ctx);
		shot(ctx, name);
		ctx.getInput().pressKey(InputConstants.KEY_N);
		ctx.waitTicks(5);
	}

	private void showcase(ClientGameTestContext ctx, TestServerContext server, int id, String name, double dist, double height) {
		double[] v = server.computeOnServer(s -> {
			Entity e = s.overworld().getEntity(id);
			if (e == null) {
				return null;
			}
			float yaw = e instanceof net.minecraft.world.entity.LivingEntity le ? le.yBodyRot : e.getYRot();
			double base = Math.atan2(Math.cos(Math.toRadians(yaw)), -Math.sin(Math.toRadians(yaw)));
			Vec3 target = new Vec3(e.getX(), e.getY() + e.getBbHeight() * 0.6, e.getZ());
			ServerLevel level = s.overworld();
			for (int k = 0; k < 16; k++) {
				double a = base + Math.toRadians(25) + (k % 2 == 0 ? 1 : -1) * Math.toRadians(22.5 * ((k + 1) / 2));
				for (double d = dist; d >= 1.5; d -= 0.5) {
					Vec3 eye = new Vec3(e.getX() + Math.cos(a) * d, target.y + height, e.getZ() + Math.sin(a) * d);
					BlockPos cell = BlockPos.containing(eye);
					if (!level.getBlockState(cell).getCollisionShape(level, cell).isEmpty()) {
						continue;
					}
					if (level.clip(new ClipContext(eye, target, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, e)).getType() == HitResult.Type.MISS) {
						return new double[] {eye.x, eye.y, eye.z, target.x, target.y, target.z};
					}
				}
			}
			return null;
		});
		if (v == null) {
			log("pas de point de vue libre pour " + name);
			return;
		}
		TestCamera.lookAt(v[0], v[1], v[2], v[3], v[4], v[5]);
		TestCamera.hideHud = true;
		ctx.waitTicks(6);
		shot(ctx, name);
		TestCamera.active = false;
		TestCamera.hideHud = false;
		ctx.waitTicks(3);
	}

	// ================================================================== aides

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

	/** Place le joueur à deux ou trois pas de l'entité, sur un sol libre et en vue directe, tourné vers elle. */
	private static void standNear(TestServerContext server, int id) {
		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			Entity e = level.getEntity(id);
			if (e == null) {
				return;
			}
			BlockPos base = e.blockPosition();
			Vec3 eye = e.getEyePosition();
			Vec3 best = null;
			double bestScore = Double.MAX_VALUE;
			for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) for (int dy = -1; dy <= 1; dy++) {
				double d = Math.sqrt(dx * dx + dz * dz);
				if (d < 1.4 || d > 2.9) {
					continue;
				}
				BlockPos at = base.offset(dx, dy, dz);
				if (!level.getBlockState(at).getCollisionShape(level, at).isEmpty()
						|| !level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty()
						|| level.getBlockState(at.below()).getCollisionShape(level, at.below()).isEmpty()
						|| !level.getFluidState(at).isEmpty()) {
					continue;
				}
				Vec3 from = new Vec3(at.getX() + 0.5, at.getY() + 1.62, at.getZ() + 0.5);
				if (level.clip(new ClipContext(from, eye, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e)).getType() != HitResult.Type.MISS) {
					continue;
				}
				double score = Math.abs(d - 2.2) + Math.abs(dy) * 0.7;
				if (score < bestScore) {
					bestScore = score;
					best = Vec3.atBottomCenterOf(at);
				}
			}
			if (best == null) {
				best = e.position().add(2.0, 0.0, 0.0);
			}
			double dx = eye.x - best.x, dz = eye.z - best.z, dy = eye.y - (best.y + 1.62);
			float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
			float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
			player(s).teleportTo(level, best.x, best.y, best.z, Set.of(), yaw, pitch, true);
		});
	}

	/** Tourne la tête du joueur (côté client, comme la souris) vers le visage de l'entité. */
	private static void aim(ClientGameTestContext ctx, int id) {
		ctx.runOnClient(mc -> {
			Entity e = mc.level == null ? null : mc.level.getEntity(id);
			if (e == null || mc.player == null) {
				return;
			}
			Vec3 from = mc.player.getEyePosition();
			Vec3 to = e.getEyePosition().add(0, -0.05, 0);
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

	private interface LogTest {
		boolean ok(QuestLog log);
	}

	private void waitFor(ClientGameTestContext ctx, TestServerContext server, int ticks, LogTest test) {
		for (int t = 0; t < ticks && !test.ok(state(server)); t += 5) {
			ctx.waitTicks(5);
		}
	}

	private static QuestLog state(TestServerContext server) {
		return server.computeOnServer(s -> QuestManager.log(player(s)));
	}

	/** Objectif « avoir une épée » de la quête 2 : compté dans l'inventaire, comme le fait le jeu. */
	private static int weaponGoal(TestServerContext server) {
		return server.computeOnServer(s -> QuestManager.count(player(s), Quests.get(Quests.PREUVES).goals().get(0)));
	}

	/** Nombre de sabres d'abordage dans l'inventaire. */
	private static int count(TestServerContext server) {
		return server.computeOnServer(s -> {
			int n = 0;
			var inv = player(s).getInventory();
			for (int i = 0; i < inv.getContainerSize(); i++) {
				ItemStack it = inv.getItem(i);
				if (it.is(ModItems.MARINE_SABER)) {
					n += it.getCount();
				}
			}
			return n;
		});
	}

	private void shot(ClientGameTestContext ctx, String name) {
		shots++;
		ctx.takeScreenshot(String.format("forge_%02d_%s", shots, name));
	}

	private static void park(ClientGameTestContext ctx) {
		int[] size = ctx.computeOnClient(mc -> new int[] {mc.getWindow().getWidth(), mc.getWindow().getHeight()});
		ctx.getInput().setCursorPos(size[0] * 0.5, size[1] * 0.12);
	}

	private static void click(ClientGameTestContext ctx, Function<SelectionScreen, double[]> where) {
		double[] p = ctx.computeOnClient(mc -> {
			double[] g = where.apply((SelectionScreen) mc.gui.screen());
			double k = mc.getWindow().getGuiScale();
			return new double[] {g[0] * k, g[1] * k};
		});
		ctx.getInput().setCursorPos(p[0], p[1]);
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTicks(3);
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
		System.out.println("[FORGE] " + msg);
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
