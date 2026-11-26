package minepiece.noah.ability.gura;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Gura Gura no Mi : technique en cours d'un joueur, synchronisée à tous les clients (animations des bras, sphères de
 * vibrations, vagues du Tsunami). Toutes les durées et les moments clés sont ici : le serveur (dégâts) et les clients
 * (animations, effets) suivent exactement la même chronologie.
 *
 *  action : voir les constantes ; start : temps de jeu du début ; yaw / pitch : visée au lancement ;
 *  ox / oy / oz : origine (pieds du joueur au lancement ; pour le Tsunami, oy = niveau de la surface de l'eau) ;
 *  seed : graine des motifs (fissures, débris) identique pour tous ; power : puissance (maîtrise, Haki) pour la taille des effets.
 */
public record GuraState(int action, long start, float yaw, float pitch, double ox, double oy, double oz, int seed, float power) {
	// Les 4 techniques (touches W, X, C, V)
	public static final int AIR_CRACK = 1;   // W : Shima Yurashi, coup de poing qui fracture l'air
	public static final int GRAB = 2;        // X : Kabutowari, saisie par la tête et écrasement au sol
	public static final int RING = 3;        // C : Gekishin, séisme circulaire en trois pulsations
	public static final int TSUNAMI = 4;     // V : Kaishin, pose ultime, double fissure, tsunami

	/** Technique de chaque touche (slot 0 = W, 1 = X, 2 = C, 3 = V). */
	public static int actionOf(int slot) {
		return switch (slot) {
			case 0 -> AIR_CRACK;
			case 1 -> GRAB;
			case 2 -> RING;
			default -> TSUNAMI;
		};
	}

	// ---- W : légère préparation, coup de poing puissant dans le vide, poing qui reste à l'impact, recul ; l'onde file
	//      derrière la fracture et détruit tout sur sa ligne
	public static final int CRACK_CHARGE = 8, CRACK_HIT = 10, CRACK_HOLD = 18, CRACK_WAVE_END = 26, CRACK_LENGTH = 34;
	// ---- X : élan vers la cible, saisie par la tête, soulevée, plaquée au sol, maintenue écrasée, relâchée
	public static final int GRAB_CATCH = 5, GRAB_LIFT = 14, GRAB_SLAM = 19, GRAB_RELEASE = 32, GRAB_LENGTH = 38;
	// ---- C : ancrage bras écartés, poings levés, double frappe au sol ; trois pulsations de plus en plus larges
	public static final int RING_CHARGE = 14, RING_HIT = 18, RING_PULSE = 7, RING_PULSES = 3, RING_LENGTH = 48;
	/** C : durée d'expansion d'une pulsation. */
	public static final int RING_EXPAND = 12;
	// ---- V : pose dominante bras écartés, l'air se fissure à gauche puis à droite près des poings, la mer tremble,
	//      les vagues colossales montent, avancent en écrasant tout puis s'abattent
	public static final int TSU_LEFT = 18, TSU_RIGHT = 26, TSU_RISE = 34, TSU_MOVE = 58, TSU_CRASH = 120, TSU_LENGTH = 142;

	public static final StreamCodec<ByteBuf, GuraState> STREAM_CODEC = new StreamCodec<>() {
		@Override
		public GuraState decode(ByteBuf buf) {
			return new GuraState(ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_LONG.decode(buf),
					ByteBufCodecs.FLOAT.decode(buf), ByteBufCodecs.FLOAT.decode(buf),
					ByteBufCodecs.DOUBLE.decode(buf), ByteBufCodecs.DOUBLE.decode(buf), ByteBufCodecs.DOUBLE.decode(buf),
					ByteBufCodecs.INT.decode(buf), ByteBufCodecs.FLOAT.decode(buf));
		}

		@Override
		public void encode(ByteBuf buf, GuraState s) {
			ByteBufCodecs.VAR_INT.encode(buf, s.action());
			ByteBufCodecs.VAR_LONG.encode(buf, s.start());
			ByteBufCodecs.FLOAT.encode(buf, s.yaw());
			ByteBufCodecs.FLOAT.encode(buf, s.pitch());
			ByteBufCodecs.DOUBLE.encode(buf, s.ox());
			ByteBufCodecs.DOUBLE.encode(buf, s.oy());
			ByteBufCodecs.DOUBLE.encode(buf, s.oz());
			ByteBufCodecs.INT.encode(buf, s.seed());
			ByteBufCodecs.FLOAT.encode(buf, s.power());
		}
	};

	public static int length(int action) {
		return switch (action) {
			case GRAB -> GRAB_LENGTH;
			case AIR_CRACK -> CRACK_LENGTH;
			case RING -> RING_LENGTH;
			case TSUNAMI -> TSU_LENGTH;
			default -> 0;
		};
	}

	// ------------------------------------------------------------------ géométrie partagée du Tsunami

	/** Distance (blocs) entre le joueur et le point où les vagues s'abattent. */
	public static final double TSU_TARGET = 34.0;
	/** Écart latéral de départ des deux vagues. */
	public static final double TSU_SIDE = 20.0;
	/** Demi-largeur d'une vague (blocs). */
	public static final double TSU_HALF_WIDTH = 12.0;

	/**
	 * Centre du front de la vague (side = -1 gauche, +1 droite) au temps t : x, z, direction de déplacement (dx, dz) et
	 * avancement 0..1 (0 = point de départ, 1 = point d'impact). Identique côté serveur (collisions) et client (rendu).
	 */
	public double[] waveFront(int side, float t) {
		double yr = Math.toRadians(yaw);
		double fx = -Math.sin(yr), fz = Math.cos(yr);       // devant
		double rx = -fz, rz = fx;                           // droite
		double sx = ox + rx * side * TSU_SIDE + fx * 3.0, sz = oz + rz * side * TSU_SIDE + fz * 3.0;
		double tx = ox + fx * TSU_TARGET + rx * side * 2.0, tz = oz + fz * TSU_TARGET + rz * side * 2.0;
		double dx = tx - sx, dz = tz - sz;
		double len = Math.sqrt(dx * dx + dz * dz);
		double k = Math.max(0.0, Math.min(1.0, (t - TSU_MOVE) / (double) (TSU_CRASH - TSU_MOVE)));
		k = k * k * (3 - 2 * k) * 0.35 + k * 0.65;          // accélère un peu au départ, ralentit à l'impact
		return new double[] {sx + dx * k, sz + dz * k, dx / len, dz / len, k};
	}

	/** Hauteur de la vague (blocs) au temps t. */
	public float waveHeight(float t) {
		float max = 15.0F + 5.0F * Math.min(1.0F, power - 1.0F);          // plus hautes que les bâtiments
		if (t < TSU_RISE) return 0.0F;
		if (t < TSU_MOVE) {
			float k = (t - TSU_RISE) / (TSU_MOVE - TSU_RISE);
			return max * k * k * (3 - 2 * k);
		}
		if (t < TSU_CRASH) return max;
		float k = Math.min(1.0F, (t - TSU_CRASH) / (TSU_LENGTH - TSU_CRASH));
		return max * (1.0F - k * k);
	}
}
