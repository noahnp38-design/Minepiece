package minepiece.noah.client.doku;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.ability.doku.DokuAbilities;
import minepiece.noah.client.doku.DokuMesh.Frame;
import minepiece.noah.client.doku.DokuMesh.Pal;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Vector3f;

/**
 * V Venom Demon : un démon de venin rouge se dresse au-dessus et derrière le joueur, relié à son dos par des filets de
 * poison. Torse qui respire et s'alourdit vers le bas (des coulures pendent dessous), épaules massives, tête aux cornes
 * recourbées, arcade furieuse, yeux jaunes, gueule pleine de crocs qui s'ouvre (il rugit à chaque attaque), deux grands bras
 * terminés par des mains griffues qui encadrent le joueur, flaque de venin aux pieds. Il naît du dos en une seconde et fond
 * à la fin. Modèle 3D calculé à chaque image (coordonnées : droite, haut, avant, en blocs, depuis les pieds).
 */
final class Demon {
	/** Point du dos d'où le démon grandit (droite, haut, avant). */
	static final float BX = 0.0F, BY = 1.3F, BZ = -0.2F;

	private Demon() {}

	/** ghost : son propre démon vu de dos (troisième personne) : translucide, sinon il boucherait tout l'écran. */
	record Draw(Player p, Vec3 feet, float yaw, float form, float melt, float roar, float time, float light, boolean firstPerson,
			boolean ground, boolean ghost) {}

	/** Opacité du démon fantôme (vue de dos du joueur transformé). */
	static final float GHOST = 0.3F;

	/** Rotation et grossissement de la tête (elle se penche en avant quand il rugit). */
	static Matrix3f headM(float roar) {
		return new Matrix3f(DokuMesh.rotX(0.12F + roar * 0.25F)).scale(1.18F);
	}

	static float roar(DokuFx.State s, double now) {
		float t = (float) (now - s.demonStart);
		float r = t < 34 ? Mth.sin((float) Math.PI * Mth.clamp(t / 34.0F, 0, 1)) : 0;
		float pt = (float) (now - s.poseStart);
		if (s.pose != DokuAbilities.POSE_NONE && s.pose != DokuAbilities.POSE_ROAR && pt >= 0 && pt < s.poseLen) {
			r = Math.max(r, Mth.sin((float) Math.PI * Mth.clamp(pt / Math.max(8.0F, Math.min(s.poseLen, 24)), 0, 1)));
		}
		return r;
	}

	static Draw draw(Player p, DokuFx.State s, double now, float partial, float time, ClientLevel level) {
		if (s.demonStart == Long.MIN_VALUE) {
			return null;
		}
		float melt = 0;
		if (now >= s.demonUntil) {
			if (s.demonEnd == Long.MIN_VALUE) {
				return null;
			}
			melt = (float) ((now - s.demonEnd) / 16.0);
			if (melt >= 1) {
				return null;
			}
		}
		float form = Mth.clamp((float) ((now - s.demonStart) / DokuAbilities.DEMON_RISE), 0, 1);
		Minecraft mc = Minecraft.getInstance();
		boolean fp = p == mc.player && mc.options.getCameraType().isFirstPerson();
		boolean ghost = p == mc.player && mc.options.getCameraType() == net.minecraft.client.CameraType.THIRD_PERSON_BACK;
		Vec3 feet = p.getPosition(partial);
		return new Draw(p, feet, Mth.rotLerp(partial, p.yBodyRotO, p.yBodyRot), form, melt, roar(s, now), time,
				DokuMesh.light(level, feet.add(0, 3, 0)), fp, p.onGround(), ghost);
	}

	/** Repère du démon : origine au point du dos (qui grandit), échelle = avancement de la transformation. */
	static Frame frame(Draw d, Vec3 cam) {
		float g = DokuFx.easeOutBack(d.form()) * (1 - d.melt() * 0.55F);
		float yaw = d.yaw() * Mth.DEG_TO_RAD;
		Vec3 fwd = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
		Vec3 right = new Vec3(-Mth.cos(yaw), 0, -Mth.sin(yaw));
		Vec3 o = d.feet().add(right.scale(BX)).add(0, BY - d.melt() * 1.4, 0).add(fwd.scale(BZ));
		return new Frame(DokuFx.rel(o, cam), new Vector3f((float) fwd.x, 0, (float) fwd.z), new Vector3f(0, 1, 0), Math.max(0.02F, g));
	}

