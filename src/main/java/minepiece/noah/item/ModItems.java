package minepiece.noah.item;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;

import minepiece.noah.MinePiece;
import minepiece.noah.data.DevilFruit;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;

public final class ModItems {
	/**
	 * Tous les objets du mod, dans l'ordre d'enregistrement. Rempli automatiquement par register() : un nouvel objet
	 * apparaît tout seul dans l'onglet créatif MinePiece (voir ModCreativeTabs), sans rien ajouter d'autre.
	 * Doit rester déclaré avant le premier objet.
	 */
	private static final List<Item> ALL = new ArrayList<>();

	public static final Item HIE_HIE_NO_MI = register("hie_hie_no_mi",
			props -> new DevilFruitItem(props, DevilFruit.HIE_HIE_NO_MI),
			tiered("hie_hie_no_mi", DevilFruit.HIE_HIE_NO_MI));

	public static final Item MERA_MERA_NO_MI = register("mera_mera_no_mi",
			props -> new DevilFruitItem(props, DevilFruit.MERA_MERA_NO_MI),
			tiered("mera_mera_no_mi", DevilFruit.MERA_MERA_NO_MI));

	/** Suke Suke no Mi : fruit commun (Paramécia). Touches W / X / C / V (AZERTY). */
	public static final Item SUKE_SUKE_NO_MI = register("suke_suke_no_mi",
			props -> new DevilFruitItem(props, DevilFruit.SUKE_SUKE_NO_MI),
			tiered("suke_suke_no_mi", DevilFruit.SUKE_SUKE_NO_MI));

	/** Bomu Bomu no Mi : fruit Paramécia de l'Explosion. Touches W / X / C / V. */
	public static final Item BOMU_BOMU_NO_MI = register("bomu_bomu_no_mi",
			props -> new DevilFruitItem(props, DevilFruit.BOMU_BOMU_NO_MI),
			tiered("bomu_bomu_no_mi", DevilFruit.BOMU_BOMU_NO_MI));

	/** Supa Supa no Mi : fruit Paramécia Tailladant (Mr. 1). Touches W / X / C / V (AZERTY). */
	public static final Item SUPA_SUPA_NO_MI = register("supa_supa_no_mi",
			props -> new DevilFruitItem(props, DevilFruit.SUPA_SUPA_NO_MI),
			tiered("supa_supa_no_mi", DevilFruit.SUPA_SUPA_NO_MI));

	/** Ushi Ushi no Mi, modèle Girafe : fruit Zoan de Kaku. Touches W / X / C / V (AZERTY) pour les 4 techniques, B / N pour les formes. */
	public static final Item USHI_USHI_NO_MI = register("ushi_ushi_no_mi",
			props -> new DevilFruitItem(props, DevilFruit.USHI_USHI_NO_MI),
			tiered("ushi_ushi_no_mi", DevilFruit.USHI_USHI_NO_MI));

	/** Zushi Zushi no Mi : fruit Paramécia de la Gravité (Fujitora), légendaire. Touches W / X / C / V (AZERTY). */
	public static final Item ZUSHI_ZUSHI_NO_MI = register("zushi_zushi_no_mi",
			props -> new DevilFruitItem(props, DevilFruit.ZUSHI_ZUSHI_NO_MI),
			tiered("zushi_zushi_no_mi", DevilFruit.ZUSHI_ZUSHI_NO_MI));

	/** Goro Goro no Mi : fruit Logia de la Foudre (Ener), légendaire. */
	public static final Item GORO_GORO_NO_MI = register("goro_goro_no_mi",
			props -> new DevilFruitItem(props, DevilFruit.GORO_GORO_NO_MI),
			tiered("goro_goro_no_mi", DevilFruit.GORO_GORO_NO_MI));

	/** Ishi Ishi no Mi : fruit Paramécia de la Pierre (Pica), légendaire. */
	public static final Item ISHI_ISHI_NO_MI = register("ishi_ishi_no_mi",
			props -> new DevilFruitItem(props, DevilFruit.ISHI_ISHI_NO_MI),
			tiered("ishi_ishi_no_mi", DevilFruit.ISHI_ISHI_NO_MI));

	/** Bara Bara no Mi : fruit Paramécia du Démembrement (Baggy), rare. Quatre techniques (W X C V). Texture plate 64x64 (textures/item/bara_bara_no_mi.png). */
	public static final Item BARA_BARA_NO_MI = register("bara_bara_no_mi",
			props -> new DevilFruitItem(props, DevilFruit.BARA_BARA_NO_MI),
			tiered("bara_bara_no_mi", DevilFruit.BARA_BARA_NO_MI));

	/** Gura Gura no Mi : fruit Paramécia du Tremblement (Barbe Blanche), légendaire. Deux pages de techniques. Objet provisoire. */
	public static final Item GURA_GURA_NO_MI = register("gura_gura_no_mi",
			props -> new DevilFruitItem(props, DevilFruit.GURA_GURA_NO_MI),
			tiered("gura_gura_no_mi", DevilFruit.GURA_GURA_NO_MI));

	/** Tori Tori no Mi, modèle Phénix : fruit Zoan mythique de Marco, légendaire (modèle 3D : tools/phoenix). */
	public static final Item TORI_TORI_NO_MI_PHOENIX = register("tori_tori_no_mi_phoenix",
			props -> new DevilFruitItem(props, DevilFruit.TORI_TORI_NO_MI_PHOENIX),
			tiered("tori_tori_no_mi_phoenix", DevilFruit.TORI_TORI_NO_MI_PHOENIX));

	/** Moku Moku no Mi : fruit Logia de la Fumée (Smoker), légendaire. Texture : textures/item/moku_moku_no_mi.png. */
	public static final Item MOKU_MOKU_NO_MI = register("moku_moku_no_mi",
			props -> new DevilFruitItem(props, DevilFruit.MOKU_MOKU_NO_MI),
			tiered("moku_moku_no_mi", DevilFruit.MOKU_MOKU_NO_MI));

