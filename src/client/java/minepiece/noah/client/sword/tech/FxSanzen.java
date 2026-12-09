package minepiece.noah.client.sword.tech;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import minepiece.noah.MinePiece;
import minepiece.noah.client.haki.lightning.HakiLightningRenderer;
import minepiece.noah.sword.tech.TechNet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Effets du Santoryu Ogi : Sanzen Sekai (fiche sword_tech/sanzen_sekai.json, entrées "sz_..."), textures générées par
 * tools/blender/sanzen_sekai/sz_textures.py (assets/minepiece/textures/fx/sword/sanzen). Positions en blocs dans le
 * repère de la technique (avant, droite, haut) depuis les pieds ; directions "normal" / "start" en (avant, droite, haut).
 * <pre>
 *  sz_vortex  (fenêtre from..to, peak, fade, swords) : disques de souffle construits à partir des VRAIES lames (traînées
 *             notées par SwordGearLayer) : axe, cône (lames inclinées), vitesse de rotation ; flou de rotation
 *             (rotating_slash) + pression d'air (windmill_pressure), intensité selon la vitesse réelle des lames
 *  sz_speed   (fenêtre) : lignes de vitesse (speed_lines) autour du corps, selon sa vitesse réelle
 *  sz_arc     grand arc de coupe 3D (triple_slash) : plan "normal", direction de départ "start", balayage "sweep" (degrés,
 *             à partir de "from"), radius, width, grow (ticks), hold, life, delay, follow (suit le joueur pendant ce
 *             nombre de ticks puis reste en place)
 *  sz_wave    onde de pression (air_compression) dans le plan de normale "normal" : radius, thick, life, delay
 *  sz_flash   éclat d'impact (impact_flash) : size, life, delay
 *  sz_sparks  étincelles métalliques (metallic_sparks) : count, speed, life, delay
 *  sz_dust    bouffées de poussière au sol (ground_dust) : count, radius, size, life, rise
 *  sz_glow    halo crépitant du Haki des Rois (haki_lightning_glow), au bout d'une lame ("sword") ou à la position ;
 *             bolts : nombre d'éclairs (moteur du Galaxy Impact : HakiLightningRenderer)
 * </pre>
 * Palette : normale #FFFFFF #CFDCE8 #8FCEFF #467CA8 #172B48 ; Haki #080509 #75000C #FF1838.
 */
final class FxSanzen {
	private FxSanzen() {}

	static final Identifier ROTATING = tex("rotating_slash"), PRESSURE = tex("windmill_pressure"), TRIPLE = tex("triple_slash"),
			AIR = tex("air_compression"), SPEED = tex("speed_lines"), FLASH = tex("impact_flash"), SPARK = tex("metallic_sparks"),
			DUST = tex("ground_dust"), KING_GLOW = tex("haki_lightning_glow");

	static Identifier tex(String name) {
		return MinePiece.id("textures/fx/sword/sanzen/" + name + ".png");
	}

	/** Teintes : cœur, lumière, lueur, acier, nuit. Haki (Armement ou Rois) : noir bordé de rouge. */
	record Pal(int core, int light, int glow, int steel, int night, boolean haki) {
		static final Pal NORMAL = new Pal(0xFFFFFF, 0xCFDCE8, 0x8FCEFF, 0x467CA8, 0x172B48, false);
		static final Pal HAKI = new Pal(0x080509, 0x75000C, 0xFF1838, 0x75000C, 0x080509, true);

		static Pal of(int flags) {
			return (flags & (TechNet.F_ARMAMENT | TechNet.F_KING)) != 0 ? HAKI : NORMAL;
		}
	}

	// ------------------------------------------------------------------ déclenchement (tick de la fiche)

