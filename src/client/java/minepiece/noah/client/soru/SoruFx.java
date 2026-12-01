package minepiece.noah.client.soru;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.ability.soru.SoruAbilities;
import minepiece.noah.client.WadoShake;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.network.SoruFxPayload;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Soru Soru no Mi, côté client : homies (Prometheus le soleil de feu, Zeus le nuage d'orage violet) qui flottent près de
 * chaque joueur qui a le fruit, et tous les effets (boules et vagues de feu, foudre violette, ondes de choc, sol brûlé,
 * braises, secousses). Positions en coordonnées du monde, dessinées relatives à la caméra.
 */
public final class SoruFx {
	static final float ZEUS_SCALE = 0.78F, PROM_SCALE = 0.85F;
	/** W Nuage de Zeus : taille de Zeus monture, centre sous les pieds du joueur, avance vers l'avant. */
	static final float RIDE_SCALE = 3.6F, RIDE_SINK = 1.95F, RIDE_AHEAD = 0.35F;
	/** Couleurs de la foudre de Zeus (violet / rose, comme dans l'anime). */
	static final int BOLT_GLOW = 0x9A3CFF, BOLT_MID = 0xD88CFF, BOLT_CORE = 0xFFF2FF;
	/** Grossissement visuel des éclairs (épaisseur envoyée par le serveur), épaisseur minimale visible. */
	static final float BOLT_VIS = 1.15F, BOLT_MIN = 0.7F;
	static final int MAX_SPRITES = 5000;

	/** Homies d'un joueur : positions et tailles lissées (ils flottent et suivent le joueur avec un léger retard). */
	static final class Homies {
		Vec3 zPrev, zCur, pPrev, pCur;
		float zsPrev = ZEUS_SCALE, zsCur = ZEUS_SCALE, psPrev = PROM_SCALE, psCur = PROM_SCALE;
		float auraPrev, auraCur;
		/** Prometheus en action (0..1) : joue son animation « attack » (hurlement). */
		float pActPrev, pActCur;
		/** Monture (Nuage de Zeus), 0..1 : il se penche moins quand on le monte. */
		float ridePrev, rideCur;
		Vec3 zGo;
		long zGoUntil;
		Vec3 pGo;
		long pGoUntil;
		float pGoScale = 1.0F, pGoK = 0.4F;
		long stormUntil;
		float stormScale = 7.0F, stormHeight = 12.0F;
		long sunUntil;
		float sunScale = 7.0F, sunHeight = 11.0F;
		long chargeUntil;
		float chargeAmp;
		/** V Soleil Ardent : charge (fin, durée, taille de Prometheus) puis laser (bout visé, bout dessiné, fin d'affichage). */
		long beamChargeUntil;
		int beamChargeLen = 1;
		float beamScale = 2.2F;
		Vec3 beamTo, beamCur, beamPrev;
		long beamUntil;
		int beamFade = 3;
		boolean beamEnding, beamHit;
		float beamPow;
		int seen;

		boolean beaming(long now) {
			return beamTo != null && now <= beamUntil;
		}
	}

	/** Soleil Ardent : position de Prometheus au-dessus du joueur (mêmes valeurs que SoruAbilities.SunBeam). */
	static final double BEAM_UP = 4.2, BEAM_AHEAD = 0.9;

	static final Map<Integer, Homies> HOMIES = new HashMap<>();

	/** Effet suivi dans le temps : tick (apparition de flammes...) et rendu. */
	abstract static class Fx {
		final long born;
		final int life;
		final int owner;

		Fx(long born, int life, int owner) {
			this.born = born;
			this.life = life;
			this.owner = owner;
		}

		void tick(ClientLevel level, int age) {}

		void render(PoseStack ps, SubmitNodeCollector col, Vec3 cam, float age, float partial) {}
	}

	static final List<Fx> EFFECTS = new ArrayList<>();

	/** Petites particules dessinées par le mod : flammes, lueurs, fumée, braises, étincelles filantes (traits). */
	static final int S_FLAME = 0, S_GLOW = 1, S_SMOKE = 2, S_STREAK = 3;

	static final class Spr {
		double x, y, z, px, py, pz, vx, vy, vz;
		float s0, s1, roll, rollV, drag = 0.92F, grav;
		int c0, c1, life, age, kind;
	}

	static final List<Spr> SPRITES = new ArrayList<>();
	static final Random RND = new Random();

	private SoruFx() {}

	public static void clear() {
		EFFECTS.clear();
		HOMIES.clear();
		SPRITES.clear();
	}

	static boolean hasSoru(Entity e) {
		return e instanceof Player p && p.getAttached(ModAttachments.FRUIT) == DevilFruit.SORU_SORU_NO_MI && !p.isSpectator();
	}

	// ================================================================== réception

	public static void receive(SoruFxPayload p) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			return;
		}
		long now = mc.level.getGameTime();
		Vec3 a = new Vec3(p.x(), p.y(), p.z()), b = new Vec3(p.x2(), p.y2(), p.z2());
		Homies h = HOMIES.computeIfAbsent(p.owner(), id -> new Homies());
		switch (p.kind()) {
			case SoruFxPayload.BOLT -> {
				Bolt bolt = new Bolt(now, p.ticks(), p.owner(), a, b, p.a(), (int) p.b(), p.c() > 0.5F);
				EFFECTS.add(bolt);
				burst(b, S_GLOW, 1, p.a() * 1.6F, p.a() * 2.6F, 0xF0D0FF, BOLT_GLOW, 6, 0, 0);
				burst(b, S_GLOW, (int) (6 + p.a() * 10), 0.15F, 0.05F, BOLT_CORE, BOLT_MID, 10, 0.35F + p.a() * 0.25F, -0.02F);
				streaks(b, (int) (6 + p.a() * 9), 0.32F + p.a() * 0.1F, 0.03F + p.a() * 0.012F, 12);
				if (p.a() >= 1.2F) {
					// gros éclair : éclat aveuglant au départ aussi (Zeus qui crache la foudre)
					burst(a, S_GLOW, 1, p.a() * 1.2F, p.a() * 2.4F, 0xFFF4FF, BOLT_GLOW, 7, 0, 0);
					streaks(a, (int) (8 + p.a() * 6), 0.4F, 0.04F, 10);
				}
			}
			case SoruFxPayload.ZEUS_GO -> {
				h.zGo = b;
				h.zGoUntil = now + p.ticks();
			}
			case SoruFxPayload.STORM -> {
				h.stormUntil = now + p.ticks();
				h.stormScale = p.a();
				h.stormHeight = p.b();
			}
			case SoruFxPayload.ZEUS_CHARGE -> {
				h.chargeUntil = now + p.ticks();
				h.chargeAmp = p.a();
			}
			case SoruFxPayload.THUNDER_HIT -> thunderHit(now, p.owner(), a, p.a());
			case SoruFxPayload.FIREBALL -> EFFECTS.add(new Fireball(now, p.ticks(), p.owner(), a, b, p.a()));
			case SoruFxPayload.FIRE_BLAST -> fireBlast(now, p.owner(), a, p.a());
			case SoruFxPayload.FLAME_WAVE -> EFFECTS.add(new FlameWave(now, p.ticks(), p.owner(), a, b, p.a(), p.b()));
			case SoruFxPayload.PROM_GO -> {
				h.pGo = b;
				h.pGoUntil = now + p.ticks();
				h.pGoScale = p.a();
				h.pGoK = p.b() <= 0 ? 0.4F : p.b();
			}
			case SoruFxPayload.PROM_SUN -> {
				h.sunUntil = now + p.ticks();
				h.sunScale = p.a();
				h.sunHeight = p.b();
			}
			case SoruFxPayload.SUN_CHARGE -> {
				h.beamChargeUntil = now + p.ticks();
				h.beamChargeLen = Math.max(1, p.ticks());
				h.beamScale = p.a();
				h.beamTo = null;
			}
			case SoruFxPayload.SUN_BEAM -> {
				if (!h.beaming(now) || h.beamCur == null) {
					h.beamCur = b;
					h.beamPrev = b;
					shake(b, 2.0F);
				}
				h.beamTo = b;
				h.beamUntil = now + p.ticks();
				h.beamFade = Math.max(1, p.ticks());
				h.beamEnding = p.c() > 0.5F;
				h.beamPow = p.a();
				h.beamHit = p.b() > 0.5F;
			}
			case SoruFxPayload.FIRE_TRAIL -> EFFECTS.add(new FireTrail(now, p.ticks(), p.owner(), a, b));
			case SoruFxPayload.FIRE_RING -> {
				EFFECTS.add(new FireRing(now, p.ticks(), p.owner(), a, p.a()));
				EFFECTS.add(new Flat(now, p.ticks() + 8, p.owner(), a.add(0, 0.1, 0), SoruMesh.RING, 1.0F, p.a() * 1.15F, 0xFF9A30, 0.9F, true));
			}
			default -> {}
		}
	}

	/** Secousse de caméra si le joueur local est assez près. */
	static void shake(Vec3 at, float size) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return;
		}
		double d = mc.player.position().distanceTo(at);
		double range = 10 + size * 5;
		if (d < range) {
			float k = (float) (1.0 - d / range);
			WadoShake.start((int) (5 + size * 2.5F), Math.max(1, Math.round((1 + size * 0.6F) * k)));
		}
	}

	static void thunderHit(long now, int owner, Vec3 at, float s) {
		// éclair de lumière, colonne lumineuse, onde au sol, arcs qui rampent au sol, sol brûlé, gerbe d'étincelles
		burst(at.add(0, 0.6, 0), S_GLOW, 1, s * 1.5F, s * 2.8F, 0xFFF0FF, BOLT_GLOW, 7, 0, 0);
		burst(at.add(0, 1.0, 0), S_GLOW, 1, s * 0.6F, s * 1.0F, BOLT_MID, BOLT_GLOW, 10, 0, 0);
		burst(at.add(0, 0.3, 0), S_GLOW, (int) (14 + s * 14), 0.12F + s * 0.03F, 0.03F, BOLT_CORE, BOLT_MID, 16, 0.3F + s * 0.12F, -0.03F);
		streaks(at.add(0, 0.3, 0), (int) (10 + s * 8), 0.3F + s * 0.07F, 0.035F + s * 0.008F, 14);
		EFFECTS.add(new GroundArcs(now, 10 + (int) (s * 2), owner, at, Math.min(11.0F, 1.2F + s * 1.5F), Math.min(18, 5 + (int) (s * 2))));
		burst(at.add(0, 0.3, 0), S_SMOKE, (int) (4 + s * 4), s * 0.5F, s * 1.1F, 0x2A2238, 0x100C18, 34, 0.06F + s * 0.02F, 0.01F);
		EFFECTS.add(new Flat(now, 14, owner, at.add(0, 0.06, 0), SoruMesh.RING, s * 0.3F, s * 2.6F, BOLT_MID, 1.0F, true));
		EFFECTS.add(new Flat(now, 90, owner, at.add(0, 0.03, 0), SoruMesh.SCORCH, s * 0.9F, s * 1.0F, 0xFFFFFF, 0.85F, false));
		shake(at, s);
	}

	static void fireBlast(long now, int owner, Vec3 at, float s) {
		burst(at.add(0, 0.8, 0), S_GLOW, 1, s * 2.4F, s * 4.0F, 0xFFF6D0, 0xFF6A10, 9, 0, 0);
		// dôme de flammes : jaillit dans toutes les directions (surtout vers le haut), grossit, rougit puis s'éteint
		int n = (int) (40 + s * 26);
		for (int i = 0; i < n; i++) {
			double th = RND.nextDouble() * Math.PI * 2, ph = Math.acos(RND.nextDouble());
			double sp = (0.12 + RND.nextDouble() * 0.22) * s * 0.55;
			Spr f = spr(at.x, at.y + 0.3, at.z, S_FLAME, s * (0.25F + RND.nextFloat() * 0.2F), s * (0.45F + RND.nextFloat() * 0.35F),
					0xFFFFFF, 0xFF4A18, 18 + RND.nextInt(16));
			f.vx = Math.sin(ph) * Math.cos(th) * sp;
			f.vz = Math.sin(ph) * Math.sin(th) * sp;
			f.vy = Math.cos(ph) * sp * 0.8 + 0.04;
			f.drag = 0.86F;
			f.grav = 0.006F;
		}
		burst(at.add(0, 0.5, 0), S_GLOW, (int) (20 + s * 10), 0.1F + s * 0.02F, 0.04F, 0xFFE070, 0xFF3A10, 30, 0.25F + s * 0.06F, -0.025F);
		burst(at.add(0, 1.0, 0), S_SMOKE, (int) (8 + s * 6), s * 0.5F, s * 1.4F, 0x3A2A22, 0x161210, 60, 0.05F + s * 0.03F, 0.012F);
		EFFECTS.add(new Flat(now, 16, owner, at.add(0, 0.08, 0), SoruMesh.RING, s * 0.3F, s * 2.4F, 0xFF9A30, 1.0F, true));
		EFFECTS.add(new Flat(now, 110, owner, at.add(0, 0.04, 0), SoruMesh.SCORCH, s * 1.0F, s * 1.1F, 0xFFFFFF, 0.9F, false));
		shake(at, s);
	}

	/** Une gerbe de n particules en at : taille s0 -> s1, couleur c0 -> c1, vitesse aléatoire speed, gravité grav. */
	static void burst(Vec3 at, int kind, int n, float s0, float s1, int c0, int c1, int life, float speed, float grav) {
		for (int i = 0; i < n; i++) {
			Spr s = spr(at.x, at.y, at.z, kind, s0, s1, c0, c1, (int) (life * (0.7F + RND.nextFloat() * 0.6F)));
			if (speed > 0) {
				double th = RND.nextDouble() * Math.PI * 2, u = RND.nextDouble() * 2 - 1;
				double r = Math.sqrt(1 - u * u), sp = speed * (0.4 + RND.nextDouble() * 0.6);
				s.vx = r * Math.cos(th) * sp;
				s.vy = Math.abs(u) * sp * 0.9 + speed * 0.15;
				s.vz = r * Math.sin(th) * sp;
			}
			s.grav = grav;
		}
	}

	/** Étincelles électriques filantes (petits traits qui partent en gerbe et retombent). */
	static void streaks(Vec3 at, int n, float speed, float size, int life) {
		for (int i = 0; i < n; i++) {
			Spr s = spr(at.x, at.y, at.z, S_STREAK, size, size * 0.4F, BOLT_CORE, BOLT_GLOW, (int) (life * (0.6F + RND.nextFloat() * 0.6F)));
			double th = RND.nextDouble() * Math.PI * 2, u = RND.nextDouble() * 1.6 - 0.6;
			double r = Math.sqrt(Math.max(0, 1 - u * u)), sp = speed * (0.5 + RND.nextDouble() * 0.7);
			s.vx = r * Math.cos(th) * sp;
			s.vy = u * sp + speed * 0.3;
			s.vz = r * Math.sin(th) * sp;
			s.drag = 0.9F;
			s.grav = 0.025F;
		}
	}

	static Spr spr(double x, double y, double z, int kind, float s0, float s1, int c0, int c1, int life) {
		Spr s = new Spr();
		s.x = s.px = x;
		s.y = s.py = y;
		s.z = s.pz = z;
		s.kind = kind;
		s.s0 = s0;
		s.s1 = s1;
		s.c0 = c0;
		s.c1 = c1;
		s.life = Math.max(2, life);
		s.roll = (RND.nextFloat() - 0.5F) * (kind == S_FLAME ? 0.5F : 6.0F);
		s.rollV = (RND.nextFloat() - 0.5F) * 0.08F;
		if (SPRITES.size() < MAX_SPRITES) {
			SPRITES.add(s);
		}
		return s;
	}

	/** Flamme qui monte (homies, traînées, murs de feu). */
	static Spr flame(double x, double y, double z, float size, int life, double rise) {
		Spr f = spr(x, y, z, S_FLAME, size * 0.7F, size, 0xFFFFFF, 0xFF4418, life);
		f.vy = rise;
		f.vx = (RND.nextDouble() - 0.5) * 0.02;
		f.vz = (RND.nextDouble() - 0.5) * 0.02;
		f.drag = 0.95F;
		return f;
	}

	// ================================================================== logique

	static Vec3 side(Player p, float yawDeg, double side, double up) {
		float yaw = yawDeg * Mth.DEG_TO_RAD;
		return p.position().add(-Mth.cos(yaw) * side, up, -Mth.sin(yaw) * side);
	}

	public static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		long now = level.getGameTime();
		for (Player p : level.players()) {
			if (!hasSoru(p)) {
				continue;
			}
			Homies h = HOMIES.computeIfAbsent(p.getId(), id -> new Homies());
			h.seen = 0;
			Vec3 zHome = side(p, p.yBodyRot, SoruAbilities.ZEUS_SIDE, SoruAbilities.ZEUS_UP);
			Vec3 pHome = side(p, p.yBodyRot, SoruAbilities.PROM_SIDE, SoruAbilities.PROM_UP);
			// Zeus
			Vec3 zT = zHome;
			float zs = ZEUS_SCALE, zk = 0.35F, aura = 0.15F;
			if (now < h.stormUntil) {
				zT = p.position().add(0, h.stormHeight, 0);
				zs = ZEUS_SCALE * h.stormScale;
				zk = 0.22F;
				aura = 1.4F;
			}
			if (h.zGo != null && now < h.zGoUntil) {
				zT = h.zGo;
				zs = Math.max(zs, ZEUS_SCALE * 1.25F);
				zk = 0.55F;
				aura = Math.max(aura, 0.8F);
			}
			if (now < h.chargeUntil) {
				aura = Math.max(aura, h.chargeAmp);
			}
			boolean ride = SoruAbilities.riding(p);
			if (ride) {
				// W Nuage de Zeus : Zeus géant sous les pieds, un peu en avant (le joueur se tient derrière la casquette)
				float yr = p.getYRot() * Mth.DEG_TO_RAD;
				zT = p.position().add(-Mth.sin(yr) * RIDE_AHEAD, -RIDE_SINK, Mth.cos(yr) * RIDE_AHEAD);
				zs = ZEUS_SCALE * RIDE_SCALE;
				zk = 1.0F;
				aura = Math.max(aura, 0.3F);
			}
			// Prometheus
			Vec3 pT = pHome;
			float pscale = PROM_SCALE, pk = 0.3F;
			if (now < h.sunUntil) {
				pT = p.position().add(0, h.sunHeight, 0);
				pscale = PROM_SCALE * h.sunScale;
				pk = 0.22F;
			}
			if (h.pGo != null && now < h.pGoUntil) {
				pT = h.pGo;
				pscale = PROM_SCALE * h.pGoScale;
				pk = h.pGoK;
			}
			boolean beamOn = h.beaming(now), beamCharging = now < h.beamChargeUntil;
			if (beamOn || beamCharging) {
				// V Soleil Ardent : Prometheus au-dessus du joueur, un peu en avant, gros ; il le suit de près
				float yr = p.getYRot() * Mth.DEG_TO_RAD;
				pT = p.position().add(-Mth.sin(yr) * BEAM_AHEAD, BEAM_UP, Mth.cos(yr) * BEAM_AHEAD);
				pscale = PROM_SCALE * h.beamScale;
				pk = 0.6F;
			}
			if (h.beamTo != null) {
				if (h.beamCur == null) {
					h.beamCur = h.beamTo;
				}
				h.beamPrev = h.beamCur;
				h.beamCur = h.beamCur.lerp(h.beamTo, 0.65);
			}
			if (h.zCur == null || h.zCur.distanceToSqr(zT) > 80 * 80) {
				h.zCur = zT;
				h.pCur = pT;
			}
			if (h.pCur == null || h.pCur.distanceToSqr(pT) > 80 * 80) {
				h.pCur = pT;
			}
			h.zPrev = h.zCur;
			h.pPrev = h.pCur;
			h.zCur = h.zCur.lerp(zT, zk);
			h.pCur = h.pCur.lerp(pT, pk);
			h.zsPrev = h.zsCur;
			h.psPrev = h.psCur;
			h.zsCur += (zs - h.zsCur) * 0.18F;
			h.psCur += (pscale - h.psCur) * 0.2F;
			h.auraPrev = h.auraCur;
			h.auraCur += (aura - h.auraCur) * 0.3F;
			boolean pAct = (h.pGo != null && now < h.pGoUntil) || now < h.sunUntil || beamOn || beamCharging;
			h.pActPrev = h.pActCur;
			h.pActCur += ((pAct ? 1.0F : 0.0F) - h.pActCur) * 0.3F;
			h.ridePrev = h.rideCur;
			h.rideCur += ((ride ? 1.0F : 0.0F) - h.rideCur) * 0.25F;
			if (p.isInvisible()) {
				continue;
			}
			if (beamCharging || beamOn) {
				beamTick(p, h, now, beamCharging);
			}
			// cheveux de feu de Prometheus : flammes qui montent en continu
			float ps = h.psCur;
			int n = 1 + (int) (ps * 1.4F) + (RND.nextFloat() < (ps * 1.4F) % 1 ? 1 : 0);
			// (elles naissent en haut et derrière la tête : le visage reste visible)
			float hy = p.yHeadRot * Mth.DEG_TO_RAD;
			double fx = -Mth.sin(hy), fz = Mth.cos(hy);
			for (int i = 0; i < n; i++) {
				double lat = (RND.nextDouble() * 2 - 1) * ps * 0.42, back = ps * (0.12 + RND.nextDouble() * 0.25);
				double hgt = ps * (0.18 + RND.nextDouble() * 0.28) - Math.abs(lat) * 0.4;
				flame(h.pCur.x - fz * lat - fx * back, h.pCur.y + hgt, h.pCur.z + fx * lat - fz * back,
						ps * (0.35F + RND.nextFloat() * 0.3F), 8 + RND.nextInt(6), 0.025 * ps + 0.02);
			}
			if (RND.nextInt(5) == 0) {
				Spr e = spr(h.pCur.x, h.pCur.y + ps * 0.3, h.pCur.z, S_GLOW, 0.06F * Math.max(1, ps), 0.02F, 0xFFE070, 0xFF3A10, 20);
				e.vx = (RND.nextDouble() - 0.5) * 0.08;
				e.vy = 0.06 + RND.nextDouble() * 0.05;
				e.vz = (RND.nextDouble() - 0.5) * 0.08;
			}
			// étincelles violettes autour de Zeus (beaucoup plus pendant une charge ou l'orage)
			if (RND.nextFloat() < 0.08F + h.auraCur * 0.5F) {
				double s = h.zsCur * 1.3;
				level.addParticle(ParticleTypes.ELECTRIC_SPARK, h.zCur.x + (RND.nextDouble() - 0.5) * s, h.zCur.y + (RND.nextDouble() - 0.5) * s * 0.7,
						h.zCur.z + (RND.nextDouble() - 0.5) * s, 0, 0, 0);
			}
			// monture : traînée de nuage violet sombre et d'étincelles derrière Zeus quand il file
			Vec3 zm = h.zCur.subtract(h.zPrev);
			if (ride && zm.lengthSqr() > 0.01) {
				double sp = Math.min(1.5, zm.length());
				for (int i = 0; i < 1 + (int) (sp * 3); i++) {
					Vec3 q = h.zCur.subtract(zm.normalize().scale(h.zsCur * 0.9)).add((RND.nextDouble() - 0.5) * 1.6, (RND.nextDouble() - 0.5) * 0.8,
							(RND.nextDouble() - 0.5) * 1.6);
					Spr c = spr(q.x, q.y, q.z, S_SMOKE, 0.5F, 1.3F, 0x4A3A6A, 0x221A33, 22 + RND.nextInt(10));
					c.vy = 0.01;
				}
				if (RND.nextInt(2) == 0) {
					Vec3 q = h.zCur.add((RND.nextDouble() - 0.5) * 2.4, (RND.nextDouble() - 0.5) * 1.0, (RND.nextDouble() - 0.5) * 2.4);
					spr(q.x, q.y, q.z, S_GLOW, 0.18F, 0.05F, BOLT_CORE, BOLT_MID, 8);
				}
			}
		}
		Iterator<Map.Entry<Integer, Homies>> it = HOMIES.entrySet().iterator();
		while (it.hasNext()) {
			if (++it.next().getValue().seen > 40) {
				it.remove();
			}
		}
		for (Fx f : new ArrayList<>(EFFECTS)) {
			int age = (int) (now - f.born);
			if (age >= 0 && age <= f.life) {
				f.tick(level, age);
			}
		}
		EFFECTS.removeIf(f -> now - f.born > f.life + 2);
		Iterator<Spr> si = SPRITES.iterator();
		while (si.hasNext()) {
			Spr s = si.next();
			s.px = s.x;
			s.py = s.y;
			s.pz = s.z;
			s.x += s.vx;
			s.y += s.vy;
			s.z += s.vz;
			s.vx *= s.drag;
			s.vy = s.vy * s.drag - s.grav;
			s.vz *= s.drag;
			s.roll += s.rollV;
			if (++s.age >= s.life) {
				si.remove();
			}
		}
	}

	/** Soleil Ardent : direction du laser depuis Prometheus (vers le bout du laser, sinon vers le viseur du joueur). */
	static Vec3 beamDir(Player p, Homies h, Vec3 prom) {
		Vec3 t = h.beamCur != null && h.beamTo != null ? h.beamCur : p.getEyePosition().add(p.getLookAngle().scale(20.0));
		Vec3 d = t.subtract(prom);
		return d.lengthSqr() < 1.0E-4 ? p.getLookAngle() : d.normalize();
	}

	/** Soleil Ardent : 1 pendant le laser, descend à 0 quand il s'éteint. */
	static float beamFadeK(Homies h, double now) {
		return h.beamEnding ? Mth.clamp((float) ((h.beamUntil - now) / h.beamFade), 0, 1) : 1.0F;
	}

	/**
	 * V Soleil Ardent, chaque tick : pendant la charge, le feu est aspiré vers la bouche de Prometheus ; pendant le laser,
	 * des flammes filent le long du rayon, des braises s'en échappent, et l'impact crache des gerbes de feu, de la fumée,
	 * des ondes de choc et brûle le sol.
	 */
	static void beamTick(Player p, Homies h, long now, boolean charging) {
		Vec3 dir = beamDir(p, h, h.pCur);
		Vec3 mouth = h.pCur.add(dir.scale(h.psCur * 0.45));
		// vue première personne : pas de flammes collées à la caméra (elles boucheraient la vue)
		Minecraft mc = Minecraft.getInstance();
		Vec3 eye = mc.player != null && mc.options.getCameraType().isFirstPerson() ? mc.player.getEyePosition() : null;
		if (charging) {
			for (int i = 0; i < 4; i++) {
				double th = RND.nextDouble() * Math.PI * 2, u = RND.nextDouble() * 2 - 1, r = Math.sqrt(1 - u * u), rad = 2.2 + RND.nextDouble() * 1.6;
				Vec3 o = mouth.add(r * Math.cos(th) * rad, u * rad, r * Math.sin(th) * rad);
				if (eye != null && o.distanceToSqr(eye) < 64.0) {
					continue;
				}
				Spr s = spr(o.x, o.y, o.z, i % 2 == 0 ? S_GLOW : S_FLAME, 0.4F, 0.08F, 0xFFE070, 0xFF5A10, 9);
				s.vx = (mouth.x - o.x) * 0.16;
				s.vy = (mouth.y - o.y) * 0.16;
				s.vz = (mouth.z - o.z) * 0.16;
				s.drag = 1.0F;
			}
			return;
		}
		Vec3 to = h.beamCur;
		Vec3 d = to.subtract(mouth);
		double len = d.length();
		if (len < 0.5) {
			return;
		}
		Vec3 dn = d.scale(1.0 / len);
		float k = h.beamPow * beamFadeK(h, now);
		if (k <= 0.05F) {
			return;
		}
		// flammes qui filent le long du laser
		int n = 2 + (int) (len / 4);
		for (int i = 0; i < n; i++) {
			Vec3 q = mouth.add(d.scale(RND.nextDouble())).add((RND.nextDouble() - 0.5) * k, (RND.nextDouble() - 0.5) * k, (RND.nextDouble() - 0.5) * k);
			if (eye != null && q.distanceToSqr(eye) < 64.0) {
				continue;
			}
			Spr f = flame(q.x, q.y, q.z, (0.7F + RND.nextFloat() * 0.6F) * k, 6 + RND.nextInt(5), 0.02);
			f.vx += dn.x * 0.25;
			f.vy += dn.y * 0.25;
			f.vz += dn.z * 0.25;
		}
		// braises qui s'échappent du rayon
		for (int i = 0; i < 2; i++) {
			Vec3 q = mouth.add(d.scale(RND.nextDouble()));
			if (eye != null && q.distanceToSqr(eye) < 64.0) {
				continue;
			}
			Spr e = spr(q.x, q.y, q.z, S_GLOW, 0.14F, 0.03F, 0xFFF0A0, 0xFF5010, 14);
			e.vx = (RND.nextDouble() - 0.5) * 0.3;
			e.vy = (RND.nextDouble() - 0.3) * 0.3;
			e.vz = (RND.nextDouble() - 0.5) * 0.3;
			e.grav = 0.01F;
		}
		// impact : gerbes de feu, fumée, ondes de choc, sol brûlé
		for (int i = 0; i < 4; i++) {
			Spr f = flame(to.x + (RND.nextDouble() - 0.5) * 1.6, to.y + 0.2, to.z + (RND.nextDouble() - 0.5) * 1.6, (1.3F + RND.nextFloat() * 1.1F) * k,
					10 + RND.nextInt(6), 0.08);
			f.vx += (RND.nextDouble() - 0.5) * 0.3 - dn.x * 0.12;
			f.vz += (RND.nextDouble() - 0.5) * 0.3 - dn.z * 0.12;
		}
		if (now % 2 == 0) {
			Spr s = spr(to.x, to.y + 1.0, to.z, S_SMOKE, 0.9F, 2.4F, 0x3A2A22, 0x161210, 34);
			s.vy = 0.06;
		}
		if (h.beamHit) {
			if (now % 3 == 0) {
				EFFECTS.add(new Flat(now, 10, p.getId(), to.add(0, 0.08, 0), SoruMesh.RING, 0.4F, 3.0F * k, 0xFF9A30, 0.8F, true));
			}
			if (now % 6 == 0) {
				EFFECTS.add(new Flat(now, 100, p.getId(), to.add(0, 0.04, 0), SoruMesh.SCORCH, 1.7F, 1.9F, 0xFFFFFF, 0.85F, false));
			}
		}
		if (now % 5 == 0) {
			shake(to, 1.0F);
		}
	}

	/** Position dessinée de Zeus du joueur owner (null s'il n'est pas connu). */
	static Vec3 zeusPos(int owner, float partial) {
		Homies h = HOMIES.get(owner);
		return h == null || h.zCur == null ? null : h.zPrev.lerp(h.zCur, partial);
	}

	static Vec3 promPos(int owner, float partial) {
		Homies h = HOMIES.get(owner);
		return h == null || h.pCur == null ? null : h.pPrev.lerp(h.pCur, partial);
	}

	static float smooth(float x) {
		x = Mth.clamp(x, 0, 1);
		return x * x * (3 - 2 * x);
	}

	// ================================================================== rendu

	public static void render(LevelRenderContext ctx) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		var ls = ctx.levelState();
		float partial = ls.worldPartialTicks;
		Vec3 cam = ls.cameraRenderState.pos;
		PoseStack ps = ctx.poseStack();
		SubmitNodeCollector col = ctx.submitNodeCollector();
		double now = ls.gameTime + partial;
		float time = (float) (now % 100000.0);
		for (Player p : level.players()) {
			if (!hasSoru(p) || p.isInvisible()) {
				continue;
			}
			Homies h = HOMIES.get(p.getId());
			if (h == null || h.zCur == null || h.pCur == null) {
				continue;
			}
			float yaw = Mth.rotLerp(partial, p.yHeadRotO, p.yHeadRot);
			float zs = Mth.lerp(partial, h.zsPrev, h.zsCur), pss = Mth.lerp(partial, h.psPrev, h.psCur);
			float aura = Mth.lerp(partial, h.auraPrev, h.auraCur);
			Vec3 z = h.zPrev.lerp(h.zCur, partial).add(0, Mth.sin(time * 0.11F + p.getId()) * 0.07 * zs, 0);
			Vec3 pr = h.pPrev.lerp(h.pCur, partial).add(0, Mth.sin(time * 0.09F + 1.7F + p.getId()) * 0.06 * pss, 0);
			Vec3 zv = h.zCur.subtract(h.zPrev), pv = h.pCur.subtract(h.pPrev);
			float pAct = Mth.lerp(partial, h.pActPrev, h.pActCur);
			zeus(ps, col, z.subtract(cam), yaw, zs, aura, time, p.getId(), zv, Mth.lerp(partial, h.ridePrev, h.rideCur));
			prometheus(ps, col, pr.subtract(cam), yaw, pss, time, pAct, pv, p.getId());
			// V Soleil Ardent : boule de feu qui grossit dans la bouche (charge), puis le laser
			if (h.beaming(ls.gameTime) && h.beamCur != null && h.beamPrev != null) {
				Vec3 to = h.beamPrev.lerp(h.beamCur, partial);
				Vec3 d = to.subtract(pr);
				double len = d.length();
				float k = h.beamPow * beamFadeK(h, now);
				if (len > 1.0 && k > 0.01F) {
					// le joueur qui tire en vue première personne : le rayon apparaît loin de la caméra (il ne bouche pas la vue)
					boolean fp = p == mc.player && mc.options.getCameraType().isFirstPerson();
					sunBeam(ps, col, rel(pr.add(d.scale(pss * 0.45 / len)), cam), rel(to, cam), time, k, fp ? 3.0F : 1.5F, fp ? 6.0F : 3.0F);
				}
			} else if (now < h.beamChargeUntil) {
				float q = Mth.clamp(1.0F - (float) ((h.beamChargeUntil - now) / h.beamChargeLen), 0, 1);
				sunCharge(ps, col, rel(pr.add(beamDir(p, h, pr).scale(pss * 0.45)), cam), q, time);
			}
		}
		for (Fx fx : EFFECTS) {
			float age = (float) (now - fx.born);
			if (age >= 0 && age <= fx.life) {
				fx.render(ps, col, cam, age, partial);
			}
		}
		renderSprites(ps, col, cam, partial);
	}

	static Vector3f rel(Vec3 w, Vec3 cam) {
		return new Vector3f((float) (w.x - cam.x), (float) (w.y - cam.y), (float) (w.z - cam.z));
	}

	/**
	 * Zeus : gros nuage noir-violet bosselé, visage (masque sombre, yeux mi-clos, grand sourire), casquette rouge et blanche à
	 * visière jaune, éclairs violets qui crépitent sur son pourtour (aura : 0 calme, 1+ charge / orage).
	 */
	static void zeus(PoseStack ps, SubmitNodeCollector col, Vec3 at, float yawDeg, float s, float aura, float time, int id, Vec3 vel, float wide) {
		float yr = -yawDeg * Mth.DEG_TO_RAD;
		Vector3f c = new Vector3f((float) at.x, (float) at.y, (float) at.z);
		// halo violet derrière lui (plus fort pendant une charge)
		Vector3f back = new Vector3f(c).add(new Vector3f(c).normalize().mul(s * 0.6F));
		float ha = 0.12F + 0.3F * Math.min(1.2F, aura);
		col.submitCustomGeometry(ps, RenderTypes.eyes(SoruMesh.GLOW), (pose, vc) -> {
			Vector3f[] ax = SoruMesh.axes(back, false, 0);
			SoruMesh.sprite(vc, pose, back, ax[0].mul(s * 1.9F), ax[1].mul(s * 1.9F), SoruMesh.argb(ha, 0x8A3CFF));
		});
		// corps : nuage 3D lisse animé (SoruHomies), assombri pendant l'orage
		SoruHomies.zeus(col, ps, at, yawDeg, s * 0.6F, time, Math.min(1.0F, Math.max(0.0F, (aura - 0.3F) / 0.5F)), vel, id, wide,
				Math.min(1.0F, Math.max(0.0F, aura - 1.0F) * 2.5F));
		// éclairs violets qui courent sur le pourtour
		float yawR = yawDeg * Mth.DEG_TO_RAD;
		Vector3f right = new Vector3f(-Mth.cos(yawR), 0, -Mth.sin(yawR));
		Vector3f up = new Vector3f(0, 1, 0);
		int arcs = 2 + (int) (aura * 6);
		long slot = (long) (time / 2);
		float w = s * (0.035F + 0.02F * Math.min(1.5F, aura));
		List<List<Vector3f>> rim = new ArrayList<>();
		for (int i = 0; i < arcs; i++) {
			Random r = new Random(slot * 31 + i * 977L + id * 13L);
			if (aura < 0.35F && r.nextFloat() > 0.3F + aura) {
				continue;
			}
			float a0 = r.nextFloat() * Mth.TWO_PI, span = 0.5F + r.nextFloat() * 0.9F;
			int segs = 7;
			List<Vector3f> pts = new ArrayList<>();
			for (int k = 0; k <= segs; k++) {
				float a = a0 + span * k / segs;
				float rad = s * (0.95F + (r.nextFloat() - 0.3F) * 0.28F);
				pts.add(new Vector3f(c).add(new Vector3f(right).mul(Mth.cos(a) * rad)).add(new Vector3f(up).mul(Mth.sin(a) * rad * 0.9F)));
			}
			rim.add(pts);
		}
		// chargé (charge, orage) : des arcs jaillissent de Zeus vers l'extérieur, surtout vers le bas, et se ramifient
		List<List<Vector3f>> leaps = new ArrayList<>();
		// (effacés quand Zeus est contre la caméra : vue première personne, Zeus à l'épaule)
		float leapK = Mth.clamp((c.length() - 1.8F) / 1.5F, 0, 1);
		int nLeap = aura > 0.5F && leapK > 0 ? (int) (Math.min(2.5F, aura) * 2.2F) : 0;
		for (int j = 0; j < nLeap; j++) {
			Random r = new Random(slot * 53 + j * 1543L + id * 17L);
			if (r.nextFloat() < 0.3F) {
				continue;
			}
			Vector3f dir = new Vector3f(r.nextFloat() * 2 - 1, r.nextFloat() * 1.2F - 1.0F, r.nextFloat() * 2 - 1);
			if (dir.lengthSquared() < 1.0E-4F) {
				dir.set(0, -1, 0);
			}
			dir.normalize();
			// longueur bornée : Zeus géant (orage) ne lance pas des arcs de 15 blocs dans le ciel
			float reach = Math.min(s * (0.9F + r.nextFloat() * 1.3F), 2.2F + r.nextFloat() * 1.8F);
			Vector3f from = new Vector3f(c).add(new Vector3f(dir).mul(s * 0.8F));
			Vector3f to = new Vector3f(from).add(new Vector3f(dir).mul(reach));
			List<Vector3f> pts = Bolt.path(from, to, r, 1.1F);
			leaps.add(pts);
			Vector3f fork = pts.get(pts.size() / 2);
			Vector3f fd = new Vector3f(dir).add(r.nextFloat() - 0.5F, r.nextFloat() - 0.5F, r.nextFloat() - 0.5F).normalize();
			leaps.add(Bolt.path(fork, new Vector3f(fork).add(fd.mul(reach * (0.35F + r.nextFloat() * 0.3F))), r, 0.9F));
		}
		if (rim.isEmpty() && leaps.isEmpty()) {
			return;
		}
		float lw = Math.min(w, 0.07F);
		col.submitCustomGeometry(ps, RenderTypes.eyes(SoruMesh.GLOW), (pose, vc) -> {
			for (List<Vector3f> pts : rim) {
				Bolt.glowStrip(vc, pose, pts, w * 4.0F, SoruMesh.argb(0.5F * leapK, BOLT_GLOW), false);
			}
			for (List<Vector3f> pts : leaps) {
				Bolt.glowStrip(vc, pose, pts, lw * 4.5F, SoruMesh.argb(0.55F * leapK, BOLT_GLOW), true);
			}
			// trait net par-dessus (même passe : centre opaque de la texture glow)
			for (List<Vector3f> pts : rim) {
				Bolt.strip(vc, pose, pts, w * 1.6F, SoruMesh.argb(0.55F * leapK, BOLT_MID), false);
				Bolt.strip(vc, pose, pts, w * 0.7F, SoruMesh.argb(0.95F * leapK, BOLT_CORE), false);
			}
			for (List<Vector3f> pts : leaps) {
				Bolt.strip(vc, pose, pts, lw * 1.8F, SoruMesh.argb(0.6F * leapK, BOLT_MID), true);
				Bolt.strip(vc, pose, pts, lw * 0.8F, SoruMesh.argb(leapK, BOLT_CORE), true);
			}
		});
	}

	/** Prometheus : soleil au visage carnassier, corona de langues de feu qui ondulent, halo orangé. */
	static void prometheus(PoseStack ps, SubmitNodeCollector col, Vec3 at, float yawDeg, float s, float time, float act, Vec3 vel, int id) {
		Vector3f c = new Vector3f((float) at.x, (float) at.y, (float) at.z);
		Vector3f dirAway = new Vector3f(c).normalize();
		Vector3f back = new Vector3f(c).add(new Vector3f(dirAway).mul(s * 0.7F));
		float yawR = yawDeg * Mth.DEG_TO_RAD;
		Vector3f right = new Vector3f(-Mth.cos(yawR), 0, -Mth.sin(yawR));
		Vector3f fwd = new Vector3f(-Mth.sin(yawR), 0, Mth.cos(yawR));
		col.submitCustomGeometry(ps, RenderTypes.eyes(SoruMesh.GLOW), (pose, vc) -> {
			Vector3f[] ax = SoruMesh.axes(back, false, 0);
			SoruMesh.sprite(vc, pose, back, new Vector3f(ax[0]).mul(s * 2.2F), new Vector3f(ax[1]).mul(s * 2.2F), SoruMesh.argb(0.55F, 0xFF7A18));
			SoruMesh.sprite(vc, pose, back, new Vector3f(ax[0]).mul(s * 1.25F), new Vector3f(ax[1]).mul(s * 1.25F), SoruMesh.argb(0.7F, 0xFFC040));
		});
		// corps : tête de feu 3D lisse animée, chevelure de flammes (SoruHomies)
		SoruHomies.prometheus(col, ps, at, yawDeg, s * 0.48F, time, act, vel, id);
	}

	/**
	 * V Soleil Ardent : laser de feu de a à b (relatifs à la caméra), puissance k : brume rouge, corps orange, gaine jaune, cœur
	 * blanc, qui ondulent et grossissent après la bouche ; deux spirales de flammes enroulées autour ; anneaux de choc qui
	 * filent vers la cible ; éclats à la bouche et à l'impact.
	 */
	static void sunBeam(PoseStack ps, SubmitNodeCollector col, Vector3f a, Vector3f b, float time, float k, float near, float nearSpan) {
		Vector3f d = new Vector3f(b).sub(a);
		float len = d.length();
		if (len < 0.3F) {
			return;
		}
		Vector3f dn = new Vector3f(d).div(len);
		Vector3f u = perp(dn), v = new Vector3f(dn).cross(u);
		int n = Mth.clamp((int) (len / 0.5F), 6, 120);
		List<Vector3f> pts = new ArrayList<>(n + 1);
		float[] wv = new float[n + 1], nf = new float[n + 1];
		List<List<Vector3f>> helix = List.of(new ArrayList<>(), new ArrayList<>());
		float W = 1.3F * k;
		for (int i = 0; i <= n; i++) {
			float dist = len * i / n;
			Vector3f p = new Vector3f(a).add(new Vector3f(dn).mul(dist));
			pts.add(p);
			// effacé près de la caméra (vue première personne : le laser part juste au-dessus de la tête)
			nf[i] = Mth.clamp((p.length() - near) / nearSpan, 0, 1);
			// fin à la bouche, plein après ~5 blocs ; ondulations qui courent vers la cible
			float grow = Math.min(1.0F, 0.35F + dist * 0.13F);
			wv[i] = grow * (1.0F + 0.13F * Mth.sin(dist * 1.1F - time * 1.6F) + 0.07F * Mth.sin(dist * 2.9F + time * 2.3F));
			if (nf[i] > 0.6F) {
				for (int h = 0; h < 2; h++) {
					// spirales qui s'ouvrent après la bouche
					float ang = dist * 0.9F - time * 0.7F + h * Mth.PI;
					float rad = W * 1.3F * wv[i] * Math.min(1.0F, dist / 4.0F);
					helix.get(h).add(new Vector3f(p).add(new Vector3f(u).mul(Mth.cos(ang) * rad)).add(new Vector3f(v).mul(Mth.sin(ang) * rad)));
				}
			}
		}
		float muzzle = Mth.clamp((a.length() - 2.0F) / 4.0F, 0, 1);
		col.submitCustomGeometry(ps, RenderTypes.eyes(SoruMesh.GLOW), (pose, vc) -> {
			tube(vc, pose, pts, wv, nf, W * 3.0F, SoruMesh.argb(0.45F, 0xFF4A10), true);
			tube(vc, pose, pts, wv, nf, W * 1.8F, SoruMesh.argb(0.9F, 0xFF7A18), true);
			tube(vc, pose, pts, wv, nf, W * 1.05F, SoruMesh.argb(0.95F, 0xFFC848), true);
			for (List<Vector3f> hx : helix) {
				Bolt.glowStrip(vc, pose, hx, W * 0.3F, SoruMesh.argb(0.75F, 0xFF9A20), false);
				Bolt.strip(vc, pose, hx, W * 0.06F, SoruMesh.argb(0.95F, 0xFFF4C8), false);
			}
			tube(vc, pose, pts, wv, nf, W * 0.5F, SoruMesh.argb(0.9F, 0xFFE890), true);
			tube(vc, pose, pts, wv, nf, W * 0.2F, SoruMesh.argb(1.0F, 0xFFFDF2), false);
			// éclats à la bouche (effacés s'ils sont tout près de la caméra) et à l'impact (qui palpite)
			Vector3f[] ax = SoruMesh.axes(a, false, 0);
			SoruMesh.sprite(vc, pose, a, new Vector3f(ax[0]).mul(W * 2.6F), new Vector3f(ax[1]).mul(W * 2.6F), SoruMesh.argb(0.7F * muzzle, 0xFF6A10));
			SoruMesh.sprite(vc, pose, a, new Vector3f(ax[0]).mul(W * 1.4F), new Vector3f(ax[1]).mul(W * 1.4F), SoruMesh.argb(0.9F * muzzle, 0xFFC040));
			SoruMesh.sprite(vc, pose, a, new Vector3f(ax[0]).mul(W * 0.7F), new Vector3f(ax[1]).mul(W * 0.7F), SoruMesh.argb(muzzle, 0xFFFBEA));
			float pulse = 1.0F + 0.15F * Mth.sin(time * 1.3F);
			Vector3f[] bx = SoruMesh.axes(b, false, 0);
			SoruMesh.sprite(vc, pose, b, new Vector3f(bx[0]).mul(W * 4.5F * pulse), new Vector3f(bx[1]).mul(W * 4.5F * pulse), SoruMesh.argb(0.75F, 0xFF5A10));
			SoruMesh.sprite(vc, pose, b, new Vector3f(bx[0]).mul(W * 2.4F), new Vector3f(bx[1]).mul(W * 2.4F), SoruMesh.argb(0.9F, 0xFFC040));
			SoruMesh.sprite(vc, pose, b, new Vector3f(bx[0]).mul(W * 1.2F), new Vector3f(bx[1]).mul(W * 1.2F), SoruMesh.argb(1.0F, 0xFFFBEA));
		});
		// anneaux de choc perpendiculaires au laser, qui filent vers la cible
		col.submitCustomGeometry(ps, RenderTypes.eyes(SoruMesh.RING), (pose, vc) -> {
			float spacing = 4.5F;
			for (float dist = (time * 0.9F) % spacing; dist < len - 0.5F; dist += spacing) {
				Vector3f c = new Vector3f(a).add(new Vector3f(dn).mul(dist));
				float r = W * (1.5F + 0.4F * Mth.sin(dist)) * Math.min(1.0F, 0.55F + dist * 0.18F);
				float al = 0.6F * Math.min(1.0F, dist / 2.0F) * Math.min(1.0F, (len - dist) / 2.0F) * Mth.clamp((c.length() - near) / nearSpan, 0, 1);
				SoruMesh.sprite(vc, pose, c, new Vector3f(u).mul(r), new Vector3f(v).mul(r), SoruMesh.argb(al, 0xFFB040));
			}
		});
	}

	/** V Soleil Ardent, charge (q : 0 -> 1) : boule de feu qui grossit dans la bouche de Prometheus, anneaux qui se resserrent. */
	static void sunCharge(PoseStack ps, SubmitNodeCollector col, Vector3f m, float q, float time) {
		Vector3f[] ax = SoruMesh.axes(m, false, 0);
		float s = 0.4F + 1.6F * q, pulse = 1.0F + 0.1F * Mth.sin(time * 2.0F);
		col.submitCustomGeometry(ps, RenderTypes.eyes(SoruMesh.GLOW), (pose, vc) -> {
			SoruMesh.sprite(vc, pose, m, new Vector3f(ax[0]).mul(s * 2.2F * pulse), new Vector3f(ax[1]).mul(s * 2.2F * pulse), SoruMesh.argb(0.55F, 0xFF5A10));
			SoruMesh.sprite(vc, pose, m, new Vector3f(ax[0]).mul(s * 1.2F), new Vector3f(ax[1]).mul(s * 1.2F), SoruMesh.argb(0.85F, 0xFFB030));
			SoruMesh.sprite(vc, pose, m, new Vector3f(ax[0]).mul(s * 0.55F), new Vector3f(ax[1]).mul(s * 0.55F), SoruMesh.argb(1.0F, 0xFFFBEA));
		});
		col.submitCustomGeometry(ps, RenderTypes.eyes(SoruMesh.RING), (pose, vc) -> {
			for (int i = 0; i < 2; i++) {
				float f = ((1.0F - q) + i * 0.5F) % 1.0F;
				float r = 0.6F + 3.5F * f;
				SoruMesh.sprite(vc, pose, m, new Vector3f(ax[0]).mul(r), new Vector3f(ax[1]).mul(r), SoruMesh.argb(0.7F * q * (1.0F - f * 0.5F), 0xFFB040));
			}
		});
	}

	/**
	 * Bande face caméra à largeur variable (w[i] × W) et opacité variable (fade[i] × alpha de color) le long des points ;
	 * soft : bords doux (texture glow), sinon pleine.
	 */
	static void tube(VertexConsumer vc, PoseStack.Pose pose, List<Vector3f> pts, float[] w, float[] fade, float W, int color, boolean soft) {
		int n = pts.size();
		if (n < 2) {
			return;
		}
		Vector3f[] l = new Vector3f[n], r = new Vector3f[n];
		Vector3f lastSide = null;
		for (int i = 0; i < n; i++) {
			Vector3f tan = new Vector3f(pts.get(Math.min(n - 1, i + 1))).sub(pts.get(Math.max(0, i - 1)));
			Vector3f side = tan.cross(new Vector3f(pts.get(i)).negate(), new Vector3f());
			if (side.lengthSquared() < 1.0E-10F) {
				side = lastSide == null ? new Vector3f(0, 1, 0) : new Vector3f(lastSide);
			}
			side.normalize();
			lastSide = side;
			l[i] = new Vector3f(pts.get(i)).sub(new Vector3f(side).mul(W * w[i]));
			r[i] = new Vector3f(pts.get(i)).add(new Vector3f(side).mul(W * w[i]));
		}
		int lt = SoruMesh.FULL_BRIGHT;
		float u0 = soft ? 0.0F : 0.5F, u1 = soft ? 1.0F : 0.5F;
		int a0 = color >>> 24, rgb = color & 0xFFFFFF;
		for (int i = 0; i + 1 < n; i++) {
			if (fade[i] <= 0 && fade[i + 1] <= 0) {
				continue;
			}
			int c0 = (int) (a0 * fade[i]) << 24 | rgb, c1 = (int) (a0 * fade[i + 1]) << 24 | rgb;
			Vector3f p0 = l[i], p1 = r[i], p2 = r[i + 1], p3 = l[i + 1];
			SoruMesh.v(vc, pose, p0.x, p0.y, p0.z, c0, u0, 0.5F, 0, 1, 0, lt);
			SoruMesh.v(vc, pose, p1.x, p1.y, p1.z, c0, u1, 0.5F, 0, 1, 0, lt);
			SoruMesh.v(vc, pose, p2.x, p2.y, p2.z, c1, u1, 0.5F, 0, 1, 0, lt);
			SoruMesh.v(vc, pose, p3.x, p3.y, p3.z, c1, u0, 0.5F, 0, 1, 0, lt);
			SoruMesh.v(vc, pose, p3.x, p3.y, p3.z, c1, u0, 0.5F, 0, -1, 0, lt);
			SoruMesh.v(vc, pose, p2.x, p2.y, p2.z, c1, u1, 0.5F, 0, -1, 0, lt);
			SoruMesh.v(vc, pose, p1.x, p1.y, p1.z, c0, u1, 0.5F, 0, -1, 0, lt);
			SoruMesh.v(vc, pose, p0.x, p0.y, p0.z, c0, u0, 0.5F, 0, -1, 0, lt);
		}
	}


	static void renderSprites(PoseStack ps, SubmitNodeCollector col, Vec3 cam, float partial) {
		if (SPRITES.isEmpty()) {
			return;
		}
		List<Spr> snap = new ArrayList<>(SPRITES);
		RenderType[] types = {RenderTypes.eyes(SoruMesh.FLAME), RenderTypes.eyes(SoruMesh.GLOW), RenderTypes.eyes(SoruMesh.GLOW),
				RenderTypes.eyes(SoruMesh.WHITE)};
		for (int kind = 0; kind < types.length; kind++) {
			final int k = kind;
			col.submitCustomGeometry(ps, types[kind], (pose, vc) -> {
				for (Spr s : snap) {
					if (s.kind != k) {
						continue;
					}
					float t = Mth.clamp((s.age + partial) / s.life, 0, 1);
					float a = Math.min(1, t / 0.12F) * Math.min(1, (1 - t) / 0.45F);
					if (a <= 0.01F) {
						continue;
					}
					float size = Mth.lerp(t, s.s0, s.s1);
					int baseA = s.c0 >>> 24 == 0 ? 255 : s.c0 >>> 24;
					int color = SoruMesh.argb(a * baseA / 255.0F * (k == S_SMOKE ? 0.6F : 1.0F), SoruMesh.mix(s.c0, s.c1, t));
					Vector3f p = new Vector3f((float) (Mth.lerp(partial, s.px, s.x) - cam.x), (float) (Mth.lerp(partial, s.py, s.y) - cam.y),
							(float) (Mth.lerp(partial, s.pz, s.z) - cam.z));
					if (k == S_STREAK) {
						// trait étiré le long de la vitesse
						Vector3f tail = new Vector3f(p).sub((float) (s.x - s.px) * 3.0F, (float) (s.y - s.py) * 3.0F, (float) (s.z - s.pz) * 3.0F);
						if (tail.distanceSquared(p) > 1.0E-5F) {
							Bolt.strip(vc, pose, List.of(tail, p), size, color, false);
						}
						continue;
					}
					Vector3f[] ax = SoruMesh.axes(p, k == S_FLAME, s.roll);
					if (k == S_FLAME) {
						SoruMesh.sprite(vc, pose, p.add(new Vector3f(ax[1]).mul(size * 0.5F)), ax[0].mul(size * 0.5F), ax[1].mul(size), color);
					} else {
						SoruMesh.sprite(vc, pose, p, ax[0].mul(size), ax[1].mul(size), color);
					}
				}
			});
		}
	}

	// ================================================================== effets

	/**
	 * Foudre violette zigzag, redessinée tous les 2 ticks : halo lumineux doux (texture glow), trait net (liseré violet, cœur
	 * blanc), brins secondaires, ramifications en cascade, éclat aveuglant au moment de la frappe puis scintillement avec
	 * réallumages, éclats lumineux aux deux bouts.
	 */
	static final class Bolt extends Fx {
		final Vec3 from, to;
		final float width;
		final int source;
		final boolean spiral;
		final long seed;

		/** Une ramification : ses points et son épaisseur relative. */
		record Branch(List<Vector3f> pts, float k) {}

		Bolt(long born, int life, int owner, Vec3 from, Vec3 to, float width, int source, boolean spiral) {
			super(born, Math.max(2, life), owner);
			this.from = from;
			this.to = to;
			this.width = width;
			this.source = source;
			this.spiral = spiral;
			this.seed = born * 31 + owner * 7919L + (long) (to.x * 13 + to.z * 17);
		}

		@Override
		void render(PoseStack ps, SubmitNodeCollector col, Vec3 cam, float age, float partial) {
			Vec3 start = from;
			if (source == 1 || source == 2) {
				Vec3 z = zeusPos(owner, partial);
				if (z != null) {
					start = source == 2 ? z.add(0, -1.5, 0) : z;
				}
			}
			// frappe : éclat très large les 3 premiers ticks, puis scintillement (réallumages aléatoires) et extinction
			float boom = Math.max(0.0F, 1.0F - age / 3.0F);
			float fade = age < life * 0.5F ? 1.0F : 1.0F - (age - life * 0.5F) / (life * 0.5F);
			Random fr = new Random(seed * 7 + (long) age);
			float flick = boom > 0 ? 1.0F : fr.nextFloat() < 0.3F ? 0.5F : fr.nextFloat() < 0.25F ? 1.15F : 1.0F;
			float al = Mth.clamp(fade * flick, 0, 1);
			Random r = new Random(seed + (long) (age / 2));
			Vector3f a = rel(start, cam), b = rel(to, cam);
			List<Vector3f> pts = path(a, b, r, 1.0F);
			float base = Math.max(BOLT_MIN, width) * BOLT_VIS;
			float w = base * (1.0F + 0.5F * boom);
			// brins secondaires qui serpentent autour du principal
			List<List<Vector3f>> strands = new ArrayList<>();
			for (int k = 0; k < (width > 0.9F ? 3 : width > 0.5F ? 2 : 1); k++) {
				strands.add(path(a, b, r, 1.3F + 0.2F * k));
			}
			// ramifications, et ramifications des ramifications
			List<Branch> branches = new ArrayList<>();
			Vector3f total = new Vector3f(b).sub(a);
			float totalLen = total.length();
			Vector3f main = totalLen > 1.0E-4F ? new Vector3f(total).div(totalLen) : new Vector3f(0, -1, 0);
			int nb = 4 + (int) (width * 4);
			for (int k = 0; k < nb && pts.size() > 2; k++) {
				Vector3f p0 = pts.get(1 + r.nextInt(pts.size() - 2));
				float len = totalLen * (0.14F + r.nextFloat() * 0.2F);
				Vector3f dir = new Vector3f(main).add((r.nextFloat() - 0.5F) * 2.0F, (r.nextFloat() - 0.5F) * 1.4F, (r.nextFloat() - 0.5F) * 2.0F)
						.normalize();
				List<Vector3f> br = path(p0, new Vector3f(p0).add(new Vector3f(dir).mul(len)), r, 0.8F);
				branches.add(new Branch(br, 1.0F));
				for (int j = 0; j < 2 && br.size() > 2; j++) {
					if (r.nextFloat() < 0.4F) {
						continue;
					}
					Vector3f q0 = br.get(1 + r.nextInt(br.size() - 2));
					Vector3f d2 = new Vector3f(dir).add((r.nextFloat() - 0.5F) * 1.8F, (r.nextFloat() - 0.5F) * 1.4F, (r.nextFloat() - 0.5F) * 1.8F)
							.normalize();
					branches.add(new Branch(path(q0, new Vector3f(q0).add(d2.mul(len * (0.35F + r.nextFloat() * 0.3F))), r, 0.7F), 0.6F));
				}
			}
			// spirale (Thunder Lance, Raitei final) : deux éclairs qui s'enroulent autour du rayon
			List<List<Vector3f>> spirals = new ArrayList<>();
			if (spiral && totalLen > 0.5F) {
				Vector3f u = perp(main), v2 = new Vector3f(main).cross(u);
				for (int h = 0; h < 2; h++) {
					List<Vector3f> sp = new ArrayList<>();
					int n = (int) (totalLen * 2.2F);
					for (int j = 0; j <= n; j++) {
						float t = (float) j / n;
						float ang = t * totalLen * 0.55F + h * Mth.PI + age * 0.6F;
						float rad = w * (0.9F + 0.5F * r.nextFloat()) * Mth.sin(Math.min(1, t * 6) * Mth.HALF_PI);
						sp.add(new Vector3f(a).add(new Vector3f(total).mul(t)).add(new Vector3f(u).mul(Mth.cos(ang) * rad))
								.add(new Vector3f(v2).mul(Mth.sin(ang) * rad)));
					}
					spirals.add(sp);
				}
			}
			// halo : large mais jamais plus qu'un tiers de la longueur (sinon un éclair court devient une plaque)
			float glowW = Math.min(Math.min(w * 2.2F, 1.6F + w) * (1.0F + 0.4F * boom), Math.max(0.5F, totalLen * 0.3F));
			// halos sur des tracés lissés : une bande large qui suit le zigzag se replierait en éclats à bords durs
			List<Vector3f> soft = smooth(pts, 10), mid = smooth(pts, 3);
			List<List<Vector3f>> brSoft = new ArrayList<>();
			for (Branch br : branches) {
				brSoft.add(smooth(br.pts(), 3));
			}
			// une seule passe (texture glow, dont le centre est opaque) : le cœur blanc est toujours dessiné par-dessus le halo
			col.submitCustomGeometry(ps, RenderTypes.eyes(SoruMesh.GLOW), (pose, vc) -> {
				// 1) halo lumineux doux : la foudre éclaire l'air autour d'elle
				glowStrip(vc, pose, soft, glowW, SoruMesh.argb(0.45F * al, BOLT_GLOW), true);
				glowStrip(vc, pose, mid, w * 0.8F, SoruMesh.argb(0.45F * al, BOLT_MID), true);
				for (int k = 0; k < branches.size(); k++) {
					glowStrip(vc, pose, brSoft.get(k), w * 0.6F * branches.get(k).k(), SoruMesh.argb(0.4F * al, BOLT_GLOW), true);
				}
				for (List<Vector3f> sp : spirals) {
					glowStrip(vc, pose, smooth(sp, 2), w * 0.5F, SoruMesh.argb(0.4F * al, BOLT_GLOW), false);
				}
				// éclats aux deux bouts (impact plus fort que le départ)
				Vector3f[] axb = SoruMesh.axes(b, false, 0);
				float eb = w * (2.2F + 3.0F * boom);
				SoruMesh.sprite(vc, pose, b, new Vector3f(axb[0]).mul(eb), new Vector3f(axb[1]).mul(eb), SoruMesh.argb(0.7F * al, BOLT_GLOW));
				SoruMesh.sprite(vc, pose, b, new Vector3f(axb[0]).mul(eb * 0.4F), new Vector3f(axb[1]).mul(eb * 0.4F), SoruMesh.argb(al, BOLT_CORE));
				Vector3f[] axa = SoruMesh.axes(a, false, 0);
				float ea = w * (1.4F + 2.0F * boom);
				SoruMesh.sprite(vc, pose, a, new Vector3f(axa[0]).mul(ea), new Vector3f(axa[1]).mul(ea), SoruMesh.argb(0.55F * al, BOLT_GLOW));
				// 2) trait net : liseré violet vif, cœur blanc-rose (plus épais au moment de la frappe)
				strip(vc, pose, pts, w * 0.42F, SoruMesh.argb(0.45F * al, BOLT_GLOW), true);
				strip(vc, pose, pts, w * 0.26F, SoruMesh.argb(0.9F * al, BOLT_MID), true);
				strip(vc, pose, pts, w * (0.12F + 0.06F * boom), SoruMesh.argb(al, BOLT_CORE), true);
				for (List<Vector3f> s : strands) {
					strip(vc, pose, s, w * 0.16F, SoruMesh.argb(0.65F * al, BOLT_MID), true);
					strip(vc, pose, s, w * 0.06F, SoruMesh.argb(0.95F * al, BOLT_CORE), true);
				}
				for (Branch br : branches) {
					strip(vc, pose, br.pts(), w * 0.2F * br.k(), SoruMesh.argb(0.6F * al, BOLT_MID), true);
					strip(vc, pose, br.pts(), w * 0.08F * br.k(), SoruMesh.argb(0.95F * al, BOLT_CORE), true);
				}
				for (List<Vector3f> sp : spirals) {
					strip(vc, pose, sp, w * 0.16F, SoruMesh.argb(0.55F * al, BOLT_MID), false);
					strip(vc, pose, sp, w * 0.05F, SoruMesh.argb(0.95F * al, BOLT_CORE), false);
				}
			});
		}

		/** Tracé adouci (moyenne glissante, bouts fixes) : sert de squelette aux halos larges. */
		static List<Vector3f> smooth(List<Vector3f> pts, int passes) {
			List<Vector3f> cur = pts;
			for (int p = 0; p < passes && cur.size() > 2; p++) {
				List<Vector3f> next = new ArrayList<>(cur.size());
				next.add(cur.get(0));
				for (int i = 1; i + 1 < cur.size(); i++) {
					next.add(new Vector3f(cur.get(i)).mul(2).add(cur.get(i - 1)).add(cur.get(i + 1)).mul(0.25F));
				}
				next.add(cur.get(cur.size() - 1));
				cur = next;
			}
			return cur;
		}

		static List<Vector3f> path(Vector3f a, Vector3f b, Random r, float jag) {
			Vector3f d = new Vector3f(b).sub(a);
			float len = d.length();
			int n = Mth.clamp((int) (len / 0.5F), 5, 90);
			Vector3f u = perp(new Vector3f(d).normalize());
			Vector3f v = new Vector3f(d).normalize().cross(u, new Vector3f());
			float amp = Math.min(2.2F, 0.22F + len * 0.05F) * jag;
			List<Vector3f> out = new ArrayList<>(n + 1);
			float ou = 0, ov = 0;
			for (int i = 0; i <= n; i++) {
				float t = (float) i / n;
				Vector3f p = new Vector3f(a).add(new Vector3f(d).mul(t));
				if (i > 0 && i < n) {
					// marche aléatoire : zigzag franc, mais qui revient vers la ligne aux extrémités
					ou = ou * 0.5F + (r.nextFloat() - 0.5F) * 2 * amp;
					ov = ov * 0.5F + (r.nextFloat() - 0.5F) * 2 * amp;
					float k = Mth.sin(t * Mth.PI);
					p.add(new Vector3f(u).mul(ou * k)).add(new Vector3f(v).mul(ov * k));
				}
				out.add(p);
			}
			return out;
		}

		/** Bords gauche et droit d'une bande face à la caméra le long des points (taper : s'affine vers le bout). */
		static Vector3f[][] edges(List<Vector3f> pts, float w, boolean taper) {
			int n = pts.size();
			Vector3f[] l = new Vector3f[n], rr = new Vector3f[n];
			Vector3f lastSide = null;
			for (int i = 0; i < n; i++) {
				Vector3f tan = new Vector3f(pts.get(Math.min(n - 1, i + 1))).sub(pts.get(Math.max(0, i - 1)));
				Vector3f toCam = new Vector3f(pts.get(i)).negate();
				Vector3f side = tan.cross(toCam, new Vector3f());
				if (side.lengthSquared() < 1.0E-10F) {
					side = lastSide == null ? new Vector3f(0, 1, 0) : new Vector3f(lastSide);
				}
				side.normalize();
				lastSide = side;
				float t = (float) i / (n - 1);
				float wi = taper ? w * (1.0F - 0.55F * t) : w;
				l[i] = new Vector3f(pts.get(i)).sub(new Vector3f(side).mul(wi));
				rr[i] = new Vector3f(pts.get(i)).add(new Vector3f(side).mul(wi));
			}
			return new Vector3f[][] {l, rr};
		}

		/** Bande continue nette (texture blanche). */
		static void strip(VertexConsumer vc, PoseStack.Pose pose, List<Vector3f> pts, float w, int color, boolean taper) {
			if (pts.size() < 2) {
				return;
			}
			Vector3f[][] e = edges(pts, w, taper);
			for (int i = 0; i + 1 < pts.size(); i++) {
				SoruMesh.quad2(vc, pose, e[0][i], e[1][i], e[1][i + 1], e[0][i + 1], color, color, color, color);
			}
		}

		/**
		 * Bande au bord doux (texture glow lue sur sa ligne du milieu : opaque au centre, transparente sur les bords), qui
		 * s'efface aussi vers ses deux bouts.
		 */
		static void glowStrip(VertexConsumer vc, PoseStack.Pose pose, List<Vector3f> pts, float w, int color, boolean taper) {
			int n = pts.size();
			if (n < 2) {
				return;
			}
			Vector3f[][] e = edges(pts, w, taper);
			int[] cs = new int[n];
			int a0 = color >>> 24, rgb = color & 0xFFFFFF;
			for (int i = 0; i < n; i++) {
				float t = (float) i / (n - 1);
				float f = Math.min(1.0F, Math.min(t, 1.0F - t) / 0.2F);
				cs[i] = (int) (a0 * f) << 24 | rgb;
			}
			int l = SoruMesh.FULL_BRIGHT;
			for (int i = 0; i + 1 < n; i++) {
				Vector3f p0 = e[0][i], p1 = e[1][i], p2 = e[1][i + 1], p3 = e[0][i + 1];
				int c0 = cs[i], c1 = cs[i + 1];
				SoruMesh.v(vc, pose, p0.x, p0.y, p0.z, c0, 0.0F, 0.5F, 0, 1, 0, l);
				SoruMesh.v(vc, pose, p1.x, p1.y, p1.z, c0, 1.0F, 0.5F, 0, 1, 0, l);
				SoruMesh.v(vc, pose, p2.x, p2.y, p2.z, c1, 1.0F, 0.5F, 0, 1, 0, l);
				SoruMesh.v(vc, pose, p3.x, p3.y, p3.z, c1, 0.0F, 0.5F, 0, 1, 0, l);
				SoruMesh.v(vc, pose, p3.x, p3.y, p3.z, c1, 0.0F, 0.5F, 0, -1, 0, l);
				SoruMesh.v(vc, pose, p2.x, p2.y, p2.z, c1, 1.0F, 0.5F, 0, -1, 0, l);
				SoruMesh.v(vc, pose, p1.x, p1.y, p1.z, c0, 1.0F, 0.5F, 0, -1, 0, l);
				SoruMesh.v(vc, pose, p0.x, p0.y, p0.z, c0, 0.0F, 0.5F, 0, -1, 0, l);
			}
		}
	}

	/** Arcs électriques qui rampent au sol depuis un impact, en étoile, redessinés tous les 2 ticks. */
	static final class GroundArcs extends Fx {
		final Vec3 c;
		final float radius;
		final int n;
		final long seed;

		GroundArcs(long born, int life, int owner, Vec3 c, float radius, int n) {
			super(born, life, owner);
			this.c = c;
			this.radius = radius;
			this.n = n;
			this.seed = born * 131 + owner * 31L + (long) (c.x * 7 + c.z * 11);
		}

		@Override
		void render(PoseStack ps, SubmitNodeCollector col, Vec3 cam, float age, float partial) {
			float t = age / life;
			float al = (1 - t) * (((int) age) % 3 == 1 ? 0.6F : 1.0F);
			if (al <= 0.02F) {
				return;
			}
			Random r = new Random(seed + (long) (age / 2));
			Vector3f o = rel(c, cam).add(0, 0.12F, 0);
			float spread = 0.45F + 0.55F * Math.min(1, (age + 1) / 3.0F);
			List<List<Vector3f>> arcs = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				float ang = i * Mth.TWO_PI / n + r.nextFloat() * 0.6F;
				if (r.nextFloat() < 0.25F) {
					continue;
				}
				float reach = radius * (0.45F + 0.55F * r.nextFloat()) * spread;
				Vector3f end = new Vector3f(o).add(Mth.cos(ang) * reach, 0, Mth.sin(ang) * reach);
				List<Vector3f> pts = Bolt.path(o, end, r, 0.75F);
				// collé au sol : seuls les écarts vers le haut restent, atténués
				for (Vector3f p : pts) {
					p.y = o.y + Math.abs(p.y - o.y) * 0.25F;
				}
				arcs.add(pts);
				if (pts.size() > 3 && r.nextFloat() < 0.6F) {
					Vector3f q = pts.get(pts.size() * 2 / 3);
					float a2 = ang + (r.nextFloat() - 0.5F) * 1.6F;
					List<Vector3f> f = Bolt.path(q, new Vector3f(q).add(Mth.cos(a2) * reach * 0.35F, 0, Mth.sin(a2) * reach * 0.35F), r, 0.6F);
					for (Vector3f p : f) {
						p.y = o.y + Math.abs(p.y - o.y) * 0.25F;
					}
					arcs.add(f);
				}
			}
			float w = 0.06F + radius * 0.012F;
			col.submitCustomGeometry(ps, RenderTypes.eyes(SoruMesh.GLOW), (pose, vc) -> {
				for (List<Vector3f> pts : arcs) {
					Bolt.glowStrip(vc, pose, pts, w * 5.0F, SoruMesh.argb(0.5F * al, BOLT_GLOW), true);
				}
				for (List<Vector3f> pts : arcs) {
					Bolt.strip(vc, pose, pts, w * 1.5F, SoruMesh.argb(0.6F * al, BOLT_MID), true);
					Bolt.strip(vc, pose, pts, w * 0.6F, SoruMesh.argb(al, BOLT_CORE), true);
				}
			});
		}
	}

	static Vector3f perp(Vector3f d) {
		Vector3f up = Math.abs(d.y) > 0.9F ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0);
		return d.cross(up, new Vector3f()).normalize();
	}

	/** Disque texturé posé au sol (onde de choc qui s'étend, sol brûlé qui s'efface). */
	static final class Flat extends Fx {
		final Vec3 c;
		final net.minecraft.resources.Identifier tex;
		final float r0, r1, alpha;
		final int color;
		final boolean expand;

		Flat(long born, int life, int owner, Vec3 c, net.minecraft.resources.Identifier tex, float r0, float r1, int color, float alpha,
				boolean expand) {
			super(born, life, owner);
			this.c = c;
			this.tex = tex;
			this.r0 = r0;
			this.r1 = r1;
			this.color = color;
			this.alpha = alpha;
			this.expand = expand;
		}

		@Override
		void render(PoseStack ps, SubmitNodeCollector col, Vec3 cam, float age, float partial) {
			float t = age / life;
			float r = expand ? Mth.lerp(1 - (1 - t) * (1 - t), r0, r1) : Mth.lerp(Math.min(1, t * 8), r0, r1);
			float a = expand ? alpha * (1 - t) : alpha * Math.min(1, (1 - t) / 0.4F);
			Vector3f p = rel(c, cam);
			col.submitCustomGeometry(ps, RenderTypes.eyes(tex), (pose, vc) -> SoruMesh.flat(vc, pose, p, r, SoruMesh.argb(a, color)));
		}
	}

	/** Heavenly Fire : énorme boule de feu (cœur blanc-jaune, flammes tourbillonnantes, traînée) de from à to. */
	static final class Fireball extends Fx {
		final Vec3 from, to;
		final float size;

		Fireball(long born, int life, int owner, Vec3 from, Vec3 to, float size) {
			super(born, life, owner);
			this.from = from;
			this.to = to;
			this.size = size;
		}

		Vec3 at(float age) {
			float t = Mth.clamp(age / life, 0, 1);
			return from.lerp(to, t * t * 0.35 + t * 0.65);
		}

		@Override
		void tick(ClientLevel level, int age) {
			Vec3 p = at(age);
			for (int i = 0; i < 10; i++) {
				Spr f = flame(p.x + (RND.nextDouble() - 0.5) * size, p.y + (RND.nextDouble() - 0.5) * size, p.z + (RND.nextDouble() - 0.5) * size,
						size * (0.7F + RND.nextFloat() * 0.6F), 10 + RND.nextInt(8), 0.03);
				f.drag = 0.88F;
			}
			Spr s = spr(p.x, p.y, p.z, S_SMOKE, size * 0.6F, size * 1.4F, 0x3A2A22, 0x161210, 30);
			s.vy = 0.03;
		}

		@Override
		void render(PoseStack ps, SubmitNodeCollector col, Vec3 cam, float age, float partial) {
			Vector3f c = rel(at(age), cam);
			float s = size * (1 + 0.06F * Mth.sin(age * 1.7F));
			col.submitCustomGeometry(ps, RenderTypes.eyes(SoruMesh.GLOW), (pose, vc) -> {
				Vector3f[] ax = SoruMesh.axes(c, false, 0);
				SoruMesh.sprite(vc, pose, c, new Vector3f(ax[0]).mul(s * 3.2F), new Vector3f(ax[1]).mul(s * 3.2F), SoruMesh.argb(0.6F, 0xFF6A10));
				SoruMesh.sprite(vc, pose, c, new Vector3f(ax[0]).mul(s * 1.6F), new Vector3f(ax[1]).mul(s * 1.6F), SoruMesh.argb(0.9F, 0xFFD050));
				SoruMesh.sprite(vc, pose, c, new Vector3f(ax[0]).mul(s * 0.8F), new Vector3f(ax[1]).mul(s * 0.8F), SoruMesh.argb(1.0F, 0xFFFBE0));
			});
			col.submitCustomGeometry(ps, RenderTypes.eyes(SoruMesh.FLAME), (pose, vc) -> {
				for (int i = 0; i < 12; i++) {
					float a = i / 12.0F * Mth.TWO_PI + age * 0.5F;
					Vector3f q = new Vector3f(c).add(Mth.cos(a) * s * 0.55F, Mth.sin(a) * s * 0.55F, 0);
					float h = s * (0.9F + 0.3F * Mth.sin(age + i * 1.3F));
					Vector3f[] ax = SoruMesh.axes(q, true, -Mth.cos(a) * 0.5F);
					SoruMesh.sprite(vc, pose, new Vector3f(q).add(0, h * 0.4F, 0), ax[0].mul(h * 0.45F), ax[1].mul(h), SoruMesh.argb(0.95F, 0xFFFFFF));
				}
			});
		}
	}

	/** Vague de flammes : un mur de grandes flammes avance de o dans dir sur length en s'élargissant jusqu'à halfW. */
	static final class FlameWave extends Fx {
		final Vec3 o, dir;
		final float length, halfW;

		FlameWave(long born, int life, int owner, Vec3 o, Vec3 dir, float length, float halfW) {
			super(born, life + 14, owner);
			this.o = o;
			this.dir = dir;
			this.length = length;
			this.halfW = halfW;
		}

		@Override
		void tick(ClientLevel level, int age) {
			int ticks = life - 14;
			if (age > ticks) {
				return;
			}
			float k = Math.min(1, (age + 1) / (float) ticks);
			double front = length * k;
			double w = 1.5 + (halfW - 1.5) * k;
			Vec3 side = new Vec3(-dir.z, 0, dir.x);
			int n = (int) (w * 5);
			for (int i = 0; i < n; i++) {
				double lat = (RND.nextDouble() * 2 - 1) * w;
				double back = RND.nextDouble() * 2.2;
				Vec3 p = o.add(dir.scale(front - back)).add(side.scale(lat));
				float sz = (float) (1.6 + RND.nextDouble() * 1.6) * (float) (1.0 - Math.abs(lat) / w * 0.4);
				Spr f = flame(p.x, p.y, p.z, sz, 10 + RND.nextInt(8), 0.05);
				f.vx += dir.x * 0.12;
				f.vz += dir.z * 0.12;
			}
			if (age % 2 == 0) {
				Vec3 p = o.add(dir.scale(front));
				Spr s = spr(p.x, p.y + 2.0, p.z, S_SMOKE, (float) w * 0.4F, (float) w * 0.9F, 0x3A2A22, 0x161210, 40);
				s.vy = 0.06;
			}
			if (age == 0) {
				shake(o, 2.0F);
			}
		}
	}

	/** Traînée de feu au sol (Charge solaire) : flammes qui brûlent le long du trajet pendant life ticks. */
	static final class FireTrail extends Fx {
		final Vec3 a, b;

		FireTrail(long born, int life, int owner, Vec3 a, Vec3 b) {
			super(born, life, owner);
			this.a = a;
			this.b = b;
		}

		@Override
		void tick(ClientLevel level, int age) {
			float lifeK = 1 - age / (float) life;
			int n = (int) (a.distanceTo(b) * 0.9F * (0.4F + lifeK));
			float reach = Math.min(1, (age + 1) / 9.0F);
			for (int i = 0; i < n; i++) {
				Vec3 p = a.lerp(b, RND.nextDouble() * reach).add((RND.nextDouble() - 0.5) * 1.6, 0, (RND.nextDouble() - 0.5) * 1.6);
				flame(p.x, p.y, p.z, (0.7F + RND.nextFloat() * 0.8F) * (0.5F + lifeK * 0.7F), 9 + RND.nextInt(6), 0.04);
			}
		}

		@Override
		void render(PoseStack ps, SubmitNodeCollector col, Vec3 cam, float age, float partial) {
			float al = 0.7F * Math.min(1, (life - age) / 20.0F);
			int segs = (int) Math.max(1, a.distanceTo(b) / 1.5);
			col.submitCustomGeometry(ps, RenderTypes.eyes(SoruMesh.SCORCH), (pose, vc) -> {
				for (int i = 0; i <= segs; i++) {
					SoruMesh.flat(vc, pose, rel(a.lerp(b, i / (double) segs), cam).add(0, 0.03F, 0), 1.3F, SoruMesh.argb(al, 0xFFFFFF));
				}
			});
		}
	}

	/** Anneau de flammes qui s'étend de c jusqu'au rayon r (Soleil Ardent). */
	static final class FireRing extends Fx {
		final Vec3 c;
		final float r;

		FireRing(long born, int life, int owner, Vec3 c, float r) {
			super(born, life + 12, owner);
			this.c = c;
			this.r = r;
		}

		@Override
		void tick(ClientLevel level, int age) {
			int ticks = life - 12;
			if (age > ticks) {
				return;
			}
			float k = (age + 1) / (float) ticks;
			double rad = r * (1 - (1 - k) * (1 - k));
			int n = (int) (rad * 4.5);
			for (int i = 0; i < n; i++) {
				double th = RND.nextDouble() * Math.PI * 2;
				double rr = rad - RND.nextDouble() * 1.2;
				Spr f = flame(c.x + Math.cos(th) * rr, c.y, c.z + Math.sin(th) * rr, (float) (1.8 + RND.nextDouble() * 1.6) * (1 - k * 0.4F),
						10 + RND.nextInt(8), 0.06);
				f.vx += Math.cos(th) * 0.1;
				f.vz += Math.sin(th) * 0.1;
			}
		}
	}
}
