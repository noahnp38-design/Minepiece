package minepiece.noah.ability.giraffe;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import minepiece.noah.data.ModAttachments;
import minepiece.noah.network.GiraffeFxPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import static minepiece.noah.ability.giraffe.GiraffeAbilities.canTarget;
import static minepiece.noah.ability.giraffe.GiraffeAbilities.damage;
import static minepiece.noah.ability.giraffe.GiraffeAbilities.fx;
import static minepiece.noah.ability.giraffe.GiraffeAbilities.hurt;
import static minepiece.noah.ability.giraffe.GiraffeAbilities.knock;
import static minepiece.noah.ability.giraffe.GiraffeAbilities.sound;
import static minepiece.noah.ability.giraffe.GiraffeAbilities.state;
import static minepiece.noah.ability.giraffe.GiraffeAbilities.targets;
import static minepiece.noah.ability.giraffe.GiraffeAbilities.world;

/**
 * Les quatre techniques du Ushi Ushi no Mi (côté serveur : collisions, dégâts, recul, effets envoyés aux clients). Les
 * positions du cou viennent de GiraffeAnim (mêmes fonctions que le rendu) : ce qui touche est exactement ce qui est dessiné.
 */
final class GiraffeAttacks {
	private GiraffeAttacks() {}

	abstract static class Attack {
		final ServerLevel level;
		final UUID owner;
		final long start;

		Attack(ServerLevel level, ServerPlayer p, long start) {
			this.level = level;
			this.owner = p.getUUID();
			this.start = start;
		}

		abstract int anim();

		void start(ServerPlayer p) {}

		/** @param t ticks depuis le lancement ; @return false quand l'attaque est terminée */
		abstract boolean tick(ServerPlayer p, int t);
	}

	/** Premier bloc solide sur le segment (point d'impact et face touchée), ou null. */
	static BlockHitResult clip(ServerLevel level, ServerPlayer p, Vec3 from, Vec3 to) {
		BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		return hit.getType() == HitResult.Type.MISS ? null : hit;
	}

	/** Distance libre de from dans la direction dir, jusqu'à max. */
	static double freeDistance(ServerLevel level, ServerPlayer p, Vec3 from, Vec3 dir, double max) {
		BlockHitResult hit = clip(level, p, from, from.add(dir.scale(max)));
		return hit == null ? max : hit.getLocation().distanceTo(from);
	}

	/** Entités entre a et b (boîte balayée de demi-largeur r), triées par le parcours. */
	static List<LivingEntity> sweep(ServerLevel level, ServerPlayer p, Vec3 a, Vec3 b, double r) {
		AABB box = new AABB(a, b).inflate(r);
		Vec3 ab = b.subtract(a);
		double len2 = Math.max(1.0E-6, ab.lengthSqr());
		return targets(p, level, box).stream().filter(e -> {
			Vec3 c = e.getBoundingBox().getCenter();
			double k = Math.max(0.0, Math.min(1.0, c.subtract(a).dot(ab) / len2));
			Vec3 q = a.add(ab.scale(k));
			// distance au segment, mesurée jusqu'à la boîte de l'entité (pas seulement son centre)
			return e.getBoundingBox().inflate(r).contains(q) || c.distanceTo(q) <= r + e.getBbWidth() * 0.5;
		}).toList();
	}

	// ================================================================== W : Rankyaku « Sen »

	/** La jambe monte puis frappe le sol : une lame d'air rectiligne part droit devant (ligne, pas une courbe). */
	static final class Sen extends Attack {
		Sen(ServerLevel level, ServerPlayer p, long start) {
			super(level, p, start);
		}

		@Override
		int anim() {
			return GiraffeAnim.ANIM_SEN;
		}

		@Override
		void start(ServerPlayer p) {
			GiraffeAbilities.applyRoot(p, -0.5);
			sound(level, p.position(), SoundEvents.PLAYER_ATTACK_SWEEP, 0.8F, 0.5F);
		}

