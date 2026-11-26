package minepiece.noah.network;

import io.netty.buffer.ByteBuf;
import minepiece.noah.MinePiece;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client -> serveur : placer des points dans une stat (0 HP, 1 Épée, 2 Pistolet, 3 Fruit, 4 Mêlée). Le serveur revérifie tout. */
public record StatAllocatePayload(int stat, int amount) implements CustomPacketPayload {
	public static final Type<StatAllocatePayload> TYPE = new Type<>(MinePiece.id("stat_allocate"));
	public static final StreamCodec<ByteBuf, StatAllocatePayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, StatAllocatePayload::stat,
			ByteBufCodecs.VAR_INT, StatAllocatePayload::amount,
			StatAllocatePayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
