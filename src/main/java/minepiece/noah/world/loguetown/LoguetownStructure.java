package minepiece.noah.world.loguetown;

import java.util.Optional;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

/**
 * Structure "minepiece:loguetown" : emplacement de l'île (trouvée par /locate). Elle ne pose aucun bloc elle-même
 * (voir LoguetownFeature) mais occupe toute l'emprise de l'île.
 */
public class LoguetownStructure extends Structure {
	public static final MapCodec<LoguetownStructure> CODEC = simpleCodec(LoguetownStructure::new);

	public LoguetownStructure(StructureSettings settings) {
		super(settings);
	}

	@Override
	protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
		ChunkPos start = ctx.chunkPos();
		if (!Loguetown.valid(ctx.seed(), start, ctx.chunkGenerator(), ctx.biomeSource(), ctx.randomState(), ctx.heightAccessor())) {
			return Optional.empty();
		}
		int sea = ctx.chunkGenerator().getSeaLevel();
		ChunkPos c = Loguetown.corner(start);
		BoundingBox box = new BoundingBox(c.getMinBlockX(), sea - 12, c.getMinBlockZ(),
				c.getMinBlockX() + Loguetown.CHUNKS * 16 - 1, sea + 90, c.getMinBlockZ() + Loguetown.CHUNKS * 16 - 1);
		return Optional.of(new GenerationStub(new BlockPos(start.getMiddleBlockX(), sea, start.getMiddleBlockZ()),
				builder -> builder.addPiece(new LoguetownPiece(box))));
	}

	@Override
	public StructureType<?> type() {
		return Loguetown.TYPE;
	}
}
