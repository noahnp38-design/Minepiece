package minepiece.noah.annexe.world;

import minepiece.noah.annexe.AnnexMob;
import minepiece.noah.annexe.Annexes;
import minepiece.noah.entity.MarineEntity;
import minepiece.noah.entity.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BrushableBlockEntity;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

/**
 * Une structure secondaire posée à un endroit (origine = niveau où l'on marche) avec une rotation, une variante et une
 * graine (détails au hasard). Pendant la génération, chaque chunk ne reçoit que ses propres blocs (aucune écriture hors
 * du chunk), puis les coffres, panneaux, cadres et gardiens qui s'y trouvent.
 */
public class AnnexePiece extends StructurePiece {
	private final AnnexeKind kind;
	private final BlockPos origin;
	private final Rotation rotation;
	private final int variant;
	private final long seed;

	public AnnexePiece(AnnexeKind kind, BlockPos origin, Rotation rotation, int variant, long seed) {
		super(Annexes.PIECE, 0, box(kind, origin, rotation));
		this.kind = kind;
		this.origin = origin;
		this.rotation = rotation;
		this.variant = variant;
		this.seed = seed;
	}

	public AnnexePiece(CompoundTag tag) {
		super(Annexes.PIECE, tag);
		this.kind = AnnexeKind.byId(tag.getStringOr("Kind", "camp_pirate"));
		this.origin = new BlockPos(tag.getIntOr("OX", 0), tag.getIntOr("OY", 63), tag.getIntOr("OZ", 0));
		this.rotation = Rotation.values()[Math.floorMod(tag.getIntOr("Rot", 0), Rotation.values().length)];
		this.variant = tag.getIntOr("Var", 0);
		this.seed = tag.getLongOr("Seed", 0L);
	}