		@Override
		boolean tick(ServerPlayer p, int t) {
			if (t == GiraffeAnim.SEN_FIRE) {
				GiraffeState s = state(p);
				int form = s.form();
				Vec3 dir = p.getLookAngle().normalize();
				Vec3 start = GiraffeAnim.toWorld(p.position(), p.getYRot(), GiraffeAnim.senStart(form, p.getScale()));
				double size = GiraffeAnim.senSize(form);
				double len = freeDistance(level, p, start, dir, GiraffeAnim.SEN_RANGE);
				GiraffeConfig c = GiraffeConfig.get();
				double base = form == GiraffeAnim.GIRAFFE ? c.senDamageGiraffe : form == GiraffeAnim.HYBRID ? c.senDamageHybrid : c.senDamageHuman;
				GiraffeAbilities.BLADES.add(new Blade(level, p, start, dir, size, len, damage(p, base)));
				fx(level, GiraffeFxPayload.SEN, start, dir, size, len, p.getId());
				// le pied frappe le sol : poussière sous le lanceur
				fx(level, GiraffeFxPayload.DUST, p.position(), Vec3.ZERO, 0.7 * size, 0, p.getId());
				sound(level, start, SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 1.0F, 1.5F);
				sound(level, start, SoundEvents.PLAYER_ATTACK_SWEEP, 1.0F, 1.6F);
				sound(level, p.position(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, 0.8F, 0.5F);
			}
			return t < GiraffeAnim.SEN_TICKS;
		}
	}

	/** Lame de Rankyaku en vol : 2,4 blocs / tick, traverse les ennemis, s'arrête sur un mur (aucun bloc détruit). */
	static final class Blade {
		final ServerLevel level;
		final UUID owner;
		final Vec3 start;
		final Vec3 dir;
		final double size;
		final double len;
		final float damage;
		final Set<UUID> hit = new HashSet<>();
		double travelled = 0.0;

		Blade(ServerLevel level, ServerPlayer p, Vec3 start, Vec3 dir, double size, double len, float damage) {
			this.level = level;
			this.owner = p.getUUID();
			this.start = start;
			this.dir = dir;
			this.size = size;
			this.len = len;
			this.damage = damage;
		}

		boolean fresh() {
			return travelled <= 0.0;
		}

		boolean tick(MinecraftServer server) {
			ServerPlayer p = server.getPlayerList().getPlayer(owner);
			if (p == null || p.level() != level) {
				return false;
			}
			double next = Math.min(len, travelled + GiraffeAnim.SEN_SPEED);
			Vec3 a = start.add(dir.scale(Math.max(0.0, travelled - 1.0)));
			Vec3 b = start.add(dir.scale(next));
			for (LivingEntity e : sweep(level, p, a, b, 0.75 * size)) {
				if (hit.add(e.getUUID())) {
					hurt(level, p, e, damage);
					knock(e, dir, 0.9, 0.3);
					Vec3 c = e.getBoundingBox().getCenter();
					fx(level, GiraffeFxPayload.SEN_HIT, c, dir, size, 0, p.getId());
					sound(level, c, SoundEvents.PLAYER_ATTACK_CRIT, 1.0F, 0.8F);
				}
			}
			travelled = next;
			if (travelled >= len - 1.0E-3) {
				if (len < GiraffeAnim.SEN_RANGE - 0.01) {
					Vec3 w = start.add(dir.scale(len));
					fx(level, GiraffeFxPayload.SEN_HIT, w, dir, size, 1, p.getId());
					sound(level, w, SoundEvents.PLAYER_ATTACK_SWEEP, 1.0F, 1.2F);
					level.sendParticles(ParticleTypes.CLOUD, w.x, w.y, w.z, 6, 0.3, 0.3, 0.3, 0.06);
				}
				return false;
			}
			return true;
		}
	}

	// ================================================================== X : Kyoku Bigan « Kirimanjaro »

	/** Kirin Hōdai (à quatre pattes, cou rentré dans le corps) puis le cou part comme un boulet de canon. */
	static final class Bigan extends Attack {
		final Set<UUID> hit = new HashSet<>();
		Vec3 lastHead;

		Bigan(ServerLevel level, ServerPlayer p, long start) {
			super(level, p, start);
		}

		@Override
		int anim() {
			return GiraffeAnim.ANIM_BIGAN;
		}

