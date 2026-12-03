package minepiece.noah.client.mixin;

import minepiece.noah.client.gomu.GomuFx;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Gomu Gomu no Mi : pendant le passage en Gear Second (2 s, accroupi, il pompe), le joueur reste sur place : ses touches
 * de déplacement, de saut et de course sont ignorées. (Sans effet de lenteur : le champ de vision ne bouge pas.)
 */
@Mixin(KeyboardInput.class)
public abstract class GomuInputMixin extends ClientInput {
	@Inject(method = "tick", at = @At("TAIL"))
	private void minepiece$gearSecondRoot(CallbackInfo ci) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null && GomuFx.secondTime(mc.player, 0) >= 0) {
			this.keyPresses = Input.EMPTY;
			this.moveVector = Vec2.ZERO;
		}
	}
}
