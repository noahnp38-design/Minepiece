package minepiece.noah.annexe;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import minepiece.noah.annexe.world.AnnexeKind;
import minepiece.noah.annexe.world.AnnexePiece;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * /annexe &lt;structure&gt; [variante] : pose une structure secondaire devant soi, entrée tournée vers soi (opérateurs ;
 * tests et constructions). Variante par défaut : profondeur de l'eau pour l'épave, grès dans le désert pour les ruines.
 * Les structures naturelles se trouvent avec /locate structure minepiece:&lt;structure&gt;.
 */
final class AnnexeCommands {
	private AnnexeCommands() {}

	private static final int AUTO = Integer.MIN_VALUE;

	static void init() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
			LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("annexe").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS));
			for (AnnexeKind k : AnnexeKind.values()) {
				root.then(Commands.literal(k.id)
						.executes(ctx -> place(ctx.getSource(), k, AUTO))
						.then(Commands.argument("variante", IntegerArgumentType.integer(-4, 10))
								.executes(ctx -> place(ctx.getSource(), k, IntegerArgumentType.getInteger(ctx, "variante")))));
			}
			dispatcher.register(root);
		});
	}

	private static int place(CommandSourceStack src, AnnexeKind kind, int variant) throws CommandSyntaxException {
		ServerPlayer player = src.getPlayerOrException();
		ServerLevel level = src.getLevel();
		Direction look = player.getDirection();
		int reach = Math.max(Math.max(-kind.minX, kind.maxX), Math.max(-kind.minZ, kind.maxZ));
		int dist = (kind == AnnexeKind.TREASURE_CAVE ? 10 : reach + 4);
		BlockPos c = player.blockPosition().relative(look, dist);
		level.getChunk(c.getX() >> 4, c.getZ() >> 4);
		int ground = level.getHeight(Heightmap.Types.OCEAN_FLOOR, c.getX(), c.getZ());
		int sea = level.getSeaLevel();

		// entrée (côté -x local pour la grotte, +x local pour les autres) tournée vers le joueur
		Direction plusX = kind == AnnexeKind.TREASURE_CAVE ? look : look.getOpposite();
		Rotation rot = Rotation.NONE;
		for (Rotation r : Rotation.values()) {
			int[] w = AnnexePiece.toWorld(1, 0, r);
			if (w[0] == plusX.getStepX() && w[1] == plusX.getStepZ()) {
				rot = r;
			}
		}
		if (variant == AUTO) {
			variant = switch (kind) {
				case SHIPWRECK -> Math.max(-4, Math.min(10, sea - ground));
				case RUINS -> level.getBiome(c.atY(ground)).is(Biomes.DESERT) ? 1 : 0;
				default -> 0;
			};
		}
		int y = kind == AnnexeKind.PIRATE_CAMP ? Math.max(sea + 1, ground) : ground;
		BlockPos origin = new BlockPos(c.getX(), y, c.getZ());
		BoundingBox box = AnnexePiece.box(kind, origin, rot);
		for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) {
			for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) {
				level.getChunk(x, z);
			}
		}
		BoundingBox clip = new BoundingBox(box.minX(), level.getMinY(), box.minZ(), box.maxX(), level.getMaxY(), box.maxZ());
		AnnexePiece.place(level, kind, origin, rot, variant, level.getRandom().nextLong(), clip);
		int v = variant;
		src.sendSuccess(() -> Component.literal("§6Structure " + kind.id + " posée en §f" + origin.getX() + " " + origin.getY() + " " + origin.getZ()
				+ " §7(variante " + v + ")"), true);
		return 1;
	}
}
