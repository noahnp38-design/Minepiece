package minepiece.noah.network;

import minepiece.noah.MinePiece;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Serveur -> client : effets 3D du Tori Tori no Mi, modèle Phénix (rendus côté client par client/phoenix/PhoenixFx).
 * Le serveur calcule trajectoires, collisions et dégâts ; le client interpole et anime (Blue Bird, plumes, ondes).
 *
 * @param kind  type (constantes ci-dessous)
 * @param id    objet suivi (Blue Bird, tempête), 0 pour un effet ponctuel
 * @param vx    vitesse (blocs / tick), direction ou point cible selon le type
 * @param a     taille / rayon
 * @param b     paramètre secondaire (forme, en vol...)
 * @param owner entité du lanceur (ou de la cible pour HOOIN_DIVE), -1 si aucune
 * @param ticks durée, nombre de plumes ou graine
 */
public record PhoenixFxPayload(int kind, int id, double x, double y, double z, float vx, float vy, float vz, float a, float b, int owner,
		int ticks) implements CustomPacketPayload {
	/** La boule de feu du Blue Bird id part (pos, vitesse, a = taille, owner = lanceur, ticks = durée de vie). */
	public static final int BLUE_BIRD = 1;
	/** La boule de feu id explose en (pos), a = rayon de l'explosion (0 = elle s'éteint sans exploser : charge annulée). */
	public static final int BLUE_BIRD_HIT = 2;
	/** Impact du Hoo-in (pos, a = rayon de l'onde, b = 1 si chute en météore, owner = lanceur). */
	public static final int HOOIN_IMPACT = 3;
	/**
	 * Au lanceur seulement : début de la chute en météore vers (x, y, z), owner = entité visée (-1 = point fixe),
	 * a = vitesse max, b = 1 si lancé en vol.
	 */
	public static final int HOOIN_DIVE = 4;
	/** Au lanceur seulement : fin du piqué, rebond (vx, vy, vz = vitesse à appliquer). */
	public static final int HOOIN_REBOUND = 5;
	/** Tempête du Phénix : départ (x, y, z) -> cible (vx, vy, vz), a = rayon, b = forme, owner = lanceur, ticks = plumes, id = graine. */
	public static final int STORM = 6;
	/** Hoo-in : le lanceur (owner) devient un météore bleu jusqu'à l'impact (a = taille, ticks = durée maximale). */
	public static final int HOOIN_METEOR = 7;
	/**
	 * Blue Bird : le lanceur (owner) pointe une cible, la boule de feu id se forme au bout de son aile pendant b ticks.
	 * (x, y, z) = point visé, ticks = entité visée (-1 = aucune), a = taille.
	 */
	public static final int BLUE_BIRD_CHARGE = 8;
	/** La boule de feu id, guidée vers sa cible, change de cap : (x, y, z) = position, (vx, vy, vz) = vitesse. */
	public static final int BLUE_BIRD_MOVE = 9;
	/**
	 * Au lanceur seulement : début de la ruée d'Ongle vers (x, y, z), owner = entité visée (-1 = point fixe), a = vitesse
	 * max. (Même pilotage que le piqué du Hoo-in, fin par HOOIN_REBOUND.)
	 */
	public static final int ONGLE_DASH = 10;
	/** Ongle : le lanceur (owner) file serre en avant (traînée de feu), a = taille, ticks = durée maximale. */
	public static final int ONGLE_TRAIL = 11;
	/** Ongle : lacération en (x, y, z), (vx, vy, vz) = direction de la ruée, a = taille, b = 1 si une créature est touchée. */
	public static final int ONGLE_SLASH = 12;
	/**
	 * Ultime : début du combo du lanceur (owner). (x, y, z) = ancre (pieds de la cible), (vx, vy, vz) = départ du lanceur,
	 * b = 1 en phénix complet, ticks = entité visée (-1 = aucune), id = graine. Le temps vient de PhoenixState.animStart.
	 */
	public static final int ULT = 13;

	public static final Type<PhoenixFxPayload> TYPE = new Type<>(MinePiece.id("phoenix_fx"));

	public static final StreamCodec<RegistryFriendlyByteBuf, PhoenixFxPayload> CODEC = new StreamCodec<>() {
		@Override
		public PhoenixFxPayload decode(RegistryFriendlyByteBuf buf) {
			return new PhoenixFxPayload(buf.readVarInt(), buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
					buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readVarInt(), buf.readVarInt());
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, PhoenixFxPayload p) {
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
