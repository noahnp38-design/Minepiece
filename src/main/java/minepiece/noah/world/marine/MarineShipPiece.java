package minepiece.noah.world.marine;

import minepiece.noah.MinePiece;
import minepiece.noah.entity.MarineEntity;
import minepiece.noah.entity.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * Le grand navire de guerre de la Marine posé à un endroit (origine : milieu du navire, premier bloc d'air au-dessus de
 * la mer) avec une rotation. Pendant la génération, chaque chunk ne reçoit que ce qui tombe chez lui : ses blocs, ses
 * coffres (tables chests/navire/...), ses cadres et les Marines de l'équipage qui s'y tiennent ; rien n'est donc posé ni
 * créé deux fois, et rien n'est écrit dans un chunk voisin.
 * <p>
 * L'eau : les blocs posés hors de la coque (roues, ancres, chaînes) sont gorgés d'eau s'ils sont dans la mer ; ceux de
 * l'intérieur ne le sont jamais, et le modèle remplit d'air tout le creux de la coque (pièces sèches).
 */
public class MarineShipPiece extends StructurePiece {
	/** Version du navire enregistrée avec la pièce : une ancienne pièce (petit navire d'avant) n'est plus posée. */
	private static final int VERSION = 2;

	private final BlockPos origin;
	private final Rotation rotation;
	private final int version;

	public MarineShipPiece(BlockPos origin, Rotation rotation) {
		super(MarineShip.PIECE, 0, box(origin, rotation));
		this.origin = origin;
		this.rotation = rotation;
		this.version = VERSION;
	}

	public MarineShipPiece(CompoundTag tag) {
		super(MarineShip.PIECE, tag);
		this.origin = new BlockPos(tag.getIntOr("OX", 0), tag.getIntOr("OY", 63), tag.getIntOr("OZ", 0));
		this.rotation = Rotation.values()[Math.floorMod(tag.getIntOr("Rot", 0), Rotation.values().length)];
		this.version = tag.getIntOr("V", 1);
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
		tag.putInt("V", version);
	}

	/** Boîte englobante du modèle tourné. */
	static BoundingBox box(BlockPos origin, Rotation rot) {
		int[] a = toWorld(MarineShipModel.MIN_X, MarineShipModel.MIN_Z, rot);
		int[] b = toWorld(MarineShipModel.MAX_X, MarineShipModel.MAX_Z, rot);
		return new BoundingBox(origin.getX() + Math.min(a[0], b[0]), origin.getY() + MarineShipModel.MIN_Y, origin.getZ() + Math.min(a[1], b[1]),
				origin.getX() + Math.max(a[0], b[0]), origin.getY() + MarineShipModel.MAX_Y, origin.getZ() + Math.max(a[1], b[1]));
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

	/** Position monde d'une case locale. */
	static BlockPos world(BlockPos origin, Rotation rot, int x, int y, int z) {
		int[] w = toWorld(x, z, rot);
		return new BlockPos(origin.getX() + w[0], origin.getY() + y, origin.getZ() + w[1]);
	}

	/** Table de butin chests/navire/&lt;name&gt;. */
	public static ResourceKey<LootTable> loot(String name) {
		return ResourceKey.create(Registries.LOOT_TABLE, MinePiece.id("chests/navire/" + name));
	}

	@Override
	public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox chunkBox,
			ChunkPos chunk, BlockPos pivot) {
		if (version < VERSION) {
			return;   // pièce du petit navire d'avant, enregistrée dans un ancien monde : on ne mélange pas les deux modèles
		}
		place(level, origin, rotation, chunkBox);
	}

