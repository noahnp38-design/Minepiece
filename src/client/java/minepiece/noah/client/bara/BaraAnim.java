package minepiece.noah.client.bara;

import minepiece.noah.ability.bara.BaraState;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Bara Bara no Mi : animation du corps morcelé, calculée UNE fois et utilisée à la fois par le modèle du joueur (les vrais
 * membres, donc son skin) et par les effets (particules aux poings, aux morceaux en rotation).
 *
 * Unités : pixels du modèle du joueur (y vers le bas, avant = -Z, x > 0 = côté gauche du joueur), pivots de repos de
 * PlayerModel. Les pieds restent l'ancre du pouvoir (sauf pour la Tornade, où tout le corps tourbillonne).
 */
public final class BaraAnim {
	public static final RenderStateDataKey<View> KEY = RenderStateDataKey.create(() -> "minepiece bara");

	public static final int HEAD = 0, BODY = 1, RARM = 2, LARM = 3, RLEG = 4, LLEG = 5;
	/** Pivots de repos de PlayerModel. */
	static final float[][] REST = {{0, 0, 0}, {0, 0, 0}, {-5, 2, 0}, {5, 2, 0}, {-1.9F, 12, 0}, {1.9F, 12, 0}};
	/** Pixels de modèle par bloc pour le joueur (dessiné à 0,9375). Un PNJ dessiné à l'échelle s : 16 / s (Baggy). */
	public static final float PX = 16.0F / 0.9375F;

	/** Ce que le rendu doit savoir : technique, temps, visée relative au corps, distance, décalage des pieds (px). */
	public record View(int action, float t, float aimYaw, float aimPitch, float dist, float legX, float legY, float legZ, float age,
			boolean scattered, float px) {
		/** Même vue, à un autre moment (traînées : l'animation est rejouée dans le passé). */
		public View at(float t2, float age2) {
			return new View(action, t2, aimYaw, aimPitch, dist, legX, legY, legZ, age2, scattered, px);
		}
	}

	/** Pose calculée : décalage des pivots (px) et rotations ajoutées ou imposées, par membre. */
	public static final class Pose {
		public final float[][] off = new float[6][3];
		public final float[][] rot = new float[6][3];
		public final boolean[] setRot = new boolean[6];
		public final float[][] abs = new float[6][3];

		void move(int part, float x, float y, float z) {
			off[part][0] += x;
			off[part][1] += y;
			off[part][2] += z;
		}

		void place(int part, float x, float y, float z, float k) {
			off[part][0] += (x - REST[part][0]) * k;
			off[part][1] += (y - REST[part][1]) * k;
			off[part][2] += (z - REST[part][2]) * k;
		}

		void setRot(int part, float x, float y, float z) {
			setRot[part] = true;
			abs[part][0] = x;
			abs[part][1] = y;
			abs[part][2] = z;
		}

		/** Position du pivot après animation (px du modèle). */
		public Vec3 pivot(int part) {
			return new Vec3(REST[part][0] + off[part][0], REST[part][1] + off[part][1], REST[part][2] + off[part][2]);
		}
	}

	private BaraAnim() {}

	public static View view(Entity e, BaraState s, float partial, float bodyRot) {
		return view(e, s, partial, bodyRot, PX);
	}

	/** Même chose pour un modèle dessiné avec px pixels par bloc (PNJ : Baggy). */
	public static View view(Entity e, BaraState s, float partial, float bodyRot, float px) {
		float t = (float) (e.level().getGameTime() - s.start()) + partial;
		float aimYaw = Mth.wrapDegrees(s.yaw() - bodyRot) * Mth.DEG_TO_RAD;
		float lx = 0, ly = 0, lz = 0;
		if (s.legsAnchored()) {
			double x = Mth.lerp(partial, e.xo, e.getX()), y = Mth.lerp(partial, e.yo, e.getY()), z = Mth.lerp(partial, e.zo, e.getZ());
			Vec3 m = toModel(s.ax() - x, s.ay() - y, s.az() - z, bodyRot, px);
			lx = (float) m.x;
			ly = (float) m.y;
			lz = (float) m.z;
		}
		return new View(s.action(), t, aimYaw, s.pitch() * Mth.DEG_TO_RAD, s.dist(), lx, ly, lz, e.tickCount + partial, s.scattered(), px);
	}

