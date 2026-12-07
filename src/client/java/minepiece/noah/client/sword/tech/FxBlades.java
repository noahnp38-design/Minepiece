package minepiece.noah.client.sword.tech;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonObject;
import minepiece.noah.client.haki.lightning.HakiLightningRenderer;
import minepiece.noah.sword.tech.SwordTechs;
import minepiece.noah.sword.tech.TechDef;
import minepiece.noah.sword.tech.TechNet;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Lames d'air des techniques (tirs simulés par le serveur : TechBlades ; ici, leur image). Vraie géométrie en 3D :
 *  - crescent : croissant épais (tranchant extérieur fin, dos plus épais), texture de vent animée, trait vif du tranchant,
 *    images fantômes derrière ;
 *  - spiral : croissant qui tourne sur son axe et vrille d'air en hélice derrière lui (Pound Ho) ;
 *  - wave : très large croissant au ras du sol, rafale (Taka Nami) ;
 *  - cross : deux croissants croisés en X ;
 *  - tornado : tornade tranchante qui avance lentement (lames persistantes) ;
 *  - ground : lame verticale à moitié enfoncée qui fend le sol derrière elle.
 * Aspect choisi par la fiche (entrée "blade" des effets : style, esprit qui accompagne, fissure, fantômes) ; le Haki
 * noircit le vent et ajoute des éclairs. La fin (BladeEndPayload) laisse un impact ou se dissipe.
 */
final class FxBlades {
	private FxBlades() {}

	static final class Blade {
		final int id, owner, shotIndex, seed, flags;
		final TechDef def;
		final TechDef.Shot shot;
		final JsonObject cfg;
		final String kind;
		final FxStyle style;
		final double born;
		Vec3 pos, prev;
		final Vec3 dir;
		final float speed, range, roll;
		float size;
		double travelled;
		int age;
		/** Fin : ticks depuis la fin (dissipation), -1 tant qu'elle vole. */
		int ending = -1;
		int leader = -1;
		Vec3 lastFissure;
		final List<Vec3> fissure = new ArrayList<>();

		Blade(TechNet.BladePayload p, TechDef def, double born) {
			this.id = p.id();
			this.owner = p.owner();
			this.shotIndex = p.shot();
			this.seed = p.seed();
			this.flags = p.flags();
			this.def = def;
			this.shot = def.shots().get(Math.min(p.shot(), def.shots().size() - 1));
			this.cfg = SwordFx.bladeConfig(def, p.shot());
			this.kind = this.shot.kind();
			this.style = FxStyle.of(SwordFx.str(this.cfg, "style", "wind"), p.flags());
			this.born = born;
			this.pos = this.prev = new Vec3(p.x(), p.y(), p.z());
			this.dir = new Vec3(p.dx(), p.dy(), p.dz()).normalize();
			this.speed = p.speed();
			this.range = p.range();
			this.size = p.size();
			this.roll = p.roll();
		}

		boolean persistent() {
			return this.shot.life() > 0;
		}
	}

	static final Map<Integer, Blade> ALL = new HashMap<>();

	static void spawn(ClientLevel level, TechNet.BladePayload p) {
		TechDef def = SwordTechs.get(p.tech());
		if (def == null || def.shots().isEmpty()) return;
		Blade b = new Blade(p, def, level.getGameTime());
		// lames d'un même tir (lancées au même tick) : la première mène, les autres la rejoignent à la fusion
		for (Blade o : ALL.values()) {
			if (o.owner == b.owner && o.shotIndex == b.shotIndex && o.born == b.born && o.def == b.def && o.leader < 0 && o.id < b.id) {
				b.leader = o.id;
				break;
			}
		}
		ALL.put(b.id, b);
		RandomSource r = RandomSource.create(b.seed);
		if (b.kind.equals("ground") || b.kind.equals("wave")) FxParticles.dust(level, b.pos, 1.2F, 6, 0.12F, r);
	}

