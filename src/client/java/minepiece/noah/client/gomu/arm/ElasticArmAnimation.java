package minepiece.noah.client.gomu.arm;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import minepiece.noah.ability.gomu.GomuAbilities;
import minepiece.noah.ability.gomu.GomuConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Courbes d'animation des bras élastiques : pour une technique, un instant et un « gréement » (points de départ propres à
 * la caméra), la liste des bras à dessiner. Phases d'un coup : anticipation, extension rapide (ease-out), impact (le poing
 * s'écrase, le bras se tend et vibre), rétractation rapide (le caoutchouc ondule), petit rebond élastique (ressort amorti),
 * retour au repos. Mêmes instants et mêmes points d'impact en 1re et en 3e personne.
 */
public final class ElasticArmAnimation {
	/**
	 * Points de départ et repère du joueur pour la caméra courante.
	 *
	 * @param fp        1re personne (les bras partent du bas de l'écran)
	 * @param fwd       avant (horizontal en 3e personne, axe de la caméra en 1re personne)
	 * @param right     droite du joueur / de l'écran
	 * @param up        haut (monde en 3e personne, de l'écran en 1re personne)
	 * @param look      direction du regard
	 * @param originR   départ du bras droit (épaule, ou bas droit de l'écran)
	 * @param restR     poing droit au repos (bras pendant, ou main visible en bas de l'écran)
	 * @param frontR    poing droit en garde, devant (début et fin des coups)
	 * @param bodyDown  axe du bras au repos (vers le bas, penché avec le corps)
	 * @param bodyFront avant du corps (orientation du haut de l'épaule)
	 */
	public record Rig(Player player, ElasticArmState state, float t, double now, boolean fp, Vec3 fwd, Vec3 right, Vec3 up, Vec3 look,
			Vec3 originR, Vec3 originL, Vec3 restR, Vec3 restL, Vec3 frontR, Vec3 frontL, Vec3 bodyDown, Vec3 bodyFront) {
		Vec3 origin(boolean r) {
			return r ? originR : originL;
		}

		Vec3 rest(boolean r) {
			return r ? restR : restL;
		}

		Vec3 front(boolean r) {
			return r ? frontR : frontL;
		}

		Vec3 down() {
			return up.scale(-1);
		}
	}

	/** Style d'un coup : forme de base, Jet (Gear Second : très court, très rapide, nerveux), Red Hawk (bras armé loin, poing en feu). */
	public static final int BASE = 0, JET = 1, HAWK = 2;

	private ElasticArmAnimation() {}

	/** Style du coup de la technique en cours. */
	public static int style(ElasticArmState s) {
		if (s.action == GomuAbilities.ACT_RED_HAWK) {
			return HAWK;
		}
		return s.gear == GomuAbilities.SECOND ? JET : BASE;
	}

	public static List<ElasticArm> arms(Rig g) {
		List<ElasticArm> out = new ArrayList<>(4);
		switch (g.state().action) {
			case GomuAbilities.ACT_PISTOL, GomuAbilities.ACT_RED_HAWK -> pistol(g, out);
			case GomuAbilities.ACT_GATLING -> gatling(g, out);
			case GomuAbilities.ACT_BAZOOKA -> bazooka(g, out);
			case GomuAbilities.ACT_ROCKET -> rocket(g, out);
			default -> {}
		}
		GomuConfig c = GomuConfig.get();
		for (ElasticArm a : out) {
			finish(a, c);
		}
		return out;
	}

	// ================================================================== Pistol

	/**
	 * W : anticipation (bras armé en arrière), extension, impact, rétractation ondulante, rebond. Jet Pistol : même coup,
	 * plus court et plus nerveux. Red Hawk (V en Gear Second) : bras armé loin derrière, le poing chauffe puis s'enflamme.
	 */
	static void pistol(Rig g, List<ElasticArm> out) {
		ElasticArmState s = g.state();
		int prep = s.phase(0), ext = s.phase(1), ret = s.phase(2), bounce = s.phase(3);
		float hold = GomuAbilities.hold(s.action);
		float hit = hitTime(s);
		float t = g.t();
		ElasticArm a = strike(g, true, t, prep, hit, hold, ret, bounce, s.strikePoint(), false, 0, style(s));
		if (s.action == GomuAbilities.ACT_RED_HAWK) {
			a.fistGlow = hawkHeat(s, t);
		}
		out.add(a);
	}

