package minepiece.noah.client.doku;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.ability.doku.DokuAbilities;
import minepiece.noah.client.doku.DokuMesh.Pal;
import minepiece.noah.client.doku.VenomBody.Mesh;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * C Hydra : têtes de dragon dans le même style que le Venom Demon (HydraShape) : sculptées dans le poison, fondues d'un
 * seul bloc, tête de serpent sans yeux aussi épaisse que le cou, grandes mâchoires bordées de crocs en dents de scie ;
 * cou en tube de poison (dos pourpre, pics, coulures) qui ondule comme un serpent. Violettes en temps normal, rouge corail
 * et pourpre pendant le Venom Demon. Mêmes couleurs, reflets et fin contour que le démon (VenomShape).
 * Au repos : une tête à gauche, une au-dessus, une à droite, très haut au-dessus du joueur (ou sur le dos du démon) ; elles
 * se balancent, sifflent, rugissent à tour de rôle et regardent vers le viseur.
 */
final class Hydra {
	/** Échelle de la tête (unités de HydraShape -> blocs) : la tête fait ~2 unités de long, soit ~4 blocs. */
	static final float SCALE = 2.0F;
	/** Position de repos de chaque tête (droite, haut, avant) par rapport aux pieds du joueur : très haut et très écartées, au
	 * bout de longs cous, comme Magellan (le serveur fait partir les morsures de là : DokuAbilities.HYDRA_REST). */
	static final float[][] REST = DokuAbilities.HYDRA_REST;
	/** Point du dos d'où part chaque cou. */
	static final float[][] ANCHOR = {{-0.16F, 1.08F, -0.17F}, {0.0F, 1.18F, -0.18F}, {0.16F, 1.08F, -0.17F}};
	/**
	 * Pendant le Venom Demon : les cous sortent du dos du démon (sa bosse, entre les ailes) et les têtes se dressent
	 * au-dessus et en arrière de sa tête ; elles sont plus grosses (DEMON_SCALE).
	 */
	static final float[][] REST_DEMON = DokuAbilities.HYDRA_REST_DEMON;
	static final float[][] ANCHOR_DEMON = {{-1.4F, 8.4F, -3.6F}, {0.0F, 8.8F, -3.8F}, {1.4F, 8.4F, -3.6F}};
	static final float DEMON_SCALE = 1.6F;
	/** Du point d'attache du cou au bout du museau, en blocs pour une échelle de 1 (30 pixels). */
	static final float SNOUT = 1.85F;

	private Hydra() {}

	/** Une tête à dessiner : point d'attache du cou (pos), direction, taille, mâchoire 0..1, fonte 0..1. */
	static final class Head {
		Player owner;
		int index;
		Vec3 pos, fwd, anchor;
		float scale, jaw, alpha = 1.0F, melt, time;
		/** Temps (s) dans l'animation « roar » ou « bite » du modèle (-1 : aucune) ; roulis de la tête (radians). */
		float roarT = -1, biteT = -1, roll;
		/** Taille du cou (-1 : celle de la tête) : une tête engloutie par le Kurouzu rétrécit plus vite que son cou. */
		float neckScale = -1;
		Pal pal;
		/** noHead : tête engloutie, il ne reste que le cou. */
		boolean strike, red, noHead;
	}

	static float neckScale(Head h) {
		return h.neckScale >= 0 ? h.neckScale : h.scale;
	}

	/** Point local (droite, haut, avant) du joueur, d'après l'orientation de son corps. */
	static Vec3 local(Player p, float partial, double lx, double ly, double lz) {
		float yaw = Mth.rotLerp(partial, p.yBodyRotO, p.yBodyRot) * Mth.DEG_TO_RAD;
		Vec3 fwd = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
		Vec3 right = new Vec3(-Mth.cos(yaw), 0, -Mth.sin(yaw));
		return p.getPosition(partial).add(right.scale(lx)).add(0, ly, 0).add(fwd.scale(lz));
	}

	static Vec3 anchor(Player p, int i, float partial) {
		float[] a = (DokuFx.demon(p) ? ANCHOR_DEMON : ANCHOR)[Mth.clamp(i, 0, 2)];
		return local(p, partial, a[0], a[1], a[2]);
	}

