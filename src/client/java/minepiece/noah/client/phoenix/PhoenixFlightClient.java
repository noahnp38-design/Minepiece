package minepiece.noah.client.phoenix;

import minepiece.noah.ability.phoenix.PhoenixAnim;
import minepiece.noah.ability.phoenix.PhoenixState;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.network.PhoenixFlightPayload;
import minepiece.noah.network.PhoenixFxPayload;
import minepiece.noah.particle.ModParticles;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Contrôleur de vol du phénix (joueur local) : c'est le client qui déplace son joueur (comme en vanilla), le serveur
 * valide le mode, l'endurance et la vitesse (PhoenixAbilities). Pas de vol créatif : physique propre avec inertie.
 *
 * Aucune touche à lui : tout passe par les touches normales du jeu. Double appui sur Saut = décoller, et en vol couper
 * le vol (comme le vol créatif ; la chute qui suit est amortie jusqu'au sol) ; Saut = monter ; S'accroupir = descendre ;
 * Avancer = vol ; Sprint = vol rapide ; lâcher Avancer en vitesse = plané (on glisse sur sa lancée) ; regarder vers le
 * bas en avançant = piqué ; Reculer en vitesse = freinage, puis vol sur place ; toucher le sol = atterrissage.
 * États : au sol, décollage (accroupi puis deux battements), montée, vol normal, rapide, plané (perte d'altitude
 * progressive), virages avec roulis, piqué, freinage, atterrissage.
 */
public final class PhoenixFlightClient {
	/** Plané automatique : vitesse horizontale (blocs par tick) pour s'y mettre en lâchant Avancer, et pour en sortir. */
	private static final double GLIDE_ENTER = 0.3, GLIDE_EXIT = 0.2;

	private static boolean flying;      // vol local (prédit, confirmé par le serveur)
	private static boolean gliding;     // plané automatique en cours (hystérésis entre GLIDE_ENTER et GLIDE_EXIT)
	private static int sentMode = -1;
	private static int sendCooldown;
	private static int jumpTapTimer;
	private static boolean jumpWasDown;
	private static int takeoffTicks;
	private static int pendingTicks;    // attente de la confirmation du serveur
	private static int groundTicks;
	private static int cutTicks;        // vol coupé par le joueur : délai avant de relire l'état du serveur
	// Hoo-in : chute en météore (en vol, ou après le bond depuis le sol)
	private static boolean diving;
	private static Vec3 diveTarget;
	private static int diveEntity = -1;
	private static float diveSpeed;
	private static int diveTicks;
	/** Ongle : la « chute » est une ruée (départ rapide, presque à plat, ailes rabattues). */
	private static boolean dashing;
	// roulis de la caméra
	private static float roll, rollO;
	private static float lastYaw;
	private static Vec3 cmd;

	private PhoenixFlightClient() {}

	/** Tests visuels automatisés : décoller / couper le vol (comme un double Saut), plané forcé. */
	public static boolean testTakeoff, testGlide;

	public static boolean flying() {
		return flying;
	}

	/** Roulis de la caméra (degrés), léger : jamais plus de 6°. */
	public static float cameraRoll(float partial) {
		return Mth.lerp(partial, rollO, roll);
	}

	static void receive(PhoenixFxPayload p) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (player == null) return;
		if (p.kind() == PhoenixFxPayload.HOOIN_DIVE || p.kind() == PhoenixFxPayload.ONGLE_DASH) {
			diving = true;
			dashing = p.kind() == PhoenixFxPayload.ONGLE_DASH;
			diveTarget = new Vec3(p.x(), p.y(), p.z());
			diveEntity = p.owner();
			diveSpeed = p.a();
			diveTicks = 0;
		} else if (p.kind() == PhoenixFxPayload.HOOIN_REBOUND) {
			diving = false;
			dashing = false;
			if (p.b() > 0.5F || p.vy() != 0) {
				player.setDeltaMovement(p.vx(), p.vy(), p.vz());
				cmd = player.getDeltaMovement();
			}
		}
	}

	/**
	 * Hoo-in : un pas de la chute en météore. Départ presque à l'arrêt (sommet du bond, ou vol), puis forte accélération
	 * vers la cible (créature suivie, ou point au sol) jusqu'à la vitesse maximale ; le serveur détecte l'impact.
	 */
	private static Vec3 meteor(Minecraft mc, LocalPlayer player, Vec3 v) {
		diveTicks++;
		Vec3 target = diveTarget;
		if (diveEntity >= 0) {
			Entity e = mc.level.getEntity(diveEntity);
			if (e != null && e.isAlive()) target = e.position().add(0, e.getBbHeight() * 0.5, 0);
		}
		if (dashing && diveEntity >= 0) target = target.subtract(0, 0.9, 0);    // Ongle : le corps (pas les pieds) vise la créature
		Vec3 to = target.subtract(player.position());
		// Ongle : départ en trombe (élan d'un battement), Hoo-in : départ presque à l'arrêt puis forte accélération
		double speed = dashing ? Math.min(diveSpeed, 1.1 + diveTicks * 0.35) : Math.min(diveSpeed, 0.7 + diveTicks * 0.18);
		Vec3 want = to.lengthSqr() < 1.0E-4 ? v : to.normalize().scale(speed);
		v = v.add(want.subtract(v).scale(dashing ? 0.65 : 0.5));
		if (diveTicks > (dashing ? PhoenixAnim.ONGLE_DASH_MAX + 6 : PhoenixAnim.HOOIN_AIR_MAX + 10)) {
			diving = false;
			dashing = false;
		}
		return v;
	}

	/** Vrai pendant la chute en météore du Hoo-in (joueur local). */
	public static boolean meteorFalling() {
		return diving;
	}

	public static void reset() {
		flying = false;
		gliding = false;
		cutTicks = 0;
		jumpTapTimer = 0;
		sentMode = -1;
		diving = false;
		cmd = null;
		takeoffTicks = 0;
		pendingTicks = 0;
		roll = rollO = 0;
	}

	/** Fin du vol voulue par le joueur (double Saut, ou sol touché) : le serveur n'a pas encore suivi, on ne le relit pas tout de suite. */
	private static void land() {
		flying = false;
		gliding = false;
		cutTicks = 10;
		send(PhoenixAnim.FLY_NONE);
	}

	private static void send(int mode) {
		if (mode != sentMode && (sendCooldown <= 0 || mode == PhoenixAnim.FLY_NONE)) {
			ClientPlayNetworking.send(new PhoenixFlightPayload(mode));
			sentMode = mode;
			sendCooldown = 3;
		}
	}

	public static void tick(Minecraft mc) {
		LocalPlayer player = mc.player;
		rollO = roll;
		if (sendCooldown > 0) sendCooldown--;
		if (player == null || mc.level == null) {
			reset();
			return;
		}
		PhoenixState s = player.getAttached(ModAttachments.PHOENIX);
		boolean canForm = s != null && (s.form() == PhoenixAnim.HYBRID || s.form() == PhoenixAnim.PHOENIX)
				&& !player.isSpectator() && !player.isPassenger() && !player.isInWater() && !player.isInLava();
		Options o = mc.options;
		boolean noScreen = mc.gui.screen() == null;

		// ---- double appui sur Saut : décoller, ou en vol couper le vol (comme le vol créatif)
		boolean jump = o.keyJump.isDown() && noScreen;
		boolean takeoffPressed = false;
		if (testTakeoff) {
			testTakeoff = false;
			takeoffPressed = true;
		}
		if (jump && !jumpWasDown) {
			if (jumpTapTimer > 0) {
				takeoffPressed = true;
				jumpTapTimer = 0;     // un 3e appui rapide ne recompte pas : il faut un nouveau double appui
			} else {
				jumpTapTimer = 7;
			}
		}
		jumpWasDown = jump;
		if (jumpTapTimer > 0) jumpTapTimer--;

		if (!canForm) {
			if (flying) {
				flying = false;
				send(PhoenixAnim.FLY_NONE);
			}
			diving = false;
			sentMode = flying ? sentMode : -1;
			roll *= 0.8F;
			return;
		}
		// ---- ultime : le scénario du combo pilote le joueur (PhoenixUlt) ; ensuite le vol reprend, sur place
		Vec3 ult = PhoenixUltClient.drive(mc, player, s);
		if (ult != null) {
			flying = true;
			pendingTicks = 12;
			takeoffTicks = 0;
			diving = false;
			dashing = false;
			if (player.getAbilities().flying && !player.isCreative()) player.getAbilities().flying = false;
			player.setDeltaMovement(ult);
			cmd = ult;
			player.resetFallDistance();
			double h = Math.sqrt(ult.x * ult.x + ult.z * ult.z);
			send(ult.y < -0.6 && -ult.y > h ? PhoenixAnim.FLY_DIVE : ult.length() > 0.45 ? PhoenixAnim.FLY_FAST : PhoenixAnim.FLY_HOVER);
			roll *= 0.8F;
			return;
		}
		if (takeoffPressed && noScreen) {
			if (!flying) {
				flying = true;
				takeoffTicks = PhoenixAnim.TAKEOFF_TICKS;
				pendingTicks = 12;
				groundTicks = 0;
				Vec3 v = player.getDeltaMovement();
				player.setDeltaMovement(v.x * 0.5, 0.62, v.z * 0.5);
				cmd = player.getDeltaMovement();
				send(PhoenixAnim.FLY_CLIMB);
			} else if (!diving) {
				land();                   // couper le vol : on se laisse descendre (le serveur amortit la chute jusqu'au sol)
			}
		}
		if (cutTicks > 0) cutTicks--;
		// le serveur a refusé / coupé le vol
		if (flying && !s.flying()) {
			if (pendingTicks > 0) {
				pendingTicks--;
			} else {
				flying = false;
				sentMode = -1;
			}
		}
		if (!flying && s.flying() && cutTicks <= 0) {
			flying = true;            // reconnexion, état imposé par le serveur
		}
		if (!flying) {
			if (diving) {
				// Hoo-in lancé du sol : après le bond, chute en météore (même contrôle qu'en vol, gravité annulée)
				Vec3 v = cmd == null ? player.getDeltaMovement() : cmd;
				Vec3 moved = player.position().subtract(player.xo, player.yo, player.zo);
				if (player.horizontalCollision) v = new Vec3(moved.x, v.y, moved.z);
				v = meteor(mc, player, v);
				player.setDeltaMovement(v);
				cmd = v;
				player.resetFallDistance();
				roll *= 0.8F;
				return;
			}
			cmd = null;
			roll *= 0.8F;
			return;
		}
		player.resetFallDistance();
		if (player.getAbilities().flying && !player.isCreative()) {
			player.getAbilities().flying = false;
		}

		// ---- endurance (synchronisée) : épuisé = plané seulement
		Integer st = player.getAttached(ModAttachments.PHOENIX_STAMINA);
		boolean exhausted = st != null && st >= 2000;
		boolean full = s.form() == PhoenixAnim.PHOENIX;
		float mastery = PhoenixAnim.mastery(ModAttachments.level(player).level());
		// vitesse commandée : on repart de NOTRE vitesse du tick précédent (le jeu y a ajouté gravité et frottement de l air,
		// qu on annule), corrigée seulement par les collisions réelles
		Vec3 v = cmd == null ? player.getDeltaMovement() : cmd;
		Vec3 moved = player.position().subtract(player.xo, player.yo, player.zo);
		if (player.horizontalCollision) v = new Vec3(moved.x, v.y, moved.z);
		if (player.verticalCollision && v.y < 0) v = new Vec3(v.x, Math.max(v.y, moved.y), v.z);
		Vec3 look = player.getLookAngle();
		float yawRad = player.getYRot() * Mth.DEG_TO_RAD;
		Vec3 fwdH = new Vec3(-Mth.sin(yawRad), 0, Mth.cos(yawRad));
		Vec3 right = new Vec3(-fwdH.z, 0, fwdH.x);
		double fwd = noScreen ? (o.keyUp.isDown() ? 1 : 0) - (o.keyDown.isDown() ? 1 : 0) : 0;
		double strafe = noScreen ? (o.keyRight.isDown() ? 1 : 0) - (o.keyLeft.isDown() ? 1 : 0) : 0;
		boolean up = jump, down = noScreen && o.keyShift.isDown();
		boolean sprint = noScreen && o.keySprint.isDown();
		// plané automatique : Avancer lâché en vitesse, sans monter ni descendre ; on glisse sur sa lancée jusqu'à ce que la
		// vitesse retombe (Reculer freine), puis vol sur place
		double hSpeed = Math.sqrt(v.x * v.x + v.z * v.z);
		gliding = !diving && takeoffTicks <= 0 && fwd == 0 && !up && !down && hSpeed > (gliding ? GLIDE_EXIT : GLIDE_ENTER);
		boolean glide = gliding || testGlide;
		double cruise = full ? 0.72 : 0.55, fast = full ? 1.45 : 1.05;
		double resp = (full ? 0.075 : 0.095) * (1.0 + 0.5 * mastery);      // maniabilité (inertie)
		int mode;

		if (diving) {
			// ---- Hoo-in : chute en météore vers la cible ; Ongle : ruée ailes rabattues
			v = meteor(mc, player, v);
			mode = dashing ? PhoenixAnim.FLY_FAST : PhoenixAnim.FLY_DIVE;
		} else if (takeoffTicks > 0) {
			// ---- décollage : accroupi puis deux battements puissants (impulsions)
			takeoffTicks--;
			int t = PhoenixAnim.TAKEOFF_TICKS - takeoffTicks;
			double vy = t < 4 ? 0.55 : t == 9 || t == 15 ? 0.58 : Math.max(v.y * 0.86, 0.18);
			v = new Vec3(v.x * 0.9 + fwdH.x * fwd * 0.04, vy, v.z * 0.9 + fwdH.z * fwd * 0.04);
			mode = PhoenixAnim.FLY_CLIMB;
		} else if (glide || exhausted) {
			// ---- plané : pas de poussée, perte d'altitude progressive, le regard oriente la trajectoire
			double h = Math.sqrt(v.x * v.x + v.z * v.z);
			h = Math.max(exhausted || testGlide ? 0.28 : 0.0, h * 0.996);     // épuisé : plané forcé, jamais à l'arrêt
			Vec3 dir = new Vec3(v.x, 0, v.z).lengthSqr() > 1.0E-4 ? new Vec3(v.x, 0, v.z).normalize() : fwdH;
			dir = dir.add(fwdH.subtract(dir).scale(0.06)).normalize();
			double sink = look.y < -0.35 ? -0.35 + look.y * 0.3 : -0.085;
			double vy = v.y + (sink - v.y) * 0.08;
			if (look.y < -0.35) h = Math.min(fast, h + 0.02);       // on gagne de la vitesse en piquant
			v = new Vec3(dir.x * h, vy, dir.z * h);
			mode = look.y < -0.55 ? PhoenixAnim.FLY_DIVE : PhoenixAnim.FLY_GLIDE;
		} else if (fwd > 0) {
			boolean dive = look.y < -0.55;
			double target = dive ? Math.min(2.0, Math.max(v.length(), cruise) + 0.06) : sprint ? fast : cruise;
			Vec3 dir = dive ? look : new Vec3(look.x, Mth.clamp(look.y, -0.55, 0.65), look.z).normalize();
			Vec3 want = dir.scale(target).add(right.scale(strafe * cruise * 0.35));
			if (up) want = want.add(0, 0.32, 0);
			if (down) want = want.add(0, -0.32, 0);
			v = v.add(want.subtract(v).scale(dive ? resp * 1.5 : resp));
			mode = dive ? PhoenixAnim.FLY_DIVE : sprint ? PhoenixAnim.FLY_FAST : up ? PhoenixAnim.FLY_CLIMB : PhoenixAnim.FLY_CRUISE;
		} else if (fwd < 0 && Math.sqrt(v.x * v.x + v.z * v.z) > 0.3) {
			// ---- freinage : ailes en avant
			v = new Vec3(v.x * 0.84, v.y * 0.84 + 0.01, v.z * 0.84);
			mode = PhoenixAnim.FLY_BRAKE;
		} else {
			// ---- vol stationnaire : battements sur place
			double vy = up ? 0.42 : down ? -0.42 : Mth.sin(player.tickCount * 0.3F) * 0.03;
			Vec3 want = right.scale(strafe * 0.25).add(fwdH.scale(fwd * 0.2)).add(0, vy, 0);
			v = v.add(want.subtract(v).scale(0.22));
			mode = up ? PhoenixAnim.FLY_CLIMB : PhoenixAnim.FLY_HOVER;
		}
		double len = v.length();
		if (len > 2.4) v = v.scale(2.4 / len);
		player.setDeltaMovement(v);
		cmd = v;
		if (diving) player.resetFallDistance();

		// ---- atterrissage : au sol sans monter
		if (player.onGround() && takeoffTicks <= 0 && !up && !diving) {
			if (++groundTicks > 2) {
				land();
				return;
			}
		} else {
			groundTicks = 0;
		}
		send(mode);

		// ---- roulis (caméra très léger, pas de nausée)
		float yaw = player.getYRot();
		float turn = Mth.wrapDegrees(yaw - lastYaw);
		lastYaw = yaw;
		float target = Mth.clamp(turn * 0.5F, -6.0F, 6.0F) * (mode == PhoenixAnim.FLY_HOVER ? 0.3F : 1.0F);
		roll += (target - roll) * 0.15F;

		// ---- plumes qui s'échappent en vol rapide
		// (pas pendant le météore du Hoo-in : la caméra qui suit les traverserait, énormes)
		if (!diving && (mode == PhoenixAnim.FLY_FAST || mode == PhoenixAnim.FLY_DIVE) && player.tickCount % 3 == 0) {
			mc.level.addParticle(ModParticles.PHOENIX_FEATHER, player.getX(), player.getY() + 0.9, player.getZ(), -v.x * 0.1, 0.02, -v.z * 0.1);
		}
	}
}
