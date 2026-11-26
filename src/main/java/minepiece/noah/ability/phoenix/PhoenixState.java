package minepiece.noah.ability.phoenix;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * État du Tori Tori no Mi, modèle Phénix, synchronisé à TOUS les clients (même principe que GiraffeState : seulement des
 * instants en temps de jeu ; l'avancement des animations se calcule localement, identique pour tout le monde).
 *
 * @param form       forme active (PhoenixAnim.HUMAN / HYBRID / PHOENIX)
 * @param prev       forme quittée (transition)
 * @param formStart  temps de jeu du début de la transition vers form
 * @param anim       technique en cours (PhoenixAnim.ANIM_*), 0 = aucune
 * @param animStart  temps de jeu du début de la technique
 * @param flight     mode de vol (PhoenixAnim.FLY_*), 0 = au sol
 * @param flightStart temps de jeu du décollage (animation takeoff) ; landStart : dernier atterrissage (animation landing)
 * @param regenStart début de la régénération en cours ; regenEnd : fin prévue ; regenZone : zone touchée (PhoenixAnim.ZONE_*)
 */
public record PhoenixState(int form, int prev, long formStart, int anim, long animStart, int flight, long flightStart, long landStart,
		long regenStart, long regenEnd, int regenZone) {
	public static final PhoenixState HUMAN = new PhoenixState(PhoenixAnim.HUMAN, PhoenixAnim.HUMAN, -10_000L, 0, -10_000L, 0, -10_000L,
			-10_000L, -10_000L, -10_000L, 0);

	public static final Codec<PhoenixState> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("form").forGetter(PhoenixState::form),
			Codec.INT.fieldOf("prev").forGetter(PhoenixState::prev),
			Codec.LONG.fieldOf("form_start").forGetter(PhoenixState::formStart),
			Codec.INT.fieldOf("anim").forGetter(PhoenixState::anim),
			Codec.LONG.fieldOf("anim_start").forGetter(PhoenixState::animStart),
			Codec.INT.fieldOf("flight").forGetter(PhoenixState::flight),
			Codec.LONG.fieldOf("flight_start").forGetter(PhoenixState::flightStart),
			Codec.LONG.fieldOf("land_start").forGetter(PhoenixState::landStart),
			Codec.LONG.fieldOf("regen_start").forGetter(PhoenixState::regenStart),
			Codec.LONG.fieldOf("regen_end").forGetter(PhoenixState::regenEnd),
			Codec.INT.fieldOf("regen_zone").forGetter(PhoenixState::regenZone)
	).apply(i, PhoenixState::new));
	public static final StreamCodec<ByteBuf, PhoenixState> STREAM_CODEC = ByteBufCodecs.fromCodec(CODEC);

	public PhoenixState withForm(int newForm, long now) {
		return new PhoenixState(newForm, form, now, anim, animStart, flight, flightStart, landStart, regenStart, regenEnd, regenZone);
	}

	public PhoenixState withFormFrom(int newForm, int from, long now) {
		return new PhoenixState(newForm, from, now, 0, -10_000L, flight, flightStart, landStart, regenStart, regenEnd, regenZone);
	}

	public PhoenixState withAnim(int newAnim, long now) {
		return new PhoenixState(form, prev, formStart, newAnim, now, flight, flightStart, landStart, regenStart, regenEnd, regenZone);
	}

	public PhoenixState withFlight(int mode, long now) {
		boolean takeoff = flight == PhoenixAnim.FLY_NONE && mode != PhoenixAnim.FLY_NONE;
		boolean land = flight != PhoenixAnim.FLY_NONE && mode == PhoenixAnim.FLY_NONE;
		return new PhoenixState(form, prev, formStart, anim, animStart, mode, takeoff ? now : flightStart, land ? now : landStart,
				regenStart, regenEnd, regenZone);
	}

	public PhoenixState withRegen(long start, long end, int zone) {
		return new PhoenixState(form, prev, formStart, anim, animStart, flight, flightStart, landStart, start, end, zone);
	}

	public boolean flying() {
		return flight != PhoenixAnim.FLY_NONE;
	}
}
