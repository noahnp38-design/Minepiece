package minepiece.noah.clash;

import java.util.LinkedHashMap;
import java.util.Map;

/** Profils des attaques compatibles + règles de compatibilité (types + réglages par compétence de ClashConfig). */
public final class ClashRegistry {
	private static final Map<String, ClashProfile> PROFILES = new LinkedHashMap<>();

	private ClashRegistry() {}

	public static ClashProfile register(ClashProfile profile) {
		PROFILES.put(profile.id, profile);
		return profile;
	}

	public static ClashProfile get(String id) {
		return PROFILES.get(id);
	}

	public static Iterable<ClashProfile> all() {
		return PROFILES.values();
	}

	/**
	 * Deux attaques peuvent-elles entrer en clash ? Il faut que chaque compétence soit activée (config "skills"), que ses
	 * types soient compatibles (config "compatibility", symétrique) et, si la compétence a une liste "only", que l'autre
	 * compétence y figure (ex. limiter Raigo aux clashs contre Entei).
	 */
	public static boolean compatible(ClashProfile a, ClashProfile b) {
		ClashConfig c = ClashConfig.get();
		if (!c.enabled || a == null || b == null) {
			return false;
		}
		ClashConfig.Skill sa = c.skill(a.id);
		ClashConfig.Skill sb = c.skill(b.id);
		if (!sa.enabled || !sb.enabled) {
			return false;
		}
		if (a.id.equals(b.id) && !c.allowMirrorClash) {
			return false;
		}
		if (sa.only != null && !sa.only.isEmpty() && !sa.only.contains(b.id)) {
			return false;
		}
		if (sb.only != null && !sb.only.isEmpty() && !sb.only.contains(a.id)) {
			return false;
		}
		return c.typesCompatible(a.type, b.type);
	}
}