	/** Instant (ticks depuis le début) où le poing arrive : l'impact réel, sinon prévu ; coupé : le bras revient tout de suite. */
	public static float hitTime(ElasticArmState s) {
		float hold = GomuAbilities.hold(s.action);
		float hit = s.impactT >= 0 ? s.impactT : s.phase(0) + s.phase(1);
		if (s.endAt >= 0) {
			hit = Math.min(hit, Math.max(0, (float) (s.endAt - s.start) - hold));
		}
		return hit;
	}

	/**
	 * Red Hawk : chaleur du poing (0..1) au temps t. Il chauffe à partir du premier tiers de la préparation, s'enflamme,
	 * reste en feu pendant l'extension et l'impact, puis refroidit pendant le retour.
	 */
	public static float hawkHeat(ElasticArmState s, float t) {
		int prep = Math.max(1, s.phase(0)), ret = Math.max(1, s.phase(2));
		float hit = hitTime(s), hold = GomuAbilities.hold(s.action);
		if (t < hit) {
			return smooth((t - prep * 0.3F) / (prep * 0.45F));
		}
		if (t < hit + hold) {
			return 1.0F;
		}
		return 1.0F - smooth((t - hit - hold) / (ret * 0.9F));
	}

	/**
	 * Un coup complet d'un bras (Pistol, Bazooka) : anticipation jusqu'à prep, extension jusqu'à hit, maintien hold,
	 * rétractation ret, rebond bounce. impact : point frappé ; palm : paume ouverte ; spread : écart des deux paumes.
	 */
	static ElasticArm strike(Rig g, boolean right, float t, int prep, float hit, float hold, int ret, int bounce, Vec3 impact, boolean palm,
			double spread, int style) {
		GomuConfig c = GomuConfig.get();
		boolean fast = style != BASE;
		ElasticArm a = arm(g, right);
		Vec3 o = g.origin(right), rest = g.rest(right), front = g.front(right);
		Vec3 sideV = g.right().scale(right ? 1 : -1);
		Vec3 down = g.fp() ? g.down() : g.bodyDown();
		Vec3 target = impact.add(sideV.scale(spread));
		Vec3 dir = ElasticArmMesh.norm(target.subtract(o), g.look());
		// pose armée : 3e personne, le poing recule au-dessus de l'épaule ; 1re personne, la main recule en bas de l'écran
		Vec3 pull;
		Vec3 cockStart, cockEnd;
		if (palm && fast) {
			// Jet Bazooka : tension très courte, les mains reviennent aux hanches (paumes vers l'avant)
			pull = g.fp() ? o.add(g.down().scale(0.24)).add(g.fwd().scale(0.02)).add(sideV.scale(0.06))
					: o.add(g.fwd().scale(-0.4)).add(down.scale(0.42)).add(sideV.scale(0.14));
			cockStart = ElasticArmMesh.norm(down.add(g.fwd().scale(-0.6)).add(sideV.scale(0.2)), down);
			cockEnd = ElasticArmMesh.norm(g.fwd().add(down.scale(0.5)), g.fwd());
		} else if (palm) {
			pull = g.fp() ? o.add(g.down().scale(0.35)).add(g.fwd().scale(-0.05)).add(sideV.scale(0.1))
					: o.add(g.fwd().scale(-3.2)).add(g.up().scale(0.3)).add(sideV.scale(0.4));
			cockStart = ElasticArmMesh.norm(g.fwd().scale(-1).add(down.scale(0.35)).add(sideV.scale(0.4)), down);
			cockEnd = ElasticArmMesh.norm(g.fwd().scale(-1).add(g.up().scale(0.15)), down);
		} else if (style == HAWK) {
			// Red Hawk : le bras recule loin, poing à hauteur d'épaule, prêt à partir
			// (1re personne : poing armé assez haut pour qu'on le voie chauffer puis s'enflammer en bas à droite de l'écran)
			pull = g.fp() ? front.add(g.fwd().scale(-0.17)).add(g.up().scale(-0.03)).add(sideV.scale(0.1))
					: o.add(g.fwd().scale(-0.56)).add(g.up().scale(0.1)).add(sideV.scale(0.24));
			cockStart = g.fp() ? ElasticArmMesh.norm(pull.subtract(o), g.fwd())
					: ElasticArmMesh.norm(down.add(g.fwd().scale(-0.9)).add(sideV.scale(0.3)), down);
			cockEnd = ElasticArmMesh.norm(g.fwd().add(g.up().scale(0.2)), g.fwd());
		} else if (style == JET) {
			// Jet Pistol : anticipation très courte, le bras recule à peine
			pull = g.fp() ? front.add(g.fwd().scale(-0.15)).add(g.up().scale(-0.07)).add(sideV.scale(0.04))
					: o.add(g.fwd().scale(-0.3)).add(g.up().scale(0.14)).add(sideV.scale(0.08));
			cockStart = g.fp() ? ElasticArmMesh.norm(pull.subtract(o), g.fwd())
					: ElasticArmMesh.norm(down.add(g.fwd().scale(-0.4)), down);
			cockEnd = ElasticArmMesh.norm(g.fwd().add(g.up().scale(0.3)), g.fwd());
		} else {
			pull = g.fp() ? front.add(g.fwd().scale(-0.22)).add(g.up().scale(-0.10)).add(sideV.scale(0.05))
					: o.add(g.fwd().scale(-0.42)).add(g.up().scale(0.22)).add(sideV.scale(0.10));
			cockStart = g.fp() ? ElasticArmMesh.norm(pull.subtract(o), g.fwd())
					: ElasticArmMesh.norm(down.add(g.fwd().scale(-0.5)), down);
			cockEnd = ElasticArmMesh.norm(g.fwd().add(g.up().scale(0.35)), g.fwd());
		}
		Vec3 restDir = g.fp() ? ElasticArmMesh.norm(rest.subtract(o), g.fwd()) : down;
		a.palm = palm;
		if (t < prep) {
			// 1. anticipation : le bras se replie en arrière, et tremble de tension à la fin
			float k = smooth(prep <= 0 ? 1 : t / (palm && !fast ? prep * 0.65F : fast ? prep * 0.8F : prep));
			Vec3 fist = rest.lerp(pull, k);
			if (k > 0.6F) {
				// tension : le bras tremble (Red Hawk : de plus en plus fort pendant que le poing chauffe)
				float tr = (k - 0.6F) / 0.4F * (palm ? 0.035F : style == HAWK ? 0.02F + 0.012F * Math.min(1, t / Math.max(1, prep)) : 0.014F);
				fist = fist.add(sideV.scale(Mth.sin(t * 11.0F) * tr)).add(g.up().scale(Mth.cos(t * 13.0F) * tr));
				a.width *= 1.0F - 0.1F * (k - 0.6F) / 0.4F;
			}
			a.fist = fist;
			a.startDir = slerp(restDir, cockStart, k);
			a.endDir = slerp(restDir, cockEnd, k);
			if (palm && !fast && !g.fp()) {
				a.startLen = 0.6 + 1.2 * k;   // le bras part sur le côté puis file derrière : vraie courbe
			}
		} else if (t < hit) {
			// 2. extension : très rapide au départ, le poing ralentit en arrivant ; petite onde qui court le long du bras
			float k = Mth.clamp((t - prep) / Math.max(0.5F, hit - prep), 0, 1);
			float e;
			Vec3 fist;
			if (palm && !fast) {
				// les paumes reviennent de derrière le joueur en passant par les côtés (trajectoire courbe)
				e = 0.5F - 0.5F * Mth.cos(Mth.PI * k);
				Vec3 mid = g.fp() ? o.add(sideV.scale(0.7)).add(g.fwd().scale(1.2))
						: o.add(sideV.scale(1.5)).add(g.fwd().scale(0.6)).add(g.up().scale(0.1));
				fist = quad(pull, mid, target, e);
				a.endDir = ElasticArmMesh.norm(quadTangent(pull, mid, target, e), dir);
				a.startDir = slerp(ElasticArmMesh.norm(sideV.add(g.fwd().scale(0.5)), dir), dir, smooth(k));
			} else if (fast) {
				// Jet : le poing part presque instantanément (le bras se tend d'un coup, presque droit)
				e = easeOutQuint(k);
				fist = pull.lerp(target, e);
				a.startDir = slerp(cockStart, dir, smooth(Math.min(1, k * 4.0F)));
				a.endDir = slerp(cockEnd, dir, smooth(Math.min(1, k * 5.0F)));
				a.thin += 0.08F * (1 - k);
			} else {
				e = easeOutCubic(k);
				fist = pull.lerp(target, e);
				a.startDir = slerp(cockStart, dir, smooth(Math.min(1, k * 1.6F)));
				a.endDir = slerp(cockEnd, dir, smooth(Math.min(1, k * 2.2F)));
			}
			a.fist = fist;
			double len = fist.distanceTo(o);
			a.waveAmp = (float) ((fast ? 0.05 : 0.1) * (1 - k) * Math.min(1, len / 2) * c.bounceIntensity);
			a.waveCount = (float) Mth.clamp(len / 2.5, 1, 4);
			a.wavePhase = k * 12.0F;
		} else if (t < hit + hold) {
			// 3. impact : le poing s'écrase et pousse un peu plus loin, le bras tendu vibre
			float k = (t - hit) / hold;
			a.fist = target.add(dir.scale((fast ? 0.14 : 0.08) * Mth.sin(Mth.PI * k)));
			a.fistStretch = 1.0F - (fast ? 0.35F : 0.25F) * Mth.sin(Mth.PI * k);
			a.startDir = dir;
			a.endDir = dir;
			double len = a.fist.distanceTo(o);
			a.waveAmp = (float) (0.03 * Mth.sin(Mth.PI * k) * c.bounceIntensity);
			a.waveCount = (float) Math.max(1, len / 1.2);
			a.wavePhase = t * 5.0F;
			a.thin += 0.1F;
		} else if (t < hit + hold + ret) {
			// 4. rétractation : le caoutchouc revient d'un coup en ondulant (comme un élastique relâché)
			float k = (t - hit - hold) / Math.max(1, ret);
			// Jet : le caoutchouc claque (lent au tout début, puis d'un coup) et ondule davantage
			float e = fast ? 0.35F * easeInCubic(k) + 0.65F * easeInOutCubic(k) : easeInOutCubic(k);
			a.fist = target.lerp(front, e);
			double len0 = target.distanceTo(o);
			a.waveAmp = (float) (Math.min(fast ? 0.7 : 0.55, (0.16 + 0.025 * len0) * (fast ? 1.3 : 1.0)) * Mth.sin(Mth.PI * k) * (1 - 0.3F * k)
					* c.bounceIntensity);
			a.waveCount = (float) Mth.clamp(len0 / 3.5, 1.5, 4);
			a.wavePhase = k * (fast ? 12.0F : 9.0F);
			Vec3 back = ElasticArmMesh.norm(front.subtract(o), dir);
			a.startDir = slerp(dir, back, e);
			a.endDir = slerp(dir, back, e);
		} else {
			// 5. rebond : le poing dépasse un peu sa place, revient, le bras se gonfle et retrouve sa largeur
			float x = Mth.clamp((t - hit - hold - ret) / Math.max(1, bounce), 0, 1);
			Vec3 back = ElasticArmMesh.norm(front.subtract(o), dir);
			double spring = fast ? Math.exp(-3.5 * x) * Math.sin(Mth.TWO_PI * 1.6 * x) * 0.3 * c.bounceIntensity
					: Math.exp(-3.0 * x) * Math.sin(Mth.TWO_PI * 1.25 * x) * 0.22 * c.bounceIntensity;
			a.fist = front.lerp(rest, smooth(x)).add(back.scale(-spring));
			a.width *= 1.0F + (fast ? 0.22F : 0.15F) * Mth.sin(Mth.PI * x) * (1 - x);
			a.startDir = slerp(back, restDir, smooth(x));
			a.endDir = slerp(back, restDir, smooth(x));
			a.palm = palm && x < 0.5F;
		}
		return a;
	}

