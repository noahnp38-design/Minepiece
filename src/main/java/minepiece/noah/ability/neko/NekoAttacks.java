package minepiece.noah.ability.neko;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import minepiece.noah.MinePiece;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.haki.HakiData;
import minepiece.noah.network.NekoFxPayload;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Techniques du Neko Neko no Mi, modèle Léopard (Rob Lucci) : le Rokushiki décuplé par le fruit.
 *  - W Tobu Shigan « Bachi » (toutes les formes) : pichenette du doigt, une balle d'air file vers le viseur et perce
 *    jusqu'à 3 cibles.
 *  - X Rankyaku « Gaichō » (hybride, léopard) : revers des griffes, une grande lame d'air en forme d'oiseau part droit
 *    devant et tranche tout ce qu'elle traverse (elle ne casse aucun bloc).
 *  - C Shigan « Madara » : hybride : rafale de 10 coups de doigt des deux mains ; léopard : bond sur la proie puis
 *    7 coups de griffes et de crocs.
 *  - V Sai Dai Rin : Rokuōgan (hybride et léopard, cinématiques animées dans Blender, NekoRokuogan et NekoRokuoganLeopard,
 *    mêmes instants) : la queue s'allonge vers la cible la plus proche devant soi (refusé sans cible), s'enroule autour de
 *    sa taille et la soulève devant lui (le léopard se cabre) ; les deux poings, ou les deux pattes avant du léopard, se
 *    posent sur son torse et libèrent une onde de choc qui la traverse et frappe aussi tout ce qui est derrière.
 * Les instants des coups suivent les animations (NekoMoves) ; la direction est figée au lancement (NekoState.moveYaw : le
 * modèle se tourne vers elle). Positions des mains = celles des modèles Blockbench (1 pixel = 1/16 de bloc).
 */
public final class NekoAttacks {
	private static final double POWER_PER_LEVEL = 0.02, MAX_POWER_BONUS = 1.0, HAKI_MULTIPLIER = 1.25;
	private static final double FX_RANGE = 128.0;

	private static final double BACHI_SPEED = 3.0, BACHI_RANGE = 36.0;
	private static final int BACHI_PIERCE = 3;
	private static final double BACHI_DAMAGE_HYBRID = 7.0, BACHI_DAMAGE_LEOPARD = 6.0, BACHI_DAMAGE_HUMAN = 5.0;

	private static final double GAICHO_SPEED = 1.7, GAICHO_RANGE = 30.0, GAICHO_HALF_SPAN = 2.2;
	private static final double GAICHO_DAMAGE_HYBRID = 16.0, GAICHO_DAMAGE_LEOPARD = 14.0;

	private static final double JAB_DAMAGE = 2.0, MAUL_DAMAGE = 2.6;

	private static final double ROKU_REACH = 7.0, ROKU_GRAB_CONE = 50.0;
	private static final double ROKU_DAMAGE = 30.0, ROKU_WAVE_DAMAGE = 14.0, ROKU_WAVE_RANGE = 10.0, ROKU_WAVE_CONE = 30.0;

	/** Ralentissement pendant une technique (NekoFovMixin en annule l'effet sur le champ de vision). */
	public static final Identifier ID_ATTACK_SLOW = MinePiece.id("neko_attack_slow");

	/** Points des modèles (pixels Blockbench : +X droite, +Y haut, -Z devant). */
	private static final double[][] MADARA_SPOTS = {{3.5, 26, -21}, {-3, 22, -21}, {1.5, 20, -22}, {-1, 27, -20}, {4, 23, -21}, {-4, 25, -21},
			{2, 27, -20}, {-2, 20, -22}, {3, 24, -21}, {-2.5, 26, -20}};

	private static final Map<UUID, Attack> ATTACKS = new HashMap<>();
	private static final List<Shot> SHOTS = new ArrayList<>();

