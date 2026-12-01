package minepiece.noah.ability.yami;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import minepiece.noah.MinePiece;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.zushi.ZushiTerrain;
import minepiece.noah.particle.ModParticles;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * X — Black Hole, technique MAINTENUE (comme Barbe Noire) :
 *  1. appui : le joueur s'arrête, se penche, fléchit les jambes et pose la main droite à plat sur le sol (YamiPose.BLACK_HOLE) ;
 *     une petite flaque de ténèbres naît au point de contact de la main ;
 *  2. tant que la touche est maintenue, la marée de ténèbres s'étend depuis la main, colonne de terrain par colonne de
 *     terrain (propagation progressive, bord irrégulier) : elle SUIT LE RELIEF (monte et descend les marches, couvre les
 *     collines, ne traverse pas les falaises), jusqu'à blackHoleMaxRadius ;
 *  3. ce qu'elle recouvre est ENGLOUTI pour de vrai : herbes et fleurs, puis feuilles (du haut de l'arbre vers le bas),
 *     troncs morceau par morceau, blocs posés, puis la couche de terrain naturel ; les objets au sol ; les créatures
 *     glissent vers le joueur, s'enfoncent, se débattent et disparaissent sous la surface. Chaque bloc retiré du monde est
 *     ajouté à la réserve des ténèbres (YamiReserve) ; le client voit le bloc trembler, être arraché, tourbillonner et
 *     plonger dans l'encre (rendu groupé, aucune entité par bloc) ;
 *  4. relâchement (ou durée maximale) : l'expansion s'arrête, l'aspiration cesse, la marée se retire vers le joueur, puis
 *     il retire sa main et se redresse (YamiPose.BLACK_HOLE_END). La recharge démarre à ce moment.
 * Rien n'est jamais recréé : ce qui a été absorbé reste dans la réserve, pour la Tornade des Ténèbres (C).
 * Sécurité : zones protégées (ZushiTerrain.allowed : zone sûre du village, spawn, bordure, mayInteract), blocs à contenu,
 * blocs trop durs et liste noire ignorés ; aucun chunk n'est chargé (les colonnes non chargées sont simplement sautées).
 */
final class BlackHole {
	private static final Map<UUID, Hole> HOLES = new HashMap<>();
	private static final Identifier ROOT_SPEED = MinePiece.id("yami_black_hole_root");
	private static final Identifier ROOT_JUMP = MinePiece.id("yami_black_hole_root_jump");
	/** Ticks avant que la marée commence à s'étendre (la main descend vers le sol). */
	private static final int WIND = YamiPose.BLACK_HOLE_WIND;
	/** Cases examinées par tick pour l'aspiration (au plus). */
	private static final int SCAN_PER_TICK = 96;
	/** Distance d'envoi des effets (blocs). */
	private static final double SEND_RANGE = 176.0;
	private static final int MAX_PER_PACKET = 2048;

	private BlackHole() {}

	/** Une colonne de terrain recouverte : (x, z), bloc de sol en y. */
	private static final class Cell {
		final int x;
		final int z;
		int y;
		int born;
		int eaten;

		Cell(int x, int z, int y, int born) {
			this.x = x;
			this.z = z;
			this.y = y;
			this.born = born;
		}

		long pos() {
			return BlockPos.asLong(x, y, z);
		}
	}

	/** Créature prise dans les ténèbres. */
	private static final class Victim {
		final LivingEntity e;
		final int kind;
		double x;
		double z;
		double depth;
		int age;

		Victim(LivingEntity e, int kind) {
			this.e = e;
			this.kind = kind;
			this.x = e.getX();
			this.z = e.getZ();
		}
	}

	private static final int K_SWALLOW = 0;   // s'enfonce entièrement, puis englouti
	private static final int K_HOLD = 1;      // enfoncé jusqu'à la taille, retenu (joueurs, créatures épargnées)
	private static final int K_SLOW = 2;      // seulement ralenti et attiré (boss)

	private record Group(List<BlockPos> blocks, Cell cell, int category, double cost) {}

	private static final class Hole {
		final ServerPlayer owner;
		final ServerLevel level;
		final Vec3 contact;
		final double seed;
		final Map<Long, Cell> cells = new HashMap<>();
		final List<Cell> list = new ArrayList<>();
		ArrayDeque<Cell> frontier = new ArrayDeque<>();
		final Set<Long> dead = new HashSet<>();
		final Map<LivingEntity, Victim> victims = new HashMap<>();
		final Map<ItemEntity, Integer> items = new HashMap<>();
		final Set<UUID> recipients = new HashSet<>();
		final List<Long> newCells = new ArrayList<>();
		final List<Long> sinkPos = new ArrayList<>();
		final List<Integer> sinkInts = new ArrayList<>();
		final List<Float> sinkF = new ArrayList<>();
		double radius = 0.6;
		double budget;
		int scan;
		int age;
		int retract = -1;
		double retractFrom;
		boolean warnedFull;
		int absorbed;

		Hole(ServerPlayer owner, ServerLevel level, Vec3 contact) {
			this.owner = owner;
			this.level = level;
			this.contact = contact;
			this.seed = level.getRandom().nextDouble() * 100.0;
		}

		double dist(double x, double z) {
			double dx = x - contact.x, dz = z - contact.z;
			return Math.sqrt(dx * dx + dz * dz);
		}

