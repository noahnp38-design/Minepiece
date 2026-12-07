package minepiece.noah.world.marine.galleon;


import minepiece.noah.MinePiece;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import minepiece.noah.item.ModItems;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

/**
 * Un galion de la Marine posé à un endroit (centre du navire au niveau de la mer) avec une rotation. Pendant la
 * génération, chaque chunk ne reçoit que les blocs du modèle qui tombent chez lui (aucune écriture hors du chunk), puis
 * le butin de ses coffres et les Marines de l'équipage qui s'y trouvent.
 */
public class MarineGalleonPiece extends StructurePiece {
	private final BlockPos origin;
	private final Rotation rotation;

	public MarineGalleonPiece(BlockPos origin, Rotation rotation) {
		super(MarineGalleon.PIECE, 0, box(origin, rotation));
		this.origin = origin;
		this.rotation = rotation;
	}

	public MarineGalleonPiece(CompoundTag tag) {
		super(MarineGalleon.PIECE, tag);
		this.origin = new BlockPos(tag.getIntOr("OX", 0), tag.getIntOr("OY", 63), tag.getIntOr("OZ", 0));
		this.rotation = Rotation.values()[Math.floorMod(tag.getIntOr("Rot", 0), Rotation.values().length)];
	}

	public BlockPos origin() {
		return origin;
	}

	public Rotation rotation() {
		return rotation;
	}

	@Override
	protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
		tag.putInt("OX", origin.getX());
		tag.putInt("OY", origin.getY());
		tag.putInt("OZ", origin.getZ());
		tag.putInt("Rot", rotation.ordinal());
	}

	/** Boîte englobante du modèle tourné. */
	static BoundingBox box(BlockPos origin, Rotation rot) {
		int[] a = toWorld(MarineGalleonModel.MIN_X, MarineGalleonModel.MIN_Z, rot);
		int[] b = toWorld(MarineGalleonModel.MAX_X, MarineGalleonModel.MAX_Z, rot);
		return new BoundingBox(origin.getX() + Math.min(a[0], b[0]), origin.getY() + MarineGalleonModel.MIN_Y, origin.getZ() + Math.min(a[1], b[1]),
				origin.getX() + Math.max(a[0], b[0]), origin.getY() + MarineGalleonModel.MAX_Y, origin.getZ() + Math.max(a[1], b[1]));
	}

	/** Décalage monde (x, z) d'un point local (même convention que BlockPos.rotate). */
	static int[] toWorld(int x, int z, Rotation rot) {
		return switch (rot) {
			case CLOCKWISE_90 -> new int[] {-z, x};
			case CLOCKWISE_180 -> new int[] {-x, -z};
			case COUNTERCLOCKWISE_90 -> new int[] {z, -x};
			default -> new int[] {x, z};
		};
	}

	static double[] toWorld(double x, double z, Rotation rot) {
		return switch (rot) {
			case CLOCKWISE_90 -> new double[] {-z, x};
			case CLOCKWISE_180 -> new double[] {-x, -z};
			case COUNTERCLOCKWISE_90 -> new double[] {z, -x};
			default -> new double[] {x, z};
		};
	}

	/** Case monde d'une case locale du modèle. */
	static BlockPos cell(BlockPos origin, Rotation rot, int x, int y, int z) {
		int[] w = toWorld(x, z, rot);
		return origin.offset(w[0], y, w[1]);
	}

	/** Point local (x, z) d'un décalage monde. */
	static int[] toLocal(int wx, int wz, Rotation rot) {
		return switch (rot) {
			case CLOCKWISE_90 -> new int[] {wz, -wx};
			case CLOCKWISE_180 -> new int[] {-wx, -wz};
			case COUNTERCLOCKWISE_90 -> new int[] {-wz, wx};
			default -> new int[] {wx, wz};
		};
	}

	@Override
	public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox chunkBox,
			ChunkPos chunk, BlockPos pivot) {
		place(level, origin, rotation, chunkBox);
	}

	/** Pose le navire (limité à la boîte clip) : blocs, butin des coffres, armes exposées, puis équipage. */
	static void place(ServerLevelAccessor level, BlockPos origin, Rotation rotation, BoundingBox clip) {
		MarineGalleonModel model = MarineGalleonModel.get();
		BoundingBox box = box(origin, rotation);
		int x0 = Math.max(box.minX(), clip.minX());
		int x1 = Math.min(box.maxX(), clip.maxX());
		int z0 = Math.max(box.minZ(), clip.minZ());
		int z1 = Math.min(box.maxZ(), clip.maxZ());
		int y0 = Math.max(box.minY(), clip.minY());
		int y1 = Math.min(box.maxY(), clip.maxY());
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int x = x0; x <= x1; x++) {
			for (int z = z0; z <= z1; z++) {
				int[] l = toLocal(x - origin.getX(), z - origin.getZ(), rotation);
				for (int y = y0; y <= y1; y++) {
					BlockState s = model.at(l[0], y - origin.getY(), l[1]);
					if (s != null) {
						level.setBlock(m.set(x, y, z), s.rotate(rotation), Block.UPDATE_CLIENTS);
					}
				}
			}
		}
		for (MarineGalleonModel.Loot l : model.loot()) {
			BlockPos pos = cell(origin, rotation, l.x(), l.y(), l.z());
			if (clip.isInside(pos)) {
				RandomizableContainer.setBlockEntityLootTable(level, level.getRandom(), pos,
						ResourceKey.create(Registries.LOOT_TABLE, MinePiece.id("chests/" + l.table())));
			}
		}
		for (MarineGalleonModel.Frame f : model.frames()) {
			BlockPos pos = cell(origin, rotation, f.x(), f.y(), f.z());
			if (clip.isInside(pos)) {
				ItemFrame frame = new ItemFrame(level.getLevel(), pos, rotation.rotate(f.facing()));
				frame.setItem(new ItemStack(f.item()), false);
				level.addFreshEntity(frame);
			}
		}
		for (MarineGalleonModel.Stand st : model.stands()) {
			BlockPos pos = cell(origin, rotation, st.x(), st.y(), st.z());
			if (clip.isInside(pos)) {
				ArmorStand a = new ArmorStand(level.getLevel(), pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
				a.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, rotation.rotate(st.facing()).toYRot(), 0.0F);
				a.setShowArms(true);
				a.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
				a.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(ModItems.MARINE_SABER));
				level.addFreshEntity(a);
			}
		}
		for (MarineGalleonModel.Crew c : model.crew()) {
			double[] w = toWorld(c.x(), c.z(), rotation);
			double wx = origin.getX() + w[0];
			double wz = origin.getZ() + w[1];
			BlockPos pos = BlockPos.containing(wx, origin.getY() + c.y(), wz);
			if (!clip.isInside(pos)) {
				continue;
			}
			minepiece.noah.entity.MarineEntity v = (c.gunner() ? minepiece.noah.entity.ModEntities.MARINE_GUNNER : minepiece.noah.entity.ModEntities.MARINE)
					.create(level.getLevel(), EntitySpawnReason.STRUCTURE);
			if (v == null) {
				continue;
			}
			v.snapTo(wx, origin.getY() + c.y(), wz, level.getRandom().nextFloat() * 360.0F, 0.0F);
			v.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), EntitySpawnReason.STRUCTURE, null);   // (pas de patrouille en plus)
			v.setPersistenceRequired();
			level.addFreshEntityWithPassengers(v);
		}
	}
}
