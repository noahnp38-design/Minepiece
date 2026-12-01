package minepiece.noah.ability.yami;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import minepiece.noah.ability.zushi.ZushiTerrain;
import minepiece.noah.particle.ModParticles;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * C — Tornade des Ténèbres : libère d'un coup la réserve des ténèbres remplie par Black Hole (X).
 *  1. préparation (tornadoWindTicks) : le joueur écarte les jambes, redresse le torse et lève les bras (YamiPose.TORNADO) ;
 *     les ténèbres s'échappent de son corps et un vortex noir se forme devant lui, puis grandit ;
 *  2. libération : la tornade (rendue par les clients : plusieurs couches de spirale qui tournent, se tordent et
 *     ondulent, blocs absorbés qui tournoient dedans, fumée) avance lentement dans la direction visée et EXPULSE les blocs
 *     réellement stockés, un par un : chaque projectile est retiré de la réserve à son départ (la jauge se vide en
 *     direct), vole avec une vraie trajectoire (gravité), frappe les créatures (dégâts selon le matériau), éclate en
 *     particules de SON matériau, casse éventuellement les blocs fragiles du décor (tornadoBreakBlocks), ou se pose
 *     (tornadoLanding = "place"). Les objets stockés qui ne sont pas des blocs ressortent tels quels dans le monde ;
 *  3. quand la réserve est vide, la tornade se dissipe.
 * Taille, durée et violence dépendent de la réserve au lancement : 50 blocs = petite tempête, 500 = tornade gigantesque.
 * Réserve vide : rien ne se passe (aucun projectile gratuit). Un bloc stocké = un projectile : aucune duplication.
 */
final class DarkTornado {
	private static final Map<UUID, Tornado> TORNADOS = new HashMap<>();
	private static final double SEND_RANGE = 192.0;
	private static final double GRAVITY = 0.04;
	private static final int FADE = 26;
	private static int nextId = 1;

	private DarkTornado() {}

	private static final class Proj {
		final int id;
		final BlockState state;
		final float damage;
		Vec3 pos;
		Vec3 vel;
		int age;

		Proj(int id, BlockState state, float damage, Vec3 pos, Vec3 vel) {
			this.id = id;
			this.state = state;
			this.damage = damage;
			this.pos = pos;
			this.vel = vel;
		}
	}

	private static final class Tornado {
		final ServerPlayer owner;
		final ServerLevel level;
		Vec3 dir;
		final int total;
		final double power;
		final double radius;
		final double height;
		final float bonus;
		Vec3 center;
		int age;
		int phase;
		int fade = -1;
		double carry;
		final List<Proj> projs = new ArrayList<>();
		final Set<UUID> recipients = new HashSet<>();
		final List<Integer> launchI = new ArrayList<>();
		final List<Float> launchF = new ArrayList<>();
		final List<Integer> hitI = new ArrayList<>();
		final List<Float> hitF = new ArrayList<>();
		List<LivingEntity> targets = List.of();

		Tornado(ServerPlayer owner, ServerLevel level, Vec3 center, Vec3 dir, int total, double power, float bonus) {
			this.owner = owner;
			this.level = level;
			this.center = center;
			this.dir = dir;
			this.total = total;
			this.power = power;
			this.radius = 1.6 + 5.4 * power;
			this.height = 7.0 + 23.0 * power;
			this.bonus = bonus;
		}
	}

	/** Tornade en cours (pas encore en train de se dissiper). */
	private static boolean isLive(Tornado t) {
		return t != null && t.fade < 0;
	}

	static boolean active(UUID id) {
		return isLive(TORNADOS.get(id));
	}

