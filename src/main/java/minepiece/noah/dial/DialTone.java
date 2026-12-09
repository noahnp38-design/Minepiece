package minepiece.noah.dial;

import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

/** Tone Dial : point d'entrée du mixin ToneListenMixin (sons diffusés par le serveur). */
public final class DialTone {
	private DialTone() {}

	public static void heard(ServerLevel level, Holder<SoundEvent> sound, SoundSource source, double x, double y, double z, float volume,
			float pitch) {
		if (!DialRuntime.anyRecording()) {
			return;
		}
		Identifier id = sound.unwrapKey().map(ResourceKey::identifier).orElseGet(() -> sound.value().location());
		DialBehaviors.Tone.capture(level, id, source, x, y, z, volume, pitch);
	}
}
