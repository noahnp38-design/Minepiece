package minepiece.noah.ability.galaxy;

import static minepiece.noah.ability.galaxy.GalaxyTimeline.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import minepiece.noah.MinePiece;
import minepiece.noah.ability.mochi.MochiAbilities;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * V Galaxy Impact (Garp) : le lanceur se propulse dans le ciel, reste suspendu pendant que le Haki de l'Armement et le Haki
 * des Rois se concentrent dans son poing, puis frappe DEPUIS LES AIRS en direction du sol : le poing ne touche jamais le
 * sol, c'est une onde de pression qui descend et écrase la zone visée (dôme, anneaux, fissures, débris). Il redescend
 * ensuite bras croisés. Chronologie : GalaxyTimeline (120 ticks).
 * <p>
 * Le serveur décide de tout ce qui compte : hauteur réelle (plafond), cible (choisie au lancement, là où le joueur regarde),
 * trajectoire imposée tick par tick (gravité coupée, aucune plateforme), dégâts (une seule fois par cible), recul,
 * étourdissement, cratère optionnel, sons. Les clients rejouent la chronologie à partir du paquet de lancement (pose,
 * cinématique du lanceur, éclairs, onde, dôme : client/galaxy).
 */
public final class GalaxyImpact {
	/** En dessous de cette place libre au-dessus de la tête, l'attaque est refusée (avant toute recharge). */
	private static final double MIN_HEIGHT = 8.0;
	/** Le lanceur ne prend pas de dégâts de chute pendant ce temps après la fin (s'il n'est pas encore au sol). */
	private static final int SAFE_FALL_TICKS = 200;

	private static final class Cast {
		final UUID id;
		final long start;
		final ResourceKey<Level> dimension;
		final Vec3 forward;
		final Vec3 origin, apex, target;
		final float seed;
		final boolean airborne;
		final Set<UUID> struck = new HashSet<>();
		/** Sol sous le sommet (fin de la descente), null au-dessus du vide. */
		Vec3 landing;
		/** Cratère (seulement si terrainDamage) : blocs à creuser, du centre vers le bord, un anneau par tick. */
		List<BlockPos> crater;
		int craterDone;

		Cast(UUID id, long start, ResourceKey<Level> dimension, Vec3 forward, Vec3 origin, Vec3 apex, Vec3 target, float seed,
				boolean airborne) {
			this.id = id;
			this.start = start;
			this.dimension = dimension;
			this.forward = forward;
			this.origin = origin;
			this.apex = apex;
			this.target = target;
			this.seed = seed;
			this.airborne = airborne;
		}
	}

	private static final Map<UUID, Cast> CASTS = new HashMap<>();
	/** Lanceurs qui viennent de finir en l'air (au-dessus du vide, interruption) : pas de dégâts de chute jusqu'au sol. */
	private static final Map<UUID, int[]> SAFE_FALL = new HashMap<>();
	private static final Identifier ANCHOR_JUMP = MinePiece.id("galaxy_anchor_jump");
	/** Gravité coupée pendant tout le vol (la trajectoire est imposée par le serveur). */
	private static final Identifier FLOAT_ID = MinePiece.id("galaxy_float");

	private GalaxyImpact() {}

	public static boolean active(ServerPlayer p) {
		return CASTS.containsKey(p.getUUID());
	}

	/** Le lanceur est-il protégé des dégâts de chute (attaque en cours ou juste finie en l'air) ? */
	public static boolean noFallDamage(ServerPlayer p) {
		return active(p) || SAFE_FALL.containsKey(p.getUUID());
	}

	public static void cleanupAll() {
		CASTS.clear();
		SAFE_FALL.clear();
	}

