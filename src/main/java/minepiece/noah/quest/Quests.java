package minepiece.noah.quest;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import minepiece.noah.boss.buggy.BuggyEntity;
import minepiece.noah.entity.MarineEntity;
import minepiece.noah.entity.MorganEntity;
import minepiece.noah.entity.NpcEntity;
import minepiece.noah.item.ModItems;
import minepiece.noah.quest.Quest.Goal;
import minepiece.noah.quest.Quest.Rewards;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Le contenu de l'aventure : Arc 1, « Le départ d'East Blue » (V1). Huit quêtes qui s'enchaînent :
 *
 *   Fuchsia (village de départ)        1 Un nouveau départ        Makino raconte le lore, donne le Log Pose
 *                                      2 Faire ses preuves        vaincre 5 monstres hors du village
 *                                      3 Larguer les amarres      une barque + 6 viandes crues pour Makino
 *                                      4 Cap sur Shells Town      le Log Pose pointe l'île, la rejoindre en mer
 *   Shells Town                        5 La ville sous la botte   Rika : vaincre 8 soldats de Morgan
 *                                      6 La Main-Hache            vaincre le Capitaine Morgan -> premier fruit du démon
 *                                      7 Cap sur Loguetown        le Log Pose pointe Loguetown, la rejoindre
 *   Loguetown                          8 Le clown de l'échafaud   vaincre Baggy -> éveil du Haki de l'Armement
 *
 * Pour équilibrer : xp / berries / prime de chaque quête ci-dessous (la courbe d'XP est dans LevelSystem.xpToNext).
 * Pour ajouter une quête : une entrée ici + ses textes dans assets/minepiece_story/lang (fr_fr et en_us).
 */
public final class Quests {
	public static final String DEPART = "depart";
	public static final String PREUVES = "preuves";
	public static final String AMARRES = "amarres";
	public static final String CAP_SHELLS = "cap_shells";
	public static final String VILLE_BOTTE = "ville_botte";
	public static final String MAIN_HACHE = "main_hache";
	public static final String CAP_LOGUETOWN = "cap_loguetown";
	public static final String CLOWN = "clown";

	/** Lieux (chapitres et destinations). */
	public static final String FUCHSIA = "fuchsia";
	public static final String SHELLS_TOWN = "shells_town";
	public static final String LOGUETOWN = "loguetown";

	private static final Map<String, Quest> ALL = new LinkedHashMap<>();

	static {
		add(new Quest(DEPART, FUCHSIA, null, StoryNpcs.MAKINO, null,
				List.of(Goal.talk(StoryNpcs.MAKINO)),
				Rewards.of(100, 100, 0).withItems(() -> List.of(new ItemStack(ModItems.LOG_POSE)))));
		add(new Quest(PREUVES, FUCHSIA, StoryNpcs.MAKINO, StoryNpcs.MAKINO, DEPART,
				List.of(Goal.collect("weapon", 1, false), Goal.kill("monster", 5)),
				Rewards.of(300, 50, 0)));
		add(new Quest(AMARRES, FUCHSIA, StoryNpcs.MAKINO, StoryNpcs.MAKINO, PREUVES,
				List.of(Goal.collect("boat", 1, false), Goal.collect("raw_meat", 6, true)),
				Rewards.of(200, 50, 0).withItems(() -> List.of(new ItemStack(Items.BREAD, 10), new ItemStack(Items.COOKED_COD, 6)))));
		add(new Quest(CAP_SHELLS, FUCHSIA, StoryNpcs.MAKINO, null, AMARRES,
				List.of(Goal.reach(SHELLS_TOWN)),
				Rewards.of(250, 0, 0)));
		add(new Quest(VILLE_BOTTE, SHELLS_TOWN, StoryNpcs.RIKA, StoryNpcs.RIKA, CAP_SHELLS,
				List.of(Goal.kill("morgan_soldier", 8)),
				Rewards.of(400, 100, 10)));
		add(new Quest(MAIN_HACHE, SHELLS_TOWN, StoryNpcs.RIKA, StoryNpcs.RIKA, VILLE_BOTTE,
				List.of(Goal.kill("morgan", 1)),
				Rewards.of(800, 300, 50).withItems(() -> List.of(new ItemStack(ModItems.FRUIT_CHEST), new ItemStack(ModItems.FRUIT_KEY)))));
		add(new Quest(CAP_LOGUETOWN, SHELLS_TOWN, StoryNpcs.RIKA, null, MAIN_HACHE,
				List.of(Goal.reach(LOGUETOWN)),
				Rewards.of(300, 0, 0)));
		add(new Quest(CLOWN, LOGUETOWN, null, null, CAP_LOGUETOWN,
				List.of(Goal.kill("buggy", 1)),
				Rewards.of(1000, 500, 100).withHaki()));
	}

	private Quests() {}

	private static void add(Quest q) {
		ALL.put(q.id(), q);
	}

	public static Quest get(String id) {
		return ALL.get(id);
	}

	/** Toutes les quêtes, dans l'ordre de l'histoire. */
	public static List<Quest> all() {
		return List.copyOf(ALL.values());
	}

	/** Numéro de la quête dans l'arc (1..8), ou 0. */
	public static int number(String id) {
		int i = 1;
		for (String k : ALL.keySet()) {
			if (k.equals(id)) {
				return i;
			}
			i++;
		}
		return 0;
	}

	/** La quête peut-elle être commencée (prérequis faits, ni en cours ni finie) ? */
	public static boolean available(QuestLog log, Quest q) {
		return !log.isActive(q.id()) && !log.isDone(q.id()) && (q.requires() == null || log.isDone(q.requires()));
	}

	// ------------------------------------------------------------------ filtres des objectifs

	private static final Predicate<ItemStack> BOAT = s -> s.is(ItemTags.BOATS) || s.is(ItemTags.CHEST_BOATS);
	private static final Predicate<ItemStack> RAW_MEAT = s -> s.is(Items.BEEF) || s.is(Items.PORKCHOP) || s.is(Items.CHICKEN)
			|| s.is(Items.MUTTON) || s.is(Items.RABBIT) || s.is(Items.COD) || s.is(Items.SALMON);

	static Predicate<ItemStack> itemFilter(String target) {
		return switch (target) {
			case "boat" -> BOAT;
			case "raw_meat" -> RAW_MEAT;
			case "weapon" -> minepiece.noah.stats.StatSystem::isSword;
			default -> s -> false;
		};
	}

	static Predicate<Entity> killFilter(String target) {
		return switch (target) {
			case "monster" -> e -> e instanceof Enemy && !(e instanceof NpcEntity);
			case "morgan_soldier" -> e -> e instanceof MarineEntity && !(e instanceof MorganEntity);
			case "morgan" -> e -> e instanceof MorganEntity;
			case "buggy" -> e -> e instanceof BuggyEntity;
			default -> e -> false;
		};
	}

	/** Les boss : leur défaite compte pour tous les joueurs proches qui ont l'objectif (jeu à plusieurs). */
	static boolean isBossTarget(String target) {
		return "morgan".equals(target) || "buggy".equals(target);
	}
}
