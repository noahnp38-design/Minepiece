package minepiece.noah.network;

import io.netty.buffer.ByteBuf;
import minepiece.noah.MinePiece;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client -> serveur : nom tapé dans la forge à sabre (le serveur le nettoie et le recoupe, voir SwordForge.cleanName). */
public record ForgeNamePayload(String name) implements CustomPacketPayload {
	public static final Type<ForgeNamePayload> TYPE = new Type<>(MinePiece.id("forge_name"));
	public static final StreamCodec<ByteBuf, ForgeNamePayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.stringUtf8(64), ForgeNamePayload::name,
			ForgeNamePayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
