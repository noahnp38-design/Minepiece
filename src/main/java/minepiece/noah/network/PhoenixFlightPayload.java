package minepiece.noah.network;

import minepiece.noah.MinePiece;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client -> serveur : le contrôleur de vol du phénix demande un mode de vol (PhoenixAnim.FLY_*, FLY_NONE = se poser).
 * Le serveur valide tout (forme, endurance, eau, malédiction) et synchronise le mode à tous les joueurs (animations).
 */
public record PhoenixFlightPayload(int mode) implements CustomPacketPayload {
	public static final Type<PhoenixFlightPayload> TYPE = new Type<>(MinePiece.id("phoenix_flight"));
	public static final StreamCodec<RegistryFriendlyByteBuf, PhoenixFlightPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, PhoenixFlightPayload::mode,
			PhoenixFlightPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
