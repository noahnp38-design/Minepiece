package minepiece.noah.client.gomu.arm;

import net.minecraft.world.phys.Vec3;

/**
 * État d'UN bras élastique à une image donnée (positions dans le monde) : tout ce qu'il faut à ElasticArmMesh pour le
 * construire. Rempli par ElasticArmRenderer à partir de la chorégraphie (anim/GomuMoves), commun à toutes les techniques.
 *
 * Le bras a ses vraies articulations : épaule (point d'attache, collé au corps), coude, poignet, puis la main (poing fermé,
 * paume ouverte ou main qui agrippe). Bras (épaule -> coude) et avant-bras (coude -> poignet) sont deux courbes de Bézier
 * reliées au coude : un coude marqué (elbowSharp = 1 : bras plié, longueur naturelle) ou une courbe continue (0 : bras de
 * caoutchouc étiré). Une ondulation (nulle aux deux bouts) s'ajoute pendant la rétraction. La main garde sa taille.
 */
public final class ElasticArm {
	/** Forme de la main. */
	public static final int FIST = 0, PALM = 1, GRIP = 2;

	/** Bras droit (sinon gauche) : choisit la zone de la peau. */
	public final boolean right;
	/** Épaule (pivot du bras du modèle), coude, poignet ; centre de la main (point de frappe). */
	public Vec3 shoulder, elbow, wrist, hand;
	/** Tangente au départ de l'épaule (null : vers le coude). */
	public Vec3 startDir;
	/** 1 : coude articulé (deux segments droits), 0 : courbe continue. */
	public float elbowSharp = 1.0F;
	/** Axe de la main (du poignet vers le bout des doigts / des jointures) et normale de la paume (vers ce qu'elle frappe). */
	public Vec3 handAxis, palmNormal;
	public int shape = FIST;
	/** Côté droit du joueur : oriente le maillage (la face avant du skin reste devant). */
	public Vec3 side;
	/** Ondulation : amplitude (blocs), nombre d'ondes, phase (radians), plan de l'onde (radians autour du bras). */
	public float waveAmp, waveCount = 2.0F, wavePhase, waveTwist = 0.6F;
	/** Largeur du bras (1 = bras normal), affinement au milieu (0..0.6) quand il s'étire beaucoup. */
	public float width = 1.0F, thin;
	/** Taille de la main (1 = normale), écrasement le long de son axe à l'impact (< 1). */
	public float handScale = 1.0F, squash = 1.0F;
	/** Poing chauffé (Red Hawk) : 0 normal .. 1 incandescent (lumineux même dans le noir). */
	public float glow;
	/** Haki de l'Armement sur l'avant-bras et la main (couverture BusoTimeline, 0 = aucun). */
	public float haki;
	/** Flammes accrochées à l'avant-bras et au poing (0..1), et vitesse du poing (blocs par tick) : les flammes traînent derrière. */
	public float fire;
	public Vec3 velocity = Vec3.ZERO;
	/** Opacité (images rémanentes < 1). */
	public float alpha = 1.0F;
	/** Haut de l'épaule (3e personne) : les deux lignes du skin au-dessus du pivot restent collées au torse. */
	public boolean shoulderCap;
	/** Orientation du haut de l'épaule : axe du torse (vers le bas) et avant du torse. */
	public Vec3 capDown = new Vec3(0, -1, 0), capFront;
	/**
	 * 1re personne : direction (vers la caméra) éclairée comme le dessus d'un objet, pour que le bras soit aussi clair que la
	 * main normale vue à la 1re personne ; null en 3e personne (éclairage du monde).
	 */
	public Vec3 lightFacing;

	public ElasticArm(boolean right) {
		this.right = right;
	}

	/** Longueur droite épaule -> main. */
	public double reach() {
		return shoulder.distanceTo(hand);
	}

	/** Direction du coup (avant-bras -> main). */
	public Vec3 strikeDir() {
		Vec3 d = hand.subtract(elbow);
		if (d.lengthSqr() < 1.0E-8) {
			d = hand.subtract(shoulder);
		}
		return d.lengthSqr() < 1.0E-8 ? new Vec3(0, -1, 0) : d.normalize();
	}
}
