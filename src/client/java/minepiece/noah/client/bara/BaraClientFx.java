package minepiece.noah.client.bara;

import java.util.HashMap;
import java.util.Map;

import minepiece.noah.ability.bara.BaraState;
import minepiece.noah.client.WadoShake;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Effets du Bara Bara no Mi, côté client, pour tous les joueurs visibles (multijoueur compris). Chaque tick, pour chaque
 * joueur dont le corps est morcelé :
 *  - les moments clés de la technique déclenchent les effets ponctuels de BaraFx (séparation, impact du Poing fusée,
 *    gerbe de confettis du Festival, rassemblement, lame qui passe dans le corps...) ;
 *  - quelques particules complètent le rendu (poussière soulevée au sol, étincelles).
 * Les positions viennent de la même animation que le modèle (BaraAnim) : les effets suivent exactement les vrais membres.
 * Rien n'est créé côté serveur : aucune entité, aucun coût réseau.
 */
public final class BaraClientFx {
	private static final DustParticleOptions RED = new DustParticleOptions(0xD8301E, 0.5F);
	private static final DustParticleOptions ORANGE = new DustParticleOptions(0xFF8A2A, 0.45F);

	/** Dernier tick traité par joueur (id -> {début de la technique, action, t}) : chaque moment clé ne joue qu'une fois. */
	private static final Map<Integer, long[]> LAST = new HashMap<>();
	/** Corps morcelé : créatures déjà percutées (id -> temps), pour ne jouer l'impact qu'une fois. */
	private static final Map<Integer, Long> RAMMED = new HashMap<>();

