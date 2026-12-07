package minepiece.noah.ability.gomu;

import minepiece.noah.MinePiece;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Serveur -> client : effets du Gomu Gomu no Mi (rendus par client/gomu). Le serveur décide des cibles, des collisions, des
 * déplacements, des dégâts et des recharges ; chaque client dessine les bras élastiques (avec la peau du joueur), les
 * impacts et les traînées. Envoyé à tous les joueurs proches (le lanceur compris) : tous voient la même attaque, avec les
 * mêmes points d'impact et d'accroche.
 *
 * @param kind   type (constantes ci-dessous)
 * @param owner  identifiant réseau du lanceur
 * @param a      paramètre principal
 * @param b      paramètre secondaire
 * @param ticks  durée, ou instant (ticks depuis le début de la technique)
 * @param timing durées des phases de la technique (GomuTiming.pack, ou GomuConfig.pack), pour caler l'animation
 */
public record GomuFxPayload(int kind, int owner, double x, double y, double z, double x2, double y2, double z2, float a, float b,
		int ticks, long timing) implements CustomPacketPayload {
	/**
	 * Début (ou fin) d'une technique : a = GomuAbilities.ACT_* (0 : fin, les bras reviennent), b = Gear ; pos = départ du
	 * coup, pos2 = point visé (poing, paumes) ou point d'accroche (Rocket) ; ticks = durée prévue ; timing = phases.
	 */
	public static final int ACTION = 1;
	/** Impact d'un poing (ou du corps du Rocket) en pos : a = taille, b = Haki (0 aucun, 1 Armement, 2 Rois). */
	public static final int HIT = 2;
	/** Gear du joueur : a = Gear (0 base, 1 Second, 2 Third, 3 Fourth) ; b = 1 au changement (bouffée de vapeur), 0 en rappel. */
	public static final int GEAR = 3;
	/**
	 * Le poing s'est arrêté (collision continue côté serveur) : pos = point exact, a = bras (1 droit, 2 gauche, 3 les deux),
	 * b = ce qui a été touché (IMPACT_AIR, IMPACT_ENTITY, IMPACT_BLOCK), pos2 = direction du coup, ticks = instant.
	 */
	public static final int IMPACT = 4;
	/** Changement de phase : a = phase (PHASE_FINAL : Gatling, le dernier coup part), ticks = instant. */
	public static final int PHASE = 5;
	/**
	 * Un projectile contondant (balle, boulet) rebondit sur le corps en caoutchouc (GomuRubber) : pos = point touché, pos2 =
	 * direction d'arrivée, a = force (1 : balle, le corps s'enfonce puis rebondit ; 3 : boulet, le corps gonfle comme un ballon).
	 */
	public static final int BOUNCE = 6;

	public static final int IMPACT_AIR = 0, IMPACT_ENTITY = 1, IMPACT_BLOCK = 2;
	public static final int PHASE_FINAL = 1;

	public static final Type<GomuFxPayload> TYPE = new Type<>(MinePiece.id("gomu_fx"));

	public static final StreamCodec<RegistryFriendlyByteBuf, GomuFxPayload> CODEC = new StreamCodec<>() {
		@Override
		public GomuFxPayload decode(RegistryFriendlyByteBuf buf) {
			return new GomuFxPayload(buf.readVarInt(), buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
					buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(), buf.readVarInt(), buf.readLong());
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, GomuFxPayload p) {
			buf.writeVarInt(p.kind());
			buf.writeVarInt(p.owner());
			buf.writeDouble(p.x());
			buf.writeDouble(p.y());
			buf.writeDouble(p.z());
			buf.writeDouble(p.x2());
			buf.writeDouble(p.y2());
			buf.writeDouble(p.z2());
			buf.writeFloat(p.a());
			buf.writeFloat(p.b());
			buf.writeVarInt(p.ticks());
			buf.writeLong(p.timing());
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