	// ================================================================== Gatling

	/**
	 * X : les deux bras frappent en alternance (un poing tous les « every » ticks), chacun s'allonge puis revient ; des bras
	 * et des poings rémanents (transparents, purement visuels) donnent l'impression de dizaines de coups.
	 */
	static void gatling(Rig g, List<ElasticArm> out) {
		ElasticArmState s = g.state();
		GomuConfig c = GomuConfig.get();
		int every = Math.max(1, s.phase(1));
		int dur = Math.max(4, s.phase(0));
		float t = g.t();
		float endT = s.endAt >= 0 ? (float) (s.endAt - s.start) : dur;
		boolean ending = t >= endT;
		float tt = Math.min(t, endT);
		float fade = ending ? smooth((t - endT) / 4.0F) : 0.0F;
		float startUp = smooth(t / 2.0F);
		// Jet Rafale : les poings vont plus vite que les coups portés (4e durée : vitesse)
		int speed = Math.max(1, s.phase(3));
		boolean jet = speed > 1 || s.gear == GomuAbilities.SECOND;
		float period = 2.0F * every / speed;
		for (int armIdx = 0; armIdx < 2; armIdx++) {
			boolean right = armIdx == 0;
			ElasticArm a = punch(g, right, armIdx, (tt - 2.0F) / period + (right ? 0.0F : 0.5F), 1.0F);
			Vec3 rest = g.rest(right);
			a.fist = rest.lerp(a.fist, startUp * (1 - fade));
			Vec3 restDir = g.fp() ? ElasticArmMesh.norm(rest.subtract(g.origin(right)), g.fwd()) : g.bodyDown();
			if (startUp * (1 - fade) < 0.999F) {
				a.startDir = slerp(restDir, a.startDir, startUp * (1 - fade));
				a.endDir = slerp(restDir, a.endDir, startUp * (1 - fade));
			}
			out.add(a);
		}
		if (c.afterimages && !ending && t > 2.0F && jet) {
			// Jet Rafale : chaque poing laisse deux échos (le même bras un peu plus tôt : vrais bras successifs, de plus en plus
			// transparents), puis des bras rémanents vers d'autres points du cône ; moins nombreux à la 1re personne (vue dégagée)
			for (int armIdx = 0; armIdx < 2; armIdx++) {
				boolean right = armIdx == 0;
				for (int e = 1; e <= 2; e++) {
					float phase = (tt - 2.0F) / period + (right ? 0.0F : 0.5F) - e * 0.13F;
					float k = phase - Mth.floor(phase);
					float alpha = (e == 1 ? 0.5F : 0.28F) * (g.fp() ? 0.6F : 1.0F) * Math.min(1.0F, Mth.sin(Mth.PI * k) * 1.6F);
					if (alpha < 0.05F) {
						continue;
					}
					ElasticArm a = punch(g, right, armIdx, phase, 1.0F);
					a.alpha = alpha;
					a.shoulderCap = false;
					out.add(a);
				}
			}
			int ghosts = g.fp() ? Math.min(c.maxAfterimages, 3) : Math.min(c.maxAfterimages + 3, 10);
			for (int j = 0; j < ghosts; j++) {
				boolean right = j % 2 == 0;
				float phase = (tt - 2.0F) / period + 0.23F + j * 0.37F;
				float k = phase - Mth.floor(phase);
				float alpha = (g.fp() ? 0.26F : 0.42F) * (1.0F - 0.5F * j / Math.max(1, ghosts)) * Mth.sin(Mth.PI * k);
				if (alpha < 0.04F) {
					continue;
				}
				ElasticArm a = punch(g, right, 2 + j, phase, 1.0F);
				a.alpha = alpha;
				a.shoulderCap = false;
				out.add(a);
			}
		} else if (c.afterimages && !ending && t > 2.0F) {
			int ghosts = Math.min(c.maxAfterimages, 8);
			for (int j = 0; j < ghosts; j++) {
				boolean right = j % 2 == 0;
				float phase = (tt - 2.0F) / period + 0.23F + j * 0.37F;
				float k = phase - Mth.floor(phase);
				float alpha = 0.34F * (1.0F - 0.55F * j / Math.max(1, ghosts)) * Mth.sin(Mth.PI * k);
				if (alpha < 0.04F) {
					continue;
				}
				ElasticArm a = punch(g, right, 2 + j, phase, 1.0F);
				a.alpha = alpha;
				a.shoulderCap = false;
				out.add(a);
			}
		}
	}

