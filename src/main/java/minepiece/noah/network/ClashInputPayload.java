package minepiece.noah.network;

import minepiece.noah.MinePiece;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client -> serveur : appui sur la touche de clash pendant le QTE. AUCUN horodatage ni résultat n'est envoyé : le serveur
 * date l'appui à son arrivée (moins le ping, plafonné) et juge lui-même. Impossible de tricher sur le timing.
 */
public record ClashInputPayload(int session) implements CustomPacketPayload {
	public static final Type<ClashInputPayload> TYPE = new Type<>(MinePiece.id("clash_input"));
	public static final StreamCodec<RegistryFriendlyByteBuf, ClashInputPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, ClashInputPayload::session,
			ClashInputPayload::new
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
