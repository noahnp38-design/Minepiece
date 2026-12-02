package minepiece.noah.client.doku;

import java.util.ArrayList;
import java.util.List;

import minepiece.noah.client.doku.VenomBody.Mesh;
import minepiece.noah.client.doku.VenomBody.Prim;

/**
 * Venom Demon (Jigoku no Shinpan), d'après les images de l'anime : un géant de venin d'environ 12 blocs, d'un seul bloc
 * (VenomBody), tout en poison sculpté : pourpre en aplats (éclairé / ombre), coulures rouge corail ou pourpres en relief
 * qui suivent la surface puis pendent, reflets rose pâle, fins contours rouges (coque gonflée : « contour inversé »).
 * Silhouette : bas du corps en longue robe qui tombe jusqu'au sol (le joueur à ses pieds), torse large, épaules énormes,
 * petite tête en capuche avec deux cornes et une « main » de doigts de venin dressés dessus, visage sculpté dans le
 * poison sur une grille fine (orbites et nez creusés, fente de la gueule et coulures-dents, mâchoire qui coule), bras
 * énormes écartés, mains griffues qui dégouttent, ailes de chauve-souris. Java pur : partagé par le jeu (Demon) et
 * l'aperçu (tools/doku/PreviewVenom.java).
 * Repère local en blocs : x à droite, y en haut, z vers l'avant du joueur ; le démon est derrière lui.
 */
final class VenomShape {
	/** Poses (mêmes valeurs que DokuAbilities.POSE_*). */
	static final int NONE = 0, THROW = 1, BREATH = 2, HYDRA = 3, HYDRA_GO = 4, ROAR = 5;
	/** Modes : complet, sans bras (vue première personne), fantôme (son propre démon vu de dos : ni bras ni ailes). */
	static final int FULL = 0, NO_ARMS = 1, GHOST = 2;
	/** Matières : corps texturé, coulure, visage (poison corail), membrane d'aile, pupille, trou noir, trait rouge, gueule. */
	static final int M_BODY = 0, M_GOO = 1, M_FACE = 2, M_MEMBRANE = 3, M_PUPIL = 4, M_CAVITY = 5, M_RING = 6, M_MAW = 7, M_DRIP = 8, M_GLOW = 9;
	/** Moments des impacts (ticks de pose) : coups de poing (droit, gauche, droit) et mains abattues. */
	static final int[] PUNCH_HIT = {6, 11, 16};
	static final int SLAM_HIT = 10;

	// ---------------------------------------------------------------- couleurs (anime)
	/** Corps : poison pourpre (aplat éclairé / aplat d'ombre), coulures rouge corail, reflets rose pâle. */
	static final int BODY_L = 0x74204E, BODY_D = 0x3A0A2C;
	static final int OUTLINE = 0xE0443A, GOO_L = 0xB42A46, GOO_D = 0x5C1230, GOO_SHINE = 0xF6B4C6, MAW = 0x2A0620;
	/** Pourpre (capuche, haut du corps, coulures). */
	static final int PURP_L = 0x5A1240, PURP_D = 0x2A061E;

	/** Couleurs du poison : corps (éclairé / ombre), pourpre (capuche, coulures), trait du contour, reflets. */
	static final class Paint {
		final int goL, goD, puL, puD, outline, shine;

		Paint(int goL, int goD, int puL, int puD, int outline, int shine) {
			this.goL = goL;
			this.goD = goD;
			this.puL = puL;
			this.puD = puD;
			this.outline = outline;
			this.shine = shine;
		}
	}

	/** Venom Demon (et hydres pendant la transformation) : rouge corail, pourpre, trait rouge. */
	static final Paint RED = new Paint(GOO_L, GOO_D, PURP_L, PURP_D, OUTLINE, GOO_SHINE);
	/** Hydres en temps normal : poison violet, violet profond, trait lilas. */
	static final Paint VIOLET = new Paint(0x7446C8, 0x341878, 0x3A167A, 0x180838, 0xC2A2FF, 0xE6D6FF);
	static final int CAVITY = 0x0A0206, EYE = 0xFF2A3A, MEMB_L = 0x4E1038, MEMB_D = 0x22051A;
	/** Épaisseur du contour (blocs). */
	static final float OUTLINE_W = 0.05F;

	static final float[] HIP = {0, 4.6F, -1.8F};
	static final float[] FACE_PIVOT = {0, 8.4F, -1.0F};
	static final float[] JAW_PIVOT = {0, 8.3F, -0.6F};

	private VenomShape() {}

	// ---------------------------------------------------------------- petits outils

	static float sin(double a) {
		return (float) Math.sin(a);
	}

	static float clamp(float x, float a, float b) {
		return x < a ? a : x > b ? b : x;
	}

	static float smooth(float x) {
		x = clamp(x, 0, 1);
		return x * x * (3 - 2 * x);
	}

	static float bump(float t, float len) {
		return t < 0 || t > len ? 0 : sin(Math.PI * t / len);
	}

	static float hash(int i) {
		int h = i * 0x45D9F3B;
		h = (h >>> 16 ^ h) * 0x45D9F3B;
		h = h >>> 16 ^ h;
		return (h & 0xFFFF) / 65535.0F;
	}

	static int mix(int a, int b, float t) {
		t = clamp(t, 0, 1);
		int ar = a >> 16 & 255, ag = a >> 8 & 255, ab = a & 255;
		int br = b >> 16 & 255, bg = b >> 8 & 255, bb = b & 255;
		return (int) (ar + (br - ar) * t) << 16 | (int) (ag + (bg - ag) * t) << 8 | (int) (ab + (bb - ab) * t);
	}

	static int scale(int rgb, float k) {
		int r = Math.min(255, (int) ((rgb >> 16 & 255) * k)), g = Math.min(255, (int) ((rgb >> 8 & 255) * k)),
				b = Math.min(255, (int) ((rgb & 255) * k));
		return r << 16 | g << 8 | b;
	}

	static float[] rotX(float t) {
		float c = (float) Math.cos(t), s = (float) Math.sin(t);
		return new float[] {1, 0, 0, 0, c, -s, 0, s, c};
	}

	static float[] rotY(float t) {
		float c = (float) Math.cos(t), s = (float) Math.sin(t);
		return new float[] {c, 0, s, 0, 1, 0, -s, 0, c};
	}

	static float[] rotZ(float t) {
		float c = (float) Math.cos(t), s = (float) Math.sin(t);
		return new float[] {c, -s, 0, s, c, 0, 0, 0, 1};
	}

	static float[] mul(float[] a, float[] b) {
		float[] r = new float[9];
		for (int i = 0; i < 3; i++) {
			for (int j = 0; j < 3; j++) {
				r[i * 3 + j] = a[i * 3] * b[j] + a[i * 3 + 1] * b[3 + j] + a[i * 3 + 2] * b[6 + j];
			}
		}
		return r;
	}