	static boolean cast(ServerPlayer p, ServerLevel level) {
		if (isLive(TORNADOS.get(p.getUUID()))) {
			return false;
		}
		Tornado old = TORNADOS.get(p.getUUID());
		if (old != null) {
			end(old);   // l'ancienne se dissipait encore : ses derniers blocs retombent
		}
		YamiConfig cfg = YamiConfig.get();
		YamiReserve.Edit reserve = YamiReserve.edit(p);
		if (reserve.isEmpty()) {
			p.sendSystemMessage(Component.literal("§7Les ténèbres sont vides : absorbe d'abord le monde avec Black Hole (X)."), true);
			return false;
		}
		Vec3 look = p.getLookAngle();
		Vec3 dir = new Vec3(look.x, 0, look.z);
		dir = dir.lengthSqr() < 1.0E-4 ? new Vec3(0, 0, 1) : dir.normalize();
		// comme Barbe Noire : les ténèbres jaillissent de son dos et s'élèvent en tornade au-dessus de lui
		Vec3 at = back(p);
		int total = reserve.total();
		double power = Math.max(0.12, Math.pow(Math.min(1.0, total / (double) cfg.tornadoFullAt), 0.6));
		float bonus = (float) (1.0 + reserve.takeEntities() * cfg.tornadoBonusPerEntity);
		reserve.commit();
		Tornado t = new Tornado(p, level, at, dir, total, power, bonus);
		TORNADOS.put(p.getUUID(), t);
		YamiPose.set(p, YamiPose.TORNADO);
		// recipients + début : les clients dessinent la tornade et les blocs (types réellement stockés) qui y tournent
		List<Block> types = YamiReserve.of(p).topBlocks(16);
		int[] states = new int[types.size()];
		for (int i = 0; i < states.length; i++) {
			states[i] = Block.getId(types.get(i).defaultBlockState());
		}
		for (ServerPlayer sp : around(t)) {
			t.recipients.add(sp.getUUID());
			ServerPlayNetworking.send(sp, YamiDarkPayload.of(YamiDarkPayload.TORNADO_START, p.getId(), null, states,
					new float[] {(float) at.x, (float) at.y, (float) at.z, (float) power, (float) t.radius, (float) t.height,
							(float) cfg.tornadoWindTicks, total}));
		}
		YamiFx.sound(level, p.position(), SoundEvents.WARDEN_SONIC_CHARGE, 1.6F, 0.5F);
		YamiFx.sound(level, at, SoundEvents.ELYTRA_FLYING, 1.4F, 0.4F);
		return true;
	}

	/** Pied de la tornade : le milieu du dos du joueur (elle en sort et s'élève au-dessus de lui). */
	static Vec3 back(ServerPlayer p) {
		float yaw = p.yBodyRot * Mth.DEG_TO_RAD;
		return p.position().add(Mth.sin(yaw) * 0.32, 1.15, -Mth.cos(yaw) * 0.32);
	}

	/** Direction visée à plat (les blocs partent par là quand aucune cible n'est proche). */
	private static Vec3 aimDir(ServerPlayer p) {
		Vec3 look = p.getLookAngle();
		Vec3 d = new Vec3(look.x, 0, look.z);
		return d.lengthSqr() < 1.0E-4 ? new Vec3(0, 0, 1) : d.normalize();
	}

	private static List<ServerPlayer> around(Tornado t) {
		List<ServerPlayer> near = new ArrayList<>(PlayerLookup.around(t.level, t.center, SEND_RANGE));
		if (!near.contains(t.owner)) {
			near.add(t.owner);
		}
		return near;
	}

	static void tick() {
		if (TORNADOS.isEmpty()) {
			return;
		}
		YamiConfig cfg = YamiConfig.get();
		for (Tornado t : List.copyOf(TORNADOS.values())) {
			if (TORNADOS.get(t.owner.getUUID()) != t) {
				continue;
			}
			t.age++;
			YamiFx.caster(t.owner);
			try {
				tick(t, cfg);
			} finally {
				YamiFx.caster(null);
			}
		}
	}

	private static void tick(Tornado t, YamiConfig cfg) {
		ServerLevel level = t.level;
		RandomSource r = level.getRandom();
		boolean alive = YamiAbilities.active(t.owner, level);
		if (!alive && t.fade < 0) {
			t.fade = 0;
		}
		// la tornade reste accrochée au dos du joueur et vise là où il regarde ; son corps reste en ténèbres (aura)
		t.center = back(t.owner);
		t.dir = aimDir(t.owner);
		if (t.fade < 0) {
			YamiAura.keep(t.owner, 12);
		}
		if (t.age <= cfg.tornadoWindTicks) {
			// les ténèbres s'échappent du corps, le vortex se forme
			Vec3 body = t.owner.position().add(0, 1.0, 0);
			YamiFx.dark(level, body, 2, 0.5, 0.03, true);
			YamiFx.dark(level, t.center, 2, 0.3, 0.06, true);
			if (t.age == cfg.tornadoWindTicks) {
				YamiFx.sound(level, t.center, SoundEvents.WARDEN_SONIC_BOOM, 1.4F, 0.5F);
				YamiFx.shake(level, t.center, 24 + 20 * t.power, 3, 12);
				t.phase = 1;
			}
		} else if (t.fade < 0) {
			release(t, cfg, r);
			pull(t, cfg);
		} else {
			t.fade++;
		}
		tickProjectiles(t, cfg);
		if (t.age % 2 == 0) {
			send(t, YamiDarkPayload.of(YamiDarkPayload.TORNADO_MOVE, t.owner.getId(), null,
					new int[] {t.fade >= 0 ? 2 : t.phase, Math.max(0, t.fade)},
					new float[] {(float) t.center.x, (float) t.center.y, (float) t.center.z, (float) t.power}));
		}
		if (t.age % 30 == 0) {
			YamiFx.sound(level, t.center, SoundEvents.ELYTRA_FLYING, (float) (1.0 + t.power), 0.35F);
		}
		flush(t);
		if (t.fade >= FADE && t.projs.isEmpty() || t.fade >= FADE + 80) {
			end(t);
		}
	}

