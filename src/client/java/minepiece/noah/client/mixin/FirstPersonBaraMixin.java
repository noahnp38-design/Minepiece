package minepiece.noah.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.client.bara.BaraFirstPerson;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Bara Bara no Mi, vue à la 1re personne : quand un bras se détache (Poing fusée, Rafale, Festival, Car, Tornade), il
 * glisse hors de l'écran, disparaît pendant son vol (son poing est visible dans le monde), puis revient se rattacher.
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class FirstPersonBaraMixin {
	@Unique
	private float minepiece$baraShift;

	@Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
	private void minepiece$baraArmStart(PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState handsState, float partialTicks,
			float pitch, InteractionHand hand, float swing, ItemStack stack, float equip, PoseStack poseStack,
			SubmitNodeCollector collector, int light, CallbackInfo ci) {
		this.minepiece$baraShift = 0.0F;
		float o = BaraFirstPerson.offset(hand, partialTicks);
		if (o < 0.0F) {
			ci.cancel();
		} else if (o > 0.0F) {
			this.minepiece$baraShift = o;
			poseStack.translate(0.0F, -0.15F * o, -o);
		}
	}

	@Inject(method = "submitArmWithItem", at = @At("RETURN"))
	private void minepiece$baraArmEnd(PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState handsState, float partialTicks,
			float pitch, InteractionHand hand, float swing, ItemStack stack, float equip, PoseStack poseStack,
			SubmitNodeCollector collector, int light, CallbackInfo ci) {
		float o = this.minepiece$baraShift;
		if (o > 0.0F) {
			poseStack.translate(0.0F, 0.15F * o, o);
			this.minepiece$baraShift = 0.0F;
		}
	}
}
