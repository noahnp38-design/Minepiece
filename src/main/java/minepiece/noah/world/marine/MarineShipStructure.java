package minepiece.noah.world.marine;

import java.util.Optional;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

/**
 * Structure "minepiece:marine_ship" : un navire de la Marine, en pleine mer uniquement (biomes de
 * data/minepiece/tags/worldgen/biome/has_structure/marine_ship.json). Refusé s'il y a la moindre terre ou un haut-fond
 * sous l'emprise (fond à moins de 8 blocs sous la surface sur une grille de 5 x 5 points), ou sur l'île d'Arlong Park.
 * Orientation au hasard.
 */
public class MarineShipStructure extends Structure {
	public static final MapCodec<MarineShipStructure> CODEC = simpleCodec(MarineShipStructure::new);
	/** Demi-emprise (blocs) vérifiée autour du centre : la longueur du navire. */
	private static final int HALF = 34;

	public MarineShipStructure(StructureSettings settings) {
		super(settings);
	}

	@Override
	protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
		ChunkPos start = ctx.chunkPos();
		ChunkGenerator gen = ctx.chunkGenerator();
		int sea = gen.getSeaLevel();
		int cx = start.getMiddleBlockX();
		int cz = start.getMiddleBlockZ();
		for (int i = -2; i <= 2; i++) {
			for (int j = -2; j <= 2; j++) {
				int x = cx + HALF * i / 2;
				int z = cz + HALF * j / 2;
				if (gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, ctx.heightAccessor(), ctx.randomState()) > sea - 8) {
					return Optional.empty();
				}
			}
		}
		if (minepiece.noah.world.arlong.ArlongPark.near(ctx.seed(), start, 12, gen, ctx.biomeSource(), ctx.randomState(), ctx.heightAccessor())
				|| minepiece.noah.world.loguetown.Loguetown.near(ctx.seed(), start, 14, gen, ctx.biomeSource(), ctx.randomState(), ctx.heightAccessor())) {
			return Optional.empty();
		}
		Rotation rot = Rotation.getRandom(ctx.random());
		BlockPos origin = new BlockPos(cx, sea, cz);
		return Optional.of(new GenerationStub(origin, builder -> builder.addPiece(new MarineShipPiece(origin, rot))));
	}

	@Override
	public StructureType<?> type() {
		return MarineShip.TYPE;
	}
}