	static float[] lerp(float[] a, float[] b, float t) {
		return new float[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
	}

	static float[] add(float[] a, float x, float y, float z) {
		return new float[] {a[0] + x, a[1] + y, a[2] + z};
	}

	static float dot(float[] a, float[] b) {
		return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
	}

	/** Repère d'une partie du corps : point local p -> o + m (p - pivot). */
	static final class Xf {
		final float[] m, o, pivot;

		Xf(float[] m, float[] o, float[] pivot) {
			this.m = m;
			this.o = o;
			this.pivot = pivot;
		}

		float[] at(float x, float y, float z) {
			float dx = x - pivot[0], dy = y - pivot[1], dz = z - pivot[2];
			return new float[] {o[0] + m[0] * dx + m[1] * dy + m[2] * dz, o[1] + m[3] * dx + m[4] * dy + m[5] * dz,
					o[2] + m[6] * dx + m[7] * dy + m[8] * dz};
		}

		float[] at(float[] p) {
			return at(p[0], p[1], p[2]);
		}

		float[] dir(float x, float y, float z) {
			return new float[] {m[0] * x + m[1] * y + m[2] * z, m[3] * x + m[4] * y + m[5] * z, m[6] * x + m[7] * y + m[8] * z};
		}

		/** Inverse de at : point du démon -> point local de ce repère (m est une rotation). */
		float[] inv(float[] w) {
			float dx = w[0] - o[0], dy = w[1] - o[1], dz = w[2] - o[2];
			return new float[] {pivot[0] + m[0] * dx + m[3] * dy + m[6] * dz, pivot[1] + m[1] * dx + m[4] * dy + m[7] * dz,
					pivot[2] + m[2] * dx + m[5] * dy + m[8] * dz};
		}
	}

	// ---------------------------------------------------------------- animation

	/** État animé du démon pour une image. */
	static final class Anim {
		float breath, jaw, roar, lean, sway, roll, wingFlap, headShake, curl, time;
		/** Poignets (local) : gauche, droit. */
		final float[][] wrist = new float[2][3];
		Xf body, head, jawX;
	}

	static Anim anim(int pose, float poseT, float sinceStart, float time) {
		Anim a = new Anim();
		a.time = time;
		a.breath = sin(time * 0.08F);
		a.wingFlap = sin(time * 0.1F) + 0.4F * sin(time * 0.25F);
		// il se balance lourdement d'un côté à l'autre
		a.sway = sin(time * 0.045F) * 0.14F;
		a.roll = sin(time * 0.045F + 0.8F) * 0.06F;
		float rise = bump(sinceStart, 40);
		float t = poseT;
		float punchR = 0, punchL = 0, slam = 0, slamDown = 0;
		switch (pose) {
			case THROW -> {
				punchR = Math.max(bump(t - 1, 9), bump(t - 11, 9));
				punchL = bump(t - 6, 9);
			}
			case BREATH -> rise = Math.max(rise, bump(t, 36));
			case HYDRA_GO -> {
				slam = t < 7 ? smooth(t / 7.0F) : Math.max(0, 1 - (t - 7) / 3.0F);
				slamDown = t < 7 ? 0 : Math.max(0, 1 - Math.abs(t - 10) / 6.0F);
			}
			default -> {}
		}
		a.roar = rise;
		float punch = Math.max(punchL, punchR);
		a.jaw = 0.03F * (0.5F + 0.5F * sin(time * 0.1F)) + rise * 0.9F + punch * 0.4F + slam * 0.5F;
		a.lean = -rise * 0.1F + slamDown * 0.15F + punch * 0.08F;
		a.headShake = rise * sin(time * 1.6F) * 0.07F;
		a.sway += (punchR - punchL) * 0.16F;
		// griffes : les doigts se referment et s'ouvrent
		float scrape = Math.max(0, sin(time * 0.07F));
		a.curl = 0.2F + 0.4F * scrape * (1 - rise);
		for (int k = 0; k < 2; k++) {
			float sd = k == 0 ? -1 : 1;
			float pk = k == 0 ? punchL : punchR;
			float sw = sin(time * 0.06F + sd * 1.1F);
			float drag = Math.max(0, sin(time * 0.07F + (k == 0 ? 0 : 1.6F)));
			// au repos : bras écartés, mains griffues à hauteur de taille, qui avancent et reculent
			// (amples : les mains avancent, reculent, montent et descendent en griffant l'air)
			float[] w = {sd * (4.3F + 0.3F * sw), 3.5F + 0.45F * sw - 0.4F * drag, 1.2F + 0.85F * drag - 0.3F * (1 - drag)};
			// rugissement : mains levées très haut, grandes ouvertes
			w = lerp(w, new float[] {sd * 5.4F, 10.0F, -0.6F}, rise * 0.95F);
			// coup de poing : la main part loin devant
			w = lerp(w, new float[] {sd * 1.5F, 4.2F, 4.0F}, pk);
			// deux mains levées au-dessus de la tête, puis abattues devant
			w = lerp(w, new float[] {sd * 2.3F, 11.4F, -1.0F}, slam);
			w = lerp(w, new float[] {sd * 2.1F, 1.3F, 3.0F}, slamDown);
			a.wrist[k] = w;
		}
		float[] bm = mul(mul(rotY(a.sway), rotZ(a.roll)), rotX(a.lean));
		// le haut du corps monte et descend avec la respiration
		a.body = new Xf(bm, add(HIP, 0, 0.14F * a.breath, 0), HIP);
		float[] hm = mul(mul(bm, rotX(-a.roar * 0.25F + 0.06F * sin(time * 0.05F + 1.0F))), rotZ(a.headShake + 0.04F * sin(time * 0.037F)));
		a.head = new Xf(hm, a.body.at(FACE_PIVOT), FACE_PIVOT);
		float[] jo = a.head.at(JAW_PIVOT);
		float[] drop = a.head.dir(0, -a.jaw * 0.45F, a.jaw * 0.06F);
		a.jawX = new Xf(mul(hm, rotX(a.jaw * 0.25F)), new float[] {jo[0] + drop[0], jo[1] + drop[1], jo[2] + drop[2]}, JAW_PIVOT);
		return a;
	}

	/** Centre de la paume n° k (local). */
	static float[] hand(Anim an, int k) {
		return add(an.wrist[k], 0, -0.35F, 0.45F);
	}

	static float[] shoulder(Anim an, int k) {
		return an.body.at((k == 0 ? -1 : 1) * 3.4F, 7.6F, -1.6F);
	}

	static float[] elbow(Anim an, int k) {
		float sd = k == 0 ? -1 : 1;
		return add(lerp(shoulder(an, k), an.wrist[k], 0.5F), sd * 1.6F, 0.4F, -1.0F);
	}

	// ---------------------------------------------------------------- formes du corps

	/** Toutes les formes qui fusionnent en un seul corps de venin. */
	static List<Prim> prims(Anim an, int mode) {
		List<Prim> out = new ArrayList<>();
		Xf B = an.body, H = an.head;
		float t = an.time, br = an.breath;
		// bas du corps : longue robe de venin qui tombe jusqu'au sol et s'y étale (le joueur se tient à ses pieds)
		// (la robe s'étale largement au sol, en flaque épaisse)
		out.add(Prim.ellipsoid(0, 0.2F, -2.0F, 3.6F, 0.7F, 2.6F));
		for (int i = 0; i < 9; i++) {
			double ang = Math.toRadians(185 + i * 21);
			out.add(Prim.ellipsoid((float) Math.cos(ang) * 3.5F, 0.18F, -2.0F + (float) Math.sin(ang) * 2.3F, 1.0F + 0.15F * sin(t * 0.05F + i * 1.3F),
					0.55F + 0.1F * sin(t * 0.07F + i), 0.8F));
		}
		out.add(Prim.chain(new float[][] {{0, 0.4F, -2.6F}, {0, 1.9F, -2.35F}, {0, 3.4F, -1.95F}, B.at(0, 4.9F, -1.8F)}, new float[] {2.4F, 1.6F, 1.45F, 1.85F}));
		// le joueur est pris dans le bas de la robe : le poison lui monte jusqu'à la taille, le haut du corps en sort
		out.add(Prim.ellipsoid(0, 0.4F, 0.1F, 0.85F, 0.75F, 0.7F));
		// creux autour du haut du corps du joueur : il en sort, la robe l'entoure par-derrière
		out.add(Prim.capsule(new float[] {0, 1.15F, 0.15F}, new float[] {0, 2.1F, 0.15F}, 0.5F, 0.5F).w(-1.6F));
		for (int s = -1; s <= 1; s += 2) {
			// plis de la robe qui coulent jusqu'au sol de part et d'autre du joueur
			out.add(Prim.chain(new float[][] {B.at(s * 1.5F, 4.4F, -0.9F), {s * 1.75F, 2.2F, -0.55F}, {s * 1.6F, 0.3F, -0.25F}}, new float[] {0.75F, 0.6F, 0.75F}));
		}
		// torse, pectoraux, ventre
		out.add(Prim.ellipsoid(B.at(0, 6.4F + 0.05F * br, -1.75F), 2.4F * (1 + 0.03F * br), 1.8F, 1.65F));
		for (int s = -1; s <= 1; s += 2) {
			out.add(Prim.ellipsoid(B.at(s * 1.15F, 6.55F, -0.8F), 1.25F, 1.0F, 0.85F));
			// épaules énormes et voûtées, trapèzes qui montent vers la tête
			out.add(Prim.ellipsoid(B.at(s * 3.25F, 7.75F + 0.05F * br, -1.75F), 1.65F, 1.45F, 1.45F));
			out.add(Prim.ellipsoid(B.at(s * 1.9F, 8.35F, -1.95F), 1.25F, 1.0F, 1.15F));
		}
		out.add(Prim.ellipsoid(B.at(0, 5.1F, -1.0F), 1.55F, 1.0F, 1.0F));
		out.add(Prim.ellipsoid(B.at(0, 7.5F, -2.9F), 2.2F, 1.4F, 1.2F));
		// petite tête en capuche, posée bas entre les épaules ; creux du visage où se loge le crâne
		out.add(Prim.ellipsoid(H.at(0, 9.35F, -1.0F), 1.32F, 1.4F, 1.22F));
		out.add(Prim.ellipsoid(H.at(0, 8.25F, -0.75F), 1.05F, 0.75F, 0.9F));
		// mâchoire, fente de la gueule qui s'ouvre quand il rugit
		// creux du visage : la capuche l'encadre, le visage sculpté (face) s'y loge
		out.add(Prim.ellipsoid(H.at(0, 8.85F, 0.6F), 0.88F, 1.05F, 0.55F).w(-1.2F));
		out.add(Prim.ellipsoid(an.jawX.at(0, 7.95F, -0.3F), 0.75F, 0.45F, 0.6F));
		for (int i = -1; i <= 1; i++) {
			out.add(Prim.capsule(H.at(i * 0.22F, 8.32F, 0.35F), an.jawX.at(i * 0.22F, 8.2F, 0.35F), 0.16F, 0.16F).w(-2));
		}
		// deux grandes cornes pointues, vers l'extérieur puis vers le haut
		for (int s = -1; s <= 1; s += 2) {
			out.add(Prim.chain(new float[][] {H.at(s * 0.8F, 10.0F, -1.0F), H.at(s * 1.55F, 10.65F, -1.1F), H.at(s * 2.15F, 11.45F, -1.2F),
					H.at(s * 2.4F, 12.3F, -1.28F), H.at(s * 2.2F, 12.85F, -1.32F)}, new float[] {0.62F, 0.48F, 0.33F, 0.17F, 0.05F}));
		}
		// la « main » de doigts de venin dressés sur la tête, bouts arrondis
		float[] fx = {-0.5F, -0.17F, 0.17F, 0.5F}, top = {11.4F, 12.0F, 12.1F, 11.5F};
		for (int i = 0; i < fx.length; i++) {
			float tp = top[i] + 0.15F * sin(t * 0.09F + i * 1.7F) + an.roar * 0.3F;
			out.add(Prim.chain(new float[][] {H.at(fx[i] * 0.7F, 10.2F, -1.15F), H.at(fx[i] * 0.9F, (10.2F + tp) / 2, -1.18F),
					H.at(fx[i] + 0.06F * sin(t * 0.07F + i), tp, -1.2F)}, new float[] {0.24F, 0.18F, 0.17F}));
		}
		if (mode == FULL) {
			for (int k = 0; k < 2; k++) {
				arm(out, an, k);
			}
		}
		if (mode != GHOST) {
			for (int k = 0; k < 2; k++) {
				float[][] w = wing(an, k);
				out.add(Prim.chain(new float[][] {w[0], w[1]}, new float[] {0.4F, 0.28F}));
				for (int f = 0; f < 3; f++) {
					drip(out, w[3 + f], 0.5F + 0.25F * f, 0.16F, t, 50 + f + k * 5);
				}
			}
		}
		// coulures qui pendent : sous les pectoraux, le ventre, les épaules, le dos
		for (int s = -1; s <= 1; s += 2) {
			drip(out, B.at(s * 1.2F, 5.65F, -0.15F), 0.9F, 0.26F, t, 30 + s);
			drip(out, B.at(s * 3.6F, 6.4F, -1.1F), 1.1F, 0.28F, t, 34 + s);
			drip(out, B.at(s * 1.3F, 6.6F, -3.9F), 1.3F, 0.3F, t, 38 + s);
			// coulures qui ruissellent sur le devant de la robe
			runDrip(out, B.at(s * 0.8F, 4.5F, -0.3F), new float[] {s * 0.85F, 1.3F, -0.35F}, 0.24F, t, 42 + s);
		}
		drip(out, B.at(-0.55F, 4.25F, -0.2F), 1.0F, 0.24F, t, 45);
		drip(out, B.at(0.6F, 4.2F, -0.25F), 0.8F, 0.24F, t, 46);
		drip(out, B.at(0, 6.3F, -4.0F), 1.5F, 0.3F, t, 47);
		return out;
	}

	/** Bras énorme (épaule, coude écarté, poignet), muscles, main griffue dont les doigts dégouttent. */
	static void arm(List<Prim> out, Anim an, int k) {
		float t = an.time;
		float[] sh = shoulder(an, k), wr = an.wrist[k], el = elbow(an, k);
		float[] c = {2 * el[0] - (sh[0] + wr[0]) / 2, 2 * el[1] - (sh[1] + wr[1]) / 2, 2 * el[2] - (sh[2] + wr[2]) / 2};
		int n = 7;
		float[][] pts = new float[n][];
		float[] rad = new float[n];
		for (int i = 0; i < n; i++) {
			float q = i / (n - 1.0F), u = 1 - q;
			pts[i] = new float[] {sh[0] * u * u + c[0] * 2 * u * q + wr[0] * q * q, sh[1] * u * u + c[1] * 2 * u * q + wr[1] * q * q,
					sh[2] * u * u + c[2] * 2 * u * q + wr[2] * q * q};
			rad[i] = 1.05F - 0.4F * q + 0.12F * sin(Math.PI * q);
		}
		out.add(Prim.chain(pts, rad).tag(VenomBody.ARM));
		out.add(Prim.ellipsoid(pts[1], 0.95F, 0.95F, 0.95F).tag(VenomBody.ARM));
		out.add(Prim.ellipsoid(lerp(pts[4], pts[5], 0.3F), 0.8F, 0.8F, 0.8F).tag(VenomBody.ARM));
		float[] h = hand(an, k);
		out.add(Prim.ellipsoid(h, 1.3F, 0.8F, 1.3F).tag(VenomBody.ARM));
		for (int f = 0; f < 5; f++) {
			float[][] fp = finger(an, k, f);
			out.add(Prim.chain(fp, new float[] {0.42F, 0.37F, 0.3F, 0.22F}).tag(VenomBody.ARM));
			if (f < 4) {
				drip(out, fp[3], 0.35F + 0.3F * hash(f * 7 + k), 0.12F, t, 60 + f + k * 5);
			}
		}
		drip(out, add(el, 0, -0.8F, 0), 1.1F, 0.24F, t, 13 + k);
		drip(out, add(lerp(el, wr, 0.5F), 0, -0.6F, 0), 0.8F, 0.2F, t, 23 + k);
		drip(out, add(lerp(sh, el, 0.5F), 0, -0.8F, 0), 0.9F, 0.22F, t, 27 + k);
	}

	/** Doigt n° f (4 = pouce) de la main k : 4 points de la base au bout griffu. */
	static float[][] finger(Anim an, int k, int f) {
		float sd = k == 0 ? -1 : 1;
		boolean thumb = f == 4;
		float cx = thumb ? -sd * 1.15F : (f - 1.5F) * 0.62F;
		float curl = an.curl + 0.12F * sin(an.time * 0.1F + f);
		float reach = thumb ? 0.9F : 1.4F;
		float[] h = hand(an, k);
		float[][] pts = new float[4][];
		for (int i = 0; i < 4; i++) {
			float q = i / 3.0F;
			pts[i] = add(h, cx * (1 + 0.25F * q), -0.15F - (1.25F + curl * 0.5F) * q * q, 0.6F + reach * q * (1 - curl * 0.6F));
		}
		return pts;
	}

	/** Aile n° k : racine, coude, bout, puis les trois bouts du bord festonné de la membrane. */
	static float[][] wing(Anim an, int k) {
		float sd = k == 0 ? -1 : 1;
		float up = 0.5F * (an.wingFlap + an.roar * 1.4F);
		float[] r = an.body.at(sd * 2.2F, 9.0F, -2.9F);
		return new float[][] {r, add(r, sd * 2.3F, 3.0F + up * 0.8F, -0.6F), add(r, sd * 5.4F, 3.3F + up * 1.3F, -1.0F), add(r, sd * 5.0F, 0.5F + up * 0.6F, -1.0F),
				add(r, sd * 3.5F, -0.5F + up * 0.3F, -0.9F), add(r, sd * 1.9F, -0.9F, -0.6F)};
	}

	/** Coulure qui pend (le haut est rentré dans le corps), goutte renflée au bout, qui s'allonge et se rétracte. */
	static void drip(List<Prim> out, float[] top, float len, float r, float time, int seed) {
		float l = len * (0.72F + 0.28F * sin(time * 0.09F + seed * 1.7F));
		float sw = sin(time * 0.07F + seed) * 0.05F * l;
		float[] mid = {top[0] + sw * 0.5F, top[1] - l * 0.55F, top[2]};
		float[] bot = {top[0] + sw, top[1] - l, top[2] + sw * 0.3F};
		out.add(Prim.chain(new float[][] {top, mid, bot}, new float[] {r, r * 0.6F, r * 0.92F}));
	}

	/** Coulure qui ruisselle collée au corps, de top jusqu'à bot, renflée en bas. */
	static void runDrip(List<Prim> out, float[] top, float[] bot, float r, float time, int seed) {
		float k = 0.8F + 0.2F * sin(time * 0.06F + seed * 1.3F);
		float[] end = lerp(top, bot, k);
		out.add(Prim.chain(new float[][] {top, lerp(top, end, 0.6F), end}, new float[] {r * 0.9F, r * 0.75F, r * 1.15F}));
	}

	// ---------------------------------------------------------------- détails nets (ajoutés au maillage)

	/** Après le calcul du corps : bord pourpre qui fond, visage sculpté, membranes des ailes. */
	static void finish(VenomBody faceGrid, Anim an, int mode, Mesh m) {
		int n = m.verts;
		for (int i = 0; i < n; i++) {
			if (m.mat[i] != M_BODY) {
				continue;
			}
			// comme sur le visage : le poison est rouge corail, et le haut (tête, capuche, haut des épaules) est pourpre ;
			// le pourpre fond vers le bas en un bord ondulé (ses coulures descendent ensuite par-dessus le corail)
			double a = Math.atan2(m.x[i], m.z[i] - HIP[2]);
			float edge = layerY(0, a, an.time);
			m.crim[i] = VenomBody.smooth(edge - 0.07F, edge + 0.07F, m.y[i]);
			// ombre juste sous le rebord de chaque couche (la couche du dessus déborde sur celle du dessous)
			for (int l = 0; l < LAYERS; l++) {
				float below = layerY(l, a, an.time) - m.y[i];
				float s = VenomBody.smooth(0, 0.05F, below) * (1 - VenomBody.smooth(0.14F, 0.34F, below));
				m.dark[i] = Math.max(m.dark[i], 0.38F * s);
			}
		}
		face(faceGrid, an, m);
		if (mode != GHOST) {
			for (int k = 0; k < 2; k++) {
				float[][] w = wing(an, k);
				membrane(m, w, k == 0 ? -1 : 1);
				// os de l'aile jusqu'au bout pointu, et doigts de la membrane
				float[] mid = lerp(w[1], w[2], 0.5F);
				tube(m, new float[][] {w[1], add(mid, 0, 0.25F, 0), w[2]}, 0.17F, M_DRIP);
				for (int f = 0; f < 3; f++) {
					tube(m, new float[][] {f == 0 ? w[2] : w[1], lerp(f == 0 ? w[2] : w[1], w[3 + f], 0.5F), w[3 + f]}, 0.09F, M_DRIP);
				}
				claw(m, w[2], new float[] {w[2][0] - w[1][0], w[2][1] - w[1][1], w[2][2] - w[1][2]}, 0.6F, 0.15F);
			}
		}
		if (mode == FULL) {
			// griffes pourpres au bout des doigts
			for (int k = 0; k < 2; k++) {
				for (int f = 0; f < 5; f++) {
					float[][] p = finger(an, k, f);
					claw(m, p[3], new float[] {p[3][0] - p[2][0], p[3][1] - p[2][1], p[3][2] - p[2][2]}, 0.5F, 0.17F);
				}
			}
		}
	}

	/** Griffe : cône un peu recourbé, de base (enfoncée dans le doigt) vers dir. */
	static void claw(Mesh m, float[] base, float[] dir, float len, float r) {
		float dl = (float) Math.sqrt(dot(dir, dir)) + 1.0E-6F;
		float ax = dir[0] / dl, ay = dir[1] / dl, az = dir[2] / dl;
		float ux = -az, uz = ax;
		float ul = (float) Math.sqrt(ux * ux + uz * uz);
		if (ul < 1.0E-4F) {
			ux = 1;
			uz = 0;
			ul = 1;
		}
		ux /= ul;
		uz /= ul;
		float vx = ay * uz, vy = az * ux - ax * uz, vz = -ay * ux;
		int sides = 8;
		float[][] ring = {{-0.2F, 1.0F}, {0.4F, 0.65F}, {0.75F, 0.3F}};
		int[][] id = new int[ring.length][sides];
		for (int k = 0; k < ring.length; k++) {
			float along = ring[k][0] * len, rr = ring[k][1] * r, bend = -0.12F * len * ring[k][0] * ring[k][0];
			for (int s = 0; s < sides; s++) {
				double th = s * 2 * Math.PI / sides;
				float c = (float) Math.cos(th), sn = (float) Math.sin(th);
				float nx = ux * c + vx * sn, ny = vy * sn, nz = uz * c + vz * sn;
				id[k][s] = m.vertex(base[0] + ax * along + nx * rr, base[1] + ay * along + ny * rr + bend, base[2] + az * along + nz * rr, nx, ny, nz, M_DRIP);
			}
		}
		int tip = m.vertex(base[0] + ax * len, base[1] + ay * len - 0.12F * len, base[2] + az * len, ax, ay, az, M_DRIP);
		for (int k = 0; k < ring.length - 1; k++) {
			for (int s = 0; s < sides; s++) {
				m.quad(id[k][s], id[k][(s + 1) % sides], id[k + 1][(s + 1) % sides], id[k + 1][s]);
			}
		}
		for (int s = 0; s < sides; s++) {
			m.quad(id[ring.length - 1][s], id[ring.length - 1][(s + 1) % sides], tip, tip);
		}
	}

	/** Grille fine du visage (repère local de la tête, en blocs) : 4,5 cm par cellule. */
	static VenomBody faceGrid() {
		VenomBody g = new VenomBody(0.045F, -1.05F, 7.05F, -0.6F, 48, 66, 34);
		// on garde la part creusée brute : le bord des trous fait le trait rouge, le fond est noir (voir shade)
		g.darkLo = 0;
		g.darkHi = 1;
		return g;
	}

	/**
	 * Visage sculpté DANS le poison (comme dans l'anime : ni crâne ni dents, tout est du venin), sur une grille fine et
	 * fusionné comme le reste du corps : masse de poison rouge corail logée dans la capuche, arcades et pommettes en relief,
	 * orbites et nez creusés en vrais trous profonds (le bord du trou fait le fin trait rouge, le fond est noir), fente de la
	 * gueule creusée d'où pendent les coulures-dents, mâchoire qui coule, coulures pourpres de la capuche par-dessus le front.
	 * Coordonnées : repère local de la tête ; la mâchoire suit son propre repère (jawX), ramené dans celui de la tête.
	 */
	static void face(VenomBody grid, Anim an, Mesh m) {
		Xf H = an.head, J = an.jawX;
		float t = an.time;
		List<Prim> p = new ArrayList<>();
		// masse du visage, arcades, pommettes, museau
		p.add(Prim.ellipsoid(0, 9.0F, -0.05F, 0.82F, 0.72F, 0.45F));
		for (int s = -1; s <= 1; s += 2) {
			p.add(Prim.chain(new float[][] {{s * 0.76F, 9.4F, 0.14F}, {s * 0.44F, 9.52F, 0.28F}, {s * 0.2F, 9.45F, 0.28F}}, new float[] {0.12F, 0.14F, 0.1F}));
			p.add(Prim.ellipsoid(s * 0.55F, 8.72F, 0.2F, 0.24F, 0.2F, 0.22F));
			// petites coulures qui fondent sous les pommettes
			p.add(Prim.chain(new float[][] {{s * 0.66F, 8.6F, 0.14F}, {s * 0.67F, 8.35F, 0.17F}, {s * 0.68F, 8.18F - 0.08F * sin(t * 0.07F + s), 0.18F}},
					new float[] {0.07F, 0.05F, 0.065F}));
		}
		p.add(Prim.ellipsoid(0, 8.48F, 0.08F, 0.54F, 0.2F, 0.3F));
		// trous : orbites profondes, nez (deux petits trous), fente de la gueule (qui s'ouvre avec la mâchoire)
		for (int s = -1; s <= 1; s += 2) {
			p.add(Prim.ellipsoid(s * 0.4F, 9.07F, 0.45F, 0.24F, 0.26F, 0.45F).w(-4));
			p.add(Prim.ellipsoid(s * 0.07F, 8.72F, 0.42F, 0.06F, 0.11F, 0.3F).w(-4));
		}
		for (int i = -1; i <= 1; i++) {
			float[] a = {i * 0.36F, 8.31F, 0.32F};
			float[] b = H.inv(J.at(i * 0.36F, 8.24F, 0.32F));
			p.add(Prim.capsule(a, b, 0.13F, 0.13F).w(-3));
		}
		// coulures-dents qui pendent devant la fente (par-dessus : la fente ne les creuse pas)
		for (int i = 0; i < 7; i++) {
			float x = -0.36F + i * 0.12F;
			float z = 0.29F - 0.12F * (x / 0.4F) * (x / 0.4F);
			float l = 0.36F + 0.06F * hash(i * 17) + 0.02F * sin(t * 0.07F + i);
			p.add(Prim.chain(new float[][] {{x, 8.46F, z - 0.03F}, {x, 8.46F - l * 0.6F, z}, {x, 8.46F - l, z + 0.01F}}, new float[] {0.055F, 0.045F, 0.06F})
					.over());
		}
		// mâchoire qui fond en longues coulures
		p.add(Prim.ellipsoid(H.inv(J.at(0, 7.98F, 0.0F)), 0.5F, 0.27F, 0.34F));
		for (int i = 0; i < 6; i++) {
			float x = -0.33F + i * 0.132F;
			float l = 0.3F + 0.4F * hash(i * 13) * (0.85F + 0.15F * sin(t * 0.08F + i));
			p.add(Prim.chain(new float[][] {H.inv(J.at(x, 7.86F, 0.2F)), H.inv(J.at(x, 7.86F - l * 0.55F, 0.24F)), H.inv(J.at(x, 7.86F - l, 0.25F))},
					new float[] {0.06F, 0.045F, 0.06F}));
		}
		// coulures pourpres de la capuche qui coulent par-dessus le front
		float[] hx = {-0.5F, 0.0F, 0.46F};
		for (int i = 0; i < hx.length; i++) {
			float l = 0.35F + 0.3F * hash(i * 31) + 0.05F * sin(t * 0.08F + i * 2.1F);
			p.add(Prim.chain(new float[][] {{hx[i], 9.95F, 0.12F}, {hx[i], 9.75F - l * 0.4F, 0.3F}, {hx[i], 9.78F - l, 0.36F}}, new float[] {0.14F, 0.1F, 0.12F})
					.tag(VenomBody.PAINT));
		}
		int first = m.verts;
		grid.add(p, m);
		// repère de la tête -> repère du démon ; matière « visage »
		for (int i = first; i < m.verts; i++) {
			float[] q = H.at(m.x[i], m.y[i], m.z[i]);
			float[] n = H.dir(m.nx[i], m.ny[i], m.nz[i]);
			float nl = (float) Math.sqrt(dot(n, n)) + 1.0E-6F;
			m.x[i] = q[0];
			m.y[i] = q[1];
			m.z[i] = q[2];
			m.nx[i] = n[0] / nl;
			m.ny[i] = n[1] / nl;
			m.nz[i] = n[2] / nl;
			m.mat[i] = M_FACE;
		}
		// fonds noirs des trous (on ne voit pas la capuche à travers), fond pourpre sombre de la gueule
		for (int s = -1; s <= 1; s += 2) {
			ellipsoid(m, H.at(s * 0.4F, 9.07F, -0.02F), H.dir(0.28F, 0, 0), H.dir(0, 0.3F, 0), H.dir(0, 0, 0.16F), M_CAVITY);
		}
		ellipsoid(m, H.at(0, 8.74F, 0.05F), H.dir(0.16F, 0, 0), H.dir(0, 0.13F, 0), H.dir(0, 0, 0.12F), M_CAVITY);
		float[] top = H.at(0, 8.31F, 0.02F), bot = J.at(0, 8.24F, 0.02F);
		float[] ud = {top[0] - bot[0], top[1] - bot[1], top[2] - bot[2]};
		float ul = (float) Math.sqrt(dot(ud, ud)) + 1.0E-4F, hh = ul / 2 + 0.16F;
		ellipsoid(m, lerp(top, bot, 0.5F), H.dir(0.5F, 0, 0), new float[] {ud[0] / ul * hh, ud[1] / ul * hh, ud[2] / ul * hh}, H.dir(0, 0, 0.14F), M_MAW);
	}

	/** Ellipsoïde orienté (demi-axes ax, ay, az déjà orientés). */
	static void ellipsoid(Mesh m, float[] c, float[] ax, float[] ay, float[] az, int mat) {
		ellipsoid(m, c, ax, ay, az, mat, 16, 10);
	}

	/** Ellipsoïde orienté, avec nu x nv facettes (moins pour les petites gouttes et bulles). */
	static void ellipsoid(Mesh m, float[] c, float[] ax, float[] ay, float[] az, int mat, int nu, int nv) {
		float la = dot(ax, ax), lb = dot(ay, ay), lc = dot(az, az);
		int[][] id = new int[nv + 1][nu];
		for (int j = 0; j <= nv; j++) {
			double ph = Math.PI * j / nv - Math.PI / 2;
			for (int i = 0; i < nu; i++) {
				double th = 2 * Math.PI * i / nu;
				float x = (float) (Math.cos(ph) * Math.cos(th)), y = (float) (Math.cos(ph) * Math.sin(th)), z = (float) Math.sin(ph);
				float px = c[0] + ax[0] * x + ay[0] * y + az[0] * z, py = c[1] + ax[1] * x + ay[1] * y + az[1] * z, pz = c[2] + ax[2] * x + ay[2] * y + az[2] * z;
				float nx = ax[0] * x / la + ay[0] * y / lb + az[0] * z / lc, ny = ax[1] * x / la + ay[1] * y / lb + az[1] * z / lc,
						nz = ax[2] * x / la + ay[2] * y / lb + az[2] * z / lc;
				float nl = (float) Math.sqrt(nx * nx + ny * ny + nz * nz) + 1.0E-6F;
				id[j][i] = m.vertex(px, py, pz, nx / nl, ny / nl, nz / nl, mat);
			}
		}
		for (int j = 0; j < nv; j++) {
			for (int i = 0; i < nu; i++) {
				m.quad(id[j][i], id[j][(i + 1) % nu], id[j + 1][(i + 1) % nu], id[j + 1][i]);
			}
		}
	}

	static void sphere(Mesh m, float[] c, float r, int mat) {
		ellipsoid(m, c, new float[] {r, 0, 0}, new float[] {0, r, 0}, new float[] {0, 0, r}, mat, 9, 6);
	}

	/** Membrane d'aile de chauve-souris : bord du haut (os), bord du bas festonné entre les doigts, trait orange au bord. */
	static void membrane(Mesh m, float[][] w, float sd) {
		int n = 18, rows = 4;
		float[] lowStart = add(w[0], 0, -0.6F, -0.3F);
		float[][][] P = new float[rows][n + 1][];
		float[][] edge = new float[n + 1][];
		for (int i = 0; i <= n; i++) {
			float q = i / (float) n;
			// bord du haut en arc (de la racine au bout pointu, en passant près du coude)
			float u = 1 - q;
			float[] top = {w[0][0] * u * u + w[1][0] * 2 * u * q + w[2][0] * q * q, w[0][1] * u * u + w[1][1] * 2 * u * q + w[2][1] * q * q,
					w[0][2] * u * u + w[1][2] * 2 * u * q + w[2][2] * q * q};
			float[] low = q < 1 / 3.0F ? lerp(lowStart, w[5], q * 3) : q < 2 / 3.0F ? lerp(w[5], w[4], q * 3 - 1) : lerp(w[4], w[3], q * 3 - 2);
			// festons profonds entre les doigts
			low = add(low, 0, 1.1F * (float) Math.pow(Math.abs(sin(q * Math.PI * 3)), 0.7), 0);
			edge[i] = low;
			for (int r = 0; r < rows; r++) {
				float v = r / (rows - 1.0F);
				float sag = sin(Math.PI * v) * sin(Math.PI * q) * 0.35F;
				P[r][i] = add(lerp(top, low, v), 0, 0, -sag);
			}
		}
		int[][] id = new int[rows][n + 1];
		for (int r = 0; r < rows; r++) {
			for (int i = 0; i <= n; i++) {
				float[] a = P[r][Math.min(n, i + 1)], b = P[r][Math.max(0, i - 1)];
				float[] c = P[Math.min(rows - 1, r + 1)][i], d = P[Math.max(0, r - 1)][i];
				float ex = a[0] - b[0], ey = a[1] - b[1], ez = a[2] - b[2], fx = c[0] - d[0], fy = c[1] - d[1], fz = c[2] - d[2];
				float nx = ey * fz - ez * fy, ny = ez * fx - ex * fz, nz = ex * fy - ey * fx;
				float l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz) + 1.0E-6F;
				id[r][i] = m.vertex(P[r][i][0], P[r][i][1], P[r][i][2], nx / l, ny / l, nz / l, M_MEMBRANE);
			}
		}
		for (int r = 0; r < rows - 1; r++) {
			for (int i = 0; i < n; i++) {
				m.quad(id[r][i], id[r][i + 1], id[r + 1][i + 1], id[r + 1][i]);
			}
		}
		tube(m, edge, 0.06F, M_RING);
	}

