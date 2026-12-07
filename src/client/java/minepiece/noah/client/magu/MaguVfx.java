package minepiece.noah.client.magu;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.ability.magu.MaguSoundEvents;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Grands effets volumiques du Magu Magu no Mi, tous côté client et purement décoratifs (aucune entité, aucun bloc) :
 *  - DÔME incandescent qui s'étend à l'impact (coque lumineuse, plus vive sur sa silhouette) ;
 *  - JET d'éruption : colonne de lave qui jaillit du sol (impacts du Ryusei Kazan, départ du Dai Funka) ;
 *  - TRAÎNÉE de lave en ruban derrière les projectiles (cœur jaune, bords orange, queue rouge qui s'éteint) ;
 *  - IMAGES RÉMANENTES du Meigo (modèles 3D translucides qui s'effacent le long de la ruée) ;
 *  - MÉTÉORES visuels du Ryusei Kazan, en plus des projectiles de dégâts du serveur (pluie plus dense) ;
 *  - impacts complets en phases (éclair, dôme, projection, arcs de magma, colonne de fumée, onde au sol, roches).
 * Rendu additif sans texture (RenderTypes.lightning : la lueur s'ajoute, jamais de halo sombre). Niveau de détail par
 * la distance (MagmaParticles.lod) ; tout est plafonné.
 */
final class MaguVfx {
	static final int FIST = 0, HOUND = 1, METEOR = 2, MEIGO = 3;

	static final class Dome {
		Vec3 pos;
		float r, heat;
		int age, life;
	}

	static final class Jet {
		Vec3 pos;
		float r, h;
		int age, life, seed;
	}

	static final class Trail {
		final ArrayDeque<Vec3> pts = new ArrayDeque<>();
		float width;
		int max, fade = -1;
	}

	static final class Ghost {
		String model;
		Vec3 pos;
		Quaternionf rot;
		float scale, clench;
		int age, life;
	}

	static final class VMeteor {
		Vec3 sky, ground, pos, prev;
		float scale;
		int delay, fall, age, id;
		boolean fist;
	}

	private static final List<Dome> DOMES = new ArrayList<>();
	private static final List<Jet> JETS = new ArrayList<>();
	private static final Map<Integer, Trail> TRAILS = new HashMap<>();
	private static final List<Ghost> GHOSTS = new ArrayList<>();
	private static final List<VMeteor> METEORS = new ArrayList<>();
	private static final RandomSource RND = MagmaParticles.rnd();
	private static int nextId = -1000;

	private MaguVfx() {}

	static void clear() {
		DOMES.clear();
		JETS.clear();
		TRAILS.clear();
		GHOSTS.clear();
		METEORS.clear();
	}

	// ------------------------------------------------------------------ émetteurs

	static void dome(Vec3 pos, float r, int life, float heat) {
		if (DOMES.size() > 24) DOMES.remove(0);
		Dome d = new Dome();
		d.pos = pos;
		d.r = r;
		d.life = life;
		d.heat = heat;
		DOMES.add(d);
	}

	static void jet(Vec3 pos, float r, float h, int life) {
		if (JETS.size() > 24) JETS.remove(0);
		Jet j = new Jet();
		j.pos = pos;
		j.r = r;
		j.h = h;
		j.life = life;
		j.seed = RND.nextInt(1000);
		JETS.add(j);
	}

	/** Un point de traînée par tick (le plus récent en tête). */
	static void trail(int id, Vec3 p, float width, int max) {
		Trail t = TRAILS.computeIfAbsent(id, k -> new Trail());
		t.width = width;
		t.max = max;
		t.fade = -1;
		t.pts.addFirst(p);
		while (t.pts.size() > max) t.pts.removeLast();
	}

	/** Le projectile a disparu : la traînée se résorbe depuis la queue. */
	static void trailEnd(int id) {
		Trail t = TRAILS.get(id);
		if (t != null && t.fade < 0) t.fade = 0;
	}

	static void ghost(String model, Vec3 pos, Quaternionf rot, float scale, float clench, int life) {
		if (GHOSTS.size() > 16) GHOSTS.remove(0);
		Ghost g = new Ghost();
		g.model = model;
		g.pos = pos;
		g.rot = rot;
		g.scale = scale;
		g.clench = clench;
		g.life = life;
		GHOSTS.add(g);
	}

	/**
	 * Météores visuels du Ryusei Kazan : ils tombent du plafond de nuages sur toute la zone, en décalé, entre les vrais
	 * projectiles (ceux du serveur font les dégâts). Une moitié sont des poings de magma, l'autre des rochers en fusion.
	 */
	static void shower(ClientLevel level, Vec3 center, float radius, float apex, int count, int start, int span) {
		for (int i = 0; i < count; i++) {
			double a = RND.nextFloat() * Math.PI * 2, d = (0.25 + 0.75 * Math.sqrt(RND.nextFloat())) * radius * 1.05;
			Vec3 flat = new Vec3(center.x + Math.cos(a) * d, center.y + 4, center.z + Math.sin(a) * d);
			Vec3 g = MaguFx.ground(level, flat, 14);
			if (g == null) g = new Vec3(flat.x, center.y, flat.z);
			VMeteor m = new VMeteor();
			m.ground = g;
			double side = RND.nextFloat() * Math.PI * 2;
			m.sky = g.add(Math.cos(side) * 7, apex + 6 + RND.nextFloat() * 8, Math.sin(side) * 7);
			m.pos = m.prev = m.sky;
			m.delay = start + Math.round((float) i / Math.max(1, count - 1) * span) + RND.nextInt(6);
			m.fall = 16 + RND.nextInt(8);
			m.scale = 0.8F + RND.nextFloat() * 0.6F;
			m.fist = i % 2 == 0;
			m.id = nextId--;
			METEORS.add(m);
		}
	}

	// ------------------------------------------------------------------ impacts en phases

	/**
	 * Impact volcanique complet : 1 éclair, 2 (le modèle se fissure : MaguFx.wreck), 3 dôme incandescent, 4 projection
	 * massive et arcs de magma, 5 colonne de fumée noire, 6 onde de choc au sol (anneaux + fumée qui roule), 7 roches,
	 * brûlure fissurée (les flaques viennent du serveur ou de MaguFx.addPuddle).
	 */
	static void impact(ClientLevel level, Vec3 at, Vec3 normal, float radius, int kind) {
		float k = MagmaParticles.lod(at.x, at.y, at.z);
		Vec3 g = MaguFx.ground(level, at, 3.0);
		boolean onGround = g != null && at.y - g.y < 2.6;
		Vec3 base = onGround ? g : at;
		Vec3 n = normal.lengthSqr() > 1.0E-6 ? normal.normalize() : new Vec3(0, 1, 0);
		float s = radius / 2.0F;
		// 1 éclair
		MagmaParticles.flash(at.x, at.y, at.z, 4.2F * s, 4);
		MagmaParticles.flash(at.x, at.y + 0.5, at.z, 2.2F * s, 7);
		// 3 dôme
		dome(base.add(0, 0.05, 0), radius * (kind == METEOR ? 1.25F : 1.6F), kind == METEOR ? 13 : 16, kind == HOUND ? 1.1F : 1.3F);
		if (kind == METEOR) {
			jet(base, 0.55F * s + 0.35F, 5.5F + 3.5F * s, 18);
		}
		// 4 projection massive : gouttes rapides en éventail et arcs de magma
		Vec3 up = onGround ? new Vec3(n.x * 0.4, 1, n.z * 0.4) : n;
		MagmaParticles.burst(at.x, at.y, at.z, s * 1.2F, (float) up.x, (float) up.y + 0.4F, (float) up.z, true);
		int arcs = Math.round((kind == METEOR ? 14 : 22) * s * k);
		for (int i = 0; i < arcs; i++) {
			Vector3f d = MagmaParticles.hemi((float) up.x, (float) up.y, (float) up.z, 0.25F);
			float sp = (0.55F + RND.nextFloat() * 0.5F) * (0.8F + 0.25F * s);
			MagmaParticles.droplet(at.x, at.y + 0.3, at.z, d.x * sp, d.y * sp + 0.35F, d.z * sp, 0.22F + RND.nextFloat() * 0.2F);
		}
		int streaks = Math.round(10 * s * k);
		for (int i = 0; i < streaks; i++) {
			Vector3f d = MagmaParticles.hemi((float) up.x, (float) up.y, (float) up.z, 0.1F);
			MagmaParticles.streak(at.x, at.y + 0.3, at.z, d.x * 2.2, d.y * 2.2, d.z * 2.2, 3.0F + RND.nextFloat() * 3.0F * s, 0.08F + 0.04F * s, 5);
		}
		// 5 colonne de fumée noire : pied large, panache qui monte vite et s'étale
		MagmaParticles.column(base.x, base.y, base.z, s * 1.8F);
		int plume = Math.round((6 + 5 * s) * k);
		for (int i = 0; i < plume; i++) {
			float h = RND.nextFloat();
			MagmaParticles.smoke(base.x + (RND.nextFloat() - 0.5F) * s, base.y + 0.5 + h * 2.5 * s, base.z + (RND.nextFloat() - 0.5F) * s,
					(RND.nextFloat() - 0.5F) * 0.06F, 0.18F + RND.nextFloat() * 0.16F, (RND.nextFloat() - 0.5F) * 0.06F, (1.0F + RND.nextFloat() * 0.8F) * s,
					50 + RND.nextInt(30));
		}
		// 6 onde de choc : anneau d'air comprimé (pâle, rapide), anneau de feu, fumée qui roule au ras du sol
		if (onGround) {
			MagmaParticles.shockwave(g.x, g.y + 0.06, g.z, radius * 3.2F, 9, 0, 1, 0, 0xFFF0D0);
			MagmaParticles.shockwave(g.x, g.y + 0.05, g.z, radius * 2.4F, 14, 0, 1, 0, MagmaParticles.ORANGE);
			MagmaParticles.shockwave(g.x, g.y + 0.04, g.z, radius * 1.4F, 10, 0, 1, 0, MagmaParticles.GOLD);
			groundRing(g, radius, k);
			// brûlure fissurée, plus large que la zone
			MagmaParticles.P b = MagmaParticles.decal(MagmaParticles.BURN, g.x, g.y + 0.01, g.z, radius * 1.45F, 220 + RND.nextInt(80), 0, 1, 0);
			if (b != null) b.rot = RND.nextFloat() * 6.28F;
		} else {
			MagmaParticles.shockwave(at.x, at.y, at.z, radius * 2.6F, 10, (float) n.x, (float) n.y, (float) n.z, 0xFFF0D0);
			MagmaParticles.shockwave(at.x, at.y, at.z, radius * 2.0F, 12, (float) n.x, (float) n.y, (float) n.z, MagmaParticles.ORANGE);
		}
		// 7 roches incandescentes
		int rocks = Math.round((kind == METEOR ? 4 : 7) * Math.min(1.6F, s) * k);
		for (int i = 0; i < rocks; i++) {
			Vector3f d = MagmaParticles.hemi((float) up.x, (float) up.y, (float) up.z, 0.3F);
			float sp = 0.35F + RND.nextFloat() * 0.45F;
			MagmaParticles.rock(at.x, at.y + 0.4, at.z, d.x * sp, d.y * sp + 0.3F, d.z * sp, 0.7F + RND.nextFloat() * 0.9F);
		}
		for (int i = 0; i < 5; i++) {
			MagmaParticles.heat(at.x + (RND.nextFloat() - 0.5F) * radius * 1.4F, at.y + RND.nextFloat() * 1.5F, at.z + (RND.nextFloat() - 0.5F) * radius * 1.4F,
					radius * 0.6F);
		}
	}

	/** Fumée qui roule au ras du sol depuis l'impact (onde de choc de poussière et de cendre). */
	static void groundRing(Vec3 g, float radius, float k) {
		int n = Math.round(22 * k) + 4;
		for (int i = 0; i < n; i++) {
			double a = i * Math.PI * 2 / n + RND.nextFloat() * 0.2;
			float sp = 0.32F + RND.nextFloat() * 0.18F + radius * 0.04F;
			MagmaParticles.smoke(g.x + Math.cos(a) * 0.6, g.y + 0.35, g.z + Math.sin(a) * 0.6, Math.cos(a) * sp, 0.01, Math.sin(a) * sp,
					0.7F + RND.nextFloat() * 0.5F + radius * 0.12F, 26 + RND.nextInt(14));
		}
	}

	/** Départ du Dai Funka : éruption volcanique derrière le poing (jet vers l'arrière, gerbe, panache noir, anneaux). */
	static void eruption(ClientLevel level, Vec3 at, Vec3 d, float s) {
		float k = MagmaParticles.lod(at.x, at.y, at.z);
		Vec3 back = at.subtract(d.scale(1.2 * s));
		MagmaParticles.flash(back.x, back.y, back.z, 3.0F * s, 5);
		int n = Math.round(34 * s * k);
		for (int i = 0; i < n; i++) {
			Vector3f r = MagmaParticles.hemi((float) -d.x, (float) -d.y + 0.55F, (float) -d.z, 0.3F);
			float sp = 0.3F + RND.nextFloat() * 0.5F;
			MagmaParticles.droplet(back.x, back.y, back.z, r.x * sp, r.y * sp + 0.15F, r.z * sp, 0.14F + RND.nextFloat() * 0.18F);
		}
		for (int i = 0; i < Math.round(10 * s * k); i++) {
			Vector3f r = MagmaParticles.hemi((float) -d.x, (float) -d.y + 0.3F, (float) -d.z, 0.2F);
			MagmaParticles.streak(back.x, back.y, back.z, r.x * 2, r.y * 2, r.z * 2, 2.5F + RND.nextFloat() * 2.5F, 0.07F, 5);
		}
		for (int i = 0; i < Math.round(8 * s * k) + 2; i++) {
			Vector3f r = MagmaParticles.hemi((float) -d.x, (float) -d.y + 0.8F, (float) -d.z, 0.2F);
			float sp = 0.06F + RND.nextFloat() * 0.12F;
			MagmaParticles.smoke(back.x + r.x, back.y + r.y * 0.5, back.z + r.z, r.x * sp, 0.05 + RND.nextFloat() * 0.08, r.z * sp,
					(0.9F + RND.nextFloat() * 0.7F) * s, 40 + RND.nextInt(24));
		}
		for (int i = 0; i < 3; i++) {
			MagmaParticles.rock(back.x, back.y, back.z, -d.x * 0.3 + (RND.nextFloat() - 0.5F) * 0.3, 0.3 + RND.nextFloat() * 0.2,
					-d.z * 0.3 + (RND.nextFloat() - 0.5F) * 0.3, 0.5F + RND.nextFloat() * 0.5F);
		}
		// souffle : deux anneaux d'air comprimé autour du bras, dans l'axe du tir
		MagmaParticles.shockwave(at.x, at.y, at.z, 3.6F * s, 8, (float) d.x, (float) d.y, (float) d.z, 0xFFF0D0);
		MagmaParticles.shockwave(at.x + d.x, at.y + d.y, at.z + d.z, 2.6F * s, 6, (float) d.x, (float) d.y, (float) d.z, MagmaParticles.GOLD);
		Vec3 g = MaguFx.ground(level, at, 2.5);
		if (g != null) {
			MagmaParticles.shockwave(g.x, g.y + 0.05, g.z, 3.4F * s, 10, 0, 1, 0, MagmaParticles.ORANGE);
			groundRing(g, 1.4F * s, k * 0.7F);
		}
	}

	// ------------------------------------------------------------------ tick

	static void tick(ClientLevel level) {
		DOMES.removeIf(d -> ++d.age > d.life);
		JETS.removeIf(j -> {
			j.age++;
			// la colonne crache des gouttes et des braises en montant, et fume à sa base
			if (j.age < j.life * 0.6F && RND.nextFloat() < MagmaParticles.lod(j.pos.x, j.pos.y, j.pos.z)) {
				float h = j.h * MaguAnim.sm(j.age / 5.0F);
				double y = j.pos.y + RND.nextFloat() * h;
				MagmaParticles.droplet(j.pos.x + (RND.nextFloat() - 0.5F) * j.r, y, j.pos.z + (RND.nextFloat() - 0.5F) * j.r, (RND.nextFloat() - 0.5F) * 0.25F,
						0.25F + RND.nextFloat() * 0.3F, (RND.nextFloat() - 0.5F) * 0.25F, 0.14F + RND.nextFloat() * 0.12F);
				MagmaParticles.ember(j.pos.x, y, j.pos.z, (RND.nextFloat() - 0.5F) * 0.2F, 0.2F + RND.nextFloat() * 0.2F, (RND.nextFloat() - 0.5F) * 0.2F);
			}
			return j.age > j.life;
		});
		TRAILS.values().removeIf(t -> {
			if (t.fade < 0) return false;
			t.fade++;
			if (!t.pts.isEmpty()) t.pts.removeLast();
			if (!t.pts.isEmpty()) t.pts.removeLast();
			return t.pts.size() < 2;
		});
		GHOSTS.removeIf(g -> ++g.age > g.life);
		for (Iterator<VMeteor> it = METEORS.iterator(); it.hasNext();) {
			VMeteor m = it.next();
			m.age++;
			if (m.age < m.delay) continue;
			float k = Math.min(1.0F, (m.age - m.delay) / (float) m.fall);
			m.prev = m.pos;
			m.pos = m.sky.lerp(m.ground, k * k * 0.6F + k * 0.4F);   // accélère en tombant
			Vec3 v = m.pos.subtract(m.prev);
			float lod = MagmaParticles.lod(m.pos.x, m.pos.y, m.pos.z);
			trail(m.id, m.pos, 0.9F * m.scale, 12);
			if (RND.nextFloat() < lod) {
				MagmaParticles.smoke(m.pos.x - v.x, m.pos.y - v.y, m.pos.z - v.z, 0, 0.02, 0, (0.9F + RND.nextFloat() * 0.6F) * m.scale, 36 + RND.nextInt(16));
			}
			if (RND.nextFloat() < lod) {
				MagmaParticles.ember(m.pos.x, m.pos.y, m.pos.z, -v.x * 0.1 + (RND.nextFloat() - 0.5F) * 0.15F, -v.y * 0.1, -v.z * 0.1 + (RND.nextFloat() - 0.5F) * 0.15F);
			}
			if (k >= 1.0F) {
				trailEnd(m.id);
				impact(level, m.ground, new Vec3(0, 1, 0), 2.6F * m.scale, METEOR);
				MaguFx.addPuddle(m.ground, 1.6F + 0.8F * m.scale, 260 + RND.nextInt(120), true);
				MaguFx.shakeAt(m.ground, 7, 3, 26);
				// son local (ce météore n'existe que chez ce client)
				level.playLocalSound(m.ground.x, m.ground.y, m.ground.z, MaguSoundEvents.METEOR_IMPACT, SoundSource.PLAYERS, 3.0F,
						0.85F + RND.nextFloat() * 0.25F, false);
				it.remove();
			} else if (m.age == m.delay) {
				level.playLocalSound(m.pos.x, m.pos.y, m.pos.z, MaguSoundEvents.METEOR_WHISTLE, SoundSource.PLAYERS, 2.0F, 0.8F + RND.nextFloat() * 0.3F, false);
			}
		}
	}

	// ------------------------------------------------------------------ rendu

	static void render(MagmaParticles.View v) {
		PoseStack ps = v.ps;
		float pt = v.partial;
		// modèles : météores visuels, images rémanentes
		for (VMeteor m : METEORS) {
			if (m.age < m.delay) continue;
			Vec3 p = m.prev.lerp(m.pos, pt);
			if (p.distanceToSqr(v.cam) > 180 * 180) continue;
			Vec3 d = m.pos.subtract(m.prev);
			ps.pushPose();
			ps.translate(p.x - v.cam.x, p.y - v.cam.y, p.z - v.cam.z);
			ps.rotate(MaguFx.facing(d.lengthSqr() > 1.0E-6 ? d : new Vec3(0, -1, 0)));
			float t = m.age + pt;
			ps.rotate(com.mojang.math.Axis.ZP.rotationDegrees(t * 9.0F));
			MaguModel mdl = MaguModel.get(m.fist ? MaguModel.FIST : MaguModel.METEOR);
			float sc = m.fist ? 0.8F * m.scale : 2.2F * m.scale;
			ps.scale(sc, sc, sc);
			MaguModel.Pose pose = m.fist ? mdl.pose().hide("drips").hidePrefix("frag").anim("idle", v.time, 1.0F) : mdl.pose().anim("spin", v.time + m.id * 0.1F, 1.0F);
			mdl.draw(ps, v.col, pose, 0xF000F0, 0xFFFFFFFF, 1.6F, v.time);
			ps.popPose();
		}
		for (Ghost g : GHOSTS) {
			float k = (g.age + pt) / g.life;
			float a = 0.42F * (1.0F - k);
			if (a < 0.02F) continue;
			ps.pushPose();
			ps.translate(g.pos.x - v.cam.x, g.pos.y - v.cam.y, g.pos.z - v.cam.z);
			ps.rotate(g.rot);
			ps.scale(g.scale, g.scale, g.scale);
			MaguModel mdl = MaguModel.get(g.model);
			MaguModel.Pose pose = mdl.pose().anim("clench", g.clench * 0.15F, 1.0F);
			// silhouette sombre et fumeuse, à peine visible, et ses fissures qui brillent encore (pas une copie brune du bras)
			mdl.drawDiffuse(ps, v.col, pose, 0xF000F0, Math.round(a * 0.45F * 255) << 24 | 0x7A2A18);
			mdl.drawGlow(ps, v.col, pose, 1.8F * (1.0F - k), v.time, Math.min(1.0F, a * 2.2F));
			ps.popPose();
		}
		if (DOMES.isEmpty() && JETS.isEmpty() && TRAILS.isEmpty()) {
			return;
		}
		v.col.submitCustomGeometry(ps, RenderTypes.lightning(), (pose, vc) -> {
			for (Jet j : JETS) {
				jet(vc, pose, v, j, pt);
			}
			for (Trail t : TRAILS.values()) {
				ribbon(vc, pose, v, t, 0.8F, 0.42F, MagmaParticles.RED, MagmaParticles.DARK);
				ribbon(vc, pose, v, t, 0.26F, 0.75F, MagmaParticles.GOLD, MagmaParticles.RED);
			}
			// dômes en dernier : leur coque écrit la profondeur et cacherait les jets et traînées qu'elle contient
			for (Dome d : DOMES) {
				dome(vc, pose, v, d, pt);
			}
		});
	}

	/** Coque hémisphérique : plus lumineuse sur sa silhouette (bord vu de côté), vibrante, du blanc au rouge en s'étendant. */
	private static void dome(VertexConsumer vc, PoseStack.Pose pose, MagmaParticles.View v, Dome d, float pt) {
		float k = Math.min(1.0F, (d.age + pt) / d.life);
		float grow = 1.0F - (1.0F - k) * (1.0F - k) * (1.0F - k);
		float r = d.r * (0.12F + 0.88F * grow);
		float a = d.heat * (1.0F - MaguAnim.sm((k - 0.1F) / 0.9F));
		if (a <= 0.01F) return;
		int col = k < 0.25F ? MagmaParticles.lerpColor(MagmaParticles.WHITE_HOT, MagmaParticles.GOLD, k / 0.25F)
				: MagmaParticles.lerpColor(MagmaParticles.GOLD, MagmaParticles.RED, (k - 0.25F) / 0.75F);
		float cx = (float) (d.pos.x - v.cam.x), cy = (float) (d.pos.y - v.cam.y), cz = (float) (d.pos.z - v.cam.z);
		int lat = 7, lon = r > 4 ? 32 : 22;
		float wob = v.time * 14.0F;
		for (int j = 0; j < lat; j++) {
			float p0 = j * Mth.HALF_PI / lat, p1 = (j + 1) * Mth.HALF_PI / lat;
			for (int i = 0; i < lon; i++) {
				float t0 = i * Mth.TWO_PI / lon, t1 = (i + 1) * Mth.TWO_PI / lon;
				domeVertex(vc, pose, cx, cy, cz, r, p0, t0, a, col, wob);
				domeVertex(vc, pose, cx, cy, cz, r, p0, t1, a, col, wob);
				domeVertex(vc, pose, cx, cy, cz, r, p1, t1, a, col, wob);
				domeVertex(vc, pose, cx, cy, cz, r, p1, t0, a, col, wob);
				domeVertex(vc, pose, cx, cy, cz, r, p1, t0, a, col, wob);
				domeVertex(vc, pose, cx, cy, cz, r, p1, t1, a, col, wob);
				domeVertex(vc, pose, cx, cy, cz, r, p0, t1, a, col, wob);
				domeVertex(vc, pose, cx, cy, cz, r, p0, t0, a, col, wob);
			}
		}
		// cœur aveuglant au début
		if (k < 0.45F) {
			float ri = r * 0.55F, ai = a * (1.0F - k / 0.45F);
			for (int j = 0; j < 5; j++) {
				float p0 = j * Mth.HALF_PI / 5, p1 = (j + 1) * Mth.HALF_PI / 5;
				for (int i = 0; i < 16; i++) {
					float t0 = i * Mth.TWO_PI / 16, t1 = (i + 1) * Mth.TWO_PI / 16;
					domeVertex(vc, pose, cx, cy, cz, ri, p0, t0, ai, MagmaParticles.WHITE_HOT, wob);
					domeVertex(vc, pose, cx, cy, cz, ri, p0, t1, ai, MagmaParticles.WHITE_HOT, wob);
					domeVertex(vc, pose, cx, cy, cz, ri, p1, t1, ai, MagmaParticles.WHITE_HOT, wob);
					domeVertex(vc, pose, cx, cy, cz, ri, p1, t0, ai, MagmaParticles.WHITE_HOT, wob);
				}
			}
		}
	}

	private static void domeVertex(VertexConsumer vc, PoseStack.Pose pose, float cx, float cy, float cz, float r, float phi, float th, float a, int col,
			float wob) {
		float nx = Mth.cos(phi) * Mth.cos(th), ny = Mth.sin(phi), nz = Mth.cos(phi) * Mth.sin(th);
		float rr = r * (1.0F + 0.04F * Mth.sin(th * 7.0F + wob) * Mth.cos(phi));
		float x = cx + nx * rr, y = cy + ny * rr, z = cz + nz * rr;
		float l = Mth.sqrt(x * x + y * y + z * z);
		float facing = l < 1.0E-4F ? 0 : Math.abs((x * nx + y * ny + z * nz) / l);
		float rim = 1.0F - facing;
		float alpha = a * (0.12F + 0.88F * rim * rim) * (0.8F + 0.2F * Mth.sin(phi * 9.0F + th * 4.0F + wob));
		vc.addVertex(pose, x, y, z).setColor(MagmaParticles.argb(Mth.clamp(alpha, 0, 1), col));
	}

	/** Colonne d'éruption : s'évase en montant, blanche à la base, rouge et transparente au sommet, flamboie. */
	private static void jet(VertexConsumer vc, PoseStack.Pose pose, MagmaParticles.View v, Jet j, float pt) {
		float t = j.age + pt, k = t / j.life;
		float h = j.h * MaguAnim.sm(t / 4.0F) * (1.0F + 0.15F * k);
		float a = 1.0F - MaguAnim.sm((k - 0.35F) / 0.65F);
		if (a <= 0.01F || h < 0.05F) return;
		float cx = (float) (j.pos.x - v.cam.x), cy = (float) (j.pos.y - v.cam.y), cz = (float) (j.pos.z - v.cam.z);
		int sides = 14, segs = 8;
		for (int layer = 0; layer < 2; layer++) {
			float rw = layer == 0 ? 1.0F : 0.45F;
			float la = layer == 0 ? 0.55F : 0.95F;
			for (int s = 0; s < segs; s++) {
				float y0 = (float) s / segs, y1 = (float) (s + 1) / segs;
				float r0 = j.r * rw * (1.0F + 0.9F * y0) * (1.0F - 0.35F * k), r1 = j.r * rw * (1.0F + 0.9F * y1) * (1.0F - 0.35F * k);
				int c0 = jetColor(y0, layer), c1 = jetColor(y1, layer);
				float a0 = a * la * (1.0F - y0) * (0.75F + 0.25F * Mth.sin(t * 2.3F + y0 * 9 + j.seed)), a1 = a * la * (1.0F - y1) * (0.75F + 0.25F * Mth.sin(
						t * 2.3F + y1 * 9 + j.seed));
				for (int i = 0; i < sides; i++) {
					float t0 = i * Mth.TWO_PI / sides + t * 0.2F, t1 = (i + 1) * Mth.TWO_PI / sides + t * 0.2F;
					float[] p00 = {cx + Mth.cos(t0) * r0, cy + y0 * h, cz + Mth.sin(t0) * r0}, p01 = {cx + Mth.cos(t1) * r0, cy + y0 * h, cz + Mth.sin(t1) * r0};
					float[] p11 = {cx + Mth.cos(t1) * r1, cy + y1 * h, cz + Mth.sin(t1) * r1}, p10 = {cx + Mth.cos(t0) * r1, cy + y1 * h, cz + Mth.sin(t0) * r1};
					quad2(vc, pose, p00, p01, p11, p10, MagmaParticles.argb(a0, c0), MagmaParticles.argb(a0, c0), MagmaParticles.argb(a1, c1),
							MagmaParticles.argb(a1, c1));
				}
			}
		}
	}

	private static int jetColor(float y, int layer) {
		if (layer == 1) return y < 0.5F ? MagmaParticles.lerpColor(MagmaParticles.WHITE_HOT, MagmaParticles.GOLD, y * 2) : MagmaParticles.GOLD;
		return y < 0.4F ? MagmaParticles.lerpColor(MagmaParticles.GOLD, MagmaParticles.ORANGE, y / 0.4F)
				: MagmaParticles.lerpColor(MagmaParticles.ORANGE, MagmaParticles.RED, (y - 0.4F) / 0.6F);
	}

	/** Ruban face caméra le long des points d'une traînée : large et chaud près du projectile, mince et rouge au bout. */
	private static void ribbon(VertexConsumer vc, PoseStack.Pose pose, MagmaParticles.View v, Trail t, float wk, float ak, int head, int tail) {
		int n = t.pts.size();
		if (n < 2) return;
		Vec3[] p = t.pts.toArray(new Vec3[0]);
		float fade = t.fade < 0 ? 1.0F : Math.max(0.0F, 1.0F - t.fade / 6.0F);
		Vector3f prevL = null, prevR = null, prevM = null;
		int prevC = 0, prevE = 0;
		for (int i = 0; i < n; i++) {
			float u = (float) i / (t.max - 1);
			Vec3 a = p[i], b = i + 1 < n ? p[i + 1] : p[i].add(p[i].subtract(p[i - 1]));
			float x = (float) (a.x - v.cam.x), y = (float) (a.y - v.cam.y), z = (float) (a.z - v.cam.z);
			Vector3f dir = new Vector3f((float) (b.x - a.x), (float) (b.y - a.y), (float) (b.z - a.z));
			if (dir.lengthSquared() < 1.0E-6F) dir.set(0, 1, 0);
			Vector3f side = dir.normalize().cross(new Vector3f(x, y, z).normalize());
			if (side.lengthSquared() < 1.0E-6F) side.set(v.right);
			float w = t.width * wk * (float) Math.pow(Math.max(0.0F, 1.0F - u), 0.7) * (0.6F + 0.4F * Math.min(1.0F, i / 2.0F + 0.5F));
			side.normalize().mul(w);
			Vector3f l = new Vector3f(x, y, z).sub(side), r = new Vector3f(x, y, z).add(side);
			float al = ak * fade * (float) Math.pow(Math.max(0.0F, 1.0F - u), 1.3);
			int rgb = MagmaParticles.lerpColor(head, tail, u);
			int c = MagmaParticles.argb(al, rgb), e = MagmaParticles.argb(0.0F, rgb);
			Vector3f m = new Vector3f(x, y, z);
			if (prevL != null) {
				// deux demi-bandes : opaques au centre, transparentes au bord (traînée de chaleur floue, pas une plaque)
				quad2(vc, pose, new float[] {prevL.x, prevL.y, prevL.z}, new float[] {prevM.x, prevM.y, prevM.z}, new float[] {m.x, m.y, m.z},
						new float[] {l.x, l.y, l.z}, prevE, prevC, c, e);
				quad2(vc, pose, new float[] {prevM.x, prevM.y, prevM.z}, new float[] {prevR.x, prevR.y, prevR.z}, new float[] {r.x, r.y, r.z},
						new float[] {m.x, m.y, m.z}, prevC, prevE, e, c);
			}
			prevL = l;
			prevR = r;
			prevM = m;
			prevC = c;
			prevE = e;
		}
	}

	/** Quadrilatère visible des deux côtés (couleurs par sommet). */
	private static void quad2(VertexConsumer vc, PoseStack.Pose pose, float[] a, float[] b, float[] c, float[] d, int ca, int cb, int cc, int cd) {
		vc.addVertex(pose, a[0], a[1], a[2]).setColor(ca);
		vc.addVertex(pose, b[0], b[1], b[2]).setColor(cb);
		vc.addVertex(pose, c[0], c[1], c[2]).setColor(cc);
		vc.addVertex(pose, d[0], d[1], d[2]).setColor(cd);
		vc.addVertex(pose, d[0], d[1], d[2]).setColor(cd);
		vc.addVertex(pose, c[0], c[1], c[2]).setColor(cc);
		vc.addVertex(pose, b[0], b[1], b[2]).setColor(cb);
		vc.addVertex(pose, a[0], a[1], a[2]).setColor(ca);
	}
}
