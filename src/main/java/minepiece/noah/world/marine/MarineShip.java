package minepiece.noah.world.marine;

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
 * Navire de la Marine : structure qui apparaît au hasard en pleine mer (assez fréquente : une chance par zone de
 * 26 x 26 chunks environ, jamais à moins de 10 chunks d'une Shells Town ni sur l'île d'Arlong Park), orientation au
 * hasard, équipage de Marines à bord.
 * - code : MarineShipStructure (où), MarinePiece (pose chunk par chunk), MarineShipModel (le navire lui-même) ;
 * - données : data/minepiece/worldgen/structure/marine_ship.json, structure_set/marine_ship.json,
 *   tags/worldgen/biome/has_structure/marine_ship.json (océans, sauf gelés).
 * /locate structure minepiece:marine_ship le trouve.
 */
public final class MarineShip {
	public static final ResourceKey<Structure> KEY = ResourceKey.create(Registries.STRUCTURE, MinePiece.id("marine_ship"));

	public static StructureType<MarineShipStructure> TYPE;
	public static StructurePieceType PIECE;

	private MarineShip() {}

	public static void init() {
		TYPE = Registry.register(BuiltInRegistries.STRUCTURE_TYPE, MinePiece.id("marine_ship"), () -> MarineShipStructure.CODEC);
		PIECE = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, MinePiece.id("marine_ship"),
				(StructurePieceType.ContextlessType) MarineShipPiece::new);
	}

	/** Pose un navire complet tout de suite (chunks chargés), centre au niveau de la mer : commandes et tests. */
	public static void placeNow(ServerLevel level, BlockPos origin, Rotation rotation) {
		BoundingBox box = MarineShipPiece.box(origin, rotation);
		for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) {
			for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) {
				level.getChunk(x, z);
			}
		}
		MarineShipPiece.place(level, origin, rotation, box);
	}
}
