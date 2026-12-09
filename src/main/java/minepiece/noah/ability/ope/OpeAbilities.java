package minepiece.noah.ability.ope;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import minepiece.noah.ability.DemonCurse;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.zushi.ZushiTerrain;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.network.OpeFxPayload;
import minepiece.noah.network.OpeSliceFxPayload;
import minepiece.noah.network.OpeSlicePayload;
import minepiece.noah.stats.StatSystem;
import minepiece.noah.world.shells.ShellsTownProtection;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Ope Ope no Mi (Trafalgar Law, Paramécia), d'après le wiki One Piece :
 * <ul>
 * <li>B : ROOM. Appui : un dôme bleu translucide s'ouvre autour de toi (10 blocs de rayon) ; tant que B est maintenue il
 * grandit jusqu'à 30 blocs ; relâché, il reste fixe à l'endroit où il a été ouvert. Il dure 40 s, ou jusqu'à un nouvel appui
 * sur B ; recharge 20 s après la fermeture. Les quatre techniques ne marchent que si toi ET ta cible êtes dedans ; dans la
 * ROOM, elles atteignent la cible quelle que soit la distance (sauf les deux coups portés à la main).</li>
 * <li>W Shambles : échange de place avec la créature visée ; sur un bloc, tu te téléportes dessus (échange avec l'air) ;
 * accroupi, tu échanges ta place avec le bloc visé.</li>
 * <li>X Takt (maintenue) : la cible, ou les blocs autour du point visé, s'élèvent puis suivent ton regard ; relâche pour
 * les lancer. Recharge au lancer.</li>
 * <li>C Counter Shock : décharge de défibrillateur à bout portant : gros dégâts, recul, étourdissement 2 s, arcs qui sautent
 * sur les voisins.</li>
 * <li>V Gamma Knife (coup ultime, cinématique) : une lance-éclair verte se forme dans ta main (tenue par le milieu), Law
 * bondit et la plante dans la poitrine de la cible figée ; des éclairs verts jaillissent de son corps et ses veines
 * deviennent vertes : dégâts de l'intérieur qui ignorent l'armure ; il lâche la lance, qui reste plantée et frappe encore
 * 3 fois (OpeGammaUlt ; cinématique faite dans Blender, client/ope/OpeGamma).</li>
 * <li>Découpe (passif, une épée en main, dans sa ROOM) : clic gauche maintenu, on déplace le regard pour tracer la coupe ;
 * au relâchement, tout ce qui est sur le tracé, jusqu'à la paroi de la ROOM, est coupé (OpeSlice) : arbres, murs, blocs ;
 * le sol n'est entaillé que sur 2 blocs. Les créatures touchées sont coupées en morceaux qui flottent (immobiles 3 s, 2 s
 * pour un joueur), puis se recollent avec de petits dégâts (OpeCut). Un simple clic reste un coup d'épée normal.</li>
 * </ul>
 * La ROOM est l'état synchronisé OpeState ; les effets passent par OpeFxPayload (client/ope/OpeFx).
 */
public final class OpeAbilities {
	/** Portée de réception des effets. */
	private static final double FX_RANGE = 128.0;

	// recharges (ticks) : DevilFruit.OPE_OPE_NO_MI les lit pour W, C, V ; Takt (X) lance la sienne au lancer
	/** Takt : durée maximale de maintien (5 s), puis lancer automatique. */
	private static final int TAKT_MAX_HOLD = 100;
	/** Takt : temps de la montée des objets avant qu'ils ne suivent le regard. */
	private static final int TAKT_LIFT_TICKS = 12;
	private static final int TAKT_MAX_BLOCKS = 9;
	private static final float TAKT_BLOCK_DAMAGE = 9.0F;
	private static final float TAKT_SLAM_DAMAGE = 8.0F;
	/** Coup de regard vers le bas qui plaque au sol : au moins tant de degrés en deux ticks. */
	private static final float TAKT_FLICK = 22.0F;

	private static final float SHOCK_DAMAGE = 12.0F;
	private static final float SHOCK_CHAIN_DAMAGE = 5.0F;
	private static final double SHOCK_REACH = 4.5;

	private static final double GAMMA_REACH = 5.5;

	/** Découpe : créatures coupées au plus par coupe, et marge autour d'elles (c'est une lame, pas un fil). */
	private static final int SLICE_MAX_TARGETS = 12;
	private static final double SLICE_MARGIN = 0.3;
	/** Découpe : blocs coupés qui font des éclats et du bruit (les autres disparaissent sans, pour ne pas tout noyer). */
	private static final int SLICE_MAX_BREAK_FX = 160;
	/** Découpe : dernière coupe, par joueur. */
	private static final Map<UUID, Long> LAST_SLICE = new HashMap<>();

	/** Takt en cours, par lanceur. */
	private static final Map<UUID, Takt> TAKT = new HashMap<>();
	/** Objets et créatures lancés par Takt (dégâts à l'impact). */
	private static final List<Thrown> THROWN = new ArrayList<>();

	private OpeAbilities() {}

