package minepiece.noah.quest;

import java.util.Collection;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * Commandes des quêtes (opérateurs) :
 *   /quete info [joueurs]                 quêtes en cours et finies, îles connues
 *   /quete reset [joueurs]                efface le journal (l'aventure recommence à la quête 1)
 *   /quete start &lt;quête&gt; [joueurs]   commence une quête
 *   /quete finish &lt;quête&gt; [joueurs]  termine une quête (avec ses récompenses)
 *   /quete lieu &lt;shells_town|loguetown&gt;    l'île de l'histoire est centrée ici (monde sans océan, carte faite main)
 *   /quete pnj &lt;makino|rika|forgeron&gt;   fait apparaître ce PNJ ici (ancien monde sans village de départ...)
 */
final class QuestCommands {
	private static final SuggestionProvider<CommandSourceStack> QUESTS =
			(ctx, b) -> SharedSuggestionProvider.suggest(Quests.all().stream().map(Quest::id), b);
	private static final SuggestionProvider<CommandSourceStack> PLACES =
			(ctx, b) -> SharedSuggestionProvider.suggest(new String[] {Quests.SHELLS_TOWN, Quests.LOGUETOWN}, b);
	private static final SuggestionProvider<CommandSourceStack> NPCS =
			(ctx, b) -> SharedSuggestionProvider.suggest(new String[] {StoryNpcs.MAKINO, StoryNpcs.RIKA, StoryNpcs.FORGERON}, b);

	private QuestCommands() {}

	static void register(CommandDispatcher<CommandSourceStack> d) {
		d.register(Commands.literal("quete")
				.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.literal("info")
						.executes(ctx -> info(ctx.getSource(), java.util.List.of(ctx.getSource().getPlayerOrException())))
						.then(Commands.argument("joueurs", EntityArgument.players())
								.executes(ctx -> info(ctx.getSource(), EntityArgument.getPlayers(ctx, "joueurs")))))
				.then(Commands.literal("reset")
						.executes(ctx -> reset(ctx.getSource(), java.util.List.of(ctx.getSource().getPlayerOrException())))
						.then(Commands.argument("joueurs", EntityArgument.players())
								.executes(ctx -> reset(ctx.getSource(), EntityArgument.getPlayers(ctx, "joueurs")))))
				.then(Commands.literal("start")
						.then(Commands.argument("quete", StringArgumentType.word()).suggests(QUESTS)
								.executes(ctx -> start(ctx.getSource(), StringArgumentType.getString(ctx, "quete"),
										java.util.List.of(ctx.getSource().getPlayerOrException()), false))
								.then(Commands.argument("joueurs", EntityArgument.players())
										.executes(ctx -> start(ctx.getSource(), StringArgumentType.getString(ctx, "quete"),
												EntityArgument.getPlayers(ctx, "joueurs"), false)))))
				.then(Commands.literal("finish")
						.then(Commands.argument("quete", StringArgumentType.word()).suggests(QUESTS)
								.executes(ctx -> start(ctx.getSource(), StringArgumentType.getString(ctx, "quete"),
										java.util.List.of(ctx.getSource().getPlayerOrException()), true))
								.then(Commands.argument("joueurs", EntityArgument.players())
										.executes(ctx -> start(ctx.getSource(), StringArgumentType.getString(ctx, "quete"),
												EntityArgument.getPlayers(ctx, "joueurs"), true)))))
				.then(Commands.literal("lieu")
						.then(Commands.argument("ile", StringArgumentType.word()).suggests(PLACES)
								.executes(ctx -> place(ctx.getSource(), StringArgumentType.getString(ctx, "ile")))))
				.then(Commands.literal("pnj")
						.then(Commands.argument("pnj", StringArgumentType.word()).suggests(NPCS)
								.executes(ctx -> npc(ctx.getSource(), StringArgumentType.getString(ctx, "pnj"))))));
	}

	private static int info(CommandSourceStack src, Collection<ServerPlayer> players) {
		for (ServerPlayer p : players) {
			QuestLog log = QuestManager.log(p);
			src.sendSuccess(() -> Component.literal("§6" + p.getName().getString() + "§7 : en cours " + log.active() + ", finies " + log.done()), false);
		}
		src.sendSuccess(() -> Component.literal("§7Îles : " + StoryPlaces.describe(src.getServer().overworld())), false);
		return players.size();
	}

	private static int reset(CommandSourceStack src, Collection<ServerPlayer> players) {
		for (ServerPlayer p : players) {
			QuestManager.reset(p);
		}
		src.sendSuccess(() -> Component.literal("Journal de quêtes effacé (" + players.size() + " joueur(s))."), true);
		return players.size();
	}

	private static int start(CommandSourceStack src, String id, Collection<ServerPlayer> players, boolean finish) throws CommandSyntaxException {
		Quest q = Quests.get(id);
		if (q == null) {
			src.sendFailure(Component.literal("Quête inconnue : " + id));
			return 0;
		}
		for (ServerPlayer p : players) {
			if (finish) {
				QuestManager.forceComplete(p, q);
			} else {
				QuestManager.forceStart(p, q);
			}
		}
		src.sendSuccess(() -> Component.literal((finish ? "Quête terminée : " : "Quête commencée : ") + id), true);
		return players.size();
	}

	private static int place(CommandSourceStack src, String id) throws CommandSyntaxException {
		if (StoryPlaces.island(id) == null) {
			src.sendFailure(Component.literal("Île inconnue : " + id + " (shells_town ou loguetown)"));
			return 0;
		}
		ServerPlayer p = src.getPlayerOrException();
		ServerLevel overworld = src.getServer().overworld();
		if (p.level() != overworld) {
			src.sendFailure(Component.literal("À faire dans l'Overworld."));
			return 0;
		}
		BlockPos pos = p.blockPosition();
		StoryPlaces.override(overworld, id, pos);
		src.sendSuccess(() -> Component.literal("Île " + id + " centrée en " + pos.toShortString()), true);
		return 1;
	}

	private static int npc(CommandSourceStack src, String id) throws CommandSyntaxException {
		ServerPlayer p = src.getPlayerOrException();
		var mob = StoryPlaces.summon((ServerLevel) p.level(), id, p.blockPosition(), p.getYRot() + 180.0F);
		if (mob == null) {
			src.sendFailure(Component.literal("PNJ inconnu : " + id + " (makino, rika ou forgeron)"));
			return 0;
		}
		src.sendSuccess(() -> Component.literal("PNJ " + id + " placé."), true);
		return 1;
	}
}