	/** Yami Yami no Mi : fruit Logia des Ténèbres (Barbe Noire), légendaire. Texture : tools/MakeYamiTextures.java. */
	public static final Item YAMI_YAMI_NO_MI = register("yami_yami_no_mi",
			props -> new DevilFruitItem(props, DevilFruit.YAMI_YAMI_NO_MI),
			tiered("yami_yami_no_mi", DevilFruit.YAMI_YAMI_NO_MI));
	/** Mochi Mochi no Mi : fruit de Katakuri (Paramécia spécial, protection Logia), légendaire. Texture : tools/MakeMochiTextures.java. */
	public static final Item MOCHI_MOCHI_NO_MI = register("mochi_mochi_no_mi",
			props -> new DevilFruitItem(props, DevilFruit.MOCHI_MOCHI_NO_MI),
			tiered("mochi_mochi_no_mi", DevilFruit.MOCHI_MOCHI_NO_MI));
	/** Soru Soru no Mi : fruit de Big Mom (Paramécia), légendaire. Texture plate (item/generated), fournie par l'utilisateur. */
	public static final Item SORU_SORU_NO_MI = register("soru_soru_no_mi",
			props -> new DevilFruitItem(props, DevilFruit.SORU_SORU_NO_MI),
			tiered("soru_soru_no_mi", DevilFruit.SORU_SORU_NO_MI));
	/** Doku Doku no Mi : fruit du Poison de Magellan (Paramécia), légendaire. Texture plate : tools/doku/MakeDokuArt.java. */
	public static final Item DOKU_DOKU_NO_MI = register("doku_doku_no_mi",
			props -> new DevilFruitItem(props, DevilFruit.DOKU_DOKU_NO_MI),
			tiered("doku_doku_no_mi", DevilFruit.DOKU_DOKU_NO_MI));
	public static final Item BUKI_BUKI_NO_MI = register("buki_buki_no_mi",
			props -> new DevilFruitItem(props, DevilFruit.BUKI_BUKI_NO_MI),
			tiered("buki_buki_no_mi", DevilFruit.BUKI_BUKI_NO_MI));
	/** Gomu Gomu no Mi : fruit du Caoutchouc de Luffy (Paramécia), légendaire. Texture : tools/gomu/MakeGomuArt.java. */
	public static final Item GOMU_GOMU_NO_MI = register("gomu_gomu_no_mi",
			props -> new DevilFruitItem(props, DevilFruit.GOMU_GOMU_NO_MI),
			tiered("gomu_gomu_no_mi", DevilFruit.GOMU_GOMU_NO_MI));
	/** Magu Magu no Mi : fruit du Magma d'Akainu (Logia), mythique. Textures : tools/magu/MakeMaguIcons.java. */
	public static final Item MAGU_MAGU_NO_MI = register("magu_magu_no_mi",
			props -> new DevilFruitItem(props, DevilFruit.MAGU_MAGU_NO_MI),
			tiered("magu_magu_no_mi", DevilFruit.MAGU_MAGU_NO_MI));
	/** Neko Neko no Mi, modèle Léopard : Zoan de Rob Lucci, épique. Texture : tools/blender/make_leopard.py (icones). */
	public static final Item NEKO_NEKO_NO_MI = register("neko_neko_no_mi",
			props -> new DevilFruitItem(props, DevilFruit.NEKO_NEKO_NO_MI),
			tiered("neko_neko_no_mi", DevilFruit.NEKO_NEKO_NO_MI));
	/** Ope Ope no Mi : fruit de l'Opération de Trafalgar Law (Paramécia), mythique. Texture : tools/ope/MakeOpeArt.java. */
	public static final Item OPE_OPE_NO_MI = register("ope_ope_no_mi",
			props -> new DevilFruitItem(props, DevilFruit.OPE_OPE_NO_MI),
			tiered("ope_ope_no_mi", DevilFruit.OPE_OPE_NO_MI));

	/** Coffre à Fruits (objet à tenir en main) et sa clé : voir minepiece.noah.chest. */
	public static final Item FRUIT_CHEST = register("fruit_chest",
			minepiece.noah.chest.FruitChestItem::new,
			new Item.Properties().stacksTo(16).rarity(Rarity.RARE));

	public static final Item FRUIT_KEY = register("fruit_key", Item::new,
			new Item.Properties().stacksTo(16).rarity(Rarity.UNCOMMON));

	/** Parchemin du Galaxy Style (style de combat de Garp) : clic droit pour l'apprendre. Voir ability/galaxy. */
	public static final Item GALAXY_STYLE_SCROLL = register("galaxy_style_scroll", minepiece.noah.ability.galaxy.GalaxyScrollItem::new,
			new Item.Properties().stacksTo(1).rarity(Rarity.EPIC).component(DataComponents.LORE, new ItemLore(List.of(
					Component.translatable("item.minepiece.galaxy_style_scroll.desc").withStyle(st -> st.withColor(0xAAAAAA))))));

	/** Parchemin de la Jambe Noire (style de Sanji) : clic droit pour l'apprendre tout de suite. Voir ability/blackleg. */
	public static final Item BLACK_LEG_STYLE_SCROLL = register("black_leg_style_scroll", minepiece.noah.ability.blackleg.BlackLegScrollItem::new,
			new Item.Properties().stacksTo(1).rarity(Rarity.EPIC).component(DataComponents.LORE, new ItemLore(List.of(
					Component.translatable("item.minepiece.black_leg_style_scroll.desc").withStyle(st -> st.withColor(0xAAAAAA))))));

	/** Blocs gelés de l'Ice Age (disponibles en créatif pour la décoration). */
	public static final Item FROZEN_GRASS_BLOCK = blockItem("frozen_grass_block", minepiece.noah.block.ModBlocks.FROZEN_GRASS_BLOCK);
	public static final Item FROZEN_DIRT = blockItem("frozen_dirt", minepiece.noah.block.ModBlocks.FROZEN_DIRT);
	public static final Item FROZEN_SAND = blockItem("frozen_sand", minepiece.noah.block.ModBlocks.FROZEN_SAND);
	public static final Item FROZEN_STONE = blockItem("frozen_stone", minepiece.noah.block.ModBlocks.FROZEN_STONE);
	public static final Item ICE_CRYSTAL = blockItem("ice_crystal", minepiece.noah.block.ModBlocks.ICE_CRYSTAL);

