package minepiece.noah.client.doku;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.MinePiece;
import minepiece.noah.ability.doku.DokuAbilities;
import minepiece.noah.client.doku.DokuMesh.Frame;
import minepiece.noah.client.doku.DokuMesh.Pal;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * V Venom Demon (Jigoku no Shinpan), d'après les images de l'anime : géant de venin d'environ 12 blocs derrière le
 * joueur, d'un seul bloc (VenomBody), tout en poison sculpté (VenomShape) : pourpre, coulures rouge corail en relief
 * partout, visage creusé dans le poison, fins contours rouges. Le corps est recalculé en arrière-plan (fil séparé)
 * environ 40 fois par seconde. Rendu « cutout » (il écrit la profondeur), couleurs par sommet : corps, puis le reste
 * (visage, coulures, ailes, contours). Animations : il sort de la flaque en rugissant, se balance, respire, ouvre la
 * mâchoire, bat des ailes, griffe, frappe du poing à chaque Chloro Ball, rugit avec le Souffle, abat ses deux mains avec
 * l'Hydra, fond à la fin.
 */
final class Demon {
	/** Échelle du modèle (il est dessiné directement en blocs). */
	static final float SIZE = 1.0F;
	/** Opacité du démon fantôme (vue de dos du joueur transformé). */
	static final float GHOST = 0.15F;
	/** Venom Demon : magenta, traits rouge-orangé, fumée rose pâle (particules, flaque). */
	static final Pal PAL = new Pal(0x2A061E, 0x8C2240, 0xB42A46, 0xE0443A, 0xFF6050, 0xF0C4D8, 0xD098B8, 0xFF3040, 0x0A0206);
	static final int[] PUNCH_HIT = VenomShape.PUNCH_HIT;
	static final int SLAM_HIT = VenomShape.SLAM_HIT;

	private Demon() {}