		@Override
		void start(ServerPlayer p) {
			GiraffeAbilities.applyRoot(p, -1.0);
			sound(level, p.position(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), 1.0F, 0.5F);
			sound(level, p.position(), SoundEvents.BREEZE_INHALE, 0.9F, 0.6F);
		}

		private Vec3 head(ServerPlayer p, GiraffeState s, float t) {
			GiraffeAnim.Neck n = GiraffeAnim.attackNeck(s.form(), GiraffeAnim.ANIM_BIGAN, t, p.getScale(), s.pitch(), s.limit());
			return n == null ? null : world(p, s, n.head());
		}

		@Override
		boolean tick(ServerPlayer p, int t) {
			GiraffeState s = state(p);
			if (t == 2) {
				fx(level, GiraffeFxPayload.DUST, p.position(), Vec3.ZERO, 1.4, 0, p.getId());
			}
			if (t == GiraffeAnim.BIGAN_HODAI) {
				// visée définitive au moment de la détente (le corps se tourne vers elle)
				float yaw = p.getYRot();
				float pitch = Math.max(-60.0F, Math.min(60.0F, p.getXRot()));
				GiraffeState aimed = s.withAim(yaw, pitch, 0.0F);
				GiraffeAnim.Neck n0 = GiraffeAnim.attackNeck(s.form(), GiraffeAnim.ANIM_BIGAN, t, p.getScale(), pitch, 0.0F);
				Vec3 base = world(p, aimed, n0.base());
				Vec3 dir = world(p, aimed, n0.base().add(GiraffeAnim.aimLocal(pitch))).subtract(base);
				double range = GiraffeAnim.biganRange(s.form());
				double free = freeDistance(level, p, base, dir, range + 0.4);
				float limit = (float) Math.max(0.6, Math.min(range, free - 0.35));
				s = aimed.withAim(yaw, pitch, limit);
				p.setAttached(ModAttachments.GIRAFFE, s);
				lastHead = world(p, s, n0.head());
				sound(level, base, SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 1.2F, 0.7F);
				sound(level, base, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.0F, 0.6F);
			}
			int flyEnd = GiraffeAnim.BIGAN_HODAI + GiraffeAnim.BIGAN_FLY;
			if (t > GiraffeAnim.BIGAN_HODAI && t <= flyEnd && lastHead != null) {
				Vec3 h = head(p, s, t);
				if (h != null) {
					double r = 0.55 * Math.max(1.0, p.getScale());
					Vec3 dir = h.subtract(lastHead);
					for (LivingEntity e : sweep(level, p, lastHead, h, r)) {
						if (hit.add(e.getUUID())) {
							hurt(level, p, e, damage(p, GiraffeConfig.get().kirimanjaroDamage));
							knock(e, dir, 2.3, 0.45);
							Vec3 c = e.getBoundingBox().getCenter();
							fx(level, GiraffeFxPayload.SQUARE, c, dir.normalize(), 1.0, 0, p.getId());
							sound(level, c, SoundEvents.PLAYER_ATTACK_STRONG, 1.3F, 0.6F);
							sound(level, c, SoundEvents.IRON_GOLEM_ATTACK, 1.0F, 0.7F);
						}
					}
					lastHead = h;
					if (t == flyEnd && s.limit() < GiraffeAnim.biganRange(s.form()) - 0.05F) {
						wallImpact(p, s, h, dir.normalize());
					}
				}
			}
			return t < GiraffeAnim.BIGAN_TICKS;
		}

		/** Le museau carré frappe le mur : onde de choc carrée et, si la config le permet, un trou carré. */
		private void wallImpact(ServerPlayer p, GiraffeState s, Vec3 at, Vec3 dir) {
			fx(level, GiraffeFxPayload.SQUARE, at, dir, s.form() == GiraffeAnim.GIRAFFE ? 1.5 : 1.2, 1, p.getId());
			sound(level, at, SoundEvents.ANVIL_LAND, 0.6F, 1.6F);
			sound(level, at, SoundEvents.GENERIC_EXPLODE.value(), 0.5F, 1.4F);
			if (GiraffeConfig.get().kirimanjaroHole) {
				boolean haki = GiraffeAbilities.haki(p);
				// le museau s'arrête 0,35 bloc avant le mur : le trou commence dans le premier bloc du mur
				squareHole(p, at.add(dir.scale(0.75)), dir, s.form() == GiraffeAnim.GIRAFFE ? 3 : 2, haki ? 4 : 3);
			}
		}

