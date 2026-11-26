package minepiece.noah.ability.bara;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Bara Bara no Mi : technique en cours d'un joueur, synchronisée à tous les clients (animations du corps morcelé, effets).
 *  action : voir les constantes ; start : temps de jeu du début ; yaw / pitch : visée au lancement (Poing fusée) ;
 *  dist : distance atteinte par le poing (blocs) ; ax / ay / az : point d'ancrage des pieds (Corps morcelé).
 */
public record BaraState(int action, long start, float yaw, float pitch, float dist, double ax, double ay, double az) {
	public static final int ROCKET = 1;      // Poing fusée
	public static final int BARRAGE = 2;     // Rafale de membres
	public static final int SCATTER = 3;     // Corps morcelé
	public static final int FESTIVAL = 4;    // Bara Bara Festival
	public static final int CAR = 5;         // Bara Bara Car
	public static final int TORNADO = 6;     // Tornade Bara Bara
	public static final int SPLIT = 7;       // passif : le corps se sépare sous une lame
	public static final int REASSEMBLE = 8;  // fin du Corps morcelé : les morceaux se rassemblent

	// ---- durées (ticks) et moments clés
	public static final int ROCKET_LAUNCH = 6, ROCKET_REACH = 14, ROCKET_LENGTH = 24;
	public static final int BARRAGE_LENGTH = 60;
	public static final int FESTIVAL_LENGTH = 70;
	public static final int CAR_LENGTH = 60;
	public static final int TORNADO_LENGTH = 120;
	public static final int SPLIT_LENGTH = 10;
	public static final int REASSEMBLE_LENGTH = 12;

	public static final StreamCodec<ByteBuf, BaraState> STREAM_CODEC = new StreamCodec<>() {
		@Override
		public BaraState decode(ByteBuf buf) {
			return new BaraState(ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_LONG.decode(buf),
					ByteBufCodecs.FLOAT.decode(buf), ByteBufCodecs.FLOAT.decode(buf), ByteBufCodecs.FLOAT.decode(buf),
					ByteBufCodecs.DOUBLE.decode(buf), ByteBufCodecs.DOUBLE.decode(buf), ByteBufCodecs.DOUBLE.decode(buf));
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
		}
	};

	public BaraState withDist(float d) {
		return new BaraState(action, start, yaw, pitch, d, ax, ay, az);
	}

	/** Durée totale (le Corps morcelé dure jusqu'à ce qu'il soit relâché : length = durée maximale). */
	public static int length(int action, int scatterTicks) {
		return switch (action) {
			case ROCKET -> ROCKET_LENGTH;
			case BARRAGE -> BARRAGE_LENGTH;
			case SCATTER -> scatterTicks;
			case FESTIVAL -> FESTIVAL_LENGTH;
			case CAR -> CAR_LENGTH;
			case TORNADO -> TORNADO_LENGTH;
			case SPLIT -> SPLIT_LENGTH;
			case REASSEMBLE -> REASSEMBLE_LENGTH;
			default -> 0;
		};
	}
}