	/** ghost : son propre démon vu de dos (troisième personne) : translucide, sinon il boucherait tout l'écran. */
	record Draw(Player p, Vec3 feet, float yaw, float form, float melt, float sinceStart, int pose, float poseT, float time, float light,
			boolean firstPerson, boolean ghost) {}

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
		float pt = (float) (now - s.poseStart);
		int pose = pt >= 0 && pt <= s.poseLen + 20 ? s.pose : DokuAbilities.POSE_NONE;
		return new Draw(p, feet, Mth.rotLerp(partial, p.yBodyRotO, p.yBodyRot), form, melt, (float) (now - s.demonStart), pose, pt, time,
				DokuMesh.light(level, feet.add(0, 3, 0)), fp, ghost);
	}

	/** État animé (VenomShape) : les poses de DokuAbilities ont les mêmes numéros. */
	static VenomShape.Anim anim(Draw d) {
		return VenomShape.anim(d.pose(), d.poseT(), d.sinceStart(), d.time());
	}

	static int mode(Draw d) {
		return d.ghost() ? VenomShape.GHOST : d.firstPerson() ? VenomShape.NO_ARMS : VenomShape.FULL;
	}

	// ================================================================== corps d'un seul bloc, calculé en arrière-plan

	/** Fil de calcul (le champ de metaballs ne sert qu'à lui). */
	private static final class Worker {
		static final VenomBody FIELD = new VenomBody();
		static final VenomBody FACE = VenomShape.faceGrid();
		static final ExecutorService EXEC = Executors.newSingleThreadExecutor(r -> {
			Thread t = new Thread(r, "MinePiece Venom Demon");
			t.setDaemon(true);
			return t;
		});
	}

	/**
	 * Corps d'un démon : deux maillages (l'un affiché, l'autre en calcul). Le fil de calcul n'écrit que dans celui qui n'est
	 * pas affiché, et un nouveau calcul n'est demandé (depuis le rendu) qu'une fois le précédent terminé et affiché.
	 */
	private static final class Slot {
		final VenomBody.Mesh[] buf = {new VenomBody.Mesh(), new VenomBody.Mesh()};
		volatile VenomBody.Mesh front;
		volatile boolean busy;
		float key = Float.NaN;
		int mode = -1;
		long lastUse;
		/** Image en cours (préparée par la première passe, réutilisée par la seconde). */
		final VenomShape.View view = new VenomShape.View();
		boolean prepared;
	}

	/** Un corps par joueur transformé (fil de rendu seulement). */
	private static final Map<Integer, Slot> SLOTS = new HashMap<>();
	private static long lastSweep;

	static void clear() {
		SLOTS.clear();
	}

	/** Demande le maillage suivant si l'animation a avancé (demi-tick) et que le fil est libre. */
	private static Slot request(Draw d, int mode) {
		long ms = System.currentTimeMillis();
		if (ms - lastSweep > 5000) {
			lastSweep = ms;
			SLOTS.values().removeIf(s -> ms - s.lastUse > 10000 && !s.busy);
		}
		Slot sl = SLOTS.computeIfAbsent(d.p().getId(), id -> new Slot());
		sl.lastUse = ms;
		VenomBody.Mesh cur = sl.front;
		float key = (float) Math.floor(d.time() * 2) / 2;
		if (!sl.busy && (cur == null || key != sl.key || mode != sl.mode)) {
			VenomBody.Mesh target = cur == sl.buf[0] ? sl.buf[1] : sl.buf[0];
			VenomShape.Anim an = anim(d);
			sl.busy = true;
			sl.key = key;
			sl.mode = mode;
			try {
				Worker.EXEC.execute(() -> {
					try {
						VenomShape.build(Worker.FIELD, Worker.FACE, an, mode, target);
						sl.front = target;
					} catch (Throwable t) {
						MinePiece.LOGGER.error("Venom Demon : calcul du corps impossible", t);
					} finally {
						sl.busy = false;
					}
				});
			} catch (RejectedExecutionException e) {
				sl.busy = false;
			}
		}
		return sl;
	}

	// ================================================================== rendu

	/** Repère : pieds du joueur, avant = avant du joueur, échelle = taille x avancement ; il fond en s'enfonçant. */
	static Frame frame(Draw d, Vec3 cam) {
		float g = SIZE * DokuFx.easeOutBack(d.form()) * (1 - d.melt() * 0.5F);
		float yaw = d.yaw() * Mth.DEG_TO_RAD;
		Vec3 fwd = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
		Vec3 o = d.feet().add(0, -d.melt() * 3.0, 0);
		return new Frame(DokuFx.rel(o, cam), new Vector3f((float) fwd.x, 0, (float) fwd.z), new Vector3f(0, 1, 0), Math.max(0.02F, g));
	}

	/** Rayon de la flaque : elle s'étend pendant la transformation. */
	static float poolRadius(Draw d) {
		float grow = DokuFx.smooth(d.sinceStart() / 200.0F);
		return SIZE * (3.0F + 2.5F * grow) * DokuFx.smooth(d.form() * 1.5F) * (1 - d.melt() * 0.3F);
	}

	/** Envoie les démons de l'image : passe texturée (corps), passe unie (flaque, crâne, dents, ailes, contours). */
	static void submit(SubmitNodeCollector col, PoseStack ps, Vec3 cam, List<Draw> demons) {
		List<Draw> solid = demons.stream().filter(d -> !d.ghost()).toList();
		List<Draw> ghosts = demons.stream().filter(Draw::ghost).toList();
		if (!solid.isEmpty()) {
			// rendu « cutout » : il écrit la profondeur (le crâne et les dents restent devant le corps, dessiné dans une
			// autre passe) ; normale vers le haut + pleine lumière = aucune ombre de Minecraft, le mod éclaire lui-même
			col.submitCustomGeometry(ps, RenderTypes.entityCutout(DokuMesh.WHITE), (pose, vc) -> {
				for (Draw d : solid) {
					drawPass(vc, pose, cam, d, 1.0F, 0);
				}
			});
			col.submitCustomGeometry(ps, RenderTypes.entityCutout(DokuMesh.WHITE), (pose, vc) -> {
				for (Draw d : solid) {
					drawPass(vc, pose, cam, d, 1.0F, 1);
				}
			});
		}
		if (!ghosts.isEmpty()) {
			col.submitCustomGeometry(ps, DokuMesh.soft(DokuMesh.WHITE), (pose, vc) -> {
				for (Draw d : ghosts) {
					drawPass(vc, pose, cam, d, GHOST, 0);
				}
			});
			col.submitCustomGeometry(ps, DokuMesh.soft(DokuMesh.WHITE), (pose, vc) -> {
				for (Draw d : ghosts) {
					drawPass(vc, pose, cam, d, GHOST, 1);
				}
			});
		}
	}

	/** Une passe du démon : 0 = corps texturé (prépare l'image), 1 = flaque, crâne, dents, ailes et contours. */
	static void drawPass(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, Draw d, float alphaMul, int pass) {
		float k = d.light();
		float a = (1 - d.melt()) * alphaMul;
		Slot sl;
		if (pass == 0) {
			sl = request(d, mode(d));
			VenomBody.Mesh m = sl.front;
			sl.prepared = m != null;
			if (m == null) {
				return;
			}
			Frame f = frame(d, cam);
			VenomShape.prepare(m, new float[] {f.o.x, f.o.y, f.o.z}, new float[] {f.x.x, f.x.y, f.x.z}, new float[] {f.y.x, f.y.y, f.y.z},
					new float[] {f.z.x, f.z.y, f.z.z}, f.s, k, a, sl.view, VenomShape.RED);
		} else {
			// flaque de venin qui s'étend
			if (!d.ghost()) {
				float rr = poolRadius(d);
				if (rr > 0.05F) {
					DokuMesh.style = 0;
					DokuMesh.puddle(vc, pose, DokuFx.rel(d.feet(), cam), rr, 0.05F, 0.01F, d.time(), 2.7F, DokuMesh.pool(PAL), k, a);
				}
			}
			sl = SLOTS.get(d.p().getId());
			if (sl == null || !sl.prepared) {
				return;
			}
		}
		VenomShape.emit(sl.view, pass, d.time(), pass == 1 && !d.ghost(), (p, c, uv) -> quad(vc, pose, p, c, uv));
	}

	/** Quadrilatère tourné vers la caméra (l'éclairage par face de Minecraft ne l'assombrit jamais). */
	static void quad(VertexConsumer vc, PoseStack.Pose pose, float[] p, int[] c, float[] uv) {
		float ex = p[3] - p[0], ey = p[4] - p[1], ez = p[5] - p[2], fx = p[6] - p[0], fy = p[7] - p[1], fz = p[8] - p[2];
		float gx = ey * fz - ez * fy, gy = ez * fx - ex * fz, gz = ex * fy - ey * fx;
		boolean keep = gx * -p[0] + gy * -p[1] + gz * -p[2] >= 0;
		for (int j = 0; j < 4; j++) {
			int i = keep ? j : 3 - j;
			vc.addVertex(pose, p[i * 3], p[i * 3 + 1], p[i * 3 + 2]).setColor(c[i]).setUv(uv[i * 2], uv[i * 2 + 1]).setOverlay(OverlayTexture.NO_OVERLAY)
					.setLight(DokuMesh.FULL_BRIGHT).setNormal(pose, 0, 1, 0);
		}
	}

	private static Vector3f v(float[] p) {
		return new Vector3f(p[0], p[1], p[2]);
	}

	/** Lueur rouge au fond de la gueule ouverte et aura rouge (passe glow). */
	static void glow(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, Draw d) {
		// (fantôme : son propre démon vu de dos, les lueurs passeraient à travers et rougiraient l'écran)
		if (d.form() < 0.4F || d.ghost()) {
			return;
		}
		Frame f = frame(d, cam);
		VenomShape.Anim an = anim(d);
		float a = (1 - d.melt()) * DokuFx.smooth((d.form() - 0.4F) / 0.6F);
		if (an.jaw > 0.3F) {
			Vector3f m = f.at(v(an.head.at(0, 8.1F, 0.4F)));
			Vector3f[] ax = DokuMesh.axes(m, 0);
			float sz = 0.5F * f.s * an.jaw;
			DokuMesh.sprite(vc, pose, m, ax[0].mul(sz * 1.2F), ax[1].mul(sz), DokuMesh.argb(0.35F * a, 0xFF3A30));
		}
		if (!d.firstPerson()) {
			Vector3f c = f.at(v(an.body.at(0, 6.5F, -2.2F)));
			Vector3f[] ax = DokuMesh.axes(c, 0);
			float sz = 6.0F * f.s * (0.9F + 0.1F * an.breath + 0.25F * an.roar);
			DokuMesh.sprite(vc, pose, c, ax[0].mul(sz), ax[1].mul(sz * 1.1F), DokuMesh.argb(0.14F * a, 0xFF2040));
		}
	}

	/** Point local (blocs) du démon -> monde, sans animation (pour les particules). */
	static Vec3 world(Player p, double x, double y, double z) {
		float yaw = p.yBodyRot * Mth.DEG_TO_RAD;
		Vec3 fwd = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
		Vec3 right = new Vec3(-Mth.cos(yaw), 0, -Mth.sin(yaw));
		return p.position().add(right.scale(x * SIZE)).add(0, y * SIZE, 0).add(fwd.scale(z * SIZE));
	}

	static Vec3 world(Player p, float[] l) {
		return world(p, l[0], l[1], l[2]);
	}

	/** Main n° k du démon (monde), d'après son animation actuelle. */
	static Vec3 handWorld(Player p, VenomShape.Anim an, int k) {
		float[] w = an.wrist[k];
		return world(p, w[0], w[1] - 0.8, w[2] + 1.0);
	}

	/**
	 * Effets du démon (côté client, chaque tick) : fumée rose pâle qui s'échappe du côté de la gueule (jet au rugissement),
	 * venin qui coule de partout, aura rouge qui monte, bulles dans la flaque qui s'étend, éclaboussures aux impacts.
	 */
	static void tick(Player p, DokuFx.State s, long now, float time) {
		if (s.demonStart == Long.MIN_VALUE || now >= s.demonUntil || now - s.demonStart < DokuAbilities.DEMON_RISE / 2) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.player.distanceToSqr(p) > 72 * 72) {
			return;
		}
		Draw d = draw(p, s, now, 0, time, mc.level);
		if (d == null) {
			return;
		}
		VenomShape.Anim an = anim(d);
		var rnd = DokuFx.RND;
		boolean roarStart = now - s.demonStart == 12 || (d.pose() == DokuAbilities.POSE_BREATH && (int) d.poseT() == 2);
		boolean clutter = !d.ghost();
		for (int sd = -1; sd <= 1; sd += 2) {
			// fumée rose pâle (comme dans l'anime) : une volute fine qui s'échappe d'un côté de la gueule et monte en
			// s'écartant du visage ; jet des deux côtés au rugissement
			int n = roarStart ? 12 : sd > 0 && rnd.nextFloat() < 0.6F ? 1 : 0;
			for (int i = 0; i < n; i++) {
				Vec3 at = world(p, an.head.at(sd * (0.75F + rnd.nextFloat() * 0.2F), 8.0F + rnd.nextFloat() * 0.3F, 0.35F));
				DokuFx.Spr sm = DokuFx.spr(at.x, at.y, at.z, DokuFx.S_SMOKE, 0.35F, (roarStart ? 2.0F : 0.9F) + rnd.nextFloat() * 0.4F, PAL.smokeA(),
						PAL.smokeB(), 36 + rnd.nextInt(14));
				Vec3 side = world(p, sd, 0, 0).subtract(p.position()).normalize();
				double sp = roarStart ? 0.15 : 0.035;
				sm.vx = side.x * sp + (rnd.nextDouble() - 0.5) * 0.02;
				sm.vy = 0.06 + rnd.nextDouble() * 0.03;
				sm.vz = side.z * sp + (rnd.nextDouble() - 0.5) * 0.02;
				sm.alpha = 0.4F;
			}
			// venin qui coule des mains et des ailes (pas quand son propre joueur ne les voit pas : vue de dos, 1re personne)
			if (!clutter || d.firstPerson()) {
				continue;
			}
			if (rnd.nextFloat() < 0.8F) {
				DokuFx.drop(handWorld(p, an, sd < 0 ? 0 : 1).add((rnd.nextDouble() - 0.5) * 1.4, 0, (rnd.nextDouble() - 0.5) * 1.4), PAL,
						0.09F + rnd.nextFloat() * 0.06F, 0, -0.03, 0);
			}
			if (rnd.nextFloat() < 0.15F) {
				DokuFx.drop(world(p, sd * (4.0 + rnd.nextFloat() * 3.0), 8.0, -3.6), PAL, 0.08F, 0, -0.03, 0);
			}
		}
		for (int i = 0; i < 2; i++) {
			if (clutter && rnd.nextFloat() < 0.6F) {
				DokuFx.drop(world(p, (rnd.nextFloat() - 0.5F) * 3.0, 4.2, -0.4), PAL, 0.1F, 0, -0.02, 0);
			}
		}
		if (clutter && rnd.nextFloat() < 0.5F) {
			// le crâne fond : gouttes qui tombent de la mâchoire
			DokuFx.drop(world(p, an.jawX.at((rnd.nextFloat() - 0.5F) * 0.7F, 7.3F, 0.3F)), PAL, 0.08F, 0, -0.02, 0);
		}
		// aura rouge : lueurs et brume cramoisie qui montent autour du corps
		if (clutter && rnd.nextFloat() < 0.6F) {
			Vec3 at = world(p, (rnd.nextFloat() - 0.5F) * 8.0, 1.0 + rnd.nextFloat() * 9.0, -1.8 + (rnd.nextFloat() - 0.5F) * 3.0);
			DokuFx.Spr g = DokuFx.spr(at.x, at.y, at.z, DokuFx.S_GLOW, 0.3F, 0.08F, 0xFF4050, 0xFF8090, 30 + rnd.nextInt(20));
			g.vy = 0.03;
		}
		if (rnd.nextFloat() < 0.3F) {
			Vec3 at = world(p, (rnd.nextFloat() - 0.5F) * 6.0, 0.4, -2.2 + (rnd.nextFloat() - 0.5F) * 3.5);
			DokuFx.Spr h = DokuFx.spr(at.x, at.y, at.z, DokuFx.S_SMOKE, 1.0F, 2.8F, 0xC07898, 0x6A2048, 50);
			h.vy = 0.02;
			h.alpha = 0.2F;
		}
		// la flaque bouillonne : bulles qui crèvent, petites éclaboussures
		float pr = poolRadius(d);
		if (p.onGround()) {
			for (int i = 0; i < 4; i++) {
				if (rnd.nextFloat() < 0.7F) {
					double ang = rnd.nextDouble() * Math.PI * 2, dd = 0.4 + rnd.nextDouble() * Math.max(0.5, pr * 0.9);
					DokuFx.Spr b = DokuFx.spr(p.getX() + Math.cos(ang) * dd, p.getY() + 0.12, p.getZ() + Math.sin(ang) * dd, DokuFx.S_BUBBLE, 0.05F,
							0.18F + rnd.nextFloat() * 0.22F, DokuMesh.mix(PAL.mid(), PAL.light(), 0.3F), PAL.rim(), 12 + rnd.nextInt(10));
					b.drag = 1.0F;
				}
			}
			if (clutter && rnd.nextFloat() < 0.09F) {
				double ang = rnd.nextDouble() * Math.PI * 2, dd = 1.0 + rnd.nextDouble() * Math.max(0.5, pr * 0.8);
				DokuFx.splash(now, p.getId(), new Vec3(p.getX() + Math.cos(ang) * dd, p.getY() + 0.1, p.getZ() + Math.sin(ang) * dd), 0.35F, PAL);
			}
		}
		// fumée rose qui s'enroule autour du bas de la robe en montant (comme dans l'anime)
		if (clutter && rnd.nextFloat() < 0.7F) {
			double ang = rnd.nextDouble() * Math.PI * 2;
			float r = 3.0F + rnd.nextFloat() * 1.2F;
			Vec3 at = world(p, Math.sin(ang) * r, 0.3 + rnd.nextFloat() * 1.5, -2.0 + Math.cos(ang) * r * 0.8);
			Vec3 c = world(p, 0, 0, -2.0);
			// vitesse tangente (tourbillon) + montée
			double tx = -(at.z - c.z), tz = at.x - c.x, tl = Math.sqrt(tx * tx + tz * tz) + 1.0E-6;
			DokuFx.Spr sm = DokuFx.spr(at.x, at.y, at.z, DokuFx.S_SMOKE, 0.6F, 1.6F + rnd.nextFloat() * 0.9F, PAL.smokeA(), PAL.smokeB(), 50 + rnd.nextInt(20));
			sm.vx = tx / tl * 0.05;
			sm.vy = 0.035 + rnd.nextDouble() * 0.02;
			sm.vz = tz / tl * 0.05;
			sm.alpha = 0.32F;
		}
		// de vraies gouttes se détachent du bout des coulures et tombent (bouts relevés dans le dernier maillage)
		Slot sl = SLOTS.get(p.getId());
		VenomBody.Mesh mesh = sl == null ? null : sl.front;
		if (clutter && mesh != null && mesh.tipCount > 0) {
			for (int i = 0; i < 3; i++) {
				if (rnd.nextFloat() < 0.7F) {
					int k = rnd.nextInt(mesh.tipCount);
					Vec3 at = world(p, mesh.tips[k * 3], mesh.tips[k * 3 + 1], mesh.tips[k * 3 + 2]);
					DokuFx.drop(at, PAL, 0.1F + rnd.nextFloat() * 0.07F, 0, -0.06, 0);
				}
			}
		}
		// impacts : éclaboussure de venin là où frappe la main (coups de poing), ou les deux mains (Hydra)
		int pt = (int) d.poseT();
		if (d.pose() == DokuAbilities.POSE_THROW) {
			for (int i = 0; i < PUNCH_HIT.length; i++) {
				if (pt == PUNCH_HIT[i]) {
					DokuFx.splash(now, p.getId(), handWorld(p, an, i == 1 ? 0 : 1), 0.9F, PAL);
				}
			}
		} else if (d.pose() == DokuAbilities.POSE_HYDRA_GO && pt == SLAM_HIT) {
			for (int k2 = 0; k2 < 2; k2++) {
				DokuFx.splash(now, p.getId(), handWorld(p, an, k2), 1.4F, PAL);
			}
			DokuFx.shake(p.position(), 2.5F);
		}
		if (now - s.demonStart == 12) {
			DokuFx.shake(p.position(), 2.0F);
		}
	}
}
