package minepiece.noah.network;

import minepiece.noah.MinePiece;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Serveur -> client : effets 3D du Mera Mera no Mi (rendus entièrement côté client par client/mera/MeraFx). Le serveur
 * calcule la position, les collisions et les dégâts ; il envoie l'apparition d'un objet (id), ses corrections de
 * trajectoire, puis sa fin (impact / explosion). Le client interpole et anime les flammes.
 *
 * @param kind  type (constantes ci-dessous)
 * @param id    objet suivi (balle, poing, soleil, pilier), 0 pour un effet ponctuel
 * @param vx    vitesse (blocs / tick) ou direction / normale selon le type
 * @param a     rayon / taille principale
 * @param b     paramètre secondaire (hauteur, état du soleil, explosion oui / non...)
 * @param owner identifiant réseau de l'entité du lanceur (-1 si aucun)
 * @param ticks durée (pilier) ou graine
 */
public record MeraFxPayload(int kind, int id, double x, double y, double z, float vx, float vy, float vz, float a, float b, int owner,
		int ticks) implements CustomPacketPayload {
	/** W : une balle de feu part (pos, vitesse). */
	public static final int HIGAN_SHOT = 1;
	/** W : la balle id touche (pos, normale) : petite explosion de flammes. */
	public static final int HIGAN_HIT = 2;
	/** X : pilier de feu (pos = base, a = rayon, b = hauteur, ticks = durée totale). */
	public static final int PILLAR = 3;
	/** C : le poing de feu part (pos, vitesse, a = rayon). */
	public static final int HIKEN_FIST = 4;
	/** C : fin du poing id (b = 1 : explosion de rayon a ; 0 : il s'éteint ; -1 : englouti, aucun effet de fin). */
	public static final int HIKEN_END = 5;
	/**
	 * C : le poing id est retenu (englouti par les ténèbres du Yami Yami no Mi) : il se place en pos, orienté selon v,
	 * à la fraction a de sa taille (1 -> 0). Envoyé chaque tick tant qu'il est retenu.
	 */
	public static final int HIKEN_HOLD = 9;
	/**
	 * V : état du soleil du Dai Enkai id (pos ; v = position relative aux pieds du lanceur pendant la charge, vitesse en
	 * vol ; a = rayon dessiné ; b = charge 0..1 ; owner = lanceur ; ticks = âge * 2 + 1 si en vol).
	 */
	public static final int ENTEI_SUN = 6;
	/** V : le soleil id est lancé (pos, v = direction, a = rayon, b = charge). */
	public static final int ENTEI_LAUNCH = 7;
	/** V : fin du soleil id (b = 1 : explosion de rayon a, ticks = charge en % ; 0 : il s'éteint). */
	public static final int ENTEI_END = 8;

	public static final Type<MeraFxPayload> TYPE = new Type<>(MinePiece.id("mera_fx"));

	public static final StreamCodec<RegistryFriendlyByteBuf, MeraFxPayload> CODEC = new StreamCodec<>() {
		@Override
		public MeraFxPayload decode(RegistryFriendlyByteBuf buf) {
			return new MeraFxPayload(buf.readVarInt(), buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
					buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readVarInt(), buf.readVarInt());
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, MeraFxPayload p) {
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
			buf.writeVarInt(p.ticks());
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
