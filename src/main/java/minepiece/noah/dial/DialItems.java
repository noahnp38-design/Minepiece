package minepiece.noah.dial;

import java.util.EnumMap;
import java.util.Map;
import minepiece.noah.MinePiece;
import minepiece.noah.item.ModCreativeTabs;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Les 12 objets Dial (minepiece:&lt;id&gt;_dial), un par type. Un Dial neuf a l'énergie de départ de son type (les Dials
 * qui absorbent sont vides : il faut encaisser des coups pour les remplir).
 */
public final class DialItems {
	private DialItems() {}

	public static final Map<DialType, DialItem> ITEMS = new EnumMap<>(DialType.class);

	public static void init() {
		for (DialType t : DialType.values()) {
			ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, MinePiece.id(t.itemName()));
			Item.Properties props = new Item.Properties().stacksTo(1).rarity(t.tier.vanilla)
					.component(DialComponents.DIAL, new DialData(startEnergy(t), 0L, 0, 0, 0L, DialData.ACT_NONE, 0L))
					// cadre d'infobulle « ciel » : textures/gui/sprites/tooltip/dial_background.png et dial_frame.png
					.component(DataComponents.TOOLTIP_STYLE, MinePiece.id("dial")).setId(key);
			ITEMS.put(t, Registry.register(BuiltInRegistries.ITEM, key, new DialItem(t, props)));
		}
		CreativeModeTabEvents.modifyOutputEvent(ModCreativeTabs.DIALS_KEY).register(entries -> {
			for (DialType t : DialType.values()) {
				entries.accept(ITEMS.get(t));
			}
		});
	}

	/** Énergie d'un Dial neuf. */
	public static float startEnergy(DialType t) {
		return switch (t) {
			case JET, MILKY, BREATH, FLASH -> t.capacity;
			case LAMP -> t.capacity / 2.0F;
			case HEAT -> t.capacity / 2.0F;
			case AXE -> DialRules.AXE_COST;
			default -> 0.0F;
		};
	}

	public static ItemStack stack(DialType t) {
		return new ItemStack(ITEMS.get(t));
	}
}