		/** Trou carré de section n x n et de profondeur depth dans l'axe principal de dir (blocs retirés sans objets). */
		private void squareHole(ServerPlayer p, Vec3 at, Vec3 dir, int n, int depth) {
			Direction axis = Direction.getApproximateNearest(dir.x, dir.y, dir.z);
			Direction u = axis.getAxis() == Direction.Axis.Y ? Direction.EAST : Direction.UP;
			Direction v = axis.getAxis() == Direction.Axis.X ? Direction.SOUTH : axis.getAxis() == Direction.Axis.Z ? Direction.EAST : Direction.SOUTH;
			BlockPos c = BlockPos.containing(at);
			int lo = -(n - 1) / 2;
			int fxCount = 0;
			for (int d = 0; d < depth; d++) {
				for (int i = lo; i < lo + n; i++) {
					for (int j = lo; j < lo + n; j++) {
						BlockPos q = c.relative(axis, d).relative(u, i).relative(v, j);
						BlockState st = level.getBlockState(q);
						if (breakable(p, q, st)) {
							if (fxCount++ < 8) {
								level.destroyBlock(q, false, p);
							} else {
								level.setBlock(q, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
								level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, st), q.getX() + 0.5, q.getY() + 0.5, q.getZ() + 0.5,
										4, 0.3, 0.3, 0.3, 0.1);
							}
						}
					}
				}
			}
		}

		private boolean breakable(ServerPlayer p, BlockPos pos, BlockState st) {
			if (st.isAir() || !st.getFluidState().isEmpty() || st.hasBlockEntity() || !level.isLoaded(pos)) {
				return false;
			}
			float h = st.getDestroySpeed(level, pos);
			if (h < 0.0F || h > GiraffeConfig.get().holeMaxBlockHardness || st.is(BlockTags.WITHER_IMMUNE)) {
				return false;
			}
			if (minepiece.noah.world.shells.ShellsTownProtection.isProtected(level, pos)) {
				return false;
			}
			return minepiece.noah.ability.zushi.ZushiTerrain.allowed(level, pos, p);
		}
	}

	// ================================================================== C : Henchikirin puis Mōchikirin

	/** Le cou fouette : cinq coups de tête qui s'abattent devant (pluie de coups), puis un coup de tête droit devant. */
	static final class Henchi extends Attack {
		final Set<UUID> thrustHit = new HashSet<>();

		Henchi(ServerLevel level, ServerPlayer p, long start) {
			super(level, p, start);
		}

		@Override
		int anim() {
			return GiraffeAnim.ANIM_HENCHI;
		}

		@Override
		void start(ServerPlayer p) {
			GiraffeAbilities.applyRoot(p, -0.85);
			// visée : l'ennemi le plus proche devant (cône de 60°, 9 blocs) recentre la pluie de coups de tête sur lui
			GiraffeState s = state(p);
			Vec3 eye = p.position();
			Vec3 fwd = GiraffeAnim.forward(p.getYRot());
			LivingEntity best = null;
			double bestD = 1.0E9;
			for (LivingEntity e : targets(p, level, p.getBoundingBox().inflate(9.0, 3.0, 9.0))) {
				Vec3 d = e.position().subtract(eye);
				Vec3 flat = new Vec3(d.x, 0, d.z);
				double dist = flat.length();
				if (dist < 1.5 || dist > 9.0 || flat.normalize().dot(fwd) < 0.5) {
					continue;
				}
				if (dist < bestD && clip(level, p, p.getEyePosition(), e.getBoundingBox().getCenter()) == null) {
					best = e;
					bestD = dist;
				}
			}
			if (best != null) {
				Vec3 d = best.position().subtract(eye);
				float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
				double k = s.form() == GiraffeAnim.GIRAFFE ? 1.25 : 1.0;
				float dist = (float) Math.max(3.0 * k, Math.min(7.0 * k, bestD));
				p.setAttached(ModAttachments.GIRAFFE, s.withAim(yaw, s.pitch(), dist));
			}
			sound(level, p.position(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), 1.0F, 0.7F);
		}