	/** Fin tube le long d'une ligne (trait orange du bord des ailes). */
	static void tube(Mesh m, float[][] pts, float r, int mat) {
		int sides = 6;
		int[][] id = new int[pts.length][sides];
		for (int i = 0; i < pts.length; i++) {
			float[] a = pts[Math.max(0, i - 1)], b = pts[Math.min(pts.length - 1, i + 1)];
			float tx = b[0] - a[0], ty = b[1] - a[1], tz = b[2] - a[2];
			float tl = (float) Math.sqrt(tx * tx + ty * ty + tz * tz) + 1.0E-6F;
			tx /= tl;
			ty /= tl;
			tz /= tl;
			// deux axes perpendiculaires à la ligne
			float ux = -tz, uy = 0, uz = tx;
			float ul = (float) Math.sqrt(ux * ux + uz * uz);
			if (ul < 1.0E-4F) {
				ux = 1;
				uz = 0;
				ul = 1;
			}
			ux /= ul;
			uz /= ul;
			float vx = ty * uz - tz * uy, vy = tz * ux - tx * uz, vz = tx * uy - ty * ux;
			for (int s = 0; s < sides; s++) {
				double th = s * 2 * Math.PI / sides;
				float cx = (float) Math.cos(th), cy = (float) Math.sin(th);
				float nx = ux * cx + vx * cy, ny = uy * cx + vy * cy, nz = uz * cx + vz * cy;
				id[i][s] = m.vertex(pts[i][0] + nx * r, pts[i][1] + ny * r, pts[i][2] + nz * r, nx, ny, nz, mat);
			}
		}
		for (int i = 0; i < pts.length - 1; i++) {
			for (int s = 0; s < sides; s++) {
				m.quad(id[i][s], id[i][(s + 1) % sides], id[i + 1][(s + 1) % sides], id[i + 1][s]);
			}
		}
	}

