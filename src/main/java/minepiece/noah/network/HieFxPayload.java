package minepiece.noah.network;

import minepiece.noah.MinePiece;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Serveur -> client : effets 3D du Hie Hie no Mi (rendus côté client par client/hie/HieFx). Le serveur décide des cibles,
 * des collisions, des dégâts et du gel ; le client anime la glace (durées et dispositions partagées : ability/hie/HieTimes).
 * Le revêtement de Haki de l'Armement se lit sur l'état synchronisé du lanceur (owner).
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
public record HieFxPayload(int kind, int id, double x, double y, double z, float vx, float vy, float vz, float a, float b, int owner,
		int target, int ticks) implements CustomPacketPayload {
	/** W Partisan : formation des lances ; pos = pieds du lanceur, a = lacet fixe (degrés), v = point visé au départ. */
	public static final int PARTISAN = 1;
	/** W Partisan : la lance n° a part de pos dans la direction v (unitaire), vitesse b (blocs par tick). */
	public static final int LANCE_LAUNCH = 2;
	/** W Partisan : la lance n° a s'arrête en pos ; b = 1 plantée dans un bloc (direction v), 0 brisée sur une cible. */
	public static final int LANCE_STOP = 3;
	/** X Ice Time : le lanceur se fend vers l'avant, main tendue ; v = direction. */
	public static final int TIME_LUNGE = 4;
	/** X Ice Time : la main touche target en pos (point de contact) ; la glace la recouvre en ticks. */
	public static final int TIME_GRAB = 5;
	/** X Ice Time raté : la main frappe le sol en pos, le givre part dans la direction v (cône de longueur a). */
	public static final int TIME_MISS = 6;
	/**
	 * Gel d'une créature (Ice Time, Ice Age, Pheasant Beak) : target est prise dans la glace ; pos = point de départ du gel
	 * (contact), a = durée de la montée de la glace, ticks = durée totale de la statue ; b = 1 : glace offensive (Haki).
	 */
	public static final int ENCASE = 7;
	/** Fin d'un gel : b = 1 la statue est brisée (éclats), 0 la glace fond et tombe. */
	public static final int ENCASE_END = 8;
	/**
	 * C Pheasant Beak : état de l'oiseau à ce tick ; pos = centre, v = direction, a = taille, b = charge (0..1),
	 * ticks = 0 pendant la charge, 1 en vol.
	 */
	public static final int PHEASANT = 9;
	/** C Pheasant Beak : impact en pos, direction v, taille a, charge b. */
	public static final int PHEASANT_IMPACT = 10;
	/** V Ice Age : préparation (main au sol) ; pos = pieds, ticks = durée. */
	public static final int AGE_PREP = 11;
	/**
	 * V Ice Age (et zone gelée du Pheasant Beak) : l'onde part de pos ; a = rayon final, b = vitesse (blocs par tick),
	 * ticks = durée de la zone (onde + attente) ; target = graine des formes de glace.
	 */
	public static final int AGE_WAVE = 12;
	/** Gerbe d'éclats de glace en pos, direction v, taille a (b = 1 : glace de Haki). */
	public static final int SHARDS = 13;

	public static final Type<HieFxPayload> TYPE = new Type<>(MinePiece.id("hie_fx"));

	public static final StreamCodec<RegistryFriendlyByteBuf, HieFxPayload> CODEC = new StreamCodec<>() {
		@Override
		public HieFxPayload decode(RegistryFriendlyByteBuf buf) {
			return new HieFxPayload(buf.readVarInt(), buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
					buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readVarInt(), buf.readVarInt(),
					buf.readVarInt());
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, HieFxPayload p) {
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
