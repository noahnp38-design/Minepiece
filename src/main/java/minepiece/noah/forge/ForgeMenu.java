package minepiece.noah.forge;

import minepiece.noah.block.ModBlocks;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.LevelEvent;

/**
 * Fenêtre de la forge à sabre : nom en haut, puis trois cases (manche à gauche, garde au milieu, lame à droite) et le
 * sabre forgé en dessous. Prendre le sabre consomme une pièce de chaque case. Tout est décidé côté serveur : le client
 * n'envoie que le nom (ForgeNamePayload).
 */
public class ForgeMenu extends AbstractContainerMenu {
	public static final int SLOT_MANCHE = 0, SLOT_GARDE = 1, SLOT_LAME = 2, SLOT_RESULT = 3;
	/** Positions des cases dans la fenêtre (ForgeScreen dessine les cadres aux mêmes endroits). */
	public static final int[][] SLOT_POS = {{26, 46}, {80, 46}, {134, 46}, {80, 92}};
	public static final int INV_Y = 116;

	private final ContainerLevelAccess access;
	private final Container input = new SimpleContainer(3) {
		@Override
		public void setChanged() {
			super.setChanged();
			slotsChanged(this);
		}
	};
	private final ResultContainer result = new ResultContainer();
	private String name = "";

	/** Côté client (créé par le type de menu). */
	public ForgeMenu(int id, Inventory inv) {
		this(id, inv, ContainerLevelAccess.NULL);
	}

	public ForgeMenu(int id, Inventory inv, ContainerLevelAccess access) {
		super(SwordForge.MENU, id);
		this.access = access;
		ForgePartItem.Part[] parts = ForgePartItem.Part.values();
		for (int i = 0; i < 3; i++) {
			ForgePartItem.Part part = parts[i];
			addSlot(new Slot(input, i, SLOT_POS[i][0], SLOT_POS[i][1]) {
				@Override
				public boolean mayPlace(ItemStack stack) {
					return ForgePartItem.is(stack, part);
				}
			});
		}
		addSlot(new Slot(result, 0, SLOT_POS[3][0], SLOT_POS[3][1]) {
			@Override
			public boolean mayPlace(ItemStack stack) {
				return false;
			}

			@Override
			public void onTake(Player player, ItemStack stack) {
				for (int i = 0; i < 3; i++) {
					input.removeItem(i, 1);
				}
				access.execute((level, pos) -> level.levelEvent(LevelEvent.SOUND_ANVIL_USED, pos, 0));
				super.onTake(player, stack);
			}
		});
		addStandardInventorySlots(inv, 8, INV_Y);
	}

	public String getName() {
		return name;
	}

	/** Nom tapé par le joueur (nettoyé) : le sabre proposé est refait avec ce nom. */
	public void setName(String raw) {
		String clean = SwordForge.cleanName(raw);
		if (!clean.equals(name)) {
			name = clean;
			createResult();
		}
	}

	@Override
	public void slotsChanged(Container container) {
		super.slotsChanged(container);
		if (container == input) {
			createResult();
		}
	}

	private void createResult() {
		ForgeSword[] s = new ForgeSword[3];
		ForgePartItem.Part[] parts = ForgePartItem.Part.values();
		for (int i = 0; i < 3; i++) {
			ItemStack st = input.getItem(i);
			if (!(st.getItem() instanceof ForgePartItem p) || p.part != parts[i]) {
				result.setItem(0, ItemStack.EMPTY);
				broadcastChanges();
				return;
			}
			s[i] = p.sword;
		}
		result.setItem(0, SwordForge.forge(s[0], s[1], s[2], name));
		broadcastChanges();
	}

	@Override
	public void removed(Player player) {
		super.removed(player);
		access.execute((level, pos) -> clearContainer(player, input));
	}

	@Override
	public boolean stillValid(Player player) {
		return stillValid(access, player, ModBlocks.FORGE_DE_SABRE);
	}

	@Override
	public ItemStack quickMoveStack(Player player, int index) {
		Slot slot = slots.get(index);
		if (!slot.hasItem()) {
			return ItemStack.EMPTY;
		}
		ItemStack stack = slot.getItem();
		ItemStack copy = stack.copy();
		int invStart = 4, invEnd = slots.size();
		if (index == SLOT_RESULT) {
			if (!moveItemStackTo(stack, invStart, invEnd, true)) {
				return ItemStack.EMPTY;
			}
			slot.onQuickCraft(stack, copy);
		} else if (index < SLOT_RESULT) {
			if (!moveItemStackTo(stack, invStart, invEnd, false)) {
				return ItemStack.EMPTY;
			}
		} else if (stack.getItem() instanceof ForgePartItem p) {
			int target = p.part.ordinal();
			if (!moveItemStackTo(stack, target, target + 1, false)) {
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
		slot.onTake(player, stack);
		return copy;
	}
}
