package minepiece.noah.ability.ope;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.mojang.serialization.Codec;
import minepiece.noah.MinePiece;
import minepiece.noah.ability.zushi.ZushiTerrain;
import minepiece.noah.world.shells.ShellsTownProtection;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Découpe de l'Ope Ope no Mi : ce qui ne tient plus au sol après une coupe (haut d'un arbre, haut d'un mur...) se détache et
 * flotte dans la ROOM, comme dans l'anime. Chaque morceau est un groupe de blocs devenus des FallingBlockEntity sans
 * pesanteur : il monte un peu puis reste en l'air tant que la ROOM de celui qui a coupé est ouverte. Takt (X) peut attraper
 * un morceau entier et le lancer (OpeAbilities). ROOM fermée : tout retombe et se repose en blocs.
 * <p>
 * Un groupe est « détaché » s'il ne touche ni le sol (tag minepiece:ope_ground), ni un bloc incassable, ni un bloc à contenu
 * (coffre...), ni une zone protégée, et qu'il reste dans la ROOM ; les feuilles suivent les troncs détachés (canopée).
 */
public final class OpeFloat {
	/** Marque d'un morceau flottant (sauvegardée) : au rechargement sans ROOM pour le tenir, il retombe. */
	public static final AttachmentType<Boolean> MARK = AttachmentRegistry.<Boolean>create(
			MinePiece.id("ope_float"), builder -> builder.persistent(Codec.BOOL));
	/** Blocs au plus par morceau (au-delà, il est trop gros : il reste en place). */
	public static final int GROUP_MAX = 96;
	/** Blocs au plus qui se détachent en une coupe. */
	public static final int SLICE_MAX = 300;
	/** Blocs examinés au plus en une coupe (recherche des morceaux détachés). */
	private static final int SEARCH_MAX = 20000;
	/** Feuilles prises avec un tronc détaché : jusqu'à LEAF_REACH blocs de feuillage autour de lui. */
	private static final int LEAF_REACH = 4;
	/** Montée après la coupe (ticks). */
	public static final int LIFT_TICKS = 16;
	private static final double LIFT_SPEED = 0.05;

	private static final List<Group> GROUPS = new ArrayList<>();

	/** Un morceau détaché : ses blocs flottants, à qui il appartient (sa ROOM le tient en l'air). */
	public static final class Group {
		final UUID owner;
		final ServerLevel level;
		final long born;
		final List<FallingBlockEntity> pieces;

		Group(UUID owner, ServerLevel level, long born, List<FallingBlockEntity> pieces) {
			this.owner = owner;
			this.level = level;
			this.born = born;
			this.pieces = pieces;
		}

		public List<FallingBlockEntity> pieces() {
			return pieces;
		}
	}

	private OpeFloat() {}

	static void init() {
		MARK.identifier();
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			// rechargé sans ROOM pour le tenir (redémarrage, zone rechargée) : il retombe
			if (entity instanceof FallingBlockEntity fb && fb.hasAttached(MARK) && find(fb) == null) {
				fb.removeAttached(MARK);
				fb.setNoGravity(false);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> GROUPS.clear());
	}

	/** Bloc par lequel un morceau tient ensemble (les feuilles sont prises à part, avec les troncs). */
	private static boolean structural(BlockState st) {
		return !st.isAir() && !st.liquid() && !st.is(BlockTags.LEAVES);
	}

	/** Bloc qui retient tout ce qui le touche : sol, incassable, à contenu, protégé, hors de la ROOM. */
	private static boolean anchor(ServerLevel level, BlockPos pos, BlockState st, OpeState s, long now, ServerPlayer owner) {
		return st.is(OpeSlice.GROUND) || OpeSlice.stops(level, pos, st) || st.hasBlockEntity() || pos.getY() <= level.getMinY()
				|| !s.contains(Vec3.atCenterOf(pos), now) || ShellsTownProtection.isProtected(level, pos) || !ZushiTerrain.allowed(level, pos, owner);
	}

	/**
	 * Après une coupe (cut = blocs coupés) : cherche autour de la coupe les morceaux qui ne tiennent plus à rien et les fait
	 * flotter. Renvoie le nombre de blocs détachés.
	 */
	static int detach(ServerLevel level, ServerPlayer owner, OpeState s, long now, Set<BlockPos> cut) {
		Set<BlockPos> seen = new HashSet<>();
		int budget = SEARCH_MAX;
		int total = 0;
		for (BlockPos c : cut) {
			for (Direction d : Direction.values()) {
				BlockPos start = c.relative(d);
				if (budget <= 0 || seen.contains(start) || !structural(level.getBlockState(start))) {
					continue;
				}
				// tout ce qui tient à ce bloc (6 voisins), jusqu'à trouver une attache
				List<BlockPos> comp = new ArrayList<>();
				ArrayDeque<BlockPos> queue = new ArrayDeque<>();
				queue.add(start);
				seen.add(start);
				boolean anchored = false;
				while (!queue.isEmpty()) {
					BlockPos b = queue.poll();
					comp.add(b);
					if (--budget < 0 || comp.size() > GROUP_MAX || anchor(level, b, level.getBlockState(b), s, now, owner)) {
						anchored = true;
						break;
					}
					for (Direction dd : Direction.values()) {
						BlockPos n = b.relative(dd);
						if (!seen.contains(n) && structural(level.getBlockState(n))) {
							seen.add(n);
							queue.add(n);
						}
					}
				}
				if (anchored) {
					continue;
				}
				// la canopée : les feuilles autour des blocs détachés
				List<BlockPos> leaves = new ArrayList<>();
				Set<BlockPos> leafSeen = new HashSet<>(comp);
				List<BlockPos> ring = comp;
				for (int step = 0; step < LEAF_REACH && !ring.isEmpty(); step++) {
					List<BlockPos> next = new ArrayList<>();
					for (BlockPos b : ring) {
						for (Direction dd : Direction.values()) {
							BlockPos n = b.relative(dd);
							if (leafSeen.add(n)) {
								BlockState ns = level.getBlockState(n);
								if (ns.is(BlockTags.LEAVES) && s.contains(Vec3.atCenterOf(n), now) && !ShellsTownProtection.isProtected(level, n)
										&& ZushiTerrain.allowed(level, n, owner)) {
									next.add(n);
								}
							}
						}
					}
					leaves.addAll(next);
					ring = next;
				}
				List<BlockPos> all = new ArrayList<>(comp);
				all.addAll(leaves);
				if (all.size() > GROUP_MAX * 2 || total + all.size() > SLICE_MAX) {
					continue;
				}
				lift(level, owner, now, all);
				seen.addAll(leaves);
				total += all.size();
			}
		}
		return total;
	}

