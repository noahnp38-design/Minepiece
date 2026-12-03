package minepiece.noah.client.gomu.arm;

import net.minecraft.world.phys.Vec3;

/**
 * État d'UN bras élastique à une image donnée (positions dans le monde) : tout ce qu'il faut à ElasticArmMesh pour le
 * construire. Rempli par ElasticArmAnimation, réutilisable pour toutes les techniques (et les futurs Gears).
 *
 * Le bras est une courbe de Bézier cubique de l'épaule au poing : il quitte l'épaule selon startDir et arrive au poing
 * selon endDir (poignées de longueur startLen / endLen, -1 = un tiers de la distance). Une ondulation (sinusoïde nulle aux
 * deux bouts) s'ajoute à la courbe. Le poing garde sa taille ; seul le bras s'allonge (et s'affine).
 */
public final class ElasticArm {
	/** Bras droit (sinon gauche) : choisit la texture du skin. */
	public final boolean right;
	/** Point de départ (épaule) et centre du poing. */
	public Vec3 shoulder, fist;
	/** Tangentes unitaires au départ et à l'arrivée. */
	public Vec3 startDir, endDir;
	public double startLen = -1, endLen = -1;
	/** Côté droit du joueur : oriente le maillage (la face avant du skin reste devant / au-dessus). */
	public Vec3 side;
	/** Ondulation : amplitude (blocs), nombre d'ondes sur la longueur, phase (radians), plan de l'onde (radians autour du bras). */
	public float waveAmp, waveCount = 2.0F, wavePhase, waveTwist = 0.6F;
	/** Largeur du bras (1 = bras normal), affinement au milieu (0..0.6) : le caoutchouc s'amincit quand il s'étire. */
	public float width = 1.0F, thin;
	/** Taille du poing (1 = normale), étirement du poing le long du bras (écrasé < 1 à l'impact), main ouverte (paume). */
	public float fistScale = 1.0F, fistStretch = 1.0F;
	public boolean palm;
	/**
	 * Poing chauffé (Red Hawk) : 0 normal .. 1 rouge-orangé incandescent, lumineux même dans le noir (le feu autour est
	 * dessiné par JetFx).
	 */
	public float fistGlow;
	/** Opacité (images rémanentes < 1). */
	public float alpha = 1.0F;
	/** Moignon d'épaule fixe (3e personne) : le haut du bras reste collé au corps. */
	public boolean shoulderCap;
	/** Orientation du moignon d'épaule (axe du bras au repos, vers le bas, et avant du corps). */
	public Vec3 capDown = new Vec3(0, -1, 0), capFront;
	/**
	 * 1re personne : direction (vers la caméra) éclairée comme le dessus d un objet, pour que le bras soit aussi clair que la
	 * main normale vue à la 1re personne ; null en 3e personne (éclairage du monde).
	 */
	public Vec3 lightFacing;

	public ElasticArm(boolean right) {
		this.right = right;
	}

	/** Longueur droite épaule -> poing. */
	public double reach() {
		return shoulder.distanceTo(fist);
	}
}
