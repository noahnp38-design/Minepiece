package minepiece.noah.network;

import minepiece.noah.MinePiece;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Serveur -> client : effets ponctuels des techniques du Neko Neko no Mi, modèle Léopard (rendus par client/neko/NekoFx).
 * Les animations du corps, elles, se déduisent de l'état synchronisé (NekoState.move).
 *
 * @param kind  type (constantes ci-dessous)
 * @param x     position (voir chaque type)
 * @param vx    vecteur unitaire (direction)
 * @param a     paramètre principal (taille, portée)
 * @param b     paramètre secondaire
 * @param c     paramètre tertiaire (angle, rang du coup)
 * @param owner identifiant réseau du lanceur (-1 si aucun)
 */
public record NekoFxPayload(int kind, double x, double y, double z, float vx, float vy, float vz, float a, float b, float c, int owner)
		implements CustomPacketPayload {
	/** Bachi : balle d'air qui part de pos (bout du doigt) dans la direction v, b = distance avant un mur (blocs). */
	public static final int BACHI_SHOT = 1;
	/** Bachi : la balle frappe en pos (v = direction, b = 1 sur un mur). */
	public static final int BACHI_HIT = 2;
	/** Gaichō : lame-oiseau qui part de pos dans la direction v ; a = demi-envergure, b = portée avant un mur, c = roulis (degrés). */
	public static final int GAICHO = 3;
	/** Gaichō : la lame frappe en pos (v = direction, a = taille, b = 1 sur un mur). */
	public static final int GAICHO_HIT = 4;
	/** Madara : coup de doigt en pos (v = direction du coup, a = taille, b = 1 si une cible est touchée). */
	public static final int JAB = 5;
	/** Madara (léopard) : griffure en pos (v = direction, a = taille, c = inclinaison des griffes en degrés ; b = 1 : morsure). */
	public static final int CLAW = 6;
	/** Rokuōgan : la queue saisit la cible en pos (a = taille de la cible). */
	public static final int ROKU_GRAB = 7;
	/** Rokuōgan : onde de choc depuis pos (les poings) dans la direction v, a = portée, b = 1 si une cible était tenue. */
	public static final int ROKU_BLAST = 8;
	/** Bond du léopard (Madara) : poussière et souffle aux pieds en pos, v = direction. */
	public static final int LEAP = 9;
	/** Rokuōgan : les poings se chargent (pos = poings, v = direction) : l'air se contracte. */
	public static final int ROKU_CHARGE = 10;

	public static final Type<NekoFxPayload> TYPE = new Type<>(MinePiece.id("neko_fx"));

	public static final StreamCodec<RegistryFriendlyByteBuf, NekoFxPayload> CODEC = new StreamCodec<>() {
		@Override
		public NekoFxPayload decode(RegistryFriendlyByteBuf buf) {
			return new NekoFxPayload(buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(),
					buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readVarInt());
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, NekoFxPayload p) {
			buf.writeVarInt(p.kind());
			buf.writeDouble(p.x());
			buf.writeDouble(p.y());
			buf.writeDouble(p.z());
			buf.writeFloat(p.vx());
			buf.writeFloat(p.vy());
			buf.writeFloat(p.vz());
			buf.writeFloat(p.a());
			buf.writeFloat(p.b());
			buf.writeFloat(p.c());
			buf.writeVarInt(p.owner());
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
