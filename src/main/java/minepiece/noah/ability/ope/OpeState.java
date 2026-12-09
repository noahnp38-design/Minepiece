package minepiece.noah.ability.ope;

import java.util.List;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import minepiece.noah.MinePiece;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.phys.Vec3;

/**
 * Ope Ope no Mi (Trafalgar Law) : la ROOM d'un joueur, synchronisée à TOUS les clients (chacun voit le dôme des autres).
 * Seuls des instants passent par le réseau : la croissance du dôme pendant que B est maintenue se calcule sur chaque
 * client à partir de growStart. Non sauvegardé : une déconnexion ferme la ROOM.
 *
 * @param open        ROOM ouverte
 * @param x           centre (pieds du joueur à l'ouverture : la moitié basse de la sphère est sous terre, on voit un dôme)
 * @param r0          rayon au début de la croissance
 * @param growStart   temps de jeu du début de la croissance (= ouverture)
 * @param growing     B encore maintenue : le rayon grandit jusqu'à MAX_RADIUS
 * @param radius      rayon fixé (quand growing est faux)
 * @param end         temps de jeu où la ROOM se referme d'elle-même
 * @param closed      temps de jeu de la fermeture (fondu du dôme côté client), 0 si jamais fermée
 * @param cooldownEnd temps de jeu où une nouvelle ROOM est permise (bandeau de la barre des techniques)
 * @param held        entités tenues par Takt (identifiants réseau) : halo bleu autour d'elles sur chaque client
 */
public record OpeState(boolean open, double x, double y, double z, float r0, long growStart, boolean growing, float radius,
		long end, long closed, long cooldownEnd, List<Integer> held) {
	/** Rayon de départ (blocs). */
	public static final float MIN_RADIUS = 10.0F;
	/** Rayon maximal (blocs). */
	public static final float MAX_RADIUS = 30.0F;
	/** Croissance par tick pendant que B est maintenue : 10 -> 30 blocs en 2 s. */
	public static final float GROW_PER_TICK = 0.5F;
	/** Durée d'une ROOM : 40 s. */
	public static final int DURATION = 800;
	/** Recharge après la fermeture : 20 s. */
	public static final int COOLDOWN = 400;

	public static final OpeState NONE = new OpeState(false, 0, 0, 0, MIN_RADIUS, -10_000L, false, MIN_RADIUS, 0L, 0L, 0L, List.of());

	/** Rayon au temps t (temps de jeu, fractions de tick permises côté client). */
	public float radiusAt(double t) {
		if (!growing) {
			return radius;
		}
		return (float) Math.min(MAX_RADIUS, r0 + GROW_PER_TICK * Math.max(0.0, t - growStart));
	}

	public Vec3 center() {
		return new Vec3(x, y, z);
	}

	/** Temps de jeu de l'ouverture (la croissance part de l'ouverture ; ne dépend pas de la fin, qui peut être prolongée). */
	public long openedAt() {
		return growStart;
	}

	/** Vrai si pos est dans la ROOM ouverte au temps t. */
	public boolean contains(Vec3 pos, double t) {
		if (!open) {
			return false;
		}
		float r = radiusAt(t);
		return pos.distanceToSqr(x, y, z) <= (double) r * r;
	}

	public OpeState withHeld(List<Integer> ids) {
		return new OpeState(open, x, y, z, r0, growStart, growing, radius, end, closed, cooldownEnd, List.copyOf(ids));
	}

	public static final Codec<OpeState> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.BOOL.fieldOf("open").forGetter(OpeState::open),
			Codec.DOUBLE.fieldOf("x").forGetter(OpeState::x),
			Codec.DOUBLE.fieldOf("y").forGetter(OpeState::y),
			Codec.DOUBLE.fieldOf("z").forGetter(OpeState::z),
			Codec.FLOAT.fieldOf("r0").forGetter(OpeState::r0),
			Codec.LONG.fieldOf("grow_start").forGetter(OpeState::growStart),
			Codec.BOOL.fieldOf("growing").forGetter(OpeState::growing),
			Codec.FLOAT.fieldOf("radius").forGetter(OpeState::radius),
			Codec.LONG.fieldOf("end").forGetter(OpeState::end),
			Codec.LONG.fieldOf("closed").forGetter(OpeState::closed),
			Codec.LONG.fieldOf("cooldown_end").forGetter(OpeState::cooldownEnd),
			Codec.INT.listOf().optionalFieldOf("held", List.of()).forGetter(OpeState::held)
	).apply(i, OpeState::new));
	public static final StreamCodec<ByteBuf, OpeState> STREAM_CODEC = ByteBufCodecs.fromCodec(CODEC);

	/** Attachement (déclaré ici pour ne pas toucher au registre commun) ; chargé par OpeAbilities.init() des deux côtés. */
	public static final AttachmentType<OpeState> TYPE = AttachmentRegistry.<OpeState>create(
			MinePiece.id("ope_room"),
			builder -> builder.syncWith(STREAM_CODEC, AttachmentSyncPredicate.all())
	);
}
