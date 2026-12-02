package minepiece.noah.test.mixin;

import minepiece.noah.test.SoundLog;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Tournage : note chaque son demandé par le jeu (le moteur audio est absent dans le conteneur, rien n'est joué). */
@Mixin(SoundManager.class)
public abstract class TestSoundMixin {
	@Inject(method = "play", at = @At("HEAD"))
	private void minepieceTest$log(SoundInstance sound, CallbackInfoReturnable<SoundEngine.PlayResult> cir) {
		if (!SoundLog.active) {
			return;
		}
		try {
			sound.getOrResolve((SoundManager) (Object) this);
			Sound s = sound.getSound();
			if (s == null || s == SoundManager.EMPTY_SOUND || s == SoundManager.INTENTIONALLY_EMPTY_SOUND) {
				return;
			}
			SoundLog.add(sound.getIdentifier().toString(), s.getPath().toString(), sound.getVolume(), sound.getPitch(), sound.getX(), sound.getY(),
					sound.getZ(), sound.isRelative(), sound.getAttenuation() == SoundInstance.Attenuation.LINEAR, sound.isLooping());
		} catch (RuntimeException e) {
			// un son mal formé ne doit pas casser le tournage
		}
	}
}
