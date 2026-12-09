package minepiece.noah.dial;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import minepiece.noah.dial.mixin.FurnaceAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Clic droit d'un Dial SUR un bloc (avant l'usage dans le vide) :
 *  - Axe Dial sur une meule : on l'aiguise (+10 d'énergie tranchante) ;
 *  - Flame Dial sur un feu, un feu de camp allumé, du magma : il boit la flamme (le feu s'éteint ; la lave ne se boit
 *    pas : trop dangereuse pour une coquille) ;
 *  - Heat Dial sur un fourneau, un fumoir, un haut fourneau : il le chauffe 10 s (comme du combustible) ;
 *  - Lamp Dial, Maj + clic droit sur le dessus d'un bloc : il se pose (lampe décorative, se ramasse en la cassant).
 * Rien d'autre : les autres clics passent à l'usage normal (DialItem.use).
 */
public final class DialBlockUses {
	private DialBlockUses() {}

	private static final Map<UUID, Long> NEXT = new HashMap<>();

	/** Le client prévoit-il une action sur ce bloc (pour ne pas lancer l'usage dans le vide à la place) ? */
	public static boolean clientHandles(DialType type, UseOnContext ctx) {
		BlockState s = ctx.getLevel().getBlockState(ctx.getClickedPos());
		return switch (type) {
			case AXE -> s.is(Blocks.GRINDSTONE);
			case FLAME -> drinkable(s);
			case HEAT -> s.getBlock() instanceof AbstractFurnaceBlock;
			case LAMP -> ctx.getPlayer() != null && ctx.getPlayer().isShiftKeyDown();
			default -> false;
		};
	}

