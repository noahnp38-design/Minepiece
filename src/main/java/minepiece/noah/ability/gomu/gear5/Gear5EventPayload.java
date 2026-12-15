package minepiece.noah.ability.gomu.gear5;

import minepiece.noah.MinePiece;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Serveur -> clients proches : événements ponctuels du Gear 5 (le reste se déduit de Gear5State et du mouvement observé).
 * Jamais de sommets de maillage : seulement des centres, rayons, amplitudes et ticks de départ.
 *
 * @param kind   type (constantes)
 * @param entity identifiant réseau du joueur concerné (ou -1)
 * @param a      rayon / hauteur / étape selon le type
 * @param b      amplitude / force
 * @param c      paramètre libre (direction, type d'onde)
 * @param start  tick de jeu du départ (les clients en retard rattrapent la bonne phase)
 * @param seed   graine (éclairs), ou face (Direction.ordinal) pour les ondes sur un mur
 */
public record Gear5EventPayload(int kind, int entity, double x, double y, double z, float a, float b, float c, long start, int seed)
		implements CustomPacketPayload {
	/** Onde de terrain : a = rayon, b = amplitude (négatif : creux), c = type (WAVE_*), seed = face (1 : sol). */
	public static final int WAVE = 1;
	/** Impact d'une technique : c = IMPACT_*, a = rayon, b = puissance. */
	public static final int IMPACT = 2;
	/** Réaction du corps à un coup : (x, y, z) = direction de la poussée, a = REACT_*, b = force. */
	public static final int HIT_REACT = 3;
	/** Combo clic gauche : a = étape (0..3), (x, y, z) = point de contact. */
	public static final int COMBO = 4;
	/** Bouclier de terrain : a = 1 levé, 0 relâché, c = lacet (degrés) ; (x, y, z) = ancre. */
	public static final int SHIELD = 5;
	/** Projectile renvoyé ou arrêté par le bouclier : (x, y, z) = point, a = 1 arrêté / 2 renvoyé. */
	public static final int SHIELD_CATCH = 6;
	/** Lancer de Kaminari / chute du Bajrang Gun : (x, y, z) = point visé, a = rayon, c = technique. */
	public static final int TARGET = 7;
	/** Super saut, course murale, rebond (rediffusés aux autres témoins) : a = MOVE_*, b = force, seed = face. */
	public static final int MOVE = 8;
	/** Commande de test : rejoue une animation sur le joueur sans aucun gameplay (a = Gear5EventPayload.ANIMS index). */
	public static final int TEST_ANIM = 9;

	/** Animations jouables par /minepiece gear5 testanimation. */
	public static final String[] ANIMS = {"eveil", "transition", "sortie", "epuisement", "rire", "etirement", "atterrissage",
			"supersaut", "gigant", "kaminari", "gatling", "bajrang", "combo", "bouclier"};

	public static final int WAVE_PRESS = 0, WAVE_RING = 1, WAVE_BOWL = 2;
	public static final int IMPACT_KAMINARI = 1, IMPACT_BAJRANG = 2, IMPACT_GATLING = 3, IMPACT_COMBO = 4, IMPACT_LIBERATION = 5,
			IMPACT_GIGANT_STEP = 6, IMPACT_TRANSITION = 7;
	public static final int REACT_MELEE = 0, REACT_EXPLOSION = 1, REACT_WALL = 2;
	public static final int MOVE_SUPERJUMP = 1, MOVE_WALLRUN = 2, MOVE_WALLBOUNCE = 3, MOVE_LANDING = 4;

	public static final Type<Gear5EventPayload> TYPE = new Type<>(MinePiece.id("gear5_event"));

	public static final StreamCodec<RegistryFriendlyByteBuf, Gear5EventPayload> CODEC = new StreamCodec<>() {
		@Override
		public Gear5EventPayload decode(RegistryFriendlyByteBuf buf) {
			return new Gear5EventPayload(buf.readVarInt(), buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
					buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readLong(), buf.readInt());
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, Gear5EventPayload p) {
			buf.writeVarInt(p.kind);
			buf.writeVarInt(p.entity);
			buf.writeDouble(p.x);
			buf.writeDouble(p.y);
			buf.writeDouble(p.z);
			buf.writeFloat(p.a);
			buf.writeFloat(p.b);
			buf.writeFloat(p.c);
			buf.writeLong(p.start);
			buf.writeInt(p.seed);
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
