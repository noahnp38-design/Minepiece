package minepiece.noah.dial;

import java.util.Set;
import minepiece.noah.MinePiece;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Blocs des Dials (aucun ne s'obtient comme objet) :
 *  - {@link CloudBlock} : nuage du Milky Dial, praticable, TEMPORAIRE (10 s, se défait les 2 dernières secondes, puis
 *    disparaît toujours grâce à un tick programmé, même après un rechargement du monde) ; ne remplace jamais un bloc ;
 *  - {@link LightBlock} : lumière invisible qui suit un Lamp Dial allumé tenu en main ou équipé (DialLights) ;
 *  - {@link LampBlock} : Lamp Dial posé (décoratif, lumière chaude) ; il garde l'objet lui-même dans son entité de bloc :
 *    le casser rend EXACTEMENT le Dial (charge, usure) ; clic droit : allumer / éteindre.
 */
public final class DialBlocks {
	private DialBlocks() {}

	public enum CloudShape implements StringRepresentable {
		SEGMENT("segment"), END("end");

		private final String name;

		CloudShape(String name) {
			this.name = name;
		}

		@Override
		public String getSerializedName() {
			return name;
		}
	}

	public static Block CLOUD;
	public static Block LIGHT;
	public static Block LAMP;
	public static BlockEntityType<LampBlockEntity> LAMP_ENTITY;

	public static void init() {
		CLOUD = register("dial_cloud", CloudBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).sound(SoundType.WOOL)
				.strength(0.2F).noOcclusion().noLootTable().pushReaction(PushReaction.POPPED)
				.isSuffocating((s, l, p) -> false).isRedstoneConductor((s, l, p) -> false));
		LIGHT = register("dial_light", LightBlock::new, BlockBehaviour.Properties.of().replaceable().noCollision().noLootTable().air()
				.lightLevel(s -> s.getValue(LightBlock.LEVEL)).pushReaction(PushReaction.POPPED).noTerrainParticles());
		LAMP = register("dial_lamp", LampBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.SAND).sound(SoundType.BONE_BLOCK)
				.strength(0.3F).noOcclusion().noLootTable().lightLevel(s -> s.getValue(LampBlock.LIGHT)).pushReaction(PushReaction.POPPED));
		LAMP_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, MinePiece.id("dial_lamp"),
				new BlockEntityType<>(LampBlockEntity::new, Set.of(LAMP)));
	}

	private static Block register(String name, java.util.function.Function<BlockBehaviour.Properties, Block> f, BlockBehaviour.Properties props) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, MinePiece.id(name));
		return Registry.register(BuiltInRegistries.BLOCK, key, f.apply(props.setId(key)));
	}

	// ------------------------------------------------------------------ nuage du Milky Dial

	/** Pose un morceau de chemin de nuage s'il y a de l'air ici et personne dedans ; jamais à la place d'un bloc. */
	public static boolean placeCloud(ServerLevel level, BlockPos pos, CloudShape shape, int index) {
		if (!level.isInWorldBounds(pos) || !level.getBlockState(pos).isAir() || level.getBlockState(pos).is(LIGHT)) {
			return false;
		}
		if (!level.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new AABB(pos), e -> !e.isSpectator()).isEmpty()) {
			return false;
		}
		level.setBlock(pos, CLOUD.defaultBlockState().setValue(CloudBlock.SHAPE, shape), Block.UPDATE_ALL);
		level.scheduleTick(pos, CLOUD, DialRules.MILKY_LIFE - DialRules.MILKY_DISSIPATE + index * 2);
		return true;
	}

	public static final class CloudBlock extends Block {
		public static final EnumProperty<CloudShape> SHAPE = EnumProperty.create("shape", CloudShape.class);
		public static final BooleanProperty FADING = BooleanProperty.create("fading");
		private static final VoxelShape BODY = Block.box(0, 2, 0, 16, 14, 16);
		private static final VoxelShape WALK = Block.box(0, 0, 0, 16, 13, 16);

		public CloudBlock(Properties props) {
			super(props);
			registerDefaultState(stateDefinition.any().setValue(SHAPE, CloudShape.SEGMENT).setValue(FADING, false));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
			b.add(SHAPE, FADING);
		}

		@Override
		protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) {
			return BODY;
		}

		@Override
		protected VoxelShape getCollisionShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) {
			return s.getValue(FADING) ? Block.box(0, 0, 0, 16, 9, 16) : WALK;
		}

		@Override
		protected boolean propagatesSkylightDown(BlockState s) {
			return true;
		}

		@Override
		protected boolean skipRendering(BlockState s, BlockState other, net.minecraft.core.Direction dir) {
			return other.is(this) || super.skipRendering(s, other, dir);
		}

		/** Tick programmé : d'abord le nuage se défait (2 s), puis il disparaît. */
		@Override
		protected void tick(BlockState s, ServerLevel level, BlockPos pos, RandomSource random) {
			if (!s.getValue(FADING)) {
				level.setBlock(pos, s.setValue(FADING, true), Block.UPDATE_ALL);
				level.scheduleTick(pos, this, DialRules.MILKY_DISSIPATE);
				return;
			}
			level.removeBlock(pos, false);
			level.sendParticles(ParticleTypes.CLOUD, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 3, 0.35, 0.2, 0.35, 0.01);
			if (random.nextInt(4) == 0) {
				level.playSound(null, pos, DialSounds.CLOUD_VANISH, SoundSource.BLOCKS, 0.25F, 0.9F + random.nextFloat() * 0.3F);
			}
		}

		@Override
		public void animateTick(BlockState s, Level level, BlockPos pos, RandomSource random) {
			if (random.nextInt(s.getValue(FADING) ? 2 : 6) == 0) {
				level.addParticle(ParticleTypes.CLOUD, pos.getX() + random.nextDouble(), pos.getY() + 0.7 + random.nextDouble() * 0.3,
						pos.getZ() + random.nextDouble(), 0.0, 0.005, 0.0);
			}
		}
	}

	// ------------------------------------------------------------------ lumière du Lamp Dial tenu

	public static final class LightBlock extends Block {
		public static final IntegerProperty LEVEL = IntegerProperty.create("level", 0, 15);

		public LightBlock(Properties props) {
			super(props);
			registerDefaultState(stateDefinition.any().setValue(LEVEL, 15));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
			b.add(LEVEL);
		}

		@Override
		protected RenderShape getRenderShape(BlockState s) {
			return RenderShape.INVISIBLE;
		}

		@Override
		protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) {
			return Shapes.empty();
		}

		@Override
		protected boolean canBeReplaced(BlockState s, BlockPlaceContext ctx) {
			return true;
		}

		@Override
		protected boolean propagatesSkylightDown(BlockState s) {
			return true;
		}

		/** La lumière ne reste que si un Lamp Dial allumé est encore là (sinon elle s'efface, même sans joueur). */
		@Override
		protected void tick(BlockState s, ServerLevel level, BlockPos pos, RandomSource random) {
			if (DialLights.keeps(level, pos)) {
				level.scheduleTick(pos, this, DialLights.REFRESH);
			} else {
				level.removeBlock(pos, false);
			}
		}

		@Override
		protected void onPlace(BlockState s, Level level, BlockPos pos, BlockState old, boolean moved) {
			if (!level.isClientSide()) {
				level.scheduleTick(pos, this, DialLights.REFRESH);
			}
		}
	}

	// ------------------------------------------------------------------ Lamp Dial posé

	public static final class LampBlock extends BaseEntityBlock {
		public static final IntegerProperty LIGHT = IntegerProperty.create("light", 0, 15);
		private static final VoxelShape SHAPE = Block.box(4, 0, 4, 12, 8, 12);

		public LampBlock(Properties props) {
			super(props);
			registerDefaultState(stateDefinition.any().setValue(LIGHT, 0));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
			b.add(LIGHT);
		}

		@Override
		protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) {
			return SHAPE;
		}

		@Override
		protected RenderShape getRenderShape(BlockState s) {
			return RenderShape.INVISIBLE;
		}

		@Override
		public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
			return new LampBlockEntity(pos, state);
		}

		@Override
		@SuppressWarnings("unchecked")
		public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
			return level.isClientSide() || type != LAMP_ENTITY ? null : (l, p, s, be) -> ((LampBlockEntity) be).serverTick((ServerLevel) l, p, s);
		}

		/** Clic droit (sans objet ou avec un objet quelconque) : allumer / éteindre. */
		@Override
		protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player player, BlockHitResult hit) {
			if (!(level.getBlockEntity(pos) instanceof LampBlockEntity be)) {
				return InteractionResult.PASS;
			}
			if (level instanceof ServerLevel sl) {
				be.toggle(sl, pos, s, player);
			}
			return InteractionResult.SUCCESS;
		}
	}

	public static final class LampBlockEntity extends BlockEntity {
		private ItemStack stack = ItemStack.EMPTY;

		public LampBlockEntity(BlockPos pos, BlockState state) {
			super(LAMP_ENTITY, pos, state);
		}

		public ItemStack stack() {
			return stack;
		}

		public void setStack(ItemStack s) {
			stack = s;
			setChanged();
			if (level != null) {
				level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
			}
		}

		void toggle(ServerLevel level, BlockPos pos, BlockState s, Player player) {
			if (Dials.type(stack) != DialType.LAMP) {
				return;
			}
			DialData d = Dials.data(stack);
			int mode = d.mode() == 0 ? 1 : d.mode() == 1 ? 2 : 0;
			if (mode > 0 && d.energy() <= 0.0F) {
				if (player instanceof net.minecraft.server.level.ServerPlayer sp) {
					sp.sendSystemMessage(net.minecraft.network.chat.Component.translatable("message.minepiece.dial.lamp_empty"), true);
				}
				return;
			}
			Dials.set(stack, d.withMode(mode));
			level.playSound(null, pos, mode > 0 ? DialSounds.LAMP_ON : DialSounds.LAMP_OFF, SoundSource.BLOCKS, 0.7F, mode == 2 ? 1.2F : 1.0F);
			updateLight(level, pos, s);
			setStack(stack);
		}

		void serverTick(ServerLevel level, BlockPos pos, BlockState s) {
			if ((level.getGameTime() + pos.asLong()) % 20 != 0 || Dials.type(stack) != DialType.LAMP) {
				return;
			}
			DialData d = Dials.data(stack);
			DialData n = d;
			if (d.mode() > 0 && d.energy() > 0.0F) {
				n = d.withEnergy(Math.max(0.0F, d.energy() - (d.mode() == 2 ? 1.0F : 0.5F)));
			} else if (DialRecharge.sunny(level, pos.above())) {
				n = d.withEnergy(Math.min(DialType.LAMP.capacity, d.energy() + 3.0F));
			}
			if (n != d) {
				Dials.set(stack, n);
				setChanged();
			}
			updateLight(level, pos, s);
		}

		private void updateLight(ServerLevel level, BlockPos pos, BlockState s) {
			DialData d = Dials.data(stack);
			int light = d.mode() > 0 && d.energy() > 0.0F ? (d.mode() == 2 ? DialRules.LAMP_MAX_LIGHT : DialRules.LAMP_LOW_LIGHT) : 0;
			if (s.getValue(LampBlock.LIGHT) != light) {
				level.setBlock(pos, s.setValue(LampBlock.LIGHT, light), Block.UPDATE_ALL);
			}
		}

		/** Le bloc disparaît : le Dial tombe tel quel (même objet, même charge). */
		@Override
		public void preRemoveSideEffects(BlockPos pos, BlockState state) {
			if (level != null && !stack.isEmpty()) {
				Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, stack);
				stack = ItemStack.EMPTY;
			}
		}

		@Override
		protected void loadAdditional(ValueInput in) {
			super.loadAdditional(in);
			stack = in.read("dial", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
		}

		@Override
		protected void saveAdditional(ValueOutput out) {
			super.saveAdditional(out);
			out.store("dial", ItemStack.OPTIONAL_CODEC, stack);
		}

		@Override
		public Packet<ClientGamePacketListener> getUpdatePacket() {
			return ClientboundBlockEntityDataPacket.create(this);
		}

		@Override
		public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
			return saveCustomOnly(registries);
		}
	}
}
