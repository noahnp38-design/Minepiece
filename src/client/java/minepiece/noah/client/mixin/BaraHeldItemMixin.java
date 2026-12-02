package minepiece.noah.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import minepiece.noah.client.bara.BaraAnim;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Bara Bara no Mi, Poing fusée avec une arme en main : l'arme part avec le bras (elle suit déjà le vrai bras du modèle) ;
 * pendant le vol, la lame pivote dans l'axe du bras, pointe en avant, comme un coup d'estoc.
 */
@Mixin(ItemInHandLayer.class)
public abstract class BaraHeldItemMixin {
	@Inject(method = "submitArmWithItem(Lnet/minecraft/client/renderer/entity/state/ArmedEntityRenderState;Lnet/minecraft/client/renderer/item/ItemStackRenderState;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
	private void minepiece$baraThrust(ArmedEntityRenderState state, ItemStackRenderState item, ItemStack stack, HumanoidArm arm,
			PoseStack poseStack, SubmitNodeCollector collector, int light, CallbackInfo ci) {
		if (arm != HumanoidArm.RIGHT || !(state instanceof AvatarRenderState avatar)) {
			return;
		}
		BaraAnim.View v = avatar.getData(BaraAnim.KEY);
		float k = v == null ? 0.0F : BaraAnim.thrust(v);
		if (k > 0.0F) {
			poseStack.rotateDegrees(Axis.XP, -90.0F * k);
		}
	}
}
