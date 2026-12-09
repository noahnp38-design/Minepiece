package minepiece.noah.dial;

import com.mojang.serialization.Codec;
import minepiece.noah.MinePiece;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

/** Composants d'objet des Dials (sauvegardés avec l'objet et synchronisés aux clients). */
public final class DialComponents {
	private DialComponents() {}

	/** Énergie, recharge, usure, mode et état visuel. */
	public static final DataComponentType<DialData> DIAL = register("dial", DialData.CODEC, DialData.STREAM_CODEC);
	/** Enregistrement du Tone Dial. */
	public static final DataComponentType<DialRecords.Tone> TONE = register("dial_tone", DialRecords.Tone.CODEC, DialRecords.Tone.STREAM_CODEC);
	/** Album du Vision Dial. */
	public static final DataComponentType<DialRecords.Vision> VISION = register("dial_vision", DialRecords.Vision.CODEC,
			DialRecords.Vision.STREAM_CODEC);

	private static <T> DataComponentType<T> register(String name, Codec<T> codec, StreamCodec<? super RegistryFriendlyByteBuf, T> stream) {
		return Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, MinePiece.id(name),
				DataComponentType.<T>builder().persistent(codec).networkSynchronized(stream).build());
	}

	public static void init() {}
}
