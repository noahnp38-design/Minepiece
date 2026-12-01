package minepiece.noah.ability.hie;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

import minepiece.noah.network.HieFxPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import static minepiece.noah.ability.hie.HieTimes.X_FROZEN;
import static minepiece.noah.ability.hie.HieTimes.X_LUNGE;
import static minepiece.noah.ability.hie.HieTimes.X_LUNGE_SPEED;
import static minepiece.noah.ability.hie.HieTimes.X_MISS_COS;
import static minepiece.noah.ability.hie.HieTimes.X_MISS_LEN;
import static minepiece.noah.ability.hie.HieTimes.X_MISS_TICKS;
import static minepiece.noah.ability.hie.HieTimes.X_REACH;
import static minepiece.noah.ability.hie.HieTimes.X_SPREAD;
import static minepiece.noah.ability.hie.HieTimes.X_START_RANGE;

/**
 * X — Ice Time : comme Aokiji qui pose la main sur Robin ou Luffy. Le bras droit gèle, le lanceur se fend vers l'avant
 * main tendue (une cible déjà à portée est touchée tout de suite) ; dès que la main touche une créature, le lanceur
 * s'arrête et la tient : la glace part de la main et recouvre tout le corps en X_SPREAD ticks (la créature est figée dès le
 * contact), puis elle reste statue de glace X_FROZEN ticks (voir {@link HieFreeze} : un coup la brise, gros dégâts).
 * Raté (rien touché pendant la fente) : la main frappe le sol, le givre court devant en éventail (ralentit, petits dégâts).
 */
final class HieIceTime {
	/** Dégâts quand la glace a recouvert la cible, dégâts si la statue est brisée, dégâts du givre (raté). */
	static final double DAMAGE = 7.0, BREAK_DAMAGE = 10.0, MISS_DAMAGE = 3.0;

	private static final int LUNGE = 0, GRAB = 1, MISS = 2;

	private static final class Cast {
		final ServerPlayer owner;
		final ServerLevel level;
		final long start;
		final int id;
		final Vec3 dir;
		int phase = LUNGE;
		long phaseAt;
		LivingEntity target;

		Cast(ServerPlayer owner, ServerLevel level) {
			this.owner = owner;
			this.level = level;
			this.start = level.getGameTime();
			this.phaseAt = start;
			this.id = HieAbilities.nextId();
			this.dir = HieAbilities.flatLook(owner);
		}
	}

	private static final List<Cast> ACTIVE = new ArrayList<>();

	private HieIceTime() {}

	static boolean cast(ServerPlayer owner, ServerLevel level) {
		forget(owner.getUUID());
		Cast c = new Cast(owner, level);
		ACTIVE.add(c);
		HieArm.freeze(owner);
		HieAbilities.sound(level, owner.position(), SoundEvents.POWDER_SNOW_STEP, 1.2F, 0.6F);
		HieAbilities.sound(level, owner.position(), SoundEvents.AMETHYST_BLOCK_CHIME, 1.0F, 1.4F);
		LivingEntity close = HieAbilities.aimTarget(owner, level, X_START_RANGE, 0.7);
		if (close != null && touches(c, close, 0.9)) {
			grab(c, close);
			return true;
		}
		HiePose.set(owner, HiePose.TIME_LUNGE);
		HieAbilities.send(level, HieFxPayload.TIME_LUNGE, c.id, owner.position(), c.dir, 0, 0, owner.getId(), -1, X_LUNGE);
		HieAbilities.launch(owner, new Vec3(c.dir.x * X_LUNGE_SPEED, Math.max(0.05, owner.getDeltaMovement().y * 0.3 + 0.08), c.dir.z * X_LUNGE_SPEED));
		HieAbilities.sound(level, owner.position(), SoundEvents.BREEZE_JUMP, 0.8F, 1.2F);
		return true;
	}

	/** Vrai si la main tendue du lanceur (ou presque, marge en blocs) atteint la créature. */
	private static boolean touches(Cast c, LivingEntity e, double margin) {
		Vec3 from = HieAbilities.center(c.owner);
		Vec3 to = from.add(c.dir.scale(X_REACH + margin));
		AABB bb = e.getBoundingBox().inflate(0.35);
		return bb.contains(to) || bb.clip(from, to).isPresent();
	}

	static void tick() {
		for (Iterator<Cast> it = ACTIVE.iterator(); it.hasNext();) {
			Cast c = it.next();
			long now = c.level.getGameTime();
			long t = now - c.phaseAt;
			if (!HieAbilities.active(c.owner, c.level)) {
				end(c);
				it.remove();
				continue;
			}
			switch (c.phase) {
				case LUNGE -> {
					LivingEntity best = null;
					double bestD = Double.MAX_VALUE;
					Vec3 from = HieAbilities.center(c.owner);
					for (LivingEntity e : HieAbilities.targets(c.owner, c.level, new AABB(from, from.add(c.dir.scale(X_REACH))).inflate(1.2))) {
						if (touches(c, e, 0.2)) {
							double d = e.distanceToSqr(c.owner);
							if (d < bestD) {
								bestD = d;
								best = e;
							}
						}
					}
					if (best != null) {
						grab(c, best);
					} else if (t >= X_LUNGE) {
						miss(c);
					} else if (t == 2) {
						// la fente continue (le joueur garde la main sur son propre mouvement)
						HieAbilities.launch(c.owner, new Vec3(c.dir.x * X_LUNGE_SPEED * 0.8, c.owner.getDeltaMovement().y, c.dir.z * X_LUNGE_SPEED * 0.8));
					}
				}
				case GRAB -> {
					LivingEntity e = c.target;
					if (e == null || !e.isAlive() || e.isRemoved()) {
						end(c);
						it.remove();
						continue;
					}
					if (t % 3 == 0) {
						HieParticles.mistAt(c.level, HieAbilities.hand(c.owner), 0.2, 1);
					}
					if (t % 4 == 0) {
						HieAbilities.sound(c.level, HieAbilities.center(e), SoundEvents.GLASS_PLACE, 0.9F, 0.7F + t * 0.06F);
					}
					if (t >= X_SPREAD) {
						// la glace a tout recouvert : statue (voir HieFreeze), le lanceur lâche prise
						HieAbilities.hurt(c.level, c.owner, e, HieAbilities.damage(c.owner, DAMAGE));
						HieParticles.entityHit(c.level, e, 1.0);
						HieAbilities.sound(c.level, HieAbilities.center(e), SoundEvents.AMETHYST_CLUSTER_PLACE, 1.4F, 0.6F);
						HieAbilities.sound(c.level, HieAbilities.center(e), SoundEvents.PLAYER_HURT_FREEZE, 1.2F, 0.7F);
						end(c);
						it.remove();
					}
				}
				default -> {
					if (t >= 10) {
						end(c);
						it.remove();
					}
				}
			}
		}
	}

