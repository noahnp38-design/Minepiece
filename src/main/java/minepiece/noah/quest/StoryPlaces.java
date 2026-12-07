package minepiece.noah.quest;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.mojang.serialization.Codec;
import minepiece.noah.MinePiece;
import minepiece.noah.boss.buggy.BuggyEntity;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.entity.MarineEntity;
import minepiece.noah.entity.ModEntities;
import minepiece.noah.entity.MorganEntity;
import minepiece.noah.world.loguetown.Loguetown;
import minepiece.noah.world.shells.ShellsTown;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.phys.AABB;

/**
 * Les îles de l'histoire (Shells Town, Loguetown) : où elles sont, et qui doit y être.
 *
 * - Position : la première fois qu'une quête en a besoin, l'île la plus proche est cherchée comme avec /locate
 *   (Shells Town depuis le village de départ, Loguetown depuis Shells Town) et son coin est retenu pour tout le monde
 *   (attachement du monde). Un opérateur peut en choisir une autre : /quete lieu &lt;île&gt; (centre de l'île = sa position).
 * - Habitants : quand un joueur approche, Rika est remise à son poste sur l'avenue de Shells Town si elle manque ; pendant
 *   les quêtes, les soldats de Morgan (4 à la fois) puis Morgan lui-même apparaissent dans la cour de la base, et Baggy sur
 *   l'échafaud de Loguetown s'il n'y est plus.
 * Les points d'apparition sont en coordonnées du fichier de l'île (voir tools/... et la carte des notes de passation).
 */
public final class StoryPlaces {
	/** Une île : structure, taille (blocs), niveau de l'eau dans le fichier, centre, rayon d'arrivée. */
	record Island(String id, ResourceKey<Structure> key, int sizeX, int sizeZ, int waterTop, int centerX, int centerZ, int arrive) {}

	static final Island SHELLS = new Island(Quests.SHELLS_TOWN, ResourceKey.create(Registries.STRUCTURE, MinePiece.id("shells_town")),
			ShellsTown.CHUNKS_X * 16, ShellsTown.CHUNKS_Z * 16, ShellsTown.FILE_WATER_TOP, 136, 152, 150);
	static final Island LOGUE = new Island(Quests.LOGUETOWN, Loguetown.KEY,
			Loguetown.CHUNKS * 16, Loguetown.CHUNKS * 16, Loguetown.FILE_WATER_TOP, 160, 160, 170);

	/** Shells Town : Rika sur l'avenue, Morgan au milieu de la cour de la base, soldats autour de la cour. */
	static final BlockPos RIKA_SPOT = new BlockPos(133, 16, 118);
	static final BlockPos MORGAN_SPOT = new BlockPos(133, 31, 182);
	static final BlockPos[] SOLDIER_SPOTS = {
			new BlockPos(100, 31, 190), new BlockPos(170, 31, 190), new BlockPos(162, 31, 172), new BlockPos(133, 31, 210)};
	/** Loguetown : Baggy sur l'échafaud (comme LoguetownFeature). */
	static final BlockPos BUGGY_SPOT = new BlockPos(170, Loguetown.FILE_GROUND + 11, 166);
	/** Soldats de Morgan présents en même temps pendant la quête 5. */
	private static final int SOLDIERS = 4;

