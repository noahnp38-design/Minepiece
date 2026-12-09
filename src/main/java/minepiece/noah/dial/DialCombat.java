package minepiece.noah.dial;

import java.util.ArrayList;
import java.util.List;
import minepiece.noah.MinePiece;
import minepiece.noah.ability.DemonCurse;
import minepiece.noah.ability.LogiaProtection;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.haki.HakiData;
import minepiece.noah.world.SkyIslands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Outils de combat communs aux Dials (côté serveur) :
 *  - point d'émission : l'ouverture de la coquille, dans la main qui tient le Dial (jamais le centre du joueur) ;
 *  - cibles dans un cône, AVEC ligne de vue depuis l'ouverture (aucun dégât à travers un mur) ;
 *  - dégâts des Dials (types minepiece:dial_*) : jamais absorbables par un autre Dial (pas de boucle Impact / Reject),
 *    et les Dials « physiques » (Impact, Reject, Axe) traversent un Logia sans le toucher, sauf Haki de l'Armement ;
 *  - zones du ciel (Milky Dial).
 */
public final class DialCombat {
	private DialCombat() {}

	public static final ResourceKey<DamageType> IMPACT = key("dial_impact");
	public static final ResourceKey<DamageType> REJECT = key("dial_reject");
	public static final ResourceKey<DamageType> RECOIL = key("dial_recoil");
	public static final ResourceKey<DamageType> SLASH = key("dial_slash");
	public static final ResourceKey<DamageType> FLAME = key("dial_flame");

	/** Dégâts venus d'un Dial : aucun Dial ne peut les absorber (data/minepiece/tags/damage_type/dial_attacks.json). */
	public static final TagKey<DamageType> DIAL_ATTACKS = TagKey.create(Registries.DAMAGE_TYPE, MinePiece.id("dial_attacks"));

	private static ResourceKey<DamageType> key(String name) {
		return ResourceKey.create(Registries.DAMAGE_TYPE, MinePiece.id(name));
	}

