package minepiece.noah.network;

import minepiece.noah.MinePiece;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Serveur -> client : effets du Soru Soru no Mi (rendus par client/soru/SoruFx). Le serveur décide des cibles et des
 * dégâts ; le client dessine le feu de Prometheus, la foudre de Zeus et déplace les homies.
 *
 * @param kind  type (constantes ci-dessous)
 * @param owner identifiant réseau du lanceur
 * @param x     point de départ (voir chaque type)
 * @param x2    point d'arrivée ou direction (voir chaque type)
 * @param a     paramètre principal
 * @param b     paramètre secondaire
 * @param c     paramètre tertiaire
 * @param ticks durée
 */
public record SoruFxPayload(int kind, int owner, double x, double y, double z, double x2, double y2, double z2, float a, float b,
		float c, int ticks) implements CustomPacketPayload {
	/**
	 * Éclair violet zigzag de pos à pos2 ; a = épaisseur ; b = 1 : part de Zeus (position dessinée côté client), 2 : du nuage
	 * d'orage géant ; c = 1 : rayon (Thunder Lance) entouré d'éclairs en spirale.
	 */
	public static final int BOLT = 1;
	/** Zeus de owner fonce vers pos2 et y reste pendant ticks, puis revient à l'épaule. */
	public static final int ZEUS_GO = 2;
	/** Raitei : Zeus de owner devient un énorme nuage d'orage (taille a) au-dessus de lui (hauteur b) pendant ticks. */
	public static final int STORM = 3;
	/** Impact de foudre en pos (taille a) : éclair de lumière, onde au sol, sol brûlé, étincelles, secousse. */
	public static final int THUNDER_HIT = 4;
	/** Heavenly Fire : boule de feu de pos (ou de Prometheus si b = 1) vers pos2, taille a, en ticks. */
	public static final int FIREBALL = 5;
	/** Explosion de feu en pos (taille a) : dôme de flammes, onde, braises, sol brûlé, secousse. */
	public static final int FIRE_BLAST = 6;
	/** Vague de flammes : de pos dans la direction pos2 (unitaire), longueur a, demi-largeur finale b, en ticks. */
	public static final int FLAME_WAVE = 7;
	/** Prometheus de owner fonce vers pos2 (taille a, vitesse b) et y reste pendant ticks. */
	public static final int PROM_GO = 8;
	/** Soleil Ardent : Prometheus de owner grandit (taille a) au-dessus de lui (hauteur b) pendant ticks. */
	public static final int PROM_SUN = 9;
	/** Traînée de feu au sol de pos à pos2, qui brûle pendant ticks. */
	public static final int FIRE_TRAIL = 10;
	/** Anneau de flammes qui s'étend de pos jusqu'au rayon a en ticks. */
	public static final int FIRE_RING = 11;
	/** Zeus de owner crépite de plus en plus fort pendant ticks (charge, intensité a). */
	public static final int ZEUS_CHARGE = 12;
	/** Soleil Ardent : Prometheus de owner se place au-dessus de lui, grossit (taille a) et concentre son feu pendant ticks. */
	public static final int SUN_CHARGE = 13;
	/**
	 * Soleil Ardent : laser de feu de Prometheus de owner vers pos2 (renvoyé chaque tick tant qu'il dure) ; a = puissance 0..1,
	 * b = 1 : touche un bloc (sol brûlé), c = 1 : le laser s'éteint (en ticks).
	 */
	public static final int SUN_BEAM = 14;

	public static final Type<SoruFxPayload> TYPE = new Type<>(MinePiece.id("soru_fx"));

	public static final StreamCodec<RegistryFriendlyByteBuf, SoruFxPayload> CODEC = new StreamCodec<>() {
		@Override
		public SoruFxPayload decode(RegistryFriendlyByteBuf buf) {
			return new SoruFxPayload(buf.readVarInt(), buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
					buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readVarInt());
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, SoruFxPayload p) {
			buf.writeVarInt(p.kind());
			buf.writeVarInt(p.owner());
			buf.writeDouble(p.x());
			buf.writeDouble(p.y());
			buf.writeDouble(p.z());
			buf.writeDouble(p.x2());
			buf.writeDouble(p.y2());
			buf.writeDouble(p.z2());
			buf.writeFloat(p.a());
			buf.writeFloat(p.b());
			buf.writeFloat(p.c());
			buf.writeVarInt(p.ticks());
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
