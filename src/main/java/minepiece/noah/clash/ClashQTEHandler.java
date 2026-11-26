package minepiece.noah.clash;

import java.util.Arrays;

import minepiece.noah.data.ModAttachments;
import minepiece.noah.data.PlayerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;

/**
 * QTE d'un clash, entièrement jugé par le SERVEUR. Le serveur tire une suite de « temps » (fenêtres d'appui) espacés de
 * façon légèrement irrégulière ; le client les affiche et n'envoie QUE ses appuis (aucun horodatage, aucun résultat).
 * Chaque appui est daté à son arrivée, moins le ping du joueur (plafonné), puis comparé au temps le plus proche :
 *  - PARFAIT / BIEN : la barre avance (plus si la série de réussites est longue : la régularité compte) ;
 *  - RATÉ (appui hors fenêtre, ou deuxième appui sur le même temps) : la barre recule et la série retombe à zéro
 *    → marteler la touche fait perdre ;
 *  - temps laissé passer : petite pénalité, série remise à zéro.
 * Les mobs et boss jouent automatiquement (précision réglable). Départ à 50 / 50 (balance = 0).
 */
public final class ClashQTEHandler {
	public static final int JUDGE_NONE = 0;
	public static final int JUDGE_PERFECT = 1;
	public static final int JUDGE_GOOD = 2;
	public static final int JUDGE_MISS = 3;
	public static final int JUDGE_SKIPPED = 4;

	/** Instants des temps (game time absolu). */
	final long[] beats;
	final long start;
	final long end;
	/** -1 (B domine) .. 0 (égalité) .. +1 (A domine). */
	double balance;
	final Side[] sides = new Side[2];
	private final RandomSource random;

	static final class Side {
		final boolean[] consumed;
		int combo;
		int lastJudge = JUDGE_NONE;
		long lastJudgeTick;
		int perfects, goods, misses;
		long lastPressTick = Long.MIN_VALUE;
		final double mastery;
		/** Mob / boss : précision de la confrontation automatique (-1 = joueur). */
		final double botAccuracy;
		/** Mob : instant prévu de son prochain appui (par temps). */
		final long[] botPress;

		Side(int beats, double mastery, double botAccuracy) {
			this.consumed = new boolean[beats];
			this.mastery = mastery;
			this.botAccuracy = botAccuracy;
			this.botPress = new long[beats];
			Arrays.fill(botPress, Long.MIN_VALUE);
		}
	}

	ClashQTEHandler(long start, RandomSource random, LivingEntity ownerA, LivingEntity ownerB) {
		ClashConfig c = ClashConfig.get();
		this.random = random;
		this.start = start;
		this.end = start + c.qteDurationTicks;
		long[] tmp = new long[64];
		int n = 0;
		long t = start + c.qteLeadInTicks;
		while (t <= end - 3 && n < tmp.length) {
			tmp[n++] = t;
			int jitter = c.beatJitterTicks == 0 ? 0 : random.nextInt(c.beatJitterTicks * 2 + 1) - c.beatJitterTicks;
			t += Math.max(4, c.beatIntervalTicks + jitter);
		}
		this.beats = Arrays.copyOf(tmp, n);
		sides[0] = new Side(n, mastery(ownerA), botAccuracy(ownerA));
		sides[1] = new Side(n, mastery(ownerB), botAccuracy(ownerB));
		for (Side s : sides) {
			if (s.botAccuracy >= 0) {
				planBot(s);
			}
		}
	}

	private static double mastery(LivingEntity e) {
		if (!(e instanceof ServerPlayer p)) {
			return 0.0;
		}
		ClashConfig c = ClashConfig.get();
		PlayerLevel lvl = p.getAttached(ModAttachments.LEVEL);
		int level = lvl == null ? 1 : lvl.level();
		return Math.min(c.masteryBonusMax, Math.max(0, level - 1) * c.masteryBonusPerLevel);
	}

	private static double botAccuracy(LivingEntity e) {
		if (e instanceof ServerPlayer) {
			return -1.0;
		}
		ClashConfig c = ClashConfig.get();
		return e != null && e.getMaxHealth() >= c.bossHealth ? c.bossAccuracy : c.mobAccuracy;
	}

