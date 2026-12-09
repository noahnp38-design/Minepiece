package minepiece.noah.entity;

import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import minepiece.noah.MinePiece;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.Heightmap;

/** Enregistrement des créatures du mod (type, attributs, règles et biomes d'apparition). */
public final class ModEntities {
	public static final ResourceKey<EntityType<?>> MARINE_KEY = ResourceKey.create(Registries.ENTITY_TYPE, MinePiece.id("marine"));

	/** Marine de base : 0,6 x 1,95 blocs (taille d'un joueur), catégorie CREATURE (apparition rare, pas de règle de lumière nocturne). */
	public static final EntityType<MarineEntity> MARINE = Registry.register(BuiltInRegistries.ENTITY_TYPE, MARINE_KEY,
			EntityType.Builder.of(MarineEntity::new, MobCategory.CREATURE)
					.sized(0.6F, 1.95F)
					.clientTrackingRange(8)
					.build(MARINE_KEY));

	public static final ResourceKey<EntityType<?>> MARINE_GUNNER_KEY = ResourceKey.create(Registries.ENTITY_TYPE, MinePiece.id("marine_gunner"));

	/** Marine tireur : même gabarit et même peau que le Marine de base, armé d'un pistolet à silex. */
	public static final EntityType<MarineGunnerEntity> MARINE_GUNNER = Registry.register(BuiltInRegistries.ENTITY_TYPE, MARINE_GUNNER_KEY,
			EntityType.Builder.of(MarineGunnerEntity::new, MobCategory.CREATURE)
					.sized(0.6F, 1.95F)
					.clientTrackingRange(8)
					.build(MARINE_GUNNER_KEY));

	// ------------------------------------------------------------------ officiers de la Marine (MarineOfficerEntity)
	// Gabarit d'un joueur ; la cape « Justice » dépasse un peu derrière. Oeufs ou /summon.

	/** Lieutenant : mène une patrouille sur trois, garde le bureau de l'avant-poste. */
	public static final EntityType<MarineOfficerEntity> MARINE_LIEUTENANT = officer(MarineOfficerEntity.Rank.LIEUTENANT);
	/** Commandant : les officiers du grand navire de la Marine. */
	public static final EntityType<MarineOfficerEntity> MARINE_COMMANDER = officer(MarineOfficerEntity.Rank.COMMANDER);
	/** Capitaine : le capitaine du grand navire de la Marine. */
	public static final EntityType<MarineOfficerEntity> MARINE_CAPTAIN = officer(MarineOfficerEntity.Rank.CAPTAIN);

