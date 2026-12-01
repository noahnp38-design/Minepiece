package minepiece.noah.item;

import java.util.Set;

import minepiece.noah.MinePiece;
import minepiece.noah.forge.ForgePartItem;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Onglets créatifs :
 *  - "MinePiece" : tous les objets du mod (fruits du démon, sabres et tout ce qui sera enregistré plus tard avec
 *    ModItems.register()), sauf ceux de la forge à sabre ;
 *  - "SwordBench" (icône : la forge à sabre) : la forge, le sabre forgé et toutes les pièces (manches, puis gardes, puis lames).
 * Les noms des onglets sont dans les fichiers de langue.
 */
public final class ModCreativeTabs {
	public static final ResourceKey<CreativeModeTab> MINEPIECE_KEY =
			ResourceKey.create(Registries.CREATIVE_MODE_TAB, MinePiece.id("minepiece"));
	public static final ResourceKey<CreativeModeTab> SWORDBENCH_KEY =
			ResourceKey.create(Registries.CREATIVE_MODE_TAB, MinePiece.id("swordbench"));

	public static final CreativeModeTab MINEPIECE = FabricCreativeModeTab.builder()
			.icon(() -> new ItemStack(ModItems.MERA_MERA_NO_MI))
			.title(Component.translatable("creativeTab.minepiece"))
			.displayItems((params, output) -> ModItems.all().stream().filter(i -> !isForgeItem(i)).forEach(output::accept))
			.build();

	public static final CreativeModeTab SWORDBENCH = FabricCreativeModeTab.builder()
			.icon(() -> new ItemStack(ModItems.FORGE_DE_SABRE))
			.title(Component.translatable("creativeTab.minepiece.swordbench"))
			.displayItems((params, output) -> {
				output.accept(ModItems.FORGE_DE_SABRE);
				output.accept(ModItems.SABRE_FORGE);
				for (Item[] parts : ModItems.FORGE_PARTS) {
					for (Item part : parts) {
						output.accept(part);
					}
				}
			})
			.build();

	private ModCreativeTabs() {}

	static boolean isForgeItem(Item item) {
		return item instanceof ForgePartItem || Set.of(ModItems.FORGE_DE_SABRE, ModItems.SABRE_FORGE).contains(item);
	}

	/** Appelé au démarrage, après ModItems.init() : enregistre les onglets. */
	public static void init() {
		Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, MINEPIECE_KEY, MINEPIECE);
		Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, SWORDBENCH_KEY, SWORDBENCH);
	}
}