		@Override
		boolean tick(ServerPlayer p, int t) {
			GiraffeState s = state(p);
			int form = s.form();
			double k = form == GiraffeAnim.GIRAFFE ? 1.25 : 1.0;
			for (int i = 0; i < GiraffeAnim.HENCHI_STRIKES.length; i++) {
				if (t == GiraffeAnim.HENCHI_STRIKES[i] - 1) {
					sound(level, p.position(), SoundEvents.PLAYER_ATTACK_SWEEP, 0.7F, 0.8F + 0.1F * i);
				}
				if (t != GiraffeAnim.HENCHI_STRIKES[i]) {
					continue;
				}
				Vec3 at = world(p, s, GiraffeAnim.henchiStrike(form, i, s.limit()));
				double r = 1.9 * k;
				AABB zone = new AABB(at.x - r, at.y - 1.0, at.z - r, at.x + r, at.y + 2.4 * k, at.z + r);
				for (LivingEntity e : targets(p, level, zone)) {
					double dx = e.getX() - at.x, dz = e.getZ() - at.z;
					if (dx * dx + dz * dz > (r + e.getBbWidth() * 0.5) * (r + e.getBbWidth() * 0.5)) {
						continue;
					}
					hurt(level, p, e, damage(p, GiraffeConfig.get().henchikirinDamage));
					knock(e, e.position().subtract(p.position()), 0.45, 0.25);
				}
				fx(level, GiraffeFxPayload.STRIKE, at, Vec3.ZERO, k, 0, p.getId());
				sound(level, at, SoundEvents.PLAYER_ATTACK_STRONG, 1.0F, 0.7F + 0.08F * i);
				sound(level, at, SoundEvents.MACE_SMASH_GROUND, 0.5F, 1.3F);
			}
			if (t == GiraffeAnim.HENCHI_THRUST - 1 || t == GiraffeAnim.HENCHI_THRUST) {
				GiraffeAnim.Neck n = GiraffeAnim.attackNeck(form, GiraffeAnim.ANIM_HENCHI, t, p.getScale(), s.pitch(), s.limit());
				Vec3 a = world(p, s, n.base());
				Vec3 b = world(p, s, n.head());
				Vec3 dir = b.subtract(a);
				for (LivingEntity e : sweep(level, p, a, b, 0.9 * k)) {
					if (thrustHit.add(e.getUUID())) {
						hurt(level, p, e, damage(p, GiraffeConfig.get().mochikirinDamage));
						knock(e, dir, 1.9, 0.45);
						fx(level, GiraffeFxPayload.STRIKE, e.getBoundingBox().getCenter(), dir.normalize(), k, 1, p.getId());
						sound(level, e.position(), SoundEvents.IRON_GOLEM_ATTACK, 1.0F, 0.8F);
					}
				}
				if (t == GiraffeAnim.HENCHI_THRUST) {
					fx(level, GiraffeFxPayload.STRIKE, b, dir.normalize(), k, 1, p.getId());
					sound(level, b, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.2F, 0.6F);
					sound(level, b, SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 0.8F, 1.3F);
				}
			}
			return t < GiraffeAnim.HENCHI_TICKS;
		}
	}

	// ================================================================== V : Rankyaku « Amane Dachi »

	/**
	 * En équilibre sur une main (l'hybride ; la girafe se dresse sur ses pattes avant), le corps tourne de plus en plus vite, le
	 * cou tendu en contrepoids ; au lâcher, les deux jambes frappent : un cercle de Rankyaku part tout autour, et une énorme
	 * lame file droit devant (comme contre Zoro) en tranchant une fine bande de blocs tendres sur son passage.
	 */
	static final class Amane extends Attack {
		final Set<UUID> hit = new HashSet<>();
		final Set<UUID> bladeHit = new HashSet<>();
		Vec3 center;
		Vec3 bladeStart;
		Vec3 bladeDir;
		double bladeLen;
		double bladeHalf;
		double travelled;
		int cut;

