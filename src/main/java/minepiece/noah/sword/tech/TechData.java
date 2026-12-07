package minepiece.noah.sword.tech;

import java.util.ArrayList;
import java.util.List;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import minepiece.noah.MinePiece;
import minepiece.noah.sword.SwordStyle;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Données des techniques attachées au joueur :
 *  - {@link #SKILLS} : expérience de maîtrise des trois styles (100 niveaux chacun) et les 4 techniques équipées de chaque
 *    style (touches W X C V) ; sauvegardé, gardé à la mort, envoyé au joueur seulement ;
 *  - {@link #STAMINA} : endurance (0..100) dépensée par les techniques ; jamais sauvegardée (pleine à la connexion).
 */
public final class TechData {
	private TechData() {}

	public static final int MAX_LEVEL = 100;
	public static final int SLOTS = 4;
	public static final float STAMINA_MAX = 100.0F;

	/** xp : expérience TOTALE de chaque style (ordre SwordStyle) ; loadout : 3 × 4 identifiants ("" = vide). */
	public record Skills(List<Integer> xp, List<String> loadout) {
		public static final Skills EMPTY = new Skills(List.of(0, 0, 0), List.of("", "", "", "", "", "", "", "", "", "", "", ""));

		public static final Codec<Skills> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.listOf().optionalFieldOf("xp", List.of(0, 0, 0)).forGetter(Skills::xp),
				Codec.STRING.listOf().optionalFieldOf("loadout", EMPTY.loadout).forGetter(Skills::loadout)
		).apply(i, Skills::of));
		public static final StreamCodec<RegistryFriendlyByteBuf, Skills> STREAM_CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), Skills::xp,
				ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Skills::loadout,
				Skills::of);

		/** Valeur réparée (sauvegarde abîmée ou ancienne : bonnes tailles). */
		public static Skills of(List<Integer> xp, List<String> loadout) {
			List<Integer> x = new ArrayList<>(3);
			for (int k = 0; k < 3; k++) x.add(k < xp.size() ? Math.max(0, xp.get(k)) : 0);
			List<String> l = new ArrayList<>(12);
			for (int k = 0; k < 12; k++) l.add(k < loadout.size() && loadout.get(k) != null ? loadout.get(k) : "");
			return new Skills(List.copyOf(x), List.copyOf(l));
		}

		public int xp(SwordStyle s) {
			return this.xp.get(s.ordinal());
		}

		public int level(SwordStyle s) {
			return levelOf(xp(s));
		}

		/** Technique équipée à la touche slot (0..3) du style, "" si vide. */
		public String slot(SwordStyle s, int slot) {
			return this.loadout.get(s.ordinal() * SLOTS + slot);
		}

		public Skills withXp(SwordStyle s, int value) {
			List<Integer> x = new ArrayList<>(this.xp);
			x.set(s.ordinal(), Math.max(0, value));
			return new Skills(List.copyOf(x), this.loadout);
		}

		/** Équipe id à la touche slot (une technique n'est équipée qu'une fois : l'ancienne place est vidée). */
		public Skills withSlot(SwordStyle s, int slot, String id) {
			List<String> l = new ArrayList<>(this.loadout);
			int base = s.ordinal() * SLOTS;
			if (!id.isEmpty()) {
				for (int k = 0; k < SLOTS; k++) if (l.get(base + k).equals(id)) l.set(base + k, "");
			}
			l.set(base + slot, id);
			return new Skills(this.xp, List.copyOf(l));
		}
	}

	// ------------------------------------------------------------------ niveaux

	/** Expérience pour passer du niveau n au niveau n + 1. */
	public static int xpToNext(int level) {
		return 20 + 6 * level;
	}

	/** Expérience totale pour atteindre le niveau n (niveau 1 = 0). */
	public static int xpFor(int level) {
		int total = 0;
		for (int n = 1; n < Math.min(level, MAX_LEVEL); n++) total += xpToNext(n);
		return total;
	}

	public static int levelOf(int xp) {
		int level = 1;
		while (level < MAX_LEVEL && xp >= xpFor(level + 1)) level++;
		return level;
	}

	// ------------------------------------------------------------------ attachements

	public static final AttachmentType<Skills> SKILLS = AttachmentRegistry.<Skills>create(MinePiece.id("sword_skills"),
			builder -> builder.persistent(Skills.CODEC).copyOnDeath().syncWith(Skills.STREAM_CODEC, AttachmentSyncPredicate.targetOnly()));

	public static final AttachmentType<Float> STAMINA = AttachmentRegistry.<Float>create(MinePiece.id("sword_stamina"),
			builder -> builder.syncWith(ByteBufCodecs.FLOAT, AttachmentSyncPredicate.targetOnly()));

	public static void init() {}
}