	/** Tête au repos n° i (elle jaillit du dos, se balance, regarde vers le viseur). */
	static Head rest(Player p, DokuFx.State s, int i, long now, float partial, float time) {
		float age = now - s.headBorn[i] + partial;
		float e = Mth.clamp(age / DokuAbilities.HYDRA_EMERGE, 0, 1);
		Vec3 a = anchor(p, i, partial);
		boolean onDemon = DokuFx.demon(p);
		float[] r = (onDemon ? REST_DEMON : REST)[i];
		float sw = onDemon ? 2.6F : 1.7F;
		Vec3 rest = local(p, partial, r[0] + Mth.sin(time * 0.06F + i * 2.0F) * 0.3F * sw, r[1] + Mth.sin(time * 0.1F + i * 2.1F) * 0.3F * sw,
				r[2] + Mth.sin(time * 0.08F + i) * 0.2F * sw);
		Head h = new Head();
		h.owner = p;
		h.index = i;
		h.anchor = a;
		h.pos = a.lerp(rest, DokuFx.easeOutBack(e));
		// les têtes fouettent l'air : grand balancement, tête qui se tord (lacet, tangage, roulis)
		float yaw = p.getViewYRot(partial) + (i - 1) * 20.0F + Mth.sin(time * 0.07F + i * 1.3F) * 16.0F + Mth.sin(time * 0.19F + i) * 5.0F
				+ Mth.sin(time * 1.7F + i * 3.0F) * 2.5F;
		float pitch = Mth.clamp(p.getViewXRot(partial) + 26.0F + Mth.sin(time * 0.11F + i * 2.2F) * 10.0F, -50.0F, 70.0F);
		Vec3 look = Vec3.directionFromRotation(pitch, yaw);
		h.fwd = new Vec3(0, 1, 0).lerp(look, DokuFx.smooth(e * 1.4F)).normalize();
		h.scale = SCALE * (onDemon ? DEMON_SCALE : s.headsDemon ? 1.2F : 1.0F) * (0.2F + 0.8F * e);
		h.time = time;
		h.roll = Mth.sin(time * 0.09F + i * 1.9F) * 0.22F + Mth.sin(time * 2.3F + i) * 0.05F;
		// rage : gueule grande ouverte sur les crocs (elle siffle), tremblement, claquements fréquents (la gueule se referme d'un coup) et coups de tête en avant
		float hiss = 0.74F + 0.14F * Mth.sin(time * 0.23F + i * 1.7F);
		float snap = Math.max(0, Mth.sin(time * 0.085F + i * 2.4F) - 0.72F) / 0.28F;
		h.jaw = Mth.clamp(hiss - snap * 0.9F, 0, 1) * (0.4F + 0.6F * e);
		h.pos = h.pos.add(h.fwd.scale(snap * 0.75 * h.scale));
		// rugissement (animation « roar » du modèle) : chaque tête à son tour recule, se dresse, rugit et se rabat
		float cycle = 80.0F;
		float rt = ((time + i * cycle / 3.0F) % cycle) / 20.0F;
		if (e >= 1 && rt < 1.4F) {
			h.roarT = rt;
			float k = Mth.sin((float) Math.PI * Mth.clamp(rt / 1.0F, 0, 1));
			h.pos = h.pos.add(0, k * 0.3 * h.scale, 0).subtract(h.fwd.scale(k * 0.35 * h.scale));
		}
		h.pal = DokuMesh.hydra(s.headsDemon);
		h.red = s.headsDemon;
		return h;
	}

	/** Points du cou, du dos du joueur jusqu'à l'arrière du crâne : il monte, ondule comme un serpent. */
	static List<Vec3> neck(Head h, int n) {
		Vec3 a = h.anchor, d = h.pos;
		double dist = a.distanceTo(d);
		// le cou monte d'abord à la verticale, s'écarte vers sa tête, puis s'incurve pour arriver par l'arrière du crâne
		Vec3 side = new Vec3(d.x - a.x, 0, d.z - a.z).scale(0.45);
		Vec3 b = a.add(0, 1.2 + dist * 0.35, 0).add(side);
		Vec3 c = d.subtract(h.fwd.scale(Math.min(5.0, 1.2 + dist * 0.35))).add(0, h.strike ? 1.8 : -0.3, 0);
		if (h.melt > 0) {
			b = b.add(0, -h.melt * 3.0, 0);
			c = c.add(0, -h.melt * 2.4, 0);
		}
		// ondulation de serpent : une vague parcourt le cou (nulle aux deux bouts)
		Vec3 dir = d.subtract(a);
		Vec3 perp = new Vec3(-dir.z, 0, dir.x);
		perp = perp.lengthSqr() < 1.0E-6 ? new Vec3(1, 0, 0) : perp.normalize();
		double amp = 0.5 * neckScale(h) * (h.strike ? 0.5 : 1.0);
		List<Vec3> out = new ArrayList<>(n);
		for (int i = 0; i < n; i++) {
			float t = i / (float) (n - 1);
			double w = amp * Mth.sin((float) Math.PI * t) * Mth.sin(t * 8.0F - h.time * 0.2F + h.index * 2.0F);
			double wy = amp * 0.55 * Mth.sin((float) Math.PI * t) * Mth.sin(t * 6.0F - h.time * 0.16F + h.index);
			out.add(DokuFx.bez(a, b, c, d, t).add(perp.scale(w)).add(0, wy, 0));
		}
		return out;
	}

	/**
	 * Rayon du cou au point t (0 : dos du joueur, 1 : crâne), à s blocs de l'attache le long du cou : fin sur les premiers
	 * blocs (il ne bouche pas la vue, ni à la 1re personne ni de dos), puis aussi épais que la tête. Pendant une morsure,
	 * le cou s'épaissit plus tôt.
	 */
	static float neckRadius(Head h, float t, float s, float time) {
		float swell = h.strike ? DokuMesh.step(1.0F, 4.0F, s) : DokuMesh.step(3.0F, 8.0F, s);
		return neckScale(h) * ((h.strike ? 0.14F : 0.1F) + (h.strike ? 0.32F : 0.36F) * swell + 0.03F * Mth.sin((float) Math.PI * t));
	}