	/** La main touche la créature : le lanceur s'arrête et la tient, la glace part de la main. */
	private static void grab(Cast c, LivingEntity e) {
		c.phase = GRAB;
		c.phaseAt = c.level.getGameTime();
		c.target = e;
		HieAbilities.launch(c.owner, new Vec3(0, Math.min(0.0, c.owner.getDeltaMovement().y), 0));
		HieAbilities.anchor(c.owner, true);
		HiePose.set(c.owner, HiePose.TIME_GRAB);
		// point de contact : la face de la créature tournée vers le lanceur, à hauteur de la main
		Vec3 toOwner = new Vec3(c.owner.getX() - e.getX(), 0, c.owner.getZ() - e.getZ());
		toOwner = toOwner.lengthSqr() < 1.0E-4 ? c.dir.reverse() : toOwner.normalize();
		double hy = Math.min(e.getBbHeight() * 0.85, Math.max(e.getBbHeight() * 0.35, c.owner.getY() + 1.25 - e.getY()));
		Vec3 contact = e.position().add(toOwner.scale(e.getBbWidth() * 0.5 + 0.05)).add(0, hy, 0);
		HieAbilities.send(c.level, HieFxPayload.TIME_GRAB, c.id, contact, toOwner.reverse(), 0, 0, c.owner.getId(), e.getId(), X_SPREAD);
		HieFreeze.freeze(c.level, c.owner, e, contact, X_SPREAD, X_SPREAD + X_FROZEN, HieAbilities.damage(c.owner, BREAK_DAMAGE));
		HieAbilities.sound(c.level, contact, SoundEvents.PLAYER_HURT_FREEZE, 1.4F, 0.6F);
		HieAbilities.sound(c.level, contact, SoundEvents.AMETHYST_BLOCK_RESONATE, 1.4F, 0.5F);
	}

	/** Rien touché : la main frappe le sol, le givre court devant en éventail. */
	private static void miss(Cast c) {
		c.phase = MISS;
		c.phaseAt = c.level.getGameTime();
		HiePose.set(c.owner, HiePose.TIME_MISS);
		Vec3 at = HieAbilities.ground(c.level, c.owner.position().add(c.dir.scale(0.9)), 1.0, 3.0);
		HieAbilities.send(c.level, HieFxPayload.TIME_MISS, c.id, at, c.dir, X_MISS_LEN, HieAbilities.haki(c.owner) ? 1 : 0, c.owner.getId(), -1,
				X_MISS_TICKS);
		HieParticles.mistBurst(c.level, at, 3.0, 0.8);
		HieAbilities.sound(c.level, at, SoundEvents.GLASS_PLACE, 1.4F, 0.6F);
		HieAbilities.sound(c.level, at, SoundEvents.POWDER_SNOW_BREAK, 1.2F, 0.7F);
		for (LivingEntity e : HieAbilities.targets(c.owner, c.level, new AABB(at, at).inflate(X_MISS_LEN, 2.5, X_MISS_LEN))) {
			Vec3 d = new Vec3(e.getX() - at.x, 0, e.getZ() - at.z);
			double len = d.length();
			if (len > X_MISS_LEN || len < 1.0E-3 || d.scale(1.0 / len).dot(c.dir) < X_MISS_COS || Math.abs(e.getY() - at.y) > 2.5) {
				continue;
			}
			HieAbilities.hurt(c.level, c.owner, e, HieAbilities.damage(c.owner, MISS_DAMAGE));
			HieAbilities.chill(e, 60, 3);
			HieParticles.entityHit(c.level, e, 0.6);
		}
	}

	private static void end(Cast c) {
		HieAbilities.anchor(c.owner, false);
		HiePose.clear(c.owner, HiePose.TIME_LUNGE);
		HiePose.clear(c.owner, HiePose.TIME_GRAB);
		HiePose.clear(c.owner, HiePose.TIME_MISS);
		HieArm.thaw(c.owner, 4);
	}

	static void forget(UUID owner) {
		for (Iterator<Cast> it = ACTIVE.iterator(); it.hasNext();) {
			Cast c = it.next();
			if (c.owner.getUUID().equals(owner)) {
				HieAbilities.anchor(c.owner, false);
				it.remove();
			}
		}
	}

	static void cleanupAll() {
		ACTIVE.clear();
	}
}
