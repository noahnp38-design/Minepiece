package minepiece.noah.client.quest;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import minepiece.noah.data.ModAttachments;
import minepiece.noah.data.PlayerProfile;
import minepiece.noah.quest.Quest;
import minepiece.noah.quest.QuestLog;
import minepiece.noah.quest.QuestManager;
import minepiece.noah.quest.Quests;
import net.minecraft.client.Minecraft;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Textes de l'histoire côté client (fichiers assets/minepiece_story/lang). Une réplique peut avoir une variante par
 * faction (clé + ".pirate", ".marine", ".revolutionary"...) : elle passe avant la réplique commune.
 * Dans les répliques, %1$s = nom du joueur.
 */
public final class StoryText {
	private StoryText() {}

	public static String tr(String key, Object... args) {
		return Component.translatable(key, args).getString();
	}

	public static boolean has(String key) {
		return Language.getInstance().has(key);
	}

	/** Faction du joueur en minuscules (pirate, marine, revolutionary...), ou "" sans profil. */
	public static String faction(Player p) {
		PlayerProfile profile = p == null ? null : p.getAttached(ModAttachments.PROFILE);
		return profile == null ? "" : profile.faction().name().toLowerCase(Locale.ROOT);
	}

	/** Toutes les répliques d'une racine de dialogue (.1, .2... jusqu'à la première absente), variante de faction comprise. */
	public static List<String> lines(String root, Player p) {
		return lines(root, p, new Object[0]);
	}

	/** Pareil, avec des valeurs en plus dans les répliques : %2$s, %3$s... (après le nom du joueur, %1$s). */
	public static List<String> lines(String root, Player p, Object... extra) {
		List<String> out = new ArrayList<>();
		String faction = faction(p);
		String name = p == null ? "" : p.getName().getString();
		Object[] args = new Object[extra.length + 1];
		args[0] = name;
		System.arraycopy(extra, 0, args, 1, extra.length);
		for (int n = 1; n <= 40; n++) {
			String key = root + "." + n;
			String variant = key + "." + faction;
			if (!faction.isEmpty() && has(variant)) {
				out.add(tr(variant, args));
			} else if (has(key)) {
				out.add(tr(key, args));
			} else {
				break;
			}
		}
		return out;
	}

	/** Un texte simple, variante de faction prioritaire. */
	public static String variant(String key, Player p, Object... args) {
		String faction = faction(p);
		if (!faction.isEmpty() && has(key + "." + faction)) {
			return tr(key + "." + faction, args);
		}
		return tr(key, args);
	}

	public static String title(Quest q) {
		return tr(q.key("title"));
	}

	public static String npc(String id) {
		return tr("story.minepiece.npc." + id);
	}

	/** Texte d'un objectif avec sa progression : « Vaincre des monstres  3/5 ». */
	public static String goal(Player p, Quest q, int i) {
		Quest.Goal g = q.goals().get(i);
		String text = tr(g.key());
		if (g.count() > 1) {
			text += "  " + Math.min(g.count(), progress(p, q, i)) + "/" + g.count();
		}
		return text;
	}

	/** Progression d'un objectif vue du client (inventaire pour les objets à rapporter). */
	public static int progress(Player p, Quest q, int i) {
		Quest.Goal g = q.goals().get(i);
		if (g.kind() == Quest.Kind.COLLECT) {
			return p == null ? 0 : QuestManager.count(p, g);
		}
		return log(p).progress(q.id(), i);
	}

	public static boolean goalDone(Player p, Quest q, int i) {
		return progress(p, q, i) >= q.goals().get(i).count();
	}

	public static boolean allDone(Player p, Quest q) {
		for (int i = 0; i < q.goals().size(); i++) {
			if (!goalDone(p, q, i)) {
				return false;
			}
		}
		return true;
	}

	public static QuestLog log(Player p) {
		return p == null ? QuestLog.EMPTY : QuestManager.log(p);
	}

	/** Lignes de récompenses (XP, berries, prime, objets, Haki). */
	public static List<String> rewards(Quest q) {
		List<String> out = new ArrayList<>();
		Quest.Rewards r = q.rewards();
		if (r.xp() > 0) out.add(tr("story.minepiece.reward.xp", r.xp()));
		if (r.berries() > 0) out.add(tr("story.minepiece.reward.berries", r.berries()));
		if (r.bounty() > 0) out.add(tr("story.minepiece.reward.bounty", r.bounty()));
		for (ItemStack s : r.items().get()) {
			out.add((s.getCount() > 1 ? s.getCount() + " x " : "") + s.getHoverName().getString());
		}
		if (r.haki()) out.add(tr("story.minepiece.reward.haki"));
		return out;
	}

	/** Première quête en cours (dans l'ordre de l'histoire), ou null. */
	public static Quest current(Player p) {
		QuestLog log = log(p);
		for (Quest q : Quests.all()) {
			if (log.isActive(q.id())) {
				return q;
			}
		}
		return null;
	}

	/** Quête proposée par un PNJ (prérequis faits), ou null. */
	public static Quest nextOffer(Player p) {
		QuestLog log = log(p);
		for (Quest q : Quests.all()) {
			if (q.giver() != null && Quests.available(log, q)) {
				return q;
			}
		}
		return null;
	}

	static Player player() {
		return Minecraft.getInstance().player;
	}
}
