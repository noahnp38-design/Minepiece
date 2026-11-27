package minepiece.noah.client.moku;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.RandomSource;

/**
 * Particules de fumée du Moku Moku no Mi (fumée blanche de Smoker) : elles gonflent en vieillissant, tournent
 * doucement sur elles-mêmes, ralentissent, montent un peu et s'estompent.
 * - Smoke  : grosse bouffée lente et persistante (traînées, nuage du White Out) ;
 * - Puff   : bouffée d'impact qui jaillit, gonfle très vite et disparaît ;
 * - Trail  : petite fumée de traînée (bras, serpents, jambes) ;
 * - Wisp   : volute qui s'enroule (images de la texture qui défilent) et tourne vite ;
 * - Charge : part de position + vitesse et est aspirée vers la position (fumée qui rentre dans le corps).
 */
public class SmokeParticle extends SingleQuadParticle {
	private enum Kind { SMOKE, PUFF, TRAIL, WISP, CHARGE }

	private final Kind kind;
	private final SpriteSet sprites;
	private final float baseSize;
	private final float growth;
	private final float spin;
	private final float maxAlpha;
	private final double tx;
	private final double ty;
	private final double tz;
	private final double sx;
	private final double sy;
	private final double sz;

	protected SmokeParticle(ClientLevel level, double x, double y, double z, double xd, double yd, double zd,
			SpriteSet sprites, Kind kind) {
		super(level, x, y, z, sprites.get(level.getRandom()));
		this.kind = kind;
		this.sprites = sprites;
		this.hasPhysics = false;
		this.gravity = 0.0F;
		this.tx = x;
		this.ty = y;
		this.tz = z;
		this.sx = x + xd;
		this.sy = y + yd;
		this.sz = z + zd;
		float r = this.random.nextFloat();
		float shade = 0.9F + this.random.nextFloat() * 0.1F;
		this.setColor(shade, shade, Math.min(1.0F, shade * 1.02F));
		switch (kind) {
			case SMOKE -> {
				this.xd = xd; this.yd = yd; this.zd = zd;
				this.friction = 0.93F;
				this.lifetime = 32 + this.random.nextInt(26);
				this.baseSize = 0.2F + r * 0.18F;
				this.growth = 1.8F + this.random.nextFloat() * 0.6F;
				this.spin = (this.random.nextFloat() - 0.5F) * 0.06F;
				this.maxAlpha = 0.82F + this.random.nextFloat() * 0.12F;
			}
			case PUFF -> {
				this.xd = xd; this.yd = yd; this.zd = zd;
				this.friction = 0.8F;
				this.lifetime = 9 + this.random.nextInt(7);
				this.baseSize = 0.22F + r * 0.2F;
				this.growth = 2.2F;
				this.spin = (this.random.nextFloat() - 0.5F) * 0.12F;
				this.maxAlpha = 0.95F;
			}
			case TRAIL -> {
				this.xd = xd; this.yd = yd; this.zd = zd;
				this.friction = 0.88F;
				this.lifetime = 12 + this.random.nextInt(10);
				this.baseSize = 0.1F + r * 0.08F;
				this.growth = 1.7F;
				this.spin = (this.random.nextFloat() - 0.5F) * 0.1F;
				this.maxAlpha = 0.85F;
			}
			case WISP -> {
				this.xd = xd; this.yd = yd; this.zd = zd;
				this.friction = 0.9F;
				this.lifetime = 14 + this.random.nextInt(10);
				this.baseSize = 0.16F + r * 0.12F;
				this.growth = 1.5F;
				this.spin = (this.random.nextBoolean() ? 1 : -1) * (0.14F + this.random.nextFloat() * 0.1F);
				this.maxAlpha = 0.8F;
			}
			default -> {   // CHARGE
				this.xd = 0; this.yd = 0; this.zd = 0;
				this.friction = 1.0F;
				this.lifetime = 8 + this.random.nextInt(6);
				this.baseSize = 0.06F + r * 0.05F;
				this.growth = 0.4F;
				this.spin = 0.0F;
				this.maxAlpha = 0.9F;
				this.setPos(this.sx, this.sy, this.sz);
				this.xo = this.sx; this.yo = this.sy; this.zo = this.sz;
			}
		}
		this.quadSize = this.baseSize;
		this.alpha = kind == Kind.CHARGE ? 0.0F : this.maxAlpha;
		this.roll = this.random.nextFloat() * 6.2832F;
		this.oRoll = this.roll;
	}

	@Override
	public void tick() {
		if (this.kind == Kind.CHARGE) {
			this.xo = this.x; this.yo = this.y; this.zo = this.z;
			if (this.age++ >= this.lifetime) {
				this.remove();
				return;
			}
			// aspirée vers la cible en accélérant (ease-in)
			double t = this.age / (double) this.lifetime;
			double k = t * t;
			this.setPos(this.sx + (this.tx - this.sx) * k, this.sy + (this.ty - this.sy) * k, this.sz + (this.tz - this.sz) * k);
		} else {
			super.tick();
			if (this.removed) {
				return;
			}
			this.yd += this.kind == Kind.PUFF ? 0.002 : 0.0035;   // la fumée monte doucement
		}
		float life = this.age / (float) this.lifetime;
		if (this.kind == Kind.WISP) {
			this.setSpriteFromAge(this.sprites);
		}
		// gonfle vite au début puis de plus en plus lentement
		float swell = 1.0F - (1.0F - life) * (1.0F - life);
		this.quadSize = this.kind == Kind.CHARGE ? this.baseSize * (1.0F - life * 0.6F) : this.baseSize * (1.0F + (this.growth - 1.0F) * swell);
		// opacité : pleine, puis s'estompe sur la fin (la fumée aspirée apparaît au contraire peu à peu)
		float fade = this.kind == Kind.CHARGE ? Math.min(1.0F, life * 3.0F)
				: life < 0.45F ? 1.0F : Math.max(0.0F, 1.0F - (life - 0.45F) / 0.55F);
		this.alpha = this.maxAlpha * fade;
		this.oRoll = this.roll;
		this.roll += this.spin * (1.0F - life * 0.5F);
	}

	@Override
	protected SingleQuadParticle.Layer getLayer() {
		return SingleQuadParticle.Layer.TRANSLUCENT;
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
			return new SmokeParticle(level, x, y, z, xd, yd, zd, this.sprites, this.kind);
		}
	}

	public static final class Smoke extends Base {
		public Smoke(SpriteSet sprites) {
			super(sprites, Kind.SMOKE);
		}
	}

	public static final class Puff extends Base {
		public Puff(SpriteSet sprites) {
			super(sprites, Kind.PUFF);
		}
	}

	public static final class Trail extends Base {
		public Trail(SpriteSet sprites) {
			super(sprites, Kind.TRAIL);
		}
	}

	public static final class Wisp extends Base {
		public Wisp(SpriteSet sprites) {
			super(sprites, Kind.WISP);
		}
	}

	public static final class Charge extends Base {
		public Charge(SpriteSet sprites) {
			super(sprites, Kind.CHARGE);
		}
	}
}
