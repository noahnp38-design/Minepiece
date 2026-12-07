package minepiece.noah.client.sword.tech;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Formes des effets d'épéiste, toutes en vraie géométrie (aucune particule vanilla) :
 *  - Slash : croissant tracé dans l'air (balayage visible : la tête avance, le croissant s'efface ensuite) ;
 *  - Ring : onde de choc au sol (anneau qui s'élargit et mur de vent qui retombe) ;
 *  - Compress : air comprimé (traits qui convergent vers un point, anneau qui se resserre) ;
 *  - Tornado : tornade tranchante (bandes de vent en hélice qui tournent, plus larges en haut) ;
 *  - Spirit : silhouette spectrale d'un animal (lion, tigre, oni...) ;
 *  - Dragon : dragon spectral (corps en ruban qui suit une trajectoire, tête dessinée) ;
 *  - Fissure : sol fendu (bande sombre posée sur le relief, lueur au fond) ;
 *  - Flash : éclat lumineux ; Mark : trait de coupe qui s'attarde sur une cible (coupe à retardement).
 */
final class FxEffects {
	private FxEffects() {}

	/** Position suivie (entité, sabre) ou fixe, interpolée. */
	interface Pos {
		Vec3 at(float partial);

		static Pos fixed(Vec3 p) {
			return partial -> p;
		}
	}

	/** Repère d'un effet : origine, avant (direction de la technique), droite, haut. */
	record Basis(Vec3 o, Vector3f f, Vector3f r, Vector3f u) {
		static Basis of(Vec3 o, float yawDeg) {
			float y = yawDeg * Mth.DEG_TO_RAD;
			return new Basis(o, new Vector3f(-Mth.sin(y), 0, Mth.cos(y)), new Vector3f(-Mth.cos(y), 0, -Mth.sin(y)), new Vector3f(0, 1, 0));
		}

		Vec3 at(float fwd, float side, float up) {
			return this.o.add(this.f.x * fwd + this.r.x * side + this.u.x * up, this.f.y * fwd + this.r.y * side + this.u.y * up,
					this.f.z * fwd + this.r.z * side + this.u.z * up);
		}

		Basis turned(float yawDeg) {
			if (yawDeg == 0) return this;
			float a = -yawDeg * Mth.DEG_TO_RAD;
			Vector3f f2 = new Vector3f(this.f).rotateAxis(a, this.u.x, this.u.y, this.u.z);
			Vector3f r2 = new Vector3f(this.r).rotateAxis(a, this.u.x, this.u.y, this.u.z);
			return new Basis(this.o, f2, r2, this.u);
		}

		Basis moved(Vec3 o) {
			return new Basis(o, this.f, this.r, this.u);
		}
	}

	abstract static class Effect {
		final double born;
		final float life;
		boolean dead;

		Effect(double born, float life) {
			this.born = born;
			this.life = life;
		}

		void tick(ClientLevel level, double now) {}

		abstract void draw(FxDraw d, float age);

		boolean alive(double now) {
			return !this.dead && now - this.born <= this.life + 1.0;
		}
	}

	// ------------------------------------------------------------------ croissant tracé

	static final class Slash extends Effect {
		final Vec3 c;
		final Vector3f a, b;
		final float radius, th0, th1, width, sweep, hold;
		final FxStyle style;

		/**
		 * Centre c, plan du croissant (a = direction de l'angle 0, b = direction des angles positifs), angles th0 -> th1
		 * (degrés, balayés dans cet ordre en sweep ticks), largeur (vers le centre), tenue hold puis effacement.
		 */
		Slash(double born, Vec3 c, Vector3f a, Vector3f b, float radius, float th0, float th1, float width, float sweep, float hold, float life,
				FxStyle style) {
			super(born, life);
			this.c = c;
			this.a = a;
			this.b = b;
			this.radius = radius;
			this.th0 = th0;
			this.th1 = th1;
			this.width = width;
			this.sweep = sweep;
			this.hold = hold;
			this.style = style;
		}

		/** Croissant dans le repère de la technique : roulis (0 = plan horizontal, 90 = vertical), tangage, lacet. */
		static Slash in(double born, Basis bs, float fwd, float side, float up, float yaw, float pitch, float roll, float radius, float th0, float th1,
				float width, float sweep, float hold, float life, FxStyle style) {
			Basis t = bs.turned(yaw);
			float p = pitch * Mth.DEG_TO_RAD, r = roll * Mth.DEG_TO_RAD;
			Vector3f F = new Vector3f(t.f()).mul(Mth.cos(p)).add(new Vector3f(t.u()).mul(Mth.sin(p)));
			Vector3f U = new Vector3f(t.u()).mul(Mth.cos(p)).sub(new Vector3f(t.f()).mul(Mth.sin(p)));
			Vector3f B = new Vector3f(t.r()).mul(Mth.cos(r)).add(new Vector3f(U).mul(Mth.sin(r)));
			return new Slash(born, t.at(fwd, side, up), F, B, radius, th0, th1, width, sweep, hold, life, style);
		}

		@Override
		void draw(FxDraw d, float age) {
			float head = this.sweep > 0 ? FxDraw.sm(age / this.sweep) : 1.0F;
			float rest = Math.max(1.0F, this.life - this.sweep - this.hold);
			float fade = 1.0F - FxDraw.sm((age - this.sweep - this.hold) / rest);
			if (fade <= 0.0F || head <= 0.0F) return;
			int n = Math.max(3, (int) Math.ceil(30 * head));
			Vector3f c = d.rel(this.c);
			List<Vector3f> outer = new ArrayList<>(), inner = new ArrayList<>(), core = new ArrayList<>();
			float[] alpha = new float[n + 1], ws = new float[n + 1];
			float burst = 1.0F + 0.35F * (1.0F - FxDraw.sm(age / 3.0F));
			for (int i = 0; i <= n; i++) {
				float s = head * i / n;
				float th = Mth.lerp(s, this.th0, this.th1) * Mth.DEG_TO_RAD;
				Vector3f dir = new Vector3f(this.a).mul(Mth.cos(th)).add(new Vector3f(this.b).mul(Mth.sin(th)));
				float prof = (float) Math.pow(Math.max(0.0F, Mth.sin(Mth.PI * s)), 0.55);
				float w = this.width * prof * burst;
				Vector3f o = new Vector3f(dir).mul(this.radius).add(c);
				outer.add(o);
				inner.add(new Vector3f(dir).mul(this.radius - w).add(c));
				core.add(new Vector3f(dir).mul(this.radius - w * 0.22F).add(c));
				// la tête du trait est la plus vive, l'arrière s'éteint un peu pendant le balayage
				alpha[i] = fade * (0.55F + 0.45F * FxDraw.sm(1.0F - (head - s) * 1.6F));
				ws[i] = Math.max(0.015F, this.width * 0.16F * prof);
			}
			float[] fr = FxDraw.frame((int) (age * 1.6F));
			FxStyle st = this.style;
			int glow = st.glow, coreRgb = st.core;
			d.add(FxDraw.SLASH, (pose, vc) -> {
				for (int i = 0; i < n; i++) {
					float u0 = i / (float) n, u1 = (i + 1) / (float) n;
					FxDraw.quad(vc, pose, outer.get(i), outer.get(i + 1), inner.get(i + 1), inner.get(i), FxDraw.argb(alpha[i] * 0.85F, glow),
							FxDraw.argb(alpha[i + 1] * 0.85F, glow), FxDraw.argb(alpha[i + 1] * 0.5F, glow), FxDraw.argb(alpha[i] * 0.5F, glow),
							u0, fr[0], u1, fr[1]);
				}
				for (int i = 0; i < n; i++) {
					float u0 = i / (float) n, u1 = (i + 1) / (float) n;
					FxDraw.quad(vc, pose, outer.get(i), outer.get(i + 1), core.get(i + 1), core.get(i), FxDraw.argb(alpha[i], coreRgb),
							FxDraw.argb(alpha[i + 1], coreRgb), FxDraw.argb(alpha[i + 1], coreRgb), FxDraw.argb(alpha[i], coreRgb), u0, fr[0], u1,
							fr[0] + (fr[1] - fr[0]) * 0.3F);
				}
			});
			// trait du bord face caméra : visible même quand le croissant est vu par la tranche
			int[] cols = new int[n + 1];
			for (int i = 0; i <= n; i++) cols[i] = FxDraw.argb(alpha[i] * 0.95F, st.dark() ? st.glow : coreRgb);
			d.add(FxDraw.GLOW, (pose, vc) -> FxDraw.polyline(vc, pose, outer, ws, cols, 0.5F, 0.5F, 0.0F, 1.0F));
		}
	}

	// ------------------------------------------------------------------ onde de choc

	static final class Ring extends Effect {
		final Vec3 c;
		final float radius, wall;
		final FxStyle style;

		Ring(double born, Vec3 c, float radius, float wall, float life, FxStyle style) {
			super(born, life);
			this.c = c;
			this.radius = radius;
			this.wall = wall;
			this.style = style;
		}

		@Override
		void draw(FxDraw d, float age) {
			float t = age / this.life;
			float r = this.radius * (0.12F + 0.88F * FxDraw.sm(age / (this.life * 0.6F)));
			float a = 1.0F - FxDraw.sm((t - 0.3F) / 0.7F);
			if (a <= 0) return;
			Vector3f c = d.rel(this.c).add(0, 0.06F, 0);
			int glow = this.style.glow;
			d.add(FxDraw.RING, (pose, vc) -> FxDraw.quad(vc, pose, new Vector3f(c).add(-r, 0, -r), new Vector3f(c).add(r, 0, -r),
					new Vector3f(c).add(r, 0, r), new Vector3f(c).add(-r, 0, r), FxDraw.argb(a * 0.8F, glow), FxDraw.argb(a * 0.8F, glow),
					FxDraw.argb(a * 0.8F, glow), FxDraw.argb(a * 0.8F, glow), 0, 0, 1, 1));
			float h = this.wall * (1.0F - FxDraw.sm(t * 1.3F));
			if (h <= 0.02F) return;
			float[] fr = FxDraw.frame((int) (age * 1.4F));
			int seg = 36;
			float rr = r * 0.86F;
			d.add(FxDraw.SLASH, (pose, vc) -> {
				for (int i = 0; i < seg; i++) {
					float a0 = Mth.TWO_PI * i / seg, a1 = Mth.TWO_PI * (i + 1) / seg;
					Vector3f p0 = new Vector3f(c).add(Mth.cos(a0) * rr, 0, Mth.sin(a0) * rr), p1 = new Vector3f(c).add(Mth.cos(a1) * rr, 0, Mth.sin(a1) * rr);
					FxDraw.quad(vc, pose, p0, p1, new Vector3f(p1).add(0, h, 0), new Vector3f(p0).add(0, h, 0), FxDraw.argb(a * 0.6F, glow),
							FxDraw.argb(a * 0.6F, glow), FxDraw.argb(0, glow), FxDraw.argb(0, glow), i / (float) seg, fr[0], (i + 1) / (float) seg, fr[1]);
				}
			});
		}
	}

	// ------------------------------------------------------------------ air comprimé

	static final class Compress extends Effect {
		final Pos at;
		final float radius;
		final FxStyle style;
		final Vector3f[] dirs;

		Compress(double born, Pos at, float radius, float life, FxStyle style, long seed) {
			super(born, life);
			this.at = at;
			this.radius = radius;
			this.style = style;
			RandomSource r = RandomSource.create(seed);
			this.dirs = new Vector3f[18];
			for (int i = 0; i < this.dirs.length; i++) {
				float yaw = r.nextFloat() * Mth.TWO_PI, y = r.nextFloat() * 1.6F - 0.8F;
				float h = Mth.sqrt(1 - y * y);
				this.dirs[i] = new Vector3f(Mth.cos(yaw) * h, y, Mth.sin(yaw) * h);
			}
		}

		@Override
		void draw(FxDraw d, float age) {
			float t = Mth.clamp(age / this.life, 0, 1);
			float a = FxDraw.sm(t * 4) * (1.0F - FxDraw.sm((t - 0.85F) / 0.15F));
			if (a <= 0) return;
			Vector3f c = d.rel(this.at.at(d.partial));
			int glow = this.style.glow, core = this.style.dark() ? this.style.glow : this.style.core;
			float dist = this.radius * (float) Math.pow(1 - FxDraw.sm(t), 1.2) + 0.12F, len = 0.25F + 0.55F * this.radius * (1 - t);
			d.add(FxDraw.STREAK, (pose, vc) -> {
				for (Vector3f dir : this.dirs) {
					Vector3f p0 = new Vector3f(dir).mul(dist + len).add(c), p1 = new Vector3f(dir).mul(dist).add(c);
					FxDraw.line(vc, pose, p0, p1, 0.07F, 0.03F, FxDraw.argb(a * 0.2F, glow), FxDraw.argb(a, core), 0, 1, 0, 1);
				}
			});
			float rr = this.radius * (1 - t) * 1.1F + 0.15F;
			d.add(FxDraw.RING, (pose, vc) -> d.billboard(vc, pose, c, rr, FxDraw.argb(a * 0.55F, glow), 0, 0, 0, 1, 1));
			d.add(FxDraw.GLOW, (pose, vc) -> d.billboard(vc, pose, c, 0.2F + 0.45F * t, FxDraw.argb(a * t, core), 0, 0, 0, 1, 1));
		}
	}

	// ------------------------------------------------------------------ tornade

	static final class Tornado extends Effect {
		final Pos at;
		final float r0, r1, height, spin;
		final FxStyle style;

		Tornado(double born, Pos at, float r0, float r1, float height, float spin, float life, FxStyle style) {
			super(born, life);
			this.at = at;
			this.r0 = r0;
			this.r1 = r1;
			this.height = height;
			this.spin = spin;
			this.style = style;
		}

		@Override
		void draw(FxDraw d, float age) {
			float a = FxDraw.sm(age / 4.0F) * (1.0F - FxDraw.sm((age - (this.life - 8)) / 8.0F));
			if (a <= 0) return;
			funnel(d, d.rel(this.at.at(d.partial)), this.r0, this.r1, this.height, age * this.spin, a, this.style, age);
		}

		/** Entonnoir de bandes de vent en hélice (aussi utilisé par les lames-tornades). */
		static void funnel(FxDraw d, Vector3f c, float r0, float r1, float height, float turn, float a, FxStyle style, float age) {
			int bands = 5, m = 18;
			float[] fr = FxDraw.frame((int) (age * 2));
			int glow = style.glow, core = style.dark() ? style.glow : style.core;
			d.add(FxDraw.SLASH, (pose, vc) -> {
				for (int k = 0; k < bands; k++) {
					float phi0 = Mth.TWO_PI * k / bands;
					for (int j = 0; j < m; j++) {
						Vector3f[] p = new Vector3f[2];
						float[] hh = new float[2];
						for (int q = 0; q < 2; q++) {
							float s = (j + q) / (float) m;
							float rad = r0 + (r1 - r0) * (float) Math.pow(s, 1.4);
							float phi = phi0 + (j + q) * 0.42F + turn;
							p[q] = new Vector3f(c).add(Mth.cos(phi) * rad, height * s, Mth.sin(phi) * rad);
							hh[q] = 0.2F + 0.55F * s;
						}
						float s0 = j / (float) m, s1 = (j + 1) / (float) m;
						int c0 = FxDraw.argb(a * (0.6F - 0.35F * s0), glow), c1 = FxDraw.argb(a * (0.6F - 0.35F * s1), glow);
						FxDraw.quad(vc, pose, p[0], p[1], new Vector3f(p[1]).add(0, hh[1], 0), new Vector3f(p[0]).add(0, hh[0], 0), c0, c1,
								FxDraw.argb(0, glow), FxDraw.argb(0, glow), s0, fr[0], s1, fr[1]);
					}
				}
			});
			// cœurs vifs : une ligne par bande, face caméra
			d.add(FxDraw.GLOW, (pose, vc) -> {
				for (int k = 0; k < bands; k += 2) {
					List<Vector3f> pts = new ArrayList<>();
					float[] w = new float[m + 1];
					int[] col = new int[m + 1];
					float phi0 = Mth.TWO_PI * k / bands + 0.3F;
					for (int j = 0; j <= m; j++) {
						float s = j / (float) m;
						float rad = r0 + (r1 - r0) * (float) Math.pow(s, 1.4);
						float phi = phi0 + j * 0.42F + turn;
						pts.add(new Vector3f(c).add(Mth.cos(phi) * rad, height * s + 0.15F, Mth.sin(phi) * rad));
						w[j] = 0.06F + 0.05F * s;
						col[j] = FxDraw.argb(a * 0.8F * (1 - s * 0.6F), core);
					}
					FxDraw.polyline(vc, pose, pts, w, col, 0.5F, 0.5F, 0, 1);
				}
			});
			// poussière soulevée au pied
			float rb = r0 * 1.8F;
			d.add(FxDraw.RING, (pose, vc) -> FxDraw.quad(vc, pose, new Vector3f(c).add(-rb, 0.05F, -rb), new Vector3f(c).add(rb, 0.05F, -rb),
					new Vector3f(c).add(rb, 0.05F, rb), new Vector3f(c).add(-rb, 0.05F, rb), FxDraw.argb(a * 0.45F, FxStyle.DUST.glow),
					FxDraw.argb(a * 0.45F, FxStyle.DUST.glow), FxDraw.argb(a * 0.45F, FxStyle.DUST.glow), FxDraw.argb(a * 0.45F, FxStyle.DUST.glow),
					0, 0, 1, 1));
		}
	}

	// ------------------------------------------------------------------ esprits

	static final class Spirit extends Effect {
		final Pos at;
		final String animal;
		final float size;
		final Vec3 drift;
		final FxStyle style;

		Spirit(double born, Pos at, String animal, float size, Vec3 drift, float life, FxStyle style) {
			super(born, life);
			this.at = at;
			this.animal = animal;
			this.size = size;
			this.drift = drift;
			this.style = style;
		}

		@Override
		void draw(FxDraw d, float age) {
			float a = FxDraw.sm(age / 3.0F) * (1.0F - FxDraw.sm((age - (this.life - 6)) / 6.0F));
			if (a <= 0) return;
			float scale = this.size * (0.75F + 0.35F * FxDraw.sm(age / (this.life * 0.6F)));
			Vector3f c = d.rel(this.at.at(d.partial).add(this.drift.scale(age)));
			int tint = FxDraw.mix(this.style.glow, 0xFFFFFF, this.style.dark() ? 0.0F : 0.3F);
			float flicker = 0.9F + 0.1F * Mth.sin(age * 2.3F);
			d.add(FxDraw.spirit(this.animal), (pose, vc) -> {
				d.billboard(vc, pose, c, scale * 0.62F, FxDraw.argb(a * 0.32F, this.style.glow), 0, 0, 0, 1, 1);
				d.billboard(vc, pose, c, scale * 0.5F, FxDraw.argb(a * 0.9F * flicker, tint), 0, 0, 0, 1, 1);
			});
		}
	}

	/** Dragon spectral : un corps en ruban qui suit une trajectoire (spirale montante ou élan vers l'avant), tête dessinée. */
	static final class Dragon extends Effect {
		final Pos at;
		final Basis basis;
		final boolean spiral;
		final float radius, height, size;
		final FxStyle style;

		Dragon(double born, Pos at, Basis basis, boolean spiral, float radius, float height, float size, float life, FxStyle style) {
			super(born, life);
			this.at = at;
			this.basis = basis;
			this.spiral = spiral;
			this.radius = radius;
			this.height = height;
			this.size = size;
			this.style = style;
		}

		Vec3 path(Vec3 o, float t) {
			float k = Mth.clamp(t / this.life, 0, 1);
			if (this.spiral) {
				float phi = k * Mth.TWO_PI * 1.6F;
				return o.add(Mth.cos(phi) * this.radius, this.height * k + 0.4, Mth.sin(phi) * this.radius);
			}
			Vec3 b = this.basis.moved(o).at(this.radius * k, Mth.sin(k * Mth.TWO_PI) * 0.9F, 1.2F + this.height * Mth.sin(k * Mth.PI));
			return b;
		}

		@Override
		void draw(FxDraw d, float age) {
			float a = FxDraw.sm(age / 3.0F) * (1.0F - FxDraw.sm((age - (this.life - 6)) / 6.0F));
			if (a <= 0) return;
			Vec3 o = this.at.at(d.partial);
			int n = 28;
			List<Vector3f> pts = new ArrayList<>();
			float[] w = new float[n];
			int[] col = new int[n], core = new int[n];
			float[] wc = new float[n];
			for (int i = 0; i < n; i++) {
				float t = age - i * 0.32F;
				pts.add(d.rel(path(o, Math.max(0, t))));
				float s = i / (float) (n - 1);
				w[i] = this.size * (0.5F - 0.42F * s);
				wc[i] = w[i] * 0.3F;
				col[i] = FxDraw.argb(a * (0.75F - 0.5F * s), this.style.glow);
				core[i] = FxDraw.argb(a * (0.8F - 0.6F * s), this.style.dark() ? this.style.glow : this.style.core);
			}
			float[] fr = FxDraw.frame((int) (age * 1.5F));
			d.add(FxDraw.SLASH, (pose, vc) -> FxDraw.polyline(vc, pose, pts, w, col, 0, 1, fr[0], fr[1]));
			d.add(FxDraw.GLOW, (pose, vc) -> FxDraw.polyline(vc, pose, pts, wc, core, 0.5F, 0.5F, 0, 1));
			// tête : tournée du côté où le dragon file à l'écran
			Vector3f head = pts.get(0), next = pts.get(2);
			Vector3f screenRight = new Vector3f(1, 0, 0).rotate(d.camRot);
			boolean flip = new Vector3f(head).sub(next).dot(screenRight) < 0;
			float hs = this.size * 0.75F;
			int tint = FxDraw.mix(this.style.glow, 0xFFFFFF, this.style.dark() ? 0.0F : 0.3F);
			d.add(FxDraw.spirit("dragon"), (pose, vc) -> d.billboard(vc, pose, head, hs, FxDraw.argb(a * 0.95F, tint), 0, flip ? 1 : 0, 0, flip ? 0 : 1, 1));
		}
	}

	// ------------------------------------------------------------------ sol fendu

	static final class Fissure extends Effect {
		final List<Vec3> pts;
		final float width, grow;
		final FxStyle glow;

		Fissure(double born, List<Vec3> pts, float width, float grow, float life, FxStyle glow) {
			super(born, life);
			this.pts = pts;
			this.width = width;
			this.grow = grow;
			this.glow = glow;
		}

		/** Points posés sur le relief, de start sur length blocs dans la direction dir (s'arrête au vide). */
		static List<Vec3> trace(ClientLevel level, Vec3 start, Vector3f dir, float length, long seed) {
			List<Vec3> out = new ArrayList<>();
			RandomSource r = RandomSource.create(seed);
			Vector3f side = new Vector3f(-dir.z, 0, dir.x).normalize();
			double y = start.y;
			float jag = 0;
			for (float s = 0; s <= length; s += 0.5F) {
				jag = Mth.clamp(jag + (r.nextFloat() - 0.5F) * 0.35F, -0.6F, 0.6F);
				double x = start.x + dir.x * s + side.x * jag, z = start.z + dir.z * s + side.z * jag;
				Double gy = groundY(level, x, y, z);
				if (gy == null) break;
				y = gy;
				out.add(new Vec3(x, gy + 0.02, z));
			}
			return out;
		}

		/** Hauteur du sol sous (x, y, z) : cherche de 2 blocs au-dessus à 4 blocs au-dessous. */
		static Double groundY(ClientLevel level, double x, double y, double z) {
			BlockPos.MutableBlockPos bp = new BlockPos.MutableBlockPos(Mth.floor(x), Mth.floor(y) + 2, Mth.floor(z));
			for (int k = 0; k < 7; k++) {
				BlockPos below = bp.below();
				if (!level.getBlockState(below).getCollisionShape(level, below).isEmpty() && level.getBlockState(bp).getCollisionShape(level, bp).isEmpty()) {
					return (double) bp.getY();
				}
				bp.move(0, -1, 0);
			}
			return null;
		}

		@Override
		void draw(FxDraw d, float age) {
			int n = this.pts.size();
			if (n < 2) return;
			int shown = Math.max(2, Math.min(n, (int) Math.ceil(n * FxDraw.sm(age / this.grow))));
			float a = 1.0F - FxDraw.sm((age - (this.life - 15)) / 15.0F);
			if (a <= 0) return;
			List<Vector3f> p = new ArrayList<>(shown);
			for (int i = 0; i < shown; i++) p.add(d.rel(this.pts.get(i)));
			float[] w = new float[shown];
			for (int i = 0; i < shown; i++) w[i] = this.width * (0.35F + 0.65F * Mth.sin(Mth.PI * (i + 0.5F) / n)) * (0.8F + 0.2F * Mth.sin(i * 2.1F));
			d.add(FxDraw.CRACK, (pose, vc) -> strip(vc, pose, p, w, FxDraw.argb(a * 0.92F, 0x15100C), 0, 1));
			if (this.glow != null) {
				float[] wg = new float[shown];
				for (int i = 0; i < shown; i++) wg[i] = w[i] * 0.4F;
				int g = this.glow.glow;
				d.add(FxDraw.GLOW, (pose, vc) -> strip(vc, pose, p, wg, FxDraw.argb(a * 0.75F, g), 0.5F, 0.5F));
			}
		}

		/** Bande posée à plat le long des points (largeur par point) ; u fixe ou le long, v en travers. */
		static void strip(com.mojang.blaze3d.vertex.VertexConsumer vc, com.mojang.blaze3d.vertex.PoseStack.Pose pose, List<Vector3f> p, float[] w,
				int color, float uA, float uB) {
			int n = p.size();
			for (int i = 0; i < n - 1; i++) {
				Vector3f a = p.get(i), b = p.get(i + 1);
				Vector3f dir = new Vector3f(b).sub(a);
				Vector3f side = new Vector3f(-dir.z, 0, dir.x);
				if (side.lengthSquared() < 1e-8F) continue;
				side.normalize();
				Vector3f sa = new Vector3f(side).mul(w[i] * 0.5F), sb = new Vector3f(side).mul(w[i + 1] * 0.5F);
				float u0 = uA == uB ? uA : (i % 2) * 1.0F, u1 = uA == uB ? uB : ((i + 1) % 2) * 1.0F;
				FxDraw.quad(vc, pose, new Vector3f(a).sub(sa), new Vector3f(b).sub(sb), new Vector3f(b).add(sb), new Vector3f(a).add(sa), color, color,
						color, color, u0, 0, u1, 1);
			}
		}
	}

	// ------------------------------------------------------------------ éclats et marques

	static final class Flash extends Effect {
		final Vec3 c;
		final float size;
		final int color;

		Flash(double born, Vec3 c, float size, float life, int color) {
			super(born, life);
			this.c = c;
			this.size = size;
			this.color = color;
		}

		@Override
		void draw(FxDraw d, float age) {
			float t = age / this.life;
			float a = 1.0F - FxDraw.sm(t);
			if (a <= 0) return;
			Vector3f c = d.rel(this.c);
			float s = this.size * (0.6F + 0.8F * FxDraw.sm(t * 2));
			d.add(FxDraw.GLOW, (pose, vc) -> {
				d.billboard(vc, pose, c, s, FxDraw.argb(a * 0.85F, this.color), 0, 0, 0, 1, 1);
				d.billboard(vc, pose, c, s * 0.4F, FxDraw.argb(a, 0xFFFFFF), 0, 0, 0, 1, 1);
			});
			d.add(FxDraw.STREAK, (pose, vc) -> {
				for (int k = 0; k < 4; k++) {
					float ang = k * Mth.HALF_PI + 0.4F;
					Vector3f dir = new Vector3f(Mth.cos(ang), Mth.sin(ang), 0).rotate(d.camRot).mul(s * 1.8F);
					FxDraw.line(vc, pose, new Vector3f(c).sub(dir), new Vector3f(c).add(dir), s * 0.12F, s * 0.12F, FxDraw.argb(a * 0.9F, this.color),
							FxDraw.argb(a * 0.9F, this.color), 0, 1, 0, 1);
				}
			});
		}
	}

	/** Trait de coupe resté sur une cible (coupe à retardement) : fin, vif, il clignote avant de s'ouvrir. */
	static final class Mark extends Effect {
		final Vec3 c;
		final Vector3f dir;
		final float size;
		final FxStyle style;

		Mark(double born, Vec3 c, Vector3f dir, float size, float life, FxStyle style) {
			super(born, life);
			this.c = c;
			this.dir = dir;
			this.size = size;
			this.style = style;
		}

		@Override
		void draw(FxDraw d, float age) {
			float grow = FxDraw.sm(age / 1.5F);
			float a = (0.75F + 0.25F * Mth.sin(age * 3.1F)) * (1.0F - FxDraw.sm((age - (this.life - 3)) / 3.0F));
			if (a <= 0) return;
			Vector3f c = d.rel(this.c);
			Vector3f side = new Vector3f(-this.dir.z, 0, this.dir.x).normalize();
			Vector3f slant = new Vector3f(side).mul(0.8F).add(0, 0.6F, 0).normalize().mul(this.size * 0.55F * grow);
			int core = this.style.dark() ? this.style.glow : this.style.core;
			d.add(FxDraw.GLOW, (pose, vc) -> FxDraw.line(vc, pose, new Vector3f(c).sub(slant), new Vector3f(c).add(slant), 0.05F, 0.05F,
					FxDraw.argb(a, core), FxDraw.argb(a, core), 0.5F, 0.5F, 0, 1));
			d.add(FxDraw.STREAK, (pose, vc) -> FxDraw.line(vc, pose, new Vector3f(c).sub(slant), new Vector3f(c).add(slant), 0.22F, 0.22F,
					FxDraw.argb(a * 0.5F, this.style.glow), FxDraw.argb(a * 0.5F, this.style.glow), 0, 1, 0, 1));
		}
	}
}
