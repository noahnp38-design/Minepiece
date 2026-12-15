package minepiece.noah.ability.gomu.gear5;

import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.Vec3;

/**
 * Commandes d'administration du Gear 5 (opérateurs) :
 *  /minepiece gear5 unlock | lock | awaken | activate | deactivate | reset [joueurs]
 *  /minepiece gear5 cooldown reset [joueurs]
 *  /minepiece gear5 testwave [rayon] [profondeur]   (onde de terrain sous les pieds, sans éveil)
 *  /minepiece gear5 testanimation <animation> [joueurs]   (rejoue une animation, sans gameplay)
 *  /minepiece gear5 status [joueur]
 * « awaken » rejoue la cinématique complète ; « reset » remet à zéro la progression du Gear 5 seulement.
 */
public final class Gear5Commands {
	private Gear5Commands() {}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		LiteralArgumentBuilder<CommandSourceStack> gear5 = Commands.literal("gear5");
		gear5.then(targets("unlock", p -> {
			Gear5.setSave(p, Gear5.save(p).withAwakened(true, Gear5.save(p).reviveUsed()));
			p.sendSystemMessage(Component.literal("§fGear 5 débloqué (B : base -> Gear Second -> Gear 5)."));
		}));
		gear5.then(targets("lock", p -> {
			Gear5.interrupt(p, false);
			Gear5.setSave(p, Gear5.save(p).withAwakened(false, Gear5.save(p).reviveUsed()));
		}));
		gear5.then(targets("awaken", p -> {
			if (p.level() instanceof ServerLevel level) {
				Gear5.interrupt(p, false);
				Gear5.startAwakening(level, p, false);
			}
		}));
		gear5.then(targets("activate", p -> Gear5.tryActivate(p, true)));
		gear5.then(targets("deactivate", p -> {
			if (Gear5.state(p).phase() == Gear5Timeline.ACTIVE) {
				Gear5.beginExit(p);
			} else {
				Gear5.interrupt(p, false);
			}
		}));
		gear5.then(targets("reset", Gear5::reset));
		gear5.then(Commands.literal("cooldown").then(targets("reset", p -> {
			Gear5.setSave(p, Gear5.save(p).clearCooldowns());
			if (Gear5.state(p).phase() == Gear5Timeline.EXHAUSTED) {
				Gear5.setState(p, Gear5State.NONE);
			}
			p.removeEffect(MobEffects.SLOWNESS);
			p.removeEffect(MobEffects.WEAKNESS);
		})));
		gear5.then(Commands.literal("testwave")
				.executes(ctx -> testWave(ctx, 5.0, 0.6))
				.then(Commands.argument("rayon", DoubleArgumentType.doubleArg(0.5, 25.0))
						.executes(ctx -> testWave(ctx, DoubleArgumentType.getDouble(ctx, "rayon"), 0.6))
						.then(Commands.argument("profondeur", DoubleArgumentType.doubleArg(0.02, 3.0))
								.executes(ctx -> testWave(ctx, DoubleArgumentType.getDouble(ctx, "rayon"),
										DoubleArgumentType.getDouble(ctx, "profondeur"))))));
		gear5.then(Commands.literal("testanimation")
				.then(Commands.argument("animation", StringArgumentType.word())
						.suggests((ctx, b) -> SharedSuggestionProvider.suggest(List.of(Gear5EventPayload.ANIMS), b))
						.executes(ctx -> testAnim(ctx, List.of(ctx.getSource().getPlayerOrException())))
						.then(Commands.argument("joueurs", EntityArgument.players())
								.executes(ctx -> testAnim(ctx, EntityArgument.getPlayers(ctx, "joueurs"))))));
		gear5.then(Commands.literal("status")
				.executes(ctx -> status(ctx.getSource(), ctx.getSource().getPlayerOrException()))
				.then(Commands.argument("joueur", EntityArgument.player())
						.executes(ctx -> status(ctx.getSource(), EntityArgument.getPlayer(ctx, "joueur")))));

		dispatcher.register(Commands.literal("minepiece")
				.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(gear5));
	}

	private static LiteralArgumentBuilder<CommandSourceStack> targets(String name, Consumer<ServerPlayer> action) {
		return Commands.literal(name)
				.executes(ctx -> apply(ctx, List.of(ctx.getSource().getPlayerOrException()), name, action))
				.then(Commands.argument("joueurs", EntityArgument.players())
						.executes(ctx -> apply(ctx, EntityArgument.getPlayers(ctx, "joueurs"), name, action)));
	}

	private static int apply(CommandContext<CommandSourceStack> ctx, Collection<ServerPlayer> players, String name,
			Consumer<ServerPlayer> action) {
		for (ServerPlayer p : players) {
			action.accept(p);
		}
		ctx.getSource().sendSuccess(() -> Component.literal("Gear 5 " + name + " : " + players.size() + " joueur(s)"), true);
		return players.size();
	}

	private static int testWave(CommandContext<CommandSourceStack> ctx, double radius, double depth) throws CommandSyntaxException {
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		if (!(p.level() instanceof ServerLevel level)) {
			return 0;
		}
		Vec3 c = p.position();
		long now = level.getGameTime();
		Gear5.send(level, p, null, new Gear5EventPayload(Gear5EventPayload.WAVE, p.getId(), c.x, c.y, c.z, (float) radius, (float) -depth,
				Gear5EventPayload.WAVE_BOWL, now, 1), c);
		Gear5.send(level, p, null, new Gear5EventPayload(Gear5EventPayload.WAVE, p.getId(), c.x, c.y, c.z, (float) (radius * 2.2),
				(float) (depth * 0.35), Gear5EventPayload.WAVE_RING, now + 4, 1), c);
		Gear5.sound(level, c, Gear5Sounds.LANDING, 1.0F, 1.0F);
		ctx.getSource().sendSuccess(() -> Component.literal(String.format("Onde de test : rayon %.1f, profondeur %.2f", radius, depth)), false);
		return 1;
	}

	private static int testAnim(CommandContext<CommandSourceStack> ctx, Collection<ServerPlayer> players) {
		String name = StringArgumentType.getString(ctx, "animation");
		int index = List.of(Gear5EventPayload.ANIMS).indexOf(name);
		if (index < 0) {
			ctx.getSource().sendFailure(Component.literal("Animation inconnue. Choix : " + String.join(", ", Gear5EventPayload.ANIMS)));
			return 0;
		}
		for (ServerPlayer p : players) {
			if (p.level() instanceof ServerLevel level) {
				Vec3 c = p.position();
				Gear5.send(level, p, null, new Gear5EventPayload(Gear5EventPayload.TEST_ANIM, p.getId(), c.x, c.y, c.z, index, 0.0F, 0.0F,
						level.getGameTime(), p.getRandom().nextInt()), c);
			}
		}
		ctx.getSource().sendSuccess(() -> Component.literal("Animation « " + name + " » jouée"), false);
		return players.size();
	}

	private static int status(CommandSourceStack src, ServerPlayer p) {
		Gear5Save s = Gear5.save(p);
		Gear5State st = Gear5.state(p);
		long now = p.level().getGameTime();
		src.sendSuccess(() -> Component.literal(String.format(
				"%s : éveillé=%s, résurrection consommée=%s, phase=%d (depuis %d ticks), technique=%d, recharge=%d s, épuisement=%d s",
				p.getName().getString(), s.awakened(), s.reviveUsed(), st.phase(), Math.max(0, now - st.phaseStart()), st.ability(),
				Math.max(0, (s.cooldownEnd() - now) / 20), Math.max(0, (s.exhaustEnd() - now) / 20))), false);
		return 1;
	}
}
