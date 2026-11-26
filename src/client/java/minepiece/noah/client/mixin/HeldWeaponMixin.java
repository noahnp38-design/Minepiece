package minepiece.noah.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.client.render.HeldWeapons;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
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
 * ACE et le bisento tenus par un joueur en 3e personne : dessinés comme ceux de Roger et de Barbe Blanche (HeldWeapons)
 * au lieu du modèle d'objet. Les autres objets et la vue à la 1re personne ne changent pas.
 */
@Mixin(ItemInHandLayer.class)
public abstract class HeldWeaponMixin {
	@Inject(method = "submitArmWithItem(Lnet/minecraft/client/renderer/entity/state/ArmedEntityRenderState;Lnet/minecraft/client/renderer/item/ItemStackRenderState;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V",
			at = @At("HEAD"), cancellable = true)
	private void minepiece$heldWeapon(ArmedEntityRenderState state, ItemStackRenderState item, ItemStack stack, HumanoidArm arm,
			PoseStack poseStack, SubmitNodeCollector collector, int light, CallbackInfo ci) {
		if (!(state instanceof AvatarRenderState) || stack == null || !HeldWeapons.handles(stack)) return;
		if (!(((RenderLayer<?, ?>) (Object) this).getParentModel() instanceof HumanoidModel<?> model)) return;
		boolean left = arm == HumanoidArm.LEFT;
		HeldWeapons.submit(stack, poseStack, collector, light, left ? model.leftArm : model.rightArm, left,
				arm == state.mainArm ? state.swingAnimation : 0.0F, coat(state, stack));
		ci.cancel();
	}

	/** Recouvrement de Haki de l arme, d après le porteur retrouvé par son identifiant. */
	private static float coat(ArmedEntityRenderState state, ItemStack stack) {
		var level = net.minecraft.client.Minecraft.getInstance().level;
		if (level == null || !(state instanceof AvatarRenderState a)) return -1.0F;
		return level.getEntity(a.id) instanceof net.minecraft.world.entity.LivingEntity e
				? minepiece.noah.client.haki.buso.BusoCoatProperty.valueFor(e, stack) : -1.0F;
	}
}
