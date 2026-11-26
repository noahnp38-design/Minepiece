package minepiece.noah.network;

import minepiece.noah.MinePiece;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Serveur -> client : impact d'un coup de poing durci par le Haki de l'Armement (effets visuels côté client).
 * (x, y, z) point d'impact, (dx, dy, dz) direction du coup, flags : {@link #CRIT}, {@link #STRONG} ;
 * shake : secousse de caméra à jouer (0 = aucune ; seulement pour l'attaquant, sur un coup critique).
 */
public record BusoImpactPayload(float x, float y, float z, float dx, float dy, float dz, int flags, int shake)
		implements CustomPacketPayload {
	public static final int CRIT = 1;
	public static final int STRONG = 2;

	public static final Type<BusoImpactPayload> TYPE = new Type<>(MinePiece.id("buso_impact"));
	public static final StreamCodec<RegistryFriendlyByteBuf, BusoImpactPayload> CODEC = StreamCodec.of(
			(buf, p) -> {
				buf.writeFloat(p.x);
				buf.writeFloat(p.y);
				buf.writeFloat(p.z);
				buf.writeFloat(p.dx);
				buf.writeFloat(p.dy);
				buf.writeFloat(p.dz);
				buf.writeByte(p.flags);
				buf.writeByte(p.shake);
			},
			buf -> new BusoImpactPayload(buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
					buf.readFloat(), buf.readByte(), buf.readByte()));

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
