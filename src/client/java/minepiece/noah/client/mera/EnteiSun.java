package minepiece.noah.client.mera;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.MinePiece;
import minepiece.noah.client.gura.GuraMesh;
import minepiece.noah.network.MeraFxPayload;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Soleil du Dai Enkai : Entei (Mera Mera no Mi), d'après l'animé (Ace face à Akainu) :
 *  - CHARGE : une spirale d'anneaux de feu s'allume aux pieds du lanceur et s'étend en tournant (des flammes s'en
 *    élèvent) ; le feu monte en tourbillons jusqu'à sa main levée ; au-dessus, le soleil se forme et grossit ;
 *  - SOLEIL : sphère lisse de plasma animé (deux couches qui défilent en sens contraire : feu jaune-orange, filaments
 *    rouge sombre), cœur blanc incandescent face au regard, limbe lumineux et couronne de flammes irrégulières qui
 *    tournent, langues de feu 3D tout autour, braises qui montent, grands halos ; il palpite et vibre à pleine charge ;
 *  - VOL : éclair au lancement, traînée de comète ; l'impact est la grande explosion de MeraFx.
 * Tout est dessiné à pleine luminosité, normales neutres (jamais assombri par l'éclairage des entités, vu de dessous
 * comme de dessus). Le serveur (FireballVisual) envoie l'état toutes les 2 ticks ; ici on interpole.
 */
