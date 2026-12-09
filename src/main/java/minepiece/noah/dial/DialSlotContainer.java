package minepiece.noah.dial;

import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Vue « conteneur » des deux emplacements de Dial d'un joueur, côté serveur : chaque lecture et écriture passe par
 * l'équipement attaché au joueur (DialGear.SLOTS), sauvegardé et synchronisé. Un Dial retiré est rendu tel quel (même
 * objet : énergie, recharge, usure, enregistrements).
 */
final class DialSlotContainer implements Container {
	private final Player player;

	DialSlotContainer(Player player) {
		this.player = player;
	}

	@Override
	public int getContainerSize() {
		return DialGear.SLOT_COUNT;
	}

	@Override
	public boolean isEmpty() {
		return DialGear.slots(player).count() == 0;
	}

	@Override
	public ItemStack getItem(int slot) {
		return DialGear.slots(player).get(slot);
	}

	@Override
	public ItemStack removeItem(int slot, int count) {
		ItemStack stack = getItem(slot);
		if (stack.isEmpty() || count <= 0) {
			return ItemStack.EMPTY;
		}
		if (count >= stack.getCount()) {
			DialGear.setSlots(player, DialGear.slots(player).with(slot, ItemStack.EMPTY));
			return stack;
		}
		ItemStack part = stack.split(count);
		setChanged();
		return part;
	}

	@Override
	public ItemStack removeItemNoUpdate(int slot) {
		ItemStack stack = getItem(slot);
		if (!stack.isEmpty()) {
			DialGear.setSlots(player, DialGear.slots(player).with(slot, ItemStack.EMPTY));
		}
		return stack;
	}

	@Override
	public void setItem(int slot, ItemStack stack) {
		DialGear.setSlots(player, DialGear.slots(player).with(slot, stack == null || stack.isEmpty() ? ItemStack.EMPTY : stack));
	}

	@Override
	public int getMaxStackSize() {
		return 1;
	}

	@Override
	public void setChanged() {
		DialGear.resync(player);
	}

	@Override
	public boolean stillValid(Player p) {
		return p == player && p.isAlive();
	}

	/** Jamais vidé d'un coup : ce n'est pas un conteneur temporaire. */
	@Override
	public void clearContent() {
	}
}
