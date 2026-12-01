package minepiece.noah.haki;

import minepiece.noah.ability.goro.GoroFx;
import minepiece.noah.ability.zushi.ZushiDisplay;
import minepiece.noah.ability.zushi.ZushiFx;
import minepiece.noah.network.HakiBoltPayload;
import minepiece.noah.particle.ModParticles;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Effets visuels du Haki côté serveur (envoyés à tous les joueurs proches) :
 * - anneaux 3D (pression des Rois, perception de l'Observation, air comprimé de l'émission) qui s'agrandissent ;
 * - éclairs 3D noirs et rouges (segments fx/haki_bolt, même système que la foudre du Goro Goro no Mi) ;
 * - Haki des Rois maintenu : éclairs du Roi noirs bordés de rouge, fins et ramifiés (dessinés par chaque client :
 *   kingBolt n'envoie qu'un message), onde de choc au sol (fx/haki_ring_king), poussière du terrain soulevée ;
 * - particules dédiées (textures 1 à 5 : éclair, arc, décharge, aura, clash ; pression ; énergie sombre ; silhouette).
 * Les arcs qui suivent en permanence les bras et les sabres sont, eux, dessinés côté client (voir HakiClientFx et la
 * texture animée des sabres) pour ne jamais rester figés dans le monde.
 */
public final class HakiFx {
	private HakiFx() {}

	/** Anneau horizontal (diamètre en blocs) qui grandit pendant "ticks" puis disparaît. */
	public static void ring(ServerLevel level, String model, Vec3 at, double fromDiameter, double toDiameter, int ticks) {
		ZushiDisplay d = ZushiDisplay.create(level, model, at, 0.0F, 0.0F, fromDiameter / 1.5, 0.0, 1, 6.0F, true);
		d.scaleTo(toDiameter / 1.5, 0.0, ticks);
		GoroFx.temporary(d, ticks + 1);
	}

