package minepiece.noah.client.magu;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import minepiece.noah.MinePiece;
import minepiece.noah.client.gura.GuraMesh;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Moteur de transformation corps -> magma (réutilisable par toutes les techniques). Un bras du joueur est remplacé par un
 * squelette articulé (épaule -> coude -> main) qui suit exactement l'articulation du modèle :
 *  - la chair : deux segments texturés avec la PEAU du joueur (classique ou fine), manche comprise, pliés au coude ;
 *  - les fissures : masque lumineux (textures/fx/magu/skin_cracks_a) posé sur la peau, qui s'allume d'abord sur la main
 *    puis remonte l'avant-bras et le bras ;
 *  - le magma : le modèle magma_right_arm / magma_left_arm (Blockbench) dont chaque partie apparaît à son tour (main,
 *    poignet, avant-bras, coude, bras, épaule), gonfle avec le volume de l'attaque et se replie au coude ;
 *  - les modèles attachés à la main (poing géant, tête de chien, main du Meigo), orientés le long de l'avant-bras.
 * Le retour à la normale se fait dans l'ordre inverse (l'épaule redevient chair en premier, la main en dernier).
 * Repère d'une partie du modèle : pixels / 16, Y vers le bas, avant vers -Z.
 */
final class MagmaLimb {
	static final Identifier CRACKS = MinePiece.id("textures/fx/magu/skin_cracks_a.png");
	static final Identifier CRACKS_B = MinePiece.id("textures/fx/magu/skin_cracks_b.png");
	/** Seuils d'apparition des parties du bras de magma (niveau de transformation). */
	private static final String[] BONES = {"hand", "wrist", "drips", "forearm_low", "forearm_high", "elbow", "upper_low", "upper_high", "shoulder"};
	private static final float[] AT = {0.12F, 0.2F, 0.25F, 0.3F, 0.42F, 0.52F, 0.64F, 0.76F, 0.86F};
	/** Coude : à mi-longueur du bras (repère de la partie). */
	static final float ELBOW_Y = 4.0F;
	static final float HAND_Y = 11.0F;
	/** Repère Blockbench (X droite, Y haut, -Z avant) -> repère de la main (Y le long de l'avant-bras, -Z dos de la main). */
	static final Quaternionf BB_TO_HAND = new Quaternionf().setFromNormalized(new Matrix3f(-1, 0, 0, 0, 0, -1, 0, -1, 0));

	private MagmaLimb() {}

	/** Dimensions d'un bras (repère de la partie) et coin de sa texture de peau / manche. */
	record ArmBox(float x0, float y0, float z0, float w, float h, float d, int u, int v, int u2, int v2) {
		float cx() {
			return x0 + w * 0.5F;
		}
	}

	static ArmBox box(boolean right, boolean slim) {
		float w = slim ? 3 : 4;
		return right ? new ArmBox(slim ? -2 : -3, -2, -2, w, 12, 4, 40, 16, 40, 32) : new ArmBox(-1, -2, -2, w, 12, 4, 32, 48, 48, 48);
	}

	/** Ce qui est accroché à la main pendant une technique. */
	interface HandAttachment {
		/** ps : repère de la main (Y le long de l'avant-bras vers les doigts, -Z : dos de la main), en blocs. */
		void draw(PoseStack ps, SubmitNodeCollector col);
	}