	/** Décalage monde (blocs) -> décalage dans le modèle (px). */
	public static Vec3 toModel(double dx, double dy, double dz, float bodyRot) {
		return toModel(dx, dy, dz, bodyRot, PX);
	}

	public static Vec3 toModel(double dx, double dy, double dz, float bodyRot, float px) {
		double a = Math.toRadians(180.0 - bodyRot);
		double x = dx * Math.cos(a) - dz * Math.sin(a);
		double z = dx * Math.sin(a) + dz * Math.cos(a);
		return new Vec3(-x * px, -dy * px, z * px);
	}

	/** Point du modèle (px) -> position dans le monde, depuis les pieds du joueur. */
	public static Vec3 toWorld(Vec3 m, float bodyRot) {
		return toWorld(m, bodyRot, PX);
	}

	public static Vec3 toWorld(Vec3 m, float bodyRot, float px) {
		double x = -m.x / px, y = (24.0 - m.y) / px, z = m.z / px;
		double a = Math.toRadians(180.0 - bodyRot);
		return new Vec3(x * Math.cos(a) + z * Math.sin(a), y, -x * Math.sin(a) + z * Math.cos(a));
	}

	/** Direction d'un bras (de l'épaule vers la main) pour des rotations x / y. */
	public static Vec3 armDir(float rx, float ry) {
		return new Vec3(Math.sin(rx) * Math.sin(ry), Math.cos(rx), Math.sin(rx) * Math.cos(ry));
	}

	private static float ease(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}

	/** Séparation : 0 -> 1 sur [a, b], puis 1 -> 0 sur [c, d] (rassemblement). */
	private static float window(float t, float a, float b, float c, float d) {
		return Math.min(ease((t - a) / (b - a)), 1.0F - ease((t - c) / (d - c)));
	}

	/** Bras horizontal pointant vers l'extérieur d'une orbite d'angle th. */
	private static float outwardYaw(float th) {
		return (float) Math.atan2(-Math.cos(th), -Math.sin(th));
	}

