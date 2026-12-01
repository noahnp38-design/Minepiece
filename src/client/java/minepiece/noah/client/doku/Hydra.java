package minepiece.noah.client.doku;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.ability.doku.DokuAbilities;
import minepiece.noah.client.doku.DokuMesh.Frame;
import minepiece.noah.client.doku.DokuMesh.Pal;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Vector3f;

/**
 * C Hydra : têtes de dragon en poison, modèles 3D calculés à chaque image. Crâne allongé, museau, arcades sourcilières,
 * deux cornes recourbées, mâchoire inférieure articulée (elle s'ouvre, siffle, claque), gueule sombre, crocs en haut et en
 * bas, deux grands crochets, yeux qui luisent ; long cou de poison qui ondule et part du dos du joueur.
 * Au repos : une tête à gauche, une au-dessus, une à droite ; elles se balancent et regardent là où vise le joueur.
 */
final class Hydra {
	/** Position de repos de chaque tête (droite, haut, avant) par rapport aux pieds du joueur. */
	static final float[][] REST = {{-1.25F, 2.4F, -0.45F}, {0.0F, 3.0F, -0.8F}, {1.25F, 2.4F, -0.45F}};
	/** Point du dos d'où part chaque cou. */
	static final float[][] ANCHOR = {{-0.18F, 1.32F, -0.18F}, {0.0F, 1.45F, -0.2F}, {0.18F, 1.32F, -0.18F}};

	private Hydra() {}

	/** Une tête à dessiner : point d'attache du cou (pos), direction, taille, mâchoire 0..1, fonte 0..1. */
	static final class Head {
		Player owner;
		int index;
		Vec3 pos, fwd, anchor;
		float scale, jaw, alpha = 1.0F, melt;
		Pal pal;
		boolean strike;
	}

	/** Point local (droite, haut, avant) du joueur, d'après l'orientation de son corps. */
	static Vec3 local(Player p, float partial, double lx, double ly, double lz) {
		float yaw = Mth.rotLerp(partial, p.yBodyRotO, p.yBodyRot) * Mth.DEG_TO_RAD;
		Vec3 fwd = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
		Vec3 right = new Vec3(-Mth.cos(yaw), 0, -Mth.sin(yaw));
		return p.getPosition(partial).add(right.scale(lx)).add(0, ly, 0).add(fwd.scale(lz));
	}

	static Vec3 anchor(Player p, int i, float partial) {
		float[] a = ANCHOR[Mth.clamp(i, 0, 2)];
		return local(p, partial, a[0], a[1], a[2]);
	}

	/** Tête au repos n° i (sortie du dos, balancement, regard vers le viseur). */
	static Head rest(Player p, DokuFx.State s, int i, long now, float partial, float time) {
		float age = now - s.headBorn[i] + partial;
		float e = Mth.clamp(age / DokuAbilities.HYDRA_EMERGE, 0, 1);
		Vec3 a = anchor(p, i, partial);
		float[] r = REST[i];
		Vec3 rest = local(p, partial, r[0] + Mth.sin(time * 0.07F + i * 2.0F) * 0.1F, r[1] + Mth.sin(time * 0.12F + i * 2.1F) * 0.1F,
				r[2] + Mth.sin(time * 0.09F + i) * 0.06F);
		Head h = new Head();
		h.owner = p;
		h.index = i;
		h.anchor = a;
		h.pos = a.lerp(rest, DokuFx.easeOutBack(e));
		float yaw = p.getViewYRot(partial) + (i - 1) * 24.0F + Mth.sin(time * 0.05F + i * 1.3F) * 6.0F;
		float pitch = Mth.clamp(p.getViewXRot(partial) + 10.0F, -60.0F, 60.0F);
		Vec3 look = Vec3.directionFromRotation(pitch, yaw);
		h.fwd = new Vec3(0, 1, 0).lerp(look, DokuFx.smooth(e * 1.4F)).normalize();
		h.scale = 0.82F * (s.headsDemon ? 1.2F : 1.0F) * (0.25F + 0.75F * e);
		// sifflement : la gueule s'entrouvre en rythme, avec de brusques claquements
		float hiss = 0.2F + 0.16F * Mth.sin(time * 0.21F + i * 1.7F);
		float snap = Math.max(0, Mth.sin(time * 0.045F + i * 2.4F) - 0.85F) / 0.15F;
		h.jaw = Mth.clamp(hiss + snap * 0.8F, 0, 1) * (0.4F + 0.6F * e);
		h.pal = DokuMesh.pal(s.headsDemon);
		return h;
	}

