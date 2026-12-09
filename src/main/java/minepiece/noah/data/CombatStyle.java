package minepiece.noah.data;

import com.mojang.serialization.Codec;

/**
 * Style de combat du joueur : un seul à la fois (minepiece.noah.style.CombatStyles), en plus de son fruit du démon.
 * Sauvegardé par son nom (PlayerProfile) : ajouter les nouvelles valeurs à la fin, ne jamais en renommer une.
 */
public enum CombatStyle {
	SWORDSMAN("Épéiste", "Maniement du sabre, jusqu'au style à trois sabres.", "swordsman"),
	BLACK_LEG("Jambes Noires", "Combat uniquement avec les jambes.", "blackleg"),
	FISHMAN_KARATE("Karaté Homme-Poisson", "Manipule l'eau pour frapper.", "fishman_karate"),
	SNIPER("Tireur d'élite", "Précision à longue distance.", "sniper"),
	GALAXY("Galaxy Style", "Style à mains nues de Garp.", "galaxy"),
	/** Pas encore de style de combat (nouveau personnage). */
	NONE("Aucun", "Pas encore de style de combat.", "none");

	public static final Codec<CombatStyle> CODEC = EnumCodecs.of(CombatStyle.class);

	private final String displayName;
	private final String description;
	private final String id;

	CombatStyle(String displayName, String description, String id) {
		this.displayName = displayName;
		this.description = description;
		this.id = id;
	}

	public String displayName() { return displayName; }
	public String description() { return description; }

	/** Clé de traduction du nom (style.minepiece.&lt;id&gt;). */
	public String translationKey() { return "style.minepiece." + id; }

	public static CombatStyle byId(int id) {
		CombatStyle[] v = values();
		return id >= 0 && id < v.length ? v[id] : null;
	}
}