	public static Pose compute(View v) {
		Pose p = new Pose();
		float t = v.t();
		float age = v.age();
		switch (v.action()) {
			case BaraState.ROCKET -> {
				// armé : le bras recule ; puis il se détache et file vers la cible (poing en avant), reste un instant à l'impact
				// et revient se rattacher. L'autre bras part en arrière (élan).
				float rx = -Mth.HALF_PI + v.aimPitch();
				float ry = v.aimYaw();
				float L = BaraState.ROCKET_LAUNCH, R = BaraState.ROCKET_REACH, E = BaraState.ROCKET_LENGTH;
				float far = v.dist() * v.px();
				float d;
				if (t < L) {
					d = -3.5F * ease(t / L);
				} else if (t < R) {
					float x = (t - L) / (R - L);
					d = -3.5F + (far + 3.5F) * (1.0F - (1.0F - x) * (1.0F - x) * (1.0F - x));   // départ foudroyant
				} else if (t < R + 2) {
					d = far;
				} else {
					d = far * (1.0F - ease((t - R - 2) / (E - R - 2)));
				}
				float k = window(t, 0, 3, E - 3, E);
				Vec3 dir = armDir(rx, ry);
				p.move(RARM, (float) dir.x * d, (float) dir.y * d, (float) dir.z * d);
				if (t < L) p.move(RARM, -1.2F * ease(t / L), -0.8F * ease(t / L), 0);
				if (k > 0.3F) p.setRot(RARM, rx, ry, 0);
				float swing = window(t, L - 2, L + 1, R + 2, E);
				p.rot[LARM][0] += 0.9F * swing;
				p.rot[LARM][2] -= 0.25F * swing;
				p.rot[HEAD][0] += 0.12F * swing;
			}
			case BaraState.SCATTER, BaraState.REASSEMBLE -> {
				// morceaux flottants qui bougent chacun de leur côté ; les pieds restent à l'ancre
				float k = v.action() == BaraState.SCATTER ? ease(t / 10.0F) : 1.0F - ease(t / BaraState.REASSEMBLE_LENGTH);
				p.move(HEAD, Mth.sin(age * 0.11F) * 1.5F * k, (-8.5F + Mth.sin(age * 0.17F) * 1.8F) * k, Mth.cos(age * 0.09F) * 1.0F * k);
				p.rot[HEAD][2] += Mth.sin(age * 0.09F) * 0.3F * k;
				p.rot[HEAD][1] += Mth.sin(age * 0.05F) * 0.35F * k;
				p.move(BODY, 0, (-3.5F + Mth.sin(age * 0.13F + 1.0F) * 0.8F) * k, 0);
				p.move(RARM, (-7.0F + Mth.sin(age * 0.2F) * 1.2F) * k, (-3.5F + Mth.sin(age * 0.15F + 2.0F) * 1.8F) * k, Mth.cos(age * 0.12F) * 2.0F * k);
				p.move(LARM, (7.0F + Mth.sin(age * 0.18F + 1.0F) * 1.2F) * k, (-3.5F + Mth.sin(age * 0.16F + 4.0F) * 1.8F) * k, Mth.cos(age * 0.14F + 1.0F) * 2.0F * k);
				p.rot[RARM][2] += (0.7F + Mth.sin(age * 0.1F) * 0.35F) * k;
				p.rot[LARM][2] -= (0.7F + Mth.sin(age * 0.11F + 2.0F) * 0.35F) * k;
				p.rot[RARM][0] += Mth.sin(age * 0.07F) * 0.5F * k;
				p.rot[LARM][0] += Mth.cos(age * 0.08F) * 0.5F * k;
				float gap = 0.0F;   // les jambes restent posées au sol, à l'ancre
				for (int leg : new int[] {RLEG, LLEG}) {
					p.move(leg, v.legX(), v.legY() + gap, v.legZ());
				}
			}
			case BaraState.FESTIVAL -> {
				// 1) rafale : les deux bras tournent vite et près, à hauteur de poitrine, poings vers l'extérieur ;
				// 2) Festival : la tête et les jambes s'envolent aussi, tout le corps tourbillonne sur une ronde plus large,
				//    le torse flotte au centre en tournant ; 3) tout revient se rattacher.
				float kA = window(t, 0, 8, BaraState.FESTIVAL_END, BaraState.FESTIVAL_LENGTH);
				float kB = window(t, BaraState.FESTIVAL_ALL - 4, BaraState.FESTIVAL_ALL + 6, BaraState.FESTIVAL_END - 2, BaraState.FESTIVAL_LENGTH);
				float R = Math.max(8.0F, v.dist() * v.px());
				float all = BaraState.FESTIVAL_ALL;
				float thA = t < all ? t * 0.6F : all * 0.6F + (t - all) * 0.42F;
				float rA = Mth.lerp(kB, R * 0.72F, R * 1.1F);
				for (int side = 0; side < 2; side++) {
					float th = thA + side * Mth.PI;
					int part = side == 0 ? RARM : LARM;
					float h = Mth.lerp(kB, 3.0F + Mth.sin(t * 0.5F + side * 2.0F) * 2.5F, 1.0F + Mth.sin(t * 0.35F + side) * 6.0F);
					p.place(part, Mth.cos(th) * Math.max(rA, 5.0F), h, Mth.sin(th) * Math.max(rA, 5.0F), kA);
					if (kA > 0.05F) p.setRot(part, -Mth.HALF_PI + Mth.sin(t * 0.5F) * 0.4F * kB, outwardYaw(th), t * 0.6F * kB);
				}
				float thH = -t * 0.45F + 0.8F;
				p.place(HEAD, Mth.cos(thH) * R * 0.8F, -11.0F + Mth.sin(t * 0.25F) * 3.0F, Mth.sin(thH) * R * 0.8F, kB);
				p.rot[HEAD][1] += t * 0.35F * kB;
				float thL = -t * 0.52F + 2.4F;
				p.place(RLEG, Mth.cos(thL) * R, 8.0F + Mth.sin(t * 0.3F) * 2.0F, Mth.sin(thL) * R, kB);
				p.place(LLEG, Mth.cos(thL + Mth.PI) * R, 8.0F + Mth.sin(t * 0.3F + 2.0F) * 2.0F, Mth.sin(thL + Mth.PI) * R, kB);
				p.rot[RLEG][0] += t * 0.4F * kB;
				p.rot[LLEG][0] -= t * 0.4F * kB;
				p.rot[BODY][1] += t * 0.2F * kB;
				p.move(BODY, 0, -1.0F * kA - 4.0F * kB, 0);
			}
			case BaraState.TORNADO -> {
				// tout le corps est pris dans l'entonnoir : chaque morceau tourne sur la paroi de la tornade, à sa hauteur
				// (jambes en bas, bras au milieu, tête en haut), en montant et descendant ; le torse flotte au centre
				float k = window(t, 0, 15, 105, 120);
				float rb = Math.max(10.0F, v.dist() * v.px()) / v.px();
				int[] parts = {HEAD, RARM, LARM, RLEG, LLEG};
				float[] height = {3.9F, 2.5F, 2.7F, 1.1F, 1.3F};
				float[] speed = {0.42F, 0.55F, 0.55F, 0.68F, 0.68F};
				float[] phase = {0.0F, 0.0F, Mth.PI, 1.0F, 1.0F + Mth.PI};
				for (int i = 0; i < parts.length; i++) {
					float y = (height[i] + Mth.sin(t * 0.12F + i * 1.3F) * 0.35F) * k;
					float r = (float) funnel(y / TORNADO_HEIGHT, rb) * k;
					float th = t * speed[i] + phase[i];
					p.place(parts[i], Mth.cos(th) * r * v.px(), 24.0F - y * v.px(), Mth.sin(th) * r * v.px(), k);
				}
				p.rot[HEAD][1] += t * 0.5F * k;
				for (int part : new int[] {RARM, LARM, RLEG, LLEG}) {
					p.rot[part][0] += t * 0.45F * k;
					p.rot[part][2] += t * 0.2F * k;
				}
				p.move(BODY, 0, -6.0F * k, 0);
				p.rot[BODY][1] += t * 0.55F * k;
			}
			case BaraState.SPLIT -> {
				// une lame passe : le haut du corps se soulève et les membres s'écartent un instant
				float s = Mth.sin(Mth.clamp(t / BaraState.SPLIT_LENGTH, 0, 1) * Mth.PI);
				p.move(HEAD, 0, -4.0F * s, 0);
				p.move(BODY, 0, -2.5F * s, 0);
				p.move(RARM, -2.0F * s, -2.5F * s, 0);
				p.move(LARM, 2.0F * s, -2.5F * s, 0);
				p.rot[BODY][2] += 0.12F * s;
			}
			default -> {}
		}
		if (v.scattered()) floating(p, v);
		return p;
	}