	static void end(ClientLevel level, TechNet.BladeEndPayload p) {
		Blade b = ALL.get(p.id());
		Vec3 at = new Vec3(p.x(), p.y(), p.z());
		if (b == null) return;
		b.prev = b.pos;
		b.pos = at;
		b.ending = 0;
		impact(level, b, at, p.hit());
	}

	private static void impact(ClientLevel level, Blade b, Vec3 at, boolean hit) {
		double now = level.getGameTime();
		RandomSource r = RandomSource.create(b.seed * 31L + b.age);
		Vector3f d = new Vector3f((float) b.dir.x, (float) b.dir.y, (float) b.dir.z);
		boolean nearGround = FxEffects.Fissure.groundY(level, at.x, at.y, at.z) instanceof Double gy && at.y - gy < 1.6;
		boolean solid = !hit && blocked(level, at);
		if (!hit && !solid && !b.persistent()) return;   // fin de portée : la lame se dissipe seulement
		SwordFx.add(new FxEffects.Flash(now, at, b.size * (hit ? 1.1F : 0.8F), 5, b.style.glow));
		FxParticles.sparks(at, new Vector3f(d).negate(), hit ? 10 : 6, 0.45F, 0.7F, r);
		if (solid || nearGround) {
			Vec3 g = nearGround ? new Vec3(at.x, FxEffects.Fissure.groundY(level, at.x, at.y, at.z), at.z) : at;
			SwordFx.add(new FxEffects.Ring(now, g, b.size * 2.2F, 0.7F, 12, FxStyle.DUST));
			FxParticles.dust(level, g, b.size, 8, 0.15F, r);
			FxParticles.debris(level, g, b.size * 0.6F, 6, 0.12F, r);
		}
		if (b.style == FxStyle.FIRE || b.style == FxStyle.BLUE_FIRE) FxParticles.flames(at, b.size * 0.6F, 8, 0.5F, b.style.glow, r);
	}

	private static boolean blocked(ClientLevel level, Vec3 at) {
		for (Vec3 o : new Vec3[] {Vec3.ZERO, new Vec3(0.4, 0, 0), new Vec3(-0.4, 0, 0), new Vec3(0, 0, 0.4), new Vec3(0, 0, -0.4), new Vec3(0, -0.4, 0)}) {
			net.minecraft.core.BlockPos bp = net.minecraft.core.BlockPos.containing(at.add(o));
			if (!level.getBlockState(bp).getCollisionShape(level, bp).isEmpty()) return true;
		}
		return false;
	}