	private NekoAttacks() {}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(NekoAttacks::tick);
		// enserrée par la queue du Rokuōgan (de la saisie à l'onde), la cible ne frappe plus : ni dégâts, ni recul (sans quoi
		// elle repousse le léopard, qui la tient tout près, et la cinématique se décale)
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((victim, source, amount) -> !(source.getEntity() instanceof LivingEntity att && restrained(att)));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			ATTACKS.clear();
			SHOTS.clear();
		});
	}

	/** Vrai si cette entité est tenue par la queue d'un Rokuōgan, entre la saisie et l'onde. */
	private static boolean restrained(LivingEntity e) {
		for (Attack a : ATTACKS.values()) {
			if (a.move == NekoMoves.ROKUOGAN && a.held == e) {
				long t = a.level.getGameTime() - a.start;
				if (t >= NekoRokuogan.GRAB && t < NekoRokuogan.BLAST) {
					return true;
				}
			}
		}
		return false;
	}

	/** Technique en cours (aucune autre ne peut partir avant sa fin). */
	public static boolean busy(ServerPlayer player) {
		return ATTACKS.containsKey(player.getUUID());
	}

	// ------------------------------------------------------------------ lancement

	private static final class Attack {
		final ServerLevel level;
		final int move, form;
		final long start;
		final float yaw;
		final Vec3 fwd, right;
		LivingEntity held;
		Vec3 heldFrom;

		Attack(ServerLevel level, int move, int form, long start, float yaw) {
			this.level = level;
			this.move = move;
			this.form = form;
			this.start = start;
			this.yaw = yaw;
			float r = yaw * Mth.DEG_TO_RAD;
			this.fwd = new Vec3(-Mth.sin(r), 0, Mth.cos(r));
			this.right = new Vec3(-Mth.cos(r), 0, -Mth.sin(r));
		}

		/** Point du modèle (pixels Blockbench) dans le monde, repère figé au lancement. */
		Vec3 local(ServerPlayer p, double bx, double by, double bz) {
			return p.position().add(right.scale(bx / 16.0)).add(0, by / 16.0, 0).add(fwd.scale(-bz / 16.0));
		}
	}

	/**
	 * Lance la technique (tout a été vérifié par NekoAbilities.cast). Le Rokuōgan choisit sa cible tout de suite : sans cible
	 * à portée de queue, il ne part pas (pas de recharge).
	 */
	static boolean start(ServerPlayer p, ServerLevel level, int move, int form) {
		long now = level.getGameTime();
		float yaw = p.getYRot();
		Attack a = new Attack(level, move, form, now, yaw);
		if (move == NekoMoves.ROKUOGAN) {
			a.held = rokuTarget(p, a);
			if (a.held == null) {
				p.sendSystemMessage(net.minecraft.network.chat.Component.literal("Sai Dai Rin : Rokuōgan : aucune cible à portée de queue (7 blocs devant toi)"), true);
				return false;
			}
		}
		if (form != NekoForms.HUMAN) {
			p.setAttached(NekoState.TYPE, NekoAbilities.state(p).withMove(move, now, yaw, a.held == null ? -1 : a.held.getId()));
		}
		double slow = switch (move) {
			case NekoMoves.GAICHO -> -0.6;
			case NekoMoves.MADARA -> form == NekoForms.LEOPARD ? -0.5 : -0.75;
			case NekoMoves.ROKUOGAN -> -1.0;   // immobile : la cinématique tient la caméra
			default -> 0.0;
		};
		if (slow < 0) {
			AttributeInstance inst = p.getAttribute(Attributes.MOVEMENT_SPEED);
			if (inst != null) {
				inst.addOrUpdateTransientModifier(new AttributeModifier(ID_ATTACK_SLOW, slow, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			}
		}
		ATTACKS.put(p.getUUID(), a);
		Vec3 at = p.position().add(0, 1.2, 0);
		switch (move) {
			case NekoMoves.BACHI -> {
				if (form == NekoForms.HUMAN) {
					p.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);   // forme humaine : le bras du joueur pique l'air
				}
			}
			case NekoMoves.GAICHO -> {
				sound(level, at, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.8F, 0.6F);
				sound(level, at, catHiss(), 0.7F, form == NekoForms.LEOPARD ? 0.6F : 0.75F);
			}
			case NekoMoves.MADARA -> {
				if (form == NekoForms.LEOPARD) {
					sound(level, at, catHiss(), 1.0F, 0.55F);
				}
			}
			case NekoMoves.ROKUOGAN -> {
				sound(level, at, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 1.0F, 0.5F);
				sound(level, at, SoundEvents.RAVAGER_ROAR, 0.5F, 1.6F);
			}
			default -> {}
		}
		return true;
	}

	/** Coupe la technique en cours (sans toucher aux balles et lames déjà parties). */
	public static void cancel(ServerPlayer p) {
		ATTACKS.remove(p.getUUID());
		dropSlow(p);
		NekoState s = p.getAttached(NekoState.TYPE);
		if (s != null && s.move() != NekoMoves.NONE && p.level().getGameTime() - s.moveStart() < NekoMoves.ticks(s.move(), s.form())) {
			p.setAttached(NekoState.TYPE, s.withMove(NekoMoves.NONE, s.moveStart(), s.moveYaw()));
		}
	}

	private static void dropSlow(ServerPlayer p) {
		AttributeInstance inst = p.getAttribute(Attributes.MOVEMENT_SPEED);
		if (inst != null && inst.hasModifier(ID_ATTACK_SLOW)) {
			inst.removeModifier(ID_ATTACK_SLOW);
		}
	}

	// ------------------------------------------------------------------ tick

	private static void tick(MinecraftServer server) {
		if (!server.tickRateManager().runsNormally()) {
			return;
		}
		if (!ATTACKS.isEmpty()) {
			for (Map.Entry<UUID, Attack> e : new ArrayList<>(ATTACKS.entrySet())) {
				ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
				Attack a = e.getValue();
				if (p == null) {
					ATTACKS.remove(e.getKey());
					continue;
				}
				if (!p.isAlive() || p.isSpectator() || p.level() != a.level) {
					cancel(p);
					continue;
				}
				int t = (int) (a.level.getGameTime() - a.start);
				step(p, a, t);
				if (t >= NekoMoves.ticks(a.move, a.form)) {
					ATTACKS.remove(e.getKey());
					dropSlow(p);
				}
			}
		}
		if (!SHOTS.isEmpty()) {
			SHOTS.removeIf(s -> !s.tick());
		}
	}

	private static void step(ServerPlayer p, Attack a, int t) {
		switch (a.move) {
			case NekoMoves.BACHI -> {
				int fire = a.form == NekoForms.HYBRID ? NekoMoves.BACHI_FIRE_HYBRID
						: a.form == NekoForms.LEOPARD ? NekoMoves.BACHI_FIRE_LEOPARD : NekoMoves.BACHI_FIRE_HUMAN;
				if (t == fire) {
					bachi(p, a);
				}
			}
			case NekoMoves.GAICHO -> {
				if (t == NekoMoves.GAICHO_FIRE) {
					gaicho(p, a);
				}
			}
			case NekoMoves.MADARA -> {
				if (a.form == NekoForms.LEOPARD) {
					if (t == NekoMoves.MADARA_LEAP) {
						leap(p, a);
					}
					int k = t - NekoMoves.MADARA_FIRST_MAUL;
					if (k >= 0 && k % 2 == 0 && k / 2 < NekoMoves.MADARA_MAULS) {
						maul(p, a, k / 2);
					}
				} else {
					int k = t - NekoMoves.MADARA_FIRST_JAB;
					if (k >= 0 && k % 2 == 0 && k / 2 < NekoMoves.MADARA_JABS) {
						jab(p, a, k / 2);
					}
				}
			}
			case NekoMoves.ROKUOGAN -> roku(p, a, t);
			default -> {}
		}
	}

	// ------------------------------------------------------------------ W Tobu Shigan « Bachi »

	private static void bachi(ServerPlayer p, Attack a) {
		ServerLevel level = a.level;
		Vec3 start = switch (a.form) {
			case NekoForms.HYBRID -> a.local(p, 6.5, 33, -19);
			case NekoForms.LEOPARD -> a.local(p, 3, 10, -28);
			default -> p.getEyePosition().add(p.getLookAngle().scale(0.6)).add(a.right.scale(0.3)).add(0, -0.3, 0);
		};
		// vers ce que vise le viseur (le doigt n'est pas à l'œil : on corrige pour toucher au centre de l'écran)
		Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
		BlockHitResult aim = level.clip(new ClipContext(eye, eye.add(look.scale(BACHI_RANGE)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		Vec3 target = aim.getType() == HitResult.Type.MISS ? eye.add(look.scale(BACHI_RANGE)) : aim.getLocation();
		Vec3 dir = target.subtract(start);
		dir = dir.lengthSqr() < 4.0 ? look : dir.normalize();
		double base = a.form == NekoForms.HYBRID ? BACHI_DAMAGE_HYBRID : a.form == NekoForms.LEOPARD ? BACHI_DAMAGE_LEOPARD : BACHI_DAMAGE_HUMAN;
		double wall = wallDistance(level, p, start, dir, BACHI_RANGE);
		SHOTS.add(new Shot(level, p, start, dir, BACHI_SPEED, BACHI_RANGE, 0.0, 0.0F, damage(p, base), BACHI_PIERCE, false));
		float size = a.form == NekoForms.HUMAN ? 0.7F : 1.0F;
		fx(level, NekoFxPayload.BACHI_SHOT, start, dir, size, wall, 0, p.getId());
		sound(level, start, SoundEvents.FIREWORK_ROCKET_BLAST, 0.9F, 1.7F);
		sound(level, start, SoundEvents.PLAYER_ATTACK_STRONG, 0.7F, 1.8F);
	}

	// ------------------------------------------------------------------ X Rankyaku « Gaichō »

	private static void gaicho(ServerPlayer p, Attack a) {
		ServerLevel level = a.level;
		boolean leopard = a.form == NekoForms.LEOPARD;
		float pitch = Mth.clamp(p.getXRot(), -25.0F, 25.0F);
		Vec3 dir = Vec3.directionFromRotation(pitch, a.yaw);
		Vec3 start = p.position().add(0, leopard ? 0.8 : 1.2, 0).add(a.fwd.scale(0.6));
		float roll = leopard ? 24.0F : 18.0F;
		double wall = wallDistance(level, p, start, dir, GAICHO_RANGE);
		SHOTS.add(new Shot(level, p, start, dir, GAICHO_SPEED, GAICHO_RANGE, GAICHO_HALF_SPAN, roll,
				damage(p, leopard ? GAICHO_DAMAGE_LEOPARD : GAICHO_DAMAGE_HYBRID), Integer.MAX_VALUE, true));
		fx(level, NekoFxPayload.GAICHO, start, dir, GAICHO_HALF_SPAN, wall, roll, p.getId());
		sound(level, start, SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 1.2F, 0.7F);
		sound(level, start, SoundEvents.PLAYER_ATTACK_SWEEP, 1.0F, 0.55F);
		sound(level, start, SoundEvents.PHANTOM_FLAP, 1.0F, 0.6F);
	}

	// ------------------------------------------------------------------ C Shigan « Madara »

	/** Hybride : coup de doigt n° k (main droite aux rangs pairs), sur tout ce qui est juste devant. */
	private static void jab(ServerPlayer p, Attack a, int k) {
		ServerLevel level = a.level;
		double[] s = MADARA_SPOTS[k];
		Vec3 tip = a.local(p, s[0], s[1], s[2]);
		AABB box = AABB.ofSize(a.local(p, 0, 22, -26), 2.8, 2.6, 2.4);
		boolean hit = false;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> canTarget(p, e))) {
			hurt(level, p, e, damage(p, JAB_DAMAGE));
			// la rafale cloue la cible sur place (petit recul seulement)
			e.setDeltaMovement(e.getDeltaMovement().multiply(0.2, 1.0, 0.2).add(a.fwd.scale(0.05)));
			e.needsSync = true;
			Vec3 on = closest(e.getBoundingBox(), tip);
			fx(level, NekoFxPayload.JAB, on.subtract(a.fwd.scale(0.05)), a.fwd, 1, 1, k, p.getId());
			hit = true;
		}
		if (!hit) {
			fx(level, NekoFxPayload.JAB, tip.add(a.fwd.scale(0.25)), a.fwd, 0.8, 0, k, p.getId());
		}
		sound(level, tip, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 0.6F, 1.5F + level.getRandom().nextFloat() * 0.4F);
		if (hit) {
			sound(level, tip, SoundEvents.PLAYER_ATTACK_CRIT, 0.6F, 1.3F + level.getRandom().nextFloat() * 0.3F);
		}
	}

	/**
	 * Léopard : bond sur la proie. La cible la plus proche devant (8 blocs, 40°) fixe la longueur du bond pour retomber juste
	 * devant elle ; sans cible, bond moyen (environ 3,5 blocs). En l'air (environ 10 ticks) la vitesse horizontale du joueur
	 * perd 9 % par tick (environ 6,8 v en théorie ; mesuré en jeu, freinage à l'atterrissage compris : environ 5,6 v).
	 */
	private static void leap(ServerPlayer p, Attack a) {
		double reach = 3.5;
		boolean found = false;
		double cos = Math.cos(Math.toRadians(40.0));
		for (LivingEntity e : a.level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(8.0), e -> canTarget(p, e))) {
			Vec3 d = e.position().subtract(p.position());
			Vec3 h = new Vec3(d.x, 0, d.z);
			double dist = h.length();
			if (dist < 0.5 || dist > 8.0 || Math.abs(d.y) > 3.0 || h.normalize().dot(a.fwd) < cos || !p.hasLineOfSight(e)) {
				continue;
			}
			double want = Math.max(0.0, dist - 1.4 - e.getBbWidth() * 0.5);
			if (!found || want < reach) {
				reach = want;
				found = true;
			}
		}
		double v = Mth.clamp(reach / 5.6, 0.12, 0.95);   // mesuré en jeu : le bond retombe un peu avant (atterrissage freiné)
		p.setDeltaMovement(a.fwd.x * v, 0.38, a.fwd.z * v);
		p.needsSync = true;
		p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(p));   // le client est maître de son mouvement
		p.resetFallDistance();
		fx(a.level, NekoFxPayload.LEAP, p.position(), a.fwd, 1, 0, 0, p.getId());
		sound(a.level, p.position(), SoundEvents.RAVAGER_ROAR, 0.6F, 1.7F);
		sound(a.level, p.position(), SoundEvents.PLAYER_ATTACK_SWEEP, 0.8F, 0.7F);
	}

	/** Léopard : coup n° k (griffes droite / gauche en alternance, morsures aux rangs 1 et 5). */
	private static void maul(ServerPlayer p, Attack a, int k) {
		ServerLevel level = a.level;
		boolean right = k % 2 == 0, bite = k == 1 || k == 5;
		Vec3 paw = a.local(p, right ? 3 : -3, 10, -30);
		AABB box = AABB.ofSize(a.local(p, 0, 10, -26), 2.6, 2.2, 2.6);
		boolean hit = false;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> canTarget(p, e))) {
			hurt(level, p, e, damage(p, bite ? MAUL_DAMAGE * 1.4 : MAUL_DAMAGE));
			e.setDeltaMovement(e.getDeltaMovement().multiply(0.2, 1.0, 0.2));
			e.needsSync = true;
			Vec3 on = closest(e.getBoundingBox(), paw.add(0, 0.4, 0));
			fx(level, NekoFxPayload.CLAW, on.subtract(a.fwd.scale(0.06)), a.fwd, 1.1, bite ? 1 : 0, right ? 35 : -35, p.getId());
			hit = true;
		}
		if (!hit) {
			fx(level, NekoFxPayload.CLAW, paw.add(a.fwd.scale(0.4)).add(0, 0.4, 0), a.fwd, 0.9, bite ? 1 : 0, right ? 35 : -35, p.getId());
		}
		sound(level, paw, SoundEvents.PLAYER_ATTACK_SWEEP, 0.7F, 1.4F + level.getRandom().nextFloat() * 0.3F);
		if (bite) {
			sound(level, paw, SoundEvents.RAVAGER_ATTACK, 0.8F, 1.3F);
		} else if (hit) {
			sound(level, paw, SoundEvents.PLAYER_ATTACK_CRIT, 0.6F, 1.1F);
		}
	}

	// ------------------------------------------------------------------ V Sai Dai Rin : Rokuōgan

	/** Cible du Rokuōgan : la plus proche devant soi (7 blocs, cône de 50°, visible, pas trop grande pour la queue). */
	private static LivingEntity rokuTarget(ServerPlayer p, Attack a) {
		ServerLevel level = a.level;
		LivingEntity best = null;
		double bestD = Double.MAX_VALUE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(ROKU_REACH), e -> canTarget(p, e))) {
			if (e.getBbWidth() > 2.0 || e.getBbHeight() > 3.2) {
				continue;   // trop grand pour la queue (Wither, golem géant...)
			}
			Vec3 d = e.position().subtract(p.position());
			Vec3 h = new Vec3(d.x, 0, d.z);
			double dist = h.length();
			if (dist > ROKU_REACH || Math.abs(d.y) > 3.0) {
				continue;
			}
			if (dist > 0.3 && Math.toDegrees(Math.acos(Mth.clamp(h.normalize().dot(a.fwd), -1.0, 1.0))) > ROKU_GRAB_CONE) {
				continue;
			}
			if (!p.hasLineOfSight(e)) {
				continue;
			}
			if (dist < bestD) {
				bestD = dist;
				best = e;
			}
		}
		return best;
	}

	/**
	 * Déroulé de la cinématique (instants de NekoRokuogan, animée dans Blender) : la queue file vers la cible et la saisit
	 * (GRAB), la tire devant lui (PULLED), l'enroule (WRAPPED), la soulève (LIFTED) ; les poings se posent (CONTACT) ; l'onde
	 * (BLAST). Si la cible disparaît avant l'onde (morte, partie), la technique s'arrête (la caméra est rendue).
	 */
	/** Centre de la cible tenue (pixels du modèle) selon la forme : courbes de Blender de l'hybride ou du léopard. */
	private static float[] rokuHold(Attack a, float t) {
		return a.form == NekoForms.LEOPARD ? NekoRokuoganLeopard.hold(t) : NekoRokuogan.hold(t);
	}

	/** D'où part l'onde (monde) : milieu des deux poings de l'hybride, ou des plantes des deux pattes avant du léopard. */
	private static Vec3 rokuStrike(ServerPlayer p, Attack a) {
		return a.form == NekoForms.LEOPARD
				? a.local(p, NekoRokuoganLeopard.PAWS_X, NekoRokuoganLeopard.PAWS_Y, NekoRokuoganLeopard.PAWS_Z)
				: a.local(p, NekoRokuogan.FIST_X, NekoRokuogan.FIST_Y, NekoRokuogan.FIST_Z);
	}

	private static void roku(ServerPlayer p, Attack a, int t) {
		LivingEntity e = a.held;
		if (t < NekoRokuogan.BLAST) {
			if (e == null || !e.isAlive() || e.isRemoved() || e.level() != a.level || e.distanceToSqr(p) > 14.0 * 14.0) {
				a.held = null;
				cancel(p);
				return;
			}
		}
		ServerLevel level = a.level;
		if (t == NekoRokuogan.GRAB) {
			a.heldFrom = e.getBoundingBox().getCenter();
			fx(level, NekoFxPayload.ROKU_GRAB, a.heldFrom.add(0, -0.225, 0), a.fwd, e.getBbWidth(), 0, 0, p.getId());
			sound(level, a.heldFrom, SoundEvents.PLAYER_ATTACK_SWEEP, 0.9F, 0.7F);
			sound(level, a.heldFrom, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 1.0F, 0.8F);
			if (e instanceof ServerPlayer sp) {
				sp.sendSystemMessage(net.minecraft.network.chat.Component.literal("§6La queue du léopard t'enserre !"), true);
			}
		}
		if (t >= NekoRokuogan.GRAB && t < NekoRokuogan.BLAST) {
			hold(p, a, t);
		}
		if (t == NekoRokuogan.WRAPPED) {
			sound(level, e.position(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), 1.0F, 0.6F);
			sound(level, e.position(), SoundEvents.PLAYER_HURT_SWEET_BERRY_BUSH, 0.6F, 0.7F);
		}
		if (t == NekoRokuogan.LIFTED) {
			sound(level, p.position(), catHiss(), 0.8F, 0.6F);
		}
		if (t == NekoRokuogan.CONTACT) {
			fx(level, NekoFxPayload.ROKU_CHARGE, rokuStrike(p, a), a.fwd, 1, 0, 0, p.getId());
			sound(level, p.position(), SoundEvents.BREEZE_INHALE, 1.0F, 0.6F);
		}
		if (t == NekoRokuogan.BLAST) {
			blast(p, a);
		}
	}

	/** Centre de la cible tenue au tick t (monde) : tirée depuis sa place jusqu'au tick PULLED, puis la courbe de Blender. */
	private static Vec3 holdCenter(ServerPlayer p, Attack a, float t) {
		float[] h = rokuHold(a, Math.max(t, NekoRokuogan.PULLED));
		Vec3 c = a.local(p, h[0], h[1], h[2]);
		if (t < NekoRokuogan.PULLED && a.heldFrom != null) {
			double k = Mth.clamp((t - NekoRokuogan.GRAB + 1) / (double) (NekoRokuogan.PULLED - NekoRokuogan.GRAB + 1), 0.0, 1.0);
			c = a.heldFrom.lerp(c, k * k * (3 - 2 * k));
		}
		return c;
	}

	/** La queue tient la cible : son centre suit holdCenter (sans traverser de bloc), elle ne tombe pas. */
	private static void hold(ServerPlayer p, Attack a, int t) {
		LivingEntity e = a.held;
		Vec3 c = holdCenter(p, a, t);
		Vec3 to = new Vec3(c.x, Math.max(p.getY(), c.y - e.getBbHeight() * 0.5), c.z);
		AABB moved = e.getBoundingBox().move(to.subtract(e.position()));
		if (a.level.noCollision(e, moved)) {
			e.teleportTo(to.x, to.y, to.z);
		}
		e.setDeltaMovement(Vec3.ZERO);
		e.fallDistance = 0.0F;
		e.needsSync = true;
	}

	/**
	 * Les deux poings (les deux pattes avant du léopard) libèrent l'onde : la cible tenue encaisse tout, l'onde la traverse et
	 * frappe ce qui est derrière. Le léopard frappe plus fort à l'image (impact agrandi, c = 1 dans l'effet).
	 */
	private static void blast(ServerPlayer p, Attack a) {
		ServerLevel level = a.level;
		Vec3 fists = rokuStrike(p, a);
		LivingEntity held = a.held;
		boolean had = held != null && held.isAlive() && !held.isRemoved() && held.level() == level;
		a.held = null;
		if (had) {
			hurt(level, p, held, damage(p, ROKU_DAMAGE));
			knock(held, a.fwd, 3.0, 0.6);
		}
		double cos = Math.cos(Math.toRadians(ROKU_WAVE_CONE));
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(ROKU_WAVE_RANGE + 1), e -> canTarget(p, e))) {
			if (e == held) {
				continue;
			}
			Vec3 d = e.getBoundingBox().getCenter().subtract(fists);
			double dist = d.length();
			if (dist > ROKU_WAVE_RANGE + e.getBbWidth() * 0.5) {
				continue;
			}
			double along = d.dot(a.fwd);
			// dans le cône, ou tout contre les poings (les cibles collées sont toujours prises)
			if (along <= 0 || (along / Math.max(1.0E-4, dist) < cos && dist > 1.6)) {
				continue;
			}
			hurt(level, p, e, damage(p, ROKU_WAVE_DAMAGE));
			knock(e, a.fwd, 1.6, 0.35);
		}
		fx(level, NekoFxPayload.ROKU_BLAST, fists, a.fwd, ROKU_WAVE_RANGE, had ? 1 : 0, a.form == NekoForms.LEOPARD ? 1 : 0, p.getId());
		sound(level, fists, SoundEvents.GENERIC_EXPLODE.value(), 1.4F, 0.8F);
		sound(level, fists, SoundEvents.WARDEN_SONIC_BOOM, 1.2F, 1.3F);
		sound(level, fists, SoundEvents.PLAYER_ATTACK_STRONG, 1.0F, 0.6F);
	}

	// ------------------------------------------------------------------ balles et lames

	/** Balle d'air (Bachi) ou lame-oiseau (Gaichō) : avance à chaque tick, touche chaque cible une seule fois. */
	private static final class Shot {
		final ServerLevel level;
		final ServerPlayer owner;
		Vec3 pos;
		final Vec3 dir, lat;
		final double speed, range, half;
		final float damage;
		final boolean blade;
		int pierce;
		double traveled;
		final Set<Integer> hit = new HashSet<>();

		Shot(ServerLevel level, ServerPlayer owner, Vec3 pos, Vec3 dir, double speed, double range, double half, float roll, float damage,
				int pierce, boolean blade) {
			this.level = level;
			this.owner = owner;
			this.pos = pos;
			this.dir = dir;
			this.speed = speed;
			this.range = range;
			this.half = half;
			this.damage = damage;
			this.pierce = pierce;
			this.blade = blade;
			// axe des ailes : la droite (horizontale), inclinée du roulis autour de la direction (côté droit relevé si > 0)
			Vec3 side = new Vec3(-dir.z, 0, dir.x);
			side = side.lengthSqr() < 1.0E-6 ? new Vec3(1, 0, 0) : side.normalize();
			Vec3 up = side.cross(dir).normalize();
			double r = Math.toRadians(roll);
			this.lat = side.scale(Math.cos(r)).add(up.scale(Math.sin(r)));
		}

		boolean tick() {
			if (owner.isRemoved()) {
				return false;
			}
			int sub = (int) Math.ceil(speed / 0.5);
			double ds = speed / sub;
			for (int i = 0; i < sub; i++) {
				Vec3 next = pos.add(dir.scale(ds));
				BlockHitResult bh = level.clip(new ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
				Vec3 end = bh.getType() == HitResult.Type.MISS ? next : bh.getLocation();
				hitEntities(pos, end);
				if (pierce <= 0) {
					return false;
				}
				if (bh.getType() != HitResult.Type.MISS) {
					if (blade) {
						fx(level, NekoFxPayload.GAICHO_HIT, end, dir, half, 1, 0, owner.getId());
						sound(level, end, SoundEvents.PLAYER_ATTACK_SWEEP, 1.0F, 0.8F);
					} else {
						fx(level, NekoFxPayload.BACHI_HIT, end, dir, 1, 1, 0, owner.getId());
						sound(level, end, SoundEvents.STONE_HIT, 0.8F, 1.4F);
					}
					return false;
				}
				pos = next;
				traveled += ds;
				if (traveled >= range) {
					return false;
				}
			}
			return true;
		}

		private void hitEntities(Vec3 a, Vec3 b) {
			AABB sweep = new AABB(a, b).inflate(half + 1.0);
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, sweep, e -> canTarget(owner, e) && !hit.contains(e.getId()))) {
				if (!touches(e.getBoundingBox(), a, b)) {
					continue;
				}
				hit.add(e.getId());
				hurt(level, owner, e, damage);
				Vec3 c = e.getBoundingBox().getCenter();
				if (blade) {
					knock(e, dir, 1.1, 0.25);
					fx(level, NekoFxPayload.GAICHO_HIT, c, dir, half * 0.6, 0, 0, owner.getId());
					sound(level, c, SoundEvents.PLAYER_ATTACK_SWEEP, 1.0F, 1.2F);
					sound(level, c, SoundEvents.PLAYER_ATTACK_STRONG, 0.8F, 0.9F);
				} else {
					knock(e, dir, 0.35, 0.08);
					fx(level, NekoFxPayload.BACHI_HIT, closest(e.getBoundingBox(), a).add(dir.scale(0.1)), dir, 1, 0, 0, owner.getId());
					sound(level, c, SoundEvents.PLAYER_ATTACK_CRIT, 0.9F, 1.5F);
					pierce--;
					if (pierce <= 0) {
						return;
					}
				}
			}
		}

		private boolean touches(AABB box, Vec3 a, Vec3 b) {
			if (!blade) {
				return box.inflate(0.3).clip(a, b).isPresent() || box.inflate(0.3).contains(a);
			}
			AABB big = box.inflate(0.45);
			for (int k = -2; k <= 2; k++) {
				Vec3 o = lat.scale(half * k / 2.0);
				if (big.clip(a.add(o), b.add(o)).isPresent() || big.contains(a.add(o))) {
					return true;
				}
			}
			return false;
		}
	}

	private static double wallDistance(ServerLevel level, ServerPlayer p, Vec3 start, Vec3 dir, double range) {
		BlockHitResult bh = level.clip(new ClipContext(start, start.add(dir.scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		return bh.getType() == HitResult.Type.MISS ? range : bh.getLocation().distanceTo(start);
	}

	// ------------------------------------------------------------------ outils

	/** Dégâts réels : base x niveau du joueur x Haki de l'Armement (état réel vérifié au moment du coup). */
	private static float damage(ServerPlayer p, double base) {
		double d = base * (1.0 + Math.min(MAX_POWER_BONUS, ModAttachments.level(p).level() * POWER_PER_LEVEL));
		if (HakiData.has(p, HakiData.F_ARM)) {
			d *= HAKI_MULTIPLIER;
		}
		return (float) d;
	}

	/** Cible valable : vivante, pas le lanceur, pas un joueur en créatif / spectateur, pas un allié. */
	private static boolean canTarget(ServerPlayer owner, LivingEntity e) {
		return e != owner && e.isAlive() && !e.isRemoved() && !e.isSpectator() && !(e instanceof Player pl && pl.isCreative())
				&& !owner.isAlliedTo(e) && !e.isInvulnerable();
	}

	/** Chaque coup compte (le délai entre deux dégâts est remis à zéro : rafales). */
	private static void hurt(ServerLevel level, ServerPlayer owner, LivingEntity target, float damage) {
		target.setInvulnerableTime(0);
		target.damageCooldownTime = 0;
		target.hurtServer(level, level.damageSources().playerAttack(owner), damage);
	}

	private static void knock(LivingEntity target, Vec3 dir, double force, double up) {
		Vec3 d = new Vec3(dir.x, 0, dir.z);
		d = d.lengthSqr() < 1.0E-4 ? Vec3.ZERO : d.normalize();
		target.push(d.x * force, up, d.z * force);
		target.needsSync = true;
	}

	private static Vec3 closest(AABB b, Vec3 p) {
		return new Vec3(Mth.clamp(p.x, b.minX, b.maxX), Mth.clamp(p.y, b.minY, b.maxY), Mth.clamp(p.z, b.minZ, b.maxZ));
	}

	private static void fx(ServerLevel level, int kind, Vec3 pos, Vec3 v, double a, double b, double c, int owner) {
		NekoFxPayload pl = new NekoFxPayload(kind, pos.x, pos.y, pos.z, (float) v.x, (float) v.y, (float) v.z, (float) a, (float) b, (float) c, owner);
		for (ServerPlayer sp : level.players()) {
			if (sp.distanceToSqr(pos) <= FX_RANGE * FX_RANGE) {
				ServerPlayNetworking.send(sp, pl);
			}
		}
	}

	private static void sound(ServerLevel level, Vec3 at, SoundEvent s, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, s, SoundSource.PLAYERS, volume, pitch);
	}

	private static SoundEvent catHiss() {
		return SoundEvents.CAT_SOUNDS.get(net.minecraft.world.entity.animal.feline.CatSoundVariants.SoundSet.CLASSIC).adultSounds().hissSound().value();
	}
}
