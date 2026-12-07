package minepiece.noah.quest;

import java.util.List;
import java.util.function.Supplier;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

/**
 * Définition d'une quête (données fixes, partagées par le serveur et le client).
 *
 * @param id       identifiant (clé de sauvegarde et racine des textes : story.minepiece.quest.&lt;id&gt;...)
 * @param chapter  lieu du chapitre (texte : story.minepiece.place.&lt;chapter&gt;)
 * @param giver    PNJ qui propose la quête (identifiant de {@link StoryNpcs}), ou null si elle démarre toute seule
 * @param turnIn   PNJ à qui la rendre, ou null si elle se termine toute seule dès que les objectifs sont remplis
 * @param requires quête à avoir terminée avant (null = aucune)
 * @param goals    objectifs, tous à remplir
 * @param rewards  récompenses données à la fin
 *
 * Textes (fichiers assets/minepiece_story/lang) : .title, .desc ; dialogues (lignes .1, .2... jusqu'à la première
 * absente, variante de faction .N.pirate / .N.marine / .N.revolutionary prioritaire) : .offer, .remind, .complete.
 */
public record Quest(String id, String chapter, String giver, String turnIn, String requires, List<Goal> goals, Rewards rewards) {
	public String key(String part) {
		return "story.minepiece.quest." + this.id + "." + part;
	}

	public boolean autoStart() {
		return this.giver == null;
	}

	/** Un objectif. count = nombre à atteindre (1 pour parler ou rejoindre un lieu). */
	public record Goal(Kind kind, String target, int count, boolean consume) {
		public static Goal talk(String npc) {
			return new Goal(Kind.TALK, npc, 1, false);
		}

		public static Goal kill(String target, int count) {
			return new Goal(Kind.KILL, target, count, false);
		}

		/** Objets à avoir dans l'inventaire au moment de rendre la quête (consume : donnés au PNJ). */
		public static Goal collect(String target, int count, boolean consume) {
			return new Goal(Kind.COLLECT, target, count, consume);
		}

		public static Goal reach(String place) {
			return new Goal(Kind.REACH, place, 1, false);
		}

		/** Texte de l'objectif : story.minepiece.goal.&lt;genre&gt;.&lt;cible&gt;. */
		public String key() {
			return "story.minepiece.goal." + this.kind.name().toLowerCase(java.util.Locale.ROOT) + "." + this.target;
		}

		/** Pour COLLECT : cet objet compte-t-il ? */
		public boolean accepts(ItemStack stack) {
			return this.kind == Kind.COLLECT && !stack.isEmpty() && Quests.itemFilter(this.target).test(stack);
		}

		/** Pour KILL : cette créature compte-t-elle ? */
		public boolean accepts(Entity entity) {
			return this.kind == Kind.KILL && Quests.killFilter(this.target).test(entity);
		}
	}

	public enum Kind { TALK, KILL, COLLECT, REACH }

	/**
	 * Récompenses. items : fournis à la demande (les objets du mod sont enregistrés après le chargement de cette classe).
	 * haki : éveille le Haki de l'Armement (maîtrise 1) s'il ne l'était pas.
	 */
	public record Rewards(long xp, long berries, long bounty, Supplier<List<ItemStack>> items, boolean haki) {
		public static Rewards of(long xp, long berries, long bounty) {
			return new Rewards(xp, berries, bounty, List::of, false);
		}

		public Rewards withItems(Supplier<List<ItemStack>> items) {
			return new Rewards(this.xp, this.berries, this.bounty, items, this.haki);
		}

		public Rewards withHaki() {
			return new Rewards(this.xp, this.berries, this.bounty, this.items, true);
		}
	}
}
