package minepiece.noah.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Un joueur invisible (Suke Suke no Mi) cache aussi son équipement : ici une couche de rendu (ItemInHandLayer). */
@Mixin(ItemInHandLayer.class)
public abstract class HideHandItemMixin {
	@Inject(method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/ArmedEntityRenderState;FF)V",
			at = @At("HEAD"), cancellable = true)
	private void minepiece$hideWhenInvisible(PoseStack poseStack, SubmitNodeCollector collector, int light, ArmedEntityRenderState state,
			float a, float b, CallbackInfo ci) {
		if (state instanceof AvatarRenderState && state.isInvisible) {
			ci.cancel();
		}
		// Ushi Ushi no Mi : à quatre pattes (Kirin Hōdai) ou en équilibre sur une main (Amane Dachi), les mains sont des sabots au sol
		if (state instanceof AvatarRenderState avatar) {
			minepiece.noah.client.render.GiraffeRenderData.View g = avatar.getData(minepiece.noah.client.render.GiraffeRenderData.VIEW);
			if (g != null && (g.vis().k4() > 0.2F || g.vis().kh() > 0.05F)) {
				ci.cancel();
			}
		}
	}

	/** Buzz Cut Mochi : le bras droit est devenu du mochi, l'objet tenu dans cette main n'est plus dessiné. */
	@Inject(method = "submitArmWithItem(Lnet/minecraft/client/renderer/entity/state/ArmedEntityRenderState;Lnet/minecraft/client/renderer/item/ItemStackRenderState;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V",
			at = @At("HEAD"), cancellable = true)
	private void minepiece$hideMochiArmItem(ArmedEntityRenderState state, net.minecraft.client.renderer.item.ItemStackRenderState item,
			net.minecraft.world.item.ItemStack stack, net.minecraft.world.entity.HumanoidArm arm, PoseStack poseStack, SubmitNodeCollector collector,
			int light, CallbackInfo ci) {
		if (arm == net.minecraft.world.entity.HumanoidArm.RIGHT && state instanceof AvatarRenderState avatar) {
			minepiece.noah.client.mochi.MochiAnim.View v = avatar.getData(minepiece.noah.client.mochi.MochiAnim.KEY);
			if (v != null && v.buzz() != null && v.buzz().hideArm()) {
				ci.cancel();
			}
		}	}
}
