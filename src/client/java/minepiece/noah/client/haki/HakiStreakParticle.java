package minepiece.noah.client.haki;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;

/**
 * Un TRONÇON d'éclair du Haki des Rois : un ruban droit, de la longueur du tronçon, qui tourne autour de son axe pour
 * rester face à la caméra (jamais vu par la tranche, pas d'effet « étoile » ni « bâton »). L'image est un trait qui
 * traverse toute la particule (textures particle/haki_streak_0..11, voir tools/MakeKingFx) : les tronçons se raccordent
 * bout à bout et forment l'éclair (HakiLightning). La particule étant carrée, la largeur du trait se choisit par
 * l'image : 6 largeurs (WIDTHS, fraction du côté) en 2 familles, cœur noir bordé de rouge (0..5) ou cœur clair (6..11).
 * L'éclair crépite (éclat qui varie à chaque tick) puis s'amincit avant de disparaître.
 */
public class HakiStreakParticle extends SingleQuadParticle {
	/** Largeur du trait de chaque image, en fraction du côté de la particule : même table que tools/MakeKingFx. */
	private static final float[] WIDTHS = {0.05F, 0.08F, 0.12F, 0.18F, 0.26F, 0.38F};
	/** Les tronçons se recouvrent un peu : pas de trou aux coudes. */
	private static final float OVERLAP = 1.10F;
	/** Images de la particule (renseignées au chargement des ressources). */
	static SpriteSet sprites;

	private final SpriteSet set;
	private final float ax, ay, az;
	private final boolean bright;
	private int widthClass;
	private final Matrix3f basis = new Matrix3f();
	private final FacingCameraMode facing = this::face;

	/**
	 * @param mid    milieu du tronçon
	 * @param vec    vecteur d'un bout à l'autre
	 * @param width  largeur voulue du trait (blocs)
	 * @param bright true : cœur clair (étincelle), false : cœur noir bordé de rouge
	 */
	HakiStreakParticle(ClientLevel level, Vec3 mid, Vec3 vec, double width, int life, boolean bright, SpriteSet set) {
		super(level, mid.x, mid.y, mid.z, set.first());
		this.set = set;
		double len = Math.max(0.05, vec.length());
		this.ax = (float) (vec.x / len);
		this.ay = (float) (vec.y / len);
		this.az = (float) (vec.z / len);
		this.bright = bright;
		float side = (float) len * OVERLAP;
		this.quadSize = side * 0.5F;
		// image dont le trait a la largeur la plus proche de celle voulue
		float ratio = (float) width / side;
		int best = 0;
		for (int i = 1; i < WIDTHS.length; i++) {
			if (Math.abs(WIDTHS[i] - ratio) < Math.abs(WIDTHS[best] - ratio)) {
				best = i;
			}
		}
		this.widthClass = best;
		this.setSprite(image(best));
		this.lifetime = Math.max(1, life);
		this.hasPhysics = false;
		this.gravity = 0.0F;
		this.xd = 0.0;
		this.yd = 0.0;
		this.zd = 0.0;
		this.setSize((float) len, (float) len);
		this.setColor(1.0F, 1.0F, 1.0F);
		this.alpha = 1.0F;
	}

	private net.minecraft.client.renderer.texture.TextureAtlasSprite image(int widthClass) {
		int count = WIDTHS.length * 2;
		return this.set.get((this.bright ? WIDTHS.length : 0) + widthClass, count - 1);
	}

	@Override
	public void tick() {
		this.xo = this.x;
		this.yo = this.y;
		this.zo = this.z;
		if (this.age++ >= this.lifetime) {
			this.remove();
			return;
		}
		int left = this.lifetime - this.age;
		if (left <= 1 && this.lifetime > 2 && this.widthClass > 0) {
			this.widthClass--;                      // l'éclair s'amincit avant de s'éteindre
			this.setSprite(image(this.widthClass));
		}
		this.alpha = left <= 0 ? 0.6F : 0.82F + this.random.nextFloat() * 0.18F;   // crépite
	}

	/**
	 * Oriente le ruban : son axe X suit le tronçon, son axe Y est perpendiculaire au tronçon ET à la ligne de visée, sa
	 * face regarde donc la caméra autant que possible.
	 */
	private void face(Quaternionf q, Camera camera, float partialTick) {
		Vec3 cam = camera.position();
		float vx = (float) (this.x - cam.x), vy = (float) (this.y - cam.y), vz = (float) (this.z - cam.z);
		// Y = axe x visée
		float yx = this.ay * vz - this.az * vy;
		float yy = this.az * vx - this.ax * vz;
		float yz = this.ax * vy - this.ay * vx;
		float yl = (float) Math.sqrt(yx * yx + yy * yy + yz * yz);
		if (yl < 1.0E-4F) {
			q.set(camera.rotation());   // tronçon vu exactement dans l'axe
			return;
		}
		yx /= yl;
		yy /= yl;
		yz /= yl;
		// Z = X x Y : vers la caméra
		float zx = this.ay * yz - this.az * yy;
		float zy = this.az * yx - this.ax * yz;
		float zz = this.ax * yy - this.ay * yx;
		this.basis.set(this.ax, this.ay, this.az, yx, yy, yz, zx, zy, zz);
		q.setFromNormalized(this.basis);
	}

	@Override
	public FacingCameraMode getFacingCameraMode() {
		return this.facing;
	}

	@Override
	protected Layer getLayer() {
		return Layer.TRANSLUCENT;
	}

	@Override
	protected int getLightCoords(float partialTick) {
		return 0xF000F0;
	}

	/** Crée un tronçon et l'ajoute au monde (sans passer par le réglage « Particules » : c'est l'éclair lui-même). */
	static void add(net.minecraft.client.Minecraft mc, ClientLevel level, Vec3 from, Vec3 to, double width, int life, boolean bright) {
		if (sprites == null) {
			return;
		}
		Vec3 vec = to.subtract(from);
		if (vec.lengthSqr() < 1.0E-4) {
			return;
		}
		mc.particleEngine.add(new HakiStreakParticle(level, from.add(vec.scale(0.5)), vec, width, life, bright, sprites));
	}

	/** Enregistrement : garde les images ; la particule envoyée seule trace un petit trait le long de sa vitesse. */
	public static final class Provider implements ParticleProvider<SimpleParticleType> {
		public Provider(SpriteSet set) {
			sprites = set;
		}

		@Override
		public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
				double xd, double yd, double zd, RandomSource random) {
			Vec3 vec = new Vec3(xd, yd, zd);
			if (vec.lengthSqr() < 1.0E-4) {
				vec = new Vec3(random.nextDouble() - 0.5, random.nextDouble() - 0.5, random.nextDouble() - 0.5).normalize().scale(0.6);
			}
			return new HakiStreakParticle(level, new Vec3(x, y, z), vec, 0.06, 3, true, sprites);
		}
	}
}