	/** Construit le maillage complet du démon pour cet état animé. */
	static void build(VenomBody body, VenomBody faceGrid, Anim an, int mode, Mesh out) {
		long t0 = System.nanoTime();
		out.verts = 0;
		out.quadCount = 0;
		out.tipCount = 0;
		body.begin();
		body.splat(prims(an, mode));
		body.end(out);
		// détails posés sur la surface calculée : couches qui fondent, coulures, bulles
		layers(body, an, out);
		drips(body, an, out);
		bubbles(body, an, out);
		finish(faceGrid, an, mode, out);
		out.buildMs = (System.nanoTime() - t0) / 1.0E6F;
	}

	/**
	 * Point de la surface en venant de l'extérieur : rayon horizontal d'angle ang autour de l'axe vertical (cx, cz), à la
	 * hauteur y, depuis la distance rMax (null : rien, ou départ déjà dans le poison). [x, y, z, distance à l'axe].
	 */
	static float[] probe(VenomBody body, float cx, float cz, double ang, float y, float rMax) {
		float dx = (float) Math.sin(ang), dz = (float) Math.cos(ang);
		if (body.sample(cx + dx * rMax, y, cz + dz * rMax) >= VenomBody.T) {
			return null;
		}
		for (float r = rMax; r > 0.1F; r -= 0.05F) {
			float x = cx + dx * r, z = cz + dz * r;
			if (body.sample(x, y, z) >= VenomBody.T) {
				return new float[] {x, y, z, r};
			}
		}
		return null;
	}