	/** Expulse des blocs de la réserve : le débit s'adapte à la réserve de départ (tornadoReleaseTicks), borné par tick. */
	private static void release(Tornado t, YamiConfig cfg, RandomSource r) {
		if (t.age % 10 == 1) {
			t.targets = YamiAbilities.targets(t.owner, t.level, new AABB(t.center, t.center).inflate(cfg.tornadoTargetRange, 16, cfg.tornadoTargetRange));
		}
		t.carry += Math.min(cfg.tornadoMaxPerTick, Math.max(0.5, t.total / (double) cfg.tornadoReleaseTicks));
		YamiReserve.Edit reserve = YamiReserve.edit(t.owner);
		int n = (int) t.carry;
		t.carry -= n;
		for (int k = 0; k < n; k++) {
			Block b = reserve.pollBlock(r);
			if (b != null) {
				launch(t, cfg, r, b.defaultBlockState());
				continue;
			}
			ItemStack item = reserve.pollItem();
			if (!item.isEmpty()) {
				// un objet qui n'est pas un bloc : rendu au monde tel quel, projeté hors du vortex
				Vec3 from = wallPoint(t, r);
				ItemEntity ie = new ItemEntity(t.level, from.x, from.y, from.z, item);
				ie.setDeltaMovement(aim(t, cfg, r, from).scale(0.6));
				ie.setPickUpDelay(20);
				t.level.addFreshEntity(ie);
				continue;
			}
			// réserve vide : la tornade se dissipe
			t.fade = 0;
			YamiFx.sound(t.level, t.center, SoundEvents.SCULK_CATALYST_BREAK, 1.6F, 0.5F);
			break;
		}
		reserve.commit();
	}

	/** Un point sur la paroi du vortex (plus large en haut). */
	private static Vec3 wallPoint(Tornado t, RandomSource r) {
		double hf = 0.12 + r.nextDouble() * 0.8;
		double a = r.nextDouble() * Math.PI * 2.0;
		double rad = t.radius * (0.45 + 0.75 * hf);
		return t.center.add(Math.cos(a) * rad, t.height * hf, Math.sin(a) * rad);
	}

	/** Direction de tir : vers une créature hostile proche si possible, sinon en gerbe vers l'avant. */
	private static Vec3 aim(Tornado t, YamiConfig cfg, RandomSource r, Vec3 from) {
		double speed = cfg.tornadoProjectileSpeed * (0.85 + r.nextDouble() * 0.3);
		LivingEntity target = null;
		if (!t.targets.isEmpty() && r.nextInt(4) != 0) {
			target = t.targets.get(r.nextInt(t.targets.size()));
			if (!target.isAlive()) {
				target = null;
			}
		}
		Vec3 d;
		if (target != null) {
			Vec3 to = YamiAbilities.center(target).subtract(from);
			double flight = to.length() / speed;
			// compense la gravité : la trajectoire retombe sur la cible
			d = new Vec3(to.x, to.y + 0.5 * GRAVITY * flight * flight, to.z).normalize();
			d = d.add((r.nextDouble() - 0.5) * 0.08, (r.nextDouble() - 0.5) * 0.05, (r.nextDouble() - 0.5) * 0.08).normalize();
		} else {
			double yaw = Math.atan2(t.dir.z, t.dir.x) + (r.nextDouble() - 0.5) * 1.6;
			double pitch = -0.05 + r.nextDouble() * 0.45;
			d = new Vec3(Math.cos(yaw) * Math.cos(pitch), Math.sin(pitch), Math.sin(yaw) * Math.cos(pitch));
		}
		return d.scale(speed);
	}