	/** Mob : un appui par temps, décalé d'autant plus que sa précision est faible ; il oublie parfois un temps. */
	private void planBot(Side s) {
		ClashConfig c = ClashConfig.get();
		double good = c.goodWindowTicks / c.difficulty;
		for (int i = 0; i < beats.length; i++) {
			if (random.nextDouble() > 0.35 + 0.65 * s.botAccuracy) {
				continue;   // temps oublié
			}
			double spread = good * (1.9 - 1.5 * s.botAccuracy);
			s.botPress[i] = beats[i] + Math.round(random.nextGaussian() * spread * 0.6);
		}
	}

	boolean finished(long now) {
		return now >= end || (ClashConfig.get().earlyFinish && Math.abs(balance) >= 1.0);
	}

	/** Appui d'un JOUEUR (side 0 = A, 1 = B), daté par le serveur. latencyTicks = ping aller-retour en ticks. */
	void press(int side, long now, double latencyTicks) {
		if (now < start || now >= end) {
			return;
		}
		Side s = sides[side];
		if (now == s.lastPressTick) {
			return;   // au plus un appui pris en compte par tick
		}
		s.lastPressTick = now;
		ClashConfig c = ClashConfig.get();
		double t = now - c.inputDelayTicks - Math.min(c.maxLatencyCompensationTicks, Math.max(0.0, latencyTicks));
		judge(side, t, now);
	}

	private void judge(int side, double t, long now) {
		ClashConfig c = ClashConfig.get();
		Side s = sides[side];
		double perfect = c.perfectWindowTicks / c.difficulty;
		double good = c.goodWindowTicks / c.difficulty;
		int best = -1;
		double bestD = Double.MAX_VALUE;
		for (int i = 0; i < beats.length; i++) {
			double d = Math.abs(t - beats[i]);
			if (d < bestD) {
				bestD = d;
				best = i;
			}
		}
		int sign = side == 0 ? 1 : -1;
		if (best < 0 || bestD > good || s.consumed[best]) {
			// hors fenêtre ou temps déjà joué : erreur (le spam est puni)
			s.combo = 0;
			s.misses++;
			setJudge(s, JUDGE_MISS, now);
			balance -= sign * c.missPenalty * c.progressSpeed;
			clamp();
			return;
		}
		s.consumed[best] = true;
		boolean isPerfect = bestD <= perfect;
		double push = (isPerfect ? c.perfectPush : c.goodPush) * c.progressSpeed
				* (1.0 + Math.min(s.combo, c.comboMax) * c.comboBonus) * (1.0 + s.mastery);
		s.combo++;
		if (isPerfect) {
			s.perfects++;
		} else {
			s.goods++;
		}
		setJudge(s, isPerfect ? JUDGE_PERFECT : JUDGE_GOOD, now);
		balance += sign * push;
		clamp();
	}

	private static void setJudge(Side s, int judge, long now) {
		s.lastJudge = judge;
		s.lastJudgeTick = now;
	}

	/** Chaque tick : appuis automatiques des mobs, temps manqués, légère dérive vers l'attaque la plus puissante. */
	void tick(long now, double powerA, double powerB) {
		ClashConfig c = ClashConfig.get();
		double good = c.goodWindowTicks / c.difficulty;
		for (int side = 0; side < 2; side++) {
			Side s = sides[side];
			if (s.botAccuracy >= 0) {
				for (int i = 0; i < beats.length; i++) {
					if (s.botPress[i] == now) {
						judge(side, now, now);
					}
				}
			}
			for (int i = 0; i < beats.length; i++) {
				// temps dépassé sans appui (avec la compensation de latence maximale : pas de faux "manqué")
				if (!s.consumed[i] && now == beats[i] + (long) Math.ceil(good + c.maxLatencyCompensationTicks + c.inputDelayTicks) + 1) {
					s.consumed[i] = true;
					s.combo = 0;
					setJudge(s, JUDGE_SKIPPED, now);
					balance -= (side == 0 ? 1 : -1) * c.skippedBeatPenalty * c.progressSpeed;
				}
			}
		}
		double total = powerA + powerB;
		if (total > 1.0E-6 && now >= start && now < end) {
			balance += c.powerInfluence * (powerA - powerB) / total * c.progressSpeed;
		}
		clamp();
	}

	private void clamp() {
		balance = Math.max(-1.0, Math.min(1.0, balance));
	}

	int combo(int side) {
		return sides[side].combo;
	}

	int lastJudge(int side) {
		return sides[side].lastJudge;
	}

	long lastJudgeTick(int side) {
		return sides[side].lastJudgeTick;
	}
}
