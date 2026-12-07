package minepiece.noah.sword.tech;

import java.util.List;
import java.util.Locale;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;

import minepiece.noah.sword.SwordData;
import minepiece.noah.sword.SwordGear;
import minepiece.noah.sword.SwordStyle;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * Commandes des techniques (ajoutées à /sabres) :
 * <pre>
 *   /sabres techniques [joueur]                         maîtrise et techniques équipées
 *   /sabres maitrise &lt;style&gt; &lt;niveau&gt; [joueur]          (opérateur) fixe le niveau de maîtrise (1-100)
 *   /sabres equiper &lt;style&gt; &lt;touche 1-4&gt; &lt;id&gt; [joueur]  (opérateur) équipe une technique débloquée
 *   /sabres recharger [joueur]                          (opérateur) recharges à zéro, endurance pleine
 *   /sabres debloquer [joueur]                          (opérateur) les trois styles appris, maîtrise 100 partout :
 *                                                       toutes les techniques débloquées (et équipées si touches vides)
 *   /sabres xp &lt;style|tout&gt; &lt;quantité&gt; [joueur]         (opérateur) ajoute de l'xp de maîtrise (montées de niveau,
 *                                                       nouvelles techniques annoncées comme en jeu)
 * </pre>
 */
final class TechCommands {
	private TechCommands() {}