		/** Bord irrégulier et vivant : le rayon effectif dépend de l'angle et avance par vagues, sans jamais dépasser radius. */
		double edge(double x, double z) {
			double a = Math.atan2(z - contact.z, x - contact.x);
			double dent = 0.05 * (1 + Math.sin(3.0 * a + seed)) + 0.035 * (1 + Math.sin(7.0 * a - seed * 0.7 + age * 0.06))
					+ 0.025 * (1 + Math.sin(13.0 * a + age * 0.11));
			return radius * (1.0 - dent);
		}

		boolean retracting() {
			return retract >= 0;
		}
	}

	static boolean active(UUID id) {
		return HOLES.containsKey(id);
	}

	// ------------------------------------------------------------------ lancement / relâchement

	static boolean cast(ServerPlayer p, ServerLevel level) {
		if (HOLES.containsKey(p.getUUID())) {
			return false;
		}
		// point de contact de la main droite : devant le joueur, un peu sur sa droite
		float yaw = p.getYRot() * Mth.DEG_TO_RAD;
		Vec3 fwd = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
		Vec3 right = new Vec3(-Mth.cos(yaw), 0, -Mth.sin(yaw));
		Vec3 hand = p.position().add(fwd.scale(0.75)).add(right.scale(0.32));
		int gy = findGround(level, Mth.floor(hand.x), Mth.floor(hand.z), Mth.floor(p.getY() - 0.5), 1, 3);
		if (gy == Integer.MIN_VALUE) {
			gy = findGround(level, p.getBlockX(), p.getBlockZ(), Mth.floor(p.getY() - 0.5), 1, 3);
			hand = new Vec3(p.getX(), hand.y, p.getZ());
		}
		if (gy == Integer.MIN_VALUE) {
			p.sendSystemMessage(Component.literal("§7Black Hole : il faut poser la main sur le sol."), true);
			return false;
		}
		BlockPos ground = new BlockPos(Mth.floor(hand.x), gy, Mth.floor(hand.z));
		Vec3 contact = new Vec3(hand.x, top(level, ground), hand.z);
		Hole h = new Hole(p, level, contact);
		HOLES.put(p.getUUID(), h);
		root(p, true);
		YamiPose.set(p, YamiPose.BLACK_HOLE);
		p.setDeltaMovement(0, Math.min(0, p.getDeltaMovement().y), 0);
		YamiAbilities.sync(p);
		addCell(h, ground.getX(), ground.getZ(), gy);
		updateRecipients(h, true);
		YamiFx.sound(level, contact, SoundEvents.SCULK_CATALYST_BLOOM, 1.2F, 0.5F);
		return true;
	}

	/** Touche relâchée : les ténèbres cessent de s'étendre et se retirent. */
	static void release(ServerPlayer p) {
		Hole h = HOLES.get(p.getUUID());
		if (h != null && !h.retracting()) {
			startRetract(h);
		}
	}

	private static void startRetract(Hole h) {
		h.retract = 0;
		h.retractFrom = Math.max(h.radius, 1.0);
		YamiFx.sound(h.level, h.contact, SoundEvents.SCULK_CATALYST_BREAK, 1.4F, 0.5F);
		YamiFx.sound(h.level, h.contact, SoundEvents.WARDEN_HEARTBEAT, 1.0F, 0.5F);
	}