	/** Point du démon (coordonnées depuis les pieds) -> coordonnées du repère (depuis le dos). */
	static Vector3f L(float x, float y, float z) {
		return new Vector3f(x - BX, y - BY, z - BZ);
	}

	/** Poignet du bras sd (-1 gauche, 1 droit) : il se balance, se lève et tend les griffes quand le démon rugit. */
	static Vector3f wrist(float sd, float time, float roar, float arm) {
		float sw = Mth.sin(time * 0.06F + sd * 1.1F);
		return L(sd * (2.0F - 0.15F * roar), 2.15F + 0.15F * sw + 0.9F * roar, (0.45F + 0.15F * Mth.sin(time * 0.045F + sd) + 0.6F * roar) * arm
				- 0.6F * (1 - arm));
	}

	/** Passe des surfaces opaques : la flaque, et le démon s'il n'est pas en mode fantôme. */
	static void goo(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, Draw d) {
		if (d.ground()) {
			pool(vc, pose, cam, d, DokuMesh.DEMON);
		}
		if (!d.ghost()) {
			body(vc, pose, cam, d, 1.0F);
		}
	}

	static void body(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, Draw d, float alphaMul) {
		Frame f = frame(d, cam);
		Pal pal = DokuMesh.DEMON;
		Pal horn = Hydra.horn(pal);
		float a = (1 - d.melt()) * alphaMul;
		float k = d.light();
		float time = d.time();
		float t = time * 1.2F;
		float breath = Mth.sin(time * 0.08F);
		float arm = Mth.clamp((d.form() - 0.25F) / 0.6F, 0, 1);
		float top = Mth.clamp((d.form() - 0.45F) / 0.5F, 0, 1);
		float roar = d.roar();
		// filets de poison du dos au torse (pas en vue première personne : ils passeraient devant la caméra)
		if (!d.firstPerson()) {
			for (int sd = -1; sd <= 1; sd += 2) {
				List<Vector3f> pts = new ArrayList<>();
				float[] r = new float[8];
				for (int i = 0; i < 8; i++) {
					float q = i / 7.0F;
					Vector3f l = L(sd * (0.16F + 0.3F * q), 1.32F + 1.4F * q, -0.16F - 0.62F * q * q);
					l.x += Mth.sin(time * 0.1F + q * 4 + sd) * 0.05F;
					pts.add(f.at(l));
					r[i] = f.s * (0.15F + 0.12F * q);
				}
				DokuMesh.tube(vc, pose, pts, r, 10, pal, k, a, null, t, 0.12F, sd * 2);
			}
		}
		// torse : large poitrine qui respire, pectoraux, ventre plus étroit qui s'alourdit, coulures qui pendent dessous
		DokuMesh.blob(vc, pose, f, L(0, 3.95F + 0.04F * breath, -0.95F), 1.32F * (1 + 0.035F * breath), 0.8F * (1 + 0.03F * breath), 0.82F, 0.06F,
				t, 1.0F, null, null, pal, k, a, 22, 12, 0);
		for (int sd = -1; sd <= 1; sd += 2) {
			DokuMesh.blob(vc, pose, f, L(sd * 0.5F, 3.92F + 0.04F * breath, -0.42F), 0.54F, 0.42F, 0.32F, 0.04F, t, 1.0F + sd, null, null, pal, k, a,
					14, 9, 0.2F);
		}
		DokuMesh.blob(vc, pose, f, L(0, 3.1F, -1.0F), 0.92F, 0.74F, 0.68F, 0.08F, t, 1.5F, null, null, pal, k, a, 18, 11, 0.4F);
		for (int i = 0; i < 3; i++) {
			float x = (i - 1) * 0.55F;
			float len = 0.6F + 0.35F * (0.5F + 0.5F * Mth.sin(time * 0.07F + i * 2.2F));
			List<Vector3f> pts = new ArrayList<>();
			float[] r = new float[6];
			for (int j = 0; j < 6; j++) {
				float q = j / 5.0F;
				pts.add(f.at(L(x + Mth.sin(time * 0.05F + i) * 0.05F * q, 2.5F - len * q, -0.95F + 0.05F * q)));
				r[j] = f.s * (0.24F * (1 - q) + 0.03F);
			}
			DokuMesh.tube(vc, pose, pts, r, 8, pal, k, a, null, t, 0.06F, i);
		}
		// épaules
		for (int sd = -1; sd <= 1; sd += 2) {
			DokuMesh.blob(vc, pose, f, L(sd * 1.2F, 4.15F + 0.05F * breath, -0.85F), 0.62F, 0.5F, 0.56F, 0.06F, t, 2 + sd, null, null, pal, k, a, 14,
					10, 0);
		}
		// bras et mains griffues
		if (arm > 0.01F) {
			for (int sd = -1; sd <= 1; sd += 2) {
				Vector3f sh = L(sd * 1.45F, 4.05F, -0.8F);
				Vector3f el = L(sd * (1.6F + 0.65F * arm), 4.05F - 0.95F * arm, -0.8F + 0.35F * arm);
				Vector3f wr = new Vector3f(sh).lerp(wrist(sd, time, roar, arm), arm);
				List<Vector3f> pts = new ArrayList<>();
				float[] r = new float[12];
				for (int i = 0; i < 12; i++) {
					float q = i / 11.0F;
					// courbe qui passe par le coude
					Vector3f c = new Vector3f(el).mul(2).sub(new Vector3f(sh).add(wr).mul(0.5F));
					float u = 1 - q;
					Vector3f l = new Vector3f(sh).mul(u * u).add(new Vector3f(c).mul(2 * u * q)).add(new Vector3f(wr).mul(q * q));
					pts.add(f.at(l));
					r[i] = f.s * (0.48F - 0.14F * q + 0.05F * Mth.sin((float) Math.PI * q));
				}
				DokuMesh.tube(vc, pose, pts, r, 12, pal, k, a, null, t, 0.08F, 5 + sd);
				Vector3f hand = new Vector3f(wr).add(0, -0.05F, 0.25F);
				DokuMesh.blob(vc, pose, f, hand, 0.46F * arm, 0.3F * arm, 0.5F * arm, 0.06F, t, 7 + sd, null, null, pal, k, a, 14, 9, 0.2F);
				// quatre griffes, plus écartées quand il rugit
				for (int c = 0; c < 4; c++) {
					float cx = (c - 1.5F) * 0.2F * sd;
					float spread = 1 + roar * 0.6F;
					Vector3f b = new Vector3f(hand).add(cx, -0.05F, 0.38F);
					Vector3f tip = new Vector3f(hand).add(cx * 1.4F * spread, -0.38F + roar * 0.2F, 0.98F + (c == 0 || c == 3 ? -0.15F : 0));
					DokuMesh.cone(vc, pose, f.at(b), f.at(tip), 0.08F * f.s * arm, DokuMesh.mix(horn.mid(), horn.light(), 0.1F), a);
				}
			}
		}
		if (top <= 0.01F) {
			return;
		}
		// tête : légère oscillation, se penche en avant quand il rugit
		float hx = Mth.sin(time * 0.05F) * 0.08F;
		float tilt = 0.12F + roar * 0.25F;
		Matrix3f tiltM = headM(roar);
		Vector3f hp = L(hx, 4.6F, -0.85F);
		Vector3f hc = L(hx, 5.05F, -0.7F);
		DokuMesh.blob(vc, pose, f, L(hx, 4.55F, -0.85F), 0.5F * top, 0.35F * top, 0.45F * top, 0.05F, t, 11, null, null, pal, k, a, 12, 8, 0);
		DokuMesh.blob(vc, pose, f, hc, 0.8F * top, 0.7F * top, 0.76F * top, 0.05F, t, 12, tiltM, hp, pal, k, a, 20, 13, 0);
		// arcade furieuse (en V)
		for (int sd = -1; sd <= 1; sd += 2) {
			Vector3f bc = DokuMesh.local(L(hx + sd * 0.3F, 5.25F, -0.08F), tiltM, hp);
			DokuMesh.blob(vc, pose, f, bc, 0.36F * top, 0.11F * top, 0.22F * top, 0.02F, t, 13 + sd, new Matrix3f().rotationZ(sd * 0.32F), bc,
					pal, k, a, 10, 6, 0);
		}
		// gueule : mâchoire articulée, intérieur sombre, rangées de crocs
		float jaw = 0.12F + 0.07F * Mth.sin(time * 0.11F) + roar * 0.55F;
		Vector3f jp = L(hx, 4.8F, -0.95F);
		Matrix3f jawM = new Matrix3f(tiltM).mul(DokuMesh.rotX(jaw));
		DokuMesh.blob(vc, pose, f, L(hx, 4.8F, -0.35F), 0.56F * top, 0.2F * top, 0.48F * top, 0, t, 14, new Matrix3f(tiltM).mul(DokuMesh.rotX(jaw * 0.5F)),
				jp, Hydra.maw(pal), k, a, 14, 8, 0);
		DokuMesh.blob(vc, pose, f, L(hx, 4.62F, -0.42F), 0.62F * top, 0.2F * top, 0.58F * top, 0.04F, t, 15, jawM, jp, pal, k, a, 16, 9, 0.3F);
		int tooth = 0xFFF0E0;
		for (int i = 0; i < 7; i++) {
			float ang = (i - 3) * 0.32F;
			float x = hx + Mth.sin(ang) * 0.5F, z = -0.35F + Mth.cos(ang) * 0.42F;
			Vector3f ub = DokuMesh.local(L(x, 4.82F, z), tiltM, hp), ut = DokuMesh.local(L(x * 0.97F, 4.58F - (i == 1 || i == 5 ? 0.14F : 0), z), tiltM, hp);
			DokuMesh.cone(vc, pose, f.at(ub), f.at(ut), 0.06F * f.s * top, tooth, a);
			Vector3f lb = DokuMesh.local(L(x * 0.92F, 4.7F, z - 0.06F), jawM, jp), lt = DokuMesh.local(L(x * 0.9F, 4.92F, z - 0.05F), jawM, jp);
			DokuMesh.cone(vc, pose, f.at(lb), f.at(lt), 0.05F * f.s * top, tooth, a);
		}
		// yeux
		for (int sd = -1; sd <= 1; sd += 2) {
			DokuMesh.glowBlob(vc, pose, f, L(hx + sd * 0.32F, 5.1F, -0.02F), 0.17F * top, 0.065F * top, 0.07F * top, pal.eye(), a, tiltM, hp);
		}
		// cornes recourbées
		for (int sd = -1; sd <= 1; sd += 2) {
			float[][] hl = {{0.45F, 5.5F, -0.75F}, {0.8F, 5.82F, -0.82F}, {1.12F, 6.2F, -0.92F}, {1.3F, 6.65F, -1.05F}, {1.25F, 7.05F, -1.22F},
					{1.08F, 7.3F, -1.38F}};
			float[] hr = {0.24F, 0.2F, 0.16F, 0.11F, 0.06F, 0.01F};
			List<Vector3f> pts = new ArrayList<>();
			for (int i = 0; i < hl.length; i++) {
				Vector3f l = DokuMesh.local(L(hx + sd * hl[i][0], hl[i][1], hl[i][2]), tiltM, hp);
				pts.add(f.at(l));
				hr[i] *= f.s * top;
			}
			DokuMesh.tube(vc, pose, pts, hr, 10, horn, k, a, null, 0, 0, 0);
		}
	}

