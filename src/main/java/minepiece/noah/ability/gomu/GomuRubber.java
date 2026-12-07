package minepiece.noah.ability.gomu;

import minepiece.noah.MinePiece;
import minepiece.noah.ability.DemonCurse;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Gomu Gomu no Mi : corps en caoutchouc. Comme Luffy, les projectiles CONTONDANTS ne le blessent pas : ils s'enfoncent
 * dans son corps, qui se déforme, puis repartent d'où ils viennent (sur la même trajectoire, un peu plus vite) et peuvent
 * toucher celui qui a tiré.
 *  - balles d'armes à feu instantanées (Marine tireur, et toute future arme à balle) : bullet(), appelé par le tir à la
 *    place des dégâts ; la balle renvoyée suit une nouvelle trajectoire et touche le premier obstacle ;
 *  - boulets et autres projectiles (entités) : ceux du tag d'entités minepiece:rubber_bounce (boulet Baggy ; les futurs
 *    boulets de canon s'y ajoutent, data/minepiece/tags/entity_type/rubber_bounce.json) sont renvoyés par le système de
 *    déviation du jeu (Entity.deflection, mixin/GomuRubberMixin), avant d'exploser ou de toucher.
 * Les lames, flèches, tridents (perçants) et les attaques de fruits ne sont PAS renvoyés. Fruit scellé (Malédiction du
 * Démon, granit marin, sceau du Yami) : plus de caoutchouc, le projectile touche normalement.
 * Chez les clients : le corps s'enfonce puis rebondit (petite balle), ou gonfle comme un ballon (boulet) ; voir
 * GomuFxPayload.BOUNCE et client/gomu/GomuFx.
 */
public final class GomuRubber {
	/** Projectiles (entités) renvoyés par le caoutchouc : boulets de canon, boulets Baggy... */
	public static final TagKey<EntityType<?>> BOUNCE = TagKey.create(Registries.ENTITY_TYPE, MinePiece.id("rubber_bounce"));
	/** Vitesse de renvoi (x la vitesse d'arrivée) : le caoutchouc tendu renvoie plus fort qu'il n'a reçu. */
	public static final double RESTITUTION = 1.06;
	/** Au-delà de cette largeur, un projectile est un boulet (le corps gonfle comme un ballon au lieu de s'enfoncer). */
	public static final float HEAVY_WIDTH = 0.3F;

	/** Déviation des projectiles par le caoutchouc (appliquée par le jeu, côté serveur). */
	public static final ProjectileDeflection DEFLECTION = (projectile, entity, random, unused) -> bounce(projectile, entity, random);

	private GomuRubber() {}

	/** Le corps de ce joueur est en caoutchouc en ce moment (Gomu Gomu no Mi, fruit non scellé, vivant). */
	public static boolean rubber(Entity e) {
		return e instanceof ServerPlayer p && p.isAlive() && !p.isSpectator() && p.getAttached(ModAttachments.FRUIT) == DevilFruit.GOMU_GOMU_NO_MI
				&& !DemonCurse.isSuppressed(p);
	}

	/** Ce projectile rebondit sur cette entité (appelé par Entity.deflection, côté serveur). */
	public static boolean bounces(Entity target, Projectile projectile) {
		return !target.level().isClientSide() && projectile.typeHolder().is(BOUNCE) && rubber(target);
	}

	/**
	 * Le boulet repart d'où il vient : vitesse inversée, il remonte sa propre courbe (la pesanteur la refait à l'envers)
	 * jusqu'au lanceur ; un peu plus vite pour compenser la résistance de l'air, à peine dévié sur les côtés.
	 */
	static void bounce(Projectile projectile, Entity entity, RandomSource random) {
		Vec3 v = projectile.getDeltaMovement();
		Vec3 in = v.lengthSqr() < 1.0E-6 ? entity.getLookAngle() : v.normalize();
		double speed = Math.max(0.5, v.length() * RESTITUTION);
		Vec3 back = in.scale(-1).add((random.nextDouble() - 0.5) * 0.04, 0.0, (random.nextDouble() - 0.5) * 0.04).normalize();
		projectile.setDeltaMovement(back.scale(speed));
		projectile.setYRot((float) (Mth.atan2(back.x, back.z) * Mth.RAD_TO_DEG));
		projectile.setXRot((float) (Mth.atan2(back.y, back.horizontalDistance()) * Mth.RAD_TO_DEG));
		projectile.yRotO = projectile.getYRot();
		projectile.xRotO = projectile.getXRot();
		projectile.needsSync = true;
		if (entity instanceof ServerPlayer p && p.level() instanceof ServerLevel level) {
			Vec3 at = surface(p, projectile.position(), in);
			effects(level, p, at, in, projectile.getBbWidth() >= HEAVY_WIDTH);
		}
	}

