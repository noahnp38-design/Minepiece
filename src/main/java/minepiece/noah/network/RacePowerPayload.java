package minepiece.noah.network;

import minepiece.noah.MinePiece;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client -> serveur : touche de pouvoir de race (H). action : 0 = allumer / éteindre la flamme du Lunarien.
 * Le serveur vérifie la race et le délai entre deux bascules (RacePowers.toggleFlame).
 */
public record RacePowerPayload(int action) implements CustomPacketPayload {
	public static final int FLAME = 0;

	public static final Type<RacePowerPayload> TYPE = new Type<>(MinePiece.id("race_power"));
	public static final StreamCodec<RegistryFriendlyByteBuf, RacePowerPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, RacePowerPayload::action,
			RacePowerPayload::new
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
