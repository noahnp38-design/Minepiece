package minepiece.noah.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Points de statistiques du joueur : les points libres (gagnés en montant de niveau) et les points placés dans chaque stat.
 * Ordre des stats (identifiants envoyés par le client) : 0 HP, 1 Épée, 2 Pistolet, 3 Fruit, 4 Mêlée.
 */
public record PlayerStats(int points, int hp, int sword, int gun, int fruit, int melee) {
	public static final int HP = 0, SWORD = 1, GUN = 2, FRUIT = 3, MELEE = 4, COUNT = 5;
	public static final PlayerStats EMPTY = new PlayerStats(0, 0, 0, 0, 0, 0);

	public static final Codec<PlayerStats> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.optionalFieldOf("points", 0).forGetter(PlayerStats::points),
			Codec.INT.optionalFieldOf("hp", 0).forGetter(PlayerStats::hp),
			Codec.INT.optionalFieldOf("sword", 0).forGetter(PlayerStats::sword),
			Codec.INT.optionalFieldOf("gun", 0).forGetter(PlayerStats::gun),
			Codec.INT.optionalFieldOf("fruit", 0).forGetter(PlayerStats::fruit),
			Codec.INT.optionalFieldOf("melee", 0).forGetter(PlayerStats::melee)
	).apply(i, PlayerStats::new));

	public static final StreamCodec<ByteBuf, PlayerStats> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, PlayerStats::points,
			ByteBufCodecs.VAR_INT, PlayerStats::hp,
			ByteBufCodecs.VAR_INT, PlayerStats::sword,
			ByteBufCodecs.VAR_INT, PlayerStats::gun,
			ByteBufCodecs.VAR_INT, PlayerStats::fruit,
			ByteBufCodecs.VAR_INT, PlayerStats::melee,
			PlayerStats::new
	);

	public PlayerStats {
		points = Math.max(0, points);
		hp = Math.max(0, hp);
		sword = Math.max(0, sword);
		gun = Math.max(0, gun);
		fruit = Math.max(0, fruit);
		melee = Math.max(0, melee);
	}

	public int get(int stat) {
		return switch (stat) {
			case HP -> hp;
			case SWORD -> sword;
			case GUN -> gun;
			case FRUIT -> fruit;
			case MELEE -> melee;
			default -> 0;
		};
	}

	/** Copie avec une stat augmentée de amount et autant de points libres en moins. */
	public PlayerStats spend(int stat, int amount) {
		return new PlayerStats(points - amount,
				hp + (stat == HP ? amount : 0),
				sword + (stat == SWORD ? amount : 0),
				gun + (stat == GUN ? amount : 0),
				fruit + (stat == FRUIT ? amount : 0),
				melee + (stat == MELEE ? amount : 0));
	}

	public PlayerStats withPoints(int newPoints) {
		return new PlayerStats(newPoints, hp, sword, gun, fruit, melee);
	}
}
