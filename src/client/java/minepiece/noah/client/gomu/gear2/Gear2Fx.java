package minepiece.noah.client.gomu.gear2;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

import minepiece.noah.ability.gomu.GomuAbilities;
import minepiece.noah.ability.gomu.GomuConfig;
import minepiece.noah.client.gomu.GomuCamera;
import minepiece.noah.client.gomu.GomuFx;
import minepiece.noah.particle.ModParticles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Effets du Gear Second chez chaque client, pour chaque joueur en Gear Second qu'il voit (lui compris) :
 *  - vapeur blanche (SteamParticle) qui sort du corps ANIMÉ (Gear2Rig : épaules, dos, torse, haut des bras, avant-bras ;
 *    pendant les techniques, aussi des poings étirés) ; chaque particule se détache et se dissipe dans le monde, d'où une
 *    traînée quand il court ;
 *  - passage : poussière aux pieds (phase 1), vapeur qui apparaît puis s'épaissit (phase 2), libération de pression :
 *    onde circulaire au sol, anneau de poussière, grande bouffée (phase 3), vapeur continue (phase 4) ;
 *  - 1re personne (lui-même) : pas de vapeur du corps devant la vue ; petites volutes autour de l'avant-bras visible, bouffées
 *    sur les côtés de l'écran pendant le passage (jamais au centre : le viseur reste dégagé) ; vue inclinée vers le sol,
 *    descendue, tremblement à la libération (réglables : GomuConfig.gear2*) ;
 *  - souffle de vapeur continu (GearSteamSound) ;
 *  - désactivation : la vapeur diminue progressivement (fade).
 */
public final class Gear2Fx {
	private static final RandomSource RNG = RandomSource.create();
	private static final Map<Integer, GearSteamSound> SOUNDS = new HashMap<>();
	/** Vapeur en attente (fractions de particule d'un tick à l'autre). */
	private static final Map<Integer, Float> CARRY = new HashMap<>();

	private Gear2Fx() {}

