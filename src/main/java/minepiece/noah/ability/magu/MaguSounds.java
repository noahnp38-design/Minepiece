package minepiece.noah.ability.magu;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Identité sonore du Magu Magu no Mi : sons ORIGINAUX synthétisés (MaguSoundEvents, produits par
 * tools/sounds/make_magu_sounds.py) : grondements volcaniques, bulles de magma visqueuses, éruptions, grognement du
 * chien de magma, explosions très graves, pluie de météores. Joués par le serveur aux ticks exacts des phases (tous les
 * joueurs proches les entendent en même temps que l'animation). Un volume au-dessus de 1 n'augmente pas le niveau mais
 * la portée (16 blocs par unité de volume).
 */
final class MaguSounds {
	/**
	 * Tailles que MaguShots passe à bigImpact pour l'explosion du poing (Dai Funka) et pour celle de la tête de chien
	 * (Inugami Guren). Les météores passent 0,8 + échelle x 0,2 (0,93 à 1,03) et ne tombent pas sur ces valeurs exactes :
	 * c'est ce qui permet de leur donner leur propre son sans changer la signature.
	 */
	private static final float FIST_SIZE = 1.0F;
	private static final float HOUND_SIZE = 0.85F;

	private MaguSounds() {}

	private static void play(ServerLevel level, Vec3 p, SoundEvent s, float vol, float pitch) {
		level.playSound(null, p.x, p.y, p.z, s, SoundSource.PLAYERS, vol, pitch);
	}

	/** Hauteur légèrement variée (plus ou moins amount) pour que les répétitions ne sonnent pas identiques. */
	private static float vary(ServerLevel level, float pitch, float amount) {
		return pitch * (1.0F + (level.getRandom().nextFloat() * 2.0F - 1.0F) * amount);
	}

	// ---------------------------------------------------------------- transformation (commun)

	/** Le bras commence à fondre : grondement volcanique qui monte, premières bulles. */
	static void transform(ServerLevel level, Vec3 p) {
		play(level, p, MaguSoundEvents.VOLCANO_RUMBLE, 2.0F, vary(level, 1.0F, 0.03F));
		play(level, p, MaguSoundEvents.MAGMA_CRACKLE, 0.8F, 0.85F);
	}

	/** Bulles et gouttes (boucle légère pendant la montée en chaleur) ; pitch monte avec la chaleur (0,5 à ~1,05). */
	static void bubble(ServerLevel level, Vec3 p, float pitch) {
		play(level, p, MaguSoundEvents.MAGMA_CRACKLE, 0.7F, Mth.clamp(0.6F + pitch * 0.4F, 0.5F, 2.0F));
	}

	// ---------------------------------------------------------------- W Dai Funka

	/** Formation du poing géant : le magma gonfle (le sommet de la montée tombe vers le lancement). */
	static void daiFunkaRumble(ServerLevel level, Vec3 p) {
		play(level, p, MaguSoundEvents.MAGMA_SURGE, 2.5F, 0.9F);
	}

	/** Montée en chaleur, tension : seconde poussée plus aiguë et bouillonnement serré. */
	static void heatBuild(ServerLevel level, Vec3 p) {
		play(level, p, MaguSoundEvents.MAGMA_SURGE, 1.5F, 1.3F);
		play(level, p, MaguSoundEvents.MAGMA_CRACKLE, 1.0F, 0.75F);
	}

	/** Propulsion lourde du poing : éruption (un peu plus grave que pour le chien). */
	static void daiFunkaLaunch(ServerLevel level, Vec3 p) {
		play(level, p, MaguSoundEvents.ERUPTION_LAUNCH, 4.0F, vary(level, 0.92F, 0.03F));
	}

	/**
	 * Explosion à l'impact. Poing du Dai Funka : explosion volcanique, roche fracturée, débris. Tête de chien : explosion
	 * volcanique plus courte et grésillement. Météore du Ryusei Kazan : impact de météore (une fois sur trois avec des
	 * débris), plus grave pour les gros.
	 */
	static void bigImpact(ServerLevel level, Vec3 p, float size) {
		if (size == FIST_SIZE) {
			play(level, p, MaguSoundEvents.VOLCANIC_EXPLOSION, 8.0F, vary(level, 0.95F, 0.03F));
			play(level, p, MaguSoundEvents.ROCK_FRACTURE, 3.0F, vary(level, 1.0F, 0.05F));
			play(level, p, MaguSoundEvents.DEBRIS_FALL, 3.0F, vary(level, 1.0F, 0.05F));
		} else if (size == HOUND_SIZE) {
			play(level, p, MaguSoundEvents.VOLCANIC_EXPLOSION, 6.0F, vary(level, 1.12F, 0.03F));
			play(level, p, MaguSoundEvents.MAGMA_CRACKLE, 1.5F, 0.7F);
		} else {
			play(level, p, MaguSoundEvents.METEOR_IMPACT, 4.0F * size, vary(level, Mth.clamp(2.0F - size, 0.5F, 2.0F), 0.04F));
			if (level.getRandom().nextInt(3) == 0) {
				play(level, p, MaguSoundEvents.DEBRIS_FALL, 2.0F, vary(level, 1.1F, 0.08F));
			}
		}
	}

	// ---------------------------------------------------------------- X Inugami Guren

	/** Le magma prend la forme de la tête : il gonfle. */
	static void houndForm(ServerLevel level, Vec3 p) {
		play(level, p, MaguSoundEvents.MAGMA_SURGE, 1.8F, 1.15F);
	}

	/** Grognement démoniaque du chien de magma (se prolonge pendant le vol de la tête). */
	static void houndGrowl(ServerLevel level, Vec3 p) {
		play(level, p, MaguSoundEvents.HOUND_GROWL, 2.5F, vary(level, 1.0F, 0.04F));
	}

	/** Mouvement rapide : éruption plus légère que celle du poing. */
	static void houndLaunch(ServerLevel level, Vec3 p) {
		play(level, p, MaguSoundEvents.ERUPTION_LAUNCH, 3.0F, vary(level, 1.15F, 0.03F));
	}

	/** Claquement de mâchoire. */
	static void jawSnap(ServerLevel level, Vec3 p) {
		play(level, p, MaguSoundEvents.JAW_SNAP, 2.5F, vary(level, 1.0F, 0.05F));
	}

	// ---------------------------------------------------------------- C Meigo

	/** Montée de chaleur courte. */
	static void meigoHeat(ServerLevel level, Vec3 p) {
		play(level, p, MaguSoundEvents.MAGMA_SURGE, 1.2F, 1.45F);
		play(level, p, MaguSoundEvents.MAGMA_CRACKLE, 0.6F, 1.0F);
	}

	/** Claquement violent de l'avancée. */
	static void meigoSnap(ServerLevel level, Vec3 p) {
		play(level, p, MaguSoundEvents.MEIGO_THRUST, 2.0F, vary(level, 1.0F, 0.03F));
	}

	/** Impact lourd et giclée ; sur une cible, plus grave et le magma grésille sur elle. */
	static void meigoImpact(ServerLevel level, Vec3 p, boolean hit) {
		play(level, p, MaguSoundEvents.MEIGO_IMPACT, hit ? 4.0F : 3.0F, vary(level, hit ? 0.95F : 1.05F, 0.03F));
		if (hit) {
			play(level, p, MaguSoundEvents.MAGMA_CRACKLE, 1.2F, 0.7F);
		}
	}

	// ---------------------------------------------------------------- V Ryusei Kazan

	/** Éruptions successives autour des bras (à chaque coup vers le ciel) : poing de magma projeté vers le ciel. */
	static void eruption(ServerLevel level, Vec3 p, float pitch) {
		play(level, p, MaguSoundEvents.SKY_LAUNCH, 2.5F, pitch);
	}

	/** Grondement lointain (la pluie se prépare) : le grondement volcanique ralenti, très grave, porté loin. */
	static void distantRumble(ServerLevel level, Vec3 p) {
		play(level, p, MaguSoundEvents.VOLCANO_RUMBLE, 6.0F, 0.7F);
	}

	/** Sifflement d'un météore qui tombe. */
	static void whistle(ServerLevel level, Vec3 p, float pitch) {
		play(level, p, MaguSoundEvents.METEOR_WHISTLE, 4.0F, pitch);
	}
}