	/** Points du cou, du dos du joueur jusqu'à l'arrière du crâne. */
	static List<Vec3> neck(Head h, int n) {
		Vec3 a = h.anchor, d = h.pos;
		double dist = a.distanceTo(d);
		Vec3 flat = new Vec3(h.fwd.x, 0, h.fwd.z);
		flat = flat.lengthSqr() < 1.0E-4 ? Vec3.ZERO : flat.normalize();
		Vec3 b = a.add(0, 0.5 + dist * 0.28, 0).subtract(flat.scale(0.35 + dist * 0.05));
		Vec3 c = d.subtract(h.fwd.scale(Math.min(1.8, 0.45 + dist * 0.3))).add(0, h.strike ? 0.6 : -0.05, 0);
		if (h.melt > 0) {
			b = b.add(0, -h.melt * 1.6, 0);
			c = c.add(0, -h.melt * 1.2, 0);
		}
		List<Vec3> out = new ArrayList<>(n);
		for (int i = 0; i < n; i++) {
			out.add(DokuFx.bez(a, b, c, d, i / (float) (n - 1)));
		}
		return out;
	}

	/** Cou + tête. */
	static void drawRest(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, Head h, float time) {
		Minecraft mc = Minecraft.getInstance();
		float k = DokuMesh.light(mc.level, h.pos);
		List<Vec3> neck = neck(h, 20);
		List<Vector3f> pts = new ArrayList<>();
		float[] radii = new float[neck.size()];
		float[] fade = null;
		boolean fp = h.owner == mc.player && mc.options.getCameraType().isFirstPerson();
		if (fp) {
			fade = new float[neck.size()];
		}
		for (int i = 0; i < neck.size(); i++) {
			float t = i / (float) (neck.size() - 1);
			pts.add(DokuFx.rel(neck.get(i), cam));
			// cou épais qui s'affine vers le dos, gonflé au milieu, des bourrelets de poison qui glissent
			radii[i] = h.scale * (0.17F + 0.15F * t + 0.06F * Mth.sin((float) Math.PI * t)) * (1 + 0.08F * Mth.sin(t * 14 - time * 0.4F));
			if (fp) {
				fade[i] = Mth.clamp((pts.get(i).length() - 0.8F) / 0.8F, 0, 1);
			}
		}
		DokuMesh.tube(vc, pose, pts, radii, 12, h.pal, k, h.alpha, fade, time * 1.4F, 0.1F, h.index * 3.1F);
		Frame f = new Frame(DokuFx.rel(h.pos, cam), new Vector3f((float) h.fwd.x, (float) h.fwd.y, (float) h.fwd.z), new Vector3f(0, 1, 0),
				h.scale);
		head(vc, pose, f, h.jaw, time, h.index * 3.1F, h.pal, k, h.alpha);
	}

	static Pal maw(Pal p) {
		return new Pal(p.maw(), DokuMesh.mix(p.maw(), p.glow(), 0.22F), p.light(), p.glow(), p.glow(), 0, 0, 0, 0);
	}

	static Pal horn(Pal p) {
		return new Pal(DokuMesh.scale(p.dark(), 0.5F), DokuMesh.mix(p.dark(), p.mid(), 0.35F), p.light(), p.rim(), p.glow(), 0, 0, 0, 0);
	}