	/**
	 * Bras articulé complet (3e personne, joueur et autres joueurs). La partie vanilla est cachée par MaguRender ; on
	 * dessine ici à sa place.
	 */
	static void arm(PoseStack ps, SubmitNodeCollector col, ModelPart part, boolean right, boolean slim, Identifier skin, boolean sleeve,
			int light, float level, boolean lowerOnly, float swell, float heat, float elbowDeg, float time, HandAttachment hand,
			HandAttachment elbowAttach) {
		ArmBox b = box(right, slim);
		ps.pushPose();
		part.translateAndRotate(ps);
		float sy = 1.0F + (swell - 1.0F) * 0.45F;
		boolean magmaArm = !lowerOnly && level > 0.08F;
		float coveredUpper = lowerOnly ? 0 : level;
		// --- segment haut (épaule -> coude) : chair, sauf s'il est entièrement recouvert de magma
		if (coveredUpper < 0.95F) {
			col.submitCustomGeometry(ps, RenderTypes.entityTranslucent(skin), (pose, vc) -> {
				slice(vc, pose, b, b.y0(), ELBOW_Y, 0, b.u(), b.v(), light, 0xFFFFFFFF, true, false);
				if (sleeve) {
					slice(vc, pose, b, b.y0(), ELBOW_Y, 0.25F, b.u2(), b.v2(), light, 0xFFFFFFFF, true, false);
				}
			});
			cracks(ps, col, b, b.y0(), ELBOW_Y, right, level, heat, time);
		}
		// --- coude
		ps.pushPose();
		ps.translate(0, ELBOW_Y / 16.0F, 0);
		ps.rotate(Axis.XP.rotationDegrees(-elbowDeg));
		ps.translate(0, -ELBOW_Y / 16.0F, 0);
		boolean lowerSkin = lowerOnly ? level < 0.5F : level < 0.62F;
		if (lowerSkin) {
			col.submitCustomGeometry(ps, RenderTypes.entityTranslucent(skin), (pose, vc) -> {
				slice(vc, pose, b, ELBOW_Y, b.y0() + b.h(), 0, b.u(), b.v(), light, 0xFFFFFFFF, false, true);
				if (sleeve) {
					slice(vc, pose, b, ELBOW_Y, b.y0() + b.h(), 0.25F, b.u2(), b.v2(), light, 0xFFFFFFFF, false, true);
				}
			});
			cracks(ps, col, b, ELBOW_Y, b.y0() + b.h(), right, level, heat, time);
		}
		if (elbowAttach != null) {
			ps.pushPose();
			ps.translate(b.cx() / 16.0F, ELBOW_Y / 16.0F, 0);
			elbowAttach.draw(ps, col);
			ps.popPose();
		}
		if (hand != null) {
			ps.pushPose();
			ps.translate(b.cx() / 16.0F, (ELBOW_Y + (HAND_Y - ELBOW_Y) * (magmaArm ? sy : 1.0F)) / 16.0F, 0);
			ps.rotate(BB_TO_HAND);
			hand.draw(ps, col);
			ps.popPose();
		}
		ps.popPose();
		// --- bras de magma (même coude, mêmes os)
		if (magmaArm) {
			ps.pushPose();
			ps.translate((slim ? (right ? 0.5F : -0.5F) : 0.0F) / 16.0F, 0, 0);
			ps.scale(swell, sy, swell);
			ps.scale(-1, -1, 1);   // repère Blockbench
			MaguModel m = MaguModel.get(right ? MaguModel.RIGHT_ARM : MaguModel.LEFT_ARM);
			MaguModel.Pose pose = m.pose().anim("flow", time, 1.0F).rot("lower", elbowDeg, 0, 0).hide("drips");
			flesh(pose, level, time);
			m.draw(ps, col, pose, light, 0xFFFFFFFF, heat * (0.55F + 0.45F * level), time);
			drips(ps, col, m, pose, right, level, swell, heat, time, null, 1.0F);
			ps.popPose();
		}
		ps.popPose();
	}

	/**
	 * Bras vu à la 1re personne : le vrai bras est déjà dessiné (peau, manche) par le jeu ; on ajoute les fissures, le
	 * magma (sans pli du coude : le bras de la vue est droit) et les modèles attachés, réduits pour ne pas masquer la vue.
	 */
	static void firstPerson(PoseStack ps, SubmitNodeCollector col, ModelPart part, boolean right, boolean slim, int light, float level,
			boolean lowerOnly, float swell, float heat, float time, HandAttachment hand, HandAttachment elbowAttach) {
		ArmBox b = box(right, slim);
		ps.pushPose();
		part.translateAndRotate(ps);
		cracks(ps, col, b, b.y0(), b.y0() + b.h(), right, level, heat, time);
		if (!lowerOnly && level > 0.08F) {
			ps.pushPose();
			ps.translate((slim ? (right ? 0.5F : -0.5F) : 0.0F) / 16.0F, 0, 0);
			float s = 1.0F + (swell - 1.0F) * 0.5F;
			ps.scale(s, 1.0F, s);
			ps.scale(-1, -1, 1);
			MaguModel m = MaguModel.get(right ? MaguModel.RIGHT_ARM : MaguModel.LEFT_ARM);
			MaguModel.Pose pose = m.pose().anim("flow", time, 1.0F).hide("drips");
			flesh(pose, level, time);
			m.draw(ps, col, pose, light, 0xFFFFFFFF, heat * (0.55F + 0.45F * level), time);
			// la vue n'est pas dans le repère du monde : la gravité y est tournée comme la caméra
			Quaternionf toView = Minecraft.getInstance().gameRenderer.mainCamera().rotation().conjugate(new Quaternionf());
			drips(ps, col, m, pose, right, level, s, heat, time, toView, 0.7F);
			ps.popPose();
		}
		if (elbowAttach != null) {
			ps.pushPose();
			ps.translate(b.cx() / 16.0F, ELBOW_Y / 16.0F, 0);
			elbowAttach.draw(ps, col);
			ps.popPose();
		}
		if (hand != null) {
			ps.pushPose();
			ps.translate(b.cx() / 16.0F, HAND_Y / 16.0F, 0);
			ps.rotate(BB_TO_HAND);
			hand.draw(ps, col);
			ps.popPose();
		}
		ps.popPose();
	}