	/** Le joueur ne peut ni marcher ni sauter tant que sa main est au sol. */
	private static void root(ServerPlayer p, boolean on) {
		AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
		AttributeInstance jump = p.getAttribute(Attributes.JUMP_STRENGTH);
		if (on) {
			if (speed != null) {
				speed.addOrUpdateTransientModifier(new AttributeModifier(ROOT_SPEED, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			}
			if (jump != null) {
				jump.addOrUpdateTransientModifier(new AttributeModifier(ROOT_JUMP, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			}
		} else {
			if (speed != null) {
				speed.removeModifier(ROOT_SPEED);
			}
			if (jump != null) {
				jump.removeModifier(ROOT_JUMP);
			}
		}
	}

	// ------------------------------------------------------------------ terrain

	private static long key(int x, int z) {
		return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
	}

	/** Bloc sur lequel les ténèbres peuvent couler : sol solide (pas feuillage ni tronc) ou surface de l'eau. */
	private static boolean isGround(ServerLevel level, BlockPos pos, BlockState st) {
		if (st.is(BlockTags.LEAVES) || st.is(BlockTags.LOGS)) {
			return false;
		}
		if (!st.getCollisionShape(level, pos).isEmpty()) {
			return true;
		}
		return st.getFluidState().is(FluidTags.WATER) && st.getFluidState().isSource();
	}

	/**
	 * Bloc de sol exposé de la colonne (x, z) entre refY - down et refY + up (le plus haut) ; Integer.MIN_VALUE s'il n'y en
	 * a pas ou si la colonne n'est pas chargée (aucun chunk n'est jamais chargé).
	 */
	static int findGround(ServerLevel level, int x, int z, int refY, int up, int down) {
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(x, refY + up + 1, z);
		if (!level.isLoaded(m)) {
			return Integer.MIN_VALUE;
		}
		boolean aboveGround = isGround(level, m.immutable(), level.getBlockState(m));
		for (int y = refY + up; y >= refY - down; y--) {
			m.setY(y);
			if (level.isOutsideBuildHeight(m)) {
				return Integer.MIN_VALUE;
			}
			BlockState st = level.getBlockState(m);
			boolean g = isGround(level, m, st);
			if (g && !aboveGround) {
				return y;
			}
			aboveGround = g;
		}
		return Integer.MIN_VALUE;
	}

	/** Hauteur du dessus d'un bloc de sol. */
	private static double top(ServerLevel level, BlockPos pos) {
		BlockState st = level.getBlockState(pos);
		var shape = st.getCollisionShape(level, pos);
		if (shape.isEmpty()) {
			return pos.getY() + (st.getFluidState().isEmpty() ? 1.0 : st.getFluidState().getHeight(level, pos));
		}
		return pos.getY() + shape.max(Direction.Axis.Y);
	}

	private static void addCell(Hole h, int x, int z, int y) {
		Cell c = new Cell(x, z, y, h.age);
		h.cells.put(key(x, z), c);
		h.list.add(c);
		h.frontier.add(c);
		h.newCells.add(c.pos());
	}

	/** Propagation : les cases du bord recouvrent leurs voisines si elles sont dans le rayon (budget de cases par tick). */
	private static void spread(Hole h, YamiConfig cfg) {
		int budget = cfg.blackHoleCellsPerTick;
		ArrayDeque<Cell> next = new ArrayDeque<>();
		while (!h.frontier.isEmpty()) {
			Cell c = h.frontier.poll();
			if (budget <= 0) {
				next.add(c);
				continue;
			}
			boolean open = false;
			for (Direction d : Direction.Plane.HORIZONTAL) {
				int nx = c.x + d.getStepX(), nz = c.z + d.getStepZ();
				long k = key(nx, nz);
				if (h.cells.containsKey(k) || h.dead.contains(k)) {
					continue;
				}
				if (h.dist(nx + 0.5, nz + 0.5) > h.edge(nx + 0.5, nz + 0.5)) {
					open = true;   // pas encore atteinte : le bord avancera plus tard
					continue;
				}
				int gy = findGround(h.level, nx, nz, c.y, cfg.blackHoleMaxStepUp, cfg.blackHoleMaxStepDown);
				if (gy == Integer.MIN_VALUE) {
					if (h.level.isLoaded(new BlockPos(nx, c.y, nz))) {
						h.dead.add(k);   // falaise, vide : les ténèbres ne passent pas par là
					} else {
						open = true;     // chunk non chargé : on réessaiera, sans jamais le charger
					}
					continue;
				}
				addCell(h, nx, nz, gy);
				budget--;
				if (budget <= 0) {
					open = true;
					break;
				}
			}
			if (open) {
				next.add(c);
			}
		}
		h.frontier = next;
	}

	// ------------------------------------------------------------------ boucle

	static void tick() {
		if (HOLES.isEmpty()) {
			return;
		}
		YamiConfig cfg = YamiConfig.get();
		for (Hole h : List.copyOf(HOLES.values())) {
			if (HOLES.get(h.owner.getUUID()) != h) {
				continue;
			}
			h.age++;
			YamiFx.caster(h.owner);
			try {
				tick(h, cfg);
			} finally {
				YamiFx.caster(null);
			}
		}
	}

	private static void tick(Hole h, YamiConfig cfg) {
		if (!YamiAbilities.active(h.owner, h.level)) {
			end(h, false);
			return;
		}
		// le joueur garde la main au sol : immobile
		Vec3 v = h.owner.getDeltaMovement();
		if (v.horizontalDistanceSqr() > 1.0E-4) {
			h.owner.setDeltaMovement(0, v.y, 0);
		}
		YamiReserve.Edit reserve = YamiReserve.edit(h.owner);
		if (h.retracting()) {
			h.retract++;
			double k = Math.min(1.0, h.retract / (double) cfg.blackHoleRetractTicks);
			h.radius = h.retractFrom * (1.0 - k * k * (3.0 - 2.0 * k));
			retractCells(h);
			victims(h, cfg, reserve);
			if (h.retract % 2 == 0) {
				send(h, YamiDarkPayload.of(YamiDarkPayload.HOLE_RADIUS, h.owner.getId(), null, new int[] {1}, new float[] {(float) h.radius}));
			}
			if (h.retract >= cfg.blackHoleRetractTicks) {
				reserve.commit();
				end(h, true);
				return;
			}
		} else if (h.age > WIND) {
			if (h.age - WIND >= cfg.blackHoleMaxHoldTicks) {
				startRetract(h);
			} else {
				h.radius = Math.min(cfg.blackHoleMaxRadius, h.radius + cfg.blackHoleGrowth);
				spread(h, cfg);
				absorbBlocks(h, cfg, reserve);
				absorbItems(h, cfg, reserve);
				catchVictims(h, cfg);
				victims(h, cfg, reserve);
				if (h.age % 4 == 0) {
					send(h, YamiDarkPayload.of(YamiDarkPayload.HOLE_RADIUS, h.owner.getId(), null, new int[] {0}, new float[] {(float) h.radius}));
				}
				ambience(h);
			}
		}
		reserve.commit();
		if (h.age % 20 == 0) {
			updateRecipients(h, false);
		}
		flush(h);
	}

	private static void ambience(Hole h) {
		RandomSource r = h.level.getRandom();
		if (h.list.isEmpty()) {
			return;
		}
		for (int i = 0; i < 2; i++) {
			Cell c = h.list.get(r.nextInt(h.list.size()));
			Vec3 at = new Vec3(c.x + r.nextDouble(), c.y + 1.1, c.z + r.nextDouble());
			YamiFx.velocity(h.level, ModParticles.YAMI_DARK, at, new Vec3(0, 0.02 + r.nextDouble() * 0.02, 0), true);
		}
		if (h.age % 24 == 0) {
			YamiFx.sound(h.level, h.contact, SoundEvents.WARDEN_HEARTBEAT, 0.9F + (float) Math.min(1.0, h.radius / 20.0), 0.55F);
		}
		if (h.age % 37 == 0) {
			YamiFx.sound(h.level, h.contact, SoundEvents.SCULK_BLOCK_SPREAD, 1.2F, 0.5F);
		}
	}

	/** Retrait : les cases au-delà du rayon disparaissent (le client fait de même avec HOLE_RADIUS). */
	private static void retractCells(Hole h) {
		for (int i = h.list.size() - 1; i >= 0; i--) {
			Cell c = h.list.get(i);
			if (h.dist(c.x + 0.5, c.z + 0.5) > h.radius) {
				h.cells.remove(key(c.x, c.z));
				h.list.remove(i);
			}
		}
		if (h.scan >= h.list.size()) {
			h.scan = 0;
		}
	}

	// ------------------------------------------------------------------ aspiration des blocs

	private static Set<String> blacklist;
	private static String[] blacklistSrc;

	private static boolean blacklisted(Block b) {
		String[] src = YamiConfig.get().blackHoleBlacklist;
		if (blacklist == null || blacklistSrc != src) {
			blacklist = new HashSet<>(List.of(src));
			blacklistSrc = src;
		}
		return blacklist.contains(BuiltInRegistries.BLOCK.getKey(b).toString());
	}

	/** Terrain naturel que les ténèbres peuvent ronger. */
	private static boolean naturalGround(BlockState st) {
		return st.is(BlockTags.SUBSTRATE_OVERWORLD) || st.is(BlockTags.DIRT) || st.is(BlockTags.SAND) || st.is(BlockTags.BASE_STONE_OVERWORLD) || st.is(Blocks.GRAVEL)
				|| st.is(Blocks.CLAY) || st.is(Blocks.SNOW_BLOCK) || st.is(Blocks.SANDSTONE) || st.is(Blocks.RED_SANDSTONE)
				|| st.is(Blocks.DIRT_PATH) || st.is(Blocks.FARMLAND);
	}

	/** Le bloc peut-il être englouti (dureté, contenu, liste noire, protections) ? */
	private static boolean canAbsorb(Hole h, BlockPos pos, BlockState st, YamiConfig cfg) {
		if (st.isAir() || st.hasBlockEntity() || blacklisted(st.getBlock())) {
			return false;
		}
		if (st.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) {
			return false;
		}
		float hard = st.getDestroySpeed(h.level, pos);
		if (hard < 0.0F || hard > cfg.blackHoleMaxHardness) {
			return false;
		}
		return ZushiTerrain.allowed(h.level, pos, h.owner);
	}

	/** Bois et feuillage d'un arbre (ou d'un champignon géant) : englouti d'un seul tenant, par le tronc. */
	private static boolean treeMaterial(BlockState st) {
		return st.is(BlockTags.LEAVES) || st.is(BlockTags.LOGS) || st.is(Blocks.VINE) || st.is(Blocks.MUSHROOM_STEM)
				|| st.is(Blocks.BROWN_MUSHROOM_BLOCK) || st.is(Blocks.RED_MUSHROOM_BLOCK) || st.is(Blocks.COCOA);
	}

	/** Coût d'extraction d'un bloc : la végétation part vite, la pierre lentement. */
	private static double cost(ServerLevel level, BlockPos pos, BlockState st) {
		if (st.is(BlockTags.LEAVES) || st.getCollisionShape(level, pos).isEmpty()) {
			return 0.12;
		}
		if (treeMaterial(st)) {
			return 0.35;
		}
		return 0.6 + Math.max(0.0F, st.getDestroySpeed(level, pos)) * 0.5;
	}

	/** Plus grand nombre de blocs d'un arbre englouti d'un coup. */
	private static final int MAX_TREE = 420;

	/**
	 * Arbre entier relié au bloc de départ (bois et feuillage, voisins y compris en diagonale), à moins de 7 blocs de son pied,
	 * jamais sous le sol des ténèbres. Null si un de ses blocs est protégé (l'arbre reste alors debout).
	 */
	private static List<BlockPos> tree(Hole h, BlockPos start, int floor, YamiConfig cfg, Set<Long> claimed) {
		List<BlockPos> out = new ArrayList<>();
		ArrayDeque<BlockPos> queue = new ArrayDeque<>();
		Set<Long> seen = new HashSet<>();
		queue.add(start);
		seen.add(start.asLong());
		while (!queue.isEmpty() && out.size() < MAX_TREE) {
			BlockPos p = queue.poll();
			BlockState st = h.level.getBlockState(p);
			if (!treeMaterial(st) || claimed.contains(p.asLong())) {
				continue;
			}
			if (!canAbsorb(h, p, st, cfg)) {
				return null;
			}
			out.add(p);
			for (int dx = -1; dx <= 1; dx++) {
				for (int dy = -1; dy <= 1; dy++) {
					for (int dz = -1; dz <= 1; dz++) {
						BlockPos n = p.offset(dx, dy, dz);
						if (n.getY() <= floor || Math.abs(n.getX() - start.getX()) > 7 || Math.abs(n.getZ() - start.getZ()) > 7
								|| !h.level.isLoaded(n) || !seen.add(n.asLong())) {
							continue;
						}
						queue.add(n);
					}
				}
			}
		}
		return out;
	}

	/** Colonne de blocs posés les uns sur les autres à partir du bas (plante, double plante, pilier...). */
	private static List<BlockPos> stack(Hole h, BlockPos start, YamiConfig cfg) {
		List<BlockPos> out = new ArrayList<>();
		BlockPos.MutableBlockPos m = start.mutable();
		for (int k = 0; k < cfg.blackHoleScanHeight; k++) {
			BlockState st = h.level.getBlockState(m);
			if (st.isAir() || treeMaterial(st) || !canAbsorb(h, m, st, cfg)) {
				break;
			}
			out.add(m.immutable());
			m.move(Direction.UP);
		}
		return out;
	}

	private static void absorbBlocks(Hole h, YamiConfig cfg, YamiReserve.Edit reserve) {
		h.budget = Math.min(h.budget + cfg.blackHoleBudgetPerTick, cfg.blackHoleBudgetPerTick * 2.0);
		if (h.list.isEmpty() || h.budget <= 0.0) {
			return;
		}
		if (reserve.full()) {
			if (!h.warnedFull) {
				h.warnedFull = true;
				h.owner.sendSystemMessage(Component.literal("§5Réserve des ténèbres pleine (" + reserve.total() + " / "
						+ YamiReserve.capacity() + ") : libère-la avec la Tornade des Ténèbres (C)."), true);
			}
			return;
		}
		List<Group> found = new ArrayList<>();
		Set<Long> claimed = new HashSet<>();
		int n = Math.min(SCAN_PER_TICK, h.list.size());
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int k = 0; k < n; k++) {
			if (h.scan >= h.list.size()) {
				h.scan = 0;
			}
			Cell c = h.list.get(h.scan++);
			if (h.age - c.born < cfg.blackHoleAbsorbDelay) {
				continue;
			}
			m.set(c.x, c.y, c.z);
			if (!h.level.isLoaded(m)) {
				continue;
			}
			Group g = null;
			// PAR LE BAS : le premier bloc au-dessus des ténèbres (le pied du tronc, la tige de la plante...)
			for (int y = c.y + 1; y <= c.y + cfg.blackHoleScanHeight; y++) {
				m.setY(y);
				BlockState st = h.level.getBlockState(m);
				if (st.isAir()) {
					continue;
				}
				BlockPos p = m.immutable();
				if (claimed.contains(p.asLong())) {
					break;
				}
				List<BlockPos> blocks = treeMaterial(st) ? tree(h, p, c.y, cfg, claimed) : stack(h, p, cfg);
				if (blocks != null && !blocks.isEmpty()) {
					double cost = 0;
					for (BlockPos b : blocks) {
						cost += cost(h.level, b, h.level.getBlockState(b));
						claimed.add(b.asLong());
					}
					g = new Group(blocks, c, treeMaterial(st) ? 1 : 0, cost);
				}
				break;   // bloc non absorbable au pied (coffre, obsidienne...) : la colonne reste
			}
			if (g == null && cfg.blackHoleEatGround && c.eaten < cfg.blackHoleGroundLayers
					&& h.dist(c.x + 0.5, c.z + 0.5) > cfg.blackHoleSafeRadius
					&& h.owner.distanceToSqr(c.x + 0.5, c.y + 1, c.z + 0.5) > cfg.blackHoleSafeRadius * cfg.blackHoleSafeRadius) {
				m.set(c.x, c.y, c.z);
				BlockState st = h.level.getBlockState(m);
				m.setY(c.y + 1);
				if (naturalGround(st) && h.level.getBlockState(m).isAir()) {
					BlockPos p = new BlockPos(c.x, c.y, c.z);
					if (canAbsorb(h, p, st, cfg)) {
						g = new Group(List.of(p), c, 3, cost(h.level, p, st) + 0.4);
					}
				}
			}
			if (g != null) {
				found.add(g);
			}
		}
		// ce qui est au ras des ténèbres part d'abord ; le terrain en dernier
		found.sort((a, b) -> a.category() == 3 || b.category() == 3 ? Integer.compare(a.category() == 3 ? 1 : 0, b.category() == 3 ? 1 : 0)
				: Integer.compare(a.blocks().get(0).getY(), b.blocks().get(0).getY()));
		for (Group g : found) {
			if (h.budget <= 0.0 || reserve.full()) {
				break;
			}
			if (absorb(h, g, reserve)) {
				h.budget -= g.cost();   // un grand arbre peut entamer le budget des ticks suivants
			}
		}
	}

	/**
	 * Retire VRAIMENT les blocs du groupe du monde (sans objets lâchés) et les ajoute à la réserve, puis envoie aux clients
	 * le groupe qui s'enfonce par le bas dans la mer de ténèbres. Réserve presque pleine : seuls les blocs du bas partent.
	 */
	private static boolean absorb(Hole h, Group g, YamiReserve.Edit reserve) {
		ServerLevel level = h.level;
		List<BlockPos> blocks = new ArrayList<>(g.blocks());
		blocks.sort((a, b) -> Integer.compare(a.getY(), b.getY()));
		int room = YamiReserve.capacity() - reserve.total();
		if (blocks.size() > room) {
			blocks = blocks.subList(0, Math.max(0, room));
		}
		List<BlockPos> taken = new ArrayList<>();
		List<BlockState> states = new ArrayList<>();
		for (BlockPos pos : blocks) {
			BlockState st = level.getBlockState(pos);
			if (st.isAir() || !reserve.addBlock(st.getBlock())) {
				continue;
			}
			// pas de mises à jour en chaîne pendant que l'arbre part : rien ne tombe, rien n'est lâché
			level.setBlock(pos, st.getFluidState().createLegacyBlock(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
			taken.add(pos);
			states.add(st);
		}
		if (taken.isEmpty()) {
			return false;
		}
		for (BlockPos pos : taken) {
			level.updateNeighborsAt(pos, Blocks.AIR);
		}
		h.absorbed += taken.size();
		Cell c = g.cell();
		double surface = c.y + 1.0;
		if (g.category() == 3) {
			// le terrain rongé : les ténèbres descendent d'un cran dans cette colonne
			c.eaten++;
			c.y = taken.get(0).getY() - 1;
			h.newCells.add(c.pos());
		}
		queueSink(h, taken, states, surface, taken.get(0));
		BlockState first = states.get(0);
		level.playSound(null, taken.get(0), first.getSoundType().getBreakSound(), SoundSource.PLAYERS, taken.size() > 8 ? 1.2F : 0.6F,
				0.5F + level.getRandom().nextFloat() * 0.2F);
		if (taken.size() > 8) {
			YamiFx.sound(level, Vec3.atCenterOf(taken.get(0)), SoundEvents.MUD_BREAK, 1.4F, 0.5F);
		}
		return true;
	}

	/** Groupe qui s'enfonce : blocs (états réels), surface des ténèbres sous son pied, point de pivot (son pied). */
	private static void queueSink(Hole h, List<BlockPos> blocks, List<BlockState> states, double surface, BlockPos foot) {
		h.sinkInts.add(blocks.size());
		for (int k = 0; k < blocks.size(); k++) {
			h.sinkPos.add(blocks.get(k).asLong());
			BlockState st = states.get(k);
			h.sinkInts.add(st == null ? -1 : Block.getId(st));
		}
		h.sinkF.add((float) surface);
		h.sinkF.add((float) (foot.getX() + 0.5));
		h.sinkF.add((float) (foot.getZ() + 0.5));
	}

	// ------------------------------------------------------------------ objets au sol

	private static Cell cellAt(Hole h, double x, double z) {
		return h.cells.get(key(Mth.floor(x), Mth.floor(z)));
	}

	private static AABB box(Hole h, double up) {
		double r = h.radius + 2;
		return new AABB(h.contact.x - r, h.contact.y - 10, h.contact.z - r, h.contact.x + r, h.contact.y + up, h.contact.z + r);
	}

	private static void absorbItems(Hole h, YamiConfig cfg, YamiReserve.Edit reserve) {
		if (h.age % 2 != 0) {
			return;
		}
		for (ItemEntity it : h.level.getEntitiesOfClass(ItemEntity.class, box(h, 14), e -> e.isAlive())) {
			Cell c = cellAt(h, it.getX(), it.getZ());
			if (c == null || it.getY() > c.y + 3.5 || it.getY() < c.y - 0.5 || !ZushiTerrain.allowed(h.level, it.blockPosition(), h.owner)) {
				continue;
			}
			int t = h.items.merge(it, 1, Integer::sum);
			// attiré vers la main, puis englouti
			Vec3 to = h.contact.subtract(it.position());
			Vec3 pull = to.lengthSqr() < 1.0E-4 ? Vec3.ZERO : to.normalize().scale(0.08);
			it.setDeltaMovement(it.getDeltaMovement().scale(0.6).add(pull.x, -0.02, pull.z));
			if (t >= 6 && !reserve.full()) {
				ItemStack stack = it.getItem();
				int taken = reserve.addItem(stack);
				if (taken <= 0) {
					continue;
				}
				BlockState shown = stack.getItem() instanceof BlockItem bi ? bi.getBlock().defaultBlockState() : null;
				queueSink(h, List.of(it.blockPosition()), java.util.Collections.singletonList(shown), c.y + 1.0, it.blockPosition());
				if (taken >= stack.getCount()) {
					it.discard();
					h.items.remove(it);
				} else {
					ItemStack rest = stack.copy();
					rest.shrink(taken);
					it.setItem(rest);
				}
			}
		}
		h.items.keySet().removeIf(e -> !e.isAlive());
	}

	// ------------------------------------------------------------------ créatures

	private static boolean isBoss(LivingEntity e) {
		return e instanceof EnderDragon || e instanceof WitherBoss || e instanceof Warden || e.getMaxHealth() > YamiConfig.get().bossHealth;
	}

	private static boolean heldElsewhere(Hole self, LivingEntity e) {
		for (Hole h : HOLES.values()) {
			if (h != self && h.victims.containsKey(e)) {
				return true;
			}
		}
		return false;
	}

	private static void catchVictims(Hole h, YamiConfig cfg) {
		if (h.age % 2 != 0) {
			return;
		}
		for (LivingEntity e : YamiAbilities.targets(h.owner, h.level, box(h, 10))) {
			if (h.victims.containsKey(e) || heldElsewhere(h, e)) {
				continue;
			}
			Cell c = cellAt(h, e.getX(), e.getZ());
			if (c == null || h.age - c.born < 3) {
				continue;
			}
			double surface = c.y + 1.0;
			if (e.getY() > surface + 1.6 || e.getY() < surface - 1.0 || !ZushiTerrain.allowed(h.level, e.blockPosition(), h.owner)) {
				continue;
			}
			int kind;
			if (e instanceof ServerPlayer) {
				if ("ignore".equals(cfg.blackHolePlayers)) {
					continue;
				}
				kind = "sink".equals(cfg.blackHolePlayers) ? K_HOLD : K_SLOW;
			} else if (isBoss(e)) {
				kind = K_SLOW;
			} else if (!cfg.blackHoleSwallowMobs || (cfg.blackHoleSpareNamed && (e.hasCustomName()
					|| (e instanceof OwnableEntity o && o.getOwnerReference() != null)))) {
				kind = K_HOLD;
			} else {
				kind = K_SWALLOW;
			}
			h.victims.put(e, new Victim(e, kind));
			YamiFx.darkFlat(h.level, new Vec3(e.getX(), surface + 0.1, e.getZ()), 8, e.getBbWidth() * 0.7, 0.15, 0.04, true);
			YamiFx.sound(h.level, e.position(), SoundEvents.MUD_STEP, 1.2F, 0.5F);
			if (e instanceof ServerPlayer sp) {
				sp.sendSystemMessage(Component.literal("§8Les ténèbres t'engloutissent !"), true);
			}
		}
	}

	private static void victims(Hole h, YamiConfig cfg, YamiReserve.Edit reserve) {
		if (h.victims.isEmpty()) {
			return;
		}
		RandomSource r = h.level.getRandom();
		boolean damageTick = h.age % 10 == 0;
		float dmg = YamiAbilities.damage(h.owner, cfg.blackHoleTickDamage);
		for (Victim v : List.copyOf(h.victims.values())) {
			LivingEntity e = v.e;
			if (!e.isAlive() || e.isRemoved() || e.level() != h.level) {
				if (!e.isAlive() && v.kind == K_SWALLOW) {
					// rongée à mort pendant qu'elle s'enfonçait : engloutie elle aussi
					reserve.addEntity();
					YamiAbilities.addStock(h.owner, 2.0);
				}
				h.victims.remove(e);
				continue;
			}
			Cell c = cellAt(h, v.x, v.z);
			if (c == null || h.retracting() && h.dist(v.x, v.z) > h.radius - 0.5) {
				// les ténèbres se sont retirées d'ici : la créature remonte à la surface
				free(h, v);
				h.victims.remove(e);
				continue;
			}
			v.age++;
			double surface = c.y + 1.0;
			if (v.kind == K_SLOW) {
				Vec3 to = h.contact.subtract(e.position());
				Vec3 pull = to.horizontalDistanceSqr() < 1.0 ? Vec3.ZERO
						: new Vec3(to.x, 0, to.z).normalize().scale(cfg.blackHolePull * 0.5 * YamiAbilities.resist(e));
				Vec3 dv = e.getDeltaMovement();
				e.setDeltaMovement(dv.x * 0.5 + pull.x, dv.y, dv.z * 0.5 + pull.z);
				YamiAbilities.sync(e);
				e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 15, 3, false, false, false));
			} else {
				// glisse vers la main du joueur en se débattant, s'enfonce petit à petit
				if (!h.retracting()) {
					double dx = h.contact.x - v.x, dz = h.contact.z - v.z, d = Math.sqrt(dx * dx + dz * dz);
					if (d > 1.2) {
						double s = cfg.blackHolePull * YamiAbilities.resist(e) * (v.depth < e.getBbHeight() * 0.3 ? 1.0 : 0.35);
						v.x += dx / d * s;
						v.z += dz / d * s;
					}
					double full = v.kind == K_SWALLOW ? e.getBbHeight() + 0.25 : Math.min(1.2, e.getBbHeight() * 0.55);
					// résistance : l'enfoncement avance par à-coups
					double rate = e.getBbHeight() / cfg.blackHoleSwallowTicks * (0.55 + 0.45 * Math.sin(v.age * 0.45));
					v.depth = Math.min(full, v.depth + Math.max(0.0, rate) * 1.4);
				}
				double sx = Math.sin(v.age * 1.7) * 0.05, sz = Math.cos(v.age * 1.3) * 0.05;
				Cell under = cellAt(h, v.x, v.z);
				if (under != null) {
					surface = under.y + 1.0;
				}
				e.teleportTo(v.x + sx, surface - v.depth, v.z + sz);
				e.setDeltaMovement(Vec3.ZERO);
				e.resetFallDistance();
				e.needsSync = true;
				e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 15, 6, false, false, false));
				if (v.age % 3 == 0) {
					double a = v.age * 0.6, w = e.getBbWidth() * 0.7;
					YamiFx.velocity(h.level, ModParticles.YAMI_DARK, new Vec3(v.x + Math.cos(a) * w, surface + 0.1, v.z + Math.sin(a) * w),
							new Vec3(0, 0.04, 0), false);
				}
				if (v.kind == K_SWALLOW && v.depth >= e.getBbHeight() + 0.2) {
					swallow(h, v, reserve);
					continue;
				}
			}
			if (e instanceof ServerPlayer && cfg.blackHoleDarkness) {
				e.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 40, 0, false, false, false));
			}
			if (damageTick) {
				YamiAbilities.hurt(h.level, h.owner, e, dmg);
			}
			if (r.nextInt(40) == 0) {
				YamiFx.sound(h.level, e.position(), SoundEvents.MUD_BREAK, 0.8F, 0.5F);
			}
		}
	}

	/** Entièrement sous la surface : la créature est engloutie (tuée par les ténèbres) et comptée dans la réserve. */
	private static void swallow(Hole h, Victim v, YamiReserve.Edit reserve) {
		LivingEntity e = v.e;
		Cell c = cellAt(h, v.x, v.z);
		double surface = c != null ? c.y + 1.0 : e.getY() + e.getBbHeight();
		// le butin tombe à la surface (pas dans la roche) : les ténèbres l'aspirent ensuite comme les autres objets
		e.teleportTo(v.x, surface + 0.05, v.z);
		e.setInvisible(true);
		e.hurtServer(h.level, h.level.damageSources().playerAttack(h.owner), Float.MAX_VALUE);
		if (!e.isAlive()) {
			reserve.addEntity();
			YamiAbilities.addStock(h.owner, 2.0);
			YamiFx.dark(h.level, new Vec3(v.x, surface + 0.3, v.z), 16, 0.5, 0.05, true);
			YamiFx.sound(h.level, new Vec3(v.x, surface, v.z), SoundEvents.SCULK_CATALYST_HIT, 1.2F, 0.5F);
			YamiFx.sound(h.level, new Vec3(v.x, surface, v.z), SoundEvents.HONEY_BLOCK_SLIDE, 1.0F, 0.4F);
			h.victims.remove(e);
		} else {
			// invulnérable : elle reste retenue sous la surface
			e.setInvisible(false);
		}
	}

	private static void free(Hole h, Victim v) {
		LivingEntity e = v.e;
		Cell c = cellAt(h, v.x, v.z);
		double surface = c != null ? c.y + 1.0 : e.getY() + v.depth;
		if (v.kind != K_SLOW) {
			e.teleportTo(v.x, surface + 0.05, v.z);
			e.setDeltaMovement(0, 0.25, 0);
			YamiAbilities.sync(e);
		}
	}

	// ------------------------------------------------------------------ réseau

	private static void updateRecipients(Hole h, boolean first) {
		List<ServerPlayer> near = new ArrayList<>(PlayerLookup.around(h.level, h.contact, SEND_RANGE));
		if (!near.contains(h.owner)) {
			near.add(h.owner);
		}
		for (ServerPlayer sp : near) {
			if (h.recipients.add(sp.getUUID())) {
				// nouveau venu : début + toutes les cases déjà recouvertes
				ServerPlayNetworking.send(sp, YamiDarkPayload.of(YamiDarkPayload.HOLE_START, h.owner.getId(), null, null,
						new float[] {(float) h.contact.x, (float) h.contact.y, (float) h.contact.z}));
				if (!first) {
					long[] all = new long[h.list.size()];
					for (int k = 0; k < all.length; k++) {
						all[k] = h.list.get(k).pos();
					}
					for (int s = 0; s < all.length; s += MAX_PER_PACKET) {
						long[] part = java.util.Arrays.copyOfRange(all, s, Math.min(all.length, s + MAX_PER_PACKET));
						ServerPlayNetworking.send(sp, YamiDarkPayload.of(YamiDarkPayload.HOLE_CELLS, h.owner.getId(), part, null, null));
					}
				}
			}
		}
	}

	private static void send(Hole h, YamiDarkPayload p) {
		for (UUID id : h.recipients) {
			ServerPlayer sp = h.level.getServer().getPlayerList().getPlayer(id);
			if (sp != null && sp.level() == h.level) {
				ServerPlayNetworking.send(sp, p);
			}
		}
	}

	/** Envoie par lots ce qui a changé pendant ce tick. */
	private static void flush(Hole h) {
		int owner = h.owner.getId();
		for (int s = 0; s < h.newCells.size(); s += MAX_PER_PACKET) {
			int e = Math.min(h.newCells.size(), s + MAX_PER_PACKET);
			long[] l = new long[e - s];
			for (int k = s; k < e; k++) {
				l[k - s] = h.newCells.get(k);
			}
			send(h, YamiDarkPayload.of(YamiDarkPayload.HOLE_CELLS, owner, l, null, null));
		}
		h.newCells.clear();
		if (!h.sinkInts.isEmpty()) {
			long[] l = new long[h.sinkPos.size()];
			for (int k = 0; k < l.length; k++) {
				l[k] = h.sinkPos.get(k);
			}
			int[] i = new int[h.sinkInts.size()];
			for (int k = 0; k < i.length; k++) {
				i[k] = h.sinkInts.get(k);
			}
			float[] f = new float[h.sinkF.size()];
			for (int k = 0; k < f.length; k++) {
				f[k] = h.sinkF.get(k);
			}
			send(h, YamiDarkPayload.of(YamiDarkPayload.HOLE_SINK, owner, l, i, f));
			h.sinkPos.clear();
			h.sinkInts.clear();
			h.sinkF.clear();
		}

	}

	// ------------------------------------------------------------------ fin

	/** Fin : ténèbres disparues, créatures retenues relâchées, le joueur se relève ; recharge si la technique a démarré. */
	private static void end(Hole h, boolean normal) {
		HOLES.remove(h.owner.getUUID(), h);
		for (Victim v : h.victims.values()) {
			if (v.e.isAlive() && !v.e.isRemoved() && v.e.level() == h.level) {
				free(h, v);
			}
		}
		h.victims.clear();
		flush(h);
		send(h, YamiDarkPayload.of(YamiDarkPayload.HOLE_END, h.owner.getId(), null, null, null));
		root(h.owner, false);
		if (YamiPose.pose(h.owner) == YamiPose.BLACK_HOLE) {
			YamiPose.set(h.owner, YamiPose.BLACK_HOLE_END);
		}
		if (normal || h.age > WIND) {
			FruitAbilities.startCooldown(h.owner, 1, YamiConfig.get().cooldowns[1]);
		}
		if (h.absorbed > 0) {
			YamiReserve r = YamiReserve.of(h.owner);
			h.owner.sendSystemMessage(Component.literal("§5Black Hole : " + h.absorbed + " blocs engloutis — réserve "
					+ r.total() + " / " + YamiReserve.capacity()), true);
		}
	}

	/** Coupe la technique sans attendre (mort, déconnexion, fruit retiré, sceau). Vrai si elle était en cours. */
	static boolean forget(UUID id) {
		Hole h = HOLES.get(id);
		if (h == null) {
			return false;
		}
		end(h, false);
		return true;
	}

	static void cleanupAll() {
		for (Hole h : List.copyOf(HOLES.values())) {
			end(h, false);
		}
		HOLES.clear();
	}

	/** Entité retenue par une marée de ténèbres (pour les autres techniques : ne pas la tirer ailleurs). */
	static boolean holds(Entity e) {
		for (Hole h : HOLES.values()) {
			if (e instanceof LivingEntity le && h.victims.containsKey(le)) {
				return true;
			}
		}
		return false;
	}
}
