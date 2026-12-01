package minepiece.noah.ability.yami;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.MinePiece;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.zushi.ZushiTerrain;
import minepiece.noah.clash.ClashAttack;
import minepiece.noah.clash.ClashBonus;
import minepiece.noah.clash.ClashManager;
import minepiece.noah.clash.ClashProfile;
import minepiece.noah.clash.ClashProfiles;
import minepiece.noah.particle.ModParticles;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * V — Soleil Noir (ULTIME, touche MAINTENUE), inspiré de Barbe Noire face à Ace :
 *  1. appui : le joueur écarte les jambes, se redresse et lève la main droite, paume vers le ciel (YamiPose.BLACK_SUN) ;
 *     une petite masse de ténèbres naît AU-DESSUS de sa paume ;
 *  2. tant que V est maintenue, la sphère grossit en continu (sunDiameters, interpolé en douceur) : elle reste posée
 *     au-dessus de la main puis, en grandissant, se recentre au-dessus du joueur et monte vers le ciel (sa base reste
 *     au-dessus de sa tête) ; elle attire LÉGÈREMENT créatures et objets proches (rien à voir avec Black Hole) ;
 *     à 100 % (sunChargeTicks), pulsation, son grave, secousse ; elle garde sa taille tant que V reste maintenue
 *     (sunMaxHoldTicks), puis part d'elle-même ;
 *  3. relâchement : le bras droit projette la sphère (YamiPose.BLACK_SUN_THROW) ; elle part vers le viseur avec une vraie
 *     hitbox (son rayon), percute créatures et blocs, ou explose au bout de sa portée ;
 *  4. impact : compression (les ténèbres se replient), puis explosion gravitationnelle (dégâts et projection selon la
 *     charge, cratère creusé dans le terrain : sunBreakBlocks, désactivable), puis dissipation (côté client).
 * La charge est mesurée par le SERVEUR (durée réelle du maintien) ; le client ne fait que la dessiner. Les ténèbres
 * accumulées (créatures et attaques englouties) renforcent le Soleil Noir et sont consommées.
 * Compatible avec les clashs (ClashAttack, profil yami:soleil_noir, ULTIME) : contre un Entei du Mera Mera no Mi, etc.
 */
public final class BlackSun {
	private static final Map<UUID, Charge> CHARGES = new HashMap<>();
	private static final List<Sun> SUNS = new ArrayList<>();
	private static final Identifier SLOW_ID = MinePiece.id("yami_black_sun_slow");
	private static final double SEND_RANGE = 192.0;
	/** Durée de la compression avant l'explosion (ticks). */
	public static final int COMPRESS = 6;
	private static int nextId = 1;

	private BlackSun() {}

	private static final class Charge {
		final ServerPlayer owner;
		final ServerLevel level;
		final List<UUID> recipients = new ArrayList<>();
		int age;
		boolean full;

		Charge(ServerPlayer owner, ServerLevel level) {
			this.owner = owner;
			this.level = level;
		}
	}

	// ------------------------------------------------------------------ géométrie (partagée avec le client)

	/** Écart entre la paume levée et le bas de la sphère (blocs) : il grandit avec elle (le fil de ténèbres s'allonge). */
	public static double gap(double radius) {
		return 0.3 + 0.28 * radius;
	}

	/** Haut de la paume droite levée (pieds du joueur en x, y, z ; yaw du corps en degrés). */
	public static Vec3 hand(double x, double y, double z, float bodyYawDeg) {
		float yaw = bodyYawDeg * Mth.DEG_TO_RAD;
		return new Vec3(x - Mth.cos(yaw) * 0.38, y + 2.25, z - Mth.sin(yaw) * 0.38);
	}

	/** Charge 0..1 après "ticks" ticks de maintien. */
	static double charge(int ticks) {
		return Math.min(1.0, ticks / (double) YamiConfig.get().sunChargeTicks);
	}

	/** Diamètre (blocs) à la charge k : interpolation douce entre les 5 paliers configurés (0, 25, 50, 75, 100 %). */
	static double diameter(double k) {
		double[] d = YamiConfig.get().sunDiameters;
		return diameter(d, k);
	}