	/** Log Pose : boussole de Grand Line (aiguille mobile, voir LogPoseItem). */
	public static final Item LOG_POSE = register("log_pose", LogPoseItem::new,
			new Item.Properties().stacksTo(1).rarity(Rarity.RARE));

	/** Oeuf d'apparition du Marine de base. */
	public static final Item MARINE_SPAWN_EGG = register("marine_spawn_egg",
			net.minecraft.world.item.SpawnEggItem::new,
			new Item.Properties().spawnEgg(minepiece.noah.entity.ModEntities.MARINE));

	/** Oeuf d'apparition du Marine tireur. */
	public static final Item MARINE_GUNNER_SPAWN_EGG = register("marine_gunner_spawn_egg",
			net.minecraft.world.item.SpawnEggItem::new,
			new Item.Properties().spawnEgg(minepiece.noah.entity.ModEntities.MARINE_GUNNER));

	/** Oeufs d'apparition des officiers de la Marine (lieutenant, commandant, capitaine) : buste du grade. */
	public static final Item LIEUTENANT_MARINE_SPAWN_EGG = register("lieutenant_marine_spawn_egg",
			net.minecraft.world.item.SpawnEggItem::new,
			new Item.Properties().spawnEgg(minepiece.noah.entity.ModEntities.MARINE_LIEUTENANT));
	public static final Item COMMANDANT_MARINE_SPAWN_EGG = register("commandant_marine_spawn_egg",
			net.minecraft.world.item.SpawnEggItem::new,
			new Item.Properties().spawnEgg(minepiece.noah.entity.ModEntities.MARINE_COMMANDER));
	public static final Item CAPITAINE_MARINE_SPAWN_EGG = register("capitaine_marine_spawn_egg",
			net.minecraft.world.item.SpawnEggItem::new,
			new Item.Properties().spawnEgg(minepiece.noah.entity.ModEntities.MARINE_CAPTAIN));

	/** Oeuf d'apparition du boss Capitaine Morgan. */
	public static final Item MORGAN_SPAWN_EGG = register("morgan_spawn_egg",
			net.minecraft.world.item.SpawnEggItem::new,
			new Item.Properties().spawnEgg(minepiece.noah.entity.ModEntities.MORGAN));

	/** Oeuf d'apparition de Gol D. Roger. */
	public static final Item ROGER_SPAWN_EGG = register("roger_spawn_egg",
			net.minecraft.world.item.SpawnEggItem::new,
			new Item.Properties().spawnEgg(minepiece.noah.entity.ModEntities.ROGER));

	/** Oeuf d'apparition d'Edward Newgate « Barbe Blanche ». */
	public static final Item WHITEBEARD_SPAWN_EGG = register("whitebeard_spawn_egg",
			net.minecraft.world.item.SpawnEggItem::new,
			new Item.Properties().spawnEgg(minepiece.noah.entity.ModEntities.WHITEBEARD));

	/** Oeuf d'apparition du boss Capitaine Kuro. */
	public static final Item KURO_SPAWN_EGG = register("kuro_spawn_egg",
			net.minecraft.world.item.SpawnEggItem::new,
			new Item.Properties().spawnEgg(minepiece.noah.entity.ModEntities.KURO));

	/** Oeufs d'apparition des PNJ d'East Blue (NpcEntity). */
	public static final Item ALVIDA_SPAWN_EGG = register("alvida_spawn_egg",
			net.minecraft.world.item.SpawnEggItem::new,
			new Item.Properties().spawnEgg(minepiece.noah.entity.ModEntities.ALVIDA));
	public static final Item ARLONG_SPAWN_EGG = register("arlong_spawn_egg",
			net.minecraft.world.item.SpawnEggItem::new,
			new Item.Properties().spawnEgg(minepiece.noah.entity.ModEntities.ARLONG));
	public static final Item KRIEG_SPAWN_EGG = register("krieg_spawn_egg",
			net.minecraft.world.item.SpawnEggItem::new,
			new Item.Properties().spawnEgg(minepiece.noah.entity.ModEntities.KRIEG));
	public static final Item SMOKER_SPAWN_EGG = register("smoker_spawn_egg",
			net.minecraft.world.item.SpawnEggItem::new,
			new Item.Properties().spawnEgg(minepiece.noah.entity.ModEntities.SMOKER));
	public static final Item TASHIGI_SPAWN_EGG = register("tashigi_spawn_egg",
			net.minecraft.world.item.SpawnEggItem::new,
			new Item.Properties().spawnEgg(minepiece.noah.entity.ModEntities.TASHIGI));
	public static final Item MAKINO_SPAWN_EGG = register("makino_spawn_egg",
			net.minecraft.world.item.SpawnEggItem::new,
			new Item.Properties().spawnEgg(minepiece.noah.entity.ModEntities.MAKINO));
	public static final Item BUGGY_SPAWN_EGG = register("buggy_spawn_egg",
			net.minecraft.world.item.SpawnEggItem::new,
			new Item.Properties().spawnEgg(minepiece.noah.entity.ModEntities.BUGGY));

	/** Boulet Baggy : se lance et explose à l'impact sans casser de blocs (lâché par Baggy le Clown). */
	public static final Item BOULET_BAGGY = register("boulet_baggy", minepiece.noah.boss.buggy.BuggyBallItem::new,
			new Item.Properties().stacksTo(16));

	/** Pistolet à silex de la Marine (modèle Blockbench : acier, noyer, bleu et or). Arme des Marines tireurs. */
	public static final Item PISTOLET_SILEX_MARINE = register("pistolet_silex_marine", Item::new,
			new Item.Properties().stacksTo(1));

	/** Pistolet à silex pirate (même modèle, finition rouge). */
	public static final Item PISTOLET_SILEX_PIRATE = register("pistolet_silex_pirate", Item::new,
			new Item.Properties().stacksTo(1));

	/** Sabre de la Marine : sabre d'abordage (dégâts et vitesse de l'épée en fer). Équipe les Marines. */
	public static final Item MARINE_SABER = register("marine_saber", Item::new,
			new Item.Properties().sword(ToolMaterial.IRON, 3.0F, -2.4F));

