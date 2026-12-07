package minepiece.noah.client.phoenix;

import java.util.function.Function;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import minepiece.noah.ability.phoenix.PhoenixAnim;
import minepiece.noah.ability.phoenix.PhoenixState;
import minepiece.noah.ability.phoenix.PhoenixUlt;
import minepiece.noah.client.cinematic.CameraShake;
import minepiece.noah.client.cinematic.CinematicCamera;
import minepiece.noah.client.cinematic.CinematicKeyframe.Ease;
import minepiece.noah.client.cinematic.CinematicPoint;
import minepiece.noah.client.cinematic.CinematicTimeline;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.network.PhoenixFxPayload;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Ultime du phénix côté client (PhoenixUlt) :
 *  - pilotage du joueur local : à chaque tick, la vitesse qui l'amène sur la trajectoire du combo (le scénario remplace les
 *    commandes de vol), orienté dans le sens de sa course ou vers la cible quand il vise ;
 *  - cinématique du lanceur (CinematicCamera, si /confort cinematiques est actif) : un plan par temps fort du combo, plans
 *    différents en forme hybride et en phénix complet (l'oiseau géant demande des plans plus larges) ;
 *  - poses du corps : PhoenixUlt.anim (lues par PhoenixView).
 * Les coups, les effets et les sons viennent du serveur (PhoenixAttacks.tickUlt) aux mêmes instants.
 */
public final class PhoenixUltClient {
	/** Combo reçu, par entité du lanceur : repère, forme, créature visée. */
	record Combo(PhoenixUlt.Frame frame, boolean full, int target) {}

	private static final Int2ObjectOpenHashMap<Combo> COMBOS = new Int2ObjectOpenHashMap<>();
	private static long played = Long.MIN_VALUE;
	private static boolean ours;

	private PhoenixUltClient() {}

	static void receive(PhoenixFxPayload p) {
		PhoenixUlt.Frame f = PhoenixUlt.Frame.of(new Vec3(p.vx(), p.vy(), p.vz()), new Vec3(p.x(), p.y(), p.z()), p.a());
		COMBOS.put(p.owner(), new Combo(f, p.b() > 0.5F, p.ticks()));
	}

	static void clear() {
		COMBOS.clear();
	}

	/** Ultime en cours du joueur (combo reçu et animation en cours), sinon null. */
	private static Combo active(Minecraft mc, LocalPlayer p, PhoenixState s) {
		if (s == null || !PhoenixUlt.isUlt(s.anim())) return null;
		Combo c = COMBOS.get(p.getId());
		if (c == null || c.full != (s.anim() == PhoenixAnim.ANIM_ULT_FULL)) return null;
		long t = mc.level.getGameTime() - s.animStart();
		return t < 0 || t >= PhoenixUlt.ticks(c.full) ? null : c;
	}

	/** Ticks écoulés depuis le début de l'ultime du joueur local (horloge du client), -1 hors de l'ultime (tests). */
	public static long elapsed(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null) return -1;
		PhoenixState s = p.getAttached(ModAttachments.PHOENIX);
		return active(mc, p, s) == null ? -1 : mc.level.getGameTime() - s.animStart();
	}

	private static Vec3 targetBody(Minecraft mc, Combo c, double t, float partial) {
		Entity e = c.target >= 0 && mc.level != null ? mc.level.getEntity(c.target) : null;
		if (e != null && e.isAlive()) return e.getPosition(partial).add(0, e.getBbHeight() * 0.5, 0);
		return PhoenixUlt.target(c.full, c.frame, t).add(0, 0.9, 0);
	}

	/**
	 * Pilotage (fin du tick client, appelé par PhoenixFlightClient) : vitesse qui amène le joueur au point du combo du tick
	 * suivant, ou null hors de l'ultime. Oriente aussi le joueur (et donc l'oiseau).
	 */
	static Vec3 drive(Minecraft mc, LocalPlayer p, PhoenixState s) {
		Combo c = active(mc, p, s);
		if (c == null) return null;
		long t = mc.level.getGameTime() - s.animStart();
		Vec3 next = PhoenixUlt.caster(c.full, c.frame, t + 1);
		Vec3 v = next.subtract(p.position());
		if (v.length() > 6.0) v = v.normalize().scale(6.0);    // rattrapage (bloqué par un obstacle) sans bond démesuré
		Vec3 look;
		if (PhoenixUlt.facesTarget(c.full, t)) {
			look = targetBody(mc, c, t + 1, 1.0F).subtract(p.getEyePosition());
		} else {
			look = next.subtract(PhoenixUlt.caster(c.full, c.frame, t));
			if (look.lengthSqr() < 0.0025) look = targetBody(mc, c, t + 1, 1.0F).subtract(p.getEyePosition());
		}
		if (look.lengthSqr() > 1.0E-4) {
			float yaw = (float) (Mth.atan2(-look.x, look.z) * Mth.RAD_TO_DEG);
			float pitch = (float) (-Mth.atan2(look.y, Math.sqrt(look.x * look.x + look.z * look.z)) * Mth.RAD_TO_DEG);
			float ny = p.getYRot() + Mth.wrapDegrees(yaw - p.getYRot()) * 0.55F;
			// après l'impact, le regard se relève : le joueur reprend la main avec une vue normale, pas plongée sur le cratère
			float low = t >= PhoenixUlt.holdEnd(c.full) ? 18.0F : 80.0F;
			float np = p.getXRot() + (Mth.clamp(pitch, -80.0F, low) - p.getXRot()) * 0.55F;
			p.setYRot(ny);
			p.setXRot(np);
			p.setYHeadRot(ny);
			p.yBodyRot = ny;
		}
		return v;
	}

	// ------------------------------------------------------------------ cinématique

	/** Tick client : lance la cinématique au début de l'ultime du joueur local ; l'arrête si le combo est interrompu. */
	static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null) {
			return;
		}
		PhoenixState s = p.getAttached(ModAttachments.PHOENIX);
		Combo c = active(mc, p, s);
		if (ours && CinematicCamera.active() && c == null) {
			CinematicCamera.stop();      // combo interrompu (mort, retour humain) : la caméra revient aussitôt
		}
		if (ours && !CinematicCamera.active()) {
			ours = false;
		}
		if (c == null) {
			return;
		}
		long el = mc.level.getGameTime() - s.animStart();
		if (el > 3) {
			return;
		}
		long start = s.animStart();
		if (start == played) {
			return;
		}
		played = start;
		ours = c.full ? playFull(mc, p, c, start) : playHybrid(mc, p, c, start);
	}

	private static float frac(float t) {
		return t - Mth.floor(t);
	}

	private static CinematicPoint at(PhoenixUlt.Frame f, double fwd, double up, double side) {
		Vec3 q = f.at(fwd, up, side);
		return t -> q;
	}

	private static CinematicPoint rel(Function<Float, Vec3> anchor, float yaw, double right, double up, double fwd) {
		return CinematicPoint.relativeT(anchor, yaw, right, up, fwd);
	}

	/** Orbite autour d'un ancrage mobile (angle en degrés ajouté au cap, qui tourne de speed degrés par tick depuis t0). */
	private static CinematicPoint orbit(Function<Float, Vec3> anchor, float yaw, float start, float speed, double radius, double up, float t0) {
		return t -> {
			float a = (yaw + start + speed * (t - t0)) * Mth.DEG_TO_RAD;
			return anchor.apply(t).add(-Mth.sin(a) * radius, up, Mth.cos(a) * radius);
		};
	}

	private static CinematicPoint behind(LocalPlayer p, double dist) {
		return t -> p.getEyePosition(frac(t)).subtract(p.getViewVector(frac(t)).scale(dist));
	}

	private static CinematicPoint lookAhead(LocalPlayer p) {
		return t -> p.getEyePosition(frac(t)).add(p.getViewVector(frac(t)).scale(10.0));
	}

	/**
	 * Forme hybride (100 ticks) :
	 * <pre>
	 *   0-11   devant lui et en contrebas : les ailes s'ouvrent, les flammes jaillissent
	 *   12-20  plan latéral : la ruée jusqu'à la cible (1re griffure)
	 *   21-30  contre-plongée sous la cible projetée en l'air
	 *   31-52  orbite autour de la cible suspendue : les traversées en croix
	 *   53-62  il monte au-dessus d'elle                    63-74  plongée de haut : le Hoo-in
	 *   75-90  plan large au ras du sol : explosion, colonne de flammes, rebond
	 *   90-100 retour derrière lui (vue extérieure) ; en première personne, coupe franche à la fin
	 * </pre>
	 */
	private static boolean playHybrid(Minecraft mc, LocalPlayer p, Combo c, long start) {
		PhoenixUlt.Frame f = c.frame;
		float y = f.yaw();
		float fov = mc.options.fov().get();
		boolean firstPerson = mc.options.getCameraType() == CameraType.FIRST_PERSON;
		Function<Float, Vec3> body = t -> p.getPosition(frac(t)).add(0, 0.9, 0);
		CinematicPoint bodyP = body::apply;
		CinematicPoint target = t -> targetBody(mc, c, t, frac(t));
		CinematicPoint ground = at(f, 0, 1.2, 0);
		double mid = f.local(f.start()).x * 0.5 - 0.6;
		CinematicTimeline.Builder b = CinematicTimeline.builder(PhoenixUlt.HYBRID_TICKS)
				.key(0, rel(body, y, 1.0, 0.3, 2.8), bodyP, fov - 8, Ease.LINEAR)
				.key(11, rel(body, y, 0.6, -0.25, 2.1), bodyP, fov - 12, Ease.IN_OUT)
				.key(12, at(f, mid, 1.4, 5.5), bodyP, fov, Ease.OUT_EXPO)
				.key(20, at(f, -0.4, 1.6, 4.6), CinematicPoint.mix(bodyP, target, 0.5), fov, Ease.LINEAR)
				.key(21, at(f, -3.5, 0.6, 2.8), target, fov + 4, Ease.OUT_EXPO)
				.key(30, at(f, -4.0, 1.4, 3.2), target, fov + 4, Ease.IN_OUT)
				.key(31, orbit(t -> targetBody(mc, c, t, frac(t)), y, 95.0F, 5.0F, 6.5, 0.8, 31), target, fov, Ease.OUT_EXPO)
				.key(52, orbit(t -> targetBody(mc, c, t, frac(t)), y, 95.0F, 5.0F, 6.5, 0.8, 31), target, fov, Ease.LINEAR)
				.key(53, at(f, -6.5, 2.5, 5.0), bodyP, fov + 2, Ease.OUT_EXPO)
				.key(62, at(f, -7.0, 4.5, 5.5), bodyP, fov + 2, Ease.IN_OUT)
				.key(63, at(f, -5.5, 13.5, 6.5), bodyP, fov + 6, Ease.OUT_EXPO)
				.key(74, at(f, -6.5, 9.0, 7.5), ground, fov + 6, Ease.IN_OUT)
				.key(75, at(f, -11.0, 1.8, 7.0), at(f, 0, 2.5, 0), fov + 8, Ease.OUT_EXPO)
				.key(90, at(f, -12.5, 3.0, 8.5), CinematicPoint.mix(bodyP, at(f, 0, 2.5, 0), 0.5), fov + 6, Ease.LINEAR)
				.event(20, () -> CameraShake.shake(0.35F, 4))
				.event(PhoenixUlt.HYBRID_KICK, () -> CameraShake.shake(0.5F, 4))
				.event(PhoenixUlt.HYBRID_IMPACT, () -> CameraShake.shake(1.2F, 12))
				.lockControls(true)
				.hideHud(true)
				.collisionRadius(0.3);
		for (int s : PhoenixUlt.HYBRID_SLASHES) {
			if (s > 30) b.event(s, () -> CameraShake.shake(0.3F, 3));
		}
		if (firstPerson) {
			b.key(PhoenixUlt.HYBRID_TICKS, at(f, -12.8, 3.3, 8.8), bodyP, fov + 4, Ease.OUT);
		} else {
			b.key(PhoenixUlt.HYBRID_TICKS, behind(p, 4.0), lookAhead(p), fov, Ease.IN_OUT);
		}
		return CinematicCamera.play(b.build(), start, bodyP, null);
	}

	/**
	 * Phénix complet (130 ticks), plans larges pour l'oiseau géant :
	 * <pre>
	 *   0-19    contre-plongée de face : le phénix se dresse et s'élève
	 *   20-33   par-dessus son épaule : la tempête de plumes part vers la cible
	 *   34-44   plan latéral : la ruée qui traverse la cible, griffe géante
	 *   45-55   contre-plongée sous la cible projetée haut
	 *   56-66   derrière le phénix : l'oiseau bleu se forme et part       67-85  plan large : l'explosion, la montée
	 *   86-101  de très haut : le météore qui plonge                      102-118 plan large au sol : impact colossal
	 *   118-130 retour derrière lui (vue extérieure) ; en première personne, coupe franche à la fin
	 * </pre>
	 */
	private static boolean playFull(Minecraft mc, LocalPlayer p, Combo c, long start) {
		PhoenixUlt.Frame f = c.frame;
		float y = f.yaw();
		float fov = mc.options.fov().get();
		boolean firstPerson = mc.options.getCameraType() == CameraType.FIRST_PERSON;
		double k = PhoenixModels.FULL_K;
		Function<Float, Vec3> body = t -> p.getPosition(frac(t)).add(0, 1.15 * k, 0);
		CinematicPoint bodyP = body::apply;
		CinematicPoint target = t -> targetBody(mc, c, t, frac(t));
		CinematicPoint shoulder = t -> {
			Vec3 cb = body.apply(t), tb = targetBody(mc, c, t, frac(t));
			Vec3 d = cb.subtract(tb).multiply(1, 0, 1);
			d = d.lengthSqr() < 1.0E-4 ? f.dir().scale(-1) : d.normalize();
			return cb.add(d.scale(9.0)).add(new Vec3(-d.z, 0, d.x).scale(3.0)).add(0, 3.2, 0);
		};
		CinematicPoint ground = at(f, 0, 3.0, 0);
		CinematicTimeline.Builder b = CinematicTimeline.builder(PhoenixUlt.FULL_TICKS)
				.key(0, rel(body, y, 2.5, -0.8, 9.0), bodyP, fov + 4, Ease.LINEAR)
				.key(19, rel(body, y, 1.6, -1.6, 7.5), bodyP, fov, Ease.IN_OUT)
				.key(20, rel(body, y, 3.5, 3.5, -8.0), target, fov + 6, Ease.OUT_EXPO)
				.key(33, rel(body, y, 3.0, 3.0, -7.0), target, fov + 6, Ease.IN_OUT)
				.key(34, at(f, -1.0, 3.0, 12.0), CinematicPoint.mix(bodyP, target, 0.5), fov + 8, Ease.OUT_EXPO)
				.key(44, at(f, 1.5, 3.5, 12.0), CinematicPoint.mix(bodyP, target, 0.5), fov + 8, Ease.LINEAR)
				.key(45, at(f, -4.0, 0.8, 5.0), target, fov + 6, Ease.OUT_EXPO)
				.key(55, at(f, -5.0, 2.5, 6.0), target, fov + 6, Ease.IN_OUT)
				.key(56, shoulder, target, fov + 4, Ease.OUT_EXPO)
				.key(66, shoulder, target, fov + 4, Ease.LINEAR)
				.key(67, at(f, -9.0, 6.0, 13.0), target, fov + 8, Ease.OUT_EXPO)
				.key(85, at(f, -10.0, 9.0, 14.0), bodyP, fov + 8, Ease.IN_OUT)
				.key(86, at(f, -14.0, 32.0, 7.0), at(f, 0, 6.0, 0), fov + 10, Ease.OUT_EXPO)
				.key(101, at(f, -16.0, 20.0, 10.0), ground, fov + 10, Ease.IN_OUT)
				.key(102, at(f, -18.0, 3.0, 12.0), at(f, 0, 4.0, 0), fov + 10, Ease.OUT_EXPO)
				.key(118, at(f, -20.0, 6.0, 14.0), CinematicPoint.mix(bodyP, at(f, 0, 4.0, 0), 0.5), fov + 8, Ease.LINEAR)
				.event(PhoenixUlt.FULL_SLASH, () -> CameraShake.shake(0.6F, 5))
				.event(PhoenixUlt.FULL_BIRD_HIT, () -> CameraShake.shake(0.7F, 6))
				.event(PhoenixUlt.FULL_KICK, () -> CameraShake.shake(0.6F, 4))
				.event(PhoenixUlt.FULL_IMPACT, () -> CameraShake.shake(1.6F, 16))
				.lockControls(true)
				.hideHud(true)
				.collisionRadius(0.3);
		if (firstPerson) {
			b.key(PhoenixUlt.FULL_TICKS, at(f, -20.5, 6.5, 14.5), bodyP, fov + 6, Ease.OUT);
		} else {
			b.key(PhoenixUlt.FULL_TICKS, behind(p, 4.0 * k), lookAhead(p), fov, Ease.IN_OUT);
		}
		return CinematicCamera.play(b.build(), start, bodyP, null);
	}
}