	public static DamageSource source(Level level, ResourceKey<DamageType> type, Entity direct, Entity causing) {
		return new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(type), direct, causing);
	}

	// ------------------------------------------------------------------ positions

	/** Bras qui tient le Dial : la main d'où il vient (emplacement de Dial : la main principale). */
	public static HumanoidArm arm(Player p, DialSource src) {
		HumanoidArm main = p.getMainArm();
		return src == DialSource.OFF_HAND ? main.getOpposite() : main;
	}

	/** Ouverture de la coquille : devant l'épaule du bras qui tient le Dial, bras tendu vers le regard. */
	public static Vec3 emission(Player p, DialSource src) {
		Vec3 look = p.getLookAngle();
		Vec3 eye = p.getEyePosition();
		float yaw = p.getYRot() * Mth.DEG_TO_RAD;
		Vec3 right = new Vec3(-Mth.cos(yaw), 0, -Mth.sin(yaw));
		double side = arm(p, src) == HumanoidArm.RIGHT ? 0.36 : -0.36;
		return eye.add(look.scale(0.75)).add(right.scale(side)).add(0, -0.32, 0);
	}

	// ------------------------------------------------------------------ cibles

	/** Créatures vivantes dans le cône (portée, demi-angle en degrés), visibles depuis « from ». */
	public static List<LivingEntity> cone(ServerLevel level, Player p, Vec3 from, Vec3 dir, double range, double halfAngle) {
		List<LivingEntity> out = new ArrayList<>();
		double cos = Math.cos(Math.toRadians(halfAngle));
		Vec3 d = dir.normalize();
		AABB box = new AABB(from, from).inflate(range + 1.0);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> e != p && e.isAlive() && !e.isSpectator())) {
			Vec3 c = e.getBoundingBox().getCenter();
			// point du corps le plus proche de l'axe du cône (un grand monstre est touché même si son centre est loin)
			Vec3 to = c.subtract(from);
			double dist = Math.max(0.0, to.length() - e.getBbWidth() * 0.5);
			if (dist > range) {
				continue;
			}
			if (to.lengthSqr() > 1.0E-4 && to.normalize().dot(d) < cos && dist > 0.8) {
				continue;
			}
			if (!visible(level, from, e)) {
				continue;
			}
			out.add(e);
		}
		return out;
	}

	/** Ligne de vue depuis « from » vers le haut, le milieu ou le bas du corps (pas de dégâts à travers un mur). */
	public static boolean visible(Level level, Vec3 from, Entity e) {
		AABB b = e.getBoundingBox();
		double[] ys = {b.minY + b.getYsize() * 0.85, b.minY + b.getYsize() * 0.5, b.minY + 0.15};
		for (double y : ys) {
			Vec3 to = new Vec3(b.getCenter().x, y, b.getCenter().z);
			HitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e));
			if (hit.getType() == HitResult.Type.MISS) {
				return true;
			}
		}
		return false;
	}

	// ------------------------------------------------------------------ dégâts

	/**
	 * Inflige des dégâts de Dial. physical : coup physique (Impact, Reject, Axe) : un Logia n'est pas touché (le coup
	 * le traverse, son élément le montre), sauf si l'attaquant a le Haki de l'Armement. multiHit : ignore le temps
	 * d'invulnérabilité (jet de flammes : plusieurs petites touches).
	 */
	public static boolean hurt(ServerLevel level, LivingEntity target, DamageSource src, float amount, Player attacker, boolean physical,
			boolean multiHit) {
		if (amount <= 0.0F) {
			return false;
		}
		if (physical && logiaDodges(target, attacker)) {
			if (target instanceof ServerPlayer sp) {
				Vec3 from = attacker.getEyePosition();
				Vec3 at = target.getBoundingBox().getCenter();
				LogiaProtection.passThrough(sp, at, at.subtract(from).normalize());
			}
			return false;
		}
		if (multiHit) {
			target.setInvulnerableTime(0);
			target.damageCooldownTime = 0;
		}
		return target.hurtServer(level, src, amount);
	}

	/** Un Logia (fruit non scellé) n'est pas touché par un coup physique sans Haki de l'Armement. */
	public static boolean logiaDodges(LivingEntity target, Player attacker) {
		if (!(target instanceof ServerPlayer sp)) {
			return false;
		}
		DevilFruit fruit = sp.getAttached(ModAttachments.FRUIT);
		if (fruit == null || !fruit.isLogia() || DemonCurse.isSuppressed(sp)) {
			return false;
		}
		return !(attacker instanceof ServerPlayer ap && HakiData.has(ap, HakiData.F_ARM));
	}

	/** Pousse une créature (vitesse ajoutée) ; un joueur reçoit tout de suite sa nouvelle vitesse. */
	public static void push(LivingEntity e, Vec3 v) {
		double resist = 1.0 - Mth.clamp(e.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE), 0.0, 1.0);
		if (resist <= 0.0) {
			return;
		}
		e.setDeltaMovement(e.getDeltaMovement().add(v.scale(resist)));
		e.needsSync = true;
		if (e instanceof ServerPlayer sp) {
			sp.connection.send(new ClientboundSetEntityMotionPacket(sp));
		}
	}

	/** Donne une vitesse à un joueur (déplacement contrôlé par le serveur, jamais de téléportation). */
	public static void setVelocity(ServerPlayer p, Vec3 v) {
		p.setDeltaMovement(v);
		p.needsSync = true;
		p.connection.send(new ClientboundSetEntityMotionPacket(p));
	}

	// ------------------------------------------------------------------ ciel

	/**
	 * Zone du ciel compatible avec le Milky Dial : au-dessus de Y=95 (les nuages porteurs de Skypiea), ou au-dessus d'une
	 * île céleste, ou partout si l'option milkyAnywhere est activée (config/minepiece-dials.json).
	 */
	public static boolean skyZone(ServerLevel level, BlockPos pos) {
		return DialConfig.get().milkyAnywhere || inSky(level, pos);
	}

	/** Dans le ciel : au-dessus de Y=95 dans l'Overworld, ou au-dessus d'une île céleste. */
	public static boolean inSky(ServerLevel level, BlockPos pos) {
		if (level.dimension() != Level.OVERWORLD) {
			return false;
		}
		if (pos.getY() >= DialRules.MILKY_SKY_Y) {
			return true;
		}
		try {
			return SkyIslands.islandAt(level.getSeed(), pos.getX(), pos.getZ(), level.getChunkSource().getGenerator(), level,
					level.getChunkSource().randomState()) != null;
		} catch (RuntimeException e) {
			return false;
		}
	}
}