	/**
	 * Le bras de magma n'est pas figé : chaque partie apparaît à son tour (niveau de transformation), et des renflements
	 * de lave descendent en vague de l'épaule vers la main (la lave pousse dans le bras comme dans un tuyau).
	 */
	private static void flesh(MaguModel.Pose pose, float level, float time) {
		float wave = 0.085F * MaguAnim.sm((level - 0.15F) / 0.3F);
		for (int i = 0; i < BONES.length; i++) {
			float s = MaguAnim.sm((level - AT[i]) / 0.14F);
			// crête qui avance vers la main (i décroissant), deux vitesses mêlées pour que ce ne soit pas mécanique
			float b = 1.0F + wave * (0.7F * Mth.sin(time * 7.0F + i * 1.25F) + 0.3F * Mth.sin(time * 11.3F + i * 2.1F + 1.0F));
			pose.scale(BONES[i], Math.max(0.001F, s * b));
		}
	}

	/** Une goutte du bras : os, hauteur (pixels du modèle), seuil d'apparition, décalage latéral, taille, période. */
	private record Drip(String bone, float y, float at, float side, float w, float len, float period, float seed, boolean tip) {}

	private static final Drip[] DRIPS = {
			new Drip("upper_low", -3.2F, 0.66F, 0.6F, 0.07F, 0.2F, 1.9F, 0.13F, false),
			new Drip("forearm_high", -6.3F, 0.45F, -0.9F, 0.075F, 0.26F, 1.45F, 0.61F, false),
			new Drip("forearm_low", -8.1F, 0.33F, 0.8F, 0.08F, 0.3F, 1.2F, 0.37F, false),
			new Drip("hand", -10.4F, 0.16F, -1.0F, 0.085F, 0.34F, 1.05F, 0.82F, false),
			new Drip("hand", -12.2F, 0.13F, 0.4F, 0.1F, 0.42F, 0.9F, 0.0F, true)};
	private static final Vector3f DOWN = new Vector3f(0, -1, 0);

