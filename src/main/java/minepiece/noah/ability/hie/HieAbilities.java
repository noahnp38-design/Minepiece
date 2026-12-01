package minepiece.noah.ability.hie;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.MinePiece;
import minepiece.noah.ability.DemonCurse;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.haki.HakiData;
import minepiece.noah.network.HieFxPayload;
import minepiece.noah.particle.ModParticles;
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
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Hie Hie no Mi (Aokiji / Kuzan), Logia de la glace — point d'entrée :
 *  W  Ice Block : Partisan : six lances de glace se forment en éventail au-dessus du lanceur puis partent l'une après
 *                            l'autre vers la visée ; elles se brisent sur les ennemis (dégâts, gel) ou se plantent dans le
 *                            sol ({@link HiePartisan}) ;
 *  X  Ice Time             : fente en avant, la main touche l'ennemi et la glace le recouvre depuis la main : statue de
 *                            glace, qui vole en éclats si on la frappe ({@link HieIceTime}, {@link HieFreeze}) ;
 *  C  Pheasant Beak        : touche maintenue, un faisan de glace géant se forme au bout du bras gelé et grossit, puis
 *                            fond sur la cible et explose en gelant toute la zone ({@link HiePheasant}) ;
 *  V  Ice Age              : main posée au sol, une onde de gel immense transforme le terrain en champ de glace hérissé
 *                            de pics et fige toutes les créatures ({@link HieIceAge}).
 * Haki de l'Armement : dégâts x1,25 (état réel vérifié au moment du coup, HakiData) ; côté client, la glace offensive
 * devient noire à reflets bleus (client/hie). Passifs : l'eau gèle sous les pas ; corps de glace (Logia) — un coup sans
 * Haki brise la partie touchée en éclats qui se ressoudent aussitôt ({@link #shatter}, LogiaProtection).
 */
public final class HieAbilities {
	/** Distance d'envoi des effets aux joueurs. */
	private static final double FX_RANGE = 128.0;
	/** Bonus de puissance par niveau du joueur, et plafond. */
	private static final double POWER_PER_LEVEL = 0.02, MAX_POWER_BONUS = 1.0;
	/** Haki de l'Armement actif : dégâts x 1,25. */
	private static final double HAKI_MULTIPLIER = 1.25;
	/** Brisures du corps ouvertes en même temps au plus. */
	public static final int MAX_SHATTERS = 6;
	/** Parties du corps (mêmes numéros que le passif du Mochi : client/hie/HieLayer). */
	public static final int PART_HEAD = 0, PART_BODY = 1, PART_RIGHT_ARM = 2, PART_LEFT_ARM = 3, PART_RIGHT_LEG = 4, PART_LEFT_LEG = 5;
	/**
	 * Planté au sol pendant une technique : même modificateur que le Mochi Mochi no Mi (MochiAbilities.ANCHOR_ID), que le
	 * client ignore pour le champ de vision (MochiFovMixin) ; un joueur n'a qu'un fruit à la fois.
	 */
	private static final Identifier ANCHOR_ID = minepiece.noah.ability.mochi.MochiAbilities.ANCHOR_ID;
	private static final Identifier ANCHOR_JUMP_ID = MinePiece.id("hie_anchor_jump");
	private static final int WALK_RADIUS = 2;

	private static int nextId = 1;
	private static final Map<UUID, Long> LAST_SHATTER = new HashMap<>();

	private HieAbilities() {}

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(HieFxPayload.TYPE, HieFxPayload.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!server.tickRateManager().runsNormally()) {
				return;   // /tick freeze : les techniques se figent avec le monde
			}
			HiePartisan.tick();
			HieIceTime.tick();
			HiePheasant.tick(server);
			HieIceAge.tick(server);
			HieFreeze.tick();
			HieArm.tick(server);
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> cleanupAll());
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> forget(newPlayer));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer p) {
				forget(p);
			}
			HieFreeze.release(entity, false);
		});
		HieFreeze.init();
	}

	/** Touche pressée (slot 0..3 : W X C V). @return true si la technique part. */
	public static boolean cast(ServerPlayer player, ServerLevel level, int slot) {
		return switch (slot) {
			case 0 -> HiePartisan.cast(player, level);
			case 1 -> HieIceTime.cast(player, level);
			case 2 -> HiePheasant.start(player, level);
			case 3 -> HieIceAge.start(player, level);
			default -> false;
		};
	}

	/** Touche relâchée : seul le Pheasant Beak se charge. */
	public static void release(ServerPlayer player, int slot) {
		if (slot == 2) {
			HiePheasant.release(player);
		}
	}

	/** Techniques dont la recharge démarre plus tard que l'appui (envol du faisan, départ de l'onde). */
	public static boolean delayedCooldown(int slot) {
		return slot == 2 || slot == 3;
	}

	// ------------------------------------------------------------------ passif : l'eau gèle sous les pas

	/** Appelé chaque tick : l'eau sous le joueur devient de la glace givrée (qui refond toute seule). */
	public static void tickPassive(ServerPlayer player, ServerLevel level) {
		if (!player.onGround() && !player.isInWater()) {
			return;
		}
		BlockPos center = player.blockPosition().below();
		int r2 = WALK_RADIUS * WALK_RADIUS + 1;
		for (int dx = -WALK_RADIUS; dx <= WALK_RADIUS; dx++) {
			for (int dz = -WALK_RADIUS; dz <= WALK_RADIUS; dz++) {
				if (dx * dx + dz * dz > r2) {
					continue;
				}
				BlockPos pos = center.offset(dx, 0, dz);
				BlockState state = level.getBlockState(pos);
				if (state.is(Blocks.WATER) && state.getValue(LiquidBlock.LEVEL) == 0 && level.getBlockState(pos.above()).isAir()) {
					level.setBlockAndUpdate(pos, Blocks.FROSTED_ICE.defaultBlockState());
					level.scheduleTick(pos, Blocks.FROSTED_ICE, Mth.nextInt(level.getRandom(), 60, 120));
				}
			}
		}
	}

	// ------------------------------------------------------------------ passif : le corps de glace se brise

	/**
	 * Un coup ou un projectile traverse le corps (protection Logia, voir LogiaProtection.passThrough) : la partie touchée
	 * — tête, torse, bras ou jambe — est de la glace ; elle éclate en morceaux là où le coup passe (ils partent dans le sens
	 * du coup), puis les morceaux reviennent et se ressoudent. Plusieurs coups à des endroits différents brisent plusieurs
	 * parties ; une rafale au même endroit garde la même brisure ouverte.
	 */
	public static void shatter(ServerPlayer p, Vec3 at, Vec3 dir) {
		if (!(p.level() instanceof ServerLevel level)) {
			return;
		}
		long now = level.getGameTime();
		double scale = Math.max(0.1, p.getScale());
		Vec3 fwd = HieTimes.forward(p.yBodyRot);
		Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
		Vec3 rel = at.subtract(p.position());
		// point touché dans le repère du modèle (pixels) : bx de la droite du joueur (-) vers sa gauche (+), by depuis les pieds
		float bx = (float) (-16.0 * rel.dot(right) / scale), by = (float) (16.0 * rel.y / scale);
		int part;
		float dx = bx, dy;
		if (by >= 24.0F) {
			part = PART_HEAD;
			dy = 28.0F - by;
		} else if (by >= 12.0F) {
			part = bx < -4.2F ? PART_RIGHT_ARM : bx > 4.2F ? PART_LEFT_ARM : PART_BODY;
			dy = 18.0F - by;
			if (part == PART_RIGHT_ARM) {
				dx = bx + 6.0F;
			} else if (part == PART_LEFT_ARM) {
				dx = bx - 6.0F;
			}
		} else {
			part = bx < 0 ? PART_RIGHT_LEG : PART_LEFT_LEG;
			dy = 6.0F - by;
			dx = part == PART_RIGHT_LEG ? bx + 2.0F : bx - 2.0F;
		}
		float hw = part == PART_HEAD ? 4.0F : part == PART_BODY ? 4.0F : 2.0F;
		float hh = part == PART_HEAD ? 4.0F : 6.0F;
		dx = Mth.clamp(dx, -hw, hw);
		dy = Mth.clamp(dy, -hh, hh);
		// sens du coup : vers l'arrière du joueur (coup reçu de face) ou vers l'avant (reçu de dos)
		boolean towardBack = dir.dot(fwd) < 0;
		List<Long> open = new ArrayList<>();
		List<Long> cur = p.getAttached(ModAttachments.HIE_SHATTER);
		boolean fresh = true;
		if (cur != null) {
			for (long s : cur) {
				long age = now - shatterTime(s);
				if (age < 0 || age >= HieTimes.SHATTER_TICKS) {
					continue;
				}
				float ex = shatterX(s) - dx, ey = shatterY(s) - dy;
				if (fresh && shatterPart(s) == part && ex * ex + ey * ey < 9.0F) {
					fresh = false;   // rafale au même endroit : la brisure reste ouverte sans repartir de zéro
					s = packShatter(age < 3 ? shatterTime(s) : now - 3, part, shatterX(s), shatterY(s), shatterBack(s));
				}
				open.add(s);
			}
		}
		if (fresh) {
			open.add(packShatter(now, part, dx, dy, towardBack));
			while (open.size() > MAX_SHATTERS) {
				open.remove(0);
			}
			Long last = LAST_SHATTER.get(p.getUUID());
			if (last == null || now - last > 3) {
				LAST_SHATTER.put(p.getUUID(), now);
				sound(level, at, SoundEvents.GLASS_BREAK, 0.8F, 1.35F);
				sound(level, at, SoundEvents.AMETHYST_CLUSTER_BREAK, 0.7F, 1.2F);
			}
		}
		p.setAttached(ModAttachments.HIE_SHATTER, List.copyOf(open));
		Vec3 out = at.add(dir.scale(0.3));
		if (fresh) {
			// quelques éclats seulement : le vrai effet est la brisure du corps (client/hie/HieLayer)
			level.sendParticles(ModParticles.ICE_SHARD, out.x, out.y, out.z, 1, 0.04, 0.05, 0.04, 0.04);
		}
	}

	/**
	 * Une brisure codée sur un long : temps de jeu (40 bits), point touché sur la face avant de la partie (x vers la
	 * gauche du joueur, y vers le bas, quarts de pixel depuis le centre), sens (1 = les éclats partent vers l'arrière du
	 * joueur), partie du corps.
	 */
	public static long packShatter(long time, int part, float x, float y, boolean back) {
		long xq = Mth.clamp(Math.round((x + 8.0F) * 4.0F), 0, 127), yq = Mth.clamp(Math.round((y + 16.0F) * 4.0F), 0, 127);
		long pq = Mth.clamp(part, 0, 7);
		return (time & ((1L << 40) - 1)) | xq << 40 | yq << 47 | (back ? 1L : 0L) << 54 | pq << 60;
	}

	public static long shatterTime(long s) {
		return s & ((1L << 40) - 1);
	}

	public static int shatterPart(long s) {
		return (int) (s >>> 60 & 7);
	}

	public static float shatterX(long s) {
		return (s >>> 40 & 127) / 4.0F - 8.0F;
	}

	public static float shatterY(long s) {
		return (s >>> 47 & 127) / 4.0F - 16.0F;
	}

	public static boolean shatterBack(long s) {
		return (s >>> 54 & 1) != 0;
	}

	// ------------------------------------------------------------------ outils communs aux techniques

	static int nextId() {
		nextId = nextId == Integer.MAX_VALUE ? 1 : nextId + 1;
		return nextId;
	}

	static void send(ServerLevel level, int kind, int id, Vec3 pos, Vec3 v, double a, double b, int owner, int target, int ticks) {
		HieFxPayload p = new HieFxPayload(kind, id, pos.x, pos.y, pos.z, (float) v.x, (float) v.y, (float) v.z, (float) a, (float) b,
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
				&& owner.getAttached(ModAttachments.FRUIT) == DevilFruit.HIE_HIE_NO_MI && !owner.hasDisconnected();
	}

	/** Dégâts réels : base x niveau du joueur x Haki de l'Armement (état réel vérifié au moment du coup). */
	static float damage(ServerPlayer p, double base) {
		double d = base * (1.0 + Math.min(MAX_POWER_BONUS, ModAttachments.level(p).level() * POWER_PER_LEVEL));
		if (haki(p)) {
			d *= HAKI_MULTIPLIER;
		}
		return (float) d;
	}

	static boolean haki(ServerPlayer p) {
		return p != null && HakiData.has(p, HakiData.F_ARM);
	}

	/** Cible valable : vivante, pas le lanceur, pas un joueur en créatif / spectateur, pas un allié. */
	static boolean canTarget(ServerPlayer owner, LivingEntity e) {
		return e != owner && e.isAlive() && !e.isRemoved() && !e.isSpectator() && !(e instanceof Player pl && pl.isCreative())
				&& (owner == null || !owner.isAlliedTo(e));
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
		e.setInvulnerableTime(0);
		// le vrai délai entre deux dégâts (sinon un coup moins fort que le précédent, moins de 10 ticks après, est ignoré :
		// lances successives, bris d'une statue juste après le coup qui l'a brisée, pics de l'Ice Age)
		e.damageCooldownTime = 0;
		e.hurtServer(level, owner != null ? level.damageSources().playerAttack(owner) : level.damageSources().freeze(), amount);
	}

	/** Givre vanilla sur le corps (écran bleuté pour un joueur), ralentissement. */
	static void chill(LivingEntity e, int ticks, int slowLevel) {
		e.setTicksFrozen(Math.max(e.getTicksFrozen(), e.getTicksRequiredToFreeze() + ticks));
		e.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOWNESS, ticks, slowLevel));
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

	/** Donne une vitesse au lanceur (fente d'Ice Time) et l'envoie à son client. */
	static void launch(ServerPlayer p, Vec3 v) {
		p.setDeltaMovement(v);
		p.needsSync = true;
		p.connection.send(new ClientboundSetEntityMotionPacket(p));
	}

	/**
	 * Place réellement une entité prise dans la glace : position imposée par le serveur, aucune vitesse, aucune chute.
	 * Les joueurs sont téléportés (sans toucher à leur regard).
	 */
	static void hold(LivingEntity e, Vec3 pos) {
		e.resetFallDistance();
		if (e instanceof ServerPlayer sp) {
			if (sp.position().distanceToSqr(pos) > 1.0E-4) {
				sp.teleportTo((ServerLevel) sp.level(), pos.x, pos.y, pos.z, Relative.ROTATION, 0.0F, 0.0F, false);
			}
			sp.setDeltaMovement(Vec3.ZERO);
			return;
		}
		e.setPos(pos.x, pos.y, pos.z);
		e.setDeltaMovement(Vec3.ZERO);
		e.needsSync = true;
	}

	/** Le lanceur reste planté pendant une technique (ni marche ni saut). */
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
		HitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY,
				net.minecraft.world.phys.shapes.CollisionContext.empty()));
		return hit.getType() == HitResult.Type.MISS ? p : hit.getLocation();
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
		return f.lengthSqr() < 1.0E-4 ? HieTimes.forward(p.getYRot()) : f.normalize();
	}

	/** Main droite du lanceur tendue vers l'avant (là où se forme la glace). */
	static Vec3 hand(ServerPlayer p) {
		double yaw = Math.toRadians(p.getYRot());
		Vec3 right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
		return p.getEyePosition().add(right.scale(0.35)).add(0, -0.35, 0).add(p.getLookAngle().scale(0.9));
	}

	// ------------------------------------------------------------------ nettoyage

	/** Coupe toutes les techniques en cours du joueur (déconnexion, mort, fruit retiré, Malédiction du Démon). */
	public static void forget(ServerPlayer p) {
		if (p == null) {
			return;
		}
		UUID id = p.getUUID();
		HiePartisan.forget(id);
		HieIceTime.forget(id);
		HiePheasant.forget(p);
		HieIceAge.forget(p);
		anchor(p, false);
		HiePose.clear(p);
		HieArm.clear(p);
		LAST_SHATTER.remove(id);
	}

	public static void cleanupAll() {
		HiePartisan.cleanupAll();
		HieIceTime.cleanupAll();
		HiePheasant.cleanupAll();
		HieIceAge.restoreAll();
		HieArm.cleanupAll();
		HieFreeze.cleanupAll();
		LAST_SHATTER.clear();
	}
}
