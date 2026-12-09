package minepiece.noah.dial;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Lumière du Lamp Dial allumé, tenu en main ou équipé : un bloc de lumière invisible (DialBlocks.LIGHT) suit la tête du
 * joueur. Il ne se pose que dans l'air ; il s'efface seul dès que plus aucun Lamp Dial allumé ne le maintient (tick
 * programmé), même si le joueur se déconnecte ou si le serveur s'arrête.
 */
public final class DialLights {
	private DialLights() {}

	/** Vérification de la lumière (ticks). */
	public static final int REFRESH = 10;

	private record Lit(ResourceKey<Level> dim, BlockPos pos) {}

	private static final Map<UUID, Lit> LIT = new HashMap<>();

	public static void tick(MinecraftServer server) {
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			int light = p.isSpectator() || !p.isAlive() ? 0 : lampLight(p);
			Lit prev = LIT.get(p.getUUID());
			ServerLevel level = (ServerLevel) p.level();
			if (light == 0) {
				if (prev != null) {
					LIT.remove(p.getUUID());
					clear(server, prev);
				}
				continue;
			}
			BlockPos target = BlockPos.containing(p.getEyePosition());
			if (!fits(level, target)) {
				target = p.blockPosition();
				if (!fits(level, target)) {
					continue;
				}
			}
			Lit now = new Lit(level.dimension(), target.immutable());
			if (prev != null && !prev.equals(now)) {
				LIT.remove(p.getUUID());
				clear(server, prev);
			}
			BlockState s = level.getBlockState(target);
			BlockState want = DialBlocks.LIGHT.defaultBlockState().setValue(DialBlocks.LightBlock.LEVEL, light);
			if (s != want) {
				level.setBlock(target, want, Block.UPDATE_ALL);
			}
			LIT.put(p.getUUID(), now);
		}
		LIT.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
	}

	private static boolean fits(ServerLevel level, BlockPos pos) {
		BlockState s = level.getBlockState(pos);
		return level.isInWorldBounds(pos) && (s.isAir() || s.is(DialBlocks.LIGHT)) && level.getFluidState(pos).isEmpty();
	}

	private static void clear(MinecraftServer server, Lit lit) {
		ServerLevel level = server.getLevel(lit.dim());
		if (level != null && level.isLoaded(lit.pos()) && level.getBlockState(lit.pos()).is(DialBlocks.LIGHT) && !keeps(level, lit.pos())) {
			level.removeBlock(lit.pos(), false);
		}
	}

	/** Un Lamp Dial allumé maintient encore cette lumière. */
	public static boolean keeps(ServerLevel level, BlockPos pos) {
		Lit l = new Lit(level.dimension(), pos);
		return LIT.containsValue(l);
	}

	/** Lumière du Lamp Dial allumé que porte ce joueur (mains, puis emplacements), 0 si aucun. */
	static int lampLight(ServerPlayer p) {
		int best = 0;
		ItemStack[] stacks = {p.getMainHandItem(), p.getOffhandItem(), DialGear.slots(p).get(0), DialGear.slots(p).get(1)};
		for (ItemStack s : stacks) {
			if (Dials.type(s) == DialType.LAMP) {
				DialData d = Dials.data(s);
				if (d.mode() > 0 && d.energy() > 0.0F) {
					best = Math.max(best, d.mode() == 2 ? DialRules.LAMP_MAX_LIGHT : DialRules.LAMP_LOW_LIGHT);
				}
			}
		}
		return best;
	}
}