	/*
	 * Épées des officiers de la Marine (tenues par MarineOfficerEntity, 5 % de chances de tomber) : modèles Blockbench
	 * de tools/MakeMarineOfficerSwords.java, comme le sabre de la Marine. Réparables au lingot de fer.
	 */
	private static final ToolMaterial SABRE_LIEUTENANT_MATERIAL = new ToolMaterial(
			BlockTags.INCORRECT_FOR_IRON_TOOL, 700, 6.0F, 0.0F, 14, ItemTags.IRON_TOOL_MATERIALS);
	private static final ToolMaterial RAPIERE_COMMANDANT_MATERIAL = new ToolMaterial(
			BlockTags.INCORRECT_FOR_IRON_TOOL, 1000, 6.0F, 0.0F, 14, ItemTags.IRON_TOOL_MATERIALS);
	private static final ToolMaterial SABRE_CAPITAINE_MATERIAL = new ToolMaterial(
			BlockTags.INCORRECT_FOR_IRON_TOOL, 1500, 6.0F, 0.0F, 15, ItemTags.IRON_TOOL_MATERIALS);

	/** Sabre de lieutenant : sabre d'officier à garde dorée, 7 de dégâts (1 + 6), vitesse 1,6 (4 - 2,4). */
	public static final Item SABRE_LIEUTENANT = register("sabre_lieutenant", Item::new,
			new Item.Properties()
					.sword(SABRE_LIEUTENANT_MATERIAL, 6.0F, -2.4F)
					.rarity(Rarity.UNCOMMON)
					.component(DataComponents.LORE, new ItemLore(List.of(
							Component.literal("§7Sabre d'officier de la Marine"),
							Component.literal("§8Grade : lieutenant")))));

	/** Rapière de commandant : lame longue et fine, coquille dorée, 7 de dégâts (1 + 6), vitesse 2 (4 - 2) : coups rapides. */
	public static final Item RAPIERE_COMMANDANT = register("rapiere_commandant", Item::new,
			new Item.Properties()
					.sword(RAPIERE_COMMANDANT_MATERIAL, 6.0F, -2.0F)
					.rarity(Rarity.UNCOMMON)
					.component(DataComponents.LORE, new ItemLore(List.of(
							Component.literal("§7Rapière d'officier de la Marine"),
							Component.literal("§8Grade : commandant")))));

	/** Sabre de capitaine : grand sabre à lame large et garde à panier dorée, 9 de dégâts (1 + 8), vitesse 1,4 (4 - 2,6). */
	public static final Item SABRE_CAPITAINE = register("sabre_capitaine", Item::new,
			new Item.Properties()
					.sword(SABRE_CAPITAINE_MATERIAL, 8.0F, -2.6F)
					.rarity(Rarity.RARE)
					.component(DataComponents.LORE, new ItemLore(List.of(
							Component.literal("§7Grand sabre d'officier de la Marine"),
							Component.literal("§8Grade : capitaine")))));

	/** Matériau de la Wado Ichimonji : 2500 de durabilité, enchantable comme le diamant (15). */
	private static final ToolMaterial WADO_MATERIAL = new ToolMaterial(
			BlockTags.INCORRECT_FOR_DIAMOND_TOOL, 2500, 8.0F, 0.0F, 15, ItemTags.DIAMOND_TOOL_MATERIALS);

	/**
	 * Wado Ichimonji, katana légendaire de Zoro (rareté épique) : 12 de dégâts (1 de base + 11), vitesse d'attaque 1,8
	 * (4 - 2,2). Modèle Blockbench : tools/wado_ichimonji (tools/MakeSwordModels.java). Pas d'attaque spéciale.
	 */
	public static final Item WADO_ICHIMONJI = register("wado_ichimonji", Item::new,
			new Item.Properties()
					.sword(WADO_MATERIAL, 11.0F, -2.2F)
					.rarity(Rarity.EPIC)
					.component(DataComponents.LORE, new ItemLore(List.of(
							Component.literal("§7Katana légendaire de Roronoa Zoro"),
							Component.literal("§7Lame blanche, garde dorée")))));

	/** Matériau de Shisui : 2500 de durabilité, enchantable comme le diamant (15). */
	private static final ToolMaterial SHISUI_MATERIAL = new ToolMaterial(
			BlockTags.INCORRECT_FOR_DIAMOND_TOOL, 2500, 8.0F, 0.0F, 15, ItemTags.DIAMOND_TOOL_MATERIALS);

	/**
	 * Shisui, le katana noir de Roronoa Zoro : 10 de dégâts (1 de base + 9) et vitesse d'attaque 1,6 (4 - 2,4).
	 * Épée normale (pas encore de capacité spéciale). Enchantable comme une épée : elle est dans le tag minecraft:swords
	 * (data/minecraft/tags/item/swords.json). Modèle Blockbench : tools/shisui (tools/MakeSwordModels.java).
	 */
	public static final Item SHISUI = register("shisui", Item::new,
			new Item.Properties()
					.sword(SHISUI_MATERIAL, 9.0F, -2.4F)
					.rarity(Rarity.EPIC)
					.component(DataComponents.LORE, new ItemLore(List.of(
							Component.literal("§7Katana noir de Roronoa Zoro"),
							Component.literal("§8L'un des 21 Ô Wazamono")))));

	/** Matériau du Sandai Kitetsu : 2500 de durabilité, enchantable comme le diamant (15). */
	private static final ToolMaterial KITETSU_MATERIAL = new ToolMaterial(
			BlockTags.INCORRECT_FOR_DIAMOND_TOOL, 2500, 8.0F, 0.0F, 15, ItemTags.DIAMOND_TOOL_MATERIALS);

	/**
	 * Sandai Kitetsu, le katana maudit de Roronoa Zoro (rareté épique) : 11 de dégâts (1 de base + 10), vitesse
	 * d'attaque 1,8 (4 - 2,2). Modèle Blockbench : tools/sandai_kitetsu (tools/MakeSwordModels.java),
	 * même prise en main que la Wado Ichimonji ; recouvrement du Haki de l'Armement et des Rois comme les autres sabres.
	 */
	public static final Item SANDAI_KITETSU = register("sandai_kitetsu", Item::new,
			new Item.Properties()
					.sword(KITETSU_MATERIAL, 10.0F, -2.2F)
					.rarity(Rarity.EPIC)
					.component(DataComponents.LORE, new ItemLore(List.of(
							Component.literal("§7Katana maudit de Roronoa Zoro"),
							Component.literal("§8L'un des 50 Ryô Wazamono")))));