	/**
	 * Un tick d'effets pour le joueur p : t = ticks depuis l'appui sur B (>= fin du passage : actif), fade = 1 actif .. 0
	 * éteint (désactivation en cours), self = c'est le joueur de la caméra, fp = à la 1re personne.
	 */
	public static void tick(Minecraft mc, ClientLevel level, Player p, double t, float fade, boolean self, boolean fp) {
		GomuConfig cfg = GomuConfig.get();
		boolean slim = p instanceof net.minecraft.client.player.AbstractClientPlayer ac && ac.getSkin().model() == PlayerModelType.SLIM;
		boolean passing = t < Gear2Rig.END && fade >= 1.0F;
		Gear2Rig rig = Gear2Rig.compute(passing ? (float) t : Gear2Rig.END, slim);
		long it = Math.round(t);
		double amount = cfg.gear2Steam;
		// ---- caméra du joueur lui-même (1re personne)
		if (self) {
			float k = passing ? rig.k : 0;
			float tilt = fp ? (float) cfg.gear2CameraTilt * k * (1.0F - rig.headUp) : 0;
			GomuCamera.gear2(fp ? (float) cfg.gear2CameraDip * k : 0, tilt);
			if (passing && it == Gear2Rig.RELEASE && cfg.gear2CameraShake) {
				GomuCamera.shake(1.8F, 12);
			}
		}
		// ---- débit de vapeur (particules par tick)
		double rate;
		if (passing) {
			if (t < Gear2Rig.POSE) {
				rate = 0;
			} else if (t < Gear2Rig.PRESSURE) {
				rate = Mth.lerp((t - Gear2Rig.POSE) / (Gear2Rig.PRESSURE - Gear2Rig.POSE), 0.6, 3.2);
			} else if (t < Gear2Rig.RISE) {
				rate = 6.0;
			} else {
				rate = 4.0;
			}
		} else {
			rate = (4.2 + (p.isSprinting() ? 2.0 : 0)) * fade;
		}
		rate *= amount;
		// ---- poussière aux pieds pendant la mise en pose, et à chaque pompe
		if (passing && !fp && it >= 2 && it <= Gear2Rig.POSE) {
			for (Gear2Rig.Limb leg : new Gear2Rig.Limb[] {rig.rightLeg, rig.leftLeg}) {
				dust(level, p, world(p, leg.end), 1, 0.04);
			}
		}
		if (passing && !fp) {
			for (int pumpT : GomuAbilities.G2_PUMPS) {
				if (it == pumpT) {
					for (Gear2Rig.Limb leg : new Gear2Rig.Limb[] {rig.rightLeg, rig.leftLeg}) {
						dust(level, p, world(p, leg.end), 2, 0.05);
						Vec3 knee = world(p, leg.joint);
						add(level, ModParticles.GEAR2_STEAM, knee.add(rv(0.15)), rv(0.03).add(0, 0.04, 0));
					}
				}
			}
		}
		// ---- libération de la pression : onde au sol, anneau de poussière, grande bouffée
		if (passing && it == Gear2Rig.RELEASE) {
			Vec3 feet = p.position();
			if (!fp) {
				GomuFx.groundRing(feet.add(0, 0.06, 0), 0.4F, 5.2F, 11, 0.75F);
				GomuFx.groundRing(feet.add(0, 0.1, 0), 0.3F, 3.4F, 8, 0.5F);
				for (int i = 0; i < 28; i++) {
					double ang = i / 28.0 * Mth.TWO_PI + RNG.nextDouble() * 0.1;
					Vec3 out = new Vec3(Math.cos(ang), 0, Math.sin(ang));
					Vec3 at = feet.add(out.scale(0.4 + RNG.nextDouble() * 0.4)).add(0, 0.1, 0);
					dustAt(level, at, out.scale(0.18 + RNG.nextDouble() * 0.12).add(0, 0.06, 0));
				}
				for (int i = 0; i < (int) (34 * amount); i++) {
					Vec3 at = bodyPoint(p, rig);
					Vec3 out = at.subtract(p.position().add(0, 1.0, 0));
					out = new Vec3(out.x, 0, out.z).normalize();
					if (out.lengthSqr() < 1.0E-4) {
						out = rv(1.0).normalize();
					}
					add(level, ModParticles.GEAR2_BURST, at, out.scale(0.12 + RNG.nextDouble() * 0.16).add(0, 0.03 + RNG.nextDouble() * 0.05, 0));
				}
			} else {
				// 1re personne : la bouffée part tout autour, sur les bords de la vue
				fpPuffs(level, p, (int) (14 * cfg.gear2SteamFirstPerson * amount), true);
			}
		}
		// ---- vapeur continue
		if (fp) {
			fpSteam(level, p, passing, rig, rate * cfg.gear2SteamFirstPerson, cfg);
		} else if (rate > 0) {
			int n = count(p.getId(), rate);
			for (int i = 0; i < n; i++) {
				Vec3 at = bodyPoint(p, rig);
				Vec3 out = at.subtract(p.position().add(0, passing ? 0.6 : 1.1, 0));
				out = out.lengthSqr() < 1.0E-4 ? Vec3.ZERO : out.normalize();
				Vec3 v = out.scale(0.012 + RNG.nextDouble() * 0.02).add(0, 0.02 + RNG.nextDouble() * 0.025, 0).add(rv(0.012));
				add(level, ModParticles.GEAR2_STEAM, at, v);
			}
			// pendant une technique : un peu de vapeur sur les poings étirés
			Vec3[] fists = GomuFx.lastFists(p);
			if (fists != null && !passing) {
				for (Vec3 f : fists) {
					if (f != null && RNG.nextFloat() < 0.6F * fade * amount) {
						add(level, ModParticles.GEAR2_STEAM, f.add(rv(0.2)), rv(0.02).add(0, 0.03, 0));
					}
				}
			}
		}
		// ---- souffle de vapeur
		GearSteamSound snd = SOUNDS.get(p.getId());
		float vol;
		if (passing) {
			vol = t < Gear2Rig.POSE ? 0 : t < Gear2Rig.PRESSURE ? (float) Mth.lerp((t - Gear2Rig.POSE) / 16.0, 0.05, 0.3) : t < Gear2Rig.RISE ? 0.45F : 0.3F;
		} else {
			vol = 0.09F * fade;
		}
		if (snd == null && vol > 0.01F) {
			snd = new GearSteamSound(p);
			SOUNDS.put(p.getId(), snd);
			mc.getSoundManager().play(snd);
		}
		if (snd != null) {
			if (fade <= 0.02F) {
				snd.end();
			} else {
				snd.target(vol);
			}
		}
	}

