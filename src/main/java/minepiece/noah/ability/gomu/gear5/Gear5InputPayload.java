package minepiece.noah.ability.gomu.gear5;

import minepiece.noah.MinePiece;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client -> serveur : gestes de déplacement du Gear 5 que le client joue tout de suite (le mouvement du joueur est calculé
 * par son client) et que le serveur valide puis rediffuse aux témoins : super saut, course murale, rebond, bouclier.
 *
 * @param kind type (constantes)
 * @param a    charge (ticks), vitesse, ou 1 / 0 (début / fin)
 * @param b    composante X de la normale du mur, ou lacet
 * @param c    composante Z de la normale du mur
 */
public record Gear5InputPayload(int kind, float a, float b, float c) implements CustomPacketPayload {
	public static final int SUPERJUMP_CHARGE = 1;
	public static final int SUPERJUMP_RELEASE = 2;
	public static final int WALL_RUN = 3;
	public static final int WALL_BOUNCE = 4;
	public static final int SHIELD = 5;

	public static final Type<Gear5InputPayload> TYPE = new Type<>(MinePiece.id("gear5_input"));

	public static final StreamCodec<RegistryFriendlyByteBuf, Gear5InputPayload> CODEC = new StreamCodec<>() {
		@Override
		public Gear5InputPayload decode(RegistryFriendlyByteBuf buf) {
			return new Gear5InputPayload(buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readFloat());
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, Gear5InputPayload p) {
			buf.writeVarInt(p.kind);
			buf.writeFloat(p.a);
			buf.writeFloat(p.b);
			buf.writeFloat(p.c);
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
