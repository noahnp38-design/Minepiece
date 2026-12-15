package minepiece.noah.ability.gomu.gear5;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;

/**
 * État en cours du Gear 5 (non sauvegardé) : phase et tick de départ, fin de la transformation, technique en cours. Envoyé
 * par le serveur à tous les clients qui voient le joueur, y compris ceux qui arrivent en cours d'animation : chaque client
 * recalcule la phase exacte à partir des ticks de départ (Gear5Timeline).
 *
 * @param phase        Gear5Timeline.NONE / AWAKENING / TRANSITION / ACTIVE / EXITING / EXHAUSTED
 * @param phaseStart   tick de jeu du début de la phase
 * @param phaseEnd     tick de fin de la phase (transition, transformation, sortie, épuisement)
 * @param ability      technique en cours (Gear5Timeline.AB_*)
 * @param abilityStart tick de début de la technique
 * @param abilityData  donnée de la technique (charge, étape : voir Gear5Abilities)
 * @param seed         graine des effets (éclairs, vapeur) : la même chez tous les témoins
 */
public record Gear5State(byte phase, long phaseStart, long phaseEnd, byte ability, long abilityStart, int abilityData, int seed) {
	public static final Gear5State NONE = new Gear5State(Gear5Timeline.NONE, 0L, 0L, Gear5Timeline.AB_NONE, 0L, 0, 0);

	public static final StreamCodec<ByteBuf, Gear5State> STREAM_CODEC = StreamCodec.of((buf, s) -> {
		buf.writeByte(s.phase);
		buf.writeLong(s.phaseStart);
		buf.writeLong(s.phaseEnd);
		buf.writeByte(s.ability);
		buf.writeLong(s.abilityStart);
		buf.writeInt(s.abilityData);
		buf.writeInt(s.seed);
	}, buf -> new Gear5State(buf.readByte(), buf.readLong(), buf.readLong(), buf.readByte(), buf.readLong(), buf.readInt(), buf.readInt()));

	public Gear5State withPhase(byte next, long start) {
		return new Gear5State(next, start, phaseEnd, Gear5Timeline.AB_NONE, 0L, 0, seed);
	}

	public Gear5State withPhaseEnd(long end) {
		return new Gear5State(phase, phaseStart, end, ability, abilityStart, abilityData, seed);
	}

	public Gear5State withAbility(byte ab, long start, int data) {
		return new Gear5State(phase, phaseStart, phaseEnd, ab, start, data, seed);
	}

	public Gear5State withAbilityData(int data) {
		return new Gear5State(phase, phaseStart, phaseEnd, ability, abilityStart, data, seed);
	}

	public boolean transformed() {
		return Gear5Timeline.transformed(phase);
	}

	public boolean active() {
		return phase == Gear5Timeline.ACTIVE;
	}

	/** Ticks écoulés dans la phase (peut être fractionnaire côté client). */
	public double phaseAge(double now) {
		return now - phaseStart;
	}
}
