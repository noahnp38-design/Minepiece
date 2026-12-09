package minepiece.noah.dial;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Ce que les Dials utilitaires gardent en mémoire, dans l'objet :
 *  - {@link Tone} (Tone Dial) : une suite de sons DU JEU (identifiant d'événement sonore autorisé, hauteur, volume,
 *    instant). Jamais de micro ni de fichier audio ;
 *  - {@link Vision} (Vision Dial) : des prises de vue. L'image elle-même reste sur l'ordinateur de celui qui l'a prise
 *    (fichier local, rien n'est envoyé) ; l'objet garde le lieu, la direction, le biome et le moment, qui servent
 *    d'aperçu de secours à tous les autres joueurs.
 */
public final class DialRecords {
	private DialRecords() {}

	/** Un son enregistré : événement (minecraft:block.note_block.harp...), catégorie, hauteur, volume, instant (ticks). */
	public record Note(String sound, int source, float pitch, float volume, int tick) {
		public static final Codec<Note> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("sound").forGetter(Note::sound),
				Codec.INT.optionalFieldOf("source", 0).forGetter(Note::source),
				Codec.FLOAT.optionalFieldOf("pitch", 1.0F).forGetter(Note::pitch),
				Codec.FLOAT.optionalFieldOf("volume", 1.0F).forGetter(Note::volume),
				Codec.INT.optionalFieldOf("tick", 0).forGetter(Note::tick)
		).apply(i, Note::new));
		public static final StreamCodec<ByteBuf, Note> STREAM_CODEC = StreamCodec.composite(
				ByteBufCodecs.STRING_UTF8, Note::sound,
				ByteBufCodecs.VAR_INT, Note::source,
				ByteBufCodecs.FLOAT, Note::pitch,
				ByteBufCodecs.FLOAT, Note::volume,
				ByteBufCodecs.VAR_INT, Note::tick,
				Note::new);
	}

	/** Enregistrement du Tone Dial : sons et durée totale (ticks). */
	public record Tone(List<Note> notes, int length) {
		public static final Tone EMPTY = new Tone(List.of(), 0);
		public static final Codec<Tone> CODEC = RecordCodecBuilder.create(i -> i.group(
				Note.CODEC.listOf().optionalFieldOf("notes", List.of()).forGetter(Tone::notes),
				Codec.INT.optionalFieldOf("length", 0).forGetter(Tone::length)
		).apply(i, Tone::new));
		public static final StreamCodec<ByteBuf, Tone> STREAM_CODEC = StreamCodec.composite(
				Note.STREAM_CODEC.apply(ByteBufCodecs.list(DialRules.TONE_MAX_NOTES)), Tone::notes,
				ByteBufCodecs.VAR_INT, Tone::length,
				Tone::new);

		public Tone {
			notes = List.copyOf(notes.size() > DialRules.TONE_MAX_NOTES ? notes.subList(0, DialRules.TONE_MAX_NOTES) : notes);
			length = Math.max(0, Math.min(length, DialRules.TONE_MAX_TICKS));
		}

		public Tone with(Note n) {
			if (notes.size() >= DialRules.TONE_MAX_NOTES) {
				return this;
			}
			List<Note> l = new ArrayList<>(notes);
			l.add(n);
			return new Tone(l, Math.max(length, n.tick() + 1));
		}

		public boolean isEmpty() {
			return notes.isEmpty();
		}
	}

	/**
	 * Une prise de vue : identifiant (nom du fichier local), dimension, position, direction du regard, biome, jour du
	 * monde, heure (0-24000) et auteur.
	 */
	public record Shot(String id, String dimension, int x, int y, int z, float yaw, float pitch, String biome, long day,
			int time, String author) {
		public static final Codec<Shot> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("id").forGetter(Shot::id),
				Codec.STRING.optionalFieldOf("dimension", "minecraft:overworld").forGetter(Shot::dimension),
				Codec.INT.optionalFieldOf("x", 0).forGetter(Shot::x),
				Codec.INT.optionalFieldOf("y", 0).forGetter(Shot::y),
				Codec.INT.optionalFieldOf("z", 0).forGetter(Shot::z),
				Codec.FLOAT.optionalFieldOf("yaw", 0.0F).forGetter(Shot::yaw),
				Codec.FLOAT.optionalFieldOf("pitch", 0.0F).forGetter(Shot::pitch),
				Codec.STRING.optionalFieldOf("biome", "").forGetter(Shot::biome),
				Codec.LONG.optionalFieldOf("day", 0L).forGetter(Shot::day),
				Codec.INT.optionalFieldOf("time", 0).forGetter(Shot::time),
				Codec.STRING.optionalFieldOf("author", "").forGetter(Shot::author)
		).apply(i, Shot::new));
		public static final StreamCodec<ByteBuf, Shot> STREAM_CODEC = StreamCodec.of((buf, s) -> {
			ByteBufCodecs.STRING_UTF8.encode(buf, s.id);
			ByteBufCodecs.STRING_UTF8.encode(buf, s.dimension);
			ByteBufCodecs.VAR_INT.encode(buf, s.x);
			ByteBufCodecs.VAR_INT.encode(buf, s.y);
			ByteBufCodecs.VAR_INT.encode(buf, s.z);
			buf.writeFloat(s.yaw);
			buf.writeFloat(s.pitch);
			ByteBufCodecs.STRING_UTF8.encode(buf, s.biome);
			ByteBufCodecs.VAR_LONG.encode(buf, s.day);
			ByteBufCodecs.VAR_INT.encode(buf, s.time);
			ByteBufCodecs.STRING_UTF8.encode(buf, s.author);
		}, buf -> new Shot(ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
				ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), buf.readFloat(), buf.readFloat(),
				ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.VAR_LONG.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
				ByteBufCodecs.STRING_UTF8.decode(buf)));
	}

	/** Album du Vision Dial (au plus DialType.VISION.capacity prises). */
	public record Vision(List<Shot> shots) {
		public static final Vision EMPTY = new Vision(List.of());
		public static final Codec<Vision> CODEC = Shot.CODEC.listOf().xmap(Vision::new, Vision::shots);
		public static final StreamCodec<ByteBuf, Vision> STREAM_CODEC =
				Shot.STREAM_CODEC.apply(ByteBufCodecs.list(DialType.VISION.capacity)).map(Vision::new, Vision::shots);

		public Vision {
			int max = DialType.VISION.capacity;
			shots = List.copyOf(shots.size() > max ? shots.subList(0, max) : shots);
		}

		public Vision with(Shot s) {
			if (shots.size() >= DialType.VISION.capacity) {
				return this;
			}
			List<Shot> l = new ArrayList<>(shots);
			l.add(s);
			return new Vision(l);
		}

		public Vision without(int index) {
			if (index < 0 || index >= shots.size()) {
				return this;
			}
			List<Shot> l = new ArrayList<>(shots);
			l.remove(index);
			return new Vision(l);
		}
	}
}
