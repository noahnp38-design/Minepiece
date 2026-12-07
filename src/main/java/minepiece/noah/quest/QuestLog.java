package minepiece.noah.quest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Journal de quêtes d'un joueur : quêtes en cours (avec la progression de chacun de leurs objectifs, dans l'ordre de
 * {@link Quest#goals()}) et quêtes terminées. Données immuables : chaque changement crée un nouveau journal
 * (voir les méthodes with...), que le serveur pose sur le joueur (attachement {@link QuestManager#LOG}).
 */
public record QuestLog(Map<String, List<Integer>> active, List<String> done) {
	public static final QuestLog EMPTY = new QuestLog(Map.of(), List.of());

	public static final Codec<QuestLog> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.unboundedMap(Codec.STRING, Codec.INT.listOf()).optionalFieldOf("active", Map.of()).forGetter(QuestLog::active),
			Codec.STRING.listOf().optionalFieldOf("done", List.of()).forGetter(QuestLog::done)
	).apply(instance, QuestLog::new));

	/** Synchronisation serveur -> joueur concerné (journal et HUD) ; le client ne l'écrit jamais. */
	public static final StreamCodec<ByteBuf, QuestLog> STREAM_CODEC = ByteBufCodecs.fromCodec(CODEC);

	public QuestLog {
		active = Map.copyOf(active);
		done = List.copyOf(done);
	}

	public boolean isEmpty() {
		return active.isEmpty() && done.isEmpty();
	}

	public boolean isActive(String id) {
		return active.containsKey(id);
	}

	public boolean isDone(String id) {
		return done.contains(id);
	}

	/** Progression de l'objectif n° goal de la quête (0 si la quête n'est pas en cours). */
	public int progress(String id, int goal) {
		List<Integer> p = active.get(id);
		return p == null || goal < 0 || goal >= p.size() ? 0 : p.get(goal);
	}

	public QuestLog withStarted(Quest quest) {
		Map<String, List<Integer>> a = new LinkedHashMap<>(active);
		List<Integer> zero = new ArrayList<>();
		for (int i = 0; i < quest.goals().size(); i++) {
			zero.add(0);
		}
		a.put(quest.id(), zero);
		return new QuestLog(a, done);
	}

	public QuestLog withProgress(String id, int goal, int value) {
		List<Integer> p = active.get(id);
		if (p == null || goal < 0 || goal > 16) {
			return this;
		}
		Map<String, List<Integer>> a = new LinkedHashMap<>(active);
		List<Integer> copy = new ArrayList<>(p);
		while (copy.size() <= goal) {
			copy.add(0);   // sauvegarde d'avant l'ajout d'un objectif à la quête
		}
		copy.set(goal, value);
		a.put(id, copy);
		return new QuestLog(a, done);
	}

	public QuestLog withDone(String id) {
		Map<String, List<Integer>> a = new LinkedHashMap<>(active);
		a.remove(id);
		List<String> d = new ArrayList<>(done);
		if (!d.contains(id)) {
			d.add(id);
		}
		return new QuestLog(a, d);
	}

	public QuestLog without(String id) {
		Map<String, List<Integer>> a = new LinkedHashMap<>(active);
		a.remove(id);
		List<String> d = new ArrayList<>(done);
		d.remove(id);
		return new QuestLog(a, d);
	}
}