	/** Un coup de Gatling : phase (cycles) -> poing qui part vers le point du cycle puis revient. */
	static ElasticArm punch(Rig g, boolean right, int armIdx, float phase, float reach) {
		ElasticArm a = arm(g, right);
		int cycle = Mth.floor(phase);
		float k = phase - cycle;
		Vec3 o = g.origin(right);
		Vec3 base = g.front(right);
		Vec3 target = gatlingTarget(g, armIdx, cycle, right);
		float e = k < 0.45F ? easeOutQuad(k / 0.45F) : 1.0F - easeInQuad((k - 0.45F) / 0.55F);
		a.fist = base.lerp(target, e * reach);
		Vec3 dir = ElasticArmMesh.norm(target.subtract(o), g.look());
		a.startDir = ElasticArmMesh.norm(dir.add(g.down().scale(0.15)), dir);
		a.endDir = dir;
		a.width *= 0.92F;
		if (k >= 0.45F) {
			float r = (k - 0.45F) / 0.55F;
			a.waveAmp = (float) (0.12 * Mth.sin(Mth.PI * r) * GomuConfig.get().bounceIntensity);
			a.waveCount = 1.5F;
			a.wavePhase = r * 8.0F;
			a.waveTwist = right ? 0.4F : -0.4F;
		}
		return a;
	}