		Amane(ServerLevel level, ServerPlayer p, long start) {
			super(level, p, start);
		}

		@Override
		int anim() {
			return GiraffeAnim.ANIM_AMANE;
		}

		@Override
		void start(ServerPlayer p) {
			GiraffeAbilities.applyRoot(p, -1.0);
			center = p.position();
			sound(level, center, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 1.0F, 0.6F);
		}

		@Override
		boolean tick(ServerPlayer p, int t) {
			GiraffeState s = state(p);
			Vec3 c = p.position();
			double ringY = GiraffeAnim.amaneRingY(s.form(), p.getScale());
			if (t == 8) {
				fx(level, GiraffeFxPayload.DUST, c, Vec3.ZERO, 2.2, 0, p.getId());
			}
			if (t < GiraffeAnim.AMANE_RELEASE && t > 6 && t % 5 == 0) {
				sound(level, c, SoundEvents.ELYTRA_FLYING, 0.5F, 0.7F + t / 40.0F);
			}
			// le tourbillon repousse un peu ce qui est tout près (pas de dégâts avant le lâcher)
			if (t > 14 && t < GiraffeAnim.AMANE_RELEASE && t % 2 == 0) {
				for (LivingEntity e : targets(p, level, p.getBoundingBox().inflate(2.6, 0.5, 2.6))) {
					knock(e, e.position().subtract(c), 0.18, 0.04);
				}
			}
			if (t == GiraffeAnim.AMANE_RELEASE) {
				double max = GiraffeAnim.amaneRadius(GiraffeAnim.AMANE_RELEASE + GiraffeAnim.AMANE_RING, s.form());
				fx(level, GiraffeFxPayload.RING, c, Vec3.ZERO, max, ringY, p.getId());
				sound(level, c, SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 1.6F, 0.6F);
				sound(level, c, SoundEvents.ENDER_DRAGON_FLAP, 1.4F, 0.8F);
				sound(level, c, SoundEvents.PLAYER_ATTACK_SWEEP, 1.4F, 0.5F);
				launchBlade(p, s, c, GiraffeAnim.amaneBladeY(s.form(), p.getScale()));
			}
			double r1 = GiraffeAnim.amaneRadius(t, s.form());
			if (r1 > 0.0) {
				ring(p, c, ringY, t == GiraffeAnim.AMANE_RELEASE ? 0.0 : Math.max(0.0, GiraffeAnim.amaneRadius(t - 1, s.form())), r1);
			}
			if (bladeDir != null && travelled < bladeLen) {
				tickBlade(p);
			}
			return t < GiraffeAnim.AMANE_TICKS || (bladeDir != null && travelled < bladeLen);
		}

		/** Le cercle de Rankyaku entre les rayons r0 et r1 (un mur protège la cible). */
		private void ring(ServerPlayer p, Vec3 c, double ringY, double r0, double r1) {
			double y0 = c.y - 0.6, y1 = c.y + ringY + 1.9;
			Vec3 ringCenter = new Vec3(c.x, c.y + ringY, c.z);
			for (LivingEntity e : targets(p, level, new AABB(c.x - r1 - 1, y0, c.z - r1 - 1, c.x + r1 + 1, y1, c.z + r1 + 1))) {
				if (hit.contains(e.getUUID()) || e.getBoundingBox().maxY < y0 || e.getBoundingBox().minY > y1) {
					continue;
				}
				double d = Math.sqrt((e.getX() - c.x) * (e.getX() - c.x) + (e.getZ() - c.z) * (e.getZ() - c.z));
				double half = e.getBbWidth() * 0.5 + 0.5;
				if (d < r0 - half || d > r1 + half) {
					continue;
				}
				Vec3 tc = e.getBoundingBox().getCenter();
				Vec3 from = new Vec3(ringCenter.x, Math.max(e.getBoundingBox().minY + 0.2, Math.min(ringCenter.y, e.getBoundingBox().maxY - 0.2)), ringCenter.z);
				if (clip(level, p, from, new Vec3(tc.x, from.y, tc.z)) != null) {
					continue;
				}
				hit.add(e.getUUID());
				Vec3 out = e.position().subtract(c);
				hurt(level, p, e, damage(p, GiraffeConfig.get().amaneDamage));
				knock(e, out, 1.6, 0.5);
				fx(level, GiraffeFxPayload.SEN_HIT, new Vec3(tc.x, from.y, tc.z), new Vec3(-out.z, 0, out.x).normalize(), 1.4, 0, p.getId());
				sound(level, tc, SoundEvents.PLAYER_ATTACK_CRIT, 1.0F, 0.7F);
			}
		}

