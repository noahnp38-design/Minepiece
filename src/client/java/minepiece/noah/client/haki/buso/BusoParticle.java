package minepiece.noah.client.haki.buso;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.RandomSource;

/**
 * Impacts des poings durcis (sobres : pas d'aura, pas d'explosion) :
 * - FLASH : petit éclat blanc de 3 ticks ;
 * - WAVE : onde de choc très courte (anneau d'air qui s'élargit en 4 ticks) ;
 * - SHARD : quelques éclats sombres projetés qui retombent ;
 * - RING : anneau de pression du coup critique, plus large et un peu plus long.
 */
public class BusoParticle extends SingleQuadParticle {
	enum Kind { FLASH, WAVE, SHARD, RING }

	private final Kind kind;
	private final SpriteSet sprites;
	private final float baseSize;
	private final float spin;

	protected BusoParticle(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites, Kind kind) {
		super(level, x, y, z, sprites.get(level.getRandom()));
		this.kind = kind;
		this.sprites = sprites;
		this.xd = xd;
		this.yd = yd;
		this.zd = zd;
		float r = this.random.nextFloat();
		this.spin = (this.random.nextFloat() - 0.5F) * 0.5F;
		switch (kind) {
			case FLASH -> { this.lifetime = 3; this.baseSize = 0.22F + r * 0.05F; this.hasPhysics = false; this.gravity = 0.0F; this.friction = 0.0F; }
			case WAVE -> { this.lifetime = 4; this.baseSize = 0.28F; this.hasPhysics = false; this.gravity = 0.0F; this.friction = 0.0F; }
			case RING -> { this.lifetime = 7; this.baseSize = 0.45F; this.hasPhysics = false; this.gravity = 0.0F; this.friction = 0.0F; }
			default -> { this.lifetime = 9 + this.random.nextInt(6); this.baseSize = 0.022F + r * 0.02F; this.hasPhysics = true; this.gravity = 0.9F;
				this.friction = 0.9F; }
		}
		if (kind != Kind.SHARD) {
			this.xd = 0.0;
			this.yd = 0.0;
			this.zd = 0.0;
			this.setSpriteFromAge(sprites);
		}
		this.quadSize = this.baseSize;
		this.roll = kind == Kind.SHARD ? this.random.nextFloat() * 6.2832F : this.random.nextFloat() * 0.6F;
		this.oRoll = this.roll;
		this.setColor(1.0F, 1.0F, 1.0F);
	}

	@Override
	public void tick() {
		super.tick();
		if (this.removed) {
			return;
		}
		float life = this.age / (float) this.lifetime;
		this.oRoll = this.roll;
		switch (this.kind) {
			case FLASH -> {
				this.setSpriteFromAge(this.sprites);
				this.alpha = 1.0F - life * 0.6F;
			}
			case WAVE -> {
				this.setSpriteFromAge(this.sprites);
				this.quadSize = this.baseSize * (0.6F + life * 1.6F);
				this.alpha = 0.8F * (1.0F - life * 0.7F);
			}
			case RING -> {
				this.setSpriteFromAge(this.sprites);
				float e = 1.0F - (1.0F - life) * (1.0F - life);
				this.quadSize = this.baseSize * (0.6F + e * 2.6F);
				this.alpha = 0.85F * (1.0F - life);
			}
			default -> {
				this.roll += this.spin;
				this.alpha = life > 0.7F ? (1.0F - life) / 0.3F : 1.0F;
			}
		}
	}

	@Override
	protected SingleQuadParticle.Layer getLayer() {
		return SingleQuadParticle.Layer.TRANSLUCENT;
	}

	@Override
	protected int getLightCoords(float partialTick) {
		return this.kind == Kind.SHARD ? super.getLightCoords(partialTick) : 0xF000F0;
	}

	private abstract static class Base implements ParticleProvider<SimpleParticleType> {
		private final SpriteSet sprites;
		private final Kind kind;

		Base(SpriteSet sprites, Kind kind) {
			this.sprites = sprites;
			this.kind = kind;
		}

		@Override
		public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
				double xd, double yd, double zd, RandomSource random) {
			return new BusoParticle(level, x, y, z, xd, yd, zd, this.sprites, this.kind);
		}
	}

	public static final class Flash extends Base {
		public Flash(SpriteSet s) {
			super(s, Kind.FLASH);
		}
	}

	public static final class Wave extends Base {
		public Wave(SpriteSet s) {
			super(s, Kind.WAVE);
		}
	}

	public static final class Shard extends Base {
		public Shard(SpriteSet s) {
			super(s, Kind.SHARD);
		}
	}

	public static final class Ring extends Base {
		public Ring(SpriteSet s) {
			super(s, Kind.RING);
		}
	}
}