	/** Monde : coin de chaque île de l'histoire (x, décalage vertical du fichier, z). Sauvegardé. */
	public static final AttachmentType<Map<String, BlockPos>> CORNERS = AttachmentRegistry.<Map<String, BlockPos>>create(
			MinePiece.id("story_places"),
			builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, BlockPos.CODEC)));

	private StoryPlaces() {}

	/** Charge la classe au démarrage : l'attachement CORNERS doit exister avant la lecture du monde. */
	static void init() {
		MinePiece.LOGGER.debug("Îles de l'histoire : {}", CORNERS.identifier());
	}

	static Island island(String id) {
		return Quests.SHELLS_TOWN.equals(id) ? SHELLS : Quests.LOGUETOWN.equals(id) ? LOGUE : null;
	}

	/** Coin de l'île (déjà connue), ou null. */
	public static BlockPos corner(ServerLevel overworld, String id) {
		Map<String, BlockPos> map = overworld.getAttached(CORNERS);
		return map == null ? null : map.get(id);
	}

	/** Centre de l'île au niveau de la mer, ou null si elle n'est pas encore connue. */
	public static BlockPos center(ServerLevel overworld, String id) {
		Island is = island(id);
		BlockPos c = corner(overworld, id);
		return is == null || c == null ? null : new BlockPos(c.getX() + is.centerX, overworld.getSeaLevel(), c.getZ() + is.centerZ);
	}

	/** Point du fichier de l'île en coordonnées du monde (null si l'île n'est pas connue). */
	static BlockPos at(ServerLevel overworld, String id, BlockPos file) {
		BlockPos c = corner(overworld, id);
		return c == null ? null : c.offset(file);
	}

	/**
	 * Trouve (une seule fois par monde) l'île la plus proche de « from » et la retient. Retourne son centre, ou null
	 * si aucune n'existe à portée (monde sans océan...).
	 */
	public static BlockPos resolve(ServerLevel overworld, String id, BlockPos from) {
		BlockPos known = center(overworld, id);
		if (known != null) {
			return known;
		}
		Island is = island(id);
		if (is == null) {
			return null;
		}
		Optional<Holder.Reference<Structure>> holder = overworld.registryAccess().lookupOrThrow(Registries.STRUCTURE).get(is.key);
		if (holder.isEmpty()) {
			return null;
		}
		long t0 = System.currentTimeMillis();
		BlockPos found = overworld.findNearestMapStructure(HolderSet.direct(holder.get()), from, 200, false);
		MinePiece.LOGGER.info("Quêtes : recherche de {} depuis {} : {} ({} ms)", id, from.toShortString(),
				found == null ? "aucune" : found.toShortString(), System.currentTimeMillis() - t0);
		if (found == null) {
			return null;
		}
		ChunkPos start = new ChunkPos(found.getX() >> 4, found.getZ() >> 4);
		ChunkPos c = id.equals(Quests.SHELLS_TOWN) ? ShellsTown.corner(start) : Loguetown.corner(start);
		setCorner(overworld, id, new BlockPos(c.getMinBlockX(), (overworld.getSeaLevel() - 1) - is.waterTop, c.getMinBlockZ()));
		return center(overworld, id);
	}

	/** /quete lieu : le centre de l'île est placé à cette position (le sol du fichier à sa hauteur). */
	public static void override(ServerLevel overworld, String id, BlockPos center) {
		Island is = island(id);
		if (is == null) {
			return;
		}
		int groundY = id.equals(Quests.SHELLS_TOWN) ? RIKA_SPOT.getY() : Loguetown.FILE_GROUND + 1;
		setCorner(overworld, id, new BlockPos(center.getX() - is.centerX, center.getY() - groundY, center.getZ() - is.centerZ));
	}

	private static void setCorner(ServerLevel overworld, String id, BlockPos corner) {
		Map<String, BlockPos> map = overworld.getAttached(CORNERS);
		Map<String, BlockPos> copy = map == null ? new HashMap<>() : new HashMap<>(map);
		copy.put(id, corner);
		overworld.setAttached(CORNERS, copy);
	}

	/** Le joueur est-il arrivé sur l'île (distance horizontale au centre) ? */
	static boolean arrived(ServerPlayer p, String id) {
		if (p.level().dimension() != Level.OVERWORLD) {
			return false;
		}
		ServerLevel level = (ServerLevel) p.level();
		BlockPos c = center(level, id);
		Island is = island(id);
		if (c == null || is == null) {
			return false;
		}
		double dx = p.getX() - (c.getX() + 0.5), dz = p.getZ() - (c.getZ() + 0.5);
		return dx * dx + dz * dz <= is.arrive * (double) is.arrive;
	}

	/** Point de rendez-vous à montrer au joueur pour un lieu de quête (null = inconnu). */
	static BlockPos poi(ServerLevel overworld, String what) {
		return switch (what) {
			case "rika" -> {
				BlockPos last = StoryNpcs.lastKnown(overworld, StoryNpcs.RIKA);
				yield last != null ? last : at(overworld, Quests.SHELLS_TOWN, RIKA_SPOT);
			}
			case "morgan", "morgan_soldier" -> at(overworld, Quests.SHELLS_TOWN, MORGAN_SPOT);
			case "buggy" -> at(overworld, Quests.LOGUETOWN, BUGGY_SPOT);
			default -> null;
		};
	}

	// ------------------------------------------------------------------ Log Pose

	/** Règle le Log Pose du joueur (ou lui en donne un) sur cette position. */
	static void tuneLogPose(ServerPlayer p, BlockPos target) {
		net.minecraft.world.item.ItemStack pose = null;
		for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
			net.minecraft.world.item.ItemStack s = p.getInventory().getItem(i);
			if (s.is(minepiece.noah.item.ModItems.LOG_POSE)) {
				pose = s;
				break;
			}
		}
		if (pose == null) {
			pose = new net.minecraft.world.item.ItemStack(minepiece.noah.item.ModItems.LOG_POSE);
			QuestManager.give(p, pose);
			pose = findPose(p);
		}
		if (pose != null) {
			pose.set(net.minecraft.core.component.DataComponents.LODESTONE_TRACKER,
					new net.minecraft.world.item.component.LodestoneTracker(Optional.of(GlobalPos.of(Level.OVERWORLD, target)), false));
		}
	}

	private static net.minecraft.world.item.ItemStack findPose(ServerPlayer p) {
		for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
			net.minecraft.world.item.ItemStack s = p.getInventory().getItem(i);
			if (s.is(minepiece.noah.item.ModItems.LOG_POSE)) {
				return s;
			}
		}
		return null;
	}

	// ------------------------------------------------------------------ habitants

	/** Toutes les 2 s : remet en place les personnages dont les joueurs proches ont besoin. */
	static void tick(MinecraftServer server) {
		ServerLevel level = server.overworld();
		List<ServerPlayer> players = level.players();
		if (players.isEmpty()) {
			return;
		}
		BlockPos shells = corner(level, Quests.SHELLS_TOWN);
		if (shells != null) {
			AABB box = box(level, SHELLS, shells);
			List<ServerPlayer> near = players.stream().filter(p -> !p.isSpectator() && box.inflate(48).contains(p.position())).toList();
			if (!near.isEmpty()) {
				BlockPos rika = shells.offset(RIKA_SPOT);
				if (level.hasChunkAt(rika) && level.getEntities(StoryNpcs.RIKA_TYPE, box, e -> true).isEmpty()) {
					RikaEntity r = spawn(level, StoryNpcs.RIKA_TYPE, rika, 180.0F);
					if (r != null) {
						StoryNpcs.remember(level, StoryNpcs.RIKA, r.blockPosition());
					}
				}
				BlockPos yard = shells.offset(MORGAN_SPOT);
				boolean soldiers = near.stream().anyMatch(p -> needs(p, Quests.VILLE_BOTTE) && p.blockPosition().closerThan(yard, 110));
				boolean morgan = near.stream().anyMatch(p -> needs(p, Quests.MAIN_HACHE) && p.blockPosition().closerThan(yard, 110));
				if (soldiers && level.hasChunkAt(yard)) {
					int alive = level.getEntitiesOfClass(MarineEntity.class, box, m -> !(m instanceof MorganEntity) && m.isAlive()).size();
					for (int i = alive; i < SOLDIERS; i++) {
						BlockPos spot = shells.offset(SOLDIER_SPOTS[i % SOLDIER_SPOTS.length]);
						if (level.hasChunkAt(spot)) {
							spawn(level, ModEntities.MARINE, spot, level.getRandom().nextFloat() * 360.0F);
						}
					}
				}
				if (morgan && level.hasChunkAt(yard) && level.getEntities(ModEntities.MORGAN, box, e -> e.isAlive()).isEmpty()) {
					if (spawn(level, ModEntities.MORGAN, yard, 0.0F) != null) {
						for (ServerPlayer p : near) {
							if (needs(p, Quests.MAIN_HACHE)) {
								p.sendSystemMessage(Component.translatable("story.minepiece.event.morgan"));
							}
						}
					}
				}
			}
		}
		BlockPos logue = corner(level, Quests.LOGUETOWN);
		if (logue != null) {
			AABB box = box(level, LOGUE, logue);
			BlockPos scaffold = logue.offset(BUGGY_SPOT);
			boolean buggy = players.stream().anyMatch(p -> !p.isSpectator() && needs(p, Quests.CLOWN) && p.blockPosition().closerThan(scaffold, 120));
			if (buggy && level.hasChunkAt(scaffold) && level.getEntitiesOfClass(BuggyEntity.class, box, e -> e.isAlive()).isEmpty()) {
				spawn(level, ModEntities.BUGGY, scaffold, 0.0F);
			}
		}
	}

	/** Le joueur a-t-il cette quête en cours, objectifs pas encore remplis ? */
	private static boolean needs(ServerPlayer p, String quest) {
		QuestLog log = QuestManager.log(p);
		Quest q = Quests.get(quest);
		return log.isActive(quest) && q != null && log.progress(quest, 0) < q.goals().get(0).count();
	}

	private static AABB box(ServerLevel level, Island is, BlockPos corner) {
		return new AABB(corner.getX(), level.getMinY(), corner.getZ(), corner.getX() + is.sizeX, level.getMaxY(), corner.getZ() + is.sizeZ);
	}

	private static <T extends Mob> T spawn(ServerLevel level, EntityType<T> type, BlockPos approx, float yaw) {
		T mob = type.create(level, EntitySpawnReason.EVENT);
		if (mob == null) {
			return null;
		}
		BlockPos at = stand(level, approx);
		mob.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0.0F);
		mob.setYHeadRot(yaw);
		mob.setYBodyRot(yaw);
		mob.setPersistenceRequired();
		level.addFreshEntity(mob);
		return mob;
	}

	/** Endroit où se tenir près de « approx » : sol solide et deux blocs libres au-dessus (sinon approx). */
	static BlockPos stand(ServerLevel level, BlockPos approx) {
		for (int r = 0; r <= 3; r++) {
			for (int dx = -r; dx <= r; dx++) {
				for (int dz = -r; dz <= r; dz++) {
					if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
						continue;
					}
					for (int dy = 4; dy >= -20; dy--) {
						BlockPos p = approx.offset(dx, dy, dz);
						if (level.getBlockState(p.below()).isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP)
								&& level.getBlockState(p).getCollisionShape(level, p).isEmpty()
								&& level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()
								&& level.getFluidState(p).isEmpty()) {
							return p;
						}
					}
				}
			}
		}
		return approx;
	}

	/** Nom de l'île pour les messages. */
	static Component name(String id) {
		return Component.translatable("story.minepiece.place." + id);
	}

	/** Utilisé par /quete info. */
	static String describe(ServerLevel level) {
		StringBuilder sb = new StringBuilder();
		for (String id : new String[] {Quests.SHELLS_TOWN, Quests.LOGUETOWN}) {
			BlockPos c = center(level, id);
			sb.append(id).append(" : ").append(c == null ? "inconnue" : c.toShortString()).append("  ");
		}
		return sb.toString();
	}

	/** Sert à l'invocation d'un PNJ par commande. */
	static Mob summon(ServerLevel level, String npc, BlockPos pos, float yaw) {
		return switch (npc) {
			case StoryNpcs.RIKA -> spawn(level, StoryNpcs.RIKA_TYPE, pos, yaw);
			case StoryNpcs.MAKINO -> spawn(level, ModEntities.MAKINO, pos, yaw);
			case StoryNpcs.FORGERON -> spawn(level, StoryNpcs.FORGERON_TYPE, pos, yaw);
			default -> null;
		};
	}

	static boolean hasVillage(ServerLevel overworld) {
		return overworld.getAttached(ModAttachments.VILLAGE_SPAWN) != null;
	}
}