		/** La grande lame part du corps, à hauteur des jambes, dans la direction visée au lancement (horizontale). */
		private void launchBlade(ServerPlayer p, GiraffeState s, Vec3 c, double y) {
			bladeDir = GiraffeAnim.forward(s.yaw());
			bladeStart = c.add(0.0, y, 0.0).add(bladeDir.scale(0.8));
			bladeHalf = GiraffeAnim.amaneBladeHalf(s.form());
			bladeLen = stopDistance(p, bladeStart, bladeDir, GiraffeAnim.AMANE_BLADE_RANGE);
			travelled = 0.0;
			fx(level, GiraffeFxPayload.AMANE_BLADE, bladeStart, bladeDir, bladeHalf, bladeLen, p.getId());
			sound(level, bladeStart, SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 2.0F, 0.45F);
			sound(level, bladeStart, SoundEvents.PLAYER_ATTACK_SWEEP, 2.0F, 0.4F);
		}

		/** Distance avant le premier bloc qui arrête la lame (au milieu de sa trajectoire) : tout bloc dur, pas les blocs tranchés. */
		private double stopDistance(ServerPlayer p, Vec3 from, Vec3 dir, double max) {
			boolean cutting = GiraffeConfig.get().amaneCutBlocks;
			for (double d = 0.5; d < max; d += 0.5) {
				BlockPos pos = BlockPos.containing(from.add(dir.scale(d)));
				BlockState st = level.getBlockState(pos);
				if (st.getCollisionShape(level, pos).isEmpty() || (cutting && cuttable(p, pos, st))) {
					continue;
				}
				return Math.max(0.5, d - 0.3);
			}
			return max;
		}

		private void tickBlade(ServerPlayer p) {
			double next = Math.min(bladeLen, travelled + GiraffeAnim.AMANE_BLADE_SPEED);
			Vec3 side = new Vec3(-bladeDir.z, 0.0, bladeDir.x);
			Vec3 a = bladeStart.add(bladeDir.scale(Math.max(0.0, travelled - 1.0)));
			Vec3 b = bladeStart.add(bladeDir.scale(next));
			for (LivingEntity e : targets(p, level, new AABB(a, b).inflate(bladeHalf + 1.0, 2.0, bladeHalf + 1.0))) {
				if (bladeHit.contains(e.getUUID())) {
					continue;
				}
				Vec3 rel = e.position().subtract(bladeStart);
				double along = rel.dot(bladeDir), lat = Math.abs(rel.dot(side)), w = e.getBbWidth() * 0.5;
				AABB bb = e.getBoundingBox();
				if (along < travelled - 1.0 - w || along > next + w || lat > bladeHalf + w
						|| bb.maxY < bladeStart.y - 1.3 || bb.minY > bladeStart.y + 1.0) {
					continue;
				}
				bladeHit.add(e.getUUID());
				hurt(level, p, e, damage(p, GiraffeConfig.get().amaneBladeDamage));
				knock(e, bladeDir, 2.2, 0.55);
				Vec3 tc = bb.getCenter();
				fx(level, GiraffeFxPayload.SEN_HIT, new Vec3(tc.x, bladeStart.y, tc.z), side, 2.2, 0, p.getId());
				sound(level, tc, SoundEvents.PLAYER_ATTACK_CRIT, 1.2F, 0.6F);
			}
			if (GiraffeConfig.get().amaneCutBlocks) {
				cutSlice(p, travelled, next, side);
			}
			travelled = next;
			if (travelled >= bladeLen && bladeLen < GiraffeAnim.AMANE_BLADE_RANGE - 0.5) {
				// la lame s'écrase sur un bloc dur : grande entaille dans la paroi
				Vec3 end = bladeStart.add(bladeDir.scale(bladeLen));
				fx(level, GiraffeFxPayload.SEN_HIT, end, bladeDir, 3.0F, 1, p.getId());
				sound(level, end, SoundEvents.GENERIC_EXPLODE.value(), 0.8F, 1.3F);
			}
		}

