package minepiece.noah.style;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import minepiece.noah.ability.blackleg.BlackLegStyle;
import minepiece.noah.ability.galaxy.GalaxyStyle;
import minepiece.noah.data.CombatStyle;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.data.PlayerProfile;
import minepiece.noah.item.ModItems;
import minepiece.noah.sword.DrawState;
import minepiece.noah.sword.SwordGear;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Un seul style de combat à la fois (Épéiste, Jambe Noire, Galaxy Style...). Le fruit du démon n'est jamais concerné : un
 * fruit et un style vont toujours ensemble.
 * <p>
 * Où vit chaque style (le travail de chaque style n'a pas bougé) :
 * <ul>
 *   <li>Jambe Noire : BlackLegStyle.LEARNED ; Galaxy Style : GalaxyStyle.LEARNED (page R, touches, HUD) ;</li>
 *   <li>Épéiste : PlayerProfile.combatStyle == SWORDSMAN (SwordGear.isSwordsman : styles et techniques de sabre).</li>
 * </ul>
 * Le profil recopie toujours le style tenu (combatStyle ; NONE sans style : un nouveau personnage n'en a pas).
 * <p>
 * Toutes les voies d'obtention aboutissent à {@link #set} (BlackLegStyle.learn, GalaxyStyle.learn, commande /style) : les
 * autres styles sont oubliés. Les gestes du joueur demandent d'abord confirmation : parchemins ({@link #confirmScroll} :
 * refaire clic droit dans les 5 s), Zeff pour la Jambe Noire et Kenji, le maître d'armes du dojo du village, pour l'Épéiste
 * (avertissement dans le dialogue, bouton Accepter : ZeffTrial, SwordsmanTrial), /style (relancer la commande).
 * <p>
 * À la connexion, {@link #normalize} ramène à un seul style un joueur qui en avait plusieurs (monde d'avant cette règle) :
 * la Jambe Noire passe avant le Galaxy Style, qui passe avant l'Épéiste ; le parchemin d'un style retiré est rendu.
 */
public final class CombatStyles {
	/** Délai pour confirmer avec le parchemin (refaire clic droit) et avec la commande (la relancer), en ticks. */
	public static final int SCROLL_WINDOW = 100, COMMAND_WINDOW = 200;
	/**
	 * Clic droit maintenu : le client renvoie l'utilisation toutes les 4 ticks. Deux utilisations aussi rapprochées sont le
	 * même appui (pas une confirmation) : il faut relâcher puis cliquer de nouveau.
	 */
	private static final int HOLD_GAP = 7;

	/** Avertissement en attente : style voulu, tick de l'avertissement, dernier geste reçu (ticks du serveur). */
	private record Pending(CombatStyle style, int warnedAt, int lastSeen) {}

	private static final Map<UUID, Pending> SCROLL_PENDING = new HashMap<>();
	private static final Map<UUID, Pending> COMMAND_PENDING = new HashMap<>();

	/** Ordre de priorité (le premier tenu est gardé par normalize) et noms de la commande /style. */
	private static final CombatStyle[] PRIORITY = {CombatStyle.BLACK_LEG, CombatStyle.GALAXY, CombatStyle.SWORDSMAN,
			CombatStyle.FISHMAN_KARATE, CombatStyle.SNIPER};

	private CombatStyles() {}

	public static void init() {
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> normalize(handler.getPlayer()));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			SCROLL_PENDING.remove(handler.getPlayer().getUUID());
			COMMAND_PENDING.remove(handler.getPlayer().getUUID());
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
			LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("style")
					.executes(ctx -> show(ctx.getSource(), ctx.getSource().getPlayerOrException()));
			String[] names = {"aucun", "epeiste", "jambe_noire", "galaxy"};
			CombatStyle[] styles = {CombatStyle.NONE, CombatStyle.SWORDSMAN, CombatStyle.BLACK_LEG, CombatStyle.GALAXY};
			for (int i = 0; i < names.length; i++) {
				CombatStyle s = styles[i];
				root.then(Commands.literal(names[i]).requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
						.executes(ctx -> command(ctx.getSource(), ctx.getSource().getPlayerOrException(), s))
						.then(Commands.argument("joueur", EntityArgument.player())
								.executes(ctx -> command(ctx.getSource(), EntityArgument.getPlayer(ctx, "joueur"), s))));
			}
			dispatcher.register(root);
		});
	}

	// ------------------------------------------------------------------ lecture

	/** Style de combat du joueur (un seul) ; NONE s'il n'en a pas. */
	public static CombatStyle current(Player p) {
		List<CombatStyle> h = held(p);
		return h.isEmpty() ? CombatStyle.NONE : h.get(0);
	}

	/**
	 * Styles tenus, du plus prioritaire au moins prioritaire. Un seul normalement ; plusieurs seulement dans un monde
	 * d'avant la règle, jusqu'à la connexion suivante (normalize).
	 */
	public static List<CombatStyle> held(Player p) {
		List<CombatStyle> out = new ArrayList<>(2);
		if (Boolean.TRUE.equals(p.getAttached(BlackLegStyle.LEARNED))) {
			out.add(CombatStyle.BLACK_LEG);
		}
		if (Boolean.TRUE.equals(p.getAttached(GalaxyStyle.LEARNED))) {
			out.add(CombatStyle.GALAXY);
		}
		PlayerProfile profile = p.getAttached(ModAttachments.PROFILE);
		CombatStyle s = profile == null ? CombatStyle.NONE : profile.combatStyle();
		// Jambe Noire et Galaxy ne comptent que par leur marque d'apprentissage (un profil seul ne les donne pas)
		if (s != CombatStyle.NONE && s != CombatStyle.BLACK_LEG && s != CombatStyle.GALAXY) {
			out.add(s);
		}
		return out;
	}

	/** Ce que le joueur oublierait en prenant ce style (vide : rien à confirmer). */
	public static List<CombatStyle> wouldLose(Player p, CombatStyle style) {
		List<CombatStyle> lose = held(p);
		lose.remove(style);
		return lose;
	}

	// ------------------------------------------------------------------ changement de style

	/**
	 * Le joueur prend ce style, et lui seul (NONE : aucun style). Les autres sont oubliés : technique en cours annulée,
	 * Diable Jambe éteinte, sabres rangés. Rien n'est demandé ici (les confirmations se font avant). Le fruit du démon,
	 * les sabres équipés et les niveaux de maîtrise ne sont jamais touchés. Renvoie les styles oubliés.
	 */
	public static List<CombatStyle> set(ServerPlayer p, CombatStyle style) {
		List<CombatStyle> lost = wouldLose(p, style);
		if (lost.contains(CombatStyle.BLACK_LEG)) {
			BlackLegStyle.unlearn(p);
		}
		if (lost.contains(CombatStyle.GALAXY)) {
			GalaxyStyle.unlearn(p);
		}
		if (style == CombatStyle.BLACK_LEG) {
			p.setAttached(BlackLegStyle.LEARNED, true);
		} else if (style == CombatStyle.GALAXY) {
			p.setAttached(GalaxyStyle.LEARNED, true);
		}
		PlayerProfile profile = p.getAttached(ModAttachments.PROFILE);
		if (profile != null && profile.combatStyle() != style) {
			p.setAttached(ModAttachments.PROFILE, new PlayerProfile(profile.race(), profile.faction(), style));
		}
		if (lost.contains(CombatStyle.SWORDSMAN) && SwordGear.state(p) == DrawState.DRAWN) {
			SwordGear.sheatheNow(p);   // plus épéiste : les sabres dégainés pour un style de sabre sont rangés
		}
		SCROLL_PENDING.remove(p.getUUID());
		COMMAND_PENDING.remove(p.getUUID());
		return lost;
	}

	/** Comme set, et le joueur est prévenu des styles oubliés (parchemins, Zeff). */
	public static List<CombatStyle> learn(ServerPlayer p, CombatStyle style) {
		List<CombatStyle> lost = set(p, style);
		if (!lost.isEmpty()) {
			p.sendSystemMessage(Component.translatable("message.minepiece.style.forgot", names(lost)).withStyle(ChatFormatting.YELLOW));
		}
		return lost;
	}

	/**
	 * Parchemin lu (clic droit) : true si le joueur peut apprendre ce style tout de suite (il n'en a pas d'autre, ou il
	 * vient de confirmer). Sinon un avertissement dans le chat : style qui serait oublié, fruit gardé, refaire clic droit
	 * dans les 5 s ; false (le parchemin n'est pas consommé).
	 */
	public static boolean confirmScroll(ServerPlayer p, CombatStyle style) {
		List<CombatStyle> lose = wouldLose(p, style);
		if (lose.isEmpty()) {
			return true;
		}
		switch (answer(SCROLL_PENDING, p, style, SCROLL_WINDOW, HOLD_GAP)) {
			case YES -> {
				return true;
			}
			case WARN -> {
				p.sendSystemMessage(Component.translatable("message.minepiece.style.confirm",
						Component.translatable(style.translationKey()), names(lose)).withStyle(ChatFormatting.GOLD));
				p.sendSystemMessage(Component.translatable("message.minepiece.style.confirm.scroll", SCROLL_WINDOW / 20)
						.withStyle(ChatFormatting.GRAY));
			}
			default -> { }
		}
		return false;
	}

	private enum Answer { YES, WARN, WAIT }

	/**
	 * YES : même geste refait (même style, bouton relâché entre les deux) moins de window ticks après l'avertissement ;
	 * WAIT : même appui encore maintenu (gestes à moins de holdGap ticks l'un de l'autre) ; WARN : nouvel avertissement à
	 * donner (noté).
	 */
	private static Answer answer(Map<UUID, Pending> pending, ServerPlayer p, CombatStyle style, int window, int holdGap) {
		int now = p.level().getServer().getTickCount();
		UUID id = p.getUUID();
		Pending pd = pending.get(id);
		if (pd != null && pd.style() == style && now - pd.warnedAt() <= window) {
			if (now - pd.lastSeen() <= holdGap) {
				pending.put(id, new Pending(style, pd.warnedAt(), now));
				return Answer.WAIT;
			}
			pending.remove(id);
			return Answer.YES;
		}
		pending.put(id, new Pending(style, now, now));
		return Answer.WARN;
	}

	// ------------------------------------------------------------------ anciens mondes

	/**
	 * Connexion : un joueur qui tient plusieurs styles (monde d'avant la règle) n'en garde qu'un, le plus prioritaire
	 * (Jambe Noire, puis Galaxy Style, puis Épéiste) ; le parchemin de chaque style retiré lui est rendu. Profil remis
	 * d'accord avec le style tenu (un profil « Jambe Noire » sans le style appris redevient « aucun »).
	 */
	public static void normalize(ServerPlayer p) {
		List<CombatStyle> h = held(p);
		CombatStyle keep = h.isEmpty() ? CombatStyle.NONE : h.get(0);
		for (CombatStyle s : PRIORITY) {
			if (h.contains(s)) {
				keep = s;
				break;
			}
		}
		List<CombatStyle> lost = set(p, keep);
		if (lost.isEmpty()) {
			return;
		}
		p.sendSystemMessage(Component.translatable("message.minepiece.style.migrated",
				Component.translatable(keep.translationKey()), names(lost)).withStyle(ChatFormatting.GOLD));
		for (CombatStyle s : lost) {
			Item scroll = scroll(s);
			if (scroll != null) {
				ItemStack stack = new ItemStack(scroll);
				Component name = stack.getHoverName();
				if (!p.getInventory().add(stack)) {
					p.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
				}
				p.sendSystemMessage(Component.translatable("message.minepiece.style.scroll_back", name).withStyle(ChatFormatting.GRAY));
			}
		}
	}

	/** Parchemin qui enseigne ce style, ou null (l'Épéiste n'en a pas : il s'apprend auprès de Kenji, SwordsmanTrial). */
	public static Item scroll(CombatStyle s) {
		return switch (s) {
			case BLACK_LEG -> ModItems.BLACK_LEG_STYLE_SCROLL;
			case GALAXY -> ModItems.GALAXY_STYLE_SCROLL;
			default -> null;
		};
	}

	// ------------------------------------------------------------------ commande /style

	/** /style : style de combat du joueur. */
	private static int show(CommandSourceStack src, ServerPlayer p) {
		src.sendSuccess(() -> Component.translatable("message.minepiece.style.show", p.getDisplayName(),
				Component.translatable(current(p).translationKey())).withStyle(ChatFormatting.GOLD), false);
		return 1;
	}

	/**
	 * /style &lt;aucun|epeiste|jambe_noire|galaxy&gt; [joueur] (opérateurs) : donne ce style, et lui seul. S'il fait oublier un
	 * autre style : avertissement, il faut relancer la même commande dans les 10 s.
	 */
	private static int command(CommandSourceStack src, ServerPlayer p, CombatStyle style) {
		List<CombatStyle> lose = wouldLose(p, style);
		if (lose.isEmpty() && current(p) == style) {
			src.sendFailure(Component.translatable("message.minepiece.style.same", p.getDisplayName(),
					Component.translatable(style.translationKey())));
			return 0;
		}
		if (style != CombatStyle.NONE && style != CombatStyle.BLACK_LEG && style != CombatStyle.GALAXY
				&& !p.hasAttached(ModAttachments.PROFILE)) {
			// l'Épéiste est noté sur le profil, créé par le menu de création
			src.sendFailure(Component.translatable("message.minepiece.style.no_profile", p.getDisplayName()));
			return 0;
		}
		if (!lose.isEmpty() && answer(COMMAND_PENDING, p, style, COMMAND_WINDOW, 0) != Answer.YES) {
			src.sendSuccess(() -> Component.translatable("message.minepiece.style.confirm.command", p.getDisplayName(), names(lose),
					Component.translatable(style.translationKey()), COMMAND_WINDOW / 20).withStyle(ChatFormatting.GOLD), false);
			return 0;
		}
		List<CombatStyle> lost = set(p, style);
		Component lostNames = lost.isEmpty() ? Component.translatable("style.minepiece.none") : names(lost);
		src.sendSuccess(() -> Component.translatable("message.minepiece.style.set", p.getDisplayName(),
				Component.translatable(style.translationKey()), lostNames).withStyle(ChatFormatting.GOLD), true);
		if (src.getEntity() != p) {
			p.sendSystemMessage(Component.translatable("message.minepiece.style.show", p.getDisplayName(),
					Component.translatable(style.translationKey())).withStyle(ChatFormatting.GOLD));
		}
		return 1;
	}

	/** « Jambe Noire, Épéiste » : noms traduits, séparés par des virgules. */
	public static MutableComponent names(List<CombatStyle> styles) {
		MutableComponent out = Component.empty();
		for (int i = 0; i < styles.size(); i++) {
			if (i > 0) {
				out.append(", ");
			}
			out.append(Component.translatable(styles.get(i).translationKey()));
		}
		return out;
	}
}