	public static void init() {
		OpeState.TYPE.identifier();   // l'attachement est créé ici, au démarrage, côté client comme côté serveur
		OpeSounds.init();
		PayloadTypeRegistry.clientboundPlay().register(OpeFxPayload.TYPE, OpeFxPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(OpeSliceFxPayload.TYPE, OpeSliceFxPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(OpeSlicePayload.TYPE, OpeSlicePayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(OpeSlicePayload.TYPE, (payload, context) -> slice(context.player(), payload.dirs()));
		OpeCut.init();
		OpeFloat.init();
		ServerTickEvents.END_SERVER_TICK.register(OpeAbilities::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			TAKT.clear();
			THROWN.clear();
			OpeGammaUlt.clear();
			LAST_SLICE.clear();
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.getPlayer()));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				forget(player);
			}
		});
		ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, origin, destination) -> forget(player));
	}

	// ================================================================== ROOM (touche B)

	/** Touche B : appui = ouvrir (ou fermer) la ROOM ; relâchement = fixer sa taille. */
	public static void roomKey(ServerPlayer p, boolean pressed) {
		if (p.getAttached(ModAttachments.FRUIT) != DevilFruit.OPE_OPE_NO_MI || !(p.level() instanceof ServerLevel level)) {
			return;
		}
		long now = level.getGameTime();
		OpeState s = state(p);
		if (!pressed) {
			if (s.open() && s.growing()) {
				float r = s.radiusAt(now);
				set(p, new OpeState(true, s.x(), s.y(), s.z(), r, s.growStart(), false, r, s.end(), 0L, s.cooldownEnd(), s.held()));
				sound(level, p.position(), OpeSounds.ROOM_SET, 0.8F, 1.0F);
			}
			return;
		}
		if (!p.isAlive() || p.isSpectator() || minepiece.noah.ability.goro.GoroAbilities.isKo(p.getUUID())) {
			return;
		}
		if (DemonCurse.isSuppressed(p)) {
			msg(p, "Malédiction du Démon : ton fruit est scellé.");
			return;
		}
		if (s.open() && s.growing()) {
			return;   // B toujours tenu (répétition du clavier) : la ROOM grandit encore, on ne la ferme pas
		}
		if (s.open()) {
			close(p, level, now);
			msg(p, "§bROOM fermée");
			return;
		}
		if (now < s.cooldownEnd()) {
			msg(p, "§bROOM : encore " + (s.cooldownEnd() - now + 19) / 20 + " s");
			return;
		}
		Vec3 c = p.position();
		set(p, new OpeState(true, c.x, c.y, c.z, OpeState.MIN_RADIUS, now, true, OpeState.MIN_RADIUS, now + OpeState.DURATION, 0L, 0L, List.of()));
		sound(level, c, OpeSounds.ROOM_OPEN, 1.2F, 1.0F);
		fx(level, OpeFxPayload.ROOM_OPEN, hand(p), Vec3.ZERO, 0, 0, p.getId(), -1);
		msg(p, "§b« ROOM »");
	}

	/** ROOM du joueur (OpeState.NONE s'il n'en a jamais eu). */
	public static OpeState state(Entity p) {
		OpeState s = p.getAttached(OpeState.TYPE);
		return s == null ? OpeState.NONE : s;
	}

	private static void set(ServerPlayer p, OpeState s) {
		p.setAttached(OpeState.TYPE, s);
	}

	/** Ferme la ROOM (fondu côté client), lâche ce que Takt tenait et lance la recharge de la ROOM. */
	private static void close(ServerPlayer p, ServerLevel level, long now) {
		OpeState s = state(p);
		if (!s.open()) {
			return;
		}
		dropTakt(p, false);
		float r = s.radiusAt(now);
		set(p, new OpeState(false, s.x(), s.y(), s.z(), r, s.growStart(), false, r, s.end(), now, now + OpeState.COOLDOWN, List.of()));
		sound(level, p.position(), OpeSounds.ROOM_CLOSE, 0.9F, 1.0F);
		fx(level, OpeFxPayload.ROOM_CLOSE, s.center(), Vec3.ZERO, r, 0, p.getId(), -1);
	}

	/** Vérifie que le joueur a une ROOM ouverte et qu'il est dedans ; sinon le lui dit et renvoie null. */
	private static OpeState requireRoom(ServerPlayer p, long now) {
		OpeState s = state(p);
		if (!s.open()) {
			msg(p, "§bIl te faut une ROOM : appuie sur B");
			return null;
		}
		if (!s.contains(p.position(), now)) {
			msg(p, "§bTu es sorti de ta ROOM");
			return null;
		}
		return s;
	}

	// ================================================================== techniques

	/** W / X / C / V. Renvoie vrai si la technique part (FruitAbilities lance alors la recharge, sauf Takt). */
	public static boolean cast(ServerPlayer p, ServerLevel level, int slot) {
		if (OpeGammaUlt.busy(p)) {
			return false;   // en plein Gamma Knife
		}
		return switch (slot) {
			case 0 -> shambles(p, level);
			case 1 -> taktStart(p, level);
			case 2 -> counterShock(p, level);
			case 3 -> gammaKnife(p, level);
			default -> false;
		};
	}

	/** Touche relâchée : Takt (X) lance ce qu'il tient. */
	public static void release(ServerPlayer p, int slot) {
		if (slot == 1) {
			taktRelease(p);
		}
	}

	/** Takt lance sa recharge au lancer. */
	public static boolean delayedCooldown(int slot) {
		return slot == 1;
	}

	// ---- W : Shambles

	private static boolean shambles(ServerPlayer p, ServerLevel level) {
		long now = level.getGameTime();
		OpeState s = requireRoom(p, now);
		if (s == null) {
			return false;
		}
		Aim aim = aim(p, level, s, OpeState.MAX_RADIUS * 2.0, 0.05, false);
		Vec3 from = p.position();
		float mySize = p.getBbWidth();
		if (aim.entity() != null) {
			Entity e = aim.entity();
			Vec3 there = e.position();
			moveTo(e, from);
			moveTo(p, there);
			fx(level, OpeFxPayload.SHAMBLES, from.add(0, e.getBbHeight() * 0.5, 0), Vec3.ZERO, Math.max(0.8F, e.getBbWidth()), e.getBbHeight(), p.getId(), e.getId());
			fx(level, OpeFxPayload.SHAMBLES, there.add(0, p.getBbHeight() * 0.5, 0), Vec3.ZERO, Math.max(0.8F, mySize), p.getBbHeight(), p.getId(), p.getId());
			sound(level, from, OpeSounds.SHAMBLES, 1.0F, 1.0F);
			sound(level, there, OpeSounds.SHAMBLES, 1.0F, 1.1F);
			return true;
		}
		if (aim.block() != null && s.contains(aim.block().getLocation(), now)) {
			BlockHitResult bh = aim.block();
			if (p.isShiftKeyDown()) {
				return swapWithBlock(p, level, s, bh.getBlockPos(), now);
			}
			Vec3 dest = standingSpot(p, level, s, bh, now);
			if (dest == null) {
				msg(p, "§bShambles : pas de place à cet endroit");
				return false;
			}
			moveTo(p, dest);
			shamblesFx(level, p, from, dest);
			return true;
		}
		// rien de visé : on se place au point visé, juste avant la paroi de la ROOM
		Vec3 eye = p.getEyePosition();
		Vec3 look = p.getLookAngle();
		double reach = Math.max(2.0, exit(s, eye, look, now) - 1.5);
		Vec3 dest = eye.add(look.scale(reach)).subtract(0, p.getEyeHeight(), 0);
		if (!level.noCollision(p, p.getDimensions(p.getPose()).makeBoundingBox(dest)) || !s.contains(dest, now)) {
			msg(p, "§bShambles : rien à échanger ici");
			return false;
		}
		moveTo(p, dest);
		shamblesFx(level, p, from, dest);
		return true;
	}

	private static void shamblesFx(ServerLevel level, ServerPlayer p, Vec3 from, Vec3 to) {
		float h = p.getBbHeight();
		fx(level, OpeFxPayload.SHAMBLES, from.add(0, h * 0.5, 0), Vec3.ZERO, 0.9F, h, p.getId(), -1);
		fx(level, OpeFxPayload.SHAMBLES, to.add(0, h * 0.5, 0), Vec3.ZERO, 0.9F, h, p.getId(), p.getId());
		sound(level, from, OpeSounds.SHAMBLES, 1.0F, 1.0F);
		sound(level, to, OpeSounds.SHAMBLES, 1.0F, 1.1F);
	}

	/** Accroupi : le bloc visé prend ta place, tu prends la sienne. */
	private static boolean swapWithBlock(ServerPlayer p, ServerLevel level, OpeState s, BlockPos bp, long now) {
		BlockState st = level.getBlockState(bp);
		BlockPos feet = p.blockPosition();
		if (!liftable(level, bp, st) || !p.mayBuild() || !level.mayInteract(p, bp) || !level.mayInteract(p, feet)) {
			msg(p, "§bShambles : ce bloc ne peut pas être échangé");
			return false;
		}
		BlockPos above = bp.above();
		if (feet.equals(bp) || feet.equals(above) || !level.getBlockState(feet).canBeReplaced()
				|| !level.getBlockState(above).getCollisionShape(level, above).isEmpty()) {
			msg(p, "§bShambles : pas de place pour l'échange");
			return false;
		}
		Vec3 from = p.position();
		Vec3 dest = Vec3.atBottomCenterOf(bp);
		level.setBlock(bp, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		moveTo(p, dest);
		level.setBlock(feet, st, Block.UPDATE_ALL);
		fx(level, OpeFxPayload.SHAMBLES, Vec3.atCenterOf(feet), Vec3.ZERO, 1.05F, 1.05F, p.getId(), -1);
		fx(level, OpeFxPayload.SHAMBLES, dest.add(0, p.getBbHeight() * 0.5, 0), Vec3.ZERO, 0.9F, p.getBbHeight(), p.getId(), p.getId());
		sound(level, from, OpeSounds.SHAMBLES, 1.0F, 1.0F);
		sound(level, dest, OpeSounds.SHAMBLES, 1.0F, 1.1F);
		return true;
	}

	/** Où se tenir sur (ou contre) le bloc visé : face du dessus = au point visé ; sinon devant la face. Null : pas de place. */
	private static Vec3 standingSpot(ServerPlayer p, ServerLevel level, OpeState s, BlockHitResult bh, long now) {
		Direction face = bh.getDirection();
		Vec3 base = face == Direction.UP ? bh.getLocation() : Vec3.atBottomCenterOf(bh.getBlockPos().relative(face));
		double[] tries = face == Direction.DOWN ? new double[] {-1.0, 0.0, -2.0} : new double[] {0.0, 1.0, -1.0};
		for (double dy : tries) {
			Vec3 f = base.add(0, dy, 0);
			if (s.contains(f, now) && level.noCollision(p, p.getDimensions(p.getPose()).makeBoundingBox(f))) {
				return f;
			}
		}
		return null;
	}

	// ---- X : Takt

	private static boolean taktStart(ServerPlayer p, ServerLevel level) {
		if (TAKT.containsKey(p.getUUID())) {
			return false;
		}
		long now = level.getGameTime();
		OpeState s = requireRoom(p, now);
		if (s == null) {
			return false;
		}
		Aim aim = aim(p, level, s, OpeState.MAX_RADIUS * 2.0, 0.06, false);
		List<Held> held = new ArrayList<>();
		// un morceau détaché par la découpe (haut d'arbre, pan de mur...) : Takt le prend en entier, sans le déformer
		OpeFloat.Group piece = aim.entity() == null ? null : OpeFloat.find(aim.entity());
		if (piece != null) {
			for (FallingBlockEntity fb : piece.pieces()) {
				if (!fb.isRemoved()) {
					held.add(new Held(fb, true));
				}
			}
			OpeFloat.take(piece);
		} else if (aim.entity() != null) {
			Entity e = aim.entity();
			held.add(new Held(e, e.isNoGravity()));
			// d'autres créatures tout près de la cible montent avec elle (Law en soulève plusieurs d'un geste)
			for (LivingEntity o : level.getEntitiesOfClass(LivingEntity.class, e.getBoundingBox().inflate(2.5),
					o -> o != p && o != e && o.isAlive() && !o.isSpectator() && s.contains(o.position(), now) && !isHeld(o))) {
				if (held.size() >= 3) {
					break;
				}
				held.add(new Held(o, o.isNoGravity()));
			}
		} else if (aim.block() != null && s.contains(aim.block().getLocation(), now) && p.mayBuild()) {
			BlockPos c = aim.block().getBlockPos();
			List<BlockPos> cand = new ArrayList<>();
			for (int dy = 0; dy >= -1; dy--) {
				for (int dx = -1; dx <= 1; dx++) {
					for (int dz = -1; dz <= 1; dz++) {
						cand.add(c.offset(dx, dy, dz));
					}
				}
			}
			// la couche du dessus d'abord (un 3x3 qui se décolle), puis celle du dessous si la première ne suffit pas
			cand.sort((a, b) -> a.getY() != b.getY() ? Integer.compare(b.getY(), a.getY()) : Double.compare(a.distSqr(c), b.distSqr(c)));
			for (BlockPos bp : cand) {
				if (held.size() >= TAKT_MAX_BLOCKS) {
					break;
				}
				BlockState st = level.getBlockState(bp);
				if (!liftable(level, bp, st) || !level.mayInteract(p, bp) || !s.contains(Vec3.atCenterOf(bp), now)) {
					continue;
				}
				// seulement les blocs dégagés par le dessus (ou celui visé) : pas de trou au milieu du terrain
				if (!bp.equals(c) && !level.getBlockState(bp.above()).getCollisionShape(level, bp.above()).isEmpty()
						&& !cand.contains(bp.above())) {
					continue;
				}
				FallingBlockEntity fb = FallingBlockEntity.fall(level, bp, st);
				fb.dropItem = false;
				fb.disableDrop();
				fb.setNoGravity(true);
				fb.setDeltaMovement(0, 0.2, 0);
				fb.needsSync = true;
				held.add(new Held(fb, false));
			}
		}
		if (held.isEmpty()) {
			msg(p, "§bTakt : rien à soulever dans ta ROOM");
			return false;
		}
		Vec3 centroid = Vec3.ZERO;
		for (Held h : held) {
			centroid = centroid.add(h.e.position());
		}
		centroid = centroid.scale(1.0 / held.size());
		Takt t = new Takt(p, level, now, centroid, Mth.clamp(p.getEyePosition().distanceTo(centroid), 4.0, 16.0));
		t.piece = piece != null;
		List<Integer> ids = new ArrayList<>();
		for (Held h : held) {
			h.offset = h.e.position().subtract(centroid).scale(h.e instanceof FallingBlockEntity ? 1.0 : 1.3);
			if (!(h.e instanceof FallingBlockEntity)) {
				h.e.setNoGravity(true);
			}
			t.held.add(h);
			ids.add(h.e.getId());
			if (!t.piece || ids.size() % 4 == 1) {   // un morceau entier : quelques anneaux, pas un par bloc
				fx(level, OpeFxPayload.TAKT_LIFT, h.e.position(), Vec3.ZERO, h.e.getBbWidth(), 0, p.getId(), h.e.getId());
			}
		}
		TAKT.put(p.getUUID(), t);
		set(p, s.withHeld(ids));
		sound(level, centroid, OpeSounds.TAKT_LIFT, 1.0F, 1.0F);
		return true;
	}

	private static void taktRelease(ServerPlayer p) {
		Takt t = TAKT.get(p.getUUID());
		if (t == null) {
			return;
		}
		ServerLevel level = t.level;
		long now = level.getGameTime();
		Vec3 look = p.getLookAngle();
		// point visé (créature, bloc, sinon loin devant) : chaque objet part droit dessus, d'où qu'il flotte
		// (visée calculée avant de retirer le Takt : ce qu'il tient ne peut pas être sa propre cible)
		Vec3 target = p.getEyePosition().add(look.scale(40.0));
		OpeState s = state(p);
		if (s.open()) {
			Aim aim = aim(p, level, s, 40.0, 0.08, true);
			if (aim.entity() != null) {
				target = aim.entity().getBoundingBox().getCenter();
			} else if (aim.block() != null) {
				target = aim.block().getLocation();
			}
		}
		TAKT.remove(p.getUUID());
		// morceau détaché (arbre, pan de mur) : il frappe d'un bloc, chaque créature une seule fois, mais plus fort
		Set<Integer> pieceHits = new HashSet<>();
		float pieceDamage = TAKT_BLOCK_DAMAGE * (t.held.size() >= 8 ? 1.4F : 1.15F);
		// tout ce qui part de ce geste ne creuse qu'un cratère, d'autant plus large que ce qui était tenu est gros
		float mass = 0.0F;
		for (Held h : t.held) {
			if (!h.e.isRemoved()) {
				mass += OpeCrater.mass(h.e);
			}
		}
		OpeCrater.Slam slam = new OpeCrater.Slam(p, mass);
		for (Held h : t.held) {
			if (h.e.isRemoved()) {
				continue;
			}
			boolean block = h.e instanceof FallingBlockEntity;
			if (!block) {
				h.e.setNoGravity(h.noGravity);
			}
			Vec3 dir = target.subtract(h.e.getBoundingBox().getCenter());
			if (dir.lengthSqr() < 2.25 || dir.normalize().dot(look) < 0.2) {
				dir = look;   // cible collée ou derrière l'objet : droit devant
			}
			Vec3 v = dir.normalize().scale(block ? 2.3 : 1.9).add(0, block ? 0.0 : 0.12, 0);
			push(h.e, v);
			THROWN.add(t.piece ? new Thrown(h.e, p, now, block, pieceHits, pieceDamage, slam)
					: new Thrown(h.e, p, now, block, new HashSet<>(), TAKT_BLOCK_DAMAGE, slam));
		}
		set(p, state(p).withHeld(List.of()));
		FruitAbilities.startCooldown(p, 1, DevilFruit.OPE_OPE_NO_MI.cooldownTicks(1));
		sound(level, t.centroid, OpeSounds.TAKT_THROW, 1.1F, 1.0F);
		fx(level, OpeFxPayload.TAKT_THROW, t.centroid, look, 0, 0, p.getId(), -1);
	}

	/** Lâche ce que Takt tenait, sans lancer (ROOM fermée, mort, déconnexion). */
	private static void dropTakt(ServerPlayer p, boolean cooldown) {
		Takt t = TAKT.remove(p.getUUID());
		if (t == null) {
			return;
		}
		for (Held h : t.held) {
			if (h.e.isRemoved()) {
				continue;
			}
			if (h.e instanceof FallingBlockEntity fb) {
				fb.setNoGravity(false);
				fb.noPhysics = false;
				THROWN.add(new Thrown(fb, p, t.level.getGameTime(), true));
			} else {
				h.e.setNoGravity(h.noGravity);
			}
		}
		if (cooldown) {
			FruitAbilities.startCooldown(p, 1, DevilFruit.OPE_OPE_NO_MI.cooldownTicks(1));
		}
	}

	private static boolean isHeld(Entity e) {
		for (Takt t : TAKT.values()) {
			for (Held h : t.held) {
				if (h.e == e) {
					return true;
				}
			}
		}
		return false;
	}

	private static void tickTakt(long now) {
		List<ServerPlayer> dropped = new ArrayList<>();
		List<ServerPlayer> released = new ArrayList<>();
		for (Takt t : TAKT.values()) {
			ServerPlayer p = t.owner;
			OpeState s = state(p);
			if (p.isRemoved() || !p.isAlive() || p.level() != t.level || !s.open()) {
				dropped.add(p);
				continue;
			}
			long age = now - t.start;
			if (age >= TAKT_MAX_HOLD) {
				released.add(p);   // maintenu trop longtemps : lancer automatique
				continue;
			}
			// coup de regard vers le bas (taper au sol) : Takt plaque d'un coup ce qu'il tient là où l'on regarde
			float pitch = p.getXRot();
			boolean flick = age > TAKT_LIFT_TICKS && !Float.isNaN(t.pitch2) && pitch - t.pitch2 >= TAKT_FLICK && pitch > 20.0F;
			t.pitch2 = t.pitch1;
			t.pitch1 = pitch;
			if (flick) {
				released.add(p);
				continue;
			}
			Vec3 eye = p.getEyePosition();
			Vec3 gaze = eye.add(p.getLookAngle().scale(t.dist));
			Vec3 lifted = t.base.add(0, 2.5 * smooth(Math.min(1.0, age / (double) TAKT_LIFT_TICKS)), 0);
			double follow = smooth(Mth.clamp((age - TAKT_LIFT_TICKS) / 8.0, 0.0, 1.0));
			Vec3 goal = lifted.lerp(gaze, follow);
			// les objets restent dans la ROOM
			double r = s.radiusAt(now) - 1.0;
			Vec3 fromC = goal.subtract(s.center());
			if (fromC.length() > r) {
				goal = s.center().add(fromC.normalize().scale(r));
			}
			if (t.piece) {
				// un morceau entier (arbre, pan de mur) ne s'enfonce pas dans le sol : son bloc le plus bas reste au-dessus du terrain
				double low = 0.0;
				for (Held h : t.held) {
					low = Math.min(low, h.offset.y);
				}
				int ground = t.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(goal.x), Mth.floor(goal.z));
				if (goal.y + low < ground + 0.1) {
					goal = new Vec3(goal.x, ground + 0.1 - low, goal.z);
				}
			}
			t.centroid = t.centroid.lerp(goal, 0.35);
			for (Held h : t.held) {
				if (h.e.isRemoved()) {
					continue;
				}
				Vec3 want = t.centroid.add(h.offset);
				Vec3 v = want.subtract(h.e.position()).scale(0.5);
				if (v.length() > 1.6) {
					v = v.normalize().scale(1.6);
				}
				if (frozen(h.e)) {
					h.e.move(MoverType.SELF, v);   // mob sans IA (Haki des Rois, glace…) : il ne suit pas sa vitesse
				} else {
					push(h.e, v);
				}
				h.e.resetFallDistance();
			}
		}
		for (ServerPlayer p : dropped) {
			dropTakt(p, true);
		}
		for (ServerPlayer p : released) {
			taktRelease(p);
		}
	}

	private static void tickThrown(long now) {
		for (Iterator<Thrown> it = THROWN.iterator(); it.hasNext();) {
			Thrown th = it.next();
			Entity e = th.e;
			if (e.isRemoved() || !(e.level() instanceof ServerLevel level)) {
				it.remove();
				continue;
			}
			long age = now - th.born;
			Vec3 v = e.getDeltaMovement();
			if (!th.block && frozen(e)) {
				// mob sans IA : on fait le vol nous-mêmes (pesanteur, frottement de l'air, collisions)
				v = v.add(0, -0.08, 0).scale(0.98);
				e.move(MoverType.SELF, v);
				e.setDeltaMovement(v);
			}
			// vitesse au moment du choc : celle d'avant la collision (le sol vient d'annuler la chute)
			Vec3 fast = th.lastV.lengthSqr() > v.lengthSqr() ? th.lastV : v;
			th.lastV = v;
			// créatures percutées en vol
			boolean hit = false;
			AABB box = e.getBoundingBox().inflate(0.35).expandTowards(v);
			for (LivingEntity o : level.getEntitiesOfClass(LivingEntity.class, box,
					o -> o != th.owner && o != e && o.isAlive() && !o.isSpectator() && !th.hit.contains(o.getId()))) {
				th.hit.add(o.getId());
				o.hurtServer(level, level.damageSources().playerAttack(th.owner), th.block ? th.blockDamage : TAKT_SLAM_DAMAGE * 0.75F);
				Vec3 d = new Vec3(v.x, 0, v.z);
				if (d.lengthSqr() > 1.0E-4) {
					o.push(d.normalize().x * 0.9, 0.35, d.normalize().z * 0.9);
					o.needsSync = true;
				}
				fx(level, OpeFxPayload.TAKT_HIT, o.getBoundingBox().getCenter(), v, o.getBbWidth(), 0, th.owner.getId(), o.getId());
				hit = true;
				if (th.block) {
					break;
				}
			}
			if (th.block && e instanceof FallingBlockEntity fb) {
				boolean blocked = !level.noCollision(fb, fb.getBoundingBox().move(v)) || fb.onGround();
				if (blocked && !hit && age <= 80) {
					crater(level, th, fb, fast);   // premier bloc du lancer qui touche le terrain : le cratère
				}
				if (hit || blocked || age > 80) {
					shatter(level, fb);
					it.remove();
				}
				continue;
			}
			// créature lancée : elle s'écrase contre le sol ou un mur
			if (age > 2 && (e.horizontalCollision || e.onGround()) && e instanceof LivingEntity le) {
				double speed = v.length();
				le.hurtServer(level, level.damageSources().playerAttack(th.owner), TAKT_SLAM_DAMAGE * (float) Math.min(1.0, 0.4 + speed));
				fx(level, OpeFxPayload.TAKT_HIT, le.getBoundingBox().getCenter(), v, le.getBbWidth(), 1, th.owner.getId(), le.getId());
				crater(level, th, le, fast);
				it.remove();
				continue;
			}
			if (age > 60 || !(e instanceof LivingEntity)) {
				it.remove();
			}
		}
	}

	/** Premier impact d'un lancer contre le terrain : il creuse le cratère (une seule fois par geste, et à bonne vitesse). */
	private static void crater(ServerLevel level, Thrown th, Entity e, Vec3 v) {
		if (th.slam == null || th.slam.done || v.length() < 0.5 || th.owner.isRemoved()) {
			return;
		}
		BlockHitResult hit = OpeCrater.surface(level, e, v);
		if (hit == null) {
			return;
		}
		th.slam.done = true;
		OpeCrater.blast(level, th.slam, hit, e);
	}

	private static void shatter(ServerLevel level, FallingBlockEntity fb) {
		level.levelEvent(2001, fb.blockPosition(), Block.getId(fb.getBlockState()));   // éclats et bruit du bloc
		fx(level, OpeFxPayload.TAKT_HIT, fb.position().add(0, 0.5, 0), fb.getDeltaMovement(), 1.0F, 0, -1, -1);
		fb.discard();
	}

	// ---- C : Counter Shock

	private static boolean counterShock(ServerPlayer p, ServerLevel level) {
		long now = level.getGameTime();
		OpeState s = requireRoom(p, now);
		if (s == null) {
			return false;
		}
		Aim aim = aim(p, level, s, SHOCK_REACH, 0.45, true);
		if (!(aim.entity() instanceof LivingEntity t)) {
			msg(p, "§bCounter Shock : personne à portée de main");
			return false;
		}
		Vec3 hand = hand(p);
		Vec3 at = t.getBoundingBox().getCenter();
		t.hurtServer(level, level.damageSources().playerAttack(p), SHOCK_DAMAGE);
		stun(t, 40);
		Vec3 dir = at.subtract(p.position());
		dir = new Vec3(dir.x, 0, dir.z);
		if (dir.lengthSqr() > 1.0E-4) {
			dir = dir.normalize();
			t.push(dir.x * 1.3, 0.3, dir.z * 1.3);
			t.needsSync = true;
		}
		fx(level, OpeFxPayload.SHOCK, hand, at, t.getBbHeight(), 0, p.getId(), t.getId());
		// la décharge saute sur les créatures voisines
		int chained = 0;
		for (LivingEntity o : level.getEntitiesOfClass(LivingEntity.class, t.getBoundingBox().inflate(4.5),
				o -> o != p && o != t && o.isAlive() && !o.isSpectator() && s.contains(o.position(), now))) {
			if (chained++ >= 3) {
				break;
			}
			o.hurtServer(level, level.damageSources().playerAttack(p), SHOCK_CHAIN_DAMAGE);
			stun(o, 20);
			fx(level, OpeFxPayload.SHOCK_CHAIN, at, o.getBoundingBox().getCenter(), o.getBbHeight(), 0, p.getId(), o.getId());
		}
		sound(level, at, OpeSounds.COUNTER_SHOCK, 1.2F, 1.0F);
		return true;
	}

	/** Étourdi : presque immobile et sans force (2 s pour la cible, 1 s pour les voisins). */
	private static void stun(LivingEntity t, int ticks) {
		t.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ticks, 6, false, true, true));
		t.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, ticks + 20, 1, false, true, true));
		if (t instanceof Mob m) {
			m.getNavigation().stop();
		}
	}

	// ---- V : Gamma Knife

	private static boolean gammaKnife(ServerPlayer p, ServerLevel level) {
		long now = level.getGameTime();
		OpeState s = requireRoom(p, now);
		if (s == null) {
			return false;
		}
		Aim aim = aim(p, level, s, GAMMA_REACH, 0.4, true);
		if (!(aim.entity() instanceof LivingEntity t)) {
			msg(p, "§bGamma Knife : personne à portée de main");
			return false;
		}
		// cinématique : Law bondit et plante la lame (OpeGammaUlt ; le client joue l'animation faite dans Blender)
		OpeGammaUlt.start(p, t, level);
		return true;
	}

	// ================================================================== découpe (passif : épée en main, dans la ROOM)

	/**
	 * Découpe : le joueur a tenu le clic gauche avec une épée dans sa ROOM en déplaçant son regard (dirs = directions notées
	 * pendant le tracé). La surface balayée par des rayons partis de son œil dans ces directions, jusqu'à la paroi de la ROOM,
	 * coupe tout ce qu'elle traverse (OpeSlice) : les blocs disparaissent (le sol n'est entaillé que sur 2 blocs), les
	 * créatures sont coupées en morceaux (OpeCut). Recharge OpeSlice.COOLDOWN.
	 */
	public static void slice(ServerPlayer p, List<Vec3> raw) {
		if (p.getAttached(ModAttachments.FRUIT) != DevilFruit.OPE_OPE_NO_MI || p.isSpectator() || !p.isAlive() || DemonCurse.isSuppressed(p)
				|| !(p.level() instanceof ServerLevel level) || !StatSystem.isSword(p.getMainHandItem())) {
			return;
		}
		long now = level.getGameTime();
		OpeState s = state(p);
		if (!s.open() || !s.contains(p.position(), now)) {
			return;
		}
		Long last = LAST_SLICE.get(p.getUUID());
		if (last != null && now >= last && now - last < OpeSlice.COOLDOWN) {
			return;
		}
		List<Vec3> dirs = OpeSlice.clean(raw);
		if (dirs.size() < 2 || OpeSlice.sweep(dirs) < OpeSlice.MIN_SWEEP) {
			return;
		}
		LAST_SLICE.put(p.getUUID(), now);
		p.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);   // les autres joueurs voient le bras balancer
		Vec3 eye = p.getEyePosition();
		double far = Math.max(4.0, 2.0 * s.radiusAt(now));
		List<Vec3> rays = OpeSlice.densify(dirs, OpeSlice.SPACING / far, OpeSlice.MAX_RAYS);
		// ce que chaque rayon coupe, et où il s'arrête
		Set<BlockPos> blocks = new LinkedHashSet<>();
		double[] reach = new double[rays.size()];
		for (int i = 0; i < rays.size(); i++) {
			Vec3 d = rays.get(i);
			double max = OpeSlice.exit(s, eye, d, now);
			reach[i] = max < 0.3 ? 0.0 : OpeSlice.march(level, eye, d, max, pos -> {
				if (blocks.size() < OpeSlice.MAX_BLOCKS) {
					blocks.add(pos);
				}
			});
		}
		// créatures sur la coupe (un peu de marge : c'est une lame, pas un fil)
		double r = s.radiusAt(now);
		List<LivingEntity> hits = new ArrayList<>();
		List<Vec3> hitAt = new ArrayList<>();
		List<Vec3> hitDir = new ArrayList<>();
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(s.center(), s.center()).inflate(r + 1.0),
				e -> e != p && e.isAlive() && !e.isSpectator() && !(e instanceof ArmorStand) && s.contains(e.position(), now)
						&& !(e instanceof Player pl && pl.isCreative()))) {
			AABB box = e.getBoundingBox().inflate(SLICE_MARGIN);
			for (int i = 0; i < rays.size(); i++) {
				if (reach[i] < 0.3) {
					continue;
				}
				Vec3 end = eye.add(rays.get(i).scale(reach[i]));
				Optional<Vec3> at = box.contains(eye) ? Optional.of(box.getCenter()) : box.clip(eye, end);
				if (at.isPresent()) {
					hits.add(e);
					hitAt.add(at.get());
					hitDir.add(rays.get(i));
					break;
				}
			}
		}
		int n = 0;
		Integer[] order = new Integer[hits.size()];
		for (int i = 0; i < order.length; i++) {
			order[i] = i;
		}
		java.util.Arrays.sort(order, Comparator.comparingDouble(i -> hits.get(i).distanceToSqr(eye)));
		for (int i : order) {
			if (n++ >= SLICE_MAX_TARGETS) {
				break;
			}
			LivingEntity e = hits.get(i);
			OpeCut.cut(p, e, now);
			fx(level, OpeFxPayload.CUT, hitAt.get(i), hitDir.get(i), e.getBbHeight(), e.getBbWidth(), p.getId(), e.getId());
		}
		// blocs : coupés net (pas de butin pour le sol entaillé, ni en créatif) ; jamais les blocs à contenu (coffres...),
		// ni les zones protégées (spawn, village de départ, îles de progression, droits de construction)
		boolean drops = !p.preventsBlockDrops();
		int cut = 0, breakFx = 0;
		Set<BlockPos> removed = new HashSet<>();
		for (BlockPos pos : blocks) {
			BlockState st = level.getBlockState(pos);
			if (st.isAir() || st.liquid() || st.hasBlockEntity() || OpeSlice.stops(level, pos, st)
					|| ShellsTownProtection.isProtected(level, pos) || !ZushiTerrain.allowed(level, pos, p)) {
				continue;
			}
			boolean ground = st.is(OpeSlice.GROUND);
			if (breakFx < SLICE_MAX_BREAK_FX && (cut < 60 || cut % 4 == 0)) {
				level.levelEvent(2001, pos, Block.getId(st));   // éclats et bruit du bloc cassé
				breakFx++;
			}
			if (drops && !ground) {
				Block.dropResources(st, level, pos, null, p, ItemStack.EMPTY);
			}
			level.setBlock(pos, st.getFluidState().createLegacyBlock(), Block.UPDATE_ALL);
			removed.add(pos);
			cut++;
		}
		// ce qui ne tient plus au sol flotte dans la ROOM (haut des arbres, des murs...) : Takt peut l'attraper
		OpeFloat.detach(level, p, s, now, removed);
		// effet : la lame balaie la surface, de la main jusqu'au bout de la coupe
		List<Vec3> ends = new ArrayList<>();
		int step = Math.max(1, (rays.size() + OpeSliceFxPayload.MAX - 2) / (OpeSliceFxPayload.MAX - 1));
		for (int i = 0; i < rays.size(); i += step) {
			ends.add(eye.add(rays.get(i).scale(reach[i])));
		}
		int lastRay = rays.size() - 1;
		if (lastRay % step != 0) {
			ends.add(eye.add(rays.get(lastRay).scale(reach[lastRay])));
		}
		Vec3 h = hand(p);
		OpeSliceFxPayload pl = new OpeSliceFxPayload(p.getId(), h.x, h.y, h.z, ends);
		for (ServerPlayer sp : level.players()) {
			if (sp.distanceToSqr(h) <= FX_RANGE * FX_RANGE) {
				ServerPlayNetworking.send(sp, pl);
			}
		}
		sound(level, p.position(), OpeSounds.AMPUTATE, 1.0F, 0.85F + p.getRandom().nextFloat() * 0.1F);
		if (cut > 0 || n > 0) {
			Vec3 mid = ends.get(ends.size() / 2);
			sound(level, mid, OpeSounds.AMPUTATE, 1.2F, 0.7F);
		}
		if (n > 0) {
			sound(level, hits.get(order[0]).position(), OpeSounds.AMPUTATE, 0.7F, 1.25F);
		}
	}

	// ================================================================== tick, nettoyage

	private static void tick(MinecraftServer server) {
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			OpeState s = p.getAttached(OpeState.TYPE);
			if (s == null || !s.open() || !(p.level() instanceof ServerLevel level)) {
				continue;
			}
			long now = level.getGameTime();
			boolean lost = !p.isAlive() || p.isSpectator() || p.getAttached(ModAttachments.FRUIT) != DevilFruit.OPE_OPE_NO_MI
					|| DemonCurse.isSuppressed(p);
			if (lost || now >= s.end()) {
				close(p, level, now);
				if (!lost) {
					msg(p, "§bLa ROOM se dissipe");
				}
				continue;
			}
			if (s.growing() && s.radiusAt(now) >= OpeState.MAX_RADIUS) {
				set(p, new OpeState(true, s.x(), s.y(), s.z(), OpeState.MAX_RADIUS, s.growStart(), false, OpeState.MAX_RADIUS,
						s.end(), 0L, s.cooldownEnd(), s.held()));
				sound(level, p.position(), OpeSounds.ROOM_SET, 0.8F, 0.9F);
			}
			if (s.end() - now == 100) {
				msg(p, "§bROOM : encore 5 s");
			}
		}
		long now = server.overworld().getGameTime();
		tickTakt(now);
		tickThrown(now);
		OpeGammaUlt.tick(now);
		OpeCut.tick(server);
		OpeFloat.tick(server);
	}

	/** Coupe tout ce qui est en cours (fruit retiré, mort, déconnexion, changement de dimension) et ferme la ROOM. */
	public static void forget(ServerPlayer p) {
		dropTakt(p, false);
		OpeGammaUlt.forget(p);
		LAST_SLICE.remove(p.getUUID());
		OpeCut.forget(p);
		OpeFloat.forget(p);
		if (state(p).open() && p.level() instanceof ServerLevel level) {
			close(p, level, level.getGameTime());
		}
	}

	// ================================================================== outils

	/** Ce qui est visé dans la ROOM : une entité (dans la ROOM), sinon un bloc, sinon rien. */
	private record Aim(Entity entity, BlockHitResult block) {}

	private static Aim aim(ServerPlayer p, ServerLevel level, OpeState s, double maxReach, double assistAngle, boolean livingOnly) {
		long now = level.getGameTime();
		Vec3 eye = p.getEyePosition();
		Vec3 look = p.getLookAngle();
		double reach = Math.max(1.0, Math.min(maxReach, exit(s, eye, look, now)));
		Vec3 end = eye.add(look.scale(reach));
		BlockHitResult bh = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		Vec3 limit = bh.getType() == HitResult.Type.BLOCK ? bh.getLocation() : end;
		Predicate<Entity> ok = e -> e != p && e.isAlive() && !e.isSpectator() && !isHeld(e)
				&& (e instanceof LivingEntity || (!livingOnly && (e instanceof ItemEntity || e instanceof FallingBlockEntity)))
				&& s.contains(e.position(), now);
		EntityHitResult eh = ProjectileUtil.getEntityHitResult(p, eye, limit, new AABB(eye, limit).inflate(1.0), ok, reach * reach);
		Entity best = eh == null ? null : eh.getEntity();
		if (best == null && assistAngle > 0) {
			// aide à la visée : la créature la plus proche de l'axe du regard, dans un cône étroit, et visible
			double bestAngle = assistAngle;
			for (Entity e : level.getEntities(p, new AABB(eye, limit).inflate(3.0), ok)) {
				Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
				double dist = to.length();
				if (dist > reach + 0.5 || dist < 1.0E-3) {
					continue;
				}
				double angle = Math.acos(Mth.clamp(to.dot(look) / dist, -1.0, 1.0));
				if (angle < bestAngle && level.clip(new ClipContext(eye, e.getBoundingBox().getCenter(), ClipContext.Block.COLLIDER,
						ClipContext.Fluid.NONE, p)).getType() != HitResult.Type.BLOCK) {
					bestAngle = angle;
					best = e;
				}
			}
		}
		return new Aim(best, bh.getType() == HitResult.Type.BLOCK ? bh : null);
	}

	/** Distance, depuis eye dans la direction dir, jusqu'à la paroi de la ROOM. */
	private static double exit(OpeState s, Vec3 eye, Vec3 dir, long now) {
		double r = s.radiusAt(now);
		Vec3 oc = eye.subtract(s.center());
		double b = oc.dot(dir);
		double c = oc.lengthSqr() - r * r;
		double disc = b * b - c;
		return disc < 0 ? 0.0 : Math.max(0.0, -b + Math.sqrt(disc));
	}

	/** Bloc qu'on peut soulever ou échanger : solide, sans contenu (coffre...), cassable, pas trop dur. */
	private static boolean liftable(ServerLevel level, BlockPos pos, BlockState st) {
		if (st.isAir() || !st.getFluidState().isEmpty() || st.hasBlockEntity()) {
			return false;
		}
		float hardness = st.getDestroySpeed(level, pos);
		return hardness >= 0 && hardness < 30.0F && !st.getCollisionShape(level, pos).isEmpty();
	}

	/** Téléporte une entité (sans toucher à son regard). */
	private static void moveTo(Entity e, Vec3 pos) {
		if (e.isPassenger()) {
			e.stopRiding();
		}
		if (e instanceof ServerPlayer sp) {
			sp.teleportTo((ServerLevel) sp.level(), pos.x, pos.y, pos.z, Relative.ROTATION, 0.0F, 0.0F, false);
		} else {
			e.teleportTo(pos.x, pos.y, pos.z);
		}
		e.resetFallDistance();
		e.setDeltaMovement(Vec3.ZERO);
		e.needsSync = true;
	}

	/** Mob sans IA : le jeu n'applique plus sa vitesse (LivingEntity.aiStep ne le fait avancer que s'il a une IA). */
	private static boolean frozen(Entity e) {
		return e instanceof Mob m && m.isNoAi();
	}

	/** Donne une vitesse à une entité (les joueurs reçoivent le paquet de mouvement). */
	static void push(Entity e, Vec3 v) {
		e.setDeltaMovement(v);
		e.needsSync = true;
		if (e instanceof ServerPlayer sp) {
			sp.connection.send(new ClientboundSetEntityMotionPacket(sp));
		}
	}

	/** Position approximative de la main droite (départ des effets). */
	private static Vec3 hand(ServerPlayer p) {
		Vec3 look = p.getLookAngle();
		Vec3 side = new Vec3(-look.z, 0, look.x);
		side = side.lengthSqr() < 1.0E-4 ? Vec3.ZERO : side.normalize();
		return p.getEyePosition().add(look.scale(0.55)).add(side.scale(0.3)).add(0, -0.4, 0);
	}

	private static double smooth(double u) {
		return u * u * (3.0 - 2.0 * u);
	}

	private static void msg(ServerPlayer p, String text) {
		p.sendSystemMessage(Component.literal(text), true);
	}

	static void sound(ServerLevel level, Vec3 at, SoundEvent s, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, s, SoundSource.PLAYERS, volume, pitch);
	}

	static void fx(ServerLevel level, int kind, Vec3 pos, Vec3 v, double a, double b, int owner, int other) {
		OpeFxPayload pl = new OpeFxPayload(kind, pos.x, pos.y, pos.z, (float) v.x, (float) v.y, (float) v.z, (float) a, (float) b, owner, other);
		for (ServerPlayer sp : level.players()) {
			if (sp.distanceToSqr(pos) <= FX_RANGE * FX_RANGE) {
				ServerPlayNetworking.send(sp, pl);
			}
		}
	}

	// ================================================================== données

	private static final class Held {
		final Entity e;
		final boolean noGravity;
		Vec3 offset = Vec3.ZERO;

		Held(Entity e, boolean noGravity) {
			this.e = e;
			this.noGravity = noGravity;
		}
	}

	private static final class Takt {
		final ServerPlayer owner;
		final ServerLevel level;
		final long start;
		final Vec3 base;
		final double dist;
		final List<Held> held = new ArrayList<>();
		Vec3 centroid;
		/** Un morceau détaché par la découpe (OpeFloat) : lancé d'un bloc, il ne frappe chaque créature qu'une fois. */
		boolean piece;
		/** Inclinaison du regard aux deux ticks d'avant (le coup vers le bas qui plaque au sol). */
		float pitch1 = Float.NaN, pitch2 = Float.NaN;

		Takt(ServerPlayer owner, ServerLevel level, long start, Vec3 base, double dist) {
			this.owner = owner;
			this.level = level;
			this.start = start;
			this.base = base;
			this.dist = dist;
			this.centroid = base;
		}
	}

	private static final class Thrown {
		final Entity e;
		final ServerPlayer owner;
		final long born;
		final boolean block;
		/** Créatures déjà touchées (partagé entre tous les blocs d'un morceau lancé d'un coup). */
		final Set<Integer> hit;
		final float blockDamage;
		/** Le lancer dont il fait partie : un seul cratère par geste (null : simplement lâché, pas de cratère). */
		final OpeCrater.Slam slam;
		/** Vitesse au tick d'avant. */
		Vec3 lastV = Vec3.ZERO;

		Thrown(Entity e, ServerPlayer owner, long born, boolean block) {
			this(e, owner, born, block, new HashSet<>(), TAKT_BLOCK_DAMAGE, null);
		}

		Thrown(Entity e, ServerPlayer owner, long born, boolean block, Set<Integer> hit, float blockDamage, OpeCrater.Slam slam) {
			this.e = e;
			this.owner = owner;
			this.born = born;
			this.block = block;
			this.hit = hit;
			this.blockDamage = blockDamage;
			this.slam = slam;
		}
	}

}