	/** Flaque de venin aux pieds du joueur. */
	static void pool(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, Draw d, Pal pal) {
		float rr = 1.8F * DokuFx.smooth(d.form() * 1.5F) * (1 - d.melt() * 0.3F);
		if (rr < 0.05F) {
			return;
		}
		DokuMesh.puddle(vc, pose, DokuFx.rel(d.feet(), cam), rr, 0.055F, 0.03F, d.time(), 1.3F, DokuMesh.pool(pal), d.light(), 1 - d.melt());
	}

	/** Lueurs : yeux, fond de la gueule, mains. */
	static void glow(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, Draw d) {
		float top = Mth.clamp((d.form() - 0.45F) / 0.5F, 0, 1);
		if (top <= 0.01F) {
			return;
		}
		Frame f = frame(d, cam);
		Pal pal = DokuMesh.DEMON;
		float a = (1 - d.melt()) * top;
		float hx = Mth.sin(d.time() * 0.05F) * 0.08F;
		Matrix3f tiltM = headM(d.roar());
		Vector3f hp = L(hx, 4.6F, -0.85F);
		for (int sd = -1; sd <= 1; sd += 2) {
			Vector3f p = f.at(DokuMesh.local(L(hx + sd * 0.32F, 5.1F, 0.02F), tiltM, hp));
			Vector3f[] ax = DokuMesh.axes(p, 0);
			float s = 0.55F * f.s;
			DokuMesh.sprite(vc, pose, p, ax[0].mul(s), ax[1].mul(s), DokuMesh.argb(0.8F * a, pal.eye()));
		}
		Vector3f m = f.at(DokuMesh.local(L(hx, 4.72F, -0.1F), tiltM, hp));
		Vector3f[] ax = DokuMesh.axes(m, 0);
		float s = (0.5F + d.roar() * 0.6F) * f.s;
		DokuMesh.sprite(vc, pose, m, ax[0].mul(s), ax[1].mul(s), DokuMesh.argb((0.35F + d.roar() * 0.4F) * a, pal.glow()));
	}