	static void init() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
			LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("sabres");
			root.then(Commands.literal("techniques")
					.executes(ctx -> show(ctx.getSource(), ctx.getSource().getPlayerOrException()))
					.then(Commands.argument("joueur", EntityArgument.player())
							.executes(ctx -> show(ctx.getSource(), EntityArgument.getPlayer(ctx, "joueur")))));
			LiteralArgumentBuilder<CommandSourceStack> mastery = Commands.literal("maitrise").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS));
			LiteralArgumentBuilder<CommandSourceStack> equip = Commands.literal("equiper").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS));
			for (SwordStyle s : SwordStyle.values()) {
				String name = s.name().toLowerCase(Locale.ROOT);
				mastery.then(Commands.literal(name).then(Commands.argument("niveau", IntegerArgumentType.integer(1, TechData.MAX_LEVEL))
						.executes(ctx -> level(ctx.getSource(), ctx.getSource().getPlayerOrException(), s, IntegerArgumentType.getInteger(ctx, "niveau")))
						.then(Commands.argument("joueur", EntityArgument.player())
								.executes(ctx -> level(ctx.getSource(), EntityArgument.getPlayer(ctx, "joueur"), s, IntegerArgumentType.getInteger(ctx, "niveau"))))));
				equip.then(Commands.literal(name).then(Commands.argument("touche", IntegerArgumentType.integer(1, TechData.SLOTS))
						.then(Commands.argument("id", StringArgumentType.word())
								.suggests((c, b) -> SharedSuggestionProvider.suggest(SwordTechs.of(s).stream().map(TechDef::id), b))
								.executes(ctx -> equip(ctx.getSource(), ctx.getSource().getPlayerOrException(), s, IntegerArgumentType.getInteger(ctx, "touche"),
										StringArgumentType.getString(ctx, "id")))
								.then(Commands.argument("joueur", EntityArgument.player())
										.executes(ctx -> equip(ctx.getSource(), EntityArgument.getPlayer(ctx, "joueur"), s,
												IntegerArgumentType.getInteger(ctx, "touche"), StringArgumentType.getString(ctx, "id")))))));
			}
			root.then(mastery).then(equip);
			root.then(Commands.literal("recharger").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
					.executes(ctx -> refill(ctx.getSource(), ctx.getSource().getPlayerOrException()))
					.then(Commands.argument("joueur", EntityArgument.player())
							.executes(ctx -> refill(ctx.getSource(), EntityArgument.getPlayer(ctx, "joueur")))));
			root.then(Commands.literal("debloquer").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
					.executes(ctx -> unlockAll(ctx.getSource(), ctx.getSource().getPlayerOrException()))
					.then(Commands.argument("joueur", EntityArgument.player())
							.executes(ctx -> unlockAll(ctx.getSource(), EntityArgument.getPlayer(ctx, "joueur")))));
			LiteralArgumentBuilder<CommandSourceStack> xp = Commands.literal("xp").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS));
			for (SwordStyle s : SwordStyle.values()) xp.then(xpBranch(s.name().toLowerCase(Locale.ROOT), List.of(s)));
			xp.then(xpBranch("tout", List.of(SwordStyle.values())));
			root.then(xp);
			dispatcher.register(root);
		});
	}

	/** Branche de /sabres xp : &lt;nom&gt; &lt;quantité&gt; [joueur]. */
	private static LiteralArgumentBuilder<CommandSourceStack> xpBranch(String name, List<SwordStyle> styles) {
		return Commands.literal(name).then(Commands.argument("quantite", IntegerArgumentType.integer(1, 100_000))
				.executes(ctx -> xp(ctx.getSource(), ctx.getSource().getPlayerOrException(), styles, IntegerArgumentType.getInteger(ctx, "quantite")))
				.then(Commands.argument("joueur", EntityArgument.player())
						.executes(ctx -> xp(ctx.getSource(), EntityArgument.getPlayer(ctx, "joueur"), styles,
								IntegerArgumentType.getInteger(ctx, "quantite")))));
	}

	private static int show(CommandSourceStack src, ServerPlayer p) {
		StringBuilder b = new StringBuilder("Techniques de " + p.getName().getString() + " (endurance "
				+ Math.round(SwordSkills.stamina(p)) + ") :");
		TechData.Skills s = SwordSkills.get(p);
		for (SwordStyle st : SwordStyle.values()) {
			int lv = s.level(st);
			b.append("\n  ").append(st.displayName).append(" niveau ").append(lv)
					.append(lv >= TechData.MAX_LEVEL ? " (max)" : " (xp " + (s.xp(st) - TechData.xpFor(lv)) + " / " + TechData.xpToNext(lv) + ")")
					.append(SwordSkills.styleOpen(p, st) ? "" : " (style non appris)").append(" :");
			for (int k = 0; k < TechData.SLOTS; k++) {
				TechDef t = SwordTechs.get(s.slot(st, k));
				b.append(" [").append("WXCV".charAt(k)).append(' ').append(t == null ? "-" : t.name()).append(']');
			}
		}
		src.sendSuccess(() -> Component.literal(b.toString()), false);
		return 1;
	}

	private static int level(CommandSourceStack src, ServerPlayer p, SwordStyle style, int level) {
		SwordSkills.setLevel(p, style, level);
		src.sendSuccess(() -> Component.literal("Maîtrise " + style.displayName + " : niveau " + level + " (" + p.getName().getString() + ")")
				.withStyle(ChatFormatting.GOLD), true);
		return 1;
	}

	private static int equip(CommandSourceStack src, ServerPlayer p, SwordStyle style, int key, String id) {
		TechDef t = SwordTechs.get(id);
		if (t == null || t.style() != style || !SwordSkills.unlocked(p, t)) {
			src.sendFailure(Component.literal("Technique inconnue, d'un autre style ou pas encore débloquée : " + id));
			return 0;
		}
		SwordSkills.equip(p, style, key - 1, id);
		src.sendSuccess(() -> Component.literal(t.name() + " équipée sur la touche " + "WXCV".charAt(key - 1)), false);
		return 1;
	}

	/** Les trois styles appris et maîtrisés au niveau 100 : toutes les techniques débloquées. */
	private static int unlockAll(CommandSourceStack src, ServerPlayer p) {
		SwordData.Mastery m = SwordGear.mastery(p);
		for (SwordStyle s : SwordStyle.values()) m = m.learn(s);
		SwordGear.setMastery(p, m);
		int count = 0;
		for (SwordStyle s : SwordStyle.values()) {
			SwordSkills.setLevel(p, s, TechData.MAX_LEVEL);
			count += SwordTechs.of(s).size();
		}
		TechRunner.resetCooldowns(p);
		p.setAttached(TechData.STAMINA, TechData.STAMINA_MAX);
		final int n = count;
		src.sendSuccess(() -> Component.literal("Styles de sabre débloqués : Ittoryu, Nitoryu, Santoryu au niveau " + TechData.MAX_LEVEL + ", " + n
				+ " techniques (" + p.getName().getString() + ")").withStyle(ChatFormatting.GOLD), true);
		if (!SwordGear.isSwordsman(p)) {
			src.sendSuccess(() -> Component.literal("Attention : " + p.getName().getString()
					+ " n'a pas le style de combat Épéiste : les styles de sabre ne servent qu'aux épéistes.").withStyle(ChatFormatting.RED), false);
		}
		int swords = SwordGear.slots(p).count();
		if (swords < SwordStyle.SANTORYU.swords) {
			src.sendSuccess(() -> Component.literal("Sabres équipés : " + swords + " (2 pour le Nitoryu, 3 pour le Santoryu ; équipement avec /sabres)")
					.withStyle(ChatFormatting.GRAY), false);
		}
		return 1;
	}

	/** Ajoute de l'xp de maîtrise aux styles donnés (montées de niveau et nouvelles techniques annoncées au joueur). */
	private static int xp(CommandSourceStack src, ServerPlayer p, List<SwordStyle> styles, int amount) {
		StringBuilder b = new StringBuilder();
		for (SwordStyle s : styles) {
			SwordSkills.addXp(p, s, amount);
			b.append(b.isEmpty() ? "" : ", ").append(s.displayName).append(" niveau ").append(SwordSkills.level(p, s));
		}
		src.sendSuccess(() -> Component.literal("+" + amount + " xp de maîtrise (" + p.getName().getString() + ") : " + b)
				.withStyle(ChatFormatting.GOLD), true);
		return 1;
	}

	private static int refill(CommandSourceStack src, ServerPlayer p) {
		TechRunner.resetCooldowns(p);
		p.setAttached(TechData.STAMINA, TechData.STAMINA_MAX);
		src.sendSuccess(() -> Component.literal("Recharges et endurance remises à neuf (" + p.getName().getString() + ")"), false);
		return 1;
	}
}
