package minepiece.noah.sword;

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
 * Fenêtre d'équipement des sabres (onglet « Sabres » de l'inventaire) : trois emplacements (principal, secondaire,
 * troisième) au-dessus de l'inventaire du joueur. Les emplacements contiennent les VRAIS objets (SwordSlotContainer
 * lit et écrit l'équipement du joueur) : les déplacements passent par la logique de cases de Minecraft, sans copie.
 *  - glisser un sabre, ou Maj + clic depuis l'inventaire : équipe dans la première case libre ;
 *  - Maj + clic sur un emplacement, ou bouton « retirer » : retour dans l'inventaire s'il reste une place ;
 *  - tout est verrouillé tant que les sabres ne sont pas rangés.
 * Boutons (clickMenuButton) : 0..2 retirer l'emplacement ; 10..12 choisir Ittoryu / Nitoryu / Santoryu ; 13 automatique.
 */
public class SwordGearMenu extends AbstractContainerMenu {
	public static final MenuType<SwordGearMenu> TYPE = Registry.register(BuiltInRegistries.MENU, MinePiece.id("sword_gear"),
			new MenuType<>(SwordGearMenu::new, FeatureFlags.VANILLA_SET));

	/** Positions des trois emplacements (SwordGearScreen dessine les cadres aux mêmes endroits). */
	public static final int[][] SLOT_POS = {{98, 24}, {98, 52}, {98, 80}};
	public static final int INV_X = 26, INV_Y = 124;
	public static final int BUTTON_UNEQUIP = 0, BUTTON_STYLE = 10, BUTTON_AUTO = 13;

	private final Player player;
	private final Container gear;

	/** Côté client (créé par le type de menu) : une copie affichée, remplie par la synchronisation des cases. */
	public SwordGearMenu(int id, Inventory inv) {
		this(id, inv, inv.player, new SimpleContainer(SwordData.SLOT_COUNT));
	}

	/** Côté serveur : les cases lisent et écrivent l'équipement du joueur. */
	public SwordGearMenu(int id, Inventory inv, Player player) {
		this(id, inv, player, new SwordSlotContainer(player));
	}

	private SwordGearMenu(int id, Inventory inv, Player player, Container gear) {
		super(TYPE, id);
		this.player = player;
		this.gear = gear;
		for (int i = 0; i < SwordData.SLOT_COUNT; i++) {
			addSlot(new GearSlot(gear, i, SLOT_POS[i][0], SLOT_POS[i][1]));
		}
		addStandardInventorySlots(inv, INV_X, INV_Y);
	}

	/** Emplacement de sabre : un seul sabre, du tag des sabres équipables, et seulement sabres rangés. */
	private final class GearSlot extends Slot {
		GearSlot(Container container, int index, int x, int y) {
			super(container, index, x, y);
		}

		@Override
		public boolean mayPlace(ItemStack stack) {
			return SwordGear.canEquip(stack) && !SwordGear.locked(player);
		}

		@Override
		public boolean mayPickup(Player p) {
			return !SwordGear.locked(player);
		}

		@Override
		public int getMaxStackSize() {
			return 1;
		}
	}

	@Override
	public boolean clickMenuButton(Player p, int id) {
		if (!(p instanceof ServerPlayer sp)) return false;
		if (id >= BUTTON_UNEQUIP && id < BUTTON_UNEQUIP + SwordData.SLOT_COUNT) {
			boolean ok = SwordGear.unequipToInventory(sp, id - BUTTON_UNEQUIP);
			broadcastChanges();
			return ok;
		}
		if (id >= BUTTON_STYLE && id < BUTTON_STYLE + SwordStyle.values().length) {
			SwordGear.selectStyle(sp, SwordStyle.byId(id - BUTTON_STYLE));
			return true;
		}
		if (id == BUTTON_AUTO) {
			SwordGear.selectStyle(sp, null);
			return true;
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
		int invStart = SwordData.SLOT_COUNT, invEnd = slots.size();
		if (index < SwordData.SLOT_COUNT) {
			// emplacement -> inventaire (rien ne bouge s'il est plein)
			if (!moveItemStackTo(stack, invStart, invEnd, true)) {
				return ItemStack.EMPTY;
			}
		} else if (SwordGear.canEquip(stack) && !SwordGear.locked(p)) {
			// inventaire -> premier emplacement libre
			if (!moveItemStackTo(stack, 0, SwordData.SLOT_COUNT, false)) {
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