	static float hash(int i) {
		int x = i * 374761393 + 668265263;
		x = (x ^ (x >>> 13)) * 1274126177;
		return ((x ^ (x >>> 16)) & 0xFFFF) / 65535.0F;
	}

	/** Maillage du cou et vue préparée de l'image en cours (fil de rendu seulement). */
	private static final Mesh NECK = new Mesh();
	private static final VenomShape.View VIEW = new VenomShape.View();
	private static final float[] ZERO = {0, 0, 0}, EX = {1, 0, 0}, EY = {0, 1, 0}, EZ = {0, 0, 1};

	/** Ouverture de la mâchoire (0..1) : sifflement, rugissement (grande ouverte), morsure (ouverte puis claque). */
	static float jaw(Head h) {
		float j = h.jaw;
		if (h.roarT >= 0) {
			j = Math.max(j, Mth.sin((float) Math.PI * Mth.clamp(h.roarT / 1.3F, 0, 1)));
		}
		if (h.biteT >= 0) {
			j = h.biteT < 0.25F ? 1.0F : Math.max(0.05F, 1.0F - (h.biteT - 0.25F) / 0.12F);
		}
		return Mth.clamp(j, 0, 1);
	}

	/** Cou (tube de poison) puis tête sculptée : mêmes passes, couleurs et contour que le Venom Demon. */
	static void draw(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, Head h, float time) {
		Minecraft mc = Minecraft.getInstance();
		boolean fp = h.owner == mc.player && mc.options.getCameraType().isFirstPerson();
		VenomShape.Paint pal = h.red ? VenomShape.RED : VenomShape.VIOLET;
		float k = DokuMesh.light(mc.level, h.pos);
		VenomShape.Sink sink = (p, c, uv) -> Demon.quad(vc, pose, p, c, uv);
		// repère de la tête (avant = fwd, haut = le plus proche du haut du monde, puis roulis) : le dos du cou prolonge le
		// dessus du crâne
		Vec3 f = h.fwd.lengthSqr() < 1.0E-8 ? new Vec3(0, 0, 1) : h.fwd.normalize();
		Vec3 up = Math.abs(f.y) > 0.98 ? new Vec3(0, 0, 1) : new Vec3(0, 1, 0);
		Vec3 x = up.cross(f).normalize();
		Vec3 y = f.cross(x);
		float c = Mth.cos(h.roll), s = Mth.sin(h.roll);
		Vec3 xr = x.scale(c).add(y.scale(s)), yr = y.scale(c).subtract(x.scale(s));
		float[] headUp = {(float) yr.x, (float) yr.y, (float) yr.z};
		// cou : de l'attache jusqu'à l'arrière du crâne (en 1re personne, il commence loin de la caméra)
		List<Vec3> pts = neck(h, 40);
		List<float[]> keep = new ArrayList<>();
		List<Float> rad = new ArrayList<>();
		float along = 0;
		for (int i = 0; i < pts.size(); i++) {
			if (i > 0) {
				along += (float) pts.get(i).distanceTo(pts.get(i - 1));
			}
			Vector3f rel = DokuFx.rel(pts.get(i), cam);
			if (fp && keep.isEmpty() && rel.length() < 3.5F) {
				continue;
			}
			keep.add(new float[] {rel.x, rel.y, rel.z});
			rad.add(neckRadius(h, i / (pts.size() - 1.0F), along, time) * (1 - h.melt * 0.5F));
		}
		if (keep.size() >= 3) {
			float[] r = new float[rad.size()];
			for (int i = 0; i < r.length; i++) {
				r[i] = rad.get(i);
			}
			NECK.verts = 0;
			NECK.quadCount = 0;
			NECK.tipCount = 0;
			HydraShape.neck(NECK, keep.toArray(new float[0][]), r, time, h.index, headUp);
			VenomShape.prepare(NECK, ZERO, EX, EY, EZ, 1, k, 1, VIEW, pal);
			VenomShape.emit(VIEW, 0, time, true, sink);
			VenomShape.emit(VIEW, 1, time, true, sink);
		}
		// tête : échelle, mâchoire (engloutie par le Kurouzu : plus de tête)
		if (h.noHead || h.scale < 0.02F) {
			return;
		}
		Mesh head = HydraShape.ready(jaw(h));
		if (head == null) {
			return;
		}
		Vector3f o = DokuFx.rel(h.pos, cam);
		VenomShape.prepare(head, new float[] {o.x, o.y, o.z}, new float[] {(float) xr.x, (float) xr.y, (float) xr.z}, headUp, new float[] {(float) f.x, (float) f.y,
				(float) f.z}, h.scale * (1 - h.melt * 0.4F), k, 1, VIEW, pal);
		VenomShape.emit(VIEW, 0, time, true, sink);
		VenomShape.emit(VIEW, 1, time, true, sink);
	}
}