	public static double diameter(double[] d, double k) {
		double x = Mth.clamp(k, 0.0, 1.0) * 4.0;
		int i = Math.min(3, (int) Math.floor(x));
		double f = x - i;
		f = f * f * (3.0 - 2.0 * f);
		return d[i] + (d[i + 1] - d[i]) * f;
	}

	/**
	 * Centre de la sphère pendant la charge : au-dessus de la paume droite levée, puis, en grandissant, recentrée au-dessus
	 * du joueur, sa base toujours au-dessus de sa tête (jamais dans le corps ni le terrain au-dessus de lui).
	 */
	public static Vec3 center(double x, double y, double z, float bodyYawDeg, double radius, double bob) {
		float yaw = bodyYawDeg * Mth.DEG_TO_RAD;
		double rx = -Mth.cos(yaw), rz = -Mth.sin(yaw);
		double hx = x + rx * 0.38, hz = z + rz * 0.38;
		double handTop = y + 2.25;
		double toward = Mth.clamp((radius - 0.45) / 1.8, 0.0, 1.0);
		toward = toward * toward * (3.0 - 2.0 * toward);
		// en grossissant, la sphère s'élève : un fil de ténèbres la relie à la paume (dessiné par le client)
		return new Vec3(Mth.lerp(toward, hx, x), handTop + gap(radius) + radius + bob, Mth.lerp(toward, hz, z));
	}

	private static Vec3 center(ServerPlayer p, double k, int age) {
		double r = diameter(k) * 0.5;
		return center(p.getX(), p.getY(), p.getZ(), p.yBodyRot, r, Math.sin(age * 0.12) * 0.08 * k);
	}

	// ------------------------------------------------------------------ charge

	static boolean charging(UUID id) {
		return CHARGES.containsKey(id);
	}

	/** Charge mesurée par le serveur (0..1), -1 si le joueur ne charge pas (tests, interface). */
	public static double chargeLevel(UUID id) {
		Charge c = CHARGES.get(id);
		return c == null ? -1.0 : charge(c.age);
	}

	/** Centre de la sphère en charge (null si le joueur ne charge pas). */
	public static Vec3 chargeCenter(UUID id) {
		Charge c = CHARGES.get(id);
		return c == null ? null : center(c.owner, charge(c.age), c.age);
	}

	/** Soleils Noirs lancés encore en vol ou en explosion. */
	public static int flyingCount() {
		return SUNS.size();
	}

	/** Nombre total d'explosions depuis le démarrage (tests). */
	public static int explosions() {
		return explosions;
	}

	private static int explosions;
	private static int craterBlocks;

	/** Blocs creusés par les cratères depuis le démarrage (tests). */
	public static int craterBlocks() {
		return craterBlocks;
	}

	static boolean cast(ServerPlayer p, ServerLevel level) {
		if (CHARGES.containsKey(p.getUUID())) {
			return false;
		}
		Charge c = new Charge(p, level);
		CHARGES.put(p.getUUID(), c);
		slow(p, true);
		YamiPose.set(p, YamiPose.BLACK_SUN);
		for (ServerPlayer sp : around(level, p.position(), p)) {
			c.recipients.add(sp.getUUID());
			ServerPlayNetworking.send(sp, chargePacket(c));
		}
		YamiFx.sound(level, p.position(), SoundEvents.WARDEN_HEARTBEAT, 1.2F, 0.5F);
		YamiFx.sound(level, p.position(), SoundEvents.SCULK_CATALYST_BLOOM, 1.0F, 0.6F);
		return true;
	}

	private static YamiDarkPayload chargePacket(Charge c) {
		YamiConfig cfg = YamiConfig.get();
		double[] d = cfg.sunDiameters;
		return YamiDarkPayload.of(YamiDarkPayload.SUN_CHARGE, c.owner.getId(), null, new int[] {c.age, c.full ? 1 : 0},
				new float[] {cfg.sunChargeTicks, (float) d[0], (float) d[1], (float) d[2], (float) d[3], (float) d[4]});
	}

	/** V relâchée : le Soleil Noir part. */
	static void release(ServerPlayer p) {
		Charge c = CHARGES.get(p.getUUID());
		if (c != null) {
			launch(c);
		}
	}

