package minepiece.noah.ability.gomu.gear5;

import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.MinePiece;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.projectile.ProjectileUtil;

/**
 * Techniques du Gear 5 (côté serveur : conditions, dégâts, impulsions, durées, recharges). Les visuels (bras géants,
 * éclairs, poings, terrain) sont dessinés par chaque client à partir de Gear5State (technique, tick de départ, donnée) et
 * des événements Gear5EventPayload (points visés, impacts).
 *
 * W Gigant (15 s, recharge 45 s), X Kaminari (maintenu, recharge 12 s), C Dawn Gatling (maintenu, 4 s max, recharge 18 s),
 * V Bajrang Gun (maintenu, 6 s max, recharge 90 s). Combo au clic gauche (4 coups). Bouclier de terrain (main vide, clic
 * droit maintenu en regardant le sol). Résistance aux dégâts et bonus de dégâts physiques.
 *
 * abilityData : Kaminari / Gatling / Bajrang : 0 tant que la touche est maintenue, puis (tick du relâchement - départ) + 1.
 * Bouclier : lacet en centièmes de degré.
 */
public final class Gear5Abilities {
	private Gear5Abilities() {}

	static final Identifier GIGANT_SCALE = MinePiece.id("gear5_gigant_scale");
	static final Identifier GIGANT_REACH = MinePiece.id("gear5_gigant_reach");
	static final Identifier GIGANT_BLOCK_REACH = MinePiece.id("gear5_gigant_block_reach");
	static final Identifier GIGANT_STEP = MinePiece.id("gear5_gigant_step");
	static final Identifier SHIELD_SLOW = MinePiece.id("gear5_shield_slow");

	private static final class Run {
		Vec3 target;
		double radius;
		Vec3 lastStep;
		long comboLast;
		int combo = -1;
	}

	private static final class Shield {
		Vec3 anchor;
		Vec3 normal;
		Vec3 right;
		long start;
		final Map<Projectile, Vec3[]> caught = new LinkedHashMap<>();
	}

	private static final Map<UUID, Run> RUNS = new HashMap<>();
	private static final Map<UUID, Shield> SHIELDS = new HashMap<>();

	static void init() {
		AttackEntityCallback.EVENT.register((player, level, hand, target, hit) -> {
			if (player instanceof ServerPlayer p && level instanceof ServerLevel sl && Gear5.active(p)) {
				combo(sl, p, target);
			}
			return InteractionResult.PASS;
		});
	}

	// ================================================================== touches

	/** Appui sur W X C V pendant le Gear 5 (bloqué pendant l'éveil, la transition et la sortie). */
	public static void press(ServerPlayer p, int slot) {
		if (!(p.level() instanceof ServerLevel level) || slot < 0 || slot > 3) {
			return;
		}
		Gear5State s = Gear5.state(p);
		if (s.phase() != Gear5Timeline.ACTIVE) {
			return;
		}
		if (s.ability() != Gear5Timeline.AB_NONE) {
			return;   // une technique à la fois
		}
		long now = level.getGameTime();
		Gear5Save save = Gear5.save(p);
		if (now < save.abilityCd(slot)) {
			p.sendSystemMessage(Component.literal(NAMES[slot] + " : encore " + (save.abilityCd(slot) - now + 19) / 20 + " s"), true);
			return;
		}
		Run run = RUNS.computeIfAbsent(p.getUUID(), id -> new Run());
		switch (slot) {
			case 0 -> {
				if (!gigantRoom(level, p)) {
					p.sendSystemMessage(Component.literal("§7Gigant : pas assez de place ici"), true);
					return;
				}
				run.lastStep = p.position();
				Gear5.setState(p, s.withAbility(Gear5Timeline.AB_GIGANT, now, 0));
				Gear5.sound(level, p.position(), Gear5Sounds.GIGANT_GROW, 1.6F, 1.0F);
			}
			case 1 -> {
				Gear5.setState(p, s.withAbility(Gear5Timeline.AB_KAMINARI, now, 0));
				Gear5.sound(level, p.position(), Gear5Sounds.KAMINARI, 1.2F, 1.0F);
			}
			case 2 -> {
				Gear5.setState(p, s.withAbility(Gear5Timeline.AB_GATLING, now, 0));
				Gear5.sound(level, p.position(), Gear5Sounds.STRETCH, 1.0F, 1.2F);
			}
			default -> {
				Gear5.setState(p, s.withAbility(Gear5Timeline.AB_BAJRANG, now, 0));
				Gear5.sound(level, p.position(), Gear5Sounds.BAJRANG_CHARGE, 1.5F, 1.0F);
			}
		}
		p.sendSystemMessage(Component.literal("§f" + NAMES[slot] + " !"), true);
	}

