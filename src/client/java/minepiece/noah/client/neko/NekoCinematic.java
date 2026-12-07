package minepiece.noah.client.neko;

import minepiece.noah.ability.neko.NekoForms;
import minepiece.noah.ability.neko.NekoMoves;
import minepiece.noah.ability.neko.NekoRokuogan;
import minepiece.noah.ability.neko.NekoState;
import minepiece.noah.client.cinematic.CameraShake;
import minepiece.noah.client.cinematic.CinematicCamera;
import minepiece.noah.client.cinematic.CinematicKeyframe.Ease;
import minepiece.noah.client.cinematic.CinematicPoint;
import minepiece.noah.client.cinematic.CinematicTimeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Cinématique du Rokuōgan, hybride ou léopard (joueur local seulement ; les autres voient la scène depuis leur propre
 * caméra). Plans faits dans Blender (tools/blender/make_neko_rokuogan.py et make_neko_rokuogan_leopard.py, clés dans
 * rokuogan_hybride.json et rokuogan_leopard.json, une par tick, coupes franches entre les plans) : la queue part et saisit
 * la cible, gros plan de l'enroulement, contre-plongée de la levée (le léopard se cabre), profil des poings (pattes avant)
 * posés sur le torse, gros plan du visage, plan large de l'onde (secousse), retour derrière le joueur.
 * Repère : pixels du modèle, tourné vers le cap visé au lancement, depuis la position du joueur au lancement.
 */
final class NekoCinematic {
	private static long playedFor = Long.MIN_VALUE;
	private static boolean ours;

	private NekoCinematic() {}

	static void clear() {
		playedFor = Long.MIN_VALUE;
		ours = false;
	}

	/** À chaque tick client : lance la cinématique au début du Rokuōgan du joueur local, la rend si la technique s'arrête. */
	static void watch(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null) {
			ours = false;
			return;
		}
		NekoState s = p.getAttached(NekoState.TYPE);
		long now = mc.level.getGameTime();
		boolean roku = s != null && s.move() == NekoMoves.ROKUOGAN && NekoTail.roku(s.form());
		if (roku && s.moveStart() != playedFor && now - s.moveStart() >= 0 && now - s.moveStart() < 4) {
			playedFor = s.moveStart();
			ours = play(mc, p, s);
			return;
		}
		if (ours && !CinematicCamera.active()) {
			ours = false;
		}
		// technique coupée (cible perdue, mort, changement de forme) avant son terme : on rend la caméra
		boolean same = roku && s.moveStart() == playedFor;
		if (ours && !same && now - playedFor < NekoRokuogan.TICKS - 2) {
			CinematicCamera.stop();
			ours = false;
		}
	}

	private static boolean play(Minecraft mc, LocalPlayer p, NekoState s) {
		float[][] camera = NekoTail.camera(s.form());
		if (camera == null) {
			return false;
		}
		Vec3 o = p.position();
		float r = s.moveYaw() * Mth.DEG_TO_RAD;
		double fx = -Mth.sin(r), fz = Mth.cos(r), rx = -fz, rz = fx;
		float fov = mc.options.fov().get();
		CinematicTimeline.Builder b = CinematicTimeline.builder(NekoRokuogan.TICKS);
		for (float[] k : camera) {
			Vec3 pos = toWorld(o, fx, fz, rx, rz, k[1], k[2], k[3]);
			Vec3 look = toWorld(o, fx, fz, rx, rz, k[4], k[5], k[6]);
			b.key(k[0], CinematicPoint.fixed(pos), CinematicPoint.fixed(look), fov + (k[7] - 70.0F), Ease.LINEAR);
		}
		b.event(NekoRokuogan.GRAB, () -> CameraShake.shake(0.25F, 3));
		b.event(NekoRokuogan.CONTACT, () -> CameraShake.shake(0.15F, 2));
		boolean leo = s.form() == NekoForms.LEOPARD;
		b.event(NekoRokuogan.BLAST, () -> CameraShake.shake(leo ? 3.0F : 2.2F, leo ? 18 : 14));
		CinematicTimeline tl = b.lockControls(true).hideHud(true).collisionRadius(0.3).build();
		// point sûr pour les collisions de la caméra : poitrine de l'hybride debout, garrot du léopard
		Vec3 chest = o.add(0, leo ? 1.3 : 1.6, 0);
		return CinematicCamera.play(tl, s.moveStart(), CinematicPoint.fixed(chest), null);
	}

	/** Point du modèle (pixels Blockbench : +X droite, +Y haut, -Z devant) dans le monde. */
	private static Vec3 toWorld(Vec3 o, double fx, double fz, double rx, double rz, double x, double y, double z) {
		double bx = x / 16.0, by = y / 16.0, bz = -z / 16.0;
		return new Vec3(o.x + rx * bx + fx * bz, o.y + by, o.z + rz * bx + fz * bz);
	}
}