	private static void slow(ServerPlayer p, boolean on) {
		AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed == null) {
			return;
		}
		if (on) {
			speed.addOrUpdateTransientModifier(new AttributeModifier(SLOW_ID, -YamiConfig.get().sunChargeSlow,
					AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		} else {
			speed.removeModifier(SLOW_ID);
		}
	}

	private static List<ServerPlayer> around(ServerLevel level, Vec3 at, ServerPlayer owner) {
		List<ServerPlayer> near = new ArrayList<>(PlayerLookup.around(level, at, SEND_RANGE));
		if (owner != null && !near.contains(owner)) {
			near.add(owner);
		}
		return near;
	}

	private static void send(ServerLevel level, List<UUID> to, YamiDarkPayload p) {
		for (UUID id : to) {
			ServerPlayer sp = level.getServer().getPlayerList().getPlayer(id);
			if (sp != null && sp.level() == level) {
				ServerPlayNetworking.send(sp, p);
			}
		}
	}

	static void tick() {
		YamiConfig cfg = YamiConfig.get();
		for (Charge c : List.copyOf(CHARGES.values())) {
			if (CHARGES.get(c.owner.getUUID()) != c) {
				continue;
			}
			YamiFx.caster(c.owner);
			try {
				tickCharge(c, cfg);
			} finally {
				YamiFx.caster(null);
			}
		}
		for (Sun s : List.copyOf(SUNS)) {
			s.tick(cfg);
		}
		SUNS.removeIf(s -> s.done);
	}

	private static void tickCharge(Charge c, YamiConfig cfg) {
		ServerPlayer p = c.owner;
		if (!YamiAbilities.active(p, c.level) || minepiece.noah.ability.goro.GoroAbilities.isKo(p.getUUID())) {
			cancel(c);   // mort, autre dimension, fruit perdu, scellé, assommé : la sphère se dissipe
			return;
		}
		c.age++;
		double k = charge(c.age);
		if (k >= 1.0 && !c.full) {
			c.full = true;
			send(c.level, c.recipients, YamiDarkPayload.of(YamiDarkPayload.SUN_FULL, p.getId(), null, null, null));
			YamiFx.sound(c.level, p.position(), SoundEvents.WARDEN_SONIC_CHARGE, 1.8F, 0.45F);
			YamiFx.sound(c.level, p.position(), SoundEvents.RESPAWN_ANCHOR_CHARGE, 1.4F, 0.5F);
			if (cfg.sunCameraShake) {
				YamiFx.shake(c.level, p.position(), 18, 2, 10);
			}
		}
		if (c.full && c.age - cfg.sunChargeTicks >= cfg.sunMaxHoldTicks) {
			launch(c);
			return;
		}
		Vec3 at = center(p, k, c.age);
		// grondement qui monte (un son tous les 16 ticks, plus fort et plus grave avec la charge)
		if (c.age % 16 == 1) {
			YamiFx.sound(c.level, at, SoundEvents.WARDEN_HEARTBEAT, (float) (0.8 + 1.2 * k), (float) (0.7 - 0.25 * k));
		}
		if (c.age % 32 == 9) {
			YamiFx.sound(c.level, at, SoundEvents.BEACON_AMBIENT, (float) (0.6 + 1.6 * k), 0.5F);
		}
		// attraction légère des créatures et des objets proches
		double reach = cfg.sunPullRadius * k;
		if (reach > 1.0 && cfg.sunPull > 0) {
			AABB box = new AABB(at, at).inflate(reach);
			for (LivingEntity e : YamiAbilities.targets(p, c.level, box)) {
				pull(e, at, reach, cfg.sunPull * k);
			}
			for (ItemEntity it : c.level.getEntitiesOfClass(ItemEntity.class, box, e -> e.isAlive())) {
				Vec3 to = p.position().add(0, 0.5, 0).subtract(it.position());
				double d = to.length();
				if (d > 1.0 && d < reach) {
					it.setDeltaMovement(it.getDeltaMovement().add(to.scale(0.03 * k / d)));
				}
			}
		}
		// ténèbres qui remontent du sol autour du joueur (le client ajoute poussière, débris et fumées)
		RandomSource r = c.level.getRandom();
		if (r.nextDouble() < 0.1 + 0.3 * k) {
			double a = r.nextDouble() * Math.PI * 2, d = 1.0 + r.nextDouble() * (2.0 + 4.0 * k);
			YamiFx.velocity(c.level, ModParticles.YAMI_DARK, p.position().add(Math.cos(a) * d, 0.1, Math.sin(a) * d),
					new Vec3(0, 0.06 + 0.08 * k, 0), true);
		}
	}

	private static void pull(LivingEntity e, Vec3 at, double reach, double force) {
		Vec3 to = at.subtract(e.position().add(0, e.getBbHeight() * 0.5, 0));
		double d = to.length();
		if (d < 0.5 || d > reach) {
			return;
		}
		double f = force * (1.0 - d / reach) * YamiAbilities.resist(e);
		e.setDeltaMovement(e.getDeltaMovement().add(to.x / d * f, Math.max(0, to.y / d) * f * 0.3, to.z / d * f));
		YamiAbilities.sync(e);
	}

	/** Fin sans lancer (interruption) : la sphère se dissipe chez tous les clients, le joueur reprend sa posture. */
	private static void cancel(Charge c) {
		CHARGES.remove(c.owner.getUUID(), c);
		slow(c.owner, false);
		YamiPose.clear(c.owner, YamiPose.BLACK_SUN);
		send(c.level, c.recipients, YamiDarkPayload.of(YamiDarkPayload.SUN_END, c.owner.getId(), null, null, null));
	}

	/** Le bras projette le Soleil Noir : il part SUN_RELEASE ticks plus tard, vers le viseur. */
	private static void launch(Charge c) {
		CHARGES.remove(c.owner.getUUID(), c);
		ServerPlayer p = c.owner;
		YamiConfig cfg = YamiConfig.get();
		slow(p, false);
		YamiPose.set(p, YamiPose.BLACK_SUN_THROW);
		double k = charge(c.age);
		double radius = diameter(k) * 0.5;
		double stock = YamiAbilities.takeStock(p);
		double bonus = 1.0 + Math.min(0.5, stock * cfg.sunStockBonus);
		float damage = (float) (YamiAbilities.damage(p, Mth.lerp(k, cfg.sunMinDamage, cfg.sunMaxDamage)) * bonus);
		double blast = Mth.lerp(k, cfg.sunMinBlastRadius, cfg.sunMaxBlastRadius);
		Sun s = new Sun(nextId++, p, c.level, center(p, k, c.age), radius, k, damage, blast, c.recipients);
		SUNS.add(s);
		FruitAbilities.startCooldown(p, 3, cfg.cooldowns[3]);
		YamiFx.sound(c.level, s.pos, SoundEvents.WARDEN_SONIC_BOOM, (float) (1.0 + k), 0.55F);
		YamiFx.sound(c.level, s.pos, SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), (float) (1.0 + k), 0.5F);
		send(c.level, s.recipients, s.packet(YamiDarkPayload.SUN_THROW));
		ClashManager.register(s);
	}

