package minepiece.noah.client.mixin;

import minepiece.noah.ability.neko.NekoAbilities;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Neko Neko no Mi : pendant une métamorphose, le joueur est presque immobilisé par un modificateur de vitesse
 * (NekoAbilities.ID_SLOW, -85 %), et ralenti pendant les techniques (NekoAttacks.ID_ATTACK_SLOW). Sans ceci, le jeu resserrerait son champ de vision (comme sous Lenteur : image zoomée
 * presque x2 pendant 1,5 s). Ici le champ de vision est recalculé comme si ce seul modificateur n'existait pas.
 * (Injection en sortie plutôt qu'une redirection : MochiFovMixin redirige déjà la lecture de la vitesse.)
 */
@Mixin(AbstractClientPlayer.class)
public abstract class NekoFovMixin {
	@Inject(method = "getFieldOfViewModifier(ZF)F", at = @At("RETURN"), cancellable = true)
	private void minepiece$nekoTransformFov(boolean firstPerson, float effectScale, CallbackInfoReturnable<Float> cir) {
		if (effectScale <= 1.0E-4F) {
			return;
		}
		AbstractClientPlayer self = (AbstractClientPlayer) (Object) this;
		if (firstPerson && self.isScoping()) {
			return;    // longue-vue : valeur fixe du jeu
		}
		AttributeInstance speed = self.getAttribute(Attributes.MOVEMENT_SPEED);
		AttributeModifier slow = speed == null ? null : speed.getModifier(NekoAbilities.ID_SLOW);
		AttributeModifier attack = speed == null ? null : speed.getModifier(minepiece.noah.ability.neko.NekoAttacks.ID_ATTACK_SLOW);
		float walk = self.getAbilities().getWalkingSpeed();
		if ((slow == null && attack == null) || walk == 0.0F) {
			return;
		}
		// les deux ralentissements (métamorphose, technique) multiplient la vitesse totale
		double factor = (slow == null ? 1.0 : Math.max(0.05, 1.0 + slow.amount())) * (attack == null ? 1.0 : Math.max(0.05, 1.0 + attack.amount()));
		double v = speed.getValue(), free = v / factor;
		if (!Double.isFinite(v)) {
			return;
		}
		// le jeu a compté (vitesse / marche + 1) / 2 : on y remet la vitesse sans le ralentissement
		float f = 1.0F + (cir.getReturnValue() - 1.0F) / effectScale;
		f *= (float) ((free / walk + 1.0) / (v / walk + 1.0));
		cir.setReturnValue(Mth.lerp(effectScale, 1.0F, f));
	}
}
