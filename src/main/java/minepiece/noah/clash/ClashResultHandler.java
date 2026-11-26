package minepiece.noah.clash;

import minepiece.noah.network.ClashSyncPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Déroulé d'une session tick par tick et résolution (serveur) : vérifications (déconnexion, mort, dimension, spectateur,
 * attaque disparue), impact → QTE, puis victoire (le perdant se fissure et se disperse, le gagnant absorbe son énergie,
 * grossit et reprend sa trajectoire avec ses bonus) ou égalité (les deux attaques deviennent instables, se compressent au
 * centre puis explosent ensemble). Une session n'est résolue qu'une fois ; l'explosion d'égalité n'a lieu qu'une fois.
 */
public final class ClashResultHandler {
	private ClashResultHandler() {}

	static void tick(ClashSession s) {
		if (!s.active()) {
			return;
		}
		long now = s.level.getGameTime();
		if (s.state == ClashState.COLLISION || s.state == ClashState.CLASH_QTE) {
			if (!validate(s)) {
				return;
			}
		}
		switch (s.state) {
			case COLLISION -> tickCollision(s, now);
			case CLASH_QTE -> tickQte(s, now);
			case RESOLUTION -> {
				if (s.result == 2) {
					tickDraw(s, now);
				} else {
					tickVictory(s, now);
				}
			}
			default -> {}
		}
	}

	/** @return false si la session vient d'être terminée (forfait / annulation). */
	private static boolean validate(ClashSession s) {
		boolean goneA = s.attacks[0].isRemoved(), goneB = s.attacks[1].isRemoved();
		LivingEntity oa = s.validOwner(0), ob = s.validOwner(1);
		boolean badA = goneA || oa == null, badB = goneB || ob == null;
		if (badA && badB) {
			cancel(s);
			return false;
		}
		if (badA) {
			forfeit(s, 0);
			return false;
		}
		if (badB) {
			forfeit(s, 1);
			return false;
		}
		return true;
	}

	private static void tickCollision(ClashSession s, long now) {
		long age = now - s.stateStart;
		s.layout(now, age < 4 ? 0.25 : 0.0);
		s.hold(now);
		ClashVFXController.confront(s, now, true);
		if (age >= ClashConfig.get().impactTicks) {
			s.qte = new ClashQTEHandler(now, s.level.getRandom(), s.attacks[0].owner(), s.attacks[1].owner());
			s.setState(ClashState.CLASH_QTE, now);
			ClashManager.sync(s, ClashSyncPayload.EVENT_QTE);
		}
	}

	private static void tickQte(ClashSession s, long now) {
		int judgeA = s.qte.lastJudge(0), judgeB = s.qte.lastJudge(1);
		long tickA = s.qte.lastJudgeTick(0), tickB = s.qte.lastJudgeTick(1);
		s.qte.tick(now, s.attacks[0].power(), s.attacks[1].power());
		s.layout(now, 0.0);
		s.hold(now);
		ClashVFXController.confront(s, now, false);
		ClashVFXController.hands(s, now);
		if (s.qte.finished(now)) {
			decide(s, now);
			return;
		}
		boolean judged = judgeA != s.qte.lastJudge(0) || judgeB != s.qte.lastJudge(1)
				|| tickA != s.qte.lastJudgeTick(0) || tickB != s.qte.lastJudgeTick(1);
		if (judged || (now % 3 == 0 && Math.abs(s.balance() - s.sentBalance) > 0.004)) {
			ClashManager.sync(s, ClashSyncPayload.EVENT_NONE);
		}
	}

	private static void decide(ClashSession s, long now) {
		if (s.resolved) {
			return;
		}
		s.resolved = true;
		double b = s.balance();
		s.result = Math.abs(b) <= ClashConfig.get().drawThreshold ? 2 : (b > 0 ? 0 : 1);
		minepiece.noah.MinePiece.LOGGER.info("[Clash #{}] {} contre {} : barre {} -> {}", s.id, s.attacks[0].profile().id, s.attacks[1].profile().id,
				String.format(java.util.Locale.ROOT, "%.2f", b), s.result == 2 ? "ÉGALITÉ" : "victoire de " + s.attacks[s.result].profile().id);
		s.setState(ClashState.RESOLUTION, now);
		ClashVFXController.resolveFlash(s);
		ClashManager.sync(s, ClashSyncPayload.EVENT_RESOLVE);
	}

	// ------------------------------------------------------------------ victoire

	private static ClashBonus bonus(ClashSession s) {
		if (s.forfeit) {
			return ClashBonus.NONE;
		}
		ClashBonus base = ClashBonus.fromConfig(ClashConfig.get());
		double k = 1.0 + Math.min(0.3, s.extraEnergy * 0.12);   // énergie tierce absorbée : bonus un peu plus fort
		return new ClashBonus(base.size() * Math.sqrt(k), base.damage() * k, base.blastRadius() * Math.sqrt(k),
				base.crater(), base.particles() * k, base.sound(), base.shockwave());
	}

