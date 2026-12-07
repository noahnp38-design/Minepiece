package minepiece.noah.world.marine.galleon;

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
 * Galion de la Marine : le deuxième navire de la Marine (à côté du grand navire de guerre minepiece:marine_ship).
 * Coque galbée bleu marine et blanche, trois mâts aux voiles « MARINE », pièces aménagées (cabine du capitaine, salle
 * des cartes, carré, cuisine, armurerie, couchettes, réfectoire, prison, cale) et 16 coffres à butin
 * (loot_table/chests/galion/*.json). Apparaît en haute mer, aussi rarement que le grand navire, jamais à côté de lui.
 * - code : MarineGalleonStructure (où), MarineGalleonPiece (pose chunk par chunk), MarineGalleonModel (le galion,
 *   bloc par bloc) ; même fréquence que le grand navire (config/minepiece-navire-marine.json) ;
 * - données : worldgen/structure/marine_galleon.json, structure_set/marine_galleon.json,
 *   tags/worldgen/biome/has_structure/marine_galleon.json.
 * /locate structure minepiece:marine_galleon le trouve.
 */
public final class MarineGalleon {
	public static final ResourceKey<Structure> KEY = ResourceKey.create(Registries.STRUCTURE, MinePiece.id("marine_galleon"));

	public static StructureType<MarineGalleonStructure> TYPE;
	public static StructurePieceType PIECE;

	private MarineGalleon() {}

	public static void init() {
		TYPE = Registry.register(BuiltInRegistries.STRUCTURE_TYPE, MinePiece.id("marine_galleon"), () -> MarineGalleonStructure.CODEC);
		PIECE = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, MinePiece.id("marine_galleon"),
				(StructurePieceType.ContextlessType) MarineGalleonPiece::new);
	}

	/** Pose un galion complet tout de suite (chunks chargés), origine au niveau de la mer : tests. */
	public static void placeNow(ServerLevel level, BlockPos origin, Rotation rotation) {
		BoundingBox box = MarineGalleonPiece.box(origin, rotation);
		var light = level.getChunkSource().getLightEngine();
		for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) {
			for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) {
				level.getChunk(x, z);
				for (int sy = box.minY() >> 4; sy <= box.maxY() >> 4; sy++) light.updateSectionStatus(SectionPos.of(x, sy, z), false);
				light.propagateLightSources(new ChunkPos(x, z));
			}
		}
		MarineGalleonPiece.place(level, origin, rotation, box);
		for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) {
			for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) {
				light.propagateLightSources(new ChunkPos(x, z));
			}
		}
	}
}