	/**
	 * Direction du lancer : depuis la sphère (au-dessus du joueur) vers le point visé sous le viseur (premier bloc ou première
	 * créature sur la ligne de visée, sinon le bout de la portée). Un Soleil Noir géant part de haut et descend sur la cible.
	 */
	static Vec3 aim(ServerPlayer p, Vec3 from) {
		YamiConfig cfg = YamiConfig.get();
		Vec3 eye = p.getEyePosition();
		Vec3 look = p.getLookAngle().normalize();
		Vec3 end = eye.add(look.scale(cfg.sunRange));
		net.minecraft.world.phys.BlockHitResult bh = p.level().clip(new net.minecraft.world.level.ClipContext(eye, end,
				net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, p));
		Vec3 target = bh.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK ? bh.getLocation() : end;
		double best = eye.distanceToSqr(target);
		for (LivingEntity e : YamiAbilities.targets(p, (ServerLevel) p.level(), new AABB(eye, target).inflate(1.5))) {
			var hit = e.getBoundingBox().inflate(0.4).clip(eye, target);
			if (hit.isPresent() && eye.distanceToSqr(hit.get()) < best) {
				best = eye.distanceToSqr(hit.get());
				target = e.position().add(0, e.getBbHeight() * 0.5, 0);
			}
		}
		Vec3 d = target.subtract(from);
		return d.lengthSqr() < 1.0E-4 ? look : d.normalize();
	}

