package minepiece.noah.quest;

import java.util.HashMap;
import java.util.Map;

import com.mojang.serialization.Codec;
import minepiece.noah.MinePiece;
import minepiece.noah.entity.NpcEntity;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;

/**
 * Les PNJ de l'histoire (donneurs de quêtes) : Makino (taverne du village de départ, construite par VillageBuilder) et
 * Rika (Shells Town, posée par StoryPlaces) ; Tetsu le forgeron (forge du village de départ, boutique : Shop) ; Zeff
 * (bar du Baratie, posé par BaratieZeff : épreuve de la Jambe Noire, ZeffTrial) ; Kenji le maître d'armes (dojo du village
 * de départ : épreuve du style Épéiste, SwordsmanTrial). Un clic droit sur eux ouvre un dialogue (QuestManager.talk).
 * Leur dernière position connue est retenue (attachement du monde) pour guider le joueur (flèche du HUD).
 */
public final class StoryNpcs {
	public static final String MAKINO = "makino";
	public static final String RIKA = "rika";
	public static final String FORGERON = "forgeron";

	public static final ResourceKey<EntityType<?>> RIKA_KEY = ResourceKey.create(Registries.ENTITY_TYPE, MinePiece.id("rika"));
	/** Rika : enfant, plus petite qu'un joueur (rendu à l'échelle 0,7). */
	public static final EntityType<RikaEntity> RIKA_TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, RIKA_KEY,
			EntityType.Builder.of(RikaEntity::new, MobCategory.CREATURE)
					.sized(0.45F, 1.3F)
					.eyeHeight(1.12F)
					.clientTrackingRange(10)
					.build(RIKA_KEY));

	public static final ResourceKey<EntityType<?>> FORGERON_KEY = ResourceKey.create(Registries.ENTITY_TYPE, MinePiece.id("forgeron"));
	/** Tetsu, le forgeron : un adulte trapu (taille d'un joueur). */
	public static final EntityType<ForgeronEntity> FORGERON_TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, FORGERON_KEY,
			EntityType.Builder.of(ForgeronEntity::new, MobCategory.CREATURE)
					.sized(0.6F, 1.95F)
					.eyeHeight(1.7F)
					.clientTrackingRange(10)
					.build(FORGERON_KEY));

	public static final String ZEFF = "zeff";
	public static final ResourceKey<EntityType<?>> ZEFF_KEY = ResourceKey.create(Registries.ENTITY_TYPE, MinePiece.id("zeff"));
	/** Zeff, chef du Baratie (maître de Sanji : épreuve de la Jambe Noire, ZeffTrial) : grand et costaud. */
	public static final EntityType<ZeffEntity> ZEFF_TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, ZEFF_KEY,
			EntityType.Builder.of(ZeffEntity::new, MobCategory.CREATURE)
					.sized(0.62F, 2.0F)
					.eyeHeight(1.76F)
					.clientTrackingRange(10)
					.build(ZEFF_KEY));

	public static final String MAITRE_ARMES = "maitre_armes";
	public static final ResourceKey<EntityType<?>> MAITRE_ARMES_KEY = ResourceKey.create(Registries.ENTITY_TYPE, MinePiece.id("maitre_armes"));
	/** Kenji, le maître d'armes du village de départ (épreuve du style Épéiste, SwordsmanTrial) : taille d'un joueur. */
	public static final EntityType<MaitreArmesEntity> MAITRE_ARMES_TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, MAITRE_ARMES_KEY,
			EntityType.Builder.of(MaitreArmesEntity::new, MobCategory.CREATURE)
					.sized(0.6F, 1.95F)
					.eyeHeight(1.7F)
					.clientTrackingRange(10)
					.build(MAITRE_ARMES_KEY));

	/** Monde : dernière position connue de chaque PNJ de l'histoire. Sauvegardé. */
	public static final AttachmentType<Map<String, BlockPos>> POSITIONS = AttachmentRegistry.<Map<String, BlockPos>>create(
			MinePiece.id("story_npc_positions"),
			builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, BlockPos.CODEC)));

	private StoryNpcs() {}

	static void init() {
		FabricDefaultAttributeRegistry.register(RIKA_TYPE, RikaEntity.createAttributes());
		FabricDefaultAttributeRegistry.register(FORGERON_TYPE, ForgeronEntity.createAttributes());
		FabricDefaultAttributeRegistry.register(ZEFF_TYPE, ZeffEntity.createAttributes());
		FabricDefaultAttributeRegistry.register(MAITRE_ARMES_TYPE, MaitreArmesEntity.createAttributes());
		ZeffTrial.init();
		SwordsmanTrial.init();
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> remember(entity, level));
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> remember(entity, level));
	}

	/** Identifiant de PNJ de l'histoire de cette entité, ou null. */
	public static String idOf(Entity entity) {
		if (entity instanceof NpcEntity.Makino) {
			return MAKINO;
		}
		if (entity instanceof RikaEntity) {
			return RIKA;
		}
		if (entity instanceof ForgeronEntity) {
			return FORGERON;
		}
		if (entity instanceof ZeffEntity) {
			return ZEFF;
		}
		if (entity instanceof MaitreArmesEntity) {
			return MAITRE_ARMES;
		}
		return null;
	}

	private static void remember(Entity entity, ServerLevel level) {
		String id = idOf(entity);
		if (id == null || entity.isRemoved() && entity.getRemovalReason() != null && entity.getRemovalReason().shouldDestroy()
				|| level.dimension() != Level.OVERWORLD) {
			return;
		}
		remember(level, id, entity.blockPosition());
	}

	static void remember(ServerLevel level, String id, BlockPos pos) {
		Map<String, BlockPos> map = level.getAttached(POSITIONS);
		if (map != null && pos.equals(map.get(id))) {
			return;
		}
		Map<String, BlockPos> copy = map == null ? new HashMap<>() : new HashMap<>(map);
		copy.put(id, pos.immutable());
		level.setAttached(POSITIONS, copy);
	}

	/** Dernière position connue du PNJ (Overworld), ou null. */
	public static BlockPos lastKnown(ServerLevel overworld, String id) {
		Map<String, BlockPos> map = overworld.getAttached(POSITIONS);
		return map == null ? null : map.get(id);
	}
}
