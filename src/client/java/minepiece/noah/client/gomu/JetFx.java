package minepiece.noah.client.gomu;

import java.util.List;
import java.util.Random;

import minepiece.noah.ability.gomu.GomuAbilities;
import minepiece.noah.ability.gomu.GomuConfig;
import minepiece.noah.ability.gomu.GomuFxPayload;
import minepiece.noah.client.gomu.arm.ElasticArm;
import minepiece.noah.client.gomu.arm.ElasticArmMesh;
import minepiece.noah.client.gomu.arm.ElasticArmRenderer;
import minepiece.noah.client.gomu.arm.ElasticArmState;
import minepiece.noah.particle.ModParticles;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Effets des techniques du Gear Second (chez chaque client, pour chaque joueur qu'il voit, lui compris), en plus des
 * traînées blanches de GomuFx et de la vapeur continue du corps (gear2/Gear2Fx) :
 *  - Jet Pistol : la vapeur s'épaissit autour du bras pendant l'anticipation, bouffée à l'épaule au départ du poing, vapeur
 *    le long du bras ; impact : « boom » (grand éclair, large onde blanche), jets d'air vers l'avant, éclats du bloc frappé,
 *    poussière et onde au sol ; petit recul et tremblement de la vue du lanceur ;
 *  - Jet Rafale : vapeur aux épaules, petit souffle à chaque coup (GomuFx.hit), vue tremblante mais dégagée ;
 *  - Jet Bazooka : vapeur sur les deux bras, grosse bouffée aux deux épaules au départ, impact énorme (deux ondes, souffle
 *    d'air en cône, poussière lourde, éclats) et forte secousse ;
 *  - Red Hawk : vapeur dense, le poing chauffe puis s'enflamme (flammes, lueur), traînée de feu orange et rouge (contraste
 *    avec la vapeur blanche), explosion de feu à l'impact (boule de feu, flammes, fumée sombre, étincelles, onde blanche).
 * 1re personne : pas de vapeur ni de flamme collée à la caméra ou au centre de l'écran (le viseur reste dégagé).
 */
final class JetFx {
	private static final Random RNG = new Random();
	/** Couleurs du feu : cœur, flamme, braise, fumée. */
	private static final int CORE = 0xFFF2B0, FIRE = 0xFF8A26, EMBER = 0xE0301A, SOOT = 0x2E2826;

	private JetFx() {}

	// ================================================================== chaque tick

	/**
	 * Un tick d'effets pour la technique s du joueur p (t : ticks depuis son début) ; arms : bras dessinés pour la caméra
	 * courante ; prev : poings principaux au tick précédent (ou null) ; eye : caméra (1re personne) ou yeux ; self : c'est le
	 * joueur de la caméra.
	 */
	static void tick(ClientLevel level, Player p, ElasticArmState s, float t, List<ElasticArm> arms, Vec3[] prev, Vec3 eye, boolean fp,
			boolean self) {
		if (arms.isEmpty() || s.endAt >= 0 && GomuFx.now(0) - s.endAt > 8) {
			return;
		}
		look = p.getViewVector(1.0F);
		double steam = GomuConfig.get().gear2Steam * (fp ? GomuConfig.get().gear2SteamFirstPerson : 1.0);
		int it = Math.round(t);
		boolean strike = GomuAbilities.strikeAction(s.action);
		int prep = strike ? s.tm().launch() : s.phase(0);
		float hit = strike ? s.hitTime() : 0;
		int hold = strike ? s.tm().impact() : 0;
		ElasticArm main = arms.get(0);
		switch (s.action) {
			case GomuAbilities.ACT_PISTOL -> {
				if (t < prep) {
					steamAlong(level, main, 2.5 * steam, fp, eye, 0.3);   // la vapeur s'épaissit autour du bras armé
				} else if (t < hit + hold) {
					steamPath(level, prev == null ? null : prev[0], main, 3.0 * steam, fp, eye);
				} else {
					steamAlong(level, main, 0.8 * steam, fp, eye, 0.5);
				}
				if (it == prep) {
					launchPuff(level, main, 5, fp, eye);
					if (self) {
						GomuCamera.shake(0.35F, 3);
					}
				}
			}
			case GomuAbilities.ACT_RED_HAWK -> redHawk(level, s, t, it, prep, hit, main, prev, eye, fp, self, steam);
			case GomuAbilities.ACT_GATLING -> {
				if (s.endAt < 0) {
					// vapeur aux épaules (1re personne : petites volutes aux coins bas de l'écran)
					for (ElasticArm a : arms) {
						if (a.alpha >= 0.999F && RNG.nextFloat() < (fp ? 0.35F : 1.0F) * steam) {
							Vec3 at = fp ? a.shoulder.add(ElasticArmRenderer.perpOf(a.hand.subtract(a.shoulder)).scale(0.05)) : a.shoulder;
							particle(level, fp ? ModParticles.GEAR2_WISP : ModParticles.GEAR2_STEAM, at.add(rv(0.15)), rv(0.03).add(0, 0.04, 0), fp, eye);
						}
					}
				}
			}
			case GomuAbilities.ACT_BAZOOKA -> {
				for (ElasticArm a : arms) {
					if (a.alpha < 0.999F) {
						continue;
					}
					if (t < prep) {
						steamAlong(level, a, 2.0 * steam, fp, eye, 0.2);
					} else if (t < hit + hold) {
						steamAlong(level, a, 2.0 * steam, fp, eye, 0.0);
					}
					if (it == prep) {
						launchPuff(level, a, 8, fp, eye);   // grosse bouffée de vapeur au départ des deux bras
					}
				}
				if (it == prep && self) {
					GomuCamera.shake(1.0F, 4);
				}
			}
			default -> {}
		}
	}

	/**
	 * Red Hawk : vapeur dense, étincelles sur le bras (il crépite pendant qu'il s'étire en arrière, puis en projette des
	 * gerbes en filant), poing qui chauffe puis s'enflamme, traînée de feu, poing qui refroidit au retour.
	 */
	private static void redHawk(ClientLevel level, ElasticArmState s, float t, int it, int prep, float hit, ElasticArm main, Vec3[] prev,
			Vec3 eye, boolean fp, boolean self, double steam) {
		float heat = Math.max(main.fire, main.glow * 0.7F);
		if (t < prep) {
			steamAlong(level, main, 4.5 * steam, fp, eye, 0.2);
		}
		// étincelles : dès que le bras s'étire en arrière (Haki et caoutchouc tendu qui frotte), de plus en plus pendant la
		// tension ; gerbes tout le long du bras pendant qu'il file vers la cible, rejetées vers l'arrière
		float sparkFrom = s.tm().pose() + s.tm().cock() * 0.3F;
		if (t >= sparkFrom && t < prep) {
			float k = Mth.clamp((t - sparkFrom) / Math.max(1.0F, prep - sparkFrom), 0.0F, 1.0F);
			armSparks(main, fp ? 0.8 + 1.2 * k : 2.0 + 4.0 * k, Vec3.ZERO, fp, eye);
		} else if (t >= prep && t < hit + s.tm().impact()) {
			Vec3 back = prev == null || prev[0] == null ? Vec3.ZERO : prev[0].subtract(main.hand).scale(0.06);
			if (back.length() > 0.35) {
				back = back.normalize().scale(0.35);
			}
			armSparks(main, fp ? 1.5 : 6.0, back, fp, eye);
		}
		// le poing s'enflamme (une fois, quand la chaleur passe la moitié)
		boolean ignite = it == prep + 1;
		if (ignite && t < hit + 1) {
			GomuFx.spr(GomuFx.FLASH, true, main.hand, Vec3.ZERO, 0.15F, fp ? 0.5F : 0.9F, 0xFFFFFF, FIRE, 4, 0.9F, 0);
			for (int i = 0; i < 6; i++) {
				flame(main.hand, rv(0.08).add(0, 0.04, 0), fp ? 0.1F : 0.18F, fp ? 0.22F : 0.4F, fp ? 4 : 6, fp, eye);
			}
			if (self) {
				GomuCamera.shake(0.5F, 4);
			}
		}
		if (heat > 0.12F) {
			// flammes et lueur autour du poing
			int n = (int) ((fp ? 2.0F : 4.0F) * heat + RNG.nextFloat());
			for (int i = 0; i < n; i++) {
				Vec3 at = main.hand.add(rv(fp ? 0.1 : 0.2));
				// vie courte : quand le poing part, ces flammes s'éteignent vite au lieu de rester sur place
				flame(at, rv(0.02).add(0, 0.03 + RNG.nextDouble() * 0.03, 0), (fp ? 0.07F : 0.15F) * heat, (fp ? 0.17F : 0.42F) * heat,
						fp ? 3 + RNG.nextInt(2) : 4 + RNG.nextInt(3), fp, eye);
			}
			if (!fp || main.hand.distanceTo(eye) > 0.45) {
				GomuFx.spr(GomuFx.GLOW, true, main.hand, Vec3.ZERO, 0.3F * heat, (fp ? 0.34F : 0.8F) * heat, CORE, FIRE, 3, 0.6F * heat, 0);
			}
			if (!fp && RNG.nextFloat() < heat) {
				level.addParticle(ParticleTypes.SMALL_FLAME, main.hand.x, main.hand.y, main.hand.z, rv(0.02).x, 0.02, rv(0.02).z);
			}
		}
		if (it == prep) {
			launchPuff(level, main, 6, fp, eye);
			GomuFx.spr(GomuFx.GLOW, true, main.hand, Vec3.ZERO, 0.4F, fp ? 0.6F : 1.2F, CORE, FIRE, 5, 0.9F, 0);
			if (self) {
				GomuCamera.shake(0.8F, 5);
			}
		}
		// traînée de feu : le long du trajet du poing pendant qu'il file (et un peu de vapeur blanche autour : contraste)
		Vec3 from = prev == null ? null : prev[0];
		if (t >= prep && t < hit + s.tm().impact() + 1 && from != null) {
			Vec3 d = main.hand.subtract(from);
			double len = d.length();
			if (len > 0.3) {
				Vec3 dn = d.scale(1.0 / len);
				int n = Math.min(40, (int) (len / 0.3) + 2);
				for (int i = 0; i < n; i++) {
					Vec3 at = from.add(d.scale(RNG.nextDouble())).add(rv(0.22));
					if (at.subtract(main.shoulder).dot(dn) < 0.4) {
						continue;   // pas de feu derrière l'épaule (le poing armé partait de là) : la traînée commence devant le joueur
					}
					// 1re personne : rien à moins de 2,2 blocs de la caméra, et plus petit jusqu'à 5 blocs (sinon l'écran se couvre de feu)
					float k = fp ? (float) Mth.clamp((at.distanceTo(eye) - 2.2) / 2.8, 0.0, 1.0) : 1.0F;
					if (k <= 0.0F) {
						continue;
					}
					k = 0.35F + 0.65F * k;
					flame(at, dn.scale(-0.03).add(0, 0.035, 0).add(rv(0.02)), 0.2F * k, 0.55F * k, 8 + RNG.nextInt(6), fp, eye);
					if (RNG.nextFloat() < 0.4F) {
						GomuFx.spr(GomuFx.GLOW, true, at, rv(0.02).add(0, 0.02, 0), 0.35F * k, 0.15F, FIRE, EMBER, 7 + RNG.nextInt(5), 0.7F, 0);
					}
					if (!fp && RNG.nextFloat() < 0.1F) {
						// un peu de fumée claire et fine derrière le feu (pas de boules sombres qui flottent)
						GomuFx.spr(GomuFx.SMOKE, false, at, new Vec3(0, 0.03, 0).add(rv(0.02)), 0.15F, 0.5F, 0x9A928C, 0x6E6662, 14 + RNG.nextInt(8),
								0.3F, -0.001F);
					}
				}
				// traînées orange (feu) en plus des traînées blanches de vitesse
				for (int i = 0; i < 3; i++) {
					Vec3 off = ElasticArmRenderer.perpOf(dn).scale(0.08 + RNG.nextDouble() * 0.25);
					off = GomuFx.rotateAround(off, dn, RNG.nextDouble() * Mth.TWO_PI);
					Vec3 b = main.hand.subtract(dn.scale(0.2)).add(off);
					Vec3 a = b.subtract(dn.scale(Math.min(len * 1.2, 1.2 + RNG.nextDouble() * 3.0)));
					if (!fp || a.distanceTo(eye) > 1.4 && b.distanceTo(eye) > 1.4) {
						GomuFx.streak(a, b, dn.scale(0.06), 0.09F, 5 + RNG.nextInt(2), 0.95F, i == 0 ? CORE : FIRE);
					}
				}
				steamPath(level, from, main, 1.5 * steam, fp, eye);
			}
		}
	}

	// ================================================================== impacts

	/** Impact réel (point exact du serveur) d'une technique du Gear Second. */
	static void impact(ClientLevel level, ElasticArmState s, Vec3 at, Vec3 dir, int kind, boolean self) {
		switch (s.action) {
			case GomuAbilities.ACT_RED_HAWK -> fireExplosion(level, at, dir, kind, self);
			case GomuAbilities.ACT_BAZOOKA -> bazooka(level, at, dir, kind, self);
			default -> pistol(level, at, dir, kind, self);
		}
	}

	/** Jet Pistol : « boom » sec, onde blanche large, jets d'air vers l'avant, éclats et poussière. */
	private static void pistol(ClientLevel level, Vec3 at, Vec3 dir, int kind, boolean self) {
		boolean air = kind == GomuFxPayload.IMPACT_AIR;
		GomuFx.shockwave(at, dir, air ? 0.9F : 1.5F, kind, true);
		if (!air) {
			GomuFx.spr(GomuFx.FLASH, true, at, Vec3.ZERO, 0.6F, 2.4F, 0xFFFFFF, 0xF0F0F0, 4, 1.0F, 0);
			GomuFx.spr(GomuFx.RING, false, at.add(dir.scale(0.3)), Vec3.ZERO, 0.4F, 4.2F, 0xFFFFFF, 0xFFFFFF, 11, 0.7F, 0, dir);
			airJets(at, dir, 8, 1.5, 3.0, 0.35);
			debris(level, at, dir, kind, 14);
			groundShock(level, at, 2.6F, 10);
		}
		if (self) {
			GomuCamera.shake(air ? 0.7F : 1.3F, 7);
			GomuCamera.kick(air ? 0.6F : 2.2F);
		}
	}

	/** Jet Bazooka : double onde énorme, souffle d'air en cône, poussière lourde, éclats, forte secousse. */
	private static void bazooka(ClientLevel level, Vec3 at, Vec3 dir, int kind, boolean self) {
		boolean air = kind == GomuFxPayload.IMPACT_AIR;
		GomuFx.shockwave(at, dir, 3.0F, kind, true);
		GomuFx.shockwave(at.add(dir.scale(0.8)), dir, 2.0F, kind, false);
		GomuFx.spr(GomuFx.RING, false, at.add(dir.scale(0.4)), Vec3.ZERO, 0.6F, 6.5F, 0xFFFFFF, 0xF4F4F4, 13, 0.6F, 0, dir);
		airJets(at, dir, 16, 2.0, 5.0, 0.6);
		Vec3 r = ElasticArmRenderer.perpOf(dir);
		Vec3 u = r.cross(dir).normalize();
		for (int i = 0; i < 26; i++) {
			double ang = RNG.nextDouble() * Mth.TWO_PI;
			Vec3 out = r.scale(Math.cos(ang)).add(u.scale(Math.sin(ang) * 0.45));
			GomuFx.spr(GomuFx.SMOKE, false, at.add(out.scale(0.5)), out.scale(0.24 + RNG.nextDouble() * 0.16).add(dir.scale(0.12)),
					0.5F, 1.8F, 0xD6D0C6, 0xEEEAE4, 18 + RNG.nextInt(12), 0.6F, 0.0F);
		}
		if (!air) {
			debris(level, at, dir, kind, 30);
		}
		groundShock(level, at, 4.5F, 24);
		if (self) {
			GomuCamera.shake(3.2F, 14);
			GomuCamera.kick(air ? 1.4F : 3.4F);
		}
	}

	/** Red Hawk : explosion de feu (boule de feu, flammes, fumée sombre, étincelles) cernée d'une onde blanche. */
	private static void fireExplosion(ClientLevel level, Vec3 at, Vec3 dir, int kind, boolean self) {
		boolean air = kind == GomuFxPayload.IMPACT_AIR;
		float k = air ? 0.55F : 1.0F;
		GomuFx.spr(GomuFx.GLOW, true, at, Vec3.ZERO, 0.6F * k, 3.4F * k, CORE, FIRE, 9, 1.0F, 0);
		GomuFx.spr(GomuFx.FLASH, true, at, Vec3.ZERO, 0.5F * k, 3.0F * k, 0xFFFFFF, 0xFFB050, 4, 1.0F, 0);
		GomuFx.shockwave(at, dir, 1.8F * k, kind, true);   // onde blanche : contraste avec le feu
		GomuFx.spr(GomuFx.RING, true, at, Vec3.ZERO, 0.4F, 4.0F * k, 0xFFC070, EMBER, 9, 0.9F, 0, dir);
		int flames = (int) (30 * k);
		for (int i = 0; i < flames; i++) {
			Vec3 out = rv(1.0).normalize();
			flame(at.add(out.scale(0.3)), out.scale(0.1 + RNG.nextDouble() * 0.16).add(0, 0.04, 0), 0.35F, 0.95F, 10 + RNG.nextInt(8), false, null);
		}
		for (int i = 0; i < (int) (12 * k); i++) {
			Vec3 out = rv(1.0).normalize();
			GomuFx.spr(GomuFx.GLOW, true, at.add(out.scale(0.4)), out.scale(0.12).add(0, 0.05, 0), 0.6F, 0.2F, 0xFFC060, EMBER, 10 + RNG.nextInt(6),
					0.8F, -0.002F);
		}
		for (int i = 0; i < (int) (10 * k); i++) {
			Vec3 out = rv(1.0).normalize();
			GomuFx.spr(GomuFx.SMOKE, false, at.add(out.scale(0.5)), out.scale(0.07).add(0, 0.045 + RNG.nextDouble() * 0.04, 0), 0.45F, 1.6F, 0x5A5450,
					SOOT, 24 + RNG.nextInt(12), 0.5F, 0.0F);
		}
		// étincelles
		for (int i = 0; i < (int) (18 * k); i++) {
			Vec3 out = rv(1.0).normalize();
			Vec3 a0 = at.add(out.scale(0.3 + RNG.nextDouble() * 0.4));
			GomuFx.streak(a0, a0.add(out.scale(0.4 + RNG.nextDouble() * 0.5)), out.scale(0.35), 0.035F, 4 + RNG.nextInt(3), 1.0F, 0xFFC050);
		}
		for (int i = 0; i < (int) (8 * k); i++) {
			level.addParticle(ParticleTypes.FLAME, at.x, at.y, at.z, rv(0.25).x, 0.05 + RNG.nextDouble() * 0.1, rv(0.25).z);
		}
		if (!air) {
			debris(level, at, dir, kind, 12);
			groundShock(level, at, 3.0F, 12);
		}
		if (self) {
			GomuCamera.shake(air ? 1.2F : 2.6F, 12);
			GomuCamera.kick(air ? 0.8F : 3.0F);
		}
	}

	/** Jet Rafale : à chaque coup, un petit souffle et quelques lignes en plus (GomuFx.hit fait l'éclair et l'anneau). */
	static void rafaleHit(Vec3 at, Vec3 dir) {
		for (int i = 0; i < 2; i++) {
			GomuFx.spr(GomuFx.SMOKE, false, at.add(rv(0.3)), rv(0.08).add(dir.scale(0.05)), 0.15F, 0.55F, 0xE8E4DE, 0xF4F2EE, 8 + RNG.nextInt(4),
					0.45F, 0);
		}
		airJets(at, dir, 2, 0.6, 1.4, 0.3);
	}

	// ================================================================== outils

	/** Jets d'air qui continuent le coup vers l'avant après l'impact (cône de demi-angle spread). */
	private static void airJets(Vec3 at, Vec3 dir, int n, double min, double max, double spread) {
		Vec3 r = ElasticArmRenderer.perpOf(dir);
		for (int i = 0; i < n; i++) {
			Vec3 off = GomuFx.rotateAround(r, dir, RNG.nextDouble() * Mth.TWO_PI).scale(RNG.nextDouble() * spread);
			Vec3 d = dir.add(off).normalize();
			Vec3 a = at.add(d.scale(0.2 + RNG.nextDouble() * 0.3));
			GomuFx.streak(a, a.add(d.scale(min + RNG.nextDouble() * (max - min))), d.scale(0.3), 0.04F + RNG.nextFloat() * 0.02F, 4 + RNG.nextInt(2),
					0.9F);
		}
	}

	/** Éclats du bloc frappé (renvoyés vers le lanceur) et petites bouffées de poussière. */
	private static void debris(ClientLevel level, Vec3 at, Vec3 dir, int kind, int n) {
		BlockState st = kind == GomuFxPayload.IMPACT_BLOCK ? level.getBlockState(BlockPos.containing(at.add(dir.scale(0.15)))) : null;
		if (st != null && !st.isAir()) {
			BlockParticleOption o = new BlockParticleOption(ParticleTypes.BLOCK, st);
			for (int i = 0; i < n; i++) {
				Vec3 v = dir.scale(-(0.15 + RNG.nextDouble() * 0.25)).add(rv(0.4)).add(0, 0.12, 0);
				level.addParticle(o, at.x, at.y, at.z, v.x, v.y, v.z);
			}
			for (int i = 0; i < n / 3; i++) {
				GomuFx.spr(GomuFx.SMOKE, false, at.add(rv(0.3)), dir.scale(-0.08).add(rv(0.08)), 0.25F, 1.0F, 0xCCC5B8, 0xE4E0D8, 16 + RNG.nextInt(8),
						0.6F, 0);
			}
		}
	}

	/** Le choc atteint le sol (s'il est à moins de 2,5 blocs sous l'impact) : onde au ras du sol et éclats projetés. */
	private static void groundShock(ClientLevel level, Vec3 at, float size, int n) {
		BlockHitResult g = level.clip(new ClipContext(at.add(0, 0.2, 0), at.add(0, -2.5, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
				net.minecraft.world.phys.shapes.CollisionContext.empty()));
		if (g.getType() != HitResult.Type.BLOCK) {
			return;
		}
		Vec3 floor = g.getLocation();
		GomuFx.groundRing(floor.add(0, 0.06, 0), 0.3F, size, 9 + (int) size, 0.6F);
		BlockState st = level.getBlockState(g.getBlockPos());
		BlockParticleOption o = st.isAir() ? null : new BlockParticleOption(ParticleTypes.BLOCK, st);
		for (int i = 0; i < n; i++) {
			double ang = i / (double) n * Mth.TWO_PI + RNG.nextDouble() * 0.3;
			Vec3 out = new Vec3(Math.cos(ang), 0, Math.sin(ang));
			Vec3 p = floor.add(out.scale(0.3 + RNG.nextDouble() * 0.5)).add(0, 0.1, 0);
			if (o != null) {
				Vec3 v = out.scale(0.2 + RNG.nextDouble() * 0.15).add(0, 0.12 + RNG.nextDouble() * 0.1, 0);
				level.addParticle(o, p.x, p.y, p.z, v.x, v.y, v.z);
			}
			if (i % 2 == 0) {
				GomuFx.spr(GomuFx.SMOKE, false, p, out.scale(0.12 + RNG.nextDouble() * 0.08).add(0, 0.02, 0), 0.3F, 1.2F, 0xD2CBBF, 0xEAE6DF,
						18 + RNG.nextInt(10), 0.55F, -0.001F);
			}
		}
	}

	/** Langue de flamme (orange -> rouge) avec un cœur jaune-blanc plus petit ; jamais collée à la caméra. */
	private static void flame(Vec3 at, Vec3 v, float s0, float s1, int life, boolean fp, Vec3 eye) {
		if (fp && eye != null && at.distanceTo(eye) < 0.45) {
			return;
		}
		GomuFx.spr(GomuFx.FLAME, true, at, v, s0, s1 * 0.6F, FIRE, EMBER, life, 0.85F, 0.0F);
		GomuFx.spr(GomuFx.FLAME, true, at.add(0, -0.02, 0), v, s0 * 0.55F, s1 * 0.3F, CORE, FIRE, Math.max(3, life - 3), 0.9F, 0.0F);
	}

	/** Vapeur le long d'un bras (de la fraction from du bras jusqu'au poing), rate particules par tick. */
	/**
	 * Gerbes d'étincelles qui jaillissent de la peau du bras (rate : nombre moyen de gerbes par tick), plus serrées vers l'avant-bras et le
	 * poing (Haki, chaleur) : petits traits blancs, jaunes et orange qui filent hors du bras (plus drift), et quelques
	 * braises qui retombent.
	 */
	private static void armSparks(ElasticArm a, double rate, Vec3 drift, boolean fp, Vec3 eye) {
		int n = count(rate);
		if (n <= 0 || a.alpha < 0.999F) {
			return;
		}
		// ligne centrale du bras (épaule -> poignet, courbe comprise), puis le poing
		Vec3[] c = ElasticArmMesh.centerline(a);
		Vec3[] line = java.util.Arrays.copyOf(c, c.length + 1);
		line[c.length] = a.hand;
		double[] len = new double[line.length];
		for (int i = 1; i < line.length; i++) {
			len[i] = len[i - 1] + line[i].distanceTo(line[i - 1]);
		}
		double total = len[line.length - 1];
		if (total < 1.0E-3) {
			return;
		}
		for (int i = 0; i < n; i++) {
			double at = (1.0 - 0.9 * RNG.nextDouble() * RNG.nextDouble()) * total;
			int j = 1;
			while (j < line.length - 1 && len[j] < at) {
				j++;
			}
			double seg = len[j] - len[j - 1];
			Vec3 axis = line[j].subtract(line[j - 1]);
			Vec3 p = line[j - 1].add(axis.scale(seg < 1.0E-6 ? 0 : (at - len[j - 1]) / seg));
			axis = axis.lengthSqr() < 1.0E-8 ? new Vec3(0, 1, 0) : axis.normalize();
			Vec3 out = GomuFx.rotateAround(ElasticArmRenderer.perpOf(axis), axis, RNG.nextDouble() * Mth.TWO_PI);
			Vec3 skin = p.add(out.scale(0.12 * a.width));
			if (fp && eye != null && skin.distanceTo(eye) < 0.3) {
				continue;
			}
			// une gerbe : petit éclair sur la peau, puis 3 à 6 étincelles qui en partent en éventail
			GomuFx.spr(GomuFx.GLOW, true, skin, Vec3.ZERO, fp ? 0.08F : 0.24F, fp ? 0.02F : 0.05F, 0xFFF4C0, FIRE, 2 + RNG.nextInt(2), 1.0F, 0);
			int m = 3 + RNG.nextInt(4);
			for (int k = 0; k < m; k++) {
				Vec3 dir = out.add(rv(1.2)).add(0, 0.3, 0).normalize();
				Vec3 v = dir.scale(0.14 + RNG.nextDouble() * 0.22).add(drift);
				double l = fp ? 0.05 + RNG.nextDouble() * 0.07 : 0.18 + RNG.nextDouble() * 0.3;
				float pick = RNG.nextFloat();
				int color = pick < 0.4F ? 0xFFF8D8 : pick < 0.75F ? 0xFFC040 : 0xFF7A1E;
				GomuFx.spark(skin, skin.add(v.normalize().scale(l)), v, fp ? 0.012F : 0.042F, 3 + RNG.nextInt(3), 1.0F, color);
				if (RNG.nextFloat() < 0.3F) {
					// braise qui retombe
					GomuFx.spr(GomuFx.GLOW, true, skin.add(v.normalize().scale(l)), v.scale(0.5), fp ? 0.035F : 0.1F, 0.02F, 0xFFE6A0, FIRE,
							6 + RNG.nextInt(6), 1.0F, -0.02F);
				}
			}
		}
	}

	private static void steamAlong(ClientLevel level, ElasticArm a, double rate, boolean fp, Vec3 eye, double from) {
		int n = count(rate);
		Vec3 d = a.hand.subtract(a.shoulder);
		for (int i = 0; i < n; i++) {
			double u = from + RNG.nextDouble() * (1.0 - from);
			Vec3 at = a.shoulder.add(d.scale(u)).add(rv(fp ? 0.08 : 0.18));
			particle(level, fp ? ModParticles.GEAR2_WISP : ModParticles.GEAR2_STEAM, at, rv(0.02).add(0, 0.03, 0), fp, eye);
		}
	}

	/** Vapeur laissée sur le trajet du poing depuis le tick précédent (le bras file dans la vapeur). */
	private static void steamPath(ClientLevel level, Vec3 prev, ElasticArm a, double rate, boolean fp, Vec3 eye) {
		if (prev == null) {
			steamAlong(level, a, rate, fp, eye, 0.3);
			return;
		}
		int n = count(rate);
		Vec3 d = a.hand.subtract(prev);
		for (int i = 0; i < n; i++) {
			Vec3 at = prev.add(d.scale(RNG.nextDouble())).add(rv(0.25));
			particle(level, fp ? ModParticles.GEAR2_WISP : ModParticles.GEAR2_STEAM, at, rv(0.02).add(0, 0.025, 0), fp, eye);
		}
	}

	/** Bouffée de vapeur à l'épaule quand le bras part (1re personne : petites volutes au bord bas de l'écran). */
	private static void launchPuff(ClientLevel level, ElasticArm a, int n, boolean fp, Vec3 eye) {
		Vec3 back = ElasticArmRenderer.norm(a.shoulder.subtract(a.hand), new Vec3(0, 1, 0));
		for (int i = 0; i < (fp ? Math.max(2, n / 2) : n); i++) {
			Vec3 at = a.shoulder.add(rv(fp ? 0.12 : 0.3));
			Vec3 v = back.scale(0.06 + RNG.nextDouble() * 0.06).add(rv(0.06)).add(0, 0.04, 0);
			particle(level, fp ? ModParticles.GEAR2_WISP : ModParticles.GEAR2_BURST, at, v, fp, eye);
		}
	}

	/** Particule de vapeur ; à la 1re personne, jamais près de la caméra ni au centre de l'écran. */
	private static void particle(ClientLevel level, ParticleOptions o, Vec3 at, Vec3 v, boolean fp, Vec3 eye) {
		if (fp && eye != null) {
			Vec3 d = at.subtract(eye);
			double len = d.length();
			if (len < 0.5) {
				return;
			}
			if (look != null && d.dot(look) / len > 0.97) {
				return;   // presque au centre de l'écran : le viseur reste dégagé
			}
		}
		level.addParticle(o, at.x, at.y, at.z, v.x, v.y, v.z);
	}

	private static float carry;
	/** Regard du joueur dont on dessine les effets (1re personne : centre de l'écran). */
	private static Vec3 look;

	private static int count(double rate) {
		carry += (float) rate;
		int n = (int) carry;
		carry -= n;
		return n;
	}

	private static Vec3 rv(double s) {
		return new Vec3((RNG.nextDouble() - 0.5) * s, (RNG.nextDouble() - 0.5) * s, (RNG.nextDouble() - 0.5) * s);
	}
}
