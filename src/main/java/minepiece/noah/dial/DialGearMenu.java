package minepiece.noah.dial;

import minepiece.noah.MinePiece;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Fenêtre d'équipement des Dials (bouton « Dials » de l'inventaire) : deux emplacements (touches Y et I par défaut)
 * au-dessus de l'inventaire. Les emplacements contiennent les VRAIS objets (lus et écrits dans l'équipement du joueur) :
 * aucune copie, aucune duplication ; un Dial qui agit ne peut pas être retiré.
 * Boutons (clickMenuButton) : 0..1 retirer l'emplacement vers l'inventaire.
 */
public class DialGearMenu extends AbstractContainerMenu {
	public static final MenuType<DialGearMenu> TYPE = Registry.register(BuiltInRegistries.MENU, MinePiece.id("dial_gear"),
			new MenuType<>(DialGearMenu::new, FeatureFlags.VANILLA_SET));

	/** Positions des deux emplacements (DialGearScreen dessine les cadres aux mêmes endroits). */
	public static final int[][] SLOT_POS = {{62, 31}, {98, 31}};
	public static final int INV_X = 8, INV_Y = 84;

	private final Player player;

	public DialGearMenu(int id, Inventory inv) {
		this(id, inv, inv.player, new SimpleContainer(DialGear.SLOT_COUNT));
	}

	public DialGearMenu(int id, Inventory inv, Player player) {
		this(id, inv, player, new DialSlotContainer(player));
	}

	private DialGearMenu(int id, Inventory inv, Player player, Container gear) {
		super(TYPE, id);
		this.player = player;
		for (int i = 0; i < DialGear.SLOT_COUNT; i++) {
			addSlot(new GearSlot(gear, i, SLOT_POS[i][0], SLOT_POS[i][1]));
		}
		addStandardInventorySlots(inv, INV_X, INV_Y);
	}

	private final class GearSlot extends Slot {
		GearSlot(Container container, int index, int x, int y) {
			super(container, index, x, y);
		}

		@Override
		public boolean mayPlace(ItemStack stack) {
			return DialGear.canEquip(stack) && !DialRuntime.busyWith(player, DialSource.ofSlot(getContainerSlot()));
		}

		@Override
		public boolean mayPickup(Player p) {
			return !DialRuntime.busyWith(player, DialSource.ofSlot(getContainerSlot()));
		}

		@Override
		public int getMaxStackSize() {
			return 1;
		}
	}

	@Override
	public boolean clickMenuButton(Player p, int id) {
		if (p instanceof ServerPlayer sp && id >= 0 && id < DialGear.SLOT_COUNT) {
			boolean ok = DialGear.unequipToInventory(sp, id);
			broadcastChanges();
			return ok;
		}
		return false;
	}

	@Override
	public boolean stillValid(Player p) {
		return p.isAlive();
	}

	@Override
	public ItemStack quickMoveStack(Player p, int index) {
		Slot slot = slots.get(index);
		if (!slot.hasItem() || !slot.mayPickup(p)) {
			return ItemStack.EMPTY;
		}
		ItemStack stack = slot.getItem();
		ItemStack copy = stack.copy();
		int invStart = DialGear.SLOT_COUNT, invEnd = slots.size();
		if (index < DialGear.SLOT_COUNT) {
			if (!moveItemStackTo(stack, invStart, invEnd, true)) {
				return ItemStack.EMPTY;
			}
		} else if (DialGear.canEquip(stack)) {
			if (!moveItemStackTo(stack, 0, DialGear.SLOT_COUNT, false)) {
				return ItemStack.EMPTY;
			}
		} else {
			return ItemStack.EMPTY;
		}
		if (stack.isEmpty()) {
			slot.setByPlayer(ItemStack.EMPTY);
		} else {
			slot.setChanged();
		}
		if (stack.getCount() == copy.getCount()) {
			return ItemStack.EMPTY;
		}
		slot.onTake(p, stack);
		return copy;
	}
}