	/**
	 * Chemin d'une coulure qui part de p0 (sondé autour de l'axe (cx, cz), angle ang) : elle ruisselle collée à la surface,
	 * puis pend dans le vide là où le corps rentre. Points : x, y, z, 1 = collé / 0 = pend. Null si trop court.
	 */
	static List<float[]> dripPath(VenomBody body, float cx, float cz, double ang, float[] p0, float len, float rMax) {
		List<float[]> pts = new ArrayList<>();
		pts.add(new float[] {p0[0], p0[1], p0[2], 1});
		float prevR = p0[3], done = 0;
		while (done < len) {
			float step = Math.min(0.25F, len - done);
			float y = pts.get(pts.size() - 1)[1] - step;
			float[] pk = y < 0.2F ? null : probe(body, cx, cz, ang, y, rMax);
			if (pk == null || Math.abs(prevR - pk[3]) > 0.4F) {
				float[] last = pts.get(pts.size() - 1);
				float rest = Math.min(len - done, 1.2F);
				for (int k = 1; k <= 3; k++) {
					pts.add(new float[] {last[0], last[1] - rest * k / 3, last[2], 0});
				}
				break;
			}
			pts.add(new float[] {pk[0], pk[1], pk[2], 1});
			prevR = pk[3];
			done += step;
		}
		return pts.size() < 3 ? null : pts;
	}

