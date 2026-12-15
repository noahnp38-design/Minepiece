package minepiece.noah.client.gomu.gear5;

import minepiece.noah.ability.gomu.gear5.Gear5;
import minepiece.noah.ability.gomu.gear5.Gear5Config;
import minepiece.noah.ability.gomu.gear5.Gear5EventPayload;
import minepiece.noah.ability.gomu.gear5.Gear5InputPayload;
import minepiece.noah.ability.gomu.gear5.Gear5Sounds;
import minepiece.noah.ability.gomu.gear5.Gear5State;
import minepiece.noah.ability.gomu.gear5.Gear5Timeline;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Locomotion du Gear 5 : chaque pas, saut et atterrissage creuse le sol élastique (calculé par chaque client pour chaque
 * joueur visible, sans paquet par pas). Pour le joueur local : charge du super saut (accroupi + saut), course sur les murs,
 * rebond sur les murs, rebond à l'atterrissage (saut maintenu), bouclier de terrain (main vide, clic droit maintenu vers le
 * sol). Le mouvement est appliqué localement (comme tout mouvement de joueur) ; le serveur valide et prévient les autres.
 */
public final class Gear5Steps {
	private Gear5Steps() {}

	// ================================================================== pas, sauts, atterrissages (tous les joueurs)

	static void step(Player p, boolean left, boolean sprint, float speed) {
		if (!Gear5Client.detailed(p)) {
			return;
		}
		Gear5Config c = Gear5Config.get();
		float r = p.yBodyRot * Mth.DEG_TO_RAD;
		double fx = -Mth.sin(r), fz = Mth.cos(r);
		double side = left ? -0.16 : 0.16;
		double x = p.getX() + Mth.cos(r) * side + fx * 0.25, z = p.getZ() + Mth.sin(r) * side + fz * 0.25;
		double y = p.getY();
		if (onWater(p)) {
			splash(p, x, y, z, sprint ? 10 : 5);
			return;
		}
		boolean local = p == Minecraft.getInstance().player;
		if (sprint) {
			// course : empreinte plus large et plus profonde (jusqu'à 2,5 / 0,35), qui laisse un sillage
			float k = Mth.clamp((speed - 0.2F) / 0.25F, 0.4F, 1.0F);
			ElasticTerrain.press(x, y, z, (float) (c.sprintFootRadius * k), (float) (c.sprintFootDepth * k), 0.08F, 0.2F, 0.65F);
			sound(p, Gear5Sounds.STEP_QUICK, local ? 0.45F : 0.3F, 0.9F + p.getRandom().nextFloat() * 0.2F);
		} else {
			ElasticTerrain.press(x, y, z, (float) c.walkFootRadius, (float) c.walkFootDepth, 0.10F, 0.18F, 0.50F);
			sound(p, Gear5Sounds.STEP, local ? 0.35F : 0.22F, 0.95F + p.getRandom().nextFloat() * 0.15F);
		}
	}

	static void jumped(Player p) {
		if (onWater(p)) {
			splash(p, p.getX(), p.getY(), p.getZ(), 8);
			return;
		}
		Gear5Config c = Gear5Config.get();
		// le sol s'est comprimé puis a renvoyé le joueur : creux bref et onde de rebond
		ElasticTerrain.Wave w = ElasticTerrain.press(p.getX(), p.getY(), p.getZ(), 2.2F, (float) c.jumpCompressDepth, 0.05F, 0.16F, 0.7F);
		w.overshoot = 0.4F;
		sound(p, Gear5Sounds.JUMP, 0.35F, 1.2F);
	}

