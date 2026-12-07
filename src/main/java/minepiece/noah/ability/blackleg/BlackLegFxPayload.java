package minepiece.noah.ability.blackleg;

import minepiece.noah.MinePiece;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Serveur -> clients : Jambe Noire. Le serveur décide de tout (cible, trajectoire, instants des coups, dégâts) ; chaque
 * client rejoue l'animation du corps posée dans Blender à partir du lancement et dessine les effets (flammes, traînées,
 * impacts) de façon déterministe (graine) : aucune particule n'est envoyée une à une.
 *
 * @param kind   type (constantes ci-dessous)
 * @param entity identifiant réseau du joueur (ou numéro d'attaque pour COOLDOWN)
 * @param x      position (voir le type)
 * @param a      paramètre (voir le type)
 * @param b      paramètre (voir le type)
 * @param d      paramètre entier (voir le type)
 */
public record BlackLegFxPayload(int kind, int entity, double x, double y, double z, float a, float b, int d)
		implements CustomPacketPayload {
	/** Début d'une animation du corps : pos = position au lancement, a = orientation (degrés), b = graine, d = ANIMS[d]. */
	public static final int ANIM = 0;
	/** Un coup porte : pos = point d'impact, a = 1 normal / 2 Diable, b = orientation du coup (degrés), d = coup (HIT_*). */
	public static final int IMPACT = 1;
	/** La cible du Flambage Shot touche le sol : pos = point au sol, a = rayon, d = 1 en mode Diable. */
	public static final int SLAM = 2;
	/** Au lanceur seul : recharge de l'attaque « entity » (0..3), a = durée totale en ticks. */
	public static final int COOLDOWN = 3;
	/** L'animation s'arrête avant la fin (mort, déconnexion, changement de dimension). */
	public static final int CANCEL = 4;
	/** Réception au sol : pos = point de contact, d = 1 en mode Diable. */
	public static final int LAND = 5;

	public static final int HIT_PREMIER = 0, HIT_EXTRA = 1, HIT_EXTRA_FINAL = 2, HIT_FLAMBAGE = 3;

	/** Animations du corps (assets/minepiece/blackleg/anim/&lt;nom&gt;.json), numérotées pour le réseau. */
	public static final String[] ANIMS = {
			BlackLegMoves.ACTIVATION, BlackLegMoves.DEACTIVATION,
			BlackLegMoves.PREMIER, BlackLegMoves.PREMIER + "_enhanced",
			BlackLegMoves.EXTRA, BlackLegMoves.EXTRA + "_enhanced",
			BlackLegMoves.FLAMBAGE, BlackLegMoves.FLAMBAGE + "_enhanced",
			"kick_basic_r", "kick_basic_l",
	};

	public static final Type<BlackLegFxPayload> TYPE = new Type<>(MinePiece.id("blackleg_fx"));

	public static final StreamCodec<RegistryFriendlyByteBuf, BlackLegFxPayload> CODEC = new StreamCodec<>() {
		@Override
		public BlackLegFxPayload decode(RegistryFriendlyByteBuf buf) {
			return new BlackLegFxPayload(buf.readVarInt(), buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
					buf.readFloat(), buf.readFloat(), buf.readVarInt());
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, BlackLegFxPayload p) {
			buf.writeVarInt(p.kind());
			buf.writeVarInt(p.entity());
			buf.writeDouble(p.x());
			buf.writeDouble(p.y());
			buf.writeDouble(p.z());
			buf.writeFloat(p.a());
			buf.writeFloat(p.b());
			buf.writeVarInt(p.d());
		}
	};

	public static int animIndex(String name) {
		for (int i = 0; i < ANIMS.length; i++) {
			if (ANIMS[i].equals(name)) {
				return i;
			}
		}
		return 0;
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
