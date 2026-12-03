package minepiece.noah.ability.buki;

import minepiece.noah.MinePiece;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Serveur -> client : effets du Buki Buki no Mi (rendus par client/buki/BukiFx). Le serveur décide des cibles et des
 * dégâts ; chaque client dessine les armes (jambe-revolver, jambe-Gatling, épée géante, missile), les tirs, l'onde
 * tranchante, l'explosion et le corps qui se reforme. Envoyé à tous les joueurs proches (le lanceur compris).
 *
 * @param kind  type (constantes ci-dessous)
 * @param owner identifiant réseau du lanceur
 * @param x     point de départ (voir chaque type)
 * @param x2    point d'arrivée ou direction (voir chaque type)
 * @param a     paramètre principal
 * @param b     paramètre secondaire
 * @param ticks durée
 */
public record BukiFxPayload(int kind, int owner, double x, double y, double z, double x2, double y2, double z2, float a, float b,
		int ticks) implements CustomPacketPayload {
	/** Action du lanceur : a = BukiAbilities.ACT_* (0 : fin), pendant ticks (0 : jusqu'à la prochaine action). */
	public static final int ACTION = 1;
	/** Tir : de pos (bouche du canon) à pos2 ; a = 1 si une créature est touchée, 2 un bloc, 0 rien ; b = 0 revolver, 1 Gatling. */
	public static final int SHOT = 2;
	/** Espada Girl : la lame frappe le sol en pos ; pos2 = direction de la frappe ; a = longueur de la lame. */
	public static final int SLAM = 3;
	/** Espada Girl : onde tranchante partie de pos dans la direction pos2, sur a blocs, en ticks. */
	public static final int WAVE = 4;
	/** Missile Girl : explosion en pos, rayon a. */
	public static final int BOOM = 5;

	public static final Type<BukiFxPayload> TYPE = new Type<>(MinePiece.id("buki_fx"));

	public static final StreamCodec<RegistryFriendlyByteBuf, BukiFxPayload> CODEC = new StreamCodec<>() {
		@Override
		public BukiFxPayload decode(RegistryFriendlyByteBuf buf) {
			return new BukiFxPayload(buf.readVarInt(), buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
					buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(), buf.readVarInt());
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, BukiFxPayload p) {
			buf.writeVarInt(p.kind());
			buf.writeVarInt(p.owner());
			buf.writeDouble(p.x());
			buf.writeDouble(p.y());
			buf.writeDouble(p.z());
			buf.writeDouble(p.x2());
			buf.writeDouble(p.y2());
			buf.writeDouble(p.z2());
			buf.writeFloat(p.a());
			buf.writeFloat(p.b());
			buf.writeVarInt(p.ticks());
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
