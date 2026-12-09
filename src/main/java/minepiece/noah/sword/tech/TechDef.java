package minepiece.noah.sword.tech;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import minepiece.noah.MinePiece;
import minepiece.noah.sword.SwordStyle;
import net.minecraft.resources.Identifier;

/**
 * Fiche d'une technique d'épéiste (assets/minepiece/sword_tech/&lt;id&gt;.json, lue par le serveur ET le client).
 *
 * Tout ce qui fait la technique est décrit ici : style et nombre de sabres, niveau de maîtrise, dégâts (coefficient
 * appliqué aux sabres tenus), recharge, endurance, portée, animation, effets (lus par le client), sons, icône,
 * frames d'impact, condition de Haki, déplacements, coups, lames d'air, cinématique éventuelle et comportement spécial
 * (TechBehaviors, par nom). Ajouter une technique = écrire une fiche (et, si besoin, un comportement) : rien d'autre ne
 * change.
 *
 * Unités : ticks (20 par seconde), blocs, coefficients sans unité. Les ticks sont comptés depuis le début de
 * l'animation de la technique.
 */
public record TechDef(String id, String name, SwordStyle style, int swords, int level, float damage, int cooldown,
		float stamina, float range, int duration, boolean iai, boolean endsSheathed, int iaiFrom, String anim, Identifier icon,
		Haki haki, String cutscene, String behavior, List<Move> moves, List<Hit> hits, List<Shot> shots,
		List<Sound> sounds, int[] impacts, JsonArray fx, JsonObject extra) {

	/** Condition et bonus de Haki. require : NONE, ARMAMENT (Armement actif), KING (Haki des Rois débloqué). */
	public record Haki(Require require, float armament, float king) {
		public enum Require { NONE, ARMAMENT, KING }

		static final Haki DEFAULT = new Haki(Require.NONE, 1.25F, 1.15F);
	}

	public enum MoveType {
		/**
		 * Fonce de distance blocs à l'horizontale (direction du regard) en ticks ticks ; avec un profil (avance cumulée de 0
		 * à 1 à chaque tick de la technique, exportée de Blender), la vitesse suit ce profil.
		 */
		DASH,
		/** Saut : vitesse forward vers l'avant, up vers le haut. */
		LEAP,
		/** Course soutenue : vitesse forward chaque tick pendant ticks ticks. */
		CHARGE,
		/** Chute rapide : vitesse up (négative) vers le bas. */
		SLAM,
		/** Arrêt net (vitesse nulle). */
		STOP,
		/** Reste en l'air (sans gravité) pendant ticks ticks. */
		HOVER
	}

	/** profile : null, ou avance cumulée (0 → 1) indexée par tick de la technique (DASH : root motion de Blender). */
	public record Move(int tick, MoveType type, float distance, int ticks, float forward, float up, float[] profile) {
		/** Part de distance à parcourir pendant le tick t (profil), ou 1/ticks à vitesse constante. */
		public float step(int t) {
			if (this.profile == null || this.profile.length == 0) return 1.0F / Math.max(1, this.ticks);
			int n = this.profile.length - 1;
			return this.profile[Math.max(0, Math.min(n, t + 1))] - this.profile[Math.max(0, Math.min(n, t))];
		}
	}

	public enum Shape {
		/** Capsule le long du trajet du dernier DASH / CHARGE (de son départ à l'arrivée), rayon width. */
		PATH,
		/** Cône devant le joueur : portée range, demi-angle angle (degrés), hauteur height. */
		CONE,
		/** Sphère de rayon range centrée à offset blocs devant le joueur. */
		SPHERE,
		/** Ligne au sol devant le joueur, longueur range, demi-largeur width ; progressive si travel &gt; 0 (blocs/tick). */
		LINE,
		/** Anneau autour du joueur (rayon range, hauteur height). */
		RING
	}

	/**
	 * Coup : à tick, forme shape ; coef multiplie les dégâts de la technique ; knock / up repoussent ; pull attire vers le
	 * centre ; fire (secondes) enflamme ; slow (ticks) ralentit ; delay retarde les dégâts (coupe qui apparaît après
	 * coup) ; repeat coups toutes les every ticks.
	 */
	public record Hit(int tick, Shape shape, float range, float width, float angle, float height, float offset, float coef,
			float knock, float up, float pull, int fire, int slow, int delay, int repeat, int every, float travel) {}

	/**
	 * Lame d'air (TechBlades) : kind = forme vue par le client (spiral, crescent, cross, hawk, dragon, tornado...) ;
	 * speed blocs/tick ; range blocs ; size rayon de collision ; pierce cibles traversées (0 = s'arrête à la première) ;
	 * yaw / pitch décalage de direction ; roll inclinaison du plan de la lame ; ground : glisse au sol ; count lames
	 * espacées de spacing blocs (côte à côte) et de rise blocs (l'une au-dessus de l'autre : garde Nigiri) ; merge : les
	 * lames fusionnent après merge ticks (une seule plus grosse).
	 */
	public record Shot(int tick, String kind, float speed, float range, float size, float coef, int pierce, float yaw,
			float pitch, float roll, boolean ground, int count, float spacing, int merge, int fire, float knock, float up,
			float pull, int life, boolean blocks, float rise) {}

	public record Sound(int tick, Identifier id, float volume, float pitch) {}

	/** Nom de clé de traduction (technique.minepiece.&lt;id&gt;). */
	public String key() {
		return "technique.minepiece." + this.id;
	}

	public boolean ultimate() {
		return this.cutscene != null;
	}

	// ------------------------------------------------------------------ lecture

	static TechDef parse(String id, JsonObject o) {
		SwordStyle style = SwordStyle.valueOf(str(o, "style", "ittoryu").toUpperCase(Locale.ROOT));
		Haki haki = Haki.DEFAULT;
		if (o.has("haki")) {
			JsonObject h = o.getAsJsonObject("haki");
			haki = new Haki(Haki.Require.valueOf(str(h, "require", "none").toUpperCase(Locale.ROOT)), f(h, "armament", 1.25F),
					f(h, "king", 1.15F));
		}
		List<Move> moves = new ArrayList<>();
		for (JsonElement e : arr(o, "moves")) {
			JsonObject m = e.getAsJsonObject();
			moves.add(new Move(i(m, "tick", 0), MoveType.valueOf(str(m, "type", "dash").toUpperCase(Locale.ROOT)),
					f(m, "distance", 0), i(m, "ticks", 1), f(m, "forward", 0), f(m, "up", 0),
					m.has("profile") ? SwordTechs.profile(str(m, "profile", "")) : null));
		}
		List<Hit> hits = new ArrayList<>();
		for (JsonElement e : arr(o, "hits")) {
			JsonObject h = e.getAsJsonObject();
			hits.add(new Hit(i(h, "tick", 0), Shape.valueOf(str(h, "shape", "cone").toUpperCase(Locale.ROOT)), f(h, "range", 3),
					f(h, "width", 1.2F), f(h, "angle", 60), f(h, "height", 2.5F), f(h, "offset", 0), f(h, "coef", 1),
					f(h, "knock", 0.4F), f(h, "up", 0.1F), f(h, "pull", 0), i(h, "fire", 0), i(h, "slow", 0), i(h, "delay", 0),
					i(h, "repeat", 1), i(h, "every", 4), f(h, "travel", 0)));
		}
		List<Shot> shots = new ArrayList<>();
		for (JsonElement e : arr(o, "shots")) {
			JsonObject s = e.getAsJsonObject();
			shots.add(new Shot(i(s, "tick", 0), str(s, "kind", "crescent"), f(s, "speed", 1.5F), f(s, "range", 20),
					f(s, "size", 1.0F), f(s, "coef", 1), i(s, "pierce", 0), f(s, "yaw", 0), f(s, "pitch", 0), f(s, "roll", 0),
					b(s, "ground", false), i(s, "count", 1), f(s, "spacing", 0.8F), i(s, "merge", 0), i(s, "fire", 0),
					f(s, "knock", 0.5F), f(s, "up", 0.1F), f(s, "pull", 0), i(s, "life", 0), b(s, "blocks", false), f(s, "rise", 0)));
		}
		List<Sound> sounds = new ArrayList<>();
		for (JsonElement e : arr(o, "sounds")) {
			JsonObject s = e.getAsJsonObject();
			sounds.add(new Sound(i(s, "tick", 0), Identifier.parse(str(s, "id", "minecraft:entity.player.attack.sweep")),
					f(s, "volume", 1), f(s, "pitch", 1)));
		}
		JsonArray imp = arr(o, "impacts");
		int[] impacts = new int[imp.size()];
		for (int k = 0; k < impacts.length; k++) impacts[k] = imp.get(k).getAsInt();
		String icon = str(o, "icon", MinePiece.MOD_ID + ":textures/gui/sword_tech/" + id + ".png");
		return new TechDef(id, str(o, "name", id), style, i(o, "swords", style.swords), i(o, "level", 1), f(o, "damage", 1),
				i(o, "cooldown", 100), f(o, "stamina", 10), f(o, "range", 4), i(o, "duration", 20), b(o, "iai", false),
				b(o, "ends_sheathed", false), i(o, "iai_from", 0), str(o, "anim", id), Identifier.parse(icon), haki, o.has("cutscene") && !o.get("cutscene").isJsonNull()
						? o.get("cutscene").getAsString() : null, str(o, "behavior", ""), List.copyOf(moves), List.copyOf(hits),
				List.copyOf(shots), List.copyOf(sounds), impacts, arr(o, "fx"), o.has("extra") ? o.getAsJsonObject("extra") : new JsonObject());
	}

	/** Même fiche avec les réglages du serveur (config) : niveau, dégâts, recharge, endurance. */
	TechDef tuned(int level, float damage, int cooldown, float stamina) {
		return new TechDef(this.id, this.name, this.style, this.swords, level, damage, cooldown, stamina, this.range, this.duration,
				this.iai, this.endsSheathed, this.iaiFrom, this.anim, this.icon, this.haki, this.cutscene, this.behavior, this.moves, this.hits,
				this.shots, this.sounds, this.impacts, this.fx, this.extra);
	}

	static String str(JsonObject o, String k, String d) {
		return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : d;
	}

	static float f(JsonObject o, String k, float d) {
		return o.has(k) ? o.get(k).getAsFloat() : d;
	}

	static int i(JsonObject o, String k, int d) {
		return o.has(k) ? o.get(k).getAsInt() : d;
	}

	static boolean b(JsonObject o, String k, boolean d) {
		return o.has(k) ? o.get(k).getAsBoolean() : d;
	}

	static JsonArray arr(JsonObject o, String k) {
		return o.has(k) && o.get(k).isJsonArray() ? o.getAsJsonArray(k) : new JsonArray();
	}
}
