package minepiece.noah.ability.soru;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.haki.HakiData;
import minepiece.noah.network.SoruFxPayload;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Soru Soru no Mi (Charlotte Linlin, Big Mom) : point d'entrée serveur. Les homies Prometheus (soleil de feu) et Zeus
 * (nuage d'orage) flottent près du joueur ; deux kits de quatre techniques, la touche R passe de l'un à l'autre
 * (attachement SORU_KIT, synchronisé).
 * Kit Prometheus (techniques 0 à 3) :
 *  W Heavenly Fire    : Prometheus grossit et crache une énorme boule de feu qui explose en dôme de flammes ;
 *  X Vague de flammes : un mur de feu géant part devant toi en s'élargissant ;
 *  C Charge solaire   : Prometheus grossit et fonce en ligne droite, laissant une traînée de feu ;
 *  V Soleil Ardent    : façon kaméhaméha, touche maintenue : Prometheus crache un énorme laser de feu qui suit ton viseur.
 * Kit Zeus (techniques 4 à 7) :
 *  W Nuage de Zeus    : Zeus grossit sous tes pieds, tu montes dessus et tu voles en le dirigeant (même touche pour descendre) ;
 *  X Thunder Lance    : Zeus charge puis tire un énorme rayon de foudre entouré d'éclairs en spirale ;
 *  C Zeus Breeze      : Zeus zigzague entre les ennemis puis un réseau d'éclairs les relie tous et explose ;
 *  V Raitei           : Zeus devient un nuage géant, pluie d'éclairs, puis une colonne de foudre gigantesque.
 * Haki de l'Armement : dégâts x 1,25 (état réel vérifié au moment du coup).
 */
public final class SoruAbilities {
	public static final int KIT_PROMETHEUS = 0, KIT_ZEUS = 1;
	private static final double FX_RANGE = 160.0;
	private static final double POWER_PER_LEVEL = 0.02, MAX_POWER_BONUS = 1.0;
	private static final double HAKI_MULTIPLIER = 1.25;
	/** Positions des homies au repos (mêmes valeurs que client/soru/SoruFx) : côté (+ = droite), hauteur au-dessus des pieds. */
	public static final double ZEUS_SIDE = -1.15, ZEUS_UP = 2.55, PROM_SIDE = 1.15, PROM_UP = 2.5;

	/** Techniques en cours, par joueur. */
	private static final Map<UUID, List<Act>> ACTIVE = new HashMap<>();

	private SoruAbilities() {}

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(SoruFxPayload.TYPE, SoruFxPayload.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			tickRides(server);
			if (ACTIVE.isEmpty()) {
				return;
			}
			Iterator<Map.Entry<UUID, List<Act>>> it = ACTIVE.entrySet().iterator();
			while (it.hasNext()) {
				Map.Entry<UUID, List<Act>> en = it.next();
				ServerPlayer p = server.getPlayerList().getPlayer(en.getKey());
				if (p == null || !p.isAlive() || p.getAttached(ModAttachments.FRUIT) != DevilFruit.SORU_SORU_NO_MI
						|| !(p.level() instanceof ServerLevel level)) {
					it.remove();
					continue;
				}
				en.getValue().removeIf(a -> !a.step(level, p));
				if (en.getValue().isEmpty()) {
					it.remove();
				}
			}
		});
	}

	public static int kit(Player p) {
		Integer k = p.getAttached(ModAttachments.SORU_KIT);
		return k == null ? KIT_PROMETHEUS : Mth.clamp(k, 0, 1);
	}

	/**
	 * Touche du Soru : W / X / C (0..2), V (SLOT_CYCLE) = techniques du kit actif ; R (envoyée en SLOT_FORM_HUMAN par
	 * ModNetworking ; N l'envoie directement) = changer de kit. Relâcher V arrête le laser de Soleil Ardent.
	 */
	public static void key(ServerPlayer p, int slot, boolean pressed) {
		if (!pressed) {
			if (slot == minepiece.noah.ability.giraffe.GiraffeAbilities.SLOT_CYCLE) {
				List<Act> l = ACTIVE.get(p.getUUID());
				if (l != null) {
					for (Act a : l) {
						if (a instanceof SunBeam s) {
							s.held = false;
						}
					}
				}
			}
			return;
		}
		int base = kit(p) * 4;
		if (slot >= 0 && slot < 3) {
			FruitAbilities.use(p, base + slot);
		} else if (slot == minepiece.noah.ability.giraffe.GiraffeAbilities.SLOT_CYCLE) {
			FruitAbilities.use(p, base + 3);
		} else if (slot == minepiece.noah.ability.giraffe.GiraffeAbilities.SLOT_FORM_HUMAN) {
			toggleKit(p);
		}
		// B et la page 2 ne servent pas au Soru
	}

	static void toggleKit(ServerPlayer p) {
		if (busy(p)) {
			p.sendSystemMessage(Component.literal("§eTechnique en cours : attends la fin pour changer de kit"), true);
			return;
		}
		if (riding(p)) {
			dismount(p, true);   // changer de kit fait descendre de Zeus
		}
		int k = 1 - kit(p);
		p.setAttached(ModAttachments.SORU_KIT, k);
		p.sendSystemMessage(Component.literal(k == KIT_ZEUS ? "§dKit Zeus" : "§6Kit Prometheus"), true);
		if (p.level() instanceof ServerLevel level) {
			if (k == KIT_ZEUS) {
				sound(level, p.position(), SoundEvents.LIGHTNING_BOLT_IMPACT, 0.8F, 1.4F);
				send(level, SoruFxPayload.ZEUS_CHARGE, p, p.position(), p.position(), 1.0, 0, 0, 14);
			} else {
				sound(level, p.position(), SoundEvents.BLAZE_SHOOT, 0.8F, 0.9F);
				send(level, SoruFxPayload.PROM_GO, p, prometheusHome(p), prometheusHome(p), 1.5, 0.5, 0, 10);
			}
		}
	}

	static boolean busy(ServerPlayer p) {
		List<Act> l = ACTIVE.get(p.getUUID());
		return l != null && !l.isEmpty();
	}

	public static void forget(ServerPlayer p) {
		if (riding(p)) {
			dismount(p, false);
		}
		ACTIVE.remove(p.getUUID());
	}

	/** Techniques dont la recharge part plus tard que l'appui : V Soleil Ardent (fin du laser), W Nuage de Zeus (à la descente). */
	public static boolean delayedCooldown(int slot) {
		return slot == 3 || slot == 4;
	}

	/** Lance la technique n° slot (0..7). Vrai si elle part (la recharge démarre alors). */
	public static boolean cast(ServerPlayer p, ServerLevel level, int slot) {
		// W Nuage de Zeus : la même touche fait descendre (la recharge part à la descente)
		if (slot == 4 && riding(p)) {
			dismount(p, true);
			return false;
		}
		if (busy(p)) {
			return false;
		}
		if (slot == 4) {
			return mount(p, level);
		}
		if (slot == 7 && riding(p)) {
			dismount(p, true);   // Raitei : Zeus devient le nuage d'orage, on descend
		}
		Act a = switch (slot) {
			case 0 -> new HeavenlyFire(p, level);
			case 1 -> new FlameWave();
			case 2 -> new SolarCharge();
			case 3 -> new SunBeam();
			case 5 -> new Lance();
			case 6 -> breeze(p, level);
			case 7 -> new Raitei(p, level);
			default -> null;
		};
		if (a == null) {
			return false;
		}
		ACTIVE.computeIfAbsent(p.getUUID(), id -> new ArrayList<>()).add(a);
		a.step(level, p);
		return true;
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

		abstract boolean tick(ServerLevel level, ServerPlayer p, int t);
	}

	static float damage(ServerPlayer p, double base) {
		double d = base * (1.0 + Math.min(MAX_POWER_BONUS, ModAttachments.level(p).level() * POWER_PER_LEVEL));
		if (HakiData.has(p, HakiData.F_ARM)) {
			d *= HAKI_MULTIPLIER;
		}
		return (float) d;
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

	/** Dégâts d'attaque de fruit (touchent les Logia), sans le délai d'invulnérabilité entre deux coups. */
	static void hurt(ServerLevel level, ServerPlayer owner, LivingEntity e, float amount) {
		e.setInvulnerableTime(0);
		e.damageCooldownTime = 0;
		e.hurtServer(level, level.damageSources().playerAttack(owner), amount);
	}

	static void push(LivingEntity e, Vec3 v) {
		double k = 1.0 - Math.min(1.0, e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)) * 0.7;
		e.setDeltaMovement(e.getDeltaMovement().add(v.scale(k)));
		e.needsSync = true;
		if (e instanceof ServerPlayer sp) {
			sp.connection.send(new ClientboundSetEntityMotionPacket(sp));
		}
	}

	/** Ennemi visé : le plus proche du viseur dans un cône, à portée, visible. */
	static LivingEntity aimTarget(ServerPlayer owner, ServerLevel level, double range, double minCos) {
		Vec3 eye = owner.getEyePosition();
		Vec3 look = owner.getLookAngle();
		LivingEntity best = null;
		double bestScore = -1.0E9;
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
			double score = cos * 4.0 - len * 0.05;
			if (score > bestScore) {
				bestScore = score;
				best = e;
			}
		}
		return best;
	}

	/** Point visé (bloc touché, ou au bout de la portée). */
	static Vec3 aimPoint(ServerPlayer p, ServerLevel level, double range) {
		Vec3 eye = p.getEyePosition();
		Vec3 end = eye.add(p.getLookAngle().scale(range));
		HitResult hit = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		return hit.getType() == HitResult.Type.MISS ? end : hit.getLocation();
	}

	/** Sol sous un point (jusqu'à 30 blocs plus bas), ou le point lui-même. */
	static Vec3 ground(ServerLevel level, ServerPlayer p, Vec3 at) {
		Vec3 top = at.add(0, 6, 0);
		HitResult g = level.clip(new ClipContext(top, top.add(0, -36, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		return g.getType() == HitResult.Type.MISS ? at : g.getLocation();
	}

	/** Cible au sol : ennemi visé (pieds), sinon le sol sous le point visé. */
	static Vec3 aimGround(ServerPlayer p, ServerLevel level, double range) {
		LivingEntity t = aimTarget(p, level, range, 0.95);
		return t != null ? t.position() : ground(level, p, aimPoint(p, level, range));
	}

	static Vec3 side(ServerPlayer p, double side, double up) {
		float yaw = p.yBodyRot * Mth.DEG_TO_RAD;
		return p.position().add(-Mth.cos(yaw) * side, up, -Mth.sin(yaw) * side);
	}

	static Vec3 zeusHome(ServerPlayer p) {
		return side(p, ZEUS_SIDE, ZEUS_UP);
	}

	static Vec3 prometheusHome(ServerPlayer p) {
		return side(p, PROM_SIDE, PROM_UP);
	}

	static Vec3 flatLook(ServerPlayer p) {
		Vec3 l = p.getLookAngle();
		Vec3 f = new Vec3(l.x, 0, l.z);
		return f.lengthSqr() < 1.0E-4 ? new Vec3(0, 0, 1) : f.normalize();
	}

	static void send(ServerLevel level, int kind, ServerPlayer owner, Vec3 a, Vec3 b, double pa, double pb, double pc, int ticks) {
		SoruFxPayload pl = new SoruFxPayload(kind, owner.getId(), a.x, a.y, a.z, b.x, b.y, b.z, (float) pa, (float) pb, (float) pc, ticks);
		for (ServerPlayer sp : level.players()) {
			if (sp.distanceToSqr(a) <= FX_RANGE * FX_RANGE) {
				ServerPlayNetworking.send(sp, pl);
			}
		}
	}

	static void sound(ServerLevel level, Vec3 at, SoundEvent s, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, s, SoundSource.PLAYERS, volume, pitch);
	}

	/**
	 * Dégâts de zone autour de at : base au centre, moitié au bord du rayon ; recul vers l'extérieur ; fire = secondes de feu
	 * (0 : aucun), stun = ticks de lenteur (0 : aucune). Ennemis déjà dans hit ignorés (hit peut être null).
	 */
	static void blast(ServerLevel level, ServerPlayer p, Vec3 at, double radius, double base, double knock, float fire, int stun,
			Set<LivingEntity> hit) {
		for (LivingEntity e : targets(p, level, new AABB(at, at).inflate(radius + 1.0))) {
			Vec3 c = center(e);
			double d = c.distanceTo(at) - e.getBbWidth() * 0.5;
			if (d > radius || (hit != null && !hit.add(e))) {
				continue;
			}
			double k = 1.0 - 0.5 * Mth.clamp(d / radius, 0, 1);
			hurt(level, p, e, damage(p, base * k));
			if (fire > 0) {
				e.igniteForSeconds(fire);
			}
			if (stun > 0) {
				e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, stun, 3), p);
			}
			if (knock > 0) {
				Vec3 out = new Vec3(c.x - at.x, 0, c.z - at.z);
				out = out.lengthSqr() < 1.0E-4 ? new Vec3(0, 0, 0) : out.normalize();
				push(e, out.scale(knock * k).add(0, 0.35 + knock * 0.25 * k, 0));
			}
		}
	}

	/** Explosion de feu : effets client + particules + sons + dégâts. */
	static void fireBlast(ServerLevel level, ServerPlayer p, Vec3 at, double size, double radius, double base, Set<LivingEntity> hit) {
		send(level, SoruFxPayload.FIRE_BLAST, p, at, at, size, 0, 0, 40);
		level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, at.x, at.y + 0.5, at.z, 1, 0, 0, 0, 0);
		level.sendParticles(ParticleTypes.FLAME, at.x, at.y + 0.5, at.z, (int) (60 * size), size * 0.5, size * 0.3, size * 0.5, 0.25);
		level.sendParticles(ParticleTypes.LAVA, at.x, at.y + 0.5, at.z, (int) (12 * size), size * 0.4, 0.3, size * 0.4, 0.0);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y + 1.0, at.z, (int) (20 * size), size * 0.5, size * 0.4, size * 0.5, 0.05);
		sound(level, at, SoundEvents.GENERIC_EXPLODE.value(), 2.0F, 0.7F);
		sound(level, at, SoundEvents.FIRECHARGE_USE, 2.0F, 0.6F);
		sound(level, at, SoundEvents.BLAZE_SHOOT, 1.6F, 0.5F);
		blast(level, p, at.add(0, 0.8, 0), radius, base, 1.4, 7.0F, 0, hit);
	}

	/** Impact de foudre : effets client + particules + sons + dégâts. */
	static void thunderHit(ServerLevel level, ServerPlayer p, Vec3 at, double size, double radius, double base, Set<LivingEntity> hit) {
		send(level, SoruFxPayload.THUNDER_HIT, p, at, at, size, 0, 0, 30);
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y + 0.4, at.z, (int) (40 * size), size * 0.5, size * 0.4, size * 0.5, 0.6);
		level.sendParticles(ParticleTypes.WITCH, at.x, at.y + 0.5, at.z, (int) (14 * size), size * 0.4, size * 0.4, size * 0.4, 0.2);
		if (size >= 2.5) {
			level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y + 0.6, at.z, 3, size * 0.3, 0.2, size * 0.3, 0);
		}
		sound(level, at, SoundEvents.LIGHTNING_BOLT_THUNDER, (float) Math.min(3.0, 0.9 + size * 0.35), 1.6F - (float) Math.min(0.9, size * 0.12));
		sound(level, at, SoundEvents.LIGHTNING_BOLT_IMPACT, 2.0F, 0.9F);
		blast(level, p, at.add(0, 0.8, 0), radius, base, 0.8, 0.0F, 40, hit);
	}

	// ================================================================== Kit Prometheus

	/** W Heavenly Fire : Prometheus monte et gonfle (charge), puis crache une énorme boule de feu qui explose à l'impact. */
	static final class HeavenlyFire extends Act {
		static final int CHARGE = 12;
		final LivingEntity target;
		final Vec3 fixed;
		Vec3 from, at;
		int travel;

		HeavenlyFire(ServerPlayer p, ServerLevel level) {
			target = aimTarget(p, level, 44.0, 0.95);
			fixed = target == null ? aimPoint(p, level, 44.0) : null;
		}

		@Override
		boolean tick(ServerLevel level, ServerPlayer p, int t) {
			if (t == 0) {
				Vec3 up = p.position().add(flatLook(p).scale(0.6)).add(0, 4.2, 0);
				send(level, SoruFxPayload.PROM_GO, p, up, up, 2.6, 0.35, 0, CHARGE + 2);
				sound(level, up, SoundEvents.BLAZE_BURN, 1.5F, 0.6F);
				sound(level, up, SoundEvents.FIRE_AMBIENT, 2.0F, 0.8F);
			}
			if (t > 2 && t < CHARGE) {
				Vec3 up = p.position().add(0, 4.2, 0);
				level.sendParticles(ParticleTypes.FLAME, up.x, up.y, up.z, 10, 1.2, 1.2, 1.2, 0.08);
			}
			if (t == CHARGE) {
				from = p.position().add(flatLook(p).scale(0.6)).add(0, 4.2, 0);
				at = target != null && target.isAlive() ? center(target) : fixed;
				travel = Mth.clamp((int) (from.distanceTo(at) / 2.0), 6, 20);
				send(level, SoruFxPayload.FIREBALL, p, from, at, 1.8, 0, 0, travel);
				sound(level, from, SoundEvents.GHAST_SHOOT, 2.0F, 0.6F);
				sound(level, from, SoundEvents.BLAZE_SHOOT, 2.0F, 0.6F);
			}
			if (t > CHARGE && t < CHARGE + travel) {
				double k = (t - CHARGE) / (double) travel;
				Vec3 q = from.lerp(at, k);
				level.sendParticles(ParticleTypes.FLAME, q.x, q.y, q.z, 14, 0.6, 0.6, 0.6, 0.05);
			}
			if (t == CHARGE + travel) {
				fireBlast(level, p, at, 4.5, 5.0, 12.0, null);
				return false;
			}
			return true;
		}
	}

	/** X Vague de flammes : mur de feu qui avance de 18 blocs en 18 ticks en s'élargissant (1,5 -> 6 blocs de demi-largeur). */
	static final class FlameWave extends Act {
		static final double LENGTH = 18.0, W0 = 1.5, W1 = 6.0;
		static final int TICKS = 18;
		final Set<LivingEntity> hit = new HashSet<>();
		Vec3 o, dir;

		@Override
		boolean tick(ServerLevel level, ServerPlayer p, int t) {
			if (t == 0) {
				dir = flatLook(p);
				o = p.position().add(dir.scale(1.0));
				send(level, SoruFxPayload.FLAME_WAVE, p, o, dir, LENGTH, W1, 0, TICKS);
				Vec3 h = prometheusHome(p);
				send(level, SoruFxPayload.PROM_GO, p, o.add(0, 1.6, 0), o.add(0, 1.6, 0), 1.6, 0.6, 0, 8);
				sound(level, h, SoundEvents.BLAZE_SHOOT, 2.0F, 0.5F);
				sound(level, o, SoundEvents.FIRECHARGE_USE, 2.0F, 0.6F);
			}
			double front = LENGTH * Math.min(1.0, (t + 1) / (double) TICKS);
			double back = Math.max(0, front - 3.0);
			double w = W0 + (W1 - W0) * front / LENGTH;
			Vec3 side = new Vec3(-dir.z, 0, dir.x);
			if (t % 2 == 0) {
				sound(level, o.add(dir.scale(front)), SoundEvents.FIRE_AMBIENT, 1.6F, 0.7F);
			}
			Vec3 fc = o.add(dir.scale(front));
			level.sendParticles(ParticleTypes.FLAME, fc.x, fc.y + 1.2, fc.z, 30, Math.abs(side.x) * w * 0.6 + 0.3, 1.0,
					Math.abs(side.z) * w * 0.6 + 0.3, 0.08);
			for (LivingEntity e : targets(p, level, new AABB(o, o).inflate(LENGTH + W1, 4, LENGTH + W1))) {
				Vec3 d = e.position().subtract(o);
				double along = d.dot(dir), lat = Math.abs(d.dot(side));
				if (along < back || along > front + 0.6 || lat > w + e.getBbWidth() * 0.5 || Math.abs(d.y) > 4 || !hit.add(e)) {
					continue;
				}
				hurt(level, p, e, damage(p, 8.0));
				e.igniteForSeconds(6.0F);
				push(e, dir.scale(1.1).add(0, 0.45, 0));
			}
			return t < TICKS;
		}
	}

	/** C Charge solaire : Prometheus gonfle puis fonce sur 24 blocs ; tout ce qu'il traverse brûle ; traînée de feu 3 s. */
	static final class SolarCharge extends Act {
		static final int PREP = 8, DASH = 9, TRAIL = 60;
		static final double LENGTH = 24.0;
		final Set<LivingEntity> hit = new HashSet<>();
		Vec3 start, end, dir;

		@Override
		boolean tick(ServerLevel level, ServerPlayer p, int t) {
			if (t == 0) {
				dir = flatLook(p);
				start = p.position().add(dir.scale(1.5)).add(0, 1.4, 0);
				HitResult h = level.clip(new ClipContext(start, start.add(dir.scale(LENGTH)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
				end = h.getType() == HitResult.Type.MISS ? start.add(dir.scale(LENGTH)) : h.getLocation().subtract(dir.scale(0.8));
				send(level, SoruFxPayload.PROM_GO, p, start, start, 3.2, 0.4, 0, PREP);
				sound(level, start, SoundEvents.BLAZE_BURN, 1.8F, 0.5F);
			}
			if (t == PREP) {
				send(level, SoruFxPayload.PROM_GO, p, end, end, 3.2, 0.55, 0, DASH + 8);
				send(level, SoruFxPayload.FIRE_TRAIL, p, ground(level, p, start), ground(level, p, end), 0, 0, 0, TRAIL);
				sound(level, start, SoundEvents.GHAST_SHOOT, 2.0F, 0.5F);
				sound(level, start, SoundEvents.FIRECHARGE_USE, 2.0F, 0.5F);
			}
			if (t >= PREP && t < PREP + DASH) {
				double k0 = (t - PREP) / (double) DASH, k1 = (t - PREP + 1) / (double) DASH;
				Vec3 a = start.lerp(end, k0), b = start.lerp(end, k1);
				level.sendParticles(ParticleTypes.FLAME, b.x, b.y, b.z, 30, 1.0, 1.0, 1.0, 0.12);
				for (LivingEntity e : targets(p, level, new AABB(a, b).inflate(2.2))) {
					if (hit.add(e)) {
						hurt(level, p, e, damage(p, 11.0));
						e.igniteForSeconds(7.0F);
						Vec3 s = new Vec3(-dir.z, 0, dir.x);
						double sign = Math.signum(e.position().subtract(start).dot(s));
						push(e, dir.scale(1.0).add(s.scale(sign == 0 ? 1 : sign * 1.0)).add(0, 0.6, 0));
						sound(level, center(e), SoundEvents.PLAYER_ATTACK_STRONG, 1.2F, 0.7F);
					}
				}
			}
			if (t == PREP + DASH) {
				fireBlast(level, p, ground(level, p, end), 2.2, 3.0, 6.0, null);
			}
			// la traînée brûle tant qu'elle est là
			if (t > PREP + DASH && t < PREP + TRAIL && t % 10 == 0) {
				Vec3 g0 = ground(level, p, start), g1 = ground(level, p, end);
				Vec3 seg = g1.subtract(g0);
				double len = seg.length();
				for (LivingEntity e : targets(p, level, new AABB(g0, g1).inflate(1.5, 2.0, 1.5))) {
					double k = Mth.clamp(e.position().subtract(g0).dot(seg) / Math.max(1.0E-3, len * len), 0, 1);
					if (g0.add(seg.scale(k)).distanceTo(e.position()) < 1.4) {
						hurt(level, p, e, damage(p, 1.5));
						e.igniteForSeconds(3.0F);
					}
				}
			}
			return t < PREP + TRAIL;
		}
	}

	/**
	 * V Soleil Ardent, façon kaméhaméha : Prometheus monte au-dessus de toi, grossit et concentre son feu (0,7 s), puis crache
	 * un énorme laser de feu là où tu vises. Tant que la touche reste enfoncée, le laser suit ton viseur (avec un peu
	 * d'inertie), jusqu'à 6 s ; relâcher l'arrête (au moins 0,8 s de laser) et une dernière explosion part au point d'impact.
	 * Tout ce que le laser traverse brûle et recule ; le point d'impact explose régulièrement. La recharge part à la fin.
	 */
	static final class SunBeam extends Act {
		static final int CHARGE = 14, MIN_BEAM = 16, MAX_BEAM = 120, FADE = 8, HIT_EVERY = 4, BLAST_EVERY = 8;
		/** Portée, rayon de la zone touchée autour du laser, position de Prometheus (hauteur, avance), vitesse de visée (0..1). */
		static final double RANGE = 48.0, RADIUS = 1.8, UP = 4.2, AHEAD = 0.9, TURN = 0.3;
		/** Faux dès que la touche V est relâchée. */
		boolean held = true;
		int stop = -1;
		Vec3 dir, end;
		boolean blocked;

		/** Bouche de Prometheus (même formule côté client : SoruFx). */
		static Vec3 mouth(ServerPlayer p) {
			return p.position().add(flatLook(p).scale(AHEAD)).add(0, UP, 0);
		}

		@Override
		boolean tick(ServerLevel level, ServerPlayer p, int t) {
			if (stop >= 0) {
				return t < stop + FADE;
			}
			Vec3 m = mouth(p);
			// tenir le laser est lourd : on ralentit
			p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 6, 1, false, false));
			if (t == 0) {
				send(level, SoruFxPayload.SUN_CHARGE, p, m, m, 2.2, 0, 0, CHARGE);
				sound(level, m, SoundEvents.BLAZE_BURN, 2.0F, 0.5F);
				sound(level, m, SoundEvents.BEACON_ACTIVATE, 1.8F, 0.6F);
			}
			if (t < CHARGE) {
				if (t % 3 == 0) {
					sound(level, m, SoundEvents.FIRE_AMBIENT, 2.0F, 0.5F + t * 0.05F);
				}
				level.sendParticles(ParticleTypes.FLAME, m.x, m.y, m.z, 6, 1.4, 1.4, 1.4, 0.02);
				return true;
			}
			// direction du laser : rattrape le viseur avec un peu d'inertie ; arrêté par les blocs
			Vec3 want = aimPoint(p, level, RANGE + 6.0).subtract(m);
			want = want.lengthSqr() < 1.0E-4 ? p.getLookAngle() : want.normalize();
			Vec3 turned = dir == null ? want : dir.lerp(want, TURN);
			dir = turned.lengthSqr() < 1.0E-4 ? want : turned.normalize();
			HitResult hit = level.clip(new ClipContext(m, m.add(dir.scale(RANGE)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
			blocked = hit.getType() != HitResult.Type.MISS;
			end = blocked ? hit.getLocation() : m.add(dir.scale(RANGE));
			int b = t - CHARGE;
			if (b == 0) {
				sound(level, m, SoundEvents.GHAST_SHOOT, 3.0F, 0.5F);
				sound(level, m, SoundEvents.WARDEN_SONIC_BOOM, 1.6F, 0.6F);
				sound(level, m, SoundEvents.BLAZE_SHOOT, 2.5F, 0.4F);
			}
			if ((!held && b >= MIN_BEAM) || b >= MAX_BEAM) {
				// fin : le laser s'éteint, dernière explosion, recharge
				stop = t;
				send(level, SoruFxPayload.SUN_BEAM, p, m, end, 1.0, blocked ? 1 : 0, 1, FADE);
				fireBlast(level, p, end, 3.2, 3.5, 9.0, null);
				FruitAbilities.startCooldown(p, 3, DevilFruit.SORU_SORU_NO_MI.cooldownTicks(3));
				return true;
			}
			send(level, SoruFxPayload.SUN_BEAM, p, m, end, Math.min(1.0, 0.35 + b * 0.22), blocked ? 1 : 0, 0, 3);
			if (b % 5 == 0) {
				sound(level, m, SoundEvents.BLAZE_SHOOT, 1.4F, 0.5F);
				sound(level, end, SoundEvents.FIRE_AMBIENT, 2.0F, 0.6F);
			}
			level.sendParticles(ParticleTypes.FLAME, end.x, end.y + 0.3, end.z, 8, 0.8, 0.5, 0.8, 0.12);
			if (b % 3 == 0) {
				level.sendParticles(ParticleTypes.LAVA, end.x, end.y + 0.3, end.z, 1, 0.5, 0.2, 0.5, 0);
			}
			if (b % HIT_EVERY == 0) {
				double len = end.distanceTo(m);
				for (LivingEntity e : targets(p, level, new AABB(m, end).inflate(RADIUS + 1.0))) {
					Vec3 c = center(e);
					double k = Mth.clamp(c.subtract(m).dot(dir), 0, len);
					if (m.add(dir.scale(k)).distanceTo(c) > RADIUS + e.getBbWidth() * 0.5) {
						continue;
					}
					hurt(level, p, e, damage(p, 3.0));
					e.igniteForSeconds(4.0F);
					push(e, dir.scale(0.35).add(0, 0.08, 0));
				}
			}
			if (blocked && b % BLAST_EVERY == BLAST_EVERY - 1) {
				blast(level, p, end.add(0, 0.5, 0), 2.6, 3.0, 0.5, 4.0F, 0, null);
				sound(level, end, SoundEvents.GENERIC_EXPLODE.value(), 1.2F, 0.8F);
			}
			return true;
		}
	}

	// ================================================================== Kit Zeus

	// ---- W Nuage de Zeus : monture

	/** Durée maximale d'un vol (ticks), recharge après la descente, rythme des décharges sur ce que touche le nuage. */
	public static final int RIDE_MAX = 600, RIDE_COOLDOWN = 160, RIDE_ZAP = 10;

	/** Vol en cours : début (temps de jeu), et si le joueur pouvait déjà voler avant (rendu à la descente). */
	record Ride(long start, boolean hadMayfly) {}

	private static final Map<UUID, Ride> RIDES = new HashMap<>();

	/** Vrai si le joueur vole sur Zeus (état synchronisé : aussi valable côté client). */
	public static boolean riding(Player p) {
		return Boolean.TRUE.equals(p.getAttached(ModAttachments.SORU_RIDE));
	}

	/**
	 * W Nuage de Zeus : Zeus grossit sous les pieds du joueur, qui monte dessus et vole en le dirigeant (pilotage côté
	 * client : client/soru/SoruRideClient). Le joueur a le droit de voler pendant ce temps (sinon le serveur l'expulserait
	 * pour vol), ne prend pas de dégâts de chute, et le nuage électrocute ce qu'il touche.
	 */
	static boolean mount(ServerPlayer p, ServerLevel level) {
		RIDES.put(p.getUUID(), new Ride(level.getGameTime(), p.getAbilities().mayfly));
		if (!p.isCreative() && !p.isSpectator()) {
			p.getAbilities().mayfly = true;
			p.getAbilities().flying = false;
			p.onUpdateAbilities();
		}
		p.setAttached(ModAttachments.SORU_RIDE, true);
		p.resetFallDistance();
		// Zeus surgit sous les pieds et soulève le joueur
		p.setDeltaMovement(p.getDeltaMovement().x, 0.6, p.getDeltaMovement().z);
		p.needsSync = true;
		p.connection.send(new ClientboundSetEntityMotionPacket(p));
		send(level, SoruFxPayload.ZEUS_CHARGE, p, p.position(), p.position(), 1.4, 0, 0, 16);
		Vec3 c = p.position();
		level.sendParticles(ParticleTypes.CLOUD, c.x, c.y, c.z, 40, 1.2, 0.3, 1.2, 0.05);
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, c.x, c.y, c.z, 30, 1.2, 0.4, 1.2, 0.3);
		sound(level, c, SoundEvents.LIGHTNING_BOLT_THUNDER, 1.0F, 1.5F);
		sound(level, c, SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 1.0F, 0.6F);
		p.sendSystemMessage(Component.literal("§dSur Zeus : avance avec les touches de déplacement, Saut pour monter, Accroupi pour descendre ; "
				+ "la même touche pour quitter Zeus"), true);
		return true;
	}

	/** Descente de Zeus : vol rendu comme avant, chute ralentie, recharge (si cooldown). */
	static void dismount(ServerPlayer p, boolean cooldown) {
		Ride r = RIDES.remove(p.getUUID());
		p.removeAttached(ModAttachments.SORU_RIDE);
		if (!p.isCreative() && !p.isSpectator()) {
			p.getAbilities().mayfly = r != null && r.hadMayfly();
			p.getAbilities().flying = false;
			p.onUpdateAbilities();
		}
		p.resetFallDistance();
		p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 60, 0, false, false));
		if (cooldown) {
			FruitAbilities.startCooldown(p, 4, RIDE_COOLDOWN);
		}
		if (p.level() instanceof ServerLevel level) {
			Vec3 c = p.position();
			level.sendParticles(ParticleTypes.CLOUD, c.x, c.y - 0.5, c.z, 24, 1.0, 0.3, 1.0, 0.05);
			sound(level, c, SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 0.8F, 1.2F);
		}
	}

	/** Chaque tick : pas de dégâts de chute, droit de voler maintenu, décharges sur ce que touche le nuage, fin après RIDE_MAX. */
	static void tickRides(net.minecraft.server.MinecraftServer server) {
		if (RIDES.isEmpty()) {
			return;
		}
		for (UUID id : new ArrayList<>(RIDES.keySet())) {
			ServerPlayer p = server.getPlayerList().getPlayer(id);
			if (p == null) {
				RIDES.remove(id);
				continue;
			}
			if (!p.isAlive() || p.getAttached(ModAttachments.FRUIT) != DevilFruit.SORU_SORU_NO_MI || !(p.level() instanceof ServerLevel level)) {
				dismount(p, false);
				continue;
			}
			long age = level.getGameTime() - RIDES.get(id).start();
			if (age > RIDE_MAX) {
				p.sendSystemMessage(Component.literal("§7Zeus est épuisé : il te repose"), true);
				dismount(p, true);
				continue;
			}
			p.resetFallDistance();
			if (!p.isCreative() && !p.isSpectator() && !p.getAbilities().mayfly) {
				p.getAbilities().mayfly = true;
				p.onUpdateAbilities();
			}
			Vec3 c = p.position().add(0, -1.0, 0);
			if (age % RIDE_ZAP == 0) {
				for (LivingEntity e : targets(p, level, new AABB(c, c).inflate(2.4, 1.4, 2.4))) {
					hurt(level, p, e, damage(p, 3.0));
					e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 30, 1), p);
					Vec3 out = new Vec3(e.getX() - c.x, 0, e.getZ() - c.z);
					push(e, (out.lengthSqr() < 1.0E-4 ? new Vec3(0, 0, 0) : out.normalize().scale(0.5)).add(0, 0.3, 0));
					level.sendParticles(ParticleTypes.ELECTRIC_SPARK, e.getX(), e.getY() + e.getBbHeight() * 0.5, e.getZ(), 12, 0.3, 0.4, 0.3, 0.3);
					// éclair visible du nuage jusqu'à la cible
					send(level, SoruFxPayload.BOLT, p, c, center(e), 0.5, 0, 0, 5);
				}
			}
			if (age % 3 == 0) {
				level.sendParticles(ParticleTypes.ELECTRIC_SPARK, c.x, c.y, c.z, 2, 1.2, 0.5, 1.2, 0.15);
			}
			if (age % 50 == 0) {
				sound(level, c, SoundEvents.LIGHTNING_BOLT_THUNDER, 0.35F, 1.8F);
			}
		}
	}


	/** X Thunder Lance : Zeus passe devant, charge (crépitement croissant), puis énorme rayon qui traverse tout (arrêté par les blocs). */
	static final class Lance extends Act {
		static final double RANGE = 36.0;
		static final int CHARGE = 14;

		@Override
		boolean tick(ServerLevel level, ServerPlayer p, int t) {
			Vec3 eye = p.getEyePosition();
			Vec3 look = p.getLookAngle();
			Vec3 front = eye.add(look.scale(1.8)).add(0, 0.6, 0);
			if (t == 0) {
				send(level, SoruFxPayload.ZEUS_GO, p, front, front, 0, 0, 0, CHARGE + 14);
				send(level, SoruFxPayload.ZEUS_CHARGE, p, front, front, 2.0, 0, 0, CHARGE);
				sound(level, front, SoundEvents.BEACON_ACTIVATE, 1.5F, 1.6F);
			}
			if (t > 2 && t < CHARGE) {
				level.sendParticles(ParticleTypes.ELECTRIC_SPARK, front.x, front.y, front.z, 10, 0.6, 0.5, 0.6, 0.3);
				if (t % 3 == 0) {
					sound(level, front, SoundEvents.LIGHTNING_BOLT_IMPACT, 0.6F, 1.8F);
				}
			}
			if (t == CHARGE) {
				Vec3 end = eye.add(look.scale(RANGE));
				HitResult hit = level.clip(new ClipContext(front, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
				if (hit.getType() != HitResult.Type.MISS) {
					end = hit.getLocation();
				}
				send(level, SoruFxPayload.BOLT, p, front, end, 1.6, 1, 1, 16);
				sound(level, front, SoundEvents.LIGHTNING_BOLT_THUNDER, 2.5F, 1.0F);
				sound(level, front, SoundEvents.WARDEN_SONIC_BOOM, 1.2F, 1.6F);
				Vec3 seg = end.subtract(front);
				double len = seg.length();
				Vec3 dir = seg.scale(1.0 / Math.max(1.0E-3, len));
				for (double s = 0; s < len; s += 1.2) {
					Vec3 q = front.add(dir.scale(s));
					level.sendParticles(ParticleTypes.ELECTRIC_SPARK, q.x, q.y, q.z, 4, 0.4, 0.4, 0.4, 0.2);
				}
				for (LivingEntity e : targets(p, level, new AABB(front, end).inflate(2.5))) {
					Vec3 c = center(e);
					double k = Mth.clamp(c.subtract(front).dot(dir), 0, len);
					if (front.add(dir.scale(k)).distanceTo(c) > 1.9 + e.getBbWidth() * 0.5) {
						continue;
					}
					hurt(level, p, e, damage(p, 11.0));
					push(e, dir.scale(1.3).add(0, 0.35, 0));
					e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 50, 3), p);
				}
				thunderHit(level, p, end, 3.0, 3.0, 5.0, null);
			}
			return t < CHARGE + 2;
		}
	}

	/** C Zeus Breeze : jusqu'à 6 ennemis (20 blocs) ; Zeus fonce sur chacun et l'électrocute, puis un réseau d'éclairs les relie et explose. */
	static Act breeze(ServerPlayer p, ServerLevel level) {
		List<LivingEntity> all = new ArrayList<>(targets(p, level, p.getBoundingBox().inflate(20.0)));
		all.removeIf(e -> e.distanceTo(p) > 20.0 || !p.hasLineOfSight(e));
		if (all.isEmpty()) {
			p.sendSystemMessage(Component.literal("§7Zeus Breeze : aucun ennemi à portée"), true);
			return null;
		}
		List<LivingEntity> chain = new ArrayList<>();
		Vec3 from = p.position();
		while (!all.isEmpty() && chain.size() < 6) {
			final Vec3 f = from;
			LivingEntity next = all.stream().min(Comparator.comparingDouble(e -> e.position().distanceToSqr(f))).get();
			all.remove(next);
			chain.add(next);
			from = next.position();
		}
		final int hop = 5;
		final int finale = chain.size() * hop + 4;
		return new Act() {
			@Override
			boolean tick(ServerLevel lv, ServerPlayer pl, int age) {
				int i = age / hop, k = age % hop;
				if (age < chain.size() * hop) {
					LivingEntity e = chain.get(i);
					if (!e.isAlive()) {
						return true;
					}
					Vec3 at = center(e).add(0, e.getBbHeight() * 0.5 + 0.9, 0);
					if (k == 0) {
						send(lv, SoruFxPayload.ZEUS_GO, pl, at, at, 0, 0, 0, hop + 2);
						sound(lv, at, SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 1.0F, 1.3F);
					}
					if (k == 3) {
						send(lv, SoruFxPayload.BOLT, pl, at, e.position(), 0.55, 1, 0, 6);
						thunderHit(lv, pl, e.position(), 1.4, 1.2, 6.0, null);
					}
				}
				if (age == finale) {
					// réseau final : Zeus remonte, chaque ennemi est relié au suivant par un éclair, explosion sur chacun
					Vec3 up = pl.position().add(0, 6.0, 0);
					send(lv, SoruFxPayload.ZEUS_GO, pl, up, up, 0, 0, 0, 14);
					send(lv, SoruFxPayload.ZEUS_CHARGE, pl, up, up, 2.0, 0, 0, 14);
					Vec3 prev = up;
					for (LivingEntity e : chain) {
						if (!e.isAlive()) {
							continue;
						}
						Vec3 c = center(e);
						send(lv, SoruFxPayload.BOLT, pl, prev, c, 0.7, prev == up ? 1 : 0, 0, 12);
						thunderHit(lv, pl, e.position(), 2.2, 1.6, 7.0, null);
						prev = c;
					}
					sound(lv, up, SoundEvents.LIGHTNING_BOLT_THUNDER, 3.0F, 0.8F);
				}
				return age < finale + 2;
			}
		};
	}

	/** V Raitei : nuage géant (6 s), un éclair tous les 2 ticks dans un rayon de 18 blocs, puis une colonne de foudre gigantesque. */
	static final class Raitei extends Act {
		static final int START = 18, END = 100, FINAL = 112;
		static final double RADIUS = 18.0, HEIGHT = 12.0;
		final Vec3 finalTarget;

		Raitei(ServerPlayer p, ServerLevel level) {
			Vec3 t = aimGround(p, level, 26.0);
			if (t.distanceTo(p.position()) < 5.0) {
				t = ground(level, p, p.position().add(flatLook(p).scale(9.0)));
			}
			finalTarget = t;
		}

		@Override
		boolean tick(ServerLevel level, ServerPlayer p, int t) {
			if (t == 0) {
				send(level, SoruFxPayload.STORM, p, p.position(), p.position(), 7.0, HEIGHT, 0, FINAL + 14);
				sound(level, p.position(), SoundEvents.LIGHTNING_BOLT_THUNDER, 3.0F, 0.5F);
			}
			if (t >= START && t < END && (t - START) % 2 == 0) {
				var rnd = p.getRandom();
				Vec3 at = null;
				if (rnd.nextInt(3) == 0) {
					List<LivingEntity> ts = targets(p, level, p.getBoundingBox().inflate(RADIUS, 10, RADIUS));
					if (!ts.isEmpty()) {
						at = ts.get(rnd.nextInt(ts.size())).position();
					}
				}
				if (at == null) {
					double ang = rnd.nextDouble() * Math.PI * 2;
					double r = 3.0 + Math.sqrt(rnd.nextDouble()) * (RADIUS - 3.0);
					at = p.position().add(Math.cos(ang) * r, 0, Math.sin(ang) * r);
				}
				Vec3 g = ground(level, p, at);
				send(level, SoruFxPayload.BOLT, p, p.position().add(0, HEIGHT, 0), g, 0.75, 2, 0, 7);
				thunderHit(level, p, g, 1.8, 2.8, 5.0, null);
			}
			if (t == END + 2) {
				send(level, SoruFxPayload.ZEUS_CHARGE, p, p.position(), p.position(), 3.0, 0, 0, FINAL - END);
				sound(level, p.position(), SoundEvents.BEACON_ACTIVATE, 2.5F, 0.6F);
			}
			if (t == FINAL) {
				Vec3 top = p.position().add(0, HEIGHT, 0);
				send(level, SoruFxPayload.BOLT, p, top, finalTarget, 3.2, 2, 1, 18);
				thunderHit(level, p, finalTarget, 7.0, 7.5, 18.0, null);
				sound(level, finalTarget, SoundEvents.GENERIC_EXPLODE.value(), 3.0F, 0.6F);
				sound(level, finalTarget, SoundEvents.WARDEN_SONIC_BOOM, 2.0F, 0.7F);
			}
			return t < FINAL + 2;
		}
	}
}