	private static void launch(Tornado t, YamiConfig cfg, RandomSource r, BlockState st) {
		Vec3 from = wallPoint(t, r);
		Vec3 vel = aim(t, cfg, r, from);
		float hard = Math.max(0.0F, st.getBlock().defaultDestroyTime());
		float mat = st.is(BlockTags.LEAVES) || st.getBlock().defaultDestroyTime() <= 0.1F ? 0.35F : Mth.clamp(0.6F + hard * 0.35F, 0.6F, 1.6F);
		float dmg = (float) (YamiAbilities.damage(t.owner, cfg.tornadoBlockDamage) * mat * t.bonus);
		Proj p = new Proj(nextId++, st, dmg, from, vel);
		t.projs.add(p);
		t.launchI.add(p.id);
		t.launchI.add(Block.getId(st));
		t.launchF.add((float) from.x);
		t.launchF.add((float) from.y);
		t.launchF.add((float) from.z);
		t.launchF.add((float) vel.x);
		t.launchF.add((float) vel.y);
		t.launchF.add((float) vel.z);
		if (r.nextInt(3) == 0) {
			t.level.playSound(null, from.x, from.y, from.z, SoundEvents.BREEZE_SHOOT, SoundSource.PLAYERS, 0.5F, 0.5F + r.nextFloat() * 0.3F);
		}
	}

	/** Les créatures proches sont aspirées dans la spirale, soulevées et rongées. */
	private static void pull(Tornado t, YamiConfig cfg) {
		if (cfg.tornadoPull <= 0) {
			return;
		}
		double reach = t.radius * 1.8 + 2.0;
		boolean dmgTick = t.age % 10 == 0;
		float dmg = YamiAbilities.damage(t.owner, cfg.tornadoBlockDamage * 0.25) * t.bonus;
		for (LivingEntity e : YamiAbilities.targets(t.owner, t.level, new AABB(t.center, t.center).inflate(reach, t.height, reach))) {
			Vec3 to = t.center.subtract(e.position());
			double d = Math.sqrt(to.x * to.x + to.z * to.z);
			if (d > reach || e.getY() > t.center.y + t.height) {
				continue;
			}
			double k = cfg.tornadoPull * (1.0 - d / reach) * YamiAbilities.resist(e);
			Vec3 in = d < 1.0E-3 ? Vec3.ZERO : new Vec3(to.x / d, 0, to.z / d);
			Vec3 tangent = new Vec3(-in.z, 0, in.x);
			Vec3 dv = e.getDeltaMovement();
			e.setDeltaMovement(dv.x * 0.8 + in.x * k + tangent.x * k * 1.4, Math.min(0.45, dv.y + k * 0.9), dv.z * 0.8 + in.z * k + tangent.z * k * 1.4);
			e.resetFallDistance();
			YamiAbilities.sync(e);
			if (dmgTick && d < t.radius * 1.2) {
				YamiAbilities.hurt(t.level, t.owner, e, dmg);
			}
		}
	}

	// ------------------------------------------------------------------ projectiles