	public static InteractionResult useOn(ServerPlayer p, DialType type, UseOnContext ctx) {
		ServerLevel level = (ServerLevel) ctx.getLevel();
		BlockPos pos = ctx.getClickedPos();
		BlockState s = level.getBlockState(pos);
		ItemStack stack = ctx.getItemInHand();
		DialSource src = DialSource.of(ctx.getHand());
		long now = level.getGameTime();
		if (DialRuntime.busy(p)) {
			return InteractionResult.PASS;
		}
		switch (type) {
			case AXE -> {
				if (!s.is(Blocks.GRINDSTONE)) {
					return InteractionResult.PASS;
				}
				if (!ready(p, now, DialRules.AXE_GRIND_DELAY)) {
					return InteractionResult.SUCCESS;
				}
				float added = Dials.add(stack, DialRules.AXE_GRIND);
				level.playSound(null, pos, SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 0.9F, 1.1F);
				if (added > 0.0F) {
					level.playSound(null, pos, DialSounds.CHARGE, SoundSource.PLAYERS, 0.6F, 1.2F);
					DialNet.fx(level, DialNet.FX_GRIND, p, type, Vec3.atCenterOf(pos).add(0, 0.6, 0), p.getLookAngle(), added / DialRules.AXE_GRIND);
				} else {
					p.sendSystemMessage(net.minecraft.network.chat.Component.translatable("message.minepiece.dial.full"), true);
				}
				return InteractionResult.SUCCESS;
			}
			case FLAME -> {
				if (!drinkable(s)) {
					return InteractionResult.PASS;
				}
				if (!ready(p, now, 10)) {
					return InteractionResult.SUCCESS;
				}
				float added = Dials.add(stack, s.is(Blocks.MAGMA_BLOCK) ? 2.0F : DialRules.FLAME_DRAW);
				if (added <= 0.0F) {
					p.sendSystemMessage(net.minecraft.network.chat.Component.translatable("message.minepiece.dial.full"), true);
					return InteractionResult.SUCCESS;
				}
				if (s.is(BlockTags.FIRE)) {
					level.removeBlock(pos, false);
				} else if (s.getBlock() instanceof CampfireBlock) {
					level.setBlock(pos, s.setValue(CampfireBlock.LIT, false), Block.UPDATE_ALL);
				}
				level.playSound(null, pos, DialSounds.FLAME_ABSORB, SoundSource.PLAYERS, 0.9F, 1.0F);
				DialNet.fx(level, DialNet.FX_FLAME_DRAW, p, type, Vec3.atCenterOf(pos), DialCombat.emission(p, src).subtract(Vec3.atCenterOf(pos)),
						added / DialRules.FLAME_DRAW);
				return InteractionResult.SUCCESS;
			}
			case HEAT -> {
				if (!(s.getBlock() instanceof AbstractFurnaceBlock) || !(level.getBlockEntity(pos) instanceof AbstractFurnaceBlockEntity be)) {
					return InteractionResult.PASS;
				}
				if (!ready(p, now, 20)) {
					return InteractionResult.SUCCESS;
				}
				if (Dials.energy(stack) < DialRules.HEAT_FURNACE) {
					DialBehaviors.empty(new DialRuntime.Ctx(p, level, stack, type, src, now));
					return InteractionResult.SUCCESS;
				}
				FurnaceAccess fa = (FurnaceAccess) be;
				fa.minepiece$setLitTimeRemaining(fa.minepiece$litTimeRemaining() + DialRules.HEAT_FURNACE_TICKS);
				fa.minepiece$setLitTotalTime(Math.max(fa.minepiece$litTotalTime(), fa.minepiece$litTimeRemaining()));
				if (!s.getValue(AbstractFurnaceBlock.LIT)) {
					level.setBlock(pos, s.setValue(AbstractFurnaceBlock.LIT, true), Block.UPDATE_ALL);
				}
				be.setChanged();
				Dials.take(stack, DialRules.HEAT_FURNACE);
				Dials.wear(p, stack, src, 1);
				level.playSound(null, pos, DialSounds.HEAT_COOK, SoundSource.BLOCKS, 0.8F, 0.8F);
				DialNet.fx(level, DialNet.FX_HEAT_COOK, p, type, Vec3.atCenterOf(pos), new Vec3(0, 1, 0), 1.0F);
				return InteractionResult.SUCCESS;
			}
			case LAMP -> {
				if (!p.isShiftKeyDown()) {
					return InteractionResult.PASS;
				}
				BlockPlaceContext place = new BlockPlaceContext(ctx);
				BlockPos at = place.getClickedPos();
				if (!place.canPlace() || !level.getBlockState(at.below()).isFaceSturdy(level, at.below(), net.minecraft.core.Direction.UP)
						|| !p.mayBuild() || !level.mayInteract(p, at)) {
					return InteractionResult.FAIL;
				}
				ItemStack lamp = stack.split(1);
				level.setBlock(at, DialBlocks.LAMP.defaultBlockState(), Block.UPDATE_ALL);
				if (level.getBlockEntity(at) instanceof DialBlocks.LampBlockEntity be) {
					be.setStack(lamp);
					DialData d = Dials.data(lamp);
					int light = d.mode() > 0 && d.energy() > 0.0F ? (d.mode() == 2 ? DialRules.LAMP_MAX_LIGHT : DialRules.LAMP_LOW_LIGHT) : 0;
					level.setBlock(at, DialBlocks.LAMP.defaultBlockState().setValue(DialBlocks.LampBlock.LIGHT, light), Block.UPDATE_ALL);
				} else {
					// impossible en pratique : on rend le Dial
					stack.grow(1);
					level.removeBlock(at, false);
					return InteractionResult.FAIL;
				}
				level.playSound(null, at, SoundEvents.BONE_BLOCK_PLACE, SoundSource.BLOCKS, 0.8F, 1.1F);
				return InteractionResult.SUCCESS;
			}
			default -> {
				return InteractionResult.PASS;
			}
		}
	}

	private static boolean drinkable(BlockState s) {
		return s.is(BlockTags.FIRE) || s.getBlock() instanceof CampfireBlock && s.getValue(CampfireBlock.LIT) || s.is(Blocks.MAGMA_BLOCK);
	}

	private static boolean ready(ServerPlayer p, long now, int delay) {
		Long next = NEXT.get(p.getUUID());
		if (next != null && now < next) {
			return false;
		}
		NEXT.put(p.getUUID(), now + delay);
		return true;
	}
}
