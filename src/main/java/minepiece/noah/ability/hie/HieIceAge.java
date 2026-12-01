package minepiece.noah.ability.hie;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import minepiece.noah.block.ModBlocks;
import minepiece.noah.network.HieFxPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * V — Ice Age, attaque de ZONE, sans projectile (comme Aokiji qui pose la main sur la mer à Marineford) :
 * 1. Préparation (IceAgeConfig.prepTicks) : le lanceur s'accroupit et pose la main droite au sol, le givre part de sa
 *    main (client : cristaux qui poussent autour de la main) ;
 * 2. une onde de froid part du lanceur et avance au sol, anneau par anneau : la SURFACE du terrain naturel devient du sol
 *    gelé (blocs du mod), l'eau devient de la glace, de la neige et des cristaux apparaissent ; le client fait jaillir sur
 *    le front des pics et des crêtes de glace (HieFx.Age), qui restent pendant toute la durée de la zone ;
 * 3. les créatures atteintes par le front prennent des dégâts et sont prises dans la glace ({@link HieFreeze} : statues qui
 *    se brisent si on les frappe), puis ralenties ;
 * 4. brume et neige restent un moment sur la zone, les pics fondent, puis le terrain d'origine est remis en place.
 * Seuls des blocs naturels d'une liste précise sont transformés (jamais de coffre, de machine, de bloc de construction),
 * et uniquement leur surface : les bâtiments ne sont pas détruits. Même système pour la zone gelée du Pheasant Beak
 * ({@link #freezeArea}).
 */
final class HieIceAge {
	/** Mise à jour envoyée aux clients, sans réaction en chaîne des blocs voisins (rapide et sans effet de bord). */
	private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
	/** Le lanceur reste accroupi encore un peu après le départ de l'onde. */
	private static final int AFTER = 8;

	private record Change(BlockPos pos, BlockState original, BlockState placed) {}

	private static final class Wave {
		final ServerLevel level;
		final ServerPlayer owner;
		final UUID ownerId;
		final BlockPos origin;
		final Vec3 center;
		final int maxRadius;
		final float damage;
		final int lingerTicks;
		final Set<UUID> hit = new HashSet<>();
		final List<Change> changes = new ArrayList<>();
		double radius = 0.0;
		int ring = -1;
		int age = 0;
		int linger = 0;

		Wave(ServerLevel level, ServerPlayer owner, Vec3 center, int maxRadius, float damage, int lingerTicks) {
			this.level = level;
			this.owner = owner;
			this.ownerId = owner == null ? null : owner.getUUID();
			this.origin = BlockPos.containing(center);
			this.center = center;
			this.maxRadius = maxRadius;
			this.damage = damage;
			this.lingerTicks = lingerTicks;
		}
	}

	private static final class Restore {
		final ServerLevel level;
		final List<Change> changes;
		final long at;

		Restore(ServerLevel level, List<Change> changes, long at) {
			this.level = level;
			this.changes = changes;
			this.at = at;
		}
	}

	private static final class Cast {
		final ServerPlayer owner;
		final ServerLevel level;
		final long start;
		long launched = -1;

		Cast(ServerPlayer owner, ServerLevel level) {
			this.owner = owner;
			this.level = level;
			this.start = level.getGameTime();
		}
	}

	private static final List<Cast> CASTS = new ArrayList<>();
	private static final List<Wave> WAVES = new ArrayList<>();
	private static final List<Restore> RESTORES = new ArrayList<>();
	/** Positions actuellement gelées par une onde (pour ne jamais enregistrer deux fois le même bloc). */
	private static final Map<ServerLevel, Set<Long>> TOUCHED = new HashMap<>();

	private HieIceAge() {}

	// ------------------------------------------------------------------ lancement

	/** Touche pressée. @return true si la préparation commence. */
	static boolean start(ServerPlayer player, ServerLevel level) {
		for (Cast c : CASTS) {
			if (c.owner == player) {
				return false;
			}
		}
		IceAgeConfig cfg = IceAgeConfig.get();
		CASTS.add(new Cast(player, level));
		HiePose.set(player, HiePose.AGE);
		HieAbilities.anchor(player, true);
		HieArm.freeze(player);
		HieAbilities.send(level, HieFxPayload.AGE_PREP, HieAbilities.nextId(), player.position(), HieAbilities.flatLook(player), 0,
				HieAbilities.haki(player) ? 1 : 0, player.getId(), -1, cfg.prepTicks + AFTER);
		HieAbilities.sound(level, player.position(), SoundEvents.POWDER_SNOW_BREAK, 1.2F, 0.6F);
		HieAbilities.sound(level, player.position(), SoundEvents.AMETHYST_BLOCK_RESONATE, 1.0F, 0.6F);
		return true;
	}

	/** Annule une préparation en cours (mort, déconnexion, fruit retiré...). L'onde déjà partie continue. */
	static void forget(ServerPlayer player) {
		for (Iterator<Cast> it = CASTS.iterator(); it.hasNext();) {
			Cast c = it.next();
			if (c.owner == player) {
				HieAbilities.anchor(player, false);
				it.remove();
			}
		}
	}

	private static void launch(Cast c) {
		IceAgeConfig cfg = IceAgeConfig.get();
		ServerPlayer player = c.owner;
		ServerLevel level = c.level;
		c.launched = level.getGameTime();
		Vec3 at = player.position();
		addWave(level, player, at, cfg.radius, (float) cfg.damage, cfg.lingerTicks, cfg);
		HieParticles.mistBurst(level, at, cfg.radius, cfg.particleMultiplier * 1.5);
		HieAbilities.sound(level, at, SoundEvents.PLAYER_HURT_FREEZE, 3.0F, 0.5F);
		HieAbilities.sound(level, at, SoundEvents.GLASS_BREAK, 2.5F, 0.55F);
		HieAbilities.sound(level, at, SoundEvents.BREEZE_SHOOT, 2.0F, 0.6F);
		HieAbilities.sound(level, at, SoundEvents.AMETHYST_CLUSTER_PLACE, 2.0F, 0.5F);
		minepiece.noah.ability.FruitAbilities.startCooldown(player, 3, cfg.cooldownTicks);
	}

	/**
	 * Vague de gel au sol partant d'un point (impact du Pheasant Beak) : même terrain gelé, mêmes pics, même gel des
	 * créatures et même dégel que l'Ice Age, avec son propre rayon et ses propres dégâts. Le lanceur n'est jamais touché.
	 */
	static void freezeArea(ServerLevel level, ServerPlayer owner, Vec3 center, int radius, float damage) {
		IceAgeConfig cfg = IceAgeConfig.get();
		addWave(level, owner, HieAbilities.ground(level, center, 1.0, 6.0), radius, damage, Math.max(20, cfg.lingerTicks / 2), cfg);
	}

	private static void addWave(ServerLevel level, ServerPlayer owner, Vec3 center, int radius, float damage, int linger, IceAgeConfig cfg) {
		WAVES.add(new Wave(level, owner, center, radius, damage, linger));
		int travel = (int) Math.ceil(radius / cfg.speedBlocksPerTick);
		HieAbilities.send(level, HieFxPayload.AGE_WAVE, HieAbilities.nextId(), center, Vec3.ZERO, radius, cfg.speedBlocksPerTick,
				owner == null ? -1 : owner.getId(), level.getRandom().nextInt(1 << 20), travel + linger);
	}

	// ------------------------------------------------------------------ tick

	static void tick(MinecraftServer server) {
		IceAgeConfig cfg = IceAgeConfig.get();
		tickCasts(cfg);
		tickWaves(cfg);
		tickRestores();
	}

	private static void tickCasts(IceAgeConfig cfg) {
		for (Iterator<Cast> it = CASTS.iterator(); it.hasNext();) {
			Cast c = it.next();
			ServerPlayer p = c.owner;
			if (!HieAbilities.active(p, c.level)) {
				HieAbilities.anchor(p, false);
				HiePose.clear(p, HiePose.AGE);
				HieArm.thaw(p, 0);
				it.remove();
				continue;
			}
			int held = (int) (c.level.getGameTime() - c.start);
			if (c.launched < 0) {
				double fraction = cfg.prepTicks <= 0 ? 1.0 : Math.min(1.0, held / (double) cfg.prepTicks);
				Vec3 hand = p.position().add(HieAbilities.flatLook(p).scale(0.7)).add(0, 0.1, 0);
				HieParticles.mistAt(c.level, hand, 0.3 + fraction * 1.4, 2);
				if (held % 4 == 0) {
					HieAbilities.sound(c.level, hand, SoundEvents.GLASS_PLACE, 0.9F, 0.5F + (float) fraction);
				}
				if (held >= cfg.prepTicks) {
					launch(c);
				}
			} else if (c.level.getGameTime() - c.launched >= AFTER) {
				HieAbilities.anchor(p, false);
				HiePose.clear(p, HiePose.AGE);
				HieArm.thaw(p, 10);
				it.remove();
			}
		}
	}

	private static void tickWaves(IceAgeConfig cfg) {
		Iterator<Wave> it = WAVES.iterator();
		while (it.hasNext()) {
			Wave w = it.next();
			w.age++;
			if (w.radius < w.maxRadius) {
				// propagation : le front avance, on gèle les anneaux qu'il vient de franchir
				w.radius = Math.min(w.maxRadius, w.radius + cfg.speedBlocksPerTick);
				boolean water = false;
				while (w.ring < (int) w.radius) {
					w.ring++;
					water |= freezeRing(w, w.ring, cfg);
				}
				hitEntities(w, cfg);
				HieParticles.waveStep(w.level, w.origin, w.radius, cfg.particleMultiplier);
				if (w.age % 3 == 0) {
					float pitch = 1.3F + w.level.getRandom().nextFloat() * 0.5F;
					HieAbilities.sound(w.level, w.center, SoundEvents.GLASS_BREAK, 1.6F, pitch);
					HieAbilities.sound(w.level, w.center, SoundEvents.AMETHYST_BLOCK_CHIME, 2.0F, 0.7F);
				}
				if (water) {
					HieAbilities.sound(w.level, w.center, SoundEvents.GLASS_PLACE, 1.8F, 0.5F);
				}
			} else {
				// la zone reste glaciale un moment : brume, neige, et les nouveaux arrivants sont gelés aussi
				w.linger++;
				if (w.linger % 4 == 0) {
					HieParticles.ambient(w.level, w.origin, w.maxRadius, cfg.particleMultiplier);
				}
				if (w.linger % 5 == 0) {
					hitEntities(w, cfg);
				}
				if (w.linger % 40 == 0) {
					HieAbilities.sound(w.level, w.center, SoundEvents.AMETHYST_BLOCK_CHIME, 1.5F, 0.5F);
				}
				if (w.linger >= w.lingerTicks) {
					it.remove();
					if (cfg.restoreBlocks) {
						RESTORES.add(new Restore(w.level, w.changes, w.level.getGameTime() + cfg.restoreAfterTicks));
					} else {
						forgetTouched(w.level, w.changes);
					}
				}
			}
		}
	}

	// ------------------------------------------------------------------ terrain

	/** Gèle la surface des colonnes situées à la distance "ring" du centre. @return true si de l'eau a gelé. */
	private static boolean freezeRing(Wave w, int ring, IceAgeConfig cfg) {
		ServerLevel level = w.level;
		RandomSource rnd = level.getRandom();
		Set<Long> touched = TOUCHED.computeIfAbsent(level, l -> new HashSet<>());
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		BlockPos.MutableBlockPos up = new BlockPos.MutableBlockPos();
		double inner = ring <= 0 ? -1.0 : (ring - 1.0) * (ring - 1.0);
		double outer = (double) ring * ring;
		int vr = cfg.verticalRange;
		boolean water = false;
		for (int dx = -ring; dx <= ring; dx++) {
			for (int dz = -ring; dz <= ring; dz++) {
				double d2 = dx * dx + dz * dz;
				if (d2 <= inner || d2 > outer) {
					continue;
				}
				int x = w.origin.getX() + dx;
				int z = w.origin.getZ() + dz;
				pos.set(x, w.origin.getY(), z);
				if (!level.isLoaded(pos)) {
					continue; // on ne charge jamais de chunk pour ça
				}
				for (int y = w.origin.getY() + vr; y >= w.origin.getY() - vr; y--) {
					pos.set(x, y, z);
					if (!level.isInWorldBounds(pos)) {
						continue;
					}
					BlockState state = level.getBlockState(pos);
					if (state.isAir()) {
						continue;
					}
					boolean isWater = state.is(Blocks.WATER);
					BlockState frozen = isWater ? frozenWater(rnd) : frozenGround(state, cfg);
					if (frozen == null) {
						continue;
					}
					up.set(x, y + 1, z);
					BlockState above = level.getBlockState(up);
					// seule la surface gèle : il faut de l'air (ou une petite plante / de la neige) juste au-dessus
					boolean plant = isSmallPlant(above);
					if (!(above.isAir() || plant || above.is(Blocks.SNOW) || above.is(ModBlocks.ICE_CRYSTAL))) {
						continue;
					}
					if (!touched.add(pos.asLong())) {
						continue;
					}
					place(w, pos, state, frozen);
					water |= isWater;
					// décor posé sur le sol gelé : neige, cristaux ; les petites plantes disparaissent sous le givre
					if (!isWater && (above.isAir() || plant) && touched.add(up.asLong())) {
						double roll = rnd.nextDouble();
						BlockState deco;
						if (roll < cfg.snowChance) {
							deco = Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, rnd.nextInt(5) == 0 ? 2 : 1);
						} else if (roll < cfg.snowChance + cfg.crystalChance) {
							deco = ModBlocks.ICE_CRYSTAL.defaultBlockState();
						} else {
							deco = plant ? Blocks.AIR.defaultBlockState() : null;
						}
						if (deco != null) {
							place(w, up, above, deco);
						} else {
							touched.remove(up.asLong());
						}
					}
				}
			}
		}
		return water;
	}

	private static void place(Wave w, BlockPos pos, BlockState original, BlockState placed) {
		BlockPos fixed = pos.immutable();
		w.level.setBlock(fixed, placed, FLAGS);
		w.changes.add(new Change(fixed, original, placed));
	}

	/** Bloc gelé correspondant à un bloc NATUREL, ou null si on n'y touche pas (tout le reste : constructions, coffres...). */
	private static BlockState frozenGround(BlockState state, IceAgeConfig cfg) {
		if (!cfg.freezeGround) {
			return null;
		}
		if (state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.PODZOL) || state.is(Blocks.MYCELIUM)) {
			return ModBlocks.FROZEN_GRASS_BLOCK.defaultBlockState();
		}
		if (state.is(Blocks.DIRT) || state.is(Blocks.COARSE_DIRT) || state.is(Blocks.ROOTED_DIRT) || state.is(Blocks.MUD) || state.is(Blocks.CLAY)) {
			return ModBlocks.FROZEN_DIRT.defaultBlockState();
		}
		if (state.is(Blocks.SAND) || state.is(Blocks.RED_SAND) || state.is(Blocks.GRAVEL)) {
			return ModBlocks.FROZEN_SAND.defaultBlockState();
		}
		if (cfg.freezeStone && (state.is(Blocks.STONE) || state.is(Blocks.GRANITE) || state.is(Blocks.DIORITE) || state.is(Blocks.ANDESITE)
				|| state.is(Blocks.TUFF) || state.is(Blocks.CALCITE) || state.is(Blocks.DEEPSLATE))) {
			return ModBlocks.FROZEN_STONE.defaultBlockState();
		}
		return null;
	}

	/** Eau -> glace, avec quelques plaques de glace compacte et de glace bleue pour les nuances. */
	private static BlockState frozenWater(RandomSource rnd) {
		int roll = rnd.nextInt(20);
		if (roll == 0) {
			return Blocks.BLUE_ICE.defaultBlockState();
		}
		if (roll <= 3) {
			return Blocks.PACKED_ICE.defaultBlockState();
		}
		return Blocks.ICE.defaultBlockState();
	}

	private static boolean isSmallPlant(BlockState state) {
		return state.is(Blocks.SHORT_GRASS) || state.is(Blocks.FERN) || state.is(Blocks.DEAD_BUSH) || state.is(BlockTags.SMALL_FLOWERS);
	}

	// ------------------------------------------------------------------ dégel

	private static void tickRestores() {
		Iterator<Restore> it = RESTORES.iterator();
		while (it.hasNext()) {
			Restore r = it.next();
			if (r.level.getGameTime() < r.at) {
				continue;
			}
			// dégel progressif, du bord vers le centre (la liste a été remplie du centre vers le bord)
			int n = Math.max(24, r.changes.size() / 40 + 1);
			for (int i = 0; i < n && !r.changes.isEmpty(); i++) {
				restoreOne(r.level, r.changes.remove(r.changes.size() - 1));
			}
			if (r.changes.isEmpty()) {
				it.remove();
			}
		}
	}

	private static void restoreOne(ServerLevel level, Change c) {
		Set<Long> touched = TOUCHED.get(level);
		if (touched != null) {
			touched.remove(c.pos().asLong());
		}
		// on ne remet le bloc d'origine que si le bloc gelé est toujours là (pas cassé / remplacé par un joueur)
		if (level.getBlockState(c.pos()) != c.placed()) {
			return;
		}
		boolean fluid = c.original().is(Blocks.WATER);
		level.setBlock(c.pos(), c.original(), fluid ? Block.UPDATE_ALL : FLAGS);
	}

	private static void forgetTouched(ServerLevel level, List<Change> changes) {
		Set<Long> touched = TOUCHED.get(level);
		if (touched != null) {
			for (Change c : changes) {
				touched.remove(c.pos().asLong());
			}
		}
	}

	/** Arrêt du serveur : tout le terrain gelé est remis en place avant la sauvegarde. */
	static void restoreAll() {
		boolean restore = IceAgeConfig.get().restoreBlocks;
		for (Wave w : WAVES) {
			if (restore) {
				for (int i = w.changes.size() - 1; i >= 0; i--) {
					restoreOne(w.level, w.changes.get(i));
				}
			}
		}
		for (Restore r : RESTORES) {
			for (int i = r.changes.size() - 1; i >= 0; i--) {
				restoreOne(r.level, r.changes.get(i));
			}
		}
		for (Cast c : CASTS) {
			HieAbilities.anchor(c.owner, false);
		}
		WAVES.clear();
		RESTORES.clear();
		CASTS.clear();
		TOUCHED.clear();
	}

	// ------------------------------------------------------------------ créatures

	private static void hitEntities(Wave w, IceAgeConfig cfg) {
		ServerLevel level = w.level;
		double r = w.radius;
		AABB box = new AABB(w.center, w.center).inflate(r + 1.0, cfg.verticalRange + 3.0, r + 1.0);
		ServerPlayer owner = w.owner != null && w.owner.isAlive() && !w.owner.isRemoved() ? w.owner : null;
		for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box,
				e -> e.isAlive() && !e.isSpectator() && (w.ownerId == null || !e.getUUID().equals(w.ownerId))
						&& !(e instanceof net.minecraft.world.entity.player.Player pl && pl.isCreative()))) {
			double dx = target.getX() - w.center.x;
			double dz = target.getZ() - w.center.z;
			if (dx * dx + dz * dz > r * r || !w.hit.add(target.getUUID())) {
				continue;
			}
			if (owner != null && owner.isAlliedTo(target)) {
				continue;
			}
			float dmg = owner != null ? HieAbilities.damage(owner, w.damage) : w.damage;
			if (dmg > 0.0F) {
				HieAbilities.hurt(level, owner, target, dmg);
			}
			if (!target.isAlive()) {
				continue;
			}
			// gel : la glace monte des pieds, statue (brisée si on la frappe), puis ralentissement plus léger
			if (cfg.immobilizeTicks > 0) {
				HieFreeze.freeze(level, owner, target, target.position().add(0, 0.1, 0), 8, cfg.immobilizeTicks,
						owner != null ? HieAbilities.damage(owner, cfg.damage * 0.6) : (float) (cfg.damage * 0.6));
			}
			target.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOWNESS, cfg.slowTicks,
					cfg.slowLevel));
			HieParticles.entityHit(level, target, cfg.particleMultiplier);
		}
	}
}