	/**
	 * Gouttes de lave qui pendent sous le bras de magma, toujours vers le bas du monde quelle que soit la pose : sous le
	 * dessous du bras quand il est tendu, au bout de la main quand il pend. Chacune s'étire, se détache et tombe, puis une
	 * nouvelle se forme. ps : repère Blockbench du bras (avant la réduction 1/16 du modèle). toView : rotation monde -> repère
	 * de dessin (null : le repère du calque est déjà celui du monde).
	 */
	private static void drips(PoseStack ps, SubmitNodeCollector col, MaguModel m, MaguModel.Pose pose, boolean right, float level,
			float swell, float heat, float time, Quaternionf toView, float size) {
		if (level < 0.1F) {
			return;
		}
		Matrix4f root = new Matrix4f(ps.last().pose()).scale(1.0F / 16.0F);
		Matrix4f[] mats = m.matrices(pose, new Matrix4f());
		Vector3f down = toView == null ? new Vector3f(DOWN) : toView.transform(new Vector3f(DOWN));
		Quaternionf back = toView == null ? new Quaternionf() : toView.conjugate(new Quaternionf());
		float c = right ? 1.0F : -1.0F;
		float sw = (float) Math.sqrt(Math.max(1.0F, swell));
		float[] out = new float[DRIPS.length * 8];
		int n = 0;
		Matrix3f inv = new Matrix3f();
		for (Drip d : DRIPS) {
			int b = m.bone(d.bone());
			if (b < 0) continue;
			float k = MaguAnim.sm((level - d.at() - 0.05F) / 0.15F);
			Matrix4f mm = new Matrix4f(root).mul(mats[b]);
			// gravité dans le repère du modèle (Y : vers l'épaule, la main est en bas)
			Vector3f g = mm.get3x3(inv).invert().transform(new Vector3f(down)).normalize();
			float px = g.x, pz = g.z, perp = (float) Math.sqrt(px * px + pz * pz);
			Vector3f p;
			if (d.tip()) {
				// bout de la main : au plus bas, qu'elle pende ou qu'elle soit tendue ; rien si la main est levée
				k *= MaguAnim.sm((0.55F - g.y) / 0.6F);
				float hk = Math.min(1.0F, perp);
				float nx = perp > 1.0E-3F ? px / perp : 0, nz = perp > 1.0E-3F ? pz / perp : 0;
				p = new Vector3f(c + nx * 2.4F * hk, d.y() + 1.0F * hk, nz * 2.4F * hk);
			} else {
				// dessous du bras : seulement s'il est assez penché pour avoir un dessous
				k *= MaguAnim.sm((perp - 0.3F) / 0.35F);
				if (k <= 0.02F) continue;
				float nx = px / perp, nz = pz / perp;
				p = new Vector3f(c + nx * 2.5F - nz * d.side(), d.y(), nz * 2.5F + nx * d.side());
			}
			if (k <= 0.02F) continue;
			Vector3f a = back.transform(mm.transformPosition(p));
			float ph = time / d.period() + d.seed();
			out[n++] = a.x;
			out[n++] = a.y;
			out[n++] = a.z;
			out[n++] = d.w() * sw * size;
			out[n++] = d.len() * sw * size;
			out[n++] = ph - (float) Math.floor(ph);
			out[n++] = k;
			out[n++] = d.seed();
		}
		if (n == 0) {
			return;
		}
		int count = n;
		float v0 = LavaMesh.scroll(time, 0.55F);
		int hot = MaguModel.grey(Math.min(1.0F, 0.45F + 0.4F * heat));
		ps.pushPose();
		ps.setIdentity();
		if (toView != null) {
			ps.rotate(toView);
		}
		col.submitCustomGeometry(ps, RenderTypes.entityTranslucent(LavaMesh.FLOW), (pp, vc) -> {
			for (int i = 0; i < count; i += 8) {
				LavaMesh.drip(vc, pp, out[i], out[i + 1], out[i + 2], out[i + 3], out[i + 4], out[i + 5], out[i + 6], out[i + 7], v0, 0xFFFFFFFF);
			}
		});
		col.submitCustomGeometry(ps, RenderTypes.eyes(LavaMesh.HOT), (pp, vc) -> {
			for (int i = 0; i < count; i += 8) {
				LavaMesh.drip(vc, pp, out[i], out[i + 1], out[i + 2], out[i + 3], out[i + 4], out[i + 5], out[i + 6], out[i + 7], v0 * 0.7F, hot);
			}
		});
		ps.popPose();
	}

	/**
	 * Fissures lumineuses sur la peau : s'allument d'abord en bas (main), puis remontent avec le niveau de transformation.
	 * Deux masques en alternance lente donnent l'impression que la chaleur circule sous la peau.
	 */
	private static void cracks(PoseStack ps, SubmitNodeCollector col, ArmBox b, float ya, float yb, boolean right, float level, float heat,
			float time) {
		if (level <= 0.01F) {
			return;
		}
		float pulse = 0.5F + 0.5F * (float) Math.sin(time * 5.0F);
		int rows = Math.max(1, Math.round((yb - ya) / 2.0F));
		for (int tex = 0; tex < 2; tex++) {
			Identifier id = tex == 0 ? CRACKS : CRACKS_B;
			float mix = tex == 0 ? 0.65F + 0.35F * pulse : 0.35F + 0.65F * (1 - pulse);
			col.submitCustomGeometry(ps, RenderTypes.eyes(id), (pose, vc) -> {
				for (int r = 0; r < rows; r++) {
					float y0 = ya + (yb - ya) * r / rows, y1 = ya + (yb - ya) * (r + 1) / rows;
					float yc = (y0 + y1) * 0.5F;
					// distance à la main (0 en bas du bras, 1 à l'épaule)
					float up = (b.y0() + b.h() - yc) / b.h();
					float k = MaguAnim.sm((level * 1.35F - up * 0.95F) * 3.5F) * Math.min(1.6F, heat) * mix;
					if (k <= 0.02F) {
						continue;
					}
					slice(vc, pose, b, y0, y1, 0.04F, b.u(), b.v(), 0xF000F0, MaguModel.grey(Math.min(1.0F, k)), r == 0 && y0 <= b.y0() + 0.01F,
							r == rows - 1 && y1 >= b.y0() + b.h() - 0.01F);
				}
			});
		}
	}

