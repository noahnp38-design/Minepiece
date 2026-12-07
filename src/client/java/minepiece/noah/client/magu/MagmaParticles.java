package minepiece.noah.client.magu;

import java.util.ArrayList;
import java.util.List;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import minepiece.noah.MinePiece;
import minepiece.noah.client.gura.GuraMesh;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Particules du magma, réutilisables par toutes les techniques (et par d'autres fruits volcaniques) :
 *  - DROPLET  goutte de magma : tombe, s'étire avec la vitesse, s'écrase en éclaboussure au sol (ou fume dans l'eau) ;
 *  - ROCK     roche volcanique (modèle volcanic_fragment) : projetée, rebondit, refroidit (les fissures s'éteignent) ;
 *  - SMOKE    fumée noire épaisse : monte, grossit, tourne ;
 *  - EMBER    braise : point très lumineux qui monte en tremblotant puis retombe ;
 *  - SPLASH   éclaboussure plate au sol ou sur un mur : brûlante puis figée en croûte noire ;
 *  - SHOCKWAVE onde de choc orange : anneau qui s'élargit ;
 *  - HEAT     distorsion de chaleur, très discrète (pas de shader : voile ondulé presque transparent) ;
 *  - FLASH    éclair blanc-jaune très bref ; BURN marque de brûlure ; STEAM vapeur blanche ; INDICATOR zone de danger.
 * Toutes partagent un seul réservoir plafonné (MAX) avec un niveau de détail selon la distance à la caméra.
 */
final class MagmaParticles {
	static final int DROPLET = 0, ROCK = 1, SMOKE = 2, EMBER = 3, SPLASH = 4, SHOCKWAVE = 5, HEAT = 6, FLASH = 7, BURN = 8, STEAM = 9,
			INDICATOR = 10, STREAK = 11;
	private static final int TYPES = 12;
	static final int MAX = 1800;
	/** Plafond par type ; les gouttes sont nombreuses (pluie de lave du Ryusei Kazan). */
	private static final int[] CAP = {560, 60, 170, 320, 60, 12, 24, 16, 24, 90, 24, 70};

	static final Identifier SMOKE_TEX = MinePiece.id("textures/fx/magu/smoke.png");
	static final Identifier EMBER_TEX = MinePiece.id("textures/fx/magu/ember.png");
	static final Identifier GLOW_TEX = MinePiece.id("textures/fx/magu/glow.png");
	static final Identifier HEAT_TEX = MinePiece.id("textures/fx/magu/heat.png");
	static final Identifier RING_TEX = MinePiece.id("textures/fx/magu/ring.png");
	static final Identifier SPLAT_TEX = MinePiece.id("textures/fx/magu/splat.png");
	static final Identifier SPLAT_GLOW_TEX = MinePiece.id("textures/fx/magu/splat_glow.png");
	static final Identifier BURN_TEX = MinePiece.id("textures/fx/magu/burn.png");
	static final Identifier BURN_GLOW_TEX = MinePiece.id("textures/fx/magu/burn_glow.png");
	static final Identifier INDICATOR_TEX = MinePiece.id("textures/fx/magu/indicator.png");
	static final Identifier STREAK_TEX = MinePiece.id("textures/fx/magu/streak.png");

	/** Palette du magma. */
	static final int CRUST = 0x17100D, DARK = 0x650C08, RED = 0xD52208, ORANGE = 0xFF6500, GOLD = 0xFFBC21, WHITE_HOT = 0xFFF2A0;

	static final class P {
		int type;
		double x, y, z, px, py, pz, vx, vy, vz;
		double dist;   // distance² à la caméra, pour le tri du rendu
		float age, life, size, size2, rot, spin, alpha = 1;
		/** Normale (décalcomanies, anneaux). */
		float nx, ny = 1, nz;
		int color = 0xFFFFFF, seed, bounces;
		boolean resting;
	}

	private static final List<P> LIST = new ArrayList<>();
	private static final int[] COUNT = new int[TYPES];
	private static final RandomSource RND = RandomSource.create();
	/** Position de la caméra au dernier rendu : niveau de détail des émetteurs. */
	private static Vec3 cam = Vec3.ZERO;

	private MagmaParticles() {}

	static RandomSource rnd() {
		return RND;
	}

	static int count() {
		return LIST.size();
	}

	static void clear() {
		LIST.clear();
		java.util.Arrays.fill(COUNT, 0);
	}

	/** Facteur de détail (0..1) pour un émetteur à cette position : loin de la caméra ou réservoir plein -> moins. */
	static float lod(double x, double y, double z) {
		double d = cam.distanceToSqr(x, y, z);
		float k = d > 96 * 96 ? 0.2F : d > 56 * 56 ? 0.4F : d > 28 * 28 ? 0.7F : 1.0F;
		float fill = LIST.size() / (float) MAX;
		if (fill > 0.6F) {
			k *= Mth.clamp(1.0F - (fill - 0.6F) / 0.4F, 0.15F, 1.0F);
		}
		return k;
	}

	/** Nombre réduit selon le niveau de détail (au moins 1 si n > 0 et proche). */
	static int lod(int n, double x, double y, double z) {
		float f = n * lod(x, y, z);
		int k = (int) f;
		if (RND.nextFloat() < f - k) {
			k++;
		}
		return k;
	}

	static P add(int type, double x, double y, double z, double vx, double vy, double vz, float life, float size) {
		if (LIST.size() >= MAX || COUNT[type] >= CAP[type]) {
			// plein : les décors durables (taches, roches) prennent la place des plus anciens de leur type
			if (type != SPLASH && type != BURN && type != ROCK) {
				return null;
			}
			for (int i = 0; i < LIST.size(); i++) {
				if (LIST.get(i).type == type) {
					LIST.remove(i);
					COUNT[type]--;
					break;
				}
			}
			if (LIST.size() >= MAX) {
				return null;
			}
		}
		P p = new P();
		p.type = type;
		p.x = p.px = x;
		p.y = p.py = y;
		p.z = p.pz = z;
		p.vx = vx;
		p.vy = vy;
		p.vz = vz;
		p.life = Math.max(1, life);
		p.size = size;
		p.size2 = size;
		p.rot = RND.nextFloat() * 6.2832F;
		p.seed = RND.nextInt();
		LIST.add(p);
		COUNT[type]++;
		return p;
	}

	// ------------------------------------------------------------------ émetteurs pratiques

	static void droplet(double x, double y, double z, double vx, double vy, double vz, float size) {
		P p = add(DROPLET, x, y, z, vx, vy, vz, 40 + RND.nextInt(30), size);
		if (p != null) {
			p.color = RND.nextFloat() < 0.3F ? WHITE_HOT : GOLD;
		}
	}

	static void rock(double x, double y, double z, double vx, double vy, double vz, float size) {
		P p = add(ROCK, x, y, z, vx, vy, vz, 45 + RND.nextInt(30), size);
		if (p != null) {
			p.spin = (RND.nextFloat() - 0.5F) * 0.7F;
			p.seed = RND.nextInt(3);
		}
	}

	static void smoke(double x, double y, double z, double vx, double vy, double vz, float size, float life) {
		P p = add(SMOKE, x, y, z, vx, vy, vz, life, size);
		if (p != null) {
			p.size2 = size * (1.6F + RND.nextFloat() * 0.6F);
			p.spin = (RND.nextFloat() - 0.5F) * 0.06F;
			p.alpha = 0.5F + RND.nextFloat() * 0.2F;
		}
	}

	static void steam(double x, double y, double z, float size) {
		P p = add(STEAM, x, y, z, (RND.nextFloat() - 0.5F) * 0.04F, 0.06F + RND.nextFloat() * 0.06F, (RND.nextFloat() - 0.5F) * 0.04F,
				20 + RND.nextInt(16), size);
		if (p != null) {
			p.size2 = size * 2.6F;
			p.spin = (RND.nextFloat() - 0.5F) * 0.08F;
		}
	}

	static void ember(double x, double y, double z, double vx, double vy, double vz) {
		P p = add(EMBER, x, y, z, vx, vy, vz, 18 + RND.nextInt(26), 0.05F + RND.nextFloat() * 0.07F);
		if (p != null) {
			p.color = RND.nextFloat() < 0.35F ? WHITE_HOT : RND.nextFloat() < 0.5F ? GOLD : ORANGE;
		}
	}

	static void flash(double x, double y, double z, float size, int life) {
		P p = add(FLASH, x, y, z, 0, 0, 0, life, size);
		if (p != null) {
			p.color = WHITE_HOT;
		}
	}

	static void heat(double x, double y, double z, float size) {
		add(HEAT, x, y, z, (RND.nextFloat() - 0.5F) * 0.01F, 0.025F, (RND.nextFloat() - 0.5F) * 0.01F, 16 + RND.nextInt(10), size);
	}

	/** Anneau qui s'élargit de 0 à r (normale nx, ny, nz). */
	static void shockwave(double x, double y, double z, float r, int life, float nx, float ny, float nz, int color) {
		P p = add(SHOCKWAVE, x, y, z, 0, 0, 0, life, r);
		if (p != null) {
			float l = Mth.sqrt(nx * nx + ny * ny + nz * nz);
			p.nx = l < 1.0E-4F ? 0 : nx / l;
			p.ny = l < 1.0E-4F ? 1 : ny / l;
			p.nz = l < 1.0E-4F ? 0 : nz / l;
			p.color = color;
		}
	}

	/** Tache plate (éclaboussure ou brûlure) posée sur une surface. */
	static P decal(int type, double x, double y, double z, float size, float life, float nx, float ny, float nz) {
		P p = add(type, x, y, z, 0, 0, 0, life, size);
		if (p != null) {
			p.nx = nx;
			p.ny = ny;
			p.nz = nz;
		}
		return p;
	}

	static void indicator(double x, double y, double z, float r, int ticks) {
		P p = add(INDICATOR, x, y, z, 0, 0, 0, Math.max(4, ticks), r);
		if (p != null) {
			p.color = ORANGE;
		}
	}

	/** Trait de vitesse (direction v, longueur len). */
	static void streak(double x, double y, double z, double vx, double vy, double vz, float len, float width, int life) {
		P p = add(STREAK, x, y, z, vx, vy, vz, life, width);
		if (p != null) {
			p.size2 = len;
			p.color = RND.nextFloat() < 0.5F ? GOLD : WHITE_HOT;
		}
	}

	/** Gerbe de gouttes, roches, braises et fumée (explosion volcanique de taille s). */
	static void burst(double x, double y, double z, float s, float nx, float ny, float nz, boolean big) {
		float k = lod(x, y, z);
		int drops = (int) ((big ? 46 : 20) * s * k);
		for (int i = 0; i < drops; i++) {
			Vector3f d = hemi(nx, ny, nz, 0.55F);
			float sp = (0.25F + RND.nextFloat() * 0.55F) * (0.7F + 0.3F * s);
			droplet(x, y, z, d.x * sp, d.y * sp + 0.12F, d.z * sp, 0.12F + RND.nextFloat() * 0.18F * s);
		}
		int rocks = (int) ((big ? 7 : 3) * s * k);
		for (int i = 0; i < rocks; i++) {
			Vector3f d = hemi(nx, ny, nz, 0.4F);
			float sp = (0.3F + RND.nextFloat() * 0.5F) * (0.7F + 0.3F * s);
			rock(x + d.x * 0.4, y + d.y * 0.4, z + d.z * 0.4, d.x * sp, d.y * sp + 0.25F, d.z * sp, (0.45F + RND.nextFloat() * 0.7F) * Math.min(1.25F, s));
		}
		int embers = (int) ((big ? 40 : 16) * s * k);
		for (int i = 0; i < embers; i++) {
			Vector3f d = hemi(nx, ny, nz, 0.2F);
			float sp = 0.1F + RND.nextFloat() * 0.45F;
			ember(x, y, z, d.x * sp, d.y * sp + 0.08F, d.z * sp);
		}
		int puffs = (int) ((big ? 8 : 3) * s * k);
		for (int i = 0; i < puffs; i++) {
			Vector3f d = hemi(nx, ny, nz, 0.0F);
			float sp = 0.04F + RND.nextFloat() * 0.14F;
			smoke(x + d.x * s, y + d.y * s * 0.5F, z + d.z * s, d.x * sp, 0.03F + RND.nextFloat() * 0.06F, d.z * sp,
					(0.7F + RND.nextFloat() * 0.6F) * s, 30 + RND.nextInt(30));
		}
	}

	/** Colonne de fumée qui monte au-dessus d'un impact. */
	static void column(double x, double y, double z, float s) {
		int n = lod((int) (5 * s) + 1, x, y, z);
		for (int i = 0; i < n; i++) {
			float h = RND.nextFloat();
			smoke(x + (RND.nextFloat() - 0.5F) * s * 0.8F, y + h * s * 1.5F, z + (RND.nextFloat() - 0.5F) * s * 0.8F,
					(RND.nextFloat() - 0.5F) * 0.03F, 0.08F + RND.nextFloat() * 0.1F + h * 0.05F, (RND.nextFloat() - 0.5F) * 0.03F,
					(0.8F + RND.nextFloat() * 0.6F) * s * 0.7F, 45 + RND.nextInt(30));
		}
	}

	/** Direction aléatoire dans l'hémisphère de normale n (cone : 0 = toute l'hémisphère, 1 = le long de n). */
	static Vector3f hemi(float nx, float ny, float nz, float cone) {
		Vector3f d = new Vector3f(RND.nextFloat() * 2 - 1, RND.nextFloat() * 2 - 1, RND.nextFloat() * 2 - 1);
		if (d.lengthSquared() < 1.0E-4F) {
			d.set(0, 1, 0);
		}
		d.normalize();
		Vector3f n = new Vector3f(nx, ny, nz);
		if (n.lengthSquared() < 1.0E-4F) {
			n.set(0, 1, 0);
		}
		n.normalize();
		if (d.dot(n) < 0) {
			d.negate();
		}
		return d.lerp(n, cone).normalize();
	}

	// ------------------------------------------------------------------ simulation

	static void tick(ClientLevel level) {
		for (int i = LIST.size() - 1; i >= 0; i--) {
			P p = LIST.get(i);
			p.px = p.x;
			p.py = p.y;
			p.pz = p.z;
			p.age++;
			if (p.age >= p.life || !step(level, p)) {
				LIST.remove(i);
				COUNT[p.type]--;
			}
		}
	}

	/** Un pas de simulation ; false = la particule disparaît. */
	private static boolean step(ClientLevel level, P p) {
		switch (p.type) {
			case DROPLET -> {
				p.vy -= 0.045;
				p.vx *= 0.985;
				p.vz *= 0.985;
				double nx = p.x + p.vx, ny = p.y + p.vy, nz = p.z + p.vz;
				BlockPos bp = BlockPos.containing(nx, ny, nz);
				if (!level.hasChunkAt(bp)) {
					return false;
				}
				if (level.getFluidState(bp).is(FluidTags.WATER)) {
					steam(nx, bp.getY() + 1.0, nz, 0.4F);
					return false;
				}
				double top = solidTop(level, bp, ny);
				if (!Double.isNaN(top)) {
					// s'écrase : tache de magma qui refroidit
					if (RND.nextFloat() < 0.3F) {
						P s = decal(SPLASH, nx, top + 0.015, nz, p.size * (2.2F + RND.nextFloat() * 1.6F), 50 + RND.nextInt(40), 0, 1, 0);
						if (s != null) {
							s.rot = RND.nextFloat() * 6.28F;
						}
					}
					if (RND.nextFloat() < 0.25F) {
						ember(nx, top + 0.05, nz, (RND.nextFloat() - 0.5F) * 0.1F, 0.12F, (RND.nextFloat() - 0.5F) * 0.1F);
					}
					return false;
				}
				p.x = nx;
				p.y = ny;
				p.z = nz;
			}
			case ROCK -> {
				if (p.resting) {
					// le sol sous la roche a été creusé (cratère) : elle retombe
					if (Math.floorMod((int) p.age + p.seed, 5) == 0 && empty(level, p.x, p.y - 0.08 * p.size - 0.06, p.z)) {
						p.resting = false;
						p.bounces = 2;
					}
					return true;
				}
				p.vy -= 0.05;
				p.vx *= 0.99;
				p.vz *= 0.99;
				p.rot += p.spin;
				double nx = p.x + p.vx, ny = p.y + p.vy, nz = p.z + p.vz;
				BlockPos bp = BlockPos.containing(nx, ny, nz);
				if (!level.hasChunkAt(bp)) {
					return false;
				}
				double top = solidTop(level, bp, ny);
				if (!Double.isNaN(top) && p.vy < 0) {
					ny = top + 0.08 * p.size;
					if (++p.bounces > 2 || Math.abs(p.vy) < 0.12) {
						p.resting = true;
						p.vx = p.vy = p.vz = 0;
					} else {
						p.vy = -p.vy * 0.35;
						p.vx *= 0.55;
						p.vz *= 0.55;
						p.spin *= 0.6F;
					}
				} else if (!level.getBlockState(BlockPos.containing(nx, p.y, nz)).getCollisionShape(level, BlockPos.containing(nx, p.y, nz)).isEmpty()) {
					// mur : rebond latéral
					p.vx = -p.vx * 0.3;
					p.vz = -p.vz * 0.3;
					nx = p.x;
					nz = p.z;
				}
				p.x = nx;
				p.y = ny;
				p.z = nz;
				// les roches encore brûlantes fument
				if (p.age < p.life * 0.3F && RND.nextFloat() < 0.05F && LIST.size() < MAX * 0.7F) {
					smoke(p.x, p.y, p.z, 0, 0.04, 0, 0.25F * p.size + 0.15F, 22 + RND.nextInt(14));
				}
			}
			case SMOKE, STEAM -> {
				p.vx *= 0.955;
				p.vz *= 0.955;
				p.vy = p.vy * 0.97 + (p.type == STEAM ? 0.006 : 0.0035);
				p.x += p.vx;
				p.y += p.vy;
				p.z += p.vz;
				p.rot += p.spin;
			}
			case EMBER -> {
				// monte en tremblotant puis retombe en refroidissant
				p.vx = p.vx * 0.94 + (RND.nextFloat() - 0.5F) * 0.025F;
				p.vz = p.vz * 0.94 + (RND.nextFloat() - 0.5F) * 0.025F;
				p.vy = p.vy * 0.94 + (p.age < p.life * 0.5F ? 0.004 : -0.006);
				p.x += p.vx;
				p.y += p.vy;
				p.z += p.vz;
			}
			case HEAT -> {
				p.x += p.vx;
				p.y += p.vy;
				p.z += p.vz;
			}
			case STREAK -> {
				p.x += p.vx * 0.3;
				p.y += p.vy * 0.3;
				p.z += p.vz * 0.3;
			}
			case SPLASH, BURN -> {
				// le bloc qui porte la marque a été creusé (cratère, trou) : au sol, elle retombe sur le nouveau fond ; sur un
				// mur, elle disparaît (sinon elle flotterait dans le vide)
				if (Math.floorMod((int) p.age + p.seed, 4) == 0 && empty(level, p.x - p.nx * 0.08, p.y - p.ny * 0.08, p.z - p.nz * 0.08)) {
					return p.ny > 0.7F && resettle(level, p);
				}
			}
			default -> {}
		}
		return true;
	}

	/** Pas de collision à ce point (bloc creusé) ; un tronçon non chargé compte comme plein. */
	private static boolean empty(ClientLevel level, double x, double y, double z) {
		BlockPos bp = BlockPos.containing(x, y, z);
		return level.hasChunkAt(bp) && level.getBlockState(bp).getCollisionShape(level, bp).isEmpty();
	}

	/** Pose une marque au sol sur le premier sol solide en dessous (jusqu'à 12 blocs) ; false s'il n'y en a pas. */
	private static boolean resettle(ClientLevel level, P p) {
		BlockPos start = BlockPos.containing(p.x, p.y - 0.1, p.z);
		for (int i = 0; i <= 12; i++) {
			BlockPos bp = start.below(i);
			double top = solidTop(level, bp, bp.getY() + 1.0);
			if (!Double.isNaN(top)) {
				p.y = p.py = top + 0.012;
				return true;
			}
		}
		return false;
	}

	/** Dessus solide du bloc bp (si le point y est dedans), sinon NaN. */
	static double solidTop(ClientLevel level, BlockPos bp, double y) {
		BlockState st = level.getBlockState(bp);
		VoxelShape shape = st.getCollisionShape(level, bp);
		if (shape.isEmpty()) {
			return Double.NaN;
		}
		double top = bp.getY() + shape.max(Direction.Axis.Y);
		return y <= top + 0.001 ? top : Double.NaN;
	}

	// ------------------------------------------------------------------ rendu

	/** Repère de rendu partagé (caméra, temps). */
	static final class View {
		final PoseStack ps;
		final SubmitNodeCollector col;
		final Vec3 cam;
		final Vector3f right, up;
		final ClientLevel level;
		final float partial;
		final float time;

		View(PoseStack ps, SubmitNodeCollector col, Vec3 cam, Quaternionf rot, ClientLevel level, float partial, float time) {
			this.ps = ps;
			this.col = col;
			this.cam = cam;
			this.right = rot.transform(new Vector3f(1, 0, 0));
			this.up = rot.transform(new Vector3f(0, 1, 0));
			this.level = level;
			this.partial = partial;
			this.time = time;
		}

		int light(double x, double y, double z) {
			BlockPos bp = BlockPos.containing(x, y, z);
			return level.hasChunkAt(bp) ? LightCoordsUtil.getLightCoords(level, bp) : 0xF000F0;
		}
	}

	static void render(View v) {
		cam = v.cam;
		if (LIST.isEmpty()) {
			return;
		}
		float pt = v.partial;
		// --- fumée noire (éclairée par le monde) et vapeur. En 26.3 ce rendu écrit la profondeur sur tout le quad, bords
		// transparents compris : dessinée dans le désordre, une bouffée proche découpait un rectangle net dans les bouffées
		// plus lointaines dessinées après elle. On la dessine donc de la plus lointaine à la plus proche.
		List<P> smoke = byDistance(SMOKE, v.cam);
		v.col.submitCustomGeometry(v.ps, RenderTypes.entityTranslucent(SMOKE_TEX), (pose, vc) -> {
			for (P p : smoke) {
				float k = (p.age + pt) / p.life;
				float a = p.alpha * Math.min(1.0F, k * 6.0F) * (1.0F - MaguAnim.sm((k - 0.55F) / 0.45F));
				float s = Mth.lerp(1.0F - (1.0F - k) * (1.0F - k), p.size, p.size2);
				a *= near(v, p, pt, s);
				if (a <= 0.01F) continue;
				int frame = Math.floorMod(p.seed, 4);
				billboard(vc, pose, v, p, pt, s, p.rot + p.spin * pt, argb(a, 0xFFFFFF), v.light(p.x, p.y, p.z), frame * 0.25F, 0, frame * 0.25F + 0.25F, 1);
			}
		});
		List<P> steam = byDistance(STEAM, v.cam);
		v.col.submitCustomGeometry(v.ps, RenderTypes.entityTranslucent(GLOW_TEX), (pose, vc) -> {
			for (P p : steam) {
				float k = (p.age + pt) / p.life;
				float a = 0.55F * Math.min(1.0F, k * 5.0F) * (1.0F - k);
				float s = Mth.lerp(k, p.size, p.size2);
				a *= near(v, p, pt, s);
				billboard(vc, pose, v, p, pt, s, p.rot, argb(a, 0xE8E4E0), v.light(p.x, p.y, p.z), 0, 0, 1, 1);
			}
		});
		// --- distorsion de chaleur (voile ondulé presque invisible), en additif : elle ne doit rien masquer derrière elle
		// (en translucide elle écrivait la profondeur et découpait la fumée dessinée après elle)
		v.col.submitCustomGeometry(v.ps, RenderTypes.eyes(HEAT_TEX), (pose, vc) -> {
			for (P p : LIST) {
				if (p.type != HEAT) continue;
				float k = (p.age + pt) / p.life;
				float a = 0.13F * (float) Math.sin(Math.PI * k);
				float s = p.size * (0.8F + 0.4F * k);
				a *= near(v, p, pt, s);
				float scroll = (v.time * 0.6F + (p.seed & 15) * 0.07F) % 1.0F;
				billboard(vc, pose, v, p, pt, s, 0, tint(a * 0.6F, 0xFFD8B0), 0xF000F0, 0, scroll, 1, scroll + 0.5F);
			}
		});
		// --- éclaboussures et brûlures (croûte sombre éclairée par le monde)
		v.col.submitCustomGeometry(v.ps, RenderTypes.entityTranslucent(SPLAT_TEX), (pose, vc) -> {
			for (P p : LIST) {
				if (p.type != SPLASH) continue;
				float k = (p.age + pt) / p.life;
				float s = p.size * Math.min(1.0F, 0.35F + (p.age + pt) / 3.0F);
				decalQuad(vc, pose, v, p, s, argb(1.0F - MaguAnim.sm((k - 0.8F) / 0.2F), 0xFFFFFF), v.light(p.x, p.y + 0.2, p.z));
			}
		});
		v.col.submitCustomGeometry(v.ps, RenderTypes.entityTranslucent(BURN_TEX), (pose, vc) -> {
			for (P p : LIST) {
				if (p.type != BURN) continue;
				float k = (p.age + pt) / p.life;
				float s = p.size * Math.min(1.0F, 0.5F + (p.age + pt) / 4.0F);
				decalQuad(vc, pose, v, p, s, argb(0.9F * (1.0F - MaguAnim.sm((k - 0.75F) / 0.25F)), 0xFFFFFF), v.light(p.x, p.y + 0.2, p.z));
			}
		});
		// --- lueurs (passe additive) : taches encore chaudes
		v.col.submitCustomGeometry(v.ps, RenderTypes.eyes(SPLAT_GLOW_TEX), (pose, vc) -> {
			for (P p : LIST) {
				if (p.type != SPLASH) continue;
				float k = (p.age + pt) / p.life;
				float g = 1.0F - MaguAnim.sm(k / 0.6F);
				if (g <= 0.02F) continue;
				float s = p.size * Math.min(1.0F, 0.35F + (p.age + pt) / 3.0F);
				decalQuad(vc, pose, v, p, s * 1.02F, MaguModel.grey(g), 0xF000F0);
			}
		});
		v.col.submitCustomGeometry(v.ps, RenderTypes.eyes(BURN_GLOW_TEX), (pose, vc) -> {
			for (P p : LIST) {
				if (p.type != BURN) continue;
				float k = (p.age + pt) / p.life;
				float g = (1.0F - MaguAnim.sm(k / 0.5F)) * (0.8F + 0.2F * (float) Math.sin(v.time * 9 + p.seed));
				if (g <= 0.02F) continue;
				float s = p.size * Math.min(1.0F, 0.5F + (p.age + pt) / 4.0F);
				decalQuad(vc, pose, v, p, s * 1.01F, MaguModel.grey(g), 0xF000F0);
			}
		});
		// --- zone de danger du Ryusei Kazan : cercle brûlant qui pulse de plus en plus vite
		v.col.submitCustomGeometry(v.ps, RenderTypes.eyes(INDICATOR_TEX), (pose, vc) -> {
			for (P p : LIST) {
				if (p.type != INDICATOR) continue;
				float k = (p.age + pt) / p.life;
				float pulse = 0.55F + 0.45F * (float) Math.sin((p.age + pt) * (0.35F + 1.2F * k));
				float a = Math.min(1.0F, k * 4.0F) * (0.45F + 0.55F * k) * pulse;
				float s = p.size * (0.85F + 0.15F * MaguAnim.sm(k * 3.0F));
				decalQuad(vc, pose, v, p, s, tint(a, ORANGE), 0xF000F0);
			}
		});
		// --- ondes de choc
		v.col.submitCustomGeometry(v.ps, RenderTypes.eyes(RING_TEX), (pose, vc) -> {
			for (P p : LIST) {
				if (p.type != SHOCKWAVE) continue;
				float k = (p.age + pt) / p.life;
				float r = p.size * (1.0F - (1.0F - k) * (1.0F - k) * (1.0F - k));
				float a = (1.0F - MaguAnim.sm((k - 0.25F) / 0.75F)) * nearRing(v, p, r);
				if (a <= 0.01F) continue;
				ring(vc, pose, v, p, Math.max(0.05F, r), 0.12F + 0.25F * (1 - k), tint(a, p.color));
				ring(vc, pose, v, p, Math.max(0.05F, r * 0.82F), 0.5F, tint(a * 0.3F, RED));
			}
		});
		// --- gouttes (traînées incandescentes), braises, éclairs, traits de vitesse
		v.col.submitCustomGeometry(v.ps, RenderTypes.eyes(GLOW_TEX), (pose, vc) -> {
			for (P p : LIST) {
				switch (p.type) {
					case DROPLET -> {
						float k = (p.age + pt) / p.life;
						int c = k < 0.4F ? lerpColor(p.color, ORANGE, k / 0.4F) : lerpColor(ORANGE, RED, (k - 0.4F) / 0.6F);
						stretched(vc, pose, v, p, pt, p.size, 1.8F, tint(1.0F, c));
					}
					case EMBER -> {
						float k = (p.age + pt) / p.life;
						float flick = 0.7F + 0.3F * (float) Math.sin((p.age + pt) * 1.7F + p.seed);
						int c = lerpColor(p.color, RED, k);
						billboard(vc, pose, v, p, pt, p.size * 2.2F, 0, tint(flick * (1.0F - k * k), c), 0xF000F0, 0, 0, 1, 1);
					}
					case FLASH -> {
						float k = (p.age + pt) / p.life;
						float a = (1.0F - k * k) * near(v, p, pt, p.size);
						billboard(vc, pose, v, p, pt, p.size * (0.7F + 0.6F * k), 0, tint(a, p.color), 0xF000F0, 0, 0, 1, 1);
						billboard(vc, pose, v, p, pt, p.size * 1.8F * (0.6F + 0.8F * k), 0, tint(a * 0.6F, ORANGE), 0xF000F0, 0, 0, 1, 1);
					}
					case ROCK -> {
						// halo des roches encore brûlantes
						float k = (p.age + pt) / p.life;
						float g = 1.0F - MaguAnim.sm(k / 0.45F);
						if (g > 0.05F) {
							billboard(vc, pose, v, p, pt, 0.35F * p.size, 0, tint(g * 0.5F, ORANGE), 0xF000F0, 0, 0, 1, 1);
						}
					}
					default -> {}
				}
			}
		});
		v.col.submitCustomGeometry(v.ps, RenderTypes.eyes(STREAK_TEX), (pose, vc) -> {
			for (P p : LIST) {
				if (p.type != STREAK) continue;
				float k = (p.age + pt) / p.life;
				line(vc, pose, v, p, pt, p.size, p.size2, tint(0.8F * (1.0F - k), p.color));
			}
		});
		// --- roches volcaniques (modèle 3D : croûte + fissures qui s'éteignent)
		MaguModel frag = MaguModel.get(MaguModel.FRAGMENT);
		for (P p : LIST) {
			if (p.type != ROCK) continue;
			double x = Mth.lerp(pt, p.px, p.x), y = Mth.lerp(pt, p.py, p.y), z = Mth.lerp(pt, p.pz, p.z);
			float k = (p.age + pt) / p.life;
			float shrink = 1.0F - MaguAnim.sm((k - 0.85F) / 0.15F);
			if (shrink <= 0.01F) continue;
			v.ps.pushPose();
			v.ps.translate(x - v.cam.x, y - v.cam.y, z - v.cam.z);
			v.ps.rotate(Axis.YP.rotation(p.rot + (p.resting ? 0 : p.spin * pt)));
			v.ps.rotate(Axis.XP.rotation(p.rot * 0.7F));
			v.ps.scale(p.size * shrink, p.size * shrink, p.size * shrink);
			MaguModel.Pose pose = frag.pose();
			// trois formes de roche : on cache deux des trois blocs (le premier reste toujours)
			if (p.seed == 1) pose.hide("chunk_2");
			if (p.seed == 2) pose.hide("chunk_1");
			float glow = 1.3F * (1.0F - MaguAnim.sm(k / 0.55F));
			frag.draw(v.ps, v.col, pose, v.light(x, y + 0.3, z), 0xFFFFFFFF, glow, v.time + (p.seed & 7) * 0.13F);
			v.ps.popPose();
		}
	}

	// ------------------------------------------------------------------ géométrie

	static int argb(float a, int rgb) {
		return Math.max(0, Math.min(255, Math.round(a * 255))) << 24 | rgb & 0xFFFFFF;
	}

	/**
	 * Couleur des passes de lueur (rendu « eyes ») : en 26.3 ce rendu mélange par transparence et non plus en additif,
	 * donc l'intensité passe par l'opacité ; une couleur assombrie à pleine opacité dessinerait des taches sombres.
	 */
	static int tint(float a, int rgb) {
		return argb(Mth.clamp(a, 0.0F, 1.0F), rgb);
	}

	static int lerpColor(int a, int b, float k) {
		k = Mth.clamp(k, 0.0F, 1.0F);
		int r = Math.round(Mth.lerp(k, a >> 16 & 255, b >> 16 & 255));
		int g = Math.round(Mth.lerp(k, a >> 8 & 255, b >> 8 & 255));
		int bl = Math.round(Mth.lerp(k, a & 255, b & 255));
		return r << 16 | g << 8 | bl;
	}

	/**
	 * Fondu des effets volumineux (fumée, vapeur, chaleur, éclairs) quand l'œil est dedans ou tout près : ils ne doivent
	 * jamais boucher la vue (1re personne, caméra collée à un impact). s : demi-taille de l'effet.
	 */
	static float near(View v, P p, float pt, float s) {
		double x = Mth.lerp(pt, p.px, p.x) - v.cam.x, y = Mth.lerp(pt, p.py, p.y) - v.cam.y, z = Mth.lerp(pt, p.pz, p.z) - v.cam.z;
		float d = (float) Math.sqrt(x * x + y * y + z * z);
		return MaguAnim.sm((d - s * 0.6F - 0.5F) / (1.0F + s * 0.5F));
	}

	/** Même chose pour une onde de choc de rayon r : fondu quand l'anneau passe sur l'œil. */
	static float nearRing(View v, P p, float r) {
		double x = p.x - v.cam.x, y = p.y - v.cam.y, z = p.z - v.cam.z;
		float d = (float) Math.sqrt(x * x + y * y + z * z);
		return MaguAnim.sm((Math.abs(d - r) - 0.6F) / 2.2F);
	}

	private static void billboard(VertexConsumer vc, PoseStack.Pose pose, View v, P p, float pt, float s, float rot, int color, int light, float u0,
			float v0, float u1, float v1) {
		float x = (float) (Mth.lerp(pt, p.px, p.x) - v.cam.x), y = (float) (Mth.lerp(pt, p.py, p.y) - v.cam.y), z = (float) (Mth.lerp(pt, p.pz, p.z) - v.cam.z);
		quadAt(vc, pose, v.right, v.up, x, y, z, s, rot, color, light, u0, v0, u1, v1);
	}

	/** Particules d'un type, de la plus lointaine à la plus proche de la caméra (rendus translucides qui écrivent la profondeur). */
	private static List<P> byDistance(int type, Vec3 cam) {
		List<P> out = new ArrayList<>();
		for (P p : LIST) {
			if (p.type == type) {
				p.dist = (p.x - cam.x) * (p.x - cam.x) + (p.y - cam.y) * (p.y - cam.y) + (p.z - cam.z) * (p.z - cam.z);
				out.add(p);
			}
		}
		out.sort((a, b) -> Double.compare(b.dist, a.dist));
		return out;
	}

	/** Quad face caméra centré en (x, y, z) (repère caméra-monde), demi-taille s, tourné de rot. */
	static void quadAt(VertexConsumer vc, PoseStack.Pose pose, Vector3f right, Vector3f up, float x, float y, float z, float s, float rot, int color,
			int light, float u0, float v0, float u1, float v1) {
		float c = Mth.cos(rot) * s, sn = Mth.sin(rot) * s;
		float ax = right.x * c + up.x * sn, ay = right.y * c + up.y * sn, az = right.z * c + up.z * sn;
		float bx = -right.x * sn + up.x * c, by = -right.y * sn + up.y * c, bz = -right.z * sn + up.z * c;
		// normale vers la caméra
		float nx = -(right.y * up.z - right.z * up.y), ny = -(right.z * up.x - right.x * up.z), nz = -(right.x * up.y - right.y * up.x);
		GuraMesh.v(vc, pose, x - ax - bx, y - ay - by, z - az - bz, color, u0, v1, nx, ny, nz, light);
		GuraMesh.v(vc, pose, x + ax - bx, y + ay - by, z + az - bz, color, u1, v1, nx, ny, nz, light);
		GuraMesh.v(vc, pose, x + ax + bx, y + ay + by, z + az + bz, color, u1, v0, nx, ny, nz, light);
		GuraMesh.v(vc, pose, x - ax + bx, y - ay + by, z - az + bz, color, u0, v0, nx, ny, nz, light);
	}

	/** Goutte étirée le long de sa vitesse (tournée vers la caméra autour de cet axe). */
	private static void stretched(VertexConsumer vc, PoseStack.Pose pose, View v, P p, float pt, float w, float stretch, int color) {
		float x = (float) (Mth.lerp(pt, p.px, p.x) - v.cam.x), y = (float) (Mth.lerp(pt, p.py, p.y) - v.cam.y), z = (float) (Mth.lerp(pt, p.pz, p.z) - v.cam.z);
		Vector3f d = new Vector3f((float) p.vx, (float) p.vy, (float) p.vz);
		float sp = d.length();
		if (sp < 0.02F) {
			quadAt(vc, pose, v.right, v.up, x, y, z, w, 0, color, 0xF000F0, 0, 0, 1, 1);
			return;
		}
		d.div(sp);
		Vector3f view = new Vector3f(x, y, z).normalize();
		Vector3f side = new Vector3f(d).cross(view);
		if (side.lengthSquared() < 1.0E-5F) {
			side.set(v.right);
		}
		side.normalize().mul(w);
		float len = w + sp * stretch;
		Vector3f a = new Vector3f(x, y, z).add(new Vector3f(d).mul(w * 0.8F)), b = new Vector3f(x, y, z).sub(new Vector3f(d).mul(len));
		GuraMesh.v(vc, pose, a.x - side.x, a.y - side.y, a.z - side.z, color, 0, 0, -view.x, -view.y, -view.z, 0xF000F0);
		GuraMesh.v(vc, pose, a.x + side.x, a.y + side.y, a.z + side.z, color, 1, 0, -view.x, -view.y, -view.z, 0xF000F0);
		GuraMesh.v(vc, pose, b.x + side.x * 0.6F, b.y + side.y * 0.6F, b.z + side.z * 0.6F, color, 1, 1, -view.x, -view.y, -view.z, 0xF000F0);
		GuraMesh.v(vc, pose, b.x - side.x * 0.6F, b.y - side.y * 0.6F, b.z - side.z * 0.6F, color, 0, 1, -view.x, -view.y, -view.z, 0xF000F0);
		GuraMesh.v(vc, pose, b.x - side.x * 0.6F, b.y - side.y * 0.6F, b.z - side.z * 0.6F, color, 0, 1, view.x, view.y, view.z, 0xF000F0);
		GuraMesh.v(vc, pose, b.x + side.x * 0.6F, b.y + side.y * 0.6F, b.z + side.z * 0.6F, color, 1, 1, view.x, view.y, view.z, 0xF000F0);
		GuraMesh.v(vc, pose, a.x + side.x, a.y + side.y, a.z + side.z, color, 1, 0, view.x, view.y, view.z, 0xF000F0);
		GuraMesh.v(vc, pose, a.x - side.x, a.y - side.y, a.z - side.z, color, 0, 0, view.x, view.y, view.z, 0xF000F0);
	}

	/** Trait de vitesse : de la position vers l'arrière (sens opposé à v), longueur len, largeur w. */
	private static void line(VertexConsumer vc, PoseStack.Pose pose, View v, P p, float pt, float w, float len, int color) {
		float x = (float) (Mth.lerp(pt, p.px, p.x) - v.cam.x), y = (float) (Mth.lerp(pt, p.py, p.y) - v.cam.y), z = (float) (Mth.lerp(pt, p.pz, p.z) - v.cam.z);
		Vector3f d = new Vector3f((float) p.vx, (float) p.vy, (float) p.vz);
		if (d.lengthSquared() < 1.0E-6F) return;
		d.normalize();
		Vector3f view = new Vector3f(x, y, z).normalize();
		Vector3f side = new Vector3f(d).cross(view);
		if (side.lengthSquared() < 1.0E-5F) return;
		side.normalize().mul(w);
		Vector3f b = new Vector3f(x, y, z).sub(new Vector3f(d).mul(len));
		GuraMesh.v(vc, pose, x - side.x, y - side.y, z - side.z, color, 1, 0, -view.x, -view.y, -view.z, 0xF000F0);
		GuraMesh.v(vc, pose, x + side.x, y + side.y, z + side.z, color, 1, 1, -view.x, -view.y, -view.z, 0xF000F0);
		GuraMesh.v(vc, pose, b.x + side.x, b.y + side.y, b.z + side.z, color, 0, 1, -view.x, -view.y, -view.z, 0xF000F0);
		GuraMesh.v(vc, pose, b.x - side.x, b.y - side.y, b.z - side.z, color, 0, 0, -view.x, -view.y, -view.z, 0xF000F0);
		GuraMesh.v(vc, pose, b.x - side.x, b.y - side.y, b.z - side.z, color, 0, 0, view.x, view.y, view.z, 0xF000F0);
		GuraMesh.v(vc, pose, b.x + side.x, b.y + side.y, b.z + side.z, color, 0, 1, view.x, view.y, view.z, 0xF000F0);
		GuraMesh.v(vc, pose, x + side.x, y + side.y, z + side.z, color, 1, 1, view.x, view.y, view.z, 0xF000F0);
		GuraMesh.v(vc, pose, x - side.x, y - side.y, z - side.z, color, 1, 0, view.x, view.y, view.z, 0xF000F0);
	}

	/** Repère (t, b) perpendiculaire à la normale n. */
	static Vector3f[] basis(float nx, float ny, float nz) {
		Vector3f n = new Vector3f(nx, ny, nz);
		if (n.lengthSquared() < 1.0E-5F) n.set(0, 1, 0);
		n.normalize();
		Vector3f ref = Math.abs(n.y) > 0.9F ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0);
		Vector3f t = new Vector3f(ref).cross(n).normalize();
		Vector3f b = new Vector3f(n).cross(t).normalize();
		return new Vector3f[] {t, b, n};
	}

	/** Tache plate (deux faces) posée sur la surface de normale n, tournée de rot. */
	private static void decalQuad(VertexConsumer vc, PoseStack.Pose pose, View v, P p, float s, int color, int light) {
		Vector3f[] tb = basis(p.nx, p.ny, p.nz);
		float c = Mth.cos(p.rot) * s, sn = Mth.sin(p.rot) * s;
		Vector3f a = new Vector3f(tb[0]).mul(c).add(new Vector3f(tb[1]).mul(sn));
		Vector3f b = new Vector3f(tb[0]).mul(-sn).add(new Vector3f(tb[1]).mul(c));
		Vector3f n = tb[2];
		float x = (float) (p.x - v.cam.x) + n.x * 0.012F, y = (float) (p.y - v.cam.y) + n.y * 0.012F, z = (float) (p.z - v.cam.z) + n.z * 0.012F;
		GuraMesh.v(vc, pose, x - a.x - b.x, y - a.y - b.y, z - a.z - b.z, color, 0, 1, n.x, n.y, n.z, light);
		GuraMesh.v(vc, pose, x - a.x + b.x, y - a.y + b.y, z - a.z + b.z, color, 0, 0, n.x, n.y, n.z, light);
		GuraMesh.v(vc, pose, x + a.x + b.x, y + a.y + b.y, z + a.z + b.z, color, 1, 0, n.x, n.y, n.z, light);
		GuraMesh.v(vc, pose, x + a.x - b.x, y + a.y - b.y, z + a.z - b.z, color, 1, 1, n.x, n.y, n.z, light);
		GuraMesh.v(vc, pose, x + a.x - b.x, y + a.y - b.y, z + a.z - b.z, color, 1, 1, -n.x, -n.y, -n.z, light);
		GuraMesh.v(vc, pose, x + a.x + b.x, y + a.y + b.y, z + a.z + b.z, color, 1, 0, -n.x, -n.y, -n.z, light);
		GuraMesh.v(vc, pose, x - a.x + b.x, y - a.y + b.y, z - a.z + b.z, color, 0, 0, -n.x, -n.y, -n.z, light);
		GuraMesh.v(vc, pose, x - a.x - b.x, y - a.y - b.y, z - a.z - b.z, color, 0, 1, -n.x, -n.y, -n.z, light);
	}

	/** Anneau (rayon r, épaisseur relative th) dans le plan de normale n ; u autour, v de l'intérieur vers l'extérieur. */
	private static void ring(VertexConsumer vc, PoseStack.Pose pose, View v, P p, float r, float th, int color) {
		Vector3f[] tb = basis(p.nx, p.ny, p.nz);
		float x = (float) (p.x - v.cam.x) + tb[2].x * 0.05F, y = (float) (p.y - v.cam.y) + tb[2].y * 0.05F, z = (float) (p.z - v.cam.z) + tb[2].z * 0.05F;
		int seg = r > 6 ? 48 : r > 2 ? 32 : 20;
		float ri = r * (1.0F - th);
		for (int i = 0; i < seg; i++) {
			float a0 = i * 6.2832F / seg, a1 = (i + 1) * 6.2832F / seg;
			float c0 = Mth.cos(a0), s0 = Mth.sin(a0), c1 = Mth.cos(a1), s1 = Mth.sin(a1);
			float u0 = (float) i / seg * 4.0F, u1 = (float) (i + 1) / seg * 4.0F;
			float ox0 = tb[0].x * c0 + tb[1].x * s0, oy0 = tb[0].y * c0 + tb[1].y * s0, oz0 = tb[0].z * c0 + tb[1].z * s0;
			float ox1 = tb[0].x * c1 + tb[1].x * s1, oy1 = tb[0].y * c1 + tb[1].y * s1, oz1 = tb[0].z * c1 + tb[1].z * s1;
			GuraMesh.v(vc, pose, x + ox0 * ri, y + oy0 * ri, z + oz0 * ri, color, u0, 0, tb[2].x, tb[2].y, tb[2].z, 0xF000F0);
			GuraMesh.v(vc, pose, x + ox1 * ri, y + oy1 * ri, z + oz1 * ri, color, u1, 0, tb[2].x, tb[2].y, tb[2].z, 0xF000F0);
			GuraMesh.v(vc, pose, x + ox1 * r, y + oy1 * r, z + oz1 * r, color, u1, 1, tb[2].x, tb[2].y, tb[2].z, 0xF000F0);
			GuraMesh.v(vc, pose, x + ox0 * r, y + oy0 * r, z + oz0 * r, color, u0, 1, tb[2].x, tb[2].y, tb[2].z, 0xF000F0);
			GuraMesh.v(vc, pose, x + ox0 * r, y + oy0 * r, z + oz0 * r, color, u0, 1, -tb[2].x, -tb[2].y, -tb[2].z, 0xF000F0);
			GuraMesh.v(vc, pose, x + ox1 * r, y + oy1 * r, z + oz1 * r, color, u1, 1, -tb[2].x, -tb[2].y, -tb[2].z, 0xF000F0);
			GuraMesh.v(vc, pose, x + ox1 * ri, y + oy1 * ri, z + oz1 * ri, color, u1, 0, -tb[2].x, -tb[2].y, -tb[2].z, 0xF000F0);
			GuraMesh.v(vc, pose, x + ox0 * ri, y + oy0 * ri, z + oz0 * ri, color, u0, 0, -tb[2].x, -tb[2].y, -tb[2].z, 0xF000F0);
		}
	}
}
