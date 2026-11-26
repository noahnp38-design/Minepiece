package minepiece.noah.network;

import minepiece.noah.MinePiece;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client -> serveur : le choix du menu de création de personnage (index des enums Race et Faction).
 * Le style de combat n'est plus choisi dans ce menu : le serveur lui donne une valeur par défaut (voir ModNetworking).
 */
public record SelectionPayload(int race, int faction) implements CustomPacketPayload {
	public static final Type<SelectionPayload> TYPE = new Type<>(MinePiece.id("selection"));
	public static final StreamCodec<RegistryFriendlyByteBuf, SelectionPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, SelectionPayload::race,
			ByteBufCodecs.VAR_INT, SelectionPayload::faction,
			SelectionPayload::new
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