	/** Matériau d'ACE et du bisento : 3000 de durabilité, enchantables comme le diamant (15). */
	private static final ToolMaterial LEGEND_MATERIAL = new ToolMaterial(
			BlockTags.INCORRECT_FOR_DIAMOND_TOOL, 3000, 8.0F, 0.0F, 15, ItemTags.DIAMOND_TOOL_MATERIALS);

	/**
	 * ACE, le sabre de Gol D. Roger (rareté épique) : 13 de dégâts (1 + 12), vitesse d'attaque 1,8 (4 - 2,2).
	 * Modèle 3D : models/item/ace.json, généré depuis le même Blockbench que celui tenu par Roger (tools/MakeWeaponItem.java).
	 */
	public static final Item ACE = register("ace", Item::new,
			new Item.Properties()
					.sword(LEGEND_MATERIAL, 12.0F, -2.2F)
					.rarity(Rarity.EPIC)
					.component(DataComponents.LORE, new ItemLore(List.of(
							Component.literal("§7Sabre de Gol D. Roger"),
							Component.literal("§8Le Roi des Pirates")))));

	/**
	 * Bisento de Barbe Blanche (rareté épique) : 16 de dégâts (1 + 15), lent : vitesse d'attaque 0,9 (4 - 3,1).
	 * Modèle 3D : models/item/bisento.json (tools/MakeWeaponItem.java).
	 */
	public static final Item BISENTO = register("bisento", Item::new,
			new Item.Properties()
					.sword(LEGEND_MATERIAL, 15.0F, -3.1F)
					.rarity(Rarity.EPIC)
					.component(DataComponents.LORE, new ItemLore(List.of(
							Component.literal("§7Bisento d'Edward Newgate"),
							Component.literal("§8L'homme le plus fort du monde")))));

	/**
	 * Yoru, l'épée noire de Dracule Mihawk (rareté épique) : 14 de dégâts (1 + 13), vitesse d'attaque 1,6 (4 - 2,4).
	 * Modèle Blockbench : tools/yoru/Yoru_ShookPiece.bbmodel (tools/MakeSwordModels.java), converti par tools/MakeWeaponItem.java.
	 */
	public static final Item YORU = register("yoru", Item::new,
			new Item.Properties()
					.sword(LEGEND_MATERIAL, 13.0F, -2.4F)
					.rarity(Rarity.EPIC)
					.component(DataComponents.LORE, new ItemLore(List.of(
							Component.literal("§7Épée noire de Dracule Mihawk"),
							Component.literal("§8L'une des 12 Saijô Ô Wazamono")))));

	/** Matériau de Yubashiri : 2500 de durabilité, enchantable comme le diamant (15). */
	private static final ToolMaterial YUBASHIRI_MATERIAL = new ToolMaterial(
			BlockTags.INCORRECT_FOR_DIAMOND_TOOL, 2500, 8.0F, 0.0F, 15, ItemTags.DIAMOND_TOOL_MATERIALS);

	/**
	 * Yubashiri, le katana léger de Roronoa Zoro (rareté épique) : 10 de dégâts (1 + 9), rapide : vitesse d'attaque 2,0
	 * (4 - 2,0). Modèle Blockbench : tools/yubashiri/Yubashiri_ShookPiece.bbmodel (tools/MakeSwordModels.java), même prise en main
	 * que le Kitetsu.
	 */
	public static final Item YUBASHIRI = register("yubashiri", Item::new,
			new Item.Properties()
					.sword(YUBASHIRI_MATERIAL, 9.0F, -2.0F)
					.rarity(Rarity.EPIC)
					.component(DataComponents.LORE, new ItemLore(List.of(
							Component.literal("§7Katana de Roronoa Zoro"),
							Component.literal("§8L'un des 50 Ryô Wazamono")))));

	/** Forge à sabre (bloc) : assemble un sabre à partir d'un manche, d'une garde et d'une lame (minepiece.noah.forge). */
	public static final Item FORGE_DE_SABRE = blockItem("forge_de_sabre", minepiece.noah.block.ModBlocks.FORGE_DE_SABRE);

	/** Matériau du sabre forgé : enchantable comme le diamant (15) ; sa durabilité vient de la garde et du manche. */
	private static final ToolMaterial FORGE_MATERIAL = new ToolMaterial(
			BlockTags.INCORRECT_FOR_DIAMOND_TOOL, 2500, 8.0F, 0.0F, 15, ItemTags.DIAMOND_TOOL_MATERIALS);

	/**
	 * Sabre forgé : ses pièces (composants minepiece:forge_manche / _garde / _lame), son nom et ses stats sont fixés par la
	 * forge (SwordForge.forge). Sans pièces (onglet créatif) : celles du Sandai Kitetsu, avec ses stats.
	 */
	public static final Item SABRE_FORGE = register("sabre_forge", Item::new,
			new Item.Properties()
					.sword(FORGE_MATERIAL, 9.0F, -2.2F)
					.rarity(Rarity.EPIC)
					.component(minepiece.noah.forge.SwordForge.MANCHE, "kitetsu")
					.component(minepiece.noah.forge.SwordForge.GARDE, "kitetsu")
					.component(minepiece.noah.forge.SwordForge.LAME, "kitetsu"));

	/** Pièces de forge : FORGE_PARTS[pièce][sabre] (manche_wado, garde_yoru, lame_shisui...), modèles de tools/MakeForgeParts.java. */
	public static final Item[][] FORGE_PARTS = forgeParts();

	private static Item[][] forgeParts() {
		minepiece.noah.forge.ForgePartItem.Part[] parts = minepiece.noah.forge.ForgePartItem.Part.values();
		minepiece.noah.forge.ForgeSword[] swords = minepiece.noah.forge.ForgeSword.values();
		Item[][] out = new Item[parts.length][swords.length];
		for (minepiece.noah.forge.ForgePartItem.Part part : parts) {
			for (minepiece.noah.forge.ForgeSword sword : swords) {
				out[part.ordinal()][sword.ordinal()] = register(part.name().toLowerCase(java.util.Locale.ROOT) + "_" + sword.key,
						props -> new minepiece.noah.forge.ForgePartItem(props, sword, part),
						new Item.Properties().stacksTo(16).rarity(Rarity.RARE)
								.component(DataComponents.LORE, minepiece.noah.forge.SwordForge.partLore(sword, part)));
			}
		}
		return out;
	}