	/**
	 * Victoire : la sphère fusionnée prend la couleur du vainqueur (sa couche grossit, celle du perdant rétrécit vers le
	 * centre en se fissurant puis se disperse), elle bat de plus en plus vite (surcharge finale), puis EXPLOSE vers le
	 * perdant : l'attaque du vainqueur part vers lui avec ses bonus (taille réelle, dégâts, explosion, cratère).
	 */
	private static void tickVictory(ClashSession s, long now) {
		ClashConfig cfg = ClashConfig.get();
		int w = s.result, l = 1 - w;
		int age = (int) (now - s.stateStart);
		int total = cfg.victoryTicks;
		int crackEnd = Math.max(3, (int) (total * 0.55));
		ClashBonus bonus = bonus(s);
		ClashAttack win = s.attacks[w], lose = s.attacks[l];
		if (win.isRemoved()) {
			// le vainqueur a disparu entre-temps (nettoyage serveur...) : fin propre
			if (!lose.isRemoved()) {
				lose.clashDefeat();
			}
			s.setState(ClashState.FINISHED, now);
			return;
		}
		double p = Math.min(1.0, age / (double) total);
		net.minecraft.util.RandomSource r = s.level.getRandom();
		double j = (0.1 + 0.4 * p) * Math.max(1.0, s.fusedR * 0.15);
		Vec3 shake = new Vec3((r.nextDouble() - 0.5) * j, (r.nextDouble() - 0.5) * j, (r.nextDouble() - 0.5) * j);
		Vec3 c = s.contact.add(shake);
		// surcharge finale : la sphère du vainqueur enfle et bat de plus en plus vite
		double beat = 1.0 + 0.12 * Math.sin(age * (1.2 + 2.5 * p));
		double winR = s.fusedR * (1.0 + 0.3 * smooth(p)) * beat;
		s.scales[w] = winR / s.radii[w];
		win.clashHold(c, s.scales[w], 1.5, age);
		if (age < crackEnd && !lose.isRemoved()) {
			double cp = age / (double) crackEnd;
			s.scales[l] = s.fusedR * (0.85 - 0.65 * cp) / s.radii[l];
			lose.clashHold(c, s.scales[l], 1.4, age);
			ClashVFXController.crack(s, l, cp, age);
		} else if (age == crackEnd && !lose.isRemoved()) {
			ClashVFXController.disperse(s, l);
			lose.clashDefeat();
		}
		if (age >= crackEnd) {
			ClashVFXController.absorb(s, w, p, age);
		}
		if (age >= total) {
			if (!lose.isRemoved()) {
				lose.clashDefeat();
			}
			// l'explosion part vers le perdant (son lanceur s'il est là, sinon le long de l'axe du clash)
			LivingEntity target = s.attacks[l].owner();
			Vec3 toward = target != null && target.level() == s.level
					? target.position().add(0, target.getBbHeight() * 0.5, 0).subtract(s.contact)
					: (w == 0 ? s.axis : s.axis.scale(-1));
			toward = toward.lengthSqr() < 1.0E-6 ? s.axis : toward.normalize();
			ClashVFXController.victoryBurst(s, w, bonus, toward);
			win.clashHold(s.contact, 1.0, 1.0, age);
			win.clashRedirect(toward);
			win.clashVictory(bonus);
			ClashManager.sync(s, ClashSyncPayload.EVENT_RELEASE);
			s.setState(ClashState.FINISHED, now);
		}
	}

	/** Un côté abandonne (déconnexion, mort, autre monde, spectateur, attaque disparue) : l'autre gagne sans bonus. */
	static void forfeit(ClashSession s, int loser) {
		if (!s.active() || loser < 0) {
			return;
		}
		long now = s.level.getGameTime();
		s.resolved = true;
		s.forfeit = true;
		int w = 1 - loser;
		s.result = w;
		ClashAttack lose = s.attacks[loser], win = s.attacks[w];
		if (!lose.isRemoved()) {
			ClashVFXController.disperse(s, loser);
			lose.clashDefeat();
		}
		if (!win.isRemoved()) {
			win.clashVictory(ClashBonus.NONE);
		}
		s.setState(ClashState.FINISHED, now);
	}

	/** Annulation : les deux attaques se dispersent sans explosion ni dégâts. */
	static void cancel(ClashSession s) {
		if (!s.active()) {
			return;
		}
		s.resolved = true;
		for (int i = 0; i < 2; i++) {
			if (!s.attacks[i].isRemoved()) {
				ClashVFXController.disperse(s, i);
				s.attacks[i].clashDefeat();
			}
		}
		s.setState(ClashState.CANCELLED, s.level.getGameTime());
	}

