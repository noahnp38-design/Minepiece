package minepiece.noah.world.shells;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

/**
 * Shells Town est indestructible : aucun bloc de l'île (bâtiments, terrain, socle) ne peut être cassé, ni à la main,
 * ni par une explosion (TNT, creeper, Bomu...), ni par le feu, ni par les attaques de fruits (Ishi, Zushi, Hie, Goro...).
 *
 * Ce qui reste permis : ouvrir portes et trappes, utiliser coffres et leviers (le bloc ne change pas), poser des blocs
 * dans l'air ou l'eau. Les joueurs en mode Créatif peuvent toujours casser (pour modifier l'île).
 *
 * Fonctionnement : un changement de bloc est refusé quand un bloc « solide » de l'île serait remplacé par un AUTRE bloc
 * (voir {@link #blocks}). Appelé par mixin/LevelProtectionMixin et mixin/ExplosionProtectionMixin.
 */
public final class ShellsTownProtection {
	/** Hauteur protégée au-dessus du niveau de la mer (jusqu'en haut du drapeau de la grande tour). */
	private static final int TOP_ABOVE_SEA = ShellsTown.TOP_ABOVE_SEA + 4;

	/** Cache par chunk : dans l'emprise d'une île ou non (le résultat ne change jamais pour une graine donnée). */
	private static final Map<Long, Boolean> CHUNKS = new ConcurrentHashMap<>();
	private static volatile long cachedSeed = Long.MIN_VALUE;

	/** Joueur en Créatif en train de casser un bloc : la protection le laisse faire. */
	private static final ThreadLocal<Boolean> BYPASS = ThreadLocal.withInitial(() -> false);

	private ShellsTownProtection() {}

	public static void init() {
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> {
			if (!(level instanceof ServerLevel server) || !isProtected(server, pos)) {
				return true;
			}
			if (player.isCreative()) {
				BYPASS.set(true);
				return true;
			}
			if (player instanceof net.minecraft.server.level.ServerPlayer sp) {
				sp.sendSystemMessage(Component.literal("§cShells Town est protégée : impossible de casser ce bloc."), true);
			}
			return false;
		});
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> BYPASS.set(false));
		PlayerBlockBreakEvents.CANCELED.register((level, player, pos, state, blockEntity) -> BYPASS.set(false));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> CHUNKS.clear());
	}

	/** Ce changement de bloc doit-il être refusé ? */
	public static boolean blocks(Level level, BlockPos pos, BlockState newState) {
		if (!(level instanceof ServerLevel server) || BYPASS.get()) {
			return false;
		}
		BlockState old = level.getBlockState(pos);
		// Même bloc (porte ouverte, culture qui pousse, levier...), ou ancien bloc sans valeur (air, eau, herbe haute...) : permis.
		// Feuilles : laissées libres (une feuille qui se décompose lâche ses objets avant de disparaître).
		if (old.is(newState.getBlock()) || old.isAir() || old.canBeReplaced() || old.is(net.minecraft.tags.BlockTags.LEAVES)) {
			return false;
		}
		return isProtected(server, pos);
	}

	/** Le bloc fait-il partie de l'emprise d'une Shells Town ? */
	public static boolean isProtected(ServerLevel level, BlockPos pos) {
		if (level.dimension() != Level.OVERWORLD) {
			return false;
		}
		ChunkGenerator generator = level.getChunkSource().getGenerator();
		if (pos.getY() > generator.getSeaLevel() + TOP_ABOVE_SEA) {
			return false;
		}
		long seed = level.getSeed();
		if (seed != cachedSeed) {
			CHUNKS.clear();
			cachedSeed = seed;
		}
		ChunkPos here = new ChunkPos(pos.getX() >> 4, pos.getZ() >> 4);
		return CHUNKS.computeIfAbsent(here.pack(), k -> computeChunk(level, generator, seed, here));
	}

	private static boolean computeChunk(ServerLevel level, ChunkGenerator generator, long seed, ChunkPos here) {
		StructureSet set = level.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).getValue(ShellsTown.SET);
		if (set == null || !(set.placement() instanceof RandomSpreadStructurePlacement placement)) {
			return false;
		}
		int spacing = placement.spacing();
		for (int rx = Math.floorDiv(here.x() - ShellsTown.CHUNKS_X, spacing); rx <= Math.floorDiv(here.x() + ShellsTown.CHUNKS_X, spacing); rx++) {
			for (int rz = Math.floorDiv(here.z() - ShellsTown.CHUNKS_Z, spacing); rz <= Math.floorDiv(here.z() + ShellsTown.CHUNKS_Z, spacing); rz++) {
				ChunkPos start = placement.getPotentialStructureChunk(seed, rx * spacing, rz * spacing);
				ChunkPos c = ShellsTown.corner(start);
				int tx = here.x() - c.x();
				int tz = here.z() - c.z();
				if (tx < 0 || tz < 0 || tx >= ShellsTown.CHUNKS_X || tz >= ShellsTown.CHUNKS_Z) {
					continue;
				}
				if (ShellsTown.valid(seed, start, generator, generator.getBiomeSource(), level.getChunkSource().randomState(), level)) {
					return true;
				}
			}
		}
		return false;
	}

	/** Pour les messages : le joueur est-il à Shells Town ? */
	public static boolean isInside(Player player) {
		return player.level() instanceof ServerLevel s && isProtected(s, player.blockPosition());
	}
}
