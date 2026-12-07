package minepiece.noah.sword;

import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Vue « conteneur » des trois emplacements de sabre d'un joueur, côté serveur : chaque lecture et écriture passe par
 * l'équipement attaché au joueur (SwordData.SLOTS), qui est sauvegardé et synchronisé. Un sabre retiré entier est rendu
 * tel quel (le même objet, avec sa durabilité, ses enchantements, son nom et toutes ses données).
 */
final class SwordSlotContainer implements Container {
	private final Player player;

	SwordSlotContainer(Player player) {
		this.player = player;
	}

	@Override
	public int getContainerSize() {
		return SwordData.SLOT_COUNT;
	}

	@Override
	public boolean isEmpty() {
		return SwordGear.slots(player).count() == 0;
	}

	@Override
	public ItemStack getItem(int slot) {
		return SwordGear.slots(player).get(slot);
	}

	@Override
	public ItemStack removeItem(int slot, int count) {
		ItemStack stack = getItem(slot);
		if (stack.isEmpty() || count <= 0) return ItemStack.EMPTY;
		if (count >= stack.getCount()) {
			SwordGear.setSlots(player, SwordGear.slots(player).with(slot, ItemStack.EMPTY));
			return stack;   // l'objet lui-même, pas une copie
		}
		ItemStack part = stack.split(count);
		setChanged();
		return part;
	}

	@Override
	public ItemStack removeItemNoUpdate(int slot) {
		ItemStack stack = getItem(slot);
		if (!stack.isEmpty()) SwordGear.setSlots(player, SwordGear.slots(player).with(slot, ItemStack.EMPTY));
		return stack;
	}

	@Override
	public void setItem(int slot, ItemStack stack) {
		SwordGear.setSlots(player, SwordGear.slots(player).with(slot, stack == null || stack.isEmpty() ? ItemStack.EMPTY : stack));
	}

	@Override
	public int getMaxStackSize() {
		return 1;
	}

	@Override
	public void setChanged() {
		SwordGear.resync(player);
	}

	@Override
	public boolean stillValid(Player p) {
		return p == player && p.isAlive();
	}

	/** Jamais vidé d'un coup : ce n'est pas un conteneur temporaire (les sabres ne doivent pas disparaître). */
	@Override
	public void clearContent() {
	}
}