	/** Matériau d'Enma : 2800 de durabilité, enchantable comme le diamant (15). */
	private static final ToolMaterial ENMA_MATERIAL = new ToolMaterial(
			BlockTags.INCORRECT_FOR_DIAMOND_TOOL, 2800, 8.0F, 0.0F, 15, ItemTags.DIAMOND_TOOL_MATERIALS);

	/**
	 * Enma, le sabre de Kozuki Oden hérité par Roronoa Zoro (rareté épique) : 12 de dégâts (1 de base + 11), vitesse
	 * d'attaque 1,6 (4 - 2,4). Modèle Blockbench : tools/enma (tools/MakeSwordModels.java), même prise en main que les
	 * autres sabres de Zoro ; recouvrement du Haki de l'Armement et des Rois comme eux.
	 */
	public static final Item ENMA = register("enma", Item::new,
			new Item.Properties()
					.sword(ENMA_MATERIAL, 11.0F, -2.4F)
					.rarity(Rarity.EPIC)
					.component(DataComponents.LORE, new ItemLore(List.of(
							Component.literal("§7Sabre de Kozuki Oden, porté par Roronoa Zoro"),
							Component.literal("§8L'un des 21 Ô Wazamono")))));

	/** Matériau d'Ame no Habakiri : 2800 de durabilité, enchantable comme le diamant (15). */
	private static final ToolMaterial AME_NO_HABAKIRI_MATERIAL = new ToolMaterial(
			BlockTags.INCORRECT_FOR_DIAMOND_TOOL, 2800, 8.0F, 0.0F, 15, ItemTags.DIAMOND_TOOL_MATERIALS);

	/**
	 * Ame no Habakiri, l'autre sabre de Kozuki Oden (rareté épique) : 12 de dégâts (1 de base + 11), vitesse d'attaque 1,7
	 * (4 - 2,3). Modèle Blockbench : tools/ame_no_habakiri (tools/MakeSwordModels.java), même prise en main que les
	 * sabres de Zoro ; recouvrement du Haki de l'Armement et des Rois comme eux.
	 */
	public static final Item AME_NO_HABAKIRI = register("ame_no_habakiri", Item::new,
			new Item.Properties()
					.sword(AME_NO_HABAKIRI_MATERIAL, 11.0F, -2.3F)
					.rarity(Rarity.EPIC)
					.component(DataComponents.LORE, new ItemLore(List.of(
							Component.literal("§7Sabre de Kozuki Oden"),
							Component.literal("§8L'un des 21 Ô Wazamono")))));

	/** Matériau de la Yakuza Kasen : 2500 de durabilité, enchantable comme le diamant (15). */
	private static final ToolMaterial YAKUZA_KASEN_MATERIAL = new ToolMaterial(
			BlockTags.INCORRECT_FOR_DIAMOND_TOOL, 2500, 8.0F, 0.0F, 15, ItemTags.DIAMOND_TOOL_MATERIALS);

	/**
	 * Yakuza Kasen, la canne-épée de l'amiral Fujitora (rareté épique) : 11 de dégâts (1 de base + 10), vitesse d'attaque
	 * 1,8 (4 - 2,2). Lame droite, pas de tsuba, poignée de canne en bois. Modèle Blockbench : tools/yakuza_kasen
	 * (tools/MakeSwordModels.java) ; recouvrement du Haki de l'Armement et des Rois comme les autres sabres.
	 */
	public static final Item YAKUZA_KASEN = register("yakuza_kasen", Item::new,
			new Item.Properties()
					.sword(YAKUZA_KASEN_MATERIAL, 10.0F, -2.2F)
					.rarity(Rarity.EPIC)
					.component(DataComponents.LORE, new ItemLore(List.of(
							Component.literal("§7Canne-épée de l'amiral Fujitora"),
							Component.literal("§8Une lame cachée dans une canne")))));

	/** Matériau de Shigure : 2500 de durabilité, enchantable comme le diamant (15). */
	private static final ToolMaterial SHIGURE_MATERIAL = new ToolMaterial(
			BlockTags.INCORRECT_FOR_DIAMOND_TOOL, 2500, 8.0F, 0.0F, 15, ItemTags.DIAMOND_TOOL_MATERIALS);

	/**
	 * Shigure, le katana de Tashigi (rareté épique) : 10 de dégâts (1 de base + 9), vitesse d'attaque 1,8 (4 - 2,2).
	 * Modèle Blockbench : tools/shigure (tools/MakeSwordModels.java), même prise en main que les autres katanas ;
	 * recouvrement du Haki de l'Armement et des Rois comme eux.
	 */
	public static final Item SHIGURE = register("shigure", Item::new,
			new Item.Properties()
					.sword(SHIGURE_MATERIAL, 9.0F, -2.2F)
					.rarity(Rarity.EPIC)
					.component(DataComponents.LORE, new ItemLore(List.of(
							Component.literal("§7Katana de Tashigi"),
							Component.literal("§8L'un des 50 Ryô Wazamono")))));

	/** Matériau de Kiribachi : 2500 de durabilité, enchantable comme le diamant (15). */
	private static final ToolMaterial KIRIBACHI_MATERIAL = new ToolMaterial(
			BlockTags.INCORRECT_FOR_DIAMOND_TOOL, 2500, 8.0F, 0.0F, 15, ItemTags.DIAMOND_TOOL_MATERIALS);

	/**
	 * Kiribachi, la scie géante d'Arlong (rareté épique) : arme lourde, 13 de dégâts (1 de base + 12), vitesse d'attaque
	 * 1,2 (4 - 2,8). Modèle Blockbench : tools/kiribachi (tools/MakeSwordModels.java), tenue plus grande que les katanas ;
	 * recouvrement du Haki de l'Armement et des Rois comme les sabres.
	 */
	public static final Item KIRIBACHI = register("kiribachi", Item::new,
			new Item.Properties()
					.sword(KIRIBACHI_MATERIAL, 12.0F, -2.8F)
					.rarity(Rarity.EPIC)
					.component(DataComponents.LORE, new ItemLore(List.of(
							Component.literal("§7Scie géante d'Arlong"),
							Component.literal("§8Capitaine des hommes-poissons")))));

