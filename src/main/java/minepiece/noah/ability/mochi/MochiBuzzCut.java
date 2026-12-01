package minepiece.noah.ability.mochi;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import minepiece.noah.network.MochiFxPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import static minepiece.noah.ability.mochi.MochiTimes.C_GRAB;
import static minepiece.noah.ability.mochi.MochiTimes.C_HOLD_AT;
import static minepiece.noah.ability.mochi.MochiTimes.C_IMPACT;
import static minepiece.noah.ability.mochi.MochiTimes.C_LIFT_AT;
import static minepiece.noah.ability.mochi.MochiTimes.C_PREP;
import static minepiece.noah.ability.mochi.MochiTimes.C_RANGE;
import static minepiece.noah.ability.mochi.MochiTimes.C_RELEASE;
import static minepiece.noah.ability.mochi.MochiTimes.C_RETRACT;
import static minepiece.noah.ability.mochi.MochiTimes.C_SLAM_DIST;
import static minepiece.noah.ability.mochi.MochiTimes.C_SMASH_AT;
import static minepiece.noah.ability.mochi.MochiTimes.C_TOTAL;

/**
 * V — Buzz Cut Mochi (voir le déroulé dans MochiTimes) : le bras droit de Katakuri devient du mochi et part comme un coup de
 * poing sur l'ennemi le plus proche du viseur ; le poing reste collé à lui et gonfle en une énorme masse hérissée, puis le fait tourner trois fois autour de lui à plat (sans le
 * lever ; seul le mochi tourne, pas le lanceur), de plus en plus vite et de plus en plus loin, puis la masse monte petit à
 * petit jusqu'à la verticale, haut dans le ciel, et le bras raide s'abat comme un marteau : l'ennemi est écrasé au sol.
 * Le serveur DÉPLACE RÉELLEMENT la cible sur la trajectoire partagée (MochiTimes.BuzzPath), tick par tick :
 *  - ce que la masse ou la cible percutent en tournant est blessé et repoussé ;
 *  - les blocs que la masse ou la cible touchent en tournant, en montant et en s'abattant sont détruits (sans objets) ;
 *    seul un bloc indestructible, trop dur ou protégé arrête la rotation : la cible s'y écrase (dégâts) et le bras revient ;
 *  - cible morte, déconnectée, changée de monde, lanceur mort / scellé / déplacé : la cible est relâchée, le bras revient.
 * Écrasement : arrêt bref au contact, gros dégâts, onde de choc (dégâts de zone, config/minepiece-mochi.json),
 * poussière, son grave, et un vrai cratère là où la masse frappe (réglages : config/minepiece-mochi.json).
 */
final class MochiBuzzCut {
	private static final class Cast {
		final ServerPlayer owner;
		final ServerLevel level;
		final long start;
		final int id;
		LivingEntity target;
		long grabAt = -1, endAt = -1;
		MochiTimes.BuzzPath path;
		/** Point d'impact à la surface du sol (le fond du cratère est path.slam). */
		Vec3 surface;
		boolean gravity;
		boolean holding;
		final Set<Integer> bumped = new HashSet<>();

		Cast(ServerPlayer owner, ServerLevel level, long start, int id) {
			this.owner = owner;
			this.level = level;
			this.start = start;
			this.id = id;
		}
	}

	private static final List<Cast> ACTIVE = new ArrayList<>();

	private MochiBuzzCut() {}

	static boolean cast(ServerPlayer owner, ServerLevel level) {
		forget(owner.getUUID());
		Cast c = new Cast(owner, level, level.getGameTime(), MochiAbilities.nextId());
		ACTIVE.add(c);
		Vec3 aim = MochiAbilities.reach(level, owner, owner.getEyePosition(), owner.getLookAngle(), C_RANGE);
		MochiAbilities.send(level, MochiFxPayload.BUZZ, c.id, aim, owner.getLookAngle(), 0, 0, owner.getId(), -1, C_TOTAL);
		MochiPose.set(owner, MochiPose.BUZZ);
		MochiAbilities.anchor(owner, true);
		MochiAbilities.sound(level, owner.position(), SoundEvents.SLIME_BLOCK_PLACE, 1.4F, 0.45F);
		MochiAbilities.sound(level, owner.position(), SoundEvents.HONEY_BLOCK_SLIDE, 1.4F, 0.4F);
		return true;
	}