	/**
	 * Tranche [ya, yb] d'un bras (repère de la partie, pixels), mêmes coordonnées de texture que le jeu (64 x 64). g :
	 * épaisseur ajoutée (seconde couche de la peau). top / bottom : dessiner les faces du haut / du bas.
	 */
	static void slice(VertexConsumer vc, PoseStack.Pose pose, ArmBox p, float ya, float yb, float g, int u0, int v0, int light, int color,
			boolean top, boolean bottom) {
		float w = p.w(), d = p.d();
		float x0 = p.x0() - g, x1 = p.x0() + w + g, z0 = p.z0() - g, z1 = p.z0() + d + g;
		float y0 = ya - (top ? g : 0), y1 = yb + (bottom ? g : 0);
		float va = v0 + d + (ya - p.y0()), vb = v0 + d + (yb - p.y0());
		quad(vc, pose, light, color, -1, 0, 0, x0, y0, z0, u0 + d, va, x0, y0, z1, u0, va, x0, y1, z1, u0, vb, x0, y1, z0, u0 + d, vb);
		quad(vc, pose, light, color, 1, 0, 0, x1, y0, z1, u0 + 2 * d + w, va, x1, y0, z0, u0 + d + w, va, x1, y1, z0, u0 + d + w, vb, x1, y1, z1,
				u0 + 2 * d + w, vb);
		quad(vc, pose, light, color, 0, 0, -1, x1, y0, z0, u0 + d + w, va, x0, y0, z0, u0 + d, va, x0, y1, z0, u0 + d, vb, x1, y1, z0, u0 + d + w, vb);
		quad(vc, pose, light, color, 0, 0, 1, x0, y0, z1, u0 + 2 * d + 2 * w, va, x1, y0, z1, u0 + 2 * d + w, va, x1, y1, z1, u0 + 2 * d + w, vb, x0,
				y1, z1, u0 + 2 * d + 2 * w, vb);
		if (top) {
			quad(vc, pose, light, color, 0, -1, 0, x1, y0, z1, u0 + d + w, v0, x0, y0, z1, u0 + d, v0, x0, y0, z0, u0 + d, v0 + d, x1, y0, z0,
					u0 + d + w, v0 + d);
		}
		if (bottom) {
			quad(vc, pose, light, color, 0, 1, 0, x1, y1, z0, u0 + d + 2 * w, v0 + d, x0, y1, z0, u0 + d + w, v0 + d, x0, y1, z1, u0 + d + w, v0, x1,
					y1, z1, u0 + d + 2 * w, v0);
		}
	}

	private static void quad(VertexConsumer vc, PoseStack.Pose pose, int light, int color, float nx, float ny, float nz, float ax, float ay,
			float az, float au, float av, float bx, float by, float bz, float bu, float bv, float cx, float cy, float cz, float cu, float cv,
			float dx, float dy, float dz, float du, float dv) {
		GuraMesh.v(vc, pose, ax / 16F, ay / 16F, az / 16F, color, au / 64F, av / 64F, nx, ny, nz, light);
		GuraMesh.v(vc, pose, bx / 16F, by / 16F, bz / 16F, color, bu / 64F, bv / 64F, nx, ny, nz, light);
		GuraMesh.v(vc, pose, cx / 16F, cy / 16F, cz / 16F, color, cu / 64F, cv / 64F, nx, ny, nz, light);
		GuraMesh.v(vc, pose, dx / 16F, dy / 16F, dz / 16F, color, du / 64F, dv / 64F, nx, ny, nz, light);
	}
}
