package minepiece.noah.ability.yami;

import minepiece.noah.MinePiece;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Effets du Black Hole et de la Tornade des Ténèbres (Yami Yami no Mi), envoyés PAR LOTS aux joueurs proches : un seul
 * paquet par tick et par technique, quel que soit le nombre de cases de ténèbres, de blocs aspirés ou de projectiles.
 * Le client dessine tout lui-même (aucune entité par bloc) : client/yami/YamiDarkClient.
 *
 * owner : id réseau du lanceur (une technique par lanceur et par type) ;
 * l     : positions empaquetées (BlockPos.asLong) ;
 * i     : entiers (états de blocs Block.getId, identifiants de projectiles, durées) ;
 * f     : réels (positions précises, vitesses, puissance).
 */
public record YamiDarkPayload(int op, int owner, long[] l, int[] i, float[] f) implements CustomPacketPayload {
	/** Black Hole commence : f = point de contact de la main (x, y, z). */
	public static final int HOLE_START = 1;
	/** Cases de terrain recouvertes (nouvelles ou dont le sol a changé) : l = positions du bloc de sol. */
	public static final int HOLE_CELLS = 2;
	/**
	 * Groupes de blocs engloutis PAR LE BAS (déjà retirés côté serveur : un arbre entier, une plante, un bloc de terrain) :
	 * i = pour chaque groupe [n, n états (-1 = objet)], l = les positions de tous les blocs à la suite,
	 * f = pour chaque groupe [surface des ténèbres, pivot x, pivot z].
	 */
	public static final int HOLE_SINK = 3;
	/** Rayon courant (f[0]) : bord de la marée, pour le retrait. i[0] = 1 pendant le retrait. */
	public static final int HOLE_RADIUS = 4;
	/** Fin du Black Hole : les ténèbres ont disparu. */
	public static final int HOLE_END = 5;
	/** Tornade : f = centre (x, y, z), puissance, rayon, hauteur ; i = états des blocs visibles dans la spirale. */
	public static final int TORNADO_START = 10;
	/** Tornade : déplacement, f = centre (x, y, z), puissance ; i[0] = phase (0 formation, 1 libération, 2 dissipation). */
	public static final int TORNADO_MOVE = 11;
	/** Projectiles lancés : i = (id, état) par projectile, f = (x, y, z, vx, vy, vz) par projectile. */
	public static final int TORNADO_LAUNCH = 12;
	/** Impacts : i = (id, état) par projectile, f = (x, y, z) par impact. */
	public static final int TORNADO_HIT = 13;
	/** Fin de la tornade. */
	public static final int TORNADO_END = 14;
	/** Soleil Noir : charge (début, ou rattrapage) : i = [ticks déjà chargés, chargé à fond], f = [durée de charge, 5 diamètres]. */
	public static final int SUN_CHARGE = 20;
	/** Soleil Noir : charge maximale atteinte (pulsation). */
	public static final int SUN_FULL = 21;
	/** Soleil Noir lancé : i = [id, ticks avant de quitter la main], f = [x, y, z, vx, vy, vz, rayon, charge, rayon d'explosion]. */
	public static final int SUN_THROW = 22;
	/** Soleil Noir : position et vitesse corrigées (départ de la main, clash) ; mêmes champs que SUN_THROW. */
	public static final int SUN_POS = 23;
	/** Soleil Noir : impact (compression puis explosion côté client) ; mêmes champs que SUN_THROW. */
	public static final int SUN_IMPACT = 24;
	/** Soleil Noir : charge interrompue, la sphère se dissipe. */
	public static final int SUN_END = 25;
	/** Soleil Noir lancé supprimé sans explosion (clash perdu, arrêt du serveur) : i = [id]. */
	public static final int SUN_GONE = 26;

	public static final Type<YamiDarkPayload> TYPE = new Type<>(MinePiece.id("yami_dark"));

	public static final StreamCodec<RegistryFriendlyByteBuf, YamiDarkPayload> CODEC = new StreamCodec<>() {
		@Override
		public YamiDarkPayload decode(RegistryFriendlyByteBuf buf) {
			int op = buf.readVarInt();
			int owner = buf.readVarInt();
			long[] l = new long[buf.readVarInt()];
			for (int k = 0; k < l.length; k++) {
				l[k] = buf.readLong();
			}
			int[] i = new int[buf.readVarInt()];
			for (int k = 0; k < i.length; k++) {
				i[k] = buf.readVarInt();
			}
			float[] f = new float[buf.readVarInt()];
			for (int k = 0; k < f.length; k++) {
				f[k] = buf.readFloat();
			}
			return new YamiDarkPayload(op, owner, l, i, f);
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, YamiDarkPayload p) {
			buf.writeVarInt(p.op());
			buf.writeVarInt(p.owner());
			buf.writeVarInt(p.l().length);
			for (long v : p.l()) {
				buf.writeLong(v);
			}
			buf.writeVarInt(p.i().length);
			for (int v : p.i()) {
				buf.writeVarInt(v);
			}
			buf.writeVarInt(p.f().length);
			for (float v : p.f()) {
				buf.writeFloat(v);
			}
		}
	};

	private static final long[] NO_L = new long[0];
	private static final int[] NO_I = new int[0];
	private static final float[] NO_F = new float[0];

	public static YamiDarkPayload of(int op, int owner, long[] l, int[] i, float[] f) {
		return new YamiDarkPayload(op, owner, l == null ? NO_L : l, i == null ? NO_I : i, f == null ? NO_F : f);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