	static void tick() {
		for (Iterator<Cast> it = ACTIVE.iterator(); it.hasNext();) {
			Cast c = it.next();
			long now = c.level.getGameTime();
			long age = now - c.start;
			if (!MochiAbilities.active(c.owner, c.level)) {
				stop(c, true);
				it.remove();
				continue;
			}
			if (c.endAt >= 0) {
				if (now >= c.endAt) {
					stop(c, false);
					it.remove();
				}
				continue;
			}
			if (age > 0 && age < C_PREP && age % 3 == 0) {
				MochiAbilities.sound(c.level, c.owner.position(), SoundEvents.SLIME_SQUISH, 0.9F, 0.4F + age * 0.03F);
			}
			if (age == 9) {
				MochiAbilities.sound(c.level, c.owner.position(), SoundEvents.HONEY_BLOCK_PLACE, 1.2F, 0.5F);
			}
			if (age == C_PREP) {
				reach(c);
			} else if (age == C_GRAB) {
				grab(c, now);
			} else if (c.holding) {
				holdTick(c, now);
			}
		}
	}

	/** Le bras part vers l'ennemi visé (ou le point visé s'il n'y en a pas). */
	private static void reach(Cast c) {
		c.target = MochiAbilities.aimTarget(c.owner, c.level, C_RANGE, 0.9);
		Vec3 to = c.target != null ? MochiAbilities.center(c.target)
				: MochiAbilities.reach(c.level, c.owner, c.owner.getEyePosition(), c.owner.getLookAngle(), C_RANGE);
		MochiAbilities.send(c.level, MochiFxPayload.BUZZ_REACH, c.id, to, Vec3.ZERO, 0, 0, c.owner.getId(), c.target == null ? -1 : c.target.getId(),
				MochiTimes.C_REACH);
		MochiAbilities.sound(c.level, c.owner.position(), SoundEvents.PLAYER_ATTACK_SWEEP, 1.2F, 0.4F);
		MochiAbilities.sound(c.level, c.owner.position(), SoundEvents.SLIME_JUMP, 1.4F, 0.4F);
	}

	private static boolean valid(Cast c, LivingEntity e) {
		return e != null && e.isAlive() && !e.isRemoved() && e.level() == c.level
				&& !(e instanceof ServerPlayer sp && (sp.hasDisconnected() || sp.isSpectator() || sp.isCreative()));
	}

	/** Saisie : la masse percute la cible, qui reste collée au bout ; la trajectoire (rotation, écrasement) est fixée ici. */
	private static void grab(Cast c, long now) {
		LivingEntity t = c.target;
		ServerPlayer o = c.owner;
		if (!valid(c, t) || t.distanceTo(o) > C_RANGE + 2.5 || !o.hasLineOfSight(t)) {
			miss(c, now);
			return;
		}
		if (t.getBbWidth() > 3.0F || t.getBbHeight() > 4.0F) {
			// trop grosse pour être soulevée : un gros coup quand même
			MochiAbilities.hurt(c.level, o, t, MochiAbilities.damage(o, MochiConfig.get().buzzSlamDamage * 0.5));
			MochiAbilities.send(c.level, MochiFxPayload.IMPACT, 0, MochiAbilities.center(t), t.position().subtract(o.position()), 1.4, 0, o.getId(), -1,
					20);
			miss(c, now);
			return;
		}
		Vec3 feet = o.position();
		Vec3 tc = MochiAbilities.center(t);
		double a0 = Math.atan2(tc.z - feet.z, tc.x - feet.x);
		double dist = Math.sqrt((tc.x - feet.x) * (tc.x - feet.x) + (tc.z - feet.z) * (tc.z - feet.z));
		double dy = tc.y - feet.y;
		Vec3 slam = slamPoint(c, feet, MochiAbilities.flatLook(o), t);
		c.surface = slam;
		if (MochiConfig.get().buzzCrater) {
			slam = craterFloor(c, slam);   // l'ennemi est écrasé au fond du cratère que la masse creuse en frappant
		}
		// trajectoire envoyée aux clients : pieds du lanceur, point d'écrasement, angle, distance, hauteur (millièmes)
		c.path = new MochiTimes.BuzzPath(feet, slam, a0, dist, dy, t.getBbWidth(), t.getBbHeight());
		c.grabAt = now;
		c.gravity = !t.isNoGravity();
		c.holding = true;
		t.setNoGravity(true);
		MochiSticky.root(c.level, t, C_RELEASE + 16);
		MochiAbilities.hurt(c.level, o, t, MochiAbilities.damage(o, MochiConfig.get().buzzGrabDamage));
		MochiAbilities.send(c.level, MochiFxPayload.BUZZ_GRAB, c.id, feet, slam, a0, dist, o.getId(), t.getId(), (int) Math.round(dy * 1000.0));
		// le coup de poing frappe : onde de choc, pâte projetée ; puis le poing colle et gonfle
		boolean haki = MochiAbilities.haki(o);
		MochiAbilities.send(c.level, MochiFxPayload.IMPACT, 0, tc, tc.subtract(o.getEyePosition()), haki ? 1.25 : 1.05, 0, o.getId(), -1, 22);
		MochiAbilities.sound(c.level, tc, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.4F, 0.55F);
		MochiAbilities.sound(c.level, tc, SoundEvents.SLIME_BLOCK_FALL, 1.6F, 0.45F);
		MochiAbilities.sound(c.level, tc, SoundEvents.PLAYER_ATTACK_STRONG, 1.2F, 0.6F);
		MochiAbilities.sound(c.level, tc, SoundEvents.SLIME_ATTACK, 1.4F, 0.4F);
		MochiAbilities.sound(c.level, tc, SoundEvents.HONEY_BLOCK_STEP, 1.4F, 0.4F);
	}

