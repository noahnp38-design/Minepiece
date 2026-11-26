package minepiece.noah.clash;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

/**
 * /clash            -> état du système (activé, clashs en cours)
 * /clash annuler    -> annule tous les clashs en cours : les attaques se dispersent sans exploser (opérateurs)
 * /clash recharger  -> relit config/minepiece-clash.json (opérateurs)
 */
final class ClashCommands {
	private ClashCommands() {}

	static void init() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> dispatcher.register(
				Commands.literal("clash")
						.executes(ctx -> {
							ClashConfig c = ClashConfig.get();
							ctx.getSource().sendSuccess(() -> Component.literal("§6Clashs entre fruits : " + (c.enabled ? "§aactivés" : "§cdésactivés")
									+ " §7| en cours : §f" + ClashManager.sessionCount()
									+ " §7| QTE : §f" + c.qteDurationTicks / 20.0 + " s §7| destruction : §f" + (c.destroyTerrain ? (c.visualOnlyDestruction ? "visuelle" : "oui") : "non")), false);
							return 1;
						})
						.then(Commands.literal("annuler").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
								.executes(ctx -> {
									int n = ClashManager.cancelAll();
									ctx.getSource().sendSuccess(() -> Component.literal("§7" + n + " clash(s) annulé(s)."), true);
									return n;
								}))
						.then(Commands.literal("recharger").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
								.executes(ctx -> {
									ClashConfig.load();
									ctx.getSource().sendSuccess(() -> Component.literal("§7Config des clashs rechargée."), true);
									return 1;
								}))));
	}
}
