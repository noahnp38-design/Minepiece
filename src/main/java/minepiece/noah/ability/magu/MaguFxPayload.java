package minepiece.noah.ability.magu;

import minepiece.noah.MinePiece;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Serveur -> client : effets du Magu Magu no Mi. Le serveur calcule les trajectoires, les collisions (continues) et les
 * dégâts ; il envoie l'apparition d'un objet suivi (id), ses positions réelles (le client interpole et corrige), puis sa
 * fin au point d'impact RÉEL. Les modèles 3D, la matière en fusion et les particules sont rendus côté client
 * (client/magu).
 *
 * @param kind  type (constantes ci-dessous)
 * @param id    objet suivi (poing, chien, météore), 0 pour un effet ponctuel
 * @param vx    vitesse (blocs / tick), direction ou normale selon le type
 * @param a     taille principale (échelle, rayon)
 * @param b     paramètre secondaire (type d'objet, état)
 * @param owner identifiant réseau du lanceur (-1 si aucun)
 * @param ticks durée, graine ou âge
 */
public record MaguFxPayload(int kind, int id, double x, double y, double z, float vx, float vy, float vz, float a, float b, int owner,
		int ticks) implements CustomPacketPayload {
	/** Objets suivis (b de SHOT_SPAWN). */
	public static final int OBJ_FIST = 0, OBJ_HOUND = 1, OBJ_METEOR = 2;

	/** Un objet apparaît (pos, vitesse, a = échelle, b = OBJ_*, ticks = graine). */
	public static final int SHOT_SPAWN = 1;
	/** Position réelle de l'objet id (pos, vitesse) : correction de la trajectoire prédite. */
	public static final int SHOT_MOVE = 2;
	/** Fin de l'objet id au point d'impact réel (pos, v = normale, a = rayon de l'explosion, b = OBJ_*, ticks = 1 si touché). */
	public static final int SHOT_END = 3;
	/** Le chien id referme la mâchoire au contact (pos, v = direction) : l'explosion suit ticks ticks plus tard. */
	public static final int HOUND_BITE = 4;
	/** Annonce au sol d'un impact de météore (pos, a = rayon, ticks = délai avant l'impact). */
	public static final int INDICATOR = 5;
	/** Flaque de magma temporaire (pos, a = rayon, ticks = durée, owner = graine). */
	public static final int PUDDLE = 6;
	/** Meigo : explosion concentrée au contact (pos, v = direction du coup, a = rayon, b = 1 si une cible a été touchée). */
	public static final int MEIGO_HIT = 7;
	/** Ryusei Kazan : la fumée assombrit le ciel au-dessus de la zone (pos = centre, a = rayon, ticks = durée). */
	public static final int SKY_SMOKE = 8;
	/** Passif Logia : un coup traverse le corps de magma (pos, v = direction) : gouttes et vapeur. */
	public static final int LOGIA_SPLASH = 9;
	/** Magma qui se fige au contact de l'eau (pos) : vapeur. */
	public static final int STEAM = 10;

	public static final Type<MaguFxPayload> TYPE = new Type<>(MinePiece.id("magu_fx"));

	public static final StreamCodec<RegistryFriendlyByteBuf, MaguFxPayload> CODEC = new StreamCodec<>() {
		@Override
		public MaguFxPayload decode(RegistryFriendlyByteBuf buf) {
			return new MaguFxPayload(buf.readVarInt(), buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
					buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readVarInt(), buf.readVarInt());
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, MaguFxPayload p) {
			buf.writeVarInt(p.kind());
			buf.writeVarInt(p.id());
			buf.writeDouble(p.x());
			buf.writeDouble(p.y());
			buf.writeDouble(p.z());
			buf.writeFloat(p.vx());
			buf.writeFloat(p.vy());
			buf.writeFloat(p.vz());
			buf.writeFloat(p.a());
			buf.writeFloat(p.b());
			buf.writeVarInt(p.owner());
			buf.writeVarInt(p.ticks());
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