	// ------------------------------------------------------------------ égalité

	/**
	 * Égalité : la sphère fusionnée devient instable — les deux éléments se battent à la surface, elle enfle, se
	 * contracte, éclate de partout — puis tout explose en une seule énorme explosion au point de collision.
	 */
	private static void tickDraw(ClashSession s, long now) {
		ClashConfig cfg = ClashConfig.get();
		int age = (int) (now - s.stateStart);
		int total = cfg.drawTicks;
		int implode = Math.max(4, (int) (total * 0.7));
		if (age < implode) {
			double p = age / (double) implode;
			net.minecraft.util.RandomSource r = s.level.getRandom();
			// enfle par à-coups, avec une brève contraction juste avant l'explosion
			double grow = p < 0.85 ? 1.0 + 0.45 * smooth(p / 0.85) : 1.45 - 0.6 * (p - 0.85) / 0.15;
			double j = (0.15 + 0.6 * p) * Math.max(1.0, s.fusedR * 0.15);
			Vec3 c = s.contact.add((r.nextDouble() - 0.5) * j, (r.nextDouble() - 0.5) * j, (r.nextDouble() - 0.5) * j);
			for (int i = 0; i < 2; i++) {
				if (s.attacks[i].isRemoved()) {
					continue;
				}
				// les deux couches pulsent en opposition, de plus en plus vite : aucun élément ne prend le dessus
				double pulse = 1.0 + (0.1 + 0.15 * p) * Math.sin(age * (1.5 + 3.0 * p) + i * Math.PI);
				s.scales[i] = s.fusedR * grow * pulse / s.radii[i];
				s.attacks[i].clashHold(c, s.scales[i], 1.5, age);
			}
			ClashVFXController.unstable(s, p, age);
		} else if (age == implode) {
			for (int i = 0; i < 2; i++) {
				if (!s.attacks[i].isRemoved()) {
					s.attacks[i].clashAbsorbed();
				}
			}
			drawExplosion(s);
		}
		if (age >= total) {
			s.setState(ClashState.FINISHED, now);
		}
	}

	/** Énorme explosion d'égalité au point de collision : dégâts UNE fois, terrain UNE fois, aucun bonus. */
	private static void drawExplosion(ClashSession s) {
		ClashConfig cfg = ClashConfig.get();
		Vec3 c = s.contact;
		double extra = 1.0 + Math.min(0.5, s.extraEnergy * 0.15);
		double radius = Math.max(s.attacks[0].blastRadius(), s.attacks[1].blastRadius()) * cfg.drawRadiusMultiplier * extra;
		radius = Math.max(4.0, Math.min(48.0, radius));
		double damage = (s.attacks[0].blastDamage() + s.attacks[1].blastDamage()) * 0.5 * cfg.drawDamageMultiplier * extra;
		LivingEntity oa = s.attacks[0].owner(), ob = s.attacks[1].owner();
		AABB box = new AABB(c, c).inflate(radius);
		for (LivingEntity e : s.level.getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive() && !e.isSpectator())) {
			boolean casterA = e.getUUID().equals(s.owners[0]), casterB = e.getUUID().equals(s.owners[1]);
			if ((casterA || casterB) && !cfg.drawHurtsCasters) {
				continue;
			}
			Vec3 mid = e.position().add(0, e.getBbHeight() * 0.5, 0);
			double d = mid.distanceTo(c);
			if (d > radius) {
				continue;
			}
			LivingEntity attacker = casterA ? ob : casterB ? oa : null;
			DamageSource src = s.level.damageSources().explosion(null, attacker);
			e.hurtServer(s.level, src, (float) (damage * (1.0 - 0.5 * d / radius)));
			e.igniteForSeconds(3.0F);
			Vec3 push = mid.subtract(c);
			push = push.lengthSqr() < 1.0E-4 ? new Vec3(0, 1, 0) : push.normalize();
			double k = (1.0 - d / radius) * 2.2;
			e.setDeltaMovement(e.getDeltaMovement().add(push.x * k, 0.4 + 0.5 * k, push.z * k));
			e.needsSync = true;
		}
		ServerPlayer pa = oa instanceof ServerPlayer p ? p : null;
		ServerPlayer pb = ob instanceof ServerPlayer p ? p : null;
		ClashTerrain.blast(s.level, c, radius * 0.5, pa, pb);
		ClashVFXController.drawExplosion(s, c, radius);
		ClashManager.sync(s, ClashSyncPayload.EVENT_EXPLODE);
	}

	private static double smooth(double t) {
		t = Math.max(0.0, Math.min(1.0, t));
		return t * t * (3 - 2 * t);
	}
}
