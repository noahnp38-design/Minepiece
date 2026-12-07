package minepiece.noah.client.gomu;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.MinePiece;
import minepiece.noah.ability.gomu.GomuAbilities;
import minepiece.noah.ability.gomu.GomuConfig;
import minepiece.noah.ability.gomu.GomuFxPayload;
import minepiece.noah.ability.gomu.GomuTiming;
import minepiece.noah.client.gomu.anim.BodyPose;
import minepiece.noah.client.gomu.anim.Ease;
import minepiece.noah.client.gomu.anim.GomuMoves;
import minepiece.noah.client.gomu.anim.Skeleton;
import minepiece.noah.client.gomu.arm.ElasticArm;
import minepiece.noah.client.gomu.arm.ElasticArmRenderer;
import minepiece.noah.client.gomu.arm.ElasticArmState;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Gomu Gomu no Mi, côté client : état synchronisé de chaque joueur (technique, instants, points d'impact et d'accroche
 * envoyés par le serveur, Gear), bras élastiques (arm/ElasticArmRenderer), et effets : traînées blanches de vitesse,
 * anneaux d'air autour des poings, ondes de choc blanches, poussière, vapeur des Gears, tremblement de caméra du lanceur.
 * Visible de tous les joueurs proches ; à la 1re personne, les bras partent du bas de l'écran.
 */
public final class GomuFx {
	/**
	 * Ce que fait le joueur à cette image (pose, bras vanilla cachés, inclinaison du corps).
	 *
	 * @param lean inclinaison de tout le corps (degrés, positif vers l'avant)
	 * @param dent  corps en caoutchouc touché par une balle ou un boulet (GomuRubber) : enfoncement le long du coup (1 : au plus
	 *              enfoncé, négatif : il ressort), 0 sinon
	 * @param dentFront direction du coup le long du corps (-1 : venu de devant, 1 : de derrière, 0 : par le côté)
	 * @param puff  boulet : le corps gonfle comme un ballon (0..1, peut dépasser un peu en rebondissant)
	 */
	public record View(int action, float t, int gear, float gearT, float heat, boolean hideRight, boolean hideLeft, float lean, ElasticArmState state,
			Skeleton skel, float dent, float dentFront, float puff) {}

	/**
	 * Corps animé d'un joueur à une image (calculé une fois par image, partagé par le modèle, les membres articulés et les
	 * bras élastiques) : chorégraphie, squelette, matrice modèle -> monde, position interpolée.
	 */
	public record Posed(double now, GomuMoves.Frame frame, Skeleton skel, Matrix4f model, Vec3 pos, float bodyYaw) {}

	private static final Map<Integer, Posed> POSED = new HashMap<>();
	/** Pose du passage en Gear Second au moment où il se relève (bras larges, bras fins). */
	private static BodyPose g2Wide, g2Slim;

	public static final RenderStateDataKey<View> KEY = RenderStateDataKey.create(() -> "minepiece gomu");

	static final Identifier GLOW = tex("glow"), FLASH = tex("flash"), SMOKE = tex("smoke"), RING = tex("ring"), STREAK = tex("streak");
	/** Langue de flamme (Red Hawk) : dessinée pointe vers le haut, teintée (blanc -> jaune -> orange -> rouge). */
	static final Identifier FLAME = tex("flame");
	public static final Identifier WHITE = tex("white");

	private static Identifier tex(String name) {
		return MinePiece.id("textures/fx/gomu/" + name + ".png");
	}

	static final class GearState {
		int gear;
		double since, seen;
		/** Gear Second désactivé à cet instant (la peau et la vapeur s'estompent) ; -1 : actif. */
		double endAt = -1;
		/** Gear Second : temps de jeu où il se relâchera tout seul. */
		long until;
	}

	private static final Map<Integer, ElasticArmState> STATES = new HashMap<>();
	private static final Map<Integer, GearState> GEARS = new HashMap<>();
	/** Gear Second : temps de jeu où il sera rechargé (réactivable), par joueur. */
	private static final Map<Integer, Long> G2_READY = new HashMap<>();
	/** Dernière position des deux poings principaux de chaque joueur (pour les traînées de vitesse). */
	private static final Map<Integer, Vec3[]> LAST_FIST = new HashMap<>();
	private static final List<Spr> SPRITES = new ArrayList<>();
	private static final List<Streak> STREAKS = new ArrayList<>();
	private static final Random RNG = new Random();
	private static final int MAX_SPRITES = 1500, MAX_STREAKS = 600;
	/** Fin récente d'une technique (horloge, technique) : la main normale remonte à la 1re personne. */
	private static final Map<Integer, double[]> ENDED = new HashMap<>();
	/** Corps en caoutchouc touché (GomuRubber) : joueur -> {instant, direction d'arrivée x y z, force (1 balle, 3 boulet)}. */
	private static final Map<Integer, double[]> BOUNCES = new HashMap<>();
	/** Durée de la déformation après un rebond (ticks). */
	static final float BOUNCE_TICKS = 16.0F;
	/** 1re personne : durée (ticks) de la descente de la main normale au début, de sa remontée à la fin. */
	public static final float VANILLA_DROP = 1.5F, VANILLA_RISE = 4.0F;
	private static long clock;

	private GomuFx() {}

	/**
	 * Horloge des techniques (ticks) : avance d un tick à chaque tick client où le monde tourne. Indépendante de l heure du
	 * monde, que le serveur recale de temps en temps (les bras sauteraient d un coup).
	 */
	public static double now(float partial) {
		return clock + partial;
	}

	public static void clear() {
		STATES.clear();
		GEARS.clear();
		minepiece.noah.client.gomu.gear2.Gear2Fx.clear();
		LAST_FIST.clear();
		POSED.clear();
		ENDED.clear();
		BOUNCES.clear();
		RubberSpikes.clear();
		SPRITES.clear();
		STREAKS.clear();
		G2_READY.clear();
		GomuCamera.clear();
	}

	private static boolean isSelf(int owner) {
		Minecraft mc = Minecraft.getInstance();
		return mc.player != null && mc.player.getId() == owner;
	}

	// ================================================================== réception