	private BaraClientFx() {}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			ClientLevel level = mc.level;
			if (level == null || mc.player == null) {
				LAST.clear();
				return;
			}
			if (mc.isPaused()) return;
			BaraFx.tick(mc);
			if (RAMMED.size() > 64) RAMMED.clear();
			for (Player p : level.players()) {
				BaraState s = p.getAttached(ModAttachments.BARA);
				BaraFx.history(p, s);
				if (s == null) {
					LAST.remove(p.getId());
					continue;
				}
				if (p.distanceToSqr(mc.player) > 96 * 96) continue;
				long[] last = LAST.get(p.getId());
				int t = (int) (level.getGameTime() - s.start());
				int from;
				if (last == null || last[0] != s.start() || last[1] != s.action()) {
					from = Math.max(0, t - 3);   // nouvelle technique (ou reprise du Corps morcelé) : pas de rattrapage des vieux moments
				} else {
					from = (int) last[2] + 1;
				}
				for (int k = Math.max(0, from); k <= t; k++) {
					moment(level, p, s, k, p == mc.player);
				}
				LAST.put(p.getId(), new long[] {s.start(), s.action(), t});
				tick(level, p, s, t);
			}
			// Baggy le Clown (PNJ) : mêmes techniques et mêmes effets, sur son modèle à lui
			for (minepiece.noah.boss.buggy.BuggyEntity b : level.getEntitiesOfClass(minepiece.noah.boss.buggy.BuggyEntity.class, mc.player.getBoundingBox().inflate(96.0))) {
				BaraState s = b.getAttached(ModAttachments.BARA);
				if (s == null) {
					LAST.remove(b.getId());
					continue;
				}
				long[] last = LAST.get(b.getId());
				int t = (int) (level.getGameTime() - s.start());
				int from = last == null || last[0] != s.start() || last[1] != s.action() ? Math.max(0, t - 3) : (int) last[2] + 1;
				for (int k = Math.max(0, from); k <= t; k++) {
					moment(level, b, s, k, false);
				}
				LAST.put(b.getId(), new long[] {s.start(), s.action(), t});
				tick(level, b, s, t);
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(BaraFx::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			BaraFx.clear();
			LAST.clear();
		});
	}

	/** Pixels de modèle par bloc : joueur, ou Baggy (dessiné à son échelle). */
	private static float px(LivingEntity p) {
		return p instanceof minepiece.noah.boss.buggy.BuggyEntity ? 16.0F / minepiece.noah.boss.buggy.BuggyEntity.SCALE : BaraAnim.PX;
	}

	private static Vec3 world(LivingEntity p, Vec3 model) {
		return p.position().add(BaraAnim.toWorld(model, p.yBodyRot, px(p)));
	}

	private static BaraAnim.Pose pose(LivingEntity p, BaraState s, float t) {
		BaraAnim.View v = BaraAnim.view(p, s, 0.0F, p.yBodyRot, px(p));
		return BaraAnim.compute(v.at(t, v.age()));
	}

	/** Moments clés (une seule fois chacun). */
	private static void moment(ClientLevel level, LivingEntity p, BaraState s, int t, boolean self) {
		double now = s.start() + t;
		Vec3 chest = p.position().add(0, 1.15, 0);
		switch (s.action()) {
			case BaraState.ROCKET -> {
				if (t == 2) {
					// le bras se détache : la coupure éclot à l'épaule
					BaraAnim.Pose pose = pose(p, s, 3);
					BaraFx.pop(world(p, BaraAnim.cutOnBody(pose, BaraAnim.RARM)), now, 0.55F);
				}
				if (t == BaraState.ROCKET_LAUNCH) {
					Vec3 dir = Vec3.directionFromRotation(s.pitch(), s.yaw());
					BaraAnim.Pose pose = pose(p, s, t);
					Vec3 f = world(p, BaraAnim.tip(pose, BaraAnim.RARM));
					// 1re personne : l'onde serait collée à la caméra
					if (!firstPerson(p)) BaraFx.wave(f, dir, now, 6, 0.15F, 0.9F, BaraFx.CREAM);
				}
				if (t == BaraState.ROCKET_REACH) {
					Vec3 dir = Vec3.directionFromRotation(s.pitch(), s.yaw());
					BaraAnim.Pose pose = pose(p, s, t);
					Vec3 f = world(p, BaraAnim.tip(pose, BaraAnim.RARM));
					BaraFx.flash(f, now, 3.0F);
					BaraFx.wave(f, dir, now, 9, 0.3F, 3.0F, BaraFx.CREAM);
					BaraFx.wave(f, dir, now + 1, 10, 0.2F, 1.7F, BaraFx.ORANGE);
					for (int i = 0; i < 10; i++) {
						Vec3 v = dir.scale(-0.25).add(level.getRandom().nextGaussian() * 0.25, level.getRandom().nextGaussian() * 0.25 + 0.1,
								level.getRandom().nextGaussian() * 0.25);
						level.addParticle(ParticleTypes.CRIT, f.x, f.y, f.z, v.x, v.y, v.z);
					}
					if (self) WadoShake.start(5, 2);
				}
				if (t == BaraState.ROCKET_LENGTH - 2) BaraFx.flash(world(p, BaraAnim.cutOnBody(pose(p, s, t), BaraAnim.RARM)), now, 0.7F);
			}
			case BaraState.FESTIVAL -> {
				if (t == 4) {
					BaraFx.wave(chest, null, now, 8, 0.4F, 2.0F, BaraFx.ORANGE);
					BaraFx.flash(chest, now, 1.2F);
				}
				// 1re personne : les confettis partent au-dessus de la tête (pas collés à la caméra) et retombent autour
				Vec3 top = firstPerson(p) ? chest.add(0, 2.4, 0) : chest;
				if (t == 8) BaraFx.confetti(top.add(0, 0.6, 0), 50, 0.4, 0.3);
				if (t == BaraState.FESTIVAL_ALL) {
					// tout le corps s'envole : grande gerbe de confettis, onde au sol
					BaraFx.confetti(top.add(0, 0.8, 0), 110, 0.55, 0.42);
					BaraFx.flash(chest, now, 1.8F);
					BaraFx.wave(p.position().add(0, 0.1, 0), new Vec3(0, 1, 0), now, 12, 0.5F, 5.0F, BaraFx.ORANGE);
				}
				if (t > 10 && t < BaraState.FESTIVAL_END && t % 6 == 0) BaraFx.confetti(top.add(0, 1.4, 0), 8, 0.2, 0.25);
				if (t == BaraState.FESTIVAL_LENGTH - 4) BaraFx.flash(chest, now, 0.9F);
			}
			case BaraState.SCATTER -> {
				if (t == 3) {
					BaraAnim.Pose pose = pose(p, s, 10);
					for (int part : new int[] {BaraAnim.HEAD, BaraAnim.RARM, BaraAnim.LARM, BaraAnim.RLEG}) {
						BaraFx.pop(world(p, BaraAnim.cutOnBody(pose, part)), now + (part % 3), 0.45F);
					}
					BaraFx.wave(chest, null, now, 8, 0.3F, 1.6F, BaraFx.ORANGE);
				}
			}
			case BaraState.TORNADO -> {
				if (t == 6) {
					BaraFx.flash(chest, now, 1.4F);
					BaraFx.confetti(firstPerson(p) ? chest.add(0, 2.4, 0) : chest, 40, 0.5, 0.45);
				}
				if (t > 15 && t < 100 && t % 10 == 0) {
					BaraFx.wave(p.position().add(0, 0.1, 0), new Vec3(0, 1, 0), now, 12, 0.6F, 4.5F, BaraFx.ORANGE);
				}
				if (t == 105) {
					BaraFx.flash(chest, now, 2.0F);
					BaraFx.wave(p.position().add(0, 0.3, 0), new Vec3(0, 1, 0), now, 12, 0.6F, 6.5F, BaraFx.CREAM);
				}
			}
			case BaraState.REASSEMBLE -> {
				if (t == 0) BaraFx.wave(chest, null, now, 8, 1.8F, 0.3F, BaraFx.ORANGE);   // les morceaux convergent
				if (t == BaraState.REASSEMBLE_LENGTH - 3) {
					BaraFx.flash(chest, now, 1.3F);
					BaraFx.pop(chest, now, 0.5F);
				}
			}
			case BaraState.SPLIT -> {
				if (t == 0) {
					// la lame passe entre les morceaux : trait blanc en diagonale à travers le corps
					double a = Math.toRadians(p.yBodyRot);
					Vec3 side = new Vec3(Math.cos(a), 0, Math.sin(a));
					Vec3 c = p.position().add(0, 1.1, 0);
					BaraFx.streak(c.add(side.scale(-1.1)).add(0, 0.7, 0), c.add(side.scale(1.1)).add(0, -0.6, 0), now, 7, 0.34F, BaraFx.ORANGE);
				}
				if (t == 2) {
					BaraAnim.Pose pose = pose(p, s, 5);
					for (int part : new int[] {BaraAnim.HEAD, BaraAnim.RARM, BaraAnim.LARM}) {
						BaraFx.pop(world(p, BaraAnim.cutOnBody(pose, part)), now, 0.42F);
					}
				}
			}
			default -> {}
		}
	}

	/** Particules continues. */
	private static void tick(ClientLevel level, LivingEntity p, BaraState s, int t) {
		var rnd = level.getRandom();
		Vec3 feet = p.position();
		BaraAnim.Pose pose = pose(p, s, t);
		switch (s.action()) {
			case BaraState.FESTIVAL -> {
				// petits éclats d'herbe ou de terre soulevés sous les morceaux qui frôlent le sol
				if (t > 8 && t < BaraState.FESTIVAL_END && t % 3 == 0) {
					for (int part : new int[] {BaraAnim.RLEG, BaraAnim.LLEG}) {
						Vec3 w = world(p, BaraAnim.tip(pose, part));
						if (w.y - feet.y < 1.0) debris(level, new Vec3(w.x, feet.y + 0.05, w.z), 0.0, 0.12, 0.0);
					}
				}
			}
			case BaraState.SCATTER -> {
				if (rnd.nextInt(3) == 0) {
					// petites braises rouges et orangées aux coupures
					int part = new int[] {BaraAnim.HEAD, BaraAnim.RARM, BaraAnim.LARM, BaraAnim.RLEG}[rnd.nextInt(4)];
					Vec3 j = world(p, BaraAnim.cutOnBody(pose, part));
					level.addParticle(rnd.nextBoolean() ? RED : ORANGE, j.x, j.y, j.z, 0, 0.01, 0);
				}
				// percussion : le haut du corps lancé à pleine vitesse sur une créature (même seuil que le serveur par défaut)
				Vec3 move = p.position().subtract(p.xo, p.yo, p.zo);
				if (t > 4 && move.length() >= 0.45) {
					long now = level.getGameTime();
					for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().expandTowards(move).inflate(0.45),
							e -> e != p && e.isAlive() && !e.isSpectator())) {
						Long last = RAMMED.get(e.getId());
						if (last != null && now - last < 15) continue;
						RAMMED.put(e.getId(), now);
						Vec3 at = e.position().add(0, e.getBbHeight() * 0.6, 0);
						BaraFx.flash(at, now, 1.8F);
						BaraFx.wave(at, move, now, 9, 0.3F, 2.0F, BaraFx.CREAM);
						if (p == net.minecraft.client.Minecraft.getInstance().player) WadoShake.start(4, 2);
					}
				}
			}
			case BaraState.TORNADO -> {
				// débris arrachés au sol par le tourbillon : ils tournent et montent
				if (t > 15 && t < 105) {
					for (int k = 0; k < 3; k++) {
						double a = rnd.nextDouble() * Mth.TWO_PI, r = 1.0 + rnd.nextDouble() * 4.5;
						debris(level, new Vec3(feet.x + Math.cos(a) * r, feet.y + 0.05, feet.z + Math.sin(a) * r),
								-Math.sin(a) * 0.25, 0.25 + rnd.nextDouble() * 0.2, Math.cos(a) * 0.25);
					}
				}
			}
			default -> {}
		}
	}

	/** Éclat du bloc sous ce point (herbe, terre...), lancé avec la vitesse donnée. */
	private static void debris(ClientLevel level, Vec3 at, double vx, double vy, double vz) {
		var state = level.getBlockState(net.minecraft.core.BlockPos.containing(at.x, at.y - 0.2, at.z));
		if (state.isAir()) return;
		level.addParticle(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, state), at.x, at.y, at.z, vx, vy, vz);
	}

	private static boolean firstPerson(LivingEntity p) {
		var mc = net.minecraft.client.Minecraft.getInstance();
		return p == mc.player && mc.options.getCameraType() == net.minecraft.client.CameraType.FIRST_PERSON;
	}
}