	public static final String[] NAMES = {"Gomu Gomu no Gigant", "Gomu Gomu no Kaminari", "Gomu Gomu no Dawn Gatling",
			"Gomu Gomu no Bajrang Gun"};

	/** Touche relâchée : Kaminari est lancé, la Dawn Gatling finit, le Bajrang Gun tombe. */
	public static void release(ServerPlayer p, int slot) {
		if (!(p.level() instanceof ServerLevel level)) {
			return;
		}
		Gear5State s = Gear5.state(p);
		if (s.phase() != Gear5Timeline.ACTIVE || s.abilityData() != 0) {
			return;
		}
		byte want = switch (slot) {
			case 1 -> Gear5Timeline.AB_KAMINARI;
			case 2 -> Gear5Timeline.AB_GATLING;
			case 3 -> Gear5Timeline.AB_BAJRANG;
			default -> Gear5Timeline.AB_NONE;
		};
		if (want != Gear5Timeline.AB_NONE && s.ability() == want) {
			letGo(level, p, s, level.getGameTime());
		}
	}

	private static void letGo(ServerLevel level, ServerPlayer p, Gear5State s, long now) {
		int held = (int) (now - s.abilityStart());
		Run run = RUNS.computeIfAbsent(p.getUUID(), id -> new Run());
		Gear5Config c = Gear5Config.get();
		if (s.ability() == Gear5Timeline.AB_KAMINARI) {
			held = Math.max(held, Gear5Timeline.KAMINARI_CATCH);   // l'éclair doit d'abord être attrapé
			double charge = Math.min(1.0, Math.max(0.0, (held - Gear5Timeline.KAMINARI_CATCH) / (c.kaminariMaxHoldSeconds * 20.0)));
			run.target = aim(level, p, c.kaminariRange);
			run.radius = c.kaminariRadius * (1.0 + 0.6 * charge);
			Gear5.event(level, p, Gear5EventPayload.TARGET, run.target, (float) run.radius, (float) charge, Gear5Timeline.AB_KAMINARI, s.seed());
		} else if (s.ability() == Gear5Timeline.AB_BAJRANG) {
			double diameter = Gear5Timeline.bajrangDiameter(c.bajrangDiameters, held);
			run.target = groundTarget(level, p, c.bajrangRange, diameter);
			run.radius = diameter * 0.5;
			Gear5.event(level, p, Gear5EventPayload.TARGET, run.target, (float) diameter, 0.0F, Gear5Timeline.AB_BAJRANG, s.seed());
			Gear5.sound(level, p.position(), Gear5Sounds.WHOOSH, 2.0F, 0.6F);
		} else if (s.ability() == Gear5Timeline.AB_GATLING) {
			Gear5.sound(level, p.position(), Gear5Sounds.STRETCH, 1.4F, 0.8F);
		}
		Gear5.setState(p, s.withAbilityData(held + 1));
	}

	// ================================================================== tick