	/** Anneau vertical face à une direction (onde d'émission, impact). */
	public static void ringFacing(ServerLevel level, String model, Vec3 at, Vec3 dir, double fromDiameter, double toDiameter, int ticks) {
		float yaw = (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
		float pitch = (float) Math.toDegrees(-Math.asin(Math.max(-1.0, Math.min(1.0, dir.y)))) + 90.0F;
		ZushiDisplay d = ZushiDisplay.create(level, model, at, yaw, pitch, fromDiameter / 1.5, 0.0, 1, 4.0F, true);
		d.scaleTo(toDiameter / 1.5, 0.0, ticks);
		GoroFx.temporary(d, ticks + 1);
	}

	/** Éclair 3D noir et rouge. */
	public static void bolt(ServerLevel level, Vec3 from, Vec3 to, double thickness, int life, int branches) {
		GoroFx.bolt(level, from, to, thickness, life, branches, true, "haki_bolt");
		Vec3 m = from.add(to).scale(0.5);
		ZushiFx.far(level, ModParticles.HAKI_ARC, m.x, m.y, m.z, 2, Math.abs(to.x - from.x) * 0.3 + 0.2,
				Math.abs(to.y - from.y) * 0.3 + 0.2, Math.abs(to.z - from.z) * 0.3 + 0.2, 0.0);
	}

	/** Gerbe d'éclairs noirs et rouges qui jaillissent d'un point dans toutes les directions. */
	public static void burst(ServerLevel level, Vec3 c, int count, double length, double thickness) {
		RandomSource r = level.getRandom();
		for (int i = 0; i < count; i++) {
			Vec3 dir = new Vec3(r.nextDouble() - 0.5, (r.nextDouble() - 0.35) * 0.9, r.nextDouble() - 0.5).normalize();
			bolt(level, c, c.add(dir.scale(length * (0.6 + r.nextDouble() * 0.6))), thickness, 3 + r.nextInt(3), 1 + r.nextInt(2));
		}
		ZushiFx.far(level, ModParticles.HAKI_DISCHARGE, c.x, c.y, c.z, 2 + count / 2, 0.3, 0.3, 0.3, 0.0);
		ZushiFx.far(level, ModParticles.HAKI_BOLT, c.x, c.y, c.z, count * 2, length * 0.4, length * 0.3, length * 0.4, 0.0);
	}

	// ------------------------------------------------------------------ Haki des Rois : éclairs, onde, sol

	/** Rayon du front dessiné dans fx/haki_ring_king (blocs, à l'échelle 1 : le modèle fait 3 blocs de large). */
	private static final double KING_RING_FRONT = 0.86 * 1.5;

	/** Onde de choc des Rois, à plat : le front rouge part de fromRadius et atteint toRadius (blocs) en "ticks" ticks. */
	public static void kingWave(ServerLevel level, Vec3 at, double fromRadius, double toRadius, int ticks) {
		ZushiDisplay d = ZushiDisplay.create(level, "haki_ring_king", at, level.getRandom().nextFloat() * 360.0F, 0.0F,
				fromRadius / KING_RING_FRONT, 0.0, 1, 6.0F, true);
		d.scaleTo(toRadius / KING_RING_FRONT, 0.0, ticks);
		GoroFx.temporary(d, ticks + 1);
	}

	/**
	 * Éclair du Roi, de "from" à "to" : éclair noir bordé de rouge vif, fin, cassé en petits zigzags, avec ramifications.
	 * Aucune entité n'est créée : le serveur envoie les deux bouts et une graine aux joueurs proches, et chaque client
	 * dessine le même éclair en rubans face à sa caméra (HakiBoltPayload, client/haki/HakiLightning).
	 * @param width largeur du trait du tronc (blocs) ; les ramifications sont plus fines
	 * @param life  durée (ticks)
	 * @param forks nombre de ramifications partant du tronc
	 */
	public static void kingBolt(ServerLevel level, Vec3 from, Vec3 to, double width, int life, int forks, boolean farView) {
		Vec3 d = to.subtract(from);
		double len = d.length();
		if (len < 0.3) {
			return;
		}
		HakiBoltPayload payload = new HakiBoltPayload(from.x, from.y, from.z, (float) d.x, (float) d.y, (float) d.z, (float) width,
				Math.max(1, Math.min(40, life)), Math.max(0, Math.min(12, forks)), level.getRandom().nextInt());
		Vec3 mid = from.add(d.scale(0.5));
		double range = (farView ? 160.0 : 64.0) + len * 0.5;
		for (ServerPlayer viewer : level.players()) {
			if (viewer.position().distanceToSqr(mid) <= range * range) {
				ServerPlayNetworking.send(viewer, payload);
			}
		}
	}

	/** Gerbe d'éclairs du Roi : ils jaillissent d'un point tout autour, plutôt vers le haut. */
	public static void kingBurst(ServerLevel level, Vec3 c, int count, double length, double width) {
		RandomSource r = level.getRandom();
		for (int i = 0; i < count; i++) {
			double a = (i + r.nextDouble()) / count * Math.PI * 2;
			Vec3 dir = new Vec3(Math.cos(a), -0.15 + r.nextDouble() * 0.9, Math.sin(a)).normalize();
			kingBolt(level, c.add(dir.scale(1.2)), c.add(dir.scale(length * (0.65 + r.nextDouble() * 0.6))), width, 4 + r.nextInt(3),
					2 + r.nextInt(2), true);
		}
	}

	/** Bloc de sol sous (x, z), cherché de 2 blocs au-dessus à 4 blocs au-dessous de la hauteur y ; null s'il n'y en a pas. */
	public static BlockPos ground(ServerLevel level, double x, double y, double z) {
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(Mth.floor(x), Mth.floor(y) + 2, Mth.floor(z));
		boolean freeAbove = !level.getBlockState(m.above()).isSolid();
		for (int i = 0; i < 7; i++) {
			boolean solid = level.getBlockState(m).isSolid();
			if (solid && freeAbove) {
				return m.immutable();
			}
			freeAbove = !solid;
			m.move(0, -1, 0);
		}
		return null;
	}

	/** Poussière du terrain soulevée le long d'un cercle au sol (front d'une onde de choc). */
	public static void dustRing(ServerLevel level, Vec3 c, double radius, int samples) {
		RandomSource r = level.getRandom();
		double a0 = r.nextDouble() * Math.PI * 2;
		for (int i = 0; i < samples; i++) {
			double a = a0 + i / (double) samples * Math.PI * 2;
			double x = c.x + Math.cos(a) * radius, z = c.z + Math.sin(a) * radius;
			BlockPos g = ground(level, x, c.y, z);
			if (g != null) {
				dust(level, g, new Vec3(x, g.getY() + 1.05, z), 2);
			}
		}
	}

	/** Colonnes de poussière du bloc "g" qui jaillissent en "at" (particules du terrain, comme un coup de masse). */
	public static void dust(ServerLevel level, BlockPos g, Vec3 at, int count) {
		BlockState state = level.getBlockState(g);
		if (state.isAir()) {
			return;
		}
		RandomSource r = level.getRandom();
		BlockParticleOption pillar = new BlockParticleOption(ParticleTypes.DUST_PILLAR, state);
		for (int i = 0, n = ZushiFx.n(count); i < n; i++) {
			// count = 0 : (dx, dy, dz) devient la vitesse ; la colonne monte
			level.sendParticles(pillar, at.x + (r.nextDouble() - 0.5) * 0.7, at.y, at.z + (r.nextDouble() - 0.5) * 0.7, 0,
					0.0, 0.25 + r.nextDouble() * 0.35, 0.0, 1.0);
		}
	}

	/** Énergie sombre autour des poings (activation de l'Armement). */
	public static void darkHands(ServerLevel level, ServerPlayer p, int count) {
		for (boolean right : new boolean[] {true, false}) {
			Vec3 h = hand(p, right);
			ZushiFx.send(level, ModParticles.HAKI_DARK, h.x, h.y, h.z, count, 0.12, 0.12, 0.12, 0.01);
		}
	}

	/** Main du joueur, bras le long du corps (position du poing du modèle). */
	public static Vec3 hand(ServerPlayer p, boolean right) {
		return GoroFx.shoulder(p, right).add(0, -0.62 * p.getBbHeight() / 1.8, 0).add(p.getLookAngle().multiply(1, 0, 1).scale(0.12));
	}
}