	// ------------------------------------------------------------------ projectile

	/** Soleil Noir lancé : vole, percute, se comprime puis explose. Compatible avec les clashs. */
	static final class Sun implements ClashAttack {
		final int id;
		final ServerPlayer owner;
		final ServerLevel level;
		final List<UUID> recipients;
		final double k;
		Vec3 pos;
		Vec3 start;
		Vec3 dir;
		double speed;
		double radius;
		float damage;
		double blast;
		int age;
		int impactAge = -1;
		boolean clashing;
		boolean done;

		Sun(int id, ServerPlayer owner, ServerLevel level, Vec3 pos, double radius, double k, float damage, double blast, List<UUID> recipients) {
			this.id = id;
			this.owner = owner;
			this.level = level;
			this.pos = pos;
			this.start = pos;
			this.radius = radius;
			this.k = k;
			this.damage = damage;
			this.blast = blast;
			this.recipients = new ArrayList<>(recipients);
			YamiConfig cfg = YamiConfig.get();
			this.speed = cfg.sunSpeed * (1.12 - 0.3 * k);
			this.dir = aim(owner, pos);
		}

		/** La sphère (centre c, rayon r) touche-t-elle la boîte ? (point de la boîte le plus proche du centre) */
		private static boolean touches(AABB b, Vec3 c, double r) {
			double x = Mth.clamp(c.x, b.minX, b.maxX), y = Mth.clamp(c.y, b.minY, b.maxY), z = Mth.clamp(c.z, b.minZ, b.maxZ);
			return c.distanceToSqr(x, y, z) <= r * r;
		}

		YamiDarkPayload packet(int op) {
			return YamiDarkPayload.of(op, owner.getId(), null, new int[] {id, YamiPose.SUN_RELEASE},
					new float[] {(float) pos.x, (float) pos.y, (float) pos.z, (float) (dir.x * speed), (float) (dir.y * speed),
							(float) (dir.z * speed), (float) radius, (float) k, (float) blast});
		}

		void tick(YamiConfig cfg) {
			age++;
			if (impactAge >= 0) {
				tickImpact(cfg);
				return;
			}
			if (clashing) {
				return;   // le ClashManager le tient
			}
			if (age <= YamiPose.SUN_RELEASE) {
				// encore dans la main : il suit le bras qui le projette
				if (owner.isAlive() && owner.level() == level) {
					pos = center(owner, k, 0);
					start = pos;
					dir = aim(owner, pos);
				}
				if (age == YamiPose.SUN_RELEASE) {
					send(level, recipients, packet(YamiDarkPayload.SUN_POS));
				}
				return;
			}
			Vec3 next = pos.add(dir.scale(speed));
			if (!level.isLoaded(BlockPos.containing(next)) || next.distanceTo(start) > cfg.sunRange) {
				pos = next;
				impact();
				return;
			}
			// créatures : la sphère entière est la hitbox
			for (LivingEntity e : YamiAbilities.targets(owner, level, new AABB(next, next).inflate(radius + 0.5))) {
				if (touches(e.getBoundingBox(), next, radius * 0.9)) {
					pos = next;
					impact();
					return;
				}
			}
			// blocs : le cœur de la sphère touche le décor
			double core = Math.max(0.25, radius * 0.55);
			if (!level.noCollision(new AABB(next, next).inflate(core))) {
				impact();
				return;
			}
			pos = next;
			if (age % 6 == 0) {
				YamiFx.sound(level, pos, SoundEvents.ELYTRA_FLYING, (float) (0.4 + 0.6 * k), 0.4F);
			}
		}

		void impact() {
			if (impactAge >= 0) {
				return;
			}
			impactAge = 0;
			send(level, recipients, packet(YamiDarkPayload.SUN_IMPACT));
			YamiFx.sound(level, pos, SoundEvents.WARDEN_SONIC_CHARGE, (float) (1.4 + k), 0.4F);
		}

		/** Compression (les ténèbres se replient et aspirent un instant), puis explosion gravitationnelle. */
		private void tickImpact(YamiConfig cfg) {
			impactAge++;
			if (impactAge < COMPRESS) {
				for (LivingEntity e : YamiAbilities.targets(owner, level, new AABB(pos, pos).inflate(blast))) {
					pull(e, pos, blast, 0.06 + 0.06 * k);
				}
				return;
			}
			if (impactAge == COMPRESS) {
				explode(cfg);
			}
			if (impactAge >= COMPRESS + 4) {
				done = true;
			}
		}