	/** Matériau de Kikoku : 2800 de durabilité, enchantable comme le diamant (15). */
	private static final ToolMaterial KIKOKU_MATERIAL = new ToolMaterial(
			BlockTags.INCORRECT_FOR_DIAMOND_TOOL, 2800, 8.0F, 0.0F, 15, ItemTags.DIAMOND_TOOL_MATERIALS);

	/**
	 * Kikoku, le nodachi de Trafalgar Law (rareté épique) : 12 de dégâts (1 de base + 11), vitesse d'attaque 1,4
	 * (4 - 2,6). Modèle Blockbench : tools/kikoku (tools/MakeSwordModels.java), tenue plus grande que les katanas ;
	 * recouvrement du Haki de l'Armement et des Rois comme les sabres.
	 */
	public static final Item KIKOKU = register("kikoku", Item::new,
			new Item.Properties()
					.sword(KIKOKU_MATERIAL, 11.0F, -2.6F)
					.rarity(Rarity.EPIC)
					.component(DataComponents.LORE, new ItemLore(List.of(
							Component.literal("§7Nodachi de Trafalgar Law"),
							Component.literal("§8L'un des 21 Ô Wazamono")))));

	/** Matériau de Funkfreed : 2200 de durabilité, enchantable comme le diamant (15). */
	private static final ToolMaterial FUNKFREED_MATERIAL = new ToolMaterial(
			BlockTags.INCORRECT_FOR_DIAMOND_TOOL, 2200, 8.0F, 0.0F, 15, ItemTags.DIAMOND_TOOL_MATERIALS);

	/**
	 * Funkfreed, le sabre-éléphant de Spandam (rareté épique) : 10 de dégâts (1 de base + 9), vitesse d'attaque 1,6
	 * (4 - 2,4). Modèle Blockbench : tools/funkfreed (tools/MakeSwordModels.java) ; recouvrement du Haki de l'Armement et
	 * des Rois comme les sabres.
	 */
	public static final Item FUNKFREED = register("funkfreed", Item::new,
			new Item.Properties()
					.sword(FUNKFREED_MATERIAL, 9.0F, -2.4F)
					.rarity(Rarity.EPIC)
					.component(DataComponents.LORE, new ItemLore(List.of(
							Component.literal("§7Sabre-éléphant de Spandam"),
							Component.literal("§8A mangé le Zou Zou no Mi")))));

	/** Matériau de Gryphon : 3000 de durabilité, enchantable comme le diamant (15). */
	private static final ToolMaterial GRYPHON_MATERIAL = new ToolMaterial(
			BlockTags.INCORRECT_FOR_DIAMOND_TOOL, 3000, 8.0F, 0.0F, 15, ItemTags.DIAMOND_TOOL_MATERIALS);

	/**
	 * Gryphon (Griffon), le sabre de Shanks le Roux (rareté épique) : 13 de dégâts (1 de base + 12), vitesse d'attaque 1,7
	 * (4 - 2,3). Modèle Blockbench : tools/gryphon (tools/MakeSwordModels.java) ; recouvrement du Haki de l'Armement et
	 * des Rois comme les sabres.
	 */
	public static final Item GRYPHON = register("gryphon", Item::new,
			new Item.Properties()
					.sword(GRYPHON_MATERIAL, 12.0F, -2.3F)
					.rarity(Rarity.EPIC)
					.component(DataComponents.LORE, new ItemLore(List.of(
							Component.literal("§7Sabre de Shanks le Roux"),
							Component.literal("§8L'un des quatre Empereurs")))));

	/** Matériau de Mogura : 3000 de durabilité, enchantable comme le diamant (15). */
	private static final ToolMaterial MOGURA_MATERIAL = new ToolMaterial(
			BlockTags.INCORRECT_FOR_DIAMOND_TOOL, 3000, 8.0F, 0.0F, 15, ItemTags.DIAMOND_TOOL_MATERIALS);

	/**
	 * Mogura, le trident de Charlotte Katakuri (rareté épique) : 14 de dégâts (1 + 13), vitesse d'attaque 1,1 (4 - 2,9).
	 * Modèle Blockbench : tools/mogura (tools/MakeSwordModels.java) ; tenu en grand en 3e personne comme le bisento
	 * (HeldWeapons) ; recouvrement du Haki de l'Armement et des Rois comme les sabres.
	 */
	public static final Item MOGURA = register("mogura", Item::new,
			new Item.Properties()
					.sword(MOGURA_MATERIAL, 13.0F, -2.9F)
					.rarity(Rarity.EPIC)
					.component(DataComponents.LORE, new ItemLore(List.of(
							Component.literal("§7Trident de Charlotte Katakuri"),
							Component.literal("§8Commandant suprême de Big Mom")))));

	/** Matériau de la Cloud Sword : 2400 de durabilité, enchantable comme le diamant (15). */
	private static final ToolMaterial CLOUD_SWORD_MATERIAL = new ToolMaterial(
			BlockTags.INCORRECT_FOR_DIAMOND_TOOL, 2400, 8.0F, 0.0F, 15, ItemTags.DIAMOND_TOOL_MATERIALS);

	/**
	 * Cloud Sword (Eisen Whip), l'épée d'Ohm (rareté épique) : 11 de dégâts (1 + 10), vitesse d'attaque 1,8 (4 - 2,2).
	 * Modèle Blockbench : tools/cloud_sword (tools/MakeSwordModels.java) ; recouvrement du Haki de l'Armement et des Rois
	 * comme les sabres.
	 */
	public static final Item CLOUD_SWORD = register("cloud_sword", Item::new,
			new Item.Properties()
					.sword(CLOUD_SWORD_MATERIAL, 10.0F, -2.2F)
					.rarity(Rarity.EPIC)
					.component(DataComponents.LORE, new ItemLore(List.of(
							Component.literal("§7Eisen Whip d'Ohm, prêtre d'Enel"),
							Component.literal("§8Lame de nuage de fer née d'un dial")))));

