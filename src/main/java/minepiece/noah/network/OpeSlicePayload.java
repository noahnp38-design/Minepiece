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
 * Client -> serveur : découpe de l'Ope Ope no Mi (clic gauche maintenu avec une épée dans sa ROOM) ; dirs = directions du
 * regard notées pendant le tracé, dans l'ordre. Le serveur refait toutes les vérifications (OpeAbilities.slice).
 */
public record OpeSlicePayload(List<Vec3> dirs) implements CustomPacketPayload {
	/** Directions envoyées au plus. */
	public static final int MAX = 64;

	public static final Type<OpeSlicePayload> TYPE = new Type<>(MinePiece.id("ope_slice"));

	public static final StreamCodec<RegistryFriendlyByteBuf, OpeSlicePayload> CODEC = new StreamCodec<>() {
		@Override
		public OpeSlicePayload decode(RegistryFriendlyByteBuf buf) {
			int n = buf.readVarInt();
			if (n < 0 || n > MAX) {
				throw new DecoderException("ope_slice : " + n + " directions");
			}
			List<Vec3> dirs = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				dirs.add(new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat()));
			}
			return new OpeSlicePayload(dirs);
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, OpeSlicePayload p) {
			int n = Math.min(p.dirs().size(), MAX);
			buf.writeVarInt(n);
			for (int i = 0; i < n; i++) {
				Vec3 d = p.dirs().get(i);
				buf.writeFloat((float) d.x);
				buf.writeFloat((float) d.y);
				buf.writeFloat((float) d.z);
			}
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
