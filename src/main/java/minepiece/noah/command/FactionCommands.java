package minepiece.noah.command;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import minepiece.noah.crew.Crew;
import minepiece.noah.crew.CrewManager;
import minepiece.noah.data.Faction;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.data.PlayerProfile;
import minepiece.noah.entity.MarineEntity;
import minepiece.noah.entity.MorganEntity;
import minepiece.noah.network.ModNetworking;
import minepiece.noah.network.OpenSelectionPayload;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;

/**
 * /faction : changer de faction pour tester (Marine, Pirate, Armée Révolutionnaire).
 *  /faction                       -> affiche ta faction
 *  /faction &lt;pirate|marine|revolutionary&gt;            -> change ta faction
 *  /faction &lt;pirate|marine|revolutionary&gt; &lt;joueur&gt;   -> change celle d'un autre joueur (opérateurs)
 * <p>
 * Réservée aux joueurs en créatif et aux opérateurs (niveau 2), comme les commandes de triche : un joueur en survie sans
 * droits ne la voit pas et ne peut pas l'exécuter. Les noms sont ceux de l'enum {@link Faction} ; seules les factions du menu
 * de création sont proposées ({@link ModNetworking#isStartingFaction}).
 * <p>
 * Le changement s'applique tout de suite : le profil est un attachment synchronisé (fiche O, textes des quêtes), l'onglet
 * Équipage est renvoyé, et les Marines qui poursuivaient un joueur devenu Marine le laissent. Les Marines repèrent seuls un
 * joueur devenu Pirate ou Révolutionnaire (leur recherche de cible relit la faction) — mais jamais en créatif.
 */
public final class FactionCommands {
	/** Rayon (blocs) dans lequel les Marines lancés contre le joueur abandonnent leur cible quand il devient Marine. */
	private static final double CALM_RADIUS = 64.0;

	private static final Predicate<CommandSourceStack> OPERATOR = Commands.hasPermission(Commands.LEVEL_GAMEMASTERS);

	/** Mode de jeu de chaque joueur au tick précédent : un changement renvoie l'arbre des commandes (/faction apparaît ou disparaît). */
	private static final Map<UUID, GameType> LAST_MODE = new HashMap<>();

	private FactionCommands() {}

