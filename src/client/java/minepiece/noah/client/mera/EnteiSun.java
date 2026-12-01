package minepiece.noah.client.mera;

import minepiece.noah.network.MeraFxPayload;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Soleil du Dai Enkai : Entei (Mera Mera no Mi), refonte « toon » (style des autres fruits : aplats nets, contours) :
 *  - CHARGE : une spirale de feu en aplats tourne aux pieds du lanceur et s'étend (des flammes s'en élèvent) ; des
 *    chaînes de flammes montent en tourbillon jusqu'au soleil et de la main levée jusqu'à lui ; le soleil grossit ;
 *  - SOLEIL : sphère opaque cel-shadée (bandes franches : bord orange, jaune, cœur blanc face au regard) cernée de rouge,
 *    dont la surface bouillonne ; couronne de flammes animées sur toute sa silhouette, étincelles qui montent, halo
 *    additif ; il palpite et vibre à pleine charge ;
 *  - VOL : éclat au lancement, flammes et bouffées en traînée de comète ; l'impact est la grande explosion de MeraFx.
 * Le serveur (FireballVisual) envoie l'état toutes les 2 ticks ; ici on interpole.
 */
final class EnteiSun extends MeraFx.Fx {
	/** Sans nouvelles du serveur pendant ce temps : le soleil disparaît. */
	private static final float TIMEOUT = 40.0F;
	/** Disparition de la spirale au sol après le lancer. */
	private static final float GROUND_FADE = 30.0F;

	// état reçu
	private Vec3 base;          // charge : position relative aux pieds du lanceur ; vol : position à la réception
	private Vec3 vel = Vec3.ZERO;
	private double recv;
	private float radius, prevRadius;
	private float charge;
	private int ownerId;
	private boolean flying;
	private int serverAge;
	// événements
	private double launchAt = -1;
	private Vec3 launchDir = new Vec3(0, 0, 1);
	private double endAt = -1;
	/** Pieds du lanceur (spirale au sol), figés au lancement. */
	private Vec3 feet;
	private float yaw;

	EnteiSun(MeraFxPayload p, double now) {
		super(p.id(), now, new Vec3(p.x(), p.y(), p.z()), TIMEOUT);
		this.prevRadius = 0.0F;
		apply(p, now);
	}

	/** Nouvel état du serveur. */
	void apply(MeraFxPayload p, double now) {
		Vec3 cur = at(now);
		prevRadius = radius(now);
		pos = new Vec3(p.x(), p.y(), p.z());
		radius = p.a();
		charge = p.b();
		ownerId = p.owner();
		serverAge = p.ticks() >> 1;
		boolean nowFlying = (p.ticks() & 1) != 0;
		if (nowFlying && !flying && launchAt < 0) {
			launchAt = now;
		}
		flying = nowFlying;
		Vec3 v = new Vec3(p.vx(), p.vy(), p.vz());
		if (flying || ownerId < 0) {
			// vol : on repart de la position affichée pour éviter un saut, puis on rattrape la position du serveur
			vel = v;
			base = cur == null ? pos : cur.lerp(pos, 0.5);
		} else {
			base = v;
		}
		recv = now;
		life = (float) (now - born) + TIMEOUT;
	}

	void launch(Vec3 dir, double now) {
		if (launchAt < 0) {
			launchAt = now;
		}
		if (dir.lengthSqr() > 1.0E-6) {
			launchDir = dir.normalize();
		}
	}

	/** Fin sans explosion : le soleil se contracte et s'éteint. */
	void fizzle(double now) {
		if (endAt < 0) {
			endAt = now;
			life = (float) (now - born) + 8.0F;
		}
	}

	private Entity owner(ClientLevel level) {
		return ownerId < 0 ? null : level.getEntity(ownerId);
	}

	@Override
	Vec3 at(double now) {
		if (base == null) {
			return pos;
		}
		if (!flying && ownerId >= 0) {
			Entity e = owner(net.minecraft.client.Minecraft.getInstance().level);
			if (e != null) {
				return ownerPos(e, now).add(base);
			}
			return pos;
		}
		double dt = Mth.clamp(now - recv, 0.0, 3.0);
		// rattrapage doux de la position du serveur, plus la vitesse
		Vec3 target = pos.add(vel.scale(dt));
		return base.add(vel.scale(dt)).lerp(target, Math.min(1.0, dt / 2.0));
	}

