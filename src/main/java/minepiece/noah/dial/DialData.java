package minepiece.noah.dial;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Données d'UN Dial, rangées dans l'objet lui-même (composant minepiece:dial) : elles le suivent partout (au sol, dans un
 * coffre, échangé, dans un emplacement de Dial) et sont sauvegardées avec lui.
 *  - energy : énergie stockée (unité du Dial, voir DialType.capacity) ;
 *  - cooldownUntil : temps de jeu de fin de recharge (0 = prêt) ;
 *  - wear : usages consommés (la coquille se brise à DialType.durability) ;
 *  - mode : Lamp (0 éteint, 1 faible, 2 maximum) ;
 *  - timer : temps de jeu de la prochaine recharge automatique (Jet : prochaine charge ; Milky : prochain nuage) ;
 *  - action / actionUntil : état visuel en cours (absorbe, relâche...) jusqu'à ce temps de jeu, pour le rendu.
 * Le type du Dial n'est PAS stocké : c'est l'objet (minepiece:impact_dial...) qui le donne.
 */
public record DialData(float energy, long cooldownUntil, int wear, int mode, long timer, int action, long actionUntil) {
	public static final int ACT_NONE = 0, ACT_ABSORB = 1, ACT_RELEASE = 2, ACT_CHANNEL = 3, ACT_RECORD = 4, ACT_PLAY = 5;

	public static final DialData EMPTY = new DialData(0.0F, 0L, 0, 0, 0L, ACT_NONE, 0L);

	public static final Codec<DialData> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.FLOAT.optionalFieldOf("energy", 0.0F).forGetter(DialData::energy),
			Codec.LONG.optionalFieldOf("cooldown_until", 0L).forGetter(DialData::cooldownUntil),
			Codec.INT.optionalFieldOf("wear", 0).forGetter(DialData::wear),
			Codec.INT.optionalFieldOf("mode", 0).forGetter(DialData::mode),
			Codec.LONG.optionalFieldOf("timer", 0L).forGetter(DialData::timer),
			Codec.INT.optionalFieldOf("action", ACT_NONE).forGetter(DialData::action),
			Codec.LONG.optionalFieldOf("action_until", 0L).forGetter(DialData::actionUntil)
	).apply(i, DialData::new));

	public static final StreamCodec<ByteBuf, DialData> STREAM_CODEC = StreamCodec.of((buf, d) -> {
		buf.writeFloat(d.energy);
		ByteBufCodecs.VAR_LONG.encode(buf, d.cooldownUntil);
		ByteBufCodecs.VAR_INT.encode(buf, d.wear);
		ByteBufCodecs.VAR_INT.encode(buf, d.mode);
		ByteBufCodecs.VAR_LONG.encode(buf, d.timer);
		ByteBufCodecs.VAR_INT.encode(buf, d.action);
		ByteBufCodecs.VAR_LONG.encode(buf, d.actionUntil);
	}, buf -> new DialData(buf.readFloat(), ByteBufCodecs.VAR_LONG.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
			ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_LONG.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
			ByteBufCodecs.VAR_LONG.decode(buf)));

	public DialData withEnergy(float e) {
		return new DialData(e, cooldownUntil, wear, mode, timer, action, actionUntil);
	}

	public DialData withCooldown(long until) {
		return new DialData(energy, until, wear, mode, timer, action, actionUntil);
	}

	public DialData withWear(int w) {
		return new DialData(energy, cooldownUntil, w, mode, timer, action, actionUntil);
	}

	public DialData withMode(int m) {
		return new DialData(energy, cooldownUntil, wear, m, timer, action, actionUntil);
	}

	public DialData withTimer(long t) {
		return new DialData(energy, cooldownUntil, wear, mode, t, action, actionUntil);
	}

	public DialData withAction(int a, long until) {
		return new DialData(energy, cooldownUntil, wear, mode, timer, a, until);
	}

	/** Action visible à ce temps de jeu (sinon ACT_NONE). */
	public int actionAt(long gameTime) {
		return gameTime < actionUntil ? action : ACT_NONE;
	}
}
