package minepiece.noah.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.ability.phoenix.PhoenixAnim;
import minepiece.noah.ability.phoenix.PhoenixState;
import minepiece.noah.data.ModAttachments;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Phénix, vue à la 1re personne : en forme hybride ou complète les bras humains n'existent plus (ce sont des ailes) ;
 * on ne dessine donc ni bras ni objet en main : le bec et les ailes ne masquent jamais la vue.
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class FirstPersonPhoenixMixin {
	@Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
	private void minepiece$phoenixHands(PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState handsState, float partialTicks,
			float pitch, InteractionHand hand, float swing, ItemStack stack, float equip, PoseStack poseStack,
			SubmitNodeCollector collector, int light, CallbackInfo ci) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		PhoenixState s = mc.player.getAttached(ModAttachments.PHOENIX);
		if (s == null) return;
		float now = mc.player.level().getGameTime() + partialTicks;
		// forme hybride ou phénix : les bras sont devenus des ailes, plus de mains humaines
		boolean winged = (s.form() != PhoenixAnim.HUMAN && PhoenixAnim.transition(s, now) > 0.25F)
				|| (s.form() == PhoenixAnim.HUMAN && s.prev() != PhoenixAnim.HUMAN && PhoenixAnim.transition(s, now) < 0.75F);
		if (winged) {
			ci.cancel();
		}
	}
}