	private static Vec3 ownerPos(Entity e, double now) {
		float pt = (float) (now - Math.floor(now));
		return new Vec3(Mth.lerp(pt, e.xo, e.getX()), Mth.lerp(pt, e.yo, e.getY()), Mth.lerp(pt, e.zo, e.getZ()));
	}

	private float radius(double now) {
		float k = (float) Mth.clamp((now - recv) / 2.0, 0.0, 1.0);
		float r = Mth.lerp(k, prevRadius, radius);
		if (endAt >= 0) {
			r *= 1.0F - MeraFx.sm((float) (now - endAt) / 7.0F);
		}
		return r;
	}

	@Override
	void tick(ClientLevel level, float age, boolean far, RandomSource r) {
		Entity e = owner(level);
		if (e != null && launchAt < 0) {
			feet = e.position();
			yaw = e instanceof LivingEntity le ? le.yBodyRot : e.getYRot();
		}
	}

	// ------------------------------------------------------------------ chronologie

	/** Âge de la charge (ticks, côté serveur, interpolé). */
	private float chargeAge(double now) {
		return serverAge + (float) Mth.clamp(now - recv, 0.0, 3.0);
	}

	/** Rayon de la spirale au sol : elle s'étend vite au début, puis grandit avec la charge. */
	private float groundRadius(double now) {
		float t = chargeAge(now);
		return (3.0F + 6.0F * charge) * (0.15F + 0.85F * MeraFx.sm(t / 14.0F));
	}

	private float groundFade(double now) {
		float f = MeraFx.sm(chargeAge(now) / 4.0F);
		if (launchAt >= 0) {
			f *= 1.0F - MeraFx.sm((float) (now - launchAt) / GROUND_FADE);
		}
		if (endAt >= 0) {
			f *= 1.0F - MeraFx.sm((float) (now - endAt) / 7.0F);
		}
		return f;
	}

	// ------------------------------------------------------------------ rendu

