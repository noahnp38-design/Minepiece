package minepiece.noah.forge;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Pièce de sabre à poser dans la forge : un manche, une garde ou une lame, prise sur l'un des sabres de {@link ForgeSword}. */
public class ForgePartItem extends Item {
	public enum Part { MANCHE, GARDE, LAME }

	public final ForgeSword sword;
	public final Part part;

	public ForgePartItem(Properties props, ForgeSword sword, Part part) {
		super(props);
		this.sword = sword;
		this.part = part;
	}

	public static boolean is(ItemStack stack, Part part) {
		return stack.getItem() instanceof ForgePartItem p && p.part == part;
	}
}