	private static void tickProjectiles(Tornado t, YamiConfig cfg) {
		ServerLevel level = t.level;
		for (int k = t.projs.size() - 1; k >= 0; k--) {
			Proj p = t.projs.get(k);
			p.age++;
			Vec3 from = p.pos;
			Vec3 to = from.add(p.vel);
			if (!level.isLoaded(BlockPos.containing(to)) || p.age > 100 || to.y < level.getMinY()) {
				// hors des chunks chargés : le bloc se perd dans les ténèbres (déjà retiré de la réserve, jamais dupliqué)
				hit(t, p, to);
				t.projs.remove(k);
				continue;
			}
			// créature touchée ?
			LivingEntity victim = null;
			double best = Double.MAX_VALUE;
			AABB sweep = new AABB(from, to).inflate(0.6);
			for (LivingEntity e : YamiAbilities.targets(t.owner, level, sweep)) {
				var clip = e.getBoundingBox().inflate(0.35).clip(from, to);
				if (clip.isPresent()) {
					double d2 = clip.get().distanceToSqr(from);
					if (d2 < best) {
						best = d2;
						victim = e;
					}
				}
			}
			BlockHitResult bh = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, t.owner));
			boolean blockFirst = bh.getType() == HitResult.Type.BLOCK && bh.getLocation().distanceToSqr(from) < best;
			if (victim != null && !blockFirst) {
				YamiAbilities.hurt(level, t.owner, victim, p.damage);
				Vec3 push = p.vel.normalize().scale(0.55 * YamiAbilities.resist(victim));
				victim.setDeltaMovement(victim.getDeltaMovement().add(push.x, 0.25, push.z));
				YamiAbilities.sync(victim);
				level.playSound(null, victim.getX(), victim.getY(), victim.getZ(), p.state.getSoundType().getBreakSound(), SoundSource.PLAYERS, 1.0F, 0.7F);
				hit(t, p, YamiAbilities.center(victim));
				t.projs.remove(k);
				continue;
			}
			if (bh.getType() == HitResult.Type.BLOCK) {
				impactBlock(t, cfg, p, bh);
				t.projs.remove(k);
				continue;
			}
			p.pos = to;
			p.vel = new Vec3(p.vel.x * 0.995, p.vel.y - GRAVITY, p.vel.z * 0.995);
		}
	}

	/** Un bloc projeté percute le décor : il se brise (ou se pose), et casse éventuellement un bloc fragile. */
	private static void impactBlock(Tornado t, YamiConfig cfg, Proj p, BlockHitResult bh) {
		ServerLevel level = t.level;
		BlockPos hitPos = bh.getBlockPos();
		BlockState hitState = level.getBlockState(hitPos);
		boolean broke = false;
		if (cfg.tornadoBreakBlocks && !hitState.hasBlockEntity()) {
			float hard = hitState.getDestroySpeed(level, hitPos);
			if (hard >= 0.0F && hard <= cfg.tornadoBreakMaxHardness && ZushiTerrain.allowed(level, hitPos, t.owner)) {
				level.destroyBlock(hitPos, false, t.owner);
				broke = true;
			}
		}
		if (!broke && "place".equals(cfg.tornadoLanding)) {
			BlockPos place = hitPos.relative(bh.getDirection());
			if (level.isLoaded(place) && level.getBlockState(place).canBeReplaced() && ZushiTerrain.allowed(level, place, t.owner)
					&& p.state.canSurvive(level, place)) {
				level.setBlock(place, p.state, Block.UPDATE_ALL);
				level.playSound(null, place, p.state.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.8F, 0.8F);
				hit(t, p, Vec3.atCenterOf(place));
				return;
			}
		}
		level.playSound(null, hitPos, p.state.getSoundType().getBreakSound(), SoundSource.BLOCKS, 0.9F, 0.75F);
		hit(t, p, bh.getLocation().add(Vec3.atLowerCornerOf(bh.getDirection().getUnitVec3i()).scale(0.3)));
	}

	private static void hit(Tornado t, Proj p, Vec3 at) {
		t.hitI.add(p.id);
		t.hitI.add(Block.getId(p.state));
		t.hitF.add((float) at.x);
		t.hitF.add((float) at.y);
		t.hitF.add((float) at.z);
	}

	// ------------------------------------------------------------------ réseau

	private static void send(Tornado t, YamiDarkPayload p) {
		for (UUID id : t.recipients) {
			ServerPlayer sp = t.level.getServer().getPlayerList().getPlayer(id);
			if (sp != null && sp.level() == t.level) {
				ServerPlayNetworking.send(sp, p);
			}
		}
	}

	private static int[] ints(List<Integer> l) {
		int[] a = new int[l.size()];
		for (int k = 0; k < a.length; k++) {
			a[k] = l.get(k);
		}
		l.clear();
		return a;
	}

	private static float[] floats(List<Float> l) {
		float[] a = new float[l.size()];
		for (int k = 0; k < a.length; k++) {
			a[k] = l.get(k);
		}
		l.clear();
		return a;
	}

	private static void flush(Tornado t) {
		if (!t.launchI.isEmpty()) {
			send(t, YamiDarkPayload.of(YamiDarkPayload.TORNADO_LAUNCH, t.owner.getId(), null, ints(t.launchI), floats(t.launchF)));
		}
		if (!t.hitI.isEmpty()) {
			send(t, YamiDarkPayload.of(YamiDarkPayload.TORNADO_HIT, t.owner.getId(), null, ints(t.hitI), floats(t.hitF)));
		}
	}

	private static void end(Tornado t) {
		TORNADOS.remove(t.owner.getUUID(), t);
		for (Proj p : t.projs) {
			hit(t, p, p.pos);
		}
		t.projs.clear();
		flush(t);
		send(t, YamiDarkPayload.of(YamiDarkPayload.TORNADO_END, t.owner.getId(), null, null, null));
		YamiPose.clear(t.owner, YamiPose.TORNADO);
	}

	/** Coupe la tornade (mort, déconnexion, fruit retiré). Ce qui reste dans la réserve y reste. */
	static boolean forget(UUID id) {
		Tornado t = TORNADOS.get(id);
		if (t == null) {
			return false;
		}
		end(t);
		return true;
	}

	static void cleanupAll() {
		for (Tornado t : List.copyOf(TORNADOS.values())) {
			end(t);
		}
		TORNADOS.clear();
	}

}