		/**
		 * Tranche une fine bande (un bloc de haut, au niveau de la lame) de blocs tendres entre les distances from et to :
		 * troncs, feuilles, terre, planches, plantes. Jamais les coffres (entités de bloc), les liquides, les blocs durs, ni
		 * le village de départ et les zones protégées.
		 */
		private void cutSlice(ServerPlayer p, double from, double to, Vec3 side) {
			int max = GiraffeConfig.get().amaneCutMaxBlocks;
			if (cut >= max) {
				return;
			}
			Vec3[] corners = {
					bladeStart.add(bladeDir.scale(from)).add(side.scale(bladeHalf)), bladeStart.add(bladeDir.scale(from)).add(side.scale(-bladeHalf)),
					bladeStart.add(bladeDir.scale(to)).add(side.scale(bladeHalf)), bladeStart.add(bladeDir.scale(to)).add(side.scale(-bladeHalf))};
			double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
			for (Vec3 q : corners) {
				minX = Math.min(minX, q.x);
				maxX = Math.max(maxX, q.x);
				minZ = Math.min(minZ, q.z);
				maxZ = Math.max(maxZ, q.z);
			}
			int y = (int) Math.floor(bladeStart.y);
			int loud = 0;
			for (int x = (int) Math.floor(minX); x <= (int) Math.floor(maxX); x++) {
				for (int z = (int) Math.floor(minZ); z <= (int) Math.floor(maxZ); z++) {
					double rx = x + 0.5 - bladeStart.x, rz = z + 0.5 - bladeStart.z;
					double along = rx * bladeDir.x + rz * bladeDir.z;
					double lat = Math.abs(rx * side.x + rz * side.z);
					// bord avant en croissant : les côtés de la lame suivent un peu derrière le milieu
					double lag = 1.6 * (lat / bladeHalf) * (lat / bladeHalf);
					if (along + lag < from || along + lag >= to || lat > bladeHalf) {
						continue;
					}
					BlockPos pos = new BlockPos(x, y, z);
					BlockState st = level.getBlockState(pos);
					if (!cuttable(p, pos, st)) {
						continue;
					}
					if (loud++ < 6) {
						level.destroyBlock(pos, false, p);
					} else {
						level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
						if (loud % 3 == 0) {
							level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, st), x + 0.5, y + 0.5, z + 0.5, 4, 0.3, 0.2, 0.3, 0.08);
						}
					}
					if (++cut >= max) {
						return;
					}
				}
			}
		}

		/** Bloc tendre que la grande lame peut trancher (voir GiraffeConfig.amaneCutMaxHardness). */
		private boolean cuttable(ServerPlayer p, BlockPos pos, BlockState st) {
			if (st.isAir() || !st.getFluidState().isEmpty() || st.hasBlockEntity() || !level.isLoaded(pos)) {
				return false;
			}
			boolean soft = st.is(BlockTags.LOGS) || st.is(BlockTags.LEAVES) || st.is(BlockTags.MINEABLE_WITH_AXE)
					|| st.is(BlockTags.MINEABLE_WITH_SHOVEL) || st.is(BlockTags.MINEABLE_WITH_HOE) || st.canBeReplaced();
			if (!soft) {
				return false;
			}
			float h = st.getDestroySpeed(level, pos);
			if (h < 0.0F || h > GiraffeConfig.get().amaneCutMaxHardness || st.is(BlockTags.WITHER_IMMUNE)) {
				return false;
			}
			if (minepiece.noah.world.shells.ShellsTownProtection.isProtected(level, pos)) {
				return false;
			}
			return minepiece.noah.ability.zushi.ZushiTerrain.allowed(level, pos, p);
		}
	}
}