final class EnteiSun extends MeraFx.Fx {
	static final Identifier PLASMA = MinePiece.id("textures/fx/mera/enkai_plasma.png");
	static final Identifier FACE = MinePiece.id("textures/fx/mera/enkai_face.png");
	static final Identifier RIM = MinePiece.id("textures/fx/mera/enkai_rim.png");
	static final Identifier GROUND = MinePiece.id("textures/fx/mera/enkai_ground.png");
	/** Rayon du bord du soleil dans enkai_rim.png (fraction de la demi-taille de l'image). */
	private static final float RIM_EDGE = 0.725F;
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
		if (far) {
			return;
		}
		Vec3 c = at(level.getGameTime());
		float R = radius;
		// braises et étincelles vanilla autour du soleil (complètent les braises dessinées)
		for (int i = 0; i < 2 + (int) (charge * 3); i++) {
			Vec3 d = new Vec3(r.nextGaussian(), r.nextGaussian(), r.nextGaussian()).normalize();
			Vec3 p = c.add(d.scale(R * (1.0 + r.nextDouble() * 0.25)));
			level.addParticle(ParticleTypes.FLAME, p.x, p.y, p.z, d.x * 0.05, 0.06 + r.nextDouble() * 0.06, d.z * 0.05);
		}
		if (feet != null && groundFade(level.getGameTime()) > 0.1F) {
			float G = groundRadius(level.getGameTime());
			for (int i = 0; i < 3; i++) {
				double a = r.nextDouble() * Mth.TWO_PI, d = Math.sqrt(r.nextDouble()) * G;
				level.addParticle(r.nextInt(3) == 0 ? ParticleTypes.LAVA : ParticleTypes.FLAME, feet.x + Math.cos(a) * d, feet.y + 0.1,
						feet.z + Math.sin(a) * d, 0, 0.05 + r.nextDouble() * 0.08, 0);
			}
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

	/**
	 * Halos, cœur blanc, couronne, spirale au sol : rendu « eyes » (translucide, sans éclairage, n.écrit pas la profondeur) :
	 * toujours dessinés par-dessus le soleil opaque, jamais cachés par l.ordre de dessin ni assombris.
	 */
	private static RenderType glowType(Identifier tex) {
		return RenderTypes.eyes(tex);
	}

	/** Sphère de plasma : opaque (passe opaque, dessinée avant tout le translucide). */
	private static RenderType solidType(Identifier tex) {
		return RenderTypes.entityCutout(tex);
	}

	private static RenderType cullType(Identifier tex) {
		return RenderTypes.entityTranslucentCull(tex);
	}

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
		boolean inside = dist < R * 1.02F;
		boolean far = c.far;
		float flash = launchAt >= 0 ? 1.0F - MeraFx.sm((float) (now - launchAt) / 6.0F) : 0.0F;
		float heat = 0.65F + 0.35F * charge;

		// 1. grands halos (derrière / autour du soleil)
		final float Rf = R;
		c.col.submitCustomGeometry(c.ps, glowType(FlameMesh.GLOW), (pose, vc) -> {
			FlameMesh.glow(vc, pose, p, Rf * 2.9F, FlameMesh.argb(0.38F * heat, 0xFF6A18), c.camRot, time * 0.01F);
			FlameMesh.glow(vc, pose, p, Rf * 2.0F, FlameMesh.argb(0.5F * heat, 0xFFB238), c.camRot, -time * 0.013F);
		});
		if (!inside) {
			// 2. sphère de plasma opaque, texture qui défile (le feu tourne et monte)
			int sl = far ? 18 : 34, st = far ? 12 : 22;
			c.col.submitCustomGeometry(c.ps, solidType(PLASMA), (pose, vc) ->
					sphere(vc, pose, p, Rf, FlameMesh.argb(1.0F, 0xFFFFFF), sl, st, time * 0.0025F, -time * 0.004F, 2.0F, 0.018F, time));
			// 3. cœur blanc incandescent face au regard (devant la surface bosselée : jamais caché par elle)
			//    (taille : celle de la silhouette vue à cette distance, angle asin(R / d))
			float fd = Math.min(Rf * 1.1F, dist - 0.4F);
			Vector3f front = new Vector3f(toCam).mul(fd).add(p);
			float half = (dist - fd) * (float) Math.tan(Math.asin(Math.min(0.999F, Rf / dist)));
			c.col.submitCustomGeometry(c.ps, glowType(FACE), (pose, vc) -> {
				facing(vc, pose, front, toCam, half * (1.0F + 0.04F * Mth.sin(time * 0.6F)), FlameMesh.argb(Math.min(1.0F, 0.9F * heat + flash), 0xFFFFFF), time * 0.02F);
				facing(vc, pose, front, toCam, half * 0.62F, FlameMesh.argb(0.55F * heat, 0xFFFFFF), -time * 0.03F);
			});
		}
		// 4. limbe et couronne de flammes, posés exactement sur la silhouette vue par la caméra (cercle de tangence : à
		//    R² / d du centre vers la caméra, rayon R √(1 - R² / d²)) : juste à toute distance, même vu de dessous de près
		if (!inside) {
			// plan un peu en avant (0,7 R) : le liseré lumineux du bord passe devant la surface ; même taille apparente
			float off = Math.min(Rf * 0.7F, dist - 0.5F);
			Vector3f rimC = new Vector3f(toCam).mul(off).add(p);
			float rho = (dist - off) * (float) Math.tan(Math.asin(Math.min(0.999F, Rf / dist)));
			c.col.submitCustomGeometry(c.ps, glowType(RIM), (pose, vc) -> {
				facing(vc, pose, rimC, toCam, rho / RIM_EDGE, FlameMesh.argb(0.95F, 0xFFFFFF), time * 0.012F);
				facing(vc, pose, rimC, toCam, rho / RIM_EDGE, FlameMesh.argb(0.55F, 0xFFD090), -time * 0.017F + 2.0F);
			});
		}
		// 5. langues de feu 3D tout autour (le soleil « brûle »), traînée en vol
		int segs = far ? 3 : 5;
		Vector3f back = new Vector3f((float) -launchDir.x, (float) -launchDir.y, (float) -launchDir.z);
		c.col.submitCustomGeometry(c.ps, cullType(FlameMesh.FLAME), (pose, vc) -> {
			FlameMesh.flat(true);
			rimFlames(vc, pose, p, Rf, toCam, far ? 16 : 40, time, segs);
			if (flying) {
				for (int i = 0; i < (far ? 4 : 8); i++) {
					float a = i * Mth.TWO_PI / 8 + time * 0.2F;
					Vector3f o = new Vector3f(), b2 = new Vector3f();
					FlameMesh.basis(back, o, b2);
					Vector3f base = o.mul(Mth.cos(a) * Rf * 0.7F).add(b2.mul(Mth.sin(a) * Rf * 0.7F)).add(p);
					FlameMesh.tongue(vc, pose, base, back, Rf * (1.5F + 0.6F * FlameMesh.hash(i * 13 + id)), Rf * 0.7F, time * 2.0F, i * 1.7F + id, 0.12F, FlameMesh.argb(0.9F, 0xFFFFFF), segs);
				}
			}
			FlameMesh.flat(false);
		});
		// 6. éclat lumineux par-dessus (les braises sont les particules de flamme de tick)
		Vector3f bloom = new Vector3f(toCam).mul(Rf * 1.05F).add(p);
		c.col.submitCustomGeometry(c.ps, glowType(FlameMesh.GLOW), (pose, vc) ->
				FlameMesh.glow(vc, pose, inside ? new Vector3f(toCam).mul(0.5F) : bloom, Rf * 1.35F, FlameMesh.argb(0.22F + 0.6F * flash, 0xFFF4D0), c.camRot, 0));

		// 7. pendant la charge : flammes qui montent de la main jusqu'au soleil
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
				c.col.submitCustomGeometry(c.ps, cullType(FlameMesh.FLAME), (pose, vc) -> {
					FlameMesh.flat(true);
					for (int i = 0; i < 3; i++) {
						FlameMesh.tongue(vc, pose, hand, dir, len * k * (1.05F + 0.1F * i), 0.55F + 0.25F * charge, time * 2.4F, i * 3.1F + id, 0.08F,
								FlameMesh.argb(0.9F, 0xFFFFFF), 6);
					}
					FlameMesh.flat(false);
				});
			}
		}
	}

	/** Spirale de feu au sol, flammes qui s'en élèvent, tourbillons de feu qui montent vers le soleil. */
	private void renderGround(MeraFx.Ctx c, double now, float time) {
		float fade = groundFade(now);
		if (fade <= 0.01F) {
			return;
		}
		float G = groundRadius(now);
		Vector3f f = c.rel(feet).add(0, 0.06F, 0);
		boolean far = c.far;
		// disque de spirale (deux couches : la spirale tourne et « avance » vers l'extérieur)
		c.col.submitCustomGeometry(c.ps, glowType(GROUND), (pose, vc) -> {
			disk(vc, pose, f, G, -time * 0.05F, FlameMesh.argb(0.95F * fade, 0xFFFFFF));
			disk(vc, pose, new Vector3f(f).add(0, 0.02F, 0), G * 0.82F, time * 0.035F + 1.3F, FlameMesh.argb(0.45F * fade, 0xFFE0A0));
		});
		// flammes animées dressées sur les anneaux
		int n = far ? 12 : 34;
		c.col.submitCustomGeometry(c.ps, cullType(FlameMesh.SHEET), (pose, vc) -> {
			FlameMesh.flat(true);
			for (int i = 0; i < n; i++) {
				float h1 = FlameMesh.hash(id * 31 + i * 17), h2 = FlameMesh.hash(id * 13 + i * 29 + 3);
				float rr = G * (0.18F + 0.78F * h1);
				float a = h2 * Mth.TWO_PI - time * 0.05F;
				Vector3f b = new Vector3f(Mth.cos(a) * rr, 0, Mth.sin(a) * rr).add(f);
				if (b.lengthSquared() < 2.0F) {
					continue;   // pas de flamme dans la caméra du lanceur
				}
				float h = (0.7F + 1.3F * FlameMesh.hash(i * 7 + 1)) * (0.6F + 0.7F * charge) * fade;
				FlameMesh.sprite(vc, pose, b, new Vector3f(0, 1, 0), h, h * 0.62F, FlameMesh.argb(0.9F * fade, 0xFFFFFF), (int) (time * 0.45F) + i * 3, (i & 1) == 0);
			}
			FlameMesh.flat(false);
		});
		// tourbillon de feu : des langues de flammes partent des anneaux, tournent et montent se fondre dans le soleil
		if (launchAt < 0 && endAt < 0) {
			float k = MeraFx.sm((chargeAge(now) - 3.0F) / 10.0F);
			Vector3f sun = c.rel(at(now));
			Vector3f bottom = new Vector3f(sun).add(0, -radius * 0.7F, 0);
			if (k > 0.01F && bottom.y - f.y > 1.0F) {
				int m = far ? 6 : 12;
				c.col.submitCustomGeometry(c.ps, cullType(FlameMesh.FLAME), (pose, vc) -> {
					FlameMesh.flat(true);
					for (int i = 0; i < m; i++) {
						float h1 = FlameMesh.hash(id * 5 + i * 41);
						float a = i * Mth.TWO_PI / m + time * 0.07F + h1;
						float rr = G * (0.6F + 0.3F * h1);
						Vector3f b = new Vector3f(Mth.cos(a) * rr, 0.0F, Mth.sin(a) * rr).add(f);
						if (b.lengthSquared() < 2.0F) {
							continue;
						}
						// vers le bas du soleil, en tournant (décalage tangentiel)
						Vector3f tang = new Vector3f(-Mth.sin(a), 0, Mth.cos(a)).mul(rr * 0.35F);
						// vise un point du bas du soleil, du même côté (le feu monte presque droit, sans croiser le lanceur)
						Vector3f side = new Vector3f(Mth.cos(a), 0, Mth.sin(a)).mul(radius * 0.55F);
						Vector3f to = new Vector3f(bottom).add(side).add(tang).sub(b);
						float len = to.length() * k * (0.85F + 0.25F * Mth.sin(time * 0.3F + i));
						FlameMesh.tongue(vc, pose, b, to.normalize(), len, 1.5F + 1.2F * charge, time * 1.8F, h1 * 9.0F + i, 0.24F,
								FlameMesh.argb(0.85F * fade, 0xFFFFFF), far ? 4 : 8);
					}
					FlameMesh.flat(false);
				});
			}
		}
	}

	/**
	 * Flammes du bord : langues de feu réparties sur la sphère, mais seulement là où la surface est vue de côté (le bord
	 * du disque vu par la caméra) : elles dessinent une silhouette en feu sans salir la face éclatante.
	 */
	private void rimFlames(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, float r, Vector3f toCam, int count, float time, int segs) {
		for (int i = 0; i < count; i++) {
			float h1 = FlameMesh.hash(id * 7 + i * 31), h2 = FlameMesh.hash(id * 7 + i * 57 + 7), h3 = FlameMesh.hash(id * 7 + i * 91 + 3);
			float y = 1.0F - 2.0F * (i + 0.5F) / count;
			float rad = Mth.sqrt(Math.max(0.0F, 1.0F - y * y));
			float th = i * 2.39996F + time * 0.015F + h1 * 0.4F;
			Vector3f n = new Vector3f(Mth.cos(th) * rad, y, Mth.sin(th) * rad);
			float facing = Math.abs(n.dot(toCam));
			if (facing > 0.32F) {
				continue;
			}
			float edge = 1.0F - facing / 0.32F;
			Vector3f d = new Vector3f(n).add(0, 0.35F, 0).normalize();
			float life = 0.6F + 0.4F * Mth.sin(time * (0.16F + 0.1F * h2) + h3 * 20.0F);
			float len = r * (0.28F + 0.3F * h2 + 0.15F * charge) * life * (0.5F + 0.5F * edge);
			Vector3f base = new Vector3f(n).mul(r * 0.88F).add(c);
			FlameMesh.tongue(vc, pose, base, d, len, r * (0.22F + 0.2F * h3), time, h1 * 10 + i, 0.2F, FlameMesh.argb(0.95F, 0xFFFFFF), segs);
		}
	}

	// ------------------------------------------------------------------ géométrie (normales neutres : jamais assombrie)

	/** Carré de demi-côté half centré en c, perpendiculaire à axis (vers la caméra), tourné de roll : halos exactement face au regard. */
	private static void facing(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, Vector3f axis, float half, int color, float roll) {
		Vector3f a = new Vector3f(), b = new Vector3f();
		GuraMesh.basis(axis, a, b);
		float cr = Mth.cos(roll), sr = Mth.sin(roll);
		Vector3f x = new Vector3f(a).mul(cr).add(new Vector3f(b).mul(sr)).mul(half);
		Vector3f y = new Vector3f(b).mul(cr).sub(new Vector3f(a).mul(sr)).mul(half);
		float[][] k = {{-1, -1, 0, 1}, {1, -1, 1, 1}, {1, 1, 1, 0}, {-1, 1, 0, 0}};
		for (int pass = 0; pass < 1; pass++) {   // rendu sans élimination des faces : une seule face suffit
			for (int j = 0; j < 4; j++) {
				float[] q = k[pass == 0 ? j : 3 - j];
				vert(vc, pose, c.x + x.x * q[0] + y.x * q[1], c.y + x.y * q[0] + y.y * q[1], c.z + x.z * q[0] + y.z * q[1], color, q[2], q[3]);
			}
		}
	}

	/** Sommet déjà placé dans le repère de vue (comme les halos) : pleinement éclairé quelle que soit son orientation. */
	private static void vert(VertexConsumer vc, PoseStack.Pose pose, float x, float y, float z, int color, float u, float w) {
		Vector3f t = pose.pose().transformPosition(new Vector3f(x, y, z));
		GuraMesh.raw(vc, t.x, t.y, t.z, color, u, w);
	}

	/** Sphère lisse (texture répétée uScale fois autour), surface qui ondule légèrement. */
	private static void sphere(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, float r, int color, int slices, int stacks, float uOff, float vOff,
			float uScale, float deform, float time) {
		for (int j = 0; j < stacks; j++) {
			float v0 = (float) j / stacks, v1 = (float) (j + 1) / stacks;
			for (int i = 0; i < slices; i++) {
				float u0 = (float) i / slices, u1 = (float) (i + 1) / slices;
				sv(vc, pose, c, r, u0, v0, color, uOff, vOff, uScale, deform, time);
				sv(vc, pose, c, r, u0, v1, color, uOff, vOff, uScale, deform, time);
				sv(vc, pose, c, r, u1, v1, color, uOff, vOff, uScale, deform, time);
				sv(vc, pose, c, r, u1, v0, color, uOff, vOff, uScale, deform, time);
			}
		}
	}

	private static void sv(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, float r, float u, float v, int color, float uOff, float vOff, float uScale,
			float deform, float time) {
		float th = u * Mth.TWO_PI, ph = v * Mth.PI;
		float s = Mth.sin(ph);
		float nx = s * Mth.cos(th), ny = Mth.cos(ph), nz = s * Mth.sin(th);
		float k = r * (1.0F + deform * (Mth.sin(nx * 5.0F + time * 0.31F) * Mth.cos(ny * 4.0F - time * 0.23F) + 0.5F * Mth.sin(nz * 6.0F + time * 0.41F)));
		vert(vc, pose, c.x + nx * k, c.y + ny * k, c.z + nz * k, color, u * uScale + uOff, v + vOff);
	}

	/** Disque à plat (carré texturé) centré en c, demi-côté g, tourné de ang autour de la verticale. */
	private static void disk(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, float g, float ang, int color) {
		float cs = Mth.cos(ang) * g, sn = Mth.sin(ang) * g;
		float[][] k = {{-1, -1, 0, 0}, {-1, 1, 0, 1}, {1, 1, 1, 1}, {1, -1, 1, 0}};
		for (float[] q : k) {
			float x = q[0] * cs - q[1] * sn, z = q[0] * sn + q[1] * cs;
			vert(vc, pose, c.x + x, c.y, c.z + z, color, q[2], q[3]);
		}
		for (int i = 3; i >= 0; i--) {   // les deux faces (vu d'en dessous aussi)
			float[] q = k[i];
			float x = q[0] * cs - q[1] * sn, z = q[0] * sn + q[1] * cs;
			vert(vc, pose, c.x + x, c.y, c.z + z, color, q[2], q[3]);
		}
	}
}
