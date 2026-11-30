package minepiece.noah.client.yami;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.RandomSource;

/**
 * Particules de ténèbres du Yami Yami no Mi (Barbe Noire) : un noir d'encre aux reflets violets.
 * - Dark   : masse de ténèbres qui gonfle, tournoie lentement, puis se résorbe en rétrécissant (pas de voile gris :
 *            les ténèbres restent noires jusqu'au bout) ;
 * - Charge : part de position + vitesse et est aspirée vers la position (ténèbres qui rentrent dans la main) ;
 * - Spark  : éclat violet lumineux (toujours pleinement éclairé) qui scintille puis s'éteint.
 * Les textures portent déjà la couleur (tools/MakeYamiTextures.java).
 */
public class DarkParticle extends SingleQuadParticle {
	private enum Kind { DARK, CHARGE, SPARK }

	private final Kind kind;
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

	protected DarkParticle(ClientLevel level, double x, double y, double z, double xd, double yd, double zd,
			SpriteSet sprites, Kind kind) {
		super(level, x, y, z, sprites.get(level.getRandom()));
		this.kind = kind;
		this.hasPhysics = false;
		this.gravity = 0.0F;
		this.tx = x;
		this.ty = y;
		this.tz = z;
		this.sx = x + xd;
		this.sy = y + yd;
		this.sz = z + zd;
		float r = this.random.nextFloat();
		switch (kind) {
			case DARK -> {
				this.xd = xd; this.yd = yd; this.zd = zd;
				this.friction = 0.9F;
				this.lifetime = 22 + this.random.nextInt(20);
				this.baseSize = 0.13F + r * 0.15F;
				this.growth = 1.7F + this.random.nextFloat() * 0.4F;
				this.spin = (this.random.nextFloat() - 0.5F) * 0.08F;
				this.maxAlpha = 0.9F + this.random.nextFloat() * 0.08F;
				float shade = 0.85F + this.random.nextFloat() * 0.15F;
				this.setColor(shade, shade, shade);
			}
			case SPARK -> {
				this.xd = xd; this.yd = yd; this.zd = zd;
				this.friction = 0.86F;
				this.lifetime = 10 + this.random.nextInt(10);
				this.baseSize = 0.05F + r * 0.05F;
				this.growth = 0.6F;
				this.spin = (this.random.nextFloat() - 0.5F) * 0.3F;
				this.maxAlpha = 1.0F;
			}
			default -> {   // CHARGE
				this.xd = 0; this.yd = 0; this.zd = 0;
				this.friction = 1.0F;
				this.lifetime = 8 + this.random.nextInt(6);
				this.baseSize = 0.08F + r * 0.06F;
				this.growth = 0.4F;
				this.spin = 0.0F;
				this.maxAlpha = 0.95F;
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
		}
		float life = this.age / (float) this.lifetime;
		this.oRoll = this.roll;
		this.roll += this.spin * (1.0F - life * 0.5F);
		switch (this.kind) {
			case DARK -> {
				// gonfle vite, reste opaque, puis se résorbe en rétrécissant
				float swell = 1.0F - (1.0F - life) * (1.0F - life);
				float out = life < 0.6F ? 0.0F : (life - 0.6F) / 0.4F;
				this.quadSize = this.baseSize * (1.0F + (this.growth - 1.0F) * swell) * (1.0F - 0.6F * out);
				this.alpha = this.maxAlpha * (1.0F - out * out);
			}
			case SPARK -> {
				// scintille
				float flicker = 0.65F + 0.35F * (float) Math.sin(this.age * 1.7F + this.baseSize * 40.0F);
				this.quadSize = this.baseSize * (1.0F - life * (1.0F - this.growth));
				this.alpha = this.maxAlpha * flicker * (1.0F - life * life);
			}
			default -> {
				this.quadSize = this.baseSize * (1.0F - life * 0.6F);
				this.alpha = this.maxAlpha * Math.min(1.0F, life * 3.0F);
			}
		}
	}

	@Override
	protected SingleQuadParticle.Layer getLayer() {
		return SingleQuadParticle.Layer.TRANSLUCENT;
	}

	@Override
	protected int getLightCoords(float partialTick) {
		// les éclats violets brillent dans le noir ; les ténèbres gardent l'éclairage du monde
		return this.kind == Kind.SPARK ? 0xF000F0 : super.getLightCoords(partialTick);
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
			return new DarkParticle(level, x, y, z, xd, yd, zd, this.sprites, this.kind);
		}
	}

	public static final class Dark extends Base {
		public Dark(SpriteSet sprites) {
			super(sprites, Kind.DARK);
		}
	}

	public static final class Charge extends Base {
		public Charge(SpriteSet sprites) {
			super(sprites, Kind.CHARGE);
		}
	}

	public static final class Spark extends Base {
		public Spark(SpriteSet sprites) {
			super(sprites, Kind.SPARK);
		}
	}
}
