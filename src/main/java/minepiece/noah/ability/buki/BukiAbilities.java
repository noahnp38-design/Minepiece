package minepiece.noah.ability.buki;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.haki.HakiData;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Buki Buki no Mi (Baby 5, Paramécia) : point d'entrée serveur. Le corps (ou une partie du corps) devient une arme.
 *  W Revolver Arm  : le bras droit se tend vers le viseur et devient un gros revolver (dans un tourbillon de rubans
 *                    blancs, comme dans l'anime) : un tir puissant ;
 *  X Gatling Girl  : touche MAINTENUE : la jambe droite devient une mitrailleuse Gatling à six canons qui tire en rafale
 *                    là où tu vises (tu ralentis), relâche pour arrêter (recharge au relâchement) ;
 *  C Espada Girl   : le haut du corps devient une immense épée courbe (les jambes font la poignée) qui se dresse puis
 *                    s'abat devant toi ; l'impact lance une onde tranchante au ras du sol ;
 *  V Missile Girl  : tu deviens un missile que tu diriges du regard ; il explose à l'impact (ou au bout de 3 s) puis ton
 *                    corps se reforme à partir des morceaux, indemne (recharge une fois reformé).
 * Passif : transformé en arme (Espada Girl, Missile Girl), tu ne crains pas tes propres armes : invulnérable dans le
 * missile et pendant que tu te reformes, pas de dégâts de chute après le missile.
 * Haki de l'Armement (touche J) : les armes se recouvrent de noir aux reflets violets (BukiMesh.haki, une vague de la base
 * vers la pointe), les balles deviennent noires, l'onde d'Espada Girl aussi ; dégâts x 1,25 et éclats de Haki aux impacts.
 * Imprégnation du Haki des Rois : reflets et contour rouges, dégâts encore x 1,15.
 * Les effets (armes, tirs, explosion) sont dessinés par client/buki/BukiFx.
 */
public final class BukiAbilities {
	// ------------------------------------------------------------------ actions (partagées avec le client)
	public static final int ACT_NONE = 0, ACT_REVOLVER = 1, ACT_GATLING = 2, ACT_GATLING_STOP = 3, ACT_ESPADA = 4, ACT_MISSILE = 5,
			ACT_REFORM = 6;
	/** W : durée, instant du tir (le bras-revolver se forme avant, dans un tourbillon de rubans blancs). */
	public static final int REVOLVER_TICKS = 20, REVOLVER_FIRE = 8;
	/** X : jambe levée + Gatling formée, premier tir, durée maximale, un tir tous les N ticks, arrêt des canons. */
	public static final int GATLING_FORM = 8, GATLING_FIRE = 10, GATLING_MAX = 110, GATLING_EVERY = 2, GATLING_STOP = 10;
	/** C : la lame pousse, se dresse en arrière, s'abat (impact), reste plantée, puis rentre dans le corps. */
	public static final int ESPADA_GROW = 9, ESPADA_WIND = 16, ESPADA_HIT = 20, ESPADA_HOLD = 28, ESPADA_TICKS = 37;
	/** V : transformation en missile, vol maximal, corps qui se reforme. */
	public static final int MISSILE_FORM = 10, MISSILE_FLY = 60, REFORM_TICKS = 26;
	/** Hanche droite (repère du corps : côté, hauteur) et longueur des armes de jambe (de la hanche à la bouche). */
	public static final double HIP_SIDE = 0.12, HIP_Y = 0.72, GATLING_LEN = 1.46;
	/** Épaule droite (côté, hauteur) et longueur du bras-revolver (de l'épaule à la bouche du canon). */
	public static final double SHOULDER_SIDE = 0.29, SHOULDER_Y = 1.29, REVOLVER_LEN = 1.2;
	/** Espada Girl : la lame part de la taille ; longueur, angle final (degrés vers l'avant, 0 = debout). */
	public static final double WAIST_Y = 0.72, BLADE_LEN = 5.6, BLADE_DOWN = 104.0;
	public static final double MISSILE_SPEED = 1.6, MISSILE_RADIUS = 6.0;

