package minepiece.noah.mixin;

import minepiece.noah.dial.DialCharge;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tone Dial : tous les sons joués par le serveur passent par ici ; ceux qu'un Tone Dial écoute sont enregistrés. */
@Mixin(ServerLevel.class)
public abstract class DialToneMixin {
	@Inject(method = "playSeededSound(Lnet/minecraft/world/entity/Entity;DDDLnet/minecraft/core/Holder;Lnet/minecraft/sounds/SoundSource;FFJ)V",
			at = @At("HEAD"))
	private void minepiece$toneAt(Entity except, double x, double y, double z, Holder<SoundEvent> sound, SoundSource source, float volume,
			float pitch, long seed, CallbackInfo ci) {
		DialCharge.heard((ServerLevel) (Object) this, x, y, z, sound, volume, pitch);
	}

	@Inject(method = "playSeededSound(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/core/Holder;Lnet/minecraft/sounds/SoundSource;FFJ)V",
			at = @At("HEAD"))
	private void minepiece$toneOn(Entity except, Entity from, Holder<SoundEvent> sound, SoundSource source, float volume, float pitch,
			long seed, CallbackInfo ci) {
		DialCharge.heard((ServerLevel) (Object) this, from.getX(), from.getY(), from.getZ(), sound, volume, pitch);
	}
}
