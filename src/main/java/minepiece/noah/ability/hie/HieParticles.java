package minepiece.noah.ability.hie;

import minepiece.noah.particle.ModParticles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Particules du Hie Hie no Mi (brume glaciale qui roule au ras du sol, flocons, givre qui scintille), envoyées par le
 * serveur à tous les joueurs proches. Les formes de glace elles-mêmes (lances, faisan, statues, pics) sont des maillages
 * 3D dessinés par le client (client/hie/HieFx).
 */
final class HieParticles {
	private static final DustParticleOptions CYAN = new DustParticleOptions(0x7FD8FF, 1.5F);
	private static final DustParticleOptions WHITE = new DustParticleOptions(0xEAFBFF, 1.3F);
	private static final DustParticleOptions BLUE = new DustParticleOptions(0x3F8CE8, 1.6F);
	/** Brume glaciale : grosses particules très claires qui flottent au ras du sol. */
	private static final DustParticleOptions FOG = new DustParticleOptions(0xF2FAFF, 2.2F);
	private static final DustParticleOptions FOG_BLUE = new DustParticleOptions(0xD8EEFA, 1.9F);

	private HieParticles() {}

	private static int n(double base, double mult) {
		return (int) Math.round(base * mult);
	}

	/** Nuage de brume qui jaillit d'un point et roule vers l'extérieur au ras du sol. */
	static void mistBurst(ServerLevel level, Vec3 c, double radius, double mult) {
		RandomSource rnd = level.getRandom();
		int count = n(18 + radius * 2.5, mult);
		for (int i = 0; i < count; i++) {
			double a = rnd.nextDouble() * Math.PI * 2.0;
			double speed = 0.08 + rnd.nextDouble() * (0.12 + radius * 0.02);
			double y = c.y + 0.1 + rnd.nextDouble() * 0.6;
			level.sendParticles(ModParticles.FROST_MIST, c.x, y, c.z, 0, Math.cos(a), 0.02, Math.sin(a), speed);
			if (i % 2 == 0) {
				level.sendParticles(ParticleTypes.CLOUD, c.x, y, c.z, 0, Math.cos(a), 0.01, Math.sin(a), speed * 0.8);
			}
			if (i % 3 == 0) {
				double r = rnd.nextDouble() * radius * 0.4;
				level.sendParticles(i % 2 == 0 ? FOG : FOG_BLUE, c.x + Math.cos(a) * r, y, c.z + Math.sin(a) * r, 1, 0.3, 0.1, 0.3, 0.0);
			}
		}
	}

	/** Nappe de brume posée sur une zone (disque), qui suit le relief. */
	static void mistField(ServerLevel level, BlockPos origin, double radius, double mult) {
		RandomSource rnd = level.getRandom();
		double cx = origin.getX() + 0.5;
		double cz = origin.getZ() + 0.5;
		int count = n(4 + radius * 0.6, mult);
		for (int i = 0; i < count; i++) {
			double a = rnd.nextDouble() * Math.PI * 2.0;
			double rr = Math.sqrt(rnd.nextDouble()) * radius;
			double px = cx + Math.cos(a) * rr;
			double pz = cz + Math.sin(a) * rr;
			double py = groundY(level, px, origin.getY(), pz) + 0.15 + rnd.nextDouble() * 0.5;
			level.sendParticles(i % 3 == 0 ? FOG_BLUE : FOG, px, py, pz, 1, 0.4, 0.08, 0.4, 0.0);
			level.sendParticles(ModParticles.FROST_MIST, px, py, pz, 1, 0.5, 0.05, 0.5, 0.004);
		}
	}

	/** Brume froide qui s'échappe d'un point (bras, oiseau) et retombe doucement. */
	static void mistAt(ServerLevel level, Vec3 p, double spread, int count) {
		// brume fine seulement (près du lanceur, de gros nuages boucheraient la vue à la 1re personne)
		level.sendParticles(ModParticles.FROST_MIST, p.x, p.y, p.z, count, spread, spread * 0.5, spread, 0.01);
	}

