package minepiece.noah.ability.doku;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import minepiece.noah.ability.DemonCurse;
import minepiece.noah.ability.Engulfable;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.haki.HakiData;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Doku Doku no Mi (Magellan, Paramécia) : point d'entrée serveur.
 *  W Chloro Ball   : trois boules de poison lancées en rafale ; elles éclatent et laissent des flaques bouillonnantes ;
 *  X Souffle       : tu craches un torrent de poison qui retombe en un nuage toxique qui stagne au sol ;
 *  C Hydra         : touche MAINTENUE : une, deux puis trois têtes de dragon de poison sortent de ton dos (relâche tôt
 *                    pour n'en lancer qu'une ou deux) et se dressent très haut au bout de longs cous ; relâche pour
 *                    qu'elles foncent mordre tes ennemis. En vol, le Kurouzu du Yami Yami no Mi peut les engloutir ;
 *  V Venom Demon   : transformation : un démon de venin se dresse derrière toi pendant 30 s ; tes autres attaques passent du
 *                    violet au rouge, frappent plus fort, plus large, se rechargent plus vite et ajoutent le Wither.
 *                    Réappuyer sur V pour reprendre ta forme normale (la recharge part à la fin).
 * Passif : immunisé au Poison, au Wither, à la Faim et à la Nausée (DokuImmunityMixin) ; tes coups de poing empoisonnent ;
 * qui te frappe au corps à corps sans Haki de l'Armement s'empoisonne.
 * Haki de l'Armement : dégâts x 1,25.
 */
public final class DokuAbilities {
	public static final int POSE_NONE = 0, POSE_THROW = 1, POSE_BREATH = 2, POSE_HYDRA = 3, POSE_HYDRA_GO = 4, POSE_ROAR = 5;
	/** W Chloro Ball : physique des boules (identique côté client : DokuFx.Ball). */
	public static final double BALL_GRAVITY = 0.03, BALL_DRAG = 0.99;
	/** C Hydra : ticks où chaque tête commence à sortir du dos ; durée de sortie ; charge maximale. */
	public static final int[] HYDRA_GROW_AT = {0, 14, 28};
	public static final int HYDRA_EMERGE = 10, HYDRA_MAX_HOLD = 100;
	/**
	 * C Hydra : position de repos de chaque tête (droite, haut, avant du joueur), comme Magellan : très haut au-dessus de
	 * lui et très écartées, au bout de longs cous ; pendant le Venom Demon, encore plus haut, au-dessus du dos du démon.
	 * C'est de là que chaque tête part mordre (le client dessine les têtes au même endroit : Hydra.REST).
	 */
	public static final float[][] HYDRA_REST = {{-7.0F, 11.0F, -1.5F}, {0.0F, 14.0F, -2.5F}, {7.0F, 11.0F, -1.5F}};
	public static final float[][] HYDRA_REST_DEMON = {{-8.5F, 17.5F, -6.5F}, {0.0F, 20.5F, -7.5F}, {8.5F, 17.5F, -6.5F}};
	/** V Venom Demon : éruption puis transformation (ticks). */
	public static final int DEMON_RISE = 20, DEMON_TICKS = 600;
	/** Recharges réelles (ticks) : W, X, C (au départ des têtes), V (à la fin de la transformation). */
	public static final int[] COOLDOWN = {120, 260, 300, 1200};
	/** Venom Demon : dégâts, tailles et recharges. */
	public static final double DEMON_DAMAGE = 1.5, DEMON_SIZE = 1.6, DEMON_COOLDOWN = 0.7;
	private static final double FX_RANGE = 160.0;
	private static final double POWER_PER_LEVEL = 0.02, MAX_POWER_BONUS = 1.0;
	private static final double HAKI_MULTIPLIER = 1.25;

	/** Techniques en cours, par joueur. */
	private static final Map<UUID, List<Act>> ACTIVE = new HashMap<>();
	/** Venom Demon : fin de la transformation (game time), par joueur. */
	private static final Map<UUID, Long> DEMON_END = new HashMap<>();
	/** Flaques et nuages de poison qui blessent ceux qui s'y trouvent. */
	private static final List<Zone> ZONES = new ArrayList<>();
	/** Vrai pendant les dégâts des techniques (pas un coup de poing : le passif ne s'applique pas). */
	private static boolean abilityHit;
	private static int nextBallId;

