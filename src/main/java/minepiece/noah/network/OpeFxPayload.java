package minepiece.noah.network;

import minepiece.noah.MinePiece;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Serveur -> client : effets ponctuels des techniques de l'Ope Ope no Mi (rendus par client/ope/OpeFx). Le dôme de la
 * ROOM, lui, se déduit de l'état synchronisé (ability/ope/OpeState).
 *
 * @param kind  type (constantes ci-dessous)
 * @param x     position (voir chaque type)
 * @param vx    vecteur (voir chaque type)
 * @param a     paramètre principal (taille)
 * @param b     paramètre secondaire
 * @param owner identifiant réseau du lanceur (-1 si aucun)
 * @param other identifiant réseau d'une autre entité (cible), -1 si aucune
 */
public record OpeFxPayload(int kind, double x, double y, double z, float vx, float vy, float vz, float a, float b, int owner, int other)
		implements CustomPacketPayload {
	/** ROOM : la petite sphère se forme dans la main (pos = main) avant de s'étendre. */
	public static final int ROOM_OPEN = 1;
	/** Shambles : cube de découpe en pos, a = taille (largeur de ce qui est échangé). */
	public static final int SHAMBLES = 2;
	/** Takt : un objet décolle en pos (a = taille). */
	public static final int TAKT_LIFT = 3;
	/** Takt : lancer depuis pos dans la direction v. */
	public static final int TAKT_THROW = 4;
	/** Takt : un objet lancé frappe en pos (a = taille). */
	public static final int TAKT_HIT = 5;
	/** Counter Shock : décharge des paumes (pos) vers la cible (v = point d'impact), a = taille de la cible. */
	public static final int SHOCK = 6;
	/** Counter Shock : arc électrique qui saute de pos à v (cibles voisines). */
	public static final int SHOCK_CHAIN = 7;
	/** ROOM : fermeture (pos = centre, a = rayon) : éclat léger sur la paroi. */
	public static final int ROOM_CLOSE = 11;
	/** Découpe : la coupe traverse la cible (other) en pos, v = direction du regard, a = hauteur, b = largeur de la cible. */
	public static final int CUT = 13;
	/** Takt : cratère à l'impact (pos), v = direction vers l'intérieur de la surface, a = rayon, b = blocs retirés. */
	public static final int CRATER = 14;
	/**
	 * Gamma Knife (coup ultime) : début de la cinématique. pos = pieds du lanceur (owner) au départ, v = pieds de la cible
	 * (other), a = cap du lanceur vers la cible (degrés). Le client joue tout le reste d'après client/ope/OpeGamma.
	 */
	public static final int GAMMA_ULT = 15;
	/** Gamma Knife : coup interrompu (lanceur mort, parti...) : la cinématique du lanceur owner s'arrête. */
	public static final int GAMMA_ULT_END = 16;

	public static final Type<OpeFxPayload> TYPE = new Type<>(MinePiece.id("ope_fx"));

	public static final StreamCodec<RegistryFriendlyByteBuf, OpeFxPayload> CODEC = new StreamCodec<>() {
		@Override
		public OpeFxPayload decode(RegistryFriendlyByteBuf buf) {
			return new OpeFxPayload(buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(),
					buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readVarInt(), buf.readVarInt());
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, OpeFxPayload p) {
			buf.writeVarInt(p.kind());
			buf.writeDouble(p.x());
			buf.writeDouble(p.y());
			buf.writeDouble(p.z());
			buf.writeFloat(p.vx());
			buf.writeFloat(p.vy());
			buf.writeFloat(p.vz());
			buf.writeFloat(p.a());
			buf.writeFloat(p.b());
			buf.writeVarInt(p.owner());
			buf.writeVarInt(p.other());
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