	static void tick(ServerLevel level, ServerPlayer p, Gear5State s, long now) {
		tickShield(level, p, now);
		if (s.ability() == Gear5Timeline.AB_NONE || s.ability() == Gear5Timeline.AB_SUPERJUMP || s.ability() == Gear5Timeline.AB_SHIELD) {
			return;
		}
		Gear5Config c = Gear5Config.get();
		int t = (int) (now - s.abilityStart());
		int released = s.abilityData() - 1;   // -1 : touche encore maintenue
		Run run = RUNS.computeIfAbsent(p.getUUID(), id -> new Run());
		switch (s.ability()) {
			case Gear5Timeline.AB_GIGANT -> tickGigant(level, p, s, run, t, c);
			case Gear5Timeline.AB_KAMINARI -> {
				if (released < 0 && t >= Gear5Timeline.KAMINARI_CATCH + Gear5Config.ticks(c.kaminariMaxHoldSeconds)) {
					letGo(level, p, s, now);
					return;
				}
				if (released < 0 && t == Gear5Timeline.KAMINARI_CATCH) {
					Gear5.sound(level, p.position(), Gear5Sounds.THUNDER, 1.6F, 1.2F);
				}
				if (released >= 0 && t == released + Gear5Timeline.KAMINARI_THROW + Gear5Timeline.KAMINARI_TRAVEL && run.target != null) {
					double charge = Math.min(1.0, Math.max(0.0, (released - Gear5Timeline.KAMINARI_CATCH) / (c.kaminariMaxHoldSeconds * 20.0)));
					double dmg = c.kaminariDamage + (c.kaminariChargedDamage - c.kaminariDamage) * charge;
					blast(level, p, run.target, run.radius, dmg, 1.2 + charge);
					Gear5.sound(level, run.target, Gear5Sounds.THUNDER, 3.0F, 0.9F);
					Gear5.event(level, p, Gear5EventPayload.IMPACT, run.target, (float) run.radius, (float) charge,
							Gear5EventPayload.IMPACT_KAMINARI, s.seed());
				}
				if (released >= 0 && t >= released + Gear5Timeline.KAMINARI_THROW + Gear5Timeline.KAMINARI_TRAVEL + 6) {
					finish(level, p, 1, c.kaminariCooldownSeconds);
				}
			}
			case Gear5Timeline.AB_GATLING -> {
				int maxHold = Gear5Config.ticks(c.gatlingMaxSeconds);
				if (released < 0 && t >= maxHold) {
					letGo(level, p, s, now);
					return;
				}
				if (released < 0 && t >= Gear5Timeline.GATLING_WINDUP && (t - Gear5Timeline.GATLING_WINDUP) % c.gatlingHitEveryTicks == 0) {
					cone(level, p, c.gatlingRange, c.gatlingConeDegrees, c.gatlingHitDamage, 0.08);
					if ((t / 4) % 2 == 0) {
						Gear5.sound(level, p.position(), Gear5Sounds.GATLING, 1.0F, 0.9F + level.getRandom().nextFloat() * 0.3F);
					}
				}
				if (released >= 0 && t == released + Gear5Timeline.GATLING_FINISH / 2) {
					cone(level, p, c.gatlingRange + 2.0, c.gatlingConeDegrees, c.gatlingFinalDamage, c.gatlingFinalKnockback);
					Vec3 at = aim(level, p, c.gatlingRange);
					Gear5.sound(level, at, Gear5Sounds.DECOMPRESS, 1.6F, 0.8F);
					Gear5.event(level, p, Gear5EventPayload.IMPACT, at, 4.0F, 1.0F, Gear5EventPayload.IMPACT_GATLING, s.seed());
				}
				if (released >= 0 && t >= released + Gear5Timeline.GATLING_FINISH + 4) {
					finish(level, p, 2, c.gatlingCooldownSeconds);
				}
			}
			case Gear5Timeline.AB_BAJRANG -> {
				int maxHold = Gear5Config.ticks(c.bajrangMaxSeconds);
				if (released < 0 && t >= maxHold) {
					letGo(level, p, s, now);
					return;
				}
				if (released < 0 && t % 20 == 0 && t > 0) {
					Gear5.sound(level, p.position(), Gear5Sounds.HAKI, 1.2F, 0.7F + t / 200.0F);
				}
				if (released >= 0 && t == released + Gear5Timeline.BAJRANG_FALL && run.target != null) {
					bajrangImpact(level, p, s, run, c);
				}
				if (released >= 0 && t >= released + Gear5Timeline.BAJRANG_FALL + Gear5Timeline.BAJRANG_RETRACT) {
					finish(level, p, 3, c.bajrangCooldownSeconds);
				}
			}
			default -> {
			}
		}
	}