	/** Tête de dragon dans le repère f (avant = z, haut = y) ; jaw 0..1 : ouverture de la gueule. */
	static void head(VertexConsumer vc, PoseStack.Pose pose, Frame f, float jaw, float time, float seed, Pal pal, float k, float alpha) {
		float t = time * 1.3F;
		Pal horn = horn(pal);
		int tooth = DokuMesh.mix(pal.light(), 0xFFF6E8, 0.5F);
		// crâne, museau, arcades
		DokuMesh.blob(vc, pose, f, new Vector3f(0, 0.1F, 0.48F), 0.42F, 0.3F, 0.6F, 0.05F, t, seed, null, null, pal, k, alpha, 18, 12, 0);
		DokuMesh.blob(vc, pose, f, new Vector3f(0, 0.03F, 1.0F), 0.27F, 0.17F, 0.36F, 0.04F, t, seed + 1, null, null, pal, k, alpha, 14, 9, 0);
		for (int sd = -1; sd <= 1; sd += 2) {
			DokuMesh.blob(vc, pose, f, new Vector3f(0.22F * sd, 0.3F, 0.62F), 0.15F, 0.085F, 0.26F, 0.03F, t, seed + 2 + sd, null, null, pal, k,
					alpha, 10, 7, 0);
			// cornes recourbées vers l'arrière
			List<Vector3f> hp = new ArrayList<>();
			float[] hr = {0.12F, 0.1F, 0.075F, 0.05F, 0.028F, 0.005F};
			float[][] hl = {{0.2F, 0.3F, 0.3F}, {0.3F, 0.46F, 0.12F}, {0.38F, 0.6F, -0.1F}, {0.44F, 0.7F, -0.36F}, {0.46F, 0.74F, -0.6F},
					{0.44F, 0.72F, -0.8F}};
			for (float[] q : hl) {
				hp.add(f.at(q[0] * sd, q[1], q[2]));
			}
			for (int i = 0; i < hr.length; i++) {
				hr[i] *= f.s;
			}
			DokuMesh.tube(vc, pose, hp, hr, 8, horn, k, alpha, null, 0, 0, 0);
			// petits piquants sur la crête
		}
		for (int i = 0; i < 3; i++) {
			float z = 0.25F - i * 0.28F;
			DokuMesh.cone(vc, pose, f.at(0, 0.36F - i * 0.04F, z), f.at(0, 0.58F - i * 0.06F, z - 0.18F), 0.06F * f.s,
					DokuMesh.mix(horn.mid(), horn.light(), 0.15F), alpha);
		}
		// mâchoire inférieure articulée + gueule sombre
		Matrix3f rot = DokuMesh.rotX(0.06F + jaw * 0.78F);
		Matrix3f half = DokuMesh.rotX(0.03F + jaw * 0.36F);
		Vector3f pivot = new Vector3f(0, -0.03F, 0.1F);
		DokuMesh.blob(vc, pose, f, new Vector3f(0, -0.03F, 0.52F), 0.3F, 0.07F, 0.48F, 0.0F, t, seed, half, pivot, maw(pal), k, alpha, 12, 6, 0);
		DokuMesh.blob(vc, pose, f, new Vector3f(0, -0.14F, 0.6F), 0.33F, 0.1F, 0.56F, 0.04F, t, seed + 4, rot, pivot, pal, k, alpha, 14, 8, 0.4F);
		// crocs du haut, du bas, et deux grands crochets
		for (int sd = -1; sd <= 1; sd += 2) {
			for (int i = 0; i < 3; i++) {
				float z = 0.55F + i * 0.2F, x = sd * (0.25F - i * 0.04F);
				DokuMesh.cone(vc, pose, f.at(x, -0.04F, z), f.at(x * 0.95F, -0.17F, z + 0.02F), 0.035F * f.s, tooth, alpha);
				Vector3f b = DokuMesh.local(new Vector3f(x * 0.92F, -0.08F, z + 0.05F), rot, pivot);
				Vector3f tp = DokuMesh.local(new Vector3f(x * 0.9F, 0.04F, z + 0.06F), rot, pivot);
				DokuMesh.cone(vc, pose, f.at(b), f.at(tp), 0.03F * f.s, tooth, alpha);
			}
			DokuMesh.cone(vc, pose, f.at(sd * 0.13F, -0.03F, 1.12F), f.at(sd * 0.12F, -0.3F, 1.16F), 0.05F * f.s, tooth, alpha);
		}
		// yeux
		for (int sd = -1; sd <= 1; sd += 2) {
			DokuMesh.glowBlob(vc, pose, f, new Vector3f(0.27F * sd, 0.2F, 0.75F), 0.075F, 0.05F, 0.09F, pal.eye(), alpha, null, null);
		}
	}

	/** Lueur des yeux (passe glow). */
	static void eyes(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, Head h) {
		Frame f = new Frame(DokuFx.rel(h.pos, cam), new Vector3f((float) h.fwd.x, (float) h.fwd.y, (float) h.fwd.z), new Vector3f(0, 1, 0),
				h.scale);
		for (int sd = -1; sd <= 1; sd += 2) {
			Vector3f p = f.at(0.3F * sd, 0.2F, 0.78F);
			Vector3f[] ax = DokuMesh.axes(p, 0);
			float s = 0.32F * h.scale;
			DokuMesh.sprite(vc, pose, p, ax[0].mul(s), ax[1].mul(s), DokuMesh.argb(0.85F * h.alpha, h.pal.eye()));
		}
		// lueur au fond de la gueule ouverte
		if (h.jaw > 0.3F) {
			Vector3f p = f.at(0, -0.05F, 0.6F);
			Vector3f[] ax = DokuMesh.axes(p, 0);
			float s = 0.45F * h.scale * h.jaw;
			DokuMesh.sprite(vc, pose, p, ax[0].mul(s), ax[1].mul(s), DokuMesh.argb(0.5F * h.alpha, h.pal.glow()));
		}
	}
}
