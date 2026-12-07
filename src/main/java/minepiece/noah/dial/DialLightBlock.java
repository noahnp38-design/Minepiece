package minepiece.noah.dial;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Lumière invisible (niveau 15) posée à hauteur des yeux du porteur d'un Lamp Dial allumé. Elle vérifie tous les
 * 4 ticks qu'un Lamp Dial l'entretient encore (DialEffects.lightActive) et s'éteint sinon : elle suit le joueur et ne
 * reste jamais dans le monde.
 */
public class DialLightBlock extends Block {
	public DialLightBlock(Properties props) {
		super(props);
	}

	@Override
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
		if (!level.isClientSide() && !old.is(this)) {
			level.scheduleTick(pos, this, 4);
		}
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (DialEffects.lightActive(level, pos)) {
			level.scheduleTick(pos, this, 4);
		} else {
			level.removeBlock(pos, false);
		}
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
		return Shapes.empty();
	}

	@Override
	protected RenderShape getRenderShape(BlockState state) {
		return RenderShape.INVISIBLE;
	}

	@Override
	protected boolean propagatesSkylightDown(BlockState state) {
		return true;
	}
}