	/**
	 * Point frappé par le poing (bras armIdx, cycle) : le plus souvent une créature visible dans le cône (le serveur les
	 * frappe), sinon un point au hasard dans le cône, arrêté par le premier bloc. Mémorisé pour tout le cycle.
	 */
	static Vec3 gatlingTarget(Rig g, int armIdx, int cycle, boolean right) {
		ElasticArmState s = g.state();
		long key = (long) armIdx << 32 | (cycle & 0xFFFFFFFFL);
		Vec3 known = s.punches.get(key);
		if (known != null) {
			return known;
		}
		if (s.punches.size() > 256) {
			s.punches.clear();
		}
		Random rnd = new Random(g.player().getId() * 31L + armIdx * 7919L + cycle * 104729L);
		double range = Math.max(2.0, s.from.distanceTo(s.target));
		double cone = Math.toRadians(Math.max(2, s.phase(2)));
		Vec3 eye = g.player().getEyePosition();
		Vec3 look = g.player().getLookAngle();
		Vec3 at;
		if (!s.coneTargets.isEmpty() && rnd.nextFloat() < 0.8F) {
			Vec3 c = s.coneTargets.get(rnd.nextInt(s.coneTargets.size()));
			Vec3 toEye = ElasticArmMesh.norm(eye.subtract(c), look.scale(-1));
			at = c.add(toEye.scale(0.3)).add((rnd.nextDouble() - 0.5) * 0.5, (rnd.nextDouble() - 0.3) * 0.7, (rnd.nextDouble() - 0.5) * 0.5);
		} else {
			float yawOff = (float) ((rnd.nextDouble() - 0.5) * 2 * cone * 0.85);
			float pitchOff = (float) ((rnd.nextDouble() - 0.5) * 2 * cone * 0.6);
			Vec3 d = look.yRot(yawOff).xRot(pitchOff).normalize();
			double len = range * (0.55 + rnd.nextDouble() * 0.35);
			Vec3 end = eye.add(d.scale(len));
			var level = Minecraft.getInstance().level;
			if (level != null) {
				BlockHitResult bh = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, g.player()));
				if (bh.getType() == HitResult.Type.BLOCK) {
					end = bh.getLocation().subtract(d.scale(0.15));
				}
			}
			at = end;
		}
		s.punches.put(key, at);
		return at;
	}

	// ================================================================== Bazooka

	/** C : les deux bras s'étirent derrière le joueur, sous tension, puis les deux paumes frappent ensemble. */
	static void bazooka(Rig g, List<ElasticArm> out) {
		ElasticArmState s = g.state();
		int prep = s.phase(0), ret = s.phase(2), bounce = s.phase(3);
		float hold = GomuAbilities.BAZOOKA_HOLD;
		float hit = hitTime(s);
		for (boolean right : new boolean[] {true, false}) {
			out.add(strike(g, right, g.t(), prep, hit, hold, ret, bounce, s.strikePoint(), true, 0.28, style(s)));
		}
	}

	// ================================================================== Rocket

	/**
	 * V : les mains filent vers le bloc et s'y accrochent (elles ne bougent plus), les bras se tendent puis raccourcissent
	 * pendant que le joueur est tiré ; à la fin, les mains lâchent et les bras reviennent en ondulant.
	 */
	static void rocket(Rig g, List<ElasticArm> out) {
		ElasticArmState s = g.state();
		GomuConfig c = GomuConfig.get();
		int grab = Math.max(1, s.phase(0)), tension = s.phase(1);
		float t = g.t();
		if (s.anchorSide == null) {
			Vec3 d = s.target.subtract(g.player().position());
			Vec3 side = new Vec3(-d.z, 0, d.x);
			s.anchorSide = side.lengthSqr() < 1.0E-6 ? g.right() : side.normalize();
		}
		float released = s.endAt >= 0 ? (float) (g.now() - s.endAt) : -1;
		for (boolean right : new boolean[] {true, false}) {
			ElasticArm a = arm(g, right);
			a.palm = true;
			Vec3 o = g.origin(right);
			Vec3 anchor = s.target.add(s.anchorSide.scale(right ? 0.28 : -0.28));
			Vec3 dir = ElasticArmMesh.norm(anchor.subtract(o), g.look());
			if (released >= 0) {
				// les mains lâchent : retour élastique vers le corps
				float x = Mth.clamp(released / 5.0F, 0, 1);
				Vec3 from = t >= grab ? anchor : g.front(right).lerp(anchor, easeOutCubic(t / grab));
				a.fist = from.lerp(g.rest(right), easeInCubic(x));
				double len0 = from.distanceTo(o);
				a.waveAmp = (float) (Math.min(0.5, 0.15 + 0.02 * len0) * Mth.sin(Mth.PI * x) * c.bounceIntensity);
				a.waveCount = (float) Mth.clamp(len0 / 3.5, 1.5, 4);
				a.wavePhase = x * 9.0F;
				a.startDir = dir;
				a.endDir = dir;
				a.palm = x < 0.6F;
			} else if (t < grab) {
				float k = easeOutCubic(t / grab);
				a.fist = g.front(right).lerp(anchor, k);
				a.startDir = dir;
				a.endDir = dir;
				double len = a.fist.distanceTo(o);
				a.waveAmp = (float) (0.12 * (1 - k) * Math.min(1, len / 2) * c.bounceIntensity);
				a.waveCount = (float) Mth.clamp(len / 3, 1, 4);
				a.wavePhase = k * 12.0F;
			} else {
				// accrochées : les mains restent sur le bloc, le bras est tendu (et vibre) ; il raccourcit avec la distance
				a.fist = anchor;
				a.startDir = dir;
				a.endDir = dir;
				boolean tense = t < grab + tension;
				double len = anchor.distanceTo(o);
				a.waveAmp = (float) ((tense ? 0.03 : 0.015) * Math.min(1, len / 2));
				a.waveCount = (float) Math.max(1, len / 1.4);
				a.wavePhase = t * 6.0F;
				a.thin += tense ? 0.12F : 0.06F;
			}
			out.add(a);
		}
	}

	// ================================================================== outils

	/** Bras de départ : épaule, repère, largeur et poing selon la caméra et la config. */
	static ElasticArm arm(Rig g, boolean right) {
		GomuConfig c = GomuConfig.get();
		ElasticArm a = new ElasticArm(right);
		a.shoulder = g.origin(right);
		a.side = g.right();
		a.width = (float) c.armWidth * (g.fp() ? 0.85F : 1.0F);
		a.fistScale = (float) c.fistScale;
		a.shoulderCap = !g.fp();
		a.capDown = g.bodyDown();
		a.capFront = g.bodyFront();
		a.lightFacing = g.fp() ? g.fwd().scale(-1) : null;
		a.fist = g.rest(right);
		a.startDir = g.bodyDown();
		a.endDir = g.bodyDown();
		return a;
	}

	/** Réglages communs : affinement des bras longs, courbure (config). */
	static void finish(ElasticArm a, GomuConfig c) {
		double len = a.reach();
		a.thin = (float) Mth.clamp(a.thin + c.armThinning * Mth.clamp((len - 1.5) / 10.0, 0, 1), 0, 0.7);
		Vec3 chord = a.fist.subtract(a.shoulder);
		if (chord.lengthSqr() > 1.0E-6 && c.curvature != 1.0) {
			Vec3 cd = chord.normalize();
			float k = (float) c.curvature;
			a.startDir = ElasticArmMesh.norm(cd.lerp(a.startDir, k), cd);
			a.endDir = ElasticArmMesh.norm(cd.lerp(a.endDir, k), cd);
		}
	}

	/** Interpolation de directions (normalisée). */
	static Vec3 slerp(Vec3 a, Vec3 b, float k) {
		Vec3 v = a.lerp(b, Mth.clamp(k, 0, 1));
		return v.lengthSqr() < 1.0E-6 ? b : v.normalize();
	}

	static Vec3 quad(Vec3 a, Vec3 b, Vec3 c, double t) {
		double u = 1 - t;
		return a.scale(u * u).add(b.scale(2 * u * t)).add(c.scale(t * t));
	}

	static Vec3 quadTangent(Vec3 a, Vec3 b, Vec3 c, double t) {
		return b.subtract(a).scale(2 * (1 - t)).add(c.subtract(b).scale(2 * t));
	}

	public static float smooth(float x) {
		x = Mth.clamp(x, 0, 1);
		return x * x * (3 - 2 * x);
	}

	public static float easeOutCubic(float x) {
		x = Mth.clamp(x, 0, 1);
		float u = 1 - x;
		return 1 - u * u * u;
	}

	public static float easeInCubic(float x) {
		x = Mth.clamp(x, 0, 1);
		return x * x * x;
	}

	public static float easeInOutCubic(float x) {
		x = Mth.clamp(x, 0, 1);
		return x < 0.5F ? 4 * x * x * x : 1 - (float) Math.pow(-2 * x + 2, 3) / 2;
	}

	public static float easeOutQuint(float x) {
		x = Mth.clamp(x, 0, 1);
		float u = 1 - x;
		return 1 - u * u * u * u * u;
	}

	public static float easeOutQuad(float x) {
		x = Mth.clamp(x, 0, 1);
		return 1 - (1 - x) * (1 - x);
	}

	public static float easeInQuad(float x) {
		x = Mth.clamp(x, 0, 1);
		return x * x;
	}
}
