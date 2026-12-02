package minepiece.noah.client.bara;

import minepiece.noah.ability.bara.BaraState;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import minepiece.noah.boss.buggy.BuggyEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Effets du Bara Bara no Mi, côté client, pour tous les joueurs visibles (multijoueur compris) et pour Baggy : traînées de vitesse et
 * petites spirales rouges et orangées derrière les morceaux en mouvement, étincelles des « roues » de la Bara Bara Car,
 * anneaux de la Tornade. Les positions viennent de la même animation que le modèle (BaraAnim) : les effets suivent
 * exactement les vrais membres. Rien n'est créé côté serveur : aucune entité, aucun coût réseau.
 */
public final class BaraClientFx {
	private static final DustParticleOptions RED = new DustParticleOptions(0xD8301E, 0.9F);
	private static final DustParticleOptions ORANGE = new DustParticleOptions(0xFF8A2A, 0.8F);
	private static final DustParticleOptions TRAIL = new DustParticleOptions(0xFFD0B0, 0.6F);

	private BaraClientFx() {}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			ClientLevel level = mc.level;
			if (level == null || mc.player == null || mc.isPaused()) return;
			for (Player p : level.players()) {
				if (p.distanceToSqr(mc.player) > 80 * 80) continue;
				BaraState s = p.getAttached(ModAttachments.BARA);
				if (s != null) tick(level, p, s, BaraAnim.PX);
			}
			// Baggy le Clown (PNJ) : mêmes techniques, sur son modèle à lui
			for (BuggyEntity b : level.getEntitiesOfClass(BuggyEntity.class, mc.player.getBoundingBox().inflate(64.0))) {
				BaraState s = b.getAttached(ModAttachments.BARA);
				if (s != null) tick(level, b, s, 16.0F / BuggyEntity.SCALE);
			}
		});
	}

	private static void tick(ClientLevel level, LivingEntity p, BaraState s, float px) {
		float body = p.yBodyRot;
		BaraAnim.View v = BaraAnim.view(p, s, 0.0F, body, px);
		BaraAnim.Pose pose = BaraAnim.compute(v);
		Vec3 feet = p.position();
		var rnd = level.getRandom();
		float t = v.t();
		switch (s.action()) {
			case BaraState.ROCKET -> {
				if (t >= BaraState.ROCKET_LAUNCH - 1 && t <= BaraState.ROCKET_LENGTH - 2) {
					Vec3 f = feet.add(BaraAnim.toWorld(BaraAnim.fist(pose, BaraAnim.RARM, 0, 0), body, px));
					spiral(level, f, t, 2);
					level.addParticle(TRAIL, f.x, f.y, f.z, 0, 0, 0);
				}
				if (t < 3) jointBurst(level, feet.add(BaraAnim.toWorld(pose.pivot(BaraAnim.RARM), body, px)), rnd.nextInt(2) + 1);
			}
			case BaraState.BARRAGE, BaraState.FESTIVAL -> {
				for (int arm : new int[] {BaraAnim.RARM, BaraAnim.LARM}) {
					Vec3 f = feet.add(BaraAnim.toWorld(BaraAnim.fist(pose, arm, 0, 0), body, px));
					level.addParticle(TRAIL, f.x, f.y, f.z, 0, 0, 0);
					if (((int) t) % 2 == 0) spiral(level, f, t, 1);
				}
				if (s.action() == BaraState.FESTIVAL) {
					Vec3 h = feet.add(BaraAnim.toWorld(pose.pivot(BaraAnim.HEAD).add(0, -4, 0), body, px));
					level.addParticle(TRAIL, h.x, h.y, h.z, 0, 0, 0);
				}
			}
			case BaraState.SCATTER -> {
				if (rnd.nextInt(4) == 0) {
					for (int part : new int[] {BaraAnim.HEAD, BaraAnim.RARM, BaraAnim.LARM}) {
						Vec3 j = feet.add(BaraAnim.toWorld(pose.pivot(part), body, px));
						level.addParticle(rnd.nextBoolean() ? RED : ORANGE, j.x, j.y, j.z, 0, 0.01, 0);
					}
				}
				// lien invisible entre le haut du corps et les pieds : quelques spirales le long du trajet
				Vec3 anchor = new Vec3(s.ax(), s.ay() + 0.8, s.az());
				Vec3 top = feet.add(0, 0.9, 0);
				if (anchor.distanceTo(top) > 1.0 && rnd.nextInt(3) == 0) {
					Vec3 q = anchor.lerp(top, rnd.nextDouble());
					level.addParticle(ORANGE, q.x, q.y, q.z, 0, 0, 0);
				}
			}
			case BaraState.CAR -> {
				if (t > 8 && t < 48) {
					for (int leg : new int[] {BaraAnim.RLEG, BaraAnim.LLEG}) {
						Vec3 w = feet.add(BaraAnim.toWorld(pose.pivot(leg), body, px));
						level.addParticle(ParticleTypes.CLOUD, w.x, feet.y + 0.1, w.z, 0, 0.02, 0);
						if (rnd.nextInt(3) == 0) level.addParticle(ParticleTypes.CRIT, w.x, feet.y + 0.15, w.z, 0, 0.1, 0);
					}
				}
			}
			case BaraState.TORNADO -> {
				for (int part = 0; part < 6; part++) {
					if (part == BaraAnim.BODY) continue;
					Vec3 w = feet.add(BaraAnim.toWorld(pose.pivot(part), body, px));
					level.addParticle(TRAIL, w.x, w.y, w.z, 0, 0, 0);
					if (((int) t + part) % 3 == 0) level.addParticle(rnd.nextBoolean() ? RED : ORANGE, w.x, w.y, w.z, 0, 0.02, 0);
				}
				if (t > 15 && t < 105) {
					// anneaux d'air en rotation (zone d'effet)
					for (int ringI = 0; ringI < 3; ringI++) {
						double r = 1.6 + ringI * 1.6;
						double ang = t * (0.35 + ringI * 0.12) + ringI;
						for (int k = 0; k < 3; k++) {
							double a = ang + k * Mth.TWO_PI / 3;
							level.addParticle(ParticleTypes.CLOUD, feet.x + Math.cos(a) * r, feet.y + 0.3 + ringI * 0.9, feet.z + Math.sin(a) * r,
									-Math.sin(a) * 0.15, 0.03, Math.cos(a) * 0.15);
						}
					}
				}
			}
			case BaraState.REASSEMBLE -> {
				if (t < 6) jointBurst(level, feet.add(0, 1.0, 0), 3);
			}
			default -> {}
		}
	}

	/** Petite spirale rouge et orangée autour d'un point. */
	private static void spiral(ClientLevel level, Vec3 c, float t, int n) {
		for (int i = 0; i < n; i++) {
			double a = t * 1.3 + i * Math.PI;
			level.addParticle(i % 2 == 0 ? RED : ORANGE, c.x + Math.cos(a) * 0.25, c.y + Math.sin(a * 0.5) * 0.1, c.z + Math.sin(a) * 0.25, 0, 0, 0);
		}
	}

	private static void jointBurst(ClientLevel level, Vec3 c, int n) {
		var rnd = level.getRandom();
		for (int i = 0; i < n; i++) {
			level.addParticle(rnd.nextBoolean() ? RED : ORANGE, c.x, c.y, c.z, rnd.nextGaussian() * 0.05, rnd.nextGaussian() * 0.05, rnd.nextGaussian() * 0.05);
		}
	}
}