	static void tick(ClientLevel level) {
		double now = level.getGameTime();
		List<Integer> dead = new ArrayList<>();
		for (Blade b : ALL.values()) {
			b.prev = b.pos;
			if (b.ending >= 0) {
				if (++b.ending > 5) dead.add(b.id);
				continue;
			}
			b.age++;
			RandomSource r = RandomSource.create(b.seed * 7L + b.age);
			if (b.shot.merge() > 0 && b.age == b.shot.merge() && b.shot.count() > 1) {
				if (b.leader >= 0) {
					b.ending = 0;   // a rejoint la première lame
					continue;
				}
				b.size *= 1.6F;
				SwordFx.add(new FxEffects.Flash(now, b.pos, b.size * 1.2F, 4, b.style.glow));
			}
			Vec3 next = b.pos.add(b.dir.scale(b.speed));
			if (b.shot.ground() || b.persistent()) {
				Double gy = FxEffects.Fissure.groundY(level, next.x, next.y, next.z);
				if (gy != null) next = new Vec3(next.x, gy + 0.05, next.z);
			}
			b.pos = next;
			b.travelled += b.speed;
			if (!b.persistent() && b.travelled >= b.range + b.speed) b.ending = 0;
			if (b.persistent() && b.age >= b.shot.life()) b.ending = 0;
			// traces au passage
			if (b.kind.equals("ground")) {
				if (b.lastFissure == null || b.lastFissure.distanceTo(b.pos) > 0.5) {
					b.fissure.add(b.pos.add(0, -0.03, 0));
					b.lastFissure = b.pos;
				}
				if (b.age % 2 == 0) FxParticles.debris(level, b.pos, 0.4F, 2, 0.1F, r);
				FxParticles.dust(level, b.pos, 0.5F, 1, 0.08F, r);
			} else if (b.kind.equals("wave") && b.age % 2 == 0) {
				FxParticles.dust(level, b.pos.add(0, -0.6, 0), b.size, 2, 0.1F, r);
			} else if (b.kind.equals("tornado")) {
				if (b.age % 3 == 0) FxParticles.debris(level, b.pos, b.size, 1, 0.25F, r);
				if (b.age % 2 == 0) FxParticles.dust(level, b.pos, b.size * 0.8F, 1, 0.12F, r);
			}
			if (b.style == FxStyle.FIRE || b.style == FxStyle.BLUE_FIRE) FxParticles.embers(b.pos, b.size * 0.5F, 2, b.style.glow, r);
			if ((b.flags & TechNet.F_KING) != 0 && b.age % 5 == 1) {
				Vec3 o = b.pos.add((r.nextFloat() - 0.5) * b.size, (r.nextFloat() - 0.5) * b.size, (r.nextFloat() - 0.5) * b.size);
				HakiLightningRenderer.between(o, o.add(b.dir.scale(-1.5)).add(0, r.nextFloat() - 0.5, 0), 0.06F, 5, 1.5F, 2, 0.8F, b.seed + b.age);
			}
		}
		for (Integer id : dead) {
			Blade b = ALL.remove(id);
			if (b != null && b.fissure.size() > 1) {
				SwordFx.add(new FxEffects.Fissure(now - b.age, new ArrayList<>(b.fissure), b.size * 0.5F, 1, 70 + b.age, null));
			}
		}
	}

	// ------------------------------------------------------------------ rendu

	static void draw(FxDraw d) {
		for (Blade b : ALL.values()) {
			float age = b.age + d.partial;
			float fade = b.ending < 0 ? FxDraw.sm(age / 1.5F) : 1.0F - FxDraw.sm((b.ending + d.partial) / 5.0F);
			if (fade <= 0) continue;
			Vec3 p = b.ending < 0 ? b.prev.lerp(b.pos, d.partial) : b.pos;
			// lames qui rejoignent la première : elles glissent vers elle avant la fusion
			if (b.leader >= 0 && b.shot.merge() > 0) {
				Blade l = ALL.get(b.leader);
				if (l != null) {
					Vec3 lp = l.prev.lerp(l.pos, d.partial);
					float k = FxDraw.sm(age / b.shot.merge());
					p = p.lerp(lp, k * k);
				}
			}
			Vector3f c = d.rel(p);
			float grow = b.ending < 0 ? 1.0F : 1.0F + 0.5F * (b.ending + d.partial) / 5.0F;
			float size = b.size * grow;
			Vector3f F = new Vector3f((float) b.dir.x, (float) b.dir.y, (float) b.dir.z);
			Vector3f R = new Vector3f(F).cross(0, 1, 0);
			if (R.lengthSquared() < 1e-6F) R.set(1, 0, 0);
			R.normalize();
			Vector3f U = new Vector3f(R).cross(F).normalize();
			float roll = b.roll * Mth.DEG_TO_RAD;
			switch (b.kind) {
				case "spiral" -> {
					float spin = roll + age * 0.55F;
					crescent(d, c, F, R, U, spin, size, 70, fade, b.style, age, b.speed, 3);
					helix(d, c, F, R, U, size, fade, b.style, age);
				}
				case "wave" -> crescent(d, c, F, R, U, roll, size * 1.5F, 82, fade, b.style, age, b.speed, 2);
				case "cross" -> {
					crescent(d, c, F, R, U, roll + Mth.PI / 4, size, 62, fade, b.style, age, b.speed, 2);
					crescent(d, c, F, R, U, roll - Mth.PI / 4, size, 62, fade, b.style, age, b.speed, 2);
				}
				case "tornado" -> FxEffects.Tornado.funnel(d, c, size * 0.3F, size * 1.15F, size * 3.0F, age * 0.5F, fade, b.style, age);
				case "ground" -> {
					crescent(d, new Vector3f(c).add(0, -size * 0.25F, 0), F, R, U, roll + Mth.HALF_PI, size, 75, fade, b.style, age, b.speed, 2);
					if (b.fissure.size() > 1) {
						List<Vector3f> pts = new ArrayList<>();
						for (Vec3 q : b.fissure) pts.add(d.rel(q));
						pts.add(new Vector3f(c));
						float[] w = new float[pts.size()];
						for (int i = 0; i < w.length; i++) w[i] = b.size * 0.5F * (0.5F + 0.5F * i / (float) w.length);
						d.add(FxDraw.CRACK, (pose, vc) -> FxEffects.Fissure.strip(vc, pose, pts, w, FxDraw.argb(0.9F * fade, 0x15100C), 0, 1));
					}
				}
				default -> crescent(d, c, F, R, U, roll, size, 68, fade, b.style, age, b.speed, 3);
			}
			// esprit qui accompagne la lame (faucon de Taka Nami...)
			String spirit = SwordFx.str(b.cfg, "spirit", null);
			if (spirit != null) {
				float a = fade * 0.9F;
				Vector3f sc = new Vector3f(c).add(new Vector3f(F).mul(size * 0.3F));
				float s = size * SwordFx.num(b.cfg, "spirit_size", 1.6F);
				int tint = FxDraw.mix(b.style.glow, 0xFFFFFF, b.style.dark() ? 0 : 0.3F);
				d.add(FxDraw.spirit(spirit), (pose, vc) -> d.billboard(vc, pose, sc, s * 0.5F, FxDraw.argb(a, tint), 0, 0, 0, 1, 1));
			}
		}
	}

