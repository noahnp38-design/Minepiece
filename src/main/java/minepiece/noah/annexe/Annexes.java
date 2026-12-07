package minepiece.noah.annexe;

import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.Map;

import minepiece.noah.MinePiece;
import minepiece.noah.annexe.world.AnnexeKind;
import minepiece.noah.annexe.world.AnnexePiece;
import minepiece.noah.annexe.world.AnnexeStructure;
import minepiece.noah.data.Faction;
import minepiece.noah.economy.BerryBank;
import minepiece.noah.entity.MarineEntity;
import minepiece.noah.level.LevelSystem;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * Structures secondaires du monde (pas des lieux de l'histoire) : camp de pirates, épave échouée, avant-poste de la
 * Marine, grotte au trésor, ruines au ponéglyphe, repaire de chasseurs de primes. Chacune est gardée par des mobs et
 * cache des coffres à butin (loot_table/chests/annexe/*).
 *
 * - Génération : un seul ensemble de structures (structure_set/annexes.json) : chaque case de la grille tire une
 *   structure au hasard (poids) et essaie les autres si le lieu ne convient pas : jamais deux structures l'une sur
 *   l'autre. Voir AnnexeStructure (où) et AnnexePiece (pose chunk par chunk, gardiens, coffres).
 * - Jamais près du village de départ : aucune structure à moins de {@link #VILLAGE_DISTANCE} blocs de son centre, et
 *   aucune dans les chunks générés pendant le démarrage du serveur (avant que l'emplacement du village soit connu).
 * - Mobs : {@link AnnexMob} (pirates, capitaine, chasseurs de primes) ; l'avant-poste réutilise les Marines du mod.
 * - Objets : bourse de berries ({@link BerryPouchItem}), oeufs d'apparition des gardiens.
 * - /annexe &lt;structure&gt; : en pose une devant soi (opérateurs ; tests).
 */
public final class Annexes {
	/** Distance minimale (blocs) entre une structure et le centre du village de départ. */
	public static final int VILLAGE_DISTANCE = 320;

	public static final Map<AnnexMob.Kind, EntityType<AnnexMob>> TYPES = new EnumMap<>(AnnexMob.Kind.class);
	private static final Map<EntityType<?>, AnnexMob.Kind> KINDS = new IdentityHashMap<>();
	public static final Map<AnnexMob.Kind, Item> EGGS = new EnumMap<>(AnnexMob.Kind.class);

	public static Item BERRY_POUCH;
	/** Ponéglyphe des ruines (indestructible, face gravée vers FACING). */
	public static net.minecraft.world.level.block.Block PONEGLYPH;
	public static Item PONEGLYPH_ITEM;
	public static StructureType<AnnexeStructure> STRUCTURE;
	public static StructurePieceType PIECE;

	/** Le serveur a fini de démarrer (village de départ décidé) : les structures peuvent apparaître. */
	private static volatile boolean ready;

	/** Coffre de l'armurerie de l'avant-poste : le piller met les Marines en colère, même contre un Marine. */
	public static final ResourceKey<LootTable> ARMORY = loot("avant_poste_armurerie");

	private Annexes() {}

	public static ResourceKey<LootTable> loot(String name) {
		return ResourceKey.create(Registries.LOOT_TABLE, MinePiece.id("chests/annexe/" + name));
	}

	public static AnnexMob.Kind kindOf(EntityType<?> type) {
		AnnexMob.Kind k = KINDS.get(type);
		return k == null ? AnnexMob.Kind.PIRATE : k;
	}

	public static EntityType<AnnexMob> type(AnnexMob.Kind kind) {
		return TYPES.get(kind);
	}

	public static boolean ready() {
		return ready;
	}

	public static void init() {
		for (AnnexMob.Kind k : AnnexMob.Kind.values()) {
			float w = k.boss ? 0.7F : 0.6F;
			float h = k.boss ? 2.1F : 1.95F;
			ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, MinePiece.id(k.id));
			EntityType<AnnexMob> type = Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
					EntityType.Builder.<AnnexMob>of(AnnexMob::new, MobCategory.MONSTER)
							.sized(w, h)
							.eyeHeight(h * 0.85F)
							.clientTrackingRange(10)
							.build(key));
			TYPES.put(k, type);
			KINDS.put(type, k);
			FabricDefaultAttributeRegistry.register(type, k.attributes());
		}

		ResourceKey<net.minecraft.world.level.block.Block> pk = ResourceKey.create(Registries.BLOCK, MinePiece.id("poneglyphe"));
		PONEGLYPH = Registry.register(BuiltInRegistries.BLOCK, pk, new PoneglyphBlock(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()
				.mapColor(net.minecraft.world.level.material.MapColor.COLOR_BLUE).sound(net.minecraft.world.level.block.SoundType.DEEPSLATE_TILES)
				.strength(-1.0F, 3600000.0F).noLootTable().pushReaction(net.minecraft.world.level.material.PushReaction.IMMOVEABLE)
				.isValidSpawn((s, l, p, t) -> false).setId(pk)));
		PONEGLYPH_ITEM = item("poneglyphe", props -> new net.minecraft.world.item.BlockItem(PONEGLYPH, props), new Item.Properties().useBlockDescriptionPrefix());
		BERRY_POUCH = item("bourse_berries", BerryPouchItem::new, new Item.Properties().stacksTo(64));
		for (AnnexMob.Kind k : AnnexMob.Kind.values()) {
			EGGS.put(k, item(k.id + "_spawn_egg", net.minecraft.world.item.SpawnEggItem::new, new Item.Properties().spawnEgg(TYPES.get(k))));
		}
		CreativeModeTabEvents.modifyOutputEvent(minepiece.noah.item.ModCreativeTabs.MINEPIECE_KEY).register(entries -> {
			entries.accept(BERRY_POUCH);
			entries.accept(PONEGLYPH_ITEM);
			EGGS.values().forEach(entries::accept);
		});

		STRUCTURE = Registry.register(BuiltInRegistries.STRUCTURE_TYPE, MinePiece.id("annexe"), () -> AnnexeStructure.CODEC);
		PIECE = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, MinePiece.id("annexe"), (StructurePieceType.ContextlessType) AnnexePiece::new);

		// enregistré après SpawnVillage (ModWorldgen) : appelé après la construction du village et SafeZone.reload
		ServerLifecycleEvents.SERVER_STARTED.register(server -> ready = true);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> ready = false);

		net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof AnnexMob mob && source.getEntity() instanceof ServerPlayer killer) {
				reward(killer, mob);
			}
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (!level.isClientSide() && player instanceof ServerPlayer sp && !sp.isSpectator()) {
				BlockEntity be = level.getBlockEntity(hit.getBlockPos());
				if (be instanceof RandomizableContainerBlockEntity c && ARMORY.equals(c.getLootTable())) {
					pillage(sp, hit.getBlockPos());
				}
			}
			return InteractionResult.PASS;
		});
		AnnexeCommands.init();
	}

	private static Item item(String name, java.util.function.Function<Item.Properties, Item> factory, Item.Properties props) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, MinePiece.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(props.setId(key)));
	}

	/** Rayon de poursuite des Marines de l'avant-poste après un pillage (autour de leur poste). */
	public static final int PILLAGE_CHASE_RADIUS = 48;

	/** Pillage de l'armurerie : les Marines de l'avant-poste attaquent le voleur, même s'il est de la Marine. */
	private static void pillage(ServerPlayer player, BlockPos pos) {
		if (player.isCreative()) {
			return;
		}
		int n = 0;
		for (MarineEntity m : player.level().getEntitiesOfClass(MarineEntity.class, new net.minecraft.world.phys.AABB(pos).inflate(28.0))) {
			if (m.isAlive()) {
				// leur poste les retient dans un petit rayon, et l'attaque au corps à corps vanilla ne frappe pas une cible
				// hors de ce rayon : on l'élargit pour qu'ils poursuivent le voleur, ils restent autour de l'avant-poste
				if (m.hasHome()) {
					m.setHomeTo(m.getHomePosition(), Math.max(m.getHomeRadius(), PILLAGE_CHASE_RADIUS));
				}
				m.setTarget(player);
				n++;
			}
		}
		if (n > 0) {
			player.sendSystemMessage(Component.translatable("annexe.minepiece.pillage").withStyle(net.minecraft.ChatFormatting.RED), true);
		}
	}

	/** XP, berries et prime pour un gardien vaincu. */
	private static void reward(ServerPlayer killer, AnnexMob mob) {
		boolean marine = MarineEntity.factionOf(killer) == Faction.MARINE;
		switch (mob.kind()) {
			case CAPTAIN -> minepiece.noah.stats.StatSystem.rewardBoss(killer, 160, marine ? 0 : 15, 120,
					Component.translatable("entity.minepiece.capitaine_pirate").getString());
			default -> {
				boolean hunter = mob.kind().hunter();
				long xp = hunter ? 55 : 40;
				long money = (hunter ? 8 : 5) + killer.getRandom().nextInt(5);
				long bounty = hunter && !marine ? 2 : (marine ? 0 : 1);
				killer.setAttached(minepiece.noah.data.ModAttachments.BOUNTY, minepiece.noah.data.ModAttachments.bounty(killer) + bounty);
				BerryBank.add(killer, money);
				LevelSystem.addXp(killer, xp);
				killer.sendSystemMessage(Component.translatable("annexe.minepiece.reward", mob.getDisplayName(), xp, bounty, money), true);
			}
		}
	}

	/** Toutes les structures (ordre des commandes). */
	public static AnnexeKind[] kinds() {
		return AnnexeKind.values();
	}
}