		private void explode(YamiConfig cfg) {
			explosions++;
			for (LivingEntity e : YamiAbilities.targets(owner, level, new AABB(pos, pos).inflate(blast))) {
				Vec3 c = e.position().add(0, e.getBbHeight() * 0.5, 0);
				double d = c.distanceTo(pos);
				if (d > blast) {
					continue;
				}
				double fall = 1.0 - 0.6 * (d / blast);
				YamiAbilities.hurt(level, owner, e, (float) (damage * fall));
				Vec3 out = d < 0.1 ? new Vec3(0, 1, 0) : c.subtract(pos).normalize();
				double kb = cfg.sunKnockback * (0.4 + 0.6 * k) * fall * YamiAbilities.resist(e);
				e.setDeltaMovement(e.getDeltaMovement().add(out.x * kb, 0.35 + Math.max(0, out.y) * kb * 0.6, out.z * kb));
				e.resetFallDistance();
				YamiAbilities.sync(e);
			}
			if (cfg.sunBreakBlocks) {
				breakBlocks(cfg);
			}
			YamiFx.sound(level, pos, SoundEvents.GENERIC_EXPLODE.value(), (float) (2.0 + 2.0 * k), 0.45F);
			YamiFx.sound(level, pos, SoundEvents.WARDEN_SONIC_BOOM, (float) (2.0 + k), 0.4F);
			YamiFx.sound(level, pos, SoundEvents.END_PORTAL_SPAWN, (float) (0.8 + k), 0.6F);
			if (cfg.sunCameraShake) {
				YamiFx.shake(level, pos, 24 + 30 * k, (int) (2 + 3 * k), 14);
			}
		}

		/**
		 * Cratère : l'implosion creuse une cuvette dans le terrain sous l'impact (rayon selon la charge, bord irrégulier) et
		 * arrache ce qui dépasse au-dessus. Rien n'est lâché ; coffres et blocs à contenu, liquides, blocs trop durs et zones
		 * protégées (village de départ, spawn, bordure, mayInteract des mods de protection) sont épargnés ; aucun chunk chargé.
		 */
		private void breakBlocks(YamiConfig cfg) {
			double r = Mth.lerp(k, cfg.sunMinCraterRadius, cfg.sunMaxCraterRadius);
			if (r < 0.5) {
				return;
			}
			// centre du cratère : le sol sous la sphère (elle touche le sol par son bord, son centre est plus haut)
			BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
			double groundY = pos.y;
			for (int dy = 0; dy <= (int) Math.ceil(radius) + 2; dy++) {
				m.set(pos.x, pos.y - dy, pos.z);
				if (!level.isLoaded(m)) {
					break;
				}
				if (!level.getBlockState(m).getCollisionShape(level, m).isEmpty()) {
					groundY = m.getY() + 1.0;
					break;
				}
			}
			Vec3 c = new Vec3(pos.x, groundY, pos.z);
			double depth = r * cfg.sunCraterDepth;
			int ri = (int) Math.ceil(r * 1.15);
			int up = (int) Math.ceil(Math.max(r * 0.8, pos.y - groundY + radius * 0.6));
			int removed = 0;
			for (int dx = -ri; dx <= ri; dx++) {
				for (int dz = -ri; dz <= ri; dz++) {
					// bord irrégulier : le rayon varie avec l'angle
					double ang = Math.atan2(dz, dx);
					double rr = r * (1.0 + 0.1 * Math.sin(ang * 5 + id) + 0.06 * Math.sin(ang * 11 + id * 3));
					double h2 = (dx * dx + dz * dz) / (rr * rr);
					if (h2 > 1.0) {
						continue;
					}
					for (int dy = -(int) Math.ceil(depth) - 1; dy <= up; dy++) {
						double y = c.y + dy + 0.5;
						boolean inside;
						if (y < c.y) {
							double e = (c.y - y) / depth;
							inside = h2 + e * e <= 1.0;   // cuvette
						} else {
							double e = (y - c.y) / Math.max(1.0, r * 0.8);
							inside = h2 + e * e <= 1.0;   // ce qui dépasse au-dessus (talus, troncs, murets)
						}
						if (!inside) {
							continue;
						}
						m.set(Mth.floor(c.x) + dx, Mth.floor(y), Mth.floor(c.z) + dz);
						if (!level.isLoaded(m)) {
							continue;
						}
						BlockState st = level.getBlockState(m);
						if (st.isAir() || st.hasBlockEntity() || !st.getFluidState().isEmpty()) {
							continue;
						}
						float hard = st.getDestroySpeed(level, m);
						if (hard < 0 || hard > cfg.sunBreakMaxHardness || !ZushiTerrain.allowed(level, m, owner)) {
							continue;
						}
						if (removed % 6 == 0) {
							level.levelEvent(2001, m, net.minecraft.world.level.block.Block.getId(st));   // éclats et bruit du bloc
						}
						level.setBlock(m, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),
								net.minecraft.world.level.block.Block.UPDATE_ALL | net.minecraft.world.level.block.Block.UPDATE_SUPPRESS_DROPS);
						removed++;
					}
				}
			}
			craterBlocks += removed;
		}

