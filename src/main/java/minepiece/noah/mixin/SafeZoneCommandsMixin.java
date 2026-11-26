package minepiece.noah.mixin;

import com.mojang.brigadier.ParseResults;
import minepiece.noah.world.village.SafeZone;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Les commandes (/fill, /setblock, /clone...) peuvent modifier le village malgré la zone sûre. */
@Mixin(Commands.class)
public abstract class SafeZoneCommandsMixin {
	@Inject(method = "performCommand", at = @At("HEAD"))
	private void minepiece$safeZoneBypassStart(ParseResults<CommandSourceStack> command, String commandString, CallbackInfo ci) {
		SafeZone.beginBypass();
	}

	@Inject(method = "performCommand", at = @At("RETURN"))
	private void minepiece$safeZoneBypassEnd(ParseResults<CommandSourceStack> command, String commandString, CallbackInfo ci) {
		SafeZone.endBypass();
	}
}