	static void landed(Player p, double fall) {
		long now = p.level().getGameTime();
		if (fall < 1.2) {
			ElasticTerrain.press(p.getX(), p.getY(), p.getZ(), 1.6F, 0.14F, 0.07F, 0.2F, 0.6F);
			return;
		}
		Gear5Body.Body b = Gear5Body.peek(p.getId());
		if (b != null) {
			b.lastLanding = now;
		}
		if (onWater(p)) {
			splash(p, p.getX(), p.getY(), p.getZ(), 30);
			return;
		}
		double[] rd = Gear5Timeline.landing(fall);
		ElasticTerrain.bowl(p.getX(), p.getY(), p.getZ(), (float) rd[0], (float) rd[1], 0.0);
		dust(p, p.getX(), p.getY(), p.getZ(), (float) rd[0], (int) Math.min(40, 6 + fall));
		if (p == Minecraft.getInstance().player) {
			Gear5Camera.landing((float) fall);
			LocalPlayer lp = (LocalPlayer) p;
			// saut maintenu à l'impact : le sol renvoie le joueur (rebond plafonné)
			if (Gear5.active(lp) && Minecraft.getInstance().options.keyJump.isDown() && !lp.isShiftKeyDown() && fall >= 2.0) {
				Gear5Config c = Gear5Config.get();
				double impact = Math.sqrt(2.0 * 0.08 * fall);
				double vy = Math.min(c.landingReboundCap, impact * c.landingReboundShare);
				Vec3 v = lp.getDeltaMovement();
				lp.setDeltaMovement(v.x, Math.max(v.y, vy), v.z);
				sound(lp, Gear5Sounds.DECOMPRESS, 0.7F, 1.3F);
			}
		}
	}

	/** Pouls du sol au repos (toutes les 2 s). */
	static void idlePulse(Player p) {
		if (onWater(p)) {
			return;
		}
		ElasticTerrain.Wave w = ElasticTerrain.press(p.getX(), p.getY(), p.getZ(), 1.4F, 0.07F, 0.22F, 0.3F, 1.0F);
		w.ringShare = 0.5F;
		w.speed = 5.0F;
		sound(p, Gear5Sounds.DRUM, p == Minecraft.getInstance().player ? 0.18F : 0.1F, 1.25F);
	}

	/** Mouvement d'un autre joueur, prévenu par le serveur. */
	static void move(Player p, Gear5EventPayload e) {
		int kind = (int) e.a();
		switch (kind) {
			case Gear5EventPayload.MOVE_LANDING -> {
				Gear5Body.Body b = Gear5Body.peek(p.getId());
				long now = p.level().getGameTime();
				if (b == null || now - b.lastLanding > 10) {
					double[] rd = Gear5Timeline.landing(e.b());
					ElasticTerrain.bowl(e.x(), e.y(), e.z(), (float) rd[0], (float) rd[1], 0.0);
				}
			}
			case Gear5EventPayload.MOVE_SUPERJUMP -> superJumpFx(p, e.x(), e.y(), e.z(), e.b());
			case Gear5EventPayload.MOVE_WALLRUN, Gear5EventPayload.MOVE_WALLBOUNCE -> {
				Direction face = Direction.values()[Mth.clamp(e.seed(), 0, 5)];
				boolean bounce = kind == Gear5EventPayload.MOVE_WALLBOUNCE;
				Vec3 at = new Vec3(e.x(), e.y() + 0.9, e.z()).relative(face.getOpposite(), 0.35);
				ElasticTerrain.wall(at.x, at.y, at.z, face, bounce ? 2.2F : 1.3F, bounce ? 0.55F : 0.25F, bounce ? 0.9F : 0.5F);
				if (!bounce) {
					Gear5Body.wallRun(p, p.level().getGameTime() + 6);
				}
			}
			default -> {
			}
		}
	}

	static void superJumpFx(Player p, double x, double y, double z, float height) {
		float radius = 2.0F + height / 7.0F, depth = 0.35F + height / 45.0F;
		ElasticTerrain.bowl(x, y, z, radius, depth, 0.0);
		dust(p, x, y, z, radius, (int) Math.min(40, 8 + height));
		Gear5Fx.burst(p, new Vec3(x, y, z), 0.6F + height / 40.0F);
	}

	// ================================================================== joueur local

	private static boolean charging;
	private static long chargeStart;
	private static ElasticTerrain.Wave chargeWave;
	private static boolean shieldOn;
	private static long wallRunStart = -1, lastWallWave;
	private static int wallTicks;
	private static Vec3 lastVelocity = Vec3.ZERO;
	private static long lastBounce;

