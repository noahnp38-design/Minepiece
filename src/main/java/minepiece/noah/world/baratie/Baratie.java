package minepiece.noah.world.baratie;

import minepiece.noah.MinePiece;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;

/**
 * Le Baratie, restaurant flottant d'East Blue : structure qui apparaît en pleine mer (rare : une chance par zone de
 * 36 x 36 chunks environ, jamais à moins de 10 chunks d'une Shells Town).
 * - code : BaratieStructure (où), BaratiePiece (pose chunk par chunk), BaratieModel (le bateau lui-même) ;
 * - données : data/minepiece/worldgen/structure/baratie.json, structure_set/baratie.json,
 *   tags/worldgen/biome/has_structure/baratie.json (océans tempérés, chauds et froids, pas les océans gelés).
 * /locate structure minepiece:baratie le trouve.
 */
public final class Baratie {
	public static final ResourceKey<Structure> KEY = ResourceKey.create(Registries.STRUCTURE, MinePiece.id("baratie"));

	public static StructureType<BaratieStructure> TYPE;
	public static StructurePieceType PIECE;

	private Baratie() {}

	public static void init() {
		TYPE = Registry.register(BuiltInRegistries.STRUCTURE_TYPE, MinePiece.id("baratie"), () -> BaratieStructure.CODEC);
		PIECE = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, MinePiece.id("baratie"),
				(StructurePieceType.ContextlessType) BaratiePiece::new);
	}

	/** Pose un Baratie complet directement dans le monde (chunks chargés), centre au niveau de la mer. */
	public static void placeNow(ServerLevel level, BlockPos origin, Rotation rotation) {
		BoundingBox box = BaratiePiece.box(origin, rotation);
		for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) {
			for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) {
				level.getChunk(x, z);
			}
		}
		BaratiePiece.place(level, origin, rotation, box);
	}
}
