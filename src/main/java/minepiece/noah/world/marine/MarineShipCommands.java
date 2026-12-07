package minepiece.noah.world.marine;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Rotation;

/**
 * /navire_marine [nord|sud|est|ouest] : pose le grand navire de la Marine devant soi, au niveau de la mer (opérateurs ;
 * tests et constructions). Sans orientation, le navire se présente de flanc : proue vers la droite du joueur. Les navires
 * naturels se trouvent avec /locate structure minepiece:marine_ship.
 */
final class MarineShipCommands {
	private MarineShipCommands() {}

	static void init() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> dispatcher.register(
				Commands.literal("navire_marine").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
						.executes(ctx -> place(ctx.getSource(), null))
						.then(Commands.argument("proue", StringArgumentType.word())
								.suggests((c, b) -> {
									for (String s : new String[] {"nord", "sud", "est", "ouest"}) b.suggest(s);
									return b.buildFuture();
								})
								.executes(ctx -> place(ctx.getSource(), StringArgumentType.getString(ctx, "proue"))))));
	}

	private static int place(CommandSourceStack src, String bowName) throws CommandSyntaxException {
		ServerPlayer player = src.getPlayerOrException();
		ServerLevel level = src.getLevel();
		Direction look = player.getDirection();
		Direction bow = bowName == null ? look.getClockWise() : switch (bowName) {
			case "nord", "north" -> Direction.NORTH;
			case "sud", "south" -> Direction.SOUTH;
			case "ouest", "west" -> Direction.WEST;
			default -> Direction.EAST;
		};
		Rotation rot = rotationFor(bow);
		// le navire fait 23 blocs de large (roues comprises) : son axe à 22 blocs devant le joueur
		BlockPos c = player.blockPosition().relative(look, 22);
		BlockPos origin = new BlockPos(c.getX(), level.getSeaLevel(), c.getZ());
		MarineShip.placeNow(level, origin, rot);
		src.sendSuccess(() -> Component.literal("§6Navire de la Marine posé en §f" + origin.getX() + " " + origin.getY() + " " + origin.getZ()
				+ " §7(proue vers " + bow.getName() + ")"), true);
		return 1;
	}

	/** Rotation qui tourne la proue du modèle (+x local) vers la direction voulue. */
	static Rotation rotationFor(Direction bow) {
		for (Rotation r : Rotation.values()) {
			int[] w = MarineShipPiece.toWorld(1, 0, r);
			if (w[0] == bow.getStepX() && w[1] == bow.getStepZ()) {
				return r;
			}
		}
		return Rotation.NONE;
	}
}
