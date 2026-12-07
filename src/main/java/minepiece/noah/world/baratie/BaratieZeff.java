package minepiece.noah.world.baratie;

import minepiece.noah.quest.StoryNpcs;
import minepiece.noah.quest.ZeffEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;

/**
 * Zeff au Baratie : derrière le comptoir du bar de la salle du restaurant (1er étage), au milieu, tourné vers la salle.
 * - à la génération : BaratiePiece.place le pose avec l'équipage (seulement dans le chunk en cours, comme le reste) ;
 * - ensuite, toutes les 2 s (ZeffTrial) : quand un joueur est sur un Baratie dont le chunk du bar est chargé et que Zeff
 *   n'y est pas (Baratie généré avant son arrivée, Zeff enlevé par /kill...), il est remis à sa place.
 */
public final class BaratieZeff {
	/** Case de Zeff dans le repère du modèle (BaratieModel) : entre le comptoir (x 17) et les tonneaux (x 20), au sol. */
	static final int SPOT_X = 18, SPOT_Y = 2, SPOT_Z = 0;

	private BaratieZeff() {}

	/** Case du monde où se tient Zeff. */
	public static BlockPos cell(BlockPos origin, Rotation rotation) {
		int[] w = BaratiePiece.toWorld(SPOT_X, SPOT_Z, rotation);
		return origin.offset(w[0], SPOT_Y, w[1]);
	}

	/** Orientation de Zeff : vers la salle (-x du modèle). */
	public static float yaw(Rotation rotation) {
		int[] d = BaratiePiece.toWorld(-1, 0, rotation);
		return (float) (Mth.atan2(-d[0], d[1]) * Mth.RAD_TO_DEG);
	}

	/** Génération (ou pose immédiate) : Zeff apparaît si sa case est dans la zone posée (clip). */
	static void placeAtGeneration(ServerLevelAccessor level, BlockPos origin, Rotation rotation, BoundingBox clip) {
		BlockPos cell = cell(origin, rotation);
		if (!clip.isInside(cell)) {
			return;
		}
		ZeffEntity zeff = StoryNpcs.ZEFF_TYPE.create(level.getLevel(), EntitySpawnReason.STRUCTURE);
		if (zeff == null) {
			return;
		}
		place(zeff, cell, yaw(rotation));
		level.addFreshEntityWithPassengers(zeff);
	}

	private static void place(ZeffEntity zeff, BlockPos cell, float yaw) {
		zeff.snapTo(cell.getX() + 0.5, cell.getY(), cell.getZ() + 0.5, yaw, 0.0F);
		zeff.setYHeadRot(yaw);
		zeff.setYBodyRot(yaw);
		zeff.setPersistenceRequired();
	}

	/** Toutes les 2 s : remet Zeff à sa place sur les Baratie où se trouvent des joueurs. */
	public static void tick(MinecraftServer server) {
		ServerLevel level = server.overworld();
		if (level.players().isEmpty()) {
			return;
		}
		Structure baratie = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getValue(Baratie.KEY);
		if (baratie == null) {
			return;
		}
		for (ServerPlayer p : level.players()) {
			if (p.isSpectator()) {
				continue;
			}
			StructureStart start = level.structureManager().getStructureAt(p.blockPosition(), baratie);
			if (!start.isValid()) {
				continue;
			}
			for (StructurePiece piece : start.getPieces()) {
				if (piece instanceof BaratiePiece bp) {
					ensure(level, bp.origin(), bp.rotation());
				}
			}
		}
	}

	/** Zeff manque à sa place (chunk du bar chargé avec ses entités) : il revient. Renvoie Zeff s'il a fallu le poser. */
	public static ZeffEntity ensure(ServerLevel level, BlockPos origin, Rotation rotation) {
		BlockPos cell = cell(origin, rotation);
		if (!level.areEntitiesLoaded(ChunkPos.pack(cell))) {
			return null;
		}
		if (!level.getEntities(StoryNpcs.ZEFF_TYPE, new AABB(cell).inflate(10.0), e -> true).isEmpty()) {
			return null;
		}
		ZeffEntity zeff = StoryNpcs.ZEFF_TYPE.create(level, EntitySpawnReason.STRUCTURE);
		if (zeff == null) {
			return null;
		}
		place(zeff, cell, yaw(rotation));
		level.addFreshEntity(zeff);
		minepiece.noah.MinePiece.LOGGER.info("Baratie : Zeff remis à sa place derrière le bar en {}", cell.toShortString());
		return zeff;
	}
}
