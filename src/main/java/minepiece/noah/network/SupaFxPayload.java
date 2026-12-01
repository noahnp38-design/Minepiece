package minepiece.noah.network;

import minepiece.noah.MinePiece;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Serveur -> client : traits de coupe du Supa Supa no Mi (rendus côté client par client/supa/SupaFx). Le serveur décide
 * des dégâts et des blocs tranchés ; le client dessine les coupes.
 *
 * @param kind  type (constantes ci-dessous)
 * @param x     origine
 * @param dx    direction horizontale du regard du lanceur
 * @param a     portée (Sparkling Daisy) ou profondeur de la zone (Atomic Spar)
 * @param b     largeur (Atomic Spar)
 * @param flags bits : HAKI
 * @param seed  graine des formes
 */
public record SupaFxPayload(int kind, double x, double y, double z, float dx, float dz, float a, float b, int flags, int seed)
		implements CustomPacketPayload {
	/** X Sparkling Daisy : coupes rectilignes en éventail depuis le lanceur. */
	public static final int DAISY = 1;
	/** C Atomic Spar : grand X et quadrillage de coupes dans toute la zone devant le lanceur. */
	public static final int SPAR = 2;

	public static final int HAKI = 1;

	public static final Type<SupaFxPayload> TYPE = new Type<>(MinePiece.id("supa_fx"));

	public static final StreamCodec<RegistryFriendlyByteBuf, SupaFxPayload> CODEC = new StreamCodec<>() {
		@Override
		public SupaFxPayload decode(RegistryFriendlyByteBuf buf) {
			return new SupaFxPayload(buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(),
					buf.readFloat(), buf.readFloat(), buf.readVarInt(), buf.readInt());
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, SupaFxPayload p) {
			buf.writeVarInt(p.kind());
			buf.writeDouble(p.x());
			buf.writeDouble(p.y());
			buf.writeDouble(p.z());
			buf.writeFloat(p.dx());
			buf.writeFloat(p.dz());
			buf.writeFloat(p.a());
			buf.writeFloat(p.b());
			buf.writeVarInt(p.flags());
			buf.writeInt(p.seed());
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
