package minepiece.noah.world.arlong;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

/** Emprise de l'île d'Arlong Park (pièce de structure sans blocs : l'île est posée par ArlongParkFeature). */
public class ArlongParkPiece extends StructurePiece {
	public ArlongParkPiece(BoundingBox box) {
		super(ArlongPark.PIECE, 0, box);
	}

	public ArlongParkPiece(CompoundTag tag) {
		super(ArlongPark.PIECE, tag);
	}

	@Override
	protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
	}

	@Override
	public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox chunkBox,
			ChunkPos chunk, BlockPos pivot) {
	}
}
