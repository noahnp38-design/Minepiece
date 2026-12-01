package minepiece.noah.network;

import minepiece.noah.MinePiece;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Serveur -> client : effets 3D du Bomu Bomu no Mi (rendus côté client par client/bomu/BomuFx). Le serveur décide des
 * dégâts, du recul et des blocs détruits ; le client dessine le feu, la fumée et l'onde de choc.
 *
 * @param kind  type (constantes ci-dessous)
 * @param x     position
 * @param vx    direction (souffle)
 * @param a     rayon (explosion) ou portée (souffle)
 * @param flags bits : HAKI, BIG (champignon de feu), SCORCH (trace brûlée au sol)
 * @param owner identifiant réseau du lanceur (-1 si aucun)
 * @param seed  graine des formes
 */
public record BomuFxPayload(int kind, double x, double y, double z, float vx, float vy, float vz, float a, int flags, int owner,
		int seed) implements CustomPacketPayload {
	/** Explosion : boule de feu, éclair, fumée, onde de choc, étincelles, débris. */
	public static final int EXPLOSION = 1;
	/** X Breeze Breath Bomb : le souffle part de pos (bouche) dans la direction v, portée a. */
	public static final int BREATH = 2;

	public static final int HAKI = 1;
	public static final int BIG = 2;
	public static final int SCORCH = 4;

	public static final Type<BomuFxPayload> TYPE = new Type<>(MinePiece.id("bomu_fx"));

	public static final StreamCodec<RegistryFriendlyByteBuf, BomuFxPayload> CODEC = new StreamCodec<>() {
		@Override
		public BomuFxPayload decode(RegistryFriendlyByteBuf buf) {
			return new BomuFxPayload(buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(),
					buf.readFloat(), buf.readFloat(), buf.readVarInt(), buf.readVarInt(), buf.readInt());
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, BomuFxPayload p) {
			buf.writeVarInt(p.kind());
			buf.writeDouble(p.x());
			buf.writeDouble(p.y());
			buf.writeDouble(p.z());
			buf.writeFloat(p.vx());
			buf.writeFloat(p.vy());
			buf.writeFloat(p.vz());
			buf.writeFloat(p.a());
			buf.writeVarInt(p.flags());
			buf.writeVarInt(p.owner());
			buf.writeInt(p.seed());
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
