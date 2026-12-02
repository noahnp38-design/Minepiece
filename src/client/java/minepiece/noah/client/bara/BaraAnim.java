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
	/** Pixels de modèle par bloc pour le joueur (dessiné à 0,9375). Un PNJ dessiné à l'échelle s : 16 / s. */
	public static final float PX = 16.0F / 0.9375F;

	/**
	 * Ce que le rendu doit savoir : technique, temps, visée relative au corps, distance, décalage des pieds (px), et
	 * pixels de modèle par bloc (px) pour convertir les distances.
	 */
	public record View(int action, float t, float aimYaw, float aimPitch, float dist, float legX, float legY, float legZ, float age, float px) {}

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
		if (s.action() == BaraState.SCATTER) {
			double x = Mth.lerp(partial, e.xo, e.getX()), y = Mth.lerp(partial, e.yo, e.getY()), z = Mth.lerp(partial, e.zo, e.getZ());
			Vec3 m = toModel(s.ax() - x, s.ay() - y, s.az() - z, bodyRot, px);
			lx = (float) m.x;
			ly = (float) m.y;
			lz = (float) m.z;
		}
		return new View(s.action(), t, aimYaw, s.pitch() * Mth.DEG_TO_RAD, s.dist(), lx, ly, lz, e.tickCount + partial, px);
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
				// le bras se détache, file vers la cible (poing en avant), puis revient se rattacher
				float rx = -Mth.HALF_PI + v.aimPitch();
				float ry = v.aimYaw();
				float d;
				if (t < BaraState.ROCKET_LAUNCH) d = 3.0F * ease(t / BaraState.ROCKET_LAUNCH);
				else if (t < BaraState.ROCKET_REACH) d = 3.0F + (v.dist() * v.px() - 3.0F) * ease((t - BaraState.ROCKET_LAUNCH) / (BaraState.ROCKET_REACH - BaraState.ROCKET_LAUNCH));
				else d = v.dist() * v.px() * (1.0F - ease((t - BaraState.ROCKET_REACH) / (BaraState.ROCKET_LENGTH - BaraState.ROCKET_REACH)));
				float k = window(t, 0, 3, BaraState.ROCKET_LENGTH - 3, BaraState.ROCKET_LENGTH);
				Vec3 dir = armDir(rx, ry);
				p.move(RARM, (float) dir.x * d, (float) dir.y * d, (float) dir.z * d);
				if (k > 0.5F) p.setRot(RARM, rx, ry, 0);
			}
			case BaraState.BARRAGE -> {
				// les deux bras tournent autour du joueur à hauteur de poitrine
				float k = window(t, 0, 8, 52, 60);
				float r = v.dist() * v.px() * k;
				for (int side = 0; side < 2; side++) {
					float th = t * 0.55F + side * Mth.PI;
					float h = 2.0F + Mth.sin(t * 0.3F + side * 2.0F) * 3.0F;
					int part = side == 0 ? RARM : LARM;
					p.place(part, Mth.cos(th) * Math.max(r, 5.0F), h, Mth.sin(th) * Math.max(r, 5.0F), k);
					if (k > 0.05F) p.setRot(part, -Mth.HALF_PI, outwardYaw(th), 0);
				}
			}
			case BaraState.SCATTER, BaraState.REASSEMBLE -> {
				// morceaux flottants qui bougent chacun de leur côté ; les pieds restent à l'ancre
				float k = v.action() == BaraState.SCATTER ? ease(t / 10.0F) : 1.0F - ease(t / BaraState.REASSEMBLE_LENGTH);
				p.move(HEAD, Mth.sin(age * 0.11F) * 1.2F * k, (-5.0F + Mth.sin(age * 0.17F) * 1.3F) * k, 0);
				p.rot[HEAD][2] += Mth.sin(age * 0.09F) * 0.25F * k;
				p.move(BODY, 0, (-1.5F + Mth.sin(age * 0.13F + 1.0F) * 0.8F) * k, 0);
				p.move(RARM, (-4.0F + Mth.sin(age * 0.2F) * 1.0F) * k, (-2.0F + Mth.sin(age * 0.15F + 2.0F) * 1.5F) * k, Mth.cos(age * 0.12F) * 1.5F * k);
				p.move(LARM, (4.0F + Mth.sin(age * 0.18F + 1.0F) * 1.0F) * k, (-2.0F + Mth.sin(age * 0.16F + 4.0F) * 1.5F) * k, Mth.cos(age * 0.14F + 1.0F) * 1.5F * k);
				p.rot[RARM][2] += (0.6F + Mth.sin(age * 0.1F) * 0.3F) * k;
				p.rot[LARM][2] -= (0.6F + Mth.sin(age * 0.11F + 2.0F) * 0.3F) * k;
				p.rot[RARM][0] += Mth.sin(age * 0.07F) * 0.4F * k;
				p.rot[LARM][0] += Mth.cos(age * 0.08F) * 0.4F * k;
				float gap = 1.2F * k;
				for (int leg : new int[] {RLEG, LLEG}) {
					p.move(leg, v.legX(), v.legY() + gap, v.legZ());
				}
			}
			case BaraState.FESTIVAL -> {
				float k = window(t, 0, 10, 60, 70);
				float r = Math.max(6.0F, v.dist() * v.px()) * k;
				float thH = t * 0.42F;
				p.place(HEAD, Mth.cos(thH) * r, -8.0F + Mth.sin(t * 0.25F) * 3.0F, Mth.sin(thH) * r, k);
				p.rot[HEAD][1] += t * 0.35F * k;
				for (int side = 0; side < 2; side++) {
					float th = -t * 0.6F + side * Mth.PI + 1.0F;
					int part = side == 0 ? RARM : LARM;
					p.place(part, Mth.cos(th) * r * 1.15F, 4.0F + Mth.sin(t * 0.4F + side) * 4.0F, Mth.sin(th) * r * 1.15F, k);
					if (k > 0.05F) p.setRot(part, -Mth.HALF_PI + Mth.sin(t * 0.5F) * 0.5F, outwardYaw(th), t * 0.6F);
				}
				p.rot[BODY][1] += t * 0.25F * k;
				p.move(BODY, 0, -2.0F * k, 0);
			}
			case BaraState.CAR -> {
				// le corps se replie en petite voiture : torse couché, tête à l'avant, bras en pare-chocs, jambes en roues
				float k = window(t, 0, 8, 48, 60);
				p.rot[BODY][0] += 1.25F * k;
				p.move(BODY, 0, 6.0F * k, -2.0F * k);
				p.move(HEAD, 0, 9.0F * k, -7.0F * k);
				p.rot[HEAD][0] -= 0.4F * k;
				p.move(RARM, 1.0F * k, 8.0F * k, -3.0F * k);
				p.move(LARM, -1.0F * k, 8.0F * k, -3.0F * k);
				p.rot[RARM][0] -= 1.45F * k;
				p.rot[LARM][0] -= 1.45F * k;
				float spin = t * 0.9F;
				if (k > 0.05F) {
					p.setRot(RLEG, spin, 0, 0.15F * k);
					p.setRot(LLEG, spin + Mth.PI, 0, -0.15F * k);
				}
				p.move(RLEG, -1.0F * k, -2.0F * k, 0);
				p.move(LLEG, 1.0F * k, -2.0F * k, 0);
			}
			case BaraState.TORNADO -> {
				// tout le corps tourbillonne en trois anneaux autour du torse, qui flotte au centre
				float k = window(t, 0, 15, 105, 120);
				float R = Math.max(10.0F, v.dist() * v.px());
				float thH = t * 0.38F, thA = t * 0.52F, thL = -t * 0.66F;
				p.place(HEAD, Mth.cos(thH) * R * 0.5F, -16.0F, Mth.sin(thH) * R * 0.5F, k);
				p.place(RARM, Mth.cos(thA) * R * 0.75F, -2.0F, Mth.sin(thA) * R * 0.75F, k);
				p.place(LARM, Mth.cos(thA + Mth.PI) * R * 0.75F, -2.0F, Mth.sin(thA + Mth.PI) * R * 0.75F, k);
				p.place(RLEG, Mth.cos(thL) * R, 10.0F, Mth.sin(thL) * R, k);
				p.place(LLEG, Mth.cos(thL + Mth.PI) * R, 10.0F, Mth.sin(thL + Mth.PI) * R, k);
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
		return p;
	}

	/** Bout du bras (poing) en px du modèle, pour les effets. */
	public static Vec3 fist(Pose p, int arm, float baseRx, float baseRy) {
		float rx = p.setRot[arm] ? p.abs[arm][0] : baseRx + p.rot[arm][0];
		float ry = p.setRot[arm] ? p.abs[arm][1] : baseRy + p.rot[arm][1];
		return p.pivot(arm).add(armDir(rx, ry).scale(10.0));
	}
}
