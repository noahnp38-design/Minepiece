package minepiece.noah.ability.ishi;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.ability.zushi.ZushiDisplay;
import minepiece.noah.ability.zushi.ZushiFx;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.haki.HakiData;
import minepiece.noah.particle.ModParticles;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * N — Mains de pierre. Le joueur tend les deux bras vers sa cible : le sol se fissure sous elle, puis deux mains de pierre
 * géantes SORTENT du terrain de part et d'autre (modèles 3D, roche de la zone), se referment sur elle et la soulèvent.
 * La cible est immobilisée et écrasée par à-coups, puis les mains se claquent l'une contre l'autre (gros dégâts) avant
 * de s'émietter et de retourner dans le sol.
 * - il faut de la roche sous la cible (comme les autres pouvoirs du fruit) ;
 * - toutes les créatures prises entre les mains sont tenues (une seule en général, plusieurs en Titan) ;
 * - Haki de l'Armement : une cible qui le possède brise les mains à mi-parcours ; celui du lanceur renforce l'écrasement ;
 * - version Titan : mains colossales qui saisissent tout un groupe.
 */
public final class StoneHands {
	/** Montée des mains (tick du lancer où elles sortent du sol). */
	static final int RISE_AT = 10;
	/** Les mains se referment. */
	static final int CLOSE_AT = 16;
	/** Prise : les créatures entre les mains sont saisies. */
	static final int GRAB_AT = 19;
	/** Durée de la retombée finale (les mains s'émiettent et redescendent). */
	static final int SINK_TICKS = 16;

	private static final Map<UUID, Cast> CASTS = new HashMap<>();

	private StoneHands() {}

	private static final class Hand {
		final float yaw;
		final Vec3 dir;   // direction horizontale main -> centre
		ZushiDisplay d;

		Hand(Vec3 dir) {
			this.dir = dir;
			this.yaw = (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
		}
	}

	private static final class Cast {
		final ServerPlayer owner;
		final ServerLevel level;
		final Vec3 center;   // sol (dessus du bloc de surface) sous la cible
		final boolean titan;
		final double s;      // échelle des mains
		final int mat;
		final BlockState ground;
		final Hand[] hands = new Hand[2];
		final List<LivingEntity> held = new ArrayList<>();
		final int holdEnd;
		int age;

		Cast(ServerPlayer owner, ServerLevel level, Vec3 center, boolean titan, int mat, BlockState ground) {
			IshiConfig cfg = IshiConfig.get();
			this.owner = owner;
			this.level = level;
			this.center = center;
			this.titan = titan;
			this.s = titan ? cfg.titanHandsScale : cfg.handsScale;
			this.mat = mat;
			this.ground = ground;
			this.holdEnd = GRAB_AT + cfg.handsHoldTicks;
			Vec3 fwd = center.subtract(owner.position()).multiply(1, 0, 1);
			fwd = fwd.lengthSqr() < 1.0E-3 ? owner.getLookAngle().multiply(1, 0, 1).normalize() : fwd.normalize();
			Vec3 side = new Vec3(-fwd.z, 0, fwd.x);
			hands[0] = new Hand(side);              // main à gauche de la cible, paume vers elle
			hands[1] = new Hand(side.scale(-1));    // main à droite
		}

		/** Position du modèle d'une main : "open" = écart au centre (blocs, à l'échelle 1), lift = hauteur sortie (0..1). */
		Vec3 handPos(Hand h, double open, double lift) {
			double up = 1.075 * s;
			double buried = -1.15 * s;
			return center.subtract(h.dir.scale(open * s)).add(0, buried + (up - buried) * lift, 0);
		}

		Vec3 holdPoint() {
			return center.add(0, 0.35 * s, 0);
		}

		boolean inHold() {
			return age >= GRAB_AT && age < holdEnd;
		}
	}

	// ------------------------------------------------------------------ lancer