	/**
	 * Une balle instantanée (arme à feu) touche ce joueur en caoutchouc en at, dans la direction dir : elle s'enfonce, puis
	 * repart vers le tireur (nouvelle trajectoire, petite imprécision) et touche le premier obstacle (bloc ou créature,
	 * jamais le joueur lui-même). Vrai si la balle a rebondi (le tir ne doit alors pas blesser ce joueur).
	 *
	 * @param shooter celui qui a tiré (peut être touché par sa propre balle), null si inconnu
	 * @param damage  dégâts de la balle (ceux qu'elle aurait faits au joueur)
	 * @param range   portée de la balle renvoyée (blocs)
	 */
	public static boolean bullet(ServerLevel level, ServerPlayer target, Vec3 at, Vec3 dir, Entity shooter, float damage, double range) {
		if (!rubber(target)) {
			return false;
		}
		Vec3 in = dir.lengthSqr() < 1.0E-6 ? target.getLookAngle().scale(-1) : dir.normalize();
		RandomSource random = target.getRandom();
		Vec3 back = in.scale(-1).add(random.triangle(0, 0.08), random.triangle(0, 0.06) + 0.02, random.triangle(0, 0.08)).normalize();
		Vec3 from = surface(target, at, in).add(back.scale(0.15));
		Vec3 to = from.add(back.scale(range));
		BlockHitResult block = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, target));
		if (block.getType() != HitResult.Type.MISS) {
			to = block.getLocation();
		}
		// première créature sur la trajectoire de retour (le tireur compris)
		Entity victim = null;
		double best = Double.MAX_VALUE;
		for (Entity e : level.getEntities(target, new AABB(from, to).inflate(1.0), e -> e instanceof LivingEntity && e.isAlive() && e.isPickable()
				&& !(e instanceof ServerPlayer sp && sp.isSpectator()))) {
			var hit = e.getBoundingBox().inflate(e.getPickRadius() + 0.1).clip(from, to);
			if (hit.isPresent() && hit.get().distanceToSqr(from) < best) {
				best = hit.get().distanceToSqr(from);
				victim = e;
			}
		}
		if (victim != null) {
			to = from.add(back.scale(Math.sqrt(best)));
			DamageSource source = level.damageSources().playerAttack(target);
			victim.hurtServer(level, source, damage);
			level.sendParticles(ParticleTypes.CRIT, to.x, to.y, to.z, 6, 0.1, 0.1, 0.1, 0.2);
		} else {
			level.sendParticles(ParticleTypes.SMOKE, to.x, to.y, to.z, 4, 0.05, 0.05, 0.05, 0.02);
		}
		// traînée de la balle renvoyée
		double length = from.distanceTo(to);
		for (double d = 0.5; d < length; d += 0.6) {
			Vec3 p = from.add(back.scale(d));
			level.sendParticles(ParticleTypes.SMOKE, p.x, p.y, p.z, 1, 0.0, 0.0, 0.0, 0.0);
		}
		level.playSound(null, to.x, to.y, to.z, SoundEvents.ARROW_HIT, SoundSource.PLAYERS, 0.6F, 1.6F);
		effects(level, target, from.subtract(back.scale(0.15)), in, false);
		return true;
	}

	/** Point de la surface du corps touché, sur la droite d'arrivée. */
	private static Vec3 surface(ServerPlayer p, Vec3 at, Vec3 in) {
		AABB body = p.getBoundingBox().inflate(0.05);
		return body.clip(at.subtract(in.scale(2.0)), at.add(in.scale(0.5))).orElse(at);
	}

	/** Sons (caoutchouc qui s'enfonce puis claque), petites particules, et déformation du corps chez tous les clients. */
	private static void effects(ServerLevel level, ServerPlayer p, Vec3 at, Vec3 in, boolean heavy) {
		Vec3 c = p.position().add(0, p.getBbHeight() * 0.55, 0);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.SLIME_SQUISH, SoundSource.PLAYERS, heavy ? 1.4F : 1.0F, heavy ? 0.5F : 0.9F);
		level.playSound(null, c.x, c.y, c.z, heavy ? SoundEvents.SLIME_JUMP : SoundEvents.SLIME_JUMP_SMALL, SoundSource.PLAYERS,
				heavy ? 1.3F : 1.0F, heavy ? 0.6F : 1.3F);
		if (heavy) {
			level.playSound(null, c.x, c.y, c.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.8F, 0.6F);
		}
		level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, heavy ? 8 : 4, 0.08, 0.08, 0.08, 0.15);
		GomuAbilities.send(level, GomuFxPayload.BOUNCE, p, at, in, heavy ? 3 : 1, 0, 0, 0);
	}
}
