package minepiece.noah.ability.doku;

import minepiece.noah.MinePiece;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Serveur -> client : effets du Doku Doku no Mi (rendus par client/doku/DokuFx). Le serveur décide des cibles et des dégâts ;
 * le client dessine le poison (boules, souffle, nuage, flaques, têtes d'hydre, Venom Demon) et les poses du joueur.
 *
 * @param kind   type (constantes ci-dessous)
 * @param owner  identifiant réseau du lanceur
 * @param target identifiant réseau d'une cible suivie (-1 : aucune)
 * @param x      point de départ (voir chaque type)
 * @param x2     point d'arrivée, vitesse ou direction (voir chaque type)
 * @param a      paramètre principal
 * @param b      1 : Venom Demon actif (poison rouge), 0 : poison violet
 * @param c      paramètre tertiaire
 * @param ticks  durée
 */
public record DokuFxPayload(int kind, int owner, int target, double x, double y, double z, double x2, double y2, double z2, float a,
		float b, float c, int ticks) implements CustomPacketPayload {
	/** W Chloro Ball : boule de poison n° c lancée de pos avec la vitesse pos2 (même physique que le serveur), taille a. */
	public static final int BALL = 1;
	/** Éclaboussure de poison en pos (taille a) ; c >= 0 : la boule n° c disparaît. */
	public static final int SPLASH = 2;
	/** Flaque de poison bouillonnante en pos (rayon a) pendant ticks. */
	public static final int PUDDLE = 3;
	/** X Souffle : le lanceur crache du poison de sa bouche vers pos2 pendant ticks (rayon de la zone a). */
	public static final int BREATH = 4;
	/** Nuage de poison qui stagne en pos (rayon a) pendant ticks ; c = ticks pour se former. */
	public static final int CLOUD = 5;
	/** C Hydra : a = nombre de têtes formées dans le dos (0 : toutes retirées) ; ticks = durée max de la charge. */
	public static final int HYDRA_GROW = 6;
	/** C Hydra : la tête n° c part du dos et mord en pos2 (cible suivie : target) en ticks ; a = taille. */
	public static final int HYDRA_STRIKE = 7;
	/** V Venom Demon : transformation pendant ticks (0 : fin) ; a = 1 au début (éruption de venin). */
	public static final int DEMON = 8;
	/** Pose du joueur : a = pose (DokuAbilities.POSE_*), pendant ticks. */
	public static final int POSE = 9;
	/**
	 * C Hydra : la tête lancée n° c est retenue par le Kurouzu (Yami Yami no Mi) : centre du crâne en pos, tournée vers pos2
	 * (direction, vers le fond du tourbillon), à la fraction a de sa taille (1 -> 0). Envoyé chaque tick.
	 */
	public static final int HYDRA_HOLD = 10;
	/** C Hydra : la tête lancée n° c, engloutie par le Kurouzu, a disparu en pos ; son cou coupé fond. */
	public static final int HYDRA_END = 11;

	public static final Type<DokuFxPayload> TYPE = new Type<>(MinePiece.id("doku_fx"));

	public static final StreamCodec<RegistryFriendlyByteBuf, DokuFxPayload> CODEC = new StreamCodec<>() {
		@Override
		public DokuFxPayload decode(RegistryFriendlyByteBuf buf) {
			return new DokuFxPayload(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
					buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readVarInt());
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, DokuFxPayload p) {
			buf.writeVarInt(p.kind());
			buf.writeVarInt(p.owner());
			buf.writeVarInt(p.target());
			buf.writeDouble(p.x());
			buf.writeDouble(p.y());
			buf.writeDouble(p.z());
			buf.writeDouble(p.x2());
			buf.writeDouble(p.y2());
			buf.writeDouble(p.z2());
			buf.writeFloat(p.a());
			buf.writeFloat(p.b());
			buf.writeFloat(p.c());
			buf.writeVarInt(p.ticks());
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
