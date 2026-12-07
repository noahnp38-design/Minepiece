package minepiece.noah.world.shells;

import java.util.Optional;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

/**
 * Structure "minepiece:shells_town" : emplacement de l'île (trouvée par /locate). Elle ne pose aucun bloc elle-même
 * (voir ShellsTownFeature) mais occupe toute l'emprise de l'île.
 */
public class ShellsTownStructure extends Structure {
	public static final MapCodec<ShellsTownStructure> CODEC = simpleCodec(ShellsTownStructure::new);

	public ShellsTownStructure(StructureSettings settings) {
		super(settings);
	}

	@Override
	protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
		ChunkPos start = ctx.chunkPos();
		if (!ShellsTown.valid(ctx.seed(), start, ctx.chunkGenerator(), ctx.biomeSource(), ctx.randomState(), ctx.heightAccessor())) {
			return Optional.empty();
		}
		int sea = ctx.chunkGenerator().getSeaLevel();
		ChunkPos c = ShellsTown.corner(start);
		BoundingBox box = new BoundingBox(c.getMinBlockX(), sea - 6, c.getMinBlockZ(),
				c.getMinBlockX() + ShellsTown.CHUNKS_X * 16 - 1, sea + ShellsTown.TOP_ABOVE_SEA, c.getMinBlockZ() + ShellsTown.CHUNKS_Z * 16 - 1);
		return Optional.of(new GenerationStub(new BlockPos(start.getMiddleBlockX(), sea, start.getMiddleBlockZ()),
				builder -> builder.addPiece(new ShellsTownPiece(box))));
	}

	@Override
	public StructureType<?> type() {
		return ShellsTown.TYPE;
	}
}
