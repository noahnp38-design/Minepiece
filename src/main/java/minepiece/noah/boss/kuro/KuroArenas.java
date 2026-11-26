package minepiece.noah.boss.kuro;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.entity.ModEntities;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Arènes du Capitaine Kuro (Syrup Village...) : définies dans config/minepiece-kuro.json (liste "arenas") ou avec
 * /kuro arena add. Quand un joueur approche d'une arène, Kuro y apparaît endormi à son poste ; il se réveille (animation
 * d'apparition) dès qu'un joueur entre dans le rayon de déclenchement ou le frappe. Il ne quitte pas l'arène. Après sa
 * défaite il ne revient pas (respawnMinutes = -1) ou revient après le délai choisi. Les joueurs qui l'ont vaincu reçoivent
 * kuro_defeated = vrai (condition « boss vaincu » pour la suite de l'aventure). Solo et multijoueur.
 *
 * Commandes (administrateurs) :
 *   /kuro summon                          invoque Kuro ici (test : ce point devient son poste)
 *   /kuro arena add <nom> [rayon] [déclenchement] [minutes avant retour, -1 = jamais]   arène à ta position
 *   /kuro arena remove <nom>   /kuro arena list   /kuro arena reset <nom> (le rend de nouveau disponible)
 *   /kuro reload                          relit config/minepiece-kuro.json
 */
public final class KuroArenas {
	private KuroArenas() {}

	public static void init() {
		ServerLifecycleEvents.SERVER_STARTING.register(server -> KuroConfig.load());
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 40 == 0) {
				for (ServerLevel level : server.getAllLevels()) {
					tick(level);
				}
			}
		});
	}

	private static void tick(ServerLevel level) {
		String dim = level.dimension().identifier().toString();
		for (KuroConfig.Arena a : KuroConfig.get().arenas) {
			if (!dim.equals(a.dimension)) continue;
			Vec3 c = new Vec3(a.x + 0.5, a.y, a.z + 0.5);
			if (!level.hasChunkAt(BlockPos.containing(c))) continue;
			boolean playerNear = !level.getPlayers(p -> !p.isSpectator() && p.position().distanceTo(c) < a.trigger + 24).isEmpty();
			if (!playerNear) continue;
			List<KuroEntity> alive = level.getEntities(ModEntities.KURO, new AABB(c, c).inflate(a.radius + 64),
					k -> a.name.equals(k.arenaName()));
			if (!alive.isEmpty()) continue;
			Long defeated = defeats(level).get(a.name);
			if (defeated != null && (a.respawnMinutes < 0 || level.getGameTime() - defeated < a.respawnMinutes * 1200L)) continue;
			KuroEntity kuro = ModEntities.KURO.create(level, EntitySpawnReason.EVENT);
			if (kuro == null) continue;
			kuro.snapTo(c.x, c.y, c.z, 0.0F, 0.0F);
			kuro.setArena(a.name, BlockPos.containing(c), a.radius, a.trigger, true);
			level.addFreshEntity(kuro);
		}
	}

	private static Map<String, Long> defeats(ServerLevel level) {
		Map<String, Long> m = level.getServer().overworld().getAttached(ModAttachments.KURO_ARENAS);
		return m == null ? Map.of() : m;
	}

	/** Appelé à la mort de Kuro. */
	public static void onDefeated(ServerLevel level, String arena) {
		if (arena == null || arena.isEmpty()) return;
		Map<String, Long> m = new HashMap<>(defeats(level));
		m.put(arena, level.getGameTime());
		level.getServer().overworld().setAttached(ModAttachments.KURO_ARENAS, m);
	}

	// ------------------------------------------------------------------ commandes

	public static void register(CommandDispatcher<CommandSourceStack> d) {
		d.register(Commands.literal("kuro")
				.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.literal("summon").executes(KuroArenas::summon))
				.then(Commands.literal("reload").executes(ctx -> {
					KuroConfig.load();
					ctx.getSource().sendSuccess(() -> Component.literal("Config de Kuro rechargée."), true);
					return 1;
				}))
				.then(Commands.literal("arena")
						.then(Commands.literal("list").executes(KuroArenas::list))
						.then(Commands.literal("add")
								.then(Commands.argument("nom", StringArgumentType.word())
										.executes(ctx -> add(ctx, KuroConfig.get().arenaRadius, KuroConfig.get().triggerRadius, -1))
										.then(Commands.argument("rayon", DoubleArgumentType.doubleArg(6, 128))
												.executes(ctx -> add(ctx, DoubleArgumentType.getDouble(ctx, "rayon"), KuroConfig.get().triggerRadius, -1))
												.then(Commands.argument("declenchement", DoubleArgumentType.doubleArg(2, 64))
														.executes(ctx -> add(ctx, DoubleArgumentType.getDouble(ctx, "rayon"),
																DoubleArgumentType.getDouble(ctx, "declenchement"), -1))
														.then(Commands.argument("minutes", IntegerArgumentType.integer(-1, 100000))
																.executes(ctx -> add(ctx, DoubleArgumentType.getDouble(ctx, "rayon"),
																		DoubleArgumentType.getDouble(ctx, "declenchement"),
																		IntegerArgumentType.getInteger(ctx, "minutes"))))))))
						.then(Commands.literal("remove")
								.then(Commands.argument("nom", StringArgumentType.word()).executes(KuroArenas::remove)))
						.then(Commands.literal("reset")
								.then(Commands.argument("nom", StringArgumentType.word()).executes(KuroArenas::reset)))));
	}

	private static int summon(CommandContext<CommandSourceStack> ctx) {
		CommandSourceStack src = ctx.getSource();
		ServerLevel level = src.getLevel();
		KuroEntity kuro = ModEntities.KURO.create(level, EntitySpawnReason.COMMAND);
		if (kuro == null) return 0;
		Vec3 p = src.getPosition();
		kuro.snapTo(p.x, p.y, p.z, src.getRotation().y, 0.0F);
		kuro.setArena("", BlockPos.containing(p), KuroConfig.get().arenaRadius, KuroConfig.get().triggerRadius, false);
		level.addFreshEntity(kuro);
		kuro.wakeUp();
		src.sendSuccess(() -> Component.literal("Capitaine Kuro invoqué (arène de " + (int) KuroConfig.get().arenaRadius
				+ " blocs autour d'ici). Il ignore les joueurs en Créatif."), true);
		return 1;
	}

	private static int add(CommandContext<CommandSourceStack> ctx, double radius, double trigger, int minutes) {
		CommandSourceStack src = ctx.getSource();
		String name = StringArgumentType.getString(ctx, "nom");
		BlockPos pos = BlockPos.containing(src.getPosition());
		KuroConfig.get().arenas.removeIf(a -> a.name.equals(name));
		KuroConfig.Arena a = new KuroConfig.Arena();
		a.name = name;
		a.dimension = src.getLevel().dimension().identifier().toString();
		a.x = pos.getX();
		a.y = pos.getY();
		a.z = pos.getZ();
		a.radius = radius;
		a.trigger = Math.min(trigger, radius);
		a.respawnMinutes = minutes;
		KuroConfig.get().arenas.add(a);
		KuroConfig.save();
		String back = minutes < 0 ? ", ne revient pas après sa défaite." : ", revient " + minutes + " min après sa défaite.";
		src.sendSuccess(() -> Component.literal("Arène « " + name + " » : poste de Kuro en " + pos.toShortString() + ", rayon "
				+ (int) radius + ", déclenchement " + (int) a.trigger + back), true);
		return 1;
	}

	private static int remove(CommandContext<CommandSourceStack> ctx) {
		String name = StringArgumentType.getString(ctx, "nom");
		boolean ok = KuroConfig.get().arenas.removeIf(a -> a.name.equals(name));
		KuroConfig.save();
		ctx.getSource().sendSuccess(() -> Component.literal(ok ? "Arène « " + name + " » supprimée." : "Aucune arène « " + name + " »."), false);
		return ok ? 1 : 0;
	}

	private static int reset(CommandContext<CommandSourceStack> ctx) {
		String name = StringArgumentType.getString(ctx, "nom");
		ServerLevel ow = ctx.getSource().getServer().overworld();
		Map<String, Long> m = new HashMap<>(defeats(ow));
		m.remove(name);
		ow.setAttached(ModAttachments.KURO_ARENAS, m);
		ctx.getSource().sendSuccess(() -> Component.literal("Kuro est de nouveau disponible dans l'arène « " + name + " »."), true);
		return 1;
	}

	private static int list(CommandContext<CommandSourceStack> ctx) {
		List<KuroConfig.Arena> arenas = KuroConfig.get().arenas;
		if (arenas.isEmpty()) {
			ctx.getSource().sendSuccess(() -> Component.literal("Aucune arène. Place-toi au poste de Kuro et fais /kuro arena add syrup_village"), false);
			return 0;
		}
		Map<String, Long> m = defeats(ctx.getSource().getServer().overworld());
		for (KuroConfig.Arena a : arenas) {
			String state = m.containsKey(a.name) ? "vaincu" : "disponible";
			ctx.getSource().sendSuccess(() -> Component.literal("- " + a.name + " : " + a.x + " " + a.y + " " + a.z + " (" + a.dimension
					+ "), rayon " + (int) a.radius + ", " + state), false);
		}
		return arenas.size();
	}
}