	/**
	 * Croissant épais : bord extérieur (tranchant, fin) à rayon ro, dos à l'intérieur (plus épais), demi-ouverture span
	 * (degrés), dans le plan (F, R tourné de roll autour de F). Pointe avant devant le centre de la lame.
	 */
	static void crescent(FxDraw d, Vector3f c, Vector3f F, Vector3f R0, Vector3f U0, float roll, float size, float span, float a, FxStyle st,
			float age, float speed, int ghosts) {
		Vector3f R = new Vector3f(R0).mul(Mth.cos(roll)).add(new Vector3f(U0).mul(Mth.sin(roll)));
		Vector3f U = new Vector3f(U0).mul(Mth.cos(roll)).sub(new Vector3f(R0).mul(Mth.sin(roll)));
		float ro = size * 1.25F;
		int n = 22;
		float phi = span * Mth.DEG_TO_RAD;
		Vector3f o = new Vector3f(c).sub(new Vector3f(F).mul(ro * 0.6F));
		Vector3f[] out = new Vector3f[n + 1], inT = new Vector3f[n + 1], inB = new Vector3f[n + 1], halo = new Vector3f[n + 1], haloIn = new Vector3f[n + 1];
		for (int i = 0; i <= n; i++) {
			float th = -phi + 2 * phi * i / n;
			float prof = (float) Math.pow(Math.max(0, Mth.cos(th / phi * Mth.HALF_PI)), 0.8);
			Vector3f dir = new Vector3f(F).mul(Mth.cos(th)).add(new Vector3f(R).mul(Mth.sin(th)));
			out[i] = new Vector3f(dir).mul(ro).add(o);
			Vector3f in = new Vector3f(dir).mul(ro - ro * 0.34F * prof).add(o);
			float h = size * 0.1F * prof;
			inT[i] = new Vector3f(in).add(new Vector3f(U).mul(h));
			inB[i] = new Vector3f(in).sub(new Vector3f(U).mul(h));
			halo[i] = new Vector3f(dir).mul(ro * 1.1F).add(o);
			haloIn[i] = new Vector3f(dir).mul(ro * (1.1F - 0.6F * prof)).add(o);
		}
		float[] fr = FxDraw.frame((int) (age * 2.2F));
		int edge = FxDraw.mix(st.glow, st.core, st.dark() ? 1.0F : 0.6F);
		d.add(FxDraw.BLADE, (pose, vc) -> {
			for (int i = 0; i < n; i++) {
				float u0 = i / (float) n, u1 = (i + 1) / (float) n;
				int co = FxDraw.argb(a * 0.95F, edge), ci = FxDraw.argb(a * 0.7F, st.glow), cb = FxDraw.argb(a * 0.45F, st.glow);
				FxDraw.quad(vc, pose, out[i], out[i + 1], inT[i + 1], inT[i], co, co, ci, ci, u0, fr[0], u1, fr[1]);
				FxDraw.quad(vc, pose, out[i], out[i + 1], inB[i + 1], inB[i], co, co, ci, ci, u0, fr[0], u1, fr[1]);
				FxDraw.quad(vc, pose, inT[i], inT[i + 1], inB[i + 1], inB[i], cb, cb, cb, cb, u0, fr[1] - 0.02F, u1, fr[1]);
			}
		});
		// halo doux (plat) et images fantômes derrière la lame
		d.add(FxDraw.SLASH, (pose, vc) -> {
			for (int g = 0; g <= ghosts; g++) {
				Vector3f back = new Vector3f(F).mul(-speed * 0.45F * g);
				float ga = a * (g == 0 ? 0.35F : 0.3F / g);
				for (int i = 0; i < n; i++) {
					float u0 = i / (float) n, u1 = (i + 1) / (float) n;
					FxDraw.quad(vc, pose, new Vector3f(halo[i]).add(back), new Vector3f(halo[i + 1]).add(back), new Vector3f(haloIn[i + 1]).add(back),
							new Vector3f(haloIn[i]).add(back), FxDraw.argb(ga, st.glow), FxDraw.argb(ga, st.glow), FxDraw.argb(0, st.glow),
							FxDraw.argb(0, st.glow), u0, fr[0], u1, fr[1]);
				}
			}
		});
		// tranchant : trait vif face caméra
		List<Vector3f> line = List.of(out);
		float[] w = new float[n + 1];
		int[] col = new int[n + 1];
		for (int i = 0; i <= n; i++) {
			float s = i / (float) n;
			w[i] = size * 0.08F * (float) Math.pow(Math.max(0, Mth.sin(Mth.PI * s)), 0.5);
			col[i] = FxDraw.argb(a, st.dark() ? st.glow : st.core);
		}
		d.add(FxDraw.GLOW, (pose, vc) -> FxDraw.polyline(vc, pose, line, w, col, 0.5F, 0.5F, 0, 1));
	}