	/** Recharges réelles (ticks) : W, X (au relâchement), C, V (une fois reformé). */
	public static final int[] COOLDOWN = {100, 260, 300, 900};
	private static final double FX_RANGE = 160.0;
	private static final double POWER_PER_LEVEL = 0.02, MAX_POWER_BONUS = 1.0;
	private static final double HAKI_MULTIPLIER = 1.25;
	/** Imprégnation du Haki des Rois : dégâts encore x 1,15 (en plus de l'Armement). */
	private static final double KING_MULTIPLIER = 1.15;
	private static final DustParticleOptions HAKI_BLACK = new DustParticleOptions(0x120C16, 1.4F);
	private static final DustParticleOptions HAKI_VIOLET = new DustParticleOptions(0x7A4ADC, 1.1F);
	private static final DustParticleOptions HAKI_RED = new DustParticleOptions(0xC0122E, 1.2F);

	/** Technique en cours (une seule à la fois), par joueur. */
	private static final Map<UUID, Act> ACTIVE = new HashMap<>();
	/** Joueurs insensibles à tout (dans le missile, en train de se reformer). */
	private static final Set<UUID> SHIELDED = new HashSet<>();
	/** Joueurs qui ne prennent pas de dégâts de chute jusqu'à leur prochain atterrissage (après le missile). */
	private static final Set<UUID> NO_FALL = new HashSet<>();

