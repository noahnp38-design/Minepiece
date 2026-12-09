package minepiece.noah.client.dial.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import minepiece.noah.dial.DialCombat;
import minepiece.noah.dial.DialGear;
import minepiece.noah.dial.DialSource;
import net.minecraft.client.player.FirstPersonHandsAndItems;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Vue à la 1re personne : un Dial utilisé depuis un emplacement (touche Y / I) apparaît dans la main principale le
 * temps de l'action (le vrai objet reste dans son emplacement).
 */
@Mixin(value = FirstPersonHandsAndItems.class, priority = 1100)
public abstract class DialFirstPersonMixin {
	@ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/player/LocalPlayer;getMainHandItem()Lnet/minecraft/world/item/ItemStack;"))
	private ItemStack minepiece$dialMain(ItemStack original, LocalPlayer player) {
		DialGear.Action a = DialGear.action(player);
		if (a == null) {
			return original;
		}
		DialSource src = a.dialSource();
		if (src == null || !src.isSlot()) {
			return original;
		}
		ItemStack dial = DialGear.slots(player).get(src.slot());
		return dial.isEmpty() || DialCombat.arm(player, src) != player.getMainArm() ? original : dial;
	}
}