	private ModItems() {}

	/** Propriétés d'un fruit : on le mange vraiment (animation de repas, 3 secondes à maintenir). */
	/** Fruit avec la couleur de nom de sa rareté (voir tierOf / tierColor), visible dans l'inventaire et le Coffre à Fruits. */
	private static Item.Properties tiered(String name, DevilFruit fruit) {
		String tier = tierOf(fruit);
		Rarity rarity = switch (tier) {
			case "COMMON" -> Rarity.COMMON;
			case "RARE" -> Rarity.RARE;
			default -> Rarity.EPIC;
		};
		int rgb = tierColor(tier);
		return fruitProperties().rarity(rarity).component(DataComponents.ITEM_NAME,
				net.minecraft.network.chat.Component.translatable("item." + MinePiece.MOD_ID + "." + name)
						.withStyle(st -> st.withColor(rgb)));
	}

	/**
	 * Rareté de chaque fruit : COMMON (gris), RARE (bleu), EPIC (violet), LEGENDARY (doré), MYTHIC (rouge).
	 * Sert à la couleur du nom, au Coffre à Fruits (couleur, étincelles, son) et aux chances par défaut (FruitChestConfig).
	 */
	public static String tierOf(DevilFruit fruit) {
		return switch (fruit) {
			case SUKE_SUKE_NO_MI, BOMU_BOMU_NO_MI -> "COMMON";
			case SUPA_SUPA_NO_MI, USHI_USHI_NO_MI, BARA_BARA_NO_MI, MOKU_MOKU_NO_MI, BUKI_BUKI_NO_MI -> "RARE";
			case HIE_HIE_NO_MI, MERA_MERA_NO_MI, ISHI_ISHI_NO_MI, GURA_GURA_NO_MI, SORU_SORU_NO_MI, NEKO_NEKO_NO_MI -> "EPIC";
			case ZUSHI_ZUSHI_NO_MI, TORI_TORI_NO_MI_PHOENIX, MOCHI_MOCHI_NO_MI, GOMU_GOMU_NO_MI -> "LEGENDARY";
			case GORO_GORO_NO_MI, YAMI_YAMI_NO_MI, DOKU_DOKU_NO_MI, MAGU_MAGU_NO_MI, OPE_OPE_NO_MI -> "MYTHIC";
		};
	}

	/** Couleur (RGB) d'une rareté. */
	public static int tierColor(String tier) {
		return switch (tier) {
			case "COMMON" -> 0xB4B4B4;
			case "RARE" -> 0x4F8DFF;
			case "EPIC" -> 0xB45CFF;
			case "LEGENDARY" -> 0xFFC21A;
			case "MYTHIC" -> 0xFF3030;
			default -> 0xFFFFFF;
		};
	}

	private static Item.Properties fruitProperties() {
		return new Item.Properties()
				.stacksTo(1)
				.rarity(Rarity.EPIC)
				.component(DataComponents.CONSUMABLE, Consumable.builder()
						.consumeSeconds(3.0F)
						.animation(ItemUseAnimation.EAT)
						.sound(SoundEvents.GENERIC_EAT)
						.hasConsumeParticles(true)
						.build());
	}

	private static Item blockItem(String name, net.minecraft.world.level.block.Block block) {
		return register(name, props -> new net.minecraft.world.item.BlockItem(block, props),
				new Item.Properties().useBlockDescriptionPrefix());
	}

	private static Item register(String name, Function<Item.Properties, Item> factory, Item.Properties props) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, MinePiece.id(name));
		Item item = Registry.register(BuiltInRegistries.ITEM, key, factory.apply(props.setId(key)));
		ALL.add(item);
		return item;
	}

	/** L'objet (fruit) qui correspond à un fruit du démon : sert à l'icône dans l'interface. */
	public static Item of(DevilFruit fruit) {
		return switch (fruit) {
			case HIE_HIE_NO_MI -> HIE_HIE_NO_MI;
			case MERA_MERA_NO_MI -> MERA_MERA_NO_MI;
			case SUKE_SUKE_NO_MI -> SUKE_SUKE_NO_MI;
			case BOMU_BOMU_NO_MI -> BOMU_BOMU_NO_MI;
			case SUPA_SUPA_NO_MI -> SUPA_SUPA_NO_MI;
			case USHI_USHI_NO_MI -> USHI_USHI_NO_MI;
			case ZUSHI_ZUSHI_NO_MI -> ZUSHI_ZUSHI_NO_MI;
			case GORO_GORO_NO_MI -> GORO_GORO_NO_MI;
			case ISHI_ISHI_NO_MI -> ISHI_ISHI_NO_MI;
			case BARA_BARA_NO_MI -> BARA_BARA_NO_MI;
			case GURA_GURA_NO_MI -> GURA_GURA_NO_MI;
			case TORI_TORI_NO_MI_PHOENIX -> TORI_TORI_NO_MI_PHOENIX;
			case MOKU_MOKU_NO_MI -> MOKU_MOKU_NO_MI;
			case YAMI_YAMI_NO_MI -> YAMI_YAMI_NO_MI;
			case MOCHI_MOCHI_NO_MI -> MOCHI_MOCHI_NO_MI;
			case SORU_SORU_NO_MI -> SORU_SORU_NO_MI;
			case DOKU_DOKU_NO_MI -> DOKU_DOKU_NO_MI;
			case BUKI_BUKI_NO_MI -> BUKI_BUKI_NO_MI;
			case GOMU_GOMU_NO_MI -> GOMU_GOMU_NO_MI;
			case MAGU_MAGU_NO_MI -> MAGU_MAGU_NO_MI;
			case NEKO_NEKO_NO_MI -> NEKO_NEKO_NO_MI;
			case OPE_OPE_NO_MI -> OPE_OPE_NO_MI;
		};
	}

	/** Tous les objets du mod (pour l'onglet créatif MinePiece). */
	public static List<Item> all() {
		return Collections.unmodifiableList(ALL);
	}

	/** Appelé au démarrage : charge la classe, donc enregistre les items. L'onglet créatif est dans ModCreativeTabs. */
	public static void init() {}
}
