package minepiece.noah.client.gomu.gear2;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/**
 * Vapeur du Gear Second : blanc laiteux, nuances gris clair, bords diffus (textures tools/make_gear2_steam.py).
 * Chaque particule sort du corps avec l'élan donné, se détache et vit sa vie dans le monde : elle gonfle (vite puis
 * lentement), tourne sur elle-même en ralentissant, monte de plus en plus vite (chaleur), tourbillonne en volute (sa
 * vitesse horizontale tourne autour de la verticale) avec une légère turbulence, puis devient transparente. Ses images
 * se jouent pendant sa vie : bouffée dense -> volutes -> filaments.
 *  - Steam : vapeur du corps (épaules, dos, torse, avant-bras) ;
 *  - Burst : grosse bouffée de la libération de pression ;
 *  - Wisp  : petite volute légère (avant-bras, vue à la 1re personne, chaleur).
 */
public class SteamParticle extends SingleQuadParticle {
	private enum Kind { STEAM, BURST, WISP }

	private final SpriteSet sprites;
	private final float baseSize, growth, maxAlpha, curl, sway, lift;
	private float spin;

	protected SteamParticle(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites, Kind kind) {
		super(level, x, y, z, sprites.first());
		this.sprites = sprites;
		this.hasPhysics = false;
		this.gravity = 0.0F;
		this.xd = xd;
		this.yd = yd;
		this.zd = zd;
		RandomSource r = this.random;
		this.sway = r.nextFloat() * Mth.TWO_PI;
		switch (kind) {
			case BURST -> {
				this.friction = 0.9F;
				this.lifetime = 24 + r.nextInt(14);
				this.baseSize = 0.2F + r.nextFloat() * 0.12F;
				this.growth = 2.2F + r.nextFloat() * 0.6F;
				this.maxAlpha = 0.5F + r.nextFloat() * 0.15F;
				this.curl = (r.nextFloat() - 0.5F) * 0.12F;
				this.lift = 0.0025F;
				this.spin = (r.nextFloat() - 0.5F) * 0.09F;
			}
			case WISP -> {
				this.friction = 0.9F;
				this.lifetime = 10 + r.nextInt(8);
				this.baseSize = 0.05F + r.nextFloat() * 0.03F;
				this.growth = 2.0F + r.nextFloat() * 0.5F;
				this.maxAlpha = 0.3F + r.nextFloat() * 0.1F;
				this.curl = (r.nextFloat() - 0.5F) * 0.3F;
				this.lift = 0.0035F;
				this.spin = (r.nextFloat() - 0.5F) * 0.2F;
			}
			default -> {
				this.friction = 0.93F;
				this.lifetime = 24 + r.nextInt(16);
				this.baseSize = 0.11F + r.nextFloat() * 0.07F;
				this.growth = 2.4F + r.nextFloat() * 0.6F;
				this.maxAlpha = 0.5F + r.nextFloat() * 0.18F;
				this.curl = (r.nextFloat() - 0.5F) * 0.16F;
				this.lift = 0.003F;
				this.spin = (r.nextFloat() - 0.5F) * 0.12F;
			}
		}
		// blanc laiteux, parfois une nuance gris clair
		float shade = r.nextFloat() < 0.3F ? 0.84F + r.nextFloat() * 0.08F : 0.94F + r.nextFloat() * 0.06F;
		this.setColor(shade, shade, Math.min(1.0F, shade + 0.01F));
		this.quadSize = this.baseSize;
		this.alpha = 0.0F;
		this.roll = r.nextFloat() * Mth.TWO_PI;
		this.oRoll = this.roll;
		this.setSpriteFromAge(sprites);
	}

	@Override
	public void tick() {
		super.tick();
		if (this.removed) {
			return;
		}
		float life = this.age / (float) this.lifetime;
		this.setSpriteFromAge(this.sprites);
		// rotation qui ralentit
		this.oRoll = this.roll;
		this.roll += this.spin;
		this.spin *= 0.96F;
		// la chaleur la fait monter de plus en plus vite ; volute : la vitesse horizontale tourne autour de la verticale
		this.yd += this.lift * (0.6F + life);
		double c = Math.cos(this.curl), s = Math.sin(this.curl);
		double nx = this.xd * c - this.zd * s, nz = this.xd * s + this.zd * c;
		this.xd = nx + Math.sin(this.age * 0.35F + this.sway) * 0.0016;
		this.zd = nz + Math.cos(this.age * 0.31F + this.sway) * 0.0016;
		// gonfle vite puis lentement ; apparaît en 3 ticks, se dissipe en devenant transparente
		float swell = 1.0F - (1.0F - life) * (1.0F - life);
		this.quadSize = this.baseSize * (1.0F + (this.growth - 1.0F) * swell);
		float in = Math.min(1.0F, this.age / 3.0F);
		float out = life < 0.35F ? 1.0F : 1.0F - (life - 0.35F) / 0.65F;
		this.alpha = this.maxAlpha * in * out * out;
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
		public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z, double xd, double yd, double zd,
				RandomSource random) {
			return new SteamParticle(level, x, y, z, xd, yd, zd, this.sprites, this.kind);
		}
	}

	public static final class Steam extends Base {
		public Steam(SpriteSet sprites) {
			super(sprites, Kind.STEAM);
		}
	}

	public static final class Burst extends Base {
		public Burst(SpriteSet sprites) {
			super(sprites, Kind.BURST);
		}
	}

	public static final class Wisp extends Base {
		public Wisp(SpriteSet sprites) {
			super(sprites, Kind.WISP);
		}
	}
}
