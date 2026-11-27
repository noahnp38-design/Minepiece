package minepiece.noah.client;

import minepiece.noah.ability.moku.MokuLogia;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.particle.ModParticles;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * Effet Logia vu par le joueur touché lui-même. Le serveur ne lui envoie pas les particules proches de ses yeux (elles
 * couvriraient sa vue, voir MokuLogia) : c'est ici qu'il voit son corps devenir son élément, à sa façon.
 * - 1re personne : coup au torse, ses mains se dissolvent (elles disparaissent, voir FirstPersonMokuMixin) dans l'élément
 *   puis se reforment ; coup à la tête, l'élément s'échappe sur les bords de l'écran ; coup aux jambes, il s'échappe en
 *   bas de l'écran.
 * - 3e personne : la partie touchée de son corps se change en élément, comme les autres joueurs le voient.
 */
public final class LogiaHitFx {
	private static long lastTick = Long.MIN_VALUE;

	private LogiaHitFx() {}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(LogiaHitFx::tick);
	}

	/** Vrai pendant la dissolution du torse du joueur : ses mains ne sont plus que l'élément (1re personne). */
	public static boolean armsDissolved(LocalPlayer p, float partial) {
		if (MokuLogia.part(p) != MokuLogia.TORSO || MokuLogia.particle(p.getAttached(ModAttachments.FRUIT), 0) == null) {
			return false;
		}
		float t = MokuLogia.elapsed(p, partial);
		return t >= 0.0F && t < MokuLogia.DISSOLVE;
	}

	private static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		ClientLevel level = mc.level;
		if (p == null || level == null || mc.isPaused() || minepiece.noah.ability.moku.MokuAbilities.spectatorView) {
			return;   // (spectatorView : tournage des vidéos, le serveur envoie déjà tout au joueur filmé)
		}
		Long v = p.getAttached(ModAttachments.MOKU_LOGIA);
		long now = level.getGameTime();
		if (v == null || now == lastTick) {
			return;   // une seule fois par tick de jeu (rien quand le monde est figé)
		}
		lastTick = now;
		int part = (int) (v & 3L);
		long age = now - (v >> 2);
		DevilFruit fruit = p.getAttached(ModAttachments.FRUIT);
		if (part == MokuLogia.NONE || age < 0 || age > MokuLogia.DISSOLVE - 3 || MokuLogia.particle(fruit, 0) == null) {
			return;
		}
		if (mc.options.getCameraType().isFirstPerson()) {
			firstPerson(level, p, fruit, part, (int) age);
		} else {
			body(level, p, fruit, part, (int) age);
		}
	}

	/** Vue à la 1re personne : l'élément aux mains, au bord ou au bas de l'écran, selon la partie touchée. */
	private static void firstPerson(ClientLevel level, LocalPlayer p, DevilFruit fruit, int part, int age) {
		RandomSource r = level.getRandom();
		Vec3 eye = p.getEyePosition();
		Vec3 look = p.getViewVector(1.0F);
		Vec3 right = look.cross(new Vec3(0, 1, 0));
		right = right.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : right.normalize();
		Vec3 up = right.cross(look).normalize();
		Vec3[] spots;
		Vec3 drift;
		switch (part) {
			case MokuLogia.TORSO -> {
				// les deux mains (en bas à droite et à gauche de la vue)
				spots = new Vec3[] {at(eye, look, right, up, 0.62, 0.36, -0.34), at(eye, look, right, up, 0.62, -0.36, -0.34)};
				drift = up.scale(0.015);
			}
			case MokuLogia.HEAD -> {
				// les bords de la vue, en haut à gauche et à droite
				spots = new Vec3[] {at(eye, look, right, up, 0.85, 0.62, 0.25), at(eye, look, right, up, 0.85, -0.62, 0.25)};
				drift = look.scale(-0.02);
			}
			default -> {
				// le bas de la vue
				spots = new Vec3[] {at(eye, look, right, up, 0.85, 0.3, -0.48), at(eye, look, right, up, 0.85, -0.3, -0.48)};
				drift = up.scale(-0.01);
			}
		}
		if (age == MokuLogia.DISSOLVE - 3) {
			for (Vec3 s : spots) {
				converge(level, fruit, s, 0.35, 6, r);
			}
			return;
		}
		for (int k = 0; k < spots.length; k++) {
			Vec3 s = spots[k];
			Vec3 side = right.scale(k == 0 ? 1 : -1);
			int n = age == 0 ? (part == MokuLogia.HEAD ? 4 : 6) : 2;
			for (int i = 0; i < n; i++) {
				Vec3 pos = s.add(jitter(r, 0.12));
				// l'élément s'échappe vers l'extérieur de la vue
				Vec3 vel = side.scale(0.02 + r.nextDouble() * 0.03).add(drift).add(jitter(r, 0.01));
				// si près des yeux, la grosse fumée du Moku couvrirait la vue : volutes fines seulement
				ParticleOptions type = fruit == DevilFruit.MOKU_MOKU_NO_MI ? (i % 2 == 0 ? ModParticles.MOKU_WISP : ModParticles.MOKU_TRAIL)
						: MokuLogia.particle(fruit, i == 0 && age % 3 == 0 ? 0 : 2);
				level.addParticle(type, pos.x, pos.y, pos.z, vel.x, vel.y, vel.z);
			}
		}
	}

	/** Vue à la 3e personne : la partie touchée de son propre corps se change en élément (comme pour les autres joueurs). */
	private static void body(ClientLevel level, LocalPlayer p, DevilFruit fruit, int part, int age) {
		RandomSource r = level.getRandom();
		double h = p.getBbHeight();
		Vec3 c = p.position().add(0, h * (part == MokuLogia.HEAD ? 0.88 : part == MokuLogia.TORSO ? 0.58 : 0.2), 0);
		double hw = part == MokuLogia.HEAD ? 0.27 : part == MokuLogia.TORSO ? 0.45 : 0.25;
		double hh = (part == MokuLogia.HEAD ? 0.24 : 0.36) * h / 1.8;
		if (age == MokuLogia.DISSOLVE - 3) {
			converge(level, fruit, c, 0.9, 10, r);
			return;
		}
		int n = age == 0 ? 14 : 3;
		for (int i = 0; i < n; i++) {
			Vec3 pos = c.add((r.nextDouble() * 2 - 1) * hw, (r.nextDouble() * 2 - 1) * hh, (r.nextDouble() * 2 - 1) * hw);
			Vec3 vel = age == 0 ? new Vec3(r.nextDouble() - 0.5, r.nextDouble() * 0.4, r.nextDouble() - 0.5).scale(0.12)
					: new Vec3((r.nextDouble() - 0.5) * 0.02, 0.01, (r.nextDouble() - 0.5) * 0.02);
			ParticleOptions type = MokuLogia.particle(fruit, age == 0 ? (i % 3 == 0 ? 1 : 0) : (i == 0 ? 0 : 2));
			level.addParticle(type, pos.x, pos.y, pos.z, vel.x, vel.y, vel.z);
		}
	}

	/** L'élément revient vers "to" : la partie se reforme. */
	private static void converge(ClientLevel level, DevilFruit fruit, Vec3 to, double radius, int count, RandomSource r) {
		for (int i = 0; i < count; i++) {
			Vec3 off = new Vec3(r.nextDouble() - 0.5, (r.nextDouble() - 0.5) * 0.8, r.nextDouble() - 0.5).normalize().scale(radius);
			if (fruit == DevilFruit.MOKU_MOKU_NO_MI || fruit == DevilFruit.GORO_GORO_NO_MI) {
				// particules « aspirées » : elles partent de to + off et rejoignent to
				ParticleOptions type = fruit == DevilFruit.MOKU_MOKU_NO_MI ? ModParticles.MOKU_CHARGE : ModParticles.ELECTRIC_CHARGE;
				level.addParticle(type, to.x, to.y, to.z, off.x, off.y, off.z);
			} else {
				Vec3 from = to.add(off);
				Vec3 vel = off.scale(-0.06);
				level.addParticle(MokuLogia.particle(fruit, 2), from.x, from.y, from.z, vel.x, vel.y, vel.z);
			}
		}
	}

	private static Vec3 at(Vec3 eye, Vec3 look, Vec3 right, Vec3 up, double fwd, double side, double height) {
		return eye.add(look.scale(fwd)).add(right.scale(side)).add(up.scale(height));
	}

	private static Vec3 jitter(RandomSource r, double s) {
		return new Vec3((r.nextDouble() - 0.5) * 2 * s, (r.nextDouble() - 0.5) * 2 * s, (r.nextDouble() - 0.5) * 2 * s);
	}
}
