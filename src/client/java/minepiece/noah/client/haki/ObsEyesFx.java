package minepiece.noah.client.haki;

import java.util.HashMap;
import java.util.Map;

import minepiece.noah.data.ModAttachments;
import minepiece.noah.particle.ModParticles;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;

/**
 * Haki de l'Observation (joueurs, et mannequins pour les aperçus) : les yeux brillent d'un rouge lumineux et laissent des traînées de lumière quand la tête bouge
 * (comme Luffy quand il lit les mouvements de l'adversaire). Visible par tous tant que l'Observation est active
 * (plus intense avec la Vision du futur) ; calculé côté client à la position ACTUELLE des yeux de chaque joueur, entre
 * deux ticks par petits pas : les traînées sont continues, même pendant une esquive rapide.
 * Le joueur local à la 1re personne n'en voit pas (ses propres yeux sont la caméra).
 */
public final class ObsEyesFx {
	/** Dernière position des deux yeux de chaque joueur (tick précédent). */
	private static final Map<Integer, Vec3[]> LAST = new HashMap<>();
	private static ClientLevel lastLevel;

	private ObsEyesFx() {}

	public static void init() {
		ParticleProviderRegistry particles = ParticleProviderRegistry.getInstance();
		particles.register(ModParticles.OBS_GLOW, s -> new Provider(s, true));
		particles.register(ModParticles.OBS_TRAIL, s -> new Provider(s, false));
		ClientTickEvents.END_CLIENT_TICK.register(ObsEyesFx::tick);
	}

	private static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level != lastLevel) {
			LAST.clear();
			lastLevel = level;
		}
		if (level == null || mc.player == null || mc.isPaused()) {
			return;
		}
		RandomSource r = level.getRandom();
		java.util.Set<Integer> seen = new java.util.HashSet<>();
		for (net.minecraft.world.entity.Entity ent : level.entitiesForRendering()) {
			if (!(ent instanceof net.minecraft.world.entity.Avatar p)) {
				continue;
			}
			Integer f = p.getAttached(ModAttachments.HAKI_FLAGS);
			if (f == null || (f & 2) == 0 || p.isInvisible() || p.distanceToSqr(mc.player) > 48 * 48
					|| (p.getPose() != Pose.STANDING && p.getPose() != Pose.CROUCHING)) {
				continue;
			}
			if (p == mc.player && mc.options.getCameraType() == CameraType.FIRST_PERSON) {
				LAST.remove(p.getId());
				continue;
			}
			seen.add(p.getId());
			boolean future = (f & 4) != 0;
			Vec3[] now = {eye(p, 1.0F, true), eye(p, 1.0F, false)};
			Vec3[] before = LAST.get(p.getId());
			for (int i = 0; i < 2; i++) {
				level.addParticle(ModParticles.OBS_GLOW, now[i].x, now[i].y, now[i].z, 0, 0, 0);
				if (before == null) {
					continue;
				}
				// traînée : points lumineux le long du chemin de l'œil depuis le tick précédent (positions intermédiaires)
				double dist = now[i].distanceTo(before[i]);
				if (dist < 0.006 || dist > 3.0) {
					continue;
				}
				int steps = Math.min(future ? 26 : 18, Math.max(1, (int) (dist / 0.012)));
				for (int s = 0; s < steps; s++) {
					float k = (s + r.nextFloat() * 0.3F) / steps;
					Vec3 q = eye(p, k, i == 0);
					level.addParticle(ModParticles.OBS_TRAIL, q.x, q.y, q.z, 0, future ? 1 : 0, 0);
				}
			}
			LAST.put(p.getId(), now);
		}
		LAST.keySet().retainAll(seen);
	}

	/**
	 * Centre d'un œil (droit / gauche) dans le monde à l'instant partial du tick : face avant de la tête, 3,6 px au-dessus du
	 * cou, ± 2 px du milieu (positions des yeux d'un skin standard), en suivant l'orientation de la tête.
	 */
	static Vec3 eye(net.minecraft.world.entity.LivingEntity p, float partial, boolean right) {
		float yaw = Mth.rotLerp(partial, p.yHeadRotO, p.yHeadRot) * Mth.DEG_TO_RAD;
		float pitch = Mth.lerp(partial, p.xRotO, p.getXRot()) * Mth.DEG_TO_RAD;
		double k = 0.9375 / 16.0 * p.getScale();
		Vec3 fwd = new Vec3(-Mth.sin(yaw) * Mth.cos(pitch), -Mth.sin(pitch), Mth.cos(yaw) * Mth.cos(pitch));
		Vec3 up = new Vec3(-Mth.sin(yaw) * Mth.sin(pitch), Mth.cos(pitch), Mth.cos(yaw) * Mth.sin(pitch));
		Vec3 side = new Vec3(-Mth.cos(yaw), 0.0, -Mth.sin(yaw));   // droite du joueur
		Vec3 neck = p.getEyePosition(partial).subtract(0.0, 3.6 * k, 0.0);
		return neck.add(up.scale(3.6 * k)).add(fwd.scale(4.9 * k)).add(side.scale((right ? 2.0 : -2.0) * k));
	}

	// ------------------------------------------------------------------ particules

	private static final class Provider implements ParticleProvider<SimpleParticleType> {
		private final SpriteSet sprites;
		private final boolean glow;

		Provider(SpriteSet sprites, boolean glow) {
			this.sprites = sprites;
			this.glow = glow;
		}

		@Override
		public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z, double xd, double yd, double zd,
				RandomSource random) {
			return new EyeParticle(level, x, y, z, this.sprites, this.glow, yd > 0.5);
		}
	}

	/** Éclat (2 ticks) ou point de traînée (rose-blanc qui vire au rouge en rétrécissant). */
	private static final class EyeParticle extends SingleQuadParticle {
		private final boolean glow;
		private final float baseSize;

		EyeParticle(ClientLevel level, double x, double y, double z, SpriteSet sprites, boolean glow, boolean future) {
			super(level, x, y, z, sprites.get(level.getRandom()));
			this.glow = glow;
			this.hasPhysics = false;
			this.gravity = 0.0F;
			this.friction = 0.0F;
			this.xd = 0.0;
			this.yd = 0.0;
			this.zd = 0.0;
			if (glow) {
				this.lifetime = 2;
				this.baseSize = 0.19F + this.random.nextFloat() * 0.03F;
				this.roll = (this.random.nextFloat() - 0.5F) * 0.15F;
			} else {
				this.lifetime = future ? 12 : 10;
				this.baseSize = 0.04F;
				this.roll = 0.0F;
			}
			this.oRoll = this.roll;
			this.quadSize = this.baseSize;
			this.setColor(1.0F, glow ? 1.0F : 0.55F, glow ? 1.0F : 0.62F);
		}

		@Override
		public void tick() {
			super.tick();
			if (this.removed || this.glow) {
				return;
			}
			float life = this.age / (float) this.lifetime;
			this.quadSize = this.baseSize * (1.0F - life * 0.75F);
			this.setColor(1.0F, 0.55F - 0.47F * life, 0.62F - 0.5F * life);
			this.alpha = 1.0F - life * life;
		}

		@Override
		protected SingleQuadParticle.Layer getLayer() {
			return SingleQuadParticle.Layer.TRANSLUCENT;
		}

		@Override
		protected int getLightCoords(float partialTick) {
			return 0xF000F0;
		}
	}
}