	private static void tickGigant(ServerLevel level, ServerPlayer p, Gear5State s, Run run, int t, Gear5Config c) {
		int grow = Gear5Config.ticks(c.gigantGrowSeconds);
		int hold = Gear5Config.ticks(c.gigantSeconds);
		double target = c.gigantHeight / 1.8 - 1.0;
		double f;
		if (t < grow) {
			double u = t / (double) grow;
			// léger dépassement puis stabilisation
			f = 1.0 - Math.pow(1.0 - u, 3) + Math.sin(u * Math.PI) * 0.12 * u;
		} else if (t < hold) {
			f = 1.0;
		} else if (t < hold + Gear5Timeline.GIGANT_DEFLATE) {
			double u = (t - hold) / (double) Gear5Timeline.GIGANT_DEFLATE;
			f = 1.0 - u * u * (3 - 2 * u);
			if (t == hold) {
				Gear5.sound(level, p.position(), Gear5Sounds.DECOMPRESS, 2.0F, 0.6F);
			}
		} else {
			removeGigant(p);
			finish(level, p, 0, c.gigantCooldownSeconds);
			return;
		}
		Gear5.modifier(p, Attributes.SCALE, GIGANT_SCALE, target * f, AttributeModifier.Operation.ADD_VALUE);
		Gear5.modifier(p, Attributes.ENTITY_INTERACTION_RANGE, GIGANT_REACH, 6.0 * f, AttributeModifier.Operation.ADD_VALUE);
		Gear5.modifier(p, Attributes.BLOCK_INTERACTION_RANGE, GIGANT_BLOCK_REACH, 4.0 * f, AttributeModifier.Operation.ADD_VALUE);
		Gear5.modifier(p, Attributes.STEP_HEIGHT, GIGANT_STEP, 2.5 * f, AttributeModifier.Operation.ADD_VALUE);
		// chaque pas : le sol se déforme sur 6 blocs, poussière, entités repoussées, son grave
		if (t >= grow && t < hold && p.onGround()) {
			if (run.lastStep == null) {
				run.lastStep = p.position();
			}
			double moved = p.position().subtract(run.lastStep).horizontalDistance();
			if (moved > 2.6) {
				run.lastStep = p.position();
				Gear5.push(level, p, c.gigantStepRadius, c.gigantStepPush, 0.3);
				Gear5.sound(level, p.position(), Gear5Sounds.GIGANT_STEP, 2.0F, 0.8F + level.getRandom().nextFloat() * 0.15F);
				Gear5.event(level, p, Gear5EventPayload.IMPACT, p.position(), (float) c.gigantStepRadius, 0.7F,
						Gear5EventPayload.IMPACT_GIGANT_STEP, level.getRandom().nextInt());
			}
		}
	}

	/** Place libre pour 10 blocs de haut au-dessus du joueur. */
	private static boolean gigantRoom(ServerLevel level, ServerPlayer p) {
		double h = Gear5Config.get().gigantHeight;
		double w = 0.6 * h / 1.8;
		AABB box = new AABB(p.getX() - w / 2, p.getY() + 0.1, p.getZ() - w / 2, p.getX() + w / 2, p.getY() + h, p.getZ() + w / 2);
		return level.noCollision(p, box);
	}

