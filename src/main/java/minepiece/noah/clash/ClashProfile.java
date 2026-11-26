package minepiece.noah.clash;

/**
 * Description d'une attaque compatible avec les clashs : identifiant ("goro:raigo"), type de clash, élément, couleurs,
 * puissance de base, taille (rayon du modèle à pleine charge, pour le HUD et l'équilibrage), nom affiché, emblème et
 * comportements visuels (confrontation, victoire, défaite, explosion). Les profils sont enregistrés dans ClashRegistry.
 *
 * Pour rendre une nouvelle attaque compatible (Gura, Hie...), il suffit de : 1) déclarer un ClashProfile dans
 * ClashProfiles, 2) faire implémenter ClashAttack par le projectile, 3) l'enregistrer au lancement avec
 * ClashManager.register(...). Rien d'autre à réécrire : détection, QTE, réseau, HUD et résolution sont génériques.
 */
public final class ClashProfile {
	public final String id;
	public final ClashType type;
	public final ClashElement element;
	/** Couleurs (0xRRGGBB) : moitié de barre, reflets, noyau. Par défaut celles de l'élément. */
	public final int primary;
	public final int secondary;
	public final int core;
	/** Puissance de base (multipliée par la charge de l'attaque, 0..1). Influence légère sur la barre. */
	public final double basePower;
	/** Rayon typique de l'attaque (blocs) : sert au LOD et à l'équilibrage. */
	public final double size;
	public final String displayName;
	/** Emblème du fruit (textures/gui/clash/emblem_<emblem>.png). */
	public final String emblem;
	public final ClashBehavior behavior;
	/** Anneau qui orbite autour de la sphère fusionnée (modèle fx/..., rayon du modèle à l échelle 1). */
	public final String ringModel;
	public final double ringUnit;

	private ClashProfile(Builder b) {
		this.id = b.id;
		this.type = b.type;
		this.element = b.element;
		this.primary = b.primary >= 0 ? b.primary : b.element.primary;
		this.secondary = b.secondary >= 0 ? b.secondary : b.element.secondary;
		this.core = b.core >= 0 ? b.core : b.element.core;
		this.basePower = b.basePower;
		this.size = b.size;
		this.displayName = b.displayName == null ? b.id : b.displayName;
		this.emblem = b.emblem == null ? b.element.id : b.emblem;
		this.behavior = b.behavior;
		this.ringModel = b.ringModel;
		this.ringUnit = b.ringUnit;
	}

	public static Builder builder(String id, ClashType type, ClashElement element, ClashBehavior behavior) {
		return new Builder(id, type, element, behavior);
	}

	public static final class Builder {
		private final String id;
		private final ClashType type;
		private final ClashElement element;
		private final ClashBehavior behavior;
		private int primary = -1;
		private int secondary = -1;
		private int core = -1;
		private double basePower = 1.0;
		private double size = 4.0;
		private String displayName;
		private String emblem;
		private String ringModel = "clash_ring";
		private double ringUnit = 1.4;

		private Builder(String id, ClashType type, ClashElement element, ClashBehavior behavior) {
			this.id = id;
			this.type = type;
			this.element = element;
			this.behavior = behavior;
		}

		public Builder colors(int primary, int secondary, int core) {
			this.primary = primary;
			this.secondary = secondary;
			this.core = core;
			return this;
		}

		public Builder power(double p) {
			this.basePower = p;
			return this;
		}

		public Builder size(double s) {
			this.size = s;
			return this;
		}

		public Builder name(String n) {
			this.displayName = n;
			return this;
		}

		public Builder ring(String model, double unitRadius) {
			this.ringModel = model;
			this.ringUnit = unitRadius;
			return this;
		}

		public Builder emblem(String e) {
			this.emblem = e;
			return this;
		}

		public ClashProfile build() {
			return new ClashProfile(this);
		}
	}
}
