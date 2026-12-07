package minepiece.noah.ability.magu;

import minepiece.noah.MinePiece;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * Magu Magu no Mi : technique en cours d'un joueur, synchronisée à TOUS les clients (attachement MAGU_STATE, non
 * sauvegardé) : temps de jeu du début * 512 + paramètre (0..31 : nombre de coups du Ryusei Kazan) * 16 + technique. La chronologie (en ticks serveur, 1 tick = 50 ms) est partagée
 * par le serveur (dégâts, lancers, sons aux bonnes phases) et par le client (poses, transformation du corps en magma,
 * modèles 3D), qui interpole entre deux ticks. Rien d'autre n'est envoyé pour animer le lanceur : un joueur qui arrive
 * en cours de technique la voit au bon instant.
 */
public final class MaguState {
	public static final AttachmentType<Long> STATE = AttachmentRegistry.<Long>create(
			MinePiece.id("magu_state"),
			builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

	public static final int NONE = 0;
	public static final int DAI_FUNKA = 1;
	public static final int INUGAMI = 2;
	public static final int MEIGO = 3;
	public static final int RYUSEI = 4;

	// ---------------------------------------------------------------- Dai Funka (W)
	/** 0-250 ms : préparation (appuis, torse qui tourne, bras droit en arrière). */
	public static final int DF_PREP = 5;
	/** 250-700 ms : formation du poing géant autour du bras. */
	public static final int DF_FORM = 14;
	/** 700-900 ms : volume maximal, tension. */
	public static final int DF_TENSION = 18;
	/** 900-1050 ms : frappe ; le poing part à cet instant. */
	public static final int DF_LAUNCH = 20;
	/** fin de la frappe. */
	public static final int DF_STRIKE_END = 21;
	/** 1050-1400 ms : récupération. */
	public static final int DF_END = 28;

	// ---------------------------------------------------------------- Inugami Guren (X)
	public static final int IG_PREP = 5;
	/** 250-600 ms : le bras se transforme et gonfle. */
	public static final int IG_ARM = 12;
	/** 600-850 ms : la tête de chien se forme au bout du bras. */
	public static final int IG_HEAD = 17;
	/** 850-1000 ms : projection ; la tête part à cet instant (reliée au bras quelques ticks). */
	public static final int IG_LAUNCH = 18;
	/** Phase reliée : la nuque de magma s'étire de la main à la tête. */
	public static final int IG_TETHER = 5;
	public static final int IG_END = 27;

	// ---------------------------------------------------------------- Meigo (C)
	/** 0-150 ms : centre de gravité abaissé. */
	public static final int ME_POSTURE = 3;
	/** 150-350 ms : main et avant-bras se transforment, chaleur concentrée. */
	public static final int ME_TRANSFORM = 7;
	/** 350-500 ms : avancée explosive ; impact à 500 ms. */
	public static final int ME_IMPACT = 10;
	/** 500-850 ms : récupération. */
	public static final int ME_END = 17;

	// ---------------------------------------------------------------- Ryusei Kazan (V)
	/** Phase 1 : jambes très écartées, les deux bras se transforment, gouttes et fumée. */
	public static final int RK_TRANSFORM = 20;
	/** Phase 2 : bras qui grossissent, poings géants, regard vers le ciel. */
	public static final int RK_GROW = 34;
	/** Phase 3 : coups vers le ciel en alternance, un poing de magma part à chaque coup. */
	public static final int RK_STRIKE_EVERY = 3;
	/** Nombre maximal de coups (= de météores) : la pose dure RK_GROW + coups * RK_STRIKE_EVERY + récupération. */
	public static final int RK_RECOVER = 16;

	private MaguState() {}

	/** Charge la classe (et donc l'attachement) des deux côtés au démarrage. */
	public static void init() {}

	public static void set(ServerPlayer p, int kind) {
		set(p, kind, 0);
	}

	public static void set(ServerPlayer p, int kind, int param) {
		p.setAttached(STATE, p.level().getGameTime() * 512L + (long) (Math.max(0, Math.min(31, param)) << 4) + kind);
	}

	/** Paramètre de la technique (nombre de coups du Ryusei Kazan). */
	public static int param(Entity e) {
		Long v = e.getAttached(STATE);
		return v == null ? 0 : (int) ((v >> 4) & 31L);
	}

	public static void clear(ServerPlayer p) {
		if (p.hasAttached(STATE)) {
			p.removeAttached(STATE);
		}
	}

	public static int kind(Entity e) {
		Long v = e.getAttached(STATE);
		return v == null ? NONE : (int) (v & 15L);
	}

	/** Ticks écoulés depuis le début (avec la fraction de tick côté client), -1 sans technique. */
	public static float elapsed(Entity e, float partial) {
		Long v = e.getAttached(STATE);
		return v == null ? -1.0F : (float) (e.level().getGameTime() - (v >> 9)) + partial;
	}

	/** Durée totale de la pose du Ryusei Kazan pour n coups. */
	public static int ryuseiLength(int strikes) {
		return RK_GROW + strikes * RK_STRIKE_EVERY + RK_RECOVER;
	}

	/** Durée de la pose d'une technique (ticks) ; strikes : coups du Ryusei Kazan. */
	public static int length(int kind, int strikes) {
		return switch (kind) {
			case DAI_FUNKA -> DF_END;
			case INUGAMI -> IG_END;
			case MEIGO -> ME_END;
			case RYUSEI -> ryuseiLength(strikes);
			default -> 0;
		};
	}
}
