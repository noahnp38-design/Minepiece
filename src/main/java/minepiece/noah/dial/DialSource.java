package minepiece.noah.dial;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** D'où vient le Dial utilisé : une main, ou l'un des deux emplacements de Dial (touches dédiées). */
public enum DialSource {
	MAIN_HAND, OFF_HAND, SLOT_1, SLOT_2;

	public boolean isSlot() {
		return this == SLOT_1 || this == SLOT_2;
	}

	public int slot() {
		return this == SLOT_2 ? 1 : 0;
	}

	public static DialSource of(InteractionHand hand) {
		return hand == InteractionHand.OFF_HAND ? OFF_HAND : MAIN_HAND;
	}

	public static DialSource ofSlot(int slot) {
		return slot == 1 ? SLOT_2 : SLOT_1;
	}

	public InteractionHand hand() {
		return this == OFF_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
	}

	/** La pile à cet endroit (l'objet lui-même, pas une copie), ou EMPTY. */
	public ItemStack stack(Player p) {
		return switch (this) {
			case MAIN_HAND -> p.getMainHandItem();
			case OFF_HAND -> p.getOffhandItem();
			case SLOT_1, SLOT_2 -> DialGear.slots(p).get(slot());
		};
	}

	public static DialSource byId(int i) {
		DialSource[] v = values();
		return i >= 0 && i < v.length ? v[i] : MAIN_HAND;
	}
}
