package minepiece.noah.network;

import minepiece.noah.MinePiece;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Serveur -> client : un éclair du Haki des Rois à dessiner (voir client/haki/HakiLightning). Le serveur ne crée aucune
 * entité : il donne seulement les deux bouts, et chaque client construit le même tracé à partir de la graine.
 * (x, y, z) départ ; (dx, dy, dz) vecteur jusqu'à l'arrivée ; width : largeur du trait (blocs) ; life : durée (ticks) ;
 * forks : nombre de ramifications ; seed : graine du tracé (zigzags, ramifications).
 */
public record HakiBoltPayload(double x, double y, double z, float dx, float dy, float dz, float width, int life, int forks, int seed)
		implements CustomPacketPayload {
	public static final Type<HakiBoltPayload> TYPE = new Type<>(MinePiece.id("haki_bolt"));
	public static final StreamCodec<RegistryFriendlyByteBuf, HakiBoltPayload> CODEC = StreamCodec.of(
			(buf, p) -> {
				buf.writeDouble(p.x);
				buf.writeDouble(p.y);
				buf.writeDouble(p.z);
				buf.writeFloat(p.dx);
				buf.writeFloat(p.dy);
				buf.writeFloat(p.dz);
				buf.writeFloat(p.width);
				buf.writeByte(p.life);
				buf.writeByte(p.forks);
				buf.writeInt(p.seed);
			},
			buf -> new HakiBoltPayload(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(),
					buf.readFloat(), buf.readFloat(), buf.readByte(), buf.readByte(), buf.readInt()));

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
