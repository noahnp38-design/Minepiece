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
	private Vec3 base;          // charge : position relative aux pieds du lanceur
	private Vec3 vel = Vec3.ZERO;
	private double recv;
	/** Vol : heure du client moins l'âge du soleil côté serveur (horloge du serveur, lissée). NaN avant le premier envoi. */
	private double clock = Double.NaN;
	/** Vol : écart entre la position affichée et la trajectoire du serveur au moment de l'envoi (résorbé en douceur). */
	private Vec3 corr = Vec3.ZERO;
	/** Vol : début du fondu de corr (ticks du client). */
	private double corrAt;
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
		// trajectoire du serveur telle qu'elle était prévue avant ce paquet (pour savoir si elle continue)
		Vec3 oldPath = flying && !Double.isNaN(clock) ? serverPath(now) : null;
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
		recv = now;
		if (flying || ownerId < 0) {
			// vol : chaque position est datée par l'âge du soleil côté serveur, pas par l'heure d'arrivée du paquet (qui
			// varie d'un tick selon le réseau : c'était la saccade). L'écart horloge client / serveur est lissé ; un grand
			// écart (pause d'un clash, retard réseau) recale l'horloge d'un coup.
			vel = v;
			// Horloge = plus petit délai observé (le paquet le moins retardé) : un paquet arrivé plus tôt la recale tout de
			// suite (l'envoi du lancement, hors rythme, arrive un tick « en retard ») ; une dérive vers le haut est suivie
			// lentement.
			double d = now - serverAge;
			if (Double.isNaN(clock) || d < clock || d - clock > 3.0) {
				clock = d;
			} else {
				clock += (d - clock) * 0.03;
			}
			// pas de saut : l'écart avec la position affichée se résorbe en douceur (voir at). Si la trajectoire du serveur
			// continue celle qui était prévue, le fondu en cours se prolonge au lieu de repartir de zéro (sinon la vitesse
			// casse à chaque paquet) ; sinon (lancer, clash, horloge recalée) un nouveau fondu commence.
			Vec3 newPath = serverPath(now);
			Vec3 off = cur == null ? Vec3.ZERO : cur.subtract(newPath);
			double fadeNow = fade(now - corrAt);
			if (oldPath != null && fadeNow > 0.25 && newPath.distanceTo(oldPath) < 0.1) {
				corr = off.scale(1.0 / fadeNow);
			} else {
				corr = off;
				corrAt = now;
			}
		} else {
			base = v;
		}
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
		if (!flying && ownerId >= 0) {
			if (base == null) {
				return pos;
			}
			Entity e = owner(net.minecraft.client.Minecraft.getInstance().level);
			if (e != null) {
				return ownerPos(e, now).add(base);
			}
			return pos;
		}
		if (Double.isNaN(clock)) {
			return pos;
		}
		// trajectoire du serveur (extrapolée à vitesse constante) + écart d'affichage qui s'efface en ~4 ticks
		return serverPath(now).add(corr.scale(fade(now - corrAt)));
	}

	/** Part de l'écart d'affichage qui reste x ticks après le début du fondu (1 -> 0 en 4 ticks, départ et arrivée en douceur). */
	private static double fade(double x) {
		double k = Mth.clamp(x / 4.0, 0.0, 1.0);
		return 1.0 - k * k * (3.0 - 2.0 * k);
	}

	/** Position du serveur à l'heure now du client : dernière position reçue + vitesse x temps écoulé sur l'horloge du serveur. */
	private Vec3 serverPath(double now) {
		double dt = Mth.clamp(now - clock - serverAge, -2.0, 4.0);
		return pos.add(vel.scale(dt));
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

		// direction de la caméra et profondeur du centre du soleil (traînée, voir 5)
		Vector3f fwd = new Vector3f(0.0F, 0.0F, -1.0F).rotate(c.camRot);
		float sunDepth = p.dot(fwd);
		// 1. halo additif orange-rouge. UNE seule lueur : deux lueurs au même centre se superposent dans la transparence
		//    triée au pixel de 26.3 (éclats, ou marche visible au bord de la plus petite).
		t.glow(p, Rf * 2.8F, 0xFF5A18, 0.6F * heat + 0.5F * flash);
		// 2. le soleil : sphère opaque cel-shadée (plasma rouge qui tourbillonne, cœur blanc aveuglant face au regard),
		//    cernée de presque noir (jamais dessinée quand la caméra est dedans)
		if (!inside) {
			int sl = far ? 24 : 48, st = far ? 14 : 28;
			// plasma rendu dans Blender (sun_flip : 16 images équirectangulaires qui bouillonnent en boucle) ; le bord du
			// disque s'assombrit (assombrissement centre-bord d'une étoile) ; opaque (passe opaque, élimination des faces)
			// fondu enchaîné : image courante opaque, image suivante par-dessus en transparence croissante (pas de saccade)
			float ft = time * 0.35F + id;
			int fr = Math.floorMod((int) Math.floor(ft), 16), fr2 = (fr + 1) % 16;
			float fk = ft - (float) Math.floor(ft);
			c.col.submitCustomGeometry(c.ps, net.minecraft.client.renderer.rendertype.RenderTypes.entityCutoutCull(SUN_FLIP), (pose, vc) ->
					sunSphere(vc, pose, p, Rf, sl, st, fr, time, 1.0F));
			if (fk > 0.02F) {
				c.col.submitCustomGeometry(c.ps, net.minecraft.client.renderer.rendertype.RenderTypes.entityTranslucentEmissive(SUN_FLIP), (pose, vc) ->
						sunSphere(vc, pose, p, Rf, sl, st, fr2, time, fk));
			}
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
		}
		// 5. vol : traînée de comète (flammes et bouffées vers l'arrière)
		if (flying) {
			Vector3f back = new Vector3f((float) -launchDir.x, (float) -launchDir.y, (float) -launchDir.z);
			Vector3f a = new Vector3f(), b = new Vector3f();
			MeraToon.basis(back, a, b);
			// flammes de la traînée (leur pied est dans la sphère). Vue dans l'axe (traînée vers la caméra), une flamme posée
			// sur un axe n'est plus qu'une strie et sa coupe avec la sphère un arc : on l'efface en douceur (les images face
			// caméra de la traînée prennent le relais). Ne pas les avancer devant la sphère : elles blanchissent sa face.
			for (int i = 0; i < (far ? 5 : 10); i++) {
				float ang = i * Mth.TWO_PI / 10 + time * 0.2F;
				Vector3f o = new Vector3f(a).mul(Mth.cos(ang)).add(new Vector3f(b).mul(Mth.sin(ang)));
				Vector3f base = new Vector3f(o).mul(Rf * 0.75F).add(p);
				Vector3f ax = new Vector3f(back).add(new Vector3f(o).mul(0.3F)).normalize();
				float len = Rf * (1.3F + 0.6F * MeraToon.hash(id, 400 + i));
				Vector3f mid = new Vector3f(ax).mul(len * 0.5F).add(base);
				float endOn = mid.lengthSquared() > 1.0E-4F ? Math.abs(ax.dot(new Vector3f(mid).normalize())) : 1.0F;
				float vis = 1.0F - MeraFx.sm((endOn - 0.6F) / 0.3F);
				if (vis > 0.01F) {
					t.flame(base, ax, len, len * 0.55F, MeraToon.argb(vis, 0xFFFFFF), MeraFx.frame(time * 1.5F, i * 7), (i & 1) == 0, (i & 1) == 1);
				}
			}
			// Images de la traînée (feu simulé dans Blender qui rougit puis devient fumée) : plans face caméra. Un plan entre
			// l'avant de la sphère et son centre la coupe en un cercle : un arc net sur le soleil. Ces images-là sont avancées le
			// long du rayon de la caméra (même place, même taille à l'écran) juste devant la sphère : le feu passe devant le
			// soleil, sans arc. Près du plan du centre (où la coupe se confond avec la silhouette), fondu vers l'original : pas
			// de saut quand le soleil avance. Celles tout entières devant ou derrière la sphère ne bougent pas.
			float front = sunDepth - Rf * 1.02F, ramp = sunDepth - Rf * 0.35F, behindC = sunDepth + Rf * 0.05F;
			float flown = (float) ((now - launchAt) * vel.length());
			for (int j = 0; j < (far ? 4 : 9); j++) {
				float s = Rf * (1.2F + j * 0.8F);
				if (s > flown + Rf) {
					break;
				}
				float k = (j + 1.0F) / 10.0F;
				Vector3f q = new Vector3f(back).mul(s).add(p).add(0, k * Rf * 0.4F, 0);
				float sz = Rf * (1.15F - 0.45F * k), roll = MeraToon.hash(id, 500 + j) * 6.28F + time * 0.03F;
				int fr = 8 + (int) (k * 18.0F);
				float z = q.dot(fwd);
				// part de l'image d'origine (le reste est l'image avancée)
				float u = front < 0.5F || z <= front || z >= behindC ? 1.0F : MeraFx.sm((z - ramp) / (Rf * 0.4F));
				if (u > 0.01F) {
					t.explosion(q, sz, MeraToon.argb(u, 0xFFD8C0), roll, fr);
				}
				if (u < 0.99F) {
					float f = front / z;
					t.explosion(new Vector3f(q).mul(f), sz * f, MeraToon.argb(1.0F - u, 0xFFD8C0), roll, fr);
				}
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

	/**
	 * Pendant la charge, au sol : rien de rond ni de dessiné. La chaleur du soleil fait monter des braises et des volutes
	 * de fumée simulée (planche d'explosion de Blender, images de fumée) depuis des points épars autour du lanceur, aspirées
	 * vers le soleil ; une lueur chaude baigne ses pieds.
	 */
	private void renderGround(MeraFx.Ctx c, double now, float time) {
		float fade = groundFade(now);
		if (fade <= 0.01F) {
			return;
		}
		float G = groundRadius(now);
		Vector3f f = c.rel(feet).add(0, 0.06F, 0);
		boolean far = c.far;
		MeraToon.Batch t = c.toon;
		Vector3f sun = c.rel(at(now));
		t.glow(new Vector3f(f).add(0, 0.6F, 0), G * 0.9F, 0xFF6A20, 0.35F * fade * (0.6F + 0.4F * charge));
		if (launchAt >= 0 || endAt >= 0) {
			return;
		}
		// braises qui montent en spirale lâche vers le soleil
		if (!far) {
			for (int i = 0; i < 34; i++) {
				float h1 = MeraToon.hash(id, 1200 + i), h2 = MeraToon.hash(id, 1240 + i), h3 = MeraToon.hash(id, 1280 + i);
				float k = (time * (0.02F + 0.015F * h3) + h1) % 1.0F;
				float rr = G * (0.15F + 0.9F * h2);
				float a = h1 * 40.0F + k * 2.5F;
				Vector3f from = new Vector3f(Mth.cos(a) * rr, 0.2F, Mth.sin(a) * rr).add(f);
				Vector3f to = new Vector3f(sun).add(Mth.cos(a) * radius * 0.5F, -radius * 0.6F, Mth.sin(a) * radius * 0.5F);
				Vector3f hd = new Vector3f(from).lerp(to, k * k * (3 - 2 * k));
				Vector3f dir = new Vector3f(to).sub(from).normalize();
				float a0 = fade * MeraFx.sm(k / 0.1F) * (1.0F - MeraFx.sm((k - 0.8F) / 0.2F));
				t.spark(new Vector3f(hd).sub(new Vector3f(dir).mul(0.35F + 0.4F * h3)), hd, 0.06F + 0.05F * h3, MeraToon.argb(a0, 0xFFA040));
			}
		}
		// volutes de fumée simulée qui montent vers le soleil et s'y dissipent
		for (int i = 0; i < (far ? 3 : 7); i++) {
			float h1 = MeraToon.hash(id, 1300 + i), h2 = MeraToon.hash(id, 1320 + i);
			float k = (time * 0.012F + h1) % 1.0F;
			float rr = G * (0.3F + 0.7F * h2);
			float a = h2 * 37.0F + k * 1.5F;
			Vector3f from = new Vector3f(Mth.cos(a) * rr, 0.6F, Mth.sin(a) * rr).add(f);
			Vector3f to = new Vector3f(sun).add(0, -radius * 0.5F, 0);
			Vector3f q = new Vector3f(from).lerp(to, k);
			float a0 = 0.55F * fade * MeraFx.sm(k / 0.15F) * (1.0F - MeraFx.sm((k - 0.6F) / 0.4F));
			t.explosion(q, 1.2F + 2.5F * k, MeraToon.argb(a0, 0xB0A098), h1 * 6.28F + time * 0.01F, 21 + (int) (h2 * 4.0F));
		}
	}

	static final net.minecraft.resources.Identifier SUN_FLIP = minepiece.noah.MinePiece.id("textures/fx/mera/sun_flip.png");

	/**
	 * Sphère du soleil texturée par une image de la planche sun_flip (4 x 4 images équirectangulaires), longitude et
	 * latitude ; couleur des sommets : assombrissement vers le bord du disque vu par la caméra, cœur un peu éclairci.
	 */
	private static void sunSphere(com.mojang.blaze3d.vertex.VertexConsumer vc, com.mojang.blaze3d.vertex.PoseStack.Pose pose, Vector3f c, float r,
			int slices, int stacks, int frame, float time, float alpha) {
		float cu = (frame % 4) / 4.0F, cv = (frame / 4) / 4.0F;
		float spin = time * 0.004F;
		Vector3f[][] pos = new Vector3f[stacks + 1][slices + 1];
		int[][] col = new int[stacks + 1][slices + 1];
		float[][] tu = new float[stacks + 1][slices + 1], tv = new float[stacks + 1][slices + 1];
		for (int j = 0; j <= stacks; j++) {
			float ph = (float) j / stacks * Mth.PI;
			for (int i = 0; i <= slices; i++) {
				float th = (float) i / slices * Mth.TWO_PI + spin;
				Vector3f n = new Vector3f(Mth.sin(ph) * Mth.sin(th), Mth.cos(ph), Mth.sin(ph) * Mth.cos(th));
				Vector3f p = new Vector3f(n).mul(r).add(c);
				pos[j][i] = p;
				Vector3f pw = pose.pose().transformPosition(new Vector3f(p));
				float facing = Math.max(0.0F, n.dot(pw.negate().normalize()));
				float limb = 0.45F + 0.55F * (float) Math.pow(facing, 0.55F);
				int rgb = MeraToon.lerpRgb(0x8A1C08, 0xFFFFFF, limb);
				col[j][i] = MeraToon.argb(alpha, rgb);
				// la texture couvre une case de la planche : longitude -> u, latitude -> v ; marge d'un demi-texel seulement
				// (planche 2048 x 1024) : les deux bords de la case sont voisins en longitude, pas de couture verticale
				tu[j][i] = cu + (0.5F / 2048.0F + (0.25F - 1.0F / 2048.0F) * i / slices);
				tv[j][i] = cv + (0.5F / 1024.0F + (0.25F - 1.0F / 1024.0F) * j / stacks);
			}
		}
		for (int j = 0; j < stacks; j++) {
			for (int i = 0; i < slices; i++) {
				int[][] k = {{j, i}, {j, i + 1}, {j + 1, i + 1}, {j + 1, i}};
				for (int q = 3; q >= 0; q--) {   // sens : faces extérieures tournées vers la caméra (élimination des faces arrière)
					int a = k[q][0], b = k[q][1];
					vc.addVertex(pose, pos[a][b].x, pos[a][b].y, pos[a][b].z).setColor(col[a][b]).setUv(tu[a][b], tv[a][b])
							.setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY).setLight(MeraToon.FULL_BRIGHT)
							.setNormal(0.0F, 1.0F, 0.0F);
				}
			}
		}
	}
}