	@Override
	void render(MeraFx.Ctx c, float age, double now) {
		float time = age;
		ClientLevel level = c.level;
		float R = radius(now);
		if (feet != null && ownerId >= 0) {
			renderGround(c, now, time);
		}
		if (R < 0.05F) {
			return;
		}
		// apparition : le soleil naît petit à la main puis prend sa taille
		R *= 0.35F + 0.65F * MeraFx.sm(age / 6.0F);
		// palpitation et vibration (plus fortes à pleine charge)
		R *= 1.0F + (0.015F + 0.025F * charge) * Mth.sin(time * 0.9F) + 0.01F * Mth.sin(time * 2.3F);
		Vector3f p = c.rel(at(now));
		if (!flying) {
			float sh = R * 0.012F * charge;
			p.add(Mth.sin(time * 3.1F) * sh, Mth.cos(time * 2.7F) * sh, Mth.sin(time * 3.7F + 1.0F) * sh);
		}
		float dist = p.length();
		Vector3f toCam = dist > 1.0E-3F ? new Vector3f(p).negate().div(dist) : new Vector3f(0, 0, 1);
		boolean inside = dist < R * 1.05F;
		boolean far = c.far;
		float flash = launchAt >= 0 ? 1.0F - MeraFx.sm((float) (now - launchAt) / 6.0F) : 0.0F;
		float heat = 0.65F + 0.35F * charge;
		MeraToon.Batch t = c.toon;
		final float Rf = R;

		// 1. halo additif : rouge sang autour, orange au plus près
		t.glow(p, Rf * 3.0F, 0xFF300A, 0.5F * heat);
		t.glow(p, Rf * 1.8F, 0xFF8420, 0.4F * heat + 0.5F * flash);
		// 2. le soleil : sphère opaque cel-shadée (plasma rouge qui tourbillonne, cœur blanc aveuglant face au regard),
		//    cernée de presque noir (jamais dessinée quand la caméra est dedans)
		if (!inside) {
			int sl = far ? 22 : 44, st = far ? 16 : 30;
			c.solid((pose, vc) -> MeraToon.blob(vc, pose, p, Rf, Rf, Rf, null, MeraToon.RAMP_SUN_DARK, MeraToon.RAMP_DARK_OUTLINE, Rf * 0.018F,
					time * 0.8F, 0.08F, 0.26F, sl, st));
		}
		// 3. couronne de flammes posée sur la silhouette vue par la caméra (cercle de tangence : à R² / d du centre vers la
		//    caméra, rayon R √(1 - R² / d²)) ; leur base, dans la sphère, est cachée par elle : elles sortent du bord
		if (!inside) {
			Vector3f a = new Vector3f(), b = new Vector3f();
			MeraToon.basis(toCam, a, b);
			float off = Rf * Rf / dist;
			float rho = Rf * Mth.sqrt(Math.max(0.0F, 1.0F - (Rf * Rf) / (dist * dist)));
			Vector3f sc = new Vector3f(toCam).mul(off).add(p);
			int n = far ? 22 : 56;
			for (int i = 0; i < n; i++) {
				float h1 = MeraToon.hash(id, i * 3 + 1), h2 = MeraToon.hash(id, i * 3 + 2), h3 = MeraToon.hash(id, i * 3 + 3);
				float ang = i * Mth.TWO_PI / n + h1 * 0.25F + time * 0.015F;
				Vector3f outv = new Vector3f(a).mul(Mth.cos(ang)).add(new Vector3f(b).mul(Mth.sin(ang)));
				boolean bright = i % 3 == 0;
				Vector3f base = new Vector3f(outv).mul(rho * (bright ? 0.9F : 0.84F)).add(sc);
				// les flammes montent un peu (le feu monte) : axe entre la normale et la verticale
				Vector3f axis = new Vector3f(outv).add(0, 0.3F, 0).normalize();
				// flammes nerveuses : elles claquent vite, longueurs très inégales
				float life = 0.55F + 0.45F * Mth.sin(time * (0.3F + 0.25F * h2) + h3 * 20.0F);
				float len = Rf * (bright ? 0.35F + 0.2F * h2 : 0.5F + 0.5F * h2 + 0.2F * charge) * life;
				t.flame(base, axis, len, len * (bright ? 0.6F : 0.55F), MeraToon.argb(1.0F, 0xFFFFFF), MeraFx.frame(time * 1.5F, i * 3), h3 > 0.5F, !bright);
			}
			// étincelles qui montent autour du soleil
			if (!far) {
				for (int i = 0; i < 16; i++) {
					float hh = MeraToon.hash(id, 300 + i);
					float tt = (time * 0.05F + hh) % 1.0F;
					float ang = hh * Mth.TWO_PI * 5.0F;
					Vector3f hd = new Vector3f(Mth.cos(ang) * Rf * 1.1F, -Rf * 0.4F + tt * Rf * 2.4F, Mth.sin(ang) * Rf * 1.1F).add(p);
					t.spark(new Vector3f(hd).add(0, -Rf * 0.22F, 0), hd, Math.max(0.1F, Rf * 0.035F), MeraToon.argb(1.0F - tt, 0xFF9A3A));
				}
			}
		}
		// 4. éclat au lancement
		if (flash > 0.01F && !inside) {
			t.star(new Vector3f(toCam).mul(Rf * 1.05F).add(p), Rf * (1.5F + 0.7F * flash), MeraToon.argb(flash, 0xFFFFFF), id * 0.3F);
			t.ring(new Vector3f(toCam).mul(Rf * 0.5F).add(p), toCam, Rf * (1.1F + 1.3F * (1.0F - flash)), Rf * (1.35F + 1.5F * (1.0F - flash)),
					MeraToon.argb(flash, 0xFFD0A0), 36, id);
		}
		// 5. vol : traînée de comète (flammes et bouffées vers l'arrière)
		if (flying) {
			Vector3f back = new Vector3f((float) -launchDir.x, (float) -launchDir.y, (float) -launchDir.z);
			Vector3f a = new Vector3f(), b = new Vector3f();
			MeraToon.basis(back, a, b);
			for (int i = 0; i < (far ? 5 : 10); i++) {
				float ang = i * Mth.TWO_PI / 10 + time * 0.2F;
				Vector3f o = new Vector3f(a).mul(Mth.cos(ang)).add(new Vector3f(b).mul(Mth.sin(ang)));
				Vector3f base = new Vector3f(o).mul(Rf * 0.75F).add(p);
				float len = Rf * (1.3F + 0.6F * MeraToon.hash(id, 400 + i));
				t.flame(base, new Vector3f(back).add(new Vector3f(o).mul(0.3F)), len, len * 0.55F, MeraToon.argb(1.0F, 0xFFFFFF), MeraFx.frame(time * 1.5F, i * 7),
						(i & 1) == 0, (i & 1) == 1);
			}
			float flown = (float) ((now - launchAt) * vel.length());
			for (int j = 0; j < (far ? 4 : 9); j++) {
				float s = Rf * (1.2F + j * 0.8F);
				if (s > flown + Rf) {
					break;
				}
				float k = (j + 1.0F) / 10.0F;
				t.puff(new Vector3f(back).mul(s).add(p).add(0, k * Rf * 0.4F, 0), Rf * (0.85F - 0.4F * k),
						MeraToon.argb(1.0F, MeraToon.fireDark(0.2F + k * 0.75F)), MeraToon.hash(id, 500 + j) * 6.28F + time * 0.03F, id + j);
			}
		}
		// 6. pendant la charge : chaîne de flammes qui monte de la main jusqu'au soleil
		Entity e = owner(level);
		if (!flying && e != null && endAt < 0) {
			Vec3 o = ownerPos(e, now);
			float yr = (e instanceof LivingEntity le ? le.yBodyRot : e.getYRot()) * Mth.DEG_TO_RAD;
			Vector3f hand = c.rel(o.add(-Math.cos(yr) * 0.38, e.getBbHeight() + 0.55, -Math.sin(yr) * 0.38));
			Vector3f toSun = new Vector3f(p).sub(hand);
			float len = toSun.length() - Rf * 0.85F;
			if (len > 0.2F && hand.lengthSquared() > 1.2F) {
				Vector3f dir = toSun.normalize();
				float k = MeraFx.sm(age / 8.0F);
				int segs = Math.max(2, Math.min(8, (int) (len / 1.2F)));
				for (int i = 0; i < segs; i++) {
					float s = len * k * i / segs;
					Vector3f base = new Vector3f(dir).mul(s).add(hand);
					float w = 0.45F + 0.25F * charge;
					t.flame(base, dir, len * k / segs * 1.9F, w, MeraToon.argb(1.0F, 0xFFFFFF), MeraFx.frame(time * 1.5F, i * 5 + id), (i & 1) == 0, true);
				}
			}
		}
	}