	/** Hauteur du bord de la couche n° l (0 = capuche pourpre) à l'angle a : ondulé, il ondoie doucement. */
	static float layerY(int l, double a, float t) {
		float[] base = {8.3F, 6.55F, 4.75F, 2.8F};
		return base[l] + 0.35F * (float) Math.sin(a * (7 - l) + 0.6 + l * 1.7) + 0.2F * (float) Math.sin(a * 13 + 2.1 + l)
				+ 0.15F * sin(t * 0.03F + a * 3 + l);
	}

	static final int LAYERS = 4;

	/**
	 * Couches de poison qui fondent les unes sur les autres (comme dans l'anime) : à chaque bord ondulé, un rebord en relief
	 * fait le tour du corps (interrompu là où un bras passe devant), d'où pendent des coulures ; juste sous le rebord, une
	 * ombre (dans finish). La première couche est la capuche pourpre ; les autres sont en poison corail.
	 */
	static void layers(VenomBody body, Anim an, Mesh m) {
		float t = an.time;
		for (int l = 0; l < LAYERS; l++) {
			int n = 52;
			List<float[]> seg = new ArrayList<>();
			float prevR = -1;
			int mat = l == 0 ? M_DRIP : M_GOO;
			for (int i = 0; i <= n; i++) {
				double ang = i / (double) n * 2 * Math.PI;
				double a = Math.atan2(Math.sin(ang), Math.cos(ang));
				float y = layerY(l, ang, t);
				float[] p = probe(body, 0, HIP[2], ang, y, 7.4F);
				// pas de rebord sur le visage (la capuche l'encadre) ; on coupe là où la surface saute (un bras devant)
				boolean ok = p != null && !(l == 0 && Math.abs(a) < 0.62) && (prevR < 0 || Math.abs(p[3] - prevR) < 0.35F);
				if (ok) {
					seg.add(new float[] {p[0], p[1], p[2], (float) ang});
					// coulures qui pendent du rebord
					if (i % 3 == 1 && hash(i * 17 + l * 101) < 0.75F) {
						float len = (0.5F + 1.6F * hash(i * 31 + l * 7)) * (0.85F + 0.15F * sin(t * 0.06F + i + l));
						List<float[]> path = dripPath(body, 0, HIP[2], ang, p, len, 7.4F);
						if (path != null) {
							dripTube(m, path, (float) Math.sin(ang), (float) Math.cos(ang), 0.12F + 0.07F * hash(i * 13 + l), mat);
						}
					}
				}
				if (!ok || i == n) {
					if (seg.size() >= 3) {
						lip(m, seg, 0.14F, mat);
					}
					seg.clear();
				}
				prevR = p != null ? p[3] : -1;
			}
		}
	}

	/** Rebord d'une couche : tube aplati contre le corps le long du bord ondulé (le 4e nombre de chaque point = angle). */
	static void lip(Mesh m, List<float[]> pts, float r, int mat) {
		int n = pts.size(), sides = 8;
		int[][] id = new int[n][sides];
		for (int i = 0; i < n; i++) {
			float[] p = pts.get(i), pa = pts.get(Math.max(0, i - 1)), pb = pts.get(Math.min(n - 1, i + 1));
			float ox = (float) Math.sin(p[3]), oz = (float) Math.cos(p[3]);
			float tx = pb[0] - pa[0], ty = pb[1] - pa[1], tz = pb[2] - pa[2];
			float tl = (float) Math.sqrt(tx * tx + ty * ty + tz * tz) + 1.0E-6F;
			tx /= tl;
			ty /= tl;
			tz /= tl;
			float dot = ox * tx + oz * tz;
			float uX = ox - tx * dot, uY = -ty * dot, uZ = oz - tz * dot;
			float ul = (float) Math.sqrt(uX * uX + uY * uY + uZ * uZ) + 1.0E-6F;
			uX /= ul;
			uY /= ul;
			uZ /= ul;
			float vX = ty * uZ - tz * uY, vY = tz * uX - tx * uZ, vZ = tx * uY - ty * uX;
			// aux deux bouts, le rebord rentre dans le corps
			float end = Math.min(1, Math.min(i, n - 1 - i) / 2.0F);
			float w = r * (0.5F + 0.5F * end), d = r * 0.5F * (0.4F + 0.6F * end);
			float push = d * 0.3F - (1 - end) * d;
			for (int s = 0; s < sides; s++) {
				double th = s * 2 * Math.PI / sides;
				float c = (float) Math.cos(th), sn = (float) Math.sin(th);
				float nx = uX * c / d + vX * sn / w, ny = uY * c / d + vY * sn / w, nz = uZ * c / d + vZ * sn / w;
				float nl = (float) Math.sqrt(nx * nx + ny * ny + nz * nz) + 1.0E-6F;
				id[i][s] = m.vertex(p[0] + uX * (c * d + push) + vX * sn * w, p[1] + uY * (c * d + push) + vY * sn * w,
						p[2] + uZ * (c * d + push) + vZ * sn * w, nx / nl, ny / nl, nz / nl, mat);
			}
		}
		for (int i = 0; i < n - 1; i++) {
			for (int s = 0; s < sides; s++) {
				m.quad(id[i][s], id[i][(s + 1) % sides], id[i + 1][(s + 1) % sides], id[i + 1][s]);
			}
		}
	}

	/**
	 * Bulles qui gonflent à la surface du poison puis éclatent (le maillage est recalculé ~40 fois par seconde : on les voit
	 * grossir) ; brillantes, rouge corail, à moitié enfoncées dans le corps.
	 */
	static void bubbles(VenomBody body, Anim an, Mesh m) {
		float t = an.time;
		for (int i = 0; i < 32; i++) {
			float speed = 0.012F + 0.012F * hash(i * 3 + 1);
			float ph = t * speed + hash(i * 5 + 2);
			int cycle = (int) Math.floor(ph);
			float f = ph - cycle;
			// chaque cycle : la bulle apparaît ailleurs
			double ang = hash(i * 7 + cycle * 131) * 2 * Math.PI;
			float y = 0.4F + 9.0F * hash(i * 11 + cycle * 71);
			double a = Math.atan2(Math.sin(ang), Math.cos(ang));
			if (Math.abs(a) < 0.6 && y > 7.4F) {
				continue;
			}
			float[] p = probe(body, 0, HIP[2], ang, y, 7.4F);
			if (p == null) {
				continue;
			}
			float r = (0.08F + 0.16F * hash(i * 13 + cycle)) * (float) Math.pow(Math.sin(Math.PI * Math.min(1, f * 1.15F)), 0.6);
			if (r < 0.02F) {
				continue;
			}
			float ox = (float) Math.sin(ang), oz = (float) Math.cos(ang);
			sphereAt(m, new float[] {p[0] + ox * r * 0.35F, p[1], p[2] + oz * r * 0.35F}, r, M_GOO);
		}
	}

