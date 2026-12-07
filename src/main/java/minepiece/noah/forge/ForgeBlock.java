package minepiece.noah.forge;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Forge à sabre : se pose comme une enclume (orientée selon le joueur) ; clic droit : ouvre la fenêtre de forge
 * ({@link ForgeMenu}). Modèle : blockstates/forge_de_sabre.json (enclume de forgeron sur un billot cerclé, marteau et katana posés dessus).
 */
public class ForgeBlock extends HorizontalDirectionalBlock {
	private static final Component TITLE = Component.translatable("container.minepiece.forge_de_sabre");

	/** Enclume le long de x (FACING nord / sud) : billot, pied, taille, table (modèle : tools/blender/make_forge_block.py). */
	private static final VoxelShape SHAPE_X = Shapes.or(Block.box(2, 0, 2, 14, 5.5, 14), Block.box(3, 5.5, 4, 13, 7.5, 12),
			Block.box(5, 7.5, 5.5, 11, 10, 10.5), Block.box(0, 10, 4, 16, 14, 12));
	private static final VoxelShape SHAPE_Z = Shapes.or(Block.box(2, 0, 2, 14, 5.5, 14), Block.box(4, 5.5, 3, 12, 7.5, 13),
			Block.box(5.5, 7.5, 5, 10.5, 10, 11), Block.box(4, 10, 0, 12, 14, 16));

	public ForgeBlock(Properties props) {
		super(props);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		// comme l'enclume : la table est perpendiculaire au regard du joueur
		return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getClockWise());
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
		return state.getValue(FACING).getAxis() == Direction.Axis.X ? SHAPE_Z : SHAPE_X;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!level.isClientSide()) {
			player.openMenu(state.getMenuProvider(level, pos));
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	protected MenuProvider getMenuProvider(BlockState state, Level level, BlockPos pos) {
		return new SimpleMenuProvider((id, inv, p) -> new ForgeMenu(id, inv, ContainerLevelAccess.create(level, pos)), TITLE);
	}

	@Override
	protected boolean isPathfindable(BlockState state, PathComputationType type) {
		return false;
	}
}
