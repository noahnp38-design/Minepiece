package minepiece.noah.quest;

import java.util.List;
import java.util.function.Supplier;

import minepiece.noah.economy.BerryBank;
import minepiece.noah.item.ModItems;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

/**
 * Boutique de Tetsu, le forgeron du village de départ : clic droit sur lui = écran d'achat (QuestNet.ShopOpen). Le
 * client demande un achat (QuestNet.Buy) ; le serveur revérifie tout (PNJ à portée, article connu, solde) avant de
 * débiter les berries (BerryBank) et de donner l'objet, puis répond (QuestNet.ShopResult).
 *
 * Article : le sabre d'abordage, c'est-à-dire le sabre de la Marine du mod (ModItems.MARINE_SABER : 6 de dégâts,
 * vitesse 1,6, 250 de durabilité, compatible avec le Haki de l'Armement) vendu sous un nom neutre, forgé par Tetsu.
 */
public final class Shop {
	/** Un article : identifiant, objet donné, prix en berries. */
	public record Offer(String id, Supplier<ItemStack> stack, long price) {}

	public static final List<Offer> FORGERON = List.of(
			new Offer("sabre_abordage", Shop::sabreAbordage, 100));

	private static final double RANGE = 8.0;

	private Shop() {}

	public static Offer offer(String id) {
		for (Offer o : FORGERON) {
			if (o.id().equals(id)) {
				return o;
			}
		}
		return null;
	}

	/** Sabre d'abordage : le sabre de la Marine, nommé et signé par le forgeron. */
	public static ItemStack sabreAbordage() {
		ItemStack s = new ItemStack(ModItems.MARINE_SABER);
		s.set(DataComponents.ITEM_NAME, Component.translatable("story.minepiece.shop.item.sabre_abordage"));
		s.set(DataComponents.LORE, new ItemLore(List.of(
				Component.translatable("story.minepiece.shop.item.sabre_abordage.lore").withStyle(ChatFormatting.GRAY))));
		return s;
	}

	/** Clic droit sur le forgeron : ouvre la boutique chez le joueur. */
	static void open(ServerPlayer p, Entity npc) {
		ServerPlayNetworking.send(p, new QuestNet.ShopOpen(npc.getId(), StoryNpcs.FORGERON, BerryBank.get(p)));
	}

	/** Demande d'achat du client. */
	static void buy(ServerPlayer p, int entityId, String offerId) {
		Entity npc = p.level().getEntity(entityId);
		Offer o = offer(offerId);
		if (o == null || npc == null || !StoryNpcs.FORGERON.equals(StoryNpcs.idOf(npc)) || p.distanceToSqr(npc) > RANGE * RANGE) {
			return;
		}
		if (!BerryBank.remove(p, o.price())) {
			ServerPlayNetworking.send(p, new QuestNet.ShopResult(false, BerryBank.get(p), o.id()));
			p.level().playSound(null, npc.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 0.6F, 0.8F);
			return;
		}
		QuestManager.give(p, o.stack().get());
		ServerPlayNetworking.send(p, new QuestNet.ShopResult(true, BerryBank.get(p), o.id()));
		p.level().playSound(null, npc.blockPosition(), SoundEvents.ANVIL_USE, SoundSource.NEUTRAL, 0.5F, 1.2F);
		p.level().playSound(null, p.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.6F, 0.9F);
	}
}
