package minepiece.noah.network;

import minepiece.noah.MinePiece;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Serveur -> client : effets 3D du Mochi Mochi no Mi (rendus côté client par client/mochi/MochiFx). Le serveur décide des
 * cibles, des collisions, des dégâts et déplace réellement les cibles ; le client anime le mochi (durées et trajectoires
 * partagées : ability/mochi/MochiTimes). Le revêtement de Haki se lit sur l'état synchronisé du lanceur (owner).
 *
 * @param kind   type (constantes ci-dessous)
 * @param id     technique en cours (0 pour un effet ponctuel)
 * @param x      position (voir chaque type)
 * @param vx     vecteur (voir chaque type)
 * @param a      paramètre principal
 * @param b      paramètre secondaire
 * @param owner  identifiant réseau du lanceur (-1 si aucun)
 * @param target identifiant réseau de l'entité visée (-1 si aucune)
 * @param ticks  durée
 */
public record MochiFxPayload(int kind, int id, double x, double y, double z, float vx, float vy, float vz, float a, float b, int owner,
		int target, int ticks) implements CustomPacketPayload {
	/** Z Poing de Mochi : poing géant de owner vers target (ou le point pos), a = taille du poing. */
	public static final int PUNCH = 1;
	/**
	 * Impact : onde de choc, projections de mochi ; v = direction du coup, a = taille ; b = 0 en l'air, 1 au sol (fissures,
	 * poussière, secousse de caméra), 2 pied planté (fissures et poussière seulement), 3 au sol sans secousse.
	 */
	public static final int IMPACT = 2;
	/** C Fusillade : anneaux autour de owner, visant target (ou pos). */
	public static final int FUSILLADE = 3;
	/** C Fusillade : un poing part de l'anneau a (-1 : poing géant final) vers pos / target. */
	public static final int VPUNCH = 4;
	/** X Rivière : de pos dans la direction v (unitaire, horizontale), longueur a, demi-largeur b. */
	public static final int RIVER = 5;
	/** X Rivière : un bras de mochi sort de la rivière id et saisit target (pieds en pos) pendant ticks. */
	public static final int GRAB = 6;
	/** X Rivière : une masse de mochi surgit de la rivière id sous target et le projette (impact dans ticks). */
	public static final int RSLAM = 7;
	/** V Buzz Cut : préparation (bras qui gonfle et tourne), visée pos. */
	public static final int BUZZ = 8;
	/** V Buzz Cut : le bras part vers target (ou pos). */
	public static final int BUZZ_REACH = 9;
	/**
	 * V Buzz Cut : saisie de target ; pos = pieds du lanceur, v = point d'écrasement, a = angle horizontal de la cible (atan2 z,
	 * x), b = sa distance horizontale, ticks = hauteur de son centre au-dessus des pieds du lanceur (millièmes de bloc). Le
	 * client reconstruit la même trajectoire que le serveur (MochiTimes.BuzzPath).
	 */
	public static final int BUZZ_GRAB = 10;
	/** V Buzz Cut : fin anticipée (cible perdue, ratée) : le bras se rétracte. */
	public static final int BUZZ_END = 11;
	/** L'entité target est engluée de mochi pendant ticks (b = 1 : immobilisée, 0 : ralentie, a = largeur). */
	public static final int STICK = 12;
	/** Éclaboussure de mochi en pos, dans la direction v (a = taille, b = 1 au sol). */
	public static final int SPLAT = 13;

	public static final Type<MochiFxPayload> TYPE = new Type<>(MinePiece.id("mochi_fx"));

	public static final StreamCodec<RegistryFriendlyByteBuf, MochiFxPayload> CODEC = new StreamCodec<>() {
		@Override
		public MochiFxPayload decode(RegistryFriendlyByteBuf buf) {
			return new MochiFxPayload(buf.readVarInt(), buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
					buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readVarInt(), buf.readVarInt(),
					buf.readVarInt());
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, MochiFxPayload p) {
			buf.writeVarInt(p.kind());
			buf.writeVarInt(p.id());
			buf.writeDouble(p.x());
			buf.writeDouble(p.y());
			buf.writeDouble(p.z());
			buf.writeFloat(p.vx());
			buf.writeFloat(p.vy());
			buf.writeFloat(p.vz());
			buf.writeFloat(p.a());
			buf.writeFloat(p.b());
			buf.writeVarInt(p.owner());
			buf.writeVarInt(p.target());
			buf.writeVarInt(p.ticks());
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
