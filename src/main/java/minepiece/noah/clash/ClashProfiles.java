package minepiece.noah.clash;

import minepiece.noah.clash.fx.FireClashFx;
import minepiece.noah.clash.fx.LightningClashFx;

/**
 * Attaques compatibles avec les clashs. Pour en ajouter une (ex. Gura : "gura:kabutowari", élément QUAKE) : déclarer son
 * profil ici avec un ClashBehavior (ou réutiliser un existant), faire implémenter ClashAttack par son projectile et
 * appeler ClashManager.register(...) quand elle est lancée. Mera contre Gura, Goro contre Gura, miroirs... marchent
 * alors tout seuls (voir aussi "compatibility" et "skills" dans config/minepiece-clash.json).
 */
public final class ClashProfiles {
	public static final ClashBehavior LIGHTNING_FX = new LightningClashFx();
	public static final ClashBehavior FIRE_FX = new FireClashFx();

	/** Goro Goro no Mi, attaque 3 : Raigo (sphère d'orage géante). Bleu électrique, noyau blanc. */
	public static final ClashProfile RAIGO = ClashProfile.builder("goro:raigo", ClashType.ULTIMATE, ClashElement.LIGHTNING, LIGHTNING_FX)
			.colors(0x2E7BFF, 0x9FE6FF, 0xF2FBFF).power(1.0).size(9.0).name("Raigo").emblem("goro").ring("clash_ring", 1.4).build();

	/** Mera Mera no Mi, attaque 3 : Dai Enkai : Entei (boule de feu géante). Orange / rouge, noyau jaune-blanc. */
	public static final ClashProfile ENTEI = ClashProfile.builder("mera:entei", ClashType.ULTIMATE, ClashElement.FIRE, FIRE_FX)
			.colors(0xFF4A10, 0xFFB52E, 0xFFF4D6).power(1.0).size(6.0).name("Dai Enkai : Entei").emblem("mera").ring("clash_ring", 1.4).build();

	/** Yami Yami no Mi, attaque V : Soleil Noir (sphère de ténèbres géante, ULTIME). Noir et violet, noyau violet pâle. */
	public static final ClashProfile BLACK_SUN = ClashProfile.builder("yami:soleil_noir", ClashType.ULTIMATE, ClashElement.GRAVITY,
			new minepiece.noah.clash.fx.DarkClashFx()).colors(0x2A0B45, 0x8B3DFF, 0xE6D2FF).power(1.0).size(12.0).name("Soleil Noir")
			.emblem("yami").ring("clash_ring", 1.4).build();

	private static boolean done;

	private ClashProfiles() {}

	static void init() {
		if (done) {
			return;
		}
		done = true;
		ClashRegistry.register(RAIGO);
		ClashRegistry.register(ENTEI);
		ClashRegistry.register(BLACK_SUN);
	}
}
