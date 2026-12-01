package minepiece.noah.client.soru;

import minepiece.noah.ability.soru.SoruAbilities;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Soru Soru no Mi, W du kit Zeus (Nuage de Zeus) : pilotage du joueur monté sur Zeus (le mouvement du joueur est décidé
 * par son client). Touches de déplacement = avancer / reculer / pas de côté dans la direction du regard (on monte ou on
 * descend en regardant vers le haut ou le bas), Saut = monter, Accroupi = descendre, Sprint = plus vite ; sans touche,
 * Zeus reste en l'air en flottant doucement. Inertie : on part de la vitesse commandée au tick précédent (le jeu y ajoute
 * gravité et frottement, qu'on annule), corrigée seulement par les collisions.
 */
public final class SoruRideClient {
	static final double CRUISE = 0.62, FAST = 1.05, RESP = 0.14, MAX = 1.6;
	private static Vec3 cmd;

	private SoruRideClient() {}

	public static void tick(Minecraft mc) {
		LocalPlayer player = mc.player;
		if (player == null || !SoruAbilities.riding(player) || player.isSpectator()) {
			cmd = null;
			return;
		}
		Options o = mc.options;
		boolean noScreen = mc.gui.screen() == null;
		Vec3 v = cmd == null ? player.getDeltaMovement() : cmd;
		Vec3 moved = player.position().subtract(player.xo, player.yo, player.zo);
		if (player.horizontalCollision) {
			v = new Vec3(moved.x, v.y, moved.z);
		}
		if (player.verticalCollision) {
			v = new Vec3(v.x, v.y < 0 ? Math.max(v.y, moved.y) : Math.min(v.y, moved.y), v.z);
		}
		float yawRad = player.getYRot() * Mth.DEG_TO_RAD;
		Vec3 fwdH = new Vec3(-Mth.sin(yawRad), 0, Mth.cos(yawRad));
		Vec3 right = new Vec3(-fwdH.z, 0, fwdH.x);
		Vec3 look = player.getLookAngle();
		double fwd = noScreen ? (o.keyUp.isDown() ? 1 : 0) - (o.keyDown.isDown() ? 1 : 0) : 0;
		double strafe = noScreen ? (o.keyRight.isDown() ? 1 : 0) - (o.keyLeft.isDown() ? 1 : 0) : 0;
		boolean up = noScreen && o.keyJump.isDown(), down = noScreen && o.keyShift.isDown();
		boolean sprint = noScreen && o.keySprint.isDown();
		double speed = sprint ? FAST : CRUISE;
		// avant : dans la direction du regard (pente limitée) ; côté : à plat
		Vec3 dir = new Vec3(look.x, Mth.clamp(look.y, -0.7, 0.7), look.z);
		dir = dir.lengthSqr() < 1.0E-6 ? fwdH : dir.normalize();
		Vec3 want = dir.scale(fwd * speed).add(right.scale(strafe * speed * 0.75));
		double vy = (up ? 0.45 : 0) - (down ? 0.45 : 0);
		if (fwd == 0 && !up && !down) {
			vy += Mth.sin(player.tickCount * 0.15F) * 0.025;     // flotte sur place
		}
		want = want.add(0, vy, 0);
		v = v.add(want.subtract(v).scale(RESP));
		double len = v.length();
		if (len > MAX) {
			v = v.scale(MAX / len);
		}
		player.setDeltaMovement(v);
		player.resetFallDistance();
		cmd = v;
	}
}
