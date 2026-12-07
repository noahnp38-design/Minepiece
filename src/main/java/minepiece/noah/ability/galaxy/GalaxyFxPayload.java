package minepiece.noah.ability.galaxy;

import minepiece.noah.MinePiece;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Serveur -> client : Galaxy Style. Le serveur décide de tout (trajectoire, cible, moment de l'impact, dégâts) ; chaque
 * client rejoue la chronologie (GalaxyTimeline) à partir du lancement : pose du joueur, cinématique du lanceur, éclairs,
 * onde de pression, dôme, fissures, débris. Les effets sont déterministes (graine) : aucune particule n'est envoyée une à une.
 *
 * @param kind   type (constantes ci-dessous)
 * @param entity identifiant réseau du lanceur (ou numéro d'attaque pour COOLDOWN)
 * @param x      position (voir le type)
 * @param tx     cible (voir le type)
 * @param a      paramètre (voir le type)
 * @param b      graine des effets
 */
public record GalaxyFxPayload(int kind, int entity, double x, double y, double z, double tx, double ty, double tz, float a, float b)
		implements CustomPacketPayload {
	/**
	 * Lancement du Galaxy Impact : pos = pieds du lanceur au départ, cible = centre visé au sol, a = hauteur réelle de la
	 * propulsion (blocs), b = graine. a < 0 : lancé déjà en l'air (pas d'onde sous les pieds au départ).
	 */
	public static final int IMPACT_START = 0;
	/** L'onde touche le sol : pos = centre de l'impact (au niveau du sol), a = rayon du dôme, b = graine. */
	public static final int IMPACT_HIT = 1;
	/** L'attaque s'arrête avant la fin (mort, déconnexion, changement de dimension) : tout est rendu tout de suite. */
	public static final int CANCEL = 2;
	/** Au lanceur seul : recharge de l'attaque "entity" (0..3), a = durée totale en ticks. */
	public static final int COOLDOWN = 3;
	/** Atterrissage : pos = point de contact. */
	public static final int LAND = 4;

	public static final Type<GalaxyFxPayload> TYPE = new Type<>(MinePiece.id("galaxy_fx"));

	public static final StreamCodec<RegistryFriendlyByteBuf, GalaxyFxPayload> CODEC = new StreamCodec<>() {
		@Override
		public GalaxyFxPayload decode(RegistryFriendlyByteBuf buf) {
			return new GalaxyFxPayload(buf.readVarInt(), buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
					buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat());
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, GalaxyFxPayload p) {
			buf.writeVarInt(p.kind());
			buf.writeVarInt(p.entity());
			buf.writeDouble(p.x());
			buf.writeDouble(p.y());
			buf.writeDouble(p.z());
			buf.writeDouble(p.tx());
			buf.writeDouble(p.ty());
			buf.writeDouble(p.tz());
			buf.writeFloat(p.a());
			buf.writeFloat(p.b());
		}
	};

	/** Paquet sans cible (recharges, annulation, atterrissage). */
	public static GalaxyFxPayload at(int kind, int entity, double x, double y, double z, float a, float b) {
		return new GalaxyFxPayload(kind, entity, x, y, z, 0, 0, 0, a, b);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