	static boolean cast(ServerPlayer p, ServerLevel level, boolean titan) {
		if (CASTS.containsKey(p.getUUID())) {
			return false;
		}
		IshiConfig cfg = IshiConfig.get();
		double range = titan ? cfg.titanHandsRange : cfg.handsRange;
		Vec3 eye = p.getEyePosition();
		Vec3 look = p.getLookAngle();
		Vec3 end = eye.add(look.scale(range));
		BlockHitResult hit = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		double blockDist = hit.getType() == HitResult.Type.BLOCK ? hit.getLocation().distanceTo(eye) : range;
		LivingEntity target = aim(p, level, eye, look, blockDist, titan ? 3.0 : 1.0);
		Vec3 point;
		if (target != null) {
			point = target.position();
		} else if (hit.getType() == HitResult.Type.BLOCK) {
			point = hit.getLocation();
		} else if (titan) {
			point = new Vec3(end.x, IshiFx.surface(level, (int) Math.floor(end.x), (int) Math.floor(end.z)) + 1, end.z);
		} else {
			p.sendSystemMessage(Component.literal("§7Vise une cible ou le sol."), true);
			return false;
		}
		int x = (int) Math.floor(point.x);
		int z = (int) Math.floor(point.z);
		int y = IshiFx.surface(level, x, z);
		if (point.y - (y + 1) > (titan ? 14 : 5)) {
			p.sendSystemMessage(Component.literal("§7Ta cible est trop haut au-dessus du sol."), true);
			return false;
		}
		BlockState rock = IshiFx.rockBelow(level, x, y, z, cfg.stoneSearchDepth + (titan ? 6 : 0));
		if (rock == null) {
			p.sendSystemMessage(Component.literal("§7Aucune roche sous cette zone : impossible d'y façonner des mains."), true);
			return false;
		}
		Cast c = new Cast(p, level, new Vec3(point.x, y + 1, point.z), titan, IshiFx.material(rock), level.getBlockState(new BlockPos(x, y, z)));
		CASTS.put(p.getUUID(), c);
		p.setAttached(ModAttachments.ISHI_ACTION, IshiAnim.action(level.getGameTime(), c.mat, IshiAnim.HANDS));
		IshiFx.sound(level, p.position(), SoundEvents.STONE_PLACE, 1.0F, 0.5F);
		if (target != null) {
			// la cible sent le sol trembler : brièvement ralentie avant la sortie des mains
			target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, RISE_AT + 6, 2, false, false));
		}
		return true;
	}

	/** Créature la plus proche le long du regard (avant le premier bloc), avec une tolérance latérale. */
	private static LivingEntity aim(ServerPlayer p, ServerLevel level, Vec3 eye, Vec3 look, double maxDist, double tolerance) {
		AABB box = new AABB(eye, eye.add(look.scale(maxDist))).inflate(tolerance + 1.0);
		LivingEntity best = null;
		double bestT = Double.MAX_VALUE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive() && !e.isSpectator() && e != p)) {
			Vec3 c = e.position().add(0, e.getBbHeight() * 0.5, 0);
			double t = c.subtract(eye).dot(look);
			if (t < 0 || t > maxDist + 1.0) {
				continue;
			}
			double off = c.distanceTo(eye.add(look.scale(t)));
			if (off > tolerance + e.getBbWidth() * 0.5 + e.getBbHeight() * 0.3) {
				continue;
			}
			if (t < bestT) {
				bestT = t;
				best = e;
			}
		}
		return best;
	}

	// ------------------------------------------------------------------ tick

	static void tick(MinecraftServer server) {
		for (Iterator<Cast> it = CASTS.values().iterator(); it.hasNext();) {
			Cast c = it.next();
			c.age++;
			if ((!c.owner.isAlive() || c.owner.isRemoved() || c.owner.level() != c.level) && c.age < c.holdEnd) {
				// le lanceur n'est plus là : les mains s'émiettent tout de suite
				release(c, false);
				cleanup(c);
				it.remove();
				continue;
			}
			if (!step(c)) {
				cleanup(c);
				clearPose(c);
				it.remove();
			}
		}
	}

	private static boolean step(Cast c) {
		ServerLevel level = c.level;
		RandomSource r = level.getRandom();
		IshiConfig cfg = IshiConfig.get();
		int a = c.age;
		double s = c.s;
		if (a < RISE_AT) {
			// le sol tremble et se fissure sous la cible, aux deux points de sortie
			if (a == 1) {
				IshiFx.crackDisc(level, c.center, 1.2 + s, (int) (8 + s * 3), RISE_AT + 2);
			}
			for (Hand h : c.hands) {
				Vec3 g = c.center.subtract(h.dir.scale(1.7 * s)).add(0, 0.1, 0);
				ZushiFx.send(level, ModParticles.STONE_DUST, g.x, g.y, g.z, 2, 0.4 * s, 0.05, 0.4 * s, 0.01);
				ZushiFx.send(level, ModParticles.STONE_FRAGMENT, g.x, g.y + 0.1, g.z, 1, 0.3 * s, 0.1, 0.3 * s, 0.12);
			}
			if (a % 4 == 0) {
				IshiFx.sound(level, c.center, SoundEvents.WARDEN_DIG, c.titan ? 3.0F : 1.3F, 0.6F + r.nextFloat() * 0.2F);
				ZushiFx.shake(level, c.center, c.titan ? 60 : 16, c.titan ? 2 : 1, 5);
			}
			return true;
		}
		if (a == RISE_AT) {
			// les mains apparaissent enterrées sous les fissures puis surgissent (interpolation des déplacements)
			String model = "ishi_hand_" + IshiAnim.MATS[Math.max(0, Math.min(5, c.mat))];
			for (Hand h : c.hands) {
				h.d = ZushiDisplay.create(level, model, c.handPos(h, 1.7, 0.0), h.yaw, 0.0F, s, 0.0, 5, c.titan ? 8.0F : 3.0F, false);
				Vec3 g = c.center.subtract(h.dir.scale(1.7 * s));
				IshiFx.burst(level, g.add(0, 0.4, 0), c.ground, 0.4 + s * 0.35, (int) (10 + s * 4), c.titan);
				IshiFx.throwGround(level, c.owner, g, 0.8 + s * 0.5, c.titan ? 5 : 2, 0.7 + s * 0.2, c.mat);
				IshiFx.crater(level, c.owner, g.add(0, -0.5, 0), cfg.handsCrater * (c.titan ? 2.5 : 1.0));
			}
			return true;
		}
		if (a == RISE_AT + 1) {
			for (Hand h : c.hands) {
				h.d.move(c.handPos(h, 1.7, 1.0), h.yaw, 0.0F);
			}
			IshiFx.sound(level, c.center, SoundEvents.DRIPSTONE_BLOCK_BREAK, c.titan ? 4.0F : 1.8F, 0.45F);
			IshiFx.sound(level, c.center, SoundEvents.STONE_BREAK, c.titan ? 4.0F : 1.8F, 0.5F);
			ZushiFx.shake(level, c.center, c.titan ? 60 : 18, c.titan ? 3 : 2, 6);
			return true;
		}
		if (a == CLOSE_AT) {
			// les mains se referment de part et d'autre de la cible
			for (Hand h : c.hands) {
				h.d.move(c.handPos(h, 0.6, 1.0).add(0, 0.25 * s, 0), h.yaw, 0.0F);
			}
			IshiFx.sound(level, c.center, SoundEvents.DEEPSLATE_PLACE, c.titan ? 4.0F : 2.0F, 0.5F);
			return true;
		}
		if (a == GRAB_AT) {
			grab(c);
			IshiFx.sound(level, c.center, SoundEvents.ANVIL_LAND, c.titan ? 2.0F : 0.8F, 0.4F);
			IshiFx.burst(level, c.holdPoint().add(0, 0.5 * s, 0), IshiFx.materialBlock(c.mat), 0.3 + 0.3 * s, (int) (6 + 3 * s), c.titan);
			if (c.held.isEmpty()) {
				c.owner.sendSystemMessage(Component.literal("§7Les mains de pierre se referment dans le vide."), true);
			}
		}
		if (c.inHold()) {
			hold(c, cfg, r);
			return true;
		}
		if (a == c.holdEnd) {
			crush(c, cfg);
			return true;
		}
		int k = a - c.holdEnd;
		if (k > 4 && k <= 4 + SINK_TICKS) {
			// les mains s'émiettent et redescendent dans le sol
			double e = (k - 4) / (double) SINK_TICKS;
			for (Hand h : c.hands) {
				if (h.d != null) {
					h.d.move(c.handPos(h, 0.45 + 0.6 * e, 1.0 - e * e), h.yaw, 0.0F);
				}
				if (k % 2 == 0) {
					Vec3 at = c.center.subtract(h.dir.scale(0.6 * s)).add(0, (1.0 - e) * 1.6 * s, 0);
					IshiFx.burst(level, at, IshiFx.materialBlock(c.mat), 0.3 + 0.3 * s, (int) (4 + 2 * s), c.titan);
				}
			}
			if (k % 6 == 0) {
				IshiFx.sound(level, c.center, SoundEvents.GRAVEL_BREAK, c.titan ? 3.0F : 1.2F, 0.5F);
			}
			return k < 4 + SINK_TICKS;
		}
		return a < c.holdEnd + 4 + SINK_TICKS;
	}

	/** Saisit toutes les créatures entre les deux mains (le lanceur excepté). */
	private static void grab(Cast c) {
		double r = IshiConfig.get().handsGrabRadius * c.s / 1.6;
		AABB box = new AABB(c.center, c.center).inflate(r, 0.5, r).expandTowards(0, 2.2 * c.s, 0);
		for (LivingEntity e : c.level.getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive() && !e.isSpectator() && e != c.owner)) {
			if (e.getBbHeight() > 2.4 * c.s) {
				continue;   // bien trop grand pour être saisi
			}
			if (taken(e)) {
				continue;   // déjà tenu par d'autres mains
			}
			c.held.add(e);
		}
	}

	private static boolean taken(LivingEntity e) {
		for (Cast o : CASTS.values()) {
			if (o.held.contains(e)) {
				return true;
			}
		}
		return false;
	}

	private static void hold(Cast c, IshiConfig cfg, RandomSource r) {
		ServerLevel level = c.level;
		int t = c.age - GRAB_AT;
		Vec3 at = c.holdPoint();
		int escape = cfg.handsHoldTicks / 2;
		for (Iterator<LivingEntity> it = c.held.iterator(); it.hasNext();) {
			LivingEntity e = it.next();
			if (!e.isAlive() || e.isRemoved() || e.level() != level) {
				it.remove();
				continue;
			}
			// Haki de l'Armement : la cible brise la prise à mi-parcours
			if (cfg.handsHakiEscape && t == escape && HakiData.has(e, HakiData.F_ARM)) {
				it.remove();
				IshiFx.burst(level, e.position().add(0, e.getBbHeight() * 0.5, 0), IshiFx.materialBlock(c.mat), 0.6 + 0.3 * c.s, 20, c.titan);
				IshiFx.sound(level, e.position(), SoundEvents.DEEPSLATE_BREAK, 2.0F, 0.6F);
				e.setDeltaMovement(0, 0.6, 0);
				e.needsSync = true;
				if (e instanceof ServerPlayer sp) {
					sp.sendSystemMessage(Component.literal("§8Ton Haki de l'Armement brise les mains de pierre !"), true);
				}
				continue;
			}
			// immobilisée entre les mains, un peu au-dessus du sol (petit tremblement pendant les écrasements)
			double jitter = (t % 12) < 3 ? (r.nextDouble() - 0.5) * 0.06 : 0.0;
			e.teleportTo(at.x + jitter, at.y, at.z + jitter);
			e.setDeltaMovement(Vec3.ZERO);
			e.fallDistance = 0.0F;
			e.needsSync = true;
		}
		if (t > 0 && t % 12 == 0) {
			// écrasement par à-coups : les mains serrent puis relâchent légèrement
			for (Hand h : c.hands) {
				h.d.move(c.handPos(h, 0.45, 1.0).add(0, 0.25 * c.s, 0), h.yaw, 0.0F);
			}
			double dmg = (c.titan ? cfg.titanHandsSqueezeDamage : cfg.handsSqueezeDamage);
			for (LivingEntity e : c.held) {
				hurt(c, e, dmg);
				IshiFx.burst(level, e.position().add(0, e.getBbHeight() * 0.5, 0), IshiFx.materialBlock(c.mat), 0.3 + 0.2 * c.s, 8, c.titan);
			}
			IshiFx.sound(level, at, SoundEvents.STONE_BREAK, c.titan ? 3.0F : 1.4F, 0.4F);
			IshiFx.sound(level, at, SoundEvents.BASALT_BREAK, c.titan ? 3.0F : 1.2F, 0.5F);
			ZushiFx.shake(level, at, c.titan ? 40 : 10, 1, 4);
		} else if (t > 0 && t % 12 == 3) {
			for (Hand h : c.hands) {
				h.d.move(c.handPos(h, 0.6, 1.0).add(0, 0.25 * c.s, 0), h.yaw, 0.0F);
			}
		}
		if (t % 4 == 0) {
			ZushiFx.send(level, ModParticles.STONE_DUST, at.x, at.y + 0.6 * c.s, at.z, 2, 0.4 * c.s, 0.3 * c.s, 0.4 * c.s, 0.01);
		}
	}

	/** Claquement final : les mains se referment complètement, gros dégâts, puis tout le monde est relâché. */
	private static void crush(Cast c, IshiConfig cfg) {
		ServerLevel level = c.level;
		Vec3 at = c.holdPoint();
		for (Hand h : c.hands) {
			if (h.d != null) {
				h.d.move(c.handPos(h, 0.32, 1.0).add(0, 0.2 * c.s, 0), h.yaw, 0.0F);
			}
		}
		double dmg = c.titan ? cfg.titanHandsCrushDamage : cfg.handsCrushDamage;
		for (LivingEntity e : c.held) {
			hurt(c, e, dmg);
		}
		release(c, true);
		IshiFx.burst(level, at.add(0, 0.6 * c.s, 0), IshiFx.materialBlock(c.mat), 0.6 + 0.5 * c.s, (int) (20 + 6 * c.s), true);
		IshiFx.shockwave(level, c.center, 2.0 + 1.5 * c.s, 10);
		ZushiFx.shake(level, at, c.titan ? 80 : 22, c.titan ? 4 : 3, 8);
		IshiFx.sound(level, at, SoundEvents.GENERIC_EXPLODE.value(), c.titan ? 4.0F : 1.6F, 0.6F);
		IshiFx.sound(level, at, SoundEvents.DEEPSLATE_BREAK, c.titan ? 4.0F : 2.0F, 0.4F);
		clearPose(c);
	}

	private static void hurt(Cast c, LivingEntity e, double base) {
		float dmg = (float) (base * IshiConfig.get().damageMultiplier);
		if (HakiData.has(c.owner, HakiData.F_ARM)) {
			dmg *= 1.15F;   // la pierre recouverte de Haki écrase plus fort
		}
		DamageSource src = c.level.damageSources().playerAttack(c.owner);
		e.setInvulnerableTime(0);
		e.damageCooldownTime = 0;
		e.hurtServer(c.level, src, dmg);
		e.setDeltaMovement(Vec3.ZERO);
	}

	/** Relâche les créatures tenues (petite projection vers le haut si "toss"). */
	private static void release(Cast c, boolean toss) {
		for (LivingEntity e : c.held) {
			if (e.isAlive()) {
				e.setDeltaMovement(toss ? new Vec3(0, 0.55, 0) : Vec3.ZERO);
				e.fallDistance = 0.0F;
				e.needsSync = true;
			}
		}
		c.held.clear();
	}

	private static void clearPose(Cast c) {
		Long a = c.owner.getAttached(ModAttachments.ISHI_ACTION);
		if (a != null && IshiAnim.kind(a) == IshiAnim.HANDS) {
			c.owner.removeAttached(ModAttachments.ISHI_ACTION);
		}
	}

	private static void cleanup(Cast c) {
		for (Hand h : c.hands) {
			if (h != null && h.d != null) {
				h.d.remove();
				h.d = null;
			}
		}
	}

	static void forget(UUID id) {
		Cast c = CASTS.remove(id);
		if (c != null) {
			release(c, false);
			cleanup(c);
		}
	}

	static void cleanupAll() {
		for (Cast c : CASTS.values()) {
			release(c, false);
			cleanup(c);
		}
		CASTS.clear();
	}
}
