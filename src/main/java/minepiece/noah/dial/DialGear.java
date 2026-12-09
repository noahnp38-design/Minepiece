package minepiece.noah.dial;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import minepiece.noah.MinePiece;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.gamerules.GameRules;

/**
 * Équipement des Dials attaché au joueur :
 *  - {@link #SLOTS} : deux emplacements de Dial (les VRAIS objets, jamais des copies : aucune duplication possible),
 *    sauvegardés et synchronisés à tous (le Dial utilisé se voit dans la main des autres joueurs) ;
 *  - {@link #ACTION} : l'action de Dial en cours (animation du corps, effets) ; jamais sauvegardée.
 * Mort sans keepInventory : les Dials équipés tombent avec l'inventaire ; avec keepInventory ils suivent le joueur.
 */
public final class DialGear {
	private DialGear() {}

	public static final int SLOT_COUNT = 2;

	/** Les deux emplacements. Égalité par identité : une nouvelle valeur est toujours renvoyée aux clients. */
	public record Slots(List<ItemStack> stacks) {
		public static final Slots EMPTY = new Slots(List.of(ItemStack.EMPTY, ItemStack.EMPTY));
		public static final Codec<Slots> CODEC = ItemStack.OPTIONAL_CODEC.listOf().xmap(Slots::of, Slots::stacks);
		public static final StreamCodec<RegistryFriendlyByteBuf, Slots> STREAM_CODEC =
				ItemStack.OPTIONAL_LIST_STREAM_CODEC.map(Slots::of, Slots::stacks);

		public Slots {
			stacks = Collections.unmodifiableList(new ArrayList<>(stacks));
		}

		@Override
		public boolean equals(Object o) {
			return this == o;
		}

		@Override
		public int hashCode() {
			return System.identityHashCode(this);
		}

		/** Ramenée à 2 entrées : une sauvegarde abîmée ne fait jamais disparaître ni dupliquer un Dial. */
		public static Slots of(List<ItemStack> list) {
			List<ItemStack> l = new ArrayList<>(SLOT_COUNT);
			for (int i = 0; i < SLOT_COUNT; i++) {
				l.add(i < list.size() && list.get(i) != null ? list.get(i) : ItemStack.EMPTY);
			}
			return new Slots(l);
		}

		public ItemStack get(int i) {
			ItemStack s = i >= 0 && i < stacks.size() ? stacks.get(i) : ItemStack.EMPTY;
			return s.isEmpty() ? ItemStack.EMPTY : s;
		}

		public Slots with(int i, ItemStack stack) {
			List<ItemStack> l = new ArrayList<>(stacks);
			l.set(i, stack == null ? ItemStack.EMPTY : stack);
			return new Slots(l);
		}

		public int count() {
			int n = 0;
			for (ItemStack s : stacks) {
				if (!s.isEmpty()) {
					n++;
				}
			}
			return n;
		}
	}

	/**
	 * Action de Dial visible : Dial (ordinal de DialType), animation (DialAnim), d'où il vient (DialSource), début (temps
	 * de jeu), durée (ticks ; maximum si maintenue), maintenue (posture, jet de flammes...), et puissance 0..1 (énergie
	 * relâchée, pour l'ampleur des effets).
	 */
	public record Action(int type, int anim, int source, long start, int duration, boolean hold, float power) {
		public static final StreamCodec<RegistryFriendlyByteBuf, Action> STREAM_CODEC = StreamCodec.of((buf, a) -> {
			ByteBufCodecs.VAR_INT.encode(buf, a.type);
			ByteBufCodecs.VAR_INT.encode(buf, a.anim);
			ByteBufCodecs.VAR_INT.encode(buf, a.source);
			ByteBufCodecs.VAR_LONG.encode(buf, a.start);
			ByteBufCodecs.VAR_INT.encode(buf, a.duration);
			buf.writeBoolean(a.hold);
			buf.writeFloat(a.power);
		}, buf -> new Action(ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
				ByteBufCodecs.VAR_LONG.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), buf.readBoolean(), buf.readFloat()));

		public DialType dialType() {
			return DialType.byOrdinal(type);
		}

		public DialAnim dialAnim() {
			return DialAnim.byId(anim);
		}

		public DialSource dialSource() {
			return DialSource.byId(source);
		}
	}

	public static final AttachmentType<Slots> SLOTS = AttachmentRegistry.<Slots>create(MinePiece.id("dial_slots"),
			builder -> builder.persistent(Slots.CODEC).syncWith(Slots.STREAM_CODEC, AttachmentSyncPredicate.all()));

	public static final AttachmentType<Action> ACTION = AttachmentRegistry.<Action>create(MinePiece.id("dial_action"),
			builder -> builder.syncWith(Action.STREAM_CODEC, AttachmentSyncPredicate.all()));

	public static void init() {
		ServerPlayerEvents.COPY_FROM.register((oldPlayer, newPlayer, alive) -> {
			Slots slots = oldPlayer.getAttached(SLOTS);
			if (slots != null) {
				newPlayer.setAttached(SLOTS, slots);
				oldPlayer.removeAttached(SLOTS);
			}
			newPlayer.removeAttached(ACTION);
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> handler.getPlayer().removeAttached(ACTION));
	}

	public static Slots slots(Player p) {
		Slots s = p.getAttached(SLOTS);
		return s == null ? Slots.EMPTY : s;
	}

	public static void setSlots(Player p, Slots slots) {
		p.setAttached(SLOTS, slots);
	}

	/** Renvoie les emplacements aux clients (après un changement des données d'un Dial équipé). */
	public static void resync(Player p) {
		Slots s = p.getAttached(SLOTS);
		if (s != null) {
			setSlots(p, Slots.of(s.stacks()));
		}
	}

	public static Action action(Player p) {
		return p.getAttached(ACTION);
	}

	public static boolean canEquip(ItemStack stack) {
		return !stack.isEmpty() && stack.getItem() instanceof DialItem;
	}

	/** Retire un Dial équipé vers l'inventaire s'il reste une place (jamais pendant que ce Dial agit). */
	public static boolean unequipToInventory(ServerPlayer p, int slot) {
		if (DialRuntime.busyWith(p, DialSource.ofSlot(slot))) {
			return false;
		}
		Slots s = slots(p);
		ItemStack stack = s.get(slot);
		if (stack.isEmpty() || p.getInventory().getFreeSlot() < 0) {
			return false;
		}
		setSlots(p, s.with(slot, ItemStack.EMPTY));
		if (!p.getInventory().add(stack)) {
			setSlots(p, slots(p).with(slot, stack));
			return false;
		}
		return true;
	}

	/** Mort sans keepInventory : les Dials équipés tombent au sol avec l'inventaire. */
	public static void dropOnDeath(ServerPlayer p, ServerLevel level) {
		DialRuntime.cancel(p);
		if (level.getGameRules().get(GameRules.KEEP_INVENTORY)) {
			return;
		}
		Slots s = p.getAttached(SLOTS);
		if (s == null) {
			return;
		}
		p.removeAttached(SLOTS);
		for (ItemStack st : s.stacks()) {
			if (st.isEmpty() || EnchantmentHelper.has(st, EnchantmentEffectComponents.PREVENT_EQUIPMENT_DROP)) {
				continue;
			}
			p.drop(st, true, net.minecraft.util.Prediction.SERVER_ONLY);
		}
	}
}
