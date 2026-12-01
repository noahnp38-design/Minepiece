package minepiece.noah.client.soru;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.MinePiece;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Homies du Soru Soru no Mi en 3D lisse, façon anime : maillages calculés à chaque image (aucun cube), ombrage en aplats
 * (cel shading) et contour sombre (coque inversée), visages dessinés en calques posés sur la tête (textures fx/soru/*,
 * tools/soru/MakeSoruFaces.java). Tout bouge en permanence :
 *  Zeus       : nuage de lobes ronds qui gonflent et dégonflent chacun à son rythme, flotte et se balance, casquette rouge
 *               et blanche qui rebondit, clignement, rire « mamamama » (la bouche s'ouvre et se ferme), cri en attaque ;
 *  Prometheus : tête de feu au gros nez et aux joues roses, chevelure de longues flammes en tubes qui ondulent (traînent
 *               derrière lui quand il fonce), surface qui ondoie, clignement, rire, rugissement en attaque.
 */
final class SoruHomies {
	static final Identifier Z_BASE = tex("zeus_face_base"), Z_EYES = tex("zeus_eyes_open"), Z_EYES_SHUT = tex("zeus_eyes_closed"),
			Z_GRIN = tex("zeus_mouth_grin"), Z_OPEN = tex("zeus_mouth_open");
	static final Identifier P_BASE = tex("prom_face_base"), P_EYES = tex("prom_eyes_open"), P_EYES_SHUT = tex("prom_eyes_closed"),
			P_GRIN = tex("prom_mouth_grin"), P_OPEN = tex("prom_mouth_open");
	static final int FULL_BRIGHT = 0xF000F0;

	private SoruHomies() {}

	private static Identifier tex(String n) {
		return MinePiece.id("textures/fx/soru/" + n + ".png");
	}

	static RenderType bodyType() {
		return RenderTypes.entityCutoutCull(SoruMesh.WHITE);
	}

	// ================================================================== repère

	/** Repère d'un homie : centre (relatif à la caméra), axes x (droite vue de face), y (haut), f (avant), échelle. */
	static final class Frame {
		final Vector3f c, x, y, f;
		final float s;
		/** Lumière (venant de la caméra, d'en haut et de côté) et direction vers la caméra. */
		final Vector3f light, toCam;

		Frame(Vector3f c, Vector3f x, Vector3f y, Vector3f f, float s) {
			this.c = c;
			this.x = x;
			this.y = y;
			this.f = f;
			this.s = s;
			toCam = new Vector3f(c).negate();
			if (toCam.lengthSquared() < 1.0E-6F) {
				toCam.set(f);
			}
			toCam.normalize();
			Vector3f side = new Vector3f(0, 1, 0).cross(toCam);
			if (side.lengthSquared() < 1.0E-6F) {
				side.set(1, 0, 0);
			}
			side.normalize();
			light = new Vector3f(toCam).mul(0.55F).add(0, 0.75F, 0).add(side.mul(0.35F)).normalize();
		}

		Vector3f world(Vector3f l) {
			return new Vector3f(c).add(new Vector3f(x).mul(l.x * s)).add(new Vector3f(y).mul(l.y * s)).add(new Vector3f(f).mul(l.z * s));
		}

		Vector3f dir(Vector3f l) {
			return new Vector3f(x).mul(l.x).add(new Vector3f(y).mul(l.y)).add(new Vector3f(f).mul(l.z)).normalize();
		}

		/** Vecteur local converti en blocs du monde (sans le centre). */
		Vector3f vec(Vector3f l) {
			return new Vector3f(x).mul(l.x * s).add(new Vector3f(y).mul(l.y * s)).add(new Vector3f(f).mul(l.z * s));
		}
	}

	/** Repère tourné vers yaw, penché vers son déplacement (vel, blocs par tick), plus un roulis / tangage d'animation. */
	static Frame frame(Vec3 at, float yawDeg, float s, Vec3 vel, float rollDeg, float pitchDeg) {
		float yr = yawDeg * Mth.DEG_TO_RAD;
		Vector3f f = new Vector3f(-Mth.sin(yr), 0, Mth.cos(yr));
		Vector3f y = new Vector3f(0, 1, 0);
		Quaternionf q = new Quaternionf();
		double sp = Math.sqrt(vel.x * vel.x + vel.z * vel.z);
		if (sp > 0.01) {
			float lean = (float) Math.min(0.55, sp * 0.8);
			q.premul(new Quaternionf().fromAxisAngleRad((float) (vel.z / sp), 0, (float) (-vel.x / sp), lean));
		}
		Vector3f x0 = new Vector3f(y).cross(f);
		Quaternionf wob = new Quaternionf().fromAxisAngleRad(f, rollDeg * Mth.DEG_TO_RAD)
				.premul(new Quaternionf().fromAxisAngleRad(x0, pitchDeg * Mth.DEG_TO_RAD));
		q.mul(wob);
		Vector3f fy = q.transform(new Vector3f(y)), ff = q.transform(new Vector3f(f));
		Vector3f fx = new Vector3f(fy).cross(ff).normalize();
		return new Frame(new Vector3f((float) at.x, (float) at.y, (float) at.z), fx, fy, ff, s);
	}

	// ================================================================== surfaces radiales

	/** Rayon de la surface dans la direction locale (unitaire) d. */
	interface Radius {
		float r(float dx, float dy, float dz);
	}

	/** Grille latitude / longitude des points de la surface (repère local). */
	static Vector3f[][] grid(Radius rf, int rows, int cols) {
		Vector3f[][] p = new Vector3f[rows + 1][cols + 1];
		for (int i = 0; i <= rows; i++) {
			float th = (float) i / rows * Mth.PI;
			float sy = Mth.cos(th), sr = Mth.sin(th);
			for (int j = 0; j <= cols; j++) {
				float ph = (float) j / cols * Mth.TWO_PI;
				float dx = sr * Mth.sin(ph), dz = sr * Mth.cos(ph);
				float r = rf.r(dx, sy, dz);
				p[i][j] = new Vector3f(dx * r, sy * r, dz * r);
			}
		}
		return p;
	}

	/** Normales lisses de la grille (différences finies), tournées vers l'extérieur. */
	static Vector3f[][] normals(Vector3f[][] p) {
		int rows = p.length - 1, cols = p[0].length - 1;
		Vector3f[][] n = new Vector3f[rows + 1][cols + 1];
		for (int i = 0; i <= rows; i++) {
			for (int j = 0; j <= cols; j++) {
				Vector3f a = p[Math.max(0, i - 1)][j], b = p[Math.min(rows, i + 1)][j];
				Vector3f c = p[i][(j - 1 + cols) % cols], d = p[i][(j + 1) % cols];
				Vector3f nn = new Vector3f(b).sub(a).cross(new Vector3f(d).sub(c));
				if (nn.lengthSquared() < 1.0E-10F || i == 0 || i == rows) {
					nn.set(p[i][j]);
				}
				nn.normalize();
				if (nn.dot(p[i][j]) < 0) {
					nn.negate();
				}
				n[i][j] = nn;
			}
		}
		return n;
	}

	/** Coloriage d'un sommet (normale du monde, position du monde). */
	interface Shade {
		int color(Vector3f n, Vector3f pos);
	}

	static void vtx(VertexConsumer vc, PoseStack.Pose pose, Vector3f p, int color, float u, float v) {
		vc.addVertex(pose, p.x, p.y, p.z).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT)
				.setNormal(0.0F, 1.0F, 0.0F);
	}

	/**
	 * Quadrilatère orienté : vu de l'extérieur (côté out) dans le sens trigonométrique (face avant d'un rendu qui élimine
	 * les faces arrière) ; reverse = l'inverse (coque de contour : seul son intérieur se voit).
	 */
	static void quad(VertexConsumer vc, PoseStack.Pose pose, Vector3f a, Vector3f b, Vector3f c, Vector3f d, int ca, int cb, int cc, int cd,
			Vector3f out, boolean reverse) {
		Vector3f n = new Vector3f(c).sub(a).cross(new Vector3f(d).sub(b));
		boolean ccw = n.dot(out) >= 0;
		if (ccw != reverse) {
			vtx(vc, pose, a, ca, 0, 0);
			vtx(vc, pose, b, cb, 0, 1);
			vtx(vc, pose, c, cc, 1, 1);
			vtx(vc, pose, d, cd, 1, 0);
		} else {
			vtx(vc, pose, d, cd, 1, 0);
			vtx(vc, pose, c, cc, 1, 1);
			vtx(vc, pose, b, cb, 0, 1);
			vtx(vc, pose, a, ca, 0, 0);
		}
	}

	/** Corps (aplats ombrés) + contour (coque gonflée de outline, couleur line) d'une surface radiale. */
	static void surface(SubmitNodeCollector col, PoseStack ps, Frame fr, Radius rf, int rows, int cols, Shade shade, float outline, int line) {
		Vector3f[][] p = grid(rf, rows, cols);
		Vector3f[][] n = normals(p);
		Vector3f[][] w = new Vector3f[rows + 1][cols + 1], wn = new Vector3f[rows + 1][cols + 1], wo = new Vector3f[rows + 1][cols + 1];
		int[][] cl = new int[rows + 1][cols + 1];
		for (int i = 0; i <= rows; i++) {
			for (int j = 0; j <= cols; j++) {
				w[i][j] = fr.world(p[i][j]);
				wn[i][j] = fr.dir(n[i][j]);
				wo[i][j] = fr.world(new Vector3f(n[i][j]).mul(outline).add(p[i][j]));
				cl[i][j] = shade.color(wn[i][j], w[i][j]);
			}
		}
		int lc = 0xFF000000 | line;
		col.submitCustomGeometry(ps, bodyType(), (pose, vc) -> {
			for (int i = 0; i < rows; i++) {
				for (int j = 0; j < cols; j++) {
					Vector3f out = new Vector3f(w[i][j]).add(w[i + 1][j + 1]).mul(0.5F).sub(fr.c);
					quad(vc, pose, w[i][j], w[i + 1][j], w[i + 1][j + 1], w[i][j + 1], cl[i][j], cl[i + 1][j], cl[i + 1][j + 1], cl[i][j + 1], out, false);
					Vector3f oo = new Vector3f(wo[i][j]).add(wo[i + 1][j + 1]).mul(0.5F).sub(fr.c);
					quad(vc, pose, wo[i][j], wo[i + 1][j], wo[i + 1][j + 1], wo[i][j + 1], lc, lc, lc, lc, oo, true);
				}
			}
		});
	}

	/**
	 * Calque de visage posé sur la surface : grille (u, v) projetée depuis le centre vers l'avant (largeur fw, hauteur fh,
	 * décalage vertical fy), à off au-dessus de la surface.
	 */
	static void decal(SubmitNodeCollector col, PoseStack ps, Frame fr, Radius rf, Identifier tex, float fw, float fh, float fy, float off) {
		int g = 14;
		Vector3f[][] p = new Vector3f[g + 1][g + 1];
		for (int i = 0; i <= g; i++) {
			for (int j = 0; j <= g; j++) {
				float u = (float) j / g, v = (float) i / g;
				Vector3f d = new Vector3f((u * 2 - 1) * fw, (1 - v * 2) * fh + fy, 1).normalize();
				float r = rf.r(d.x, d.y, d.z) + off;
				p[i][j] = fr.world(d.mul(r));
			}
		}
		col.submitCustomGeometry(ps, RenderTypes.entityTranslucent(tex), (pose, vc) -> {
			for (int i = 0; i < g; i++) {
				for (int j = 0; j < g; j++) {
					float u0 = (float) j / g, u1 = (float) (j + 1) / g, v0 = (float) i / g, v1 = (float) (i + 1) / g;
					Vector3f a = p[i][j], b = p[i + 1][j], c = p[i + 1][j + 1], d = p[i][j + 1];
					// vu de face (depuis l'avant) dans le sens trigonométrique
					Vector3f out = new Vector3f(fr.f);
					Vector3f n = new Vector3f(c).sub(a).cross(new Vector3f(d).sub(b));
					if (n.dot(out) >= 0) {
						dv(vc, pose, a, u0, v0);
						dv(vc, pose, b, u0, v1);
						dv(vc, pose, c, u1, v1);
						dv(vc, pose, d, u1, v0);
					} else {
						dv(vc, pose, d, u1, v0);
						dv(vc, pose, c, u1, v1);
						dv(vc, pose, b, u0, v1);
						dv(vc, pose, a, u0, v0);
					}
				}
			}
		});
	}

	static void dv(VertexConsumer vc, PoseStack.Pose pose, Vector3f p, float u, float v) {
		vc.addVertex(pose, p.x, p.y, p.z).setColor(0xFFFFFFFF).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT)
				.setNormal(0.0F, 1.0F, 0.0F);
	}

	static float smooth(float e0, float e1, float x) {
		float t = Mth.clamp((x - e0) / (e1 - e0), 0, 1);
		return t * t * (3 - 2 * t);
	}

	static int mix(int a, int b, float t) {
		return 0xFF000000 | SoruMesh.mix(a, b, t);
	}

	/** Aplats : clair au-dessus de hi, moyen, sombre sous lo (transitions courtes), reflet sur le pourtour (rim). */
	static int cel(float k, float fres, int light, int mid, int dark, int rim, float rimAmt) {
		int c = mix(dark, mid, smooth(-0.12F, -0.02F, k));
		c = mix(c, light, smooth(0.42F, 0.52F, k));
		return mix(c, rim, smooth(0.72F, 0.8F, fres) * rimAmt);
	}

	/** Expressions communes : clignement et rire (« mamamama ») à intervalles réguliers, cri pendant une attaque. */
	static boolean blink(float time, int id, int period) {
		return (time + id * 37) % period < 3.0F;
	}

	static boolean laughing(float time, int id) {
		float ph = (time + id * 11) % 170.0F;
		return ph > 100 && ph < 126;
	}

	// ================================================================== Zeus

	/**
	 * Lobes du nuage (direction, amplitude, finesse, vitesse et phase de respiration) : une couronne de grosses bosses
	 * rondes sur tout le pourtour vu de face (la silhouette en nuage de l'anime), une seconde couronne vers l'arrière,
	 * des bosses dessus / dessous ; l'avant (le visage) reste lisse.
	 */
	static final float[][] Z_LOBES = buildLobes();

	static float[][] buildLobes() {
		java.util.List<float[]> out = new java.util.ArrayList<>();
		java.util.Random r = new java.util.Random(7);
		// couronne du pourtour (plan du visage, un peu en arrière)
		for (int i = 0; i < 14; i++) {
			float a = i / 14.0F * Mth.TWO_PI + 0.11F;
			out.add(new float[] {Mth.cos(a), Mth.sin(a) * 0.9F, -0.12F, 0.30F + 0.06F * r.nextFloat(), 24 + r.nextInt(8), 0.8F + 0.7F * r.nextFloat(),
					r.nextFloat() * 6.28F});
		}
		// couronne arrière
		for (int i = 0; i < 9; i++) {
			float a = i / 9.0F * Mth.TWO_PI + 0.35F;
			out.add(new float[] {Mth.cos(a) * 0.7F, Mth.sin(a) * 0.65F, -0.75F, 0.26F + 0.05F * r.nextFloat(), 22 + r.nextInt(8),
					0.8F + 0.7F * r.nextFloat(), r.nextFloat() * 6.28F});
		}
		// dessus, dessous, et deux bosses de joues de part et d'autre du visage
		float[][] extra = {{0, 1, 0.25F, 0.32F, 18}, {0.35F, 0.9F, 0.45F, 0.22F, 26}, {-0.35F, 0.9F, 0.45F, 0.22F, 26}, {0, -1, -0.1F, 0.26F, 18},
				{0, 0, -1, 0.28F, 16}, {0.9F, -0.25F, 0.55F, 0.2F, 26}, {-0.9F, -0.25F, 0.55F, 0.2F, 26}};
		for (float[] e : extra) {
			out.add(new float[] {e[0], e[1], e[2], e[3], e[4], 0.8F + 0.7F * r.nextFloat(), r.nextFloat() * 6.28F});
		}
		for (float[] l : out) {
			float n = Mth.sqrt(l[0] * l[0] + l[1] * l[1] + l[2] * l[2]);
			l[0] /= n;
			l[1] /= n;
			l[2] /= n;
		}
		return out.toArray(new float[0][]);
	}

	/**
	 * Zeus en at (relatif à la caméra), regardant vers yaw, taille s (demi-largeur ~1,45 s), aura (0 calme .. 1+ charge /
	 * orage), attack (0..1), vel = déplacement par tick, storm (0..1) assombrit.
	 */
	static void zeus(SubmitNodeCollector col, PoseStack ps, Vec3 at, float yawDeg, float s, float time, float attack, Vec3 vel, int id, float wide,
			float storm) {
		boolean laugh = laughing(time, id) && attack < 0.5F;
		float bounce = laugh ? Math.abs(Mth.sin(time * 1.1F)) * 0.08F : 0.0F;
		float shake = attack * 3.5F * Mth.sin(time * 2.3F);
		// monture : il se penche beaucoup moins (le joueur reste à plat sur son dos, son visage reste visible)
		Frame fr = frame(at.add(0, (bounce + 0.06F * Mth.sin(time * 0.1F + id)) * s, 0), yawDeg, s, vel.scale(1.0 - 0.7 * wide),
				4.0F * Mth.sin(time * 0.07F + id) + shake, 3.0F * Mth.sin(time * 0.053F + 1.3F) + (laugh ? 6.0F * Mth.sin(time * 1.1F) : 0));
		float t = time;
		float swell = 1.0F + 0.55F * attack;
		Radius rf = (dx, dy, dz) -> {
			// ellipsoïde en « citron » + lobes qui respirent ; l'avant (le visage) reste lisse
			float base = 1.0F / Mth.sqrt((dx / 1.1F) * (dx / 1.1F) + (dy / 0.9F) * (dy / 0.9F) + (dz / 0.82F) * (dz / 0.82F));
			float add = 0;
			for (float[] l : Z_LOBES) {
				float dot = dx * l[0] + dy * l[1] + dz * l[2];
				if (dot <= 0) {
					continue;
				}
				float breathe = 1.0F + 0.28F * Mth.sin(t * 0.09F * l[5] + l[6]);
				add += l[3] * swell * breathe * (float) Math.pow(dot, l[4]);
			}
			// petites boursouflures qui roulent sur la surface
			add += 0.035F * Mth.sin(dx * 7 + t * 0.06F) * Mth.sin(dy * 6 - t * 0.05F) * Mth.sin(dz * 5 + 1.0F);
			return base + add;
		};
		float dark = Math.min(1, storm);
		int hi = mix(0x4A3A68, 0x342848, dark), mid = mix(0x342750, 0x261D3A, dark), lo = mix(0x221935, 0x161022, dark);
		int rim = mix(0x8A72BC, 0xB070FF, dark);
		surface(col, ps, fr, rf, 40, 64, (n, pos) -> {
			Vector3f v = new Vector3f(pos).negate().normalize();
			return cel(n.dot(fr.light), 1 - Math.max(0, n.dot(v)), hi, mid, lo, rim, 0.55F + 0.4F * dark);
		}, 0.045F, 0x0E0817);
		// visage : masque, yeux (clignement), bouche (sourire / rire / cri)
		boolean shut = blink(time, id, 76) && attack < 0.5F;
		boolean open = attack > 0.5F || (laugh && ((int) (time / 3)) % 2 == 0);
		decal(col, ps, fr, rf, Z_BASE, 0.95F, 0.95F, -0.06F, 0.012F);
		decal(col, ps, fr, rf, shut ? Z_EYES_SHUT : Z_EYES, 0.95F, 0.95F, -0.06F, 0.02F);
		decal(col, ps, fr, rf, open ? Z_OPEN : Z_GRIN, 0.95F, 0.95F, -0.06F, 0.026F);
		cap(col, ps, fr, rf, time, attack);
	}

	/** Casquette rouge et blanche à visière jaune, posée en haut du nuage, qui rebondit. */
	static void cap(SubmitNodeCollector col, PoseStack ps, Frame fr, Radius rf, float time, float attack) {
		Vector3f top = new Vector3f(0, 1, 0.32F).normalize();
		float rt = rf.r(top.x, top.y, top.z);
		float hop = 0.04F * Math.abs(Mth.sin(time * 0.12F)) + attack * 0.08F * Math.abs(Mth.sin(time * 1.7F));
		Vector3f base = new Vector3f(top).mul(rt * 0.9F + hop);
		// repère de la casquette (local du homie) : axe = normale du sommet, penché vers l'avant et qui se dandine
		Vector3f cy = new Vector3f(top);
		new Quaternionf().fromAxisAngleRad(1, 0, 0, 0.25F + 0.06F * Mth.sin(time * 0.11F))
				.premul(new Quaternionf().fromAxisAngleRad(0, 0, 1, 0.12F * Mth.sin(time * 0.09F + 0.7F))).transform(cy);
		cy.normalize();
		Vector3f cz = new Vector3f(0, 0, 1).sub(new Vector3f(cy).mul(cy.z)).normalize();
		Vector3f cx = new Vector3f(cy).cross(cz).normalize();
		float R = 0.42F;
		int rows = 6, cols = 16;
		Vector3f[][] p = new Vector3f[rows + 1][cols + 1], wn = new Vector3f[rows + 1][cols + 1];
		for (int i = 0; i <= rows; i++) {
			float th = (float) i / rows * Mth.HALF_PI;
			for (int j = 0; j <= cols; j++) {
				float ph = (float) j / cols * Mth.TWO_PI;
				Vector3f d = new Vector3f(cx).mul(Mth.sin(th) * Mth.cos(ph)).add(new Vector3f(cy).mul(Mth.cos(th) * 0.85F))
						.add(new Vector3f(cz).mul(Mth.sin(th) * Mth.sin(ph)));
				p[i][j] = fr.world(base).add(fr.vec(new Vector3f(d).mul(R)));
				wn[i][j] = fr.vec(d).normalize();
			}
		}
		Vector3f capC = fr.world(base);
		col.submitCustomGeometry(ps, bodyType(), (pose, vc) -> {
			for (int i = 0; i < rows; i++) {
				for (int j = 0; j < cols; j++) {
					int c0 = (j / 2) % 2 == 0 ? 0xD8344A : 0xF4EEF0;
					int[] cc = new int[4];
					Vector3f[] q = {p[i][j], p[i + 1][j], p[i + 1][j + 1], p[i][j + 1]};
					Vector3f[] qn = {wn[i][j], wn[i + 1][j], wn[i + 1][j + 1], wn[i][j + 1]};
					for (int k = 0; k < 4; k++) {
						float l = qn[k].dot(fr.light);
						cc[k] = mix(mix(c0, 0x000000, 0.28F), c0, smooth(-0.05F, 0.05F, l));
					}
					Vector3f out = new Vector3f(q[0]).add(q[2]).mul(0.5F).sub(capC);
					quad(vc, pose, q[0], q[1], q[2], q[3], cc[0], cc[1], cc[2], cc[3], out, false);
				}
			}
			// bouton
			Vector3f b = fr.world(base).add(fr.vec(new Vector3f(cy).mul(R * 0.86F)));
			float bs = 0.05F * fr.s;
			Vector3f bx = new Vector3f(fr.x).mul(bs), bz = new Vector3f(fr.f).mul(bs), by = new Vector3f(fr.y).mul(bs);
			int red = 0xFFD8344A;
			quad(vc, pose, new Vector3f(b).sub(bx).sub(bz).add(by), new Vector3f(b).add(bx).sub(bz).add(by), new Vector3f(b).add(bx).add(bz).add(by),
					new Vector3f(b).sub(bx).add(bz).add(by), red, red, red, red, new Vector3f(fr.y), false);
		});
		// visière jaune (devant), visible des deux côtés
		int seg = 10;
		Vector3f[] in = new Vector3f[seg + 1], outR = new Vector3f[seg + 1];
		for (int k = 0; k <= seg; k++) {
			float ph = -Mth.HALF_PI + Mth.PI * k / seg;
			Vector3f d = new Vector3f(cx).mul(Mth.sin(ph)).add(new Vector3f(cz).mul(Mth.cos(ph)));
			in[k] = fr.world(base).add(fr.vec(new Vector3f(d).mul(R * 0.92F)));
			outR[k] = fr.world(base).add(fr.vec(new Vector3f(d).mul(R * (1.0F + 0.75F * Mth.cos(ph))).sub(new Vector3f(cy).mul(0.04F))));
		}
		col.submitCustomGeometry(ps, RenderTypes.entityCutout(SoruMesh.WHITE), (pose, vc) -> {
			int y1 = 0xFFF0B868, y2 = 0xFFC88E40;
			for (int k = 0; k < seg; k++) {
				Vector3f up = fr.vec(new Vector3f(cy)).normalize();
				quad(vc, pose, in[k], outR[k], outR[k + 1], in[k + 1], y1, y2, y2, y1, up, false);
				quad(vc, pose, in[k], outR[k], outR[k + 1], in[k + 1], y2, y2, y2, y2, up, true);
			}
		});
	}

	// ================================================================== Prometheus

	/** Mèches de flammes : direction d'ancrage (locale), longueur, épaisseur, phase. */
	static final float[][] P_STRANDS = {
			{0, 0.95F, -0.3F, 1.75F, 0.30F, 0.0F}, {0.45F, 0.85F, -0.2F, 1.5F, 0.27F, 1.3F}, {-0.45F, 0.85F, -0.2F, 1.5F, 0.27F, 2.1F},
			{0.82F, 0.5F, -0.25F, 1.3F, 0.25F, 0.7F}, {-0.82F, 0.5F, -0.25F, 1.3F, 0.25F, 2.8F}, {0.96F, 0.05F, -0.2F, 1.0F, 0.22F, 1.9F},
			{-0.96F, 0.05F, -0.2F, 1.0F, 0.22F, 0.4F}, {0, 0.6F, -0.8F, 1.6F, 0.28F, 3.1F}, {0.5F, 0.3F, -0.8F, 1.3F, 0.24F, 1.1F},
			{-0.5F, 0.3F, -0.8F, 1.3F, 0.24F, 2.4F}, {0.75F, -0.45F, -0.3F, 0.75F, 0.18F, 0.9F}, {-0.75F, -0.45F, -0.3F, 0.75F, 0.18F, 2.6F},
			{0, -0.7F, -0.6F, 0.8F, 0.2F, 1.6F}, {0.25F, 0.95F, 0.25F, 0.9F, 0.2F, 0.5F}, {-0.25F, 0.95F, 0.25F, 0.9F, 0.2F, 2.2F}};

	static {
		for (float[] l : P_STRANDS) {
			float n = Mth.sqrt(l[0] * l[0] + l[1] * l[1] + l[2] * l[2]);
			l[0] /= n;
			l[1] /= n;
			l[2] /= n;
		}
	}

	/** Prometheus en at, regardant vers yaw, taille s (rayon de la tête ~ s), attack (0..1), vel = déplacement par tick. */
	static void prometheus(SubmitNodeCollector col, PoseStack ps, Vec3 at, float yawDeg, float s, float time, float attack, Vec3 vel, int id) {
		boolean laugh = laughing(time + 60, id) && attack < 0.5F;
		float shake = attack * 4.0F * Mth.sin(time * 2.6F);
		Frame fr = frame(at.add(0, (0.05F * Mth.sin(time * 0.12F + id) + (laugh ? Math.abs(Mth.sin(time * 1.1F)) * 0.07F : 0)) * s, 0),
				yawDeg, s, vel, 5.0F * Mth.sin(time * 0.08F + id) + shake, 3.0F * Mth.sin(time * 0.06F) + (laugh ? 5.0F * Mth.sin(time * 1.1F) : 0));
		float t = time;
		Vector3f nose = new Vector3f(0, -0.12F, 1).normalize();
		Radius rf = (dx, dy, dz) -> {
			float base = 1.0F / Mth.sqrt((dx / 0.95F) * (dx / 0.95F) + (dy / 1.0F) * (dy / 1.0F) + (dz / 0.88F) * (dz / 0.88F));
			float nd = dx * nose.x + dy * nose.y + dz * nose.z;
			float add = nd > 0 ? 0.17F * (float) Math.pow(nd, 120) : 0;
			// joues
			for (int sgn = -1; sgn <= 1; sgn += 2) {
				float cd = (dx * sgn * 0.52F + dy * -0.22F + dz * 0.83F);
				if (cd > 0) add += 0.05F * (float) Math.pow(cd, 30);
			}
			// la tête ondoie comme du feu (surtout à l'arrière et en haut)
			float back = Math.max(0, -dz * 0.8F + dy * 0.5F);
			add += back * 0.09F * (0.5F + 0.5F * Mth.sin(dy * 7 + dx * 5 - t * 0.5F));
			return base + add;
		};
		// tête : jaune lumineux, cœur clair, pourtour orangé, contour rouge-brun
		surface(col, ps, fr, rf, 26, 40, (n, pos) -> {
			Vector3f v = new Vector3f(pos).negate().normalize();
			float fres = 1 - Math.max(0, n.dot(v));
			int c = cel(n.dot(fr.light), 0, 0xFFE968, 0xFFC63C, 0xFFA42E, 0, 0);
			c = mix(c, 0xFFF8C8, smooth(0.25F, 0.15F, fres) * 0.6F);
			return mix(c, 0xFF7A1E, smooth(0.62F, 0.78F, fres));
		}, 0.05F, 0xA8300E);
		// chevelure de flammes
		flames(col, ps, fr, rf, time, attack, vel);
		// visage
		boolean shut = blink(time + 30, id, 64) && attack < 0.5F;
		boolean open = attack > 0.5F || (laugh && ((int) (time / 3)) % 2 == 0);
		decal(col, ps, fr, rf, P_BASE, 0.9F, 0.9F, -0.08F, 0.012F);
		decal(col, ps, fr, rf, shut ? P_EYES_SHUT : P_EYES, 0.9F, 0.9F, -0.08F, 0.02F);
		decal(col, ps, fr, rf, open ? P_OPEN : P_GRIN, 0.9F, 0.9F, -0.08F, 0.026F);
	}

	/** Mèches de feu en tubes : partent de la tête, montent vers l'arrière, ondulent, traînent derrière le déplacement. */
	static void flames(SubmitNodeCollector col, PoseStack ps, Frame fr, Radius rf, float time, float attack, Vec3 vel) {
		float grow = 1.0F + 0.4F * attack, speed = 1.0F + 0.9F * attack;
		// déplacement dans le repère local (les flammes traînent derrière)
		Vector3f vw = new Vector3f((float) vel.x, (float) vel.y, (float) vel.z);
		Vector3f vl = new Vector3f(vw.dot(fr.x), vw.dot(fr.y), vw.dot(fr.f)).div(Math.max(0.05F, fr.s));
		int U = 14, SIDES = 7;
		col.submitCustomGeometry(ps, bodyType(), (pose, vc) -> {
			for (float[] st : P_STRANDS) {
				Vector3f a = new Vector3f(st[0], st[1], st[2]);
				float L = st[3] * grow * (1.0F + 0.12F * Mth.sin(time * 0.21F * speed + st[5] * 3));
				float W = st[4] * (1.0F + 0.2F * attack);
				float ra = rf.r(a.x, a.y, a.z);
				Vector3f start = new Vector3f(a).mul(ra * 0.8F);
				Vector3f dir = new Vector3f(a).mul(0.65F).add(0, 0.55F, 0).add(0, 0, -0.45F).normalize();
				Vector3f e1 = new Vector3f(dir).cross(0, 1, 0);
				if (e1.lengthSquared() < 1.0E-4F) e1.set(1, 0, 0);
				e1.normalize();
				Vector3f e2 = new Vector3f(dir).cross(e1).normalize();
				Vector3f[] c = new Vector3f[U + 1];
				for (int k = 0; k <= U; k++) {
					float u = (float) k / U;
					float wv = Mth.sin(st[5] + u * 4.2F - time * 0.45F * speed), wv2 = Mth.cos(st[5] * 1.3F + u * 3.1F - time * 0.38F * speed);
					c[k] = new Vector3f(start).add(new Vector3f(dir).mul(L * u)).add(0, L * 0.35F * u * u, 0)
							.add(new Vector3f(e1).mul(L * 0.2F * (float) Math.pow(u, 1.4) * wv))
							.add(new Vector3f(e2).mul(L * 0.12F * (float) Math.pow(u, 1.4) * wv2))
							.sub(new Vector3f(vl).mul(4.0F * L * u * u));
				}
				Vector3f[][] ring = new Vector3f[U + 1][SIDES], hull = new Vector3f[U + 1][SIDES];
				int[] col0 = new int[U + 1];
				for (int k = 0; k <= U; k++) {
					float u = (float) k / U;
					Vector3f tg = new Vector3f(c[Math.min(U, k + 1)]).sub(c[Math.max(0, k - 1)]).normalize();
					Vector3f n1 = new Vector3f(tg).cross(0, 1, 0);
					if (n1.lengthSquared() < 1.0E-4F) n1.set(1, 0, 0);
					n1.normalize();
					Vector3f n2 = new Vector3f(tg).cross(n1).normalize();
					float w = W * (float) Math.pow(1 - u, 0.85) * (1.0F + 0.22F * Mth.sin(u * 8 - time * 0.6F * speed + st[5])) + 0.004F;
					for (int q = 0; q < SIDES; q++) {
						float ang = q * Mth.TWO_PI / SIDES;
						Vector3f off = new Vector3f(n1).mul(Mth.cos(ang)).add(new Vector3f(n2).mul(Mth.sin(ang)));
						ring[k][q] = fr.world(new Vector3f(c[k]).add(new Vector3f(off).mul(w)));
						hull[k][q] = fr.world(new Vector3f(c[k]).add(new Vector3f(off).mul(w * 1.38F + 0.025F)));
					}
					col0[k] = u < 0.32F ? mix(0xFFE45A, 0xFFB236, smooth(0.2F, 0.32F, u))
							: u < 0.68F ? mix(0xFFB236, 0xFF7A1E, smooth(0.56F, 0.68F, u)) : mix(0xFF7A1E, 0xD8401A, smooth(0.8F, 0.95F, u));
				}
				int dark = 0xFFA02A0C;
				for (int k = 0; k < U; k++) {
					Vector3f mid = fr.world(c[k]);
					for (int q = 0; q < SIDES; q++) {
						int q2 = (q + 1) % SIDES;
						Vector3f out = new Vector3f(ring[k][q]).add(ring[k + 1][q2]).mul(0.5F).sub(mid);
						quad(vc, pose, ring[k][q], ring[k + 1][q], ring[k + 1][q2], ring[k][q2], col0[k], col0[k + 1], col0[k + 1], col0[k], out, false);
						Vector3f oo = new Vector3f(hull[k][q]).add(hull[k + 1][q2]).mul(0.5F).sub(mid);
						quad(vc, pose, hull[k][q], hull[k + 1][q], hull[k + 1][q2], hull[k][q2], dark, dark, dark, dark, oo, true);
					}
				}
			}
		});
	}
}
