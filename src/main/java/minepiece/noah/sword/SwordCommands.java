package minepiece.noah.sword;

import java.util.Locale;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * /sabres : fenêtre d'équipement pour tous ; apprendre / oublier un style pour les opérateurs, en attendant les maîtres
 * d'armes qui l'enseigneront en jeu.
 * <pre>
 *   /sabres                                    ouvre la fenêtre d'équipement
 *   /sabres etat [joueur]                      sabres équipés, styles appris, état du dégainage
 *   /sabres apprendre &lt;style|tout&gt; [joueur]   (opérateur)
 *   /sabres oublier &lt;style|tout&gt; [joueur]     (opérateur)
 * </pre>
 */
final class SwordCommands {
	private SwordCommands() {}

	static void init() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
			LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("sabres")
					.executes(ctx -> {
						SwordNet.openMenu(ctx.getSource().getPlayerOrException());
						return 1;
					})
					.then(Commands.literal("etat")
							.executes(ctx -> state(ctx.getSource(), ctx.getSource().getPlayerOrException()))
							.then(Commands.argument("joueur", EntityArgument.player())
									.executes(ctx -> state(ctx.getSource(), EntityArgument.getPlayer(ctx, "joueur")))));
			LiteralArgumentBuilder<CommandSourceStack> learn = Commands.literal("apprendre").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS));
			LiteralArgumentBuilder<CommandSourceStack> forget = Commands.literal("oublier").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS));
			for (SwordStyle s : SwordStyle.values()) {
				String name = s.name().toLowerCase(Locale.ROOT);
				learn.then(Commands.literal(name)
						.executes(ctx -> learn(ctx.getSource(), ctx.getSource().getPlayerOrException(), s, true))
						.then(Commands.argument("joueur", EntityArgument.player())
								.executes(ctx -> learn(ctx.getSource(), EntityArgument.getPlayer(ctx, "joueur"), s, true))));
				forget.then(Commands.literal(name)
						.executes(ctx -> learn(ctx.getSource(), ctx.getSource().getPlayerOrException(), s, false))
						.then(Commands.argument("joueur", EntityArgument.player())
								.executes(ctx -> learn(ctx.getSource(), EntityArgument.getPlayer(ctx, "joueur"), s, false))));
			}
			learn.then(Commands.literal("tout")
					.executes(ctx -> all(ctx.getSource(), ctx.getSource().getPlayerOrException(), true))
					.then(Commands.argument("joueur", EntityArgument.player())
							.executes(ctx -> all(ctx.getSource(), EntityArgument.getPlayer(ctx, "joueur"), true))));
			forget.then(Commands.literal("tout")
					.executes(ctx -> all(ctx.getSource(), ctx.getSource().getPlayerOrException(), false))
					.then(Commands.argument("joueur", EntityArgument.player())
							.executes(ctx -> all(ctx.getSource(), EntityArgument.getPlayer(ctx, "joueur"), false))));
			dispatcher.register(root.then(learn).then(forget));
		});
	}

	private static int learn(CommandSourceStack src, ServerPlayer p, SwordStyle style, boolean learn) {
		SwordData.Mastery m = SwordGear.mastery(p);
		SwordGear.setMastery(p, learn ? m.learn(style) : m.forget(style));
		src.sendSuccess(() -> Component.literal((learn ? "Style appris : " : "Style oublié : ") + style.displayName + " ("
				+ p.getName().getString() + ")").withStyle(ChatFormatting.GOLD), true);
		return 1;
	}

	private static int all(CommandSourceStack src, ServerPlayer p, boolean learn) {
		SwordData.Mastery m = SwordGear.mastery(p);
		for (SwordStyle s : SwordStyle.values()) m = learn ? m.learn(s) : m.forget(s);
		SwordGear.setMastery(p, m);
		src.sendSuccess(() -> Component.literal((learn ? "Tous les styles de sabre appris" : "Styles de sabre oubliés") + " ("
				+ p.getName().getString() + ")").withStyle(ChatFormatting.GOLD), true);
		return 1;
	}

	private static int state(CommandSourceStack src, ServerPlayer p) {
		SwordData.Slots slots = SwordGear.slots(p);
		StringBuilder b = new StringBuilder("Sabres de " + p.getName().getString() + " :");
		String[] names = {"principal", "secondaire", "troisième"};
		for (int i = 0; i < SwordData.SLOT_COUNT; i++) {
			ItemStack s = slots.get(i);
			b.append("\n  ").append(names[i]).append(" : ").append(s.isEmpty() ? "-" : s.getHoverName().getString()
					+ (s.isDamageableItem() ? " (" + (s.getMaxDamage() - s.getDamageValue()) + "/" + s.getMaxDamage() + ")" : ""));
		}
		b.append("\n  styles maîtrisés :");
		for (SwordStyle s : SwordStyle.values()) {
			if (SwordGear.knows(p, s)) b.append(' ').append(s.displayName).append(SwordGear.usable(p, s) ? "" : " (manque des sabres)");
		}
		SwordStyle active = SwordGear.activeStyle(p);
		b.append("\n  style actif : ").append(active == null ? "-" : active.displayName);
		b.append("\n  état : ").append(SwordGear.state(p).name());
		src.sendSuccess(() -> Component.literal(b.toString()), false);
		return 1;
	}
}
