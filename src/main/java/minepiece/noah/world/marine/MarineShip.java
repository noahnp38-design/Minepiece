package minepiece.noah.world.marine;

import minepiece.noah.MinePiece;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;

/**
 * Grand navire de guerre de la Marine : structure en blocs qui apparaît en haute mer (assez rare : une tentative par zone
 * de 36 x 36 chunks, gardée seulement si toute l'emprise est en eau profonde, dans un océan, loin des autres structures),
 * orientation au hasard, équipage de Marines, officiers et capitaine à bord, coffres remplis.
 * - code : MarineShipStructure (où), MarineShipPiece (pose chunk par chunk), MarineShipModel (le navire lui-même, bloc
 *   par bloc), MarineShipShape (forme de la coque), MarineShipLogo (logo des voiles), MarineShipConfig (fréquence),
 *   MarineShipCommands (/navire_marine) ;
 * - données : data/minepiece/worldgen/structure/marine_ship.json, structure_set/marine_ship.json,
 *   tags/worldgen/biome/has_structure/marine_ship.json (océans, sauf gelés), loot_table/chests/navire/*.json.
 * /locate structure minepiece:marine_ship le trouve.
 */
public final class MarineShip {
	public static final ResourceKey<Structure> KEY = ResourceKey.create(Registries.STRUCTURE, MinePiece.id("marine_ship"));

	public static StructureType<MarineShipStructure> TYPE;
	public static StructurePieceType PIECE;

	private MarineShip() {}

	public static void init() {
		MarineShipConfig.load();
		TYPE = Registry.register(BuiltInRegistries.STRUCTURE_TYPE, MinePiece.id("marine_ship"), () -> MarineShipStructure.CODEC);
		PIECE = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, MinePiece.id("marine_ship"),
				(StructurePieceType.ContextlessType) MarineShipPiece::new);
		MarineShipCommands.init();
	}

	/** Pose un navire complet tout de suite (chunks chargés), origine au niveau de la mer : commande et tests. */
	public static void placeNow(ServerLevel level, BlockPos origin, Rotation rotation) {
		BoundingBox box = MarineShipPiece.box(origin, rotation);
		for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) {
			for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) {
				level.getChunk(x, z);
			}
		}
		// lumière du ciel : les tranches de chunk vides avant la pose (haut des mâts et des voiles) restaient noires ; on les
		// déclare d'abord au moteur de lumière (éclairées par le ciel), puis on repropage après la pose
		var light = level.getChunkSource().getLightEngine();
		for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) {
			for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) {
				for (int sy = box.minY() >> 4; sy <= box.maxY() >> 4; sy++) light.updateSectionStatus(SectionPos.of(x, sy, z), false);
				light.propagateLightSources(new ChunkPos(x, z));
			}
		}
		MarineShipPiece.place(level, origin, rotation, box);
		for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) {
			for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) {
				light.propagateLightSources(new ChunkPos(x, z));
			}
		}
	}
}