	static void fire(ClientLevel level, Entity e, TechClient.Active a, JsonObject o, String type, int rep, double now, RandomSource r) {
		FxEffects.Basis basis = FxEffects.Basis.of(e.position(), a.yaw());
		Pal pal = Pal.of(a.flags());
		float fwd = SwordFx.num(o, "forward", 0), side = SwordFx.num(o, "side", 0), up = SwordFx.num(o, "height", 0);
		double born = now + SwordFx.num(o, "delay", 0);
		switch (type) {
			case "sz_arc" -> {
				Vector3f n = dir(basis, o, "normal", 0, 0, 1), s = dir(basis, o, "start", 1, 0, 0);
				s.sub(new Vector3f(n).mul(s.dot(n))).normalize();
				Vector3f t = new Vector3f(n).cross(s).normalize();
				float follow = SwordFx.num(o, "follow", 0);
				FxEffects.Pos at = follow > 0 ? following(e, a.yaw(), fwd, side, up, born + follow) : FxEffects.Pos.fixed(basis.at(fwd, side, up));
				SwordFx.add(new Arc(born, at, s, t, SwordFx.num(o, "radius", 3.4F), SwordFx.num(o, "width", 0.9F), SwordFx.num(o, "from", 0),
						SwordFx.num(o, "sweep", 180), SwordFx.num(o, "grow", 4), SwordFx.num(o, "hold", 6), SwordFx.num(o, "life", 18), pal));
			}
			case "sz_wave" -> {
				Vector3f n = dir(basis, o, "normal", 0, 0, 1);
				Vector3f ax = Math.abs(n.y) > 0.9F ? new Vector3f(basis.f()) : new Vector3f(0, 1, 0);
				ax.sub(new Vector3f(n).mul(ax.dot(n))).normalize();
				Vector3f bx = new Vector3f(n).cross(ax).normalize();
				SwordFx.add(new Wave(born, basis.at(fwd, side, up), ax, bx, SwordFx.num(o, "radius", 6), SwordFx.num(o, "thick", 1.2F),
						SwordFx.num(o, "life", 12), pal));
			}
			case "sz_flash" -> SwordFx.add(new Flash(born, basis.at(fwd, side, up), SwordFx.num(o, "size", 2.5F), SwordFx.num(o, "life", 5), pal,
					r.nextFloat() * Mth.TWO_PI));
			case "sz_sparks" -> SwordFx.add(new Sparks(born, basis.at(fwd, side, up), basis, (int) SwordFx.num(o, "count", 16),
					SwordFx.num(o, "speed", 0.35F), SwordFx.num(o, "life", 9), pal, a.seed() * 31L + rep + o.hashCode()));
			case "sz_dust" -> {
				Vec3 p = basis.at(fwd, side, 0);
				Double g = FxEffects.Fissure.groundY(level, p.x, p.y + 1.0, p.z);
				if (g != null) p = new Vec3(p.x, g, p.z);
				SwordFx.add(new Dust(born, p, (int) SwordFx.num(o, "count", 8), SwordFx.num(o, "radius", 0.8F), SwordFx.num(o, "size", 0.9F),
						SwordFx.num(o, "life", 16), SwordFx.num(o, "rise", 0.02F), a.seed() * 17L + rep * 5L + o.hashCode()));
			}
			case "sz_glow" -> {
				int sword = (int) SwordFx.num(o, "sword", -1);
				Vec3 tip = sword >= 0 ? SwordFx.tip(e.getId(), sword) : null;
				Vec3 p = tip != null ? tip : basis.at(fwd, side, up);
				SwordFx.add(new Glow(born, sword >= 0 ? partial -> {
					Vec3 q = SwordFx.tip(e.getId(), sword);
					return q != null ? q : p;
				} : FxEffects.Pos.fixed(p), SwordFx.num(o, "size", 1.2F), SwordFx.num(o, "life", 8)));
				int bolts = (int) SwordFx.num(o, "bolts", 0);
				float len = SwordFx.num(o, "length", 2.2F);
				for (int k = 0; k < bolts; k++) {
					Vec3 d = new Vec3(r.nextFloat() - 0.5, r.nextFloat() * 0.9 - 0.3, r.nextFloat() - 0.5).normalize().scale(len * (0.6 + 0.4 * r.nextFloat()));
					HakiLightningRenderer.between(p, p.add(d), 0.06F, 6, 1.4F, 3, 0.9F, a.seed() + rep * 41 + k);
				}
			}
			default -> {}
		}
	}