	/** Vrille d'air en hélice derrière une lame (trois brins qui tournent). */
	static void helix(FxDraw d, Vector3f c, Vector3f F, Vector3f R, Vector3f U, float size, float a, FxStyle st, float age) {
		int m = 16;
		for (int s = 0; s < 3; s++) {
			List<Vector3f> pts = new ArrayList<>();
			float[] w = new float[m];
			int[] col = new int[m];
			for (int j = 0; j < m; j++) {
				float k = j / (float) (m - 1);
				float psi = s * Mth.TWO_PI / 3 + j * 0.75F - age * 0.9F;
				float rad = size * 0.6F * (1 - 0.45F * k);
				Vector3f p = new Vector3f(c).sub(new Vector3f(F).mul(k * size * 3.2F))
						.add(new Vector3f(R).mul(Mth.cos(psi) * rad)).add(new Vector3f(U).mul(Mth.sin(psi) * rad));
				pts.add(p);
				w[j] = size * 0.16F * (1 - k * 0.8F);
				col[j] = FxDraw.argb(a * 0.7F * (1 - k), st.glow);
			}
			float[] fr = FxDraw.frame((int) (age * 2));
			d.add(FxDraw.SLASH, (pose, vc) -> FxDraw.polyline(vc, pose, pts, w, col, 0, 1, fr[0], fr[1]));
		}
	}

	static void clear() {
		ALL.clear();
	}
}
