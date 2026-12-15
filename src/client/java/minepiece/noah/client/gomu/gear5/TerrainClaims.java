package minepiece.noah.client.gomu.gear5;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Blocs « empruntés » par le terrain élastique : leurs faces d'origine ne sont plus construites dans le maillage des
 * sections (SectionCompilerMixin) et ElasticTerrain les redessine déformées, avec leurs vraies textures. Le masquage se
 * fait à la compilation des sections (fils de travail) : l'ensemble est publié comme un instantané immuable. Seules les
 * sections dont les réservations changent sont recompilées (jamais tous les chunks).
 */
public final class TerrainClaims {
	private TerrainClaims() {}

	private static volatile LongSet snapshot = LongSet.of();
	private static final Map<BlockStateModel, BlockStateModel> WRAPPED = new ConcurrentHashMap<>();
	/** Numéro de l'instantané publié : une section compilée après l'avoir lu a vu les réservations à jour. */
	private static volatile int version;
	/** Sections à suivre (blocs libérés encore dessinés par ElasticTerrain) -> dernière version compilée. */
	private static final Map<Long, Integer> WATCHED = new ConcurrentHashMap<>();
	private static final ThreadLocal<int[]> COMPILING = ThreadLocal.withInitial(() -> new int[1]);

	/** Nombre de blocs masqués des sections (diagnostic). */
	public static int size() {
		return snapshot.size();
	}

	public static boolean any() {
		return !snapshot.isEmpty();
	}

	public static boolean isClaimed(BlockPos pos) {
		LongSet s = snapshot;
		return !s.isEmpty() && s.contains(pos.asLong());
	}

	/** Remplace l'ensemble publié et marque « à reconstruire » seulement les sections qui ont changé. */
	static void publish(LongOpenHashSet next) {
		LongSet old = snapshot;
		LongOpenHashSet sections = new LongOpenHashSet();
		for (long p : old) {
			if (!next.contains(p)) {
				sections.add(SectionPos.blockToSection(p));
			}
		}
		for (long p : next) {
			if (!old.contains(p)) {
				sections.add(SectionPos.blockToSection(p));
			}
		}
		if (sections.isEmpty()) {
			return;
		}
		snapshot = next.isEmpty() ? LongSet.of() : next;
		// après l'instantané : une compilation qui lit ce numéro lira forcément ces réservations (ou plus récentes)
		version++;
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			return;
		}
		for (long s : sections) {
			int x = SectionPos.x(s), y = SectionPos.y(s), z = SectionPos.z(s);
			level.setSectionRangeDirty(x, y, z, x, y, z);
		}
	}

	static void clear() {
		if (!snapshot.isEmpty()) {
			publish(new LongOpenHashSet());
		}
		snapshot = LongSet.of();
		WATCHED.clear();
	}

	static int version() {
		return version;
	}

	/** Suit la prochaine reconstruction d'une section (un bloc libéré y redevient visible). */
	static void watch(long section) {
		WATCHED.putIfAbsent(section, -1);
	}

	static void unwatch(long section) {
		WATCHED.remove(section);
	}

	/** Version des réservations avec laquelle la section a été reconstruite en dernier (-1 : pas encore). */
	static int compiledVersion(long section) {
		Integer v = WATCHED.get(section);
		return v == null ? -1 : v;
	}

	/** SectionCompilerMixin, au début de la construction d'une section (fil de travail). */
	public static void compileStart() {
		COMPILING.get()[0] = version;
	}

	/** SectionCompilerMixin, à la fin de la construction : on note la version lue si la section est suivie. */
	public static void compileEnd(SectionPos section) {
		if (!WATCHED.isEmpty()) {
			int v = COMPILING.get()[0];
			WATCHED.computeIfPresent(section.asLong(), (k, old) -> Math.max(old, v));
		}
	}

	/** Appelé par SectionCompilerMixin pour chaque bloc compilé : enveloppe le modèle seulement s'il y a des réservations. */
	public static BlockStateModel wrap(BlockStateModel model) {
		if (snapshot.isEmpty() || model == null || model instanceof Claimed) {
			return model;
		}
		return WRAPPED.computeIfAbsent(model, Claimed::new);
	}

	/** Modèle d'origine, sauf aux positions réservées : rien n'y est émis (le terrain élastique s'en charge). */
	private record Claimed(BlockStateModel delegate) implements BlockStateModel {
		@Override
		public void collectParts(RandomSource random, List<BlockStateModelPart> out) {
			delegate.collectParts(random, out);
		}

		@Override
		public Material.Baked particleMaterial() {
			return delegate.particleMaterial();
		}

		@Override
		public int materialFlags() {
			return delegate.materialFlags();
		}

		@Override
		public void emitQuads(QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random,
				Predicate<Direction> cullTest) {
			if (isClaimed(pos)) {
				return;
			}
			delegate.emitQuads(emitter, level, pos, state, random, cullTest);
		}

		@Override
		public Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
			return isClaimed(pos) ? null : delegate.createGeometryKey(level, pos, state, random);
		}

		@Override
		public Material.Baked particleMaterial(BlockAndTintGetter level, BlockPos pos, BlockState state) {
			return delegate.particleMaterial(level, pos, state);
		}

		@Override
		public int materialFlags(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
			return delegate.materialFlags(level, pos, state, random);
		}
	}
}
