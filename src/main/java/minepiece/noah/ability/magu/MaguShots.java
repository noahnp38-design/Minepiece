package minepiece.noah.ability.magu;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Objets du Magu Magu no Mi suivis par le serveur : poing du Dai Funka, tête de chien de l'Inugami Guren, poings-météores
 * du Ryusei Kazan, et la frappe du Meigo. Aucune entité Minecraft n'est créée : chaque objet est une simple trajectoire
 * calculée ici, avec une collision CONTINUE (segment entre deux ticks contre les blocs et contre les boîtes des
 * entités, élargies du rayon de l'objet), ce qui empêche un objet rapide de traverser une cible ou un mur. Les dégâts de
 * zone vérifient la ligne de vue (pas de dégâts à travers les murs). Les positions sont envoyées aux joueurs proches,
 * qui interpolent entre deux ticks. Un objet n'est jamais simulé hors des tronçons déjà chargés.
 */
final class MaguShots {
	private MaguShots() {}

	/** Pluie de météores d'un Ryusei Kazan : cibles au sol et dégâts déjà infligés par cible (plafond cumulé). */
	static final class Barrage {
		final UUID owner;
		final Vec3 center;
		final double radius;
		final List<Vec3> targets = new ArrayList<>();
		/** Tick (depuis le lancement du météore) de l'impact prévu de chaque météore. */
		final List<Integer> impactAge = new ArrayList<>();
		final Map<UUID, Double> dealt = new HashMap<>();
		Barrage(UUID owner, Vec3 center, double radius) {
			this.owner = owner;
			this.center = center;
			this.radius = radius;
		}
	}

	private static final class Shot {
		final int id;
		final int obj;
		final UUID owner;
		final int ownerNet;
		final ServerLevel level;
		Vec3 pos, vel;
		final Vec3 start;
		int age;
		final double maxRange;
		boolean dead;
		// chien : mâchoire refermée sur la cible (le compte à rebours de l'explosion)
		int bite = -1;
		LivingEntity bitten;
		// météore
		Barrage barrage;
		Vec3 apex, sky, ground;
		int rise, fallStart, impact;
		boolean indicated, whistled;
		double scale = 1.0;

		Shot(int id, int obj, ServerPlayer owner, ServerLevel level, Vec3 pos, Vec3 vel, double maxRange) {
			this.id = id;
			this.obj = obj;
			this.owner = owner.getUUID();
			this.ownerNet = owner.getId();
			this.level = level;
			this.pos = pos;
			this.start = pos;
			this.vel = vel;
			this.maxRange = maxRange;
		}
	}

	private static final List<Shot> SHOTS = new ArrayList<>();
	private static final int MAX_SHOTS = 160;

	static void cleanupAll() {
		SHOTS.clear();
	}

	// ------------------------------------------------------------------ W Dai Funka

	static void fist(ServerPlayer p, ServerLevel level, Vec3 start, Vec3 dir, double speed, double range) {
		Vec3 eye = p.getEyePosition();
		Shot s = new Shot(MaguAbilities.newId(), MaguFxPayload.OBJ_FIST, p, level, start, dir.normalize().scale(speed), range);
		// un mur juste devant : le poing éclate contre lui tout de suite
		BlockHitResult wall = level.clip(new ClipContext(eye, start, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		if (wall.getType() != HitResult.Type.MISS) {
			s.pos = wall.getLocation();
		}
		add(s, 1.0);
		if (wall.getType() != HitResult.Type.MISS) {
			explodeFist(s, wall.getLocation(), Vec3.atLowerCornerOf(wall.getDirection().getUnitVec3i()), null);
		}
	}

	// ------------------------------------------------------------------ X Inugami Guren

	static void hound(ServerPlayer p, ServerLevel level, Vec3 start, Vec3 dir, double speed, double range) {
		Vec3 eye = p.getEyePosition();
		Shot s = new Shot(MaguAbilities.newId(), MaguFxPayload.OBJ_HOUND, p, level, start, dir.normalize().scale(speed), range);
		BlockHitResult wall = level.clip(new ClipContext(eye, start, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		if (wall.getType() != HitResult.Type.MISS) {
			s.pos = wall.getLocation();
		}
		add(s, 1.0);
		if (wall.getType() != HitResult.Type.MISS) {
			startBite(s, wall.getLocation(), null);
		}
	}

	private static void add(Shot s, double scale) {
		while (SHOTS.size() >= MAX_SHOTS) {
			SHOTS.remove(0).dead = true;
		}
		SHOTS.add(s);
		s.scale = scale;
		MaguAbilities.send(s.level, MaguFxPayload.SHOT_SPAWN, s.id, s.pos, s.vel, scale, s.obj, s.ownerNet, s.id * 7919);
	}

	// ------------------------------------------------------------------ V Ryusei Kazan

	/**
	 * Prépare la pluie : centre au sol, cibles réparties intelligemment (les ennemis présents dans la zone attirent une
	 * partie des météores, les autres couvrent le disque sans se chevaucher), heure d'impact de chacun (progressive, ~8 s).
	 */
	static Barrage planBarrage(ServerPlayer p, ServerLevel level, Vec3 center, int n) {
		MaguConfig cfg = MaguConfig.get();
		double r = cfg.ryuseiRadius;
		Barrage b = new Barrage(p.getUUID(), center, r);
		RandomSource rnd = level.getRandom();
		List<Vec3> picks = new ArrayList<>();
		// ennemis dans la zone : un météore sur trois au plus vise directement l'un d'eux (légèrement décalé)
		List<LivingEntity> foes = MaguAbilities.living(level, new AABB(center, center).inflate(r, 8, r), p.getUUID(), p);
		foes.removeIf(e -> e.position().distanceToSqr(center.x, e.getY(), center.z) > r * r);
		foes.sort((x, y) -> Double.compare(x.distanceToSqr(center), y.distanceToSqr(center)));
		int onFoes = Math.min(foes.size() * 2, n / 3);
		for (int i = 0; i < onFoes; i++) {
			LivingEntity e = foes.get(i % foes.size());
			picks.add(e.position().add((rnd.nextDouble() - 0.5) * 2.0, 0, (rnd.nextDouble() - 0.5) * 2.0));
		}
		// reste du disque : spirale de tournesol (répartition régulière) + petit désordre, écart minimal entre impacts
		int rest = n - picks.size();
		double golden = Math.PI * (3.0 - Math.sqrt(5.0));
		double phase = rnd.nextDouble() * Math.PI * 2;
		for (int i = 0; i < rest; i++) {
			double k = (i + 0.5) / rest;
			double rad = r * Math.sqrt(k) * 0.95;
			double a = phase + i * golden;
			Vec3 q = center.add(Math.cos(a) * rad + (rnd.nextDouble() - 0.5) * 1.5, 0, Math.sin(a) * rad + (rnd.nextDouble() - 0.5) * 1.5);
			picks.add(q);
		}
		// ordre de chute : du centre vers l'extérieur avec du désordre (la zone se remplit progressivement)
		Collections.shuffle(picks, new java.util.Random(rnd.nextLong()));
		picks.sort((x, y) -> Double.compare(x.distanceToSqr(center) + rnd.nextDouble() * r * r * 0.5,
				y.distanceToSqr(center) + rnd.nextDouble() * r * r * 0.5));
		int per = Math.max(1, cfg.ryuseiMeteorsPerStrike);
		int strikesSpan = (n / per) * MaguState.RK_STRIKE_EVERY;
		int span = Math.max(cfg.ryuseiDurationTicks - 40, 40);
		for (int i = 0; i < picks.size(); i++) {
			Vec3 g = MaguAbilities.ground(level, p, new Vec3(picks.get(i).x, center.y + 6, picks.get(i).z), 30);
			b.targets.add(g);
			// le i-ème météore part au coup i / per (per météores par coup) ; impacts répartis régulièrement sur span ticks
			int launch = (i / per) * MaguState.RK_STRIKE_EVERY;
			int when = 34 + (int) Math.round((double) i / Math.max(1, n - 1) * span) + rnd.nextInt(5);
			b.impactAge.add(Math.max(when - launch, 30));
		}
		if (strikesSpan > span) {
			b.impactAge.replaceAll(v -> v + 4);
		}
		return b;
	}

	static void skySmoke(ServerLevel level, Barrage b) {
		if (b == null) {
			return;
		}
		MaguConfig cfg = MaguConfig.get();
		// vel.x : durée de la pluie de lave fine qui tombe des nuages (visuelle) ; les nuages restent au-dessus de la zone en
		// feu un moment après les derniers impacts
		MaguAbilities.send(level, MaguFxPayload.SKY_SMOKE, 0, b.center, new Vec3(cfg.ryuseiDurationTicks + 10, 0, 0), b.radius, cfg.ryuseiApex, -1,
				cfg.ryuseiDurationTicks + 200);
	}

	static void launchMeteor(ServerPlayer p, ServerLevel level, Barrage b, int i, Vec3 hand) {
		if (b == null || i >= b.targets.size()) {
			return;
		}
		MaguConfig cfg = MaguConfig.get();
		RandomSource rnd = level.getRandom();
		Vec3 ground = b.targets.get(i);
		Shot s = new Shot(MaguAbilities.newId(), MaguFxPayload.OBJ_METEOR, p, level, hand, new Vec3(0, 1.6, 0), 999);
		s.barrage = b;
		s.ground = ground;
		// montée : jaillit de la main vers le ciel, légèrement écartée
		double ang = rnd.nextDouble() * Math.PI * 2;
		s.apex = new Vec3(hand.x + Math.cos(ang) * 3, p.getY() + cfg.ryuseiApex + rnd.nextDouble() * 4, hand.z + Math.sin(ang) * 3);
		// point de départ de la chute : au-dessus de la cible, décalé côté lanceur (trajectoire qui arrive en biais)
		Vec3 back = new Vec3(p.getX() - ground.x, 0, p.getZ() - ground.z);
		back = back.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : back.normalize();
		s.sky = ground.add(back.scale(5 + rnd.nextDouble() * 3)).add(0, cfg.ryuseiApex * 0.9 + rnd.nextDouble() * 4, 0);
		s.rise = 14;
		s.impact = b.impactAge.get(i);
		s.fallStart = Math.max(s.rise + 4, s.impact - 18);
		double scale = 0.65 + rnd.nextDouble() * 0.5;
		add(s, scale);
	}

	/** Position prévue d'un météore à l'âge t (avant la chute réelle, sans collision : il est très haut dans le ciel). */
	private static Vec3 meteorPath(Shot s, double t) {
		if (t <= s.rise) {
			double k = t / s.rise;
			double e = 1 - (1 - k) * (1 - k);   // décélère en montant
			return s.start.lerp(s.apex, e);
		}
		double k = Mth.clamp((t - s.rise) / Math.max(1.0, s.fallStart - s.rise), 0, 1);
		double e = k * k * (3 - 2 * k);
		Vec3 mid = s.apex.lerp(s.sky, e);
		return mid.add(0, Math.sin(k * Math.PI) * 3.0, 0);   // petite courbe en cloche dans le ciel
	}

	// ------------------------------------------------------------------ C Meigo

	/**
	 * Le coup part à l'instant de l'impact : cible la plus proche dans un cône étroit devant le lanceur, à portée et en
	 * ligne de vue. Explosion concentrée au POINT DE CONTACT réel (surface de la cible face au lanceur, ou le bloc touché).
	 */
	static void meigoStrike(ServerPlayer p, ServerLevel level) {
		MaguConfig cfg = MaguConfig.get();
		Vec3 eye = p.getEyePosition();
		Vec3 look = p.getLookAngle();
		double range = cfg.meigoRange;
		LivingEntity best = null;
		double bestD = 1e9;
		for (LivingEntity e : MaguAbilities.living(level, p.getBoundingBox().inflate(range + 1), p.getUUID(), p)) {
			Vec3 c = e.getBoundingBox().getCenter();
			Vec3 to = c.subtract(eye);
			double d = to.length();
			double reach = range + e.getBbWidth() * 0.5;
			if (d > reach || d < 1.0E-3) {
				continue;
			}
			double cos = to.scale(1 / d).dot(look);
			if (cos < (d < 2.0 ? 0.35 : 0.8)) {
				continue;
			}
			if (!MaguAbilities.sees(level, eye, c, p)) {
				continue;
			}
			if (d < bestD) {
				bestD = d;
				best = e;
			}
		}
		Vec3 contact;
		boolean hit = best != null;
		boolean wall = false;
		if (hit) {
			Vec3 c = best.getBoundingBox().getCenter();
			Optional<Vec3> face = best.getBoundingBox().inflate(0.1).clip(eye, c);
			contact = face.orElse(c);
			float dmg = MaguAbilities.damage(p, cfg.meigoDamage);
			MaguAbilities.hurt(level, p, best, dmg, 4);
			Vec3 kb = new Vec3(look.x, 0, look.z);
			kb = kb.lengthSqr() < 1.0E-4 ? look : kb.normalize();
			MaguAbilities.push(best, kb.scale(cfg.meigoKnockback).add(0, 0.45, 0));
			// éclaboussure de l'explosion concentrée autour du point de contact
			for (LivingEntity e : MaguAbilities.living(level, new AABB(contact, contact).inflate(cfg.meigoSplashRadius), p.getUUID(), p)) {
				if (e == best || !MaguAbilities.sees(level, contact, e.getBoundingBox().getCenter(), p)) {
					continue;
				}
				MaguAbilities.hurt(level, p, e, (float) (dmg * cfg.meigoSplashFactor), 2);
				MaguAbilities.push(e, e.position().subtract(contact).multiply(1, 0, 1).normalize().scale(0.6).add(0, 0.25, 0));
			}
		} else {
			// dans le vide : l'explosion part au bout du bras, ou contre le bloc touché
			Vec3 end = eye.add(look.scale(Math.min(range, 2.4)));
			BlockHitResult b = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
			contact = b.getType() == HitResult.Type.MISS ? end : b.getLocation();
			wall = b.getType() != HitResult.Type.MISS;
		}
		MaguAbilities.send(level, MaguFxPayload.MEIGO_HIT, 0, contact, look, cfg.meigoSplashRadius, hit ? 1 : 0, p.getId(), 0);
		MaguSounds.meigoImpact(level, contact, hit);
		// explosion concentrée dans l'axe du coup : trouée étroite et profonde (derrière la cible, ou dans le bloc frappé)
		boolean puddle = wall && cfg.puddles;
		MaguTerrain.blast(level, contact, look, new MaguTerrain.Shape(cfg.meigoCraterRadius, cfg.meigoCraterDepth, 0.6, false, 6), p,
				bottom -> {
					if (puddle) {
						MaguPuddles.spawn(level, p.getUUID(), bottom, 1.1, p);
					}
				});
	}

	// ------------------------------------------------------------------ tick

	static void tick(MinecraftServer server) {
		for (Iterator<Shot> it = SHOTS.iterator(); it.hasNext();) {
			Shot s = it.next();
			if (!s.dead) {
				s.age++;
				try {
					switch (s.obj) {
						case MaguFxPayload.OBJ_FIST -> tickFlying(s);
						case MaguFxPayload.OBJ_HOUND -> tickHound(s);
						default -> tickMeteor(s);
					}
				} catch (RuntimeException e) {
					s.dead = true;
				}
			}
			if (s.dead) {
				it.remove();
			}
		}
	}

	private static ServerPlayer owner(Shot s) {
		Entity e = s.level.getEntity(s.owner);
		return e instanceof ServerPlayer sp ? sp : null;
	}

	/** Collision continue sur le segment [a, b] : bloc et entités (boîtes élargies de r). */
	private record Hit(Vec3 at, Vec3 normal, LivingEntity entity) {}

	private static Hit sweep(Shot s, Vec3 a, Vec3 b, double r) {
		ServerPlayer owner = owner(s);
		Entity ownerE = s.level.getEntity(s.owner);
		BlockPos bp = BlockPos.containing(b);
		if (!s.level.hasChunkAt(bp)) {
			return new Hit(a, Vec3.ZERO, null);   // jamais de chargement de tronçon : l'objet s'arrête là
		}
		BlockHitResult bh = s.level.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
				ownerE == null ? net.minecraft.world.phys.shapes.CollisionContext.empty() : net.minecraft.world.phys.shapes.CollisionContext.of(ownerE)));
		double blockD = bh.getType() == HitResult.Type.MISS ? Double.MAX_VALUE : bh.getLocation().distanceToSqr(a);
		LivingEntity best = null;
		Vec3 bestAt = null;
		double bestD = blockD;
		for (LivingEntity e : MaguAbilities.living(s.level, new AABB(a, b).inflate(r + 1.0), s.owner, owner)) {
			AABB box = e.getBoundingBox().inflate(r);
			Vec3 at;
			if (box.contains(a)) {
				at = a;
			} else {
				Optional<Vec3> h = box.clip(a, b);
				if (h.isEmpty()) {
					continue;
				}
				at = h.get();
			}
			double d = at.distanceToSqr(a);
			if (d < bestD) {
				bestD = d;
				best = e;
				bestAt = at;
			}
		}
		if (best != null) {
			return new Hit(bestAt, s.vel.normalize().scale(-1), best);
		}
		if (bh.getType() != HitResult.Type.MISS) {
			return new Hit(bh.getLocation(), Vec3.atLowerCornerOf(bh.getDirection().getUnitVec3i()), null);
		}
		return null;
	}

	private static void tickFlying(Shot s) {
		MaguConfig cfg = MaguConfig.get();
		Vec3 next = s.pos.add(s.vel);
		Hit h = sweep(s, s.pos, next, cfg.daiFunkaHitRadius);
		if (h != null) {
			explodeFist(s, h.at(), h.normal(), h.entity());
			return;
		}
		s.pos = next;
		if (s.pos.distanceTo(s.start) > s.maxRange) {
			// bout de la portée : le poing ralentit, se fissure et s'effondre en fragments (pas de disparition sèche)
			s.dead = true;
			MaguAbilities.send(s.level, MaguFxPayload.SHOT_END, s.id, s.pos, s.vel.normalize(), 1.2, s.obj, s.ownerNet, 0);
			return;
		}
		MaguAbilities.send(s.level, MaguFxPayload.SHOT_MOVE, s.id, s.pos, s.vel, s.scale, s.obj, s.ownerNet, s.age);
	}

	private static void explodeFist(Shot s, Vec3 at, Vec3 normal, LivingEntity primary) {
		MaguConfig cfg = MaguConfig.get();
		s.dead = true;
		s.pos = at;
		ServerPlayer owner = owner(s);
		float dmg = MaguAbilities.damage(owner, cfg.daiFunkaDamage);
		blast(s, at, cfg.daiFunkaBlastRadius, dmg, cfg.daiFunkaKnockback, primary, null);
		MaguAbilities.send(s.level, MaguFxPayload.SHOT_END, s.id, at, normal, cfg.daiFunkaBlastRadius, s.obj, s.ownerNet, 1);
		MaguSounds.bigImpact(s.level, at, 1.0F);
		// le poing s'enfonce dans ce qu'il frappe (mur, sol) : cavité dans le sens du coup, un peu vers la surface touchée
		Vec3 d = flight(s);
		if (primary == null && normal.lengthSqr() > 1.0E-4) {
			d = d.add(normal.scale(-0.6)).normalize();
		}
		MaguTerrain.blast(s.level, at, d, new MaguTerrain.Shape(cfg.daiFunkaCraterRadius, cfg.daiFunkaCraterDepth, 1.6, false, 12), owner,
				bottom -> puddlesAround(s, bottom, 2.2, 2));
	}

	private static Vec3 flight(Shot s) {
		return s.vel.lengthSqr() > 1.0E-6 ? s.vel.normalize() : new Vec3(0, -1, 0);
	}

	private static void tickHound(Shot s) {
		MaguConfig cfg = MaguConfig.get();
		if (s.bite >= 0) {
			// mâchoire refermée : le chien reste planté dans sa proie le temps de la morsure, puis explose
			if (s.bitten != null && s.bitten.isAlive()) {
				s.pos = s.bitten.getBoundingBox().getCenter();
			}
			if (--s.bite <= 0) {
				ServerPlayer owner = owner(s);
				float dmg = MaguAbilities.damage(owner, cfg.inugamiDamage);
				s.dead = true;
				blast(s, s.pos, cfg.inugamiBlastRadius, dmg, cfg.inugamiKnockback, s.bitten, null);
				MaguAbilities.send(s.level, MaguFxPayload.SHOT_END, s.id, s.pos, s.vel.normalize().scale(-1), cfg.inugamiBlastRadius, s.obj,
						s.ownerNet, 1);
				MaguSounds.bigImpact(s.level, s.pos, 0.85F);
				// la mâchoire arrache le terrain autour de la morsure
				MaguTerrain.blast(s.level, s.pos, flight(s), new MaguTerrain.Shape(cfg.inugamiCraterRadius, cfg.inugamiCraterDepth, 1.4, false, 10),
						owner, bottom -> puddlesAround(s, bottom, 1.8, 2));
			} else {
				MaguAbilities.send(s.level, MaguFxPayload.SHOT_MOVE, s.id, s.pos, Vec3.ZERO, s.scale, s.obj, s.ownerNet, s.age);
			}
			return;
		}
		// le chien vole droit mais ondule légèrement (oscillations de la tête : visuelles, côté client)
		Vec3 next = s.pos.add(s.vel);
		Hit h = sweep(s, s.pos, next, cfg.inugamiHitRadius);
		if (h != null) {
			startBite(s, h.at(), h.entity());
			return;
		}
		s.pos = next;
		if (s.pos.distanceTo(s.start) > s.maxRange) {
			s.dead = true;
			MaguAbilities.send(s.level, MaguFxPayload.SHOT_END, s.id, s.pos, s.vel.normalize(), 1.0, s.obj, s.ownerNet, 0);
			return;
		}
		MaguAbilities.send(s.level, MaguFxPayload.SHOT_MOVE, s.id, s.pos, s.vel, s.scale, s.obj, s.ownerNet, s.age);
	}

	private static void startBite(Shot s, Vec3 at, LivingEntity target) {
		MaguConfig cfg = MaguConfig.get();
		s.pos = at;
		s.bitten = target;
		s.bite = Math.max(1, cfg.inugamiBiteTicks);
		MaguAbilities.send(s.level, MaguFxPayload.HOUND_BITE, s.id, at, s.vel.normalize(), 1.0, s.obj, s.ownerNet, s.bite);
		MaguSounds.jawSnap(s.level, at);
	}

	private static void tickMeteor(Shot s) {
		MaguConfig cfg = MaguConfig.get();
		if (s.age < s.fallStart) {
			Vec3 next = meteorPath(s, s.age);
			Vec3 v = next.subtract(s.pos);
			s.pos = next;
			s.vel = v;
			if (s.age % 2 == 0 || s.age == s.fallStart - 1) {
				MaguAbilities.send(s.level, MaguFxPayload.SHOT_MOVE, s.id, s.pos, s.vel, s.scale, s.obj, s.ownerNet, s.age);
			}
			indicate(s, cfg);
			return;
		}
		// chute réelle : accélère vers la cible, collision continue
		int fall = Math.max(1, s.impact - s.fallStart);
		double k = Mth.clamp((s.age - s.fallStart + 1) / (double) fall, 0, 1.4);
		Vec3 next = s.sky.lerp(s.ground, k * k);
		if (k >= 1.0) {
			next = s.ground.add(s.ground.subtract(s.sky).normalize().scale((k - 1) * 10));
		}
		Hit h = sweep(s, s.pos, next, 0.7 * s.scale);
		if (!s.whistled) {
			s.whistled = true;
			MaguSounds.whistle(s.level, s.sky.lerp(s.ground, 0.3), 0.85F + (float) s.scale * 0.2F);
		}
		indicate(s, cfg);
		if (h != null) {
			meteorImpact(s, h.at(), h.normal(), h.entity());
			return;
		}
		s.vel = next.subtract(s.pos);
		s.pos = next;
		if (s.age > s.impact + 30) {
			meteorImpact(s, s.pos, new Vec3(0, 1, 0), null);
			return;
		}
		MaguAbilities.send(s.level, MaguFxPayload.SHOT_MOVE, s.id, s.pos, s.vel, s.scale, s.obj, s.ownerNet, s.age);
	}

	private static void indicate(Shot s, MaguConfig cfg) {
		if (s.indicated || s.age < s.impact - cfg.ryuseiIndicatorTicks) {
			return;
		}
		s.indicated = true;
		// une partie des impacts est annoncée au sol (zone de danger), les autres surprennent
		if (((s.id * 2654435761L) >>> 16 & 1023) / 1024.0 < cfg.ryuseiIndicatorChance) {
			MaguAbilities.send(s.level, MaguFxPayload.INDICATOR, s.id, s.ground, Vec3.ZERO, cfg.ryuseiImpactRadius * s.scale, 0, s.ownerNet,
					Math.max(1, s.impact - s.age));
		}
	}

	private static void meteorImpact(Shot s, Vec3 at, Vec3 normal, LivingEntity primary) {
		MaguConfig cfg = MaguConfig.get();
		s.dead = true;
		s.pos = at;
		ServerPlayer owner = owner(s);
		double radius = cfg.ryuseiImpactRadius * (0.8 + 0.4 * s.scale);
		float dmg = MaguAbilities.damage(owner, cfg.ryuseiDamagePerImpact);
		blast(s, at, radius, dmg, 0.9, primary, s.barrage);
		MaguAbilities.send(s.level, MaguFxPayload.SHOT_END, s.id, at, normal, radius, s.obj, s.ownerNet, 1);
		MaguSounds.bigImpact(s.level, at, 0.8F + (float) s.scale * 0.2F);
		// cratère : le météore s'écrase dans le sol (s'il a percuté quelqu'un, le cratère se creuse sous lui), en cuvette un
		// peu inclinée dans le sens de la chute, bord déchiqueté et bourrelet de débris
		Vec3 hole = primary != null ? groundBelow(s.level, at) : at;
		Vec3 d = flight(s).add(0, -1.5, 0).normalize();
		// tailles variées (une trentaine de météores) : les gros poings creusent de grands cratères (~8 blocs de rayon, ~6 de
		// profondeur), les petits des trous plus modestes (~4 de rayon), sans quoi toute la zone ne serait qu'une seule fosse
		double big = Mth.clamp((s.scale - 0.65) / 0.5, 0.0, 1.0);
		MaguTerrain.Shape shape = new MaguTerrain.Shape(cfg.ryuseiCraterRadius * (0.5 + 0.55 * big),
				cfg.ryuseiCraterDepth * (0.6 + 0.5 * big), 2.6, true, 8 + (int) (14 * big));
		// la lave tombée reste au fond du cratère et l'embrase (visuel + brûlure, aucun bloc de lave posé) : une grande flaque
		// en feu, et une éclaboussure en feu à côté une fois sur deux
		MaguTerrain.blast(s.level, hole, d, shape, owner, bottom -> {
			if (cfg.puddles) {
				RandomSource rnd = s.level.getRandom();
				double r = cfg.ryuseiLavaRadius * (0.75 + 0.55 * big);   // la lave remplit le fond, plus large dans les grands cratères
				MaguPuddles.spawn(s.level, s.owner, bottom, r, owner, cfg.ryuseiLavaTicks, true);
				if (rnd.nextBoolean()) {
					double a = rnd.nextDouble() * Math.PI * 2, dist = r * (1.1 + rnd.nextDouble() * 0.6);
					MaguPuddles.spawn(s.level, s.owner, bottom.add(Math.cos(a) * dist, 1.5, Math.sin(a) * dist), r * 0.55, owner,
							(int) (cfg.ryuseiLavaTicks * 0.8), true);
				}
			}
		});
	}

	/** Sol sous un point (jusqu'à 8 blocs plus bas), ou le point lui-même. */
	private static Vec3 groundBelow(ServerLevel level, Vec3 at) {
		BlockHitResult g = level.clip(new ClipContext(at, at.add(0, -8, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
				net.minecraft.world.phys.shapes.CollisionContext.empty()));
		return g.getType() == HitResult.Type.MISS ? at : g.getLocation();
	}

	/**
	 * Explosion volcanique : la cible touchée prend tous les dégâts ; autour, dégâts décroissants avec la distance, et
	 * seulement en ligne de vue du centre. Ryusei Kazan : plafond des dégâts cumulés par cible (barrage).
	 */
	private static void blast(Shot s, Vec3 at, double radius, float damage, double knock, LivingEntity primary, Barrage cap) {
		ServerPlayer owner = owner(s);
		MaguConfig cfg = MaguConfig.get();
		double capAmount = cfg.ryuseiMaxDamagePerTarget * cfg.damageMultiplier;
		Vec3 dir = s.vel.lengthSqr() > 1.0E-6 ? s.vel.normalize() : new Vec3(0, -1, 0);
		List<LivingEntity> victims = MaguAbilities.living(s.level, new AABB(at, at).inflate(radius + 1), s.owner, owner);
		if (primary != null && !victims.contains(primary) && MaguAbilities.canTarget(owner, s.owner, primary)) {
			victims.add(primary);
		}
		for (LivingEntity e : victims) {
			AABB box = e.getBoundingBox();
			Vec3 near = new Vec3(Mth.clamp(at.x, box.minX, box.maxX), Mth.clamp(at.y, box.minY, box.maxY), Mth.clamp(at.z, box.minZ, box.maxZ));
			double d = near.distanceTo(at);
			boolean isPrimary = e == primary;
			if (!isPrimary && (d > radius || !MaguAbilities.sees(s.level, at.add(0, 0.2, 0), box.getCenter(), e))) {
				continue;
			}
			double amount = isPrimary ? damage : damage * (1.0 - 0.6 * Mth.clamp(d / radius, 0, 1)) * 0.8;
			if (cap != null) {
				double already = cap.dealt.getOrDefault(e.getUUID(), 0.0);
				amount = Math.min(amount, capAmount - already);
				if (amount <= 0.05) {
					continue;
				}
				cap.dealt.put(e.getUUID(), already + amount);
			}
			MaguAbilities.hurt(s.level, owner, e, (float) amount, isPrimary ? 4 : 2);
			Vec3 away = box.getCenter().subtract(at);
			away = new Vec3(away.x, 0, away.z);
			Vec3 push = (isPrimary ? dir.multiply(1, 0, 1) : away).normalize().scale(knock * (isPrimary ? 1.0 : 0.6)).add(0, 0.42, 0);
			MaguAbilities.push(e, push);
		}
	}

	/** Projections de magma autour d'un impact : quelques flaques temporaires. */
	private static void puddlesAround(Shot s, Vec3 at, double r, int count) {
		if (!MaguConfig.get().puddles) {
			return;
		}
		RandomSource rnd = s.level.getRandom();
		ServerPlayer owner = owner(s);
		MaguPuddles.spawn(s.level, s.owner, at, r, owner);
		for (int i = 1; i < count; i++) {
			double a = rnd.nextDouble() * Math.PI * 2, d = r * (1.0 + rnd.nextDouble());
			MaguPuddles.spawn(s.level, s.owner, at.add(Math.cos(a) * d, 0.5, Math.sin(a) * d), r * 0.55, owner);
		}
	}
}
