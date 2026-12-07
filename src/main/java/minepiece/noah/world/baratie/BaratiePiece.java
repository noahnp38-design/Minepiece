package minepiece.noah.world.baratie;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

/**
 * Le Baratie posé à un endroit (centre du bateau au niveau de la mer) avec une rotation. Pendant la génération, chaque
 * chunk ne reçoit que les blocs du modèle qui tombent chez lui (aucune écriture hors du chunk), puis les textes des
 * panneaux, le contenu des coffres et l'équipage qui s'y trouvent (dont Zeff : BaratieZeff).
 */
public class BaratiePiece extends StructurePiece {
	private final BlockPos origin;
	private final Rotation rotation;

	public BaratiePiece(BlockPos origin, Rotation rotation) {
		super(Baratie.PIECE, 0, box(origin, rotation));
		this.origin = origin;
		this.rotation = rotation;
	}

	public BaratiePiece(CompoundTag tag) {
		super(Baratie.PIECE, tag);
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
		int[] a = toWorld(BaratieModel.MIN_X, BaratieModel.MIN_Z, rot);
		int[] b = toWorld(BaratieModel.MAX_X, BaratieModel.MAX_Z, rot);
		return new BoundingBox(origin.getX() + Math.min(a[0], b[0]), origin.getY() + BaratieModel.MIN_Y, origin.getZ() + Math.min(a[1], b[1]),
				origin.getX() + Math.max(a[0], b[0]), origin.getY() + BaratieModel.MAX_Y, origin.getZ() + Math.max(a[1], b[1]));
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

	/** Pose le Baratie (limité à la boîte clip) : blocs, textes, coffres, équipage. */
	static void place(ServerLevelAccessor level, BlockPos origin, Rotation rotation, BoundingBox clip) {
		BaratieModel model = BaratieModel.get();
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
		for (BaratieModel.Special sp : model.specials()) {
			int[] w = toWorld(sp.x(), sp.z(), rotation);
			BlockPos pos = new BlockPos(origin.getX() + w[0], origin.getY() + sp.y(), origin.getZ() + w[1]);
			if (!clip.isInside(pos)) {
				continue;
			}
			BlockEntity be = level.getBlockEntity(pos);
			if (sp.lines() != null && be instanceof SignBlockEntity sign) {
				List<Component> lines = List.of(Component.literal(sp.lines()[0]), Component.literal(sp.lines()[1]),
						Component.literal(sp.lines()[2]), Component.literal(sp.lines()[3]));
				SignText text = new SignText(lines, lines, DyeColor.BLUE, false);
				// pendant la génération le panneau n'a pas encore de monde : setText planterait (markUpdated) ;
				// on charge donc ses données comme le jeu le fait pour les panneaux des structures
				CompoundTag tag = new CompoundTag();
				SignText.CODEC.encodeStart(level.registryAccess().createSerializationContext(NbtOps.INSTANCE), text)
						.ifSuccess(t -> tag.put("front_text", t));
				tag.putBoolean("is_waxed", true);
				sign.loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
				sign.setChanged();
			}
			if (sp.items() != null && be instanceof Container box2) {
				for (int i = 0; i < sp.items().length && i < box2.getContainerSize(); i++) {
					box2.setItem(i, sp.items()[i].copy());
				}
			}
		}
		for (BaratieModel.Crew c : model.crew()) {
			double[] w = toWorld(c.x(), c.z(), rotation);
			double wx = origin.getX() + w[0];
			double wz = origin.getZ() + w[1];
			BlockPos pos = BlockPos.containing(wx, origin.getY() + c.y(), wz);
			if (!clip.isInside(pos)) {
				continue;
			}
			Villager v = EntityTypes.VILLAGER.create(level.getLevel(), EntitySpawnReason.STRUCTURE);
			if (v == null) {
				continue;
			}
			v.snapTo(wx, origin.getY() + c.y(), wz, level.getRandom().nextFloat() * 360.0F, 0.0F);
			v.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), EntitySpawnReason.STRUCTURE, null);
			v.setPersistenceRequired();
			level.addFreshEntityWithPassengers(v);
		}
		// Zeff, le chef, derrière le comptoir du bar (épreuve de la Jambe Noire)
		BaratieZeff.placeAtGeneration(level, origin, rotation, clip);
	}
}