	static void sphereAt(Mesh m, float[] c, float r, int mat) {
		ellipsoid(m, c, new float[] {r, 0, 0}, new float[] {0, r, 0}, new float[] {0, 0, r}, mat, 9, 6);
	}

	/**
	 * Coulures nettes partout sur le corps (comme sur le visage) : chacune part d'un point de la surface, ruisselle collée à
	 * la surface (aplatie dessus, en léger relief), puis pend dans le vide là où le corps rentre (sous les épaules, les bras,
	 * le torse) et finit en goutte ronde ; pourpres, avec leur fin contour rouge ; elles s'allongent et se rétractent.
	 * Autour du tronc, puis des épaules et des bras.
	 */
	static void drips(VenomBody body, Anim an, Mesh m) {
		dripGroup(body, an, m, 0, HIP[2], 7.4F, 40, 6.4F, 10.4F, 0, true);
		for (int k = 0; k < 2; k++) {
			float[] sh = shoulder(an, k), el = elbow(an, k), wr = an.wrist[k];
			dripGroup(body, an, m, sh[0], sh[2], 2.8F, 10, 7.4F, 9.3F, 100 + k * 50, false);
			float[] fa = lerp(el, wr, 0.4F);
			dripGroup(body, an, m, fa[0], fa[2], 2.2F, 12, wr[1] + 0.3F, el[1] + 0.6F, 200 + k * 50, false);
		}
	}

	static void dripGroup(VenomBody body, Anim an, Mesh m, float cx, float cz, float rMax, int n, float yLo, float yHi, int seed, boolean skipFace) {
		float t = an.time;
		for (int j = 0; j < n; j++) {
			int i = seed + j;
			double ang = (j + 0.6 * hash(i * 7 + 1)) / n * 2 * Math.PI;
			float y0 = yLo + (yHi - yLo) * hash(i * 13 + 5);
			double a = Math.atan2(Math.sin(ang), Math.cos(ang));
			// pas sur le visage (il a ses propres coulures)
			if (skipFace && Math.abs(a) < 0.55 && y0 > 7.2F) {
				continue;
			}
			float len = (1.0F + 2.2F * hash(i * 29 + 3)) * (0.85F + 0.15F * sin(t * 0.05F + i * 1.3F));
			float[] p0 = probe(body, cx, cz, ang, y0, rMax);
			if (p0 == null) {
				continue;
			}
			List<float[]> pts = dripPath(body, cx, cz, ang, p0, len, rMax);
			if (pts != null) {
				dripTube(m, pts, (float) Math.sin(ang), (float) Math.cos(ang), 0.15F + 0.1F * hash(i * 41 + 9), M_DRIP);
			}
		}
	}

	/**
	 * Coulure fluide le long du chemin : elle sort large et plate du corps (fondue dedans), s'affine en ruisselant collée
	 * à la surface (aplatie), s'arrondit quand elle pend, se resserre en un petit col et finit en vraie goutte (larme).
	 */
	static void dripTube(Mesh m, List<float[]> raw, float ox, float oz, float r0, int mat) {
		List<float[]> pts = smoothPath(raw, 2);
		int n = pts.size(), sides = 8;
		float[] acc = new float[n];
		for (int i = 1; i < n; i++) {
			float[] a = pts.get(i - 1), b = pts.get(i);
			acc[i] = acc[i - 1] + (float) Math.sqrt((b[0] - a[0]) * (b[0] - a[0]) + (b[1] - a[1]) * (b[1] - a[1]) + (b[2] - a[2]) * (b[2] - a[2]));
		}
		float total = Math.max(1.0E-4F, acc[n - 1]);
		int[][] id = new int[n][sides];
		for (int i = 0; i < n; i++) {
			float[] p = pts.get(i), pa = pts.get(Math.max(0, i - 1)), pb = pts.get(Math.min(n - 1, i + 1));
			float q = acc[i] / total;
			float f = q < 0.12F ? 1.9F - 5.0F * q : 1.3F - 0.35F * (q - 0.12F) / 0.88F;
			boolean flat = p[3] > 0.5F;
			float w = r0 * f * (flat ? 1.2F : 1), d = r0 * f * (flat ? (q < 0.12F ? 0.3F : 0.55F) : 1);
			// axes : le long du chemin, vers l'extérieur du corps, en travers
			float tx = pb[0] - pa[0], ty = pb[1] - pa[1], tz = pb[2] - pa[2];
			float tl = (float) Math.sqrt(tx * tx + ty * ty + tz * tz) + 1.0E-6F;
			tx /= tl;
			ty /= tl;
			tz /= tl;
			float dot = ox * tx + oz * tz;
			float uX = ox - tx * dot, uY = -ty * dot, uZ = oz - tz * dot;
			float ul = (float) Math.sqrt(uX * uX + uY * uY + uZ * uZ) + 1.0E-6F;
			uX /= ul;
			uY /= ul;
			uZ /= ul;
			float vX = ty * uZ - tz * uY, vY = tz * uX - tx * uZ, vZ = tx * uY - ty * uX;
			// collée : à moitié enfoncée dans le corps (le départ s'y enfonce tout à fait) ; qui pend : centrée sur le chemin
			float push = flat ? d * 0.35F - (q < 0.05F ? d * 1.2F : 0) : 0;
			for (int s = 0; s < sides; s++) {
				double th = s * 2 * Math.PI / sides;
				float c = (float) Math.cos(th), sn = (float) Math.sin(th);
				float nx = uX * c / d + vX * sn / w, ny = uY * c / d + vY * sn / w, nz = uZ * c / d + vZ * sn / w;
				float nl = (float) Math.sqrt(nx * nx + ny * ny + nz * nz) + 1.0E-6F;
				id[i][s] = m.vertex(p[0] + uX * (c * d + push) + vX * sn * w, p[1] + uY * (c * d + push) + vY * sn * w,
						p[2] + uZ * (c * d + push) + vZ * sn * w, nx / nl, ny / nl, nz / nl, mat);
			}
		}
		for (int i = 0; i < n - 1; i++) {
			for (int s = 0; s < sides; s++) {
				int s2 = (s + 1) % sides;
				m.quad(id[i][s], id[i][s2], id[i + 1][s2], id[i + 1][s]);
			}
		}
		// la goutte au bout : une larme, un peu plus longue que large
		float[] e = pts.get(n - 1);
		float rr = r0 * 1.05F;
		float out = e[3] > 0.5F ? rr * 0.45F : 0;
		if (e[3] < 0.5F) {
			m.tip(e[0], e[1] - rr * 1.6F, e[2]);
		}
		ellipsoid(m, new float[] {e[0] + ox * out, e[1] - rr * 0.35F, e[2] + oz * out}, new float[] {rr, 0, 0}, new float[] {0, rr * 1.3F, 0},
				new float[] {0, 0, rr}, mat, 9, 6);
	}

	/** Courbe lisse passant par les points (Catmull-Rom), sub points intermédiaires par segment ; le 4e nombre suit. */
	static List<float[]> smoothPath(List<float[]> raw, int sub) {
		List<float[]> out = new ArrayList<>();
		int n = raw.size();
		for (int i = 0; i < n - 1; i++) {
			float[] p0 = raw.get(Math.max(0, i - 1)), p1 = raw.get(i), p2 = raw.get(i + 1), p3 = raw.get(Math.min(n - 1, i + 2));
			for (int k = 0; k < sub; k++) {
				float t = k / (float) sub, t2 = t * t, t3 = t2 * t;
				float[] p = new float[4];
				for (int c = 0; c < 3; c++) {
					p[c] = 0.5F * (2 * p1[c] + (-p0[c] + p2[c]) * t + (2 * p0[c] - 5 * p1[c] + 4 * p2[c] - p3[c]) * t2 + (-p0[c] + 3 * p1[c] - 3 * p2[c] + p3[c]) * t3);
				}
				p[3] = t < 0.5F ? p1[3] : p2[3];
				out.add(p);
			}
		}
		out.add(raw.get(n - 1).clone());
		return out;
	}

	// ---------------------------------------------------------------- rendu (commun au jeu et à l'aperçu)

	/** Reçoit les quadrilatères (positions relatives à la caméra, couleurs ARGB, coordonnées de texture). */
	interface Sink {
		void quad(float[] p, int[] c, float[] uv);
	}