		// ---- ClashAttack (contre un Entei, un Raigo...)

		@Override
		public ClashProfile profile() {
			return ClashProfiles.BLACK_SUN;
		}

		@Override
		public ServerLevel level() {
			return level;
		}

		@Override
		public UUID ownerId() {
			return owner.getUUID();
		}

		@Override
		public Vec3 position() {
			return pos;
		}

		@Override
		public Vec3 direction() {
			return dir;
		}

		@Override
		public double radius() {
			return radius;
		}

		@Override
		public double visualRadius() {
			return radius * 1.25;
		}

		@Override
		public double charge() {
			return Math.max(0.2, k);
		}

		@Override
		public double blastRadius() {
			return blast;
		}

		@Override
		public double blastDamage() {
			return damage;
		}

		@Override
		public boolean isClashable() {
			return !clashing && !done && impactAge < 0 && age > YamiPose.SUN_RELEASE;
		}

		@Override
		public boolean isRemoved() {
			return done;
		}

		@Override
		public void clashBegin() {
			clashing = true;
		}

		@Override
		public void clashHold(Vec3 center, double scale, double intensity, int tick) {
			pos = center;
			if (tick % 2 == 0) {
				send(level, recipients, YamiDarkPayload.of(YamiDarkPayload.SUN_POS, owner.getId(), null, new int[] {id, 0},
						new float[] {(float) pos.x, (float) pos.y, (float) pos.z, 0, 0, 0, (float) (radius * scale), (float) k, (float) blast}));
			}
		}

		@Override
		public void clashRedirect(Vec3 d) {
			if (d.lengthSqr() > 1.0E-6) {
				dir = d.normalize();
			}
		}

		@Override
		public void clashVictory(ClashBonus bonus) {
			clashing = false;
			radius *= bonus.size();
			blast *= bonus.blastRadius();
			damage *= (float) bonus.damage();
			start = pos;
			send(level, recipients, packet(YamiDarkPayload.SUN_POS));
		}

		@Override
		public void clashDefeat() {
			clashing = false;
			done = true;
			send(level, recipients, YamiDarkPayload.of(YamiDarkPayload.SUN_GONE, owner.getId(), null, new int[] {id}, null));
		}

		@Override
		public void clashAbsorbed() {
			clashDefeat();
		}
	}

	// ------------------------------------------------------------------ nettoyage

	/** Coupe la charge (mort, déconnexion, fruit retiré...). Les Soleils déjà lancés finissent leur course. */
	static boolean forget(UUID id) {
		Charge c = CHARGES.get(id);
		if (c == null) {
			return false;
		}
		cancel(c);
		return true;
	}

	static void cleanupAll() {
		for (Charge c : List.copyOf(CHARGES.values())) {
			cancel(c);
		}
		CHARGES.clear();
		for (Sun s : SUNS) {
			if (!s.done) {
				s.done = true;
				send(s.level, s.recipients, YamiDarkPayload.of(YamiDarkPayload.SUN_GONE, s.owner.getId(), null, new int[] {s.id}, null));
			}
		}
		SUNS.clear();
	}
}
