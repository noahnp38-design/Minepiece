package minepiece.noah.dial;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import minepiece.noah.MinePiece;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.UseEffects;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * La mise à jour des Dials : composants (charge, sons enregistrés), objets (les 11 Dials et le Dial vide), blocs
 * (coquillage céleste des plages de Skypiea, nuages temporaires Milky et Eisen, lumière du Lamp Dial) et événements.
 *
 * Obtention : coquillages célestes posés sur les plages et les nuages des îles volantes (SkyIslandFeature,
 * DialWorldgen), boutique de Pagaya l'artisan de Dials (Shop), coffres (DialLoot), fabrication (recettes
 * data/minepiece/recipe/*_dial.json).
 */
public final class Dials {
	/** Charge d'un Dial (0 .. DialType.capacity). Absente = vide. */
	public static final DataComponentType<Integer> CHARGE = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,
			MinePiece.id("dial_charge"), DataComponentType.<Integer>builder()
					.persistent(Codec.intRange(0, 100000))
					.networkSynchronized(ByteBufCodecs.VAR_INT)
					.ignoreSwapAnimation()
					.build());

	/** Un son enregistré par un Tone Dial : son, volume, hauteur, délai depuis le son précédent (ticks). */
	public record ToneNote(Identifier sound, float volume, float pitch, int delay) {
		public static final Codec<ToneNote> CODEC = RecordCodecBuilder.create(i -> i.group(
				Identifier.CODEC.fieldOf("sound").forGetter(ToneNote::sound),
				Codec.FLOAT.fieldOf("volume").forGetter(ToneNote::volume),
				Codec.FLOAT.fieldOf("pitch").forGetter(ToneNote::pitch),
				Codec.INT.fieldOf("delay").forGetter(ToneNote::delay)).apply(i, ToneNote::new));
	}

	/** Sons enregistrés par un Tone Dial, dans l'ordre. */
	public static final DataComponentType<List<ToneNote>> TONE = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,
			MinePiece.id("dial_tone"), DataComponentType.<List<ToneNote>>builder()
					.persistent(ToneNote.CODEC.listOf())
					.networkSynchronized(ByteBufCodecs.fromCodec(ToneNote.CODEC.listOf()))
					.ignoreSwapAnimation()
					.build());

	// ---- blocs
	/** Nuage du Milky Dial : marchable, doux (pas de dégâts de chute), se dissipe au bout de 30 s. */
	public static final Block MILKY_CLOUD = block("nuage_milky", p -> new DialCloudBlock(p, 600, false),
			BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).sound(SoundType.WOOL).strength(0.3F)
					.noLootTable().pushReaction(PushReaction.POPPED));
	/** Nuage de fer de l'Eisen Dial : dur comme l'acier, se dissipe au bout de 12 s. */
	public static final Block EISEN_CLOUD = block("nuage_eisen", p -> new DialCloudBlock(p, 240, true),
			BlockBehaviour.Properties.of().mapColor(MapColor.METAL).sound(SoundType.METAL).strength(50.0F, 1200.0F)
					.noLootTable().pushReaction(PushReaction.IMMOVEABLE));
	/** Lumière invisible qui suit le porteur d'un Lamp Dial allumé. */
	public static final Block LAMP_LIGHT = block("lumiere_dial", DialLightBlock::new,
			BlockBehaviour.Properties.of().replaceable().noCollision().noLootTable().air().lightLevel(s -> 15)
					.pushReaction(PushReaction.POPPED).noTerrainParticles());
	/** Coquillage céleste : posé sur les plages et les nuages des îles volantes, il donne un Dial quand on le ramasse. */
	public static final Block SKY_SHELL = block("coquillage_celeste", SkyShellBlock::new,
			BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_WHITE).sound(SoundType.CALCITE).strength(0.2F)
					.noOcclusion().pushReaction(PushReaction.POPPED));

	// ---- objets
	public static final Map<DialType, Item> ITEMS = new EnumMap<>(DialType.class);
	/** Coquillage de Dial vidé : base des recettes de Dials. */
	public static final Item DIAL_VIDE;
	public static final Item SKY_SHELL_ITEM;

	static {
		for (DialType t : DialType.values()) {
			ITEMS.put(t, item(t.id, p -> new DialItem(t, p), new Item.Properties().stacksTo(1).rarity(t.rarity)
					.component(DataComponents.LORE, lore("item.minepiece." + t.id + ".desc"))
					.component(DataComponents.USE_EFFECTS, useEffects(t))));
		}
		DIAL_VIDE = item("dial_vide", Item::new, new Item.Properties().stacksTo(16).rarity(Rarity.COMMON)
				.component(DataComponents.LORE, lore("item.minepiece.dial_vide.desc")));
		SKY_SHELL_ITEM = item("coquillage_celeste", p -> new BlockItem(SKY_SHELL, p),
				new Item.Properties().useBlockDescriptionPrefix().rarity(Rarity.UNCOMMON)
						.component(DataComponents.LORE, lore("block.minepiece.coquillage_celeste.desc")));
	}

	private Dials() {}

	public static void init() {
		CreativeModeTabEvents.modifyOutputEvent(minepiece.noah.item.ModCreativeTabs.MINEPIECE_KEY).register(entries -> {
			entries.accept(DIAL_VIDE);
			entries.accept(SKY_SHELL_ITEM);
			for (DialType t : DialType.values()) {
				entries.accept(ITEMS.get(t));
				if (t != DialType.TONE) {
					entries.accept(charged(t));
				}
			}
		});
		DialCharge.init();
		DialEffects.init();
		DialLoot.init();
	}

	public static Item item(DialType type) {
		return ITEMS.get(type);
	}

	/** Un Dial plein (onglet créatif, tests, boutique). */
	public static ItemStack charged(DialType type) {
		ItemStack s = new ItemStack(ITEMS.get(type));
		if (type != DialType.TONE) {
			s.set(CHARGE, type.capacity);
		}
		return s;
	}

	public static int charge(ItemStack stack) {
		return stack.getOrDefault(CHARGE, 0);
	}

	public static void setCharge(ItemStack stack, DialType type, int value) {
		int v = Math.max(0, Math.min(type.capacity, value));
		if (v == 0) {
			stack.remove(CHARGE);
		} else {
			stack.set(CHARGE, v);
		}
	}

	public static List<ToneNote> tone(ItemStack stack) {
		return stack.getOrDefault(TONE, List.of());
	}

	public static void setTone(ItemStack stack, List<ToneNote> notes) {
		if (notes.isEmpty()) {
			stack.remove(TONE);
			stack.remove(CHARGE);
		} else {
			stack.set(TONE, List.copyOf(notes));
			stack.set(CHARGE, Math.min(DialType.TONE.capacity, notes.size()));
		}
	}

	public static List<Item> all() {
		List<Item> out = new ArrayList<>(ITEMS.values());
		out.add(DIAL_VIDE);
		out.add(SKY_SHELL_ITEM);
		return out;
	}

	/**
	 * Vitesse de marche pendant l'utilisation : on court sur la route du Milky Dial, on avance d'un bon pas avec les
	 * Dials qu'on tient devant soi, on reste presque sur place en garde avec l'Impact et le Reject (comme un bouclier).
	 */
	private static UseEffects useEffects(DialType t) {
		return switch (t) {
			case MILKY -> new UseEffects(true, true, 1.0F);
			case IMPACT, REJECT -> UseEffects.DEFAULT;
			case FLAME -> new UseEffects(false, true, 0.4F);
			default -> new UseEffects(false, true, 0.6F);
		};
	}

	private static ItemLore lore(String key) {
		return new ItemLore(List.of(Component.translatable(key).withStyle(ChatFormatting.GRAY)));
	}

	private static Block block(String name, Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties props) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, MinePiece.id(name));
		return Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(props.setId(key)));
	}

	private static Item item(String name, Function<Item.Properties, Item> factory, Item.Properties props) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, MinePiece.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(props.setId(key)));
	}
}