	/** Charge du super saut (0..1) pour la pose du joueur local. */
	static float localCharge() {
		Minecraft mc = Minecraft.getInstance();
		if (!charging || mc.level == null) {
			return 0.0F;
		}
		return Math.min(1.0F, (mc.level.getGameTime() - chargeStart) / 60.0F);
	}

	static boolean isCharging() {
		return charging;
	}

	static void clear() {
		charging = false;
		chargeWave = null;
		shieldOn = false;
		wallRunStart = -1;
		wallTicks = 0;
		lastVelocity = Vec3.ZERO;
	}

	/**
	 * Entrées du joueur local (fin de KeyboardInput.tick) : immobile pendant l'éveil et le début du passage ; pendant la
	 * charge du super saut, la touche de saut est retenue (le saut part au relâchement).
	 */
	public static Input filter(Input in) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return in;
		}
		if (Gear5.locked(mc.player)) {
			return Input.EMPTY;
		}
		if (charging) {
			return new Input(false, false, false, false, false, true, false);
		}
		return in;
	}

	public static boolean freezesMovement() {
		Minecraft mc = Minecraft.getInstance();
		return mc.player != null && (Gear5.locked(mc.player) || charging);
	}

	static void tickLocal(LocalPlayer p, Gear5State s, long now) {
		Minecraft mc = Minecraft.getInstance();
		boolean active = s.phase() == Gear5Timeline.ACTIVE;
		if (!active) {
			if (charging) {
				cancelCharge(p);
			}
			if (shieldOn) {
				shield(false);
			}
			wallRunStart = -1;
			lastVelocity = p.getDeltaMovement();
			return;
		}
		Gear5Config c = Gear5Config.get();
		boolean jump = mc.options.keyJump.isDown(), crouch = mc.options.keyShift.isDown();

		// ---- super saut : accroupi + saut maintenus, relâcher le saut pour partir
		if (!charging && jump && crouch && p.onGround() && s.ability() == Gear5Timeline.AB_NONE && mc.gui.screen() == null) {
			charging = true;
			chargeStart = now;
			chargeWave = ElasticTerrain.hold(p.getX(), p.getY(), p.getZ(), 2.4F, 0.9F, 3.0F);
			ClientPlayNetworking.send(new Gear5InputPayload(Gear5InputPayload.SUPERJUMP_CHARGE, 0.0F, 0.0F, 0.0F));
			Gear5Body.sound(p, Gear5Sounds.STRETCH, 0.8F, 0.7F);
		}
		if (charging) {
			int charge = (int) (now - chargeStart);
			if (chargeWave != null) {
				// le creux s'élargit pendant la charge
				chargeWave.setAmp(-(0.35F + 0.65F * Math.min(1.0F, charge / 60.0F)));
			}
			if (charge % 10 == 0 && charge > 0) {
				Gear5Body.sound(p, Gear5Sounds.STRETCH, 0.4F, 0.6F + charge / 120.0F);
			}
			if (!crouch || !p.onGround() || charge > 136) {
				cancelCharge(p);
			} else if (!jump) {
				releaseCharge(p, charge, now);
			}
		}

		// ---- bouclier de terrain : main vide, clic droit maintenu, regard vers le sol
		boolean wantShield = mc.options.keyUse.isDown() && p.getMainHandItem().isEmpty() && p.getXRot() >= 15.0F && mc.gui.screen() == null;
		if (wantShield && !shieldOn && p.onGround() && s.ability() == Gear5Timeline.AB_NONE) {
			shield(true);
		} else if (!wantShield && shieldOn) {
			shield(false);
		}

		// ---- course murale (3 s) et rebond sur les murs
		Vec3 v = p.getDeltaMovement();
		boolean forward = mc.options.keyUp.isDown();
		Direction wallFace = p.horizontalCollision ? wallFace(p) : null;
		boolean sprintKey = mc.options.keySprint.isDown() || p.isSprinting();
		if (wallFace != null && forward && sprintKey && !p.onGround() && !charging) {
			if (wallRunStart < 0) {
				wallRunStart = now;
				wallTicks = 0;
			}
			wallTicks++;
			if (wallTicks <= c.wallRunSeconds * 20.0) {
				// le long du mur, ou vers le haut si le regard monte ; la gravité est annulée
				Vec3 look = p.getLookAngle();
				Vec3 n = new Vec3(wallFace.getStepX(), 0, wallFace.getStepZ());
				Vec3 tangent = look.subtract(n.scale(look.dot(n))).multiply(1, 0, 1);
				double up = p.getXRot() < -25.0F ? 0.42 : 0.02;
				Vec3 along = tangent.lengthSqr() < 1.0E-4 ? Vec3.ZERO : tangent.normalize().scale(0.32);
				p.setDeltaMovement(along.x - n.x * 0.05, up, along.z - n.z * 0.05);
				p.resetFallDistance();
				Gear5Body.wallRun(p, now + 3);
				if (now - lastWallWave >= 5) {
					lastWallWave = now;
					Vec3 at = p.position().add(0, 0.9, 0).subtract(n.scale(p.getBbWidth() * 0.5 + 0.02));
					ElasticTerrain.wall(at.x, at.y, at.z, wallFace, 1.3F, 0.25F, 0.5F);
					ClientPlayNetworking.send(new Gear5InputPayload(Gear5InputPayload.WALL_RUN, 0.32F, (float) n.x, (float) n.z));
					Gear5Body.sound(p, Gear5Sounds.STEP_QUICK, 0.4F, 1.2F);
				}
				if (jump) {
					wallBounce(p, wallFace, Math.max(0.6, lastVelocity.horizontalDistance()), now);
				}
			}
		} else {
			if (wallRunStart >= 0 && (p.onGround() || wallFace == null)) {
				wallRunStart = -1;
			}
			// rebond : un mur heurté en l'air, vite
			double hs = lastVelocity.horizontalDistance();
			if (wallFace != null && !p.onGround() && hs > c.wallBounceSpeed && now - lastBounce > 6) {
				wallBounce(p, wallFace, hs, now);
			}
		}
		lastVelocity = p.getDeltaMovement();
	}

	private static void wallBounce(LocalPlayer p, Direction face, double speed, long now) {
		lastBounce = now;
		wallRunStart = -1;
		Vec3 n = new Vec3(face.getStepX(), 0, face.getStepZ());
		Vec3 v = lastVelocity;
		double into = Math.max(0.3, -v.dot(n));
		Vec3 tangent = v.subtract(n.scale(v.dot(n))).multiply(1, 0, 1);
		Vec3 out = n.scale(Math.min(1.6, into * 1.05 + 0.25)).add(tangent.scale(0.8));
		p.setDeltaMovement(out.x, Math.max(0.45, v.y + 0.35), out.z);
		p.resetFallDistance();
		Vec3 at = p.position().add(0, 0.9, 0).subtract(n.scale(p.getBbWidth() * 0.5 + 0.02));
		ElasticTerrain.wall(at.x, at.y, at.z, face, 2.2F, (float) Math.min(0.9, 0.3 + speed * 0.4), 0.9F);
		ClientPlayNetworking.send(new Gear5InputPayload(Gear5InputPayload.WALL_BOUNCE, (float) speed, (float) n.x, (float) n.z));
		Gear5Camera.kick(3.0F);
		Gear5Body.sound(p, Gear5Sounds.DECOMPRESS, 0.6F, 1.4F);
	}

	/** Face du mur touché (tournée vers le joueur), ou null. */
	private static Direction wallFace(LocalPlayer p) {
		Vec3 look = lastVelocity.lengthSqr() > 1.0E-4 ? lastVelocity : p.getLookAngle();
		Direction best = null;
		double bestDot = 0.0;
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockPos pos = BlockPos.containing(p.getX() + d.getStepX() * (p.getBbWidth() * 0.5 + 0.1), p.getY() + 0.6,
					p.getZ() + d.getStepZ() * (p.getBbWidth() * 0.5 + 0.1));
			BlockState st = p.level().getBlockState(pos);
			if (st.isAir() || st.getCollisionShape(p.level(), pos).isEmpty()) {
				continue;
			}
			double dot = look.x * d.getStepX() + look.z * d.getStepZ();
			if (dot > bestDot - 0.05) {
				bestDot = dot;
				best = d.getOpposite();
			}
		}
		return best;
	}

	private static void releaseCharge(LocalPlayer p, int charge, long now) {
		charging = false;
		if (chargeWave != null) {
			chargeWave.release(ElasticTerrain.now(0.0F));
			chargeWave = null;
		}
		ClientPlayNetworking.send(new Gear5InputPayload(Gear5InputPayload.SUPERJUMP_RELEASE, charge, 0.0F, 0.0F));
		if (charge < 6) {
			return;
		}
		double h = Gear5Timeline.superJumpHeight(Gear5Config.get().superJumpHeights, charge);
		Vec3 v = p.getDeltaMovement();
		p.setDeltaMovement(v.x * 1.5, velocityFor(h), v.z * 1.5);
		p.resetFallDistance();
		superJumpFx(p, p.getX(), p.getY(), p.getZ(), (float) h);
		Gear5Camera.superJump((float) h);
	}

	private static void cancelCharge(LocalPlayer p) {
		if (!charging) {
			return;
		}
		charging = false;
		if (chargeWave != null) {
			chargeWave.release(ElasticTerrain.now(0.0F));
			chargeWave = null;
		}
		ClientPlayNetworking.send(new Gear5InputPayload(Gear5InputPayload.SUPERJUMP_RELEASE, 0.0F, 0.0F, 0.0F));
	}

	/** Vitesse verticale (blocs / tick) qui fait monter de h blocs (gravité 0,08, frottement 0,98 par tick). */
	static double velocityFor(double h) {
		double lo = 0.0, hi = 6.0;
		for (int i = 0; i < 30; i++) {
			double mid = (lo + hi) * 0.5;
			if (peak(mid) < h) {
				lo = mid;
			} else {
				hi = mid;
			}
		}
		return hi;
	}

	private static double peak(double vy) {
		double y = 0.0;
		for (int i = 0; i < 400 && vy > 0.0; i++) {
			y += vy;
			vy = (vy - 0.08) * 0.98;
		}
		return y;
	}

	private static void shield(boolean on) {
		shieldOn = on;
		ClientPlayNetworking.send(new Gear5InputPayload(Gear5InputPayload.SHIELD, on ? 1.0F : 0.0F, 0.0F, 0.0F));
	}

	// ================================================================== outils

	static boolean onWater(Player p) {
		BlockPos below = BlockPos.containing(p.getX(), p.getY() - 0.2, p.getZ());
		return p.level().getFluidState(below).is(FluidTags.WATER) && !p.isInWater();
	}

	private static void splash(Player p, double x, double y, double z, int count) {
		var level = p.level();
		for (int i = 0; i < count; i++) {
			double a = p.getRandom().nextDouble() * Math.PI * 2.0, d = p.getRandom().nextDouble() * 0.8;
			level.addParticle(ParticleTypes.SPLASH, x + Math.cos(a) * d, y + 0.05, z + Math.sin(a) * d, Math.cos(a) * 0.1, 0.25, Math.sin(a) * 0.1);
		}
		level.addParticle(ParticleTypes.BUBBLE_POP, x, y + 0.05, z, 0.0, 0.05, 0.0);
		sound(p, Gear5Sounds.STEP_QUICK, 0.3F, 1.5F);
	}

	/** Poussière du vrai bloc de surface, projetée en anneau (complément des ondes du sol). */
	static void dust(Player p, double x, double y, double z, float radius, int count) {
		var level = p.level();
		BlockPos below = BlockPos.containing(x, y - 0.5, z);
		BlockState st = level.getBlockState(below);
		if (st.isAir()) {
			return;
		}
		for (int i = 0; i < count; i++) {
			double a = p.getRandom().nextDouble() * Math.PI * 2.0, d = radius * (0.4 + 0.6 * p.getRandom().nextDouble());
			level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, st), x + Math.cos(a) * d, y + 0.1, z + Math.sin(a) * d,
					Math.cos(a) * 0.15, 0.3 + p.getRandom().nextDouble() * 0.3, Math.sin(a) * 0.15);
		}
	}

	static void sound(Player p, net.minecraft.sounds.SoundEvent s, float volume, float pitch) {
		Gear5Body.sound(p, s, volume, pitch);
	}
}