	/**
	 * Poing fusée ou Festival lancé PENDANT le Corps morcelé : les jambes restent au sol, à l'ancre ; le torse flotte, et la
	 * tête (et l'autre bras pendant le Poing fusée) continuent de flotter comme pendant le Corps morcelé.
	 */
	private static void floating(Pose p, View v) {
		float age = v.age();
		for (int leg : new int[] {RLEG, LLEG}) {
			p.off[leg][0] = v.legX();
			p.off[leg][1] = v.legY();
			p.off[leg][2] = v.legZ();
			p.setRot[leg] = false;
			p.rot[leg][0] = 0;
			p.rot[leg][1] = 0;
			p.rot[leg][2] = 0;
		}
		p.move(BODY, 0, -3.5F + Mth.sin(age * 0.13F + 1.0F) * 0.8F, 0);
		float free = v.action() == BaraState.FESTIVAL
				? 1.0F - window(v.t(), BaraState.FESTIVAL_ALL - 4, BaraState.FESTIVAL_ALL + 6, BaraState.FESTIVAL_END - 2, BaraState.FESTIVAL_LENGTH)
				: 1.0F;
		p.move(HEAD, Mth.sin(age * 0.11F) * 1.5F * free, (-8.5F + Mth.sin(age * 0.17F) * 1.8F) * free, Mth.cos(age * 0.09F) * free);
		p.rot[HEAD][2] += Mth.sin(age * 0.09F) * 0.3F * free;
		if (v.action() == BaraState.ROCKET) {
			p.move(LARM, 7.0F + Mth.sin(age * 0.18F + 1.0F) * 1.2F, -3.5F + Mth.sin(age * 0.16F + 4.0F) * 1.8F, Mth.cos(age * 0.14F + 1.0F) * 2.0F);
			p.rot[LARM][2] -= 0.7F + Mth.sin(age * 0.11F + 2.0F) * 0.35F;
		}
	}