	private static void bajrangImpact(ServerLevel level, ServerPlayer p, Gear5State s, Run run, Gear5Config c) {
		double r = Math.max(2.0, run.radius * 1.15);
		Vec3 at = run.target;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(r, r, r))) {
			if (!canTarget(p, e)) {
				continue;
			}
			double d = e.position().distanceTo(at);
			if (d > r) {
				continue;
			}
			double f = 1.0 - 0.6 * d / r;
			hurt(level, p, e, (float) (c.bajrangDamage * f));
			Vec3 dir = e.position().subtract(at);
			dir = dir.lengthSqr() < 1.0E-4 ? new Vec3(0, 1, 0) : dir.normalize();
			e.push(dir.x * c.bajrangKnockback * f, 0.6 + 0.8 * f, dir.z * c.bajrangKnockback * f);
			e.needsSync = true;
		}
		// la secousse est atténuée par la distance (calcul client) ; le paysage revient (sauf option permanente)
		Gear5.sound(level, at, Gear5Sounds.BAJRANG_IMPACT, 4.0F, 0.8F);
		Gear5.event(level, p, Gear5EventPayload.IMPACT, at, (float) Math.min(25.0, r * 1.6), 1.0F, Gear5EventPayload.IMPACT_BAJRANG, s.seed());
		if (c.bajrangPermanentTerrain) {
			crater(level, at, Math.min(12.0, run.radius * 0.6));
		}
	}

	/** Option (désactivée par défaut) : cratère permanent. Jamais la roche-mère ni les blocs avec un contenu. */
	private static void crater(ServerLevel level, Vec3 at, double r) {
		BlockPos c = BlockPos.containing(at);
		int ir = (int) Math.ceil(r);
		double depth = Math.max(1.0, r * 0.35);
		for (int dx = -ir; dx <= ir; dx++) {
			for (int dz = -ir; dz <= ir; dz++) {
				double d = Math.sqrt(dx * dx + dz * dz) / r;
				if (d > 1.0) {
					continue;
				}
				int dig = (int) Math.round(depth * (1.0 - d * d));
				for (int dy = 0; dy < dig; dy++) {
					BlockPos pos = c.offset(dx, -dy, dz);
					BlockState st = level.getBlockState(pos);
					if (st.isAir() || st.getDestroySpeed(level, pos) < 0 || st.hasBlockEntity()) {
						continue;
					}
					level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
				}
			}
		}
	}

	private static void finish(ServerLevel level, ServerPlayer p, int slot, int cooldownSeconds) {
		Gear5State s = Gear5.state(p);
		if (s.ability() != Gear5Timeline.AB_NONE) {
			Gear5.setState(p, s.withAbility(Gear5Timeline.AB_NONE, 0L, 0));
		}
		long now = level.getGameTime();
		Gear5.setSave(p, Gear5.save(p).withAbilityCd(slot, now + cooldownSeconds * 20L));
		Run run = RUNS.get(p.getUUID());
		if (run != null) {
			run.target = null;
		}
	}

	static void clearAbility(ServerPlayer p, byte ability) {
		Gear5State s = Gear5.state(p);
		if (s.ability() == ability) {
			Gear5.setState(p, s.withAbility(Gear5Timeline.AB_NONE, 0L, 0));
		}
	}

	/** Coupe la technique en cours (sortie, mort, déconnexion) et rend les projectiles du bouclier au monde. */
	static void stopAll(ServerLevel level, ServerPlayer p) {
		removeGigant(p);
		Shield sh = SHIELDS.remove(p.getUUID());
		if (sh != null) {
			dropCaught(sh);
		}
		Gear5.remove(p, Attributes.MOVEMENT_SPEED, SHIELD_SLOW);
		RUNS.remove(p.getUUID());
		Gear5State s = Gear5.state(p);
		if (s.ability() != Gear5Timeline.AB_NONE) {
			Gear5.setState(p, s.withAbility(Gear5Timeline.AB_NONE, 0L, 0));
		}
	}

	static void removeModifiers(ServerPlayer p) {
		removeGigant(p);
		Gear5.remove(p, Attributes.MOVEMENT_SPEED, SHIELD_SLOW);
	}

	private static void removeGigant(ServerPlayer p) {
		Gear5.remove(p, Attributes.SCALE, GIGANT_SCALE);
		Gear5.remove(p, Attributes.ENTITY_INTERACTION_RANGE, GIGANT_REACH);
		Gear5.remove(p, Attributes.BLOCK_INTERACTION_RANGE, GIGANT_BLOCK_REACH);
		Gear5.remove(p, Attributes.STEP_HEIGHT, GIGANT_STEP);
	}

	// ================================================================== combo clic gauche

	private static void combo(ServerLevel level, ServerPlayer p, Entity target) {
		Run run = RUNS.computeIfAbsent(p.getUUID(), id -> new Run());
		long now = level.getGameTime();
		Gear5Config c = Gear5Config.get();
		run.combo = now - run.comboLast <= Gear5Config.ticks(c.comboWindowSeconds) ? (run.combo + 1) % 4 : 0;
		run.comboLast = now;
		Vec3 at = target.position().add(0, target.getBbHeight() * 0.5, 0);
		Gear5.event(level, p, Gear5EventPayload.COMBO, at, run.combo, 0.0F, 0.0F, 0);
		Gear5.sound(level, at, Gear5Sounds.RUBBER_HIT, 0.7F, 1.0F + run.combo * 0.08F);
		if (run.combo == 3) {
			// double coup de poing : onde de choc, le terrain ondule
			Vec3 fwd = p.getLookAngle().multiply(1, 0, 1).normalize();
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(c.comboFinisherRadius))) {
				if (!canTarget(p, e) || e.distanceToSqr(at) > c.comboFinisherRadius * c.comboFinisherRadius) {
					continue;
				}
				e.push(fwd.x * c.comboFinisherKnockback, 0.35, fwd.z * c.comboFinisherKnockback);
				e.needsSync = true;
			}
			Vec3 ground = new Vec3(at.x, target.getY(), at.z);
			Gear5.sound(level, at, Gear5Sounds.DECOMPRESS, 1.2F, 1.2F);
			Gear5.event(level, p, Gear5EventPayload.IMPACT, ground, (float) c.comboFinisherRadius + 1.0F, 0.6F, Gear5EventPayload.IMPACT_COMBO, 0);
		}
	}

	// ================================================================== bouclier de terrain

	/** Clic droit maintenu, main vide, en regardant le sol : la surface se soulève devant le joueur (5 s max). */
	static void shield(ServerLevel level, ServerPlayer p, boolean on) {
		Gear5State s = Gear5.state(p);
		Shield current = SHIELDS.get(p.getUUID());
		if (!on) {
			if (current != null) {
				releaseShield(level, p, current, true);
			}
			return;
		}
		if (current != null || s.phase() != Gear5Timeline.ACTIVE || s.ability() != Gear5Timeline.AB_NONE) {
			return;
		}
		if (!p.getMainHandItem().isEmpty() || p.getXRot() < 15.0F || !p.onGround()) {
			return;
		}
		Gear5Config c = Gear5Config.get();
		Vec3 fwd = Vec3.directionFromRotation(0.0F, p.getYRot());
		Shield sh = new Shield();
		sh.normal = fwd;
		sh.right = new Vec3(-fwd.z, 0, fwd.x);
		sh.anchor = p.position().add(fwd.scale(c.shieldDistance));
		sh.start = level.getGameTime();
		SHIELDS.put(p.getUUID(), sh);
		Gear5.setState(p, s.withAbility(Gear5Timeline.AB_SHIELD, sh.start, Math.round(p.getYRot() * 100.0F)));
		Gear5.modifier(p, Attributes.MOVEMENT_SPEED, SHIELD_SLOW, -0.7, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		Gear5.sound(level, sh.anchor, Gear5Sounds.STRETCH, 1.2F, 0.7F);
		Gear5.event(level, p, Gear5EventPayload.SHIELD, sh.anchor, 1.0F, 0.0F, p.getYRot(), 0);
	}

	private static void tickShield(ServerLevel level, ServerPlayer p, long now) {
		Shield sh = SHIELDS.get(p.getUUID());
		if (sh == null) {
			return;
		}
		Gear5Config c = Gear5Config.get();
		if (now - sh.start >= Gear5Config.ticks(c.shieldSeconds) || !p.getMainHandItem().isEmpty()) {
			releaseShield(level, p, sh, true);
			return;
		}
		double hw = c.shieldWidth * 0.5;
		AABB box = new AABB(sh.anchor, sh.anchor).inflate(hw + 6.0, c.shieldHeight + 6.0, hw + 6.0);
		for (Projectile pr : level.getEntitiesOfClass(Projectile.class, box)) {
			if (sh.caught.containsKey(pr) || pr.getOwner() == p || !pr.isAlive()) {
				continue;
			}
			Vec3 pos = pr.position();
			Vec3 v = pr.getDeltaMovement();
			Vec3 next = pos.add(v);
			double s0 = pos.subtract(sh.anchor).dot(sh.normal);
			double s1 = next.subtract(sh.anchor).dot(sh.normal);
			if (!(s0 >= -0.5 && s1 <= 0.6 && s0 > s1)) {
				continue;   // ne traverse pas la surface en venant de l'extérieur
			}
			double k = Math.max(0.0, Math.min(1.0, (s0 - 0.5) / Math.max(1.0E-4, s0 - s1)));
			Vec3 hit = pos.add(v.scale(k));
			double lateral = hit.subtract(sh.anchor).dot(sh.right);
			double up = hit.y - sh.anchor.y;
			if (Math.abs(lateral) > hw || up < -0.5 || up > c.shieldHeight + 0.5) {
				continue;
			}
			sh.caught.put(pr, new Vec3[] {hit, v, new Vec3(pr.isNoGravity() ? 1 : 0, 0, 0)});
			pr.setNoGravity(true);
			pr.setDeltaMovement(Vec3.ZERO);
			pr.setPos(hit);
			pr.needsSync = true;
			Gear5.event(level, p, Gear5EventPayload.SHIELD_CATCH, hit, 1.0F, 0.0F, 0.0F, 0);
			Gear5.sound(level, hit, Gear5Sounds.RUBBER_HIT, 0.9F, 1.3F);
		}
		Iterator<Map.Entry<Projectile, Vec3[]>> it = sh.caught.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<Projectile, Vec3[]> e = it.next();
			Projectile pr = e.getKey();
			if (!pr.isAlive()) {
				it.remove();
				continue;
			}
			pr.setDeltaMovement(Vec3.ZERO);
			pr.setPos(e.getValue()[0]);
		}
	}

	/** Relâché : le terrain revient, les projectiles arrêtés repartent vers leur origine (le même projectile, jamais une copie). */
	private static void releaseShield(ServerLevel level, ServerPlayer p, Shield sh, boolean sendBack) {
		SHIELDS.remove(p.getUUID());
		Gear5.remove(p, Attributes.MOVEMENT_SPEED, SHIELD_SLOW);
		for (Map.Entry<Projectile, Vec3[]> e : sh.caught.entrySet()) {
			Projectile pr = e.getKey();
			if (!pr.isAlive()) {
				continue;
			}
			Vec3 v = e.getValue()[1];
			pr.setNoGravity(e.getValue()[2].x > 0.5);
			if (sendBack) {
				double speed = Math.max(0.9, v.length()) * 1.15;
				Vec3 dir = v.lengthSqr() < 1.0E-6 ? sh.normal : v.normalize().scale(-1.0);
				pr.setOwner(p);
				pr.setDeltaMovement(dir.scale(speed));
				Gear5.event(level, p, Gear5EventPayload.SHIELD_CATCH, pr.position(), 2.0F, 0.0F, 0.0F, 0);
			}
			pr.needsSync = true;
		}
		sh.caught.clear();
		clearAbility(p, Gear5Timeline.AB_SHIELD);
		Gear5.event(level, p, Gear5EventPayload.SHIELD, sh.anchor, 0.0F, 0.0F, 0.0F, 0);
		Gear5.sound(level, sh.anchor, Gear5Sounds.DECOMPRESS, 1.0F, 1.4F);
	}

	private static void dropCaught(Shield sh) {
		for (Map.Entry<Projectile, Vec3[]> e : sh.caught.entrySet()) {
			if (e.getKey().isAlive()) {
				e.getKey().setNoGravity(e.getValue()[2].x > 0.5);
				e.getKey().needsSync = true;
			}
		}
		sh.caught.clear();
	}

	// ================================================================== dégâts

	/** Résistance (-30 %) du joueur transformé ; dégâts physiques (+60 %) du joueur transformé. */
	public static float modifyDamage(LivingEntity target, ServerLevel level, DamageSource source, float amount) {
		if (amount <= 0.0F || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return amount;
		}
		Gear5Config c = Gear5Config.get();
		if (target instanceof ServerPlayer p && Gear5.active(p)) {
			amount *= (float) (1.0 - c.damageResistance);
		}
		Entity attacker = source.getEntity();
		if (attacker instanceof ServerPlayer ap && attacker != target && source.getDirectEntity() == attacker && Gear5.active(ap)) {
			amount *= (float) (1.0 + c.physicalDamageBonus);
		}
		return amount;
	}

	/** Le corps réagit au coup (côté client) : compression du côté touché, étirement, retour élastique. */
	static void reactToDamage(ServerPlayer p, DamageSource source, float taken) {
		if (!(p.level() instanceof ServerLevel level)) {
			return;
		}
		int kind;
		Vec3 dir;
		Vec3 from = source.getSourcePosition();
		if (source.is(DamageTypeTags.IS_EXPLOSION)) {
			kind = Gear5EventPayload.REACT_EXPLOSION;
			dir = from == null ? Vec3.ZERO : p.position().subtract(from);
		} else if (from != null) {
			kind = Gear5EventPayload.REACT_MELEE;
			dir = p.position().subtract(from);
		} else {
			return;
		}
		dir = dir.lengthSqr() < 1.0E-6 ? Vec3.ZERO : dir.normalize();
		Gear5.send(level, p, null, new Gear5EventPayload(Gear5EventPayload.HIT_REACT, p.getId(), dir.x, dir.y, dir.z, kind,
				Math.min(3.0F, taken / 5.0F + 0.4F), 0.0F, level.getGameTime(), 0), p.position());
		Gear5.sound(level, p.position(), Gear5Sounds.RUBBER_HIT, 0.9F, 0.9F + level.getRandom().nextFloat() * 0.2F);
	}

	// ================================================================== outils

	static boolean canTarget(ServerPlayer owner, LivingEntity e) {
		return e != owner && e.isAlive() && !e.isRemoved() && !e.isSpectator() && !(e instanceof Player pl && pl.isCreative())
				&& !owner.isAlliedTo(e);
	}

	static void hurt(ServerLevel level, ServerPlayer p, LivingEntity e, float dmg) {
		e.setInvulnerableTime(0);
		e.hurtServer(level, p.damageSources().playerAttack(p), dmg);
	}

	private static void blast(ServerLevel level, ServerPlayer p, Vec3 at, double r, double dmg, double kb) {
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(r))) {
			if (!canTarget(p, e)) {
				continue;
			}
			double d = e.position().add(0, e.getBbHeight() * 0.5, 0).distanceTo(at);
			if (d > r) {
				continue;
			}
			double f = 1.0 - 0.55 * d / r;
			hurt(level, p, e, (float) (dmg * f));
			Vec3 dir = e.position().subtract(at);
			dir = dir.lengthSqr() < 1.0E-4 ? new Vec3(0, 1, 0) : dir.normalize();
			e.push(dir.x * kb * f, 0.4 + 0.4 * f, dir.z * kb * f);
			e.needsSync = true;
		}
	}

	private static void cone(ServerLevel level, ServerPlayer p, double range, double degrees, double dmg, double kb) {
		Vec3 eye = p.getEyePosition();
		Vec3 look = p.getLookAngle();
		double cos = Math.cos(Math.toRadians(degrees));
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(range))) {
			if (!canTarget(p, e)) {
				continue;
			}
			Vec3 to = e.position().add(0, e.getBbHeight() * 0.5, 0).subtract(eye);
			double d = to.length();
			if (d > range + e.getBbWidth() || d < 1.0E-3 || to.scale(1.0 / d).dot(look) < cos) {
				continue;
			}
			hurt(level, p, e, (float) dmg);
			e.push(look.x * kb, 0.05 + kb * 0.15, look.z * kb);
			e.needsSync = true;
		}
	}

	/** Point visé (entité ou bloc) jusqu'à range. */
	static Vec3 aim(ServerLevel level, ServerPlayer p, double range) {
		Vec3 eye = p.getEyePosition();
		Vec3 end = eye.add(p.getLookAngle().scale(range));
		BlockHitResult block = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		Vec3 stop = block.getType() == HitResult.Type.MISS ? end : block.getLocation();
		EntityHitResult ent = ProjectileUtil.getEntityHitResult(level, p, eye, stop, p.getBoundingBox().expandTowards(stop.subtract(eye)).inflate(1.5),
				e -> e instanceof LivingEntity le && canTarget(p, le), 0.3F);
		return ent != null ? ent.getLocation() : stop;
	}

	/** Point au sol sous le viseur (le poing du Bajrang Gun tombe sur le sol). */
	private static Vec3 groundTarget(ServerLevel level, ServerPlayer p, double range, double diameter) {
		Vec3 at = aim(level, p, range);
		BlockHitResult down = level.clip(new ClipContext(at.add(0, 0.5, 0), at.add(0, -40, 0), ClipContext.Block.COLLIDER,
				ClipContext.Fluid.ANY, p));
		Vec3 ground = down.getType() == HitResult.Type.MISS ? at : down.getLocation();
		// pas sur soi : au moins un rayon devant
		Vec3 flat = ground.subtract(p.position());
		double min = diameter * 0.5 + 2.0;
		if (flat.horizontalDistance() < min) {
			Vec3 fwd = Vec3.directionFromRotation(0.0F, p.getYRot());
			ground = new Vec3(p.getX() + fwd.x * min, ground.y, p.getZ() + fwd.z * min);
		}
		return ground;
	}
}
