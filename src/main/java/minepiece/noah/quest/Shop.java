package minepiece.noah.quest;

import java.util.List;
import java.util.function.Supplier;

import minepiece.noah.dial.DialType;
import minepiece.noah.dial.Dials;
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
 * Boutiques des PNJ marchands : clic droit sur eux = écran d'achat (QuestNet.ShopOpen, avec l'identifiant du PNJ). Le
 * client demande un achat (QuestNet.Buy) ; le serveur revérifie tout (PNJ à portée, article de CE marchand, solde)
 * avant de débiter les berries (BerryBank) et de donner l'objet, puis répond (QuestNet.ShopResult).
 *
 * Tetsu, le forgeron du village de départ : le sabre d'abordage, c'est-à-dire le sabre de la Marine du mod
 * (ModItems.MARINE_SABER : 6 de dégâts, vitesse 1,6, 250 de durabilité, compatible avec le Haki de l'Armement) vendu
 * sous un nom neutre. Pagaya, l'artisan de Dials des îles célestes : le Dial vide et les onze Dials (vendus vides).
 */
public final class Shop {
	/** Un article : identifiant, objet donné, prix en berries. */
	public record Offer(String id, Supplier<ItemStack> stack, long price) {}

	public static final List<Offer> FORGERON = List.of(
			new Offer("sabre_abordage", Shop::sabreAbordage, 100));

	/** Pagaya : du moins cher au plus rare. */
	public static final List<Offer> PAGAYA = List.of(
			new Offer("dial_vide", () -> new ItemStack(Dials.DIAL_VIDE), 40),
			dial(DialType.BREATH, 80),
			dial(DialType.LAMP, 80),
			dial(DialType.HEAT, 100),
			dial(DialType.MILKY, 150),
			dial(DialType.TONE, 150),
			dial(DialType.FLAME, 200),
			dial(DialType.JET, 250),
			dial(DialType.AXE, 300),
			dial(DialType.IMPACT, 400),
			dial(DialType.EISEN, 800),
			dial(DialType.REJECT, 1500));

	private static final double RANGE = 8.0;

	private Shop() {}

	private static Offer dial(DialType type, long price) {
		return new Offer(type.id, () -> new ItemStack(Dials.item(type)), price);
	}

	/** Les articles du marchand (identifiant de PNJ de StoryNpcs) ; vide s'il ne vend rien. */
	public static List<Offer> offers(String npc) {
		if (StoryNpcs.FORGERON.equals(npc)) {
			return FORGERON;
		}
		if (StoryNpcs.PAGAYA.equals(npc)) {
			return PAGAYA;
		}
		return List.of();
	}

	public static Offer offer(String npc, String id) {
		for (Offer o : offers(npc)) {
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

	/** Clic droit sur un marchand : ouvre sa boutique chez le joueur. */
	static void open(ServerPlayer p, Entity npc) {
		String id = StoryNpcs.idOf(npc);
		if (offers(id).isEmpty()) {
			return;
		}
		ServerPlayNetworking.send(p, new QuestNet.ShopOpen(npc.getId(), id, BerryBank.get(p)));
	}

	/** Demande d'achat du client. */
	static void buy(ServerPlayer p, int entityId, String offerId) {
		Entity npc = p.level().getEntity(entityId);
		String id = npc == null ? null : StoryNpcs.idOf(npc);
		Offer o = id == null ? null : offer(id, offerId);
		if (o == null || p.distanceToSqr(npc) > RANGE * RANGE) {
			return;
		}
		if (!BerryBank.remove(p, o.price())) {
			ServerPlayNetworking.send(p, new QuestNet.ShopResult(false, BerryBank.get(p), o.id()));
			p.level().playSound(null, npc.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 0.6F, 0.8F);
			return;
		}
		QuestManager.give(p, o.stack().get());
		ServerPlayNetworking.send(p, new QuestNet.ShopResult(true, BerryBank.get(p), o.id()));
		p.level().playSound(null, npc.blockPosition(), StoryNpcs.PAGAYA.equals(id) ? SoundEvents.AMETHYST_BLOCK_CHIME : SoundEvents.ANVIL_USE,
				SoundSource.NEUTRAL, 0.5F, 1.2F);
		p.level().playSound(null, p.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.6F, 0.9F);
	}
}