	private static EntityType<MarineOfficerEntity> officer(MarineOfficerEntity.Rank rank) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, MinePiece.id(rank.id));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
				EntityType.Builder.<MarineOfficerEntity>of((type, level) -> new MarineOfficerEntity(type, level, rank), MobCategory.CREATURE)
						.sized(0.6F, 1.95F)
						.clientTrackingRange(10)
						.build(key));
	}

	/** Le type d'entité d'un grade. */
	public static EntityType<MarineOfficerEntity> officerType(MarineOfficerEntity.Rank rank) {
		return switch (rank) {
			case LIEUTENANT -> MARINE_LIEUTENANT;
			case COMMANDER -> MARINE_COMMANDER;
			case CAPTAIN -> MARINE_CAPTAIN;
		};
	}

	public static final ResourceKey<EntityType<?>> MORGAN_KEY = ResourceKey.create(Registries.ENTITY_TYPE, MinePiece.id("morgan"));

	/** Boss : Capitaine Morgan, proportions d'un joueur (2 blocs) ; la cape et la hache dépassent. Oeuf ou /summon minepiece:morgan. */
	public static final EntityType<MorganEntity> MORGAN = Registry.register(BuiltInRegistries.ENTITY_TYPE, MORGAN_KEY,
			EntityType.Builder.of(MorganEntity::new, MobCategory.MONSTER)
					.sized(0.8F, 2.0F)
					.eyeHeight(1.65F)
					.clientTrackingRange(10)
					.build(MORGAN_KEY));

	public static final ResourceKey<EntityType<?>> ROGER_KEY = ResourceKey.create(Registries.ENTITY_TYPE, MinePiece.id("roger"));

	/** Gol D. Roger, proportions d'un joueur (2 blocs) ; le manteau dépasse. Oeuf ou /summon minepiece:roger. */
	public static final EntityType<RogerEntity> ROGER = Registry.register(BuiltInRegistries.ENTITY_TYPE, ROGER_KEY,
			EntityType.Builder.of(RogerEntity::new, MobCategory.CREATURE)
					.sized(0.7F, 2.0F)
					.eyeHeight(1.65F)
					.clientTrackingRange(10)
					.build(ROGER_KEY));

	public static final ResourceKey<EntityType<?>> WHITEBEARD_KEY = ResourceKey.create(Registries.ENTITY_TYPE, MinePiece.id("whitebeard"));

	/** Edward Newgate « Barbe Blanche », géant : 3,5 blocs de haut (rendu à 1,75 x la taille d'un joueur). Oeuf ou /summon minepiece:whitebeard. */
	public static final EntityType<WhitebeardEntity> WHITEBEARD = Registry.register(BuiltInRegistries.ENTITY_TYPE, WHITEBEARD_KEY,
			EntityType.Builder.of(WhitebeardEntity::new, MobCategory.CREATURE)
					.sized(1.2F, 3.5F)
					.eyeHeight(2.9F)
					.clientTrackingRange(10)
					.build(WHITEBEARD_KEY));

	public static final ResourceKey<EntityType<?>> KURO_KEY = ResourceKey.create(Registries.ENTITY_TYPE, MinePiece.id("kuro"));

	/** Boss : Capitaine Kuro, proportions d'un joueur (2 blocs). Apparition par arène (KuroArenas), oeuf ou /kuro summon. */
	public static final EntityType<minepiece.noah.boss.kuro.KuroEntity> KURO = Registry.register(BuiltInRegistries.ENTITY_TYPE, KURO_KEY,
			EntityType.Builder.of(minepiece.noah.boss.kuro.KuroEntity::new, MobCategory.MONSTER)
					.sized(0.6F, 1.95F)
					.eyeHeight(1.62F)
					.clientTrackingRange(10)
					.build(KURO_KEY));

	// ------------------------------------------------------------------ PNJ d'East Blue (NpcEntity), oeufs ou /summon
	// Taille de la boîte = taille du rendu (NpcRenderer : modèle de 2 blocs x échelle du personnage).

	/** Alvida (forte corpulence, x 1,15). */
	public static final EntityType<NpcEntity.Alvida> ALVIDA = npc("alvida", NpcEntity.Alvida::new, MobCategory.MONSTER, 0.9F, 2.25F);
	/** Arlong, homme-poisson (x 1,3). */
	public static final EntityType<NpcEntity.Arlong> ARLONG = npc("arlong", NpcEntity.Arlong::new, MobCategory.MONSTER, 0.8F, 2.55F);
	/** Don Krieg en armure (x 1,3, plus large). */
	public static final EntityType<NpcEntity.Krieg> KRIEG = npc("krieg", NpcEntity.Krieg::new, MobCategory.MONSTER, 1.0F, 2.55F);
	/** Capitaine Smoker (x 1,12). */
	public static final EntityType<NpcEntity.Smoker> SMOKER = npc("smoker", NpcEntity.Smoker::new, MobCategory.CREATURE, 0.7F, 2.2F);
	/** Tashigi (x 0,95). */
	public static final EntityType<NpcEntity.Tashigi> TASHIGI = npc("tashigi", NpcEntity.Tashigi::new, MobCategory.CREATURE, 0.6F, 1.85F);
	/** Makino (x 0,95). */
	public static final EntityType<NpcEntity.Makino> MAKINO = npc("makino", NpcEntity.Makino::new, MobCategory.CREATURE, 0.6F, 1.85F);

	/** Baggy le Clown (x 1,02), Bara Bara no Mi. */
	public static final EntityType<minepiece.noah.boss.buggy.BuggyEntity> BUGGY = npc("buggy", minepiece.noah.boss.buggy.BuggyEntity::new,
			MobCategory.MONSTER, 0.6F, 1.95F);

	/** Boulet Baggy (projectile lancé par Baggy ou par un joueur). */
	public static final ResourceKey<EntityType<?>> BUGGY_BALL_KEY = ResourceKey.create(Registries.ENTITY_TYPE, MinePiece.id("buggy_ball"));
	public static final EntityType<minepiece.noah.boss.buggy.BuggyBallEntity> BUGGY_BALL = Registry.register(BuiltInRegistries.ENTITY_TYPE,
			BUGGY_BALL_KEY, EntityType.Builder.<minepiece.noah.boss.buggy.BuggyBallEntity>of(minepiece.noah.boss.buggy.BuggyBallEntity::new, MobCategory.MISC)
					.sized(0.35F, 0.35F)
					.clientTrackingRange(4)
					.updateInterval(10)
					.build(BUGGY_BALL_KEY));

	private static <T extends NpcEntity> EntityType<T> npc(String name, EntityType.EntityFactory<T> factory, MobCategory category,
			float width, float height) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, MinePiece.id(name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
				EntityType.Builder.of(factory, category)
						.sized(width, height)
						.eyeHeight(height * 0.85F)
						.clientTrackingRange(10)
						.build(key));
	}

	private ModEntities() {}

	public static void init() {
		FabricDefaultAttributeRegistry.register(MARINE, MarineEntity.createAttributes());
		FabricDefaultAttributeRegistry.register(MARINE_GUNNER, MarineGunnerEntity.createAttributes());
		for (MarineOfficerEntity.Rank rank : MarineOfficerEntity.Rank.values()) {
			FabricDefaultAttributeRegistry.register(officerType(rank), rank.attributes());
		}
		FabricDefaultAttributeRegistry.register(MORGAN, MorganEntity.createAttributes());
		FabricDefaultAttributeRegistry.register(ROGER, RogerEntity.createAttributes());
		FabricDefaultAttributeRegistry.register(WHITEBEARD, WhitebeardEntity.createAttributes());
		FabricDefaultAttributeRegistry.register(KURO, minepiece.noah.boss.kuro.KuroEntity.createAttributes());
		FabricDefaultAttributeRegistry.register(ALVIDA, NpcEntity.Alvida.createAttributes());
		FabricDefaultAttributeRegistry.register(ARLONG, NpcEntity.Arlong.createAttributes());
		FabricDefaultAttributeRegistry.register(KRIEG, NpcEntity.Krieg.createAttributes());
		FabricDefaultAttributeRegistry.register(SMOKER, NpcEntity.Smoker.createAttributes());
		FabricDefaultAttributeRegistry.register(TASHIGI, NpcEntity.Tashigi.createAttributes());
		FabricDefaultAttributeRegistry.register(MAKINO, NpcEntity.Makino.createAttributes());
		FabricDefaultAttributeRegistry.register(BUGGY, minepiece.noah.boss.buggy.BuggyEntity.createAttributes());
		SpawnPlacements.register(MARINE_GUNNER, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
				MarineEntity::checkSpawnRules);

		SpawnPlacements.register(MARINE, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
				MarineEntity::checkSpawnRules);

		// Apparition naturelle : plaines, prairies, forêts, plages et rivages (là où une patrouille de la Marine est crédible).
		// Poids faible (une vache = 8) : des patrouilles rares, qui ne surchargent pas le monde.
		BiomeModifications.addSpawn(
				BiomeSelectors.includeByKey(Biomes.PLAINS, Biomes.SUNFLOWER_PLAINS, Biomes.MEADOW, Biomes.FOREST,
						Biomes.BIRCH_FOREST, Biomes.BEACH, Biomes.STONY_SHORE, Biomes.RIVER),
				MobCategory.CREATURE, MARINE, 3, 1, 1);
		// Un seul Marine au sabre apparaît : il fait venir sa patrouille mixte (sabres + tireurs, 5 au total, voir
		// MarineEntity.finalizeSpawn). Les tireurs n'ont donc pas d'apparition à part.
	}
}