	/** Coulures, fumées et bulles du démon (côté client, chaque tick). */
	static void tick(Player p, DokuFx.State s, long now, float time) {
		if (s.demonStart == Long.MIN_VALUE || now >= s.demonUntil || now - s.demonStart < DokuAbilities.DEMON_RISE / 2) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.player.distanceToSqr(p) > 64 * 64) {
			return;
		}
		Pal pal = DokuMesh.DEMON;
		float roar = roar(s, now);
		float yaw = p.yBodyRot * Mth.DEG_TO_RAD;
		Vec3 fwd = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
		Vec3 right = new Vec3(-Mth.cos(yaw), 0, -Mth.sin(yaw));
		java.util.function.Function<Vector3f, Vec3> w = l -> p.position().add(right.scale(l.x + BX)).add(0, l.y + BY, 0).add(fwd.scale(l.z + BZ));
		var rnd = DokuFx.RND;
		// gouttes qui tombent des mains, de la gueule et du ventre
		for (int sd = -1; sd <= 1; sd += 2) {
			if (rnd.nextFloat() < 0.5F) {
				Vec3 at = w.apply(new Vector3f(wrist(sd, time, roar, 1)).add((rnd.nextFloat() - 0.5F) * 0.5F, -0.35F, 0.6F));
				DokuFx.drop(at, pal, 0.09F + rnd.nextFloat() * 0.07F, 0, -0.03, 0);
			}
		}
		if (rnd.nextFloat() < 0.5F) {
			DokuFx.drop(w.apply(L((rnd.nextFloat() - 0.5F) * 1.2F, 2.6F, -0.95F)), pal, 0.12F, 0, -0.02, 0);
		}
		if (rnd.nextFloat() < 0.35F) {
			DokuFx.drop(w.apply(L((rnd.nextFloat() - 0.5F) * 0.6F, 4.45F, -0.25F)), pal, 0.08F, 0, -0.02, 0);
		}
		// fumées qui montent des épaules et de la tête
		if (rnd.nextFloat() < 0.25F) {
			int sd = rnd.nextBoolean() ? 1 : -1;
			Vec3 at = w.apply(L(sd * 1.2F + (rnd.nextFloat() - 0.5F) * 0.6F, 4.6F, -0.85F));
			DokuFx.fume(at, pal, 0.3F, 1.2F, 34, 0.03).alpha = 0.28F;
		}
		if (rnd.nextFloat() < 0.12F) {
			DokuFx.fume(w.apply(L((rnd.nextFloat() - 0.5F) * 0.8F, 5.9F, -0.7F)), pal, 0.3F, 1.1F, 30, 0.035).alpha = 0.28F;
		}
		// bulles dans la flaque
		if (p.onGround() && rnd.nextFloat() < 0.4F) {
			double an = rnd.nextDouble() * Math.PI * 2, dd = 0.5 + rnd.nextDouble() * 1.2;
			DokuFx.Spr b = DokuFx.spr(p.getX() + Math.cos(an) * dd, p.getY() + 0.08, p.getZ() + Math.sin(an) * dd, DokuFx.S_BUBBLE, 0.05F,
					0.14F + rnd.nextFloat() * 0.1F, DokuMesh.mix(pal.mid(), pal.light(), 0.3F), pal.rim(), 12 + rnd.nextInt(8));
			b.drag = 1.0F;
		}
	}
}