	/** Bout du bras (poing) en px du modèle, pour les effets. */
	public static Vec3 fist(Pose p, int arm, float baseRx, float baseRy) {
		float rx = p.setRot[arm] ? p.abs[arm][0] : baseRx + p.rot[arm][0];
		float ry = p.setRot[arm] ? p.abs[arm][1] : baseRy + p.rot[arm][1];
		return p.pivot(arm).add(armDir(rx, ry).scale(10.0));
	}

	/** Poing fusée : 0..1, l'arme tenue dans la main qui part pivote dans l'axe du bras (estoc), puis revient. */
	public static float thrust(View v) {
		if (v.action() != BaraState.ROCKET) return 0.0F;
		return window(v.t(), BaraState.ROCKET_LAUNCH - 3, BaraState.ROCKET_LAUNCH, BaraState.ROCKET_REACH + 4, BaraState.ROCKET_LENGTH - 1);
	}

	/** Hauteur de l'entonnoir de la Tornade (blocs). */
	public static final float TORNADO_HEIGHT = 5.6F;

	/** Rayon de l'entonnoir de la Tornade (blocs) à la hauteur relative h (0 = sol, 1 = sommet), pour un rayon r (blocs). */
	public static double funnel(double h, double r) {
		h = Mth.clamp(h, 0.0, 1.0);
		return 0.45 + Math.pow(h, 1.6) * r * 1.05 + h * 0.3;
	}

	/** Point local (px, repère du membre) -> px du modèle, en suivant la rotation animée du membre (ordre de ModelPart). */
	public static Vec3 local(Pose p, int part, double x, double y, double z) {
		float rx = p.setRot[part] ? p.abs[part][0] : p.rot[part][0];
		float ry = p.setRot[part] ? p.abs[part][1] : p.rot[part][1];
		float rz = p.setRot[part] ? p.abs[part][2] : p.rot[part][2];
		return p.pivot(part).add(rotate(x, y, z, rx, ry, rz));
	}

	/** Rotation ZYX de ModelPart (x d'abord, puis y, puis z). */
	static Vec3 rotate(double x, double y, double z, float rx, float ry, float rz) {
		double c = Math.cos(rx), s = Math.sin(rx);
		double y1 = y * c - z * s, z1 = y * s + z * c;
		c = Math.cos(ry);
		s = Math.sin(ry);
		double x2 = x * c + z1 * s, z2 = -x * s + z1 * c;
		c = Math.cos(rz);
		s = Math.sin(rz);
		return new Vec3(x2 * c - y1 * s, x2 * s + y1 * c, z2);
	}

	/** Coupure côté membre : épaule (face intérieure du bras), cou, haut de la cuisse. */
	public static Vec3 cutOnPart(Pose p, int part) {
		return switch (part) {
			case RARM -> local(p, RARM, 1.0, 0.0, 0.0);
			case LARM -> local(p, LARM, -1.0, 0.0, 0.0);
			default -> p.pivot(part);
		};
	}

	/** Coupure côté torse (là où le membre devrait être attaché), en suivant le torse animé. */
	public static Vec3 cutOnBody(Pose p, int part) {
		return switch (part) {
			case RARM -> local(p, BODY, -4.0, 2.0, 0.0);
			case LARM -> local(p, BODY, 4.0, 2.0, 0.0);
			case RLEG -> local(p, BODY, -1.9, 12.0, 0.0);
			case LLEG -> local(p, BODY, 1.9, 12.0, 0.0);
			default -> local(p, BODY, 0.0, 0.0, 0.0);
		};
	}

	/** Centre visuel d'un morceau (px du modèle) : poing, milieu de la tête, pied, milieu du torse. */
	public static Vec3 tip(Pose p, int part) {
		return switch (part) {
			case HEAD -> local(p, HEAD, 0.0, -4.0, 0.0);
			case BODY -> local(p, BODY, 0.0, 6.0, 0.0);
			case RARM -> local(p, RARM, -1.0, 9.0, 0.0);
			case LARM -> local(p, LARM, 1.0, 9.0, 0.0);
			default -> local(p, part, 0.0, 10.0, 0.0);
		};
	}
}
