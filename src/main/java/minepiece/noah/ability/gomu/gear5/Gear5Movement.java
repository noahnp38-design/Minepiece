package minepiece.noah.ability.gomu.gear5;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Déplacements du Gear 5 côté serveur. Le mouvement d'un joueur est calculé par son client (réactivité du saut, de la
 * course murale, du rebond) ; le serveur valide, applique le gameplay (entités soulevées à l'atterrissage, repoussées au
 * super saut, chute sans dégâts) et rediffuse les gestes aux témoins. Les pas, eux, sont recalculés par chaque client à
 * partir de l'animation observée : aucun paquet par pas.
 */
public final class Gear5Movement {
	private Gear5Movement() {}

	private static final class Track {
		double peakY = Double.NaN;
		boolean wasOnGround = true;
		long superJumpStart = -1;
		long lastWallEvent;
	}

	private static final Map<UUID, Track> TRACKS = new HashMap<>();

	static void init() {}

	static void forget(ServerPlayer p) {
		TRACKS.remove(p.getUUID());
	}

	/** Le joueur peut flotter longtemps (super saut de 35 blocs, course murale) sans être expulsé pour vol. */
	public static boolean allowsFloating(ServerPlayer p) {
		return Gear5.transformed(p);
	}

	/**
	 * Course sur l'eau : au-dessus d'une vitesse horizontale, la surface de l'eau porte le joueur transformé (dépressions et
	 * éclaboussures dessinées côté client). En dessous, la faiblesse du fruit face à l'eau revient : il coule.
	 */
	public static boolean canRunOnWater(LivingEntity e, FluidState fluid) {
		if (!(e instanceof Player p) || !fluid.is(FluidTags.WATER) || p.isShiftKeyDown() || !Gear5.active(p)) {
			return false;
		}
		// vitesse : la plus grande de l'élan (après frottement) et du déplacement réel du dernier tick
		Vec3 v = p.getDeltaMovement();
		double dx = p.getX() - p.xo, dz = p.getZ() - p.zo;
		double speed = Math.max(Math.sqrt(v.x * v.x + v.z * v.z), Math.sqrt(dx * dx + dz * dz));
		if (p.level().isClientSide()) {
			return speed >= Gear5Config.get().waterRunSpeed && p.isSprinting();
		}
		return p.isSprinting();
	}

	static void tick(ServerLevel level, ServerPlayer p, long now) {
		Track t = TRACKS.computeIfAbsent(p.getUUID(), id -> new Track());
		boolean ground = p.onGround();
		if (!ground) {
			t.peakY = Double.isNaN(t.peakY) ? p.getY() : Math.max(t.peakY, p.getY());
		} else if (!t.wasOnGround && !Double.isNaN(t.peakY)) {
			double fall = t.peakY - p.getY();
			if (fall >= 1.5) {
				land(level, p, fall);
			}
			t.peakY = Double.NaN;
		} else {
			t.peakY = Double.NaN;
		}
		t.wasOnGround = ground;
		p.resetFallDistance();
		if (t.superJumpStart >= 0 && now - t.superJumpStart > 140) {
			t.superJumpStart = -1;   // charge abandonnée
			Gear5Abilities.clearAbility(p, Gear5Timeline.AB_SUPERJUMP);
		}
	}

	/** Atterrissage : le bol de terrain soulève les entités proches selon leur distance. */
	private static void land(ServerLevel level, ServerPlayer p, double fall) {
		double[] rd = Gear5Timeline.landing(fall);
		double radius = rd[0];
		Vec3 c = p.position();
		for (Entity e : level.getEntities(p, new AABB(c, c).inflate(radius, 2.5, radius))) {
			if (e.isSpectator() || !e.onGround()) {
				continue;
			}
			double d = Math.sqrt(e.distanceToSqr(c.x, e.getY(), c.z));
			if (d > radius) {
				continue;
			}
			double f = (1.0 - d / radius);
			e.push(0.0, 0.12 + rd[1] * 0.35 * f, 0.0);
			e.needsSync = true;
		}
		Gear5.sound(level, c, Gear5Sounds.LANDING, (float) Math.min(2.5, 0.5 + fall / 12.0), (float) Math.max(0.55, 1.1 - fall / 60.0));
		Gear5.send(level, p, p, new Gear5EventPayload(Gear5EventPayload.MOVE, p.getId(), c.x, c.y, c.z, Gear5EventPayload.MOVE_LANDING,
				(float) fall, 0.0F, level.getGameTime(), 1), c);
	}

	/** Gestes envoyés par le client du joueur. */
	static void input(ServerPlayer p, Gear5InputPayload in) {
		if (!(p.level() instanceof ServerLevel level) || !p.isAlive()) {
			return;
		}
		Gear5State s = Gear5.state(p);
		if (in.kind() == Gear5InputPayload.SHIELD) {
			Gear5Abilities.shield(level, p, in.a() > 0.5F);
			return;
		}
		if (s.phase() != Gear5Timeline.ACTIVE) {
			return;
		}
		Track t = TRACKS.computeIfAbsent(p.getUUID(), id -> new Track());
		long now = level.getGameTime();
		Vec3 c = p.position();
		switch (in.kind()) {
			case Gear5InputPayload.SUPERJUMP_CHARGE -> {
				if (s.ability() == Gear5Timeline.AB_NONE) {
					t.superJumpStart = now;
					Gear5.setState(p, s.withAbility(Gear5Timeline.AB_SUPERJUMP, now, 0));
				}
			}
			case Gear5InputPayload.SUPERJUMP_RELEASE -> {
				if (t.superJumpStart < 0) {
					return;
				}
				int serverCharge = (int) (now - t.superJumpStart);
				int charge = Math.max(0, Math.min((int) in.a(), serverCharge + 4));
				t.superJumpStart = -1;
				Gear5Abilities.clearAbility(p, Gear5Timeline.AB_SUPERJUMP);
				if (charge < 6) {
					return;
				}
				double h = Gear5Timeline.superJumpHeight(Gear5Config.get().superJumpHeights, charge);
				Gear5.push(level, p, Math.min(8.0, 2.0 + h / 6.0), 0.5 + h / 50.0, 0.25);
				Gear5.sound(level, c, Gear5Sounds.JUMP, (float) Math.min(2.0, 0.8 + h / 25.0), (float) Math.max(0.6, 1.2 - h / 80.0));
				Gear5.send(level, p, p, new Gear5EventPayload(Gear5EventPayload.MOVE, p.getId(), c.x, c.y, c.z,
						Gear5EventPayload.MOVE_SUPERJUMP, (float) h, charge, now, 1), c);
			}
			case Gear5InputPayload.WALL_RUN, Gear5InputPayload.WALL_BOUNCE -> {
				if (now - t.lastWallEvent < 4) {
					return;
				}
				t.lastWallEvent = now;
				Direction face = Direction.getApproximateNearest(in.b(), 0.0F, in.c());
				int move = in.kind() == Gear5InputPayload.WALL_RUN ? Gear5EventPayload.MOVE_WALLRUN : Gear5EventPayload.MOVE_WALLBOUNCE;
				if (move == Gear5EventPayload.MOVE_WALLBOUNCE) {
					Gear5.sound(level, c, Gear5Sounds.LANDING, 1.0F, 1.3F);
				}
				Gear5.send(level, p, p, new Gear5EventPayload(Gear5EventPayload.MOVE, p.getId(), c.x, c.y, c.z, move,
						Math.min(3.0F, Math.abs(in.a())), 0.0F, now, face.ordinal()), c);
			}
			default -> {
			}
		}
	}
}