	public static void receive(GomuFxPayload p) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		double now = clock;
		Vec3 a = new Vec3(p.x(), p.y(), p.z()), b = new Vec3(p.x2(), p.y2(), p.z2());
		switch (p.kind()) {
			case GomuFxPayload.ACTION -> {
				int act = (int) p.a();
				ElasticArmState old = STATES.get(p.owner());
				if (act == GomuAbilities.ACT_NONE) {
					// fin (normale ou coupée) : les bras finissent leur retour, puis les bras normaux reviennent
					if (old != null && old.endAt < 0) {
						old.endAt = now;
					}
					return;
				}
				ElasticArmState s = new ElasticArmState();
				s.action = act;
				s.gear = (int) p.b();
				s.start = now - 1;   // le paquet part à la fin du tick 0 du serveur : on rattrape ce tick
				s.duration = p.ticks();
				s.timing = p.timing();
				s.from = a;
				s.target = b;
				if (act == GomuAbilities.ACT_ROCKET) {
					s.anchorNormal = surfaceNormal(level, level.getEntity(p.owner()), b);
				}
				STATES.put(p.owner(), s);
				LAST_FIST.remove(p.owner());
				POSED.remove(p.owner());
			}
			case GomuFxPayload.PHASE -> {
				ElasticArmState s = STATES.get(p.owner());
				if (s != null && (int) p.a() == GomuFxPayload.PHASE_FINAL) {
					s.finalAt = p.ticks();
				}
			}
			case GomuFxPayload.IMPACT -> {
				ElasticArmState s = STATES.get(p.owner());
				Vec3 dir = b.lengthSqr() < 1.0E-6 ? new Vec3(0, 0, 1) : b.normalize();
				int kind = (int) p.b();
				if (s != null) {
					if (s.action != GomuAbilities.ACT_ROCKET) {
						s.impact = a;
					}
					s.impactT = p.ticks();
					s.impactKind = kind;
					s.impactDir = dir;
				}
				impactFx(level, p.owner(), s, a, dir, kind);
			}
			case GomuFxPayload.HIT -> hit(p.owner(), a, p.a(), (int) p.b());
			case GomuFxPayload.BOUNCE -> {
				BOUNCES.put(p.owner(), new double[] {now, b.x, b.y, b.z, p.a()});
				// onde blanche sur le corps, là où le projectile s'enfonce
				Vec3 in = b.lengthSqr() < 1.0E-6 ? new Vec3(0, 0, 1) : b.normalize();
				boolean heavy = p.a() > 1;
				// balle : un pic de peau sort de l'autre côté du corps (RubberSpikes)
				Entity hitE = level.getEntity(p.owner());
				if (!heavy && hitE != null) {
					RubberSpikes.add(hitE, a, in, now);
				}
				if (!(isSelf(p.owner()) && mc.options.getCameraType().isFirstPerson())) {
					spr(RING, false, a.subtract(in.scale(0.05)), Vec3.ZERO, 0.1F, heavy ? 1.5F : 0.35F, 0xFFFFFF, 0xFFFFFF, heavy ? 8 : 4, heavy ? 0.85F : 0.6F, 0, in);
				}
				if (isSelf(p.owner())) {
					GomuCamera.shake(p.a() > 1 ? 1.2F : 0.5F, p.a() > 1 ? 8 : 4);
				}
			}
			case GomuFxPayload.GEAR -> {
				int g = (int) p.a();
				GearState old = GEARS.get(p.owner());
				if (g == GomuAbilities.BASE) {
					// ticks : recharge du Gear Second qui reste
					G2_READY.put(p.owner(), level.getGameTime() + p.ticks());
					if (old != null && old.gear == GomuAbilities.SECOND) {
						// fin du Gear Second : la peau et la vapeur s'estompent doucement (Gear2Fx), rien ne disparaît d'un coup
						if (old.endAt < 0) {
							old.endAt = now;
						}
						return;
					}
					if (old != null && p.b() > 0) {
						puff(level.getEntity(p.owner()), 0xFFFFFF, 18);
					}
					GEARS.remove(p.owner());
					return;
				}
				GearState s = old != null && old.gear == g && old.endAt < 0 ? old : new GearState();
				if (s != old) {
					s.gear = g;
					// rappel (b = 0) : le joueur était déjà transformé quand il est arrivé à portée, pas d'animation de passage
					s.since = p.b() > 0 ? now : now - GomuAbilities.G2_TRANSFORM - 1;
					if (p.b() > 0 && g != GomuAbilities.SECOND) {
						puff(level.getEntity(p.owner()), 0xFFFFFF, g == GomuAbilities.FOURTH ? 40 : 26);
					}
				}
				s.seen = now;
				s.until = level.getGameTime() + p.ticks();   // ticks : ce qu'il reste du Gear Second
				GEARS.put(p.owner(), s);
			}
			default -> {}
		}
	}

	/** Normale de la surface agrippée par le Rocket (rayon de l'oeil du joueur vers le point d'accroche). */
	private static Vec3 surfaceNormal(ClientLevel level, Entity e, Vec3 anchor) {
		if (e == null) {
			return null;
		}
		Vec3 eye = e.getEyePosition();
		Vec3 d = anchor.subtract(eye);
		if (d.lengthSqr() < 1.0E-4) {
			return null;
		}
		Vec3 end = anchor.add(d.normalize().scale(0.5));
		net.minecraft.world.phys.BlockHitResult bh = level.clip(new net.minecraft.world.level.ClipContext(eye, end,
				net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, e));
		if (bh.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK) {
			return null;
		}
		var n = bh.getDirection().getUnitVec3();
		return new Vec3(n.x, n.y, n.z);
	}

	/** Bouffée de vapeur autour du corps (changement de Gear). */
	private static void puff(Entity e, int color, int n) {
		if (e == null) {
			return;
		}
		Vec3 c = e.position().add(0, 1.0, 0);
		for (int i = 0; i < n; i++) {
			Vec3 d = rv(1.0).normalize();
			spr(SMOKE, false, c.add(d.scale(0.4)).add(0, (RNG.nextDouble() - 0.5) * 1.2, 0), d.scale(0.12).add(0, 0.03, 0), 0.35F, 1.3F,
					color, 0xFFFFFF, 18 + RNG.nextInt(12), 0.75F, -0.002F);
		}
	}

	/**
	 * Impact réel d'une technique (point exact de la collision du serveur) : onde de choc blanche perpendiculaire au coup,
	 * éclair, lignes d'éclatement, poussière au sol ; tremblement et léger recul de la vue du lanceur.
	 */
	private static void impactFx(ClientLevel level, int owner, ElasticArmState s, Vec3 at, Vec3 dir, int kind) {
		int action = s == null ? GomuAbilities.ACT_PISTOL : s.action;
		boolean self = isSelf(owner);
		if (action == GomuAbilities.ACT_GATLING) {
			// coup final de la rafale : onde de choc plus grande que les petits impacts, poussière, vue secouée
			boolean jet = s != null && s.jet();
			shockwave(at, dir, jet ? 2.2F : 1.7F, kind, true);
			shockwave(at.add(dir.scale(0.5)), dir, jet ? 1.4F : 1.1F, kind, false);
			if (jet) {
				JetFx.rafaleHit(at, dir);
				JetFx.rafaleHit(at.add(dir.scale(0.3)), dir);
			}
			if (self) {
				GomuCamera.shake(jet ? 1.6F : 1.3F, 8);
				GomuCamera.kick(kind == GomuFxPayload.IMPACT_AIR ? 0.6F : 2.0F);
			}
			return;
		}
		if (s != null && (s.gear == GomuAbilities.SECOND || action == GomuAbilities.ACT_RED_HAWK)) {
			JetFx.impact(level, s, at, dir, kind, self);   // Gear Second : Jet Pistol, Jet Bazooka, Red Hawk
			return;
		}
		switch (action) {
			case GomuAbilities.ACT_BAZOOKA -> {
				shockwave(at, dir, 2.3F, kind, true);
				shockwave(at.add(dir.scale(0.6)), dir, 1.4F, kind, false);
				// poussière lourde soulevée autour du point d'impact
				Vec3 r = ElasticArmRenderer.perpOf(dir);
				Vec3 u = r.cross(dir).normalize();
				for (int i = 0; i < 26; i++) {
					double ang = RNG.nextDouble() * Mth.TWO_PI;
					Vec3 out = r.scale(Math.cos(ang)).add(u.scale(Math.sin(ang)));
					spr(SMOKE, false, at.add(out.scale(0.4)), out.scale(0.18 + RNG.nextDouble() * 0.12).add(dir.scale(0.08)).add(0, 0.02, 0), 0.5F,
							1.9F, 0xD6D0C6, 0xEEEAE4, 22 + RNG.nextInt(14), 0.7F, -0.002F);
				}
				if (self) {
					GomuCamera.shake(2.4F, 11);
					GomuCamera.kick(kind == GomuFxPayload.IMPACT_AIR ? 1.2F : 3.0F);
				}
			}
			case GomuAbilities.ACT_ROCKET -> {
				// les deux mains se plaquent sur le bloc : petits anneaux et poussière à chaque main
				Vec3 side = s != null && s.anchorSide != null ? s.anchorSide : ElasticArmRenderer.perpOf(dir);
				for (int k = -1; k <= 1; k += 2) {
					Vec3 hand = at.add(side.scale(0.28 * k));
					spr(RING, false, hand, Vec3.ZERO, 0.1F, 0.8F, 0xFFFFFF, 0xFFFFFF, 6, 0.85F, 0, dir);
					for (int i = 0; i < 5; i++) {
						spr(SMOKE, false, hand.add(rv(0.2)), rv(0.08).subtract(dir.scale(0.05)), 0.2F, 0.6F, 0xCFC8BC, 0xE6E2DA, 12 + RNG.nextInt(6),
								0.6F, 0);
					}
				}
				if (self) {
					GomuCamera.shake(0.6F, 4);
				}
			}
			default -> {
				shockwave(at, dir, 1.0F, kind, true);
				if (self) {
					GomuCamera.shake(0.9F, 6);
					GomuCamera.kick(kind == GomuFxPayload.IMPACT_AIR ? 0.4F : 1.4F);
				}
			}
		}
	}

	/** Onde de choc blanche : anneau perpendiculaire au coup, éclair, lignes d'éclatement, poussière si un bloc est touché. */
	static void shockwave(Vec3 at, Vec3 dir, float size, int kind, boolean burst) {
		spr(FLASH, true, at, Vec3.ZERO, size * 0.4F, size * 1.3F, 0xFFFFFF, 0xF2F2F2, 4, 1.0F, 0);
		spr(RING, false, at, Vec3.ZERO, size * 0.3F, size * 2.6F, 0xFFFFFF, 0xFFFFFF, 7, 0.95F, 0, dir);
		spr(RING, false, at.subtract(dir.scale(0.25 * size)), Vec3.ZERO, size * 0.2F, size * 1.8F, 0xFFFFFF, 0xF4F4F4, 9, 0.6F, 0, dir);
		if (burst) {
			Vec3 r = ElasticArmRenderer.perpOf(dir);
			Vec3 u = r.cross(dir).normalize();
			int n = 10 + (int) (size * 4);
			for (int i = 0; i < n; i++) {
				double ang = (i + RNG.nextDouble() * 0.6) / n * Mth.TWO_PI;
				Vec3 out = r.scale(Math.cos(ang)).add(u.scale(Math.sin(ang))).add(dir.scale(-0.25 + RNG.nextDouble() * 0.3)).normalize();
				double r0 = size * (0.25 + RNG.nextDouble() * 0.2), len = size * (0.5 + RNG.nextDouble() * 0.7);
				streak(at.add(out.scale(r0)), at.add(out.scale(r0 + len)), out.scale(0.22 * size), 0.035F + 0.02F * size, 4 + RNG.nextInt(2), 0.95F);
			}
		}
		if (kind == GomuFxPayload.IMPACT_BLOCK) {
			for (int i = 0; i < (int) (8 * size); i++) {
				Vec3 d = rv(1.0).normalize().subtract(dir.scale(0.6));
				spr(SMOKE, false, at.add(rv(0.3)), d.scale(0.1), 0.25F * size, 0.9F * size, 0xCCC5B8, 0xE4E0D8, 14 + RNG.nextInt(8), 0.6F, 0);
			}
		}
	}

	/**
	 * Rafale : un poing arrive sur son point (gatlingArrivals, calé sur les vrais bras animés) : petit éclair, petite onde dans
	 * l'axe du coup, quelques lignes d'éclatement, poussière si c'est un bloc. Purement visuel (les dégâts : le serveur).
	 */
	private static void punchImpact(ClientLevel level, ElasticArmState s, Vec3 at, Vec3 dir, Vec3 fpEye) {
		if (fpEye != null && at.distanceTo(fpEye) < 2.2) {
			return;   // collé à la caméra, il cacherait la vue
		}
		boolean jet = s.gear == GomuAbilities.SECOND;
		float size = jet ? 0.75F : 0.62F;
		Vec3 p = at.subtract(dir.scale(0.12));
		spr(FLASH, true, p, Vec3.ZERO, size * 0.3F, size * 0.95F, 0xFFFFFF, 0xF2F2F2, 2 + RNG.nextInt(2), 0.95F, 0);
		spr(RING, false, p, dir.scale(-0.03), size * 0.12F, size * 1.25F, 0xFFFFFF, 0xFFFFFF, 4, 0.8F, 0, dir);
		Vec3 r = ElasticArmRenderer.perpOf(dir);
		Vec3 u = r.cross(dir).normalize();
		for (int i = 0; i < 3; i++) {
			double ang = RNG.nextDouble() * Mth.TWO_PI;
			Vec3 out = r.scale(Math.cos(ang)).add(u.scale(Math.sin(ang))).add(dir.scale(-0.2)).normalize();
			streak(p.add(out.scale(0.15)), p.add(out.scale(0.45 + RNG.nextDouble() * 0.3)), out.scale(0.1), 0.028F, 3, 0.85F);
		}
		if (jet && RNG.nextBoolean()) {
			JetFx.rafaleHit(at, dir);
		}
		if (!level.getBlockState(net.minecraft.core.BlockPos.containing(at.add(dir.scale(0.25)))).isAir()) {
			for (int i = 0; i < 2; i++) {
				spr(SMOKE, false, p.add(rv(0.2)), rv(0.06).subtract(dir.scale(0.04)), 0.15F, 0.5F, 0xCCC5B8, 0xE4E0D8, 8 + RNG.nextInt(5), 0.55F, 0);
			}
		}
	}

	/** Coup secondaire (Gatling, bousculade du Rocket) : petit éclair, petite onde, quelques lignes. */
	private static void hit(int owner, Vec3 at, float size, int haki) {
		int flash = haki == 2 ? 0xFF6A6A : haki == 1 ? 0xC8A8FF : 0xFFFFFF;
		ElasticArmState s = STATES.get(owner);
		Entity e = Minecraft.getInstance().level == null ? null : Minecraft.getInstance().level.getEntity(owner);
		Vec3 dir = e == null ? new Vec3(0, 0, 1) : ElasticArmRenderer.norm(at.subtract(e.getEyePosition()), new Vec3(0, 0, 1));
		boolean gatling = s != null && s.action == GomuAbilities.ACT_GATLING;
		boolean jet = gatling && s.gear == GomuAbilities.SECOND;
		float k = jet ? 0.65F : gatling ? 0.55F : 0.8F;
		spr(FLASH, true, at, Vec3.ZERO, size * 0.35F * k, size * 1.1F * k, 0xFFFFFF, flash, 3, 1.0F, 0);
		spr(RING, false, at, Vec3.ZERO, size * 0.15F, size * 1.4F * k, 0xFFFFFF, flash, 5, 0.85F, 0, dir);
		Vec3 r = ElasticArmRenderer.perpOf(dir);
		Vec3 u = r.cross(dir).normalize();
		for (int i = 0; i < 5; i++) {
			double ang = RNG.nextDouble() * Mth.TWO_PI;
			Vec3 out = r.scale(Math.cos(ang)).add(u.scale(Math.sin(ang)));
			streak(at.add(out.scale(0.2)), at.add(out.scale(0.55 + RNG.nextDouble() * 0.3)), out.scale(0.12), 0.03F, 3, 0.9F);
		}
		if (haki > 0) {
			for (int i = 0; i < 4; i++) {
				spr(GLOW, true, at.add(rv(size * 0.4)), rv(0.15), 0.12F * size, 0.02F, flash, 0x6A2ACC, 6 + RNG.nextInt(5), 1.0F, 0);
			}
		}
		if (jet) {
			JetFx.rafaleHit(at, dir);   // Jet Rafale : petit souffle et éclats à chaque coup
		}
		if (isSelf(owner)) {
			GomuCamera.shake(jet ? 0.4F : gatling ? 0.3F : 0.6F, 3);
		}
	}

	// ================================================================== état -> vue

	/** Gear d'un joueur (0 base, 1 Second, 2 Third, 3 Fourth), tel que reçu du serveur. */
	public static int gear(Entity e) {
		GearState g = e == null ? null : GEARS.get(e.getId());
		return g == null || g.endAt >= 0 ? GomuAbilities.BASE : g.gear;
	}

	/** Gear Second : secondes avant qu'il se relâche tout seul (0 : pas en Gear Second). */
	public static int gear2Seconds(Entity e) {
		GearState g = e == null ? null : GEARS.get(e.getId());
		if (g == null || g.endAt >= 0 || g.gear != GomuAbilities.SECOND) {
			return 0;
		}
		long left = g.until - e.level().getGameTime();
		return left <= 0 ? 0 : (int) ((left + 19) / 20);
	}

	/** Gear Second : secondes de recharge avant de pouvoir le réactiver (0 : prêt). */
	public static int gear2CooldownSeconds(Entity e) {
		Long ready = e == null ? null : G2_READY.get(e.getId());
		if (ready == null || gear(e) != GomuAbilities.BASE) {
			return 0;
		}
		long left = ready - e.level().getGameTime();
		return left <= 0 ? 0 : (int) ((left + 19) / 20);
	}

	/**
	 * Chaleur de la peau en Gear Second (0..1) : monte pendant le passage, bat doucement ensuite, baisse progressivement
	 * après la désactivation.
	 */
	public static float secondHeat(Entity e, float partial) {
		GearState g = e == null ? null : GEARS.get(e.getId());
		if (g == null || g.gear != GomuAbilities.SECOND) {
			return 0;
		}
		double now = now(partial);
		float t = (float) (now - g.since);
		float h = t < GomuAbilities.G2_TRANSFORM ? minepiece.noah.client.gomu.gear2.Gear2Rig.heat(t) : 0.93F + 0.07F * Mth.sin(t * 0.22F);
		if (g.endAt >= 0) {
			h *= 1.0F - sm((float) (now - g.endAt) / 32.0F);
		}
		return h;
	}

	/** Derniers points des poings étirés du joueur (techniques en cours), ou null. */
	public static Vec3[] lastFists(Entity e) {
		return LAST_FIST.get(e.getId());
	}

	/** Anneau d'air qui s'étale au ras du sol (onde de pression). */
	public static void groundRing(Vec3 at, float s0, float s1, int life, float alpha) {
		spr(RING, false, at, Vec3.ZERO, s0, s1, 0xFFFFFF, 0xF4F4F4, life, alpha, 0, new Vec3(0, 1, 0));
	}


	/** Temps (ticks) depuis l'entrée dans le Gear actuel. */
	public static float gearTime(Entity e, float partial) {
		GearState g = e == null ? null : GEARS.get(e.getId());
		return g == null ? 0 : (float) (now(partial) - g.since);
	}

	static boolean isGomu(Entity e) {
		return e instanceof Player p && p.getAttached(ModAttachments.FRUIT) == DevilFruit.GOMU_GOMU_NO_MI;
	}

	/** Technique en cours du joueur (null : aucune). */
	public static ElasticArmState state(Entity e) {
		return e == null ? null : STATES.get(e.getId());
	}

	/**
	 * Corps en caoutchouc touché (GomuRubber) : {enfoncement, part frontale, gonflement} à cette image, null si rien.
	 * Balle : le corps s'enfonce en 2 ticks (la balle s'y loge), puis ressort d'un coup (la balle repart) et ondule.
	 * Boulet : le corps gonfle comme un ballon (Gomu Gomu no Fusen), s'enfonce là où le boulet frappe, le renvoie, puis se
	 * dégonfle en rebondissant.
	 */
	static float[] rubber(Entity e, float partial) {
		double[] b = BOUNCES.get(e.getId());
		if (b == null) {
			return null;
		}
		float age = (float) (now(partial) - b[0]);
		if (age < 0 || age > BOUNCE_TICKS) {
			if (age > BOUNCE_TICKS) {
				BOUNCES.remove(e.getId());
			}
			return null;
		}
		boolean heavy = b[4] > 1;
		// s'enfonce, reste tendu un instant (le projectile logé dans le ventre), puis claque et ondule
		float sink = heavy ? 3.0F : 2.0F, hold = sink + (heavy ? 1.0F : 1.5F);
		float d = age < sink ? Mth.sin(age / sink * Mth.HALF_PI)
				: age < hold ? 1.0F
				: Mth.cos((age - hold) * (heavy ? 0.95F : 1.25F)) * (float) Math.exp(-(age - hold) / (heavy ? 3.6F : 3.0F));
		float fade = 1.0F - sm((age - (BOUNCE_TICKS - 3.0F)) / 3.0F);
		// direction d'arrivée par rapport au corps : de face / de dos, ou par le côté
		float yaw = (e instanceof net.minecraft.world.entity.LivingEntity le ? Mth.rotLerp(partial, le.yBodyRotO, le.yBodyRot) : e.getYRot())
				* Mth.DEG_TO_RAD;
		double fx = -Mth.sin(yaw), fz = Mth.cos(yaw);
		double h = Math.sqrt(b[1] * b[1] + b[3] * b[3]);
		// signé : négatif quand le coup vient de devant (il va vers l'arrière du joueur), positif de derrière
		float front = h < 1.0E-4 ? -1.0F : (float) ((b[1] * fx + b[3] * fz) / h);
		float puff = 0;
		if (heavy) {
			puff = age < 2.0F ? sm(age / 2.0F)
					: age < 7.0F ? 1.0F
					: Mth.cos((age - 7.0F) * 0.9F) * (float) Math.exp(-(age - 7.0F) / 2.4F);
		}
		return new float[] {d * (heavy ? 0.55F : 0.4F) * fade, front, puff * fade};
	}

	/** Vue du joueur e (null : ni technique ni Gear). */
	public static View view(Entity e, float partial) {
		ElasticArmState s = STATES.get(e.getId());
		int gear = gear(e);
		float heat = secondHeat(e, partial);
		float[] rb = rubber(e, partial);
		if (s == null && gear == GomuAbilities.BASE && heat <= 0 && rb == null) {
			return null;
		}
		if (rb == null) {
			rb = new float[3];
		}
		float gt = gearTime(e, partial);
		Posed ps = e instanceof Player p ? posed(p, partial) : null;
		Skeleton skel = ps == null ? null : ps.skel();
		if (s == null) {
			return new View(GomuAbilities.ACT_NONE, 0, gear, gt, heat, false, false, 0, null, skel, rb[0], rb[1], rb[2]);
		}
		double now = now(partial);
		float t = (float) (now - s.start);
		float lean = ps == null || ps.frame() == null ? 0 : ps.frame().wholeLean;
		// pendant une technique, Luffy frappe à mains nues : les objets tenus ne sont pas dessinés
		return new View(s.action, t, s.gear, gt, heat, true, true, lean, s, skel, rb[0], rb[1], rb[2]);
	}

	/**
	 * Corps animé du joueur à cette image (technique en cours, ou sortie du passage en Gear Second) ; null : pose normale.
	 * Calculé une fois par image et par joueur.
	 */
	public static Posed posed(Player p, float partial) {
		double now = now(partial);
		Posed c = POSED.get(p.getId());
		if (c != null && c.now() == now) {
			return c;
		}
		boolean slim = p instanceof net.minecraft.client.player.AbstractClientPlayer cp
				&& cp.getSkin().model() == net.minecraft.world.entity.player.PlayerModelType.SLIM;
		ElasticArmState s = STATES.get(p.getId());
		GomuMoves.Frame frame = null;
		Skeleton skel = null;
		if (s != null) {
			frame = GomuMoves.frame(s, p, (float) (now - s.start));
			skel = Skeleton.solve(frame.body, slim, frame.right.elastic, frame.left.elastic);
		} else if (gear(p) == GomuAbilities.SECOND && !p.isSleeping()) {
			GearState g = GEARS.get(p.getId());
			float gt = g == null ? 1.0E9F : (float) (now - g.since);
			if (gt < GomuAbilities.G2_RISE) {
				skel = Skeleton.fromGear2(minepiece.noah.client.gomu.gear2.Gear2Rig.compute(gt, slim), slim);
			} else {
				if (g2Wide == null) {
					g2Wide = GomuMoves.gear2Crouch(false);
					g2Slim = GomuMoves.gear2Crouch(true);
				}
				BodyPose stance = GomuMoves.gear2Stance(gt, slim ? g2Slim : g2Wide);
				if (stance != null) {
					skel = Skeleton.solve(stance, slim, false, false);
				}
			}
		}
		if (skel == null) {
			POSED.remove(p.getId());
			return null;
		}
		float yaw = s == null ? Mth.rotLerp(partial, p.yBodyRotO, p.yBodyRot) : ElasticArmRenderer.bodyYaw(p, s, partial);
		Matrix4f m = Skeleton.toWorld(yaw, p.getScale(), frame == null ? 0 : frame.wholeLean, p.isCrouching());
		Posed ps = new Posed(now, frame, skel, m, p.getPosition(partial), yaw);
		POSED.put(p.getId(), ps);
		return ps;
	}

	/** Copie la vue dans l'état de rendu ; pendant les techniques le corps fait face au coup (ou au point d'accroche). */
	public static void extract(Avatar entity, AvatarRenderState state, float partial) {
		View v = view(entity, partial);
		state.setData(KEY, v);
		if (v == null || v.action() == GomuAbilities.ACT_NONE || !(entity instanceof Player p)) {
			return;
		}
		float body = ElasticArmRenderer.bodyYaw(p, v.state(), partial);
		float head = Mth.rotLerp(partial, p.yHeadRotO, p.getYHeadRot());
		state.bodyRot = body;
		state.yRot = Mth.clamp(Mth.wrapDegrees(head - body), -50.0F, 50.0F);
	}

	/** Inclinaison de tout le corps (appelée à la fin de setupRotations, voir AvatarRendererMixin). */
	public static void body(View v, PoseStack ps) {
		if (v == null || v.lean() == 0.0F) {
			return;
		}
		ps.translate(0.0F, 0.9F, 0.0F);
		ps.rotateDegrees(com.mojang.math.Axis.XP, -v.lean());
		ps.translate(0.0F, -0.9F, 0.0F);
	}

	/** 1re personne : seul le bras utilisé par la technique n'est pas dessiné à sa place (il est étiré dans le monde). */
	public static boolean hidesFirstPersonArm(Entity p, boolean right, float partial) {
		return firstPersonDrop(p, right, partial) < 0;
	}

	/**
	 * 1re personne, bras normal (vanilla) d'un côté : -1 s'il est caché (le bras élastique est dessiné à sa place), sinon de
	 * combien il est descendu (0 : à sa place, 1 : sorti par le bas de l'écran). Au début d'une technique la main normale
	 * descend hors de l'écran pendant que le bras élastique monte ; à la fin le bras élastique redescend et la main normale
	 * remonte : aucun saut d'une main à l'autre.
	 */
	public static float firstPersonDrop(Entity p, boolean right, float partial) {
		float st = secondTime(p, partial);
		if (st >= 0 && STATES.get(p.getId()) == null) {
			// la main droite part au sol, la gauche sur le genou : hors de l'écran pendant la pose, elles remontent ensuite
			return Math.min(1.0F, 1.4F * minepiece.noah.client.gomu.gear2.Gear2Rig.pose(st));
		}
		ElasticArmState s = STATES.get(p.getId());
		if (s != null && (right || !GomuAbilities.oneArm(s.action))) {
			double now = now(partial), rise = riseAt(s);
			if (now >= rise) {
				// le bras élastique est rentré (son rebond se fait sous l écran) : la main normale remonte déjà
				float k = (float) (now - rise) / VANILLA_RISE;
				return k < 1 ? 1.0F - sm(k) : 0.0F;
			}
			float t = (float) (now - s.start);
			return t < VANILLA_DROP ? sm(t / VANILLA_DROP) : -1;
		}
		double[] end = ENDED.get(p.getId());
		if (end != null && (right || !GomuAbilities.oneArm((int) end[1]))) {
			float k = (float) (now(partial) - end[0]) / VANILLA_RISE;
			return k < 1 ? 1.0F - sm(k) : 0.0F;
		}
		return 0.0F;
	}

	static float sm(float x) {
		x = Mth.clamp(x, 0, 1);
		return x * x * (3 - 2 * x);
	}

	/** Passage en Gear Second : temps (ticks) depuis l'appui sur B, ou -1 hors transformation. */
	public static float secondTime(Entity e, float partial) {
		GearState g = e == null ? null : GEARS.get(e.getId());
		if (g == null || g.gear != GomuAbilities.SECOND || g.endAt >= 0) {
			return -1;
		}
		float t = (float) (now(partial) - g.since);
		return t < GomuAbilities.G2_TRANSFORM ? t : -1;
	}

	static Vec3 rv(double s) {
		return new Vec3((RNG.nextDouble() - 0.5) * s, (RNG.nextDouble() - 0.5) * s, (RNG.nextDouble() - 0.5) * s);
	}

	/**
	 * Instant (horloge des effets) où, à la 1re personne, la main normale commence à remonter : Pistol et Bazooka, dès la fin
	 * de la rétractation (le rebond qui suit se fait sous l écran) ; les autres, quand la technique disparaît.
	 */
	static double riseAt(ElasticArmState s) {
		if (GomuAbilities.strikeAction(s.action)) {
			// fin de la rétraction : le bras est revenu devant le torse (sous l'écran)
			GomuTiming tm = s.tm();
			return s.start + s.hitTime() + tm.impact() + tm.retract();
		}
		if (s.action == GomuAbilities.ACT_GATLING) {
			GomuMoves.Gat g = GomuMoves.gat(s);
			return s.start + g.finalAt() + g.fin() + g.recover() * 0.4;
		}
		return s.endAt >= 0 ? s.endAt + tail(s) + 1 : Double.MAX_VALUE;
	}

	/** Temps (ticks) pendant lequel les bras restent dessinés après la fin annoncée : la fin de leur retour. */
	static double tail(ElasticArmState s) {
		double endT = s.endAt - s.start;
		return switch (s.action) {
			case GomuAbilities.ACT_PISTOL, GomuAbilities.ACT_BAZOOKA, GomuAbilities.ACT_RED_HAWK -> {
				GomuTiming tm = s.tm();
				double animEnd = s.hitTime() + tm.impact() + tm.retract() + tm.recover();
				yield Math.max(1, animEnd - endT + 1);
			}
			case GomuAbilities.ACT_GATLING -> {
				GomuMoves.Gat g = GomuMoves.gat(s);
				yield Math.max(2, g.finalAt() + g.fin() + g.recover() - endT + 1);
			}
			case GomuAbilities.ACT_ROCKET -> 7;
			default -> 1;
		};
	}

	// ================================================================== tick

	public static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null || !level.tickRateManager().runsNormally()) {
			return;   // monde figé (/tick freeze) : les effets aussi
		}
		double now = clock;
		STATES.entrySet().removeIf(en -> {
			ElasticArmState s = en.getValue();
			Entity e = level.getEntity(en.getKey());
			double t = now - s.start;
			boolean gone = e == null || !e.isAlive() || (s.endAt >= 0 && now - s.endAt > tail(s))
					|| (s.endAt < 0 && t > s.duration + 60) || t > 600;
			if (gone) {
				LAST_FIST.remove(en.getKey());
				POSED.remove(en.getKey());
				// la main normale remonte depuis riseAt s il est déjà passé (Pistol, Bazooka), sinon à partir de maintenant
				ENDED.put(en.getKey(), new double[] {Math.min(now, riseAt(s)), s.action});
			}
			return gone;
		});
		ENDED.values().removeIf(v -> now - v[0] > VANILLA_RISE + 2);
		boolean fpCam = mc.options.getCameraType().isFirstPerson();
		boolean fov = false;
		GomuConfig c = GomuConfig.get();
		for (Map.Entry<Integer, ElasticArmState> en : STATES.entrySet()) {
			ElasticArmState s = en.getValue();
			if (!(level.getEntity(en.getKey()) instanceof Player p) || p.isInvisible()) {
				continue;
			}
			float t = (float) (now - s.start);
			boolean self = p == mc.getCameraEntity();
			boolean fp = fpCam && self;
			if (s.action == GomuAbilities.ACT_GATLING) {
				coneTargets(level, p, s);
				gatlingArrivals(level, mc, p, s, t, fp, self);
			}
			if (s.action == GomuAbilities.ACT_BAZOOKA && fp && t < s.tm().launch()) {
				// 1re personne : les bras reculent derrière la caméra, la vue se resserre sous la tension (puis se relâche au départ)
				float k = Ease.smooth(t / (s.tm().launch() * (s.jet() ? 0.8F : 0.65F)));
				GomuCamera.pull(k);
				if (k > 0.6F) {
					GomuCamera.shake(0.22F, 2);   // les bras tirés loin derrière tremblent de tension
				}
			}
			if (self && c.cameraSway) {
				Posed ps = posed(p, 0);
				if (ps != null && ps.frame() != null) {
					GomuCamera.sway(ps.frame().body.twist + ps.frame().body.pelvisYaw, ps.frame().body.roll, ps.frame().body.lean);
				}
			}
			boolean flying = s.action == GomuAbilities.ACT_ROCKET && s.endAt < 0 && t >= s.phase(0) + s.phase(1);
			if (flying && self) {
				fov = true;
			}
			if (flying) {
				rocketLines(p, fp);
			}
			boolean jet = s.gear == GomuAbilities.SECOND || s.action == GomuAbilities.ACT_RED_HAWK;
			if (c.speedLines || jet) {
				Vec3 eye = fp ? mc.gameRenderer.mainCamera().position() : p.getEyePosition();
				List<ElasticArm> arms = armsNow(mc, p, fp);
				Vec3[] before = LAST_FIST.get(p.getId());
				Vec3[] prev = before == null ? null : before.clone();
				trails(p, s, arms, eye, fp, c.speedLines);
				if (jet) {
					JetFx.tick(level, p, s, t, arms, prev, eye, fp, self);
				}
			}
		}
		GomuCamera.wantFov(fov);
		GomuCamera.gear2(0, 0);   // (Gear2Fx la règle pour le joueur lui-même pendant son passage)
		gearVapor(mc, level, now, fpCam);
		SPRITES.removeIf(s -> {
			s.px = s.x;
			s.py = s.y;
			s.pz = s.z;
			s.x += s.vx;
			s.y += s.vy;
			s.z += s.vz;
			s.vy += s.grav;
			s.vx *= 0.9;
			s.vy *= 0.9;
			s.vz *= 0.9;
			return ++s.age >= s.life;
		});
		STREAKS.removeIf(s -> {
			s.pa = s.a;
			s.pb = s.b;
			s.a = s.a.add(s.v);
			s.b = s.b.add(s.v);
			s.v = s.v.scale(0.7);
			return ++s.age >= s.life;
		});
		GomuCamera.tick(mc);
		clock++;
	}

	/** Gatling : créatures visibles dans le cône devant le joueur (les poings visent surtout elles). */
	private static void coneTargets(ClientLevel level, Player p, ElasticArmState s) {
		s.coneTargets.clear();
		double range = Math.max(2.0, s.from.distanceTo(s.target));
		double cone = Math.toRadians(Math.max(2, s.phase(2))) + 0.15;
		Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(range), e -> e != p && e.isAlive())) {
			Vec3 c = e.getBoundingBox().getCenter();
			Vec3 d = c.subtract(eye);
			double len = d.length();
			if (len < 0.5 || len > range + 1) {
				continue;
			}
			double ang = Math.acos(Mth.clamp(d.dot(look) / len, -1, 1));
			if (ang <= cone + Math.atan(e.getBbWidth() / len) && s.coneTargets.size() < 8) {
				s.coneTargets.add(c);
			}
		}
	}

	/** Bras élastiques du joueur au tick courant, pour la caméra courante (1re personne : celle du jeu). */
	static List<ElasticArm> armsNow(Minecraft mc, Player p, boolean fp) {
		Posed ps = posed(p, 0);
		if (ps == null || ps.frame() == null) {
			return new ArrayList<>();
		}
		ElasticArmRenderer.Space sp;
		if (fp) {
			Camera cam = mc.gameRenderer.mainCamera();
			sp = ElasticArmRenderer.firstPerson(cam.position(), cam.rotation(), ps.frame().body.twist + ps.frame().body.pelvisYaw);
		} else {
			sp = ElasticArmRenderer.thirdPerson(ps.skel(), ps.model(), ps.pos(), p.getScale());
		}
		return ElasticArmRenderer.arms(sp, ps.frame(), now(0));
	}

	/**
	 * Gatling : un petit impact (et un coup de poing sonore) à chaque poing qui arrive sur sa cible pendant ce tick, calé
	 * sur les vrais bras animés ; la vue du lanceur vibre sous la pluie de coups. Purement visuel : les dégâts sont décidés
	 * par le serveur, à son propre rythme.
	 */
	private static void gatlingArrivals(ClientLevel level, Minecraft mc, Player p, ElasticArmState s, float t, boolean fp, boolean self) {
		GomuMoves.Gat g = GomuMoves.gat(s);
		Vec3 fpEye = fp ? mc.gameRenderer.mainCamera().position() : null;
		Vec3 eye = p.getEyePosition();
		int n = 0;
		for (int arm = 0; arm < 2; arm++) {
			float k1 = (t - g.prep()) / g.period() - (arm == 0 ? 0 : 0.5F) - GomuMoves.G_OUT;
			int last = Mth.floor(k1);
			for (int k = Math.max(0, s.lastPunch[arm] + 1); k <= last; k++) {
				float at = GomuMoves.gatArrival(g, arm, k);
				if (at > g.finalAt() || at < t - 2.0F) {
					continue;
				}
				Vec3 hit = GomuMoves.gatTarget(s, p, arm, k);
				Vec3 dir = ElasticArmRenderer.norm(hit.subtract(eye), p.getLookAngle());
				if (n++ < 6) {
					punchImpact(level, s, hit, dir, fpEye);
				}
				boolean jet = s.jet();
				float pitch = (jet ? 1.35F : 1.0F) + RNG.nextFloat() * 0.35F;
				level.playLocalSound(hit.x, hit.y, hit.z, net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_WEAK, net.minecraft.sounds.SoundSource.PLAYERS,
						jet ? 0.32F : 0.42F, pitch, false);
				if ((k & 1) == 0) {
					level.playLocalSound(hit.x, hit.y, hit.z, net.minecraft.sounds.SoundEvents.SLIME_SQUISH_SMALL, net.minecraft.sounds.SoundSource.PLAYERS,
							0.25F, 1.6F + RNG.nextFloat() * 0.3F, false);
				}
			}
			s.lastPunch[arm] = Math.max(s.lastPunch[arm], last);
		}
		if (n > 0 && self) {
			GomuCamera.shake(s.jet() ? 0.32F : 0.26F, 2);   // la vue vibre sous la pluie de coups
		}
	}

	/**
	 * Traînées blanches de vitesse et petits anneaux d'air derrière les poings qui filent (mêmes bras que ceux qui sont
	 * dessinés : la position de chaque poing est suivie d'un tick à l'autre). Bras rémanents du Gatling : quelques lignes.
	 */
	private static void trails(Player p, ElasticArmState s, List<ElasticArm> arms, Vec3 eye, boolean fp, boolean lines) {
		Vec3[] last = LAST_FIST.computeIfAbsent(p.getId(), k -> new Vec3[2]);
		boolean jet = s.gear == GomuAbilities.SECOND || s.action == GomuAbilities.ACT_RED_HAWK;
		// Bazooka : pendant que les bras filent vers l'arrière, pas de traînées ni d'anneaux (seulement quand les paumes partent)
		boolean windup = s.action == GomuAbilities.ACT_BAZOOKA && clock - s.start < s.tm().launch();
		int main = 0;
		for (ElasticArm a : arms) {
			if (!lines && a.alpha >= 0.999F && main < 2) {
				last[main++] = a.hand;   // (traînées coupées dans la config : on suit quand même les poings)
				continue;
			}
			if (!lines) {
				continue;
			}
			if (a.alpha < 0.999F) {
				// bras rémanent du Gatling : une ligne fine le long du poing, de temps en temps
				if (a.alpha > 0.12F && a.reach() > 2.0 && RNG.nextFloat() < 0.4F) {
					Vec3 d = a.strikeDir();
					Vec3 off = ElasticArmRenderer.perpOf(d).scale((RNG.nextDouble() - 0.5) * 0.4);
					addTrail(eye, fp, a.hand.subtract(d.scale(1.0 + RNG.nextDouble())).add(off), a.hand.subtract(d.scale(0.2)).add(off), d.scale(0.05),
							0.035F, 3, 0.6F);
				}
				continue;
			}
			if (main >= 2) {
				continue;
			}
			Vec3 prev = last[main];
			last[main] = a.hand;
			main++;
			if (prev == null || windup) {
				continue;
			}
			Vec3 d = a.hand.subtract(prev);
			double speed = d.length();
			if (speed < 0.6) {
				continue;
			}
			Vec3 dn = d.scale(1.0 / speed);
			// ne trace que les poings qui partent du corps (pas le retour)
			boolean outward = a.hand.distanceToSqr(a.shoulder) > prev.distanceToSqr(a.shoulder);
			// Gear Second : plus de lignes, plus longues, plus larges, qui durent un peu plus (vitesse « Jet »)
			int n = jet ? Math.min(6, 2 + (int) (speed / 1.2)) : Math.min(4, 1 + (int) (speed / 1.5));
			for (int i = 0; i < n; i++) {
				Vec3 off = ElasticArmRenderer.perpOf(dn).scale((jet ? 0.1 : 0.12) + RNG.nextDouble() * (jet ? 0.36 : 0.3));
				off = rotateAround(off, dn, RNG.nextDouble() * Mth.TWO_PI);
				double back = jet ? Math.min(speed * 1.3, 0.8 + RNG.nextDouble() * 2.6) : Math.min(speed, 0.6 + RNG.nextDouble() * 1.6);
				addTrail(eye, fp, a.hand.subtract(dn.scale(back + 0.2)).add(off), a.hand.subtract(dn.scale(0.2)).add(off), dn.scale(0.08),
						(jet ? 0.07F : 0.06F) + RNG.nextFloat() * 0.04F, (jet ? 4 : 3) + RNG.nextInt(2), outward ? 1.0F : 0.6F);
			}
			if (jet && outward && s.action != GomuAbilities.ACT_GATLING) {
				// longue traînée blanche dans l'axe du coup (Jet Pistol, Jet Bazooka, Red Hawk)
				double len = Math.min(speed * 2.2, 7.0);
				Vec3 off = rotateAround(ElasticArmRenderer.perpOf(dn), dn, RNG.nextDouble() * Mth.TWO_PI).scale(0.16 + RNG.nextDouble() * 0.1);
				addTrail(eye, fp, a.hand.subtract(dn.scale(len + 0.25)).add(off), a.hand.subtract(dn.scale(0.25)).add(off), dn.scale(0.05), 0.05F,
						6, 0.9F);
			}
			if (outward && speed > 1.0 && (s.action != GomuAbilities.ACT_GATLING || RNG.nextFloat() < (jet ? 0.35F : 0.5F))) {
				// anneau d'air autour du poing, perpendiculaire à sa course
				Vec3 at = a.hand.subtract(dn.scale(0.15));
				if (!fp || at.distanceTo(eye) > 3.0) {
					float size = s.action == GomuAbilities.ACT_BAZOOKA ? (jet ? 1.2F : 0.9F) : s.action == GomuAbilities.ACT_GATLING ? 0.55F
							: jet ? 0.8F : 0.55F;
					spr(RING, false, at, dn.scale(-0.05), 0.12F, size, 0xFFFFFF, 0xFFFFFF, jet ? 5 : 4, 0.75F, 0, dn);
				}
			}
		}
	}

	private static void addTrail(Vec3 eye, boolean fp, Vec3 a, Vec3 b, Vec3 v, float width, int life, float alpha) {
		if (fp && (a.distanceTo(eye) < 1.4 || b.distanceTo(eye) < 1.4)) {
			return;   // collée à la caméra, elle barrerait l'écran
		}
		streak(a, b, v, width, life, alpha);
	}

	/** Rocket : lignes de vitesse autour du joueur propulsé (autour de l'écran à la 1re personne). */
	private static void rocketLines(Player p, boolean fp) {
		Vec3 v = p.getDeltaMovement();
		double speed = v.length();
		if (speed < 0.3) {
			return;
		}
		Vec3 vn = v.scale(1.0 / speed);
		Vec3 c = fp ? p.getEyePosition().add(vn.scale(2.5 + speed)) : p.position().add(0, 0.9, 0);
		for (int i = 0; i < 4; i++) {
			Vec3 off = rotateAround(ElasticArmRenderer.perpOf(vn), vn, RNG.nextDouble() * Mth.TWO_PI)
					.scale(fp ? 1.0 + RNG.nextDouble() * 0.9 : 0.6 + RNG.nextDouble() * 0.9);
			Vec3 a = c.add(off).subtract(vn.scale(RNG.nextDouble() * 1.5));
			streak(a, a.add(vn.scale(1.0 + RNG.nextDouble() * 1.8)), Vec3.ZERO, 0.03F + RNG.nextFloat() * 0.03F, 3, 0.8F);
		}
	}

	/** Vapeur des Gears : Gear Second (Gear2Fx), Gear Fourth. */
	private static void gearVapor(Minecraft mc, ClientLevel level, double now, boolean fpCam) {
		java.util.Set<Integer> tracked = new java.util.HashSet<>();
		Iterator<Map.Entry<Integer, GearState>> it = GEARS.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<Integer, GearState> en = it.next();
			GearState g = en.getValue();
			Entity e = level.getEntity(en.getKey());
			boolean faded = g.endAt >= 0 && now - g.endAt > 45;
			if (e == null || (g.endAt < 0 && now - g.seen > 70) || faded || !isGomu(e)) {
				it.remove();
				continue;
			}
			if (!(e instanceof Player p) || p.isInvisible()) {
				continue;
			}
			boolean self = fpCam && p == mc.getCameraEntity();
			Vec3 pos = p.position();
			float yaw = p.getYRot() * Mth.DEG_TO_RAD;
			Vec3 right = new Vec3(-Mth.cos(yaw), 0, -Mth.sin(yaw));
			if (g.gear == GomuAbilities.SECOND) {
				// Gear Second : vapeur blanche du corps animé, passage, souffle, caméra (Gear2Fx)
				float fade = g.endAt < 0 ? 1.0F : 1.0F - sm((float) (now - g.endAt) / 40.0F);
				minepiece.noah.client.gomu.gear2.Gear2Fx.tick(mc, level, p, now - g.since, fade, p == mc.getCameraEntity(), self);
				tracked.add(en.getKey());
			} else if (g.gear == GomuAbilities.FOURTH && now % 2 == 0 && !self) {
				for (int side = -1; side <= 1; side += 2) {
					Vec3 at = pos.add(right.scale(side * 0.45)).add(0, 1.45, 0).add(rv(0.2));
					spr(SMOKE, false, at, new Vec3(0, 0.03, 0).add(right.scale(side * 0.02)).add(rv(0.02)), 0.25F, 0.9F, 0xF4F4F4, 0xFFFFFF,
							22 + RNG.nextInt(8), 0.5F, -0.001F);
				}
			}
		}
		minepiece.noah.client.gomu.gear2.Gear2Fx.retain(tracked);
	}

	static Vec3 rotateAround(Vec3 v, Vec3 axis, double ang) {
		double c = Math.cos(ang), s = Math.sin(ang);
		return v.scale(c).add(axis.cross(v).scale(s)).add(axis.scale(axis.dot(v) * (1 - c)));
	}

	/** Teinte des bras selon le Gear (multipliée à la peau) : rougie en Gear Second, rouge sombre en Gear Fourth. */
	static int armTint(int gear) {
		return switch (gear) {
			case GomuAbilities.SECOND -> 0xFFDCE2;
			case GomuAbilities.FOURTH -> 0x8A2028;
			default -> 0xFFFFFF;
		};
	}

	// ================================================================== rendu

	public static void render(LevelRenderContext ctx) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			return;
		}
		ElasticArmRenderer.render(ctx, STATES, GomuFx::armTint, now(ctx.levelState().worldPartialTicks));
		GomuDebug.render(ctx, STATES, now(ctx.levelState().worldPartialTicks));
		Vec3 cam = ctx.levelState().cameraRenderState.pos;
		float partial = ctx.levelState().worldPartialTicks;
		renderSprites(ctx, cam, partial);
		renderStreaks(ctx, cam, partial);
		RubberSpikes.render(ctx, now(partial));
	}

	// ================================================================== lueurs, fumées, anneaux

	static final class Spr {
		final Identifier tex;
		final boolean add;
		double x, y, z, px, py, pz, vx, vy, vz;
		final float s0, s1, alpha, grav, roll;
		final int c0, c1, life;
		/** Normale du quadrilatère (anneaux d'air et ondes de choc) ; null : tourné vers la caméra. */
		final Vec3 normal;
		int age;

		Spr(Identifier tex, boolean add, Vec3 p, Vec3 v, float s0, float s1, int c0, int c1, int life, float alpha, float grav, Vec3 normal) {
			this.tex = tex;
			this.add = add;
			this.x = this.px = p.x;
			this.y = this.py = p.y;
			this.z = this.pz = p.z;
			this.vx = v.x;
			this.vy = v.y;
			this.vz = v.z;
			this.s0 = s0;
			this.s1 = s1;
			this.c0 = c0;
			this.c1 = c1;
			this.life = Math.max(1, life);
			this.alpha = alpha;
			this.grav = grav;
			this.roll = tex == FLAME ? (RNG.nextFloat() - 0.5F) * 0.5F : RNG.nextFloat() * Mth.TWO_PI;
			this.normal = normal == null || normal.lengthSqr() < 1.0E-6 ? null : normal.normalize();
		}
	}

	static void spr(Identifier tex, boolean add, Vec3 p, Vec3 v, float s0, float s1, int c0, int c1, int life, float alpha, float grav) {
		spr(tex, add, p, v, s0, s1, c0, c1, life, alpha, grav, null);
	}

	static void spr(Identifier tex, boolean add, Vec3 p, Vec3 v, float s0, float s1, int c0, int c1, int life, float alpha, float grav, Vec3 normal) {
		if (SPRITES.size() < MAX_SPRITES) {
			SPRITES.add(new Spr(tex, add, p, v, s0, s1, c0, c1, life, alpha, grav, normal));
		}
	}

	private static void renderSprites(LevelRenderContext ctx, Vec3 cam, float partial) {
		if (SPRITES.isEmpty()) {
			return;
		}
		List<Spr> snap = new ArrayList<>(SPRITES);
		for (Identifier t : new Identifier[] {SMOKE, RING, FLAME, GLOW, FLASH}) {
			for (boolean add : new boolean[] {true, false}) {
				boolean any = false;
				for (Spr s : snap) {
					if (s.tex == t && s.add == add) {
						any = true;
						break;
					}
				}
				if (!any) {
					continue;
				}
				RenderType rt = add ? RenderTypes.eyes(t) : RenderTypes.entityTranslucentEmissive(t);
				ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), rt, (pose, vc) -> {
					for (Spr s : snap) {
						if (s.tex != t || s.add != add) {
							continue;
						}
						float k = Mth.clamp((s.age + partial) / s.life, 0, 1);
						float a = Math.min(1, k / 0.12F) * Math.min(1, (1 - k) / 0.45F) * s.alpha;
						if (s.normal != null) {
							a = Math.min(1, (1 - k) / 0.6F) * s.alpha;   // l'anneau naît plein et s'efface en s'élargissant
						}
						if (a <= 0.01F) {
							continue;
						}
						float size = Mth.lerp(s.normal != null ? 1 - (1 - k) * (1 - k) : k, s.s0, s.s1);
						Vector3f c = new Vector3f((float) (Mth.lerp(partial, s.px, s.x) - cam.x), (float) (Mth.lerp(partial, s.py, s.y) - cam.y),
								(float) (Mth.lerp(partial, s.pz, s.z) - cam.z));
						if (c.lengthSquared() < 0.09F) {
							continue;   // collé à la caméra : cacherait tout l'écran
						}
						// (les flammes restent debout, pointe vers le haut ; les autres sprites tournent un peu sur eux-mêmes)
						Vector3f[] ax = s.normal != null ? oriented(s.normal, s.roll) : axes(c, s.tex == FLAME ? s.roll : s.roll + k * 0.6F);
						int color = argb(a, mix(s.c0, s.c1, k));
						sprite(vc, c, ax[0].mul(size), ax[1].mul(size), color);
					}
				});
			}
		}
	}

	// ================================================================== traînées de vitesse

	/** Traînée blanche : ruban tourné vers la caméra de a (queue, transparente) à b (tête). */
	static final class Streak {
		Vec3 a, b, pa, pb, v;
		final float width, alpha;
		final int life, rgb;
		int age;

		Streak(Vec3 a, Vec3 b, Vec3 v, float width, int life, float alpha, int rgb) {
			this.a = this.pa = a;
			this.b = this.pb = b;
			this.v = v;
			this.width = width;
			this.life = Math.max(1, life);
			this.alpha = alpha;
			this.rgb = rgb;
		}
	}

	static void streak(Vec3 a, Vec3 b, Vec3 v, float width, int life, float alpha) {
		streak(a, b, v, width, life, alpha, 0xFFFFFF);
	}

	/** Étincelle : petit trait lumineux qui file (toujours dessinée, même sans les lignes de vitesse). */
	static void spark(Vec3 a, Vec3 b, Vec3 v, float width, int life, float alpha, int rgb) {
		if (STREAKS.size() < MAX_STREAKS) {
			STREAKS.add(new Streak(a, b, v, width, life, alpha, rgb));
		}
	}

	/** Traînée colorée (rgb) : traînées de feu du Red Hawk. */
	static void streak(Vec3 a, Vec3 b, Vec3 v, float width, int life, float alpha, int rgb) {
		if (STREAKS.size() < MAX_STREAKS && GomuConfig.get().speedLines) {
			STREAKS.add(new Streak(a, b, v, width, life, alpha, rgb));
		}
	}

	private static void renderStreaks(LevelRenderContext ctx, Vec3 cam, float partial) {
		if (STREAKS.isEmpty()) {
			return;
		}
		List<Streak> snap = new ArrayList<>(STREAKS);
		ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), RenderTypes.entityTranslucentEmissive(STREAK), (pose, vc) -> {
			for (Streak s : snap) {
				float k = Mth.clamp((s.age + partial) / s.life, 0, 1);
				float alpha = s.alpha * (1 - k * k);
				if (alpha <= 0.02F) {
					continue;
				}
				Vec3 a = s.pa.lerp(s.a, partial).subtract(cam), b = s.pb.lerp(s.b, partial).subtract(cam);
				Vec3 axis = b.subtract(a);
				double len = axis.length();
				if (len < 1.0E-3) {
					continue;
				}
				Vec3 mid = a.add(b).scale(0.5);
				Vec3 side = axis.cross(mid);
				if (side.lengthSqr() < 1.0E-8) {
					continue;
				}
				side = side.normalize().scale(s.width * (1 - 0.4F * k));
				int color = argb(alpha, s.rgb);
				Vector3f p0 = vf(a.subtract(side)), p1 = vf(a.add(side)), p2 = vf(b.add(side)), p3 = vf(b.subtract(side));
				// u : 0 à la queue, 1 à la tête ; v : en travers
				v(vc, p0, color, 0, 0);
				v(vc, p1, color, 0, 1);
				v(vc, p2, color, 1, 1);
				v(vc, p3, color, 1, 0);
				v(vc, p3, color, 1, 0);
				v(vc, p2, color, 1, 1);
				v(vc, p1, color, 0, 1);
				v(vc, p0, color, 0, 0);
			}
		});
	}

	static Vector3f vf(Vec3 v) {
		return new Vector3f((float) v.x, (float) v.y, (float) v.z);
	}

	static int mix(int a, int b, float k) {
		int r = (int) Mth.lerp(k, a >> 16 & 255, b >> 16 & 255);
		int g = (int) Mth.lerp(k, a >> 8 & 255, b >> 8 & 255);
		int bl = (int) Mth.lerp(k, a & 255, b & 255);
		return r << 16 | g << 8 | bl;
	}

	static int argb(float a, int rgb) {
		return Mth.clamp((int) (a * 255.0F), 0, 255) << 24 | (rgb & 0xFFFFFF);
	}

	/** Axes d'un quadrilatère tourné vers la caméra (c relatif à la caméra). */
	static Vector3f[] axes(Vector3f c, float roll) {
		Vector3f f = new Vector3f(c).negate();
		if (f.lengthSquared() < 1.0E-6F) {
			f.set(0, 0, 1);
		}
		f.normalize();
		Vector3f right = new Vector3f(0, 1, 0).cross(f);
		if (right.lengthSquared() < 1.0E-6F) {
			right.set(1, 0, 0);
		}
		right.normalize();
		Vector3f up = new Vector3f(f).cross(right).normalize();
		return roll(right, up, roll);
	}

	/** Axes d'un quadrilatère perpendiculaire à n (anneaux d'air, ondes de choc). */
	static Vector3f[] oriented(Vec3 n, float roll) {
		Vec3 r = ElasticArmRenderer.perpOf(n);
		Vec3 u = n.cross(r).normalize();
		return roll(vf(r), vf(u), roll);
	}

	private static Vector3f[] roll(Vector3f right, Vector3f up, float roll) {
		float cs = Mth.cos(roll), sn = Mth.sin(roll);
		Vector3f r2 = new Vector3f(right).mul(cs).add(new Vector3f(up).mul(sn));
		Vector3f u2 = new Vector3f(up).mul(cs).sub(new Vector3f(right).mul(sn));
		return new Vector3f[] {r2, u2};
	}

	/** Quadrilatère double face (positions relatives à la caméra). */
	static void sprite(VertexConsumer vc, Vector3f c, Vector3f right, Vector3f up, int color) {
		Vector3f a = new Vector3f(c).sub(right).sub(up), b = new Vector3f(c).add(right).sub(up), d = new Vector3f(c).sub(right).add(up),
				e = new Vector3f(c).add(right).add(up);
		v(vc, a, color, 0, 1);
		v(vc, b, color, 1, 1);
		v(vc, e, color, 1, 0);
		v(vc, d, color, 0, 0);
		v(vc, d, color, 0, 0);
		v(vc, e, color, 1, 0);
		v(vc, b, color, 1, 1);
		v(vc, a, color, 0, 1);
	}

	static void v(VertexConsumer vc, Vector3f p, int color, float u, float w) {
		vc.addVertex(p.x, p.y, p.z).setColor(color).setUv(u, w).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(0, 1, 0);
	}
}