	@Override
	protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
		tag.putString("Kind", kind.id);
		tag.putInt("OX", origin.getX());
		tag.putInt("OY", origin.getY());
		tag.putInt("OZ", origin.getZ());
		tag.putInt("Rot", rotation.ordinal());
		tag.putInt("Var", variant);
		tag.putLong("Seed", seed);
	}

	public AnnexeKind kind() {
		return kind;
	}

	public BlockPos origin() {
		return origin;
	}

	public Rotation rotation() {
		return rotation;
	}

	public int variant() {
		return variant;
	}

	/** Boîte de génération (pour l'aplanissement du terrain : son bas est le niveau du sol). */
	public static BoundingBox box(AnnexeKind kind, BlockPos origin, Rotation rot) {
		int[] a = toWorld(kind.minX, kind.minZ, rot);
		int[] b = toWorld(kind.maxX, kind.maxZ, rot);
		return new BoundingBox(origin.getX() + Math.min(a[0], b[0]), origin.getY() + kind.boxMinY, origin.getZ() + Math.min(a[1], b[1]),
				origin.getX() + Math.max(a[0], b[0]), origin.getY() + kind.maxY, origin.getZ() + Math.max(a[1], b[1]));
	}

	public static int[] toWorld(int x, int z, Rotation rot) {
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

	static int[] toLocal(int wx, int wz, Rotation rot) {
		return switch (rot) {
			case CLOCKWISE_90 -> new int[] {wz, -wx};
			case CLOCKWISE_180 -> new int[] {-wx, -wz};
			case COUNTERCLOCKWISE_90 -> new int[] {-wz, wx};
			default -> new int[] {wx, wz};
		};
	}

	/** Position monde d'un point local entier. */
	public static BlockPos world(BlockPos origin, Rotation rot, int x, int y, int z) {
		int[] w = toWorld(x, z, rot);
		return new BlockPos(origin.getX() + w[0], origin.getY() + y, origin.getZ() + w[1]);
	}

	@Override
	public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox chunkBox,
			ChunkPos chunk, BlockPos pivot) {
		place(level, kind, origin, rotation, variant, seed, chunkBox);
	}

	/** Pose la structure, limitée à la boîte clip : blocs, soutiens, contenus, gardiens. */
	public static void place(ServerLevelAccessor level, AnnexeKind kind, BlockPos origin, Rotation rotation, int variant, long seed, BoundingBox clip) {
		AnnexeModel model = AnnexeModel.get(kind, seed, variant);
		BoundingBox box = box(kind, origin, rotation);
		int x0 = Math.max(box.minX(), clip.minX());
		int x1 = Math.min(box.maxX(), clip.maxX());
		int z0 = Math.max(box.minZ(), clip.minZ());
		int z1 = Math.min(box.maxZ(), clip.maxZ());
		int y0 = Math.max(origin.getY() + model.minY, clip.minY());
		int y1 = Math.min(origin.getY() + model.maxY, clip.maxY());
		if (x0 > x1 || z0 > z1) {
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
					if (model.mode(l[0], ly, l[1]) == AnnexeModel.FILL && !level.getBlockState(m).canBeReplaced()) {
						continue;
					}
					BlockState r = s.rotate(rotation);
					if (r.hasProperty(BlockStateProperties.WATERLOGGED) && level.getFluidState(m).is(FluidTags.WATER)
							&& level.getFluidState(m).isSource()) {
						r = r.setValue(BlockStateProperties.WATERLOGGED, true);
					}
					level.setBlock(m, r, Block.UPDATE_CLIENTS);
				}
				// soutien : de la couche de sol jusqu'au terrain (bords au-dessus d'un creux, pente, eau)
				int from = model.supportFrom(l[0], l[1]);
				if (from != Integer.MIN_VALUE) {
					BlockState sup = model.supportState();
					for (int y = origin.getY() + from - 1; y >= origin.getY() + from - 14 && y >= clip.minY(); y--) {
						m.set(x, y, z);
						BlockState here = level.getBlockState(m);
						if (!here.canBeReplaced() && !here.is(net.minecraft.tags.BlockTags.LEAVES)) {
							break;
						}
						level.setBlock(m, sup, Block.UPDATE_CLIENTS);
					}
				}
			}
		}

		RandomSource rnd = RandomSource.create(seed ^ 0x5DEECE66DL);
		for (AnnexeModel.Loot loot : model.loots) {
			BlockPos p = world(origin, rotation, loot.x(), loot.y(), loot.z());
			if (!clip.isInside(p)) {
				continue;
			}
			BlockEntity be = level.getBlockEntity(p);
			if (be instanceof BrushableBlockEntity brush) {
				brush.setLootTable(Annexes.loot(loot.table()), rnd.nextLong());
			} else {
				RandomizableContainer.setBlockEntityLootTable(level, rnd, p, Annexes.loot(loot.table()));
			}
		}
		for (AnnexeModel.Sign sign : model.signs) {
			BlockPos p = world(origin, rotation, sign.x(), sign.y(), sign.z());
			if (clip.isInside(p) && level.getBlockEntity(p) instanceof SignBlockEntity be) {
				java.util.List<Component> lines = new java.util.ArrayList<>();
				for (int i = 0; i < SignText.LINES; i++) {
					String key = i < sign.lines().length ? sign.lines()[i] : "";
					lines.add(key.isEmpty() ? Component.empty() : Component.translatable(key));
				}
				// pas de setText / setWaxed : pendant la génération le bloc n'a pas encore de monde (level null) et ces
				// méthodes veulent prévenir les joueurs -> crash. On passe par ses données, comme les structures vanilla.
				SignText text = new SignText(lines, lines, net.minecraft.world.item.DyeColor.BLACK, false);
				CompoundTag tag = be.saveWithoutMetadata(level.registryAccess());
				tag.store("front_text", SignText.CODEC, level.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE), text);
				tag.putBoolean("is_waxed", true);
				be.loadCustomOnly(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,
						level.registryAccess(), tag));
				be.setChanged();
			}
		}
		for (AnnexeModel.Dispense d : model.dispensers) {
			BlockPos p = world(origin, rotation, d.x(), d.y(), d.z());
			if (clip.isInside(p) && level.getBlockEntity(p) instanceof DispenserBlockEntity be) {
				be.setItem(0, d.stack().copy());
			}
		}
		for (AnnexeModel.Frame f : model.frames) {
			BlockPos p = world(origin, rotation, f.x(), f.y(), f.z());
			if (!clip.isInside(p)) {
				continue;
			}
			Direction dir = rotation.rotate(f.facing());
			ItemFrame frame = new ItemFrame(level.getLevel(), p, dir);
			frame.setItem(f.stack().copy(), false);
			level.addFreshEntity(frame);
		}
		for (AnnexeModel.Spawn s : model.spawns) {
			double[] w = toWorld(s.x(), s.z(), rotation);
			double wx = origin.getX() + w[0];
			double wz = origin.getZ() + w[1];
			double wy = origin.getY() + s.y();
			BlockPos pos = BlockPos.containing(wx, wy, wz);
			if (!clip.isInside(pos)) {
				continue;
			}
			Mob mob = create(level, s.guard(), pos);
			if (mob == null) {
				continue;
			}
			mob.snapTo(wx, wy, wz, rnd.nextFloat() * 360.0F, 0.0F);
			mob.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), EntitySpawnReason.STRUCTURE, null);
			mob.setPersistenceRequired();
			if (mob instanceof AnnexMob a) {
				a.guard(pos);
			} else if (s.guard() != AnnexeModel.Guard.DROWNED) {
				mob.setHomeTo(pos, AnnexMob.GUARD_RADIUS);
			}
			if (s.guard() == AnnexeModel.Guard.LIEUTENANT) {
				lieutenant(mob);
			}
			level.addFreshEntityWithPassengers(mob);
		}
	}

	private static Mob create(ServerLevelAccessor level, AnnexeModel.Guard g, BlockPos pos) {
		EntityType<? extends Mob> type = switch (g) {
			case PIRATE -> Annexes.type(AnnexMob.Kind.PIRATE);
			case PIRATE_GUNNER -> Annexes.type(AnnexMob.Kind.PIRATE_GUNNER);
			case CAPTAIN -> Annexes.type(AnnexMob.Kind.CAPTAIN);
			case HUNTER -> Annexes.type(AnnexMob.Kind.HUNTER);
			case HUNTER_GUNNER -> Annexes.type(AnnexMob.Kind.HUNTER_GUNNER);
			case MARINE, LIEUTENANT -> ModEntities.MARINE;
			case MARINE_GUNNER -> ModEntities.MARINE_GUNNER;
			// noyé dans l'eau, pirate naufragé au sec
			case DROWNED -> level.getFluidState(pos).is(FluidTags.WATER) ? net.minecraft.world.entity.EntityTypes.DROWNED : Annexes.type(AnnexMob.Kind.PIRATE);
		};
		return type.create(level.getLevel(), EntitySpawnReason.STRUCTURE);
	}

	/** Lieutenant de l'avant-poste : un Marine renforcé, nommé. */
	private static void lieutenant(Mob mob) {
		if (!(mob instanceof MarineEntity)) {
			return;
		}
		var hp = mob.getAttribute(Attributes.MAX_HEALTH);
		if (hp != null) hp.setBaseValue(70.0);
		var atk = mob.getAttribute(Attributes.ATTACK_DAMAGE);
		if (atk != null) atk.setBaseValue(6.0);
		var armor = mob.getAttribute(Attributes.ARMOR);
		if (armor != null) armor.setBaseValue(7.0);
		mob.setHealth(mob.getMaxHealth());
		mob.setCustomName(Component.translatable("annexe.minepiece.lieutenant"));
	}
}