	/** Pose le navire (limité à la boîte clip) : blocs, coffres, cadres, puis équipage. */
	static void place(ServerLevelAccessor level, BlockPos origin, Rotation rotation, BoundingBox clip) {
		MarineShipModel model = MarineShipModel.get();
		BoundingBox box = box(origin, rotation);
		int x0 = Math.max(box.minX(), clip.minX());
		int x1 = Math.min(box.maxX(), clip.maxX());
		int z0 = Math.max(box.minZ(), clip.minZ());
		int z1 = Math.min(box.maxZ(), clip.maxZ());
		int y0 = Math.max(box.minY(), clip.minY());
		int y1 = Math.min(box.maxY(), clip.maxY());
		if (x0 > x1 || z0 > z1 || y0 > y1) {
			return;
		}
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int x = x0; x <= x1; x++) {
			for (int z = z0; z <= z1; z++) {
				int[] l = toLocal(x - origin.getX(), z - origin.getZ(), rotation);
				for (int y = y0; y <= y1; y++) {
					int ly = y - origin.getY();
					BlockState s = model.at(l[0], ly, l[1]);
					if (s == null) {
						continue;
					}
					m.set(x, y, z);
					BlockState r = s.rotate(rotation);
					if (r.hasProperty(BlockStateProperties.WATERLOGGED) && !model.dry(l[0], ly, l[1])
							&& level.getFluidState(m).is(FluidTags.WATER) && level.getFluidState(m).isSource()) {
						r = r.setValue(BlockStateProperties.WATERLOGGED, true);
					}
					level.setBlock(m, r, Block.UPDATE_CLIENTS);
				}
			}
		}

		// butin : graine propre à chaque navire (même contenu si le chunk est recréé)
		RandomSource rnd = RandomSource.create(origin.asLong() ^ 0x6D61726E65L);
		for (MarineShipModel.Loot loot : model.loots()) {
			BlockPos p = world(origin, rotation, loot.x(), loot.y(), loot.z());
			long seed = rnd.nextLong();
			if (clip.isInside(p)) {
				RandomizableContainer.setBlockEntityLootTable(level, RandomSource.create(seed), p, loot(loot.table()));
			}
		}
		for (MarineShipModel.Frame f : model.frames()) {
			BlockPos p = world(origin, rotation, f.x(), f.y(), f.z());
			if (!clip.isInside(p)) {
				continue;
			}
			Direction dir = rotation.rotate(f.facing());
			ItemFrame frame = new ItemFrame(level.getLevel(), p, dir);
			frame.setItem(f.stack().copy(), false);
			level.addFreshEntity(frame);
		}

		// équipage : chaque Marine n'est créé que par le chunk où il se tient (jamais deux fois)
		for (MarineShipModel.Crew c : model.crew()) {
			double[] w = toWorld(c.x(), c.z(), rotation);
			double wx = origin.getX() + w[0];
			double wz = origin.getZ() + w[1];
			double wy = origin.getY() + c.y();
			BlockPos pos = BlockPos.containing(wx, wy, wz);
			if (!clip.isInside(pos)) {
				continue;
			}
			MarineEntity v = (c.role() == MarineShipModel.Role.GUNNER ? ModEntities.MARINE_GUNNER : ModEntities.MARINE)
					.create(level.getLevel(), EntitySpawnReason.STRUCTURE);
			if (v == null) {
				continue;
			}
			v.snapTo(wx, wy, wz, level.getRandom().nextFloat() * 360.0F, 0.0F);
			v.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), EntitySpawnReason.STRUCTURE, null);   // (pas de patrouille en plus)
			v.setPersistenceRequired();
			v.setHomeTo(pos, c.home());
			switch (c.role()) {
				case OFFICER -> rank(v, 70.0, 6.0, 7.0, "navire.minepiece.officier");
				case CAPTAIN -> rank(v, 120.0, 9.0, 10.0, "navire.minepiece.capitaine");
				default -> {}
			}
			level.addFreshEntityWithPassengers(v);
		}
	}

	/** Officier ou capitaine : un Marine renforcé et nommé. */
	private static void rank(MarineEntity v, double health, double attack, double armor, String name) {
		var hp = v.getAttribute(Attributes.MAX_HEALTH);
		if (hp != null) hp.setBaseValue(health);
		var atk = v.getAttribute(Attributes.ATTACK_DAMAGE);
		if (atk != null) atk.setBaseValue(attack);
		var arm = v.getAttribute(Attributes.ARMOR);
		if (arm != null) arm.setBaseValue(armor);
		v.setHealth(v.getMaxHealth());
		v.setCustomName(Component.translatable(name));
	}
}
