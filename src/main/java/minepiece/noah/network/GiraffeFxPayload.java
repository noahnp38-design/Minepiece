package minepiece.noah.network;

import minepiece.noah.MinePiece;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Serveur -> client : effets 3D ponctuels du Ushi Ushi no Mi (rendus par client/giraffe/GiraffeFx). Le cou, lui, n'a besoin
 * d'aucun paquet : il se calcule depuis l'état synchronisé du lanceur (GiraffeState + GiraffeAnim). Le revêtement de Haki se
 * lit sur l'état synchronisé du lanceur (owner).
 *
 * @param kind  type (constantes ci-dessous)
 * @param x     position (voir chaque type)
 * @param vx    vecteur (voir chaque type)
 * @param a     paramètre principal (taille)
 * @param b     paramètre secondaire
 * @param owner identifiant réseau du lanceur (-1 si aucun)
 */
public record GiraffeFxPayload(int kind, double x, double y, double z, float vx, float vy, float vz, float a, float b, int owner)
		implements CustomPacketPayload {
	/** W Rankyaku « Sen » : lame qui part de pos dans la direction v (unitaire), taille a, longueur avant un mur b (blocs). */
	public static final int SEN = 1;
	/** Lame qui frappe un mur ou un ennemi en pos (v = direction de la lame, a = taille, b = 1 sur un mur). */
	public static final int SEN_HIT = 2;
	/** X Kirimanjaro : impact du museau carré en pos (v = direction, a = taille, b = 1 sur un mur : trou carré). */
	public static final int SQUARE = 3;
	/** C Henchikirin : coup de tête qui s'abat en pos (a = taille, b = 1 pour Mōchikirin, v = direction). */
	public static final int STRIKE = 4;
	/** V Amane Dachi : cercle de Rankyaku centré en pos (pieds du lanceur), rayon maximal a, b = hauteur du cercle. */
	public static final int RING = 5;
	/** Poussière qui tourbillonne au sol en pos (a = rayon). */
	public static final int DUST = 6;
	/** Nuage de transformation en pos (a = taille). */
	public static final int POOF = 7;
	/** Amane Dachi : la grande lame envoyée droit devant (pos = départ, v = direction, a = demi-largeur, b = portée). */
	public static final int AMANE_BLADE = 8;

	public static final Type<GiraffeFxPayload> TYPE = new Type<>(MinePiece.id("giraffe_fx"));

	public static final StreamCodec<RegistryFriendlyByteBuf, GiraffeFxPayload> CODEC = new StreamCodec<>() {
		@Override
		public GiraffeFxPayload decode(RegistryFriendlyByteBuf buf) {
			return new GiraffeFxPayload(buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(),
					buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readVarInt());
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, GiraffeFxPayload p) {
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
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