	/** Point d'écrasement : au sol, devant le lanceur, rapproché si un mur ou un vide est plus près. */
	private static Vec3 slamPoint(Cast c, Vec3 feet, Vec3 fwd, LivingEntity t) {
		Vec3 from = feet.add(0, 1.2, 0);
		for (double d = C_SLAM_DIST; d >= 1.6; d -= 0.8) {
			Vec3 to = from.add(fwd.scale(d));
			HitResult hit = c.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, c.owner));
			if (hit.getType() != HitResult.Type.MISS) {
				continue;
			}
			Vec3 g = MochiAbilities.ground(c.level, to, 1.5, 4.0);
			if (g.y < feet.y - 3.5 || g.y > feet.y + 1.6) {
				continue;
			}
			AABB box = t.getDimensions(t.getPose()).makeBoundingBox(g).deflate(0.05);
			if (c.level.noCollision(t, box)) {
				return g;
			}
		}
		return MochiAbilities.ground(c.level, feet.add(fwd.scale(1.6)), 1.5, 4.0);
	}

	private static void holdTick(Cast c, long now) {
		LivingEntity t = c.target;
		ServerPlayer o = c.owner;
		long tau = now - c.grabAt;
		if (!valid(c, t)) {
			miss(c, now);   // cible morte, déconnectée, partie ailleurs : on lâche proprement, le bras revient
			return;
		}
		if (o.position().distanceTo(c.path.feet) > 3.0) {
			miss(c, now);   // le lanceur a été déplacé (téléporté, projeté) : la prise est perdue
			return;
		}
		if (tau < C_RELEASE) {
			Vec3 p = c.path.targetFeet(tau);
			Vec3 next = c.path.targetFeet(tau + 1);
			// obstacles : la masse et la cible détruisent les blocs qu'elles touchent ; seul un bloc indestructible (ou
			// protégé) arrête la rotation : la cible s'y écrase. Pendant le coup de marteau, rien ne l'arrête.
			if (tau < C_IMPACT && !carvePath(c, t, tau) && tau < C_SMASH_AT) {
				wall(c, t, now);
				return;
			}
			MochiAbilities.hold(t, p, next.subtract(p));
			float u = MochiTimes.BuzzPath.spinPhase(tau);
			if (u >= 0) {
				if (tau % 5 == 0) {
					MochiAbilities.sound(c.level, p, SoundEvents.PLAYER_ATTACK_SWEEP, 1.0F, 0.5F + u * 0.6F);
				}
				spinHits(c, t, c.path.mass(tau), p.add(0, t.getBbHeight() * 0.5, 0));
			}
		}
		if (tau == 2 || tau == 5) {
			// le poing collé gonfle en masse hérissée
			MochiAbilities.sound(c.level, t.position(), SoundEvents.SLIME_SQUISH, 1.3F, tau == 2 ? 0.45F : 0.6F);
			MochiAbilities.sound(c.level, t.position(), SoundEvents.HONEY_BLOCK_PLACE, 1.0F, 0.5F);
		}
		if (tau == MochiTimes.C_STICK) {
			MochiAbilities.sound(c.level, t.position(), SoundEvents.SLIME_JUMP, 1.4F, 0.4F);
		}
		if (tau == C_LIFT_AT) {
			MochiAbilities.sound(c.level, c.path.mass(tau), SoundEvents.SLIME_JUMP, 1.6F, 0.35F);
		}
		if (tau == C_HOLD_AT) {
			stomp(c);
		}
		if (tau == C_SMASH_AT) {
			MochiAbilities.sound(c.level, c.path.apex(), SoundEvents.PLAYER_ATTACK_SWEEP, 1.6F, 0.3F);
		}
		if (tau == C_IMPACT) {
			impact(c, t);
		}
		if (tau >= C_RELEASE) {
			releaseTarget(c);
			c.holding = false;
			MochiAbilities.push(t, new Vec3(0, 0.25, 0));
			c.endAt = now + C_RETRACT;
		}
	}

	/** Ce que la masse ou la cible percutent pendant la rotation : blessé et repoussé (une fois chacun). */
	private static void spinHits(Cast c, LivingEntity t, Vec3 mass, Vec3 tc) {
		ServerPlayer o = c.owner;
		for (LivingEntity e : MochiAbilities.targets(o, c.level, new AABB(mass, tc).inflate(MochiTimes.C_MASS + 1.0))) {
			if (e == t || c.bumped.contains(e.getId())) {
				continue;
			}
			Vec3 ce = MochiAbilities.center(e);
			double r = e.getBbWidth() * 0.5;
			if (ce.distanceTo(mass) > MochiTimes.C_MASS + 0.8 + r && ce.distanceTo(tc) > 1.2 + r) {
				continue;
			}
			c.bumped.add(e.getId());
			MochiAbilities.hurt(c.level, o, e, MochiAbilities.damage(o, MochiConfig.get().buzzSpinHitDamage));
			Vec3 out = new Vec3(e.getX() - c.path.feet.x, 0, e.getZ() - c.path.feet.z);
			MochiAbilities.push(e, (out.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : out.normalize()).scale(1.1).add(0, 0.35, 0));
			MochiAbilities.sound(c.level, tc, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.0F, 0.7F);
		}
	}

	/** Le lanceur plante son pied avant d'abattre le bras : le sol se fend sous lui (dessin seulement). */
	private static void stomp(Cast c) {
		Vec3 f = c.owner.position();
		MochiAbilities.send(c.level, MochiFxPayload.IMPACT, 0, f.add(c.path.fwd.scale(0.25)), new Vec3(0, 1, 0), 0.9, 2, c.owner.getId(), -1, 40);
		BlockState ground = c.level.getBlockState(MochiAbilities.below(f));
		if (!ground.isAir()) {
			c.level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), f.x, f.y + 0.1, f.z, 24, 0.5, 0.05, 0.5, 0.15);
		}
		MochiAbilities.sound(c.level, f, SoundEvents.ANVIL_LAND, 0.35F, 0.5F);
		MochiAbilities.sound(c.level, f, SoundEvents.STONE_BREAK, 1.2F, 0.5F);
	}

	/** Écrasement au sol : très gros dégâts, onde de choc (zone), vrai cratère, poussière, son grave. */
	private static void impact(Cast c, LivingEntity t) {
		ServerPlayer o = c.owner;
		MochiConfig cfg = MochiConfig.get();
		boolean haki = MochiAbilities.haki(o);
		Vec3 slam = c.surface != null ? c.surface : c.path.slam;   // surface du sol (l'ennemi est au fond du cratère)
		t.resetFallDistance();
		MochiAbilities.hurt(c.level, o, t, MochiAbilities.damage(o, cfg.buzzSlamDamage));
		double r = cfg.buzzShockRadius;
		if (r > 0.05) {
			for (LivingEntity e : MochiAbilities.targets(o, c.level, new AABB(slam, slam).inflate(r, 2.0, r))) {
				double d = e.position().distanceTo(slam);
				if (e == t || d > r) {
					continue;
				}
				MochiAbilities.hurt(c.level, o, e, MochiAbilities.damage(o, cfg.buzzShockDamage * (1.0 - 0.6 * d / r)));
				Vec3 out = new Vec3(e.getX() - slam.x, 0, e.getZ() - slam.z);
				MochiAbilities.push(e, (out.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : out.normalize()).scale(1.3).add(0, 0.6, 0));
			}
		}
		// mode 4 / 5 : écrasement de Buzz Cut (les clients ajoutent les plaques de terrain, les roches et le dôme d'onde de
		// choc) ; 6 / 7 : idem avec un vrai cratère (taille envoyée : rayon du cratère / 0.9)
		double craterR = craterRadius(o);
		boolean crater = cfg.buzzCrater && craterR >= 1.0;
		double size = crater ? craterR / 0.9 : haki ? 4.0 : 3.6;
		int mode = (crater ? 6 : 4) + (cfg.buzzCameraShake ? 0 : 1);
		MochiAbilities.send(c.level, MochiFxPayload.IMPACT, 0, slam, new Vec3(0, 1, 0), size, mode, o.getId(), -1, 70);
		BlockState ground = c.level.getBlockState(MochiAbilities.below(slam));
		if (!ground.isAir()) {
			BlockParticleOption dirt = new BlockParticleOption(ParticleTypes.BLOCK, ground);
			c.level.sendParticles(dirt, slam.x, slam.y + 0.2, slam.z, 220, 3.0, 0.3, 3.0, 0.4);
			// gerbe de terre projetée tout autour du cratère
			var rnd = c.level.getRandom();
			for (int i = 0; i < 48; i++) {
				double a = i * Math.PI * 2 / 48 + rnd.nextDouble() * 0.2;
				double sp = 0.35 + 0.35 * rnd.nextDouble();
				c.level.sendParticles(dirt, slam.x + Math.cos(a) * 1.4, slam.y + 0.3, slam.z + Math.sin(a) * 1.4, 0, Math.cos(a) * sp,
						0.5 + 0.4 * rnd.nextDouble(), Math.sin(a) * sp, 1.0);
			}
		}
		// explosion de poussière : bouffée qui monte en dôme, nuage qui roule au ras du sol, fumée
		c.level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, slam.x, slam.y + 0.8, slam.z, 1, 0, 0, 0, 0);
		c.level.sendParticles(ParticleTypes.EXPLOSION, slam.x, slam.y + 0.6, slam.z, 6, 2.0, 0.4, 2.0, 0);
		c.level.sendParticles(ParticleTypes.CLOUD, slam.x, slam.y + 0.4, slam.z, 140, 4.0, 0.4, 4.0, 0.16);
		c.level.sendParticles(ParticleTypes.POOF, slam.x, slam.y + 0.3, slam.z, 90, 4.5, 0.3, 4.5, 0.14);
		c.level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, slam.x, slam.y + 0.5, slam.z, 30, 1.8, 0.4, 1.8, 0.05);
		MochiAbilities.sound(c.level, slam, SoundEvents.GENERIC_EXPLODE.value(), 2.2F, haki ? 0.45F : 0.55F);
		MochiAbilities.sound(c.level, slam, SoundEvents.GENERIC_EXPLODE.value(), 1.6F, 0.35F);
		MochiAbilities.sound(c.level, slam, SoundEvents.MACE_SMASH_GROUND_HEAVY, 2.0F, 0.6F);
		MochiAbilities.sound(c.level, slam, SoundEvents.ANVIL_LAND, 1.0F, 0.4F);
		MochiAbilities.sound(c.level, slam, SoundEvents.SLIME_BLOCK_FALL, 2.0F, 0.35F);
		MochiAbilities.sound(c.level, slam, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.6F, 0.45F);
		if (crater) {
			dig(c, slam, craterR);
		}
	}

	// ------------------------------------------------------------------ terrain : cratère, blocs détruits en tournant

	/** Rayon du cratère (un peu plus grand avec le Haki de l'Armement). */
	private static double craterRadius(ServerPlayer o) {
		double r = MochiConfig.get().buzzCraterRadius;
		return r < 1.0 ? 0.0 : r + (MochiAbilities.haki(o) ? 0.4 : 0.0);
	}

	/**
	 * Blocs du cratère autour du point d'impact g (surface du sol) : cuvette profonde au centre (environ 0.6 x le rayon),
	 * bord irrégulier ; ce qui se tient dans la cuvette (herbes, murets) part aussi. Même forme à la saisie et à l'impact.
	 */
	private static List<BlockPos> craterCells(Vec3 g, double r, long seed) {
		List<BlockPos> out = new ArrayList<>();
		java.util.Random rnd = new java.util.Random(seed);
		double depth = Math.max(1.5, r * 0.62);
		int ri = (int) Math.ceil(r);
		BlockPos base = BlockPos.containing(g.x, g.y - 0.5, g.z);   // bloc de sol sous le point d'impact
		for (int dx = -ri; dx <= ri; dx++) {
			for (int dz = -ri; dz <= ri; dz++) {
				double hx = base.getX() + 0.5 + dx - g.x, hz = base.getZ() + 0.5 + dz - g.z;
				double d2 = hx * hx + hz * hz;
				double edge = r * (0.86 + 0.14 * rnd.nextDouble());
				if (d2 > edge * edge) {
					continue;
				}
				int n = (int) Math.floor(depth * (1.0 - d2 / (edge * edge)) + 0.5);   // couches de sol retirées dans cette colonne
				if (n <= 0) {
					continue;
				}
				for (int dy = 2; dy > -n; dy--) {
					out.add(base.offset(dx, dy, dz));
				}
			}
		}
		return out;
	}

	/**
	 * Fond du cratère sous le point d'impact (prévu dès la saisie : la trajectoire y écrase l'ennemi). Un bloc
	 * indestructible ou protégé arrête le creusement.
	 */
	private static Vec3 craterFloor(Cast c, Vec3 g) {
		double r = craterRadius(c.owner);
		Vec3 me = c.owner.position();
		if (r < 1.0 || (g.x - me.x) * (g.x - me.x) + (g.z - me.z) * (g.z - me.z) < 2.1 * 2.1) {
			return g;   // écrasement collé au lanceur : pas de trou sous ses pieds
		}
		int n = (int) Math.floor(Math.max(1.5, r * 0.62) + 0.5);
		BlockPos p = BlockPos.containing(g.x, g.y - 0.5, g.z);
		int dug = 0;
		for (int i = 0; i < n; i++, p = p.below()) {
			BlockState st = c.level.getBlockState(p);
			if (!st.isAir() && !breakable(c, p, st)) {
				break;
			}
			dug++;
		}
		return g.subtract(0, dug, 0);
	}

	/** Creuse le cratère (blocs retirés sans objets ; coffres, blocs trop durs et zones protégées intacts). */
	private static void dig(Cast c, Vec3 g, double r) {
		int fx = 0;
		Vec3 me = c.owner.position();
		for (BlockPos p : craterCells(g, r, c.id)) {
			double ox = p.getX() + 0.5 - me.x, oz = p.getZ() + 0.5 - me.z;
			if (ox * ox + oz * oz < 1.6 * 1.6 && p.getY() < me.y + 2) {
				continue;   // jamais sous les pieds du lanceur (écrasement très près d'un mur)
			}
			BlockState st = c.level.getBlockState(p);
			if (st.isAir() || !breakable(c, p, st)) {
				continue;
			}
			fx = remove(c, p, st, fx);
		}
	}

	/** Un bloc peut-il être détruit par Buzz Cut ? (jamais l'eau, les coffres et autres blocs à contenu, ni les zones protégées) */
	private static boolean breakable(Cast c, BlockPos pos, BlockState st) {
		if (st.isAir() || !st.getFluidState().isEmpty() || st.hasBlockEntity() || !c.level.isLoaded(pos)) {
			return false;
		}
		float h = st.getDestroySpeed(c.level, pos);
		if (h < 0.0F || h > MochiConfig.get().buzzMaxBlockHardness || st.is(BlockTags.WITHER_IMMUNE)) {
			return false;
		}
		if (minepiece.noah.world.shells.ShellsTownProtection.isProtected(c.level, pos)) {
			return false;
		}
		return minepiece.noah.ability.zushi.ZushiTerrain.allowed(c.level, pos, c.owner);
	}

	/** Retire un bloc (sans objet) ; les premiers du tick font leur bruit et leurs éclats, les suivants partent en silence. */
	private static int remove(Cast c, BlockPos p, BlockState st, int fx) {
		if (fx < 10) {
			c.level.destroyBlock(p, false, c.owner);
		} else {
			c.level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_ALL);
			if (fx % 3 == 0) {
				c.level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, st), p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 6, 0.3, 0.3,
						0.3, 0.1);
			}
		}
		return fx + 1;
	}

	/**
	 * Trajet de la masse et de la cible entre le tick précédent et celui-ci (par petits pas : rien n'est sauté à grande
	 * vitesse). Les blocs touchés sont détruits (réglage buzzSpinBreaksBlocks) ; faux si un bloc indestructible ou protégé
	 * bloque encore la cible.
	 */
	private static boolean carvePath(Cast c, LivingEntity t, long tau) {
		boolean breaks = MochiConfig.get().buzzSpinBreaksBlocks;
		double t0 = Math.max(0, tau - 1);
		double dist = Math.max(c.path.targetFeet(t0).distanceTo(c.path.targetFeet(tau)), c.path.mass(t0).distanceTo(c.path.mass(tau)));
		int n = Math.max(1, (int) Math.ceil(dist / 0.5));
		int fx = 0;
		for (int i = 1; i <= n; i++) {
			double tt = t0 + (tau - t0) * i / n;
			AABB box = t.getDimensions(t.getPose()).makeBoundingBox(c.path.targetFeet(tt)).deflate(0.05);
			if (breaks) {
				for (BlockPos p : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
					BlockState st = c.level.getBlockState(p);
					if (breakable(c, p, st)) {
						fx = remove(c, p.immutable(), st, fx);
					}
				}
				Vec3 m = c.path.mass(tt);
				double mr = MochiTimes.C_MASS * 1.15;   // la masse et ses pointes
				int ri = (int) Math.ceil(mr);
				BlockPos mc = BlockPos.containing(m);
				for (BlockPos p : BlockPos.betweenClosed(mc.offset(-ri, -ri, -ri), mc.offset(ri, ri, ri))) {
					if (Vec3.atCenterOf(p).distanceToSqr(m) > mr * mr) {
						continue;
					}
					BlockState st = c.level.getBlockState(p);
					if (breakable(c, p, st)) {
						fx = remove(c, p.immutable(), st, fx);
					}
				}
			}
			if (!c.level.noCollision(t, box)) {
				return false;
			}
		}
		return true;
	}

	/** La cible tournoyante heurte un mur : elle s'y écrase, la rotation s'arrête, le bras revient. */
	private static void wall(Cast c, LivingEntity t, long now) {
		ServerPlayer o = c.owner;
		Vec3 at = MochiAbilities.center(t);
		MochiAbilities.hurt(c.level, o, t, MochiAbilities.damage(o, MochiConfig.get().buzzWallDamage));
		MochiAbilities.send(c.level, MochiFxPayload.IMPACT, 0, at, at.subtract(o.position()), 1.6, 0, o.getId(), -1, 24);
		MochiAbilities.sound(c.level, at, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.4F, 0.5F);
		MochiAbilities.sound(c.level, at, SoundEvents.STONE_BREAK, 1.4F, 0.5F);
		miss(c, now);
	}

	/** Raté ou cible perdue : rien n'est tenu, le bras se rétracte. */
	private static void miss(Cast c, long now) {
		releaseTarget(c);
		c.holding = false;
		MochiAbilities.send(c.level, MochiFxPayload.BUZZ_END, c.id, c.owner.position(), Vec3.ZERO, 0, 0, c.owner.getId(), -1, C_RETRACT);
		c.endAt = now + C_RETRACT;
	}

	private static void releaseTarget(Cast c) {
		LivingEntity t = c.target;
		if (t != null && c.grabAt >= 0 && c.holding) {
			if (c.gravity) {
				t.setNoGravity(false);
			}
			MochiSticky.release(t);
			if (t.isAlive()) {
				MochiSticky.slow(c.level, t, 30);
			}
		}
	}

	private static void stop(Cast c, boolean early) {
		if (early && (c.holding || c.endAt < 0)) {
			releaseTarget(c);
			c.holding = false;
			MochiAbilities.send(c.level, MochiFxPayload.BUZZ_END, c.id, c.owner.position(), Vec3.ZERO, 0, 0, c.owner.getId(), -1, C_RETRACT);
		}
		MochiAbilities.anchor(c.owner, false);
		MochiPose.clear(c.owner, MochiPose.BUZZ);
	}

	static void forget(UUID id) {
		for (Iterator<Cast> it = ACTIVE.iterator(); it.hasNext();) {
			Cast c = it.next();
			if (c.owner.getUUID().equals(id)) {
				stop(c, true);
				it.remove();
			}
		}
	}

	static void cleanupAll() {
		for (Cast c : ACTIVE) {
			if (c.holding) {
				releaseTarget(c);
			}
			MochiAbilities.anchor(c.owner, false);
		}
		ACTIVE.clear();
	}
}
