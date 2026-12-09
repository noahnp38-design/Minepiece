package minepiece.noah.network;

import java.util.ArrayList;
import java.util.List;

import io.netty.handler.codec.DecoderException;
import minepiece.noah.MinePiece;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;

/**
 * Serveur -> client : effet de la découpe de l'Ope Ope no Mi (rendu par client/ope/OpeFx) : la lame part de la main du
 * lanceur (owner ; x, y, z = main) et balaie la surface jusqu'aux points ends (bout de la coupe, dans l'ordre du tracé).
 */
public record OpeSliceFxPayload(int owner, double x, double y, double z, List<Vec3> ends) implements CustomPacketPayload {
	/** Points envoyés au plus. */
	public static final int MAX = 200;

	public static final Type<OpeSliceFxPayload> TYPE = new Type<>(MinePiece.id("ope_slice_fx"));

	public static final StreamCodec<RegistryFriendlyByteBuf, OpeSliceFxPayload> CODEC = new StreamCodec<>() {
		@Override
		public OpeSliceFxPayload decode(RegistryFriendlyByteBuf buf) {
			int owner = buf.readVarInt();
			double x = buf.readDouble(), y = buf.readDouble(), z = buf.readDouble();
			int n = buf.readVarInt();
			if (n < 0 || n > MAX) {
				throw new DecoderException("ope_slice_fx : " + n + " points");
			}
			List<Vec3> ends = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				ends.add(new Vec3(x + buf.readFloat(), y + buf.readFloat(), z + buf.readFloat()));
			}
			return new OpeSliceFxPayload(owner, x, y, z, ends);
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, OpeSliceFxPayload p) {
			buf.writeVarInt(p.owner());
			buf.writeDouble(p.x());
			buf.writeDouble(p.y());
			buf.writeDouble(p.z());
			int n = Math.min(p.ends().size(), MAX);
			buf.writeVarInt(n);
			for (int i = 0; i < n; i++) {
				Vec3 e = p.ends().get(i);
				buf.writeFloat((float) (e.x - p.x()));
				buf.writeFloat((float) (e.y - p.y()));
				buf.writeFloat((float) (e.z - p.z()));
			}
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
