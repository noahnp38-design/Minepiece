package minepiece.noah.client.mixin;

import minepiece.noah.client.blackleg.BlackLegAnimator;
import minepiece.noah.client.blackleg.BlackLegClient;
import minepiece.noah.client.blackleg.BlackLegRig;
import net.minecraft.client.entity.ClientAvatarEntity;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Jambe Noire : pose du corps du style (garde, déplacements, techniques) et chaleur de la jambe posées dans l'état de rendu
 * du joueur (après les autres extractions, d'où la priorité). Pendant une technique, le corps fait face à la cible.
 * Quand le corps du style est dessiné, l'équipement porté (armure, objets, cape, élytres) n'est pas dessiné : il suivrait
 * le modèle vanilla et flotterait à côté du corps animé.
 */
@Mixin(value = AvatarRenderer.class, priority = 1600)
public abstract class BlackLegAvatarMixin<AvatarlikeEntity extends Avatar & ClientAvatarEntity> {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
			at = @At("RETURN"))
	private void minepiece$blackLegExtract(AvatarlikeEntity entity, AvatarRenderState state, float partialTicks, CallbackInfo ci) {
		BlackLegRig.Pose pose = BlackLegAnimator.pose(entity, partialTicks);
		float heat = BlackLegAnimator.heat(entity, partialTicks);
		if (pose == null && heat <= 0.0F) {
			state.setData(BlackLegClient.KEY, null);
			return;
		}
		float lookYaw = 0.0F, lookPitch = 0.0F;
		BlackLegRig.Pose copy = null;
		if (pose != null) {
			copy = new BlackLegRig.Pose(pose.bones());
			copy.copy(pose);
			BlackLegAnimator.Action action = BlackLegAnimator.action(entity);
			boolean kick = action != null && BlackLegAnimator.basicKick(action.name);
			if (action != null && !kick) {
				state.bodyRot = BlackLegAnimator.bodyYaw(entity, partialTicks);
				state.yRot = 0.0F;
				state.xRot = 0.0F;
			} else {
				// coup de pied simple : le regard reste libre ; sinon il revient en douceur après une technique
				float w = kick ? 1.0F : 1.0F - BlackLegAnimator.actionWeight(entity);
				lookYaw = Mth.clamp(state.yRot, -70.0F, 70.0F) * Mth.DEG_TO_RAD * w;
				lookPitch = Mth.clamp(state.xRot, -60.0F, 60.0F) * Mth.DEG_TO_RAD * w;
				if (!kick && state.swingAnimation > 0.0F) {
					// casser un bloc, frapper avec la main : c'est le bras qui bouge, comme dans Minecraft
					boolean main = state.currentSwing == null || state.currentSwing.hand() == InteractionHand.MAIN_HAND;
					HumanoidArm arm = main ? state.mainArm : state.mainArm.getOpposite();
					BlackLegAnimator.armSwing(copy, arm == HumanoidArm.RIGHT, state.swingAnimation, state.xRot * Mth.DEG_TO_RAD);
				}
			}
			state.headEquipment = ItemStack.EMPTY;
			state.chestEquipment = ItemStack.EMPTY;
			state.legsEquipment = ItemStack.EMPTY;
			state.feetEquipment = ItemStack.EMPTY;
			state.rightHandItemState.clear();
			state.leftHandItemState.clear();
			state.headItem.clear();
			state.heldOnHead.clear();
			state.wornHeadType = null;
			state.showCape = false;
			state.parrotOnLeftShoulder = null;
			state.parrotOnRightShoulder = null;
			state.arrowCount = 0;
			state.stingerCount = 0;
		}
		state.setData(BlackLegClient.KEY, new BlackLegClient.View(copy, state.skin.model() == PlayerModelType.SLIM, heat, lookYaw, lookPitch));
	}
}
