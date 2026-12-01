package minepiece.noah.ability.giraffe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Etat du Ushi Ushi no Mi d'un joueur, synchronisé à TOUS les clients (pour voir la transformation et les attaques des autres).
 * Le client ne reçoit que des instants (temps de jeu) et la visée de l'attaque : l'avancement des animations et la forme du
 * cou se calculent localement avec les mêmes fonctions que le serveur (GiraffeAnim), sans paquet à chaque tick.
 *
 * @param form      forme active (voir GiraffeAnim.HUMAN / HYBRID / GIRAFFE)
 * @param prev      forme quittée (sert à la transition)
 * @param formStart temps de jeu où la transition vers "form" a commencé
 * @param anim      attaque en cours (GiraffeAnim.ANIM_*), 0 = aucune
 * @param animStart temps de jeu où l'attaque a commencé
 * @param yaw       lacet de la visée (degrés, comme Entity.getYRot) : le corps reste tourné vers l'attaque
 * @param pitch     tangage de la visée (degrés, positif = vers le bas, comme Entity.getXRot)
 * @param limit     Kirimanjaro : longueur maximale du cou avant un mur (blocs), 0 = pas encore tiré
 */
public record GiraffeState(int form, int prev, long formStart, int anim, long animStart, float yaw, float pitch, float limit) {
	public static final GiraffeState HUMAN = new GiraffeState(GiraffeAnim.HUMAN, GiraffeAnim.HUMAN, -10_000L, 0, -10_000L, 0.0F, 0.0F, 0.0F);

	public static final Codec<GiraffeState> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("form").forGetter(GiraffeState::form),
			Codec.INT.fieldOf("prev").forGetter(GiraffeState::prev),
			Codec.LONG.fieldOf("form_start").forGetter(GiraffeState::formStart),
			Codec.INT.fieldOf("anim").forGetter(GiraffeState::anim),
			Codec.LONG.fieldOf("anim_start").forGetter(GiraffeState::animStart),
			Codec.FLOAT.optionalFieldOf("yaw", 0.0F).forGetter(GiraffeState::yaw),
			Codec.FLOAT.optionalFieldOf("pitch", 0.0F).forGetter(GiraffeState::pitch),
			Codec.FLOAT.optionalFieldOf("limit", 0.0F).forGetter(GiraffeState::limit)
	).apply(i, GiraffeState::new));
	public static final StreamCodec<ByteBuf, GiraffeState> STREAM_CODEC = ByteBufCodecs.fromCodec(CODEC);

	public GiraffeState withAnim(int newAnim, long now, float aimYaw, float aimPitch) {
		return new GiraffeState(form, prev, formStart, newAnim, now, aimYaw, aimPitch, 0.0F);
	}

	public GiraffeState withAim(float aimYaw, float aimPitch, float newLimit) {
		return new GiraffeState(form, prev, formStart, anim, animStart, aimYaw, aimPitch, newLimit);
	}

	public GiraffeState noAnim() {
		return new GiraffeState(form, prev, formStart, 0, animStart, yaw, pitch, 0.0F);
	}
}