	/** Spirale de feu au sol, flammes qui s'en élèvent, tourbillons de flammes qui montent vers le soleil. */
	private void renderGround(MeraFx.Ctx c, double now, float time) {
		float fade = groundFade(now);
		if (fade <= 0.01F) {
			return;
		}
		float G = groundRadius(now);
		Vector3f f = c.rel(feet).add(0, 0.06F, 0);
		boolean far = c.far;
		MeraToon.Batch t = c.toon;
		// spirale (deux couches qui tournent en sens contraire) et trace brûlée dessous
		t.decal(new Vector3f(f).add(0, -0.02F, 0), G * 1.1F, 0.7F, MeraToon.argb(0.95F * fade, 0xFFFFFF), MeraToon.SCORCH);
		// spirale de feu assombrie (teinte rouge), le sol se fend autour en fissures rougeoyantes qui pulsent
		t.decal(f, G, -time * 0.06F, MeraToon.argb(0.9F * fade, 0xFF8A5A), MeraToon.SPIRAL);
		t.decal(new Vector3f(f).add(0, 0.03F, 0), G * 0.95F, 1.9F, MeraToon.argb(fade * (0.55F + 0.25F * Mth.sin(time * 0.35F)), 0xFFB890), MeraToon.CRACKS);
		// rochers arrachés au sol qui montent en tournoyant vers le soleil
		if (launchAt < 0 && endAt < 0 && !far) {
			Vector3f sunR = c.rel(at(now));
			c.solid((pose, vc) -> {
				for (int i = 0; i < 9; i++) {
					float hh = MeraToon.hash(id, 1100 + i);
					float k = (time * 0.018F + hh) % 1.0F;
					float a = hh * Mth.TWO_PI * 3.0F + time * 0.05F;
					float rr = G * (0.5F + 0.4F * MeraToon.hash(id, 1120 + i)) * (1.0F - 0.6F * k);
					Vector3f q = new Vector3f(Mth.cos(a) * rr, 0.3F, Mth.sin(a) * rr).add(f).lerp(new Vector3f(sunR).add(Mth.cos(a) * radius * 0.6F, -radius * 0.8F,
							Mth.sin(a) * radius * 0.6F), k * k);
					float s = (0.25F + 0.3F * hh) * MeraFx.sm(k / 0.08F) * (1.0F - MeraFx.sm((k - 0.85F) / 0.15F)) * fade;
					Quaternionf rot = new Quaternionf().rotationXYZ(time * 0.2F + i, time * 0.27F, i);
					MeraToon.blob(vc, pose, q, s, s * 0.75F, s * 0.9F, rot, MeraToon.RAMP_ROCK, MeraToon.RAMP_DARK_OUTLINE, s * 0.1F, i, 0.25F, 6, 4);
				}
			});
		}
		// flammes animées dressées sur la spirale
		int n = far ? 12 : 30;
		for (int i = 0; i < n; i++) {
			float h1 = MeraToon.hash(id, 600 + i * 2), h2 = MeraToon.hash(id, 601 + i * 2);
			float rr = G * (0.2F + 0.78F * h1);
			float a = h2 * Mth.TWO_PI - time * 0.06F;
			Vector3f b = new Vector3f(Mth.cos(a) * rr, 0, Mth.sin(a) * rr).add(f);
			if (b.lengthSquared() < 2.0F) {
				continue;   // pas de flamme dans la caméra du lanceur
			}
			float h = (0.8F + 1.4F * MeraToon.hash(id, 700 + i)) * (0.6F + 0.7F * charge) * fade;
			t.flame(b, new Vector3f(0, 1, 0), h, h * 0.58F, MeraToon.argb(fade, 0xFFFFFF), MeraFx.frame(time * 1.4F, i * 3), (i & 1) == 0, true);
		}
		// tourbillon : chaînes de flammes qui partent de la spirale, tournent et montent se fondre dans le soleil
		if (launchAt < 0 && endAt < 0) {
			float k = MeraFx.sm((chargeAge(now) - 3.0F) / 10.0F);
			Vector3f sun = c.rel(at(now));
			Vector3f bottom = new Vector3f(sun).add(0, -radius * 0.7F, 0);
			if (k > 0.01F && bottom.y - f.y > 1.0F) {
				int m = far ? 4 : 8;
				for (int i = 0; i < m; i++) {
					float h1 = MeraToon.hash(id, 800 + i);
					float a = i * Mth.TWO_PI / m + time * 0.07F + h1;
					float rr = G * (0.6F + 0.3F * h1);
					Vector3f b = new Vector3f(Mth.cos(a) * rr, 0.0F, Mth.sin(a) * rr).add(f);
					Vector3f side = new Vector3f(Mth.cos(a), 0, Mth.sin(a)).mul(radius * 0.55F);
					Vector3f to = new Vector3f(bottom).add(side).sub(b);
					float len = to.length() * k;
					Vector3f d = to.normalize();
					int segs = Math.max(2, Math.min(7, (int) (len / 2.0F)));
					for (int s = 0; s < segs; s++) {
						// petit décalage tangentiel qui tourne : la chaîne ondule en montant
						float u = (float) s / segs;
						Vector3f tang = new Vector3f(-Mth.sin(a), 0, Mth.cos(a)).mul(Mth.sin(u * Mth.PI + time * 0.2F) * rr * 0.12F);
						Vector3f base = new Vector3f(d).mul(len * u).add(b).add(tang);
						if (base.lengthSquared() < 2.0F) {
							continue;
						}
						float w = 0.75F + 0.5F * charge;
						t.flame(base, d, len / segs * 1.8F, w, MeraToon.argb(fade, 0xFFFFFF), MeraFx.frame(time * 1.4F, i * 9 + s * 3), (s & 1) == 0, true);
					}
				}
			}
		}
	}
}
