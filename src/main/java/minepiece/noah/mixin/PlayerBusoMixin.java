package minepiece.noah.mixin;

import minepiece.noah.haki.Busoshoku;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Haki de l'Armement : repère les vrais coups au corps à corps (Player.attack) pour ne renforcer que les coups de poing,
 * pas les techniques des fruits qui utilisent aussi des dégâts « d'attaque du joueur » ; puis, une fois le coup porté
 * (attackVisualEffects, appelé seulement si la cible a été touchée), les effets d'impact et le coup critique.
 */
@Mixin(Player.class)
public abstract class PlayerBusoMixin {
	@Inject(method = "attack(Lnet/minecraft/world/entity/Entity;)V", at = @At("HEAD"))
	private void minepiece$busoPunchStart(Entity target, CallbackInfo ci) {
		Busoshoku.beginPunch((Player) (Object) this, target);
	}

	@Inject(method = "attack(Lnet/minecraft/world/entity/Entity;)V", at = @At("RETURN"))
	private void minepiece$busoPunchEnd(Entity target, CallbackInfo ci) {
		Busoshoku.endPunch((Player) (Object) this);
	}

	@Inject(method = "attackVisualEffects(Lnet/minecraft/world/entity/Entity;ZZZZF)V", at = @At("HEAD"))
	private void minepiece$busoPunchLanded(Entity target, boolean crit, boolean sweep, boolean strong, boolean knockback,
			float magic, CallbackInfo ci) {
		Busoshoku.punchLanded((Player) (Object) this, target, crit, strong);
	}
}