	/** Direction (avant, droite, haut) de l'entrée, dans le monde. */
	private static Vector3f dir(FxEffects.Basis b, JsonObject o, String key, float f, float r, float u) {
		if (o.has(key) && o.get(key).isJsonArray()) {
			JsonArray v = o.getAsJsonArray(key);
			f = v.get(0).getAsFloat();
			r = v.get(1).getAsFloat();
			u = v.get(2).getAsFloat();
		}
		Vector3f out = new Vector3f(b.f()).mul(f).add(new Vector3f(b.r()).mul(r)).add(new Vector3f(b.u()).mul(u));
		return out.lengthSquared() < 1e-8F ? new Vector3f(0, 1, 0) : out.normalize();
	}

	/** Suit le joueur (interpolé) jusqu'à until, puis reste à la dernière position. */
	private static FxEffects.Pos following(Entity e, float yaw, float fwd, float side, float up, double until) {
		Vec3[] last = new Vec3[1];
		return partial -> {
			ClientLevel level = Minecraft.getInstance().level;
			double now = level == null ? until : level.getGameTime() + partial;
			if (last[0] == null || now <= until) last[0] = FxEffects.Basis.of(e.getPosition(partial), yaw).at(fwd, side, up);
			return last[0];
		};
	}

	// ------------------------------------------------------------------ fenêtres dessinées à chaque image

