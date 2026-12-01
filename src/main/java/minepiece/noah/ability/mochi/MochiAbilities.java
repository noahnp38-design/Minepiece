package minepiece.noah.ability.mochi;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.MinePiece;
import minepiece.noah.ability.DemonCurse;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.haki.HakiData;
import minepiece.noah.network.MochiFxPayload;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Mochi Mochi no Mi (Charlotte Katakuri) — Paramécia spécial qui se comporte comme un Logia : point d'entrée.
 *  Z  Poing de Mochi     : le mochi enveloppe le bras, forme un poing géant qui part en bras élastique et percute
 *                          ({@link MochiPunch}) ;
 *  X  Rivière de Mochi   : le mochi coule au sol et avance en rivière épaisse, des bras en sortent, saisissent les
 *                          ennemis puis une masse les projette ({@link MochiRiver}) ;
 *  C  Fusillade de Mochi : anneaux de mochi d'où jaillit une rafale de poings, puis un poing géant final
 *                          ({@link MochiFusillade}) ;
 *  V  Buzz Cut Mochi     : le bras part comme un coup de poing, colle à l'ennemi et gonfle en masse hérissée, le fait
 *                          tourner trois fois à plat (déplacement réel, les blocs touchés sont détruits), monte à la
 *                          verticale puis l'écrase au fond d'un cratère ({@link MochiBuzzCut}).
 * Haki de l'Armement : bonus de dégâts vérifié ici sur l'état réel (HakiData), le client recouvre les parties
 * offensives de noir (client/mochi). Passif : corps de mochi — les coups sans Haki passent par un trou qui s'ouvre là où
 * ils touchent le corps (tête, torse, bras, jambes) ; la peau du joueur reste, seul le bord du trou devient du mochi ({@link #hole},
 * LogiaProtection). Le mochi colle : ralentit ou immobilise ({@link MochiSticky}).
 */
public final class MochiAbilities {
	/** Durée d'un trou dans le corps (s'ouvre, reste ouvert, se referme), en ticks. */
	public static final int HOLE_TICKS = 16;
	/** Parties du corps qu'un coup peut trouer (le trou traverse la partie de l'avant vers l'arrière). */
	public static final int PART_HEAD = 0, PART_BODY = 1, PART_RIGHT_ARM = 2, PART_LEFT_ARM = 3, PART_RIGHT_LEG = 4, PART_LEFT_LEG = 5;
	/**
	 * Par partie : demi-largeur et demi-hauteur de la face avant (pixels du modèle, bras larges), rayon maximal d'un trou,
	 * écart maximal du trou au centre de la face (horizontal, vertical).
	 */
	private static final float[][] PARTS = {
			{4, 4, 2.2F, 2.2F, 1.7F},    // tête 8 x 8
			{4, 6, 2.4F, 2.2F, 3.7F},    // torse 8 x 12
			{2, 6, 1.35F, 0, 4.0F},      // bras droit 4 x 12
			{2, 6, 1.35F, 0, 4.0F},      // bras gauche
			{2, 6, 1.4F, 0, 4.0F},       // jambe droite 4 x 12
			{2, 6, 1.4F, 0, 4.0F}};      // jambe gauche
	/** Rayon maximal d'un trou dans une partie. */
	public static float holeMaxR(int part) {
		return PARTS[Mth.clamp(part, 0, PARTS.length - 1)][2];
	}
	/** Trous ouverts en même temps au plus (une rafale de coups à des endroits différents du corps). */
	public static final int MAX_HOLES = 6;
	/** Distance d'envoi des effets aux joueurs. */
	private static final double FX_RANGE = 112.0;
	/** Bonus de puissance par niveau du joueur, et plafond. */
	private static final double POWER_PER_LEVEL = 0.02, MAX_POWER_BONUS = 1.0;
	/** Haki de l'Armement actif : dégâts x 1,25. */
	private static final double HAKI_MULTIPLIER = 1.25;
	/** Modificateur de vitesse qui plante le lanceur au sol (le client ne change pas son champ de vision pour autant). */
	public static final Identifier ANCHOR_ID = MinePiece.id("mochi_anchor");
	private static final Identifier ANCHOR_JUMP_ID = MinePiece.id("mochi_anchor_jump");

	private static int nextId = 1;
	private static final Map<UUID, Long> LAST_HOLE = new HashMap<>();

	private MochiAbilities() {}

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(MochiFxPayload.TYPE, MochiFxPayload.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!server.tickRateManager().runsNormally()) {
				return;   // /tick freeze : les techniques se figent avec le monde
			}
			MochiPunch.tick();
			MochiRiver.tick();
			MochiBuzzCut.tick();
			MochiFusillade.tick();
			MochiSticky.tick();
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> cleanupAll());
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> forget(newPlayer));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer p) {
				forget(p);
			}
			MochiSticky.release(entity);
		});
	}

	/** Touche pressée (slot 0..3 : Z X C V). La recharge est lancée par FruitAbilities si la technique part. */
	public static boolean cast(ServerPlayer player, ServerLevel level, int slot) {
		return switch (slot) {
			case 0 -> MochiPunch.cast(player, level);
			case 1 -> MochiRiver.cast(player, level);
			case 2 -> MochiFusillade.cast(player, level);
			case 3 -> MochiBuzzCut.cast(player, level);
			default -> false;
		};
	}

	// ------------------------------------------------------------------ passif : le trou dans le corps

	/**
	 * Un coup ou un projectile traverse le corps (protection Logia, voir LogiaProtection.passThrough) : un trou s'ouvre
	 * là où il touche — tête, torse, bras ou jambe — (la peau reste, le bord du trou devient du mochi qui s'étire), puis il
	 * se referme. Plusieurs coups à des endroits différents ouvrent plusieurs trous ; une rafale au même endroit garde le
	 * même trou ouvert.
	 */
	public static void hole(ServerPlayer p, Vec3 at, Vec3 dir) {
		if (!(p.level() instanceof ServerLevel level)) {
			return;
		}
		long now = level.getGameTime();
		// point touché, dans le repère du modèle (pixels) : bx de la droite du joueur (-) vers sa gauche (+), by depuis les
		// pieds (jambes 0..12, torse et bras 12..24, tête 24..32) ; puis partie touchée et écart au centre de sa face avant
		// (dx vers la gauche du joueur, dy vers le bas)
		double scale = Math.max(0.1, p.getScale());
		Vec3 fwd = MochiTimes.forward(p.yBodyRot);
		Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
		Vec3 rel = at.subtract(p.position());
		float bx = (float) (-16.0 * rel.dot(right) / scale), by = (float) (16.0 * rel.y / scale);
		int part;
		float dx, dy;
		if (by >= 24.0F) {
			part = PART_HEAD;
			dx = bx;
			dy = 28.0F - by;
		} else if (by >= 12.0F) {
			part = bx < -4.2F ? PART_RIGHT_ARM : bx > 4.2F ? PART_LEFT_ARM : PART_BODY;
			dx = bx;
			dy = 18.0F - by;
		} else {
			part = bx < 0 ? PART_RIGHT_LEG : PART_LEFT_LEG;
			dx = bx;
			dy = 6.0F - by;
		}
		float[] pp = PARTS[part];
		dx = Mth.clamp(dx, -pp[3], pp[3]);   // bras et jambes : trou au milieu de la largeur
		dy = Mth.clamp(dy, -pp[4], pp[4]);
		float r = Math.min(pp[2], Math.min(pp[0] - Math.abs(dx) - 0.5F, pp[1] - Math.abs(dy) - 0.45F));
		java.util.List<Long> open = new java.util.ArrayList<>();
		java.util.List<Long> cur = p.getAttached(ModAttachments.MOCHI_HOLE);
		boolean fresh = true;
		if (cur != null) {
			for (long h : cur) {
				long age = now - holeTime(h);
				if (age < 0 || age >= HOLE_TICKS) {
					continue;
				}
				float ex = holeX(h) - dx, ey = holeY(h) - dy, rr = holeR(h) + r;
				if (fresh && holePart(h) == part && ex * ex + ey * ey < rr * rr) {
					// même endroit qu'un trou encore ouvert (rafale) : il reste ouvert, sans se rouvrir depuis zéro
					fresh = false;
					h = packHole(age < 3 ? holeTime(h) : now - 3, part, holeX(h), holeY(h), holeR(h));
				}
				open.add(h);
			}
		}
		if (fresh) {
			open.add(packHole(now, part, dx, dy, r));
			while (open.size() > MAX_HOLES) {
				open.remove(0);   // le plus ancien
			}
			Long last = LAST_HOLE.get(p.getUUID());
			if (last == null || now - last > 3) {
				LAST_HOLE.put(p.getUUID(), now);
				sound(level, at, SoundEvents.SLIME_SQUISH, 0.8F, 0.7F);
			}
		}
		p.setAttached(ModAttachments.MOCHI_HOLE, java.util.List.copyOf(open));
		// quelques gouttes seulement (le trou est le vrai effet, comme dans l'anime)
		send(level, MochiFxPayload.SPLAT, 0, at.add(dir.scale(0.25)), dir, 0.4, 0, p.getId(), -1, 10);
	}

	/**
	 * Un trou codé sur un long : temps de jeu (40 bits), écart au centre de la face avant de la partie touchée (x vers la
	 * gauche du joueur, y vers le bas, quarts de pixel), rayon (huitièmes de pixel), partie du corps (PART_*).
	 */
	public static long packHole(long time, int part, float x, float y, float r) {
		long xq = Mth.clamp(Math.round((x + 8.0F) * 4.0F), 0, 127), yq = Mth.clamp(Math.round((y + 16.0F) * 4.0F), 0, 127);
		long rq = Mth.clamp(Math.round(r * 8.0F), 0, 63), pq = Mth.clamp(part, 0, 7);
		return (time & ((1L << 40) - 1)) | xq << 40 | yq << 47 | rq << 54 | pq << 60;
	}

	public static long holeTime(long h) {
		return h & ((1L << 40) - 1);
	}

	public static int holePart(long h) {
		return (int) (h >>> 60 & 7);
	}

	public static float holeX(long h) {
		return (h >>> 40 & 127) / 4.0F - 8.0F;
	}

	public static float holeY(long h) {
		return (h >>> 47 & 127) / 4.0F - 16.0F;
	}

	public static float holeR(long h) {
		return (h >>> 54 & 63) / 8.0F;
	}

	// ------------------------------------------------------------------ outils communs aux techniques

	static int nextId() {
		nextId = nextId == Integer.MAX_VALUE ? 1 : nextId + 1;
		return nextId;
	}

	static void send(ServerLevel level, int kind, int id, Vec3 pos, Vec3 v, double a, double b, int owner, int target, int ticks) {
		MochiFxPayload p = new MochiFxPayload(kind, id, pos.x, pos.y, pos.z, (float) v.x, (float) v.y, (float) v.z, (float) a, (float) b,
				owner, target, ticks);
		for (ServerPlayer pl : level.players()) {
			if (pl.distanceToSqr(pos) <= FX_RANGE * FX_RANGE) {
				ServerPlayNetworking.send(pl, p);
			}
		}
	}

	static void sound(ServerLevel level, Vec3 at, SoundEvent s, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, s, SoundSource.PLAYERS, volume, pitch);
	}

	/** Le lanceur peut encore agir : vivant, dans ce monde, toujours le fruit, pas scellé par la Malédiction du Démon. */
	static boolean active(ServerPlayer owner, ServerLevel level) {
		return owner.isAlive() && !owner.isRemoved() && owner.level() == level && !DemonCurse.isSuppressed(owner)
				&& owner.getAttached(ModAttachments.FRUIT) == DevilFruit.MOCHI_MOCHI_NO_MI && !owner.hasDisconnected();
	}

	/** Dégâts réels : base x niveau du joueur x Haki de l'Armement (état réel vérifié au moment du coup). */
	static float damage(ServerPlayer p, double base) {
		double d = base * (1.0 + Math.min(MAX_POWER_BONUS, ModAttachments.level(p).level() * POWER_PER_LEVEL));
		if (HakiData.has(p, HakiData.F_ARM)) {
			d *= HAKI_MULTIPLIER;
		}
		return (float) d;
	}

	static boolean haki(ServerPlayer p) {
		return HakiData.has(p, HakiData.F_ARM);
	}

	/** Cible valable : vivante, pas le lanceur, pas un joueur en créatif / spectateur, pas un allié. */
	static boolean canTarget(ServerPlayer owner, LivingEntity e) {
		return e != owner && e.isAlive() && !e.isRemoved() && !e.isSpectator() && !(e instanceof Player pl && pl.isCreative())
				&& !owner.isAlliedTo(e);
	}

	static List<LivingEntity> targets(ServerPlayer owner, ServerLevel level, AABB box) {
		return level.getEntitiesOfClass(LivingEntity.class, box, e -> canTarget(owner, e));
	}

	/** Ennemi visé : le plus proche du viseur dans un cône (cosinus minCos), à portée, visible. */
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

	/** Dégâts « attaque du joueur » hors corps à corps : comptent comme une attaque de fruit (touchent les Logia). */
	static void hurt(ServerLevel level, ServerPlayer owner, LivingEntity e, float amount) {
		e.setInvulnerableTime(0);   // rafales : chaque poing compte
		e.damageCooldownTime = 0;   // dans ce Minecraft, c'est ce délai qui ignore les coups à moins de 10 ticks
		e.hurtServer(level, level.damageSources().playerAttack(owner), amount);
	}

	/** Pousse une entité (moins pour les créatures lourdes) et envoie la vitesse à son client si c'est un joueur. */
	static void push(LivingEntity e, Vec3 v) {
		double k = 1.0 - Math.min(1.0, e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)) * 0.7;
		e.setDeltaMovement(e.getDeltaMovement().add(v.scale(k)));
		e.needsSync = true;
		if (e instanceof ServerPlayer sp) {
			sp.connection.send(new ClientboundSetEntityMotionPacket(sp));
		}
	}

	/**
	 * Place réellement une entité tenue par le mochi (rotation de Buzz Cut, saisie de la rivière) : position imposée par
	 * le serveur, vitesse = déplacement du tick (interpolation des clients), aucune chute. Les joueurs sont téléportés
	 * (sans toucher à leur regard).
	 */
	static void hold(LivingEntity e, Vec3 pos, Vec3 vel) {
		e.resetFallDistance();
		if (e instanceof ServerPlayer sp) {
			sp.teleportTo((ServerLevel) sp.level(), pos.x, pos.y, pos.z, Relative.ROTATION, 0.0F, 0.0F, false);
			sp.setDeltaMovement(Vec3.ZERO);
			return;
		}
		e.setPos(pos.x, pos.y, pos.z);
		e.setDeltaMovement(vel);
		e.needsSync = true;
	}

	/** Le lanceur reste planté pendant une technique (ni marche ni saut), sans mochi collé aux pieds. */
	static void anchor(LivingEntity e, boolean on) {
		AttributeInstance speed = e.getAttribute(Attributes.MOVEMENT_SPEED);
		AttributeInstance jump = e.getAttribute(Attributes.JUMP_STRENGTH);
		if (on) {
			if (speed != null) {
				speed.addOrUpdateTransientModifier(new AttributeModifier(ANCHOR_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			}
			if (jump != null) {
				jump.addOrUpdateTransientModifier(new AttributeModifier(ANCHOR_JUMP_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			}
		} else {
			if (speed != null) {
				speed.removeModifier(ANCHOR_ID);
			}
			if (jump != null) {
				jump.removeModifier(ANCHOR_JUMP_ID);
			}
		}
	}

	/** Point visé : jusqu'au premier bloc dans la direction dir, au plus max blocs. */
	static Vec3 reach(ServerLevel level, Entity owner, Vec3 from, Vec3 dir, double max) {
		Vec3 to = from.add(dir.scale(max));
		HitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
		return hit.getType() == HitResult.Type.MISS ? to : hit.getLocation();
	}

	/** Sol sous un point (dessus du premier bloc solide en descendant au plus down blocs), sinon le point lui-même. */
	static Vec3 ground(ServerLevel level, Vec3 p, double up, double down) {
		Vec3 from = p.add(0, up, 0), to = p.add(0, -down, 0);
		HitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, net.minecraft.world.phys.shapes.CollisionContext.empty()));
		return hit.getType() == HitResult.Type.MISS ? p : hit.getLocation();
	}

	static BlockPos below(Vec3 p) {
		return BlockPos.containing(p.x, p.y - 0.2, p.z);
	}

	/** Distance d'un point au segment [a, b]. */
	static double segDist(Vec3 p, Vec3 a, Vec3 b) {
		Vec3 ab = b.subtract(a);
		double t = ab.lengthSqr() < 1.0E-6 ? 0 : Math.max(0, Math.min(1, p.subtract(a).dot(ab) / ab.lengthSqr()));
		return p.distanceTo(a.add(ab.scale(t)));
	}

	/** Centre du corps d'une entité. */
	static Vec3 center(Entity e) {
		return e.position().add(0, e.getBbHeight() * 0.5, 0);
	}

	/** Côté droit (horizontal) d'une direction de visée. */
	static Vec3 right(Vec3 dir) {
		Vec3 r = new Vec3(-dir.z, 0, dir.x);
		return r.lengthSqr() < 1.0E-6 ? new Vec3(1, 0, 0) : r.normalize();
	}

	/** Direction horizontale du regard. */
	static Vec3 flatLook(ServerPlayer p) {
		Vec3 l = p.getLookAngle();
		Vec3 f = new Vec3(l.x, 0, l.z);
		return f.lengthSqr() < 1.0E-4 ? MochiTimes.forward(p.getYRot()) : f.normalize();
	}

	// ------------------------------------------------------------------ nettoyage

	/** Coupe toutes les techniques en cours du joueur (déconnexion, mort, fruit retiré, Malédiction du Démon). */
	public static void forget(ServerPlayer p) {
		if (p == null) {
			return;
		}
		UUID id = p.getUUID();
		MochiPunch.forget(id);
		MochiRiver.forget(id);
		MochiBuzzCut.forget(id);
		MochiFusillade.forget(id);
		anchor(p, false);
		MochiPose.clear(p);
		LAST_HOLE.remove(id);
	}

	public static void cleanupAll() {
		MochiPunch.cleanupAll();
		MochiRiver.cleanupAll();
		MochiBuzzCut.cleanupAll();
		MochiFusillade.cleanupAll();
		MochiSticky.cleanupAll();
		LAST_HOLE.clear();
	}
}
