package minepiece.noah.ability.supa;

/** Durées (ticks) des gestes du Supa Supa no Mi, partagées par le serveur (SupaAbilities) et les clients (SupaAnim, SupaFx). */
public final class SupaTimes {
	/** W Spider : garde immobile, bras croisés, corps d'acier. */
	public static final int SPIDER = 100;
	/** X Sparkling Daisy : élan (mains aux hanches), ruée poignets joints, puis les coupes partent en éventail. */
	public static final int DAISY_WIND = 4, DAISY_LUNGE = 6, DAISY_RELEASE = 10;
	/** C Atomic Spar : bras croisés sur la poitrine, puis X vers le bas ; la zone est réduite en miettes. */
	public static final int SPAR_CROSS = 10, SPAR_SLASH = 10;
	/** V Spiral Hollow : avant-bras en scies tournantes, ruée en rafale de coups de poing. */
	public static final int SPIRAL = 30, SPIRAL_END = 6;

	/** Les lames sortent de la peau (ticks) au début d'une pose et rentrent à la fin. */
	public static final int BLADE_GROW = 3;

	private SupaTimes() {}
}