	private DokuAbilities() {}

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(DokuFxPayload.TYPE, DokuFxPayload.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(DokuAbilities::tick);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (!blocked && damageTaken > 0.0F && !abilityHit) {
				touch(entity, source);
			}
		});
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> forget(newPlayer));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer p) {
				forget(p);
			}
		});
	}

	static boolean isDoku(Entity e) {
		return e instanceof Player p && p.getAttached(ModAttachments.FRUIT) == DevilFruit.DOKU_DOKU_NO_MI;
	}

	/** Passif : effets auxquels le corps de poison est immunisé (DokuImmunityMixin). */
	public static boolean immuneTo(LivingEntity e, Holder<MobEffect> effect) {
		if (!isDoku(e)) {
			return false;
		}
		MobEffect m = effect.value();
		return m == MobEffects.POISON.value() || m == MobEffects.WITHER.value() || m == MobEffects.HUNGER.value()
				|| m == MobEffects.NAUSEA.value();
	}

	/** Venom Demon actif (serveur). */
	public static boolean isDemon(Player p) {
		Long end = DEMON_END.get(p.getUUID());
		return end != null && p.level().getGameTime() < end;
	}

	// ================================================================== tick

	private static void tick(MinecraftServer server) {
		if (!ACTIVE.isEmpty()) {
			Iterator<Map.Entry<UUID, List<Act>>> it = ACTIVE.entrySet().iterator();
			while (it.hasNext()) {
				Map.Entry<UUID, List<Act>> en = it.next();
				ServerPlayer p = server.getPlayerList().getPlayer(en.getKey());
				if (p == null || !p.isAlive() || !isDoku(p) || !(p.level() instanceof ServerLevel level)) {
					it.remove();
					continue;
				}
				en.getValue().removeIf(a -> !a.step(level, p));
				if (en.getValue().isEmpty()) {
					it.remove();
				}
			}
		}
		if (!DEMON_END.isEmpty()) {
			Iterator<Map.Entry<UUID, Long>> it = DEMON_END.entrySet().iterator();
			while (it.hasNext()) {
				Map.Entry<UUID, Long> en = it.next();
				ServerPlayer p = server.getPlayerList().getPlayer(en.getKey());
				if (p == null || !p.isAlive() || !isDoku(p) || !(p.level() instanceof ServerLevel level)) {
					it.remove();
					continue;
				}
				long now = level.getGameTime();
				if (now >= en.getValue()) {
					it.remove();
					demonEnded(level, p);
					continue;
				}
				int left = (int) (en.getValue() - now);
				// rappel régulier : les joueurs qui arrivent à portée voient aussi le démon
				if (left % 20 == 0) {
					send(level, DokuFxPayload.DEMON, p, -1, p.position(), p.position(), 0, 1, 0, left);
				}
				// aura de venin : ce qui reste collé au démon s'empoisonne
				if (left % 20 == 5 && !DemonCurse.isSuppressed(p)) {
					for (LivingEntity e : targets(p, level, p.getBoundingBox().inflate(3.0))) {
						hurt(level, p, e, damage(p, 2.0));
						poison(p, e, 60, 0);
					}
				}
			}
		}
		if (!ZONES.isEmpty()) {
			ZONES.removeIf(z -> !z.tick(server));
		}
	}

	/** Passif : coups de poing empoisonnés ; qui frappe le corps de poison au corps à corps s'empoisonne. */
	private static void touch(LivingEntity victim, DamageSource source) {
		Entity attacker = source.getEntity();
		if (!(attacker instanceof LivingEntity a) || source.getDirectEntity() != a || a == victim || a.distanceToSqr(victim) > 25.0) {
			return;   // projectiles, techniques à distance : pas un vrai contact
		}
		if (a instanceof ServerPlayer d && isDoku(d) && !DemonCurse.isSuppressed(d) && d.level() instanceof ServerLevel level) {
			poison(d, victim, 80, 0);
			Vec3 c = center(victim);
			send(level, DokuFxPayload.SPLASH, d, -1, c, c, 0.35, isDemon(d) ? 1 : 0, -1, 10);
		}
		if (victim instanceof ServerPlayer d && isDoku(d) && !DemonCurse.isSuppressed(d) && !isDoku(a)
				&& !(a instanceof Player ap && HakiData.has(ap, HakiData.F_ARM))) {
			a.addEffect(new MobEffectInstance(MobEffects.POISON, 60, isDemon(d) ? 1 : 0), d);
		}
	}

	// ================================================================== touches

	public static void forget(ServerPlayer p) {
		ACTIVE.remove(p.getUUID());
		if (DEMON_END.remove(p.getUUID()) != null && p.level() instanceof ServerLevel level) {
			send(level, DokuFxPayload.DEMON, p, -1, p.position(), p.position(), 0, 0, 0, 0);
		}
		if (p.level() instanceof ServerLevel level) {
			send(level, DokuFxPayload.HYDRA_GROW, p, -1, p.position(), p.position(), 0, 0, 0, 0);
		}
	}

	/** Toutes les recharges sont lancées par le fruit lui-même (raccourcies pendant le Venom Demon). */
	public static boolean delayedCooldown(int slot) {
		return true;
	}

	/** Lance la technique n° slot (0..3). Vrai si elle part. */
	public static boolean cast(ServerPlayer p, ServerLevel level, int slot) {
		if (slot == 3 && isDemon(p)) {
			DEMON_END.remove(p.getUUID());
			demonEnded(level, p);   // réappui : retour à la forme normale
			return false;
		}
		if (busy(p, slot)) {
			return false;
		}
		Act a = switch (slot) {
			case 0 -> new ChloroBall();
			case 1 -> new Breath();
			case 2 -> new Hydra();
			case 3 -> new DemonRise();
			default -> null;
		};
		if (a == null) {
			return false;
		}
		if (slot == 0 || slot == 1) {
			cooldown(p, slot);
		}
		ACTIVE.computeIfAbsent(p.getUUID(), id -> new ArrayList<>()).add(a);
		a.step(level, p);
		return true;
	}

	/** Touche relâchée : C Hydra lâche ses têtes. */
	public static void release(ServerPlayer p, int slot) {
		if (slot != 2) {
			return;
		}
		List<Act> l = ACTIVE.get(p.getUUID());
		if (l != null) {
			for (Act a : l) {
				if (a instanceof Hydra h) {
					h.held = false;
				}
			}
		}
	}

	/** Une autre technique du même type est déjà en cours (deux Hydra ou deux souffles à la fois : non). */
	private static boolean busy(ServerPlayer p, int slot) {
		List<Act> l = ACTIVE.get(p.getUUID());
		if (l == null) {
			return false;
		}
		for (Act a : l) {
			if (a.slot() == slot || (a instanceof Breath && slot == 2) || (a instanceof Hydra && slot == 1)) {
				return true;
			}
		}
		return false;
	}

	static void cooldown(ServerPlayer p, int slot) {
		int t = COOLDOWN[slot];
		if (slot < 3 && isDemon(p)) {
			t = (int) Math.round(t * DEMON_COOLDOWN);
		}
		FruitAbilities.startCooldown(p, slot, t);
	}

	private static void demonEnded(ServerLevel level, ServerPlayer p) {
		send(level, DokuFxPayload.DEMON, p, -1, p.position(), p.position(), 0, 0, 0, 0);
		sound(level, p.position(), SoundEvents.SLIME_DEATH, 1.5F, 0.5F);
		sound(level, p.position(), SoundEvents.LAVA_EXTINGUISH, 1.2F, 0.6F);
		cooldown(p, 3);
		p.sendSystemMessage(Component.literal("§5Venom Demon : fin de la transformation"), true);
	}

	// ================================================================== outils

	/** Une technique en cours : step est appelé chaque tick (âge croissant), renvoie faux quand elle est finie. */
	abstract static class Act {
		int age;

		final boolean step(ServerLevel level, ServerPlayer p) {
			boolean more = tick(level, p, age);
			age++;
			return more;
		}

		abstract int slot();

		abstract boolean tick(ServerLevel level, ServerPlayer p, int t);
	}

	static float damage(ServerPlayer p, double base) {
		double d = base * (1.0 + Math.min(MAX_POWER_BONUS, ModAttachments.level(p).level() * POWER_PER_LEVEL));
		if (HakiData.has(p, HakiData.F_ARM)) {
			d *= HAKI_MULTIPLIER;
		}
		if (isDemon(p)) {
			d *= DEMON_DAMAGE;
		}
		return (float) d;
	}

	/** Tailles (rayons) : plus grandes pendant le Venom Demon. */
	static double size(ServerPlayer p, double base) {
		return isDemon(p) ? base * DEMON_SIZE : base;
	}

	/** Empoisonne e : Poison (amplificateur amp) ; Venom Demon : Poison + 1 et Wither en plus. */
	static void poison(ServerPlayer p, LivingEntity e, int ticks, int amp) {
		boolean demon = isDemon(p);
		e.addEffect(new MobEffectInstance(MobEffects.POISON, ticks, demon ? amp + 1 : amp), p);
		if (demon) {
			e.addEffect(new MobEffectInstance(MobEffects.WITHER, ticks, amp), p);
		}
	}

	static boolean canTarget(ServerPlayer owner, LivingEntity e) {
		return e != owner && e.isAlive() && !e.isRemoved() && !e.isSpectator() && !(e instanceof Player pl && pl.isCreative())
				&& !owner.isAlliedTo(e);
	}

	static List<LivingEntity> targets(ServerPlayer owner, ServerLevel level, AABB box) {
		return level.getEntitiesOfClass(LivingEntity.class, box, e -> canTarget(owner, e));
	}

	static Vec3 center(LivingEntity e) {
		return e.position().add(0, e.getBbHeight() * 0.5, 0);
	}

	/** Dégâts de technique (touchent les Logia), sans le délai d'invulnérabilité entre deux coups. */
	static void hurt(ServerLevel level, ServerPlayer owner, LivingEntity e, float amount) {
		e.setInvulnerableTime(0);
		e.damageCooldownTime = 0;
		abilityHit = true;
		try {
			e.hurtServer(level, level.damageSources().playerAttack(owner), amount);
		} finally {
			abilityHit = false;
		}
	}

	static void push(LivingEntity e, Vec3 v) {
		double k = 1.0 - Math.min(1.0, e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)) * 0.7;
		e.setDeltaMovement(e.getDeltaMovement().add(v.scale(k)));
		e.needsSync = true;
		if (e instanceof ServerPlayer sp) {
			sp.connection.send(new ClientboundSetEntityMotionPacket(sp));
		}
	}

	/** Ennemis visés : dans un cône devant le viseur, à portée, visibles ; les mieux placés d'abord. */
	static List<LivingEntity> aimTargets(ServerPlayer owner, ServerLevel level, double range, double minCos) {
		Vec3 eye = owner.getEyePosition();
		Vec3 look = owner.getLookAngle();
		List<LivingEntity> out = new ArrayList<>();
		Map<LivingEntity, Double> score = new HashMap<>();
		for (LivingEntity e : targets(owner, level, owner.getBoundingBox().inflate(range))) {
			Vec3 d = center(e).subtract(eye);
			double len = d.length();
			if (len > range || len < 1.0E-3) {
				continue;
			}
			double cos = d.scale(1.0 / len).dot(look);
			if (cos < minCos || !owner.hasLineOfSight(e)) {
				continue;
			}
			score.put(e, cos * 4.0 - len * 0.05);
			out.add(e);
		}
		out.sort(Comparator.comparingDouble(e -> -score.get(e)));
		return out;
	}

	/** Point visé (bloc touché, ou au bout de la portée). */
	static Vec3 aimPoint(ServerPlayer p, ServerLevel level, double range) {
		Vec3 eye = p.getEyePosition();
		Vec3 end = eye.add(p.getLookAngle().scale(range));
		HitResult hit = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		return hit.getType() == HitResult.Type.MISS ? end : hit.getLocation();
	}

	/** Sol sous un point (jusqu'à 30 blocs plus bas), ou le point lui-même. */
	static Vec3 ground(ServerLevel level, Entity p, Vec3 at) {
		Vec3 top = at.add(0, 2.5, 0);
		HitResult g = level.clip(new ClipContext(top, top.add(0, -32, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, p));
		return g.getType() == HitResult.Type.MISS ? at : g.getLocation();
	}

	static Vec3 flatLook(ServerPlayer p) {
		Vec3 l = p.getLookAngle();
		Vec3 f = new Vec3(l.x, 0, l.z);
		return f.lengthSqr() < 1.0E-4 ? new Vec3(0, 0, 1) : f.normalize();
	}

	/**
	 * Point du Venom Demon (repère du modèle, en blocs : x à droite, y en haut, z vers l'avant du joueur) -> monde, d'après
	 * l'orientation du corps du joueur (comme le rendu du démon côté client).
	 */
	static Vec3 demonPoint(ServerPlayer p, double x, double y, double z) {
		float yaw = p.yBodyRot * Mth.DEG_TO_RAD;
		Vec3 fwd = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
		Vec3 right = new Vec3(-Mth.cos(yaw), 0, -Mth.sin(yaw));
		return p.position().add(right.scale(x)).add(0, y, 0).add(fwd.scale(z));
	}

	/** Gueule du démon pendant le Venom Demon, sinon les yeux du joueur : d'où part le Souffle. */
	static Vec3 mouth(ServerPlayer p) {
		return isDemon(p) ? demonPoint(p, 0, 8.1, 0.7) : p.getEyePosition();
	}

	/** Main droite (dir = 1) ou gauche (dir = -1) du joueur, un peu devant lui. */
	static Vec3 hand(ServerPlayer p, int dir) {
		Vec3 look = p.getLookAngle();
		Vec3 right = new Vec3(-look.z, 0, look.x);
		right = right.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : right.normalize();
		return p.getEyePosition().add(look.scale(0.6)).add(right.scale(0.38 * dir)).add(0, -0.28, 0);
	}

	static void send(ServerLevel level, int kind, ServerPlayer owner, int target, Vec3 a, Vec3 b, double pa, double pb, double pc, int ticks) {
		DokuFxPayload pl = new DokuFxPayload(kind, owner.getId(), target, a.x, a.y, a.z, b.x, b.y, b.z, (float) pa, (float) pb, (float) pc, ticks);
		for (ServerPlayer sp : level.players()) {
			if (sp.distanceToSqr(a) <= FX_RANGE * FX_RANGE) {
				ServerPlayNetworking.send(sp, pl);
			}
		}
	}

	static void pose(ServerLevel level, ServerPlayer p, int pose, int ticks) {
		send(level, DokuFxPayload.POSE, p, -1, p.position(), p.position(), pose, 0, 0, ticks);
	}

	static void sound(ServerLevel level, Vec3 at, SoundEvent s, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, s, SoundSource.PLAYERS, volume, pitch);
	}

	static void sound(ServerLevel level, Vec3 at, Holder<SoundEvent> s, float volume, float pitch) {
		sound(level, at, s.value(), volume, pitch);
	}

	/**
	 * Éclaboussure de poison en at : dégâts de zone (base au centre, moitié au bord), poison, petit recul vers l'extérieur ;
	 * effets client + particules + sons ; une flaque qui bouillonne reste au sol.
	 */
	static void splash(ServerLevel level, ServerPlayer p, Vec3 at, double radius, double base, int poisonTicks, int amp, double puddle,
			int puddleTicks, int ballId, Set<LivingEntity> hit) {
		boolean demon = isDemon(p);
		send(level, DokuFxPayload.SPLASH, p, -1, at, at, radius / 2.6, demon ? 1 : 0, ballId, 30);
		sound(level, at, SoundEvents.SLIME_SQUISH, 1.6F, 0.6F);
		sound(level, at, SoundEvents.GENERIC_SPLASH, 0.9F, 0.7F);
		sound(level, at, SoundEvents.LAVA_EXTINGUISH, 0.8F, 1.3F);
		for (LivingEntity e : targets(p, level, new AABB(at, at).inflate(radius + 1.0))) {
			Vec3 c = center(e);
			double d = c.distanceTo(at) - e.getBbWidth() * 0.5;
			if (d > radius || (hit != null && !hit.add(e))) {
				continue;
			}
			double k = 1.0 - 0.5 * Mth.clamp(d / radius, 0, 1);
			hurt(level, p, e, damage(p, base * k));
			poison(p, e, poisonTicks, amp);
			Vec3 out = new Vec3(c.x - at.x, 0, c.z - at.z);
			out = out.lengthSqr() < 1.0E-4 ? Vec3.ZERO : out.normalize();
			push(e, out.scale(0.45 * k).add(0, 0.25 * k, 0));
		}
		if (puddle > 0) {
			Vec3 g = ground(level, p, at);
			if (g.distanceTo(at) < 3.5) {
				ZONES.add(new Zone(level, p.getUUID(), g, puddle, 0.9, puddleTicks, 0, demon));
				send(level, DokuFxPayload.PUDDLE, p, -1, g, g, puddle, demon ? 1 : 0, 0, puddleTicks);
			}
		}
	}

	// ================================================================== zones

	/** Flaque ou nuage de poison : toutes les 10 ticks, ceux qui sont dedans (cylindre) sont blessés et empoisonnés. */
	static final class Zone {
		final ServerLevel level;
		final UUID owner;
		final Vec3 c;
		final double r, h;
		final int life, grow;
		final boolean demon;
		int age;

		Zone(ServerLevel level, UUID owner, Vec3 c, double r, double h, int life, int grow, boolean demon) {
			this.level = level;
			this.owner = owner;
			this.c = c;
			this.r = r;
			this.h = h;
			this.life = life;
			this.grow = grow;
			this.demon = demon;
		}

		boolean tick(MinecraftServer server) {
			age++;
			ServerPlayer p = server.getPlayerList().getPlayer(owner);
			if (p == null || p.level() != level) {
				return false;
			}
			if (age % 10 == 0) {
				double rr = grow > 0 ? r * Mth.clamp(age / (double) grow, 0.3, 1.0) : r;
				for (LivingEntity e : targets(p, level, new AABB(c, c).inflate(rr + 1.0, h + 1.0, rr + 1.0))) {
					double dx = e.getX() - c.x, dz = e.getZ() - c.z;
					if (dx * dx + dz * dz > (rr + e.getBbWidth() * 0.5) * (rr + e.getBbWidth() * 0.5) || e.getY() > c.y + h || e.getY() + e.getBbHeight() < c.y - 0.5) {
						continue;
					}
					hurt(level, p, e, damage(p, h > 1.5 ? 1.6 : 1.2));
					poison(p, e, 60, h > 1.5 ? 1 : 0);
					if (h > 1.5) {
						e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 30, 0), p);
					}
				}
			}
			return age < life;
		}
	}

	// ================================================================== W Chloro Ball

	/** Une boule de poison en vol (même physique que DokuFx.Ball côté client). */
	static final class Ball {
		final int id;
		Vec3 pos, vel;
		int age;

		Ball(int id, Vec3 pos, Vec3 vel) {
			this.id = id;
			this.pos = pos;
			this.vel = vel;
		}
	}

	/** W Chloro Ball : trois boules lancées en rafale (main droite, gauche, droite) qui éclatent en flaques bouillonnantes. */
	static final class ChloroBall extends Act {
		static final int[] LAUNCH = {3, 8, 13};
		static final double RANGE = 34.0, SPEED = 1.35;
		final List<Ball> balls = new ArrayList<>();
		int launched;

		@Override
		int slot() {
			return 0;
		}

		@Override
		boolean tick(ServerLevel level, ServerPlayer p, int t) {
			if (t == 0) {
				pose(level, p, POSE_THROW, 20);
				sound(level, p.position(), SoundEvents.SLIME_JUMP, 1.2F, 0.6F);
			}
			if (launched < 3 && t == LAUNCH[launched]) {
				launch(level, p, launched++);
			}
			Iterator<Ball> it = balls.iterator();
			while (it.hasNext()) {
				Ball b = it.next();
				Vec3 next = b.pos.add(b.vel);
				Vec3 hitAt = null;
				HitResult hb = level.clip(new ClipContext(b.pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, p));
				if (hb.getType() != HitResult.Type.MISS) {
					hitAt = hb.getLocation();
				}
				for (LivingEntity e : targets(p, level, new AABB(b.pos, next).inflate(isDemon(p) ? 1.5 : 0.8))) {
					var clip = e.getBoundingBox().inflate(isDemon(p) ? 1.1 : 0.45).clip(b.pos, next);
					if (clip.isPresent() && (hitAt == null || clip.get().distanceToSqr(b.pos) < hitAt.distanceToSqr(b.pos))) {
						hitAt = clip.get();
					}
				}
				b.age++;
				if (hitAt == null && b.age >= 40) {
					hitAt = next;
				}
				if (hitAt != null) {
					splash(level, p, hitAt, size(p, 2.6), 6.0, 100, 1, size(p, 1.9), 110, b.id, null);
					it.remove();
					continue;
				}
				b.pos = next;
				b.vel = b.vel.scale(BALL_DRAG).add(0, -BALL_GRAVITY, 0);
			}
			return launched < 3 || !balls.isEmpty();
		}

		void launch(ServerLevel level, ServerPlayer p, int i) {
			// pendant le Venom Demon, la boule part du poing du démon (droite, gauche, droite)
			Vec3 from = isDemon(p) ? demonPoint(p, i == 1 ? -1.5 : 1.5, 3.85, 4.45) : hand(p, i == 1 ? -1 : 1);
			List<LivingEntity> ts = aimTargets(p, level, RANGE, 0.94);
			Vec3 aim = ts.isEmpty() ? aimPoint(p, level, RANGE) : center(ts.get(0)).add(0, -0.3, 0);
			// les 2e et 3e boules s'écartent un peu de part et d'autre de la cible
			Vec3 side = new Vec3(-p.getLookAngle().z, 0, p.getLookAngle().x);
			side = side.lengthSqr() < 1.0E-4 ? Vec3.ZERO : side.normalize();
			aim = aim.add(side.scale(i == 0 ? 0 : i == 1 ? -1.5 : 1.5));
			Vec3 d = aim.subtract(from);
			double dist = d.length();
			int time = Mth.clamp((int) Math.round(dist / SPEED), 3, 30);
			// vitesse initiale qui retombe sur le point visé (traînée comprise)
			double sumV = 0, sumG = 0, v = 1.0;
			for (int k = 0; k < time; k++) {
				sumV += v;
				v *= BALL_DRAG;
			}
			double gv = 0;
			for (int k = 0; k < time; k++) {
				sumG += gv;
				gv = gv * BALL_DRAG + BALL_GRAVITY;
			}
			Vec3 vel = new Vec3(d.x / sumV, (d.y + sumG) / sumV, d.z / sumV);
			int id = nextBallId++;
			balls.add(new Ball(id, from, vel));
			boolean demon = isDemon(p);
			send(level, DokuFxPayload.BALL, p, -1, from, vel, demon ? 1.3 : 0.5, demon ? 1 : 0, id, 40);
			sound(level, from, SoundEvents.SLIME_ATTACK, 1.4F, 0.7F + i * 0.1F);
			sound(level, from, SoundEvents.WITCH_THROW, 1.2F, 0.6F);
		}
	}

	// ================================================================== X Souffle

	/**
	 * X Souffle : le joueur inspire (10 ticks) puis crache un torrent de poison (26 ticks) vers le sol devant lui ; il retombe
	 * en un nuage toxique qui stagne 9 s. Ce que le jet traverse est blessé et empoisonné ; le nuage empoisonne et ralentit.
	 */
	static final class Breath extends Act {
		static final int INHALE = 10, EXHALE = 26, CLOUD_TICKS = 180;
		static final double RANGE = 10.0;
		Vec3 target;
		double radius;

		@Override
		int slot() {
			return 1;
		}

		@Override
		boolean tick(ServerLevel level, ServerPlayer p, int t) {
			if (t == 0) {
				pose(level, p, POSE_BREATH, INHALE + EXHALE + 4);
				sound(level, p.position(), SoundEvents.BREEZE_INHALE, 1.4F, 0.5F);
			}
			if (t == INHALE) {
				Vec3 eye = mouth(p);
				Vec3 at = aimPoint(p, level, size(p, RANGE));
				Vec3 flat = flatLook(p);
				if (at.subtract(eye).horizontalDistance() < 3.5) {
					at = eye.add(flat.scale(3.5));
				}
				target = ground(level, p, at);
				radius = size(p, 4.6);
				boolean demon = isDemon(p);
				send(level, DokuFxPayload.BREATH, p, -1, eye, target, radius, demon ? 1 : 0, 0, EXHALE);
				send(level, DokuFxPayload.CLOUD, p, -1, target, target, radius, demon ? 1 : 0, EXHALE, CLOUD_TICKS);
				ZONES.add(new Zone(level, p.getUUID(), target, radius, 2.6, CLOUD_TICKS, EXHALE, demon));
				sound(level, eye, SoundEvents.BREEZE_SHOOT, 1.6F, 0.4F);
				sound(level, eye, SoundEvents.ENDER_DRAGON_SHOOT, 1.2F, 0.6F);
			}
			if (t > INHALE && t <= INHALE + EXHALE) {
				if (t % 5 == 0) {
					sound(level, p.getEyePosition(), SoundEvents.FIRE_EXTINGUISH, 0.9F, 0.5F);
				}
				if (t % 4 == 0) {
					Vec3 eye = mouth(p);
					Vec3 seg = target.add(0, 0.8, 0).subtract(eye);
					double len = seg.length();
					Vec3 dir = seg.scale(1.0 / Math.max(1.0E-3, len));
					for (LivingEntity e : targets(p, level, new AABB(eye, target).inflate(2.5))) {
						Vec3 c = center(e).subtract(eye);
						double along = Mth.clamp(c.dot(dir), 0, len);
						double off = c.subtract(dir.scale(along)).length();
						if (off <= size(p, 0.9) + along * 0.22 + e.getBbWidth() * 0.5) {
							hurt(level, p, e, damage(p, 2.2));
							poison(p, e, 100, 1);
							push(e, dir.multiply(1, 0, 1).scale(0.18));
						}
					}
				}
			}
			return t <= INHALE + EXHALE;
		}
	}

	// ================================================================== C Hydra

	/**
	 * C Hydra (touche maintenue) : les têtes de dragon sortent du dos une à une (0, 0,7 et 1,4 s) ; au relâchement (ou après
	 * 5 s), chaque tête formée fonce mordre un ennemi (les ennemis visés sont répartis entre les têtes). Morsure : dégâts,
	 * poison fort, éclaboussure et flaque. La recharge part au départ des têtes.
	 * Une tête en vol peut être ENGLOUTIE par le Kurouzu du Yami Yami no Mi (FlyingHead) : elle ne mord plus.
	 */
	static final class Hydra extends Act {
		static final int GAP = 5;
		static final double RANGE = 28.0;
		boolean held = true;
		int heads, releaseAt = -1;
		final Vec3[] aim = new Vec3[3];
		final LivingEntity[] prey = new LivingEntity[3];
		final int[] travel = new int[3];
		/** Têtes lancées (null : pas encore partie). */
		final FlyingHead[] flying = new FlyingHead[3];

		@Override
		int slot() {
			return 2;
		}

		@Override
		boolean tick(ServerLevel level, ServerPlayer p, int t) {
			if (releaseAt < 0) {
				int n = 0;
				for (int g : HYDRA_GROW_AT) {
					if (t >= g) {
						n++;
					}
				}
				if (n != heads) {
					heads = n;
					if (t == 0) {
						pose(level, p, POSE_HYDRA, HYDRA_MAX_HOLD + 4);
					}
					send(level, DokuFxPayload.HYDRA_GROW, p, -1, p.position(), p.position(), heads, isDemon(p) ? 1 : 0, 0, HYDRA_MAX_HOLD - t);
					sound(level, p.position().add(0, 2.0, 0), SoundEvents.SLIME_SQUISH, 1.3F, 0.5F + heads * 0.1F);
					sound(level, p.position().add(0, 2.0, 0), SoundEvents.ENDER_DRAGON_GROWL, 0.5F, 1.4F + heads * 0.15F);
				}
				if ((!held && t >= 4) || t >= HYDRA_MAX_HOLD) {
					releaseAt = t;
					plan(level, p);
					pose(level, p, POSE_HYDRA_GO, 16);
					cooldown(p, 2);
				}
				return true;
			}
			int k = t - releaseAt;
			int last = 0;
			for (int i = 0; i < heads; i++) {
				if (k == i * GAP) {
					boolean demon = isDemon(p);
					// chaque tête part de sa place, très haut au-dessus du joueur (ou du démon)
					float[] r = (demon ? HYDRA_REST_DEMON : HYDRA_REST)[i];
					Vec3 back = demonPoint(p, r[0], r[1], r[2]);
					travel[i] = Mth.clamp((int) Math.round(back.distanceTo(aim[i]) / 1.6), 7, 20);
					send(level, DokuFxPayload.HYDRA_STRIKE, p, prey[i] == null ? -1 : prey[i].getId(), back, aim[i], demon ? 1.6 : 1.0,
							demon ? 1 : 0, i, travel[i]);
					sound(level, back, SoundEvents.ENDER_DRAGON_GROWL, 0.9F, 1.1F + i * 0.15F);
					sound(level, back, SoundEvents.SLIME_ATTACK, 1.4F, 0.5F);
					flying[i] = new FlyingHead(level, p, i, demon, demon ? 1.6 : 1.0, back, aim[i], prey[i], travel[i]);
					Engulfable.register(flying[i]);
				}
				int bite = i * GAP + travel[i] + FlyingHead.BITE_LAG;
				last = Math.max(last, bite);
				if (k == bite && travel[i] > 0) {
					FlyingHead fh = flying[i];
					if (fh != null && fh.engulfed) {
						// engloutie par le Kurouzu : pas de morsure (le tourbillon la fait disparaître lui-même)
						continue;
					}
					if (fh != null) {
						fh.bitten = true;
					}
					Vec3 at = aim[i];
					if (prey[i] != null && prey[i].isAlive() && center(prey[i]).distanceTo(at) < 6.0) {
						at = center(prey[i]);
					}
					sound(level, at, SoundEvents.PHANTOM_BITE, 1.6F, 0.6F);
					sound(level, at, SoundEvents.EVOKER_FANGS_ATTACK, 1.4F, 0.7F);
					Set<LivingEntity> hit = new HashSet<>();
					if (prey[i] != null && prey[i].isAlive() && center(prey[i]).distanceTo(at) < 3.5 && hit.add(prey[i])) {
						hurt(level, p, prey[i], damage(p, 9.0));
						poison(p, prey[i], 140, 2);
						push(prey[i], at.subtract(p.position()).multiply(1, 0, 1).normalize().scale(0.6).add(0, 0.35, 0));
					}
					splash(level, p, at, size(p, 3.2), 4.5, 100, 1, size(p, 2.0), 90, -1, hit);
				}
			}
			if (k > last + 14) {
				send(level, DokuFxPayload.HYDRA_GROW, p, -1, p.position(), p.position(), 0, 0, 0, 0);
				return false;
			}
			return true;
		}

		/** Répartit les ennemis visés entre les têtes ; sans ennemi : le sol visé, une tête de chaque côté. */
		void plan(ServerLevel level, ServerPlayer p) {
			List<LivingEntity> ts = aimTargets(p, level, RANGE, 0.82);
			Vec3 point = aimPoint(p, level, RANGE);
			Vec3 side = new Vec3(-flatLook(p).z, 0, flatLook(p).x);
			for (int i = 0; i < heads; i++) {
				if (!ts.isEmpty()) {
					prey[i] = ts.get(i % ts.size());
					aim[i] = center(prey[i]);
				} else {
					double off = heads == 1 ? 0 : (i - (heads - 1) * 0.5) * 2.4;
					aim[i] = ground(level, p, point.add(side.scale(off))).add(0, 0.6, 0);
				}
			}
		}
	}

	/**
	 * C Hydra : une tête lancée, en vol vers sa proie. Le serveur suit le même trajet que la tête dessinée par le client
	 * (DokuFx.Strike : élan en arrière, puis détente jusqu'à la cible) pour savoir où elle se trouve.
	 * Tant qu'elle n'a pas mordu, elle peut être ENGLOUTIE par le Kurouzu du Yami Yami no Mi (voir Engulfable) : le tourbillon
	 * l'attire jusqu'à sa bouche, la ronge et la rétrécit petit à petit (gueule ouverte, elle se débat), son poison est aspiré
	 * dans la paume ; à la fin, la tête disparaît et le cou, coupé, fond en pluie de poison (côté client : HYDRA_HOLD /
	 * HYDRA_END). Une tête engloutie ne mord pas : ni dégâts, ni poison, ni flaque.
	 */
	static final class FlyingHead implements Engulfable {
		/** Mêmes mesures que la tête dessinée (client/doku/Hydra) : échelle, du cou au bout du museau ; part de l'élan. */
		static final double SCALE = 2.0, SNOUT = 1.85, WIND = 0.28;
		/**
		 * La morsure tombe 1 tick après l'arrivée de la tête : jusqu'à son arrivée comprise, un Kurouzu ouvert peut encore
		 * l'avaler (elle plonge d'en haut et n'entre souvent devant le tourbillon qu'au dernier moment), quel que soit
		 * l'ordre dans lequel le serveur fait agir les deux fruits.
		 */
		static final int BITE_LAG = 1;
		private static final ParticleOptions VIOLET = new DustParticleOptions(0x7048C8, 1.6F);
		private static final ParticleOptions RED = new DustParticleOptions(0xD24A5A, 1.6F);
		final ServerLevel level;
		final ServerPlayer owner;
		final int index;
		final boolean demon;
		/** Taille de la tête (1, ou 1,6 pendant le Venom Demon). */
		final double size;
		final Vec3 from, aim;
		final LivingEntity prey;
		final long launched;
		final int travel;
		/** La tête a mordu (fin de course), est retenue par le Kurouzu, ou a disparu. */
		boolean bitten, engulfed, finished;
		Vec3 heldPos;
		double engulfScale = 1.0;

		FlyingHead(ServerLevel level, ServerPlayer owner, int index, boolean demon, double size, Vec3 from, Vec3 aim, LivingEntity prey,
				int travel) {
			this.level = level;
			this.owner = owner;
			this.index = index;
			this.demon = demon;
			this.size = size;
			this.from = from;
			this.aim = aim;
			this.prey = prey;
			this.launched = level.getGameTime();
			this.travel = Math.max(1, travel);
		}

		/** Avancement du vol (0 au départ, 1 à l'arrivée sur la cible). */
		double progress() {
			return Mth.clamp((level.getGameTime() - launched) / (double) travel, 0.0, 1.0);
		}

		/** Là où mord la tête : la proie si elle est restée près du point visé, sinon le point visé. */
		Vec3 dest() {
			if (prey != null && prey.isAlive() && center(prey).distanceTo(aim) < 6.0) {
				return center(prey);
			}
			return aim;
		}

		/** Centre de la tête en vol (milieu du crâne), sur le même trajet que DokuFx.Strike.head. */
		Vec3 flyingCenter() {
			double k = progress();
			double sc = size * SCALE;
			Vec3 to = dest();
			Vec3 dir = to.subtract(from);
			double dist = dir.length();
			Vec3 dn = dist < 1.0E-3 ? new Vec3(0, 0, 1) : dir.scale(1.0 / dist);
			Vec3 end = to.subtract(dn.scale(SNOUT * sc)).add(0, 0.6, 0);
			Vec3 back = from.add(0, 1.4 * sc / 2, 0).subtract(dn.multiply(1, 0, 1).scale(1.6 * sc / 2));
			Vec3 pos, fwd;
			if (k < WIND) {
				double w = smooth(k / WIND);
				pos = from.lerp(back, w);
				fwd = dn.add(0, 0.9 * w, 0);
			} else {
				double f = (k - WIND) / (1 - WIND);
				double e = f * f * (1.6 - 0.6 * f);
				Vec3 c1 = back.add(0, 1.5 + dist * 0.1, 0).add(dn.scale(dist * 0.2));
				Vec3 c2 = end.add(0, 1.2 + dist * 0.08, 0).subtract(dn.scale(dist * 0.2));
				pos = bez(back, c1, c2, end, e);
				fwd = bez(back, c1, c2, end, Math.min(1.0, e + 0.05)).subtract(pos);
			}
			if (fwd.lengthSqr() < 1.0E-5) {
				fwd = dn;
			}
			return pos.add(fwd.normalize().scale(SNOUT * sc * 0.5));
		}

		// ---- Engulfable

		@Override
		public ServerLevel level() {
			return level;
		}

		@Override
		public UUID ownerId() {
			return owner.getUUID();
		}

		@Override
		public Vec3 position() {
			return engulfed && heldPos != null ? heldPos : flyingCenter();
		}

		@Override
		public double radius() {
			return SNOUT * SCALE * size * 0.5 * engulfScale;
		}

		@Override
		public boolean canBeEngulfed() {
			long flown = level.getGameTime() - launched;
			return !bitten && !engulfed && !finished && owner.isAlive() && !owner.isRemoved() && owner.level() == level
					&& flown >= 0 && flown <= travel;
		}

		@Override
		public void engulfBegin() {
			heldPos = flyingCenter();
			engulfed = true;
		}

		@Override
		public void engulfHold(Vec3 p, Vec3 dir, double scale) {
			if (finished) {
				return;
			}
			heldPos = p;
			engulfScale = Mth.clamp(scale, 0.0, 1.0);
			send(level, DokuFxPayload.HYDRA_HOLD, owner, -1, p, dir, engulfScale, demon ? 1 : 0, index, 0);
		}

		@Override
		public void engulfEnd() {
			if (finished) {
				return;
			}
			finished = true;
			Vec3 at = heldPos != null ? heldPos : flyingCenter();
			send(level, DokuFxPayload.HYDRA_END, owner, -1, at, at, 0, demon ? 1 : 0, index, 0);
			// le cou, coupé net, retombe en fondant
			sound(level, owner.position().add(0, 2.0, 0), SoundEvents.LAVA_EXTINGUISH, 1.0F, 0.6F);
		}

		@Override
		public ParticleOptions engulfParticle() {
			return demon ? RED : VIOLET;
		}

		@Override
		public SoundEvent engulfSound() {
			return SoundEvents.SLIME_SQUISH;
		}

		private static double smooth(double x) {
			x = Mth.clamp(x, 0.0, 1.0);
			return x * x * (3 - 2 * x);
		}

		private static Vec3 bez(Vec3 a, Vec3 b, Vec3 c, Vec3 d, double t) {
			double u = 1 - t;
			return a.scale(u * u * u).add(b.scale(3 * u * u * t)).add(c.scale(3 * u * t * t)).add(d.scale(t * t * t));
		}
	}

	// ================================================================== V Venom Demon

	/** V Venom Demon : le venin jaillit de tout le corps (1 s) et forme le démon ; onde de venin à l'apparition. */
	static final class DemonRise extends Act {
		@Override
		int slot() {
			return 3;
		}

		@Override
		boolean tick(ServerLevel level, ServerPlayer p, int t) {
			if (t == 0) {
				DEMON_END.put(p.getUUID(), level.getGameTime() + DEMON_RISE + DEMON_TICKS);
				send(level, DokuFxPayload.DEMON, p, -1, p.position(), p.position(), 1, 1, 0, DEMON_RISE + DEMON_TICKS);
				pose(level, p, POSE_ROAR, DEMON_RISE + 6);
				sound(level, p.position(), SoundEvents.WARDEN_EMERGE, 1.6F, 0.8F);
				sound(level, p.position(), SoundEvents.SLIME_SQUISH, 2.0F, 0.4F);
				p.sendSystemMessage(Component.literal("§4Venom Demon : Jigoku no Shinpan !"), true);
			}
			if (t == 12) {
				sound(level, p.position(), SoundEvents.RAVAGER_ROAR, 2.0F, 0.6F);
				sound(level, p.position(), SoundEvents.WARDEN_ROAR, 1.2F, 0.9F);
				splash(level, p, p.position().add(0, 0.5, 0), 4.5, 7.0, 120, 1, 3.2, 140, -1, null);
			}
			return t < DEMON_RISE;
		}
	}
}
