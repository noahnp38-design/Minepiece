package minepiece.noah.client.yami;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.RandomSource;

/**
 * Particules de ténèbres du Yami Yami no Mi (Barbe Noire), dans le style de l'animé : noir d'encre, bords déchirés,
 * halo de grain gris en pointillé.
 * - Dark   : masse de ténèbres qui gonfle, tournoie lentement, puis se résorbe en rétrécissant (pas de voile gris :
 *            les ténèbres restent noires jusqu'au bout) ;
 * - Charge : part de position + vitesse et est aspirée vers la position (ténèbres qui rentrent dans la main) ;
 * - Spark  : grains gris qui s'éparpillent et s'éteignent ;
 * - Smoke  : grosse fumée noire en lobes (aura) qui gonfle, monte lentement puis se résorbe ;
 * - Flame  : flamme noire qui monte en ondulant ; ses images se jouent dans l'ordre (naissance, langue déchiquetée,
 *            dislocation en grain).
 * Les textures portent déjà la couleur (tools/MakeYamiTextures.java).
 */
public class DarkParticle extends SingleQuadParticle {
	private enum Kind { DARK, CHARGE, SPARK, FLAME, SMOKE }

	private final Kind kind;
	private final SpriteSet sprites;
	private final float sway;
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
		this.sprites = sprites;
		this.sway = this.random.nextFloat() * 6.28F;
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
			case SMOKE -> {
				this.xd = xd; this.yd = yd; this.zd = zd;
				this.friction = 0.95F;
				this.lifetime = 48 + this.random.nextInt(30);
				this.baseSize = 0.3F + r * 0.28F;
				this.growth = 2.3F + this.random.nextFloat() * 0.8F;   // gonfle en montant : la colonne s'élargit en haut
				this.spin = (this.random.nextFloat() - 0.5F) * 0.025F;
				this.maxAlpha = 0.97F;
			}
			case FLAME -> {
				this.xd = xd; this.yd = yd; this.zd = zd;
				this.friction = 0.9F;
				this.lifetime = 12 + this.random.nextInt(8);
				this.baseSize = 0.14F + r * 0.14F;
				this.growth = 1.35F;
				this.spin = 0.0F;
				this.maxAlpha = 1.0F;
				this.setSpriteFromAge(sprites);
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
		this.roll = kind == Kind.FLAME ? (this.random.nextFloat() - 0.5F) * 0.5F : this.random.nextFloat() * 6.2832F;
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
			case SMOKE -> {
				// gonfle vite puis lentement, monte et dérive ; reste opaque puis se résorbe en rétrécissant
				this.yd += 0.003;
				this.xd += Math.sin(this.age * 0.12F + this.sway) * 0.0015;
				this.zd += Math.cos(this.age * 0.12F + this.sway) * 0.0015;
				float swell = 1.0F - (1.0F - life) * (1.0F - life);
				float out = life < 0.72F ? 0.0F : (life - 0.72F) / 0.28F;
				this.quadSize = this.baseSize * (1.0F + (this.growth - 1.0F) * swell) * (1.0F - 0.4F * out);
				this.alpha = this.maxAlpha * (1.0F - out * out);
			}
			case FLAME -> {
				// monte en ondulant, les images défilent (naissance -> langue -> dislocation)
				this.setSpriteFromAge(this.sprites);
				this.yd += 0.006;
				this.xd += Math.sin(this.age * 0.6F + this.sway) * 0.004;
				this.zd += Math.cos(this.age * 0.6F + this.sway) * 0.004;
				this.quadSize = this.baseSize * (1.0F + (this.growth - 1.0F) * Math.min(1.0F, life * 2.5F));
				this.alpha = life > 0.85F ? this.maxAlpha * (1.0F - (life - 0.85F) / 0.15F) : this.maxAlpha;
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

	public static final class Smoke extends Base {
		public Smoke(SpriteSet sprites) {
			super(sprites, Kind.SMOKE);
		}
	}

	public static final class Flame extends Base {
		public Flame(SpriteSet sprites) {
			super(sprites, Kind.FLAME);
		}
	}

	public static final class Spark extends Base {
		public Spark(SpriteSet sprites) {
			super(sprites, Kind.SPARK);
		}
	}
}
