package minepiece.noah.ability.neko;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import minepiece.noah.MinePiece;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Neko Neko no Mi, modèle Léopard : forme d'un joueur et technique en cours, synchronisées à TOUS les clients (chacun voit
 * la métamorphose et les attaques des autres). Seuls des instants passent par le réseau : l'avancement de la métamorphose
 * et des animations se calcule sur chaque client (NekoForms, NekoMoves), sans paquet à chaque tick. Non sauvegardé : une
 * déconnexion ramène à la forme humaine.
 *
 * @param form      forme visée (NekoForms.HUMAN / HYBRID / LEOPARD)
 * @param prev      forme quittée (la métamorphose part d'elle)
 * @param formStart temps de jeu où la métamorphose vers "form" a commencé
 * @param move      dernière technique lancée (NekoMoves ; elle se termine seule au bout de NekoMoves.ticks)
 * @param moveStart temps de jeu où elle a commencé
 * @param moveYaw   direction (lacet, degrés) visée au lancement : le modèle se tourne vers elle pendant l'attaque
 * @param target    entité saisie par la technique (identifiant réseau ; -1 : aucune) : la longue queue du Rokuōgan s'enroule
 *                  autour d'elle sur chaque client
 */
public record NekoState(int form, int prev, long formStart, int move, long moveStart, float moveYaw, int target) {
	public static final NekoState HUMAN = new NekoState(NekoForms.HUMAN, NekoForms.HUMAN, -10_000L);

	public NekoState(int form, int prev, long formStart) {
		this(form, prev, formStart, NekoMoves.NONE, -10_000L, 0.0F, -1);
	}

	public NekoState withMove(int move, long start, float yaw) {
		return new NekoState(form, prev, formStart, move, start, yaw, -1);
	}

	public NekoState withMove(int move, long start, float yaw, int target) {
		return new NekoState(form, prev, formStart, move, start, yaw, target);
	}

	public static final Codec<NekoState> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("form").forGetter(NekoState::form),
			Codec.INT.fieldOf("prev").forGetter(NekoState::prev),
			Codec.LONG.fieldOf("form_start").forGetter(NekoState::formStart),
			Codec.INT.optionalFieldOf("move", NekoMoves.NONE).forGetter(NekoState::move),
			Codec.LONG.optionalFieldOf("move_start", -10_000L).forGetter(NekoState::moveStart),
			Codec.FLOAT.optionalFieldOf("move_yaw", 0.0F).forGetter(NekoState::moveYaw),
			Codec.INT.optionalFieldOf("target", -1).forGetter(NekoState::target)
	).apply(i, NekoState::new));
	public static final StreamCodec<ByteBuf, NekoState> STREAM_CODEC = ByteBufCodecs.fromCodec(CODEC);

	/** Attachement (déclaré ici pour ne pas toucher au registre commun) ; chargé par NekoAbilities.init() des deux côtés. */
	public static final AttachmentType<NekoState> TYPE = AttachmentRegistry.<NekoState>create(
			MinePiece.id("neko"),
			builder -> builder.syncWith(STREAM_CODEC, AttachmentSyncPredicate.all())
	);
}
