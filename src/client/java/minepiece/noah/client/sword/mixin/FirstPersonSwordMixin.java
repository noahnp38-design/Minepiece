package minepiece.noah.client.sword.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import java.util.List;
import minepiece.noah.sword.SwordGear;
import net.minecraft.client.player.FirstPersonHandsAndItems;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Vue à la 1re personne : sabres sortis, la main droite montre le sabre principal et la main gauche le 2e (Nitoryu,
 * Santoryu), comme s'ils étaient tenus (les vrais objets restent dans les emplacements de sabre).
 */
@Mixin(FirstPersonHandsAndItems.class)
public abstract class FirstPersonSwordMixin {
	@ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/player/LocalPlayer;getMainHandItem()Lnet/minecraft/world/item/ItemStack;"))
	private ItemStack minepiece$drawnMain(ItemStack original, LocalPlayer player) {
		if (!original.isEmpty()) return original;
		List<ItemStack> drawn = SwordGear.drawnSwords(player);
		return drawn.isEmpty() ? original : drawn.get(0);
	}

	@ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/player/LocalPlayer;getOffhandItem()Lnet/minecraft/world/item/ItemStack;"))
	private ItemStack minepiece$drawnOff(ItemStack original, LocalPlayer player) {
		if (!original.isEmpty()) return original;
		List<ItemStack> drawn = SwordGear.drawnSwords(player);
		return drawn.size() < 2 ? original : drawn.get(1);
	}
}
