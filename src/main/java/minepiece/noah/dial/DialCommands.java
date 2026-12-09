package minepiece.noah.dial;

import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * /dial : fenêtre d'équipement des Dials (tout le monde). Pour les opérateurs (tests) :
 * <pre>
 *   /dial donner &lt;dial|tout&gt; [énergie]   donne un Dial (ou les 12)
 *   /dial charger                         remplit les Dials tenus et équipés, efface les recharges
 *   /dial sanctuaire                      pose un sanctuaire céleste ici
 * </pre>
 */
final class DialCommands {
	private DialCommands() {}

	static void init() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
			LiteralArgumentBuilder<CommandSourceStack> give = Commands.literal("donner").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS));
			for (DialType t : DialType.values()) {
				give.then(Commands.literal(t.id)
						.executes(ctx -> give(ctx.getSource(), t, -1.0F))
						.then(Commands.argument("energie", FloatArgumentType.floatArg(0.0F))
								.executes(ctx -> give(ctx.getSource(), t, FloatArgumentType.getFloat(ctx, "energie")))));
			}
			give.then(Commands.literal("tout").executes(ctx -> {
				for (DialType t : DialType.values()) {
					give(ctx.getSource(), t, -1.0F);
				}
				return DialType.values().length;
			}));
			dispatcher.register(Commands.literal("dial")
					.executes(ctx -> {
						DialNet.openMenu(ctx.getSource().getPlayerOrException());
						return 1;
					})
					.then(give)
					.then(Commands.literal("charger").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(ctx -> {
						ServerPlayer p = ctx.getSource().getPlayerOrException();
						ItemStack[] all = {p.getMainHandItem(), p.getOffhandItem(), DialGear.slots(p).get(0), DialGear.slots(p).get(1)};
						int n = 0;
						for (ItemStack s : all) {
							DialType t = Dials.type(s);
							if (t != null) {
								Dials.set(s, Dials.data(s).withEnergy(t.capacity).withCooldown(0L).withTimer(0L));
								n++;
							}
						}
						DialGear.resync(p);
						int count = n;
						ctx.getSource().sendSuccess(() -> Component.literal("Dials chargés : " + count).withStyle(ChatFormatting.AQUA), true);
						return n;
					}))
					.then(Commands.literal("sanctuaire").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(ctx -> {
						ServerPlayer p = ctx.getSource().getPlayerOrException();
						DialLoot.build(p.level(), p.blockPosition().below(), p.getRandom());
						ctx.getSource().sendSuccess(() -> Component.literal("Sanctuaire céleste posé.").withStyle(ChatFormatting.AQUA), true);
						return 1;
					})));
		});
	}

	private static int give(CommandSourceStack src, DialType t, float energy) {
		ServerPlayer p = src.getPlayer();
		if (p == null) {
			return 0;
		}
		ItemStack s = DialItems.stack(t);
		if (energy >= 0.0F) {
			Dials.set(s, Dials.data(s).withEnergy(Math.min(energy, t.capacity)));
		}
		if (!p.getInventory().add(s)) {
			p.drop(s, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		src.sendSuccess(() -> Component.literal("Dial donné : " + t.itemName()).withStyle(ChatFormatting.AQUA), true);
		return 1;
	}
}