	/** Mort, déconnexion, changement de dimension : tout est rendu tout de suite (gravité, contrôles, caméra). */
	public static void cancel(ServerPlayer p) {
		Cast c = CASTS.remove(p.getUUID());
		if (c == null) {
			return;
		}
		release(p);
		if (p.level() instanceof ServerLevel level) {
			broadcast(level, p.position(), GalaxyFxPayload.at(GalaxyFxPayload.CANCEL, p.getId(), p.getX(), p.getY(), p.getZ(), 0, 0));
		}
		// le client du lanceur rend sa caméra même s'il a changé de dimension (hors de portée des autres)
		ServerPlayNetworking.send(p, GalaxyFxPayload.at(GalaxyFxPayload.CANCEL, p.getId(), p.getX(), p.getY(), p.getZ(), 0, 0));
	}

	/**
	 * Lancement. Refusé proprement (false : pas de recharge) sans maîtrise suffisante du Haki ou sans assez de place
	 * au-dessus de la tête ; sous un plafond un peu bas, la propulsion est raccourcie.
	 */
	public static boolean start(ServerPlayer p) {
		if (!(p.level() instanceof ServerLevel level) || p.isSpectator() || p.isPassenger()) {
			return false;
		}
		GalaxyConfig cfg = GalaxyConfig.get();
		if (!GalaxyMastery.check(p)) {
			return false;
		}
		double room = headroom(level, p, cfg.galaxyImpactHeight + 2.0);
		double height = Math.min(cfg.galaxyImpactHeight, room - 1.0);
		if (height < MIN_HEIGHT) {
			p.sendSystemMessage(Component.translatable("message.minepiece.galaxy.no_room"), true);
			return false;
		}
		Vec3 look = p.getLookAngle().multiply(1, 0, 1);
		Vec3 forward = look.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0, p.getYRot()) : look.normalize();
		Vec3 origin = p.position();
		Vec3 apex = origin.add(0, height, 0);
		Vec3 target = target(level, p, origin, apex, forward, cfg);
		boolean airborne = !p.onGround() && !p.isInWater();
		float seed = level.getRandom().nextFloat() * 100000.0F;
		Cast c = new Cast(p.getUUID(), level.getGameTime(), level.dimension(), forward, origin, apex, target, seed, airborne);
		CASTS.put(p.getUUID(), c);
		SAFE_FALL.remove(p.getUUID());
		anchor(p, true);
		if (airborne) {
			floating(p, true);
			push(p, Vec3.ZERO, true);
		}
		p.causeFoodExhaustion((float) cfg.exhaustion);
		broadcast(level, origin, new GalaxyFxPayload(GalaxyFxPayload.IMPACT_START, p.getId(), origin.x, origin.y, origin.z,
				target.x, target.y, target.z, (float) (airborne ? -height : height), seed));
		sound(level, origin, GalaxySounds.PREP_RUMBLE, 2.5F, 1.0F);
		return true;
	}

	/** Tick serveur : fait avancer chaque Galaxy Impact en cours. */
	public static void tick(MinecraftServer server) {
		if (!SAFE_FALL.isEmpty()) {
			SAFE_FALL.entrySet().removeIf(e -> {
				ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
				if (p == null || p.onGround() || p.isInWater() || --e.getValue()[0] <= 0) {
					return true;
				}
				p.resetFallDistance();
				return false;
			});
		}
		if (CASTS.isEmpty() || !server.tickRateManager().runsNormally()) {
			return;   // /tick freeze : l'attaque attend (/tick step la fait avancer, vidéos image par image)
		}
		for (Cast c : new ArrayList<>(CASTS.values())) {
			ServerPlayer p = server.getPlayerList().getPlayer(c.id);
			if (p == null || !p.isAlive() || p.isSpectator() || !(p.level() instanceof ServerLevel level)) {
				if (p != null) {
					cancel(p);
				} else {
					CASTS.remove(c.id);
				}
				continue;
			}
			if (!level.dimension().equals(c.dimension)) {
				cancel(p);
				continue;
			}
			step(level, p, c, (int) (level.getGameTime() - c.start));
		}
	}

	private static void step(ServerLevel level, ServerPlayer p, Cast c, int t) {
		p.resetFallDistance();
		RandomSource r = level.getRandom();
		// ---- trajectoire : rien n'est téléporté, la vitesse est imposée chaque tick (collisions comprises)
		if (t < LAUNCH) {
			if (c.airborne) {
				hold(p, c.origin);
			}
		} else if (t < APEX) {
			if (t == LAUNCH) {
				floating(p, true);
			}
			push(p, rise(c, t + 1).subtract(p.position()), true);
		} else if (t < DESCENT) {
			hold(p, c.apex);
		} else if (t < LAND) {
			if (t == DESCENT) {
				c.landing = ground(level, c.apex, 80);
			}
			push(p, descend(c, t + 1).subtract(p.position()), true);
		} else if (t == LAND) {
			floating(p, false);
			push(p, new Vec3(0, -0.2, 0), true);
			Vec3 at = p.position();
			broadcast(level, at, GalaxyFxPayload.at(GalaxyFxPayload.LAND, p.getId(), at.x, at.y, at.z, 0, c.seed));
			if (p.onGround() || c.landing != null && p.getY() - c.landing.y < 1.5) {
				sound(level, at, GalaxySounds.LAND, 1.6F, 1.0F);
			}
		}

		// ---- sons (positionnés : tout le monde les entend, à la bonne distance)
		Vec3 here = p.position();
		switch (t) {
			case 2, 4 -> sound(level, here, GalaxySounds.HAKI_CRACKLE, 1.0F, 0.9F + 0.1F * t);
			case LAUNCH -> {
				sound(level, c.origin, GalaxySounds.LAUNCH_BURST, 3.0F, 1.0F);
				follow(level, p, GalaxySounds.RISE_WIND, 2.0F, 1.0F);
			}
			case APEX -> follow(level, p, GalaxySounds.CONCENTRATE, 3.0F, 1.0F);   // 2,4 s : monte jusqu'à la frappe
			case CONCENTRATE - 1 -> follow(level, p, GalaxySounds.TENSION, 3.0F, 1.0F);   // 1,3 s : se coupe net au SILENCE
			case PEAK, PEAK + 2, PEAK + 4 -> follow(level, p, GalaxySounds.HAKI_SNAP, 2.5F, 0.85F + 0.08F * (t - PEAK));
			case RELEASE -> sound(level, here, GalaxySounds.RELEASE, 5.0F, 1.0F);
			case WAVE -> sound(level, here.lerp(c.target, 0.5), GalaxySounds.WAVE, 4.0F, 1.0F);
			case IMPACT -> {
				sound(level, c.target, GalaxySounds.IMPACT, 8.0F, 1.0F);
				sound(level, c.target, GalaxySounds.ROCK_FRACTURE, 4.0F, 1.0F);
			}
			case IMPACT + 8 -> sound(level, c.target, GalaxySounds.DEBRIS, 4.0F, 1.0F);
			default -> {
				if (t > CONCENTRATE && t < PEAK && t % 4 == 1) {
					follow(level, p, GalaxySounds.HAKI_CRACKLE, 1.2F + 0.05F * (t - CONCENTRATE), 0.8F + 0.02F * (t - CONCENTRATE));
				}
			}
		}

		// ---- gameplay : l'onde touche le sol
		if (t == IMPACT) {
			impact(level, p, c, r);
		}
		if (c.crater != null && c.craterDone < c.crater.size()) {
			dig(level, p, c);
		}
		if (t >= LENGTH - 1) {
			CASTS.remove(c.id);
			release(p);
		}
	}

	/** Position voulue pendant la montée : départ explosif, ralentit au sommet. */
	private static Vec3 rise(Cast c, int t) {
		return c.origin.lerp(c.apex, GalaxyTimeline.rise(t));
	}

	/** Position voulue pendant la descente (bras croisés), jusqu'au sol sous le sommet (ou 12 blocs plus bas au-dessus du vide). */
	private static Vec3 descend(Cast c, int t) {
		double floor = c.landing != null ? c.landing.y : c.apex.y - 12.0;
		return new Vec3(c.apex.x, Mth.lerp(GalaxyTimeline.descent(t), c.apex.y, floor), c.apex.z);
	}

	/** Suspendu : corrige la dérive vers le point voulu (aucune plateforme, la gravité est seulement coupée). */
	private static void hold(ServerPlayer p, Vec3 at) {
		Vec3 d = at.subtract(p.position());
		push(p, d.lengthSqr() > 4.0 ? d.normalize().scale(1.2) : d.scale(0.6), true);
	}

	/**
	 * Cible : là où le joueur regarde au lancement (jusqu'à galaxyImpactReach blocs), posée sur le sol ; sinon droit devant à
	 * galaxyImpactDistance. Toujours nettement sous le sommet (le coup part vers le bas).
	 */
	private static Vec3 target(ServerLevel level, ServerPlayer p, Vec3 origin, Vec3 apex, Vec3 forward, GalaxyConfig cfg) {
		Vec3 eye = p.getEyePosition();
		if (cfg.galaxyImpactReach > 0) {
			BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(cfg.galaxyImpactReach)),
					ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, p));
			if (hit.getType() == HitResult.Type.BLOCK) {
				Vec3 at = hit.getLocation().add(Vec3.atLowerCornerOf(hit.getDirection().getUnitVec3i()).scale(0.3));
				Vec3 g = ground(level, at.add(0, 0.5, 0), 24);
				if (g != null && g.y < apex.y - 6.0) {
					return g;
				}
			}
		}
		Vec3 ahead = origin.add(forward.scale(cfg.galaxyImpactDistance));
		Vec3 g = ground(level, new Vec3(ahead.x, origin.y + 2.0, ahead.z), 48);
		return g != null && g.y < apex.y - 6.0 ? g : new Vec3(ahead.x, origin.y, ahead.z);
	}

	/** Dessus du premier bloc plein sous « from » (jusqu'à depth blocs), ou null. */
	private static Vec3 ground(ServerLevel level, Vec3 from, double depth) {
		BlockHitResult down = level.clip(new ClipContext(from, from.add(0, -depth, 0), ClipContext.Block.COLLIDER,
				ClipContext.Fluid.ANY, net.minecraft.world.phys.shapes.CollisionContext.empty()));
		return down.getType() == HitResult.Type.BLOCK ? down.getLocation() : null;
	}

	/** Place libre au-dessus du joueur (blocs entiers que sa boîte peut monter sans rien toucher), jusqu'à max. */
	private static double headroom(ServerLevel level, ServerPlayer p, double max) {
		AABB box = p.getBoundingBox();
		int dy = 1;
		while (dy <= max && level.noCollision(p, box.move(0, dy, 0))) {
			dy++;
		}
		return dy - 1;
	}

	/** L'onde touche le sol : dégâts (une fois par cible), recul, étourdissement, Haki des Rois, cratère optionnel. */
	private static void impact(ServerLevel level, ServerPlayer p, Cast c, RandomSource r) {
		GalaxyConfig cfg = GalaxyConfig.get();
		Vec3 center = c.target;
		double radius = cfg.galaxyImpactRadius;
		broadcast(level, center, GalaxyFxPayload.at(GalaxyFxPayload.IMPACT_HIT, p.getId(), center.x, center.y, center.z,
				(float) radius, c.seed));

		float base = damage(p, cfg.galaxyImpactDamage);
		List<LivingEntity> hit = level.getEntitiesOfClass(LivingEntity.class,
				new AABB(center, center).inflate(radius, radius * 0.75, radius), e -> canTarget(p, e));
		for (LivingEntity e : hit) {
			if (!c.struck.add(e.getUUID())) {
				continue;   // une seule fois par cible
			}
			Vec3 to = e.position().add(0, e.getBbHeight() * 0.5, 0).subtract(center);
			double d = to.length();
			if (d > radius) {
				continue;
			}
			double f = 1.0 - d / radius;
			float amount = (float) (base * (cfg.galaxyImpactEdgeFactor + (1.0 - cfg.galaxyImpactEdgeFactor) * f));
			e.setInvulnerableTime(0);
			e.hurtServer(level, level.damageSources().playerAttack(p), amount);
			Vec3 flat = new Vec3(to.x, 0, to.z);
			Vec3 dir = flat.lengthSqr() < 1.0E-4 ? c.forward : flat.normalize();
			double k = cfg.galaxyImpactKnockback * (0.35 + 0.65 * f);
			push(e, dir.scale(k).add(0, 0.45 + 0.6 * f, 0), false);
			if (e.isAlive() && cfg.galaxyImpactStunTicks > 0) {
				int stun = (int) (cfg.galaxyImpactStunTicks * (0.5 + 0.5 * f));
				e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, stun, 4, false, false, true), p);
				e.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, stun, 1, false, false, true), p);
			}
		}
		if (cfg.galaxyImpactKnockOut) {
			GalaxyMastery.knockOut(level, p, center, radius);
		}
		if (cfg.terrainDamage) {
			c.crater = craterPlan(level, p, center, cfg, r);
			c.craterDone = 0;
		}
	}

	// ------------------------------------------------------------------ cratère (optionnel)

	/**
	 * Cratère irrégulier (pas une demi-boule de TNT) : profondeur qui baisse vers le bord, bord déchiqueté par un bruit
	 * angulaire. Jamais la roche du fond, ni les blocs à inventaire, ni ce que le joueur n'a pas le droit de casser (zone
	 * protégée, spawn, aventure) ; au plus craterMaxBlocks blocs. Creusé du centre vers le bord sur quelques ticks.
	 */
	private static List<BlockPos> craterPlan(ServerLevel level, ServerPlayer p, Vec3 center, GalaxyConfig cfg, RandomSource r) {
		List<BlockPos> out = new ArrayList<>();
		if (!p.mayBuild()) {
			return out;
		}
		int radius = cfg.craterRadius;
		double[] lobes = new double[7];
		for (int i = 0; i < lobes.length; i++) {
			lobes[i] = r.nextDouble() * Math.PI * 2;
		}
		BlockPos c = BlockPos.containing(center).below();
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -radius - 2; dx <= radius + 2; dx++) {
			for (int dz = -radius - 2; dz <= radius + 2; dz++) {
				double a = Math.atan2(dz, dx);
				double edge = radius * (0.82 + 0.1 * Math.sin(3 * a + lobes[0]) + 0.08 * Math.sin(5 * a + lobes[1])
						+ 0.06 * Math.sin(9 * a + lobes[2]) + 0.12 * (r.nextDouble() - 0.5));
				double d = Math.sqrt(dx * dx + dz * dz);
				if (d > edge) {
					continue;
				}
				double f = 1.0 - d / Math.max(1.0, edge);
				int depth = (int) Math.round(cfg.craterDepth * (0.35 + 0.65 * f * f) + r.nextDouble() * 0.8);
				for (int dy = 1; dy >= -depth; dy--) {
					m.set(c.getX() + dx, c.getY() + dy, c.getZ() + dz);
					BlockState s = level.getBlockState(m);
					if (s.isAir() || s.getDestroySpeed(level, m) < 0 || level.getBlockEntity(m) != null
							|| !level.mayInteract(p, m) || level.getServer().isUnderSpawnProtection(level, m, p)) {
						continue;
					}
					out.add(m.immutable());
				}
			}
		}
		out.sort(Comparator.comparingDouble(b -> b.distSqr(c)));
		return out.size() > cfg.craterMaxBlocks ? new ArrayList<>(out.subList(0, cfg.craterMaxBlocks)) : out;
	}

	private static void dig(ServerLevel level, ServerPlayer p, Cast c) {
		int per = Math.max(24, c.crater.size() / 8);
		int end = Math.min(c.crater.size(), c.craterDone + per);
		for (int i = c.craterDone; i < end; i++) {
			BlockPos b = c.crater.get(i);
			if (!level.getBlockState(b).isAir()) {
				level.destroyBlock(b, false, p);
			}
		}
		c.craterDone = end;
	}

	// ------------------------------------------------------------------ utilitaires

	private static float damage(ServerPlayer p, double base) {
		GalaxyConfig cfg = GalaxyConfig.get();
		double d = base * cfg.damageMultiplier;
		d *= 1.0 + Math.min(cfg.levelBonusMax, ModAttachments.level(p).level() * cfg.levelBonusPerLevel);
		d *= 1.0 + ModAttachments.stats(p).melee() * cfg.meleeBonusPerPoint;
		return (float) d;
	}

	static boolean canTarget(ServerPlayer owner, LivingEntity e) {
		if (!e.isAlive() || e.isRemoved() || e.isSpectator() || e == owner) {
			return false;
		}
		if (e instanceof Player pl && pl.isCreative()) {
			return false;
		}
		return !owner.isAlliedTo(e);
	}

	/** Fin (ou interruption) : contrôles et gravité rendus ; s'il est encore en l'air, pas de dégâts de chute jusqu'au sol. */
	private static void release(ServerPlayer p) {
		anchor(p, false);
		floating(p, false);
		if (!p.onGround()) {
			SAFE_FALL.put(p.getUUID(), new int[] {SAFE_FALL_TICKS});
		}
	}

	/**
	 * Lanceur planté (ni marche ni saut) pendant toute l'attaque : la trajectoire est imposée. Pas d'effet Lenteur : il
	 * resserrerait le champ de vision ; le modificateur de vitesse reprend l'identifiant de l'ancrage du Mochi, que le champ
	 * de vision ignore déjà (client/mixin/MochiFovMixin).
	 */
	private static void anchor(ServerPlayer p, boolean on) {
		AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
		AttributeInstance jump = p.getAttribute(Attributes.JUMP_STRENGTH);
		if (on) {
			if (speed != null) {
				speed.addOrUpdateTransientModifier(new AttributeModifier(MochiAbilities.ANCHOR_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			}
			if (jump != null) {
				jump.addOrUpdateTransientModifier(new AttributeModifier(ANCHOR_JUMP, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			}
		} else {
			if (speed != null) {
				speed.removeModifier(MochiAbilities.ANCHOR_ID);
			}
			if (jump != null) {
				jump.removeModifier(ANCHOR_JUMP);
			}
		}
	}

	/** Gravité coupée (ou rendue) : en vol, seul le serveur décide de la trajectoire. */
	private static void floating(ServerPlayer p, boolean on) {
		AttributeInstance gravity = p.getAttribute(Attributes.GRAVITY);
		if (gravity == null) {
			return;
		}
		if (on) {
			gravity.addOrUpdateTransientModifier(new AttributeModifier(FLOAT_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		} else {
			gravity.removeModifier(FLOAT_ID);
		}
	}

	private static void push(LivingEntity e, Vec3 v, boolean replace) {
		double k = replace ? 1.0 : 1.0 - Math.min(1.0, e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)) * 0.7;
		e.setDeltaMovement(replace ? v : e.getDeltaMovement().add(v.scale(k)));
		e.needsSync = true;
		if (e instanceof ServerPlayer sp) {
			sp.connection.send(new ClientboundSetEntityMotionPacket(sp));
		}
	}

	private static void sound(ServerLevel level, Vec3 at, SoundEvent s, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, s, SoundSource.PLAYERS, volume, pitch);
	}

	/** Son qui suit le lanceur (montée, concentration). */
	private static void follow(ServerLevel level, ServerPlayer p, SoundEvent s, float volume, float pitch) {
		level.playSound(null, p, s, SoundSource.PLAYERS, volume, pitch);
	}

	private static void broadcast(ServerLevel level, Vec3 at, GalaxyFxPayload payload) {
		double range = GalaxyConfig.get().fxRange;
		for (ServerPlayer viewer : level.players()) {
			if (viewer.position().distanceToSqr(at) <= range * range) {
				ServerPlayNetworking.send(viewer, payload);
			}
		}
	}
}
