package minepiece.noah.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import minepiece.noah.sword.SwordGear;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Épéiste (minepiece.noah.sword) :
 *  - sabres dégainés et main droite vide : l'arme du coup normal est le VRAI sabre principal équipé (enchantements,
 *    effets, usure appliqués à cet objet ; ses attributs sont posés par SwordGear pendant qu'il est en main) ;
 *  - s'il se brise sur ce coup, Minecraft ne doit pas vider la main secondaire (il croit l'arme dans l'autre main) :
 *    SwordGear vide proprement l'emplacement ;
 *  - mort sans keepInventory : les sabres équipés tombent avec l'inventaire.
 */
@Mixin(Player.class)
public abstract class PlayerSwordMixin {
	@Inject(method = "getWeaponItem()Lnet/minecraft/world/item/ItemStack;", at = @At("HEAD"), cancellable = true)
	private void minepiece$drawnSword(CallbackInfoReturnable<ItemStack> cir) {
		Player self = (Player) (Object) this;
		if (self.getMainHandItem().isEmpty()) {
			ItemStack sword = SwordGear.drawnPrimary(self);
			if (!sword.isEmpty()) cir.setReturnValue(sword);
		}
	}

	@WrapWithCondition(method = "itemAttackInteraction(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/damagesource/DamageSource;Z)V",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;setItemInHand(Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/item/ItemStack;)V"))
	private boolean minepiece$keepHands(Player self, InteractionHand hand, ItemStack empty, @Local(argsOnly = true) ItemStack weapon) {
		return !SwordGear.isGearStack(self, weapon);
	}

	@Inject(method = "itemAttackInteraction(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/damagesource/DamageSource;Z)V",
			at = @At("RETURN"))
	private void minepiece$wearSync(Entity target, ItemStack weapon, DamageSource source, boolean hurt, CallbackInfo ci) {
		Player self = (Player) (Object) this;
		if (self instanceof ServerPlayer && SwordGear.isGearStack(self, weapon)) {
			SwordGear.resync(self);   // nouvelle durabilité vers les clients (fenêtre d'équipement, rendu)
		}
	}

	@Inject(method = "dropEquipment(Lnet/minecraft/server/level/ServerLevel;)V", at = @At("TAIL"))
	private void minepiece$dropSwords(ServerLevel level, CallbackInfo ci) {
		if ((Object) this instanceof ServerPlayer sp) {
			SwordGear.dropOnDeath(sp, level);
		}
	}
}