	/** Une étape de l'onde de gel : anneau de givre et de brume qui suit le relief (les pics sont dessinés par le client). */
	static void waveStep(ServerLevel level, BlockPos origin, double radius, double mult) {
		RandomSource rnd = level.getRandom();
		double cx = origin.getX() + 0.5;
		double cz = origin.getZ() + 0.5;
		int points = n(Math.min(64, 12 + radius * 3), mult);
		double offset = rnd.nextDouble() * Math.PI * 2.0;
		for (int i = 0; i < points; i++) {
			double a = 2.0 * Math.PI * i / points + offset;
			double px = cx + Math.cos(a) * radius;
			double pz = cz + Math.sin(a) * radius;
			double py = groundY(level, px, origin.getY(), pz) + 0.2;
			switch (i % 4) {
				case 0 -> level.sendParticles(ModParticles.FROST_MIST, px, py, pz, 0, Math.cos(a), 0.05, Math.sin(a), 0.12);
				case 1 -> level.sendParticles(ModParticles.ICE_SHARD, px, py + 0.2, pz, 2, 0.15, 0.3, 0.15, 0.08);
				case 2 -> level.sendParticles(i % 8 == 2 ? WHITE : CYAN, px, py, pz, 1, 0.12, 0.1, 0.12, 0.0);
				default -> level.sendParticles(ParticleTypes.SNOWFLAKE, px, py, pz, 0, 0.0, 1.0, 0.0, 0.1);
			}
		}
		int fog = n(Math.min(26, 5 + radius), mult);
		for (int i = 0; i < fog; i++) {
			double a = rnd.nextDouble() * Math.PI * 2.0;
			double rr = Math.max(0.0, radius - rnd.nextDouble() * 2.5);
			double px = cx + Math.cos(a) * rr;
			double pz = cz + Math.sin(a) * rr;
			double py = groundY(level, px, origin.getY(), pz) + 0.2 + rnd.nextDouble() * 0.4;
			level.sendParticles(i % 2 == 0 ? FOG : FOG_BLUE, px, py, pz, 1, 0.3, 0.08, 0.3, 0.0);
		}
	}

	/** Zone gelée après le passage de l'onde : neige qui tombe, brume au sol, givre qui scintille. */
	static void ambient(ServerLevel level, BlockPos origin, int radius, double mult) {
		mistField(level, origin, radius, mult);
		RandomSource rnd = level.getRandom();
		double cx = origin.getX() + 0.5;
		double cz = origin.getZ() + 0.5;
		int count = n(Math.max(6, radius * 0.7), mult);
		for (int i = 0; i < count; i++) {
			double a = rnd.nextDouble() * Math.PI * 2.0;
			double rr = Math.sqrt(rnd.nextDouble()) * radius;
			double px = cx + Math.cos(a) * rr;
			double pz = cz + Math.sin(a) * rr;
			double py = groundY(level, px, origin.getY(), pz);
			switch (i % 3) {
				case 0 -> level.sendParticles(ParticleTypes.SNOWFLAKE, px, py + 3.0 + rnd.nextDouble() * 3.0, pz, 2, 0.6, 0.4, 0.6, 0.0);
				case 1 -> level.sendParticles(ModParticles.FROST_MIST, px, py + 0.25, pz, 1, 0.5, 0.1, 0.5, 0.005);
				default -> level.sendParticles(ModParticles.ICE_SPARKLE, px, py + 0.4 + rnd.nextDouble(), pz, 1, 0.2, 0.2, 0.2, 0.0);
			}
		}
	}

	/** Une créature vient d'être gelée : éclat de glace sur elle. */
	static void entityHit(ServerLevel level, Entity e, double mult) {
		double h = e.getBbHeight();
		double w = e.getBbWidth() * 0.5 + 0.2;
		level.sendParticles(ModParticles.ICE_SHARD, e.getX(), e.getY() + h * 0.5, e.getZ(), n(18, mult), w, h * 0.4, w, 0.12);
		level.sendParticles(ModParticles.ICE_SPARKLE, e.getX(), e.getY() + h * 0.5, e.getZ(), n(10, mult), w, h * 0.4, w, 0.05);
		level.sendParticles(BLUE, e.getX(), e.getY() + h * 0.5, e.getZ(), n(6, mult), w, h * 0.4, w, 0.0);
	}

	/** Tant qu'elle est prise dans la glace : givre qui scintille sur la statue. */
	static void frozenTick(ServerLevel level, Entity e, double mult) {
		double h = e.getBbHeight();
		double w = e.getBbWidth() * 0.5 + 0.1;
		level.sendParticles(ModParticles.ICE_SPARKLE, e.getX(), e.getY() + h * 0.5, e.getZ(), n(2, mult), w, h * 0.4, w, 0.0);
		level.sendParticles(ParticleTypes.SNOWFLAKE, e.getX(), e.getY() + h, e.getZ(), n(1, mult), w, 0.1, w, 0.0);
	}

	/** Gerbe d'éclats et de givre (impact d'une lance, statue brisée). */
	static void shards(ServerLevel level, Vec3 p, double size) {
		level.sendParticles(ModParticles.ICE_SHARD, p.x, p.y, p.z, (int) (14 * size), 0.3 * size, 0.3 * size, 0.3 * size, 0.18);
		level.sendParticles(ModParticles.ICE_SPARKLE, p.x, p.y, p.z, (int) (10 * size), 0.35 * size, 0.35 * size, 0.35 * size, 0.06);
		level.sendParticles(ParticleTypes.SNOWFLAKE, p.x, p.y, p.z, (int) (8 * size), 0.3 * size, 0.3 * size, 0.3 * size, 0.08);
	}

	/** Hauteur du sol (dessus du premier bloc solide) près de la hauteur de départ. */
	static double groundY(ServerLevel level, double x, int startY, double z) {
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int y = startY + 2; y >= startY - 6; y--) {
			p.set((int) Math.floor(x), y, (int) Math.floor(z));
			if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty()) {
				return y + 1.0;
			}
		}
		return startY;
	}
}
