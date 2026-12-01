package minepiece.noah.client.mixin;

import minepiece.noah.ability.mochi.MochiAbilities;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Mochi Mochi no Mi : pendant Buzz Cut et la Fusillade, le lanceur est planté au sol par un modificateur de vitesse
 * (MochiAbilities.anchor). Sans ceci, le jeu resserrerait son champ de vision (comme sous Lenteur) pendant toute la
 * technique : ici la vitesse prise en compte pour le champ de vision ignore ce seul modificateur.
 */
@Mixin(AbstractClientPlayer.class)
public abstract class MochiFovMixin {
	@Redirect(method = "getFieldOfViewModifier(ZF)F",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/AbstractClientPlayer;getAttributeValue(Lnet/minecraft/core/Holder;)D"))
	private double minepiece$mochiAnchorFov(AbstractClientPlayer self, Holder<Attribute> attribute) {
		if (attribute == Attributes.MOVEMENT_SPEED) {
			AttributeInstance speed = self.getAttribute(Attributes.MOVEMENT_SPEED);
			if (speed != null && speed.getModifier(MochiAbilities.ANCHOR_ID) != null) {
				return speed.getBaseValue();
			}
		}
		return self.getAttributeValue(attribute);
	}
}