	/** Les blocs deviennent des blocs flottants (sans casser au passage ce qui y est accroché : torches, fleurs...). */
	private static void lift(ServerLevel level, ServerPlayer owner, long now, List<BlockPos> blocks) {
		List<BlockState> states = new ArrayList<>(blocks.size());
		for (BlockPos b : blocks) {
			BlockState st = level.getBlockState(b);
			states.add(st);
			// d'abord tout retirer sans prévenir les voisins : rien ne se casse pendant que le morceau se détache
			level.setBlock(b, st.getFluidState().createLegacyBlock(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
		}
		List<FallingBlockEntity> pieces = new ArrayList<>(blocks.size());
		for (int i = 0; i < blocks.size(); i++) {
			FallingBlockEntity fb = FallingBlockEntity.fall(level, blocks.get(i), states.get(i));
			fb.setNoGravity(true);
			fb.noPhysics = true;   // ne touche rien : ne se repose pas en bloc tant qu'il flotte (ni quand Takt le traîne au ras du sol)
			fb.setDeltaMovement(0, LIFT_SPEED, 0);
			fb.needsSync = true;
			fb.setAttached(MARK, true);
			pieces.add(fb);
		}
		for (int i = 0; i < blocks.size(); i++) {
			level.updateNeighborsAt(blocks.get(i), states.get(i).getBlock());
		}
		GROUPS.add(new Group(owner.getUUID(), level, now, pieces));
	}

	/** Le morceau dont fait partie ce bloc flottant (null s'il n'en fait pas partie). */
	public static Group find(Entity e) {
		for (Group g : GROUPS) {
			if (g.pieces.contains(e)) {
				return g;
			}
		}
		return null;
	}

	/** Takt attrape le morceau : il n'est plus tenu en l'air ici (Takt le déplace, puis le lance ou le lâche). */
	static void take(Group g) {
		GROUPS.remove(g);
	}

	/** Chaque tick : montée, puis en l'air sans bouger ; ROOM fermée (ou lanceur parti) : tout retombe. */
	static void tick(MinecraftServer server) {
		for (Iterator<Group> it = GROUPS.iterator(); it.hasNext();) {
			Group g = it.next();
			g.pieces.removeIf(Entity::isRemoved);
			if (g.pieces.isEmpty()) {
				it.remove();
				continue;
			}
			ServerPlayer owner = server.getPlayerList().getPlayer(g.owner);
			long now = g.level.getGameTime();
			if (owner == null || owner.level() != g.level || !OpeAbilities.state(owner).open()) {
				for (FallingBlockEntity fb : g.pieces) {
					drop(fb);
				}
				it.remove();
				continue;
			}
			long age = now - g.born;
			for (FallingBlockEntity fb : g.pieces) {
				fb.time = 1;   // sinon, au bout de 30 s en l'air, le jeu le transforme en objet
				if (!fb.isNoGravity()) {
					continue;
				}
				if (age < LIFT_TICKS) {
					fb.setDeltaMovement(0, LIFT_SPEED * (1.0 - age / (double) LIFT_TICKS), 0);
					fb.needsSync = true;
				} else if (age == LIFT_TICKS || fb.getDeltaMovement().lengthSqr() > 1.0E-8) {
					fb.setDeltaMovement(Vec3.ZERO);
					fb.needsSync = true;
				}
			}
		}
	}

	/** Le bloc retombe (et se repose en bloc à l'atterrissage). */
	private static void drop(FallingBlockEntity fb) {
		fb.removeAttached(MARK);
		fb.setNoGravity(false);
		fb.noPhysics = false;
		fb.needsSync = true;
	}

	/** Lanceur parti : ses morceaux retombent. */
	static void forget(ServerPlayer p) {
		for (Iterator<Group> it = GROUPS.iterator(); it.hasNext();) {
			Group g = it.next();
			if (g.owner.equals(p.getUUID())) {
				g.pieces.forEach(OpeFloat::drop);
				it.remove();
			}
		}
	}
}