	private BukiAbilities() {}

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(BukiFxPayload.TYPE, BukiFxPayload.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(BukiAbilities::tick);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (entity instanceof ServerPlayer p) {
				if (SHIELDED.contains(p.getUUID())) {
					return source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
				}
				if (NO_FALL.contains(p.getUUID()) && source.is(DamageTypeTags.IS_FALL)) {
					NO_FALL.remove(p.getUUID());
					return false;
				}
			}
			return true;
		});
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> forget(newPlayer));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer p) {
				forget(p);
			}
		});
	}

	static boolean isBuki(Entity e) {
		return e instanceof Player p && p.getAttached(ModAttachments.FRUIT) == DevilFruit.BUKI_BUKI_NO_MI;
	}

	/** Pour les tests : action en cours du joueur (ACT_*). */
	public static int action(ServerPlayer p) {
		Act a = ACTIVE.get(p.getUUID());
		return a == null ? ACT_NONE : a.action();
	}

	// ================================================================== tick

	private static void tick(MinecraftServer server) {
		if (!ACTIVE.isEmpty()) {
			Iterator<Map.Entry<UUID, Act>> it = ACTIVE.entrySet().iterator();
			while (it.hasNext()) {
				Map.Entry<UUID, Act> en = it.next();
				ServerPlayer p = server.getPlayerList().getPlayer(en.getKey());
				if (p == null || !p.isAlive() || !isBuki(p) || !(p.level() instanceof ServerLevel level)) {
					it.remove();
					SHIELDED.remove(en.getKey());
					continue;
				}
				Act a = en.getValue();
				boolean more = a.tick(level, p, a.age);
				a.age++;
				if (!more) {
					it.remove();
				}
			}
		}
		if (!NO_FALL.isEmpty()) {
			NO_FALL.removeIf(id -> {
				ServerPlayer p = server.getPlayerList().getPlayer(id);
				if (p == null) {
					return true;
				}
				p.resetFallDistance();
				return p.onGround() && !SHIELDED.contains(id) && !ACTIVE.containsKey(id);
			});
		}
	}

	// ================================================================== touches

	/** Coupe la technique en cours (le fruit et les recharges ne changent pas). */
	public static void forget(ServerPlayer p) {
		Act a = ACTIVE.remove(p.getUUID());
		SHIELDED.remove(p.getUUID());
		if (a != null && p.level() instanceof ServerLevel level) {
			announce(level, p, ACT_NONE, 0);
		}
	}

	/** X (fin de rafale) et V (une fois reformé) lancent eux-mêmes leur recharge. */
	public static boolean delayedCooldown(int slot) {
		return slot == 1 || slot == 3;
	}

	/** Lance la technique n° slot (0..3). Vrai si elle part. */
	public static boolean cast(ServerPlayer p, ServerLevel level, int slot) {
		if (ACTIVE.containsKey(p.getUUID())) {
			return false;   // une seule arme à la fois
		}
		Act a = switch (slot) {
			case 0 -> new Revolver();
			case 1 -> new Gatling();
			case 2 -> new Espada();
			case 3 -> new Missile();
			default -> null;
		};
		if (a == null) {
			return false;
		}
		ACTIVE.put(p.getUUID(), a);
		a.tick(level, p, 0);
		a.age = 1;
		return true;
	}

	/** Touche relâchée : X arrête la Gatling. */
	public static void release(ServerPlayer p, int slot) {
		if (slot == 1 && ACTIVE.get(p.getUUID()) instanceof Gatling g) {
			g.held = false;
		}
	}

	// ================================================================== techniques

	abstract static class Act {
		int age;

		abstract int action();

		/** Appelé chaque tick (t croissant depuis 0) ; faux quand la technique est finie. */
		abstract boolean tick(ServerLevel level, ServerPlayer p, int t);
	}

	/** W Revolver Arm : le bras droit se tend vers le viseur, l'avant-bras devient un revolver ; gros tir vers le viseur. */
	static final class Revolver extends Act {
		@Override
		int action() {
			return ACT_REVOLVER;
		}

		@Override
		boolean tick(ServerLevel level, ServerPlayer p, int t) {
			if (t == 0) {
				announce(level, p, ACT_REVOLVER, REVOLVER_TICKS);
				sound(level, p.position(), SoundEvents.ARMOR_EQUIP_IRON, 1.0F, 0.8F);
				sound(level, p.position(), SoundEvents.CROSSBOW_LOADING_MIDDLE, 0.8F, 1.3F);
			}
			if (t == REVOLVER_FIRE - 2) {
				sound(level, p.position(), SoundEvents.CROSSBOW_LOADING_END, 0.9F, 1.6F);
			}
			if (t == REVOLVER_FIRE) {
				Vec3 look = p.getLookAngle();
				shoot(level, p, armMuzzle(p, REVOLVER_LEN), look, 48.0, 13.0, 0.7, 0);
				sound(level, p.position(), SoundEvents.FIREWORK_ROCKET_BLAST, 1.6F, 0.55F);
				sound(level, p.position(), SoundEvents.GENERIC_EXPLODE, 0.5F, 1.9F);
				sound(level, p.position(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.0F, 0.8F);
			}
			return t < REVOLVER_TICKS;
		}
	}

	/** X Gatling Girl : la jambe se lève vers le viseur, devient une Gatling, tourne puis tire tant que la touche est tenue. */
	static final class Gatling extends Act {
		boolean held = true;
		int stopAt = -1;

		@Override
		int action() {
			return stopAt < 0 ? ACT_GATLING : ACT_GATLING_STOP;
		}

		@Override
		boolean tick(ServerLevel level, ServerPlayer p, int t) {
			if (t == 0) {
				announce(level, p, ACT_GATLING, 0);
				sound(level, p.position(), SoundEvents.ARMOR_EQUIP_IRON, 1.0F, 0.6F);
				sound(level, p.position(), SoundEvents.CROSSBOW_LOADING_START, 1.0F, 0.7F);
			}
			if (stopAt >= 0) {
				return t < stopAt + GATLING_STOP;
			}
			p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 6, 2, false, false, false));
			if (t >= 4 && t < GATLING_FIRE && t % 2 == 0) {
				sound(level, p.position(), SoundEvents.DISPENSER_DISPENSE, 0.5F, 1.2F + t * 0.06F);   // les canons se mettent à tourner
			}
			if (t >= GATLING_FIRE && (t - GATLING_FIRE) % GATLING_EVERY == 0) {
				Vec3 look = p.getLookAngle();
				double spread = 0.045;
				Vec3 dir = look.add(level.getRandom().nextGaussian() * spread, level.getRandom().nextGaussian() * spread,
						level.getRandom().nextGaussian() * spread).normalize();
				shoot(level, p, muzzle(p, GATLING_LEN), dir, 40.0, 1.6, 0.1, 1);
				sound(level, p.position(), SoundEvents.FIREWORK_ROCKET_BLAST, 0.9F, 1.35F + level.getRandom().nextFloat() * 0.2F);
				if ((t - GATLING_FIRE) % (GATLING_EVERY * 2) == 0) {
					sound(level, p.position(), SoundEvents.DISPENSER_DISPENSE, 0.5F, 1.9F);
				}
			}
			boolean minBurst = t >= GATLING_FIRE + 6;
			if ((!held && minBurst) || t >= GATLING_MAX) {
				stopAt = t;
				announce(level, p, ACT_GATLING_STOP, GATLING_STOP);
				sound(level, p.position(), SoundEvents.CROSSBOW_LOADING_END, 0.8F, 0.6F);
				cooldown(p, 1);
			}
			return true;
		}
	}

	/** C Espada Girl : le haut du corps devient une épée géante qui s'abat devant ; l'impact lance une onde tranchante. */
	static final class Espada extends Act {
		final Set<LivingEntity> hit = new HashSet<>();
		Vec3 dir = Vec3.ZERO, origin = Vec3.ZERO;

		@Override
		int action() {
			return ACT_ESPADA;
		}

		@Override
		boolean tick(ServerLevel level, ServerPlayer p, int t) {
			if (t == 0) {
				announce(level, p, ACT_ESPADA, ESPADA_TICKS);
				sound(level, p.position(), SoundEvents.ARMOR_EQUIP_NETHERITE, 1.2F, 0.6F);
				sound(level, p.position(), SoundEvents.ANVIL_PLACE, 0.5F, 1.6F);
			}
			p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 4, 4, false, false, false));
			if (t == ESPADA_GROW) {
				sound(level, p.position(), SoundEvents.TRIDENT_RETURN, 1.0F, 0.6F);
			}
			if (t == ESPADA_WIND) {
				sound(level, p.position(), SoundEvents.PLAYER_ATTACK_SWEEP, 1.4F, 0.5F);
			}
			if (t == ESPADA_HIT) {
				dir = flatLook(p);
				origin = p.position();
				slam(level, p);
			}
			if (t > ESPADA_HIT && t <= ESPADA_HIT + 8) {
				wave(level, p, t - ESPADA_HIT);
			}
			return t < ESPADA_TICKS;
		}

		/** La lame frappe : tout ce qui est dans la bande devant le joueur (longueur de la lame) prend le coup. */
		private void slam(ServerLevel level, ServerPlayer p) {
			double len = BLADE_LEN - 0.2;
			Vec3 tip = ground(level, p, origin.add(dir.scale(len)).add(0, 1.0, 0));
			send(level, BukiFxPayload.SLAM, p, tip, dir, len, 0, 20);
			sound(level, tip, SoundEvents.ANVIL_LAND, 1.2F, 0.5F);
			sound(level, tip, SoundEvents.GENERIC_EXPLODE, 0.8F, 1.3F);
			sound(level, tip, SoundEvents.PLAYER_ATTACK_STRONG, 1.4F, 0.6F);
			Vec3 side = new Vec3(-dir.z, 0, dir.x);
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(origin, tip).inflate(2.6, 4.0, 2.6),
					e -> canTarget(p, e))) {
				Vec3 d = e.position().subtract(origin);
				double along = d.dot(dir), across = Math.abs(d.dot(side));
				if (along < 0.2 || along > len + 0.8 || across > 1.9 + e.getBbWidth() * 0.5 || d.y < -3.0 || d.y > 5.5 || !hit.add(e)) {
					continue;
				}
				hurt(level, p, e, damage(p, 16.0));
				push(e, dir.scale(1.0).add(0, 0.5, 0));
			}
			// le sol se fend sur toute la longueur de la lame
			for (double s = 1.2; s <= len + 0.4; s += 0.6) {
				Vec3 g = ground(level, p, origin.add(dir.scale(s)).add(0, 1.0, 0));
				dust(level, g, 5, 0.35);
			}
			level.sendParticles(ParticleTypes.SWEEP_ATTACK, tip.x, tip.y + 0.5, tip.z, 3, 0.8, 0.2, 0.8, 0.0);
			hakiBurst(level, p, tip.add(0, 0.4, 0), 30, 0.9);
			level.sendParticles(ParticleTypes.EXPLOSION, tip.x, tip.y + 0.3, tip.z, 2, 0.6, 0.1, 0.6, 0.0);
			send(level, BukiFxPayload.WAVE, p, origin.add(dir.scale(len)).add(0, 0.05, 0), dir, 12.0, 0, 8);
		}

		/** Onde tranchante : avance de 1,5 bloc par tick au ras du sol après l'impact. */
		private void wave(ServerLevel level, ServerPlayer p, int k) {
			double len = BLADE_LEN - 0.2;
			double s0 = len + (k - 1) * 1.5, s1 = len + k * 1.5;
			Vec3 side = new Vec3(-dir.z, 0, dir.x);
			Vec3 front = ground(level, p, origin.add(dir.scale(s1)).add(0, 1.5, 0));
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(origin.add(dir.scale(s0)), front).inflate(2.6, 3.0, 2.6),
					e -> canTarget(p, e))) {
				Vec3 d = e.position().subtract(origin);
				double along = d.dot(dir), across = Math.abs(d.dot(side));
				if (along < s0 - 0.8 || along > s1 + 0.8 || across > 2.3 + e.getBbWidth() * 0.5 || Math.abs(e.getY() - front.y) > 3.0
						|| !hit.add(e)) {
					continue;
				}
				hurt(level, p, e, damage(p, 10.0));
				push(e, dir.scale(0.8).add(0, 0.35, 0));
			}
			dust(level, front, 4, 0.5);
			hakiBurst(level, p, front.add(0, 0.6, 0), 8, 0.7);
			level.sendParticles(ParticleTypes.SWEEP_ATTACK, front.x, front.y + 0.6, front.z, 1, 0.3, 0.1, 0.3, 0.0);
			if (k % 2 == 1) {
				sound(level, front, SoundEvents.PLAYER_ATTACK_SWEEP, 0.9F, 0.8F + k * 0.05F);
			}
		}
	}

	/** V Missile Girl : le joueur devient un missile dirigé par son regard, explose à l'impact, puis se reforme. */
	static final class Missile extends Act {
		int boomAt = -1;
		Vec3 hold = Vec3.ZERO;

		@Override
		int action() {
			return boomAt < 0 ? ACT_MISSILE : ACT_REFORM;
		}

		@Override
		boolean tick(ServerLevel level, ServerPlayer p, int t) {
			p.resetFallDistance();
			if (t == 0) {
				SHIELDED.add(p.getUUID());
				NO_FALL.add(p.getUUID());
				announce(level, p, ACT_MISSILE, 0);
				sound(level, p.position(), SoundEvents.ARMOR_EQUIP_NETHERITE, 1.2F, 0.5F);
				sound(level, p.position(), SoundEvents.CROSSBOW_LOADING_MIDDLE, 1.0F, 0.5F);
			}
			if (boomAt >= 0) {
				// le corps se reforme à partir des morceaux, immobile là où il a explosé
				p.setDeltaMovement(Vec3.ZERO);
				if ((t - boomAt) % 4 == 0) {
					sendMotion(p);
				}
				if (p.position().distanceToSqr(hold) > 0.25) {
					p.teleportTo(hold.x, hold.y, hold.z);
				}
				if (t - boomAt == REFORM_TICKS - 6) {
					sound(level, p.position(), SoundEvents.ARMOR_EQUIP_IRON, 1.0F, 1.2F);
					sound(level, p.position(), SoundEvents.AMETHYST_BLOCK_CHIME, 1.2F, 1.4F);
				}
				if (t - boomAt >= REFORM_TICKS) {
					SHIELDED.remove(p.getUUID());
					announce(level, p, ACT_NONE, 0);
					cooldown(p, 3);
					p.sendSystemMessage(Component.literal("§7Missile Girl : ton corps s'est reformé"), true);
					return false;
				}
				return true;
			}
			Vec3 look = p.getLookAngle();
			Vec3 v;
			if (t < MISSILE_FORM) {
				v = new Vec3(0, 0.16 * (1.0 - t / (double) MISSILE_FORM), 0);   // le corps se change en missile et s'élève un peu
				if (t == MISSILE_FORM - 1) {
					sound(level, p.position(), SoundEvents.FIREWORK_ROCKET_LAUNCH, 2.0F, 0.5F);
					sound(level, p.position(), SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, 1.4F, 0.6F);
				}
			} else {
				double speed = Math.min(MISSILE_SPEED, 0.5 + (t - MISSILE_FORM) * 0.22);
				v = look.scale(speed);
				Vec3 c = p.position().add(0, 0.9, 0);
				// trainée de feu et de fumée derrière le missile (visible de tous)
				Vec3 back = c.subtract(look.scale(1.9));
				level.sendParticles(ParticleTypes.FLAME, back.x, back.y, back.z, 4, 0.12, 0.12, 0.12, 0.02);
				level.sendParticles(ParticleTypes.LARGE_SMOKE, back.x, back.y, back.z, 2, 0.15, 0.15, 0.15, 0.01);
				if ((t - MISSILE_FORM) % 6 == 0) {
					sound(level, c, SoundEvents.FIREWORK_ROCKET_LAUNCH, 1.0F, 0.6F);
				}
				// impact : un bloc juste devant, une créature, ou le bout du vol
				Vec3 ahead = c.add(look.scale(speed + 1.6));
				BlockHitResult bh = level.clip(new ClipContext(c, ahead, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
				LivingEntity victim = null;
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(1.2).expandTowards(look.scale(speed)),
						e -> canTarget(p, e))) {
					victim = e;
					break;
				}
				boolean blocked = bh.getType() == HitResult.Type.BLOCK || (t > MISSILE_FORM + 3 && p.horizontalCollision);
				if (victim != null || blocked || t >= MISSILE_FORM + MISSILE_FLY) {
					Vec3 at = victim != null ? center(victim) : blocked && bh.getType() == HitResult.Type.BLOCK
							? bh.getLocation().subtract(look.scale(0.6)) : c;
					explode(level, p, at);
					boomAt = t;
					hold = p.position();   // le corps se reforme là où était le missile (pas dans la cible)
					p.setDeltaMovement(Vec3.ZERO);
					sendMotion(p);
					announce(level, p, ACT_REFORM, REFORM_TICKS);
					return true;
				}
			}
			p.setDeltaMovement(v);
			p.needsSync = true;
			sendMotion(p);
			return true;
		}
	}

	/** Explosion du missile : dégâts selon la distance, brûlure, souffle vers l'extérieur ; aucun bloc détruit. */
	static void explode(ServerLevel level, ServerPlayer p, Vec3 at) {
		double r = MISSILE_RADIUS;
		send(level, BukiFxPayload.BOOM, p, at, at, r, 0, 30);
		sound(level, at, SoundEvents.GENERIC_EXPLODE, 4.0F, 0.75F);
		sound(level, at, SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, 2.0F, 0.5F);
		// (la boule de feu et la fumée sont dessinées par le client : BukiFx.Boom)
		level.sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z, 50, 1.4, 1.0, 1.4, 0.18);
		level.sendParticles(ParticleTypes.LAVA, at.x, at.y, at.z, 12, 0.8, 0.5, 0.8, 0.0);
		hakiBurst(level, p, at, 40, 1.6);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(r + 1.0), e -> canTarget(p, e))) {
			Vec3 c = center(e);
			double d = c.distanceTo(at) - e.getBbWidth() * 0.5;
			if (d > r) {
				continue;
			}
			double k = 1.0 - 0.5 * Mth.clamp(d / r, 0, 1);
			hurt(level, p, e, damage(p, 24.0 * k));
			e.igniteForSeconds(4.0F);
			Vec3 out = c.subtract(at);
			out = out.lengthSqr() < 1.0E-4 ? new Vec3(0, 1, 0) : out.normalize();
			push(e, out.scale(1.4 * k).add(0, 0.5 * k, 0));
		}
	}

	// ================================================================== outils

	static void cooldown(ServerPlayer p, int slot) {
		FruitAbilities.startCooldown(p, slot, COOLDOWN[slot]);
	}

	/**
	 * Tir (revolver ou Gatling) : rayon de from dans la direction dir ; la première créature touchée prend les dégâts,
	 * sinon le premier bloc. Effet client : balle traçante, éclair à la bouche, étincelles à l'impact.
	 */
	static void shoot(ServerLevel level, ServerPlayer p, Vec3 from, Vec3 dir, double range, double base, double knock, int gun) {
		Vec3 to = from.add(dir.scale(range));
		BlockHitResult bh = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		if (bh.getType() == HitResult.Type.BLOCK) {
			to = bh.getLocation();
		}
		LivingEntity best = null;
		Vec3 bestAt = null;
		double bestD = Double.MAX_VALUE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(from, to).inflate(1.0), e -> canTarget(p, e))) {
			var hitAt = e.getBoundingBox().inflate(0.25).clip(from, to);
			if (hitAt.isPresent()) {
				double d = hitAt.get().distanceToSqr(from);
				if (d < bestD) {
					bestD = d;
					best = e;
					bestAt = hitAt.get();
				}
			}
		}
		int what = 0;
		if (best != null) {
			to = bestAt;
			what = 1;
			hurt(level, p, best, damage(p, base));
			push(best, dir.multiply(knock, 0, knock).add(0, knock * 0.3, 0));
			level.sendParticles(ParticleTypes.CRIT, to.x, to.y, to.z, gun == 0 ? 10 : 3, 0.1, 0.1, 0.1, 0.25);
			hakiBurst(level, p, to, gun == 0 ? 10 : 3, 0.12);
		} else if (bh.getType() == HitResult.Type.BLOCK) {
			what = 2;
			BlockState st = level.getBlockState(bh.getBlockPos());
			if (!st.isAir()) {
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, st), to.x, to.y, to.z, gun == 0 ? 10 : 3, 0.05, 0.05, 0.05, 0.1);
			}
			level.sendParticles(ParticleTypes.SMOKE, to.x, to.y, to.z, gun == 0 ? 4 : 1, 0.05, 0.05, 0.05, 0.02);
			hakiBurst(level, p, to, gun == 0 ? 6 : 2, 0.08);
		}
		send(level, BukiFxPayload.SHOT, p, from, to, what, gun, gun == 0 ? 3 : 2);
	}

	/** Bouche de l'arme de jambe : hanche droite + regard x longueur (même calcul que le dessin des armes côté client). */
	public static Vec3 muzzle(Player p, double len) {
		return hip(p).add(p.getLookAngle().scale(len));
	}

	/** Bouche du bras-revolver : épaule droite + regard x longueur (même calcul que le dessin du bras côté client). */
	public static Vec3 armMuzzle(Player p, double len) {
		return shoulder(p).add(p.getLookAngle().scale(len));
	}

	/** Épaule droite du joueur (le corps est tourné comme le regard pendant les techniques). */
	public static Vec3 shoulder(Player p) {
		float yaw = p.getYRot() * Mth.DEG_TO_RAD;
		Vec3 right = new Vec3(-Mth.cos(yaw), 0, -Mth.sin(yaw));
		return p.position().add(right.scale(SHOULDER_SIDE)).add(0, p.isCrouching() ? SHOULDER_Y - 0.3 : SHOULDER_Y, 0);
	}

	/** Hanche droite du joueur (le corps est tourné comme le regard pendant les techniques). */
	public static Vec3 hip(Player p) {
		float yaw = p.getYRot() * Mth.DEG_TO_RAD;
		Vec3 right = new Vec3(-Mth.cos(yaw), 0, -Mth.sin(yaw));
		return p.position().add(right.scale(HIP_SIDE)).add(0, HIP_Y, 0);
	}

	static float damage(ServerPlayer p, double base) {
		double d = base * (1.0 + Math.min(MAX_POWER_BONUS, ModAttachments.level(p).level() * POWER_PER_LEVEL));
		if (HakiData.has(p, HakiData.F_ARM)) {
			d *= HAKI_MULTIPLIER;
		}
		if (HakiData.has(p, HakiData.F_INFUSE)) {
			d *= KING_MULTIPLIER;
		}
		return (float) d;
	}

	/** Haki de l'Armement actif : les armes du fruit sont recouvertes (noires côté client). */
	static boolean haki(ServerPlayer p) {
		return HakiData.has(p, HakiData.F_ARM);
	}

	/** Impact d'une arme recouverte de Haki : éclats noirs et violets (rouges pour le Haki des Rois), visibles de tous. */
	static void hakiBurst(ServerLevel level, ServerPlayer p, Vec3 at, int n, double spread) {
		if (!haki(p)) {
			return;
		}
		boolean king = HakiData.has(p, HakiData.F_INFUSE);
		level.sendParticles(HAKI_BLACK, at.x, at.y, at.z, n, spread, spread, spread, 0.02);
		level.sendParticles(king ? HAKI_RED : HAKI_VIOLET, at.x, at.y, at.z, Math.max(1, n / 2), spread, spread, spread, 0.02);
	}

	static boolean canTarget(ServerPlayer owner, LivingEntity e) {
		return e != owner && e.isAlive() && !e.isRemoved() && !e.isSpectator() && !(e instanceof Player pl && pl.isCreative())
				&& !owner.isAlliedTo(e);
	}

	static Vec3 center(LivingEntity e) {
		return e.position().add(0, e.getBbHeight() * 0.5, 0);
	}

	/** Dégâts de technique (touchent les Logia), sans le délai d'invulnérabilité entre deux coups. */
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

	static void sendMotion(ServerPlayer p) {
		p.connection.send(new ClientboundSetEntityMotionPacket(p));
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

	/** Éclats du sol (particules du bloc sous le point) et poussière. */
	static void dust(ServerLevel level, Vec3 at, int n, double spread) {
		BlockState st = level.getBlockState(BlockPos.containing(at.x, at.y - 0.1, at.z));
		if (!st.isAir()) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, st), at.x, at.y + 0.1, at.z, n * 3, spread, 0.1, spread, 0.15);
		}
		level.sendParticles(ParticleTypes.CLOUD, at.x, at.y + 0.2, at.z, n, spread, 0.1, spread, 0.03);
	}

	static void announce(ServerLevel level, ServerPlayer p, int act, int ticks) {
		send(level, BukiFxPayload.ACTION, p, p.position(), p.position(), act, 0, ticks);
	}

	static void send(ServerLevel level, int kind, ServerPlayer owner, Vec3 a, Vec3 b, double pa, double pb, int ticks) {
		BukiFxPayload pl = new BukiFxPayload(kind, owner.getId(), a.x, a.y, a.z, b.x, b.y, b.z, (float) pa, (float) pb, ticks);
		for (ServerPlayer sp : level.players()) {
			if (sp == owner || sp.distanceToSqr(a) <= FX_RANGE * FX_RANGE) {
				ServerPlayNetworking.send(sp, pl);
			}
		}
	}

	static void sound(ServerLevel level, Vec3 at, SoundEvent s, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, s, SoundSource.PLAYERS, volume, pitch);
	}

	static void sound(ServerLevel level, Vec3 at, Holder<SoundEvent> s, float volume, float pitch) {
		sound(level, at, s.value(), volume, pitch);
	}
}