	/** Les joueurs encore suivis ; les souffles des autres s'éteignent. */
	public static void retain(Set<Integer> ids) {
		Iterator<Map.Entry<Integer, GearSteamSound>> it = SOUNDS.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<Integer, GearSteamSound> en = it.next();
			if (!ids.contains(en.getKey())) {
				en.getValue().end();
				it.remove();
			} else if (en.getValue().isStopped()) {
				it.remove();
			}
		}
		CARRY.keySet().retainAll(ids);
	}

	public static void clear() {
		for (GearSteamSound s : SOUNDS.values()) {
			s.end();
		}
		SOUNDS.clear();
		CARRY.clear();
		GomuCamera.gear2(0, 0);
	}

	// ================================================================== points du corps

	/** Point du corps d'où sort la vapeur : surtout épaules, dos, avant-bras ; un peu le torse et le haut des bras. */
	static Vec3 bodyPoint(Player p, Gear2Rig r) {
		float x = RNG.nextFloat();
		Vector3f m;
		if (x < 0.26F) {
			// épaules (dessus)
			Gear2Rig.Limb arm = RNG.nextBoolean() ? r.rightArm : r.leftArm;
			m = Gear2Rig.along(arm, RNG.nextFloat() * 0.3F).add(0, -2.0F, 0);
		} else if (x < 0.58F) {
			// dos
			m = r.torso((RNG.nextFloat() - 0.5F) * 7.0F, 0.5F + RNG.nextFloat() * 7.0F, 2.3F);
		} else if (x < 0.8F) {
			// avant-bras
			m = Gear2Rig.along(RNG.nextBoolean() ? r.rightArm : r.leftArm, 1.2F + RNG.nextFloat() * 0.7F);
		} else if (x < 0.9F) {
			// torse
			m = r.torso((RNG.nextFloat() - 0.5F) * 6.0F, 1.0F + RNG.nextFloat() * 6.0F, -2.3F);
		} else {
			// haut des bras
			m = Gear2Rig.along(RNG.nextBoolean() ? r.rightArm : r.leftArm, 0.3F + RNG.nextFloat() * 0.6F);
		}
		return world(p, m).add(rv(0.08));
	}

	/** Point du modèle (pixels) -> monde, comme le dessin du joueur (tourné selon le corps). */
	public static Vec3 world(Player p, Vector3f m) {
		double th = Math.toRadians(180.0 - p.yBodyRot);
		double lx = -m.x / 16.0, ly = 1.501 - m.y / 16.0, lz = m.z / 16.0;
		double c = Math.cos(th), s = Math.sin(th);
		return p.position().add(lx * c + lz * s, ly, -lx * s + lz * c);
	}

	// ================================================================== 1re personne

	/**
	 * Vapeur vue par le joueur lui-même : petites volutes autour de l'avant-bras visible (Gear actif), ou montant des bords
	 * bas de l'écran pendant le passage. Elles s'écartent du centre : le viseur reste dégagé.
	 */
	private static void fpSteam(ClientLevel level, Player p, boolean passing, Gear2Rig rig, double rate, GomuConfig cfg) {
		int n = count(p.getId(), rate * 0.35);
		Vec3 eye = p.getEyePosition();
		Vec3 look = p.getLookAngle();
		Vec3 flat = new Vec3(look.x, 0, look.z).normalize();
		Vec3 right = new Vec3(-flat.z, 0, flat.x);
		for (int i = 0; i < n; i++) {
			Vec3 at, v;
			if (passing) {
				double side = RNG.nextBoolean() ? 1 : -1;
				at = eye.add(flat.scale(0.9)).add(right.scale(side * (0.55 + RNG.nextDouble() * 0.25))).add(0, -0.8, 0);
				v = right.scale(side * 0.012).add(0, 0.035, 0);
			} else {
				double side = p.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
				at = eye.add(look.scale(0.62)).add(right.scale(side * (0.4 + RNG.nextDouble() * 0.12))).add(0, -0.42 + RNG.nextDouble() * 0.12, 0);
				v = right.scale(side * 0.01).add(0, 0.022, 0);
			}
			add(level, ModParticles.GEAR2_WISP, at, v.add(rv(0.006)));
		}
	}

	/** Bouffées sur les bords de la vue (1re personne), qui s'éloignent du centre. */
	private static void fpPuffs(ClientLevel level, Player p, int n, boolean big) {
		Vec3 eye = p.getEyePosition();
		Vec3 look = p.getLookAngle();
		Vec3 flat = new Vec3(look.x, 0, look.z).normalize();
		Vec3 right = new Vec3(-flat.z, 0, flat.x);
		for (int i = 0; i < n; i++) {
			double side = i % 2 == 0 ? 1 : -1;
			Vec3 at = eye.add(flat.scale(1.0)).add(right.scale(side * (0.95 + RNG.nextDouble() * 0.4))).add(0, -0.7 + RNG.nextDouble() * 1.0, 0);
			add(level, big ? ModParticles.GEAR2_STEAM : ModParticles.GEAR2_WISP, at, right.scale(side * 0.05).add(0, 0.02, 0));
		}
	}

	// ================================================================== outils

	private static int count(int id, double rate) {
		float c = CARRY.getOrDefault(id, 0.0F) + (float) rate;
		int n = (int) c;
		CARRY.put(id, c - n);
		return n;
	}

	private static void add(ClientLevel level, ParticleOptions type, Vec3 at, Vec3 v) {
		level.addParticle(type, at.x, at.y, at.z, v.x, v.y, v.z);
	}

	private static Vec3 rv(double s) {
		return new Vec3((RNG.nextDouble() - 0.5) * s, (RNG.nextDouble() - 0.5) * s, (RNG.nextDouble() - 0.5) * s);
	}

	/** Poussière du sol (bloc sous le point). */
	private static void dust(ClientLevel level, Player p, Vec3 at, int n, double speed) {
		for (int i = 0; i < n; i++) {
			double ang = RNG.nextDouble() * Mth.TWO_PI;
			dustAt(level, at.add(Math.cos(ang) * 0.15, 0.05, Math.sin(ang) * 0.15), new Vec3(Math.cos(ang) * speed, 0.04 + RNG.nextDouble() * 0.04,
					Math.sin(ang) * speed));
		}
	}

	private static void dustAt(ClientLevel level, Vec3 at, Vec3 v) {
		BlockState st = level.getBlockState(BlockPos.containing(at.x, at.y - 0.2, at.z));
		if (st.isAir()) {
			return;
		}
		level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, st), at.x, at.y, at.z, v.x, v.y, v.z);
	}
}