	static void draw(FxDraw d, Collection<SwordFx.Timeline> timelines, Map<Integer, SwordFx.Trail[]> trails) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) return;
		for (SwordFx.Timeline tl : timelines) {
			double age = d.now - tl.a.start();
			Pal pal = Pal.of(tl.a.flags());
			for (JsonObject o : tl.specs) {
				String type = SwordFx.str(o, "type", "");
				if (!type.equals("sz_vortex") && !type.equals("sz_speed")) continue;
				if (!SwordFx.hakiOk(o, tl.a.flags())) continue;
				float from = SwordFx.num(o, "from", 0), to = SwordFx.num(o, "to", 0), fade = SwordFx.num(o, "fade", 2);
				if (age < from || age > to + fade) continue;
				float peak = SwordFx.num(o, "peak", from + 4);
				float env = FxDraw.sm((float) (age - from) / Math.max(0.5F, peak - from)) * (1.0F - FxDraw.sm((float) (age - to) / fade));
				if (env <= 0.01F) continue;
				if (type.equals("sz_vortex")) {
					SwordFx.Trail[] t = trails.get(tl.a.entity());
					if (t == null) continue;
					JsonArray sw = o.has("swords") && o.get("swords").isJsonArray() ? o.getAsJsonArray("swords") : null;
					for (int k = 0; k < 3; k++) {
						if (t[k] == null || (sw != null && !contains(sw, k))) continue;
						vortex(d, t[k], env, pal, k);
					}
				} else {
					Entity e = level.getEntity(tl.a.entity());
					if (e != null) speed(d, e, tl.a, env, pal);
				}
			}
		}
	}

	private static boolean contains(JsonArray a, int k) {
		for (JsonElement e : a) if (e.getAsInt() == k) return true;
		return false;
	}

	/**
	 * Disque de souffle d'une lame en moulinet, mesuré sur ses dernières positions : moyeu (garde), axe (somme des
	 * produits vectoriels des directions successives), cône (les lames sont inclinées vers l'avant), vitesse angulaire.
	 */
	private static void vortex(FxDraw d, SwordFx.Trail t, float env, Pal pal, int k) {
		List<double[]> pts = new ArrayList<>();
		Iterator<double[]> it = t.samples.descendingIterator();
		double total = 0;
		Vector3f prev = null;
		while (it.hasNext()) {
			double[] q = it.next();
			if (d.now - q[0] > 3.0) break;
			Vector3f dir = new Vector3f((float) (q[4] - q[1]), (float) (q[5] - q[2]), (float) (q[6] - q[3]));
			if (prev != null) total += prev.angle(dir);
			prev = dir;
			pts.add(q);
			if (total > Mth.TWO_PI) break;
		}
		if (pts.size() < 3) return;
		double[] last = pts.get(0), first = pts.get(pts.size() - 1);
		double dt = last[0] - first[0];
		if (dt < 0.05) return;
		float omega = (float) (total / dt);   // radians par tick
		float speed = FxDraw.sm((omega - 0.5F) / 1.6F);
		float inten = env * speed;
		if (inten < 0.02F) return;
		java.util.Collections.reverse(pts);   // ordre chronologique, puis arcs resserrés entre les images
		List<double[]> ds = SwordFx.dense(pts, 0.2F);
		Vector3f n = new Vector3f();
		Vector3f[] dirs = new Vector3f[ds.size()];
		for (int i = 0; i < ds.size(); i++) {
			double[] q = ds.get(ds.size() - 1 - i);   // dirs[0] = la plus récente
			dirs[i] = new Vector3f((float) (q[4] - q[1]), (float) (q[5] - q[2]), (float) (q[6] - q[3]));
		}
		for (int i = dirs.length - 1; i > 0; i--) n.add(new Vector3f(dirs[i]).cross(dirs[i - 1]));   // du plus ancien au plus récent
		if (n.lengthSquared() < 1e-8F) return;
		n.normalize();
		float hs = 0, rs = 0;
		for (Vector3f v : dirs) {
			float a = v.dot(n);
			hs += a;
			rs += new Vector3f(v).sub(new Vector3f(n).mul(a)).length();
		}
		final float h = hs / dirs.length, rho = rs / dirs.length;
		if (rho < 0.3F) return;
		Vector3f p1 = new Vector3f(dirs[0]).sub(new Vector3f(n).mul(dirs[0].dot(n))).normalize();   // vers la lame actuelle
		Vector3f p2 = new Vector3f(n).cross(p1);
		Vector3f hub = d.rel(new Vec3(last[1], last[2], last[3]));
		int seg = 40;
		float rIn = 0.16F, rOut = 1.04F;
		// flou de rotation : un tour complet derrière la lame, de plus en plus pâle
		int cBlur = pal.haki ? pal.night : pal.light, cEdge = pal.haki ? pal.glow : pal.core;
		float[] fr = FxDraw.frame(k + (int) (d.now * 3));
		d.add(ROTATING, (pose, vc) -> {
			for (int i = 0; i < seg; i++) {
				float b0 = i / (float) seg, b1 = (i + 1) / (float) seg;
				Vector3f o0 = conePoint(hub, p1, p2, n, -b0 * Mth.TWO_PI, rOut * rho, rOut * h), o1 = conePoint(hub, p1, p2, n, -b1 * Mth.TWO_PI, rOut * rho, rOut * h);
				Vector3f i0 = conePoint(hub, p1, p2, n, -b0 * Mth.TWO_PI, rIn * rho, rIn * h), i1 = conePoint(hub, p1, p2, n, -b1 * Mth.TWO_PI, rIn * rho, rIn * h);
				float a0 = inten * 0.85F * (1.0F - b0 * 0.6F), a1 = inten * 0.85F * (1.0F - b1 * 0.6F);
				FxDraw.quad(vc, pose, i0, i1, o1, o0, FxDraw.argb(a0, cBlur), FxDraw.argb(a1, cBlur), FxDraw.argb(a1, cEdge), FxDraw.argb(a0, cEdge),
						b0, fr[0], b1, fr[1]);
			}
		});
		// pression d'air : disque entier qui tourne lentement dans l'autre sens
		float scroll = (float) (d.now * 0.07 * (k == 0 ? 1 : -1));
		int cAir = pal.haki ? pal.light : pal.glow;
		d.add(PRESSURE, (pose, vc) -> {
			for (int i = 0; i < seg; i++) {
				float th0 = i / (float) seg * Mth.TWO_PI, th1 = (i + 1) / (float) seg * Mth.TWO_PI;
				Vector3f o0 = conePoint(hub, p1, p2, n, th0, 1.1F * rho, 1.1F * h), o1 = conePoint(hub, p1, p2, n, th1, 1.1F * rho, 1.1F * h);
				Vector3f i0 = conePoint(hub, p1, p2, n, th0, 0.1F * rho, 0.1F * h), i1 = conePoint(hub, p1, p2, n, th1, 0.1F * rho, 0.1F * h);
				int c = FxDraw.argb(inten * 0.42F, cAir);
				FxDraw.quad(vc, pose, i0, i1, o1, o0, c, c, c, c, i / (float) seg + scroll, 0, (i + 1) / (float) seg + scroll, 1);
			}
		});
	}

	private static Vector3f conePoint(Vector3f hub, Vector3f p1, Vector3f p2, Vector3f n, float th, float r, float along) {
		return new Vector3f(hub).add(new Vector3f(p1).mul(Mth.cos(th) * r)).add(new Vector3f(p2).mul(Mth.sin(th) * r)).add(new Vector3f(n).mul(along));
	}

	/** Lignes de vitesse : traits le long de la course, derrière et autour du corps, selon la vitesse réelle. */
	private static void speed(FxDraw d, Entity e, TechClient.Active a, float env, Pal pal) {
		double vx = e.getX() - e.xo, vz = e.getZ() - e.zo;
		float v = (float) Math.sqrt(vx * vx + vz * vz);
		float inten = env * FxDraw.sm((v - 0.12F) / 0.35F);
		if (inten < 0.02F) return;
		FxEffects.Basis b = FxEffects.Basis.of(e.getPosition(d.partial), a.yaw());
		RandomSource r = RandomSource.create(a.seed() * 7L + 3);
		int lines = 18;
		int col = pal.haki ? pal.glow : pal.light;
		List<Vector3f[]> segs = new ArrayList<>();
		float[] al = new float[lines], wd = new float[lines];
		int[] frames = new int[lines];
		for (int i = 0; i < lines; i++) {
			float ang = r.nextFloat() * Mth.TWO_PI, rad = 0.55F + r.nextFloat() * 0.9F;
			float len = (1.2F + r.nextFloat() * 2.4F) * (0.5F + 0.5F * inten);
			float phase = (float) ((d.now * (0.9 + r.nextFloat() * 0.6) + r.nextFloat()) % 1.0);
			float back = 0.2F + phase * 2.2F;
			float side = Mth.cos(ang) * rad, up = 1.0F + Mth.sin(ang) * rad * 0.8F;
			Vector3f head = d.rel(b.at(-back + 0.6F, side, up)), tail = d.rel(b.at(-back + 0.6F - len, side, up));
			segs.add(new Vector3f[] {tail, head});
			al[i] = inten * (1.0F - phase) * 0.8F;
			wd[i] = 0.03F + r.nextFloat() * 0.05F;
			frames[i] = r.nextInt(4);
		}
		d.add(SPEED, (pose, vc) -> {
			for (int i = 0; i < segs.size(); i++) {
				float[] fr = FxDraw.frame(frames[i]);
				Vector3f[] s = segs.get(i);
				FxDraw.line(vc, pose, s[0], s[1], wd[i], wd[i], FxDraw.argb(0, col), FxDraw.argb(al[i], col), 0, 1, fr[0], fr[1]);
			}
		});
	}

	// ------------------------------------------------------------------ effets ponctuels

	/** Grand arc de coupe en 3D : bande dans le plan, bande sur la tranche (visible de profil) et liseré vif. */
	static final class Arc extends FxEffects.Effect {
		final FxEffects.Pos at;
		final Vector3f e0, e1, n;
		final float radius, width, th0, sweep, grow, hold;
		final Pal pal;

		Arc(double born, FxEffects.Pos at, Vector3f e0, Vector3f e1, float radius, float width, float th0, float sweep, float grow, float hold,
				float life, Pal pal) {
			super(born, life);
			this.at = at;
			this.e0 = e0;
			this.e1 = e1;
			this.n = new Vector3f(e0).cross(e1).normalize();
			this.radius = radius;
			this.width = width;
			this.th0 = th0;
			this.sweep = sweep;
			this.grow = grow;
			this.hold = hold;
			this.pal = pal;
		}

		@Override
		void draw(FxDraw d, float age) {
			if (age < 0) return;
			float head = FxDraw.sm(age / this.grow);
			float rest = Math.max(1.0F, this.life - this.grow - this.hold);
			float fade = 1.0F - FxDraw.sm((age - this.grow - this.hold) / rest);
			if (fade <= 0.0F || head <= 0.001F) return;
			Vector3f c = d.rel(this.at.at(d.partial));
			int n = Math.max(4, (int) Math.ceil(56 * head));
			List<Vector3f> outer = new ArrayList<>(), inner = new ArrayList<>(), up = new ArrayList<>(), down = new ArrayList<>();
			float[] alpha = new float[n + 1], lw = new float[n + 1];
			float burst = 1.0F + 0.3F * (1.0F - FxDraw.sm((age - this.grow) / 3.0F));
			for (int i = 0; i <= n; i++) {
				float s = head * i / n;
				float th = (this.th0 + this.sweep * s) * Mth.DEG_TO_RAD;
				Vector3f dir = new Vector3f(this.e0).mul(Mth.cos(th)).add(new Vector3f(this.e1).mul(Mth.sin(th)));
				float prof = (float) Math.pow(Math.max(0.0F, Mth.sin(Mth.PI * s)), 0.45);
				float w = this.width * prof * burst;
				Vector3f o = new Vector3f(dir).mul(this.radius).add(c);
				outer.add(o);
				inner.add(new Vector3f(dir).mul(this.radius - w).add(c));
				up.add(new Vector3f(o).add(new Vector3f(this.n).mul(w * 0.22F)).sub(new Vector3f(dir).mul(w * 0.1F)));
				down.add(new Vector3f(o).sub(new Vector3f(this.n).mul(w * 0.22F)).sub(new Vector3f(dir).mul(w * 0.1F)));
				alpha[i] = fade * (0.6F + 0.4F * FxDraw.sm(1.0F - (head - s) * 1.4F));
				lw[i] = Math.max(0.02F, this.width * 0.11F * prof);
			}
			float[] fr = FxDraw.frame((int) (age * 1.5F));
			Pal p = this.pal;
			int band = p.haki ? p.night : p.light, rim = p.haki ? p.glow : p.core, tranche = p.haki ? p.light : p.glow;
			d.add(TRIPLE, (pose, vc) -> {
				for (int i = 0; i < n; i++) {
					float u0 = i / (float) n, u1 = (i + 1) / (float) n;
					FxDraw.quad(vc, pose, outer.get(i), outer.get(i + 1), inner.get(i + 1), inner.get(i), FxDraw.argb(alpha[i], band),
							FxDraw.argb(alpha[i + 1], band), FxDraw.argb(alpha[i + 1] * 0.4F, band), FxDraw.argb(alpha[i] * 0.4F, band), u0, fr[0], u1, fr[1]);
					FxDraw.quad(vc, pose, up.get(i), up.get(i + 1), down.get(i + 1), down.get(i), FxDraw.argb(alpha[i] * 0.7F, tranche),
							FxDraw.argb(alpha[i + 1] * 0.7F, tranche), FxDraw.argb(alpha[i + 1] * 0.7F, tranche), FxDraw.argb(alpha[i] * 0.7F, tranche),
							u0, fr[0], u1, fr[0] + (fr[1] - fr[0]) * 0.25F);
				}
			});
			int[] cols = new int[n + 1];
			for (int i = 0; i <= n; i++) cols[i] = FxDraw.argb(alpha[i], rim);
			d.add(FxDraw.GLOW, (pose, vc) -> FxDraw.polyline(vc, pose, outer, lw, cols, 0.5F, 0.5F, 0.0F, 1.0F));
		}
	}

	/** Onde de pression : anneau qui s'élargit dans un plan (front vif, sillage turbulent). */
	static final class Wave extends FxEffects.Effect {
		final Vec3 c;
		final Vector3f a, b;
		final float radius, thick;
		final Pal pal;

		Wave(double born, Vec3 c, Vector3f a, Vector3f b, float radius, float thick, float life, Pal pal) {
			super(born, life);
			this.c = c;
			this.a = a;
			this.b = b;
			this.radius = radius;
			this.thick = thick;
			this.pal = pal;
		}

		@Override
		void draw(FxDraw d, float age) {
			if (age < 0) return;
			float t = age / this.life;
			float out = 1.0F - (1.0F - Math.min(1.0F, t)) * (1.0F - Math.min(1.0F, t));   // départ rapide, freinage
			float r1 = this.radius * (0.08F + 0.92F * out);
			float r0 = Math.max(0.0F, r1 - this.thick * (1.0F - 0.5F * t));
			float al = 1.0F - FxDraw.sm((t - 0.2F) / 0.8F);
			if (al <= 0.0F) return;
			Vector3f c = d.rel(this.c);
			int seg = 48;
			int front = this.pal.haki ? this.pal.glow : this.pal.core, back = this.pal.haki ? this.pal.night : this.pal.glow;
			d.add(AIR, (pose, vc) -> {
				for (int i = 0; i < seg; i++) {
					float th0 = Mth.TWO_PI * i / seg, th1 = Mth.TWO_PI * (i + 1) / seg;
					Vector3f d0 = new Vector3f(this.a).mul(Mth.cos(th0)).add(new Vector3f(this.b).mul(Mth.sin(th0)));
					Vector3f d1 = new Vector3f(this.a).mul(Mth.cos(th1)).add(new Vector3f(this.b).mul(Mth.sin(th1)));
					float u0 = 4.0F * i / seg, u1 = 4.0F * (i + 1) / seg;
					FxDraw.quad(vc, pose, new Vector3f(d0).mul(r1).add(c), new Vector3f(d1).mul(r1).add(c), new Vector3f(d1).mul(r0).add(c),
							new Vector3f(d0).mul(r0).add(c), FxDraw.argb(al, front), FxDraw.argb(al, front), FxDraw.argb(al * 0.5F, back),
							FxDraw.argb(al * 0.5F, back), u0, 0, u1, 1);
				}
			});
		}
	}

	/** Éclat d'impact face caméra (deux couches tournées). */
	static final class Flash extends FxEffects.Effect {
		final Vec3 c;
		final float size, roll;
		final Pal pal;

		Flash(double born, Vec3 c, float size, float life, Pal pal, float roll) {
			super(born, life);
			this.c = c;
			this.size = size;
			this.pal = pal;
			this.roll = roll;
		}

		@Override
		void draw(FxDraw d, float age) {
			if (age < 0) return;
			float t = age / this.life;
			float al = 1.0F - FxDraw.sm(t);
			if (al <= 0) return;
			float s = this.size * (0.55F + 0.45F * FxDraw.sm(age / 1.2F)) * 0.5F;
			Vector3f c = d.rel(this.c);
			int c1 = this.pal.haki ? this.pal.glow : this.pal.core, c2 = this.pal.haki ? this.pal.night : this.pal.light;
			d.add(FLASH, (pose, vc) -> {
				d.billboard(vc, pose, c, s, FxDraw.argb(al, c1), this.roll, 0, 0, 1, 1);
				d.billboard(vc, pose, c, s * 1.6F, FxDraw.argb(al * 0.5F, c2), this.roll + 0.7F, 0, 0, 1, 1);
			});
		}
	}

	/** Étincelles métalliques : traits orientés selon la vitesse, freinés et retombant. */
	static final class Sparks extends FxEffects.Effect {
		final Vec3 c;
		final Vector3f[] v;
		final float[] lives;
		final Pal pal;

		Sparks(double born, Vec3 c, FxEffects.Basis b, int count, float speed, float life, Pal pal, long seed) {
			super(born, life + 2);
			this.c = c;
			this.pal = pal;
			RandomSource r = RandomSource.create(seed);
			this.v = new Vector3f[count];
			this.lives = new float[count];
			for (int i = 0; i < count; i++) {
				Vector3f dir = new Vector3f(r.nextFloat() - 0.5F, r.nextFloat() * 0.8F - 0.15F, r.nextFloat() - 0.5F).normalize()
						.add(new Vector3f(b.f()).mul(0.5F)).normalize();
				this.v[i] = dir.mul(speed * (0.4F + 0.9F * r.nextFloat()));
				this.lives[i] = life * (0.5F + 0.5F * r.nextFloat());
			}
		}

		@Override
		void draw(FxDraw d, float age) {
			if (age < 0) return;
			Vector3f c = d.rel(this.c);
			int hot = this.pal.haki ? this.pal.glow : this.pal.core, cool = this.pal.haki ? this.pal.light : this.pal.glow;
			List<Vector3f[]> segs = new ArrayList<>();
			List<int[]> cols = new ArrayList<>();
			for (int i = 0; i < this.v.length; i++) {
				if (age > this.lives[i]) continue;
				float k = age / this.lives[i];
				Vector3f p = pos(c, this.v[i], age), q = pos(c, this.v[i], Math.max(0, age - 0.7F));
				segs.add(new Vector3f[] {q, p});
				float al = 1.0F - FxDraw.sm(k);
				cols.add(new int[] {FxDraw.argb(0, cool), FxDraw.argb(al, FxDraw.mix(hot, cool, k))});
			}
			if (segs.isEmpty()) return;
			d.add(SPARK, (pose, vc) -> {
				for (int i = 0; i < segs.size(); i++) {
					Vector3f[] s = segs.get(i);
					FxDraw.line(vc, pose, s[0], s[1], 0.05F, 0.07F, cols.get(i)[0], cols.get(i)[1], 0, 1, 0, 1);
				}
			});
		}

		private static Vector3f pos(Vector3f c, Vector3f v, float t) {
			float drag = (1.0F - (float) Math.exp(-0.25F * t)) / 0.25F;
			return new Vector3f(c).add(new Vector3f(v).mul(drag)).add(0, -0.03F * t * t, 0);
		}
	}

	/** Bouffées de poussière au sol, poussées vers l'extérieur, qui montent et s'étalent. */
	static final class Dust extends FxEffects.Effect {
		final Vec3 c;
		final float[][] puffs;   // angle, distance, taille, case, vitesse
		final float size, rise;

		Dust(double born, Vec3 c, int count, float radius, float size, float life, float rise, long seed) {
			super(born, life);
			this.c = c;
			this.size = size;
			this.rise = rise;
			RandomSource r = RandomSource.create(seed);
			this.puffs = new float[count][];
			for (int i = 0; i < count; i++) {
				this.puffs[i] = new float[] {r.nextFloat() * Mth.TWO_PI, radius * (0.2F + 0.8F * r.nextFloat()), 0.6F + 0.8F * r.nextFloat(),
						r.nextInt(4), 0.04F + 0.06F * r.nextFloat()};
			}
		}

		@Override
		void draw(FxDraw d, float age) {
			if (age < 0) return;
			float t = age / this.life;
			float al = 0.75F * FxDraw.sm(age / 1.5F) * (1.0F - FxDraw.sm((t - 0.3F) / 0.7F));
			if (al <= 0.01F) return;
			Vector3f c = d.rel(this.c);
			d.add(DUST, (pose, vc) -> {
				for (float[] p : this.puffs) {
					float dist = p[1] + p[4] * age * (1.0F - 0.5F * t);
					Vector3f at = new Vector3f(c).add(Mth.cos(p[0]) * dist, 0.25F + this.rise * age, Mth.sin(p[0]) * dist);
					float half = this.size * p[2] * (0.5F + 0.6F * FxDraw.sm(t * 1.5F)) * 0.5F;
					float[] cell = FxDraw.cell((int) p[3]);
					d.billboard(vc, pose, at, half, FxDraw.argb(al, 0xEDE3D2), p[0], cell[0], cell[1], cell[2], cell[3]);
				}
			});
		}
	}

	/** Halo crépitant du Haki des Rois (au bout d'une lame ou à l'impact). */
	static final class Glow extends FxEffects.Effect {
		final FxEffects.Pos at;
		final float size;

		Glow(double born, FxEffects.Pos at, float size, float life) {
			super(born, life);
			this.at = at;
			this.size = size;
		}

		@Override
		void draw(FxDraw d, float age) {
			if (age < 0) return;
			float t = age / this.life;
			float al = FxDraw.sm(age / 0.8F) * (1.0F - FxDraw.sm(t)) * (0.75F + 0.25F * Mth.sin(age * 5.0F));
			if (al <= 0.01F) return;
			Vector3f c = d.rel(this.at.at(d.partial));
			float half = this.size * (0.8F + 0.3F * t) * 0.5F;
			d.add(KING_GLOW, (pose, vc) -> d.billboard(vc, pose, c, half, FxDraw.argb(al, 0xFFFFFF), age * 0.9F, 0, 0, 1, 1));
		}
	}
}