	public static void init() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> register(dispatcher));

		// L'arbre des commandes n'est envoyé au client qu'à la connexion et quand le niveau d'opérateur change : sans ce renvoi,
		// un joueur qui passe en créatif n'aurait ni la complétion de /faction, ni la commande reconnue par son chat.
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				GameType mode = p.gameMode();
				GameType before = LAST_MODE.put(p.getUUID(), mode);
				if (before != null && before != mode) {
					server.getCommands().sendCommands(p);
				}
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> LAST_MODE.remove(handler.getPlayer().getUUID()));
	}

	/** Créatif ou opérateur (niveau 2). */
	public static boolean allowed(CommandSourceStack source) {
		return OPERATOR.test(source) || (source.getPlayer() != null && source.getPlayer().isCreative());
	}

	/** Nom de la faction dans la commande (celui du code : pirate, marine, revolutionary). */
	public static String id(Faction faction) {
		return faction.name().toLowerCase(Locale.ROOT);
	}

	private static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("faction")
				.requires(FactionCommands::allowed)
				.executes(ctx -> show(ctx.getSource()));
		for (Faction f : Faction.values()) {
			if (!ModNetworking.isStartingFaction(f)) {
				continue;
			}
			root.then(Commands.literal(id(f))
					.executes(ctx -> set(ctx.getSource(), ctx.getSource().getPlayerOrException(), f))
					.then(Commands.argument("joueur", EntityArgument.player())
							.requires(OPERATOR)
							.executes(ctx -> set(ctx.getSource(), EntityArgument.getPlayer(ctx, "joueur"), f))));
		}
		dispatcher.register(root);
	}

	// ------------------------------------------------------------------ exécution

	private static int show(CommandSourceStack source) throws CommandSyntaxException {
		ServerPlayer player = source.getPlayerOrException();
		PlayerProfile profile = player.getAttached(ModAttachments.PROFILE);
		StringBuilder list = new StringBuilder();
		for (Faction f : Faction.values()) {
			if (ModNetworking.isStartingFaction(f)) {
				list.append(list.length() > 0 ? "|" : "").append(id(f));
			}
		}
		String current = profile == null ? "aucune (tu n'as pas encore créé ton personnage)" : profile.faction().displayName();
		source.sendSuccess(() -> Component.literal("Ta faction : " + current + ". Pour changer : /faction <" + list + ">"), false);
		return 1;
	}

	private static int set(CommandSourceStack source, ServerPlayer target, Faction faction) {
		boolean self = source.getEntity() == target;
		String name = target.getName().getString();
		PlayerProfile profile = target.getAttached(ModAttachments.PROFILE);
		if (profile == null) {
			if (self) {
				// pas encore de personnage : on rouvre le menu de création, comme /race
				ServerPlayNetworking.send(target, new OpenSelectionPayload());
				source.sendFailure(Component.literal("Fais d'abord ton choix de départ (race, faction)."));
			} else {
				source.sendFailure(Component.literal(name + " n'a pas encore créé son personnage."));
			}
			return 0;
		}
		Faction old = profile.faction();
		if (old == faction) {
			source.sendFailure(Component.literal((self ? "Tu es déjà" : name + " est déjà") + " dans la faction " + faction.displayName() + "."));
			return 0;
		}

		target.setAttached(ModAttachments.PROFILE, new PlayerProfile(profile.race(), faction, profile.combatStyle()));
		int calmed = apply(target, faction);

		String text = (self ? "Ta faction" : "Faction de " + name) + " : " + faction.displayName() + " (avant : " + old.displayName() + ")";
		source.sendSuccess(() -> Component.literal(text).withStyle(ChatFormatting.GOLD), true);
		if (!self) {
			target.sendSystemMessage(Component.literal("Ta faction est maintenant : " + faction.displayName()).withStyle(ChatFormatting.GOLD));
		}
		if (calmed > 0) {
			target.sendSystemMessage(Component.literal(calmed + " Marine(s) cesse(nt) de te poursuivre.").withStyle(ChatFormatting.GRAY));
		}
		Crew crew = CrewManager.crewOf(target.getUUID());
		if (crew != null && crew.faction != faction) {
			target.sendSystemMessage(Component.literal("Tu restes dans " + Crew.kind(crew.faction).toLowerCase(Locale.ROOT) + " " + crew.name
					+ " (" + crew.faction.displayName() + ") : tu ne pourras plus y inviter que des joueurs de cette faction.")
					.withStyle(ChatFormatting.GRAY));
		}
		if (target.isCreative()) {
			target.sendSystemMessage(Component.literal("Les Marines ignorent les joueurs en créatif : passe en survie pour voir leur réaction.")
					.withStyle(ChatFormatting.GRAY));
		}
		return 1;
	}

	/**
	 * Effets immédiats du changement (le profil, lui, est déjà synchronisé par son attachment) :
	 * - devenu Marine : les Marines proches qui le visaient le laissent (leur but de ciblage ne relit pas la faction une fois
	 *   la cible prise). Morgan, un boss, garde son combat en cours ;
	 * - onglet Équipage renvoyé à tous (droit de former un groupe, joueurs invitables par faction).
	 *
	 * @return le nombre de Marines calmés
	 */
	private static int apply(ServerPlayer player, Faction faction) {
		int calmed = 0;
		if (faction == Faction.MARINE) {
			for (MarineEntity m : player.level().getEntitiesOfClass(MarineEntity.class, new AABB(player.blockPosition()).inflate(CALM_RADIUS))) {
				if (!(m instanceof MorganEntity) && m.getTarget() == player) {
					m.forgetTarget();
					calmed++;
				}
			}
		}
		for (ServerPlayer p : player.level().getServer().getPlayerList().getPlayers()) {
			CrewManager.sync(p);
		}
		return calmed;
	}
}
