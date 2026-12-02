package minepiece.noah.ability.bara;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Bara Bara no Mi : technique en cours d'un joueur, synchronisée à tous les clients (animations du corps morcelé, effets).
 *  action : voir les constantes ; start : temps de jeu du début ; yaw / pitch : visée au lancement (Poing fusée) ;
 *  dist : distance atteinte par le poing (blocs) ; ax / ay / az : point d'ancrage des pieds (Corps morcelé) ;
 *  scattered : Poing fusée ou Festival lancé PENDANT le Corps morcelé (les jambes restent au sol, à l'ancre, et le haut du
 *  corps continue de voler ; à la fin de la technique, le Corps morcelé reprend).
 */
public record BaraState(int action, long start, float yaw, float pitch, float dist, double ax, double ay, double az, boolean scattered) {
	public static final int ROCKET = 1;      // W : Poing fusée (Bara Bara Hō)
	public static final int SCATTER = 3;     // C : Corps morcelé
	public static final int FESTIVAL = 4;    // X : Bara Bara Festival (rafale des bras, puis tout le corps)
	public static final int TORNADO = 6;     // V : Tornade Bara Bara
	public static final int SPLIT = 7;       // passif : le corps se sépare sous une lame
	public static final int REASSEMBLE = 8;  // fin du Corps morcelé : les morceaux se rassemblent

	// ---- durées (ticks) et moments clés
	/** Poing fusée : armé (le bras recule) jusqu'à LAUNCH, impact à REACH, retour jusqu'à LENGTH. */
	public static final int ROCKET_LAUNCH = 7, ROCKET_REACH = 13, ROCKET_LENGTH = 24;
	/** Festival : séparation, rafale des bras jusqu'à FESTIVAL_ALL, puis tout le corps tourbillonne, rassemblement à la fin. */
	public static final int FESTIVAL_ALL = 30, FESTIVAL_END = 66, FESTIVAL_LENGTH = 76;
	public static final int TORNADO_LENGTH = 120;
	public static final int SPLIT_LENGTH = 10;
	public static final int REASSEMBLE_LENGTH = 12;

	public BaraState(int action, long start, float yaw, float pitch, float dist, double ax, double ay, double az) {
		this(action, start, yaw, pitch, dist, ax, ay, az, false);
	}

	public static final StreamCodec<ByteBuf, BaraState> STREAM_CODEC = new StreamCodec<>() {
		@Override
		public BaraState decode(ByteBuf buf) {
			return new BaraState(ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_LONG.decode(buf),
					ByteBufCodecs.FLOAT.decode(buf), ByteBufCodecs.FLOAT.decode(buf), ByteBufCodecs.FLOAT.decode(buf),
					ByteBufCodecs.DOUBLE.decode(buf), ByteBufCodecs.DOUBLE.decode(buf), ByteBufCodecs.DOUBLE.decode(buf),
					ByteBufCodecs.BOOL.decode(buf));
		}

		@Override
		public void encode(ByteBuf buf, BaraState s) {
			ByteBufCodecs.VAR_INT.encode(buf, s.action());
			ByteBufCodecs.VAR_LONG.encode(buf, s.start());
			ByteBufCodecs.FLOAT.encode(buf, s.yaw());
			ByteBufCodecs.FLOAT.encode(buf, s.pitch());
			ByteBufCodecs.FLOAT.encode(buf, s.dist());
			ByteBufCodecs.DOUBLE.encode(buf, s.ax());
			ByteBufCodecs.DOUBLE.encode(buf, s.ay());
			ByteBufCodecs.DOUBLE.encode(buf, s.az());
			ByteBufCodecs.BOOL.encode(buf, s.scattered());
		}
	};

	public BaraState withDist(float d) {
		return new BaraState(action, start, yaw, pitch, d, ax, ay, az, scattered);
	}

	/** Vrai si les jambes sont restées au sol, à l'ancre (Corps morcelé, ou W / X lancés pendant). */
	public boolean legsAnchored() {
		return action == SCATTER || scattered;
	}

	/** Durée totale (le Corps morcelé dure jusqu'à ce qu'il soit relâché : length = durée maximale). */
	public static int length(int action, int scatterTicks) {
		return switch (action) {
			case ROCKET -> ROCKET_LENGTH;
			case SCATTER -> scatterTicks;
			case FESTIVAL -> FESTIVAL_LENGTH;
			case TORNADO -> TORNADO_LENGTH;
			case SPLIT -> SPLIT_LENGTH;
			case REASSEMBLE -> REASSEMBLE_LENGTH;
			default -> 0;
		};
	}
}
