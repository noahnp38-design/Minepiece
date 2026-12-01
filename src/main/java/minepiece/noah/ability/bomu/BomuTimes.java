package minepiece.noah.ability.bomu;

/** Durées (ticks) des techniques du Bomu Bomu no Mi, partagées par le serveur et l'animation des clients. */
public final class BomuTimes {
	/** W : la main monte au nez ; la boulette part à NOSE_FLICK. */
	public static final int NOSE_FLICK = 7;
	public static final int NOSE_END = 18;
	/** X : inspiration ; le souffle part à BREATH_BLOW et voyage BREATH_TRAVEL ticks, puis le chapelet d'explosions. */
	public static final int BREATH_BLOW = 9;
	public static final int BREATH_TRAVEL = 8;
	public static final int BREATH_BURSTS = 5;
	public static final int BREATH_END = BREATH_BLOW + BREATH_TRAVEL + BREATH_BURSTS + 4;
	/** C : appel (accroupi) puis ruée d'au plus KICK_DASH ticks ; le coup de pied dure KICK_STRIKE ticks. */
	public static final int KICK_WIND = 4;
	public static final int KICK_DASH = 9;
	public static final int KICK_STRIKE = 11;
	/** V : pose après l'explosion. */
	public static final int KIBAKU_BLAST = 16;

	private BomuTimes() {}
}
