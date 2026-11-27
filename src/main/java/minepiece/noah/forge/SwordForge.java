package minepiece.noah.forge;

import java.util.List;
import java.util.Locale;

import com.mojang.serialization.Codec;
import minepiece.noah.MinePiece;
import minepiece.noah.item.ModItems;
import minepiece.noah.network.ForgeNamePayload;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.inventory.MenuType;

/**
 * Forge à sabre : on assemble un sabre à partir d'un manche, d'une garde et d'une lame (objets {@link ForgePartItem}) et
 * on lui donne un nom. Le sabre forgé (minepiece:sabre_forge) garde ses trois pièces dans les composants
 * minepiece:forge_manche / _garde / _lame : le modèle 3D (items/sabre_forge.json) assemble les pièces correspondantes et
 * les recouvre du Haki de l'Armement comme les sabres d'origine. Ses stats sont calculées une fois pour toutes à la forge
 * ({@link ForgeSword}).
 */
public final class SwordForge {
	private SwordForge() {}

	/** Nom donné au sabre : 32 caractères au plus (le serveur recoupe ce que le client envoie). */
	public static final int MAX_NAME = 32;

	public static final DataComponentType<String> MANCHE = component("forge_manche");
	public static final DataComponentType<String> GARDE = component("forge_garde");
	public static final DataComponentType<String> LAME = component("forge_lame");

	public static final MenuType<ForgeMenu> MENU = Registry.register(BuiltInRegistries.MENU, MinePiece.id("forge_de_sabre"),
			new MenuType<>(ForgeMenu::new, FeatureFlags.VANILLA_SET));

	private static DataComponentType<String> component(String name) {
		return Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, MinePiece.id(name),
				DataComponentType.<String>builder().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build());
	}

	/** Appelé au démarrage, avant les objets. */
	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(ForgeNamePayload.TYPE, ForgeNamePayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(ForgeNamePayload.TYPE, (payload, context) -> {
			if (context.player().containerMenu instanceof ForgeMenu menu) {
				menu.setName(payload.name());
			}
		});
	}

	/** Nom accepté : caractères autorisés dans le chat, espaces en trop retirés, longueur limitée. */
	public static String cleanName(String raw) {
		String s = net.minecraft.util.StringUtil.filterText(raw == null ? "" : raw).strip();
		return s.length() > MAX_NAME ? s.substring(0, MAX_NAME).strip() : s;
	}

	public static double damage(ForgeSword garde, ForgeSword lame) {
		return lame.bladeDamage + garde.guardDamage;
	}

	public static int durability(ForgeSword manche, ForgeSword garde) {
		return garde.guardDurability + manche.handleDurability;
	}

	/** Sabre forgé avec ces trois pièces et ce nom (vide : « Sabre forgé »). */
	public static ItemStack forge(ForgeSword manche, ForgeSword garde, ForgeSword lame, String name) {
		ItemStack stack = new ItemStack(ModItems.SABRE_FORGE);
		stack.set(MANCHE, manche.key);
		stack.set(GARDE, garde.key);
		stack.set(LAME, lame.key);
		stack.set(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.builder()
				.add(Attributes.ATTACK_DAMAGE, new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, damage(garde, lame),
						AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.add(Attributes.ATTACK_SPEED, new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, manche.handleSpeed,
						AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.build());
		stack.set(DataComponents.MAX_DAMAGE, durability(manche, garde));
		if (!name.isEmpty()) {
			stack.set(DataComponents.CUSTOM_NAME, Component.literal(name).withStyle(st -> st.withItalic(false).withColor(0xF2C564)));
		}
		stack.set(DataComponents.LORE, new ItemLore(List.of(
				Component.literal("§7Manche : §f" + manche.displayName),
				Component.literal("§7Garde : §f" + garde.displayName),
				Component.literal("§7Lame : §f" + lame.displayName),
				Component.literal("§8Durabilité : " + durability(manche, garde)))));
		return stack;
	}

	/** Lignes d'info d'une pièce (ce qu'elle apporte au sabre forgé). */
	public static ItemLore partLore(ForgeSword sword, ForgePartItem.Part part) {
		String what = switch (part) {
			case MANCHE -> "§9Vitesse d'attaque : " + num(4.0 + sword.handleSpeed) + "  §8Durabilité +" + sword.handleDurability;
			case GARDE -> "§9Dégâts +" + num(sword.guardDamage) + "  §8Durabilité +" + sword.guardDurability;
			case LAME -> "§9Dégâts +" + num(sword.bladeDamage);
		};
		return new ItemLore(List.of(Component.literal("§7Pièce de " + sword.displayName), Component.literal(what),
				Component.literal("§8À assembler dans une forge à sabre")));
	}

	static String num(double v) {
		return v == Math.rint(v) ? String.valueOf((int) v) : String.format(Locale.FRANCE, "%.1f", v);
	}
}