	/** Image en cours : positions relatives à la caméra, normales, couleurs, positions de la coque du contour. */
	static final class View {
		float[] px = new float[0], py = new float[0], pz = new float[0], nx = new float[0], ny = new float[0], nz = new float[0];
		float[] hx = new float[0], hy = new float[0], hz = new float[0];
		int[] col = new int[0];
		Mesh mesh;
		float alpha;
		Paint paint = RED;

		void ensure(int n) {
			if (px.length < n) {
				int c = n + n / 4;
				px = new float[c];
				py = new float[c];
				pz = new float[c];
				nx = new float[c];
				ny = new float[c];
				nz = new float[c];
				hx = new float[c];
				hy = new float[c];
				hz = new float[c];
				col = new int[c];
			}
		}
	}

	/**
	 * Couleur d'un sommet (dessin animé) : l'éclairage suit la caméra (lumière d'en haut, un peu de face et de côté), pour
	 * que le démon soit toujours lisible ; deux aplats nets, éclairé et ombre violacée.
	 */
	static int shade(int mat, float px, float py, float pz, float nx, float ny, float nz, float crim, float dark, float k, Paint pal) {
		if (mat == M_PUPIL) {
			return EYE;
		}
		if (mat == M_GLOW) {
			// yeux des hydres : blanc qui luit (un peu teinté de la couleur du reflet)
			return mix(0xFFFFFF, pal.shine, 0.2F);
		}
		if (mat == M_RING) {
			return pal.outline;
		}
		float vl = (float) Math.sqrt(px * px + py * py + pz * pz) + 1.0E-6F;
		float vx = -px / vl, vy = -py / vl, vz = -pz / vl;
		float nv = nx * vx + ny * vy + nz * vz;
		if (mat == M_CAVITY) {
			return mix(CAVITY, 0x2A030E, Math.max(0, nv) * Math.max(0, nv) * 0.7F);
		}
		if (mat == M_MAW) {
			// gueule : pourpre très sombre (entre les coulures, comme dans l'anime), plus noire au fond
			return mix(0x0E0208, MAW, Math.max(0, nv));
		}
		if (nv < 0 && mat == M_MEMBRANE) {
			nx = -nx;
			ny = -ny;
			nz = -nz;
		}
		// lumière : d'en haut, un peu vers la caméra et de côté
		float sx = vz, sz = -vx;
		float sl = (float) Math.sqrt(sx * sx + sz * sz) + 1.0E-6F;
		float lx = 0.5F * vx + 0.35F * sx / sl, ly = 0.75F + 0.5F * vy, lz = 0.5F * vz + 0.35F * sz / sl;
		float ll = (float) Math.sqrt(lx * lx + ly * ly + lz * lz);
		float nl = (nx * lx + ny * ly + nz * lz) / ll;
		float lit = VenomBody.smooth(0.06F, 0.16F, nl);
		float lightK = 0.6F + 0.4F * k;
		int c = switch (mat) {
			case M_GOO, M_FACE -> mix(pal.goD, pal.goL, lit);
			case M_MEMBRANE -> mix(MEMB_D, MEMB_L, lit);
			case M_DRIP -> mix(pal.puD, pal.puL, lit);
			// corps : poison pourpre, coulures rouge corail (peintes), creux profonds noirs
			default -> mix(mix(mix(pal.goD, pal.goL, lit), mix(pal.puD, pal.puL, lit), crim), 0, dark);
		};
		if (mat == M_FACE) {
			// coulures de la capuche (pourpres) par-dessus le poison corail du visage
			c = mix(c, mix(pal.puD, pal.puL, lit), crim);
		}
		c = scale(c, lightK);
		if (mat == M_GOO || mat == M_FACE || mat == M_BODY || mat == M_DRIP) {
			// reflet net de liquide (petites taches rose pâle, comme au bout des coulures de l'anime)
			float hx = lx / ll + vx, hy = ly / ll + vy, hz = lz / ll + vz;
			float hl = (float) Math.sqrt(hx * hx + hy * hy + hz * hz) + 1.0E-6F;
			float sp = mat == M_BODY ? VenomBody.smooth(0.978F, 0.992F, (nx * hx + ny * hy + nz * hz) / hl) * 0.55F * (1 - crim * 0.6F)
					: VenomBody.smooth(0.97F, 0.99F, (nx * hx + ny * hy + nz * hz) / hl) * 0.65F * (mat == M_FACE ? 1 - crim : 1);
			c = mix(c, pal.shine, sp * (1 - dark));
		}
		if (mat == M_FACE) {
			// trous creusés dans le poison : fin trait rouge au bord, puis noir au fond
			float rim = VenomBody.smooth(0.2F, 0.25F, dark) * (1 - VenomBody.smooth(0.38F, 0.43F, dark));
			c = mix(c, pal.outline, rim);
			c = mix(c, CAVITY, VenomBody.smooth(0.42F, 0.47F, dark));
		}
		return c;
	}

	/**
	 * Prépare l'image : maillage local -> relatif à la caméra (origine o, axes X Y Z, échelle s), normales, couleurs, et
	 * la coque du contour (sommets poussés le long de la normale).
	 */
	static void prepare(Mesh m, float[] o, float[] X, float[] Y, float[] Z, float s, float k, float alpha, View w, Paint pal) {
		w.paint = pal;
		int n = m.verts;
		w.ensure(n);
		w.mesh = m;
		w.alpha = alpha;
		int a = clampAlpha(alpha);
		float t = OUTLINE_W;
		for (int i = 0; i < n; i++) {
			float lx = m.x[i] * s, ly = m.y[i] * s, lz = m.z[i] * s;
			float x = o[0] + X[0] * lx + Y[0] * ly + Z[0] * lz, y = o[1] + X[1] * lx + Y[1] * ly + Z[1] * lz, z = o[2] + X[2] * lx + Y[2] * ly + Z[2] * lz;
			float nx = X[0] * m.nx[i] + Y[0] * m.ny[i] + Z[0] * m.nz[i], ny = X[1] * m.nx[i] + Y[1] * m.ny[i] + Z[1] * m.nz[i],
					nz = X[2] * m.nx[i] + Y[2] * m.ny[i] + Z[2] * m.nz[i];
			w.px[i] = x;
			w.py[i] = y;
			w.pz[i] = z;
			w.nx[i] = nx;
			w.ny[i] = ny;
			w.nz[i] = nz;
			// contour plus fin autour des petites coulures du visage
			float ti = m.mat[i] == M_GOO || m.mat[i] == M_DRIP ? t * 0.6F : t;
			w.hx[i] = x + nx * ti;
			w.hy[i] = y + ny * ti;
			w.hz[i] = z + nz * ti;
			w.col[i] = a | shade(m.mat[i], x, y, z, nx, ny, nz, m.crim[i], m.dark[i], k, pal);
		}
	}

	static int clampAlpha(float alpha) {
		return ((int) clamp(alpha * 255, 0, 255)) << 24;
	}

	/**
	 * Envoie une passe : 0 = corps texturé (la texture coule doucement vers le bas), 1 = le reste (crâne, dents, yeux,
	 * membranes, traits) et, si outline, le contour : faces arrière de la coque gonflée, en rouge-orangé.
	 */
	static void emit(View w, int pass, float time, boolean outline, Sink sink) {
		Mesh m = w.mesh;
		float[] p = new float[12], uv = new float[8];
		int[] c = new int[4];
		int[] q = m.quads;
		int outlineCol = clampAlpha(w.alpha) | w.paint.outline;
		for (int i = 0; i < 8; i++) {
			uv[i] = 0.5F;
		}
		for (int i = 0; i < m.quadCount; i++) {
			int o = i * 4;
			boolean body = m.mat[q[o]] == M_BODY;
			if ((pass == 0) == body) {
				for (int j = 0; j < 4; j++) {
					int v = q[o + j];
					p[j * 3] = w.px[v];
					p[j * 3 + 1] = w.py[v];
					p[j * 3 + 2] = w.pz[v];
					c[j] = w.col[v];
				}
				sink.quad(p, c, uv);
			}
			if (pass == 1 && outline) {
				int mat = m.mat[q[o]];
				if (mat != M_BODY && mat != M_GOO && mat != M_FACE && mat != M_DRIP) {
					continue;
				}
				// faces arrière seulement (normale moyenne tournée à l'opposé de la caméra)
				float d = 0;
				for (int j = 0; j < 4; j++) {
					int v = q[o + j];
					d -= w.nx[v] * w.hx[v] + w.ny[v] * w.hy[v] + w.nz[v] * w.hz[v];
				}
				if (d >= 0) {
					continue;
				}
				for (int j = 0; j < 4; j++) {
					int v = q[o + j];
					p[j * 3] = w.hx[v];
					p[j * 3 + 1] = w.hy[v];
					p[j * 3 + 2] = w.hz[v];
					c[j] = outlineCol;
					uv[j * 2] = 0.5F;
					uv[j * 2 + 1] = 0.5F;
				}
				sink.quad(p, c, uv);
			}
		}
	}
}
